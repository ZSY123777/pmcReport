Attribute VB_Name = "MpsSix"
Option Explicit
' 五个可执行宏，和「按映射排序整组数据」「生成汇总」放在同一份注入宏里。
' 排序仍在 MpsMacroStandalone，不在这里再写一份，避免删行把项目引用弄成 #REF!。
' 模块级常量必须放在所有过程之前，否则 VBA 会把它们当成未定义变量。

Private Const ParamConfig As String = _
    "1000|量产|0.975|0.91|0.57;1000|RD|0.98|0.88|0.57;1000|智禾|0.975|0.91|0.57;" & _
    "2000|量产|0.985|0.93|0.57;2000|RD|0.985|0.93|0.57;2000|智禾|0.985|0.93|0.57;" & _
    "5000|量产|0.985|0.93|0.57;5000|RD|0.985|0.90|0.57;5000|智禾|0.985|0.92|0.57;" & _
    "5001|量产|0.985|0.92|0.57;5001|RD|1.00|1.00|0.57;5001|智禾|1.00|1.001|0.57;" & _
    "6000|量产|1.00|1.00|0.57;6000|RD|1.00|1.00|0.57;6000|智禾|1.00|1.00|0.57;" & _
    "HA|量产|0.975|0.91|0.57;HA|RD|0.975|0.91|0.57;HA|智禾|1.00|1.00|0.57"
Private Const SUMMARY_SHEET As String = "集团汇总"
Private Const FIRST_ROW As Long = 36
Private Const COL_CATEGORY As Long = 19
Private Const COL_FIRST_MONTH As Long = 20
Private Const COL_LAST_MONTH As Long = 43
Private Const COL_TOTAL As Long = 44
Private Const COL_REMARK As Long = 45
Private Const COL_LAST As Long = 141
Private Const MERGE_LAST_COL As Long = 17
Private Const CAT_FORECAST As String = "销售预测"
Private Const 修复上方汇总区 As Boolean = False

Public Sub MpsRunGroupRollup(ByVal control As Object)
    汇总分厂数据到集团汇总
End Sub

Public Sub MpsRunRepairFormula(ByVal control As Object)
    自动写入汇总与返修公式
End Sub

Public Sub MpsRunFillAK(ByVal control As Object)
    填充各分厂区A到K列
End Sub

Public Sub MpsRunMerge(ByVal control As Object)
    批量合并单元格
End Sub

Public Sub MpsRunFormat(ByVal control As Object)
    批量统一表格格式
End Sub

Public Sub 自动写入汇总与返修公式()
    Dim ws As Worksheet
    Dim ans As VbMsgBoxResult
    Dim 默认表名 As String
    Dim 表名列表 As String
    Dim 表数组() As String
    Dim i As Long
    Dim 单表名 As String
    Dim 成功列表 As String
    Dim dictParam As Object

    默认表名 = "集团汇总,1000,2000,5000,5001,6000,HA"
    ans = MsgBox("当前即将处理的表格：" & vbCrLf & Replace(默认表名, ",", "、") & vbCrLf & vbCrLf & _
                 "是否要修改或增减处理的表格？", vbYesNo + vbQuestion, "写入公式")
    If ans = vbYes Then
        表名列表 = InputBox("请输入需要处理的工作表名称（请用英文逗号分隔）：", "维护表名称", 默认表名)
        If Trim(表名列表) = "" Then
            MsgBox "未输入表名，已取消操作。", vbExclamation
            Exit Sub
        End If
    Else
        表名列表 = 默认表名
    End If
    表名列表 = Replace(表名列表, "，", ",")
    表数组 = Split(表名列表, ",")
    Set dictParam = 解析参数配置()

    Application.ScreenUpdating = False
    Application.Calculation = xlCalculationManual
    Application.DisplayAlerts = False
    For i = LBound(表数组) To UBound(表数组)
        单表名 = Trim(表数组(i))
        If 单表名 <> "" Then
            Set ws = Nothing
            On Error Resume Next
            Set ws = ThisWorkbook.Sheets(单表名)
            On Error GoTo 0
            If Not ws Is Nothing Then
                写入单表公式 ws, dictParam
                成功列表 = 成功列表 & "【" & 单表名 & "】公式写入完成" & vbCrLf
            Else
                成功列表 = 成功列表 & "【" & 单表名 & "】表不存在，跳过" & vbCrLf
            End If
        End If
    Next i
    Application.Calculation = xlCalculationAutomatic
    Application.ScreenUpdating = True
    Application.DisplayAlerts = True
    MsgBox "公式写入完毕！" & vbCrLf & vbCrLf & 成功列表, vbInformation, "处理完成"
End Sub

