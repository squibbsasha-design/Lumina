param(
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot)
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
$settingsPath = Join-Path $paths.SharedRoot 'duckdns.json'
if (-not (Test-Path -LiteralPath $settingsPath)) { throw 'Run Configure-LuminaDuckDns.ps1 first.' }
$settings = Get-Content -LiteralPath $settingsPath -Raw | ConvertFrom-Json
$secure = ConvertTo-SecureString $settings.protectedToken
$pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    $token = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    $domain = [Uri]::EscapeDataString([string]$settings.domain)
    $escapedToken = [Uri]::EscapeDataString($token)
    $response = Invoke-RestMethod -Uri "https://www.duckdns.org/update?domains=$domain&token=$escapedToken&ip=" -TimeoutSec 15
    if ([string]$response -notmatch '^OK') { throw "DuckDNS returned: $response" }
    Write-LuminaDeploymentLog $paths "DDNS update success domain=$($settings.domain).duckdns.org"
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
    Remove-Variable token -ErrorAction SilentlyContinue
}
