Attribute VB_Name = "MpsSort"
' 按「排序映射」里部门+速率的先后，整组搬动厂别表和集团汇总。
' 表头按「部门」「类别」查找，不写死行号。受保护的表会先解除再重新保护。

Private Sub 按映射排序整组数据()
    Dim ans As VbMsgBoxResult
    Dim 表名列表 As String
    Dim 表数组() As String
    Dim i As Long
    Dim 成功列表 As String
    Dim ws As Worksheet
    Dim 默认表名 As String
    Dim 发现 As String

    发现 = 发现可排序表()
    If 发现 = "" Then
        默认表名 = "集团汇总"
    Else
        默认表名 = 发现
    End If

    ans = MsgBox("目前可排序的表格：" & vbCrLf & Replace(默认表名, ",", "、") & vbCrLf & vbCrLf & _
                 "是否要修改或增减需要排序的表名？（如果不需要排序集团汇总，请在下一步中删掉它）", _
                 vbYesNo + vbQuestion, "按映射排序")
    If ans = vbYes Then
        表名列表 = InputBox("请输入所有需要处理的工作表名（请用英文逗号分隔）：", "维护表名称", 默认表名)
        If Trim(表名列表) = "" Then
            MsgBox "未输入表名，已取消操作。", vbExclamation
            Exit Sub
        End If
    Else
        表名列表 = 默认表名
    End If

    表名列表 = Replace(表名列表, "，", ",")
    表数组 = Split(表名列表, ",")

    Dim wsMap As Worksheet
    On Error Resume Next
    Set wsMap = ThisWorkbook.Worksheets("排序映射")
    On Error GoTo 0
    If wsMap Is Nothing Then
        MsgBox "找不到「排序映射」工作表，请检查表名是否正确！", vbCritical
        Exit Sub
    End If

    Dim mapKeys() As String
    Dim mapOrders() As Long
    Dim mapCount As Long
    mapCount = 0
    ReDim mapKeys(1 To 1)
    ReDim mapOrders(1 To 1)
    Dim rMap As Long
    rMap = 2
    Do While Trim(wsMap.Cells(rMap, 1).MergeArea.Cells(1, 1).Text) <> ""
        Dim dVal As String, sValMap As String, key As String
        dVal = Trim(wsMap.Cells(rMap, 1).MergeArea.Cells(1, 1).Text)
        sValMap = Trim(wsMap.Cells(rMap, 2).MergeArea.Cells(1, 1).Text)
        key = dVal & "|" & sValMap
        If 映射序号(mapKeys, mapOrders, mapCount, key) = 0 Then
            mapCount = mapCount + 1
            ReDim Preserve mapKeys(1 To mapCount)
            ReDim Preserve mapOrders(1 To mapCount)
            mapKeys(mapCount) = key
            mapOrders(mapCount) = rMap
        End If
        rMap = rMap + 1
    Loop

    Application.ScreenUpdating = False
    Application.DisplayAlerts = False
    Application.CutCopyMode = False

    For i = LBound(表数组) To UBound(表数组)
        Dim 单表名 As String
        单表名 = Trim(表数组(i))
        If 单表名 <> "" Then
            Set ws = Nothing
            On Error Resume Next
            Set ws = ThisWorkbook.Sheets(单表名)
            On Error GoTo 0
            If Not ws Is Nothing Then
                If 找到表头行(ws) > 0 Then
                    成功列表 = 成功列表 & "【" & 单表名 & "】" & 排序单张表的组(ws, mapKeys, mapOrders, mapCount) & vbCrLf
                Else
                    成功列表 = 成功列表 & "【" & 单表名 & "】格式不符，跳过" & vbCrLf
                End If
            Else
                成功列表 = 成功列表 & "【" & 单表名 & "】表不存在，跳过" & vbCrLf
            End If
        End If
    Next i

    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    MsgBox "排序操作完成！" & vbCrLf & vbCrLf & 成功列表, vbInformation, "处理结果"
