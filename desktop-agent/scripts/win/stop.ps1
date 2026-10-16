$ErrorActionPreference = "Stop"
# scripts/win -> desktop-agent 根目录
$ROOT = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path

function Stop-AgentPort([int]$port) {
  Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
    ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
}

function Stop-AgentChrome {
  try {
    $profileHint = [regex]::Escape("$ROOT\data\chrome-profile")
    Get-CimInstance Win32_Process -Filter "Name='chrome.exe'" -ErrorAction SilentlyContinue |
      Where-Object { $_.CommandLine -match 'remote-debugging-port=9222|chrome-profile' -or $_.CommandLine -match $profileHint } |
      ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
  } catch {
    # best-effort
  }
}

function Stop-AgentPython {
  try {
    $rootHint = [regex]::Escape($ROOT)
    Get-CimInstance Win32_Process -Filter "Name='python.exe'" -ErrorAction SilentlyContinue |
      Where-Object { $_.CommandLine -match "$rootHint\\windows-executor\\main.py|$rootHint\\ubuntu-agent\\main.py" } |
      ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
  } catch {
    # best-effort
  }
}

function Stop-AgentLocal {
  param(
    [switch]$IncludeChrome
  )
  Write-Host "Stopping Agent services ..."
  Stop-AgentPort 18080
  Stop-AgentPort 18081
  Stop-AgentPort 18082
  Stop-AgentPython
  if ($IncludeChrome) {
    Stop-AgentChrome
  }
  Write-Host "Done."
}

if ($MyInvocation.InvocationName -ne '.') {
  Stop-AgentLocal -IncludeChrome
}
