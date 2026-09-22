# 机种产销自动流水线验收：
# 表头自动绑定 + 数据版生成（无公式/预期数值）+ 纯数据汇总
# 用法（在仓库根或 poi-service 下）：
#   powershell -NoProfile -ExecutionPolicy Bypass -File poi-service/scripts/verify-mps-pipeline.ps1

$ErrorActionPreference = "Stop"
$poiRoot = Split-Path -Parent $PSScriptRoot
if (-not (Test-Path (Join-Path $poiRoot "pom.xml"))) {
    $poiRoot = Join-Path (Split-Path -Parent $PSScriptRoot) "poi-service"
}
Set-Location $poiRoot

Write-Host "=== MPS pipeline verify @ $poiRoot ===" -ForegroundColor Cyan

# 强制重编 modelprodsales（避免 class 陈旧）
$cls = Join-Path $poiRoot "target\classes\com\poi\modelprodsales"
if (Test-Path $cls) {
    Remove-Item -Recurse -Force $cls -ErrorAction SilentlyContinue
}

$tests = @(
    "ModelProdSalesPipelineAutoVerifyTest",
    "ModelProdSalesFinalExportSheetsTest",
    "ModelProdSalesScenarioGenerateAndRollupE2ETest#generateData_matchesFormulaAndNoLiveFormulaOnPlant"
) -join ","

Write-Host "Running: $tests"
& mvn "-DskipTests=false" "-Dtest=$tests" test
if ($LASTEXITCODE -ne 0) {
    Write-Host "FAIL: pipeline verification failed (exit=$LASTEXITCODE)" -ForegroundColor Red
    exit $LASTEXITCODE
}

Write-Host "OK: 表头自动绑定 + 数据版生成/无公式/预期值 + 汇总 均通过" -ForegroundColor Green
exit 0
