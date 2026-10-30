Attribute VB_Name = "modRDChipSummary"
Option Explicit

'============================================================
' RD 需求芯片汇总
' - 物料类型(B1)过滤 E 列
' - 项目代码(B2)可选：有值只生成该项目代码，空则全部
' - 同 BOM 汇总；同替代组相邻，不拼不同料号
' - 机种用逗号合并；备注手填，再次生成按 BOM/替代组保留
' - 横向日期列动态识别，顺序跟需求汇总一致
' - P 列多行指标 + 缺口公式；真正合并但底层保留全值，筛选/全选与 Excel 一致
'============================================================

Private Const SRC_SHEET As String = "需求汇总"
Private Const MODEL_SHEET As String = "机种信息"
Private Const INV_SHEET As String = "库存明细"
Private Const PLAN_SHEET As String = "到料计划"
Private Const DST_SHEET As String = "结果"
Private Const MRP_SHEET As String = "MRP总需求"
Private Const CTRL_SHEET As String = "操作"
Private Const BN_MONTHS As Long = 6          ' MRP缺口：从当月起前N个月取瓶颈，之后取DP
Private Const CELL_TYPE As String = "B1"
Private Const CELL_PROJ As String = "B2"     ' 可选：项目代码过滤
Private Const BTN_NAME As String = "btnGenRD"
Private Const BTN_CAPTION As String = "生成结果"
Private Const SEP As String = "，"

Private Const COL_PROJECT As Long = 3        ' 项目清单名称
Private Const COL_MAT_TYPE As Long = 5
Private Const COL_MODEL As Long = 6
Private Const COL_PROJ_CODE As Long = 7       ' 项目代码
Private Const COL_BOM As Long = 12
Private Const COL_VER As Long = 13
Private Const COL_PART_TYPE As Long = 15
Private Const COL_DESC As Long = 16
Private Const COL_SUPPLIER As Long = 19
Private Const COL_BIG_ALT As Long = 24       ' X列 大替代组（替代关系只看这列）
Private Const COL_TOTAL As Long = 39          ' 总需求

Public gSilent As Boolean
Public gStage As String

Private Sub LogStage(ByVal s As String)
    Dim fn As Long, p As String
    gStage = s
    On Error Resume Next
    Application.StatusBar = s
    p = Environ$("TEMP")
    If Len(p) = 0 Then p = Environ$("TMP")
    If Len(p) = 0 Then Exit Sub
    If Right$(p, 1) <> "\" Then p = p & "\"
    fn = FreeFile
    Open p & "RD_SMT_rd_stage.txt" For Append As #fn
    If Err.Number = 0 Then
        Print #fn, Format$(Now, "hh:nn:ss") & " " & s
        Close #fn
    End If
    Err.Clear
End Sub

Public Sub 生成芯片汇总静默()
    gSilent = True
    On Error GoTo SilentEH
    生成芯片汇总
    gSilent = False
    Exit Sub
SilentEH:
    gSilent = False
End Sub

Public Sub InitRDChipUI()
    初始化芯片汇总界面
End Sub

Public Sub GenerateRDChipSummary()
    生成芯片汇总
End Sub

Public Sub 生成芯片汇总()
    Dim oldSU As Boolean, oldEv As Boolean, oldDA As Boolean
    Dim oldCalc As XlCalculation
    Dim matType As String, projCode As String, msg As String
    Dim wsSrc As Worksheet, wsDst As Worksheet, wsCtrl As Worksheet
    Dim errNum As Long, errDesc As String

    oldSU = Application.ScreenUpdating
    oldEv = Application.EnableEvents
    oldDA = Application.DisplayAlerts
    oldCalc = Application.Calculation

    On Error GoTo EH
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    Application.StatusBar = "正在生成芯片汇总..."

    初始化芯片汇总界面

    Set wsCtrl = ThisWorkbook.Worksheets(CTRL_SHEET)
    matType = Trim$(CStr(wsCtrl.Range(CELL_TYPE).Value))
    projCode = Trim$(CStr(wsCtrl.Range(CELL_PROJ).Value))
    If matType <> "原材料" And matType <> "PCBA" Then
        If Not gSilent Then MsgBox "请先选择物料类型（原材料 / PCBA）。", vbExclamation
        GoTo CleanUp
    End If

    Set wsSrc = ThisWorkbook.Worksheets(SRC_SHEET)
    On Error Resume Next
    Set wsDst = ThisWorkbook.Worksheets(DST_SHEET)
    On Error GoTo EH
    If wsDst Is Nothing Then
        Set wsDst = ThisWorkbook.Worksheets.Add(After:=wsSrc)
        wsDst.name = DST_SHEET
    End If
    执行汇总 wsSrc, wsDst, matType, projCode
    If Application.Visible Then wsDst.Activate
    If Not gSilent Then
        msg = "已按【" & matType & "】"
        If Len(projCode) > 0 Then
            msg = msg & "【项目代码=" & projCode & "】"
        Else
            msg = msg & "【全部项目】"
        End If
        msg = msg & "生成「结果」和「MRP总需求」。"
        MsgBox msg, vbInformation
    End If

CleanUp:
    Application.StatusBar = False
    Application.Calculation = oldCalc
    Application.DisplayAlerts = oldDA
    Application.EnableEvents = oldEv
    Application.ScreenUpdating = oldSU
    Exit Sub
EH:
    errNum = Err.Number
    errDesc = Err.Description
    On Error Resume Next
    LogStage "ERROR #" & errNum & " " & errDesc & " stage=" & gStage
    Application.StatusBar = False
    Application.Calculation = oldCalc
    Application.DisplayAlerts = oldDA
    Application.EnableEvents = oldEv
    Application.ScreenUpdating = True
    If Not gSilent Then
        MsgBox "失败：" & errDesc & vbCrLf & "位置：" & gStage & " / #" & errNum, vbCritical
    End If
    Resume CleanUp
End Sub

Public Sub 初始化芯片汇总界面()
    Dim ws As Worksheet, wsSrc As Worksheet, btn As Button, sh As Shape

    ' 需求汇总不再放按钮/筛选，方便整表粘贴
    On Error Resume Next
    Set wsSrc = ThisWorkbook.Worksheets(SRC_SHEET)
    wsSrc.Buttons(BTN_NAME).Delete
    For Each sh In wsSrc.Shapes
        If sh.name = BTN_NAME Then sh.Delete
    Next sh
    wsSrc.Range("B1").Validation.Delete
    If CStr(wsSrc.Range("A1").Value) = "物料类型" Then
        wsSrc.Range("A1").Clear
        If CStr(wsSrc.Range("B1").Value) = "原材料" Or CStr(wsSrc.Range("B1").Value) = "PCBA" Then
            wsSrc.Range("B1").Clear
        End If
    End If
    On Error GoTo 0

    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(CTRL_SHEET)
    On Error GoTo 0
    If ws Is Nothing Then
        Set ws = ThisWorkbook.Worksheets.Add(Before:=ThisWorkbook.Worksheets(1))
        ws.name = CTRL_SHEET
    End If

    ws.Range("A1").Value = "物料类型"
    With ws.Range("A1")
        .Font.name = "微软雅黑": .Font.Size = 12: .Font.Bold = True
        .HorizontalAlignment = xlRight
        .Interior.Color = RGB(214, 227, 248)
    End With
    With ws.Range(CELL_TYPE)
        On Error Resume Next: .Validation.Delete: On Error GoTo 0
        .Validation.Add Type:=xlValidateList, AlertStyle:=xlValidAlertStop, Formula1:="原材料,PCBA"
        .Interior.Color = RGB(255, 255, 204)
        .Font.name = "微软雅黑": .Font.Size = 12: .Font.Bold = True
        .HorizontalAlignment = xlCenter: .NumberFormat = "@"
        If Trim$(CStr(.Value)) <> "原材料" And Trim$(CStr(.Value)) <> "PCBA" Then .Value = "PCBA"
    End With
    ws.Rows(1).RowHeight = 28

    ws.Range("A2").Value = "项目代码"
    With ws.Range("A2")
        .Font.name = "微软雅黑": .Font.Size = 12: .Font.Bold = True
        .HorizontalAlignment = xlRight
        .Interior.Color = RGB(214, 227, 248)
    End With
    With ws.Range(CELL_PROJ)
        .Interior.Color = RGB(255, 255, 204)
        .Font.name = "微软雅黑": .Font.Size = 12: .Font.Bold = True
        .HorizontalAlignment = xlCenter: .NumberFormat = "@"
        .ClearComments
        On Error Resume Next
        .AddComment "对应「需求汇总」第7列【项目代码】。填写则只生成该项目；留空=全部生成。"
        .Comment.Visible = False
        On Error GoTo 0
    End With
    ws.Rows(2).RowHeight = 28

    On Error Resume Next
    Set btn = ws.Buttons(BTN_NAME)
    On Error GoTo 0
    If btn Is Nothing Then
        Set btn = ws.Buttons.Add(Left:=ws.Range("C1").Left + 4, Top:=4, Width:=110, Height:=22)
        btn.name = BTN_NAME
    End If
    btn.Caption = BTN_CAPTION
    btn.OnAction = "生成芯片汇总"
    On Error Resume Next
    ws.Buttons("btnClrFilt").Delete
    On Error GoTo 0

    ws.Range("A4").Value = "功能说明"
    ws.Range("A4").Font.Bold = True
    ws.Range("A4").Font.Size = 14
    ws.Range("A4").Font.name = "微软雅黑"
    ws.Range("A6").Value = "1. 本页放【物料类型】【项目代码】和【生成结果】按钮；需求数据请粘贴到「需求汇总」，不要改这一页的按钮。"
    ws.Range("A7").Value = "2. 更新数据：把新的需求粘贴到「需求汇总」（保留第1、2行标题），库存粘贴到「库存明细」，到料粘贴到「到料计划」。"
    ws.Range("A8").Value = "3. B1 选「原材料」或「PCBA」；B2 可填项目代码（对应需求汇总第7列），留空则全部生成。点【生成结果】同时写入「结果」和「MRP总需求」。"
    ws.Range("A9").Value = "4. 同一 BOM 数量求和；同一大替代组相邻排列。结果表真正合并单元格，但每行底层仍保留料号，可正常筛选、全选、再选其他料号。"
    ws.Range("A10").Value = "5. 库存 L~O 按每颗料自己的库存填写；缺口公式也按本料库存计算，不把替代组加总。"
    ws.Range("A11").Value = "6. 到料计划从「到料计划」表按料号+日期列匹配填入；每颗料只出自己的到料计划，投产缺口只加本料到料。月份列若未维护，则把该月各周到料求和填入。"
    ws.Range("A12").Value = "7. 新旧料：机种名整串匹配机种信息；「是」的需求占比≥60%老料；40%~60%新旧料对半；≤40%新料。"
    ws.Range("A13").Value = "8. 是否公用：项目清单名称只有一个为专用，否则为公用。"
    ws.Range("A14").Value = "9. 结果表 B 列备注手填。再次点【生成结果】时按 BOM 料号写回原备注（同一替代组可兜底），新料号仍为空。"
    ws.Range("A15").Value = "10. 「MRP总需求」与「结果」同逻辑，但投产/订单缺口各合并为一行；从运行当月起共6个月（含当月周列到该月末周）取瓶颈分配-物料，其余取光学投产-DP。"
    ws.Columns("A").ColumnWidth = 108
    ws.Columns("B").ColumnWidth = 18
    ws.Columns("C").ColumnWidth = 18
    ws.Range("A6:A15").WrapText = True
    ws.Range("A6:A15").Font.name = "微软雅黑"
    ws.Range("A6:A15").Font.Size = 11
    ws.Rows("6:15").RowHeight = 22
    ws.Range("A3").Clear
    ws.Range("A5").Clear
    ws.Tab.Color = RGB(255, 192, 0)
    初始化关键物料按钮
