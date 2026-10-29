# Download portable PuTTY into scripts/tools/putty (no admin / no system install)

$ErrorActionPreference = "Stop"
$puttyDir = Join-Path $PSScriptRoot "tools\putty"
$plink = Join-Path $puttyDir "plink.exe"
$pscp = Join-Path $puttyDir "pscp.exe"

if ((Test-Path $plink) -and (Test-Path $pscp)) {
    Write-Host "Portable PuTTY OK: $puttyDir" -ForegroundColor Green
    exit 0
}

Write-Host "Downloading portable PuTTY 0.84 (no install) ..." -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $puttyDir | Out-Null
$zip = Join-Path $env:TEMP "putty-portable.zip"
Invoke-WebRequest -Uri "https://the.earth.li/~sgtatham/putty/0.84/w64/putty.zip" -OutFile $zip -UseBasicParsing
Expand-Archive -Path $zip -DestinationPath $puttyDir -Force
Remove-Item $zip -Force -ErrorAction SilentlyContinue

if (-not (Test-Path $plink)) { throw "plink.exe missing after extract" }
Write-Host "Done: $plink" -ForegroundColor Green