End Sub

Function 发现可排序表() As String
    Dim ws As Worksheet
    Dim names As String
    For Each ws In ThisWorkbook.Worksheets
        If ws.Name <> "排序映射" And ws.Name <> "项目" And ws.Name <> "项目汇总" Then
            If 找到表头行(ws) > 0 Then
                If names <> "" Then names = names & ","
                names = names & ws.Name
            End If
        End If
    Next ws
    发现可排序表 = names
End Function

Function 找到表头行(ws As Worksheet) As Long
    Dim r As Long, c As Long
    Dim hasDept As Boolean, hasCat As Boolean
    ' 第 1 行是表头副本，真正的表头在更下面。取最后一行，避免从副本下面开始删行。
    找到表头行 = 0
    For r = 1 To 200
        hasDept = False
        hasCat = False
        For c = 1 To 80
            If Trim(ws.Cells(r, c).Text) = "部门" Then hasDept = True
            If Trim(ws.Cells(r, c).Text) = "类别" Then hasCat = True
        Next c
        If hasDept And hasCat Then 找到表头行 = r
    Next r
End Function

Function 表头列(ws As Worksheet, headerRow As Long, name As String) As Long
    Dim c As Long
    表头列 = 0
    If headerRow <= 0 Then Exit Function
    For c = 1 To 80
        If Trim(ws.Cells(headerRow, c).Text) = name Then
            表头列 = c
            Exit Function
        End If
    Next c
End Function

Function 类别列(ws As Worksheet, headerRow As Long) As Long
    类别列 = 表头列(ws, headerRow, "类别")
End Function

Function 是返修标记(text As String) As Boolean
    Dim t As String
    t = Trim(text)
    是返修标记 = (InStr(",量产返修,RD返修,智禾返修,", "," & t & ",") > 0)
End Function

