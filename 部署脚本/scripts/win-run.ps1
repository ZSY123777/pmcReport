# win-run: stop -> sync -> parallel start (agent + backend + pva + frontend) -> summary
# Agent is always started (do not add SkipAgent).

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$LogDir = Join-Path $ScriptsDir "logs"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh:$false
Write-Host ("  repo:   {0}" -f $config["_REPO_ROOT"]) -ForegroundColor Gray
Write-Host ("  agent:  {0}" -f $config["AGENT_DIR"]) -ForegroundColor Gray

if (-not (Test-Path $LogDir)) {
    New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
}

$port = if ($config["POI_SERVICE_PORT"]) { [int]$config["POI_SERVICE_PORT"] } else { 8081 }

# 缺 local-app-secrets.env 不致命：提示打到主控台；worker 内会再 Import（独立进程）
Import-LocalAppSecrets -ScriptsDir $ScriptsDir

Stop-LocalStack -Config $config
Sync-LocalCredentials -Config $config

Write-DeployStep "parallel start: agent + backend + pva + frontend"
try {
    Assert-AgentVenvReady -Config $config
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
}
Start-WinRunWorker -WorkerScript (Join-Path $ScriptsDir "win-run-worker-agent.ps1") -ScriptsDir $ScriptsDir -LogDir $LogDir -Name "agent"
Start-WinRunWorker -WorkerScript (Join-Path $ScriptsDir "win-run-worker-backend.ps1") -ScriptsDir $ScriptsDir -LogDir $LogDir -Name "backend"
Start-WinRunWorker -WorkerScript (Join-Path $ScriptsDir "win-run-worker-pva.ps1") -ScriptsDir $ScriptsDir -LogDir $LogDir -Name "pva"
Start-WinRunWorker -WorkerScript (Join-Path $ScriptsDir "win-run-worker-frontend.ps1") -ScriptsDir $ScriptsDir -LogDir $LogDir -Name "frontend"

$pvaPort = if ($config["PVA_SERVICE_PORT"]) { [int]$config["PVA_SERVICE_PORT"] } else { 8082 }
$checks = @(
    @{ Name = "executor"; Label = "agent executor"; Url = "http://127.0.0.1:18080/health"; Log = (Join-Path $LogDir "agent-executor.log") }
    @{ Name = "agent"; Label = "agent api"; Url = "http://127.0.0.1:18081/health"; Log = (Join-Path $LogDir "agent-ubuntu.log") }
    @{ Name = "backend"; Label = "poi-service"; Port = $port; Log = (Join-Path $LogDir "poi-service.log") }
    @{ Name = "pva"; Label = "pva-service"; Url = "http://127.0.0.1:$pvaPort/pva-api/health"; Log = (Join-Path $LogDir "pva-service.log") }
    @{ Name = "frontend"; Label = "frontend dev"; Url = "http://127.0.0.1:8091/main/"; Log = (Join-Path $LogDir "frontend-dev.log") }
)

$results = Wait-WinRunParallel -Checks $checks -TimeoutSec 480 -ProgressSec 5
$allOk = Write-WinRunSummary -Results $results -Checks $checks -LogDir $LogDir -Port $port

@(
    "deployed_at=$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')",
    "all_ok=$allOk",
    "frontend=http://localhost:8091/main/",
    "backend=http://localhost:$port/poi-api",
    "pva=http://127.0.0.1:8082/pva-api",
    "logs=$LogDir"
) | Set-Content -Path (Join-Path $LogDir "local-deploy.status.txt") -Encoding UTF8

# 启动完成后后台清旧备份：最多 10 份。不等待、不检查、不汇报。
$cleanupPs1 = Join-Path $ScriptsDir "cleanup-old-backups.ps1"
$rollbackDir = Join-Path $LogDir "rollback"
Start-Process -FilePath "powershell.exe" -WindowStyle Hidden -ArgumentList @(
    "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", $cleanupPs1,
    "-TargetDir", $rollbackDir, "-Keep", "10"
) | Out-Null

if (-not $allOk) { exit 1 }

try {
    . (Join-Path $ScriptsDir "register-local-deploy-version.ps1") -Config $config | Out-Null
} catch {
    Write-Host "warn: local version register failed (non-fatal): $_" -ForegroundColor Yellow
}

exit 0
