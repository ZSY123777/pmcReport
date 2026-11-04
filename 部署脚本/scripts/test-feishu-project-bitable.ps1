# Local check: Feishu project-change bitable credentials and table-id (no business write)
$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
. (Join-Path $ScriptsDir "lib-win.ps1")
Import-LocalAppSecrets -ScriptsDir $ScriptsDir

$appId = $env:FEISHU_PROJECT_CHANGE_BITABLE_APP_ID
if ([string]::IsNullOrWhiteSpace($appId)) { $appId = $env:FEISHU_DM_APP_ID }
if ([string]::IsNullOrWhiteSpace($appId)) { $appId = $env:FEISHU_APP_ID }

$secret = $env:FEISHU_PROJECT_CHANGE_BITABLE_APP_SECRET
if ([string]::IsNullOrWhiteSpace($secret)) { $secret = $env:FEISHU_DM_APP_SECRET }
if ([string]::IsNullOrWhiteSpace($secret)) { $secret = $env:FEISHU_APP_SECRET }

$base = $env:FEISHU_PROJECT_CHANGE_BITABLE_APP_TOKEN
if ([string]::IsNullOrWhiteSpace($base)) { $base = "LmIRbcZFWaSpfAsFBhUcVRiknXe" }

$tableId = $env:FEISHU_PROJECT_CHANGE_BITABLE_TABLE_ID
$tableName = $env:FEISHU_PROJECT_CHANGE_BITABLE_TABLE_NAME
if ([string]::IsNullOrWhiteSpace($tableName)) { $tableName = "项目价值分析项目变更表" }

if ([string]::IsNullOrWhiteSpace($appId) -or [string]::IsNullOrWhiteSpace($secret)) {
    Write-Host "FAIL: set FEISHU_DM_APP_ID/SECRET or FEISHU_PROJECT_CHANGE_BITABLE_APP_*" -ForegroundColor Red
    exit 1
}

Write-Host ("AppId: {0}... base: {1} tableName: {2}" -f $appId.Substring(0, [Math]::Min(8, $appId.Length)), $base, $tableName)

$body = @{ app_id = $appId; app_secret = $secret } | ConvertTo-Json
$tokResp = Invoke-RestMethod -Uri "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal" `
    -Method Post -Body $body -ContentType "application/json; charset=utf-8"
if ($tokResp.code -ne 0) {
    Write-Host ("FAIL token: {0}" -f ($tokResp | ConvertTo-Json -Compress)) -ForegroundColor Red
    exit 1
}
$token = $tokResp.tenant_access_token
$headers = @{ Authorization = "Bearer $token" }

if (-not [string]::IsNullOrWhiteSpace($tableId)) {
    Write-Host ("OK: FEISHU_PROJECT_CHANGE_BITABLE_TABLE_ID={0}" -f $tableId) -ForegroundColor Green
    exit 0
}

$url = "https://open.feishu.cn/open-apis/bitable/v1/apps/$base/tables?page_size=100"
try {
    $r = Invoke-RestMethod -Uri $url -Headers $headers -Method Get
} catch {
    Write-Host ("FAIL list tables: {0}" -f $_) -ForegroundColor Red
    Write-Host "Enable bitable:app on the app, publish, grant edit on the base." -ForegroundColor Yellow
    exit 1
}

if ($r.code -ne 0) {
    Write-Host ("FAIL list tables: {0}" -f ($r | ConvertTo-Json -Compress)) -ForegroundColor Red
    exit 1
}

$found = $null
foreach ($item in $r.data.items) {
    if ($item.name -eq $tableName) {
        $found = $item.table_id
        break
    }
}

if ($found) {
    Write-Host ("OK: table-id={0}" -f $found) -ForegroundColor Green
    Write-Host ("Add to local-app-secrets.env: FEISHU_PROJECT_CHANGE_BITABLE_TABLE_ID={0}" -f $found)
    exit 0
}

Write-Host ("FAIL: no table named [{0}] in base. Tables:" -f $tableName) -ForegroundColor Red
foreach ($item in $r.data.items) {
    Write-Host ("  {0} -> {1}" -f $item.name, $item.table_id)
}
exit 1
