$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$xlsm = Join-Path $PSScriptRoot '_mps_sort_seed.xlsm'
$out = Join-Path $PSScriptRoot 'vbaProject.bin'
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
Write-Output ((Get-Item $out).Length)
