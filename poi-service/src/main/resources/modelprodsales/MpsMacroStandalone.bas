Attribute VB_Name = "MpsMacroStandalone"
' 独立稿。只编进 vbaProject-standalone.bin，给上传的 xlsx/xlsm 注入。
' 不要覆盖生成用的 vbaProject.bin，也不要从生成、落盘、WorkbookFinish 调用。
' 不要和现有的 MpsSort 放进同一个工作簿。
'
' 按映射排序：排序列取「排序映射」第 1 行，不写死「部门」「速率」。
' 不排序「项目」。搬家不删行，并把被 Excel 带偏的项目! 行号挪回去。
' 工作簿里没有这张表时，向本机产销配置接口读取库里的顺序，新建表，再排序。
' 生成汇总：按当时的分厂表复制结构，数量格改成各分厂同一格相加。

Public Const 配置地址 As String = "http://127.0.0.1:8081/poi-api/model-prod-sales/plant-config"

' 功能区「产销宏」的按钮。带参数，所以不会出现在宏列表里。
Public Sub MpsRunSort(ByVal control As Object)
    按映射排序整组数据
End Sub

Public Sub MpsRunSummary(ByVal control As Object)
    生成汇总
End Sub

Public Sub 按映射排序整组数据()
    Dim wsMap As Worksheet
    Dim 表名列表 As String
    Dim 表数组() As String
    Dim i As Long
    Dim 成功列表 As String
    Dim ws As Worksheet
    Dim 列名() As String
    Dim 列数 As Long
    Dim mapKeys() As String
    Dim mapOrders() As Long
    Dim mapCount As Long

    Set wsMap = 取到排序映射()
    If wsMap Is Nothing Then Exit Sub
    列数 = 读出排序列(wsMap, 列名)
    If 列数 <= 0 Then
        MsgBox "「排序映射」第 1 行没有排序列。", vbExclamation, "按映射排序"
        Exit Sub
    End If
    mapCount = 读出映射顺序(wsMap, 列数, mapKeys, mapOrders)
    If mapCount <= 0 Then
        MsgBox "「排序映射」里没有顺序。", vbExclamation, "按映射排序"
        Exit Sub
    End If

    表名列表 = 发现可排序表(列名, 列数)
    If 表名列表 = "" Then 表名列表 = "集团汇总"
    If MsgBox("目前可排序的表格：" & vbCrLf & Replace(表名列表, ",", "、") & vbCrLf & vbCrLf & _
              "排序列：" & Join(取列名列表(列名, 列数), "、") & vbCrLf & vbCrLf & _
              "是否要修改需要排序的表名？", vbYesNo + vbQuestion, "按映射排序") = vbYes Then
        表名列表 = InputBox("请输入工作表名，用英文逗号分隔：", "维护表名称", 表名列表)
        If Trim(表名列表) = "" Then
            MsgBox "未输入表名，已取消。", vbExclamation
            Exit Sub
        End If
    End If
    表名列表 = Replace(表名列表, "，", ",")
    表数组 = Split(表名列表, ",")

    Application.ScreenUpdating = False
    Application.DisplayAlerts = False
    Application.CutCopyMode = False
    For i = LBound(表数组) To UBound(表数组)
        Dim 单表名 As String
        单表名 = Trim(表数组(i))
        If 单表名 <> "" Then
            Set ws = Nothing
            On Error Resume Next
            Set ws = ThisWorkbook.Worksheets(单表名)
            On Error GoTo 0
            If ws Is Nothing Then
                成功列表 = 成功列表 & "【" & 单表名 & "】表不存在，跳过" & vbCrLf
            Else
                成功列表 = 成功列表 & "【" & 单表名 & "】" & 排序单张表(ws, 列名, 列数, mapKeys, mapOrders, mapCount) & vbCrLf
            End If
        End If
    Next i
    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    MsgBox "排序操作完成！" & vbCrLf & vbCrLf & 成功列表, vbInformation, "处理结果"
End Sub