Private Sub 写入单表公式(ws As Worksheet, dictParam As Object)
    Dim lastR As Long, r As Long, c As Long
    Dim rngFind As Range
    Dim sumEndRow As Long
    Dim colLetter As String, prevColLetter As String
    Dim isGroupSummary As Boolean
    Dim paramStr As String, params() As String
    Dim p拆解 As String, p返修 As String, p良率 As String
    Dim deptName As String
    Dim keyName As String
    Dim dictBottleneck As Object
    Dim rb As Long

    Set rngFind = ws.Cells.Find(What:="*", After:=ws.Cells(1, 1), LookIn:=xlFormulas, _
                                SearchOrder:=xlByRows, SearchDirection:=xlPrevious)
    If rngFind Is Nothing Then Exit Sub
    lastR = rngFind.Row
    If lastR < 36 Then Exit Sub
    isGroupSummary = (ws.Name = "集团汇总")

    sumEndRow = lastR
    For r = 36 To lastR
        If InStr(ws.Cells(r, 8).Value, "返修") > 0 Then
            sumEndRow = r - 1
            Exit For
        End If
    Next r

    For r = 8 To 33
        If Trim(ws.Cells(r, 19).Value & "") <> "" Then
            ws.Range(ws.Cells(r, 20), ws.Cells(r, 43)).UnMerge
            ws.Range(ws.Cells(r, 20), ws.Cells(r, 43)).ClearContents
            For c = 20 To 43
                colLetter = Split(ws.Cells(1, c).Address(True, False), "$")(0)
                ws.Cells(r, c).Formula = "=SUMIFS(" & colLetter & "$36:" & colLetter & "$" & lastR & _
                                         ",$S$36:$S$" & lastR & ",$S" & r & _
                                         ",$A$36:$A$" & lastR & ",$A" & r & ")"
            Next c
        End If
    Next r

    If Not isGroupSummary Then
        Set dictBottleneck = CreateObject("Scripting.Dictionary")
        For r = sumEndRow + 1 To lastR
            If InStr(ws.Cells(r, 19).Value, "瓶颈投产-物料") > 0 Then
                deptName = Trim(ws.Cells(r, 1).Text)
                keyName = ws.Name & "|" & deptName
                If dictParam.Exists(keyName) Then
                    paramStr = dictParam(keyName)
                    params = Split(paramStr, ",")
                    p拆解 = params(0)
                    p返修 = params(1)
                    p良率 = params(2)
                Else
                    p拆解 = "0.975"
                    p返修 = "0.91"
                    p良率 = "0.57"
                End If
                dictBottleneck(deptName) = r
                ws.Range(ws.Cells(r, 20), ws.Cells(r, 43)).UnMerge
                ws.Range(ws.Cells(r, 20), ws.Cells(r, 43)).ClearContents
                For c = 20 To 43
                    colLetter = Split(ws.Cells(1, c).Address(True, False), "$")(0)
                    ws.Cells(r, c).Formula = "=SUMIFS(" & colLetter & "$36:" & colLetter & "$" & sumEndRow & _
                                             ",$S$36:$S$" & sumEndRow & ",$S" & r & _
                                             ",$A$36:$A$" & sumEndRow & ",$A" & r & _
                                             ")*(1-" & p拆解 & "*" & p返修 & ")"
                Next c
            End If
        Next r

        For r = sumEndRow + 1 To lastR
            If InStr(ws.Cells(r, 19).Value, "模块产出") > 0 Then
                deptName = Trim(ws.Cells(r, 1).Text)
                keyName = ws.Name & "|" & deptName
                If dictParam.Exists(keyName) Then
                    paramStr = dictParam(keyName)
                    params = Split(paramStr, ",")
                    p良率 = params(2)
                Else
                    p良率 = "0.57"
                End If
                ws.Range(ws.Cells(r, 20), ws.Cells(r, 43)).UnMerge
                ws.Range(ws.Cells(r, 20), ws.Cells(r, 43)).ClearContents
                If dictBottleneck.Exists(deptName) Then
                    rb = dictBottleneck(deptName)
                    For c = 21 To 43
                        prevColLetter = Split(ws.Cells(1, c - 1).Address(True, False), "$")(0)
                        ws.Cells(r, c).Formula = "=" & prevColLetter & rb & "*" & p良率
                    Next c
                End If
                ws.Cells(r, 20).Value = ""
            End If
        Next r
    End If
End Sub

Private Function 解析参数配置() As Object
    Dim dict As Object
    Dim items() As String, parts() As String
    Dim i As Long
    Dim key As String, valStr As String
    Set dict = CreateObject("Scripting.Dictionary")
    items = Split(ParamConfig, ";")
    For i = LBound(items) To UBound(items)
        If Trim(items(i)) <> "" Then
            parts = Split(items(i), "|")
            If UBound(parts) >= 4 Then
                key = Trim(parts(0)) & "|" & Trim(parts(1))
                valStr = Trim(parts(2)) & "," & Trim(parts(3)) & "," & Trim(parts(4))
                dict.Add key, valStr
            End If
        End If
    Next i
    Set 解析参数配置 = dict
End Function