End Sub

'---------- 动态识别日期列（保持 Excel 原顺序） ----------
Private Sub 识别日期列(ByVal ws As Worksheet, ByVal lastCol As Long, _
                       ByRef optMonthCols As Variant, ByRef optWeekCols As Variant, _
                       ByRef bnMonthCols As Variant, ByRef bnWeekCols As Variant, _
                       ByRef hdrMonth As Variant, ByRef hdrWeek As Variant)
    Dim c As Long, h1 As String, h2 As String
    Dim om As Object, ow As Object, bm As Object, bw As Object
    Dim k As Variant, i As Long

    Set om = CreateObject("Scripting.Dictionary")
    Set ow = CreateObject("Scripting.Dictionary")
    Set bm = CreateObject("Scripting.Dictionary")
    Set bw = CreateObject("Scripting.Dictionary")

    For c = 1 To lastCol
        h1 = Trim$(CStr(ws.Cells(1, c).Text))
        h2 = Trim$(CStr(ws.Cells(2, c).Text))
        If Len(h1) = 0 Then h1 = 文本(ws.Cells(1, c).Value2)
        If Len(h2) = 0 Then h2 = 文本(ws.Cells(2, c).Value2)
        If 是日期头(h2) Then
            If 文本含有(h1, "光学投产") Then
                If 是月头(h2) Then
                    h2 = 月头真实日期(ws.Cells(2, c))
                    If Not om.Exists(CStr(c)) Then om.Add CStr(c), h2
                Else
                    If Not ow.Exists(CStr(c)) Then ow.Add CStr(c), h2
                End If
            ElseIf 文本含有(h1, "瓶颈") Then
                If 是月头(h2) Then
                    h2 = 月头真实日期(ws.Cells(2, c))
                    If Not bm.Exists(CStr(c)) Then bm.Add CStr(c), h2
                Else
                    If Not bw.Exists(CStr(c)) Then bw.Add CStr(c), h2
                End If
            End If
        End If
    Next c

    ' 以光学投产的月/周顺序为准；瓶颈按同名对齐。空时用 Array() 避免 1 To 0
    If om.Count > 0 Then
        ReDim optMonthCols(1 To om.Count)
        ReDim bnMonthCols(1 To om.Count)
        ReDim hdrMonth(1 To 1, 1 To om.Count)
        i = 0
        For Each k In om.Keys
            i = i + 1
            optMonthCols(i) = CLng(k)
            hdrMonth(1, i) = om(k)
            bnMonthCols(i) = 找同名列(bm, CStr(om(k)))
        Next k
    ElseIf bm.Count > 0 Then
        ReDim bnMonthCols(1 To bm.Count)
        ReDim optMonthCols(1 To bm.Count)
        ReDim hdrMonth(1 To 1, 1 To bm.Count)
        i = 0
        For Each k In bm.Keys
            i = i + 1
            bnMonthCols(i) = CLng(k)
            optMonthCols(i) = 0
            hdrMonth(1, i) = bm(k)
        Next k
    Else
        optMonthCols = Array()
        bnMonthCols = Array()
        ReDim hdrMonth(1 To 1, 1 To 1)
        hdrMonth(1, 1) = ""
    End If

    If ow.Count > 0 Then
        ReDim optWeekCols(1 To ow.Count)
        ReDim bnWeekCols(1 To ow.Count)
        ReDim hdrWeek(1 To 1, 1 To ow.Count)
        i = 0
        For Each k In ow.Keys
            i = i + 1
            optWeekCols(i) = CLng(k)
            hdrWeek(1, i) = ow(k)
            bnWeekCols(i) = 找同名列(bw, CStr(ow(k)))
        Next k
    ElseIf bw.Count > 0 Then
        ReDim bnWeekCols(1 To bw.Count)
        ReDim optWeekCols(1 To bw.Count)
        ReDim hdrWeek(1 To 1, 1 To bw.Count)
        i = 0
        For Each k In bw.Keys
            i = i + 1
            bnWeekCols(i) = CLng(k)
            optWeekCols(i) = 0
            hdrWeek(1, i) = bw(k)
        Next k
    Else
        optWeekCols = Array()
        bnWeekCols = Array()
        ReDim hdrWeek(1 To 1, 1 To 1)
        hdrWeek(1, 1) = ""
    End If
End Sub

Private Function 找同名列(ByVal d As Object, ByVal name As String) As Long
    Dim k As Variant
    找同名列 = 0
    For Each k In d.Keys
        If StrComp(CStr(d(k)), name, vbTextCompare) = 0 Then
            找同名列 = CLng(k)
            Exit Function
        End If
    Next k
End Function

Private Function 文本含有(ByVal s As String, ByVal needle As String) As Boolean
    ' 不用 InStr：长串命中位置>32767 时 Integer 会溢出
    Dim a As String, b As String
    If Len(needle) = 0 Then
        文本含有 = True
        Exit Function
    End If
    a = UCase$(s)
    b = UCase$(needle)
    文本含有 = (a Like "*" & b & "*")
End Function

Private Function 是日期头(ByVal s As String) As Boolean
    Dim t As String
    t = Trim$(s)
    If Len(t) = 0 Then 是日期头 = False: Exit Function
    If StrComp(t, "NA", vbTextCompare) = 0 Then 是日期头 = False: Exit Function
    If 文本含有(t, "总需求") Then 是日期头 = False: Exit Function
    If 文本含有(t, "差异") Then 是日期头 = False: Exit Function
    If 文本含有(t, "MC") Then 是日期头 = False: Exit Function
    If 文本含有(t, "》") Then 是日期头 = False: Exit Function
    If 是月头(t) Then 是日期头 = True: Exit Function
    If 文本含有(t, "`") Then 是日期头 = True: Exit Function
    If 文本含有(t, "/") Then 是日期头 = True: Exit Function
    If 文本含有(t, "-") And Not 文本含有(t, "月") Then
        是日期头 = True
    Else
        是日期头 = False
    End If
End Function

Private Function 是月头(ByVal s As String) As Boolean
    Dim u As String, v As Double
    u = UCase$(Trim$(s))
    If Len(u) = 0 Then 是月头 = False: Exit Function
    If 文本含有(u, "JAN") Then 是月头 = True: Exit Function
    If 文本含有(u, "FEB") Then 是月头 = True: Exit Function
    If 文本含有(u, "MAR") Then 是月头 = True: Exit Function
    If 文本含有(u, "APR") Then 是月头 = True: Exit Function
    If 文本含有(u, "MAY") Then 是月头 = True: Exit Function
    If 文本含有(u, "JUN") Then 是月头 = True: Exit Function
    If 文本含有(u, "JUL") Then 是月头 = True: Exit Function
    If 文本含有(u, "AUG") Then 是月头 = True: Exit Function
    If 文本含有(u, "SEP") Then 是月头 = True: Exit Function
    If 文本含有(u, "OCT") Then 是月头 = True: Exit Function
    If 文本含有(u, "NOV") Then 是月头 = True: Exit Function
    If 文本含有(u, "DEC") Then 是月头 = True: Exit Function
    If 文本含有(u, "月") And Not 文本含有(u, "差异") Then 是月头 = True: Exit Function
    ' Value2 日期序列号（如 46235 = Aug-26）
    On Error Resume Next
    If IsNumeric(u) Then
        v = CDbl(u)
        If v >= 20000# And v <= 80000# Then
            是月头 = True
            Exit Function
        End If
    End If
    On Error GoTo 0
    是月头 = False
End Function

Private Function 月头真实日期(ByVal cell As Range) As String
    Dim v As Variant
    On Error GoTo Fallback
    v = cell.Value2
    If IsDate(v) Then
        月头真实日期 = Format$(CDate(v), "yyyy/m/d")
        Exit Function
    End If
    If IsNumeric(v) Then
        If CDbl(v) >= 20000# And CDbl(v) <= 80000# Then
            月头真实日期 = Format$(CDate(v), "yyyy/m/d")
            Exit Function
        End If
    End If
Fallback:
    月头真实日期 = Trim$(CStr(cell.Text))
End Function

