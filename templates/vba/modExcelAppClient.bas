Attribute VB_Name = "modExcelAppClient"
' Excel 用户端：整本工作簿原样上传/下载（公式、样式、合并、VBA 均保留）
' 接口：/poi-api/excel-app  配置在 Sheet「用户端」

Option Explicit

Private Const CFG_SHEET As String = "用户端"
Private Const DEFAULT_API As String = "http://localhost:8081/poi-api"
' 单 Sheet 快照在库中的 doc_key = {D2 主键} & DOCKEY_SEP & {Sheet名规范化}
Private Const DOCKEY_SEP As String = "__"
Private Const DL_SHEET_PREFIX As String = "下载版本_"
' 「用户端」布局（与 create_excel_app_client_template.py 一致）：
'   A1-A4 纵向按钮（线上 API）；B1 合并业务表（仅本表）；C1/F1 配置，D1-D4 值
'   第5行 C:J 合并标题；第6行 C=全选/全不选按钮，D:J 表头；第7-26行 C:J 数据
Private Const CFG_API_CELL As String = "D1"
Private Const CFG_DOCKEY_CELL As String = "D2"
Private Const CFG_OPERATOR_CELL As String = "D3"
Private Const CFG_REMARK_CELL As String = "D4"
Private Const CFG_META_FILE_CELL As String = "H1"
Private Const CFG_META_VER_CELL As String = "H2"
Private Const CFG_META_SIZE_CELL As String = "H3"
Private Const CFG_META_TIME_CELL As String = "H4"
Private Const LIST_TITLE_ROW As Long = 5
Private Const LIST_HEADER_ROW As Long = 6
Private Const LIST_START_ROW As Long = 7
Private Const LIST_END_ROW As Long = 26
Private Const COL_CHECK As Long = 3
Private Const COL_FILE_SHEET As Long = 4
Private Const COL_DB_SHEET As Long = 5
Private Const COL_HINT As Long = 6
Private Const COL_VERSION As Long = 7
Private Const COL_UPLOAD_TIME As Long = 8
Private Const COL_FIRST_UPLOAD As Long = 9
Private Const COL_UPLOADER As Long = 10
Private Const MERGED_BUSINESS_SHEET As String = "合并业务数据"
Private Const TABLE_HEADER_COLOR As Long = 49407
Private gMergeOp As String

' ===================== 按钮入口（仅「用户端」Sheet） =====================

Public Sub ExcelAppBtn_Create_Click()
    On Error GoTo EH
    Dim docKey As String
    docKey = PromptDocKey(True)
    If Len(docKey) = 0 Then Exit Sub
    ExcelAppCreate docKey
    ShowDone "新增成功"
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_Update_Click()
    On Error GoTo EH
    Dim docKey As String
    docKey = GetDocKeyFromSheet()
    If Len(docKey) = 0 Then docKey = PromptDocKey(False)
    If Len(docKey) = 0 Then Exit Sub
    ExcelAppUpdate docKey
    ShowDone "修改成功"
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_Query_Click()
    On Error GoTo EH
    Dim docKey As String
    docKey = GetDocKeyFromSheet()
    If Len(docKey) = 0 Then docKey = PromptDocKey(False)
    If Len(docKey) = 0 Then Exit Sub
    ExcelAppQuery docKey
    Exit Sub
EH:
    ShowErr Err
End Sub

' ---------- Sheet 白名单：C 列勾选、D 列 Sheet 名（第 7 行起） ----------

Public Sub ExcelAppBtn_RefreshSheetList_Click()
    On Error GoTo EH
    EnsureSheetListTableLayout CfgWs()
    RefreshSheetWhitelistFromWorkbook
    ShowDone "列表已刷新（已对比文件表与数据库并填充版本）"
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_SelectAllSheets_Click()
    On Error GoTo EH
    Dim n As Long
    EnsureSheetListTableLayout CfgWs()
    n = SetAllSheetChecks(True)
    If n = 0 Then
        MsgBox "列表中没有可勾选的行，请先点「刷新列表」。", vbExclamation, "Excel用户端"
    Else
        ShowDone "已全选 " & n & " 行（仅有数据的行）"
    End If
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_SelectNoneSheets_Click()
    On Error GoTo EH
    Dim n As Long
    EnsureSheetListTableLayout CfgWs()
    n = SetAllSheetChecks(False)
    ShowDone "已取消 " & n & " 行勾选，并清空无数据行的 C 列"
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_UploadSelectedSheets_Click()
    Dim baseKey As String
    Dim names As Collection
    Dim wsNames As Collection
    Dim i As Long
    Dim sheetName As String
    Dim docKey As String
    Dim nOk As Long
    Dim nFail As Long
    Dim summary As String
    Dim errList As String
    
    On Error GoTo EH
    baseKey = RequireBaseDocKey()
    Set names = GetCheckedUploadTargets(wsNames)
    If names.Count = 0 Then
        MsgBox DescribeNoCheckedSheets(), vbExclamation, "Excel用户端"
        Exit Sub
    End If
    
    summary = ""
    errList = ""
    For i = 1 To names.Count
        sheetName = CStr(names(i))
        docKey = BuildSheetDocKey(baseKey, sheetName)
        SetProgress "上传选中 (" & i & "/" & names.Count & "): " & sheetName
        On Error GoTo OneFail
        ExcelAppUpsertSheet docKey, CStr(wsNames(i)), sheetName
        On Error GoTo EH
        nOk = nOk + 1
        summary = summary & "成功: " & sheetName & " -> " & docKey & vbCrLf
        GoTo NextSheet
OneFail:
        nFail = nFail + 1
        errList = errList & "失败: " & sheetName & vbCrLf & "  " & Err.Description & vbCrLf
        Err.Clear
        On Error GoTo EH
NextSheet:
    Next i
    
    ShowUploadResult nOk, nFail, summary, errList
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_DownloadSelectedSheets_Click()
    On Error GoTo EH
    Dim baseKey As String
    Dim names As Collection
    baseKey = RequireBaseDocKey()
    Set names = GetCheckedDownloadSheetNames()
    If names.Count = 0 Then
        MsgBox DescribeNoCheckedSheetsForDownload(), vbExclamation, "Excel用户端"
        Exit Sub
    End If
    ExcelAppDownloadSheetsMerged baseKey, names
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_MergeBusinessSheets_Click()
    On Error GoTo EH
    gMergeOp = ""
    MergeCheckedBusinessSheets
    Exit Sub
EH:
    ShowErrEx Err, gMergeOp
End Sub

Public Sub ExcelAppBtn_DeleteSelectedSheets_Click()
    On Error GoTo EH
    Dim baseKey As String
    Dim names As Collection
    Dim i As Long
    Dim docKey As String
    baseKey = RequireBaseDocKey()
    Set names = GetCheckedDeleteSheetNames()
    If names.Count = 0 Then
        MsgBox DescribeNoCheckedSheetsForDelete(), vbExclamation, "Excel用户端"
        Exit Sub
    End If
    If MsgBox("删除服务端 " & names.Count & " 个 Sheet 文档？", vbQuestion + vbYesNo) <> vbYes Then Exit Sub
    For i = 1 To names.Count
        docKey = BuildSheetDocKey(baseKey, CStr(names(i)))
        SetProgress "删除 (" & i & "/" & names.Count & "): " & CStr(names(i))
        ExcelAppDelete docKey
    Next i
    ShowDone "已删除选中 Sheet 的服务端文档"
    Exit Sub
EH:
    ShowErr Err
End Sub

Public Sub ExcelAppBtn_Delete_Click()
    On Error GoTo EH
    Dim docKey As String
    docKey = GetDocKeyFromSheet()
    If Len(docKey) = 0 Then docKey = PromptDocKey(False)
    If Len(docKey) = 0 Then Exit Sub
    If MsgBox("确定删除服务端文档「" & docKey & "」？（软删，可重新新增同名）", vbQuestion + vbYesNo, "删除") <> vbYes Then Exit Sub
    ExcelAppDelete docKey
    ShowDone "删除成功"
    Exit Sub
EH:
    ShowErr Err
End Sub

' ===================== 核心业务 =====================

Public Sub ExcelAppCreate(ByVal docKey As String)
    Dim tmpPath As String
    SetProgress "新增：正在打包整本工作簿..."
    tmpPath = ExportWorkbookSnapshot()
    UploadBytesCreate docKey, tmpPath, GetRemark(), GetOperator()
    SafeKill tmpPath
    WriteDocKeyToSheet docKey
    RefreshMetaOnSheet docKey
End Sub

Public Sub ExcelAppUpdate(ByVal docKey As String)
    Dim tmpPath As String
    SetProgress "修改：正在打包整本工作簿..."
    tmpPath = ExportWorkbookSnapshot()
    UploadBytesUpdate docKey, tmpPath, GetOperator()
    SafeKill tmpPath
    WriteDocKeyToSheet docKey
    RefreshMetaOnSheet docKey
End Sub

' 单 Sheet：导出仅含该 Sheet 的 xlsx 字节并 upsert（业务表无宏，避免假 xlsm 无法打开）
Public Sub ExcelAppUpsertSheet(ByVal docKey As String, ByVal wsName As String, ByVal logicalName As String)
    Dim tmpPath As String
    Dim resp As String
    SetProgress "Sheet上传：正在打包 [" & wsName & "]..."
    tmpPath = ExportSheetSnapshot(wsName)
    resp = UploadBytesUpsertWithResponse(docKey, tmpPath, "sheet:" & logicalName, GetOperator())
    SafeKill tmpPath
    If Not DocumentExists(docKey) Then
        Err.Raise vbObjectError + 40, , "上传校验失败：服务端未登记「" & docKey & "」，请检查 API 地址与数据库。"
    End If
    UpdateSheetRowHint logicalName, resp
End Sub

Private Function UploadBytesUpsertWithResponse(ByVal docKey As String, ByVal tmpPath As String, ByVal remark As String, ByVal operator As String) As String
    If DocumentExists(docKey) Then
        UploadBytesUpsertWithResponse = UploadBytesUpdateWithResponse(docKey, tmpPath, remark, operator)
    Else
        UploadBytesUpsertWithResponse = UploadBytesCreateWithResponse(docKey, tmpPath, remark, operator)
    End If
End Function

Private Function UploadBytesCreateWithResponse(ByVal docKey As String, ByVal tmpPath As String, ByVal remark As String, ByVal createdBy As String) As String
    Dim body() As Byte
    Dim fileName As String
    Dim url As String
    fileName = FileNameFromPath(tmpPath)
    body = ReadFileBytes(tmpPath)
    If UBound(body) < LBound(body) Then Err.Raise vbObjectError + 35, , "打包文件为空: " & tmpPath
    url = ApiUrlDocKey("/excel-app/documents/create-raw", docKey)
    url = url & QueryString("remark", remark, True) & QueryString("createdBy", createdBy, True)
    SetProgress "上传：正在提交 " & FormatBytes(UBound(body) - LBound(body) + 1) & "..."
    UploadBytesCreateWithResponse = HttpSendBinary("POST", url, body, fileName)
    ParseApiJson UploadBytesCreateWithResponse
End Function

Private Function UploadBytesUpdateWithResponse(ByVal docKey As String, ByVal tmpPath As String, ByVal remark As String, ByVal updatedBy As String) As String
    Dim body() As Byte
    Dim fileName As String
    Dim url As String
    fileName = FileNameFromPath(tmpPath)
    body = ReadFileBytes(tmpPath)
    url = ApiUrlDocKey("/excel-app/documents/content/raw", docKey)
    url = url & QueryString("remark", remark, True) & QueryString("updatedBy", updatedBy, True)
    If UBound(body) < LBound(body) Then Err.Raise vbObjectError + 35, , "打包文件为空: " & tmpPath
    SetProgress "上传：正在提交 " & FormatBytes(UBound(body) - LBound(body) + 1) & "..."
    UploadBytesUpdateWithResponse = HttpSendBinary("PUT", url, body, fileName)
    ParseApiJson UploadBytesUpdateWithResponse
End Function

Private Sub UpdateSheetRowHint(ByVal sheetName As String, ByVal json As String)
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim ver As String
    Set wsCfg = CfgWs()
    ver = ExtractJsonNumber(json, "versionNo")
    r = FindListRowForSheetName(wsCfg, sheetName)
    If r = 0 Then Exit Sub
    wsCfg.Cells(r, COL_DB_SHEET).Value = sheetName
    wsCfg.Cells(r, COL_VERSION).Value = CLng(ver)
    wsCfg.Cells(r, COL_HINT).Value = "已上传，可下载"
    ApplyDateTimeCell wsCfg, r, COL_UPLOAD_TIME, ExtractJsonString(json, "updatedAt")
    ApplyDateTimeCell wsCfg, r, COL_FIRST_UPLOAD, ExtractJsonString(json, "createdAt")
    wsCfg.Cells(r, COL_UPLOADER).Value = ExtractJsonString(json, "createdBy")
    StyleSheetListDataRow wsCfg, r
