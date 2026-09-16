Attribute VB_Name = "PvaSubmit"
Option Explicit

Public Const PVA_MACRO_VERSION As String = "submit-v51"

Private Const CFG_SHEET As String = "_PVA"
Private Const DATA_SHEET As String = "PVA_Inventory"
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
Private Const CFG_COL_MAP_START As Long = 31
Private Const CFG_COL_LAST_ROW As Long = 41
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
Private Const CFG_PVA_EXPORTED_ROWS As Long = 23
Private Const VALIDATE_TAIL_ROWS As Long = 30

Private colIndexCache(0 To 9) As Long
Private colIndexCacheReady As Boolean
Private cachedOrigStartCol As Long
Private cachedOrigFullStartCol As Long
Private cachedLastDataRow As Long
Private cachedLastDataRowReady As Boolean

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
    PvaDebugCfgSnapshot = "twb=" & ThisWorkbook.Name & ";awb=" & ActiveWorkbook.Name _
        & ";api=" & DataCell(CFG_ROW, CFG_COL_API) _
        & ";mc=" & DataCell(CFG_ROW, CFG_COL_MC) _
        & ";matCol=" & CStr(colIndexCache(1)) _
        & ";lastRow=" & DataCell(CFG_ROW, CFG_COL_LAST_ROW)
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
        MsgBox Mid$(result, 8), vbCritical, "PVA Submit"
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
    stepName = "read-config"
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    calcMode = Application.Calculation
    Application.Calculation = xlCalculationManual
    Application.StatusBar = "PVA: preparing submit..."
    ResetSubmitCache
    On Error GoTo Fail

    Dim apiBase As String
    Dim mc As String
    Dim versionNo As String
    Dim canEdit As String
    apiBase = NormalizeApiBase(ConfigVal(CFG_COL_API))
    mc = ConfigVal(CFG_COL_MC)
    versionNo = ConfigVal(CFG_COL_VER)
    canEdit = UCase$(Trim$(ConfigVal(CFG_COL_EDIT)))

    If Len(apiBase) = 0 Or Len(mc) = 0 Or Len(versionNo) = 0 Then
        ExecuteSubmit = "WARN:Missing API config. Please re-export from SAP inventory page."
        GoTo CleanUp
    End If
    If canEdit = "N" Then
        ExecuteSubmit = "WARN:Account [" & mc & "] is view-only and cannot submit." & vbCrLf _
            & "View-all users (e.g. admin) can export but not upload." & vbCrLf _
            & "Please use your MC account export, or ask admin."
        GoTo CleanUp
    End If

    stepName = "confirm"
    ' 直接执行，不弹确认框（避免打断且减少未响应感）

    Dim url As String
    Dim out As String
    Dim validateErr As String
    Dim jsonBody As String
    Dim batchErr As String
    Dim importUrl As String
    Dim markUrl As String

    stepName = "validate"
    Application.StatusBar = "PVA: validating rows..."
    validateErr = ValidateBeforeSubmit(markAll)
    If Len(validateErr) > 0 Then
        ExecuteSubmit = "ERROR: " & validateErr
        GoTo CleanUp
    End If

    If markAll Then
        importUrl = apiBase & "/inventory-export/import-json?versionNo=" & UrlEncodeUtf8(versionNo) & "&mc=" & UrlEncodeUtf8(mc)
        markUrl = apiBase & "/inventory-export/mark-all?versionNo=" & UrlEncodeUtf8(versionNo) & "&mc=" & UrlEncodeUtf8(mc)
        stepName = "mark-all-import"
        Application.StatusBar = "PVA: submitting changes..."
        batchErr = PostInventoryJsonBatched(importUrl)
        If Left$(batchErr, 6) = "ERROR:" Then
            out = batchErr
        ElseIf Len(batchErr) > 0 Then
            out = batchErr
        Else
            stepName = "mark-all-flags"
            Application.StatusBar = "PVA: marking all rows submitted..."
            out = HttpPutUtf8(markUrl, "")
        End If
    Else
        stepName = "build-json"
        Application.StatusBar = "PVA: building payload..."
        jsonBody = BuildInventoryJson()
        If jsonBody = "[]" Then
            ExecuteSubmit = "WARN:No changed cells to submit." & vbCrLf _
                & "Edit yellow columns first, then submit. Re-export if this is an old file."
            GoTo CleanUp
        End If

        stepName = "post"
        Application.StatusBar = "PVA: posting to server..."
        url = apiBase & "/inventory-export/import-json?versionNo=" & UrlEncodeUtf8(versionNo) & "&mc=" & UrlEncodeUtf8(mc)
        out = HttpPostUtf8(url, jsonBody)
    End If

    If Left$(out, 6) = "ERROR:" Then
        ExecuteSubmit = "ERROR: Submit failed:" & vbCrLf & Mid$(out, 7)
        GoTo CleanUp
    End If

    Dim apiErr As String
    apiErr = ValidateApiResponse(out, markAll)
    If Len(apiErr) > 0 Then
        ExecuteSubmit = "ERROR: " & apiErr
        GoTo CleanUp
    End If

    If markAll Then
        RefreshSubmittedOrigins
        ExecuteSubmit = "INFOA:" & FormatMarkAllSummary(out)
    Else
        RefreshSubmittedOrigins
        ExecuteSubmit = "INFO: " & FormatSubmitSummary(out)
    End If
    GoTo CleanUp

