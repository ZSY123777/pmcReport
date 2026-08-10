Attribute VB_Name = "modDemandPlan"
Option Explicit

' 需求计划 Excel 模板：各 Sheet 按钮按 ActiveSheet 下载/上传
' 配置「数据源」= 数据库：ADO 直连 SQL Server（无需 poi-service）
' 配置「数据源」= API：HTTP 调用 poi-service

Private Const CFG_SHEET As String = "配置"
Private Const SHEET_CHANGE As String = "变更数据"
Private Const SHEET_PROJECT As String = "项目信息"
Private Const SHEET_YIELD As String = "良率"
Private Const DATA_START_ROW As Long = 2

Private Const CHANGE_FIXED_COLS As Long = 10
Private Const PROJECT_COLS As Long = 19
Private Const YIELD_FIXED_COLS As Long = 12   ' id + PC..AVG（共 12 列，其后为周列）

' 与 upload.xlsm 相同默认（配置表被说明文字占用时回退）
Private Const DB_SERVER_DEFAULT As String = "10.162.122.141,1433"
Private Const DB_NAME_DEFAULT As String = "BudgetDB"
Private Const DB_USER_DEFAULT As String = "SA"
Private Const DB_PWD_DEFAULT As String = "Pmcpassword@1"
Private Const LOG_SHEET As String = "上传日志"

' ---------- 通用按钮入口（各 Sheet 按钮都绑这两个宏）----------
Public Sub SheetDownload_Click()
    On Error GoTo ErrHandler
    Select Case ActiveSheet.Name
        Case SHEET_CHANGE: DownloadChangeData
        Case SHEET_PROJECT: DownloadProjectInfo
        Case SHEET_YIELD: DownloadYieldData
        Case Else
            MsgBox "当前工作表【" & ActiveSheet.Name & "】不支持下载。", vbExclamation, "需求计划"
    End Select
    Exit Sub
ErrHandler:
    MsgBox "下载失败：" & Err.Description, vbCritical, "需求计划"
End Sub

Public Sub SheetUpload_Click()
    On Error GoTo ErrHandler
    Select Case ActiveSheet.Name
        Case SHEET_CHANGE: UploadChangeData
        Case SHEET_PROJECT: UploadProjectInfo
        Case SHEET_YIELD: UploadYieldData
        Case Else
            MsgBox "当前工作表【" & ActiveSheet.Name & "】不支持上传。", vbExclamation, "需求计划"
    End Select
    Exit Sub
ErrHandler:
    MsgBox "上传失败：" & Err.Description, vbCritical, "需求计划"
End Sub

' 兼容旧按钮名
Public Sub 按钮1_Click()
    SheetDownload_Click
End Sub

Public Sub 按钮2_Click()
    SheetUpload_Click
End Sub

' ---------- 下载 ----------
Public Sub DownloadChangeData()
    On Error GoTo ErrHandler
    Dim wsCfg As Worksheet
    Dim wsData As Worksheet
    Dim apiBase As String
    Dim startYear As Long
    Dim endYear As Long
    Dim url As String
    Dim resp As String
    Dim weekHeaders() As String
    Dim rows As Collection
    Dim rowCount As Long
    
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.Calculation = xlCalculationManual
    
    Set wsCfg = ThisWorkbook.Worksheets(CFG_SHEET)
    Set wsData = ActiveSheet
    If wsData.Name <> SHEET_CHANGE Then
        Err.Raise vbObjectError + 10, , "请在【变更数据】工作表上点击下载"
    End If
    
    apiBase = GetApiBase(wsCfg)
    GetYearRange wsCfg, startYear, endYear
    
    weekHeaders = BuildWeekHeadersFromConfig(wsCfg)
    If WeekHeaderCount(weekHeaders) <= 0 Then
        Err.Raise vbObjectError + 2, , "无法根据配置生成周列表头"
    End If
    
    ApplyChangeDataHeaders wsData, weekHeaders
    
    If UseDatabaseMode(wsCfg) Then
        Application.StatusBar = "正在从数据库下载变更数据…"
        Set rows = DbLoadChangeDataRows(wsCfg, startYear, endYear)
    Else
        url = apiBase & "/lplan/demand-plan/list?startYear=" & startYear & "&endYear=" & endYear
        Application.StatusBar = "正在下载：" & url
        resp = HttpGetUtf8(url)
        Set rows = ParseDemandPlanListResponse(resp)
    End If
    rowCount = rows.Count
    
    ClearSheetBody wsData, DATA_START_ROW
    WriteChangeDataRowsBulk wsData, rows, weekHeaders
    
    Application.StatusBar = False
    Application.Calculation = xlCalculationAutomatic
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    
    ShowInfoIfNotSilent wsCfg, "下载完成：共 " & rowCount & " 条（年份 " & startYear & " ~ " & endYear & "）"
    Exit Sub
    
ErrHandler:
    Application.StatusBar = False
    Application.Calculation = xlCalculationAutomatic
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    MsgBox "下载失败：" & Err.Description, vbCritical, "需求计划"
End Sub

' ---------- 上传变更数据 ----------
Public Sub UploadChangeData()
    On Error GoTo ErrHandler
    Dim wsCfg As Worksheet
    Dim wsData As Worksheet
    Dim apiBase As String
    Dim year As Long
    Dim startYear As Long
    Dim endYear As Long
    Dim url As String
    Dim body As String
    Dim resp As String
    Dim weekHeaders() As String
    Dim n As Long
    
    Set wsCfg = ThisWorkbook.Worksheets(CFG_SHEET)
    Set wsData = ActiveSheet
    If wsData.Name <> SHEET_CHANGE Then
        Err.Raise vbObjectError + 10, , "请在【变更数据】工作表上点击上传"
    End If
    
    apiBase = GetApiBase(wsCfg)
    GetYearRange wsCfg, startYear, endYear
    year = startYear
    
    weekHeaders = ReadWeekHeadersFromSheet(wsData)
    If WeekHeaderCount(weekHeaders) <= 0 Then weekHeaders = BuildWeekHeadersFromConfig(wsCfg)
    If WeekHeaderCount(weekHeaders) <= 0 Then
        Err.Raise vbObjectError + 4, , "无法识别周列表头，请先下载数据或检查配置表月份范围"
    End If
    
    If UseDatabaseMode(wsCfg) Then
        Application.ScreenUpdating = False
        Application.StatusBar = "正在写入数据库…"
        ShowInfoIfNotSilent wsCfg, DbSaveChangeDataFromSheet(wsData, wsCfg, year, weekHeaders)
        Application.StatusBar = False
        Application.ScreenUpdating = True
        Exit Sub
    End If
    
    UploadLogClear
    UploadLog "0-模式", "下载+上传=API"
    UploadLog "0-参数", "year=" & year & " apiBase=" & apiBase & " 周列=" & WeekHeaderCount(weekHeaders)
    body = BuildChangeDataUploadJson(wsData, weekHeaders, CStr(year), n)
    UploadLog "1-拼JSON", "行数n=" & n & " body长度=" & Len(body)
    If n = 0 Then
        MsgBox "没有可上传的数据行（请填写项目名称或项目代码）", vbExclamation, "需求计划"
        Exit Sub
    End If
    url = apiBase & "/lplan/demand-plan/change-data"
    Application.ScreenUpdating = False
    resp = HttpPostUtf8(url, body)
    Application.ScreenUpdating = True
    UploadLog "2-响应", Left$(resp, 500)
    ShowInfoIfNotSilent wsCfg, "上传完成：" & ParseApiResultMessage(resp) & vbCrLf & "（共提交 " & n & " 条）"
    Exit Sub
    
ErrHandler:
    Application.StatusBar = False
    Application.ScreenUpdating = True
    UploadLog "上传失败", "Err=" & Err.Number & " " & Err.Description & " Erl=" & Erl
    MsgBox "上传失败：" & Err.Description & "（错误号 " & Err.Number & "，行号 " & Erl & "）" & vbCrLf _
        & "详见工作表【" & LOG_SHEET & "】", vbCritical, "需求计划"
End Sub

' ---------- 项目信息：下载 / 上传 ----------
Public Sub DownloadProjectInfo()
    On Error GoTo ErrHandler
    Dim wsCfg As Worksheet
    Dim ws As Worksheet
    Dim apiBase As String
    Dim startYear As Long, endYear As Long
    Dim url As String, resp As String
    Dim rows As Collection
    Dim projects As Collection
    Dim n As Long
    
    Set wsCfg = ThisWorkbook.Worksheets(CFG_SHEET)
    Set ws = ActiveSheet
    If ws.Name <> SHEET_PROJECT Then Err.Raise vbObjectError + 11, , "请在【项目信息】工作表操作"
    
    GetYearRange wsCfg, startYear, endYear
    If UseDatabaseMode(wsCfg) Then
        Application.StatusBar = "正在从数据库下载项目…"
        Set rows = DbLoadChangeDataRows(wsCfg, startYear, endYear)
    Else
        apiBase = GetApiBase(wsCfg)
        url = apiBase & "/lplan/demand-plan/list?startYear=" & startYear & "&endYear=" & endYear
        Application.StatusBar = "正在下载项目：" & url
        resp = HttpGetUtf8(url)
        Set rows = ParseDemandPlanListResponse(resp)
    End If
    Set projects = DedupeToProjectRows(rows)
    n = projects.Count
    ClearSheetBody ws, DATA_START_ROW
    WriteProjectRowsBulk ws, projects
    Application.StatusBar = False
    ShowInfoIfNotSilent wsCfg, "项目下载完成：共 " & n & " 个项目（年份 " & startYear & " ~ " & endYear & "）"
    Exit Sub
ErrHandler:
    Application.StatusBar = False
    MsgBox "项目下载失败：" & Err.Description, vbCritical, "需求计划"
End Sub

Public Sub UploadProjectInfo()
    On Error GoTo ErrHandler
    Dim wsCfg As Worksheet
    Dim ws As Worksheet
    Dim apiBase As String
    Dim year As Long, startYear As Long, endYear As Long
    Dim newRows As Collection, changeRows As Collection
    Dim body As String, resp As String
    Dim nNew As Long, nChg As Long
    
    Set wsCfg = ThisWorkbook.Worksheets(CFG_SHEET)
    Set ws = ActiveSheet
    If ws.Name <> SHEET_PROJECT Then Err.Raise vbObjectError + 12, , "请在【项目信息】工作表操作"
    
    GetYearRange wsCfg, startYear, endYear
    year = startYear
    ReadProjectRowsForUpload ws, year, newRows, changeRows
    nNew = newRows.Count
    nChg = changeRows.Count
    If nNew = 0 And nChg = 0 Then
        MsgBox "没有可上传的项目行", vbExclamation, "需求计划"
        Exit Sub
    End If
    
    If UseDatabaseMode(wsCfg) Then
        If nNew > 0 Then
            ShowInfoIfNotSilent wsCfg, "新增项目：" & DbSaveProjectsInsert(wsCfg, year, ExpandProjectsForInsert(newRows))
        End If
        If nChg > 0 Then
            ShowInfoIfNotSilent wsCfg, "变更项目：" & DbUpdateProjects(wsCfg, year, changeRows) & "（" & nChg & " 条）"
        End If
        Exit Sub
    End If
    apiBase = GetApiBase(wsCfg)
    If nNew > 0 Then
        body = BuildChangeDataSaveJson(CStr(year), ExpandProjectsForInsert(newRows))
        resp = HttpPostUtf8(apiBase & "/lplan/demand-plan/projects", body)
        ShowInfoIfNotSilent wsCfg, "新增项目：" & ParseApiResultMessage(resp)
    End If
    If nChg > 0 Then
        body = BuildChangeDataSaveJson(CStr(year), changeRows)
        resp = HttpPostUtf8(apiBase & "/lplan/demand-plan/projects/update", body)
        ShowInfoIfNotSilent wsCfg, "变更项目：" & ParseApiResultMessage(resp) & "（" & nChg & " 条）"
    End If
    Exit Sub
