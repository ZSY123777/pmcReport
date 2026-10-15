$log = Get-ChildItem 'D:\report' -Directory | ForEach-Object {
  $p = Join-Path $_.FullName 'scripts\logs\poi-service.log'
  if (Test-Path $p) { Get-Item $p }
} | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Write-Host "LOG: $($log.FullName) len=$($log.Length) mtime=$($log.LastWriteTime)"
Get-Content $log.FullName
