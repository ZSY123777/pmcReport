# 远程重启 pva-service（修 502），无需 PuTTY 图形界面
$ErrorActionPreference = "Stop"
Write-Host "restart-pva-prod.ps1 (upload restart-pva-remote.sh -> server)" -ForegroundColor Cyan
. "$PSScriptRoot\lib-config.ps1"
. "$PSScriptRoot\lib-remote.ps1"

function Write-UnixTextFile {
    param(
        [string]$SourcePath,
        [string]$DestPath
    )
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

$cfg = Read-DeployConfig
Test-DeployConfigReady -Config $cfg -RequireSsh
$hostName = $cfg["REMOTE_IP"]
$stagingDir = Join-Path $PSScriptRoot "staging"
if (-not (Test-Path $stagingDir)) { New-Item -ItemType Directory -Force -Path $stagingDir | Out-Null }

$localSh = Join-Path $PSScriptRoot "restart-pva-remote.sh"
$stagingSh = Write-UnixTextFile -SourcePath $localSh -DestPath (Join-Path $stagingDir "restart-pva-remote.sh")
$remoteDir = $cfg["REMOTE_DIR"]
$remoteSh = "$remoteDir/scripts/restart-pva-remote.sh"

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $stagingSh -RemotePath $remoteSh
    Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteSh && DEPLOY_DIR=$remoteDir bash $remoteSh"

    $poi = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/test/health")
    $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
    if ($poi -ne "200") {
        Write-Host "WARN: poi-api health=$poi after pva restart; run .\restart-poi-prod.ps1 or .\ensure-both-services.ps1" -ForegroundColor Yellow
    }
    if ($pva -ne "200") { throw "pva-api health failed: HTTP $pva" }
    Write-Host "OK pva=$pva poi=$poi" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