ErrHandler:
    Application.StatusBar = False
    MsgBox "项目上传失败：" & Err.Description, vbCritical, "需求计划"
End Sub

' ---------- 良率：下载 / 上传 ----------
Public Sub DownloadYieldData()
    On Error GoTo ErrHandler
    Dim wsCfg As Worksheet
    Dim ws As Worksheet
    Dim apiBase As String
    Dim startYear As Long, endYear As Long
    Dim url As String, resp As String
    Dim weekHeaders() As String
    Dim rows As Collection
    Dim n As Long
    
    Set wsCfg = ThisWorkbook.Worksheets(CFG_SHEET)
    Set ws = ActiveSheet
    If ws.Name <> SHEET_YIELD Then Err.Raise vbObjectError + 13, , "请在【良率】工作表操作"
    
    apiBase = GetApiBase(wsCfg)
    GetYearRange wsCfg, startYear, endYear
    weekHeaders = BuildWeekHeadersFromConfig(wsCfg)
    If WeekHeaderCount(weekHeaders) <= 0 Then Err.Raise vbObjectError + 2, , "无法生成周列表头"
    ApplyYieldHeaders ws, weekHeaders
    If UseDatabaseMode(wsCfg) Then
        Application.StatusBar = "正在从数据库下载良率…"
        Set rows = DbLoadYieldRows(wsCfg, startYear, endYear)
    Else
        url = apiBase & "/lplan/demand-plan/yield/list?startYear=" & startYear & "&endYear=" & endYear
        Application.StatusBar = "正在下载良率：" & url
        resp = HttpGetUtf8(url)
        Set rows = ParseDemandPlanListResponse(resp)
    End If
    n = rows.Count
    ClearSheetBody ws, DATA_START_ROW
    WriteYieldRowsBulk ws, rows, weekHeaders
    Application.StatusBar = False
    ShowInfoIfNotSilent wsCfg, "良率下载完成：共 " & n & " 条"
    Exit Sub
ErrHandler:
    Application.StatusBar = False
    MsgBox "良率下载失败：" & Err.Description, vbCritical, "需求计划"
End Sub

Public Sub UploadYieldData()
    On Error GoTo ErrHandler
    Dim wsCfg As Worksheet
    Dim ws As Worksheet
    Dim apiBase As String
    Dim year As Long, startYear As Long, endYear As Long
    Dim weekHeaders() As String
    Dim newRows As Collection, updRows As Collection
    Dim body As String, resp As String
    Dim nNew As Long, nUpd As Long
    
    Set wsCfg = ThisWorkbook.Worksheets(CFG_SHEET)
    Set ws = ActiveSheet
    If ws.Name <> SHEET_YIELD Then Err.Raise vbObjectError + 14, , "请在【良率】工作表操作"
    
    GetYearRange wsCfg, startYear, endYear
    year = startYear
    weekHeaders = ReadWeekHeadersFromSheetYield(ws)
    If WeekHeaderCount(weekHeaders) <= 0 Then weekHeaders = BuildWeekHeadersFromConfig(wsCfg)
    ReadYieldRowsForUpload ws, weekHeaders, year, newRows, updRows
    nNew = newRows.Count
    nUpd = updRows.Count
    If nNew = 0 And nUpd = 0 Then
        MsgBox "没有可上传的良率行", vbExclamation, "需求计划"
        Exit Sub
    End If
    If UseDatabaseMode(wsCfg) Then
        If nNew > 0 Then
            ShowInfoIfNotSilent wsCfg, "良率新增：" & DbSaveYieldInsert(wsCfg, year, newRows)
        End If
        If nUpd > 0 Then
            ShowInfoIfNotSilent wsCfg, "良率修改：" & DbSaveYieldUpdate(wsCfg, year, updRows)
        End If
        Exit Sub
    End If
    apiBase = GetApiBase(wsCfg)
    If nNew > 0 Then
        body = BuildChangeDataSaveJson(CStr(year), newRows)
        resp = HttpPostUtf8(apiBase & "/lplan/demand-plan/yield/save", body)
        ShowInfoIfNotSilent wsCfg, "良率新增：" & ParseApiResultMessage(resp) & "（" & nNew & " 条）"
    End If
    If nUpd > 0 Then
        body = BuildChangeDataSaveJson(CStr(year), updRows)
        resp = HttpPostUtf8(apiBase & "/lplan/demand-plan/yield/update", body)
        ShowInfoIfNotSilent wsCfg, "良率修改：" & ParseApiResultMessage(resp) & "（" & nUpd & " 条）"
    End If
    Exit Sub
ErrHandler:
    Application.StatusBar = False
    MsgBox "良率上传失败：" & Err.Description, vbCritical, "需求计划"
End Sub

Private Sub ShowInfoIfNotSilent(ByVal wsCfg As Worksheet, ByVal msg As String)
    Dim silent As String
    silent = Trim$(CStr(wsCfg.Range("B6").Value))
    If silent = "是" Or LCase$(silent) = "yes" Or silent = "1" Then
        Application.StatusBar = msg
    Else
        MsgBox msg, vbInformation, "需求计划"
    End If
End Sub

' ---------- 配置读取 ----------
Private Function GetApiBase(ByVal wsCfg As Worksheet) As String
    Dim s As String
    s = Trim$(CStr(wsCfg.Range("B5").Value))
    If Len(s) = 0 Or InStr(1, s, "http", vbTextCompare) = 0 Then s = "http://localhost:8081/poi-api"
    GetApiBase = TrimTrailingSlash(s)
End Function

Private Sub GetYearRange(ByVal wsCfg As Worksheet, ByRef startYear As Long, ByRef endYear As Long)
    startYear = YearFromMonthText(CStr(wsCfg.Range("B3").Value))
    endYear = YearFromMonthText(CStr(wsCfg.Range("B4").Value))
    If startYear = 0 Or endYear = 0 Then
        startYear = CLng(Val(wsCfg.Range("B2").Value))
        endYear = startYear
    End If
    If startYear = 0 Then Err.Raise vbObjectError + 1, , "请在「配置」表填写年份或起始月/结束月"
    If endYear < startYear Then
        Dim t As Long
        t = startYear
        startYear = endYear
        endYear = t
    End If
End Sub

Private Function TrimTrailingSlash(ByVal s As String) As String
    TrimTrailingSlash = s
    Do While Len(TrimTrailingSlash) > 0 And Right$(TrimTrailingSlash, 1) = "/"
        TrimTrailingSlash = Left$(TrimTrailingSlash, Len(TrimTrailingSlash) - 1)
    Loop
End Function

Private Function YearFromMonthText(ByVal txt As String) As Long
    Dim p As Long
    txt = Trim$(txt)
    If Len(txt) = 0 Then YearFromMonthText = 0: Exit Function
    p = InStr(1, txt, "/")
    If p > 0 Then YearFromMonthText = CLng(Val(Left$(txt, p - 1))) Else YearFromMonthText = CLng(Val(txt))
End Function

Private Sub ParseYearMonth(ByVal txt As String, ByRef y As Long, ByRef m As Long)
    Dim p As Long
    y = 0: m = 0
    txt = Trim$(txt)
    If Len(txt) = 0 Then Exit Sub
    p = InStr(1, txt, "/")
    If p > 0 Then
        y = CLng(Val(Left$(txt, p - 1)))
        m = CLng(Val(Mid$(txt, p + 1)))
    Else
        y = CLng(Val(txt)): m = 1
    End If
End Sub

Private Function BuildWeekHeadersFromConfig(ByVal wsCfg As Worksheet) As String()
    Dim sy As Long, sm As Long, ey As Long, em As Long
    Dim labels As Collection
    Dim y As Long, m As Long
    Dim arr() As String
    Dim i As Long
    
    ParseYearMonth CStr(wsCfg.Range("B3").Value), sy, sm
    ParseYearMonth CStr(wsCfg.Range("B4").Value), ey, em
    If sy = 0 Or ey = 0 Then
        sy = CLng(Val(wsCfg.Range("B2").Value)): ey = sy: sm = 1: em = 12
    End If
    
    Set labels = New Collection
    y = sy: m = sm
    Do While y < ey Or (y = ey And m <= em)
        labels.Add CStr(y) & "/" & CStr(m) & "/1"
        labels.Add CStr(y) & "/" & CStr(m) & "/8"
        labels.Add CStr(y) & "/" & CStr(m) & "/15"
        labels.Add CStr(y) & "/" & CStr(m) & "/22"
        m = m + 1
        If m > 12 Then m = 1: y = y + 1
    Loop
    
    If labels.Count = 0 Then
        Err.Raise vbObjectError + 3, , "配置表起始月/结束月无效"
    End If
    ReDim arr(0 To labels.Count - 1)
    For i = 1 To labels.Count: arr(i - 1) = labels(i): Next i
    BuildWeekHeadersFromConfig = arr
End Function

Private Function WeekHeaderCount(ByRef weekHeaders() As String) As Long
    On Error Resume Next
    WeekHeaderCount = UBound(weekHeaders) - LBound(weekHeaders) + 1
    If Err.Number <> 0 Then WeekHeaderCount = 0
    On Error GoTo 0
End Function

Private Function ReadWeekHeadersFromSheet(ByVal ws As Worksheet) As String()
    ReadWeekHeadersFromSheet = ReadWeekHeadersFromSheetAfterCol(ws, CHANGE_FIXED_COLS)
End Function

Private Function IsWeekAnchorKey(ByVal s As String) As Boolean
    Dim p() As String
    s = Trim$(s)
    p = Split(s, "/")
    If UBound(p) <> 2 Then Exit Function
    If Not IsNumeric(p(0)) Or Not IsNumeric(p(1)) Or Not IsNumeric(p(2)) Then Exit Function
    Select Case CLng(p(2))
        Case 1, 8, 15, 22: IsWeekAnchorKey = (CLng(p(1)) >= 1 And CLng(p(1)) <= 12)
        Case Else: IsWeekAnchorKey = False
    End Select
End Function

' ---------- 通用：清表体 ----------
Private Sub ClearSheetBody(ByVal ws As Worksheet, ByVal startRow As Long)
    Dim lastRow As Long
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    If lastRow >= startRow Then
        ws.Range(ws.Cells(startRow, 1), ws.Cells(lastRow, ws.Columns.Count)).ClearContents
    End If
End Sub

' ---------- 项目信息辅助 ----------
Private Function ProjectKey8(ByVal d As Object) As String
    ProjectKey8 = NzStr(d, "PC") & vbTab & NzStr(d, "产品组") & vbTab & NzStr(d, "PM") & vbTab _
        & NzStr(d, "项目名称") & vbTab & NzStr(d, "项目代码") & vbTab & NzStr(d, "厂区") & vbTab _
        & NzStr(d, "线别") & vbTab & NzStr(d, "制程")
End Function

Private Function DedupeToProjectRows(ByVal rows As Collection) As Collection
    Dim map As Object
    Dim result As New Collection
    Dim i As Long
    Dim rowDict As Object
    Dim key As String
    Dim keys As Variant
    Dim j As Long
    Set map = CreateObject("Scripting.Dictionary")
    For i = 1 To rows.Count
        Set rowDict = CollectionItemAsDictionary(rows, i)
        key = ProjectKey8(rowDict)
        If Len(key) > 0 Then map(key) = rowDict
    Next i
    keys = map.Keys
    If IsArray(keys) Then
        For j = LBound(keys) To UBound(keys)
            result.Add map(keys(j))
        Next j
    End If
    Set DedupeToProjectRows = result
