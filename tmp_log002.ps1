$log = $null
Get-ChildItem -Path 'd:\report' -Directory | ForEach-Object {
  $candidate = Join-Path $_.FullName 'scripts\logs\poi-service.log'
  if (Test-Path -LiteralPath $candidate) { $script:log = Get-Item -LiteralPath $candidate }
}
$fs = [IO.File]::Open($log.FullName, 'Open', 'Read', 'ReadWrite')
Write-Host ('SIZE=' + $fs.Length)
$tailLen = [Math]::Min(400000, $fs.Length)
$fs.Seek(-$tailLen, 'End') | Out-Null
$buf = New-Object byte[] $tailLen
[void]$fs.Read($buf, 0, $tailLen)
$fs.Close()
$text = [Text.Encoding]::UTF8.GetString($buf)
$lines = $text -split "`r`n|`n"
$hits = $lines | Where-Object { $_ -match '261020002|09:4[6-9]|09:5' }
$clean = foreach ($line in $hits) {
  if ($line -notmatch '261020002|feishu|outbox|私信|SQLServer|schema-patch|ERROR|WARN') { continue }
  ($line.ToCharArray() | ForEach-Object { $n = [int]$_; if ($n -ge 32 -and $n -lt 127) { $_ } else { '?' } }) -join ''
}
[IO.File]::WriteAllLines('d:\report\tmp_log002.txt', @($clean))
Write-Host ('HITS=' + @($clean).Count)
