param(
    [Parameter(Mandatory = $true)][int]$ProcessId,
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot),
    [int]$TimeoutSeconds = 45
)

$ErrorActionPreference = 'Stop'
$logPath = Join-Path $ServerRoot 'deployment-runtime\logs\legacy-stop.log'
$source = @'
using System;
using System.Runtime.InteropServices;

public static class LuminaConsoleSignal {
    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool FreeConsole();

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool AttachConsole(uint processId);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool SetConsoleCtrlHandler(IntPtr handlerRoutine, bool add);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool GenerateConsoleCtrlEvent(uint controlEvent, uint processGroupId);

    public static int SendBreak(uint processId) {
        FreeConsole();
        if (!AttachConsole(processId)) return Marshal.GetLastWin32Error();
        // The helper must ignore the break that it sends to the target console.
        SetConsoleCtrlHandler(IntPtr.Zero, true);
        // NULL handler inheritance ignores Ctrl+C in this helper, while the attached JVM receives
        // it and invokes its shutdown hook. Ctrl+Break cannot be ignored by the helper on Windows.
        const uint CTRL_C_EVENT = 0;
        return GenerateConsoleCtrlEvent(CTRL_C_EVENT, 0) ? 0 : Marshal.GetLastWin32Error();
    }
}
'@

Add-Type -TypeDefinition $source
$result = [LuminaConsoleSignal]::SendBreak([uint32]$ProcessId)
[IO.File]::AppendAllText($logPath, ("{0:o} signal pid={1} result={2}{3}" -f [DateTimeOffset]::Now, $ProcessId, $result, [Environment]::NewLine))
if ($result -ne 0) { exit $result }

$deadline = [DateTime]::UtcNow.AddSeconds($TimeoutSeconds)
while ([DateTime]::UtcNow -lt $deadline) {
    if (-not (Get-Process -Id $ProcessId -ErrorAction SilentlyContinue)) {
        [IO.File]::AppendAllText($logPath, ("{0:o} graceful-exit pid={1}{2}" -f [DateTimeOffset]::Now, $ProcessId, [Environment]::NewLine))
        exit 0
    }
    Start-Sleep -Milliseconds 500
}

[IO.File]::AppendAllText($logPath, ("{0:o} timeout pid={1}{2}" -f [DateTimeOffset]::Now, $ProcessId, [Environment]::NewLine))
exit 124