Public Sub 执行汇总(ByVal wsSrc As Worksheet, ByRef wsDst As Worksheet, _
                    ByVal matType As String, Optional ByVal projCode As String = "")
    Dim src As Variant, lastRow As Long, lastCol As Long, r As Long, i As Long, j As Long
    Dim optM As Variant, optW As Variant, bnM As Variant, bnW As Variant
    Dim hdrM As Variant, hdrW As Variant
    Dim mCnt As Long, wCnt As Long
    Dim bomMap As Object, altMembers As Object, modelMp As Object, invMap As Object, planMap As Object
    Dim bom As String, alt As String, gKey As String, idx As Long, n As Long
    Dim pBom() As String, pAlt() As String, pVer() As String, pPart() As String
    Dim pDesc() As String, pSupp() As String, pProj() As String, pModel() As String
    Dim pProjCnt() As Long, pTotal() As Double
    Dim pOptM() As Double, pOptW() As Double, pBnM() As Double, pBnW() As Double
    Dim modelQty As Object, mk As Variant, modelName As String, modelRaw As String, qty As Double, mp As String
    Dim yesQty() As Double
    Dim orderKeys As Object, sortArr() As String, gIdx As Long
    Dim members As Variant, memCnt As Long, blockRows As Long
    Dim outRows As Long, outCols As Long, outArr As Variant
    Dim baseR As Long, rr As Long, cOut As Long, colStart As Long
    Dim inv As Variant, newOld As String, shareFlag As String, totYN As Double
    Dim rOpt As Long, rBn As Long, rPlan1 As Long, rPlan2 As Long
    Dim rGapOpt As Long, rGapBn As Long, rOrdOpt As Long, rOrdBn As Long
    Dim mergeRanges As Object, formArr As Variant
    Dim cMonth1 As Long, cTotal As Long, cGap As Long, cWeek1 As Long
    Dim erOpt As Long, erBn As Long, erPlan1 As Long, erPlan2 As Long
    Dim erGapOpt As Long, erGapBn As Long, erOrdOpt As Long, erOrdBn As Long
    Dim colFrom As String, colTo As String
    Dim dMem As Object
    Dim stockL As String, stockPO As String
    Dim bomEr() As Long
    Dim cc As Long
    Dim dProj() As Object, dModel() As Object, dSupp() As Object, dVer() As Object, dPart() As Object
    Dim partsMK As Variant
    Dim filterProj As Boolean, rowProj As String
    Dim oldRemarks As Object, noteKeep As String
    Dim wsMrp As Worksheet, oldRemarksMrp As Object
    Dim useBnM() As Boolean, useBnW() As Boolean
    Dim outRowsMrp As Long, outArrMrp As Variant, formArrMrp As Variant
    Dim mergeMrp As Object, rGap As Long, rOrd As Long, erGap As Long, erOrd As Long
    Dim baseRMrp As Long, bomErMrp() As Long

    projCode = Trim$(projCode)
    filterProj = (Len(projCode) > 0)

    LogStage "读取旧备注"
    Set oldRemarks = 读取旧备注(wsDst)
    LogStage "旧备注 n=" & oldRemarks.Count

    On Error Resume Next
    Set wsMrp = ThisWorkbook.Worksheets(MRP_SHEET)
    On Error GoTo 0
    If wsMrp Is Nothing Then
        Set wsMrp = ThisWorkbook.Worksheets.Add(After:=wsDst)
        wsMrp.name = MRP_SHEET
    End If
    Set oldRemarksMrp = 读取旧备注(wsMrp)
    LogStage "MRP旧备注 n=" & oldRemarksMrp.Count

    LogStage "读行数"
    显示全部行 wsSrc
    lastRow = 最后数据行(wsSrc, COL_MAT_TYPE)
    lastCol = wsSrc.UsedRange.Column + wsSrc.UsedRange.Columns.Count - 1
    If lastRow < 3 Then Err.Raise vbObjectError + 1, , "需求汇总无数据"

    LogStage "识别日期列 lastRow=" & lastRow & " lastCol=" & lastCol
    识别日期列 wsSrc, lastCol, optM, optW, bnM, bnW, hdrM, hdrW
    mCnt = 安全UBound(optM)
    wCnt = 安全UBound(optW)
    LogStage "日期列 mCnt=" & mCnt & " wCnt=" & wCnt
    If mCnt = 0 And wCnt = 0 Then Err.Raise vbObjectError + 2, , "未识别到日期/时间范围列"

    lastCol = CLng(Application.Max(lastCol, COL_TOTAL))
    lastCol = CLng(Application.Max(lastCol, 最大列号(optM)))
    lastCol = CLng(Application.Max(lastCol, 最大列号(optW)))
    lastCol = CLng(Application.Max(lastCol, 最大列号(bnM)))
    lastCol = CLng(Application.Max(lastCol, 最大列号(bnW)))

    LogStage "读取需求汇总数组"
    src = wsSrc.Range(wsSrc.Cells(1, 1), wsSrc.Cells(lastRow, lastCol)).Value2

    Set bomMap = CreateObject("Scripting.Dictionary"): bomMap.CompareMode = 1
    Set altMembers = CreateObject("Scripting.Dictionary"): altMembers.CompareMode = 1
    Set modelQty = CreateObject("Scripting.Dictionary"): modelQty.CompareMode = 1
    Set orderKeys = CreateObject("Scripting.Dictionary"): orderKeys.CompareMode = 1

    ReDim pBom(1 To lastRow): ReDim pAlt(1 To lastRow)
    ReDim pVer(1 To lastRow): ReDim pPart(1 To lastRow)
    ReDim pDesc(1 To lastRow): ReDim pSupp(1 To lastRow)
    ReDim pProj(1 To lastRow): ReDim pModel(1 To lastRow)
    ReDim pProjCnt(1 To lastRow): ReDim pTotal(1 To lastRow)
    ReDim dProj(1 To lastRow): ReDim dModel(1 To lastRow)
    ReDim dSupp(1 To lastRow): ReDim dVer(1 To lastRow): ReDim dPart(1 To lastRow)
    If mCnt > 0 Then ReDim pOptM(1 To lastRow, 1 To mCnt): ReDim pBnM(1 To lastRow, 1 To mCnt)
    If wCnt > 0 Then ReDim pOptW(1 To lastRow, 1 To wCnt): ReDim pBnW(1 To lastRow, 1 To wCnt)
    n = 0

    LogStage "BOM汇总" & IIf(filterProj, " proj=" & projCode, " proj=ALL")
    For r = 3 To lastRow
        If 文本(src(r, COL_MAT_TYPE)) = matType Then
            If filterProj Then
                rowProj = 文本(src(r, COL_PROJ_CODE))
                If StrComp(rowProj, projCode, vbTextCompare) <> 0 Then GoTo NextSrcRow
            End If
            bom = 文本(src(r, COL_BOM))
            If Len(bom) > 0 Then
                If bomMap.Exists(bom) Then
                    idx = CLng(bomMap(bom))
                Else
                    n = n + 1: idx = n
                    bomMap.Add bom, idx
                    pBom(idx) = bom
                    pAlt(idx) = 文本(src(r, COL_BIG_ALT))
                    pVer(idx) = 文本(src(r, COL_VER))
                    pPart(idx) = 文本(src(r, COL_PART_TYPE))
                    pDesc(idx) = 文本(src(r, COL_DESC))
                    pSupp(idx) = 文本(src(r, COL_SUPPLIER))
                    Set dProj(idx) = CreateObject("Scripting.Dictionary"): dProj(idx).CompareMode = 1
                    Set dModel(idx) = CreateObject("Scripting.Dictionary"): dModel(idx).CompareMode = 1
                    Set dSupp(idx) = CreateObject("Scripting.Dictionary"): dSupp(idx).CompareMode = 1
                    Set dVer(idx) = CreateObject("Scripting.Dictionary"): dVer(idx).CompareMode = 1
                    Set dPart(idx) = CreateObject("Scripting.Dictionary"): dPart(idx).CompareMode = 1
                    orderKeys.Add bom, n   ' 首次出现顺序
                End If

                alt = 文本(src(r, COL_BIG_ALT))
                If Len(pAlt(idx)) = 0 And Len(alt) > 0 Then
                    迁移替代组成员 altMembers, "B:" & bom, "A:" & alt
                    pAlt(idx) = alt
                ElseIf Len(pAlt(idx)) = 0 Then
                    pAlt(idx) = alt
                End If
                字典追加 dProj(idx), 文本(src(r, COL_PROJECT))
                追加机种 dModel(idx), 文本(src(r, COL_MODEL))
                字典追加 dSupp(idx), 文本(src(r, COL_SUPPLIER))
                字典追加 dVer(idx), 文本(src(r, COL_VER))
                字典追加 dPart(idx), 文本(src(r, COL_PART_TYPE))

                qty = 数字(src(r, COL_TOTAL))
                pTotal(idx) = pTotal(idx) + qty
                ' 新旧料：机种名用整串与机种信息匹配，不截断逗号
                modelRaw = 文本(src(r, COL_MODEL))
                If modelRaw <> "" Then
                    mk = bom & vbTab & modelRaw
                    If modelQty.Exists(mk) Then
                        modelQty(mk) = CDbl(modelQty(mk)) + qty
                    Else
                        modelQty.Add mk, qty
                    End If
                End If

                gKey = IIf(Len(pAlt(idx)) > 0, "A:" & pAlt(idx), "B:" & bom)
                If Not altMembers.Exists(gKey) Then
                    Set dMem = CreateObject("Scripting.Dictionary")
                    dMem.CompareMode = 1
                    altMembers.Add gKey, dMem
                End If
                If Not altMembers(gKey).Exists(bom) Then altMembers(gKey).Add bom, True

                For i = 1 To mCnt
                    If optM(i) > 0 Then pOptM(idx, i) = pOptM(idx, i) + 数字(src(r, optM(i)))
                    If bnM(i) > 0 Then pBnM(idx, i) = pBnM(idx, i) + 数字(src(r, bnM(i)))
                Next i
                For i = 1 To wCnt
                    If optW(i) > 0 Then pOptW(idx, i) = pOptW(idx, i) + 数字(src(r, optW(i)))
                    If bnW(i) > 0 Then pBnW(idx, i) = pBnW(idx, i) + 数字(src(r, bnW(i)))
                Next i
            End If
        End If
