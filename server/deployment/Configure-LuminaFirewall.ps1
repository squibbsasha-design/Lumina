[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [string]$LanAddress = '192.168.1.184',
    [string]$InterfaceAlias = 'Wi-Fi',
    [switch]$SetHomeNetworkPrivate
)

$ErrorActionPreference = 'Stop'
$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identity)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Run this script from an Administrator PowerShell window.'
}

$profile = Get-NetConnectionProfile -InterfaceAlias $InterfaceAlias
if ($profile.NetworkCategory -ne 'Private') {
    if (-not $SetHomeNetworkPrivate) {
        throw "The $InterfaceAlias profile is $($profile.NetworkCategory). On your trusted home Wi-Fi, rerun with -SetHomeNetworkPrivate."
    }
    if ($PSCmdlet.ShouldProcess($profile.Name, 'Set trusted home network profile to Private')) {
        Set-NetConnectionProfile -InterfaceAlias $InterfaceAlias -NetworkCategory Private
    }
}

$rules = @(
    [pscustomobject]@{ Name = 'Lumina - Dispatch HTTP TCP 8088'; Protocol = 'TCP'; Port = 8088 },
    [pscustomobject]@{ Name = 'Lumina - Game KCP UDP 22101'; Protocol = 'UDP'; Port = 22101 }
)

foreach ($rule in $rules) {
    $existing = Get-NetFirewallRule -DisplayName $rule.Name -ErrorAction SilentlyContinue
    if ($existing -and $PSCmdlet.ShouldProcess($rule.Name, 'Replace exact inbound rule')) {
        $existing | Remove-NetFirewallRule
    }
    if ($PSCmdlet.ShouldProcess($rule.Name, "Allow $($rule.Protocol) port $($rule.Port) on $InterfaceAlias/$LanAddress")) {
        New-NetFirewallRule -DisplayName $rule.Name -Direction Inbound -Action Allow `
            -Protocol $rule.Protocol -LocalPort $rule.Port -LocalAddress $LanAddress `
            -InterfaceAlias $InterfaceAlias -Profile Private -RemoteAddress Any | Out-Null
    }
}

Write-Host 'No rules were created for MongoDB 27017, PostgreSQL 5432, RDP 3389, SSH 22, TCP 443, or development ports.'
