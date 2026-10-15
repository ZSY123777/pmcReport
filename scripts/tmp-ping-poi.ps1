try {
  $r = Invoke-WebRequest -Uri 'http://127.0.0.1:8081/poi-api/materialStockExport/dates' -UseBasicParsing -TimeoutSec 15
  Write-Host "STATUS: $($r.StatusCode)"
  Write-Host $r.Content
} catch {
  Write-Host "ERR: $($_.Exception.Message)"
}
Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue |
  Format-Table LocalAddress,LocalPort,OwningProcess -AutoSize
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | ForEach-Object {
  if ($_.CommandLine -match 'poi-service') {
    Write-Host "JAVA PID=$($_.ProcessId) CMD=$($_.CommandLine.Substring(0, [Math]::Min(120, $_.CommandLine.Length)))"
  }
}