End Function

Private Sub WriteProjectRowsBulk(ByVal ws As Worksheet, ByVal projects As Collection)
    Dim n As Long, i As Long
    Dim d As Object
    Dim data() As Variant
    n = projects.Count
    If n = 0 Then Exit Sub
    ReDim data(1 To n, 1 To PROJECT_COLS)
    For i = 1 To n
        Set d = CollectionItemAsDictionary(projects, i)
        data(i, 1) = ""
        data(i, 2) = NzStr(d, "PC")
        data(i, 3) = NzStr(d, "产品组")
        data(i, 4) = NzStr(d, "PM")
        data(i, 5) = NzStr(d, "项目名称")
        data(i, 6) = NzStr(d, "项目代码")
        data(i, 7) = NzStr(d, "厂区")
        data(i, 8) = NzStr(d, "线别")
        data(i, 9) = NzStr(d, "制程")
        data(i, 10) = NzStr(d, "制程周期")
        data(i, 11) = NzStr(d, "PC")
        data(i, 12) = NzStr(d, "产品组")
        data(i, 13) = NzStr(d, "PM")
        data(i, 14) = NzStr(d, "项目名称")
        data(i, 15) = NzStr(d, "项目代码")
        data(i, 16) = NzStr(d, "厂区")
        data(i, 17) = NzStr(d, "线别")
        data(i, 18) = NzStr(d, "制程")
        data(i, 19) = NzStr(d, "制程周期")
    Next i
    ws.Range(ws.Cells(DATA_START_ROW, 1), ws.Cells(DATA_START_ROW + n - 1, PROJECT_COLS)).Value2 = data
End Sub

Private Sub ReadProjectRowsForUpload(ByVal ws As Worksheet, ByVal year As Long, _
    ByRef newRows As Collection, ByRef changeRows As Collection)
    Dim lastRow As Long, r As Long
    Dim op As String
    Dim d As Object
    Set newRows = New Collection
    Set changeRows = New Collection
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    For r = DATA_START_ROW To lastRow
        op = Trim$(CStr(ws.Cells(r, 1).Value))
        If Len(Trim$(CStr(ws.Cells(r, 5).Value))) = 0 And Len(Trim$(CStr(ws.Cells(r, 6).Value))) = 0 Then GoTo NextR
        Set d = CreateObject("Scripting.Dictionary")
        d("year") = CStr(year)
        d("PC") = CellStr(ws.Cells(r, 2))
        d("产品组") = CellStr(ws.Cells(r, 3))
        d("PM") = CellStr(ws.Cells(r, 4))
        d("项目名称") = CellStr(ws.Cells(r, 5))
        d("项目代码") = CellStr(ws.Cells(r, 6))
        d("厂区") = CellStr(ws.Cells(r, 7))
        d("线别") = CellStr(ws.Cells(r, 8))
        d("制程") = CellStr(ws.Cells(r, 9))
        d("制程周期") = CellStr(ws.Cells(r, 10))
        If op = "变更" Then
            d("__old_PC") = CellStr(ws.Cells(r, 11))
            d("__old_产品组") = CellStr(ws.Cells(r, 12))
            d("__old_PM") = CellStr(ws.Cells(r, 13))
            d("__old_项目名称") = CellStr(ws.Cells(r, 14))
            d("__old_项目代码") = CellStr(ws.Cells(r, 15))
            d("__old_厂区") = CellStr(ws.Cells(r, 16))
            d("__old_线别") = CellStr(ws.Cells(r, 17))
            d("__old_制程") = CellStr(ws.Cells(r, 18))
            d("__old_制程周期") = CellStr(ws.Cells(r, 19))
            changeRows.Add d
        Else
            newRows.Add d
        End If
NextR:
    Next r
End Sub

Private Function ExpandProjectsForInsert(ByVal rows As Collection) As Collection
    Dim result As New Collection
    Dim items As Variant
    Dim i As Long, j As Long
    Dim base As Object
    Dim d As Object
    items = Array("Plan Input", "Real Input", "Plan Output")
    For i = 1 To rows.Count
        Set base = CollectionItemAsDictionary(rows, i)
        For j = LBound(items) To UBound(items)
            Set d = CreateObject("Scripting.Dictionary")
            CopyDictKeys base, d, False
            d("Item") = CStr(items(j))
            result.Add d
        Next j
    Next i
    Set ExpandProjectsForInsert = result
End Function

Private Sub CopyDictKeys(ByVal src As Object, ByVal dest As Object, ByVal includeUnderscore As Boolean)
    Dim keys As Variant
    Dim i As Long
    Dim k As String
    keys = src.Keys
    If Not IsArray(keys) Then Exit Sub
    For i = LBound(keys) To UBound(keys)
        k = CStr(keys(i))
        If includeUnderscore Or Left$(k, 1) <> "_" Then
            If Not dest.Exists(k) Then dest.Add k, src(k)
        End If
    Next i
End Sub

' ---------- 良率辅助 ----------
Private Sub ApplyYieldHeaders(ByVal ws As Worksheet, ByRef weekHeaders() As String)
    Dim hdr As Variant
    Dim i As Long, col As Long
    hdr = Array("id", "PC", "产品组", "PM", "项目名称", "项目代码", "厂区", "线别", "制程", "制程周期", "Item", "AVG")
    For i = LBound(hdr) To UBound(hdr)
        ws.Cells(1, i - LBound(hdr) + 1).Value = hdr(i)
    Next i
    col = YIELD_FIXED_COLS + 1
    For i = LBound(weekHeaders) To UBound(weekHeaders)
        ws.Cells(1, col).Value = weekHeaders(i)
        col = col + 1
    Next i
    StyleHeaderRow ws, col - 1
End Sub

Private Sub WriteYieldRowsBulk(ByVal ws As Worksheet, ByVal rows As Collection, ByRef weekHeaders() As String)
    Dim n As Long, wkCnt As Long, totalCols As Long
    Dim data() As Variant
    Dim i As Long, wi As Long, c As Long
    Dim rowDict As Object
    Dim v As Variant
    n = rows.Count
    If n = 0 Then Exit Sub
    wkCnt = WeekHeaderCount(weekHeaders)
    totalCols = YIELD_FIXED_COLS + wkCnt
    ReDim data(1 To n, 1 To totalCols)
    For i = 1 To n
        Set rowDict = CollectionItemAsDictionary(rows, i)
        If rowDict.Exists("id") Then data(i, 1) = CStr(rowDict("id")) Else data(i, 1) = ""
        data(i, 2) = NzStr(rowDict, "PC")
        data(i, 3) = NzStr(rowDict, "产品组")
        data(i, 4) = NzStr(rowDict, "PM")
        data(i, 5) = NzStr(rowDict, "项目名称")
        data(i, 6) = NzStr(rowDict, "项目代码")
        data(i, 7) = NzStr(rowDict, "厂区")
        data(i, 8) = NzStr(rowDict, "线别")
        data(i, 9) = NzStr(rowDict, "制程")
        data(i, 10) = NzStr(rowDict, "制程周期")
        data(i, 11) = NzStr(rowDict, "Item")
        data(i, 12) = NzStr(rowDict, "AVG")
        c = YIELD_FIXED_COLS
        For wi = LBound(weekHeaders) To UBound(weekHeaders)
            c = c + 1
            If rowDict.Exists(weekHeaders(wi)) Then
                v = rowDict(weekHeaders(wi))
                If IsNumeric(v) And Not IsEmpty(v) Then data(i, c) = CDbl(v) Else data(i, c) = CStr(v)
            Else
                data(i, c) = ""
            End If
        Next wi
    Next i
    ws.Range(ws.Cells(DATA_START_ROW, 1), ws.Cells(DATA_START_ROW + n - 1, totalCols)).Value2 = data
End Sub

Private Function ReadWeekHeadersFromSheetYield(ByVal ws As Worksheet) As String()
    ReadWeekHeadersFromSheetYield = ReadWeekHeadersFromSheetAfterCol(ws, YIELD_FIXED_COLS)
End Function

Private Function ReadWeekHeadersFromSheetAfterCol(ByVal ws As Worksheet, ByVal afterCol As Long) As String()
    Dim lastCol As Long, c As Long
    Dim hdr As String
    Dim list As Collection
    Dim arr() As String
    Dim i As Long
    lastCol = ws.Cells(1, ws.Columns.Count).End(xlToLeft).Column
    If lastCol <= afterCol Then Exit Function
    Set list = New Collection
    For c = afterCol + 1 To lastCol
        hdr = NormalizeWeekHeaderKey(ws.Cells(1, c).Value)
        If Len(hdr) > 0 And IsWeekAnchorKey(hdr) Then list.Add hdr
    Next c
    If list.Count = 0 Then Exit Function
    ReDim arr(0 To list.Count - 1)
    For i = 1 To list.Count: arr(i - 1) = list(i): Next i
    ReadWeekHeadersFromSheetAfterCol = arr
End Function

Private Sub ReadYieldRowsForUpload(ByVal ws As Worksheet, ByRef weekHeaders() As String, ByVal year As Long, _
    ByRef newRows As Collection, ByRef updRows As Collection)
    Dim lastRow As Long, r As Long
    Dim d As Object
    Dim wi As Long
    Dim v As Variant
    Dim idVal As String
    Set newRows = New Collection
    Set updRows = New Collection
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    For r = DATA_START_ROW To lastRow
        If Len(Trim$(CStr(ws.Cells(r, 5).Value))) = 0 And Len(Trim$(CStr(ws.Cells(r, 6).Value))) = 0 Then GoTo NextR
        Set d = CreateObject("Scripting.Dictionary")
        d("year") = CStr(year)
        idVal = CellStr(ws.Cells(r, 1))
        If Len(idVal) > 0 Then d("id") = idVal
        d("PC") = CellStr(ws.Cells(r, 2))
        d("产品组") = CellStr(ws.Cells(r, 3))
        d("PM") = CellStr(ws.Cells(r, 4))
        d("项目名称") = CellStr(ws.Cells(r, 5))
        d("项目代码") = CellStr(ws.Cells(r, 6))
        d("厂区") = CellStr(ws.Cells(r, 7))
        d("线别") = CellStr(ws.Cells(r, 8))
        d("制程") = CellStr(ws.Cells(r, 9))
        d("制程周期") = CellStr(ws.Cells(r, 10))
        d("Item") = CellStr(ws.Cells(r, 11))
        d("AVG") = CellStr(ws.Cells(r, 12))
        For wi = LBound(weekHeaders) To UBound(weekHeaders)
            v = ws.Cells(r, FindWeekColumnFrom(ws, weekHeaders(wi), YIELD_FIXED_COLS)).Value
            If Not IsEmpty(v) And Len(Trim$(CStr(v))) > 0 Then d(weekHeaders(wi)) = CellStr(v)
        Next wi
        If Len(idVal) > 0 Then
            updRows.Add d
        Else
            newRows.Add d
        End If
NextR:
    Next r
End Sub

Private Function FindWeekColumnFrom(ByVal ws As Worksheet, ByVal weekKey As String, ByVal afterCol As Long) As Long
    Dim lastCol As Long, c As Long
    lastCol = ws.Cells(1, ws.Columns.Count).End(xlToLeft).Column
    For c = afterCol + 1 To lastCol
        If NormalizeWeekHeaderKey(ws.Cells(1, c).Value) = weekKey Then
            FindWeekColumnFrom = c
            Exit Function
        End If
    Next c
    FindWeekColumnFrom = afterCol + 1
End Function

