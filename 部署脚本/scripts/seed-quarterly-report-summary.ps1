param()

$ErrorActionPreference = "Stop"
$root = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$secrets = Join-Path $PSScriptRoot "local-app-secrets.env"
$pvaDir = Join-Path $root "pva-service"

if (Test-Path $secrets) {
    Get-Content $secrets -Encoding UTF8 | ForEach-Object {
        if ($_ -match '^\s*([^#=]+)=(.*)$') {
            Set-Item -Path ("env:" + $matches[1].Trim()) -Value $matches[2].Trim()
        }
    }
}

if (-not $env:PVA_DB_PASSWORD) {
    throw "Missing PVA_DB_PASSWORD in local-app-secrets.env"
}

$server = "10.168.0.104"
$db = "ProjMTR"
$user = if ($env:PVA_DB_USER) { $env:PVA_DB_USER } else { "ProjmtrUser" }
$pass = $env:PVA_DB_PASSWORD
$url = $env:PVA_DB_URL
if ($url -and $url -match 'sqlserver://([^:;]+).*databaseName=([^;]+)') {
    $server = $matches[1]
    $db = $matches[2]
}

Write-Host "== clear table + add ProductGroup if missing =="
sqlcmd -S $server -d $db -U $user -P $pass -C -Q "IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ProductGroup') IS NULL ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD ProductGroup NVARCHAR(200) NULL;" -b
sqlcmd -S $server -d $db -U $user -P $pass -C -Q "DELETE FROM dbo.PVA_QuarterlyReportSummary;" -b
if ($LASTEXITCODE -ne 0) { throw "sqlcmd DELETE failed" }

Write-Host "== seed PPT sample (4 versions) via mvn test =="
Push-Location $pvaDir
try {
    mvn -q test "-Dtest=QuarterlyReportSummaryClearAndSeedTest#clearAndSeedAllVersions"
    if ($LASTEXITCODE -ne 0) { throw "mvn seed test failed" }
} finally {
    Pop-Location
}

Write-Host "== row counts =="
sqlcmd -S $server -d $db -U $user -P $pass -C -Q "SELECT VersionNo, COUNT(1) AS cnt FROM dbo.PVA_QuarterlyReportSummary GROUP BY VersionNo ORDER BY VersionNo;" -W
