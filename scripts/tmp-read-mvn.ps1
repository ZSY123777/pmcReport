$logDir = Get-ChildItem 'D:\report' -Directory | ForEach-Object {
  $p = Join-Path $_.FullName 'scripts\logs\mvn-build.log'
  if (Test-Path $p) { $p }
} | Select-Object -First 1
Write-Host "LOG: $logDir"
Get-Content $logDir -Tail 80
