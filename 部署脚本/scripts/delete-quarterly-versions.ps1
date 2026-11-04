param(
    [string[]]$VersionNos = @('202609', '202612')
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

if (-not $env:PVA_DB_PASSWORD) {
    throw "Missing PVA_DB_PASSWORD in local-app-secrets.env"
}

$server = "10.168.0.104"
$db = "ProjMTR"
$user = if ($env:PVA_DB_USER) { $env:PVA_DB_USER } else { "ProjmtrUser" }
$pass = $env:PVA_DB_PASSWORD
if ($env:PVA_DB_URL -and $env:PVA_DB_URL -match 'sqlserver://([^:;]+).*databaseName=([^;]+)') {
    $server = $matches[1]
    $db = $matches[2]
}

$inList = ($VersionNos | ForEach-Object { "N'$_'" }) -join ', '
$sqlDelete = "DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE LTRIM(RTRIM(VersionNo)) IN ($inList);"

Write-Host "== delete versions: $($VersionNos -join ', ') =="
Write-Host "Before:"
sqlcmd -S $server -d $db -U $user -P $pass -C -Q "SELECT VersionNo, COUNT(1) AS cnt FROM dbo.PVA_QuarterlyReportSummary WHERE LTRIM(RTRIM(VersionNo)) IN ($inList) GROUP BY VersionNo ORDER BY VersionNo;" -W
sqlcmd -S $server -d $db -U $user -P $pass -C -Q $sqlDelete -b
if ($LASTEXITCODE -ne 0) { throw "DELETE failed" }
Write-Host "After (remaining versions):"
sqlcmd -S $server -d $db -U $user -P $pass -C -Q "SELECT VersionNo, COUNT(1) AS cnt FROM dbo.PVA_QuarterlyReportSummary GROUP BY VersionNo ORDER BY VersionNo;" -W
