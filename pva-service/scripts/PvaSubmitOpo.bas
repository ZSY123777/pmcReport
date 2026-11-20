Attribute VB_Name = "PvaSubmit"

Option Explicit



Public Const PVA_MACRO_VERSION As String = "submit-opo-v16"



Private Const CFG_SHEET As String = "_PVA"

Private Const DATA_SHEET As String = "PVA_Opo"

Private Const PROJECT_LIST_SHEET As String = "项目清单"

Private Const DB_FIELD_ROW As Long = 2

Private Const DATA_START_ROW As Long = 4



#If VBA7 Then

    Private Declare PtrSafe Function InternetOpenA Lib "wininet.dll" (ByVal agent As String, ByVal accessType As Long, ByVal proxy As String, ByVal proxyBypass As String, ByVal flags As Long) As LongPtr

    Private Declare PtrSafe Function InternetConnectA Lib "wininet.dll" (ByVal hInternet As LongPtr, ByVal server As String, ByVal port As Integer, ByVal user As String, ByVal password As String, ByVal service As Long, ByVal flags As Long, ByVal context As LongPtr) As LongPtr

    Private Declare PtrSafe Function HttpOpenRequestA Lib "wininet.dll" (ByVal hConnect As LongPtr, ByVal verb As String, ByVal objectName As String, ByVal version As String, ByVal referrer As String, ByVal acceptTypes As LongPtr, ByVal flags As Long, ByVal context As LongPtr) As LongPtr

    Private Declare PtrSafe Function HttpSendRequestA Lib "wininet.dll" (ByVal hRequest As LongPtr, ByVal headers As String, ByVal headersLen As Long, ByVal optionalData As LongPtr, ByVal optionalLen As Long) As Long

    Private Declare PtrSafe Function HttpSendRequestExA Lib "wininet.dll" (ByVal hRequest As LongPtr, ByVal lpBuffersIn As LongPtr, ByVal lpBuffersOut As LongPtr, ByVal dwFlags As Long, ByVal dwContext As LongPtr) As Long

    Private Declare PtrSafe Function HttpEndRequestA Lib "wininet.dll" (ByVal hRequest As LongPtr, ByVal lpBuffersOut As LongPtr, ByVal dwFlags As Long, ByVal dwContext As LongPtr) As Long

    Private Declare PtrSafe Function InternetWriteFile Lib "wininet.dll" (ByVal hFile As LongPtr, ByVal lpBuffer As LongPtr, ByVal dwNumberOfBytesToWrite As Long, lpdwNumberOfBytesWritten As Long) As Long

    Private Declare PtrSafe Function HttpAddRequestHeadersA Lib "wininet.dll" (ByVal hRequest As LongPtr, ByVal lpszHeaders As String, ByVal dwModifiers As Long, ByVal dwHeadersLength As Long) As Long

    Private Declare PtrSafe Function InternetReadFile Lib "wininet.dll" (ByVal hFile As LongPtr, ByVal buffer As LongPtr, ByVal bytesToRead As Long, bytesRead As Long) As Long

    Private Declare PtrSafe Function InternetCloseHandle Lib "wininet.dll" (ByVal hInet As LongPtr) As Long

    Private Declare PtrSafe Function InternetSetOptionA Lib "wininet.dll" (ByVal hInternet As LongPtr, ByVal dwOption As Long, lpBuffer As Any, ByVal dwBufferLength As Long) As Long

    Private Declare PtrSafe Function GetLastError Lib "kernel32" () As Long

#Else

    Private Declare Function InternetOpenA Lib "wininet.dll" (ByVal agent As String, ByVal accessType As Long, ByVal proxy As String, ByVal proxyBypass As String, ByVal flags As Long) As Long

    Private Declare Function InternetConnectA Lib "wininet.dll" (ByVal hInternet As Long, ByVal server As String, ByVal port As Integer, ByVal user As String, ByVal password As String, ByVal service As Long, ByVal flags As Long, ByVal context As Long) As Long

    Private Declare Function HttpOpenRequestA Lib "wininet.dll" (ByVal hConnect As Long, ByVal verb As String, ByVal objectName As String, ByVal version As String, ByVal referrer As String, ByVal acceptTypes As Long, ByVal flags As Long, ByVal context As Long) As Long

    Private Declare Function HttpSendRequestA Lib "wininet.dll" (ByVal hRequest As Long, ByVal headers As String, ByVal headersLen As Long, ByVal optionalData As Long, ByVal optionalLen As Long) As Long

    Private Declare Function HttpSendRequestExA Lib "wininet.dll" (ByVal hRequest As Long, ByVal lpBuffersIn As Long, ByVal lpBuffersOut As Long, ByVal dwFlags As Long, ByVal dwContext As Long) As Long

    Private Declare Function HttpEndRequestA Lib "wininet.dll" (ByVal hRequest As Long, ByVal lpBuffersOut As Long, ByVal dwFlags As Long, ByVal dwContext As Long) As Long

    Private Declare Function InternetWriteFile Lib "wininet.dll" (ByVal hFile As Long, ByVal lpBuffer As Long, ByVal dwNumberOfBytesToWrite As Long, lpdwNumberOfBytesWritten As Long) As Long

    Private Declare Function HttpAddRequestHeadersA Lib "wininet.dll" (ByVal hRequest As Long, ByVal lpszHeaders As String, ByVal dwModifiers As Long, ByVal dwHeadersLength As Long) As Long

    Private Declare Function InternetReadFile Lib "wininet.dll" (ByVal hFile As Long, ByVal buffer As Long, ByVal bytesToRead As Long, bytesRead As Long) As Long

    Private Declare Function InternetCloseHandle Lib "wininet.dll" (ByVal hInet As Long) As Long

    Private Declare Function InternetSetOptionA Lib "wininet.dll" (ByVal hInternet As Long, ByVal dwOption As Long, lpBuffer As Any, ByVal dwBufferLength As Long) As Long

    Private Declare Function GetLastError Lib "kernel32" () As Long

#End If



Private Const INTERNET_OPEN_TYPE_PRECONFIG As Long = 0

Private Const INTERNET_OPEN_TYPE_DIRECT As Long = 1

Private Const INTERNET_SERVICE_HTTP As Long = 3

Private Const INTERNET_FLAG_RELOAD As Long = &H80000000

Private Const INTERNET_FLAG_NO_CACHE_WRITE As Long = &H8000000

Private Const INTERNET_FLAG_SECURE As Long = &H800000

Private Const INTERNET_OPTION_CONNECT_TIMEOUT As Long = 2

Private Const INTERNET_OPTION_SEND_TIMEOUT As Long = 5

Private Const INTERNET_OPTION_RECEIVE_TIMEOUT As Long = 6

Private Const PVA_HTTP_TIMEOUT_MS As Long = 180000

Private Const HTTP_ADDREQ_TYPE_ADD As Long = &H20000000

Private Const HTTP_BODY_EX_THRESHOLD As Long = 16000

Private Const HTTP_BATCH_MAX_CHARS As Long = 12000



#If Win64 Then

Private Const INTERNET_BUFFERS_SIZE As Long = 48

Private Type INTERNET_BUFFERS

    dwStructSize As Long

    padding0 As Long

    lpcszHeader As LongPtr

    dwHeadersLength As Long

    dwHeadersTotal As Long

    lpvBuffer As LongPtr

    dwBufferLength As Long

    dwBufferTotal As Long

    dwOffsetLow As Long

    dwOffsetHigh As Long

End Type

#ElseIf VBA7 Then

Private Const INTERNET_BUFFERS_SIZE As Long = 40

Private Type INTERNET_BUFFERS

    dwStructSize As Long

    lpcszHeader As LongPtr

    dwHeadersLength As Long

    dwHeadersTotal As Long

    lpvBuffer As LongPtr

    dwBufferLength As Long

    dwBufferTotal As Long

    dwOffsetLow As Long

    dwOffsetHigh As Long

End Type

#Else

Private Const INTERNET_BUFFERS_SIZE As Long = 40

Private Type INTERNET_BUFFERS

    dwStructSize As Long

    lpcszHeader As Long

    dwHeadersLength As Long

    dwHeadersTotal As Long

    lpvBuffer As Long

    dwBufferLength As Long

    dwBufferTotal As Long

    dwOffsetLow As Long

    dwOffsetHigh As Long

End Type

#End If



Private Const CFG_ROW As Long = 1

Private Const CFG_COL_API As Long = 26

Private Const CFG_COL_MC As Long = 27

Private Const CFG_COL_VER As Long = 28

Private Const CFG_COL_EDIT As Long = 29

Private Const CFG_COL_PL_EDIT As Long = 31

Private Const CFG_COL_MAP_START As Long = 32

Private Const CFG_COL_LAST_ROW As Long = 42

Private Const CFG_COL_ORIG_START As Long = 42

Private Const CFG_COL_ORIG_FULL_START As Long = 52

Private Const CFG_PVA_COL_MAP_ROW As Long = 6

Private Const CFG_PVA_LAST_ROW As Long = 16

Private Const CFG_PVA_MAX_COL_ROW As Long = 17

Private Const CFG_PVA_MSG_NEW_ROW As Long = 19

Private Const CFG_PVA_MSG_SOURCE As Long = 20

Private Const CFG_PVA_FROZEN_COLS_ROW As Long = 21

Private Const CFG_PVA_ORIG_FULL_ROW As Long = 18

Private Const CFG_PVA_ORIG_START_ROW As Long = 22

Private Const CFG_PVA_ORIG_SHEET_ROW As Long = 24

Private Const CFG_PVA_EXPORTED_ROWS As Long = 23

Private Const CFG_PVA_FV_AUTH_TOKEN_ROW As Long = 25

Private Const FV_AUTH_HEADER As String = "X-Budget-Fv-Auth"

Private Const VALIDATE_TAIL_ROWS As Long = 30

Private Const JSON_BODY_BATCHED As String = "BATCHED"

' 相对快照比对：黄列字段下标（库存 3~9；OPO 在 regen 里改为 4~7）

Private Const SUBMIT_YELLOW_IDX_FIRST As Long = 4

Private Const SUBMIT_YELLOW_IDX_LAST As Long = 7



Private colIndexCache(0 To 9) As Long

Private colIndexCacheReady As Boolean

Private cachedOrigStartCol As Long

Private cachedOrigFullStartCol As Long

Private cachedPlOrigStartCol As Long

Private cachedPlHeaderRow As Long

Private cachedPlKeyCol As Long

Private cachedOrigSnapSheet As String

Private cachedOrigSnapSheetReady As Boolean

Private cachedLastDataRow As Long

Private cachedLastDataRowReady As Boolean

Private cachedDataWs As Worksheet

Private cachedSnapWs As Worksheet



Public Function PvaDebugValidateResult() As String

    ResetSubmitCache

    PvaDebugValidateResult = ValidateBeforeSubmit(False)

End Function



Public Function PvaDebugBuildJsonLen() As Long

    ResetSubmitCache

    On Error GoTo Fail

    PvaDebugBuildJsonLen = Len(BuildInventoryJson())

    Exit Function

Fail:

    PvaDebugBuildJsonLen = -Err.Number

End Function



Public Function PvaDebugCfgSnapshot() As String

    ResetSubmitCache

    EnsureColIndexCache

    PvaDebugCfgSnapshot = "twb=" & ThisWorkbook.Name & ";awb=" & ActiveWorkbook.Name & ";api=" & DataCell(CFG_ROW, CFG_COL_API) & ";mc=" & DataCell(CFG_ROW, CFG_COL_MC) & ";matCol=" & CStr(colIndexCache(1)) & ";lastRow=" & DataCell(CFG_ROW, CFG_COL_LAST_ROW)

End Function



Public Function PvaDebugSubmitResult() As String

    ResetSubmitCache

    PvaDebugSubmitResult = ExecuteSubmit(False)

End Function



Public Sub PvaSubmitInventory()

    ResetSubmitCache

    ShowSubmitResult ExecuteSubmit(False)

End Sub



Public Sub PvaSubmitInventoryAll()

    ResetSubmitCache

    ShowSubmitResult ExecuteSubmit(True)

End Sub



Private Sub ShowSubmitResult(ByVal result As String)

    If Len(result) = 0 Then Exit Sub

    If Left$(result, 7) = "ERROR: " Then

        Dim errMsg As String

        errMsg = Mid$(result, 8)

        If IsProjectListValidationMsg(errMsg) Then

            MsgBox errMsg, vbCritical + vbOKOnly, ProjectListValidationTitle()

        Else

            MsgBox errMsg, vbCritical + vbOKOnly, "PVA Submit"

        End If

    ElseIf Left$(result, 5) = "WARN:" Then

        MsgBox Mid$(result, 6), vbExclamation, "PVA Submit"

    ElseIf Left$(result, 6) = "INFOA:" Then

        MsgBox Mid$(result, 7), vbInformation, "PVA Submit All"

    ElseIf Left$(result, 6) = "INFO: " Then

        MsgBox Mid$(result, 7), vbInformation, "PVA Submit"

    Else

        MsgBox result, vbInformation, "PVA Submit"

    End If

End Sub



