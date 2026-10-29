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

# 兼容：仓库拷到任意盘符/目录；优先 REPO_ROOT 配置，否则从 deploy.config 所在 scripts 向上探测
function Resolve-RepoRootPath {
    param(
        [string]$DeployScriptsDir,
        [string]$RepoRootSetting
    )
    $tryPaths = New-Object System.Collections.Generic.List[string]
    if ($RepoRootSetting) {
        if ([System.IO.Path]::IsPathRooted($RepoRootSetting)) {
            [void]$tryPaths.Add($RepoRootSetting)
        } else {
            [void]$tryPaths.Add([System.IO.Path]::GetFullPath((Join-Path $DeployScriptsDir $RepoRootSetting)))
        }
    }
    [void]$tryPaths.Add([System.IO.Path]::GetFullPath((Join-Path $DeployScriptsDir "..\..")))
    [void]$tryPaths.Add([System.IO.Path]::GetFullPath((Join-Path $DeployScriptsDir "..")))

    foreach ($root in $tryPaths) {
        if (-not (Test-Path -LiteralPath $root)) { continue }
        $poi = Join-Path $root "poi-service"
        $budget = Join-Path $root "budget"
        if ((Test-Path -LiteralPath $poi) -and (Test-Path -LiteralPath $budget)) {
            return $root
        }
    }
    throw @(
        "无法定位项目根目录（需同时存在 poi-service 与 budget 子目录）。",
        "deploy.config 位置: $DeployScriptsDir",
        "请在该文件中设置 REPO_ROOT（相对 scripts 或绝对路径），例如 REPO_ROOT=D:\work\pmcReport"
    ) -join "`n"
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

    $cfg["_REPO_ROOT"] = Resolve-RepoRootPath -DeployScriptsDir $cfg["_DEPLOY_ROOT"] -RepoRootSetting $cfg["REPO_ROOT"]

    $cfg["FRONTEND_DIR"] = Resolve-DeployPath -Base $cfg["_REPO_ROOT"] -Override $cfg["FRONTEND_DIR"] -DefaultSub "budget"
    $cfg["BACKEND_DIR"] = Resolve-DeployPath -Base $cfg["_REPO_ROOT"] -Override $cfg["BACKEND_DIR"] -DefaultSub "poi-service"
    $cfg["PVA_DIR"] = Resolve-DeployPath -Base $cfg["_REPO_ROOT"] -Override $cfg["PVA_DIR"] -DefaultSub "pva-service"
    $cfg["AGENT_DIR"] = Resolve-DeployPath -Base $cfg["_REPO_ROOT"] -Override $cfg["AGENT_DIR"] -DefaultSub "desktop-agent"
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

function Resolve-DeployPath {
    param(
        [string]$Base,
        [string]$Override,
        [string]$DefaultSub
    )
    if ($Override) {
        if ([System.IO.Path]::IsPathRooted($Override)) {
            return $Override
        }
        return [System.IO.Path]::GetFullPath((Join-Path $Base $Override))
    }
    return Join-Path $Base $DefaultSub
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
        cmd.exe /c "mvn package -DskipTests -Pdeploy-sidecar > `"$LogPath`" 2>&1"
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

function Test-HasIportalPassword {
    param($Config)
    $pw = $Config["IPORTAL_PASSWORD"]
    return [bool]($pw -and ($pw -notmatch "^请填写"))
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
        # SSH：默认 plink 手输密码；仅 SSH_USE_KEY=1 + SSH_KEY_PATH 才免密
    }
    # IPORTAL_PASSWORD 可留空：部署时跳过 secrets 上传，保留服务器已有凭证
    if ($missing.Count -gt 0) {
        throw "deploy.config 尚未填写完整：$($missing -join ', ')"
    }
}

function Write-AgentSecretsFile {
    param(
        $Config,
        [string]$TargetPath
    )
    if (-not (Test-HasIportalPassword -Config $Config)) {
        throw "IPORTAL_PASSWORD 为空，拒绝写入 secrets.env（避免覆盖服务器已有凭证）"
    }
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
    # WMS 旧版 server21 / 新版 FLUX（有则写入，避免 Ubuntu 报 credential not found）
    if ($Config["WMS_SERVER21_PASSWORD"]) {
        $lines += "WMS_SERVER21_PASSWORD=$($Config['WMS_SERVER21_PASSWORD'])"
    }
    if ($Config["WMS_FLUX_PASSWORD"]) {
        $lines += "WMS_FLUX_PASSWORD=$($Config['WMS_FLUX_PASSWORD'])"
    }
    $text = ($lines -join "`n") + "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    [IO.File]::WriteAllText($TargetPath, $text, $utf8)
}