Public Sub 汇总分厂数据到集团汇总()
    Dim t0 As Single
    Dim oldCalc As XlCalculation
    Dim ws As Worksheet
    Dim wsSum As Worksheet
    Dim 厂区表 As Collection
    Dim f As Long, r As Long, c As Long, j As Long, p As Long
    Dim lastR As Long
    Dim arr As Variant
    Dim sVal As String, hVal As String
    Dim 空行 As Boolean
    Dim key As String
    Dim 当前组 As Long
    Dim 当前组起始 As Long
    Dim 待定记录 As String
    Dim 组数 As Long
    Dim 模板表号() As Long
    Dim 模板首行() As Long
    Dim 组行数() As Long
    Dim 组索引 As Object
    Dim 出现表 As Object
    Dim 主顺序 As Collection
    Dim 新顺序 As Collection
    Dim k As Variant
    Dim parts2() As String
    Dim 写行 As Long
    Dim wsT As Worksheet
    Dim nR As Long
    Dim 块 As Variant
    Dim parts() As String, pp() As String
    Dim fP As Long, rP As Long, nP As Long, nUse As Long
    Dim 和() As Double, 有值() As Boolean
    Dim 输出() As Variant
    Dim 输出LP() As Variant
    Dim Q值 As Variant
    Dim 类() As String
    Dim 部门 As String
    Dim dk As String
    Dim 部门类别和 As Object
    Dim tmp() As Double, arrT() As Double
    Dim 最后数据行 As Long
    Dim sumLast As Long
    Dim 列字母 As String
    Dim 提示信息 As String
    Dim isNormalStart As Boolean
    Dim isRepairStart As Boolean
    Dim prevH As String, prevS As String
    Dim i As Long
    Dim rT As Long
    Dim v As Variant
    Dim bc As Long
    Dim 部门2 As Variant
    Dim 类2 As String

    t0 = Timer
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.Calculation = xlCalculationManual
    Application.DisplayAlerts = False
    On Error GoTo 出错处理

    Set 厂区表 = New Collection
    Set wsSum = Nothing
    For Each ws In ThisWorkbook.Worksheets
        If ws.Name = SUMMARY_SHEET Then
            Set wsSum = ws
            Exit For
        End If
    Next ws
    If wsSum Is Nothing Then
        MsgBox "找不到名为「" & SUMMARY_SHEET & "」的工作表，请检查表名。", vbCritical, "无法运行"
        GoTo 正常结束
    End If

    For Each ws In ThisWorkbook.Worksheets
        If 是厂区表(ws) Then 厂区表.Add ws
    Next ws
    If 厂区表.Count = 0 Then
        MsgBox "没有识别到任何厂区表。", vbCritical, "无法运行"
        GoTo 正常结束
    End If

    wsSum.Cells.ClearComments
    sumLast = 找最后数据行(wsSum)
    If sumLast >= FIRST_ROW Then
        wsSum.Rows(FIRST_ROW & ":" & sumLast).UnMerge
        wsSum.Rows(FIRST_ROW & ":" & sumLast).Clear
    End If
    wsSum.Range(wsSum.Cells(FIRST_ROW, COL_REMARK), wsSum.Cells(wsSum.Rows.Count, COL_REMARK)).ClearContents
    For c = 1 To COL_LAST
        If wsSum.Columns(c).ColumnWidth <> 厂区表(1).Columns(c).ColumnWidth Then
            wsSum.Columns(c).ColumnWidth = 厂区表(1).Columns(c).ColumnWidth
        End If
    Next c

    Set 组索引 = CreateObject("Scripting.Dictionary")
    Set 出现表 = CreateObject("Scripting.Dictionary")
    Set 主顺序 = New Collection
    Set 部门类别和 = CreateObject("Scripting.Dictionary")
    组数 = 0
    ReDim 模板表号(1 To 1): ReDim 模板首行(1 To 1): ReDim 组行数(1 To 1)

    For f = 1 To 厂区表.Count
        Set ws = 厂区表(f)
        lastR = 找最后数据行(ws)
        If lastR >= FIRST_ROW Then
            arr = ws.Range(ws.Cells(FIRST_ROW, 1), ws.Cells(lastR, COL_LAST)).Value
            当前组 = -1
            当前组起始 = 0
            待定记录 = ""
            For r = 1 To UBound(arr, 1)
                sVal = CStr(arr(r, COL_CATEGORY) & "")
                hVal = CStr(arr(r, 8) & "")
                空行 = (sVal = "" And 整行为空(arr, r))
                If Not 空行 Then
                    isNormalStart = (sVal = CAT_FORECAST)
                    isRepairStart = False
                    If InStr(hVal, "返修") > 0 Then
                        If 当前组 < 0 Then
                            isRepairStart = True
                        Else
                            prevH = CStr(arr(当前组起始, 8) & "")
                            prevS = CStr(arr(当前组起始, 19) & "")
                            If InStr(prevH, "返修") = 0 Then
                                isRepairStart = True
                            ElseIf prevH <> hVal Then
                                isRepairStart = True
                            ElseIf prevS <> sVal Then
                                isRepairStart = True
                            End If
                        End If
                    End If
                    If isNormalStart Or isRepairStart Then
                        If 当前组 >= 0 Then
                            组行数(当前组) = r - 当前组起始
                            记入出现表 出现表, key, 待定记录, 组行数(当前组)
                        End If
                        key = 汇总组键(arr, r)
                        If Not 组索引.Exists(key) Then
                            组数 = 组数 + 1
                            ReDim Preserve 模板表号(1 To 组数)
                            ReDim Preserve 模板首行(1 To 组数)
                            ReDim Preserve 组行数(1 To 组数)
                            模板表号(组数) = f
                            模板首行(组数) = FIRST_ROW + r - 1
                            组行数(组数) = 1
                            组索引.Add key, 组数
                            出现表.Add key, ""
                            主顺序.Add key
                        End If
                        当前组 = 组索引(key)
                        当前组起始 = r
                        待定记录 = CStr(f) & "|" & CStr(FIRST_ROW + r - 1)
                    End If
                End If
            Next r
            If 当前组 >= 0 Then
                组行数(当前组) = UBound(arr, 1) - 当前组起始 + 1
                记入出现表 出现表, key, 待定记录, 组行数(当前组)
            End If
        End If
    Next f

    If 组数 = 0 Then
        MsgBox "厂区表里没有找到任何数据组。", vbExclamation, "提示"
        GoTo 正常结束
    End If

    Set 新顺序 = New Collection
    For Each k In 主顺序
        parts2 = Split(CStr(k), "|")
        If UBound(parts2) >= 1 Then
            If InStr(parts2(1), "返修") = 0 Then 新顺序.Add CStr(k)
        End If
    Next k
    For Each k In 主顺序
        parts2 = Split(CStr(k), "|")
        If UBound(parts2) >= 1 Then
            If InStr(parts2(1), "返修") > 0 Then 新顺序.Add CStr(k)
        End If
    Next k
    Set 主顺序 = 新顺序

    写行 = FIRST_ROW
    For Each k In 主顺序
        key = CStr(k)
        i = 组索引(key)
        Set wsT = 厂区表(模板表号(i))
        rT = 模板首行(i)
        nR = 组行数(i)
        wsT.Rows(rT & ":" & (rT + nR - 1)).Copy Destination:=wsSum.Rows(写行)
        wsSum.Rows(写行 & ":" & (写行 + nR - 1)).UnMerge
        wsSum.Range(wsSum.Cells(写行, 1), wsSum.Cells(写行 + nR - 1, COL_LAST)).ClearComments
        wsSum.Range(wsSum.Cells(写行, COL_REMARK), wsSum.Cells(写行 + nR - 1, COL_REMARK)).ClearContents
        For c = 1 To 11
            v = wsT.Cells(rT, c).Value
            For j = 0 To nR - 1
                wsSum.Cells(写行 + j, c).Value = v
            Next j
        Next c

        ReDim 和(1 To nR, 1 To 130)
        ReDim 有值(1 To nR, 1 To 130)
        Q值 = Empty
        parts = Split(出现表(key), ";")
        For p = 0 To UBound(parts)
            pp = Split(parts(p), "|")
            fP = CLng(pp(0))
            rP = CLng(pp(1))
            nP = CLng(pp(2))
            Set ws = 厂区表(fP)
            块 = ws.Range(ws.Cells(rP, 12), ws.Cells(rP + nP - 1, COL_LAST)).Value
            nUse = nP
            If nUse > nR Then nUse = nR
            For j = 1 To nUse
                If IsEmpty(Q值) Then
                    If Not IsEmpty(块(j, 6)) Then Q值 = 块(j, 6)
                End If
                For c = 1 To 130
                    Select Case c
                        Case 6, 7, 8, 33, 34
                        Case Else
                            If IsNumeric(块(j, c)) And Not IsEmpty(块(j, c)) Then
                                和(j, c) = 和(j, c) + CDbl(块(j, c))
                                有值(j, c) = True
                            End If
                    End Select
                Next c
            Next j
        Next p

        ReDim 输出LP(1 To nR, 1 To 5)
        For j = 1 To nR
            For c = 1 To 5
                If 有值(j, c) Then 输出LP(j, c) = 和(j, c)
            Next c
        Next j
        wsSum.Range(wsSum.Cells(写行, 12), wsSum.Cells(写行 + nR - 1, 16)).Value = 输出LP

        ReDim 输出(1 To nR, 1 To COL_LAST - COL_FIRST_MONTH + 1)
        For j = 1 To nR
            For c = COL_FIRST_MONTH To COL_LAST
                If c = COL_TOTAL Then
                ElseIf c = COL_REMARK Then
                Else
                    bc = c - 11
                    If 有值(j, bc) Then 输出(j, c - COL_FIRST_MONTH + 1) = 和(j, bc)
                End If
            Next c
        Next j
        wsSum.Range(wsSum.Cells(写行, COL_FIRST_MONTH), wsSum.Cells(写行 + nR - 1, COL_LAST)).Value = 输出
        If Not IsEmpty(Q值) Then wsSum.Cells(写行, 17).Value = Q值
        For j = 0 To nR - 1
            wsSum.Cells(写行 + j, COL_TOTAL).Formula = "=SUM(T" & (写行 + j) & ":AQ" & (写行 + j) & ")"
        Next j

        部门 = CStr(wsT.Cells(rT, 1).Value & "")
        ReDim 类(1 To nR)
        For j = 1 To nR
            类(j) = CStr(wsT.Cells(rT + j - 1, COL_CATEGORY).Value & "")
        Next j
        For j = 1 To nR
            If 类(j) <> "" Then
                dk = 部门 & "|" & 类(j)
                If Not 部门类别和.Exists(dk) Then
                    ReDim tmp(COL_FIRST_MONTH To COL_LAST_MONTH)
                    部门类别和.Add dk, tmp
                End If
                arrT = 部门类别和(dk)
                For c = COL_FIRST_MONTH To COL_LAST_MONTH
                    bc = c - 11
                    If 有值(j, bc) Then arrT(c) = arrT(c) + 和(j, bc)
                Next c
                部门类别和(dk) = arrT
            End If
        Next j

        If nR > 1 Then
            For j = 1 To nR - 1
                wsSum.Range(wsSum.Cells(写行 + j, 1), wsSum.Cells(写行 + j, MERGE_LAST_COL)).Borders(xlEdgeTop).LineStyle = xlNone
            Next j
        End If
        写行 = 写行 + nR
    Next k

    最后数据行 = 写行 - 1
    Application.CutCopyMode = False
    wsSum.Cells.ClearComments

    If 修复上方汇总区 Then
        For c = 12 To 16
            列字母 = Split(wsSum.Cells(1, c).Address, "$")(1)
            wsSum.Cells(34, c).Formula = "=SUBTOTAL(9," & 列字母 & FIRST_ROW & ":" & 列字母 & 最后数据行 & ")"
        Next c
        For c = COL_FIRST_MONTH To COL_TOTAL
            列字母 = Split(wsSum.Cells(1, c).Address, "$")(1)
            wsSum.Cells(34, c).Formula = "=SUBTOTAL(9," & 列字母 & FIRST_ROW & ":" & 列字母 & 最后数据行 & ")"
        Next c
        For r = 8 To 33
            部门2 = wsSum.Cells(r, 1).Value
            If CStr(部门2 & "") = "" Then
                部门2 = wsSum.Cells(r, 1).MergeArea.Cells(1, 1).Value
            End If
            类2 = CStr(wsSum.Cells(r, COL_CATEGORY).Value & "")
            If 类2 <> "" Then
                dk = CStr(部门2) & "|" & 类2
                For c = COL_FIRST_MONTH To COL_LAST_MONTH
                    If 部门类别和.Exists(dk) Then
                        arrT = 部门类别和(dk)
                        wsSum.Cells(r, c).Value = arrT(c)
                    Else
                        wsSum.Cells(r, c).Value = 0
                    End If
                Next c
            End If
        Next r
    End If

    Application.Calculation = oldCalc
    Application.ScreenUpdating = True
    Application.DisplayAlerts = True
    提示信息 = "汇总完成！" & vbCrLf & vbCrLf & "参与厂区表：" & 厂区表.Count & " 个（"
    For f = 1 To 厂区表.Count
        提示信息 = 提示信息 & 厂区表(f).Name
        If f < 厂区表.Count Then 提示信息 = 提示信息 & "、"
    Next f
    提示信息 = 提示信息 & "）" & vbCrLf & _
               "共汇总 " & 组数 & " 组，写入第 " & FIRST_ROW & "~" & 最后数据行 & " 行" & vbCrLf & _
               Format(Timer - t0, "0.0") & " 秒"
    wsSum.Activate
    wsSum.Cells(FIRST_ROW, 1).Select
    MsgBox 提示信息, vbInformation, "汇总分厂数据到集团汇总"
    Exit Sub

