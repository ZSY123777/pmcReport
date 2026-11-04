# 从远端备份/旧 env 恢复 FEISHU_* 到 local-app-secrets.env，并重启 poi（修复全量上传空飞书覆盖）
$ErrorActionPreference = "Stop"
. "$PSScriptRoot\lib-config.ps1"
. "$PSScriptRoot\lib-remote.ps1"

$cfg = Read-DeployConfig
Test-DeployConfigReady -Config $cfg -RequireSsh
$remoteDir = $cfg["REMOTE_DIR"]
$remoteAgent = $cfg["REMOTE_AGENT_DIR"]
$staging = Join-Path $PSScriptRoot "staging"
if (-not (Test-Path $staging)) { New-Item -ItemType Directory -Force -Path $staging | Out-Null }

$remotePy = @'
import glob, os, re, sys
deploy = sys.argv[1]
target = os.path.join(deploy, "local-app-secrets.env")
feishu_keys = (
    "FEISHU_APP_ID", "FEISHU_APP_SECRET", "FEISHU_CHAT_ID",
    "FEISHU_PMC_APP_ID", "FEISHU_PMC_APP_SECRET", "FEISHU_PMC_CHAT_ID",
    "FEISHU_OAUTH_APP_ID", "FEISHU_OAUTH_APP_SECRET",
    "FEISHU_OAUTH_REDIRECT_URI", "FEISHU_OAUTH_FRONTEND_SUCCESS_URL",
    "FEISHU_DM_APP_ID", "FEISHU_DM_APP_SECRET",
)

def parse(text):
    kv = {}
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        kv[k.strip()] = v
    return kv

def score(kv):
    s = 0
    for k in ("FEISHU_OAUTH_APP_ID", "FEISHU_OAUTH_APP_SECRET", "FEISHU_DM_APP_ID", "FEISHU_DM_APP_SECRET"):
        if kv.get(k, "").strip():
            s += 10
    return s

candidates = [target]
candidates += glob.glob(os.path.join(deploy, ".rollback", "local-app-secrets.env*"))
candidates += glob.glob(os.path.join(deploy, "releases", "*", "local-app-secrets.env"))
candidates += glob.glob(os.path.join(deploy, "local-app-secrets.env.bak*"))
agent = os.environ.get("AGENT_DIR") or "/home/l/local/desktop-agent"
for extra in (
    os.path.join(agent, ".env"),
    os.path.join(agent, "data", "secrets.env"),
):
    if os.path.isfile(extra):
        candidates.append(extra)

best_path = None
best_kv = {}
best_score = 0
seen = set()
for path in candidates:
    if not path or path in seen or not os.path.isfile(path):
        continue
    seen.add(path)
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            kv = parse(f.read())
    except OSError:
        continue
    sc = score(kv)
    if sc > best_score:
        best_score = sc
        best_path = path
        best_kv = kv

if best_score <= 0:
    print("NO_FEISHU_BACKUP")
    sys.exit(3)

def parse_order(text):
    order, kv = [], {}
    for raw in text.splitlines():
        line = raw.rstrip("\r")
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if "=" not in line:
            continue
        k, v = line.split("=", 1)
        k = k.strip()
        if not k:
            continue
        if k not in kv:
            order.append(k)
        kv[k] = v
    return order, kv

base = ""
if os.path.isfile(target):
    with open(target, encoding="utf-8", errors="replace") as f:
        base = f.read()
order, kv = parse_order(base)
for k in feishu_keys:
    v = best_kv.get(k, "").strip()
    if v:
        if k not in kv:
            order.append(k)
        kv[k] = v

lines = ["# local-app-secrets.env (feishu restored from " + os.path.basename(best_path) + ")"]
for k in order:
    lines.append(f"{k}={kv[k]}")
text = "\n".join(lines) + "\n"
with open(target, "w", encoding="utf-8", newline="\n") as f:
    f.write(text)
print("RESTORED_FROM=" + best_path)
print("FEISHU_SCORE=" + str(best_score))
'@

$pyPath = Join-Path $staging "restore-feishu-remote.py"
[IO.File]::WriteAllText($pyPath, ($remotePy -replace "`r`n", "`n" -replace "`r", "`n"), (New-Object System.Text.UTF8Encoding $false))

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $pyPath -RemotePath "$remoteDir/scripts/restore-feishu-remote.py"
    $out = Invoke-RemoteCommand -Config $cfg -Command "AGENT_DIR=$remoteAgent python3 $remoteDir/scripts/restore-feishu-remote.py $remoteDir"
    Write-Host $out
    if ($out -match "NO_FEISHU_BACKUP") {
        throw "远端未找到含 FEISHU App ID/Secret 的备份。请在 prod-app-secrets.env 填写 FEISHU_OAUTH_* 或 FEISHU_DM_* 后执行 fix-prod-db-secrets-restart 或重新 ubuntu-run。"
    }
    Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteDir/scripts/restart-poi-remote.sh && DEPLOY_DIR=$remoteDir bash $remoteDir/scripts/restart-poi-remote.sh"
    Write-Host "OK poi restarted; refresh login page for Feishu button." -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
