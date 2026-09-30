param([string]$Path = "D:\new\pmcReport\pva-service\target\bn-admin-export.xlsx")
Write-Host "Repair-open $Path"
$excel = New-Object -ComObject Excel.Application
$excel.Visible = $false
$excel.DisplayAlerts = $true
try {
    # CorruptLoad=1 (xlRepairFile) as 10th parameter after UpdateLinks
    $wb = $excel.Workbooks.Open($Path, $false, $true, 5, "", "", $true, "", "", 1)
    Write-Host "REPAIR OPEN OK sheets" $wb.Worksheets.Count
    $wb.Close($false)
    exit 0
} catch {
    Write-Host "REPAIR OPEN FAIL" $_.Exception.Message
    exit 1
} finally {
    $excel.Quit()
    [void][System.Runtime.Interopservices.Marshal]::ReleaseComObject($excel)
}
