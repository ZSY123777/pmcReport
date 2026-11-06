# One-row bitable write diagnostic (uses local-app-secrets.env)
$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
. (Join-Path $ScriptsDir "lib-win.ps1")
Import-LocalAppSecrets -ScriptsDir $ScriptsDir

$appId = $env:FEISHU_PROJECT_CHANGE_BITABLE_APP_ID
if ([string]::IsNullOrWhiteSpace($appId)) { $appId = $env:FEISHU_DM_APP_ID }
$secret = $env:FEISHU_PROJECT_CHANGE_BITABLE_APP_SECRET
if ([string]::IsNullOrWhiteSpace($secret)) { $secret = $env:FEISHU_DM_APP_SECRET }
$base = $env:FEISHU_PROJECT_CHANGE_BITABLE_APP_TOKEN
$tableId = $env:FEISHU_PROJECT_CHANGE_BITABLE_TABLE_ID

$body = @{ app_id = $appId; app_secret = $secret } | ConvertTo-Json
$tokResp = Invoke-RestMethod -Uri "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal" `
    -Method Post -Body $body -ContentType "application/json; charset=utf-8"
if ($tokResp.code -ne 0) {
    Write-Host "FAIL token: $($tokResp | ConvertTo-Json -Compress)" -ForegroundColor Red
    exit 1
}
$token = $tokResp.tenant_access_token
$headers = @{ Authorization = "Bearer $token" }

$fieldsUrl = "https://open.feishu.cn/open-apis/bitable/v1/apps/$base/tables/$tableId/fields?page_size=100"
$fr = Invoke-RestMethod -Uri $fieldsUrl -Headers $headers -Method Get
Write-Host "list fields code=$($fr.code)"
foreach ($item in $fr.data.items) {
    Write-Host "  $($item.field_name) type=$($item.type)"
}

$ms = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$recBody = @{
    records = @(
        @{
            fields = @{
                "变更人"     = "pva-diag-test"
                "物料号"     = "DIAG-001"
                "变更后项目" = "TEST-DIAG"
                "MC"         = "diag"
                "PC"         = "diag"
                "来源"       = "库存"
                "变更时间"   = $ms
            }
        }
    )
} | ConvertTo-Json -Depth 6 -Compress

$createUrl = "https://open.feishu.cn/open-apis/bitable/v1/apps/$base/tables/$tableId/records/batch_create"
$cr = Invoke-RestMethod -Uri $createUrl -Headers $headers -Method Post -Body $recBody -ContentType "application/json; charset=utf-8"
Write-Host "batch_create: $($cr | ConvertTo-Json -Compress)"
if ($cr.code -eq 0) {
    Write-Host "OK wrote test row (delete DIAG-001 manually if needed)" -ForegroundColor Green
    exit 0
}
exit 1