Private Function ExecuteSubmit(ByVal markAll As Boolean) As String

    Dim stepName As String

    Dim calcMode As XlCalculation

    Dim apiBase As String

    Dim mc As String

    Dim versionNo As String

    Dim canEdit As String

    Dim url As String

    Dim out As String

    Dim validateErr As String

    Dim jsonBody As String

    Dim batchErr As String

    Dim importUrl As String

    Dim markUrl As String

    Dim plOut As String

    Dim plErr As String

    Dim plBody As String

    Dim plSyncedEarly As Boolean

    Dim markHad As Boolean

    Dim markUpd As Long

    Dim hadInvChanges As Boolean

    Dim invUpdated As Long

    Dim invBatchErr As String

    Dim plHint As String

    Dim apiErr As String

    Dim hint As String



    stepName = "read-config"

    Application.ScreenUpdating = False

    Application.EnableEvents = False

    calcMode = Application.Calculation

    Application.Calculation = xlCalculationManual

    Application.StatusBar = "PVA: preparing submit..."

    ResetSubmitCache

    On Error GoTo Fail



    apiBase = NormalizeApiBase(ConfigVal(CFG_COL_API))

    mc = ConfigVal(CFG_COL_MC)

    versionNo = ConfigVal(CFG_COL_VER)

    canEdit = UCase$(Trim$(ConfigVal(CFG_COL_EDIT)))



    If Len(apiBase) = 0 Or Len(mc) = 0 Or Len(versionNo) = 0 Then

        ExecuteSubmit = "WARN:Missing API config. Please re-export from OPO maintenance page."

        GoTo CleanUp

    End If

    If canEdit = "N" Then

        ExecuteSubmit = "WARN:Account [" & mc & "] is view-only. Re-export with your MC account to submit."

        GoTo CleanUp

    End If



    stepName = "confirm"

    plSyncedEarly = False

    plOut = ""

    plBody = "[]"



    stepName = "validate"

    Application.StatusBar = "PVA " & PVA_MACRO_VERSION & ": quick validate..."

    validateErr = ValidateBeforeSubmit(markAll)

    If Len(validateErr) > 0 Then

        If ShowProjectListValidationMsg(validateErr) Then

            ExecuteSubmit = ""

        Else

            ExecuteSubmit = "ERROR: " & validateErr

        End If

        GoTo CleanUp

    End If



    If markAll Then

        importUrl = apiBase & "/opo-export/import-json?versionNo=" & UrlEncodeUtf8(versionNo) & "&mc=" & UrlEncodeUtf8(mc)

        markUrl = apiBase & "/opo-export/mark-all?versionNo=" & UrlEncodeUtf8(versionNo) & "&mc=" & UrlEncodeUtf8(mc)

        stepName = "mark-all-import"

        Application.StatusBar = "PVA: scan and batch submit..."

        batchErr = PostInventoryJsonBatched(importUrl, markHad, markUpd)

        If Len(batchErr) > 0 And batchErr <> "EMPTY" Then

            If TryAbortSubmitOnProjectListErr(batchErr) Then

                ExecuteSubmit = ""

            Else

                ExecuteSubmit = "ERROR: Submit failed:" & vbCrLf & batchErr

            End If

            GoTo CleanUp

        End If

        stepName = "mark-all-flags"

        Application.StatusBar = "PVA: marking all rows submitted..."

        out = HttpPutUtf8(markUrl, "")

    Else

        stepName = "build-json"

        plBody = "[]"

        If UCase$(Trim$(ConfigVal(CFG_COL_PL_EDIT))) = "Y" Then

            plBody = BuildProjectListJson()

        End If

        importUrl = apiBase & "/opo-export/import-json?versionNo=" & UrlEncodeUtf8(versionNo) & "&mc=" & UrlEncodeUtf8(mc)

        Application.StatusBar = "PVA: scan changed rows..."

        invBatchErr = PostInventoryJsonBatched(importUrl, hadInvChanges, invUpdated)

        If invBatchErr = "EMPTY" And plBody = "[]" Then

            If UCase$(Trim$(ConfigVal(CFG_COL_PL_EDIT))) = "Y" Then

                plHint = DiagnoseProjectListPayload()

                ExecuteSubmit = "WARN:No changed cells to submit." & vbCrLf & "Edit yellow columns on sheet, then submit." & vbCrLf & plHint

            Else

                ExecuteSubmit = "WARN:No inventory changes to submit. Project list is read-only for your account."

            End If

            GoTo CleanUp

        End If

        If Len(invBatchErr) > 0 And invBatchErr <> "EMPTY" Then

            If TryAbortSubmitOnProjectListErr(invBatchErr) Then

                ExecuteSubmit = ""

            Else

                ExecuteSubmit = "ERROR: Submit failed:" & vbCrLf & invBatchErr

            End If

            GoTo CleanUp

        End If

        If hadInvChanges Then

            jsonBody = JSON_BODY_BATCHED

        Else

            jsonBody = "[]"

        End If

        out = "{""code"":200,""data"":{""updated"":" & CStr(invUpdated) & "}}"



        If UCase$(Trim$(ConfigVal(CFG_COL_PL_EDIT))) = "Y" And plBody <> "[]" Then

            stepName = "project-list"

            Application.StatusBar = "PVA: syncing project list sheet..."

            plOut = PostProjectListChangesWithBody(apiBase, mc, plBody)

            plSyncedEarly = True

            If Left$(plOut, 6) = "ERROR:" Then

                ExecuteSubmit = "ERROR: Project list sync failed:" & vbCrLf & Mid$(plOut, 7)

                GoTo CleanUp

            End If

            plErr = ValidateProjectListApiResponse(plOut)

            If Len(plErr) > 0 Then

                ExecuteSubmit = "ERROR: " & plErr

                GoTo CleanUp

            End If

        End If

    End If



    If Left$(out, 6) = "ERROR:" Then

        If Not markAll And plSyncedEarly Then

            ExecuteSubmit = "ERROR: Inventory submit failed (project list was saved):" & vbCrLf & Mid$(out, 7) & vbCrLf & vbCrLf & FormatProjectListSummary(plOut) & vbCrLf & "Tip: re-export submit-v65+ xlsm if you only edited project list."

        Else

            ExecuteSubmit = "ERROR: Submit failed:" & vbCrLf & Mid$(out, 7)

        End If

        GoTo CleanUp

    End If



    If Not markAll Then

        apiErr = ""

    Else

        apiErr = ValidateApiResponse(out, markAll)

    End If

    If Len(apiErr) > 0 Then

        If Not markAll And plSyncedEarly Then

            ExecuteSubmit = "ERROR: Inventory submit failed (project list was saved):" & vbCrLf & apiErr & vbCrLf & vbCrLf & FormatProjectListSummary(plOut) & vbCrLf & "Tip: re-export submit-v65+ xlsm if you only edited project list."

        Else

            ExecuteSubmit = "ERROR: " & apiErr

        End If

        GoTo CleanUp

    End If



    If Not markAll And Not plSyncedEarly Then

        stepName = "project-list"

        If UCase$(Trim$(ConfigVal(CFG_COL_PL_EDIT))) = "Y" Then

            Application.StatusBar = "PVA: syncing project list sheet..."

            plOut = PostProjectListChanges(apiBase, mc)

        Else

            plOut = ""

        End If

        If Left$(plOut, 6) = "ERROR:" Then

            ExecuteSubmit = "ERROR: Project list sync failed:" & vbCrLf & Mid$(plOut, 7)

            GoTo CleanUp

        End If

        plErr = ValidateProjectListApiResponse(plOut)

        If Len(plErr) > 0 Then

            ExecuteSubmit = "ERROR: " & plErr

            GoTo CleanUp

        End If

    End If



    If markAll Then

        RefreshSubmittedOrigins

        RefreshProjectListOrigins

        ExecuteSubmit = "INFOA:" & FormatMarkAllSummary(out, markUpd) & FormatProjectListSummary(plOut)

    Else

        RefreshSubmittedOrigins

        RefreshProjectListOrigins

        ExecuteSubmit = "INFO: " & FormatSubmitSummary(out) & FormatProjectListSummary(plOut) & FormatProjectListNoSaveHint(plOut, plBody)

    End If

    GoTo CleanUp



Fail:

    hint = "Submit error at [" & stepName & "] " & Err.Number & ": " & Err.Description

    hint = hint & vbCrLf & vbCrLf & "If blocked by company policy, use the blue link on row 1 or web import."

    ExecuteSubmit = "ERROR: " & hint

    GoTo CleanUp



CleanUp:

    Application.StatusBar = False

    Application.Calculation = calcMode

    Application.EnableEvents = True

    Application.ScreenUpdating = True

End Function



Private Function ConfigVal(ByVal colIdx As Long) As String

    Select Case colIdx

        Case CFG_COL_API: ConfigVal = FirstNonEmpty(DataCell(CFG_ROW, colIdx), NamedCfgVal("PVA_ApiBase"), NamedVal("PVA_ApiBase"))

        Case CFG_COL_MC: ConfigVal = FirstNonEmpty(DataCell(CFG_ROW, colIdx), NamedCfgVal("PVA_Mc"), NamedVal("PVA_Mc"))

        Case CFG_COL_VER: ConfigVal = FirstNonEmpty(DataCell(CFG_ROW, colIdx), NamedCfgVal("PVA_VersionNo"), NamedVal("PVA_VersionNo"))

        Case CFG_COL_EDIT: ConfigVal = FirstNonEmpty(DataCell(CFG_ROW, colIdx), NamedCfgVal("PVA_CanEdit"), NamedVal("PVA_CanEdit"))

        Case CFG_COL_PL_EDIT

            Dim plFlag As String

            plFlag = FirstNonEmpty(NamedCfgVal("PVA_CanEditProjectList"), NamedVal("PVA_CanEditProjectList"), DataCell(CFG_ROW, colIdx))

            If UCase$(Trim$(plFlag)) <> "Y" And UCase$(Trim$(plFlag)) <> "N" Then

                plFlag = ReadCfgSheetCell(6, 2)

            End If

            ConfigVal = plFlag

        Case Else: ConfigVal = DataCell(CFG_ROW, colIdx)

    End Select

End Function



Private Function PvaCfgCell(ByVal rowIdx As Long) As String

    Dim mapped As String

    Select Case rowIdx

        Case 1: mapped = NamedCfgVal("PVA_ApiBase")

        Case 2: mapped = NamedCfgVal("PVA_Mc")

        Case 3: mapped = NamedCfgVal("PVA_VersionNo")

        Case 4: mapped = NamedCfgVal("PVA_CanEdit")

        Case CFG_PVA_LAST_ROW: mapped = DataCell(CFG_ROW, CFG_COL_LAST_ROW)

        Case CFG_PVA_MAX_COL_ROW

            mapped = ""

        Case CFG_PVA_ORIG_FULL_ROW: mapped = NamedCfgVal("PVA_OrigFullStart")

        Case CFG_PVA_ORIG_START_ROW: mapped = NamedCfgVal("PVA_OrigStart")

        Case CFG_PVA_MSG_NEW_ROW

            mapped = "禁止新增行"

        Case CFG_PVA_MSG_SOURCE

            mapped = "禁止对源数据进行改动"

        Case Else

            If rowIdx >= CFG_PVA_COL_MAP_ROW And rowIdx < CFG_PVA_COL_MAP_ROW + 10 Then

                mapped = DataCell(CFG_ROW, CFG_COL_MAP_START + (rowIdx - CFG_PVA_COL_MAP_ROW))

            Else

                mapped = ReadCfgSheetCell(rowIdx, 2)

            End If

    End Select

    PvaCfgCell = Trim$(mapped)

End Function



Private Function ReadCfgSheetCell(ByVal rowIdx As Long, ByVal colIdx As Long) As String

    On Error GoTo Fail

    ReadCfgSheetCell = Trim$(CStr(ActiveWorkbook.Worksheets(CFG_SHEET).Cells(rowIdx, colIdx).Value2))

    Exit Function

Fail:

    ReadCfgSheetCell = ""

End Function



Private Function ResolveFvAuthToken() As String

    ResolveFvAuthToken = Trim$(ReadCfgSheetCell(CFG_PVA_FV_AUTH_TOKEN_ROW, 2))

End Function



Private Function NamedCfgVal(ByVal name As String) As String

    On Error GoTo Fail

    NamedCfgVal = Trim$(CStr(ActiveWorkbook.Names(name).RefersToRange.Value2))

    Exit Function

Fail:

    NamedCfgVal = ""

End Function



Private Function DataCell(ByVal rowIdx As Long, ByVal colIdx As Long) As String

    On Error GoTo Fail

    Dim ws As Worksheet

    Set ws = ActiveWorkbook.Worksheets(DATA_SHEET)

    Dim v As Variant

    v = ws.Cells(rowIdx, colIdx).Value2

    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then

        v = ws.Cells(rowIdx, colIdx).Text

    End If

    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then

        DataCell = ""

    Else

        DataCell = Trim$(CStr(v))

    End If

    Exit Function

Fail:

    DataCell = ""

End Function



Private Sub ResetSubmitCache()

    colIndexCacheReady = False

    cachedLastDataRowReady = False

    cachedOrigStartCol = 0

    cachedOrigFullStartCol = 0

    cachedPlOrigStartCol = 0

    cachedPlHeaderRow = 0

    cachedPlKeyCol = 0

    cachedOrigSnapSheet = ""

    cachedOrigSnapSheetReady = False

    Set cachedDataWs = Nothing

    Set cachedSnapWs = Nothing

End Sub



Private Sub EnsureColIndexCache()

    Dim i As Long

    Dim v As String

    If colIndexCacheReady Then Exit Sub

    For i = 0 To 9

        v = Trim$(DataCell(CFG_ROW, CFG_COL_MAP_START + i))

        If Len(v) = 0 Or Not IsNumeric(v) Then

            v = Trim$(PvaCfgCell(CFG_PVA_COL_MAP_ROW + i))

        End If

        If Len(v) > 0 And IsNumeric(v) Then

            colIndexCache(i) = CLng(v)

        Else

            colIndexCache(i) = 0

        End If

    Next i

    Dim c As Long

    Dim txt As String

    Dim names As Variant

    Dim fi As Long

    names = Array("CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", "CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10")

    For c = 1 To 120

        txt = UCase$(Trim$(DataCell(DB_FIELD_ROW, c)))

        If Len(txt) = 0 Then GoTo NextDbCol

        For fi = 0 To 9

            If colIndexCache(fi) = 0 Then

                If UCase$(Trim$(CStr(names(fi)))) = txt Then

                    colIndexCache(fi) = c

                    Exit For

                End If

            End If

        Next fi

