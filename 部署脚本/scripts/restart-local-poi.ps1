# 本地启动 poi-service(:8081)，供登录等接口使用
$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$LogDir = Join-Path $ScriptsDir "logs"
if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Force -Path $LogDir | Out-Null }

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

$cfg = Read-DeployConfig
$port = if ($cfg["POI_SERVICE_PORT"]) { [int]$cfg["POI_SERVICE_PORT"] } else { 8081 }
$jarName = if ($cfg["BACKEND_JAR_NAME"]) { $cfg["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
$jar = Join-Path $cfg["BACKEND_DIR"] (Join-Path "target" $jarName)

Write-Host "== stop poi-service :$port ==" -ForegroundColor Cyan
Stop-PortListeners -Ports @($port)
Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -match "poi-service" } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
Start-Sleep -Seconds 2

if (Test-Path -LiteralPath $jar) {
    Write-Host "== start poi-service (existing jar) ==" -ForegroundColor Cyan
    Start-BackendJarSilent -Config $cfg -JarPath $jar -LogDir $LogDir
} else {
    Write-Host "== build + start poi-service ==" -ForegroundColor Cyan
    Start-PoiServiceSilent -Config $cfg -LogDir $LogDir
}

Wait-HttpOk -Url "http://127.0.0.1:$port/poi-api/test/health" -Name "poi-service :$port" -TimeoutSec 120
Write-Host ""
Write-Host "OK poi-service" -ForegroundColor Green
Write-Host "  poi-api: http://127.0.0.1:$port/poi-api/test/health" -ForegroundColor Cyan
