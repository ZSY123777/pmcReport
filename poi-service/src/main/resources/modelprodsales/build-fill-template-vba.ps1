# 把 MpsFillTemplate.bas 编成 vbaProject-fill-template.bin。
# 不要覆盖 vbaProject.bin，也不要覆盖 vbaProject-standalone.bin。
$here = $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($here)) {
    $here = Split-Path -Parent $MyInvocation.MyCommand.Definition
}
if ([string]::IsNullOrWhiteSpace($here)) {
    $here = 'd:\report\poi-service\src\main\resources\modelprodsales'
}
$bas = Join-Path $here 'MpsFillTemplate.bas'
$zipPath = Join-Path $env:TEMP 'mps_fill_template_seed.zip'
$code = [System.IO.File]::ReadAllText($bas, [System.Text.Encoding]::UTF8)
$code = $code -replace '(?m)^Attribute VB_Name = "MpsFillTemplate"\r?\n', ''
$openCode = @"
Private Sub Workbook_Open()
    On Error Resume Next
    MpsFillTemplate.填写产销模板
End Sub
"@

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
    $comp.Name = 'MpsFillTemplate'
    $comp.CodeModule.AddFromString($code)
    $tw = $wb.VBProject.VBComponents.Item('ThisWorkbook')
    $tw.CodeModule.AddFromString($openCode)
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
$out = Join-Path $here 'vbaProject-fill-template.bin'
$zip = [System.IO.Compression.ZipFile]::OpenRead($zipPath)
try {
    $entry = $zip.GetEntry('xl/vbaProject.bin')
    if ($null -eq $entry) { throw 'vbaProject.bin missing' }
    $fs = [System.IO.File]::Create($out)
    try {
        $src = $entry.Open()
        try { $src.CopyTo($fs) } finally { $src.Close() }
    } finally { $fs.Close() }
} finally { $zip.Dispose() }
Write-Output ("BIN " + (Get-Item $out).Length)
