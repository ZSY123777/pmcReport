Attribute VB_Name = "SapModelUpload"
Option Explicit

' 打开模板时在机种对应表上放一键上传按钮。
Public Sub EnsureButton()
    Dim ws As Worksheet
    Dim i As Long
    Dim btn As Object
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets("机种对应")
    If ws Is Nothing Then Set ws = ThisWorkbook.Worksheets(1)
    On Error GoTo 0
    If ws Is Nothing Then Exit Sub
    For i = 1 To ws.Buttons.Count
        If ws.Buttons(i).Name = "SapModelUploadBtn" Then Exit Sub
    Next i
    Set btn = ws.Buttons.Add(280, 8, 90, 24)
    btn.Name = "SapModelUploadBtn"
    btn.Caption = "一键上传"
    btn.OnAction = "一键上传"
End Sub

Public Sub 一键上传()
    Dim api As String
    Dim tok As String
    Dim copyPath As String
    Dim resp As String
    Dim msg As String

    On Error GoTo EH
    api = Cfg(1)
    tok = Cfg(2)
    If Len(api) = 0 Then
        MsgBox "模板没有接口地址，请重新下载模板。", vbExclamation, "机种对应"
        Exit Sub
    End If
    If Len(tok) = 0 Then
        MsgBox "模板没有登录信息，请重新下载模板。", vbExclamation, "机种对应"
        Exit Sub
    End If
    If Not HeadersOk() Then
        MsgBox "前十行十列里找不到机种-PC、机种-MC。", vbExclamation, "机种对应"
        Exit Sub
    End If

    ' 本机 .xlsm/.xlsx 副本会被加密，宏读到的就不是工作簿。临时副本用 .zip。
    copyPath = Environ$("TEMP") & "\sapmodel_up_" & Format$(Now, "yyyymmddhhnnss") & ".zip"
    Application.DisplayAlerts = False
    ThisWorkbook.SaveCopyAs copyPath
    Application.DisplayAlerts = True

    resp = PostFile(api & "/deliveryRate/import?kind=sapmodel", copyPath, tok, UploadFileName())
    SafeKill copyPath

    If UploadOk(resp) Then
        MsgBox "上传成功。到机种对应页刷新即可看到新版本。", vbInformation, "机种对应"
    Else
        msg = JsonMessage(resp)
        If Len(msg) = 0 Then msg = resp
        MsgBox "上传失败：" & msg, vbCritical, "机种对应"
    End If
    Exit Sub
EH:
    Application.DisplayAlerts = True
    If Len(copyPath) > 0 Then SafeKill copyPath
    MsgBox "上传失败：" & Err.Description, vbCritical, "机种对应"
End Sub

Private Function Cfg(ByVal rowNo As Long) As String
    Dim ws As Worksheet
    On Error Resume Next
    Set ws = ThisWorkbook.Worksheets("_机种对应")
    On Error GoTo 0
    If ws Is Nothing Then
        Cfg = ""
    Else
        Cfg = Trim$(CStr(ws.Cells(rowNo, 1).Value))
    End If
End Function

Private Function HeadersOk() As Boolean
    Dim ws As Worksheet
    Dim r As Long
    Dim c As Long
    Dim pcR As Long
    Dim mcR As Long
    Dim text As String

    pcR = 0
    mcR = 0
    For Each ws In ThisWorkbook.Worksheets
        If ws.Visible = xlSheetVisible Then
            For r = 1 To 10
                For c = 1 To 10
                    text = Trim$(CStr(ws.Cells(r, c).Value))
                    If text = "机种-PC" And pcR = 0 Then pcR = r
                    If text = "机种-MC" And mcR = 0 Then mcR = r
                Next c
            Next r
            If pcR > 0 And mcR > 0 Then
                HeadersOk = (pcR = mcR)
                Exit Function
            End If
            pcR = 0
            mcR = 0
        End If
    Next ws
    HeadersOk = False
End Function

