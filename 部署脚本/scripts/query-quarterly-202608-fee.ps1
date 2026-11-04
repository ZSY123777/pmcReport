param(
    [string]$VersionNo = '202608'
)

$ErrorActionPreference = "Stop"
$secrets = Join-Path $PSScriptRoot "local-app-secrets.env"
if (Test-Path $secrets) {
    Get-Content $secrets -Encoding UTF8 | ForEach-Object {
        if ($_ -match '^\s*([^#=]+)=(.*)$') {
            Set-Item -Path ("env:" + $matches[1].Trim()) -Value $matches[2].Trim()
        }
    }
}
if (-not $env:PVA_DB_PASSWORD) { throw "Missing PVA_DB_PASSWORD" }
$server = "10.168.0.104"; $db = "ProjMTR"
$user = if ($env:PVA_DB_USER) { $env:PVA_DB_USER } else { "ProjmtrUser" }
$pass = $env:PVA_DB_PASSWORD
if ($env:PVA_DB_URL -and $env:PVA_DB_URL -match 'sqlserver://([^:;]+).*databaseName=([^;]+)') {
    $server = $matches[1]; $db = $matches[2]
}

$sqlFile = Join-Path $env:TEMP "qr-202608-check.sql"
@(
    "SET NOCOUNT ON;"
    "SELECT COUNT(1) AS cnt FROM dbo.PVA_QuarterlyReportSummary WHERE LTRIM(RTRIM(VersionNo)) = N'$VersionNo';"
    "SELECT DISTINCT PageTitle FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = N'$VersionNo' ORDER BY PageTitle;"
    "SELECT SortNo, Title, ValueText, ProjectName, ProductGroup, ValueAmt FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = N'$VersionNo' AND SortNo BETWEEN 100 AND 280 ORDER BY SortNo, Id;"
    "SELECT COUNT(1) AS budgetUsageRows FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = N'$VersionNo' AND Title = NCHAR(39044)+NCHAR(31639)+NCHAR(20351)+NCHAR(29992)+NCHAR(29575);"
) | Set-Content -Path $sqlFile -Encoding UTF8

Write-Host "== SQL file: $sqlFile =="
Write-Host "== Query VersionNo $VersionNo =="
sqlcmd -S $server -d $db -U $user -P $pass -C -i $sqlFile -W -s "|"
