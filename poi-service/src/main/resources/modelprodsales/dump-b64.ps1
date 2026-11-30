$ErrorActionPreference = 'Stop'
$xlsm = Join-Path $env:TEMP 'mps_sort_seed.xlsm'
$outp = Join-Path $env:TEMP 'mps_xlsm_b64.txt'
if (Test-Path $outp) { Remove-Item $outp -Force }

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $false
$excel.DisplayAlerts = $false
try {
    $wb = $excel.Workbooks.Open($xlsm)
    $dump = @"
Sub DumpMe()
    Dim n As Long
    Dim p As String
    Dim outp As String
    p = ThisWorkbook.FullName
    outp = "$outp"
    Open p For Binary Access Read As #1
    n = LOF(1)
    Dim b() As Byte
    ReDim b(0 To n - 1)
    Get #1, , b
    Close #1
    Dim xml As Object
    Set xml = CreateObject("MSXML2.DOMDocument")
    Dim node As Object
    Set node = xml.createElement("b64")
    node.DataType = "bin.base64"
    node.nodeTypedValue = b
    Open outp For Output As #2
    Print #2, node.Text
    Close #2
End Sub
"@
    $comp = $wb.VBProject.VBComponents.Add(1)
    $comp.Name = 'DumpB64'
    $comp.CodeModule.AddFromString($dump)
    $excel.Run('DumpMe')
    $wb.Close($false)
} finally {
    $excel.Quit()
    [System.Runtime.InteropServices.Marshal]::ReleaseComObject($excel) | Out-Null
}

$head = Get-Content -Path $outp -TotalCount 1
Write-Output ("OUTLEN " + (Get-Item $outp).Length)
Write-Output ("HEAD " + $head.Substring(0, [Math]::Min(40, $head.Length)))
