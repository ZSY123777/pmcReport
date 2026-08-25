$ErrorActionPreference = "Stop"
$ROOT = Split-Path -Parent $PSScriptRoot
. "$PSScriptRoot\stop_local.ps1"

Write-Host "========================================"
Write-Host " 一键 Demo：启动 -> 跑 portal 工单 -> 自动清理"
Write-Host " 日常等指令下发请只用 start_local.ps1"
Write-Host "========================================"
Write-Host ""

$code = 0
try {
  & "$ROOT\scripts\start_local.ps1"
  Start-Sleep -Seconds 3

  $py = "$ROOT\ubuntu-agent\.venv\Scripts\python.exe"
  if (!(Test-Path $py)) {
    throw "python not found: $py"
  }

  & $py "$ROOT\scripts\run_portal_workorder_demo.py"
  $code = $LASTEXITCODE
} finally {
  Stop-AgentLocal -IncludeChrome
  exit $code
}
