try {
  $r = Invoke-WebRequest -Uri 'http://127.0.0.1:8081/poi-api/materialStockExport/dates' -UseBasicParsing -TimeoutSec 20
  Write-Host "DATES: $($r.Content)"
} catch {
  Write-Host "DATES_ERR: $($_.Exception.Message)"
}
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | ForEach-Object {
  if ($_.CommandLine -match 'poi-service') {
    $proc = Get-Process -Id $_.ProcessId
    Write-Host "PID=$($_.ProcessId) CPU=$($proc.CPU) WS_MB=$([math]::Round($proc.WorkingSet64/1MB,1))"
  }
}
