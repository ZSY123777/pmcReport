Attribute VB_Name = "MiRdCheck"
' 校验表头、机种客户配置表头、月份和日期表头。
' 主表「投产规划-RD」，副表「销售预测&销售目标」。
' 机种、客户、配置、业务分类一一对应后，再对月份数量。不对的格子标大红底。

Private Const 默认接口根 As String = "http://127.0.0.1:8081/poi-api"
Private Const 宏名称 As String = "校验表头、机种客户配置表头、月份和日期表头"
Private Const 主表名 As String = "投产规划-RD"
Private Const 副表名 As String = "销售预测&销售目标"
Private Const 旧标记表名 As String = "_校验标记"
Private Const 标记根 As String = "miRdCheckMarks"
Private Const 大红 As Long = 255

Private 已标 As Object
Private 原色 As Object
Private 标红数 As Long

Public Sub MiRunRdCheck(ByVal control As Object)
    校验表头
End Sub

Public Sub MiClearRdCheck(ByVal control As Object)
    清除校验底色
End Sub

Public Sub MiRunRdHeaderCheck(ByVal control As Object)
    识别月份日期表头
End Sub

Public Sub 识别月份日期表头()
    Dim mainWs As Worksheet
    Dim subWs As Worksheet
    Dim mainHeader As Long
    Dim subHeader As Long
    Dim lastMainCol As Long
    Dim lastSubCol As Long
    Dim mainMonths As Object
    Dim subMonths As Object
    Dim mainDates As Collection
    Dim 标题 As String
    Dim msg As String
    Dim bad As Boolean

    标题 = "识别月份日期表头"
    If Not 宏版本可用(标题) Then Exit Sub
    Set mainWs = 找表(主表名)
    Set subWs = 找表(副表名)
    If mainWs Is Nothing Then
        MsgBox "找不到表：" & 主表名, vbExclamation, 标题
        Exit Sub
    End If
    If subWs Is Nothing Then
        MsgBox "找不到表：" & 副表名, vbExclamation, 标题
        Exit Sub
    End If

    On Error GoTo 失败
    mainHeader = 找主表表头行(mainWs)
    subHeader = 找副表表头行(subWs)
    If mainHeader = 0 Then
        MsgBox "主表找不到表头行。表头行应有 PC、项目代码、机种、客户、配置。", vbExclamation, 标题
        Exit Sub
    End If
    If subHeader = 0 Then
        MsgBox "副表找不到表头行。表头行应有 机种、客户、配置、业务分类。", vbExclamation, 标题
        Exit Sub
    End If

    lastMainCol = 最后用到列(mainWs, mainHeader)
    lastSubCol = 最后用到列(subWs, subHeader)
    Set mainMonths = CreateObject("Scripting.Dictionary")
    Set mainDates = New Collection
    识别主表月份和日期 mainWs, mainHeader, lastMainCol, 17, mainMonths, mainDates
    Set subMonths = 识别副表月份(subWs, subHeader, lastSubCol)

    msg = 写出表头识别结果(mainWs, mainHeader, subWs, subHeader, mainMonths, subMonths, mainDates, bad)
    If bad Then
        MsgBox msg, vbExclamation, 标题
    Else
        MsgBox msg, vbInformation, 标题
    End If
    Exit Sub
失败:
    MsgBox 标题 & "失败：" & Err.Description, vbCritical, 标题
End Sub

Public Sub MiRunRdMonthValueCheck(ByVal control As Object)
    校验月份格子数值
End Sub

Public Sub MiRunRdMonthToDate(ByVal control As Object)
    月份平均到日期
End Sub

Public Sub 校验月份格子数值()
    Dim mainWs As Worksheet
    Dim subWs As Worksheet
    Dim mainHeader As Long
    Dim subHeader As Long
    Dim lastMainCol As Long
    Dim lastSubCol As Long
    Dim mainCols As Object
    Dim subCols As Object
    Dim mainMonths As Object
    Dim subMonths As Object
    Dim mainDates As Collection
    Dim 标题 As String
    Dim bad As Boolean
    Dim headerMsg As String
    Dim pairCount As Long
    Dim missCount As Long
    Dim oldCalc As XlCalculation

    标题 = "校验月份格子数值"
    If Not 宏版本可用(标题) Then Exit Sub
    Set mainWs = 找表(主表名)
    Set subWs = 找表(副表名)
    If mainWs Is Nothing Then
        MsgBox "找不到表：" & 主表名, vbExclamation, 标题
        Exit Sub
    End If
    If subWs Is Nothing Then
        MsgBox "找不到表：" & 副表名, vbExclamation, 标题
        Exit Sub
    End If

    On Error GoTo 失败
    mainHeader = 找主表表头行(mainWs)
    subHeader = 找副表表头行(subWs)
    If mainHeader = 0 Then
        MsgBox "主表找不到表头行。表头行应有 PC、项目代码、机种、客户、配置。", vbExclamation, 标题
        Exit Sub
    End If
    If subHeader = 0 Then
        MsgBox "副表找不到表头行。表头行应有 机种、客户、配置、业务分类。", vbExclamation, 标题
        Exit Sub
    End If

    lastMainCol = 最后用到列(mainWs, mainHeader)
    lastSubCol = 最后用到列(subWs, subHeader)
    Set mainCols = 收主表表头(mainWs, mainHeader, lastMainCol)
    Set subCols = 收副表表头(subWs, subHeader, lastSubCol)
    If Not (mainCols.Exists("机种") And mainCols.Exists("客户") And mainCols.Exists("配置") _
        And subCols.Exists("机种") And subCols.Exists("客户") And subCols.Exists("配置") _
        And subCols.Exists("业务分类")) Then
        MsgBox "机种、客户、配置、业务分类表头还没齐，请先核对这些表头。", vbExclamation, 标题
        Exit Sub
    End If

    Set mainMonths = CreateObject("Scripting.Dictionary")
    Set mainDates = New Collection
    识别主表月份和日期 mainWs, mainHeader, lastMainCol, 17, mainMonths, mainDates
    Set subMonths = 识别副表月份(subWs, subHeader, lastSubCol)
    headerMsg = 写出表头识别结果(mainWs, mainHeader, subWs, subHeader, mainMonths, subMonths, mainDates, bad)
    If bad Then
        MsgBox "月份表头还对不上，请先跑「识别月份日期表头」。" & vbCrLf & vbCrLf & headerMsg, vbExclamation, 标题
        Exit Sub
    End If

    Application.ScreenUpdating = False
    oldCalc = Application.Calculation
    Application.Calculation = xlCalculationManual
    准备月格标记 mainWs, mainHeader, mainMonths
    Set 已标 = CreateObject("Scripting.Dictionary")
    标红数 = 0
    比较月份格子数值 mainWs, mainHeader, subWs, subHeader, mainCols, subCols, 17, mainMonths, subMonths, pairCount
    missCount = 标红数
    保存标记
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True

    If pairCount = 0 Then
        MsgBox "没有对上的机种、客户、配置、业务分类，月份格子先不比。", vbExclamation, 标题
    ElseIf missCount = 0 Then
        MsgBox "月份格子数值都对上了。比对了 " & pairCount & " 对销售预测/销售目标。", vbInformation, 标题
    Else
        MsgBox "有 " & missCount & " 个主表月份格子和副表不相等，已标出。比对了 " & pairCount & " 对销售预测/销售目标。", vbExclamation, 标题
    End If
    Exit Sub
失败:
    On Error Resume Next
    保存标记
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True
    On Error GoTo 0
    MsgBox 标题 & "失败：" & Err.Description, vbCritical, 标题
End Sub

