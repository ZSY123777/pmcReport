# [Win] 停止 poi-service + pva-service + desktop-agent + 前端 npm run dev

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

$config = Read-DeployConfig
Stop-LocalStack -Config $config
Write-Host "[Win] 已停止全部本地服务" -ForegroundColor Green
