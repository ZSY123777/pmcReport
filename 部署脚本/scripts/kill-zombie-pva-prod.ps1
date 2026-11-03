# 杀掉正式机上未占 8082 的僵尸 pva 进程（旧 pid 会持续 18456 撞库），必要时再拉起一个干净的 pva
$ErrorActionPreference = "Stop"
Write-Host "kill-zombie-pva-prod" -ForegroundColor Cyan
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
$remoteDir = $cfg["REMOTE_DIR"]
$hostName = $cfg["REMOTE_IP"]
$staging = Join-Path $PSScriptRoot "staging"
if (-not (Test-Path $staging)) { New-Item -ItemType Directory -Force -Path $staging | Out-Null }

$sh = @"
#!/usr/bin/env bash
set -euo pipefail
DEPLOY_DIR="$remoteDir"
echo "=== before ==="
ss -ltnp 2>/dev/null | grep ':8082' || echo "(no 8082 listener)"
pgrep -af '[p]va-service\.jar' || echo "(no pva jar)"

listener=`$(ss -ltnp 2>/dev/null | grep ':8082 ' | sed -n 's/.*pid=\([0-9][0-9]*\).*/\1/p' | head -1)
echo "listener_pid=`${listener:-none}"

echo "=== kill non-listener pva jars ==="
for pid in `$(pgrep -f '[p]va-service\.jar' || true); do
  if [[ -n "`$listener" && "`$pid" == "`$listener" ]]; then
    echo "keep listener `$pid"
    continue
  fi
  echo "kill zombie `$pid"
  kill "`$pid" 2>/dev/null || true
  sleep 1
  kill -9 "`$pid" 2>/dev/null || true
done
sleep 1

echo "=== after kill ==="
pgrep -af '[p]va-service\.jar' || echo "(no pva jar)"
ss -ltnp 2>/dev/null | grep ':8082' || echo "(no 8082 listener)"

# 若 8082 没人听了，用现有 restart 脚本拉起
if ! ss -ltn 2>/dev/null | grep -q ':8082 '; then
  echo "=== 8082 down, restart pva ==="
  chmod +x "`$DEPLOY_DIR/scripts/restart-pva-remote.sh"
  DEPLOY_DIR="`$DEPLOY_DIR" bash "`$DEPLOY_DIR/scripts/restart-pva-remote.sh"
fi

echo "=== final ==="
ss -ltnp 2>/dev/null | grep ':8082' || true
pgrep -af '[p]va-service\.jar' || true
curl -s -o /dev/null -w "health=%{http_code}\n" "http://127.0.0.1:8082/pva-api/health" || true
"@

$localSh = Join-Path $staging "kill-zombie-pva.sh"
[IO.File]::WriteAllText($localSh, ($sh -replace "`r`n", "`n" -replace "`r", "`n"), (New-Object System.Text.UTF8Encoding $false))

# 先上传加固后的 restart 脚本，以备 8082 掉了要重启
$restartStaged = Write-UnixTextFile -SourcePath (Join-Path $PSScriptRoot "restart-pva-remote.sh") -DestPath (Join-Path $staging "restart-pva-remote.sh")

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $restartStaged -RemotePath "$remoteDir/scripts/restart-pva-remote.sh"
    Copy-ToRemote -Config $cfg -LocalPath $localSh -RemotePath "$remoteDir/scripts/kill-zombie-pva.sh"
    Invoke-RemoteCommand -Config $cfg -Command "bash $remoteDir/scripts/kill-zombie-pva.sh"
    $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
    Write-Host "via nginx pva=$pva" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
