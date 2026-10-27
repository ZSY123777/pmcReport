# 用 Excel COM 把 226 个 Plan Output 空格填 0,保留原文件所有公式/格式/slicer
$ErrorActionPreference = 'Stop'
$cellsJson = Get-Content 'C:\Users\eva.zhan\AppData\Local\Temp\pp_fill_cells_po.json' -Raw -Encoding UTF8
$cells = $cellsJson | ConvertFrom-Json
Write-Host "要填 0 的单元格数: $($cells.Count)"

$src = 'C:\Users\eva.zhan\Downloads\2026投产需求计划10.22.xlsx'
$dst = 'C:\Users\eva.zhan\Downloads\2026投产需求计划10.22_填0.xlsx'

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $false
$excel.DisplayAlerts = $false
$excel.ScreenUpdating = $false

try {
    Write-Host "打开文件..."
    $wb = $excel.Workbooks.Open($src)
    # 找投产明细（填写）sheet
    $ws = $null
    foreach ($s in $wb.Sheets) {
        if ($s.Name -match '投产明细' -and $s.Name -match '填写') { $ws = $s; break }
    }
    if ($ws -eq $null) { throw "未找到投产明细（填写）sheet" }
    Write-Host "sheet: $($ws.Name)"

    $cnt = 0
    foreach ($c in $cells) {
        $r = [int]$c[0]
        $col = [int]$c[1]
        $cell = $ws.Cells.Item($r, $col)
        # 只填空格(空或空串),不覆盖已有值/公式
        if ($cell.Value -eq $null -or "$cell" -eq '') {
            $cell.Value2 = 0
            $cnt++
        }
    }
    Write-Host "实际填入 0 的格数: $cnt"

    Write-Host "另存为..."
    $wb.SaveAs($dst)
    $wb.Close($false)
    Write-Host "完成: $dst"
} finally {
    $excel.Quit()
    [System.Runtime.InteropServices.Marshal]::ReleaseComObject($excel) | Out-Null
}
