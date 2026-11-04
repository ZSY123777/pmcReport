# 本地重启 poi-service(:8081) + pva-service(:8082) + 前端 dev(http://127.0.0.1:8091/main/)，不碰生产
$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$LogDir = Join-Path $ScriptsDir "logs"
if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Force -Path $LogDir | Out-Null }

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

$cfg = Read-DeployConfig
$poiPort = if ($cfg["POI_SERVICE_PORT"]) { [int]$cfg["POI_SERVICE_PORT"] } else { 8081 }

Write-Host "== poi-service (login /poi-api) :$poiPort ==" -ForegroundColor Cyan
& (Join-Path $ScriptsDir "restart-local-poi.ps1")
Write-Host ""
$pvaDir = $cfg["PVA_DIR"]
$pvaJar = $cfg["PVA_JAR_PATH"]
$pvaPort = [int]$cfg["PVA_SERVICE_PORT"]
$pvaOpts = if ($cfg["PVA_JAVA_OPTS"]) { $cfg["PVA_JAVA_OPTS"] } else { "-Xms512m -Xmx6g" }
$fePort = if ($cfg["LOCAL_FRONTEND_PORT"]) { [int]$cfg["LOCAL_FRONTEND_PORT"] } else { 8091 }

Write-Host "== stop pva + frontend ==" -ForegroundColor Cyan
Stop-PortListeners -Ports @($pvaPort, $fePort)
Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -match "pva-service" } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
$frontendDir = $cfg["FRONTEND_DIR"]
if ($frontendDir -and (Test-Path $frontendDir)) {
    $feHint = [regex]::Escape($frontendDir)
    Get-CimInstance Win32_Process -Filter "Name='node.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -match $feHint } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
}
Start-Sleep -Seconds 2

Write-Host "== build pva-service ==" -ForegroundColor Cyan
$mvnLog = Join-Path $LogDir "restart-pva-mvn.log"
Push-Location $pvaDir
try {
    cmd.exe /c "mvn package -DskipTests > `"$mvnLog`" 2>&1"
    if ($LASTEXITCODE -ne 0) {
        throw "pva mvn package failed (exit $LASTEXITCODE), see $mvnLog"
    }
    if ((-not (Test-Path -LiteralPath $pvaJar))) {
        throw "pva mvn package failed, jar missing, see $mvnLog"
    }
    $ensurePp = Join-Path $pvaDir "scripts\Ensure-PlainPpTemplateInJar.ps1"
    if (Test-Path -LiteralPath $ensurePp) {
        & $ensurePp -JarPath $pvaJar -PvaDir $pvaDir
        if ($LASTEXITCODE -ne 0) {
            throw "Ensure-PlainPpTemplateInJar failed (exit $LASTEXITCODE)"
        }
    }
    $ensureQr = Join-Path $pvaDir "scripts\Ensure-PlainQuarterlyPptInJar.ps1"
    if (Test-Path -LiteralPath $ensureQr) {
        & $ensureQr -JarPath $pvaJar -PvaDir $pvaDir
        if ($LASTEXITCODE -ne 0) {
            throw "Ensure-PlainQuarterlyPptInJar failed (exit $LASTEXITCODE)"
        }
    }
} finally {
    Pop-Location
}

Write-Host "== start pva-service :$pvaPort ==" -ForegroundColor Cyan
Import-LocalAppSecrets -ScriptsDir $ScriptsDir
$jvmArgs = $pvaOpts.Split(" ", [System.StringSplitOptions]::RemoveEmptyEntries)
$allArgs = @($jvmArgs + @("-jar", $pvaJar, "--spring.profiles.active=dev"))
Start-HiddenWithLog -FilePath "java" `
    -ArgumentList $allArgs `
    -WorkingDirectory $pvaDir `
    -LogPath (Join-Path $LogDir "pva-service.log")
Wait-HttpOk -Url "http://127.0.0.1:$pvaPort/pva-api/health" -Name "pva-service :$pvaPort" -TimeoutSec 120

Write-Host "== start frontend :$fePort/main/ ==" -ForegroundColor Cyan
Start-FrontendDevSilent -Config $cfg -LogDir $LogDir

Write-Host ""
Write-Host "OK restarted" -ForegroundColor Green
Write-Host "  frontend: http://127.0.0.1:$fePort/main/" -ForegroundColor Cyan
Write-Host "  poi-api:  http://127.0.0.1:$poiPort/poi-api/test/health" -ForegroundColor Cyan
Write-Host "  pva-api:  http://127.0.0.1:$pvaPort/pva-api/health" -ForegroundColor Cyan