NextSrcRow:
    Next r
    If n = 0 Then
        If filterProj Then
            Err.Raise vbObjectError + 3, , "物料类型【" & matType & "】+项目代码【" & projCode & "】无匹配 BOM"
        Else
            Err.Raise vbObjectError + 3, , "物料类型【" & matType & "】无匹配 BOM"
        End If
    End If

    ' 字典 -> 拼接文本（避免 InStr 超长溢出）
    For idx = 1 To n
        pProj(idx) = 字典拼接(dProj(idx))
        pProjCnt(idx) = dProj(idx).Count
        pModel(idx) = 字典拼接(dModel(idx))
        pSupp(idx) = 字典拼接(dSupp(idx))
        If dVer(idx).Count > 0 Then pVer(idx) = 字典拼接(dVer(idx))
        If dPart(idx).Count > 0 Then pPart(idx) = 字典拼接(dPart(idx))
    Next idx

    LogStage "机种新旧料 n=" & n
    Set modelMp = 读取机种量产(matType)
    LogStage "读库存"
    Set invMap = 读取库存()
    LogStage "读到料计划"
    Set planMap = 读取到料计划()

    ReDim yesQty(1 To n)
    For Each mk In modelQty.Keys
        partsMK = Split(CStr(mk), vbTab)
        If UBound(partsMK) >= 1 Then
            bom = partsMK(0)
            modelName = partsMK(1)
            If bomMap.Exists(bom) Then
                idx = CLng(bomMap(bom))
                mp = 取量产标记(modelMp, modelName)
                If mp = "是" Then
                    yesQty(idx) = yesQty(idx) + CDbl(modelQty(mk))
                End If
            End If
        End If
    Next mk

    LogStage "排序与预估行"
    ReDim sortArr(1 To n)
    For idx = 1 To n
        sortArr(idx) = IIf(Len(pAlt(idx)) > 0, "A" & pAlt(idx), "Z" & pBom(idx)) & _
                       Chr$(1) & Right$("000000" & CStr(orderKeys(pBom(idx))), 6) & _
                       Chr$(1) & pBom(idx) & Chr$(1) & CStr(idx)
    Next idx
    QuickSort sortArr, 1, n

    ' 预估输出行，并记下每颗料 L 列所在 Excel 行（光学投产行）
    ReDim bomEr(1 To n)
    outRows = 0
    For i = 1 To n
        idx = CLng(Split(sortArr(i), Chr$(1))(3))
        gKey = IIf(Len(pAlt(idx)) > 0, "A:" & pAlt(idx), "B:" & pBom(idx))
        If Not altMembers.Exists(gKey) Then
            Set dMem = CreateObject("Scripting.Dictionary")
            dMem.CompareMode = 1
            dMem.Add pBom(idx), True
            altMembers.Add gKey, dMem
        End If
        memCnt = 1   ' 到料计划只出本料号，不算替代料
        bomEr(idx) = outRows + 3   ' 数据从第3行起，rOpt = baseR+1
        outRows = outRows + 2 + memCnt + 4
    Next i

    outCols = 16 + mCnt + 1 + 1 + wCnt   ' A留空..P + 月 + TOTAL + 空列 + 周
    colStart = 17
    cMonth1 = 17
    cTotal = 16 + mCnt + 1
    cGap = 16 + mCnt + 2
    cWeek1 = 16 + mCnt + 3
    ReDim outArr(1 To outRows, 1 To outCols)
    ReDim formArr(1 To outRows, 1 To outCols)
    Set mergeRanges = CreateObject("Scripting.Dictionary")

    LogStage "写结果表 outRows=" & outRows & " outCols=" & outCols
    baseR = 0
    On Error GoTo FillEH
    For i = 1 To n
        idx = CLng(Split(sortArr(i), Chr$(1))(3))
        gKey = IIf(Len(pAlt(idx)) > 0, "A:" & pAlt(idx), "B:" & pBom(idx))
        If Not altMembers.Exists(gKey) Then
            Set dMem = CreateObject("Scripting.Dictionary")
            dMem.CompareMode = 1
            dMem.Add pBom(idx), True
            altMembers.Add gKey, dMem
        End If
        memCnt = 1   ' 到料计划只出本料号，缺口也只加这一行

        newOld = 判定新旧料(yesQty(idx), pTotal(idx))
        shareFlag = IIf(pProjCnt(idx) <= 1, "专用", "公用")
        inv = 取库存(pBom(idx), invMap)

        rOpt = baseR + 1
        rBn = baseR + 2
        rPlan1 = baseR + 3
        rPlan2 = baseR + 2 + memCnt
        rGapOpt = rPlan2 + 1
        rGapBn = rPlan2 + 2
        rOrdOpt = rPlan2 + 3
        rOrdBn = rPlan2 + 4
        blockRows = 2 + memCnt + 4

        ' --- 光学投产-DP ---
        填固定列 outArr, rOpt, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "光学投产-DP"
        For j = 1 To mCnt
            If mCnt > 0 Then outArr(rOpt, 16 + j) = pOptM(idx, j)
        Next j
        For j = 1 To wCnt
            outArr(rOpt, 16 + mCnt + 2 + j) = pOptW(idx, j)
        Next j

        ' --- 瓶颈分配-物料 ---
        填固定列 outArr, rBn, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "瓶颈分配-物料"
        For j = 1 To mCnt
            outArr(rBn, 16 + j) = pBnM(idx, j)
        Next j
        For j = 1 To wCnt
            outArr(rBn, 16 + mCnt + 2 + j) = pBnW(idx, j)
        Next j

        ' --- 到料计划：只填本料号一行（不算替代料） ---
        填固定列 outArr, rPlan1, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "到料计划-" & pBom(idx)
        填到料行 outArr, rPlan1, pBom(idx), planMap, hdrM, hdrW, mCnt, wCnt

        ' --- 缺口：L~O 填库存；月/周/TOTAL 用公式，改到料或库存会自动重算 ---
        填固定列 outArr, rGapOpt, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "投产缺口-光学投产-DP"
        填固定列 outArr, rGapBn, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "投产缺口-瓶颈分配-物料"
        填固定列 outArr, rOrdOpt, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "订单缺口-光学投产-DP"
        填固定列 outArr, rOrdBn, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "订单缺口-瓶颈分配-物料"

        noteKeep = 取旧备注(oldRemarks, pBom(idx), pAlt(idx))
        If Len(noteKeep) > 0 Then
            For rr = rOpt To rOrdBn
                outArr(rr, 2) = noteKeep
            Next rr
        End If

        erOpt = rOpt + 2: erBn = rBn + 2
        erPlan1 = rPlan1 + 2: erPlan2 = rPlan2 + 2
        stockL = "$L$" & erOpt
        stockPO = "($L$" & erOpt & "+$M$" & erOpt & "+$N$" & erOpt & ")"
        If mCnt > 0 Then
            colFrom = ColLetter(cMonth1)
            colTo = ColLetter(cTotal - 1)
            formArr(rOpt, cTotal) = "=SUM(" & colFrom & erOpt & ":" & colTo & erOpt & ")"
            formArr(rBn, cTotal) = "=SUM(" & colFrom & erBn & ":" & colTo & erBn & ")"
            For rr = rPlan1 To rPlan2
                formArr(rr, cTotal) = "=SUM(" & colFrom & (rr + 2) & ":" & colTo & (rr + 2) & ")"
            Next rr
            formArr(rGapOpt, cTotal) = 缺口公式(True, stockL, erOpt, erPlan1, erPlan2, cMonth1, cTotal - 1)
            formArr(rGapBn, cTotal) = 缺口公式(True, stockL, erBn, erPlan1, erPlan2, cMonth1, cTotal - 1)
            formArr(rOrdOpt, cTotal) = 缺口公式(False, stockPO, erOpt, erPlan1, erPlan2, cMonth1, cTotal - 1)
            formArr(rOrdBn, cTotal) = 缺口公式(False, stockPO, erBn, erPlan1, erPlan2, cMonth1, cTotal - 1)
            For cOut = cMonth1 To cTotal - 1
                formArr(rGapOpt, cOut) = 缺口公式(True, stockL, erOpt, erPlan1, erPlan2, cMonth1, cOut)
                formArr(rGapBn, cOut) = 缺口公式(True, stockL, erBn, erPlan1, erPlan2, cMonth1, cOut)
                formArr(rOrdOpt, cOut) = 缺口公式(False, stockPO, erOpt, erPlan1, erPlan2, cMonth1, cOut)
                formArr(rOrdBn, cOut) = 缺口公式(False, stockPO, erBn, erPlan1, erPlan2, cMonth1, cOut)
            Next cOut
        End If
        If wCnt > 0 Then
            For cOut = cWeek1 To outCols
                formArr(rGapOpt, cOut) = 缺口公式(True, stockL, erOpt, erPlan1, erPlan2, cWeek1, cOut)
                formArr(rGapBn, cOut) = 缺口公式(True, stockL, erBn, erPlan1, erPlan2, cWeek1, cOut)
                formArr(rOrdOpt, cOut) = 缺口公式(False, stockPO, erOpt, erPlan1, erPlan2, cWeek1, cOut)
                formArr(rOrdBn, cOut) = 缺口公式(False, stockPO, erBn, erPlan1, erPlan2, cWeek1, cOut)
            Next cOut
        End If

        baseR = baseR + blockRows
        mergeRanges.Add CStr(rOpt) & "-" & CStr(rOrdBn), True
    Next i
    On Error GoTo 0

    LogStage "写结果表-调用写入"
    写入结果表 wsDst, outArr, formArr, hdrM, hdrW, mCnt, wCnt, matType, outRows, outCols, mergeRanges, DST_SHEET

    '---------- 同一次生成：MRP总需求（缺口合并 + 前6月瓶颈/其后DP） ----------
    LogStage "MRP-判定瓶颈窗口"
    判定瓶颈窗口 hdrM, hdrW, mCnt, wCnt, useBnM, useBnW

    ReDim bomErMrp(1 To n)
    outRowsMrp = 0
    For i = 1 To n
        idx = CLng(Split(sortArr(i), Chr$(1))(3))
        bomErMrp(idx) = outRowsMrp + 3
        outRowsMrp = outRowsMrp + 5   ' 光学 / 瓶颈 / 到料 / 投产缺口 / 订单缺口
    Next i
    ReDim outArrMrp(1 To outRowsMrp, 1 To outCols)
    ReDim formArrMrp(1 To outRowsMrp, 1 To outCols)
    Set mergeMrp = CreateObject("Scripting.Dictionary")

    LogStage "MRP-填块 outRows=" & outRowsMrp
    baseRMrp = 0
    On Error GoTo FillEH
    For i = 1 To n
        idx = CLng(Split(sortArr(i), Chr$(1))(3))
        memCnt = 1
        newOld = 判定新旧料(yesQty(idx), pTotal(idx))
        shareFlag = IIf(pProjCnt(idx) <= 1, "专用", "公用")
        inv = 取库存(pBom(idx), invMap)

        rOpt = baseRMrp + 1
        rBn = baseRMrp + 2
        rPlan1 = baseRMrp + 3
        rPlan2 = rPlan1
        rGap = baseRMrp + 4
        rOrd = baseRMrp + 5

        填固定列 outArrMrp, rOpt, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "光学投产-DP"
        For j = 1 To mCnt
            If mCnt > 0 Then outArrMrp(rOpt, 16 + j) = pOptM(idx, j)
        Next j
        For j = 1 To wCnt
            outArrMrp(rOpt, 16 + mCnt + 2 + j) = pOptW(idx, j)
        Next j

        填固定列 outArrMrp, rBn, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "瓶颈分配-物料"
        For j = 1 To mCnt
            outArrMrp(rBn, 16 + j) = pBnM(idx, j)
        Next j
        For j = 1 To wCnt
            outArrMrp(rBn, 16 + mCnt + 2 + j) = pBnW(idx, j)
        Next j

        填固定列 outArrMrp, rPlan1, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "到料计划-" & pBom(idx)
        填到料行 outArrMrp, rPlan1, pBom(idx), planMap, hdrM, hdrW, mCnt, wCnt

        填固定列 outArrMrp, rGap, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "投产缺口"
        填固定列 outArrMrp, rOrd, matType, newOld, shareFlag, pModel(idx), pAlt(idx), pBom(idx), _
                 pVer(idx), pPart(idx), pDesc(idx), pSupp(idx), inv, "订单缺口"

        noteKeep = 取旧备注(oldRemarksMrp, pBom(idx), pAlt(idx))
        If Len(noteKeep) > 0 Then
            For rr = rOpt To rOrd
                outArrMrp(rr, 2) = noteKeep
            Next rr
        End If

        erOpt = rOpt + 2: erBn = rBn + 2
        erPlan1 = rPlan1 + 2: erPlan2 = rPlan2 + 2
        erGap = rGap + 2: erOrd = rOrd + 2
        stockL = "$L$" & erOpt
        stockPO = "($L$" & erOpt & "+$M$" & erOpt & "+$N$" & erOpt & ")"
        If mCnt > 0 Then
            colFrom = ColLetter(cMonth1)
            colTo = ColLetter(cTotal - 1)
            formArrMrp(rOpt, cTotal) = "=SUM(" & colFrom & erOpt & ":" & colTo & erOpt & ")"
            formArrMrp(rBn, cTotal) = "=SUM(" & colFrom & erBn & ":" & colTo & erBn & ")"
            formArrMrp(rPlan1, cTotal) = "=SUM(" & colFrom & erPlan1 & ":" & colTo & erPlan1 & ")"
            formArrMrp(rGap, cTotal) = 混合缺口公式(True, stockL, erBn, erOpt, erPlan1, erPlan2, cMonth1, cTotal - 1, useBnM, mCnt)
            formArrMrp(rOrd, cTotal) = 混合缺口公式(False, stockPO, erBn, erOpt, erPlan1, erPlan2, cMonth1, cTotal - 1, useBnM, mCnt)
            For cOut = cMonth1 To cTotal - 1
                formArrMrp(rGap, cOut) = 混合缺口公式(True, stockL, erBn, erOpt, erPlan1, erPlan2, cMonth1, cOut, useBnM, mCnt)
                formArrMrp(rOrd, cOut) = 混合缺口公式(False, stockPO, erBn, erOpt, erPlan1, erPlan2, cMonth1, cOut, useBnM, mCnt)
            Next cOut
        End If
        If wCnt > 0 Then
            For cOut = cWeek1 To outCols
                formArrMrp(rGap, cOut) = 混合缺口公式(True, stockL, erBn, erOpt, erPlan1, erPlan2, cWeek1, cOut, useBnW, wCnt)
                formArrMrp(rOrd, cOut) = 混合缺口公式(False, stockPO, erBn, erOpt, erPlan1, erPlan2, cWeek1, cOut, useBnW, wCnt)
            Next cOut
        End If

        baseRMrp = baseRMrp + 5
        mergeMrp.Add CStr(rOpt) & "-" & CStr(rOrd), True
    Next i
    On Error GoTo 0

    LogStage "写MRP总需求-调用写入"
    写入结果表 wsMrp, outArrMrp, formArrMrp, hdrM, hdrW, mCnt, wCnt, matType, outRowsMrp, outCols, mergeMrp, MRP_SHEET
    Exit Sub
