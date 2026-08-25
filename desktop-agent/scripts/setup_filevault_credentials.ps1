param(
  [Parameter(Mandatory = $true)]
  [string]$Password
)

# 保存文件库 / outTH 登录密码到 Windows Credential Manager
# 用法：
#   powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\scripts\setup_filevault_credentials.ps1 -Password '你的密码'

$ErrorActionPreference = "Stop"
$ROOT = Split-Path -Parent $PSScriptRoot
$py = Join-Path $ROOT "windows-executor\.venv\Scripts\python.exe"
if (-not (Test-Path $py)) {
  $py = "python"
}

& $py -c "import keyring; keyring.set_password('desktop-agent', 'FILEVAULT_PASSWORD', r'''$Password''')"
Write-Host "Saved credential_id=FILEVAULT_PASSWORD"
