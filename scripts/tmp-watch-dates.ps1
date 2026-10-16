for ($i = 1; $i -le 40; $i++) {
  try {
    $r = Invoke-WebRequest -Uri 'http://127.0.0.1:8081/poi-api/materialStockExport/dates' -UseBasicParsing -TimeoutSec 30
    $j = $r.Content | ConvertFrom-Json
    $row = $j.data[0]
    $proc = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'poi-service' } | Select-Object -First 1
    $p = if ($proc) { Get-Process -Id $proc.ProcessId } else { $null }
    $cpu = if ($p) { [math]::Round($p.CPU, 1) } else { -1 }
    $ws = if ($p) { [math]::Round($p.WorkingSet64/1MB, 1) } else { -1 }
    Write-Host ("{0} rowCount={1} source={2} CPU={3} WS_MB={4}" -f (Get-Date -Format 'HH:mm:ss'), $row.rowCount, $row.sourceFile, $cpu, $ws)
    if ($row.rowCount -gt 10000) {
      Write-Host 'SUCCESS_LARGE_COUNT'
      break
    }
  } catch {
    Write-Host ("{0} ERR {1}" -f (Get-Date -Format 'HH:mm:ss'), $_.Exception.Message)
  }
  Start-Sleep -Seconds 15
}
