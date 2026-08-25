# ubuntu-run: 先打生产前端（及必要时重编 jar）-> SSH 上传 -> remote deploy
# 不停本地 Win 服务。win-run 只起 npm run dev，不会更新 dist/，所以这里必须 build:prod。

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$DeployRoot = $ScriptsDir
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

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
        # 用 cmd 重定向：Browserslist 等写到 stderr 的警告，在 $ErrorActionPreference=Stop
        # 下会被 PowerShell 当成 NativeCommandError 中断；且原生 & npm *> 会污染返回值。
        cmd.exe /c "npm run build:prod > `"$buildLog`" 2>&1"
        $buildCode = $LASTEXITCODE
        if ($buildCode -ne 0) {
            throw "npm run build:prod failed (exit=$buildCode). See $buildLog"
        }
        if (-not (Test-Path $distEntry)) {
            throw "build finished but $distEntry not found. See $buildLog"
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

    $jarPath = [string]$Config["BACKEND_JAR_PATH"]
    $backendDir = $Config["BACKEND_DIR"]
    $srcDir = Join-Path $backendDir "src\main\java"
    $needBuild = $false
    $reason = ""

    if (-not (Test-Path -LiteralPath $jarPath)) {
        $needBuild = $true
        $reason = "jar missing"
    } elseif (Test-Path $srcDir) {
        $newestSrc = Get-ChildItem -Path $srcDir -Filter *.java -Recurse -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
        if ($newestSrc -and $newestSrc.LastWriteTime -gt (Get-Item -LiteralPath $jarPath).LastWriteTime.AddSeconds(2)) {
            $needBuild = $true
            $reason = "java newer than jar ($($newestSrc.Name) $($newestSrc.LastWriteTime.ToString('HH:mm:ss')) > jar $((Get-Item -LiteralPath $jarPath).LastWriteTime.ToString('HH:mm:ss')))"
        }
    }

    if (-not $needBuild) {
        Write-Host "jar is newer than Java sources, skip mvn" -ForegroundColor Gray
        return [string]$jarPath
    }

    Write-Host "mvn package ($reason) ..." -ForegroundColor Yellow
    $mvnLog = Join-Path $ScriptsDir "logs\ubuntu-run-mvn.log"
    $logDir = Split-Path $mvnLog -Parent
    if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Force -Path $logDir | Out-Null }
    Push-Location $backendDir
    try {
        cmd.exe /c "mvn package -DskipTests > `"$mvnLog`" 2>&1"
        if (($LASTEXITCODE -ne 0) -or -not (Test-Path -LiteralPath $jarPath)) {
            throw "mvn package failed (jar may be locked by local java -jar). See $mvnLog"
        }
    } finally {
        Pop-Location
    }
    return [string]$jarPath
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

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

Write-Step "ubuntu-run (build prod frontend, then upload; local services keep running)"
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
Write-Host "OK backend -> $jarPath" -ForegroundColor Green

# ---------- 3. secrets ----------
Write-Step "remote secrets.env"
$stagingSecrets = Join-Path $StagingDir "secrets.env"
Write-AgentSecretsFile -Config $config -TargetPath $stagingSecrets
Write-Host "OK secrets -> $stagingSecrets" -ForegroundColor Green

