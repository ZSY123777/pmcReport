# ubuntu-run-pva: 部署 PVA 前端 + pva-service，不碰 poi-service
# 与 ubuntu-run.bat 同目录双击：ubuntu-run-pva.bat
#
# 用法:
#   .\ubuntu-run-pva.ps1
#   .\ubuntu-run-pva.ps1 -SkipFrontend   # 只更 jar（前端已由上次 ubuntu-run 打过）
#   .\ubuntu-run-pva.ps1 -SkipBuild      # 跳过 mvn，用现成 jar

param(
    [switch]$SkipFrontend,
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

function Write-Step([string]$Msg) {
    Write-Host ""
    Write-Host "========================" -ForegroundColor Cyan
    Write-Host $Msg -ForegroundColor Cyan
    Write-Host "========================" -ForegroundColor Cyan
}

function Write-UnixTextFile {
    param([string]$SourcePath, [string]$DestPath)
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

function Get-NpmCmd {
    $npm = (Get-Command npm.cmd -ErrorAction SilentlyContinue).Source
    if ($npm) { return $npm }
    $npm = (Get-Command npm -ErrorAction SilentlyContinue).Source
    if ($npm) { return $npm }
    throw "npm not found. Install Node.js, then retry."
}

function New-UnixStyleZip {
    param([string]$SourceDir, [string]$ZipPath)
    if (-not (Test-Path $SourceDir)) { throw "source not found: $SourceDir" }
    $zipDir = Split-Path $ZipPath -Parent
    if (-not (Test-Path $zipDir)) { New-Item -ItemType Directory -Force -Path $zipDir | Out-Null }
    if (Test-Path $ZipPath) { Remove-Item $ZipPath -Force }
    $zipFull = [IO.Path]::GetFullPath($ZipPath)
    Push-Location $SourceDir
    try {
        & tar.exe -a -cf $zipFull *
        if ($LASTEXITCODE -ne 0) { throw "tar zip failed: $zipFull" }
    } finally {
        Pop-Location
    }
    return $zipFull
}

function Resolve-FrontendZip {
    param($Config, [string]$StagingDir)

    $frontendDir = $Config["FRONTEND_DIR"]
    $distZip = $Config["FRONTEND_ZIP"]
    $distDir = Join-Path $frontendDir "dist"
    $distEntry = Join-Path $distDir "main\index.html"
    $stagingZip = Join-Path $StagingDir "dist.zip"
    $buildLog = Join-Path $StagingDir "npm-build-prod.log"
    [void](Get-NpmCmd)

    Write-Host "npm run build:prod ..." -ForegroundColor Yellow
    Write-Host "  log -> $buildLog" -ForegroundColor Gray
    Push-Location $frontendDir
    try {
        Clear-MpaProdBuildEnv
        cmd.exe /c "npm run build:prod > `"$buildLog`" 2>&1"
        $buildCode = $LASTEXITCODE
        if (-not (Test-Path -LiteralPath $distEntry)) {
            throw "npm run build:prod failed (exit=$buildCode). See $buildLog"
        }
        if ($null -ne $buildCode -and $buildCode -ne 0) {
            Write-Host "  note: npm exit=$buildCode but dist OK, continuing" -ForegroundColor DarkGray
        }
    } finally {
        Pop-Location
    }

    Write-Host "pack dist/ -> unix-style zip" -ForegroundColor Gray
    $packed = New-UnixStyleZip -SourceDir $distDir -ZipPath $stagingZip
    Copy-Item -LiteralPath $packed -Destination $distZip -Force
    return [string]$packed
}

function Ensure-PvaJar {
    param($Config, [switch]$ForceSkipBuild)

    $pvaDir = $Config["PVA_DIR"]
    $pvaJarName = if ($Config["PVA_JAR_NAME"]) { $Config["PVA_JAR_NAME"] } else { "pva-service.jar" }
    $jarPath = [string]$Config["PVA_DEPLOY_JAR_PATH"]
    $srcDir = Join-Path $pvaDir "src\main\java"

    if (-not (Test-Path -LiteralPath $pvaDir)) {
        throw "pva-service not found: $pvaDir"
    }

    if ($ForceSkipBuild) {
        if (-not (Test-SpringBootFatJar -JarPath $jarPath)) {
            $fallback = [string]$Config["PVA_JAR_PATH"]
            if (Test-SpringBootFatJar -JarPath $fallback) { return $fallback }
            throw "fat jar not found: $jarPath"
        }
        Write-Host "skip mvn, use $jarPath" -ForegroundColor Gray
        return [string]$jarPath
    }

    $needBuild = $false
    $reason = ""
    if (-not (Test-SpringBootFatJar -JarPath $jarPath)) {
        $needBuild = $true
        $reason = "deploy fat jar missing (will not overwrite running pva-service.jar)"
    } elseif (Test-Path $srcDir) {
        $newestSrc = Get-ChildItem -Path $srcDir -Filter *.java -Recurse -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
        if ($newestSrc -and $newestSrc.LastWriteTime -gt (Get-Item -LiteralPath $jarPath).LastWriteTime.AddSeconds(2)) {
            $needBuild = $true
            $reason = "java newer than deploy jar ($($newestSrc.Name) $($newestSrc.LastWriteTime.ToString('HH:mm:ss')) > jar $((Get-Item -LiteralPath $jarPath).LastWriteTime.ToString('HH:mm:ss')))"
        }
    }

    if (-not $needBuild) {
        Write-Host "pva deploy jar is newer than Java sources, skip mvn" -ForegroundColor Gray
        return [string]$jarPath
    }

    Write-Host "mvn package pva-service ($reason) ..." -ForegroundColor Yellow
    $mvnLog = Join-Path $ScriptsDir "logs\ubuntu-run-pva-mvn.log"
    return (Invoke-MvnPackageSidecar -ServiceDir $pvaDir -JarName $pvaJarName -LogPath $mvnLog)
}

function Test-XlsmContentTypes {
    param([string]$Path)
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $entry = $zip.GetEntry("[Content_Types].xml")
        if (-not $entry) { return $false }
        $reader = New-Object System.IO.StreamReader($entry.Open())
        $xml = $reader.ReadToEnd()
        $reader.Close()
        $binCount = ([regex]::Matches($xml, 'Extension="bin"')).Count
        return ($binCount -eq 1) -and $xml.Contains('PartName="/xl/vbaProject.bin"')
    } finally {
        $zip.Dispose()
    }
}

function Assert-ProdOnlyOfficeUrl {
    param([string]$ProdSecretsPath, [string]$RemoteIp)
    if (-not (Test-Path -LiteralPath $ProdSecretsPath)) { return }
    $line = Get-Content -LiteralPath $ProdSecretsPath -Encoding UTF8 |
        Where-Object { $_ -match '^\s*ONLYOFFICE_SERVER_URL\s*=' } |
        Select-Object -First 1
    if (-not $line) {
        Write-Host "  WARN: prod-app-secrets.env 未设 ONLYOFFICE_SERVER_URL，将用 jar 内默认值" -ForegroundColor Yellow
        return
    }
    if ($line -match 'ONLYOFFICE_SERVER_URL\s*=\s*http://([^:/\s]+)\s*$') {
        throw @"
ONLYOFFICE_SERVER_URL 不能写成不带端口的 http://$($Matches[1])。
当前服务器未把 /web-apps/ 反代到 19000，浏览器会报「无法加载 api.js」。
请在 部署脚本/scripts/prod-app-secrets.env 中改为：
  ONLYOFFICE_SERVER_URL=http://${RemoteIp}:19000
然后重新部署。
"@
    }
    if ($line -notmatch ':19000') {
        Write-Host "  WARN: ONLYOFFICE_SERVER_URL 未使用 :19000，请确认 DS 端口与 nginx 反代已配置" -ForegroundColor Yellow
    }
}

function Get-PvaVerifyVersionNo {
    return (Get-Date).ToString("yyyyMM")
}

function Verify-PvaServer {
    param([string]$HostName, [string]$StagingDir)
    $versionNo = Get-PvaVerifyVersionNo
    $health = (curl.exe -s -o NUL -w "%{http_code}" "http://${HostName}/pva-api/health")
    $inv = (curl.exe -s -o NUL -w "%{http_code}" "http://${HostName}/pva-api/inventory-edit?versionNo=$versionNo")
    $poi = (curl.exe -s -o NUL -w "%{http_code}" "http://${HostName}/poi-api/test/health")
    if ($health -ne "200") { throw "pva health check failed: HTTP $health" }
    if ($inv -eq "200") {
        Write-Host "  PVA health=$health inventory-edit=$inv (versionNo=$versionNo)" -ForegroundColor Green
    } elseif ($inv -eq "401") {
        Write-Host "  PVA health=$health inventory-edit=401 (需登录，服务正常)" -ForegroundColor Green
    } elseif ($inv -match '^[45]') {
        throw "inventory-edit failed: HTTP $inv (versionNo=$versionNo)"
    } else {
        throw "inventory-edit unreachable: HTTP $inv"
    }
    if ($poi -eq "200") {
        Write-Host "  POI still healthy=$poi (untouched)" -ForegroundColor Green
    } else {
        Write-Host "  WARN: poi-api health=$poi (this script did not restart POI)" -ForegroundColor Yellow
    }

    $ooJs = (curl.exe -s -o NUL -w "%{http_code}" --connect-timeout 8 `
        "http://${HostName}:19000/web-apps/apps/api/documents/api.js")
    if ($ooJs -ne "200") {
        throw "ONLYOFFICE api.js 不可达 (HTTP $ooJs): http://${HostName}:19000/... — 检查 DS 容器或 ONLYOFFICE_SERVER_URL"
    }
    Write-Host "  ONLYOFFICE api.js HTTP $ooJs (:19000)" -ForegroundColor Green

    $xlsm = Join-Path $StagingDir "verify-inventory-export.xlsm"
    $expCode = (curl.exe -s -o $xlsm -w "%{http_code}" "http://${HostName}/pva-api/inventory-edit/export?versionNo=$versionNo")
    if ($expCode -eq "401") {
        Write-Host "  inventory-edit/export=401（需登录，跳过匿名导出探测）" -ForegroundColor Green
    } elseif ($expCode -eq "200" -and (Test-Path $xlsm)) {
        if (-not (Test-XlsmContentTypes -Path $xlsm)) {
            throw "exported xlsm Content_Types invalid (duplicate bin or missing vba part)"
        }
        $sizeKb = [math]::Round((Get-Item $xlsm).Length / 1KB, 1)
        Write-Host "  Excel export OK (${sizeKb} KB, Content_Types valid)" -ForegroundColor Green
    } elseif ($expCode -ne "200") {
        Write-Host "  WARN: inventory-edit/export HTTP $expCode（未做匿名导出校验）" -ForegroundColor Yellow
    }
}

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

if (-not (Test-Path $StagingDir)) {
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
}

Write-Step "ubuntu-run-pva (frontend + pva-service; poi-service left running)"
Write-Host "  POI stays on remote :8081  |  this script = PVA :8082 + /pva* pages" -ForegroundColor Gray

$frontendZip = $null
if ($SkipFrontend) {
    Write-Step "frontend dist.zip"
    Write-Host "skip frontend build" -ForegroundColor Gray
} else {
    if (-not (Get-Command tar -ErrorAction SilentlyContinue)) {
        throw "tar not found (Windows 10+ includes it)"
    }
    Write-Step "frontend dist.zip"
    $frontendZip = Resolve-FrontendZip -Config $config -StagingDir $StagingDir
    Write-Host "OK frontend -> $frontendZip" -ForegroundColor Green
}

Write-Step "pva-service jar"
$jarPath = Ensure-PvaJar -Config $config -ForceSkipBuild:$SkipBuild
if ([string]::IsNullOrWhiteSpace($jarPath) -or -not (Test-Path -LiteralPath $jarPath)) {
    throw "pva jar path invalid: '$jarPath'"
}
# DLP：resources 里的 xlsx 打进 jar 时可能是密文；导出前用 python 读明文再 repack。
$ensurePlain = Join-Path ($config["PVA_DIR"]) "scripts\Ensure-PlainPpTemplateInJar.ps1"
if (Test-Path -LiteralPath $ensurePlain) {
    Write-Host "ensure plain PP template in jar ..." -ForegroundColor Yellow
    & powershell -NoProfile -ExecutionPolicy Bypass -File $ensurePlain -JarPath $jarPath -PvaDir $config["PVA_DIR"]
    if ($LASTEXITCODE -ne 0) { throw "Ensure-PlainPpTemplateInJar failed" }
}
$ensureQrPpt = Join-Path ($config["PVA_DIR"]) "scripts\Ensure-PlainQuarterlyPptInJar.ps1"
if (Test-Path -LiteralPath $ensureQrPpt) {
    Write-Host "ensure plain quarterly PPT in jar ..." -ForegroundColor Yellow
    & powershell -NoProfile -ExecutionPolicy Bypass -File $ensureQrPpt -JarPath $jarPath -PvaDir $config["PVA_DIR"]
    if ($LASTEXITCODE -ne 0) { throw "Ensure-PlainQuarterlyPptInJar failed" }
}
$jarInfo = Get-Item -LiteralPath $jarPath
Write-Host "OK pva -> $($jarInfo.FullName) ($([math]::Round($jarInfo.Length/1MB, 1)) MB)" -ForegroundColor Green

$remoteDir = $config["REMOTE_DIR"]
$remoteJar = $config["REMOTE_PVA_JAR"]
$hostName = $config["REMOTE_IP"]
$remoteScripts = "$remoteDir/scripts"

$frontendSh = Write-UnixTextFile `
    -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-deploy-frontend-only.sh") `
    -DestPath (Join-Path $StagingDir "ubuntu-remote-deploy-frontend-only.sh")
$restartSh = Write-UnixTextFile `
    -SourcePath (Join-Path $ScriptsDir "restart-pva-remote.sh") `
    -DestPath (Join-Path $StagingDir "restart-pva-remote.sh")

Write-Step "upload to Ubuntu $hostName"
Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteDir/jar $remoteDir/logs $remoteScripts"

    if ($frontendZip) {
        Write-Host "  upload dist.zip ..."
        Copy-ToRemote -Config $config -LocalPath $frontendZip -RemotePath $config["REMOTE_FRONTEND_ZIP"]
        Copy-ToRemote -Config $config -LocalPath $frontendSh -RemotePath "$remoteScripts/ubuntu-remote-deploy-frontend-only.sh"
        Write-Host "swap remote dist/ (no POI restart) ..." -ForegroundColor Yellow
        Invoke-RemoteCommand -Config $config -Command "chmod +x $remoteScripts/ubuntu-remote-deploy-frontend-only.sh && DEPLOY_DIR=$remoteDir bash $remoteScripts/ubuntu-remote-deploy-frontend-only.sh"
        Write-Host "OK frontend swapped -> $remoteDir/dist" -ForegroundColor Green
    }

    $readBinary = Join-Path ($config["PVA_DIR"]) "scripts\read_binary.py"
    if (-not (Test-Path -LiteralPath $readBinary)) {
        $readBinary = Join-Path ($config["PVA_DIR"]) "src\main\resources\scripts\read_binary.py"
    }
    foreach ($scriptName in @("read_binary.py", "repair_xlsx_openpyxl.py")) {
        $localScript = Join-Path ($config["PVA_DIR"]) "scripts\$scriptName"
        if (-not (Test-Path -LiteralPath $localScript)) {
            $localScript = Join-Path ($config["PVA_DIR"]) "src\main\resources\scripts\$scriptName"
        }
        if (Test-Path -LiteralPath $localScript) {
            Write-Host "  upload $scriptName ..."
            Copy-ToRemote -Config $config -LocalPath $localScript -RemotePath "$remoteScripts/$scriptName"
        }
    }

    Write-Host "  upload pva-service.jar ..."
    Copy-ToRemote -Config $config -LocalPath $jarPath -RemotePath $remoteJar
    $libSh = Write-UnixTextFile `
        -SourcePath (Join-Path $ScriptsDir "lib-pva-autofetch-env.sh") `
        -DestPath (Join-Path $StagingDir "lib-pva-autofetch-env.sh")
    Copy-ToRemote -Config $config -LocalPath $libSh -RemotePath "$remoteScripts/lib-pva-autofetch-env.sh"
    $secretsLibSh = Write-UnixTextFile `
        -SourcePath (Join-Path $ScriptsDir "lib-app-secrets-env.sh") `
        -DestPath (Join-Path $StagingDir "lib-app-secrets-env.sh")
    Copy-ToRemote -Config $config -LocalPath $secretsLibSh -RemotePath "$remoteScripts/lib-app-secrets-env.sh"
    $prodAppSecrets = Join-Path $ScriptsDir "prod-app-secrets.env"
    if (-not (Test-Path -LiteralPath $prodAppSecrets)) {
        throw "缺少 $prodAppSecrets（正式环境 DB 密码）。见 prod-app-secrets.env.example"
    }
    Assert-ProdOnlyOfficeUrl -ProdSecretsPath $prodAppSecrets -RemoteIp $config["REMOTE_IP"]
    Copy-ToRemote -Config $config -LocalPath $prodAppSecrets -RemotePath "$remoteDir/local-app-secrets.env.incoming"
    $mergePyLocal = Join-Path $ScriptsDir "merge-app-secrets-env.py"
    $mergePyStaged = Write-UnixTextFile -SourcePath $mergePyLocal -DestPath (Join-Path $StagingDir "merge-app-secrets-env.py")
    Copy-ToRemote -Config $config -LocalPath $mergePyStaged -RemotePath "$remoteScripts/merge-app-secrets-env.py"
    $mergeCmd = "python3 $remoteScripts/merge-app-secrets-env.py $remoteDir/local-app-secrets.env $remoteDir/local-app-secrets.env.incoming $remoteDir/local-app-secrets.env && rm -f $remoteDir/local-app-secrets.env.incoming"
    Invoke-RemoteCommand -Config $config -Command $mergeCmd | Out-Host
    Copy-ToRemote -Config $config -LocalPath $restartSh -RemotePath "$remoteScripts/restart-pva-remote.sh"
    Write-Host "restart pva-service (port 8082 only) ..." -ForegroundColor Yellow
    $out = Invoke-RemoteCommand -Config $config -Command "chmod +x $remoteScripts/restart-pva-remote.sh && DEPLOY_DIR=$remoteDir bash $remoteScripts/restart-pva-remote.sh"
    if ($out) { Write-Host $out }
    if ($out -match "\[restart-pva\] ERROR:") {
        throw "remote PVA restart failed; see output above"
    }
} finally {
    Disconnect-RemoteSession
}

Write-Step "verify production"
Verify-PvaServer -HostName $hostName -StagingDir $StagingDir

Write-Step "[Ubuntu] PVA done"
Write-Host "  page:   http://$hostName/pvaDashboard/" -ForegroundColor Cyan
Write-Host "  page:   http://$hostName/pvaInventoryEdit/" -ForegroundColor Cyan
Write-Host "  api:    http://$hostName/pva-api/health" -ForegroundColor Cyan
Write-Host "  jar:    $remoteJar" -ForegroundColor Green
Write-Host "  poi:    untouched on :8081" -ForegroundColor Green
