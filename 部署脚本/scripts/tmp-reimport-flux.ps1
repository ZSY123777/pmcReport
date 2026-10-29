$ErrorActionPreference = 'Stop'
$zip = Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*.zip' | Select-Object -First 1
if (-not $zip) { throw 'archive zip not found' }
Write-Host "REIMPORT: $($zip.FullName)"
$body = @{
  dataDate = '2026-10-15'
  source   = $zip.FullName
}
$sw = [System.Diagnostics.Stopwatch]::StartNew()
try {
  $r = Invoke-RestMethod -Uri 'http://127.0.0.1:8081/poi-api/materialStockExport/importByPath' `
    -Method Post -Body $body -ContentType 'application/x-www-form-urlencoded' -TimeoutSec 7200
  $sw.Stop()
  Write-Host "ELAPSED_SEC: $($sw.Elapsed.TotalSeconds)"
  $r | ConvertTo-Json -Depth 6
} catch {
  $sw.Stop()
  Write-Host "ELAPSED_SEC: $($sw.Elapsed.TotalSeconds)"
  Write-Host "ERR: $($_.Exception.Message)"
  if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
    Write-Host $_.ErrorDetails.Message
  }
  exit 1
}

$dates = Invoke-RestMethod -Uri 'http://127.0.0.1:8081/poi-api/materialStockExport/dates' -TimeoutSec 60
Write-Host 'DATES_AFTER:'
$dates | ConvertTo-Json -Depth 6
