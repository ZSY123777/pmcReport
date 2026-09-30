param([string]$Path)
if (-not $Path) {
    $Path = (Get-ChildItem "$env:USERPROFILE\Downloads\*20260929150207*.xlsx" | Select-Object -First 1).FullName
}
Write-Host "Opening $Path"
$excel = New-Object -ComObject Excel.Application
$excel.Visible = $false
$excel.DisplayAlerts = $false
try {
    $wb = $excel.Workbooks.Open($Path, $false, $true)
    Write-Host "OPEN OK sheets $($wb.Worksheets.Count)"
    $wb.Close($false)
    exit 0
} catch {
    Write-Host "OPEN FAIL $($_.Exception.Message)"
    exit 1
} finally {
    $excel.Quit()
    [void][System.Runtime.Interopservices.Marshal]::ReleaseComObject($excel)
}