End Sub

Public Sub ExcelAppQuery(ByVal docKey As String)
    Dim url As String
    Dim savePath As String
    Dim metaJson As String
    
    SetProgress "查询：读取元数据..."
    metaJson = HttpGetUtf8(ApiUrlDocKey("/excel-app/documents/meta", docKey))
    ParseApiJson metaJson
    RefreshMetaFromJson metaJson
    
    url = ApiUrlDocKey("/excel-app/documents/download", docKey)
    savePath = TempFolder() & "excel_app_dl_" & Format(Now, "yyyymmdd_hhnnss") & "_" & SanitizeFileName(docKey) & ".xlsm"
    
    SetProgress "查询：正在下载整本工作簿..."
    HttpDownloadBinaryToFile url, savePath
    
    ExcelAppOpenDownloaded savePath, "查询完成"
End Sub

' 勾选多个 Sheet：下载后插入当前工作簿为新 Sheet（不新建 Excel 文件）
Public Sub ExcelAppDownloadSheetsMerged(ByVal baseKey As String, ByVal sheetNames As Collection)
    Dim i As Long
    Dim sheetName As String
    Dim docKey As String
    Dim ver As Long
    Dim url As String
    Dim savePath As String
    Dim wbTmp As Workbook
    Dim wbHost As Workbook
    Dim wsNew As Worksheet
    Dim prevScreen As Boolean
    Dim nAdded As Long
    Dim lastAddedName As String
    
    On Error GoTo EH
    Set wbHost = ThisWorkbook
    prevScreen = Application.ScreenUpdating
    Application.ScreenUpdating = False
    nAdded = 0
    lastAddedName = ""
    
    For i = 1 To sheetNames.Count
        sheetName = CStr(sheetNames(i))
        docKey = BuildSheetDocKey(baseKey, sheetName)
        ver = ResolveLatestSheetVersion(baseKey, sheetName)
        If ver <= 0 Then ver = GetSheetHintVersion(sheetName)
        If ver <= 0 Then
            Err.Raise vbObjectError + 42, , "「" & sheetName & "」在服务端无可用版本。" & vbCrLf & "请先「刷新列表」确认 E/G 列，或重新上传。"
        End If
        If Not DocumentExists(docKey, 0) Then
            Err.Raise vbObjectError + 41, , "服务端无「" & sheetName & "」文档。" & vbCrLf & "docKey=" & docKey
        End If
        ' 不传 versionNo，由服务端返回当前最新版本字节
        url = ApiUrlDocKey("/excel-app/documents/download", docKey)
        savePath = TempFolder() & "excel_app_dl_" & SanitizeSheetKey(sheetName) & "_" & Format(Now, "hhnnss") & ".xlsx"
        SetProgress "下载选中 (" & i & "/" & sheetNames.Count & "): " & sheetName
        HttpDownloadBinaryToFile url, savePath
        On Error GoTo OpenFail
        Set wbTmp = OpenSnapshotWorkbook(savePath)
        On Error GoTo EH
        wbTmp.Worksheets(1).Copy After:=wbHost.Worksheets(wbHost.Worksheets.Count)
        Set wsNew = wbHost.Worksheets(wbHost.Worksheets.Count)
        lastAddedName = RenameDownloadedSheetWs(wsNew, sheetName, ver)
        wbTmp.Close SaveChanges:=False
        SafeKill savePath
        nAdded = nAdded + 1
    Next i
    
    Application.ScreenUpdating = prevScreen
    If nAdded > 0 Then
        On Error Resume Next
        wbHost.Worksheets(lastAddedName).Activate
        On Error GoTo 0
        wbHost.Activate
        MsgBox "已在当前工作簿新增 " & nAdded & " 个 Sheet（按说明列版本，表名：下载版本vN_原表名）。", vbInformation, "Excel用户端 — 成功"
    End If
    Exit Sub
OpenFail:
    Err.Raise vbObjectError + 36, , "无法打开下载文件「" & sheetName & "」。" & vbCrLf & "请重新「上传选中」后再下载；若仍失败请检查临时文件：" & vbCrLf & savePath
EH:
    Application.ScreenUpdating = prevScreen
    ShowErr Err
End Sub

Private Sub ExcelAppOpenDownloaded(ByVal savePath As String, ByVal doneMsg As String)
    SetProgress doneMsg & "：正在打开文件..."
    Workbooks.Open savePath, ReadOnly:=False
    SetSafeStatusBar "Excel用户端：" & doneMsg & " — " & savePath
End Sub

' ---------- 字节上传（不做任何内容变换） ----------

Private Sub UploadBytesCreate(ByVal docKey As String, ByVal tmpPath As String, ByVal remark As String, ByVal createdBy As String)
    Dim body() As Byte
    Dim fileName As String
    Dim url As String
    Dim resp As String
    fileName = FileNameFromPath(tmpPath)
    body = ReadFileBytes(tmpPath)
    url = ApiUrlDocKey("/excel-app/documents/create-raw", docKey)
    url = url & QueryString("remark", remark, True) & QueryString("createdBy", createdBy, True)
    SetProgress "上传：正在提交 " & FormatBytes(UBound(body) + 1) & "（原样字节）..."
    resp = HttpSendBinary("POST", url, body, fileName)
    ParseApiJson resp
End Sub

Private Sub UploadBytesUpdate(ByVal docKey As String, ByVal tmpPath As String, ByVal updatedBy As String)
    Dim body() As Byte
    Dim fileName As String
    Dim url As String
    Dim resp As String
    fileName = FileNameFromPath(tmpPath)
    body = ReadFileBytes(tmpPath)
    url = ApiUrlDocKey("/excel-app/documents/content/raw", docKey)
    url = url & QueryString("updatedBy", updatedBy, True)
    SetProgress "上传：正在提交 " & FormatBytes(UBound(body) + 1) & "（原样字节）..."
    resp = HttpSendBinary("PUT", url, body, fileName)
    ParseApiJson resp
End Sub

Private Sub UploadBytesUpsert(ByVal docKey As String, ByVal tmpPath As String, ByVal remark As String, ByVal operator As String)
    If DocumentExists(docKey) Then
        UploadBytesUpdate docKey, tmpPath, operator
    Else
        UploadBytesCreate docKey, tmpPath, remark, operator
    End If
End Sub

Private Function DocumentExists(ByVal docKey As String, Optional ByVal versionNo As Long = 0) As Boolean
    On Error GoTo Missing
    Dim json As String
    Dim url As String
    url = ApiUrlDocKey("/excel-app/documents/exists", docKey)
    If versionNo > 0 Then url = url & VersionQuery(versionNo)
    json = HttpGetUtf8(url)
    ParseApiJson json
    DocumentExists = JsonBoolTrue(json, "exists")
    Exit Function
Missing:
    DocumentExists = False
End Function

Private Function VersionQuery(ByVal versionNo As Long) As String
    If versionNo > 0 Then VersionQuery = "&versionNo=" & CStr(versionNo)
End Function

Private Function HintVersionNo(ByVal hint As String) As Long
    Dim p As Long
    Dim i As Long
    Dim ch As String * 1
    Dim sb As String
    p = InStr(1, LCase$(hint), "v", vbBinaryCompare)
    If p = 0 Then Exit Function
    For i = p + 1 To Len(hint)
        ch = Mid$(hint, i, 1)
        If ch Like "[0-9]" Then
            sb = sb & ch
        ElseIf Len(sb) > 0 Then
            Exit For
        End If
    Next i
    If Len(sb) > 0 Then HintVersionNo = CLng(sb)
End Function

Private Function FindListRowForSheetName(ByVal wsCfg As Worksheet, ByVal sheetName As String) As Long
    Dim r As Long
    Dim d As String
    Dim e As String
    For r = LIST_START_ROW To LIST_END_ROW
        d = CleanSheetName(CStr(wsCfg.Cells(r, COL_FILE_SHEET).Value))
        e = CleanSheetName(CStr(wsCfg.Cells(r, COL_DB_SHEET).Value))
        If Len(d) > 0 And d <> "—" And StrComp(d, sheetName, vbBinaryCompare) = 0 Then
            FindListRowForSheetName = r
            Exit Function
        End If
        If Len(e) > 0 And e <> "—" And StrComp(e, sheetName, vbBinaryCompare) = 0 Then
            FindListRowForSheetName = r
            Exit Function
        End If
    Next r
End Function

Private Function GetSheetHintVersion(ByVal sheetName As String) As Long
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim v As Variant
    Set wsCfg = CfgWs()
    r = FindListRowForSheetName(wsCfg, sheetName)
    If r = 0 Then Exit Function
    v = wsCfg.Cells(r, COL_VERSION).Value
    If IsNumeric(v) And CLng(v) > 0 Then
        GetSheetHintVersion = CLng(v)
        Exit Function
    End If
    GetSheetHintVersion = HintVersionNo(CStr(wsCfg.Cells(r, COL_HINT).Value))
End Function

Private Function ResolveSheetVersion(ByVal baseKey As String, ByVal sheetName As String) As Long
    ResolveSheetVersion = GetSheetHintVersion(sheetName)
End Function

Private Function ResolveLatestSheetVersion(ByVal baseKey As String, ByVal sheetName As String) As Long
    Dim docKey As String
    Dim json As String
    Dim ver As Long
    If Len(baseKey) = 0 Then Exit Function
    On Error GoTo FailMeta
    docKey = BuildSheetDocKey(baseKey, sheetName)
    json = HttpGetUtf8(ApiUrlDocKey("/excel-app/documents/meta", docKey))
    ParseApiJson json
    ver = CLng(Val(ExtractJsonNumber(json, "versionNo")))
    If ver > 0 Then SyncSheetRowFromMeta sheetName, ver, json
    ResolveLatestSheetVersion = ver
    Exit Function
FailMeta:
    ResolveLatestSheetVersion = 0
End Function

Private Sub SyncSheetRowFromMeta(ByVal sheetName As String, ByVal ver As Long, ByVal json As String)
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim at As String
    Set wsCfg = CfgWs()
    at = ExtractJsonString(json, "updatedAt")
    r = FindListRowForSheetName(wsCfg, sheetName)
    If r = 0 Then Exit Sub
    If Len(CleanSheetName(CStr(wsCfg.Cells(r, COL_DB_SHEET).Value))) = 0 _
        Or wsCfg.Cells(r, COL_DB_SHEET).Value = "—" Then
        wsCfg.Cells(r, COL_DB_SHEET).Value = sheetName
    End If
    wsCfg.Cells(r, COL_VERSION).Value = ver
    ApplyDateTimeCell wsCfg, r, COL_UPLOAD_TIME, at
    ApplyDateTimeCell wsCfg, r, COL_FIRST_UPLOAD, ExtractJsonString(json, "createdAt")
    wsCfg.Cells(r, COL_UPLOADER).Value = ExtractJsonString(json, "createdBy")
    If Len(at) > 0 Then
        wsCfg.Cells(r, COL_HINT).Value = "已同步，可下载"
    Else
        wsCfg.Cells(r, COL_HINT).Value = "已同步，可下载 v" & ver
    End If
    StyleSheetListDataRow wsCfg, r
End Sub

