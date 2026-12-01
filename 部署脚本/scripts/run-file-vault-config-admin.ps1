# 执行 file_vault_config_admin.sql（配置超管 token.user_id 可空）
# 默认：测试 141 / BudgetDB（local-app-secrets.env）
# -Prod：正式库 104 / ProjMTR（prod-app-secrets.env，与 Ubuntu 上 poi 一致）
param([switch]$Prod)
$ErrorActionPreference = "Stop"
$secrets = if ($Prod) {
    Join-Path $PSScriptRoot "prod-app-secrets.env"
} else {
    Join-Path $PSScriptRoot "local-app-secrets.env"
}
if (Test-Path $secrets) {
    Get-Content $secrets -Encoding UTF8 | ForEach-Object {
        if ($_ -match '^\s*([^#=]+)=(.*)$') {
            Set-Item -Path ("env:" + $matches[1].Trim()) -Value $matches[2].Trim()
        }
    }
}
$server = "10.162.122.141"
$db = "BudgetDB"
$user = "SA"
if ($env:POI_DB_URL -and $env:POI_DB_URL -match 'sqlserver://([^:;]+).*databaseName=([^;]+)') {
    $server = $matches[1]
    $db = $matches[2]
}
if ($env:POI_DB_USER) { $user = $env:POI_DB_USER }
$pass = $env:POI_DB_PASSWORD
if (-not $pass) { throw "Missing POI_DB_PASSWORD in local-app-secrets.env" }

$sql = Join-Path $PSScriptRoot "..\..\poi-service\sql\file_vault_config_admin.sql"
$sql = (Resolve-Path $sql).Path
Write-Host "== run file_vault_config_admin on $server / $db =="
sqlcmd -S $server -d $db -U $user -P $pass -C -i $sql -b
if ($LASTEXITCODE -ne 0) { throw "sqlcmd failed" }

$q = @"
SET NOCOUNT ON;
SELECT c.name AS col_name, c.is_nullable
FROM sys.columns c
WHERE c.object_id = OBJECT_ID(N'dbo.file_vault_token') AND c.name = N'user_id';
"@
sqlcmd -S $server -d $db -U $user -P $pass -C -Q $q -W
Write-Host "== done =="