Public Sub 生成汇总()
    Dim plants As Collection
    Dim src As Worksheet
    Dim dest As Worksheet
    Dim wasProtected As Boolean
    Dim anchor As Worksheet
    Dim n As Long
    Dim oldS As Worksheet

    Set plants = 收集分厂表()
    If plants.Count = 0 Then
        MsgBox "没有找到分厂表。分厂表要有「类别」，并且下面有「销售预测」。", vbExclamation, "生成汇总"
        Exit Sub
    End If
    Set src = plants(1)
    wasProtected = src.ProtectContents
    On Error Resume Next
    src.Unprotect ""
    src.Unprotect
    On Error GoTo 0

    Application.ScreenUpdating = False
    Application.DisplayAlerts = False
    Application.EnableEvents = False
    Set oldS = Nothing
    On Error Resume Next
    Set oldS = ThisWorkbook.Worksheets("汇总")
    On Error GoTo 0
    If Not oldS Is Nothing Then
        On Error Resume Next
        oldS.Unprotect ""
        oldS.Unprotect
        oldS.Delete
        On Error GoTo 0
    End If

    src.Copy After:=src
    Set dest = ActiveSheet
    On Error Resume Next
    dest.Name = "汇总"
    On Error GoTo 0
    Set anchor = Nothing
    On Error Resume Next
    Set anchor = ThisWorkbook.Worksheets("集团汇总")
    On Error GoTo 0
    If Not anchor Is Nothing Then dest.Move After:=anchor
    dest.Visible = xlSheetVisible
    If wasProtected Then
        On Error Resume Next
        src.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True
        On Error GoTo 0
    End If
    On Error Resume Next
    dest.Unprotect ""
    dest.Unprotect
    On Error GoTo 0
    去掉置灰并解锁 dest
    n = 改写数量列为分厂相加(dest, plants)
    Application.EnableEvents = True
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    dest.Activate
    MsgBox "已按 " & plants.Count & " 张分厂表生成「汇总」。" & vbCrLf & _
           "数量格改为各分厂同一格相加。未置灰，未保护。改写格数 " & n & "。", vbInformation, "生成汇总"
End Sub

Private Function 取到排序映射() As Worksheet
    Dim ws As Worksheet
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets("排序映射")
    On Error GoTo 0
    If Not ws Is Nothing Then
        Set 取到排序映射 = ws
        Exit Function
    End If
    Set 取到排序映射 = 从库新建排序映射()
End Function

Private Function 从库新建排序映射() As Worksheet
    Dim http As Object
    Dim body As String
    Dim rows As Collection
    Dim ws As Worksheet
    Dim item As Variant
    Dim r As Long
    On Error Resume Next
    Set http = CreateObject("MSXML2.XMLHTTP")
    On Error GoTo 0
    If http Is Nothing Then
        MsgBox "这台 Excel 不能访问本机配置接口。", vbCritical, "按映射排序"
        Exit Function
    End If
    On Error Resume Next
    http.Open "GET", 配置地址, False
    http.setRequestHeader "Accept", "application/json"
    http.send
    If Err.Number <> 0 Then
        MsgBox "没有连上产销配置：" & Err.Description, vbCritical, "按映射排序"
        Err.Clear
        Exit Function
    End If
    On Error GoTo 0
    If http.Status <> 200 Then
        MsgBox "读取排序配置失败，HTTP " & http.Status & "。", vbCritical, "按映射排序"
        Exit Function
    End If
    body = http.responseText
    Set rows = 解析排序行(body)
    Set ws = ThisWorkbook.Worksheets.Add(After:=ThisWorkbook.Worksheets(ThisWorkbook.Worksheets.Count))
    ws.Name = "排序映射"
    ws.Cells(1, 1).Value = "部门"
    ws.Cells(1, 2).Value = "速率"
    r = 2
    For Each item In rows
        ws.Cells(r, 1).Value = item(0)
        ws.Cells(r, 2).Value = item(1)
        r = r + 1
    Next item
    ws.Rows(1).Font.Bold = True
    ws.Columns("A:B").AutoFit
    ws.Visible = xlSheetVeryHidden
    Set 从库新建排序映射 = ws