NextDbCol:

    Next c

    colIndexCacheReady = True

End Sub



Private Function MainWs() As Worksheet

    On Error GoTo Fail

    If cachedDataWs Is Nothing Then

        Set cachedDataWs = ActiveWorkbook.Worksheets(DATA_SHEET)

    End If

    Set MainWs = cachedDataWs

    Exit Function

Fail:

    Set MainWs = Nothing

End Function



Private Function SnapWs() As Worksheet

    On Error GoTo Fail

    If cachedSnapWs Is Nothing Then

        Set cachedSnapWs = ActiveWorkbook.Worksheets(ResolveOrigSnapSheet())

    End If

    Set SnapWs = cachedSnapWs

    Exit Function

Fail:

    Set SnapWs = Nothing

End Function



Private Function MainCellText(ByVal rowIdx As Long, ByVal colIdx As Long) As String

    Dim v As Variant

    On Error GoTo Fail

    If colIdx <= 0 Then

        MainCellText = ""

        Exit Function

    End If

    v = MainWs().Cells(rowIdx, colIdx).Value2

    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then

        MainCellText = ""

    Else

        MainCellText = Trim$(CStr(v))

    End If

    Exit Function

Fail:

    MainCellText = ""

End Function



Private Function SnapCellText(ByVal rowIdx As Long, ByVal colIdx As Long) As String

    Dim v As Variant

    On Error GoTo Fail

    If colIdx <= 0 Then

        SnapCellText = ""

        Exit Function

    End If

    v = SnapWs().Cells(rowIdx, colIdx).Value2

    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then

        SnapCellText = ""

    Else

        SnapCellText = Trim$(CStr(v))

    End If

    Exit Function

Fail:

    SnapCellText = ""

End Function



Private Function NamedVal(ByVal name As String) As String

    On Error Resume Next

    NamedVal = Trim$(Application.ExecuteExcel4Macro("GET.CELL(5," & name & ")"))

    If Len(NamedVal) = 0 Then

        NamedVal = Trim$(Application.ExecuteExcel4Macro("GET.CELL(6," & name & ")"))

    End If

    On Error GoTo 0

End Function



Private Function FirstNonEmpty(ParamArray values() As Variant) As String

    Dim i As Long

    For i = LBound(values) To UBound(values)

        If Len(Trim$(CStr(values(i)))) > 0 Then

            FirstNonEmpty = Trim$(CStr(values(i)))

            Exit Function

        End If

    Next i

End Function



Private Function XlmCell(ByVal sheetName As String, ByVal rowIdx As Long, ByVal colIdx As Long) As String

    On Error Resume Next

    Dim addr As String

    Dim v As String

    addr = "'" & sheetName & "'!R" & rowIdx & "C" & colIdx

    v = Trim$(Application.ExecuteExcel4Macro("GET.CELL(5," & addr & ")"))

    If Len(v) = 0 Then

        v = Trim$(Application.ExecuteExcel4Macro("GET.CELL(6," & addr & ")"))

    End If

    If Len(v) = 0 Then

        addr = sheetName & "!R" & rowIdx & "C" & colIdx

        v = Trim$(Application.ExecuteExcel4Macro("GET.CELL(5," & addr & ")"))

        If Len(v) = 0 Then

            v = Trim$(Application.ExecuteExcel4Macro("GET.CELL(6," & addr & ")"))

        End If

    End If

    XlmCell = v

    On Error GoTo 0

End Function



Private Function CellText(ByVal sheetName As String, ByVal rowIdx As Long, ByVal colIdx As Long) As String

    Dim v As String

    If sheetName = DATA_SHEET And colIdx > 0 And colIdx < CFG_COL_ORIG_START Then

        v = CellValue2(sheetName, rowIdx, colIdx)

        If Len(v) > 0 Then

            CellText = v

            Exit Function

        End If

    End If

    CellText = XlmCell(sheetName, rowIdx, colIdx)

End Function



Private Function CellValue2(ByVal sheetName As String, ByVal rowIdx As Long, ByVal colIdx As Long) As String

    If sheetName = CFG_SHEET Then

        If colIdx = 2 Then

            CellValue2 = PvaCfgCell(rowIdx)

            Exit Function

        End If

    ElseIf sheetName = DATA_SHEET Then

        CellValue2 = DataCell(rowIdx, colIdx)

        Exit Function

    End If

    On Error Resume Next

    Dim v As Variant

    v = ActiveWorkbook.Worksheets(sheetName).Cells(rowIdx, colIdx).Value2

    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then

        CellValue2 = ""

    Else

        CellValue2 = Trim$(CStr(v))

    End If

    On Error GoTo 0

End Function



Private Function ApiResponseCodeOk(ByVal body As String) As Boolean

    ApiResponseCodeOk = False

    If InStr(1, body, """code"":200", vbTextCompare) > 0 Then

        ApiResponseCodeOk = True

        Exit Function

    End If

    If InStr(1, body, """code"": 200", vbTextCompare) > 0 Then

        ApiResponseCodeOk = True

    End If

End Function



Private Function ValidateApiResponse(ByVal body As String, ByVal markAll As Boolean) As String

    If InStr(1, body, """code"":401", vbTextCompare) > 0 Or InStr(1, body, """code"": 401", vbTextCompare) > 0 Then

        ValidateApiResponse = "请先登录：在浏览器用飞书登录后，从库存页重新导出 xlsm，再宏提交。" & vbCrLf & body

        Exit Function

    End If

    If InStr(1, body, """code"":500", vbTextCompare) > 0 Or InStr(1, body, """code"": 500", vbTextCompare) > 0 Then

        ValidateApiResponse = "Submit failed:" & vbCrLf & body

        Exit Function

    End If

    Dim updated As Long

    If markAll Then

        updated = ParseJsonIntLast(body, "updated")

    Else

        updated = ParseJsonInt(body, "updated")

    End If

    If updated <= 0 Then

        ' mark-all：服务端 code=200 时 updated=0 表示范围内无行或已全部标记，import-json 可能已落库

        If markAll And ApiResponseCodeOk(body) Then

            ValidateApiResponse = ""

            Exit Function

        End If

        If markAll Then

            ValidateApiResponse = "Mark-all did not update any rows (updated=0)." & vbCrLf & body

        Else

            ValidateApiResponse = "No rows updated (updated=0)." & vbCrLf & "Excel may not have read your edited cell. Save the file and retry, or use web import." & vbCrLf & body

        End If

        Exit Function

    End If

    ValidateApiResponse = ""

End Function



Private Function ValidateImportBatchResponse(ByVal body As String) As String

    If InStr(1, body, """code"":500", vbTextCompare) > 0 Or InStr(1, body, """code"": 500", vbTextCompare) > 0 Then

        ValidateImportBatchResponse = "Import batch failed:" & vbCrLf & body

        Exit Function

    End If

    ValidateImportBatchResponse = ""

End Function



Private Function ParseJsonInt(ByVal body As String, ByVal key As String) As Long

    Dim marker As String

    Dim p As Long

    Dim seg As String

    marker = """" & key & """"

    p = InStr(1, body, marker, vbTextCompare)

    If p = 0 Then Exit Function

    p = InStr(p, body, ":")

    If p = 0 Then Exit Function

    seg = Mid$(body, p + 1, 16)

    ParseJsonInt = CLng(Val(seg))

End Function



Private Function ParseJsonIntLast(ByVal body As String, ByVal key As String) As Long

    Dim marker As String

    Dim p As Long

    Dim seg As String

    Dim lastVal As Long

    marker = """" & key & """"

    p = 1

    Do

        p = InStr(p, body, marker, vbTextCompare)

        If p = 0 Then Exit Do

        p = InStr(p, body, ":")

        If p > 0 Then

            seg = Mid$(body, p + 1, 16)

            lastVal = CLng(Val(seg))

        End If

        p = p + 1

    Loop

    ParseJsonIntLast = lastVal

End Function



Private Sub RefreshSubmittedOrigins()

    Dim fieldKeys As Variant

    Dim cols(0 To 9) As Long

    Dim i As Long

    fieldKeys = Array("CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", "CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10")

    For i = 0 To 9

        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))

    Next i

    If cols(3) <= 0 Then Exit Sub



    Dim ws As Worksheet

    Set ws = ActiveWorkbook.Worksheets(ResolveOrigSnapSheet())

    Dim lastRow As Long

    Dim r As Long

    lastRow = ResolveLastDataRow(cols(3))

    For r = DATA_START_ROW To lastRow

        If Len(CellValue2(DATA_SHEET, r, cols(3))) = 0 Then GoTo NextOrigRow

        If Not RowHasChanges(r, cols) Then GoTo NextOrigRow

        For i = 0 To 9

            If cols(i) > 0 Then

                ws.Cells(r, ResolveOrigStartCol() + i).Value2 = CellValue2(DATA_SHEET, r, cols(i))

            End If

        Next i

NextOrigRow:

    Next r

End Sub



Private Sub RefreshAllOrigins()

    Dim fieldKeys As Variant

    Dim cols(0 To 9) As Long

    Dim i As Long

    fieldKeys = Array("CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", "CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10")

    For i = 0 To 9

        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))

    Next i

    If cols(3) <= 0 Then Exit Sub



    Dim ws As Worksheet

    Set ws = ActiveWorkbook.Worksheets(ResolveOrigSnapSheet())

    Dim lastRow As Long

    Dim r As Long

    lastRow = ResolveLastDataRow(cols(3))

    For r = DATA_START_ROW To lastRow

        If Len(CellValue2(DATA_SHEET, r, cols(3))) = 0 Then GoTo NextAllOrig

        For i = 0 To 9

            If cols(i) > 0 Then

                ws.Cells(r, ResolveOrigStartCol() + i).Value2 = CellValue2(DATA_SHEET, r, cols(i))

            End If

        Next i

NextAllOrig:

    Next r

End Sub



Private Function NormVal(ByVal s As String) As String

    NormVal = Trim$(s)

End Function



Private Function ValuesDiffer(ByVal cur As String, ByVal orig As String) As Boolean

    Dim a As String

    Dim b As String

    a = NormVal(cur)

    b = NormVal(orig)

    If a = b Then

        ValuesDiffer = False

        Exit Function

    End If

    If Len(a) > 0 And Len(b) > 0 Then

        If IsNumeric(a) And IsNumeric(b) Then

            ValuesDiffer = (CDbl(a) <> CDbl(b))

            Exit Function

        End If

    End If

    ValuesDiffer = True

End Function



Private Function ResolveOrigStartCol() As Long

    Dim v As String

    If cachedOrigStartCol > 0 Then

        ResolveOrigStartCol = cachedOrigStartCol

        Exit Function

    End If

    v = Trim$(FirstNonEmpty(PvaCfgCell(CFG_PVA_ORIG_START_ROW), NamedVal("PVA_OrigStart")))

    If Len(v) > 0 And IsNumeric(v) Then

        cachedOrigStartCol = CLng(v)

    Else

        cachedOrigStartCol = CFG_COL_ORIG_START

    End If

    ResolveOrigStartCol = cachedOrigStartCol

End Function



Private Function ResolveOrigFullStartCol() As Long

    Dim v As String

    If cachedOrigFullStartCol > 0 Then

        ResolveOrigFullStartCol = cachedOrigFullStartCol

        Exit Function

    End If

    v = Trim$(FirstNonEmpty(PvaCfgCell(CFG_PVA_ORIG_FULL_ROW), NamedVal("PVA_OrigFullStart")))

    If Len(v) > 0 And IsNumeric(v) Then

        cachedOrigFullStartCol = CLng(v)

    Else

        cachedOrigFullStartCol = CFG_COL_ORIG_FULL_START

    End If

    ResolveOrigFullStartCol = cachedOrigFullStartCol

End Function



Private Function ResolveOrigSnapSheet() As String

    Dim s As String

    If cachedOrigSnapSheetReady Then

        ResolveOrigSnapSheet = cachedOrigSnapSheet

        Exit Function

    End If

    s = Trim$(ReadCfgSheetCell(CFG_PVA_ORIG_SHEET_ROW, 2))

    If Len(s) = 0 Then

        cachedOrigSnapSheet = DATA_SHEET

    Else

        cachedOrigSnapSheet = s

    End If

    cachedOrigSnapSheetReady = True

    ResolveOrigSnapSheet = cachedOrigSnapSheet

End Function



Private Function GuardedValuesDiffer(ByVal cur As String, ByVal orig As String, ByVal rowIdx As Long, ByVal lastExportRow As Long) As Boolean

    If Len(NormVal(orig)) = 0 And rowIdx <= lastExportRow Then

        GuardedValuesDiffer = False

        Exit Function

    End If

    GuardedValuesDiffer = ValuesDiffer(cur, orig)

End Function



Private Function SnapText(ByVal rowIdx As Long, ByVal colIdx As Long) As String

    SnapText = SnapCellText(rowIdx, colIdx)

End Function



Private Function OrigText(ByVal rowIdx As Long, ByVal fieldIdx As Long) As String

    OrigText = SnapText(rowIdx, ResolveOrigStartCol() + fieldIdx)

End Function



Private Function SubmitIdentityUnchanged(ByVal rowIdx As Long, cols() As Long) As Boolean

    Dim i As Long

    For i = 0 To SUBMIT_YELLOW_IDX_FIRST - 1

        If cols(i) <= 0 Then

            SubmitIdentityUnchanged = False

            Exit Function

        End If

        If ValuesDiffer(CellValue2(DATA_SHEET, rowIdx, cols(i)), OrigText(rowIdx, i)) Then

            SubmitIdentityUnchanged = False

            Exit Function

        End If

    Next i

    SubmitIdentityUnchanged = True

End Function



