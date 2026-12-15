$ErrorActionPreference = 'Stop'

function ColIndex([string]$letters) {
    $c = 0
    foreach ($ch in $letters.ToCharArray()) { $c = $c * 26 + ([int][char]$ch - 64) }
    return $c
}

$names = @{
    'sheet1'='大替代组'; 'sheet2'='投产计划'; 'sheet3'='BOM清单'; 'sheet4'='物料主数据';
    'sheet5'='RD总需求'; 'sheet6'='库存数据'; 'sheet7'='库存禁用'; 'sheet8'='到料计划';
    'sheet9'='库位归属'; 'sheet10'='需求汇总'; 'sheet11'='瓶颈汇总';
    'sheet12'='1.6T FRQ 666'; 'sheet13'='12.8T NPO 688,POC'; 'sheet14'='6.4T NPO 655';
    'sheet15'='PCIe7 Gen1'; 'sheet16'='PCIe7 Gen1.1'
}

$cellRe   = [regex]'<c r="([A-Z]+)(\d+)"([^>]*)>(.*?)</c>'
$fTag     = [regex]'<f[^>]*>(.*?)</f>'

# 区域引用：A1 / $A$1 / A1:B2 / $A$1:$Z$9
$rangeRe  = [regex]'(?<![A-Za-z0-9_.!:])(\$?)([A-Z]{1,3})(\$?)(\d{1,7})(?::(\$?)([A-Z]{1,3})(\$?)(\d{1,7}))?(?![0-9A-Za-z_(])'
# 整列引用：A:A / $A:$B
$colRe    = [regex]'(?<![A-Za-z0-9_.!:$\d])(\$?)([A-Z]{1,3}):(\$?)([A-Z]{1,3})(?![0-9])'
# 整行引用：3:7
$rowRe    = [regex]'(?<![A-Za-z0-9_.$:\d])(\d{1,7}):(\d{1,7})(?![0-9])'

$certain = New-Object System.Collections.ArrayList
$possible = New-Object System.Collections.ArrayList

foreach ($sid in 1..16) {
    $path = "$PWD\target\s$sid.xml"
    if (-not (Test-Path $path)) { continue }
    $xml = [System.IO.File]::ReadAllText($path)
    $sheetName = $names["sheet$sid"]
    $total = 0; $cCnt = 0; $pCnt = 0

    foreach ($m in $cellRe.Matches($xml)) {
        $body = $m.Groups[4].Value
        if (-not $body.Contains('<f')) { continue }
        $fm = $fTag.Match($body)
        if (-not $fm.Success) { continue }
        $f = $fm.Groups[1].Value
        if ([string]::IsNullOrWhiteSpace($f)) { continue }
        $total++

        $col0 = $m.Groups[1].Value
        $row  = [int]$m.Groups[2].Value
        $col  = ColIndex $col0
        $addr = "$col0$row"

        # 去掉带表名前缀的外部引用（本表不会循环）
        $local = [regex]::Replace($f, "(?:'[^']+'|[A-Za-z0-9_.\u4e00-\u9fff]+)!(\$?[A-Z]{1,3}\$?\d{1,7}(?::\$?[A-Z]{1,3}\$?\d{1,7})?)", ' EXT ')

        $self = $false

        # 1) 区域引用把自身框进去
        foreach ($r in $rangeRe.Matches($local)) {
            $c1 = ColIndex $r.Groups[2].Value
            $r1 = [int]$r.Groups[4].Value
            if ($r.Groups[6].Success) {
                $c2 = ColIndex $r.Groups[6].Value
                $r2 = [int]$r.Groups[8].Value
            } else {
                $c2 = $c1; $r2 = $r1
            }
            $loC = [Math]::Min($c1,$c2); $hiC = [Math]::Max($c1,$c2)
            $loR = [Math]::Min($r1,$r2); $hiR = [Math]::Max($r1,$r2)
            if ($col -ge $loC -and $col -le $hiC -and $row -ge $loR -and $row -le $hiR) { $self = $true; break }
        }

        # 2) 整列引用含自身列
        if (-not $self) {
            foreach ($r in $colRe.Matches($local)) {
                $c1 = ColIndex $r.Groups[2].Value
                $c2 = ColIndex $r.Groups[4].Value
                if ($col -ge [Math]::Min($c1,$c2) -and $col -le [Math]::Max($c1,$c2)) { $self = $true; break }
            }
        }

        # 3) 整行引用含自身行
        if (-not $self) {
            foreach ($r in $rowRe.Matches($local)) {
                $a = [int]$r.Groups[1].Value; $b = [int]$r.Groups[2].Value
                if ($a -le 0 -or $b -le 0) { continue }
                if ($row -ge [Math]::Min($a,$b) -and $row -le [Math]::Max($a,$b)) { $self = $true; break }
            }
        }

        if ($self) {
            $cCnt++
            [void]$certain.Add("[$sheetName] $addr  <<  " + $f.Substring(0, [Math]::Min(200, $f.Length)))
        }
    }
    Write-Host ("{0,-24} formulas={1,-7} 含自身={2}" -f $sheetName, $total, $cCnt)
}

Write-Host "`n=============================================="
Write-Host ("确定自引用（区域/整行/整列把自身框进去）= " + $certain.Count)
Write-Host "=============================================="
$certain | Select-Object -First 50 | ForEach-Object { Write-Host $_ }
$certain | Set-Content "$PWD\target\all-selfcontained.txt" -Encoding UTF8
