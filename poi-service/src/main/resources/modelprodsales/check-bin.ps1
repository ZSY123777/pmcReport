$ErrorActionPreference = 'Stop'
$out = Join-Path $PSScriptRoot 'vbaProject.bin'
$bytes = [System.IO.File]::ReadAllBytes($out)
$text = [System.Text.Encoding]::GetEncoding(936).GetString($bytes)
foreach ($name in @('MpsSort','DumpB64','按映射排序整组数据','排序映射')) {
    Write-Output ($name + ' ' + $text.Contains($name))
}
