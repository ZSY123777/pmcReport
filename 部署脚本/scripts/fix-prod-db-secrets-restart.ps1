# 只修正式库连接：合并 DB 密码到远端 local-app-secrets.env，然后重启 poi/pva。
# 不上传业务 jar、不发前端、不带飞书登录改动。
# 用法: .\fix-prod-db-secrets-restart.ps1
$ErrorActionPreference = "Stop"
Write-Host "fix-prod-db-secrets-restart (DB secrets merge + restart, no jar)" -ForegroundColor Cyan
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
$stagingDir = Join-Path $PSScriptRoot "staging"
if (-not (Test-Path $stagingDir)) { New-Item -ItemType Directory -Force -Path $stagingDir | Out-Null }

# 仅 DB 相关键（用 python 合并，避免 sed 弄坏 JDBC URL；保留远端飞书等其它配置）
$dbFragment = @"
POI_DB_URL=jdbc:sqlserver://10.168.0.104:1433;databaseName=ProjMTR;encrypt=false;trustServerCertificate=true
POI_DB_USER=ProjmtrUser
POI_DB_PASSWORD=ProjmtrUser2025
PVA_DB_URL=jdbc:sqlserver://10.168.0.104:1433;databaseName=ProjMTR;encrypt=false;trustServerCertificate=true
PVA_DB_USER=ProjmtrUser
PVA_DB_PASSWORD=ProjmtrUser2025
MTR_DB_URL=jdbc:sqlserver://10.168.0.93:1433;databaseName=MTRDB_V2;encrypt=false;trustServerCertificate=true
MTR_DB_USER=ProjmtrUser
MTR_DB_PASSWORD=fmhPJgb1
"@
$dbFragmentPath = Join-Path $stagingDir "db-secrets-fragment.env"
[IO.File]::WriteAllText($dbFragmentPath, ($dbFragment -replace "`r`n", "`n" -replace "`r", "`n"), (New-Object System.Text.UTF8Encoding $false))

$mergePy = @'
#!/usr/bin/env python3
import os, sys
deploy = os.environ.get("DEPLOY_DIR") or sys.argv[1]
frag = sys.argv[2]
path = os.path.join(deploy, "local-app-secrets.env")
os.makedirs(deploy, exist_ok=True)

def parse(text):
    order, kv, comments = [], {}, []
    for raw in text.splitlines():
        line = raw.rstrip("\r")
        if not line.strip() or line.lstrip().startswith("#"):
            comments.append(("c", line))
            continue
        if "=" not in line:
            comments.append(("c", line))
            continue
        k, v = line.split("=", 1)
        k = k.strip()
        if not k:
            continue
        if k not in kv:
            order.append(k)
        kv[k] = v
        comments.append(("k", k))
    return order, kv, comments

base = ""
if os.path.isfile(path):
    with open(path, "r", encoding="utf-8", errors="replace") as f:
        base = f.read()
with open(frag, "r", encoding="utf-8", errors="replace") as f:
    frag_txt = f.read()

order, kv, _ = parse(base)
f_order, f_kv, _ = parse(frag_txt)
for k, v in f_kv.items():
    if k not in kv:
        order.append(k)
    kv[k] = v

lines = [
    "# local-app-secrets.env (merged; DB keys refreshed, other keys preserved)",
]
for k in order:
    lines.append(f"{k}={kv[k]}")
text = "\n".join(lines) + "\n"
with open(path, "w", encoding="utf-8", newline="\n") as f:
    f.write(text)

def mask(k, v):
    return "***" if "PASSWORD" in k.upper() or "SECRET" in k.upper() else v

print("[merge] wrote", path)
for k in order:
    if k.startswith(("POI_DB_", "PVA_DB_", "MTR_DB_")):
        print(f"  {k}={mask(k, kv[k])} (len={len(kv[k])})")
'@
$mergePyPath = Join-Path $stagingDir "merge-db-secrets.py"
[IO.File]::WriteAllText($mergePyPath, ($mergePy -replace "`r`n", "`n" -replace "`r", "`n"), (New-Object System.Text.UTF8Encoding $false))

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $dbFragmentPath -RemotePath "$remoteDir/scripts/db-secrets-fragment.env"
    Copy-ToRemote -Config $cfg -LocalPath $mergePyPath -RemotePath "$remoteDir/scripts/merge-db-secrets.py"
    Invoke-RemoteCommand -Config $cfg -Command "python3 $remoteDir/scripts/merge-db-secrets.py $remoteDir $remoteDir/scripts/db-secrets-fragment.env"

    foreach ($name in @("lib-app-secrets-env.sh", "restart-poi-remote.sh", "lib-pva-autofetch-env.sh", "restart-pva-remote.sh")) {
        $src = Join-Path $PSScriptRoot $name
        $staged = Write-UnixTextFile -SourcePath $src -DestPath (Join-Path $stagingDir $name)
        Copy-ToRemote -Config $cfg -LocalPath $staged -RemotePath "$remoteDir/scripts/$name"
    }

    Write-Host "restart poi-service ..." -ForegroundColor Yellow
    Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteDir/scripts/restart-poi-remote.sh && DEPLOY_DIR=$remoteDir bash $remoteDir/scripts/restart-poi-remote.sh"
    Write-Host "restart pva-service ..." -ForegroundColor Yellow
    Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteDir/scripts/restart-pva-remote.sh && DEPLOY_DIR=$remoteDir bash $remoteDir/scripts/restart-pva-remote.sh"

    $poi = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/poi-api/test/health")
    $pva = (curl.exe -s -o NUL -w "%{http_code}" "http://${hostName}/pva-api/health")
    if ($poi -ne "200") { throw "poi-api health failed: HTTP $poi" }
    if ($pva -ne "200") { throw "pva-api health failed: HTTP $pva" }
    Write-Host "OK 仅 secrets+重启完成（未发飞书/前端/新 jar）。poi=$poi pva=$pva" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
