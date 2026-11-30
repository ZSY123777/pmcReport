# 在本地 BudgetDB 和生产 ProjMTR 执行排序映射建表脚本。不打印密码。
$ErrorActionPreference = "Stop"
$sql = (Resolve-Path (Join-Path $PSScriptRoot "..\..\poi-service\sql\model_prod_sales_sort_map.sql")).Path

function Invoke-SortMapSql([string]$secretsPath, [string]$label) {
    if (-not (Test-Path $secretsPath)) {
        Write-Host "$label SKIP missing secrets"
        return
    }
    Get-Content $secretsPath -Encoding UTF8 | ForEach-Object {
        if ($_ -match '^\s*([^#=]+)=(.*)$') {
            Set-Item -Path ("env:" + $matches[1].Trim()) -Value $matches[2].Trim()
        }
    }
    $server = ""
    $db = ""
    if ($env:POI_DB_URL -match 'sqlserver://([^:;]+).*databaseName=([^;]+)') {
        $server = $matches[1]
        $db = $matches[2]
    }
    if (-not $server -or -not $db) { throw "$label cannot parse POI_DB_URL" }
    $user = $env:POI_DB_USER
    $pass = $env:POI_DB_PASSWORD
    if (-not $pass) { throw "$label missing POI_DB_PASSWORD" }
    Write-Host "== $label $server / $db =="
    sqlcmd -S $server -d $db -U $user -P $pass -C -f 65001 -i $sql -b -I
    if ($LASTEXITCODE -ne 0) { throw "$label sqlcmd failed" }
    $q = "SET NOCOUNT ON; SELECT COUNT(*) AS row_count FROM dbo.model_prod_sales_sort_map;"
    sqlcmd -S $server -d $db -U $user -P $pass -C -Q $q -W -h -1
    Write-Host "== $label done =="
}

Invoke-SortMapSql (Join-Path $PSScriptRoot "local-app-secrets.env") "local"
Invoke-SortMapSql (Join-Path $PSScriptRoot "prod-app-secrets.env") "prod"