Private Function RowHasChanges(ByVal rowIdx As Long, cols() As Long) As Boolean

    Dim i As Long

    Dim cur As String

    Dim orig As String

    For i = SUBMIT_YELLOW_IDX_FIRST To SUBMIT_YELLOW_IDX_LAST

        If cols(i) > 0 Then

            cur = CellValue2(DATA_SHEET, rowIdx, cols(i))

            orig = OrigText(rowIdx, i)

            If ValuesDiffer(cur, orig) Then

                RowHasChanges = True

                Exit Function

            End If

        End If

    Next i

End Function



Private Function ValidateBeforeSubmit(ByVal markAll As Boolean) As String

    ' 只检查导出范围以下是否粘贴了新行（最多 VALIDATE_TAIL_ROWS 行），不扫全表。

    Dim matCol As Long

    Dim lastExportRow As Long

    Dim scanLastRow As Long

    Dim r As Long

    Dim mat As String

    Dim snapMat As String



    EnsureColIndexCache

    matCol = ResolveColIndex("MaterialNo")

    If matCol <= 0 Then

        ValidateBeforeSubmit = "Missing MaterialNo column map. Please re-export (submit-v22+)."

        Exit Function

    End If



    lastExportRow = ReadConfiguredLastDataRow()

    If lastExportRow >= DATA_START_ROW Then

        scanLastRow = lastExportRow + VALIDATE_TAIL_ROWS

        For r = lastExportRow + 1 To scanLastRow

            mat = MainCellText(r, matCol)

            If Len(mat) = 0 Then GoTo NextRow

            snapMat = SnapCellText(r, ResolveOrigStartCol() + 3)

            If Len(snapMat) = 0 Then

                ValidateBeforeSubmit = ValidationPrefix(r) & ValidationMsg(CFG_PVA_MSG_NEW_ROW)

                Exit Function

            End If

NextRow:

        Next r

    End If



    Dim projErr As String

    projErr = ValidateProjectNamesInSubmitData(markAll)

    If Len(projErr) > 0 Then

        ValidateBeforeSubmit = projErr

        Exit Function

    End If



    ValidateBeforeSubmit = ""

End Function



Private Function ValidateProjectNamesInSubmitData(ByVal markAll As Boolean) As String

    Dim fieldKeys As Variant

    Dim cols(0 To 9) As Long

    Dim i As Long

    Dim matCol As Long

    Dim projCol As Long

    Dim lastRow As Long

    Dim r As Long

    Dim mat As String

    Dim proj As String



    EnsureColIndexCache

    fieldKeys = Array("CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", "CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10")

    For i = 0 To 9

        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))

    Next i

    matCol = cols(3)

    projCol = cols(4)

    If projCol <= 0 Then

        ValidateProjectNamesInSubmitData = "Missing ProjectName column map. Please re-export (submit-v22+)."

        Exit Function

    End If

    If matCol <= 0 Then

        ValidateProjectNamesInSubmitData = ""

        Exit Function

    End If



    If markAll Then

        lastRow = ReadConfiguredLastDataRow()

    Else

        lastRow = ResolveLastDataRow(matCol)

    End If

    If lastRow < DATA_START_ROW Then

        ValidateProjectNamesInSubmitData = ""

        Exit Function

    End If



    For r = DATA_START_ROW To lastRow

        mat = MainCellText(r, matCol)

        If Len(mat) = 0 Then GoTo NextProjRow

        If Not markAll Then

            If Len(OrigText(r, 3)) = 0 Then GoTo NextProjRow

            If Not SubmitIdentityUnchanged(r, cols) Then GoTo NextProjRow

            If Not RowHasChanges(r, cols) Then GoTo NextProjRow

        End If

        proj = Trim$(MainCellText(r, projCol))

        If Len(proj) = 0 Then GoTo NextProjRow

        If Not ProjectListContainsName(proj) Then

            ValidateProjectNamesInSubmitData = ProjectNameNotInListErr(r, proj)

            Exit Function

        End If

NextProjRow:

    Next r

    ValidateProjectNamesInSubmitData = ""

End Function



Private Function ProjectListContainsName(ByVal proj As String) As Boolean

    Dim ws As Worksheet

    Dim plSheet As String

    Dim headerRow As Long

    Dim lastCol As Long

    Dim lastRow As Long

    Dim headers() As String

    Dim keyCol As Long

    Dim c As Long

    Dim r As Long

    Dim cell As String

    Dim want As String



    want = Trim$(proj)

    If Len(want) = 0 Then

        ProjectListContainsName = True

        Exit Function

    End If

    Set ws = ResolveProjectListWs()

    If ws Is Nothing Then

        ProjectListContainsName = False

        Exit Function

    End If

    plSheet = ws.Name

    headerRow = ResolveProjectListHeaderRow(plSheet)

    If headerRow <= 0 Then

        ProjectListContainsName = False

        Exit Function

    End If

    lastCol = ProjectListLastHeaderCol(plSheet, headerRow)

    ReDim headers(1 To lastCol)

    For c = 1 To lastCol

        headers(c) = Trim$(CellValue2(plSheet, headerRow, c))

    Next c

    keyCol = ResolveProjectListKeyCol(plSheet, headerRow)

    lastRow = FindProjectListLastRow(plSheet, headerRow, keyCol)

    For r = headerRow + 1 To lastRow

        For c = 1 To lastCol

            If Not IsProjectListNameColumn(headers(c)) Then GoTo NextPlCol

            cell = Trim$(CellValue2(plSheet, r, c))

            If Len(cell) > 0 And StrComp(cell, want, vbTextCompare) = 0 Then

                ProjectListContainsName = True

                Exit Function

            End If

NextPlCol:

        Next c

    Next r

    ProjectListContainsName = False

End Function



Private Function IsProjectListNameColumn(ByVal hdr As String) As Boolean

    If IsProjectListNameHeader(hdr) Then

        IsProjectListNameColumn = True

        Exit Function

    End If

    Dim h As String

    h = Trim$(hdr)

    If h = ChrW(39033) & ChrW(30446) & ChrW(21517) & ChrW(31216) Then

        IsProjectListNameColumn = True

        Exit Function

    End If

    If UCase$(h) = "PROJECTNAMEMERGED" _
        Or h = ChrW(39033) & ChrW(30446) & ChrW(21517) & ChrW(31216) & ChrW(21512) & ChrW(24182) Then

        IsProjectListNameColumn = True

    End If

End Function



Private Function ProjectNameNotInListErr(ByVal rowIdx As Long, ByVal proj As String) As String

    ProjectNameNotInListErr = ValidationPrefix(rowIdx) & ChrW(39033) & ChrW(30446) & ChrW(21517) & ChrW(31216) & "「" & proj & "」" & ChrW(19981) & ChrW(22312) & ChrW(39033) & ChrW(30446) & ChrW(28165) & ChrW(21333) & ChrW(20869)

End Function



Private Function ProjectListValidationTitle() As String

    ProjectListValidationTitle = ChrW(39033) & ChrW(30446) & ChrW(21517) & ChrW(31216) & ChrW(26657) & ChrW(39564)

End Function



Private Function IsProjectListValidationMsg(ByVal msg As String) As Boolean

    IsProjectListValidationMsg = InStr(1, msg, ChrW(19981) & ChrW(22312) & ChrW(39033) & ChrW(30446) & ChrW(28165) & ChrW(21333), vbTextCompare) > 0

End Function



Private Function ShowProjectListValidationMsg(ByVal msg As String) As Boolean

    If Not IsProjectListValidationMsg(msg) Then

        ShowProjectListValidationMsg = False

        Exit Function

    End If

    MsgBox msg, vbCritical + vbOKOnly, ProjectListValidationTitle()

    ShowProjectListValidationMsg = True

End Function



Private Function TryAbortSubmitOnProjectListErr(ByVal msg As String) As Boolean

    TryAbortSubmitOnProjectListErr = ShowProjectListValidationMsg(msg)

End Function



Private Function ValidationPrefix(ByVal rowIdx As Long) As String

    ValidationPrefix = ChrW(31532) & CStr(rowIdx) & ChrW(34892) & ChrW(65306)

End Function



Private Function ValidationMsg(ByVal pvaRow As Long) As String

    ValidationMsg = Trim$(PvaCfgCell(pvaRow))

End Function



Private Function IsTrackedSubmitCol(ByVal colIdx As Long, cols() As Long) As Boolean

    Dim i As Long

    For i = 0 To 9

        If cols(i) = colIdx Then

            IsTrackedSubmitCol = True

            Exit Function

        End If

    Next i

    IsTrackedSubmitCol = False

End Function



Private Function FullOrigText(ByVal rowIdx As Long, ByVal colIdx As Long) As String

    FullOrigText = SnapText(rowIdx, ResolveOrigFullStartCol() + colIdx - 1)

End Function



Private Function ResolveMaxDataCol() As Long

    Dim v As String

    v = Trim$(PvaCfgCell(CFG_PVA_MAX_COL_ROW))

    If Len(v) > 0 And IsNumeric(v) Then

        ResolveMaxDataCol = CLng(v)

        Exit Function

    End If

    ResolveMaxDataCol = 40

End Function



Private Function BuildInventoryJson() As String

    Dim fieldKeys As Variant

    fieldKeys = Array("CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", "CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10")



    Dim cols(0 To 9) As Long

    Dim i As Long

    For i = 0 To 9

        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))

    Next i

    If cols(3) <= 0 Then

        Err.Raise vbObjectError + 514, "BuildInventoryJson", "Missing MaterialNo column map. Please re-export (submit-v11+)."

    End If



    Dim lastRow As Long

    lastRow = ResolveLastDataRow(cols(3))

    If lastRow < DATA_START_ROW Then

        BuildInventoryJson = "[]"

        Exit Function

    End If



    Dim json As String

    Dim first As Boolean

    json = "["

    first = True



    Dim r As Long

    For r = DATA_START_ROW To lastRow

        If Len(CellValue2(DATA_SHEET, r, cols(3))) = 0 Then GoTo NextRow

        If Len(OrigText(r, 3)) = 0 Then GoTo NextRow

        If Not SubmitIdentityUnchanged(r, cols) Then GoTo NextRow

        If Not RowHasChanges(r, cols) Then GoTo NextRow

        If Not first Then json = json & ","

        json = json & RowToJsonChanged(r, fieldKeys, cols)

        first = False

NextRow:

    Next r



    json = json & "]"

    BuildInventoryJson = json

End Function



Private Function ColArrText(ByVal colArr As Variant, ByVal relRow As Long) As String

    Dim v As Variant

    If IsArray(colArr) Then

        On Error Resume Next

        If UBound(colArr, 2) >= 1 Then

            v = colArr(relRow, 1)

        Else

            v = colArr(relRow)

        End If

        On Error GoTo 0

    Else

        If relRow = 1 Then v = colArr

    End If

    If IsError(v) Or IsEmpty(v) Or IsNull(v) Then

        ColArrText = ""

    Else

        ColArrText = Trim$(CStr(v))

    End If

End Function



Private Function RowToJsonFromArrays(ByVal excelRow As Long, fieldKeys As Variant, cols() As Long, curCols() As Variant, snapCols() As Variant, ByVal relRow As Long) As String

    Dim json As String

    Dim i As Long

    Dim first As Boolean

    Dim cur As String

    Dim orig As String

    Dim include As Boolean



    json = "{"

    first = True

    For i = 0 To 9

        If cols(i) <= 0 Then GoTo NextField

        cur = ColArrText(curCols(i), relRow)

        orig = ColArrText(snapCols(i), relRow)

        include = False

        If i < SUBMIT_YELLOW_IDX_FIRST Then

            include = True

        ElseIf ValuesDiffer(cur, orig) Then

            include = True

        End If

        If include Then

            If Not first Then json = json & ","

            json = json & """" & JsonEscape(CStr(fieldKeys(i))) & """:""" & JsonEscape(cur) & """"

            first = False

        End If

