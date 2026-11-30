$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
$b64Path = Join-Path $env:TEMP 'mps_xlsm_b64.txt'
$text = [System.IO.File]::ReadAllText($b64Path)
$bytes = [Convert]::FromBase64String(($text -replace '\s', ''))
Write-Output ("XLSM " + $bytes.Length + " " + [BitConverter]::ToString($bytes[0..3]))
$ms = New-Object System.IO.MemoryStream(,$bytes)
$zip = New-Object System.IO.Compression.ZipArchive($ms, [System.IO.Compression.ZipArchiveMode]::Read)
$entry = $zip.GetEntry('xl/vbaProject.bin')
if ($null -eq $entry) { throw 'missing vbaProject.bin' }
$out = Join-Path $PSScriptRoot 'vbaProject.bin'
$fs = [System.IO.File]::Create($out)
try {
    $src = $entry.Open()
    try { $src.CopyTo($fs) } finally { $src.Close() }
} finally { $fs.Close() }
$zip.Dispose()
$ms.Dispose()
$check = [System.IO.File]::ReadAllBytes($out)
Write-Output ("BIN " + $check.Length + " " + [BitConverter]::ToString($check[0..7]))
