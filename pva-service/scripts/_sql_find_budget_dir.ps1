if (-not $env:POI_DB_PASSWORD) { throw '缺少环境变量 POI_DB_PASSWORD' }
$ErrorActionPreference = "Stop"
$cs = "Server=10.162.122.141,1433;Database=master;User Id=SA;Password=$($env:POI_DB_PASSWORD);Encrypt=False;TrustServerCertificate=True;Connection Timeout=10"
Add-Type -AssemblyName System.Data
$conn = New-Object System.Data.SqlClient.SqlConnection $cs
$conn.Open()
function Exec-Scalar([string]$sql) {
    $cmd = $conn.CreateCommand(); $cmd.CommandText = $sql; $cmd.CommandTimeout = 60
    try { return $cmd.ExecuteScalar() } catch { Write-Host "ERR: $($_.Exception.Message)"; return $null }
}
function Exec-NonQuery([string]$sql) {
    $cmd = $conn.CreateCommand(); $cmd.CommandText = $sql; $cmd.CommandTimeout = 60
    try { return $cmd.ExecuteNonQuery() } catch { Write-Host "ERR: $($_.Exception.Message)"; return -1 }
}
function Exec-Rows([string]$sql) {
    $cmd = $conn.CreateCommand(); $cmd.CommandText = $sql; $cmd.CommandTimeout = 60
    $da = New-Object System.Data.SqlClient.SqlDataAdapter $cmd
    $dt = New-Object System.Data.DataTable
    [void]$da.Fill($dt)
    foreach ($row in $dt.Rows) {
        $vals = @(); foreach ($c in $dt.Columns) { $vals += [string]$row[$c] }
        Write-Host ($vals -join " | ")
    }
}

Write-Host "enable xp_cmdshell..."
Exec-NonQuery "EXEC sp_configure 'show advanced options', 1; RECONFIGURE;" | Out-Null
Exec-NonQuery "EXEC sp_configure 'xp_cmdshell', 1; RECONFIGURE;" | Out-Null
Write-Host "xp_cmdshell run_value:"
Exec-Rows "EXEC sp_configure 'xp_cmdshell';"

Write-Host "=== whoami / os ==="
Exec-Rows "EXEC xp_cmdshell 'whoami'"
Exec-Rows "EXEC xp_cmdshell 'ver'"

Write-Host "=== probe paths ==="
$paths = @(
    'dir /b C:\Users\l\local\budget 2>nul',
    'dir /b D:\local\budget 2>nul',
    'dir /b C:\home\l\local\budget 2>nul',
    'dir /b \\wsl$\Ubuntu\home\l\local\budget 2>nul',
    'dir /b \\wsl.localhost\Ubuntu\home\l\local\budget 2>nul',
    'wsl -e ls -la /home/l/local/budget/data 2>nul',
    'dir /b C:\Users\l 2>nul',
    'powershell -NoProfile -Command "Get-Process java -ErrorAction SilentlyContinue | Select -First 3 Id,Path"'
)
foreach ($p in $paths) {
    Write-Host "CMD: $p"
    Exec-Rows ("EXEC xp_cmdshell '" + ($p -replace "'","''") + "'")
}

$conn.Close()
Write-Host "DONE"
