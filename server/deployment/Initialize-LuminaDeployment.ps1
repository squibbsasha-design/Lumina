param(
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot)
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
Initialize-LuminaDirectories $paths

$canonicalConfig = Join-Path $paths.SharedRoot 'config.json'
if (-not (Test-Path -LiteralPath $canonicalConfig)) {
    Copy-Item -LiteralPath (Join-Path $paths.ServerRoot 'config.json') -Destination $canonicalConfig
}

Ensure-LuminaDirectory (Join-Path $paths.ServerRoot 'packets')
$git = Get-LuminaGitMetadata $paths.ServerRoot
$timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$releaseId = "baseline-$timestamp-$($git.shortCommit)"
$releasePath = Join-Path $paths.ReleasesRoot $releaseId
Ensure-LuminaDirectory $releasePath
Ensure-LuminaDirectory (Join-Path $releasePath 'plugins')

$jarSource = Join-Path $paths.ServerRoot 'LunaGC-7.0.0.jar'
$jarTarget = Join-Path $releasePath 'LunaGC-7.0.0.jar'
Copy-Item -LiteralPath $jarSource -Destination $jarTarget
Get-ChildItem -LiteralPath (Join-Path $paths.ServerRoot 'plugins') -File -ErrorAction SilentlyContinue |
    Copy-Item -Destination (Join-Path $releasePath 'plugins')

New-LuminaRuntimeConfig -Paths $paths -ReleasePath $releasePath -OutputPath (Join-Path $releasePath 'config.json')
New-LuminaLogbackConfig -Paths $paths -ReleasePath $releasePath

$pluginPath = Join-Path $releasePath 'plugins\LuminaBackend.jar'
$manifest = [ordered]@{
    releaseId = $releaseId
    kind = 'current-working-build-checkpoint'
    createdAt = [DateTimeOffset]::Now.ToString('o')
    git = $git
    artifacts = [ordered]@{
        jarSha256 = Get-LuminaFileHash $jarTarget
        pluginSha256 = Get-LuminaFileHash $pluginPath
        canonicalConfigSha256 = Get-LuminaFileHash $canonicalConfig
    }
    persistentData = [ordered]@{
        database = 'mongodb://127.0.0.1:27017/grasscutter (external process)'
        resources = Join-Path $paths.ServerRoot 'resources'
        data = Join-Path $paths.ServerRoot 'data'
        cache = Join-Path $paths.ServerRoot 'cache'
        canonicalConfig = $canonicalConfig
        logs = $paths.LogsRoot
    }
}
Write-LuminaJson -Value $manifest -Path (Join-Path $releasePath 'manifest.json')

if (-not (Test-Path -LiteralPath $paths.StateFile)) {
    $state = [ordered]@{
        currentRelease = $releaseId
        previousRelease = $null
        managed = $false
        initializedAt = [DateTimeOffset]::Now.ToString('o')
        note = 'Checkpoint created while the legacy server may still be running. Stop it once before the first managed update.'
    }
    Write-LuminaJson -Value $state -Path $paths.StateFile
}

Write-LuminaDeploymentLog $paths "CHECKPOINT created release=$releaseId commit=$($git.commit) reproducible=$($git.reproducibleFromCommit)"
Write-Host "Checkpoint: $releasePath"
Write-Host "Canonical config: $canonicalConfig"
