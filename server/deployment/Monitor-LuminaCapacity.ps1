param(
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot),
    [int]$Minutes = 15,
    [int]$IntervalSeconds = 10
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
Initialize-LuminaDirectories $paths
$output = Join-Path $paths.LogsRoot ("capacity-{0}.csv" -f (Get-Date -Format 'yyyyMMdd-HHmmss'))
$deadline = [DateTime]::UtcNow.AddMinutes($Minutes)
$previousCpu = $null
$previousTime = $null

while ([DateTime]::UtcNow -lt $deadline) {
    $serverProcessId = Get-LuminaPortOwner -Protocol TCP -Port 8088
    $process = if ($serverProcessId) { Get-Process -Id $serverProcessId -ErrorAction SilentlyContinue } else { $null }
    $now = [DateTime]::UtcNow
    $cpuPercent = $null
    if ($process -and $null -ne $previousCpu) {
        $elapsed = ($now - $previousTime).TotalSeconds
        if ($elapsed -gt 0) {
            $cpuPercent = [Math]::Round((($process.CPU - $previousCpu) / $elapsed) * 100 / [Environment]::ProcessorCount, 2)
        }
    }
    $row = [pscustomobject]@{
        timestamp = [DateTimeOffset]::Now.ToString('o')
        players = Get-LuminaPlayerCount
        pid = $serverProcessId
        cpuPercentOfMachine = $cpuPercent
        workingSetMiB = if ($process) { [Math]::Round($process.WorkingSet64 / 1MB, 2) } else { $null }
        privateMemoryMiB = if ($process) { [Math]::Round($process.PrivateMemorySize64 / 1MB, 2) } else { $null }
        threadCount = if ($process) { $process.Threads.Count } else { $null }
    }
    $row | Export-Csv -LiteralPath $output -NoTypeInformation -Append
    if ($process) { $previousCpu = $process.CPU; $previousTime = $now }
    Start-Sleep -Seconds $IntervalSeconds
}

Write-Host "Capacity samples written to $output"