NextField:

    Next i

    Dim projIdx As Long

    projIdx = FieldIndex("ProjectName")

    If projIdx >= 0 And cols(projIdx) > 0 Then

        cur = ColArrText(curCols(projIdx), relRow)

        orig = ColArrText(snapCols(projIdx), relRow)

        If ValuesDiffer(cur, orig) Then

            If Not first Then json = json & ","

            json = json & """OriginProjectName"":""" & JsonEscape(orig) & """"

            first = False

        End If

    End If

    json = json & "}"

    RowToJsonFromArrays = json

End Function



Private Function PostInventoryJsonBatched(ByVal url As String, ByRef hadRows As Boolean, ByRef totalUpdated As Long) As String

    Dim fieldKeys As Variant

    Dim cols(0 To 9) As Long

    Dim curCols(0 To 9) As Variant

    Dim snapCols(0 To 9) As Variant

    Dim i As Long

    Dim lastRow As Long

    Dim nRows As Long

    Dim rel As Long

    Dim excelRow As Long

    Dim batch As String

    Dim batchFirst As Boolean

    Dim rowJson As String

    Dim out As String

    Dim apiErr As String

    Dim batchCount As Long

    Dim matIdx As Long

    Dim orig0 As Long

    Dim hasChange As Boolean

    Dim cur As String

    Dim orig As String

    Dim changedCount As Long

    Dim projIdx As Long

    Dim proj As String



    hadRows = False

    totalUpdated = 0

    batchCount = 0

    changedCount = 0



    fieldKeys = Array("CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", "CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10")

    EnsureColIndexCache

    For i = 0 To 9

        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))

    Next i

    matIdx = FieldIndex("MaterialNo")

    If matIdx < 0 Or cols(matIdx) <= 0 Then

        PostInventoryJsonBatched = "ERROR:Missing MaterialNo column map. Please re-export."

        Exit Function

    End If



    lastRow = ResolveLastDataRow(cols(matIdx))

    If lastRow < DATA_START_ROW Then

        PostInventoryJsonBatched = "EMPTY"

        Exit Function

    End If



    nRows = lastRow - DATA_START_ROW + 1

    orig0 = ResolveOrigStartCol()

    Application.StatusBar = "PVA " & PVA_MACRO_VERSION & ": load columns..."

    DoEvents

    For i = 0 To 9

        If cols(i) > 0 Then

            curCols(i) = MainWs().Range(MainWs().Cells(DATA_START_ROW, cols(i)), MainWs().Cells(lastRow, cols(i))).Value2

            snapCols(i) = SnapWs().Range(SnapWs().Cells(DATA_START_ROW, orig0 + i), SnapWs().Cells(lastRow, orig0 + i)).Value2

        End If

    Next i



    projIdx = FieldIndex("ProjectName")

    If projIdx < 0 Or cols(projIdx) <= 0 Then

        PostInventoryJsonBatched = "Missing ProjectName column map. Please re-export (submit-v22+)."

        Exit Function

    End If

    For rel = 1 To nRows

        If Len(ColArrText(curCols(matIdx), rel)) = 0 Then GoTo NextPrePost

        If Len(ColArrText(snapCols(matIdx), rel)) = 0 Then GoTo NextPrePost

        For i = 0 To SUBMIT_YELLOW_IDX_FIRST - 1

            If cols(i) > 0 Then

                If ValuesDiffer(ColArrText(curCols(i), rel), ColArrText(snapCols(i), rel)) Then GoTo NextPrePost

            End If

        Next i

        hasChange = False

        For i = SUBMIT_YELLOW_IDX_FIRST To SUBMIT_YELLOW_IDX_LAST

            If cols(i) > 0 Then

                cur = ColArrText(curCols(i), rel)

                orig = ColArrText(snapCols(i), rel)

                If ValuesDiffer(cur, orig) Then

                    hasChange = True

                    Exit For

                End If

            End If

        Next i

        If Not hasChange Then GoTo NextPrePost

        proj = Trim$(ColArrText(curCols(projIdx), rel))

        If Len(proj) > 0 Then

            If Not ProjectListContainsName(proj) Then

                excelRow = DATA_START_ROW + rel - 1

                If ShowProjectListValidationMsg(ProjectNameNotInListErr(excelRow, proj)) Then

                    PostInventoryJsonBatched = ""

                Else

                    PostInventoryJsonBatched = ProjectNameNotInListErr(excelRow, proj)

                End If

                Exit Function

            End If

        End If

NextPrePost:

    Next rel



    batch = "["

    batchFirst = True

    Application.StatusBar = "PVA " & PVA_MACRO_VERSION & ": find changes in " & nRows & " rows..."

    DoEvents



    For rel = 1 To nRows

        If Len(ColArrText(curCols(matIdx), rel)) = 0 Then GoTo NextBatchRow

        If Len(ColArrText(snapCols(matIdx), rel)) = 0 Then GoTo NextBatchRow

        For i = 0 To SUBMIT_YELLOW_IDX_FIRST - 1

            If cols(i) > 0 Then

                If ValuesDiffer(ColArrText(curCols(i), rel), ColArrText(snapCols(i), rel)) Then GoTo NextBatchRow

            End If

        Next i

        hasChange = False

        For i = SUBMIT_YELLOW_IDX_FIRST To SUBMIT_YELLOW_IDX_LAST

            If cols(i) > 0 Then

                cur = ColArrText(curCols(i), rel)

                orig = ColArrText(snapCols(i), rel)

                If ValuesDiffer(cur, orig) Then

                    hasChange = True

                    Exit For

                End If

            End If

        Next i

        If Not hasChange Then GoTo NextBatchRow



        hadRows = True

        changedCount = changedCount + 1

        excelRow = DATA_START_ROW + rel - 1

        rowJson = RowToJsonFromArrays(excelRow, fieldKeys, cols, curCols, snapCols, rel)



        If Not batchFirst Then

            If Len(batch) + Len(rowJson) + 2 > HTTP_BATCH_MAX_CHARS Then

                batchCount = batchCount + 1

                Application.StatusBar = "PVA: post batch " & batchCount & " (" & changedCount & " changed)..."

                DoEvents

                out = HttpPostUtf8(url, batch & "]")

                If Left$(out, 6) = "ERROR:" Then

                    PostInventoryJsonBatched = out

                    Exit Function

                End If

        apiErr = ValidateImportBatchResponse(out)

        If Len(apiErr) > 0 Then

            PostInventoryJsonBatched = "ERROR:" & apiErr

            Exit Function

        End If

        totalUpdated = totalUpdated + ParseJsonInt(out, "updated")

        batch = "["

        batchFirst = True

            Else

                batch = batch & ","

            End If

        End If



        batch = batch & rowJson

        batchFirst = False

NextBatchRow:

    Next rel



    If Not batchFirst Then

        batchCount = batchCount + 1

        Application.StatusBar = "PVA: post batch " & batchCount & "..."

        DoEvents

        out = HttpPostUtf8(url, batch & "]")

        If Left$(out, 6) = "ERROR:" Then

            PostInventoryJsonBatched = out

            Exit Function

        End If

        apiErr = ValidateImportBatchResponse(out)

        If Len(apiErr) > 0 Then

            PostInventoryJsonBatched = "ERROR:" & apiErr

            Exit Function

        End If

        totalUpdated = totalUpdated + ParseJsonInt(out, "updated")

    End If



    If Not hadRows Then

        PostInventoryJsonBatched = "EMPTY"

        Exit Function

    End If

    PostInventoryJsonBatched = ""

End Function



Private Function ResolveColIndex(ByVal fieldName As String) As Long

    Dim fieldIdx As Long

    Dim fromDbRow As Long

    EnsureColIndexCache

    fieldIdx = FieldIndex(fieldName)

    If fieldIdx >= 0 And colIndexCache(fieldIdx) > 0 Then

        ResolveColIndex = colIndexCache(fieldIdx)

        Exit Function

    End If

    fromDbRow = FindFieldColOnRow3(fieldName)

    If fromDbRow > 0 Then

        If fieldIdx >= 0 Then colIndexCache(fieldIdx) = fromDbRow

        ResolveColIndex = fromDbRow

        Exit Function

    End If

    ResolveColIndex = 0

End Function



Private Function FieldIndex(ByVal fieldName As String) As Long

    Dim names As Variant

    Dim i As Long

    names = Array("CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", "CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10")

    For i = 0 To 9

        If UCase$(Trim$(CStr(names(i)))) = UCase$(Trim$(fieldName)) Then

            FieldIndex = i

            Exit Function

        End If

    Next i

    FieldIndex = -1

End Function



Private Function FindFieldColOnRow3(ByVal fieldName As String) As Long

    Dim c As Long

    Dim txt As String

    Dim want As String

    want = UCase$(Trim$(fieldName))

    For c = 1 To 120

        txt = UCase$(Trim$(CellValue2(DATA_SHEET, DB_FIELD_ROW, c)))

        If Len(txt) > 0 And txt = want Then

            FindFieldColOnRow3 = c

            Exit Function

        End If

    Next c

    FindFieldColOnRow3 = 0

End Function



Private Function RowToJsonChanged(ByVal rowIdx As Long, fieldKeys As Variant, cols() As Long) As String

    Dim json As String

    Dim i As Long

    Dim first As Boolean

    Dim cur As String

    Dim orig As String

    Dim include As Boolean



    json = "{"

    first = True

    For i = 0 To 9

        If cols(i) <= 0 Then GoTo NextField

        cur = CellValue2(DATA_SHEET, rowIdx, cols(i))

        orig = OrigText(rowIdx, i)

        include = False

        If i < SUBMIT_YELLOW_IDX_FIRST Then

            include = True

        ElseIf ValuesDiffer(cur, orig) Then

            include = True

        End If

        If include Then

            If Not first Then json = json & ","

            json = json & """" & JsonEscape(CStr(fieldKeys(i))) & """:""" & JsonEscape(cur) & """"

            first = False

        End If

NextField:

    Next i

    If cols(3) > 0 Then

        cur = CellValue2(DATA_SHEET, rowIdx, cols(3))

        orig = OrigText(rowIdx, 3)

        If ValuesDiffer(cur, orig) Then

            If Not first Then json = json & ","

            json = json & """OriginProjectName"":""" & JsonEscape(orig) & """"

            first = False

        End If

    End If

    json = json & "}"

    RowToJsonChanged = json

End Function



Private Function ReadConfiguredLastDataRow() As Long

    Dim v As String

    v = Trim$(DataCell(CFG_ROW, CFG_COL_LAST_ROW))

    If Len(v) = 0 Or Not IsNumeric(v) Then

        v = Trim$(PvaCfgCell(CFG_PVA_LAST_ROW))

    End If

    If Len(v) > 0 And IsNumeric(v) Then

        ReadConfiguredLastDataRow = CLng(v)

    Else

        ReadConfiguredLastDataRow = DATA_START_ROW - 1

    End If

End Function



Private Function ResolveLastDataRow(ByVal matCol As Long) As Long

    If cachedLastDataRowReady Then

        ResolveLastDataRow = cachedLastDataRow

        Exit Function

    End If

    cachedLastDataRow = ReadConfiguredLastDataRow()

    cachedLastDataRowReady = True

    ResolveLastDataRow = cachedLastDataRow

End Function



Private Function FindLastDataRowFast(ByVal matCol As Long) As Long

    Dim r As Long

    Dim emptyRun As Long

    Dim maxScan As Long

    r = DATA_START_ROW

    emptyRun = 0

    maxScan = DATA_START_ROW + 5000

    Do While r <= maxScan

        If Len(CellValue2(DATA_SHEET, r, matCol)) = 0 Then

            emptyRun = emptyRun + 1

            If emptyRun >= 20 Then Exit Do

        Else

            FindLastDataRowFast = r

            emptyRun = 0

        End If

        r = r + 1

    Loop

    If FindLastDataRowFast = 0 Then FindLastDataRowFast = DATA_START_ROW - 1

End Function



Private Function JsonEscape(ByVal s As String) As String

    Dim i As Long

    Dim ch As String

    Dim out As String



    For i = 1 To Len(s)

        ch = Mid$(s, i, 1)

        Select Case ch

            Case """"

                out = out & "\"""

            Case "\"

                out = out & "\\"

            Case vbCrLf, vbCr, vbLf

                out = out & "\n"

            Case vbTab

                out = out & "\t"

            Case Else

                out = out & ch

        End Select

    Next i

    JsonEscape = out

End Function



Private Function HttpPostUtf8(ByVal url As String, ByVal jsonBody As String) As String

    HttpPostUtf8 = HttpRequestUtf8("POST", url, jsonBody, "application/json; charset=utf-8")

End Function



Private Function HttpPutUtf8(ByVal url As String, ByVal bodyText As String) As String

    HttpPutUtf8 = HttpRequestUtf8("PUT", url, bodyText, "application/json; charset=utf-8")

End Function



Private Function InternetOpenTypeForHost(ByVal host As String) As Long

    Dim h As String

    h = LCase$(Trim$(host))

    If h = "127.0.0.1" Or h = "localhost" Then

        InternetOpenTypeForHost = INTERNET_OPEN_TYPE_DIRECT

    Else

        InternetOpenTypeForHost = INTERNET_OPEN_TYPE_PRECONFIG

    End If

End Function



Private Function HttpRequestUtf8(ByVal verb As String, ByVal url As String, ByVal bodyText As String, ByVal contentType As String) As String

    On Error GoTo Fail



    Dim host As String

    Dim port As Integer

    Dim resource As String

    Dim secure As Boolean

    ParseHttpUrl url, host, port, resource, secure



    Dim body() As Byte

    Dim bodyLen As Long

    bodyLen = 0

    If Len(bodyText) > 0 Then

        body = StringToUtf8Bytes(bodyText)

        bodyLen = UBound(body) - LBound(body) + 1

    End If



#If VBA7 Then

    Dim hInternet As LongPtr

    Dim hConnect As LongPtr

    Dim hRequest As LongPtr

#Else

    Dim hInternet As Long

    Dim hConnect As Long

    Dim hRequest As Long

#End If



    hInternet = InternetOpenA("PVA-InventorySubmit/3.0", InternetOpenTypeForHost(host), vbNullString, vbNullString, 0)

    If hInternet = 0 Then

        HttpRequestUtf8 = "ERROR:InternetOpen failed (" & CStr(Win32Error()) & ")."

        Exit Function

    End If

    ApplyHttpTimeouts hInternet



    hConnect = InternetConnectA(hInternet, host, port, vbNullString, vbNullString, INTERNET_SERVICE_HTTP, 0, 0)

    If hConnect = 0 Then

        InternetCloseHandle hInternet

        HttpRequestUtf8 = "ERROR:InternetConnect failed for " & host & ":" & port & " (" & CStr(Win32Error()) & ")."

        Exit Function

    End If

    ApplyHttpTimeouts hConnect



    Dim reqFlags As Long

    reqFlags = INTERNET_FLAG_RELOAD Or INTERNET_FLAG_NO_CACHE_WRITE

    If secure Then reqFlags = reqFlags Or INTERNET_FLAG_SECURE



    hRequest = HttpOpenRequestA(hConnect, verb, resource, "HTTP/1.1", vbNullString, 0, reqFlags, 0)

    If hRequest = 0 Then

        InternetCloseHandle hConnect

        InternetCloseHandle hInternet

        HttpRequestUtf8 = "ERROR:HttpOpenRequest failed (" & CStr(Win32Error()) & ")."

        Exit Function

    End If

    ApplyHttpTimeouts hRequest



    Dim headers As String

    Dim authTok As String

    authTok = ResolveFvAuthToken()

    headers = "Content-Type: " & contentType & vbCrLf & "Content-Length: " & CStr(bodyLen) & vbCrLf & "Accept: application/json" & vbCrLf

    If Len(authTok) > 0 Then

        headers = headers & FV_AUTH_HEADER & ": " & authTok & vbCrLf

    End If



    Dim hdrAdded As Long

    hdrAdded = HttpAddRequestHeadersA(hRequest, headers, HTTP_ADDREQ_TYPE_ADD Or &H80000000, -1)



    Dim sentOk As Boolean

    sentOk = False

    If hdrAdded <> 0 Then

        sentOk = HttpSendRequestDirect(hRequest, vbNullString, body, bodyLen)

        If Not sentOk Then

            sentOk = HttpSendRequestExBody(hRequest, body, bodyLen)

        End If

    Else

        sentOk = HttpSendRequestDirect(hRequest, headers, body, bodyLen)

        If Not sentOk Then

            sentOk = HttpSendRequestExBodyLegacy(hRequest, headers, body, bodyLen)

        End If

    End If

    If Not sentOk Then

        InternetCloseHandle hRequest

        InternetCloseHandle hConnect

        InternetCloseHandle hInternet

        HttpRequestUtf8 = "ERROR:HttpSendRequest failed (" & CStr(Win32Error()) & "). Check API URL " & url

        Exit Function

    End If



    Dim response As String

    response = InternetReadAll(hRequest)



    InternetCloseHandle hRequest

    InternetCloseHandle hConnect

    InternetCloseHandle hInternet



    If Len(Trim$(response)) = 0 Then

        HttpRequestUtf8 = "ERROR:Empty response from server."

    Else

        HttpRequestUtf8 = response

    End If

    Exit Function