FillEH:
    gStage = "填块失败 i=" & i & " #" & Err.Number & " " & Err.Description
    Err.Raise Err.Number, "执行汇总", gStage
End Sub

' 从运行日当月起共 BN_MONTHS 个月（含当月）→ True=取瓶颈；否则取光学DP
Private Sub 判定瓶颈窗口(ByRef hdrM As Variant, ByRef hdrW As Variant, _
                         ByVal mCnt As Long, ByVal wCnt As Long, _
                         ByRef useBnM() As Boolean, ByRef useBnW() As Boolean)
    Dim bnSet As Object
    Dim d0 As Date, i As Long, m As Long, y As Long, ym As Long
    Dim prevM As Long, weekY As Long, anchorY As Long, hdr As String

    Set bnSet = CreateObject("Scripting.Dictionary")
    d0 = DateSerial(Year(Date), Month(Date), 1)
    For i = 0 To BN_MONTHS - 1
        ym = Year(DateAdd("m", i, d0)) * 12& + Month(DateAdd("m", i, d0))
        If Not bnSet.Exists(CStr(ym)) Then bnSet.Add CStr(ym), True
    Next i

    If mCnt > 0 Then
        ReDim useBnM(1 To mCnt)
        For i = 1 To mCnt
            useBnM(i) = False
            hdr = CStr(hdrM(1, i) & "")
            If 解析年月键(hdr, m, y) Then
                useBnM(i) = bnSet.Exists(CStr(y * 12& + m))
            ElseIf 解析月年(Trim$(hdr), m, y) Then
                useBnM(i) = bnSet.Exists(CStr(y * 12& + m))
            End If
        Next i
    Else
        ReDim useBnM(1 To 1)
        useBnM(1) = False
    End If

    anchorY = Year(d0)
    If mCnt > 0 Then
        hdr = CStr(hdrM(1, 1) & "")
        If 解析年月键(hdr, m, y) Then
            anchorY = y
        ElseIf 解析月年(Trim$(hdr), m, y) Then
            anchorY = y
        End If
    End If

    If wCnt > 0 Then
        ReDim useBnW(1 To wCnt)
        prevM = 0
        weekY = anchorY
        For i = 1 To wCnt
            useBnW(i) = False
            m = 周头月份(CStr(hdrW(1, i) & ""))
            If m >= 1 And m <= 12 Then
                If prevM > 0 And m < prevM Then weekY = weekY + 1
                prevM = m
                useBnW(i) = bnSet.Exists(CStr(weekY * 12& + m))
            End If
        Next i
    Else
        ReDim useBnW(1 To 1)
        useBnW(1) = False
    End If
End Sub

' 累计缺口：区间内各列按 useBn 分别引用瓶颈行/光学行
Private Function 混合缺口公式(ByVal withPlan As Boolean, ByVal stockExpr As String, _
                              ByVal erBn As Long, ByVal erOpt As Long, _
                              ByVal erPlan1 As Long, ByVal erPlan2 As Long, _
                              ByVal cFrom As Long, ByVal cTo As Long, _
                              ByRef useBn() As Boolean, ByVal flagCnt As Long) As String
    Dim demand As String, planPart As String
    Dim i0 As Long, i1 As Long, idx As Long, er As Long
    Dim a As String, b As String, part As String, curBn As Boolean

    If cTo < cFrom Or flagCnt <= 0 Then
        混合缺口公式 = "=" & stockExpr
        Exit Function
    End If

    demand = ""
    i0 = cFrom
    Do While i0 <= cTo
        idx = i0 - cFrom + 1
        If idx < 1 Then idx = 1
        If idx > flagCnt Then idx = flagCnt
        curBn = useBn(idx)
        i1 = i0
        Do While i1 < cTo
            idx = (i1 + 1) - cFrom + 1
            If idx < 1 Then idx = 1
            If idx > flagCnt Then idx = flagCnt
            If useBn(idx) <> curBn Then Exit Do
            i1 = i1 + 1
        Loop
        If curBn Then er = erBn Else er = erOpt
        a = ColLetter(i0)
        b = ColLetter(i1)
        If i0 = i1 Then
            part = a & er
        Else
            part = "SUM($" & a & "$" & er & ":$" & b & "$" & er & ")"
        End If
        If Len(demand) = 0 Then
            demand = part
        Else
            demand = demand & "+" & part
        End If
        i0 = i1 + 1
    Loop

    If InStr(demand, "+") > 0 Or Left$(demand, 3) = "SUM" Then
        demand = "(" & demand & ")"
    End If

    a = ColLetter(cFrom)
    b = ColLetter(cTo)
    If withPlan Then
        planPart = "+SUM($" & a & "$" & erPlan1 & ":" & b & erPlan2 & ")"
    Else
        planPart = ""
    End If
    混合缺口公式 = "=" & stockExpr & "-" & demand & planPart
End Function

Private Sub 填固定列(ByRef outArr As Variant, ByVal rr As Long, _
                     ByVal matType As String, _
                     ByVal newOld As String, ByVal shareFlag As String, ByVal models As String, _
                     ByVal alt As String, ByVal bom As String, ByVal ver As String, _
                     ByVal partType As String, ByVal desc As String, ByVal supp As String, _
                     ByVal inv As Variant, ByVal pTitle As String)
    Dim lbInv As Long
    outArr(rr, 1) = ""                      ' A列留空
    outArr(rr, 2) = ""                      ' 备注手填，生成后按旧表写回
    outArr(rr, 3) = newOld
    outArr(rr, 4) = shareFlag
    outArr(rr, 5) = 安全文本(models)
    outArr(rr, 6) = 安全文本(alt)
    outArr(rr, 7) = 安全文本(bom)
    outArr(rr, 8) = 安全文本(ver)
    outArr(rr, 9) = 安全文本(partType)
    outArr(rr, 10) = 安全文本(desc)
    outArr(rr, 11) = 安全文本(supp)
    If IsArray(inv) Then
        lbInv = LBound(inv)
        If UBound(inv) >= lbInv Then outArr(rr, 12) = inv(lbInv)
        If UBound(inv) >= lbInv + 1 Then outArr(rr, 13) = inv(lbInv + 1)
        If UBound(inv) >= lbInv + 2 Then outArr(rr, 14) = inv(lbInv + 2)
        If UBound(inv) >= lbInv + 3 Then outArr(rr, 15) = inv(lbInv + 3)
    End If
    outArr(rr, 16) = pTitle
End Sub

' 生成前从当前「结果」表抓 B 列手填备注：按 BOM 主键，替代组兜底
Private Function 读取旧备注(ByVal ws As Worksheet) As Object
    Dim d As Object
    Dim lastR As Long, r As Long, rr As Long, r1 As Long, r2 As Long
    Dim arrB As Variant, arrF As Variant, arrG As Variant
    Dim note As String, bom As String, alt As String, lastBom As String
    Dim ma As Range

    Set d = CreateObject("Scripting.Dictionary")
    d.CompareMode = 1
    Set 读取旧备注 = d
    On Error GoTo Done
    If ws Is Nothing Then Exit Function
    lastR = ws.Cells(ws.Rows.Count, 7).End(xlUp).Row
    If lastR < 3 Then Exit Function

    arrB = ws.Range(ws.Cells(3, 2), ws.Cells(lastR, 2)).Value2
    arrF = ws.Range(ws.Cells(3, 6), ws.Cells(lastR, 6)).Value2
    arrG = ws.Range(ws.Cells(3, 7), ws.Cells(lastR, 7)).Value2
    If Not IsArray(arrB) Then
        note = 文本(arrB)
        bom = 文本(arrG)
        alt = 文本(arrF)
        If Len(note) > 0 And Len(bom) > 0 Then d.Add "B:" & bom, note
        If Len(note) > 0 And Len(alt) > 0 Then
            If Not d.Exists("A:" & alt) Then d.Add "A:" & alt, note
        End If
        Exit Function
    End If

    For r = 1 To UBound(arrB, 1)
        note = 文本(arrB(r, 1))
        If Len(note) = 0 Then GoTo NextNote
        r1 = r + 2
        r2 = r1
        If ws.Cells(r1, 2).MergeCells Then
            Set ma = ws.Cells(r1, 2).MergeArea
            r1 = ma.Row
            r2 = ma.Row + ma.Rows.Count - 1
            If r1 < 3 Then r1 = 3
            If r2 > lastR Then r2 = lastR
        End If
        lastBom = ""
        alt = 文本(arrF(r, 1))
        For rr = r1 To r2
            bom = 文本(arrG(rr - 2, 1))
            If Len(bom) > 0 Then lastBom = bom
            If Len(lastBom) > 0 Then
                If Not d.Exists("B:" & lastBom) Then d.Add "B:" & lastBom, note
            End If
            If Len(alt) = 0 Then alt = 文本(arrF(rr - 2, 1))
        Next rr
        If Len(alt) > 0 Then
            If Not d.Exists("A:" & alt) Then d.Add "A:" & alt, note
        End If
NextNote:
    Next r
Done:
End Function

Private Function 取旧备注(ByVal d As Object, ByVal bom As String, ByVal alt As String) As String
    取旧备注 = ""
    If d Is Nothing Then Exit Function
    If Len(bom) > 0 Then
        If d.Exists("B:" & bom) Then
            取旧备注 = CStr(d("B:" & bom))
            Exit Function
        End If
    End If
    If Len(alt) > 0 Then
        If d.Exists("A:" & alt) Then 取旧备注 = CStr(d("A:" & alt))
    End If
End Function

Private Function 缺口公式(ByVal withPlan As Boolean, ByVal stockExpr As String, _
                          ByVal erDemand As Long, ByVal erPlan1 As Long, ByVal erPlan2 As Long, _
                          ByVal cFrom As Long, ByVal cTo As Long) As String
    Dim a As String, b As String, demand As String
    a = ColLetter(cFrom)
    b = ColLetter(cTo)
    demand = "SUM($" & a & "$" & erDemand & ":" & b & erDemand & ")"
    If withPlan Then
        缺口公式 = "=" & stockExpr & "-" & demand & "+SUM($" & a & "$" & erPlan1 & ":" & b & erPlan2 & ")"
    Else
        缺口公式 = "=" & stockExpr & "-" & demand
    End If
End Function

Private Function EmptyInv() As Variant
    Dim a(1 To 4) As Double
    EmptyInv = a
End Function

