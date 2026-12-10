param(
    [Parameter(Mandatory = $true)][string]$Domain,
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot),
    [switch]$InstallScheduledTask,
    [switch]$TokenFromStandardInput
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
Initialize-LuminaDirectories $paths
$shortDomain = $Domain.ToLowerInvariant().Replace('.duckdns.org', '')
if ($shortDomain -notmatch '^[a-z0-9-]+$') { throw 'Enter only your DuckDNS subdomain, for example lumina-example.' }

$plainToken = $null
if ($TokenFromStandardInput) {
    # Automation sends the token through an anonymous pipe. It never appears in the command line,
    # process list, deployment log, or Git working tree.
    $plainToken = [Console]::In.ReadLine()
    if ([string]::IsNullOrWhiteSpace($plainToken)) { throw 'No DuckDNS token was received on standard input.' }
    $secureToken = ConvertTo-SecureString $plainToken -AsPlainText -Force
} else {
    $secureToken = Read-Host 'DuckDNS token (stored with Windows user-scoped encryption)' -AsSecureString
}
$settings = [ordered]@{
    domain = $shortDomain
    protectedToken = ConvertFrom-SecureString $secureToken
    configuredAt = [DateTimeOffset]::Now.ToString('o')
}
Write-LuminaJson -Value $settings -Path (Join-Path $paths.SharedRoot 'duckdns.json')
Remove-Variable plainToken -ErrorAction SilentlyContinue
& (Join-Path $PSScriptRoot 'Set-LuminaPublicHost.ps1') -HostName "$shortDomain.duckdns.org" -ServerRoot $paths.ServerRoot
& (Join-Path $PSScriptRoot 'Update-LuminaDuckDns.ps1') -ServerRoot $paths.ServerRoot

if ($InstallScheduledTask) {
    $script = Join-Path $PSScriptRoot 'Update-LuminaDuckDns.ps1'
    $action = New-ScheduledTaskAction -Execute 'powershell.exe' `
        -Argument ('-NoProfile -ExecutionPolicy Bypass -File "{0}" -ServerRoot "{1}"' -f $script, $paths.ServerRoot)
    $trigger = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) `
        -RepetitionInterval (New-TimeSpan -Minutes 5)
    Register-ScheduledTask -TaskName 'Lumina Dynamic DNS' -Action $action -Trigger $trigger `
        -Description 'Keep the Lumina DuckDNS hostname pointed at this PC public IPv4 address.' -Force | Out-Null
    Write-Host 'Installed the Lumina Dynamic DNS task (every five minutes, for this Windows user).'
}
