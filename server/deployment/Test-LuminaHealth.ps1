param(
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot),
    [int]$HttpPort = 8088,
    [int]$GamePort = 22101,
    [int]$TimeoutSeconds = 10
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$health = Test-LuminaHealthInternal -HttpPort $HttpPort -GamePort $GamePort -TimeoutSeconds $TimeoutSeconds
$health | ConvertTo-Json -Depth 4
if (-not $health.ok) { exit 1 }