Private Function UploadFileName() As String
    Dim name As String
    name = Trim$(ThisWorkbook.Name)
    If Len(name) = 0 Then name = "机种对应.xlsm"
    UploadFileName = Replace(name, """", "")
End Function

Private Function PostFile(ByVal url As String, ByVal path As String, ByVal tok As String, ByVal fileName As String) As String
    Dim http As Object
    Dim stm As Object
    Dim boundary As String
    Dim head As String
    Dim tail As String
    Dim body As Variant

    boundary = "----SapModel" & Format$(Now, "yyyymmddhhnnss")
    head = "--" & boundary & vbCrLf _
        & "Content-Disposition: form-data; name=""fileName""" & vbCrLf & vbCrLf _
        & fileName & vbCrLf _
        & "--" & boundary & vbCrLf _
        & "Content-Disposition: form-data; name=""file""; filename=""" & fileName & """" & vbCrLf _
        & "Content-Type: application/vnd.ms-excel.sheet.macroEnabled.12" & vbCrLf & vbCrLf
    tail = vbCrLf & "--" & boundary & "--" & vbCrLf

    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.Write Utf8Bytes(head)
    stm.Write ReadBytes(path)
    stm.Write Utf8Bytes(tail)
    stm.Position = 0
    body = stm.Read
    stm.Close

    Set http = CreateObject("WinHttp.WinHttpRequest.5.1")
    http.SetTimeouts 30000, 30000, 120000, 120000
    http.Open "POST", url, False
    http.SetRequestHeader "Content-Type", "multipart/form-data; boundary=" & boundary
    http.SetRequestHeader "X-Budget-Fv-Auth", tok
    http.SetRequestHeader "Accept", "application/json; charset=utf-8"
    http.Send body
    PostFile = CStr(http.Status) & vbLf & Utf8Text(http.ResponseBody)
End Function

Private Function UploadOk(ByVal resp As String) As Boolean
    Dim body As String
    body = JsonBody(resp)
    UploadOk = (InStr(1, body, """code"":200") > 0) Or (InStr(1, body, """code"": 200") > 0)
End Function

Private Function JsonMessage(ByVal resp As String) As String
    Dim body As String
    Dim p As Long
    Dim q As Long
    body = JsonBody(resp)
    p = InStr(1, body, """message""")
    If p = 0 Then
        JsonMessage = body
        Exit Function
    End If
    p = InStr(p, body, ":")
    If p = 0 Then
        JsonMessage = body
        Exit Function
    End If
    p = InStr(p, body, """")
    If p = 0 Then
        JsonMessage = body
        Exit Function
    End If
    q = InStr(p + 1, body, """")
    If q = 0 Then
        JsonMessage = Mid$(body, p + 1)
    Else
        JsonMessage = Mid$(body, p + 1, q - p - 1)
    End If
End Function

Private Function JsonBody(ByVal resp As String) As String
    Dim p As Long
    p = InStr(1, resp, vbLf)
    If p > 0 Then
        JsonBody = Mid$(resp, p + 1)
    Else
        JsonBody = resp
    End If
End Function

Private Function Utf8Bytes(ByVal text As String) As Byte()
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 2
    stm.Charset = "utf-8"
    stm.Open
    stm.WriteText text
    stm.Position = 0
    stm.Type = 1
    If stm.Size > 3 Then stm.Position = 3
    Utf8Bytes = stm.Read
    stm.Close
End Function

Private Function Utf8Text(ByVal bytes As Variant) As String
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.Write bytes
    stm.Position = 0
    stm.Type = 2
    stm.Charset = "utf-8"
    Utf8Text = stm.ReadText
    stm.Close
End Function

Private Function ReadBytes(ByVal path As String) As Byte()
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.LoadFromFile path
    ReadBytes = stm.Read
    stm.Close
End Function

Private Sub SafeKill(ByVal path As String)
    On Error Resume Next
    If Len(Dir$(path)) > 0 Then Kill path
    On Error GoTo 0
End Sub