正常结束:
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True
    Application.DisplayAlerts = True
    Exit Sub
出错处理:
    Application.Calculation = oldCalc
    Application.ScreenUpdating = True
    Application.DisplayAlerts = True
    MsgBox "宏运行中断：" & Err.Description & vbCrLf & _
           "如果提示与合并单元格或公式有关，请确认「集团汇总」表存在且未被保护。", vbCritical, "出错"
End Sub

Private Function 是厂区表(ws As Worksheet) As Boolean
    是厂区表 = False
    If ws.Name = SUMMARY_SHEET Then Exit Function
    If CStr(ws.Cells(35, 1).Value & "") <> "部门" Then Exit Function
    If CStr(ws.Cells(35, COL_CATEGORY).Value & "") <> "类别" Then Exit Function
    If 找最后数据行(ws) >= FIRST_ROW Then 是厂区表 = True
End Function

Private Function 找最后数据行(ws As Worksheet) As Long
    Dim r1 As Long, r2 As Long
    r1 = ws.Cells(ws.Rows.Count, COL_CATEGORY).End(xlUp).Row
    r2 = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    If r1 > r2 Then
        找最后数据行 = r1
    Else
        找最后数据行 = r2
    End If
End Function

Private Function 整行为空(arr As Variant, r As Long) As Boolean
    Dim c As Long
    整行为空 = True
    For c = 1 To COL_REMARK
        If CStr(arr(r, c) & "") <> "" Then
            整行为空 = False
            Exit Function
        End If
    Next c