Private Sub StyleHeaderRow(ByVal ws As Worksheet, ByVal lastCol As Long)
    With ws.Range(ws.Cells(1, 1), ws.Cells(1, lastCol))
        .Font.Bold = True
        .Interior.Color = RGB(68, 114, 196)
        .Font.Color = RGB(255, 255, 255)
    End With
End Sub

' ---------- 表头/写表（变更数据）----------
Private Sub ApplyChangeDataHeaders(ByVal ws As Worksheet, ByRef weekHeaders() As String)
    Dim fixedHdr As Variant
    Dim i As Long, col As Long
    fixedHdr = Array("PC", "产品组", "PM", "项目名称", "项目代码", "厂区", "线别", "制程", "制程周期", "Item")
    For i = LBound(fixedHdr) To UBound(fixedHdr)
        ws.Cells(1, i - LBound(fixedHdr) + 1).Value = fixedHdr(i)
    Next i
    col = CHANGE_FIXED_COLS + 1
    For i = LBound(weekHeaders) To UBound(weekHeaders)
        ws.Cells(1, col).Value = weekHeaders(i)
        col = col + 1
    Next i
    StyleHeaderRow ws, col - 1
End Sub

Private Sub WriteChangeDataRowsBulk(ByVal ws As Worksheet, ByVal rows As Collection, ByRef weekHeaders() As String)
    Dim n As Long, wkCnt As Long, totalCols As Long
    Dim data() As Variant
    Dim i As Long, wi As Long, r As Long, c As Long
    Dim rowDict As Object
    Dim v As Variant
    
    n = rows.Count
    If n = 0 Then Exit Sub
    wkCnt = WeekHeaderCount(weekHeaders)
    If wkCnt <= 0 Then Exit Sub
    totalCols = CHANGE_FIXED_COLS + wkCnt
    ReDim data(1 To n, 1 To totalCols)
    
    For i = 1 To n
        Set rowDict = rows(i)
        data(i, 1) = NzStr(rowDict, "PC")
        data(i, 2) = NzStr(rowDict, "产品组")
        data(i, 3) = NzStr(rowDict, "PM")
        data(i, 4) = NzStr(rowDict, "项目名称")
        data(i, 5) = NzStr(rowDict, "项目代码")
        data(i, 6) = NzStr(rowDict, "厂区")
        data(i, 7) = NzStr(rowDict, "线别")
        data(i, 8) = NzStr(rowDict, "制程")
        data(i, 9) = NzStr(rowDict, "制程周期")
        data(i, 10) = NzStr(rowDict, "Item")
        c = CHANGE_FIXED_COLS
        For wi = LBound(weekHeaders) To UBound(weekHeaders)
            c = c + 1
            If rowDict.Exists(weekHeaders(wi)) Then
                v = rowDict(weekHeaders(wi))
                If IsNumeric(v) And Not IsEmpty(v) Then data(i, c) = CDbl(v) Else data(i, c) = CStr(v)
            Else
                data(i, c) = ""
            End If
        Next wi
    Next i
    
    ws.Range(ws.Cells(DATA_START_ROW, 1), ws.Cells(DATA_START_ROW + n - 1, totalCols)).Value2 = data
End Sub

Private Function NzStr(ByVal d As Object, ByVal key As String) As String
    If d.Exists(key) Then NzStr = Trim$(CStr(d(key))) Else NzStr = ""
End Function

' ---------- 读取上传行 ----------
Private Function ReadChangeDataRowsForUpload(ByVal ws As Worksheet, ByRef weekHeaders() As String, ByVal year As Long) As Collection
    Dim lastRow As Long, r As Long
    Dim result As New Collection
    Dim d As Object
    Dim wi As Long
    Dim v As Variant
    Dim pn As String, pc As String
    
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    For r = DATA_START_ROW To lastRow
        pn = Trim$(CStr(ws.Cells(r, 4).Value))
        pc = Trim$(CStr(ws.Cells(r, 5).Value))
        If Len(pn) = 0 And Len(pc) = 0 Then GoTo NextR
        
        Set d = CreateObject("Scripting.Dictionary")
        d("year") = CStr(year)
        d("PC") = CellStr(ws.Cells(r, 1))
        d("产品组") = CellStr(ws.Cells(r, 2))
        d("PM") = CellStr(ws.Cells(r, 3))
        d("项目名称") = pn
        d("项目代码") = pc
        d("厂区") = CellStr(ws.Cells(r, 6))
        d("线别") = CellStr(ws.Cells(r, 7))
        d("制程") = CellStr(ws.Cells(r, 8))
        d("制程周期") = CellStr(ws.Cells(r, 9))
        d("Item") = CellStr(ws.Cells(r, 10))
        For wi = LBound(weekHeaders) To UBound(weekHeaders)
            v = ws.Cells(r, FindWeekColumn(ws, weekHeaders(wi))).Value
            If Not IsEmpty(v) And Len(Trim$(CStr(v))) > 0 Then
                d(weekHeaders(wi)) = CellStr(v)
            End If
        Next wi
        result.Add d, CStr(r)
NextR:
    Next r
    Set ReadChangeDataRowsForUpload = result
End Function

Private Function FindWeekColumn(ByVal ws As Worksheet, ByVal weekKey As String) As Long
    FindWeekColumn = FindWeekColumnFrom(ws, weekKey, CHANGE_FIXED_COLS)
End Function

' 表头/周键统一为 API 格式 YYYY/M/D（Excel 日期型单元格也能对齐）
Private Function NormalizeWeekHeaderKey(ByVal v As Variant) As String
    On Error GoTo Fallback
    If IsDate(v) Then
        NormalizeWeekHeaderKey = CStr(Year(CDate(v))) & "/" & CStr(Month(CDate(v))) & "/" & CStr(Day(CDate(v)))
        Exit Function
    End If
Fallback:
    NormalizeWeekHeaderKey = Trim$(CStr(v))
End Function

' 变更数据：直接从工作表拼 JSON，不经过 Dictionary/Collection（避免 424）
Private Function BuildChangeDataUploadJson(ByVal ws As Worksheet, ByRef weekHeaders() As String, _
    ByVal year As String, ByRef rowCount As Long) As String
    Dim lastRow As Long, r As Long, wi As Long
    Dim sb As String
    Dim firstRow As Boolean
    Dim pn As String, pc As String
    Dim colIdx() As Long
    Dim v As Variant
    Dim wk As String
    
    rowCount = 0
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    BuildWeekColIndexMap ws, weekHeaders, colIdx
    
    sb = "{""year"":""" & EscapeJson(year) & """,""data":["
    firstRow = True
    For r = DATA_START_ROW To lastRow
        pn = CellStr(ws.Cells(r, 4))
        pc = CellStr(ws.Cells(r, 5))
        If Len(pn) = 0 And Len(pc) = 0 Then GoTo NextR
        
        If Not firstRow Then sb = sb & ","
        firstRow = False
        rowCount = rowCount + 1
        
        sb = sb & "{"
        AppendJsonPair sb, "PC", CellStr(ws.Cells(r, 1)), True
        AppendJsonPair sb, "产品组", CellStr(ws.Cells(r, 2)), False
        AppendJsonPair sb, "PM", CellStr(ws.Cells(r, 3)), False
        AppendJsonPair sb, "项目名称", pn, False
        AppendJsonPair sb, "项目代码", pc, False
        AppendJsonPair sb, "厂区", CellStr(ws.Cells(r, 6)), False
        AppendJsonPair sb, "线别", CellStr(ws.Cells(r, 7)), False
        AppendJsonPair sb, "制程", CellStr(ws.Cells(r, 8)), False
        AppendJsonPair sb, "制程周期", CellStr(ws.Cells(r, 9)), False
        AppendJsonPair sb, "Item", CellStr(ws.Cells(r, 10)), False
        For wi = LBound(weekHeaders) To UBound(weekHeaders)
            wk = weekHeaders(wi)
            v = ws.Cells(r, colIdx(wi)).Value2
            If Not IsCellEmpty(v) Then
                AppendJsonPair sb, wk, CellValueToJson(v), False
            End If
        Next wi
        sb = sb & "}"
NextR:
    Next r
    sb = sb & "]}"
    BuildChangeDataUploadJson = sb
End Function

Private Sub BuildWeekColIndexMap(ByVal ws As Worksheet, ByRef weekHeaders() As String, ByRef colIdx() As Long)
    Dim wi As Long
    ReDim colIdx(LBound(weekHeaders) To UBound(weekHeaders))
    For wi = LBound(weekHeaders) To UBound(weekHeaders)
        colIdx(wi) = FindWeekColumnFrom(ws, weekHeaders(wi), CHANGE_FIXED_COLS)
    Next wi
End Sub

Private Sub AppendJsonPair(ByRef sb As String, ByVal key As String, ByVal val As String, ByVal isFirst As Boolean)
    If Not isFirst Then sb = sb & ","
    sb = sb & """" & EscapeJson(key) & """:"
    sb = sb & val
End Sub

Private Function CellValueToJson(ByVal v As Variant) As String
    If IsCellEmpty(v) Then
        CellValueToJson = """"""
    ElseIf IsNumeric(v) And Not IsDate(v) Then
        CellValueToJson = CStr(CDbl(v))
    Else
        CellValueToJson = """" & EscapeJson(CStr(v)) & """"
    End If
End Function

Private Function IsCellEmpty(ByVal v As Variant) As Boolean
    If IsEmpty(v) Or IsNull(v) Then
        IsCellEmpty = True
    ElseIf Len(Trim$(CStr(v))) = 0 Then
        IsCellEmpty = True
    Else
        IsCellEmpty = False
    End If
End Function

Private Function CellStr(ByVal c As Range) As String
    Dim v As Variant
    On Error Resume Next
    v = c.Value2
    If Err.Number <> 0 Then
        Err.Clear
        CellStr = ""
        Exit Function
    End If
    On Error GoTo 0
    If IsEmpty(v) Or IsNull(v) Then
        CellStr = ""
    Else
        CellStr = Trim$(CStr(v))
    End If
End Function

' ---------- JSON 构建（上传，项目/良率仍用 Collection）----------
Private Function BuildChangeDataSaveJson(ByVal year As String, ByVal rows As Collection) As String
    Dim sb As String
    Dim i As Long
    Dim d As Object
    sb = "{""year"":""" & EscapeJson(year) & """,""data":["
    For i = 1 To rows.Count
        Set d = CollectionItemAsDictionary(rows, i)
        If i > 1 Then sb = sb & ","
        sb = sb & DictToJsonObject(d)
    Next i
    sb = sb & "]}"
    BuildChangeDataSaveJson = sb
End Function

Private Function CollectionItemAsDictionary(ByVal col As Collection, ByVal idx As Long) As Object
    Dim item As Variant
    item = col(idx)
    If TypeName(item) = "Dictionary" Then
        Set CollectionItemAsDictionary = item
    ElseIf IsObject(item) Then
        Set CollectionItemAsDictionary = item
    Else
        Err.Raise vbObjectError + 5, , "第 " & idx & " 行不是有效对象（TypeName=" & TypeName(item) & "）"
    End If
End Function

Private Function DictToJsonObject(ByVal d As Object) As String
    DictToJsonObject = JsonFromDictKeys(d)
End Function

' 用 .Keys 遍历，避免 For Each k In dict 在部分环境触发错误 5
Private Function JsonFromDictKeys(ByVal d As Object) As String
    Dim keys As Variant
    Dim i As Long
    Dim sb As String
    Dim k As String
    If d Is Nothing Then
        JsonFromDictKeys = "{}"
        Exit Function
    End If
    On Error Resume Next
    keys = d.Keys
    On Error GoTo 0
    If Not IsArray(keys) Then
        JsonFromDictKeys = "{}"
        Exit Function
    End If
    sb = "{"
    For i = LBound(keys) To UBound(keys)
        k = CStr(keys(i))
        If i > LBound(keys) Then sb = sb & ","
        sb = sb & """" & EscapeJson(k) & """:"
        sb = sb & JsonValueLiteral(d(k))
    Next i
    sb = sb & "}"
    JsonFromDictKeys = sb
