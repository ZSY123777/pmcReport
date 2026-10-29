# ubuntu-run: 先打生产前端（及必要时重编 jar）-> SSH 上传 -> remote deploy
# 不停本地 Win 服务。win-run 只起 npm run dev，不会更新 dist/，所以这里必须 build:prod。
#
# 用法:
#   .\ubuntu-run.ps1                    # 全量：前端 + poi + pva + agent（本地 win-run 可继续跑）
#   .\ubuntu-run.ps1 -PvaOnly           # 仅 PVA：前端 + pva.jar + 只重启 :8082（等同原 deploy-pva + 前端）
#   .\ubuntu-run.ps1 -PvaOnly -SkipFrontend -SkipBuild   # 仅更 pva jar（原 deploy-pva.ps1）
#   .\ubuntu-run.ps1 -Version 20260831-132045-a1b2c3d  # 仅切换已上传版本
#   .\ubuntu-run.ps1 -ListVersions      # 查看远端版本列表

param(
    [string]$Version = "",
    [switch]$ListVersions,
    [switch]$PvaOnly,
    [switch]$SkipFrontend,
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$DeployRoot = $ScriptsDir
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")
. (Join-Path $ScriptsDir "lib-version.ps1")

if ($ListVersions) {
    & (Join-Path $ScriptsDir "ubuntu-list-versions.ps1")
    return
}

if ($PvaOnly) {
    if ($Version) {
        throw "-PvaOnly 不能与 -Version 同用；全量版本切换请去掉 -PvaOnly"
    }
    & (Join-Path $ScriptsDir "ubuntu-run-pva.ps1") -SkipFrontend:$SkipFrontend -SkipBuild:$SkipBuild
    return
}

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh
$versionPlan = Resolve-DeployVersionParam -Config $config -VersionParam $Version

if ($versionPlan.mode -eq "list") {
    & (Join-Path $ScriptsDir "ubuntu-list-versions.ps1")
    return
}

function Write-Step([string]$Msg) {
    Write-Host ""
    Write-Host "========================" -ForegroundColor Cyan
    Write-Host $Msg -ForegroundColor Cyan
    Write-Host "========================" -ForegroundColor Cyan
}

function Get-NpmCmd {
    $npm = (Get-Command npm.cmd -ErrorAction SilentlyContinue).Source
    if ($npm) { return $npm }
    $npm = (Get-Command npm -ErrorAction SilentlyContinue).Source
    if ($npm) { return $npm }
    throw "npm not found. Install Node.js, then retry."
}

function New-UnixStyleZip {
    param(
        [string]$SourceDir,
        [string]$ZipPath
    )
    if (-not (Test-Path $SourceDir)) {
        throw "source not found: $SourceDir"
    }
    $zipDir = Split-Path $ZipPath -Parent
    if (-not (Test-Path $zipDir)) {
        New-Item -ItemType Directory -Force -Path $zipDir | Out-Null
    }
    if (Test-Path $ZipPath) { Remove-Item $ZipPath -Force }

    # Windows Compress-Archive 会写入反斜杠路径，Linux unzip 失败；改用 tar 打 zip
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

    Write-Host "npm run build:prod (win-run 的 dev 不会更新 dist/) ..." -ForegroundColor Yellow
    Write-Host "  log -> $buildLog" -ForegroundColor Gray
    Push-Location $frontendDir
    try {
        cmd.exe /c "npm run build:prod > `"$buildLog`" 2>&1 & exit /b %ERRORLEVEL%"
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

    Write-Host "pack dist/ -> unix-style zip (no backslash paths)" -ForegroundColor Gray
    $packed = New-UnixStyleZip -SourceDir $distDir -ZipPath $stagingZip
    if ([string]::IsNullOrWhiteSpace($packed) -or -not (Test-Path -LiteralPath $packed)) {
        throw "frontend zip not created: $packed"
    }
    Copy-Item -LiteralPath $packed -Destination $distZip -Force
    return [string]$packed
}

function Ensure-BackendJar {
    param($Config)

    $backendDir = $Config["BACKEND_DIR"]
    $jarName = if ($Config["BACKEND_JAR_NAME"]) { $Config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
    $jarPath = [string]$Config["BACKEND_DEPLOY_JAR_PATH"]
    $srcDir = Join-Path $backendDir "src\main\java"
    $needBuild = $false
    $reason = ""

    if (-not (Test-SpringBootFatJar -JarPath $jarPath)) {
        $needBuild = $true
        $reason = "deploy fat jar missing (will not upload the running thin/locked poi-service.jar)"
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
        Write-Host "deploy jar is newer than Java sources, skip mvn" -ForegroundColor Gray
        return [string]$jarPath
    }

    Write-Host "mvn package ($reason) ..." -ForegroundColor Yellow
    $mvnLog = Join-Path $ScriptsDir "logs\ubuntu-run-mvn.log"
    return (Invoke-MvnPackageSidecar -ServiceDir $backendDir -JarName $jarName -LogPath $mvnLog)
}

function Test-SkipPvaService {
    param($Config)
    $v = [string]$Config["SKIP_PVA_SERVICE"]
    if ([string]::IsNullOrWhiteSpace($v)) { return $false }
    $v = $v.Trim().ToLowerInvariant()
    return ($v -eq "1" -or $v -eq "true" -or $v -eq "yes")
}

function Ensure-PvaJar {
    param($Config)

    if (Test-SkipPvaService -Config $Config) {
        Write-Host "SKIP_PVA_SERVICE=1: skip pva-service mvn package" -ForegroundColor Yellow
        return ""
    }

    $pvaDir = $Config["PVA_DIR"]
    $pvaJarName = if ($Config["PVA_JAR_NAME"]) { $Config["PVA_JAR_NAME"] } else { "pva-service.jar" }
    $jarPath = [string]$Config["PVA_DEPLOY_JAR_PATH"]
    $srcDir = Join-Path $pvaDir "src\main\java"
    $needBuild = $false
    $reason = ""

    if (-not (Test-Path -LiteralPath $pvaDir)) {
        throw "pva-service not found: $pvaDir"
    }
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
    $mvnLog = Join-Path $ScriptsDir "logs\ubuntu-run-mvn-pva.log"
    return (Invoke-MvnPackageSidecar -ServiceDir $pvaDir -JarName $pvaJarName -LogPath $mvnLog)
}

function Write-UnixTextFile {
    param(
        [string]$SourcePath,
        [string]$DestPath
    )
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

function Invoke-RemoteDeploy {
    param(
        $Config,
        [string]$RemoteDir,
        [string]$RemoteAgent,
        [string]$RemoteJarNew,
        [string]$DeployVersionId = ""
    )
    $remoteScripts = "$RemoteDir/scripts"
    $activateSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-activate-version.sh") -DestPath (Join-Path $StagingDir "ubuntu-remote-activate-version.sh")
    Copy-ToRemote -Config $Config -LocalPath $activateSh -RemotePath "$remoteScripts/ubuntu-remote-activate-version.sh"
    Invoke-RemoteCommand -Config $Config -Command "chmod +x $remoteScripts/ubuntu-remote-activate-version.sh"

    if ($versionPlan.mode -eq "activate") {
        Write-Step "[Ubuntu] activate version $($versionPlan.versionId)"
        $actCmd = "DEPLOY_DIR=$RemoteDir AGENT_DIR=$RemoteAgent DEPLOY_VERSION=$($versionPlan.versionId) bash $remoteScripts/ubuntu-remote-activate-version.sh"
        Invoke-RemoteCommand -Config $Config -Command $actCmd
    }

    Write-Step "[Ubuntu] remote deploy.sh"
    $verEnv = if ($DeployVersionId) { "DEPLOY_VERSION=$DeployVersionId " } else { "" }
    $remotePvaJarNew = $Config["REMOTE_PVA_JAR"] + ".new"
    $remoteCmd = "${verEnv}chmod +x $RemoteDir/deploy.sh && DEPLOY_DIR=$RemoteDir AGENT_DIR=$RemoteAgent BACKEND_JAR_NEW_PATH=$RemoteJarNew PVA_JAR_NEW_PATH=$remotePvaJarNew bash $RemoteDir/deploy.sh"
    Invoke-RemoteCommand -Config $Config -Command $remoteCmd
}

if ($versionPlan.mode -eq "activate") {
    Write-Step "ubuntu-run (activate existing version: $($versionPlan.versionId))"
    $remoteDir = $config["REMOTE_DIR"]
    $remoteAgent = $config["REMOTE_AGENT_DIR"].TrimEnd('/')
    $remoteJarNew = $config["REMOTE_BACKEND_JAR"] + ".new"
    try {
        Connect-RemoteSession -Config $config
        Invoke-RemoteDeploy -Config $config -RemoteDir $remoteDir -RemoteAgent $remoteAgent -RemoteJarNew $remoteJarNew -DeployVersionId $versionPlan.versionId
        Write-Step "[Ubuntu] done (activated $($versionPlan.versionId))"
        & (Join-Path $ScriptsDir "ubuntu-list-versions.ps1") -ConfigPath $config["_CONFIG_PATH"]
    } finally {
        Disconnect-RemoteSession
    }
    return
}

Write-Step "ubuntu-run (build prod frontend, then upload; local services keep running)"
Write-Host "  本地 win-run / poi-service.jar 占用无妨：mvn 使用 -Pdeploy-sidecar -> target/deploy-build/" -ForegroundColor Gray
Write-Host "  win-run = localhost:8091 npm run dev  |  this script = npm run build:prod -> 141" -ForegroundColor Gray

if (-not (Get-Command tar -ErrorAction SilentlyContinue)) {
    throw "tar not found (Windows 10+ includes it)"
}

if (-not (Test-Path $StagingDir)) {
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
}

# ---------- 1. frontend zip ----------
Write-Step "frontend dist.zip"
$frontendZip = Resolve-FrontendZip -Config $config -StagingDir $StagingDir
if ([string]::IsNullOrWhiteSpace($frontendZip) -or -not (Test-Path -LiteralPath $frontendZip)) {
    throw "frontend zip path invalid: '$frontendZip'"
}
Write-Host "OK frontend -> $frontendZip" -ForegroundColor Green

# ---------- 2. backend jar ----------
Write-Step "backend jar"
$jarPath = Ensure-BackendJar -Config $config
if ([string]::IsNullOrWhiteSpace($jarPath) -or -not (Test-Path -LiteralPath $jarPath)) {
    throw "backend jar path invalid: '$jarPath'"
}
Write-Host "OK backend -> $jarPath ($([math]::Round((Get-Item -LiteralPath $jarPath).Length/1MB, 1)) MB fat jar)" -ForegroundColor Green

# ---------- 2b. pva-service jar ----------
Write-Step "pva-service jar"
$skipPva = Test-SkipPvaService -Config $config
$pvaJarPath = ""
$pvaJarName = if ($config["PVA_JAR_NAME"]) { $config["PVA_JAR_NAME"] } else { "pva-service.jar" }
$pvaJarSha = ""
if ($skipPva) {
    Write-Host "SKIP_PVA_SERVICE=1: skip pva jar build/upload/restart" -ForegroundColor Yellow
} else {
    $pvaJarPath = Ensure-PvaJar -Config $config
    if ([string]::IsNullOrWhiteSpace($pvaJarPath) -or -not (Test-Path -LiteralPath $pvaJarPath)) {
        throw "pva jar path invalid: '$pvaJarPath'"
    }
    $ensurePlain = Join-Path ($config["PVA_DIR"]) "scripts\Ensure-PlainPpTemplateInJar.ps1"
    if (Test-Path -LiteralPath $ensurePlain) {
        Write-Host "ensure plain PP template in jar ..." -ForegroundColor Yellow
        & powershell -NoProfile -ExecutionPolicy Bypass -File $ensurePlain -JarPath $pvaJarPath -PvaDir $config["PVA_DIR"]
        if ($LASTEXITCODE -ne 0) { throw "Ensure-PlainPpTemplateInJar failed" }
    }
    Write-Host "OK pva -> $pvaJarPath" -ForegroundColor Green
    $pvaJarSha = Get-FileSha256Hex -Path $pvaJarPath
}

# ---------- 3. secrets（密码空则跳过，保留服务器已有 secrets.env）----------
$stagingSecrets = $null
if (Test-HasIportalPassword -Config $config) {
    Write-Step "remote secrets.env"
    $stagingSecrets = Join-Path $StagingDir "secrets.env"
    Write-AgentSecretsFile -Config $config -TargetPath $stagingSecrets
    Write-Host "OK secrets -> $stagingSecrets" -ForegroundColor Green
} else {
    Write-Step "remote secrets.env (skip)"
    Write-Host "IPORTAL_PASSWORD 未填：不上传 secrets.env，保留远端已有凭证" -ForegroundColor Yellow
}

# ---------- version manifest ----------
$deployVersionId = New-DeployVersionId -RepoRoot $config["_REPO_ROOT"] -ReleasesDir (Join-Path $config["_REPO_ROOT"] ".local-deploy\releases")
Write-Step "deploy version: $deployVersionId"
$jarName = if ($config["BACKEND_JAR_NAME"]) { $config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
$agentSha = ""
$frontendSha = Get-FileSha256Hex -Path $frontendZip
$jarSha = Get-FileSha256Hex -Path $jarPath

# ---------- 4. desktop-agent ----------
Write-Step "pack desktop-agent"
$agentTgz = Join-Path $StagingDir "desktop-agent-deploy.tgz"
if (Test-Path $agentTgz) { Remove-Item $agentTgz -Force }
$agentRoot = $config["AGENT_DIR"]
$agentVersionFile = Join-Path $agentRoot "DEPLOY_VERSION.json"
try {
    Write-AgentDeployVersionFile -Path $agentVersionFile -VersionId $deployVersionId -RepoRoot $config["_REPO_ROOT"]
    Push-Location $config["_REPO_ROOT"]
    try {
        & tar --exclude="desktop-agent/.venv" `
            --exclude="desktop-agent/**/.venv" `
            --exclude="desktop-agent/**/__pycache__" `
            --exclude="desktop-agent/.env" `
            --exclude="desktop-agent/data/chrome-profile" `
            --exclude="desktop-agent/data/staging" `
            --exclude="desktop-agent/data/downloads" `
            -czf $agentTgz desktop-agent
        if ($LASTEXITCODE -ne 0) { throw "tar desktop-agent failed" }
    } finally {
        Pop-Location
    }
} finally {
    if (Test-Path $agentVersionFile) { Remove-Item $agentVersionFile -Force }
}
Test-LocalGzipTar -Path $agentTgz
$agentSha = Get-FileSha256Hex -Path $agentTgz
Write-Host "OK agent -> $agentTgz" -ForegroundColor Green

$manifestComponents = @{
    agent = @{
        file = "desktop-agent.tgz"
        sha256 = $agentSha
        marker = "desktop-agent/DEPLOY_VERSION.json"
    }
    frontend = @{
        file = "dist.zip"
        sha256 = $frontendSha
    }
    backend = @{
        file = $jarName
        sha256 = $jarSha
    }
}
if (-not $skipPva) {
    $manifestComponents.pva = @{
        file = $pvaJarName
        sha256 = $pvaJarSha
    }
}
$manifest = New-DeployManifestObject -VersionId $deployVersionId -RepoRoot $config["_REPO_ROOT"] -Components $manifestComponents
$manifestPath = Join-Path $StagingDir "deploy.version.json"
Write-DeployManifestFile -Path $manifestPath -ManifestObject $manifest
Write-Host "OK manifest -> $manifestPath" -ForegroundColor Green

# ---------- 5. upload ----------
Write-Step "upload to Ubuntu $($config['REMOTE_IP'])"
$remoteDir = $config["REMOTE_DIR"]
$remoteAgent = $config["REMOTE_AGENT_DIR"].TrimEnd('/')
# Do not use Split-Path here; use unix path substring only
if (-not $remoteAgent.Contains('/')) {
    throw "REMOTE_AGENT_DIR must be absolute unix path, got: $remoteAgent"
}
$remoteParent = $remoteAgent.Substring(0, $remoteAgent.LastIndexOf('/'))
$remoteScripts = "$remoteDir/scripts"
# Upload jars as .new first so remote can roll back if swap fails
$remoteJarNew = $config["REMOTE_BACKEND_JAR"] + ".new"
$remotePvaJarNew = $config["REMOTE_PVA_JAR"] + ".new"
Write-Host "  unpack agent to: $remoteParent/desktop-agent" -ForegroundColor Gray

try {
    Connect-RemoteSession -Config $config

    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteDir/jar $remoteDir/logs $remoteScripts $remoteAgent/data $remoteDir/releases/$deployVersionId"

    $deployConfig = Write-UnixTextFile -SourcePath (Join-Path $DeployRoot "deploy.config") -DestPath (Join-Path $StagingDir "deploy.config")
    $remoteDeploySh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-deploy.sh") -DestPath (Join-Path $StagingDir "ubuntu-remote-deploy.sh")
    $remoteStopSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-stop.sh") -DestPath (Join-Path $StagingDir "ubuntu-remote-stop.sh")
    $compatDeploySh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "deploy.sh") -DestPath (Join-Path $StagingDir "deploy.sh")
    $cleanupSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "cleanup-old-backups.sh") -DestPath (Join-Path $StagingDir "cleanup-old-backups.sh")
    $deployControlSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "deploy-control.sh") -DestPath (Join-Path $StagingDir "deploy-control.sh")
    $pvaAutofetchLibSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "lib-pva-autofetch-env.sh") -DestPath (Join-Path $StagingDir "lib-pva-autofetch-env.sh")
    $appSecretsLibSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "lib-app-secrets-env.sh") -DestPath (Join-Path $StagingDir "lib-app-secrets-env.sh")

    $uploads = @(
        @{ Local = $remoteDeploySh; Remote = "$remoteDir/deploy.sh"; Label = "deploy.sh" },
        @{ Local = $remoteStopSh; Remote = "$remoteDir/stop.sh"; Label = "stop.sh" },
        @{ Local = $deployConfig; Remote = "$remoteDir/deploy.config"; Label = "deploy.config" },
        @{ Local = $remoteDeploySh; Remote = "$remoteScripts/ubuntu-remote-deploy.sh"; Label = "scripts/ubuntu-remote-deploy.sh" },
        @{ Local = $remoteStopSh; Remote = "$remoteScripts/ubuntu-remote-stop.sh"; Label = "scripts/ubuntu-remote-stop.sh" },
        @{ Local = $compatDeploySh; Remote = "$remoteScripts/deploy.sh"; Label = "scripts/deploy.sh" },
        @{ Local = $cleanupSh; Remote = "$remoteScripts/cleanup-old-backups.sh"; Label = "scripts/cleanup-old-backups.sh" },
        @{ Local = $deployControlSh; Remote = "$remoteScripts/deploy-control.sh"; Label = "scripts/deploy-control.sh" },
        @{ Local = $pvaAutofetchLibSh; Remote = "$remoteScripts/lib-pva-autofetch-env.sh"; Label = "scripts/lib-pva-autofetch-env.sh" },
        @{ Local = $appSecretsLibSh; Remote = "$remoteScripts/lib-app-secrets-env.sh"; Label = "scripts/lib-app-secrets-env.sh" },
        @{ Local = $manifestPath; Remote = "$remoteDir/deploy.version.json"; Label = "deploy.version.json (live)" },
        @{ Local = $manifestPath; Remote = "$remoteDir/releases/$deployVersionId/manifest.json"; Label = "manifest (release)" },
        @{ Local = $frontendZip; Remote = $config["REMOTE_FRONTEND_ZIP"]; Label = "dist.zip" },
        @{ Local = $frontendZip; Remote = "$remoteDir/releases/$deployVersionId/dist.zip"; Label = "dist.zip (release)" },
        @{ Local = $jarPath; Remote = $remoteJarNew; Label = "backend jar (new)" },
        @{ Local = $jarPath; Remote = "$remoteDir/releases/$deployVersionId/$jarName"; Label = "backend jar (release)" },
        @{ Local = (Join-Path $ScriptsDir "nginx-ubuntu.conf"); Remote = "$remoteDir/nginx-ubuntu.conf"; Label = "nginx-ubuntu.conf" },
        @{ Local = $agentTgz; Remote = "/tmp/desktop-agent-deploy.tgz"; Label = "desktop-agent.tgz" },
        @{ Local = $agentTgz; Remote = "$remoteDir/releases/$deployVersionId/desktop-agent.tgz"; Label = "desktop-agent.tgz (release)" }
    )
    if ($stagingSecrets) {
        $uploads += @{ Local = $stagingSecrets; Remote = "$remoteAgent/data/secrets.env"; Label = "agent secrets.env" }
    }
    # 正式机只上传 prod-app-secrets.env（ProjMTR）；禁止上传本地 BudgetDB/SA 的 local-app-secrets.env
    $prodAppSecrets = Join-Path $ScriptsDir "prod-app-secrets.env"
    if (Test-Path -LiteralPath $prodAppSecrets) {
        $uploads += @{ Local = $prodAppSecrets; Remote = "$remoteDir/local-app-secrets.env"; Label = "prod-app-secrets.env -> local-app-secrets.env" }
    } else {
        throw "缺少 $prodAppSecrets（从 prod-app-secrets.env.example 复制并填 ProjmtrUser 密码）。勿用本地 local-app-secrets.env 部署。"
    }
    if (-not $skipPva) {
        $readBinary = Join-Path ($config["PVA_DIR"]) "scripts\read_binary.py"
        if (-not (Test-Path -LiteralPath $readBinary)) {
            $readBinary = Join-Path ($config["PVA_DIR"]) "src\main\resources\scripts\read_binary.py"
        }
        $uploads += @(
            @{ Local = $pvaJarPath; Remote = $remotePvaJarNew; Label = "pva jar (new)" },
            @{ Local = $pvaJarPath; Remote = "$remoteDir/releases/$deployVersionId/$pvaJarName"; Label = "pva jar (release)" }
        )
        if (Test-Path -LiteralPath $readBinary) {
            $uploads += @(
                @{ Local = $readBinary; Remote = "$remoteScripts/read_binary.py"; Label = "read_binary.py" }
            )
        }
    }

    foreach ($item in $uploads) {
        $localPath = [string]$item.Local
        if ([string]::IsNullOrWhiteSpace($localPath)) {
            throw "empty Local path for upload item: $($item.Label)"
        }
        if (-not (Test-Path -LiteralPath $localPath)) {
            throw "missing upload file ($($item.Label)): $localPath"
        }
        Write-Host "  upload $($item.Label) ..."
        if ($item.Label -like "desktop-agent.tgz*") {
            Copy-ToRemoteVerified -Config $config -LocalPath $localPath -RemotePath $item.Remote -TestGzip
        } else {
            Copy-ToRemote -Config $config -LocalPath $localPath -RemotePath $item.Remote
        }
    }

    if ($skipPva) {
        # 清掉上次失败留下的 .new，避免 deploy.sh 误换上坏 jar
        Invoke-RemoteCommand -Config $config -Command "rm -f $remotePvaJarNew" | Out-Null
    }

    Write-Host "  refresh agent.tgz -> /tmp (pre-unpack verify) ..." -ForegroundColor Gray
    Copy-ToRemoteVerified -Config $config -LocalPath $agentTgz -RemotePath "/tmp/desktop-agent-deploy.tgz" -TestGzip

    $unpackCmd = @"
