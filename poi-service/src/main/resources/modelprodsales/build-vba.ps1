# 存成 .zip 再拆 vbaProject.bin。xlsm 扩展名会被本机加密，ZipFile 读不到。
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$bas = Join-Path $here 'MpsSort.bas'
$xlsm = Join-Path $env:TEMP 'mps_sort_seed.zip'
$code = [System.IO.File]::ReadAllText($bas, [System.Text.Encoding]::UTF8)
$code = $code -replace '(?m)^Attribute VB_Name = "MpsSort"\r?\n', ''

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $false
$excel.DisplayAlerts = $false
try {
    $wb = $excel.Workbooks.Add()
    $comp = $wb.VBProject.VBComponents.Add(1)
    $comp.Name = 'MpsSort'
    $comp.CodeModule.AddFromString($code)
    $plain = Join-Path $env:TEMP 'mps_sort_seed.zip'
    if (Test-Path $plain) { Remove-Item $plain -Force }
    if (Test-Path $xlsm) { Remove-Item $xlsm -Force }
    $wb.SaveAs($plain, 52)
} finally {
    $excel.Quit()
    [System.Runtime.InteropServices.Marshal]::ReleaseComObject($excel) | Out-Null
}

$item = Get-Item $xlsm
$fs = [System.IO.File]::OpenRead($xlsm)
try {
    $buf = New-Object byte[] 4
    [void]$fs.Read($buf, 0, 4)
    $hex = ($buf | ForEach-Object { $_.ToString('X2') }) -join ' '
} finally { $fs.Close() }
Write-Output ("SAVED " + $xlsm + " LEN " + $item.Length + " HEX " + $hex)
$out = Join-Path $here 'vbaProject.bin'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($xlsm)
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
