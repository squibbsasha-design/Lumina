$ErrorActionPreference = 'Stop'

$taskStamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$taskHostsPath = 'C:\Windows\System32\drivers\etc\hosts'
$taskAnalysisPath = 'C:\Users\Angel\Downloads\genshin 7.0\analysis'
$taskGameDataPath = 'C:\Users\Angel\Downloads\genshin firament 7.0\GenshinImpact_Data'
$taskHostsBackup = Join-Path $taskAnalysisPath "hosts.before-folder-split-admin-$taskStamp.txt"
$taskResultPath = Join-Path $taskAnalysisPath 'official-routing-result.json'

$taskPrivateNames = @(
    'Lumina.com'
    'dispatchosglobal.yuanshen.com'
    'dispatchcnglobal.yuanshen.com'
    'hk4e-sdk-os.hoyoverse.com'
    'hk4e-sdk-os.mihoyo.com'
    'hk4e-sdk-os-static.hoyoverse.com'
    'hk4e-sdk-os-static.mihoyo.com'
    'api-account-os.hoyoverse.com'
    'api-account-os.mihoyo.com'
    'sdk-os-static.hoyoverse.com'
    'sdk-os-static.mihoyo.com'
    'webstatic-sea.hoyoverse.com'
    'webstatic.hoyoverse.com'
    'abtest-api-data-sg.hoyoverse.com'
    'log-upload-os.mihoyo.com'
    'sdk-log-upload-os.hoyoverse.com'
    'sdk-log-upload.mihoyo.com'
    'sg-public-data-api.hoyoverse.com'
    'sg-public-api.hoyoverse.com'
    'api-os-takumi.mihoyo.com'
    'api-takumi.mihoyo.com'
)

Copy-Item -LiteralPath $taskHostsPath -Destination $taskHostsBackup

$taskRemovedLines = [System.Collections.Generic.List[string]]::new()
$taskRetainedLines = [System.Collections.Generic.List[string]]::new()

foreach ($taskLine in Get-Content -LiteralPath $taskHostsPath) {
    $taskParts = $taskLine.Trim() -split '\s+'
    if (
        $taskParts.Count -ge 2 -and
        $taskParts[0] -eq '127.0.0.1' -and
        $taskPrivateNames -contains $taskParts[1]
    ) {
        $taskRemovedLines.Add($taskLine)
        continue
    }

    $taskRetainedLines.Add($taskLine)
}

Set-Content -LiteralPath $taskHostsPath -Value $taskRetainedLines -Encoding ascii

$taskCacheBackups = [System.Collections.Generic.List[string]]::new()
foreach ($taskDirectoryName in @('webCaches', 'Persistent', 'SDKCaches')) {
    $taskSourcePath = Join-Path $taskGameDataPath $taskDirectoryName
    if (-not (Test-Path -LiteralPath $taskSourcePath)) {
        continue
    }

    $taskDestinationPath = Join-Path $taskGameDataPath "$taskDirectoryName.private-server-backup-$taskStamp"
    Move-Item -LiteralPath $taskSourcePath -Destination $taskDestinationPath
    $taskCacheBackups.Add($taskDestinationPath)
}

ipconfig /flushdns | Out-Null

$taskRemainingMappings = @(
    Get-Content -LiteralPath $taskHostsPath | Where-Object {
        $_ -match '(?i)(hoyoverse|mihoyo|yuanshen|lumina)'
    }
)

[ordered]@{
    completedAt = (Get-Date).ToString('o')
    hostsBackup = $taskHostsBackup
    removedMappings = @($taskRemovedLines)
    cacheBackups = @($taskCacheBackups)
    remainingRelevantMappings = $taskRemainingMappings
} | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $taskResultPath -Encoding utf8