Public Sub 月份平均到日期()
    Dim mainWs As Worksheet
    Dim mainHeader As Long
    Dim lastMainCol As Long
    Dim mainMonths As Object
    Dim mainDates As Collection
    Dim dateColsByMonth As Object
    Dim 标题 As String
    Dim msg As String
    Dim writtenRows As Long
    Dim oldCalc As XlCalculation
    Dim dateOk As Boolean

    标题 = "月份平均到日期"
    If Not 宏版本可用(标题) Then Exit Sub
    Set mainWs = 找表(主表名)
    If mainWs Is Nothing Then
        MsgBox "找不到表：" & 主表名, vbExclamation, 标题
        Exit Sub
    End If

    On Error GoTo 失败
    mainHeader = 找主表表头行(mainWs)
    If mainHeader = 0 Then
        MsgBox "主表找不到表头行。表头行应有 PC、项目代码、机种、客户、配置。", vbExclamation, 标题
        Exit Sub
    End If
    If mainHeader < 2 Then
        MsgBox "日期表头上一行没有辅助标记，先不平均。", vbExclamation, 标题
        Exit Sub
    End If

    lastMainCol = 最后用到列(mainWs, mainHeader)
    Set mainMonths = CreateObject("Scripting.Dictionary")
    Set mainDates = New Collection
    识别主表月份和日期 mainWs, mainHeader, lastMainCol, 17, mainMonths, mainDates
    If mainDates.Count = 0 Then
        MsgBox "主表没有识别到日期表头。", vbExclamation, 标题
        Exit Sub
    End If
    If mainMonths.Count = 0 Then
        MsgBox "主表没有识别到月份表头。", vbExclamation, 标题
        Exit Sub
    End If

    日期范围文字 mainWs, mainHeader, mainDates, dateOk
    Set dateColsByMonth = CreateObject("Scripting.Dictionary")
    msg = 写出日期识别和天数(mainWs, mainHeader, mainMonths, mainDates, dateColsByMonth, dateOk)
    If dateColsByMonth.Count = 0 Then
        MsgBox msg, vbExclamation, 标题
        Exit Sub
    End If

    Application.ScreenUpdating = False
    oldCalc = Application.Calculation
    Application.Calculation = xlCalculationManual
    writtenRows = 把月份平均到日期(mainWs, mainHeader, mainMonths, dateColsByMonth)
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True

    msg = msg & vbCrLf & vbCrLf & "已把 " & writtenRows & " 行销售预测/销售目标的月份值，按当月天数平均写进对应日期格。"
    MsgBox msg, vbInformation, 标题
    Exit Sub
失败:
    On Error Resume Next
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True
    On Error GoTo 0
    MsgBox 标题 & "失败：" & Err.Description, vbCritical, 标题
End Sub

Public Sub 清除校验底色()
    Dim raw As String
    Dim 清除标题 As String
    清除标题 = "清除校验底色"
    If Not 宏版本可用(清除标题) Then Exit Sub

    raw = 读旧表标记()
    If Len(raw) = 0 Then raw = 读内部标记()
    If Len(raw) = 0 Then
        MsgBox "没有可清除的校验底色。", vbInformation, 清除标题
        Exit Sub
    End If

    On Error GoTo 失败
    Application.ScreenUpdating = False
    还原上次标红
    Application.ScreenUpdating = True
    MsgBox "已清除校验底色。", vbInformation, 清除标题
    Exit Sub
失败:
    On Error Resume Next
    Application.ScreenUpdating = True
    On Error GoTo 0
    MsgBox 清除标题 & "失败：" & Err.Description, vbCritical, 清除标题
End Sub

Public Sub 校验表头()
    Dim mainWs As Worksheet
    Dim subWs As Worksheet
    Dim errText As String
    Dim oldCalc As XlCalculation

    If Not 宏版本可用(宏名称) Then Exit Sub
    Set mainWs = 找表(主表名)
    Set subWs = 找表(副表名)
    If mainWs Is Nothing Then
        MsgBox "找不到表：" & 主表名, vbExclamation, 宏名称
        Exit Sub
    End If
    If subWs Is Nothing Then
        MsgBox "找不到表：" & 副表名, vbExclamation, 宏名称
        Exit Sub
    End If

    On Error GoTo 失败
    Application.ScreenUpdating = False
    oldCalc = Application.Calculation
    Application.Calculation = xlCalculationManual
    还原上次标红
    准备标记
    Set 已标 = CreateObject("Scripting.Dictionary")
    标红数 = 0
    ThisWorkbook.Activate

    If Not 执行校验(mainWs, subWs, errText) Then
        保存标记
        Application.Calculation = oldCalc
        Application.ScreenUpdating = True
        MsgBox errText, vbExclamation, 宏名称
        Exit Sub
    End If

    保存标记
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True
    If 标红数 = 0 Then
        MsgBox "校验完成，表头和月份数据都对上了。", vbInformation, 宏名称
    Else
        MsgBox "校验完成，有 " & 标红数 & " 处不对，已标大红底。", vbExclamation, 宏名称
    End If
    Exit Sub
失败:
    On Error Resume Next
    保存标记
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True
    On Error GoTo 0
    MsgBox 宏名称 & "失败：" & Err.Description, vbCritical, 宏名称
End Sub

Private Function 执行校验(ByVal mainWs As Worksheet, ByVal subWs As Worksheet, ByRef errText As String) As Boolean
    Dim mainHeader As Long
    Dim subHeader As Long
    Dim mainCols As Object
    Dim subCols As Object
    Dim mainMonths As Object
    Dim subMonths As Object
    Dim mainDates As Collection
    Dim catCol As Long
    Dim lastMainCol As Long
    Dim lastSubCol As Long

    mainHeader = 找主表表头行(mainWs)
    subHeader = 找副表表头行(subWs)
    If mainHeader = 0 Then
        errText = "主表找不到表头行。表头行应有 PC、项目代码、机种、客户、配置。"
        Exit Function
    End If
    If subHeader = 0 Then
        errText = "副表找不到表头行。表头行应有 机种、客户、配置、业务分类。"
        Exit Function
    End If

    lastMainCol = 最后用到列(mainWs, mainHeader)
    lastSubCol = 最后用到列(subWs, subHeader)
    Set mainCols = 收主表表头(mainWs, mainHeader, lastMainCol)
    Set subCols = 收副表表头(subWs, subHeader, lastSubCol)
    核主表固定表头 mainWs, mainHeader, mainCols
    核副表固定表头 subWs, subHeader, subCols

    catCol = 17
    If Not mainCols.Exists("料号") Then
        标红 mainWs.Cells(mainHeader, catCol)
    ElseIf CLng(mainCols("料号")) + 1 <> catCol Then
        标红 mainWs.Cells(mainHeader, CLng(mainCols("料号")))
        标红 mainWs.Cells(mainHeader, catCol)
    End If

    Set mainMonths = CreateObject("Scripting.Dictionary")
    Set mainDates = New Collection
    收主表月份和日期 mainWs, mainHeader, lastMainCol, catCol, mainMonths, mainDates
    Set subMonths = 收副表月份(subWs, subHeader, lastSubCol)
    核月份表头对应 mainWs, mainHeader, subWs, subHeader, mainMonths, subMonths
    核日期表头 mainWs, mainHeader, mainDates

    If mainCols.Exists("机种") And mainCols.Exists("客户") And mainCols.Exists("配置") _
       And subCols.Exists("机种") And subCols.Exists("客户") And subCols.Exists("配置") _
       And subCols.Exists("业务分类") Then
        核分类和月份数据 mainWs, mainHeader, subWs, subHeader, mainCols, subCols, catCol, mainMonths, subMonths
    End If

    执行校验 = True
End Function

