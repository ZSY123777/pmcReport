Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" |
  Where-Object { $_.CommandLine -match 'popup_and_publish|install_key_and_publish' } |
  Select-Object ProcessId, @{n='Cmd';e={$_.CommandLine.Substring(0, [Math]::Min(120, $_.CommandLine.Length))}} |
  Format-List
ssh -i (Join-Path $env:USERPROFILE '.ssh\id_ed25519') -o BatchMode=yes -o ConnectTimeout=5 -o StrictHostKeyChecking=accept-new l@10.162.122.141 "echo KEY_OK" 2>&1 | Out-String | Write-Host
