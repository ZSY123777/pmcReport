param(
    [string]$VersionNo = "202603"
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

Write-Host "== Q1PPT reseed: DELETE VersionNo=$VersionNo then insert from QuarterlyReportSummaryQ1Rows =="
Push-Location $pvaDir
try {
    mvn -q test "-Dtest=QuarterlyReportQ1ImportTest#importQ1PptTo202603"
    if ($LASTEXITCODE -ne 0) { throw "mvn QuarterlyReportQ1ImportTest failed" }
} finally {
    Pop-Location
}

Write-Host "OK Q1 quarterly summary reseeded ($VersionNo)"
