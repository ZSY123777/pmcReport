$log = Get-ChildItem 'D:\report' -Directory | ForEach-Object {
  $p = Join-Path $_.FullName 'scripts\logs\poi-service.log'
  if (Test-Path $p) { Get-Item $p }
} | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Write-Host "LOG: $($log.FullName) len=$($log.Length)"
Select-String -Path $log.FullName -Pattern '材料库存|暂存|解析进度|导入完成|ERROR|Exception' |
  Select-Object -Last 25 |
  ForEach-Object { $_.Line }