Private Function 找主表表头行(ByVal ws As Worksheet) As Long
    Dim r As Long
    Dim lastScan As Long
    lastScan = 12
    For r = 1 To lastScan
        If 行有表头(ws, r, "PC") And 行有表头(ws, r, "项目代码") And 行有表头(ws, r, "机种") Then
            找主表表头行 = r
            Exit Function
        End If
    Next r
End Function

Private Function 找副表表头行(ByVal ws As Worksheet) As Long
    Dim r As Long
    For r = 1 To 8
        If 行有表头(ws, r, "机种") And 行有表头(ws, r, "客户") And 行有表头(ws, r, "配置") And 行有表头(ws, r, "业务分类") Then
            找副表表头行 = r
            Exit Function
        End If
    Next r
End Function

Private Function 行有表头(ByVal ws As Worksheet, ByVal r As Long, ByVal name As String) As Boolean
    Dim c As Long
    Dim lastCol As Long
    lastCol = 最后用到列(ws, r)
    If lastCol > 40 Then lastCol = 40
    For c = 1 To lastCol
        If 规范文本(格子文本(ws.Cells(r, c))) = name Then
            行有表头 = True
            Exit Function
        End If
    Next c
End Function

Private Function 收主表表头(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long) As Object
    Dim map As Object
    Dim c As Long
    Dim name As String
    Set map = CreateObject("Scripting.Dictionary")
    If lastCol > 16 Then lastCol = 16
    For c = 1 To lastCol
        name = 规范文本(格子文本(ws.Cells(headerRow, c)))
        If Len(name) > 0 And Not map.Exists(name) Then map.Add name, c
    Next c
    Set 收主表表头 = map
End Function

Private Function 收副表表头(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long) As Object
    Dim map As Object
    Dim c As Long
    Dim name As String
    Set map = CreateObject("Scripting.Dictionary")
    If lastCol > 20 Then lastCol = 20
    For c = 1 To lastCol
        name = 规范文本(格子文本(ws.Cells(headerRow, c)))
        If Len(name) > 0 And Not map.Exists(name) Then map.Add name, c
    Next c
    Set 收副表表头 = map
End Function

Private Sub 核主表固定表头(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal cols As Object)
    Dim names As Variant
    Dim i As Long
    names = Array("PC", "项目代码", "制程", "机种", "客户", "配置", "WIP", "库存", "订单", "料号")
    For i = LBound(names) To UBound(names)
        If Not cols.Exists(CStr(names(i))) Then
            标红 ws.Cells(headerRow, 1)
            标红缺表头 ws, headerRow, CStr(names(i)), 16
        End If
    Next i
End Sub

Private Sub 核副表固定表头(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal cols As Object)
    Dim names As Variant
    Dim i As Long
    names = Array("机种", "客户", "配置", "业务分类")
    For i = LBound(names) To UBound(names)
        If Not cols.Exists(CStr(names(i))) Then
            标红 ws.Cells(headerRow, 1)
            标红缺表头 ws, headerRow, CStr(names(i)), 8
        End If
    Next i
End Sub

Private Sub 标红缺表头(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal name As String, ByVal scanTo As Long)
    Dim c As Long
    For c = 1 To scanTo
        If InStr(1, 规范文本(格子文本(ws.Cells(headerRow, c))), name, vbTextCompare) > 0 Then
            标红 ws.Cells(headerRow, c)
        End If
    Next c
End Sub

Private Sub 识别主表月份和日期(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long, _
                             ByVal catCol As Long, ByVal months As Object, ByVal dates As Collection)
    Dim c As Long
    Dim cell As Range
    Dim key As String
    Dim phase As String
    phase = "月份"
    For c = catCol + 1 To lastCol
        Set cell = ws.Cells(headerRow, c)
        If 格子空(cell) Then GoTo 下一识别列
        If 是月份表头(cell) Then
            If phase = "月份" Then
                key = 月份键(cell)
                If Len(key) > 0 And Not months.Exists(key) Then months.Add key, c
            End If
        ElseIf 是日期值(cell) Then
            phase = "日期"
            dates.Add c
        End If
下一识别列:
    Next c
End Sub

Private Function 识别副表月份(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long) As Object
    Dim map As Object
    Dim c As Long
    Dim key As String
    Set map = CreateObject("Scripting.Dictionary")
    For c = 1 To lastCol
        key = 月份键(ws.Cells(headerRow, c))
        If Len(key) > 0 And Not map.Exists(key) Then map.Add key, c
    Next c
    Set 识别副表月份 = map
End Function

Private Function 写出表头识别结果(ByVal mainWs As Worksheet, ByVal mainHeader As Long, _
                               ByVal subWs As Worksheet, ByVal subHeader As Long, _
                               ByVal mainMonths As Object, ByVal subMonths As Object, _
                               ByVal mainDates As Collection, ByRef bad As Boolean) As String
    Dim msg As String
    Dim mainOnly As String
    Dim subOnly As String
    Dim keys As Variant
    Dim i As Long
    Dim key As String
    Dim dateOk As Boolean

    bad = False
    msg = "主表月份表头：" & 月份范围文字(mainMonths) & vbCrLf
    msg = msg & "主表日期表头：" & 日期范围文字(mainWs, mainHeader, mainDates, dateOk) & vbCrLf
    msg = msg & "副表月份表头：" & 月份范围文字(subMonths) & vbCrLf & vbCrLf

    If mainMonths.Count = 0 Then
        bad = True
        msg = msg & "主表没有识别到月份表头。" & vbCrLf
    End If
    If subMonths.Count = 0 Then
        bad = True
        msg = msg & "副表没有识别到月份表头。" & vbCrLf
    End If
    If mainDates.Count = 0 Then
        bad = True
        msg = msg & "主表没有识别到日期表头。" & vbCrLf
    ElseIf Not dateOk Then
        bad = True
        msg = msg & "主表日期表头没有按天连续。" & vbCrLf
    End If

    If mainMonths.Count > 0 Then
        keys = 字典键数组(mainMonths)
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            If Not subMonths.Exists(key) Then
                If Len(mainOnly) > 0 Then mainOnly = mainOnly & "、"
                mainOnly = mainOnly & key
            End If
        Next i
    End If
    If subMonths.Count > 0 Then
        keys = 字典键数组(subMonths)
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            If Not mainMonths.Exists(key) Then
                If Len(subOnly) > 0 Then subOnly = subOnly & "、"
                subOnly = subOnly & key
            End If
        Next i
    End If

    If Len(mainOnly) > 0 Then
        bad = True
        msg = msg & "主表有、副表没有：" & mainOnly & vbCrLf
    End If
    If Len(subOnly) > 0 Then
        bad = True
        msg = msg & "副表有、主表没有：" & subOnly & vbCrLf
    End If
    If Not bad Then
        msg = msg & "主表月份和副表月份能对应。"
    Else
        msg = msg & "主表月份和副表月份对不上。"
    End If
    写出表头识别结果 = msg
End Function

Private Function 月份范围文字(ByVal months As Object) As String
    Dim keys As Variant
    Dim i As Long
    Dim minKey As String
    Dim maxKey As String
    Dim key As String
    If months Is Nothing Or months.Count = 0 Then
        月份范围文字 = "没有识别到"
        Exit Function
    End If
    keys = 字典键数组(months)
    minKey = CStr(keys(LBound(keys)))
    maxKey = minKey
    For i = LBound(keys) To UBound(keys)
        key = CStr(keys(i))
        If key < minKey Then minKey = key
        If key > maxKey Then maxKey = key
    Next i
    月份范围文字 = minKey & " 至 " & maxKey & "，共 " & CStr(months.Count) & " 个"
End Function