End Function

Private Function 汇总组键(arr As Variant, r As Long) As String
    Dim hVal As String
    hVal = CStr(arr(r, 8) & "")
    If InStr(hVal, "返修") > 0 Then
        汇总组键 = CStr(arr(r, 1) & "") & "|" & hVal & "|" & _
               CStr(arr(r, 9) & "") & "|" & CStr(arr(r, 10) & "") & "|" & _
               CStr(arr(r, 11) & "") & "|" & CStr(arr(r, 19) & "")
    Else
        汇总组键 = CStr(arr(r, 1) & "") & "|" & hVal & "|" & _
               CStr(arr(r, 9) & "") & "|" & CStr(arr(r, 10) & "") & "|" & _
               CStr(arr(r, 11) & "")
    End If
End Function

Private Sub 记入出现表(出现表 As Object, key As String, 待定记录 As String, 行数 As Long)
    Dim rec As String
    rec = 待定记录 & "|" & CStr(行数)
    If Len(CStr(出现表(key) & "")) > 0 Then
        出现表(key) = CStr(出现表(key)) & ";" & rec
    Else
        出现表(key) = rec
    End If
End Sub

Public Sub 填充各分厂区A到K列()
    Dim ws As Worksheet
    Dim lastR As Long, r As Long, c As Long
    Dim sVal As String, hVal As String, aVal As String
    Dim groupValues(1 To 11) As Variant
    Dim inGroup As Boolean
    Dim firstRow As Long
    Dim count As Long
    Dim 表名列表 As String
    Dim 表数组() As String
    Dim i As Long
    Dim 单表名 As String
    Dim ans As VbMsgBoxResult
    Dim 成功列表 As String, 跳过列表 As String
    Dim 填充行数 As Long
    Dim arr As Variant, outArr As Variant
    Dim rStart As Long
    Dim 默认表名 As String
    Dim tempR As Long
    Dim hasData As Boolean
    Dim isNewGroup As Boolean
    Dim msg As String

    默认表名 = "集团汇总,1000,2000,5000,5001,6000,HA"
    ans = MsgBox("目前维护分厂区：" & Replace(默认表名, ",", "、") & vbCrLf & vbCrLf & "是否有新增分厂？", _
                 vbYesNo + vbQuestion, "分厂区维护")
    If ans = vbYes Then
        表名列表 = InputBox("请输入所有需要处理的分厂区表名（请用英文逗号分隔）：", "维护表名称", 默认表名)
        If Trim(表名列表) = "" Then
            MsgBox "未输入表名，已取消操作。", vbExclamation
            Exit Sub
        End If
    Else
        表名列表 = 默认表名
    End If
    表名列表 = Replace(表名列表, "，", ",")
    表数组 = Split(表名列表, ",")

    Application.ScreenUpdating = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    On Error GoTo 填充出错
    firstRow = 36
    lastR = 0

    For i = LBound(表数组) To UBound(表数组)
        单表名 = Trim(表数组(i))
        If 单表名 <> "" Then
            Set ws = Nothing
            On Error Resume Next
            Set ws = ThisWorkbook.Sheets(单表名)
            On Error GoTo 填充出错
            If ws Is Nothing Then
                跳过列表 = 跳过列表 & "【" & 单表名 & "】表不存在" & vbCrLf
            Else
                tempR = 0
                On Error Resume Next
                tempR = ws.Cells.Find(What:="*", After:=ws.Cells(1, 1), LookAt:=xlPart, LookIn:=xlFormulas, SearchOrder:=xlByRows, SearchDirection:=xlPrevious).Row
                On Error GoTo 填充出错
                Err.Clear
                lastR = tempR
                If lastR >= firstRow Then
                    ws.Range(ws.Cells(firstRow, 1), ws.Cells(lastR, 11)).UnMerge
                    arr = ws.Range(ws.Cells(firstRow, 1), ws.Cells(lastR, 141)).Value
                    outArr = ws.Range(ws.Cells(firstRow, 1), ws.Cells(lastR, 11)).Value
                    inGroup = False
                    填充行数 = 0
                    rStart = 0
                    For r = 1 To UBound(arr, 1)
                        sVal = Trim(CStr(arr(r, 19) & ""))
                        hVal = Trim(CStr(arr(r, 8) & ""))
                        aVal = Trim(CStr(arr(r, 1) & ""))
                        hasData = False
                        For c = 1 To 45
                            If CStr(arr(r, c) & "") <> "" Then
                                hasData = True
                                Exit For
                            End If
                        Next c
                        isNewGroup = False
                        If sVal = "销售预测" Or InStr(",量产返修,RD返修,智禾返修,", "," & hVal & ",") > 0 Then
                            isNewGroup = True
                        ElseIf inGroup = False And aVal <> "" And aVal <> "部门" Then
                            isNewGroup = True
                        End If
                        If Not hasData Then
                            If inGroup Then
                                If r - 2 >= rStart + 1 Then
                                    ws.Range(ws.Cells(firstRow + rStart, 1), ws.Cells(firstRow + r - 2, 11)).Borders(xlEdgeTop).LineStyle = xlNone
                                End If
                            End If
                            inGroup = False
                        ElseIf isNewGroup Then
                            If inGroup Then
                                If r - 2 >= rStart + 1 Then
                                    ws.Range(ws.Cells(firstRow + rStart, 1), ws.Cells(firstRow + r - 2, 11)).Borders(xlEdgeTop).LineStyle = xlNone
                                End If
                            End If
                            For c = 1 To 11
                                groupValues(c) = arr(r, c)
                            Next c
                            inGroup = True
                            rStart = r - 1
                        End If
                        If inGroup Then
                            For c = 1 To 11
                                outArr(r, c) = groupValues(c)
                            Next c
                            填充行数 = 填充行数 + 1
                        End If
                    Next r
                    If inGroup Then
                        If UBound(arr, 1) - 1 >= rStart + 1 Then
                            ws.Range(ws.Cells(firstRow + rStart, 1), ws.Cells(firstRow + UBound(arr, 1) - 1, 11)).Borders(xlEdgeTop).LineStyle = xlNone
                        End If
                    End If
                    ws.Range(ws.Cells(firstRow, 1), ws.Cells(lastR, 11)).Value = outArr
                    If 填充行数 = 0 Then
                        跳过列表 = 跳过列表 & "【" & 单表名 & "】未找到有效数据" & vbCrLf
                    Else
                        成功列表 = 成功列表 & "【" & 单表名 & "】填充 " & 填充行数 & " 行" & vbCrLf
                        count = count + 1
                    End If
                Else
                    跳过列表 = 跳过列表 & "【" & 单表名 & "】有效数据不足" & vbCrLf
                End If
            End If
        End If
    Next i
    Err.Clear