End Function

Private Function JsonValueLiteral(ByVal v As Variant) As String
    If IsNull(v) Or IsEmpty(v) Then
        JsonValueLiteral = """"""
    ElseIf VarType(v) = vbObject Then
        JsonValueLiteral = """"""
    ElseIf VarType(v) = vbBoolean Then
        If CBool(v) Then JsonValueLiteral = "true" Else JsonValueLiteral = "false"
    ElseIf IsNumeric(v) And VarType(v) <> vbString Then
        JsonValueLiteral = CStr(CDbl(v))
    Else
        JsonValueLiteral = """" & EscapeJson(CStr(v)) & """"
    End If
End Function

Private Function EscapeJson(ByVal s As String) As String
    Dim i As Long
    Dim ch As String * 1
    Dim sb As String
    For i = 1 To Len(s)
        ch = Mid$(s, i, 1)
        Select Case ch
            Case """": sb = sb & "\"""
            Case "\": sb = sb & "\\"
            Case vbCr: sb = sb & "\r"
            Case vbLf: sb = sb & "\n"
            Case vbTab: sb = sb & "\t"
            Case Else: sb = sb & ch
        End Select
    Next i
    EscapeJson = sb
End Function

Private Function ParseApiResultMessage(ByVal json As String) As String
    Dim msg As String
    Dim code As Long
    code = ExtractJsonNumber(json, "code")
    msg = ExtractJsonString(json, "message")
    If Len(msg) = 0 Then msg = "OK"
    If code = 200 Or code = 0 Then
        ParseApiResultMessage = msg
    Else
        Err.Raise vbObjectError + 30, , msg
    End If
End Function

' ---------- HTTP ----------
Public Function HttpGetUtf8(ByVal url As String) As String
    HttpGetUtf8 = HttpSendUtf8("GET", url, "")
End Function

Public Function HttpPostUtf8(ByVal url As String, ByVal body As String) As String
    HttpPostUtf8 = HttpSendUtf8("POST", url, body)
End Function

Private Function HttpSendUtf8(ByVal method As String, ByVal url As String, ByVal body As String) As String
    Dim http As Object
    Set http = CreateObject("WinHttp.WinHttpRequest.5.1")
    http.Open method, url, False
    http.SetRequestHeader "Accept", "application/json; charset=utf-8"
    If UCase$(method) = "POST" Then
        http.SetRequestHeader "Content-Type", "application/json; charset=utf-8"
        http.Send body
    Else
        http.Send
    End If
    If http.Status < 200 Or http.Status >= 300 Then
        Err.Raise vbObjectError + 10, , "HTTP " & http.Status & " " & http.StatusText & vbCrLf & Left$(Utf8BytesToStr(http.ResponseBody), 800)
    End If
    HttpSendUtf8 = Utf8BytesToStr(http.ResponseBody)
End Function

Private Function Utf8BytesToStr(ByVal bytes As Variant) As String
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1: stm.Open: stm.Write bytes: stm.Position = 0
    stm.Type = 2: stm.Charset = "utf-8"
    Utf8BytesToStr = stm.ReadText
    stm.Close
End Function

' ---------- JSON 解析（下载） ----------
Public Function ParseDemandPlanListResponse(ByVal json As String) As Collection
    Dim dataArr As String
    Dim objList As Collection
    Dim result As New Collection
    Dim i As Long
    Dim obj As Object
    
    json = Trim$(json)
    If InStr(1, json, """code""") > 0 Then
        If ExtractJsonNumber(json, "code") <> 200 And ExtractJsonNumber(json, "code") <> 0 Then
            Err.Raise vbObjectError + 20, , ExtractJsonString(json, "message")
        End If
    End If
    
    dataArr = ExtractJsonArrayBody(json, "data")
    If Len(Trim$(dataArr)) = 0 Then
        Set ParseDemandPlanListResponse = result
        Exit Function
    End If
    
    Set objList = SplitJsonObjectsToCollection(dataArr)
    For i = 1 To objList.Count
        Set obj = ParseJsonObject(objList(i))
        If Not obj Is Nothing Then result.Add obj
    Next i
    Set ParseDemandPlanListResponse = result
End Function

Private Function ExtractJsonArrayBody(ByVal json As String, ByVal key As String) As String
    Dim marker As String
    Dim p As Long
    Dim i As Long
    Dim depth As Long
    marker = """" & key & """:"
    p = InStr(1, json, marker, vbBinaryCompare)
    If p = 0 Then Exit Function
    p = InStr(p, json, "[")
    If p = 0 Then Exit Function
    depth = 0
    For i = p To Len(json)
        Select Case Mid$(json, i, 1)
            Case "[": depth = depth + 1
            Case "]"
                depth = depth - 1
                If depth = 0 Then
                    ExtractJsonArrayBody = Mid$(json, p + 1, i - p - 1)
                    Exit Function
                End If
        End Select
    Next i
End Function

Private Function SplitJsonObjectsToCollection(ByVal arrBody As String) As Collection
    Dim list As New Collection
    Dim i As Long
    Dim ch As String * 1
    Dim depth As Long
    Dim inQuote As Boolean
    Dim esc As Boolean
    Dim startAt As Long
    
    arrBody = Trim$(arrBody)
    Set SplitJsonObjectsToCollection = list
    If Len(arrBody) = 0 Then Exit Function
    
    depth = 0: inQuote = False: esc = False: startAt = 0
    For i = 1 To Len(arrBody)
        ch = Mid$(arrBody, i, 1)
        If inQuote Then
            If esc Then
                esc = False
            ElseIf ch = "\" Then
                esc = True
            ElseIf ch = """" Then
                inQuote = False
            End If
        Else
            Select Case ch
                Case """": inQuote = True
                Case "{"
                    If depth = 0 Then startAt = i
                    depth = depth + 1
                Case "}"
                    depth = depth - 1
                    If depth = 0 And startAt > 0 Then
                        list.Add Mid$(arrBody, startAt, i - startAt + 1)
                        startAt = 0
                    End If
            End Select
        End If
    Next i
End Function

Private Function ParseJsonObject(ByVal obj As String) As Object
    Dim d As Object
    Dim i As Long
    Dim k As String
    Dim v As String
    Set d = CreateObject("Scripting.Dictionary")
    obj = Trim$(obj)
    If Left$(obj, 1) = "{" Then obj = Mid$(obj, 2)
    If Right$(obj, 1) = "}" Then obj = Left$(obj, Len(obj) - 1)
    i = 1
    Do While i <= Len(obj)
        SkipJsonWhitespace obj, i
        If i > Len(obj) Then Exit Do
        If Mid$(obj, i, 1) = "," Then i = i + 1: GoTo ContinueLoop
        k = ReadJsonString(obj, i)
        SkipJsonWhitespace obj, i
        If Mid$(obj, i, 1) <> ":" Then Exit Do
        i = i + 1
        SkipJsonWhitespace obj, i
        v = ReadJsonValue(obj, i)
        If Len(k) > 0 And Left$(k, 1) <> "_" Then
            If Not d.Exists(k) Then d.Add k, UnquoteJson(v)
        End If
ContinueLoop:
    Loop
    Set ParseJsonObject = d
End Function

Private Sub SkipJsonWhitespace(ByVal s As String, ByRef i As Long)
    Do While i <= Len(s)
        Select Case Mid$(s, i, 1)
            Case " ", vbTab, vbCr, vbLf: i = i + 1
            Case Else: Exit Do
        End Select
    Loop
End Sub

Private Function ReadJsonString(ByVal s As String, ByRef i As Long) As String
    Dim sb As String
    Dim ch As String * 1
    Dim esc As Boolean
    SkipJsonWhitespace s, i
    If Mid$(s, i, 1) <> """" Then ReadJsonString = "": Exit Function
    i = i + 1
    Do While i <= Len(s)
        ch = Mid$(s, i, 1)
        If esc Then
            Select Case ch
                Case """": sb = sb & """"
                Case "\": sb = sb & "\"
                Case "n": sb = sb & vbLf
                Case "r": sb = sb & vbCr
                Case "t": sb = sb & vbTab
                Case Else: sb = sb & ch
            End Select
            esc = False
        ElseIf ch = "\" Then
            esc = True
        ElseIf ch = """" Then
            i = i + 1: ReadJsonString = sb: Exit Function
        Else
            sb = sb & ch
        End If
        i = i + 1
    Loop
    ReadJsonString = sb
End Function

Private Function ReadJsonValue(ByVal s As String, ByRef i As Long) As String
    Dim startAt As Long
    Dim ch As String * 1
    Dim depth As Long
    SkipJsonWhitespace s, i
    ch = Mid$(s, i, 1)
    If ch = """" Then ReadJsonValue = """" & ReadJsonString(s, i) & """": Exit Function
    If ch = "{" Or ch = "[" Then
        startAt = i: depth = 1: i = i + 1
        Do While i <= Len(s) And depth > 0
            ch = Mid$(s, i, 1)
            If ch = "{" Or ch = "[" Then depth = depth + 1
            If ch = "}" Or ch = "]" Then depth = depth - 1
            i = i + 1
        Loop
        ReadJsonValue = Mid$(s, startAt, i - startAt): Exit Function
    End If
    startAt = i
    Do While i <= Len(s)
        ch = Mid$(s, i, 1)
        If ch = "," Or ch = "}" Or ch = "]" Then Exit Do
        i = i + 1
    Loop
    ReadJsonValue = Trim$(Mid$(s, startAt, i - startAt))
End Function

Private Function UnquoteJson(ByVal v As String) As Variant
    v = Trim$(v)
    If v = "null" Or Len(v) = 0 Then
        UnquoteJson = ""
    ElseIf v = "true" Then
        UnquoteJson = True
    ElseIf v = "false" Then
        UnquoteJson = False
    ElseIf Left$(v, 1) = """" And Right$(v, 1) = """" Then
        UnquoteJson = Mid$(v, 2, Len(v) - 2)
    ElseIf IsNumeric(v) Then
        UnquoteJson = CDbl(v)
    Else
        UnquoteJson = v
    End If
End Function

Private Function ExtractJsonNumber(ByVal json As String, ByVal key As String) As Long
    Dim pat As String
    Dim p As Long
    pat = """" & key & """:"
    p = InStr(1, json, pat)
    If p = 0 Then Exit Function
    ExtractJsonNumber = CLng(Val(Mid$(json, p + Len(pat))))
End Function

