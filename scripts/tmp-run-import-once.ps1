$ErrorActionPreference = 'Continue'
$prog = 'D:\report\data\flux-material-stock\import-progress.log'
$tsv = 'D:\report\data\flux-material-stock\2026-10-15\import-staging.tsv'
$rows = 'D:\report\data\flux-material-stock\2026-10-15\import-staging.rows'
if (Test-Path $prog) { Remove-Item $prog -Force }
# 强制全新解析（不续传旧 TSV）
if (Test-Path $tsv) { Remove-Item $tsv -Force }
if (Test-Path $rows) { Remove-Item $rows -Force }

# wait listen
for ($i = 1; $i -le 60; $i++) {
  try {
    $r = Invoke-WebRequest -Uri 'http://127.0.0.1:8081/poi-api/materialStockExport/dates' -UseBasicParsing -TimeoutSec 5
    if ($r.StatusCode -eq 200) { break }
  } catch {}
  Start-Sleep -Seconds 2
}

$zip = Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*.zip' |
  Where-Object { $_.Name -like 'WMS-*' } |
  Sort-Object Length -Descending | Select-Object -First 1
if (-not $zip) {
  $zip = Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*.zip' |
    Sort-Object Length -Descending | Select-Object -First 1
}
$src = [uri]::EscapeDataString($zip.FullName)
Write-Host "SUBMIT $($zip.FullName)"
$resp = & curl.exe -sS -g -X POST --max-time 30 `
  -H "Content-Type: application/x-www-form-urlencoded" `
  --data "dataDate=2026-10-15&source=$src&async=true" `
  "http://127.0.0.1:8081/poi-api/materialStockExport/importByPath"
Write-Host "RESP $resp"

for ($i = 1; $i -le 120; $i++) {
  Start-Sleep -Seconds 15
  $alive = $false
  try {
    if (Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue) { $alive = $true }
  } catch {}
  Write-Host ("---- {0} alive={1} ----" -f (Get-Date -Format 'HH:mm:ss'), $alive)
  if (Test-Path $prog) { Get-Content $prog -Tail 6 | ForEach-Object { Write-Host $_ } }
  else { Write-Host '(no progress)' }
  if ((Test-Path $prog) -and ((Get-Content $prog -Raw) -match 'DONE rows=')) {
    Write-Host 'IMPORT_DONE'
    & curl.exe -sS --max-time 30 "http://127.0.0.1:8081/poi-api/materialStockExport/dates"
    Write-Host ""
    break
  }
  if (-not $alive) {
    Write-Host 'SERVER_DOWN — will rely on resume on next start if TSV exists'
    if (Test-Path $prog) { Get-Content $prog }
    if (Test-Path $tsv) { Write-Host "TSV_SIZE=$((Get-Item $tsv).Length) ROWS_FILE=$(if(Test-Path $rows){Get-Content $rows}else{'none'})" }
    break
  }
}
