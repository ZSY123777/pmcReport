# 解析 deploy.config（KEY=VALUE，# 开头为注释）

function Get-DeployRootDir {
    return $PSScriptRoot
}

function Get-DeployConfigPath {
    param([string]$OverridePath)
    if ($OverridePath -and (Test-Path $OverridePath)) {
        return (Resolve-Path $OverridePath).Path
    }
    $deployRoot = Get-DeployRootDir
    $default = Join-Path $deployRoot "deploy.config"
    if (-not (Test-Path $default)) {
        $example = Join-Path $deployRoot "deploy.config.example"
        throw "未找到 deploy.config。请复制 deploy.config.example 为 deploy.config 并填写密码。"
    }
    return (Resolve-Path $default).Path
}

function Read-DeployConfig {
    param([string]$ConfigPath)

    $path = Get-DeployConfigPath -OverridePath $ConfigPath
    $cfg = [ordered]@{}
    $cfg["_CONFIG_PATH"] = $path
    $cfg["_DEPLOY_ROOT"] = Split-Path $path -Parent

    Get-Content -Path $path -Encoding UTF8 | ForEach-Object {
        $line = $_.Trim()
        if (-not $line -or $line.StartsWith("#")) { return }
        $idx = $line.IndexOf("=")
        if ($idx -lt 1) { return }
        $key = $line.Substring(0, $idx).Trim()
        $val = $line.Substring($idx + 1).Trim()
        $cfg[$key] = $val
    }

    $repoRoot = $cfg["REPO_ROOT"]
    if (-not $repoRoot) { $repoRoot = ".." }
    if (-not [System.IO.Path]::IsPathRooted($repoRoot)) {
        $repoRoot = Join-Path $cfg["_DEPLOY_ROOT"] $repoRoot
    }
    $cfg["_REPO_ROOT"] = (Resolve-Path $repoRoot).Path

    $cfg["FRONTEND_DIR"] = if ($cfg["FRONTEND_DIR"]) { $cfg["FRONTEND_DIR"] } else { Join-Path $cfg["_REPO_ROOT"] "budget" }
    $cfg["BACKEND_DIR"] = if ($cfg["BACKEND_DIR"]) { $cfg["BACKEND_DIR"] } else { Join-Path $cfg["_REPO_ROOT"] "poi-service" }
    $cfg["PVA_DIR"] = if ($cfg["PVA_DIR"]) { $cfg["PVA_DIR"] } else { Join-Path $cfg["_REPO_ROOT"] "pva-service" }
    $cfg["AGENT_DIR"] = if ($cfg["AGENT_DIR"]) { $cfg["AGENT_DIR"] } else { Join-Path $cfg["_REPO_ROOT"] "desktop-agent" }
    $cfg["FRONTEND_ZIP"] = Join-Path $cfg["FRONTEND_DIR"] "dist.zip"
    $jarName = if ($cfg["BACKEND_JAR_NAME"]) { $cfg["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
    $cfg["BACKEND_JAR_PATH"] = Join-Path $cfg["BACKEND_DIR"] ("target\" + $jarName)
    $pvaJarName = if ($cfg["PVA_JAR_NAME"]) { $cfg["PVA_JAR_NAME"] } else { "pva-service.jar" }
    $cfg["PVA_JAR_NAME"] = $pvaJarName
    $cfg["PVA_JAR_PATH"] = Join-Path $cfg["PVA_DIR"] ("target\" + $pvaJarName)
    if (-not $cfg["PVA_SERVICE_PORT"]) { $cfg["PVA_SERVICE_PORT"] = "8082" }
    if (-not $cfg["PVA_JAVA_OPTS"]) { $cfg["PVA_JAVA_OPTS"] = "-Xms256m -Xmx2g" }

    $remoteDir = if ($cfg["REMOTE_DIR"]) { $cfg["REMOTE_DIR"] } else { "/home/l/local/budget" }
    $remoteDir = $remoteDir.TrimEnd("/")
    $cfg["REMOTE_DIR"] = $remoteDir
    $cfg["REMOTE_FRONTEND_ZIP"] = "$remoteDir/dist.zip"
    $cfg["REMOTE_BACKEND_JAR"] = "$remoteDir/jar/$jarName"
    $cfg["REMOTE_PVA_JAR"] = "$remoteDir/jar/$pvaJarName"
    $cfg["BACKEND_DEPLOY_JAR_PATH"] = Get-DeploySidecarJarPath -ServiceDir $cfg["BACKEND_DIR"] -JarName $jarName
    $cfg["PVA_DEPLOY_JAR_PATH"] = Get-DeploySidecarJarPath -ServiceDir $cfg["PVA_DIR"] -JarName $pvaJarName

    return $cfg
}

# win-run 占用 target/poi-service.jar；部署打到 target/deploy-build/，避免 rename 失败
function Get-DeploySidecarJarPath {
    param(
        [string]$ServiceDir,
        [string]$JarName
    )
    return Join-Path $ServiceDir ("target\deploy-build\" + $JarName)
}

function Test-SpringBootFatJar {
    param(
        [string]$JarPath,
        [long]$MinBytes = 20MB
    )
    if (-not (Test-Path -LiteralPath $JarPath)) { return $false }
    if ((Get-Item -LiteralPath $JarPath).Length -lt $MinBytes) { return $false }
    try {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [System.IO.Compression.ZipFile]::OpenRead(((Resolve-Path -LiteralPath $JarPath).Path))
        try {
            foreach ($e in $zip.Entries) {
                if ($e.FullName.StartsWith("BOOT-INF/")) { return $true }
            }
        } finally {
            $zip.Dispose()
        }
    } catch {
        return $false
    }
    return $false
}

function Invoke-MvnPackageSidecar {
    param(
        [string]$ServiceDir,
        [string]$JarName,
        [string]$LogPath
    )
    $outDir = Join-Path $ServiceDir "target\deploy-build"
    $outJar = Join-Path $outDir $JarName
    $logDir = Split-Path $LogPath -Parent
    if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Force -Path $logDir | Out-Null }
    Write-Host "  output -> $outJar (does not overwrite running $JarName)" -ForegroundColor Gray
    Push-Location $ServiceDir
    try {
        cmd.exe /c "mvn package -DskipTests -Dproject.build.directory=target/deploy-build > `"$LogPath`" 2>&1"
        if (($LASTEXITCODE -ne 0) -or -not (Test-Path -LiteralPath $outJar)) {
            $hint = ""
            if (Test-Path -LiteralPath $LogPath) {
                $lines = Select-String -LiteralPath $LogPath -Pattern '^\[ERROR\]' | Select-Object -Last 5
                if ($lines) {
                    $hint = "`n" + ((($lines | ForEach-Object { $_.Line }) -join "`n"))
                }
            }
            throw "mvn package failed. See $LogPath$hint"
        }
    } finally {
        Pop-Location
    }
    if (-not (Test-SpringBootFatJar -JarPath $outJar)) {
        $mb = [math]::Round((Get-Item -LiteralPath $outJar).Length / 1MB, 1)
        throw "mvn produced a thin jar ($mb MB, no BOOT-INF). Need spring-boot fat jar. See $LogPath"
    }
    return [string]$outJar
}

function Test-DeployConfigReady {
    param(
        $Config,
        [switch]$RequireSsh
    )

    $missing = @()
    if ($RequireSsh) {
        if (-not $Config["REMOTE_IP"]) { $missing += "REMOTE_IP" }
        if (-not $Config["REMOTE_USER"]) { $missing += "REMOTE_USER" }
        # SSH：优先 SSH_KEY_PATH 免密；否则用系统 OpenSSH 手输密码（无需 PuTTY）
    }
    if (-not $Config["IPORTAL_PASSWORD"] -or $Config["IPORTAL_PASSWORD"] -match "^请填写") {
        $missing += "IPORTAL_PASSWORD"
    }
    if ($missing.Count -gt 0) {
        throw "deploy.config 尚未填写完整：$($missing -join ', ')"
    }
}

function Write-AgentSecretsFile {
    param(
        $Config,
        [string]$TargetPath
    )
    $dir = Split-Path $TargetPath -Parent
    if (-not (Test-Path $dir)) {
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
    }
    $lines = @(
        "# generated from deploy.config",
        "IPORTAL_PASSWORD=$($Config['IPORTAL_PASSWORD'])"
    )
    if ($Config["FILEVAULT_PASSWORD"]) {
        $lines += "FILEVAULT_PASSWORD=$($Config['FILEVAULT_PASSWORD'])"
    }
    $lines += "ICORD_USERNAME=$($Config['ICORD_USERNAME'])"
    $text = ($lines -join "`n") + "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    [IO.File]::WriteAllText($TargetPath, $text, $utf8)
}
