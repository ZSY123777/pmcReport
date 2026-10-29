$ErrorActionPreference = 'Stop'
$zip = Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*.zip' | Select-Object -First 1
Write-Host "ZIP: $($zip.FullName) $($zip.Length)"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$z = [System.IO.Compression.ZipFile]::OpenRead($zip.FullName)
foreach ($e in $z.Entries) { Write-Host "ENTRY: $($e.FullName) $($e.Length)" }
$inner = $z.Entries | Where-Object { $_.FullName -like '*.xlsx' } | Select-Object -First 1
function Count-Rows($entry) {
  $sr = New-Object System.IO.StreamReader($entry.Open())
  $n = 0
  while (($line = $sr.ReadLine()) -ne $null) {
    $n += ([regex]::Matches($line, '<row[\s>]')).Count
  }
  $sr.Close()
  return $n
}
if ($inner) {
  $tmp = Join-Path $env:TEMP 'flux-msx-count.xlsx'
  if (Test-Path $tmp) { Remove-Item $tmp -Force }
  $inStream = $inner.Open()
  $outStream = [System.IO.File]::Create($tmp)
  $inStream.CopyTo($outStream)
  $outStream.Close(); $inStream.Close()
  $zx = [System.IO.Compression.ZipFile]::OpenRead($tmp)
  $sheet = $zx.Entries | Where-Object { $_.FullName -match 'xl/worksheets/sheet1.xml' } | Select-Object -First 1
  Write-Host "SHEET: $($sheet.FullName) $($sheet.Length)"
  $n = Count-Rows $sheet
  $zx.Dispose()
  Write-Host "ROW_TAGS: $n"
} else {
  $sheet = $z.Entries | Where-Object { $_.FullName -match 'xl/worksheets/sheet1.xml' } | Select-Object -First 1
  Write-Host "SHEET: $($sheet.FullName) $($sheet.Length)"
  $n = Count-Rows $sheet
  Write-Host "ROW_TAGS: $n"
}
$z.Dispose()

try {
  $r = Invoke-RestMethod -Uri 'http://127.0.0.1:8081/poi-api/materialStockExport/dates' -TimeoutSec 60
  Write-Host "DATES_API:"
  $r | ConvertTo-Json -Depth 6
} catch {
  Write-Host "DATES_API_ERR: $($_.Exception.Message)"
}