Private Function ExtractJsonString(ByVal json As String, ByVal key As String) As String
    Dim pat As String
    Dim p As Long
    Dim i As Long
    pat = """" & key & """:"""
    p = InStr(1, json, pat)
    If p = 0 Then Exit Function
    i = p + Len(pat)
    ExtractJsonString = ReadJsonString(json, i)
End Function

' ========== 数据库直连（配置表 B7=数据库，无需 poi-service）==========
Private Function UseDatabaseMode(ByVal wsCfg As Worksheet) As Boolean
    Dim mode As String
    mode = LCase$(Trim$(CStr(wsCfg.Range("B7").Value)))
    If Len(mode) = 0 Then
        UseDatabaseMode = True
    ElseIf mode = "api" Or mode = "http" Or mode = "接口" Then
        UseDatabaseMode = False
    Else
        UseDatabaseMode = True
    End If
End Function

Private Sub GetDbConfig(ByVal wsCfg As Worksheet, ByRef server As String, ByRef dbName As String, _
    ByRef userId As String, ByRef pwd As String)
    server = Trim$(CStr(wsCfg.Range("B8").Value))
    dbName = Trim$(CStr(wsCfg.Range("B9").Value))
    userId = Trim$(CStr(wsCfg.Range("B10").Value))
    pwd = Trim$(CStr(wsCfg.Range("B11").Value))
    ' 旧模板曾把「说明」写在 B7~B10，若不像服务器/库名则回退为 upload.xlsm 硬编码
    If Not ConfigDbServerLooksValid(server) Then server = DB_SERVER_DEFAULT
    If Not ConfigDbNameLooksValid(dbName) Then dbName = DB_NAME_DEFAULT
    If Len(userId) = 0 Or Len(userId) > 64 Then userId = DB_USER_DEFAULT
    If Len(pwd) = 0 Then pwd = DB_PWD_DEFAULT
    NormalizeSqlServer server
End Sub

Private Function ConfigDbServerLooksValid(ByVal s As String) As Boolean
    Dim i As Long
    Dim ch As String * 1
    Dim hasDigit As Boolean
    s = Trim$(s)
    If Len(s) = 0 Or Len(s) > 128 Then Exit Function
    If InStr(1, s, "操作类型", vbBinaryCompare) > 0 Then Exit Function
    If InStr(1, s, "周列", vbBinaryCompare) > 0 Then Exit Function
    If InStr(1, s, "Item", vbBinaryCompare) > 0 And InStr(1, s, ".", vbBinaryCompare) = 0 Then Exit Function
    For i = 1 To Len(s)
        ch = Mid$(s, i, 1)
        If ch >= "0" And ch <= "9" Then hasDigit = True
    Next i
    ConfigDbServerLooksValid = hasDigit And (InStr(1, s, ".", vbBinaryCompare) > 0 Or InStr(1, s, ",", vbBinaryCompare) > 0 Or InStr(1, s, "\", vbBinaryCompare) > 0)
End Function

Private Function ConfigDbNameLooksValid(ByVal s As String) As Boolean
    s = Trim$(s)
    If Len(s) = 0 Or Len(s) > 64 Then Exit Function
    If InStr(1, s, "/", vbBinaryCompare) > 0 Then Exit Function
    If InStr(1, s, "操作", vbBinaryCompare) > 0 Then Exit Function
    If InStr(1, s, "周列", vbBinaryCompare) > 0 Then Exit Function
    ConfigDbNameLooksValid = True
End Function

' 与 upload.xlsm 一致：无端口时自动补 ,1433
Private Sub NormalizeSqlServer(ByRef server As String)
    server = Trim$(server)
    If Len(server) = 0 Then
        server = "10.162.122.141,1433"
    ElseIf InStr(1, server, ",") = 0 And InStr(1, server, "\") = 0 Then
        server = server & ",1433"
    End If
End Sub

' 与 upload.xlsm OpenSqlConnection 相同：MSOLEDBSQL → SQLOLEDB → ODBC 17
Private Function DbOpenConnection(ByVal wsCfg As Worksheet) As Object
    Dim conn As Object
    Dim server As String, dbName As String, userId As String, pwd As String
    Dim providers As Variant
    Dim i As Long
    Dim lastErr As String
    
    GetDbConfig wsCfg, server, dbName, userId, pwd
    
    providers = Array( _
        "Provider=MSOLEDBSQL;Data Source=" & server & ";Initial Catalog=" & dbName & ";User ID=" & userId & ";Password=" & pwd & ";Encrypt=Optional;TrustServerCertificate=True;", _
        "Provider=SQLOLEDB;Data Source=" & server & ";Initial Catalog=" & dbName & ";User ID=" & userId & ";Password=" & pwd & ";", _
        "Driver={ODBC Driver 17 for SQL Server};Server=" & server & ";Database=" & dbName & ";Uid=" & userId & ";Pwd=" & pwd & ";Encrypt=no;TrustServerCertificate=yes;" _
    )
    
    lastErr = ""
    For i = LBound(providers) To UBound(providers)
        On Error Resume Next
        Set conn = CreateObject("ADODB.Connection")
        conn.Open CStr(providers(i))
        If Err.Number = 0 Then
            Set DbOpenConnection = conn
            Exit Function
        End If
        lastErr = Err.Description
        Err.Clear
        Set conn = Nothing
        On Error GoTo 0
    Next i
    
    Err.Raise vbObjectError + 513, "DbOpenConnection", "无法连接 SQL Server（已尝试 MSOLEDBSQL/SQLOLEDB/ODBC）：" & lastErr
End Function

' 配置表可运行：测试数据库连接（BudgetDB 测试环境）
Public Sub TestDatabaseConnection()
    Dim wsCfg As Worksheet
    Dim conn As Object
    Dim rs As Object
    Dim msg As String
    Dim server As String, dbName As String, userId As String, pwd As String
    On Error GoTo EH
    Set wsCfg = ThisWorkbook.Worksheets(CFG_SHEET)
    GetDbConfig wsCfg, server, dbName, userId, pwd
    Set conn = DbOpenConnection(wsCfg)
    Set rs = conn.Execute("SELECT DB_NAME() AS dbn, @@VERSION AS ver")
    msg = "连接成功！" & vbCrLf & "服务器：" & server & vbCrLf & "数据库：" & CStr(rs.Fields("dbn").Value) & vbCrLf _
        & Left$(CStr(rs.Fields("ver").Value), 80) & "…"
    rs.Close
    conn.Close
    MsgBox msg, vbInformation, "需求计划"
    Exit Sub
EH:
    MsgBox "连接失败：" & Err.Description, vbCritical, "需求计划"
End Sub

Private Function SqlN(ByVal s As String) As String
    If Len(s) = 0 Then
        SqlN = "NULL"
    Else
        SqlN = "N'" & Replace(s, "'", "''") & "'"
    End If
End Function

Private Function SqlUniqueKeyWhere(ByVal year As Long, ByVal pc As String, ByVal productGroup As String, _
    ByVal pm As String, ByVal projectName As String, ByVal projectCode As String, ByVal site As String, _
    ByVal lineType As String, ByVal process As String, ByVal item As String) As String
    SqlUniqueKeyWhere = "year=" & year _
        & " AND ISNULL(pc,'')=ISNULL(" & SqlN(pc) & ",'')" _
        & " AND ISNULL(product_group,'')=ISNULL(" & SqlN(productGroup) & ",'')" _
        & " AND ISNULL(pm,'')=ISNULL(" & SqlN(pm) & ",'')" _
        & " AND ISNULL(project_name,'')=ISNULL(" & SqlN(projectName) & ",'')" _
        & " AND ISNULL(project_code,'')=ISNULL(" & SqlN(projectCode) & ",'')" _
        & " AND ISNULL(site,'')=ISNULL(" & SqlN(site) & ",'')" _
        & " AND ISNULL(line_type,'')=ISNULL(" & SqlN(lineType) & ",'')" _
        & " AND ISNULL(process,'')=ISNULL(" & SqlN(process) & ",'')" _
        & " AND ISNULL(item,'')=ISNULL(" & SqlN(item) & ",'')"
End Function

Private Function GetRowArrVal(ByRef rowArr As Variant, ByVal colNum As Long) As String
    GetRowArrVal = VariantToCellStr(GetRowArrValRaw(rowArr, colNum))
End Function

Private Function GetRowArrValRaw(ByRef rowArr As Variant, ByVal colNum As Long) As Variant
    On Error GoTo Fail
    If IsArray(rowArr) Then
        GetRowArrValRaw = rowArr(1, colNum)
    Else
        If colNum = 1 Then GetRowArrValRaw = rowArr Else GetRowArrValRaw = Empty
    End If
    Exit Function
Fail:
    GetRowArrValRaw = Empty
End Function

Private Function VariantToCellStr(ByVal v As Variant) As String
    If IsEmpty(v) Or IsNull(v) Then VariantToCellStr = "" Else VariantToCellStr = Trim$(CStr(v))
End Function

Private Function ReadSheetRowArray(ByVal ws As Worksheet, ByVal r As Long, ByVal maxCol As Long) As Variant
    ReadSheetRowArray = ws.Range(ws.Cells(r, 1), ws.Cells(r, maxCol)).Value2
End Function

Private Function BuildPeriodJsonFromRowArr(ByRef rowArr As Variant, ByRef weekHeaders() As String, _
    ByRef colIdx() As Long) As String
    Dim sb As String
    Dim wi As Long
    Dim v As Variant
    Dim first As Boolean
    sb = "{"
    first = True
    For wi = LBound(weekHeaders) To UBound(weekHeaders)
        v = GetRowArrValRaw(rowArr, colIdx(wi))
        If Not IsCellEmpty(v) Then
            If Not first Then sb = sb & ","
            first = False
            sb = sb & """" & EscapeJson(CStr(weekHeaders(wi))) & """:"
            sb = sb & CellValueToJson(v)
        End If
    Next wi
    sb = sb & "}"
    BuildPeriodJsonFromRowArr = sb
End Function

Private Function BuildMergedPeriodFromRowArr(ByVal existingJson As String, ByRef rowArr As Variant, _
    ByRef weekHeaders() As String, ByRef colIdx() As Long) As String
    Dim sb As String
    Dim wi As Long
    Dim k As String
    Dim dbVal As String
    Dim outVal As String
    Dim v As Variant
    Dim first As Boolean
    sb = "{"
    first = True
    For wi = LBound(weekHeaders) To UBound(weekHeaders)
        k = CStr(weekHeaders(wi))
        dbVal = ExtractJsonFlatKeyValue(existingJson, k)
        v = GetRowArrValRaw(rowArr, colIdx(wi))
        If Not IsCellEmpty(v) Then outVal = VariantToCellStr(v) Else outVal = dbVal
        If Len(outVal) > 0 Then
            If Not first Then sb = sb & ","
            first = False
            sb = sb & """" & EscapeJson(k) & """:"
            sb = sb & ScalarToJson(outVal)
        End If
    Next wi
    sb = sb & "}"
    BuildMergedPeriodFromRowArr = sb
End Function

Private Function SqlUpdateDemandPlanData(ByVal rowId As Long, ByVal pc As String, ByVal pg As String, _
    ByVal pm As String, ByVal pn As String, ByVal pcode As String, ByVal site As String, ByVal lt As String, _
    ByVal proc1 As String, ByVal cycle As String, ByVal periodJson As String) As String
    SqlUpdateDemandPlanData = "UPDATE dbo.demand_plan_data SET pc=" & SqlN(pc) & ",product_group=" & SqlN(pg) _
        & ",pm=" & SqlN(pm) & ",project_name=" & SqlN(pn) & ",project_code=" & SqlN(pcode) _
        & ",site=" & SqlN(site) & ",line_type=" & SqlN(lt) & ",process=" & SqlN(proc1) _
        & ",process_cycle=" & SqlN(cycle) & ",period_data=" & SqlN(periodJson) _
        & ",updated_at=GETDATE() WHERE id=" & rowId
End Function

Private Function SqlInsertDemandPlanData(ByVal year As Long, ByVal pc As String, ByVal pg As String, _
    ByVal pm As String, ByVal pn As String, ByVal pcode As String, ByVal site As String, ByVal lt As String, _
    ByVal proc1 As String, ByVal cycle As String, ByVal item As String, ByVal sortOrd As Long, _
    ByVal periodJson As String) As String
    SqlInsertDemandPlanData = "INSERT INTO dbo.demand_plan_data (year,pc,product_group,pm,project_name," _
        & "project_code,site,line_type,process,process_cycle,item,project_sort_order,period_data,created_at,updated_at) " _
        & "VALUES (" & year & "," & SqlN(pc) & "," & SqlN(pg) & "," & SqlN(pm) & "," & SqlN(pn) & "," & SqlN(pcode) _
        & "," & SqlN(site) & "," & SqlN(lt) & "," & SqlN(proc1) & "," & SqlN(cycle) & "," & SqlN(item) _
        & "," & sortOrd & "," & SqlN(periodJson) & ",GETDATE(),GETDATE())"