Private Function 重建命名表(ByVal wsOld As Worksheet, ByVal nm As String) As Worksheet
    Dim wb As Workbook, wsNew As Worksheet, oldNm As String
    Set wb = wsOld.parent
    If Len(Trim$(nm)) = 0 Then nm = DST_SHEET
    oldNm = nm & "_old"
    On Error Resume Next
    wb.Worksheets(oldNm).Delete
    On Error GoTo 0
    On Error Resume Next
    wsOld.AutoFilterMode = False
    On Error GoTo 0
    wsOld.name = oldNm
    Set wsNew = wb.Worksheets.Add(After:=wsOld)
    wsNew.name = nm
    On Error Resume Next
    wsOld.Delete
    On Error GoTo 0
    Set 重建命名表 = wsNew
End Function

Private Function 重建结果表(ByVal wsOld As Worksheet) As Worksheet
    Set 重建结果表 = 重建命名表(wsOld, DST_SHEET)
End Function

Private Sub 写入结果表(ByRef ws As Worksheet, ByRef outArr As Variant, ByRef formArr As Variant, _
                       ByRef hdrM As Variant, ByRef hdrW As Variant, _
                       ByVal mCnt As Long, ByVal wCnt As Long, ByVal matType As String, _
                       ByVal outRows As Long, ByVal outCols As Long, _
                       ByVal mergeRanges As Object, Optional ByVal sheetName As String = "")
    Dim i As Long, hdr() As Variant
    Dim hdrRow As Long, dataRow0 As Long, lastData As Long
    Dim cMonth1 As Long, cTotal As Long, cGap As Long, cWeek1 As Long, cWeekN As Long
    Dim clrTeal As Long, clrGreen As Long, clrLime As Long, clrCyan As Long, clrYellow As Long, clrWhite As Long
    Dim r1 As Long, r2 As Long, c As Long, parts As Variant, k As Variant
    Dim rr As Long, nDate As Long, fRow As Variant

    If Len(Trim$(sheetName)) = 0 Then sheetName = DST_SHEET
    LogStage "写表[" & sheetName & "]-进入"
    hdrRow = 2
    dataRow0 = 2
    lastData = dataRow0 + outRows
    If lastData < hdrRow Then lastData = hdrRow

    ' 注意：RGB(255,255,0)=65535 赋给 Font.Color 会 Integer 溢出，黄字加一点蓝分量
    clrTeal = RGB(25, 107, 91)
    clrLime = RGB(112, 173, 71)
    clrCyan = RGB(0, 176, 240)
    clrGreen = RGB(84, 130, 53)
    clrYellow = RGB(255, 255, 1)      ' 近似黄，避免 65535 溢出
    clrWhite = RGB(255, 255, 255)

    LogStage "写表[" & sheetName & "]-重建"
    Set ws = 重建命名表(ws, sheetName)

    LogStage "写结果表-表头"
    ReDim hdr(1 To 1, 1 To outCols)
    hdr(1, 1) = ""
    hdr(1, 2) = "备注"
    hdr(1, 3) = "新旧料"
    hdr(1, 4) = "是否公用"
    hdr(1, 5) = "机种"
    hdr(1, 6) = "替代组"
    hdr(1, 7) = "BOM料号"
    hdr(1, 8) = "版本version"
    hdr(1, 9) = "Part Type"
    hdr(1, 10) = "描述" & Chr$(10) & "Description"
    hdr(1, 11) = "Suppier"
    hdr(1, 12) = "RD-总库存" & Chr$(10) & "多厂区"
    hdr(1, 13) = "RD-审核中的PRPO"
    hdr(1, 14) = "RD-执行中的PO"
    hdr(1, 15) = "RD OPOR"
    hdr(1, 16) = "指标"
    cMonth1 = 17
    For i = 1 To mCnt
        hdr(1, 16 + i) = hdrM(1, i)
    Next i
    cTotal = 16 + mCnt + 1
    hdr(1, cTotal) = "TOTAL"
    cGap = 16 + mCnt + 2
    hdr(1, cGap) = ""
    cWeek1 = 16 + mCnt + 3
    For i = 1 To wCnt
        hdr(1, cWeek1 - 1 + i) = hdrW(1, i)
    Next i
    cWeekN = outCols

    ws.Range(ws.Cells(hdrRow, 1), ws.Cells(hdrRow, outCols)).Value2 = hdr
    ' 月份标题沿用需求汇总的真实日期，显示格式保持 Aug-26；底层日期仍是每月1日
    Dim headerMonth As Long, headerYear As Long
    For i = 1 To mCnt
        If 解析年月键(CStr(hdrM(1, i)), headerMonth, headerYear) Then
            ws.Cells(hdrRow, 16 + i).Value2 = DateSerial(headerYear, headerMonth, 1)
            ws.Cells(hdrRow, 16 + i).NumberFormat = "mmm-yy"
        End If
    Next i
    If outRows > 0 Then
        LogStage "写结果表-数据行" & outRows
        ws.Range(ws.Cells(dataRow0 + 1, 1), ws.Cells(lastData, outCols)).Value2 = outArr
    End If

    ' 表外白底无框；月+TOTAL 一块、周一块，中间空列留白无框
    LogStage "写结果表-格式边框"
    With ws.Range(ws.Cells(1, 1), ws.Cells(lastData + 60, outCols + 20))
        .Interior.Color = clrWhite
        .Borders.LineStyle = xlNone
    End With
    LogStage "写结果表-格式表头"
    With ws.Range(ws.Cells(hdrRow, 2), ws.Cells(lastData, cTotal))
        .Font.name = "微软雅黑"
        .Font.Size = 9
        .VerticalAlignment = xlCenter
        .HorizontalAlignment = xlCenter
        .Borders.LineStyle = xlContinuous
        .Borders.Weight = xlThin
        .Borders.ColorIndex = 1
    End With
    If wCnt > 0 Then
        With ws.Range(ws.Cells(hdrRow, cWeek1), ws.Cells(lastData, cWeekN))
            .Font.name = "微软雅黑"
            .Font.Size = 9
            .VerticalAlignment = xlCenter
            .HorizontalAlignment = xlCenter
            .Borders.LineStyle = xlContinuous
            .Borders.Weight = xlThin
            .Borders.ColorIndex = 1
        End With
    End If
    With ws.Range(ws.Cells(hdrRow, 2), ws.Cells(hdrRow, cTotal))
        .WrapText = True
    End With
    If wCnt > 0 Then
        With ws.Range(ws.Cells(hdrRow, cWeek1), ws.Cells(hdrRow, cWeekN))
            .WrapText = True
        End With
    End If
    ' 月/周之间的空列：白底、无框、无表头色
    With ws.Range(ws.Cells(1, cGap), ws.Cells(lastData, cGap))
        .Interior.Color = clrWhite
        .Borders.LineStyle = xlNone
        .Value2 = ""
    End With

    With ws.Range(ws.Cells(hdrRow, 2), ws.Cells(hdrRow, 11))
        .Interior.Color = clrTeal
        .Font.Color = clrYellow
    End With
    With ws.Range(ws.Cells(hdrRow, 12), ws.Cells(hdrRow, 14))
        .Interior.Color = clrLime
        .Font.Color = clrYellow
        .Font.Bold = True
    End With
    With ws.Cells(hdrRow, 15)
        .Interior.Color = clrCyan
        .Font.Color = clrYellow
        .Font.Bold = True
    End With
    With ws.Cells(hdrRow, 16)
        .Interior.Color = clrTeal
        .Font.Color = clrYellow
        .Font.Bold = True
    End With
    With ws.Range(ws.Cells(hdrRow, cMonth1), ws.Cells(hdrRow, cTotal))
        .Interior.Color = clrGreen
        .Font.Color = clrWhite
    End With
    If wCnt > 0 Then
        With ws.Range(ws.Cells(hdrRow, cWeek1), ws.Cells(hdrRow, cWeekN))
            .Interior.Color = clrTeal
            .Font.Color = clrWhite
        End With
    End If

    ws.Rows(1).RowHeight = 18
    ws.Rows(hdrRow).RowHeight = 32

    If outRows > 0 Then
        应用负数红色格式 ws, dataRow0 + 1, lastData, outCols
    End If

    LogStage "写结果表-公式"
    If outRows > 0 Then
        nDate = outCols - 16
        For rr = 1 To outRows
            If InStr(1, CStr(outArr(rr, 16) & ""), "缺口") > 0 Then
                ReDim fRow(1 To 1, 1 To nDate)
                For c = 17 To outCols
                    If Len(CStr(formArr(rr, c) & "")) > 0 Then
                        fRow(1, c - 16) = CStr(formArr(rr, c))
                    Else
                        fRow(1, c - 16) = ""
                    End If
                Next c
                ws.Range(ws.Cells(dataRow0 + rr, 17), ws.Cells(dataRow0 + rr, outCols)).Formula = fRow
            ElseIf mCnt > 0 Then
                If Len(CStr(formArr(rr, cTotal) & "")) > 0 Then
                    ws.Cells(dataRow0 + rr, cTotal).Formula = CStr(formArr(rr, cTotal))
                End If
            End If
        Next rr
    End If

    ws.Columns("A").ColumnWidth = 3
    ws.Columns("B").ColumnWidth = 10
    ws.Columns("C:F").ColumnWidth = 12
    ws.Columns("G").ColumnWidth = 16
    ws.Columns("H:I").ColumnWidth = 12
    ws.Columns("J:K").ColumnWidth = 24
    ws.Columns("L:O").ColumnWidth = 12
    ws.Columns("P").ColumnWidth = 28
    ws.Range(ws.Cells(hdrRow + 1, 16), ws.Cells(lastData, 16)).HorizontalAlignment = xlLeft
    If cGap >= 1 And cGap <= outCols Then ws.Columns(cGap).ColumnWidth = 4

    ' 公式写入后再次清掉间隔列框线
    With ws.Range(ws.Cells(1, cGap), ws.Cells(lastData, cGap))
        .Interior.Color = clrWhite
        .Borders.LineStyle = xlNone
        .Value2 = ""
    End With

    LogStage "写结果表-格式合并"
    ' 先每行写满值，再在临时表合并，只把合并格式刷回。底层格子仍有料号，筛选能出整块、下拉也能全选。
    On Error Resume Next
    格式合并保留原值 ws, outArr, mergeRanges, dataRow0, outRows, lastData
    If Err.Number <> 0 Then
        LogStage "格式合并失败 #" & Err.Number & " " & Err.Description
        Err.Clear
    End If
    On Error GoTo 0
    ' 合并粘贴格式可能把字体锁成黑色，盖掉 [Red]；合并后再设一次并恢复自动色
    If outRows > 0 Then
        应用负数红色格式 ws, dataRow0 + 1, lastData, outCols
    End If

    On Error Resume Next
    If ws.FilterMode Then ws.ShowAllData
    ws.AutoFilterMode = False
    ws.Range(ws.Cells(hdrRow, 2), ws.Cells(lastData, outCols)).AutoFilter
    ws.Activate
    ActiveWindow.DisplayGridlines = False
    If Application.Visible Then
        ActiveWindow.FreezePanes = False
        ActiveWindow.SplitColumn = 0
        ActiveWindow.SplitRow = 2
        ActiveWindow.FreezePanes = True
    End If
    On Error GoTo 0
    LogStage "写结果表-完成"
End Sub

