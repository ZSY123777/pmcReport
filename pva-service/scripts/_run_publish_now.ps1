$ErrorActionPreference = "Stop"
$env:REPORT_SSH_PASSWORD = $args[0]
try {
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "_install_key_only.ps1")
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "publish-pp-template-to-remote.ps1")
    if ($LASTEXITCODE -ne 0) { throw "publish exit $LASTEXITCODE" }
    python -c "import urllib.request; d=urllib.request.urlopen('http://10.162.122.141/pva-api/prod-demand-plan/export?mc=superuser&scope=full&versionNo=202610W4',timeout=300).read(); print('EXPORT', 'OK' if d[:2]==b'PK' else 'FAIL', 'bytes', len(d), 'head', list(d[:4]))"
} finally {
    Remove-Item Env:REPORT_SSH_PASSWORD -ErrorAction SilentlyContinue
}