End Function

Private Function 解析排序行(body As String) As Collection
    Dim result As New Collection
    Dim mark As Long
    Dim startAt As Long
    Dim endAt As Long
    Dim chunk As String
    Dim pos As Long
    Dim dept As String
    Dim speed As String
    Set 解析排序行 = result
    mark = InStr(1, body, """sortRows""")
    If mark <= 0 Then Exit Function
    startAt = InStr(mark, body, "[")
    endAt = InStr(startAt, body, "]")
    If startAt <= 0 Or endAt <= startAt Then Exit Function
    chunk = Mid$(body, startAt, endAt - startAt + 1)
    pos = 1
    Do
        dept = 取出字段(chunk, "dept", pos)
        If dept = "" And pos > Len(chunk) Then Exit Do
        speed = 取出字段(chunk, "speed", pos)
        If dept <> "" Or speed <> "" Then
            result.Add Array(dept, speed)
        Else
            Exit Do
        End If
    Loop
    Set 解析排序行 = result
End Function

Private Function 取出字段(text As String, field As String, ByRef pos As Long) As String
    Dim key As String
    Dim at As Long
    Dim q1 As Long
    Dim q2 As Long
    取出字段 = ""
    key = """" & field & """"
    at = InStr(pos, text, key)
    If at <= 0 Then
        pos = Len(text) + 1
        Exit Function
    End If
    q1 = InStr(at + Len(key), text, """")
    If q1 <= 0 Then
        pos = Len(text) + 1
        Exit Function
    End If
    q2 = InStr(q1 + 1, text, """")
    If q2 <= q1 Then
        pos = Len(text) + 1
        Exit Function
    End If
    取出字段 = Mid$(text, q1 + 1, q2 - q1 - 1)
    pos = q2 + 1
End Function

Private Function 读出排序列(ws As Worksheet, ByRef names() As String) As Long
    Dim c As Long
    Dim n As Long
    Dim text As String
    n = 0
    ReDim names(1 To 1)
    For c = 1 To 12
        text = Trim(ws.Cells(1, c).Text)
        If text = "" Then Exit For
        n = n + 1
        ReDim Preserve names(1 To n)
        names(n) = text
    Next c
    读出排序列 = n
End Function

Private Function 读出映射顺序(ws As Worksheet, colCount As Long, ByRef keys() As String, ByRef orders() As Long) As Long
    Dim r As Long
    Dim c As Long
    Dim parts() As String
    Dim key As String
    Dim n As Long
    n = 0
    ReDim keys(1 To 1)
    ReDim orders(1 To 1)
    r = 2
    Do While 映射行有值(ws, r, colCount)
        ReDim parts(1 To colCount)
        For c = 1 To colCount
            parts(c) = Trim(ws.Cells(r, c).MergeArea.Cells(1, 1).Text)
        Next c
        key = Join(parts, "|")
        If 映射序号(keys, orders, n, key) = 0 Then
            n = n + 1
            ReDim Preserve keys(1 To n)
            ReDim Preserve orders(1 To n)
            keys(n) = key
            orders(n) = r
        End If
        r = r + 1
    Loop
    读出映射顺序 = n
End Function

Private Function 映射行有值(ws As Worksheet, r As Long, colCount As Long) As Boolean
    Dim c As Long
    映射行有值 = False
    For c = 1 To colCount
        If Trim(ws.Cells(r, c).MergeArea.Cells(1, 1).Text) <> "" Then
            映射行有值 = True
            Exit Function
        End If
    Next c
End Function

Private Function 发现可排序表(names() As String, colCount As Long) As String
    Dim ws As Worksheet
    Dim list As String
    For Each ws In ThisWorkbook.Worksheets
        If Not 不可排序表(ws.Name) Then
            If 找到排序表头(ws, names, colCount) > 0 Then
                If list <> "" Then list = list & ","
                list = list & ws.Name
            End If
        End If
    Next ws
    发现可排序表 = list
End Function

Private Function 不可排序表(sheetName As String) As Boolean
    Dim n As String
    n = Trim(sheetName)
    ' 项目行是别的表的引用目标。删掉或挪走都会让 项目! 变成 #REF!。
    不可排序表 = (n = "项目" Or n = "项目汇总" Or n = "排序映射" Or n = "汇总" _
        Or n = "产销汇总" Or n = "PCS_DP_DETAIL" Or n = "5001" Or n = "排序暂存")
End Function

Private Function 排序单张表(ws As Worksheet, names() As String, colCount As Long, mapKeys() As String, mapOrders() As Long, mapCount As Long) As String
    Dim headerRow As Long
    Dim dataStart As Long
    Dim catCol As Long
    Dim keyCols() As Long
    Dim c As Long
    Dim lastR As Long
    Dim lastGroupR As Long
    Dim r As Long
    Dim gStarts() As Long
    Dim gEnds() As Long
    Dim gIndices() As Long
    Dim gCount As Long
    Dim currentStart As Long
    Dim wasProtected As Boolean
    Dim i As Long
    Dim j As Long
    Dim tempWs As Worksheet
    Dim spanStart As Long
    Dim cursor As Long
    Dim destRow As Long
    Dim oldStart As Long
    Dim fixDelta As Long
    Dim rCount As Long
    Dim copied As Long

    If 不可排序表(ws.Name) Then
        排序单张表 = "项目一类的表不能排序，否则引用会断"
        Exit Function
    End If
    headerRow = 找到排序表头(ws, names, colCount)
    If headerRow <= 0 Then
        排序单张表 = "表头对不上排序列，跳过"
        Exit Function
    End If
    catCol = 表头列(ws, headerRow, "类别")
    If catCol <= 0 Then catCol = 表头列(ws, headerRow, "业务分类")
    ReDim keyCols(1 To colCount)
    For c = 1 To colCount
        keyCols(c) = 表头列(ws, headerRow, names(c))
        If keyCols(c) <= 0 Then
            排序单张表 = "缺少列「" & names(c) & "」，跳过"
            Exit Function
        End If
    Next c
    dataStart = headerRow + 1
    On Error Resume Next
    lastR = ws.Cells.Find("*", After:=ws.Cells(1, 1), LookAt:=xlPart, LookIn:=xlFormulas, _
                          SearchOrder:=xlByRows, SearchDirection:=xlPrevious).Row
    On Error GoTo 0
    If lastR < dataStart Then
        排序单张表 = "无数据，跳过"
        Exit Function
    End If
    lastGroupR = lastR
    For r = dataStart To lastR
        If 是返修标记(Trim(ws.Cells(r, catCol).Text)) Then
            lastGroupR = r - 1
            Exit For
        End If
    Next r
    If lastGroupR < dataStart Then
        排序单张表 = "无普通组，跳过"
        Exit Function
    End If

    gCount = 0
    currentStart = 0
    ReDim gStarts(1 To 1000)
    ReDim gEnds(1 To 1000)
    ReDim gIndices(1 To 1000)
    For r = dataStart To lastGroupR
        If InStr(Trim(ws.Cells(r, catCol).Text), "销售预测") > 0 Then
            If currentStart > 0 Then
                gCount = gCount + 1
                gStarts(gCount) = currentStart
                gEnds(gCount) = r - 1
            End If
            currentStart = r
        End If
    Next r
    If currentStart > 0 Then
        gCount = gCount + 1
        gStarts(gCount) = currentStart
        gEnds(gCount) = lastGroupR
    End If
    If gCount = 0 Then
        排序单张表 = "未找到组，跳过"
        Exit Function
    End If
    For i = 1 To gCount
        gIndices(i) = 映射序号(mapKeys, mapOrders, mapCount, 组键(ws, gStarts(i), keyCols, colCount))
        If gIndices(i) <= 0 Then gIndices(i) = 99999
    Next i
    For i = 1 To gCount - 1
        For j = i + 1 To gCount
            If gIndices(j) < gIndices(i) Then
                Dim tmpIdx As Long, tmpS As Long, tmpE As Long
                tmpIdx = gIndices(i): gIndices(i) = gIndices(j): gIndices(j) = tmpIdx
                tmpS = gStarts(i): gStarts(i) = gStarts(j): gStarts(j) = tmpS
                tmpE = gEnds(i): gEnds(i) = gEnds(j): gEnds(j) = tmpE
            End If
        Next j
    Next i

    spanStart = gStarts(1)
    For i = 2 To gCount
        If gStarts(i) < spanStart Then spanStart = gStarts(i)
    Next i

    wasProtected = ws.ProtectContents
    On Error GoTo 排序失败
    ws.Unprotect ""
    ws.Unprotect
    拆掉跨界合并 ws, dataStart, lastGroupR
    Application.DisplayAlerts = False
    On Error Resume Next
    ThisWorkbook.Worksheets("排序暂存").Delete
    On Error GoTo 排序失败
    Set tempWs = ThisWorkbook.Worksheets.Add(After:=ThisWorkbook.Worksheets(ThisWorkbook.Worksheets.Count))
    On Error Resume Next
    tempWs.Name = "排序暂存"
    On Error GoTo 排序失败
    cursor = 1
    copied = 0
    For i = 1 To gCount
        rCount = gEnds(i) - gStarts(i) + 1
        ws.Rows(gStarts(i) & ":" & gEnds(i)).Copy Destination:=tempWs.Rows(cursor)
        cursor = cursor + rCount
        copied = copied + rCount
    Next i
    Application.CutCopyMode = False
    ' 不删行。删行会把别的表里指向这些格子的公式变成 #REF!。
    ws.Rows(spanStart & ":" & (spanStart + copied - 1)).UnMerge
    tempWs.Rows("1:" & copied).Copy Destination:=ws.Rows(spanStart)
    Application.CutCopyMode = False
    destRow = spanStart
    For i = 1 To gCount
        rCount = gEnds(i) - gStarts(i) + 1
        oldStart = gStarts(i)
        fixDelta = oldStart - destRow
        If fixDelta <> 0 Then 挪回项目引用 ws, destRow, rCount, fixDelta
        destRow = destRow + rCount
    Next i
    Application.DisplayAlerts = False
    tempWs.Delete
    Set tempWs = Nothing
    Application.DisplayAlerts = False
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True
        ws.EnableSelection = xlNoRestrictions
    End If
    On Error GoTo 0
    排序单张表 = "成功排序 " & gCount & " 组"
    Exit Function
排序失败:
    On Error Resume Next
    Application.CutCopyMode = False
    Application.DisplayAlerts = False
    If Not tempWs Is Nothing Then tempWs.Delete
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    排序单张表 = "排序失败：" & Err.Description
End Function

Private Sub 挪回项目引用(ws As Worksheet, firstRow As Long, rowCount As Long, delta As Long)
    Dim r As Long
    Dim c As Long
    Dim lastCol As Long
    Dim cell As Range
    Dim text As String
    Dim topLeft As Range
    If delta = 0 Or rowCount <= 0 Then Exit Sub
    lastCol = 1
    On Error Resume Next
    lastCol = ws.Cells.Find("*", LookIn:=xlFormulas, SearchOrder:=xlByColumns, SearchDirection:=xlPrevious).Column
    On Error GoTo 0
    If lastCol < 1 Then lastCol = 1
    If lastCol > 256 Then lastCol = 256
    For r = firstRow To firstRow + rowCount - 1
        For c = 1 To lastCol
            Set cell = ws.Cells(r, c)
            If cell.MergeCells Then
                Set topLeft = cell.MergeArea.Cells(1, 1)
                If cell.Row <> topLeft.Row Or cell.Column <> topLeft.Column Then GoTo 下一格
            End If
            text = cell.Formula
            If Left$(text, 1) = "=" Then
                If InStr(1, text, "项目") > 0 Then cell.Formula = 挪回跨表行(text, delta)
            End If
下一格:
        Next c
    Next r
End Sub

' 整组搬家时，Excel 会把相对引用的行号一起挪。项目表没有跟着搬，要把项目! 的行号挪回去。
Private Function 挪回跨表行(ByVal formula As String, ByVal delta As Long) As String
    Dim i As Long
    Dim out As String
    Dim quotedSum As String
    Dim tokenSum As String
    Dim quoted As String
    Dim token As String
    quotedSum = "'项目汇总'!"
    tokenSum = "项目汇总!"
    quoted = "'项目'!"
    token = "项目!"
    i = 1
    out = ""
    Do While i <= Len(formula)
        If Mid$(formula, i, Len(quotedSum)) = quotedSum Then
            out = out & quotedSum
            i = i + Len(quotedSum)
            out = out & 改一段地址(formula, i, delta)
        ElseIf Mid$(formula, i, Len(tokenSum)) = tokenSum Then
            out = out & tokenSum
            i = i + Len(tokenSum)
            out = out & 改一段地址(formula, i, delta)
        ElseIf Mid$(formula, i, Len(quoted)) = quoted Then
            out = out & quoted
            i = i + Len(quoted)
            out = out & 改一段地址(formula, i, delta)
        ElseIf Mid$(formula, i, Len(token)) = token Then
            out = out & token
            i = i + Len(token)
            out = out & 改一段地址(formula, i, delta)
        Else
            out = out & Mid$(formula, i, 1)
            i = i + 1
        End If
    Loop
    挪回跨表行 = out
End Function

Private Function 改一段地址(ByVal formula As String, ByRef i As Long, ByVal delta As Long) As String
    Dim part As String
    part = 改一个地址(formula, i, delta)
    If i <= Len(formula) Then
        If Mid$(formula, i, 1) = ":" Then
            part = part & ":"
            i = i + 1
            part = part & 改一个地址(formula, i, delta)
        End If
    End If
    改一段地址 = part
End Function

Private Function 改一个地址(ByVal formula As String, ByRef i As Long, ByVal delta As Long) As String
    Dim colText As String
    Dim rowText As String
    Dim absCol As String
    Dim absRow As String
    Dim ch As String
    Dim n As Long
    absCol = ""
    absRow = ""
    colText = ""
    rowText = ""
    If i <= Len(formula) Then
        If Mid$(formula, i, 1) = "$" Then
            absCol = "$"
            i = i + 1
        End If
    End If
    Do While i <= Len(formula)
        ch = Mid$(formula, i, 1)
        If (ch >= "A" And ch <= "Z") Or (ch >= "a" And ch <= "z") Then
            colText = colText & ch
            i = i + 1
        Else
            Exit Do
        End If
    Loop
    If i <= Len(formula) Then
        If Mid$(formula, i, 1) = "$" Then
            absRow = "$"
            i = i + 1
        End If
    End If
    Do While i <= Len(formula)
        ch = Mid$(formula, i, 1)
        If ch >= "0" And ch <= "9" Then
            rowText = rowText & ch
            i = i + 1
        Else
            Exit Do
        End If
    Loop
    If colText <> "" And rowText <> "" Then
        n = CLng(rowText) + delta
        If n < 1 Then n = CLng(rowText)
        改一个地址 = absCol & colText & absRow & CStr(n)
    Else
        改一个地址 = absCol & colText & absRow & rowText
    End If
End Function

Private Function 组键(ws As Worksheet, rowNum As Long, keyCols() As Long, colCount As Long) As String
    Dim parts() As String
    Dim c As Long
    ReDim parts(1 To colCount)
    For c = 1 To colCount
        parts(c) = Trim(ws.Cells(rowNum, keyCols(c)).MergeArea.Cells(1, 1).Text)
    Next c
    组键 = Join(parts, "|")
End Function

Private Function 找到排序表头(ws As Worksheet, names() As String, colCount As Long) As Long
    Dim r As Long
    Dim c As Long
    Dim hit As Long
    Dim ok As Boolean
    找到排序表头 = 0
    For r = 1 To 200
        If 表头列(ws, r, "类别") > 0 Or 表头列(ws, r, "业务分类") > 0 Then
            ok = True
            For c = 1 To colCount
                If 表头列(ws, r, names(c)) <= 0 Then ok = False
            Next c
            If ok Then hit = r
        End If
    Next r
    找到排序表头 = hit
End Function

Private Function 找到类别表头(ws As Worksheet) As Long
    Dim r As Long
    Dim hit As Long
    找到类别表头 = 0
    For r = 1 To 200
        If 表头列(ws, r, "类别") > 0 Or 表头列(ws, r, "业务分类") > 0 Then hit = r
    Next r
    找到类别表头 = hit
End Function

Private Function 表头列(ws As Worksheet, headerRow As Long, name As String) As Long
    Dim c As Long
    表头列 = 0
    If headerRow <= 0 Or Trim(name) = "" Then Exit Function
    For c = 1 To 80
        If Trim(ws.Cells(headerRow, c).Text) = name Then
            表头列 = c
            Exit Function
        End If
    Next c
End Function

Private Function 取列名列表(names() As String, colCount As Long) As String()
    Dim out() As String
    Dim i As Long
    ReDim out(0 To colCount - 1)
    For i = 1 To colCount
        out(i - 1) = names(i)
    Next i
    取列名列表 = out
End Function

Private Function 映射序号(keys() As String, orders() As Long, n As Long, key As String) As Long
    Dim i As Long
    映射序号 = 0
    If n <= 0 Then Exit Function
    For i = 1 To n
        If keys(i) = key Then
            映射序号 = orders(i)
            Exit Function
        End If
    Next i
End Function

Private Function 是返修标记(text As String) As Boolean
    Dim t As String
    t = Trim(text)
    是返修标记 = (InStr(",量产返修,RD返修,智禾返修,", "," & t & ",") > 0)
End Function

Private Function 收集分厂表() As Collection
    Dim result As New Collection
    Dim ws As Worksheet
    For Each ws In ThisWorkbook.Worksheets
        If 是分厂表(ws) Then result.Add ws
    Next ws
    Set 收集分厂表 = result
End Function

Private Function 是分厂表(ws As Worksheet) As Boolean
    Dim n As String
    Dim headerRow As Long
    Dim catCol As Long
    Dim r As Long
    Dim lastR As Long
    是分厂表 = False
    If ws Is Nothing Then Exit Function
    n = Trim(ws.Name)
    If n = "项目" Or n = "项目汇总" Or n = "集团汇总" Or n = "排序映射" _
        Or n = "汇总" Or n = "产销汇总" Or n = "PCS_DP_DETAIL" Or n = "5001" Then
        Exit Function
    End If
    headerRow = 找到类别表头(ws)
    If headerRow <= 0 Then Exit Function
    catCol = 表头列(ws, headerRow, "类别")
    If catCol <= 0 Then catCol = 表头列(ws, headerRow, "业务分类")
    On Error Resume Next
    lastR = ws.Cells.Find("*", After:=ws.Cells(1, 1), LookIn:=xlFormulas, SearchDirection:=xlPrevious).Row
    On Error GoTo 0
    For r = headerRow + 1 To lastR
        If InStr(Trim(ws.Cells(r, catCol).Text), "销售预测") > 0 Then
            是分厂表 = True
            Exit Function
        End If
    Next r
End Function

Private Sub 去掉置灰并解锁(ws As Worksheet)
    Dim cell As Range
    If ws.UsedRange Is Nothing Then Exit Sub
    For Each cell In ws.UsedRange
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then GoTo 下一格
        If cell.Interior.Pattern = xlSolid Then
            If cell.Interior.Color = RGB(217, 217, 217) Then cell.Interior.Pattern = xlNone
        End If
        cell.MergeArea.Locked = False
下一格:
    Next cell
End Sub

Private Function 改写数量列为分厂相加(dest As Worksheet, plants As Collection) As Long
    Dim headerRow As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim c As Long
    Dim r As Long
    Dim qty() As Boolean
    Dim cell As Range
    Dim addr As String
    Dim f As String
    Dim i As Long
    Dim written As Long
    改写数量列为分厂相加 = 0
    headerRow = 找到类别表头(dest)
    If headerRow <= 0 Then Exit Function
    lastCol = dest.Cells(headerRow, dest.Columns.Count).End(xlToLeft).Column
    lastRow = dest.UsedRange.Row + dest.UsedRange.Rows.Count - 1
    If lastCol < 1 Or lastRow < 1 Then Exit Function
    ReDim qty(1 To lastCol)
    For c = 1 To lastCol
        qty(c) = 是数量列表头(Trim(dest.Cells(headerRow, c).Text))
    Next c
    For r = 1 To lastRow
        If r <> headerRow Then
            For c = 1 To lastCol
                If qty(c) Then
                    Set cell = dest.Cells(r, c)
                    If cell.MergeArea.Cells(1, 1).Address = cell.Address Then
                        If cell.HasFormula Or 格子有数字(cell) Then
                            addr = cell.Address(False, False)
                            f = "SUM("
                            For i = 1 To plants.Count
                                If i > 1 Then f = f & ","
                                f = f & "'" & Replace(plants(i).Name, "'", "''") & "'!" & addr
                            Next i
                            f = f & ")"
                            cell.Formula = f
                            written = written + 1
                        End If
                    End If
                End If
            Next c
        End If
    Next r
    改写数量列为分厂相加 = written
End Function

Private Function 是数量列表头(text As String) As Boolean
    Dim t As String
    Dim p1 As Long
    Dim p2 As Long
    t = Trim(text)
    是数量列表头 = False
    If UCase$(t) = "TOTAL" Then
        是数量列表头 = True
        Exit Function
    End If
    If Len(t) = 7 And Mid$(t, 5, 1) = "-" Then
        If IsNumeric(Left$(t, 4)) And IsNumeric(Right$(t, 2)) Then
            是数量列表头 = True
            Exit Function
        End If
    End If
    p1 = InStr(t, "/")
    If p1 > 1 Then
        p2 = InStr(p1 + 1, t, "/")
        If p2 > p1 + 1 Then
            If IsNumeric(Left$(t, p1 - 1)) And IsNumeric(Mid$(t, p1 + 1, p2 - p1 - 1)) _
                And IsNumeric(Mid$(t, p2 + 1)) Then
                是数量列表头 = True
            End If
        End If
    End If
End Function

Private Function 格子有数字(cell As Range) As Boolean
    格子有数字 = False
    If cell Is Nothing Then Exit Function
    If IsEmpty(cell.Value) Then Exit Function
    If VarType(cell.Value) = vbString Then Exit Function
    格子有数字 = IsNumeric(cell.Value)
End Function

Private Sub 拆掉跨界合并(ws As Worksheet, firstRow As Long, lastRow As Long)
    Dim addrs() As String
    Dim n As Long
    Dim i As Long
    n = 0
    ReDim addrs(1 To 1)
    收集跨界合并 ws, firstRow, True, addrs, n
    If lastRow <> firstRow Then 收集跨界合并 ws, lastRow, False, addrs, n
    For i = 1 To n
        ws.Range(addrs(i)).UnMerge
    Next i
End Sub

Private Sub 收集跨界合并(ws As Worksheet, rowNum As Long, fromAbove As Boolean, addrs() As String, n As Long)
    Dim c As Long
    Dim area As Range
    Dim key As String
    Dim top As Long
    Dim bot As Long
    Dim i As Long
    Dim seen As Boolean
    Dim hit As Boolean
    For c = 1 To 80
        If ws.Cells(rowNum, c).MergeCells Then
            Set area = ws.Cells(rowNum, c).MergeArea
            top = area.Row
            bot = top + area.Rows.Count - 1
            If fromAbove Then
                hit = (top < rowNum And bot >= rowNum)
            Else
                hit = (top <= rowNum And bot > rowNum)
            End If
            If hit Then
                key = area.Address
                seen = False
                For i = 1 To n
                    If addrs(i) = key Then seen = True
                Next i
                If Not seen Then
                    n = n + 1
                    ReDim Preserve addrs(1 To n)
                    addrs(n) = key
                End If
            End If
        End If
    Next c
End Sub
