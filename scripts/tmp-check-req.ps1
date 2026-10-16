Get-NetTCPConnection -LocalPort 8081 -ErrorAction SilentlyContinue |
  Group-Object State |
  ForEach-Object { Write-Host "$($_.Name): $($_.Count)" }
Get-NetTCPConnection -LocalPort 8081 -State Established -ErrorAction SilentlyContinue |
  Format-Table LocalAddress,LocalPort,RemoteAddress,RemotePort,OwningProcess -AutoSize
# 进程 CPU
$p = Get-Process -Id 133328 -ErrorAction SilentlyContinue
if (-not $p) {
  Get-CimInstance Win32_Process -Filter "Name='java.exe'" | ForEach-Object {
    if ($_.CommandLine -match 'poi-service') {
      Write-Host "PID=$($_.ProcessId)"
      $p = Get-Process -Id $_.ProcessId
    }
  }
}
if ($p) {
  Write-Host "CPU=$($p.CPU) WS_MB=$([math]::Round($p.WorkingSet64/1MB,1)) "
}
# log size
$log = Get-ChildItem 'D:\report' -Directory | ForEach-Object {
  $path = Join-Path $_.FullName 'scripts\logs\poi-service.log'
  if (Test-Path $path) { Get-Item $path }
} | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Write-Host "logLen=$($log.Length) logTime=$($log.LastWriteTime)"
Get-Content $log.FullName -Tail 15