Private Function 日期范围文字(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal dates As Collection, ByRef dateOk As Boolean) As String
    Dim i As Long
    Dim prev As Date
    Dim cur As Date
    Dim c As Long
    Dim firstDate As String
    Dim lastDate As String
    dateOk = True
    If dates Is Nothing Or dates.Count = 0 Then
        日期范围文字 = "没有识别到"
        dateOk = False
        Exit Function
    End If
    For i = 1 To dates.Count
        c = CLng(dates(i))
        cur = CDate(ws.Cells(headerRow, c).Value2)
        If i > 1 And cur <> prev + 1 Then dateOk = False
        prev = cur
    Next i
    firstDate = Format$(CDate(ws.Cells(headerRow, CLng(dates(1))).Value2), "yyyy-mm-dd")
    lastDate = Format$(CDate(ws.Cells(headerRow, CLng(dates(dates.Count))).Value2), "yyyy-mm-dd")
    日期范围文字 = firstDate & " 至 " & lastDate & "，共 " & CStr(dates.Count) & " 天"
End Function

Private Sub 收主表月份和日期(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long, _
                             ByVal catCol As Long, ByVal months As Object, ByVal dates As Collection)
    Dim c As Long
    Dim cell As Range
    Dim key As String
    Dim phase As String
    Dim d As Date
    phase = "月份"
    For c = catCol + 1 To lastCol
        Set cell = ws.Cells(headerRow, c)
        If 格子空(cell) Then GoTo 下一列
        If 是月份表头(cell) Then
            If phase <> "月份" Then
                标红 cell
            Else
                key = 月份键(cell)
                If Len(key) = 0 Then
                    标红 cell
                ElseIf months.Exists(key) Then
                    标红 cell
                    标红 ws.Cells(headerRow, CLng(months(key)))
                Else
                    months.Add key, c
                End If
                If Not 月份显示对(cell) Then 标红 cell
            End If
        ElseIf 是日期值(cell) Then
            phase = "日期"
            dates.Add c
            If Not 日期显示对(cell) Then 标红 cell
        Else
            标红 cell
        End If
下一列:
    Next c
End Sub

Private Function 收副表月份(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long) As Object
    Dim map As Object
    Dim c As Long
    Dim cell As Range
    Dim key As String
    Dim started As Boolean
    Set map = CreateObject("Scripting.Dictionary")
    For c = 1 To lastCol
        Set cell = ws.Cells(headerRow, c)
        key = 月份键(cell)
        If Len(key) > 0 Then
            started = True
            If map.Exists(key) Then
                标红 cell
                标红 ws.Cells(headerRow, CLng(map(key)))
            Else
                map.Add key, c
            End If
            If Not 副表月份显示对(cell) Then 标红 cell
        ElseIf started And Not 格子空(cell) Then
            标红 cell
        End If
    Next c
    Set 收副表月份 = map
End Function

Private Sub 核月份表头对应(ByVal mainWs As Worksheet, ByVal mainHeader As Long, _
                         ByVal subWs As Worksheet, ByVal subHeader As Long, _
                         ByVal mainMonths As Object, ByVal subMonths As Object)
    Dim keys As Variant
    Dim i As Long
    Dim key As String
    If mainMonths.Count = 0 Then 标红 mainWs.Cells(mainHeader, 18)
    If subMonths.Count = 0 Then 标红 subWs.Cells(subHeader, 1)

    If mainMonths.Count > 0 Then
        keys = 字典键数组(mainMonths)
        核月份连续 mainWs, mainHeader, mainMonths, keys
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            If Not subMonths.Exists(key) Then
                标红 mainWs.Cells(mainHeader, CLng(mainMonths(key)))
            End If
        Next i
    End If

    If subMonths.Count > 0 Then
        keys = 字典键数组(subMonths)
        核月份连续 subWs, subHeader, subMonths, keys
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            If Not mainMonths.Exists(key) Then
                标红 subWs.Cells(subHeader, CLng(subMonths(key)))
            End If
        Next i
    End If
End Sub

Private Sub 核月份连续(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal months As Object, ByVal keys As Variant)
    Dim i As Long
    Dim key As String
    Dim maxKey As String
    Dim nextKey As String
    If Not IsArray(keys) Then Exit Sub
    maxKey = CStr(keys(LBound(keys)))
    For i = LBound(keys) To UBound(keys)
        key = CStr(keys(i))
        If key > maxKey Then maxKey = key
    Next i
    For i = LBound(keys) To UBound(keys)
        key = CStr(keys(i))
        If key <> maxKey Then
            nextKey = 下一月份(key)
            If Not months.Exists(nextKey) Then
                标红 ws.Cells(headerRow, CLng(months(key)))
            End If
        End If
    Next i
End Sub

Private Sub 核日期表头(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal dates As Collection)
    Dim i As Long
    Dim c As Long
    Dim prev As Date
    Dim cur As Date
    If dates.Count = 0 Then
        标红 ws.Cells(headerRow, 33)
        Exit Sub
    End If
    For i = 1 To dates.Count
        c = CLng(dates(i))
        cur = CDate(ws.Cells(headerRow, c).Value2)
        If i > 1 Then
            If cur <> prev + 1 Then
                标红 ws.Cells(headerRow, c)
                标红 ws.Cells(headerRow, CLng(dates(i - 1)))
            End If
        End If
        prev = cur
    Next i
End Sub

Private Sub 核分类和月份数据(ByVal mainWs As Worksheet, ByVal mainHeader As Long, _
                           ByVal subWs As Worksheet, ByVal subHeader As Long, _
                           ByVal mainCols As Object, ByVal subCols As Object, ByVal catCol As Long, _
                           ByVal mainMonths As Object, ByVal subMonths As Object)
    Dim mainLast As Long
    Dim subLast As Long
    Dim r As Long
    Dim biz As String
    Dim model As String
    Dim cust As String
    Dim cfg As String
    Dim carryModel As String
    Dim carryCust As String
    Dim carryCfg As String
    Dim key As String
    Dim mainMap As Object
    Dim subMap As Object
    Dim mainCount As Object
    Dim subCount As Object
    Dim keys As Variant
    Dim i As Long
    Dim monthKeys As Variant
    Dim mk As String
    Dim j As Long
    Dim mainRow As Long
    Dim subRow As Long
    Dim mainVal As Double
    Dim subVal As Double
    Dim keyRow As Long

    Set mainMap = CreateObject("Scripting.Dictionary")
    Set subMap = CreateObject("Scripting.Dictionary")
    Set mainCount = CreateObject("Scripting.Dictionary")
    Set subCount = CreateObject("Scripting.Dictionary")

    mainLast = 最后数据行(mainWs, mainHeader, catCol)
    For r = mainHeader + 1 To mainLast
        model = 规范文本(格子文本(mainWs.Cells(r, CLng(mainCols("机种")))))
        cust = 规范文本(格子文本(mainWs.Cells(r, CLng(mainCols("客户")))))
        cfg = 规范文本(格子文本(mainWs.Cells(r, CLng(mainCols("配置")))))
        If Len(model) > 0 Or Len(cust) > 0 Or Len(cfg) > 0 Then
            carryModel = model
            carryCust = cust
            carryCfg = cfg
        Else
            model = carryModel
            cust = carryCust
            cfg = carryCfg
        End If
        biz = 规范文本(格子文本(mainWs.Cells(r, catCol)))
        If biz <> "销售预测" And biz <> "销售目标" Then GoTo 下一主行
        If Len(model) = 0 And Len(cust) = 0 And Len(cfg) = 0 Then GoTo 下一主行
        If Len(model) = 0 Or Len(cust) = 0 Or Len(cfg) = 0 Then
            标红分类格 mainWs, r, mainCols, catCol, True
            GoTo 下一主行
        End If
        key = model & "|" & cust & "|" & cfg & "|" & biz
        If mainCount.Exists(key) Then
            mainCount(key) = CLng(mainCount(key)) + 1
            标红分类格 mainWs, CLng(mainMap(key)), mainCols, catCol, True
            标红分类格 mainWs, r, mainCols, catCol, True
        Else
            mainCount.Add key, 1
            mainMap.Add key, r
        End If
