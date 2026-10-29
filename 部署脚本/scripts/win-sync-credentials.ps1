# [Win] 同步 deploy.config 凭证到本地 desktop-agent（不上传）

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot

. (Join-Path $ScriptsDir "lib-config.ps1")

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh:$false
if (-not (Test-HasIportalPassword -Config $config)) {
    throw "deploy.config 中 IPORTAL_PASSWORD 为空，无法同步凭证"
}

$secrets = Join-Path $config["AGENT_DIR"] "data\secrets.env"
Write-AgentSecretsFile -Config $config -TargetPath $secrets
Write-Host "已写入 $secrets" -ForegroundColor Green

$py = Join-Path $config["AGENT_DIR"] "windows-executor\.venv\Scripts\python.exe"
if (Test-Path $py) {
    & $py -c @"
import keyring
keyring.set_password('desktop-agent', 'IPORTAL_PASSWORD', r'''$($config['IPORTAL_PASSWORD'])''')
fv = r'''$($config['FILEVAULT_PASSWORD'])'''
if fv:
    keyring.set_password('desktop-agent', 'FILEVAULT_PASSWORD', fv)
print('keyring updated')
"@
    Write-Host "已写入 Windows keyring (desktop-agent)" -ForegroundColor Green
} else {
    Write-Host "未找到 windows-executor venv，跳过 keyring" -ForegroundColor Yellow
}
