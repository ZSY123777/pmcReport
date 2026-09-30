param(
    [string]$Export = "d:\new\pmcReport\pva-service\target\bn-bottleneck-open-test.xlsx"
)
$ErrorActionPreference = "Continue"
$openScript = Join-Path $PSScriptRoot "excel-open-test.ps1"
$hybridSheets = Join-Path $PSScriptRoot "hybrid_sheets.py"
$hybridParts = Join-Path $PSScriptRoot "hybrid_swap_parts.py"
$scan = Join-Path $PSScriptRoot "scan_export_formula_issues.py"

function Test-Open([string]$Path, [string]$Label) {
    Write-Host "=== $Label ==="
    & powershell -NoProfile -ExecutionPolicy Bypass -File $openScript -Path $Path
}

if (-not (Test-Path -LiteralPath $Export)) {
    Write-Host "missing export: $Export"
    exit 2
}
python $scan $Export
Test-Open $Export "FULL export"

foreach ($n in 10, 11, 12, 13, 14, 15) {
    $out = "C:\temp\bn-bisect-sheet$n.xlsx"
    python $hybridSheets $Export "$n" $out
    Test-Open $out "template + export sheet $n only"
}

$outAll = "C:\temp\bn-bisect-all-sheets.xlsx"
python $hybridSheets $Export "1,2,3,4,5,6,7,8,9,10,11,12,13,14,15" $outAll
Test-Open $outAll "template + ALL export worksheets"

foreach ($tag in @("styles", "workbook", "content", "strings", "theme")) {
    python $hybridParts $Export $tag
    Test-Open "C:\temp\bn-hybrid-$tag.xlsx" "template + export part $tag"
}
