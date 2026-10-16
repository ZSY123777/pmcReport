$ErrorActionPreference = 'Stop'
# stop watch if any
Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" | ForEach-Object {
  if ($_.CommandLine -and $_.CommandLine -match 'tmp-watch-dates') {
    Write-Host "STOP watch PID=$($_.ProcessId)"
    Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue
  }
}

$zip = Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*.zip' |
  Sort-Object Length -Descending |
  Select-Object -First 1
Write-Host "SUBMIT: $($zip.FullName)"
$src = [uri]::EscapeDataString($zip.FullName)
$resp = & curl.exe -sS -g -X POST --max-time 30 `
  -H "Content-Type: application/x-www-form-urlencoded" `
  --data "dataDate=2026-10-15&source=$src&async=true" `
  "http://127.0.0.1:8081/poi-api/materialStockExport/importByPath"
Write-Host "RESP: $resp"

Write-Host 'Watching logs/dates for up to 25 min...'
for ($i = 1; $i -le 100; $i++) {
  Start-Sleep -Seconds 15
  try {
    $d = & curl.exe -sS --max-time 20 "http://127.0.0.1:8081/poi-api/materialStockExport/dates"
    Write-Host ("{0} {1}" -f (Get-Date -Format 'HH:mm:ss'), $d)
    if ($d -match '"rowCount"\s*:\s*([0-9]+)') {
      $n = [int64]$Matches[1]
      if ($n -gt 50000) {
        Write-Host "DONE_LARGE rowCount=$n"
        break
      }
    }
  } catch {
    Write-Host ("{0} dates_err" -f (Get-Date -Format 'HH:mm:ss'))
  }
  $log = Get-ChildItem 'D:\report' -Directory | ForEach-Object {
    $p = Join-Path $_.FullName 'scripts\logs\poi-service.log'
    if (Test-Path $p) { Get-Item $p }
  } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
  if ($log) {
    Select-String -Path $log.FullName -Pattern '材料库存|暂存写入|解析进度|导入完成|异步导入' |
      Select-Object -Last 3 |
      ForEach-Object { Write-Host ("LOG: " + $_.Line) }
  }
}