Fail:
    Dim hint As String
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
    colIndexCacheReady = True
End Sub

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

Private Function ValidateApiResponse(ByVal body As String, ByVal markAll As Boolean) As String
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
        If markAll Then
            ValidateApiResponse = "Mark-all did not update any rows (updated=0)." & vbCrLf & body
        Else
            ValidateApiResponse = "No rows updated (updated=0)." & vbCrLf _
                & "Excel may not have read your edited cell. Save the file and retry, or use web import." & vbCrLf & body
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
    fieldKeys = Array("Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")
    For i = 0 To 9
        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))
    Next i
    If cols(1) <= 0 Then Exit Sub

    Dim ws As Worksheet
    Set ws = ActiveWorkbook.Worksheets(DATA_SHEET)
    Dim lastRow As Long
    Dim r As Long
    lastRow = ResolveLastDataRow(cols(1))
    For r = DATA_START_ROW To lastRow
        If Len(CellValue2(DATA_SHEET, r, cols(1))) = 0 Then GoTo NextOrigRow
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
    fieldKeys = Array("Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")
    For i = 0 To 9
        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))
    Next i
    If cols(1) <= 0 Then Exit Sub

    Dim ws As Worksheet
    Set ws = ActiveWorkbook.Worksheets(DATA_SHEET)
    Dim lastRow As Long
    Dim r As Long
    lastRow = ResolveLastDataRow(cols(1))
    For r = DATA_START_ROW To lastRow
        If Len(CellValue2(DATA_SHEET, r, cols(1))) = 0 Then GoTo NextAllOrig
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

Private Function GuardedValuesDiffer(ByVal cur As String, ByVal orig As String, ByVal rowIdx As Long, ByVal lastExportRow As Long) As Boolean
    If Len(NormVal(orig)) = 0 And rowIdx <= lastExportRow Then
        GuardedValuesDiffer = False
        Exit Function
    End If
    GuardedValuesDiffer = ValuesDiffer(cur, orig)
End Function

Private Function SnapText(ByVal rowIdx As Long, ByVal colIdx As Long) As String
    SnapText = CellValue2(DATA_SHEET, rowIdx, colIdx)
End Function

Private Function OrigText(ByVal rowIdx As Long, ByVal fieldIdx As Long) As String
    OrigText = SnapText(rowIdx, ResolveOrigStartCol() + fieldIdx)
End Function

Private Function RowHasChanges(ByVal rowIdx As Long, cols() As Long) As Boolean
    Dim i As Long
    Dim cur As String
    Dim orig As String
    For i = 3 To 9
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
    ' 轻量校验：只拦「粘贴的新行」。禁止改非黄列、重复行等由 API import-json 校验。
    Dim cols(0 To 9) As Long
    Dim fieldKeys As Variant
    Dim i As Long
    fieldKeys = Array("Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")
    For i = 0 To 9
        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))
    Next i
    If cols(1) <= 0 Then
        ValidateBeforeSubmit = "Missing MaterialNo column map. Please re-export (submit-v22+)."
        Exit Function
    End If

    Dim lastExportRow As Long
    Dim scanLastRow As Long
    Dim r As Long
    Dim mat As String
    lastExportRow = ResolveLastDataRow(cols(1))
    scanLastRow = lastExportRow + VALIDATE_TAIL_ROWS

    For r = DATA_START_ROW To scanLastRow
        mat = CellValue2(DATA_SHEET, r, cols(1))
        If Len(mat) = 0 Then GoTo NextRow
        If Len(OrigText(r, 1)) = 0 Then
            ValidateBeforeSubmit = ValidationPrefix(r) & ValidationMsg(CFG_PVA_MSG_NEW_ROW)
            Exit Function
        End If