下一主行:
    Next r

    subLast = 最后数据行(subWs, subHeader, CLng(subCols("业务分类")))
    For r = subHeader + 1 To subLast
        model = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("机种")))))
        cust = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("客户")))))
        cfg = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("配置")))))
        biz = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("业务分类")))))
        If Len(model) = 0 And Len(cust) = 0 And Len(cfg) = 0 Then GoTo 下一副行
        If biz <> "销售预测" And biz <> "销售目标" Then
            标红分类格 subWs, r, subCols, CLng(subCols("业务分类")), False
            GoTo 下一副行
        End If
        If Len(model) = 0 Or Len(cust) = 0 Or Len(cfg) = 0 Then
            标红分类格 subWs, r, subCols, CLng(subCols("业务分类")), False
            GoTo 下一副行
        End If
        key = model & "|" & cust & "|" & cfg & "|" & biz
        If subCount.Exists(key) Then
            subCount(key) = CLng(subCount(key)) + 1
            标红分类格 subWs, CLng(subMap(key)), subCols, CLng(subCols("业务分类")), False
            标红分类格 subWs, r, subCols, CLng(subCols("业务分类")), False
        Else
            subCount.Add key, 1
            subMap.Add key, r
        End If
下一副行:
    Next r

    If mainMap.Count > 0 Then
        keys = 字典键数组(mainMap)
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            mainRow = CLng(mainMap(key))
            If CLng(mainCount(key)) > 1 Then GoTo 下一主键
            If Not subMap.Exists(key) Then
                标红分类格 mainWs, mainRow, mainCols, catCol, True
                GoTo 下一主键
            End If
            If CLng(subCount(key)) > 1 Then
                标红分类格 mainWs, mainRow, mainCols, catCol, True
                GoTo 下一主键
            End If
            subRow = CLng(subMap(key))
            If mainMonths.Count > 0 Then
                monthKeys = 字典键数组(mainMonths)
                For j = LBound(monthKeys) To UBound(monthKeys)
                    mk = CStr(monthKeys(j))
                    If subMonths.Exists(mk) Then
                        mainVal = 数量值(mainWs.Cells(mainRow, CLng(mainMonths(mk))).Value2)
                        subVal = 数量值(subWs.Cells(subRow, CLng(subMonths(mk))).Value2)
                        If Abs(mainVal - subVal) > 0.0001 Then
                            标红 mainWs.Cells(mainRow, CLng(mainMonths(mk)))
                            标红 subWs.Cells(subRow, CLng(subMonths(mk)))
                        End If
                    End If
                Next j
            End If
下一主键:
        Next i
    End If

    If subMap.Count > 0 Then
        keys = 字典键数组(subMap)
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            If Not mainMap.Exists(key) Then
                标红分类格 subWs, CLng(subMap(key)), subCols, CLng(subCols("业务分类")), False
            End If
        Next i
    End If
End Sub

Private Sub 标红分类格(ByVal ws As Worksheet, ByVal r As Long, ByVal cols As Object, ByVal bizCol As Long, ByVal isMain As Boolean)
    Dim modelCol As Long
    Dim custCol As Long
    Dim cfgCol As Long
    Dim keyRow As Long
    modelCol = CLng(cols("机种"))
    custCol = CLng(cols("客户"))
    cfgCol = CLng(cols("配置"))
    keyRow = r
    If isMain Then
        If Len(规范文本(格子文本(ws.Cells(r, modelCol)))) = 0 Then
            keyRow = 向上找分类行(ws, r, modelCol)
        End If
    End If
    标红 ws.Cells(keyRow, modelCol)
    标红 ws.Cells(keyRow, custCol)
    标红 ws.Cells(keyRow, cfgCol)
    标红 ws.Cells(r, bizCol)
End Sub

Private Function 向上找分类行(ByVal ws As Worksheet, ByVal r As Long, ByVal modelCol As Long) As Long
    Dim i As Long
    For i = r To 1 Step -1
        If Len(规范文本(格子文本(ws.Cells(i, modelCol)))) > 0 Then
            向上找分类行 = i
            Exit Function
        End If
    Next i
    向上找分类行 = r
End Function

Private Function 是月份表头(ByVal cell As Range) As Boolean
    Dim fmt As String
    Dim key As String
    fmt = CStr(cell.NumberFormat)
    If InStr(1, fmt, "年") > 0 Then
        是月份表头 = 是日期值(cell)
        Exit Function
    End If
    key = 月份键(cell)
    If Len(key) = 0 Then Exit Function
    If 是日期值(cell) Then
        是月份表头 = (Day(CDate(cell.Value2)) = 1 And InStr(1, fmt, "d") = 0)
    Else
        是月份表头 = True
    End If
End Function

Private Function 是日期值(ByVal cell As Range) As Boolean
    Dim v As Variant
    v = cell.Value2
    If IsEmpty(v) Then Exit Function
    If IsDate(v) Then
        是日期值 = True
        Exit Function
    End If
    If IsNumeric(v) Then
        If CDbl(v) > 20000 And CDbl(v) < 80000 Then 是日期值 = True
    End If
End Function

Private Function 月份键(ByVal cell As Range) As String
    Dim v As Variant
    Dim t As String
    Dim y As Long
    Dim m As Long
    Dim d As Date
    v = cell.Value2
    If 是日期值(cell) Then
        d = CDate(v)
        If Day(d) = 1 Or InStr(1, CStr(cell.NumberFormat), "年") > 0 Then
            月份键 = CStr(Year(d)) & "-" & Right$("0" & CStr(Month(d)), 2)
            Exit Function
        End If
    End If
    t = 规范文本(格子文本(cell))
    t = Replace(t, "/", "-")
    t = Replace(t, ".", "-")
    t = Replace(t, "年", "-")
    t = Replace(t, "月", "")
    If Len(t) >= 6 Then
        If Mid$(t, 5, 1) = "-" Then
            If IsNumeric(Left$(t, 4)) And IsNumeric(Mid$(t, 6, 2)) Then
                y = CLng(Left$(t, 4))
                m = CLng(Mid$(t, 6, 2))
                If y >= 2000 And m >= 1 And m <= 12 Then
                    月份键 = CStr(y) & "-" & Right$("0" & CStr(m), 2)
                End If
            End If
        End If
    End If
End Function

Private Function 月份显示对(ByVal cell As Range) As Boolean
    Dim t As String
    Dim fmt As String
    t = 规范文本(格子文本(cell))
    fmt = CStr(cell.NumberFormat)
    If InStr(1, fmt, "年") > 0 And InStr(1, fmt, "月") > 0 Then
        月份显示对 = True
        Exit Function
    End If
    月份显示对 = (InStr(1, t, "年") > 0 And InStr(1, t, "月") > 0)
End Function

Private Function 副表月份显示对(ByVal cell As Range) As Boolean
    Dim t As String
    t = 规范文本(格子文本(cell))
    If Len(月份键(cell)) = 0 Then Exit Function
    If t Like "####-##" Then
        副表月份显示对 = True
        Exit Function
    End If
    If t Like "####/##" Then
        副表月份显示对 = True
        Exit Function
    End If
    副表月份显示对 = (Len(月份键(cell)) > 0)
End Function

Private Function 日期显示对(ByVal cell As Range) As Boolean
    Dim t As String
    Dim fmt As String
    fmt = LCase$(CStr(cell.NumberFormat))
    t = 规范文本(格子文本(cell))
    If InStr(1, fmt, "m/d") > 0 Or InStr(1, fmt, "m-d") > 0 Then
        日期显示对 = True
        Exit Function
    End If
    日期显示对 = (t Like "*/*")
