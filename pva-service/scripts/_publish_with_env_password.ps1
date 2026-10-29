# Usage (PowerShell):
#   $env:REPORT_SSH_PASSWORD = '你的Ubuntu密码'
#   .\ _publish_with_env_password.ps1
$ErrorActionPreference = "Stop"
if (-not $env:REPORT_SSH_PASSWORD) {
    throw "请先设置环境变量 REPORT_SSH_PASSWORD 为 Ubuntu 用户 l 的密码"
}
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "publish-pp-template-to-remote.ps1")
if ($LASTEXITCODE -ne 0) { throw "publish failed" }

python -c @"
import urllib.request
u='http://10.162.122.141/pva-api/prod-demand-plan/export?mc=superuser&scope=full&versionNo=202610W4'
d=urllib.request.urlopen(u,timeout=300).read()
print('len', len(d), 'head', list(d[:4]))
print('OK' if d[:2]==b'PK' else d[:300].decode('utf-8','replace'))
"@
