Attribute VB_Name = "modKeyMaterial"
Option Explicit

'============================================================
' 按「关键物料清单」从需求汇总生成「关键物料」表
' 分配前 = 光学投产-DP；分配后 = 瓶颈分配-物料
' 到料只取替代组第一颗主料；总需求/缺口按现表公式
'============================================================

Private Const LIST_SHEET As String = "关键物料清单"
Private Const SRC_SHEET As String = "需求汇总"
Private Const INV_SHEET As String = "库存明细"
Private Const PLAN_SHEET As String = "到料计划"
Private Const DST_SHEET As String = "关键物料"
Private Const CTRL_SHEET As String = "操作"
Private Const MAT_SHEET As String = "物料主数据"
Private Const BTN_NAME As String = "btnGenKeyMat"
Private Const BTN_CAPTION As String = "生成关键物料"
Private Const RISK_TABLE_ROWS As Long = 4  ' 风险规则表：1 行表头 + 3 行等级
Private Const NOTES_ROWS As Long = 5       ' 含规则表下方 1 行空行
Private Const HDR_ROW As Long = 6          ' NOTES_ROWS + 1
Private Const RISK_C1 As Long = 10     ' J 风险等级划分（与图二位置一致，在表头上方）
Private Const RISK_C2 As Long = 11     ' K 类型
Private Const RISK_C3 As Long = 12     ' L 划分原则
Private Const LIST_COL_PN As Long = 1   ' 关键物料清单 A 料号
Private Const LIST_COL_ALT As Long = 2  ' 关键物料清单 B 替代组（描述列已删）
Private Const LIST_DATE1 As Long = 3    ' 关键物料清单 C 起为日期

Private Const COL_MODEL As Long = 6
Private Const COL_PROCESS As Long = 8
Private Const COL_VERSION As Long = 13
Private Const COL_PARENT As Long = 11
Private Const COL_BOM As Long = 12
Private Const COL_PART As Long = 15
Private Const COL_DESC As Long = 16
Private Const COL_SCRAP As Long = 18
Private Const COL_SUPP As Long = 19
Private Const COL_QTY As Long = 26   ' 需求用量（不是大替代组第25列）

Private Const OUT_DATE1 As Long = 21   ' U 列
Private Const C_HELPER As Long = 1
Private Const C_TYPE As Long = 2
Private Const C_BUY As Long = 3
Private Const C_PROC As Long = 4
Private Const C_PN As Long = 5
Private Const C_VER As Long = 6
Private Const C_DESC As Long = 7
Private Const C_SUPP As Long = 8
Private Const C_LT As Long = 9
Private Const C_STK As Long = 10
Private Const C_PRPO As Long = 11
Private Const C_PO As Long = 12
Private Const C_RISK As Long = 13
Private Const C_MTYPE As Long = 14
Private Const C_MODEL As Long = 15
Private Const C_QTY As Long = 16
Private Const C_SCRAP As Long = 17
Private Const C_PARENT As Long = 18
Private Const C_PINV As Long = 19
Private Const C_ALLOC As Long = 20

Public gKMSilent As Boolean
Public gKMStage As String

Private Sub KMLog(ByVal s As String)
    Dim fn As Long, p As String
    gKMStage = s
    On Error Resume Next
    Application.StatusBar = s
    p = Environ$("TEMP")
    If Len(p) = 0 Then p = Environ$("TMP")
    If Len(p) = 0 Then Exit Sub
    If Right$(p, 1) <> "\" Then p = p & "\"
    fn = FreeFile
    Open p & "RD_SMT_km_stage.txt" For Append As #fn
    If Err.Number = 0 Then
        Print #fn, Format$(Now, "hh:nn:ss") & " " & s
        Close #fn
    End If
    Err.Clear
End Sub

Public Sub 生成关键物料静默()
    gKMSilent = True
    On Error GoTo EH
    生成关键物料
    gKMSilent = False
    Exit Sub
EH:
    gKMSilent = False
End Sub

Public Sub GenerateKeyMaterial()
    生成关键物料
End Sub

Public Sub 生成关键物料()
    Dim oldSU As Boolean, oldEv As Boolean, oldDA As Boolean
    Dim oldCalc As XlCalculation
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
    Application.StatusBar = "正在生成关键物料..."

    初始化关键物料按钮
    执行生成关键物料

    If Application.Visible Then
        On Error Resume Next
        ThisWorkbook.Worksheets(DST_SHEET).Activate
        On Error GoTo EH
    End If
    If Not gKMSilent Then MsgBox "已按「关键物料清单」生成到「关键物料」表。", vbInformation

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
    KMLog "ERROR #" & errNum & " " & errDesc & " stage=" & gKMStage
    Application.StatusBar = False
    Application.Calculation = oldCalc
    Application.DisplayAlerts = oldDA
    Application.EnableEvents = oldEv
    Application.ScreenUpdating = True
    If Not gKMSilent Then
        MsgBox "失败：" & errDesc & vbCrLf & "位置：" & gKMStage & " / #" & errNum, vbCritical
    End If
    Resume CleanUp
End Sub

Public Sub 初始化关键物料按钮()
    Dim ws As Worksheet, btn As Button, sh As Shape

    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(CTRL_SHEET)
    On Error GoTo 0
    If ws Is Nothing Then Exit Sub

    On Error Resume Next
    Set btn = ws.Buttons(BTN_NAME)
    On Error GoTo 0
    If btn Is Nothing Then
        Set btn = ws.Buttons.Add(Left:=ws.Range("C1").Left + 120, Top:=4, Width:=130, Height:=22)
        btn.name = BTN_NAME
    End If
    btn.Caption = BTN_CAPTION
    btn.OnAction = "生成关键物料"

    ws.Range("A15").Value = "10. 点【生成关键物料】：按「关键物料清单」A 料号、B 替代组、C 列起日期，从需求汇总生成。到料计划行公式关联「到料计划」表（主料料号+日期表头），修改到料计划后自动更新。分配前=光学投产-DP，分配后=瓶颈分配-物料。"
    ws.Range("A15").WrapText = True
    ws.Range("A15").Font.name = "微软雅黑"
    ws.Range("A15").Font.Size = 11
    ws.Rows(15).RowHeight = 36
End Sub

Private Sub 执行生成关键物料()
    Dim wsList As Worksheet, wsSrc As Worksheet, wsDst As Worksheet
    Dim hdrDisp() As String, hdrKey() As String, hdrVal() As Variant, nDate As Long
    Dim groups As Object, pn2g As Object, gOrder As Object
    Dim optMap As Object, bnMap As Object
    Dim invMap As Object, matMap As Object
    Dim src As Variant, lastRow As Long, lastCol As Long

    KMLog "读关键物料清单"
    On Error Resume Next
    Set wsList = ThisWorkbook.Worksheets(LIST_SHEET)
    Set wsSrc = ThisWorkbook.Worksheets(SRC_SHEET)
    On Error GoTo 0
    If wsList Is Nothing Then Err.Raise vbObjectError + 1, , "找不到工作表「关键物料清单」"
    If wsSrc Is Nothing Then Err.Raise vbObjectError + 2, , "找不到工作表「需求汇总」"

    ' 有筛选时 End(xlUp) 只落到可见行，会漏读到料/清单/需求；生成前先显示全部
    KM显示全部行 wsList
    KM显示全部行 wsSrc

    读取日期轴 wsList, hdrDisp, hdrKey, hdrVal, nDate
    If nDate < 1 Then Err.Raise vbObjectError + 3, , "关键物料清单第 1 行 C 列之后没有日期"

    Set groups = CreateObject("Scripting.Dictionary"): groups.CompareMode = 1
    Set pn2g = CreateObject("Scripting.Dictionary"): pn2g.CompareMode = 1
    Set gOrder = CreateObject("Scripting.Dictionary"): gOrder.CompareMode = 1
    读取清单分组 wsList, groups, pn2g, gOrder
    If groups.Count = 0 Then Err.Raise vbObjectError + 4, , "关键物料清单没有料号"

    KMLog "识别需求汇总日期列 nDate=" & nDate
    Set optMap = CreateObject("Scripting.Dictionary"): optMap.CompareMode = 1
    Set bnMap = CreateObject("Scripting.Dictionary"): bnMap.CompareMode = 1
    lastCol = wsSrc.UsedRange.Column + wsSrc.UsedRange.Columns.Count - 1
    映射需求日期列 wsSrc, lastCol, optMap, bnMap
    KMLog "optMap=" & optMap.Count & " bnMap=" & bnMap.Count

    lastRow = KM最后数据行(wsSrc, COL_BOM)
    If lastRow < 3 Then Err.Raise vbObjectError + 5, , "需求汇总无数据"
    lastCol = CLng(Application.Max(lastCol, COL_QTY))
    KMLog "读需求汇总 lastRow=" & lastRow & " lastCol=" & lastCol
    src = wsSrc.Range(wsSrc.Cells(1, 1), wsSrc.Cells(lastRow, lastCol)).Value2

    KMLog "汇总需求"
    汇总清单需求 src, lastRow, lastCol, groups, pn2g, optMap, bnMap, nDate, hdrKey

    KMLog "读库存/主数据"
    Set invMap = 读取量产RD库存()
    Set matMap = 读取物料主数据()
    回填库存 groups, invMap

    On Error Resume Next
    Set wsDst = ThisWorkbook.Worksheets(DST_SHEET)
    On Error GoTo 0
    If wsDst Is Nothing Then
        Set wsDst = ThisWorkbook.Worksheets.Add(After:=wsList)
        wsDst.name = DST_SHEET
    End If

    KMLog "写入关键物料 groups=" & groups.Count
    写入关键物料表 wsDst, groups, gOrder, hdrDisp, hdrKey, hdrVal, nDate, matMap
    KMLog "完成"
End Sub