NextRow:
    Next r

    ValidateBeforeSubmit = ""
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
    fieldKeys = Array("Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")

    Dim cols(0 To 9) As Long
    Dim i As Long
    For i = 0 To 9
        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))
    Next i
    If cols(1) <= 0 Then
        Err.Raise vbObjectError + 514, "BuildInventoryJson", "Missing MaterialNo column map. Please re-export (submit-v11+)."
    End If

    Dim lastRow As Long
    lastRow = ResolveLastDataRow(cols(1))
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
        If Len(CellValue2(DATA_SHEET, r, cols(1))) = 0 Then GoTo NextRow
        If Len(OrigText(r, 1)) = 0 Then GoTo NextRow
        If Not RowHasChanges(r, cols) Then GoTo NextRow
        If Not first Then json = json & ","
        json = json & RowToJsonChanged(r, fieldKeys, cols)
        first = False
NextRow:
    Next r

    json = json & "]"
    BuildInventoryJson = json
End Function

Private Function PostInventoryJsonBatched(ByVal url As String) As String
    Dim fieldKeys As Variant
    Dim cols(0 To 9) As Long
    Dim i As Long
    Dim lastRow As Long
    Dim r As Long
    Dim batch As String
    Dim batchFirst As Boolean
    Dim rowJson As String
    Dim out As String
    Dim apiErr As String

    fieldKeys = Array("Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")
    For i = 0 To 9
        cols(i) = ResolveColIndex(CStr(fieldKeys(i)))
    Next i
    If cols(1) <= 0 Then
        PostInventoryJsonBatched = "ERROR:Missing MaterialNo column map. Please re-export."
        Exit Function
    End If

    lastRow = ResolveLastDataRow(cols(1))
    If lastRow < DATA_START_ROW Then
        PostInventoryJsonBatched = ""
        Exit Function
    End If

    batch = "["
    batchFirst = True

    For r = DATA_START_ROW To lastRow
        If Len(CellValue2(DATA_SHEET, r, cols(1))) = 0 Then GoTo NextBatchRow
        If Len(OrigText(r, 1)) = 0 Then GoTo NextBatchRow
        If (r - DATA_START_ROW) Mod 200 = 0 Then
            Application.StatusBar = "PVA: scanning row " & r & "..."
            DoEvents
        End If
        If Not RowHasChanges(r, cols) Then GoTo NextBatchRow

        rowJson = RowToJsonChanged(r, fieldKeys, cols)

        If Not batchFirst Then
            If Len(batch) + Len(rowJson) + 2 > HTTP_BATCH_MAX_CHARS Then
                out = HttpPostUtf8(url, batch & "]")
                If Left$(out, 6) = "ERROR:" Then
                    PostInventoryJsonBatched = out
                    Exit Function
                End If
                apiErr = ValidateImportBatchResponse(out)
                If Len(apiErr) > 0 Then
                    PostInventoryJsonBatched = apiErr
                    Exit Function
                End If
                batch = "["
                batchFirst = True
            Else
                batch = batch & ","
            End If
        End If

        batch = batch & rowJson
        batchFirst = False
NextBatchRow:
    Next r

    If Not batchFirst Then
        out = HttpPostUtf8(url, batch & "]")
        If Left$(out, 6) = "ERROR:" Then
            PostInventoryJsonBatched = out
            Exit Function
        End If
        apiErr = ValidateImportBatchResponse(out)
        If Len(apiErr) > 0 Then
            PostInventoryJsonBatched = apiErr
            Exit Function
        End If
    End If

    PostInventoryJsonBatched = ""
End Function

