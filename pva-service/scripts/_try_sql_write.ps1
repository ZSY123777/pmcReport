# Probe whether SQL on 10.162.122.141 can write OS files (same host as pva?).
$ErrorActionPreference = "Continue"
if (-not $env:POI_DB_PASSWORD) { throw "缺少环境变量 POI_DB_PASSWORD" }
$cs = "Server=10.162.122.141,1433;Database=master;User Id=SA;Password=$($env:POI_DB_PASSWORD);Encrypt=False;TrustServerCertificate=True;Connection Timeout=8"
try {
    Add-Type -AssemblyName System.Data
    $conn = New-Object System.Data.SqlClient.SqlConnection $cs
    $conn.Open()
    $cmd = $conn.CreateCommand()
    $cmd.CommandText = "SELECT @@VERSION, SERVERPROPERTY('MachineName'), SERVERPROPERTY('Edition')"
    $r = $cmd.ExecuteReader()
    while ($r.Read()) { Write-Host "SQL: $($r.GetValue(0).ToString().Substring(0,[Math]::Min(80,$r.GetValue(0).ToString().Length))) | machine=$($r.GetValue(1)) | $($r.GetValue(2))" }
    $r.Close()
    $cmd.CommandText = "EXEC sp_configure 'show advanced options',1; RECONFIGURE; EXEC sp_configure 'xp_cmdshell';"
    try {
        $r2 = $cmd.ExecuteReader()
        while ($r2.Read()) { Write-Host "xp_cmdshell config: $($r2.GetValue(0)) $($r2.GetValue(1)) $($r2.GetValue(2)) $($r2.GetValue(3))" }
        $r2.Close()
    } catch { Write-Host "xp_cmdshell probe: $($_.Exception.Message)" }
    $conn.Close()
} catch {
    Write-Host "SQL connect failed: $($_.Exception.Message)"
}
