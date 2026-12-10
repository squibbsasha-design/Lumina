param(
    [string]$ServerRoot = (Split-Path -Parent $PSScriptRoot),
    [int]$DrainSeconds = 120,
    [switch]$BuildOnly
)

. (Join-Path $PSScriptRoot 'Lumina.Deploy.Common.ps1')
$paths = Get-LuminaDeploymentPaths $ServerRoot
Initialize-LuminaDirectories $paths
if (-not (Test-Path -LiteralPath $paths.StateFile)) {
    & (Join-Path $PSScriptRoot 'Initialize-LuminaDeployment.ps1') -ServerRoot $paths.ServerRoot
}

$state = Get-LuminaDeploymentState $paths
$git = Get-LuminaGitMetadata $paths.ServerRoot
$timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$releaseId = "$timestamp-$($git.shortCommit)"
$releasePath = Join-Path $paths.ReleasesRoot $releaseId
$stagingPath = Join-Path $paths.StagingRoot $releaseId
Ensure-LuminaDirectory $releasePath
Ensure-LuminaDirectory (Join-Path $releasePath 'plugins')
Ensure-LuminaDirectory $stagingPath
Write-LuminaDeploymentLog $paths "UPDATE build-start release=$releaseId commit=$($git.commit)"

try {
    $artifactName = "LunaGC-staging-$releaseId"
    $gradle = Join-Path $paths.ServerRoot 'gradlew.bat'
    & $gradle 'jar' "-PjarFilename=$artifactName" '-x' 'test'
    if ($LASTEXITCODE -ne 0) { throw "Gradle jar build failed with exit code $LASTEXITCODE" }

    $builtJar = Join-Path $paths.ServerRoot "$artifactName.jar"
    $releaseJar = Join-Path $releasePath 'LunaGC-7.0.0.jar'
    Copy-Item -LiteralPath $builtJar -Destination $releaseJar
    Remove-Item -LiteralPath $builtJar -Force

    # Build LuminaBackend into the release; never overwrite the live plugin during validation.
    $pluginSource = (Resolve-Path -LiteralPath (Join-Path $paths.ServerRoot '..\..\LuminaBackend')).Path
    $pluginGit = Get-LuminaGitMetadata $pluginSource
    $pluginOut = Join-Path $stagingPath 'plugin-out'
    Ensure-LuminaDirectory $pluginOut
    $javaFiles = @(Get-ChildItem -LiteralPath (Join-Path $pluginSource 'src') -Filter '*.java' -File -Recurse |
        Select-Object -ExpandProperty FullName)
    $javaSettings = & java.exe '-XshowSettings:properties' '-version' 2>&1
    $javaHomeLine = $javaSettings | Select-String -Pattern '^\s*java\.home\s*=' | Select-Object -First 1
    if ($null -eq $javaHomeLine) { throw 'Could not determine java.home for the JDK tools.' }
    $javaHome = ($javaHomeLine.Line -split '=', 2)[1].Trim()
    $javac = Join-Path $javaHome 'bin\javac.exe'
    $jarTool = Join-Path $javaHome 'bin\jar.exe'
    if (-not (Test-Path -LiteralPath $javac) -or -not (Test-Path -LiteralPath $jarTool)) {
        throw "A full JDK is required. Missing javac.exe or jar.exe below $javaHome"
    }
    & $javac '-encoding' 'UTF-8' '-cp' $releaseJar '-d' $pluginOut @javaFiles
    if ($LASTEXITCODE -ne 0) { throw "LuminaBackend compile failed with exit code $LASTEXITCODE" }
    Copy-Item -Path (Join-Path $pluginSource 'resources\*') -Destination $pluginOut -Recurse -Force
    $pluginJar = Join-Path $releasePath 'plugins\LuminaBackend.jar'
    & $jarTool '--create' '--file' $pluginJar '-C' $pluginOut '.'
    if ($LASTEXITCODE -ne 0) { throw "LuminaBackend jar packaging failed with exit code $LASTEXITCODE" }

    New-LuminaRuntimeConfig -Paths $paths -ReleasePath $releasePath `
        -OutputPath (Join-Path $releasePath 'config.json') -Production
    New-LuminaLogbackConfig -Paths $paths -ReleasePath $releasePath

    # Full tests use separate ports and a separate MongoDB database while the live server stays up.
    $testRuntime = Join-Path $stagingPath 'test-runtime'
    $testPluginPath = Join-Path $testRuntime 'plugins'
    Ensure-LuminaDirectory $testPluginPath
    New-LuminaRuntimeConfig -Paths $paths -ReleasePath $testRuntime `
        -OutputPath (Join-Path $testRuntime 'config.json') -HttpPort 18088 -GamePort 32101 `
        -BindAddress '127.0.0.1' -DatabaseName 'grasscutter_staging_test'
    New-LuminaLogbackConfig -Paths $paths -ReleasePath $testRuntime
    & $gradle 'test' "-PtestWorkingDir=$testRuntime"
    if ($LASTEXITCODE -ne 0) { throw "Gradle tests failed with exit code $LASTEXITCODE" }

    $manifest = [ordered]@{
        releaseId = $releaseId
        createdAt = [DateTimeOffset]::Now.ToString('o')
        git = $git
        pluginGit = $pluginGit
        tests = [ordered]@{ command = 'gradlew.bat test'; isolatedHttpPort = 18088; isolatedGamePort = 32101; result = 'passed' }
        artifacts = [ordered]@{
            jarSha256 = Get-LuminaFileHash $releaseJar
            pluginSha256 = Get-LuminaFileHash $pluginJar
            configSha256 = Get-LuminaFileHash (Join-Path $releasePath 'config.json')
        }
    }
    Write-LuminaJson -Value $manifest -Path (Join-Path $releasePath 'manifest.json')
    Write-LuminaDeploymentLog $paths "UPDATE validated release=$releaseId tests=passed jar=$($manifest.artifacts.jarSha256)"

    if ($BuildOnly) {
        Write-Host "Validated release staged without stopping live server: $releasePath"
        exit 0
    }

    $oldReleaseId = $state.currentRelease
    $oldReleasePath = if ($oldReleaseId) { Join-Path $paths.ReleasesRoot $oldReleaseId } else { $null }
    Stop-LuminaManagedHost -Paths $paths -DrainSeconds $DrainSeconds
    Start-LuminaManagedHost -Paths $paths -ReleasePath $releasePath
    $health = Test-LuminaHealthInternal -TimeoutSeconds 90

    if (-not $health.ok) {
        Write-LuminaDeploymentLog $paths "UPDATE health-failed release=$releaseId tcpPid=$($health.tcpPid) udpPid=$($health.udpPid)"
        try { Stop-LuminaManagedHost -Paths $paths -DrainSeconds 0 } catch { Write-LuminaDeploymentLog $paths "ROLLBACK stop-new failed error=$($_.Exception.Message)" }
        if ($oldReleasePath -and (Test-Path -LiteralPath $oldReleasePath)) {
            Start-LuminaManagedHost -Paths $paths -ReleasePath $oldReleasePath
            $rollbackHealth = Test-LuminaHealthInternal -TimeoutSeconds 90
            Write-LuminaDeploymentLog $paths "ROLLBACK automatic release=$oldReleaseId healthy=$($rollbackHealth.ok)"
        }
        throw "New release failed health checks and the previous release was restored."
    }

    $newState = [ordered]@{
        currentRelease = $releaseId
        previousRelease = $oldReleaseId
        managed = $true
        deployedAt = [DateTimeOffset]::Now.ToString('o')
        commit = $git.commit
        pid = $health.pid
    }
    Write-LuminaJson -Value $newState -Path $paths.StateFile
    Write-LuminaDeploymentLog $paths "UPDATE success release=$releaseId previous=$oldReleaseId pid=$($health.pid)"
    Write-Host 'HTTP and KCP listeners are healthy. Complete one real client login/world check before announcing the update.'
} catch {
    Write-LuminaDeploymentLog $paths "UPDATE failed release=$releaseId error=$($_.Exception.Message)"
    throw
}