Private Sub 读取日期轴(ByVal ws As Worksheet, ByRef hdrDisp() As String, ByRef hdrKey() As String, _
                       ByRef hdrVal() As Variant, ByRef nDate As Long)
    Dim lastCol As Long, c As Long, k As String, t As String, v As Variant
    lastCol = ws.Cells(1, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < LIST_DATE1 Then
        nDate = 0
        Exit Sub
    End If
    nDate = 0
    ReDim hdrDisp(1 To lastCol)
    ReDim hdrKey(1 To lastCol)
    ReDim hdrVal(1 To lastCol)
    For c = LIST_DATE1 To lastCol
        t = 列头显示(ws.Cells(1, c))
        k = 列头键(ws.Cells(1, c))
        If Len(k) = 0 Then GoTo NextC
        If Not KM是日期头(t) And Not Left$(k, 3) = "YM:" And Not KM是日期头(k) Then GoTo NextC
        nDate = nDate + 1
        hdrDisp(nDate) = t
        hdrKey(nDate) = k
        v = ws.Cells(1, c).Value2
        If 是日期序列(v) Then
            hdrVal(nDate) = CDbl(v)
        Else
            hdrVal(nDate) = t
        End If
NextC:
    Next c
    If nDate > 0 Then
        ReDim Preserve hdrDisp(1 To nDate)
        ReDim Preserve hdrKey(1 To nDate)
        ReDim Preserve hdrVal(1 To nDate)
    End If
End Sub

Private Sub 读取清单分组(ByVal ws As Worksheet, ByVal groups As Object, ByVal pn2g As Object, ByVal gOrder As Object)
    ' lastRow 用 KM最后数据行，避免清单筛选漏料号
    Dim lastRow As Long, r As Long, pn As String, alt As String
    Dim gKey As String, g As Object, pns As Object, seen As Object

    lastRow = KM最后数据行(ws, 1)
    Set seen = CreateObject("Scripting.Dictionary"): seen.CompareMode = 1

    For r = 2 To lastRow
        pn = KM规范料号(KM文本(ws.Cells(r, LIST_COL_PN).Value2))
        If Len(pn) = 0 Then GoTo NextR
        alt = KM文本(ws.Cells(r, LIST_COL_ALT).Value2)
        If Len(alt) > 0 Then
            gKey = "A:" & alt
        Else
            gKey = "B:" & pn
        End If
        If seen.Exists(pn) Then
            If StrComp(CStr(seen(pn)), gKey, vbTextCompare) = 0 Then GoTo NextR
        End If
        If Not groups.Exists(gKey) Then
            Set g = CreateObject("Scripting.Dictionary"): g.CompareMode = 1
            Set pns = CreateObject("Scripting.Dictionary"): pns.CompareMode = 1
            g.Add "pns", pns
            g.Add "main", pn
            g.Add "alt", alt
            Set g("models") = CreateObject("Scripting.Dictionary"): g("models").CompareMode = 1
            Set g("pnPart") = CreateObject("Scripting.Dictionary"): g("pnPart").CompareMode = 1
            Set g("pnVer") = CreateObject("Scripting.Dictionary"): g("pnVer").CompareMode = 1
            Set g("pnProc") = CreateObject("Scripting.Dictionary"): g("pnProc").CompareMode = 1
            Set g("pnDesc") = CreateObject("Scripting.Dictionary"): g("pnDesc").CompareMode = 1
            Set g("pnSupp") = CreateObject("Scripting.Dictionary"): g("pnSupp").CompareMode = 1
            Set g("pnStk") = CreateObject("Scripting.Dictionary"): g("pnStk").CompareMode = 1
            Set g("pnPrpo") = CreateObject("Scripting.Dictionary"): g("pnPrpo").CompareMode = 1
            Set g("pnPo") = CreateObject("Scripting.Dictionary"): g("pnPo").CompareMode = 1
            Set g("mQty") = CreateObject("Scripting.Dictionary"): g("mQty").CompareMode = 1
            Set g("mParent") = CreateObject("Scripting.Dictionary"): g("mParent").CompareMode = 1
            Set g("mScrap") = CreateObject("Scripting.Dictionary"): g("mScrap").CompareMode = 1
            Set g("opt") = CreateObject("Scripting.Dictionary"): g("opt").CompareMode = 1
            Set g("bn") = CreateObject("Scripting.Dictionary"): g("bn").CompareMode = 1
            groups.Add gKey, g
            gOrder.Add CStr(gOrder.Count + 1), gKey
        Else
            Set g = groups(gKey)
            Set pns = g("pns")
        End If
        If Not pns.Exists(pn) Then pns.Add pn, CStr(pns.Count + 1)
        If Not seen.Exists(pn) Then seen.Add pn, gKey
        If Not pn2g.Exists(pn) Then
            pn2g.Add pn, gKey
        ElseIf StrComp(CStr(pn2g(pn)), gKey, vbTextCompare) <> 0 Then
            pn2g(pn) = CStr(pn2g(pn)) & vbTab & gKey
        End If
NextR:
    Next r
End Sub

Private Sub 映射需求日期列(ByVal ws As Worksheet, ByVal lastCol As Long, ByVal optMap As Object, ByVal bnMap As Object)
    Dim c As Long, h1 As String, k As String, catCell As Range
    For c = 1 To lastCol
        Set catCell = ws.Cells(1, c).MergeArea.Cells(1, 1)
        h1 = KM文本(catCell.Value2)
        If Len(h1) = 0 Then h1 = KM文本(catCell.Text)
        k = 列头键(ws.Cells(2, c))
        If Len(k) = 0 Then GoTo NextC
        If Not KM是日期头(KM文本(ws.Cells(2, c).Text)) And Not KM是日期头(k) Then GoTo NextC
        If KM是光学投产列(h1) Then
            If Not optMap.Exists(k) Then optMap.Add k, c
        ElseIf KM含有(h1, "瓶颈") Then
            If Not bnMap.Exists(k) Then bnMap.Add k, c
        End If
NextC:
    Next c
End Sub

Private Sub 汇总清单需求(ByRef src As Variant, ByVal lastRow As Long, ByVal lastCol As Long, _
                          ByVal groups As Object, ByVal pn2g As Object, _
                          ByVal optMap As Object, ByVal bnMap As Object, _
                          ByVal nDate As Long, ByRef hdrKey() As String)
    Dim r As Long, bom As String, gKeys As Variant, gi As Long, gKey As String
    Dim g As Object, model As String, qty As Double, parent As String
    Dim part As String, ver As String, proc As String, desc As String, supp As String
    Dim scrapV As Variant
    Dim j As Long, cOpt As Long, cBn As Long, dk As String

    For r = 3 To lastRow
        bom = KM规范料号(KM文本(src(r, COL_BOM)))
        If Len(bom) = 0 Then GoTo NextR
        If Not pn2g.Exists(bom) Then GoTo NextR
        gKeys = Split(CStr(pn2g(bom)), vbTab)
        model = KM文本(src(r, COL_MODEL))
        qty = KM数字(src(r, COL_QTY))
        parent = KM文本(src(r, COL_PARENT))
        part = KM文本(src(r, COL_PART))
        proc = KM文本(src(r, COL_PROCESS))
        ver = KM文本(src(r, COL_VERSION))
        desc = KM文本(src(r, COL_DESC))
        supp = KM文本(src(r, COL_SUPP))

        For gi = LBound(gKeys) To UBound(gKeys)
            gKey = CStr(gKeys(gi))
            If Not groups.Exists(gKey) Then GoTo NextG
            Set g = groups(gKey)
            If Len(part) > 0 And Not g("pnPart").Exists(bom) Then g("pnPart").Add bom, part
            If Len(proc) > 0 And Not g("pnProc").Exists(bom) Then g("pnProc").Add bom, proc
            If Len(ver) > 0 And Not g("pnVer").Exists(bom) Then g("pnVer").Add bom, ver
            If Len(desc) > 0 Then
                If g("pnDesc").Exists(bom) Then
                    If Len(CStr(g("pnDesc")(bom))) = 0 Then g("pnDesc")(bom) = desc
                Else
                    g("pnDesc").Add bom, desc
                End If
            End If
            If Len(supp) > 0 And Not g("pnSupp").Exists(bom) Then g("pnSupp").Add bom, supp

            If Len(model) > 0 Then
                If Not g("models").Exists(model) Then g("models").Add model, CStr(g("models").Count + 1)
                If KM解析报废(src(r, COL_SCRAP), scrapV) Then
                    If Not g("mScrap").Exists(model) Then g("mScrap").Add model, scrapV
                End If
                If g("mQty").Exists(model) Then
                    If qty > CDbl(g("mQty")(model)) Then g("mQty")(model) = qty
                Else
                    g("mQty").Add model, qty
                End If
                If Len(parent) > 0 Then
                    If Not g("mParent").Exists(model) Then
                        g("mParent").Add model, parent
                    ElseIf qty > 0 And CDbl(g("mQty")(model)) = qty Then
                        If Len(CStr(g("mParent")(model))) = 0 Then g("mParent")(model) = parent
                    End If
                End If
                For j = 1 To nDate
                    dk = hdrKey(j)
                    cOpt = 0: cBn = 0
                    If optMap.Exists(dk) Then cOpt = CLng(optMap(dk))
                    If bnMap.Exists(dk) Then cBn = CLng(bnMap(dk))
                    If cOpt > 0 And cOpt <= lastCol Then KM加量 g("opt"), model & vbTab & CStr(j), KM数字(src(r, cOpt))
                    If cBn > 0 And cBn <= lastCol Then KM加量 g("bn"), model & vbTab & CStr(j), KM数字(src(r, cBn))
                Next j
            End If
NextG:
        Next gi
NextR:
    Next r
End Sub

Private Sub KM加量(ByVal d As Object, ByVal k As String, ByVal v As Double)
    If d.Exists(k) Then
        d(k) = CDbl(d(k)) + v
    Else
        d.Add k, v
    End If
End Sub

Private Sub 回填库存(ByVal groups As Object, ByVal invMap As Object)
    Dim gKey As Variant, g As Object, pn As Variant, rec As Variant
    Dim parent As Variant, pinv As Double
    For Each gKey In groups.Keys
        Set g = groups(gKey)
        For Each pn In g("pns").Keys
            rec = KM取库存(CStr(pn), invMap)
            g("pnStk").Add CStr(pn), rec(1)
            g("pnPrpo").Add CStr(pn), rec(2)
            g("pnPo").Add CStr(pn), rec(3)
        Next pn
        Set g("pInv") = CreateObject("Scripting.Dictionary"): g("pInv").CompareMode = 1
        For Each parent In g("mParent").Keys
            rec = KM取库存(CStr(g("mParent")(parent)), invMap)
            ' 外协品库存只取 RD-总库存
            If Not g("pInv").Exists(CStr(g("mParent")(parent))) Then g("pInv").Add CStr(g("mParent")(parent)), rec(4)
        Next parent
    Next gKey
End Sub

Private Sub 写入关键物料表(ByVal ws As Worksheet, ByVal groups As Object, ByVal gOrder As Object, _
                            ByRef hdrDisp() As String, ByRef hdrKey() As String, ByRef hdrVal() As Variant, _
                            ByVal nDate As Long, ByVal matMap As Object)
    Dim outCols As Long, outRows As Long, i As Long, gKey As String, g As Object
    Dim planHdrRow As Long, planPnCol As Long, planDate1 As Long, planDateLast As Long
    Dim nPn As Long, nModel As Long, nBody As Long, nBlk As Long
    Dim outArr As Variant, formArr As Variant
    Dim baseR As Long, r0 As Long, rr As Long, m As Long, j As Long
    Dim rPre As Long, rPost As Long, rTotPre As Long, rTotPost As Long
    Dim rDao As Long, rGapPre As Long, rGapPost As Long, rOrdPre As Long, rOrdPost As Long
    Dim rLastM As Long, rBodyEnd As Long
    Dim pns As Object, models As Object, pn As Variant, model As String
    Dim pnList() As String, mList() As String
    Dim mainPn As String, part As String, parent As String
    Dim er0 As Long, erLastM As Long, erBody As Long, erTotPre As Long, erTotPost As Long
    Dim erDao As Long, colL As String, firstL As String
    Dim k As Variant, matRec As Variant
    Dim mergeBlocks As Object

    outCols = 20 + nDate
    outRows = 0
    For i = 1 To gOrder.Count
        gKey = CStr(gOrder(CStr(i)))
        Set g = groups(gKey)
        nPn = g("pns").Count
        nModel = g("models").Count
        nBody = nModel * 2
        If nBody < nPn Then nBody = nPn
        If nBody < 1 Then nBody = 1
        outRows = outRows + nBody + 7
    Next i
    If outRows < 1 Then outRows = 1
    ReDim outArr(1 To outRows, 1 To outCols)
    ReDim formArr(1 To outRows, 1 To outCols)
    Set mergeBlocks = CreateObject("Scripting.Dictionary")
    KM到料计划布局 planHdrRow, planPnCol, planDate1, planDateLast

    baseR = 0
    For i = 1 To gOrder.Count
        gKey = CStr(gOrder(CStr(i)))
        Set g = groups(gKey)
        Set pns = g("pns")
        Set models = g("models")
        nPn = pns.Count
        nModel = models.Count
        nBody = nModel * 2
        If nBody < nPn Then nBody = nPn
        If nBody < 1 Then nBody = 1
        nBlk = nBody + 7
        r0 = baseR + 1
        rLastM = r0 + nModel * 2 - 1
        If nModel = 0 Then rLastM = r0 - 1
        rBodyEnd = r0 + nBody - 1
        rTotPre = rBodyEnd + 1
        rTotPost = rBodyEnd + 2
        rDao = rBodyEnd + 3
        rGapPre = rBodyEnd + 4
        rGapPost = rBodyEnd + 5
        rOrdPre = rBodyEnd + 6
        rOrdPost = rBodyEnd + 7
        mergeBlocks.Add CStr(r0) & "-" & CStr(rOrdPost), True

        ReDim pnList(1 To nPn)
        For Each pn In pns.Keys
            pnList(CLng(pns(pn))) = CStr(pn)
        Next pn
        mainPn = CStr(g("main"))
        part = ""
        For j = 1 To nPn
            If g("pnPart").Exists(pnList(j)) Then
                If Len(part) = 0 Then part = CStr(g("pnPart")(pnList(j)))
            End If
        Next j

        ' 辅助列：组内每行填主料号
        For rr = r0 To rOrdPost
            outArr(rr, C_HELPER) = mainPn
        Next rr
        outArr(r0, C_TYPE) = part

        ' 料号行属性：每个料号只占自己一行（替代料不合并料号及后续属性）
        For j = 1 To nPn
            rr = r0 + j - 1
            If rr > rBodyEnd Then Exit For
            outArr(rr, C_PN) = pnList(j)
            If Not matMap Is Nothing Then
                If matMap.Exists(pnList(j)) Then
                    matRec = matMap(pnList(j))
                    If IsArray(matRec) Then
                        If Len(CStr(matRec(LBound(matRec)) & "")) > 0 Then outArr(rr, C_BUY) = CStr(matRec(LBound(matRec)))
                        If UBound(matRec) >= LBound(matRec) + 1 Then
                            If KM数字(matRec(LBound(matRec) + 1)) > 0 Then outArr(rr, C_LT) = matRec(LBound(matRec) + 1)
                        End If
                    End If
                End If
            End If
            If g("pnProc").Exists(pnList(j)) Then outArr(rr, C_PROC) = g("pnProc")(pnList(j))
            If g("pnVer").Exists(pnList(j)) Then outArr(rr, C_VER) = g("pnVer")(pnList(j))
            If g("pnDesc").Exists(pnList(j)) Then outArr(rr, C_DESC) = g("pnDesc")(pnList(j))
            If g("pnSupp").Exists(pnList(j)) Then outArr(rr, C_SUPP) = g("pnSupp")(pnList(j))
            If g("pnStk").Exists(pnList(j)) Then outArr(rr, C_STK) = g("pnStk")(pnList(j))
            If g("pnPrpo").Exists(pnList(j)) Then outArr(rr, C_PRPO) = g("pnPrpo")(pnList(j))
            If g("pnPo").Exists(pnList(j)) Then outArr(rr, C_PO) = g("pnPo")(pnList(j))
        Next j

        ' 类型/采购/制程：组内每行填相同值（底层全值），筛选时整组一起出现
        KM填组筛选列 outArr, r0, rOrdPost, nPn, rBodyEnd

        ' 机种分配前 / 分配后
        If nModel > 0 Then ReDim mList(1 To nModel)
        For Each k In models.Keys
            mList(CLng(models(k))) = CStr(k)
        Next k
        For m = 1 To nModel
            model = mList(m)
            rPre = r0 + (m - 1) * 2
            rPost = rPre + 1
            parent = ""
            If g("mParent").Exists(model) Then parent = CStr(g("mParent")(model))
            填机种行 outArr, rPre, model, g, parent, "分配前"
            填机种行 outArr, rPost, model, g, parent, "分配后"
            For j = 1 To nDate
                outArr(rPre, 20 + j) = KM取量(g("opt"), model & vbTab & CStr(j))
                outArr(rPost, 20 + j) = KM取量(g("bn"), model & vbTab & CStr(j))
            Next j
        Next m

        outArr(rTotPre, C_MODEL) = "总需求"
        outArr(rTotPre, C_ALLOC) = "分配前"
        outArr(rTotPost, C_MODEL) = "总需求"
        outArr(rTotPost, C_ALLOC) = "分配后"
        outArr(rDao, C_MODEL) = "到料计划-" & mainPn
        er0 = r0 + HDR_ROW
        For j = 1 To nDate
            formArr(rDao, 20 + j) = KM到料公式(er0, ColLetterKM(20 + j), planHdrRow, planPnCol, planDate1, planDateLast)
        Next j
        outArr(rGapPre, C_MODEL) = "总缺口"
        outArr(rGapPre, C_ALLOC) = "分配前"
        outArr(rGapPost, C_MODEL) = "总缺口"
        outArr(rGapPost, C_ALLOC) = "分配后"
        outArr(rOrdPre, C_MODEL) = "订单缺口"
        outArr(rOrdPre, C_ALLOC) = "分配前"
        outArr(rOrdPost, C_MODEL) = "订单缺口"
        outArr(rOrdPost, C_ALLOC) = "分配后"

        ' Excel 行号 = 数组行 + HDR_ROW（第 1 行表头，数据从第 2 行起）
        erLastM = rLastM + HDR_ROW
        erBody = rBodyEnd + HDR_ROW
        erTotPre = rTotPre + HDR_ROW
        erTotPost = rTotPost + HDR_ROW
        erDao = rDao + HDR_ROW
        firstL = ColLetterKM(OUT_DATE1)

        If nModel > 0 Then
            For j = 1 To nDate
                colL = ColLetterKM(20 + j)
                ' N() 避免超领空单元格触发 #VALUE!；拆开相乘减少不一致公式警告
                formArr(rTotPre, 20 + j) = "=SUMPRODUCT(($T" & er0 & ":$T" & erLastM & "=$T" & erTotPre & ")*(" & _
                    colL & er0 & ":" & colL & erLastM & ")*($P" & er0 & ":$P" & erLastM & "))*(1+N($Q" & er0 & "))"
                formArr(rTotPost, 20 + j) = "=SUMPRODUCT(($T" & er0 & ":$T" & erLastM & "=$T" & erTotPost & ")*(" & _
                    colL & er0 & ":" & colL & erLastM & ")*($P" & er0 & ":$P" & erLastM & "))*(1+N($Q" & er0 & "))"
                formArr(rGapPre, 20 + j) = "=SUM($J" & er0 & ":$J" & erBody & ")-SUM($" & firstL & erTotPre & ":" & colL & erTotPre & ")+SUM($" & firstL & erDao & ":" & colL & erDao & ")"
                formArr(rGapPost, 20 + j) = "=SUM($J" & er0 & ":$J" & erBody & ")-SUM($" & firstL & erTotPost & ":" & colL & erTotPost & ")+SUM($" & firstL & erDao & ":" & colL & erDao & ")"
                formArr(rOrdPre, 20 + j) = "=SUM($J" & er0 & ":$L" & erBody & ")-SUM($" & firstL & erTotPre & ":" & colL & erTotPre & ")"
                formArr(rOrdPost, 20 + j) = "=SUM($J" & er0 & ":$L" & erBody & ")-SUM($" & firstL & erTotPost & ":" & colL & erTotPost & ")"
            Next j
        Else
            For j = 1 To nDate
                colL = ColLetterKM(20 + j)
                formArr(rTotPre, 20 + j) = "=0"
                formArr(rTotPost, 20 + j) = "=0"
                formArr(rGapPre, 20 + j) = "=SUM($J" & er0 & ":$J" & erBody & ")-SUM($" & firstL & erTotPre & ":" & colL & erTotPre & ")+SUM($" & firstL & erDao & ":" & colL & erDao & ")"
                formArr(rGapPost, 20 + j) = "=SUM($J" & er0 & ":$J" & erBody & ")-SUM($" & firstL & erTotPost & ":" & colL & erTotPost & ")+SUM($" & firstL & erDao & ":" & colL & erDao & ")"
                formArr(rOrdPre, 20 + j) = "=SUM($J" & er0 & ":$L" & erBody & ")-SUM($" & firstL & erTotPre & ":" & colL & erTotPre & ")"
                formArr(rOrdPost, 20 + j) = "=SUM($J" & er0 & ":$L" & erBody & ")-SUM($" & firstL & erTotPost & ":" & colL & erTotPost & ")"
            Next j
        End If

        baseR = baseR + nBlk
    Next i

    落地关键物料 ws, outArr, formArr, hdrDisp, hdrVal, nDate, outRows, outCols, mergeBlocks
End Sub

Private Sub 填机种行(ByRef outArr As Variant, ByVal rr As Long, _
                     ByVal model As String, ByVal g As Object, ByVal parent As String, ByVal alloc As String)
    Dim qty As Double
    outArr(rr, C_MODEL) = model
    qty = 0
    If g("mQty").Exists(model) Then qty = CDbl(g("mQty")(model))
    outArr(rr, C_QTY) = qty
    If g("mScrap").Exists(model) Then outArr(rr, C_SCRAP) = g("mScrap")(model)
    outArr(rr, C_PARENT) = parent
    If Len(parent) > 0 Then
        If g("pInv").Exists(parent) Then outArr(rr, C_PINV) = g("pInv")(parent)
    End If
    outArr(rr, C_ALLOC) = alloc
End Sub

Private Function KM取量(ByVal d As Object, ByVal k As String) As Double
    If d.Exists(k) Then
        KM取量 = CDbl(d(k))
    Else
        KM取量 = 0
    End If
End Function

Private Sub 落地关键物料(ByVal ws As Worksheet, ByRef outArr As Variant, ByRef formArr As Variant, _
                          ByRef hdrDisp() As String, ByRef hdrVal() As Variant, ByVal nDate As Long, _
                          ByVal outRows As Long, ByVal outCols As Long, ByVal mergeBlocks As Object)
    Dim hdr As Variant, j As Long, lastData As Long
    Dim r As Long, c As Long, v As Variant
    Dim nf As String, pink As Long, orange As Long, yellow As Long, hdrClr As Long
    Dim oldCalc As XlCalculation

    On Error Resume Next
    ws.Cells.ClearOutline
    ws.AutoFilterMode = False
    ws.Cells.UnMerge
    On Error GoTo 0
    ws.Cells.Clear

    ReDim hdr(1 To 1, 1 To 20)
    hdr(1, 1) = "辅助列"
    hdr(1, 2) = "类型"
    hdr(1, 3) = "采购"
    hdr(1, 4) = "制程"
    hdr(1, 5) = "料号"
    hdr(1, 6) = "版本"
    hdr(1, 7) = "描述"
    hdr(1, 8) = "供应商"
    hdr(1, 9) = "L/T"
    hdr(1, 10) = "量产+RD库存"
    hdr(1, 11) = "量产+RD审核中PRPO"
    hdr(1, 12) = "量产+RD执行中PO"
    hdr(1, 13) = "备注" & vbLf & "（风险等级，原因）"
    hdr(1, 14) = "机种类型（量产/RD/智禾）"
    hdr(1, 15) = "机种"
    hdr(1, 16) = "用量"
    hdr(1, 17) = "超领"
    hdr(1, 18) = "外协品料号"
    hdr(1, 19) = "外协品库存"
    hdr(1, 20) = "类型"

    ws.Range(ws.Cells(HDR_ROW, 1), ws.Cells(HDR_ROW, 20)).Value2 = hdr
    ' 日期头：月列写真实日期序列(如 2027/12/1)+mmm-yy；周区间按原文文本写入，避免 Dec-27 被当成 12月27日
    For j = 1 To nDate
        If 是日期序列(hdrVal(j)) Then
            ws.Cells(HDR_ROW, 20 + j).NumberFormat = "[$-409]mmm-yy;@"
            ws.Cells(HDR_ROW, 20 + j).Value2 = CDbl(hdrVal(j))
        Else
            ws.Cells(HDR_ROW, 20 + j).NumberFormat = "@"
            ws.Cells(HDR_ROW, 20 + j).Value2 = CStr(hdrDisp(j))
        End If
    Next j

    KMLog "落地:写值公式"
    ws.Range(ws.Cells(HDR_ROW + 1, 1), ws.Cells(HDR_ROW + outRows, outCols)).Value2 = outArr

    For r = 1 To outRows
        For c = 1 To outCols
            v = formArr(r, c)
            If Not IsEmpty(v) Then
                If Len(CStr(v)) > 0 Then ws.Cells(r + HDR_ROW, c).Formula = CStr(v)
            End If
        Next c
    Next r

    lastData = HDR_ROW + outRows
    nf = "#,##0;[Red]-#,##0"
    hdrClr = RGB(189, 215, 238)
    pink = RGB(252, 228, 214)
    orange = RGB(255, 192, 0)
    yellow = RGB(255, 242, 204)

    KMLog "落地:格式"
    With ws.Range(ws.Cells(HDR_ROW, 2), ws.Cells(HDR_ROW, outCols))
        .Font.name = "微软雅黑"
        .Font.Size = 9
        .Font.Bold = True
        .WrapText = True
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .Interior.Color = hdrClr
        .Borders.LineStyle = xlContinuous
    End With
    With ws.Cells(HDR_ROW, C_HELPER)
        .Value2 = "辅助列"
        .Font.name = "微软雅黑"
        .Font.Size = 9
        .Font.Bold = True
        .Font.Color = vbWhite
        .Interior.Color = vbWhite
        .Borders.LineStyle = xlNone
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
    End With
    ws.Rows(HDR_ROW).RowHeight = 32

    If lastData >= HDR_ROW + 1 Then
        With ws.Range(ws.Cells(HDR_ROW + 1, 2), ws.Cells(lastData, outCols))
            .Font.name = "微软雅黑"
            .Font.Size = 9
            .VerticalAlignment = xlCenter
            .Borders.LineStyle = xlContinuous
        End With
        On Error Resume Next
        ws.Range(ws.Cells(HDR_ROW + 1, C_STK), ws.Cells(lastData, C_PO)).NumberFormat = nf
        ws.Range(ws.Cells(HDR_ROW + 1, C_PINV), ws.Cells(lastData, C_PINV)).NumberFormat = nf
        ws.Range(ws.Cells(HDR_ROW + 1, C_QTY), ws.Cells(lastData, C_QTY)).NumberFormat = nf
        ws.Range(ws.Cells(HDR_ROW + 1, C_SCRAP), ws.Cells(lastData, C_SCRAP)).NumberFormat = "0%"
        ws.Range(ws.Cells(HDR_ROW + 1, OUT_DATE1), ws.Cells(lastData, outCols)).NumberFormat = nf
        On Error GoTo 0

        ' 辅助列白字白底无边框（表头+数据，仍可用于筛选）
        With ws.Range(ws.Cells(HDR_ROW, C_HELPER), ws.Cells(lastData, C_HELPER))
            .Font.Color = vbWhite
            .Interior.Color = vbWhite
            .Borders.LineStyle = xlNone
        End With

        ' 颜色只从机种列开始往后标
        For r = HDR_ROW + 1 To lastData
            If InStr(1, CStr(ws.Cells(r, C_MODEL).Value), "到料计划", vbTextCompare) = 1 Then
                ws.Range(ws.Cells(r, C_MODEL), ws.Cells(r, outCols)).Interior.Color = pink
            ElseIf CStr(ws.Cells(r, C_MODEL).Value) = "总需求" Then
                ws.Range(ws.Cells(r, C_MODEL), ws.Cells(r, outCols)).Interior.Color = yellow
            ElseIf CStr(ws.Cells(r, C_MODEL).Value) = "订单缺口" Then
                ws.Range(ws.Cells(r, C_MODEL), ws.Cells(r, outCols)).Interior.Color = orange
            End If
        Next r

        KMLog "落地:合并筛选列"
        KM格式合并筛选三列 ws, mergeBlocks, lastData
        KM去组内框线 ws, mergeBlocks

        oldCalc = Application.Calculation
        Application.Calculation = xlCalculationAutomatic
        KMLog "落地:计算"
        Application.Calculate
        KMLog "落地:风险"
        KM标注风险等级 ws, mergeBlocks, hdrDisp, hdrVal, nDate, lastData
        KM去组内框线 ws, mergeBlocks
        Application.Calculation = oldCalc
        KMLog "落地:收尾"
        ' 合并/风险标注后确保辅助列仍白底白字无边框
        With ws.Range(ws.Cells(HDR_ROW, C_HELPER), ws.Cells(lastData, C_HELPER))
            .Font.Color = vbWhite
            .Interior.Color = vbWhite
            .Borders.LineStyle = xlNone
        End With
    End If

    ws.Columns(1).ColumnWidth = 10
    ws.Columns(2).ColumnWidth = 12
    ws.Columns(3).ColumnWidth = 8
    ws.Columns(4).ColumnWidth = 8
    ws.Columns(5).ColumnWidth = 12
    ws.Columns(6).ColumnWidth = 8
    ws.Columns(7).ColumnWidth = 28
    ws.Columns(8).ColumnWidth = 18
    ws.Columns(9).ColumnWidth = 6
    ws.Columns(10).ColumnWidth = 14
    ws.Columns(11).ColumnWidth = 16
    ws.Columns(12).ColumnWidth = 16
    ws.Columns(13).ColumnWidth = 16
    ws.Columns(14).ColumnWidth = 16
    ws.Columns(15).ColumnWidth = 28
    ws.Columns(16).ColumnWidth = 8
    ws.Columns(17).ColumnWidth = 8
    ws.Columns(18).ColumnWidth = 12
    ws.Columns(19).ColumnWidth = 12
    ws.Columns(20).ColumnWidth = 10
    ws.Range(ws.Columns(OUT_DATE1), ws.Columns(outCols)).ColumnWidth = 11

    ws.Cells.EntireRow.AutoFit
    ws.Rows(HDR_ROW).RowHeight = 36
    On Error Resume Next
    If ws.AutoFilterMode Then ws.AutoFilterMode = False
    ws.Range(ws.Cells(HDR_ROW, 1), ws.Cells(lastData, outCols)).AutoFilter
    If lastData >= HDR_ROW + 1 Then KM去组内框线 ws, mergeBlocks
    KM写入风险说明 ws, outCols
    KM折叠风险说明 ws
    KM冻结表头 ws
    KM清理表下残留 ws, lastData, outCols
    ws.Tab.Color = RGB(146, 208, 80)
    Err.Clear
End Sub

' 删除/清空上次生成留在表底的空行格子（避免图一那种残留框线）
Private Sub KM清理表下残留(ByVal ws As Worksheet, ByVal lastData As Long, ByVal outCols As Long)
    Dim endRow As Long, endCol As Long, ur As Range
    On Error Resume Next
    Set ur = ws.UsedRange
    If ur Is Nothing Then Exit Sub
    endRow = ur.Row + ur.Rows.Count - 1
    endCol = ur.Column + ur.Columns.Count - 1
    If endCol < outCols Then endCol = outCols
    If endRow > lastData Then
        ws.Rows((lastData + 1) & ":" & endRow).Delete
    End If
    Err.Clear
End Sub

' 冻结表头行（HDR_ROW）及以下数据区；不用 Select，避免筛选/大纲时报错
Private Sub KM冻结表头(ByVal ws As Worksheet)
    Dim aw As Window
    On Error Resume Next
    ws.Activate
    Set aw = ActiveWindow
    If aw Is Nothing Then Exit Sub
    aw.FreezePanes = False
    aw.Split = False
    aw.SplitColumn = 0
    aw.SplitRow = HDR_ROW
    aw.FreezePanes = True
    aw.ScrollRow = 1
    aw.ScrollColumn = 1
    Err.Clear
End Sub

' 组内每行写入类型/采购/制程（底层全值），供筛选整组
Private Sub KM填组筛选列(ByRef outArr As Variant, ByVal r0 As Long, ByVal rOrdPost As Long, _
                          ByVal nPn As Long, ByVal rBodyEnd As Long)
    Dim rr As Long, j As Long
    Dim vType As String, vBuy As String, vProc As String

    vType = CStr(outArr(r0, C_TYPE) & "")
    vBuy = "": vProc = ""
    For j = 1 To nPn
        rr = r0 + j - 1
        If rr > rBodyEnd Then Exit For
        If Len(vBuy) = 0 And Len(CStr(outArr(rr, C_BUY) & "")) > 0 Then vBuy = CStr(outArr(rr, C_BUY))
        If Len(vProc) = 0 And Len(CStr(outArr(rr, C_PROC) & "")) > 0 Then vProc = CStr(outArr(rr, C_PROC))
    Next j
    For rr = r0 To rOrdPost
        If Len(vType) > 0 Then outArr(rr, C_TYPE) = vType
        If Len(vBuy) > 0 Then outArr(rr, C_BUY) = vBuy
        If Len(vProc) > 0 Then outArr(rr, C_PROC) = vProc
    Next rr
End Sub

' 类型/采购/制程：参考结果表，先全值填充再仅合并视觉格式，筛选整组
Private Sub KM格式合并筛选三列(ByVal ws As Worksheet, ByVal mergeBlocks As Object, ByVal lastData As Long)
    Dim wsTemp As Worksheet, src As Range
    Dim k As Variant, parts As Variant
    Dim r1 As Long, r2 As Long, c As Long, nRows As Long

    If mergeBlocks Is Nothing Then Exit Sub
    If lastData <= HDR_ROW Then Exit Sub
    On Error Resume Next
    Set src = ws.Range(ws.Cells(HDR_ROW + 1, C_TYPE), ws.Cells(lastData, C_PROC))
    nRows = src.Rows.Count
    Set wsTemp = ThisWorkbook.Worksheets.Add
    src.Copy wsTemp.Range("A1")
    Application.CutCopyMode = False

    For Each k In mergeBlocks.Keys
        parts = Split(CStr(k), "-")
        If UBound(parts) < 1 Then GoTo NextBlk
        r1 = CLng(parts(0)): r2 = CLng(parts(1))
        If r2 <= r1 Then GoTo NextBlk
        If r2 > nRows Then r2 = nRows
        For c = 1 To 3
            wsTemp.Range(wsTemp.Cells(r1, c), wsTemp.Cells(r2, c)).Merge
            With wsTemp.Range(wsTemp.Cells(r1, c), wsTemp.Cells(r2, c))
                .VerticalAlignment = xlCenter
                .HorizontalAlignment = xlCenter
            End With
        Next c
NextBlk:
    Next k

    wsTemp.Range(wsTemp.Cells(1, 1), wsTemp.Cells(nRows, 3)).Copy
    src.PasteSpecial xlPasteFormats
    Application.CutCopyMode = False
    Application.DisplayAlerts = False
    wsTemp.Delete
    Err.Clear
End Sub

' 去掉区域内行与行之间的横线（保留列与列之间的竖线）
Private Sub KM清区内框线(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal c1 As Long, ByVal c2 As Long)
    Dim r As Long, c As Long
    If r2 <= r1 Then Exit Sub
    On Error Resume Next
    For r = r1 To r2 - 1
        For c = c1 To c2
            ws.Cells(r, c).Borders(xlEdgeBottom).LineStyle = xlNone
            ws.Cells(r + 1, c).Borders(xlEdgeTop).LineStyle = xlNone
        Next c
    Next r
    Err.Clear
End Sub

' 整组（主料+替代料+机种+总需求/缺口）固定列区域去掉内部框线，仅保留组与组之间的外框
Private Sub KM去组内框线(ByVal ws As Worksheet, ByVal mergeBlocks As Object)
    Dim k As Variant, parts As Variant
    Dim r1 As Long, r2 As Long, er1 As Long, er2 As Long

    If mergeBlocks Is Nothing Then Exit Sub
    On Error Resume Next
    For Each k In mergeBlocks.Keys
        parts = Split(CStr(k), "-")
        If UBound(parts) < 1 Then GoTo NextBlk
        r1 = CLng(parts(0)): r2 = CLng(parts(1))
        If r2 <= r1 Then GoTo NextBlk
        er1 = r1 + HDR_ROW: er2 = r2 + HDR_ROW
        ' 仅左侧属性列去横线；机种列及之后保留行框线
        KM清区内框线 ws, er1, er2, C_TYPE, C_MTYPE
NextBlk:
    Next k
    Err.Clear
End Sub

Private Function 读取物料主数据() As Object
    Dim ws As Worksheet, lastRow As Long, arr As Variant, r As Long
    Dim d As Object, pn As String, buyDesc As String
    Dim d1 As Double, d2 As Double, d3 As Double, ltDays As Double
    Set d = CreateObject("Scripting.Dictionary"): d.CompareMode = 1
    Set 读取物料主数据 = d
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(MAT_SHEET)
    On Error GoTo 0
    If ws Is Nothing Then Exit Function
    KM显示全部行 ws
    lastRow = KM最后数据行(ws, 2)
    If lastRow < 3 Then Exit Function
    arr = ws.Range(ws.Cells(3, 1), ws.Cells(lastRow, 23)).Value2
    For r = 1 To UBound(arr, 1)
        pn = KM规范料号(KM文本(arr(r, 2)))
        If Len(pn) > 0 And Not d.Exists(pn) Then
            buyDesc = KM文本(arr(r, 5))
            d1 = KM数字(arr(r, 12))
            d2 = KM数字(arr(r, 13))
            d3 = KM数字(arr(r, 23))
            If d1 > 0 Or d2 > 0 Then
                ltDays = d1 + d2
            ElseIf d3 > 0 Then
                ltDays = d3
            Else
                ltDays = 0
            End If
            d.Add pn, Array(buyDesc, ltDays)
        End If
    Next r
End Function

Private Function KM解析报废(ByVal v As Variant, ByRef outVal As Variant) As Boolean
    Dim s As String, d As Double
    outVal = Empty
    KM解析报废 = False
    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then Exit Function
    s = Trim$(CStr(v))
    If Len(s) = 0 Then Exit Function
    If Right$(s, 1) = "%" Then
        s = Trim$(Left$(s, Len(s) - 1))
        If Not IsNumeric(s) Then Exit Function
        outVal = CDbl(s) / 100#
        KM解析报废 = True
        Exit Function
    End If
    If IsNumeric(v) Then
        d = CDbl(v)
        If d > 1# And d <= 100# Then d = d / 100#
        outVal = d
        KM解析报废 = True
    ElseIf IsNumeric(s) Then
        d = CDbl(s)
        If d > 1# And d <= 100# Then d = d / 100#
        outVal = d
        KM解析报废 = True
    End If
End Function

' 周区间列（如 9/1`9/7）
Private Function KM是否周列(ByVal disp As String) As Boolean
    Dim t As String
    t = Trim$(disp)
    t = Replace(t, "～", "`")
    t = Replace(t, "~", "`")
    KM是否周列 = (InStr(t, "`") > 0)
End Function

Private Function KM列期末日(ByVal disp As String, ByVal v As Variant) As Date
    Dim t As String, p As Long, leftP As String, rightP As String
    Dim mm As Long, dd As Long, yy As Long
    On Error GoTo Bad
    If 是日期序列(v) Then
        KM列期末日 = DateSerial(Year(CDate(v)), Month(CDate(v)) + 1, 0)
        Exit Function
    End If
    t = Trim$(disp)
    t = Replace(t, "～", "`")
    t = Replace(t, "~", "`")
    p = InStr(t, "`")
    If p > 0 Then
        rightP = Mid$(t, p + 1)
        p = InStr(rightP, "/")
        If p > 1 Then
            mm = CLng(Val(Left$(rightP, p - 1)))
            dd = CLng(Val(Mid$(rightP, p + 1)))
            yy = Year(Date)
            If mm >= 1 And mm <= 12 And dd >= 1 And dd <= 31 Then
                KM列期末日 = DateSerial(yy, mm, dd)
                Exit Function
            End If
        End If
    End If
    If KM解析月年(t, mm, yy) Then
        KM列期末日 = DateSerial(yy, mm + 1, 0)
        Exit Function
    End If
Bad:
    KM列期末日 = Date
End Function

Private Sub KM标注风险等级(ByVal ws As Worksheet, ByVal mergeBlocks As Object, _
                           ByRef hdrDisp() As String, ByRef hdrVal() As Variant, _
                           ByVal nDate As Long, ByVal lastData As Long)
    Dim k As Variant, parts As Variant, r1 As Long, r2 As Long
    Dim er1 As Long, er2 As Long, r As Long, j As Long, c As Long
    Dim ltDays As Long, modelTxt As String, gapVal As Double
    Dim riskRed As Boolean, riskYellow As Boolean, riskGreen As Boolean
    Dim pe As Date, txt As String, fillClr As Long

    If mergeBlocks Is Nothing Then Exit Sub
    On Error Resume Next
    For Each k In mergeBlocks.Keys
        parts = Split(CStr(k), "-")
        If UBound(parts) < 1 Then GoTo NextBlk
        r1 = CLng(parts(0)): r2 = CLng(parts(1))
        If r2 <= r1 Then GoTo NextBlk
        er1 = r1 + HDR_ROW: er2 = r2 + HDR_ROW
        ltDays = CLng(KM数字(ws.Cells(er1, C_LT).Value2))
        riskRed = False: riskYellow = False: riskGreen = False

        ' 规则（优先级红>黄>绿）：从今天起一个月内 / 拆周后有缺口 / 按 L/T
        For r = er1 To er2
            modelTxt = CStr(ws.Cells(r, C_MODEL).Value2 & "")
            If modelTxt = "总缺口" Or modelTxt = "订单缺口" Then
                For j = 1 To nDate
                    c = OUT_DATE1 + j - 1
                    gapVal = KM数字(ws.Cells(r, c).Value2)
                    If gapVal < 0 Then
                        pe = KM列期末日(hdrDisp(j), hdrVal(j))
                        If pe >= Date And pe <= Date + 30 Then riskRed = True
                        If KM是否周列(hdrDisp(j)) Then riskYellow = True
                        If ltDays > 0 And pe >= Date And pe <= Date + ltDays Then riskGreen = True
                    End If
                Next j
            End If
        Next r

        txt = ""
        fillClr = xlNone
        If riskRed Then
            txt = "紧急停线风险"
            fillClr = RGB(255, 0, 0)
        ElseIf riskYellow Then
            txt = "高风险预警"
            fillClr = RGB(255, 255, 0)
        ElseIf riskGreen Then
            txt = "潜在风险监控"
            fillClr = RGB(146, 208, 80)
        End If

        ' 备注/风险：不合并，仅组首行标色显示
        With ws.Range(ws.Cells(er1, C_RISK), ws.Cells(er2, C_RISK))
            .UnMerge
            .Interior.ColorIndex = xlNone
            .Font.ColorIndex = xlAutomatic
            .Value2 = ""
        End With
        With ws.Cells(er1, C_RISK)
            .Value2 = txt
            .Font.name = "微软雅黑"
            .Font.Size = 9
            .Font.Color = vbBlack
            If Len(txt) > 0 Then
                .Interior.Color = fillClr
            Else
                .Interior.ColorIndex = xlNone
            End If
            .HorizontalAlignment = xlCenter
            .VerticalAlignment = xlCenter
        End With
NextBlk:
    Next k
    On Error GoTo 0
End Sub

'---------- 库存 / 到料 ----------
Private Function 读取量产RD库存() As Object
    Dim ws As Worksheet, lastRow As Long, arr As Variant, r As Long
    Dim d As Object, pn As String, rec As Variant
    Set d = CreateObject("Scripting.Dictionary"): d.CompareMode = 1
    Set 读取量产RD库存 = d
    On Error Resume Next: Set ws = ThisWorkbook.Worksheets(INV_SHEET): On Error GoTo 0
    If ws Is Nothing Then Exit Function
    KM显示全部行 ws
    lastRow = KM最后数据行(ws, 2)
    If lastRow < 5 Then Exit Function
    arr = ws.Range(ws.Cells(1, 1), ws.Cells(lastRow, 8)).Value2
    For r = 5 To lastRow
        pn = KM规范料号(KM文本(arr(r, 2)))
        If Len(pn) > 0 And Not d.Exists(pn) Then
            ReDim rec(1 To 4)
            rec(1) = KM数字(arr(r, 6))   ' RD-总库存
            rec(2) = KM数字(arr(r, 7))   ' RD-审核中的PRPO
            rec(3) = KM数字(arr(r, 8))   ' RD-执行中的PO
            rec(4) = KM数字(arr(r, 6))   ' 外协品库存同用 RD-总库存
            d.Add pn, rec
        End If
    Next r
End Function

Private Function KM取库存(ByVal bom As String, ByVal invMap As Object) As Variant
    Dim rec(1 To 4) As Double, pn As String, one As Variant, lb As Long
    pn = KM规范料号(bom)
    If invMap.Exists(pn) Then
        one = invMap(pn)
        If IsArray(one) Then
            lb = LBound(one)
            rec(1) = KM数字(one(lb))
            If UBound(one) >= lb + 1 Then rec(2) = KM数字(one(lb + 1))
            If UBound(one) >= lb + 2 Then rec(3) = KM数字(one(lb + 2))
            If UBound(one) >= lb + 3 Then rec(4) = KM数字(one(lb + 3))
        End If
    End If
    KM取库存 = rec
End Function

Private Function KM读取到料计划() As Object
    Dim ws As Worksheet, lastRow As Long, lastCol As Long, arr As Variant
    Dim r As Long, c As Long, pn As String, h As String, v As Double
    Dim d As Object, rowMap As Object, hdrKey() As String
    Dim hdrRow As Long, pnCol As Long, c1 As Long, c2 As Long
    Set d = CreateObject("Scripting.Dictionary"): d.CompareMode = 1
    Set KM读取到料计划 = d
    On Error Resume Next: Set ws = ThisWorkbook.Worksheets(PLAN_SHEET): On Error GoTo 0
    If ws Is Nothing Then Exit Function
    ' 筛选开启时 End(xlUp) 只看可见行，会漏掉被筛掉的到料
    KM显示全部行 ws
    hdrRow = KM到料表头行(ws)
    pnCol = KM到料料号列(ws, hdrRow)
    lastRow = KM最后数据行(ws, pnCol)
    c1 = IIf(pnCol > 2, pnCol + 1, 3)
    c2 = KM到料最后日期列(ws, hdrRow)
    lastCol = c2
    If lastRow <= hdrRow Or lastCol < c1 Then Exit Function
    ReDim hdrKey(1 To lastCol)
    For c = c1 To lastCol
        h = KM规范日期头(KM文本(ws.Cells(hdrRow, c).Text))
        If Len(h) = 0 Then h = KM规范日期头(KM文本(ws.Cells(hdrRow, c).Value2))
        hdrKey(c) = h
    Next c
    arr = ws.Range(ws.Cells(hdrRow + 1, 1), ws.Cells(lastRow, lastCol)).Value2
    For r = 1 To UBound(arr, 1)
        pn = KM到料键(KM文本(arr(r, pnCol)))
        If Len(pn) > 0 Then
            If d.Exists(pn) Then
                Set rowMap = d(pn)
            Else
                Set rowMap = CreateObject("Scripting.Dictionary")
                rowMap.CompareMode = 1
                d.Add pn, rowMap
            End If
            For c = c1 To lastCol
                h = hdrKey(c)
                If Len(h) > 0 Then
                    v = KM数字(arr(r, c))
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

Private Function KM到料表头行(ByVal ws As Worksheet) As Long
    Dim r As Long
    For r = 1 To 3
        If KM含有(KM文本(ws.Cells(r, 2).Value2), "料") Or KM含有(KM文本(ws.Cells(r, 2).Text), "料") Then
            KM到料表头行 = r
            Exit Function
        End If
        If KM含有(KM文本(ws.Cells(r, 1).Value2), "料") Or KM含有(KM文本(ws.Cells(r, 1).Text), "料") Then
            KM到料表头行 = r
            Exit Function
        End If
    Next r
    KM到料表头行 = 2
End Function

Private Function KM到料料号列(ByVal ws As Worksheet, ByVal hdrRow As Long) As Long
    Dim c As Long
    For c = 1 To 3
        If KM含有(KM文本(ws.Cells(hdrRow, c).Value2), "料") Or KM含有(KM文本(ws.Cells(hdrRow, c).Text), "料") Then
            KM到料料号列 = c
            Exit Function
        End If
    Next c
    KM到料料号列 = 2
End Function

Private Sub KM到料计划布局(ByRef planHdrRow As Long, ByRef planPnCol As Long, _
                          ByRef planDate1 As Long, ByRef planDateLast As Long)
    Dim ws As Worksheet
    planHdrRow = 0: planPnCol = 0: planDate1 = 0: planDateLast = 0
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(PLAN_SHEET)
    On Error GoTo 0
    If ws Is Nothing Then Exit Sub
    KM显示全部行 ws
    planHdrRow = KM到料表头行(ws)
    planPnCol = KM到料料号列(ws, planHdrRow)
    planDate1 = IIf(planPnCol > 2, planPnCol + 1, 3)
    planDateLast = KM到料最后日期列(ws, planHdrRow)
End Sub

' 两表头是否同一日期列（~ / - / ～ 等价；周区间 11.1~11.7 = 11.1-11.7）
Public Function KM表头是否匹配(ByVal h1 As String, ByVal h2 As String) As Boolean
    KM表头是否匹配 = (StrComp(KM规范日期头(h1), KM规范日期头(h2), vbTextCompare) = 0)
End Function

Private Function KM到料工作表() As Worksheet
    Dim ws As Worksheet
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(PLAN_SHEET)
    If ws Is Nothing Then Set ws = ThisWorkbook.Worksheets("到料明细")
    On Error GoTo 0
    Set KM到料工作表 = ws
End Function

' 到料公式：料号引用主料行；按表头 MATCH（整列，新增/改数自动更新）
' 周：原文匹配，并兼容 ~ / - / ` ；月：mmm-yy 完全匹配。不对整行做 SUBSTITUTE（Excel 会 #N/A）
Private Function KM到料公式(ByVal pnRow As Long, ByVal colL As String, _
                          ByVal planHdrRow As Long, ByVal planPnCol As Long, _
                          ByVal planDate1 As Long, ByVal planDateLast As Long) As String
    Dim pnCell As String, hdrCell As String, pnL As String, d1L As String, d2L As String
    Dim pnRng As String, hdrRng As String, dataRng As String, tick As String
    Dim idx As String

    If pnRow <= 0 Or planHdrRow <= 0 Or planPnCol <= 0 Or planDateLast < planDate1 Then
        KM到料公式 = "=0"
        Exit Function
    End If
    tick = "`"
    pnCell = "$" & ColLetterKM(C_PN) & pnRow
    hdrCell = colL & "$" & HDR_ROW
    pnL = ColLetterKM(planPnCol)
    d1L = ColLetterKM(planDate1)
    d2L = ColLetterKM(planDateLast)
    pnRng = "'" & PLAN_SHEET & "'!$" & pnL & ":$" & pnL
    hdrRng = "'" & PLAN_SHEET & "'!$" & d1L & planHdrRow & ":$" & d2L & planHdrRow
    dataRng = "'" & PLAN_SHEET & "'!$" & d1L & ":$" & d2L
    idx = "INDEX(" & dataRng & ",MATCH(" & pnCell & "," & pnRng & ",0),"
    KM到料公式 = "=IFERROR(" & idx & "MATCH(" & hdrCell & "," & hdrRng & ",0))," & _
                 "IFERROR(" & idx & "MATCH(TEXT(" & hdrCell & ",""mmm-yy"")," & hdrRng & ",0))," & _
                 "IFERROR(" & idx & "MATCH(SUBSTITUTE(SUBSTITUTE(" & hdrCell & ",""~"",""" & tick & """),""-"",""" & tick & """)," & hdrRng & ",0))," & _
                 "IFERROR(" & idx & "MATCH(SUBSTITUTE(SUBSTITUTE(" & hdrCell & ",""" & tick & """,""-""),""~"",""-"")," & hdrRng & ",0)),0))))"
End Function

Private Function KM到料最后日期列(ByVal ws As Worksheet, ByVal hdrRow As Long) As Long
    Dim lc As Long
    On Error Resume Next
    lc = ws.Cells(hdrRow, ws.Columns.Count).End(xlToLeft).Column
    On Error GoTo 0
    If lc < 3 Then lc = 3
    KM到料最后日期列 = lc
End Function

Private Sub KM写入风险说明(ByVal ws As Worksheet, ByVal outCols As Long)
    Dim r As Long

    ws.Cells(1, RISK_C1).Value2 = "风险等级划分"
    ws.Cells(1, RISK_C2).Value2 = "类型"
    ws.Cells(1, RISK_C3).Value2 = "划分原则"

    ws.Cells(2, RISK_C1).Value2 = ""
    ws.Cells(2, RISK_C2).Value2 = "紧急停线风险"
    ws.Cells(2, RISK_C3).Value2 = "从今天起一个月内"

    ws.Cells(3, RISK_C1).Value2 = ""
    ws.Cells(3, RISK_C2).Value2 = "高风险预警"
    ws.Cells(3, RISK_C3).Value2 = "拆周后有缺口"

    ws.Cells(4, RISK_C1).Value2 = ""
    ws.Cells(4, RISK_C2).Value2 = "潜在风险监控"
    ws.Cells(4, RISK_C3).Value2 = "按L/T"

    With ws.Range(ws.Cells(1, RISK_C1), ws.Cells(RISK_TABLE_ROWS, RISK_C3))
        .Font.name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = vbBlack
        .Interior.Pattern = xlNone
        .Borders.LineStyle = xlNone
        .WrapText = True
        .VerticalAlignment = xlCenter
    End With

    With ws.Range(ws.Cells(1, RISK_C1), ws.Cells(1, RISK_C3))
        .HorizontalAlignment = xlLeft
    End With

    For r = 2 To RISK_TABLE_ROWS
        ws.Cells(r, RISK_C1).HorizontalAlignment = xlLeft
        ws.Cells(r, RISK_C2).HorizontalAlignment = xlCenter
        ws.Cells(r, RISK_C3).HorizontalAlignment = xlLeft
    Next r

    With ws.Cells(2, RISK_C2)
        .Interior.Color = RGB(255, 0, 0)
        .Font.Color = vbWhite
        .Font.Bold = True
    End With
    With ws.Cells(3, RISK_C2)
        .Interior.Color = RGB(255, 255, 0)
        .Font.Color = vbBlack
        .Font.Bold = True
    End With
    With ws.Cells(4, RISK_C2)
        .Interior.Color = RGB(146, 208, 80)
        .Font.Color = vbBlack
        .Font.Bold = True
    End With

    ws.Rows(NOTES_ROWS).ClearContents
    ws.Rows(NOTES_ROWS).Interior.Pattern = xlNone
    ws.Rows(NOTES_ROWS).RowHeight = 8

    ws.Columns(RISK_C1).ColumnWidth = 11
    ws.Columns(RISK_C2).ColumnWidth = 16
    ws.Columns(RISK_C3).ColumnWidth = 18
    ws.Rows(1).RowHeight = 18
    ws.Rows("2:" & RISK_TABLE_ROWS).RowHeight = 20
End Sub

' 风险规则表 2~4 行可 +/- 折叠；第 5 行为空行分隔，不参与折叠
Private Sub KM折叠风险说明(ByVal ws As Worksheet)
    Dim aw As Window
    On Error Resume Next
    ws.Activate
    ws.Rows("1:" & RISK_TABLE_ROWS).EntireRow.ClearOutline
    ws.Outline.SummaryRow = xlSummaryAbove
    ws.Rows("1:" & RISK_TABLE_ROWS).Group
    ws.Rows(1).ShowDetail = True
    Set aw = ActiveWindow
    If Not aw Is Nothing Then aw.DisplayOutline = True
    Err.Clear
End Sub

' 生成前取消当前筛选条件（保留表头筛选箭头），避免漏读
Private Sub KM显示全部行(ByVal ws As Worksheet)
    On Error Resume Next
    If Not ws Is Nothing Then
        If ws.FilterMode Then ws.ShowAllData
    End If
    On Error GoTo 0
End Sub

' 即使用筛选漏网，Find 也能找到真实最后一行（含隐藏行）
Private Function KM最后数据行(ByVal ws As Worksheet, ByVal col As Long) As Long
    Dim c As Range
    On Error Resume Next
    Set c = ws.Columns(col).Find(What:="*", After:=ws.Cells(1, col), _
        LookIn:=xlFormulas, LookAt:=xlPart, SearchOrder:=xlByRows, SearchDirection:=xlPrevious, MatchCase:=False)
    On Error GoTo 0
    If c Is Nothing Then
        KM最后数据行 = ws.Cells(ws.Rows.Count, col).End(xlUp).Row
    Else
        KM最后数据行 = c.Row
    End If
End Function

Private Function KM取到料量(ByVal planMap As Object, ByVal pn As String, ByVal key As String, ByVal disp As String) As Double
    Dim rowMap As Object, k As Variant, m As Long, y As Long, wm As Long, acc As Double
    Dim h As String, h2 As String
    KM取到料量 = 0
    If planMap Is Nothing Then Exit Function
    pn = KM到料键(pn)
    If Len(pn) = 0 Then Exit Function
    If Not planMap.Exists(pn) Then Exit Function
    Set rowMap = planMap(pn)
    ' 与芯片汇总一致：按规范日期头匹配（周=原文大写，月=yyyy-mm）
    h = KM规范日期头(disp)
    If Len(h) = 0 Then h = KM规范日期头(key)
    If Len(h) > 0 Then
        If rowMap.Exists(h) Then
            KM取到料量 = CDbl(rowMap(h))
            Exit Function
        End If
    End If
    If Len(key) > 0 And StrComp(key, h, vbTextCompare) <> 0 Then
        If rowMap.Exists(key) Then
            KM取到料量 = CDbl(rowMap(key))
            Exit Function
        End If
        h2 = KM规范日期头(key)
        If Len(h2) > 0 And StrComp(h2, h, vbTextCompare) <> 0 Then
            If rowMap.Exists(h2) Then
                KM取到料量 = CDbl(rowMap(h2))
                Exit Function
            End If
        End If
    End If
    ' 月份列未维护时，把该月各周到料求和；周区间不做这步
    If InStr(h, "`") > 0 Or InStr(key, "`") > 0 Then Exit Function
    If Not KM解析月年(disp, m, y) Then
        If Not KM解析月年(key, m, y) Then
            If Not KM解析年月键(key, m, y) Then
                If Len(h) > 0 Then
                    If Not KM解析年月键(h, m, y) Then Exit Function
                Else
                    Exit Function
                End If
            End If
        End If
    End If
    If m < 1 Or m > 12 Then Exit Function
    acc = 0
    For Each k In rowMap.Keys
        wm = KM周头月份(CStr(k))
        If wm = m Then acc = acc + CDbl(rowMap(k))
    Next k
    KM取到料量 = acc
End Function

'---------- 日期 / 文本 ----------
Private Function 列头显示(ByVal cell As Range) As String
    Dim t As String, v As Variant
    t = Trim$(CStr(cell.Text))
    If Len(t) > 0 Then
        列头显示 = t
        Exit Function
    End If
    v = cell.Value2
    If 是日期序列(v) Then
        列头显示 = Format$(CDate(v), "mmm-yy")
    Else
        列头显示 = KM文本(v)
    End If
End Function

' 周区间：按显示原文匹配（9/1`9/7）
' 月列：看单元格真实日期（Dec-27 实际是 2027/12/1 → YM:2027-12），不用显示文本硬解析，避免写成 12月27日
Private Function 列头键(ByVal cell As Range) As String
    Dim t As String, v As Variant, d As Date, m As Long, y As Long
    t = Trim$(CStr(cell.Text))
    t = Replace(t, "～", "`")
    t = Replace(t, "~", "`")
    t = Replace(t, " ", "")
    If InStr(t, "`") > 0 Then
        列头键 = UCase$(t)
        Exit Function
    End If
    If InStr(t, "/") > 0 And Not KM是月头(t) Then
        列头键 = UCase$(t)
        Exit Function
    End If
    v = cell.Value2
    If 是日期序列(v) Then
        d = CDate(v)
        列头键 = "YM:" & Year(d) & "-" & Right$("0" & Month(d), 2)
        Exit Function
    End If
    If KM解析月年(t, m, y) Then
        列头键 = "YM:" & y & "-" & Right$("0" & m, 2)
        Exit Function
    End If
    列头键 = UCase$(t)
End Function

Private Function 是日期序列(ByVal v As Variant) As Boolean
    On Error GoTo Bad
    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then
        是日期序列 = False
    ElseIf IsDate(v) Then
        是日期序列 = True
    ElseIf IsNumeric(v) Then
        是日期序列 = (CDbl(v) >= 20000# And CDbl(v) <= 80000#)
    Else
        是日期序列 = False
    End If
    Exit Function
Bad:
    是日期序列 = False
End Function

Private Function 规范原文(ByVal s As String) As String
    s = Trim$(s)
    s = Replace(s, "～", "`")
    s = Replace(s, "~", "`")
    s = Replace(s, " ", "")
    规范原文 = UCase$(s)
End Function

Private Function KM是日期头(ByVal s As String) As Boolean
    Dim t As String
    t = Trim$(s)
    If Len(t) = 0 Then KM是日期头 = False: Exit Function
    If StrComp(t, "NA", vbTextCompare) = 0 Then KM是日期头 = False: Exit Function
    If KM含有(t, "总需求") Then KM是日期头 = False: Exit Function
    If KM含有(t, "差异") Then KM是日期头 = False: Exit Function
    If KM含有(t, "MC") Then KM是日期头 = False: Exit Function
    If KM含有(t, "》") Then KM是日期头 = False: Exit Function
    If KM是月头(t) Then KM是日期头 = True: Exit Function
    If KM含有(t, "`") Then KM是日期头 = True: Exit Function
    If KM含有(t, "/") Then KM是日期头 = True: Exit Function
    If KM含有(t, "-") And Not KM含有(t, "月") Then
        KM是日期头 = True
    Else
        KM是日期头 = False
    End If
End Function

Private Function KM是月头(ByVal s As String) As Boolean
    Dim u As String, v As Double
    u = UCase$(Trim$(s))
    If Len(u) = 0 Then KM是月头 = False: Exit Function
    If KM含有(u, "JAN") Then KM是月头 = True: Exit Function
    If KM含有(u, "FEB") Then KM是月头 = True: Exit Function
    If KM含有(u, "MAR") Then KM是月头 = True: Exit Function
    If KM含有(u, "APR") Then KM是月头 = True: Exit Function
    If KM含有(u, "MAY") Then KM是月头 = True: Exit Function
    If KM含有(u, "JUN") Then KM是月头 = True: Exit Function
    If KM含有(u, "JUL") Then KM是月头 = True: Exit Function
    If KM含有(u, "AUG") Then KM是月头 = True: Exit Function
    If KM含有(u, "SEP") Then KM是月头 = True: Exit Function
    If KM含有(u, "OCT") Then KM是月头 = True: Exit Function
    If KM含有(u, "NOV") Then KM是月头 = True: Exit Function
    If KM含有(u, "DEC") Then KM是月头 = True: Exit Function
    If KM含有(u, "月") And Not KM含有(u, "差异") Then KM是月头 = True: Exit Function
    On Error Resume Next
    If IsNumeric(u) Then
        v = CDbl(u)
        If v >= 20000# And v <= 80000# Then
            KM是月头 = True
            Exit Function
        End If
    End If
    On Error GoTo 0
    KM是月头 = False
End Function

Private Function KM规范日期头(ByVal s As String) As String
    Dim m As Long, y As Long
    s = UCase$(Trim$(s))
    s = Replace(s, "～", "`")
    s = Replace(s, "~", "`")
    s = Replace(s, " ", "")
    If InStr(s, "`") > 0 Or InStr(s, "/") > 0 Or (InStr(s, ".") > 0 And InStr(s, "-") > 0) Then
        If InStr(s, "-") > 0 Then s = Replace(s, "-", "`")
        KM规范日期头 = s
        Exit Function
    End If
    If KM解析月年(s, m, y) Then
        KM规范日期头 = CStr(y) & "-" & Right$("0" & CStr(m), 2)
    Else
        KM规范日期头 = s
    End If
End Function

Private Function KM解析月年(ByVal s As String, ByRef m As Long, ByRef y As Long) As Boolean
    Dim p As Long, leftP As String, rightP As String, mm As Long
    KM解析月年 = False
    p = InStr(s, "-")
    If p <= 1 Or p = Len(s) Then Exit Function
    leftP = Left$(s, p - 1)
    rightP = Mid$(s, p + 1)
    mm = KM月份号(leftP)
    If mm > 0 And IsNumeric(rightP) Then
        m = mm
        y = KM两位年(CLng(rightP))
        KM解析月年 = True
        Exit Function
    End If
    mm = KM月份号(rightP)
    If mm > 0 And IsNumeric(leftP) Then
        m = mm
        y = KM两位年(CLng(leftP))
        KM解析月年 = True
    End If
End Function

Private Function KM解析年月键(ByVal s As String, ByRef m As Long, ByRef y As Long) As Boolean
    Dim p As Long, leftP As String, rightP As String, parts As Variant
    KM解析年月键 = False
    If InStr(s, "/") > 0 Then
        parts = Split(s, "/")
        If UBound(parts) >= 1 Then
            If IsNumeric(parts(0)) And IsNumeric(parts(1)) Then
                If CLng(parts(0)) >= 2000 And CLng(parts(1)) >= 1 And CLng(parts(1)) <= 12 Then
                    y = CLng(parts(0))
                    m = CLng(parts(1))
                    KM解析年月键 = True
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
            KM解析年月键 = True
        End If
    End If
End Function

Private Function KM周头月份(ByVal s As String) As Long
    Dim t As String, p As Long, leftP As String, slash As Long, mm As Long
    KM周头月份 = 0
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
    If mm >= 1 And mm <= 12 Then KM周头月份 = mm
End Function

Private Function KM月份号(ByVal s As String) As Long
    s = UCase$(Trim$(s))
    Select Case Left$(s, 3)
        Case "JAN": KM月份号 = 1
        Case "FEB": KM月份号 = 2
        Case "MAR": KM月份号 = 3
        Case "APR": KM月份号 = 4
        Case "MAY": KM月份号 = 5
        Case "JUN": KM月份号 = 6
        Case "JUL": KM月份号 = 7
        Case "AUG": KM月份号 = 8
        Case "SEP": KM月份号 = 9
        Case "OCT": KM月份号 = 10
        Case "NOV": KM月份号 = 11
        Case "DEC": KM月份号 = 12
        Case Else: KM月份号 = 0
    End Select
End Function

Private Function KM两位年(ByVal n As Long) As Long
    If n < 100 Then
        KM两位年 = 2000 + n
    Else
        KM两位年 = n
    End If
End Function

Private Function KM到料键(ByVal s As String) As String
    s = KM规范料号(s)
    If Right$(s, 1) = "*" Then s = Left$(s, Len(s) - 1)
    KM到料键 = Trim$(s)
End Function

Private Function KM规范料号(ByVal s As String) As String
    s = Trim$(s)
    If Right$(s, 4) = "-SUM" Then s = Left$(s, Len(s) - 4)
    KM规范料号 = Trim$(s)
End Function

Private Function KM是光学投产列(ByVal h1 As String) As Boolean
    KM是光学投产列 = KM含有(h1, "投产") And (KM含有(h1, "DP") Or KM含有(h1, "光学") Or KM含有(h1, "光学"))
End Function

Private Function KM含有(ByVal s As String, ByVal needle As String) As Boolean
    Dim a As String, b As String
    If Len(needle) = 0 Then
        KM含有 = True
        Exit Function
    End If
    a = UCase$(s)
    b = UCase$(needle)
    KM含有 = (a Like "*" & b & "*")
End Function

Private Function KM文本(ByVal v As Variant) As String
    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then
        KM文本 = ""
    Else
        KM文本 = Trim$(CStr(v))
    End If
End Function

Private Function KM数字(ByVal v As Variant) As Double
    Dim s As String
    On Error GoTo Bad
    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then
        KM数字 = 0
    ElseIf IsNumeric(v) Then
        KM数字 = CDbl(v)
    Else
        s = Trim$(CStr(v))
        s = Replace(s, ",", "")
        s = Replace(s, " ", "")
        If IsNumeric(s) Then
            KM数字 = CDbl(s)
        Else
            KM数字 = 0
        End If
    End If
    Exit Function
Bad:
    KM数字 = 0
End Function

Private Function ColLetterKM(ByVal col As Long) As String
    Dim n As Long, a As Long, s As String
    n = col
    s = ""
    Do While n > 0
        n = n - 1
        a = n - (n \ 26) * 26
        s = Chr$(65 + a) & s
        n = n \ 26
    Loop
    ColLetterKM = s
End Function

