Attribute VB_Name = "MpsMacroSuiteTemplate"
' 「宏生成模板」尝试：本簿 = 项目信息区下载的文件（只有表头+项目信息）。
' 宏把本簿上传给后端接口，拿回 payload 工作簿（后端按填写副本同一套计算：
' 表头/周列/必填/列宽/样式都在里面），再整片填进本簿新建的「产销数据」表。
' 接口走本机回环免登录，只在本地开发用。填写逻辑与 MpsFillTemplate 同款。
Option Explicit

Private Const API_URL As String = "http://127.0.0.1:8081/poi-api/model-prod-sales/suite-template/payload"

Public Sub 宏生成模板()
    Dim src As Workbook
    Dim period As String
    Dim tempPayload As String
    Dim payloadBytes() As Byte
    Dim payloadWb As Workbook
    Dim dst As Worksheet
    Dim errText As String

    Set src = ThisWorkbook
    period = InputBox("目标月（yyyy-MM）：", "宏生成模板", Format(Date, "yyyy-mm"))
    If Len(period) = 0 Then Exit Sub
    If Not period Like "####-##" Then
        MsgBox "目标月格式应为 yyyy-MM", vbExclamation, "宏生成模板"
        Exit Sub
    End If

    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    On Error GoTo 失败

    payloadBytes = 请求模板(period, src)

    tempPayload = Environ$("TEMP") & "\mps_suite_payload.xlsx"
    写文件字节 tempPayload, payloadBytes
    Set payloadWb = Application.Workbooks.Open(tempPayload, 0, True)

    ' 本簿重建「产销数据」表（已有则先删）
    On Error Resume Next
    src.Worksheets("产销数据").Delete
    On Error GoTo 失败
    Set dst = src.Worksheets.Add(After:=src.Sheets(src.Sheets.Count))
    dst.Name = "产销数据"

    整片填充 payloadWb, dst

    payloadWb.Close SaveChanges:=False
    Set payloadWb = Nothing
    On Error Resume Next
    Kill tempPayload
    On Error GoTo 失败

    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    MsgBox "模板已生成在「产销数据」表。", vbInformation, "宏生成模板"
    Exit Sub

失败:
    errText = Err.Description
    On Error Resume Next
    If Not payloadWb Is Nothing Then payloadWb.Close SaveChanges:=False
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    MsgBox "宏生成模板失败：" & errText, vbCritical, "宏生成模板"
End Sub

' 上传本簿（项目信息）到后端，拿回 payload 工作簿字节。
' 先直读本簿文件；读不了（被占用）时 SaveCopyAs 到 TEMP 再读。
Private Function 请求模板(ByVal period As String, ByVal src As Workbook) As Byte()
    Dim http As Object
    Dim body As Variant
    Dim tempSrc As String

    body = 读文件字节(src.FullName)
    If IsEmpty(body) Then
        tempSrc = Environ$("TEMP") & "\mps_suite_src.xlsx"
        src.SaveCopyAs tempSrc
        body = 读文件字节(tempSrc)
        On Error Resume Next
        Kill tempSrc
        On Error GoTo 0
    End If
    If IsEmpty(body) Then
        Err.Raise vbObjectError + 1, , "读不到本簿文件，请先保存再试"
    End If

    Set http = CreateObject("WinHttp.WinHttpRequest.5.1")
    http.Open "POST", API_URL & "?period=" & period, False
    http.setRequestHeader "Content-Type", "application/octet-stream"
    http.Send body
    If http.Status <> 200 Then
        Err.Raise vbObjectError + 2, , "接口返回 " & http.Status & "：" & http.responseText
    End If
    请求模板 = http.responseBody
End Function

' 以下与 MpsFillTemplate 相同的整片填写，只是数据源在 payload 工作簿里。

Private Sub 整片填充(ByVal payloadWb As Workbook, ByVal dst As Worksheet)
    Dim param As Worksheet
    Dim values As Worksheet
    Dim ids As Worksheet
    Dim styles As Worksheet
    Dim widths As Worksheet
    Dim topRow As Long
    Dim nRows As Long
    Dim nCols As Long
    Dim bizCol As Long
    Dim hideTop As Long
    Dim freezeRows As Long
    Dim vals As Variant
    Dim idArr As Variant
    Dim block As Range
    Dim c As Long
    Dim w As Double
    Dim lvl As Long
    Dim spec As Variant

    Set param = payloadWb.Worksheets("_参数")
    Set values = payloadWb.Worksheets("_格")
    Set ids = payloadWb.Worksheets("_号")
    Set styles = payloadWb.Worksheets("_样式")
    Set widths = payloadWb.Worksheets("_宽")

    topRow = CLng(param.Range("B2").Value)
    nRows = CLng(param.Range("B3").Value)
    nCols = CLng(param.Range("B4").Value)
    If nRows < 1 Or nCols < 1 Then Exit Sub

    Application.Calculation = xlCalculationManual

    vals = values.Range("A1").Resize(nRows, nCols).Value
    idArr = ids.Range("A1").Resize(nRows, nCols).Value
    Set block = dst.Range(dst.Cells(topRow, 1), dst.Cells(topRow + nRows - 1, nCols))
    block.NumberFormat = "@"
    block.Value = vals
    block.Font.Name = "微软雅黑"

    spec = LoadStyles(styles)
    PaintRuns dst, idArr, nRows, nCols, topRow, spec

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
    On Error GoTo 0

    Application.Calculation = xlCalculationAutomatic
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

' 失败返回 Empty（未保存的新簿没有文件路径、文件被占用都会走到这里）
Private Function 读文件字节(ByVal path As String) As Variant
    On Error Resume Next
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.LoadFromFile path
    读文件字节 = stm.Read
    stm.Close
End Function

Private Sub 写文件字节(ByVal path As String, ByRef data() As Byte)
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.Write data
    stm.SaveToFile path, 2
    stm.Close
End Sub
