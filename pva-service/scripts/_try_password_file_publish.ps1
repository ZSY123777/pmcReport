# If %TEMP%\report-ssh-password.txt exists (one line = Ubuntu password), publish template now.
$ErrorActionPreference = "Stop"
$pwFile = Join-Path $env:TEMP "report-ssh-password.txt"
if (-not (Test-Path -LiteralPath $pwFile)) {
    Write-Host "missing $pwFile"
    Write-Host "Write Ubuntu user l password as one line into that file, then re-run this script."
    exit 2
}
$env:REPORT_SSH_PASSWORD = (Get-Content -LiteralPath $pwFile -Raw).Trim()
if (-not $env:REPORT_SSH_PASSWORD) { throw "password file empty" }

# Also install pubkey via plink so later deploys are passwordless
$PvaDir = Split-Path $PSScriptRoot -Parent
$RepoRoot = Split-Path $PvaDir -Parent
$lib = Get-ChildItem -Path $RepoRoot -Recurse -Filter "lib-config.ps1" -ErrorAction SilentlyContinue |
    Where-Object { $_.DirectoryName -match "scripts$" } | Select-Object -First 1
$ScriptsDir = $lib.Directory.FullName
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")
$config = Read-DeployConfig

$keyPath = $config["SSH_KEY_PATH"]
$pub = (Get-Content "$keyPath.pub" -Raw).Trim()
$target = "$($config.REMOTE_USER)@$($config.REMOTE_IP)"
$remoteCmd = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && grep -qxF '$pub' ~/.ssh/authorized_keys 2>/dev/null || echo '$pub' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys && echo SSH_KEY_OK"

Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command $remoteCmd
} finally {
    # keep session password for publish below
}

try {
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "publish-pp-template-to-remote.ps1")
    if ($LASTEXITCODE -ne 0) { throw "publish failed" }

    python -c "import urllib.request; u='http://10.162.122.141/pva-api/prod-demand-plan/export?mc=superuser&scope=full&versionNo=202610W4'; d=urllib.request.urlopen(u,timeout=300).read(); print('len',len(d),'head',list(d[:4])); print('OK' if d[:2]==b'PK' else d[:200].decode('utf-8','replace'))"
} finally {
    Remove-Item -LiteralPath $pwFile -Force -ErrorAction SilentlyContinue
    Remove-Item Env:REPORT_SSH_PASSWORD -ErrorAction SilentlyContinue
    Disconnect-RemoteSession
}
