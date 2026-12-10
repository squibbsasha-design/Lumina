param(
    [Parameter(Mandatory = $true)]
    [string]$DecodedLog,

    [Parameter(Mandatory = $true)]
    [string]$OutputDirectory,

    [string]$SourceCapture = ""
)

$ErrorActionPreference = "Stop"

function Get-JsonPrefix {
    param([string]$Text)

    $start = -1
    for ($i = 0; $i -lt $Text.Length; $i++) {
        if ($Text[$i] -eq '{' -or $Text[$i] -eq '[') {
            $start = $i
            break
        }
    }
    if ($start -lt 0) { return $null }

    $depth = 0
    $inString = $false
    $escaped = $false
    for ($i = $start; $i -lt $Text.Length; $i++) {
        $char = $Text[$i]
        if ($inString) {
            if ($escaped) {
                $escaped = $false
            } elseif ($char -eq '\') {
                $escaped = $true
            } elseif ($char -eq '"') {
                $inString = $false
            }
            continue
        }

        if ($char -eq '"') {
            $inString = $true
        } elseif ($char -eq '{' -or $char -eq '[') {
            $depth++
        } elseif ($char -eq '}' -or $char -eq ']') {
            $depth--
            if ($depth -eq 0) {
                return $Text.Substring($start, $i - $start + 1)
            }
        }
    }
    return $null
}

function Get-IntegerValues {
    param(
        [string]$Json,
        [string]$PropertyName
    )

    $escapedName = [regex]::Escape($PropertyName)
    return [regex]::Matches($Json, '"' + $escapedName + '"\s*:\s*(\d+)') |
        ForEach-Object { [long]$_.Groups[1].Value }
}

function Add-Count {
    param(
        [hashtable]$Counts,
        [long]$Value
    )
    $key = $Value.ToString()
    if ($Counts.ContainsKey($key)) { $Counts[$key]++ } else { $Counts[$key] = 1 }
}

New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$focusDirectory = Join-Path $OutputDirectory "focused-parent-quests"
New-Item -ItemType Directory -Force -Path $focusDirectory | Out-Null

$rawLog = [System.IO.File]::ReadAllText($DecodedLog)
$chunks = [regex]::Split($rawLog, '(?m)(?=^isClient: )')
$events = [System.Collections.Generic.List[object]]::new()
$packetSequence = 0
$payloadBySequence = @{}
$questToParent = @{}
$explicitQuestIds = @{}
$inferredQuestIds = @{}
$parentQuestIds = @{}

foreach ($chunk in $chunks) {
    $nameMatch = [regex]::Match($chunk, '(?m)^packetName:\s*(.+)$')
    if (-not $nameMatch.Success) { continue }
    $packetSequence++

    $packetName = $nameMatch.Groups[1].Value.Trim()
    if ($packetName -notmatch '(?i)quest') { continue }

    $clientMatch = [regex]::Match($chunk, '(?m)^isClient:\s*(true|false)$')
    $cmdMatch = [regex]::Match($chunk, '(?m)^cmdId:\s*(\d+)$')
    $headerMatch = [regex]::Match($chunk, '(?m)^header:\s*(.*)$')
    $dataMatch = [regex]::Match($chunk, '(?ms)^data:\s*\r?\n(?<data>.*)$')

    $payloadText = if ($dataMatch.Success) { Get-JsonPrefix $dataMatch.Groups['data'].Value } else { $null }
    $payload = $null
    $parseStatus = "missing_payload"
    if ($null -ne $payloadText) {
        try {
            $payload = $payloadText | ConvertFrom-Json -Depth 100
            $parseStatus = "decoded"
        } catch {
            $parseStatus = "invalid_json"
        }
    }

    $event = [pscustomobject][ordered]@{
        sequence = $packetSequence
        direction = if ($clientMatch.Success -and $clientMatch.Groups[1].Value -eq "true") { "client_to_server" } else { "server_to_client" }
        cmdId = if ($cmdMatch.Success) { [int]$cmdMatch.Groups[1].Value } else { $null }
        packetName = $packetName
        header = if ($headerMatch.Success) { $headerMatch.Groups[1].Value.Trim() } else { "" }
        parseStatus = $parseStatus
        payload = $payload
    }
    $events.Add($event)
    $payloadBySequence[$packetSequence] = if ($null -ne $payloadText) { $payloadText } else { "" }

    if ($null -ne $payloadText) {
        $questIds = @(Get-IntegerValues $payloadText "questId")
        $parents = @(Get-IntegerValues $payloadText "parentQuestId")
        $inferredIds = @(Get-IntegerValues $payloadText "NBJOBMMNGHD")
        $inferredParents = @(Get-IntegerValues $payloadText "PHAIHFKNDDC")

        foreach ($value in $questIds) { Add-Count $explicitQuestIds $value }
        foreach ($value in $inferredIds) { Add-Count $inferredQuestIds $value }
        foreach ($value in ($parents + $inferredParents)) { Add-Count $parentQuestIds $value }

        if ($questIds.Count -eq 1 -and $parents.Count -eq 1) {
            $questToParent[$questIds[0].ToString()] = $parents[0]
        }
        if ($inferredIds.Count -gt 0 -and $inferredParents.Count -eq 1) {
            foreach ($questId in $inferredIds) {
                if ($questId -gt $inferredParents[0]) {
                    $questToParent[$questId.ToString()] = $inferredParents[0]
                }
            }
        }
    }
}

