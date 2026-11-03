# 正式机：配置超管 admin 密码改为 Admin12345（符合大小写+数字），只重启 poi
$ErrorActionPreference = "Stop"
Write-Host "fix-prod-admin-password" -ForegroundColor Cyan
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

$frag = "FILEVAULT_BOOTSTRAP_USERNAME=admin`nFILEVAULT_BOOTSTRAP_PASSWORD=Admin12345`n"
$fragPath = Join-Path $staging "admin-secrets-fragment.env"
[IO.File]::WriteAllText($fragPath, $frag.Replace("`r`n", "`n"), (New-Object System.Text.UTF8Encoding $false))

$mergePy = @'
#!/usr/bin/env python3
import os, sys
deploy = sys.argv[1]
frag = sys.argv[2]
path = os.path.join(deploy, "local-app-secrets.env")
os.makedirs(deploy, exist_ok=True)

def parse(text):
    order, kv = [], {}
    for raw in text.splitlines():
        line = raw.rstrip("\r")
        if not line.strip() or line.lstrip().startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        k = k.strip()
        if not k:
            continue
        if k not in kv:
            order.append(k)
        kv[k] = v
    return order, kv

base = open(path, encoding="utf-8", errors="replace").read() if os.path.isfile(path) else ""
order, kv = parse(base)
_, f_kv = parse(open(frag, encoding="utf-8", errors="replace").read())
for k, v in f_kv.items():
    if k not in kv:
        order.append(k)
    kv[k] = v
lines = ["# local-app-secrets.env (merged)"]
for k in order:
    lines.append(f"{k}={kv[k]}")
open(path, "w", encoding="utf-8", newline="\n").write("\n".join(lines) + "\n")
print("[merge] wrote", path)
for k in ("FILEVAULT_BOOTSTRAP_USERNAME", "FILEVAULT_BOOTSTRAP_PASSWORD"):
    v = kv.get(k, "")
    print(f"  {k}: len={len(v)}" if "PASSWORD" in k else f"  {k}: {v}")
'@
$mergePyPath = Join-Path $staging "merge-admin-secrets.py"
[IO.File]::WriteAllText($mergePyPath, ($mergePy -replace "`r`n", "`n"), (New-Object System.Text.UTF8Encoding $false))

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $fragPath -RemotePath "$remoteDir/scripts/admin-secrets-fragment.env"
    Copy-ToRemote -Config $cfg -LocalPath $mergePyPath -RemotePath "$remoteDir/scripts/merge-admin-secrets.py"
    Invoke-RemoteCommand -Config $cfg -Command "python3 $remoteDir/scripts/merge-admin-secrets.py $remoteDir $remoteDir/scripts/admin-secrets-fragment.env"

    $libStaged = Write-UnixTextFile -SourcePath (Join-Path $PSScriptRoot "lib-app-secrets-env.sh") -DestPath (Join-Path $staging "lib-app-secrets-env.sh")
    $restartStaged = Write-UnixTextFile -SourcePath (Join-Path $PSScriptRoot "restart-poi-remote.sh") -DestPath (Join-Path $staging "restart-poi-remote.sh")
    Copy-ToRemote -Config $cfg -LocalPath $libStaged -RemotePath "$remoteDir/scripts/lib-app-secrets-env.sh"
    Copy-ToRemote -Config $cfg -LocalPath $restartStaged -RemotePath "$remoteDir/scripts/restart-poi-remote.sh"
    Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteDir/scripts/restart-poi-remote.sh && DEPLOY_DIR=$remoteDir bash $remoteDir/scripts/restart-poi-remote.sh"

    Start-Sleep -Seconds 3
    $bodyFile = Join-Path $staging "login-admin.json"
    [IO.File]::WriteAllText($bodyFile, '{"username":"admin","password":"Admin12345"}', (New-Object System.Text.UTF8Encoding $false))
    $resp = curl.exe -s --connect-timeout 15 -X POST "http://${hostName}/poi-api/file-vault/auth/login" -H "Content-Type: application/json" --data-binary "@$bodyFile"
    Write-Host "login probe: $resp" -ForegroundColor Cyan
    if ($resp -notmatch '"code"\s*:\s*200') {
        throw "admin/Admin12345 登录仍失败"
    }
    Write-Host "OK 正式环境 admin / Admin12345" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
