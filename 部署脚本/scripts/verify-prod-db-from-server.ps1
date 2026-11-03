# 在正式机上核查：进程 pid、secrets 密码长度、日志里当前 pid 是否还有 18456
$ErrorActionPreference = "Stop"
Write-Host "verify-prod-db-from-server" -ForegroundColor Cyan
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
echo "=== listeners ==="
ss -ltnp 2>/dev/null | grep -E ':8081|:8082' || true
echo "=== java jars ==="
pgrep -af 'poi-service.jar|pva-service.jar' || true
echo "=== secrets password lens ==="
f="`$DEPLOY_DIR/local-app-secrets.env"
python3 - "`$f" <<'PY'
import sys
path=sys.argv[1]
kv={}
for line in open(path, encoding="utf-8", errors="replace"):
    line=line.strip().strip("\r")
    if not line or line.startswith("#") or "=" not in line: continue
    k,v=line.split("=",1)
    kv[k.strip()]=v
for k in ["POI_DB_USER","POI_DB_PASSWORD","PVA_DB_USER","PVA_DB_PASSWORD","MTR_DB_USER","MTR_DB_PASSWORD"]:
    v=kv.get(k,"")
    print(f"{k}: len={len(v)}" if "PASSWORD" in k else f"{k}: {v}")
PY
echo "=== pva log: listener pid vs 18456 ==="
PVA_PID=`$(ss -ltnp 2>/dev/null | grep ':8082 ' | sed -n 's/.*pid=\([0-9][0-9]*\).*/\1/p' | head -1 || true)
echo "pva_listener_pid=`$PVA_PID"
echo "all pva jars:"
pgrep -af '[p]va-service\.jar' || true
if [[ -n "`$PVA_PID" && -f "`$DEPLOY_DIR/logs/pva-service.log" ]]; then
  echo "lines for current pid:"
  grep " `$PVA_PID " "`$DEPLOY_DIR/logs/pva-service.log" | grep -E 'ERROR|Started|18456|login|OK' | tail -n 20 || echo "(no matching lines)"
  echo "last 18456 in file (any pid):"
  grep "18456" "`$DEPLOY_DIR/logs/pva-service.log" | tail -n 3 || echo "(none)"
fi
echo "=== poi log: current pid vs 18456 ==="
POI_PID=`$(pgrep -f '[p]oi-service.jar' | head -1 || true)
echo "poi_pid=`$POI_PID"
if [[ -n "`$POI_PID" && -f "`$DEPLOY_DIR/logs/poi-service.log" ]]; then
  grep " `$POI_PID " "`$DEPLOY_DIR/logs/poi-service.log" | grep -E 'ERROR|Started|18456|login|BudgetDB|ProjMTR' | tail -n 20 || echo "(no matching lines)"
fi
"@

$localSh = Join-Path $staging "verify-prod-db.sh"
[IO.File]::WriteAllText($localSh, ($sh -replace "`r`n", "`n" -replace "`r", "`n"), (New-Object System.Text.UTF8Encoding $false))

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $localSh -RemotePath "$remoteDir/scripts/verify-prod-db.sh"
    Invoke-RemoteCommand -Config $cfg -Command "bash $remoteDir/scripts/verify-prod-db.sh"
    $poi = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/test/health")
    $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
    Write-Host "via nginx: poi=$poi pva=$pva" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
