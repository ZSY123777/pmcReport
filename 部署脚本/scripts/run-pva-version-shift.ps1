param([switch]$Execute)

$ErrorActionPreference = "Stop"
$root = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$sqlFile = Join-Path $root "pva-service\sql\PVA_VersionNo_shift_back_one_month_202607-202610.sql"
$secrets = Join-Path $PSScriptRoot "local-app-secrets.env"

if (-not (Test-Path $sqlFile)) { throw "SQL not found: $sqlFile" }

$url = $env:PVA_DB_URL
$user = $env:PVA_DB_USER
$pass = $env:PVA_DB_PASSWORD
$server = "10.168.0.104"
$db = "ProjMTR"

if (Test-Path $secrets) {
    Get-Content $secrets -Encoding UTF8 | ForEach-Object {
        if ($_ -match "^\s*([^#=]+)=(.*)$") {
            $k = $matches[1].Trim()
            $v = $matches[2].Trim()
            switch ($k) {
                "PVA_DB_URL" { if (-not $url) { $url = $v } }
                "PVA_DB_USER" { if (-not $user) { $user = $v } }
                "PVA_DB_PASSWORD" { if (-not $pass) { $pass = $v } }
            }
        }
    }
}

if ($url -match "sqlserver://([^:;]+).*databaseName=([^;]+)") {
    $server = $matches[1]
    $db = $matches[2]
}

if (-not $user) { $user = "ProjmtrUser" }
if (-not $pass) {
    throw "PVA_DB_PASSWORD missing (env or local-app-secrets.env)"
}

$sql = Get-Content $sqlFile -Raw -Encoding UTF8
if ($Execute) {
    $sql = $sql -replace "@Execute BIT = 0", "@Execute BIT = 1"
    Write-Host "EXECUTE mode" -ForegroundColor Yellow
} else {
    Write-Host "PREVIEW mode (add -Execute to apply)" -ForegroundColor Cyan
}

$tmp = [System.IO.Path]::GetTempFileName() + ".sql"
[System.IO.File]::WriteAllText($tmp, $sql, [System.Text.UTF8Encoding]::new($false))

try {
    sqlcmd -S $server -d $db -U $user -P $pass -i $tmp -b
} finally {
    Remove-Item $tmp -Force -ErrorAction SilentlyContinue
}