End Function

Private Function 下一月份(ByVal key As String) As String
    Dim y As Long
    Dim m As Long
    y = CLng(Left$(key, 4))
    m = CLng(Right$(key, 2))
    m = m + 1
    If m > 12 Then
        m = 1
        y = y + 1
    End If
    下一月份 = CStr(y) & "-" & Right$("0" & CStr(m), 2)
End Function

Private Function 字典键数组(ByVal dict As Object) As Variant
    Dim arr() As String
    Dim k As Variant
    Dim n As Long
    If dict Is Nothing Then Exit Function
    If dict.Count = 0 Then Exit Function
    ReDim arr(0 To dict.Count - 1)
    n = 0
    For Each k In dict.Keys
        arr(n) = CStr(k)
        n = n + 1
    Next k
    字典键数组 = arr
End Function

Private Sub 准备标记()
    Set 原色 = CreateObject("Scripting.Dictionary")
End Sub

Private Sub 准备月格标记(ByVal mainWs As Worksheet, ByVal mainHeader As Long, ByVal mainMonths As Object)
    Dim raw As String
    Dim lines As Variant
    Dim i As Long
    Dim parts As Variant
    Dim id As String
    Dim monthCols As Object
    Dim keys As Variant
    Dim markRow As Long
    Dim markCol As Long

    Set 原色 = CreateObject("Scripting.Dictionary")
    Set monthCols = CreateObject("Scripting.Dictionary")
    If mainMonths.Count > 0 Then
        keys = 字典键数组(mainMonths)
        For i = LBound(keys) To UBound(keys)
            monthCols(CStr(mainMonths(CStr(keys(i))))) = 1
        Next i
    End If

    raw = 读旧表标记()
    If Len(raw) = 0 Then raw = 读内部标记()
    删旧标记表
    If Len(raw) = 0 Then Exit Sub
    lines = Split(raw, vbLf)
    For i = LBound(lines) To UBound(lines)
        If Len(Trim$(lines(i))) > 0 Then
            parts = Split(lines(i), vbTab)
            If UBound(parts) >= 4 Then
                id = CStr(parts(0)) & vbTab & CStr(parts(1))
                If StrComp(CStr(parts(0)), mainWs.Name, vbTextCompare) = 0 Then
                    markRow = mainWs.Range(CStr(parts(1))).Row
                    markCol = mainWs.Range(CStr(parts(1))).Column
                    If markRow > mainHeader And monthCols.Exists(CStr(markCol)) Then
                        还原一格 CStr(parts(0)), CStr(parts(1)), CDbl(parts(2)), CLng(parts(3)), CLng(parts(4))
                    ElseIf Not 原色.Exists(id) Then
                        原色.Add id, CStr(parts(2)) & vbTab & CStr(parts(3)) & vbTab & CStr(parts(4))
                    End If
                ElseIf Not 原色.Exists(id) Then
                    原色.Add id, CStr(parts(2)) & vbTab & CStr(parts(3)) & vbTab & CStr(parts(4))
                End If
            End If
        End If
    Next i
End Sub

Private Sub 比较月份格子数值(ByVal mainWs As Worksheet, ByVal mainHeader As Long, _
                           ByVal subWs As Worksheet, ByVal subHeader As Long, _
                           ByVal mainCols As Object, ByVal subCols As Object, ByVal catCol As Long, _
                           ByVal mainMonths As Object, ByVal subMonths As Object, ByRef pairCount As Long)
    Dim mainMap As Object
    Dim subMap As Object
    Dim mainCount As Object
    Dim subCount As Object
    Dim keys As Variant
    Dim monthKeys As Variant
    Dim i As Long
    Dim j As Long
    Dim key As String
    Dim mk As String
    Dim mainRow As Long
    Dim subRow As Long
    Dim mainVal As Double
    Dim subVal As Double

    pairCount = 0
    收集分类映射 mainWs, mainHeader, subWs, subHeader, mainCols, subCols, catCol, mainMap, subMap, mainCount, subCount
    If mainMap.Count = 0 Then Exit Sub
    keys = 字典键数组(mainMap)
    monthKeys = 字典键数组(mainMonths)
    For i = LBound(keys) To UBound(keys)
        key = CStr(keys(i))
        If CLng(mainCount(key)) <> 1 Then GoTo 下一对比键
        If Not subMap.Exists(key) Then GoTo 下一对比键
        If CLng(subCount(key)) <> 1 Then GoTo 下一对比键
        pairCount = pairCount + 1
        mainRow = CLng(mainMap(key))
        subRow = CLng(subMap(key))
        If mainMonths.Count > 0 And IsArray(monthKeys) Then
            For j = LBound(monthKeys) To UBound(monthKeys)
                mk = CStr(monthKeys(j))
                If subMonths.Exists(mk) Then
                    mainVal = 数量值(mainWs.Cells(mainRow, CLng(mainMonths(mk))).Value2)
                    subVal = 数量值(subWs.Cells(subRow, CLng(subMonths(mk))).Value2)
                    If Abs(mainVal - subVal) > 0.0001 Then
                        标红 mainWs.Cells(mainRow, CLng(mainMonths(mk)))
                    End If
                End If
            Next j
        End If
下一对比键:
    Next i
End Sub

Private Function 当月天数(ByVal yearNum As Long, ByVal monthNum As Long) As Long
    当月天数 = Day(DateSerial(yearNum, monthNum + 1, 0))
End Function

Private Function 写出日期识别和天数(ByVal ws As Worksheet, ByVal headerRow As Long, _
                                 ByVal mainMonths As Object, ByVal mainDates As Collection, _
                                 ByVal dateColsByMonth As Object, ByVal dateOk As Boolean) As String
    Dim i As Long
    Dim c As Long
    Dim key As String
    Dim auxText As String
    Dim monthAux As String
    Dim cols As Collection
    Dim keys As Variant
    Dim yearNum As Long
    Dim monthNum As Long
    Dim calDays As Long
    Dim msg As String
    Dim noMonth As String
    Dim dayNote As String
    Dim auxMiss As String
    Dim d As Date

    For i = 1 To mainDates.Count
        c = CLng(mainDates(i))
        d = CDate(ws.Cells(headerRow, c).Value2)
        key = CStr(Year(d)) & "-" & Right$("0" & CStr(Month(d)), 2)
        If Not dateColsByMonth.Exists(key) Then
            Set cols = New Collection
            dateColsByMonth.Add key, cols
        End If
        dateColsByMonth(key).Add c
    Next i

    msg = "主表日期表头：" & 日期范围文字(ws, headerRow, mainDates, dateOk) & vbCrLf
    If Not dateOk Then msg = msg & "主表日期表头没有按天连续。" & vbCrLf
    msg = msg & "日期表头上一行辅助：按「10月」「12月-27」这类标记归月。" & vbCrLf & vbCrLf
    msg = msg & "各月天数：" & vbCrLf

    If mainMonths.Count > 0 Then
        keys = 字典键数组(mainMonths)
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            yearNum = CLng(Left$(key, 4))
            monthNum = CLng(Right$(key, 2))
            calDays = 当月天数(yearNum, monthNum)
            If dateColsByMonth.Exists(key) Then
                Set cols = dateColsByMonth(key)
                monthAux = 规范文本(格子文本(ws.Cells(headerRow - 1, CLng(mainMonths(key)))))
                auxText = 规范文本(格子文本(ws.Cells(headerRow - 1, CLng(cols(1)))))
                msg = msg & key & "：" & cols.Count & " 天"
                If cols.Count <> calDays Then
                    msg = msg & "（日历是 " & calDays & " 天）"
                End If
                If Len(monthAux) > 0 And Len(auxText) > 0 And monthAux <> auxText Then
                    If Len(auxMiss) > 0 Then auxMiss = auxMiss & "、"
                    auxMiss = auxMiss & key
                End If
                msg = msg & vbCrLf
            Else
                If Len(dayNote) > 0 Then dayNote = dayNote & "、"
                dayNote = dayNote & key
            End If
        Next i
    End If

    keys = 字典键数组(dateColsByMonth)
    If IsArray(keys) Then
        For i = LBound(keys) To UBound(keys)
            key = CStr(keys(i))
            If Not mainMonths.Exists(key) Then
                If Len(noMonth) > 0 Then noMonth = noMonth & "、"
                noMonth = noMonth & key
            End If
        Next i
    End If

    If Len(dayNote) > 0 Then
        msg = msg & vbCrLf & "有月份表头、没有日期列：" & dayNote
    End If
    If Len(noMonth) > 0 Then
        msg = msg & vbCrLf & "有日期列、没有月份表头，这些日期不写：" & noMonth
    End If
    If Len(auxMiss) > 0 Then
        msg = msg & vbCrLf & "辅助标记和月份对不上：" & auxMiss
    End If
    写出日期识别和天数 = msg
