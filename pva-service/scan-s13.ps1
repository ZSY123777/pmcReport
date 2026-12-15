$ErrorActionPreference = 'Stop'

function ColIndex([string]$letters) {
    $c = 0
    foreach ($ch in $letters.ToCharArray()) { $c = $c * 26 + ([int][char]$ch - 64) }
    return $c
}

$xml = [System.IO.File]::ReadAllText("$PWD\target\s13.xml")

# 抓取所有带公式的单元格
$cellRe = [regex]'<c r="([A-Z]+)(\d+)"([^>]*)>(.*?)</c>'
$formulaTag = [regex]'<f[^>]*>(.*?)</f>'

$certain = New-Object System.Collections.ArrayList
$possible = New-Object System.Collections.ArrayList
$total = 0
$withRange = 0

$ms = $cellRe.Matches($xml)
Write-Host ("cells with body: " + $ms.Count)

foreach ($m in $ms) {
    $body = $m.Groups[4].Value
    if (-not $body.Contains('<f')) { continue }
    $fm = $formulaTag.Match($body)
    if (-not $fm.Success) { continue }
    $f = $fm.Groups[1].Value
    if ([string]::IsNullOrWhiteSpace($f)) { continue }
    $total++

    $col0 = $m.Groups[1].Value
    $row = [int]$m.Groups[2].Value
    $col = ColIndex $col0
    $addr = "$col0$row"

    # 1) 确定自引用：公式里出现本格地址（含区域把它框进去）
    $selfPattern = '(?<![A-Za-z0-9_.!])\$?' + $col0 + '\$?' + $row + '(?![0-9])'
    if ([regex]::IsMatch($f, $selfPattern)) {
        [void]$certain.Add("$addr  <<  " + $f.Substring(0, [Math]::Min(200, $f.Length)))
        continue
    }

    # 2) 整行区间：(\d+):(\d+) 且自身行落在里面
    $rowRanges = [regex]::Matches($f, '(?<![A-Za-z0-9_.$:\d])(\d{1,7}):(\d{1,7})(?![0-9])')
    $hit = $false
    foreach ($rr in $rowRanges) {
        $a = [int]$rr.Groups[1].Value
        $b = [int]$rr.Groups[2].Value
        if ($a -le 0 -or $b -le 0) { continue }
        $lo = [Math]::Min($a, $b); $hi = [Math]::Max($a, $b)
        if ($row -ge $lo -and $row -le $hi) { $hit = $true; break }
    }
    if ($hit) {
        $withRange++
        [void]$possible.Add("$addr(row=$row)  <<  " + $f.Substring(0, [Math]::Min(200, $f.Length)))
    }
}

Write-Host "=============================="
Write-Host ("formula cells        = " + $total)
Write-Host ("确定自引用           = " + $certain.Count)
Write-Host ("可能（整行区间含自身）= " + $possible.Count)
Write-Host "=============================="

Write-Host "`n--- 确定自引用（前 30）---"
$certain | Select-Object -First 30 | ForEach-Object { Write-Host $_ }
Write-Host "`n--- 可能自引用（前 30）---"
$possible | Select-Object -First 30 | ForEach-Object { Write-Host $_ }

$certain | Set-Content "$PWD\target\s13-certain.txt" -Encoding UTF8
$possible | Set-Content "$PWD\target\s13-possible.txt" -Encoding UTF8
