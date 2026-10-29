# 一次性配置：把本机 SSH 公钥写入 Ubuntu，供版本中控 Web 免密调用 deploy-control.sh
param(
    [string]$ConfigPath
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib-config.ps1")
$config = Read-DeployConfig -ConfigPath $ConfigPath

$keyPath = $config["SSH_KEY_PATH"]
if (-not $keyPath -or -not (Test-Path $keyPath)) {
    $keyPath = Join-Path $env:USERPROFILE ".ssh\id_ed25519"
}
$pubPath = "$keyPath.pub"
if (-not (Test-Path $pubPath)) {
    Write-Host "未找到公钥 $pubPath" -ForegroundColor Red
    Write-Host "先生成: ssh-keygen -t ed25519 -f `"$keyPath`" -N `"`"`"" -ForegroundColor Yellow
    exit 1
}

$target = Get-RemoteTarget -Config $config
$pub = (Get-Content $pubPath -Raw).Trim()
Write-Host "目标: $target" -ForegroundColor Cyan
Write-Host "公钥: $pubPath" -ForegroundColor Gray
Write-Host ""
Write-Host "接下来会提示输入 Ubuntu 用户 $($config.REMOTE_USER) 的 SSH 密码（只需这一次）..." -ForegroundColor Yellow

$remoteCmd = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && grep -qxF '$pub' ~/.ssh/authorized_keys 2>/dev/null || echo '$pub' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys && echo SSH_KEY_OK"
ssh -o StrictHostKeyChecking=accept-new $target $remoteCmd
if ($LASTEXITCODE -ne 0) {
    Write-Host "失败，请检查密码与网络" -ForegroundColor Red
    exit 1
}

Write-Host ""
Write-Host "OK 免密 SSH 已配置。测试:" -ForegroundColor Green
ssh -i $keyPath -o BatchMode=yes -o StrictHostKeyChecking=accept-new $target "echo ok && DEPLOY_DIR=$($config.REMOTE_DIR) bash $($config.REMOTE_DIR)/scripts/deploy-control.sh list | head -c 200"
Write-Host ""
Write-Host "若上面能输出 JSON，重启 win-run 后打开 http://localhost:8091/deployVersion/" -ForegroundColor Green
