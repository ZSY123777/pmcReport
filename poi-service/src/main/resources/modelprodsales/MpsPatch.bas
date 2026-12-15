Option Explicit

' 由 MpsRefresh 在核对出版本差异后调用。只改 MpsRefresh 里点名的过程，不导入整份模块。
Public Sub 应用局部更新(Optional ByVal 占位 As Byte)
    Dim wb As Workbook
    Dim path As String
    Dim text As String
    Dim afterName As String
    Dim pending As String
    Dim cm As Object
    Dim failText As String
    On Error GoTo Fail
    Set wb = 找到书()
    If wb Is Nothing Then GoTo Fail
    path = 读名称(wb, "MpsMacroFile")
    pending = 读名称(wb, "MpsMacroRevPending")
    afterName = 读名称(wb, "MpsMacroAfter")
    Application.DisplayStatusBar = True
    Application.StatusBar = "正在换上改过的宏"
    DoEvents
    text = 读Utf8(path)
    If Len(text) = 0 Then
        failText = "没有补丁内容"
        GoTo Fail
    End If
    Set cm = wb.VBProject.VBComponents("MpsRefresh").CodeModule
    套用 cm, text
    If Len(pending) > 0 Then 写名称 wb, "MpsMacroRev", pending
    删名称 wb, "MpsMacroRevPending"
    删名称 wb, "MpsMacroFile"
    删名称 wb, "MpsMacroAfter"
    写名称 wb, "MpsMacroPatch", "0"
    写名称 wb, "MpsMacroUpdating", "0"
    On Error Resume Next
    If Len(path) > 0 Then Kill path
    On Error GoTo 0
    Application.StatusBar = False
    If Len(afterName) > 0 Then
        Application.OnTime Now + TimeSerial(0, 0, 1), "MpsRefresh." & afterName
    Else
        MsgBox "宏已更新到最新。", vbInformation, "更新宏"
    End If
    Exit Sub
Fail:
    If Len(failText) = 0 Then failText = Err.Description
    On Error Resume Next
    If Not wb Is Nothing Then
        写名称 wb, "MpsMacroUpdating", "0"
        写名称 wb, "MpsMacroPatch", "0"
    End If
    Application.StatusBar = False
    If Len(failText) = 0 Then failText = "换上改过的宏失败"
    MsgBox failText, vbExclamation, "更新宏"
End Sub

Private Sub 套用(ByVal cm As Object, ByVal text As String)
    Dim lines() As String
    Dim i As Long
    Dim n As Long
    Dim kind As String
    Dim body As String
    Dim header As String
    Dim hasHeader As Boolean
    Dim starts() As Long
    Dim counts() As Long
    Dim bodies() As String
    Dim ops As Long
    Dim startLine As Long
    Dim count As Long
    Dim j As Long
    Dim tmpS As Long
    Dim tmpC As Long
    Dim tmpB As String
    Dim procName As String
    text = Replace(Replace(text, vbCrLf, vbLf), vbCr, vbLf)
    lines = Split(text, vbLf)
    n = UBound(lines)
    ReDim starts(0 To n)
    ReDim counts(0 To n)
    ReDim bodies(0 To n)
    i = 0
    Do While i <= n
        If lines(i) = "@@@HEADER" Then
            i = i + 1
            header = ""
            Do While i <= n
                If lines(i) = "@@@END" Then Exit Do
                If Len(header) > 0 Then header = header & vbLf
                header = header & lines(i)
                i = i + 1
            Loop
            hasHeader = True
        End If
        i = i + 1
    Loop
    If hasHeader Then 换模块头 cm, header
    i = 0
    Do While i <= n
        If Left$(lines(i), 7) = "@@@DEL " Then
            If 找过程(cm, Trim$(Mid$(lines(i), 8)), startLine, count) Then
                starts(ops) = startLine
                counts(ops) = count
                bodies(ops) = ""
                ops = ops + 1
            End If
        ElseIf Left$(lines(i), 8) = "@@@PROC " Then
            procName = Trim$(Mid$(lines(i), 9))
            i = i + 1
            body = ""
            Do While i <= n
                If lines(i) = "@@@END" Then Exit Do
                If Len(body) > 0 Then body = body & vbLf
                body = body & lines(i)
                i = i + 1
            Loop
            If 找过程(cm, procName, startLine, count) Then
                starts(ops) = startLine
                counts(ops) = count
                bodies(ops) = body
                ops = ops + 1
            ElseIf Len(body) > 0 Then
                cm.InsertLines cm.CountOfLines + 1, Replace(body, vbLf, vbCrLf)
            End If
        End If
        i = i + 1
    Loop
    For i = 0 To ops - 2
        For j = i + 1 To ops - 1
            If starts(j) > starts(i) Then
                tmpS = starts(i): starts(i) = starts(j): starts(j) = tmpS
                tmpC = counts(i): counts(i) = counts(j): counts(j) = tmpC
                tmpB = bodies(i): bodies(i) = bodies(j): bodies(j) = tmpB
            End If
        Next j
    Next i
    For i = 0 To ops - 1
        If counts(i) > 0 Then cm.DeleteLines starts(i), counts(i)
        If Len(bodies(i)) > 0 Then cm.InsertLines starts(i), Replace(bodies(i), vbLf, vbCrLf)
    Next i
End Sub

