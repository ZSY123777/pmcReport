$ErrorActionPreference = 'Stop'
# 选最新、体积最大的归档（完整 WMS 导出）
$zip = Get-ChildItem 'D:\report\data\flux-material-stock\2026-10-15\*.zip' |
  Sort-Object Length -Descending |
  Select-Object -First 1
if (-not $zip) { throw 'archive zip not found' }
Write-Host "REIMPORT: $($zip.FullName) size=$($zip.Length)"

# 用 HttpClient 避免 Invoke-RestMethod 长请求被掐断
Add-Type -AssemblyName System.Net.Http
$handler = New-Object System.Net.Http.HttpClientHandler
$client = New-Object System.Net.Http.HttpClient($handler)
$client.Timeout = [TimeSpan]::FromHours(2)

$form = New-Object System.Collections.Generic.List[System.Net.Http.Headers.ContentDispositionHeaderValue]
$content = New-Object System.Net.Http.MultipartFormDataContent
# application/x-www-form-urlencoded
$pairs = "dataDate=2026-10-15&source=$([uri]::EscapeDataString($zip.FullName))"
$body = New-Object System.Net.Http.StringContent($pairs, [Text.Encoding]::UTF8, 'application/x-www-form-urlencoded')

$sw = [Diagnostics.Stopwatch]::StartNew()
try {
  $resp = $client.PostAsync('http://127.0.0.1:8081/poi-api/materialStockExport/importByPath', $body).GetAwaiter().GetResult()
  $text = $resp.Content.ReadAsStringAsync().GetAwaiter().GetResult()
  $sw.Stop()
  Write-Host "HTTP: $([int]$resp.StatusCode) ELAPSED_SEC=$([math]::Round($sw.Elapsed.TotalSeconds,1))"
  Write-Host $text
} catch {
  $sw.Stop()
  Write-Host "ELAPSED_SEC=$([math]::Round($sw.Elapsed.TotalSeconds,1))"
  Write-Host "ERR: $($_.Exception.Message)"
  if ($_.Exception.InnerException) { Write-Host "INNER: $($_.Exception.InnerException.Message)" }
  exit 1
} finally {
  $client.Dispose()
}

$dates = (New-Object Net.WebClient).DownloadString('http://127.0.0.1:8081/poi-api/materialStockExport/dates')
Write-Host 'DATES_AFTER:'
Write-Host $dates
