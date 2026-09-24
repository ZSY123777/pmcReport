$ErrorActionPreference = 'Stop'
$ScriptsDir = $PSScriptRoot
. (Join-Path $ScriptsDir 'lib-config.ps1')
$c = Read-DeployConfig
$fd = $c['FRONTEND_DIR']
$de = Join-Path $fd 'dist\main\index.html'
$log = Join-Path $ScriptsDir 'staging\npm-build-prod.log'
if (-not (Test-Path (Split-Path $log -Parent))) { New-Item -ItemType Directory -Force -Path (Split-Path $log -Parent) | Out-Null }
Push-Location $fd
try {
    cmd.exe /c "npm run build:prod > `"$log`" 2>&1 & exit /b %ERRORLEVEL%"
    $code = $LASTEXITCODE
    if (Test-Path -LiteralPath $de) {
        Write-Host "OK dist ($code) -> $de"
    } else {
        throw "FAIL exit=$code no $de see $log"
    }
} finally {
    Pop-Location
}