Private Sub 应用负数红色格式(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal outCols As Long)
    Dim c As Long, fmt As String
    If r2 < r1 Then Exit Sub
    fmt = "#,##0;[Red]-#,##0;0"
    ' 按列设置，避免大范围含合并单元格时失败
    For c = 12 To 15
        ws.Range(ws.Cells(r1, c), ws.Cells(r2, c)).NumberFormat = fmt
    Next c
    For c = 17 To outCols
        ws.Range(ws.Cells(r1, c), ws.Cells(r2, c)).NumberFormat = fmt
    Next c
End Sub

Private Sub 格式合并保留原值(ByVal ws As Worksheet, ByRef outArr As Variant, _
                              ByVal mergeRanges As Object, ByVal dataRow0 As Long, _
                              ByVal outRows As Long, ByVal lastData As Long)
    Dim wsTemp As Worksheet, src As Range
    Dim k As Variant, parts As Variant
    Dim r1 As Long, r2 As Long, c As Long, rr As Long, startR As Long
    Dim tR1 As Long, tR2 As Long

    Dim n As Long
    If outRows < 2 Then Exit Sub

    LogStage "格式合并-复制临时表"
    Set src = ws.Range(ws.Cells(dataRow0 + 1, 2), ws.Cells(lastData, 15))
    Set wsTemp = ThisWorkbook.Worksheets.Add
    src.Copy wsTemp.Range("A1")
    Application.CutCopyMode = False

    On Error Resume Next
    ' G~O：按单颗 BOM 块合并（临时表列号 = 原列号-1）
    n = 0
    If Not mergeRanges Is Nothing Then
        LogStage "格式合并-BOM块 n=" & mergeRanges.Count
        For Each k In mergeRanges.Keys
            parts = Split(CStr(k), "-")
            tR1 = CLng(parts(0))
            tR2 = CLng(parts(1))
            If tR2 > tR1 Then
                For c = 6 To 14
                    wsTemp.Range(wsTemp.Cells(tR1, c), wsTemp.Cells(tR2, c)).Merge
                Next c
            End If
            n = n + 1
            If n Mod 200 = 0 Then
                DoEvents
                LogStage "格式合并-BOM " & n
            End If
        Next k
    End If
    LogStage "格式合并-替代组列"
    ' B~F：同一替代组且该列值相同
    For c = 1 To 5
        startR = 1
        For rr = 2 To outRows + 1
            If rr > outRows Then
                If outRows > startR Then
                    wsTemp.Range(wsTemp.Cells(startR, c), wsTemp.Cells(outRows, c)).Merge
                End If
            ElseIf Not 同组同值(outArr, rr, rr - 1, c + 1) Then
                If (rr - 1) > startR Then
                    wsTemp.Range(wsTemp.Cells(startR, c), wsTemp.Cells(rr - 1, c)).Merge
                End If
                startR = rr
            End If
        Next rr
    Next c
    On Error GoTo 0

    LogStage "格式合并-刷回格式"
    wsTemp.Range(wsTemp.Cells(1, 1), wsTemp.Cells(outRows, 14)).Copy
    src.PasteSpecial xlPasteFormats
    Application.CutCopyMode = False
    Application.DisplayAlerts = False
    wsTemp.Delete
    LogStage "格式合并-完成"
End Sub

Private Function 同组同值(ByRef data As Variant, ByVal r As Long, ByVal prevR As Long, ByVal col As Long) As Boolean
    If 替代组身份(data, r) <> 替代组身份(data, prevR) Then
        同组同值 = False
        Exit Function
    End If
    同组同值 = (文本(data(r, col)) = 文本(data(prevR, col)))
End Function

Private Function 替代组身份(ByRef data As Variant, ByVal r As Long) As String
    Dim a As String
    a = 文本(data(r, 6))
    If a = "" Then
        替代组身份 = "B:" & 文本(data(r, 7))
    Else
        替代组身份 = "A:" & a
    End If
End Function

Private Function 安全UBound(ByVal arr As Variant) As Long
    On Error GoTo EmptyArr
    If Not IsArray(arr) Then
        安全UBound = 0
        Exit Function
    End If
    If UBound(arr) < LBound(arr) Then
        安全UBound = 0
    Else
        安全UBound = UBound(arr) - LBound(arr) + 1
    End If
    Exit Function
EmptyArr:
    安全UBound = 0
End Function

Private Function 最大列号(ByVal arr As Variant) As Long
    Dim i As Long, v As Double, m As Long
    m = 0
    On Error GoTo Done
    If Not IsArray(arr) Then GoTo Done
    If UBound(arr) < LBound(arr) Then GoTo Done
    For i = LBound(arr) To UBound(arr)
        v = 0
        On Error Resume Next
        If IsNumeric(arr(i)) Then v = CDbl(arr(i))
        On Error GoTo Done
        If v > m And v <= 16384 Then m = CLng(v)
    Next i
Done:
    最大列号 = m
End Function

Private Sub 迁移替代组成员(ByVal altMembers As Object, ByVal oldKey As String, ByVal newKey As String)
    Dim oldD As Object, newD As Object, k As Variant
    If StrComp(oldKey, newKey, vbBinaryCompare) = 0 Then Exit Sub
    If Not altMembers.Exists(oldKey) Then Exit Sub
    If Not altMembers.Exists(newKey) Then
        Set newD = CreateObject("Scripting.Dictionary")
        newD.CompareMode = 1
        altMembers.Add newKey, newD
    End If
    Set oldD = altMembers(oldKey)
    Set newD = altMembers(newKey)
    For Each k In oldD.Keys
        If Not newD.Exists(k) Then newD.Add k, oldD(k)
    Next k
    altMembers.Remove oldKey
End Sub

Private Function 判定新旧料(ByVal yesQty As Double, ByVal totDemand As Double) As String
    Dim ratio As Double
    If totDemand <= 0 Then
        判定新旧料 = ""
        Exit Function
    End If
    ratio = yesQty / totDemand
    If ratio >= 0.6 Then
        判定新旧料 = "老料"
    ElseIf ratio > 0.4 Then
        判定新旧料 = "新旧料对半"
    Else
        判定新旧料 = "新料"
    End If
End Function

Private Function 取量产标记(ByVal modelMp As Object, ByVal rawModel As String) As String
    取量产标记 = 量产标记(modelMp, rawModel)
End Function

Private Function 量产标记(ByVal modelMp As Object, ByVal modelName As String) As String
    Dim v As String
    量产标记 = ""
    If modelMp Is Nothing Then Exit Function
    If modelName = "" Then Exit Function
    If Not modelMp.Exists(modelName) Then Exit Function
    v = Trim$(CStr(modelMp(modelName)))
    If v = "是" Or v = "Y" Or v = "量产" Then
        量产标记 = "是"
    ElseIf v = "否" Or v = "N" Or v = "未量产" Then
        量产标记 = "否"
    End If
End Function

Private Function 读取机种量产(ByVal matType As String) As Object
    Dim ws As Worksheet, lastRow As Long, arr As Variant, r As Long
    Dim d As Object, model As String, mp As String
    Set d = CreateObject("Scripting.Dictionary"): d.CompareMode = 1
    Set 读取机种量产 = d
    On Error Resume Next: Set ws = ThisWorkbook.Worksheets(MODEL_SHEET): On Error GoTo 0
    If ws Is Nothing Then Exit Function
    lastRow = ws.Cells(ws.Rows.Count, 5).End(xlUp).Row
    If lastRow < 2 Then Exit Function
    arr = ws.Range(ws.Cells(1, 1), ws.Cells(lastRow, 6)).Value2
    For r = 2 To lastRow
        If 文本(arr(r, 4)) = matType Then
            model = 文本(arr(r, 5)): mp = 文本(arr(r, 6))
            If Len(model) > 0 Then
                mp = Trim$(mp)
                If Not d.Exists(model) Then d.Add model, mp
            End If
        End If
    Next r
End Function

Private Function 读取到料计划() As Object
    Dim ws As Worksheet, lastRow As Long, lastCol As Long, arr As Variant
    Dim r As Long, c As Long, pn As String, h As String, v As Double
    Dim d As Object, rowMap As Object, hdrKey() As String
    Set d = CreateObject("Scripting.Dictionary"): d.CompareMode = 1
    Set 读取到料计划 = d
    On Error Resume Next: Set ws = ThisWorkbook.Worksheets(PLAN_SHEET): On Error GoTo 0
    If ws Is Nothing Then Exit Function
    ' 筛选开启时 End(xlUp) 只看可见行，会漏掉被筛掉的到料
    显示全部行 ws
    lastRow = 最后数据行(ws, 2)
    lastCol = ws.Cells(2, ws.Columns.Count).End(xlToLeft).Column
    If lastRow < 3 Or lastCol < 3 Then Exit Function

    ReDim hdrKey(1 To lastCol)
    For c = 3 To lastCol
        hdrKey(c) = 规范日期头(CStr(ws.Cells(2, c).Text))
    Next c

    arr = ws.Range(ws.Cells(3, 1), ws.Cells(lastRow, lastCol)).Value2
    For r = 1 To UBound(arr, 1)
        pn = 到料键(文本(arr(r, 2)))
        If Len(pn) > 0 Then
            If d.Exists(pn) Then
                Set rowMap = d(pn)
            Else
                Set rowMap = CreateObject("Scripting.Dictionary")
                rowMap.CompareMode = 1
                d.Add pn, rowMap
            End If
            For c = 3 To lastCol
                h = hdrKey(c)
                If Len(h) > 0 Then
                    v = 数字(arr(r, c))
                    If rowMap.Exists(h) Then
                        rowMap(h) = CDbl(rowMap(h)) + v
                    Else
                        rowMap.Add h, v
                    End If
                End If
            Next c
        End If
    Next r
End Function

Private Sub 显示全部行(ByVal ws As Worksheet)
    On Error Resume Next
    If Not ws Is Nothing Then
        If ws.FilterMode Then ws.ShowAllData
    End If
    On Error GoTo 0
End Sub

Private Function 最后数据行(ByVal ws As Worksheet, ByVal col As Long) As Long
    Dim c As Range
    On Error Resume Next
    Set c = ws.Columns(col).Find(What:="*", After:=ws.Cells(1, col), _
        LookIn:=xlFormulas, LookAt:=xlPart, SearchOrder:=xlByRows, SearchDirection:=xlPrevious, MatchCase:=False)
    On Error GoTo 0
    If c Is Nothing Then
        最后数据行 = ws.Cells(ws.Rows.Count, col).End(xlUp).Row
    Else
        最后数据行 = c.Row
    End If
End Function

Private Sub 填到料行(ByRef outArr As Variant, ByVal rr As Long, ByVal pn As String, _
                     ByVal planMap As Object, ByVal hdrM As Variant, ByVal hdrW As Variant, _
                     ByVal mCnt As Long, ByVal wCnt As Long)
    Dim j As Long
    For j = 1 To mCnt
        outArr(rr, 16 + j) = 取到料量(planMap, pn, CStr(hdrM(1, j)))
    Next j
    For j = 1 To wCnt
        outArr(rr, 16 + mCnt + 2 + j) = 取到料量(planMap, pn, CStr(hdrW(1, j)))
    Next j
End Sub

