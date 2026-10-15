# 启动唯一一台 Windows 解密助手。其他同事只在网页上点抓取，由 Linux 来访问这台机器。
# 本机自用： .\start-bom-decrypt-helper.ps1
# 给服务器调用： .\start-bom-decrypt-helper.ps1 -Lan
# 然后在服务器设置 PVA_BOM_DECRYPT_URL=http://本机局域网IP:18765/latest
param([switch]$Lan)

$ErrorActionPreference = "Stop"
if ($Lan) { $env:PVA_BOM_HELPER_BIND = "0.0.0.0" }
$port = 18765
$listen = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
if ($listen) {
    Write-Host "bom helper already listening on $port"
    exit 0
}
$py = (Get-Command python -ErrorAction SilentlyContinue).Source
if (-not $py) { throw "python not found" }
$script = "D:\new\pmcReport\pva-service\scripts\bom_decrypt_helper.py"
if (-not (Test-Path -LiteralPath $script)) { throw "missing $script" }
Start-Process -FilePath $py -ArgumentList $script -WindowStyle Hidden
Start-Sleep -Seconds 1
Write-Host "started http://127.0.0.1:$port/health"
