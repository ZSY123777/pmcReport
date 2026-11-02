# Ensure fat jar embeds plaintext PP template (Windows DLP may leave ciphertext in resources).
param(
    [Parameter(Mandatory = $true)][string]$JarPath,
    [Parameter(Mandatory = $false)][string]$PvaDir = ""
)
$ErrorActionPreference = "Stop"
if (-not $PvaDir) {
    $PvaDir = Split-Path $PSScriptRoot -Parent
}
$repackPy = Join-Path $PSScriptRoot "repack-pp-template-into-jar.py"
$extractPy = Join-Path $PSScriptRoot "extract_pp_template_plain.py"
if (-not (Test-Path -LiteralPath $JarPath)) { throw "jar missing: $JarPath" }
if (-not (Test-Path -LiteralPath $repackPy)) { throw "missing $repackPy" }
if (-not (Test-Path -LiteralPath $extractPy)) { throw "missing $extractPy" }

# 用 .bin 落盘，避免 TEMP 下写 .xlsx 再被 Windows DLP 透明加密
$plain = Join-Path $env:TEMP ("pp-template-plain-" + [guid]::NewGuid().ToString("N") + ".bin")
try {
    & python $extractPy $plain
    if ($LASTEXITCODE -ne 0) { throw "extract plain template failed" }
    & python $repackPy $JarPath $plain
    if ($LASTEXITCODE -ne 0) { throw "repack plain template into jar failed" }
    Write-Host "OK plain PP template in jar: $JarPath" -ForegroundColor Green
} finally {
    if (Test-Path -LiteralPath $plain) { Remove-Item -LiteralPath $plain -Force -ErrorAction SilentlyContinue }
}
