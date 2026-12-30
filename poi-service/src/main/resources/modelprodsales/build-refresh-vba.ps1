# Build vbaProject-refresh.bin from MpsRefresh.bas.
# Keep AddFromString (stable size). Procedure names must not use fullwidth parentheses.
$here = $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($here)) {
    $here = Split-Path -Parent $MyInvocation.MyCommand.Definition
}
if ([string]::IsNullOrWhiteSpace($here)) {
    $here = 'd:\report\poi-service\src\main\resources\modelprodsales'
}
$bas = Join-Path $here 'MpsRefresh.bas'
$zipPath = Join-Path $env:TEMP 'mps_refresh_seed.zip'
$code = [System.IO.File]::ReadAllText($bas, [System.Text.Encoding]::UTF8)
$code = $code -replace '(?m)^Attribute VB_Name = "MpsRefresh"\r?\n', ''
if ($code -match 'Public Sub \S+（') {
    throw 'MpsRefresh.bas still has fullwidth-paren in Public Sub name'
}
if ($code -match 'Public Sub [0-9]') {
    throw 'MpsRefresh.bas Public Sub cannot start with ASCII digit (VBA rejects; Alt+F8 missing)'
}
if ($code -match '(?m)^Public Sub[^\r\n]*⑪') {
    throw 'MpsRefresh.bas Public Sub contains ⑪ (not in GBK; becomes ? in bin / inject)'
}
if ($code -notmatch '(?m)^Public Sub 一键改年度\(\)\r?$') {
    throw 'MpsRefresh.bas missing Public Sub 一键改年度()'
}
# 正式环境：Optional Byte 后不进 Alt+F8，过程仍在。
$codeProd = $code -replace '(?m)^Public Sub 一键改年度\(\)\r?$', 'Public Sub 一键改年度(Optional ByVal 占位 As Byte)'

$sec = 'HKCU:\Software\Microsoft\Office\16.0\Excel\Security'
if (-not (Test-Path $sec)) { New-Item -Path $sec -Force | Out-Null }
$prev = (Get-ItemProperty -Path $sec -Name AccessVBOM -ErrorAction SilentlyContinue).AccessVBOM
Set-ItemProperty -Path $sec -Name AccessVBOM -Value 1 -Type DWord

function Build-RefreshBin([string]$moduleCode, [string]$outName) {
    $excel = New-Object -ComObject Excel.Application
    $excel.Visible = $false
    $excel.DisplayAlerts = $false
    try {
        $wb = $excel.Workbooks.Add()
        $comp = $wb.VBProject.VBComponents.Add(1)
        $comp.Name = 'MpsRefresh'
        $comp.CodeModule.AddFromString($moduleCode)
        $lines = $comp.CodeModule.CountOfLines
        if ($lines -lt 1000) { throw ("MpsRefresh too small after AddFromString: lines=" + $lines) }
        if (Test-Path $zipPath) { Remove-Item $zipPath -Force }
        $wb.SaveAs($zipPath, 52)
        $wb.Close($false)
    } finally {
        $excel.Quit()
        [System.Runtime.InteropServices.Marshal]::ReleaseComObject($excel) | Out-Null
    }

    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $out = Join-Path $here $outName
    if (Test-Path $out) { Remove-Item $out -Force }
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

    $len = (Get-Item $out).Length
    if ($len -lt 500000) { throw ("bin too small: " + $len) }
    Write-Output ($outName + " " + $len)
}

try {
    Build-RefreshBin $code 'vbaProject-refresh.bin'
    Build-RefreshBin $codeProd 'vbaProject-refresh-prod.bin'
} finally {
    if ($null -ne $prev) {
        Set-ItemProperty -Path $sec -Name AccessVBOM -Value $prev -Type DWord
    }
}