Fail:

    HttpRequestUtf8 = "ERROR:" & Err.Description

End Function



#If VBA7 Then

Private Function HttpSendRequestDirect(ByVal hRequest As LongPtr, ByVal headers As String, body() As Byte, ByVal bodyLen As Long) As Boolean

#Else

Private Function HttpSendRequestDirect(ByVal hRequest As Long, ByVal headers As String, body() As Byte, ByVal bodyLen As Long) As Boolean

#End If

    On Error GoTo Fail



    Dim sent As Long

    Dim hdrLen As Long

    If Len(headers) > 0 Then

        hdrLen = Len(headers)

    Else

        hdrLen = 0

    End If

    If bodyLen > 0 Then

        sent = HttpSendRequestA(hRequest, headers, hdrLen, VarPtrByte(body), bodyLen)

    Else

        sent = HttpSendRequestA(hRequest, headers, hdrLen, 0, 0)

    End If

    HttpSendRequestDirect = (sent <> 0)

    Exit Function

Fail:

    HttpSendRequestDirect = False

End Function



#If VBA7 Then

Private Function HttpSendRequestExBody(ByVal hRequest As LongPtr, body() As Byte, ByVal bodyLen As Long) As Boolean

#Else

Private Function HttpSendRequestExBody(ByVal hRequest As Long, body() As Byte, ByVal bodyLen As Long) As Boolean

#End If

    On Error GoTo Fail



    Dim ib As INTERNET_BUFFERS

    ib.dwStructSize = LenB(ib)

#If Win64 Then

    ib.padding0 = 0

#End If

    ib.lpcszHeader = 0

    ib.dwHeadersLength = 0

    ib.dwHeadersTotal = 0

    ib.lpvBuffer = 0

    ib.dwBufferLength = 0

    ib.dwBufferTotal = bodyLen

    ib.dwOffsetLow = 0

    ib.dwOffsetHigh = 0



    If HttpSendRequestExA(hRequest, VarPtr(ib), 0, 0, 0) = 0 Then

        Exit Function

    End If



    If bodyLen > 0 Then

        Dim written As Long

        written = 0

        If InternetWriteFile(hRequest, VarPtrByte(body), bodyLen, written) = 0 Then

            HttpEndRequestA hRequest, 0, 0, 0

            Exit Function

        End If

        If written <> bodyLen Then

            HttpEndRequestA hRequest, 0, 0, 0

            Exit Function

        End If

    End If



    HttpSendRequestExBody = (HttpEndRequestA(hRequest, 0, 0, 0) <> 0)

    Exit Function

Fail:

    HttpSendRequestExBody = False

End Function



#If VBA7 Then

Private Function HttpSendRequestExBodyLegacy(ByVal hRequest As LongPtr, ByVal headers As String, body() As Byte, ByVal bodyLen As Long) As Boolean

#Else

Private Function HttpSendRequestExBodyLegacy(ByVal hRequest As Long, ByVal headers As String, body() As Byte, ByVal bodyLen As Long) As Boolean

#End If

    On Error GoTo Fail



    Dim ib As INTERNET_BUFFERS

    ib.dwStructSize = LenB(ib)

#If Win64 Then

    ib.padding0 = 0

#End If

    ib.lpcszHeader = StrPtr(headers)

    ib.dwHeadersLength = Len(headers)

    ib.dwHeadersTotal = 0

    ib.lpvBuffer = 0

    ib.dwBufferLength = 0

    ib.dwBufferTotal = bodyLen

    ib.dwOffsetLow = 0

    ib.dwOffsetHigh = 0



    If HttpSendRequestExA(hRequest, VarPtr(ib), 0, 0, 0) = 0 Then

        Exit Function

    End If



    If bodyLen > 0 Then

        Dim written As Long

        written = 0

        If InternetWriteFile(hRequest, VarPtrByte(body), bodyLen, written) = 0 Then

            HttpEndRequestA hRequest, 0, 0, 0

            Exit Function

        End If

        If written <> bodyLen Then

            HttpEndRequestA hRequest, 0, 0, 0

            Exit Function

        End If

    End If



    HttpSendRequestExBodyLegacy = (HttpEndRequestA(hRequest, 0, 0, 0) <> 0)

    Exit Function

Fail:

    HttpSendRequestExBodyLegacy = False

End Function



Private Sub ParseHttpUrl(ByVal fullUrl As String, ByRef host As String, ByRef port As Integer, ByRef resource As String, ByRef secure As Boolean)

    Dim rest As String

    secure = False

    port = 80



    If LCase$(Left$(fullUrl, 8)) = "https://" Then

        secure = True

        port = 443

        rest = Mid$(fullUrl, 9)

    ElseIf LCase$(Left$(fullUrl, 7)) = "http://" Then

        rest = Mid$(fullUrl, 8)

    Else

        Err.Raise vbObjectError + 513, "ParseHttpUrl", "Invalid API URL: " & fullUrl

    End If



    Dim slashPos As Long

    slashPos = InStr(rest, "/")

    If slashPos > 0 Then

        resource = Mid$(rest, slashPos)

        rest = Left$(rest, slashPos - 1)

    Else

        resource = "/"

    End If



    Dim colonPos As Long

    colonPos = InStr(rest, ":")

    If colonPos > 0 Then

        host = Left$(rest, colonPos - 1)

        port = CInt(Mid$(rest, colonPos + 1))

    Else

        host = rest

    End If

End Sub



Private Function StringToUtf8Bytes(ByVal s As String) As Byte()

    Dim i As Long

    Dim code As Long

    Dim chunk() As Byte

    Dim out() As Byte

    Dim total As Long

    Dim pos As Long

    Dim j As Long



    total = 0

    For i = 1 To Len(s)

        code = AscW(Mid$(s, i, 1))

        If code < 0 Then code = code + 65536

        chunk = Utf8Bytes(code)

        total = total + (UBound(chunk) - LBound(chunk) + 1)

    Next i



    If total = 0 Then

        ReDim out(0 To 0)

        out(0) = 0

        StringToUtf8Bytes = out

        Exit Function

    End If



    ReDim out(0 To total - 1)

    pos = 0

    For i = 1 To Len(s)

        code = AscW(Mid$(s, i, 1))

        If code < 0 Then code = code + 65536

        chunk = Utf8Bytes(code)

        For j = LBound(chunk) To UBound(chunk)

            out(pos) = chunk(j)

            pos = pos + 1

        Next j

    Next i

    StringToUtf8Bytes = out

End Function



#If VBA7 Then

Private Function VarPtrByte(buf() As Byte) As LongPtr

    If (Not Not buf) = 0 Then

        VarPtrByte = 0

    Else

        VarPtrByte = VarPtr(buf(LBound(buf)))

    End If

End Function



Private Function InternetReadAll(ByVal hRequest As LongPtr) As String

#Else

Private Function VarPtrByte(buf() As Byte) As Long

    If (Not Not buf) = 0 Then

        VarPtrByte = 0

    Else

        VarPtrByte = VarPtr(buf(LBound(buf)))

    End If

End Function



Private Function InternetReadAll(ByVal hRequest As Long) As String

#End If

    Dim chunk(0 To 8191) As Byte

    Dim got As Long

    Dim all() As Byte

    Dim total As Long

    Dim i As Long



    total = 0

    Do

        got = 0

        If InternetReadFile(hRequest, VarPtr(chunk(0)), 8192, got) = 0 Then Exit Do

        If got = 0 Then Exit Do



        ReDim Preserve all(0 To total + got - 1)

        For i = 0 To got - 1

            all(total + i) = chunk(i)

        Next i

        total = total + got

    Loop



    If total = 0 Then

        InternetReadAll = ""

    Else

        InternetReadAll = Utf8BytesToString(all)

    End If

End Function



Private Function Utf8BytesToString(buf() As Byte) As String

    Dim i As Long

    Dim out As String

    Dim b As Long



    i = LBound(buf)

    Do While i <= UBound(buf)

        b = buf(i)

        If b < &H80 Then

            out = out & Chr$(b)

            i = i + 1

        ElseIf (b And &HE0) = &HC0 And i + 1 <= UBound(buf) Then

            out = out & Chr$(((b And &H1F) * &H40) Or (buf(i + 1) And &H3F))

            i = i + 2

        ElseIf (b And &HF0) = &HE0 And i + 2 <= UBound(buf) Then

            out = out & ChrW(((b And &HF) * &H1000) Or ((buf(i + 1) And &H3F) * &H40) Or (buf(i + 2) And &H3F))

            i = i + 3

        Else

            out = out & "?"

            i = i + 1

        End If

    Loop

    Utf8BytesToString = out

End Function



#If VBA7 Then

Private Sub ApplyHttpTimeouts(ByVal hInternet As LongPtr)

#Else

Private Sub ApplyHttpTimeouts(ByVal hInternet As Long)

#End If

    On Error Resume Next

    Dim ms As Long

    ms = PVA_HTTP_TIMEOUT_MS

    InternetSetOptionA hInternet, INTERNET_OPTION_CONNECT_TIMEOUT, ms, 4

    InternetSetOptionA hInternet, INTERNET_OPTION_SEND_TIMEOUT, ms, 4

    InternetSetOptionA hInternet, INTERNET_OPTION_RECEIVE_TIMEOUT, ms, 4

End Sub



Private Function Win32Error() As Long

    Dim e As Long

    e = Err.LastDllError

    If e = 0 Then e = GetLastError()

    Win32Error = e

End Function



Private Function PostProjectListChanges(ByVal apiBase As String, ByVal mc As String) As String

    PostProjectListChanges = PostProjectListChangesWithBody(apiBase, mc, BuildProjectListJson())

End Function



Private Function PostProjectListChangesWithBody(ByVal apiBase As String, ByVal mc As String, ByVal body As String) As String

    If UCase$(Trim$(ConfigVal(CFG_COL_PL_EDIT))) <> "Y" Then

        PostProjectListChangesWithBody = ""

        Exit Function

    End If

    Dim url As String

    If body = "[]" Then

        PostProjectListChangesWithBody = ""

        Exit Function

    End If

    url = apiBase & "/opo-export/import-project-list-json?mc=" & UrlEncodeUtf8(mc)

    If Len(body) > HTTP_BATCH_MAX_CHARS Then

        PostProjectListChangesWithBody = PostProjectListJsonBatched(apiBase, mc)

    Else

        PostProjectListChangesWithBody = HttpPostUtf8(url, body)

    End If

End Function



Private Function PostProjectListJsonBatched(ByVal apiBase As String, ByVal mc As String) As String

    Dim ws As Worksheet

    Dim plSheet As String

    Dim headerRow As Long

    Dim lastRow As Long

    Dim lastCol As Long

    Dim headers() As String

    Dim keyCol As Long

    Dim r As Long

    Dim c As Long

    Dim hdr As String

    Dim val As String

    Dim url As String

    Dim batch As String

    Dim batchFirst As Boolean

    Dim rowJson As String

    Dim out As String

    Dim plErr As String

    Dim savedTotal As Long



    Set ws = ResolveProjectListWs()

    If ws Is Nothing Then

        PostProjectListJsonBatched = ""

        Exit Function

    End If

    plSheet = ws.Name

    If ResolveProjectListOrigStartCol() <= 0 Then

        PostProjectListJsonBatched = ""

        Exit Function

    End If

    headerRow = ResolveProjectListHeaderRow(plSheet)

    If headerRow <= 0 Then

        PostProjectListJsonBatched = ""

        Exit Function

    End If



    lastCol = ProjectListLastHeaderCol(plSheet, headerRow)

    keyCol = ResolveProjectListKeyCol(plSheet, headerRow)

    If keyCol <= 0 Or lastCol <= 0 Then

        PostProjectListJsonBatched = ""

        Exit Function

    End If



    ReDim headers(1 To lastCol)

    For c = 1 To lastCol

        headers(c) = Trim$(CellValue2(plSheet, headerRow, c))

    Next c



    lastRow = FindProjectListLastRow(plSheet, headerRow, keyCol)

    url = apiBase & "/opo-export/import-project-list-json?mc=" & UrlEncodeUtf8(mc)

    batch = "["

    batchFirst = True

    savedTotal = 0



    For r = headerRow + 1 To lastRow

        If Len(CellValue2(plSheet, r, keyCol)) = 0 Then GoTo NextPlBatchRow

        If Not ProjectListRowHasChanges(plSheet, headerRow, lastCol, headers, r) Then GoTo NextPlBatchRow

        rowJson = ProjectListRowToJson(plSheet, lastCol, headers, r)

        If Len(rowJson) <= 2 Then GoTo NextPlBatchRow



        If Not batchFirst Then

            If Len(batch) + Len(rowJson) + 2 > HTTP_BATCH_MAX_CHARS Then

                out = HttpPostUtf8(url, batch & "]")

                If Left$(out, 6) = "ERROR:" Then

                    PostProjectListJsonBatched = out

                    Exit Function

                End If

                plErr = ValidateProjectListApiResponse(out)

                If Len(plErr) > 0 Then

                    PostProjectListJsonBatched = "ERROR:" & plErr

                    Exit Function

                End If

                savedTotal = savedTotal + ParseJsonInt(out, "saved")

                batch = "["

                batchFirst = True

            Else

                batch = batch & ","

            End If

        End If

        batch = batch & rowJson

        batchFirst = False