Function 排序单张表的组(ws As Worksheet, mapKeys() As String, mapOrders() As Long, mapCount As Long) As String
    Dim lastR As Long, lastGroupR As Long, r As Long
    Dim headerRow As Long, dataStart As Long, catCol As Long
    Dim hVal As String, catVal As String
    Dim wasProtected As Boolean

    headerRow = 找到表头行(ws)
    If headerRow <= 0 Then
        排序单张表的组 = "格式不符，跳过"
        Exit Function
    End If
    dataStart = headerRow + 1
    catCol = 类别列(ws, headerRow)
    Dim deptCol As Long, speedCol As Long
    deptCol = 表头列(ws, headerRow, "部门")
    speedCol = 表头列(ws, headerRow, "速率")
    If catCol <= 0 Or deptCol <= 0 Or speedCol <= 0 Then
        排序单张表的组 = "格式不符，跳过"
        Exit Function
    End If

    On Error Resume Next
    lastR = ws.Cells.Find("*", After:=ws.Cells(1, 1), LookAt:=xlPart, LookIn:=xlFormulas, _
                          SearchOrder:=xlByRows, SearchDirection:=xlPrevious).Row
    On Error GoTo 0
    If lastR < dataStart Then
        排序单张表的组 = "无数据，跳过"
        Exit Function
    End If

    lastGroupR = lastR
    For r = dataStart To lastR
        hVal = Trim(ws.Cells(r, deptCol).MergeArea.Cells(1, 1).Text)
        catVal = Trim(ws.Cells(r, catCol).Text)
        If 是返修标记(hVal) Or 是返修标记(catVal) Then
            lastGroupR = r - 1
            Exit For
        End If
    Next r

    If lastGroupR < dataStart Then
        排序单张表的组 = "无普通组，跳过"
        Exit Function
    End If

    Dim gStarts() As Long, gEnds() As Long, gIndices() As Long
    Dim gCount As Long, currentStart As Long
    gCount = 0: currentStart = 0
    ReDim gStarts(1 To 1000): ReDim gEnds(1 To 1000): ReDim gIndices(1 To 1000)

    For r = dataStart To lastGroupR
        Dim sVal As String
        sVal = Trim(ws.Cells(r, catCol).Text)
        If InStr(sVal, "销售预测") > 0 Then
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
        排序单张表的组 = "未找到组，跳过"
        Exit Function
    End If

    Dim i As Long, dept As String, speed As String, mapKey As String
    For i = 1 To gCount
        dept = Trim(ws.Cells(gStarts(i), deptCol).MergeArea.Cells(1, 1).Text)
        speed = Trim(ws.Cells(gStarts(i), speedCol).MergeArea.Cells(1, 1).Text)
        mapKey = dept & "|" & speed
        Dim order As Long
        order = 映射序号(mapKeys, mapOrders, mapCount, mapKey)
        If order > 0 Then
            gIndices(i) = order
        Else
            gIndices(i) = 99999
        End If
    Next i

    Dim j As Long, tmpIdx As Long, tmpS As Long, tmpE As Long
    For i = 1 To gCount - 1
        For j = i + 1 To gCount
            If gIndices(j) < gIndices(i) Then
                tmpIdx = gIndices(i): gIndices(i) = gIndices(j): gIndices(j) = tmpIdx
                tmpS = gStarts(i): gStarts(i) = gStarts(j): gStarts(j) = tmpS
                tmpE = gEnds(i): gEnds(i) = gEnds(j): gEnds(j) = tmpE
            End If
        Next j
    Next i

    wasProtected = ws.ProtectContents
    On Error GoTo 排序失败
    ws.Unprotect ""
    ws.Unprotect
    拆掉跨界合并 ws, dataStart, lastGroupR

    ' 不新建工作表。新建表会去创建 ActiveX，这台 Excel 会报 429。
    ' 先按顺序抄到数据区下面，删掉原来的组，再抄回来。
    Dim hold As Long, tRow As Long, rCount As Long, copied As Long
    hold = lastR + 2
    tRow = hold
    copied = 0
    For i = 1 To gCount
        rCount = gEnds(i) - gStarts(i) + 1
        ws.Rows(gStarts(i) & ":" & gEnds(i)).Copy Destination:=ws.Rows(tRow)
        tRow = tRow + rCount
        copied = copied + rCount
    Next i

    Dim totalRows As Long
    totalRows = lastGroupR - dataStart + 1
    ws.Rows(dataStart & ":" & lastGroupR).Delete
    ws.Rows(dataStart & ":" & (dataStart + totalRows - 1)).Insert
    ws.Rows(hold & ":" & (hold + copied - 1)).Copy Destination:=ws.Rows(dataStart)
    ws.Rows(hold & ":" & (hold + copied - 1)).Delete

    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, _
                   UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
    End If
    On Error GoTo 0

    排序单张表的组 = "成功排序 " & gCount & " 组"
    Exit Function
排序失败:
    On Error Resume Next
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    排序单张表的组 = "排序失败：" & Err.Description
End Function

Function 映射序号(keys() As String, orders() As Long, n As Long, key As String) As Long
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

Sub 拆掉跨界合并(ws As Worksheet, firstRow As Long, lastRow As Long)
    Dim addrs() As String
    Dim n As Long
    Dim i As Long
    If ws Is Nothing Then Exit Sub
    n = 0
    ReDim addrs(1 To 1)
    收集跨界合并 ws, firstRow, True, addrs, n
    If lastRow <> firstRow Then 收集跨界合并 ws, lastRow, False, addrs, n
    For i = 1 To n
        ws.Range(addrs(i)).UnMerge
    Next i
End Sub

Sub 收集跨界合并(ws As Worksheet, rowNum As Long, fromAbove As Boolean, addrs() As String, n As Long)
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

