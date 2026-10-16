# 远程重启 poi-service（登录页 502 / 已注册用户列表失败）
$ErrorActionPreference = "Stop"
Write-Host "restart-poi-prod.ps1 (upload restart-poi-remote.sh -> server)" -ForegroundColor Cyan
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
$stagingDir = Join-Path $PSScriptRoot "staging"
if (-not (Test-Path $stagingDir)) { New-Item -ItemType Directory -Force -Path $stagingDir | Out-Null }

$localSh = Join-Path $PSScriptRoot "restart-poi-remote.sh"
$stagingSh = Write-UnixTextFile -SourcePath $localSh -DestPath (Join-Path $stagingDir "restart-poi-remote.sh")
$remoteDir = $cfg["REMOTE_DIR"]
$remoteSh = "$remoteDir/scripts/restart-poi-remote.sh"
$hostName = $cfg["REMOTE_IP"]

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $stagingSh -RemotePath $remoteSh
    Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteSh && DEPLOY_DIR=$remoteDir bash $remoteSh"

    $health = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/test/health")
    $users = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/file-vault/auth/usernames")
    if ($health -ne "200") { throw "nginx -> poi-api/test/health failed: HTTP $health" }
    if ($users -ne "200") { throw "nginx -> file-vault/auth/usernames failed: HTTP $users" }

    $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
    if ($pva -ne "200") {
        Write-Host "WARN: pva-api health=$pva after poi restart; bringing pva back ..." -ForegroundColor Yellow
        foreach ($name in @("lib-pva-autofetch-env.sh", "restart-pva-remote.sh")) {
            $pvaSh = Join-Path $PSScriptRoot $name
            $stagingPva = Write-UnixTextFile -SourcePath $pvaSh -DestPath (Join-Path $stagingDir $name)
            Copy-ToRemote -Config $cfg -LocalPath $stagingPva -RemotePath "$remoteDir/scripts/$name"
        }
        Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteDir/scripts/restart-pva-remote.sh && DEPLOY_DIR=$remoteDir bash $remoteDir/scripts/restart-pva-remote.sh"
        $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
        if ($pva -ne "200") { throw "pva-api still down after auto-restart: HTTP $pva" }
    }

    Write-Host "OK poi-service via nginx: health=$health usernames=$users pva=$pva" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
