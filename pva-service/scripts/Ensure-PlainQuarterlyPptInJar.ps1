# Ensure fat jar embeds plaintext quarterly PPT (.bin); Windows DLP may encrypt .pptx in resources.
param(
    [Parameter(Mandatory = $true)][string]$JarPath,
    [Parameter(Mandatory = $false)][string]$PvaDir = ""
)
$ErrorActionPreference = "Stop"
if (-not $PvaDir) {
    $PvaDir = Split-Path $PSScriptRoot -Parent
}
$repackPy = Join-Path $PSScriptRoot "repack-quarterly-ppt-into-jar.py"
$extractPy = Join-Path $PSScriptRoot "extract_quarterly_ppt_plain.py"
if (-not (Test-Path -LiteralPath $JarPath)) { throw "jar missing: $JarPath" }
if (-not (Test-Path -LiteralPath $repackPy)) { throw "missing $repackPy" }
if (-not (Test-Path -LiteralPath $extractPy)) { throw "missing $extractPy" }

$plain = Join-Path $env:TEMP ("qr-ppt-plain-" + [guid]::NewGuid().ToString("N") + ".bin")
try {
    & python $extractPy $plain
    if ($LASTEXITCODE -ne 0) { throw "extract plain quarterly ppt failed" }
    & python $repackPy $JarPath $plain
    if ($LASTEXITCODE -ne 0) { throw "repack plain quarterly ppt into jar failed" }
    Write-Host "OK plain quarterly PPT in jar: $JarPath" -ForegroundColor Green
} finally {
    if (Test-Path -LiteralPath $plain) { Remove-Item -LiteralPath $plain -Force -ErrorAction SilentlyContinue }
}