Private Function ResolveColIndex(ByVal fieldName As String) As Long
    Dim fieldIdx As Long
    EnsureColIndexCache
    fieldIdx = FieldIndex(fieldName)
    If fieldIdx >= 0 And colIndexCache(fieldIdx) > 0 Then
        ResolveColIndex = colIndexCache(fieldIdx)
        Exit Function
    End If
    ResolveColIndex = FindFieldColOnRow3(fieldName)
End Function

Private Function FieldIndex(ByVal fieldName As String) As Long
    Dim names As Variant
    Dim i As Long
    names = Array("Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")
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
    For c = 1 To 55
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
        If i <= 2 Then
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

Private Function ResolveLastDataRow(ByVal matCol As Long) As Long
    Dim v As String
    If cachedLastDataRowReady Then
        ResolveLastDataRow = cachedLastDataRow
        Exit Function
    End If
    v = Trim$(DataCell(CFG_ROW, CFG_COL_LAST_ROW))
    If Len(v) = 0 Or Not IsNumeric(v) Then
        v = Trim$(PvaCfgCell(CFG_PVA_LAST_ROW))
    End If
    If Len(v) > 0 And IsNumeric(v) Then
        cachedLastDataRow = CLng(v)
    Else
        cachedLastDataRow = FindLastDataRowFast(matCol)
    End If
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
    headers = "Content-Type: " & contentType & vbCrLf _
        & "Content-Length: " & CStr(bodyLen) & vbCrLf _
        & "Accept: application/json" & vbCrLf

    Dim sentOk As Boolean
    sentOk = False
    If bodyLen <= HTTP_BODY_EX_THRESHOLD Then
        sentOk = HttpSendRequestDirect(hRequest, headers, body, bodyLen)
    End If
    If Not sentOk Then
        sentOk = HttpSendRequestExBody(hRequest, headers, body, bodyLen)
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
    If bodyLen > 0 Then
        sent = HttpSendRequestA(hRequest, headers, Len(headers), VarPtrByte(body), bodyLen)
    Else
        sent = HttpSendRequestA(hRequest, headers, Len(headers), 0, 0)
    End If
    HttpSendRequestDirect = (sent <> 0)
    Exit Function
Fail:
    HttpSendRequestDirect = False
End Function

#If VBA7 Then
Private Function HttpSendRequestExBody(ByVal hRequest As LongPtr, ByVal headers As String, body() As Byte, ByVal bodyLen As Long) As Boolean
#Else
Private Function HttpSendRequestExBody(ByVal hRequest As Long, ByVal headers As String, body() As Byte, ByVal bodyLen As Long) As Boolean
#End If
    On Error GoTo Fail

    Dim ib As INTERNET_BUFFERS
    ib.dwStructSize = INTERNET_BUFFERS_SIZE
#If Win64 Then
    ib.padding0 = 0
#End If
    ib.lpcszHeader = StrPtr(headers)
    ib.dwHeadersLength = Len(headers)
    ib.dwBufferTotal = bodyLen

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

Private Function FormatSubmitSummary(ByVal body As String) As String
    Dim updated As Long
    updated = ParseJsonInt(body, "updated")
    FormatSubmitSummary = ChrW(25552) & ChrW(20132) & ChrW(25104) & ChrW(21151) & ChrW(65292) & ChrW(26356) & ChrW(26032) & " " & CStr(updated) & " " & ChrW(34892) & "."
End Function

Private Function FormatMarkAllSummary(ByVal body As String) As String
    Dim updated As Long
    Dim total As Long
    updated = ParseJsonIntLast(body, "updated")
    total = ParseJsonIntLast(body, "total")
    FormatMarkAllSummary = ChrW(20840) & ChrW(37096) & ChrW(25552) & ChrW(20132) & ChrW(23436) & ChrW(25104) & "。" & vbCrLf _
        & ChrW(24050) & ChrW(26631) & ChrW(35760) & ChrW(25552) & ChrW(20132) & ChrW(65306) & CStr(updated) & " / " & CStr(total)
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
    IsUrlSafeAscii = (code >= 48 And code <= 57) _
        Or (code >= 65 And code <= 90) _
        Or (code >= 97 And code <= 122) _
        Or code = 45 Or code = 95 Or code = 46 Or code = 126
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
