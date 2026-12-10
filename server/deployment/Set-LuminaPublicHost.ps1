param(
    [Parameter(Mandatory = $true)][string]$HostName,
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot)
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
Initialize-LuminaDirectories $paths

if ($HostName -match '[:/\\]' -or $HostName -notmatch '^[A-Za-z0-9.-]+$') {
    throw 'Pass a DNS hostname only, without http://, a port, slash, or path.'
}

$targets = @(
    (Join-Path $paths.SharedRoot 'config.json'),
    (Join-Path $paths.ServerRoot 'config.json')
)
$state = Get-LuminaDeploymentState $paths
if ($null -ne $state -and $state.currentRelease) {
    $targets += Join-Path (Join-Path $paths.ReleasesRoot $state.currentRelease) 'config.json'
}

foreach ($target in ($targets | Select-Object -Unique)) {
    if (-not (Test-Path -LiteralPath $target)) { continue }
    $config = Get-Content -LiteralPath $target -Raw | ConvertFrom-Json
    $config.server.http.accessAddress = $HostName
    $config.server.http.accessPort = 0
    $config.server.game.accessAddress = $HostName
    $config.server.game.accessPort = 0
    Write-LuminaJson -Value $config -Path $target
    Write-Host "Updated $target"
}

Write-LuminaDeploymentLog $paths "PUBLIC_HOST configured hostname=$HostName (restart required)"
Write-Host 'Restart LunaGC once. Future releases inherit this hostname from the canonical config.'
