$ErrorActionPreference = 'Continue'
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | ForEach-Object {
  $cmd = $_.CommandLine
  if ($cmd -and ($cmd -match 'poi-service')) {
    Write-Host "KILL PID=$($_.ProcessId)"
    Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue
  }
}
Start-Sleep -Seconds 3
try {
  $listening = Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue
  foreach ($row in $listening) {
    Write-Host "KILL 8081 OwningProcess=$($row.OwningProcess)"
    Stop-Process -Id $row.OwningProcess -Force -ErrorAction SilentlyContinue
  }
} catch {}
Start-Sleep -Seconds 2
Write-Host 'done kill'
