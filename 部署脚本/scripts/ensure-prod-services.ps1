# 正式机：nginx + poi + pva + agent 自检/补缺；可选安装 crontab 开机自启
# 用法:
#   .\ensure-prod-services.ps1
#   .\ensure-prod-services.ps1 -InstallWatchdogCron
param(
    [switch]$InstallWatchdogCron,
    # 只装 @reboot，不装 */10 定时（避免与部署窗口重叠；断电后仍会自动拉服务）
    [switch]$WatchdogBootOnly
)

$ErrorActionPreference = "Stop"
Write-Host "ensure-prod-services (nginx + poi + pva + agent)" -ForegroundColor Cyan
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
$remoteAgent = if ($cfg["REMOTE_AGENT_DIR"]) { $cfg["REMOTE_AGENT_DIR"] } else { "/home/l/local/desktop-agent" }
$hostName = $cfg["REMOTE_IP"]
$remoteScriptDir = "$remoteDir/scripts"

$scripts = @(
    "lib-deploy-lock.sh",
    "restart-poi-remote.sh",
    "restart-pva-remote.sh",
    "lib-pva-autofetch-env.sh",
    "ensure-both-services-remote.sh",
    "ubuntu-remote-agent-start.sh",
    "ensure-agent-services-remote.sh",
    "ensure-prod-services-remote.sh",
    "install-prod-watchdog-cron.sh"
)

Connect-RemoteSession -Config $cfg
try {
    foreach ($name in $scripts) {
        $local = Join-Path $PSScriptRoot $name
        if (-not (Test-Path -LiteralPath $local)) { throw "missing local script: $local" }
        $staging = Write-UnixTextFile -SourcePath $local -DestPath (Join-Path $stagingDir $name)
        $remotePath = if ($name -eq "ubuntu-remote-agent-start.sh") { "$remoteAgent/$name" } else { "$remoteScriptDir/$name" }
        Copy-ToRemote -Config $cfg -LocalPath $staging -RemotePath $remotePath
    }

    $chmod = "chmod +x $remoteScriptDir/*.sh $remoteAgent/ubuntu-remote-agent-start.sh 2>/dev/null || true"
    Invoke-RemoteCommand -Config $cfg -Command $chmod | Out-Null

    $run = "DEPLOY_DIR=$remoteDir SCRIPT_DIR=$remoteScriptDir AGENT_DIR=$remoteAgent bash $remoteScriptDir/ensure-prod-services-remote.sh"
    $out = Invoke-RemoteCommand -Config $cfg -Command $run
    if ($out) { Write-Host $out }

    if ($InstallWatchdogCron) {
        $bootOnlyArg = if ($WatchdogBootOnly) { " BOOT_ONLY=1" } else { "" }
        $cronOut = Invoke-RemoteCommand -Config $cfg -Command "DEPLOY_DIR=$remoteDir SCRIPT_DIR=$remoteScriptDir$bootOnlyArg bash $remoteScriptDir/install-prod-watchdog-cron.sh"
        if ($cronOut) { Write-Host $cronOut }
        if ($WatchdogBootOnly) {
            Write-Host "OK watchdog cron: @reboot only (no */10)" -ForegroundColor Green
        } else {
            Write-Host "OK watchdog cron: @reboot + every 10 min (skips while .deploy-in-progress)" -ForegroundColor Green
        }
    } else {
        Write-Host "Tip: -InstallWatchdogCron [@WatchdogBootOnly] for auto ensure after power loss" -ForegroundColor Gray
    }

    $poi = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/test/health")
    $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
    $ports = curl.exe -s "http://${hostName}/poi-api/test/listen-ports" 2>$null
    Write-Host "via nginx: poi=$poi pva=$pva" -ForegroundColor $(if ($poi -eq "200" -and $pva -eq "200") { "Green" } else { "Red" })
    if ($ports) { Write-Host "listen-ports: $ports" -ForegroundColor Gray }
    if ($poi -ne "200" -or $pva -ne "200") {
        throw "poi/pva still unhealthy after ensure-prod"
    }
    Write-Host "OK prod services ensured" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}