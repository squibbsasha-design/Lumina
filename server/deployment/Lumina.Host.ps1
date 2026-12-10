param(
    [Parameter(Mandatory = $true)][string]$ServerRoot,
    [Parameter(Mandatory = $true)][string]$ReleasePath
)

. (Join-Path $ServerRoot 'deployment\Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
Initialize-LuminaDirectories $paths

$jar = Join-Path $ReleasePath 'LunaGC-7.0.0.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw "Release jar missing: $jar" }

$java = (Get-Command java.exe).Source
$startInfo = New-Object System.Diagnostics.ProcessStartInfo
$startInfo.FileName = $java
$startInfo.WorkingDirectory = $ReleasePath
$startInfo.UseShellExecute = $false
$startInfo.CreateNoWindow = $true
$startInfo.RedirectStandardInput = $true
$startInfo.Arguments = '-jar "' + $jar.Replace('"', '\"') + '"'

$server = New-Object System.Diagnostics.Process
$server.StartInfo = $startInfo
if (-not $server.Start()) { throw 'Java process did not start.' }
Set-Content -LiteralPath $paths.ServerPidFile -Value $server.Id -Encoding ASCII
Write-LuminaDeploymentLog $paths "HOST started pid=$($server.Id) release=$ReleasePath"

try {
    while (-not $server.HasExited) {
        if (Test-Path -LiteralPath $paths.StopRequestFile) {
            Remove-Item -LiteralPath $paths.StopRequestFile -Force
            Write-LuminaDeploymentLog $paths "HOST sending graceful stop to pid=$($server.Id)"
            $server.StandardInput.WriteLine('stop')
            $server.StandardInput.Flush()
        }
        Start-Sleep -Milliseconds 500
    }
    Write-LuminaDeploymentLog $paths "HOST server exited pid=$($server.Id) exitCode=$($server.ExitCode)"
} finally {
    Remove-Item -LiteralPath $paths.ServerPidFile -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $paths.HostPidFile -Force -ErrorAction SilentlyContinue
}
