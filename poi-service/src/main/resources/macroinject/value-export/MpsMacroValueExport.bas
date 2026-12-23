Attribute VB_Name = "MpsMacroValueExport"
' 通用「公式转数值」宏。两个入口：
'   导出数值版     —— 转换当前打开的文件（建议宏放 PERSONAL.XLSB，任何文件 Alt+F8 即转）
'   批量导出数值版 —— 弹窗多选文件，逐个转换，最后统一出报告
' 转换 = 整簿重算 → 逐表整表复制到新簿 → 原位粘贴值 → 另存同目录 原名_数值版.xlsx。
' 源文件不被修改；图表 Sheet 不属于 Worksheets，不会带进数值版。
' 算成错误值的格子在数值版里标浅红底，弹窗列出前 20 个位置。
' 转换过程不 New/CreateObject。执行前核对版本时才用 XMLHTTP 问服务器。
' 失败弹窗会注明死在哪一步，方便定位。

' 弹窗里最多列多少个错误格位置
Private Const MAX_ERR_LIST As Long = 20
Private Const 默认接口根 As String = "http://127.0.0.1:8081/poi-api"

' 功能区「工具」页签的按钮入口。带参数，不出现在宏列表，单步请直接跑「导出数值版」。
Public Sub MpsRunValueExport(ByVal control As Object)
    导出数值版
End Sub

' 转换当前活动工作簿
Public Sub 导出数值版()
    Dim src As Workbook
    Dim target As String
    Dim sheetCount As Long
    Dim errCells As Long
    Dim errListText As String

    If Not 宏版本可用("导出数值版") Then Exit Sub

    Set src = ActiveWorkbook
    If src Is Nothing Then
        MsgBox "当前没有打开的工作簿。", vbExclamation, "导出数值版"
        Exit Sub
    End If
    If src Is ThisWorkbook Then
        If MsgBox("当前文件就是宏所在的工作簿，要转换它自己吗？", _
                  vbYesNo + vbQuestion, "导出数值版") = vbNo Then
            Exit Sub
        End If
    End If

    If 转换工作簿(src, target, sheetCount, errCells, errListText) Then
        Dim msg As String
        msg = "已生成数值版：" & vbCrLf & target & vbCrLf & vbCrLf & _
              "共转换 " & sheetCount & " 张表；原文件没有改动。"
        If errCells > 0 Then
            msg = msg & vbCrLf & vbCrLf & "有 " & errCells & " 个格子算出来是错误值，已在数值版里标浅红底：" & errListText
        End If
        MsgBox msg, IIf(errCells > 0, vbExclamation, vbInformation), "导出数值版"
    Else
        MsgBox "导出数值版失败" & errListText, vbCritical, "导出数值版"
    End If
End Sub

' 弹窗多选文件，逐个转换，最后统一出报告
Public Sub 批量导出数值版()
    Dim picks As Variant
    Dim report As String
    Dim okCount As Long
    Dim failCount As Long
    Dim i As Long
    Dim src As Workbook
    Dim target As String
    Dim sheetCount As Long
    Dim errCells As Long
    Dim errListText As String

    If Not 宏版本可用("批量导出数值版") Then Exit Sub

    picks = Application.GetOpenFilename("Excel 文件 (*.xlsx;*.xlsm),*.xlsx;*.xlsm", , _
                                        "选择要转换的文件（可多选）", , True)
    If VarType(picks) = vbBoolean Then Exit Sub

    report = ""
    okCount = 0
    failCount = 0
    For i = LBound(picks) To UBound(picks)
        Set src = Nothing
        On Error Resume Next
        Set src = Application.Workbooks.Open(CStr(picks(i)), 0, True)
        On Error GoTo 0
        If src Is Nothing Then
            report = report & vbCrLf & "失败  " & 文件名(CStr(picks(i))) & "：文件打不开"
            failCount = failCount + 1
        Else
            If 转换工作簿(src, target, sheetCount, errCells, errListText) Then
                report = report & vbCrLf & "成功  " & 文件名(target) & "（" & sheetCount & " 表"
                If errCells > 0 Then
                    report = report & "；错误格 " & errCells & " 已标红"
                End If
                report = report & "）"
                okCount = okCount + 1
            Else
                report = report & vbCrLf & "失败  " & 文件名(CStr(picks(i))) & " " & errListText
                failCount = failCount + 1
            End If
            src.Close SaveChanges:=False
        End If
    Next i
    MsgBox "批量转换完成：成功 " & okCount & " 份，失败 " & failCount & " 份" & vbCrLf & report, _
           IIf(failCount > 0, vbExclamation, vbInformation), "批量导出数值版"
