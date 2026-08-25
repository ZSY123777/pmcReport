# scripts/icord -> desktop-agent 根目录
$ErrorActionPreference = "Stop"
$ROOT = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$BaseUrl = if ($env:EXECUTOR_URL) { $env:EXECUTOR_URL.TrimEnd('/') } else { "http://127.0.0.1:18080" }
$Username = if ($env:ICORD_USERNAME) { $env:ICORD_USERNAME } else { "jinrong.lai" }
$PortalUrl = if ($env:ICORD_PORTAL_URL) { $env:ICORD_PORTAL_URL } else { "https://portal.innolight.com:50001/go/iCoRD" }

$body = @{
  username = $Username
  password_credential_id = "IPORTAL_PASSWORD"
  portal_url = $PortalUrl
} | ConvertTo-Json -Compress

Write-Host "[win] POST $BaseUrl/browser/fetch_icord_cookies"
$result = Invoke-RestMethod -Method Post -Uri "$BaseUrl/browser/fetch_icord_cookies" -ContentType "application/json" -Body $body -TimeoutSec 200
$result | ConvertTo-Json -Depth 6
if (-not $result.complete) {
  exit 1
}