填充出错:
    Application.Calculation = xlCalculationAutomatic
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    If Err.Number <> 0 Then
        MsgBox "填充中断：" & Err.Description, vbCritical, "填充A到K"
        Exit Sub
    End If
    msg = "操作完成！共成功处理 " & count & " 个表。" & vbCrLf & vbCrLf
    If 成功列表 <> "" Then msg = msg & "【成功明细】" & vbCrLf & 成功列表 & vbCrLf
    If 跳过列表 <> "" Then msg = msg & "【跳过/异常】" & vbCrLf & 跳过列表
    MsgBox msg, vbInformation, "处理结果"
End Sub

Public Sub 批量合并单元格()
    Dim ws As Worksheet
    Dim ans As VbMsgBoxResult
    Dim 默认表名 As String
    Dim 表名列表 As String
    Dim 表数组() As String
    Dim i As Long
    Dim 单表名 As String
    Dim 处理结果 As String

    默认表名 = "集团汇总,1000,2000,5000,5001,6000,HA"
    ans = MsgBox("当前即将处理以下表格：" & vbCrLf & Replace(默认表名, ",", "、") & vbCrLf & vbCrLf & _
                 "是否需要修改/增减处理的表格？", vbYesNo + vbQuestion, "批量合并单元格")
    If ans = vbYes Then
        表名列表 = InputBox("请输入需要合并的工作表名称（请用英文逗号分隔）：", "维护表名称", 默认表名)
        If Trim(表名列表) = "" Then
            MsgBox "未输入表名，已取消操作。", vbExclamation
            Exit Sub
        End If
    Else
        表名列表 = 默认表名
    End If
    表名列表 = Replace(表名列表, "，", ",")
    表数组 = Split(表名列表, ",")
    Application.ScreenUpdating = False
    Application.DisplayAlerts = False
    For i = LBound(表数组) To UBound(表数组)
        单表名 = Trim(表数组(i))
        If 单表名 <> "" Then
            Set ws = Nothing
            On Error Resume Next
            Set ws = ThisWorkbook.Sheets(单表名)
            On Error GoTo 0
            If ws Is Nothing Then
                处理结果 = 处理结果 & "【" & 单表名 & "】表不存在，跳过" & vbCrLf
            Else
                执行合并 ws
                处理结果 = 处理结果 & "【" & 单表名 & "】合并完成" & vbCrLf
            End If
        End If
    Next i
    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    MsgBox "批量合并处理完毕！" & vbCrLf & vbCrLf & 处理结果, vbInformation, "处理结果"