End Sub

' 核心：返回 True=成功。target/sheetCount/errCells/errListText 带出结果；失败时 errListText 是失败原因。
Private Function 转换工作簿(ByVal src As Workbook, ByRef target As String, ByRef sheetCount As Long, _
                            ByRef errCells As Long, ByRef errListText As String) As Boolean
    Dim newWb As Workbook
    Dim ws As Worksheet
    Dim prevCalc As XlCalculation
    Dim blankCount As Long
    Dim bi As Long
    Dim errListCount As Long
    Dim stepTag As String

    On Error GoTo 失败
    stepTag = "准备工作"
    prevCalc = Application.Calculation
    errListText = ""
    errListCount = 0
    errCells = 0
    sheetCount = 0
    target = ""

    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    ' 关键：先手动重算再冻结。新簿里会有引用源簿工作簿级名称的公式，
    ' 若保持自动重算，复制/粘贴时会被算成 #NAME?。
    Application.Calculation = xlCalculationManual
    Application.StatusBar = "正在重算并转成数值..."

    stepTag = "整簿重算"
    Application.CalculateFull

    ' 另起新工作簿：产出是 xlsx，原文件保持不动
    stepTag = "新建工作簿"
    Set newWb = Application.Workbooks.Add
    ' 空白表（可能多张）先改成不会撞名的临时名，复制完统一删
    blankCount = newWb.Worksheets.Count
    For bi = 1 To blankCount
        On Error Resume Next
        newWb.Worksheets(bi).Name = "临时空表_数值版" & bi
        On Error GoTo 失败
    Next bi

    stepTag = "复制工作表"
    For Each ws In src.Worksheets
        ws.Copy After:=newWb.Sheets(newWb.Sheets.Count)
        sheetCount = sheetCount + 1
    Next ws
    If sheetCount = 0 Then
        Err.Raise vbObjectError + 1, , "这份文件没有可转换的工作表"
    End If
    For bi = 1 To blankCount
        On Error Resume Next
        newWb.Worksheets("临时空表_数值版" & bi).Delete
        On Error GoTo 失败
    Next bi

    stepTag = "冻结为数值"
    For Each ws In newWb.Worksheets
        On Error Resume Next
        ws.Unprotect ""
        ws.Unprotect
        ' 筛选状态下整块粘贴只写可见行，先撤掉自动筛选
        If ws.AutoFilterMode Then ws.AutoFilterMode = False
        ws.UsedRange.Copy
        ws.UsedRange.PasteSpecial xlPasteValues
        Application.CutCopyMode = False
        On Error GoTo 失败
        errCells = errCells + 标红错误格(ws, errListText, errListCount)
    Next ws

    stepTag = "保存数值版"
    target = 数值版路径(src)
    On Error Resume Next
    Kill target
    On Error GoTo 失败
    newWb.SaveAs Filename:=target, FileFormat:=51, CreateBackup:=False
    newWb.Close SaveChanges:=False
    Set newWb = Nothing

    收尾 prevCalc
    转换工作簿 = True
    Exit Function

失败:
    errListText = "（" & stepTag & "）错误 " & Err.Number & "：" & Err.Description
    On Error Resume Next
    If Not newWb Is Nothing Then newWb.Close SaveChanges:=False
    收尾 prevCalc
    转换工作簿 = False
End Function

Private Sub 收尾(ByVal prevCalc As XlCalculation)
    On Error Resume Next
    Application.StatusBar = False
    Application.Calculation = prevCalc
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
End Sub