$utf8NoBom = [System.Text.UTF8Encoding]::new($false)
$allEventsPath = Join-Path $OutputDirectory "quest-events.jsonl"
$writer = [System.IO.StreamWriter]::new($allEventsPath, $false, $utf8NoBom)
try {
    foreach ($event in $events) {
        $writer.WriteLine(($event | ConvertTo-Json -Depth 100 -Compress))
    }
} finally {
    $writer.Dispose()
}

$packetTypeSummary = $events |
    Group-Object packetName |
    Sort-Object Count -Descending |
    ForEach-Object { [pscustomobject][ordered]@{ packetName = $_.Name; count = $_.Count } }

$focusGroups = @{}
foreach ($event in $events) {
    # These are account-wide login snapshots. Retain them in quest-events.jsonl,
    # but do not duplicate the entire account state into every focused bundle.
    if ($event.packetName -in @("QuestListNotify", "FinishedParentQuestNotify")) {
        continue
    }
    $payloadText = $payloadBySequence[$event.sequence]
    $directParents = @((Get-IntegerValues $payloadText "parentQuestId") + (Get-IntegerValues $payloadText "PHAIHFKNDDC")) |
        Where-Object { $null -ne $_ }
    $candidateQuestIds = @(
        (Get-IntegerValues $payloadText "questId") +
        (Get-IntegerValues $payloadText "NBJOBMMNGHD") +
        (Get-IntegerValues $payloadText "MAJLGGLAECC")
    ) | Where-Object { $null -ne $_ }

    $eventParents = [System.Collections.Generic.HashSet[long]]::new()
    foreach ($parentId in $directParents) { [void]$eventParents.Add($parentId) }
    foreach ($questId in $candidateQuestIds) {
        $key = $questId.ToString()
        if ($questToParent.ContainsKey($key)) { [void]$eventParents.Add([long]$questToParent[$key]) }
    }

    foreach ($parentId in $eventParents) {
        $key = $parentId.ToString()
        if (-not $focusGroups.ContainsKey($key)) {
            $focusGroups[$key] = [System.Collections.Generic.List[object]]::new()
        }
        $focusGroups[$key].Add($event)
    }
}

$focusedBundles = [System.Collections.Generic.List[object]]::new()
foreach ($key in ($focusGroups.Keys | Sort-Object { [long]$_ })) {
    $group = $focusGroups[$key]
    # Two-event groups are usually just login snapshots rather than a played
    # quest sequence. Keep bundles with at least three observed events.
    if ($group.Count -lt 3) { continue }

    $path = Join-Path $focusDirectory ("parent-{0}.jsonl" -f $key)
    $writer = [System.IO.StreamWriter]::new($path, $false, $utf8NoBom)
    try {
        foreach ($event in $group) {
            $writer.WriteLine(($event | ConvertTo-Json -Depth 100 -Compress))
        }
    } finally {
        $writer.Dispose()
    }

    $focusedBundles.Add([pscustomobject][ordered]@{
        parentQuestId = [long]$key
        eventCount = $group.Count
        file = "focused-parent-quests/parent-$key.jsonl"
    })
}

$questMap = $questToParent.GetEnumerator() |
    Sort-Object { [long]$_.Key } |
    ForEach-Object { [pscustomobject][ordered]@{ questId = [long]$_.Key; parentQuestId = [long]$_.Value } }

$summary = [pscustomobject][ordered]@{
    questEventCount = $events.Count
    decodedQuestEventCount = @($events | Where-Object parseStatus -eq "decoded").Count
    packetTypes = $packetTypeSummary
    observedQuestToParentMappings = $questMap
    explicitQuestIdOccurrences = $explicitQuestIds
    inferredQuestIdOccurrences = $inferredQuestIds
    parentQuestIdOccurrences = $parentQuestIds
    focusedBundles = $focusedBundles
}
[System.IO.File]::WriteAllText(
    (Join-Path $OutputDirectory "quest-summary.json"),
    ($summary | ConvertTo-Json -Depth 100),
    $utf8NoBom
)

$manifest = [pscustomobject][ordered]@{
    schemaVersion = 1
    packageType = "capture-derived-quest-reference"
    gameVersion = "7.0.0"
    generatedAt = (Get-Date).ToString("o")
    source = [pscustomobject][ordered]@{
        capture = if ($SourceCapture) { [System.IO.Path]::GetFileName($SourceCapture) } else { $null }
        decodedLog = [System.IO.Path]::GetFileName($DecodedLog)
    }
    contents = [pscustomobject][ordered]@{
        questEvents = "quest-events.jsonl"
        summary = "quest-summary.json"
        focusedParentQuests = "focused-parent-quests/"
        fieldMap = "observed-field-map.json"
    }
    counts = [pscustomobject][ordered]@{
        questEvents = $events.Count
        focusedParentQuestBundles = $focusedBundles.Count
    }
    limitations = @(
        "Runtime observations only; not a complete installable server quest.",
        "Does not contain dialogue assets, audio, models, cutscenes, rewards tables, or complete static conditions.",
        "Obfuscated fields are retained unless their meaning was strongly supported by observed packet context.",
        "Events before the captured login handshake could not be decrypted."
    )
}
[System.IO.File]::WriteAllText(
    (Join-Path $OutputDirectory "manifest.json"),
    ($manifest | ConvertTo-Json -Depth 20),
    $utf8NoBom
)

[pscustomobject]@{
    QuestEvents = $events.Count
    FocusedBundles = $focusedBundles.Count
    OutputDirectory = $OutputDirectory
    QuestEventsFile = $allEventsPath
} | Format-List
