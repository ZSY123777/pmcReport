# 快速重启开关（默认全开，保持原行为）：
#   -SkipFrontend        只改 Java 时用：不重启 8091 前端，前端 dev 保持运行
#   -SkipPoi             未改登录/用户相关时用：不重启 8081 poi-service
#   -SkipBuild           仅重启进程、不重新 mvn package（jar 已最新）
param(
    [switch]$SkipFrontend,
    [switch]$SkipPoi,
    [switch]$SkipBuild
)

# Ensure scripts output UTF-8; PS 5.1 console defaults to GBK
$OutputEncoding = [System.Text.Encoding]::UTF8

# 部署脚本目录 + 配置
# 注意：$PSScriptRoot 在 param 之后才可靠，故配置解析放在下面
$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$LogDir = Join-Path $ScriptsDir "logs"
if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Force -Path $LogDir | Out-Null }

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

$cfg = Read-DeployConfig
$poiPort = if ($cfg["POI_SERVICE_PORT"]) { [int]$cfg["POI_SERVICE_PORT"] } else { 8081 }

# jar 内模板条目：已是明文 PK zip 就跳过重打包（省掉每轮几十秒）
$PP_JAR_ENTRY = "BOOT-INF/classes/excel/PP_ProdDemandPlan_template.bin"
$QR_JAR_ENTRY = "BOOT-INF/classes/quarterly/Y26-quarter-template.bin"

function Test-JarEntryIsPlainZip {
    param([string]$JarPath, [string]$Entry)
    if (-not (Test-Path -LiteralPath $JarPath)) { return $false }
    try {
        Add-Type -AssemblyName System.IO.Compression.FileSystem -ErrorAction SilentlyContinue
        $zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $JarPath).Path)
        try {
            $e = $zip.GetEntry($Entry)
            if (-not $e) { return $false }
            $s = $e.Open()
            try {
                $buf = New-Object byte[] 2
                $n = $s.Read($buf, 0, 2)
                return ($n -eq 2 -and $buf[0] -eq 0x50 -and $buf[1] -eq 0x4B)
            } finally { $s.Close() }
        } finally { $zip.Dispose() }
    } catch {
        return $false
    }
}

if ($SkipPoi) {
    Write-Host "== poi-service skip (-SkipPoi) ==" -ForegroundColor DarkGray
} else {
    Write-Host "== poi-service (login /poi-api) :$poiPort ==" -ForegroundColor Cyan
    & (Join-Path $ScriptsDir "restart-local-poi.ps1")
}
Write-Host ""
$pvaDir = $cfg["PVA_DIR"]
$pvaJar = $cfg["PVA_JAR_PATH"]
$pvaPort = [int]$cfg["PVA_SERVICE_PORT"]
$pvaOpts = if ($cfg["PVA_JAVA_OPTS"]) { $cfg["PVA_JAVA_OPTS"] } else { "-Xms512m -Xmx6g" }
$fePort = if ($cfg["LOCAL_FRONTEND_PORT"]) { [int]$cfg["LOCAL_FRONTEND_PORT"] } else { 8091 }

if ($SkipFrontend) {
    Write-Host "== stop pva (keep frontend running) ==" -ForegroundColor Cyan
    Stop-PortListeners -Ports @($pvaPort)
} else {
    Write-Host "== stop pva + frontend ==" -ForegroundColor Cyan
    Stop-PortListeners -Ports @($pvaPort, $fePort)
}
Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -match "pva-service" } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
if (-not $SkipFrontend) {
    $frontendDir = $cfg["FRONTEND_DIR"]
    if ($frontendDir -and (Test-Path $frontendDir)) {
        $feHint = [regex]::Escape($frontendDir)
        Get-CimInstance Win32_Process -Filter "Name='node.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.CommandLine -match $feHint } |
            ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    }
}
Start-Sleep -Seconds 2

if ($SkipBuild) {
    Write-Host "== build pva-service skip (-SkipBuild) ==" -ForegroundColor DarkGray
    if (-not (Test-Path -LiteralPath $pvaJar)) {
        throw "jar missing: $pvaJar (cannot -SkipBuild)"
    }
} else {
    Write-Host "== build pva-service ==" -ForegroundColor Cyan
}
$mvnLog = Join-Path $LogDir "restart-pva-mvn.log"
Push-Location $pvaDir
try {
    if (-not $SkipBuild) {
        cmd.exe /c "mvn package -DskipTests > `"$mvnLog`" 2>&1"
        if ($LASTEXITCODE -ne 0) {
            throw "pva mvn package failed (exit $LASTEXITCODE), see $mvnLog"
        }
        if ((-not (Test-Path -LiteralPath $pvaJar))) {
            throw "pva mvn package failed, jar missing, see $mvnLog"
        }
    }
    $ensurePp = Join-Path $pvaDir "scripts\Ensure-PlainPpTemplateInJar.ps1"
    if ((Test-Path -LiteralPath $ensurePp) -and -not (Test-JarEntryIsPlainZip -JarPath $pvaJar -Entry $PP_JAR_ENTRY)) {
        Write-Host "  PP template in jar is not plain zip, repacking..." -ForegroundColor Yellow
        & $ensurePp -JarPath $pvaJar -PvaDir $pvaDir
        if ($LASTEXITCODE -ne 0) {
            throw "Ensure-PlainPpTemplateInJar failed (exit $LASTEXITCODE)"
        }
    }
    $ensureQr = Join-Path $pvaDir "scripts\Ensure-PlainQuarterlyPptInJar.ps1"
    if ((Test-Path -LiteralPath $ensureQr) -and -not (Test-JarEntryIsPlainZip -JarPath $pvaJar -Entry $QR_JAR_ENTRY)) {
        Write-Host "  quarterly PPT in jar is not plain, repacking..." -ForegroundColor Yellow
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

if ($SkipFrontend) {
    if (Test-PortListenQuiet -Port $fePort) {
        Write-Host "== frontend :$fePort already running, keep it (-SkipFrontend) ==" -ForegroundColor DarkGray
    } else {
        Write-Host "== frontend not running, starting (needed for browser) ==" -ForegroundColor Yellow
        Start-FrontendDevSilent -Config $cfg -LogDir $LogDir
    }
} else {
    Write-Host "== start frontend :$fePort/main/ ==" -ForegroundColor Cyan
    Start-FrontendDevSilent -Config $cfg -LogDir $LogDir
}

Write-Host ""
Write-Host "OK restarted" -ForegroundColor Green
if ($SkipFrontend) {
    Write-Host "  frontend: http://127.0.0.1:$fePort/main/ (kept running)" -ForegroundColor Cyan
} else {
    Write-Host "  frontend: http://127.0.0.1:$fePort/main/" -ForegroundColor Cyan
}
if ($SkipPoi) {
    Write-Host "  poi-api:  http://127.0.0.1:$poiPort/poi-api/test/health (kept running)" -ForegroundColor Cyan
} else {
    Write-Host "  poi-api:  http://127.0.0.1:$poiPort/poi-api/test/health" -ForegroundColor Cyan
}
Write-Host "  pva-api:  http://127.0.0.1:$pvaPort/pva-api/health" -ForegroundColor Cyan
