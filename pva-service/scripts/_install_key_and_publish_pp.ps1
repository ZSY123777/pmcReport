# Interactive: install SSH pubkey once, then publish plaintext PP template.
$ErrorActionPreference = "Stop"
$PvaDir = Split-Path $PSScriptRoot -Parent
$RepoRoot = Split-Path $PvaDir -Parent
$lib = Get-ChildItem -Path $RepoRoot -Recurse -Filter "lib-config.ps1" -ErrorAction SilentlyContinue |
    Where-Object { $_.DirectoryName -match "scripts$" } |
    Select-Object -First 1
if (-not $lib) { throw "lib-config.ps1 not found" }
$ScriptsDir = $lib.Directory.FullName
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

$config = Read-DeployConfig
$keyPath = $config["SSH_KEY_PATH"]
if (-not $keyPath -or -not (Test-Path $keyPath)) {
    $keyPath = Join-Path $env:USERPROFILE ".ssh\id_ed25519"
}
$pubPath = "$keyPath.pub"
if (-not (Test-Path $pubPath)) { throw "missing pubkey $pubPath" }
$pub = (Get-Content $pubPath -Raw).Trim()
$target = "$($config.REMOTE_USER)@$($config.REMOTE_IP)"

Write-Host "=== 1) Install SSH pubkey on $target (enter Ubuntu password once) ===" -ForegroundColor Cyan
$remoteCmd = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && grep -qxF '$pub' ~/.ssh/authorized_keys 2>/dev/null || echo '$pub' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys && echo SSH_KEY_OK"
& ssh -o StrictHostKeyChecking=accept-new $target $remoteCmd
if ($LASTEXITCODE -ne 0) { throw "ssh key install failed" }

Write-Host "=== 2) Test key login ===" -ForegroundColor Cyan
& ssh -i $keyPath -o BatchMode=yes -o StrictHostKeyChecking=accept-new $target "echo ok"
if ($LASTEXITCODE -ne 0) { throw "key login still failing" }

Write-Host "=== 3) Publish plain PP template ===" -ForegroundColor Cyan
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "publish-pp-template-to-remote.ps1")
if ($LASTEXITCODE -ne 0) { throw "publish failed" }

Write-Host "=== 4) Verify export API ===" -ForegroundColor Cyan
python -c "import urllib.request; u='http://10.162.122.141/pva-api/prod-demand-plan/export?mc=superuser&scope=full&versionNo=202610W4'; d=urllib.request.urlopen(u,timeout=300).read(); print('len',len(d),'head',list(d[:4]), 'OK' if d[:2]==b'PK' else d[:200].decode('utf-8','replace'))"

Write-Host "DONE. Press Enter to close." -ForegroundColor Green
[void][Console]::ReadLine()
