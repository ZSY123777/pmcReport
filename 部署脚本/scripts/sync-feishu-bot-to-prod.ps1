# Export BudgetDB feishu_* to SQL inserts, then run on ProjMTR
$ErrorActionPreference = "Stop"
$outSql = Join-Path $PSScriptRoot "logs\feishu-bot-prod-seed.sql"
New-Item -ItemType Directory -Force -Path (Split-Path $outSql) | Out-Null

$devPwd = $env:POI_DB_PASSWORD
$prodPwd = $env:PVA_DB_PASSWORD
if (-not $devPwd) { throw "缺少环境变量 POI_DB_PASSWORD" }
if (-not $prodPwd) { throw "缺少环境变量 PVA_DB_PASSWORD" }
$devCs = "Server=10.162.122.141,1433;Database=BudgetDB;User Id=SA;Password=$devPwd;Encrypt=False;TrustServerCertificate=True"
$conn = New-Object System.Data.SqlClient.SqlConnection $devCs
$conn.Open()

function Esc([object]$v) {
  if ($null -eq $v -or [DBNull]::Value.Equals($v)) { return "NULL" }
  $s = [string]$v
  return "N'" + ($s.Replace("'", "''")) + "'"
}
function BitVal([object]$v) {
  if ($null -eq $v -or [DBNull]::Value.Equals($v)) { return "0" }
  if (("$v" -eq "1") -or ("$v" -eq "True") -or ($v -eq $true)) { return "1" }
  return "0"
}

$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine("SET XACT_ABORT ON;")
[void]$sb.AppendLine("BEGIN TRAN;")
[void]$sb.AppendLine("DELETE FROM dbo.feishu_bot_chat;")
[void]$sb.AppendLine("DELETE FROM dbo.feishu_bot_template;")
[void]$sb.AppendLine("DELETE FROM dbo.feishu_bot;")
[void]$sb.AppendLine("DELETE FROM dbo.feishu_chat;")
[void]$sb.AppendLine("SET IDENTITY_INSERT dbo.feishu_chat ON;")

$cmd = $conn.CreateCommand()
$cmd.CommandText = "SELECT id, chat_id, name, remark FROM feishu_chat ORDER BY id"
$rd = $cmd.ExecuteReader()
while ($rd.Read()) {
  $id = $rd.GetValue(0)
  $chatId = Esc $rd.GetValue(1)
  $name = Esc $rd.GetValue(2)
  $remark = Esc $rd.GetValue(3)
  [void]$sb.AppendLine("INSERT INTO dbo.feishu_chat(id,chat_id,name,remark,created_at,updated_at) VALUES($id,$chatId,$name,$remark,SYSDATETIME(),SYSDATETIME());")
}
$rd.Close()
[void]$sb.AppendLine("SET IDENTITY_INSERT dbo.feishu_chat OFF;")
[void]$sb.AppendLine("SET IDENTITY_INSERT dbo.feishu_bot ON;")

$cmd.CommandText = "SELECT id, bot_key, name, purpose, app_id, app_secret, feature_code, enabled, sort_order, at_mentions_json FROM feishu_bot ORDER BY id"
$rd = $cmd.ExecuteReader()
while ($rd.Read()) {
  $id = $rd.GetValue(0)
  $line = "INSERT INTO dbo.feishu_bot(id,bot_key,name,purpose,app_id,app_secret,feature_code,enabled,sort_order,at_mentions_json,created_at,updated_at) VALUES(" +
    "$id," + (Esc $rd.GetValue(1)) + "," + (Esc $rd.GetValue(2)) + "," + (Esc $rd.GetValue(3)) + "," +
    (Esc $rd.GetValue(4)) + "," + (Esc $rd.GetValue(5)) + "," + (Esc $rd.GetValue(6)) + "," +
    (BitVal $rd.GetValue(7)) + "," + $(if ($rd.IsDBNull(8)) { "0" } else { [string][int]$rd.GetValue(8) }) + "," +
    (Esc $rd.GetValue(9)) + ",SYSDATETIME(),SYSDATETIME());"
  [void]$sb.AppendLine($line)
}
$rd.Close()
[void]$sb.AppendLine("SET IDENTITY_INSERT dbo.feishu_bot OFF;")

$cmd.CommandText = "SELECT bot_id, chat_pk, selected FROM feishu_bot_chat ORDER BY id"
$rd = $cmd.ExecuteReader()
while ($rd.Read()) {
  $line = "INSERT INTO dbo.feishu_bot_chat(bot_id,chat_pk,selected,created_at) VALUES(" +
    "$($rd.GetValue(0)),$($rd.GetValue(1))," + (BitVal $rd.GetValue(2)) + ",SYSDATETIME());"
  [void]$sb.AppendLine($line)
}
$rd.Close()

$cmd.CommandText = "SELECT bot_id, event_key, content FROM feishu_bot_template ORDER BY id"
$rd = $cmd.ExecuteReader()
while ($rd.Read()) {
  $line = "INSERT INTO dbo.feishu_bot_template(bot_id,event_key,content,updated_at) VALUES(" +
    "$($rd.GetValue(0))," + (Esc $rd.GetValue(1)) + "," + (Esc $rd.GetValue(2)) + ",SYSDATETIME());"
  [void]$sb.AppendLine($line)
}
$rd.Close()
$conn.Close()

[void]$sb.AppendLine("COMMIT;")
[System.IO.File]::WriteAllText($outSql, $sb.ToString(), [System.Text.UTF8Encoding]::new($false))
Write-Host "wrote $outSql"

# ensure tables
& sqlcmd -S "10.168.0.104,1433" -d ProjMTR -U ProjmtrUser -P $prodPwd -C -i "d:\report\poi-service\sql\feishu_bot_config.sql"
if ($LASTEXITCODE -ne 0) { throw "create tables failed" }

& sqlcmd -S "10.168.0.104,1433" -d ProjMTR -U ProjmtrUser -P $prodPwd -C -f 65001 -i $outSql
if ($LASTEXITCODE -ne 0) { throw "seed failed" }

& sqlcmd -S "10.168.0.104,1433" -d ProjMTR -U ProjmtrUser -P $prodPwd -C -Q "SET NOCOUNT ON; SELECT id, bot_key, name, feature_code, enabled FROM feishu_bot; SELECT id, chat_id, name FROM feishu_chat; SELECT bot_id, chat_pk, selected FROM feishu_bot_chat; SELECT bot_id, event_key, LEN(content) clen FROM feishu_bot_template;"
Write-Host "OK" -ForegroundColor Green