bash -lc 'set -euo pipefail; mkdir -p "$remoteParent"; gzip -t /tmp/desktop-agent-deploy.tgz; tar -xzf /tmp/desktop-agent-deploy.tgz -C "$remoteParent"; test -f "$remoteAgent/run.py"; test -f "$remoteAgent/scripts/ubuntu/start.sh"; rm -f /tmp/desktop-agent-deploy.tgz; chmod +x "$remoteDir/deploy.sh" "$remoteDir/stop.sh" "$remoteAgent/run.py" "$remoteAgent/run.sh" "$remoteAgent/stop.sh" "$remoteAgent/scripts/ubuntu/"*.sh 2>/dev/null || true; cp -f "$remoteDir/deploy.config" "$remoteAgent/deploy.config" 2>/dev/null || true; echo AGENT_OK'
"@
    $unpackCmd = ($unpackCmd -replace "`r", "").Trim()
    Invoke-RemoteCommand -Config $config -Command $unpackCmd
    Write-Host "OK agent unpacked -> $remoteAgent" -ForegroundColor Green

    Write-Host "OK all files uploaded" -ForegroundColor Green
    $winUser = if ($env:USERNAME) { $env:USERNAME } else { "windows" }
    $regCmd = "chmod +x $remoteScripts/deploy-control.sh && DEPLOY_DIR=$remoteDir AGENT_DIR=$remoteAgent bash $remoteScripts/deploy-control.sh register $deployVersionId $winUser uploaded"
    try {
        Invoke-RemoteCommand -Config $config -Command $regCmd | Out-Null
        Write-Host "OK version registered: $deployVersionId" -ForegroundColor Green
    } catch {
        Write-Host "warn: register version failed (non-fatal): $_" -ForegroundColor Yellow
    }
    Write-Host "  version: $deployVersionId" -ForegroundColor Cyan
    Write-Host "  agent sha256:   $agentSha" -ForegroundColor Gray
    Write-Host "  frontend sha256: $frontendSha" -ForegroundColor Gray
    Write-Host "  backend sha256:  $jarSha" -ForegroundColor Gray
    if ($skipPva) {
        Write-Host "  pva:            SKIPPED (SKIP_PVA_SERVICE=1)" -ForegroundColor Yellow
    } else {
        Write-Host "  pva sha256:      $pvaJarSha" -ForegroundColor Gray
    }

    # ---------- 6. remote deploy ----------
    Invoke-RemoteDeploy -Config $config -RemoteDir $remoteDir -RemoteAgent $remoteAgent -RemoteJarNew $remoteJarNew -DeployVersionId $deployVersionId

    Write-Step "[Ubuntu] done"
    Write-Host "  active version:  $deployVersionId" -ForegroundColor Green
    Write-Host "  remote frontend: $remoteDir/dist" -ForegroundColor Green
    Write-Host "  remote backend:  $($config['REMOTE_BACKEND_JAR'])" -ForegroundColor Green
    Write-Host "  remote agent:    $remoteAgent" -ForegroundColor Green
    Write-Host "  remote scripts:  $remoteScripts" -ForegroundColor Green

    # 启动完成后后台清旧备份：最多 10 份。不等待、不检查、不汇报。
    $cleanupCmd = "chmod +x $remoteScripts/cleanup-old-backups.sh; nohup bash $remoteScripts/cleanup-old-backups.sh 10 $remoteDir/.rollback >/dev/null 2>&1 &"
    try { Invoke-RemoteCommand -Config $config -Command $cleanupCmd | Out-Null } catch { }
} finally {
    Disconnect-RemoteSession
}