End Sub

Private Sub 执行合并(ws As Worksheet)
    Dim i As Long, lastrow As Long, lastcol As Long, tempCol As Long
    Dim 列 As String
    Dim startRow As Long, isNewGroup As Boolean
    Dim rngFind As Range

    Set rngFind = ws.Cells.Find(What:="*", After:=ws.Cells(1, 1), LookIn:=xlFormulas, _
                                SearchOrder:=xlByRows, SearchDirection:=xlPrevious)
    If rngFind Is Nothing Then Exit Sub
    lastrow = rngFind.Row
    If lastrow < 36 Then Exit Sub
    lastcol = ws.Cells.Find(What:="*", After:=ws.Cells(1, 1), LookIn:=xlFormulas, _
                            SearchOrder:=xlByColumns, SearchDirection:=xlPrevious).Column
    tempCol = lastcol + 1
    列 = Split(ws.Cells(1, tempCol).Address(True, False), "$")(0)
    Application.DisplayAlerts = False
    ws.Range(ws.Cells(36, 1), ws.Cells(lastrow, 11)).UnMerge
    ws.Range(ws.Cells(36, tempCol), ws.Cells(lastrow, tempCol)).Clear
    startRow = 36
    For i = 37 To lastrow + 1
        isNewGroup = False
        If i <= lastrow Then
            If Trim(ws.Cells(i, 19).Text) = "销售预测" Or InStr(ws.Cells(i, 8).Text, "返修") > 0 Then
                isNewGroup = True
            End If
        Else
            isNewGroup = True
        End If
        If isNewGroup Then
            If i - 1 > startRow Then
                ws.Range(列 & startRow & ":" & 列 & (i - 1)).Merge
            End If
            startRow = i
        End If
    Next i
    ws.Range(ws.Cells(36, tempCol), ws.Cells(lastrow, tempCol)).Copy
    ws.Range(ws.Cells(36, "A"), ws.Cells(lastrow, "K")).PasteSpecial xlPasteFormats
    Application.CutCopyMode = False
    ws.Columns(tempCol).Delete
    Application.DisplayAlerts = True
End Sub

