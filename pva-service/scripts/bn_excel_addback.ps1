# 与 hybrid 一致：模板壳 + 逐批加回 export 的 worksheet，每步 Excel COM 打开。
param(
    [string]$Export = "d:\new\pmcReport\pva-service\target\bn-bisect.xlsx"
)
$ErrorActionPreference = "Stop"
$openScript = Join-Path $PSScriptRoot "excel-open-test.ps1"
$hybridSheets = Join-Path $PSScriptRoot "hybrid_sheets.py"
$Template = "D:/new/pmcReport/pva-service/src/main/resources/bottleneck/bn-export-template.xlsx"

function Test-Open([string]$Path, [string]$Label) {
    Write-Host ""
    Write-Host ">>> $Label"
    & powershell -NoProfile -ExecutionPolicy Bypass -File $openScript -Path $Path
    if ($LASTEXITCODE -ne 0) { throw "OPEN FAIL: $Label" }
}

if (-not (Test-Path -LiteralPath $Export)) {
    throw "先导出: curl -o $Export http://127.0.0.1:8082/pva-api/bottleneck-detail/export?mc=admin"
}

Test-Open $Template "0) 纯模板"

$steps = @(
    @{ n = "1,2,3,4,5,6,7,8,9"; label = "1-9 原始表" },
    @{ n = "10"; label = "10 替代组" },
    @{ n = "11"; label = "11 瓶颈汇总" },
    @{ n = "12"; label = "12 分机种1" },
    @{ n = "13,14,15"; label = "13-15 其余分机种" }
)
$cum = @()
foreach ($step in $steps) {
    $cum += $step.n.Split(",")
    $list = ($cum | Sort-Object { [int]$_ }) -join ","
    $out = "C:\temp\bn-addback-$($step.label.Replace(' ','_')).xlsx"
    python $hybridSheets $Export $list $out
    Test-Open $out $step.label
}

Write-Host ""
Write-Host "ALL add-back steps OK; now full export:"
Test-Open $Export "FULL pva export"
