Attribute VB_Name = "MiSuitePad"
' 填供应商(提出人：王艳)：选要改的 sheet 和供应商 sheet，按套补到 6 行，Material CRD 写 Supply，
' Demand/Balance 垫底，再按供应商名称合并回填 Supplier / PO-Data / PO / PO-Qty。
' 回填时先看原先 Supplier：匹配上了则不动，匹配不上则覆盖，剩余未匹配的沿顺写下去。

Private Const 默认接口根 As String = "http://127.0.0.1:8081/poi-api"
Private Const 目标行数 As Long = 6
Private Const 宏名称 As String = "填供应商(提出人：王艳)"

Public 选表窗修改 As String
Public 选表窗供应 As String
Public 选表窗点了确定 As Boolean

Public Sub MiRunSuitePad(ByVal control As Object)
    套表补行
End Sub

Public Sub 套表补行()
    Dim modifyNames As String
    Dim supplierName As String
    If Not 宏版本可用(宏名称) Then Exit Sub
    If Not 选出表(modifyNames, supplierName) Then Exit Sub
    套表补行指定表 modifyNames, supplierName
End Sub

' 给核对用：modifyNames 为逗号分隔的表名。
Public Sub 套表补行指定表(ByVal modifyNames As String, ByVal supplierName As String)
    Dim supplierSheet As Worksheet
    Dim names As Variant
    Dim i As Long
    Dim ws As Worksheet
    Dim unmatched As String
    Dim errText As String

    On Error GoTo 失败
    Set supplierSheet = 找表(supplierName)
    If supplierSheet Is Nothing Then
        MsgBox "找不到供应商表：" & supplierName, vbExclamation, 宏名称
        Exit Sub
    End If
    If Not 清除筛选(supplierSheet, errText) Then
        MsgBox errText, vbExclamation, 宏名称
        Exit Sub
    End If
    If Not 供应商表头可用(supplierSheet, errText) Then
        MsgBox errText, vbExclamation, 宏名称
        Exit Sub
    End If

    names = Split(modifyNames, ",")
    unmatched = ""
    Application.ScreenUpdating = False
    For i = LBound(names) To UBound(names)
        Set ws = 找表(Trim$(CStr(names(i))))
        If ws Is Nothing Then
            errText = errText & vbCrLf & "找不到表：" & Trim$(CStr(names(i)))
        ElseIf StrComp(ws.Name, supplierSheet.Name, vbTextCompare) = 0 Then
            ' 供应商表只读
        ElseIf Not 清除筛选(ws, errText) Then
            GoTo 收尾
        ElseIf Not 处理一张表(ws, supplierSheet, unmatched, errText) Then
            ' 该张已提示原因，继续下一张会改一半，所以停
            GoTo 收尾
        End If
    Next i

收尾:
    Application.ScreenUpdating = True
    If Len(errText) > 0 Then
        MsgBox 宏名称 & "未全部完成：" & errText, vbExclamation, 宏名称
    ElseIf Len(unmatched) > 0 Then
        MsgBox 宏名称 & "完成。这些料号在供应商表没有对上：" & unmatched, vbInformation, 宏名称
    Else
        MsgBox 宏名称 & "完成。", vbInformation, 宏名称
    End If
    Exit Sub
失败:
    Application.ScreenUpdating = True
    MsgBox 宏名称 & "失败：" & Err.Description, vbCritical, 宏名称
End Sub

