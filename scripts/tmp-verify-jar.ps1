$jar = 'D:\report\poi-service\target\poi-service.jar'
$tmp = Join-Path $env:TEMP 'flux-cls-check'
if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
New-Item -ItemType Directory -Path $tmp | Out-Null
Push-Location $tmp
& jar xf $jar BOOT-INF/classes/com/poi/service/FluxMaterialStockService.class
$bytes = [IO.File]::ReadAllBytes("$tmp\BOOT-INF\classes\com\poi\service\FluxMaterialStockService.class")
$text = [Text.Encoding]::ASCII.GetString($bytes)
Write-Host "has_stg: $($text.Contains('flux_material_stock_stg'))"
Write-Host "has_promote: $($text.Contains('promoteStaging'))"
Write-Host "has_syncDay: $($text.Contains('syncDayRowCounts'))"
Write-Host "has_ImportSink_table: $($text.Contains('ImportSink'))"
Pop-Location
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | ForEach-Object {
  if ($_.CommandLine -match 'poi-service') {
    $proc = Get-Process -Id $_.ProcessId
    Write-Host "PID=$($_.ProcessId) CPU=$($proc.CPU) WS_MB=$([math]::Round($proc.WorkingSet64/1MB,1))"
  }
}
