$ErrorActionPreference = 'Stop'
$zip = Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*.zip' |
  Sort-Object Length -Descending |
  Select-Object -First 1
Write-Host "REIMPORT: $($zip.FullName)"
$src = [uri]::EscapeDataString($zip.FullName)
$sw = [Diagnostics.Stopwatch]::StartNew()
# curl.exe long timeout; -g disable glob
& curl.exe -sS -g -X POST --max-time 7200 `
  -H "Content-Type: application/x-www-form-urlencoded" `
  --data "dataDate=2026-10-15&source=$src" `
  "http://127.0.0.1:8081/poi-api/materialStockExport/importByPath"
Write-Host ""
$sw.Stop()
Write-Host "ELAPSED_SEC=$([math]::Round($sw.Elapsed.TotalSeconds,1))"
$dates = & curl.exe -sS --max-time 60 "http://127.0.0.1:8081/poi-api/materialStockExport/dates"
Write-Host "DATES_AFTER: $dates"
