Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*' |
  Sort-Object LastWriteTime -Descending |
  Select-Object Name, Length, LastWriteTime |
  Format-Table -AutoSize

Write-Host '--- LOG TAIL ---'
Get-Content 'd:\report\部署脚本\scripts\logs\poi-service.log' -Tail 40