End Function

Private Function 把月份平均到日期(ByVal ws As Worksheet, ByVal headerRow As Long, _
                               ByVal mainMonths As Object, ByVal dateColsByMonth As Object) As Long
    Dim lastRow As Long
    Dim r As Long
    Dim biz As String
    Dim model As String
    Dim cust As String
    Dim cfg As String
    Dim carryModel As String
    Dim carryCust As String
    Dim carryCfg As String
    Dim keys As Variant
    Dim i As Long
    Dim j As Long
    Dim key As String
    Dim cols As Collection
    Dim monthVal As Double
    Dim avgVal As Double
    Dim written As Long
    Dim modelCol As Long
    Dim custCol As Long
    Dim cfgCol As Long
    Dim mainCols As Object

    Set mainCols = 收主表表头(ws, headerRow, 最后用到列(ws, headerRow))
    If Not (mainCols.Exists("机种") And mainCols.Exists("客户") And mainCols.Exists("配置")) Then
        Exit Function
    End If
    modelCol = CLng(mainCols("机种"))
    custCol = CLng(mainCols("客户"))
    cfgCol = CLng(mainCols("配置"))
    keys = 字典键数组(mainMonths)
    lastRow = 最后数据行(ws, headerRow, 17)

    For r = headerRow + 1 To lastRow
        model = 规范文本(格子文本(ws.Cells(r, modelCol)))
        cust = 规范文本(格子文本(ws.Cells(r, custCol)))
        cfg = 规范文本(格子文本(ws.Cells(r, cfgCol)))
        If Len(model) > 0 Or Len(cust) > 0 Or Len(cfg) > 0 Then
            carryModel = model
            carryCust = cust
            carryCfg = cfg
        Else
            model = carryModel
            cust = carryCust
            cfg = carryCfg
        End If
        biz = 规范文本(格子文本(ws.Cells(r, 17)))
        If biz <> "销售预测" And biz <> "销售目标" Then GoTo 下一平均行
        If Len(model) = 0 And Len(cust) = 0 And Len(cfg) = 0 Then GoTo 下一平均行
        If mainMonths.Count > 0 And IsArray(keys) Then
            For i = LBound(keys) To UBound(keys)
                key = CStr(keys(i))
                If dateColsByMonth.Exists(key) Then
                    Set cols = dateColsByMonth(key)
                    If cols.Count > 0 Then
                        monthVal = 数量值(ws.Cells(r, CLng(mainMonths(key))).Value2)
                        avgVal = monthVal / cols.Count
                        For j = 1 To cols.Count
                            ws.Cells(r, CLng(cols(j))).Value2 = avgVal
                        Next j
                    End If
                End If
            Next i
        End If
        written = written + 1
下一平均行:
    Next r
    把月份平均到日期 = written
End Function

Private Sub 收集分类映射(ByVal mainWs As Worksheet, ByVal mainHeader As Long, _
                       ByVal subWs As Worksheet, ByVal subHeader As Long, _
                       ByVal mainCols As Object, ByVal subCols As Object, ByVal catCol As Long, _
                       ByRef mainMap As Object, ByRef subMap As Object, _
                       ByRef mainCount As Object, ByRef subCount As Object)
    Dim mainLast As Long
    Dim subLast As Long
    Dim r As Long
    Dim biz As String
    Dim model As String
    Dim cust As String
    Dim cfg As String
    Dim carryModel As String
    Dim carryCust As String
    Dim carryCfg As String
    Dim key As String

    Set mainMap = CreateObject("Scripting.Dictionary")
    Set subMap = CreateObject("Scripting.Dictionary")
    Set mainCount = CreateObject("Scripting.Dictionary")
    Set subCount = CreateObject("Scripting.Dictionary")

    mainLast = 最后数据行(mainWs, mainHeader, catCol)
    For r = mainHeader + 1 To mainLast
        model = 规范文本(格子文本(mainWs.Cells(r, CLng(mainCols("机种")))))
        cust = 规范文本(格子文本(mainWs.Cells(r, CLng(mainCols("客户")))))
        cfg = 规范文本(格子文本(mainWs.Cells(r, CLng(mainCols("配置")))))
        If Len(model) > 0 Or Len(cust) > 0 Or Len(cfg) > 0 Then
            carryModel = model
            carryCust = cust
            carryCfg = cfg
        Else
            model = carryModel
            cust = carryCust
            cfg = carryCfg
        End If
        biz = 规范文本(格子文本(mainWs.Cells(r, catCol)))
        If biz <> "销售预测" And biz <> "销售目标" Then GoTo 下一收集主行
        If Len(model) = 0 Or Len(cust) = 0 Or Len(cfg) = 0 Then GoTo 下一收集主行
        key = model & "|" & cust & "|" & cfg & "|" & biz
        If mainCount.Exists(key) Then
            mainCount(key) = CLng(mainCount(key)) + 1
        Else
            mainCount.Add key, 1
            mainMap.Add key, r
        End If
下一收集主行:
    Next r

    subLast = 最后数据行(subWs, subHeader, CLng(subCols("业务分类")))
    For r = subHeader + 1 To subLast
        model = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("机种")))))
        cust = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("客户")))))
        cfg = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("配置")))))
        biz = 规范文本(格子文本(subWs.Cells(r, CLng(subCols("业务分类")))))
        If Len(model) = 0 And Len(cust) = 0 And Len(cfg) = 0 Then GoTo 下一收集副行
        If biz <> "销售预测" And biz <> "销售目标" Then GoTo 下一收集副行
        If Len(model) = 0 Or Len(cust) = 0 Or Len(cfg) = 0 Then GoTo 下一收集副行
        key = model & "|" & cust & "|" & cfg & "|" & biz
        If subCount.Exists(key) Then
            subCount(key) = CLng(subCount(key)) + 1
        Else
            subCount.Add key, 1
            subMap.Add key, r
        End If
下一收集副行:
    Next r
End Sub

Private Sub 还原上次标红()
    Dim raw As String
    Dim lines As Variant
    Dim i As Long
    Dim parts As Variant
    raw = 读旧表标记()
    If Len(raw) = 0 Then raw = 读内部标记()
    删旧标记表
    删内部标记
    If Len(raw) = 0 Then Exit Sub
    lines = Split(raw, vbLf)
    For i = LBound(lines) To UBound(lines)
        If Len(Trim$(lines(i))) > 0 Then
            parts = Split(lines(i), vbTab)
            If UBound(parts) >= 4 Then
                还原一格 CStr(parts(0)), CStr(parts(1)), CDbl(parts(2)), CLng(parts(3)), CLng(parts(4))
            End If
        End If
    Next i