Private Sub 换模块头(ByVal cm As Object, ByVal body As String)
    Dim all As String
    Dim lines() As String
    Dim i As Long
    Dim first As Long
    If cm.CountOfLines < 1 Then
        If Len(body) > 0 Then cm.InsertLines 1, Replace(body, vbLf, vbCrLf)
        Exit Sub
    End If
    all = Replace(Replace(cm.Lines(1, cm.CountOfLines), vbCrLf, vbLf), vbCr, vbLf)
    lines = Split(all, vbLf)
    first = 0
    For i = 0 To UBound(lines)
        If Len(过程名(CStr(lines(i)))) > 0 Then
            first = i + 1
            Exit For
        End If
    Next i
    If first > 1 Then cm.DeleteLines 1, first - 1
    If Len(body) > 0 Then cm.InsertLines 1, Replace(body, vbLf, vbCrLf)
End Sub

Private Function 找过程(ByVal cm As Object, ByVal name As String, ByRef startLine As Long, ByRef count As Long) As Boolean
    Dim all As String
    Dim lines() As String
    Dim i As Long
    Dim j As Long
    Dim kind As String
    startLine = 0
    count = 0
    If Len(name) = 0 Or cm.CountOfLines < 1 Then Exit Function
    all = Replace(Replace(cm.Lines(1, cm.CountOfLines), vbCrLf, vbLf), vbCr, vbLf)
    lines = Split(all, vbLf)
    For i = 0 To UBound(lines)
        If 过程名(CStr(lines(i))) = name Then
            kind = 结束种类(CStr(lines(i)))
            For j = i To UBound(lines)
                If Trim$(CStr(lines(j))) = "End " & kind Then
                    startLine = i + 1
                    count = j - i + 1
                    找过程 = True
                    Exit Function
                End If
            Next j
        End If
    Next i
End Function

Private Function 过程名(ByVal line As String) As String
    Dim t As String
    t = Trim$(line)
    If Len(t) = 0 Then Exit Function
    If Left$(t, 1) = "'" Then Exit Function
    t = 去掉前缀(t, "Public ")
    t = 去掉前缀(t, "Private ")
    t = 去掉前缀(t, "Friend ")
    t = 去掉前缀(t, "Static ")
    If Left$(t, 4) = "Sub " Then
        过程名 = 取过程名(Mid$(t, 5))
    ElseIf Left$(t, 9) = "Function " Then
        过程名 = 取过程名(Mid$(t, 10))
    ElseIf Left$(t, 13) = "Property Get " Or Left$(t, 13) = "Property Let " Or Left$(t, 13) = "Property Set " Then
        过程名 = 取过程名(Mid$(t, 14))
    End If
End Function

Private Function 去掉前缀(ByVal text As String, ByVal prefix As String) As String
    If Left$(text, Len(prefix)) = prefix Then
        去掉前缀 = Trim$(Mid$(text, Len(prefix) + 1))
    Else
        去掉前缀 = text
    End If
End Function

Private Function 取过程名(ByVal rest As String) As String
    Dim p As Long
    Dim cut As Long
    rest = Trim$(rest)
    cut = Len(rest) + 1
    p = InStr(rest, "(")
    If p > 0 Then cut = p
    p = InStr(rest, " ")
    If p > 0 And p < cut Then cut = p
    If cut <= 1 Then Exit Function
    取过程名 = Left$(rest, cut - 1)
End Function

Private Function 结束种类(ByVal line As String) As String
    Dim t As String
    t = Trim$(line)
    t = 去掉前缀(t, "Public ")
    t = 去掉前缀(t, "Private ")
    t = 去掉前缀(t, "Friend ")
    t = 去掉前缀(t, "Static ")
    If Left$(t, 9) = "Function " Then
        结束种类 = "Function"
    ElseIf Left$(t, 9) = "Property " Then
        结束种类 = "Property"
    Else
        结束种类 = "Sub"
    End If
End Function

Private Function 找到书() As Workbook
    Dim wb As Workbook
    Dim raw As String
    On Error Resume Next
    If Not ActiveWorkbook Is Nothing Then
        raw = ActiveWorkbook.Names("MpsMacroFile").RefersTo
        If Err.Number = 0 And Len(raw) > 0 Then
            Set 找到书 = ActiveWorkbook
            Exit Function
        End If
    End If
    For Each wb In Application.Workbooks
        Err.Clear
        raw = ""
        raw = wb.Names("MpsMacroFile").RefersTo
        If Err.Number = 0 And Len(raw) > 0 Then
            Set 找到书 = wb
            Exit Function
        End If
    Next wb
    Set 找到书 = ActiveWorkbook
End Function

Private Function 读名称(ByVal wb As Workbook, ByVal name As String) As String
    Dim raw As String
    On Error Resume Next
    raw = wb.Names(name).RefersTo
    raw = Trim$(raw)
    If Left$(raw, 1) = "=" Then raw = Mid$(raw, 2)
    If Len(raw) >= 2 Then
        If Left$(raw, 1) = """" And Right$(raw, 1) = """" Then raw = Mid$(raw, 2, Len(raw) - 2)
    End If
    读名称 = Replace$(Trim$(raw), """""", """")
End Function

Private Sub 写名称(ByVal wb As Workbook, ByVal name As String, ByVal value As String)
    On Error Resume Next
    wb.Names(name).Delete
    Err.Clear
    wb.Names.Add name, "=""" & Replace$(value, """", """""") & """"
    Err.Clear
End Sub

Private Sub 删名称(ByVal wb As Workbook, ByVal name As String)
    On Error Resume Next
    wb.Names(name).Delete
    Err.Clear
End Sub

Private Function 读Utf8(ByVal path As String) As String
    Dim stm As Object
    On Error Resume Next
    If Len(path) = 0 Then Exit Function
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 2
    stm.Charset = "utf-8"
    stm.Open
    stm.LoadFromFile path
    读Utf8 = stm.ReadText
    stm.Close
End Function
