param(
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot),
    [int]$DrainSeconds = 30
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
$state = Get-LuminaDeploymentState $paths
if ($null -eq $state -or -not $state.previousRelease) { throw 'There is no previous release to roll back to.' }

$targetId = $state.previousRelease
$targetPath = Join-Path $paths.ReleasesRoot $targetId
if (-not (Test-Path -LiteralPath $targetPath)) { throw "Previous release directory is missing: $targetPath" }

Stop-LuminaManagedHost -Paths $paths -DrainSeconds $DrainSeconds
Start-LuminaManagedHost -Paths $paths -ReleasePath $targetPath
$health = Test-LuminaHealthInternal -TimeoutSeconds 90
if (-not $health.ok) { throw "Rollback release $targetId did not become healthy." }

$newState = [ordered]@{
    currentRelease = $targetId
    previousRelease = $state.currentRelease
    managed = $true
    deployedAt = [DateTimeOffset]::Now.ToString('o')
    rollback = $true
    pid = $health.pid
}
Write-LuminaJson -Value $newState -Path $paths.StateFile
Write-LuminaDeploymentLog $paths "ROLLBACK manual success release=$targetId pid=$($health.pid)"