End Sub

Private Sub 还原一格(ByVal sheetName As String, ByVal addr As String, ByVal color As Double, ByVal idx As Long, ByVal pat As Long)
    Dim target As Worksheet
    If Len(sheetName) = 0 Or Len(addr) = 0 Then Exit Sub
    Set target = 找表(sheetName)
    If target Is Nothing Then Exit Sub
    target.Range(addr).Interior.Pattern = pat
    If pat <> xlNone Then
        target.Range(addr).Interior.Color = color
        target.Range(addr).Interior.ColorIndex = idx
    End If
End Sub

Private Function 读旧表标记() As String
    Dim ws As Worksheet
    Dim lastRow As Long
    Dim r As Long
    Dim text As String
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(旧标记表名)
    On Error GoTo 0
    If ws Is Nothing Then Exit Function
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    For r = 2 To lastRow
        If Len(CStr(ws.Cells(r, 1).Value)) > 0 And Len(CStr(ws.Cells(r, 2).Value)) > 0 Then
            If Len(text) > 0 Then text = text & vbLf
            text = text & CStr(ws.Cells(r, 1).Value) & vbTab & CStr(ws.Cells(r, 2).Value) & vbTab & _
                   CStr(ws.Cells(r, 3).Value) & vbTab & CStr(ws.Cells(r, 4).Value) & vbTab & CStr(ws.Cells(r, 5).Value)
        End If
    Next r
    读旧表标记 = text
End Function

Private Function 读内部标记() As String
    Dim i As Long
    Dim xml As String
    Dim p1 As Long
    Dim p2 As Long
    On Error Resume Next
    For i = ThisWorkbook.CustomXMLParts.Count To 1 Step -1
        xml = ThisWorkbook.CustomXMLParts(i).XML
        If InStr(1, xml, "<" & 标记根 & ">") > 0 Then
            p1 = InStr(1, xml, "<" & 标记根 & ">") + Len(标记根) + 2
            p2 = InStr(p1, xml, "</" & 标记根 & ">")
            If p2 > p1 Then 读内部标记 = XmlUnescape(Mid$(xml, p1, p2 - p1))
            Exit Function
        End If
    Next i
End Function

Private Sub 删旧标记表()
    Dim ws As Worksheet
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(旧标记表名)
    If Not ws Is Nothing Then
        Application.DisplayAlerts = False
        ws.Delete
        Application.DisplayAlerts = True
    End If
    On Error GoTo 0
End Sub

Private Sub 删内部标记()
    Dim i As Long
    On Error Resume Next
    For i = ThisWorkbook.CustomXMLParts.Count To 1 Step -1
        If InStr(1, ThisWorkbook.CustomXMLParts(i).XML, "<" & 标记根 & ">") > 0 Then
            ThisWorkbook.CustomXMLParts(i).Delete
        End If
    Next i
    On Error GoTo 0
End Sub

Private Sub 保存标记()
    Dim keys As Variant
    Dim i As Long
    Dim id As String
    Dim text As String
    Dim xml As String
    If 原色 Is Nothing Then Exit Sub
    删内部标记
    If 原色.Count = 0 Then Exit Sub
    keys = 字典键数组(原色)
    If Not IsArray(keys) Then Exit Sub
    For i = LBound(keys) To UBound(keys)
        id = CStr(keys(i))
        If Len(text) > 0 Then text = text & vbLf
        text = text & id & vbTab & CStr(原色(id))
    Next i
    xml = "<" & 标记根 & ">" & XmlEscape(text) & "</" & 标记根 & ">"
    ThisWorkbook.CustomXMLParts.Add xml
End Sub

Private Function XmlEscape(ByVal raw As String) As String
    Dim t As String
    t = Replace(raw, "&", "&amp;")
    t = Replace(t, "<", "&lt;")
    t = Replace(t, ">", "&gt;")
    XmlEscape = t
End Function

Private Function XmlUnescape(ByVal raw As String) As String
    Dim t As String
    t = Replace(raw, "&gt;", ">")
    t = Replace(t, "&lt;", "<")
    t = Replace(t, "&amp;", "&")
    XmlUnescape = t
End Function

Private Sub 标红(ByVal cell As Range)
    Dim id As String
    If cell Is Nothing Then Exit Sub
    id = cell.Worksheet.Name & vbTab & cell.Address(False, False)
    If 已标.Exists(cell.Worksheet.Name & "!" & cell.Address(False, False)) Then Exit Sub
    已标.Add cell.Worksheet.Name & "!" & cell.Address(False, False), 1
    If Not 原色 Is Nothing Then
        If Not 原色.Exists(id) Then
            原色.Add id, CStr(cell.Interior.Color) & vbTab & CStr(cell.Interior.ColorIndex) & vbTab & CStr(cell.Interior.Pattern)
        End If
    End If
    cell.Interior.Pattern = xlSolid
    cell.Interior.Color = 大红
    标红数 = 标红数 + 1
End Sub

Private Function 找表(ByVal name As String) As Worksheet
    Dim ws As Worksheet
    For Each ws In ThisWorkbook.Worksheets
        If StrComp(ws.Name, name, vbTextCompare) = 0 Then
            Set 找表 = ws
            Exit Function
        End If
    Next ws
End Function

Private Function 最后用到列(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim lastCol As Long
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then lastCol = 1
    最后用到列 = lastCol
End Function

Private Function 最后数据行(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal watchCol As Long) As Long
    Dim lastRow As Long
    Dim r As Long
    lastRow = ws.UsedRange.Row + ws.UsedRange.Rows.Count - 1
    If lastRow < headerRow Then lastRow = headerRow
    For r = lastRow To headerRow + 1 Step -1
        If Len(规范文本(格子文本(ws.Cells(r, 1)))) > 0 Or Len(规范文本(格子文本(ws.Cells(r, watchCol)))) > 0 Then
            最后数据行 = r
            Exit Function
        End If
    Next r
    最后数据行 = headerRow
End Function

Private Function 格子文本(ByVal cell As Range) As String
    Dim t As String
    If Not IsEmpty(cell.Value2) And Not IsError(cell.Value2) Then
        t = CStr(cell.Value2)
    End If
    If Len(Trim$(t)) = 0 Then
        On Error Resume Next
        t = CStr(cell.Text)
        On Error GoTo 0
    End If
    格子文本 = t
End Function

Private Function 格子空(ByVal cell As Range) As Boolean
    If IsEmpty(cell.Value2) Then
        格子空 = (Len(规范文本(CStr(cell.Text))) = 0)
    End If
End Function

Private Function 规范文本(ByVal raw As String) As String
    Dim t As String
    t = Replace(raw, ChrW$(12288), " ")
    t = Replace(t, vbCr, "")
    t = Replace(t, vbLf, "")
    t = Replace(t, vbTab, " ")
    t = Trim$(t)
    Do While InStr(t, "  ") > 0
        t = Replace(t, "  ", " ")
    Loop
    规范文本 = t
End Function

Private Function 数量值(ByVal v As Variant) As Double
    Dim text As String
    If IsEmpty(v) Then Exit Function
    If IsError(v) Then Exit Function
    If IsNumeric(v) Then
        数量值 = CDbl(v)
        Exit Function
    End If
    text = Replace(Trim$(CStr(v)), ",", "")
    If Len(text) = 0 Then Exit Function
    If IsNumeric(text) Then 数量值 = CDbl(text)
End Function

Private Function 宏版本可用(ByVal 标题 As String) As Boolean
    Dim stamped As String
    Dim packId As String
    Dim rev As String
    packId = "rdCheck"
    stamped = 读名称("MiRev_rdCheck")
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