Public Sub 批量统一表格格式()
    Dim ans As VbMsgBoxResult
    Dim 表名列表 As String
    Dim 表数组() As String
    Dim i As Long
    Dim ws As Worksheet
    Dim 默认表名 As String
    Dim 成功列表 As String
    Dim 单表名 As String

    默认表名 = "集团汇总,1000,2000,5000,5001,6000,HA"
    ans = MsgBox("当前维护表格：" & Replace(默认表名, ",", "、") & vbCrLf & vbCrLf & _
                 "是否要修改或增减需要统一格式的表名？", vbYesNo + vbQuestion, "统一格式")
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
    Application.ScreenUpdating = False
    Application.DisplayAlerts = False
    Application.CutCopyMode = False
    For i = LBound(表数组) To UBound(表数组)
        单表名 = Trim(表数组(i))
        If 单表名 <> "" Then
            Set ws = Nothing
            On Error Resume Next
            Set ws = ThisWorkbook.Sheets(单表名)
            On Error GoTo 0
            If Not ws Is Nothing Then
                应用统一格式 ws
                成功列表 = 成功列表 & "【" & 单表名 & "】处理完成" & vbCrLf
            Else
                成功列表 = 成功列表 & "【" & 单表名 & "】表不存在，跳过" & vbCrLf
            End If
        End If
    Next i
    Application.ScreenUpdating = True
    Application.DisplayAlerts = True
    MsgBox "批量格式统一处理完毕！" & vbCrLf & vbCrLf & 成功列表, vbInformation, "处理结果"
End Sub

Private Sub 应用统一格式(ws As Worksheet)
    Dim lastR As Long, lastC As Long, r As Long, c As Long
    Dim rngData As Range
    Dim sVal As String, hVal As String
    Dim colS As Range, colAS As Range

    On Error Resume Next
    lastR = ws.Cells.Find("*", After:=ws.Cells(1, 1), LookAt:=xlPart, LookIn:=xlFormulas, _
                           SearchOrder:=xlByRows, SearchDirection:=xlPrevious).Row
    lastC = ws.Cells.Find("*", After:=ws.Cells(1, 1), LookAt:=xlPart, LookIn:=xlFormulas, _
                           SearchOrder:=xlByColumns, SearchDirection:=xlPrevious).Column
    On Error GoTo 0
    If lastR < 36 Then Exit Sub
    If lastC < 45 Then lastC = 45
    Set rngData = ws.Range(ws.Cells(36, 1), ws.Cells(lastR, lastC))
    For c = 1 To lastC
        If c >= 8 And c <= 10 Then
            ws.Columns(c).ColumnWidth = 25
        ElseIf c = 19 Then
            ws.Columns(c).ColumnWidth = 12
        Else
            ws.Columns(c).ColumnWidth = 9
        End If
    Next c
    ws.Rows("36:" & lastR).RowHeight = 11.5
    With ws.Range(ws.Cells(1, 1), ws.Cells(lastR, lastC))
        .Font.Name = "微软雅黑"
        .Font.Size = 8
        .VerticalAlignment = xlCenter
        .HorizontalAlignment = xlCenter
    End With
    With ws.Range(ws.Cells(36, 8), ws.Cells(lastR, 11))
        .HorizontalAlignment = xlLeft
    End With
    With ws.Range(ws.Cells(36, 19), ws.Cells(lastR, 19))
        .HorizontalAlignment = xlLeft
    End With
    rngData.Borders.LineStyle = xlNone
    With rngData.Borders
        .Item(xlInsideHorizontal).LineStyle = xlDash
        .Item(xlInsideVertical).LineStyle = xlDash
        .Item(xlInsideHorizontal).Weight = xlThin
        .Item(xlInsideVertical).Weight = xlThin
    End With
    Set colS = ws.Range(ws.Cells(36, 19), ws.Cells(lastR, 19))
    Set colAS = ws.Range(ws.Cells(36, 45), ws.Cells(lastR, 45))
    colS.Borders(xlEdgeLeft).LineStyle = xlContinuous
    colS.Borders(xlEdgeLeft).Weight = xlMedium
    colS.Borders(xlEdgeRight).LineStyle = xlContinuous
    colS.Borders(xlEdgeRight).Weight = xlMedium
    colAS.Borders(xlEdgeLeft).LineStyle = xlContinuous
    colAS.Borders(xlEdgeLeft).Weight = xlMedium
    colAS.Borders(xlEdgeRight).LineStyle = xlContinuous
    colAS.Borders(xlEdgeRight).Weight = xlMedium
    For r = 36 To lastR
        sVal = Trim(ws.Cells(r, 19).Text)
        hVal = Trim(ws.Cells(r, 8).Text)
        If sVal = "模块产出" Or InStr(hVal, "返修") > 0 Then
            With ws.Range(ws.Cells(r, 1), ws.Cells(r, lastC)).Borders(xlEdgeBottom)
                .LineStyle = xlContinuous
                .Weight = xlMedium
            End With
        End If
    Next r
    With rngData.Borders(xlEdgeLeft)
        .LineStyle = xlContinuous: .Weight = xlMedium
    End With
    With rngData.Borders(xlEdgeRight)
        .LineStyle = xlContinuous: .Weight = xlMedium
    End With
    With rngData.Borders(xlEdgeTop)
        .LineStyle = xlContinuous: .Weight = xlMedium
    End With
    With rngData.Borders(xlEdgeBottom)
        .LineStyle = xlContinuous: .Weight = xlMedium
    End With
End Sub