Private Function JsonBoolTrue(ByVal json As String, ByVal key As String) As Boolean
    JsonBoolTrue = InStr(1, LCase$(json), """" & LCase$(key) & """:true", vbBinaryCompare) > 0
End Function

Public Sub ExcelAppDelete(ByVal docKey As String)
    Dim url As String
    Dim resp As String
    url = ApiUrlDocKey("/excel-app/documents/remove", docKey)
    SetProgress "删除：请求服务端..."
    resp = HttpDeleteUtf8(url)
    ParseApiJson resp
    ClearMetaOnSheet
    SetProgress "删除完成"
End Sub

' ===================== 配置 / UI =====================

Private Function CfgWs() As Worksheet
    Set CfgWs = ThisWorkbook.Worksheets(CFG_SHEET)
End Function

Private Function ApiBase() As String
    Dim v As String
    v = Trim$(CStr(CfgWs().Range(CFG_API_CELL).Value))
    If Len(v) = 0 Then v = DEFAULT_API
    If Right$(v, 1) = "/" Then v = Left$(v, Len(v) - 1)
    ApiBase = v
End Function

Private Function GetDocKeyFromSheet() As String
    GetDocKeyFromSheet = Trim$(CStr(CfgWs().Range(CFG_DOCKEY_CELL).Value))
End Function

Private Sub WriteDocKeyToSheet(ByVal docKey As String)
    CfgWs().Range(CFG_DOCKEY_CELL).Value = docKey
End Sub

Private Function GetOperator() As String
    GetOperator = Trim$(CStr(CfgWs().Range(CFG_OPERATOR_CELL).Value))
End Function

Private Function GetRemark() As String
    GetRemark = Trim$(CStr(CfgWs().Range(CFG_REMARK_CELL).Value))
End Function

Private Function PromptDocKey(ByVal forCreate As Boolean) As String
    Dim s As String
    s = InputBox("请输入文档键 docKey（建议字母数字下划线）：", IIf(forCreate, "新增", "文档键"))
    PromptDocKey = Trim$(s)
End Function

Private Sub RefreshMetaOnSheet(ByVal docKey As String)
    Dim json As String
    On Error Resume Next
    json = HttpGetUtf8(ApiUrlDocKey("/excel-app/documents/meta", docKey))
    If Err.Number = 0 Then RefreshMetaFromJson json
    On Error GoTo 0
End Sub

Private Sub RefreshMetaFromJson(ByVal json As String)
    CfgWs().Range(CFG_META_FILE_CELL).Value = ExtractJsonString(json, "fileName")
    CfgWs().Range(CFG_META_VER_CELL).Value = ExtractJsonNumber(json, "versionNo")
    CfgWs().Range(CFG_META_SIZE_CELL).Value = ExtractJsonNumber(json, "fileSize")
    CfgWs().Range(CFG_META_TIME_CELL).Value = ExtractJsonString(json, "updatedAt")
End Sub

Private Sub ClearMetaOnSheet()
    CfgWs().Range(CFG_META_FILE_CELL).Resize(1, 1).ClearContents
    CfgWs().Range(CFG_META_VER_CELL).Resize(1, 1).ClearContents
    CfgWs().Range(CFG_META_SIZE_CELL).Resize(1, 1).ClearContents
    CfgWs().Range(CFG_META_TIME_CELL).Resize(1, 1).ClearContents
End Sub

Private Sub SetSafeStatusBar(ByVal msg As String)
    On Error Resume Next
    Application.StatusBar = msg
    On Error GoTo 0
End Sub

Private Sub ClearSafeStatusBar()
    On Error Resume Next
    Application.StatusBar = False
    On Error GoTo 0
End Sub

Private Sub SetProgress(ByVal msg As String)
    SetSafeStatusBar "Excel用户端：" & msg
    DoEvents
End Sub

Private Sub ShowDone(ByVal msg As String)
    SetSafeStatusBar "Excel用户端：" & msg & " — " & Format(Now, "hh:nn:ss")
End Sub

Private Sub ShowOk(ByVal msg As String)
    SetSafeStatusBar "Excel用户端：" & msg
    MsgBox msg, vbInformation, "Excel用户端 — 成功"
End Sub

Private Sub ShowUploadResult(ByVal nOk As Long, ByVal nFail As Long, ByVal okLines As String, ByVal errLines As String)
    Dim msg As String
    msg = "上传完成" & vbCrLf & "成功 " & nOk & " 个，失败 " & nFail & " 个"
    If Len(okLines) > 0 Then msg = msg & vbCrLf & vbCrLf & okLines
    If Len(errLines) > 0 Then msg = msg & vbCrLf & errLines
    SetSafeStatusBar "Excel用户端：" & msg
    If nFail > 0 Then
        MsgBox msg, vbExclamation, "Excel用户端 — 部分失败"
    Else
        MsgBox msg, vbInformation, "Excel用户端 — 全部成功"
    End If
End Sub

Private Sub ShowErr(ByVal e As ErrObject)
    ShowErrEx e, ""
End Sub

Private Sub ShowErrEx(ByVal e As ErrObject, ByVal context As String)
    Dim errNum As Long
    Dim errDesc As String
    errNum = e.Number
    errDesc = e.Description
    If Len(errDesc) = 0 Then
        If errNum <> 0 Then
            errDesc = "错误号 " & errNum
        Else
            errDesc = "未知错误"
        End If
    End If
    If InStr(1, errDesc, "【出错位置】", vbBinaryCompare) = 0 Then
        errDesc = BuildUserErrorMessage(errNum, errDesc, context)
    End If
    ClearSafeStatusBar
    MsgBox errDesc, vbCritical, "Excel用户端 — 失败"
End Sub

Private Function BuildUserErrorMessage(ByVal errNum As Long, ByVal errDesc As String, ByVal context As String) As String
    Dim msg As String
    Dim plain As String
    plain = errDesc
    If InStr(1, plain, "（错误号 ", vbBinaryCompare) > 0 Then
        plain = Left$(plain, InStr(1, plain, "（错误号 ", vbBinaryCompare) - 1)
    End If
    msg = ""
    If Len(context) > 0 Then
        msg = "【出错位置】" & context & vbCrLf & vbCrLf
    End If
    msg = msg & "【原因】" & plain
    If errNum <> 0 Then msg = msg & "（错误号 " & errNum & "）"
    If errNum = 5 Then
        msg = msg & vbCrLf & vbCrLf & "【提示】无效参数常见于：表头/数据行范围异常，或表头列过宽。"
    ElseIf errNum = 91 Then
        msg = msg & vbCrLf & vbCrLf & "【提示】对象未设置常见于：合并结果行数将超出 Excel 上限（约 104 万行），或复制目标区域无效。请减少勾选 Sheet 或缩短各表数据行。"
    End If
    BuildUserErrorMessage = msg
End Function

' ===================== Sheet 白名单列表（C 勾选 D 表名） =====================

Private Sub EnsureSheetListTableLayout(ByVal wsCfg As Worksheet)
    Dim title As Range
    On Error Resume Next
    wsCfg.Range(wsCfg.Cells(LIST_TITLE_ROW, COL_CHECK), wsCfg.Cells(LIST_TITLE_ROW, COL_UPLOADER)).UnMerge
    On Error GoTo 0
    Set title = wsCfg.Range(wsCfg.Cells(LIST_TITLE_ROW, COL_CHECK), wsCfg.Cells(LIST_TITLE_ROW, COL_UPLOADER))
    title.Merge
    title.Value = "Sheet 列表（C 列 Y=勾选；全选/全不选仅作用于有数据的行）"
    title.Font.Bold = True
    title.Interior.Color = 14277081
    title.HorizontalAlignment = xlCenter
    wsCfg.Columns(COL_UPLOAD_TIME).ColumnWidth = 20
    wsCfg.Columns(COL_FIRST_UPLOAD).ColumnWidth = 20
    wsCfg.Columns(COL_UPLOADER).ColumnWidth = 12
    ApplySheetListHeaderRow wsCfg
End Sub

Private Sub ApplySheetListHeaderRow(ByVal wsCfg As Worksheet)
    ' C6 为全选/全不选形状按钮，只写 D6:G6 文字表头
    Dim hdr As Range
    wsCfg.Cells(LIST_HEADER_ROW, COL_FILE_SHEET).Value = "文件表Sheet"
    wsCfg.Cells(LIST_HEADER_ROW, COL_DB_SHEET).Value = "数据库Sheet"
    wsCfg.Cells(LIST_HEADER_ROW, COL_HINT).Value = "说明"
    wsCfg.Cells(LIST_HEADER_ROW, COL_VERSION).Value = "版本"
    wsCfg.Cells(LIST_HEADER_ROW, COL_UPLOAD_TIME).Value = "最近上传时间"
    wsCfg.Cells(LIST_HEADER_ROW, COL_FIRST_UPLOAD).Value = "第一次上传时间"
    wsCfg.Cells(LIST_HEADER_ROW, COL_UPLOADER).Value = "上传人"
    Set hdr = wsCfg.Range(wsCfg.Cells(LIST_HEADER_ROW, COL_FILE_SHEET), wsCfg.Cells(LIST_HEADER_ROW, COL_UPLOADER))
    hdr.Font.Bold = True
    hdr.Interior.Color = 49407
    hdr.HorizontalAlignment = xlCenter
End Sub

Private Sub StyleSheetListDataRow(ByVal wsCfg As Worksheet, ByVal r As Long)
    Dim rng As Range
    Set rng = wsCfg.Range(wsCfg.Cells(r, COL_CHECK), wsCfg.Cells(r, COL_UPLOADER))
    rng.Borders.LineStyle = xlContinuous
    If (r - LIST_START_ROW) Mod 2 = 0 Then
        rng.Interior.Color = 15921906
    Else
        rng.Interior.Color = 16777215
    End If
    wsCfg.Cells(r, COL_CHECK).HorizontalAlignment = xlCenter
    wsCfg.Cells(r, COL_VERSION).HorizontalAlignment = xlCenter
    wsCfg.Cells(r, COL_UPLOAD_TIME).HorizontalAlignment = xlCenter
    wsCfg.Cells(r, COL_FIRST_UPLOAD).HorizontalAlignment = xlCenter
    wsCfg.Cells(r, COL_UPLOADER).HorizontalAlignment = xlCenter
End Sub

Private Sub RefreshSheetWhitelistFromWorkbook()
    Dim ws As Worksheet
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim fileNames As New Collection
    Dim dbMap As Collection
    Dim dbNameList As Collection
    Dim baseKey As String
    Dim i As Long
    Dim j As Long
    Dim sn As String
    Dim dbSn As String
    Dim dbVer As Long
    Dim dbUpdated As String
    Dim dbCreated As String
    Dim dbUploader As String
    Dim foundLocal As Boolean
    
    Set wsCfg = CfgWs()
    baseKey = GetDocKeyFromSheet()
    Set dbMap = FetchDbSheetMetaMap(baseKey, dbNameList)
    
    For Each ws In ThisWorkbook.Worksheets
        If StrComp(ws.Name, CFG_SHEET, vbTextCompare) <> 0 Then
            fileNames.Add ws.Name
        End If
    Next ws
    
    wsCfg.Range(wsCfg.Cells(LIST_START_ROW, COL_CHECK), wsCfg.Cells(LIST_END_ROW, COL_UPLOADER)).ClearContents
    ApplySheetListHeaderRow wsCfg
    
    r = LIST_START_ROW
    For i = 1 To fileNames.Count
        If r > LIST_END_ROW Then Exit For
        sn = CleanSheetName(CStr(fileNames(i)))
        LookupDbSheetMeta dbMap, dbNameList, sn, dbSn, dbVer, dbUpdated, dbCreated, dbUploader
        wsCfg.Cells(r, COL_FILE_SHEET).Value = sn
        If Len(dbSn) > 0 Then
            wsCfg.Cells(r, COL_DB_SHEET).Value = dbSn
            wsCfg.Cells(r, COL_VERSION).Value = dbVer
            ApplyDateTimeCell wsCfg, r, COL_UPLOAD_TIME, dbUpdated
            ApplyDateTimeCell wsCfg, r, COL_FIRST_UPLOAD, dbCreated
            wsCfg.Cells(r, COL_UPLOADER).Value = dbUploader
            wsCfg.Cells(r, COL_HINT).Value = "已同步，可下载"
        Else
            wsCfg.Cells(r, COL_DB_SHEET).Value = "—"
            wsCfg.Cells(r, COL_VERSION).ClearContents
            wsCfg.Cells(r, COL_UPLOAD_TIME).ClearContents
            wsCfg.Cells(r, COL_FIRST_UPLOAD).ClearContents
            wsCfg.Cells(r, COL_UPLOADER).ClearContents
            wsCfg.Cells(r, COL_HINT).Value = "未上传，需先上传选中"
        End If
        StyleSheetListDataRow wsCfg, r
        r = r + 1
    Next i
    
    If Len(baseKey) > 0 And Not dbNameList Is Nothing Then
        For i = 1 To dbNameList.Count
            dbSn = CStr(dbNameList(i))
            foundLocal = False
            For j = 1 To fileNames.Count
                If StrComp(CStr(fileNames(j)), dbSn, vbBinaryCompare) = 0 Then
                    foundLocal = True
                    Exit For
                End If
            Next j
            If Not foundLocal Then
                If r > LIST_END_ROW Then Exit For
                LookupDbSheetMeta dbMap, dbNameList, dbSn, dbSn, dbVer, dbUpdated, dbCreated, dbUploader
                wsCfg.Cells(r, COL_FILE_SHEET).Value = "—"
                wsCfg.Cells(r, COL_DB_SHEET).Value = dbSn
                wsCfg.Cells(r, COL_VERSION).Value = dbVer
                ApplyDateTimeCell wsCfg, r, COL_UPLOAD_TIME, dbUpdated
                ApplyDateTimeCell wsCfg, r, COL_FIRST_UPLOAD, dbCreated
                wsCfg.Cells(r, COL_UPLOADER).Value = dbUploader
                If dbVer > 0 Then
                    wsCfg.Cells(r, COL_HINT).Value = "仅数据库，可下载"
                Else
                    wsCfg.Cells(r, COL_HINT).Value = "仅数据库，无版本"
                End If
                StyleSheetListDataRow wsCfg, r
                r = r + 1
            End If
        Next i
    End If
End Sub

Private Function FetchDbSheetMetaMap(ByVal baseKey As String, ByRef nameList As Collection) As Collection
    Dim result As New Collection
    Dim json As String
    Dim url As String
    Set nameList = New Collection
    If Len(Trim$(baseKey)) = 0 Then
        Set FetchDbSheetMetaMap = result
        Exit Function
    End If
    On Error GoTo FailFetch
    url = ApiBase() & "/excel-app/documents/sheets?baseKey=" & UrlEncodeUtf8(Trim$(baseKey))
    json = HttpGetUtf8(url)
    ParseApiJson json
    ParseSheetMetaListIntoCollection json, baseKey, result, nameList
    Set FetchDbSheetMetaMap = result
    Exit Function
FailFetch:
    Set FetchDbSheetMetaMap = result
End Function

Private Function SheetNameFromStoredDocKey(ByVal baseKey As String, ByVal storedKey As String) As String
    Dim base As String
    Dim p As String
    base = CleanSheetName(baseKey)
    storedKey = CleanSheetName(storedKey)
    If Len(base) = 0 Or Len(storedKey) = 0 Then Exit Function
    p = base & DOCKEY_SEP
    If Left$(storedKey, Len(p)) = p Then
        SheetNameFromStoredDocKey = Mid$(storedKey, Len(p) + 1)
        Exit Function
    End If
    p = base & "_"
    If Left$(storedKey, Len(p)) = p Then
        SheetNameFromStoredDocKey = Mid$(storedKey, Len(p) + 1)
    End If
End Function

Private Sub ParseSheetMetaListIntoCollection(ByVal json As String, ByVal baseKey As String, ByVal target As Collection, ByVal nameList As Collection)
    Dim pos As Long
    Dim pObj As Long
    Dim pNext As Long
    Dim obj As String
    Dim sn As String
    Dim ver As Long
    Dim at As String
    Dim createdAt As String
    Dim uploader As String
    Dim stored As String
    
    pos = InStr(1, json, """data"":", vbBinaryCompare)
    If pos > 0 Then
        pos = InStr(pos, json, "[", vbBinaryCompare)
        If pos > 0 Then pos = pos + 1
    Else
        pos = 1
    End If
    
    Do
        pObj = InStr(pos, json, "{", vbBinaryCompare)
        If pObj = 0 Then Exit Do
        obj = ExtractJsonObjectBlock(json, pObj)
        If Len(obj) = 0 Then Exit Do
        pNext = pObj + Len(obj) - 1
        sn = ExtractJsonString(obj, "sheetName")
        stored = ExtractJsonString(obj, "storedDocKey")
        If Len(sn) = 0 And Len(stored) > 0 Then
            sn = SheetNameFromStoredDocKey(baseKey, stored)
        End If
        If Len(sn) > 0 Then
            sn = CleanSheetName(sn)
            ver = CLng(Val(ExtractJsonNumber(obj, "versionNo")))
            at = ExtractJsonString(obj, "updatedAt")
            createdAt = ExtractJsonString(obj, "createdAt")
            uploader = ExtractJsonString(obj, "createdBy")
            On Error Resume Next
            target.Remove sn
            On Error GoTo 0
            target.Add CStr(ver) & vbTab & at & vbTab & createdAt & vbTab & uploader, sn
            nameList.Add sn
        End If
        pos = pNext + 1
    Loop While InStr(pos, json, "{", vbBinaryCompare) > 0
End Sub

Private Function ExtractJsonObjectBlock(ByVal json As String, ByVal startPos As Long) As String
    Dim i As Long
    Dim depth As Long
    Dim inQuotes As Boolean
    Dim ch As String * 1
    Dim pStart As Long
    
    pStart = InStr(startPos, json, "{", vbBinaryCompare)
    If pStart = 0 Then Exit Function
    depth = 0
    inQuotes = False
    For i = pStart To Len(json)
        ch = Mid$(json, i, 1)
        If inQuotes Then
            If ch = """" And Mid$(json, i - 1, 1) <> "\" Then inQuotes = False
        Else
            If ch = """" Then
                inQuotes = True
            ElseIf ch = "{" Then
                depth = depth + 1
            ElseIf ch = "}" Then
                depth = depth - 1
                If depth = 0 Then
                    ExtractJsonObjectBlock = Mid$(json, pStart, i - pStart + 1)
                    Exit Function
                End If
            End If
        End If
    Next i
End Function

Private Function ParseIsoDateTime(ByVal iso As String) As Variant
    Dim s As String
    s = Trim$(iso)
    If Len(s) = 0 Then Exit Function
    s = Replace(s, "T", " ")
    If Len(s) > 19 Then s = Left$(s, 19)
    On Error Resume Next
    ParseIsoDateTime = CDate(s)
    If Err.Number <> 0 Then
        Err.Clear
        ParseIsoDateTime = s
    End If
    On Error GoTo 0
End Function

Private Sub ApplyDateTimeCell(ByVal ws As Worksheet, ByVal rowIndex As Long, ByVal colIndex As Long, ByVal iso As String)
    Dim v As Variant
    v = ParseIsoDateTime(iso)
    If IsEmpty(v) Then
        ws.Cells(rowIndex, colIndex).ClearContents
        Exit Sub
    End If
    ws.Cells(rowIndex, colIndex).Value = v
    If IsDate(v) Then
        ws.Cells(rowIndex, colIndex).NumberFormat = "yyyy-mm-dd hh:mm:ss"
    End If
End Sub

Private Sub ParseDbMetaPayload(ByVal payload As String, ByRef dbVer As Long, ByRef dbUpdatedAt As String, _
    ByRef dbCreatedAt As String, ByRef dbUploader As String)
    Dim parts() As String
    dbVer = 0
    dbUpdatedAt = ""
    dbCreatedAt = ""
    dbUploader = ""
    If Len(payload) = 0 Then Exit Sub
    parts = Split(payload, vbTab)
    dbVer = CLng(Val(parts(0)))
    If UBound(parts) >= 1 Then dbUpdatedAt = parts(1)
    If UBound(parts) >= 2 Then dbCreatedAt = parts(2)
    If UBound(parts) >= 3 Then dbUploader = parts(3)
End Sub

Private Sub LookupDbSheetMeta(ByVal dbMap As Collection, ByVal nameList As Collection, ByVal sheetName As String, _
    ByRef dbSn As String, ByRef dbVer As Long, ByRef dbUpdatedAt As String, ByRef dbCreatedAt As String, ByRef dbUploader As String)
    Dim payload As String
    Dim i As Long
    Dim k As String
    Dim want As String
    
    dbSn = ""
    dbVer = 0
    dbUpdatedAt = ""
    dbCreatedAt = ""
    dbUploader = ""
    If dbMap.Count = 0 Then Exit Sub
    want = CleanSheetName(sheetName)
    On Error Resume Next
    payload = CStr(dbMap(want))
    If Len(payload) = 0 Then payload = CStr(dbMap(sheetName))
    On Error GoTo 0
    If Len(payload) = 0 And Not nameList Is Nothing Then
        For i = 1 To nameList.Count
            k = CStr(nameList(i))
            If StrComp(CleanSheetName(k), want, vbBinaryCompare) = 0 Then
                On Error Resume Next
                payload = CStr(dbMap(k))
                On Error GoTo 0
                If Len(payload) > 0 Then
                    dbSn = k
                    Exit For
                End If
            End If
        Next i
    End If
    If Len(payload) = 0 Then Exit Sub
    If Len(dbSn) = 0 Then dbSn = want
    ParseDbMetaPayload payload, dbVer, dbUpdatedAt, dbCreatedAt, dbUploader
End Sub

' 列表有效行：D 或 E 列有 Sheet 名（非空且非 —）
Private Function IsListDataRow(ByVal wsCfg As Worksheet, ByVal rowIndex As Long) As Boolean
    Dim d As String
    Dim e As String
    d = CleanSheetName(CStr(wsCfg.Cells(rowIndex, COL_FILE_SHEET).Value))
    e = CleanSheetName(CStr(wsCfg.Cells(rowIndex, COL_DB_SHEET).Value))
    If Len(d) > 0 And d <> "—" Then IsListDataRow = True
    If Len(e) > 0 And e <> "—" Then IsListDataRow = True
End Function

Private Function SetAllSheetChecks(ByVal checked As Boolean) As Long
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim n As Long
    Set wsCfg = CfgWs()
    For r = LIST_START_ROW To LIST_END_ROW
        If IsListDataRow(wsCfg, r) Then
            If checked Then
                wsCfg.Cells(r, COL_CHECK).Value = "Y"
            Else
                wsCfg.Cells(r, COL_CHECK).Value = ""
            End If
            n = n + 1
        Else
            wsCfg.Cells(r, COL_CHECK).ClearContents
        End If
    Next r
    SetAllSheetChecks = n
End Function

Private Function DescribeNoCheckedSheets() As String
    DescribeNoCheckedSheets = "没有可上传的 Sheet。" & vbCrLf & vbCrLf _
        & "上传须 D 列为本地 Sheet 名，且工作簿里确有该表。" & vbCrLf _
        & "仅数据库有的行（D 为 —）请用「下载选中」。"
End Function

Private Function DescribeNoCheckedSheetsForDelete() As String
    DescribeNoCheckedSheetsForDelete = "没有可删除的 Sheet。" & vbCrLf & vbCrLf _
        & "请在 C 列勾选（Y），并满足其一：" & vbCrLf _
        & "· E 列有数据库 Sheet 名；或" & vbCrLf _
        & "· D 列为本地 Sheet 名（将按库中同名文档删除）" & vbCrLf _
        & "删除不要求本工作簿里必有该表；先点「刷新列表」同步。"
End Function

Private Function DescribeNoCheckedSheetsForDownload() As String
    DescribeNoCheckedSheetsForDownload = "没有可下载的 Sheet。" & vbCrLf & vbCrLf _
        & "请在 C 列勾选（Y），并满足其一：" & vbCrLf _
        & "· D 列为本地 Sheet 名；或" & vbCrLf _
        & "· D 为 — 且 E 列有数据库 Sheet 名（将下载最新版本并插入本工作簿）" & vbCrLf _
        & "先点「刷新列表」同步 G 列版本。"
End Function

Private Function IsRowChecked(ByVal wsCfg As Worksheet, ByVal rowIndex As Long) As Boolean
    Dim v As Variant
    v = wsCfg.Cells(rowIndex, COL_CHECK).Value
    If IsEmpty(v) Then Exit Function
    If VarType(v) = vbBoolean Then
        IsRowChecked = CBool(v)
        Exit Function
    End If
    Select Case UCase$(Trim$(CStr(v)))
        Case "Y", "YES", "TRUE", "1", "√", "是"
            IsRowChecked = True
    End Select
End Function

Private Function GetWhitelistSheetNames() As Collection
    Dim result As New Collection
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim sn As String
    Set wsCfg = CfgWs()
    For r = LIST_START_ROW To LIST_END_ROW
        sn = CleanSheetName(CStr(wsCfg.Cells(r, COL_FILE_SHEET).Value))
        If Len(sn) = 0 Then GoTo NextR
        If StrComp(sn, CFG_SHEET, vbTextCompare) = 0 Then GoTo NextR
        On Error Resume Next
        sn = ThisWorkbook.Worksheets(sn).Name
        On Error GoTo 0
        If Len(sn) = 0 Then GoTo NextR
        result.Add sn
NextR:
    Next r
    Set GetWhitelistSheetNames = result
End Function

Private Function GetCheckedWhitelistSheetNames() As Collection
    Dim dummy As Collection
    Set GetCheckedWhitelistSheetNames = GetCheckedUploadTargets(dummy)
End Function

' 上传：logicalNames=库 Sheet 名（E 列优先）；wsNames=实际工作表标签
' D 列=本工作簿 Sheet 名（可手填）；E 列=数据库逻辑名。仅填 E 且 D=— 时无法上传（无本地数据）。
Private Function GetCheckedUploadTargets(ByRef wsNames As Collection) As Collection
    Dim result As New Collection
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim logical As String
    Dim wsName As String
    Dim dCol As String
    Set wsNames = New Collection
    Set wsCfg = CfgWs()
    For r = LIST_START_ROW To LIST_END_ROW
        If Not IsRowChecked(wsCfg, r) Then GoTo NextR
        logical = ResolveUploadLogicalNameFromRow(wsCfg, r)
        If Len(logical) = 0 Then GoTo NextR
        If StrComp(logical, CFG_SHEET, vbTextCompare) = 0 Then
            Err.Raise vbObjectError + 33, , "不能上传「用户端」自身"
        End If
        dCol = ResolveLocalSheetNameFromRow(wsCfg, r)
        wsName = ResolveUploadLocalWorksheet(dCol, logical)
        If Len(wsName) = 0 Then
            Err.Raise vbObjectError + 32, , BuildUploadLocalSheetMissingMsg(r, logical, dCol)
        End If
        result.Add logical
        wsNames.Add wsName
NextR:
    Next r
    Set GetCheckedUploadTargets = result
End Function

' 先按 D 列精确匹配本簿 Sheet，再按 E/逻辑名模糊匹配（下载版本vN_xxx）
Private Function ResolveUploadLocalWorksheet(ByVal fileSheetCol As String, ByVal logicalName As String) As String
    Dim ws As Worksheet
    If Len(fileSheetCol) > 0 Then
        On Error Resume Next
        Set ws = ThisWorkbook.Worksheets(fileSheetCol)
        If Err.Number = 0 Then
            ResolveUploadLocalWorksheet = ws.Name
            Exit Function
        End If
        Err.Clear
        On Error GoTo 0
    End If
    ResolveUploadLocalWorksheet = FindLocalSheetForLogicalName(logicalName)
End Function

Private Function BuildUploadLocalSheetMissingMsg(ByVal rowIndex As Long, ByVal logicalName As String, ByVal fileSheetCol As String) As String
    Dim msg As String
    msg = "第 " & rowIndex & " 行无法上传：本工作簿找不到可读取的 Sheet。"
    msg = msg & vbCrLf & "  数据库名(E列)：" & logicalName
    If Len(fileSheetCol) > 0 Then
        msg = msg & vbCrLf & "  文件表(D列)：" & fileSheetCol & "（本簿无此表名）"
    Else
        msg = msg & vbCrLf & "  文件表(D列)：—（仅数据库有记录，无本地表）"
    End If
    msg = msg & vbCrLf & vbCrLf & "上传需要本工作簿里有一张可读的 Sheet，任选其一："
    msg = msg & vbCrLf & "  1) 在 D 列填写本簿真实 Sheet 名（E 列保持数据库名）"
    msg = msg & vbCrLf & "  2) 将 Sheet 命名为与 E 列一致，或 下载版本vN_" & logicalName
    msg = msg & vbCrLf & "  3) 若只要从服务器拉数据：请用「下载选中」，不要点上传"
    BuildUploadLocalSheetMissingMsg = msg
End Function

Private Function ResolveUploadLogicalNameFromRow(ByVal wsCfg As Worksheet, ByVal rowIndex As Long) As String
    Dim d As String
    Dim e As String
    e = CleanSheetName(CStr(wsCfg.Cells(rowIndex, COL_DB_SHEET).Value))
    d = CleanSheetName(CStr(wsCfg.Cells(rowIndex, COL_FILE_SHEET).Value))
    ' E 列=存库逻辑名；无 E 时用 D 列（去下载前缀）作为逻辑名
    If Len(e) > 0 And e <> "—" Then
        ResolveUploadLogicalNameFromRow = e
        Exit Function
    End If
    If Len(d) > 0 And d <> "—" Then ResolveUploadLogicalNameFromRow = StripDownloadedSheetPrefix(d)
End Function

Private Function StripDownloadedSheetPrefix(ByVal sheetName As String) As String
    Dim i As Long
    sheetName = Trim$(sheetName)
    If Left$(sheetName, Len(DL_SHEET_PREFIX)) <> DL_SHEET_PREFIX Then
        If Left$(sheetName, 4) = "下载版本" Then
            i = InStr(Len("下载版本") + 1, sheetName, "_", vbBinaryCompare)
            If i > 0 Then
                StripDownloadedSheetPrefix = Mid$(sheetName, i + 1)
                Exit Function
            End If
        End If
        StripDownloadedSheetPrefix = sheetName
        Exit Function
    End If
    i = InStr(Len(DL_SHEET_PREFIX) + 1, sheetName, "_", vbBinaryCompare)
    If i > 0 Then StripDownloadedSheetPrefix = Mid$(sheetName, i + 1) Else StripDownloadedSheetPrefix = sheetName
End Function

Private Function FindLocalSheetForLogicalName(ByVal logicalName As String) As String
    Dim ws As Worksheet
    Dim i As Long
    Dim suffix As String
    logicalName = CleanSheetName(logicalName)
    If Len(logicalName) = 0 Then Exit Function
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(logicalName)
    If Err.Number = 0 Then
        FindLocalSheetForLogicalName = ws.Name
        Exit Function
    End If
    Err.Clear
    suffix = "_" & logicalName
    For Each ws In ThisWorkbook.Worksheets
        If StrComp(ws.Name, CFG_SHEET, vbTextCompare) = 0 Then GoTo NextW
        If StrComp(ws.Name, logicalName, vbBinaryCompare) = 0 Then
            FindLocalSheetForLogicalName = ws.Name
            Exit Function
        End If
        If Len(ws.Name) >= Len(suffix) Then
            If StrComp(Right$(ws.Name, Len(suffix)), suffix, vbBinaryCompare) = 0 Then
                If InStr(1, ws.Name, "下载版本", vbBinaryCompare) = 1 Then
                    FindLocalSheetForLogicalName = ws.Name
                    Exit Function
                End If
            End If
        End If
NextW:
    Next ws
End Function

' ===================== 合并业务数据表（保留格式/公式） =====================

Private Sub MergeCheckedBusinessSheets()
    Dim wsCfg As Worksheet
    Dim names As Collection
    Dim wsNames As Collection
    Dim wsOut As Worksheet
    Dim wsSrc As Worksheet
    Dim wsStd As Worksheet
    Dim i As Long
    Dim hdrRow As Long
    Dim hdrStd As Long
    Dim lastCol As Long
    Dim colStd As Long
    Dim lastDataRow As Long
    Dim destRow As Long
    Dim nRows As Long
    Dim srcRng As Range
    Dim prevScreen As Boolean
    Dim prevCalc As XlCalculation
    Dim mergedCount As Long
    Dim hdrErr As String
    Dim sheetCount As Long
    
    On Error GoTo MergeEH
    gMergeOp = "读取「用户端」配置"
    Set wsCfg = CfgWs()
    gMergeOp = "读取勾选的 Sheet 列表（C 列 Y + D 列本地表名）"
    Set names = GetCheckedMergeSheetNames(wsNames)
    If names.Count = 0 Then
        MsgBox "请先在 C 列勾选要合并的业务 Sheet（D 列为本工作簿中的 Sheet 名）。", vbExclamation, "Excel用户端"
        Exit Sub
    End If
    
    sheetCount = wsNames.Count
    gMergeOp = "预检表头（标准表=勾选顺序第一张「" & CStr(wsNames(1)) & "」）"
    hdrErr = PreflightMergeHeaderErrors(wsNames)
    If Len(hdrErr) > 0 Then Err.Raise vbObjectError + 56, , hdrErr
    
    prevScreen = Application.ScreenUpdating
    prevCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.Calculation = xlCalculationManual
    
    gMergeOp = "创建合并结果表"
    DeleteWorksheetIfExists MERGED_BUSINESS_SHEET
    Set wsOut = ThisWorkbook.Worksheets.Add(After:=ThisWorkbook.Worksheets(ThisWorkbook.Worksheets.Count))
    wsOut.Name = UniqueSheetName(MERGED_BUSINESS_SHEET)
    destRow = 1
    
    For i = 1 To sheetCount
        Set wsSrc = ThisWorkbook.Worksheets(CStr(wsNames(i)))
        gMergeOp = "合并 Sheet「" & wsSrc.Name & "」（第 " & i & "/" & sheetCount & " 张）"
        hdrRow = DetectTableHeaderRow(wsSrc)
        If hdrRow <= 0 Then
            Err.Raise vbObjectError + 50, , "Sheet「" & wsSrc.Name & "」未识别到表头行。"
        End If
        lastCol = DetectTableLastCol(wsSrc, hdrRow)
        If lastCol < 1 Then lastCol = 1
        lastDataRow = DetectTableLastDataRow(wsSrc, hdrRow, lastCol)
        EnsureMergeDataRange wsSrc, hdrRow, lastCol, lastDataRow, (i > 1)
        
        If i = 1 Then
            Set wsStd = wsSrc
            Set srcRng = MergeSourceRange(wsSrc, hdrRow, lastDataRow, lastCol, False)
            EnsureMergeDestCapacity wsOut, destRow, srcRng.Rows.Count
            CopyTableRangePreserveAll srcRng, wsOut.Cells(destRow, 1)
            CopyColumnWidths wsSrc, wsOut, 1, lastCol
            destRow = destRow + srcRng.Rows.Count
        Else
            Set srcRng = MergeSourceRange(wsSrc, hdrRow, lastDataRow, lastCol, True)
            EnsureMergeDestCapacity wsOut, destRow, srcRng.Rows.Count
            CopyTableRangePreserveAll srcRng, wsOut.Cells(destRow, 1)
            destRow = destRow + srcRng.Rows.Count
        End If
        mergedCount = mergedCount + 1
    Next i
    
    SafeAutoFitColumns wsOut
    Application.Calculation = prevCalc
    Application.ScreenUpdating = prevScreen
    wsOut.Activate
    
    nRows = destRow - 1
    MsgBox "已合并 " & mergedCount & " 个 Sheet 到「" & wsOut.Name & "」，共 " & nRows & " 行（含表头）。" & vbCrLf _
        & "标准表：「" & wsStd.Name & "」。", vbInformation, "Excel用户端"
    Exit Sub
MergeEH:
    Dim errNum As Long
    Dim errDesc As String
    errNum = Err.Number
    errDesc = Err.Description
    On Error Resume Next
    CleanupMergeOutput wsOut
    Application.Calculation = xlCalculationAutomatic
    Application.ScreenUpdating = True
    On Error GoTo 0
    If errNum = 0 Then Exit Sub
    Err.Raise errNum, "Excel用户端合并", BuildUserErrorMessage(errNum, errDesc, gMergeOp)
End Sub

' 合并前预检：以勾选顺序第一张（wsNames(1)）为标准，汇总所有表头不一致的 Sheet 与列名
Private Function PreflightMergeHeaderErrors(ByVal wsNames As Collection) As String
    Dim wsStd As Worksheet
    Dim wsOther As Worksheet
    Dim hdrStd As Long
    Dim colStd As Long
    Dim dataStd As Long
    Dim hdrOther As Long
    Dim colOther As Long
    Dim dataOther As Long
    Dim i As Long
    Dim stdName As String
    Dim block As String
    Dim allErr As String
    
    On Error GoTo PFH_FAIL
    If wsNames.Count < 1 Then Exit Function
    Set wsStd = ThisWorkbook.Worksheets(CStr(wsNames(1)))
    stdName = wsStd.Name
    hdrStd = DetectTableHeaderRow(wsStd)
    If hdrStd <= 0 Then
        PreflightMergeHeaderErrors = "标准表「" & stdName & "」未识别到表头行。" & vbCrLf _
            & "规则：第1~30行中至少2列有字；加粗或橙色表头(RGB 255,153,0)加分；表头下需有数据行。"
        Exit Function
    End If
    colStd = DetectTableLastCol(wsStd, hdrStd)
    If colStd < 1 Then colStd = 1
    dataStd = DetectTableLastDataRow(wsStd, hdrStd, colStd)
    If dataStd <= hdrStd Then
        PreflightMergeHeaderErrors = "标准表「" & stdName & "」表头下无数据行。"
        Exit Function
    End If
    
    For i = 2 To wsNames.Count
        Set wsOther = ThisWorkbook.Worksheets(CStr(wsNames(i)))
        hdrOther = DetectTableHeaderRow(wsOther)
        If hdrOther <= 0 Then
            allErr = allErr & "【" & wsOther.Name & "】未识别到表头行。" & vbCrLf
            GoTo NextSheet
        End If
        colOther = DetectTableLastCol(wsOther, hdrOther)
        If colOther < 1 Then colOther = 1
        dataOther = DetectTableLastDataRow(wsOther, hdrOther, colOther)
        If dataOther <= hdrOther Then
            allErr = allErr & "【" & wsOther.Name & "】表头下无数据行。" & vbCrLf
            GoTo NextSheet
        End If
        block = DescribeHeaderMismatch(wsStd, hdrStd, colStd, stdName, wsOther, hdrOther, colOther)
        If Len(block) > 0 Then
            allErr = allErr & "【" & wsOther.Name & "】" & vbCrLf & block
        End If
NextSheet:
    Next i
    
    If Len(allErr) > 0 Then
        PreflightMergeHeaderErrors = "合并已中止。标准表（首张勾选，即列表中第一个勾选的 Sheet）：「" & stdName & "」" & vbCrLf & vbCrLf & allErr
    End If
    Exit Function
PFH_FAIL:
    PreflightMergeHeaderErrors = "预检表头时发生异常。" & vbCrLf & BuildUserErrorMessage(Err.Number, Err.Description, gMergeOp)
End Function

Private Function MergeSourceRange(ByVal ws As Worksheet, ByVal hdrRow As Long, ByVal lastDataRow As Long, _
    ByVal lastCol As Long, ByVal dataRowsOnly As Boolean) As Range
    Dim r1 As Long
    Dim r2 As Long
    r1 = hdrRow
    If dataRowsOnly Then r1 = hdrRow + 1
    r2 = lastDataRow
    If r2 < r1 Then
        Err.Raise vbObjectError + 51, , "Sheet「" & ws.Name & "」表头下无数据行（行 " & hdrRow & "～" & lastDataRow & "）。"
    End If
    Set MergeSourceRange = ws.Range(ws.Cells(r1, 1), ws.Cells(r2, lastCol))
End Function

Private Sub EnsureMergeDestCapacity(ByVal wsOut As Worksheet, ByVal destRow As Long, ByVal addRows As Long)
    Dim maxRow As Long
    If wsOut Is Nothing Then
        Err.Raise vbObjectError + 61, , "合并结果表未创建。"
    End If
    maxRow = wsOut.Rows.Count
    If destRow < 1 Or destRow > maxRow Then
        Err.Raise vbObjectError + 62, , "合并结果写入行越界（目标第 " & destRow & " 行，工作表最大 " & maxRow & " 行）。"
    End If
    If addRows < 1 Then
        Err.Raise vbObjectError + 63, , "本次没有可复制的数据行。"
    End If
    If destRow + addRows - 1 > maxRow Then
        Err.Raise vbObjectError + 64, , "合并结果将超过 Excel 最大行数。" & vbCrLf _
            & "当前已写到第 " & (destRow - 1) & " 行，本次还需 " & addRows & " 行。" & vbCrLf _
            & "请减少勾选的 Sheet 数量，或缩短各表数据行后再合并。"
    End If
End Sub

Private Sub EnsureMergeDataRange(ByVal ws As Worksheet, ByVal hdrRow As Long, ByVal lastCol As Long, _
    ByVal lastDataRow As Long, ByVal dataRowsOnly As Boolean)
    If hdrRow < 1 Or hdrRow > ws.Rows.Count Then
        Err.Raise vbObjectError + 57, , "Sheet「" & ws.Name & "」表头行号无效（" & hdrRow & "）。"
    End If
    If lastCol < 1 Or lastCol > 256 Then
        Err.Raise vbObjectError + 58, , "Sheet「" & ws.Name & "」表头列数异常（" & lastCol & " 列），请检查是否误把标题行当表头。"
    End If
    If lastDataRow < hdrRow Then
        Err.Raise vbObjectError + 51, , "Sheet「" & ws.Name & "」第 " & hdrRow & " 行表头下无数据行。"
    End If
    If dataRowsOnly Then
        If lastDataRow < hdrRow + 1 Then
            Err.Raise vbObjectError + 51, , "Sheet「" & ws.Name & "」表头下无数据行，无法与标准表堆叠。"
        End If
    End If
End Sub

' 合并：仅看 C 勾选 + D 列「文件表Sheet」；无本地表名或本簿无该 Sheet 则直接报错
Private Function GetCheckedMergeSheetNames(ByRef wsNames As Collection) As Collection
    Dim result As New Collection
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim logical As String
    Dim wsName As String
    Dim d As String
    Set wsNames = New Collection
    Set wsCfg = CfgWs()
    For r = LIST_START_ROW To LIST_END_ROW
        If Not IsRowChecked(wsCfg, r) Then GoTo NextR
        d = CleanSheetName(CStr(wsCfg.Cells(r, COL_FILE_SHEET).Value))
        If Len(d) = 0 Or d = "—" Then
            Err.Raise vbObjectError + 53, , "第 " & r & " 行已勾选，但 D 列无本工作簿 Sheet（— 或空）。" & vbCrLf _
                & "合并业务仅操作本表：请先下载到本表，或取消该行勾选。"
        End If
        logical = StripDownloadedSheetPrefix(d)
        If StrComp(logical, CFG_SHEET, vbTextCompare) = 0 Then
            Err.Raise vbObjectError + 54, , "第 " & r & " 行：不能合并「用户端」配置表。"
        End If
        If StrComp(logical, MERGED_BUSINESS_SHEET, vbTextCompare) = 0 Then
            Err.Raise vbObjectError + 55, , "第 " & r & " 行：不能合并输出表「" & MERGED_BUSINESS_SHEET & "」。"
        End If
        wsName = FindLocalSheetForLogicalName(logical)
        If Len(wsName) = 0 Then
            Err.Raise vbObjectError + 52, , "第 " & r & " 行已勾选，本工作簿找不到 Sheet「" & logical & "」。" & vbCrLf _
                & "请核对 D 列名称与工作簿标签是否一致。"
        End If
        result.Add logical
        wsNames.Add wsName
NextR:
    Next r
    Set GetCheckedMergeSheetNames = result
End Function

' 表头识别：扫描第 1~30 行，跳过标题横幅行，对候选行打分，取得分最高者（见 Excel用户端-手动测试说明）
Private Function DetectTableHeaderRow(ByVal ws As Worksheet) As Long
    Dim r As Long
    Dim c As Long
    Dim lastCol As Long
    Dim nonEmpty As Long
    Dim boldHits As Long
    Dim colorHits As Long
    Dim bestRow As Long
    Dim bestScore As Long
    Dim score As Long
    
    bestRow = 0
    bestScore = 0
    For r = 1 To 30
        If IsTitleBannerRow(ws, r) Then GoTo NextR
        lastCol = RowLastCol(ws, r)
        If lastCol < 2 Then GoTo NextR
        nonEmpty = 0
        boldHits = 0
        colorHits = 0
        For c = 1 To lastCol
            If CellHasValue(ws.Cells(r, c)) Then nonEmpty = nonEmpty + 1
            If CellFontBoldSafe(ws.Cells(r, c)) Then boldHits = boldHits + 1
            If CellInteriorColorSafe(ws.Cells(r, c)) = TABLE_HEADER_COLOR Then colorHits = colorHits + 1
        Next c
        If nonEmpty >= 2 Then
            score = nonEmpty
            If colorHits > 0 Then score = score + 10
            If boldHits >= nonEmpty \ 2 Then score = score + 5
            If RowHasDataBelow(ws, r, lastCol) Then score = score + 3
            If score > bestScore Then
                bestScore = score
                bestRow = r
            End If
        End If
NextR:
    Next r
    DetectTableHeaderRow = bestRow
End Function

Private Function DetectTableLastCol(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim c As Long
    Dim lastCol As Long
    lastCol = RowLastCol(ws, headerRow)
    For c = 1 To lastCol
        If CellHasValue(ws.Cells(headerRow, c)) Then
            DetectTableLastCol = c
        End If
    Next c
    If DetectTableLastCol = 0 Then DetectTableLastCol = lastCol
End Function

Private Function DetectTableLastDataRow(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long) As Long
    Dim r As Long
    Dim startR As Long
    Dim lastUsed As Long
    
    startR = headerRow + 1
    lastUsed = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    If lastUsed < startR Then
        DetectTableLastDataRow = headerRow
        Exit Function
    End If
    For r = lastUsed To startR Step -1
        If IsFooterOrNoteRow(ws, r, lastCol) Then GoTo NextR
        If RowHasTableData(ws, r, lastCol) Then
            DetectTableLastDataRow = r
            Exit Function
        End If
NextR:
    Next r
    DetectTableLastDataRow = headerRow
End Function

Private Function IsTitleBannerRow(ByVal ws As Worksheet, ByVal rowIndex As Long) As Boolean
    Dim c As Long
    Dim nonEmpty As Long
    Dim mergedWide As Boolean
    On Error Resume Next
    mergedWide = ws.Cells(rowIndex, 1).MergeCells And ws.Cells(rowIndex, 1).MergeArea.Columns.Count >= 3
    On Error GoTo 0
    If mergedWide Then
        IsTitleBannerRow = True
        Exit Function
    End If
    For c = 1 To 6
        If CellHasValue(ws.Cells(rowIndex, c)) Then nonEmpty = nonEmpty + 1
    Next c
    If nonEmpty = 1 And rowIndex <= 2 Then IsTitleBannerRow = True
End Function

Private Function IsFooterOrNoteRow(ByVal ws As Worksheet, ByVal rowIndex As Long, ByVal lastCol As Long) As Boolean
    Dim txt As String
    Dim nonEmpty As Long
    Dim c As Long
    On Error Resume Next
    If ws.Cells(rowIndex, 1).MergeCells Then
        txt = Trim$(CStr(ws.Cells(rowIndex, 1).Value2))
        If InStr(1, txt, "说明", vbTextCompare) > 0 Then
            IsFooterOrNoteRow = True
            Exit Function
        End If
        If InStr(1, txt, "合计", vbTextCompare) > 0 And ws.Cells(rowIndex, 1).MergeArea.Columns.Count >= lastCol - 1 Then
            IsFooterOrNoteRow = True
            Exit Function
        End If
    End If
    On Error GoTo 0
    For c = 1 To lastCol
        If CellHasValue(ws.Cells(rowIndex, c)) Then nonEmpty = nonEmpty + 1
    Next c
    If nonEmpty = 0 Then IsFooterOrNoteRow = True
End Function

Private Function RowHasTableData(ByVal ws As Worksheet, ByVal rowIndex As Long, ByVal lastCol As Long) As Boolean
    Dim c As Long
    For c = 1 To lastCol
        If CellHasValue(ws.Cells(rowIndex, c)) Then
            RowHasTableData = True
            Exit Function
        End If
    Next c
End Function

Private Function RowHasDataBelow(ByVal ws As Worksheet, ByVal rowIndex As Long, ByVal lastCol As Long) As Boolean
    Dim r As Long
    For r = rowIndex + 1 To rowIndex + 5
        If r > ws.Rows.Count Then Exit For
        If IsFooterOrNoteRow(ws, r, lastCol) Then GoTo NextR
        If RowHasTableData(ws, r, lastCol) Then
            RowHasDataBelow = True
            Exit Function
        End If
NextR:
    Next r
End Function

Private Function RowLastCol(ByVal ws As Worksheet, ByVal rowIndex As Long) As Long
    RowLastCol = ws.Cells(rowIndex, ws.Columns.Count).End(xlToLeft).Column
    If RowLastCol < 1 Then RowLastCol = 1
End Function

Private Function CellHasValue(ByVal c As Range) As Boolean
    Dim v As Variant
    v = c.Value2
    If IsEmpty(v) Then Exit Function
    If Len(Trim$(CStr(v))) > 0 Then CellHasValue = True
End Function

Private Function CellFontBoldSafe(ByVal c As Range) As Boolean
    On Error Resume Next
    CellFontBoldSafe = c.Font.Bold
    If Err.Number <> 0 Then CellFontBoldSafe = False
    Err.Clear
    On Error GoTo 0
End Function

Private Function CellInteriorColorSafe(ByVal c As Range) As Long
    On Error Resume Next
    CellInteriorColorSafe = c.Interior.Color
    If Err.Number <> 0 Then CellInteriorColorSafe = 0
    Err.Clear
    On Error GoTo 0
End Function

Private Sub CopyTableRangePreserveAll(ByVal src As Range, ByVal dest As Range)
    Dim srcAddr As String
    Dim destAddr As String
    On Error GoTo CopyEH
    If src Is Nothing Then Err.Raise vbObjectError + 60, , "源区域为空，无法复制。"
    If dest Is Nothing Then Err.Raise vbObjectError + 61, , "目标单元格为空（可能合并结果已超过最大行数）。"
    srcAddr = src.Worksheet.Name & "!" & src.Address(False, False)
    destAddr = dest.Worksheet.Name & "!" & dest.Address(False, False)
    src.Copy Destination:=dest
    Application.CutCopyMode = False
    Exit Sub
CopyEH:
    Application.CutCopyMode = False
    If Len(srcAddr) = 0 Then
        On Error Resume Next
        If Not src Is Nothing Then srcAddr = src.Worksheet.Name & "!" & src.Address(False, False)
        On Error GoTo 0
    End If
    If Len(destAddr) = 0 Then
        On Error Resume Next
        If Not dest Is Nothing Then destAddr = dest.Worksheet.Name & "!" & dest.Address(False, False)
        On Error GoTo 0
    End If
    Err.Raise Err.Number, , "复制失败：" & srcAddr & " → " & destAddr & vbCrLf & Err.Description
End Sub

Private Sub CopyColumnWidths(ByVal wsFrom As Worksheet, ByVal wsTo As Worksheet, ByVal colStart As Long, ByVal colEnd As Long)
    Dim c As Long
    For c = colStart To colEnd
        wsTo.Columns(c).ColumnWidth = wsFrom.Columns(c).ColumnWidth
    Next c
End Sub

Private Function DescribeHeaderMismatch(ByVal wsStd As Worksheet, ByVal stdHdrRow As Long, ByVal stdLastCol As Long, _
    ByVal stdSheetName As String, ByVal wsOther As Worksheet, ByVal otherHdrRow As Long, ByVal otherLastCol As Long) As String
    Dim c As Long
    Dim a As String
    Dim b As String
    Dim lines As String
    Dim nDiff As Long
    Dim maxCol As Long
    Const MAX_DIFF As Long = 12
    
    If stdLastCol <> otherLastCol Then
        DescribeHeaderMismatch = "  列数：标准 " & stdLastCol & " 列 ≠ 当前 " & otherLastCol & " 列" & vbCrLf
        maxCol = stdLastCol
        If otherLastCol > maxCol Then maxCol = otherLastCol
        For c = 1 To maxCol
            a = ""
            b = ""
            If c <= stdLastCol Then a = CellHeaderText(wsStd.Cells(stdHdrRow, c))
            If c <= otherLastCol Then b = CellHeaderText(wsOther.Cells(otherHdrRow, c))
            If c > stdLastCol Then
                lines = lines & "  · 第 " & c & " 列：标准（无）≠ 当前「" & b & "」" & vbCrLf
            ElseIf c > otherLastCol Then
                lines = lines & "  · 第 " & c & " 列：标准「" & a & "」≠ 当前（无）" & vbCrLf
            ElseIf StrComp(a, b, vbBinaryCompare) <> 0 Then
                lines = lines & "  · 第 " & c & " 列：标准「" & a & "」≠ 当前「" & b & "」" & vbCrLf
            End If
        Next c
        DescribeHeaderMismatch = DescribeHeaderMismatch & lines
        Exit Function
    End If
    For c = 1 To stdLastCol
        a = CellHeaderText(wsStd.Cells(stdHdrRow, c))
        b = CellHeaderText(wsOther.Cells(otherHdrRow, c))
        If StrComp(a, b, vbBinaryCompare) <> 0 Then
            nDiff = nDiff + 1
            If nDiff <= MAX_DIFF Then
                lines = lines & "  · 第 " & c & " 列：标准「" & a & "」≠ 当前「" & b & "」" & vbCrLf
            End If
        End If
    Next c
    If nDiff > MAX_DIFF Then
        lines = lines & "  · … 另有 " & (nDiff - MAX_DIFF) & " 列不一致" & vbCrLf
    End If
    If nDiff > 0 Then
        DescribeHeaderMismatch = "  与标准表「" & stdSheetName & "」列名不一致：" & vbCrLf & lines
    End If
End Function

Private Function CellHeaderText(ByVal c As Range) As String
    Dim v As Variant
    On Error Resume Next
    v = c.Value2
    If Err.Number <> 0 Then
        Err.Clear
        CellHeaderText = NormalizeHeaderText(c.Text)
        Exit Function
    End If
    On Error GoTo 0
    If IsError(v) Then
        CellHeaderText = NormalizeHeaderText(c.Text)
    ElseIf IsArray(v) Then
        CellHeaderText = NormalizeHeaderText(c.Text)
    Else
        CellHeaderText = NormalizeHeaderText(CStr(v))
    End If
End Function

Private Sub SafeAutoFitColumns(ByVal ws As Worksheet)
    On Error Resume Next
    ws.Columns.AutoFit
    On Error GoTo 0
End Sub

Private Sub CleanupMergeOutput(ByVal wsOut As Worksheet)
    On Error Resume Next
    If Not wsOut Is Nothing Then
        Application.DisplayAlerts = False
        wsOut.Delete
        Application.DisplayAlerts = True
    End If
    On Error GoTo 0
End Sub

Private Function NormalizeHeaderText(ByVal s As String) As String
    NormalizeHeaderText = Trim$(Replace(Replace(s, vbCr, ""), vbLf, ""))
End Function

Private Sub DeleteWorksheetIfExists(ByVal sheetName As String)
    Dim ws As Worksheet
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets(sheetName)
    If Err.Number = 0 Then
        Application.DisplayAlerts = False
        ws.Delete
        Application.DisplayAlerts = True
    End If
    Err.Clear
    On Error GoTo 0
End Sub

Private Function UniqueSheetName(ByVal baseName As String) As String
    Dim tryName As String
    Dim suffix As Long
    tryName = SanitizeExcelSheetName(baseName)
    If Not SheetExists(tryName) Then
        UniqueSheetName = tryName
        Exit Function
    End If
    suffix = 2
    Do
        tryName = SanitizeExcelSheetName(Left$(baseName, 28) & "_" & CStr(suffix))
        If Not SheetExists(tryName) Then
            UniqueSheetName = tryName
            Exit Function
        End If
        suffix = suffix + 1
    Loop
End Function

Private Function SheetExists(ByVal sheetName As String) As Boolean
    On Error Resume Next
    SheetExists = Not ThisWorkbook.Worksheets(sheetName) Is Nothing
    On Error GoTo 0
End Function

' 删除：按 E 列数据库 Sheet 名拼 doc_key；无 E 时从 D 列去下载前缀。不要求本地必有该表
Private Function GetCheckedDeleteSheetNames() As Collection
    Dim result As New Collection
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim sn As String
    Set wsCfg = CfgWs()
    For r = LIST_START_ROW To LIST_END_ROW
        If Not IsRowChecked(wsCfg, r) Then GoTo NextR
        sn = ResolveUploadLogicalNameFromRow(wsCfg, r)
        If Len(sn) = 0 Then GoTo NextR
        If StrComp(sn, CFG_SHEET, vbTextCompare) = 0 Then
            Err.Raise vbObjectError + 33, , "不能删除「用户端」自身"
        End If
        result.Add sn
NextR:
    Next r
    Set GetCheckedDeleteSheetNames = result
End Function

' 下载：D 为本地表名，或 D=— 时用 E 列数据库 Sheet 名（默认下载 G 列/服务端最新版本）
Private Function GetCheckedDownloadSheetNames() As Collection
    Dim result As New Collection
    Dim wsCfg As Worksheet
    Dim r As Long
    Dim sn As String
    Set wsCfg = CfgWs()
    For r = LIST_START_ROW To LIST_END_ROW
        If Not IsRowChecked(wsCfg, r) Then GoTo NextR
        sn = ResolveDownloadSheetNameFromRow(wsCfg, r)
        If Len(sn) = 0 Then GoTo NextR
        If StrComp(sn, CFG_SHEET, vbTextCompare) = 0 Then
            Err.Raise vbObjectError + 33, , "不能下载「用户端」自身"
        End If
        result.Add sn
NextR:
    Next r
    Set GetCheckedDownloadSheetNames = result
End Function

Private Function ResolveLocalSheetNameFromRow(ByVal wsCfg As Worksheet, ByVal rowIndex As Long) As String
    Dim sn As String
    sn = CleanSheetName(CStr(wsCfg.Cells(rowIndex, COL_FILE_SHEET).Value))
    If Len(sn) = 0 Or sn = "—" Then Exit Function
    ResolveLocalSheetNameFromRow = sn
End Function

Private Function ResolveDownloadSheetNameFromRow(ByVal wsCfg As Worksheet, ByVal rowIndex As Long) As String
    Dim d As String
    Dim e As String
    d = CleanSheetName(CStr(wsCfg.Cells(rowIndex, COL_FILE_SHEET).Value))
    e = CleanSheetName(CStr(wsCfg.Cells(rowIndex, COL_DB_SHEET).Value))
    If Len(d) > 0 And d <> "—" Then
        ResolveDownloadSheetNameFromRow = d
        Exit Function
    End If
    If Len(e) > 0 And e <> "—" Then ResolveDownloadSheetNameFromRow = e
End Function

Private Function RequireBaseDocKey() As String
    RequireBaseDocKey = GetDocKeyFromSheet()
    If Len(RequireBaseDocKey) = 0 Then RequireBaseDocKey = PromptDocKey(False)
    If Len(RequireBaseDocKey) = 0 Then Err.Raise vbObjectError + 31, , "请先在「用户端」D2 填写主 docKey"
End Function

Private Function DownloadSheetDisplayName(ByVal sheetName As String, ByVal versionNo As Long) As String
    Dim prefix As String
    Dim n As String
    If versionNo > 0 Then
        prefix = "下载版本v" & CStr(versionNo) & "_"
    Else
        prefix = DL_SHEET_PREFIX
    End If
    n = prefix & Trim$(sheetName)
    If Len(n) > 31 Then n = prefix & Left$(Trim$(sheetName), 31 - Len(prefix))
    DownloadSheetDisplayName = SanitizeExcelSheetName(n)
End Function

Private Function SanitizeExcelSheetName(ByVal name As String) As String
    Dim i As Long
    Dim ch As String * 1
    Dim o As String
    For i = 1 To Len(name)
        ch = Mid$(name, i, 1)
        Select Case ch
            Case "\", "/", ":", "*", "?", "[", "]"
            Case Else: o = o & ch
        End Select
    Next i
    If Len(o) = 0 Then o = "Sheet1"
    SanitizeExcelSheetName = o
End Function

Private Function RenameDownloadedSheetWs(ByVal ws As Worksheet, ByVal sourceSheetName As String, ByVal versionNo As Long) As String
    Dim baseName As String
    Dim tryName As String
    Dim suffix As Long
    baseName = DownloadSheetDisplayName(sourceSheetName, versionNo)
    tryName = baseName
    suffix = 2
    Do
        On Error Resume Next
        ws.Name = tryName
        If Err.Number = 0 Then
            RenameDownloadedSheetWs = tryName
            Exit Function
        End If
        Err.Clear
        tryName = Left$(baseName, 28) & "_" & CStr(suffix)
        suffix = suffix + 1
    Loop
    On Error GoTo 0
    RenameDownloadedSheetWs = ws.Name
End Function

Private Function CleanSheetName(ByVal s As String) As String
    s = Trim$(s)
    s = Replace(s, ChrW(160), "")
    s = Replace(s, ChrW(12288), "")
    CleanSheetName = Trim$(s)
End Function

Private Function BuildSheetDocKey(ByVal baseKey As String, ByVal sheetName As String) As String
    ' 库中 doc_key 保留原始 Sheet 名（仅 URL 传输时 UTF-8 编码）
    BuildSheetDocKey = CleanSheetName(baseKey) & DOCKEY_SEP & CleanSheetName(sheetName)
End Function

Private Function SanitizeSheetKey(ByVal sheetName As String) As String
    SanitizeSheetKey = SanitizeFileName(Replace(Replace(Trim$(sheetName), " ", "_"), ".", "_"))
End Function

' 仅含单个 Sheet 的新工作簿副本（标准 xlsx；Copy 后无 VBA，不可用 .xlsm 扩展名）
Private Function ExportSheetSnapshot(ByVal sheetName As String) As String
    Dim ws As Worksheet
    Dim wbTemp As Workbook
    Dim tmp As String
    Dim prevScreen As Boolean
    Dim prevEvents As Boolean
    
    Set ws = ThisWorkbook.Worksheets(sheetName)
    prevScreen = Application.ScreenUpdating
    prevEvents = Application.EnableEvents
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    
    ws.Copy
    On Error GoTo CopyFail
    Set wbTemp = ActiveWorkbook
    If wbTemp Is Nothing Then GoTo CopyFail
    tmp = TempFolder() & "excel_app_sheet_" & SanitizeSheetKey(sheetName) & "_" & Format(Now, "yyyymmdd_hhnnss") & ".xlsx"
    Application.DisplayAlerts = False
    wbTemp.SaveAs Filename:=tmp, FileFormat:=xlOpenXMLWorkbook, CreateBackup:=False
    wbTemp.Close SaveChanges:=False
    Application.DisplayAlerts = True
    Application.ScreenUpdating = prevScreen
    Application.EnableEvents = prevEvents
    ExportSheetSnapshot = tmp
    Exit Function
CopyFail:
    Application.ScreenUpdating = prevScreen
    Application.EnableEvents = prevEvents
    Err.Raise vbObjectError + 34, , "无法复制 Sheet「" & sheetName & "」为临时工作簿"
End Function

' 库中可能是旧版「xlsx 内容 + .xlsm 扩展名」，用 .xlsx 路径打开
Private Function OpenSnapshotWorkbook(ByVal downloadedPath As String) As Workbook
    Dim openPath As String
    openPath = downloadedPath
    If LCase$(Right$(downloadedPath, 5)) = ".xlsm" Then
        openPath = Left$(downloadedPath, Len(downloadedPath) - 5) & ".xlsx"
        If Dir$(openPath) <> "" Then Kill openPath
        FileCopy downloadedPath, openPath
    End If
    Set OpenSnapshotWorkbook = Workbooks.Open(openPath, ReadOnly:=True, UpdateLinks:=0)
End Function

Private Function ExportWorkbookSnapshot() As String
    Dim ext As String
    Dim tmp As String
    ext = LCase$(Mid$(ThisWorkbook.Name, InStrRev(ThisWorkbook.Name, ".")))
    If ext <> ".xlsm" And ext <> ".xlsx" And ext <> ".xls" Then ext = ".xlsm"
    tmp = TempFolder() & "excel_app_up_" & Format(Now, "yyyymmdd_hhnnss") & ext
    Application.DisplayAlerts = False
    ThisWorkbook.SaveCopyAs tmp
    Application.DisplayAlerts = True
    ExportWorkbookSnapshot = tmp
End Function

Private Function TempFolder() As String
    Dim p As String
    p = Environ$("TEMP")
    If Right$(p, 1) <> "\" Then p = p & "\"
    TempFolder = p
End Function

Private Function FileNameFromPath(ByVal path As String) As String
    Dim p As Long
    p = InStrRev(path, "\")
    If p > 0 Then
        FileNameFromPath = Mid$(path, p + 1)
    Else
        FileNameFromPath = path
    End If
End Function

Private Function SanitizeFileName(ByVal s As String) As String
    Dim i As Long
    Dim ch As String * 1
    Dim o As String
    For i = 1 To Len(s)
        ch = Mid$(s, i, 1)
        Select Case ch
            Case "\", "/", ":", "*", "?", """", "<", ">", "|"
            Case Else: o = o & ch
        End Select
    Next i
    If Len(o) = 0 Then o = "download"
    SanitizeFileName = o
End Function

Private Sub SafeKill(ByVal path As String)
    On Error Resume Next
    If Len(Dir$(path)) > 0 Then Kill path
    On Error GoTo 0
End Sub

Private Function FormatBytes(ByVal n As Long) As String
    If n < 0 Then n = 0
    If n < 1024 Then
        FormatBytes = CStr(n) & " B"
    ElseIf n < 1048576 Then
        FormatBytes = Format(n / 1024, "0.0") & " KB"
    Else
        FormatBytes = Format(n / 1048576, "0.00") & " MB"
    End If
End Function

' ===================== HTTP 二进制 =====================

Private Function HttpSendBinary(ByVal method As String, ByVal url As String, ByRef body() As Byte, ByVal fileName As String) As String
    Dim http As Object
    Set http = CreateObject("WinHttp.WinHttpRequest.5.1")
    http.Open method, url, False
    http.SetRequestHeader "Accept", "application/json; charset=utf-8"
    http.SetRequestHeader "Content-Type", "application/octet-stream"
    If Len(fileName) > 0 Then http.SetRequestHeader "X-File-Name", fileName
    http.Send body
    If http.Status < 200 Or http.Status >= 300 Then
        Err.Raise vbObjectError + 11, , "HTTP " & http.Status & " " & http.StatusText & vbCrLf & Left$(Utf8BytesToStr(http.ResponseBody), 1200)
    End If
    HttpSendBinary = Utf8BytesToStr(http.ResponseBody)
End Function

Private Sub HttpDownloadBinaryToFile(ByVal url As String, ByVal savePath As String)
    Dim http As Object
    Dim stm As Object
    Dim body As Variant
    Set http = CreateObject("WinHttp.WinHttpRequest.5.1")
    http.Open "GET", url, False
    http.SetRequestHeader "Accept", "application/octet-stream"
    http.Send
    If http.Status < 200 Or http.Status >= 300 Then
        Err.Raise vbObjectError + 12, , "下载失败 HTTP " & http.Status & vbCrLf & Left$(Utf8BytesToStr(http.ResponseBody), 800)
    End If
    body = http.ResponseBody
    ValidateDownloadBytes body
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.Write body
    stm.SaveToFile savePath, 2
    stm.Close
End Sub

' xlsx/xlsm 为 ZIP，文件头须为 PK
Private Sub ValidateDownloadBytes(ByVal bytes As Variant)
    Dim b() As Byte
    Dim head As String
    b = bytes
    If UBound(b) < LBound(b) + 1 Then
        Err.Raise vbObjectError + 37, , "下载内容为空"
    End If
    If b(LBound(b)) = 123 Or b(LBound(b)) = 239 Then
        head = Left$(Utf8BytesToStr(bytes), 600)
        Err.Raise vbObjectError + 38, , "下载到的不是 Excel 文件（可能是服务端错误 JSON）:" & vbCrLf & head
    End If
    If Not (b(LBound(b)) = 80 And b(LBound(b) + 1) = 75) Then
        Err.Raise vbObjectError + 39, , "下载文件格式无效（缺少 ZIP/PK 头）。请重启 poi-service 后重新上传再下载。"
    End If
End Sub

Private Function HttpGetUtf8(ByVal url As String) As String
    Dim http As Object
    Set http = CreateObject("WinHttp.WinHttpRequest.5.1")
    http.Open "GET", url, False
    http.SetRequestHeader "Accept", "application/json; charset=utf-8"
    http.Send
    If http.Status < 200 Or http.Status >= 300 Then
        Err.Raise vbObjectError + 13, , "HTTP " & http.Status & vbCrLf & Left$(Utf8BytesToStr(http.ResponseBody), 800)
    End If
    HttpGetUtf8 = Utf8BytesToStr(http.ResponseBody)
End Function

Private Function HttpDeleteUtf8(ByVal url As String) As String
    Dim http As Object
    Set http = CreateObject("WinHttp.WinHttpRequest.5.1")
    http.Open "DELETE", url, False
    http.SetRequestHeader "Accept", "application/json; charset=utf-8"
    http.Send
    If http.Status < 200 Or http.Status >= 300 Then
        Err.Raise vbObjectError + 14, , "HTTP " & http.Status & vbCrLf & Left$(Utf8BytesToStr(http.ResponseBody), 800)
    End If
    HttpDeleteUtf8 = Utf8BytesToStr(http.ResponseBody)
End Function

Private Function ReadFileBytes(ByVal path As String) As Byte()
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.LoadFromFile path
    ReadFileBytes = stm.Read
    stm.Close
End Function

Private Function Utf8BytesToStr(ByVal bytes As Variant) As String
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.Write bytes
    stm.Position = 0
    stm.Type = 2
    stm.Charset = "utf-8"
    Utf8BytesToStr = stm.ReadText
    stm.Close
End Function

' docKey 走 query 参数，避免中文路径出现 ?demo_workbook__业务数据A
Private Function ApiUrlDocKey(ByVal actionPath As String, ByVal docKey As String) As String
    ApiUrlDocKey = ApiBase() & actionPath & "?docKey=" & UrlEncodeUtf8(docKey)
End Function

Private Function StrToUtf8Bytes(ByVal s As String) As Byte()
    Dim stm As Object
    Dim raw() As Byte
    Dim out() As Byte
    Dim i As Long
    Dim off As Long
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 2
    stm.Charset = "utf-8"
    stm.Open
    stm.WriteText s
    stm.Position = 0
    stm.Type = 1
    raw = stm.Read
    stm.Close
    ' 去掉 UTF-8 BOM，避免 docKey 前多出 ? 等字符
    off = 0
    If UBound(raw) >= 2 Then
        If raw(0) = 239 And raw(1) = 187 And raw(2) = 191 Then
            off = 3
        End If
    End If
    If off > 0 Then
        ReDim out(0 To UBound(raw) - off)
        For i = 0 To UBound(raw) - off
            out(i) = raw(i + off)
        Next i
        StrToUtf8Bytes = out
    Else
        StrToUtf8Bytes = raw
    End If
End Function

Private Function UrlEncodeUtf8(ByVal s As String) As String
    Dim bytes() As Byte
    Dim i As Long
    Dim b As Long
    Dim out As String
    bytes = StrToUtf8Bytes(s)
    For i = LBound(bytes) To UBound(bytes)
        b = bytes(i)
        If (b >= 48 And b <= 57) Or (b >= 65 And b <= 90) Or (b >= 97 And b <= 122) _
            Or b = 45 Or b = 95 Or b = 46 Or b = 126 Then
            out = out & Chr$(b)
        Else
            out = out & "%" & Right$("0" & Hex(b), 2)
        End If
    Next i
    UrlEncodeUtf8 = out
End Function

Private Function QueryString(ByVal key As String, ByVal val As String, Optional ByVal andPrefix As Boolean = False) As String
    If Len(val) = 0 Then
        QueryString = ""
        Exit Function
    End If
    QueryString = IIf(andPrefix, "&", "?") & key & "=" & UrlQueryValue(val)
End Function

Private Function UrlQueryValue(ByVal s As String) As String
    UrlQueryValue = UrlEncodeUtf8(s)
End Function

' ===================== JSON（轻量） =====================

Private Sub ParseApiJson(ByVal json As String)
    Dim code As Long
    Dim msg As String
    code = ExtractJsonNumber(json, "code")
    msg = ExtractJsonString(json, "message")
    If Len(msg) = 0 Then msg = "OK"
    If code <> 200 And code <> 0 Then
        Err.Raise vbObjectError + 20, , msg
    End If
End Sub

Private Function ExtractJsonString(ByVal json As String, ByVal key As String) As String
    Dim marker As String
    Dim p As Long
    Dim q1 As Long
    Dim q2 As Long
    marker = """" & key & """:"""
    p = InStr(1, json, marker, vbBinaryCompare)
    If p = 0 Then Exit Function
    q1 = p + Len(marker)
    q2 = q1
    Do While q2 <= Len(json)
        q2 = InStr(q2, json, """")
        If q2 = 0 Then Exit Function
        If Mid$(json, q2 - 1, 1) <> "\" Then
            ExtractJsonString = Mid$(json, q1, q2 - q1)
            ExtractJsonString = Replace(Replace(ExtractJsonString, "\n", vbLf), "\""", """")
            Exit Function
        End If
        q2 = q2 + 1
    Loop
End Function

Private Function ExtractJsonNumber(ByVal json As String, ByVal key As String) As String
    Dim marker As String
    Dim p As Long
    Dim i As Long
    Dim ch As String * 1
    Dim sb As String
    marker = """" & key & """:"
    p = InStr(1, json, marker, vbBinaryCompare)
    If p = 0 Then Exit Function
    p = p + Len(marker)
    For i = p To Len(json)
        ch = Mid$(json, i, 1)
        If ch Like "[0-9.-]" Then
            sb = sb & ch
        ElseIf Len(sb) > 0 Then
            Exit For
        End If
    Next i
    ExtractJsonNumber = sb
End Function
