Attribute VB_Name = "MpsFillTemplate"
' 填写副本的生成模板。只整片填写，不算公式，不拆分，不汇总。
' 编进 vbaProject-fill-template.bin。不要覆盖 vbaProject.bin 或 vbaProject-standalone.bin。
Option Explicit

Public Sub 填写产销模板()
    Dim wb As Workbook
    Dim payload As Worksheet
    Dim param As Worksheet
    Dim styles As Worksheet
    Dim nums As Worksheet
    Dim widths As Worksheet
    Dim dst As Worksheet
    Dim topRow As Long
    Dim nRows As Long
    Dim nCols As Long
    Dim values As Variant
    Dim ids As Variant
    Dim spec As Variant
    Dim block As Range
    Dim c As Long
    Dim w As Double
    Dim lvl As Long
    Dim bizCol As Long
    Dim hideTop As Long
    Dim freezeRows As Long

    Set wb = ThisWorkbook
    On Error Resume Next
    Set payload = wb.Worksheets("_格")
    On Error GoTo 0
    If payload Is Nothing Then Exit Sub
    If payload.Visible = 2 Then Exit Sub

    On Error GoTo CleanFail
    Set param = wb.Worksheets("_参数")
    Set styles = wb.Worksheets("_样式")
    Set nums = wb.Worksheets("_号")
    Set widths = wb.Worksheets("_宽")
    Set dst = wb.Worksheets("产销数据")

    topRow = CLng(param.Range("B2").Value)
    nRows = CLng(param.Range("B3").Value)
    nCols = CLng(param.Range("B4").Value)
    If nRows < 1 Or nCols < 1 Then Exit Sub

    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.Calculation = xlCalculationManual

    values = payload.Range("A1").Resize(nRows, nCols).Value
    ids = nums.Range("A1").Resize(nRows, nCols).Value
    Set block = dst.Range(dst.Cells(topRow, 1), dst.Cells(topRow + nRows - 1, nCols))
    block.NumberFormat = "@"
    block.Value = values
    block.Font.Name = "微软雅黑"

    spec = LoadStyles(styles)
    PaintRuns dst, ids, nRows, nCols, topRow, spec

    With block.Borders
        .LineStyle = xlContinuous
        .Weight = xlThin
        .Color = RGB(0, 0, 0)
    End With

    For c = 1 To nCols
        w = CDbl(Val(widths.Cells(1, c).Value))
        If w > 0 Then dst.Columns(c).ColumnWidth = w
        lvl = CLng(Val(widths.Cells(3, c).Value))
        If lvl > 0 Then dst.Columns(c).OutlineLevel = lvl
        If CLng(Val(widths.Cells(2, c).Value)) = 1 Then dst.Columns(c).Hidden = True
    Next c
    dst.Outline.SummaryColumn = xlSummaryOnRight

    bizCol = CLng(Val(param.Range("B10").Value))
    If bizCol > 0 Then PaintBizHint dst, topRow, nRows, bizCol

    hideTop = CLng(Val(param.Range("B8").Value))
    freezeRows = CLng(Val(param.Range("B9").Value))
    If hideTop > 0 Then dst.Rows("1:" & hideTop).Hidden = True
    dst.Activate
    On Error Resume Next
    ActiveWindow.FreezePanes = False
    If freezeRows > 0 Then
        ActiveWindow.SplitRow = freezeRows
        ActiveWindow.FreezePanes = True
    End If
    On Error GoTo CleanFail

    payload.Visible = 2
    nums.Visible = 2
    widths.Visible = 2
    styles.Visible = 2
    param.Visible = 2

    Application.Calculation = xlCalculationAutomatic
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    Exit Sub

CleanFail:
    Application.Calculation = xlCalculationAutomatic
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    MsgBox "填写产销模板没有完成：" & Err.Description, vbExclamation
End Sub