NextPlBatchRow:

    Next r



    If Not batchFirst Then

        out = HttpPostUtf8(url, batch & "]")

        If Left$(out, 6) = "ERROR:" Then

            PostProjectListJsonBatched = out

            Exit Function

        End If

        plErr = ValidateProjectListApiResponse(out)

        If Len(plErr) > 0 Then

            PostProjectListJsonBatched = "ERROR:" & plErr

            Exit Function

        End If

        savedTotal = savedTotal + ParseJsonInt(out, "saved")

    End If



    PostProjectListJsonBatched = "{""code"":200,""data"":{""saved"":" & CStr(savedTotal) & "}}"

End Function



Private Function ProjectListSheetName() As String

    Dim nm As String

    nm = Trim$(ReadCfgSheetCell(7, 2))

    If Len(nm) > 0 Then

        ProjectListSheetName = nm

        Exit Function

    End If

    ProjectListSheetName = ChrW(39033) & ChrW(30446) & ChrW(28165) & ChrW(21333)

End Function



Private Function ResolveProjectListWs() As Worksheet

    Dim ws As Worksheet

    Dim sh As Worksheet

    Dim nm As String

    On Error Resume Next

    nm = ProjectListSheetName()

    If Len(nm) > 0 Then Set ws = ActiveWorkbook.Worksheets(nm)

    If ws Is Nothing Then Set ws = ActiveWorkbook.Worksheets(PROJECT_LIST_SHEET)

    If ws Is Nothing Then

        For Each sh In ActiveWorkbook.Worksheets

            If sh.Name <> DATA_SHEET And sh.Name <> CFG_SHEET Then

                If FindProjectListHeaderRowByName(sh.Name) > 0 Then

                    Set ws = sh

                    Exit For

                End If

            End If

        Next sh

    End If

    On Error GoTo 0

    Set ResolveProjectListWs = ws

End Function



Private Function IsProjectListKeyHeader(ByVal hdr As String) As Boolean

    Dim h As String

    h = Trim$(hdr)

    If Len(h) = 0 Then

        IsProjectListKeyHeader = False

        Exit Function

    End If

    If h = ChrW(20195) & ChrW(30721) Or UCase$(h) = "PROJECTCODE" Then

        IsProjectListKeyHeader = True

        Exit Function

    End If

    If h = ChrW(39033) & ChrW(30446) & ChrW(20195) & ChrW(30721) Then

        IsProjectListKeyHeader = True

        Exit Function

    End If

    IsProjectListKeyHeader = False

End Function



Private Function IsProjectListNameHeader(ByVal hdr As String) As Boolean

    Dim h As String

    h = Trim$(hdr)

    If Len(h) = 0 Then

        IsProjectListNameHeader = False

        Exit Function

    End If

    If h = ChrW(21517) & ChrW(31216) Or UCase$(h) = "PROJECTNAME" Then

        IsProjectListNameHeader = True

        Exit Function

    End If

    IsProjectListNameHeader = False

End Function



Private Function ProjectListFindNameCol(headers() As String, ByVal lastCol As Long) As Long

    Dim c As Long

    For c = 1 To lastCol

        If IsProjectListNameHeader(headers(c)) Then

            ProjectListFindNameCol = c

            Exit Function

        End If

    Next c

    ProjectListFindNameCol = 0

End Function



Private Function ProjectListFindMcCol(headers() As String, ByVal lastCol As Long) As Long

    Dim c As Long

    Dim h As String

    For c = 1 To lastCol

        h = Trim$(headers(c))

        If UCase$(h) = "MC" Then

            ProjectListFindMcCol = c

            Exit Function

        End If

    Next c

    ProjectListFindMcCol = 0

End Function



Private Function ProjectListLastHeaderCol(ByVal plSheet As String, ByVal headerRow As Long) As Long

    Dim c As Long

    Dim hdr As String

    Dim lastCol As Long

    lastCol = 0

    For c = 1 To 120

        hdr = Trim$(CellValue2(plSheet, headerRow, c))

        If Len(hdr) > 0 Then lastCol = c

    Next c

    ProjectListLastHeaderCol = lastCol

End Function



Private Function FindProjectListKeyCol(ByVal plSheet As String, ByVal headerRow As Long) As Long

    Dim c As Long

    Dim hdr As String

    If headerRow <= 0 Then

        FindProjectListKeyCol = 0

        Exit Function

    End If

    For c = 1 To 120

        hdr = Trim$(CellValue2(plSheet, headerRow, c))

        If IsProjectListKeyHeader(hdr) Then

            FindProjectListKeyCol = c

            Exit Function

        End If

    Next c

    FindProjectListKeyCol = 0

End Function



Private Function ResolveProjectListKeyCol(ByVal plSheet As String, ByVal headerRow As Long) As Long

    Dim v As String

    Dim hdr As String

    Dim scanned As Long

    If headerRow <= 0 Then

        ResolveProjectListKeyCol = 0

        Exit Function

    End If

    scanned = FindProjectListKeyCol(plSheet, headerRow)

    If scanned > 0 Then

        cachedPlKeyCol = scanned

        ResolveProjectListKeyCol = scanned

        Exit Function

    End If

    v = Trim$(ReadCfgSheetCell(10, 2))

    If Len(v) > 0 And IsNumeric(v) Then

        hdr = Trim$(CellValue2(plSheet, headerRow, CLng(v)))

        If IsProjectListKeyHeader(hdr) Then

            cachedPlKeyCol = CLng(v)

            ResolveProjectListKeyCol = cachedPlKeyCol

            Exit Function

        End If

    End If

    ResolveProjectListKeyCol = 0

End Function



Private Function ResolveProjectListHeaderRow(ByVal plSheet As String) As Long

    Dim v As String

    Dim hr As Long

    Dim scanned As Long

    scanned = FindProjectListHeaderRowByName(plSheet)

    If scanned > 0 Then

        cachedPlHeaderRow = scanned

        ResolveProjectListHeaderRow = scanned

        Exit Function

    End If

    If cachedPlHeaderRow > 0 Then

        If FindProjectListKeyCol(plSheet, cachedPlHeaderRow) > 0 Then

            ResolveProjectListHeaderRow = cachedPlHeaderRow

            Exit Function

        End If

        cachedPlHeaderRow = 0

    End If

    v = Trim$(ReadCfgSheetCell(8, 2))

    If Len(v) > 0 And IsNumeric(v) Then

        hr = CLng(v)

        If hr > 0 And FindProjectListKeyCol(plSheet, hr) > 0 Then

            cachedPlHeaderRow = hr

            ResolveProjectListHeaderRow = cachedPlHeaderRow

            Exit Function

        End If

    End If

    ResolveProjectListHeaderRow = 0

End Function



Private Function ResolveProjectListOrigStartCol() As Long

    Dim v As String

    If cachedPlOrigStartCol > 0 Then

        ResolveProjectListOrigStartCol = cachedPlOrigStartCol

        Exit Function

    End If

    v = Trim$(ReadCfgSheetCell(9, 2))

    If Len(v) > 0 And IsNumeric(v) Then

        cachedPlOrigStartCol = CLng(v)

    Else

        cachedPlOrigStartCol = 0

    End If

    ResolveProjectListOrigStartCol = cachedPlOrigStartCol

End Function



Private Function ProjectListOrigText(ByVal plSheet As String, ByVal rowIdx As Long, ByVal dataCol As Long) As String

    Dim origCol As Long

    origCol = ResolveProjectListOrigStartCol()

    If origCol <= 0 Then

        ProjectListOrigText = ""

        Exit Function

    End If

    ProjectListOrigText = CellValue2(plSheet, rowIdx, origCol + dataCol - 1)

End Function



Private Function ProjectListIsIdentityColumn(ByVal hdr As String) As Boolean

    Dim h As String

    h = Trim$(hdr)

    If h = ChrW(20195) & ChrW(30721) Or UCase$(h) = "PROJECTCODE" Then

        ProjectListIsIdentityColumn = True

        Exit Function

    End If

    If h = ChrW(39033) & ChrW(30446) & ChrW(20195) & ChrW(30721) Then

        ProjectListIsIdentityColumn = True

        Exit Function

    End If

    ProjectListIsIdentityColumn = False

End Function



Private Function ProjectListHeaderEditable(ByVal hdr As String) As Boolean

    Dim h As String

    h = Trim$(hdr)

    If Len(h) = 0 Then

        ProjectListHeaderEditable = False

        Exit Function

    End If

    If h = ChrW(20195) & ChrW(30721) Or UCase$(h) = "PROJECTCODE" Then GoTo NotEd

    If h = ChrW(39033) & ChrW(30446) & ChrW(21495) Or UCase$(h) = "PROJECTNO" Then GoTo NotEd

    If h = "MatchProjectName" Or h = ChrW(23450) & ChrW(20301) & ChrW(21517) & ChrW(31216) Then GoTo NotEd

    If h = "MatchMc" Or h = ChrW(23450) & ChrW(20301) & "MC" Then GoTo NotEd

    If h = ChrW(24050) & ChrW(26356) & ChrW(26032) Or h = ChrW(26368) & ChrW(21518) & ChrW(26356) & ChrW(26032) Then GoTo NotEd

    If h = ChrW(24050) & ChrW(26356) & ChrW(26032) Or UCase$(h) = "UPDATEDFLAG" Then GoTo NotEd

    If h = ChrW(26368) & ChrW(21518) & ChrW(26356) & ChrW(26032) Or UCase$(h) = "LASTUPDATEUSER" Then GoTo NotEd

    If h = ChrW(26356) & ChrW(26032) & ChrW(26102) & ChrW(38388) Or UCase$(h) = "UPLOADTIME" Then GoTo NotEd

    ProjectListHeaderEditable = True

    Exit Function

NotEd:

    ProjectListHeaderEditable = False

End Function



Private Function ProjectListRowHasChanges(ByVal plSheet As String, ByVal headerRow As Long, ByVal lastCol As Long, headers() As String, ByVal rowIdx As Long) As Boolean

    Dim c As Long

    Dim hdr As String

    Dim cur As String

    Dim orig As String

    If ResolveProjectListOrigStartCol() <= 0 Then

        ProjectListRowHasChanges = False

        Exit Function

    End If

    For c = 1 To lastCol

        hdr = headers(c)

        If Not ProjectListHeaderEditable(hdr) Then GoTo NextPlChgCol

        cur = CellValue2(plSheet, rowIdx, c)

        orig = ProjectListOrigText(plSheet, rowIdx, c)

        If Len(NormVal(orig)) = 0 And Len(NormVal(cur)) = 0 Then GoTo NextPlChgCol

        If Len(NormVal(orig)) = 0 And Len(NormVal(cur)) > 0 Then

            ProjectListRowHasChanges = True

            Exit Function

        End If

        If ValuesDiffer(cur, orig) Then

            ProjectListRowHasChanges = True

            Exit Function

        End If

NextPlChgCol:

    Next c

End Function



Private Function ProjectListRowToJson(ByVal plSheet As String, ByVal lastCol As Long, headers() As String, ByVal rowIdx As Long) As String

    Dim c As Long

    Dim hdr As String

    Dim cur As String

    Dim orig As String

    Dim json As String

    Dim firstField As Boolean

    Dim nameCol As Long

    Dim mcCol As Long

    Dim matchName As String

    Dim matchMc As String

    json = "{"

    firstField = True

    For c = 1 To lastCol

        hdr = headers(c)

        If Len(hdr) = 0 Then GoTo NextPlJsonCol

        If ProjectListIsIdentityColumn(hdr) Then

            cur = CellValue2(plSheet, rowIdx, c)

            If Not firstField Then json = json & ","

            json = json & """" & JsonEscape(hdr) & """:""" & JsonEscape(cur) & """"

            firstField = False

            GoTo NextPlJsonCol

        End If

        If Not ProjectListHeaderEditable(hdr) Then GoTo NextPlJsonCol

        cur = CellValue2(plSheet, rowIdx, c)

        orig = ProjectListOrigText(plSheet, rowIdx, c)

        If Len(NormVal(orig)) = 0 And Len(NormVal(cur)) = 0 Then GoTo NextPlJsonCol

        If Len(NormVal(orig)) > 0 And Not ValuesDiffer(cur, orig) Then GoTo NextPlJsonCol

        If Not firstField Then json = json & ","

        json = json & """" & JsonEscape(hdr) & """:""" & JsonEscape(cur) & """"

        firstField = False

