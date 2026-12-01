$ErrorActionPreference = 'Stop'
$path = Join-Path $PSScriptRoot '_mps_sort_seed.xlsm'
$item = Get-Item $path
Write-Output ("LEN " + $item.Length)
$fs = [System.IO.File]::OpenRead($path)
try {
    $buf = New-Object byte[] 16
    $n = $fs.Read($buf, 0, 16)
    $hex = ($buf[0..($n-1)] | ForEach-Object { $_.ToString('X2') }) -join ' '
    Write-Output ("HEX " + $hex)
    $fs.Position = 0
    $all = New-Object byte[] 256
    $n2 = $fs.Read($all, 0, 256)
    $text = [System.Text.Encoding]::ASCII.GetString($all, 0, $n2) -replace '[^\x20-\x7E]', '.'
    Write-Output ("TXT " + $text)
} finally { $fs.Close() }