' 错误格标浅红底，位置拼进 errListText（最多 MAX_ERR_LIST 条，够提示就行）。返回本表错误格数。
Private Function 标红错误格(ByVal ws As Worksheet, ByRef errListText As String, ByRef errListCount As Long) As Long
    Dim errs As Range
    Dim area As Range
    Dim cell As Range
    On Error Resume Next
    Set errs = ws.UsedRange.SpecialCells(xlCellTypeConstants, xlErrors)
    On Error GoTo 0
    If errs Is Nothing Then Exit Function
    errs.Interior.Color = RGB(255, 199, 206)
    标红错误格 = errs.Cells.Count
    For Each area In errs.Areas
        For Each cell In area.Cells
            If errListCount >= MAX_ERR_LIST Then Exit For
            errListText = errListText & vbCrLf & "  " & ws.Name & "!" & cell.Address(False, False) & " " & cell.Text
            errListCount = errListCount + 1
        Next cell
        If errListCount >= MAX_ERR_LIST Then Exit For
    Next area
End Function

Private Function 数值版路径(ByVal src As Workbook) As String
    Dim folder As String
    Dim base As String
    Dim dot As Long
    folder = src.Path
    If folder = "" Then
        folder = Environ$("TEMP")
    End If
    base = src.Name
    dot = InStrRev(base, ".")
    If dot > 1 Then base = Left$(base, dot - 1)
    数值版路径 = folder & "\" & base & "_数值版.xlsx"
End Function

Private Function 文件名(ByVal path As String) As String
    Dim p As Long
    p = InStrRev(path, "\")
    If p > 0 Then
        文件名 = Mid$(path, p + 1)
    Else
        文件名 = path
    End If
End Function

' 注入时写下的版本号。执行前对服务器当前号。对不上就停，让人重新注入。
' 问不到服务器时先照常执行，避免断网时宏完全不能用。
Private Function 宏版本可用(ByVal 标题 As String) As Boolean
    Dim stamped As String
    Dim packId As String
    Dim rev As String
    packId = "valueExport"
    stamped = 读名称("MiRev_valueExport")
    If Len(stamped) = 0 Then
        Dim oldPack As String
        oldPack = 读名称("MiMacroPack")
        If Len(oldPack) = 0 Or StrComp(oldPack, packId, vbTextCompare) = 0 Then
            stamped = 读名称("MiMacroRev")
        End If
    End If
    If Len(stamped) = 0 Then
        宏版本可用 = True
        Exit Function
    End If
    rev = 取宏版本号(packId)
    If Len(rev) = 0 Or rev = stamped Then
        宏版本可用 = True
        Exit Function
    End If
    MsgBox "宏版本已更新，请到宏注入页重新注入后再执行。", vbExclamation, 标题
End Function

Private Function 取宏版本号(ByVal packId As String) As String
    Dim http As Object
    Dim rev As String
    On Error Resume Next
    Set http = CreateObject("MSXML2.XMLHTTP")
    http.Open "GET", 接口根() & "/macro-inject/version?packId=" & packId, False
    http.setRequestHeader "Accept", "text/plain"
    http.send
    If Err.Number <> 0 Then Exit Function
    If http.Status <> 200 Then Exit Function
    rev = Trim$(CStr(http.responseText))
    If Left$(rev, 1) = ChrW(&HFEFF) Then rev = Trim$(Mid$(rev, 2))
    取宏版本号 = rev
End Function

Private Function 接口根() As String
    Dim raw As String
    raw = 读名称("MiApiBase")
    Do While Len(raw) > 0 And Right$(raw, 1) = "/"
        raw = Left$(raw, Len(raw) - 1)
    Loop
    If Len(raw) = 0 Then raw = 默认接口根
    接口根 = raw
End Function

Private Function 读名称(ByVal name As String) As String
    Dim raw As String
    On Error Resume Next
    raw = ThisWorkbook.Names(name).RefersTo
    On Error GoTo 0
    raw = Trim$(raw)
    If Left$(raw, 1) = "=" Then raw = Mid$(raw, 2)
    If Len(raw) >= 2 Then
        If Left$(raw, 1) = """" And Right$(raw, 1) = """" Then raw = Mid$(raw, 2, Len(raw) - 2)
    End If
    读名称 = Trim$(raw)
End Function
