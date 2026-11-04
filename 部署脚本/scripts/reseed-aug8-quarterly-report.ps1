param(
    [string]$VersionNo = "202608"
)

$ErrorActionPreference = "Stop"
$root = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$pvaDir = Join-Path $root "pva-service"
$secrets = Join-Path $PSScriptRoot "local-app-secrets.env"

if (Test-Path $secrets) {
    Get-Content $secrets -Encoding UTF8 | ForEach-Object {
        if ($_ -match '^\s*([^#=]+)=(.*)$') {
            Set-Item -Path ("env:" + $matches[1].Trim()) -Value $matches[2].Trim()
        }
    }
}

Write-Host "== 8月PPT sample reseed: DELETE VersionNo=$VersionNo then insert (ProjectName 正确) =="
Push-Location $pvaDir
try {
    mvn -q test "-Dtest=QuarterlyReportQ608ImportTest#importAug8PptTo202608"
    if ($LASTEXITCODE -ne 0) { throw "mvn QuarterlyReportQ608ImportTest failed" }
} finally {
    Pop-Location
}

Write-Host "OK Aug8 quarterly summary reseeded ($VersionNo)"

$dataPpt = Join-Path $pvaDir "data\aug8-quarterly-source.pptx"
if (Test-Path $dataPpt) {
    Remove-Item -Force $dataPpt
    Write-Host "Removed temp: $dataPpt"
}
$tempSql = Join-Path $env:TEMP "qr-202608-check.sql"
if (Test-Path $tempSql) {
    Remove-Item -Force $tempSql
}
