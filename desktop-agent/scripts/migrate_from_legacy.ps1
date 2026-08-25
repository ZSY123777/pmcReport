# Migrate legacy D:\desktop-agent -> D:\report\desktop-agent
# Run once, then delete D:\desktop-agent manually or use -RemoveLegacy

param(
  [switch]$RemoveLegacy
)

$ErrorActionPreference = "Stop"
$Legacy = "D:\desktop-agent"
$Target = Split-Path -Parent $PSScriptRoot

if ($Target -ne "D:\report\desktop-agent") {
  throw "This script must live under D:\report\desktop-agent\scripts"
}
if (!(Test-Path $Legacy)) {
  Write-Host "Legacy path not found: $Legacy (nothing to migrate)"
  exit 0
}

Write-Host "Migrate: $Legacy -> $Target"
Write-Host ""

# 1) .env
$legacyEnv = Join-Path $Legacy ".env"
$targetEnv = Join-Path $Target ".env"
if (Test-Path $legacyEnv) {
  $text = Get-Content $legacyEnv -Raw -Encoding UTF8
  $text = $text -replace [regex]::Escape($Legacy), $Target
  $text = $text -replace 'D:/desktop-agent', 'D:/report/desktop-agent'
  Set-Content -Path $targetEnv -Value $text -Encoding UTF8 -NoNewline
  Write-Host "[ok] .env migrated"
} elseif (!(Test-Path $targetEnv)) {
  Copy-Item (Join-Path $Target ".env.example") $targetEnv
  Write-Host "[ok] .env created from .env.example"
}

# 2) data (tasks, staging, downloads, chrome-profile)
$legacyData = Join-Path $Legacy "data"
$targetData = Join-Path $Target "data"
if (Test-Path $legacyData) {
  New-Item -ItemType Directory -Force -Path $targetData | Out-Null
  robocopy $legacyData $targetData /E /XO /NFL /NDL /NJH /NJS /nc /ns /np | Out-Null
  if ($LASTEXITCODE -ge 8) { throw "robocopy data failed: exit $LASTEXITCODE" }
  Write-Host "[ok] data migrated"
}

# 3) optional: ubuntu-agent/data if separate
$legacyAgentData = Join-Path $Legacy "ubuntu-agent\data"
$targetAgentData = Join-Path $Target "ubuntu-agent\data"
if (Test-Path $legacyAgentData) {
  New-Item -ItemType Directory -Force -Path $targetAgentData | Out-Null
  robocopy $legacyAgentData $targetAgentData /E /XO /NFL /NDL /NJH /NJS /nc /ns /np | Out-Null
  if ($LASTEXITCODE -ge 8) { throw "robocopy ubuntu-agent/data failed: exit $LASTEXITCODE" }
  Write-Host "[ok] ubuntu-agent/data migrated"
}

Write-Host ""
Write-Host "Migration complete."
Write-Host "Use only: $Target"
Write-Host "Start:  powershell -ExecutionPolicy Bypass -File $Target\run.ps1"
Write-Host "Stop:   powershell -ExecutionPolicy Bypass -File $Target\stop.ps1"

if ($RemoveLegacy) {
  Write-Host ""
  Write-Host "Removing legacy directory: $Legacy"
  Remove-Item -LiteralPath $Legacy -Recurse -Force
  Write-Host "[ok] legacy removed"
} else {
  Write-Host ""
  Write-Host "Legacy still exists. After verifying report path works, delete manually:"
  Write-Host "  Remove-Item -LiteralPath '$Legacy' -Recurse -Force"
  Write-Host "Or rerun: ...\migrate_from_legacy.ps1 -RemoveLegacy"
}