End Function

Private Function ScalarToJson(ByVal s As String) As String
    s = Trim$(s)
    If Len(s) = 0 Then
        ScalarToJson = """"""
    ElseIf IsNumeric(s) Then
        ScalarToJson = CStr(CDbl(s))
    Else
        ScalarToJson = """" & EscapeJson(s) & """"
    End If
End Function

Private Function ExtractJsonFlatKeyValue(ByVal json As String, ByVal key As String) As String
    Dim marker As String
    Dim p As Long, i As Long
    Dim ch As String * 1
    Dim sb As String
    Dim esc As Boolean
    marker = """" & key & """:"
    p = InStr(1, json, marker, vbBinaryCompare)
    If p = 0 Then Exit Function
    i = p + Len(marker)
    Do While i <= Len(json)
        ch = Mid$(json, i, 1)
        If ch <> " " And ch <> vbTab Then Exit Do
        i = i + 1
    Loop
    If i > Len(json) Then Exit Function
    ch = Mid$(json, i, 1)
    If ch = """" Then
        i = i + 1: esc = False: sb = ""
        Do While i <= Len(json)
            ch = Mid$(json, i, 1)
            If esc Then
                sb = sb & ch: esc = False
            ElseIf ch = "\" Then
                esc = True
            ElseIf ch = """" Then
                ExtractJsonFlatKeyValue = sb: Exit Function
            Else
                sb = sb & ch
            End If
            i = i + 1
        Loop
    ElseIf Mid$(json, i, 4) = "null" Then
        ExtractJsonFlatKeyValue = ""
    Else
        Do While i <= Len(json)
            ch = Mid$(json, i, 1)
            If ch = "," Or ch = "}" Or ch = "]" Then Exit Do
            sb = sb & ch
            i = i + 1
        Loop
        ExtractJsonFlatKeyValue = Trim$(sb)
    End If
End Function

Private Sub DbExecNonQuery(ByVal conn As Object, ByVal sql As String)
    Dim cmd As Object
    Set cmd = CreateObject("ADODB.Command")
    cmd.ActiveConnection = conn
    cmd.CommandText = sql
    cmd.CommandType = 1
    cmd.Execute
End Sub

Private Function DbOpenRecordset(ByVal conn As Object, ByVal sql As String) As Object
    Dim rs As Object
    Set rs = CreateObject("ADODB.Recordset")
    rs.Open sql, conn, 0, 1
    Set DbOpenRecordset = rs
End Function

Private Function DbNextProjectSortOrder(ByVal conn As Object, ByVal year As Long) As Long
    Dim rs As Object
    Set rs = DbOpenRecordset(conn, "SELECT ISNULL(MAX(project_sort_order),0) AS m FROM dbo.demand_plan_data WHERE year=" & year)
    DbNextProjectSortOrder = CLng(rs.Fields("m").Value) + 1
    rs.Close
End Function

Private Function DbFindDataRowId(ByVal conn As Object, ByVal year As Long, ByVal pc As String, _
    ByVal productGroup As String, ByVal pm As String, ByVal projectName As String, ByVal projectCode As String, _
    ByVal site As String, ByVal lineType As String, ByVal process As String, ByVal item As String, _
    ByRef periodData As String) As Long
    Dim sql As String
    Dim rs As Object
    DbFindDataRowId = 0
    periodData = "{}"
    sql = "SELECT id, ISNULL(period_data,'{}') AS period_data FROM dbo.demand_plan_data WHERE " _
        & SqlUniqueKeyWhere(year, pc, productGroup, pm, projectName, projectCode, site, lineType, process, item)
    Set rs = DbOpenRecordset(conn, sql)
    If Not rs.EOF Then
        DbFindDataRowId = CLng(rs.Fields("id").Value)
        periodData = NzStrRs(rs, "period_data")
        If Len(periodData) = 0 Then periodData = "{}"
    End If
    rs.Close
End Function

Private Function NzStrRs(ByVal rs As Object, ByVal fieldName As String) As String
    On Error Resume Next
    If IsNull(rs.Fields(fieldName).Value) Then
        NzStrRs = ""
    Else
        NzStrRs = CStr(rs.Fields(fieldName).Value)
    End If
    On Error GoTo 0
End Function

Private Sub UploadLogClear()
    Dim ws As Worksheet
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(LOG_SHEET)
    On Error GoTo 0
    If ws Is Nothing Then
        Set ws = ThisWorkbook.Worksheets.Add(After:=ThisWorkbook.Worksheets(ThisWorkbook.Worksheets.Count))
        ws.Name = LOG_SHEET
        ws.Range("A1:E1").Value = Array("时间", "步骤", "说明", "错误号", "VBA行号")
        ws.Rows(1).Font.Bold = True
    Else
        ws.Cells.Clear
        ws.Range("A1:E1").Value = Array("时间", "步骤", "说明", "错误号", "VBA行号")
        ws.Rows(1).Font.Bold = True
    End If
End Sub

Private Sub UploadLog(ByVal stepName As String, ByVal detail As String, _
    Optional ByVal errNum As Long = 0, Optional ByVal erlNum As Long = 0)
    Dim ws As Worksheet
    Dim nextRow As Long
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(LOG_SHEET)
    If ws Is Nothing Then UploadLogClear: Set ws = ThisWorkbook.Worksheets(LOG_SHEET)
    nextRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row + 1
    If nextRow < 2 Then nextRow = 2
    ws.Cells(nextRow, 1).Value = Now
    ws.Cells(nextRow, 2).Value = stepName
    ws.Cells(nextRow, 3).Value = detail
    If errNum <> 0 Then ws.Cells(nextRow, 4).Value = errNum
    If erlNum <> 0 Then ws.Cells(nextRow, 5).Value = erlNum
    On Error GoTo 0
End Sub

Private Function DbSaveChangeDataFromSheet(ByVal ws As Worksheet, ByVal wsCfg As Worksheet, _
    ByVal year As Long, ByRef weekHeaders() As String) As String
    Dim conn As Object
    Dim lastRow As Long, r As Long
    Dim colIdx() As Long
    Dim ins As Long, upd As Long, n As Long
    Dim pc As String, pg As String, pm As String, pn As String, pcode As String
    Dim site As String, lt As String, proc1 As String, cycle As String, item As String
    Dim periodJson As String, merged As String, existingPeriod As String
    Dim rowId As Long
    Dim sql As String
    Dim nextSort As Long
    Dim wkCnt As Long
    Dim stepTag As String
    Dim rowArr As Variant
    Dim maxCol As Long
    
    UploadLogClear
    UploadLog "0-开始", "表=dbo.demand_plan_data 直连上传 year=" & year
    wkCnt = WeekHeaderCount(weekHeaders)
    UploadLog "1-周列", "周列数=" & wkCnt
    
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    UploadLog "2-数据行", "lastRow=" & lastRow
    BuildWeekColIndexMap ws, weekHeaders, colIdx
    maxCol = colIdx(UBound(weekHeaders))
    If maxCol < CHANGE_FIXED_COLS Then maxCol = CHANGE_FIXED_COLS
    UploadLog "3-列映射", "maxCol=" & maxCol
    
    On Error GoTo DbErr
    Set conn = DbOpenConnection(wsCfg)
    UploadLog "4-连接", "OK"
    nextSort = DbNextProjectSortOrder(conn, year)
    
    For r = DATA_START_ROW To lastRow
        stepTag = "6-读行"
        rowArr = ReadSheetRowArray(ws, r, maxCol)
        
        pn = GetRowArrVal(rowArr, 4)
        pcode = GetRowArrVal(rowArr, 5)
        If Len(pn) = 0 And Len(pcode) = 0 Then GoTo NextRow
        n = n + 1
        
        pc = GetRowArrVal(rowArr, 1)
        pg = GetRowArrVal(rowArr, 2)
        pm = GetRowArrVal(rowArr, 3)
        site = GetRowArrVal(rowArr, 6)
        lt = GetRowArrVal(rowArr, 7)
        proc1 = GetRowArrVal(rowArr, 8)
        cycle = GetRowArrVal(rowArr, 9)
        item = GetRowArrVal(rowArr, 10)
        UploadLog "6-行" & r, "n=" & n & " 项目=" & pn & " Item=" & item & " PC=" & pc
        
        stepTag = "6b-period"
        periodJson = BuildPeriodJsonFromRowArr(rowArr, weekHeaders, colIdx)
        UploadLog "6b-period", "JSON.len=" & Len(periodJson)
        
        stepTag = "6c-查询"
        rowId = DbFindDataRowId(conn, year, pc, pg, pm, pn, pcode, site, lt, proc1, item, existingPeriod)
        UploadLog "6c-查询", "id=" & rowId & " period.len=" & Len(existingPeriod)
        
        If rowId > 0 Then
            stepTag = "6d-合并"
            merged = BuildMergedPeriodFromRowArr(existingPeriod, rowArr, weekHeaders, colIdx)
            UploadLog "6d-合并", "merged.len=" & Len(merged)
            stepTag = "6e-UPDATE"
            sql = SqlUpdateDemandPlanData(rowId, pc, pg, pm, pn, pcode, site, lt, proc1, cycle, merged)
            UploadLog "6e-SQL", Left$(sql, 350)
            DbExecNonQuery conn, sql
            upd = upd + 1
            UploadLog "6e-OK", "UPDATE id=" & rowId
        Else
            stepTag = "6e-INSERT"
            sql = SqlInsertDemandPlanData(year, pc, pg, pm, pn, pcode, site, lt, proc1, cycle, item, nextSort, periodJson)
            UploadLog "6e-SQL", Left$(sql, 350)
            DbExecNonQuery conn, sql
            ins = ins + 1
            nextSort = nextSort + 1
            UploadLog "6e-OK", "INSERT sort=" & (nextSort - 1)
        End If
NextRow:
    Next r
    
    conn.Close
    UploadLog "7-完成", "新增 " & ins & " 更新 " & upd & " 共 " & n & " 行"
    DbSaveChangeDataFromSheet = "写入数据库完成：新增 " & ins & "，更新 " & upd & "，共处理 " & n & " 行"
    Exit Function
DbErr:
    UploadLog "失败@" & stepTag, Err.Description & " r=" & r, Err.Number, 0
    On Error Resume Next
    If Not conn Is Nothing Then conn.Close
    Err.Raise Err.Number, , "数据库写入失败（步骤 " & stepTag & "）：" & Err.Description
End Function

