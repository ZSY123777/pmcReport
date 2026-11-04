# ubuntu-run-poi: 只部署 poi-service 到 Ubuntu。
# 打 sidecar fat jar -> 上传 jar.new -> 远端替换并只重启 :8081。
# 不打前端、不重启 pva、不碰 agent、不覆盖远端 secrets / deploy.config。
#
# 用法:
#   .\ubuntu-run-poi.ps1
#   .\ubuntu-run-poi.ps1 -SkipBuild    # 不 mvn，用已有 deploy-build fat jar

param(
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

function Write-Step([string]$Msg) {
    Write-Host ""
    Write-Host "========================" -ForegroundColor Cyan
    Write-Host $Msg -ForegroundColor Cyan
    Write-Host "========================" -ForegroundColor Cyan
}

function Write-UnixTextFile {
    param([string]$SourcePath, [string]$DestPath)
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

function Ensure-PoiJar {
    param($Config, [switch]$ForceSkipBuild)

    $backendDir = $Config["BACKEND_DIR"]
    $jarName = if ($Config["BACKEND_JAR_NAME"]) { $Config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
    $jarPath = [string]$Config["BACKEND_DEPLOY_JAR_PATH"]
    $srcDir = Join-Path $backendDir "src\main\java"

    if (-not (Test-Path -LiteralPath $backendDir)) {
        throw "poi-service not found: $backendDir"
    }

    if ($ForceSkipBuild) {
        if (-not (Test-SpringBootFatJar -JarPath $jarPath)) {
            $fallback = [string]$Config["BACKEND_JAR_PATH"]
            if (Test-SpringBootFatJar -JarPath $fallback) { return $fallback }
            throw "fat jar not found: $jarPath"
        }
        Write-Host "skip mvn, use $jarPath" -ForegroundColor Gray
        return [string]$jarPath
    }

    $needBuild = $false
    $reason = ""
    if (-not (Test-SpringBootFatJar -JarPath $jarPath)) {
        $needBuild = $true
        $reason = "deploy fat jar missing (will not upload the running thin/locked poi-service.jar)"
    } elseif (Test-Path $srcDir) {
        $newestSrc = Get-ChildItem -Path $srcDir -Filter *.java -Recurse -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
        if ($newestSrc -and $newestSrc.LastWriteTime -gt (Get-Item -LiteralPath $jarPath).LastWriteTime.AddSeconds(2)) {
            $needBuild = $true
            $reason = "java newer than deploy jar ($($newestSrc.Name) $($newestSrc.LastWriteTime.ToString('HH:mm:ss')) > jar $((Get-Item -LiteralPath $jarPath).LastWriteTime.ToString('HH:mm:ss')))"
        }
    }

    if (-not $needBuild) {
        Write-Host "poi deploy jar is newer than Java sources, skip mvn" -ForegroundColor Gray
        return [string]$jarPath
    }

    Write-Host "mvn package poi-service ($reason) ..." -ForegroundColor Yellow
    $mvnLog = Join-Path $ScriptsDir "logs\ubuntu-run-poi-mvn.log"
    return (Invoke-MvnPackageSidecar -ServiceDir $backendDir -JarName $jarName -LogPath $mvnLog)
}

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

if (-not (Test-Path $StagingDir)) {
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
}

Write-Step "ubuntu-run-poi (poi-service only; frontend / pva / agent left running)"
Write-Host "  local win-run jar is not overwritten: mvn -Pdeploy-sidecar -> target/deploy-build/" -ForegroundColor Gray

Write-Step "poi-service jar"
$jarPath = Ensure-PoiJar -Config $config -ForceSkipBuild:$SkipBuild
if ([string]::IsNullOrWhiteSpace($jarPath) -or -not (Test-Path -LiteralPath $jarPath)) {
    throw "poi jar path invalid: '$jarPath'"
}
if (-not (Test-SpringBootFatJar -JarPath $jarPath)) {
    throw "not a spring-boot fat jar: $jarPath"
}
$jarInfo = Get-Item -LiteralPath $jarPath
Write-Host "OK poi -> $($jarInfo.FullName) ($([math]::Round($jarInfo.Length/1MB, 1)) MB)" -ForegroundColor Green

$remoteDir = $config["REMOTE_DIR"]
$remoteJar = $config["REMOTE_BACKEND_JAR"]
$remoteJarNew = "$remoteJar.new"
$hostName = $config["REMOTE_IP"]
$remoteScripts = "$remoteDir/scripts"

$swapSh = Write-UnixTextFile `
    -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-deploy-poi-only.sh") `
    -DestPath (Join-Path $StagingDir "ubuntu-remote-deploy-poi-only.sh")
$restartSh = Write-UnixTextFile `
    -SourcePath (Join-Path $ScriptsDir "restart-poi-remote.sh") `
    -DestPath (Join-Path $StagingDir "restart-poi-remote.sh")
$secretsLibSh = Write-UnixTextFile `
    -SourcePath (Join-Path $ScriptsDir "lib-app-secrets-env.sh") `
    -DestPath (Join-Path $StagingDir "lib-app-secrets-env.sh")

Write-Step "upload to Ubuntu $hostName (jar only)"
Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteDir/jar $remoteDir/logs $remoteScripts $remoteDir/.rollback"

    Write-Host "  upload poi-service.jar.new ..."
    Copy-ToRemote -Config $config -LocalPath $jarPath -RemotePath $remoteJarNew
    Copy-ToRemote -Config $config -LocalPath $swapSh -RemotePath "$remoteScripts/ubuntu-remote-deploy-poi-only.sh"
    Copy-ToRemote -Config $config -LocalPath $restartSh -RemotePath "$remoteScripts/restart-poi-remote.sh"
    Copy-ToRemote -Config $config -LocalPath $secretsLibSh -RemotePath "$remoteScripts/lib-app-secrets-env.sh"

    Write-Host "swap jar and restart poi :8081 only ..." -ForegroundColor Yellow
    $remoteCmd = "chmod +x $remoteScripts/ubuntu-remote-deploy-poi-only.sh $remoteScripts/restart-poi-remote.sh && DEPLOY_DIR=$remoteDir BACKEND_JAR_NEW_PATH=$remoteJarNew bash $remoteScripts/ubuntu-remote-deploy-poi-only.sh"
    $out = Invoke-RemoteCommandOutput -Config $config -Command $remoteCmd
    if ($out) { Write-Host $out }
    if ($out -match "\[poi-only\] ERROR:|\[restart-poi\] ERROR:") {
        throw "remote poi-only deploy failed; previous jar restored if backup existed"
    }
} finally {
    Disconnect-RemoteSession
}

Write-Step "verify production"
$health = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/test/health")
$users = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/file-vault/auth/usernames")
if ($health -ne "200") { throw "nginx -> poi-api/test/health failed: HTTP $health" }
if ($users -ne "200") { throw "nginx -> file-vault/auth/usernames failed: HTTP $users" }
Write-Host "  poi health=$health usernames=$users" -ForegroundColor Green

$pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
if ($pva -eq "200") {
    Write-Host "  pva still healthy=$pva (untouched)" -ForegroundColor Green
} else {
    Write-Host "  WARN: pva-api health=$pva (this script did not restart pva)" -ForegroundColor Yellow
}

Write-Step "[Ubuntu] poi-service done"
Write-Host "  api:  http://$hostName/poi-api/test/health" -ForegroundColor Cyan
Write-Host "  jar:  $remoteJar" -ForegroundColor Green
Write-Host "  dist / pva / agent: unchanged" -ForegroundColor Green
