Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Get-LuminaDeploymentPaths {
    param([Parameter(Mandatory = $true)][string]$ServerRoot)

    $resolvedRoot = (Resolve-Path -LiteralPath $ServerRoot).Path
    $runtime = Join-Path $resolvedRoot 'deployment-runtime'
    [pscustomobject]@{
        ServerRoot = $resolvedRoot
        RuntimeRoot = $runtime
        SharedRoot = Join-Path $runtime 'shared'
        ReleasesRoot = Join-Path $runtime 'releases'
        StateRoot = Join-Path $runtime 'state'
        LogsRoot = Join-Path $runtime 'logs'
        StagingRoot = Join-Path $runtime 'staging'
        StateFile = Join-Path $runtime 'state\deployment.json'
        ServerPidFile = Join-Path $runtime 'state\server.pid'
        HostPidFile = Join-Path $runtime 'state\host.pid'
        StopRequestFile = Join-Path $runtime 'state\stop.request'
        UpdateLog = Join-Path $runtime 'logs\deployment.log'
    }
}

function Ensure-LuminaDirectory {
    param([Parameter(Mandatory = $true)][string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) {
        New-Item -ItemType Directory -Path $Path -Force | Out-Null
    }
}

function Initialize-LuminaDirectories {
    param([Parameter(Mandatory = $true)]$Paths)
    @($Paths.RuntimeRoot, $Paths.SharedRoot, $Paths.ReleasesRoot, $Paths.StateRoot,
      $Paths.LogsRoot, $Paths.StagingRoot) | ForEach-Object { Ensure-LuminaDirectory $_ }
}

function Write-LuminaJson {
    param(
        [Parameter(Mandatory = $true)]$Value,
        [Parameter(Mandatory = $true)][string]$Path
    )
    Ensure-LuminaDirectory (Split-Path -Parent $Path)
    $json = $Value | ConvertTo-Json -Depth 64
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($Path, $json + [Environment]::NewLine, $encoding)
}

function Write-LuminaDeploymentLog {
    param(
        [Parameter(Mandatory = $true)]$Paths,
        [Parameter(Mandatory = $true)][string]$Message
    )
    Ensure-LuminaDirectory $Paths.LogsRoot
    $line = '{0:o} {1}' -f [DateTimeOffset]::Now, $Message
    Add-Content -LiteralPath $Paths.UpdateLog -Value $line -Encoding UTF8
    Write-Host $line
}

function Get-LuminaGitMetadata {
    param([Parameter(Mandatory = $true)][string]$ServerRoot)
    $commit = (& git -C $ServerRoot rev-parse HEAD 2>$null)
    if ($LASTEXITCODE -ne 0) { $commit = 'NO_GIT_COMMIT' }
    $short = if ($commit -eq 'NO_GIT_COMMIT') { 'nogit' } else { $commit.Substring(0, [Math]::Min(8, $commit.Length)) }
    & git -C $ServerRoot diff --quiet --ignore-submodules HEAD 2>$null
    $trackedDirty = $LASTEXITCODE -ne 0
    $untracked = @(& git -C $ServerRoot ls-files --others --exclude-standard 2>$null)
    [pscustomobject]@{
        commit = $commit
        shortCommit = $short
        trackedDirty = $trackedDirty
        untrackedFileCount = $untracked.Count
        reproducibleFromCommit = (-not $trackedDirty -and $untracked.Count -eq 0)
    }
}

function Get-LuminaFileHash {
    param([Parameter(Mandatory = $true)][string]$Path)
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $null }
    (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function New-LuminaRuntimeConfig {
    param(
        [Parameter(Mandatory = $true)]$Paths,
        [Parameter(Mandatory = $true)][string]$ReleasePath,
        [Parameter(Mandatory = $true)][string]$OutputPath,
        [int]$HttpPort = 8088,
        [int]$GamePort = 22101,
        [string]$BindAddress = '0.0.0.0',
        [string]$DatabaseName = 'grasscutter',
        [switch]$Production
    )

    $canonicalPath = Join-Path $Paths.SharedRoot 'config.json'
    if (-not (Test-Path -LiteralPath $canonicalPath)) {
        throw "Canonical config is missing: $canonicalPath. Run Initialize-LuminaDeployment.ps1 first."
    }

    $config = Get-Content -LiteralPath $canonicalPath -Raw | ConvertFrom-Json
    $separator = [IO.Path]::DirectorySeparatorChar
    $config.folderStructure.resources = (Join-Path $Paths.ServerRoot 'resources') + $separator
    $config.folderStructure.data = (Join-Path $Paths.ServerRoot 'data') + $separator
    $config.folderStructure.packets = (Join-Path $Paths.ServerRoot 'packets') + $separator
    $config.folderStructure.cache = (Join-Path $Paths.ServerRoot 'cache') + $separator
    $config.folderStructure.plugins = (Join-Path $ReleasePath 'plugins') + $separator
    $config.server.http.encryption.keystore = Join-Path $Paths.ServerRoot 'keystore.p12'
    $config.server.http.bindAddress = $BindAddress
    $config.server.http.bindPort = $HttpPort
    $config.server.game.bindAddress = $BindAddress
    $config.server.game.bindPort = $GamePort
    $config.databaseInfo.server.collection = $DatabaseName
    $config.databaseInfo.game.collection = $DatabaseName

    if ($Production) {
        # Packet payload logging is both sensitive and far too expensive for a public server.
        $config.server.game.logPackets = 'NONE'
        $config.server.game.isShowPacketPayload = $false
        $config.server.game.isShowLoopPackets = $false
        $config.server.dispatch.logRequests = 'NONE'
    }

    Write-LuminaJson -Value $config -Path $OutputPath
}

function New-LuminaLogbackConfig {
    param(
        [Parameter(Mandatory = $true)]$Paths,
        [Parameter(Mandatory = $true)][string]$ReleasePath
    )
    $source = Join-Path $Paths.ServerRoot 'src\main\resources\logback.xml'
    $target = Join-Path $ReleasePath 'src\main\resources\logback.xml'
    Ensure-LuminaDirectory (Split-Path -Parent $target)
    $logRoot = $Paths.LogsRoot.Replace('\', '/')
    $xml = Get-Content -LiteralPath $source -Raw
    $xml = $xml.Replace('logs/latest.log', "$logRoot/latest.log")
    $xml = $xml.Replace('logs/log.%d', "$logRoot/log.%d")
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($target, $xml, $encoding)
}

function Get-LuminaDeploymentState {
    param([Parameter(Mandatory = $true)]$Paths)
    if (-not (Test-Path -LiteralPath $Paths.StateFile)) { return $null }
    Get-Content -LiteralPath $Paths.StateFile -Raw | ConvertFrom-Json
}

function Get-LuminaPortOwner {
    param(
        [Parameter(Mandatory = $true)][ValidateSet('TCP', 'UDP')][string]$Protocol,
        [Parameter(Mandatory = $true)][int]$Port
    )
    $lines = if ($Protocol -eq 'TCP') { netstat -ano -p tcp } else { netstat -ano -p udp }
    $match = $lines | Select-String -Pattern (':{0}\s' -f $Port) | Select-Object -First 1
    if ($null -eq $match) { return $null }
    $parts = ($match.Line.Trim() -split '\s+')
    [int]$parts[-1]
}

function Get-LuminaPlayerCount {
    param([int]$Port = 8088)
    try {
        $status = Invoke-RestMethod -Uri "http://127.0.0.1:$Port/status/server" -TimeoutSec 3
        return [int]$status.status.playerCount
    } catch {
        return $null
    }
}

function Test-LuminaHealthInternal {
    param(
        [int]$HttpPort = 8088,
        [int]$GamePort = 22101,
        [int]$TimeoutSeconds = 90
    )
    $deadline = [DateTime]::UtcNow.AddSeconds($TimeoutSeconds)
    do {
        $httpHealthy = $null -ne (Get-LuminaPlayerCount -Port $HttpPort)
        $tcpPid = Get-LuminaPortOwner -Protocol TCP -Port $HttpPort
        $udpPid = Get-LuminaPortOwner -Protocol UDP -Port $GamePort
        if ($httpHealthy -and $null -ne $tcpPid -and $tcpPid -eq $udpPid) {
            return [pscustomobject]@{ ok = $true; pid = $tcpPid; httpPort = $HttpPort; gamePort = $GamePort }
        }
        Start-Sleep -Milliseconds 500
    } while ([DateTime]::UtcNow -lt $deadline)

    [pscustomobject]@{
        ok = $false
        pid = $null
        httpPort = $HttpPort
        gamePort = $GamePort
        tcpPid = Get-LuminaPortOwner -Protocol TCP -Port $HttpPort
        udpPid = Get-LuminaPortOwner -Protocol UDP -Port $GamePort
    }
}

function Start-LuminaManagedHost {
    param(
        [Parameter(Mandatory = $true)]$Paths,
        [Parameter(Mandatory = $true)][string]$ReleasePath
    )
    Remove-Item -LiteralPath $Paths.StopRequestFile -Force -ErrorAction SilentlyContinue
    $hostScript = Join-Path $Paths.ServerRoot 'deployment\Lumina.Host.ps1'
    $powershell = (Get-Command powershell.exe).Source
    $arguments = @(
        '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', ('"{0}"' -f $hostScript),
        '-ServerRoot', ('"{0}"' -f $Paths.ServerRoot),
        '-ReleasePath', ('"{0}"' -f $ReleasePath)
    )
    $hostProcess = Start-Process -FilePath $powershell -ArgumentList $arguments -WindowStyle Hidden -PassThru
    Set-Content -LiteralPath $Paths.HostPidFile -Value $hostProcess.Id -Encoding ASCII
    Write-LuminaDeploymentLog $Paths "START requested release=$ReleasePath hostPid=$($hostProcess.Id)"
}

function Stop-LuminaManagedHost {
    param(
        [Parameter(Mandatory = $true)]$Paths,
        [int]$DrainSeconds = 120,
        [int]$StopTimeoutSeconds = 45
    )
    $serverProcessId = Get-LuminaPortOwner -Protocol TCP -Port 8088
    if ($null -eq $serverProcessId) { return $true }

    if (-not (Test-Path -LiteralPath $Paths.ServerPidFile)) {
        throw "Port 8088 is owned by unmanaged PID $serverProcessId. Stop the old ServerStart.cmd once, then rerun update.cmd."
    }
    $managedPid = [int](Get-Content -LiteralPath $Paths.ServerPidFile -Raw)
    if ($managedPid -ne $serverProcessId) {
        throw "Port 8088 is owned by PID $serverProcessId, but the deployment host owns PID $managedPid. Refusing to kill an unrelated process."
    }

    $drainDeadline = [DateTime]::UtcNow.AddSeconds($DrainSeconds)
    do {
        $players = Get-LuminaPlayerCount
        if ($null -eq $players -or $players -eq 0) { break }
        Write-Host "Waiting for $players player(s) to leave before update..."
        Start-Sleep -Seconds 5
    } while ([DateTime]::UtcNow -lt $drainDeadline)

    if ((Get-LuminaPlayerCount) -gt 0) {
        throw "Drain timeout reached with players online. Update cancelled; the live server was not stopped."
    }

    Set-Content -LiteralPath $Paths.StopRequestFile -Value ([DateTimeOffset]::Now.ToString('o')) -Encoding ASCII
    Write-LuminaDeploymentLog $Paths "STOP requested pid=$serverProcessId"
    $deadline = [DateTime]::UtcNow.AddSeconds($StopTimeoutSeconds)
    while ([DateTime]::UtcNow -lt $deadline) {
        if (-not (Get-Process -Id $serverProcessId -ErrorAction SilentlyContinue)) { return $true }
        Start-Sleep -Milliseconds 500
    }
    throw "LunaGC did not complete graceful shutdown within $StopTimeoutSeconds seconds. Update cancelled without force-killing it."
}
