$ErrorActionPreference = "Stop"
if (-not $env:REPORT_SSH_PASSWORD) { throw "REPORT_SSH_PASSWORD required" }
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
$cmd = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && grep -qxF '$pub' ~/.ssh/authorized_keys 2>/dev/null || echo '$pub' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys && echo SSH_KEY_OK"
Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command $cmd
    Write-Host "SSH_KEY_OK"
} finally {
    # keep password for subsequent publish in same env
}