# ---------- 4. desktop-agent ----------
Write-Step "pack desktop-agent"
$agentTgz = Join-Path $StagingDir "desktop-agent-deploy.tgz"
if (Test-Path $agentTgz) { Remove-Item $agentTgz -Force }
Push-Location $config["_REPO_ROOT"]
& tar --exclude="desktop-agent/.venv" `
    --exclude="desktop-agent/**/.venv" `
    --exclude="desktop-agent/**/__pycache__" `
    --exclude="desktop-agent/.env" `
    --exclude="desktop-agent/data/chrome-profile" `
    --exclude="desktop-agent/data/staging" `
    --exclude="desktop-agent/data/downloads" `
    -czf $agentTgz desktop-agent
if ($LASTEXITCODE -ne 0) { throw "tar desktop-agent failed" }
Pop-Location
Write-Host "OK agent -> $agentTgz" -ForegroundColor Green

# ---------- 5. upload ----------
Write-Step "upload to Ubuntu $($config['REMOTE_IP'])"
$remoteDir = $config["REMOTE_DIR"]
$remoteAgent = $config["REMOTE_AGENT_DIR"].TrimEnd('/')
# 禁止用 Split-Path：Windows 会变成 \home\l\local，Linux 解压到错误目录
$remoteParent = if ($remoteAgent.Contains('/')) {
    $remoteAgent.Substring(0, $remoteAgent.LastIndexOf('/'))
} else {
    throw "REMOTE_AGENT_DIR must be absolute unix path, got: $remoteAgent"
}
$remoteScripts = "$remoteDir/scripts"
    # 上传到 .new，避免 scp 覆盖旧 jar，导致远端无法回滚到上一个可用版本
    $remoteJarNew = $config["REMOTE_BACKEND_JAR"] + ".new"
Write-Host "  unpack agent to: $remoteParent/desktop-agent" -ForegroundColor Gray

try {
    Connect-RemoteSession -Config $config

    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteDir/jar $remoteDir/logs $remoteScripts $remoteAgent/data"

    $deployConfig = Write-UnixTextFile -SourcePath (Join-Path $DeployRoot "deploy.config") -DestPath (Join-Path $StagingDir "deploy.config")
    $remoteDeploySh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-deploy.sh") -DestPath (Join-Path $StagingDir "ubuntu-remote-deploy.sh")
    $remoteStopSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-stop.sh") -DestPath (Join-Path $StagingDir "ubuntu-remote-stop.sh")
    $compatDeploySh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "deploy.sh") -DestPath (Join-Path $StagingDir "deploy.sh")
    $cleanupSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "cleanup-old-backups.sh") -DestPath (Join-Path $StagingDir "cleanup-old-backups.sh")

    $uploads = @(
        @{ Local = $remoteDeploySh; Remote = "$remoteDir/deploy.sh"; Label = "deploy.sh" },
        @{ Local = $remoteStopSh; Remote = "$remoteDir/stop.sh"; Label = "stop.sh" },
        @{ Local = $deployConfig; Remote = "$remoteDir/deploy.config"; Label = "deploy.config" },
        @{ Local = $remoteDeploySh; Remote = "$remoteScripts/ubuntu-remote-deploy.sh"; Label = "scripts/ubuntu-remote-deploy.sh" },
        @{ Local = $remoteStopSh; Remote = "$remoteScripts/ubuntu-remote-stop.sh"; Label = "scripts/ubuntu-remote-stop.sh" },
        @{ Local = $compatDeploySh; Remote = "$remoteScripts/deploy.sh"; Label = "scripts/deploy.sh" },
        @{ Local = $cleanupSh; Remote = "$remoteScripts/cleanup-old-backups.sh"; Label = "scripts/cleanup-old-backups.sh" },
        @{ Local = $stagingSecrets; Remote = "$remoteAgent/data/secrets.env"; Label = "agent secrets.env" },
        @{ Local = $frontendZip; Remote = $config["REMOTE_FRONTEND_ZIP"]; Label = "dist.zip" },
        @{ Local = $jarPath; Remote = $remoteJarNew; Label = "backend jar (new)" },
        @{ Local = $agentTgz; Remote = "/tmp/desktop-agent-deploy.tgz"; Label = "desktop-agent.tgz" }
    )

    foreach ($item in $uploads) {
        $localPath = [string]$item.Local
        if ([string]::IsNullOrWhiteSpace($localPath)) {
            throw "empty Local path for upload item: $($item.Label)"
        }
        if (-not (Test-Path -LiteralPath $localPath)) {
            throw "missing upload file ($($item.Label)): $localPath"
        }
        Write-Host "  upload $($item.Label) ..."
        Copy-ToRemote -Config $config -LocalPath $localPath -RemotePath $item.Remote
    }

    $unpackCmd = @"
bash -lc 'set -euo pipefail; mkdir -p "$remoteParent"; tar -xzf /tmp/desktop-agent-deploy.tgz -C "$remoteParent"; test -f "$remoteAgent/run.py"; test -f "$remoteAgent/scripts/ubuntu/start.sh"; rm -f /tmp/desktop-agent-deploy.tgz; chmod +x "$remoteDir/deploy.sh" "$remoteDir/stop.sh" "$remoteAgent/run.py" "$remoteAgent/run.sh" "$remoteAgent/stop.sh" "$remoteAgent/scripts/ubuntu/"*.sh 2>/dev/null || true; cp -f "$remoteDir/deploy.config" "$remoteAgent/deploy.config" 2>/dev/null || true; echo AGENT_OK'
"@
    $unpackCmd = ($unpackCmd -replace "`r", "").Trim()
    Invoke-RemoteCommand -Config $config -Command $unpackCmd
    Write-Host "OK agent unpacked -> $remoteAgent" -ForegroundColor Green

    Write-Host "OK all files uploaded" -ForegroundColor Green

    # ---------- 6. remote deploy ----------
    Write-Step "[Ubuntu] remote deploy.sh"
    $remoteCmd = "chmod +x $remoteDir/deploy.sh && DEPLOY_DIR=$remoteDir AGENT_DIR=$remoteAgent BACKEND_JAR_NEW_PATH=$remoteJarNew bash $remoteDir/deploy.sh"
    Invoke-RemoteCommand -Config $config -Command $remoteCmd

    Write-Step "[Ubuntu] done"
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
