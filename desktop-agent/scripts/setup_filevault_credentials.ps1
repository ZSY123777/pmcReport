param(
  [string]$Username = "admin",
  [string]$Password = "admin123"
)

# 保存外发泰国 / 管理中心超级管理员账号到配置与 Windows Credential Manager
# 用法：
#   powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\scripts\setup_filevault_credentials.ps1
#   powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\scripts\setup_filevault_credentials.ps1 -Username admin -Password admin123

$ErrorActionPreference = "Stop"
$ROOT = Split-Path -Parent $PSScriptRoot
$envPath = Join-Path $ROOT ".env"
$py = Join-Path $ROOT "windows-executor\.venv\Scripts\python.exe"
if (-not (Test-Path $py)) {
  $py = "python"
}

# 写入 / 更新 desktop-agent/.env
$lines = @()
if (Test-Path $envPath) {
  $lines = Get-Content -LiteralPath $envPath -Encoding UTF8
}
$map = @{}
foreach ($line in $lines) {
  if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
  $k, $v = $line.Split('=', 2)
  $map[$k.Trim()] = $v
}
$map["FILEVAULT_USERNAME"] = $Username
$map["FILEVAULT_PASSWORD"] = $Password

$out = New-Object System.Collections.Generic.List[string]
$seen = @{}
foreach ($line in $lines) {
  if ($line -match '^\s*FILEVAULT_USERNAME\s*=') {
    $out.Add("FILEVAULT_USERNAME=$Username")
    $seen["FILEVAULT_USERNAME"] = $true
    continue
  }
  if ($line -match '^\s*FILEVAULT_PASSWORD\s*=') {
    $out.Add("FILEVAULT_PASSWORD=$Password")
    $seen["FILEVAULT_PASSWORD"] = $true
    continue
  }
  $out.Add($line)
}
if (-not $seen.ContainsKey("FILEVAULT_USERNAME")) { $out.Add("FILEVAULT_USERNAME=$Username") }
if (-not $seen.ContainsKey("FILEVAULT_PASSWORD")) { $out.Add("FILEVAULT_PASSWORD=$Password") }
Set-Content -LiteralPath $envPath -Value $out -Encoding UTF8

& $py -c "import keyring; keyring.set_password('desktop-agent', 'FILEVAULT_PASSWORD', r'''$Password''')"
Write-Host "Saved FILEVAULT_USERNAME=$Username"
Write-Host "Saved credential_id=FILEVAULT_PASSWORD (keyring + .env)"