Private Function 取到料量(ByVal planMap As Object, ByVal pn As String, ByVal hdr As String) As Double
    Dim key As String, h As String, rowMap As Object
    Dim m As Long, y As Long, k As Variant, wm As Long, acc As Double
    取到料量 = 0
    If planMap Is Nothing Then Exit Function
    key = 到料键(pn)
    h = 规范日期头(hdr)
    If Len(key) = 0 Or Len(h) = 0 Then Exit Function
    If Not planMap.Exists(key) Then Exit Function
    Set rowMap = planMap(key)
    If rowMap.Exists(h) Then 取到料量 = CDbl(rowMap(h))
    If 取到料量 <> 0 Then Exit Function
    ' 只对月份列做周合计；周列（含 `）保持按表头精确匹配
    If InStr(h, "`") > 0 Then Exit Function
    ' 月份列未维护时，把该月各周到料求和（如 8/15`8/21 + 8/22`8/31 → 26-AUG）
    If Not 解析月年(Trim$(hdr), m, y) Then
        If Not 解析年月键(h, m, y) Then Exit Function
    End If
    If m < 1 Or m > 12 Then Exit Function
    acc = 0
    For Each k In rowMap.Keys
        wm = 周头月份(CStr(k))
        If wm = m Then acc = acc + CDbl(rowMap(k))
    Next k
    取到料量 = acc
End Function

Private Function 解析年月键(ByVal s As String, ByRef m As Long, ByRef y As Long) As Boolean
    Dim p As Long, leftP As String, rightP As String, parts As Variant
    解析年月键 = False
    If InStr(s, "/") > 0 Then
        parts = Split(s, "/")
        If UBound(parts) >= 1 Then
            If IsNumeric(parts(0)) And IsNumeric(parts(1)) Then
                If CLng(parts(0)) >= 2000 And CLng(parts(1)) >= 1 And CLng(parts(1)) <= 12 Then
                    y = CLng(parts(0))
                    m = CLng(parts(1))
                    解析年月键 = True
                End If
            End If
        End If
        Exit Function
    End If
    p = InStr(s, "-")
    If p <= 1 Or p = Len(s) Then Exit Function
    leftP = Left$(s, p - 1)
    rightP = Mid$(s, p + 1)
    If IsNumeric(leftP) And IsNumeric(rightP) Then
        If CLng(leftP) >= 2000 And CLng(rightP) >= 1 And CLng(rightP) <= 12 Then
            y = CLng(leftP)
            m = CLng(rightP)
            解析年月键 = True
        End If
    End If
End Function

Private Function 周头月份(ByVal s As String) As Long
    Dim t As String, p As Long, leftP As String, slash As Long, mm As Long
    周头月份 = 0
    t = UCase$(Trim$(s))
    t = Replace(t, "～", "`")
    t = Replace(t, "~", "`")
    p = InStr(t, "`")
    If p > 1 Then
        leftP = Left$(t, p - 1)
    Else
        leftP = t
    End If
    slash = InStr(leftP, "/")
    If slash <= 1 Then Exit Function
    leftP = Left$(leftP, slash - 1)
    If Not IsNumeric(leftP) Then Exit Function
    mm = CLng(Val(leftP))
    If mm >= 1 And mm <= 12 Then 周头月份 = mm
End Function

Private Function 规范日期头(ByVal s As String) As String
    Dim m As Long, y As Long
    s = UCase$(Trim$(s))
    s = Replace(s, "～", "`")
    s = Replace(s, "~", "`")
    s = Replace(s, " ", "")
    If InStr(s, "`") > 0 Or InStr(s, "/") > 0 Then
        规范日期头 = s
        Exit Function
    End If
    If 解析月年(s, m, y) Then
        规范日期头 = CStr(y) & "-" & Right$("0" & CStr(m), 2)
    Else
        规范日期头 = s
    End If
End Function

Private Function 解析月年(ByVal s As String, ByRef m As Long, ByRef y As Long) As Boolean
    Dim p As Long, leftP As String, rightP As String, mm As Long
    解析月年 = False
    p = InStr(s, "-")
    If p <= 1 Or p = Len(s) Then Exit Function
    leftP = Left$(s, p - 1)
    rightP = Mid$(s, p + 1)
    mm = 月份号(leftP)
    If mm > 0 And IsNumeric(rightP) Then
        m = mm
        y = 两位年(CLng(rightP))
        解析月年 = True
        Exit Function
    End If
    mm = 月份号(rightP)
    If mm > 0 And IsNumeric(leftP) Then
        m = mm
        y = 两位年(CLng(leftP))
        解析月年 = True
    End If
End Function

Private Function 两位年(ByVal n As Long) As Long
    If n < 100 Then
        两位年 = 2000 + n
    Else
        两位年 = n
    End If
End Function

Private Function 月份号(ByVal s As String) As Long
    s = UCase$(Trim$(s))
    Select Case Left$(s, 3)
        Case "JAN": 月份号 = 1
        Case "FEB": 月份号 = 2
        Case "MAR": 月份号 = 3
        Case "APR": 月份号 = 4
        Case "MAY": 月份号 = 5
        Case "JUN": 月份号 = 6
        Case "JUL": 月份号 = 7
        Case "AUG": 月份号 = 8
        Case "SEP": 月份号 = 9
        Case "OCT": 月份号 = 10
        Case "NOV": 月份号 = 11
        Case "DEC": 月份号 = 12
        Case Else: 月份号 = 0
    End Select
End Function

Private Function 到料键(ByVal s As String) As String
    s = 规范料号(s)
    If Right$(s, 1) = "*" Then s = Left$(s, Len(s) - 1)
    到料键 = Trim$(s)
End Function

Private Function 读取库存() As Object
    Dim ws As Worksheet, lastRow As Long, arr As Variant, r As Long
    Dim d As Object, pn As String, rec As Variant
    Set d = CreateObject("Scripting.Dictionary"): d.CompareMode = 1
    Set 读取库存 = d
    On Error Resume Next: Set ws = ThisWorkbook.Worksheets(INV_SHEET): On Error GoTo 0
    If ws Is Nothing Then Exit Function
    显示全部行 ws
    lastRow = 最后数据行(ws, 2)
    If lastRow < 5 Then Exit Function
    arr = ws.Range(ws.Cells(1, 1), ws.Cells(lastRow, 9)).Value2
    For r = 5 To lastRow
        pn = 规范料号(文本(arr(r, 2)))
        If Len(pn) > 0 And Not d.Exists(pn) Then
            ReDim rec(1 To 4)
            rec(1) = 数字(arr(r, 6)): rec(2) = 数字(arr(r, 7))
            rec(3) = 数字(arr(r, 8)): rec(4) = 数字(arr(r, 9))
            d.Add pn, rec
        End If
    Next r
End Function

Private Function 取库存(ByVal bom As String, ByVal invMap As Object) As Variant
    Dim rec(1 To 4) As Double, pn As String, one As Variant, lb As Long
    pn = 规范料号(bom)
    If invMap.Exists(pn) Then
        one = invMap(pn)
        If IsArray(one) Then
            lb = LBound(one)
            rec(1) = 数字(one(lb))
            If UBound(one) >= lb + 1 Then rec(2) = 数字(one(lb + 1))
            If UBound(one) >= lb + 2 Then rec(3) = 数字(one(lb + 2))
            If UBound(one) >= lb + 3 Then rec(4) = 数字(one(lb + 3))
        End If
    End If
    取库存 = rec
End Function

Private Sub 追加机种(ByVal d As Object, ByVal raw As String)
    Dim t As Variant
    If d Is Nothing Then Exit Sub
    For Each t In 拆分机种(raw)
        字典追加 d, CStr(t)
    Next t
End Sub

Private Function 拆分机种(ByVal raw As String) As Variant
    Dim s As String, arr As Variant, i As Long, d As Object, t As String
    Set d = CreateObject("Scripting.Dictionary")
    d.CompareMode = 1
    s = Trim$(raw)
    If s = "" Then
        拆分机种 = Array()
        Exit Function
    End If
    s = Replace(s, ",", SEP)
    s = Replace(s, ";", SEP)
    s = Replace(s, "、", SEP)
    s = Replace(s, "|", SEP)
    s = Replace(s, vbLf, SEP)
    s = Replace(s, vbCr, SEP)
    arr = Split(s, SEP)
    For i = LBound(arr) To UBound(arr)
        t = Trim$(CStr(arr(i)))
        If t <> "" Then
            If Not d.Exists(t) Then d.Add t, True
        End If
    Next i
    If d.Count = 0 Then
        拆分机种 = Array()
    Else
        拆分机种 = d.Keys
    End If
End Function

Private Sub 字典追加(ByVal d As Object, ByVal tok As String)
    If d Is Nothing Then Exit Sub
    tok = Trim$(tok)
    If tok = "" Then Exit Sub
    If Not d.Exists(tok) Then d.Add tok, True
End Sub

Private Function 字典拼接(ByVal d As Object) As String
    Dim k As Variant, s As String, first As Boolean, acc As Long
    If d Is Nothing Then
        字典拼接 = ""
        Exit Function
    End If
    first = True
    s = ""
    acc = 0
    For Each k In d.Keys
        acc = acc + 1 + Len(CStr(k))
        If acc > 30000 Then
            If Not first Then s = s & SEP & "…"
            Exit For
        End If
        If first Then
            s = CStr(k)
            first = False
        Else
            s = s & SEP & CStr(k)
        End If
    Next k
    字典拼接 = s
End Function

Private Function 安全文本(ByVal s As String) As String
    On Error Resume Next
    安全文本 = Left$(s, 30000)
    If Err.Number <> 0 Then
        Err.Clear
        安全文本 = ""
    End If
End Function

Private Function 文本(ByVal v As Variant) As String
    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then
        文本 = ""
    Else
        文本 = Trim$(CStr(v))
    End If
End Function

Private Function 数字(ByVal v As Variant) As Double
    Dim s As String
    On Error GoTo Bad
    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then
        数字 = 0
    ElseIf IsNumeric(v) Then
        数字 = CDbl(v)
    Else
        s = Trim$(CStr(v))
        s = Replace(s, ",", "")
        s = Replace(s, " ", "")
        If IsNumeric(s) Then
            数字 = CDbl(s)
        Else
            数字 = 0
        End If
    End If
    Exit Function
Bad:
    数字 = 0
End Function

Private Function 规范料号(ByVal s As String) As String
    s = Trim$(s)
    If Right$(s, 4) = "-SUM" Then s = Left$(s, Len(s) - 4)
    规范料号 = Trim$(s)
End Function

Private Function ColLetter(ByVal col As Long) As String
    Dim n As Long, a As Long
    Dim s As String
    n = col
    s = ""
    Do While n > 0
        n = n - 1
        a = n - (n \ 26) * 26
        s = Chr$(65 + a) & s
        n = n \ 26
    Loop
    ColLetter = s
End Function

Private Sub QuickSort(ByRef arr() As String, ByVal lo As Long, ByVal hi As Long)
    Dim i As Long, j As Long, p As String, t As String
    i = lo: j = hi: p = arr((lo + hi) \ 2)
    Do While i <= j
        Do While arr(i) < p: i = i + 1: Loop
        Do While arr(j) > p: j = j - 1: Loop
        If i <= j Then
            t = arr(i): arr(i) = arr(j): arr(j) = t
            i = i + 1: j = j - 1
        End If
    Loop
    If lo < j Then QuickSort arr, lo, j
    If i < hi Then QuickSort arr, i, hi
End Sub

