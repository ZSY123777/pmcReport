# Builds PVA_InventorySubmit.xlsm with submit macro.
# Prefer Python (no Excel COM, works with E-SafeNet DLP):
#   python build-inventory-xlsm-template.py
#
# Legacy PowerShell + Excel COM (requires Trust VBProject; may be encrypted by DLP):
$ErrorActionPreference = "Stop"
$scriptDir = $PSScriptRoot
$py = Join-Path $scriptDir "build-inventory-xlsm-template.py"
if (Get-Command python -ErrorAction SilentlyContinue) {
    python $py
    if ($LASTEXITCODE -eq 0) { exit 0 }
    Write-Warning "Python builder failed, falling back to Excel COM"
}

$outDir = Join-Path $scriptDir "..\src\main\resources\templates"
$outFile = Join-Path $outDir "PVA_InventorySubmit.xlsm"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$vbaPath = Join-Path $scriptDir "PvaSubmitInventory.bas"
$vba = Get-Content -Raw -Encoding UTF8 $vbaPath

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $false
$excel.DisplayAlerts = $false
try {
    $wb = $excel.Workbooks.Add()
    while ($wb.Worksheets.Count -gt 1) { $wb.Worksheets.Item($wb.Worksheets.Count).Delete() }
    $data = $wb.Worksheets.Item(1)
    $data.Name = "PVA_Inventory"
    $data.Range("A1").Value2 = "placeholder"

    $cfg = $wb.Worksheets.Add([Type]::Missing, $data)
    $cfg.Name = "_PVA"
    $cfg.Visible = 2
    $cfg.Cells.Item(1, 1).Value2 = "ApiBase"
    $cfg.Cells.Item(1, 2).Value2 = "http://localhost:8091/pva-api"
    $cfg.Cells.Item(2, 1).Value2 = "Mc"
    $cfg.Cells.Item(3, 1).Value2 = "VersionNo"
    $cfg.Cells.Item(4, 1).Value2 = "CanEdit"
    $cfg.Cells.Item(4, 2).Value2 = "Y"

    $shape = $data.Shapes.AddFormControl(0, 12, 12, 120, 28)
    $shape.TextFrame.Characters().Text = "一键提交"
    $shape.OnAction = "PvaSubmitInventory"

    $mod = $wb.VBProject.VBComponents.Add(1)
    $mod.Name = "PvaSubmit"
    $mod.CodeModule.AddFromString($vba)

    if (Test-Path $outFile) { Remove-Item $outFile -Force }
    $wb.SaveAs($outFile, 52)
    $wb.Close($false)
    Write-Host "Created $outFile"
}
finally {
    $excel.Quit()
    [System.Runtime.InteropServices.Marshal]::ReleaseComObject($excel) | Out-Null
}
