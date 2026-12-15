$ErrorActionPreference = 'Stop'

function ColIndex([string]$letters) {
    $c = 0
    foreach ($ch in $letters.ToCharArray()) { $c = $c * 26 + ([int][char]$ch - 64) }
    return $c
}

$names = @{
    'sheet1'  = '大替代组'
    'sheet2'  = '投产计划'
    'sheet3'  = 'BOM清单'
    'sheet4'  = '物料主数据'
    'sheet5'  = 'RD总需求'
    'sheet6'  = '库存数据'
    'sheet7'  = '库存禁用'
    'sheet8'  = '到料计划'
    'sheet9'  = '库位归属'
    'sheet10' = '需求汇总'
    'sheet11' = '瓶颈汇总'
    'sheet12' = '1.6T FR4+ 6km,TFLN,666'
    'sheet13' = '12.8T NPO 8DR8 ILS ICA,688,POC'
    'sheet14' = '6.4T NPO 4DR8 ILS,655'
    'sheet15' = 'PCIe7 NPO ILS Gen1,Sipho,688'
    'sheet16' = 'PCIe7 NPO ILS Gen1.1,Sipho,688'
}

$cellRe = [regex]'<c r="([A-Z]+)(\d+)"([^>]*)>(.*?)</c>'
$formulaTag = [regex]'<f[^>]*>(.*?)</f>'
$allCertain = New-Object System.Collections.ArrayList
$allPossible = New-Object System.Collections.ArrayList

foreach ($sid in 1..16) {
    $key = "sheet$sid"
    $path = "$PWD\target\s$sid.xml"
    if (-not (Test-Path $path)) { continue }
    $xml = [System.IO.File]::ReadAllText($path)
    $sheetName = $names[$key]

    $total = 0; $certain = 0; $possible = 0
    foreach ($m in $cellRe.Matches($xml)) {
        $body = $m.Groups[4].Value
        if (-not $body.Contains('<f')) { continue }
        $fm = $formulaTag.Match($body)
        if (-not $fm.Success) { continue }
        $f = $fm.Groups[1].Value
        if ([string]::IsNullOrWhiteSpace($f)) { continue }
        $total++

        $col0 = $m.Groups[1].Value
        $row = [int]$m.Groups[2].Value
        $addr = "$col0$row"

        $selfPattern = '(?<![A-Za-z0-9_.!])\$?' + $col0 + '\$?' + $row + '(?![0-9])'
        if ([regex]::IsMatch($f, $selfPattern)) {
            $certain++
            [void]$allCertain.Add("[$sheetName] $addr  <<  " + $f.Substring(0, [Math]::Min(180, $f.Length)))
            continue
        }

        $hit = $false
        foreach ($rr in [regex]::Matches($f, '(?<![A-Za-z0-9_.$:\d])(\d{1,7}):(\d{1,7})(?![0-9])')) {
            $a = [int]$rr.Groups[1].Value; $b = [int]$rr.Groups[2].Value
            if ($a -le 0 -or $b -le 0) { continue }
            $lo = [Math]::Min($a, $b); $hi = [Math]::Max($a, $b)
            if ($row -ge $lo -and $row -le $hi) { $hit = $true; break }
        }
        if ($hit) {
            $possible++
            [void]$allPossible.Add("[$sheetName] $addr(row=$row)  <<  " + $f.Substring(0, [Math]::Min(180, $f.Length)))
        }
    }
    Write-Host ("{0,-40} formulas={1,-7} 确定={2,-4} 可能={3}" -f $sheetName, $total, $certain, $possible)
}

Write-Host "`n=============================================="
Write-Host ("总计 确定自引用 = " + $allCertain.Count)
Write-Host ("总计 可能自引用 = " + $allPossible.Count)
Write-Host "=============================================="
Write-Host "`n--- 确定（前 40）---"
$allCertain | Select-Object -First 40 | ForEach-Object { Write-Host $_ }
Write-Host "`n--- 可能（前 40）---"
$allPossible | Select-Object -First 40 | ForEach-Object { Write-Host $_ }

$allCertain | Set-Content "$PWD\target\all-certain.txt" -Encoding UTF8
$allPossible | Set-Content "$PWD\target\all-possible.txt" -Encoding UTF8
