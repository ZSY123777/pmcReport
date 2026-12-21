# 确保 poi-service(8081) + pva-service(8082) 同时在线（只重启挂掉的）
# 用法: .\ensure-both-services.ps1
# 含 nginx/agent/开机 cron 请用: .\ensure-prod-services.ps1 [-InstallWatchdogCron]
$ErrorActionPreference = "Stop"
Write-Host "ensure-both-services (poi :8081 + pva :8082)" -ForegroundColor Cyan
. "$PSScriptRoot\lib-config.ps1"
. "$PSScriptRoot\lib-remote.ps1"

function Write-UnixTextFile {
    param([string]$SourcePath, [string]$DestPath)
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

$remoteDir = $cfg["REMOTE_DIR"]
$hostName = $cfg["REMOTE_IP"]
$remoteScriptDir = "$remoteDir/scripts"

$scripts = @(
    "restart-poi-remote.sh",
    "restart-pva-remote.sh",
    "lib-pva-autofetch-env.sh",
    "ensure-both-services-remote.sh"
)

Connect-RemoteSession -Config $cfg
try {
    foreach ($name in $scripts) {
        $local = Join-Path $PSScriptRoot $name
        $staging = Write-UnixTextFile -SourcePath $local -DestPath (Join-Path $stagingDir $name)
        Copy-ToRemote -Config $cfg -LocalPath $staging -RemotePath "$remoteScriptDir/$name"
    }
    $out = Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteScriptDir/ensure-both-services-remote.sh $remoteScriptDir/restart-poi-remote.sh $remoteScriptDir/restart-pva-remote.sh && DEPLOY_DIR=$remoteDir SCRIPT_DIR=$remoteScriptDir bash $remoteScriptDir/ensure-both-services-remote.sh"
    if ($out) { Write-Host $out }

    $poi = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/test/health")
    $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
    $plist = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/project-list?mc=admin")
    Write-Host "via nginx: poi=$poi pva-health=$pva project-list=$plist" -ForegroundColor $(if ($poi -eq "200" -and $pva -eq "200" -and $plist -eq "200") { "Green" } else { "Red" })
    if ($poi -ne "200" -or $pva -ne "200") {
        throw "services still unhealthy after ensure-both"
    }
    Write-Host "OK poi + pva both up" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