NextPlJsonCol:

    Next c

    nameCol = ProjectListFindNameCol(headers, lastCol)

    If nameCol > 0 Then

        matchName = ProjectListOrigText(plSheet, rowIdx, nameCol)

        If Len(NormVal(matchName)) = 0 Then matchName = CellValue2(plSheet, rowIdx, nameCol)

        If Len(NormVal(matchName)) > 0 Then

            If Not firstField Then json = json & ","

            json = json & """MatchProjectName"":""" & JsonEscape(matchName) & """"

            firstField = False

        End If

    End If

    mcCol = ProjectListFindMcCol(headers, lastCol)

    If mcCol > 0 Then

        matchMc = ProjectListOrigText(plSheet, rowIdx, mcCol)

        If Len(NormVal(matchMc)) = 0 Then matchMc = CellValue2(plSheet, rowIdx, mcCol)

        If Len(NormVal(matchMc)) > 0 Then

            If Not firstField Then json = json & ","

            json = json & """MatchMc"":""" & JsonEscape(matchMc) & """"

            firstField = False

        End If

    End If

    json = json & "}"

    ProjectListRowToJson = json

End Function



Private Sub RefreshProjectListOrigins()

    Dim ws As Worksheet

    Dim plSheet As String

    Dim headerRow As Long

    Dim lastCol As Long

    Dim lastRow As Long

    Dim headers() As String

    Dim keyCol As Long

    Dim origStart As Long

    Dim r As Long

    Dim c As Long

    Dim hdr As String

    If UCase$(Trim$(ConfigVal(CFG_COL_PL_EDIT))) <> "Y" Then Exit Sub

    origStart = ResolveProjectListOrigStartCol()

    If origStart <= 0 Then Exit Sub

    Set ws = ResolveProjectListWs()

    If ws Is Nothing Then Exit Sub

    plSheet = ws.Name

    headerRow = ResolveProjectListHeaderRow(plSheet)

    If headerRow <= 0 Then Exit Sub

    lastCol = ProjectListLastHeaderCol(plSheet, headerRow)

    keyCol = ResolveProjectListKeyCol(plSheet, headerRow)

    If keyCol <= 0 Or lastCol <= 0 Then Exit Sub

    ReDim headers(1 To lastCol)

    For c = 1 To lastCol

        headers(c) = Trim$(CellValue2(plSheet, headerRow, c))

    Next c

    lastRow = FindProjectListLastRow(plSheet, headerRow, keyCol)

    For r = headerRow + 1 To lastRow

        If Len(CellValue2(plSheet, r, keyCol)) = 0 Then GoTo NextPlOrigRow

        If Not ProjectListRowHasChanges(plSheet, headerRow, lastCol, headers, r) Then GoTo NextPlOrigRow

        For c = 1 To lastCol

            ws.Cells(r, origStart + c - 1).Value2 = CellValue2(plSheet, r, c)

        Next c

NextPlOrigRow:

    Next r

End Sub



Private Function BuildProjectListJson() As String

    If UCase$(Trim$(ConfigVal(CFG_COL_PL_EDIT))) <> "Y" Then

        BuildProjectListJson = "[]"

        Exit Function

    End If

    Dim ws As Worksheet

    Dim plSheet As String

    Dim headerRow As Long

    Dim lastRow As Long

    Dim lastCol As Long

    Dim headers() As String

    Dim colCount As Long

    Dim keyCol As Long

    Dim r As Long

    Dim c As Long

    Dim json As String

    Dim firstRow As Boolean

    Dim firstField As Boolean

    Dim val As String

    Dim hdr As String



    Set ws = ResolveProjectListWs()

    If ws Is Nothing Then

        BuildProjectListJson = "[]"

        Exit Function

    End If

    plSheet = ws.Name



    If ResolveProjectListOrigStartCol() <= 0 Then

        BuildProjectListJson = "[]"

        Exit Function

    End If



    headerRow = ResolveProjectListHeaderRow(plSheet)

    If headerRow <= 0 Then

        BuildProjectListJson = "[]"

        Exit Function

    End If



    lastCol = ProjectListLastHeaderCol(plSheet, headerRow)

    keyCol = ResolveProjectListKeyCol(plSheet, headerRow)

    If keyCol <= 0 Or lastCol <= 0 Then

        BuildProjectListJson = "[]"

        Exit Function

    End If



    ReDim headers(1 To lastCol)

    For c = 1 To lastCol

        headers(c) = Trim$(CellValue2(plSheet, headerRow, c))

    Next c



    lastRow = FindProjectListLastRow(plSheet, headerRow, keyCol)

    json = "["

    firstRow = True

    For r = headerRow + 1 To lastRow

        If Len(CellValue2(plSheet, r, keyCol)) = 0 Then GoTo NextPlRow

        If Not ProjectListRowHasChanges(plSheet, headerRow, lastCol, headers, r) Then GoTo NextPlRow

        If Not firstRow Then json = json & ","

        json = json & ProjectListRowToJson(plSheet, lastCol, headers, r)

        firstRow = False

NextPlRow:

    Next r

    json = json & "]"

    If json = "[]" Then

        BuildProjectListJson = "[]"

    Else

        BuildProjectListJson = json

    End If

End Function



Private Function DiagnoseProjectListPayload() As String

    Dim ws As Worksheet

    Dim plSheet As String

    Dim headerRow As Long

    Dim keyCol As Long

    Dim hdr As String

    Dim c As Long

    Set ws = ResolveProjectListWs()

    If ws Is Nothing Then

        DiagnoseProjectListPayload = "Project list sheet not found. Re-export xlsm (submit-v65+)."

        Exit Function

    End If

    If ResolveProjectListOrigStartCol() <= 0 Then

        DiagnoseProjectListPayload = "Project list: missing export snapshot (_PVA B9). Re-export submit-v65+ xlsm, then edit yellow columns."

        Exit Function

    End If

    plSheet = ws.Name

    headerRow = ResolveProjectListHeaderRow(plSheet)

    If headerRow <= 0 Then

        DiagnoseProjectListPayload = "Project list: no header row with column """ & ChrW(20195) & ChrW(30721) & """ (code). Re-export submit-v65+."

        Exit Function

    End If

    keyCol = ResolveProjectListKeyCol(plSheet, headerRow)

    If keyCol <= 0 Then

        DiagnoseProjectListPayload = "Project list: missing key column (" & ChrW(20195) & ChrW(30721) & "). Re-export submit-v65+."

        Exit Function

    End If

    DiagnoseProjectListPayload = "Project list: no yellow-column changes vs export snapshot (edit 名称/阶段等黄列后再提交)."

End Function



Private Function FindProjectListHeaderRowByName(ByVal sheetName As String) As Long

    Dim r As Long

    Dim c As Long

    Dim hdr As String

    For r = 1 To 5

        For c = 1 To 40

            hdr = Trim$(CellValue2(sheetName, r, c))

            If IsProjectListKeyHeader(hdr) Then

                FindProjectListHeaderRowByName = r

                Exit Function

            End If

        Next c

    Next r

    FindProjectListHeaderRowByName = 0

End Function



Private Function FindProjectListLastRow(ByVal sheetName As String, ByVal headerRow As Long, ByVal keyCol As Long) As Long

    Dim r As Long

    Dim emptyRun As Long

    Dim last As Long

    last = headerRow

    emptyRun = 0

    For r = headerRow + 1 To headerRow + 8000

        If Len(CellValue2(sheetName, r, keyCol)) = 0 Then

            emptyRun = emptyRun + 1

            If emptyRun >= 12 Then Exit For

        Else

            last = r

            emptyRun = 0

        End If

    Next r

    FindProjectListLastRow = last

End Function



Private Function ValidateProjectListApiResponse(ByVal body As String) As String

    If Len(body) = 0 Then

        ValidateProjectListApiResponse = ""

        Exit Function

    End If

    If InStr(1, body, """code"":500", vbTextCompare) > 0 Or InStr(1, body, """code"": 500", vbTextCompare) > 0 Then

        ValidateProjectListApiResponse = "Project list sync failed:" & vbCrLf & body

        Exit Function

    End If

    If InStr(1, body, """errors""", vbTextCompare) > 0 And InStr(1, body, """saved"":0", vbTextCompare) > 0 Then

        ValidateProjectListApiResponse = "Project list sync had errors:" & vbCrLf & body

        Exit Function

    End If

    ValidateProjectListApiResponse = ""

End Function



Private Function FormatProjectListNoSaveHint(ByVal body As String, ByVal sentJson As String) As String

    If Len(sentJson) = 0 Or sentJson = "[]" Then

        FormatProjectListNoSaveHint = ""

        Exit Function

    End If

    If Len(body) = 0 Then

        FormatProjectListNoSaveHint = ""

        Exit Function

    End If

    If ParseJsonInt(body, "saved") > 0 Then

        FormatProjectListNoSaveHint = ""

        Exit Function

    End If

    FormatProjectListNoSaveHint = vbCrLf & "Project list: 0 rows saved on server (check code matches DB, or re-export after editing yellow columns)."

End Function



Private Function FormatProjectListSummary(ByVal body As String) As String

    Dim saved As Long

    If Len(body) = 0 Then

        FormatProjectListSummary = ""

        Exit Function

    End If

    saved = ParseJsonInt(body, "saved")

    If saved <= 0 Then

        FormatProjectListSummary = ""

        Exit Function

    End If

    FormatProjectListSummary = vbCrLf & ChrW(39033) & ChrW(30446) & ChrW(28165) & ChrW(21333) & ChrW(24050) & ChrW(21516) & ChrW(27493) & " " & CStr(saved) & " " & ChrW(34892) & "."

End Function



Private Function FormatSubmitSummary(ByVal body As String) As String

    Dim updated As Long

    updated = ParseJsonInt(body, "updated")

    FormatSubmitSummary = ChrW(25552) & ChrW(20132) & ChrW(25104) & ChrW(21151) & ChrW(65292) & ChrW(26356) & ChrW(26032) & " " & CStr(updated) & " " & ChrW(34892) & "."

End Function



Private Function FormatMarkAllSummary(ByVal body As String, ByVal importUpdated As Long) As String

    Dim flagUpdated As Long

    Dim total As Long

    flagUpdated = ParseJsonIntLast(body, "updated")

    total = ParseJsonIntLast(body, "total")

    Dim s As String

    s = "Mark-all done."

    If importUpdated > 0 Then

        s = s & vbCrLf & "Inventory changes written: " & CStr(importUpdated) & " row(s) (import-json)."

    Else

        s = s & vbCrLf & "No inventory field changes vs DB (import-json updated=0)."

    End If

    s = s & vbCrLf & "Submit flags updated: " & CStr(flagUpdated) & " / " & CStr(total) & " (mark-all)."

    If importUpdated > 0 And flagUpdated = 0 And total > 0 Then

        s = s & vbCrLf & "Note: DB was updated in import-json; mark-all only sets flags (0 if already Y)."

    ElseIf importUpdated = 0 And flagUpdated = 0 And total = 0 Then

        s = s & vbCrLf & "No rows in your MC scope, or re-export xlsm."

    ElseIf importUpdated = 0 And flagUpdated = 0 And total > 0 Then

        s = s & vbCrLf & "No yellow-column changes; submit flags already up to date."

    End If

    FormatMarkAllSummary = s

End Function



Private Function NormalizeApiBase(ByVal apiBase As String) As String

    Dim s As String

    Dim lower As String

    s = Trim$(apiBase)

    lower = LCase$(s)

    If InStr(lower, "://localhost:8091/pva-api") > 0 Then

        s = Replace(s, "://localhost:8091/pva-api", "://127.0.0.1:8082/pva-api", , , vbTextCompare)

    ElseIf InStr(lower, "://127.0.0.1:8091/pva-api") > 0 Then

        s = Replace(s, "://127.0.0.1:8091/pva-api", "://127.0.0.1:8082/pva-api", , , vbTextCompare)

    End If

    NormalizeApiBase = s

End Function



Private Function UrlEncodeUtf8(ByVal s As String) As String

    Dim i As Long

    Dim out As String

    Dim code As Long

    Dim j As Long

    Dim utf8() As Byte



    For i = 1 To Len(s)

        code = AscW(Mid$(s, i, 1))

        If code < 0 Then code = code + 65536



        If IsUrlSafeAscii(code) Then

            out = out & Mid$(s, i, 1)

        ElseIf code < 128 Then

            out = out & "%" & Right$("0" & Hex(code), 2)

        Else

            utf8 = Utf8Bytes(code)

            For j = LBound(utf8) To UBound(utf8)

                out = out & "%" & Right$("0" & Hex(utf8(j)), 2)

            Next j

        End If

    Next i

    UrlEncodeUtf8 = out

End Function



Private Function IsUrlSafeAscii(ByVal code As Long) As Boolean

    IsUrlSafeAscii = False

    If code >= 48 And code <= 57 Then

        IsUrlSafeAscii = True

        Exit Function

    End If

    If code >= 65 And code <= 90 Then

        IsUrlSafeAscii = True

        Exit Function

    End If

    If code >= 97 And code <= 122 Then

        IsUrlSafeAscii = True

        Exit Function

    End If

    If code = 45 Then

        IsUrlSafeAscii = True

        Exit Function

    End If

    If code = 95 Then

        IsUrlSafeAscii = True

        Exit Function

    End If

    If code = 46 Then

        IsUrlSafeAscii = True

        Exit Function

    End If

    If code = 126 Then

        IsUrlSafeAscii = True

    End If

End Function



Private Function Utf8Bytes(ByVal code As Long) As Byte()

    Dim b() As Byte

    If code < &H80 Then

        ReDim b(0 To 0)

        b(0) = CByte(code)

    ElseIf code < &H800 Then

        ReDim b(0 To 1)

        b(0) = CByte(&HC0 Or (code \ &H40))

        b(1) = CByte(&H80 Or (code And &H3F))

    Else

        ReDim b(0 To 2)

        b(0) = CByte(&HE0 Or (code \ &H1000))

        b(1) = CByte(&H80 Or ((code \ &H40) And &H3F))

        b(2) = CByte(&H80 Or (code And &H3F))

    End If

    Utf8Bytes = b

End Function

