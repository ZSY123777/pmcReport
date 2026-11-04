Attribute VB_Name = "PvaSubmitProdDemand"
Option Explicit

Public Const PVA_PP_MACRO_VERSION As String = "pp-submit-v1"

Private Const CFG_SHEET As String = "_PVA"
Private Const CFG_FV_AUTH_ROW As Long = 25
Private Const FV_AUTH_HEADER As String = "X-Budget-Fv-Auth"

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

#If Win64 Then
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

Public Sub PvaSubmitProdDemand()
    On Error GoTo Fail
    Dim apiBase As String, mc As String, ver As String, path As String
    Dim detailSheet As String
    Dim dataStart As Long, headerRow As Long, hiddenCol As Long
    apiBase = Trim$(CfgVal(2))
    mc = Trim$(CfgVal(3))
    ver = Trim$(CfgVal(0))
    If Len(Trim$(CfgVal(4))) > 0 Then
        If Trim$(CfgVal(4)) <> PVA_PP_MACRO_VERSION Then
            MsgBox "宏版本与服务器不一致，请重新导出。", vbExclamation, "投产需求计划"
            Exit Sub
        End If
    End If
    detailSheet = Trim$(CfgVal(5))
    dataStart = CLngSafe(CfgVal(6), 4)
    headerRow = CLngSafe(CfgVal(7), 3)
    hiddenCol = CLngSafe(CfgVal(8), 0)
    path = Trim$(CfgVal(9))
    If Len(path) = 0 Then path = "prod-demand-plan/submit-json"
    If Len(apiBase) = 0 Or Len(mc) = 0 Or Len(ver) = 0 Then
        MsgBox "缺少 API 配置，请从网页重新导出。", vbExclamation, "投产需求计划"
        Exit Sub
    End If
    Dim ws As Worksheet
    Set ws = ResolveDetailSheet(detailSheet, headerRow)
    If ws Is Nothing Then
        MsgBox "未找到投产明细 Sheet。", vbCritical, "投产需求计划"
        Exit Sub
    End If
    hiddenCol = ResolveHiddenRowNoCol(ws, headerRow, hiddenCol)
    If hiddenCol <= 0 Then
        MsgBox "缺少隐藏行号列，请重新导出。", vbCritical, PpMsgTitle()
        Exit Sub
    End If
    Dim json As String
    json = BuildPayloadJson(ws, dataStart, headerRow, hiddenCol)
    If Len(json) = 0 Then
        MsgBox "没有可提交的数据行。", vbInformation, "投产需求计划"
        Exit Sub
    End If
    Dim url As String
    url = NormalizeApiBase(apiBase) & "/" & path & "?versionNo=" & UrlEncodeUtf8(ver) & "&mc=" & UrlEncodeUtf8(mc)
    Dim resp As String
    resp = HttpPostUtf8(url, json)
    If Left$(resp, 6) = "ERROR:" Then
        MsgBox Mid$(resp, 7), vbCritical, "投产需求计划"
    ElseIf InStr(1, resp, """code"":200", vbTextCompare) > 0 Or InStr(1, resp, """code"": 200", vbTextCompare) > 0 Then
        MsgBox "提交成功。" & vbCrLf & Left$(resp, 400), vbInformation, "投产需求计划"
    Else
        MsgBox Left$(resp, 800), vbExclamation, "投产需求计划"
    End If
    Exit Sub
Fail:
    MsgBox "提交异常：" & Err.Description, vbCritical, "投产需求计划"
End Sub

Private Function CfgVal(ByVal row0 As Long) As String
    On Error Resume Next
    CfgVal = Trim$(CStr(Sheets(CFG_SHEET).Cells(row0 + 1, 2).Value))
End Function

Private Function ResolveDetailSheet(ByVal hint As String, ByVal headerRow As Long) As Worksheet
    Dim ws As Worksheet
    On Error Resume Next
    If Not ActiveSheet Is Nothing Then
        If SheetHasDetailHeader(ActiveSheet, headerRow) Then
            Set ResolveDetailSheet = ActiveSheet
            Exit Function
        End If
    End If
    If Len(hint) > 0 Then
        Set ws = Nothing
        Set ws = ThisWorkbook.Worksheets(hint)
        If Not ws Is Nothing Then
            If SheetHasDetailHeader(ws, headerRow) Then
                Set ResolveDetailSheet = ws
                Exit Function
            End If
            Set ResolveDetailSheet = ws
            Exit Function
        End If
    End If
    For Each ws In ThisWorkbook.Worksheets
        If SheetHasDetailHeader(ws, headerRow) Then
            Set ResolveDetailSheet = ws
            Exit Function
        End If
    Next ws
    For Each ws In ThisWorkbook.Worksheets
        If InStr(1, ws.Name, DetailSheetNamePart(), vbTextCompare) > 0 Then
            Set ResolveDetailSheet = ws
            Exit Function
        End If
    Next ws
    For Each ws In ThisWorkbook.Worksheets
        If InStr(1, ws.Name, ChrW(&H586B) & ChrW(&H5199), vbTextCompare) > 0 Then
            Set ResolveDetailSheet = ws
            Exit Function
        End If
    Next ws
End Function

Private Function DetailSheetNamePart() As String
    DetailSheetNamePart = ChrW(&H6295) & ChrW(&H4EA7) & ChrW(&H660E) & ChrW(&H7EC6)
End Function

Private Function SheetHasDetailHeader(ByVal ws As Worksheet, ByVal headerRow As Long) As Boolean
    On Error Resume Next
    If ws Is Nothing Then Exit Function
    If headerRow <= 0 Then headerRow = 3
    If FindHiddenRowNoCol(ws, headerRow) > 0 Then
        SheetHasDetailHeader = True
        Exit Function
    End If
    If FindItemCol(ws, headerRow) > 0 Then SheetHasDetailHeader = True
End Function

Private Function FindHiddenRowNoCol(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim r As Long
    For r = headerRow To 1 Step -1
        FindHiddenRowNoCol = FindHiddenRowNoColOnRow(ws, r)
        If FindHiddenRowNoCol > 0 Then Exit Function
    Next r
    For r = headerRow + 1 To headerRow + 3
        FindHiddenRowNoCol = FindHiddenRowNoColOnRow(ws, r)
        If FindHiddenRowNoCol > 0 Then Exit Function
    Next r
End Function

Private Function PpMsgTitle() As String
    PpMsgTitle = ChrW(&H6295) & ChrW(&H4EA7) & ChrW(&H9700) & ChrW(&H6C42) & ChrW(&H8BA1) & ChrW(&H5212)
End Function

Private Function ResolveHiddenRowNoCol(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal cfgCol As Long) As Long
    Dim found As Long
    If cfgCol > 0 Then
        If Trim$(CStr(ws.Cells(headerRow, cfgCol).Value)) = "_PpRowNo" Then
            ResolveHiddenRowNoCol = cfgCol
            Exit Function
        End If
        If cfgCol > 1 Then
            If Trim$(CStr(ws.Cells(headerRow, cfgCol - 1).Value)) = "_PpRowNo" Then
                ResolveHiddenRowNoCol = cfgCol - 1
                Exit Function
            End If
        End If
    End If
    found = FindHiddenRowNoCol(ws, headerRow)
    If found > 0 Then ResolveHiddenRowNoCol = found
End Function

Private Function FindHiddenRowNoColOnRow(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim c As Long, lastC As Long
    lastC = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastC
        If Trim$(CStr(ws.Cells(headerRow, c).Value)) = "_PpRowNo" Then
            FindHiddenRowNoColOnRow = c
            Exit Function
        End If
    Next c
End Function

Private Function BuildPayloadJson(ByVal ws As Worksheet, ByVal dataStart As Long, ByVal headerRow As Long, ByVal hiddenCol As Long) As String
    Dim lastCol As Long, c As Long, r As Long, lastRow As Long
    Dim itemCol As Long
    itemCol = FindItemCol(ws, headerRow)
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If hiddenCol > 0 And hiddenCol <= lastCol Then lastCol = hiddenCol - 1
    lastRow = ws.Cells(ws.Rows.Count, 1).End(xlUp).Row
    Dim parts As String
    parts = ""
    For r = dataStart To lastRow
        Dim rowNo As Long
        rowNo = CLngSafe(ws.Cells(r, hiddenCol).Value, 0)
        If rowNo <= 0 Then GoTo NextR
        Dim itemTxt As String
        itemTxt = ""
        If itemCol > 0 Then itemTxt = Trim$(CStr(ws.Cells(r, itemCol).Value))
        If Len(itemTxt) = 0 Then GoTo NextR
        For c = 1 To lastCol
            If IsWeekCol(ws, headerRow, c) Then
                Dim cell As Range
                Set cell = ws.Cells(r, c)
                Dim note As String
                note = CellCommentText(cell)
                Dim formulaCell As Boolean
                formulaCell = cell.HasFormula
                If formulaCell And Len(note) = 0 Then GoTo NextC
                Dim v As String
                If formulaCell Then
                    v = ""
                Else
                    v = Trim$(CStr(cell.Value))
                End If
                If Len(parts) > 0 Then parts = parts & ","
                parts = parts & "{""rowNo"":" & CStr(rowNo) & ",""periodColNo"":" & CStr(c) _
                    & ",""formula"":" & IIf(formulaCell, "true", "false") _
                    & ",""value"":""" & JsonEscape(v) & """,""note"":""" & JsonEscape(note) & """}"
            End If
NextC:
        Next c
NextR:
    Next r
    If Len(parts) = 0 Then
        BuildPayloadJson = ""
    Else
        BuildPayloadJson = "{""versionNo"":""" & JsonEscape(CfgVal(0)) & """,""changes"":[" & parts & "]}"
    End If
End Function

Private Function FindItemCol(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim c As Long, lastC As Long
    lastC = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastC
        If Trim$(CStr(ws.Cells(headerRow, c).Value)) = "Item" Then
            FindItemCol = c
            Exit Function
        End If
    Next c
    FindItemCol = 17
End Function

Private Function IsWeekCol(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal colIdx As Long) As Boolean
    Dim t As String
    Dim v As Variant
    v = ws.Cells(headerRow, colIdx).Value
    If IsDate(v) Then
        IsWeekCol = True
        Exit Function
    End If
    t = Trim$(CStr(v))
    If Len(t) = 0 Then Exit Function
    If InStr(1, t, "Total", vbTextCompare) > 0 Then Exit Function
    If InStr(1, t, ChrW(&H6708), vbBinaryCompare) > 0 And InStr(1, t, "/", vbBinaryCompare) = 0 Then Exit Function
    If t Like "####/##/##" Or t Like "####/#/#" Or t Like "####/#/##" Or t Like "####/##/#" Then
        IsWeekCol = True
    End If
End Function

Private Function CellCommentText(ByVal cell As Range) As String
    On Error Resume Next
    CellCommentText = ""
    If cell Is Nothing Then Exit Function
    If cell.Comment Is Nothing Then Exit Function
    CellCommentText = Trim$(Replace(cell.Comment.Text, vbLf, " "))
End Function

Private Function JsonEscape(ByVal s As String) As String
    Dim i As Long, ch As String, out As String
    out = ""
    For i = 1 To Len(s)
        ch = Mid$(s, i, 1)
        Select Case ch
            Case "\": out = out & "\\"
            Case """": out = out & "\"""
            Case Else: out = out & ch
        End Select
    Next i
    JsonEscape = out
End Function

Private Function CLngSafe(ByVal v As Variant, ByVal fallback As Long) As Long
    On Error Resume Next
    If IsNumeric(v) Then CLngSafe = CLng(v) Else CLngSafe = fallback
End Function

Private Function NormalizeApiBase(ByVal apiBase As String) As String
    Dim s As String
    Dim lower As String
    s = Trim$(apiBase)
    Do While Len(s) > 0 And Right$(s, 1) = "/"
        s = Left$(s, Len(s) - 1)
    Loop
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

Private Function HttpPostUtf8(ByVal url As String, ByVal jsonBody As String) As String
    HttpPostUtf8 = HttpRequestUtf8("POST", url, jsonBody, "application/json; charset=utf-8")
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
    Dim host As String, port As Integer, resource As String, secure As Boolean
    ParseHttpUrl url, host, port, resource, secure
    Dim body() As Byte, bodyLen As Long
    bodyLen = 0
    If Len(bodyText) > 0 Then
        body = StringToUtf8Bytes(bodyText)
        bodyLen = UBound(body) - LBound(body) + 1
    End If
#If VBA7 Then
    Dim hInternet As LongPtr, hConnect As LongPtr, hRequest As LongPtr
#Else
    Dim hInternet As Long, hConnect As Long, hRequest As Long
#End If
    hInternet = InternetOpenA("PVA-ProdDemandSubmit/2.0", InternetOpenTypeForHost(host), vbNullString, vbNullString, 0)
    If hInternet = 0 Then HttpRequestUtf8 = "ERROR:InternetOpen failed (" & CStr(Win32Error()) & ").": Exit Function
    ApplyHttpTimeouts hInternet
    hConnect = InternetConnectA(hInternet, host, port, vbNullString, vbNullString, INTERNET_SERVICE_HTTP, 0, 0)
    If hConnect = 0 Then InternetCloseHandle hInternet: HttpRequestUtf8 = "ERROR:InternetConnect failed (" & CStr(Win32Error()) & ").": Exit Function
    ApplyHttpTimeouts hConnect
    Dim reqFlags As Long
    reqFlags = INTERNET_FLAG_RELOAD Or INTERNET_FLAG_NO_CACHE_WRITE
    If secure Then reqFlags = reqFlags Or INTERNET_FLAG_SECURE
    hRequest = HttpOpenRequestA(hConnect, verb, resource, "HTTP/1.1", vbNullString, 0, reqFlags, 0)
    If hRequest = 0 Then InternetCloseHandle hConnect: InternetCloseHandle hInternet: HttpRequestUtf8 = "ERROR:HttpOpenRequest failed (" & CStr(Win32Error()) & ").": Exit Function
    ApplyHttpTimeouts hRequest
    Dim headers As String
    Dim authTok As String
    authTok = Trim$(CfgVal(CFG_FV_AUTH_ROW - 1))
    headers = "Content-Type: " & contentType & vbCrLf _
        & "Content-Length: " & CStr(bodyLen) & vbCrLf _
        & "Accept: application/json" & vbCrLf
    If Len(authTok) > 0 Then
        headers = headers & FV_AUTH_HEADER & ": " & authTok & vbCrLf
    End If
    Dim hdrAdded As Long
    hdrAdded = HttpAddRequestHeadersA(hRequest, headers, HTTP_ADDREQ_TYPE_ADD Or &H80000000, -1)
    Dim sentOk As Boolean
    sentOk = False
    If hdrAdded <> 0 Then
        sentOk = HttpSendRequestDirect(hRequest, vbNullString, body, bodyLen)
        If Not sentOk Then sentOk = HttpSendRequestExBody(hRequest, body, bodyLen)
    Else
        sentOk = HttpSendRequestDirect(hRequest, headers, body, bodyLen)
        If Not sentOk Then sentOk = HttpSendRequestExBodyLegacy(hRequest, headers, body, bodyLen)
    End If
    If Not sentOk Then
        InternetCloseHandle hRequest: InternetCloseHandle hConnect: InternetCloseHandle hInternet
        HttpRequestUtf8 = "ERROR:HttpSendRequest failed (" & CStr(Win32Error()) & ")."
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
    Dim sent As Long, hdrLen As Long
    hdrLen = IIf(Len(headers) > 0, Len(headers), 0)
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
    If HttpSendRequestExA(hRequest, VarPtr(ib), 0, 0, 0) = 0 Then Exit Function
    If bodyLen > 0 Then
        Dim written As Long
        written = 0
        If InternetWriteFile(hRequest, VarPtrByte(body), bodyLen, written) = 0 Then HttpEndRequestA hRequest, 0, 0, 0: Exit Function
        If written <> bodyLen Then HttpEndRequestA hRequest, 0, 0, 0: Exit Function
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
    If HttpSendRequestExA(hRequest, VarPtr(ib), 0, 0, 0) = 0 Then Exit Function
    If bodyLen > 0 Then
        Dim written As Long
        written = 0
        If InternetWriteFile(hRequest, VarPtrByte(body), bodyLen, written) = 0 Then HttpEndRequestA hRequest, 0, 0, 0: Exit Function
        If written <> bodyLen Then HttpEndRequestA hRequest, 0, 0, 0: Exit Function
    End If
    HttpSendRequestExBodyLegacy = (HttpEndRequestA(hRequest, 0, 0, 0) <> 0)
    Exit Function
Fail:
    HttpSendRequestExBodyLegacy = False
End Function

Private Sub ParseHttpUrl(ByVal url As String, ByRef host As String, ByRef port As Integer, ByRef resource As String, ByRef secure As Boolean)
    Dim s As String, p As Long
    s = Trim$(url)
    secure = False
    If LCase$(Left$(s, 8)) = "https://" Then secure = True: s = Mid$(s, 9)
    If LCase$(Left$(s, 7)) = "http://" Then s = Mid$(s, 8)
    p = InStr(1, s, "/")
    If p > 0 Then
        resource = Mid$(s, p)
        s = Left$(s, p - 1)
    Else
        resource = "/"
    End If
    p = InStr(1, s, ":")
    If p > 0 Then
        host = Left$(s, p - 1)
        port = CInt(Mid$(s, p + 1))
    Else
        host = s
        port = IIf(secure, 443, 80)
    End If
End Sub

#If VBA7 Then
Private Function VarPtrByte(buf() As Byte) As LongPtr
    If (Not Not buf) = 0 Then VarPtrByte = 0 Else VarPtrByte = VarPtr(buf(LBound(buf)))
End Function

Private Function InternetReadAll(ByVal hRequest As LongPtr) As String
#Else
Private Function VarPtrByte(buf() As Byte) As Long
    If (Not Not buf) = 0 Then VarPtrByte = 0 Else VarPtrByte = VarPtr(buf(LBound(buf)))
End Function

Private Function InternetReadAll(ByVal hRequest As Long) As String
#End If
    Dim chunk(0 To 8191) As Byte, got As Long, all() As Byte, total As Long, i As Long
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
    Dim i As Long, out As String, b As Long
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
    Win32Error = GetLastError()
End Function
