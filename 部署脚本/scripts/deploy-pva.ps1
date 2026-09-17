# 一次搞定 PVA 服务器部署：编译 jar -> 上传 -> 正确重启 -> 验证 API + Excel 导出
# 用法: .\deploy-pva.ps1
#       .\deploy-pva.ps1 -SkipBuild   # jar 已编译好时跳过 mvn
param([switch]$SkipBuild)

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

function Write-UnixTextFile {
    param([string]$SourcePath, [string]$DestPath)
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

function Build-PvaJar {
    param($Config)
    $jarPath = [string]$Config["PVA_JAR_PATH"]
    $pvaDir = $Config["PVA_DIR"]
    $mvnLog = Join-Path $ScriptsDir "logs\deploy-pva-mvn.log"
    $logDir = Split-Path $mvnLog -Parent
    if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Force -Path $logDir | Out-Null }
    Write-Host "mvn package pva-service (含库存 Excel 修复) ..." -ForegroundColor Yellow
    Write-Host "  log -> $mvnLog" -ForegroundColor Gray
    Push-Location $pvaDir
    try {
        cmd.exe /c "mvn package -DskipTests > `"$mvnLog`" 2>&1"
        if (($LASTEXITCODE -ne 0) -or (-not (Test-Path -LiteralPath $jarPath))) {
            throw "mvn package failed. See $mvnLog"
        }
    } finally {
        Pop-Location
    }
    return $jarPath
}

function Test-XlsmContentTypes {
    param([string]$Path)
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $entry = $zip.GetEntry("[Content_Types].xml")
        if (-not $entry) { return $false }
        $reader = New-Object System.IO.StreamReader($entry.Open())
        $xml = $reader.ReadToEnd()
        $reader.Close()
        $binCount = ([regex]::Matches($xml, 'Extension="bin"')).Count
        return ($binCount -eq 1) -and $xml.Contains('PartName="/xl/vbaProject.bin"')
    } finally {
        $zip.Dispose()
    }
}

function Verify-PvaServer {
    param([string]$HostName, [string]$StagingDir)
    $health = (curl.exe -s -o NUL -w "%{http_code}" "http://${HostName}/pva-api/health")
    $inv = (curl.exe -s -o NUL -w "%{http_code}" "http://${HostName}/pva-api/inventory-edit?versionNo=202609")
    if ($health -ne "200") { throw "health check failed: HTTP $health" }
    if ($inv -ne "200") { throw "inventory-edit failed: HTTP $inv" }
    Write-Host "  API health=$health inventory-edit=$inv" -ForegroundColor Green

    $xlsm = Join-Path $StagingDir "verify-inventory-export.xlsm"
    $expCode = (curl.exe -s -o $xlsm -w "%{http_code}" "http://${HostName}/pva-api/inventory-edit/export?versionNo=202609")
    if ($expCode -ne "200" -or -not (Test-Path $xlsm)) {
        throw "inventory-edit/export failed: HTTP $expCode"
    }
    if (-not (Test-XlsmContentTypes -Path $xlsm)) {
        throw "exported xlsm Content_Types invalid (duplicate bin or missing vba part)"
    }
    $sizeKb = [math]::Round((Get-Item $xlsm).Length / 1KB, 1)
    Write-Host "  Excel export OK (${sizeKb} KB, Content_Types valid)" -ForegroundColor Green
}

$cfg = Read-DeployConfig
Test-DeployConfigReady -Config $cfg -RequireSsh
$remoteDir = $cfg["REMOTE_DIR"]
$remoteJar = $cfg["REMOTE_PVA_JAR"]
$hostName = $cfg["REMOTE_IP"]
$stagingDir = Join-Path $ScriptsDir "staging"
if (-not (Test-Path $stagingDir)) { New-Item -ItemType Directory -Force -Path $stagingDir | Out-Null }

Write-Host ""
Write-Host "========================================" -ForegroundColor Cyan
Write-Host " deploy-pva (build + upload + verify)" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan

if ($SkipBuild) {
    $jarPath = [string]$cfg["PVA_JAR_PATH"]
    if (-not (Test-Path -LiteralPath $jarPath)) { throw "jar not found: $jarPath" }
    Write-Host "skip mvn, use $jarPath" -ForegroundColor Gray
} else {
    $jarPath = Build-PvaJar -Config $cfg
}
$jarInfo = Get-Item -LiteralPath $jarPath
Write-Host "jar: $($jarInfo.FullName) ($([math]::Round($jarInfo.Length/1MB, 1)) MB)" -ForegroundColor Gray

$localSh = Join-Path $ScriptsDir "restart-pva-remote.sh"
$stagingSh = Write-UnixTextFile -SourcePath $localSh -DestPath (Join-Path $stagingDir "restart-pva-remote.sh")
$remoteSh = "$remoteDir/scripts/restart-pva-remote.sh"

Connect-RemoteSession -Config $cfg
try {
    Write-Host "upload jar + restart script ..." -ForegroundColor Yellow
    Copy-ToRemote -Config $cfg -LocalPath $jarPath -RemotePath $remoteJar
    Copy-ToRemote -Config $cfg -LocalPath $stagingSh -RemotePath $remoteSh
    Write-Host "restart pva-service (kill port 8082 + verify) ..." -ForegroundColor Yellow
    try {
        $out = Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteSh && DEPLOY_DIR=$remoteDir bash $remoteSh"
        if ($out) { Write-Host $out }
        if ($out -match "\[restart-pva\] ERROR:") {
            throw "remote restart failed; see output above"
        }
    } catch {
        Write-Host $_.Exception.Message -ForegroundColor Red
        throw
    }
} finally {
    Disconnect-RemoteSession
}

Write-Host "verify production ..." -ForegroundColor Yellow
Verify-PvaServer -HostName $hostName -StagingDir $stagingDir

Write-Host ""
Write-Host "OK PVA deployed and verified" -ForegroundColor Green
Write-Host "  page:   http://$hostName/pvaInventoryEdit/" -ForegroundColor Cyan
Write-Host "  export: http://$hostName/pva-api/inventory-edit/export?versionNo=202609" -ForegroundColor Cyan