Private Function 选出表(ByRef modifyNames As String, ByRef supplierName As String) As Boolean
    Dim proj As Object
    Dim comp As Object
    Dim code As Object
    Dim ctl As Object
    Dim uf As Object
    Dim formName As String
    Dim i As Long
    Dim n As Long
    Dim lines As String
    Dim listH As Long
    Dim formH As Long
    Dim ok As Boolean

    选表窗修改 = ""
    选表窗供应 = ""
    选表窗点了确定 = False
    On Error GoTo FallBack
    Set proj = ThisWorkbook.VBProject
    formName = "MiPad" & Format$((CLng(Timer * 100) Mod 100000), "00000")
    Set comp = proj.VBComponents.Add(3)
    comp.Name = formName
    On Error GoTo CleanForm
    listH = ThisWorkbook.Worksheets.Count * 16 + 8
    If listH < 96 Then listH = 96
    If listH > 200 Then listH = 200
    formH = listH + 168
    With comp.Properties
        .Item("Caption").Value = 宏名称
        .Item("Width").Value = 360
        .Item("Height").Value = formH
    End With
    Set ctl = comp.Designer.Controls.Add("Forms.Label.1", "lblModify", True)
    ctl.Caption = "要修改的表，可多选。"
    ctl.Left = 12: ctl.Top = 10: ctl.Width = 320: ctl.Height = 16
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.ListBox.1", "lstModify", True)
    ctl.Left = 12: ctl.Top = 30: ctl.Width = 320: ctl.Height = listH
    ctl.MultiSelect = 1
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.Label.1", "lblSupplier", True)
    ctl.Caption = "供应商表"
    ctl.Left = 12: ctl.Top = 38 + listH: ctl.Width = 320: ctl.Height = 16
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.ComboBox.1", "cboSupplier", True)
    ctl.Left = 12: ctl.Top = 56 + listH: ctl.Width = 320: ctl.Height = 22
    ctl.Style = 2
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnAll", True)
    ctl.Caption = "全选"
    ctl.Left = 12: ctl.Top = formH - 72: ctl.Width = 72: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnOk", True)
    ctl.Caption = "确定"
    ctl.Left = 176: ctl.Top = formH - 72: ctl.Width = 72: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnCancel", True)
    ctl.Caption = "取消"
    ctl.Left = 260: ctl.Top = formH - 72: ctl.Width = 72: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    lines = "Private Sub btnAll_Click()" & vbCrLf
    lines = lines & "    Dim i As Long" & vbCrLf
    lines = lines & "    For i = 0 To Me.Controls(""lstModify"").ListCount - 1" & vbCrLf
    lines = lines & "        Me.Controls(""lstModify"").Selected(i) = True" & vbCrLf
    lines = lines & "    Next i" & vbCrLf
    lines = lines & "End Sub" & vbCrLf
    lines = lines & "Private Sub btnOk_Click()" & vbCrLf
    lines = lines & "    Dim i As Long" & vbCrLf
    lines = lines & "    Dim s As String" & vbCrLf
    lines = lines & "    For i = 0 To Me.Controls(""lstModify"").ListCount - 1" & vbCrLf
    lines = lines & "        If Me.Controls(""lstModify"").Selected(i) Then" & vbCrLf
    lines = lines & "            If Len(s) > 0 Then s = s & "",""" & vbCrLf
    lines = lines & "            s = s & CStr(Me.Controls(""lstModify"").List(i))" & vbCrLf
    lines = lines & "        End If" & vbCrLf
    lines = lines & "    Next i" & vbCrLf
    lines = lines & "    If Len(s) = 0 Then" & vbCrLf
    lines = lines & "        MsgBox ""请选择要修改的表。"", vbExclamation, """ & 宏名称 & """" & vbCrLf
    lines = lines & "        Exit Sub" & vbCrLf
    lines = lines & "    End If" & vbCrLf
    lines = lines & "    If Me.Controls(""cboSupplier"").ListIndex < 0 Then" & vbCrLf
    lines = lines & "        MsgBox ""请选择供应商表。"", vbExclamation, """ & 宏名称 & """" & vbCrLf
    lines = lines & "        Exit Sub" & vbCrLf
    lines = lines & "    End If" & vbCrLf
    lines = lines & "    MiSuitePad.选表窗修改 = s" & vbCrLf
    lines = lines & "    MiSuitePad.选表窗供应 = CStr(Me.Controls(""cboSupplier"").Text)" & vbCrLf
    lines = lines & "    MiSuitePad.选表窗点了确定 = True" & vbCrLf
    lines = lines & "    Me.Hide" & vbCrLf
    lines = lines & "End Sub" & vbCrLf
    lines = lines & "Private Sub btnCancel_Click()" & vbCrLf
    lines = lines & "    MiSuitePad.选表窗点了确定 = False" & vbCrLf
    lines = lines & "    Me.Hide" & vbCrLf
    lines = lines & "End Sub" & vbCrLf
    lines = lines & "Private Sub UserForm_QueryClose(Cancel As Integer, CloseMode As Integer)" & vbCrLf
    lines = lines & "    If CloseMode = 0 Then" & vbCrLf
    lines = lines & "        Cancel = True" & vbCrLf
    lines = lines & "        MiSuitePad.选表窗点了确定 = False" & vbCrLf
    lines = lines & "        Me.Hide" & vbCrLf
    lines = lines & "    End If" & vbCrLf
    lines = lines & "End Sub"
    Set code = comp.CodeModule
    n = code.CountOfLines
    code.InsertLines n + 1, lines
    Set uf = VBA.UserForms.Add(formName)
    For i = 1 To ThisWorkbook.Worksheets.Count
        uf.Controls("lstModify").AddItem ThisWorkbook.Worksheets(i).Name
        uf.Controls("cboSupplier").AddItem ThisWorkbook.Worksheets(i).Name
    Next i
    uf.Show
    ok = True
CleanForm:
    On Error Resume Next
    If Not uf Is Nothing Then Unload uf
    If Not comp Is Nothing Then proj.VBComponents.Remove comp
    Err.Clear
    On Error GoTo 0
    If Not ok Then GoTo FallBack
    If Not 选表窗点了确定 Then Exit Function
    If Len(选表窗修改) = 0 Or Len(选表窗供应) = 0 Then Exit Function
    modifyNames = 选表窗修改
    supplierName = 选表窗供应
    选出表 = True
    Exit Function
FallBack:
    On Error Resume Next
    If Not comp Is Nothing Then
        If Not proj Is Nothing Then proj.VBComponents.Remove comp
    End If
    Err.Clear
    On Error GoTo 0
    MsgBox "打不开选表窗口。请允许 Excel 访问宏工程后再执行。", vbExclamation, 宏名称
End Function

Private Function 清除筛选(ByVal ws As Worksheet, ByRef errText As String) As Boolean
    Dim lo As ListObject
    Dim failText As String
    On Error GoTo Fail
    If ws.FilterMode Then ws.ShowAllData
    If ws.AutoFilterMode Then
        If Not ws.AutoFilter Is Nothing Then
            If ws.AutoFilter.FilterMode Then ws.AutoFilter.ShowAllData
        End If
    End If
    For Each lo In ws.ListObjects
        If lo.ShowAutoFilter Then
            If lo.AutoFilter.FilterMode Then lo.AutoFilter.ShowAllData
        End If
    Next lo
    清除筛选 = True
    Exit Function
Fail:
    failText = Err.Description
    If Len(failText) = 0 Then failText = "无法清除筛选"
    errText = errText & vbCrLf & "表「" & ws.Name & "」" & failText
End Function

Private Function 找表(ByVal name As String) As Worksheet
    Dim ws As Worksheet
    For Each ws In ThisWorkbook.Worksheets
        If StrComp(ws.Name, Trim$(name), vbTextCompare) = 0 Then
            Set 找表 = ws
            Exit Function
        End If
    Next ws
End Function

Private Function 供应商表头可用(ByVal ws As Worksheet, ByRef errText As String) As Boolean
    Dim headerRow As Long
    Dim matCol As Long
    Dim supCol As Long
    Dim dateCol As Long
    Dim poCol As Long
    Dim qtyCol As Long
    If Not 找供应商表头(ws, headerRow, matCol, supCol, dateCol, poCol, qtyCol) Then
        errText = "供应商表「" & ws.Name & "」缺少表头「物料」「供应商名称」「凭证日期」「采购凭证」或「仍要交货(数量)」。"
        Exit Function
    End If
    供应商表头可用 = True
End Function

Private Function 处理一张表(ByVal ws As Worksheet, ByVal supplierSheet As Worksheet, _
                           ByRef unmatched As String, ByRef errText As String) As Boolean
    Dim headerRow As Long
    Dim innoCol As Long
    Dim supplierCol As Long
    Dim crdCol As Long
    Dim poDataCol As Long
    Dim poCol As Long
    Dim poQtyCol As Long
    Dim lastRow As Long
    Dim lastCol As Long
    Dim starts() As Long
    Dim ends() As Long
    Dim setCount As Long
    Dim i As Long
    Dim j As Long
    Dim newEnd As Long
    Dim oldEnd As Long
    Dim delta As Long

    If Not 找修改表头(ws, headerRow, innoCol, supplierCol, crdCol, poDataCol, poCol, poQtyCol) Then
        errText = errText & vbCrLf & "表「" & ws.Name & "」缺少表头「INNO NO」「Supplier」「Material CRD」「PO-Data」「PO」或「PO-Qty」。"
        Exit Function
    End If
    lastRow = 最后数据行(ws, headerRow, innoCol)
    lastCol = 最后用到列(ws, headerRow)
    If lastCol < crdCol Then lastCol = crdCol
    If lastCol < poQtyCol Then lastCol = poQtyCol
    If lastRow <= headerRow Then
        处理一张表 = True
        Exit Function
    End If

    认套 ws, headerRow, innoCol, lastRow, starts, ends, setCount

    ' 从下往上插行，上面套的行号不变；下面套的行号要加上这次插入的行数
    For i = setCount To 1 Step -1
        oldEnd = ends(i)
        补齐一套 ws, starts(i), ends(i), lastCol, crdCol
        delta = ends(i) - oldEnd
        If delta <> 0 Then
            For j = i + 1 To setCount
                starts(j) = starts(j) + delta
                ends(j) = ends(j) + delta
            Next j
        End If
    Next i

    For i = setCount To 1 Step -1
        oldEnd = ends(i)
        newEnd = ends(i)
        回填一套采购 ws, starts(i), newEnd, innoCol, supplierCol, crdCol, poDataCol, poCol, poQtyCol, _
                     supplierSheet, unmatched
        ends(i) = newEnd
        delta = newEnd - oldEnd
        If delta <> 0 Then
            For j = i + 1 To setCount
                starts(j) = starts(j) + delta
                ends(j) = ends(j) + delta
            Next j
        End If
        补套边框 ws, starts(i), ends(i), lastCol
    Next i
    处理一张表 = True
End Function

Private Function 找修改表头(ByVal ws As Worksheet, ByRef headerRow As Long, _
                           ByRef innoCol As Long, ByRef supplierCol As Long, _
                           ByRef crdCol As Long, ByRef poDataCol As Long, _
                           ByRef poCol As Long, ByRef poQtyCol As Long) As Boolean
    Dim r As Long
    Dim c As Long
    Dim lastCol As Long
    Dim text As String
    For r = 1 To 40
        lastCol = ws.Cells(r, ws.Columns.Count).End(xlToLeft).Column
        If lastCol < 1 Then lastCol = 1
        innoCol = 0
        supplierCol = 0
        crdCol = 0
        poDataCol = 0
        poCol = 0
        poQtyCol = 0
        For c = 1 To lastCol
            text = Trim$(CStr(ws.Cells(r, c).Value))
            If StrComp(text, "INNO NO", vbTextCompare) = 0 Then innoCol = c
            If StrComp(text, "Supplier", vbTextCompare) = 0 Then supplierCol = c
            If StrComp(text, "Material CRD", vbTextCompare) = 0 Then crdCol = c
            If StrComp(text, "PO-Data", vbTextCompare) = 0 Then poDataCol = c
            If StrComp(text, "PO", vbTextCompare) = 0 Then poCol = c
            If StrComp(text, "PO-Qty", vbTextCompare) = 0 Then poQtyCol = c
        Next c
        If innoCol > 0 And supplierCol > 0 And crdCol > 0 And poDataCol > 0 And poCol > 0 And poQtyCol > 0 Then
            headerRow = r
            找修改表头 = True
            Exit Function
        End If
    Next r
End Function

Private Function 找供应商表头(ByVal ws As Worksheet, ByRef headerRow As Long, _
                             ByRef matCol As Long, ByRef supCol As Long, _
                             ByRef dateCol As Long, ByRef poCol As Long, ByRef qtyCol As Long) As Boolean
    Dim r As Long
    Dim c As Long
    Dim lastCol As Long
    Dim text As String
    For r = 1 To 40
        lastCol = ws.Cells(r, ws.Columns.Count).End(xlToLeft).Column
        If lastCol < 1 Then lastCol = 1
        matCol = 0
        supCol = 0
        dateCol = 0
        poCol = 0
        qtyCol = 0
        For c = 1 To lastCol
            text = Trim$(CStr(ws.Cells(r, c).Value))
            If StrComp(text, "物料", vbTextCompare) = 0 Then matCol = c
            If StrComp(text, "供应商名称", vbTextCompare) = 0 Then supCol = c
            If StrComp(text, "凭证日期", vbTextCompare) = 0 Then dateCol = c
            If StrComp(text, "采购凭证", vbTextCompare) = 0 Then poCol = c
            If StrComp(text, "仍要交货(数量)", vbTextCompare) = 0 Then qtyCol = c
        Next c
        If matCol > 0 And supCol > 0 And dateCol > 0 And poCol > 0 And qtyCol > 0 Then
            headerRow = r
            找供应商表头 = True
            Exit Function
        End If
    Next r
End Function

Private Sub 认套(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal innoCol As Long, _
                 ByVal lastRow As Long, ByRef starts() As Long, ByRef ends() As Long, ByRef setCount As Long)
    Dim r As Long
    Dim startRow As Long
    setCount = 0
    ReDim starts(1 To 1)
    ReDim ends(1 To 1)
    r = headerRow + 1
    Do While r <= lastRow
        If 行全空(ws, r) Then
            r = r + 1
        ElseIf Len(Trim$(CStr(ws.Cells(r, innoCol).Value))) = 0 Then
            r = r + 1
        Else
            startRow = r
            ' 连续有料号的行是同一套替代料
            Do While r <= lastRow And Len(Trim$(CStr(ws.Cells(r, innoCol).Value))) > 0
                r = r + 1
            Loop
            ' 后面空料号但还有内容的行仍属本套，直到下一套料号或空行
            Do While r <= lastRow
                If 行全空(ws, r) Then Exit Do
                If Len(Trim$(CStr(ws.Cells(r, innoCol).Value))) > 0 Then Exit Do
                r = r + 1
            Loop
            setCount = setCount + 1
            If setCount > UBound(starts) Then
                ReDim Preserve starts(1 To setCount)
                ReDim Preserve ends(1 To setCount)
            End If
            starts(setCount) = startRow
            ends(setCount) = r - 1
        End If
    Loop
End Sub

Private Function 拆料号(ByVal raw As String) As Variant
    Dim text As String
    text = Replace(raw, vbCr, ",")
    text = Replace(text, vbLf, ",")
    text = Replace(text, "，", ",")
    text = Replace(text, ";", ",")
    text = Replace(text, "；", ",")
    text = Replace(text, "/", ",")
    拆料号 = Split(text, ",")
End Function

Private Sub 记下未匹配(ByRef unmatched As String, ByVal sheetName As String, ByVal key As String)
    Dim item As String
    item = sheetName & ":" & key
    If InStr(1, unmatched, item, vbTextCompare) > 0 Then Exit Sub
    unmatched = unmatched & vbCrLf & item
End Sub

Private Sub 补齐一套(ByVal ws As Worksheet, ByVal startRow As Long, ByRef endRow As Long, _
                     ByVal lastCol As Long, ByVal crdCol As Long)
    Dim rowCount As Long
    Dim need As Long
    Dim insertAt As Long
    Dim r As Long
    Dim newEnd As Long

    rowCount = endRow - startRow + 1
    newEnd = endRow
    If rowCount < 目标行数 Then
        need = 目标行数 - rowCount
        ' 插在 Demand/Balance 之上；不足 2 行时插在套尾之后
        If rowCount >= 2 Then
            insertAt = endRow - 1
        Else
            insertAt = endRow + 1
        End If
        ws.Rows(insertAt).Resize(need).Insert Shift:=xlDown
        newEnd = endRow + need
        For r = insertAt To insertAt + need - 1
            ws.Cells(r, crdCol).Value = "Supply"
        Next r
    End If

    For r = startRow To newEnd - 2
        ws.Cells(r, crdCol).Value = "Supply"
    Next r
    If newEnd - startRow + 1 >= 2 Then
        ws.Cells(newEnd - 1, crdCol).Value = "Demand"
        ws.Cells(newEnd, crdCol).Value = "Balance"
    Else
        ws.Cells(newEnd, crdCol).Value = "Supply"
    End If
    endRow = newEnd
    补套边框 ws, startRow, newEnd, lastCol
End Sub

Private Sub 补套边框(ByVal ws As Worksheet, ByVal startRow As Long, ByVal endRow As Long, ByVal lastCol As Long)
    With ws.Range(ws.Cells(startRow, 1), ws.Cells(startRow, lastCol))
        .Borders(xlEdgeTop).LineStyle = xlContinuous
        .Borders(xlEdgeTop).Weight = xlThin
    End With
    With ws.Range(ws.Cells(endRow, 1), ws.Cells(endRow, lastCol))
        .Borders(xlEdgeBottom).LineStyle = xlContinuous
        .Borders(xlEdgeBottom).Weight = xlThin
    End With
End Sub

Private Sub 回填一套采购(ByVal ws As Worksheet, ByVal startRow As Long, ByRef endRow As Long, _
                         ByVal innoCol As Long, ByVal supplierCol As Long, ByVal crdCol As Long, _
                         ByVal poDataCol As Long, ByVal poCol As Long, ByVal poQtyCol As Long, _
                         ByVal supplierSheet As Worksheet, ByRef unmatched As String)
    Dim keys As Object
    Dim names As Collection
    Dim dates As Object
    Dim pos As Object
    Dim qtys As Object
    Dim headerRow As Long
    Dim matCol As Long
    Dim supCol As Long
    Dim dateCol As Long
    Dim srcPoCol As Long
    Dim qtyCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim i As Long
    Dim raw As String
    Dim parts As Variant
    Dim key As Variant
    Dim mat As String
    Dim supName As String
    Dim supplyCount As Long
    Dim need As Long
    Dim insertAt As Long
    Dim newEnd As Long

    Set keys = CreateObject("Scripting.Dictionary")
    keys.CompareMode = 1
    For r = startRow To endRow
        raw = Trim$(CStr(ws.Cells(r, innoCol).Value))
        If Len(raw) = 0 Then GoTo NextInno
        parts = 拆料号(raw)
        For i = LBound(parts) To UBound(parts)
            key = Trim$(CStr(parts(i)))
            If Len(key) > 0 And Not keys.Exists(key) Then keys.Add key, True
        Next i
NextInno:
    Next r

    Set names = New Collection
    Set dates = CreateObject("Scripting.Dictionary")
    Set pos = CreateObject("Scripting.Dictionary")
    Set qtys = CreateObject("Scripting.Dictionary")
    dates.CompareMode = 1
    pos.CompareMode = 1
    qtys.CompareMode = 1

    If 找供应商表头(supplierSheet, headerRow, matCol, supCol, dateCol, srcPoCol, qtyCol) Then
        lastRow = supplierSheet.Cells(supplierSheet.Rows.Count, matCol).End(xlUp).Row
        For r = headerRow + 1 To lastRow
            mat = Trim$(CStr(supplierSheet.Cells(r, matCol).Value))
            If Len(mat) = 0 Then GoTo NextSrc
            If Not keys.Exists(mat) Then GoTo NextSrc
            If keys.Exists(mat) Then keys(mat) = "hit"
            supName = Trim$(CStr(supplierSheet.Cells(r, supCol).Value))
            If Len(supName) = 0 Then GoTo NextSrc
            If Not dates.Exists(supName) Then
                names.Add supName
                dates.Add supName, 日期文本(supplierSheet.Cells(r, dateCol).Value)
                pos.Add supName, Trim$(CStr(supplierSheet.Cells(r, srcPoCol).Value))
                qtys.Add supName, 数量值(supplierSheet.Cells(r, qtyCol).Value)
            Else
                dates(supName) = CStr(dates(supName)) & "&" & 日期文本(supplierSheet.Cells(r, dateCol).Value)
                pos(supName) = CStr(pos(supName)) & "&" & Trim$(CStr(supplierSheet.Cells(r, srcPoCol).Value))
                qtys(supName) = CDbl(qtys(supName)) + 数量值(supplierSheet.Cells(r, qtyCol).Value)
            End If
NextSrc:
        Next r
    End If

    For Each key In keys.Keys
        If CStr(keys(key)) <> "hit" Then 记下未匹配 unmatched, ws.Name, CStr(key)
    Next key

    supplyCount = names.Count
    newEnd = endRow
    ' 第一步至少留 4 行 Supply；供应商超过当前 Supply 行数时再往 Demand 上插
    If supplyCount > (endRow - startRow - 1) Then
        need = supplyCount - (endRow - startRow - 1)
        insertAt = endRow - 1
        ws.Rows(insertAt).Resize(need).Insert Shift:=xlDown
        newEnd = endRow + need
    End If

    按原供应商回填 ws, startRow, newEnd, supplierCol, crdCol, poDataCol, poCol, poQtyCol, _
                   names, dates, pos, qtys

    endRow = newEnd
End Sub

' 先看原先 Supplier：有内容则匹配。匹配上了则不动；匹配不上则覆盖。
' 剩余未匹配的供应商沿顺写下去。PO-Data、PO、PO-Qty 仍覆盖。
Private Sub 按原供应商回填(ByVal ws As Worksheet, ByVal startRow As Long, ByVal newEnd As Long, _
                           ByVal supplierCol As Long, ByVal crdCol As Long, _
                           ByVal poDataCol As Long, ByVal poCol As Long, ByVal poQtyCol As Long, _
                           ByVal names As Collection, ByVal dates As Object, _
                           ByVal pos As Object, ByVal qtys As Object)
    Dim supplyRows As Long
    Dim orig() As String
    Dim assigned() As String
    Dim matched() As Boolean
    Dim used As Object
    Dim i As Long
    Dim n As Long
    Dim r As Long
    Dim origName As String
    Dim supName As String

    supplyRows = newEnd - startRow - 1
    If supplyRows < 1 Then
        ws.Cells(newEnd - 1, crdCol).Value = "Demand"
        ws.Cells(newEnd, crdCol).Value = "Balance"
        Exit Sub
    End If

    ReDim orig(1 To supplyRows)
    ReDim assigned(1 To supplyRows)
    ReDim matched(1 To supplyRows)
    For i = 1 To supplyRows
        orig(i) = Trim$(CStr(ws.Cells(startRow + i - 1, supplierCol).Value))
        assigned(i) = ""
        matched(i) = False
    Next i

    Set used = CreateObject("Scripting.Dictionary")
    used.CompareMode = 1

    ' 原先有内容的先匹配。同一家只能占用一行，下面再出现同名按匹配不上。
    For i = 1 To supplyRows
        origName = orig(i)
        If Len(origName) = 0 Then GoTo NextMatch
        For n = 1 To names.Count
            supName = CStr(names(n))
            If used.Exists(supName) Then GoTo NextName
            If StrComp(origName, Trim$(supName), vbTextCompare) = 0 Then
                matched(i) = True
                assigned(i) = supName
                used.Add supName, True
                Exit For
            End If
NextName:
        Next n
NextMatch:
    Next i

    ' 剩余未匹配供应商按原顺序，沿顺写到空行或匹配不上的行。已匹配的行跳过。
    For n = 1 To names.Count
        supName = CStr(names(n))
        If used.Exists(supName) Then GoTo NextRemain
        For i = 1 To supplyRows
            If matched(i) Then GoTo NextSlot
            If Len(assigned(i)) > 0 Then GoTo NextSlot
            assigned(i) = supName
            used.Add supName, True
            ws.Cells(startRow + i - 1, supplierCol).Value = supName
            Exit For
NextSlot:
        Next i
NextRemain:
    Next n

    For i = 1 To supplyRows
        r = startRow + i - 1
        ws.Cells(r, crdCol).Value = "Supply"
        If Len(assigned(i)) > 0 Then
            写采购三列 ws, r, poDataCol, poCol, poQtyCol, CStr(dates(assigned(i))), _
                       CStr(pos(assigned(i))), CDbl(qtys(assigned(i)))
        Else
            ' 没有对应供应商：Supplier 保持原样，这三列清空。
            ws.Cells(r, poDataCol).Value = ""
            ws.Cells(r, poCol).Value = ""
            ws.Cells(r, poQtyCol).Value = ""
        End If
    Next i
    ws.Cells(newEnd - 1, crdCol).Value = "Demand"
    ws.Cells(newEnd, crdCol).Value = "Balance"
End Sub

Private Sub 写采购三列(ByVal ws As Worksheet, ByVal r As Long, _
                       ByVal poDataCol As Long, ByVal poCol As Long, ByVal poQtyCol As Long, _
                       ByVal dateText As String, ByVal poText As String, ByVal qty As Double)
    ws.Cells(r, poDataCol).NumberFormat = "@"
    ws.Cells(r, poDataCol).Value = dateText
    ws.Cells(r, poCol).Value = poText
    ws.Cells(r, poQtyCol).Value = qty
End Sub

Private Function 日期文本(ByVal v As Variant) As String
    Dim d As Date
    If IsEmpty(v) Then Exit Function
    If VarType(v) = vbDate Then
        d = CDate(v)
        日期文本 = Year(d) & "/" & Month(d) & "/" & Day(d)
        Exit Function
    End If
    If IsNumeric(v) Then
        If CDbl(v) >= 1 Then
            d = CDate(CDbl(v))
            日期文本 = Year(d) & "/" & Month(d) & "/" & Day(d)
            Exit Function
        End If
    End If
    If Len(Trim$(CStr(v))) = 0 Then Exit Function
    If IsDate(v) Then
        d = CDate(v)
        日期文本 = Year(d) & "/" & Month(d) & "/" & Day(d)
        Exit Function
    End If
    日期文本 = Trim$(CStr(v))
End Function

Private Function 数量值(ByVal v As Variant) As Double
    Dim text As String
    If IsEmpty(v) Then Exit Function
    text = Replace(Trim$(CStr(v)), ",", "")
    If Len(text) = 0 Then Exit Function
    If IsNumeric(text) Then 数量值 = CDbl(text)
End Function

Private Function 最后数据行(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal innoCol As Long) As Long
    Dim lastRow As Long
    Dim r As Long
    lastRow = ws.UsedRange.Row + ws.UsedRange.Rows.Count - 1
    If lastRow < headerRow Then lastRow = headerRow
    For r = lastRow To headerRow + 1 Step -1
        If Not 行全空(ws, r) Then
            最后数据行 = r
            Exit Function
        End If
    Next r
    最后数据行 = headerRow
End Function

Private Function 最后用到列(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim lastCol As Long
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then lastCol = 1
    最后用到列 = lastCol
End Function

Private Function 行全空(ByVal ws As Worksheet, ByVal r As Long) As Boolean
    Dim lastCol As Long
    lastCol = ws.Cells(r, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then
        行全空 = True
        Exit Function
    End If
    行全空 = (Application.CountA(ws.Range(ws.Cells(r, 1), ws.Cells(r, lastCol))) = 0)
End Function

Private Function 宏版本可用(ByVal 标题 As String) As Boolean
    Dim stamped As String
    Dim packId As String
    Dim rev As String
    packId = "suitePad"
    stamped = 读名称("MiRev_suitePad")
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
    ' 换上最新宏之后，由新宏接着跑套表补行。连不上最新宏就继续用本次宏。
    If 下载并换宏("套表补行", rev) Then Exit Function
    If 读名称("MiSuiteUpdating") = "1" Then Exit Function
    宏版本可用 = True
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

Private Sub 写名称(ByVal name As String, ByVal value As String)
    On Error Resume Next
    ThisWorkbook.Names(name).Delete
    Err.Clear
    ThisWorkbook.Names.Add name, "=""" & Replace$(value, """", """""") & """"
    Err.Clear
End Sub

Private Sub 删名称(ByVal name As String)
    On Error Resume Next
    ThisWorkbook.Names(name).Delete
    Err.Clear
End Sub

' 正在换模块时先结束。换完后由新模块继续套表补行。
Private Function 下载并换宏(ByVal 继续 As String, ByVal rev As String) As Boolean
    Dim http As Object
    Dim body As String
    Dim p As Long
    Dim first As String
    Dim headerRev As String
    Dim path As String
    Dim failNo As Long
    Dim failText As String
    Dim comp As Object
    On Error GoTo Fail
    If 读名称("MiSuiteUpdating") = "1" Then
        If Len(读名称("MiSuiteFile")) > 0 Then
            MsgBox "宏正在更新，请等几秒后再点。", vbInformation, 宏名称
            Exit Function
        End If
        On Error Resume Next
        Set comp = ThisWorkbook.VBProject.VBComponents("MiSuitePadNew")
        On Error GoTo Fail
        If Not comp Is Nothing Then
            MsgBox "宏正在更新，请等几秒后再点。", vbInformation, 宏名称
            Exit Function
        End If
        写名称 "MiSuiteUpdating", "0"
    End If
    Set http = CreateObject("MSXML2.XMLHTTP")
    http.Open "GET", 接口根() & "/macro-inject/source?packId=suitePad", False
    http.setRequestHeader "Accept", "text/plain"
    Application.StatusBar = "宏版本不同，正在换成最新宏，换完才继续"
    http.send
    If Err.Number <> 0 Then GoTo Fail
    If http.Status <> 200 Then
        Application.StatusBar = False
        Exit Function
    End If
    body = CStr(http.responseText)
    If Left$(body, 1) = ChrW(&HFEFF) Then body = Mid$(body, 2)
    If InStr(1, body, "Sub 套表补行") = 0 Or InStr(1, body, "Sub 回填一套采购") = 0 Then
        Application.StatusBar = False
        Exit Function
    End If
    headerRev = ""
    On Error Resume Next
    headerRev = Trim$(CStr(http.getResponseHeader("X-Macro-Rev")))
    On Error GoTo Fail
    If Len(headerRev) > 0 Then rev = headerRev
    body = Replace(body, vbCrLf, vbLf)
    p = InStr(body, vbLf)
    If p > 1 Then
        first = Left$(body, p - 1)
        If InStr(1, first, "Attribute VB_Name") > 0 Then body = Mid$(body, p + 1)
    End If
    path = 写宏文件(body)
    If Len(path) = 0 Then GoTo Fail
    写名称 "MiSuiteFile", path
    写名称 "MiSuiteRevPending", rev
    写名称 "MiSuiteAfter", 继续
    写名称 "MiSuiteUpdating", "1"
    Application.OnTime Now + TimeSerial(0, 0, 1), "MiSuitePad.从文件装上宏"
    下载并换宏 = True
    Exit Function
Fail:
    failNo = Err.Number
    failText = Err.Description
    写名称 "MiSuiteUpdating", "0"
    Application.StatusBar = False
End Function

Private Function 写宏文件(ByVal body As String) As String
    Dim folder As String
    Dim path As String
    Dim stm As Object
    folder = Environ$("TEMP")
    If Len(folder) = 0 Then folder = Environ$("TMP")
    If Len(folder) = 0 Then Exit Function
    path = folder & "\mi-suite-pad-" & Format$(Now, "yyyymmddhhnnss") & ".bas"
    body = Replace(body, vbCrLf, vbLf)
    body = Replace(body, vbLf, vbCrLf)
    If InStr(1, Left$(body, 40), "Attribute VB_Name") = 0 Then
        body = "Attribute VB_Name = ""MiSuitePadNew""" & vbCrLf & body
    Else
        body = "Attribute VB_Name = ""MiSuitePadNew""" & vbCrLf & Mid$(body, InStr(body, vbCrLf) + 2)
    End If
    ' Excel 导入认系统 ANSI。写成 Unicode 会把中文拆坏。
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 2
    stm.Charset = "gbk"
    stm.Open
    stm.WriteText body
    stm.SaveToFile path, 2
    stm.Close
    写宏文件 = path
End Function

' 上一次宏结束后才能导入。宏列表里不显示。
Public Sub 从文件装上宏(Optional ByVal 占位 As Byte)
    Dim path As String
    Dim proj As Object
    Dim failNo As Long
    Dim failText As String
    On Error GoTo Fail
    path = 读名称("MiSuiteFile")
    If Len(path) = 0 Then
        写名称 "MiSuiteUpdating", "0"
        Exit Sub
    End If
    Set proj = ThisWorkbook.VBProject
    On Error Resume Next
    proj.VBComponents.Remove proj.VBComponents("MiSuitePadNew")
    Err.Clear
    On Error GoTo Fail
    Application.StatusBar = "正在装上新宏，装完才继续"
    proj.VBComponents.Import path
    On Error Resume Next
    Kill path
    On Error GoTo Fail
    删名称 "MiSuiteFile"
    Application.OnTime Now + TimeSerial(0, 0, 1), "MiSuitePadNew.完成更新宏"
    Exit Sub
Fail:
    failNo = Err.Number
    failText = Err.Description
    On Error Resume Next
    If Len(path) > 0 Then Kill path
    On Error GoTo 0
    删名称 "MiSuiteFile"
    写名称 "MiSuiteUpdating", "0"
    Application.StatusBar = False
    If Len(failText) = 0 Then failText = "错误号 " & CStr(failNo)
    MsgBox "自动换宏失败：" & failText, vbExclamation, 宏名称
End Sub

Public Sub 完成更新宏(Optional ByVal 占位 As Byte)
    Dim proj As Object
    Dim oldComp As Object
    Dim newComp As Object
    Dim pending As String
    Dim afterName As String
    Dim failNo As Long
    Dim failText As String
    On Error GoTo Fail
    Application.StatusBar = "正在换上新宏"
    Set proj = ThisWorkbook.VBProject
    On Error Resume Next
    Set newComp = proj.VBComponents("MiSuitePadNew")
    Set oldComp = proj.VBComponents("MiSuitePad")
    On Error GoTo Fail
    If newComp Is Nothing Then
        写名称 "MiSuiteUpdating", "0"
        Exit Sub
    End If
    If Not oldComp Is Nothing Then
        proj.VBComponents.Remove oldComp
    End If
    newComp.name = "MiSuitePad"
    pending = 读名称("MiSuiteRevPending")
    If Len(pending) > 0 Then
        写名称 "MiRev_suitePad", pending
        If StrComp(读名称("MiMacroPack"), "suitePad", vbTextCompare) = 0 Then
            写名称 "MiMacroRev", pending
        End If
    End If
    删名称 "MiSuiteRevPending"
    afterName = 读名称("MiSuiteAfter")
    删名称 "MiSuiteAfter"
    写名称 "MiSuiteUpdating", "0"
    Application.StatusBar = False
    If Len(afterName) > 0 Then
        Application.OnTime Now + TimeSerial(0, 0, 1), "MiSuitePad." & afterName
    Else
        MsgBox "宏已更新到最新。", vbInformation, 宏名称
    End If
    Exit Sub
Fail:
    failNo = Err.Number
    failText = Err.Description
    写名称 "MiSuiteUpdating", "0"
    Application.StatusBar = False
    If Len(failText) = 0 Then failText = "错误号 " & CStr(failNo)
    MsgBox "替换模块失败：" & failText, vbExclamation, 宏名称
End Sub
