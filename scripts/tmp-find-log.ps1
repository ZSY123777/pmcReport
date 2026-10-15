$ErrorActionPreference = 'Continue'
Get-ChildItem 'D:\report' -Directory | ForEach-Object {
  $logs = Join-Path $_.FullName 'scripts\logs'
  if (Test-Path $logs) {
    Write-Host "LOGDIR: $logs"
    Get-ChildItem $logs | Sort-Object LastWriteTime -Descending | Select-Object -First 10 Name, Length, LastWriteTime | Format-Table -AutoSize
    $log = Join-Path $logs 'poi-service.log'
    $err = Join-Path $logs 'poi-service.log.err'
    if (Test-Path $log) {
      Write-Host '=== poi-service.log tail ==='
      Get-Content $log -Tail 80
    }
    if (Test-Path $err) {
      Write-Host '=== poi-service.log.err tail ==='
      Get-Content $err -Tail 40
    }
  }
}
Write-Host '=== java processes ==='
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Select-Object ProcessId, CommandLine | Format-List