Private Function DbLoadChangeDataRows(ByVal wsCfg As Worksheet, ByVal startYear As Long, ByVal endYear As Long) As Collection
    Dim conn As Object
    Dim rs As Object
    Dim sql As String
    Dim result As New Collection
    Dim d As Object
    Dim periodJson As String
    Dim periodDict As Object
    Dim k As Variant
    
    sql = "SELECT year,pc,product_group,pm,project_name,project_code,site,line_type,process,process_cycle,item," _
        & "ISNULL(period_data,'{}') AS period_data FROM dbo.demand_plan_data WHERE year BETWEEN " & startYear & " AND " & endYear _
        & " ORDER BY year, ISNULL(project_sort_order,2147483647), pc, product_group, pm, project_name, project_code, site, line_type, process, item"
    Set conn = DbOpenConnection(wsCfg)
    Set rs = conn.Execute(sql)
    Do While Not rs.EOF
        Set d = CreateObject("Scripting.Dictionary")
        d("PC") = NzRs(rs, "pc")
        d("产品组") = NzRs(rs, "product_group")
        d("PM") = NzRs(rs, "pm")
        d("项目名称") = NzRs(rs, "project_name")
        d("项目代码") = NzRs(rs, "project_code")
        d("厂区") = NzRs(rs, "site")
        d("线别") = NzRs(rs, "line_type")
        d("制程") = NzRs(rs, "process")
        d("制程周期") = NzRs(rs, "process_cycle")
        d("Item") = NzRs(rs, "item")
        periodJson = NzRs(rs, "period_data")
        If Len(periodJson) > 0 Then Set periodDict = ParseJsonObject(periodJson) Else Set periodDict = ParseJsonObject("{}")
        If Not periodDict Is Nothing Then
            For Each k In periodDict
                If IsWeekAnchorKey(CStr(k)) Then d(CStr(k)) = periodDict(k)
            Next k
        End If
        result.Add d
        rs.MoveNext
    Loop
    rs.Close
    conn.Close
    Set DbLoadChangeDataRows = result
End Function

Private Function NzRs(ByVal rs As Object, ByVal fieldName As String) As String
    On Error Resume Next
    NzRs = Trim$(CStr(rs.Fields(fieldName).Value))
    If Err.Number <> 0 Or IsNull(rs.Fields(fieldName).Value) Then NzRs = ""
    On Error GoTo 0
End Function

Private Function DbSaveProjectsInsert(ByVal wsCfg As Worksheet, ByVal year As Long, ByVal rows As Collection) As String
    Dim conn As Object
    Dim i As Long
    Dim d As Object
    Dim ins As Long, skip As Long
    Dim sql As String
    Dim rowId As Long
    Dim dummy As String
    Dim nextSort As Long
    
    Set conn = DbOpenConnection(wsCfg)
    nextSort = DbNextProjectSortOrder(conn, year)
    For i = 1 To rows.Count
        Set d = CollectionItemAsDictionary(rows, i)
        rowId = DbFindDataRowId(conn, year, NzStr(d, "PC"), NzStr(d, "产品组"), NzStr(d, "PM"), _
            NzStr(d, "项目名称"), NzStr(d, "项目代码"), NzStr(d, "厂区"), NzStr(d, "线别"), NzStr(d, "制程"), NzStr(d, "Item"), dummy)
        If rowId > 0 Then
            skip = skip + 1
        Else
            sql = "INSERT INTO dbo.demand_plan_data (year,pc,product_group,pm,project_name,project_code," _
                & "site,line_type,process,process_cycle,item,project_sort_order,period_data,created_at,updated_at) VALUES (" _
                & year & "," & SqlN(NzStr(d, "PC")) & "," & SqlN(NzStr(d, "产品组")) & "," & SqlN(NzStr(d, "PM")) _
                & "," & SqlN(NzStr(d, "项目名称")) & "," & SqlN(NzStr(d, "项目代码")) _
                & "," & SqlN(NzStr(d, "厂区")) & "," & SqlN(NzStr(d, "线别")) & "," & SqlN(NzStr(d, "制程")) _
                & "," & SqlN(NzStr(d, "制程周期")) & "," & SqlN(NzStr(d, "Item")) _
                & "," & nextSort & ",N'{}',GETDATE(),GETDATE())"
            conn.Execute sql
            ins = ins + 1
            nextSort = nextSort + 1
        End If
    Next i
    conn.Close
    DbSaveProjectsInsert = "新增 " & ins & " 条，跳过已存在 " & skip & " 条"
End Function

Private Function DbUpdateProjects(ByVal wsCfg As Worksheet, ByVal year As Long, ByVal rows As Collection) As String
    Dim conn As Object
    Dim i As Long
    Dim d As Object
    Dim upd As Long, skip As Long
    Dim sql As String
    
    Set conn = DbOpenConnection(wsCfg)
    For i = 1 To rows.Count
        Set d = CollectionItemAsDictionary(rows, i)
        sql = "UPDATE demand_plan_data SET pc=" & SqlN(NzStr(d, "PC")) _
            & ",product_group=" & SqlN(NzStr(d, "产品组")) & ",pm=" & SqlN(NzStr(d, "PM")) _
            & ",project_name=" & SqlN(NzStr(d, "项目名称")) & ",project_code=" & SqlN(NzStr(d, "项目代码")) _
            & ",site=" & SqlN(NzStr(d, "厂区")) & ",line_type=" & SqlN(NzStr(d, "线别")) _
            & ",process=" & SqlN(NzStr(d, "制程")) & ",process_cycle=" & SqlN(NzStr(d, "制程周期")) _
            & ",updated_at=GETDATE() WHERE year=" & year _
            & " AND ISNULL(pc,'')=ISNULL(" & SqlN(NzStr(d, "__old_PC")) & ",'')" _
            & " AND ISNULL(product_group,'')=ISNULL(" & SqlN(NzStr(d, "__old_产品组")) & ",'')" _
            & " AND ISNULL(pm,'')=ISNULL(" & SqlN(NzStr(d, "__old_PM")) & ",'')" _
            & " AND ISNULL(project_name,'')=ISNULL(" & SqlN(NzStr(d, "__old_项目名称")) & ",'')" _
            & " AND ISNULL(project_code,'')=ISNULL(" & SqlN(NzStr(d, "__old_项目代码")) & ",'')" _
            & " AND ISNULL(site,'')=ISNULL(" & SqlN(NzStr(d, "__old_厂区")) & ",'')" _
            & " AND ISNULL(line_type,'')=ISNULL(" & SqlN(NzStr(d, "__old_线别")) & ",'')" _
            & " AND ISNULL(process,'')=ISNULL(" & SqlN(NzStr(d, "__old_制程")) & ",'')"
        conn.Execute sql
        upd = upd + 1
    Next i
    conn.Close
    DbUpdateProjects = "已更新 " & upd & " 个项目"
End Function

Private Function DbLoadYieldRows(ByVal wsCfg As Worksheet, ByVal startYear As Long, ByVal endYear As Long) As Collection
    Dim conn As Object
    Dim rs As Object
    Dim result As New Collection
    Dim d As Object
    Dim periodJson As String
    Dim periodDict As Object
    Dim k As Variant
    
    Set conn = DbOpenConnection(wsCfg)
    Set rs = conn.Execute("SELECT id,year,pc,product_group,pm,project_name,project_code,site,line_type,process," _
        & "process_cycle,item,avg_val,ISNULL(period_data,'{}') AS period_data FROM demand_plan_yield WHERE year BETWEEN " _
        & startYear & " AND " & endYear & " ORDER BY id")
    Do While Not rs.EOF
        Set d = CreateObject("Scripting.Dictionary")
        d("id") = CStr(rs.Fields("id").Value)
        d("PC") = NzRs(rs, "pc")
        d("产品组") = NzRs(rs, "product_group")
        d("PM") = NzRs(rs, "pm")
        d("项目名称") = NzRs(rs, "project_name")
        d("项目代码") = NzRs(rs, "project_code")
        d("厂区") = NzRs(rs, "site")
        d("线别") = NzRs(rs, "line_type")
        d("制程") = NzRs(rs, "process")
        d("制程周期") = NzRs(rs, "process_cycle")
        d("Item") = NzRs(rs, "item")
        d("AVG") = NzRs(rs, "avg_val")
        periodJson = NzRs(rs, "period_data")
        If Len(periodJson) > 0 Then Set periodDict = ParseJsonObject(periodJson) Else Set periodDict = ParseJsonObject("{}")
        If Not periodDict Is Nothing Then
            For Each k In periodDict
                If IsWeekAnchorKey(CStr(k)) Then d(CStr(k)) = periodDict(k)
            Next k
        End If
        result.Add d
        rs.MoveNext
    Loop
    rs.Close
    conn.Close
    Set DbLoadYieldRows = result
End Function

Private Function DbBuildPeriodJsonFromDict(ByVal d As Object) As String
    Dim pd As Object
    Dim k As Variant
    Set pd = CreateObject("Scripting.Dictionary")
    For Each k In d
        If IsWeekAnchorKey(CStr(k)) Then pd(CStr(k)) = CStr(d(k))
    Next k
    DbBuildPeriodJsonFromDict = DictToJsonObject(pd)
End Function

Private Function DbSaveYieldInsert(ByVal wsCfg As Worksheet, ByVal year As Long, ByVal rows As Collection) As String
    Dim conn As Object
    Dim i As Long
    Dim d As Object
    Dim ins As Long
    Dim sql As String
    Dim periodJson As String
    
    Set conn = DbOpenConnection(wsCfg)
    For i = 1 To rows.Count
        Set d = CollectionItemAsDictionary(rows, i)
        periodJson = DbBuildPeriodJsonFromDict(d)
        sql = "INSERT INTO demand_plan_yield (year,pc,product_group,pm,project_name,project_code," _
            & "site,line_type,process,process_cycle,item,avg_val,period_data,created_at,updated_at) VALUES (" _
            & year & "," & SqlN(NzStr(d, "PC")) & "," & SqlN(NzStr(d, "产品组")) & "," & SqlN(NzStr(d, "PM")) _
            & "," & SqlN(NzStr(d, "项目名称")) & "," & SqlN(NzStr(d, "项目代码")) _
            & "," & SqlN(NzStr(d, "厂区")) & "," & SqlN(NzStr(d, "线别")) & "," & SqlN(NzStr(d, "制程")) _
            & "," & SqlN(NzStr(d, "制程周期")) & "," & SqlN(NzStr(d, "Item")) & "," & SqlN(NzStr(d, "AVG")) _
            & "," & SqlN(periodJson) & ",GETDATE(),GETDATE())"
        conn.Execute sql
        ins = ins + 1
    Next i
    conn.Close
    DbSaveYieldInsert = "新增 " & ins & " 条"
End Function

Private Function DbSaveYieldUpdate(ByVal wsCfg As Worksheet, ByVal year As Long, ByVal rows As Collection) As String
    Dim conn As Object
    Dim i As Long
    Dim d As Object
    Dim upd As Long, fail As Long
    Dim sql As String
    Dim periodJson As String
    Dim idVal As Long
    
    Set conn = DbOpenConnection(wsCfg)
    For i = 1 To rows.Count
        Set d = CollectionItemAsDictionary(rows, i)
        idVal = CLng(Val(NzStr(d, "id")))
        If idVal <= 0 Then fail = fail + 1: GoTo NextY
        periodJson = DbBuildPeriodJsonFromDict(d)
        sql = "UPDATE demand_plan_yield SET year=" & year & ",pc=" & SqlN(NzStr(d, "PC")) _
            & ",product_group=" & SqlN(NzStr(d, "产品组")) & ",pm=" & SqlN(NzStr(d, "PM")) _
            & ",project_name=" & SqlN(NzStr(d, "项目名称")) & ",project_code=" & SqlN(NzStr(d, "项目代码")) _
            & ",site=" & SqlN(NzStr(d, "厂区")) & ",line_type=" & SqlN(NzStr(d, "线别")) _
            & ",process=" & SqlN(NzStr(d, "制程")) & ",process_cycle=" & SqlN(NzStr(d, "制程周期")) _
            & ",item=" & SqlN(NzStr(d, "Item")) & ",avg_val=" & SqlN(NzStr(d, "AVG")) _
            & ",period_data=" & SqlN(periodJson) & ",updated_at=GETDATE() WHERE id=" & idVal
        conn.Execute sql
        upd = upd + 1
NextY:
    Next i
    conn.Close
    DbSaveYieldUpdate = "更新 " & upd & " 条" & IIf(fail > 0, "，缺少 id 失败 " & fail & " 条", "")
End Function
