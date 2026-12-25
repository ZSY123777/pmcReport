# 把 SapModelUpload.bas 和 ThisWorkbook 编成 vbaProject.bin。
# 不要覆盖其他宏 bin。xlsm 扩展名会被本机加密，所以存成 .zip。
$here = $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($here)) {
    $here = Split-Path -Parent $MyInvocation.MyCommand.Definition
}
if ([string]::IsNullOrWhiteSpace($here)) {
    $here = 'd:\report\poi-service\src\main\resources\sapmodel'
}
$bas = Join-Path $here 'SapModelUpload.bas'
$thisBas = Join-Path $here 'ThisWorkbook.bas'
$zipPath = Join-Path $env:TEMP 'sapmodel_upload_seed.zip'
$code = [System.IO.File]::ReadAllText($bas, [System.Text.Encoding]::UTF8)
$code = $code -replace '(?m)^Attribute VB_Name = "SapModelUpload"\r?\n', ''
$thisCode = [System.IO.File]::ReadAllText($thisBas, [System.Text.Encoding]::UTF8)

$sec = 'HKCU:\Software\Microsoft\Office\16.0\Excel\Security'
if (-not (Test-Path $sec)) { New-Item -Path $sec -Force | Out-Null }
$prev = (Get-ItemProperty -Path $sec -Name AccessVBOM -ErrorAction SilentlyContinue).AccessVBOM
Set-ItemProperty -Path $sec -Name AccessVBOM -Value 1 -Type DWord

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $false
$excel.DisplayAlerts = $false
try {
    $wb = $excel.Workbooks.Add()
    $comp = $wb.VBProject.VBComponents.Add(1)
    $comp.Name = 'SapModelUpload'
    $comp.CodeModule.AddFromString($code)
    $thisMod = $wb.VBProject.VBComponents.Item('ThisWorkbook').CodeModule
    if ($thisMod.CountOfLines -gt 0) { $thisMod.DeleteLines(1, $thisMod.CountOfLines) }
    $thisMod.AddFromString($thisCode)
    if (Test-Path $zipPath) { Remove-Item $zipPath -Force }
    $wb.SaveAs($zipPath, 52)
    $wb.Close($false)
} finally {
    $excel.Quit()
    [System.Runtime.InteropServices.Marshal]::ReleaseComObject($excel) | Out-Null
    if ($null -ne $prev) {
        Set-ItemProperty -Path $sec -Name AccessVBOM -Value $prev -Type DWord
    }
}

Add-Type -AssemblyName System.IO.Compression.FileSystem
$out = Join-Path $here 'vbaProject.bin'
$zip = [System.IO.Compression.ZipFile]::OpenRead($zipPath)
try {
    $entry = $zip.GetEntry('xl/vbaProject.bin')
    if ($null -eq $entry) { throw 'vbaProject.bin missing' }
    $fs = [System.IO.File]::Create($out)
    try {
        $src = $entry.Open()
        try { $src.CopyTo($fs) } finally { $src.Close() }
    } finally { $fs.Close() }
} finally {
    $zip.Dispose()
}
Write-Output ("BIN " + (Get-Item $out).Length)
