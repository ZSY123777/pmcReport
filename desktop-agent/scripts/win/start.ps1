$ErrorActionPreference = "Stop"
# scripts/win -> desktop-agent 根目录
$ROOT = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$REPORT_ROOT = Split-Path -Parent $ROOT
. (Join-Path $PSScriptRoot "stop.ps1")

Stop-AgentLocal -IncludeChrome

function Stop-Port([int]$port) { Stop-AgentPort $port }

function Wait-Health {
  param(
    [string]$Url,
    [string]$Name,
    [int]$TimeoutSec = 30
  )
  $deadline = (Get-Date).AddSeconds($TimeoutSec)
  while ((Get-Date) -lt $deadline) {
    try {
      return Invoke-RestMethod -Uri $Url -TimeoutSec 5
    } catch {
      Start-Sleep -Seconds 1
    }
  }
  throw "$Name not ready at $Url within ${TimeoutSec}s. Process may have crashed on startup."
}

function Ensure-PythonDeps {
  param(
    [string]$Label,
    [string]$PythonExe,
    [string]$Requirements
  )
  & $PythonExe -c "import fastapi" 2>$null
  if ($LASTEXITCODE -ne 0) {
    Write-Host "Installing $Label dependencies (first run) ..."
    & (Join-Path (Split-Path $PythonExe) "pip.exe") install -r $Requirements
    if ($LASTEXITCODE -ne 0) {
      throw "Failed to install $Label dependencies from $Requirements"
    }
  }
}

$executorPy = Join-Path $ROOT "windows-executor\.venv\Scripts\python.exe"
$agentPy = Join-Path $ROOT "ubuntu-agent\.venv\Scripts\python.exe"
$executorDir = Join-Path $ROOT "windows-executor"
$agentDir = Join-Path $ROOT "ubuntu-agent"
$maaRpaDir = Join-Path $ROOT "maa-rpa"
$nodeExe = (Get-Command node -ErrorAction Stop).Source

if (!(Test-Path $executorPy)) {
  throw "Missing venv: $executorPy`nRun: cd $executorDir; python -m venv .venv; pip install -r requirements.txt"
}
if (!(Test-Path $agentPy)) {
  throw "Missing venv: $agentPy`nRun: cd $agentDir; python -m venv .venv; pip install -r requirements.txt"
}

Ensure-PythonDeps -Label "windows-executor" -PythonExe $executorPy -Requirements (Join-Path $executorDir "requirements.txt")
Ensure-PythonDeps -Label "ubuntu-agent" -PythonExe $agentPy -Requirements (Join-Path $agentDir "requirements.txt")

Write-Host "[0/2] Preparing data directories ..."
$dirs = @(
  (Join-Path $ROOT "data\staging"),
  (Join-Path $ROOT "data\downloads"),
  (Join-Path $ROOT "data\chrome-profile")
)
foreach ($d in $dirs) { New-Item -ItemType Directory -Force -Path $d | Out-Null }

Write-Host "[1/2] Starting Windows Executor on :18080 ..."
Stop-Port 18080
Start-Process -FilePath $executorPy -ArgumentList "main.py" -WorkingDirectory $executorDir -WindowStyle Minimized
Start-Sleep -Seconds 2

Write-Host "[2/2] Starting Ubuntu Agent on :18081 ..."
Stop-Port 18081
Start-Process -FilePath $agentPy -ArgumentList "main.py", "--serve" -WorkingDirectory $agentDir -WindowStyle Minimized
Start-Sleep -Seconds 3

$exec = Wait-Health -Url "http://127.0.0.1:18080/health" -Name "Windows Executor" -TimeoutSec 30
$agent = Wait-Health -Url "http://127.0.0.1:18081/health" -Name "Ubuntu Agent" -TimeoutSec 30
Write-Host "Executor ok=$($exec.ok) playwright=$($exec.playwright)"
Write-Host "Agent ok=$($agent.ok) windows=$($agent.windows.ok)"

Write-Host "[3/3] Starting Maa RPA engine on :18082 ..."
Stop-Port 18082
Start-Process -FilePath $nodeExe -ArgumentList "backend/server.js" -WorkingDirectory $maaRpaDir -WindowStyle Minimized
Start-Sleep -Seconds 2
$maa = Wait-Health -Url "http://127.0.0.1:18082/api/health" -Name "Maa RPA" -TimeoutSec 30
Write-Host "MaaRpa ok=$($maa.ok)"

Write-Host ""
Write-Host "========================================"
Write-Host " Agent ready. Waiting for commands."
Write-Host " No demo will run automatically."
Write-Host "========================================"
Write-Host ""
Write-Host "Dispatch:"
Write-Host "  1) Debug UI: http://localhost:8081/poi-api/agent-command-debug.html"
Write-Host "  2) API:      POST http://localhost:8081/poi-api/agent/commands"
Write-Host ""
Write-Host "Stop Agent:"
Write-Host "  python $ROOT\run.py stop"
Write-Host "  powershell -ExecutionPolicy Bypass -File $ROOT\stop.ps1"
Write-Host ""
Write-Host "Start poi-service separately:"
Write-Host "  cd $REPORT_ROOT\poi-service"
Write-Host "  mvn spring-boot:run"
Write-Host ""
Write-Host "This window can be closed. Agent keeps running in background."