' 按分厂表现生成「汇总」。分厂有哪些 Total 模块、哪些项目，汇总就有哪些。
' 数量列写成各分厂同一格相加。不置灰，不保护。代码生成时不建这张表。
Private Sub 生成汇总()
    Dim plants As Collection
    Dim src As Worksheet
    Dim dest As Worksheet
    Dim wasProtected As Boolean
    Dim anchor As Worksheet
    Dim n As Long

    Set plants = 收集分厂表()
    If plants.Count = 0 Then
        MsgBox "没有找到分厂表。分厂表的表头行要同时有「部门」和「类别」。", vbExclamation, "生成汇总"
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

    Dim oldS As Worksheet
    Set oldS = Nothing
    On Error Resume Next
    Set oldS = ThisWorkbook.Worksheets("汇总")
    On Error GoTo 0
    If Not oldS Is Nothing Then
        On Error Resume Next
        oldS.Unprotect ""
        oldS.Unprotect
        On Error GoTo 0
        oldS.Delete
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
    If Not anchor Is Nothing Then
        dest.Move After:=anchor
    End If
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
           "Total 模块和项目与分厂一致，数量格改为各分厂同一格相加。" & vbCrLf & _
           "未置灰，未保护。改写格数 " & n & "。", vbInformation, "生成汇总"
End Sub

Function 收集分厂表() As Collection
    Dim result As New Collection
    Dim ws As Worksheet
    For Each ws In ThisWorkbook.Worksheets
        If 是分厂表(ws) Then
            result.Add ws
        End If
    Next ws
    Set 收集分厂表 = result
End Function

Function 是分厂表(ws As Worksheet) As Boolean
    Dim n As String
    是分厂表 = False
    If ws Is Nothing Then Exit Function
    n = Trim(ws.Name)
    If n = "项目" Or n = "项目汇总" Or n = "集团汇总" Or n = "排序映射" _
        Or n = "汇总" Or n = "产销汇总" Or n = "PCS_DP_DETAIL" Or n = "5001" Then
        Exit Function
    End If
    是分厂表 = (找到表头行(ws) > 0)
End Function

Sub 去掉置灰并解锁(ws As Worksheet)
    Dim cell As Range
    Dim gray As Long
    gray = RGB(217, 217, 217)
    If ws.UsedRange Is Nothing Then Exit Sub
    For Each cell In ws.UsedRange
        If cell.Interior.Pattern = xlSolid Then
            If cell.Interior.Color = gray Then
                cell.Interior.Pattern = xlNone
            End If
        End If
        cell.Locked = False
    Next cell
End Sub

Function 改写数量列为分厂相加(dest As Worksheet, plants As Collection) As Long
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
    headerRow = 找到表头行(dest)
    If headerRow <= 0 Then Exit Function
    lastCol = dest.Cells(headerRow, dest.Columns.Count).End(xlToLeft).Column
    lastRow = dest.UsedRange.Row + dest.UsedRange.Rows.Count - 1
    If lastCol < 1 Or lastRow < 1 Then Exit Function

    ReDim qty(1 To lastCol)
    For c = 1 To lastCol
        qty(c) = 是数量列表头(Trim(dest.Cells(headerRow, c).Text))
    Next c

    written = 0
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

Function 是数量列表头(text As String) As Boolean
    Dim t As String
    Dim p1 As Long
    Dim p2 As Long
    t = Trim(text)
    是数量列表头 = False
    If UCase$(t) = "TOTAL" Then
        是数量列表头 = True
        Exit Function
    End If
    If Len(t) = 7 Then
        If Mid$(t, 5, 1) = "-" Then
            If IsNumeric(Left$(t, 4)) And IsNumeric(Right$(t, 2)) Then
                是数量列表头 = True
                Exit Function
            End If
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

Function 格子有数字(cell As Range) As Boolean
    格子有数字 = False
    If cell Is Nothing Then Exit Function
    If IsEmpty(cell.Value) Then Exit Function
    If VarType(cell.Value) = vbString Then Exit Function
    格子有数字 = IsNumeric(cell.Value)
End Function
