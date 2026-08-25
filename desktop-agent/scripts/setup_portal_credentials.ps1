param(
  [Parameter(Mandatory = $true)]
  [string]$Password
)

$ErrorActionPreference = "Stop"
$ROOT = Split-Path -Parent $PSScriptRoot
$py = Join-Path $ROOT "windows-executor\.venv\Scripts\python.exe"
if (-not (Test-Path $py)) {
  $py = "python"
}

& $py -c "import keyring; keyring.set_password('desktop-agent', 'IPORTAL_PASSWORD', r'''$Password''')"
Write-Host "Saved credential_id=IPORTAL_PASSWORD"