Private Function LoadStyles(ws As Worksheet) As Variant
    Dim spec(1 To 80, 1 To 10) As Variant
    Dim lastRow As Long
    Dim i As Long
    Dim id As Long
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    For i = 2 To lastRow
        id = CLng(Val(ws.Cells(i, 1).Value))
        If id >= 1 And id <= 80 Then
            spec(id, 1) = ws.Cells(i, 2).Value
            spec(id, 2) = ws.Cells(i, 3).Value
            spec(id, 3) = ws.Cells(i, 4).Value
            spec(id, 4) = ws.Cells(i, 5).Value
            spec(id, 5) = ws.Cells(i, 6).Value
            spec(id, 6) = ws.Cells(i, 7).Value
            spec(id, 7) = ws.Cells(i, 8).Value
            spec(id, 8) = ws.Cells(i, 9).Value
            spec(id, 9) = ws.Cells(i, 10).Value
            spec(id, 10) = ws.Cells(i, 11).Value
        End If
    Next i
    LoadStyles = spec
End Function

Private Sub PaintRuns(dst As Worksheet, ids As Variant, nRows As Long, nCols As Long, topRow As Long, spec As Variant)
    Dim r As Long
    Dim c As Long
    Dim c2 As Long
    Dim id As Long
    For r = 1 To nRows
        c = 1
        Do While c <= nCols
            id = CLng(Val(ids(r, c)))
            c2 = c
            Do While c2 < nCols
                If CLng(Val(ids(r, c2 + 1))) <> id Then Exit Do
                c2 = c2 + 1
            Loop
            If id > 0 Then
                ApplyStyle dst.Range(dst.Cells(topRow + r - 1, c), dst.Cells(topRow + r - 1, c2)), id, spec
            End If
            c = c2 + 1
        Loop
    Next r
End Sub

Private Sub ApplyStyle(rng As Range, id As Long, spec As Variant)
    Dim fillR As Long
    Dim fmt As String
    If id < 1 Or id > UBound(spec, 1) Then Exit Sub
    If Len(CStr(spec(id, 1))) = 0 And Len(CStr(spec(id, 9))) = 0 Then Exit Sub
    fillR = CLng(Val(spec(id, 1)))
    If fillR >= 0 And Len(CStr(spec(id, 1))) > 0 Then
        rng.Interior.Color = RGB(fillR, CLng(Val(spec(id, 2))), CLng(Val(spec(id, 3))))
        rng.Interior.Pattern = xlSolid
    End If
    rng.Font.Bold = (CLng(Val(spec(id, 7))) <> 0)
    If CLng(Val(spec(id, 8))) > 0 Then rng.Font.Size = CLng(Val(spec(id, 8)))
    fmt = CStr(spec(id, 9))
    If Len(fmt) > 0 Then rng.NumberFormat = fmt
    rng.HorizontalAlignment = xlCenter
    rng.VerticalAlignment = xlCenter
    rng.WrapText = (CLng(Val(spec(id, 10))) <> 0)
    If Len(CStr(spec(id, 4))) > 0 Then
        rng.Font.Color = RGB(CLng(Val(spec(id, 4))), CLng(Val(spec(id, 5))), CLng(Val(spec(id, 6))))
    End If
End Sub

Private Sub PaintBizHint(dst As Worksheet, topRow As Long, nRows As Long, bizCol As Long)
    Dim r As Long
    Dim excelRow As Long
    Dim t As String
    Dim p As Long
    For r = 1 To nRows
        excelRow = topRow + r - 1
        t = CStr(dst.Cells(excelRow, bizCol).Value)
        p = InStr(t, "（")
        If p < 1 Then p = InStr(t, "(")
        If p > 1 Then
            dst.Cells(excelRow, bizCol).Characters(1, p - 1).Font.Color = RGB(0, 0, 0)
            dst.Cells(excelRow, bizCol).Characters(p, Len(t) - p + 1).Font.Color = RGB(255, 0, 0)
        End If
    Next r
End Sub
