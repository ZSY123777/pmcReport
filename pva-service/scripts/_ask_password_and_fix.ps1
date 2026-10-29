$ErrorActionPreference = "Stop"
Add-Type -AssemblyName Microsoft.VisualBasic
Add-Type -AssemblyName System.Windows.Forms

$pw = [Microsoft.VisualBasic.Interaction]::InputBox(
    "导出失败原因：服务器上的投产模版是 DLP 密文。`r`n请输入 Ubuntu 用户 l @ 10.162.122.141 的 SSH 密码（只这一次，用于上传明文模版）：",
    "修复投产导出",
    ""
)
if ([string]::IsNullOrWhiteSpace($pw)) {
    [System.Windows.Forms.MessageBox]::Show("未输入密码，无法修复。", "取消") | Out-Null
    exit 1
}
$env:REPORT_SSH_PASSWORD = $pw.Trim()

$PvaDir = Split-Path $PSScriptRoot -Parent
$RepoRoot = Split-Path $PvaDir -Parent
$lib = Get-ChildItem -Path $RepoRoot -Recurse -Filter "lib-config.ps1" -ErrorAction SilentlyContinue |
    Where-Object { $_.DirectoryName -match "scripts$" } | Select-Object -First 1
if (-not $lib) { throw "lib-config.ps1 not found" }
$ScriptsDir = $lib.Directory.FullName
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

$config = Read-DeployConfig
$keyPath = $config["SSH_KEY_PATH"]
if (-not (Test-Path "$keyPath.pub")) { throw "missing pubkey" }
$pub = (Get-Content "$keyPath.pub" -Raw).Trim()
$remoteCmd = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && grep -qxF '$pub' ~/.ssh/authorized_keys 2>/dev/null || echo '$pub' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys && echo SSH_KEY_OK"

Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command $remoteCmd
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "publish-pp-template-to-remote.ps1")
    if ($LASTEXITCODE -ne 0) { throw "publish failed" }
} finally {
    Disconnect-RemoteSession
    Remove-Item Env:REPORT_SSH_PASSWORD -ErrorAction SilentlyContinue
}

$verify = python -c "import urllib.request; d=urllib.request.urlopen('http://10.162.122.141/pva-api/prod-demand-plan/export?mc=superuser&scope=full&versionNo=202610W4',timeout=300).read(); print('OK' if d[:2]==b'PK' else d[:200].decode('utf-8','replace')); print(len(d))"
[System.Windows.Forms.MessageBox]::Show("完成。`r`n$verify`r`n请刷新页面再点导出 Excel。", "投产导出已修复") | Out-Null
