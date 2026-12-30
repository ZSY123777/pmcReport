Attribute VB_Name = "MpsRefresh"
' 宏列表顺序：⑴拆分 ⑵项目增删 ⑶提交手改 ⑷生成产销 ⑸刷新月格 ⑹映射排序 ⑺校验 ⑻去掉底色 ⑼同步项目信息 ⑽批量统一格式 ⑾公式转数值 ⑿修复瓶颈公式 一键改年度。
' 公式转数值：列出本工作簿里的表，可选几张，也可全部。不读产销配置。
' ⑽批量统一格式：数据区项目信息列先整块拆开，再检查空行并补公式，然后假合并。已有内容不改。
' ⑿修复瓶颈公式：独立写公式（不调用刷新项目瓶颈合计）；只改项目表瓶颈物料周/月，其它表/行不动。
' 序号用括号数字 ⑴～⑿。不用 ⑪（GBK 无此字会变 ?）；也不用 11 开头（VBA 过程名不能以数字起头）。
' ②数值版与⑤算法相同，但月格、上部、返修写成数。⑤本身仍写公式。数值版和重新下载不出现在宏列表。
' 各宏开始时自己核对版本。旧表认源码仍靠 Sub ①生成产销模板 这几个字，不认宏自己的编号。
' 格式只交给「样式格式刷」（及逻辑宏收尾调用的同一套）。其它宏只写数/公式/增删行，不中途假合并、不铺数据区边框。
' 厂别、表头、上部类别、套内类别、年度窗口都从产销配置接口读，不在这里写死。
' 每个宏开始时读一次产销配置，进到各张表之后不再读。公式用相对引用，不写 $。
' 执行前对一下宏版本。对不上服务器上的号，当前这份不改表；换上服务器的宏之后才继续。

' 没写到工作簿上时的后备。下载时会把当时的环境写进名称 MpsApiBase，优先用那个。
Private Const 默认接口根 As String = "http://127.0.0.1:8081/poi-api"
' 厂别|部门|拆解率|返修率|良率。条目用分号隔开。对不上时用 0.975、0.91、0.57。
Private Const 返修参数 As String = _
    "1000|量产|0.975|0.91|0.57;1000|RD|0.98|0.88|0.57;1000|智禾|0.975|0.91|0.57;" & _
    "2000|量产|0.985|0.93|0.57;2000|RD|0.985|0.93|0.57;2000|智禾|0.985|0.93|0.57;" & _
    "5000|量产|0.985|0.93|0.57;5000|RD|0.985|0.90|0.57;5000|智禾|0.985|0.92|0.57;" & _
    "6000|量产|1.00|1.00|0.57;6000|RD|1.00|1.00|0.57;6000|智禾|1.00|1.00|0.57;" & _
    "HA|量产|0.975|0.91|0.57;HA|RD|0.975|0.91|0.57;HA|智禾|1.00|1.00|0.57"
' 扫描/刷格式硬上限：假合并样例曾写到表底百万行，会把 UsedRange 撑爆。
Private Const 扫描行上限 As Long = 5000
Private Const 扫描列上限 As Long = 256
Private 配置正文 As String
Private 配置厂别 As Collection
Private 配置旧厂 As Collection
' 旧厂→新厂平行数组（formerFrom / formerTo），下标一一对应。
Private 配置旧厂从 As Collection
Private 配置旧厂到 As Collection
Private 配置从不 As Collection
Private 配置套 As Collection
Private 配置集团套 As Collection
Private 配置停 As Collection
Private 配置跳过月 As Collection
Private 配置校验表 As Collection
Private 配置项目表 As Collection
Private 配置差异 As Collection
Private 配置被减 As Collection
Private 配置减数 As Collection
Private 配置上部集团类 As Collection
Private 配置上部部门类 As Collection
Private 配置上部部门 As Collection
Private 配置上部各自 As Collection
Private 配置分厂表头 As Collection
Private 配置分厂合计名 As String
Private 配置分厂备注名 As String
Private 配置生效月 As String
Private 配置分厂年 As Collection
Private 配置项目年 As Collection
Private 本次月版本 As String
Private 配置表头行 As Long
Private 配置数据起 As Long
Private 配置已读 As Boolean
Private 上次配置读取秒 As Single
Private 销售前缀 As String
Private PMC名 As String
Private 项目瓶颈名 As String
Private 分厂瓶颈名 As String
Private 集团表名 As String
Private 旧前缀 As String
' 本次新建的分厂表 → 同厂上一张表。瓶颈数值从上一张抄过来。
Private 新表瓶颈来源 As Object
' 注入后 Excel 可能把真正的工作簿改名为 ThisWorkbook1，ThisWorkbook 变成空壳。认准之后这一次宏都用它。
Private 本簿 As Workbook
' 一次宏运行内复用。表头文字、列别名、分厂套行号都只算一遍。
Private 快查表包 As Object
Private 快查别名 As Object
Private 生成进行中 As Boolean
' 0 表示整表都写。项目增删实现只给新套写公式时，记下新套第一行。
Private 只写起始行 As Long
' 各宏的进度都写在 Excel 左下角状态栏。完成提示先把 Excel 拉到前面再弹。
' ⑦排完序再跑②时先记下结果，等②结束由⑦一次弹出。
Private 排序后刷新 As Boolean
' 分厂套指向哪一行项目表。集团汇总按这个找同一套再相加，不比较公式原文。
Private 厂别指向 As Object
' 数值版先读入的整块，以及按项目行归类后的月数。公式版②不用这两份。
Private 数值块 As Object
Private 数值项目月 As Object
' 数值版运行时压住屏幕刷新和确认框。公式版②不看这个。
Private 数值运行中 As Boolean
Private 刷新结果文字 As String
Private 进度开着 As Boolean
Private 进度名 As String
Private 进度已做 As Long
Private 进度一共 As Long
Private 最后一步 As String
Private 改年度失败位置 As String
Private 改年度失败原公式 As String
Private 改年度失败新公式 As String
Private 改年度失败日志 As String
' 亮状态栏为了先画出左下角，会临时改成手动计算。结束时按这里还原，避免把用户原来的自动重算留成手动。
Private 按住过计算 As Boolean
Private 按住前计算 As XlCalculation
' 状态栏让出控制权的那一下。这时按钮会再进一次宏，不能再去读配置，否则每张表格式化前都会先写出「正在读取产销配置」。
Private 状态让出中 As Boolean
' 换上新宏后排表已经读过配置。紧接着再进原来的宏时不再读第二遍。
Private 更新后已读配置 As Boolean
Private Type 手改矩形
    Left As Long
    Top As Long
    Right As Long
    Bottom As Long
End Type
Private Type 手改点
    x As Long
    y As Long
End Type
' 提交手改弹出三个按钮时，用来改「是 / 否 / 取消」的文字。
Private Declare PtrSafe Function SetWindowsHookEx Lib "user32" Alias "SetWindowsHookExW" ( _
    ByVal idHook As Long, ByVal lpfn As LongPtr, ByVal hmod As LongPtr, ByVal dwThreadId As Long) As LongPtr
Private Declare PtrSafe Function UnhookWindowsHookEx Lib "user32" (ByVal hHook As LongPtr) As Long
Private Declare PtrSafe Function CallNextHookEx Lib "user32" ( _
    ByVal hHook As LongPtr, ByVal nCode As Long, ByVal wParam As LongPtr, ByVal lParam As LongPtr) As LongPtr
Private Declare PtrSafe Function GetCurrentThreadId Lib "kernel32" () As Long
Private Declare PtrSafe Function GetDlgItem Lib "user32" (ByVal hDlg As LongPtr, ByVal nIDDlgItem As Long) As LongPtr
Private Declare PtrSafe Function SetWindowTextW Lib "user32" (ByVal hWnd As LongPtr, ByVal lpString As LongPtr) As Long
Private Declare PtrSafe Function GetWindowRect Lib "user32" (ByVal hWnd As LongPtr, ByRef lpRect As 手改矩形) As Long
Private Declare PtrSafe Function SetWindowPos Lib "user32" ( _
    ByVal hWnd As LongPtr, ByVal hWndInsertAfter As LongPtr, _
    ByVal x As Long, ByVal y As Long, ByVal cx As Long, ByVal cy As Long, ByVal wFlags As Long) As Long
Private Declare PtrSafe Function ScreenToClient Lib "user32" (ByVal hWnd As LongPtr, ByRef lpPoint As 手改点) As Long
Private Declare PtrSafe Function GetDC Lib "user32" (ByVal hWnd As LongPtr) As LongPtr
Private Declare PtrSafe Function ReleaseDC Lib "user32" (ByVal hWnd As LongPtr, ByVal hdc As LongPtr) As Long
Private Declare PtrSafe Function GetDeviceCaps Lib "gdi32" (ByVal hdc As LongPtr, ByVal nIndex As Long) As Long
Private Declare PtrSafe Function GetWindow Lib "user32" (ByVal hWnd As LongPtr, ByVal wCmd As Long) As LongPtr
Private Declare PtrSafe Function GetWindowTextW Lib "user32" (ByVal hWnd As LongPtr, ByVal lpString As LongPtr, ByVal cch As Long) As Long
Private Declare PtrSafe Function FindWindowExW Lib "user32" ( _
    ByVal hWndParent As LongPtr, ByVal hWndChildAfter As LongPtr, _
    ByVal lpszClass As LongPtr, ByVal lpszWindow As LongPtr) As LongPtr
Private Declare PtrSafe Function InvalidateRect Lib "user32" ( _
    ByVal hWnd As LongPtr, ByVal lpRect As LongPtr, ByVal bErase As Long) As Long
Private Declare PtrSafe Function UpdateWindow Lib "user32" (ByVal hWnd As LongPtr) As Long
Private Declare PtrSafe Function TaskDialogIndirect Lib "comctl32.dll" ( _
    ByVal pTaskConfig As LongPtr, ByRef pnButton As Long, ByRef pnRadioButton As Long, _
    ByRef pfVerificationFlagChecked As Long) As Long
Private Declare PtrSafe Sub 搬内存 Lib "kernel32" Alias "RtlMoveMemory" ( _
    ByRef Destination As Any, ByRef Source As Any, ByVal Length As LongPtr)
Private 手改钩子 As LongPtr
Private 手改按钮已改 As Boolean
' 提交手改确认窗回传（窗体按钮代码会写这里）。
Public 手改窗选择 As Long
Public 手改窗月份 As String
Public 手改窗用户 As String
' 公式转数值选表窗回传。空=取消；*=全部；多张表名用 | 隔开。
Public 数值窗结果 As String

' 优先用这份工程里的 ThisWorkbook。它若是注入带来的空壳，就改认带着宏版本号的那本工作簿。
Private Function 本工作簿() As Workbook
    Dim wb As Workbook
    Dim n As Long
    Dim raw As String
    If Not 本簿 Is Nothing Then
        On Error Resume Next
        n = 本簿.Names.Count
        If Err.Number = 0 Then
            Set 本工作簿 = 本簿
            Exit Function
        End If
        Err.Clear
        Set 本簿 = Nothing
        On Error GoTo 0
    End If
    On Error Resume Next
    n = ThisWorkbook.Names.Count
    If Err.Number = 0 Then
        Set 本簿 = ThisWorkbook
        Set 本工作簿 = 本簿
        Exit Function
    End If
    Err.Clear
    raw = ""
    If Not ActiveWorkbook Is Nothing Then
        raw = ActiveWorkbook.Names("MpsApiBase").RefersTo
        If Err.Number <> 0 Or Len(raw) = 0 Then
            Err.Clear
            raw = ActiveWorkbook.Names("MpsMacroRev").RefersTo
        End If
        If Err.Number = 0 And Len(raw) > 0 Then
            Set 本簿 = ActiveWorkbook
            Set 本工作簿 = 本簿
            Exit Function
        End If
    End If
    Err.Clear
    For Each wb In Application.Workbooks
        raw = ""
        raw = wb.Names("MpsApiBase").RefersTo
        If Err.Number = 0 And Len(raw) > 0 Then
            Set 本簿 = wb
            Set 本工作簿 = 本簿
            Exit Function
        End If
        Err.Clear
    Next wb
    Set 本簿 = ActiveWorkbook
    Set 本工作簿 = 本簿
End Function

Private Function 接口根() As String
    Dim raw As String
    On Error Resume Next
    raw = 本工作簿.Names("MpsApiBase").RefersTo
    On Error GoTo 0
    raw = Trim$(raw)
    If Left$(raw, 1) = "=" Then raw = Mid$(raw, 2)
    If Len(raw) >= 2 Then
        If Left$(raw, 1) = """" And Right$(raw, 1) = """" Then raw = Mid$(raw, 2, Len(raw) - 2)
    End If
    raw = Trim$(raw)
    Do While Len(raw) > 0 And Right$(raw, 1) = "/"
        raw = Left$(raw, Len(raw) - 1)
    Loop
    If Len(raw) = 0 Then raw = 默认接口根
    接口根 = raw
End Function

Private Function 配置地址() As String
    配置地址 = 接口根() & "/model-prod-sales/macro-config"
End Function

' 改年度只在本机接口根可用。正式环境的宏列表不出现这一项。
Private Function 本地改年度可用() As Boolean
    Dim root As String
    root = LCase$(接口根())
    本地改年度可用 = (InStr(root, "127.0.0.1") > 0) Or (InStr(root, "localhost") > 0)
End Function

Private Function 读名称(ByVal name As String) As String
    Dim raw As String
    On Error Resume Next
    raw = 本工作簿.Names(name).RefersTo
    On Error GoTo 0
    raw = Trim$(raw)
    If Left$(raw, 1) = "=" Then raw = Mid$(raw, 2)
    If Len(raw) >= 2 Then
        If Left$(raw, 1) = """" And Right$(raw, 1) = """" Then raw = Mid$(raw, 2, Len(raw) - 2)
    End If
    读名称 = Trim$(raw)
End Function

Private Sub 写名称(ByVal name As String, ByVal value As String)
    On Error Resume Next
    本工作簿.Names(name).Delete
    Err.Clear
    本工作簿.Names.Add name, "=""" & Replace$(value, """", """""") & """"
    Err.Clear
End Sub

Private Sub 删名称(ByVal name As String)
    On Error Resume Next
    本工作簿.Names(name).Delete
    Err.Clear
End Sub

' 后端这份宏源码的版本号。拿不到就返回空，调用方跳过版本检查、照常执行。
Private Function 取宏版本号() As String
    Dim http As Object
    Dim rev As String
    On Error Resume Next
    Set http = CreateObject("MSXML2.XMLHTTP")
    http.Open "GET", 接口根() & "/model-prod-sales/macro-version", False
    http.setRequestHeader "Accept", "text/plain"
    http.send
    If Err.Number <> 0 Then Exit Function
    If http.Status <> 200 Then Exit Function
    rev = Trim$(CStr(http.responseText))
    If Left$(rev, 1) = ChrW(&HFEFF) Then rev = Trim$(Mid$(rev, 2))
    取宏版本号 = rev
End Function

' 正在换模块时，本过程先结束。换完后由新模块继续「继续」里记下的那一次。
Private Function 宏是最新(ByVal 继续 As String) As Boolean
    Dim rev As String
    Dim comp As Object
    If 读名称("MpsMacroUpdating") = "1" Then
        If Len(读名称("MpsMacroFile")) > 0 Then
            弹出 "宏正在更新，请等几秒后再点。", vbInformation, "宏版本"
            Exit Function
        End If
        On Error Resume Next
        Set comp = 本工作簿.VBProject.VBComponents("MpsRefreshNew")
        On Error GoTo 0
        If Not comp Is Nothing Then
            弹出 "宏正在更新，请等几秒后再点。", vbInformation, "宏版本"
            Exit Function
        End If
        写名称 "MpsMacroUpdating", "0"
    End If
    rev = 取宏版本号()
    If Len(rev) = 0 Or rev = 读名称("MpsMacroRev") Then
        宏是最新 = True
        Exit Function
    End If
    亮状态栏 "宏版本不同，正在换成部署好的宏，换完才继续"
    If Not 下载并换宏(继续, rev) Then Application.StatusBar = False
    ' 这次先退出，等定时器接着跑。计算方式要先还原，换上的新宏才不会把它留成手动。
    还原计算方式 Application.Calculation
End Function

' 拉下最新源码并排好替换。rev 是这次源码的版本号，换完才记成已安装。
' 不在这次调用里改宏工程。Excel 正在跑宏时改工程会报自动化错误。先存成文件，等本过程结束后再导入。
Private Function 下载并换宏(ByVal 继续 As String, ByVal rev As String) As Boolean
    Dim http As Object
    Dim body As String
    Dim p As Long
    Dim first As String
    Dim headerRev As String
    Dim path As String
    Dim failNo As Long
    Dim failText As String
    On Error GoTo Fail
    If 读名称("MpsMacroUpdating") = "1" Then Exit Function
    Set http = CreateObject("MSXML2.XMLHTTP")
    http.Open "GET", 接口根() & "/model-prod-sales/macro-source", False
    http.setRequestHeader "Accept", "text/plain"
    亮状态栏 "宏版本不对，正在换成服务器上的宏，换完才继续"
    http.send
    If Err.Number <> 0 Then GoTo Fail
    If http.Status <> 200 Then
        弹出 "拿不到最新宏，HTTP " & http.Status & "。", vbExclamation, "⑩重新下载宏"
        Exit Function
    End If
    body = CStr(http.responseText)
    If Left$(body, 1) = ChrW(&HFEFF) Then body = Mid$(body, 2)
    If InStr(1, body, "Sub 生成产销") = 0 And InStr(1, body, "Sub ①生成产销模板") = 0 Then
        弹出 "返回的不是宏源码。", vbExclamation, "⑩重新下载宏"
        Exit Function
    End If
    headerRev = ""
    On Error Resume Next
    headerRev = Trim$(CStr(http.getResponseHeader("X-Macro-Rev")))
    On Error GoTo Fail
    If Len(headerRev) > 0 Then rev = headerRev
    body = Replace(body, vbCrLf, vbLf)
    p = InStr(body, vbLf)
    If p > 1 Then
        first = Left$(body, p - 1)
        If InStr(1, first, "Attribute VB_Name") > 0 Then body = Mid$(body, p + 1)
    End If
    path = 写宏文件(body)
    If Len(path) = 0 Then GoTo Fail
    写名称 "MpsMacroFile", path
    写名称 "MpsMacroRevPending", rev
    写名称 "MpsMacroAfter", 继续
    写名称 "MpsMacroUpdating", "1"
    Application.OnTime Now + TimeSerial(0, 0, 1), "MpsRefresh.从文件装上宏"
    下载并换宏 = True
    Exit Function
Fail:
    failNo = Err.Number
    failText = Err.Description
    写名称 "MpsMacroUpdating", "0"
    Application.StatusBar = False
    If Len(failText) = 0 Then failText = "错误号 " & CStr(failNo)
    弹出 "⑩重新下载宏失败：" & failText, vbExclamation, "⑩重新下载宏"
End Function

Private Function 写宏文件(ByVal body As String) As String
    Dim folder As String
    Dim path As String
    Dim stm As Object
    folder = Environ$("TEMP")
    If Len(folder) = 0 Then folder = Environ$("TMP")
    If Len(folder) = 0 Then Exit Function
    path = folder & "\mps-refresh-" & Format$(Now, "yyyymmddhhnnss") & ".bas"
    body = Replace(body, vbCrLf, vbLf)
    body = Replace(body, vbLf, vbCrLf)
    If InStr(1, Left$(body, 40), "Attribute VB_Name") = 0 Then
        body = "Attribute VB_Name = ""MpsRefreshNew""" & vbCrLf & body
    End If
    ' FSO 写到大约 28 万字会报「无效的过程调用或参数」。整份源码更长，改用 ADO 按系统 ANSI 写出。
    ' Excel 导入认这个编码。写成 Unicode 会把中文拆坏。
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 2
    stm.Charset = "gbk"
    stm.Open
    stm.WriteText body
    stm.SaveToFile path, 2
    stm.Close
    写宏文件 = path
End Function

' 本过程由定时器在上一次宏结束之后调用，这时才能把文件导入宏工程。宏列表里不显示。
Public Sub 从文件装上宏(Optional ByVal 占位 As Byte)
    Dim path As String
    Dim proj As Object
    Dim failNo As Long
    Dim failText As String
    On Error GoTo Fail
    path = 读名称("MpsMacroFile")
    If Len(path) = 0 Then
        写名称 "MpsMacroUpdating", "0"
        Exit Sub
    End If
    Set proj = 本工作簿.VBProject
    On Error Resume Next
    proj.VBComponents.Remove proj.VBComponents("MpsRefreshNew")
    Err.Clear
    On Error GoTo Fail
    亮状态栏 "正在装上新宏，装完才继续"
    proj.VBComponents.Import path
    On Error Resume Next
    Kill path
    On Error GoTo Fail
    删名称 "MpsMacroFile"
    Application.OnTime Now + TimeSerial(0, 0, 1), "MpsRefreshNew.完成更新宏"
    Exit Sub
Fail:
    failNo = Err.Number
    failText = Err.Description
    On Error Resume Next
    If Len(path) > 0 Then Kill path
    On Error GoTo 0
    删名称 "MpsMacroFile"
    写名称 "MpsMacroUpdating", "0"
    Application.StatusBar = False
    If Len(failText) = 0 Then failText = "错误号 " & CStr(failNo)
    弹出 "⑩重新下载宏失败：" & failText, vbExclamation, "⑩重新下载宏"
End Sub

Public Sub MpsRunRefreshPlantTop(ByVal control As Object)
    生成汇总
End Sub

Public Sub MpsRunRefreshGroup(ByVal control As Object)
    生成汇总
End Sub

Public Sub MpsRunCheckFormulaValues(ByVal control As Object)
    校验公式数值实现
End Sub

Public Sub MpsRunGenerateProd(ByVal control As Object)
    生成产销
End Sub

Public Sub MpsRunSubmitHandEdit(ByVal control As Object)
    提交手改实现
End Sub

' 从本机后端拿最新宏源码，换掉这张表里的 MpsRefresh。不改表上的数据。
' 正在执行的模块不能删掉自己，所以先导入一份新模块，等本过程结束后再替换。
' 不出现在宏列表。其它宏开始时自己核对版本，对不上就走这里的下载。
Public Sub ⑩重新下载宏(Optional ByVal 占位 As Byte)
    Dim rev As String
    rev = 取宏版本号()
    If Len(rev) > 0 And rev = 读名称("MpsMacroRev") Then
        弹出 "已经是最新宏。", vbInformation, "⑩重新下载宏"
        Exit Sub
    End If
    下载并换宏 "", rev
End Sub

' 旧编号 / 兼容入口（Optional Byte，不进宏列表）。源码须保留 Sub ①生成产销模板 供旧重新下载认字。
Public Sub ①生成产销模板(Optional ByVal 占位 As Byte)
    生成产销
End Sub

Public Sub ②刷新月格_Total_汇总_返修(Optional ByVal 占位 As Byte)
    生成汇总
End Sub

Public Sub ⑤拆分(Optional ByVal 占位 As Byte)
    拆分实现
End Sub

Public Sub ⑥项目增删(Optional ByVal 占位 As Byte)
    项目增删实现
End Sub

Public Sub ⑦映射排序(Optional ByVal 占位 As Byte)
    映射排序
End Sub

Public Sub ⑧校验公式数值(Optional ByVal 占位 As Byte)
    校验公式数值实现
End Sub

Public Sub ⑨去掉校验底色(Optional ByVal 占位 As Byte)
    去掉校验底色实现
End Sub

' Alt+F8 可见的十二个（无参）。实现名带 Optional，不进宏列表。
Public Sub ⑴拆分()
    拆分实现
End Sub

Public Sub ⑵项目增删()
    项目增删实现
End Sub

Public Sub ⑶提交手改()
    提交手改实现
End Sub

Public Sub ⑷生成产销()
    生成产销
End Sub

Public Sub ⑸刷新月格_Total_汇总_返修()
    生成汇总
End Sub

Public Sub ⑹映射排序()
    映射排序
End Sub

Public Sub ⑺校验公式数值()
    校验公式数值实现
End Sub

Public Sub ⑻去掉校验底色()
    去掉校验底色实现
End Sub

Public Sub ⑼同步项目信息()
    同步项目信息实现
End Sub

Public Sub ⑽批量统一格式()
    样式格式刷
End Sub

' Alt+F8：公式转数值。列出本工作簿里的表，选其中几张或全部，把公式收成数值。
Public Sub ⑾公式转数值()
    公式转数值实现
End Sub

' Alt+F8：修复瓶颈公式。只重写「项目」瓶颈物料周/月合计。各分厂按当前表头同名列取「瓶颈投产-物料」，行按套对齐。
Public Sub ⑿修复瓶颈公式()
    修复项目瓶颈物料实现
End Sub

' Alt+F8：按产销配置的年度窗口改表。旧表改名为「旧_原名」，新表仍用原名。
Public Sub 一键改年度()
    一键改年度实现
End Sub

' 旧名。写成 Byte 后不进宏列表；已有调用仍转到同一套实现。
Public Sub ①拆分(Optional ByVal 占位 As Byte)
    拆分实现
End Sub

Public Sub ②项目增删(Optional ByVal 占位 As Byte)
    项目增删实现
End Sub

Public Sub ③提交手改(Optional ByVal 占位 As Byte)
    提交手改实现
End Sub

Public Sub ④生成产销(Optional ByVal 占位 As Byte)
    生成产销
End Sub

Public Sub ④生成产销模板(Optional ByVal 占位 As Byte)
    生成产销
End Sub

Public Sub ⑤刷新月格_Total_汇总_返修(Optional ByVal 占位 As Byte)
    生成汇总
End Sub

Public Sub ⑥映射排序(Optional ByVal 占位 As Byte)
    映射排序
End Sub

Public Sub ⑦校验公式数值(Optional ByVal 占位 As Byte)
    校验公式数值实现
End Sub

Public Sub ⑧去掉校验底色(Optional ByVal 占位 As Byte)
    去掉校验底色实现
End Sub

Public Sub ⑨同步项目信息(Optional ByVal 占位 As Byte)
    同步项目信息实现
End Sub

Public Sub ⑩批量统一格式(Optional ByVal 占位 As Byte)
    样式格式刷
End Sub

Public Sub 十一修复瓶颈公式(Optional ByVal 占位 As Byte)
    修复项目瓶颈物料实现
End Sub

Public Sub 十一修复项目_瓶颈物料(Optional ByVal 占位 As Byte)
    修复项目瓶颈物料实现
End Sub

Public Sub 公式转数值(Optional ByVal 占位 As Byte)
    公式转数值实现
End Sub

' 实现名带 Optional，不进宏列表。
Public Sub 公式转数值实现(Optional ByVal 占位 As Byte)
    If 状态让出中 Then Exit Sub
    If Not 宏是最新("公式转数值") Then Exit Sub
    Dim seen As Object
    Dim picked As Object
    Dim ws As Worksheet
    Dim name As Variant
    Dim nTodo As Long
    Dim nDone As Long
    Dim oldCalc As XlCalculation
    Dim done As String
    Dim msg As String

    Set seen = CreateObject("Scripting.Dictionary")
    For Each ws In 本工作簿.Worksheets
        If Not seen.Exists(ws.Name) Then seen.Add ws.Name, 1
    Next ws
    If seen.Count < 1 Then
        弹出 "这份工作簿没有可转换的表。", vbInformation, "公式转数值"
        Exit Sub
    End If
    Set picked = 选出要转的表(seen)
    If picked Is Nothing Then Exit Sub
    If picked.Count < 1 Then Exit Sub
    nTodo = picked.Count

    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    开始进度 "公式转数值", nTodo + 1
    进度说 "正在重算"
    Application.CalculateFull
    For Each name In picked.Keys
        Set ws = 本工作簿.Worksheets(CStr(name))
        进度一步 "正在转 " & ws.Name
        把表公式收成数值 ws
        nDone = nDone + 1
        If Len(done) > 0 Then done = done & "、"
        done = done & ws.Name
    Next name
    结束进度
    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    计算方式设为自动
    Application.ScreenUpdating = True
    msg = "已把 " & nDone & " 张表的公式转成数值：" & done & "。"
    If picked.Count < seen.Count Then msg = msg & vbCrLf & "没选中的表没有改。"
    弹出 msg, vbInformation, "公式转数值"
    Exit Sub
Clean:
    结束进度
    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    还原计算方式 oldCalc
    Application.ScreenUpdating = True
    弹出 "公式转数值失败：" & Err.Description, vbExclamation, "公式转数值"
End Sub

' 弹出选表。取消返回 Nothing。选全部或勾选后的表放进字典。
Private Function 选出要转的表(ByVal seen As Object) As Object
    Dim names As Collection
    Dim ws As Worksheet
    Dim raw As String
    Dim chosen As Object
    Set names = New Collection
    For Each ws In 本工作簿.Worksheets
        If seen.Exists(ws.Name) Then names.Add ws.Name
    Next ws
    raw = 弹出公式转数值选表(names)
    If Len(raw) = 0 Then Exit Function
    Set chosen = CreateObject("Scripting.Dictionary")
    If raw = "*" Then
        For Each ws In 本工作簿.Worksheets
            If seen.Exists(ws.Name) Then
                If Not chosen.Exists(ws.Name) Then chosen.Add ws.Name, 1
            End If
        Next ws
    Else
        收下选中表名 chosen, seen, raw
    End If
    If chosen.Count < 1 Then
        弹出 "没有选中可转换的表。", vbInformation, "公式转数值"
        Exit Function
    End If
    Set 选出要转的表 = chosen
End Function

Private Sub 收下选中表名(ByVal chosen As Object, ByVal seen As Object, ByVal raw As String)
    Dim parts() As String
    Dim i As Long
    Dim text As String
    parts = Split(raw, "|")
    For i = LBound(parts) To UBound(parts)
        text = Trim$(parts(i))
        If Len(text) > 0 And seen.Exists(text) Then
            If Not chosen.Exists(text) Then chosen.Add text, 1
        End If
    Next i
End Sub

' 多选列表：可勾几张，也可点全部。做不出窗体时改输入序号。
Private Function 弹出公式转数值选表(ByVal names As Collection) As String
    Dim proj As Object
    Dim comp As Object
    Dim code As Object
    Dim ctl As Object
    Dim uf As Object
    Dim formName As String
    Dim i As Long
    Dim n As Long
    Dim lines As String
    Dim listH As Long
    Dim formH As Long
    Dim ok As Boolean

    数值窗结果 = ""
    If names Is Nothing Or names.Count = 0 Then Exit Function
    On Error GoTo FallBack
    Set proj = 本工作簿.VBProject
    formName = "MpsVal" & Format$((CLng(Timer * 100) Mod 100000), "00000")
    Set comp = proj.VBComponents.Add(3)
    comp.Name = formName
    On Error GoTo CleanForm
    listH = names.Count * 16 + 8
    If listH < 80 Then listH = 80
    If listH > 220 Then listH = 220
    formH = listH + 118
    With comp.Properties
        .Item("Caption").Value = "公式转数值"
        .Item("Width").Value = 320
        .Item("Height").Value = formH
    End With
    Set ctl = comp.Designer.Controls.Add("Forms.Label.1", "lblHint", True)
    ctl.Caption = "选择要转成数值的表。可多选，也可点全部。"
    ctl.Left = 12: ctl.Top = 10: ctl.Width = 290: ctl.Height = 16
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.ListBox.1", "lstSheets", True)
    ctl.Left = 12: ctl.Top = 30: ctl.Width = 290: ctl.Height = listH
    ctl.MultiSelect = 1
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnAll", True)
    ctl.Caption = "全部"
    ctl.Left = 12: ctl.Top = formH - 78: ctl.Width = 88: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnOk", True)
    ctl.Caption = "转换所选"
    ctl.Left = 110: ctl.Top = formH - 78: ctl.Width = 88: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnCancel", True)
    ctl.Caption = "取消"
    ctl.Left = 208: ctl.Top = formH - 78: ctl.Width = 88: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    lines = "Private Sub btnAll_Click()" & vbCrLf
    lines = lines & "    MpsRefresh.数值窗结果 = ""*""" & vbCrLf
    lines = lines & "    Me.Hide" & vbCrLf
    lines = lines & "End Sub" & vbCrLf
    lines = lines & "Private Sub btnOk_Click()" & vbCrLf
    lines = lines & "    Dim i As Long" & vbCrLf
    lines = lines & "    Dim s As String" & vbCrLf
    lines = lines & "    For i = 0 To Me.Controls(""lstSheets"").ListCount - 1" & vbCrLf
    lines = lines & "        If Me.Controls(""lstSheets"").Selected(i) Then" & vbCrLf
    lines = lines & "            If Len(s) > 0 Then s = s & ""|""" & vbCrLf
    lines = lines & "            s = s & CStr(Me.Controls(""lstSheets"").List(i))" & vbCrLf
    lines = lines & "        End If" & vbCrLf
    lines = lines & "    Next i" & vbCrLf
    lines = lines & "    If Len(s) = 0 Then" & vbCrLf
    lines = lines & "        MsgBox ""请先选择表，或点全部。"", vbExclamation, ""公式转数值""" & vbCrLf
    lines = lines & "        Exit Sub" & vbCrLf
    lines = lines & "    End If" & vbCrLf
    lines = lines & "    MpsRefresh.数值窗结果 = s" & vbCrLf
    lines = lines & "    Me.Hide" & vbCrLf
    lines = lines & "End Sub" & vbCrLf
    lines = lines & "Private Sub btnCancel_Click()" & vbCrLf
    lines = lines & "    MpsRefresh.数值窗结果 = """"" & vbCrLf
    lines = lines & "    Me.Hide" & vbCrLf
    lines = lines & "End Sub" & vbCrLf
    lines = lines & "Private Sub UserForm_QueryClose(Cancel As Integer, CloseMode As Integer)" & vbCrLf
    lines = lines & "    If CloseMode = 0 Then" & vbCrLf
    lines = lines & "        Cancel = True" & vbCrLf
    lines = lines & "        MpsRefresh.数值窗结果 = """"" & vbCrLf
    lines = lines & "        Me.Hide" & vbCrLf
    lines = lines & "    End If" & vbCrLf
    lines = lines & "End Sub"
    Set code = comp.CodeModule
    n = code.CountOfLines
    code.InsertLines n + 1, lines
    Set uf = VBA.UserForms.Add(formName)
    For i = 1 To names.Count
        uf.Controls("lstSheets").AddItem CStr(names(i))
    Next i
    uf.Show
    ok = True
    弹出公式转数值选表 = 数值窗结果
CleanForm:
    On Error Resume Next
    If Not uf Is Nothing Then Unload uf
    If Not comp Is Nothing Then proj.VBComponents.Remove comp
    Err.Clear
    On Error GoTo 0
    If ok Then Exit Function
FallBack:
    On Error Resume Next
    If Not comp Is Nothing Then
        If Not proj Is Nothing Then proj.VBComponents.Remove comp
    End If
    Err.Clear
    On Error GoTo 0
    弹出公式转数值选表 = 输入公式转数值选表(names)
End Function

Private Function 输入公式转数值选表(ByVal names As Collection) As String
    Dim prompt As String
    Dim picked As Variant
    Dim i As Long
    Dim parts() As String
    Dim token As String
    Dim idx As Long
    Dim raw As String
    prompt = "选择要转成数值的表。输入序号，多个用逗号隔开。输入 0 或 全部 则转换下面全部。" & vbCrLf & vbCrLf
    For i = 1 To names.Count
        prompt = prompt & CStr(i) & "  " & CStr(names(i)) & vbCrLf
    Next i
    picked = Application.InputBox(prompt, "公式转数值", Type:=2)
    If VarType(picked) = vbBoolean Then Exit Function
    token = Trim$(CStr(picked))
    If Len(token) = 0 Then Exit Function
    If token = "0" Or token = "全部" Then
        输入公式转数值选表 = "*"
        Exit Function
    End If
    token = Replace$(token, "，", ",")
    token = Replace$(token, "、", ",")
    token = Replace$(token, " ", ",")
    parts = Split(token, ",")
    For i = LBound(parts) To UBound(parts)
        If Len(Trim$(parts(i))) = 0 Then GoTo NextTok
        If Not IsNumeric(parts(i)) Then
            弹出 "没有这个序号：" & Trim$(parts(i)), vbExclamation, "公式转数值"
            Exit Function
        End If
        idx = CLng(Val(parts(i)))
        If idx < 1 Or idx > names.Count Then
            弹出 "没有这个序号：" & Trim$(parts(i)), vbExclamation, "公式转数值"
            Exit Function
        End If
        If Len(raw) > 0 Then raw = raw & "|"
        raw = raw & CStr(names(idx))
NextTok:
    Next i
    输入公式转数值选表 = raw
End Function

' 只把这一张表里有内容的格子收成当前值。格式、合并、其它表都不动。
Private Sub 把表公式收成数值(ByVal ws As Worksheet)
    Dim lastR As Long
    Dim lastC As Long
    Dim c As Long
    Dim r As Long
    Dim area As Range
    If ws Is Nothing Then Exit Sub
    清旧表底样例残留 ws
    lastR = 1
    lastC = 1
    For c = 1 To 扫描列上限
        r = 有限向上末行(ws, c, 1)
        If r > lastR Then lastR = r
    Next c
    For r = 1 To lastR
        c = ws.Cells(r, ws.Columns.Count).End(xlToLeft).Column
        If c > 扫描列上限 Then c = 扫描列上限
        If c > lastC Then lastC = c
    Next r
    If lastC < 1 Then lastC = 1
    Set area = ws.Range(ws.Cells(1, 1), ws.Cells(lastR, lastC))
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    If ws.AutoFilterMode Then ws.AutoFilterMode = False
    Err.Clear
    area.Value = area.Value
    If Err.Number <> 0 Then
        Err.Clear
        area.Copy
        area.PasteSpecial xlPasteValues
        Application.CutCopyMode = False
    End If
    Err.Clear
    On Error GoTo 0
End Sub

' 这个参数不使用。写成 Byte 后，宏列表里不显示；重新下载结束时仍会调用。
Public Sub 完成更新宏(Optional ByVal 占位 As Byte)
    Dim proj As Object
    Dim oldComp As Object
    Dim newComp As Object
    Dim pending As String
    Dim afterName As String
    Dim failNo As Long
    Dim failText As String
    On Error GoTo Fail
    亮状态栏 "正在换上新宏"
    Set proj = 本工作簿.VBProject
    On Error Resume Next
    Set newComp = proj.VBComponents("MpsRefreshNew")
    Set oldComp = proj.VBComponents("MpsRefresh")
    On Error GoTo Fail
    If newComp Is Nothing Then
        写名称 "MpsMacroUpdating", "0"
        Exit Sub
    End If
    If Not oldComp Is Nothing Then
        proj.VBComponents.Remove oldComp
    End If
    newComp.Name = "MpsRefresh"
    pending = 读名称("MpsMacroRevPending")
    If Len(pending) > 0 Then 写名称 "MpsMacroRev", pending
    删名称 "MpsMacroRevPending"
    afterName = 读名称("MpsMacroAfter")
    删名称 "MpsMacroAfter"
    写名称 "MpsMacroUpdating", "0"
    On Error Resume Next
    更新后排表
    On Error GoTo Fail
    Application.StatusBar = False
    If Len(afterName) > 0 Then
        Application.OnTime Now + TimeSerial(0, 0, 1), "MpsRefresh." & afterName
    Else
        弹出 "宏已更新到最新。", vbInformation, "⑩重新下载宏"
    End If
    Exit Sub
Fail:
    failNo = Err.Number
    failText = Err.Description
    写名称 "MpsMacroUpdating", "0"
    If Len(failText) = 0 Then failText = "错误号 " & CStr(failNo)
    弹出 "替换模块失败：" & failText, vbExclamation, "⑩重新下载宏"
End Sub

' 先改不对的分厂月格，再重写上部 Total，最后在已有的集团汇总上刷新。没有这张表才新建。
' 刷新完再写返修公式：分厂和集团汇总都补 RD返修两行。
' 分厂数据区的 PMC回复出货在上部算完后收成数值。上部 Total 和集团汇总的 PMC 仍是公式。
' 上部样式：写分厂上部 / 写集团上部时已排过，收尾不再全量重刷（曾占一百分钟级）。
' 不再收尾跑「统一格式」。集团汇总数据区先整块刷，再按套调用同一套假合并。需要整簿样式另跑⑩。
Public Sub 生成汇总(Optional ByVal 占位 As Byte)
    If 状态让出中 Then Exit Sub
    If Not 宏是最新("生成汇总") Then Exit Sub
    Dim ws As Worksheet
    Dim groupWs As Worksheet
    Dim suites() As Variant
    Dim suiteCount As Long
    Dim n As Long
    Dim nFormula As Long
    Dim nPmc As Long
    Dim nTodo As Long
    Dim oldCalc As XlCalculation
    Dim msg As String
    Dim repairMsg As String
    Dim fmtMsg As String
    Dim tAll As Single
    Dim t0 As Single
    Dim tPlant As Single
    Dim tStep As Single
    Dim secRef As Single
    Dim secMonth As Single
    Dim secUpper As Single
    Dim secCalc As Single
    Dim secPmc As Single
    Dim didRef As Boolean
    Dim nMonth As Long
    Dim nPmcOne As Long
    Dim 耗时串 As String
    Dim 分厂明细 As String
    Dim resultBody As String

    If Not 读取配置(True) Then Exit Sub
    准备快查
    只写起始行 = 0
    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.Calculation = xlCalculationManual
    tAll = Timer
    t0 = Timer
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then nTodo = nTodo + 1
    Next ws
    ' 分厂各 1 步 + 集团 + 返修 + 集团数据区样式
    开始进度 "生成汇总", nTodo + 3
    For Each ws In 本工作簿.Worksheets
        If Not 是分厂表(ws) Then GoTo NextPlant
        tPlant = Timer
        didRef = False
        secRef = 0
        secMonth = 0
        secUpper = 0
        secCalc = 0
        secPmc = 0
        nMonth = 0
        nPmcOne = 0
        进度说 ws.Name & " · 检查引用…"
        tStep = Timer
        If 表内有引用错误(ws) Then
            写套内周公式 ws
            didRef = True
        End If
        secRef = 格式耗时秒(tStep)
        进度说 ws.Name & " · 月格…（引用" & Format$(secRef, "0.0") & "s）"
        tStep = Timer
        nMonth = 只改不对的分厂月格(ws)
        nFormula = nFormula + nMonth
        secMonth = 格式耗时秒(tStep)
        进度说 ws.Name & " · 上部…（月格" & Format$(secMonth, "0.0") & "s/" & nMonth & "格）"
        tStep = Timer
        n = n + 写分厂上部(ws)
        secUpper = 格式耗时秒(tStep)
        进度说 ws.Name & " · 计算…（上部" & Format$(secUpper, "0.0") & "s）"
        tStep = Timer
        ws.Calculate
        secCalc = 格式耗时秒(tStep)
        进度说 ws.Name & " · PMC…（计算" & Format$(secCalc, "0.0") & "s）"
        tStep = Timer
        nPmcOne = 分厂PMC月格改数值(ws)
        nPmc = nPmc + nPmcOne
        secPmc = 格式耗时秒(tStep)
        进度一步 ws.Name & " 完成 " & Format$(格式耗时秒(tPlant), "0.0") & "s"
        If Len(分厂明细) > 0 Then 分厂明细 = 分厂明细 & vbCrLf
        分厂明细 = 分厂明细 & ws.Name & "=" & Format$(格式耗时秒(tPlant), "0.0") & "s" _
            & "（引用" & IIf(didRef, "重写", "无") & "=" & Format$(secRef, "0.0") _
            & "s 月格=" & Format$(secMonth, "0.0") & "s/" & nMonth _
            & "格 上部=" & Format$(secUpper, "0.0") _
            & "s 计算=" & Format$(secCalc, "0.0") _
            & "s PMC=" & Format$(secPmc, "0.0") & "s/" & nPmcOne & "格）"
NextPlant:
    Next ws
    记格式步骤 "生成汇总", "分厂", t0, 耗时串
    suiteCount = 收集套(suites)
    If 排序后刷新 Then 按映射排套 suites, suiteCount
    进度一步 "正在刷新集团汇总"
    Set groupWs = 准备集团汇总()
    If groupWs Is Nothing Then
        记格式步骤 "生成汇总", "集团", t0, 耗时串
        进度说 "正在写返修公式"
        repairMsg = 执行返修公式()
        记格式步骤 "生成汇总", "返修", t0, 耗时串
        fmtMsg = "已跳过上部全量重刷与统一格式（写上部时已排样式；需要整簿样式另跑⑩）。"
        结束进度
        还原计算方式 oldCalc
        Application.EnableEvents = True
        Application.ScreenUpdating = True
        resultBody = "已重写 " & n & " 张分厂表的上部公式。没有项目表，集团汇总未生成。" & vbCrLf & _
            月格结果句(nFormula, nPmc) & vbCrLf & vbCrLf & repairMsg
        交出刷新提示 汇总耗时报告(耗时串, tAll, 分厂明细, fmtMsg, resultBody), vbExclamation
        Exit Sub
    End If
    铺集团版式 groupWs, 找到项目表()
    调整套数 groupWs, suiteCount
    写入集团套 groupWs, suites, suiteCount
    写分厂上部 groupWs
    记格式步骤 "生成汇总", "集团", t0, 耗时串
    进度说 "正在写返修公式"
    repairMsg = 执行返修公式()
    记格式步骤 "生成汇总", "返修", t0, 耗时串
    ' 本路径不跑⑩统一格式 → 先整块刷集团汇总数据区，再按套调用同一套假合并。
    进度一步 "正在刷集团汇总数据区样式"
    fmtMsg = ⑤刷集团汇总数据区样式(groupWs)
    记格式步骤 "生成汇总", "集团数据区样式", t0, 耗时串
    进度一步 "正在假合并集团汇总项目信息"
    假合并一张表 groupWs
    记格式步骤 "生成汇总", "集团假合并", t0, 耗时串
    fmtMsg = fmtMsg & vbCrLf & "已跳过整簿统一格式与上部全量重刷；需要整簿样式请另跑⑩。"
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    resultBody = "已重写 " & n & " 张分厂表的上部公式，并刷新「" & groupWs.Name & "」，共 " & suiteCount & " 套。" & vbCrLf & _
        月格结果句(nFormula, nPmc) & vbCrLf & vbCrLf & repairMsg
    交出刷新提示 汇总耗时报告(耗时串, tAll, 分厂明细, fmtMsg, resultBody), vbInformation
    Exit Sub
Clean:
    只写起始行 = 0
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    交出刷新提示 "生成汇总失败：" & Err.Description, vbExclamation
End Sub

' 弹窗最前面先出耗时：阶段合计 → 分厂各表分项 → 样式说明 → 再写业务结果。
Private Function 汇总耗时报告(ByVal 耗时串 As String, ByVal tAll As Single, _
    ByVal 分厂明细 As String, ByVal fmtMsg As String, ByVal resultBody As String) As String
    Dim head As String
    head = "【耗时】" & 耗时串 & "｜共" & Format$(格式耗时秒(tAll), "0.0") & "s"
    If Len(分厂明细) > 0 Then
        head = head & vbCrLf & "分厂分项（引用/月格/上部/计算/PMC）：" & vbCrLf & 分厂明细
    End If
    If Len(fmtMsg) > 0 Then
        head = head & vbCrLf & vbCrLf & fmtMsg
    End If
    汇总耗时报告 = head & vbCrLf & vbCrLf & "【结果】" & vbCrLf & resultBody
End Function

Private Sub 交出刷新提示(ByVal msg As String, ByVal buttons As VbMsgBoxStyle)
    If 排序后刷新 Then
        刷新结果文字 = msg
        排序后刷新 = False
        Exit Sub
    End If
    弹出 msg, buttons, "生成汇总"
End Sub

Private Function 月格结果句(ByVal nFormula As Long, ByVal nPmc As Long) As String
    If nFormula + nPmc = 0 Then
        月格结果句 = "没有要改的月格。公式对的没有动。PMC回复出货的月格已是数值或空白。"
        Exit Function
    End If
    月格结果句 = "只改了不对的月格：" & vbCrLf & _
        "写回公式 " & nFormula & " 个，PMC回复出货收成数值或留空 " & nPmc & " 个。"
End Function

' 与⑤同一套数。先整块读入，再按项目套归类计算，最后按列写回。项目信息仍引用项目表。不改⑤。
' 这个参数不使用。先从宏列表藏起来。
Public Sub ②数值版刷新月格_Total_汇总_返修(Optional ByVal 占位 As Byte)
    If Not 宏是最新("②数值版刷新月格_Total_汇总_返修") Then Exit Sub
    Dim ws As Worksheet
    Dim groupWs As Worksheet
    Dim suites() As Variant
    Dim suiteCount As Long
    Dim nPlant As Long
    Dim nTodo As Long
    Dim oldCalc As XlCalculation
    Dim msg As String
    Dim repairMsg As String

    If Not 读取配置(True) Then Exit Sub
    准备快查
    只写起始行 = 0
    释放数值缓存
    On Error GoTo Clean
    数值运行中 = True
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then nTodo = nTodo + 1
    Next ws
    开始进度 "②数值版刷新月格_Total_汇总_返修", nTodo + 1
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            If 表内有引用错误(ws) Then 写套内周公式 ws
        End If
    Next ws
    进度说 "正在读取全表"
    Application.Calculate
    Set 数值项目月 = CreateObject("Scripting.Dictionary")
    Set 数值块 = CreateObject("Scripting.Dictionary")
    Set 厂别指向 = CreateObject("Scripting.Dictionary")
    For Each ws In 本工作簿.Worksheets
        If Not 是分厂表(ws) Then GoTo NextPlant
        进度一步 "正在按项目归类 " & ws.Name
        写数据月格数值 ws
        写上部数值 ws
        nPlant = nPlant + 1
NextPlant:
    Next ws
    suiteCount = 收集套(suites)
    进度一步 "正在写集团汇总数值"
    Set groupWs = 准备集团汇总()
    If groupWs Is Nothing Then
        repairMsg = 写全部返修数值()
        GoTo Finish
    End If
    铺集团版式 groupWs, 找到项目表()
    调整套数 groupWs, suiteCount
    写入集团套数值 groupWs, suites, suiteCount
    写上部数值 groupWs
    repairMsg = 写全部返修数值()
Finish:
    进度说 "正在统一格式"
    执行批量统一格式 False
    释放数值缓存
    结束进度
    数值运行中 = False
    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    还原计算方式 oldCalc
    Application.ScreenUpdating = True
    If groupWs Is Nothing Then
        msg = "已把 " & nPlant & " 张分厂表的月格和上部写成数值。没有项目表，集团汇总未生成。"
    Else
        msg = "已把 " & nPlant & " 张分厂表的月格和上部写成数值，并按项目套归类刷新「" & groupWs.Name & "」，共 " & suiteCount & " 套。" & vbCrLf & _
            "项目信息仍引用项目表。月格、上部、返修是算好的数，之后改周格或分厂月格不会自动跟着变。"
    End If
    If Len(repairMsg) > 0 Then msg = msg & vbCrLf & vbCrLf & repairMsg
    弹出 msg, vbInformation, "②数值版刷新月格_Total_汇总_返修"
    Exit Sub
Clean:
    只写起始行 = 0
    释放数值缓存
    结束进度
    数值运行中 = False
    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    还原计算方式 oldCalc
    Application.ScreenUpdating = True
    弹出 "②数值版刷新月格_Total_汇总_返修失败：" & Err.Description, vbExclamation, "②数值版刷新月格_Total_汇总_返修"
End Sub

Private Sub 写数据月格数值(ByVal ws As Worksheet)
    Dim headerRow As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim dataFirst As Long
    Dim stopRow As Long
    Dim nData As Long
    Dim span As Long
    Dim proj As Long
    Dim sheetRow As Long
    Dim r As Long
    Dim c As Long
    Dim w As Long
    Dim i As Long
    Dim k As Long
    Dim text As String
    Dim monthKey As String
    Dim key As String
    Dim projectName As String
    Dim s As Double
    Dim bad As Boolean
    Dim block As Variant
    Dim raw As Variant
    Dim out() As Variant
    Dim titles As Variant
    Dim titleCol(0 To 3) As Long
    Dim formulaRaw As Object
    Dim projOf As Object
    Dim weekOf As Object
    Dim weekCols As Collection
    Dim monthCols As Collection
    Dim pack As Object
    Dim project As Worksheet
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    deptCol = 找到列(ws, headerRow, "部门")
    If headerRow <= 0 Or catCol < 1 Then Exit Sub
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    dataFirst = headerRow + 1
    If 配置数据起 > dataFirst Then dataFirst = 配置数据起
    If dataFirst > lastRow Then Exit Sub
    stopRow = lastRow
    For r = dataFirst To lastRow
        If 是停词(格子文字(ws.Cells(r, catCol))) Then
            stopRow = r - 1
            Exit For
        End If
        If deptCol > 0 Then
            If 行含返修标记(ws, r, catCol, deptCol) Then
                stopRow = r - 1
                Exit For
            End If
        End If
    Next r
    If stopRow < dataFirst Then Exit Sub
    nData = stopRow - dataFirst + 1
    block = ws.Range(ws.Cells(dataFirst, 1), ws.Cells(stopRow, lastCol)).Value2
    If Not IsArray(block) Then Exit Sub
    If 厂别指向 Is Nothing Then Set 厂别指向 = CreateObject("Scripting.Dictionary")
    If 数值项目月 Is Nothing Then Set 数值项目月 = CreateObject("Scripting.Dictionary")
    Set projOf = CreateObject("Scripting.Dictionary")
    Set project = 找到项目表()
    projectName = ""
    If Not project Is Nothing Then projectName = project.Name
    titles = Array("项目号", "机种-DP/MRP", "客户", "配置")
    Set formulaRaw = CreateObject("Scripting.Dictionary")
    If Len(projectName) > 0 Then
        For i = LBound(titles) To UBound(titles)
            c = 找到列(ws, headerRow, CStr(titles(i)))
            titleCol(i - LBound(titles)) = c
            If c > 0 And c < catCol Then formulaRaw.Add CStr(c), ws.Range(ws.Cells(dataFirst, c), ws.Cells(stopRow, c)).Formula
        Next i
    End If
    span = 套跨度(ws)
    If span < 1 Then span = 1
    For r = 1 To nData
        text = 块文字(block, r, catCol)
        If Not 是销售起(text) Then GoTo NextSuiteRow
        proj = 0
        If Len(projectName) > 0 Then
            For i = LBound(titles) To UBound(titles)
                c = titleCol(i - LBound(titles))
                If c < 1 Or c >= catCol Then GoTo NextTitle
                If Not formulaRaw.Exists(CStr(c)) Then GoTo NextTitle
                proj = 公式指向项目行(公式列项(formulaRaw(CStr(c)), r), projectName)
                If proj > 0 Then Exit For
NextTitle:
            Next i
        End If
        If proj < 1 Then GoTo NextSuiteRow
        For i = 0 To span - 1
            If r + i > nData Then Exit For
            sheetRow = dataFirst + r + i - 1
            projOf(CStr(sheetRow)) = proj
            text = 块文字(block, r + i, catCol)
            If Len(text) > 0 Then 记入 厂别指向, ws.Name & "|" & CStr(proj) & "|" & text, sheetRow
        Next i
NextSuiteRow:
    Next r
    Set weekOf = CreateObject("Scripting.Dictionary")
    Set monthCols = New Collection
    For c = 1 To lastCol
        If Not 是月列(ws, headerRow, c) Then GoTo NextHead
        monthCols.Add c
        monthKey = 表头文本(ws, headerRow, c)
        Set weekCols = New Collection
        For w = 1 To lastCol
            If 是周列(ws, headerRow, w) Then
                If 周所属月(表头文本(ws, headerRow, w)) = monthKey Then weekCols.Add w
            End If
        Next w
        weekOf.Add CStr(c), weekCols
NextHead:
    Next c
    For k = 1 To monthCols.Count
        c = monthCols(k)
        monthKey = 表头文本(ws, headerRow, c)
        Set weekCols = weekOf(CStr(c))
        ReDim out(1 To nData, 1 To 1)
        For r = 1 To nData
            out(r, 1) = 块格(block, r, c)
            text = 块文字(block, r, catCol)
            If text = "" Or text = PMC名 Then GoTo NextKeep
            If 是差异行(text) Or 名单含(配置跳过月, text) Then GoTo NextKeep
            If weekCols Is Nothing Then GoTo NextKeep
            If weekCols.Count = 0 Then GoTo NextKeep
            s = 0
            bad = False
            For i = 1 To weekCols.Count
                If Not 块能加(block, r, CLng(weekCols(i)), s) Then
                    bad = True
                    Exit For
                End If
            Next i
            If Not bad Then out(r, 1) = s
NextKeep:
        Next r
        For r = 1 To nData
            text = 块文字(block, r, catCol)
            If Not 是差异行(text) Then GoTo NextMemDiff
            If 套内差额(block, catCol, r, nData, span, text, out, s) Then out(r, 1) = s
NextMemDiff:
        Next r
        写一列 ws, c, dataFirst, out
        For r = 1 To nData
            block(r, c) = out(r, 1)
            text = 块文字(block, r, catCol)
            If text = "" Or text = PMC名 Or 是差异行(text) Or 名单含(配置跳过月, text) Then GoTo NextAdd
            sheetRow = dataFirst + r - 1
            If Not projOf.Exists(CStr(sheetRow)) Then GoTo NextAdd
            proj = CLng(projOf(CStr(sheetRow)))
            key = ws.Name & "|" & CStr(proj) & "|" & text
            If Not 厂别指向.Exists(key) Then GoTo NextAdd
            If CLng(厂别指向(key)) <> sheetRow Then GoTo NextAdd
            If Len(monthKey) <> 7 Then GoTo NextAdd
            key = CStr(proj) & "|" & text & "|" & monthKey
            s = 数项(out(r, 1))
            If 数值项目月.Exists(key) Then
                数值项目月(key) = CDbl(数值项目月(key)) + s
            Else
                数值项目月.Add key, s
            End If
NextAdd:
        Next r
    Next k
    Set pack = CreateObject("Scripting.Dictionary")
    pack.Add "a", dataFirst
    pack.Add "b", stopRow
    pack.Add "v", block
    If 数值块 Is Nothing Then Set 数值块 = CreateObject("Scripting.Dictionary")
    If 数值块.Exists(ws.Name) Then
        数值块(ws.Name) = pack
    Else
        数值块.Add ws.Name, pack
    End If
End Sub

Private Sub 写上部数值(ByVal ws As Worksheet)
    Dim headerRow As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim totalCol As Long
    Dim remarkCol As Long
    Dim monthFirst As Long
    Dim monthLast As Long
    Dim lastCol As Long
    Dim dataFirst As Long
    Dim dataLast As Long
    Dim c As Long
    Dim i As Long
    Dim d As Long
    Dim gCount As Long
    Dim dCount As Long
    Dim nCount As Long
    Dim rowNum As Long
    Dim blockStart As Long
    Dim deptFirst As Long
    Dim deptLast As Long
    Dim groups As Collection
    Dim depts As Collection
    Dim deptNames As Collection
    Dim own As Collection
    Dim label As String
    Dim deptName As String
    Dim catVals As Variant
    Dim deptVals As Variant
    Dim numVals As Variant
    Dim bucket As Object
    Dim pack As Object
    Dim block As Variant
    Dim useBlock As Boolean
    Dim nRows As Long
    Dim idx As Long
    Dim topArr() As Variant
    Dim rowSum As Object
    headerRow = 找到表头(ws)
    If headerRow <= 1 And 配置表头行 > 1 Then headerRow = 配置表头行
    If headerRow <= 1 Then Exit Sub
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    deptCol = 找到列(ws, headerRow, "部门")
    totalCol = 找到列(ws, headerRow, "Total")
    remarkCol = 找到列(ws, headerRow, "备注")
    If catCol = 0 Or deptCol = 0 Then Exit Sub
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = catCol + 1 To lastCol
        If 是月列(ws, headerRow, c) Then
            If monthFirst = 0 Then monthFirst = c
            monthLast = c
        End If
    Next c
    Set pack = 取数值包(ws)
    If Not pack Is Nothing Then
        dataFirst = CLng(pack("a"))
        dataLast = CLng(pack("b"))
        block = pack("v")
        useBlock = IsArray(block)
    Else
        dataFirst = headerRow + 1
        dataLast = 数据末行(ws, headerRow, catCol)
        If dataLast < dataFirst Then dataLast = dataFirst
        dataLast = 返修前一行(ws, catCol, deptCol, dataFirst, dataLast)
        If dataLast < dataFirst Then dataLast = dataFirst - 1
    End If
    Set groups = 上部类别表(配置上部集团类, 1)
    Set depts = 上部类别表(配置上部部门类, 2)
    Set deptNames = 上部类别表(配置上部部门, 3)
    gCount = groups.Count
    dCount = depts.Count
    nCount = deptNames.Count
    If gCount < 1 Or dCount < 1 Or nCount < 1 Then Exit Sub
    deptFirst = 2 + gCount
    rowNum = deptFirst
    For d = 0 To nCount - 1
        Set own = 部门自己的类别(d, depts)
        If own.Count < 1 Then Exit Sub
        rowNum = rowNum + own.Count
    Next d
    deptLast = rowNum - 1
    If deptLast >= headerRow - 1 Then Exit Sub
    nRows = 0
    If dataLast >= dataFirst Then nRows = dataLast - dataFirst + 1
    If nRows > 0 And Not useBlock Then
        catVals = 读列(ws, catCol, dataFirst, dataLast)
        deptVals = 读列(ws, deptCol, dataFirst, dataLast)
    End If
    Set rowSum = CreateObject("Scripting.Dictionary")
    For i = 0 To gCount - 1
        rowNum = 2 + i
        ws.Cells(rowNum, catCol).Value = 第几个(groups, i)
        If i = 0 Then ws.Cells(rowNum, deptCol).Value = "集团"
    Next i
    rowNum = deptFirst
    For d = 0 To nCount - 1
        Set own = 部门自己的类别(d, depts)
        deptName = 第几个(deptNames, d)
        blockStart = rowNum
        For i = 1 To own.Count
            ws.Cells(rowNum, catCol).Value = CStr(own(i))
            If i = 1 Then ws.Cells(rowNum, deptCol).Value = deptName
            rowNum = rowNum + 1
        Next i
    Next d
    For c = catCol + 1 To lastCol
        If c = remarkCol Or c = totalCol Then GoTo NextDeptCol
        If Not 是月列(ws, headerRow, c) And Not 是周列(ws, headerRow, c) Then GoTo NextDeptCol
        Set bucket = Nothing
        If nRows > 0 Then
            If useBlock Then
                Set bucket = 块上部门合计(block, catCol, deptCol, c, nRows)
            Else
                numVals = 读列(ws, c, dataFirst, dataLast)
                Set bucket = 列上部门合计(catVals, deptVals, numVals, nRows)
            End If
        End If
        ReDim topArr(1 To deptLast - deptFirst + 1, 1 To 1)
        idx = 0
        rowNum = deptFirst
        For d = 0 To nCount - 1
            Set own = 部门自己的类别(d, depts)
            deptName = 第几个(deptNames, d)
            For i = 1 To own.Count
                idx = idx + 1
                label = CStr(own(i))
                If bucket Is Nothing Then
                    topArr(idx, 1) = 0
                Else
                    topArr(idx, 1) = 字典数(bucket, label & "|" & deptName)
                End If
                If 是月列(ws, headerRow, c) Then 累加 rowSum, CStr(rowNum), CDbl(topArr(idx, 1))
                rowNum = rowNum + 1
            Next i
        Next d
        写一列 ws, c, deptFirst, topArr
NextDeptCol:
    Next c
    If totalCol > 0 And deptLast >= deptFirst Then
        ReDim topArr(1 To deptLast - deptFirst + 1, 1 To 1)
        idx = 0
        For rowNum = deptFirst To deptLast
            idx = idx + 1
            topArr(idx, 1) = 字典数(rowSum, CStr(rowNum))
        Next rowNum
        写一列 ws, totalCol, deptFirst, topArr
    End If
    rowNum = deptFirst
    For d = 0 To nCount - 1
        Set own = 部门自己的类别(d, depts)
        deptName = 第几个(deptNames, d)
        blockStart = rowNum
        rowNum = rowNum + own.Count
        排上部样式 ws, blockStart, rowNum - 1, deptCol, catCol, lastCol, totalCol, remarkCol, headerRow, deptName
    Next d
    Set rowSum = CreateObject("Scripting.Dictionary")
    For c = catCol + 1 To lastCol
        If c = remarkCol Or c = totalCol Then GoTo NextGroupCol
        If Not 是月列(ws, headerRow, c) And Not 是周列(ws, headerRow, c) Then GoTo NextGroupCol
        ReDim topArr(1 To gCount, 1 To 1)
        For i = 0 To gCount - 1
            rowNum = 2 + i
            label = 第几个(groups, i)
            topArr(i + 1, 1) = 上部同名合计(ws, deptFirst, deptLast, catCol, c, label)
            If 是月列(ws, headerRow, c) Then 累加 rowSum, CStr(rowNum), CDbl(topArr(i + 1, 1))
        Next i
        写一列 ws, c, 2, topArr
NextGroupCol:
    Next c
    If totalCol > 0 And gCount > 0 Then
        ReDim topArr(1 To gCount, 1 To 1)
        For i = 0 To gCount - 1
            topArr(i + 1, 1) = 字典数(rowSum, CStr(2 + i))
        Next i
        写一列 ws, totalCol, 2, topArr
    End If
    排上部样式 ws, 2, 1 + gCount, deptCol, catCol, lastCol, totalCol, remarkCol, headerRow, "集团"
    清上部残留 ws, headerRow, deptLast, catCol, lastCol, totalCol, remarkCol
    清空隔行 ws, headerRow - 2, deptLast, lastCol
End Sub

Private Function 返修前一行(ByVal ws As Worksheet, ByVal catCol As Long, ByVal deptCol As Long, _
    ByVal dataFirst As Long, ByVal dataLast As Long) As Long
    Dim r As Long
    返修前一行 = dataLast
    If deptCol < 1 Or dataLast < dataFirst Then Exit Function
    For r = dataFirst To dataLast
        If 行含返修标记(ws, r, catCol, deptCol) Then
            返修前一行 = r - 1
            Exit Function
        End If
    Next r
End Function

' 分厂/集团汇总数据区起止：先定，上部合计和返修共用。结尾停在返修标记前一行。
Private Sub 分厂数据起止(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long, _
    ByVal deptCol As Long, ByRef dataFirst As Long, ByRef dataLast As Long)
    Dim lastR As Long
    Dim r As Long
    dataFirst = headerRow + 1
    If 配置数据起 > dataFirst Then dataFirst = 配置数据起
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If deptCol > 0 Then
        If ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row > lastR Then
            lastR = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
        End If
    End If
    If ws.Cells(ws.Rows.Count, 8).End(xlUp).Row > lastR Then
        lastR = ws.Cells(ws.Rows.Count, 8).End(xlUp).Row
    End If
    If lastR > dataFirst + 扫描行上限 Then lastR = dataFirst + 扫描行上限
    dataLast = lastR
    If dataLast < dataFirst Then
        dataLast = dataFirst
        Exit Sub
    End If
    For r = dataFirst To lastR
        If 是停词(格子文字(ws.Cells(r, catCol))) Or 行含返修标记(ws, r, catCol, deptCol) Then
            dataLast = r - 1
            Exit For
        End If
    Next r
    If dataLast < dataFirst Then dataLast = dataFirst
End Sub

Private Function 列上部门合计(ByVal catVals As Variant, ByVal deptVals As Variant, ByVal numVals As Variant, _
    ByVal nRows As Long) As Object
    Dim dict As Object
    Dim i As Long
    Dim carry As String
    Dim shown As String
    Dim cat As String
    Dim key As String
    Dim s As Double
    Set dict = CreateObject("Scripting.Dictionary")
    For i = 1 To nRows
        shown = 列项(deptVals, i)
        If Len(shown) > 0 Then carry = shown
        cat = 列项(catVals, i)
        If Len(cat) = 0 Then GoTo NextBucket
        key = cat & "|" & carry
        s = 数组数值(numVals, i)
        If dict.Exists(key) Then
            dict(key) = CDbl(dict(key)) + s
        Else
            dict.Add key, s
        End If
NextBucket:
    Next i
    Set 列上部门合计 = dict
End Function

Private Function 字典数(ByVal dict As Object, ByVal key As String) As Double
    If dict Is Nothing Then Exit Function
    If dict.Exists(key) Then 字典数 = CDbl(dict(key))
End Function

Private Function 上部同名合计(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal catCol As Long, ByVal col As Long, ByVal label As String) As Double
    Dim r As Long
    Dim s As Double
    If r2 < r1 Then Exit Function
    For r = r1 To r2
        If StrComp(格子文字(ws.Cells(r, catCol)), label, vbTextCompare) = 0 Then s = s + 格子数值(ws.Cells(r, col))
    Next r
    上部同名合计 = s
End Function

Private Function 月区间合计(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal c1 As Long, ByVal c2 As Long) As Double
    Dim c As Long
    Dim s As Double
    If c1 < 1 Or c2 < c1 Then Exit Function
    For c = c1 To c2
        s = s + 格子数值(ws.Cells(rowNum, c))
    Next c
    月区间合计 = s
End Function

Private Function 仅月合计(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal rowNum As Long, _
    ByVal c1 As Long, ByVal c2 As Long) As Double
    Dim c As Long
    If c1 < 1 Or c2 < c1 Then Exit Function
    For c = c1 To c2
        If 是月列(ws, headerRow, c) Then 仅月合计 = 仅月合计 + 格子数值(ws.Cells(rowNum, c))
    Next c
End Function

Private Sub 写入集团套数值(ByVal ws As Worksheet, ByRef suites() As Variant, ByVal suiteCount As Long)
    Dim headerRow As Long
    Dim catCol As Long
    Dim i As Long
    Dim r As Long
    Dim c As Long
    Dim startRow As Long
    Dim projectRow As Long
    Dim firstProject As Long
    Dim occ As Long
    Dim lastCol As Long
    Dim totalCol As Long
    Dim remarkCol As Long
    Dim monthFirst As Long
    Dim monthLast As Long
    Dim span As Long
    Dim project As Worksheet
    Dim projectHeader As Long
    Dim srcCol As Long
    Dim title As String
    Dim label As String
    Dim firstRow As Long
    Dim lastRow As Long
    Dim s As Double
    Dim deptCol As Long
    Dim projDeptCol As Long
    Dim nBlock As Long
    Dim idx As Long
    Dim deptText As String
    Dim monthKey As String
    Dim gblock() As Variant
    Dim out() As Variant
    Dim blank() As Variant
    Dim pack As Object
    If suiteCount <= 0 Then Exit Sub
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then Exit Sub
    totalCol = 找到列(ws, headerRow, "Total")
    remarkCol = 找到列(ws, headerRow, "备注")
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastCol
        If 是月列(ws, headerRow, c) Then
            If monthFirst = 0 Then monthFirst = c
            monthLast = c
        End If
    Next c
    span = 套跨度(ws)
    Set project = 找到项目表()
    projectHeader = 0
    If Not project Is Nothing Then projectHeader = 找到表头(project)
    firstProject = 0
    firstRow = 0
    lastRow = 0
    For i = 1 To suiteCount
        startRow = 套起始行(ws, headerRow, catCol, i)
        If startRow <= 0 Then GoTo NextSuite
        If firstRow = 0 Then firstRow = startRow
        lastRow = startRow + span - 1
        解开区域合并 ws, startRow, lastRow, 1, lastCol
        ws.Range(ws.Cells(startRow, 1), ws.Cells(lastRow, lastCol)).NumberFormat = "General"
        occ = CLng(suites(i, 2))
        projectRow = CLng(suites(i, 3))
        If projectRow > 0 And firstProject = 0 Then firstProject = projectRow
        For r = 0 To span - 1
            ws.Cells(startRow + r, catCol).Value = 第几个(配置集团套, r)
        Next r
        If projectRow > 0 And projectHeader > 0 Then
            For c = 1 To catCol - 1
                title = 表头文本(ws, headerRow, c)
                srcCol = 找到列(project, projectHeader, title)
                If srcCol > 0 Then 链指定列 project, projectRow, srcCol, ws, startRow, lastRow, c
            Next c
        End If
NextSuite:
    Next i
    If firstRow > 0 And lastRow >= firstRow Then
        nBlock = lastRow - firstRow + 1
        ReDim gblock(1 To nBlock, 1 To lastCol)
        deptCol = 找到列(ws, headerRow, "部门")
        projDeptCol = 0
        If Not project Is Nothing And projectHeader > 0 Then projDeptCol = 找到列(project, projectHeader, "部门")
        For i = 1 To suiteCount
            startRow = 套起始行(ws, headerRow, catCol, i)
            If startRow <= 0 Then GoTo NextFill
            projectRow = CLng(suites(i, 3))
            deptText = ""
            If projectRow > 0 And projDeptCol > 0 Then deptText = 格子文字(project.Cells(projectRow, projDeptCol))
            For r = 0 To span - 1
                idx = startRow - firstRow + 1 + r
                If idx < 1 Or idx > nBlock Then GoTo NextFillRow
                label = 第几个(配置集团套, r)
                gblock(idx, catCol) = label
                If deptCol > 0 Then gblock(idx, deptCol) = deptText
NextFillRow:
            Next r
NextFill:
        Next i
        For c = catCol + 1 To lastCol
            If Not 是月列(ws, headerRow, c) Then GoTo NextGroupMonth
            monthKey = 表头文本(ws, headerRow, c)
            ReDim out(1 To nBlock, 1 To 1)
            For i = 1 To suiteCount
                startRow = 套起始行(ws, headerRow, catCol, i)
                If startRow <= 0 Then GoTo NextSumSuite
                projectRow = CLng(suites(i, 3))
                For r = 0 To span - 1
                    label = 第几个(配置集团套, r)
                    If 是差异行(label) Then GoTo NextSumRow
                    idx = startRow - firstRow + 1 + r
                    If idx >= 1 And idx <= nBlock Then out(idx, 1) = 项目月数(projectRow, label, monthKey)
NextSumRow:
                Next r
NextSumSuite:
            Next i
            For i = 1 To suiteCount
                startRow = 套起始行(ws, headerRow, catCol, i)
                If startRow <= 0 Then GoTo NextDiffSuite
                For r = 0 To span - 1
                    label = 第几个(配置集团套, r)
                    If Not 是差异行(label) Then GoTo NextDiffRow
                    idx = startRow - firstRow + 1 + r
                    If idx < 1 Or idx > nBlock Then GoTo NextDiffRow
                    If 套内差额(gblock, catCol, idx, nBlock, span, label, out, s) Then out(idx, 1) = s
NextDiffRow:
                Next r
NextDiffSuite:
            Next i
            写一列 ws, c, firstRow, out
            For idx = 1 To nBlock
                gblock(idx, c) = out(idx, 1)
            Next idx
NextGroupMonth:
        Next c
        If totalCol > 0 And monthFirst > 0 Then
            ReDim out(1 To nBlock, 1 To 1)
            For idx = 1 To nBlock
                s = 0
                For c = monthFirst To monthLast
                    If 是月列(ws, headerRow, c) Then s = s + 块数(gblock, idx, c)
                Next c
                out(idx, 1) = s
                gblock(idx, totalCol) = s
            Next idx
            写一列 ws, totalCol, firstRow, out
        End If
        ReDim blank(1 To nBlock, 1 To 1)
        For c = catCol + 1 To lastCol
            If c = remarkCol Or 是周列(ws, headerRow, c) Then 写一列 ws, c, firstRow, blank
        Next c
        Set pack = CreateObject("Scripting.Dictionary")
        pack.Add "a", firstRow
        pack.Add "b", lastRow
        pack.Add "v", gblock
        If 数值块 Is Nothing Then Set 数值块 = CreateObject("Scripting.Dictionary")
        If 数值块.Exists(ws.Name) Then
            数值块(ws.Name) = pack
        Else
            数值块.Add ws.Name, pack
        End If
    End If
End Sub

Private Function 月匹配数值(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long, _
    ByVal projectRow As Long, ByVal occ As Long, ByVal label As String) As Double
    Dim plant As Worksheet
    Dim rowNum As Long
    Dim monthCol As Long
    Dim monthKey As String
    Dim key As String
    Dim project As Worksheet
    If projectRow < 1 Or Len(label) = 0 Then Exit Function
    monthKey = 表头文本(ws, headerRow, col)
    If Len(monthKey) <> 7 Then Exit Function
    Set project = 找到项目表()
    If Not project Is Nothing Then key = 套键(project, projectRow)
    For Each plant In 本工作簿.Worksheets
        If Not 是分厂表(plant) Then GoTo NextHit
        rowNum = 0
        If Not 厂别指向 Is Nothing Then
            If 厂别指向.Exists(plant.Name & "|" & CStr(projectRow) & "|" & label) Then
                rowNum = CLng(厂别指向(plant.Name & "|" & CStr(projectRow) & "|" & label))
            End If
        End If
        If rowNum < 1 And Len(key) > 0 Then rowNum = 厂别套中的行(plant, key, occ, label)
        monthCol = 同月列(plant, monthKey)
        If rowNum > 0 And monthCol > 0 Then 月匹配数值 = 月匹配数值 + 格子数值(plant.Cells(rowNum, monthCol))
NextHit:
    Next plant
End Function

Private Function 写全部返修数值() As String
    Dim params As Object
    Dim ws As Worksheet
    Dim lines As String
    Dim result As String
    Dim n As Long
    Set params = 解析返修参数()
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            进度一步 "正在写返修数值 " & ws.Name
            result = 写一张返修数值(ws, params)
            lines = lines & ws.Name & "：" & result & vbCrLf
            n = n + 1
        End If
    Next ws
    If Len(集团表名) > 0 Then
        result = 写指定表返修数值(集团表名, params)
        If Len(result) > 0 Then
            lines = lines & 集团表名 & "：" & result & vbCrLf
            n = n + 1
        End If
    End If
    If n = 0 Then
        写全部返修数值 = "没有可写返修的表。"
    Else
        写全部返修数值 = "返修已写成数值。" & vbCrLf & lines
    End If
End Function

Private Function 写指定表返修数值(ByVal sheetName As String, ByVal params As Object) As String
    Dim ws As Worksheet
    If Len(sheetName) = 0 Then Exit Function
    On Error Resume Next
    Set ws = 本工作簿.Worksheets(sheetName)
    On Error GoTo 0
    If ws Is Nothing Then Exit Function
    If 是五百零一表(ws) Or 是分厂表(ws) Then Exit Function
    If 找到表头(ws) < 1 Then Exit Function
    进度说 "正在写返修数值 " & ws.Name
    写指定表返修数值 = 写一张返修数值(ws, params)
End Function

Private Function 写一张返修数值(ByVal ws As Worksheet, ByVal params As Object) As String
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim sumEnd As Long
    Dim r As Long
    Dim months() As Long
    Dim monthN As Long
    Dim bottleneck As String
    Dim outputName As String
    Dim hits As Object
    Dim dept As String
    Dim plant As String
    Dim wroteRepair As Boolean
    Dim addedRepair As Boolean
    On Error GoTo 写数值返修失败
    If 是五百零一表(ws) Then
        写一张返修数值 = "5001 跳过"
        Exit Function
    End If
    header = 找到表头(ws)
    If header < 2 Then
        写一张返修数值 = "格式不符，跳过"
        Exit Function
    End If
    catCol = 找到列(ws, header, "类别")
    If catCol < 1 Then catCol = 找到列(ws, header, "业务分类")
    deptCol = 找到列(ws, header, "部门")
    If catCol < 1 Or deptCol < 1 Then
        写一张返修数值 = "格式不符，跳过"
        Exit Function
    End If
    dataStart = header + 1
    If 配置数据起 > dataStart Then dataStart = 配置数据起
    收集月列 ws, header, months, monthN
    If monthN < 1 Then
        写一张返修数值 = "没有月列，跳过"
        Exit Function
    End If
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row > lastR Then lastR = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
    If lastR > dataStart + 30000 Then lastR = dataStart + 30000
    If lastR < dataStart Then
        写一张返修数值 = "无数据，跳过"
        Exit Function
    End If
    ' 与公式版一致：夹在套中间的返修先挪到表底，再算合计终点与补行。
    返修行挪到底 ws, catCol, deptCol, dataStart
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row > lastR Then lastR = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
    If lastR > dataStart + 30000 Then lastR = dataStart + 30000
    If lastR < dataStart Then
        写一张返修数值 = "无数据，跳过"
        Exit Function
    End If
    sumEnd = lastR
    For r = dataStart To lastR
        If 行含返修标记(ws, r, catCol, deptCol) Then
            sumEnd = r - 1
            Exit For
        End If
    Next r
    addedRepair = 补RD返修两行(ws, catCol, deptCol, lastR)
    plant = 返修厂名(ws.Name)
    bottleneck = 分厂瓶颈名
    If Len(bottleneck) = 0 Then bottleneck = "瓶颈投产-物料"
    outputName = "模块产出"
    Set hits = CreateObject("Scripting.Dictionary")
    For r = sumEnd + 1 To lastR
        If InStr(1, Trim$(格子文字(ws.Cells(r, catCol))), bottleneck) > 0 Then
            dept = 返修部门名(合并格文字(ws.Cells(r, deptCol)))
            hits(dept) = r
            If 是集团汇总表(ws.Name) Then
                写集团返修数值 ws, r, header, months, monthN, bottleneck, dept
            Else
                写瓶颈返修数值 ws, r, catCol, deptCol, months, monthN, dataStart, sumEnd, params, plant, dept
            End If
            wroteRepair = True
        End If
    Next r
    For r = sumEnd + 1 To lastR
        If InStr(1, Trim$(格子文字(ws.Cells(r, catCol))), outputName) > 0 Then
            dept = 返修部门名(合并格文字(ws.Cells(r, deptCol)))
            If 是集团汇总表(ws.Name) Then
                写集团返修数值 ws, r, header, months, monthN, outputName, dept
            Else
                写模块返修数值 ws, r, months, monthN, params, plant, dept, hits
            End If
            wroteRepair = True
        End If
    Next r
    刷RD返修底色 ws, header, lastR
    If wroteRepair And addedRepair Then
        写一张返修数值 = "已补 RD返修两行，返修已写成数值"
    ElseIf wroteRepair Then
        写一张返修数值 = "返修已写成数值"
    Else
        写一张返修数值 = "没有返修行"
    End If
    Exit Function
写数值返修失败:
    写一张返修数值 = "写入失败：" & Err.Description
    Err.Clear
    On Error GoTo 0
End Function

Private Sub 写瓶颈返修数值(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long, _
    ByVal deptCol As Long, ByRef months() As Long, ByVal monthN As Long, _
    ByVal dataStart As Long, ByVal sumEnd As Long, ByVal params As Object, _
    ByVal plant As String, ByVal dept As String)
    Dim i As Long
    Dim r As Long
    Dim catVals As Variant
    Dim deptVals As Variant
    Dim numVals As Variant
    Dim catNeed As String
    Dim p拆解 As String
    Dim p返修 As String
    Dim p良率 As String
    Dim factor As Double
    Dim s As Double
    If sumEnd < dataStart Then Exit Sub
    取返修参数 params, plant, dept, p拆解, p返修, p良率
    factor = (1# - Val(p拆解) * Val(p返修))
    清这些月格 ws, rowNum, months, monthN
    Dim pack As Object
    Dim block As Variant
    Dim useBlock As Boolean
    Dim idx As Long
    Set pack = 取数值包(ws)
    If Not pack Is Nothing Then
        If CLng(pack("a")) = dataStart And CLng(pack("b")) = sumEnd Then
            block = pack("v")
            useBlock = IsArray(block)
        End If
    End If
    catNeed = 格子文字(ws.Cells(rowNum, catCol))
    If useBlock Then
        For i = 1 To monthN
            s = 0
            For r = dataStart To sumEnd
                idx = r - dataStart + 1
                If StrComp(块文字(block, idx, catCol), catNeed, vbTextCompare) <> 0 Then GoTo NextBlockRepair
                If StrComp(块文字(block, idx, deptCol), dept, vbTextCompare) <> 0 Then GoTo NextBlockRepair
                s = s + 块数(block, idx, months(i))
NextBlockRepair:
            Next r
            写入数值 ws.Cells(rowNum, months(i)), s * factor
        Next i
        Exit Sub
    End If
    catVals = 读列(ws, catCol, dataStart, sumEnd)
    deptVals = 读列(ws, deptCol, dataStart, sumEnd)
    catNeed = 格子文字(ws.Cells(rowNum, catCol))
    For i = 1 To monthN
        numVals = 读列(ws, months(i), dataStart, sumEnd)
        s = 0
        For r = dataStart To sumEnd
            If StrComp(列项(catVals, r - dataStart + 1), catNeed, vbTextCompare) <> 0 Then GoTo NextRepair
            If StrComp(列项(deptVals, r - dataStart + 1), dept, vbTextCompare) <> 0 Then GoTo NextRepair
            s = s + 数组数值(numVals, r - dataStart + 1)
NextRepair:
        Next r
        写入数值 ws.Cells(rowNum, months(i)), s * factor
    Next i
End Sub

Private Sub 写模块返修数值(ByVal ws As Worksheet, ByVal rowNum As Long, ByRef months() As Long, _
    ByVal monthN As Long, ByVal params As Object, ByVal plant As String, ByVal dept As String, ByVal hits As Object)
    Dim i As Long
    Dim srcRow As Long
    Dim p拆解 As String
    Dim p返修 As String
    Dim p良率 As String
    Dim yield As Double
    取返修参数 params, plant, dept, p拆解, p返修, p良率
    yield = Val(p良率)
    清这些月格 ws, rowNum, months, monthN
    If monthN < 2 Then Exit Sub
    If hits Is Nothing Then Exit Sub
    If Not hits.Exists(dept) Then Exit Sub
    srcRow = CLng(hits(dept))
    For i = 2 To monthN
        写入数值 ws.Cells(rowNum, months(i)), 格子数值(ws.Cells(srcRow, months(i - 1))) * yield
    Next i
End Sub

Private Sub 写集团返修数值(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal header As Long, _
    ByRef months() As Long, ByVal monthN As Long, ByVal catText As String, ByVal dept As String)
    Dim i As Long
    Dim plant As Worksheet
    Dim rowAt As Long
    Dim monthCol As Long
    Dim monthKey As String
    Dim n As Long
    Dim s As Double
    清这些月格 ws, rowNum, months, monthN
    For i = 1 To monthN
        monthKey = 表头文本(ws, header, months(i))
        If Len(monthKey) <> 7 Then GoTo NextGroupRepair
        n = 0
        s = 0
        For Each plant In 本工作簿.Worksheets
            If Not 是分厂表(plant) Then GoTo NextPlantRepair
            rowAt = 厂别返修行(plant, catText, dept)
            monthCol = 同月列(plant, monthKey)
            If rowAt > 0 And monthCol > 0 Then
                s = s + 格子数值(plant.Cells(rowAt, monthCol))
                n = n + 1
            End If
NextPlantRepair:
        Next plant
        If n > 0 Then 写入数值 ws.Cells(rowNum, months(i)), s
NextGroupRepair:
    Next i
End Sub

Private Sub 写入数值(ByVal cell As Range, ByVal n As Double)
    On Error Resume Next
    If cell.MergeCells Then
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then Exit Sub
    End If
    cell.Value = n
End Sub

Private Function 格子数值(ByVal cell As Range) As Double
    Dim v As Variant
    On Error Resume Next
    If cell.MergeCells Then Set cell = cell.MergeArea.Cells(1, 1)
    v = cell.Value2
    If Err.Number <> 0 Or IsError(v) Or IsEmpty(v) Then Exit Function
    If IsNumeric(v) Then 格子数值 = CDbl(v)
End Function

Private Function 数组数值(ByVal vals As Variant, ByVal rowIndex As Long) As Double
    Dim v As Variant
    v = 格项(vals, rowIndex)
    If IsError(v) Or IsEmpty(v) Then Exit Function
    If IsNumeric(v) Then 数组数值 = CDbl(v)
End Function

Private Function 数组能加(ByVal vals As Variant, ByVal rowIndex As Long, ByRef total As Double) As Boolean
    Dim v As Variant
    v = 格项(vals, rowIndex)
    If IsError(v) Then Exit Function
    If IsEmpty(v) Then
        数组能加 = True
        Exit Function
    End If
    If IsNumeric(v) Then total = total + CDbl(v)
    数组能加 = True
End Function

Private Function 能算差异(ByVal ws As Worksheet, ByVal startRow As Long, ByVal col As Long, _
    ByVal label As String, ByRef n As Double) As Boolean
    Dim catCol As Long
    Dim headerRow As Long
    Dim minuend As Long
    Dim subtrahend As Long
    Dim r As Long
    Dim text As String
    Dim v1 As Variant
    Dim v2 As Variant
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    For r = startRow To startRow + 套跨度(ws) - 1
        text = 格子文字(ws.Cells(r, catCol))
        If text = 差异被减(label) Then minuend = r
        If text = 差异减数(label) Then subtrahend = r
    Next r
    If minuend = 0 Or subtrahend = 0 Then Exit Function
    On Error Resume Next
    v1 = ws.Cells(minuend, col).Value2
    v2 = ws.Cells(subtrahend, col).Value2
    If Err.Number <> 0 Or IsError(v1) Or IsError(v2) Then Exit Function
    On Error GoTo 0
    n = 0
    If IsNumeric(v1) Then n = CDbl(v1)
    If IsNumeric(v2) Then n = n - CDbl(v2)
    能算差异 = True
End Function

Private Sub 释放数值缓存()
    Set 数值块 = Nothing
    Set 数值项目月 = Nothing
    Set 厂别指向 = Nothing
End Sub

Private Function 取数值包(ByVal ws As Worksheet) As Object
    If 数值块 Is Nothing Or ws Is Nothing Then Exit Function
    If 数值块.Exists(ws.Name) Then Set 取数值包 = 数值块(ws.Name)
End Function

Private Sub 写一列(ByVal ws As Worksheet, ByVal col As Long, ByVal r1 As Long, ByVal vals As Variant)
    Dim n As Long
    On Error Resume Next
    If col < 1 Or r1 < 1 Then Exit Sub
    If Not IsArray(vals) Then
        ws.Cells(r1, col).Value = vals
        Exit Sub
    End If
    n = UBound(vals, 1)
    If n < 1 Then Exit Sub
    ws.Range(ws.Cells(r1, col), ws.Cells(r1 + n - 1, col)).Value = vals
End Sub

Private Function 块格(ByVal block As Variant, ByVal r As Long, ByVal c As Long) As Variant
    On Error Resume Next
    块格 = block(r, c)
End Function

Private Function 块文字(ByVal block As Variant, ByVal r As Long, ByVal c As Long) As String
    块文字 = 变体成文字(块格(block, r, c))
End Function

Private Function 块数(ByVal block As Variant, ByVal r As Long, ByVal c As Long) As Double
    块数 = 数项(块格(block, r, c))
End Function

Private Function 数项(ByVal v As Variant) As Double
    If IsError(v) Or IsEmpty(v) Then Exit Function
    If IsNumeric(v) Then 数项 = CDbl(v)
End Function

Private Function 块能加(ByVal block As Variant, ByVal r As Long, ByVal c As Long, ByRef total As Double) As Boolean
    Dim v As Variant
    v = 块格(block, r, c)
    If IsError(v) Then Exit Function
    If IsNumeric(v) Then total = total + CDbl(v)
    块能加 = True
End Function

Private Function 公式列项(ByVal raw As Variant, ByVal idx As Long) As String
    On Error Resume Next
    If IsArray(raw) Then
        公式列项 = CStr(raw(idx, 1))
    ElseIf idx = 1 Then
        公式列项 = CStr(raw)
    End If
End Function

Private Function 套内差额(ByVal block As Variant, ByVal catCol As Long, ByVal rowIndex As Long, _
    ByVal nData As Long, ByVal span As Long, ByVal label As String, ByRef nums() As Variant, ByRef n As Double) As Boolean
    Dim startIdx As Long
    Dim i As Long
    Dim text As String
    Dim minu As Long
    Dim subn As Long
    startIdx = rowIndex
    For i = rowIndex To rowIndex - span + 1 Step -1
        If i < 1 Then Exit For
        If 是销售起(块文字(block, i, catCol)) Then
            startIdx = i
            Exit For
        End If
    Next i
    For i = startIdx To startIdx + span - 1
        If i > nData Or i < 1 Then Exit For
        text = 块文字(block, i, catCol)
        If text = 差异被减(label) Then minu = i
        If text = 差异减数(label) Then subn = i
    Next i
    If minu = 0 Or subn = 0 Then Exit Function
    n = 数项(nums(minu, 1)) - 数项(nums(subn, 1))
    套内差额 = True
End Function

Private Function 块上部门合计(ByVal block As Variant, ByVal catCol As Long, ByVal deptCol As Long, _
    ByVal valCol As Long, ByVal nRows As Long) As Object
    Dim dict As Object
    Dim i As Long
    Dim carry As String
    Dim shown As String
    Dim cat As String
    Dim key As String
    Dim s As Double
    Set dict = CreateObject("Scripting.Dictionary")
    For i = 1 To nRows
        shown = 块文字(block, i, deptCol)
        If Len(shown) > 0 Then carry = shown
        cat = 块文字(block, i, catCol)
        If Len(cat) = 0 Then GoTo NextBlockBucket
        key = cat & "|" & carry
        s = 块数(block, i, valCol)
        If dict.Exists(key) Then
            dict(key) = CDbl(dict(key)) + s
        Else
            dict.Add key, s
        End If
NextBlockBucket:
    Next i
    Set 块上部门合计 = dict
End Function

Private Sub 累加(ByVal dict As Object, ByVal key As String, ByVal n As Double)
    If dict Is Nothing Then Exit Sub
    If dict.Exists(key) Then
        dict(key) = CDbl(dict(key)) + n
    Else
        dict.Add key, n
    End If
End Sub

Private Function 项目月数(ByVal projectRow As Long, ByVal label As String, ByVal monthKey As String) As Double
    If 数值项目月 Is Nothing Or projectRow < 1 Or Len(label) = 0 Or Len(monthKey) <> 7 Then Exit Function
    项目月数 = 字典数(数值项目月, CStr(projectRow) & "|" & label & "|" & monthKey)
End Function

' 分厂上部按配置的块来写。集团块加后面各部门同名类别。部门块按本块部门名汇总数据区。
' 数据从正式表头下一行算到最后一套，只有这段行号会变。
Private Function 写分厂上部(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim totalCol As Long
    Dim remarkCol As Long
    Dim monthFirst As Long
    Dim monthLast As Long
    Dim lastCol As Long
    Dim dataFirst As Long
    Dim dataLast As Long
    Dim c As Long
    Dim i As Long
    Dim d As Long
    Dim gCount As Long
    Dim dCount As Long
    Dim nCount As Long
    Dim rowNum As Long
    Dim blockStart As Long
    Dim deptFirst As Long
    Dim deptLast As Long
    Dim lastBlock As Long
    Dim groups As Collection
    Dim depts As Collection
    Dim deptNames As Collection
    Dim catLetter As String
    Dim deptLetter As String
    Dim colLetter As String
    Dim formula As String
    Dim label As String
    Dim own As Collection

    headerRow = 找到表头(ws)
    If headerRow <= 1 And 配置表头行 > 1 Then headerRow = 配置表头行
    If headerRow <= 1 Then Exit Function
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    deptCol = 找到列(ws, headerRow, "部门")
    totalCol = 找到列(ws, headerRow, "Total")
    remarkCol = 找到列(ws, headerRow, "备注")
    If catCol = 0 Or deptCol = 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    monthFirst = 0
    monthLast = 0
    For c = catCol + 1 To lastCol
        If 是月列(ws, headerRow, c) Then
            If monthFirst = 0 Then monthFirst = c
            monthLast = c
        End If
    Next c
    dataFirst = headerRow + 1
    If 配置数据起 > dataFirst Then dataFirst = 配置数据起
    ' 先把夹在套中间的返修挪到表底，再定起止行。上部月/周公式都用这一对。
    If 是分厂表(ws) Or 是集团汇总表(ws.Name) Then
        返修行挪到底 ws, catCol, deptCol, dataFirst
    End If
    分厂数据起止 ws, headerRow, catCol, deptCol, dataFirst, dataLast
    If dataLast < dataFirst Then dataLast = dataFirst
    Set groups = 上部类别表(配置上部集团类, 1)
    Set depts = 上部类别表(配置上部部门类, 2)
    Set deptNames = 上部类别表(配置上部部门, 3)
    gCount = groups.Count
    dCount = depts.Count
    nCount = deptNames.Count
    If gCount < 1 Or dCount < 1 Or nCount < 1 Then Exit Function
    deptFirst = 2 + gCount
    rowNum = deptFirst
    For d = 0 To nCount - 1
        Set own = 部门自己的类别(d, depts)
        If own.Count < 1 Then Exit Function
        rowNum = rowNum + own.Count
    Next d
    deptLast = rowNum - 1
    lastBlock = deptLast
    If lastBlock >= headerRow - 1 Then Exit Function
    catLetter = 列字母(catCol)
    deptLetter = 列字母(deptCol)
    For i = 0 To gCount - 1
        rowNum = 2 + i
        label = 第几个(groups, i)
        ws.Cells(rowNum, catCol).Value = label
        If i = 0 Then ws.Cells(rowNum, deptCol).Value = "集团"
        写上部一行 ws, headerRow, rowNum, catCol, lastCol, totalCol, remarkCol, monthFirst, monthLast, _
            catLetter, deptLetter, deptFirst, deptLast, rowNum, False
    Next i
    排上部样式 ws, 2, 1 + gCount, deptCol, catCol, lastCol, totalCol, remarkCol, headerRow, "集团"
    rowNum = deptFirst
    For d = 0 To nCount - 1
        Set own = 部门自己的类别(d, depts)
        blockStart = rowNum
        For i = 1 To own.Count
            label = CStr(own(i))
            ws.Cells(rowNum, catCol).Value = label
            If i = 1 Then ws.Cells(rowNum, deptCol).Value = 第几个(deptNames, d)
            写上部一行 ws, headerRow, rowNum, catCol, lastCol, totalCol, remarkCol, monthFirst, monthLast, _
                catLetter, deptLetter, dataFirst, dataLast, blockStart, True
            rowNum = rowNum + 1
        Next i
        排上部样式 ws, blockStart, rowNum - 1, deptCol, catCol, lastCol, totalCol, remarkCol, headerRow, 第几个(deptNames, d)
    Next d
    清上部残留 ws, headerRow, deptLast, catCol, lastCol, totalCol, remarkCol
    清空隔行 ws, headerRow - 2, deptLast, lastCol
    抄上部表头 ws, headerRow, lastCol
    写分厂上部 = 1
End Function

' 第 1 行是表头副本，正式表头在更下面。清掉缓存再找，避免认成第 1 行后把上部 Total 也刷掉。
Private Function 数据区表头(ByVal ws As Worksheet) As Long
    Dim pack As Object
    If ws Is Nothing Then Exit Function
    Set pack = 表包(ws)
    On Error Resume Next
    If pack.Exists("HR") Then pack.Remove "HR"
    If pack.Exists("H") Then pack.Remove "H"
    If pack.Exists("HC") Then pack.Remove "HC"
    On Error GoTo 0
    数据区表头 = 找到表头(ws)
End Function

' 第 5 条的最后一步。返修写完后再做，避免中途插行把合并拆开。
' 分厂和集团汇总：先在空白列按这一套的行数合并、设好样式，再格式刷到信息区。不改公式。
Private Sub 收尾刷信息区()
    Dim ws As Worksheet
    Dim alerts As Boolean
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Or 是集团汇总表(ws.Name) Then 一张表信息刷成一块 ws
    Next ws
    Application.DisplayAlerts = alerts
End Sub

Private Sub 一张表信息刷成一块(ByVal ws As Worksheet)
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim lastRow As Long
    Dim scanEnd As Long
    Dim dataStart As Long
    Dim r As Long
    Dim i As Long
    Dim n As Long
    Dim r1 As Long
    Dim r2 As Long
    Dim yieldCol As Long
    Dim c As Long
    Dim text As String
    Dim title As String
    Dim starts() As Long
    If ws Is Nothing Then Exit Sub
    If 配置数据起 < 2 Or 配置表头行 < 4 Then 定上部行号
    header = 配置表头行
    catCol = 找到列(ws, header, "类别")
    If catCol = 0 Then catCol = 找到列(ws, header, "业务分类")
    If catCol <= 1 Then
        header = 数据区表头(ws)
        If header < 1 Then Exit Sub
        catCol = 找到列(ws, header, "类别")
        If catCol = 0 Then catCol = 找到列(ws, header, "业务分类")
        If catCol <= 1 Then Exit Sub
    End If
    ' 首行是正式表头下一行里的第一套「销售预测」，不从第 1 行或上部 Total 起。
    ' 尾行停在返修标记的前一行。返修两行的类别也是瓶颈、模块产出，不能并进上一套。
    deptCol = 找到列(ws, header, "部门")
    dataStart = 配置数据起
    If dataStart <= header Then dataStart = header + 1
    scanEnd = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If deptCol > 0 Then
        r = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
        If r > scanEnd Then scanEnd = r
    End If
    r = ws.Cells(ws.Rows.Count, 8).End(xlUp).Row
    If r > scanEnd Then scanEnd = r
    If scanEnd < dataStart Then
        补上部横跨 ws, header
        Exit Sub
    End If
    lastRow = scanEnd
    For r = dataStart To scanEnd
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Or 行含返修标记(ws, r, catCol, deptCol) Then
            lastRow = r - 1
            解开区域合并 ws, r, scanEnd, 1, catCol - 1
            Exit For
        End If
    Next r
    If lastRow < dataStart Then
        补上部横跨 ws, header
        Exit Sub
    End If
    n = 0
    For r = dataStart To lastRow
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Then Exit For
        If 行含返修标记(ws, r, catCol, deptCol) Then Exit For
        If 是销售起(text) Then
            n = n + 1
            ReDim Preserve starts(1 To n)
            starts(n) = r
        End If
    Next r
    If n < 1 Then
        补上部横跨 ws, header
        Exit Sub
    End If
    yieldCol = 0
    For c = 1 To catCol - 1
        title = 表头文本(ws, header, c)
        If title = "Total良率" Then yieldCol = c
    Next c
    For i = 1 To n
        r1 = starts(i)
        r2 = 0
        If i < n Then
            r2 = starts(i + 1) - 1
        Else
            r2 = lastRow
            For r = r1 + 1 To lastRow
                text = 格子文字(ws.Cells(r, catCol))
                If 是停词(text) Then
                    r2 = r - 1
                    Exit For
                End If
            Next r
        End If
        If r2 >= r1 Then 假合并一段 ws, r1, r2, catCol, yieldCol
    Next i
    补上部横跨 ws, header
End Sub

' 「Total-表名」横跨信息列是上部这块直接合并，不是信息区的格式刷。
' 信息区刷完后补一次，避免起始行偏高时把这块合并盖掉。
' 上部真 Merge 入口（与数据区假合并分开）。upperEnd 可传 0=现场重算。
Private Sub 补上部横跨(ByVal ws As Worksheet, ByVal header As Long, Optional ByVal upperEnd As Long = 0)
    Dim deptCol As Long
    Dim catCol As Long
    Dim r As Long
    Dim r1 As Long
    Dim lastContent As Long
    Dim text As String
    Dim alerts As Boolean
    If ws Is Nothing Then Exit Sub
    If header < 4 Then Exit Sub
    catCol = 找到列(ws, header, "类别")
    If catCol = 0 Then catCol = 找到列(ws, header, "业务分类")
    deptCol = 找到列(ws, header, "部门")
    If deptCol < 1 Or catCol <= deptCol + 1 Then Exit Sub
    lastContent = upperEnd
    If lastContent < 2 Then lastContent = 上部内容末行(ws, header, catCol)
    If lastContent < 2 Then Exit Sub
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    r1 = 0
    For r = 2 To lastContent
        text = Trim$(CStr(ws.Cells(r, deptCol).Value2))
        If Len(text) > 0 Then
            If r1 > 0 And r - 1 >= r1 Then 上部一块横跨 ws, r1, r - 1, deptCol, catCol
            r1 = r
        End If
    Next r
    If r1 > 0 And lastContent >= r1 Then 上部一块横跨 ws, r1, lastContent, deptCol, catCol
    Application.DisplayAlerts = alerts
End Sub

Private Sub 上部一块横跨(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal deptCol As Long, ByVal catCol As Long)
    Dim c As Long
    On Error Resume Next
    For c = deptCol To catCol - 1
        ws.Range(ws.Cells(r1, c), ws.Cells(r2, c)).UnMerge
    Next c
    ws.Range(ws.Cells(r1, deptCol), ws.Cells(r2, deptCol)).Merge
    ws.Range(ws.Cells(r1, deptCol), ws.Cells(r2, deptCol)).WrapText = False
    ws.Cells(r1, deptCol + 1).Value = "Total-" & ws.Name
    ws.Cells(r1, deptCol + 1).Font.Bold = True
    ws.Cells(r1, deptCol + 1).HorizontalAlignment = xlCenter
    ws.Cells(r1, deptCol + 1).WrapText = False
    ws.Range(ws.Cells(r1, deptCol + 1), ws.Cells(r2, catCol - 1)).Merge
    ws.Range(ws.Cells(r1, deptCol + 1), ws.Cells(r2, catCol - 1)).WrapText = False
    ws.Range(ws.Cells(r1, deptCol + 1), ws.Cells(r2, catCol - 1)).HorizontalAlignment = xlCenter
    On Error GoTo 0
End Sub

' 数据区项目信息：先在空白列按这一套的行数合并并设好样式，再格式刷回来。不改公式。
Private Sub 数据信息按套刷(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long, _
    ByVal dataFirst As Long, ByVal dataLast As Long)
    Dim yieldCol As Long
    Dim c As Long
    Dim span As Long
    Dim r As Long
    Dim rEnd As Long
    Dim title As String
    If ws Is Nothing Or dataLast <= dataFirst Or catCol <= 1 Then Exit Sub
    yieldCol = 0
    For c = 1 To catCol - 1
        title = 表头文本(ws, headerRow, c)
        If title = "Total良率" Then yieldCol = c
    Next c
    span = 套跨度(ws)
    If span < 2 Then Exit Sub
    r = dataFirst
    Do While r <= dataLast
        rEnd = r + span - 1
        If rEnd > dataLast Then Exit Do
        假合并一段 ws, r, rEnd, catCol, yieldCol
        r = rEnd + 1
    Loop
End Sub

' 第 1 行是上部的表头副本。年月、周和其余列表头都跟正式表头同一行字。
Private Sub 抄上部表头(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long)
    Dim c As Long
    If headerRow <= 1 Or lastCol < 1 Then Exit Sub
    For c = 1 To lastCol
        抄显示格式 ws.Cells(headerRow, c), ws.Cells(1, c)
        ws.Cells(1, c).NumberFormat = "@"
        ws.Cells(1, c).Value = 合并格文字(ws.Cells(headerRow, c))
    Next c
    ws.Rows(1).RowHeight = 28
End Sub

Private Sub 清上部残留(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal deptLast As Long, _
    ByVal catCol As Long, ByVal lastCol As Long, ByVal totalCol As Long, ByVal remarkCol As Long)
    Dim r As Long
    Dim c As Long
    Dim label As String
    If deptLast < 1 Then Exit Sub
    For r = deptLast + 1 To headerRow - 2
        label = Trim$(CStr(ws.Cells(r, catCol).Text))
        If Len(label) = 0 Then GoTo NextRemain
        If Not 是上部类别名(label) Then GoTo NextRemain
        ws.Cells(r, catCol).ClearContents
        For c = catCol + 1 To lastCol
            If c = remarkCol Then GoTo NextRemainCol
            If c = totalCol Or 是月列(ws, headerRow, c) Or 是周列(ws, headerRow, c) Then
                ws.Cells(r, c).ClearContents
            End If
NextRemainCol:
        Next c
NextRemain:
    Next r
End Sub

Private Sub 清空隔行(ByVal ws As Worksheet, ByVal blankRow As Long, ByVal deptLast As Long, ByVal lastCol As Long)
    Dim c As Long
    If blankRow <= deptLast Or blankRow < 2 Or lastCol < 1 Then Exit Sub
    For c = 1 To lastCol
        ws.Cells(blankRow, c).ClearContents
    Next c
End Sub

Private Sub 排上部样式(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal deptCol As Long, ByVal catCol As Long, ByVal lastCol As Long, _
    ByVal totalCol As Long, ByVal remarkCol As Long, ByVal headerRow As Long, _
    ByVal deptName As String)
    Dim r As Long
    Dim c As Long
    Dim label As String
    Dim accent As Boolean
    Dim totalText As String
    Dim alerts As Boolean
    If r2 < r1 Or r1 < 2 Or deptCol < 1 Or catCol < 1 Then Exit Sub
    On Error Resume Next
    ws.Range(ws.Cells(r1, deptCol), ws.Cells(r2, catCol)).UnMerge
    On Error GoTo 0
    totalText = "Total-" & ws.Name
    For r = r1 To r2
        ws.Rows(r).RowHeight = 18
        label = Trim$(CStr(ws.Cells(r, catCol).Text))
        accent = 上部要强调(label)
        For c = deptCol To lastCol
            If c = remarkCol Then GoTo NextStyleCol
            With ws.Cells(r, c)
                .Font.Name = "微软雅黑"
                .Font.Size = 10
                .Font.Bold = False
                .VerticalAlignment = xlCenter
                .Borders.LineStyle = xlContinuous
                .Borders.Weight = xlThin
                .Borders.Color = RGB(0, 0, 0)
                If c = deptCol Or (c > deptCol And c < catCol) Then
                    .WrapText = False
                    .HorizontalAlignment = xlCenter
                    .Interior.Pattern = xlSolid
                    .Interior.Color = RGB(255, 255, 255)
                ElseIf c = catCol Then
                    .Font.Bold = True
                    .HorizontalAlignment = xlLeft
                    .Interior.Pattern = xlSolid
                    If accent Then
                        .Interior.Color = RGB(255, 250, 245)
                    Else
                        .Interior.Color = RGB(255, 255, 255)
                    End If
                ElseIf c = totalCol Or 是月列(ws, headerRow, c) Or 是周列(ws, headerRow, c) Then
                    .HorizontalAlignment = xlRight
                    .NumberFormat = "#,##0;-#,##0;""-"""
                    .Interior.Pattern = xlSolid
                    If accent Then
                        .Interior.Color = RGB(255, 250, 245)
                    Else
                        .Interior.Color = RGB(255, 255, 255)
                    End If
                End If
            End With
NextStyleCol:
        Next c
    Next r
    ws.Cells(r1, deptCol).Value = deptName
    ws.Cells(r1, deptCol).Font.Bold = True
    If catCol > deptCol + 1 Then
        ws.Cells(r1, deptCol + 1).Value = totalText
        ws.Cells(r1, deptCol + 1).Font.Bold = True
        ws.Cells(r1, deptCol + 1).HorizontalAlignment = xlCenter
    End If
    If r2 > r1 Then
        alerts = Application.DisplayAlerts
        On Error Resume Next
        Application.DisplayAlerts = False
        For c = deptCol To catCol - 1
            ws.Range(ws.Cells(r1, c), ws.Cells(r2, c)).UnMerge
        Next c
        ws.Range(ws.Cells(r1, deptCol), ws.Cells(r2, deptCol)).Merge
        If catCol > deptCol + 1 Then
            ws.Range(ws.Cells(r1, deptCol + 1), ws.Cells(r2, catCol - 1)).Merge
            ws.Range(ws.Cells(r1, deptCol + 1), ws.Cells(r2, catCol - 1)).WrapText = False
        End If
        ws.Range(ws.Cells(r1, deptCol), ws.Cells(r2, deptCol)).WrapText = False
        Application.DisplayAlerts = alerts
        On Error GoTo 0
    End If
End Sub

Private Function 上部要强调(ByVal label As String) As Boolean
    上部要强调 = (label = "投产-光学差异" Or label = "模块投入" Or label = "模块-产能" _
        Or label = "投产-模块差异" Or label = "模块产出")
End Function

Private Function 是上部类别名(ByVal label As String) As Boolean
    Dim catalog As Collection
    Dim item As Variant
    Set catalog = 上部类别表(Nothing, 2)
    For Each item In catalog
        If CStr(item) = label Then
            是上部类别名 = True
            Exit Function
        End If
    Next item
End Function

Private Function 部门自己的类别(ByVal deptIndex As Long, ByVal common As Collection) As Collection
    Dim result As New Collection
    Dim item As Variant
    Dim bits() As String
    Dim text As String
    Dim line As String
    Set 部门自己的类别 = result
    If Not 配置上部各自 Is Nothing Then
        For Each item In 配置上部各自
            line = CStr(item)
            bits = Split(line, "|")
            If UBound(bits) >= 1 Then
                If IsNumeric(bits(0)) Then
                    If CLng(bits(0)) = deptIndex Then
                        text = Mid$(line, InStr(line, "|") + 1)
                        If Len(text) > 0 Then result.Add text
                    End If
                End If
            End If
        Next item
    End If
    If result.Count > 0 Then Exit Function
    If common Is Nothing Then Exit Function
    For Each item In common
        result.Add CStr(item)
    Next item
End Function

Private Function 上部各自行数(ByVal nDept As Long, ByVal eachRows As Long) As Long
    Dim i As Long
    Dim total As Long
    Dim own As Collection
    If nDept < 1 Then Exit Function
    If 配置上部各自 Is Nothing Or 配置上部各自.Count = 0 Then
        上部各自行数 = nDept * eachRows
        Exit Function
    End If
    For i = 0 To nDept - 1
        Set own = 部门自己的类别(i, Nothing)
        If own.Count < 1 Then
            total = total + eachRows
        Else
            total = total + own.Count
        End If
    Next i
    上部各自行数 = total
End Function

Private Function 上部类别表(ByVal names As Collection, ByVal kind As Long) As Collection
    Dim result As New Collection
    Dim item As Variant
    Set 上部类别表 = result
    If Not names Is Nothing Then
        For Each item In names
            If Len(Trim$(CStr(item))) > 0 Then result.Add CStr(item)
        Next item
    End If
    If result.Count > 0 Then Exit Function
    If kind = 1 Then
        result.Add "销售预测"
        result.Add "PMC回复出货"
        result.Add "投产计划-DP"
        result.Add "瓶颈投产-物料"
        result.Add "瓶颈投产-产能"
        result.Add "模块产出"
    ElseIf kind = 3 Then
        result.Add "量产"
        result.Add "RD"
        result.Add "智禾"
    Else
        result.Add "销售预测"
        result.Add "PMC回复出货"
        result.Add "投产计划-DP"
        result.Add "瓶颈投产-物料"
        result.Add "瓶颈投产-产能"
        result.Add "投产-光学差异"
        result.Add "模块投入"
        result.Add "模块-产能"
        result.Add "投产-模块差异"
        result.Add "模块产出"
    End If
End Function

Private Sub 写上部一行(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal rowNum As Long, _
    ByVal catCol As Long, ByVal lastCol As Long, ByVal totalCol As Long, ByVal remarkCol As Long, _
    ByVal monthFirst As Long, ByVal monthLast As Long, _
    ByVal catLetter As String, ByVal deptLetter As String, _
    ByVal firstRow As Long, ByVal lastRow As Long, ByVal deptAnchor As Long, _
    ByVal matchDept As Boolean)
    Dim c As Long
    Dim colLetter As String
    Dim formula As String
    Dim catRange As String
    Dim valRange As String
    For c = catCol + 1 To lastCol
        If c = remarkCol Then GoTo NextCol
        If c <> totalCol Then
            If Not 是月列(ws, headerRow, c) And Not 是周列(ws, headerRow, c) Then GoTo NextCol
        End If
        If c = totalCol Then
            If monthFirst > 0 And monthLast >= monthFirst Then
                写入公式 ws.Cells(rowNum, c), "SUM(" & 列字母(monthFirst) & rowNum & ":" & 列字母(monthLast) & rowNum & ")", False
            End If
            GoTo NextCol
        End If
        colLetter = 列字母(c)
        If matchDept Then
            formula = 部门合计公式(colLetter, catLetter, deptLetter, rowNum, deptAnchor, firstRow, lastRow)
            写入上部数组 ws.Cells(rowNum, c), formula
        Else
            If lastRow < firstRow Or firstRow < 1 Then
                formula = "SUM(0)"
            Else
                catRange = catLetter & firstRow & ":" & catLetter & lastRow
                valRange = colLetter & firstRow & ":" & colLetter & lastRow
                formula = "SUMIF(" & catRange & "," & catLetter & rowNum & "," & valRange & ")"
            End If
            写入公式 ws.Cells(rowNum, c), formula, False
        End If
NextCol:
    Next c
End Sub

Private Sub 写入上部数组(ByVal cell As Range, ByVal body As String)
    On Error Resume Next
    If cell.MergeCells Then
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then Exit Sub
    End If
    Err.Clear
    cell.FormulaArray = "=" & body
    If Err.Number = 0 Then Exit Sub
    Err.Clear
    cell.Formula2 = "=" & body
    If Err.Number = 0 Then Exit Sub
    Err.Clear
    cell.Formula = "=" & body
End Sub

' 月格和 Total 本应是公式。公式版的周格也本应是公式。
' 现在却是纯数值的，铺红底。数据版周格、分厂「瓶颈投产-物料」的周格不标。
' PMC回复出货在项目表和分厂数据区应是数，0 也算对；这里出现公式才标红。上部 Total 和集团汇总的 PMC 仍应是公式。
' 已经是瓶颈超限浅红的格子保持浅红。再跑一次时，改回该有内容的格子去掉这块红底。以前标过的黄底也去掉。
' 最后把所有表里公式含 #REF! 的格子也铺红底。
Public Sub 校验公式数值实现(Optional ByVal 占位 As Byte)
    If Not 宏是最新("校验公式数值实现") Then Exit Sub
    Dim ws As Worksheet
    Dim n As Long
    Dim oldCalc As XlCalculation

    If Not 读取配置(True) Then Exit Sub
    准备快查
    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.Calculation = xlCalculationManual
    开始进度 "校验公式数值实现", 本工作簿.Worksheets.Count
    For Each ws In 本工作簿.Worksheets
        If 要校验公式数值(ws) Then
            进度一步 "正在校验 " & ws.Name
            n = n + 校验一张公式数值(ws)
        End If
    Next ws
    For Each ws In 本工作簿.Worksheets
        If 是五百零一表(ws) Then GoTo NextRef
        n = n + 标出引用错误(ws)
NextRef:
    Next ws
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    If n = 0 Then
        弹出 "没有发现要标红的格子。", vbInformation, "校验公式数值实现"
    Else
        弹出 "已标出 " & n & " 个格子。" & vbCrLf & _
            "本应是公式却是数值的，以及分厂月格公式和应有公式不一致的，都是红底。" & vbCrLf & _
            "公式里含有 #REF! 的，也是红底。", vbInformation, "校验公式数值实现"
    End If
    Exit Sub
Clean:
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    弹出 "校验公式数值实现失败：" & Err.Description, vbExclamation, "校验公式数值实现"
End Sub

' 只去掉校验涂上的红底，以及以前校验涂过的黄底。瓶颈浅红、暖底、其它填色不动。
Public Sub 去掉校验底色实现(Optional ByVal 占位 As Byte)
    If Not 宏是最新("去掉校验底色实现") Then Exit Sub
    Dim ws As Worksheet
    Dim n As Long
    Dim oldCalc As XlCalculation
    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    开始进度 "去掉校验底色实现", 本工作簿.Worksheets.Count
    For Each ws In 本工作簿.Worksheets
        If 是五百零一表(ws) Then GoTo NextClear
        进度一步 "正在去掉底色 " & ws.Name
        n = n + 清一张校验底色(ws)
NextClear:
    Next ws
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    弹出 "已去掉 " & n & " 个校验底色。其它底色还在。", vbInformation, "去掉校验底色实现"
    Exit Sub
Clean:
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    弹出 "去掉校验底色实现失败：" & Err.Description, vbExclamation, "去掉校验底色实现"
End Sub

' 读本簿项目表套首行的项目信息，记到页面「一、项目信息区」这个人名下的新一版，并标成当前。
' 「RD/智禾 PC」只有一个人时直接同步。多于一个人时，用和提交手改一样的序号框问传到谁。
Public Sub 同步项目信息实现(Optional ByVal 占位 As Byte)
    If Not 宏是最新("同步项目信息实现") Then Exit Sub
    Dim names As Collection
    Dim userName As String
    Dim folder As String
    Dim copyPath As String
    Dim answer As String
    Dim msg As String

    Set names = 项目表上的人("同步项目信息实现")
    If names Is Nothing Or names.Count = 0 Then Exit Sub
    If names.Count = 1 Then
        userName = CStr(names(1))
    Else
        userName = 问上传给谁(names, "同步项目信息实现", _
            "项目表里有多个「RD/智禾 PC」。输入序号，这一版项目信息同步到这个人的项目信息区。")
        If Len(userName) = 0 Then
            弹出 "已取消，没有同步到项目信息区。", vbInformation, "同步项目信息实现"
            Exit Sub
        End If
    End If
    folder = Environ$("TEMP")
    If Len(folder) = 0 Then folder = Environ$("TMP")
    copyPath = folder & "\mps-suite-" & Format$(Now, "yyyymmddhhnnss") & ".xlsm"
    On Error GoTo Clean
    开始进度 "同步项目信息实现", 2
    Application.DisplayAlerts = False
    进度说 "正在另存副本"
    本工作簿.SaveCopyAs copyPath
    Application.DisplayAlerts = True
    进度一步 "正在同步到项目信息区"
    answer = 上传项目信息(copyPath, userName)
    On Error Resume Next
    Kill copyPath
    copyPath = ""
    On Error GoTo Clean
    msg = 抽出Json消息(answer)
    If Len(msg) = 0 Then msg = answer
    结束进度
    If 是成功返回(answer) Then
        弹出 msg & vbCrLf & "用户「" & userName & "」。", vbInformation, "同步项目信息实现"
    Else
        弹出 "同步失败：" & msg, vbExclamation, "同步项目信息实现"
    End If
    Exit Sub
Clean:
    结束进度
    Application.DisplayAlerts = True
    On Error Resume Next
    If Len(copyPath) > 0 Then Kill copyPath
    On Error GoTo 0
    弹出 "同步项目信息实现失败：" & Err.Description, vbExclamation, "同步项目信息实现"
End Sub

' 按生成时的列宽、字体、边框和项目信息样式，刷项目表、厂别表和集团汇总。
' 顺序：空白区统一基底 → 表头（含底色）→ 分厂/集团上部信息区 → 数据区内容 → 项目信息列整块拆开并补空行 → 各表按套假合并。
' 已有内容不改；空着的下行补公式。返修区不动。⑤已不再收尾调用；要整理时直接跑⑩。
Public Sub 样式格式刷(Optional ByVal 占位 As Byte)
    If 状态让出中 Then Exit Sub
    If Not 宏是最新("样式格式刷") Then Exit Sub
    Dim seen As Object
    Dim lines As String
    Dim nTodo As Long
    Dim oldCalc As XlCalculation
    Dim tAll As Single
    Dim tTail As Single
    Dim secTail As Single
    Dim secAll As Single

    If Not 读取配置(True) Then Exit Sub
    本次月版本 = ""
    If Not 确保月版本("样式格式刷") Then Exit Sub
    准备快查
    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    Set seen = 要统一格式的表()
    nTodo = seen.Count
    If nTodo < 1 Then
        还原计算方式 oldCalc
        Application.DisplayAlerts = True
        Application.EnableEvents = True
        Application.ScreenUpdating = True
        弹出 "没有可统一格式的项目表、厂别表或集团汇总。", vbInformation, "样式格式刷"
        Exit Sub
    End If
    开始进度 "样式格式刷", nTodo
    tAll = Timer
    lines = 执行批量统一格式(True)
    结束进度
    Application.CutCopyMode = False
    tTail = Timer
    还原计算方式 oldCalc
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    secTail = 格式耗时秒(tTail)
    secAll = 格式耗时秒(tAll)
    If secTail >= 0.05 Then
        lines = lines & vbCrLf & "收尾重算/刷新=" & Format$(secTail, "0.0") & "s；整段墙钟=" & Format$(secAll, "0.0") & "s（含收尾，不含弹窗等待）。"
    Else
        lines = lines & vbCrLf & "整段墙钟=" & Format$(secAll, "0.0") & "s（不含弹窗等待）。"
    End If
    弹出 lines, vbInformation, "样式格式刷"
    Exit Sub
Clean:
    结束进度
    Application.CutCopyMode = False
    还原计算方式 oldCalc
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    弹出 "样式格式刷失败：" & Err.Description, vbExclamation, "样式格式刷"
End Sub

' 旧名字。这个参数不使用，宏列表里不显示。
Public Sub 批量统一格式(Optional ByVal 占位 As Byte)
    样式格式刷
End Sub

' 项目表 + 配置厂别 + 集团汇总。调用方已读配置。
Private Function 要统一格式的表() As Object
    Dim seen As Object
    Dim ws As Worksheet
    Dim name As Variant
    Set seen = CreateObject("Scripting.Dictionary")
    Set 要统一格式的表 = seen
    If Not 配置项目表 Is Nothing Then
        For Each name In 配置项目表
            Set ws = Nothing
            On Error Resume Next
            Set ws = 本工作簿.Worksheets(CStr(name))
            On Error GoTo 0
            If Not ws Is Nothing Then
                If Not seen.Exists(ws.Name) Then seen.Add ws.Name, 1
            End If
        Next name
    End If
    If Not 配置厂别 Is Nothing Then
        For Each name In 配置厂别
            Set ws = Nothing
            On Error Resume Next
            Set ws = 本工作簿.Worksheets(CStr(name))
            On Error GoTo 0
            If Not ws Is Nothing Then
                If Not seen.Exists(ws.Name) Then seen.Add ws.Name, 1
            End If
        Next name
    End If
    If Len(集团表名) > 0 Then
        Set ws = Nothing
        On Error Resume Next
        Set ws = 本工作簿.Worksheets(集团表名)
        On Error GoTo 0
        If Not ws Is Nothing Then
            If Not seen.Exists(ws.Name) Then seen.Add ws.Name, 1
        End If
    End If
End Function

' ⑤跳过⑩统一格式时：刷「集团汇总」数据区内容格式 + 数字格式 + 项目信息列整块一次刷。
' 不动分厂、「项目」、上部 Total；不改数/公式。⑩另走检查补空行再按套假合并，不走这里的整块刷。
Private Function ⑤刷集团汇总数据区样式(ByVal ws As Worksheet) As String
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim lastCol As Long
    Dim r As Long
    Dim n As Long
    Dim starts() As Long
    Dim ends() As Long
    Dim wasProtected As Boolean
    Dim tAll As Single
    Dim t0 As Single
    Dim secData As Single
    Dim secFake As Single
    Dim secNum As Single
    Dim fakeMsg As String
    If ws Is Nothing Then
        ⑤刷集团汇总数据区样式 = "没有集团汇总，跳过数据区样式。"
        Exit Function
    End If
    If Not 是集团汇总表(ws.Name) Then
        ⑤刷集团汇总数据区样式 = "不是集团汇总，跳过。"
        Exit Function
    End If
    header = 找到表头(ws)
    If header < 1 Then
        ⑤刷集团汇总数据区样式 = "集团汇总格式不符，跳过数据区样式。"
        Exit Function
    End If
    catCol = 表上类别列(ws, header)
    If catCol < 1 Then
        ⑤刷集团汇总数据区样式 = "集团汇总无类别列，跳过数据区样式。"
        Exit Function
    End If
    deptCol = 找到列(ws, header, "部门")
    lastCol = 有限末列(ws, header)
    If lastCol < catCol Then lastCol = catCol
    dataStart = header + 1
    If 配置数据起 > dataStart Then dataStart = 配置数据起
    lastR = 有限向上末行(ws, catCol, dataStart)
    If lastR > dataStart + 扫描行上限 Then lastR = dataStart + 扫描行上限
    If lastR >= dataStart Then
        For r = dataStart To lastR
            If 行含返修标记(ws, r, catCol, deptCol) _
                Or 是排序停行(格子文字(ws.Cells(r, catCol))) _
                Or 是排序停行(格子文字(ws.Cells(r, deptCol))) Then
                lastR = r - 1
                Exit For
            End If
        Next r
    End If
    If lastR < dataStart Then
        ⑤刷集团汇总数据区样式 = "集团汇总无数据套，跳过数据区样式。"
        Exit Function
    End If
    n = 收集数据套起止(ws, dataStart, lastR, catCol, starts, ends)
    If n < 1 Then
        ⑤刷集团汇总数据区样式 = "集团汇总未认出套，跳过数据区样式。"
        Exit Function
    End If
    wasProtected = ws.ProtectContents
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    On Error GoTo 集团数据区失败
    准备项目样式 本工作簿
    准备边框样式 本工作簿
    tAll = Timer
    t0 = Timer
    进度说 "集团汇总 · 数据区格式 " & n & "套…"
    ws.Rows(CStr(dataStart) & ":" & CStr(lastR)).RowHeight = 18
    刷数据区内容格式 ws, header, catCol, lastCol, starts, ends, n
    secData = 格式耗时秒(t0)
    t0 = Timer
    进度说 "集团汇总 · 数字格式…"
    刷表数字格式 ws, header, catCol, dataStart, lastR, lastCol, False
    secNum = 格式耗时秒(t0)
    t0 = Timer
    进度说 "集团汇总 · 项目信息列整块刷…"
    fakeMsg = 集团汇总信息列整块刷(ws, header, catCol, dataStart, lastR)
    secFake = 格式耗时秒(t0)
    Application.CutCopyMode = False
    ⑤刷集团汇总数据区样式 = "集团汇总数据区样式（" & n & "套｜共" & Format$(格式耗时秒(tAll), "0.0") & "s：" _
        & "数据区=" & Format$(secData, "0.0") & "s 数字格式=" & Format$(secNum, "0.0") _
        & "s 信息列=" & Format$(secFake, "0.0") & "s/" & fakeMsg & "）。"
    GoTo 集团数据区收尾
集团数据区失败:
    ⑤刷集团汇总数据区样式 = "集团汇总数据区样式失败：" & Err.Description
    Err.Clear
集团数据区收尾:
    Application.CutCopyMode = False
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
        On Error GoTo 0
    End If
End Function

' 分厂 + 集团汇总的上部 Total 样式（排格式、信息列、Total-表名横跨、两行空白清空）。
' ⑤生成汇总收尾不再调用（写上部时已排样式）；保留过程供必要时手动/其它入口。
' ⑩统一格式仍跳过上部重刷，避免重复耗时。
Private Sub ⑤刷上部与集团汇总样式()
    Dim ws As Worksheet
    Dim name As Variant
    If Not 配置厂别 Is Nothing Then
        For Each name In 配置厂别
            Set ws = Nothing
            On Error Resume Next
            Set ws = 本工作簿.Worksheets(CStr(name))
            On Error GoTo 0
            If Not ws Is Nothing Then 刷一张表上部样式 ws
        Next name
    End If
    If Len(集团表名) > 0 Then
        Set ws = Nothing
        On Error Resume Next
        Set ws = 本工作簿.Worksheets(集团表名)
        On Error GoTo 0
        If Not ws Is Nothing Then 刷一张表上部样式 ws
    End If
    Application.CutCopyMode = False
End Sub

' 一张分厂/集团：上部 N+1 内样式 + 信息列真合并外观 + Total-表名横跨 + 中间两行空白清空。
Private Sub 刷一张表上部样式(ByVal ws As Worksheet)
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim totalCol As Long
    Dim remarkCol As Long
    Dim lastCol As Long
    Dim upperEnd As Long
    Dim wasProtected As Boolean
    If ws Is Nothing Then Exit Sub
    If Not (是分厂表(ws) Or 是集团汇总表(ws.Name)) Then Exit Sub
    header = 找到表头(ws)
    If header <= 1 And 配置表头行 > 1 Then header = 配置表头行
    If header < 5 Then Exit Sub
    catCol = 表上类别列(ws, header)
    If catCol < 1 Then Exit Sub
    deptCol = 找到列(ws, header, "部门")
    totalCol = 找到列(ws, header, "Total")
    If totalCol < 1 And Len(配置分厂合计名) > 0 Then totalCol = 找到列(ws, header, 配置分厂合计名)
    remarkCol = 找到列(ws, header, "备注")
    If remarkCol < 1 And Len(配置分厂备注名) > 0 Then remarkCol = 找到列(ws, header, 配置分厂备注名)
    lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < catCol Then lastCol = catCol
    upperEnd = 配置上部末行()
    If upperEnd < 2 Then upperEnd = 上部内容末行(ws, header, catCol)
    If header >= 5 And upperEnd > header - 4 Then upperEnd = header - 4
    If upperEnd < 2 Then Exit Sub
    wasProtected = ws.ProtectContents
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    Err.Clear
    On Error GoTo 0
    排上部格式不改字 ws, 2, upperEnd, deptCol, catCol, lastCol, totalCol, remarkCol, header
    刷上部信息区格式 ws, header, deptCol, catCol, upperEnd
    补上部横跨 ws, header, upperEnd
    清空上部到组合行空隙 ws, upperEnd, header, lastCol
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
        On Error GoTo 0
    End If
End Sub

' 与⑩同一套整理。报进度时由调用方先 开始进度。生成产销/项目增删等收尾可传 False。
Private Function 执行批量统一格式(Optional ByVal 报进度 As Boolean) As String
    Dim seen As Object
    Dim ws As Worksheet
    Dim name As Variant
    Dim lines As String
    Dim nSheet As Long
    准备项目样式 本工作簿
    准备边框样式 本工作簿
    Set seen = 要统一格式的表()
    If seen.Count < 1 Then
        执行批量统一格式 = "没有可统一格式的表。"
        Exit Function
    End If
    For Each name In seen.Keys
        Set ws = 本工作簿.Worksheets(CStr(name))
        If 报进度 Then 进度一步 "正在统一格式 " & ws.Name
        lines = lines & ws.Name & "：" & 统一一张表格式(ws) & vbCrLf
        nSheet = nSheet + 1
    Next name
    Application.CutCopyMode = False
    执行批量统一格式 = "已统一 " & nSheet & " 张表的格式。" & vbCrLf & _
        "（分项=各步骤；｜共=该表墙钟，不要把「共」再和分项加总）" & vbCrLf & vbCrLf & lines
End Function

' 一步计时：写入耗时串。t0 用本次取样时刻重置，进度 DoEvents 算进下一步，避免分项之和对不上墙钟。
Private Sub 记格式步骤(ByVal sheetName As String, ByVal stepName As String, _
    ByRef t0 As Single, ByRef 耗时串 As String)
    Dim now As Single
    Dim sec As Single
    now = Timer
    sec = now - t0
    If sec < 0 Then sec = sec + 86400!
    t0 = now
    If Len(耗时串) > 0 Then 耗时串 = 耗时串 & " "
    耗时串 = 耗时串 & stepName & "=" & Format$(sec, "0.0") & "s"
    If 进度开着 Then 进度说 sheetName & " · " & stepName & " " & Format$(sec, "0.0") & "s"
End Sub

Private Function 格式耗时秒(ByVal t0 As Single) As Single
    Dim sec As Single
    sec = Timer - t0
    If sec < 0 Then sec = sec + 86400!
    格式耗时秒 = sec
End Function

' 表头行从右找末列，超过扫描列上限则压住。
Private Function 有限末列(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim lastCol As Long
    If ws Is Nothing Or headerRow < 1 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then Exit Function
    If lastCol > 扫描列上限 Then lastCol = 扫描列上限
    有限末列 = lastCol
End Function

' 从底部 End(xlUp) 找末行；若已被表底样例撑到上限外，改从「上限行」往上找。
Private Function 有限向上末行(ByVal ws As Worksheet, ByVal col As Long, ByVal floorRow As Long) As Long
    Dim r As Long
    Dim cap As Long
    If ws Is Nothing Or col < 1 Then Exit Function
    If floorRow < 1 Then floorRow = 1
    cap = floorRow + 扫描行上限
    If cap > ws.Rows.Count Then cap = ws.Rows.Count
    r = ws.Cells(ws.Rows.Count, col).End(xlUp).Row
    If r > cap Then r = ws.Cells(cap, col).End(xlUp).Row
    If r < floorRow Then r = floorRow
    有限向上末行 = r
End Function

' 假合并旧样例写在百万行底，UsedRange 会卡住；开刷前清掉远列底部残留。
Private Sub 清旧表底样例残留(ByVal ws As Worksheet)
    Dim cols As Variant
    Dim i As Long
    Dim c As Long
    Dim r1 As Long
    Dim area As Range
    If ws Is Nothing Then Exit Sub
    r1 = ws.Rows.Count - 120
    If r1 < 1 Then Exit Sub
    cols = Array(999, 1000, 1040)
    On Error Resume Next
    For i = LBound(cols) To UBound(cols)
        c = CLng(cols(i))
        Set area = ws.Range(ws.Cells(r1, c), ws.Cells(ws.Rows.Count, c + 24))
        If Not area Is Nothing Then
            If area.MergeCells Then area.UnMerge
            area.Clear
        End If
    Next i
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 统一一张表格式(ByVal ws As Worksheet) As String
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim totalCol As Long
    Dim remarkCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim lastCol As Long
    Dim upperEnd As Long
    Dim r As Long
    Dim n As Long
    Dim wasProtected As Boolean
    Dim onProject As Boolean
    Dim doUpper As Boolean
    Dim yieldCol As Long
    Dim c As Long
    Dim starts() As Long
    Dim ends() As Long
    Dim stepName As String
    Dim t0 As Single
    Dim tAll As Single
    Dim 耗时串 As String
    Dim 结果 As String
    If ws Is Nothing Then
        统一一张表格式 = "没有表，跳过"
        Exit Function
    End If
    tAll = Timer
    t0 = Timer
    stepName = "认表"
    header = 找到表头(ws)
    If header < 1 Then
        统一一张表格式 = "格式不符，跳过"
        Exit Function
    End If
    catCol = 表上类别列(ws, header)
    If catCol < 1 Then
        统一一张表格式 = "格式不符，跳过"
        Exit Function
    End If
    deptCol = 找到列(ws, header, "部门")
    totalCol = 找到列(ws, header, "Total")
    If totalCol < 1 And Len(配置分厂合计名) > 0 Then totalCol = 找到列(ws, header, 配置分厂合计名)
    remarkCol = 找到列(ws, header, "备注")
    If remarkCol < 1 And Len(配置分厂备注名) > 0 Then remarkCol = 找到列(ws, header, 配置分厂备注名)
    lastCol = 有限末列(ws, header)
    If lastCol < catCol Then lastCol = catCol
    dataStart = header + 1
    onProject = 是项目表(ws)
    If Not onProject Then
        If 配置数据起 > dataStart Then dataStart = 配置数据起
    End If
    doUpper = (Not onProject) And header > 4 And (是分厂表(ws) Or 是集团汇总表(ws.Name))
    upperEnd = 0
    If doUpper Then
        ' 严格配置 N+1（含第1行副本的 lastTop）；禁止按残留内容突破。
        upperEnd = 配置上部末行()
        If upperEnd < 2 Then upperEnd = 上部内容末行(ws, header, catCol)
        ' 组合行=header-1；其上空行之后才是上部。旧表 1 空行时上限 header-3，新布局 2 空行时上限 header-4。
        If header >= 5 And upperEnd > header - 4 Then upperEnd = header - 4
        If upperEnd < 2 Then upperEnd = 0
    End If
    lastR = 有限向上末行(ws, catCol, dataStart)
    If lastR > dataStart + 扫描行上限 Then lastR = dataStart + 扫描行上限
    wasProtected = ws.ProtectContents
    清旧表底样例残留 ws
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    If onProject Then 拆开表对象 ws
    On Error GoTo 格式失败
    If lastR >= dataStart Then
        For r = dataStart To lastR
            If 行含返修标记(ws, r, catCol, deptCol) _
                Or 是排序停行(格子文字(ws.Cells(r, catCol))) _
                Or 是排序停行(格子文字(ws.Cells(r, deptCol))) Then
                lastR = r - 1
                Exit For
            End If
        Next r
    End If
    If lastR < dataStart Then lastR = dataStart - 1
    定列宽 ws, header, lastCol
    记格式步骤 ws.Name, "认表", t0, 耗时串
    stepName = "空白区"
    If 进度开着 Then 进度说 ws.Name & " · 空白区…"
    刷空白区基底 ws, header, dataStart, lastR, lastCol, doUpper
    记格式步骤 ws.Name, "空白区", t0, 耗时串
    stepName = "表头"
    If 进度开着 Then 进度说 ws.Name & " · 表头…"
    刷表头内容与样式 ws, header, catCol, lastCol, totalCol, remarkCol
    记格式步骤 ws.Name, "表头", t0, 耗时串
    If doUpper And upperEnd >= 2 Then
        stepName = "上部"
        If 进度开着 Then 进度说 ws.Name & " · 上部跳过…"
        ' 暂注释上部：不重写/不刷样式/不补横跨（先看 N+1 后性能）。
        ' 按配置写上部结构 ws, header, deptCol, catCol, lastCol, totalCol, remarkCol, upperEnd
        ' 排上部格式不改字 ws, 2, upperEnd, deptCol, catCol, lastCol, totalCol, remarkCol, header
        ' 刷上部信息区格式 ws, header, deptCol, catCol, upperEnd
        ' 补上部横跨 ws, header, upperEnd
        记格式步骤 ws.Name, "上部", t0, 耗时串
        stepName = "空白清理"
        If 进度开着 Then 进度说 ws.Name & " · 空白清理…"
        ' 仍做：N+1 之下到组合行之上两行空白清空（含去样式；不删不插行）。
        清空上部到组合行空隙 ws, upperEnd, header, lastCol
        记格式步骤 ws.Name, "空隙清", t0, 耗时串
    End If
    If onProject Then
        stepName = "类别厂名"
        If 进度开着 Then 进度说 ws.Name & " · 类别厂名…"
        整理项目类别厂名 ws, header, catCol, dataStart, lastR
        记格式步骤 ws.Name, "类别厂名", t0, 耗时串
    End If
    stepName = "数据区"
    If 进度开着 Then 进度说 ws.Name & " · 数据区…"
    n = 收集数据套起止(ws, dataStart, lastR, catCol, starts, ends)
    If n > 0 Then
        ws.Rows(CStr(dataStart) & ":" & CStr(lastR)).RowHeight = 18
        刷数据区内容格式 ws, header, catCol, lastCol, starts, ends, n
        ' 对齐 PercentSupport：按类别刷良率/投产厂别(比例)行；分厂也要刷。
        刷表数字格式 ws, header, catCol, dataStart, lastR, lastCol, onProject
        On Error Resume Next
        ws.Range(ws.Cells(dataStart, catCol + 1), ws.Cells(lastR, lastCol)).FormatConditions.Delete
        On Error GoTo 格式失败
        加瓶颈条件格式 ws, catCol, header, dataStart, lastR
        记格式步骤 ws.Name, "数据区", t0, 耗时串
        stepName = "补空行"
        If 进度开着 Then 进度说 ws.Name & " · 检查并补项目信息空行…"
        记格式步骤 ws.Name, "补空行(" & 检查并补套内信息(ws, header, catCol, starts, ends, n, onProject) & ")", t0, 耗时串
        stepName = "假合并"
        If 进度开着 Then 进度说 ws.Name & " · 假合并…"
        记格式步骤 ws.Name, "假合并(" & 假合并本表(ws, header, catCol, starts, ends, n, True) & ")", t0, 耗时串
    Else
        记格式步骤 ws.Name, "数据区", t0, 耗时串
    End If
    stepName = "空白清理"
    If 进度开着 Then 进度说 ws.Name & " · 区外清样式…"
    清除数据区外样式 ws, header, dataStart, lastR, lastCol, upperEnd, doUpper
    记格式步骤 ws.Name, "区外清", t0, 耗时串
    If n < 1 Then
        结果 = "已刷空白区和表头"
    Else
        结果 = "已刷 " & n & " 套"
    End If
    ' 「共」是本表墙钟，不要和分项再加总；分项之和应接近「共」。
    统一一张表格式 = 结果 & "（" & 耗时串 & "｜共" & Format$(格式耗时秒(tAll), "0.0") & "s）"
    GoTo 格式收尾
格式失败:
    统一一张表格式 = "失败：" & stepName & "：" & Err.Description & _
        IIf(Len(耗时串) > 0, "（已做：" & 耗时串 & "）", "")
    Err.Clear
格式收尾:
    Application.CutCopyMode = False
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
        On Error GoTo 0
    End If
End Function

' 上部内容下止（扫描用）。正式刷上部时以 配置上部末行为准，禁止突破。
Private Function 上部内容末行(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long) As Long
    Dim r As Long
    Dim lastContent As Long
    Dim text As String
    Dim cap As Long
    If ws Is Nothing Or header < 4 Or catCol < 1 Then Exit Function
    cap = 配置上部末行()
    If cap < 2 Then cap = header - 4
    If cap < 2 Then cap = header - 3
    lastContent = 0
    For r = 2 To cap
        text = Trim$(CStr(ws.Cells(r, catCol).Value2))
        If text = "类别" Or text = "业务分类" Or text = "部门" Then Exit For
        If Len(text) = 0 Then
            If lastContent > 0 Then Exit For
        Else
            lastContent = r
        End If
    Next r
    上部内容末行 = lastContent
End Function

' 上部末行之下 → 组合行之上：清内容+去样式（两行空白；不删不插行）。
Private Sub 清空上部到组合行空隙(ByVal ws As Worksheet, ByVal upperEnd As Long, _
    ByVal header As Long, ByVal lastCol As Long)
    Dim r1 As Long
    Dim r2 As Long
    If ws Is Nothing Or upperEnd < 1 Or header < 3 Or lastCol < 1 Then Exit Sub
    r1 = upperEnd + 1
    r2 = header - 2
    If r2 < r1 Then Exit Sub
    大片清内容去样式 ws, r1, r2, lastCol
End Sub

' 数据区外去底色/边框：数据末行以下到返修前整块一次清。
' 上部空隙已在前面「空隙清」做过，这里不再重复。不碰表头带、上部有效行、返修/对账。
Private Sub 清除数据区外样式(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal dataStart As Long, ByVal lastR As Long, ByVal lastCol As Long, _
    ByVal upperEnd As Long, ByVal doUpper As Boolean)
    Dim r1 As Long
    Dim r2 As Long
    Dim stopR As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim i As Long
    Dim n As Long
    Dim markVals As Variant
    Dim catVals As Variant
    Dim deptVals As Variant
    Dim markText As String
    Dim catText As String
    Dim deptText As String
    If ws Is Nothing Or header < 1 Or lastCol < 1 Then Exit Sub
    ' upperEnd / doUpper 保留签名；空隙已由「空隙清」处理。
    catCol = 表上类别列(ws, header)
    deptCol = 找到列(ws, header, "部门")
    r1 = lastR + 1
    If r1 < dataStart Then r1 = dataStart
    stopR = r1 + 500
    If stopR > ws.Rows.Count Then stopR = ws.Rows.Count
    If stopR < r1 Then Exit Sub
    r2 = r1 - 1
    markVals = ws.Range(ws.Cells(r1, 8), ws.Cells(stopR, 8)).Value2
    If catCol > 0 Then catVals = ws.Range(ws.Cells(r1, catCol), ws.Cells(stopR, catCol)).Value2
    If deptCol > 0 Then deptVals = ws.Range(ws.Cells(r1, deptCol), ws.Cells(stopR, deptCol)).Value2
    If IsArray(markVals) Then
        n = UBound(markVals, 1)
    Else
        n = 1
    End If
    For i = 1 To n
        If IsArray(markVals) Then
            markText = Trim$(CStr(markVals(i, 1) & ""))
        Else
            markText = Trim$(CStr(markVals & ""))
        End If
        catText = ""
        deptText = ""
        If catCol > 0 Then
            If IsArray(catVals) Then
                catText = Trim$(CStr(catVals(i, 1) & ""))
            Else
                catText = Trim$(CStr(catVals & ""))
            End If
        End If
        If deptCol > 0 Then
            If IsArray(deptVals) Then
                deptText = Trim$(CStr(deptVals(i, 1) & ""))
            Else
                deptText = Trim$(CStr(deptVals & ""))
            End If
        End If
        If InStr(1, markText, "返修") > 0 _
            Or InStr(1, catText, "返修") > 0 _
            Or InStr(1, deptText, "返修") > 0 _
            Or 是排序停行(catText) _
            Or 是排序停行(deptText) _
            Or markText = "量产返修" Or markText = "RD返修" Or markText = "智禾返修" Then
            Exit For
        End If
        r2 = r1 + i - 1
    Next i
    If r2 >= r1 Then 大片清内容去样式 ws, r1, r2, lastCol
End Sub

' 一整块：拆合并 + 清内容 + 清格式（一次 Range，不逐行逐格、不先查 MergeCells）。
Private Sub 大片清内容去样式(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal lastCol As Long)
    Dim area As Range
    If ws Is Nothing Or r2 < r1 Or lastCol < 1 Then Exit Sub
    On Error Resume Next
    Set area = ws.Range(ws.Cells(r1, 1), ws.Cells(r2, lastCol))
    area.UnMerge
    area.ClearContents
    area.ClearFormats
    Err.Clear
    On Error GoTo 0
End Sub

' 相关范围整块先收成白底细黑，再往上叠表头 / 上部 / 数据。返修行不进。
Private Sub 刷空白区基底(ByVal ws As Worksheet, ByVal header As Long, ByVal dataStart As Long, _
    ByVal lastR As Long, ByVal lastCol As Long, ByVal doUpper As Boolean)
    Dim r2 As Long
    If ws Is Nothing Or lastCol < 1 Or header < 1 Then Exit Sub
    r2 = header
    If lastR >= dataStart And lastR > r2 Then r2 = lastR
    If r2 < 1 Then Exit Sub
    刷空白一块 ws, 1, r2, lastCol
End Sub

' 只刷「相关最大行×最大列」里、表头/上部信息/数据套以外的空白夹缝。
' upperEnd=上部内容末行；不用 header-3。
Private Sub 刷相关范围空白夹缝(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal lastR As Long, ByVal lastCol As Long, ByVal doUpper As Boolean, ByVal upperEnd As Long, _
    ByRef starts() As Long, ByRef ends() As Long, ByVal n As Long)
    Dim maxR As Long
    Dim r As Long
    Dim r1 As Long
    Dim i As Long
    Dim protect() As Boolean
    If ws Is Nothing Or lastCol < 1 Or header < 1 Then Exit Sub
    maxR = lastR
    If maxR < header Then maxR = header
    If maxR < 1 Then Exit Sub
    ReDim protect(1 To maxR)
    protect(1) = True
    If header <= maxR Then protect(header) = True
    If header > 2 And header - 1 <= maxR Then protect(header - 1) = True
    If doUpper And upperEnd >= 2 Then
        For r = 2 To upperEnd
            If r <= maxR Then protect(r) = True
        Next r
    End If
    If n > 0 Then
        For i = 1 To n
            If starts(i) >= 1 And ends(i) >= starts(i) Then
                For r = starts(i) To ends(i)
                    If r >= 1 And r <= maxR Then protect(r) = True
                Next r
            End If
        Next i
    End If
    r = 1
    Do While r <= maxR
        If protect(r) Then
            r = r + 1
        Else
            r1 = r
            Do While r <= maxR
                If protect(r) Then Exit Do
                r = r + 1
            Loop
            刷空白一块 ws, r1, r - 1, lastCol
        End If
    Loop
End Sub

' 一块空白：白底、细黑边、居中换行。整段 Range 一次刷。
Private Sub 刷空白一块(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal lastCol As Long)
    Dim area As Range
    If ws Is Nothing Or r2 < r1 Or lastCol < 1 Then Exit Sub
    On Error Resume Next
    Set area = ws.Range(ws.Cells(r1, 1), ws.Cells(r2, lastCol))
    With area
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .Interior.Pattern = xlSolid
        .Interior.Color = RGB(255, 255, 255)
        .Borders.LineStyle = xlContinuous
        .Borders.Weight = xlThin
        .Borders.Color = RGB(0, 0, 0)
        .Locked = False
    End With
    Err.Clear
    On Error GoTo 0
End Sub

' 按 sheet 类型刷表头内容与样式（项目=生成模板，分厂/集团=生成产销）。
' 先把「业务分类」改成「类别」，再刷周/月纯文本与样式；不动假合并、不动数据区类别底色。
Private Sub 刷表头内容与样式(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal lastCol As Long, ByVal totalCol As Long, ByVal remarkCol As Long)
    If ws Is Nothing Or header < 1 Or lastCol < 1 Then Exit Sub
    表头行业务分类改类别 ws, header, lastCol
    If header > 2 Then 表头行业务分类改类别 ws, header - 1, lastCol
    If Not 是项目表(ws) Then 表头行业务分类改类别 ws, 1, lastCol
    清表头字缓存 ws
    If 是项目表(ws) Then
        刷项目表头内容样式 ws, header, catCol, lastCol
    Else
        刷分厂集团表头内容样式 ws, header, catCol, lastCol, totalCol, remarkCol
    End If
End Sub

' 本行里凡是「业务分类」都改成「类别」（正式表头 / 组合行 / 第1行副本）。
Private Sub 表头行业务分类改类别(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal lastCol As Long)
    Dim c As Long
    Dim target As Range
    Dim text As String
    If ws Is Nothing Or rowNum < 1 Or lastCol < 1 Then Exit Sub
    For c = 1 To lastCol
        Set target = 可刷格(ws.Cells(rowNum, c))
        If target Is Nothing Then GoTo NextBizRename
        text = Trim$(CStr(target.Text))
        If Len(text) = 0 Then text = Trim$(CStr(target.Value2))
        If text = "业务分类" Then 写入表头纯文本 target, "类别"
NextBizRename:
    Next c
End Sub

Private Sub 清表头字缓存(ByVal ws As Worksheet)
    Dim pack As Object
    If ws Is Nothing Then Exit Sub
    Set pack = 表包(ws)
    If pack Is Nothing Then Exit Sub
    If pack.Exists("H") Then pack.Remove "H"
    If pack.Exists("HC") Then pack.Remove "HC"
End Sub

' 先锁文本格式再写字，避免周/月被 Excel 收成日期。
Private Sub 写入表头纯文本(ByVal cell As Range, ByVal text As String)
    If cell Is Nothing Then Exit Sub
    On Error Resume Next
    cell.NumberFormat = "@"
    cell.Value2 = CStr(text)
    Err.Clear
    On Error GoTo 0
End Sub

' 兼容旧名：转调内容+样式。
Private Sub 刷表头样式底色(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal lastCol As Long, ByVal totalCol As Long, ByVal remarkCol As Long)
    刷表头内容与样式 ws, header, catCol, lastCol, totalCol, remarkCol
End Sub

' 合并格只返回左上角；不是左上角或空则 Nothing，避免「要求对象」。
Private Function 可刷格(ByVal cell As Range) As Range
    If cell Is Nothing Then Exit Function
    On Error Resume Next
    If cell.MergeCells Then
        If cell.Address(False, False) <> cell.MergeArea.Cells(1, 1).Address(False, False) Then
            Err.Clear
            Exit Function
        End If
        Set 可刷格 = cell.MergeArea.Cells(1, 1)
    Else
        Set 可刷格 = cell
    End If
    Err.Clear
    On Error GoTo 0
End Function


' 项目表：组合行+正式表头；不刷第 1 行。固定列淡绿黑边；月/周都按月色板；组合行写 Jan-yy / 年份。
Private Sub 刷项目表头内容样式(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal catCol As Long, ByVal lastCol As Long)
    Dim combo As Long
    Dim c As Long
    Dim title As String
    Dim yy As Long
    Dim mm As Long
    Dim dd As Long
    Dim kind As Long
    Dim fill As Long
    Dim fixedFill As Long
    Dim borderColor As Long
    Dim target As Range
    Dim alerts As Boolean
    If header < 2 Then Exit Sub
    combo = header - 1
    fixedFill = RGB(232, 245, 233)
    borderColor = RGB(0, 0, 0)
    On Error Resume Next
    ws.Rows(combo).RowHeight = 14
    ws.Rows(header).RowHeight = 18
    Err.Clear
    On Error GoTo 0
    ' 正式表头：月格→yyyy-MM，周格→yy/m/d；比对现字，不符合才换成规范字。
    For c = 1 To lastCol
        Set target = 可刷格(ws.Cells(header, c))
        If target Is Nothing Then GoTo NextProjHead
        fill = fixedFill
        kind = 规范一格月周表头(target, 0, yy, mm, dd)
        If kind = 1 Or kind = 2 Then fill = 月周表头底色(mm)
        刷表头一格样式 target, fill, borderColor, 10, True, False
NextProjHead:
    Next c
    清表头字缓存 ws
    ' 组合行：固定列淡绿空样式；周列 Jan-yy；月列写年份并按年合并。
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    On Error Resume Next
    If combo >= 1 Then
        ws.Range(ws.Cells(combo, 1), ws.Cells(combo, lastCol)).UnMerge
    End If
    Err.Clear
    On Error GoTo 0
    For c = 1 To lastCol
        Set target = 可刷格(ws.Cells(combo, c))
        If target Is Nothing Then GoTo NextProjCombo
        title = 表头文本(ws, header, c)
        fill = fixedFill
        If 是月列(ws, header, c) Then
            fill = RGB(232, 240, 248)
            If 解析年月(title, yy, mm) Then
                写入表头纯文本 target, CStr(yy)
            End If
        ElseIf 是周列(ws, header, c) Then
            If 解析周表头(title, yy, mm, dd) Then
                写入表头纯文本 target, 月期标签(yy, mm)
                fill = 月周表头底色(mm)
            End If
        End If
        刷表头一格样式 target, fill, borderColor, 8, False, False
NextProjCombo:
    Next c
    合并组合行同期标签 ws, combo, header, lastCol, True
    Application.DisplayAlerts = alerts
End Sub

' 分厂/集团：第1行一律复制正式表头；再组合行、正式表头。
Private Sub 刷分厂集团表头内容样式(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal catCol As Long, ByVal lastCol As Long, ByVal totalCol As Long, ByVal remarkCol As Long)
    Dim combo As Long
    Dim firstYear As Long
    Dim c As Long
    Dim title As String
    Dim yy As Long
    Dim mm As Long
    Dim dd As Long
    Dim kind As Long
    Dim hint As Long
    Dim fill As Long
    Dim fixedFill As Long
    Dim borderColor As Long
    Dim target As Range
    Dim alerts As Boolean
    If header < 1 Or lastCol < 1 Then Exit Sub
    combo = 0
    If header > 2 Then combo = header - 1
    fixedFill = RGB(232, 240, 248)
    borderColor = RGB(220, 220, 220)
    On Error Resume Next
    If header > 1 Then ws.Rows(header).RowHeight = 28
    If combo > 0 Then ws.Rows(combo).RowHeight = 18
    Err.Clear
    On Error GoTo 0
    ' 正式表头：按位置套自己的标准格式。月区 yyyy-MM，周区 yy/m/d；现字不对才改，不看格子里填了啥来猜。
    firstYear = 按位置对齐月周表头(ws, header, catCol, lastCol, totalCol, remarkCol)
    ' 列数对不上年窗时，仍把能认出来的月格、周格收成标准字。
    For c = 1 To lastCol
        Set target = 可刷格(ws.Cells(header, c))
        If target Is Nothing Then GoTo NextCanonHead
        hint = 月周区位置提示(c, catCol, totalCol, remarkCol)
        If hint = 1 Or hint = 2 Then 规范一格月周表头 target, hint, yy, mm, dd
NextCanonHead:
    Next c
    清表头字缓存 ws
    For c = 1 To lastCol
        Set target = 可刷格(ws.Cells(header, c))
        If target Is Nothing Then GoTo NextPlantHead
        fill = fixedFill
        hint = 月周区位置提示(c, catCol, totalCol, remarkCol)
        title = 表头文本(ws, header, c)
        kind = 0
        If hint = 1 Then
            If 解析年月(title, yy, mm) Then
                kind = 1
                fill = 年表头底色(yy - firstYear)
            End If
        ElseIf hint = 2 Then
            If 解析周表头(title, yy, mm, dd) Then
                kind = 2
                fill = 月周表头底色(mm)
            End If
        End If
        If kind = 0 Then
            If c = totalCol Or c = remarkCol Or title = "Total" Or title = "备注" _
                Or (Len(配置分厂合计名) > 0 And title = 配置分厂合计名) _
                Or (Len(配置分厂备注名) > 0 And title = 配置分厂备注名) Then
                fill = fixedFill
            ElseIf c > catCol And Len(title) = 0 Then
                fill = RGB(255, 255, 255)
            End If
        End If
        刷表头一格样式 target, fill, borderColor, 10, True, False
NextPlantHead:
    Next c
    清表头字缓存 ws
    ' 组合行：月区写年份并按年合并；周区写 Jan-yy（都跟正式表头标准字走）。
    If combo > 0 Then
        alerts = Application.DisplayAlerts
        Application.DisplayAlerts = False
        On Error Resume Next
        ws.Range(ws.Cells(combo, 1), ws.Cells(combo, lastCol)).UnMerge
        Err.Clear
        On Error GoTo 0
        For c = 1 To lastCol
            Set target = 可刷格(ws.Cells(combo, c))
            If target Is Nothing Then GoTo NextPlantCombo
            title = 表头文本(ws, header, c)
            fill = fixedFill
            hint = 月周区位置提示(c, catCol, totalCol, remarkCol)
            If hint = 2 Then
                If 解析周表头(title, yy, mm, dd) Then
                    写入表头纯文本 target, 月期标签(yy, mm)
                End If
                fill = RGB(255, 255, 255)
                刷表头一格样式 target, fill, borderColor, 8, False, False
            ElseIf hint = 1 Then
                If 解析年月(title, yy, mm) Then
                    写入表头纯文本 target, CStr(yy)
                End If
                刷表头一格样式 target, fill, borderColor, 8, False, False
            ElseIf c > catCol And Len(title) = 0 Then
                fill = RGB(255, 255, 255)
                刷表头一格样式 target, fill, borderColor, 8, False, False
            Else
                刷表头一格样式 target, fill, borderColor, 8, False, False
            End If
NextPlantCombo:
        Next c
        合并组合行同期标签 ws, combo, header, lastCol, True
        Application.DisplayAlerts = alerts
    End If
    ' 第 1 行：一律复制正式表头（字+样式）。
    If header > 1 Then
        On Error Resume Next
        ws.Rows(1).RowHeight = 28
        Err.Clear
        On Error GoTo 0
        For c = 1 To lastCol
            Set target = 可刷格(ws.Cells(1, c))
            If target Is Nothing Then GoTo NextRow1
            写入表头纯文本 target, CStr(ws.Cells(header, c).Value2)
            刷表头一格样式 target, ws.Cells(header, c).Interior.Color, borderColor, 10, True, False
NextRow1:
        Next c
    End If
End Sub

Private Sub 刷表头一格样式(ByVal cell As Range, ByVal fill As Long, ByVal borderColor As Long, _
    ByVal fontSize As Long, ByVal bold As Boolean, ByVal wrap As Boolean)
    If cell Is Nothing Then Exit Sub
    On Error Resume Next
    With cell
        .Font.Name = "微软雅黑"
        .Font.Size = fontSize
        .Font.Bold = bold
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = wrap
        .Interior.Pattern = xlSolid
        .Interior.Color = fill
        .Borders.LineStyle = xlContinuous
        .Borders.Weight = xlThin
        .Borders.Color = borderColor
    End With
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 表头最早年(ByVal ws As Worksheet, ByVal header As Long, ByVal lastCol As Long) As Long
    Dim c As Long
    Dim title As String
    Dim yy As Long
    Dim mm As Long
    Dim firstYear As Long
    firstYear = 0
    For c = 1 To lastCol
        title = 表头文本(ws, header, c)
        If 解析年月(title, yy, mm) Then
            If firstYear = 0 Or yy < firstYear Then firstYear = yy
        End If
    Next c
    If firstYear = 0 Then firstYear = 厂别标准起始年()
    表头最早年 = firstYear
End Function

Private Function 月期标签(ByVal year As Long, ByVal month As Long) As String
    Dim abbr As Variant
    If month < 1 Then month = 1
    If month > 12 Then month = 12
    abbr = Array("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    月期标签 = CStr(abbr(month - 1)) & "-" & Format$(year Mod 100, "00")
End Function

Private Function 解析年月(ByVal title As String, ByRef yy As Long, ByRef mm As Long) As Boolean
    If Not title Like "####-##" Then Exit Function
    yy = CLng(Left$(title, 4))
    mm = CLng(Right$(title, 2))
    If mm < 1 Or mm > 12 Then Exit Function
    解析年月 = True
End Function

' 月表头：yyyy-MM / yyyy-M / yyyyMM。
Private Function 解析月表头(ByVal title As String, ByRef yy As Long, ByRef mm As Long) As Boolean
    title = Trim$(title)
    If 解析年月(title, yy, mm) Then
        解析月表头 = True
        Exit Function
    End If
    If title Like "####-#" Then
        yy = CLng(Left$(title, 4))
        mm = CLng(Right$(title, 1))
        If mm >= 1 And mm <= 12 Then 解析月表头 = True
        Exit Function
    End If
    If title Like "######" And IsNumeric(title) Then
        yy = CLng(Left$(title, 4))
        mm = CLng(Right$(title, 2))
        If yy >= 2000 And yy <= 2100 And mm >= 1 And mm <= 12 Then 解析月表头 = True
    End If
End Function

Private Function 月表头规范字(ByVal yy As Long, ByVal mm As Long) As String
    月表头规范字 = Format$(yy, "0000") & "-" & Format$(mm, "00")
End Function

Private Function 周表头规范字(ByVal yy As Long, ByVal mm As Long, ByVal dd As Long) As String
    周表头规范字 = CStr(yy Mod 100) & "/" & CStr(mm) & "/" & CStr(dd)
End Function

' 返回 1=月 2=周 0=非；hint: 0=自动 1=偏月区 2=偏周区。不符合规范字才写入。
Private Function 规范一格月周表头(ByVal cell As Range, ByVal hint As Long, _
    ByRef yy As Long, ByRef mm As Long, ByRef dd As Long) As Long
    Dim kind As Long
    Dim want As String
    Dim now As String
    Dim fmt As String
    If cell Is Nothing Then Exit Function
    kind = 识别表头月周(cell, hint, yy, mm, dd)
    规范一格月周表头 = kind
    If kind = 1 Then
        want = 月表头规范字(yy, mm)
    ElseIf kind = 2 Then
        want = 周表头规范字(yy, mm, dd)
    Else
        Exit Function
    End If
    On Error Resume Next
    now = Trim$(CStr(cell.Text))
    If Len(now) = 0 Then now = Trim$(CStr(cell.Value2))
    fmt = CStr(cell.NumberFormat)
    Err.Clear
    On Error GoTo 0
    If now <> want Or fmt <> "@" Then 写入表头纯文本 cell, want
End Function

' 分厂列位置：1=月区（类别后～Total前）2=周区（备注后，或无备注时 Total后）0=不定。
Private Function 月周区位置提示(ByVal col As Long, ByVal catCol As Long, _
    ByVal totalCol As Long, ByVal remarkCol As Long) As Long
    If col < 1 Then Exit Function
    If totalCol > 0 And col > catCol And col < totalCol Then
        月周区位置提示 = 1
        Exit Function
    End If
    If remarkCol > 0 And col > remarkCol Then
        月周区位置提示 = 2
        Exit Function
    End If
    If remarkCol < 1 And totalCol > 0 And col > totalCol Then
        月周区位置提示 = 2
        Exit Function
    End If
End Function

' 分厂年窗的起始年。早于生效月仍按旧两年；否则取配置里第一个分厂年。
Private Function 厂别标准起始年() As Long
    Dim y As Long
    Dim m As Long
    Dim period As String
    period = 本次月版本
    If Len(period) = 0 Then period = Format$(Date, "yyyy-mm")
    If 月版本早于生效(period) Then
        y = CLng(Left$(period, 4))
        m = CLng(Right$(period, 2))
        If m = 1 Or y >= 2027 Then
            厂别标准起始年 = y - 1
        Else
            厂别标准起始年 = y
        End If
        Exit Function
    End If
    If Not 配置分厂年 Is Nothing Then
        If 配置分厂年.Count > 0 Then
            厂别标准起始年 = CLng(配置分厂年(1))
            Exit Function
        End If
    End If
    厂别标准起始年 = 2027
End Function

Private Function 月版本早于生效(ByVal period As String) As Boolean
    Dim p As String
    Dim e As String
    p = 规范年月(period)
    e = 规范年月(配置生效月)
    If Len(p) = 0 Or Len(e) = 0 Then Exit Function
    月版本早于生效 = (p < e)
End Function

Private Function 年在配置里(ByVal years As Collection, ByVal y As Long) As Boolean
    Dim i As Long
    If years Is Nothing Then Exit Function
    For i = 1 To years.Count
        If CLng(years(i)) = y Then
            年在配置里 = True
            Exit Function
        End If
    Next i
End Function

Private Function 确保月版本(ByVal 标题 As String) As Boolean
    Dim raw As String
    Dim period As String
    If Len(本次月版本) > 0 Then
        确保月版本 = True
        Exit Function
    End If
    raw = InputBox("本文件月版本（年-月）：", 标题, Format$(Date, "yyyy-mm"))
    period = 规范年月(raw)
    If Len(period) = 0 Then
        弹出 "月份请按年-月填写，例如 2027-01。", vbExclamation, 标题
        Exit Function
    End If
    本次月版本 = period
    确保月版本 = True
End Function

Private Function 本次分厂年列表() As Collection
    Dim result As New Collection
    Dim period As String
    Dim y As Long
    Dim m As Long
    Dim i As Long
    Set 本次分厂年列表 = result
    period = 本次月版本
    If Len(period) = 0 Then period = Format$(Date, "yyyy-mm")
    period = 规范年月(period)
    If Len(period) = 0 Then period = Format$(Date, "yyyy-mm")
    If 月版本早于生效(period) Then
        y = CLng(Left$(period, 4))
        m = CLng(Right$(period, 2))
        If m = 1 Or y >= 2027 Then
            result.Add CStr(y - 1)
            result.Add CStr(y)
        Else
            result.Add CStr(y)
            result.Add CStr(y + 1)
        End If
        Exit Function
    End If
    If Not 配置分厂年 Is Nothing Then
        For i = 1 To 配置分厂年.Count
            result.Add CStr(配置分厂年(i))
        Next i
    End If
    If result.Count = 0 Then result.Add "2027"
End Function

Private Function 本次项目年列表() As Collection
    Dim result As New Collection
    Dim plant As Collection
    Dim period As String
    Dim y As Long
    Dim firstY As Long
    Dim lastY As Long
    Dim i As Long
    Set 本次项目年列表 = result
    period = 本次月版本
    If Len(period) = 0 Then period = Format$(Date, "yyyy-mm")
    period = 规范年月(period)
    If Len(period) = 0 Then period = Format$(Date, "yyyy-mm")
    If 月版本早于生效(period) Then
        Set plant = 本次分厂年列表()
        firstY = CLng(plant(1))
        lastY = CLng(plant(plant.Count)) + 1
        For y = firstY To lastY
            result.Add CStr(y)
        Next y
        Exit Function
    End If
    If Not 配置项目年 Is Nothing Then
        For i = 1 To 配置项目年.Count
            result.Add CStr(配置项目年(i))
        Next i
    End If
    If result.Count = 0 Then
        result.Add "2027"
        result.Add "2028"
    End If
End Function

Private Function 年窗对得上() As Boolean
    Dim ws As Worksheet
    Dim bad As String
    准备快查
    For Each ws In 本工作簿.Worksheets
        If Right$(ws.Name, Len("_新年度")) = "_新年度" Then GoTo NextSheet
        If 年度是旧表名(ws.Name) Then GoTo NextSheet
        If 是五百零一表(ws) Then GoTo NextSheet
        If 是项目表(ws) Then
            If Not 一张表年窗对得上(ws, True) Then
                bad = bad & "「" & ws.Name & "」"
            End If
        ElseIf 是分厂表(ws) Or 是集团汇总表(ws.Name) Then
            If Not 一张表年窗对得上(ws, False) Then
                bad = bad & "「" & ws.Name & "」"
            End If
        End If
NextSheet:
    Next ws
    If Len(bad) = 0 Then
        年窗对得上 = True
        Exit Function
    End If
    弹出 bad & " 的年度列和配置对不上。请先跑「一键改年度」，这次不改格子。", vbExclamation, "样式格式刷"
End Function

Private Function 一张表年窗对得上(ByVal ws As Worksheet, ByVal 是项目 As Boolean) As Boolean
    Dim header As Long
    Dim lastCol As Long
    Dim c As Long
    Dim title As String
    Dim y As Long
    Dim years As Collection
    Dim monthN As Long
    Dim weekN As Long
    Dim i As Long
    Dim seen As Object
    header = 找到表头(ws)
    If header < 1 Then Exit Function
    lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    If 是项目 Then
        Set years = 本次项目年列表()
    Else
        Set years = 本次分厂年列表()
    End If
    Set seen = CreateObject("Scripting.Dictionary")
    For c = 1 To lastCol
        title = 表头格现字(ws.Cells(header, c))
        If 文本是月列(title) Then
            If 是项目 Then Exit Function
            y = CLng(Left$(title, 4))
            If Not 年在配置里(years, y) Then Exit Function
            monthN = monthN + 1
            If Not seen.Exists("Y" & CStr(y)) Then seen.Add "Y" & CStr(y), 1
        ElseIf 文本是周列(title) Then
            y = 周列年(title)
            If y < 1 Then Exit Function
            If Not 年在配置里(years, y) Then Exit Function
            weekN = weekN + 1
            If Not seen.Exists("Y" & CStr(y)) Then seen.Add "Y" & CStr(y), 1
        End If
    Next c
    For i = 1 To years.Count
        If Not seen.Exists("Y" & CStr(years(i))) Then Exit Function
    Next i
    If 是项目 Then
        If weekN <> years.Count * 48 Then Exit Function
    Else
        If monthN <> years.Count * 12 Then Exit Function
        If weekN <> years.Count * 48 Then Exit Function
    End If
    一张表年窗对得上 = True
End Function

Private Function 周序日(ByVal weekIndex As Long) As Long
    Select Case weekIndex
        Case 0: 周序日 = 1
        Case 1: 周序日 = 8
        Case 2: 周序日 = 15
        Case 3: 周序日 = 22
        Case Else: 周序日 = 1
    End Select
End Function

Private Function 表头格现字(ByVal cell As Range) As String
    Dim t As String
    If cell Is Nothing Then Exit Function
    On Error Resume Next
    t = Trim$(CStr(cell.Text))
    If Len(t) = 0 Then t = Trim$(CStr(cell.Value2))
    Err.Clear
    On Error GoTo 0
    表头格现字 = t
End Function

' 现字不等于标准字（或不是纯文本）才改；对的不动。
Private Sub 若不对则写标准表头(ByVal cell As Range, ByVal want As String)
    Dim now As String
    Dim fmt As String
    If cell Is Nothing Or Len(want) = 0 Then Exit Sub
    On Error Resume Next
    now = 表头格现字(cell)
    fmt = CStr(cell.NumberFormat)
    Err.Clear
    On Error GoTo 0
    If now <> want Or fmt <> "@" Then 写入表头纯文本 cell, want
End Sub

' 去掉区段两端空白隔列，返回是否有列。
Private Function 区段非空起止(ByVal ws As Worksheet, ByVal header As Long, _
    ByRef firstCol As Long, ByRef lastCol As Long) As Boolean
    Dim title As String
    If ws Is Nothing Or header < 1 Or lastCol < firstCol Then Exit Function
    Do While firstCol <= lastCol
        title = 表头格现字(ws.Cells(header, firstCol))
        If Len(title) > 0 Then Exit Do
        firstCol = firstCol + 1
    Loop
    Do While lastCol >= firstCol
        title = 表头格现字(ws.Cells(header, lastCol))
        If Len(title) > 0 Then Exit Do
        lastCol = lastCol - 1
    Loop
    区段非空起止 = (lastCol >= firstCol)
End Function

' 按位置对齐月/周标准字。返回月区起始年（刷底色用）。年序跟本次年窗，不从写死的起始年一年一年往下推。
Private Function 按位置对齐月周表头(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal catCol As Long, ByVal lastCol As Long, ByVal totalCol As Long, ByVal remarkCol As Long) As Long
    Dim years As Collection
    Dim baseYear As Long
    Dim firstCol As Long
    Dim endCol As Long
    Dim n As Long
    Dim i As Long
    Dim yi As Long
    Dim yy As Long
    Dim mm As Long
    Dim w As Long
    Dim want As String
    Dim target As Range
    Set years = 本次分厂年列表()
    baseYear = CLng(years(1))
    按位置对齐月周表头 = baseYear
    If ws Is Nothing Or header < 1 Then Exit Function
    ' 月区：类别后～Total 前，标准 yyyy-MM，按年窗一年 12 月。
    If totalCol > catCol + 1 Then
        firstCol = catCol + 1
        endCol = totalCol - 1
        If 区段非空起止(ws, header, firstCol, endCol) Then
            n = endCol - firstCol + 1
            If n <> years.Count * 12 Then Exit Function
            i = 0
            For yi = 1 To years.Count
                yy = CLng(years(yi))
                For mm = 1 To 12
                    want = 月表头规范字(yy, mm)
                    Set target = 可刷格(ws.Cells(header, firstCol + i))
                    若不对则写标准表头 target, want
                    i = i + 1
                Next mm
            Next yi
        End If
    End If
    ' 周区：备注后（或无备注时 Total 后），标准 yy/m/d，每月 1/8/15/22。
    firstCol = 0
    If remarkCol > 0 Then
        firstCol = remarkCol + 1
    ElseIf totalCol > 0 Then
        firstCol = totalCol + 1
    End If
    If firstCol > 0 And firstCol <= lastCol Then
        endCol = lastCol
        If 区段非空起止(ws, header, firstCol, endCol) Then
            n = endCol - firstCol + 1
            If n <> years.Count * 48 Then Exit Function
            i = 0
            For yi = 1 To years.Count
                yy = CLng(years(yi))
                For mm = 1 To 12
                    For w = 0 To 3
                        want = 周表头规范字(yy, mm, 周序日(w))
                        Set target = 可刷格(ws.Cells(header, firstCol + i))
                        若不对则写标准表头 target, want
                        i = i + 1
                    Next w
                Next mm
            Next yi
        End If
    End If
End Function

' 从表头格认出月或周（含 2026001、日期序列、缺零月字）。
' hint 位置优先：1=月区绝不写成周；2=周区只写周；0=只认明确字，日期序列不改（防误收成周）。
Private Function 识别表头月周(ByVal cell As Range, ByVal hint As Long, _
    ByRef yy As Long, ByRef mm As Long, ByRef dd As Long) As Long
    Dim t As String
    Dim raw As String
    Dim v As Variant
    Dim d As Date
    Dim n As Double
    If cell Is Nothing Then Exit Function
    On Error Resume Next
    t = Trim$(CStr(cell.Text))
    v = cell.Value2
    Err.Clear
    On Error GoTo 0
    raw = t
    If Len(raw) = 0 And IsNumeric(v) Then raw = CStr(CLng(v))
    ' 明确月字。
    If 解析月表头(raw, yy, mm) Then
        dd = 1
        识别表头月周 = 1
        Exit Function
    End If
    ' 7 位年+日序：月区不当周；位置不明也不改成周。
    If 解析日序腐坏周字(raw, yy, mm, dd) Then
        If hint = 2 Then
            识别表头月周 = 2
        ElseIf hint = 1 Then
            dd = 1
            识别表头月周 = 1
        End If
        Exit Function
    End If
    If IsNumeric(v) Then
        n = CDbl(v)
        If n >= 2000001# And n <= 2100366# Then
            If 解析日序腐坏周字(CStr(CLng(n)), yy, mm, dd) Then
                If hint = 2 Then
                    识别表头月周 = 2
                ElseIf hint = 1 Then
                    dd = 1
                    识别表头月周 = 1
                End If
                Exit Function
            End If
        End If
    End If
    ' 斜杠字：周区→周；月区忽略（月区已按位置重写）；不明→仅短周字 ##/#/# 才认周。
    If 解析周表头(raw, yy, mm, dd) Then
        If hint = 2 Then
            识别表头月周 = 2
            Exit Function
        End If
        If hint = 1 Then Exit Function
        If raw Like "##/#/#" Or raw Like "##/##/#" Or raw Like "##/#/##" Or raw Like "##/##/##" Then
            识别表头月周 = 2
        End If
        Exit Function
    End If
    ' Excel 日期序列：仅周区收成周；月区/不明不改（月区靠按位置重写）。
    If hint = 2 And IsNumeric(v) Then
        n = CDbl(v)
        If n > 20000# And n < 80000# Then
            d = CDate(n)
            yy = Year(d)
            mm = Month(d)
            dd = Day(d)
            识别表头月周 = 2
        End If
    End If
End Function

' 2026001 = 2026 年第 1 天（周表头被收成「年+日序」）。
Private Function 解析日序腐坏周字(ByVal title As String, ByRef yy As Long, ByRef mm As Long, ByRef dd As Long) As Boolean
    Dim doy As Long
    Dim d As Date
    title = Trim$(title)
    If Not title Like "#######" Then Exit Function
    If Not IsNumeric(title) Then Exit Function
    yy = CLng(Left$(title, 4))
    doy = CLng(Right$(title, 3))
    If yy < 2000 Or yy > 2100 Then Exit Function
    If doy < 1 Or doy > 366 Then Exit Function
    On Error Resume Next
    d = DateSerial(yy, 1, 1) + doy - 1
    If Err.Number <> 0 Then
        Err.Clear
        On Error GoTo 0
        Exit Function
    End If
    On Error GoTo 0
    If Year(d) <> yy Then Exit Function
    mm = Month(d)
    dd = Day(d)
    解析日序腐坏周字 = True
End Function

Private Function 解析周表头(ByVal title As String, ByRef yy As Long, ByRef mm As Long, ByRef dd As Long) As Boolean
    Dim bits() As String
    title = Trim$(title)
    If 解析日序腐坏周字(title, yy, mm, dd) Then
        解析周表头 = True
        Exit Function
    End If
    If Not 文本是周列(title) Then Exit Function
    bits = Split(title, "/")
    If UBound(bits) < 2 Then Exit Function
    If Not IsNumeric(bits(0)) Or Not IsNumeric(bits(1)) Or Not IsNumeric(bits(2)) Then Exit Function
    yy = CLng(bits(0))
    mm = CLng(bits(1))
    dd = CLng(bits(2))
    If yy < 100 Then yy = 2000 + yy
    If mm < 1 Or mm > 12 Then Exit Function
    If dd < 1 Or dd > 31 Then Exit Function
    解析周表头 = True
End Function

Private Function 第1行已是表头副本(ByVal ws As Worksheet, ByVal header As Long, ByVal lastCol As Long) As Boolean
    Dim c As Long
    Dim a As String
    Dim b As String
    Dim hit As Long
    If ws Is Nothing Or header <= 1 Then Exit Function
    For c = 1 To lastCol
        a = Trim$(CStr(ws.Cells(1, c).Text))
        b = 表头文本(ws, header, c)
        If Len(a) > 0 And a = b Then
            hit = hit + 1
            If hit >= 2 Then
                第1行已是表头副本 = True
                Exit Function
            End If
        End If
        If Len(a) > 0 And (文本是月列(a) Or 文本是周列(a)) Then
            第1行已是表头副本 = True
            Exit Function
        End If
    Next c
End Function

' 组合行：同一月的周标签合并；项目表同一年的月列合并写年份。
Private Sub 合并组合行同期标签(ByVal ws As Worksheet, ByVal combo As Long, ByVal header As Long, _
    ByVal lastCol As Long, ByVal mergeMonthYears As Boolean)
    Dim c As Long
    Dim c1 As Long
    Dim key As String
    Dim title As String
    Dim yy As Long
    Dim mm As Long
    Dim dd As Long
    Dim alerts As Boolean
    If combo < 1 Or header < 1 Or lastCol < 1 Then Exit Sub
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    ' 周：按 Jan-yy 连续合并
    c = 1
    Do While c <= lastCol
        title = 表头文本(ws, header, c)
        If 解析周表头(title, yy, mm, dd) Then
            key = 月期标签(yy, mm)
            c1 = c
            c = c + 1
            Do While c <= lastCol
                title = 表头文本(ws, header, c)
                If Not 解析周表头(title, yy, mm, dd) Then Exit Do
                If 月期标签(yy, mm) <> key Then Exit Do
                c = c + 1
            Loop
            If c - 1 > c1 Then
                On Error Resume Next
                ws.Range(ws.Cells(combo, c1), ws.Cells(combo, c - 1)).Merge
                Err.Clear
                On Error GoTo 0
            End If
        Else
            c = c + 1
        End If
    Loop
    If mergeMonthYears Then
        c = 1
        Do While c <= lastCol
            title = 表头文本(ws, header, c)
            If 解析年月(title, yy, mm) Then
                key = CStr(yy)
                c1 = c
                c = c + 1
                Do While c <= lastCol
                    title = 表头文本(ws, header, c)
                    If Not 解析年月(title, yy, mm) Then Exit Do
                    If CStr(yy) <> key Then Exit Do
                    c = c + 1
                Loop
                If c - 1 > c1 Then
                    On Error Resume Next
                    ws.Range(ws.Cells(combo, c1), ws.Cells(combo, c - 1)).Merge
                    Err.Clear
                    On Error GoTo 0
                End If
            Else
                c = c + 1
            End If
        Loop
    End If
    Application.DisplayAlerts = alerts
End Sub

Private Function 年表头底色(ByVal yearIdx As Long) As Long
    If yearIdx < 0 Then yearIdx = 0
    Select Case yearIdx Mod 4
        Case 0: 年表头底色 = RGB(236, 244, 250)
        Case 1: 年表头底色 = RGB(236, 248, 240)
        Case 2: 年表头底色 = RGB(244, 240, 248)
        Case Else: 年表头底色 = RGB(248, 248, 236)
    End Select
End Function

Private Function 月周表头底色(ByVal month As Long) As Long
    Dim idx As Long
    If month < 1 Then month = 1
    idx = (month - 1) Mod 6
    Select Case idx
        Case 0: 月周表头底色 = RGB(252, 252, 252)
        Case 1: 月周表头底色 = RGB(236, 248, 240)
        Case 2: 月周表头底色 = RGB(236, 242, 250)
        Case 3: 月周表头底色 = RGB(252, 248, 236)
        Case 4: 月周表头底色 = RGB(240, 250, 246)
        Case Else: 月周表头底色 = RGB(246, 240, 250)
    End Select
End Function

' 上部信息列外观（上部专用样例入口，不走数据区假合并做出样例合并）。
' upperEnd 可传 0=现场重算。
Private Sub 刷上部信息区格式(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal deptCol As Long, ByVal catCol As Long, Optional ByVal upperEnd As Long = 0)
    Dim lastContent As Long
    Dim r As Long
    Dim r1 As Long
    Dim text As String
    Dim sample As Range
    Dim c As Long
    Dim n As Long
    Dim alerts As Boolean
    If ws Is Nothing Or header < 4 Or deptCol < 1 Or catCol <= deptCol Then Exit Sub
    lastContent = upperEnd
    If lastContent < 2 Then lastContent = 上部内容末行(ws, header, catCol)
    If lastContent < 2 Then Exit Sub
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    r1 = 0
    For r = 2 To lastContent
        text = Trim$(CStr(ws.Cells(r, deptCol).Value2))
        If Len(text) > 0 Then
            If r1 > 0 And r - 1 >= r1 Then
                n = (r - 1) - r1 + 1
                If n >= 1 Then
                    On Error Resume Next
                    ws.Range(ws.Cells(r1, 1), ws.Cells(r - 1, catCol - 1)).UnMerge
                    On Error GoTo 0
                    Set sample = 上部做出样例合并(ws, n)
                    If Not sample Is Nothing Then
                        For c = 1 To catCol - 1
                            上部信息格式刷 sample, ws.Range(ws.Cells(r1, c), ws.Cells(r - 1, c))
                        Next c
                        上部拆掉样例 sample
                    End If
                End If
            End If
            r1 = r
        End If
    Next r
    If r1 > 0 And lastContent >= r1 Then
        n = lastContent - r1 + 1
        If n >= 1 Then
            On Error Resume Next
            ws.Range(ws.Cells(r1, 1), ws.Cells(lastContent, catCol - 1)).UnMerge
            On Error GoTo 0
            Set sample = 上部做出样例合并(ws, n)
            If Not sample Is Nothing Then
                For c = 1 To catCol - 1
                    上部信息格式刷 sample, ws.Range(ws.Cells(r1, c), ws.Cells(lastContent, c))
                Next c
                上部拆掉样例 sample
            End If
        End If
    End If
    Application.DisplayAlerts = alerts
    Application.CutCopyMode = False
End Sub

Private Function 收集数据套起止(ByVal ws As Worksheet, ByVal dataStart As Long, ByVal lastR As Long, _
    ByVal catCol As Long, ByRef starts() As Long, ByRef ends() As Long) As Long
    Dim r As Long
    Dim n As Long
    Dim i As Long
    If lastR < dataStart Or catCol < 1 Then Exit Function
    For r = dataStart To lastR
        If 是销售起(格子文字(ws.Cells(r, catCol))) Then n = n + 1
    Next r
    If n < 1 Then Exit Function
    ReDim starts(1 To n)
    ReDim ends(1 To n)
    i = 0
    For r = dataStart To lastR
        If 是销售起(格子文字(ws.Cells(r, catCol))) Then
            If i > 0 Then ends(i) = r - 1
            i = i + 1
            starts(i) = r
        End If
    Next r
    ends(n) = lastR
    收集数据套起止 = n
End Function

' 每套单独铺类别与月周边框。不从第一套格式刷边框，否则最上/最下行的套缘会对不上。
' 数字格式对齐生成模板 / PercentSupport：
' 按「类别」行认：Optics/光学良率、Module 良率、Optics/Module 投产厂别（或投产比例）。
' 按格选用 0% / 0.0% / 0.00%（不用 0.##%，避免 85.%）；最多两位，无小数则收起小数点。
' 百分比行从类别列右侧逐格刷；Total良率列同样按格。
' 项目表另：信息列 @、其它月周 General；销售预测/瓶颈物料（及分厂瓶颈投产-物料）月周强制数值并收文本数。
' 分厂/集团其余数量行保持月周样式（千分），只盖百分比行。
Private Sub 刷表数字格式(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal dataStart As Long, ByVal lastR As Long, ByVal lastCol As Long, ByVal onProject As Boolean)
    Dim infoCols() As Long
    Dim periodCols() As Long
    Dim nInfo As Long
    Dim nPeriod As Long
    Dim yieldCol As Long
    Dim c As Long
    Dim r As Long
    Dim i As Long
    Dim title As String
    Dim label As String
    Dim fmt As String
    Dim p1 As Long
    Dim p2 As Long
    Dim contiguous As Boolean
    If ws Is Nothing Or header < 1 Or catCol < 1 Or lastR < dataStart Or lastCol < 1 Then Exit Sub
    yieldCol = 0
    nInfo = 0
    nPeriod = 0
    ReDim infoCols(1 To lastCol)
    ReDim periodCols(1 To lastCol)
    For c = 1 To lastCol
        title = 表头文本(ws, header, c)
        If title = "Total良率" Then
            yieldCol = c
        ElseIf onProject And 是项目信息列(title) Then
            nInfo = nInfo + 1
            infoCols(nInfo) = c
        ElseIf 是月列(ws, header, c) Or 是周列(ws, header, c) Then
            nPeriod = nPeriod + 1
            periodCols(nPeriod) = c
        End If
    Next c
    On Error Resume Next
    If onProject Then
        For i = 1 To nInfo
            ws.Range(ws.Cells(dataStart, infoCols(i)), ws.Cells(lastR, infoCols(i))).NumberFormat = "@"
        Next i
        If yieldCol > 0 Then
            刷百分比列按格 ws, dataStart, lastR, yieldCol
        End If
        If catCol > 0 Then ws.Range(ws.Cells(dataStart, catCol), ws.Cells(lastR, catCol)).NumberFormat = "@"
    End If
    contiguous = False
    If nPeriod >= 1 Then
        contiguous = True
        p1 = periodCols(1)
        p2 = periodCols(nPeriod)
        For i = 1 To nPeriod
            If periodCols(i) <> p1 + i - 1 Then
                contiguous = False
                Exit For
            End If
        Next i
    End If
    For r = dataStart To lastR
        label = Trim$(格子文字(ws.Cells(r, catCol)))
        If 是百分比类别行(label) Then
            If catCol < lastCol Then
                刷百分比行按格 ws, r, catCol + 1, lastCol
            End If
            GoTo NextNumRow
        ElseIf 是数量文本兼容行(label) Then
            ' 销售预测 / 瓶颈物料：月周必须数值；文本数字收成 Double。
            刷数量行数值兼容 ws, r, periodCols, nPeriod
            GoTo NextNumRow
        ElseIf onProject Then
            fmt = "General"
        Else
            GoTo NextNumRow
        End If
        If nPeriod < 1 Then GoTo NextNumRow
        If contiguous Then
            ws.Range(ws.Cells(r, p1), ws.Cells(r, p2)).NumberFormat = fmt
        Else
            For i = 1 To nPeriod
                ws.Cells(r, periodCols(i)).NumberFormat = fmt
            Next i
        End If
NextNumRow:
    Next r
    Err.Clear
    On Error GoTo 0
End Sub

' 销售预测（含括号厂别）、瓶颈物料、分厂瓶颈投产-物料：月周不可是文本。
Private Function 是数量文本兼容行(ByVal label As String) As Boolean
    Dim t As String
    t = Trim$(label)
    If Len(t) = 0 Then Exit Function
    If Left$(t, 4) = "销售预测" Then
        是数量文本兼容行 = True
        Exit Function
    End If
    If t = "瓶颈物料" Then
        是数量文本兼容行 = True
        Exit Function
    End If
    If t = "瓶颈投产-物料" Then
        是数量文本兼容行 = True
        Exit Function
    End If
End Function

' 月周格：去掉 @，刷数量格式，把「看起来像数」的文本收成数值。公式格不动。
Private Sub 刷数量行数值兼容(ByVal ws As Worksheet, ByVal rowNum As Long, _
    ByRef periodCols() As Long, ByVal nPeriod As Long)
    Dim i As Long
    Dim cell As Range
    Dim raw As Variant
    Dim text As String
    Const qtyFmt As String = "#,##0;-#,##0;""-"""
    If ws Is Nothing Or rowNum < 1 Or nPeriod < 1 Then Exit Sub
    For i = 1 To nPeriod
        Set cell = ws.Cells(rowNum, periodCols(i))
        格子去掉文本格式 cell
        On Error Resume Next
        cell.NumberFormat = qtyFmt
        Err.Clear
        On Error GoTo 0
        If cell.HasFormula Then GoTo NextQtyCell
        raw = cell.Value2
        If IsEmpty(raw) Then GoTo NextQtyCell
        If IsNumeric(raw) And Not IsError(raw) Then
            If VarType(raw) = vbString Then
                text = Replace(Replace(Trim$(CStr(raw)), ",", ""), "，", "")
                If Len(text) = 0 Or text = "-" Then GoTo NextQtyCell
                If IsNumeric(text) Then
                    cell.Value2 = CDbl(text)
                End If
            End If
            GoTo NextQtyCell
        End If
        text = Replace(Replace(Trim$(CStr(raw)), ",", ""), "，", "")
        If Len(text) = 0 Or text = "-" Then GoTo NextQtyCell
        If IsNumeric(text) Then
            cell.Value2 = CDbl(text)
        End If
NextQtyCell:
    Next i
End Sub

' Optics良率 / Module 良率 / 光学良率；Optics/Module 投产厂别 (xxxx)；以及「投产比例」别名。
Private Function 是百分比类别行(ByVal label As String) As Boolean
    Dim t As String
    t = Trim$(label)
    If Len(t) = 0 Then Exit Function
    If InStr(1, t, "良率") > 0 Then
        是百分比类别行 = True
        Exit Function
    End If
    If InStr(1, t, "投产厂别") > 0 Then
        是百分比类别行 = True
        Exit Function
    End If
    If InStr(1, t, "投产比例") > 0 Then
        是百分比类别行 = True
    End If
End Function

' 整列按格：有数用 0%/0.0%/0.00%，空格默认 0%。
Private Sub 刷百分比列按格(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal col As Long)
    Dim r As Long
    If ws Is Nothing Or col < 1 Or r2 < r1 Then Exit Sub
    For r = r1 To r2
        ws.Cells(r, col).NumberFormat = 百分比显示格式(ws.Cells(r, col))
    Next r
End Sub

Private Sub 刷百分比行按格(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal c1 As Long, ByVal c2 As Long)
    Dim c As Long
    If ws Is Nothing Or rowNum < 1 Or c2 < c1 Then Exit Sub
    For c = c1 To c2
        ws.Cells(rowNum, c).NumberFormat = 百分比显示格式(ws.Cells(rowNum, c))
    Next c
End Sub

' 0.85→0%，0.851→0.0%，0.8512→0.00%；不用 0.##%（会留下 85.%）。
Private Function 百分比显示格式(ByVal cell As Range) As String
    Dim v As Double
    Dim hundredths As Long
    百分比显示格式 = "0%"
    If cell Is Nothing Then Exit Function
    On Error Resume Next
    If IsEmpty(cell.Value) Then
        Err.Clear
        On Error GoTo 0
        Exit Function
    End If
    If Not IsNumeric(cell.Value) Then
        Err.Clear
        On Error GoTo 0
        Exit Function
    End If
    v = CDbl(cell.Value)
    If Err.Number <> 0 Then
        Err.Clear
        On Error GoTo 0
        Exit Function
    End If
    Err.Clear
    On Error GoTo 0
    hundredths = CLng(Round(v * 10000#, 0))
    If hundredths Mod 100 = 0 Then
        百分比显示格式 = "0%"
    ElseIf hundredths Mod 10 = 0 Then
        百分比显示格式 = "0.0%"
    Else
        百分比显示格式 = "0.00%"
    End If
End Function

' 兼容旧名。
Private Sub 刷项目表数字格式(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal dataStart As Long, ByVal lastR As Long, ByVal lastCol As Long)
    刷表数字格式 ws, header, catCol, dataStart, lastR, lastCol, True
End Sub

Private Sub 刷数据区内容格式(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal lastCol As Long, ByRef starts() As Long, ByRef ends() As Long, ByVal n As Long)
    Dim i As Long
    If n < 1 Then Exit Sub
    For i = 1 To n
        铺一套边框 ws, starts(i), ends(i), catCol, lastCol
    Next i
End Sub

Private Sub 刷表头字体(ByVal ws As Worksheet, ByVal header As Long, ByVal lastCol As Long)
    Dim rows(1 To 3) As Long
    Dim i As Long
    Dim c As Long
    Dim rowNum As Long
    rows(1) = 1
    rows(2) = header
    If header > 2 Then
        rows(3) = header - 1
    Else
        rows(3) = 0
    End If
    For i = 1 To 3
        rowNum = rows(i)
        If rowNum < 1 Then GoTo NextHeadRow
        For c = 1 To lastCol
            With ws.Cells(rowNum, c)
                .Font.Name = "微软雅黑"
                .Font.Size = 10
                .Font.Bold = True
                .Font.Color = RGB(0, 0, 0)
                .VerticalAlignment = xlCenter
            End With
        Next c
NextHeadRow:
    Next i
End Sub

' ⑩：按产销配置顺序重写上部部门/类别与块横跨，不改月周/Total 数量公式。
Private Sub 按配置写上部结构(ByVal ws As Worksheet, ByVal headerRow As Long, _
    ByVal deptCol As Long, ByVal catCol As Long, ByVal lastCol As Long, _
    ByVal totalCol As Long, ByVal remarkCol As Long, ByVal upperEnd As Long)
    Dim groups As Collection
    Dim depts As Collection
    Dim deptNames As Collection
    Dim own As Collection
    Dim gCount As Long
    Dim dCount As Long
    Dim nCount As Long
    Dim rowNum As Long
    Dim blockStart As Long
    Dim blockEnd As Long
    Dim deptLast As Long
    Dim d As Long
    Dim i As Long
    Dim r As Long
    Dim c As Long
    Dim alerts As Boolean
    If ws Is Nothing Or headerRow < 4 Or deptCol < 1 Or catCol < 1 Then Exit Sub
    If upperEnd < 2 Then Exit Sub
    Set groups = 上部类别表(配置上部集团类, 1)
    Set depts = 上部类别表(配置上部部门类, 2)
    Set deptNames = 上部类别表(配置上部部门, 3)
    gCount = groups.Count
    dCount = depts.Count
    nCount = deptNames.Count
    If gCount < 1 Or dCount < 1 Or nCount < 1 Then Exit Sub
    rowNum = 2 + gCount
    For d = 0 To nCount - 1
        Set own = 部门自己的类别(d, depts)
        If own.Count < 1 Then Exit Sub
        rowNum = rowNum + own.Count
    Next d
    deptLast = rowNum - 1
    If deptLast > upperEnd Then deptLast = upperEnd
    If deptLast < 2 Then Exit Sub
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    On Error Resume Next
    For c = deptCol To catCol - 1
        ws.Range(ws.Cells(2, c), ws.Cells(upperEnd, c)).UnMerge
    Next c
    Err.Clear
    On Error GoTo 0
    ' 先清 N+1 内旧部门/类别字，再按配置顺序写入（月周格不动）。
    For r = 2 To upperEnd
        ws.Cells(r, deptCol).ClearContents
        ws.Cells(r, catCol).ClearContents
        If catCol > deptCol + 1 Then
            For c = deptCol + 1 To catCol - 1
                ws.Cells(r, c).ClearContents
            Next c
        End If
    Next r
    For i = 0 To gCount - 1
        rowNum = 2 + i
        If rowNum > upperEnd Then Exit For
        ws.Cells(rowNum, catCol).Value = 第几个(groups, i)
        If i = 0 Then ws.Cells(rowNum, deptCol).Value = "集团"
    Next i
    blockEnd = 1 + gCount
    If blockEnd > upperEnd Then blockEnd = upperEnd
    If gCount >= 1 And blockEnd >= 2 Then
        排上部样式 ws, 2, blockEnd, deptCol, catCol, lastCol, totalCol, remarkCol, headerRow, "集团"
    End If
    rowNum = 2 + gCount
    For d = 0 To nCount - 1
        Set own = 部门自己的类别(d, depts)
        blockStart = rowNum
        For i = 1 To own.Count
            If rowNum > upperEnd Then Exit For
            ws.Cells(rowNum, catCol).Value = CStr(own(i))
            If i = 1 Then ws.Cells(rowNum, deptCol).Value = 第几个(deptNames, d)
            rowNum = rowNum + 1
        Next i
        blockEnd = rowNum - 1
        If blockEnd > upperEnd Then blockEnd = upperEnd
        If blockStart <= upperEnd And blockEnd >= blockStart Then
            排上部样式 ws, blockStart, blockEnd, deptCol, catCol, lastCol, totalCol, remarkCol, headerRow, 第几个(deptNames, d)
        End If
        If rowNum > upperEnd Then Exit For
    Next d
    清上部残留 ws, headerRow, deptLast, catCol, lastCol, totalCol, remarkCol
    Application.DisplayAlerts = alerts
End Sub

' 上部合计只改字体、对齐、边框和底色（生成产销：白 / 强调暖底）。
' 合并格只刷左上角，不拆合并不改字。
Private Sub 排上部格式不改字(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal deptCol As Long, ByVal catCol As Long, ByVal lastCol As Long, _
    ByVal totalCol As Long, ByVal remarkCol As Long, ByVal headerRow As Long)
    Dim r As Long
    Dim c As Long
    Dim label As String
    Dim accent As Boolean
    Dim target As Range
    Dim fill As Long
    If r2 < r1 Or r1 < 2 Or catCol < 1 Or lastCol < 1 Then Exit Sub
    For r = r1 To r2
        On Error Resume Next
        ws.Rows(r).RowHeight = 18
        Err.Clear
        On Error GoTo 0
        label = Trim$(CStr(ws.Cells(r, catCol).Text))
        accent = 上部要强调(label)
        For c = 1 To lastCol
            If c = remarkCol Then GoTo NextUpperCol
            Set target = 可刷格(ws.Cells(r, c))
            If target Is Nothing Then GoTo NextUpperCol
            fill = RGB(255, 255, 255)
            If accent And (c = catCol Or c = totalCol Or 是月列(ws, headerRow, c) Or 是周列(ws, headerRow, c)) Then
                fill = RGB(255, 250, 245)
            End If
            On Error Resume Next
            With target
                .Font.Name = "微软雅黑"
                .Font.Size = 10
                .Font.Bold = (c = catCol)
                .Font.Color = RGB(0, 0, 0)
                .HorizontalAlignment = xlCenter
                .VerticalAlignment = xlCenter
                .WrapText = True
                .Borders.LineStyle = xlContinuous
                .Borders.Weight = xlThin
                .Borders.Color = RGB(0, 0, 0)
                .Interior.Pattern = xlSolid
                .Interior.Color = fill
                If c = totalCol Or 是月列(ws, headerRow, c) Or 是周列(ws, headerRow, c) Then
                    .NumberFormat = "#,##0;-#,##0;""-"""
                End If
            End With
            Err.Clear
            On Error GoTo 0
NextUpperCol:
        Next c
    Next r
End Sub

Private Sub 刷一套信息格式(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal r1 As Long, ByVal r2 As Long, ByVal catCol As Long)
    Dim c As Long
    Dim title As String
    Dim yieldCol As Long
    If r2 < r1 Or catCol < 2 Then Exit Sub
    yieldCol = 0
    For c = 1 To catCol - 1
        title = 表头文本(ws, header, c)
        If title = "Total良率" Then yieldCol = c
    Next c
    If r2 = r1 Then
        For c = 1 To catCol - 1
            title = 表头文本(ws, header, c)
            If title = "Total良率" Then
                铺样式 ws.Cells(r1, c), "产销良率"
            ElseIf 是项目信息列(title) Then
                铺样式 ws.Cells(r1, c), "产销项目信息"
            End If
        Next c
        Exit Sub
    End If
    假合并一段 ws, r1, r2, catCol, yieldCol
End Sub

' 旧入口。格式统一走⑩，宏列表不显示。
Public Sub 批量统一单元格(Optional ByVal 占位 As Byte)
    样式格式刷
End Sub

' 按配置建分厂表，再在这些表上写数量公式。
' 不调用刷新、校验、提交手改。写完后整理格式交给⑩同一套，分厂项目信息列再单独假合并。
Public Sub 生成产销(Optional ByVal 占位 As Byte)
    If Not 宏是最新("生成产销") Then Exit Sub
    Dim made As Long
    Dim blocks As Long
    Dim skipped As Long
    Dim n As Long
    Dim nPlant As Long
    Dim ws As Worksheet
    Dim msg As String
    Dim nRef As Long
    Dim tAll As Single
    Dim t0 As Single
    Dim tPlant As Single
    Dim 耗时串 As String
    Dim 写公式明细 As String
    Dim 假合并明细 As String
    Dim fmtMsg As String
    Dim resultBody As String
    Dim oneDetail As String

    If 生成进行中 Then
        计算方式设为自动
        Exit Sub
    End If
    生成进行中 = True
    只写起始行 = 0
    tAll = Timer
    t0 = Timer
    If Not 读取配置(True) Then
        生成进行中 = False
        Exit Sub
    End If
    准备快查
    记格式步骤 "生成产销", "准备", t0, 耗时串
    On Error GoTo Clean
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.Calculation = xlCalculationManual
    开始进度 "生成产销", 1
    进度说 "正在检查项目表的废弃公式"
    nRef = 处理项目废弃公式()
    记格式步骤 "生成产销", "废弃公式", t0, 耗时串
    进度说 "正在整理要写入的套"
    填充分厂套 made, blocks, skipped
    记格式步骤 "生成产销", "填充分厂", t0, 耗时串
    进度说 "正在数分厂表，准备写公式"
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then nPlant = nPlant + 1
    Next ws
    进度延到 进度已做 + nPlant
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            tPlant = Timer
            oneDetail = ""
            进度说 "正在写公式 " & ws.Name
            n = n + 写分厂公式分项(ws, oneDetail)
            进度一步 ws.Name & " 公式已写完 " & Format$(格式耗时秒(tPlant), "0.0") & "s"
            If Len(写公式明细) > 0 Then 写公式明细 = 写公式明细 & vbCrLf
            写公式明细 = 写公式明细 & ws.Name & "=" & Format$(格式耗时秒(tPlant), "0.0") & "s"
            If Len(oneDetail) > 0 Then 写公式明细 = 写公式明细 & "（" & oneDetail & "）"
        End If
    Next ws
    记格式步骤 "生成产销", "写公式", t0, 耗时串
    进度说 "正在抄瓶颈物料到新表"
    抄新表瓶颈
    记格式步骤 "生成产销", "抄瓶颈", t0, 耗时串
    进度说 "正在写项目表瓶颈物料合计"
    n = n + 刷新项目瓶颈合计(本工作簿)
    记格式步骤 "生成产销", "项目瓶颈", t0, 耗时串
    进度说 "正在统一格式"
    fmtMsg = 执行批量统一格式(False)
    记格式步骤 "生成产销", "统一格式", t0, 耗时串
    进度说 "正在假合并分厂项目信息"
    假合并明细 = ④假合并各分厂带耗时()
    记格式步骤 "生成产销", "假合并", t0, 耗时串
    结束进度
    ' 收尾强制自动计算（不还原成进宏前的手动），公式立刻重算可见。
    计算方式设为自动
    记格式步骤 "生成产销", "重算", t0, 耗时串
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    resultBody = "已新建分厂 " & made & " 张，写入 " & blocks & " 套。" & vbCrLf & _
        "上部 Total 到第 " & (配置表头行 - 4) & " 行，其下两行空白。" & vbCrLf & _
        "表头在第 " & (配置表头行 - 1) & " 行和第 " & 配置表头行 & " 行，项目从第 " & 配置数据起 & " 行起。" & vbCrLf & _
        "已写入 " & n & " 个公式。"
    If skipped > 0 Then
        resultBody = resultBody & vbCrLf & "有 " & skipped & " 套没写明厂别，没有放进分厂。"
    End If
    If nRef > 0 Then
        resultBody = resultBody & vbCrLf & "项目表已处理 " & nRef & " 个含 #REF! 的废弃公式。"
    End If
    msg = 产销耗时报告(耗时串, tAll, 写公式明细, 假合并明细, fmtMsg, resultBody)
    生成进行中 = False
    弹出 msg, vbInformation, "生成产销"
    Exit Sub
Clean:
    生成进行中 = False
    只写起始行 = 0
    结束进度
    计算方式设为自动
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    弹出 "生成产销失败：" & Err.Description & vbCrLf & "停在：" & 最后一步, vbExclamation, "生成产销"
End Sub

' 弹窗最前面先出耗时：阶段合计 → 写公式分厂分项 → 假合并分项 → 统一格式各表 → 再写业务结果。
Private Function 产销耗时报告(ByVal 耗时串 As String, ByVal tAll As Single, _
    ByVal 写公式明细 As String, ByVal 假合并明细 As String, _
    ByVal fmtMsg As String, ByVal resultBody As String) As String
    Dim head As String
    head = "【耗时】" & 耗时串 & "｜共" & Format$(格式耗时秒(tAll), "0.0") & "s"
    If Len(写公式明细) > 0 Then
        head = head & vbCrLf & "写公式分项（周公式/月合计/差异/Total）：" & vbCrLf & 写公式明细
    End If
    If Len(假合并明细) > 0 Then
        head = head & vbCrLf & "假合并分项：" & vbCrLf & 假合并明细
    End If
    If Len(fmtMsg) > 0 Then
        head = head & vbCrLf & vbCrLf & fmtMsg
    End If
    产销耗时报告 = head & vbCrLf & vbCrLf & "【结果】" & vbCrLf & resultBody
End Function

' ④收尾：只处理分厂数据区项目信息列。⑩统一格式已对分厂补空行并假合并，这里再按套调用同一套假合并。
Private Sub ④假合并各分厂()
    Dim ignore As String
    ignore = ④假合并各分厂带耗时()
End Sub

' 与④假合并各分厂同一套，另外记下每张分厂的秒数和刷/跳过。
Private Function ④假合并各分厂带耗时() As String
    Dim ws As Worksheet
    Dim tPlant As Single
    Dim one As String
    Dim lines As String
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            If 进度开着 Then 进度说 ws.Name & " · 假合并项目信息…"
            tPlant = Timer
            one = 假合并一张表(ws)
            If Len(lines) > 0 Then lines = lines & vbCrLf
            lines = lines & ws.Name & "=" & Format$(格式耗时秒(tPlant), "0.0") & "s"
            If Len(one) > 0 Then lines = lines & "（" & one & "）"
        End If
    Next ws
    ④假合并各分厂带耗时 = lines
End Function

' 分厂、集团汇总共用：认出数据套后调用「假合并本表」，强制按套贴格式。
Private Function 假合并一张表(ByVal ws As Worksheet) As String
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim r As Long
    Dim n As Long
    Dim starts() As Long
    Dim ends() As Long
    Dim wasProtected As Boolean
    If ws Is Nothing Then Exit Function
    header = 找到表头(ws)
    If header < 1 Then Exit Function
    catCol = 表上类别列(ws, header)
    If catCol < 2 Then Exit Function
    deptCol = 找到列(ws, header, "部门")
    dataStart = header + 1
    If 配置数据起 > dataStart Then dataStart = 配置数据起
    lastR = 有限向上末行(ws, catCol, dataStart)
    If lastR > dataStart + 扫描行上限 Then lastR = dataStart + 扫描行上限
    If lastR >= dataStart Then
        For r = dataStart To lastR
            If 行含返修标记(ws, r, catCol, deptCol) _
                Or 是排序停行(格子文字(ws.Cells(r, catCol))) _
                Or 是排序停行(格子文字(ws.Cells(r, deptCol))) Then
                lastR = r - 1
                Exit For
            End If
        Next r
    End If
    If lastR < dataStart Then Exit Function
    n = 收集数据套起止(ws, dataStart, lastR, catCol, starts, ends)
    If n < 1 Then Exit Function
    wasProtected = ws.ProtectContents
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    On Error GoTo 0
    假合并一张表 = 假合并本表(ws, header, catCol, starts, ends, n, True)
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
        On Error GoTo 0
    End If
End Function

' 对照项目表和每张分厂表已有的套。两边都有就跳过。项目有、分厂没有就补套。项目没有、分厂有就删套。
' 不改对得上的套，也不新建还没有的分厂表。写完后整理格式交给⑩同一套。
' Optional：不进 Alt+F8，由 ②项目增删 调用。
Public Sub 项目增删实现(Optional ByVal 占位 As Byte)
    If Not 宏是最新("项目增删实现") Then Exit Sub
    Dim oldCalc As XlCalculation
    Dim project As Worksheet
    Dim want As Object
    Dim order As Collection
    Dim placed As Object
    Dim added As Long
    Dim removed As Long
    Dim missing As String
    Dim msg As String

    If Not 读取配置(True) Then Exit Sub
    准备快查
    只写起始行 = 0
    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    开始进度 "项目增删实现", 1
    Set project = 找到项目表()
    If project Is Nothing Then
        结束进度
        还原计算方式 oldCalc
        Application.EnableEvents = True
        Application.DisplayAlerts = True
        Application.ScreenUpdating = True
        弹出 "没有项目表。", vbExclamation, "项目增删实现"
        Exit Sub
    End If
    进度说 "正在对照项目表和分厂表"
    Set want = 项目套要去的厂(project, order)
    Set placed = CreateObject("Scripting.Dictionary")
    增减分厂套 project, want, order, placed, added, removed, missing
    只写起始行 = 0
    进度说 "正在统一格式"
    执行批量统一格式 False
    ' 信息列是 @。新套和⑩补空行写进去的 =项目! / =套首行 会当字显示。统一格式后再改回真公式。
    进度说 "正在把文本公式改回真公式"
    项目增删文本公式改回 本工作簿
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    If added = 0 And removed = 0 And Len(missing) = 0 Then
        msg = "项目和分厂已经一致。两边都有的套已跳过。"
    Else
        msg = "分厂补上 " & added & " 套，删掉 " & removed & " 套。" & vbCrLf & _
            "两边都有的套已跳过，数量没有改。"
    End If
    If Len(missing) > 0 Then
        msg = msg & vbCrLf & "这些厂还没有分厂表，没有新建：" & missing
    End If
    弹出 msg, vbInformation, "项目增删实现"
    Exit Sub
Clean:
    只写起始行 = 0
    结束进度
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.DisplayAlerts = True
    Application.ScreenUpdating = True
    弹出 "项目增删实现失败：" & Err.Description & vbCrLf & "停在：" & 最后一步, vbExclamation, "项目增删实现"
End Sub

' 项目增删收尾：⑩之后信息列已是 @。把当字的 =… 改回真公式，再刷回 @，格子里才会算出项目名。
' 拆分仍走「文本公式改回真公式」，这里不改那一套。
Private Sub 项目增删文本公式改回(ByVal wb As Workbook)
    Dim ws As Worksheet
    Dim area As Range
    Dim cell As Range
    Dim v As Variant
    Dim s As String
    Dim keepText As Boolean
    If wb Is Nothing Then Exit Sub
    For Each ws In wb.Worksheets
        If Not (名单含(配置项目表, Trim$(ws.Name)) Or 是分厂表(ws) Or 是集团汇总表(ws.Name)) Then GoTo NextAddDelTextWs
        Set area = Nothing
        On Error Resume Next
        Set area = ws.UsedRange.SpecialCells(xlCellTypeConstants, xlTextValues)
        Err.Clear
        On Error GoTo 0
        If area Is Nothing Then GoTo NextAddDelTextWs
        For Each cell In area.Cells
            v = cell.Value2
            If VarType(v) <> vbString Then GoTo NextAddDelTextCell
            s = CStr(v)
            If Left$(s, 1) <> "=" Then GoTo NextAddDelTextCell
            keepText = False
            On Error Resume Next
            keepText = (CStr(cell.NumberFormat) = "@")
            Err.Clear
            On Error GoTo 0
            格子去掉文本格式 cell
            On Error Resume Next
            cell.Formula2 = s
            If Err.Number <> 0 Then
                Err.Clear
                cell.Formula = s
            End If
            If keepText Then cell.NumberFormat = "@"
            Err.Clear
            On Error GoTo 0
NextAddDelTextCell:
        Next cell
NextAddDelTextWs:
    Next ws
End Sub

' 把当前工作簿按网页「上传手改」入库。不改格子，不把公式收成数值。
' 一个确认窗：用户（可下拉）、月份输入框（默认本月）、说明、三个按钮。
' 若本机不能建窗体，再退回「选人 / 填月份 / 三按钮」旧流程。上传并定版会在入手改区之后再定版。
Public Sub 提交手改实现(Optional ByVal 占位 As Byte)
    If Not 宏是最新("提交手改实现") Then Exit Sub
    Dim period As String
    Dim userName As String
    Dim names As Collection
    Dim folder As String
    Dim copyPath As String
    Dim fileName As String
    Dim answer As String
    Dim msg As String
    Dim choice As Long
    Dim alsoConfirm As Boolean
    Dim fileId As Long
    Dim confirmAnswer As String

    If Not 读取配置(True) Then Exit Sub
    Set names = 项目表上的人()
    If names Is Nothing Or names.Count = 0 Then Exit Sub
    period = Format$(Date, "yyyy-mm")
    userName = ""
    choice = 弹出提交手改确认(names, period, userName)
    If choice <> vbYes And choice <> vbNo Then
        弹出 "已取消，没有上传到手改区。", vbInformation, "提交手改实现"
        Exit Sub
    End If
    period = 规范年月(period)
    If Len(period) = 0 Or Len(userName) = 0 Then
        弹出 "月份或用户不对。月份请按年-月填写，例如 2026-12。", vbExclamation, "提交手改实现"
        Exit Sub
    End If
    alsoConfirm = (choice = vbYes)
    fileName = 本工作簿.Name
    If Len(fileName) = 0 Then fileName = "手改产销表.xlsm"
    If LCase$(Right$(fileName, 5)) <> ".xlsm" And LCase$(Right$(fileName, 5)) <> ".xlsx" And LCase$(Right$(fileName, 4)) <> ".xls" Then
        fileName = fileName & ".xlsm"
    End If
    folder = Environ$("TEMP")
    If Len(folder) = 0 Then folder = Environ$("TMP")
    copyPath = folder & "\mps-hand-" & Format$(Now, "yyyymmddhhnnss") & ".xlsm"
    On Error GoTo Clean
    If alsoConfirm Then
        开始进度 "提交手改实现", 3
    Else
        开始进度 "提交手改实现", 2
    End If
    Application.DisplayAlerts = False
    进度说 "正在另存副本"
    本工作簿.SaveCopyAs copyPath
    Application.DisplayAlerts = True
    进度一步 "正在上传"
    answer = 上传手改副本(copyPath, fileName, period, userName)
    On Error Resume Next
    Kill copyPath
    copyPath = ""
    On Error GoTo Clean
    msg = 抽出Json消息(answer)
    If Len(msg) = 0 Then msg = answer
    If Not 是成功返回(answer) Then
        结束进度
        弹出 "上传失败：" & msg, vbExclamation, "提交手改实现"
        Exit Sub
    End If
    If Not alsoConfirm Then
        结束进度
        弹出 msg & vbCrLf & "已按用户 " & userName & " 上传到 " & period & "。", vbInformation, "提交手改实现"
        Exit Sub
    End If
    fileId = 抽出Json整数(answer, "file_id")
    If fileId < 1 Then
        结束进度
        弹出 "已上传到手改区，但没有拿到文件号，没有定版。" & vbCrLf & msg, vbExclamation, "提交手改实现"
        Exit Sub
    End If
    进度一步 "正在定版"
    confirmAnswer = 定版手改(fileId, userName)
    msg = 抽出Json消息(confirmAnswer)
    If Len(msg) = 0 Then msg = confirmAnswer
    结束进度
    If 是成功返回(confirmAnswer) Then
        弹出 "已按用户 " & userName & " 上传到 " & period & "，并已定版。", vbInformation, "提交手改实现"
    Else
        弹出 "已上传到手改区，定版没有完成：" & vbCrLf & msg, vbExclamation, "提交手改实现"
    End If
    Exit Sub
Clean:
    结束进度
    Application.DisplayAlerts = True
    On Error Resume Next
    If Len(copyPath) > 0 Then Kill copyPath
    On Error GoTo 0
    弹出 "提交手改实现失败：" & Err.Description, vbExclamation, "提交手改实现"
End Sub

' 收成 yyyy-mm。认 2027-01、2027-1、2027/1、2027年1月。认不出返回空。
Private Function 规范年月(ByVal raw As String) As String
    Dim t As String
    Dim p As Long
    Dim ys As String
    Dim ms As String
    Dim y As Long
    Dim m As Long
    t = Trim$(raw)
    t = Replace$(t, " ", "")
    t = Replace$(t, "年", "-")
    t = Replace$(t, "月", "")
    t = Replace$(t, "/", "-")
    p = InStr(t, "-")
    If p <> 5 Then Exit Function
    ys = Left$(t, p - 1)
    ms = Mid$(t, p + 1)
    If Len(ms) < 1 Or Len(ms) > 2 Then Exit Function
    If Not 全是数字(ys) Or Not 全是数字(ms) Then Exit Function
    y = CLng(ys)
    m = CLng(ms)
    If y < 2000 Or y > 2100 Or m < 1 Or m > 12 Then Exit Function
    规范年月 = Format$(DateSerial(y, m, 1), "yyyy-mm")
End Function

Private Function 全是数字(ByVal s As String) As Boolean
    Dim i As Long
    If Len(s) = 0 Then Exit Function
    For i = 1 To Len(s)
        If Mid$(s, i, 1) < "0" Or Mid$(s, i, 1) > "9" Then Exit Function
    Next i
    全是数字 = True
End Function

Private Function 上传手改副本(ByVal copyPath As String, ByVal fileName As String, ByVal period As String, ByVal userName As String) As String
    Dim http As Object
    Dim stm As Object
    Dim boundary As String
    Dim head As String
    Dim tail As String
    Dim body As Variant

    boundary = "----MpsHand" & Format$(Now, "yyyymmddhhnnss")
    head = "--" & boundary & vbCrLf _
        & "Content-Disposition: form-data; name=""period""" & vbCrLf & vbCrLf _
        & period & vbCrLf _
        & "--" & boundary & vbCrLf _
        & "Content-Disposition: form-data; name=""fileName""" & vbCrLf & vbCrLf _
        & fileName & vbCrLf _
        & "--" & boundary & vbCrLf _
        & "Content-Disposition: form-data; name=""file""; filename=""hand.xlsm""" & vbCrLf _
        & "Content-Type: application/vnd.ms-excel.sheet.macroEnabled.12" & vbCrLf & vbCrLf
    tail = vbCrLf & "--" & boundary & "--" & vbCrLf
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.Write 文字成Utf8(head)
    stm.Write 读文件字节(copyPath)
    stm.Write 文字成Utf8(tail)
    stm.Position = 0
    body = stm.Read
    stm.Close
    Set http = CreateObject("MSXML2.XMLHTTP")
    http.Open "POST", 接口根() & "/model-prod-sales/upload-rollup-source", False
    http.setRequestHeader "Content-Type", "multipart/form-data; boundary=" & boundary
    http.setRequestHeader "X-Mps-User", 头里的用户名(userName)
    http.send body
    上传手改副本 = CStr(http.Status) & vbLf & CStr(http.responseText)
End Function

' 把本簿副本交给本机后端，记成这个人项目信息区的新一版。
Private Function 上传项目信息(ByVal copyPath As String, ByVal userName As String) As String
    Dim http As Object
    Dim stm As Object
    Dim boundary As String
    Dim head As String
    Dim tail As String
    Dim body As Variant

    boundary = "----MpsSuite" & Format$(Now, "yyyymmddhhnnss")
    head = "--" & boundary & vbCrLf _
        & "Content-Disposition: form-data; name=""file""; filename=""project.xlsm""" & vbCrLf _
        & "Content-Type: application/vnd.ms-excel.sheet.macroEnabled.12" & vbCrLf & vbCrLf
    tail = vbCrLf & "--" & boundary & "--" & vbCrLf
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.Write 文字成Utf8(head)
    stm.Write 读文件字节(copyPath)
    stm.Write 文字成Utf8(tail)
    stm.Position = 0
    body = stm.Read
    stm.Close
    Set http = CreateObject("MSXML2.XMLHTTP")
    http.Open "POST", 接口根() & "/model-prod-sales/my-suites/import-from-macro", False
    http.setRequestHeader "Content-Type", "multipart/form-data; boundary=" & boundary
    http.setRequestHeader "X-Mps-User", 头里的用户名(userName)
    http.send body
    上传项目信息 = CStr(http.Status) & vbLf & CStr(http.responseText)
End Function

' 只读项目表「RD/智禾 PC」。列没有或一个人都没有时，这里直接说明并返回空集合。
Private Function 项目表上的人(Optional ByVal 标题 As String) As Collection
    Dim project As Worksheet
    Dim names As Collection
    Dim header As Long
    Dim pcCol As Long
    Dim lastR As Long
    Dim r As Long
    Set names = New Collection
    Set 项目表上的人 = names
    If Len(标题) = 0 Then 标题 = "提交手改实现"
    Set project = 找到项目表()
    If project Is Nothing Then
        弹出 "没有项目表，不能选择上传用户。", vbExclamation, 标题
        Exit Function
    End If
    header = 找到表头(project)
    pcCol = 0
    If header > 0 Then pcCol = 找到列(project, header, "RD/智禾 PC")
    If pcCol < 1 Then
        弹出 "项目表找不到「RD/智禾 PC」，不能选择上传用户。", vbExclamation, 标题
        Exit Function
    End If
    lastR = project.Cells(project.Rows.Count, pcCol).End(xlUp).Row
    If lastR <= header Then
        弹出 "项目表的「RD/智禾 PC」是空的，不能选择上传用户。", vbExclamation, 标题
        Exit Function
    End If
    For r = header + 1 To lastR
        收不重复 names, 引用到项目的字(project.Cells(r, pcCol), project)
    Next r
    If names.Count = 0 Then
        弹出 "项目表的「RD/智禾 PC」是空的，不能选择上传用户。", vbExclamation, 标题
    End If
End Function

' 一个确认窗：用户下拉、月份输入框（默认本月）、说明、三按钮。
' 需信任「VBA 工程对象模型」；做不到时退回旧的选人+月份+三按钮。
Private Function 弹出提交手改确认(ByVal names As Collection, ByRef period As String, ByRef userName As String) As Long
    Dim proj As Object
    Dim comp As Object
    Dim code As Object
    Dim ctl As Object
    Dim uf As Object
    Dim formName As String
    Dim i As Long
    Dim n As Long
    Dim lines As String
    Dim ok As Boolean

    弹出提交手改确认 = vbCancel
    手改窗选择 = vbCancel
    手改窗月份 = period
    手改窗用户 = ""
    If names Is Nothing Or names.Count = 0 Then Exit Function
    On Error GoTo FallBack
    Set proj = 本工作簿.VBProject
    formName = "MpsHand" & Format$((CLng(Timer * 100) Mod 100000), "00000")
    Set comp = proj.VBComponents.Add(3)
    comp.Name = formName
    On Error GoTo CleanForm
    With comp.Properties
        .Item("Caption").Value = "确认提交手改"
        .Item("Width").Value = 340
        .Item("Height").Value = 176
    End With
    Set ctl = comp.Designer.Controls.Add("Forms.Label.1", "lblUser", True)
    ctl.Caption = "用户："
    ctl.Left = 12: ctl.Top = 10: ctl.Width = 300: ctl.Height = 16
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.ComboBox.1", "cboUser", True)
    ctl.Left = 12: ctl.Top = 28: ctl.Width = 300: ctl.Height = 20
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.Label.1", "lblPeriod", True)
    ctl.Caption = "上传月份（年-月，可改，例如 2026-12）："
    ctl.Left = 12: ctl.Top = 56: ctl.Width = 300: ctl.Height = 16
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 10
    Set ctl = comp.Designer.Controls.Add("Forms.TextBox.1", "txtPeriod", True)
    ctl.Left = 12: ctl.Top = 74: ctl.Width = 160: ctl.Height = 22
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 11
    ctl.Text = period
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnYes", True)
    ctl.Caption = "上传并定版"
    ctl.Left = 12: ctl.Top = 110: ctl.Width = 96: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnNo", True)
    ctl.Caption = "仅上传"
    ctl.Left = 116: ctl.Top = 110: ctl.Width = 96: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    Set ctl = comp.Designer.Controls.Add("Forms.CommandButton.1", "btnCancel", True)
    ctl.Caption = "取消上传"
    ctl.Left = 220: ctl.Top = 110: ctl.Width = 96: ctl.Height = 28
    ctl.Font.Name = "微软雅黑": ctl.Font.Size = 9
    lines = _
        "Private Sub btnYes_Click()" & vbCrLf & _
        "    MpsRefresh.手改窗选择 = 6" & vbCrLf & _
        "    MpsRefresh.手改窗月份 = Trim$(Me.Controls(""txtPeriod"").Text)" & vbCrLf & _
        "    MpsRefresh.手改窗用户 = CStr(Me.Controls(""cboUser"").Text)" & vbCrLf & _
        "    Me.Hide" & vbCrLf & _
        "End Sub" & vbCrLf & _
        "Private Sub btnNo_Click()" & vbCrLf & _
        "    MpsRefresh.手改窗选择 = 7" & vbCrLf & _
        "    MpsRefresh.手改窗月份 = Trim$(Me.Controls(""txtPeriod"").Text)" & vbCrLf & _
        "    MpsRefresh.手改窗用户 = CStr(Me.Controls(""cboUser"").Text)" & vbCrLf & _
        "    Me.Hide" & vbCrLf & _
        "End Sub" & vbCrLf & _
        "Private Sub btnCancel_Click()" & vbCrLf & _
        "    MpsRefresh.手改窗选择 = 2" & vbCrLf & _
        "    Me.Hide" & vbCrLf & _
        "End Sub" & vbCrLf & _
        "Private Sub UserForm_QueryClose(Cancel As Integer, CloseMode As Integer)" & vbCrLf & _
        "    If CloseMode = 0 Then" & vbCrLf & _
        "        Cancel = True" & vbCrLf & _
        "        MpsRefresh.手改窗选择 = 2" & vbCrLf & _
        "        Me.Hide" & vbCrLf & _
        "    End If" & vbCrLf & _
        "End Sub"
    Set code = comp.CodeModule
    n = code.CountOfLines
    code.InsertLines n + 1, lines
    Set uf = VBA.UserForms.Add(formName)
    For i = 1 To names.Count
        uf.Controls("cboUser").AddItem CStr(names(i))
    Next i
    uf.Controls("cboUser").ListIndex = 0
    If names.Count = 1 Then uf.Controls("cboUser").Enabled = False
    uf.Controls("txtPeriod").Text = period
    uf.Show
    ok = True
    period = 手改窗月份
    userName = 手改窗用户
    弹出提交手改确认 = 手改窗选择
CleanForm:
    On Error Resume Next
    If Not uf Is Nothing Then
        Unload uf
    End If
    If Not comp Is Nothing Then
        proj.VBComponents.Remove comp
    End If
    Err.Clear
    On Error GoTo 0
    If ok Then Exit Function
FallBack:
    On Error Resume Next
    If Not comp Is Nothing Then
        If Not proj Is Nothing Then proj.VBComponents.Remove comp
    End If
    Err.Clear
    On Error GoTo 0
    If names.Count = 1 Then
        userName = CStr(names(1))
    Else
        userName = 问上传给谁(names)
        If Len(userName) = 0 Then
            弹出提交手改确认 = vbCancel
            Exit Function
        End If
    End If
    period = Trim$(InputBox( _
        "用户：" & userName & vbCrLf & vbCrLf & _
        "请确认或修改上传月份（年-月，如 2026-12）。", _
        "确认提交手改", period))
    If Len(period) = 0 Then
        弹出提交手改确认 = vbCancel
        Exit Function
    End If
    弹出提交手改确认 = 问上传方式(period, userName)
End Function

' 一页只列十来个。0 翻到下一页，取消则不上传。标题和说明空着时，仍是提交手改那一句。
Private Function 问上传给谁(ByVal names As Collection, Optional ByVal 标题 As String, Optional ByVal 说明 As String) As String
    Dim page As Long
    Dim pages As Long
    Dim pageSize As Long
    Dim startAt As Long
    Dim i As Long
    Dim prompt As String
    Dim one As String
    Dim picked As Variant
    If names Is Nothing Or names.Count = 0 Then Exit Function
    If Len(标题) = 0 Then 标题 = "提交手改实现"
    pageSize = 12
    pages = (names.Count + pageSize - 1) \ pageSize
    page = 1
    Do
        startAt = (page - 1) * pageSize + 1
        If Len(说明) = 0 Then
            prompt = "先选上传给谁，输入序号。名单来自项目表的「RD/智禾 PC」，共 " & CStr(names.Count) & " 人。" & vbCrLf & _
                "点确定后，下一个框才是「上传并定版」「仅上传」「取消上传」。"
        Else
            prompt = 说明 & " 名单来自项目表的「RD/智禾 PC」，共 " & CStr(names.Count) & " 人。"
        End If
        If pages > 1 Then
            prompt = prompt & " 第 " & CStr(page) & "/" & CStr(pages) & " 页，输入 0 看下一页。"
        End If
        prompt = prompt & vbCrLf & vbCrLf
        For i = startAt To names.Count
            If i >= startAt + pageSize Then Exit For
            one = Replace$(Replace$(CStr(names(i)), vbCr, " "), vbLf, " ")
            prompt = prompt & CStr(i) & "  " & one & vbCrLf
        Next i
        picked = Application.InputBox(prompt, 标题, Type:=1)
        If VarType(picked) = vbBoolean Then Exit Function
        If pages > 1 And picked = 0 Then
            page = page + 1
            If page > pages Then page = 1
        ElseIf picked >= 1 And picked <= names.Count And picked = Int(picked) Then
            问上传给谁 = CStr(names(CLng(picked)))
            Exit Function
        Else
            弹出 "没有这个序号。", vbExclamation, 标题
        End If
    Loop
End Function

' 6 = 上传并定版，7 = 仅上传，2 = 取消上传。按钮文字由任务对话框直接给出。
' 月份已在上一框确认；这里只选怎么传。
Private Function 问上传方式(ByVal period As String, ByVal userName As String) As Long
    Dim prompt As String
    Dim picked As Long
    prompt = "月份：" & period & vbCrLf & _
        "用户：" & userName & vbCrLf & vbCrLf & _
        "上传并定版：先入手改区，再定版。" & vbCrLf & _
        "仅上传：只入手改区。" & vbCrLf & _
        "取消上传：这次不传。"
    picked = 弹出三个按钮("提交手改实现", "选择上传方式", prompt)
    If picked = vbYes Or picked = vbNo Or picked = vbCancel Then
        问上传方式 = picked
        Exit Function
    End If
    On Error Resume Next
    Application.Interactive = True
    Application.ScreenUpdating = True
    本工作簿.Activate
    DoEvents
    On Error GoTo 问完
    手改按钮已改 = False
    手改钩子 = SetWindowsHookEx(5, AddressOf 手改按钮钩子, 0, GetCurrentThreadId())
    问上传方式 = MsgBox(prompt & vbCrLf & vbCrLf & _
        "若按钮仍是「是 / 否 / 取消」：是=上传并定版，否=仅上传，取消=取消上传。", _
        vbYesNoCancel + vbQuestion + vbDefaultButton2, "选择上传方式")
问完:
    If 手改钩子 <> 0 Then
        UnhookWindowsHookEx 手改钩子
        手改钩子 = 0
    End If
End Function

' 64 位任务对话框按 1 字节对齐，不能用 VBA 的 Type。按钮号沿用是=6、否=7、取消=2。
Private Function 弹出三个按钮(ByVal title As String, ByVal heading As String, ByVal content As String) As Long
    Dim btns() As Byte
    Dim cfg() As Byte
    Dim capYes As String
    Dim capNo As String
    Dim capCancel As String
    Dim button As Long
    Dim radio As Long
    Dim verify As Long
    Dim hr As Long
    capYes = "上传并定版"
    capNo = "仅上传"
    capCancel = "取消上传"
    ReDim btns(0 To 35)
    放入长 btns, 0, 6
    放入指针 btns, 4, StrPtr(capYes)
    放入长 btns, 12, 7
    放入指针 btns, 16, StrPtr(capNo)
    放入长 btns, 24, 2
    放入指针 btns, 28, StrPtr(capCancel)
    ReDim cfg(0 To 159)
    放入长 cfg, 0, 160
    放入指针 cfg, 4, Application.Hwnd
    放入长 cfg, 20, 8
    放入指针 cfg, 28, StrPtr(title)
    放入指针 cfg, 44, StrPtr(heading)
    放入指针 cfg, 52, StrPtr(content)
    放入长 cfg, 60, 3
    放入指针 cfg, 64, VarPtr(btns(0))
    放入长 cfg, 72, 7
    On Error GoTo 失败
    hr = TaskDialogIndirect(VarPtr(cfg(0)), button, radio, verify)
    If hr <> 0 Then Exit Function
    弹出三个按钮 = button
    Exit Function
失败:
End Function

Private Sub 放入长(ByRef buf() As Byte, ByVal pos As Long, ByVal value As Long)
    搬内存 buf(pos), value, 4
End Sub

Private Sub 放入指针(ByRef buf() As Byte, ByVal pos As Long, ByVal value As LongPtr)
    搬内存 buf(pos), value, 8
End Sub

Private Function 手改按钮钩子(ByVal nCode As Long, ByVal wParam As LongPtr, ByVal lParam As LongPtr) As LongPtr
    Dim h As LongPtr
    h = 手改钩子
    If nCode = 5 Then
        On Error Resume Next
        If 窗口标题(wParam) = "提交手改实现" Then
            排手改按钮 wParam
            If 手改按钮已改 And h <> 0 Then
                UnhookWindowsHookEx h
                手改钩子 = 0
            End If
        End If
        On Error GoTo 0
    End If
    手改按钮钩子 = CallNextHookEx(h, nCode, wParam, lParam)
End Function

Private Function 窗口标题(ByVal hWnd As LongPtr) As String
    Dim buf As String
    Dim n As Long
    If hWnd = 0 Then Exit Function
    buf = String$(256, 0)
    n = GetWindowTextW(hWnd, StrPtr(buf), 256)
    If n > 0 Then 窗口标题 = Left$(buf, n)
End Function

Private Function 按钮本义(ByVal cap As String) As String
    Dim t As String
    Dim p As Long
    t = Trim$(Replace$(cap, "&", ""))
    p = InStr(t, "(")
    If p > 1 Then t = Trim$(Left$(t, p - 1))
    按钮本义 = t
End Function

Private Sub 排手改按钮(ByVal dlg As LongPtr)
    Dim yesH As LongPtr
    Dim noH As LongPtr
    Dim cancelH As LongPtr
    Dim dlgRc As 手改矩形
    Dim btnRc As 手改矩形
    Dim pt As 手改点
    Dim hdc As LongPtr
    Dim scale As Double
    Dim y As Long
    Dim h As Long
    Dim w1 As Long
    Dim w2 As Long
    Dim w3 As Long
    Dim gap As Long
    Dim x As Long
    Dim clientRight As Long
    yesH = GetDlgItem(dlg, 6)
    noH = GetDlgItem(dlg, 7)
    cancelH = GetDlgItem(dlg, 2)
    If yesH = 0 Or noH = 0 Or cancelH = 0 Then 按文字找按钮 dlg, yesH, noH, cancelH
    If yesH = 0 Or noH = 0 Or cancelH = 0 Then Exit Sub
    SetWindowTextW yesH, StrPtr("上传并定版")
    SetWindowTextW noH, StrPtr("仅上传")
    SetWindowTextW cancelH, StrPtr("取消上传")
    手改按钮已改 = True
    scale = 1
    hdc = GetDC(0)
    If hdc <> 0 Then
        scale = GetDeviceCaps(hdc, 88) / 96
        ReleaseDC 0, hdc
    End If
    If scale < 1 Then scale = 1
    GetWindowRect yesH, btnRc
    pt.x = btnRc.Left
    pt.y = btnRc.Top
    ScreenToClient dlg, pt
    y = pt.y
    h = btnRc.Bottom - btnRc.Top
    If h < 10 Then h = CLng(24 * scale)
    w1 = CLng(112 * scale)
    w2 = CLng(80 * scale)
    w3 = CLng(92 * scale)
    gap = CLng(8 * scale)
    GetWindowRect dlg, dlgRc
    pt.x = dlgRc.Right
    pt.y = dlgRc.Top
    ScreenToClient dlg, pt
    clientRight = pt.x
    x = clientRight - CLng(12 * scale) - w3
    SetWindowPos cancelH, 0, x, y, w3, h, &H4
    x = x - gap - w2
    SetWindowPos noH, 0, x, y, w2, h, &H4
    x = x - gap - w1
    If x < CLng(8 * scale) Then x = CLng(8 * scale)
    SetWindowPos yesH, 0, x, y, w1, h, &H4
End Sub

Private Sub 按文字找按钮(ByVal dlg As LongPtr, ByRef yesH As LongPtr, ByRef noH As LongPtr, ByRef cancelH As LongPtr)
    Dim h As LongPtr
    Dim plain As String
    h = GetWindow(dlg, 5)
    Do While h <> 0
        plain = 按钮本义(窗口标题(h))
        If plain = "是" Or plain = "Yes" Or plain = "上传并定版" Then
            yesH = h
        ElseIf plain = "否" Or plain = "No" Or plain = "仅上传" Then
            noH = h
        ElseIf plain = "取消" Or plain = "Cancel" Or plain = "取消上传" Then
            cancelH = h
        End If
        h = GetWindow(h, 2)
    Loop
End Sub

Private Function 定版手改(ByVal fileId As Long, ByVal userName As String) As String
    Dim http As Object
    Set http = CreateObject("MSXML2.XMLHTTP")
    http.Open "POST", 接口根() & "/model-prod-sales/confirm?fileId=" & CStr(fileId), False
    http.setRequestHeader "X-Mps-User", 头里的用户名(userName)
    http.setRequestHeader "Content-Type", "application/x-www-form-urlencoded"
    http.send "fileId=" & CStr(fileId)
    定版手改 = CStr(http.Status) & vbLf & CStr(http.responseText)
End Function

Private Function 是成功返回(ByVal raw As String) As Boolean
    是成功返回 = (InStr(1, raw, """code"":200", vbTextCompare) > 0 _
        Or InStr(1, raw, """code"": 200", vbTextCompare) > 0)
End Function

Private Function 抽出Json整数(ByVal raw As String, ByVal key As String) As Long
    Dim body As String
    Dim p As Long
    Dim i As Long
    Dim digits As String
    Dim ch As String
    p = InStr(1, raw, vbLf)
    If p > 0 Then body = Mid$(raw, p + 1) Else body = raw
    p = InStr(1, body, """" & key & """")
    If p = 0 Then Exit Function
    p = InStr(p, body, ":")
    If p = 0 Then Exit Function
    For i = p + 1 To Len(body)
        ch = Mid$(body, i, 1)
        If ch >= "0" And ch <= "9" Then
            digits = digits & ch
        ElseIf Len(digits) > 0 Then
            Exit For
        ElseIf ch <> " " And ch <> vbTab And ch <> vbCr And ch <> vbLf Then
            Exit Function
        End If
    Next i
    If Len(digits) = 0 Then Exit Function
    抽出Json整数 = CLng(digits)
End Function

' 请求头只能稳妥带 ASCII。中文名先变成 UTF-8 再百分号编码。
Private Function 头里的用户名(ByVal userName As String) As String
    Dim bytes() As Byte
    Dim i As Long
    Dim b As Long
    Dim out As String
    If Len(userName) = 0 Then Exit Function
    bytes = 文字成Utf8(userName)
    For i = LBound(bytes) To UBound(bytes)
        b = bytes(i)
        If (b >= 48 And b <= 57) Or (b >= 65 And b <= 90) Or (b >= 97 And b <= 122) _
            Or b = 45 Or b = 46 Or b = 95 Then
            out = out & Chr$(b)
        Else
            out = out & "%" & Right$("0" & Hex$(b), 2)
        End If
    Next i
    头里的用户名 = out
End Function

Private Function 文字成Utf8(ByVal text As String) As Byte()
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 2
    stm.Charset = "utf-8"
    stm.Open
    stm.WriteText text
    stm.Position = 0
    stm.Type = 1
    If stm.Size > 3 Then stm.Position = 3
    文字成Utf8 = stm.Read
    stm.Close
End Function

Private Function 读文件字节(ByVal path As String) As Byte()
    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 1
    stm.Open
    stm.LoadFromFile path
    读文件字节 = stm.Read
    stm.Close
End Function

Private Function 抽出Json消息(ByVal raw As String) As String
    Dim p As Long
    Dim q As Long
    Dim body As String

    p = InStr(1, raw, vbLf)
    If p > 0 Then body = Mid$(raw, p + 1) Else body = raw
    p = InStr(1, body, """message""")
    If p = 0 Then
        抽出Json消息 = Trim$(Left$(body, 500))
        Exit Function
    End If
    p = InStr(p, body, ":")
    If p = 0 Then
        抽出Json消息 = Trim$(Left$(body, 500))
        Exit Function
    End If
    p = InStr(p, body, """")
    If p = 0 Then
        抽出Json消息 = Trim$(Left$(body, 500))
        Exit Function
    End If
    q = InStr(p + 1, body, """")
    If q = 0 Then
        抽出Json消息 = 解开Json文字(Mid$(body, p + 1))
    Else
        抽出Json消息 = 解开Json文字(Mid$(body, p + 1, q - p - 1))
    End If
End Function

Private Function 解开Json文字(ByVal text As String) As String
    text = Replace(text, "\\", "\")
    text = Replace(text, "\""", """")
    text = Replace(text, "\n", vbCrLf)
    text = Replace(text, "\r", "")
    解开Json文字 = text
End Function

' 分厂：没有 RD返修时，在表底补两行（瓶颈投产-物料、模块产出），H 列写「RD返修」，部门写 RD。
' 上部月格汇总到表底（含返修）。返修段从第一个含「返修」的标记行开始。
' 瓶颈投产-物料只汇总标记行上方，再乘 (1-拆解率*返修率)。模块产出从第二个月起，用上一月同部门的瓶颈投产-物料乘良率。
' 分厂和集团汇总都补 RD返修两行。月列按表头认。1000_旧 仍用 1000 的系数。
' 集团汇总不再用一套默认系数重算，返修行等于各分厂同一条返修相加。
' ②刷新完后调用。
Private Function 执行返修公式() As String
    Dim params As Object
    Dim ws As Worksheet
    Dim lines As String
    Dim n As Long
    Dim result As String
    Dim own As Boolean

    own = Not 进度开着
    Set params = 解析返修参数()
    If own Then 开始进度 "写返修公式", 1
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            ' 被⑤包着时只用进度说，不进度一步，免得外层进度条提前满格。
            If own Then
                进度一步 "正在写返修公式 " & ws.Name
            Else
                进度说 "正在写返修公式 " & ws.Name
            End If
            result = 写一张返修公式(ws, params, False)
            lines = lines & ws.Name & "：" & result & vbCrLf
            n = n + 1
        End If
    Next ws
    If Len(集团表名) > 0 Then
        If Not own Then 进度说 "正在写返修公式 " & 集团表名
        result = 写指定表返修(集团表名, params, False)
        If Len(result) > 0 Then
            lines = lines & 集团表名 & "：" & result & vbCrLf
            n = n + 1
        End If
    End If
    If own Then 结束进度
    If n = 0 Then
        执行返修公式 = "没有可写返修公式的表。"
    Else
        执行返修公式 = "返修公式已写入。" & vbCrLf & lines
    End If
End Function

Private Function 写指定表返修(ByVal sheetName As String, ByVal params As Object, ByVal groupOnly As Boolean) As String
    Dim ws As Worksheet
    If Len(sheetName) = 0 Then Exit Function
    Set ws = Nothing
    On Error Resume Next
    Set ws = 本工作簿.Worksheets(sheetName)
    On Error GoTo 0
    If ws Is Nothing Then Exit Function
    If 是五百零一表(ws) Then Exit Function
    If 是分厂表(ws) Then Exit Function
    If 找到表头(ws) < 1 Then Exit Function
    进度说 "正在写返修公式 " & ws.Name
    写指定表返修 = 写一张返修公式(ws, params, groupOnly)
End Function

Private Function 解析返修参数() As Object
    Dim dict As Object
    Dim items() As String
    Dim parts() As String
    Dim i As Long
    Dim key As String
    Set dict = CreateObject("Scripting.Dictionary")
    items = Split(返修参数, ";")
    For i = LBound(items) To UBound(items)
        If Len(Trim$(items(i))) > 0 Then
            parts = Split(items(i), "|")
            If UBound(parts) >= 4 Then
                key = Trim$(parts(0)) & "|" & Trim$(parts(1))
                记入 dict, key, Trim$(parts(2)) & "," & Trim$(parts(3)) & "," & Trim$(parts(4))
            End If
        End If
    Next i
    Set 解析返修参数 = dict
End Function

Private Sub 取返修参数(ByVal params As Object, ByVal plant As String, ByVal dept As String, _
    ByRef p拆解 As String, ByRef p返修 As String, ByRef p良率 As String)
    Dim key As String
    Dim parts() As String
    p拆解 = "0.975"
    p返修 = "0.91"
    p良率 = "0.57"
    If params Is Nothing Then Exit Sub
    key = Trim$(plant) & "|" & Trim$(dept)
    If Not params.Exists(key) Then Exit Sub
    parts = Split(CStr(params(key)), ",")
    If UBound(parts) < 2 Then Exit Sub
    p拆解 = parts(0)
    p返修 = parts(1)
    p良率 = parts(2)
End Sub

Private Function 写一张返修公式(ByVal ws As Worksheet, ByVal params As Object, ByVal groupOnly As Boolean) As String
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim sumEnd As Long
    Dim r As Long
    Dim months() As Long
    Dim monthN As Long
    Dim bottleneck As String
    Dim outputName As String
    Dim hits As Object
    Dim dept As String
    Dim plant As String
    Dim wroteRepair As Boolean
    Dim addedRepair As Boolean
    Dim topLast As Long
    Dim deptAreaFirst As Long

    On Error GoTo 写返修失败
    If 是五百零一表(ws) Then
        写一张返修公式 = "5001 跳过"
        Exit Function
    End If
    header = 找到表头(ws)
    If header < 2 Then
        写一张返修公式 = "格式不符，跳过"
        Exit Function
    End If
    catCol = 找到列(ws, header, "类别")
    If catCol < 1 Then catCol = 找到列(ws, header, "业务分类")
    deptCol = 找到列(ws, header, "部门")
    If catCol < 1 Or deptCol < 1 Then
        写一张返修公式 = "格式不符，跳过"
        Exit Function
    End If
    dataStart = header + 1
    If 配置数据起 > dataStart Then dataStart = 配置数据起
    收集月列 ws, header, months, monthN
    If monthN < 1 Then
        写一张返修公式 = "没有月列，跳过"
        Exit Function
    End If
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row > lastR Then
        lastR = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
    End If
    If lastR > dataStart + 30000 Then lastR = dataStart + 30000
    If lastR < dataStart Then
        写一张返修公式 = "无数据，跳过"
        Exit Function
    End If
    ' 生成返修前：若标记夹在套中间，先挪到表底（不单独清中间），再算合计终点与补行。
    If Not groupOnly Then 返修行挪到底 ws, catCol, deptCol, dataStart
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row > lastR Then
        lastR = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
    End If
    If lastR > dataStart + 30000 Then lastR = dataStart + 30000
    If lastR < dataStart Then
        写一张返修公式 = "无数据，跳过"
        Exit Function
    End If
    sumEnd = lastR
    For r = dataStart To lastR
        If 行含返修标记(ws, r, catCol, deptCol) Then
            sumEnd = r - 1
            Exit For
        End If
    Next r
    If Not groupOnly Then addedRepair = 补RD返修两行(ws, catCol, deptCol, lastR)
    ' 集团块的部门名是「集团」，数据区没有这个部门。SUMIFS 对不上，第一套月格就是空的。
    ' 这一套改成把下面各部门上部同一类别加起来。量产、RD、智禾仍按数据区 SUMIFS。
    topLast = 上部末行(ws, header, catCol)
    deptAreaFirst = 0
    If topLast >= 2 Then
        For r = 2 To topLast
            If Len(合并格文字(ws.Cells(r, deptCol))) > 0 Then
                If Trim$(合并格文字(ws.Cells(r, deptCol))) <> "集团" Then
                    deptAreaFirst = r
                    Exit For
                End If
            End If
        Next r
    End If
    For r = 2 To header - 1
        If Not 上部要汇总(ws, r, catCol) Then GoTo NextUpperSum
        If Trim$(合并格文字(ws.Cells(r, deptCol))) = "集团" Then
            If deptAreaFirst > 0 And topLast >= deptAreaFirst Then
                写集团块月汇总 ws, r, catCol, months, monthN, deptAreaFirst, topLast
            End If
        Else
            ' 与写分厂上部同一对起止：返修前的数据末行，不用含返修行的 lastR。
            写上部月汇总 ws, r, catCol, deptCol, months, monthN, dataStart, sumEnd
        End If
NextUpperSum:
    Next r
    If groupOnly Then
        写一张返修公式 = "只写了上部汇总"
        Exit Function
    End If
    plant = 返修厂名(ws.Name)
    bottleneck = 分厂瓶颈名
    If Len(bottleneck) = 0 Then bottleneck = "瓶颈投产-物料"
    outputName = "模块产出"
    Set hits = CreateObject("Scripting.Dictionary")
    For r = sumEnd + 1 To lastR
        If InStr(1, Trim$(格子文字(ws.Cells(r, catCol))), bottleneck) > 0 Then
            dept = 返修部门名(合并格文字(ws.Cells(r, deptCol)))
            hits(dept) = r
            If 是集团汇总表(ws.Name) Then
                写集团返修月份 ws, r, header, months, monthN, bottleneck, dept
            Else
                写瓶颈返修 ws, r, catCol, deptCol, months, monthN, dataStart, sumEnd, params, plant, dept
            End If
            wroteRepair = True
        End If
    Next r
    For r = sumEnd + 1 To lastR
        If InStr(1, Trim$(格子文字(ws.Cells(r, catCol))), outputName) > 0 Then
            dept = 返修部门名(合并格文字(ws.Cells(r, deptCol)))
            If 是集团汇总表(ws.Name) Then
                写集团返修月份 ws, r, header, months, monthN, outputName, dept
            Else
                写模块返修 ws, r, months, monthN, params, plant, dept, hits
            End If
            wroteRepair = True
        End If
    Next r
    刷RD返修底色 ws, header, lastR
    If wroteRepair And addedRepair Then
        写一张返修公式 = "已补 RD返修两行，上部和返修已写"
    ElseIf wroteRepair Then
        写一张返修公式 = "上部和返修已写"
    Else
        写一张返修公式 = "只写了上部汇总"
    End If
    Exit Function
写返修失败:
    写一张返修公式 = "写入失败：" & Err.Description
    Err.Clear
    On Error GoTo 0
End Function

Private Function 上部要汇总(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long) As Boolean
    Dim text As String
    text = Trim$(合并格文字(ws.Cells(rowNum, catCol)))
    If Len(text) = 0 Then Exit Function
    If text = "类别" Or text = "业务分类" Or text = "部门" Then Exit Function
    上部要汇总 = True
End Function

Private Sub 收集月列(ByVal ws As Worksheet, ByVal header As Long, ByRef months() As Long, ByRef n As Long)
    Dim lastCol As Long
    Dim c As Long
    n = 0
    lastCol = 表头列数(ws)
    If lastCol < 1 Then lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastCol
        If 是月列(ws, header, c) Then
            n = n + 1
            ReDim Preserve months(1 To n)
            months(n) = c
        End If
    Next c
End Sub

Private Sub 清这些月格(ByVal ws As Worksheet, ByVal rowNum As Long, ByRef months() As Long, ByVal n As Long)
    Dim i As Long
    Dim cell As Range
    For i = 1 To n
        Set cell = ws.Cells(rowNum, months(i))
        If cell.MergeCells Then cell.MergeArea.UnMerge
        ws.Cells(rowNum, months(i)).ClearContents
    Next i
End Sub

' 集团块不加数据区。数据区部门是量产、RD、智禾，没有「集团」，SUMIFS 会对成 0。
Private Sub 写集团块月汇总(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long, _
    ByRef months() As Long, ByVal monthN As Long, ByVal deptFirst As Long, ByVal deptLast As Long)
    Dim i As Long
    Dim colLetter As String
    Dim catLetter As String
    Dim catAddr As String
    If deptLast < deptFirst Or monthN < 1 Then Exit Sub
    catLetter = 列字母(catCol)
    catAddr = 锚点地址(ws.Cells(rowNum, catCol))
    清这些月格 ws, rowNum, months, monthN
    For i = 1 To monthN
        colLetter = 列字母(months(i))
        格子去掉文本格式 ws.Cells(rowNum, months(i))
        ws.Cells(rowNum, months(i)).Formula = "=SUMIF(" & catLetter & deptFirst & ":" & catLetter & deptLast & "," _
            & catAddr & "," & colLetter & deptFirst & ":" & colLetter & deptLast & ")"
    Next i
End Sub

Private Sub 写上部月汇总(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long, _
    ByVal deptCol As Long, ByRef months() As Long, ByVal monthN As Long, _
    ByVal dataStart As Long, ByVal lastR As Long)
    Dim i As Long
    Dim colLetter As String
    Dim catLetter As String
    Dim deptLetter As String
    Dim catAddr As String
    Dim deptAddr As String
    catLetter = 列字母(catCol)
    deptLetter = 列字母(deptCol)
    catAddr = 锚点地址(ws.Cells(rowNum, catCol))
    deptAddr = 锚点地址(ws.Cells(rowNum, deptCol))
    清这些月格 ws, rowNum, months, monthN
    For i = 1 To monthN
        colLetter = 列字母(months(i))
        格子去掉文本格式 ws.Cells(rowNum, months(i))
        ws.Cells(rowNum, months(i)).Formula = "=SUMIFS(" & colLetter & "$" & dataStart & ":" & colLetter & "$" & lastR & _
            ",$" & catLetter & "$" & dataStart & ":$" & catLetter & "$" & lastR & "," & catAddr & _
            ",$" & deptLetter & "$" & dataStart & ":$" & deptLetter & "$" & lastR & "," & deptAddr & ")"
    Next i
End Sub

Private Sub 写瓶颈返修(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long, _
    ByVal deptCol As Long, ByRef months() As Long, ByVal monthN As Long, _
    ByVal dataStart As Long, ByVal sumEnd As Long, ByVal params As Object, _
    ByVal plant As String, ByVal dept As String)
    Dim i As Long
    Dim colLetter As String
    Dim catLetter As String
    Dim deptLetter As String
    Dim catAddr As String
    Dim deptAddr As String
    Dim p拆解 As String
    Dim p返修 As String
    Dim p良率 As String
    Dim sumifs As String
    If sumEnd < dataStart Then Exit Sub
    取返修参数 params, plant, dept, p拆解, p返修, p良率
    catLetter = 列字母(catCol)
    deptLetter = 列字母(deptCol)
    catAddr = 锚点地址(ws.Cells(rowNum, catCol))
    deptAddr = 返修部门条件(ws, rowNum, deptCol, dept)
    清这些月格 ws, rowNum, months, monthN
    For i = 1 To monthN
        colLetter = 列字母(months(i))
        sumifs = "SUMIFS(" & colLetter & "$" & dataStart & ":" & colLetter & "$" & sumEnd & _
            ",$" & catLetter & "$" & dataStart & ":$" & catLetter & "$" & sumEnd & "," & catAddr & _
            ",$" & deptLetter & "$" & dataStart & ":$" & deptLetter & "$" & sumEnd & "," & deptAddr & ")"
        格子去掉文本格式 ws.Cells(rowNum, months(i))
        ws.Cells(rowNum, months(i)).Formula = "=" & sumifs & "*(1-" & p拆解 & "*" & p返修 & ")"
    Next i
End Sub

Private Sub 写模块返修(ByVal ws As Worksheet, ByVal rowNum As Long, ByRef months() As Long, _
    ByVal monthN As Long, ByVal params As Object, ByVal plant As String, ByVal dept As String, ByVal hits As Object)
    Dim i As Long
    Dim p拆解 As String
    Dim p返修 As String
    Dim p良率 As String
    Dim srcRow As Long
    取返修参数 params, plant, dept, p拆解, p返修, p良率
    清这些月格 ws, rowNum, months, monthN
    If monthN < 1 Then Exit Sub
    If hits Is Nothing Then Exit Sub
    If Not hits.Exists(dept) Then Exit Sub
    srcRow = CLng(hits(dept))
    For i = 2 To monthN
        ws.Cells(rowNum, months(i)).Formula = "=" & 列字母(months(i - 1)) & srcRow & "*" & p良率
    Next i
End Sub

' 集团汇总的返修不重算系数。各分厂已经按自己的系数写好，这里只把同一条相加。
Private Sub 写集团返修月份(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal header As Long, _
    ByRef months() As Long, ByVal monthN As Long, ByVal catText As String, ByVal dept As String)
    Dim i As Long
    Dim plant As Worksheet
    Dim rowAt As Long
    Dim monthCol As Long
    Dim monthKey As String
    Dim parts As String
    Dim n As Long
    清这些月格 ws, rowNum, months, monthN
    For i = 1 To monthN
        monthKey = 表头文本(ws, header, months(i))
        parts = ""
        n = 0
        If Len(monthKey) <> 7 Then GoTo NextMonth
        For Each plant In 本工作簿.Worksheets
            If Not 是分厂表(plant) Then GoTo NextPlant
            rowAt = 厂别返修行(plant, catText, dept)
            monthCol = 同月列(plant, monthKey)
            If rowAt > 0 And monthCol > 0 Then
                If Len(parts) > 0 Then parts = parts & ","
                parts = parts & 引用表(plant.Name) & "!" & 列字母(monthCol) & rowAt
                n = n + 1
            End If
NextPlant:
        Next plant
        If n > 0 Then ws.Cells(rowNum, months(i)).Formula = "=SUM(" & parts & ")"
NextMonth:
    Next i
End Sub

Private Function 厂别返修行(ByVal plant As Worksheet, ByVal catText As String, ByVal dept As String) As Long
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim lastR As Long
    Dim r As Long
    Dim shown As String
    If plant Is Nothing Or Len(catText) = 0 Or Len(dept) = 0 Then Exit Function
    header = 找到表头(plant)
    catCol = 找到列(plant, header, "类别")
    If catCol = 0 Then catCol = 找到列(plant, header, "业务分类")
    deptCol = 找到列(plant, header, "部门")
    If header < 1 Or catCol < 1 Or deptCol < 1 Then Exit Function
    lastR = plant.Cells(plant.Rows.Count, catCol).End(xlUp).Row
    For r = 2 To lastR
        If StrComp(Trim$(格子文字(plant.Cells(r, catCol))), catText, vbTextCompare) <> 0 Then GoTo NextRow
        If Not 行含返修标记(plant, r, catCol, deptCol) Then GoTo NextRow
        shown = 返修部门名(合并格文字(plant.Cells(r, deptCol)))
        If StrComp(shown, dept, vbTextCompare) = 0 Then 厂别返修行 = r
NextRow:
    Next r
End Function

Private Function 返修厂名(ByVal sheetName As String) As String
    Dim base As String
    base = 厂别本名(sheetName)
    If Len(base) > 0 Then
        返修厂名 = base
    Else
        返修厂名 = Trim$(sheetName)
    End If
End Function

' 标记格上的「量产返修」对应参数里的「量产」。格子里已经是量产、RD、智禾则原样用。
Private Function 返修部门名(ByVal text As String) As String
    text = Trim$(text)
    If text = "量产返修" Then
        返修部门名 = "量产"
        Exit Function
    End If
    If text = "RD返修" Then
        返修部门名 = "RD"
        Exit Function
    End If
    If text = "智禾返修" Then
        返修部门名 = "智禾"
        Exit Function
    End If
    返修部门名 = text
End Function

' 部门格就是量产、RD、智禾时，条件指向该格。格里是「量产返修」这类标记时，改对数据区的部门名。
Private Function 返修部门条件(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal deptCol As Long, ByVal dept As String) As String
    Dim shown As String
    shown = Trim$(合并格文字(ws.Cells(rowNum, deptCol)))
    If shown = dept Then
        返修部门条件 = 锚点地址(ws.Cells(rowNum, deptCol))
    Else
        返修部门条件 = """" & dept & """"
    End If
End Function

' 表底没有「RD返修」时补两行。上一行类别是瓶颈投产-物料，下一行是模块产出。H 列写 RD返修，部门写 RD。
' 已经有 RD返修就不再补。两行整行刷深黄。分厂和集团汇总都走这里。
Private Function 补RD返修两行(ByVal ws As Worksheet, ByVal catCol As Long, ByVal deptCol As Long, _
    ByRef lastR As Long) As Boolean
    Dim r As Long
    Dim r1 As Long
    Dim r2 As Long
    Dim bottleneck As String
    If catCol < 1 Or lastR < 2 Then Exit Function
    For r = 2 To lastR
        If InStr(1, 格子文字(ws.Cells(r, 8)), "RD返修") > 0 Then Exit Function
        If deptCol > 0 Then
            If InStr(1, 格子文字(ws.Cells(r, deptCol)), "RD返修") > 0 Then Exit Function
        End If
    Next r
    bottleneck = 分厂瓶颈名
    If Len(bottleneck) = 0 Then bottleneck = "瓶颈投产-物料"
    r1 = lastR + 1
    r2 = lastR + 2
    写下返修标记 ws, r1, deptCol
    写下返修标记 ws, r2, deptCol
    写下格子 ws, r1, catCol, bottleneck
    写下格子 ws, r2, catCol, "模块产出"
    lastR = r2
    补RD返修两行 = True
End Function

Private Sub 写下返修标记(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal deptCol As Long)
    写下格子 ws, rowNum, 8, "RD返修"
    If deptCol > 0 And deptCol <> 8 Then 写下格子 ws, rowNum, deptCol, "RD"
End Sub

Private Sub 写下格子(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal colNum As Long, ByVal text As String)
    Dim cell As Range
    Set cell = ws.Cells(rowNum, colNum)
    If cell.MergeCells Then
        If cell.MergeArea.Row < rowNum Then Exit Sub
        cell.MergeArea.UnMerge
    End If
    ws.Cells(rowNum, colNum).Value = text
End Sub

' 深黄 #BF8F00，和生成时的 RD 返修行同一色。整行刷到表头最后一列。
Private Sub 刷RD返修底色(ByVal ws As Worksheet, ByVal header As Long, ByVal lastR As Long)
    Dim r As Long
    Dim lastCol As Long
    Dim paint As Range
    If header < 1 Or lastR < 2 Then Exit Sub
    lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 8 Then lastCol = 8
    For r = 2 To lastR
        If InStr(1, 格子文字(ws.Cells(r, 8)), "RD返修") = 0 Then GoTo NextPaint
        Set paint = ws.Range(ws.Cells(r, 1), ws.Cells(r, lastCol))
        paint.Interior.Pattern = xlSolid
        paint.Interior.Color = RGB(191, 143, 0)
NextPaint:
    Next r
End Sub

' 返修段从这一行开始。H 列、部门、类别里出现「返修」，或整行有量产返修、RD返修、智禾返修，都算。公式显示出来的字也算。
Private Function 行含返修标记(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long, ByVal deptCol As Long) As Boolean
    Dim c As Long
    Dim lastCol As Long
    Dim text As String
    text = Trim$(格子文字(ws.Cells(rowNum, 8)))
    If InStr(1, text, "返修") > 0 Then
        行含返修标记 = True
        Exit Function
    End If
    If deptCol > 0 Then
        text = Trim$(格子文字(ws.Cells(rowNum, deptCol)))
        If InStr(1, text, "返修") > 0 Then
            行含返修标记 = True
            Exit Function
        End If
    End If
    If catCol > 0 Then
        text = Trim$(格子文字(ws.Cells(rowNum, catCol)))
        If InStr(1, text, "返修") > 0 Then
            行含返修标记 = True
            Exit Function
        End If
    End If
    lastCol = 表头列数(ws)
    If lastCol < deptCol Then lastCol = deptCol
    If lastCol < catCol Then lastCol = catCol
    If lastCol > 40 Then lastCol = 40
    For c = 1 To lastCol
        text = Trim$(格子文字(ws.Cells(rowNum, c)))
        If text = "量产返修" Or text = "RD返修" Or text = "智禾返修" Then
            行含返修标记 = True
            Exit Function
        End If
    Next c
End Function

Private Function 锚点地址(ByVal cell As Range) As String
    If cell Is Nothing Then Exit Function
    If cell.MergeCells Then Set cell = cell.MergeArea.Cells(1, 1)
    锚点地址 = cell.Address(True, True)
End Function

' 按产销配置里的部门+速率顺序，整组搬动分厂表和集团汇总。不读「排序映射」表。
' 上部和返修行不参加排序。返修标记在第 8 列，不在部门或类别上。
' 返修行若夹在套中间，先挪到表底，再排上面的套。对不上的组排到最后，原来的先后不变。
' 排完再跑一遍②，把搬家弄断的 Total 汇总重新写上。
Public Sub 映射排序(Optional ByVal 占位 As Byte)
    If Not 宏是最新("映射排序") Then Exit Sub
    Dim depts As Collection
    Dim speeds As Collection
    Dim keys() As String
    Dim orders() As Long
    Dim mapCount As Long
    Dim ws As Worksheet
    Dim lines As String
    Dim n As Long
    Dim oldCalc As XlCalculation
    Dim result As String

    If Not 读取配置(True) Then Exit Sub
    准备快查
    Set depts = JsonStrings(配置正文, "sortDepts")
    Set speeds = JsonStrings(配置正文, "sortSpeeds")
    mapCount = 排好序的键(depts, speeds, keys, orders)
    If mapCount < 1 Then
        弹出 "产销配置里没有排序顺序。", vbExclamation, "映射排序"
        Exit Sub
    End If
    oldCalc = Application.Calculation
    On Error GoTo Clean
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    开始进度 "映射排序", 1
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            进度一步 "正在排序 " & ws.Name
            result = 排序一张表(ws, keys, orders, mapCount)
            lines = lines & ws.Name & "：" & result & vbCrLf
            n = n + 1
        End If
    Next ws
    If Len(集团表名) > 0 Then
        Set ws = Nothing
        On Error Resume Next
        Set ws = 本工作簿.Worksheets(集团表名)
        On Error GoTo Clean
        If Not ws Is Nothing Then
            If 找到表头(ws) > 0 Then
                进度一步 "正在排序 " & ws.Name
                result = 排序一张表(ws, keys, orders, mapCount)
                lines = lines & ws.Name & "：" & result & vbCrLf
                n = n + 1
            End If
        End If
    End If
    Application.CutCopyMode = False
    结束进度
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    还原计算方式 oldCalc
    If n = 0 Then
        弹出 "没有可排序的分厂表或集团汇总。", vbInformation, "映射排序"
        Exit Sub
    End If
    排序后刷新 = True
    刷新结果文字 = ""
    生成汇总
    If 排序后刷新 Then 排序后刷新 = False
    弹出 "排序完成。" & vbCrLf & vbCrLf & lines & vbCrLf & 刷新结果文字, vbInformation, "映射排序"
    Exit Sub
Clean:
    Application.CutCopyMode = False
    结束进度
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    还原计算方式 oldCalc
    弹出 "映射排序失败：" & Err.Description, vbExclamation, "映射排序"
End Sub

Private Function 排好序的键(ByVal depts As Collection, ByVal speeds As Collection, _
    ByRef keys() As String, ByRef orders() As Long) As Long
    Dim n As Long
    Dim i As Long
    Dim m As Long
    Dim key As String
    Dim seen As Boolean
    Dim j As Long
    n = 0
    If depts Is Nothing Or speeds Is Nothing Then Exit Function
    m = depts.Count
    If speeds.Count < m Then m = speeds.Count
    For i = 1 To m
        key = Trim$(CStr(depts(i))) & "|" & Trim$(CStr(speeds(i)))
        If key = "|" Then GoTo NextKey
        seen = False
        For j = 1 To n
            If keys(j) = key Then seen = True
        Next j
        If Not seen Then
            n = n + 1
            ReDim Preserve keys(1 To n)
            ReDim Preserve orders(1 To n)
            keys(n) = key
            orders(n) = i
        End If
NextKey:
    Next i
    排好序的键 = n
End Function

Private Function 排序一张表(ByVal ws As Worksheet, ByRef keys() As String, _
    ByRef orders() As Long, ByVal mapCount As Long) As String
    Dim header As Long
    Dim dataStart As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim speedCol As Long
    Dim lastR As Long
    Dim lastGroupR As Long
    Dim r As Long
    Dim text As String
    Dim starts() As Long
    Dim ends() As Long
    Dim weights() As Long
    Dim gCount As Long
    Dim currentStart As Long
    If 是五百零一表(ws) Then
        排序一张表 = "5001 跳过"
        Exit Function
    End If
    Dim i As Long
    Dim j As Long
    Dim matched As Long
    Dim blockStart As Long
    Dim totalRows As Long
    Dim copied As Long
    Dim hold As Long
    Dim tRow As Long
    Dim rCount As Long
    Dim need As Boolean
    Dim tmpW As Long
    Dim tmpS As Long
    Dim tmpE As Long
    Dim wasProtected As Boolean

    header = 找到表头(ws)
    If header < 1 Then
        排序一张表 = "格式不符，跳过"
        Exit Function
    End If
    dataStart = header + 1
    If 配置数据起 > dataStart Then dataStart = 配置数据起
    catCol = 找到列(ws, header, "类别")
    If catCol < 1 Then catCol = 找到列(ws, header, "业务分类")
    deptCol = 找到列(ws, header, "部门")
    speedCol = 找到列(ws, header, "速率")
    If catCol < 1 Or deptCol < 1 Or speedCol < 1 Then
        排序一张表 = "格式不符，跳过"
        Exit Function
    End If
    返修行挪到底 ws, catCol, deptCol, dataStart
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If lastR < dataStart Then
        排序一张表 = "无数据，跳过"
        Exit Function
    End If
    If lastR > dataStart + 30000 Then lastR = dataStart + 30000
    lastGroupR = lastR
    For r = dataStart To lastR
        If 行含返修标记(ws, r, catCol, deptCol) _
            Or 是排序停行(格子文字(ws.Cells(r, catCol))) _
            Or 是排序停行(格子文字(ws.Cells(r, deptCol))) Then
            lastGroupR = r - 1
            Exit For
        End If
    Next r
    If lastGroupR < dataStart Then
        排序一张表 = "无普通组，跳过"
        Exit Function
    End If
    gCount = 0
    currentStart = 0
    For r = dataStart To lastGroupR
        text = 格子文字(ws.Cells(r, catCol))
        If 是销售起(text) Then
            If currentStart > 0 Then
                gCount = gCount + 1
                ReDim Preserve starts(1 To gCount)
                ReDim Preserve ends(1 To gCount)
                ReDim Preserve weights(1 To gCount)
                starts(gCount) = currentStart
                ends(gCount) = r - 1
            End If
            currentStart = r
        End If
    Next r
    If currentStart > 0 Then
        gCount = gCount + 1
        ReDim Preserve starts(1 To gCount)
        ReDim Preserve ends(1 To gCount)
        ReDim Preserve weights(1 To gCount)
        starts(gCount) = currentStart
        ends(gCount) = lastGroupR
    End If
    If gCount < 1 Then
        排序一张表 = "未找到组，跳过"
        Exit Function
    End If
    blockStart = starts(1)
    matched = 0
    For i = 1 To gCount
        weights(i) = 排序权重(keys, orders, mapCount, _
            套上的部门速率(ws, starts(i), ends(i), deptCol, speedCol))
        If weights(i) < 99999 Then matched = matched + 1
    Next i
    If matched < 1 Then
        排序一张表 = "没有对上排序顺序，未改"
        Exit Function
    End If
    need = False
    For i = 1 To gCount - 1
        If weights(i + 1) < weights(i) Then need = True
    Next i
    If Not need Then
        排序一张表 = "顺序已对，未改 " & gCount & " 组"
        Exit Function
    End If
    For i = 1 To gCount - 1
        For j = i + 1 To gCount
            If weights(j) < weights(i) Then
                tmpW = weights(i): weights(i) = weights(j): weights(j) = tmpW
                tmpS = starts(i): starts(i) = starts(j): starts(j) = tmpS
                tmpE = ends(i): ends(i) = ends(j): ends(j) = tmpE
            End If
        Next j
    Next i
    totalRows = 0
    For i = 1 To gCount
        totalRows = totalRows + (ends(i) - starts(i) + 1)
    Next i
    If totalRows <> lastGroupR - blockStart + 1 Then
        排序一张表 = "组不连续，跳过"
        Exit Function
    End If
    wasProtected = ws.ProtectContents
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    Err.Clear
    On Error GoTo 排序失败
    解开跨界合并 ws, blockStart, lastGroupR
    ' 不剪切、不删行。删行会把月格和周格变成 #REF!，剪切会让项目表引用跟着行号跑。
    按原引用重排 ws, starts, ends, gCount, blockStart, lastGroupR, header
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
        On Error GoTo 0
    End If
    排序一张表 = "成功排序 " & gCount & " 组"
    Exit Function
排序失败:
    排序一张表 = "排序失败：" & Err.Description
    Err.Clear
    On Error GoTo 0
End Function

' 套内第一处同时有部门和速率的行。销售预测那行是空的时，用后面有字的行。
Private Function 套上的部门速率(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal deptCol As Long, ByVal speedCol As Long) As String
    Dim r As Long
    Dim deptText As String
    Dim speedText As String
    If r2 < r1 Or deptCol < 1 Or speedCol < 1 Then Exit Function
    For r = r1 To r2
        deptText = 排序显示字(ws.Cells(r, deptCol))
        speedText = 排序显示字(ws.Cells(r, speedCol))
        If Len(deptText) > 0 And Len(speedText) > 0 Then
            套上的部门速率 = deptText & "|" & speedText
            Exit Function
        End If
    Next r
End Function

' 屏幕上已经有字就用屏幕上的。空白或 #REF! 再顺着公式去项目表读。
Private Function 排序显示字(ByVal cell As Range) As String
    Dim shown As String
    If cell Is Nothing Then Exit Function
    shown = Trim$(合并格文字(cell))
    If Len(shown) > 0 And shown <> "0" And Left$(shown, 1) <> "#" And Left$(shown, 1) <> "=" Then
        排序显示字 = shown
        Exit Function
    End If
    排序显示字 = 引用到项目的字(cell, 找到项目表())
End Function

Private Sub 按映射排套(ByRef suites() As Variant, ByVal n As Long)
    Dim depts As Collection
    Dim speeds As Collection
    Dim keys() As String
    Dim orders() As Long
    Dim weight() As Long
    Dim mapCount As Long
    Dim project As Worksheet
    Dim header As Long
    Dim deptCol As Long
    Dim speedCol As Long
    Dim i As Long
    Dim j As Long
    Dim w As Long
    Dim a As Variant
    Dim b As Variant
    Dim c As Variant
    Dim rowNum As Long
    If n < 2 Then Exit Sub
    Set depts = JsonStrings(配置正文, "sortDepts")
    Set speeds = JsonStrings(配置正文, "sortSpeeds")
    mapCount = 排好序的键(depts, speeds, keys, orders)
    If mapCount < 1 Then Exit Sub
    Set project = 找到项目表()
    If project Is Nothing Then Exit Sub
    header = 找到表头(project)
    deptCol = 找到列(project, header, "部门")
    speedCol = 找到列(project, header, "速率")
    If deptCol < 1 Or speedCol < 1 Then Exit Sub
    ReDim weight(1 To n)
    For i = 1 To n
        rowNum = CLng(suites(i, 3))
        If rowNum < 1 Then
            weight(i) = 99999
        Else
            weight(i) = 排序权重(keys, orders, mapCount, _
                排序显示字(project.Cells(rowNum, deptCol)) & "|" & _
                排序显示字(project.Cells(rowNum, speedCol)))
        End If
    Next i
    For i = 1 To n - 1
        For j = i + 1 To n
            If weight(j) < weight(i) Then
                w = weight(i): weight(i) = weight(j): weight(j) = w
                a = suites(i, 1): suites(i, 1) = suites(j, 1): suites(j, 1) = a
                b = suites(i, 2): suites(i, 2) = suites(j, 2): suites(j, 2) = b
                c = suites(i, 3): suites(i, 3) = suites(j, 3): suites(j, 3) = c
            End If
        Next j
    Next i
End Sub

Private Function 表内有引用错误(ByVal ws As Worksheet) As Boolean
    Dim cell As Range
    If ws Is Nothing Then Exit Function
    On Error Resume Next
    Set cell = ws.Cells.Find(What:="#REF!", LookIn:=xlFormulas, LookAt:=xlPart)
    On Error GoTo 0
    表内有引用错误 = Not cell Is Nothing
End Function

' 先把跨表引用改成绝对地址，再按 R1C1 写回新位置。同一张表里的相对引用仍跟着套走。
Private Sub 按原引用重排(ByVal ws As Worksheet, ByRef starts() As Long, ByRef ends() As Long, _
    ByVal gCount As Long, ByVal blockStart As Long, ByVal lastGroupR As Long, ByVal header As Long)
    Dim lastCol As Long
    Dim i As Long
    Dim dest As Long
    Dim rCount As Long
    Dim snaps() As Variant
    Dim rowH() As Single
    Dim r As Long
    lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then lastCol = 1
    解开区域合并 ws, blockStart, lastGroupR, 1, lastCol
    跨表引用改绝对 ws, blockStart, lastGroupR, lastCol
    ReDim snaps(1 To gCount)
    ReDim rowH(blockStart To lastGroupR)
    For r = blockStart To lastGroupR
        rowH(r) = ws.Rows(r).RowHeight
    Next r
    For i = 1 To gCount
        snaps(i) = ws.Range(ws.Cells(starts(i), 1), ws.Cells(ends(i), lastCol)).FormulaR1C1
    Next i
    dest = blockStart
    For i = 1 To gCount
        rCount = ends(i) - starts(i) + 1
        ws.Range(ws.Cells(dest, 1), ws.Cells(dest + rCount - 1, lastCol)).FormulaR1C1 = snaps(i)
        For r = 0 To rCount - 1
            ws.Rows(dest + r).RowHeight = rowH(starts(i) + r)
        Next r
        dest = dest + rCount
    Next i
End Sub

Private Sub 跨表引用改绝对(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal lastCol As Long)
    Dim r As Long
    Dim c As Long
    Dim f As String
    Dim cell As Range
    For r = r1 To r2
        For c = 1 To lastCol
            Set cell = ws.Cells(r, c)
            If cell.HasFormula Then
                f = CStr(cell.Formula)
                If InStr(f, "!") > 0 And InStr(f, "#REF!") = 0 Then
                    cell.Formula = 公式跨表改绝对(f)
                End If
            End If
        Next c
    Next r
End Sub

Private Function 公式跨表改绝对(ByVal formula As String) As String
    Dim i As Long
    Dim n As Long
    Dim out As String
    Dim inText As Boolean
    Dim ch As String
    Dim ref As String
    n = Len(formula)
    i = 1
    Do While i <= n
        ch = Mid$(formula, i, 1)
        If ch = """" Then
            out = out & ch
            i = i + 1
            If i <= n Then
                If Mid$(formula, i, 1) = """" Then
                    out = out & """"
                    i = i + 1
                Else
                    inText = Not inText
                End If
            End If
        ElseIf Not inText And ch = "!" Then
            out = out & "!"
            i = i + 1
            ref = 绝对化引用(formula, i)
            If Len(ref) > 0 Then out = out & ref
        Else
            out = out & ch
            i = i + 1
        End If
    Loop
    公式跨表改绝对 = out
End Function

Private Function 绝对化引用(ByVal formula As String, ByRef i As Long) As String
    Dim start As Long
    Dim one As String
    Dim two As String
    start = i
    one = 读一个单元格引用(formula, i)
    If Len(one) = 0 Then
        i = start
        Exit Function
    End If
    If i <= Len(formula) Then
        If Mid$(formula, i, 1) = ":" Then
            i = i + 1
            two = 读一个单元格引用(formula, i)
            If Len(two) = 0 Then
                i = start
                Exit Function
            End If
            绝对化引用 = one & ":" & two
            Exit Function
        End If
    End If
    绝对化引用 = one
End Function

Private Function 读一个单元格引用(ByVal formula As String, ByRef i As Long) As String
    Dim start As Long
    Dim n As Long
    Dim ch As String
    Dim letters As String
    Dim digits As String
    start = i
    n = Len(formula)
    If i <= n Then
        If Mid$(formula, i, 1) = "$" Then i = i + 1
    End If
    Do While i <= n
        ch = Mid$(formula, i, 1)
        If (ch >= "A" And ch <= "Z") Or (ch >= "a" And ch <= "z") Then
            letters = letters & ch
            i = i + 1
        Else
            Exit Do
        End If
    Loop
    If i <= n Then
        If Mid$(formula, i, 1) = "$" Then i = i + 1
    End If
    Do While i <= n
        ch = Mid$(formula, i, 1)
        If ch >= "0" And ch <= "9" Then
            digits = digits & ch
            i = i + 1
        Else
            Exit Do
        End If
    Loop
    If Len(letters) = 0 Or Len(digits) = 0 Then
        i = start
        Exit Function
    End If
    读一个单元格引用 = "$" & letters & "$" & digits
End Function

Private Function 排序权重(ByRef keys() As String, ByRef orders() As Long, ByVal mapCount As Long, ByVal key As String) As Long
    Dim i As Long
    排序权重 = 99999
    key = Trim$(key)
    If mapCount < 1 Or Len(key) = 0 Then Exit Function
    For i = 1 To mapCount
        If keys(i) = key Then
            排序权重 = orders(i)
            Exit Function
        End If
    Next i
End Function

' 返修两行写在第 8 列。若后面还有套，整段挪到表底，避免排序时粘在上一套后面。
Private Sub 返修行挪到底(ByVal ws As Worksheet, ByVal catCol As Long, ByVal deptCol As Long, ByVal dataStart As Long)
    Dim lastR As Long
    Dim r As Long
    Dim repairStart As Long
    Dim repairEnd As Long
    Dim dest As Long
    Dim wasProtected As Boolean
    If ws Is Nothing Or catCol < 1 Or dataStart < 1 Then Exit Sub
    wasProtected = ws.ProtectContents
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    On Error GoTo 0
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If deptCol > 0 Then
        If ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row > lastR Then
            lastR = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
        End If
    End If
    If lastR < dataStart Then GoTo 恢复保护
    repairStart = 0
    For r = dataStart To lastR
        If 行含返修标记(ws, r, catCol, deptCol) Then
            repairStart = r
            Exit For
        End If
    Next r
    If repairStart < 1 Then GoTo 恢复保护
    repairEnd = repairStart
    For r = repairStart + 1 To lastR
        If 行含返修标记(ws, r, catCol, deptCol) Then
            repairEnd = r
        Else
            Exit For
        End If
    Next r
    If repairEnd >= lastR Then GoTo 恢复保护
    dest = lastR + 2
    ' 不用复制。复制会占系统剪贴板，别的程序正用着就会弹出「剪贴板错误」。
    不经剪贴板下移 ws, repairStart, repairEnd, dest
    ws.Rows(CStr(repairStart) & ":" & CStr(repairEnd)).Delete
恢复保护:
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
        On Error GoTo 0
    End If
End Sub

' 只搬格子里的值，不走剪贴板。公式随后由返修重写。
Private Sub 不经剪贴板下移(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal dest As Long)
    Dim n As Long
    Dim lastCol As Long
    Dim header As Long
    Dim r As Long
    If ws Is Nothing Or r2 < r1 Or dest < 1 Then Exit Sub
    header = 找到表头(ws)
    If header < 1 Then header = 1
    lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 8 Then lastCol = 8
    n = r2 - r1 + 1
    ws.Range(ws.Cells(dest, 1), ws.Cells(dest + n - 1, lastCol)).Value = _
        ws.Range(ws.Cells(r1, 1), ws.Cells(r2, lastCol)).Value
    For r = 0 To n - 1
        ws.Rows(dest + r).RowHeight = ws.Rows(r1 + r).RowHeight
    Next r
End Sub

Private Function 是排序停行(ByVal text As String) As Boolean
    text = Trim$(text)
    If Len(text) = 0 Then Exit Function
    If 是停词(text) Then
        是排序停行 = True
        Exit Function
    End If
    是排序停行 = (text = "量产返修" Or text = "RD返修" Or text = "智禾返修")
End Function

Private Sub 解开跨界合并(ByVal ws As Worksheet, ByVal firstRow As Long, ByVal lastRow As Long)
    Dim addrs() As String
    Dim n As Long
    Dim i As Long
    If ws Is Nothing Then Exit Sub
    n = 0
    记下跨界合并 ws, firstRow, True, addrs, n
    If lastRow <> firstRow Then 记下跨界合并 ws, lastRow, False, addrs, n
    For i = 1 To n
        ws.Range(addrs(i)).UnMerge
    Next i
End Sub

Private Sub 记下跨界合并(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal fromAbove As Boolean, _
    ByRef addrs() As String, ByRef n As Long)
    Dim c As Long
    Dim lastCol As Long
    Dim area As Range
    Dim key As String
    Dim top As Long
    Dim bot As Long
    Dim i As Long
    Dim seen As Boolean
    Dim hit As Boolean
    lastCol = ws.Cells(rowNum, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then lastCol = 1
    If lastCol > 80 Then lastCol = 80
    For c = 1 To lastCol
        If ws.Cells(rowNum, c).MergeCells Then
            Set area = ws.Cells(rowNum, c).MergeArea
            top = area.Row
            bot = top + area.Rows.Count - 1
            If fromAbove Then
                hit = (top < rowNum And bot >= rowNum)
            Else
                hit = (top <= rowNum And bot > rowNum)
            End If
            If hit Then
                key = area.Address
                seen = False
                For i = 1 To n
                    If addrs(i) = key Then seen = True
                Next i
                If Not seen Then
                    n = n + 1
                    ReDim Preserve addrs(1 To n)
                    addrs(n) = key
                End If
            End If
        End If
    Next c
End Sub

' 按「RD/智禾 PC」只另存一个人的项目表和分厂表。当前工作簿不改，也不上传。
' 副本只复制项目表和分厂表，不带集团汇总，所以不用删那张表。复制表本身不带宏，存盘前再把本簿的宏装上去。
' 再按范围清空分厂上部 Total、返修行，然后删掉分厂和项目上没选中的套。
' 删行前会整表解开合并。收尾在副本上补套内空着的项目信息，再按套假合并。
Public Sub 拆分实现(Optional ByVal 占位 As Byte)
    If Not 宏是最新("拆分实现") Then Exit Sub
    Dim project As Worksheet
    Dim names As Collection
    Dim person As String
    Dim folder As String
    Dim dlg As Object
    Dim baseName As String
    Dim copyPath As String
    Dim copyWb As Workbook
    Dim oldCalc As XlCalculation
    Dim oldSec As Long
    Dim kept As Long
    Dim done As Boolean
    Dim desc As String

    If Not 读取配置(True) Then Exit Sub
    准备快查
    去掉这些表的筛选 本工作簿
    Set project = 找到项目表()
    If project Is Nothing Then
        弹出 "没有项目表。", vbExclamation, "拆分实现"
        Exit Sub
    End If
    开始进度 "拆分实现", 2
    进度说 "正在读取 RD/智禾 PC"
    Set names = 项目里的人(project)
    结束进度
    If names Is Nothing Or names.Count = 0 Then
        弹出 "项目表和分厂表里没有填写「RD/智禾 PC」。", vbExclamation, "拆分实现"
        Exit Sub
    End If
    person = 问拆给谁(names)
    If Len(person) = 0 Then Exit Sub
    Set dlg = Application.FileDialog(msoFileDialogFolderPicker)
    dlg.Title = "拆出的文件放在哪个文件夹"
    dlg.AllowMultiSelect = False
    If dlg.Show <> -1 Then Exit Sub
    folder = CStr(dlg.SelectedItems(1))
    If Right$(folder, 1) = "\" Then folder = Left$(folder, Len(folder) - 1)
    baseName = 工作簿主名()
    copyPath = 不撞名的路径(folder, baseName, 文件名可用(person))
    oldCalc = Application.Calculation
    oldSec = Application.AutomationSecurity
    On Error GoTo Clean
    Application.Cursor = xlWait
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    Application.AutomationSecurity = msoAutomationSecurityForceDisable
    Application.ScreenUpdating = False
    开始进度 "拆分实现", 5
    进度一步 "正在复制项目和分厂"
    Set copyWb = 复制项目和分厂()
    Application.DisplayAlerts = False
    Application.ScreenUpdating = False
    copyWb.SaveAs Filename:=copyPath, FileFormat:=xlOpenXMLWorkbookMacroEnabled
    进度说 "正在写入宏"
    给副本装上宏 copyWb
    断开副本外部链接 copyWb
    kept = 拆一份给人(copyWb, person)
    进度说 "正在保存拆出的文件"
    copyWb.Save
    copyWb.Close SaveChanges:=False
    Set copyWb = Nothing
    done = True
    还原拆分界面 oldCalc, oldSec
    弹出 "已拆出 " & person & "，保留 " & kept & " 套。" & vbCrLf & _
        "文件已放在所选文件夹：" & vbCrLf & Mid$(copyPath, InStrRev(copyPath, "\") + 1), vbInformation, "拆分实现"
    Exit Sub
Clean:
    desc = Err.Description
    On Error Resume Next
    If Not copyWb Is Nothing Then copyWb.Close SaveChanges:=False
    If Not done And Len(copyPath) > 0 Then Kill copyPath
    On Error GoTo 0
    还原拆分界面 oldCalc, oldSec
    If Len(desc) = 0 Then desc = "拆出没有完成。"
    弹出 "拆出失败：" & desc, vbExclamation, "拆分实现"
End Sub

Private Function 项目里的人(ByVal project As Worksheet) As Collection
    Dim names As Collection
    Dim ws As Worksheet
    Set names = New Collection
    收表上的人 names, project, project
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then 收表上的人 names, ws, project
    Next ws
    Set 项目里的人 = names
End Function

Private Sub 收表上的人(ByVal names As Collection, ByVal ws As Worksheet, ByVal project As Worksheet)
    Dim starts() As Long
    Dim ends() As Long
    Dim pcs() As String
    Dim n As Long
    Dim i As Long
    Dim header As Long
    Dim pcCol As Long
    Dim r As Long
    If ws Is Nothing Then Exit Sub
    记下套 ws, project, starts, ends, pcs, n
    header = 找到表头(ws)
    pcCol = 找到列(ws, header, "RD/智禾 PC")
    For i = 1 To n
        收不重复 names, pcs(i)
        If pcCol > 0 Then
            For r = starts(i) To ends(i)
                收不重复 names, 引用到项目的字(ws.Cells(r, pcCol), project)
            Next r
        End If
    Next i
End Sub

' 一页只列十来个，避免输入框把后面的人裁掉。0 翻到下一页，取消则不拆。
Private Function 问拆给谁(ByVal names As Collection) As String
    Dim page As Long
    Dim pages As Long
    Dim pageSize As Long
    Dim startAt As Long
    Dim i As Long
    Dim prompt As String
    Dim one As String
    Dim picked As Variant
    If names Is Nothing Or names.Count = 0 Then Exit Function
    pageSize = 12
    pages = (names.Count + pageSize - 1) \ pageSize
    page = 1
    Do
        startAt = (page - 1) * pageSize + 1
        prompt = "拆出谁？输入序号。共 " & CStr(names.Count) & " 人。"
        If pages > 1 Then
            prompt = prompt & " 第 " & CStr(page) & "/" & CStr(pages) & " 页，输入 0 看下一页。"
        End If
        prompt = prompt & vbCrLf & vbCrLf
        For i = startAt To names.Count
            If i >= startAt + pageSize Then Exit For
            one = Replace$(Replace$(CStr(names(i)), vbCr, " "), vbLf, " ")
            prompt = prompt & CStr(i) & "  " & one & vbCrLf
        Next i
        picked = Application.InputBox(prompt, "拆分实现", Type:=1)
        If VarType(picked) = vbBoolean Then Exit Function
        If pages > 1 And picked = 0 Then
            page = page + 1
            If page > pages Then page = 1
        ElseIf picked >= 1 And picked <= names.Count And picked = Int(picked) Then
            问拆给谁 = CStr(names(CLng(picked)))
            Exit Function
        Else
            弹出 "没有这个序号。", vbExclamation, "拆分实现"
        End If
    Loop
End Function

Private Sub 收不重复(ByVal names As Collection, ByVal pc As String)
    Dim i As Long
    pc = 人名(pc)
    If Len(pc) = 0 Or names Is Nothing Then Exit Sub
    For i = 1 To names.Count
        If CStr(names(i)) = pc Then Exit Sub
    Next i
    names.Add pc
End Sub

Private Function 人名(ByVal text As String) As String
    人名 = Trim$(Replace$(Replace$(text, vbCr, ""), vbLf, ""))
End Function

' 筛选会把行藏起来。找人和拆套都按可见行往上找，藏着的套会漏掉。
Private Sub 去掉这些表的筛选(ByVal wb As Workbook)
    Dim ws As Worksheet
    If wb Is Nothing Then Exit Sub
    For Each ws In wb.Worksheets
        If 拆分要复制(ws) Then 去掉一张表的筛选 ws
    Next ws
End Sub

Private Sub 去掉一张表的筛选(ByVal ws As Worksheet)
    Dim lo As ListObject
    Dim rng As Range
    If ws Is Nothing Then Exit Sub
    On Error Resume Next
    If ws.FilterMode Then ws.ShowAllData
    Err.Clear
    If Not ws.AutoFilter Is Nothing Then
        Set rng = ws.AutoFilter.Range
        If Not rng Is Nothing Then rng.EntireRow.Hidden = False
        Err.Clear
    End If
    ws.AutoFilterMode = False
    Err.Clear
    For Each lo In ws.ListObjects
        If Not lo.AutoFilter Is Nothing Then
            If lo.AutoFilter.FilterMode Then lo.AutoFilter.ShowAllData
            Err.Clear
            If Not lo.AutoFilter.Range Is Nothing Then
                lo.AutoFilter.Range.EntireRow.Hidden = False
            End If
            Err.Clear
        End If
        lo.ShowAutoFilter = False
        Err.Clear
    Next lo
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 拆一份给人(ByRef copyWb As Workbook, ByVal person As String) As Long
    Dim project As Worksheet
    Dim ws As Worksheet
    Dim i As Long
    Dim kept As Long
    If copyWb Is Nothing Then Err.Raise vbObjectError + 514, , "没有打开副本。"
    Set project = 工作簿里的项目表(copyWb)
    If project Is Nothing Then Err.Raise vbObjectError + 514, , "副本里没有项目表。"
    去掉这些表的筛选 copyWb
    ' 与页面终表拆分一致：项目+分厂先整表解合并，再清上部/返修、删别人套，避免「无法对合并单元格执行此操作」。
    进度说 "正在解开合并"
    拆分解开相关合并 copyWb
    进度一步 "正在清空分厂上部 Total"
    For i = 1 To copyWb.Worksheets.Count
        Set ws = copyWb.Worksheets(i)
        If 是分厂表(ws) Then 清空上部合计 ws
    Next i
    进度一步 "正在清空返修公式"
    For i = 1 To copyWb.Worksheets.Count
        Set ws = copyWb.Worksheets(i)
        If 是分厂表(ws) Then 清空返修公式 ws
    Next i
    进度一步 "正在拆出分厂"
    For i = 1 To copyWb.Worksheets.Count
        Set ws = copyWb.Worksheets(i)
        If Not 是分厂表(ws) Then GoTo NextPlant
        进度说 "正在拆出分厂 · " & ws.Name
        删别人的套 ws, project, person
NextPlant:
    Next i
    进度一步 "正在拆出项目"
    kept = 删别人的套(project, project, person)
    If kept < 1 Then Err.Raise vbObjectError + 514, , "没有留下这个人的套。"
    进度说 "正在刷新项目瓶颈合计"
    刷新项目瓶颈合计 copyWb
    进度说 "正在补项目信息并假合并"
    拆分后补信息并假合并 copyWb
    进度说 "正在把文本公式改回真公式"
    文本公式改回真公式 copyWb
    拆一份给人 = kept
End Function

' 拆分在副本上做。找到项目表认的是原工作簿，这里只认传入的副本。
' 空着的项目信息：项目表写成等于套首行，分厂写成等于副本项目表同列套首行。已有内容不改。
' 然后按套假合并，和⑩同一套贴格式。
Private Sub 拆分后补信息并假合并(ByVal wb As Workbook)
    Dim ws As Worksheet
    Dim project As Worksheet
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim r As Long
    Dim n As Long
    Dim starts() As Long
    Dim ends() As Long
    Dim onProject As Boolean
    If wb Is Nothing Then Exit Sub
    On Error Resume Next
    wb.Activate
    Err.Clear
    On Error GoTo 0
    Set project = 工作簿里的项目表(wb)
    For Each ws In wb.Worksheets
        If Not (是项目表(ws) Or 是分厂表(ws)) Then GoTo NextSplitFmt
        header = 找到表头(ws)
        If header < 1 Then GoTo NextSplitFmt
        catCol = 表上类别列(ws, header)
        If catCol < 2 Then GoTo NextSplitFmt
        deptCol = 找到列(ws, header, "部门")
        dataStart = header + 1
        onProject = 是项目表(ws)
        If Not onProject Then
            If 配置数据起 > dataStart Then dataStart = 配置数据起
        End If
        lastR = 有限向上末行(ws, catCol, dataStart)
        If lastR > dataStart + 扫描行上限 Then lastR = dataStart + 扫描行上限
        If lastR >= dataStart Then
            For r = dataStart To lastR
                If 行含返修标记(ws, r, catCol, deptCol) _
                    Or 是排序停行(格子文字(ws.Cells(r, catCol))) _
                    Or 是排序停行(格子文字(ws.Cells(r, deptCol))) Then
                    lastR = r - 1
                    Exit For
                End If
            Next r
        End If
        If lastR < dataStart Then GoTo NextSplitFmt
        n = 收集数据套起止(ws, dataStart, lastR, catCol, starts, ends)
        If n < 1 Then GoTo NextSplitFmt
        拆分补一张表空行 ws, project, header, catCol, starts, ends, n, onProject
        假合并本表 ws, header, catCol, starts, ends, n, True
NextSplitFmt:
    Next ws
    Application.CutCopyMode = False
End Sub

Private Sub 拆分补一张表空行(ByVal ws As Worksheet, ByVal project As Worksheet, _
    ByVal header As Long, ByVal catCol As Long, _
    ByRef starts() As Long, ByRef ends() As Long, ByVal n As Long, ByVal onProject As Boolean)
    Dim i As Long
    Dim c As Long
    Dim r As Long
    Dim r1 As Long
    Dim r2 As Long
    Dim title As String
    Dim projHeader As Long
    Dim projRow As Long
    Dim srcCol As Long
    Dim f As String
    If ws Is Nothing Or catCol < 2 Or n < 1 Then Exit Sub
    整块拆开信息列 ws, header, catCol, starts(1), ends(n)
    If Not onProject And Not project Is Nothing Then projHeader = 找到表头(project)
    For i = 1 To n
        r1 = starts(i)
        r2 = ends(i)
        If r2 < r1 Then GoTo NextSplitFill
        projRow = 0
        If Not onProject Then projRow = 公式里的项目行(ws, r1)
        For c = 1 To catCol - 1
            title = 表头文本(ws, header, c)
            If Not (是项目信息列(title) Or title = "Total良率") Then GoTo NextSplitFillCol
            If onProject Then
                补项目套空行 ws, r1, r2, c
            ElseIf Not project Is Nothing And projHeader > 0 And projRow > 0 Then
                srcCol = 找到列(project, projHeader, title)
                If srcCol < 1 Then srcCol = c
                f = "=" & 引用表(project.Name) & "!" & 列字母(srcCol) & CStr(projRow)
                For r = r1 To r2
                    If Len(Trim$(CStr(ws.Cells(r, c).Formula))) = 0 Then
                        ws.Cells(r, c).Formula = f
                    End If
                Next r
            Else
                补套内空行 ws, r1, r2, c
            End If
NextSplitFillCol:
        Next c
NextSplitFill:
    Next i
End Sub

' 文本格式下写入的「=SUMIFS…」会当字显示。拆分后扫一遍改回真公式。
Private Sub 文本公式改回真公式(ByVal wb As Workbook)
    Dim ws As Worksheet
    Dim area As Range
    Dim cell As Range
    Dim v As Variant
    Dim s As String
    If wb Is Nothing Then Exit Sub
    For Each ws In wb.Worksheets
        If Not (名单含(配置项目表, Trim$(ws.Name)) Or 是分厂表(ws)) Then GoTo NextTextFmWs
        Set area = Nothing
        On Error Resume Next
        Set area = ws.UsedRange.SpecialCells(xlCellTypeConstants, xlTextValues)
        Err.Clear
        On Error GoTo 0
        If area Is Nothing Then GoTo NextTextFmWs
        For Each cell In area.Cells
            v = cell.Value2
            If VarType(v) <> vbString Then GoTo NextTextFmCell
            s = CStr(v)
            If Left$(s, 1) <> "=" Then GoTo NextTextFmCell
            格子去掉文本格式 cell
            On Error Resume Next
            cell.Formula2 = s
            If Err.Number <> 0 Then
                Err.Clear
                cell.Formula = s
            End If
            Err.Clear
            On Error GoTo 0
NextTextFmCell:
        Next cell
NextTextFmWs:
    Next ws
End Sub

Private Sub 格子去掉文本格式(ByVal cell As Range)
    Dim fmt As String
    If cell Is Nothing Then Exit Sub
    On Error Resume Next
    fmt = CStr(cell.NumberFormat)
    If fmt = "@" Or InStr(1, LCase$(fmt), "text") > 0 Or Left$(fmt, 1) = "@" Then
        cell.NumberFormat = "General"
    End If
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 删别人的套(ByVal ws As Worksheet, ByVal project As Worksheet, ByVal person As String) As Long
    Dim starts() As Long
    Dim ends() As Long
    Dim pcs() As String
    Dim n As Long
    Dim i As Long
    Dim kept As Long
    Dim header As Long
    Dim bn As Long
    Dim drop1() As Long
    Dim drop2() As Long
    If 是五百零一表(ws) Then Exit Function
    header = 找到表头(ws)
    If header < 1 Or 找到列(ws, header, "RD/智禾 PC") < 1 Then
        Err.Raise vbObjectError + 514, , "「" & ws.Name & "」找不到「RD/智禾 PC」列。"
    End If
    记下套 ws, project, starts, ends, pcs, n
    bn = 0
    For i = 1 To n
        If 套里有这人(ws, project, starts(i), ends(i), person) Then
            kept = kept + 1
        Else
            bn = bn + 1
            ReDim Preserve drop1(1 To bn)
            ReDim Preserve drop2(1 To bn)
            drop1(bn) = starts(i)
            drop2(bn) = ends(i)
        End If
    Next i
    整批删行 ws, drop1, drop2, bn
    删别人的套 = kept
End Function

' 新文件只收项目表和分厂表。集团汇总不复制，避免再整表删除。
' 复制表得到的新工作簿没有宏。从本簿导出 MpsRefresh 再导入副本，并带上接口地址和宏版本。
Private Sub 给副本装上宏(ByVal wb As Workbook)
    Dim path As String
    Dim comp As Object
    Dim desc As String
    If wb Is Nothing Then Exit Sub
    path = Environ$("TEMP")
    If Len(path) = 0 Then path = Environ$("TMP")
    path = path & "\MpsRefresh-split-" & Format$(Now, "yyyymmddhhnnss") & ".bas"
    On Error GoTo Fail
    Set comp = 本工作簿.VBProject.VBComponents("MpsRefresh")
    If comp Is Nothing Then
        Err.Raise vbObjectError + 515, , "本簿里没有 MpsRefresh。"
    End If
    comp.Export path
    On Error Resume Next
    wb.VBProject.VBComponents.Remove wb.VBProject.VBComponents("MpsRefresh")
    Err.Clear
    On Error GoTo Fail
    wb.VBProject.VBComponents.Import path
    抄名称到副本 wb, "MpsApiBase"
    抄名称到副本 wb, "MpsMacroRev"
    On Error Resume Next
    Kill path
    On Error GoTo 0
    Exit Sub
Fail:
    desc = Err.Description
    On Error Resume Next
    If Len(path) > 0 Then Kill path
    On Error GoTo 0
    If Len(desc) = 0 Then desc = "不能读写宏。"
    Err.Raise vbObjectError + 515, , "拆出的文件没有装上宏：" & desc
End Sub

Private Sub 抄名称到副本(ByVal wb As Workbook, ByVal name As String)
    Dim value As String
    If wb Is Nothing Or Len(name) = 0 Then Exit Sub
    value = 读名称(name)
    If Len(value) = 0 Then Exit Sub
    On Error Resume Next
    wb.Names(name).Delete
    Err.Clear
    wb.Names.Add name, "=""" & Replace$(value, """", """""") & """"
    Err.Clear
End Sub

Private Function 复制项目和分厂() As Workbook
    Dim ws As Worksheet
    Dim wb As Workbook
    Dim seen As Object
    Dim created As Workbook
    Dim names() As Variant
    Dim n As Long
    Set seen = CreateObject("Scripting.Dictionary")
    For Each wb In Application.Workbooks
        seen(wb.Name) = True
    Next wb
    n = 0
    For Each ws In 本工作簿.Worksheets
        If Not 拆分要复制(ws) Then GoTo NextSource
        n = n + 1
        ReDim Preserve names(1 To n)
        names(n) = ws.Name
NextSource:
    Next ws
    If n < 1 Then Err.Raise vbObjectError + 514, , "没有可复制的项目表或分厂表。"
    Application.Calculation = xlCalculationManual
    Application.ScreenUpdating = True
    本工作簿.Worksheets(names).Copy
    Application.ScreenUpdating = False
    For Each wb In Application.Workbooks
        If Not seen.Exists(wb.Name) Then
            Set created = wb
            Exit For
        End If
    Next wb
    If created Is Nothing Or created Is 本工作簿 Then
        Err.Raise vbObjectError + 514, , "没有得到只含项目和分厂的新文件。"
    End If
    Set 复制项目和分厂 = created
End Function

Private Function 拆分要复制(ByVal ws As Worksheet) As Boolean
    If ws Is Nothing Then Exit Function
    If 是集团汇总表(ws.Name) Then Exit Function
    If 名单含(配置项目表, Trim$(ws.Name)) Then
        拆分要复制 = True
        Exit Function
    End If
    拆分要复制 = 是分厂表(ws)
End Function

Private Function 是集团汇总表(ByVal name As String) As Boolean
    Dim head As String
    Dim tail As String
    Dim p As Long
    name = Trim$(name)
    If Len(集团表名) = 0 Or Len(name) = 0 Then Exit Function
    If StrComp(name, 集团表名, vbTextCompare) = 0 Then
        是集团汇总表 = True
        Exit Function
    End If
    If StrComp(年度原名(name), 集团表名, vbTextCompare) = 0 Then
        是集团汇总表 = True
        Exit Function
    End If
    p = InStrRev(name, "_")
    If p < 2 Then Exit Function
    head = Left$(name, p - 1)
    tail = Mid$(name, p + 1)
    If StrComp(head, 集团表名, vbTextCompare) <> 0 Then Exit Function
    If Len(tail) = 0 Or Not IsNumeric(tail) Then Exit Function
    是集团汇总表 = True
End Function

Private Sub 断开副本外部链接(ByVal wb As Workbook)
    Dim links As Variant
    Dim i As Long
    If wb Is Nothing Then Exit Sub
    On Error Resume Next
    links = wb.LinkSources(xlExcelLinks)
    If IsEmpty(links) Then
        Err.Clear
        Exit Sub
    End If
    For i = LBound(links) To UBound(links)
        wb.BreakLink Name:=CStr(links(i)), Type:=xlLinkTypeExcelLinks
    Next i
    Err.Clear
End Sub

' 页面终表拆分会先解合并；宏侧清内容/删行前也要对项目+分厂整表解合并。
Private Sub 拆分解开相关合并(ByVal wb As Workbook)
    Dim ws As Worksheet
    If wb Is Nothing Then Exit Sub
    Application.DisplayAlerts = False
    For Each ws In wb.Worksheets
        If 名单含(配置项目表, Trim$(ws.Name)) Or 是分厂表(ws) Then
            On Error Resume Next
            ws.Cells.UnMerge
            Err.Clear
            On Error GoTo 0
        End If
    Next ws
End Sub

Private Sub 清空上部合计(ByVal ws As Worksheet)
    Dim header As Long
    Dim found As Long
    Dim topEnd As Long
    Dim lastCol As Long
    Dim area As Range
    If ws Is Nothing Then Exit Sub
    ' 以配置表头行为准；找到表头若偏大，ClearContents 会连带清掉正式表头，提交手改就会报「找不到可用的表头」。
    header = 0
    If 配置表头行 >= 4 Then header = 配置表头行
    found = 找到表头(ws)
    If header < 4 Then
        header = found
    ElseIf found >= 4 And found < header Then
        header = found
    End If
    If header < 4 Then Exit Sub
    topEnd = header - 3
    If topEnd < 1 Then Exit Sub
    lastCol = 表头列数(ws)
    If lastCol < 1 Then lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then Exit Sub
    Application.ScreenUpdating = False
    Set area = ws.Range(ws.Cells(1, 1), ws.Cells(topEnd, lastCol))
    On Error Resume Next
    area.UnMerge
    Err.Clear
    On Error GoTo 0
    area.ClearContents
End Sub

Private Sub 清空返修公式(ByVal ws As Worksheet)
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim r As Long
    Dim startR As Long
    Dim lastCol As Long
    Dim area As Range
    If ws Is Nothing Or 是五百零一表(ws) Then Exit Sub
    header = 找到表头(ws)
    If header < 2 Then Exit Sub
    catCol = 找到列(ws, header, "类别")
    If catCol < 1 Then catCol = 找到列(ws, header, "业务分类")
    deptCol = 找到列(ws, header, "部门")
    dataStart = header + 1
    If 配置数据起 > dataStart Then dataStart = 配置数据起
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If deptCol > 0 Then
        If ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row > lastR Then
            lastR = ws.Cells(ws.Rows.Count, deptCol).End(xlUp).Row
        End If
    End If
    If lastR > dataStart + 30000 Then lastR = dataStart + 30000
    If lastR < dataStart Then Exit Sub
    startR = 0
    For r = dataStart To lastR
        If 行含返修标记(ws, r, catCol, deptCol) Then
            startR = r
            Exit For
        End If
    Next r
    If startR < 1 Then Exit Sub
    lastCol = 表头列数(ws)
    If lastCol < 1 Then lastCol = 1
    Application.ScreenUpdating = False
    Set area = ws.Range(ws.Cells(startR, 1), ws.Cells(lastR, lastCol))
    On Error Resume Next
    area.UnMerge
    Err.Clear
    On Error GoTo 0
    area.ClearContents
End Sub

' 没选中的套按行范围直接删。上下相连的并成一段，从下往上各删一次。
Private Sub 整批删行(ByVal ws As Worksheet, ByRef starts() As Long, ByRef ends() As Long, ByVal nBlock As Long)
    Dim i As Long
    Dim r1 As Long
    Dim r2 As Long
    Dim header As Long
    Dim floor As Long
    Dim m As Long
    Dim b1() As Long
    Dim b2() As Long
    Dim calcOn As Boolean
    Dim why As String
    If ws Is Nothing Or nBlock < 1 Then Exit Sub
    header = 找到表头(ws)
    floor = header + 1
    If Not 名单含(配置项目表, Trim$(ws.Name)) Then
        If 配置数据起 > floor Then floor = 配置数据起
    End If
    m = 0
    For i = 1 To nBlock
        r1 = starts(i)
        r2 = ends(i)
        If r1 < floor Then r1 = floor
        If r2 < r1 Then GoTo NextBlock
        If m > 0 Then
            If r1 <= b2(m) + 1 Then
                If r2 > b2(m) Then b2(m) = r2
                GoTo NextBlock
            End If
        End If
        m = m + 1
        ReDim Preserve b1(1 To m)
        ReDim Preserve b2(1 To m)
        b1(m) = r1
        b2(m) = r2
NextBlock:
    Next i
    If m < 1 Then Exit Sub
    Application.DisplayAlerts = False
    Application.ScreenUpdating = False
    Application.Calculation = xlCalculationManual
    calcOn = True
    On Error Resume Next
    ws.EnableCalculation = False
    If Err.Number <> 0 Then calcOn = False
    Err.Clear
    ' 再整表解一次，防止跨套合并仍卡在删行范围外。
    ws.Cells.UnMerge
    Err.Clear
    For i = m To 1 Step -1
        ws.Rows(CStr(b1(i)) & ":" & CStr(b2(i))).UnMerge
        Err.Clear
        ws.Rows(CStr(b1(i)) & ":" & CStr(b2(i))).Delete
        If Err.Number <> 0 Then
            why = Err.Description
            If calcOn Then ws.EnableCalculation = True
            On Error GoTo 0
            If Len(why) = 0 Then why = "删行失败"
            Err.Raise vbObjectError + 514, , "「" & ws.Name & "」" & why
        End If
        Err.Clear
    Next i
    If calcOn Then ws.EnableCalculation = True
    Err.Clear
    On Error GoTo 0
End Sub

Private Sub 记下套(ByVal ws As Worksheet, ByVal project As Worksheet, _
    ByRef starts() As Long, ByRef ends() As Long, ByRef pcs() As String, ByRef n As Long)
    Dim header As Long
    Dim catCol As Long
    Dim pcCol As Long
    Dim floor As Long
    Dim lastRow As Long
    Dim r As Long
    Dim text As String
    Dim stopRow As Long
    Dim suitStart As Long
    Dim lastContent As Long
    n = 0
    If ws Is Nothing Then Exit Sub
    header = 找到表头(ws)
    If header < 1 Then Exit Sub
    catCol = 找到列(ws, header, "类别")
    If catCol < 1 Then catCol = 找到列(ws, header, "业务分类")
    pcCol = 找到列(ws, header, "RD/智禾 PC")
    If catCol < 1 Or pcCol < 1 Then Exit Sub
    floor = header + 1
    ' 项目表的数据从自己的表头下一行起。分厂才用配置里的数据起始行，避免扫到上部 Total。
    If Not 名单含(配置项目表, Trim$(ws.Name)) Then
        If 配置数据起 > floor Then floor = 配置数据起
    End If
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If ws.Cells(ws.Rows.Count, pcCol).End(xlUp).Row > lastRow Then
        lastRow = ws.Cells(ws.Rows.Count, pcCol).End(xlUp).Row
    End If
    If lastRow > floor + 30000 Then lastRow = floor + 30000
    If lastRow < floor Then Exit Sub
    suitStart = 0
    For r = floor To lastRow
        text = 引用到项目的字(ws.Cells(r, catCol), project)
        If 是停词(text) Then
            stopRow = r
            Exit For
        End If
        If 是销售起(text) Then
            If suitStart > 0 Then
                追加套 starts, ends, pcs, n, suitStart, r - 1, 套上的人(ws, project, pcCol, suitStart, r - 1)
            End If
            suitStart = r
            lastContent = r
        ElseIf suitStart > 0 Then
            If Len(text) > 0 Then lastContent = r
        End If
    Next r
    If suitStart > 0 Then
        If stopRow > suitStart Then
            追加套 starts, ends, pcs, n, suitStart, stopRow - 1, 套上的人(ws, project, pcCol, suitStart, stopRow - 1)
        ElseIf lastContent >= suitStart Then
            追加套 starts, ends, pcs, n, suitStart, lastContent, 套上的人(ws, project, pcCol, suitStart, lastContent)
        End If
    End If
End Sub

Private Sub 追加套(ByRef starts() As Long, ByRef ends() As Long, ByRef pcs() As String, _
    ByRef n As Long, ByVal r1 As Long, ByVal r2 As Long, ByVal pc As String)
    If r2 < r1 Then Exit Sub
    pc = 人名(pc)
    n = n + 1
    ReDim Preserve starts(1 To n)
    ReDim Preserve ends(1 To n)
    ReDim Preserve pcs(1 To n)
    starts(n) = r1
    ends(n) = r2
    pcs(n) = pc
End Sub

Private Function 套里有这人(ByVal ws As Worksheet, ByVal project As Worksheet, _
    ByVal r1 As Long, ByVal r2 As Long, ByVal person As String) As Boolean
    Dim header As Long
    Dim pcCol As Long
    Dim r As Long
    If ws Is Nothing Or r2 < r1 Or Len(person) = 0 Then Exit Function
    header = 找到表头(ws)
    pcCol = 找到列(ws, header, "RD/智禾 PC")
    If pcCol < 1 Then Exit Function
    For r = r1 To r2
        If 人名(引用到项目的字(ws.Cells(r, pcCol), project)) = person Then
            套里有这人 = True
            Exit Function
        End If
    Next r
End Function

Private Function 套上的人(ByVal ws As Worksheet, ByVal project As Worksheet, _
    ByVal pcCol As Long, ByVal r1 As Long, ByVal r2 As Long) As String
    Dim r As Long
    Dim text As String
    If pcCol < 1 Or r2 < r1 Then Exit Function
    For r = r1 To r2
        text = 引用到项目的字(ws.Cells(r, pcCol), project)
        If Len(text) > 0 Then
            套上的人 = text
            Exit Function
        End If
    Next r
End Function

Private Function 引用到项目的字(ByVal cell As Range, ByVal project As Worksheet) As String
    Dim formulaText As String
    Dim bang As Long
    Dim sheetPart As String
    Dim addr As String
    Dim i As Long
    Dim letters As String
    Dim digits As String
    Dim col As Long
    Dim rowNum As Long
    If cell Is Nothing Then Exit Function
    If project Is Nothing Or Not cell.HasFormula Then
        引用到项目的字 = Trim$(合并格文字(cell))
        Exit Function
    End If
    formulaText = cell.Formula
    If Left$(formulaText, 1) = "=" Then formulaText = Mid$(formulaText, 2)
    formulaText = Replace$(formulaText, "$", "")
    bang = InStr(1, formulaText, "!")
    If bang < 2 Then
        引用到项目的字 = Trim$(合并格文字(cell))
        Exit Function
    End If
    sheetPart = Left$(formulaText, bang - 1)
    If Left$(sheetPart, 1) = "'" Then
        sheetPart = Mid$(sheetPart, 2)
        If Right$(sheetPart, 1) = "'" Then sheetPart = Left$(sheetPart, Len(sheetPart) - 1)
        sheetPart = Replace$(sheetPart, "''", "'")
    End If
    If StrComp(sheetPart, project.Name, vbTextCompare) <> 0 Then
        引用到项目的字 = Trim$(合并格文字(cell))
        Exit Function
    End If
    addr = Mid$(formulaText, bang + 1)
    If InStr(addr, ":") > 0 Or InStr(addr, "+") > 0 Or InStr(addr, "(") > 0 Then
        引用到项目的字 = Trim$(合并格文字(cell))
        Exit Function
    End If
    For i = 1 To Len(addr)
        If Mid$(addr, i, 1) >= "0" And Mid$(addr, i, 1) <= "9" Then
            letters = Left$(addr, i - 1)
            digits = Mid$(addr, i)
            Exit For
        End If
    Next i
    col = 列字母转号(letters)
    If col < 1 Or Len(digits) = 0 Or Not IsNumeric(digits) Then
        引用到项目的字 = Trim$(合并格文字(cell))
        Exit Function
    End If
    rowNum = CLng(digits)
    If rowNum < 1 Then
        引用到项目的字 = Trim$(合并格文字(cell))
        Exit Function
    End If
    引用到项目的字 = Trim$(合并格文字(project.Cells(rowNum, col)))
End Function

Private Function 列字母转号(ByVal letters As String) As Long
    Dim i As Long
    Dim ch As String
    Dim n As Long
    letters = UCase$(Trim$(letters))
    If Len(letters) = 0 Then Exit Function
    For i = 1 To Len(letters)
        ch = Mid$(letters, i, 1)
        If ch < "A" Or ch > "Z" Then Exit Function
        n = n * 26 + (Asc(ch) - Asc("A") + 1)
    Next i
    列字母转号 = n
End Function

Private Sub 删掉几行(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long)
    Dim header As Long
    Dim floor As Long
    Dim why As String
    If ws Is Nothing Or r2 < r1 Then Exit Sub
    header = 找到表头(ws)
    floor = header + 1
    ' 项目表整套都在表头下面，不能按分厂的数据起始行把上半截留下来。
    If Not 名单含(配置项目表, Trim$(ws.Name)) Then
        If 配置数据起 > floor Then floor = 配置数据起
    End If
    If r1 < floor Then r1 = floor
    If r2 < r1 Then Exit Sub
    On Error Resume Next
    Err.Clear
    ws.Rows(CStr(r1) & ":" & CStr(r2)).UnMerge
    Err.Clear
    ws.Rows(CStr(r1) & ":" & CStr(r2)).Delete
    If Err.Number <> 0 Then
        why = Err.Description
        On Error GoTo 0
        If Len(why) = 0 Then why = "删行失败"
        Err.Raise vbObjectError + 514, , "「" & ws.Name & "」" & why
    End If
    On Error GoTo 0
End Sub

Private Function 拆分要留(ByVal ws As Worksheet) As Boolean
    If ws Is Nothing Then Exit Function
    If 名单含(配置项目表, Trim$(ws.Name)) Then
        拆分要留 = True
        Exit Function
    End If
    拆分要留 = 是分厂表(ws)
End Function

Private Function 工作簿里的项目表(ByVal wb As Workbook) As Worksheet
    Dim name As Variant
    Dim ws As Worksheet
    If wb Is Nothing Or 配置项目表 Is Nothing Then Exit Function
    For Each name In 配置项目表
        Set ws = Nothing
        On Error Resume Next
        Set ws = wb.Worksheets(CStr(name))
        On Error GoTo 0
        If Not ws Is Nothing Then
            Set 工作簿里的项目表 = ws
            Exit Function
        End If
    Next name
End Function

Private Function 工作簿主名() As String
    Dim name As String
    Dim p As Long
    name = 本工作簿.Name
    p = InStrRev(name, ".")
    If p > 1 Then name = Left$(name, p - 1)
    工作簿主名 = 文件名可用(name)
End Function

Private Function 文件名可用(ByVal name As String) As String
    Dim bad As String
    Dim i As Long
    bad = "\/:*?""<>|"
    For i = 1 To Len(bad)
        name = Replace$(name, Mid$(bad, i, 1), "_")
    Next i
    name = Trim$(name)
    Do While Len(name) > 0
        If Right$(name, 1) = "." Or Right$(name, 1) = " " Then
            name = Left$(name, Len(name) - 1)
        Else
            Exit Do
        End If
    Loop
    If Len(name) = 0 Then name = "未命名"
    If Len(name) > 40 Then name = Left$(name, 40)
    文件名可用 = name
End Function

Private Function 不撞名的路径(ByVal folder As String, ByVal baseName As String, ByVal person As String) As String
    Dim path As String
    Dim n As Long
    path = folder & "\" & baseName & "_" & person & ".xlsm"
    n = 2
    Do While Len(Dir$(path)) > 0 And n < 50
        path = folder & "\" & baseName & "_" & person & "_" & CStr(n) & ".xlsm"
        n = n + 1
    Loop
    不撞名的路径 = path
End Function

Private Sub 还原拆分界面(ByVal oldCalc As XlCalculation, ByVal oldSec As Long)
    On Error Resume Next
    结束进度
    Application.Cursor = xlDefault
    Application.CutCopyMode = False
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    还原计算方式 oldCalc
    Application.AutomationSecurity = oldSec
    本工作簿.Activate
    On Error GoTo 0
End Sub

Private Sub 开始进度(ByVal title As String, ByVal total As Long)
    结束进度
    进度名 = title
    进度已做 = 0
    If total < 1 Then total = 1
    进度一共 = total
    进度开着 = True
    刷进度 "开始"
End Sub

Private Sub 进度改总数(ByVal total As Long)
    If Not 进度开着 Then Exit Sub
    If total < 1 Then total = 1
    进度一共 = total
    进度已做 = 0
End Sub

Private Sub 进度延到(ByVal total As Long)
    If Not 进度开着 Then Exit Sub
    If total < 进度已做 Then total = 进度已做
    If total < 1 Then total = 1
    进度一共 = total
End Sub

Private Sub 进度说(ByVal line As String)
    最后一步 = line
    If Not 进度开着 Then Exit Sub
    刷进度 line
End Sub

Private Sub 进度一步(ByVal line As String)
    If Not 进度开着 Then Exit Sub
    进度已做 = 进度已做 + 1
    ' 嵌套步骤多走几步时把总数跟着拉高，避免一直显示 7/7 满格却还在干后面的活。
    If 进度已做 > 进度一共 Then 进度一共 = 进度已做
    刷进度 line
End Sub

Private Sub 结束进度()
    If Not 进度开着 Then Exit Sub
    进度开着 = False
    Application.StatusBar = False
End Sub

Private Function 进度条文字(ByVal pos As Long) As String
    Dim n As Long
    Dim i As Long
    Dim s As String
    Dim total As Long
    total = 进度一共
    If total < 1 Then total = 1
    If pos < 0 Then pos = 0
    If pos > total Then pos = total
    n = CLng(pos * 16 / total)
    If n < 0 Then n = 0
    If n > 16 Then n = 16
    For i = 1 To n
        s = s & "#"
    Next i
    For i = n + 1 To 16
        s = s & "-"
    Next i
    进度条文字 = s
End Function

' 先把左下角画出来再往下做。不打开屏幕刷新，避免整表重画把窗口卡成未响应。
' 自动重算时先改成手动，否则一让出控制权就会把整本表算一遍。
Private Sub 亮状态栏(ByVal caption As String)
    On Error Resume Next
    If 状态让出中 Then Exit Sub
    If Application.Calculation <> xlCalculationManual Then
        If Not 按住过计算 Then
            按住前计算 = Application.Calculation
            按住过计算 = True
        End If
        Application.Calculation = xlCalculationManual
    End If
    Application.DisplayStatusBar = True
    Application.StatusBar = caption
    写上状态栏文字 caption
    状态让出中 = True
    DoEvents
    状态让出中 = False
    Application.StatusBar = caption
    写上状态栏文字 caption
    If 数值运行中 Then
        Application.ScreenUpdating = False
        Application.DisplayAlerts = False
        Application.EnableEvents = False
    End If
End Sub

Private Sub 写上状态栏文字(ByVal caption As String)
    Dim bar As LongPtr
    bar = 状态栏句柄()
    If bar = 0 Then Exit Sub
    SetWindowTextW bar, StrPtr(caption)
    InvalidateRect bar, 0, 1
    UpdateWindow bar
End Sub

Private Sub 还原计算方式(ByVal oldCalc As XlCalculation)
    Dim back As XlCalculation
    On Error Resume Next
    If 按住过计算 Then
        back = 按住前计算
        按住过计算 = False
    Else
        back = oldCalc
    End If
    Application.Calculation = back
End Sub

' 生成产销收尾专用：一律改回自动，不按进宏前的手动/半自动还原。
Private Sub 计算方式设为自动()
    On Error Resume Next
    按住过计算 = False
    Application.Calculation = xlCalculationAutomatic
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 状态栏句柄() As LongPtr
    Dim className As String
    Dim mainClass As String
    Dim mainWnd As LongPtr
    className = "EXCEL4"
    状态栏句柄 = FindWindowExW(Application.Hwnd, 0, StrPtr(className), 0)
    If 状态栏句柄 <> 0 Then Exit Function
    mainClass = "XLMAIN"
    mainWnd = FindWindowExW(0, 0, StrPtr(mainClass), 0)
    className = "EXCEL4"
    If mainWnd <> 0 Then 状态栏句柄 = FindWindowExW(mainWnd, 0, StrPtr(className), 0)
End Function

Private Sub 刷进度(ByVal line As String)
    Dim pos As Long
    Dim total As Long
    Dim caption As String
    On Error Resume Next
    pos = 进度已做
    total = 进度一共
    If total < 1 Then total = 1
    If pos < 0 Then pos = 0
    ' 分母用实际一共（可能被进度一步拉高），避免一直显示满格却还在干活。
    caption = 进度名 & "  [" & 进度条文字(pos) & "]  " & CStr(pos) & "/" & CStr(total) & "  " & line
    ' 只画状态栏。把屏幕刷新打开会重画整本表，窗口就变成未响应。
    亮状态栏 caption
End Sub

' 先把 Excel 拉到前面再弹。关着屏幕更新、或刚用定时器接着跑时，不拉到前面弹窗会等用户点一下 Excel 才出现。
Private Sub 弹出(ByVal text As String, ByVal buttons As VbMsgBoxStyle, ByVal title As String)
    On Error Resume Next
    If 按住过计算 Then 还原计算方式 按住前计算
    Application.Interactive = True
    Application.ScreenUpdating = True
    Application.StatusBar = False
    本工作簿.Activate
    AppActivate Application.Caption
    DoEvents
    On Error GoTo 0
    MsgBox text, buttons, title
End Sub

Private Function 读取配置(Optional ByVal 重新读 As Boolean) As Boolean
    Dim http As Object
    Dim body As String
    Dim tCfg As Single
    tCfg = Timer
    上次配置读取秒 = 0
    If 配置已读 And Not 重新读 Then
        读取配置 = True
        Exit Function
    End If
    If 重新读 And 更新后已读配置 And 配置已读 Then
        更新后已读配置 = False
        读取配置 = True
        Exit Function
    End If
    On Error Resume Next
    Set http = CreateObject("MSXML2.XMLHTTP")
    On Error GoTo Fail
    If http Is Nothing Then
        上次配置读取秒 = 格式耗时秒(tCfg)
        弹出 "这台 Excel 不能访问产销配置。", vbExclamation, "产销配置"
        Exit Function
    End If
    亮状态栏 "正在读取产销配置"
    http.Open "GET", 配置地址, False
    http.setRequestHeader "Accept", "application/json"
    http.send
    If Err.Number <> 0 Then GoTo Fail
    If http.Status <> 200 Then
        上次配置读取秒 = 格式耗时秒(tCfg)
        弹出 "读取产销配置失败，HTTP " & http.Status & "。", vbExclamation, "产销配置"
        Exit Function
    End If
    body = CStr(http.responseText)
    If InStr(1, body, """code"":200") = 0 Then
        上次配置读取秒 = 格式耗时秒(tCfg)
        弹出 "产销配置没有返回成功。", vbExclamation, "产销配置"
        Exit Function
    End If
    If 配置已读 And body = 配置正文 Then
        上次配置读取秒 = 格式耗时秒(tCfg)
        读取配置 = True
        Exit Function
    End If
    配置正文 = body
    Set 配置厂别 = JsonStrings(body, "plants")
    Set 配置旧厂 = JsonStrings(body, "formers")
    Set 配置旧厂从 = JsonStrings(body, "formerFrom")
    Set 配置旧厂到 = JsonStrings(body, "formerTo")
    Set 配置从不 = JsonStrings(body, "neverPlant")
    Set 配置套 = JsonStrings(body, "plantSuite")
    Set 配置集团套 = JsonStrings(body, "groupSuite")
    Set 配置停 = JsonStrings(body, "stopLabels")
    Set 配置跳过月 = JsonStrings(body, "skipMonth")
    Set 配置校验表 = JsonStrings(body, "checkSheets")
    Set 配置项目表 = JsonStrings(body, "projectSheets")
    Set 配置差异 = JsonStrings(body, "diffLabels")
    Set 配置被减 = JsonStrings(body, "diffMinuends")
    Set 配置减数 = JsonStrings(body, "diffSubtrahends")
    Set 配置上部集团类 = JsonStrings(body, "topGroupLabels")
    Set 配置上部部门类 = JsonStrings(body, "topDeptLabels")
    Set 配置上部部门 = JsonStrings(body, "topDeptNames")
    Set 配置上部各自 = JsonStrings(body, "topDeptOwn")
    定上部行号
    销售前缀 = JsonText(body, "salesPrefix")
    PMC名 = JsonText(body, "pmcLabel")
    项目瓶颈名 = JsonText(body, "projectBottleneck")
    分厂瓶颈名 = JsonText(body, "plantBottleneck")
    集团表名 = JsonText(body, "groupSheet")
    旧前缀 = JsonText(body, "legacyPlantPrefix")
    If 配置厂别.Count = 0 Or 配置套.Count = 0 Or Len(销售前缀) = 0 Or Len(集团表名) = 0 Then
        上次配置读取秒 = 格式耗时秒(tCfg)
        弹出 "产销配置缺少厂别或套起点。", vbExclamation, "产销配置"
        Exit Function
    End If
    Set 配置分厂表头 = JsonStrings(body, "plantFixed")
    配置分厂合计名 = JsonText(body, "plantTotalName")
    配置分厂备注名 = JsonText(body, "plantRemarkName")
    If Len(配置分厂合计名) = 0 Then 配置分厂合计名 = "Total"
    If Len(配置分厂备注名) = 0 Then 配置分厂备注名 = "备注"
    配置生效月 = JsonText(body, "yearEffectiveFrom")
    If Len(配置生效月) = 0 Then 配置生效月 = "2027-01"
    Set 配置分厂年 = JsonStrings(body, "yearPlantYears")
    Set 配置项目年 = JsonStrings(body, "yearProjectYears")
    If 配置分厂年.Count = 0 Then 配置分厂年.Add "2027"
    If 配置项目年.Count = 0 Then
        配置项目年.Add "2027"
        配置项目年.Add "2028"
    End If
    If JsonStrings(body, "plantDept").Count = 0 Or JsonStrings(body, "plantCategory").Count = 0 _
        Or 配置分厂表头.Count = 0 Then
        上次配置读取秒 = 格式耗时秒(tCfg)
        弹出 "产销配置缺少表头。", vbExclamation, "产销配置"
        Exit Function
    End If
    装好列别名
    配置已读 = True
    上次配置读取秒 = 格式耗时秒(tCfg)
    读取配置 = True
    Exit Function
Fail:
    上次配置读取秒 = 格式耗时秒(tCfg)
    弹出 "没有连上产销配置：" & Err.Description, vbExclamation, "产销配置"
    Err.Clear
End Function

Private Function JsonStrings(ByVal body As String, ByVal key As String) As Collection
    Dim result As New Collection
    Dim mark As String
    Dim p As Long
    Dim i As Long
    Dim ch As String
    Dim buf As String
    Dim quoting As Boolean
    Dim esc As Boolean
    Set JsonStrings = result
    mark = """" & key & """"
    p = InStr(1, body, mark)
    If p = 0 Then Exit Function
    p = InStr(p + Len(mark), body, "[")
    If p = 0 Then Exit Function
    i = p + 1
    Do While i <= Len(body)
        ch = Mid$(body, i, 1)
        If Not quoting Then
            If ch = "]" Then Exit Function
            If ch = """" Then
                quoting = True
                buf = ""
            End If
        ElseIf esc Then
            buf = buf & ch
            esc = False
        ElseIf ch = "\" Then
            esc = True
        ElseIf ch = """" Then
            result.Add buf
            quoting = False
        Else
            buf = buf & ch
        End If
        i = i + 1
    Loop
End Function

Private Function JsonText(ByVal body As String, ByVal key As String) As String
    Dim mark As String
    Dim p As Long
    Dim i As Long
    Dim ch As String
    Dim buf As String
    Dim esc As Boolean
    mark = """" & key & """:"""
    p = InStr(1, body, mark)
    If p = 0 Then Exit Function
    i = p + Len(mark)
    Do While i <= Len(body)
        ch = Mid$(body, i, 1)
        If esc Then
            buf = buf & ch
            esc = False
        ElseIf ch = "\" Then
            esc = True
        ElseIf ch = """" Then
            JsonText = buf
            Exit Function
        Else
            buf = buf & ch
        End If
        i = i + 1
    Loop
End Function

Private Function 名单含(ByVal names As Collection, ByVal text As String) As Boolean
    名单含 = 名称命中(text, names)
End Function

Private Function 年度原名(ByVal name As String) As String
    name = Trim$(name)
    If Len(name) > Len("_新年度") Then
        If Right$(name, Len("_新年度")) = "_新年度" Then
            年度原名 = Left$(name, Len(name) - Len("_新年度"))
            Exit Function
        End If
    End If
    年度原名 = name
End Function

' 改公式时，「旧_项目」「项目_新年度」都对回「项目」。⑩认表仍用原来的年度原名，旧表不当成当前表。
Private Function 年度公式表名(ByVal name As String) As String
    name = Trim$(name)
    If 年度是旧表名(name) Then name = Mid$(name, 3)
    年度公式表名 = 年度原名(name)
End Function

Private Function 年度是旧表名(ByVal name As String) As Boolean
    name = Trim$(CStr(name))
    If Len(name) < 3 Then Exit Function
    年度是旧表名 = (Left$(name, 2) = "旧_")
End Function

Private Function 年度旧名(ByVal name As String) As String
    Dim base As String
    base = Trim$(CStr(name))
    If 年度是旧表名(base) Then base = Mid$(base, 3)
    base = 年度原名(base)
    If Len("旧_" & base) > 31 Then
        年度旧名 = "旧_" & Left$(base, 31 - Len("旧_"))
    Else
        年度旧名 = "旧_" & base
    End If
End Function

Private Function 年度有表(ByVal name As String) As Boolean
    Dim ws As Worksheet
    name = Trim$(CStr(name))
    If Len(name) = 0 Then Exit Function
    On Error Resume Next
    Set ws = 本工作簿.Worksheets(name)
    On Error GoTo 0
    年度有表 = Not ws Is Nothing
End Function

Private Function 年度名单有(ByVal todo As Collection, ByVal name As String) As Boolean
    Dim item As Variant
    If todo Is Nothing Then Exit Function
    For Each item In todo
        If StrComp(CStr(item), CStr(name), vbTextCompare) = 0 Then
            年度名单有 = True
            Exit Function
        End If
    Next item
End Function

' 表名是 2000 这种数字时，Worksheets(2000) 会按下标找第 2000 张表，Excel 报下标越界。
Private Function 年度工作表(ByVal name As String) As Worksheet
    Dim key As String
    key = Trim$(CStr(name))
    If Len(key) = 0 Then
        Err.Raise vbObjectError + 702, , "表名是空的，对不上要改年度的表。"
    End If
    On Error Resume Next
    Set 年度工作表 = 本工作簿.Worksheets(key)
    On Error GoTo 0
    If 年度工作表 Is Nothing Then
        Err.Raise vbObjectError + 703, , "找不到表「" & key & "」。"
    End If
End Function

Private Function 年度当前表名() As Object
    Dim bag As Object
    Dim ws As Worksheet
    Set bag = CreateObject("Scripting.Dictionary")
    bag.CompareMode = 1
    For Each ws In 本工作簿.Worksheets
        bag.Add CStr(ws.Name), 1
    Next ws
    Set 年度当前表名 = bag
End Function

' 复制后不要按最后一张表取。Excel 可能把新表插在原表旁边，默认名是「项目 (2)」。
Private Function 年度是复制残留名(ByVal name As String, ByVal todo As Collection) As Boolean
    Dim srcName As Variant
    Dim prefix As String
    Dim tail As String
    Dim p As Long
    name = Trim$(CStr(name))
    p = InStrRev(name, " (")
    If p < 2 Then Exit Function
    If Right$(name, 1) <> ")" Then Exit Function
    prefix = Left$(name, p - 1)
    tail = Mid$(name, p + 2, Len(name) - p - 2)
    If Len(tail) = 0 Or Not IsNumeric(tail) Then Exit Function
    For Each srcName In todo
        If StrComp(prefix, CStr(srcName), vbTextCompare) = 0 Then
            年度是复制残留名 = True
            Exit Function
        End If
    Next srcName
End Function

Private Function 年度新出现的表(ByVal before As Object) As Worksheet
    Dim ws As Worksheet
    If before Is Nothing Then Exit Function
    For Each ws In 本工作簿.Worksheets
        If Not before.Exists(CStr(ws.Name)) Then
            Set 年度新出现的表 = ws
            Exit Function
        End If
    Next ws
End Function

Private Function 年度表头种类(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long, _
    ByRef yy As Long, ByRef mm As Long, ByRef dd As Long) As Long
    Dim title As String
    Dim v As Variant
    Dim n As Double
    yy = 0
    mm = 0
    dd = 0
    If ws Is Nothing Or headerRow < 1 Or col < 1 Then Exit Function
    title = 格子文字(ws.Cells(headerRow, col))
    title = Replace(title, "／", "/")
    title = Replace(title, "－", "-")
    If 解析月表头(title, yy, mm) Then
        dd = 1
        年度表头种类 = 1
        Exit Function
    End If
    If 解析周表头(title, yy, mm, dd) Then
        年度表头种类 = 2
        Exit Function
    End If
    On Error Resume Next
    v = ws.Cells(headerRow, col).Value2
    On Error GoTo 0
    If IsNumeric(v) Then
        n = CDbl(v)
        If n >= 32874 And n <= 73050 Then
            yy = Year(CDate(n))
            mm = Month(CDate(n))
            dd = Day(CDate(n))
            If InStr(title, "/") > 0 Then
                年度表头种类 = 2
            ElseIf dd = 8 Or dd = 15 Or dd = 22 Then
                年度表头种类 = 2
            ElseIf dd = 1 Then
                年度表头种类 = 1
            End If
        End If
    End If
End Function

' 改年度只扫表头末列。远列样例残留不当末列；配置年的月列周列要扫到，不能按 256 截掉。
Private Function 年度末列(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim lastCol As Long
    Dim c As Long
    Dim title As String
    Dim keep As Long
    Dim y As Long
    Dim m As Long
    Dim d As Long
    If ws Is Nothing Or headerRow < 1 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then lastCol = 1
    If lastCol > 扫描列上限 Then
        keep = 扫描列上限
        For c = 扫描列上限 + 1 To lastCol
            title = 格子文字(ws.Cells(headerRow, c))
            If 年度表头种类(ws, headerRow, c, y, m, d) > 0 Then
                keep = c
            ElseIf title = "Total" Or title = "备注" Then
                keep = c
            ElseIf Len(配置分厂合计名) > 0 And title = 配置分厂合计名 Then
                keep = c
            End If
        Next c
        lastCol = keep
    End If
    年度末列 = lastCol
End Function

' 改年度末行含返修。类别列从下往上找，不超过表头下 5000 行，不写到表底。
Private Function 年度末行(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim catCol As Long
    Dim lastRow As Long
    Dim cap As Long
    If ws Is Nothing Or headerRow < 1 Then Exit Function
    catCol = 找到列(ws, headerRow, "类别")
    If catCol < 1 Then catCol = 找到列(ws, headerRow, "业务分类")
    If catCol < 1 Then catCol = 1
    lastRow = 有限向上末行(ws, catCol, headerRow)
    cap = headerRow + 扫描行上限
    If cap > ws.Rows.Count Then cap = ws.Rows.Count
    If lastRow > cap Then lastRow = cap
    If lastRow < headerRow Then lastRow = headerRow
    年度末行 = lastRow
End Function

Private Function 年度对照名(ByVal names As Object, ByVal srcName As String) As String
    Dim key As String
    key = CStr(srcName)
    If names Is Nothing Or Len(key) = 0 Then
        Err.Raise vbObjectError + 704, , "「" & key & "」没有对应的新表。"
    End If
    If Not names.Exists(key) Then
        Err.Raise vbObjectError + 704, , "「" & key & "」没有对应的新表。"
    End If
    年度对照名 = CStr(names(key))
    If Len(年度对照名) = 0 Then
        Err.Raise vbObjectError + 704, , "「" & key & "」没有对应的新表。"
    End If
End Function

Private Function 是项目表(ByVal ws As Worksheet) As Boolean
    Dim name As String
    If ws Is Nothing Then Exit Function
    name = 年度原名(ws.Name)
    If 名单含(配置项目表, name) Then
        是项目表 = True
        Exit Function
    End If
    是项目表 = (name = "项目" Or name = "项目汇总")
End Function

' 表不能和合并格重叠。项目表如果被收成「表」，先拆开，信息区才能按套合成一块。
Private Sub 拆开表对象(ByVal ws As Worksheet)
    Dim lo As ListObject
    Dim i As Long
    If ws Is Nothing Then Exit Sub
    On Error Resume Next
    For i = ws.ListObjects.Count To 1 Step -1
        Set lo = ws.ListObjects(i)
        lo.Unlist
    Next i
    Err.Clear
End Sub

Private Function 名称命中(ByVal text As String, ByVal names As Collection) As Boolean
    Dim item As Variant
    If names Is Nothing Then Exit Function
    For Each item In names
        If text = CStr(item) Then
            名称命中 = True
            Exit Function
        End If
    Next item
End Function

Private Function 是停词(ByVal text As String) As Boolean
    是停词 = 名单含(配置停, text)
End Function

Private Function 是销售起(ByVal text As String) As Boolean
    If Len(销售前缀) = 0 Then Exit Function
    是销售起 = (Left$(text, Len(销售前缀)) = 销售前缀)
End Function

Private Function 是配置厂(ByVal name As String) As Boolean
    Dim rest As String
    If 名单含(配置厂别, name) Or 名单含(配置旧厂, name) Then
        是配置厂 = True
        Exit Function
    End If
    If Len(旧前缀) = 0 Then Exit Function
    If Left$(name, Len(旧前缀)) <> 旧前缀 Then Exit Function
    rest = Mid$(name, Len(旧前缀) + 1)
    是配置厂 = 名单含(配置厂别, rest) Or 名单含(配置旧厂, rest)
End Function

Private Function 表范围(ByVal ws As Worksheet) As String
    Dim name As String
    If ws Is Nothing Then
        表范围 = "plant"
        Exit Function
    End If
    name = Trim$(ws.Name)
    If 名单含(配置项目表, name) Then
        表范围 = "project"
        Exit Function
    End If
    If name = 集团表名 Then
        表范围 = "group"
        Exit Function
    End If
    表范围 = "plant"
End Function

Private Function 列角色(ByVal title As String) As String
    Select Case title
        Case "部门": 列角色 = "Dept"
        Case "类别", "业务分类": 列角色 = "Category"
        Case "项目号": 列角色 = "ProjectNo"
        Case "RD/智禾 PC": 列角色 = "Pc"
        Case "机种-DP/MRP": 列角色 = "Model"
        Case "客户": 列角色 = "Customer"
        Case "配置": 列角色 = "Config"
        Case "速率": 列角色 = "Rate"
        Case "Total": 列角色 = "Total"
        Case "备注": 列角色 = "Remark"
    End Select
End Function

' 表头别名在读配置时一次拆好。后面认每一张表的列，只查这份，不再读配置。
Private Sub 装好列别名()
    Dim scopes As Variant
    Dim titles As Variant
    Dim scope As Variant
    Dim title As Variant
    Dim role As String
    Dim names As Collection
    Dim key As String
    Set 快查别名 = CreateObject("Scripting.Dictionary")
    scopes = Array("plant", "project", "group")
    titles = Array("部门", "类别", "业务分类", "项目号", "RD/智禾 PC", "机种-DP/MRP", "客户", "配置", "速率", "Total", "备注")
    For Each scope In scopes
        For Each title In titles
            role = 列角色(CStr(title))
            key = CStr(scope) & "|" & role & "|" & CStr(title)
            Set names = New Collection
            If Len(role) > 0 And Len(配置正文) > 0 Then Set names = JsonStrings(配置正文, CStr(scope) & role)
            If names.Count = 0 Then names.Add CStr(title)
            记入 快查别名, key, names
        Next title
    Next scope
End Sub

Private Function 列别名(ByVal ws As Worksheet, ByVal title As String) As Collection
    Dim role As String
    Dim names As Collection
    Dim cacheKey As String
    role = 列角色(title)
    If 快查别名 Is Nothing Then Set 快查别名 = CreateObject("Scripting.Dictionary")
    cacheKey = 表范围(ws) & "|" & role & "|" & title
    If 快查别名.Exists(cacheKey) Then
        Set 列别名 = 快查别名(cacheKey)
        Exit Function
    End If
    If role = "" Or Len(配置正文) = 0 Then
        Set names = New Collection
        names.Add title
    Else
        Set names = JsonStrings(配置正文, 表范围(ws) & role)
        If names.Count = 0 Then names.Add title
    End If
    记入 快查别名, cacheKey, names
    Set 列别名 = names
End Function

Private Function 文本是Total列(ByVal ws As Worksheet, ByVal text As String) As Boolean
    Dim names As Collection
    Dim item As Variant
    Dim n As String
    Set names = 列别名(ws, "Total")
    For Each item In names
        n = CStr(item)
        If n = "" Then GoTo NextTotalName
        If text = n Or Left$(text, Len(n) + 1) = n & "-" Then
            文本是Total列 = True
            Exit Function
        End If
NextTotalName:
    Next item
End Function

Private Function 当前Total名(ByVal ws As Worksheet) As String
    Dim names As Collection
    Set names = 列别名(ws, "Total")
    If names Is Nothing Then Exit Function
    If names.Count = 0 Then Exit Function
    当前Total名 = CStr(names(1))
End Function

Private Function 是套键列(ByVal ws As Worksheet, ByVal title As String) As Boolean
    是套键列 = 名称命中(title, 列别名(ws, "项目号")) _
        Or 名称命中(title, 列别名(ws, "机种-DP/MRP")) _
        Or 名称命中(title, 列别名(ws, "客户")) _
        Or 名称命中(title, 列别名(ws, "配置"))
End Function

Private Function 套跨度(ByVal ws As Worksheet) As Long
    Dim n As Long
    If Not ws Is Nothing Then
        If Trim$(ws.Name) = 集团表名 Then
            If Not 配置集团套 Is Nothing Then n = 配置集团套.Count
        End If
    End If
    If n < 1 Then
        If Not 配置套 Is Nothing Then n = 配置套.Count
    End If
    If n < 1 Then n = 1
    套跨度 = n
End Function

Private Function 第几个(ByVal names As Collection, ByVal index0 As Long) As String
    If names Is Nothing Then Exit Function
    If index0 < 0 Or index0 + 1 > names.Count Then Exit Function
    第几个 = CStr(names(index0 + 1))
End Function

Private Function 找到项目表() As Worksheet
    Dim name As Variant
    Dim ws As Worksheet
    If 配置项目表 Is Nothing Then Exit Function
    For Each name In 配置项目表
        Set ws = Nothing
        On Error Resume Next
        Set ws = 本工作簿.Worksheets(CStr(name))
        On Error GoTo 0
        If Not ws Is Nothing Then
            Set 找到项目表 = ws
            Exit Function
        End If
    Next name
End Function

Private Function 差异被减(ByVal label As String) As String
    差异被减 = 平行项(配置差异, 配置被减, label)
End Function

Private Function 差异减数(ByVal label As String) As String
    差异减数 = 平行项(配置差异, 配置减数, label)
End Function

Private Function 平行项(ByVal keys As Collection, ByVal vals As Collection, ByVal key As String) As String
    Dim i As Long
    If keys Is Nothing Or vals Is Nothing Then Exit Function
    For i = 1 To keys.Count
        If CStr(keys(i)) = key And i <= vals.Count Then
            平行项 = CStr(vals(i))
            Exit Function
        End If
    Next i
End Function

Private Function 上部行要刷新(ByVal ws As Worksheet, ByVal r As Long, ByVal catCol As Long, _
    ByVal deptCol As Long, ByVal blockStart As Long, ByVal firstBlock As Boolean) As Boolean
    Dim cat As String
    If (配置上部集团类 Is Nothing Or 配置上部集团类.Count = 0) _
        And (配置上部部门类 Is Nothing Or 配置上部部门类.Count = 0) Then
        上部行要刷新 = True
        Exit Function
    End If
    cat = 格子文字(ws.Cells(r, catCol))
    If firstBlock Then
        上部行要刷新 = 名单含(配置上部集团类, cat)
        Exit Function
    End If
    If Not 名单含(配置上部部门类, cat) Then Exit Function
    If 配置上部部门 Is Nothing Or 配置上部部门.Count = 0 Then
        上部行要刷新 = True
        Exit Function
    End If
    上部行要刷新 = 名单含(配置上部部门, 格子文字(ws.Cells(blockStart, deptCol)))
End Function

' 按配置厂别建表。第 1 行是表头副本，接着是上部 Total 的空行，再是组合行和正式表头。
' 只填表头、组合、类别和项目信息。月格、周格先空着。上部 Total 的格子先留空。
' 销售预测括号里的厂，以及投产厂别行里已有数的厂，各有一套。已有套的分厂表不覆盖。
Private Sub 填充分厂套(ByRef made As Long, ByRef blocks As Long, ByRef skipped As Long)
    Dim project As Worksheet
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim endR As Long
    Dim text As String
    Dim cats As Variant
    Dim byPlant As Object
    Dim targets As Object
    Dim plant As Variant
    Dim name As String
    Dim ws As Worksheet
    Dim pack As Collection
    Dim item As Variant
    made = 0
    blocks = 0
    skipped = 0
    Set project = 找到项目表()
    If project Is Nothing Then Exit Sub
    headerRow = 找到表头(project)
    catCol = 找到列(project, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(project, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Sub
    lastCol = project.Cells(headerRow, project.Columns.Count).End(xlToLeft).Column
    lastRow = project.Cells(project.Rows.Count, catCol).End(xlUp).Row
    If lastRow <= headerRow Then Exit Sub
    cats = 读列(project, catCol, headerRow + 1, lastRow)
    Set byPlant = CreateObject("Scripting.Dictionary")
    If Not 配置厂别 Is Nothing Then
        For Each plant In 配置厂别
            name = Trim$(CStr(plant))
            If Len(name) > 0 And Not 名字是五百零一(name) Then
                If Not byPlant.Exists(name) Then
                    Set pack = New Collection
                    记入 byPlant, name, pack
                End If
            End If
        Next plant
    End If
    r = headerRow + 1
    Do While r <= lastRow
        text = 列项(cats, r - headerRow)
        If 是停词(text) Then Exit Do
        If 是销售起(text) Then
            endR = 下一套起始(cats, headerRow, r, lastRow) - 1
            If endR < r Then endR = r
            Set targets = 这套要去的厂(project, r, endR, catCol, headerRow, lastCol, text)
            If targets.Count = 0 Then
                skipped = skipped + 1
            Else
                For Each plant In targets.Keys
                    name = CStr(plant)
                    If 名字是五百零一(name) Then GoTo NextTarget
                    If Not byPlant.Exists(name) Then
                        Set pack = New Collection
                        记入 byPlant, name, pack
                    End If
                    byPlant(name).Add CStr(r) & "|" & CStr(endR) & "|" & CStr(targets(name))
NextTarget:
                Next plant
            End If
            r = endR + 1
        Else
            r = r + 1
        End If
    Loop
    进度改总数 byPlant.Count * 2
    For Each plant In byPlant.Keys
        name = CStr(plant)
        进度说 "正在写分厂表 " & name
        Set ws = 取或建分厂表(name, project, headerRow, lastCol, made)
        If Not ws Is Nothing Then
            If Not 分厂已有套(ws) Then
                blocks = blocks + 写入厂内套(ws, project, byPlant(name), catCol, headerRow, lastCol)
            End If
        End If
        进度一步 name & " 分厂表已写好"
    Next plant
    进度说 "正在排列表顺序"
    排分厂顺序 project, byPlant
    进度说 "正在冻结表头"
    For Each plant In byPlant.Keys
        On Error Resume Next
        Set ws = 本工作簿.Worksheets(CStr(plant))
        On Error GoTo 0
        If Not ws Is Nothing Then 钉住分厂表头 ws
    Next plant
End Sub

Private Function 下一套起始(ByVal cats As Variant, ByVal headerRow As Long, ByVal fromRow As Long, _
    ByVal lastRow As Long) As Long
    Dim r As Long
    Dim text As String
    For r = fromRow + 1 To lastRow
        text = 列项(cats, r - headerRow)
        If 是停词(text) Or 是销售起(text) Then
            下一套起始 = r
            Exit Function
        End If
    Next r
    下一套起始 = lastRow + 1
End Function

Private Function 这套要去的厂(ByVal project As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal catCol As Long, ByVal headerRow As Long, ByVal lastCol As Long, ByVal salesText As String) As Object
    Dim targets As Object
    Dim cats As Variant
    Dim r As Long
    Dim text As String
    Dim salesName As String
    Dim token As String
    Set targets = CreateObject("Scripting.Dictionary")
    Set 这套要去的厂 = targets
    salesName = 厂表名(括号内(salesText))
    If Len(salesName) > 0 Then targets(salesName) = salesName
    If r2 < r1 Or catCol < 1 Then Exit Function
    cats = 读列(project, catCol, r1, r2)
    For r = r1 To r2
        text = 列项(cats, r - r1 + 1)
        If InStr(1, text, "投产厂别") > 0 Then
            token = 厂表名(括号内(text))
            If Len(token) > 0 Then
                If 动态列有数(project, r, headerRow, catCol, lastCol) Then
                    If Len(salesName) > 0 Then
                        targets(token) = salesName
                    Else
                        targets(token) = token
                    End If
                End If
            End If
        End If
    Next r
End Function

' 括号内厂名 → 分厂页签名。现用厂别原样；旧厂名按产销配置 formerFrom→formerTo 换成现名。
Private Function 厂表名(ByVal token As String) As String
    Dim name As String
    Dim rest As String
    Dim mapped As String
    name = Trim$(token)
    If Len(name) = 0 Then Exit Function
    If 名字是五百零一(name) Then Exit Function
    If InStr(1, name, "需填写") > 0 Then Exit Function
    If 名单含(配置厂别, name) Then
        厂表名 = name
        Exit Function
    End If
    If 名单含(配置旧厂, name) Then
        mapped = 旧厂换成新厂(name)
        If Len(mapped) > 0 Then
            厂表名 = mapped
        Else
            厂表名 = name
        End If
        Exit Function
    End If
    If Len(旧前缀) > 0 Then
        If Left$(name, Len(旧前缀)) = 旧前缀 Then
            rest = Mid$(name, Len(旧前缀) + 1)
            If 名单含(配置厂别, rest) Then
                If 名字是五百零一(rest) Then Exit Function
                厂表名 = rest
                Exit Function
            End If
            If 名单含(配置旧厂, rest) Then
                If 名字是五百零一(rest) Then Exit Function
                mapped = 旧厂换成新厂(rest)
                If Len(mapped) > 0 Then
                    厂表名 = mapped
                Else
                    厂表名 = rest
                End If
                Exit Function
            End If
        End If
    End If
End Function

Private Function 括号内(ByVal text As String) As String
    Dim p1 As Long
    Dim p2 As Long
    Dim openLen As Long
    p1 = InStr(1, text, "（")
    openLen = 1
    If p1 = 0 Then
        p1 = InStr(1, text, "(")
    End If
    If p1 = 0 Then Exit Function
    If Mid$(text, p1, 1) = "（" Then
        p2 = InStr(p1 + 1, text, "）")
    Else
        p2 = InStr(p1 + 1, text, ")")
    End If
    If p2 <= p1 Then Exit Function
    括号内 = Trim$(Mid$(text, p1 + openLen, p2 - p1 - openLen))
End Function

Private Function 动态列有数(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal headerRow As Long, _
    ByVal catCol As Long, ByVal lastCol As Long) As Boolean
    Dim vals As Variant
    Dim c As Long
    Dim v As Variant
    If lastCol <= catCol Then Exit Function
    vals = 读列横(ws, rowNum, lastCol)
    For c = catCol + 1 To lastCol
        If 是周列(ws, headerRow, c) Or 是月列(ws, headerRow, c) Then
            On Error Resume Next
            If IsArray(vals) Then
                v = vals(1, c)
            ElseIf c = 1 Then
                v = vals
            Else
                v = Empty
            End If
            On Error GoTo 0
            If Not IsError(v) Then
                If IsNumeric(v) And Not IsEmpty(v) Then
                    If CDbl(v) <> 0 Then
                        动态列有数 = True
                        Exit Function
                    End If
                End If
            End If
        End If
    Next c
End Function

Private Function 取或建分厂表(ByVal plantName As String, ByVal project As Worksheet, _
    ByVal headerRow As Long, ByVal lastCol As Long, ByRef made As Long) As Worksheet
    Dim ws As Worksheet
    Dim sheetName As String
    Dim prev As Worksheet
    If 名字是五百零一(plantName) Then Exit Function
    If 新表瓶颈来源 Is Nothing Then Set 新表瓶颈来源 = CreateObject("Scripting.Dictionary")
    Set prev = 同厂最新表(plantName)
    If Not prev Is Nothing Then 把现有分厂改成旧表 prev, plantName
    sheetName = plantName
    If 有这张表(sheetName) Then sheetName = 不重名的表名(plantName)
    If Len(sheetName) = 0 Then Exit Function
    Set ws = 本工作簿.Worksheets.Add(After:=project)
    On Error Resume Next
    ws.Name = sheetName
    If Err.Number <> 0 Then
        Err.Clear
        Application.DisplayAlerts = False
        ws.Delete
        Application.DisplayAlerts = True
        Exit Function
    End If
    On Error GoTo 0
    铺分厂版式 ws, project, headerRow, lastCol
    清表缓存 ws
    钉住分厂表头 ws
    made = made + 1
    If Not prev Is Nothing Then
        If StrComp(prev.Name, plantName & "_旧", vbTextCompare) = 0 Then
            引用从旧表改回 prev.Name, ws.Name
            记入 新表瓶颈来源, ws.Name, prev.Name
        End If
    End If
    Set 取或建分厂表 = ws
End Function

' 原名还被占着时才用到。先改成原名_旧，新表仍用原名。
Private Sub 把现有分厂改成旧表(ByVal prev As Worksheet, ByVal baseName As String)
    Dim oldName As String
    Dim oldAlerts As Boolean
    If prev Is Nothing Then Exit Sub
    baseName = Trim$(baseName)
    If Len(baseName) = 0 Then Exit Sub
    oldName = baseName & "_旧"
    If Len(oldName) > 31 Then oldName = Left$(baseName, 31 - Len("_旧")) & "_旧"
    oldAlerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    On Error Resume Next
    If 有这张表(oldName) Then
        If StrComp(prev.Name, oldName, vbTextCompare) <> 0 Then
            本工作簿.Worksheets(oldName).Delete
        End If
    End If
    If StrComp(prev.Name, oldName, vbTextCompare) <> 0 Then prev.Name = oldName
    If 有这张表(baseName) Then
        If StrComp(本工作簿.Worksheets(baseName).Name, prev.Name, vbTextCompare) <> 0 Then
            本工作簿.Worksheets(baseName).Delete
        End If
    End If
    Err.Clear
    Application.DisplayAlerts = oldAlerts
    On Error GoTo 0
End Sub

' 改名时 Excel 会把引用跟着改到旧表。除旧表自己以外，改回新表。
Private Sub 引用从旧表改回(ByVal oldName As String, ByVal newName As String)
    Dim ws As Worksheet
    Dim cell As Range
    Dim f As String
    Dim fromToken As String
    Dim toToken As String
    If Len(oldName) = 0 Or Len(newName) = 0 Then Exit Sub
    fromToken = "'" & Replace$(oldName, "'", "''") & "'!"
    toToken = "'" & Replace$(newName, "'", "''") & "'!"
    For Each ws In 本工作簿.Worksheets
        If StrComp(ws.Name, oldName, vbTextCompare) = 0 Then GoTo NextWs
        On Error Resume Next
        For Each cell In ws.UsedRange.SpecialCells(xlCellTypeFormulas)
            f = cell.Formula
            If InStr(1, f, fromToken, vbBinaryCompare) > 0 Then
                cell.Formula = Replace$(f, fromToken, toToken)
            End If
        Next cell
        Err.Clear
        On Error GoTo 0
NextWs:
    Next ws
End Sub

' 原名还空着就用原名。已经被占住时，从原名_2 起找一个空名。
Private Function 不重名的表名(ByVal baseName As String) As String
    Dim n As Long
    Dim candidate As String
    baseName = Trim$(baseName)
    If Len(baseName) = 0 Then Exit Function
    If Not 有这张表(baseName) Then
        不重名的表名 = baseName
        Exit Function
    End If
    For n = 2 To 50
        candidate = baseName & "_" & CStr(n)
        If Len(candidate) > 31 Then candidate = Left$(baseName, 31 - Len("_" & CStr(n))) & "_" & CStr(n)
        If Not 有这张表(candidate) Then
            不重名的表名 = candidate
            Exit Function
        End If
    Next n
End Function

Private Function 有这张表(ByVal name As String) As Boolean
    Dim ws As Worksheet
    If Len(name) = 0 Then Exit Function
    On Error Resume Next
    Set ws = 本工作簿.Worksheets(name)
    On Error GoTo 0
    有这张表 = Not ws Is Nothing
End Function

' 1000_旧、1000_2 仍算 1000。原名本身是厂别时直接用原名。
Private Function 厂别本名(ByVal name As String) As String
    Dim p As Long
    Dim head As String
    Dim tail As String
    name = Trim$(name)
    If 是配置厂(name) Then
        厂别本名 = name
        Exit Function
    End If
    p = InStrRev(name, "_")
    If p < 2 Then Exit Function
    head = Left$(name, p - 1)
    tail = Mid$(name, p + 1)
    If Len(tail) = 0 Then Exit Function
    If 是配置厂(head) Then
        If tail = "旧" Or tail = "新年度" Or IsNumeric(tail) Then 厂别本名 = head
    End If
End Function

Private Function 是旧分厂表(ByVal name As String) As Boolean
    name = Trim$(name)
    If Len(name) < 3 Then Exit Function
    If Right$(name, 2) <> "_旧" Then Exit Function
    是旧分厂表 = 是配置厂(Left$(name, Len(name) - 2))
End Function

' 原名是 0，旧表是 -1，原名_2 才是 2。合计跟原名，不跟旧表。
Private Function 厂表序号(ByVal name As String) As Long
    Dim base As String
    Dim p As Long
    Dim tail As String
    base = 厂别本名(name)
    If Len(base) = 0 Then Exit Function
    If StrComp(Trim$(name), base, vbTextCompare) = 0 Then Exit Function
    p = InStrRev(name, "_")
    If p < 2 Then Exit Function
    tail = Mid$(name, p + 1)
    If tail = "旧" Then
        厂表序号 = -1
    ElseIf IsNumeric(tail) Then
        厂表序号 = CLng(tail)
    End If
End Function

Private Function 同厂最新表(ByVal plantName As String) As Worksheet
    Dim ws As Worksheet
    Dim best As Worksheet
    Dim bestN As Long
    Dim n As Long
    plantName = Trim$(plantName)
    If Len(plantName) = 0 Then Exit Function
    bestN = -1
    For Each ws In 本工作簿.Worksheets
        If 厂别本名(ws.Name) = plantName Then
            n = 厂表序号(ws.Name)
            If best Is Nothing Or n > bestN Then
                Set best = ws
                bestN = n
            End If
        End If
    Next ws
    Set 同厂最新表 = best
End Function

Private Sub 抄新表瓶颈()
    Dim newName As Variant
    Dim dest As Worksheet
    Dim src As Worksheet
    If 新表瓶颈来源 Is Nothing Then Exit Sub
    For Each newName In 新表瓶颈来源.Keys
        Set dest = Nothing
        Set src = Nothing
        On Error Resume Next
        Set dest = 本工作簿.Worksheets(CStr(newName))
        Set src = 本工作簿.Worksheets(CStr(新表瓶颈来源(newName)))
        On Error GoTo 0
        If Not dest Is Nothing And Not src Is Nothing Then 抄一张瓶颈 dest, src
    Next newName
End Sub

Private Sub 抄一张瓶颈(ByVal dest As Worksheet, ByVal src As Worksheet)
    Dim header As Long
    Dim catCol As Long
    Dim srcHeader As Long
    Dim lastRow As Long
    Dim lastCol As Long
    Dim r As Long
    Dim c As Long
    Dim label As String
    Dim key As String
    Dim occ As Long
    Dim destRow As Long
    Dim srcRow As Long
    Dim srcCol As Long
    Dim v As Variant
    label = 分厂瓶颈名
    If Len(label) = 0 Then label = "瓶颈投产-物料"
    header = 找到表头(dest)
    catCol = 找到列(dest, header, "类别")
    If catCol = 0 Then catCol = 找到列(dest, header, "业务分类")
    srcHeader = 找到表头(src)
    If header < 1 Or catCol < 1 Or srcHeader < 1 Then Exit Sub
    lastRow = dest.Cells(dest.Rows.Count, catCol).End(xlUp).Row
    lastCol = dest.Cells(header, dest.Columns.Count).End(xlToLeft).Column
    For r = header + 1 To lastRow
        If 是停词(格子文字(dest.Cells(r, catCol))) Then Exit For
        If Not 是销售起(格子文字(dest.Cells(r, catCol))) Then GoTo NextSuite
        key = 套键(dest, r)
        occ = 本行次数(dest, header, catCol, r, key)
        destRow = 厂别套中的行(dest, key, occ, label)
        srcRow = 厂别套中的行(src, key, occ, label)
        If destRow < 1 Or srcRow < 1 Then GoTo NextSuite
        For c = catCol + 1 To lastCol
            If Not 是周列(dest, header, c) Then GoTo NextWeek
            srcCol = 同周列(src, srcHeader, 表头文本(dest, header, c))
            If srcCol < 1 Then GoTo NextWeek
            v = src.Cells(srcRow, srcCol).Value2
            If IsError(v) Or IsEmpty(v) Then GoTo NextWeek
            If IsNumeric(v) Then dest.Cells(destRow, c).Value = CDbl(v)
NextWeek:
        Next c
NextSuite:
    Next r
End Sub

Private Function 同周列(ByVal ws As Worksheet, ByVal header As Long, ByVal title As String) As Long
    Dim want As String
    Dim lastCol As Long
    Dim c As Long
    want = 周表头键(title)
    If Len(want) = 0 Then
        同周列 = 表头找到(ws, title)
        Exit Function
    End If
    lastCol = ws.Cells(header, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastCol
        If 周表头键(表头文本(ws, header, c)) = want Then
            同周列 = c
            Exit Function
        End If
    Next c
End Function

' 第 1 行到第 N 行是上部 Total（第 1 行是表头副本）。N+1 留空。
' N+2 是组合行，N+3 是正式表头。项目从 N+4 起。
' 固定列按产销配置的分厂表头顺序写。月份、合计、备注、周列接在后面。
' 列宽、行高按分厂表自己的规格，不沿用「项目」表的列宽。
' 列组合也不抄项目表：固定区两组展开，月份和锚点月之前的周收起。
Private Sub 铺分厂版式(ByVal ws As Worksheet, ByVal project As Worksheet, _
    ByVal srcHeader As Long, ByVal lastCol As Long)
    Dim c As Long
    Dim srcGroup As Long
    Dim weekRow As Long
    Dim catCol As Long
    Dim srcCol As Long
    Dim title As String
    Dim months As Collection
    Dim monthKey As Variant
    Dim weekSrc() As Long
    Dim weekN As Long
    Dim srcOf() As Long
    Dim destCol As Long
    Dim i As Long
    Dim weekAt As Long
    Dim need As Long
    Dim styleCol As Long
    Dim head As Variant
    If srcHeader < 1 Or lastCol < 1 Then Exit Sub
    If 配置表头行 < 1 Or 配置数据起 < 1 Then 定上部行号
    weekRow = 配置表头行 - 1
    srcGroup = srcHeader - 1
    catCol = 找到列(project, srcHeader, "类别")
    If catCol = 0 Then catCol = 找到列(project, srcHeader, "业务分类")
    If catCol < 1 Then Exit Sub
    ws.Outline.SummaryColumn = xlSummaryOnRight
    ws.Outline.SummaryRow = xlSummaryBelow
    ReDim weekSrc(1 To lastCol)
    weekN = 0
    For srcCol = catCol + 1 To lastCol
        title = 格子文字(project.Cells(srcHeader, srcCol))
        If 文本是周列(title) Then
            weekN = weekN + 1
            weekSrc(weekN) = srcCol
        End If
    Next srcCol
    只留两年周列 project, srcHeader, weekSrc, weekN
    Set months = 周列排成月份(project, srcHeader, weekSrc, weekN, catCol, lastCol)
    need = 配置分厂表头.Count + months.Count + 2 + weekN
    If need < 1 Then need = 1
    ReDim srcOf(1 To need)
    destCol = 0
    For Each head In 配置分厂表头
        title = Trim$(CStr(head))
        If Len(title) = 0 Then GoTo NextFixed
        destCol = destCol + 1
        srcCol = 找到列(project, srcHeader, title)
        srcOf(destCol) = srcCol
        styleCol = srcCol
        If styleCol < 1 Then styleCol = catCol
        落到表头 project, srcHeader, styleCol, ws, destCol, title, srcGroup, weekRow
NextFixed:
    Next head
    For Each monthKey In months
        destCol = destCol + 1
        srcOf(destCol) = 0
        落到表头 project, srcHeader, catCol, ws, destCol, CStr(monthKey), srcGroup, weekRow
    Next monthKey
    destCol = destCol + 1
    srcOf(destCol) = 0
    落到表头 project, srcHeader, catCol, ws, destCol, 配置分厂合计名, srcGroup, weekRow
    destCol = destCol + 1
    srcOf(destCol) = 0
    落到表头 project, srcHeader, catCol, ws, destCol, 配置分厂备注名, srcGroup, weekRow
    weekAt = destCol + 1
    For i = 1 To weekN
        destCol = destCol + 1
        srcCol = weekSrc(i)
        srcOf(destCol) = srcCol
        title = 格子文字(project.Cells(srcHeader, srcCol))
        落到表头 project, srcHeader, srcCol, ws, destCol, title, srcGroup, weekRow
    Next i
    If weekN > 1 And weekRow > 1 And weekRow <> 配置表头行 Then
        合并组合相同字 ws, weekRow, weekAt, weekAt + weekN - 1
    End If
    ws.Rows(1).RowHeight = 28
    If 配置表头行 > 1 Then
        ws.Rows(配置表头行).RowHeight = 28
        定列宽 ws, 配置表头行, destCol
    Else
        定列宽 ws, 1, destCol
    End If
    If weekRow > 1 And weekRow <> 配置表头行 Then ws.Rows(weekRow).RowHeight = 18
    铺分厂列组合 ws, project, srcHeader
    If 配置表头行 > 4 Then
        On Error Resume Next
        ws.Rows("1:" & CStr(配置表头行 - 3)).Group
        On Error GoTo 0
    End If
End Sub

' 集团汇总表头：项目信息列 + 月份 + Total + 备注。不放周列，倍数也不带过来。
Private Sub 铺集团版式(ByVal ws As Worksheet, ByVal project As Worksheet)
    Dim srcHeader As Long
    Dim lastCol As Long
    Dim oldLast As Long
    Dim catCol As Long
    Dim c As Long
    Dim title As String
    Dim destCol As Long
    Dim weekRow As Long
    Dim srcGroup As Long
    Dim months As Collection
    Dim monthKey As Variant
    Dim weekSrc() As Long
    Dim weekN As Long
    Dim srcCol As Long
    If ws Is Nothing Or project Is Nothing Then Exit Sub
    If 配置表头行 < 1 Or 配置数据起 < 1 Then 定上部行号
    srcHeader = 找到表头(project)
    If srcHeader < 1 Then Exit Sub
    lastCol = project.Cells(srcHeader, project.Columns.Count).End(xlToLeft).Column
    catCol = 找到列(project, srcHeader, "类别")
    If catCol = 0 Then catCol = 找到列(project, srcHeader, "业务分类")
    If catCol < 1 Or lastCol < 1 Then Exit Sub
    oldLast = 1
    On Error Resume Next
    oldLast = ws.UsedRange.Column + ws.UsedRange.Columns.Count - 1
    ws.Cells.UnMerge
    ws.Cells.ClearOutline
    ws.Rows.Hidden = False
    ws.Columns.Hidden = False
    On Error GoTo 0
    ws.Cells.Clear
    weekRow = 配置表头行 - 1
    srcGroup = srcHeader - 1
    If srcGroup < 1 Then srcGroup = 0
    ReDim weekSrc(1 To lastCol)
    weekN = 0
    For srcCol = catCol + 1 To lastCol
        title = 格子文字(project.Cells(srcHeader, srcCol))
        If 文本是周列(title) Then
            weekN = weekN + 1
            weekSrc(weekN) = srcCol
        End If
    Next srcCol
    只留两年周列 project, srcHeader, weekSrc, weekN
    Set months = 周列排成月份(project, srcHeader, weekSrc, weekN, catCol, lastCol)
    destCol = 0
    For c = 1 To catCol
        title = 格子文字(project.Cells(srcHeader, c))
        If title = "倍数" Then GoTo NextIdCol
        destCol = destCol + 1
        If title = "业务分类" Then title = "类别"
        落到表头 project, srcHeader, c, ws, destCol, title, srcGroup, weekRow
NextIdCol:
    Next c
    For Each monthKey In months
        destCol = destCol + 1
        落到表头 project, srcHeader, catCol, ws, destCol, CStr(monthKey), srcGroup, weekRow
    Next monthKey
    destCol = destCol + 1
    落到表头 project, srcHeader, catCol, ws, destCol, "Total", srcGroup, weekRow
    destCol = destCol + 1
    落到表头 project, srcHeader, catCol, ws, destCol, "备注", srcGroup, weekRow
    ws.Rows(1).RowHeight = 28
    If 配置表头行 > 1 Then
        ws.Rows(配置表头行).RowHeight = 28
        定列宽 ws, 配置表头行, destCol
    Else
        定列宽 ws, 1, destCol
    End If
    If weekRow > 1 And weekRow <> 配置表头行 Then ws.Rows(weekRow).RowHeight = 18
    If oldLast > destCol Then
        On Error Resume Next
        ws.Range(ws.Columns(destCol + 1), ws.Columns(oldLast)).Delete
        On Error GoTo 0
    End If
    清表缓存 ws
End Sub

' 分厂列组合不跟项目表。固定区两组：A–G、L 到类别前一列，默认展开。类别和中间四列不进组。
' 第三个组合按今天所在月：月份、合计、备注，以及本月之前的周收起。本月第一周留在组外。
Private Sub 铺分厂列组合(ByVal ws As Worksheet, ByVal project As Worksheet, ByVal srcHeader As Long)
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim c As Long
    Dim title As String
    Dim anchor As String
    Dim monthKey As String
    Dim firstHide As Long
    Dim lastHide As Long
    Dim band As Range
    If ws Is Nothing Then Exit Sub
    headerRow = 配置表头行
    If headerRow < 1 Then headerRow = 1
    catCol = 表上类别列(ws, headerRow)
    If catCol < 1 Then Exit Sub
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < catCol Then Exit Sub
    anchor = Format$(Date, "yyyy-mm")
    On Error Resume Next
    ws.Columns.ClearOutline
    On Error GoTo 0
    ws.Outline.SummaryColumn = xlSummaryOnRight
    If catCol > 7 Then
        ws.Range(ws.Columns(1), ws.Columns(7)).Group
    End If
    If catCol > 12 Then
        ws.Range(ws.Columns(12), ws.Columns(catCol - 1)).Group
    End If
    firstHide = 0
    lastHide = 0
    For c = catCol + 1 To lastCol
        title = 格子文字(ws.Cells(headerRow, c))
        If 文本是月列(title) Or title = 配置分厂合计名 Or title = 配置分厂备注名 _
            Or title = "Total" Or title = "备注" Then
            If firstHide = 0 Then firstHide = c
            lastHide = c
        ElseIf 文本是周列(title) Then
            monthKey = 周所属月(title)
            If Len(anchor) = 7 And Len(monthKey) = 7 And monthKey < anchor Then
                If firstHide = 0 Then firstHide = c
                lastHide = c
            ElseIf firstHide > 0 Then
                Exit For
            End If
        ElseIf firstHide > 0 Then
            Exit For
        End If
    Next c
    If firstHide > 0 And lastHide >= firstHide Then
        Set band = ws.Range(ws.Columns(firstHide), ws.Columns(lastHide))
        On Error Resume Next
        band.Group
        On Error GoTo 0
        band.Hidden = True
    End If
    ws.Range(ws.Columns(1), ws.Columns(catCol)).Hidden = False
End Sub

' 正式表头和第 1 行写同一个字。组合行只带走「项目」上原来的字，月份、Total、备注的组合行留空。
Private Sub 落到表头(ByVal project As Worksheet, ByVal srcHeader As Long, ByVal srcCol As Long, _
    ByVal ws As Worksheet, ByVal destCol As Long, ByVal text As String, _
    ByVal srcGroup As Long, ByVal weekRow As Long)
    Dim groupText As String
    写表头一格 project, srcHeader, srcCol, ws, 1, destCol, text
    If 配置表头行 > 1 Then 写表头一格 project, srcHeader, srcCol, ws, 配置表头行, destCol, text
    If srcGroup < 1 Or weekRow <= 1 Or weekRow = 配置表头行 Then Exit Sub
    groupText = ""
    If Not 文本是月列(text) And text <> "Total" And text <> "备注" _
        And text <> 配置分厂合计名 And text <> 配置分厂备注名 Then
        groupText = 合并格文字(project.Cells(srcGroup, srcCol))
    End If
    写表头一格 project, srcGroup, srcCol, ws, weekRow, destCol, groupText
End Sub

Private Sub 写表头一格(ByVal src As Worksheet, ByVal srcRow As Long, ByVal srcCol As Long, _
    ByVal dest As Worksheet, ByVal destRow As Long, ByVal destCol As Long, ByVal text As String)
    Dim srcCell As Range
    Set srcCell = src.Cells(srcRow, srcCol)
    If srcCell.MergeCells Then Set srcCell = srcCell.MergeArea.Cells(1, 1)
    抄显示格式 srcCell, dest.Cells(destRow, destCol)
    dest.Cells(destRow, destCol).NumberFormat = "@"
    dest.Cells(destRow, destCol).Value = text
End Sub

Private Sub 抄显示格式(ByVal srcCell As Range, ByVal destCell As Range)
    On Error Resume Next
    destCell.Font.Name = srcCell.Font.Name
    destCell.Font.Size = srcCell.Font.Size
    destCell.Font.Bold = srcCell.Font.Bold
    destCell.Font.Italic = srcCell.Font.Italic
    destCell.Font.Color = srcCell.Font.Color
    destCell.HorizontalAlignment = srcCell.HorizontalAlignment
    destCell.VerticalAlignment = srcCell.VerticalAlignment
    destCell.WrapText = srcCell.WrapText
    destCell.Interior.Pattern = srcCell.Interior.Pattern
    If srcCell.Interior.Pattern <> xlNone Then destCell.Interior.Color = srcCell.Interior.Color
    destCell.Borders(xlEdgeLeft).LineStyle = srcCell.Borders(xlEdgeLeft).LineStyle
    destCell.Borders(xlEdgeLeft).Weight = srcCell.Borders(xlEdgeLeft).Weight
    destCell.Borders(xlEdgeLeft).Color = srcCell.Borders(xlEdgeLeft).Color
    destCell.Borders(xlEdgeRight).LineStyle = srcCell.Borders(xlEdgeRight).LineStyle
    destCell.Borders(xlEdgeRight).Weight = srcCell.Borders(xlEdgeRight).Weight
    destCell.Borders(xlEdgeRight).Color = srcCell.Borders(xlEdgeRight).Color
    destCell.Borders(xlEdgeTop).LineStyle = srcCell.Borders(xlEdgeTop).LineStyle
    destCell.Borders(xlEdgeTop).Weight = srcCell.Borders(xlEdgeTop).Weight
    destCell.Borders(xlEdgeTop).Color = srcCell.Borders(xlEdgeTop).Color
    destCell.Borders(xlEdgeBottom).LineStyle = srcCell.Borders(xlEdgeBottom).LineStyle
    destCell.Borders(xlEdgeBottom).Weight = srcCell.Borders(xlEdgeBottom).Weight
    destCell.Borders(xlEdgeBottom).Color = srcCell.Borders(xlEdgeBottom).Color
    On Error GoTo 0
End Sub

Private Function 合并格文字(ByVal cell As Range) As String
    On Error Resume Next
    If cell.MergeCells Then
        合并格文字 = 格子文字(cell.MergeArea.Cells(1, 1))
    Else
        合并格文字 = 格子文字(cell)
    End If
End Function

Private Sub 合并组合相同字(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal c1 As Long, ByVal c2 As Long)
    Dim c As Long
    Dim run As Long
    Dim text As String
    Dim cur As String
    If c2 <= c1 Or rowNum < 1 Then Exit Sub
    run = c1
    text = 格子文字(ws.Cells(rowNum, c1))
    For c = c1 + 1 To c2 + 1
        If c <= c2 Then
            cur = 格子文字(ws.Cells(rowNum, c))
        Else
            cur = Chr$(1)
        End If
        If cur <> text Then
            If Len(text) > 0 And c - 1 > run Then
                ws.Range(ws.Cells(rowNum, run + 1), ws.Cells(rowNum, c - 1)).ClearContents
                ws.Range(ws.Cells(rowNum, run), ws.Cells(rowNum, c - 1)).Merge
            End If
            run = c
            text = cur
        End If
    Next c
End Sub

' 分厂、集团汇总只留本次年窗里的周列。早于生效月仍留最早周所在年和紧接着的下一年。
Private Sub 只留两年周列(ByVal project As Worksheet, ByVal headerRow As Long, _
    ByRef weekSrc() As Long, ByRef weekN As Long)
    Dim i As Long
    Dim y As Long
    Dim minY As Long
    Dim n As Long
    Dim kept() As Long
    Dim years As Collection
    Dim period As String
    Dim useConfig As Boolean
    period = 本次月版本
    If Len(period) = 0 Then period = Format$(Date, "yyyy-mm")
    useConfig = Not 月版本早于生效(period)
    If useConfig Then Set years = 本次分厂年列表()
    minY = 0
    For i = 1 To weekN
        y = 周列年(格子文字(project.Cells(headerRow, weekSrc(i))))
        If y > 0 Then
            If minY = 0 Or y < minY Then minY = y
        End If
    Next i
    If minY = 0 And Not useConfig Then Exit Sub
    ReDim kept(1 To weekN)
    n = 0
    For i = 1 To weekN
        y = 周列年(格子文字(project.Cells(headerRow, weekSrc(i))))
        If useConfig Then
            If 年在配置里(years, y) Then
                n = n + 1
                kept(n) = weekSrc(i)
            End If
        ElseIf y >= minY And y <= minY + 1 Then
            n = n + 1
            kept(n) = weekSrc(i)
        End If
    Next i
    For i = 1 To n
        weekSrc(i) = kept(i)
    Next i
    weekN = n
End Sub

Private Function 周列年(ByVal text As String) As Long
    Dim key As String
    key = 周所属月(text)
    If Len(key) < 4 Then Exit Function
    If Not IsNumeric(Left$(key, 4)) Then Exit Function
    周列年 = CLng(Left$(key, 4))
End Function

' 周列覆盖到的月份，从最早排到最晚，中间缺的月也补上。已有的 yyyy-mm 列算进同一段。
' 早于生效月最晚只到最早年的下一年 12 月；否则只排到本次分厂年窗。
Private Function 周列排成月份(ByVal project As Worksheet, ByVal headerRow As Long, _
    ByRef weekSrc() As Long, ByVal weekN As Long, ByVal catCol As Long, ByVal lastCol As Long) As Collection
    Dim result As Collection
    Dim i As Long
    Dim key As String
    Dim title As String
    Dim minKey As String
    Dim maxKey As String
    Dim yy As Long
    Dim mm As Long
    Dim endY As Long
    Dim endM As Long
    Dim cap As String
    Dim floorKey As String
    Dim years As Collection
    Dim period As String
    Set result = New Collection
    Set 周列排成月份 = result
    minKey = ""
    maxKey = ""
    For i = 1 To weekN
        key = 周所属月(格子文字(project.Cells(headerRow, weekSrc(i))))
        If Len(key) = 7 Then
            If Len(minKey) = 0 Or key < minKey Then minKey = key
            If key > maxKey Then maxKey = key
        End If
    Next i
    For i = catCol + 1 To lastCol
        title = 格子文字(project.Cells(headerRow, i))
        If 文本是月列(title) Then
            If Len(minKey) = 0 Or title < minKey Then minKey = title
            If title > maxKey Then maxKey = title
        End If
    Next i
    period = 本次月版本
    If Len(period) = 0 Then period = Format$(Date, "yyyy-mm")
    If 月版本早于生效(period) Then
        If Len(minKey) = 7 Then
            cap = Format$(CLng(Left$(minKey, 4)) + 1, "0000") & "-12"
            If Len(maxKey) = 7 And maxKey > cap Then maxKey = cap
        End If
    Else
        Set years = 本次分厂年列表()
        floorKey = CStr(years(1)) & "-01"
        cap = CStr(years(years.Count)) & "-12"
        If Len(minKey) <> 7 Or minKey < floorKey Then minKey = floorKey
        If Len(maxKey) <> 7 Or maxKey > cap Then maxKey = cap
        If minKey < floorKey Then minKey = floorKey
        If maxKey > cap Then maxKey = cap
    End If
    If Len(minKey) <> 7 Or Len(maxKey) <> 7 Then Exit Function
    yy = CLng(Left$(minKey, 4))
    mm = CLng(Right$(minKey, 2))
    endY = CLng(Left$(maxKey, 4))
    endM = CLng(Right$(maxKey, 2))
    Do
        key = Format$(yy, "0000") & "-" & Format$(mm, "00")
        If 月版本早于生效(period) Or 年在配置里(本次分厂年列表(), yy) Then
            result.Add key
        End If
        If yy = endY And mm = endM Then Exit Do
        mm = mm + 1
        If mm > 12 Then
            mm = 1
            yy = yy + 1
        End If
        If result.Count > 240 Then Exit Do
    Loop
End Function

Private Function 文本是周列(ByVal text As String) As Boolean
    文本是周列 = text Like "##/#/#" Or text Like "##/##/#" Or text Like "##/#/##" Or text Like "##/##/##" _
        Or text Like "####/#/#" Or text Like "####/##/#" Or text Like "####/#/##" Or text Like "####/##/##"
End Function

Private Function 文本是月列(ByVal text As String) As Boolean
    文本是月列 = text Like "####-##"
End Function

' 页签挪完再冻。冻结到正式表头下沿。上部 Total 收起，空行和两行表头留着。
Private Sub 钉住分厂表头(ByVal ws As Worksheet)
    If ws Is Nothing Then Exit Sub
    If 配置表头行 < 4 Or 配置数据起 < 2 Then Exit Sub
    Application.ScreenUpdating = True
    ws.Activate
    ws.Rows("1:" & CStr(配置表头行)).Hidden = False
    With ActiveWindow
        .FreezePanes = False
        .SplitColumn = 0
        .SplitRow = 配置表头行
        .FreezePanes = True
    End With
    ws.Rows("1:" & CStr(配置表头行 - 3)).Hidden = True
    Application.ScreenUpdating = False
End Sub

' 更新宏时把已有页签排一次。不新建表。
Private Sub 更新后排表()
    Dim project As Worksheet
    On Error Resume Next
    If Not 读取配置(True) Then Exit Sub
    更新后已读配置 = True
    Set project = 找到项目表()
    If project Is Nothing Then Exit Sub
    排分厂顺序 project, Nothing
End Sub

Private Sub 排分厂顺序(ByVal project As Worksheet, ByVal byPlant As Object)
    Dim anchor As Worksheet
    Dim moved As Object
    Dim listed As Object
    Dim plants As Collection
    Dim plant As Variant
    Dim name As String
    Dim sheetName As String
    Dim maxN As Long
    Dim n As Long
    Dim ws As Worksheet
    Set moved = CreateObject("Scripting.Dictionary")
    Set listed = CreateObject("Scripting.Dictionary")
    moved.CompareMode = 1
    listed.CompareMode = 1
    Set plants = New Collection
    Set anchor = project
    If Not 配置厂别 Is Nothing Then
        For Each plant In 配置厂别
            name = Trim$(CStr(plant))
            If Len(name) > 0 Then
                If Not listed.Exists(name) Then
                    记入 listed, name, 1
                    plants.Add name
                End If
            End If
        Next plant
    End If
    If Not byPlant Is Nothing Then
        For Each plant In byPlant.Keys
            name = Trim$(CStr(plant))
            If Len(name) > 0 Then
                If Not listed.Exists(name) Then
                    记入 listed, name, 1
                    plants.Add name
                End If
            End If
        Next plant
    End If
    maxN = 0
    For Each ws In 本工作簿.Worksheets
        If Len(厂别本名(ws.Name)) > 0 Then
            n = 厂表序号(ws.Name)
            If n > maxN Then maxN = n
        End If
    Next ws
    ' 新表用原名，排在前面。同厂的旧表紧跟在后面。
    For Each plant In plants
        name = CStr(plant)
        Set anchor = 挪到后面(name, anchor, moved)
        Set anchor = 挪到后面(name & "_旧", anchor, moved)
    Next plant
    For n = 2 To maxN
        For Each plant In plants
            Set anchor = 挪到后面(CStr(plant) & "_" & CStr(n), anchor, moved)
        Next plant
    Next n
End Sub

Private Function 挪到后面(ByVal name As String, ByVal anchor As Worksheet, ByVal seen As Object) As Worksheet
    Dim ws As Worksheet
    Set 挪到后面 = anchor
    If Len(name) = 0 Or anchor Is Nothing Then Exit Function
    If seen.Exists(name) Then Exit Function
    记入 seen, name, 1
    On Error Resume Next
    Set ws = 本工作簿.Worksheets(name)
    On Error GoTo 0
    If ws Is Nothing Then Exit Function
    If StrComp(ws.Name, anchor.Name, vbTextCompare) = 0 Then Exit Function
    On Error Resume Next
    ws.Move After:=anchor
    On Error GoTo 0
    Set 挪到后面 = 本工作簿.Worksheets(name)
End Function

Private Sub 定上部行号()
    Dim g As Long
    Dim d As Long
    Dim n As Long
    Dim lastTop As Long
    If Not 配置上部集团类 Is Nothing Then g = 配置上部集团类.Count
    If Not 配置上部部门类 Is Nothing Then d = 配置上部部门类.Count
    If Not 配置上部部门 Is Nothing Then n = 配置上部部门.Count
    If g <= 0 Then g = 6
    If d <= 0 Then d = 10
    If n <= 0 Then n = 3
    lastTop = 1 + g + 上部各自行数(n, d)
    ' lastTop 含第1行副本+上部内容（N+1）。其下两行空白，再组合行、正式表头；数据从正式表头+1。
    配置表头行 = lastTop + 4
    配置数据起 = 配置表头行 + 1
End Sub

' 配置算出的上部末行（含第1行副本），即 N+1。
Private Function 配置上部末行() As Long
    Dim g As Long
    Dim d As Long
    Dim n As Long
    If Not 配置上部集团类 Is Nothing Then g = 配置上部集团类.Count
    If Not 配置上部部门类 Is Nothing Then d = 配置上部部门类.Count
    If Not 配置上部部门 Is Nothing Then n = 配置上部部门.Count
    If g <= 0 Then g = 6
    If d <= 0 Then d = 10
    If n <= 0 Then n = 3
    配置上部末行 = 1 + g + 上部各自行数(n, d)
End Function

Private Function 分厂已有套(ByVal ws As Worksheet) As Boolean
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim cats As Variant
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If lastRow <= headerRow Then Exit Function
    cats = 读列(ws, catCol, headerRow + 1, lastRow)
    For r = headerRow + 1 To lastRow
        If 是停词(列项(cats, r - headerRow)) Then Exit Function
        If 是销售起(列项(cats, r - headerRow)) Then
            分厂已有套 = True
            Exit Function
        End If
    Next r
End Function

Private Function 写入厂内套(ByVal ws As Worksheet, ByVal project As Worksheet, ByVal items As Collection, _
    ByVal catCol As Long, ByVal headerRow As Long, ByVal lastCol As Long) As Long
    Dim item As Variant
    Dim bits() As String
    Dim startR As Long
    Dim span As Long
    Dim dataRow As Long
    Dim i As Long
    Dim n As Long
    Dim plantCat As Long
    If items Is Nothing Then Exit Function
    span = 套跨度(ws)
    plantCat = 表上类别列(ws, 配置表头行)
    If plantCat < 1 Then plantCat = catCol
    If span < 1 Then Exit Function
    If 配置数据起 > 1 Then
        dataRow = 配置数据起
    Else
        dataRow = headerRow + 1
    End If
    For Each item In items
        bits = Split(CStr(item), "|")
        If UBound(bits) < 2 Then GoTo NextItem
        startR = CLng(bits(0))
        For i = 0 To span - 1
            ws.Cells(dataRow + i, plantCat).Value = 第几个(配置套, i)
        Next i
        链项目信息 ws, project, dataRow, dataRow + span - 1, plantCat, startR
        dataRow = dataRow + span
        n = n + 1
NextItem:
    Next item
    清表缓存 ws
    写入厂内套 = n
End Function

' 假合并：每一行已经有公式。到旁边按同样行数先合并，设好边框、字体、字号、换行，
' 再把这块合并格式刷到项目信息列。刷完拆掉旁边的样例。类别不刷。
' 行数一律用 r1～r2（这一套有几行就传几行），不再按表别猜成 1 行。
Private Sub 刷项目信息格式(ByVal src As Worksheet, ByVal srcRow As Long, ByVal dest As Worksheet, _
    ByVal r1 As Long, ByVal r2 As Long, ByVal catCol As Long)
    Dim c As Long
    Dim title As String
    Dim yieldCol As Long
    Dim span As Long
    Dim r As Long
    Dim rEnd As Long
    If r2 < r1 Or catCol < 1 Then Exit Sub
    dest.Rows(CStr(r1) & ":" & CStr(r2)).RowHeight = 18
    yieldCol = 0
    If 配置表头行 > 0 Then
        For c = 1 To catCol - 1
            title = 表头文本(dest, 配置表头行, c)
            If title = "Total良率" Then yieldCol = c
        Next c
    End If
    span = 套跨度(dest)
    If span < 1 Then span = r2 - r1 + 1
    r = r1
    Do While r <= r2
        rEnd = r + span - 1
        If rEnd > r2 Then rEnd = r2
        假合并一段 dest, r, rEnd, catCol, yieldCol
        r = rEnd + 1
    Loop
    Application.CutCopyMode = False
End Sub

' —— 上部信息列专用样例（与下方数据区假合并入口分开，不混用）——
Private Function 上部做出样例合并(ByVal ws As Worksheet, ByVal n As Long) As Range
    Dim sample As Range
    Dim alerts As Boolean
    Dim r0 As Long
    If ws Is Nothing Or n < 1 Then Exit Function
    ' 远列顶部做样例，禁止写到表底百万行（会撑爆 UsedRange）。
    r0 = 1
    ' 用 999 列，避开数据区假合并的 1000 列样例位。
    Set sample = ws.Range(ws.Cells(r0, 999), ws.Cells(r0 + n - 1, 999))
    On Error Resume Next
    If sample.MergeCells Then sample.UnMerge
    sample.Clear
    Err.Clear
    On Error GoTo 0
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    If n > 1 Then sample.Merge
    Application.DisplayAlerts = alerts
    On Error Resume Next
    With sample
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .Locked = False
        .Borders.LineStyle = xlContinuous
        .Borders.Weight = xlThin
        .Borders.Color = RGB(0, 0, 0)
        .Interior.Pattern = xlSolid
        .Interior.Color = RGB(255, 255, 255)
        .NumberFormat = "General"
    End With
    Err.Clear
    On Error GoTo 0
    Set 上部做出样例合并 = sample
End Function

Private Sub 上部信息格式刷(ByVal sample As Range, ByVal dest As Range)
    Dim alerts As Boolean
    If sample Is Nothing Or dest Is Nothing Then Exit Sub
    On Error Resume Next
    dest.Worksheet.Activate
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    sample.Copy
    dest.PasteSpecial xlPasteFormats
    Application.DisplayAlerts = alerts
    Application.CutCopyMode = False
    Err.Clear
End Sub

Private Sub 上部拆掉样例(ByVal sample As Range)
    Dim alerts As Boolean
    If sample Is Nothing Then Exit Sub
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    On Error Resume Next
    If sample.MergeCells Then sample.UnMerge
    sample.Clear
    Err.Clear
    On Error GoTo 0
    Application.DisplayAlerts = alerts
End Sub

' ⑤集团汇总：数据区项目信息列一次铺定稿样式。⑤行为不变，转调整块刷。
Private Function 集团汇总信息列整块刷(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal dataStart As Long, ByVal lastR As Long) As String
    集团汇总信息列整块刷 = 数据区信息列整块刷(ws, header, catCol, dataStart, lastR)
End Function

' 分厂 / 集团汇总数据区：项目信息列一次铺定稿样式，不按套做样例、不格式刷。不改公式和数。
Private Function 数据区信息列整块刷(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal dataStart As Long, ByVal lastR As Long) As String
    Dim infoCols() As Long
    Dim nInfo As Long
    Dim yieldCol As Long
    Dim blockC1() As Long
    Dim blockC2() As Long
    Dim nBlock As Long
    Dim c As Long
    Dim b As Long
    Dim title As String
    Dim dest As Range
    If ws Is Nothing Or catCol <= 1 Or lastR < dataStart Then
        数据区信息列整块刷 = "整块0"
        Exit Function
    End If
    yieldCol = 0
    nInfo = 0
    ReDim infoCols(1 To catCol)
    For c = 1 To catCol - 1
        title = 表头文本(ws, header, c)
        If title = "Total良率" Then
            yieldCol = c
        ElseIf 是项目信息列(title) Then
            nInfo = nInfo + 1
            infoCols(nInfo) = c
        End If
    Next c
    If nInfo < 1 And yieldCol < 1 Then
        数据区信息列整块刷 = "整块0"
        Exit Function
    End If
    If nInfo >= 1 Then
        信息列连续块 infoCols, nInfo, blockC1, blockC2, nBlock
        For b = 1 To nBlock
            Set dest = ws.Range(ws.Cells(dataStart, blockC1(b)), ws.Cells(lastR, blockC2(b)))
            铺集团汇总信息列样式 dest, False
        Next b
    End If
    If yieldCol > 0 Then
        Set dest = ws.Range(ws.Cells(dataStart, yieldCol), ws.Cells(lastR, yieldCol))
        铺集团汇总信息列样式 dest, True
    End If
    数据区信息列整块刷 = "整块刷"
End Function

Private Sub 铺集团汇总信息列样式(ByVal dest As Range, ByVal yield As Boolean)
    If dest Is Nothing Then Exit Sub
    On Error Resume Next
    With dest
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .Locked = False
        .Borders.LineStyle = xlContinuous
        .Borders.Weight = xlThin
        .Borders.Color = RGB(0, 0, 0)
        .Interior.Pattern = xlSolid
        If yield Then
            .Interior.Color = RGB(217, 217, 217)
            .NumberFormat = "0%"
        Else
            .Interior.Color = RGB(255, 255, 255)
            .NumberFormat = "@"
        End If
    End With
    Err.Clear
    On Error GoTo 0
End Sub

' ⑩「项目」表用：按套假合并。普通信息列按连续段整块贴（良率夹在中间时自然成左右两大块）；Total良率单独。
' 样例行数必须 = 本套行数；同高度共用样例；整表只 Activate 一次。
' 已合规的项目套跳过（抽套首/套中/套末信息列与 Total良率）；只刷不合规套。
' ⑩各表、④分厂、⑤集团汇总收尾都调本函数。强制=True 不按样式跳过。
' 贴格式后由调用方再刷表数字格式（按格 0%/0.0%/0.00%）；样例 NumberFormat 只作外观。
' 返回：「刷N/跳过M」。
Private Function 假合并本表(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByRef starts() As Long, ByRef ends() As Long, ByVal nSuite As Long, _
    Optional ByVal 强制 As Boolean = False) As String
    Dim blockSamples() As Range
    Dim blockC1() As Long
    Dim blockC2() As Long
    Dim nBlock As Long
    Dim yieldSample As Range
    Dim infoCols() As Long
    Dim nInfo As Long
    Dim yieldCol As Long
    Dim probeCol As Long
    Dim i As Long
    Dim b As Long
    Dim c As Long
    Dim r1 As Long
    Dim r2 As Long
    Dim n As Long
    Dim lastN As Long
    Dim brushed As Long
    Dim skipped As Long
    Dim title As String
    Dim alerts As Boolean
    Dim sampleStart As Long
    If ws Is Nothing Or catCol <= 1 Or nSuite < 1 Then
        假合并本表 = "刷0/跳过0"
        Exit Function
    End If
    yieldCol = 0
    nInfo = 0
    ReDim infoCols(1 To catCol)
    For c = 1 To catCol - 1
        title = 表头文本(ws, header, c)
        If title = "Total良率" Then
            yieldCol = c
        ElseIf 是项目信息列(title) Then
            nInfo = nInfo + 1
            infoCols(nInfo) = c
        End If
    Next c
    If nInfo < 1 And yieldCol < 1 Then
        假合并本表 = "刷0/跳过0"
        Exit Function
    End If
    信息列连续块 infoCols, nInfo, blockC1, blockC2, nBlock
    If nInfo >= 1 Then
        probeCol = infoCols(1)
    Else
        probeCol = yieldCol
    End If
    On Error Resume Next
    ws.Activate
    Err.Clear
    On Error GoTo 0
    lastN = 0
    brushed = 0
    skipped = 0
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    For i = 1 To nSuite
        r1 = starts(i)
        r2 = ends(i)
        If r2 < r1 Then GoTo NextSuite
        ' ⑩假合并只贴样式，不改写项目套内公式；分厂也不写 =项目!。
        n = r2 - r1 + 1
        If n < 1 Then GoTo NextSuite
        If (Not 强制) And 假合并套样式已合规(ws, r1, r2, probeCol, yieldCol) Then
            skipped = skipped + 1
            GoTo NextSuite
        End If
        If n <> lastN Then
            If lastN > 0 Then 拆掉假合并样例们 blockSamples, nBlock, yieldSample
            If nBlock >= 1 Then
                ReDim blockSamples(1 To nBlock)
                sampleStart = 1000
                For b = 1 To nBlock
                    Set blockSamples(b) = 做出样例合并块(ws, n, blockC2(b) - blockC1(b) + 1, False, sampleStart)
                    sampleStart = sampleStart + (blockC2(b) - blockC1(b) + 1) + 2
                Next b
            End If
            If yieldCol > 0 Then Set yieldSample = 做出样例合并块(ws, n, 1, True, 1040)
            lastN = n
        End If
        For b = 1 To nBlock
            If Not blockSamples(b) Is Nothing Then
                格式刷 blockSamples(b), ws.Range(ws.Cells(r1, blockC1(b)), ws.Cells(r2, blockC2(b))), False
            End If
        Next b
        If Not yieldSample Is Nothing And yieldCol > 0 Then
            格式刷 yieldSample, ws.Range(ws.Cells(r1, yieldCol), ws.Cells(r2, yieldCol)), False
        End If
        brushed = brushed + 1
NextSuite:
    Next i
    If lastN > 0 Then 拆掉假合并样例们 blockSamples, nBlock, yieldSample
    Application.DisplayAlerts = alerts
    Application.CutCopyMode = False
    假合并本表 = "刷" & brushed & "/跳过" & skipped
End Function

' 单套入口（⑤等仍用）。与⑩相同：连续信息列整块贴，良率单独；已合规则跳过。
Private Sub 假合并一段(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal catCol As Long, ByVal yieldCol As Long)
    Dim blockC1() As Long
    Dim blockC2() As Long
    Dim nBlock As Long
    Dim infoCols() As Long
    Dim nInfo As Long
    Dim sample As Range
    Dim n As Long
    Dim header As Long
    Dim title As String
    Dim b As Long
    Dim c As Long
    Dim sampleStart As Long
    Dim probeCol As Long
    If r2 < r1 Or catCol <= 1 Then Exit Sub
    ' 只贴假合并样式，不写套内等于首行 / =项目!。
    n = r2 - r1 + 1
    If n < 1 Then Exit Sub
    header = 找到表头(ws)
    nInfo = 0
    ReDim infoCols(1 To catCol)
    For c = 1 To catCol - 1
        If c = yieldCol Then GoTo NextSegCol
        title = ""
        If header > 0 Then title = 表头文本(ws, header, c)
        If 是项目信息列(title) Then
            nInfo = nInfo + 1
            infoCols(nInfo) = c
        End If
NextSegCol:
    Next c
    信息列连续块 infoCols, nInfo, blockC1, blockC2, nBlock
    If nInfo >= 1 Then
        probeCol = infoCols(1)
    Else
        probeCol = yieldCol
    End If
    If probeCol > 0 Then
        If 假合并套样式已合规(ws, r1, r2, probeCol, yieldCol) Then Exit Sub
    End If
    On Error Resume Next
    ws.Activate
    Err.Clear
    On Error GoTo 0
    sampleStart = 1000
    For b = 1 To nBlock
        Set sample = 做出样例合并块(ws, n, blockC2(b) - blockC1(b) + 1, False, sampleStart)
        If Not sample Is Nothing Then
            格式刷 sample, ws.Range(ws.Cells(r1, blockC1(b)), ws.Cells(r2, blockC2(b))), False
            拆掉样例 sample
        End If
        sampleStart = sampleStart + (blockC2(b) - blockC1(b) + 1) + 2
    Next b
    If yieldCol > 0 And yieldCol < catCol Then
        Set sample = 做出样例合并块(ws, n, 1, True, 1040)
        If Not sample Is Nothing Then
            格式刷 sample, ws.Range(ws.Cells(r1, yieldCol), ws.Cells(r2, yieldCol)), False
            拆掉样例 sample
        End If
    End If
End Sub

' 廉价探针：抽套首/套中/套末看假合并定稿样式（微软雅黑10、居中换行、细黑边、白底；Total良率灰底）。
' 不逐格全比；偶发漏检会多刷一次，不会漏刷到「全不刷」。
Private Function 假合并套样式已合规(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal probeCol As Long, ByVal yieldCol As Long) As Boolean
    Dim midR As Long
    If ws Is Nothing Or r2 < r1 Or probeCol < 1 Then Exit Function
    If Not 假合并格样式已合规(ws.Cells(r1, probeCol), False) Then Exit Function
    If r2 > r1 Then
        If Not 假合并格样式已合规(ws.Cells(r2, probeCol), False) Then Exit Function
        midR = r1 + ((r2 - r1) \ 2)
        If midR <> r1 And midR <> r2 Then
            If Not 假合并格样式已合规(ws.Cells(midR, probeCol), False) Then Exit Function
        End If
    End If
    If yieldCol > 0 And yieldCol <> probeCol Then
        If Not 假合并格样式已合规(ws.Cells(r1, yieldCol), True) Then Exit Function
        If r2 > r1 Then
            If Not 假合并格样式已合规(ws.Cells(r2, yieldCol), True) Then Exit Function
        End If
    End If
    假合并套样式已合规 = True
End Function

Private Function 假合并格样式已合规(ByVal cell As Range, ByVal yield As Boolean) As Boolean
    Dim wantFill As Long
    If cell Is Nothing Then Exit Function
    On Error GoTo 不合规
    If InStr(1, CStr(cell.Font.Name), "微软雅黑", vbTextCompare) < 1 Then Exit Function
    If CDbl(cell.Font.Size) <> 10 Then Exit Function
    If cell.HorizontalAlignment <> xlCenter Then Exit Function
    If cell.VerticalAlignment <> xlCenter Then Exit Function
    If cell.WrapText <> True Then Exit Function
    If Not 假合并边已细黑(cell.Borders(xlEdgeLeft)) Then Exit Function
    If Not 假合并边已细黑(cell.Borders(xlEdgeRight)) Then Exit Function
    If Not 假合并边已细黑(cell.Borders(xlEdgeTop)) Then Exit Function
    If Not 假合并边已细黑(cell.Borders(xlEdgeBottom)) Then Exit Function
    If yield Then
        wantFill = RGB(217, 217, 217)
    Else
        wantFill = RGB(255, 255, 255)
    End If
    If cell.Interior.Pattern <> xlNone And cell.Interior.Pattern <> xlSolid Then Exit Function
    If cell.Interior.Pattern = xlSolid Then
        If CLng(cell.Interior.Color) <> wantFill Then Exit Function
    ElseIf yield Then
        Exit Function
    End If
    假合并格样式已合规 = True
    Exit Function
不合规:
    Err.Clear
End Function

Private Function 假合并边已细黑(ByVal b As Border) As Boolean
    On Error GoTo 边不合规
    If b.LineStyle <> xlContinuous Then Exit Function
    If b.Weight <> xlThin Then Exit Function
    If CLng(b.Color) <> RGB(0, 0, 0) Then Exit Function
    假合并边已细黑 = True
    Exit Function
边不合规:
    Err.Clear
End Function

' 已按列号升序的信息列 → 连续段（良率不在列表里，左右会自然拆成两大块）。
Private Sub 信息列连续块(ByRef infoCols() As Long, ByVal nInfo As Long, _
    ByRef blockC1() As Long, ByRef blockC2() As Long, ByRef nBlock As Long)
    Dim i As Long
    nBlock = 0
    If nInfo < 1 Then Exit Sub
    For i = 1 To nInfo
        If nBlock = 0 Then
            nBlock = 1
            ReDim blockC1(1 To 1)
            ReDim blockC2(1 To 1)
            blockC1(1) = infoCols(i)
            blockC2(1) = infoCols(i)
        ElseIf infoCols(i) = blockC2(nBlock) + 1 Then
            blockC2(nBlock) = infoCols(i)
        Else
            nBlock = nBlock + 1
            ReDim Preserve blockC1(1 To nBlock)
            ReDim Preserve blockC2(1 To nBlock)
            blockC1(nBlock) = infoCols(i)
            blockC2(nBlock) = infoCols(i)
        End If
    Next i
End Sub

Private Sub 拆掉假合并样例们(ByRef blockSamples() As Range, ByVal nBlock As Long, ByRef yieldSample As Range)
    Dim b As Long
    On Error Resume Next
    If nBlock >= 1 Then
        For b = 1 To nBlock
            If Not blockSamples(b) Is Nothing Then 拆掉样例 blockSamples(b)
            Set blockSamples(b) = Nothing
        Next b
    End If
    If Not yieldSample Is Nothing Then 拆掉样例 yieldSample
    Set yieldSample = Nothing
    Err.Clear
    On Error GoTo 0
End Sub

' 单列样例（兼容旧调用）。
Private Function 做出样例合并(ByVal ws As Worksheet, ByVal n As Long, ByVal yield As Boolean) As Range
    If yield Then
        Set 做出样例合并 = 做出样例合并块(ws, n, 1, True, 1040)
    Else
        Set 做出样例合并 = 做出样例合并块(ws, n, 1, False, 1000)
    End If
End Function

' 样例放在远列顶部（勿用表底：Rows.Count 会把 UsedRange 撑到百万行）。
' 多列时每一列各自竖向 Merge（不要整块横跨合并），贴过去仍是「每列一块」。
Private Function 做出样例合并块(ByVal ws As Worksheet, ByVal n As Long, ByVal nCols As Long, _
    ByVal yield As Boolean, ByVal startCol As Long) As Range
    Dim sample As Range
    Dim col As Range
    Dim alerts As Boolean
    Dim r0 As Long
    Dim c As Long
    If ws Is Nothing Or n < 1 Or nCols < 1 Or startCol < 1 Then Exit Function
    r0 = 1
    Set sample = ws.Range(ws.Cells(r0, startCol), ws.Cells(r0 + n - 1, startCol + nCols - 1))
    On Error Resume Next
    For c = 1 To nCols
        Set col = sample.Columns(c)
        If col.MergeCells Then col.UnMerge
    Next c
    sample.Clear
    Err.Clear
    On Error GoTo 0
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    If n > 1 Then
        For c = 1 To nCols
            sample.Columns(c).Merge
        Next c
    End If
    Application.DisplayAlerts = alerts
    On Error Resume Next
    With sample
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .Locked = False
        .borders.LineStyle = xlContinuous
        .borders.Weight = xlThin
        .borders.Color = RGB(0, 0, 0)
        .Interior.Pattern = xlSolid
        If yield Then
            .Interior.Color = RGB(217, 217, 217)
            .NumberFormat = "0%"
        Else
            .Interior.Color = RGB(255, 255, 255)
            .NumberFormat = "@"
        End If
    End With
    Err.Clear
    On Error GoTo 0
    Set 做出样例合并块 = sample
End Function

' 只贴格式。样例里的公式和值不会进到目标格。目标格原来的公式留在原处。
' 要激活:=True 时先切到目标表再贴（表不在最前时合并格式才贴得上）。
' 整表假合并已 Activate 过时传 False，避免每列反复切表。
Private Sub 格式刷(ByVal sample As Range, ByVal dest As Range, Optional ByVal 要激活 As Boolean = True)
    Dim alerts As Boolean
    If sample Is Nothing Or dest Is Nothing Then Exit Sub
    On Error Resume Next
    If 要激活 Then dest.Worksheet.Activate
    alerts = Application.DisplayAlerts
    Application.DisplayAlerts = False
    sample.Copy
    dest.PasteSpecial xlPasteFormats
    Application.DisplayAlerts = alerts
    Application.CutCopyMode = False
    Err.Clear
End Sub

Private Sub 拆掉样例(ByVal sample As Range)
    Dim c As Long
    Dim col As Range
    If sample Is Nothing Then Exit Sub
    On Error Resume Next
    For c = 1 To sample.Columns.Count
        Set col = sample.Columns(c)
        If col.MergeCells Then col.UnMerge
    Next c
    sample.Clear
    On Error GoTo 0
End Sub

' 一套项目信息：先拆掉这一段的真实合并，被合并盖住的空行写成等于套首行，再刷假合并样式。已有内容不改。
Private Function 统一一张表项目信息(ByVal ws As Worksheet) As String
    Dim header As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim dataStart As Long
    Dim lastR As Long
    Dim r As Long
    Dim text As String
    Dim currentStart As Long
    Dim n As Long
    Dim wasProtected As Boolean
    Dim onProject As Boolean
    If ws Is Nothing Then
        统一一张表项目信息 = "没有表，跳过"
        Exit Function
    End If
    header = 找到表头(ws)
    If header < 1 Then
        统一一张表项目信息 = "格式不符，跳过"
        Exit Function
    End If
    catCol = 表上类别列(ws, header)
    If catCol < 2 Then
        统一一张表项目信息 = "格式不符，跳过"
        Exit Function
    End If
    deptCol = 找到列(ws, header, "部门")
    dataStart = header + 1
    onProject = 名单含(配置项目表, Trim$(ws.Name))
    If Not onProject Then
        If 配置数据起 > dataStart Then dataStart = 配置数据起
    End If
    lastR = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If lastR < dataStart Then
        统一一张表项目信息 = "无数据，跳过"
        Exit Function
    End If
    If lastR > dataStart + 30000 Then lastR = dataStart + 30000
    wasProtected = ws.ProtectContents
    On Error Resume Next
    ws.Unprotect ""
    ws.Unprotect
    On Error GoTo 统一失败
    For r = dataStart To lastR
        If 行含返修标记(ws, r, catCol, deptCol) _
            Or 是排序停行(格子文字(ws.Cells(r, catCol))) _
            Or 是排序停行(格子文字(ws.Cells(r, deptCol))) Then
            lastR = r - 1
            Exit For
        End If
    Next r
    If lastR < dataStart Then
        统一一张表项目信息 = "无普通组，跳过"
        GoTo 统一收尾
    End If
    currentStart = 0
    For r = dataStart To lastR
        text = 格子文字(ws.Cells(r, catCol))
        If 是销售起(text) Then
            If currentStart > 0 Then
                统一一套项目信息 ws, header, currentStart, r - 1, catCol
                n = n + 1
            End If
            currentStart = r
        End If
    Next r
    If currentStart > 0 Then
        统一一套项目信息 ws, header, currentStart, lastR, catCol
        n = n + 1
    End If
    If n < 1 Then
        统一一张表项目信息 = "未找到套，跳过"
    Else
        统一一张表项目信息 = "假合并 " & n & " 套"
    End If
    GoTo 统一收尾
统一失败:
    统一一张表项目信息 = "失败：" & Err.Description
    Err.Clear
统一收尾:
    If wasProtected Then
        On Error Resume Next
        ws.Protect Password:="", DrawingObjects:=True, Contents:=True, Scenarios:=True, UserInterfaceOnly:=False
        ws.EnableSelection = xlNoRestrictions
        On Error GoTo 0
    End If
End Function

Private Sub 统一一套项目信息(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal r1 As Long, ByVal r2 As Long, ByVal catCol As Long)
    Dim c As Long
    Dim title As String
    Dim yieldCol As Long
    If r2 < r1 Or catCol < 2 Then Exit Sub
    yieldCol = 0
    For c = 1 To catCol - 1
        title = 表头文本(ws, header, c)
        If title = "Total良率" Then yieldCol = c
        If 是项目信息列(title) Or title = "Total良率" Then
            拆开一列 ws, r1, r2, c
            补套内空行 ws, r1, r2, c
        End If
    Next c
    ws.Rows(CStr(r1) & ":" & CStr(r2)).RowHeight = 18
    假合并一段 ws, r1, r2, catCol, yieldCol
End Sub

Private Function 是项目信息列(ByVal title As String) As Boolean
    title = Trim$(title)
    If Len(title) = 0 Then Exit Function
    If title = "类别" Or title = "业务分类" Then Exit Function
    If title = "Total" Or title = "备注" Or title = "Total良率" Then Exit Function
    是项目信息列 = True
End Function

Private Sub 拆开一列(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal c As Long)
    Dim r As Long
    Dim area As Range
    Dim nextR As Long
    r = r1
    Do While r <= r2
        If ws.Cells(r, c).MergeCells Then
            Set area = ws.Cells(r, c).MergeArea
            nextR = area.Row + area.Rows.Count
            area.UnMerge
            If nextR <= r Then nextR = r + 1
            r = nextR
        Else
            r = r + 1
        End If
    Loop
End Sub

' ⑩：数据区项目信息列整块拆开，空着的下行补公式。项目表等于套首行；分厂/集团汇总等于项目表套首行。已有内容不改。
Private Function 检查并补套内信息(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByRef starts() As Long, ByRef ends() As Long, ByVal n As Long, ByVal onProject As Boolean) As String
    Dim i As Long
    Dim c As Long
    Dim r1 As Long
    Dim r2 As Long
    Dim title As String
    Dim filled As Long
    Dim beforeEmpty As Long
    If ws Is Nothing Or catCol < 2 Or n < 1 Then
        检查并补套内信息 = "0"
        Exit Function
    End If
    整块拆开信息列 ws, header, catCol, starts(1), ends(n)
    For i = 1 To n
        r1 = starts(i)
        r2 = ends(i)
        If r2 < r1 Then GoTo NextFillSuite
        For c = 1 To catCol - 1
            title = 表头文本(ws, header, c)
            If 是项目信息列(title) Or title = "Total良率" Then
                beforeEmpty = 套内空行数(ws, r1, r2, c, Not onProject)
                If beforeEmpty > 0 Then
                    If onProject Then
                        补项目套空行 ws, r1, r2, c
                    Else
                        补输出套空行 ws, header, r1, r2, c
                    End If
                    filled = filled + beforeEmpty - 套内空行数(ws, r1, r2, c, Not onProject)
                End If
            End If
        Next c
NextFillSuite:
    Next i
    检查并补套内信息 = CStr(filled)
End Function

' 数据区项目信息列（含 Total良率）按连续列整段 UnMerge，不按套、不逐格拆。
Private Sub 整块拆开信息列(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal r1 As Long, ByVal r2 As Long)
    Dim infoCols() As Long
    Dim nInfo As Long
    Dim yieldCol As Long
    Dim blockC1() As Long
    Dim blockC2() As Long
    Dim nBlock As Long
    Dim c As Long
    Dim b As Long
    Dim title As String
    If ws Is Nothing Or catCol < 2 Or r2 < r1 Then Exit Sub
    yieldCol = 0
    nInfo = 0
    ReDim infoCols(1 To catCol)
    For c = 1 To catCol - 1
        title = 表头文本(ws, header, c)
        If title = "Total良率" Then
            yieldCol = c
        ElseIf 是项目信息列(title) Then
            nInfo = nInfo + 1
            infoCols(nInfo) = c
        End If
    Next c
    On Error Resume Next
    If nInfo >= 1 Then
        信息列连续块 infoCols, nInfo, blockC1, blockC2, nBlock
        For b = 1 To nBlock
            ws.Range(ws.Cells(r1, blockC1(b)), ws.Cells(r2, blockC2(b))).UnMerge
        Next b
    End If
    If yieldCol > 0 Then
        ws.Range(ws.Cells(r1, yieldCol), ws.Cells(r2, yieldCol)).UnMerge
    End If
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 套内空行数(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal c As Long, _
    Optional ByVal 含首行 As Boolean = False) As Long
    Dim r As Long
    Dim n As Long
    Dim startR As Long
    If r2 < r1 Or c < 1 Then Exit Function
    startR = r1 + 1
    If 含首行 Then startR = r1
    If startR > r2 Then Exit Function
    For r = startR To r2
        If Len(Trim$(CStr(ws.Cells(r, c).Formula))) = 0 Then n = n + 1
    Next r
    套内空行数 = n
End Function

' 分厂/集团汇总：空着的格子写成 =项目!同列项目套首行。对不上项目套时，退回等于本套首行。
Private Sub 补输出套空行(ByVal ws As Worksheet, ByVal header As Long, _
    ByVal r1 As Long, ByVal r2 As Long, ByVal c As Long)
    Dim project As Worksheet
    Dim projHeader As Long
    Dim projRow As Long
    Dim srcCol As Long
    Dim title As String
    Dim r As Long
    Dim f As String
    If r2 < r1 Or c < 1 Then Exit Sub
    Set project = 找到项目表()
    title = 表头文本(ws, header, c)
    projRow = 输出套对应项目首行(ws, r1)
    If Not project Is Nothing And projRow > 0 Then
        projHeader = 找到表头(project)
        srcCol = 0
        If projHeader > 0 And Len(title) > 0 Then srcCol = 找到列(project, projHeader, title)
        If srcCol < 1 Then srcCol = c
        If srcCol > 0 Then
            f = "=" & 引用表(project.Name) & "!" & 列字母(srcCol) & CStr(projRow)
            For r = r1 To r2
                If Len(Trim$(CStr(ws.Cells(r, c).Formula))) = 0 Then
                    ws.Cells(r, c).Formula = f
                End If
            Next r
            Exit Sub
        End If
    End If
    补套内空行 ws, r1, r2, c
End Sub

Private Function 输出套对应项目首行(ByVal ws As Worksheet, ByVal r1 As Long) As Long
    Dim project As Worksheet
    Dim header As Long
    Dim catCol As Long
    Dim projHeader As Long
    Dim projCat As Long
    Dim lastR As Long
    Dim r As Long
    Dim key As String
    Dim wantOcc As Long
    Dim occ As Long
    Dim parsed As Long
    parsed = 公式里的项目行(ws, r1)
    If parsed > 0 Then
        输出套对应项目首行 = parsed
        Exit Function
    End If
    Set project = 找到项目表()
    If project Is Nothing Then Exit Function
    header = 找到表头(ws)
    catCol = 表上类别列(ws, header)
    key = 套键(ws, r1)
    wantOcc = 1
    If header > 0 And catCol > 0 Then
        For r = header + 1 To r1 - 1
            If 是销售起(格子文字(ws.Cells(r, catCol))) Then
                If 套键(ws, r) = key Then wantOcc = wantOcc + 1
            End If
        Next r
    End If
    projHeader = 找到表头(project)
    projCat = 表上类别列(project, projHeader)
    If projHeader < 1 Or projCat < 1 Then Exit Function
    lastR = 有限向上末行(project, projCat, projHeader + 1)
    occ = 0
    For r = projHeader + 1 To lastR
        If 是销售起(格子文字(project.Cells(r, projCat))) Then
            If 套键(project, r) = key Then
                occ = occ + 1
                If occ = wantOcc Then
                    输出套对应项目首行 = r
                    Exit Function
                End If
            End If
        End If
    Next r
End Function

Private Function 公式里的项目行(ByVal ws As Worksheet, ByVal r1 As Long) As Long
    Dim header As Long
    Dim catCol As Long
    Dim c As Long
    Dim f As String
    Dim p As Long
    Dim n As Long
    Dim ch As String
    header = 找到表头(ws)
    catCol = 表上类别列(ws, header)
    If catCol < 2 Then Exit Function
    For c = 1 To catCol - 1
        f = Trim$(CStr(ws.Cells(r1, c).Formula))
        If Left$(f, 1) = "=" And InStr(1, f, "项目", vbTextCompare) > 0 Then
            p = Len(f)
            n = 0
            Do While p >= 1
                ch = Mid$(f, p, 1)
                If ch < "0" Or ch > "9" Then Exit Do
                n = n + 1
                p = p - 1
            Loop
            If n > 0 Then
                公式里的项目行 = CLng(Right$(f, n))
                Exit Function
            End If
        End If
    Next c
End Function

' 项目表：套首行保持原样。下面空着的格子写成等于套首行，相对引用，不写 $。
Private Sub 补项目套空行(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal c As Long)
    Dim r As Long
    Dim f As String
    If r2 <= r1 Or c < 1 Then Exit Sub
    If Len(Trim$(CStr(ws.Cells(r1, c).Formula))) = 0 Then Exit Sub
    f = "=" & 列字母(c) & CStr(r1)
    For r = r1 + 1 To r2
        If Len(Trim$(CStr(ws.Cells(r, c).Formula))) = 0 Then
            ws.Cells(r, c).Formula = f
        End If
    Next r
End Sub

' 套首行保持原样。下面空着的格子等于套首行，相对引用，不写 $。
Private Sub 补套内空行(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal c As Long)
    Dim r As Long
    Dim top As String
    Dim f As String
    If r2 <= r1 Or c < 1 Then Exit Sub
    top = Trim$(CStr(ws.Cells(r1, c).Formula))
    If Len(top) = 0 Then Exit Sub
    If Left$(top, 1) = "=" Then
        f = top
    Else
        f = "=" & 列字母(c) & CStr(r1)
    End If
    For r = r1 + 1 To r2
        If Len(Trim$(CStr(ws.Cells(r, c).Formula))) = 0 Then
            ws.Cells(r, c).Formula = f
        End If
    Next r
End Sub

Private Sub 铺样式(ByVal area As Range, ByVal styleName As String)
    On Error Resume Next
    area.Style = styleName
    On Error GoTo 0
End Sub

Private Sub 准备项目样式(ByVal wb As Workbook)
    Dim st As Style
    Set st = 取或建样式(wb, "产销项目信息")
    填项目样式 st, False
    Set st = 取或建样式(wb, "产销良率")
    填项目样式 st, True
End Sub

Private Function 取或建样式(ByVal wb As Workbook, ByVal styleName As String) As Style
    On Error Resume Next
    Set 取或建样式 = wb.Styles(styleName)
    On Error GoTo 0
    If 取或建样式 Is Nothing Then
        Set 取或建样式 = wb.Styles.Add(styleName)
    End If
End Function

Private Sub 填项目样式(ByVal st As Style, ByVal yield As Boolean)
    With st
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .Interior.Pattern = xlSolid
        .Locked = False
        .Borders(xlEdgeLeft).LineStyle = xlContinuous
        .Borders(xlEdgeRight).LineStyle = xlContinuous
        .Borders(xlEdgeTop).LineStyle = xlContinuous
        .Borders(xlEdgeBottom).LineStyle = xlContinuous
        .Borders(xlEdgeLeft).Weight = xlThin
        .Borders(xlEdgeRight).Weight = xlThin
        .Borders(xlEdgeTop).Weight = xlThin
        .Borders(xlEdgeBottom).Weight = xlThin
        .Borders(xlEdgeLeft).Color = RGB(0, 0, 0)
        .Borders(xlEdgeRight).Color = RGB(0, 0, 0)
        .Borders(xlEdgeTop).Color = RGB(0, 0, 0)
        .Borders(xlEdgeBottom).Color = RGB(0, 0, 0)
        If yield Then
            .Interior.Color = RGB(217, 217, 217)
            .NumberFormat = "0%"
        Else
            .Interior.Color = RGB(255, 255, 255)
            .NumberFormat = "General"
        End If
    End With
End Sub

' 固定列四边细黑。月周区（类别右边到最后一列）套内灰边，套的外缘黑边。
' 光学差异及之后的类别、月周格用浅暖底；瓶颈投产-物料月周淡紫、模块投入月周淡青（盖过暖底）。
' 类别/月周：居中、自动换行。Total/备注仍跟白/暖，不吃这两条特殊色。
Private Sub 铺数据区边框(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal catCol As Long, ByVal lastCol As Long)
    Dim span As Long
    Dim r As Long
    If r2 < r1 Or catCol < 1 Then Exit Sub
    准备边框样式 ws.Parent
    span = 套跨度(ws)
    If span < 1 Then span = r2 - r1 + 1
    r = r1
    Do While r <= r2
        铺一套边框 ws, r, Application.WorksheetFunction.Min(r + span - 1, r2), catCol, lastCol
        r = r + span
    Loop
End Sub

' 月/周区一套一个矩形：内灰外黑。最上行只有上缘黑，最下行只有下缘黑。
' 项目表业务分类跟生成模板：绿/蓝/橙字/黄/紫；分厂/集团仍用产销类别样式。
Private Sub 铺一套边框(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal catCol As Long, ByVal lastCol As Long)
    Dim r As Long
    Dim c1 As Long
    Dim c2 As Long
    Dim maskL As Long
    Dim maskR As Long
    Dim maskM As Long
    Dim label As String
    Dim box As Range
    Dim onProject As Boolean
    Dim header As Long
    Dim specialFill As Long
    If r2 < r1 Then Exit Sub
    onProject = 是项目表(ws)
    header = 0
    For r = r1 To r2
        label = 格子文字(ws.Cells(r, catCol))
        If onProject Then
            刷项目业务分类格 ws.Cells(r, catCol), label
        ElseIf 行要强调(label) Then
            铺样式 ws.Cells(r, catCol), "产销类别强调"
        Else
            铺样式 ws.Cells(r, catCol), "产销类别"
        End If
    Next r
    铺满黑框 ws.Range(ws.Cells(r1, catCol), ws.Cells(r2, catCol))
    If lastCol <= catCol Then Exit Sub
    c1 = catCol + 1
    c2 = lastCol
    For r = r1 To r2
        label = 格子文字(ws.Cells(r, catCol))
        maskL = 4
        maskR = 8
        maskM = 0
        If r = r1 Then
            maskL = maskL + 1
            maskR = maskR + 1
            maskM = maskM + 1
        End If
        If r = r2 Then
            maskL = maskL + 2
            maskR = maskR + 2
            maskM = maskM + 2
        End If
        If c1 = c2 Then
            铺月周 ws, r, c1, c1, maskL Or maskR, 行要强调(label)
            补月周边 ws, r, c1, c1, (maskL And 1) <> 0, (maskL And 2) <> 0, True, True
        Else
            铺月周 ws, r, c1, c1, maskL, 行要强调(label)
            补月周边 ws, r, c1, c1, (maskL And 1) <> 0, (maskL And 2) <> 0, True, False
            铺月周 ws, r, c2, c2, maskR, 行要强调(label)
            补月周边 ws, r, c2, c2, (maskR And 1) <> 0, (maskR And 2) <> 0, False, True
            If c2 > c1 + 1 Then
                铺月周 ws, r, c1 + 1, c2 - 1, maskM, 行要强调(label)
                补月周边 ws, r, c1 + 1, c2 - 1, (maskM And 1) <> 0, (maskM And 2) <> 0, False, False
            End If
        End If
        ' 物料淡紫 / 模块投入淡青：只盖月周格，盖过暖底；类别列、Total、备注不动。
        specialFill = 数据区月周特殊底色(label)
        If specialFill <> 0 Then
            If header < 1 Then
                header = 找到表头(ws)
                If header < 1 And 配置表头行 > 1 Then header = 配置表头行
            End If
            If header >= 1 Then 刷行月周特殊底色 ws, header, r, c1, c2, specialFill
        End If
    Next r
    ' 再按整块收一次套缘，避免基底或格式刷把最上/最下行的黑边冲掉。
    Set box = ws.Range(ws.Cells(r1, c1), ws.Cells(r2, c2))
    一边 box.borders(xlEdgeTop), True
    一边 box.borders(xlEdgeBottom), True
    一边 box.borders(xlEdgeLeft), True
    一边 box.borders(xlEdgeRight), True
    If r2 > r1 Then 一边 box.borders(xlInsideHorizontal), False
    If c2 > c1 Then 一边 box.borders(xlInsideVertical), False
End Sub

' 与月周表头色板同档：淡紫 idx5、淡青 idx4。0=无特殊色，走原白/暖。
Private Function 数据区月周特殊底色(ByVal label As String) As Long
    If label = "瓶颈投产-物料" Then
        数据区月周特殊底色 = RGB(246, 240, 250)
    ElseIf label = "模块投入" Then
        数据区月周特殊底色 = RGB(240, 250, 246)
    End If
End Function

' 只改类别右边的月列、周列底色；Total / 备注列跳过。
Private Sub 刷行月周特殊底色(ByVal ws As Worksheet, ByVal header As Long, ByVal rowNum As Long, _
    ByVal c1 As Long, ByVal c2 As Long, ByVal fill As Long)
    Dim c As Long
    If ws Is Nothing Or header < 1 Or rowNum < 1 Or c2 < c1 Or fill = 0 Then Exit Sub
    For c = c1 To c2
        If 是月列(ws, header, c) Or 是周列(ws, header, c) Then
            With ws.Cells(rowNum, c).Interior
                .Pattern = xlSolid
                .Color = fill
            End With
        End If
    Next c
End Sub

Private Sub 补月周边(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal c1 As Long, ByVal c2 As Long, _
    ByVal topBlack As Boolean, ByVal bottomBlack As Boolean, ByVal leftBlack As Boolean, ByVal rightBlack As Boolean)
    Dim area As Range
    If c2 < c1 Then Exit Sub
    Set area = ws.Range(ws.Cells(rowNum, c1), ws.Cells(rowNum, c2))
    一边 area.Borders(xlEdgeTop), topBlack
    一边 area.Borders(xlEdgeBottom), bottomBlack
    一边 area.Borders(xlEdgeLeft), leftBlack
    一边 area.Borders(xlEdgeRight), rightBlack
    If c2 > c1 Then 一边 area.Borders(xlInsideVertical), False
End Sub

Private Sub 一边(ByVal edge As Border, ByVal black As Boolean)
    edge.LineStyle = xlContinuous
    edge.Weight = xlThin
    If black Then
        edge.Color = RGB(0, 0, 0)
    Else
        edge.Color = RGB(208, 208, 208)
    End If
End Sub

Private Sub 铺月周(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal c1 As Long, ByVal c2 As Long, _
    ByVal mask As Long, ByVal accent As Boolean)
    Dim name As String
    Dim area As Range
    If c2 < c1 Then Exit Sub
    name = "产销月周" & CStr(mask)
    If accent Then name = name & "暖"
    Set area = ws.Range(ws.Cells(rowNum, c1), ws.Cells(rowNum, c2))
    铺样式 area, name
    ' 项目表月周数字格式由刷项目表数字格式按行决定，这里去掉样式自带的千分。
    If 是项目表(ws) Then
        On Error Resume Next
        area.NumberFormat = "General"
        Err.Clear
        On Error GoTo 0
    End If
End Sub

' 这一段里每一格四边都是细黑，含格子之间的横线、竖线。
Private Sub 铺满黑框(ByVal area As Range)
    If area Is Nothing Then Exit Sub
    With area.Borders
        .LineStyle = xlContinuous
        .Weight = xlThin
        .Color = RGB(0, 0, 0)
    End With
End Sub

Private Sub 准备边框样式(ByVal wb As Workbook)
    Dim st As Style
    Dim mask As Long
    Set st = 取或建样式(wb, "产销类别")
    填类别样式 st, False
    Set st = 取或建样式(wb, "产销类别强调")
    填类别样式 st, True
    For mask = 0 To 15
        Set st = 取或建样式(wb, "产销月周" & CStr(mask))
        填月周样式 st, mask, False
        Set st = 取或建样式(wb, "产销月周" & CStr(mask) & "暖")
        填月周样式 st, mask, True
    Next mask
End Sub

Private Sub 填类别样式(ByVal st As Style, ByVal accent As Boolean)
    With st
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = True
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .NumberFormat = "General"
        .Interior.Pattern = xlSolid
        .Locked = False
        If accent Then
            .Interior.Color = RGB(255, 250, 245)
        Else
            .Interior.Color = RGB(255, 255, 255)
        End If
    End With
    描样式黑边 st
End Sub

Private Sub 填月周样式(ByVal st As Style, ByVal mask As Long, ByVal accent As Boolean)
    With st
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = RGB(0, 0, 0)
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .NumberFormat = "#,##0;-#,##0;""-"""
        .Interior.Pattern = xlSolid
        .Locked = False
        If accent Then
            .Interior.Color = RGB(255, 250, 245)
        Else
            .Interior.Color = RGB(255, 255, 255)
        End If
    End With
    描样式一边 st.Borders(xlEdgeTop), (mask And 1) <> 0
    描样式一边 st.Borders(xlEdgeBottom), (mask And 2) <> 0
    描样式一边 st.Borders(xlEdgeLeft), (mask And 4) <> 0
    描样式一边 st.Borders(xlEdgeRight), (mask And 8) <> 0
End Sub

Private Sub 描样式黑边(ByVal st As Style)
    描样式一边 st.Borders(xlEdgeTop), True
    描样式一边 st.Borders(xlEdgeBottom), True
    描样式一边 st.Borders(xlEdgeLeft), True
    描样式一边 st.Borders(xlEdgeRight), True
End Sub

Private Sub 描样式一边(ByVal edge As Border, ByVal black As Boolean)
    edge.LineStyle = xlContinuous
    edge.Weight = xlThin
    If black Then
        edge.Color = RGB(0, 0, 0)
    Else
        edge.Color = RGB(208, 208, 208)
    End If
End Sub

Private Function 行要强调(ByVal label As String) As Boolean
    Dim i As Long
    If 配置套 Is Nothing Or Len(label) = 0 Then Exit Function
    For i = 1 To 配置套.Count
        If CStr(配置套(i)) = label Then
            行要强调 = (i >= 6)
            Exit Function
        End If
    Next i
End Function

' 项目表类别列：括号内旧厂名按 formerFrom→formerTo 换成新名，再按模板重刷底色。
Private Sub 整理项目类别厂名(ByVal ws As Worksheet, ByVal header As Long, ByVal catCol As Long, _
    ByVal dataStart As Long, ByVal lastR As Long)
    Dim r As Long
    Dim oldLabel As String
    Dim newLabel As String
    Dim cell As Range
    If ws Is Nothing Or Not 是项目表(ws) Then Exit Sub
    If catCol < 1 Or lastR < dataStart Then Exit Sub
    If 配置旧厂从 Is Nothing Or 配置旧厂到 Is Nothing Then Exit Sub
    If 配置旧厂从.Count < 1 Or 配置旧厂到.Count <> 配置旧厂从.Count Then Exit Sub
    For r = dataStart To lastR
        Set cell = ws.Cells(r, catCol)
        oldLabel = Trim$(CStr(cell.Text))
        If Len(oldLabel) = 0 Then oldLabel = Trim$(CStr(cell.Value2))
        If Len(oldLabel) = 0 Then GoTo NextProjBiz
        newLabel = 类别括号厂名换新(oldLabel)
        If newLabel <> oldLabel Then
            cell.NumberFormat = "@"
            cell.Value2 = newLabel
            oldLabel = newLabel
        End If
        刷项目业务分类格 cell, oldLabel
NextProjBiz:
    Next r
    清表头字缓存 ws
End Sub

' 只改销售预测 / 投产厂别括号内厂名；良率、周期等不动。旧名对不上则原样返回。
Private Function 类别括号厂名换新(ByVal label As String) As String
    Dim text As String
    Dim prefix As String
    Dim inside As String
    Dim mapped As String
    Dim p1 As Long
    Dim p2 As Long
    Dim useFull As Boolean
    类别括号厂名换新 = label
    text = Trim$(label)
    If Len(text) = 0 Then Exit Function
    If Not (Left$(text, 4) = "销售预测" Or InStr(1, text, "投产厂别") > 0) Then Exit Function
    p1 = InStr(1, text, "(")
    useFull = False
    If p1 = 0 Then
        p1 = InStr(1, text, "（")
        useFull = True
    End If
    If p1 < 2 Then Exit Function
    If useFull Then
        p2 = InStr(p1 + 1, text, "）")
    Else
        p2 = InStr(p1 + 1, text, ")")
    End If
    If p2 <= p1 + 1 Then Exit Function
    prefix = Left$(text, p1 - 1)
    inside = Trim$(Mid$(text, p1 + 1, p2 - p1 - 1))
    If Len(inside) = 0 Then Exit Function
    mapped = 旧厂换成新厂(inside)
    If Len(mapped) = 0 Or mapped = inside Then Exit Function
    If useFull Then
        类别括号厂名换新 = prefix & "（" & mapped & "）" & Mid$(text, p2 + 1)
    Else
        类别括号厂名换新 = prefix & "(" & mapped & ")" & Mid$(text, p2 + 1)
    End If
End Function

' 按旧名长度从长到短匹配，避免短名误伤长名。
Private Function 旧厂换成新厂(ByVal oldName As String) As String
    Dim i As Long
    Dim best As Long
    Dim bestLen As Long
    Dim cur As String
    Dim n As Long
    旧厂换成新厂 = oldName
    If 配置旧厂从 Is Nothing Or 配置旧厂到 Is Nothing Then Exit Function
    n = 配置旧厂从.Count
    If n < 1 Or 配置旧厂到.Count <> n Then Exit Function
    best = 0
    bestLen = -1
    For i = 1 To n
        cur = Trim$(CStr(配置旧厂从(i)))
        If Len(cur) > 0 And cur = oldName Then
            If Len(cur) > bestLen Then
                best = i
                bestLen = Len(cur)
            End If
        End If
    Next i
    If best < 1 Then Exit Function
    旧厂换成新厂 = Trim$(CStr(配置旧厂到(best)))
End Function

' 项目表业务分类：与生成模板同一套底色/字色（销售预测绿、良率蓝、周期蓝橙字、Optics 厂别黄、Module 厂别紫）。
Private Sub 刷项目业务分类格(ByVal cell As Range, ByVal label As String)
    Dim fill As Long
    Dim fontColor As Long
    Dim text As String
    If cell Is Nothing Then Exit Sub
    text = Trim$(label)
    fill = RGB(255, 255, 255)
    fontColor = RGB(0, 0, 0)
    If text = "瓶颈物料" Or Left$(text, 4) = "销售预测" Or 是销售起(text) Then
        fill = RGB(232, 245, 233)
    ElseIf InStr(1, text, "周期") > 0 Then
        fill = RGB(227, 242, 253)
        fontColor = RGB(237, 125, 49)
    ElseIf InStr(1, text, "良率") > 0 Then
        fill = RGB(227, 242, 253)
    ElseIf Left$(text, 6) = "Module" And InStr(1, text, "投产厂别") > 0 Then
        fill = RGB(250, 245, 252)
    ElseIf InStr(1, text, "投产厂别") > 0 Then
        fill = RGB(255, 249, 230)
    End If
    On Error Resume Next
    With cell
        .Font.Name = "微软雅黑"
        .Font.Size = 10
        .Font.Bold = False
        .Font.Color = fontColor
        .HorizontalAlignment = xlCenter
        .VerticalAlignment = xlCenter
        .WrapText = True
        .NumberFormat = "@"
        .Interior.Pattern = xlSolid
        .Interior.Color = fill
    End With
    Err.Clear
    On Error GoTo 0
End Sub

Private Sub 定列宽(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long)
    Dim c As Long
    Dim title As String
    If headerRow < 1 Or lastCol < 1 Then Exit Sub
    For c = 1 To lastCol
        title = 格子文字(ws.Cells(headerRow, c))
        ws.Columns(c).ColumnWidth = 列宽字符(title)
    Next c
End Sub

Private Function 列宽字符(ByVal title As String) As Double
    列宽字符 = 11
    Select Case title
        Case "部门": 列宽字符 = 5
        Case "速率": 列宽字符 = 6
        Case "量产PC": 列宽字符 = 7
        Case "项目号": 列宽字符 = 10
        Case "RD/智禾 PC": 列宽字符 = 7
        Case "SM/MM": 列宽字符 = 6
        Case "平台": 列宽字符 = 6
        Case "大机种": 列宽字符 = 18
        Case "机种-DP/MRP": 列宽字符 = 18
        Case "客户": 列宽字符 = 6
        Case "配置": 列宽字符 = 12
        Case "上月未开工单": 列宽字符 = 7
        Case "WIP(换算成模块产出)": 列宽字符 = 10
        Case "Module 库存": 列宽字符 = 7
        Case "VIM库存": 列宽字符 = 7
        Case "未清销售PO": 列宽字符 = 7
        Case "Total良率": 列宽字符 = 7
        Case "总生产周期": 列宽字符 = 7
        Case "PIC版本", "倍数": 列宽字符 = 7
        Case "类别", "业务分类": 列宽字符 = 25
        Case "Total": 列宽字符 = 12
        Case "备注": 列宽字符 = 10
    End Select
End Function

' 周列：瓶颈投产-物料大于上一行的投产计划-DP 时浅红。空按 0。月列和 Total 不进。
Private Sub 加瓶颈条件格式(ByVal ws As Worksheet, ByVal catCol As Long, _
    ByVal headerRow As Long, ByVal r1 As Long, ByVal r2 As Long)
    Dim c As Long
    Dim lastCol As Long
    Dim runStart As Long
    Dim prev As Long
    Dim bn As String
    Dim dp As String
    If r2 < r1 Or catCol < 1 Or headerRow < 1 Then Exit Sub
    bn = 分厂瓶颈名
    dp = 套内原文("投产计划-DP")
    If Len(bn) = 0 Or Len(dp) = 0 Then Exit Sub
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    runStart = 0
    prev = 0
    For c = catCol + 1 To lastCol
        If 是周列(ws, headerRow, c) And Not ws.Columns(c).Hidden Then
            If runStart = 0 Then
                runStart = c
            ElseIf c > prev + 1 Then
                写一段瓶颈格式 ws, catCol, r1, r2, runStart, prev, bn, dp
                runStart = c
            End If
            prev = c
        End If
    Next c
    If runStart > 0 Then 写一段瓶颈格式 ws, catCol, r1, r2, runStart, prev, bn, dp
End Sub

Private Sub 写一段瓶颈格式(ByVal ws As Worksheet, ByVal catCol As Long, _
    ByVal r1 As Long, ByVal r2 As Long, ByVal c1 As Long, ByVal c2 As Long, _
    ByVal bn As String, ByVal dp As String)
    Dim area As Range
    Dim fc As Object
    Dim catLetter As String
    Dim weekLetter As String
    Dim formula As String
    Set area = ws.Range(ws.Cells(r1, c1), ws.Cells(r2, c2))
    catLetter = 列字母(catCol)
    weekLetter = 列字母(c1)
    formula = "=OR(AND($" & catLetter & r1 & "=""" & bn & """," & _
        "N(" & weekLetter & r1 & ")>N(" & weekLetter & (r1 - 1) & "))," & _
        "AND($" & catLetter & r1 & "=""" & dp & """," & _
        "N(" & weekLetter & (r1 + 1) & ")>N(" & weekLetter & r1 & ")))"
    On Error Resume Next
    Set fc = area.FormatConditions.Add(xlExpression, , formula)
    If Not fc Is Nothing Then
        fc.Interior.Pattern = xlSolid
        fc.Interior.ColorIndex = 45
    End If
    On Error GoTo 0
End Sub

Private Function 套内原文(ByVal label As String) As String
    Dim i As Long
    套内原文 = label
    If 配置套 Is Nothing Or Len(label) = 0 Then Exit Function
    For i = 1 To 配置套.Count
        If CStr(配置套(i)) = label Then
            套内原文 = CStr(配置套(i))
            Exit Function
        End If
    Next i
End Function

Private Function 配置套偏移(ByVal wantSales As Boolean, ByVal label As String) As Long
    Dim i As Long
    配置套偏移 = -1
    If 配置套 Is Nothing Then Exit Function
    For i = 1 To 配置套.Count
        If wantSales Then
            If 是销售起(CStr(配置套(i))) Then
                配置套偏移 = i - 1
                Exit Function
            End If
        ElseIf CStr(配置套(i)) = label Then
            配置套偏移 = i - 1
            Exit Function
        End If
    Next i
End Function

Private Function 区内类别行(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal catCol As Long, ByVal label As String) As Long
    Dim cats As Variant
    Dim r As Long
    If r2 < r1 Or catCol < 1 Or Len(label) = 0 Then Exit Function
    cats = 读列(ws, catCol, r1, r2)
    For r = r1 To r2
        If 列项(cats, r - r1 + 1) = label Then
            区内类别行 = r
            Exit Function
        End If
    Next r
End Function

Private Sub 链项目信息(ByVal dest As Worksheet, ByVal src As Worksheet, ByVal r1 As Long, ByVal r2 As Long, _
    ByVal catCol As Long, ByVal srcRow As Long)
    Dim c As Long
    Dim title As String
    Dim srcCol As Long
    Dim srcHeader As Long
    Dim destHeader As Long
    Dim destCat As Long
    If r2 < r1 Then Exit Sub
    destHeader = 找到表头(dest)
    If destHeader < 1 Then destHeader = 配置表头行
    srcHeader = 找到表头(src)
    destCat = 表上类别列(dest, destHeader)
    If destCat < 1 Then destCat = catCol
    If destCat <= 1 Then Exit Sub
    For c = 1 To destCat - 1
        title = 表头文本(dest, destHeader, c)
        If title = "倍数" Or Len(title) = 0 Then GoTo NextLink
        srcCol = 0
        If srcHeader > 0 Then srcCol = 找到列(src, srcHeader, title)
        If srcCol < 1 Then GoTo NextLink
        链指定列 src, srcRow, srcCol, dest, r1, r2, c
NextLink:
    Next c
End Sub

Private Function 表上类别列(ByVal ws As Worksheet, ByVal headerRow As Long) As Long
    Dim h As Long
    h = headerRow
    If h < 1 Then h = 找到表头(ws)
    表上类别列 = 找到列(ws, h, "类别")
    If 表上类别列 = 0 Then 表上类别列 = 找到列(ws, h, "业务分类")
End Function

Private Sub 链指定列(ByVal src As Worksheet, ByVal srcRow As Long, ByVal srcCol As Long, _
    ByVal dest As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal destCol As Long)
    Dim arr() As Variant
    Dim i As Long
    Dim n As Long
    Dim f As String
    If r2 < r1 Or srcCol < 1 Or destCol < 1 Or srcRow < 1 Then Exit Sub
    n = r2 - r1 + 1
    f = "=" & 引用表(src.Name) & "!" & 列字母(srcCol) & srcRow
    ReDim arr(1 To n, 1 To 1)
    For i = 1 To n
        arr(i, 1) = f
    Next i
    dest.Range(dest.Cells(r1, destCol), dest.Cells(r2, destCol)).Formula = arr
End Sub

Private Sub 链一列(ByVal src As Worksheet, ByVal srcRow As Long, ByVal dest As Worksheet, _
    ByVal r1 As Long, ByVal r2 As Long, ByVal col As Long)
    Dim arr() As Variant
    Dim i As Long
    Dim n As Long
    Dim f As String
    If r2 < r1 Or col < 1 Then Exit Sub
    n = r2 - r1 + 1
    f = "=" & 引用表(src.Name) & "!" & 列字母(col) & srcRow
    ReDim arr(1 To n, 1 To 1)
    For i = 1 To n
        arr(i, 1) = f
    Next i
    dest.Range(dest.Cells(r1, col), dest.Cells(r2, col)).Formula = arr
End Sub

Private Sub 链一行(ByVal src As Worksheet, ByVal srcRow As Long, ByVal dest As Worksheet, _
    ByVal destRow As Long, ByVal c1 As Long, ByVal c2 As Long)
    Dim arr() As Variant
    Dim i As Long
    Dim n As Long
    If c2 < c1 Or destRow < 1 Or srcRow < 1 Then Exit Sub
    n = c2 - c1 + 1
    ReDim arr(1 To 1, 1 To n)
    For i = 1 To n
        arr(1, i) = "=" & 引用表(src.Name) & "!" & 列字母(c1 + i - 1) & srcRow
    Next i
    dest.Range(dest.Cells(destRow, c1), dest.Cells(destRow, c2)).Formula = arr
End Sub

Private Sub 复制一行数值(ByVal src As Worksheet, ByVal srcRow As Long, ByVal dest As Worksheet, _
    ByVal destRow As Long, ByVal c1 As Long, ByVal c2 As Long)
    If c2 < c1 Or destRow < 1 Or srcRow < 1 Then Exit Sub
    dest.Range(dest.Cells(destRow, c1), dest.Cells(destRow, c2)).Value = _
        src.Range(src.Cells(srcRow, c1), src.Cells(srcRow, c2)).Value
End Sub

Private Function 分厂月改成周合计(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim c As Long
    Dim text As String
    Dim n As Long
    Dim weeks As String
    Dim cats As Variant
    Dim segStart As Long
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If lastRow <= headerRow Then Exit Function
    cats = 读列(ws, catCol, headerRow + 1, lastRow)
    For c = 1 To lastCol
        If Not 是月列(ws, headerRow, c) Then GoTo NextGenCol
        weeks = 本月周列(ws, headerRow, lastCol, 表头文本(ws, headerRow, c))
        If Len(weeks) = 0 Then GoTo NextGenCol
        segStart = 0
        For r = headerRow + 1 To lastRow
            If 只写起始行 > 0 And r < 只写起始行 Then GoTo NextGenRow
            text = 列项(cats, r - headerRow)
            If 是停词(text) Then
                If segStart > 0 Then n = n + 写入一段月公式(ws, c, segStart, r - 1, weeks)
                GoTo NextGenCol
            End If
            If text = "" Or text = PMC名 Or 名单含(配置跳过月, text) Then
                If segStart > 0 Then
                    n = n + 写入一段月公式(ws, c, segStart, r - 1, weeks)
                    segStart = 0
                End If
            ElseIf segStart = 0 Then
                segStart = r
            End If
NextGenRow:
        Next r
        If segStart > 0 Then n = n + 写入一段月公式(ws, c, segStart, lastRow, weeks)
NextGenCol:
    Next c
    分厂月改成周合计 = n
End Function

Private Function 写分厂公式(ByVal ws As Worksheet) As Long
    Dim 分项 As String
    写分厂公式 = 写分厂公式分项(ws, 分项)
End Function

' 与写分厂公式同一套，另外记下周公式/月合计/差异/Total 的秒数和格子数。
Private Function 写分厂公式分项(ByVal ws As Worksheet, ByRef 分项 As String) As Long
    Dim n As Long
    Dim tStep As Single
    Dim secWeek As Single
    Dim secMonth As Single
    Dim secDiff As Single
    Dim secTotal As Single
    Dim nWeek As Long
    Dim nMonth As Long
    Dim nDiff As Long
    Dim nTotal As Long
    分项 = ""
    If 是五百零一表(ws) Then Exit Function
    进度说 ws.Name & "  正在写周公式"
    tStep = Timer
    nWeek = 写套内周公式(ws)
    secWeek = 格式耗时秒(tStep)
    n = nWeek
    进度说 ws.Name & "  正在写月合计（周公式" & Format$(secWeek, "0.0") & "s/" & nWeek & "格）"
    tStep = Timer
    nMonth = 分厂月改成周合计(ws)
    secMonth = 格式耗时秒(tStep)
    n = n + nMonth
    进度说 ws.Name & "  正在写差异（月合计" & Format$(secMonth, "0.0") & "s/" & nMonth & "格）"
    tStep = Timer
    nDiff = 写差异公式(ws)
    secDiff = 格式耗时秒(tStep)
    n = n + nDiff
    进度说 ws.Name & "  正在写 Total（差异" & Format$(secDiff, "0.0") & "s/" & nDiff & "格）"
    tStep = Timer
    nTotal = 写Total公式(ws)
    secTotal = 格式耗时秒(tStep)
    n = n + nTotal
    分项 = "周公式=" & Format$(secWeek, "0.0") & "s/" & nWeek & "格" _
        & " 月合计=" & Format$(secMonth, "0.0") & "s/" & nMonth & "格" _
        & " 差异=" & Format$(secDiff, "0.0") & "s/" & nDiff & "格" _
        & " Total=" & Format$(secTotal, "0.0") & "s/" & nTotal & "格"
    写分厂公式分项 = n
End Function

' 同一行每个周格都是同一套算法，只换本周序号。格子空，公式里按 0 或 1 算，不改算法。
' 光周期、模周期留在公式里，取这一行最后一个有数的格子。改那一格，落周跟着变。多家厂并且本厂光有值、模空或光小于模，再加一周。
' 销售预测：表名等于括号里的厂，同一周直接接项目，整额。别的厂也引用同一格，结果取 0。
' 瓶颈投产-物料：项目表这一周还是手填总量时，按本厂光学比例拆成数值。已经是数，或项目表已是合计，就不动。
' 投产计划-DP：源周 = 本周 + 光周期 + 模周期 + 加周。周期取这一行最后一个有数的格子，写在公式里，改那一格就重算落周。
'   销售和光学比例取源周。光良率取本周。模良率取源周再往前模周期。
' 模块投入：每个周都写两笔。数量和光良率取源周，比例取本周。源周 = 本周往前光周期；跨段再往前一周。
' 模块产出：源周 = 本周往前模周期。取本表那一周的模块投入 × 项目表同一周的 Module 良率。
' PMC回复出货和两行产能的周格不写。
Private Function 写套内周公式(ByVal ws As Worksheet, Optional ByVal 项目表 As Worksheet, Optional ByVal 限定末行 As Long = 0, Optional ByVal 限定末列 As Long = 0) As Long
    Dim project As Worksheet
    Dim headerRow As Long
    Dim projHeader As Long
    Dim catCol As Long
    Dim projCat As Long
    Dim lastCol As Long
    Dim projLast As Long
    Dim lastRow As Long
    Dim span As Long
    Dim r As Long
    Dim r2 As Long
    Dim c As Long
    Dim i As Long
    Dim nWeek As Long
    Dim n As Long
    Dim srcRow As Long
    Dim key As String
    Dim weekCol() As Long
    Dim pCol() As Long
    Dim projWeek As Object
    Dim salesP As Long
    Dim bnP As Long
    Dim optYP As Long
    Dim modYP As Long
    Dim optCP As Long
    Dim modCP As Long
    Dim optRP As Long
    Dim modRP As Long
    Dim salesR As Long
    Dim bnR As Long
    Dim dpR As Long
    Dim inR As Long
    Dim outR As Long
    Dim salesHere As Boolean
    Dim optMulti As Boolean
    Dim colP As Long
    Dim suiteLabel As String
    If 项目表 Is Nothing Then
        Set project = 找到项目表()
    Else
        Set project = 项目表
    End If
    If project Is Nothing Then Exit Function
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    projHeader = 找到表头(project)
    projCat = 找到列(project, projHeader, "类别")
    If projCat = 0 Then projCat = 找到列(project, projHeader, "业务分类")
    If headerRow <= 0 Or catCol = 0 Or projHeader <= 0 Or projCat = 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    projLast = project.Cells(projHeader, project.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If 限定末列 > 0 And lastCol > 限定末列 Then lastCol = 限定末列
    If 限定末行 > 0 And lastRow > 限定末行 Then lastRow = 限定末行
    span = 套跨度(ws)
    If span < 1 Or lastRow <= headerRow Or lastCol <= catCol Then Exit Function
    nWeek = 0
    ReDim weekCol(1 To lastCol)
    For c = catCol + 1 To lastCol
        If 是周列(ws, headerRow, c) Then
            nWeek = nWeek + 1
            weekCol(nWeek) = c
        End If
    Next c
    If nWeek = 0 Then Exit Function
    ReDim pCol(1 To nWeek)
    Set projWeek = CreateObject("Scripting.Dictionary")
    For c = 1 To projLast
        key = 周表头键(表头文本(project, projHeader, c))
        If Len(key) > 0 Then
            记入 projWeek, key, c
        End If
    Next c
    For i = 1 To nWeek
        key = 周表头键(表头文本(ws, headerRow, weekCol(i)))
        If Len(key) > 0 Then
            If projWeek.Exists(key) Then pCol(i) = CLng(projWeek(key))
        End If
    Next i
    r = headerRow + 1
    If 配置数据起 > r Then r = 配置数据起
    Do While r <= lastRow
        suiteLabel = 格子文字(ws.Cells(r, catCol))
        If 是停词(suiteLabel) Then Exit Do
        If 是销售起(suiteLabel) Then
            r2 = r + span - 1
            If r2 > lastRow Then r2 = lastRow
            If 只写起始行 > 0 And r < 只写起始行 Then GoTo NextWeekSuite
            srcRow = 公式指向行(ws, r, catCol)
            salesP = 0
            bnP = 0
            optYP = 0
            modYP = 0
            optCP = 0
            modCP = 0
            optRP = 0
            modRP = 0
            If srcRow > 0 Then
                认项目套行 project, projCat, srcRow, 年度原名(ws.Name), salesP, bnP, optYP, modYP, optCP, modCP, optRP, modRP
            End If
            salesHere = False
            If salesP > 0 Then salesHere = 厂别对上(格子文字(project.Cells(salesP, projCat)), 年度原名(ws.Name))
            optMulti = False
            If srcRow > 0 Then optMulti = 光学多家(project, projCat, srcRow, pCol, nWeek)
            salesR = 区内类别行(ws, r, r2, catCol, 套内原文("销售预测"))
            bnR = 区内类别行(ws, r, r2, catCol, 套内原文("瓶颈投产-物料"))
            dpR = 区内类别行(ws, r, r2, catCol, 套内原文("投产计划-DP"))
            inR = 区内类别行(ws, r, r2, catCol, 套内原文("模块投入"))
            outR = 区内类别行(ws, r, r2, catCol, 套内原文("模块产出"))
            进度说 ws.Name & "  " & suiteLabel & "  开始写周公式"
            For i = 1 To nWeek
                If i = 1 Or i = nWeek Or (i Mod 8) = 0 Then
                    进度说 ws.Name & "  " & suiteLabel & "  周 " & CStr(i) & "/" & CStr(nWeek)
                End If
                colP = 外推列(pCol, nWeek, i)
                If salesR > 0 Then
                    写入公式 ws.Cells(salesR, weekCol(i)), 销售周公式(project, colP, salesP, salesHere), False
                    n = n + 1
                End If
                If bnR > 0 Then
                    If 写入分厂瓶颈值(ws.Cells(bnR, weekCol(i)), project, colP, bnP, optRP) Then n = n + 1
                End If
                If dpR > 0 Then
                    写入公式 ws.Cells(dpR, weekCol(i)), 投产周公式(project, i, nWeek, pCol, salesP, optYP, modYP, optRP, modRP, optCP, modCP, optMulti), False
                    n = n + 1
                End If
                If inR > 0 Then
                    写入公式 ws.Cells(inR, weekCol(i)), 模块投入周公式(project, i, nWeek, pCol, bnP, optYP, optRP, modRP, optCP), False
                    n = n + 1
                End If
                If outR > 0 Then
                    写入公式 ws.Cells(outR, weekCol(i)), 模块产出周公式(project, i, nWeek, weekCol, pCol, inR, modYP, modCP), False
                    n = n + 1
                End If
            Next i
NextWeekSuite:
            r = r2 + 1
        Else
            r = r + 1
        End If
    Loop
    写套内周公式 = n
End Function

Private Sub 认项目套行(ByVal project As Worksheet, ByVal catCol As Long, ByVal srcRow As Long, _
    ByVal plantName As String, ByRef salesP As Long, ByRef bnP As Long, ByRef optYP As Long, _
    ByRef modYP As Long, ByRef optCP As Long, ByRef modCP As Long, ByRef optRP As Long, _
    ByRef modRP As Long)
    Dim r As Long
    Dim text As String
    salesP = srcRow
    For r = srcRow To srcRow + 40
        text = 格子文字(project.Cells(r, catCol))
        If r > srcRow Then
            If 是销售起(text) Or 是停词(text) Then Exit For
        End If
        If InStr(1, text, "瓶颈物料") > 0 And InStr(1, text, "投产") = 0 Then bnP = r
        If InStr(1, text, "投产厂别") > 0 Then
            If InStr(1, text, "Optics") > 0 And 厂别对上(text, plantName) Then optRP = r
            If InStr(1, text, "Module") > 0 And 厂别对上(text, plantName) Then modRP = r
        ElseIf InStr(1, text, "周期") > 0 Then
            If InStr(1, text, "Optics") > 0 Then optCP = r
            If InStr(1, text, "Module") > 0 Then modCP = r
        ElseIf InStr(1, text, "良率") > 0 Then
            If InStr(1, text, "Optics") > 0 Then optYP = r
            If InStr(1, text, "Module") > 0 Then modYP = r
        End If
    Next r
End Sub

Private Function 厂别对上(ByVal text As String, ByVal plantName As String) As Boolean
    If Len(plantName) = 0 Then Exit Function
    厂别对上 = InStr(1, text, "(" & plantName & ")") > 0 Or InStr(1, text, "（" & plantName & "）") > 0
End Function

Private Function 公式指向行(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long) As Long
    Dim c As Long
    Dim f As String
    Dim p As Long
    Dim i As Long
    Dim ch As String
    If catCol < 2 Or rowNum < 1 Then Exit Function
    For c = 1 To catCol - 1
        f = ws.Cells(rowNum, c).Formula
        ' 被删项目留下的 #REF! 不算指向，继续看后面信息列
        If InStr(1, f, "#REF!", vbTextCompare) > 0 Then GoTo NextFormulaCol
        p = InStrRev(f, "!")
        If p > 0 Then
            i = Len(f)
            Do While i > p
                ch = Mid$(f, i, 1)
                If ch < "0" Or ch > "9" Then Exit Do
                i = i - 1
            Loop
            If i < Len(f) Then
                公式指向行 = CLng(Mid$(f, i + 1))
                Exit Function
            End If
        End If
NextFormulaCol:
    Next c
End Function

Private Function 周表头键(ByVal text As String) As String
    Dim bits() As String
    Dim yy As Long
    Dim mm As Long
    Dim dd As Long
    If Not 文本是周列(text) Then Exit Function
    bits = Split(text, "/")
    If UBound(bits) < 2 Then Exit Function
    If Not IsNumeric(bits(0)) Or Not IsNumeric(bits(1)) Or Not IsNumeric(bits(2)) Then Exit Function
    yy = CLng(bits(0))
    mm = CLng(bits(1))
    dd = CLng(bits(2))
    If yy >= 100 Then yy = yy Mod 100
    周表头键 = CStr(yy) & "/" & CStr(mm) & "/" & CStr(dd)
End Function

Private Function 行内首个周期(ByVal project As Worksheet, ByVal rowNum As Long, _
    ByRef pCol() As Long, ByVal nWeek As Long) As Long
    Dim i As Long
    Dim v As Variant
    If rowNum < 1 Then Exit Function
    For i = 1 To nWeek
        If pCol(i) > 0 Then
            v = project.Cells(rowNum, pCol(i)).Value2
            If Not IsError(v) Then
                If Not IsEmpty(v) Then
                    If IsNumeric(v) Then
                        If CDbl(v) <> 0 Then
                            行内首个周期 = Abs(CLng(CDbl(v)))
                            Exit Function
                        End If
                    End If
                End If
            End If
        End If
    Next i
End Function

Private Function 周上的周期(ByVal project As Worksheet, ByVal rowNum As Long, ByVal col As Long, _
    ByVal fallback As Long) As Long
    Dim v As Variant
    周上的周期 = fallback
    If rowNum < 1 Or col < 1 Then Exit Function
    v = project.Cells(rowNum, col).Value2
    If IsError(v) Or IsEmpty(v) Then Exit Function
    If Not IsNumeric(v) Then Exit Function
    If CDbl(v) = 0 Then Exit Function
    周上的周期 = Abs(CLng(CDbl(v)))
End Function

Private Function 格有数量(ByVal cell As Range) As Boolean
    Dim v As Variant
    Dim t As String
    On Error Resume Next
    v = cell.Value2
    On Error GoTo 0
    If IsError(v) Or IsEmpty(v) Then Exit Function
    If IsNumeric(v) Then
        格有数量 = (CDbl(v) <> 0)
        Exit Function
    End If
    t = Trim$(CStr(v))
    格有数量 = (Len(t) > 0 And t <> "-" And t <> "0")
End Function

' 套里任一厂的模块投产厂别，只要有一周有数，就不算整行没有。
Private Function 模比例有值(ByVal project As Worksheet, ByVal catCol As Long, ByVal srcRow As Long, _
    ByRef pCol() As Long, ByVal nWeek As Long) As Boolean
    Dim r As Long
    Dim i As Long
    Dim text As String
    For r = srcRow To srcRow + 40
        text = 格子文字(project.Cells(r, catCol))
        If r > srcRow Then
            If 是销售起(text) Or 是停词(text) Then Exit For
        End If
        If InStr(1, text, "Module") > 0 And InStr(1, text, "投产厂别") > 0 Then
            For i = 1 To nWeek
                If pCol(i) > 0 Then
                    If 格有数量(project.Cells(r, pCol(i))) Then
                        模比例有值 = True
                        Exit Function
                    End If
                End If
            Next i
        End If
    Next r
End Function

Private Function 比例数值(ByVal project As Worksheet, ByVal rowNum As Long, ByVal col As Long) As Double
    Dim v As Variant
    If rowNum < 1 Or col < 1 Then Exit Function
    v = project.Cells(rowNum, col).Value2
    If IsError(v) Or IsEmpty(v) Then Exit Function
    If Not IsNumeric(v) Then Exit Function
    比例数值 = CDbl(v)
End Function

' 模整行没有时，销售厂按 100%，其它厂按 0。否则读本厂那一格，空按 0。
Private Function 落点模比例(ByVal project As Worksheet, ByVal col As Long, ByVal modRow As Long, _
    ByVal modAbsent As Boolean, ByVal salesHere As Boolean) As Double
    If modAbsent Then
        If salesHere Then 落点模比例 = 1
        Exit Function
    End If
    落点模比例 = 比例数值(project, modRow, col)
End Function

Private Function 数或0(ByVal ref As String) As String
    数或0 = "IF(OR(" & ref & "=""""," & ref & "=""-""),0," & ref & ")"
End Function

Private Function 数或0格(ByVal project As Worksheet, ByVal col As Long, ByVal rowNum As Long) As String
    Dim ref As String
    ref = 项目格(project, col, rowNum)
    If Len(ref) = 0 Then
        数或0格 = "0"
        Exit Function
    End If
    数或0格 = 数或0(ref)
End Function

' 整行用同一个提前周。有销量的第一周决定要不要再加一周，后面每个周都按这个数去引用。
Private Function 套提前周(ByVal project As Worksheet, ByRef pCol() As Long, ByVal nWeek As Long, _
    ByVal salesP As Long, ByVal optRP As Long, ByVal modRP As Long, _
    ByVal optFall As Long, ByVal modFall As Long, ByVal optMulti As Boolean) As Long
    Dim i As Long
    Dim extra As Long
    extra = 0
    If optMulti And salesP > 0 Then
        For i = 1 To nWeek
            If pCol(i) > 0 Then
                If 格有数量(project.Cells(salesP, pCol(i))) Then
                    extra = 源周加周(project, pCol(i), optRP, modRP, True)
                    Exit For
                End If
            End If
        Next i
    End If
    套提前周 = optFall + modFall + extra
End Function

' 周序号在表内就用那一列。超出表尾就按同一列距继续往后。超出表头左边时改指到表尾右边的空列，避免踩到月份合计。
Private Function 外推列(ByRef cols() As Long, ByVal n As Long, ByVal idx As Long) As Long
    Dim i As Long
    Dim anchor As Long
    Dim anchorAt As Long
    Dim gap As Long
    Dim prev As Long
    If n < 1 Then Exit Function
    If idx >= 1 And idx <= n Then
        If cols(idx) > 0 Then
            外推列 = cols(idx)
            Exit Function
        End If
    End If
    anchor = 0
    anchorAt = 0
    gap = 1
    prev = 0
    For i = 1 To n
        If cols(i) > 0 Then
            If anchor = 0 Then
                anchor = cols(i)
                anchorAt = i
            ElseIf prev > 0 Then
                gap = cols(i) - prev
                If gap < 1 Then gap = 1
                Exit For
            End If
            prev = cols(i)
        End If
    Next i
    If anchor = 0 Then Exit Function
    If idx >= 1 Then
        外推列 = anchor + (idx - anchorAt) * gap
    Else
        外推列 = anchor + (n + anchorAt - idx) * gap
    End If
    If 外推列 < 1 Then 外推列 = 1
    If 外推列 > 16384 Then 外推列 = 16384
End Function

Private Function 良率或1(ByVal ref As String) As String
    If Len(ref) = 0 Then
        良率或1 = "1"
    Else
        良率或1 = "IF(OR(" & ref & "=""""," & ref & "=""-""),1," & ref & ")"
    End If
End Function

Private Function 项目格(ByVal project As Worksheet, ByVal col As Long, ByVal rowNum As Long) As String
    If project Is Nothing Or col < 1 Or rowNum < 1 Then Exit Function
    项目格 = 引用表(project.Name) & "!" & 列字母(col) & CStr(rowNum)
End Function

Private Function 销售周公式(ByVal project As Worksheet, ByVal col As Long, ByVal salesP As Long, _
    ByVal salesHere As Boolean) As String
    Dim ref As String
    ref = 项目格(project, col, salesP)
    If Len(ref) = 0 Then
        销售周公式 = 排开("销", "0", "销")
        Exit Function
    End If
    If Not salesHere Then
        销售周公式 = 排开("销", 数或0(ref), "0")
        Exit Function
    End If
    销售周公式 = ref
End Function

' 项目表这一周是手填总量、分厂这一周还不是数：按光学比例拆开写数值。
' 分厂已经是数就留下。项目表已经是合计时，不再用合计去拆；分厂若还挂着旧公式，收成当前数值。
Private Function 写入分厂瓶颈值(ByVal cell As Range, ByVal project As Worksheet, _
    ByVal col As Long, ByVal bnP As Long, ByVal optRP As Long) As Boolean
    Dim qty As Double
    Dim ratio As Double
    Dim v As Variant
    If cell Is Nothing Or project Is Nothing Then Exit Function
    If cell.MergeCells Then
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then Exit Function
        Set cell = cell.MergeArea.Cells(1, 1)
    End If
    If 是手填数(cell) Then Exit Function
    If bnP > 0 And col > 0 Then
        If Not project.Cells(bnP, col).HasFormula Then
            If 是手填数(project.Cells(bnP, col)) Then
                qty = 比例数值(project, bnP, col)
                ratio = 0
                If optRP > 0 Then ratio = 比例数值(project, optRP, col)
                cell.Value = Round(qty * ratio, 0)
                写入分厂瓶颈值 = True
                Exit Function
            End If
        End If
    End If
    If Not cell.HasFormula Then Exit Function
    v = cell.Value2
    If IsError(v) Or IsEmpty(v) Or Not IsNumeric(v) Then
        cell.ClearContents
    Else
        cell.Value = CDbl(v)
    End If
    写入分厂瓶颈值 = True
End Function

Private Function 是手填数(ByVal cell As Range) As Boolean
    Dim v As Variant
    If cell Is Nothing Then Exit Function
    If cell.HasFormula Then Exit Function
    On Error Resume Next
    v = cell.Value2
    On Error GoTo 0
    If IsError(v) Or IsEmpty(v) Then Exit Function
    是手填数 = IsNumeric(v)
End Function

Private Function 光学多家(ByVal project As Worksheet, ByVal catCol As Long, ByVal srcRow As Long, _
    ByRef pCol() As Long, ByVal nWeek As Long) As Boolean
    Dim r As Long
    Dim i As Long
    Dim n As Long
    Dim text As String
    n = 0
    For r = srcRow To srcRow + 40
        text = 格子文字(project.Cells(r, catCol))
        If r > srcRow Then
            If 是销售起(text) Or 是停词(text) Then Exit For
        End If
        If InStr(1, text, "Optics") > 0 And InStr(1, text, "投产厂别") > 0 Then
            For i = 1 To nWeek
                If pCol(i) > 0 Then
                    If 格有数量(project.Cells(r, pCol(i))) Then
                        n = n + 1
                        Exit For
                    End If
                End If
            Next i
        End If
    Next r
    光学多家 = (n >= 2)
End Function

' 多家厂，并且源周上本厂光学有值、模块空或光比例小于模比例，再往前一周。
Private Function 源周加周(ByVal project As Worksheet, ByVal col As Long, ByVal optRow As Long, _
    ByVal modRow As Long, ByVal multi As Boolean) As Long
    Dim optics As Double
    Dim module As Double
    源周加周 = 0
    If Not multi Or col < 1 Or optRow < 1 Then Exit Function
    If Not 格有数量(project.Cells(optRow, col)) Then Exit Function
    optics = 比例数值(project, optRow, col)
    If optics <= 0 Then Exit Function
    If modRow < 1 Or Not 格有数量(project.Cells(modRow, col)) Then
        源周加周 = 1
        Exit Function
    End If
    module = 比例数值(project, modRow, col)
    If (Round(optics * 1000) / 10) < (Round(module * 1000) / 10) Then 源周加周 = 1
End Function

' 优先用指定周；那一周没填，就用有数的备选周。
Private Function 有数周列(ByVal project As Worksheet, ByVal rowNum As Long, ByVal preferCol As Long, _
    ByVal fallbackCol As Long) As Long
    有数周列 = fallbackCol
    If rowNum < 1 Then Exit Function
    If preferCol > 0 Then
        If 格有数量(project.Cells(rowNum, preferCol)) Then 有数周列 = preferCol
    End If
End Function

Private Function 周列距(ByRef cols() As Long, ByVal n As Long) As Long
    Dim i As Long
    Dim prev As Long
    周列距 = 1
    prev = 0
    For i = 1 To n
        If cols(i) > 0 Then
            If prev > 0 Then
                周列距 = cols(i) - prev
                If 周列距 < 1 Then 周列距 = 1
                Exit Function
            End If
            prev = cols(i)
        End If
    Next i
End Function

Private Function 首周列(ByRef cols() As Long, ByVal n As Long) As Long
    Dim i As Long
    For i = 1 To n
        If cols(i) > 0 Then
            首周列 = cols(i)
            Exit Function
        End If
    Next i
End Function

Private Function 周锚(ByVal project As Worksheet, ByVal rowNum As Long, ByRef cols() As Long, ByVal n As Long) As String
    Dim c As Long
    If project Is Nothing Or rowNum < 1 Then Exit Function
    c = 首周列(cols, n)
    If c < 1 Then Exit Function
    周锚 = 引用表(project.Name) & "!" & 列字母(c) & CStr(rowNum)
End Function

Private Function 周范围(ByVal project As Worksheet, ByVal rowNum As Long, ByRef cols() As Long, ByVal n As Long) As String
    Dim i As Long
    Dim first As Long
    Dim last As Long
    If project Is Nothing Or rowNum < 1 Or n < 1 Then Exit Function
    first = 0
    last = 0
    For i = 1 To n
        If cols(i) > 0 Then
            If first = 0 Then first = cols(i)
            last = cols(i)
        End If
    Next i
    If first < 1 Or last < first Then Exit Function
    周范围 = 引用表(project.Name) & "!" & 列字母(first) & CStr(rowNum) & ":" & 列字母(last) & CStr(rowNum)
End Function

Private Function 本表周锚(ByRef cols() As Long, ByVal n As Long, ByVal rowNum As Long) As String
    Dim c As Long
    If rowNum < 1 Then Exit Function
    c = 首周列(cols, n)
    If c < 1 Then Exit Function
    本表周锚 = 列字母(c) & CStr(rowNum)
End Function

' 这一行最后一个有数且不为 0 的格子。改那个格子，公式重算。
Private Function 末个数(ByVal area As String) As String
    If Len(area) = 0 Then
        末个数 = "0"
        Exit Function
    End If
    末个数 = "IFERROR(LOOKUP(2,1/(ISNUMBER(" & area & ")*(" & area & "<>0))," & area & "),0)"
End Function

' 范围内第一个有数的位置，从 1 开始。没有就 0。区域名在公式里只出现一次。
Private Function 首位(ByVal areaName As String) As String
    首位 = "IFERROR(MATCH(1,INDEX((ISNUMBER(" & areaName & "))*(" & areaName & "<>0),0),0),0)"
End Function

Private Function 周偏移(ByVal pos As String, ByVal gap As Long) As String
    If gap = 1 Then
        周偏移 = "(" & pos & ")-1"
    Else
        周偏移 = "((" & pos & ")-1)*" & CStr(gap)
    End If
End Function

' 越界按 0。格子只写一次。
' 不用 N()：文本数字会被收成 0。真数原样；空/"-" 按 0；其余非数直接 VALUE（非法报错，不 IFERROR 吞掉）。
Private Function 取数(ByVal anchor As String, ByVal pos As String, ByVal nWeek As Long, ByVal gap As Long) As String
    If Len(anchor) = 0 Or gap < 1 Then
        取数 = "0"
        Exit Function
    End If
    取数 = "IF(OR((" & pos & ")<1,(" & pos & ")>" & CStr(nWeek) & "),0,LET(格,OFFSET(" & _
        anchor & ",0," & 周偏移(pos, gap) & "),IF(ISNUMBER(格),格,IF(OR(格="""",格=""-""),0,VALUE(格)))))"
End Function

' 越界、空或横线按 1。写了 0 仍是 0。格子只写一次。
Private Function 取良(ByVal anchor As String, ByVal pos As String, ByVal nWeek As Long, ByVal gap As Long) As String
    If Len(anchor) = 0 Or gap < 1 Then
        取良 = "1"
        Exit Function
    End If
    取良 = "IF(OR((" & pos & ")<1,(" & pos & ")>" & CStr(nWeek) & "),1,LET(格,OFFSET(" & anchor & ",0," & 周偏移(pos, gap) & "),IF(ISNUMBER(格),格,1)))"
End Function

' 同取数：非法 VALUE 报错，不用 N()。
Private Function 按位取数(ByVal anchor As String, ByVal pos As String) As String
    If Len(anchor) = 0 Then
        按位取数 = "0"
        Exit Function
    End If
    按位取数 = "IF((" & pos & ")<1,0,LET(格,OFFSET(" & anchor & ",0,(" & pos & _
        ")-1),IF(ISNUMBER(格),格,IF(OR(格="""",格=""-""),0,VALUE(格)))))"
End Function

Private Function 投产周公式(ByVal project As Worksheet, ByVal target As Long, ByVal nWeek As Long, _
    ByRef pCol() As Long, ByVal salesP As Long, ByVal optYP As Long, ByVal modYP As Long, _
    ByVal optRP As Long, ByVal modRP As Long, ByVal optCP As Long, ByVal modCP As Long, _
    ByVal optMulti As Boolean) As String
    Dim gap As Long
    Dim salesArea As String
    Dim optAnchor As String
    Dim modAnchor As String
    Dim extra As String
    gap = 周列距(pCol, nWeek)
    salesArea = 周范围(project, salesP, pCol, nWeek)
    optAnchor = 周锚(project, optRP, pCol, nWeek)
    modAnchor = 周锚(project, modRP, pCol, nWeek)
    extra = "0"
    If optMulti And Len(salesArea) > 0 And Len(optAnchor) > 0 Then
        If Len(modAnchor) = 0 Then
            extra = "IF(光比>0,1,0)"
        Else
            extra = "IF(AND(光比>0,OR(模比=0,ROUND(光比*1000,0)/10<ROUND(模比*1000,0)/10)),1,0)"
        End If
        If Len(modAnchor) = 0 Then
            投产周公式 = 排开( _
                "本序", CStr(target), _
                "光周", "ABS(" & 末个数(周范围(project, optCP, pCol, nWeek)) & ")", _
                "模周", "ABS(" & 末个数(周范围(project, modCP, pCol, nWeek)) & ")", _
                "销区", salesArea, _
                "销位", 首位("销区"), _
                "光比", 按位取数(optAnchor, "销位"), _
                "加周", extra, _
                "源序", "本序+光周+模周+加周", _
                "销", 取数(周锚(project, salesP, pCol, nWeek), "源序", nWeek, gap), _
                "光良", 取良(周锚(project, optYP, pCol, nWeek), "本序", nWeek, gap), _
                "模良", 取良(周锚(project, modYP, pCol, nWeek), "源序-模周", nWeek, gap), _
                "光比例", 取数(optAnchor, "源序", nWeek, gap), _
                "ROUND(销/(光良*模良)*光比例,0)")
            Exit Function
        End If
        投产周公式 = 排开( _
            "本序", CStr(target), _
            "光周", "ABS(" & 末个数(周范围(project, optCP, pCol, nWeek)) & ")", _
            "模周", "ABS(" & 末个数(周范围(project, modCP, pCol, nWeek)) & ")", _
            "销区", salesArea, _
            "销位", 首位("销区"), _
            "光比", 按位取数(optAnchor, "销位"), _
            "模比", 按位取数(modAnchor, "销位"), _
            "加周", extra, _
            "源序", "本序+光周+模周+加周", _
            "销", 取数(周锚(project, salesP, pCol, nWeek), "源序", nWeek, gap), _
            "光良", 取良(周锚(project, optYP, pCol, nWeek), "本序", nWeek, gap), _
            "模良", 取良(周锚(project, modYP, pCol, nWeek), "源序-模周", nWeek, gap), _
            "光比例", 取数(optAnchor, "源序", nWeek, gap), _
            "ROUND(销/(光良*模良)*光比例,0)")
        Exit Function
    End If
    投产周公式 = 排开( _
        "本序", CStr(target), _
        "光周", "ABS(" & 末个数(周范围(project, optCP, pCol, nWeek)) & ")", _
        "模周", "ABS(" & 末个数(周范围(project, modCP, pCol, nWeek)) & ")", _
        "加周", "0", _
        "源序", "本序+光周+模周+加周", _
        "销", 取数(周锚(project, salesP, pCol, nWeek), "源序", nWeek, gap), _
        "光良", 取良(周锚(project, optYP, pCol, nWeek), "本序", nWeek, gap), _
        "模良", 取良(周锚(project, modYP, pCol, nWeek), "源序-模周", nWeek, gap), _
        "光比例", 取数(optAnchor, "源序", nWeek, gap), _
        "ROUND(销/(光良*模良)*光比例,0)")
End Function

Private Function 投入一笔式(ByVal qty As String, ByVal yld As String, ByVal optRatio As String, _
    ByVal modRatio As String, ByVal excess As Boolean) As String
    Dim mid As String
    Dim factor As String
    mid = 排开("数量", qty, "良率", yld, "ROUND(数量*良率,0)")
    If excess Then
        factor = "MAX(0," & modRatio & "-" & optRatio & ")"
    Else
        factor = "MIN(" & optRatio & "," & modRatio & ")"
    End If
    投入一笔式 = 排开("半成品", mid, "比例", factor, "半成品*比例")
End Function

Private Function 模块投入周公式(ByVal project As Worksheet, ByVal target As Long, ByVal nWeek As Long, _
    ByRef pCol() As Long, ByVal bnP As Long, ByVal optYP As Long, _
    ByVal optRP As Long, ByVal modRP As Long, ByVal optCP As Long) As String
    Dim gap As Long
    Dim bnA As String
    Dim yA As String
    Dim optA As String
    Dim modA As String
    gap = 周列距(pCol, nWeek)
    bnA = 周锚(project, bnP, pCol, nWeek)
    yA = 周锚(project, optYP, pCol, nWeek)
    optA = 周锚(project, optRP, pCol, nWeek)
    modA = 周锚(project, modRP, pCol, nWeek)
    模块投入周公式 = 排开( _
        "本序", CStr(target), _
        "光周", "ABS(" & 末个数(周范围(project, optCP, pCol, nWeek)) & ")", _
        "源序", "本序-光周", _
        "跨序", "源序-1", _
        "前数", 取数(bnA, "源序", nWeek, gap), _
        "前良", 取良(yA, "源序", nWeek, gap), _
        "后数", 取数(bnA, "跨序", nWeek, gap), _
        "后良", 取良(yA, "跨序", nWeek, gap), _
        "光比", 取数(optA, "本序", nWeek, gap), _
        "模比", 取数(modA, "本序", nWeek, gap), _
        "上一笔", "ROUND(前数*前良,0)*MIN(光比,模比)", _
        "这一笔", "ROUND(后数*后良,0)*MAX(0,模比-光比)", _
        "上一笔+这一笔")
End Function

Private Function 模块产出周公式(ByVal project As Worksheet, ByVal target As Long, _
    ByVal nWeek As Long, ByRef weekCol() As Long, ByRef pCol() As Long, _
    ByVal inR As Long, ByVal modYP As Long, ByVal modCP As Long) As String
    模块产出周公式 = 排开( _
        "本序", CStr(target), _
        "模周", "ABS(" & 末个数(周范围(project, modCP, pCol, nWeek)) & ")", _
        "源序", "本序-模周", _
        "数量", 取数(本表周锚(weekCol, nWeek, inR), "源序", nWeek, 周列距(weekCol, nWeek)), _
        "良率", 取良(周锚(project, modYP, pCol, nWeek), "源序", nWeek, 周列距(pCol, nWeek)), _
        "ROUND(数量*良率,0)")
End Function

Private Function 比例或0(ByVal project As Worksheet, ByVal col As Long, ByVal rowNum As Long) As String
    Dim ref As String
    比例或0 = "0"
    ref = 项目格(project, col, rowNum)
    If Len(ref) = 0 Then Exit Function
    比例或0 = 数或0(ref)
End Function

Private Function 接上一笔(ByVal parts As String, ByVal one As String) As String
    If Len(parts) = 0 Then
        接上一笔 = one
    ElseIf Len(one) = 0 Then
        接上一笔 = parts
    Else
        接上一笔 = 排开("上一笔", parts, "这一笔", one, "上一笔+这一笔")
    End If
End Function

' 和后端一样，用 LET 把每个量单独放一行。
Private Function 排开(ParamArray parts() As Variant) As String
    Dim i As Long
    Dim s As String
    Dim name As String
    Dim val As String
    Dim last As String
    If UBound(parts) < LBound(parts) Then Exit Function
    If UBound(parts) = LBound(parts) Then
        排开 = CStr(parts(LBound(parts)))
        Exit Function
    End If
    If ((UBound(parts) - LBound(parts)) Mod 2) <> 0 Then
        排开 = CStr(parts(UBound(parts)))
        Exit Function
    End If
    s = "LET(" & vbLf
    i = LBound(parts)
    Do While i < UBound(parts)
        name = CStr(parts(i))
        val = Trim$(CStr(parts(i + 1)))
        If InStr(val, vbLf) > 0 Then
            s = s & "  " & name & "," & vbLf & 缩进(val, "    ") & "," & vbLf
        Else
            s = s & "  " & name & ", " & val & "," & vbLf
        End If
        i = i + 2
    Loop
    last = Trim$(CStr(parts(UBound(parts))))
    If InStr(last, vbLf) > 0 Then
        s = s & 缩进(last, "  ") & vbLf & ")"
    Else
        s = s & "  " & last & vbLf & ")"
    End If
    排开 = s
End Function

Private Function 缩进(ByVal text As String, ByVal pad As String) As String
    Dim bits() As String
    Dim i As Long
    Dim s As String
    bits = Split(text, vbLf)
    For i = LBound(bits) To UBound(bits)
        If i > LBound(bits) Then s = s & vbLf
        s = s & pad & bits(i)
    Next i
    缩进 = s
End Function

Private Function 写差异公式(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim span As Long
    Dim r As Long
    Dim r2 As Long
    Dim i As Long
    Dim c As Long
    Dim label As String
    Dim minu As String
    Dim subn As String
    Dim minuRow As Long
    Dim subRow As Long
    Dim n As Long
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    span = 套跨度(ws)
    If span < 1 Or lastRow <= headerRow Then Exit Function
    r = headerRow + 1
    If 配置数据起 > r Then r = 配置数据起
    Do While r <= lastRow
        label = 格子文字(ws.Cells(r, catCol))
        If 是停词(label) Then Exit Do
        If 是销售起(label) Then
            r2 = r + span - 1
            If r2 > lastRow Then r2 = lastRow
            If 只写起始行 > 0 And r < 只写起始行 Then GoTo NextDiffSuite
            For i = r To r2
                label = 格子文字(ws.Cells(i, catCol))
                minu = 差异被减(label)
                subn = 差异减数(label)
                If Len(minu) = 0 Or Len(subn) = 0 Then GoTo NextDiff
                minuRow = 区内类别行(ws, r, r2, catCol, minu)
                subRow = 区内类别行(ws, r, r2, catCol, subn)
                If minuRow < 1 Or subRow < 1 Then GoTo NextDiff
                For c = catCol + 1 To lastCol
                    If 是月列(ws, headerRow, c) Or 是周列(ws, headerRow, c) Then
                        ws.Cells(i, c).Formula = "=" & 列字母(c) & minuRow & "-" & 列字母(c) & subRow
                        n = n + 1
                    End If
                Next c
NextDiff:
            Next i
NextDiffSuite:
            r = r2 + 1
        Else
            r = r + 1
        End If
    Loop
    写差异公式 = n
End Function

' 数据区月格和应有公式不一致才写回。对的不动。PMC 交给后面收成数值。
Private Function 只改不对的分厂月格(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim dataFirst As Long
    Dim stopRow As Long
    Dim r As Long
    Dim c As Long
    Dim n As Long
    Dim text As String
    Dim weeks As String
    Dim expected As String
    Dim actual As String
    Dim cats As Variant
    Dim cell As Range
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol < 1 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    dataFirst = headerRow + 1
    If 配置数据起 > dataFirst Then dataFirst = 配置数据起
    If dataFirst > lastRow Then Exit Function
    cats = 读列(ws, catCol, dataFirst, lastRow)
    stopRow = lastRow
    For r = dataFirst To lastRow
        If 是停词(列项(cats, r - dataFirst + 1)) Then
            stopRow = r - 1
            Exit For
        End If
    Next r
    If stopRow < dataFirst Then Exit Function
    For c = 1 To lastCol
        If Not 是月列(ws, headerRow, c) Then GoTo NextFixCol
        weeks = 本月周列(ws, headerRow, lastCol, 表头文本(ws, headerRow, c))
        For r = dataFirst To stopRow
            text = 列项(cats, r - dataFirst + 1)
            If text = "" Or text = PMC名 Then GoTo NextFixRow
            expected = 分厂月格应有公式(ws, headerRow, catCol, c, r, text, weeks)
            If Len(expected) = 0 Then GoTo NextFixRow
            Set cell = ws.Cells(r, c)
            actual = ""
            If cell.HasFormula Then actual = 规整公式(CStr(cell.Formula))
            If actual = 规整公式(expected) Then GoTo NextFixRow
            cell.Formula = expected
            n = n + 1
NextFixRow:
        Next r
NextFixCol:
    Next c
    只改不对的分厂月格 = n
End Function

Private Function 分厂PMC月格改数值(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim c As Long
    Dim n As Long
    Dim text As String
    Dim dataFirst As Long
    If Len(PMC名) = 0 Then Exit Function
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    dataFirst = headerRow + 1
    If 配置数据起 > dataFirst Then dataFirst = 配置数据起
    If lastRow < dataFirst Then Exit Function
    For r = dataFirst To lastRow
        text = 合并格文字(ws.Cells(r, catCol))
        If 是停词(text) And r > headerRow Then Exit For
        If text <> PMC名 Then GoTo NextPmcRow
        For c = 1 To lastCol
            If 是月列(ws, headerRow, c) Or 是周列(ws, headerRow, c) Or 是Total列(ws, headerRow, c) Then
                If 公式收成数值或空(ws.Cells(r, c)) Then n = n + 1
            End If
        Next c
NextPmcRow:
    Next r
    分厂PMC月格改数值 = n
End Function

Private Function 公式收成数值或空(ByVal cell As Range) As Boolean
    Dim v As Variant
    On Error Resume Next
    If Not cell.HasFormula Then Exit Function
    v = cell.Value
    If Err.Number <> 0 Or IsError(v) Or IsEmpty(v) Then
        Err.Clear
        cell.ClearContents
        公式收成数值或空 = True
        Exit Function
    End If
    If VarType(v) = vbString Then
        If Len(Trim$(CStr(v))) = 0 Then
            cell.ClearContents
            公式收成数值或空 = True
            Exit Function
        End If
    End If
    cell.Value = v
    If Err.Number <> 0 Then
        Err.Clear
        cell.ClearContents
    End If
    公式收成数值或空 = True
End Function

Private Function 写Total公式(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim c As Long
    Dim totalCol As Long
    Dim firstMonth As Long
    Dim lastMonth As Long
    Dim monthCount As Long
    Dim n As Long
    Dim body As String
    Dim parts As String
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    totalCol = 0
    firstMonth = 0
    lastMonth = 0
    monthCount = 0
    For c = catCol + 1 To lastCol
        If 是Total列(ws, headerRow, c) And totalCol = 0 Then totalCol = c
        If 是月列(ws, headerRow, c) Then
            monthCount = monthCount + 1
            If firstMonth = 0 Then firstMonth = c
            lastMonth = c
        End If
    Next c
    If totalCol = 0 Or firstMonth = 0 Then Exit Function
    r = headerRow + 1
    If 配置数据起 > r Then r = 配置数据起
    Do While r <= lastRow
        If 是停词(格子文字(ws.Cells(r, catCol))) Then Exit Do
        If 只写起始行 > 0 And r < 只写起始行 Then GoTo NextTotalRow
        If Len(PMC名) > 0 And 配置数据起 > headerRow And r >= 配置数据起 Then
            If 格子文字(ws.Cells(r, catCol)) = PMC名 Then GoTo NextTotalRow
        End If
        If Len(格子文字(ws.Cells(r, catCol))) > 0 Then
            If lastMonth - firstMonth + 1 = monthCount Then
                body = "SUM(" & 列字母(firstMonth) & r & ":" & 列字母(lastMonth) & r & ")"
            Else
                parts = ""
                For c = firstMonth To lastMonth
                    If 是月列(ws, headerRow, c) Then
                        If Len(parts) > 0 Then parts = parts & ","
                        parts = parts & 列字母(c) & r
                    End If
                Next c
                body = "SUM(" & parts & ")"
            End If
            ws.Cells(r, totalCol).Formula = "=" & body
            n = n + 1
        End If
NextTotalRow:
        r = r + 1
    Loop
    写Total公式 = n
End Function

Private Function 写入一段月公式(ByVal ws As Worksheet, ByVal col As Long, ByVal r1 As Long, _
    ByVal r2 As Long, ByVal weeks As String) As Long
    Dim n As Long
    Dim i As Long
    Dim bodies() As String
    If r2 < r1 Then Exit Function
    n = r2 - r1 + 1
    ReDim bodies(1 To n)
    For i = 1 To n
        bodies(i) = "SUM(" & Replace$(weeks, "ROW", CStr(r1 + i - 1)) & ")"
    Next i
    写入一列公式 ws, col, r1, bodies
    写入一段月公式 = n
End Function

Private Sub 写入一列公式(ByVal ws As Worksheet, ByVal col As Long, ByVal r1 As Long, ByRef bodies() As String)
    Dim arr() As Variant
    Dim i As Long
    Dim n As Long
    n = UBound(bodies)
    ReDim arr(1 To n, 1 To 1)
    For i = 1 To n
        arr(i, 1) = "=" & bodies(i)
    Next i
    On Error Resume Next
    ws.Range(ws.Cells(r1, col), ws.Cells(r1 + n - 1, col)).Formula = arr
    If Err.Number <> 0 Then
        Err.Clear
        For i = 1 To n
            写入公式 ws.Cells(r1 + i - 1, col), bodies(i), False
        Next i
    End If
End Sub

Private Function 本月周列(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal lastCol As Long, ByVal monthKey As String) As String
    Dim c As Long
    Dim firstCol As Long
    Dim prevCol As Long
    Dim parts As String
    Dim contiguous As Boolean
    Dim pack As Object
    Dim cacheKey As String
    Dim result As String
    Set pack = 表包(ws)
    cacheKey = "M|" & monthKey
    If pack.Exists(cacheKey) Then
        本月周列 = CStr(pack(cacheKey))
        Exit Function
    End If
    firstCol = 0
    prevCol = 0
    contiguous = True
    For c = 1 To lastCol
        If 是周列(ws, headerRow, c) Then
            If 周所属月(表头文本(ws, headerRow, c)) = monthKey Then
                If firstCol = 0 Then
                    firstCol = c
                ElseIf c <> prevCol + 1 Then
                    contiguous = False
                End If
                If Len(parts) > 0 Then parts = parts & ","
                parts = parts & 列字母(c) & "ROW"
                prevCol = c
            End If
        End If
    Next c
    If firstCol > 0 Then
        If contiguous Then
            result = 列字母(firstCol) & "ROW:" & 列字母(prevCol) & "ROW"
        Else
            result = parts
        End If
    End If
    记入 pack, cacheKey, result
    本月周列 = result
End Function

Private Function 周所属月(ByVal text As String) As String
    Dim bits() As String
    Dim yy As Long
    Dim mm As Long
    If InStr(text, "/") = 0 Then Exit Function
    bits = Split(text, "/")
    If UBound(bits) < 2 Then Exit Function
    If Not IsNumeric(bits(0)) Or Not IsNumeric(bits(1)) Then Exit Function
    yy = CLng(bits(0))
    mm = CLng(bits(1))
    If yy < 100 Then yy = 2000 + yy
    周所属月 = Format$(yy, "0000") & "-" & Format$(mm, "00")
End Function

' 项目表上指向已删除表的公式。合计里只去掉含 #REF! 的项，一项不剩就清空。其它含 #REF! 的公式整格清空。
Private Function 处理项目废弃公式() As Long
    Dim ws As Worksheet
    Dim area As Range
    Dim one As Range
    Dim block As Variant
    Dim cell As Range
    Dim r As Long
    Dim c As Long
    Dim n As Long
    Dim formula As String
    Set ws = 找到项目表()
    If ws Is Nothing Then Exit Function
    On Error Resume Next
    Set area = ws.UsedRange.SpecialCells(xlCellTypeFormulas)
    On Error GoTo 0
    If area Is Nothing Then Exit Function
    For Each one In area.Areas
        On Error GoTo NextDead
        If one.Cells.CountLarge = 1 Then
            If 处理一个废弃公式(one) Then n = n + 1
        Else
            block = one.Formula
            For r = 1 To UBound(block, 1)
                For c = 1 To UBound(block, 2)
                    formula = ""
                    If Not IsEmpty(block(r, c)) Then formula = CStr(block(r, c))
                    If InStr(1, formula, "#REF!", vbTextCompare) > 0 Then
                        Set cell = one.Cells(r, c)
                        If 处理一个废弃公式(cell) Then n = n + 1
                    End If
                Next c
            Next r
        End If
NextDead:
        Err.Clear
    Next one
    处理项目废弃公式 = n
End Function

Private Function 处理一个废弃公式(ByVal cell As Range) As Boolean
    Dim formula As String
    Dim cleaned As String
    If cell Is Nothing Then Exit Function
    If cell.MergeCells Then
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then Exit Function
        Set cell = cell.MergeArea.Cells(1, 1)
    End If
    If Not cell.HasFormula Then Exit Function
    formula = CStr(cell.Formula)
    If InStr(1, formula, "#REF!", vbTextCompare) = 0 Then Exit Function
    cleaned = 去掉合计里的废弃项(formula)
    If Len(cleaned) = 0 Then
        cell.ClearContents
    Else
        cell.Formula = cleaned
    End If
    If cell.Interior.Pattern = xlSolid Then
        If cell.Interior.Color = RGB(255, 0, 0) Or cell.Interior.Color = RGB(255, 255, 153) Then
            cell.Interior.Pattern = xlNone
        End If
    End If
    处理一个废弃公式 = True
End Function

' SUM(IFERROR(...),...) 里丢掉含 #REF! 的项。还剩有效引用就返回新公式，否则返回空。不是这种合计也返回空。
Private Function 去掉合计里的废弃项(ByVal formula As String) As String
    Dim body As String
    Dim inner As String
    Dim args() As String
    Dim i As Long
    Dim n As Long
    Dim piece As String
    Dim kept As String
    body = Trim$(formula)
    If Left$(body, 1) = "=" Then body = Trim$(Mid$(body, 2))
    If Left$(body, 1) = "@" Then body = Trim$(Mid$(body, 2))
    If UCase$(Left$(body, 4)) <> "SUM(" Or Right$(body, 1) <> ")" Then Exit Function
    inner = Mid$(body, 5, Len(body) - 5)
    n = 顶层切开(inner, args)
    For i = 1 To n
        piece = Trim$(args(i))
        If Len(piece) > 0 And InStr(1, piece, "#REF!", vbTextCompare) = 0 Then
            If Len(kept) > 0 Then kept = kept & ","
            kept = kept & piece
        End If
    Next i
    If Len(kept) = 0 Then Exit Function
    去掉合计里的废弃项 = "=SUM(" & kept & ")"
End Function

Private Function 顶层切开(ByVal text As String, ByRef args() As String) As Long
    Dim i As Long
    Dim depth As Long
    Dim ch As String
    Dim startAt As Long
    Dim n As Long
    ReDim args(1 To 1)
    startAt = 1
    n = 0
    depth = 0
    For i = 1 To Len(text)
        ch = Mid$(text, i, 1)
        If ch = "(" Then
            depth = depth + 1
        ElseIf ch = ")" Then
            If depth > 0 Then depth = depth - 1
        ElseIf ch = "," And depth = 0 Then
            n = n + 1
            ReDim Preserve args(1 To n)
            args(n) = Mid$(text, startAt, i - startAt)
            startAt = i + 1
        End If
    Next i
    n = n + 1
    ReDim Preserve args(1 To n)
    args(n) = Mid$(text, startAt)
    顶层切开 = n
End Function

' 「十一修复瓶颈公式」专用。算法与第一版相同（等同刷新项目瓶颈合计），但独立过程、不调用它。
' 不跑「宏是最新」：正式环境版本不一致时会联网换整份宏且无超时，看起来像卡死。
' 不写分厂、集团汇总、其它业务行；不改格式/保护/删行。
Public Sub 修复项目瓶颈物料实现(Optional ByVal 占位 As Byte)
    Dim n As Long
    Dim oldCalc As XlCalculation
    Dim project As Worksheet

    If Not 读取配置(True) Then Exit Sub
    准备快查
    Set project = 找到项目表()
    If project Is Nothing Then
        弹出 "没有项目表。", vbExclamation, "修复瓶颈公式"
        Exit Sub
    End If
    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.Calculation = xlCalculationManual
    亮状态栏 "修复瓶颈公式：正在写公式"
    n = 修复写项目瓶颈合计(本工作簿)
    Application.StatusBar = False
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    If n = 0 Then
        弹出 "没有改写任何格子。" & vbCrLf & _
            "请确认项目表有「瓶颈物料」行，且分厂表有同项目的「瓶颈投产-物料」。", _
            vbInformation, "修复瓶颈公式"
    Else
        弹出 "已重写 " & n & " 个「瓶颈物料」周/月格。" & vbCrLf & _
            "公式按各分厂当前表头同名列 SUM「瓶颈投产-物料」。" & vbCrLf & _
            "其它表、其它行都没有改。", _
            vbInformation, "修复瓶颈公式"
    End If
    Exit Sub
Clean:
    Application.StatusBar = False
    还原计算方式 oldCalc
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    弹出 "修复瓶颈公式失败：" & Err.Description, vbExclamation, "修复瓶颈公式"
End Sub

' 独立副本：与「刷新项目瓶颈合计」同算法（表头找到缓存 + 按需厂别行索引），互不调用。
Private Function 修复写项目瓶颈合计(ByVal wb As Workbook) As Long
    Dim ws As Worksheet
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim c As Long
    Dim text As String
    Dim n As Long
    Dim formula As String
    Dim bnName As String
    Dim suiteRow As Long
    Dim key As String
    Dim occ As Long
    Dim latest As Object
    If wb Is Nothing Then Exit Function
    Set ws = 工作簿里的项目表(wb)
    If ws Is Nothing Then Exit Function
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    bnName = 项目瓶颈名
    If Len(bnName) = 0 Then bnName = "瓶颈物料"
    Set latest = 修复各厂最新表(wb)
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    For r = headerRow + 1 To lastRow
        text = 格子文字(ws.Cells(r, catCol))
        If text <> bnName Then GoTo NextFixBnRow
        suiteRow = 修复向上销售预测(ws, r, catCol)
        If suiteRow <= 0 Then GoTo NextFixBnRow
        key = 套键(ws, suiteRow)
        occ = 本行次数(ws, headerRow, catCol, suiteRow, key)
        For c = 1 To lastCol
            If Not 是周列(ws, headerRow, c) And Not 是月列(ws, headerRow, c) Then GoTo NextFixBnCol
            formula = 修复套物料格合计(wb, latest, key, occ, 表头文本(ws, headerRow, c))
            If Len(formula) > 0 Then
                写入公式 ws.Cells(r, c), formula, False
                n = n + 1
            End If
NextFixBnCol:
        Next c
NextFixBnRow:
    Next r
    修复写项目瓶颈合计 = n
End Function

Private Function 修复套物料格合计(ByVal wb As Workbook, ByVal latest As Object, _
    ByVal key As String, ByVal occ As Long, ByVal headerText As String) As String
    Dim plant As Worksheet
    Dim plantRow As Long
    Dim plantCol As Long
    Dim parts As String
    Dim ref As String
    Dim label As String
    Dim base As Variant
    If wb Is Nothing Or latest Is Nothing Or Len(headerText) = 0 Then Exit Function
    label = 分厂瓶颈名
    If Len(label) = 0 Then label = "瓶颈投产-物料"
    For Each base In latest.Keys
        Set plant = Nothing
        On Error Resume Next
        Set plant = wb.Worksheets(CStr(latest(base)))
        On Error GoTo 0
        If Not plant Is Nothing Then
            plantRow = 厂别套中的行(plant, key, occ, label)
            plantCol = 修复厂表头列(plant, headerText)
            If plantRow > 0 And plantCol > 0 Then
                ref = "IFERROR(" & 引用表(plant.Name) & "!" & 列字母(plantCol) & CStr(plantRow) & ",0)"
                If Len(parts) > 0 Then parts = parts & ","
                parts = parts & ref
            End If
        End If
    Next base
    If Len(parts) = 0 Then Exit Function
    修复套物料格合计 = "SUM(" & parts & ")"
End Function

Private Function 修复各厂最新表(ByVal wb As Workbook) As Object
    Dim dict As Object
    Dim rank As Object
    Dim plant As Worksheet
    Dim base As String
    Dim n As Long
    Set dict = CreateObject("Scripting.Dictionary")
    Set rank = CreateObject("Scripting.Dictionary")
    Set 修复各厂最新表 = dict
    If wb Is Nothing Then Exit Function
    For Each plant In wb.Worksheets
        If 是分厂表(plant) Then
            base = 厂别本名(plant.Name)
            n = 厂表序号(plant.Name)
            If Len(base) > 0 Then
                If Not dict.Exists(base) Or n > CLng(rank(base)) Then
                    If dict.Exists(base) Then
                        dict(base) = plant.Name
                        rank(base) = n
                    Else
                        记入 dict, base, plant.Name
                        记入 rank, base, n
                    End If
                End If
            End If
        End If
    Next plant
End Function

Private Function 修复向上销售预测(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long) As Long
    Dim r As Long
    For r = rowNum To 1 Step -1
        If 是销售起(格子文字(ws.Cells(r, catCol))) Then
            修复向上销售预测 = r
            Exit Function
        End If
    Next r
End Function

' 与「表头找到」同逻辑（含表包缓存），独立过程名，避免和生成产销共用过程名纠缠。
Private Function 修复厂表头列(ByVal ws As Worksheet, ByVal title As String) As Long
    Dim headerRow As Long
    Dim c As Long
    Dim lastCol As Long
    Dim pack As Object
    Dim cacheKey As String
    headerRow = 找到表头(ws)
    If headerRow <= 0 Then Exit Function
    Set pack = 表包(ws)
    cacheKey = "FixC|" & title
    If pack.Exists(cacheKey) Then
        修复厂表头列 = CLng(pack(cacheKey))
        Exit Function
    End If
    lastCol = 表头列数(ws)
    If lastCol < 1 Then lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastCol
        If 表头文本(ws, headerRow, c) = title Then
            记入 pack, cacheKey, c
            修复厂表头列 = c
            Exit Function
        End If
    Next c
    记入 pack, cacheKey, 0
End Function

Private Function 刷新项目瓶颈合计(ByVal wb As Workbook) As Long
    Dim ws As Worksheet
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim c As Long
    Dim text As String
    Dim n As Long
    Dim formula As String
    Dim bnName As String
    Dim suiteRow As Long
    Dim key As String
    Dim occ As Long
    If wb Is Nothing Then Exit Function
    准备快查
    Set ws = 工作簿里的项目表(wb)
    If ws Is Nothing Then Exit Function
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    bnName = 项目瓶颈名
    If Len(bnName) = 0 Then bnName = "瓶颈物料"
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    For r = headerRow + 1 To lastRow
        text = 格子文字(ws.Cells(r, catCol))
        If text <> bnName Then GoTo NextBnRow
        suiteRow = 向上销售预测(ws, r, catCol)
        If suiteRow <= 0 Then GoTo NextBnRow
        key = 套键(ws, suiteRow)
        occ = 本行次数(ws, headerRow, catCol, suiteRow, key)
        For c = 1 To lastCol
            If Not 是周列(ws, headerRow, c) And Not 是月列(ws, headerRow, c) Then GoTo NextBnCol
            formula = 已定套的物料格合计(wb, key, occ, 表头文本(ws, headerRow, c))
            If Len(formula) > 0 Then
                写入公式 ws.Cells(r, c), formula, False
                n = n + 1
            End If
NextBnCol:
        Next c
NextBnRow:
    Next r
    刷新项目瓶颈合计 = n
End Function

Private Function 已定套的物料格合计(ByVal wb As Workbook, ByVal key As String, ByVal occ As Long, _
    ByVal headerText As String) As String
    Dim plant As Worksheet
    Dim plantRow As Long
    Dim plantCol As Long
    Dim parts As String
    Dim ref As String
    Dim label As String
    Dim latest As Object
    Dim base As Variant
    If wb Is Nothing Or Len(headerText) = 0 Then Exit Function
    label = 分厂瓶颈名
    If Len(label) = 0 Then label = "瓶颈投产-物料"
    Set latest = 各厂最新表(wb)
    For Each base In latest.Keys
        Set plant = Nothing
        On Error Resume Next
        Set plant = wb.Worksheets(CStr(latest(base)))
        On Error GoTo 0
        If Not plant Is Nothing Then
            plantRow = 厂别套中的行(plant, key, occ, label)
            plantCol = 表头找到(plant, headerText)
            If plantRow > 0 And plantCol > 0 Then
                ref = "IFERROR(" & 引用表(plant.Name) & "!" & 列字母(plantCol) & CStr(plantRow) & ",0)"
                If Len(parts) > 0 Then parts = parts & ","
                parts = parts & ref
            End If
        End If
    Next base
    If Len(parts) = 0 Then Exit Function
    已定套的物料格合计 = "SUM(" & parts & ")"
End Function

' 每个厂跟原名那张。1000 和 1000_旧 同时在时，合计只跟 1000。
Private Function 各厂最新表(ByVal wb As Workbook) As Object
    Dim dict As Object
    Dim rank As Object
    Dim plant As Worksheet
    Dim base As String
    Dim n As Long
    Set dict = CreateObject("Scripting.Dictionary")
    Set rank = CreateObject("Scripting.Dictionary")
    Set 各厂最新表 = dict
    If wb Is Nothing Then Exit Function
    For Each plant In wb.Worksheets
        If 是分厂表(plant) Then
            base = 厂别本名(plant.Name)
            n = 厂表序号(plant.Name)
            If Len(base) > 0 Then
                If Not dict.Exists(base) Or n > CLng(rank(base)) Then
                    If dict.Exists(base) Then
                        dict(base) = plant.Name
                        rank(base) = n
                    Else
                        记入 dict, base, plant.Name
                        记入 rank, base, n
                    End If
                End If
            End If
        End If
    Next plant
End Function

Private Function 向上销售预测(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal catCol As Long) As Long
    Dim r As Long
    For r = rowNum To 1 Step -1
        If 是销售起(格子文字(ws.Cells(r, catCol))) Then
            向上销售预测 = r
            Exit Function
        End If
    Next r
End Function

Private Function 表头找到(ByVal ws As Worksheet, ByVal title As String) As Long
    Dim headerRow As Long
    Dim c As Long
    Dim lastCol As Long
    Dim pack As Object
    Dim cacheKey As String
    headerRow = 找到表头(ws)
    If headerRow <= 0 Then Exit Function
    Set pack = 表包(ws)
    cacheKey = "C|" & title
    If pack.Exists(cacheKey) Then
        表头找到 = CLng(pack(cacheKey))
        Exit Function
    End If
    lastCol = 表头列数(ws)
    If lastCol < 1 Then lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastCol
        If 表头文本(ws, headerRow, c) = title Then
            记入 pack, cacheKey, c
            表头找到 = c
            Exit Function
        End If
    Next c
    记入 pack, cacheKey, 0
End Function

Private Function 分厂手填收成数值(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim stopRow As Long
    Dim r As Long
    Dim c As Long
    Dim text As String
    Dim n As Long
    Dim cats As Variant
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    lastRow = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    If lastRow <= headerRow Then Exit Function
    cats = 读列(ws, catCol, headerRow + 1, lastRow)
    stopRow = lastRow
    For r = headerRow + 1 To lastRow
        If 是停词(列项(cats, r - headerRow)) Then
            stopRow = r - 1
            Exit For
        End If
    Next r
    For c = 1 To lastCol
        If 是周列(ws, headerRow, c) Then
            n = n + 收成列上的公式(ws, headerRow + 1, stopRow, c)
        End If
    Next c
    If Len(PMC名) > 0 And stopRow >= headerRow + 1 Then
        For r = headerRow + 1 To stopRow
            text = 列项(cats, r - headerRow)
            If text = PMC名 Then
                For c = 1 To lastCol
                    If 是月列(ws, headerRow, c) Then
                        If 收成数值(ws.Cells(r, c)) Then n = n + 1
                    End If
                Next c
            End If
        Next r
    End If
    分厂手填收成数值 = n
End Function

Private Function 收成列上的公式(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal col As Long) As Long
    Dim rng As Range
    Dim fmls As Range
    Dim cell As Range
    If r2 < r1 Or col < 1 Then Exit Function
    If r1 = r2 Then
        If 收成数值(ws.Cells(r1, col)) Then 收成列上的公式 = 1
        Exit Function
    End If
    Set rng = ws.Range(ws.Cells(r1, col), ws.Cells(r2, col))
    On Error Resume Next
    Set fmls = rng.SpecialCells(xlCellTypeFormulas, xlNumbers + xlTextValues + xlLogical)
    If Err.Number <> 0 Or fmls Is Nothing Then
        Err.Clear
        Exit Function
    End If
    Err.Clear
    fmls.Value = fmls.Value
    If Err.Number <> 0 Then
        Err.Clear
        On Error GoTo 0
        For Each cell In rng.Cells
            If 收成数值(cell) Then 收成列上的公式 = 收成列上的公式 + 1
        Next cell
        Exit Function
    End If
    收成列上的公式 = fmls.Count
End Function

Private Function 收成数值(ByVal cell As Range) As Boolean
    Dim v As Variant
    On Error Resume Next
    If Not cell.HasFormula Then Exit Function
    v = cell.Value
    If IsError(v) Then Exit Function
    cell.Value = v
    If Err.Number <> 0 Then
        Err.Clear
        Exit Function
    End If
    收成数值 = True
End Function

Private Function 要校验公式数值(ByVal ws As Worksheet) As Boolean
    Dim name As String
    If 是五百零一表(ws) Then Exit Function
    name = Trim$(ws.Name)
    If 名单含(配置校验表, name) Then
        要校验公式数值 = 找到表头(ws) > 0
        Exit Function
    End If
    要校验公式数值 = 是分厂表(ws)
End Function

Private Function 校验一张公式数值(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim c As Long
    Dim plantSheet As Boolean
    Dim formulaEdition As Boolean
    Dim marked As Long
    Dim mark As Long
    Dim oldMark As Long
    Dim bottleneck As Long
    Dim cell As Range
    Dim kind As Long
    Dim cats As Variant
    Dim vals As Variant
    Dim fmlas As Variant

    headerRow = 找到表头(ws)
    If headerRow <= 0 Then Exit Function
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then Exit Function
    lastRow = ws.UsedRange.Row + ws.UsedRange.Rows.Count - 1
    If lastRow < headerRow Then lastRow = headerRow
    plantSheet = 是分厂表(ws)
    mark = RGB(255, 0, 0)
    oldMark = RGB(255, 255, 153)
    bottleneck = RGB(255, 199, 206)
    If catCol > 0 Then cats = 读列(ws, catCol, 1, lastRow)
    For c = 1 To lastCol
        If Not 是周列(ws, headerRow, c) Then GoTo NextWeekScan
        fmlas = 读公式列(ws, c, 1, lastRow)
        For r = 1 To lastRow
            If r = headerRow Then GoTo NextWeekRow
            If 是公式文本(格项(fmlas, r)) Then
                formulaEdition = True
                Exit For
            End If
NextWeekRow:
        Next r
        If formulaEdition Then Exit For
NextWeekScan:
    Next c
    For c = 1 To lastCol
        kind = 0
        If 是月列(ws, headerRow, c) Or 是Total列(ws, headerRow, c) Then kind = 1
        If 是周列(ws, headerRow, c) Then kind = 2
        If kind = 0 Then GoTo NextCheckCol
        vals = 读列(ws, c, 1, lastRow)
        fmlas = 读公式列(ws, c, 1, lastRow)
        For r = 1 To lastRow
            If r = headerRow Then GoTo NextCheckRow
            If 这格该标红(ws, r, headerRow, kind, plantSheet, formulaEdition, cats, vals, fmlas) Then
                Set cell = ws.Cells(r, c)
                If Not 是指定底色(cell, bottleneck) Then
                    cell.Interior.Pattern = xlSolid
                    cell.Interior.Color = mark
                    marked = marked + 1
                End If
            End If
NextCheckRow:
        Next r
        去掉一列过期黄 ws, headerRow, c, lastRow, kind, plantSheet, formulaEdition, mark, cats, vals, fmlas
        去掉一列过期黄 ws, headerRow, c, lastRow, kind, plantSheet, formulaEdition, oldMark, cats, vals, fmlas
NextCheckCol:
    Next c
    If plantSheet Then marked = marked + 标出错的分厂月公式(ws, headerRow, catCol, lastCol, lastRow)
    校验一张公式数值 = marked
End Function

' 分厂数据区的月格：普通行应是当月各周合计。
' 投产-光学差异、投产-模块差异是同一列相减，不跟周合计比。
' Ctrl 拖动会把相对引用带到错的行或错的周列，和这份应有公式对不上就标红。
Private Function 标出错的分厂月公式(ByVal ws As Worksheet, ByVal headerRow As Long, _
    ByVal catCol As Long, ByVal lastCol As Long, ByVal lastRow As Long) As Long
    Dim dataFirst As Long
    Dim stopRow As Long
    Dim r As Long
    Dim c As Long
    Dim n As Long
    Dim text As String
    Dim weeks As String
    Dim expected As String
    Dim actual As String
    Dim mark As Long
    Dim bottleneck As Long
    Dim cats As Variant
    Dim fmlas As Variant
    Dim cell As Range
    If headerRow <= 0 Or catCol < 1 Or lastCol < 1 Or lastRow <= headerRow Then Exit Function
    dataFirst = headerRow + 1
    If 配置数据起 > dataFirst Then dataFirst = 配置数据起
    If dataFirst > lastRow Then Exit Function
    cats = 读列(ws, catCol, dataFirst, lastRow)
    stopRow = lastRow
    For r = dataFirst To lastRow
        If 是停词(列项(cats, r - dataFirst + 1)) Then
            stopRow = r - 1
            Exit For
        End If
    Next r
    If stopRow < dataFirst Then Exit Function
    mark = RGB(255, 0, 0)
    bottleneck = RGB(255, 199, 206)
    For c = 1 To lastCol
        If Not 是月列(ws, headerRow, c) Then GoTo NextMonthCol
        weeks = 本月周列(ws, headerRow, lastCol, 表头文本(ws, headerRow, c))
        fmlas = 读公式列(ws, c, dataFirst, stopRow)
        For r = dataFirst To stopRow
            text = 列项(cats, r - dataFirst + 1)
            If Len(PMC名) > 0 And text = PMC名 Then
                If 是公式文本(格项(fmlas, r - dataFirst + 1)) Then
                    Set cell = ws.Cells(r, c)
                    If Not 是指定底色(cell, bottleneck) Then
                        cell.Interior.Pattern = xlSolid
                        cell.Interior.Color = mark
                        n = n + 1
                    End If
                End If
                GoTo NextMonthRow
            End If
            expected = 分厂月格应有公式(ws, headerRow, catCol, c, r, text, weeks)
            actual = ""
            If 是公式文本(格项(fmlas, r - dataFirst + 1)) Then actual = 规整公式(CStr(格项(fmlas, r - dataFirst + 1)))
            If Len(actual) = 0 Then GoTo NextMonthRow
            If actual = 规整公式(expected) Then GoTo NextMonthRow
            Set cell = ws.Cells(r, c)
            If 是指定底色(cell, bottleneck) Then GoTo NextMonthRow
            cell.Interior.Pattern = xlSolid
            cell.Interior.Color = mark
            n = n + 1
NextMonthRow:
        Next r
NextMonthCol:
    Next c
    标出错的分厂月公式 = n
End Function

Private Function 分厂月格应有公式(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long, _
    ByVal col As Long, ByVal rowNum As Long, ByVal text As String, ByVal weeks As String) As String
    Dim startRow As Long
    Dim body As String
    If text = "" Then Exit Function
    ' 这两行不按周合计。光学差异 = 同列瓶颈投产-产能 − 瓶颈投产-物料；模块差异 = 同列模块-产能 − 模块投入。
    If 是差异行(text) Then
        startRow = 套首行向上(ws, headerRow, catCol, rowNum)
        body = 差异公式(ws, startRow, col, text)
        If Len(body) > 0 Then 分厂月格应有公式 = "=" & body
        Exit Function
    End If
    If 名单含(配置跳过月, text) Then Exit Function
    If Len(weeks) = 0 Then Exit Function
    分厂月格应有公式 = "=SUM(" & Replace$(weeks, "ROW", CStr(rowNum)) & ")"
End Function

Private Function 套首行向上(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long, _
    ByVal rowNum As Long) As Long
    Dim r As Long
    Dim floor As Long
    Dim span As Long
    套首行向上 = rowNum
    span = 套跨度(ws)
    If span < 1 Then Exit Function
    floor = rowNum - span + 1
    If floor < headerRow + 1 Then floor = headerRow + 1
    If 配置数据起 > floor Then floor = 配置数据起
    For r = rowNum To floor Step -1
        If 是销售起(格子文字(ws.Cells(r, catCol))) Then
            套首行向上 = r
            Exit Function
        End If
    Next r
End Function

Private Function 规整公式(ByVal text As String) As String
    Dim t As String
    t = UCase$(Trim$(Replace$(text, "$", "")))
    t = Replace$(t, " ", "")
    t = Replace$(t, vbLf, "")
    If Left$(t, 1) = "{" Then t = Mid$(t, 2)
    If Right$(t, 1) = "}" Then t = Left$(t, Len(t) - 1)
    规整公式 = t
End Function

Private Sub 去掉一列过期黄(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long, _
    ByVal lastRow As Long, ByVal kind As Long, ByVal plantSheet As Boolean, _
    ByVal formulaEdition As Boolean, ByVal yellow As Long, ByVal cats As Variant, _
    ByVal vals As Variant, ByVal fmlas As Variant)
    Dim rng As Range
    Dim cell As Range
    Dim hits As Collection
    Dim i As Long
    Dim addr As Variant
    If lastRow < 1 Then Exit Sub
    Set rng = ws.Range(ws.Cells(1, col), ws.Cells(lastRow, col))
    Set hits = 找出黄底(rng, yellow, "*")
    For i = 1 To hits.Count
        Set cell = ws.Range(CStr(hits(i)))
        If cell.Row <> headerRow Then
            If 是指定底色(cell, yellow) Then
                If Not 这格该标红(ws, cell.Row, headerRow, kind, plantSheet, formulaEdition, cats, vals, fmlas) Then
                    cell.Interior.Pattern = xlNone
                End If
            End If
        End If
    Next i
    Set hits = 找出黄底(rng, yellow, "")
    For Each addr In hits
        Set cell = ws.Range(CStr(addr))
        If cell.Row <> headerRow Then
            If 是指定底色(cell, yellow) Then
                If Not 这格该标红(ws, cell.Row, headerRow, kind, plantSheet, formulaEdition, cats, vals, fmlas) Then
                    cell.Interior.Pattern = xlNone
                End If
            End If
        End If
    Next addr
End Sub

' 项目表、分厂数据区的 PMC回复出货应是数。上部 Total、集团汇总的 PMC 应是公式。
Private Function PMC该是数(ByVal ws As Worksheet, ByVal r As Long, ByVal headerRow As Long) As Boolean
    Dim dataFirst As Long
    Dim name As String
    If ws Is Nothing Then Exit Function
    name = Trim$(ws.Name)
    If 名单含(配置项目表, name) Then
        PMC该是数 = True
        Exit Function
    End If
    If Len(集团表名) > 0 And StrComp(name, 集团表名, vbTextCompare) = 0 Then Exit Function
    dataFirst = headerRow + 1
    If 配置数据起 > dataFirst Then dataFirst = 配置数据起
    If r >= dataFirst Then PMC该是数 = True
End Function

Private Function 这格该标红(ByVal ws As Worksheet, ByVal r As Long, ByVal headerRow As Long, _
    ByVal kind As Long, ByVal plantSheet As Boolean, ByVal formulaEdition As Boolean, _
    ByVal cats As Variant, ByVal vals As Variant, ByVal fmlas As Variant) As Boolean
    Dim cat As String
    Dim shouldFormula As Boolean
    If r <= 0 Or r = headerRow Then Exit Function
    cat = 列项(cats, r)
    If Len(PMC名) > 0 And cat = PMC名 And PMC该是数(ws, r, headerRow) Then
        这格该标红 = 是公式文本(格项(fmlas, r))
        Exit Function
    End If
    shouldFormula = 黄格该留(r, headerRow, kind, plantSheet, formulaEdition, cats)
    这格该标红 = shouldFormula And 值是纯数值(格项(vals, r)) And Not 是公式文本(格项(fmlas, r))
End Function

Private Function 黄格该留(ByVal r As Long, ByVal headerRow As Long, ByVal kind As Long, _
    ByVal plantSheet As Boolean, ByVal formulaEdition As Boolean, ByVal cats As Variant) As Boolean
    Dim cat As String
    If kind = 1 Then
        黄格该留 = True
        Exit Function
    End If
    黄格该留 = formulaEdition
    If plantSheet And r > headerRow Then
        cat = 列项(cats, r)
        If cat = 分厂瓶颈名 Then 黄格该留 = False
    End If
End Function

' 所有表的公式格。公式文本里含 #REF! 就铺校验红底。不含的格子不改底色。
Private Function 标出引用错误(ByVal ws As Worksheet) As Long
    Dim area As Range
    Dim one As Range
    Dim block As Variant
    Dim cell As Range
    Dim r As Long
    Dim c As Long
    Dim n As Long
    Dim formula As String
    Dim mark As Long
    If ws Is Nothing Then Exit Function
    If 是五百零一表(ws) Then Exit Function
    mark = RGB(255, 0, 0)
    On Error Resume Next
    Set area = ws.UsedRange.SpecialCells(xlCellTypeFormulas)
    On Error GoTo 0
    If area Is Nothing Then Exit Function
    For Each one In area.Areas
        On Error GoTo NextArea
        If one.Cells.CountLarge = 1 Then
            formula = CStr(one.Formula)
            If InStr(1, formula, "#REF!", vbTextCompare) > 0 Then
                one.Interior.Pattern = xlSolid
                one.Interior.Color = mark
                n = n + 1
            End If
        Else
            block = one.Formula
            For r = 1 To UBound(block, 1)
                For c = 1 To UBound(block, 2)
                    formula = ""
                    If Not IsEmpty(block(r, c)) Then formula = CStr(block(r, c))
                    If InStr(1, formula, "#REF!", vbTextCompare) > 0 Then
                        Set cell = one.Cells(r, c)
                        cell.Interior.Pattern = xlSolid
                        cell.Interior.Color = mark
                        n = n + 1
                    End If
                Next c
            Next r
        End If
NextArea:
        Err.Clear
    Next one
    标出引用错误 = n
End Function

Private Function 清一张校验底色(ByVal ws As Worksheet) As Long
    Dim colors(1 To 2) As Long
    Dim i As Long
    Dim pass As Long
    Dim what As String
    Dim hits As Collection
    Dim addr As Variant
    Dim cell As Range
    Dim n As Long
    Dim rng As Range
    If 是五百零一表(ws) Then Exit Function
    On Error Resume Next
    Set rng = ws.UsedRange
    On Error GoTo 0
    If rng Is Nothing Then Exit Function
    colors(1) = RGB(255, 0, 0)
    colors(2) = RGB(255, 255, 153)
    For i = 1 To 2
        For pass = 1 To 2
            If pass = 1 Then
                what = "*"
            Else
                what = ""
            End If
            Set hits = 找出黄底(rng, colors(i), what)
            For Each addr In hits
                Set cell = ws.Range(CStr(addr))
                If 是指定底色(cell, colors(i)) Then
                    cell.Interior.Pattern = xlNone
                    n = n + 1
                End If
            Next addr
        Next pass
    Next i
    清一张校验底色 = n
End Function

Private Function 找出黄底(ByVal rng As Range, ByVal yellow As Long, ByVal what As String) As Collection
    Dim hits As New Collection
    Dim cell As Range
    Dim firstAddr As String
    Dim lookAt As Long
    Set 找出黄底 = hits
    If rng Is Nothing Then Exit Function
    lookAt = xlPart
    If what = "" Then lookAt = xlWhole
    On Error GoTo Clean
    Application.FindFormat.Clear
    Application.FindFormat.Interior.Pattern = xlSolid
    Application.FindFormat.Interior.Color = yellow
    Set cell = rng.Find(What:=what, After:=rng.Cells(rng.Cells.Count), LookIn:=xlValues, LookAt:=lookAt, _
        SearchOrder:=xlByRows, SearchDirection:=xlNext, MatchCase:=False, SearchFormat:=True)
    If cell Is Nothing Then GoTo Clean
    firstAddr = cell.Address
    Do
        hits.Add cell.Address
        Set cell = rng.Find(What:=what, After:=cell, LookIn:=xlValues, LookAt:=lookAt, _
            SearchOrder:=xlByRows, SearchDirection:=xlNext, MatchCase:=False, SearchFormat:=True)
        If cell Is Nothing Then Exit Do
    Loop While cell.Address <> firstAddr
Clean:
    On Error Resume Next
    Application.FindFormat.Clear
    Set 找出黄底 = hits
End Function

Private Function 是Total列(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long) As Boolean
    是Total列 = 文本是Total列(ws, 表头文本(ws, headerRow, col))
End Function

Private Function 是纯数值(ByVal cell As Range) As Boolean
    Dim t As String
    If cell Is Nothing Then Exit Function
    If cell.HasFormula Then Exit Function
    If IsEmpty(cell.Value) Then Exit Function
    If VarType(cell.Value) = vbBoolean Then Exit Function
    If IsNumeric(cell.Value) Then
        是纯数值 = True
        Exit Function
    End If
    t = Trim$(CStr(cell.Value))
    If t = "" Or t = "-" Or t = "—" Then Exit Function
    是纯数值 = IsNumeric(Replace$(t, ",", ""))
End Function

Private Function 是指定底色(ByVal cell As Range, ByVal color As Long) As Boolean
    On Error Resume Next
    If cell.Interior.Pattern = xlNone Then Exit Function
    是指定底色 = (cell.Interior.Color = color)
End Function

' 5001 整张不读、不写、不校验、不参与拆分里的删行。5001_2 同样跳过。
Private Function 是五百零一表(ByVal ws As Worksheet) As Boolean
    Dim name As String
    Dim p As Long
    Dim head As String
    Dim tail As String
    If ws Is Nothing Then Exit Function
    name = Trim$(ws.Name)
    If StrComp(name, "5001", vbTextCompare) = 0 Then
        是五百零一表 = True
        Exit Function
    End If
    p = InStrRev(name, "_")
    If p < 2 Then Exit Function
    head = Left$(name, p - 1)
    tail = Mid$(name, p + 1)
    If StrComp(head, "5001", vbTextCompare) <> 0 Then Exit Function
    If Len(tail) = 0 Or Not IsNumeric(tail) Then Exit Function
    是五百零一表 = True
End Function

Private Function 名字是五百零一(ByVal name As String) As Boolean
    name = Trim$(name)
    名字是五百零一 = (StrComp(name, "5001", vbTextCompare) = 0)
End Function

Private Function 是分厂表(ByVal ws As Worksheet) As Boolean
    Dim name As String
    If 是五百零一表(ws) Then Exit Function
    name = Trim$(ws.Name)
    If 是旧分厂表(name) Then Exit Function
    If 名单含(配置从不, name) Then Exit Function
    If Len(厂别本名(name)) = 0 Then Exit Function
    是分厂表 = 找到表头(ws) > 0
End Function

Private Sub 准备快查()
    Set 快查表包 = CreateObject("Scripting.Dictionary")
    Set 新表瓶颈来源 = CreateObject("Scripting.Dictionary")
End Sub

' 键已经在字典里就留下原来的值。重复 Add 会让整次生成停在「关键字已经关联」。
Private Sub 记入(ByVal bag As Object, ByVal key As Variant, ByVal val As Variant)
    If bag Is Nothing Then Exit Sub
    On Error Resume Next
    If Not bag.Exists(key) Then bag.Add key, val
    Err.Clear
End Sub

Private Function 表包(ByVal ws As Worksheet) As Object
    Dim bag As Object
    If 快查表包 Is Nothing Then Set 快查表包 = CreateObject("Scripting.Dictionary")
    If Not 快查表包.Exists(ws.Name) Then
        Set bag = CreateObject("Scripting.Dictionary")
        记入 快查表包, ws.Name, bag
    End If
    Set 表包 = 快查表包(ws.Name)
End Function

Private Sub 清表缓存(ByVal ws As Worksheet)
    If ws Is Nothing Then Exit Sub
    If 快查表包 Is Nothing Then Exit Sub
    If 快查表包.Exists(ws.Name) Then 快查表包.Remove ws.Name
End Sub

Private Function 读列(ByVal ws As Worksheet, ByVal col As Long, ByVal r1 As Long, ByVal r2 As Long) As Variant
    Dim tmp(1 To 1, 1 To 1) As Variant
    If col < 1 Or r2 < r1 Then
        读列 = Empty
        Exit Function
    End If
    If r1 = r2 Then
        tmp(1, 1) = ws.Cells(r1, col).Value2
        读列 = tmp
        Exit Function
    End If
    读列 = ws.Range(ws.Cells(r1, col), ws.Cells(r2, col)).Value2
End Function

Private Function 读公式列(ByVal ws As Worksheet, ByVal col As Long, ByVal r1 As Long, ByVal r2 As Long) As Variant
    Dim tmp(1 To 1, 1 To 1) As Variant
    If col < 1 Or r2 < r1 Then
        读公式列 = Empty
        Exit Function
    End If
    If r1 = r2 Then
        tmp(1, 1) = ws.Cells(r1, col).Formula
        读公式列 = tmp
        Exit Function
    End If
    读公式列 = ws.Range(ws.Cells(r1, col), ws.Cells(r2, col)).Formula
End Function

Private Function 读列横(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal lastCol As Long) As Variant
    Dim tmp(1 To 1, 1 To 1) As Variant
    If lastCol <= 1 Then
        tmp(1, 1) = ws.Cells(rowNum, 1).Value2
        读列横 = tmp
        Exit Function
    End If
    读列横 = ws.Range(ws.Cells(rowNum, 1), ws.Cells(rowNum, lastCol)).Value2
End Function

Private Function 列项(ByVal vals As Variant, ByVal rowIndex As Long) As String
    列项 = 变体成文字(格项(vals, rowIndex))
End Function

Private Function 格项(ByVal vals As Variant, ByVal rowIndex As Long) As Variant
    On Error Resume Next
    If rowIndex < 1 Then
        格项 = Empty
        Exit Function
    End If
    If IsArray(vals) Then
        格项 = vals(rowIndex, 1)
    ElseIf rowIndex = 1 Then
        格项 = vals
    Else
        格项 = Empty
    End If
End Function

Private Function 横项(ByVal vals As Variant, ByVal col As Long) As String
    Dim v As Variant
    On Error Resume Next
    If col < 1 Then Exit Function
    If IsArray(vals) Then
        v = vals(1, col)
    ElseIf col = 1 Then
        v = vals
    Else
        Exit Function
    End If
    If Err.Number <> 0 Then
        Err.Clear
        Exit Function
    End If
    横项 = 变体成文字(v)
End Function

Private Function 变体成文字(ByVal v As Variant) As String
    If IsError(v) Or IsEmpty(v) Then Exit Function
    变体成文字 = Trim$(CStr(v))
End Function

Private Function 是公式文本(ByVal v As Variant) As Boolean
    Dim t As String
    If IsError(v) Or IsEmpty(v) Then Exit Function
    t = CStr(v)
    是公式文本 = (Left$(t, 1) = "=")
End Function

Private Function 值是纯数值(ByVal v As Variant) As Boolean
    Dim t As String
    If IsError(v) Or IsEmpty(v) Then Exit Function
    If VarType(v) = vbBoolean Then Exit Function
    If IsNumeric(v) Then
        值是纯数值 = True
        Exit Function
    End If
    t = Trim$(CStr(v))
    If t = "" Or t = "-" Or t = "—" Then Exit Function
    值是纯数值 = IsNumeric(Replace$(t, ",", ""))
End Function

Private Function 行里有别名(ByVal ws As Worksheet, ByVal vals As Variant, ByVal lastCol As Long, ByVal title As String) As Long
    Dim names As Collection
    Dim c As Long
    Dim text As String
    Dim totalRole As Boolean
    Set names = 列别名(ws, title)
    totalRole = (列角色(title) = "Total")
    For c = 1 To lastCol
        text = 横项(vals, c)
        If 名称命中(text, names) Then
            行里有别名 = c
            Exit Function
        End If
        If totalRole Then
            If 文本是Total列(ws, text) Then
                行里有别名 = c
                Exit Function
            End If
        End If
    Next c
End Function

Private Function 表头字数组(ByVal ws As Worksheet, ByVal headerRow As Long) As Variant
    Dim pack As Object
    Dim lastCol As Long
    Dim c As Long
    Dim texts As Variant
    Set pack = 表包(ws)
    If pack.Exists("H") Then
        表头字数组 = pack("H")
        Exit Function
    End If
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then lastCol = 1
    ReDim texts(1 To lastCol)
    For c = 1 To lastCol
        texts(c) = 格子文字(ws.Cells(headerRow, c))
    Next c
    记入 pack, "H", texts
    记入 pack, "HC", lastCol
    表头字数组 = texts
End Function

Private Function 表头列数(ByVal ws As Worksheet) As Long
    Dim pack As Object
    Set pack = 表包(ws)
    If pack.Exists("HC") Then 表头列数 = CLng(pack("HC"))
End Function

Private Function 表头文本(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long) As String
    Dim headers As Variant
    If headerRow <= 0 Or col < 1 Then Exit Function
    headers = 表头字数组(ws, headerRow)
    表头文本 = 字数组项(headers, col)
End Function

Private Function 字数组项(ByVal headers As Variant, ByVal col As Long) As String
    On Error Resume Next
    If Not IsArray(headers) Then Exit Function
    If col < LBound(headers) Or col > UBound(headers) Then Exit Function
    字数组项 = CStr(headers(col))
End Function

Private Function 厂别行索引(ByVal ws As Worksheet) As Object
    Dim pack As Object
    Dim idx As Object
    Dim seen As Object
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastUsed As Long
    Dim r As Long
    Dim i As Long
    Dim row As Long
    Dim text As String
    Dim label As String
    Dim key As String
    Dim occ As Long
    Dim cats As Variant
    Dim span As Long
    Set pack = 表包(ws)
    If pack.Exists("rows") Then
        Set 厂别行索引 = pack("rows")
        Exit Function
    End If
    Set idx = CreateObject("Scripting.Dictionary")
    记入 pack, "rows", idx
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow > 0 And catCol > 0 Then
        lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
        If lastUsed > headerRow Then
            cats = 读列(ws, catCol, headerRow + 1, lastUsed)
            span = 套跨度(ws)
            Set seen = CreateObject("Scripting.Dictionary")
            For r = headerRow + 1 To lastUsed
                text = 列项(cats, r - headerRow)
                If 是停词(text) Then Exit For
                If 是销售起(text) Then
                    key = 套键(ws, r)
                    If seen.Exists(key) Then
                        seen(key) = CLng(seen(key)) + 1
                    Else
                        记入 seen, key, 1
                    End If
                    occ = CLng(seen(key))
                    记入 idx, "K" & Chr$(1) & key & Chr$(1) & CStr(occ), r
                    记入 idx, "O|" & CStr(r), occ
                    For i = 0 To span - 1
                        row = r + i
                        If row > lastUsed Then Exit For
                        label = 列项(cats, row - headerRow)
                        If Len(label) > 0 Then
                            记入 idx, key & Chr$(1) & CStr(occ) & Chr$(1) & label, row
                        End If
                    Next i
                End If
            Next r
        End If
    End If
    Set 厂别行索引 = idx
End Function

Private Function 找到表头(ByVal ws As Worksheet) As Long
    Dim pack As Object
    Dim r As Long
    Dim lastScan As Long
    Dim lastCol As Long
    Dim found As Long
    Dim vals As Variant
    Dim catCol As Long
    If 是五百零一表(ws) Then Exit Function
    Set pack = 表包(ws)
    If pack.Exists("HR") Then
        找到表头 = CLng(pack("HR"))
        Exit Function
    End If
    lastScan = ws.UsedRange.Row + ws.UsedRange.Rows.Count - 1
    If lastScan > 400 Then lastScan = 400
    If lastScan < 1 Then lastScan = 1
    For r = 1 To lastScan
        lastCol = ws.Cells(r, ws.Columns.Count).End(xlToLeft).Column
        If lastCol < 1 Then GoTo NextHead
        vals = 读列横(ws, r, lastCol)
        catCol = 行里有别名(ws, vals, lastCol, "类别")
        If catCol = 0 Then catCol = 行里有别名(ws, vals, lastCol, "业务分类")
        If catCol > 0 Then
            If 行里有别名(ws, vals, lastCol, "部门") > 0 Or 行里有别名(ws, vals, lastCol, "项目号") > 0 _
                Or 行里有别名(ws, vals, lastCol, "RD/智禾 PC") > 0 Then
                found = r
            End If
        End If
NextHead:
    Next r
    ' 配置表头行对得上时优先用它，避免扫到数据区误判偏大，拆分 ClearContents 清掉头。
    If 配置表头行 >= 4 Then
        lastCol = ws.Cells(配置表头行, ws.Columns.Count).End(xlToLeft).Column
        If lastCol >= 1 Then
            vals = 读列横(ws, 配置表头行, lastCol)
            catCol = 行里有别名(ws, vals, lastCol, "类别")
            If catCol = 0 Then catCol = 行里有别名(ws, vals, lastCol, "业务分类")
            If catCol > 0 Then
                If 行里有别名(ws, vals, lastCol, "部门") > 0 Or 行里有别名(ws, vals, lastCol, "项目号") > 0 _
                    Or 行里有别名(ws, vals, lastCol, "RD/智禾 PC") > 0 Then
                    found = 配置表头行
                End If
            End If
        End If
    End If
    ' 第 1 行是表头副本。下面还有正式表头时用正式表头。
    记入 pack, "HR", found
    找到表头 = found
End Function

Private Function 找到列(ByVal ws As Worksheet, ByVal rowNum As Long, ByVal title As String) As Long
    Dim c As Long
    Dim lastCol As Long
    Dim text As String
    Dim names As Collection
    Dim totalRole As Boolean
    Dim pack As Object
    Dim headers As Variant
    Set names = 列别名(ws, title)
    totalRole = (列角色(title) = "Total")
    Set pack = 表包(ws)
    If rowNum > 0 Then
        If pack.Exists("HR") Then
            If CLng(pack("HR")) = rowNum Then
                headers = 表头字数组(ws, rowNum)
                lastCol = 表头列数(ws)
                For c = 1 To lastCol
                    text = 字数组项(headers, c)
                    If 名称命中(text, names) Then
                        找到列 = c
                        Exit Function
                    End If
                    If totalRole Then
                        If 文本是Total列(ws, text) Then
                            找到列 = c
                            Exit Function
                        End If
                    End If
                Next c
                Exit Function
            End If
        End If
    End If
    lastCol = ws.Cells(rowNum, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then Exit Function
    For c = 1 To lastCol
        text = 格子文字(ws.Cells(rowNum, c))
        If 名称命中(text, names) Then
            找到列 = c
            Exit Function
        End If
        If totalRole Then
            If 文本是Total列(ws, text) Then
                找到列 = c
                Exit Function
            End If
        End If
    Next c
End Function

Private Function 格子文字(ByVal cell As Range) As String
    Dim t As String
    On Error Resume Next
    t = Trim$(CStr(cell.Text))
    If Err.Number <> 0 Or Len(t) = 0 Then
        Err.Clear
        t = Trim$(CStr(cell.Value))
        If Err.Number <> 0 Then t = ""
    End If
    Err.Clear
    格子文字 = t
End Function

Private Sub 刷新一张上部(ByVal ws As Worksheet, ByVal groupSheet As Boolean)
    Dim headerRow As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim totalCol As Long
    Dim remarkCol As Long
    Dim monthFirst As Long
    Dim monthLast As Long
    Dim lastCol As Long
    Dim dataFirst As Long
    Dim dataLast As Long
    Dim topLast As Long
    Dim r As Long
    Dim c As Long
    Dim blockStart As Long
    Dim blockRow As Long
    Dim deptAreaFirst As Long
    Dim deptAreaLast As Long
    Dim firstBlock As Boolean
    Dim formula As String
    Dim colLetter As String
    Dim catLetter As String
    Dim deptLetter As String

    headerRow = 找到表头(ws)
    If headerRow <= 0 Then Exit Sub
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    deptCol = 找到列(ws, headerRow, "部门")
    totalCol = 找到列(ws, headerRow, "Total")
    remarkCol = 找到列(ws, headerRow, "备注")
    If catCol = 0 Or deptCol = 0 Then Exit Sub
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    monthFirst = 0
    monthLast = 0
    For c = catCol + 1 To lastCol
        If 是月列(ws, headerRow, c) Then
            If monthFirst = 0 Then monthFirst = c
            monthLast = c
        End If
    Next c
    dataFirst = headerRow + 1
    dataLast = 数据末行(ws, headerRow, catCol)
    If dataLast < dataFirst Then dataLast = dataFirst
    topLast = 上部末行(ws, headerRow, catCol)
    If topLast < 2 Then Exit Sub

    ' 先记下部门块的起止，集团块 SUMIF 只加后面的部门块。
    blockStart = 0
    deptAreaFirst = 0
    deptAreaLast = topLast
    For r = 2 To topLast
        If Len(格子文字(ws.Cells(r, deptCol))) > 0 Then
            If blockStart = 0 Then
                blockStart = r
            ElseIf deptAreaFirst = 0 Then
                deptAreaFirst = r
            End If
        End If
    Next r
    If deptAreaFirst = 0 Then deptAreaFirst = topLast + 1

    catLetter = 列字母(catCol)
    deptLetter = 列字母(deptCol)
    firstBlock = True
    blockStart = 0
    For r = 2 To topLast
        If Len(格子文字(ws.Cells(r, deptCol))) > 0 Then
            blockStart = r
            firstBlock = (r = 2) Or (deptAreaFirst > 0 And r < deptAreaFirst)
        End If
        If blockStart = 0 Then GoTo NextTopRow
        If Len(格子文字(ws.Cells(r, catCol))) = 0 Then GoTo NextTopRow
        If Not 上部行要刷新(ws, r, catCol, deptCol, blockStart, firstBlock) Then GoTo NextTopRow
        For c = catCol + 1 To lastCol
            If c = remarkCol Then GoTo NextQtyCol
            If groupSheet And 是周列(ws, headerRow, c) Then GoTo NextQtyCol
            If c = totalCol And monthFirst > 0 And monthLast >= monthFirst Then
                formula = "SUM(" & 列字母(monthFirst) & r & ":" & 列字母(monthLast) & r & ")"
                写入公式 ws.Cells(r, c), formula, False
                GoTo NextQtyCol
            End If
            If c = totalCol Then GoTo NextQtyCol
            colLetter = 列字母(c)
            If firstBlock And deptAreaFirst <= deptAreaLast Then
                formula = "SUMIF(" & catLetter & deptAreaFirst & ":" & catLetter & deptAreaLast & "," _
                    & catLetter & r & "," & colLetter & deptAreaFirst & ":" & colLetter & deptAreaLast & ")"
                写入公式 ws.Cells(r, c), formula, False
            Else
                formula = 部门合计公式(colLetter, catLetter, deptLetter, r, blockStart, dataFirst, dataLast)
                写入公式 ws.Cells(r, c), formula, True
            End If
NextQtyCol:
        Next c
NextTopRow:
    Next r
End Sub

Private Function 部门合计公式(ByVal colLetter As String, ByVal catLetter As String, _
    ByVal deptLetter As String, ByVal excelRow As Long, ByVal deptAnchor As Long, _
    ByVal firstRow As Long, ByVal lastRow As Long) As String
    Dim catRange As String
    Dim valRange As String
    Dim deptRange As String
    Dim suiteDept As String
    catRange = catLetter & firstRow & ":" & catLetter & lastRow
    valRange = colLetter & firstRow & ":" & colLetter & lastRow
    deptRange = deptLetter & firstRow & ":" & deptLetter & lastRow
    suiteDept = "IFERROR(LOOKUP(ROW(" & catRange & "),ROW(" & deptRange & ")/(" _
        & deptRange & "<>"""")," & deptRange & "),"""")"
    ' 数据区的「-」和错误值按 0 加进去。直接乘那一列时，一个文本就会让整格合计变成 #VALUE!。
    部门合计公式 = "IF(COUNTIF(" & deptRange & ",""?*"")=0,0,SUMPRODUCT((" & catRange & "=" _
        & catLetter & excelRow & ")*(" & suiteDept & "=" & deptLetter & deptAnchor & ")*IFERROR(" & valRange & "+0,0)))"
End Function

Private Sub 写入公式(ByVal cell As Range, ByVal body As String, ByVal asArray As Boolean)
    On Error Resume Next
    If cell.MergeCells Then
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then Exit Sub
    End If
    Err.Clear
    ' 文本格式下 .Formula 会写成字串「=…」直接显示；先改回常规。
    格子去掉文本格式 cell
    ' 部门合计是 SUMPRODUCT，普通公式就能算。数组公式逐格写入会非常慢。
    cell.Formula = "=" & body
    If Err.Number <> 0 Then
        Err.Clear
        cell.Formula2 = "=" & body
    End If
    If Err.Number <> 0 And asArray Then
        Err.Clear
        cell.FormulaArray = "=" & body
    End If
    Err.Clear
End Sub

Private Sub 写入动态公式(ByVal cell As Range, ByVal body As String)
    On Error Resume Next
    If cell.MergeCells Then
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then Exit Sub
    End If
    Err.Clear
    格子去掉文本格式 cell
    cell.Formula2 = "=" & body
    If Err.Number <> 0 Then
        Err.Clear
        cell.Formula = "=" & body
    End If
    Err.Clear
End Sub

Private Function 数据末行(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long) As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim text As String
    Dim lastStart As Long
    Dim last As Long
    Dim cap As Long
    lastUsed = 有限向上末行(ws, catCol, headerRow + 1)
    On Error Resume Next
    cap = ws.UsedRange.Row + ws.UsedRange.Rows.Count - 1
    Err.Clear
    On Error GoTo 0
    If cap > lastUsed Then lastUsed = cap
    If lastUsed > headerRow + 扫描行上限 Then lastUsed = headerRow + 扫描行上限
    If lastUsed < headerRow Then lastUsed = headerRow
    lastStart = 0
    last = headerRow
    For r = headerRow + 1 To lastUsed
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Then Exit For
        If 是销售起(text) Then
            lastStart = r
            last = r
        ElseIf lastStart > 0 And 是套内类别(text) Then
            last = r
        ElseIf lastStart > 0 And text = "" And r > lastStart + 套跨度(ws) + 2 Then
            Exit For
        End If
    Next r
    数据末行 = last
End Function

Private Function 上部末行(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long) As Long
    Dim r As Long
    Dim text As String
    Dim last As Long
    If headerRow <= 2 Or catCol < 1 Then Exit Function
    For r = 2 To headerRow - 2
        text = 格子文字(ws.Cells(r, catCol))
        If 名单含(配置上部集团类, text) Or 名单含(配置上部部门类, text) Then last = r
    Next r
    If last > 0 Then
        上部末行 = last
    Else
        上部末行 = headerRow - 2
    End If
End Function

Private Function 是套内类别(ByVal text As String) As Boolean
    是套内类别 = 名单含(配置套, text) Or 名单含(配置集团套, text)
End Function

Private Function 是月列(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long) As Boolean
    是月列 = 表头文本(ws, headerRow, col) Like "####-##"
End Function

Private Function 是周列(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long) As Boolean
    Dim t As String
    Dim yy As Long
    Dim mm As Long
    Dim dd As Long
    t = 表头文本(ws, headerRow, col)
    是周列 = 文本是周列(t) Or 解析周表头(t, yy, mm, dd)
End Function

Private Function 列字母(ByVal col As Long) As String
    Static ready As Boolean
    Static letters() As String
    Dim n As Long
    Dim s As String
    If col < 1 Then Exit Function
    If Not ready Then
        ReDim letters(1 To 512)
        ready = True
    End If
    If col <= 512 Then
        If Len(letters(col)) = 0 Then
            n = col
            Do While n > 0
                n = n - 1
                s = Chr$(65 + (n Mod 26)) & s
                n = n \ 26
            Loop
            letters(col) = s
        End If
        列字母 = letters(col)
        Exit Function
    End If
    n = col
    Do While n > 0
        n = n - 1
        s = Chr$(65 + (n Mod 26)) & s
        n = n \ 26
    Loop
    列字母 = s
End Function

' 上部行数按产销配置：第 1 行表头副本，第 2 行起集团，接着各部门自己勾选的类别。
' 最后一项的下一行留空，再两行表头。只插、删表头上方的行，不删周列。
Private Sub 按配置留出上部(ByVal ws As Worksheet)
    Dim headerRow As Long
    Dim weekRow As Long
    Dim target As Long
    Dim delta As Long
    Dim lastCol As Long
    Dim c As Long
    If 配置表头行 < 4 Then 定上部行号
    target = 配置表头行
    If target < 4 Then Exit Sub
    headerRow = 找到表头(ws)
    If headerRow <= 1 Then Exit Sub
    weekRow = headerRow - 1
    delta = (target - 1) - weekRow
    If delta > 0 Then
        ws.Rows(weekRow & ":" & (weekRow + delta - 1)).Insert Shift:=xlDown
    ElseIf delta < 0 Then
        If 2 - delta <= weekRow Then ws.Rows("2:" & (1 - delta)).Delete Shift:=xlUp
    End If
    清表缓存 ws
    headerRow = 找到表头(ws)
    If headerRow <= 1 Then Exit Sub
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    If lastCol < 1 Then Exit Sub
    ws.Rows("1:" & CStr(headerRow)).Hidden = False
    If headerRow > 2 Then
        ws.Range(ws.Cells(2, 1), ws.Cells(headerRow - 2, lastCol)).ClearContents
    End If
    For c = 1 To lastCol
        ws.Cells(1, c).Value = ws.Cells(headerRow, c).Value
    Next c
End Sub

Private Sub 删掉集团表()
    Dim ws As Worksheet
    If Len(集团表名) = 0 Then Exit Sub
    On Error Resume Next
    Set ws = 本工作簿.Worksheets(集团表名)
    On Error GoTo 0
    If ws Is Nothing Then Exit Sub
    清表缓存 ws
    On Error Resume Next
    ws.Visible = xlSheetVisible
    Application.DisplayAlerts = False
    ws.Delete
    Application.DisplayAlerts = True
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 准备集团汇总() As Worksheet
    Dim ws As Worksheet
    Dim src As Worksheet
    If Len(集团表名) = 0 Then Exit Function
    Set src = 找到项目表()
    If src Is Nothing Then Exit Function
    On Error Resume Next
    Set ws = 本工作簿.Worksheets(集团表名)
    On Error GoTo 0
    If Not ws Is Nothing Then
        清表缓存 ws
        Set 准备集团汇总 = ws
        Exit Function
    End If
    Set ws = 本工作簿.Worksheets.Add(After:=src)
    On Error Resume Next
    ws.Name = 集团表名
    If Err.Number <> 0 Then
        Err.Clear
        Application.DisplayAlerts = False
        ws.Delete
        Application.DisplayAlerts = True
        Exit Function
    End If
    On Error GoTo 0
    清表缓存 ws
    Set 准备集团汇总 = ws
End Function

Private Function 还有周列(ByVal ws As Worksheet) As Boolean
    Dim headerRow As Long
    Dim c As Long
    Dim lastCol As Long
    headerRow = 找到表头(ws)
    If headerRow <= 0 Then Exit Function
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastCol
        If 是周列(ws, headerRow, c) Then
            还有周列 = True
            Exit Function
        End If
    Next c
End Function

Private Function 第一张分厂() As Worksheet
    Dim ws As Worksheet
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            Set 第一张分厂 = ws
            Exit Function
        End If
    Next ws
End Function

Private Sub 把Total文案改成Total(ByVal ws As Worksheet)
    Dim headerRow As Long
    Dim catCol As Long
    Dim topLast As Long
    Dim r As Long
    Dim c As Long
    Dim text As String
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then Exit Sub
    topLast = 上部末行(ws, headerRow, catCol)
    For r = 2 To topLast
        For c = 1 To catCol - 1
            text = 格子文字(ws.Cells(r, c))
            If 文本是Total列(ws, text) And InStr(1, text, "-") > 0 Then
                ws.Cells(r, c).Value = 当前Total名(ws)
            End If
        Next c
    Next r
End Sub

Private Sub 删周列(ByVal ws As Worksheet)
    Dim headerRow As Long
    Dim c As Long
    Dim lastCol As Long
    Dim n As Long
    Dim i As Long
    Dim cols() As Long
    headerRow = 找到表头(ws)
    If headerRow <= 0 Then Exit Sub
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    n = 0
    For c = 1 To lastCol
        If 是周列(ws, headerRow, c) Then
            n = n + 1
            ReDim Preserve cols(1 To n)
            cols(n) = c
        End If
    Next c
    清表缓存 ws
    On Error Resume Next
    If headerRow > 1 Then 解开区域合并 ws, headerRow - 1, headerRow, 1, lastCol
    For i = n To 1 Step -1
        ws.Columns(cols(i)).Delete
    Next i
    Err.Clear
End Sub

' 每套 10 行。多出来的从数据区末尾删，不够的按第一套的格式插入。
Private Sub 调整套数(ByVal ws As Worksheet, ByVal need As Long)
    Dim headerRow As Long
    Dim catCol As Long
    Dim dataFirst As Long
    Dim have As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim text As String
    清表缓存 ws
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then Exit Sub
    dataFirst = headerRow + 1
    lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    have = 0
    For r = dataFirst To lastUsed
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Then Exit For
        If 是销售起(text) Then have = have + 1
    Next r
    Do While have > need And have > 0
        r = 套起始行(ws, headerRow, catCol, have)
        If r <= 0 Then Exit Do
        解开区域合并 ws, r, r + 套跨度(ws) - 1, 1, 80
        ws.Rows(r & ":" & (r + 套跨度(ws) - 1)).Delete
        have = have - 1
    Loop
    Do While have < need
        If have = 0 Then
            r = dataFirst
            ws.Rows(r & ":" & (r + 套跨度(ws) - 1)).Insert Shift:=xlDown
            ws.Cells(r, catCol).Value = 销售前缀
        Else
            r = 套起始行(ws, headerRow, catCol, have) + 套跨度(ws)
            ws.Rows(CStr(r) & ":" & CStr(r + 套跨度(ws) - 1)).Insert Shift:=xlDown
            ws.Cells(r, catCol).Value = 销售前缀
        End If
        have = have + 1
    Loop
End Sub

Private Function 套起始行(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long, ByVal index As Long) As Long
    Dim r As Long
    Dim n As Long
    Dim lastUsed As Long
    lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    For r = headerRow + 1 To lastUsed
        If 是销售起(格子文字(ws.Cells(r, catCol))) Then
            n = n + 1
            If n = index Then
                套起始行 = r
                Exit Function
            End If
        End If
    Next r
End Function

Private Sub 写入集团套(ByVal ws As Worksheet, ByRef suites() As Variant, ByVal suiteCount As Long)
    Dim headerRow As Long
    Dim catCol As Long
    Dim i As Long
    Dim r As Long
    Dim c As Long
    Dim startRow As Long
    Dim formula As String
    Dim projectRow As Long
    Dim firstProject As Long
    Dim occ As Long
    Dim lastCol As Long
    Dim totalCol As Long
    Dim remarkCol As Long
    Dim span As Long
    Dim project As Worksheet
    Dim projectHeader As Long
    Dim srcCol As Long
    Dim title As String
    Dim firstRow As Long
    Dim lastRow As Long

    If suiteCount <= 0 Then Exit Sub
    准备厂别指向
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then Exit Sub
    totalCol = 找到列(ws, headerRow, "Total")
    remarkCol = 找到列(ws, headerRow, "备注")
    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    span = 套跨度(ws)
    Set project = 找到项目表()
    projectHeader = 0
    If Not project Is Nothing Then projectHeader = 找到表头(project)
    firstProject = 0
    firstRow = 0
    lastRow = 0
    For i = 1 To suiteCount
        startRow = 套起始行(ws, headerRow, catCol, i)
        If startRow <= 0 Then GoTo NextSuite
        If firstRow = 0 Then firstRow = startRow
        lastRow = startRow + span - 1
        解开区域合并 ws, startRow, lastRow, 1, lastCol
        ws.Range(ws.Cells(startRow, 1), ws.Cells(lastRow, lastCol)).NumberFormat = "General"
        occ = CLng(suites(i, 2))
        projectRow = CLng(suites(i, 3))
        If projectRow > 0 And firstProject = 0 Then firstProject = projectRow
        For r = 0 To span - 1
            ws.Cells(startRow + r, catCol).Value = 第几个(配置集团套, r)
        Next r
        If projectRow > 0 And projectHeader > 0 Then
            For c = 1 To catCol - 1
                title = 表头文本(ws, headerRow, c)
                srcCol = 找到列(project, projectHeader, title)
                If srcCol > 0 Then 链指定列 project, projectRow, srcCol, ws, startRow, lastRow, c
            Next c
        End If
        For r = 0 To span - 1
            For c = catCol + 1 To lastCol
                If c = remarkCol Or 是周列(ws, headerRow, c) Then
                    ws.Cells(startRow + r, c).ClearContents
                    GoTo NextDataCol
                End If
                If 是差异行(第几个(配置集团套, r)) Then
                    formula = 差异公式(ws, startRow, c, 第几个(配置集团套, r))
                    If Len(formula) > 0 Then 写入公式 ws.Cells(startRow + r, c), formula, False
                ElseIf c = totalCol Then
                    formula = 月合计公式(ws, headerRow, startRow + r)
                    If Len(formula) > 0 Then 写入公式 ws.Cells(startRow + r, c), formula, False
                ElseIf 是月列(ws, headerRow, c) Then
                    formula = 月匹配合计(ws, headerRow, c, projectRow, occ, 第几个(配置集团套, r))
                    If Len(formula) > 0 Then 写入公式 ws.Cells(startRow + r, c), formula, False
                End If
NextDataCol:
            Next c
        Next r
NextSuite:
    Next i
    Set 厂别指向 = Nothing
End Sub

' 先看分厂公式指向项目表的哪一行。对上项目套之后，按类别把各分厂同一个月相加。
Private Function 月匹配合计(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal col As Long, _
    ByVal projectRow As Long, ByVal occ As Long, ByVal label As String) As String
    Dim plant As Worksheet
    Dim parts As String
    Dim n As Long
    Dim rowNum As Long
    Dim monthCol As Long
    Dim monthKey As String
    Dim project As Worksheet
    Dim key As String
    月匹配合计 = "0"
    If projectRow < 1 Or Len(label) = 0 Then Exit Function
    monthKey = 表头文本(ws, headerRow, col)
    If Len(monthKey) <> 7 Then Exit Function
    Set project = 找到项目表()
    key = ""
    If Not project Is Nothing Then key = 套键(project, projectRow)
    For Each plant In 本工作簿.Worksheets
        If Not 是分厂表(plant) Then GoTo NextPlant
        rowNum = 0
        If Not 厂别指向 Is Nothing Then
            If 厂别指向.Exists(plant.Name & "|" & CStr(projectRow) & "|" & label) Then
                rowNum = CLng(厂别指向(plant.Name & "|" & CStr(projectRow) & "|" & label))
            End If
        End If
        If rowNum < 1 And Len(key) > 0 Then rowNum = 厂别套中的行(plant, key, occ, label)
        monthCol = 同月列(plant, monthKey)
        If rowNum > 0 And monthCol > 0 Then
            If Len(parts) > 0 Then parts = parts & ","
            parts = parts & 引用表(plant.Name) & "!" & 列字母(monthCol) & rowNum
            n = n + 1
        End If
NextPlant:
    Next plant
    If n > 0 Then 月匹配合计 = "SUM(" & parts & ")"
End Function

Private Sub 准备厂别指向()
    Dim plant As Worksheet
    Set 厂别指向 = CreateObject("Scripting.Dictionary")
    For Each plant In 本工作簿.Worksheets
        If 是分厂表(plant) Then 收录厂别指向 plant
    Next plant
End Sub

Private Sub 收录厂别指向(ByVal plant As Worksheet)
    Dim project As Worksheet
    Dim header As Long
    Dim catCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim i As Long
    Dim span As Long
    Dim text As String
    Dim label As String
    Dim projRow As Long
    If plant Is Nothing Then Exit Sub
    Set project = 找到项目表()
    If project Is Nothing Then Exit Sub
    header = 找到表头(plant)
    catCol = 找到列(plant, header, "类别")
    If catCol = 0 Then catCol = 找到列(plant, header, "业务分类")
    If header < 1 Or catCol < 1 Then Exit Sub
    lastRow = plant.Cells(plant.Rows.Count, catCol).End(xlUp).Row
    span = 套跨度(plant)
    If span < 1 Then span = 1
    For r = header + 1 To lastRow
        text = 格子文字(plant.Cells(r, catCol))
        If 是停词(text) Then Exit For
        If Not 是销售起(text) Then GoTo NextStart
        projRow = 套首指向项目行(plant, r, catCol)
        If projRow < 1 Then GoTo NextStart
        For i = 0 To span - 1
            If r + i > lastRow Then Exit For
            label = 格子文字(plant.Cells(r + i, catCol))
            If Len(label) > 0 Then
                记入 厂别指向, plant.Name & "|" & CStr(projRow) & "|" & label, r + i
            End If
        Next i
NextStart:
    Next r
End Sub

Private Function 套首指向项目行(ByVal plant As Worksheet, ByVal rowNum As Long, ByVal catCol As Long) As Long
    Dim project As Worksheet
    Dim header As Long
    Dim titles As Variant
    Dim t As Long
    Dim col As Long
    Dim projRow As Long
    Set project = 找到项目表()
    If project Is Nothing Or rowNum < 1 Then Exit Function
    header = 找到表头(plant)
    titles = Array("项目号", "机种-DP/MRP", "客户", "配置")
    For t = LBound(titles) To UBound(titles)
        col = 找到列(plant, header, CStr(titles(t)))
        If col < 1 Or col >= catCol Then GoTo NextTitle
        projRow = 公式指向项目行(CStr(plant.Cells(rowNum, col).Formula), project.Name)
        If projRow > 0 Then
            套首指向项目行 = projRow
            Exit Function
        End If
NextTitle:
    Next t
End Function

Private Function 公式指向项目行(ByVal formula As String, ByVal projectName As String) As Long
    Dim t As String
    Dim bang As Long
    Dim sheetPart As String
    Dim addr As String
    Dim i As Long
    Dim digits As String
    Dim ch As String
    t = Replace$(formula, "$", "")
    t = Replace$(t, "'", "")
    t = Trim$(t)
    If Left$(t, 1) = "=" Then t = Mid$(t, 2)
    bang = InStr(t, "!")
    If bang < 2 Then Exit Function
    sheetPart = Left$(t, bang - 1)
    If StrComp(sheetPart, Replace$(projectName, "'", ""), vbTextCompare) <> 0 Then Exit Function
    addr = Mid$(t, bang + 1)
    If InStr(addr, ":") > 0 Then Exit Function
    i = 1
    Do While i <= Len(addr)
        ch = Mid$(addr, i, 1)
        If (ch >= "A" And ch <= "Z") Or (ch >= "a" And ch <= "z") Then
            i = i + 1
        Else
            Exit Do
        End If
    Loop
    Do While i <= Len(addr)
        ch = Mid$(addr, i, 1)
        If ch >= "0" And ch <= "9" Then
            digits = digits & ch
            i = i + 1
        Else
            Exit Do
        End If
    Loop
    If Len(digits) = 0 Or i <= Len(addr) Then Exit Function
    If Not IsNumeric(digits) Then Exit Function
    公式指向项目行 = CLng(digits)
End Function

Private Function 项目月引用(ByVal projectStart As Long, ByVal label As String, ByVal monthKey As String) As String
    Dim ws As Worksheet
    Dim rowNum As Long
    Dim col As Long
    Set ws = 找到项目表()
    If ws Is Nothing Or projectStart < 1 Then
        项目月引用 = "0"
        Exit Function
    End If
    rowNum = 项目套内行(ws, projectStart, label)
    col = 同月列(ws, monthKey)
    If rowNum <= 0 Or col <= 0 Then
        项目月引用 = "0"
    Else
        项目月引用 = 引用表(ws.Name) & "!" & 列字母(col) & rowNum
    End If
End Function

Private Function 项目套内行(ByVal ws As Worksheet, ByVal startRow As Long, ByVal label As String) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim text As String
    If startRow < 1 Or Len(label) = 0 Then Exit Function
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If catCol = 0 Then Exit Function
    lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    For r = startRow To lastUsed
        text = 格子文字(ws.Cells(r, catCol))
        If r > startRow And 是销售起(text) Then Exit Function
        If text = label Then
            项目套内行 = r
            Exit Function
        End If
    Next r
End Function

Private Function 项目引用(ByVal col As Long, ByVal projectRow As Long) As String
    Dim ws As Worksheet
    Set ws = 找到项目表()
    If ws Is Nothing Then
        项目引用 = "0"
    Else
        项目引用 = 引用表(ws.Name) & "!" & 列字母(col) & projectRow
    End If
End Function

Private Function 是差异行(ByVal label As String) As Boolean
    是差异行 = 名单含(配置差异, label)
End Function

Private Function 差异公式(ByVal ws As Worksheet, ByVal startRow As Long, ByVal col As Long, ByVal label As String) As String
    Dim catCol As Long
    Dim headerRow As Long
    Dim minuend As Long
    Dim subtrahend As Long
    Dim r As Long
    Dim text As String
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    minuend = 0
    subtrahend = 0
    For r = startRow To startRow + 套跨度(ws) - 1
        text = 格子文字(ws.Cells(r, catCol))
        If text = 差异被减(label) Then minuend = r
        If text = 差异减数(label) Then subtrahend = r
    Next r
    If minuend = 0 Or subtrahend = 0 Then Exit Function
    差异公式 = 列字母(col) & minuend & "-" & 列字母(col) & subtrahend
End Function

Private Function 月合计公式(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal excelRow As Long) As String
    Dim c As Long
    Dim firstCol As Long
    Dim lastCol As Long
    Dim last As Long
    last = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To last
        If 是月列(ws, headerRow, c) Then
            If firstCol = 0 Then firstCol = c
            lastCol = c
        End If
    Next c
    If firstCol = 0 Then Exit Function
    月合计公式 = "SUM(" & 列字母(firstCol) & excelRow & ":" & 列字母(lastCol) & excelRow & ")"
End Function

Private Function 厂别相加(ByVal key As String, ByVal occ As Long, ByVal label As String, ByVal monthKey As String) As String
    Dim ws As Worksheet
    Dim parts As String
    Dim n As Long
    Dim hit As Long
    Dim rowNum As Long
    Dim col As Long
    For Each ws In 本工作簿.Worksheets
        If 是分厂表(ws) Then
            rowNum = 厂别套中的行(ws, key, occ, label)
            col = 同月列(ws, monthKey)
            If rowNum > 0 And col > 0 Then
                If Len(parts) > 0 Then parts = parts & ","
                parts = parts & 引用表(ws.Name) & "!" & 列字母(col) & rowNum
                n = n + 1
            End If
        End If
    Next ws
    If n = 0 Then
        厂别相加 = "0"
    Else
        厂别相加 = "SUM(" & parts & ")"
    End If
End Function

Private Function 同月列(ByVal ws As Worksheet, ByVal monthKey As String) As Long
    Dim headerRow As Long
    Dim c As Long
    Dim lastCol As Long
    If Len(monthKey) <> 7 Then Exit Function
    headerRow = 找到表头(ws)
    If headerRow <= 0 Then Exit Function
    lastCol = 表头列数(ws)
    If lastCol < 1 Then lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
    For c = 1 To lastCol
        If 表头文本(ws, headerRow, c) = monthKey Then
            同月列 = c
            Exit Function
        End If
    Next c
End Function

Private Function 厂别套中的行(ByVal ws As Worksheet, ByVal key As String, ByVal occ As Long, ByVal label As String) As Long
    Dim idx As Object
    Dim k As String
    Set idx = 厂别行索引(ws)
    k = key & Chr$(1) & CStr(occ) & Chr$(1) & label
    If idx.Exists(k) Then 厂别套中的行 = CLng(idx(k))
End Function

' 返回套数组：行号从 1 起，列 1=键，列 2=同键第几套，列 3=项目表套首行。
' 套数、顺序、项目信息只认项目表。分厂多出来或对不上的套不补进来，月格再去分厂按同一套相加。
Private Function 收集套(ByRef suites() As Variant) As Long
    Dim order() As String
    Dim occs() As Long
    Dim rows() As Long
    Dim n As Long
    Dim ws As Worksheet
    Dim headerRow As Long
    Dim catCol As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim key As String
    Dim text As String
    Dim i As Long

    n = 0
    Set ws = 找到项目表()
    If ws Is Nothing Then
        收集套 = 0
        Exit Function
    End If
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow > 0 And catCol > 0 Then
        lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
        For r = headerRow + 1 To lastUsed
            text = 格子文字(ws.Cells(r, catCol))
            If 是销售起(text) Then
                key = 套键(ws, r)
                n = n + 1
                ReDim Preserve order(1 To n)
                ReDim Preserve occs(1 To n)
                ReDim Preserve rows(1 To n)
                order(n) = key
                occs(n) = 同键次数(order, occs, n - 1, key) + 1
                rows(n) = r
            End If
        Next r
    End If

    If n = 0 Then
        收集套 = 0
        Exit Function
    End If
    ReDim suites(1 To n, 1 To 3)
    For i = 1 To n
        suites(i, 1) = order(i)
        suites(i, 2) = occs(i)
        suites(i, 3) = rows(i)
    Next i
    收集套 = n
End Function

Private Function 本行次数(ByVal ws As Worksheet, ByVal headerRow As Long, ByVal catCol As Long, _
    ByVal rowNum As Long, ByVal key As String) As Long
    Dim idx As Object
    Set idx = 厂别行索引(ws)
    If idx.Exists("O|" & CStr(rowNum)) Then
        本行次数 = CLng(idx("O|" & CStr(rowNum)))
        Exit Function
    End If
    本行次数 = 1
End Function

Private Function 同键次数(ByRef order() As String, ByRef occs() As Long, ByVal n As Long, ByVal key As String) As Long
    Dim i As Long
    Dim m As Long
    For i = 1 To n
        If order(i) = key And occs(i) > m Then m = occs(i)
    Next i
    同键次数 = m
End Function

' 项目表每一套要去哪些厂。键是套首行行号。
Private Function 项目套要去的厂(ByVal project As Worksheet, ByRef order As Collection) As Object
    Dim want As Object
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim lastRow As Long
    Dim r As Long
    Dim endR As Long
    Dim text As String
    Dim cats As Variant
    Dim targets As Object
    Dim plants As Object
    Dim plant As Variant
    Set want = CreateObject("Scripting.Dictionary")
    Set order = New Collection
    Set 项目套要去的厂 = want
    headerRow = 找到表头(project)
    catCol = 找到列(project, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(project, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastCol = project.Cells(headerRow, project.Columns.Count).End(xlToLeft).Column
    lastRow = project.Cells(project.Rows.Count, catCol).End(xlUp).Row
    If lastRow <= headerRow Then Exit Function
    cats = 读列(project, catCol, headerRow + 1, lastRow)
    r = headerRow + 1
    Do While r <= lastRow
        text = 列项(cats, r - headerRow)
        If 是停词(text) Then Exit Do
        If 是销售起(text) Then
            endR = 下一套起始(cats, headerRow, r, lastRow) - 1
            If endR < r Then endR = r
            Set targets = 这套要去的厂(project, r, endR, catCol, headerRow, lastCol, text)
            Set plants = CreateObject("Scripting.Dictionary")
            For Each plant In targets.Keys
                记入 plants, CStr(plant), 1
            Next plant
            记入 want, CStr(r), plants
            order.Add r
            r = endR + 1
        Else
            r = r + 1
        End If
    Loop
End Function

Private Sub 增减分厂套(ByVal project As Worksheet, ByVal want As Object, ByVal order As Collection, _
    ByVal placed As Object, ByRef added As Long, ByRef removed As Long, ByRef missing As String)
    Dim ws As Worksheet
    Dim seen As Object
    Dim plants As Object
    Dim onSheet As Object
    Dim plant As Variant
    Dim item As Variant
    Dim key As Variant
    Dim starts() As Long
    Dim delRows() As Long
    Dim delEnds() As Long
    Dim n As Long
    Dim nDel As Long
    Dim i As Long
    Dim src As Long
    Dim base As String
    Dim headerRow As Long
    Dim catCol As Long
    Dim lastCol As Long
    Dim firstNew As Long
    Dim at As Long
    Dim items As Collection
    Dim bits() As String
    added = 0
    removed = 0
    missing = ""
    Set seen = CreateObject("Scripting.Dictionary")
    If Not want Is Nothing Then
        For Each key In want.Keys
            Set plants = want(key)
            For Each plant In plants.Keys
                If Not seen.Exists(CStr(plant)) Then
                    记入 seen, CStr(plant), 1
                    Set ws = Nothing
                    On Error Resume Next
                    Set ws = 本工作簿.Worksheets(CStr(plant))
                    On Error GoTo 0
                    If ws Is Nothing Then missing = missing & " " & CStr(plant)
                End If
            Next plant
        Next key
    End If
    For Each ws In 本工作簿.Worksheets
        If Not 是分厂表(ws) Then GoTo NextPlantSheet
        base = 厂别本名(ws.Name)
        headerRow = 找到表头(ws)
        catCol = 找到列(ws, headerRow, "类别")
        If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
        If headerRow <= 0 Or catCol = 0 Then GoTo NextPlantSheet
        列出套起始 ws, starts, n
        If n = 0 Then
            If StrComp(Trim$(ws.Name), base, vbTextCompare) = 0 Then
                Set items = 这一厂的套(want, order, base)
                If items.Count > 0 Then
                    lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
                    added = added + 写入厂内套(ws, project, items, catCol, headerRow, lastCol)
                    只写起始行 = 0
                    写分厂公式 ws
                    For Each item In items
                        bits = Split(CStr(item), "|")
                        If UBound(bits) >= 0 Then 记入 placed, CStr(CLng(bits(0))), 1
                    Next item
                End If
            End If
            GoTo NextPlantSheet
        End If
        nDel = 0
        Set onSheet = CreateObject("Scripting.Dictionary")
        For i = 1 To n
            src = 公式指向行(ws, starts(i), catCol)
            If src > 0 Then
                If want.Exists(CStr(src)) Then
                    Set plants = want(CStr(src))
                    If plants.Exists(base) Then
                        记入 placed, CStr(src), 1
                        记入 onSheet, CStr(src), 1
                        GoTo NextKeep
                    End If
                End If
            End If
            nDel = nDel + 1
            ReDim Preserve delRows(1 To nDel)
            ReDim Preserve delEnds(1 To nDel)
            delRows(nDel) = starts(i)
            ' 按下一套起点收口，不用固定套跨度，避免多删吃掉后面套的数据
            If i < n Then
                delEnds(nDel) = starts(i + 1) - 1
            Else
                delEnds(nDel) = 套末行(ws, starts(i), 0)
            End If
NextKeep:
        Next i
        If nDel > 0 Then
            删掉这些套 ws, delRows, delEnds, nDel
            removed = removed + nDel
        End If
        If StrComp(Trim$(ws.Name), base, vbTextCompare) <> 0 Then GoTo NextPlantSheet
        firstNew = 0
        If Not order Is Nothing Then
            For Each item In order
                src = CLng(item)
                If want.Exists(CStr(src)) Then
                    Set plants = want(CStr(src))
                    If plants.Exists(base) Then
                        If Not onSheet.Exists(CStr(src)) Then
                            lastCol = ws.Cells(headerRow, ws.Columns.Count).End(xlToLeft).Column
                            at = 追加厂内套(ws, project, src, catCol, headerRow, lastCol)
                            If at > 0 Then
                                If firstNew = 0 Then firstNew = at
                                记入 placed, CStr(src), 1
                                记入 onSheet, CStr(src), 1
                                added = added + 1
                            End If
                        End If
                    End If
                End If
            Next item
        End If
        If firstNew > 0 Then
            只写起始行 = firstNew
            写分厂公式 ws
            只写起始行 = 0
        End If
NextPlantSheet:
    Next ws
End Sub

Private Function 这一厂的套(ByVal want As Object, ByVal order As Collection, ByVal base As String) As Collection
    Dim items As Collection
    Dim item As Variant
    Dim plants As Object
    Dim src As Long
    Set items = New Collection
    Set 这一厂的套 = items
    If want Is Nothing Or order Is Nothing Or Len(base) = 0 Then Exit Function
    For Each item In order
        src = CLng(item)
        If want.Exists(CStr(src)) Then
            Set plants = want(CStr(src))
            If plants.Exists(base) Then items.Add CStr(src) & "|" & CStr(src) & "|" & base
        End If
    Next item
End Function


Private Sub 列出套起始(ByVal ws As Worksheet, ByRef starts() As Long, ByRef n As Long)
    Dim headerRow As Long
    Dim catCol As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim text As String
    n = 0
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Sub
    lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    For r = headerRow + 1 To lastUsed
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Then Exit For
        If 是销售起(text) Then
            n = n + 1
            ReDim Preserve starts(1 To n)
            starts(n) = r
        End If
    Next r
End Sub

' 按每套起止行删。从下往上删，避免行号错位。
' ends 必须是删之前算好的末行；不要再用固定套跨度，配置行数和表上实际间隔不一致时会吃掉后面套。
Private Sub 删掉这些套(ByVal ws As Worksheet, ByRef rows() As Long, ByRef ends() As Long, ByVal n As Long)
    Dim i As Long
    Dim j As Long
    Dim tmp As Long
    Dim a As Long
    Dim b As Long
    If n < 1 Then Exit Sub
    For i = 1 To n - 1
        For j = i + 1 To n
            If rows(j) > rows(i) Then
                tmp = rows(i)
                rows(i) = rows(j)
                rows(j) = tmp
                tmp = ends(i)
                ends(i) = ends(j)
                ends(j) = tmp
            End If
        Next j
    Next i
    For i = 1 To n
        a = rows(i)
        b = ends(i)
        If b < a Then b = a
        解开区域合并 ws, a, b, 1, 80
        ws.Rows(CStr(a) & ":" & CStr(b)).Delete
    Next i
    清表缓存 ws
End Sub

' 一套从 startR 到下一套前一行，或到停词/返修前。nextStart>startR 时直接用它。
Private Function 套末行(ByVal ws As Worksheet, ByVal startR As Long, ByVal nextStart As Long) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim deptCol As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim text As String
    Dim span As Long
    If nextStart > startR Then
        套末行 = nextStart - 1
        Exit Function
    End If
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Or startR < 1 Then
        span = 套跨度(ws)
        If span < 1 Then span = 1
        套末行 = startR + span - 1
        Exit Function
    End If
    deptCol = 找到列(ws, headerRow, "部门")
    lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    span = 套跨度(ws)
    If span < 1 Then span = 1
    套末行 = startR + span - 1
    For r = startR + 1 To lastUsed
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Then
            套末行 = r - 1
            Exit Function
        End If
        If deptCol > 0 Then
            If 行含返修标记(ws, r, catCol, deptCol) Then
                套末行 = r - 1
                Exit Function
            End If
        End If
        If 是销售起(text) Then
            套末行 = r - 1
            Exit Function
        End If
    Next r
    If lastUsed >= startR Then 套末行 = lastUsed
End Function

Private Function 套插入行(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim text As String
    Dim lastStart As Long
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    lastStart = 0
    For r = headerRow + 1 To lastUsed
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Then
            套插入行 = r
            Exit Function
        End If
        If 是销售起(text) Then lastStart = r
    Next r
    If lastStart > 0 Then
        套插入行 = lastStart + 套跨度(ws)
    Else
        套插入行 = headerRow + 1
        If 配置数据起 > 套插入行 Then 套插入行 = 配置数据起
    End If
End Function

Private Function 最后一套起始(ByVal ws As Worksheet) As Long
    Dim headerRow As Long
    Dim catCol As Long
    Dim r As Long
    Dim lastUsed As Long
    Dim text As String
    headerRow = 找到表头(ws)
    catCol = 找到列(ws, headerRow, "类别")
    If catCol = 0 Then catCol = 找到列(ws, headerRow, "业务分类")
    If headerRow <= 0 Or catCol = 0 Then Exit Function
    lastUsed = ws.Cells(ws.Rows.Count, catCol).End(xlUp).Row
    For r = headerRow + 1 To lastUsed
        text = 格子文字(ws.Cells(r, catCol))
        If 是停词(text) Then Exit For
        If 是销售起(text) Then 最后一套起始 = r
    Next r
End Function

Private Function 追加厂内套(ByVal ws As Worksheet, ByVal project As Worksheet, ByVal startR As Long, _
    ByVal catCol As Long, ByVal headerRow As Long, ByVal lastCol As Long) As Long
    Dim span As Long
    Dim insertAt As Long
    Dim prev As Long
    Dim i As Long
    Dim plantCat As Long
    span = 套跨度(ws)
    If span < 1 Or startR < 1 Then Exit Function
    plantCat = 表上类别列(ws, headerRow)
    If plantCat < 1 Then plantCat = catCol
    insertAt = 套插入行(ws)
    If insertAt < 1 Then Exit Function
    prev = 最后一套起始(ws)
    If prev > 0 Then
        ws.Rows(CStr(prev) & ":" & CStr(prev + span - 1)).Copy
        ws.Rows(insertAt).Insert Shift:=xlDown
        Application.CutCopyMode = False
    Else
        ws.Rows(CStr(insertAt) & ":" & CStr(insertAt + span - 1)).Insert Shift:=xlDown
    End If
    For i = 0 To span - 1
        ws.Cells(insertAt + i, plantCat).Value = 第几个(配置套, i)
    Next i
    链项目信息 ws, project, insertAt, insertAt + span - 1, plantCat, startR
    清表缓存 ws
    追加厂内套 = insertAt
End Function


Private Function 套键(ByVal ws As Worksheet, ByVal rowNum As Long) As String
    Dim pack As Object
    Dim cacheKey As String
    Dim headerRow As Long
    Dim c As Long
    Dim title As String
    Dim parts As String
    Set pack = 表包(ws)
    cacheKey = "P" & CStr(rowNum)
    If pack.Exists(cacheKey) Then
        套键 = CStr(pack(cacheKey))
        Exit Function
    End If
    headerRow = 找到表头(ws)
    For c = 1 To 40
        title = 表头文本(ws, headerRow, c)
        If 是套键列(ws, title) Then
            parts = parts & "|" & 格子文字(ws.Cells(rowNum, c))
        End If
    Next c
    If parts = "" Or parts = "||||" Then parts = "|row" & rowNum
    记入 pack, cacheKey, parts
    套键 = parts
End Function

Private Function 引用表(ByVal name As String) As String
    引用表 = "'" & Replace(name, "'", "''") & "'"
End Function

Private Sub 解开区域合并(ByVal ws As Worksheet, ByVal r1 As Long, ByVal r2 As Long, ByVal c1 As Long, ByVal c2 As Long)
    Dim cell As Range
    Dim seen As String
    For Each cell In ws.Range(ws.Cells(r1, c1), ws.Cells(r2, c2))
        If cell.MergeCells Then
            If InStr(1, seen, cell.MergeArea.Address & ";") = 0 Then
                seen = seen & cell.MergeArea.Address & ";"
                cell.MergeArea.UnMerge
            End If
        End If
    Next cell
End Sub

Private Function 改年度耗时(ByVal secVer As Single, ByVal secCfg As Single, _
        ByVal secCopy As Single, ByVal secLayout As Single, ByVal secFormula As Single, _
        ByVal tAll As Single, ByVal 有改表 As Boolean) As String
    Dim line As String
    line = "【耗时】核对=" & Format$(secVer, "0.0") & "s｜读配置=" & Format$(secCfg, "0.0") & "s"
    If 有改表 Then
        line = line & "｜复制=" & Format$(secCopy, "0.0") & "s｜重排=" & Format$(secLayout, "0.0") _
            & "s｜公式=" & Format$(secFormula, "0.0") & "s"
    End If
    line = line & "｜共" & Format$(格式耗时秒(tAll), "0.0") & "s"
    改年度耗时 = line
End Function

' 按配置年窗改表。旧表改名为「旧_原名」，新表仍用原名。先复制全部新表，再一张一张重排、一张一张改公式。
Private Sub 一键改年度实现()
    Dim ws As Worksheet
    Dim src As Worksheet
    Dim dest As Worksheet
    Dim todo As Collection
    Dim names As Object
    Dim maps As Object
    Dim existed As Boolean
    Dim existedOld As Boolean
    Dim destName As Variant
    Dim newName As String
    Dim tempName As String
    Dim oldName As String
    Dim origName As String
    Dim made As Long
    Dim oldCalc As XlCalculation
    Dim kill As Collection
    Dim killName As Variant
    Dim tAll As Single
    Dim t0 As Single
    Dim tSheet As Single
    Dim secVer As Single
    Dim secCfg As Single
    Dim secCopy As Single
    Dim secLayout As Single
    Dim secFormula As Single
    Dim 分表耗时 As String
    Dim 当前步 As String
    Dim 当前表 As String
    Dim errN As Long
    Dim errD As String
    Dim failMsg As String
    Dim leftNew As String
    Dim 耗时行 As String
    Dim beforeNames As Object
    Dim beforeCount As Long
    Dim nSheet As Long
    If 状态让出中 Then Exit Sub
    If Not 本地改年度可用() Then Exit Sub
    tAll = Timer
    t0 = Timer
    If Not 宏是最新("一键改年度") Then Exit Sub
    secVer = 格式耗时秒(t0)
    t0 = Timer
    If Not 读取配置(True) Then Exit Sub
    secCfg = 上次配置读取秒
    If secCfg <= 0 Then secCfg = 格式耗时秒(t0)
    耗时行 = 改年度耗时(secVer, secCfg, 0, 0, 0, tAll, False)
    本次月版本 = 规范年月(配置生效月)
    If Len(本次月版本) = 0 Then 本次月版本 = "2027-01"
    准备快查
    Set todo = New Collection
    existed = False
    existedOld = False
    For Each ws In 本工作簿.Worksheets
        If Right$(ws.Name, Len("_新年度")) = "_新年度" Then
            existed = True
        ElseIf 年度是旧表名(ws.Name) Then
            origName = Mid$(Trim$(ws.Name), 3)
            If Len(origName) > 0 Then
                If origName = "项目" Or origName = "项目汇总" Or 名单含(配置项目表, origName) _
                    Or 是配置厂(origName) Or 是集团汇总表(origName) Then
                    existedOld = True
                    If Not 年度名单有(todo, origName) Then todo.Add origName
                End If
            End If
        ElseIf Not 是五百零一表(ws) Then
            If 是项目表(ws) Or 是分厂表(ws) Or 是集团汇总表(ws.Name) Then
                If Not 年度名单有(todo, ws.Name) Then todo.Add ws.Name
            End If
        End If
    Next ws
    If todo.Count < 1 Then
        弹出 改年度耗时(secVer, secCfg, 0, 0, 0, tAll, False) & vbCrLf & vbCrLf _
            & "没有可改年度的项目表、厂别表或集团汇总。", vbInformation, "一键改年度"
        Exit Sub
    End If
    If existedOld Then
        If MsgBox(改年度耗时(secVer, secCfg, 0, 0, 0, tAll, False) & vbCrLf & vbCrLf _
                & "已经有「旧_原名」表。覆盖现在的原名表，从旧表再改一次年度？", vbYesNo + vbQuestion, "一键改年度") <> vbYes Then Exit Sub
        Application.DisplayAlerts = False
        For Each destName In todo
            origName = CStr(destName)
            oldName = 年度旧名(origName)
            If 年度有表(oldName) Then
                If 年度有表(origName) Then 年度工作表(origName).Delete
                年度工作表(oldName).Name = origName
            End If
        Next destName
        Application.DisplayAlerts = True
        准备快查
    End If
    If existed Then
        If MsgBox(改年度耗时(secVer, secCfg, 0, 0, 0, tAll, False) & vbCrLf & vbCrLf _
                & "发现上次留下的「_新年度」表。删掉这些表再改年度？", vbYesNo + vbQuestion, "一键改年度") <> vbYes Then Exit Sub
        Set kill = New Collection
        For Each ws In 本工作簿.Worksheets
            If Right$(ws.Name, Len("_新年度")) = "_新年度" Then kill.Add ws.Name
        Next ws
        Application.DisplayAlerts = False
        For Each killName In kill
            年度工作表(CStr(killName)).Delete
        Next killName
        Application.DisplayAlerts = True
        准备快查
    End If
    Set kill = New Collection
    For Each ws In 本工作簿.Worksheets
        If 年度是复制残留名(ws.Name, todo) Then kill.Add ws.Name
    Next ws
    If kill.Count > 0 Then
        If MsgBox(耗时行 & vbCrLf & vbCrLf & "发现上次复制留下的表，例如「项目 (2)」。删掉这些表再改年度？", _
                vbYesNo + vbQuestion, "一键改年度") <> vbYes Then Exit Sub
        Application.DisplayAlerts = False
        For Each killName In kill
            年度工作表(CStr(killName)).Delete
        Next killName
        Application.DisplayAlerts = True
        准备快查
    End If
    On Error GoTo Clean
    oldCalc = Application.Calculation
    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    Set names = CreateObject("Scripting.Dictionary")
    Set maps = CreateObject("Scripting.Dictionary")
    改年度失败位置 = ""
    改年度失败原公式 = ""
    改年度失败新公式 = ""
    改年度失败日志 = ""
    本工作簿.Activate
    开始进度 "一键改年度", todo.Count * 3
    t0 = Timer
    当前步 = "复制原表"
    For Each destName In todo
        Set src = 年度工作表(CStr(destName))
        origName = src.Name
        当前表 = origName
        tempName = origName & "_新年度"
        If Len(tempName) > 31 Then tempName = Left$(origName, 31 - Len("_新年度")) & "_新年度"
        oldName = 年度旧名(origName)
        进度说 origName & " · 复制"
        beforeCount = 本工作簿.Worksheets.Count
        Set beforeNames = 年度当前表名()
        src.Copy After:=src
        If 本工作簿.Worksheets.Count < beforeCount + 1 Then
            Set dest = ActiveSheet
            If dest Is Nothing Then
                Err.Raise vbObjectError + 706, , "复制「" & origName & "」后找不到新表。"
            End If
            If Not dest.Parent Is 本工作簿 Then
                dest.Move After:=本工作簿.Worksheets(本工作簿.Worksheets.Count)
            End If
        End If
        Set dest = 年度新出现的表(beforeNames)
        If dest Is Nothing Then
            Err.Raise vbObjectError + 706, , "复制「" & origName & "」后找不到新表。"
        End If
        dest.Name = tempName
        If StrComp(dest.Name, tempName, vbTextCompare) <> 0 Then
            Err.Raise vbObjectError + 707, , "新表没改成「" & tempName & "」，现在是「" & dest.Name & "」。"
        End If
        src.Name = oldName
        If StrComp(src.Name, oldName, vbTextCompare) <> 0 Then
            Err.Raise vbObjectError + 707, , "旧表没改成「" & oldName & "」，现在是「" & src.Name & "」。"
        End If
        dest.Name = origName
        If StrComp(dest.Name, origName, vbTextCompare) <> 0 Then
            Err.Raise vbObjectError + 707, , "新表没改成「" & origName & "」，现在是「" & dest.Name & "」。"
        End If
        names.Add origName, origName
        清表缓存 dest
        进度一步 origName & " 复制完成"
    Next destName
    secCopy = 格式耗时秒(t0)
    t0 = Timer
    当前步 = "按年窗重排"
    nSheet = 0
    For Each destName In todo
        nSheet = nSheet + 1
        origName = CStr(destName)
        Set src = 年度工作表(年度旧名(origName))
        Set dest = 年度工作表(origName)
        当前表 = origName
        进度说 CStr(nSheet) & "/" & CStr(todo.Count) & " · " & origName & " · 按年窗重排"
        tSheet = Timer
        按年窗重排一张表 src, dest, 是项目表(dest)
        maps.Add origName, 年度列对照(src, dest)
        made = made + 1
        If Len(分表耗时) > 0 Then 分表耗时 = 分表耗时 & "；"
        分表耗时 = 分表耗时 & origName & "=" & Format$(格式耗时秒(tSheet), "0.0") & "s"
        清表缓存 src
        清表缓存 dest
        进度一步 origName & " 重排完成"
    Next destName
    secLayout = 格式耗时秒(t0)
    t0 = Timer
    当前步 = "改公式"
    nSheet = 0
    For Each destName In todo
        nSheet = nSheet + 1
        origName = CStr(destName)
        Set src = 年度工作表(年度旧名(origName))
        Set dest = 年度工作表(origName)
        当前表 = origName
        进度说 CStr(nSheet) & "/" & CStr(todo.Count) & " · " & origName & " · 改公式"
        改年度表公式 dest, src, names, maps
        改年度失败位置 = ""
        改年度失败原公式 = ""
        改年度失败新公式 = ""
        If 是分厂表(dest) Then 写年度分厂周公式 dest, names
        If Not 是项目表(dest) Then 补年度月合计和Total dest
        清表缓存 src
        清表缓存 dest
        进度一步 origName & " 公式完成"
    Next destName
    secFormula = 格式耗时秒(t0)
    结束进度
    Application.Calculation = oldCalc
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    弹出 改年度耗时(secVer, secCfg, secCopy, secLayout, secFormula, tAll, True) _
        & vbCrLf & "各表重排：" & 分表耗时 _
        & vbCrLf & vbCrLf & "【结果】已改 " & CStr(made) & " 张表。新表仍是原名，旧表改成「旧_原名」。", _
        vbInformation, "一键改年度"
    Exit Sub
Clean:
    errN = Err.Number
    errD = Err.Description
    结束进度
    Application.DisplayAlerts = True
    Application.EnableEvents = True
    Application.ScreenUpdating = True
    On Error Resume Next
    Application.Calculation = oldCalc
    leftNew = ""
    For Each ws In 本工作簿.Worksheets
        If Right$(ws.Name, Len("_新年度")) = "_新年度" Or 年度是旧表名(ws.Name) Then
            If Len(leftNew) > 0 Then leftNew = leftNew & "、"
            leftNew = leftNew & ws.Name
        End If
    Next ws
    On Error GoTo 0
    failMsg = 改年度耗时(secVer, secCfg, secCopy, secLayout, secFormula, tAll, True) _
        & vbCrLf & vbCrLf & "一键改年度没有做完。"
    If Len(当前步) > 0 Then failMsg = failMsg & vbCrLf & "做到：" & 当前步
    If Len(当前表) > 0 Then failMsg = failMsg & vbCrLf & "当前表：" & 当前表
    If Len(最后一步) > 0 Then failMsg = failMsg & vbCrLf & "进度：" & 最后一步
    failMsg = failMsg & vbCrLf & "错误号：" & CStr(errN)
    If Len(errD) > 0 Then
        failMsg = failMsg & vbCrLf & "说明：" & errD
    Else
        failMsg = failMsg & vbCrLf & "说明：Excel 没有给出具体原因。"
    End If
    failMsg = failMsg & vbCrLf & "旧表内容没有改列。"
    If Len(改年度失败位置) > 0 Then failMsg = failMsg & vbCrLf & "失败格子：" & 改年度失败位置
    If Len(改年度失败原公式) > 0 Then failMsg = failMsg & vbCrLf & "原公式：" & 年度公式摘要(改年度失败原公式)
    If Len(改年度失败新公式) > 0 Then failMsg = failMsg & vbCrLf & "改后公式：" & 年度公式摘要(改年度失败新公式)
    写改年度失败日志 failMsg
    If Len(改年度失败日志) > 0 Then failMsg = failMsg & vbCrLf & "日志：" & 改年度失败日志
    If Len(leftNew) > 0 Then
        failMsg = failMsg & vbCrLf & "已经出现的表：" & leftNew & "。再跑一次可选择从旧表再改。"
    End If
    弹出 failMsg, vbExclamation, "一键改年度"
End Sub

Private Sub 按年窗重排一张表(ByVal src As Worksheet, ByVal dest As Worksheet, ByVal 是项目 As Boolean)
    Dim header As Long
    Dim lastCol As Long
    Dim c As Long
    Dim title As String
    Dim y As Long
    Dim years As Collection
    Dim yi As Long
    Dim mm As Long
    Dim w As Long
    Dim want As String
    Dim found As Long
    Dim insertAt As Long
    Dim sample As Long
    Dim runStart As Long
    Dim runEnd As Long
    Dim lastRow As Long
    header = 找到表头(dest)
    If header < 1 Then header = 找到表头(src)
    If header < 1 Then
        Err.Raise vbObjectError + 701, , "「" & dest.Name & "」找不到表头，没法按年窗重排。"
    End If
    年度表先摊开 dest
    清表缓存 dest
    lastRow = 年度末行(dest, header)
    If 是项目 Then
        Set years = 本次项目年列表()
    Else
        Set years = 本次分厂年列表()
    End If
    lastCol = 年度末列(dest, header)
    If lastCol < 1 Then lastCol = 1
    runEnd = 0
    For c = lastCol To 1 Step -1
        If 年度列该去掉(dest, header, c, 是项目, years) Then
            If runEnd = 0 Then runEnd = c
            runStart = c
        ElseIf runEnd > 0 Then
            dest.Range(dest.Columns(runStart), dest.Columns(runEnd)).Delete
            runEnd = 0
        End If
    Next c
    If runEnd > 0 Then dest.Range(dest.Columns(runStart), dest.Columns(runEnd)).Delete
    清表缓存 dest
    If Not 是项目 Then
        For yi = 1 To years.Count
            y = CLng(years(yi))
            For mm = 1 To 12
                want = 月表头规范字(y, mm)
                found = 年度表头列(dest, header, want)
                If found < 1 Then
                    insertAt = 年度月列插入位(dest, header, want)
                    If insertAt < 1 Then insertAt = 1
                    dest.Columns(insertAt).Insert
                    sample = 年度样例月列(dest, header)
                    If sample > 0 Then
                        dest.Range(dest.Cells(1, sample), dest.Cells(lastRow, sample)).Copy dest.Cells(1, insertAt)
                    End If
                    dest.Cells(header, insertAt).Value = want
                    If lastRow > header Then
                        dest.Range(dest.Cells(header + 1, insertAt), dest.Cells(lastRow, insertAt)).ClearContents
                    End If
                    清表缓存 dest
                End If
            Next mm
        Next yi
    End If
    For yi = 1 To years.Count
        y = CLng(years(yi))
        For mm = 1 To 12
            For w = 0 To 3
                want = 周表头规范字(y, mm, 周序日(w))
                found = 年度表头列(dest, header, want)
                If found < 1 Then
                    insertAt = 年度周列插入位(dest, header, want)
                    If insertAt < 1 Then insertAt = 1
                    dest.Columns(insertAt).Insert
                    sample = 年度样例周列(dest, header)
                    If sample > 0 Then
                        dest.Range(dest.Cells(1, sample), dest.Cells(lastRow, sample)).Copy dest.Cells(1, insertAt)
                    End If
                    dest.Cells(header, insertAt).Value = want
                    If lastRow > header Then
                        dest.Range(dest.Cells(header + 1, insertAt), dest.Cells(lastRow, insertAt)).ClearContents
                    End If
                    清表缓存 dest
                End If
            Next w
        Next mm
    Next yi
    Application.CutCopyMode = False
End Sub

' 新表上的筛选、隐藏列会挡住按表头删列插列。只摊开新表行界列界内，旧表不动。
Private Sub 年度表先摊开(ByVal ws As Worksheet)
    Dim header As Long
    Dim lastCol As Long
    Dim lastRow As Long
    If ws Is Nothing Then Exit Sub
    On Error Resume Next
    If ws.FilterMode Then ws.ShowAllData
    If ws.AutoFilterMode Then ws.AutoFilterMode = False
    header = 找到表头(ws)
    lastCol = 年度末列(ws, header)
    lastRow = 年度末行(ws, header)
    If lastCol < 1 Then lastCol = 1
    If lastRow < 1 Then lastRow = 1
    ws.Range(ws.Columns(1), ws.Columns(lastCol)).Hidden = False
    ws.Range(ws.Rows(1), ws.Rows(lastRow)).Hidden = False
    Err.Clear
    On Error GoTo 0
End Sub

Private Function 年度列该去掉(ByVal ws As Worksheet, ByVal header As Long, ByVal col As Long, _
    ByVal 是项目 As Boolean, ByVal years As Collection) As Boolean
    Dim kind As Long
    Dim y As Long
    Dim m As Long
    Dim d As Long
    kind = 年度表头种类(ws, header, col, y, m, d)
    If kind = 1 Then
        年度列该去掉 = 是项目 Or Not 年在配置里(years, y)
        Exit Function
    End If
    If kind = 2 Then
        年度列该去掉 = (y < 1 Or Not 年在配置里(years, y))
    End If
End Function

Private Function 年度表头列(ByVal ws As Worksheet, ByVal header As Long, ByVal want As String) As Long
    Dim lastCol As Long
    Dim c As Long
    Dim title As String
    lastCol = 年度末列(ws, header)
    For c = 1 To lastCol
        title = 表头文本(ws, header, c)
        If title = want Then
            年度表头列 = c
            Exit Function
        End If
        If 文本是周列(want) And 文本是周列(title) Then
            If 周列年(title) = 周列年(want) And 周所属月(title) = 周所属月(want) Then
                If 周第几(title) = 周第几(want) Then
                    年度表头列 = c
                    Exit Function
                End If
            End If
        End If
    Next c
End Function

Private Function 年度月列插入位(ByVal ws As Worksheet, ByVal header As Long, ByVal want As String) As Long
    Dim lastCol As Long
    Dim c As Long
    Dim title As String
    Dim totalCol As Long
    lastCol = 年度末列(ws, header)
    totalCol = 找到列(ws, header, 配置分厂合计名)
    If totalCol < 1 Then totalCol = 找到列(ws, header, "Total")
    For c = 1 To lastCol
        title = 表头文本(ws, header, c)
        If 文本是月列(title) And title > want Then
            年度月列插入位 = c
            Exit Function
        End If
    Next c
    If totalCol > 0 Then
        年度月列插入位 = totalCol
    Else
        年度月列插入位 = lastCol + 1
    End If
End Function

Private Function 年度周列插入位(ByVal ws As Worksheet, ByVal header As Long, ByVal want As String) As Long
    Dim lastCol As Long
    Dim c As Long
    Dim title As String
    lastCol = 年度末列(ws, header)
    For c = 1 To lastCol
        title = 表头文本(ws, header, c)
        If 文本是周列(title) Then
            If 周所属月(title) > 周所属月(want) Or (周所属月(title) = 周所属月(want) And 周第几(title) > 周第几(want)) Then
                年度周列插入位 = c
                Exit Function
            End If
        End If
    Next c
    年度周列插入位 = lastCol + 1
End Function

Private Function 年度样例月列(ByVal ws As Worksheet, ByVal header As Long) As Long
    Dim lastCol As Long
    Dim c As Long
    lastCol = 年度末列(ws, header)
    For c = 1 To lastCol
        If 文本是月列(表头文本(ws, header, c)) Then
            年度样例月列 = c
            Exit Function
        End If
    Next c
End Function

Private Function 年度样例周列(ByVal ws As Worksheet, ByVal header As Long) As Long
    Dim lastCol As Long
    Dim c As Long
    lastCol = 年度末列(ws, header)
    For c = 1 To lastCol
        If 文本是周列(表头文本(ws, header, c)) Then
            年度样例周列 = c
            Exit Function
        End If
    Next c
End Function

Private Sub 从源表按表头抄格(ByVal src As Worksheet, ByVal dest As Worksheet, ByVal header As Long)
    Dim lastRow As Long
    Dim lastSrc As Long
    Dim lastDst As Long
    Dim c As Long
    Dim destCol As Long
    Dim r As Long
    Dim title As String
    Dim srcTitle As String
    lastRow = 年度末行(src, header)
    If lastRow < header Then lastRow = header
    lastSrc = 年度末列(src, header)
    lastDst = 年度末列(dest, header)
    For c = 1 To lastDst
        title = 表头格现字(dest.Cells(header, c))
        If Len(title) = 0 Then GoTo NextDest
        destCol = 0
        For r = 1 To lastSrc
            srcTitle = 表头格现字(src.Cells(header, r))
            If srcTitle = title Then
                destCol = r
                Exit For
            End If
            If 文本是周列(title) And 文本是周列(srcTitle) Then
                If 周列年(srcTitle) = 周列年(title) And 周所属月(srcTitle) = 周所属月(title) Then
                    If 周第几(srcTitle) = 周第几(title) Then
                        destCol = r
                        Exit For
                    End If
                End If
            End If
        Next r
        If destCol < 1 Then GoTo NextDest
        If destCol = c Then
            ' 列位置没变时仍按源表重写一遍，后面再改公式。
        End If
        dest.Range(dest.Cells(1, c), dest.Cells(lastRow, c)).ClearContents
        src.Range(src.Cells(1, destCol), src.Cells(lastRow, destCol)).Copy dest.Cells(1, c)
NextDest:
    Next c
    Application.CutCopyMode = False
End Sub

Private Function 年度列对照(ByVal src As Worksheet, ByVal dest As Worksheet) As Object
    Dim bag As Object
    Dim header As Long
    Dim lastSrc As Long
    Dim c As Long
    Dim title As String
    Dim destCol As Long
    Dim destHeader As Long
    Set bag = CreateObject("Scripting.Dictionary")
    header = 找到表头(src)
    destHeader = 找到表头(dest)
    If header < 1 Or destHeader < 1 Then
        Err.Raise vbObjectError + 705, , "「" & src.Name & "」重排后找不到表头，没法对列。"
    End If
    lastSrc = 年度末列(src, header)
    For c = 1 To lastSrc
        title = 表头文本(src, header, c)
        If Len(title) = 0 Then GoTo NextMap
        destCol = 年度表头列(dest, destHeader, title)
        If destCol < 1 And 文本是周列(title) Then destCol = 年度表头列(dest, destHeader, 周表头规范字(周列年(title), CLng(Mid$(周所属月(title), 6, 2)), 周序日(周第几(title))))
        If destCol > 0 Then bag.Add CStr(c), destCol
NextMap:
    Next c
    Set 年度列对照 = bag
End Function

Private Function 周第几(ByVal text As String) As Long
    Dim key As String
    Dim dd As Long
    key = 周所属月(text)
    If Len(key) <> 7 Then Exit Function
    dd = CLng(Mid$(text, InStrRev(text, "/") + 1))
    Select Case dd
        Case 1: 周第几 = 0
        Case 8: 周第几 = 1
        Case 15: 周第几 = 2
        Case 22: 周第几 = 3
        Case Else: 周第几 = 0
    End Select
End Function

Private Sub 写年度分厂周公式(ByVal dest As Worksheet, ByVal names As Object)
    Dim proj As Worksheet
    Dim key As Variant
    Dim projName As String
    If dest Is Nothing Or names Is Nothing Then Exit Sub
    If Not 配置项目表 Is Nothing Then
        For Each key In 配置项目表
            If names.Exists(CStr(key)) Then
                projName = CStr(names(CStr(key)))
                Exit For
            End If
        Next key
    End If
    If Len(projName) = 0 And names.Exists("项目") Then projName = CStr(names("项目"))
    If Len(projName) = 0 And names.Exists("项目汇总") Then projName = CStr(names("项目汇总"))
    If Len(projName) = 0 Then Exit Sub
    On Error Resume Next
    Set proj = 年度工作表(projName)
    On Error GoTo 0
    If proj Is Nothing Then Exit Sub
    写套内周公式 dest, proj, 年度末行(dest, 找到表头(dest)), 年度末列(dest, 找到表头(dest))
End Sub

Private Function 年度格子可写(ByVal cell As Range) As Boolean
    If cell Is Nothing Then Exit Function
    If cell.MergeCells Then
        If cell.Address <> cell.MergeArea.Cells(1, 1).Address Then Exit Function
    End If
    年度格子可写 = True
End Function

Private Function 年度公式摘要(ByVal formula As String) As String
    If Len(formula) > 180 Then
        年度公式摘要 = Left$(formula, 180) & "..."
    Else
        年度公式摘要 = formula
    End If
End Function

Private Sub 写改年度失败日志(ByVal text As String)
    Dim path As String
    Dim f As Integer
    On Error Resume Next
    If Len(本工作簿.Path) > 0 Then
        path = 本工作簿.Path & "\一键改年度-失败.log"
    Else
        path = Environ$("TEMP") & "\一键改年度-失败.log"
    End If
    f = FreeFile
    Open path For Output As #f
    Print #f, Format$(Now, "yyyy-mm-dd hh:nn:ss")
    Print #f, text
    Close #f
    If Err.Number = 0 Then 改年度失败日志 = path
    Err.Clear
    On Error GoTo 0
End Sub

' 列已经重排过。先把原表公式按表头一格一格抄到新列，再一格一格改表名和列号。
' 一张表做完再做下一张，不把整列公式装进数组。
Private Sub 按对照抄回公式(ByVal dest As Worksheet, ByVal src As Worksheet, ByVal maps As Object)
    Dim bag As Object
    Dim header As Long
    Dim lastRow As Long
    Dim lastCol As Long
    Dim srcCol As Long
    Dim destCol As Long
    Dim r As Long
    If dest Is Nothing Or src Is Nothing Or maps Is Nothing Then Exit Sub
    If Not maps.Exists(CStr(dest.Name)) Then Exit Sub
    Set bag = maps(CStr(dest.Name))
    header = 找到表头(src)
    lastRow = 年度末行(src, header)
    lastCol = 年度末列(src, header)
    If header < 1 Or lastRow < 1 Or lastCol < 1 Then Exit Sub
    For srcCol = 1 To lastCol
        If bag.Exists(CStr(srcCol)) Then
            destCol = CLng(bag(CStr(srcCol)))
            进度说 dest.Name & " · 抄公式 列" & CStr(srcCol) & "/" & CStr(lastCol)
            For r = 1 To lastRow
                If 年度格子可写(dest.Cells(r, destCol)) Then
                    改年度失败位置 = dest.Name & "!" & 列字母(destCol) & CStr(r)
                    改年度失败原公式 = CStr(src.Cells(r, srcCol).Formula)
                    改年度失败新公式 = 改年度失败原公式
                    dest.Cells(r, destCol).Formula = src.Cells(r, srcCol).Formula
                End If
            Next r
        End If
    Next srcCol
End Sub

Private Sub 改年度表公式(ByVal dest As Worksheet, ByVal src As Worksheet, ByVal names As Object, ByVal maps As Object)
    Dim header As Long
    Dim lastRow As Long
    Dim lastCol As Long
    Dim c As Long
    Dim r As Long
    Dim one As String
    按对照抄回公式 dest, src, maps
    header = 找到表头(dest)
    lastRow = 年度末行(dest, header)
    lastCol = 年度末列(dest, header)
    If header < 1 Or lastRow < 1 Or lastCol < 1 Then Exit Sub
    For c = 1 To lastCol
        进度说 dest.Name & " · 改公式 列" & CStr(c) & "/" & CStr(lastCol)
        For r = 1 To lastRow
            If 年度格子可写(dest.Cells(r, c)) Then
                If dest.Cells(r, c).HasFormula Then
                    one = CStr(dest.Cells(r, c).Formula)
                    改年度失败位置 = dest.Name & "!" & 列字母(c) & CStr(r)
                    改年度失败原公式 = one
                    改年度失败新公式 = 改年度公式(one, dest.Name, names, maps)
                    dest.Cells(r, c).Formula = 改年度失败新公式
                End If
            End If
        Next r
    Next c
End Sub

Private Function 改年度公式(ByVal formula As String, ByVal srcName As String, ByVal names As Object, ByVal maps As Object) As String
    Dim i As Long
    Dim out As String
    Dim ch As String
    Dim sheetName As String
    Dim col As Long
    Dim rowNum As Long
    Dim col2 As Long
    Dim row2 As Long
    Dim start As Long
    Dim ident As String
    If Len(formula) = 0 Then Exit Function
    i = 1
    Do While i <= Len(formula)
        ch = Mid$(formula, i, 1)
        If ch = "'" Then
            start = i
            sheetName = ""
            i = i + 1
            Do While i <= Len(formula)
                If Mid$(formula, i, 1) = "'" Then
                    If i < Len(formula) And Mid$(formula, i + 1, 1) = "'" Then
                        sheetName = sheetName & "'"
                        i = i + 2
                    Else
                        i = i + 1
                        Exit Do
                    End If
                Else
                    sheetName = sheetName & Mid$(formula, i, 1)
                    i = i + 1
                End If
            Loop
            If i <= Len(formula) And Mid$(formula, i, 1) = "!" Then
                i = i + 1
                out = out & 改一处年度引用(sheetName, formula, i, srcName, names, maps)
            Else
                out = out & Mid$(formula, start, i - start)
            End If
        ElseIf 是年度表名起(ch) Or ch = "$" Then
            start = i
            ident = ""
            If ch = "$" Then
                If 读年度引用(formula, i, col, rowNum) Then
                    out = out & 落年度引用(srcName, col, rowNum, srcName, names, maps)
                    If i <= Len(formula) And Mid$(formula, i, 1) = ":" Then
                        i = i + 1
                        If 读年度引用(formula, i, col2, row2) Then
                            out = out & ":" & 落年度引用(srcName, col2, row2, srcName, names, maps)
                        Else
                            out = out & ":"
                        End If
                    End If
                Else
                    out = out & ch
                    i = i + 1
                End If
            Else
                Do While i <= Len(formula)
                    ch = Mid$(formula, i, 1)
                    If 是年度表名字符(ch) Then
                        ident = ident & ch
                        i = i + 1
                    Else
                        Exit Do
                    End If
                Loop
                If i <= Len(formula) And Mid$(formula, i, 1) = "!" Then
                    i = i + 1
                    out = out & 改一处年度引用(ident, formula, i, srcName, names, maps)
                Else
                    i = start
                    If 读年度引用(formula, i, col, rowNum) Then
                        ' 函数名后面跟括号的不当成列。
                        If i <= Len(formula) And Mid$(formula, i, 1) = "(" Then
                            out = out & ident
                            i = start + Len(ident)
                        Else
                            out = out & 落年度引用(srcName, col, rowNum, srcName, names, maps)
                            If i <= Len(formula) And Mid$(formula, i, 1) = ":" Then
                                i = i + 1
                                If 读年度引用(formula, i, col2, row2) Then
                                    out = out & ":" & 落年度引用(srcName, col2, row2, srcName, names, maps)
                                Else
                                    out = out & ":"
                                End If
                            End If
                        End If
                    Else
                        out = out & ident
                        i = start + Len(ident)
                    End If
                End If
            End If
        Else
            start = i
            i = i + 1
            Do While i <= Len(formula)
                ch = Mid$(formula, i, 1)
                If ch = "'" Or ch = "$" Or 是年度表名起(ch) Then Exit Do
                i = i + 1
            Loop
            out = out & Mid$(formula, start, i - start)
        End If
    Loop
    改年度公式 = out
End Function

Private Function 改一处年度引用(ByVal sheetName As String, ByVal formula As String, ByRef i As Long, _
    ByVal srcName As String, ByVal names As Object, ByVal maps As Object) As String
    Dim col As Long
    Dim rowNum As Long
    Dim col2 As Long
    Dim row2 As Long
    Dim leftPart As String
    Dim rightPart As String
    If Not 读年度引用(formula, i, col, rowNum) Then
        改一处年度引用 = 引用表(sheetName) & "!"
        Exit Function
    End If
    leftPart = 落年度引用(sheetName, col, rowNum, srcName, names, maps)
    If i <= Len(formula) And Mid$(formula, i, 1) = ":" Then
        i = i + 1
        If 读年度引用(formula, i, col2, row2) Then
            rightPart = 落年度引用(sheetName, col2, row2, srcName, names, maps)
            ' 范围写成 新表!A1:B1，去掉重复表名。
            If InStr(leftPart, "!") > 0 And InStr(rightPart, "!") > 0 Then
                rightPart = Mid$(rightPart, InStr(rightPart, "!") + 1)
            End If
            改一处年度引用 = leftPart & ":" & rightPart
            Exit Function
        End If
    End If
    改一处年度引用 = leftPart
End Function

Private Function 落年度引用(ByVal sheetName As String, ByVal col As Long, ByVal rowNum As Long, _
    ByVal srcName As String, ByVal names As Object, ByVal maps As Object) As String
    Dim newName As String
    Dim newCol As Long
    Dim bag As Object
    Dim key As String
    Dim srcKey As String
    key = 年度公式表名(sheetName)
    srcKey = 年度公式表名(srcName)
    newName = key
    If names.Exists(key) Then newName = CStr(names(key))
    newCol = col
    If maps.Exists(key) Then
        Set bag = maps(key)
        If bag.Exists(CStr(col)) Then
            newCol = CLng(bag(CStr(col)))
        Else
            落年度引用 = "#REF!"
            Exit Function
        End If
    ElseIf StrComp(key, srcKey, vbTextCompare) = 0 And maps.Exists(srcKey) Then
        Set bag = maps(srcKey)
        If bag.Exists(CStr(col)) Then newCol = CLng(bag(CStr(col)))
    End If
    If StrComp(newName, srcKey, vbTextCompare) = 0 Or (names.Exists(srcKey) And StrComp(newName, CStr(names(srcKey)), vbTextCompare) = 0 And StrComp(key, srcKey, vbTextCompare) = 0) Then
        落年度引用 = 列字母(newCol) & CStr(rowNum)
    ElseIf names.Exists(key) Then
        落年度引用 = 引用表(newName) & "!" & 列字母(newCol) & CStr(rowNum)
    ElseIf maps.Exists(key) Then
        落年度引用 = 引用表(newName) & "!" & 列字母(newCol) & CStr(rowNum)
    Else
        落年度引用 = 引用表(sheetName) & "!" & 列字母(col) & CStr(rowNum)
    End If
End Function

Private Function 是年度表名起(ByVal ch As String) As Boolean
    Dim code As Long
    If Len(ch) = 0 Then Exit Function
    code = AscW(ch)
    ' VBA 的 AscW 是有符号整数，「项」这类字会得到负数，不能只写 AscW > 127。
    If code < 0 Then code = code + 65536
    If (code >= 65 And code <= 90) Or (code >= 97 And code <= 122) Then
        是年度表名起 = True
    ElseIf (code >= 48 And code <= 57) Or code = 95 Then
        是年度表名起 = True
    ElseIf code > 127 Then
        是年度表名起 = True
    End If
End Function

Private Function 是年度表名字符(ByVal ch As String) As Boolean
    是年度表名字符 = 是年度表名起(ch)
End Function

Private Function 读年度引用(ByVal formula As String, ByRef i As Long, ByRef col As Long, ByRef rowNum As Long) As Boolean
    Dim n As Long
    Dim letters As String
    Dim digits As String
    Dim ch As String
    n = i
    If n <= Len(formula) And Mid$(formula, n, 1) = "$" Then n = n + 1
    Do While n <= Len(formula)
        ch = UCase$(Mid$(formula, n, 1))
        If ch >= "A" And ch <= "Z" Then
            letters = letters & ch
            n = n + 1
        Else
            Exit Do
        End If
    Loop
    If Len(letters) < 1 Or Len(letters) > 3 Then Exit Function
    If n <= Len(formula) And Mid$(formula, n, 1) = "$" Then n = n + 1
    Do While n <= Len(formula)
        ch = Mid$(formula, n, 1)
        If ch >= "0" And ch <= "9" Then
            digits = digits & ch
            n = n + 1
        Else
            Exit Do
        End If
    Loop
    If Len(digits) = 0 Then Exit Function
    col = 列字母转号(letters)
    rowNum = CLng(digits)
    i = n
    读年度引用 = True
End Function

Private Sub 补年度月合计和Total(ByVal ws As Worksheet)
    Dim header As Long
    Dim lastRow As Long
    Dim lastCol As Long
    Dim c As Long
    Dim r As Long
    Dim title As String
    Dim monthKey As String
    Dim w1 As Long
    Dim w2 As Long
    Dim firstM As Long
    Dim lastM As Long
    Dim totalCol As Long
    Dim catCol As Long
    header = 找到表头(ws)
    If header < 1 Then Exit Sub
    catCol = 找到列(ws, header, "类别")
    If catCol < 1 Then catCol = 找到列(ws, header, "业务分类")
    lastCol = 年度末列(ws, header)
    lastRow = 年度末行(ws, header)
    totalCol = 找到列(ws, header, 配置分厂合计名)
    If totalCol < 1 Then totalCol = 找到列(ws, header, "Total")
    firstM = 0
    lastM = 0
    For c = 1 To lastCol
        title = 表头文本(ws, header, c)
        If 文本是月列(title) Then
            If firstM = 0 Then firstM = c
            lastM = c
        End If
    Next c
    If lastRow <= header Then Exit Sub
    For c = firstM To lastM
        If firstM < 1 Then Exit For
        If ws.Cells(header + 1, c).HasFormula Then GoTo NextMonthCol
        If Len(Trim$(CStr(ws.Cells(header + 1, c).Value2))) > 0 Then GoTo NextMonthCol
        monthKey = 表头文本(ws, header, c)
        w1 = 0
        w2 = 0
        For r = 1 To lastCol
            If 周所属月(表头文本(ws, header, r)) = monthKey Then
                If w1 = 0 Then w1 = r
                w2 = r
            End If
        Next r
        If w1 > 0 And w2 >= w1 Then
            ws.Range(ws.Cells(header + 1, c), ws.Cells(lastRow, c)).FormulaR1C1 = _
                "=SUM(RC" & CStr(w1) & ":RC" & CStr(w2) & ")"
        End If
NextMonthCol:
    Next c
    If totalCol > 0 And firstM > 0 And lastM >= firstM Then
        ws.Range(ws.Cells(header + 1, totalCol), ws.Cells(lastRow, totalCol)).FormulaR1C1 = _
            "=SUM(RC" & CStr(firstM) & ":RC" & CStr(lastM) & ")"
    End If
End Sub
