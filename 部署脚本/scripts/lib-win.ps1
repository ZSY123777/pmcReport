# [Win] 本地启停 / 构建辅助

function Import-LocalAppSecrets {
    param(
        [string]$ScriptsDir = $PSScriptRoot,
        [switch]$Strict
    )
    # 启动可忽略缺文件：无 local-app-secrets.env 时不抛错。
    # 优先用进程已有 POI_DB_*；可选 SKIP_LOCAL_APP_SECRETS=1 跳过读文件。
    # Strict 时：缺文件且无可用 POI_DB_* 才 throw。
    $path = Join-Path $ScriptsDir "local-app-secrets.env"
    $example = Join-Path $ScriptsDir "local-app-secrets.env.example"

    function Test-PoiDbEnvPresent {
        return -not [string]::IsNullOrWhiteSpace($env:POI_DB_URL) `
            -or -not [string]::IsNullOrWhiteSpace($env:POI_DB_PASSWORD) `
            -or -not [string]::IsNullOrWhiteSpace($env:POI_DB_USER)
    }

    function Import-EnvFileLines {
        param(
            [Parameter(Mandatory = $true)][string]$FilePath,
            [switch]$OnlyIfUnset,
            [switch]$SkipEmptyValues
        )
        Get-Content -LiteralPath $FilePath -Encoding UTF8 | ForEach-Object {
            $line = $_.Trim()
            if (-not $line -or $line.StartsWith("#")) { return }
            $idx = $line.IndexOf("=")
            if ($idx -lt 1) { return }
            $key = $line.Substring(0, $idx).Trim()
            $val = $line.Substring($idx + 1).Trim()
            if (-not $key) { return }
            if ($SkipEmptyValues -and [string]::IsNullOrWhiteSpace($val)) { return }
            if ($OnlyIfUnset) {
                $cur = [Environment]::GetEnvironmentVariable($key, "Process")
                if (-not [string]::IsNullOrWhiteSpace($cur)) { return }
            }
            Set-Item -Path "Env:$key" -Value $val
        }
    }

    $skipFlag = $env:SKIP_LOCAL_APP_SECRETS
    if ($skipFlag -and ($skipFlag -eq "1" -or $skipFlag -eq "true" -or $skipFlag -eq "yes")) {
        Write-Host "[secrets] SKIP_LOCAL_APP_SECRETS set — not loading file; using process env" -ForegroundColor Gray
        if (-not (Test-PoiDbEnvPresent)) {
            Write-Host "[secrets] warn: POI_DB_* empty — poi-service DB auth will likely fail" -ForegroundColor Yellow
        }
        return
    }

    if (Test-Path -LiteralPath $path) {
        Import-EnvFileLines -FilePath $path
        Write-Host "[secrets] loaded $path" -ForegroundColor Gray
        return
    }

    # --- missing local-app-secrets.env: non-fatal ---
    if (Test-PoiDbEnvPresent) {
        Write-Host "[secrets] no local-app-secrets.env; using existing process env (POI_DB_* present)" -ForegroundColor Gray
        return
    }

    if (Test-Path -LiteralPath $example) {
        # Soft defaults from example: only non-empty values, only if unset (URLs/users; passwords stay empty)
        Import-EnvFileLines -FilePath $example -OnlyIfUnset -SkipEmptyValues
        Write-Host "[secrets] no local-app-secrets.env — applied non-empty defaults from example (ignorable; not fatal)" -ForegroundColor Yellow
        Write-Host "[secrets] optional: copy `"$example`" `"$path`" then fill passwords" -ForegroundColor Yellow
    } else {
        Write-Host "[secrets] missing $path (and no example) — continuing without secrets file" -ForegroundColor Yellow
    }

    if ([string]::IsNullOrWhiteSpace($env:POI_DB_PASSWORD)) {
        Write-Host "[secrets] warn: POI_DB_PASSWORD empty — poi-service may fail DB login until you set env or create the secrets file" -ForegroundColor Yellow
    }

    if ($Strict) {
        throw "Strict: local-app-secrets.env required (or set POI_DB_* / SKIP_LOCAL_APP_SECRETS=1). Copy from local-app-secrets.env.example."
    }
}

function Write-DeployStep([string]$Msg) {
    Write-Host ""
    Write-Host "== $Msg ==" -ForegroundColor Cyan
}

# 空 POI_DB_PASSWORD 会盖掉 yml 默认值，导致 SA 登录失败；无 secrets 文件时清掉误注入的空变量
function Clear-EmptyPoiDbEnvForLocalStart {
    $secretsPath = Join-Path $PSScriptRoot "local-app-secrets.env"
    if (Test-Path -LiteralPath $secretsPath) {
        return
    }
    foreach ($key in @("POI_DB_PASSWORD", "SPRING_DATASOURCE_PASSWORD")) {
        $val = [Environment]::GetEnvironmentVariable($key, "Process")
        if ($null -ne $val -and [string]::IsNullOrWhiteSpace($val)) {
            Remove-Item "Env:$key" -ErrorAction SilentlyContinue
        }
    }
}

function Get-ListeningPidsForPort {
    param([int]$Port)
    $pids = @()
    try {
        $pids = @(Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction Stop | ForEach-Object { $_.OwningProcess } | Select-Object -Unique)
    } catch {
        netstat -ano | Select-String ":$Port\s" | Select-String "LISTENING" | ForEach-Object {
            $parts = ($_.Line -split '\s+') | Where-Object { $_ -ne '' }
            if ($parts.Count -ge 1) {
                $pids += [int]$parts[-1]
            }
        }
        $pids = @($pids | Select-Object -Unique)
    }
    return $pids
}

function Stop-PortListeners {
    param([int[]]$Ports)
    foreach ($port in $Ports) {
        foreach ($procId in (Get-ListeningPidsForPort -Port $port)) {
            Write-Host "[stop] port $port pid=$procId"
            Stop-Process -Id $procId -Force -ErrorAction SilentlyContinue
        }
    }
}

function Stop-LocalStack {
    param($Config)

    Write-DeployStep "???????"
    $port = if ($Config["POI_SERVICE_PORT"]) { [int]$Config["POI_SERVICE_PORT"] } else { 8081 }
    $pvaPort = if ($Config["PVA_SERVICE_PORT"]) { [int]$Config["PVA_SERVICE_PORT"] } else { 8082 }
    $frontendPort = if ($Config["LOCAL_FRONTEND_PORT"]) { [int]$Config["LOCAL_FRONTEND_PORT"] } else { 8091 }
    Stop-PortListeners -Ports @($port, $pvaPort, $frontendPort, 18080, 18081)

    $jarName = if ($Config["BACKEND_JAR_NAME"]) { $Config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
    $pvaJarName = if ($Config["PVA_JAR_NAME"]) { $Config["PVA_JAR_NAME"] } else { "pva-service.jar" }
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -match [regex]::Escape($jarName) -or $_.CommandLine -match [regex]::Escape($pvaJarName) } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }

    $agentDir = $Config["AGENT_DIR"]
    if ($agentDir -and (Test-Path $agentDir)) {
        $rootHint = [regex]::Escape($agentDir)
        Get-CimInstance Win32_Process -Filter "Name='python.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.CommandLine -match "$rootHint\\windows-executor\\main.py|$rootHint\\ubuntu-agent\\main.py" } |
            ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    }

    $frontendDir = $Config["FRONTEND_DIR"]
    if ($frontendDir -and (Test-Path $frontendDir)) {
        $feHint = [regex]::Escape($frontendDir)
        Get-CimInstance Win32_Process -Filter "Name='node.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.CommandLine -match $feHint } |
            ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    }

    Start-Sleep -Seconds 1
    Write-Host "[stop] ???" -ForegroundColor Green
}

function Start-HiddenWithLog {
    param(
        [string]$FilePath,
        [string[]]$ArgumentList,
        [string]$WorkingDirectory,
        [string]$LogPath
    )
    $logDir = Split-Path $LogPath -Parent
    if (-not (Test-Path $logDir)) {
        New-Item -ItemType Directory -Force -Path $logDir | Out-Null
    }
    if (Test-Path $LogPath) { Remove-Item $LogPath -Force -ErrorAction SilentlyContinue }

    Start-Process -FilePath $FilePath `
        -ArgumentList $ArgumentList `
        -WorkingDirectory $WorkingDirectory `
        -WindowStyle Hidden `
        -RedirectStandardOutput $LogPath `
        -RedirectStandardError ($LogPath + ".err") | Out-Null
}

function Wait-HttpOk {
    param(
        [string]$Url,
        [string]$Name,
        [int]$TimeoutSec = 60
    )
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    $started = Get-Date
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri $Url -TimeoutSec 5 -UseBasicParsing
            if ($r.StatusCode -ge 200 -and $r.StatusCode -lt 400) {
                $body = [string]$r.Content
                if ($body -match 'Cannot GET' -or $body -match 'listing directory') {
                    throw "bad body (not app html)"
                }
                if ($Url -match '/main/?$' -and $body -notmatch 'id="app"') {
                    throw "main page html missing #app"
                }
                Write-Host "[ok] $Name" -ForegroundColor Green
                return $r
            }
        } catch {
            $elapsed = [int]((Get-Date) - $started).TotalSeconds
            if ($elapsed -gt 0 -and ($elapsed % 10 -eq 0)) {
                Write-Host "[wait] $Name ... ${elapsed}s (first npm run dev may take 1-3 min)" -ForegroundColor Gray
            }
            Start-Sleep -Seconds 1
        }
    }
    throw "$Name not ready in ${TimeoutSec}s: $Url (see scripts/logs/)"
}

function Sync-LocalCredentials {
    param($Config)

    Write-DeployStep "sync local credentials"
    if (-not (Test-HasIportalPassword -Config $Config)) {
        Write-Host "IPORTAL_PASSWORD 未填：跳过本地凭证同步" -ForegroundColor Yellow
        return
    }
    $secrets = Join-Path $Config["AGENT_DIR"] "data\secrets.env"
    Write-AgentSecretsFile -Config $Config -TargetPath $secrets

    $py = Join-Path $Config["AGENT_DIR"] "windows-executor\.venv\Scripts\python.exe"
    if (Test-Path $py) {
        $ip = $Config["IPORTAL_PASSWORD"].Replace("'", "''")
        $fvRaw = if ($Config["FILEVAULT_PASSWORD"]) { $Config["FILEVAULT_PASSWORD"] } else { "" }
        $fv = $fvRaw.Replace("'", "''")
        & $py -c @"
import keyring
keyring.set_password('desktop-agent', 'IPORTAL_PASSWORD', r'''$ip''')
if r'''$fv''':
    keyring.set_password('desktop-agent', 'FILEVAULT_PASSWORD', r'''$fv''')
"@
    }
}

function Test-HttpOkQuiet {
    param([string]$Url)
    try {
        $r = Invoke-WebRequest -Uri $Url -TimeoutSec 3 -UseBasicParsing
        return ($r.StatusCode -ge 200 -and $r.StatusCode -lt 400)
    } catch {
        return $false
    }
}

function Test-PortListenQuiet {
    param([int]$Port)
    return (Get-ListeningPidsForPort -Port $Port).Count -gt 0
}

function Get-AgentVenvPaths {
    param($Config)
    $root = [string]$Config["AGENT_DIR"]
    return [ordered]@{
        Root = $root
        ExecutorPy = Join-Path $root "windows-executor\.venv\Scripts\python.exe"
        AgentPy = Join-Path $root "ubuntu-agent\.venv\Scripts\python.exe"
        ExecutorDir = Join-Path $root "windows-executor"
        AgentDir = Join-Path $root "ubuntu-agent"
    }
}

function Assert-AgentVenvReady {
    param($Config)
    $p = Get-AgentVenvPaths -Config $Config
    $missing = @()
    if (-not (Test-Path -LiteralPath $p.ExecutorPy)) { $missing += $p.ExecutorPy }
    if (-not (Test-Path -LiteralPath $p.AgentPy)) { $missing += $p.AgentPy }
    if ($missing.Count -eq 0) { return }

    $hint = @(
        "???? Agent ????? Python ????????AGENT_DIR ????????????$($p.Root)????",
        "?????????? Agent ???????",
        "  cd `"$($p.ExecutorDir)`"; python -m venv .venv; .\.venv\Scripts\pip install -r requirements.txt; python -m playwright install chromium",
        "  cd `"$($p.AgentDir)`"; python -m venv .venv; .\.venv\Scripts\pip install -r requirements.txt",
        "??cd `"$($p.Root)`"; .\run.ps1",
        "????$($missing -join '; ')"
    ) -join "`n"
    throw $hint
}

function Start-AgentProcesses {
    param(
        $Config,
        [string]$LogDir
    )

    Assert-AgentVenvReady -Config $Config
    $p = Get-AgentVenvPaths -Config $Config
    $root = $p.Root
    $executorPy = $p.ExecutorPy
    $agentPy = $p.AgentPy
    $executorDir = $p.ExecutorDir
    $agentDir = $p.AgentDir

    # ����˿ڣ�����ɽ���ռ�ӵ����´�������
    Stop-PortListeners -Ports @(18080, 18081)
    Start-Sleep -Seconds 1

    foreach ($d in @("data\staging", "data\downloads", "data\chrome-profile")) {
        New-Item -ItemType Directory -Force -Path (Join-Path $root $d) | Out-Null
    }

    Start-HiddenWithLog -FilePath $executorPy -ArgumentList @("main.py") `
        -WorkingDirectory $executorDir -LogPath (Join-Path $LogDir "agent-executor.log")
    Start-Sleep -Seconds 2
    Start-HiddenWithLog -FilePath $agentPy -ArgumentList @("main.py", "--serve") `
        -WorkingDirectory $agentDir -LogPath (Join-Path $LogDir "agent-ubuntu.log")
}

function Start-AgentSilent {
    param(
        $Config,
        [string]$LogDir
    )

    Write-Host "[start] desktop-agent (silent) ..."
    Start-AgentProcesses -Config $Config -LogDir $LogDir
    Start-Sleep -Seconds 2
    Wait-HttpOk -Url "http://127.0.0.1:18080/health" -Name "executor :18080"
    Wait-HttpOk -Url "http://127.0.0.1:18081/health" -Name "agent :18081"
}

function Invoke-BackendBuildAndStart {
    param(
        $Config,
        [string]$LogDir
    )

    $port = if ($Config["POI_SERVICE_PORT"]) { [int]$Config["POI_SERVICE_PORT"] } else { 8081 }
    $backendDir = $Config["BACKEND_DIR"]
    $jarName = if ($Config["BACKEND_JAR_NAME"]) { $Config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
    $jarRel = Join-Path "target" $jarName
    $javaOpts = if ($Config["LOCAL_JAVA_OPTS"]) { $Config["LOCAL_JAVA_OPTS"] } else { "-Xms1g -Xmx4g" }
    $mvnLog = Join-Path $LogDir "mvn-build.log"

    $jarAbs = Join-Path $backendDir $jarRel
    $backupDir = Join-Path $LogDir "rollback"
    if (-not (Test-Path $backupDir)) {
        New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
    }
    $stamp = Get-Date -Format "yyyyMMddHHmmss"
    $jarBak = Join-Path $backupDir ($jarName + ".bak." + $stamp)
    $hadBak = $false
    if (Test-Path $jarAbs) {
        Copy-Item $jarAbs $jarBak -Force
        $hadBak = $true
        Write-Host "[backup] old jar -> $jarBak" -ForegroundColor Gray
    }

    function Start-LocalJar {
        param([string]$JarFile)
        Import-LocalAppSecrets -ScriptsDir (Split-Path $LogDir -Parent)
        Clear-EmptyPoiDbEnvForLocalStart
        Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
            ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
        $jvmArgs = $javaOpts.Split(" ", [System.StringSplitOptions]::RemoveEmptyEntries)
        $allArgs = @($jvmArgs + @("-jar", $JarFile))
        $profile = $Config["LOCAL_SPRING_PROFILE"]
        if ($profile) {
            $allArgs += "--spring.profiles.active=$profile"
        }
        Start-HiddenWithLog -FilePath "java" `
            -ArgumentList $allArgs `
            -WorkingDirectory $backendDir `
            -LogPath (Join-Path $LogDir "poi-service.log")
        $deadline = (Get-Date).AddSeconds(120)
        while ((Get-Date) -lt $deadline) {
            if (Test-PortListenQuiet -Port $port) { return $true }
            Start-Sleep -Seconds 1
        }
        return $false
    }

    Push-Location $backendDir
    try {
        Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
            ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }

        & mvn clean package -DskipTests *> $mvnLog
        $buildOk = ($LASTEXITCODE -eq 0) -and (Test-Path $jarRel)
        if ($buildOk) {
            if (Start-LocalJar -JarFile $jarRel) { return }
            Write-Host "[rollback] new jar did not listen on :$port, restoring old jar" -ForegroundColor Yellow
        } else {
            Write-Host "[rollback] mvn failed, restoring old jar (see $mvnLog)" -ForegroundColor Yellow
        }

        if (-not $hadBak) {
            throw "backend failed and no previous jar to rollback"
        }
        Copy-Item $jarBak $jarAbs -Force
        if (Start-LocalJar -JarFile $jarRel) {
            Write-Host "[rollback] old jar is running on :$port" -ForegroundColor Green
            return
        }
        throw "rollback old jar still not listening on :$port within 120s"
    } finally {
        Pop-Location
    }
}

function Invoke-PoiServiceBuildAndStart {
    param(
        $Config,
        [string]$LogDir
    )

    $port = if ($Config["POI_SERVICE_PORT"]) { [int]$Config["POI_SERVICE_PORT"] } else { 8081 }
    $jarRel = Join-Path "target" ($(if ($Config["BACKEND_JAR_NAME"]) { $Config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }))
    $javaOpts = if ($Config["LOCAL_JAVA_OPTS"]) { $Config["LOCAL_JAVA_OPTS"] } else { "-Xms1g -Xmx4g" }

    Write-DeployStep "backend: mvn clean package -> java $javaOpts -jar $jarRel"
    Write-Host "[start] poi-service :$port ..."
    Invoke-BackendBuildAndStart -Config $Config -LogDir $LogDir
    Write-Host "[ok] poi-service :$port" -ForegroundColor Green
}

function Start-PoiServiceSilent {
    param(
        $Config,
        [string]$LogDir
    )
    Invoke-PoiServiceBuildAndStart -Config $Config -LogDir $LogDir
}

function Test-PvaJarEntryIsPlainZip {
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

# 在线编辑走 pva-service :8082。win-run 与 poi 并行打包并拉起。
function Invoke-PvaServiceBuildAndStart {
    param(
        $Config,
        [string]$LogDir,
        [switch]$SkipBuild
    )

    $pvaDir = $Config["PVA_DIR"]
    $jarName = if ($Config["PVA_JAR_NAME"]) { $Config["PVA_JAR_NAME"] } else { "pva-service.jar" }
    $jarRel = Join-Path "target" $jarName
    $port = if ($Config["PVA_SERVICE_PORT"]) { [int]$Config["PVA_SERVICE_PORT"] } else { 8082 }
    $javaOpts = if ($Config["PVA_JAVA_OPTS"]) { $Config["PVA_JAVA_OPTS"] } else { "-Xms512m -Xmx6g" }
    $mvnLog = Join-Path $LogDir "mvn-pva-build.log"
    $ppEntry = "BOOT-INF/classes/excel/PP_ProdDemandPlan_template.bin"
    $qrEntry = "BOOT-INF/classes/quarterly/Y26-quarter-template.bin"

    if (-not (Test-Path -LiteralPath $pvaDir)) {
        throw "pva-service dir missing: $pvaDir"
    }

    Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
        ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -match [regex]::Escape($jarName) } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }

    Push-Location $pvaDir
    try {
        if (-not $SkipBuild) {
            Write-Host "[start] pva-service mvn package ..." -ForegroundColor Cyan
            & mvn package -DskipTests *> $mvnLog
            if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $jarRel)) {
                if (-not (Test-Path -LiteralPath $jarRel)) {
                    throw "pva mvn package failed and jar missing, see $mvnLog"
                }
                Write-Host "[warn] pva mvn failed, starting existing jar (see $mvnLog)" -ForegroundColor Yellow
            }
        } elseif (-not (Test-Path -LiteralPath $jarRel)) {
            throw "pva jar missing: $jarRel"
        }

        $jarAbs = (Resolve-Path -LiteralPath $jarRel).Path
        $ensurePp = Join-Path $pvaDir "scripts\Ensure-PlainPpTemplateInJar.ps1"
        if ((Test-Path -LiteralPath $ensurePp) -and -not (Test-PvaJarEntryIsPlainZip -JarPath $jarAbs -Entry $ppEntry)) {
            Write-Host "[pva] PP template in jar is not plain zip, repacking..." -ForegroundColor Yellow
            & $ensurePp -JarPath $jarAbs -PvaDir $pvaDir
            if ($LASTEXITCODE -ne 0) { throw "Ensure-PlainPpTemplateInJar failed (exit $LASTEXITCODE)" }
        }
        $ensureQr = Join-Path $pvaDir "scripts\Ensure-PlainQuarterlyPptInJar.ps1"
        if ((Test-Path -LiteralPath $ensureQr) -and -not (Test-PvaJarEntryIsPlainZip -JarPath $jarAbs -Entry $qrEntry)) {
            Write-Host "[pva] quarterly PPT in jar is not plain, repacking..." -ForegroundColor Yellow
            & $ensureQr -JarPath $jarAbs -PvaDir $pvaDir
            if ($LASTEXITCODE -ne 0) { throw "Ensure-PlainQuarterlyPptInJar failed (exit $LASTEXITCODE)" }
        }
    } finally {
        Pop-Location
    }

    $jarAbs = Join-Path $pvaDir $jarRel
    $scriptsDir = Split-Path -Parent ((Resolve-Path -LiteralPath $LogDir).Path)
    Import-LocalAppSecrets -ScriptsDir $scriptsDir
    $jvmArgs = $javaOpts.Split(" ", [System.StringSplitOptions]::RemoveEmptyEntries)
    $allArgs = @($jvmArgs + @("-jar", $jarAbs, "--spring.profiles.active=dev"))
    Write-Host "[start] pva-service :$port" -ForegroundColor Cyan
    Start-HiddenWithLog -FilePath "java" `
        -ArgumentList $allArgs `
        -WorkingDirectory $pvaDir `
        -LogPath (Join-Path $LogDir "pva-service.log")

    $deadline = (Get-Date).AddSeconds(180)
    while ((Get-Date) -lt $deadline) {
        if (Test-PortListenQuiet -Port $port) {
            Write-Host "[ok] pva-service :$port" -ForegroundColor Green
            return
        }
        Start-Sleep -Seconds 1
    }
    throw "pva-service not listening on :$port within 180s (see $LogDir/pva-service.log)"
}

function Clear-MpaProdBuildEnv {
    Remove-Item Env:VUE_CLI_SERVICE_PAGE -ErrorAction SilentlyContinue
    Remove-Item Env:npm_config_page -ErrorAction SilentlyContinue
    # 全量 MPA production 易 OOM（日志见 Fatal process out of memory: Zone）；未设堆上限时抬到 8G。
    if ([string]::IsNullOrWhiteSpace($env:NODE_OPTIONS) -or ($env:NODE_OPTIONS -notmatch 'max-old-space-size')) {
        $env:NODE_OPTIONS = "--max-old-space-size=8192"
    }
}

function Start-FrontendDevProcess {
    param(
        $Config,
        [string]$LogDir
    )

    $frontendDir = $Config["FRONTEND_DIR"]
    if (-not (Test-Path (Join-Path $frontendDir "package.json"))) {
        throw "invalid frontend dir: $frontendDir"
    }

    $npm = (Get-Command npm.cmd -ErrorAction SilentlyContinue).Source
    if (-not $npm) { $npm = "npm.cmd" }

    if (-not (Test-Path (Join-Path $frontendDir "node_modules"))) {
        Push-Location $frontendDir
        try {
            & npm install *> (Join-Path $LogDir "npm-install.log")
            if ($LASTEXITCODE -ne 0) { throw "npm install failed" }
        } finally {
            Pop-Location
        }
    }

    # npm run dev 必须编译全部 MPA；勿继承 shell 里残留的 VUE_CLI_SERVICE_PAGE（否则 /main/ 404）
    $feLog = Join-Path $LogDir "frontend-dev.log"
    $feStartPs1 = Join-Path $LogDir ".start-frontend-dev.ps1"
    @"
Remove-Item Env:VUE_CLI_SERVICE_PAGE -ErrorAction SilentlyContinue
Remove-Item Env:npm_config_page -ErrorAction SilentlyContinue
Set-Location -LiteralPath '$($frontendDir.Replace("'", "''"))'
& '$($npm.Replace("'", "''"))' run dev *> '$($feLog.Replace("'", "''"))'
"@ | Set-Content -LiteralPath $feStartPs1 -Encoding UTF8
    Start-HiddenWithLog -FilePath "powershell.exe" `
        -ArgumentList @("-NoProfile", "-ExecutionPolicy", "Bypass", "-File", $feStartPs1) `
        -WorkingDirectory $frontendDir `
        -LogPath (Join-Path $LogDir "frontend-dev-launcher.log")
}

function Start-FrontendDevSilent {
    param(
        $Config,
        [string]$LogDir
    )

    Write-Host "[start] frontend npm run dev :8091 (compiling ...)..." -ForegroundColor Cyan
    Start-FrontendDevProcess -Config $Config -LogDir $LogDir
    Wait-HttpOk -Url "http://127.0.0.1:8091/main/" -Name "frontend :8091" -TimeoutSec 180
}

function Start-BackendJarSilent {
    param(
        $Config,
        [Parameter(Mandatory = $true)][string]$JarPath,
        [string]$LogDir
    )
    if (-not (Test-Path -LiteralPath $JarPath)) {
        throw "backend jar not found: $JarPath"
    }
    $port = if ($Config["POI_SERVICE_PORT"]) { [int]$Config["POI_SERVICE_PORT"] } else { 8081 }
    $backendDir = $Config["BACKEND_DIR"]
    $javaOpts = if ($Config["LOCAL_JAVA_OPTS"]) { $Config["LOCAL_JAVA_OPTS"] } else { "-Xms1g -Xmx4g" }
    $jvmArgs = $javaOpts.Split(" ", [System.StringSplitOptions]::RemoveEmptyEntries)
    $jarAbs = (Resolve-Path -LiteralPath $JarPath).Path
    $allArgs = @($jvmArgs + @("-jar", $jarAbs))
    $profile = $Config["LOCAL_SPRING_PROFILE"]
    if ($profile) {
        $allArgs += "--spring.profiles.active=$profile"
    }

    Import-LocalAppSecrets -ScriptsDir (Split-Path $LogDir -Parent)
    Clear-EmptyPoiDbEnvForLocalStart
    Write-Host "[start] poi-service :$port <- $jarAbs" -ForegroundColor Cyan
    Start-HiddenWithLog -FilePath "java" `
        -ArgumentList $allArgs `
        -WorkingDirectory $backendDir `
        -LogPath (Join-Path $LogDir "poi-service.log")

    $deadline = (Get-Date).AddSeconds(120)
    while ((Get-Date) -lt $deadline) {
        if (Test-PortListenQuiet -Port $port) {
            Write-Host "[ok] poi-service :$port" -ForegroundColor Green
            return
        }
        Start-Sleep -Seconds 1
    }
    throw "poi-service not listening on :$port within 120s (see $LogDir/poi-service.log)"
}

function Invoke-LocalVersionActivate {
    param(
        [Parameter(Mandatory = $true)][string]$Version,
        [Parameter(Mandatory = $true)][string]$DeployDir,
        [Parameter(Mandatory = $true)][string]$AgentDir,
        [Parameter(Mandatory = $true)][string]$ReleasesDir,
        [Parameter(Mandatory = $true)][string]$ScriptsDir,
        [switch]$AgentOnly
    )

    # ͳһ�߾�ȷ����ű�����ֹ��ʽ latest����ֹ����õ�һ�� jar��tgz ��ǿ��д�汾���
    $exact = Join-Path $ScriptsDir "activate-exact-version.ps1"
    if (-not (Test-Path -LiteralPath $exact)) {
        throw "ȱ�پ�ȷ����ű�: $exact"
    }
    & $exact `
        -Version $Version `
        -DeployDir $DeployDir `
        -AgentDir $AgentDir `
        -ScriptsDir $ScriptsDir `
        -AgentOnly:$AgentOnly
    if ($LASTEXITCODE -ne 0 -and $null -ne $LASTEXITCODE) {
        throw "activate-exact-version ʧ�� exit=$LASTEXITCODE version=$Version"
    }
}

function Start-WinRunWorker {
    param(
        [string]$WorkerScript,
        [string]$ScriptsDir,
        [string]$LogDir,
        [string]$Name
    )
    $log = Join-Path $LogDir ("worker-" + $Name + ".log")
    if (Test-Path $log) { Remove-Item $log -Force -ErrorAction SilentlyContinue }
    $errLog = $log + ".err"
    if (Test-Path $errLog) { Remove-Item $errLog -Force -ErrorAction SilentlyContinue }

    Start-Process -FilePath "powershell.exe" `
        -ArgumentList @(
            "-ExecutionPolicy", "Bypass",
            "-NoProfile",
            "-File", $WorkerScript,
            "-ScriptsDir", $ScriptsDir,
            "-LogDir", $LogDir
        ) `
        -WindowStyle Hidden `
        -RedirectStandardOutput $log `
        -RedirectStandardError $errLog | Out-Null
}

function Wait-WinRunParallel {
    param(
        $Checks,
        [int]$TimeoutSec = 300,
        [int]$ProgressSec = 5
    )

    $started = Get-Date
    $deadline = $started.AddSeconds($TimeoutSec)
    $state = @{}
    foreach ($c in $Checks) { $state[$c.Name] = "pending" }
    $lastProgress = $started.AddSeconds(-$ProgressSec)

    while ((Get-Date) -lt $deadline) {
        foreach ($c in $Checks) {
            if ($state[$c.Name] -eq "ok") { continue }
            $ok = $false
            if ($c.Url) { $ok = Test-HttpOkQuiet -Url $c.Url }
            elseif ($c.Port) { $ok = Test-PortListenQuiet -Port $c.Port }
            if ($ok) { $state[$c.Name] = "ok" }
        }

        $allOk = ($Checks | ForEach-Object { $state[$_.Name] -eq "ok" }) -notcontains $false
        if ($allOk) { break }

        if (((Get-Date) - $lastProgress).TotalSeconds -ge $ProgressSec) {
            $elapsed = [int]((Get-Date) - $started).TotalSeconds
            $parts = @()
            foreach ($c in $Checks) {
                $label = if ($state[$c.Name] -eq "ok") { "OK" } else { "..." }
                $parts += "$($c.Name)=$label"
            }
            Write-Host ("[parallel {0}s] {1}" -f $elapsed, ($parts -join " | ")) -ForegroundColor Gray
            $lastProgress = Get-Date
        }

        Start-Sleep -Seconds 2
    }

    return $state
}

function Write-WinRunSummary {
    param(
        $Results,
        $Checks,
        [string]$LogDir,
        [int]$Port
    )

    Write-Host ""
    Write-Host "========================================" -ForegroundColor Cyan
    Write-Host " win-run summary" -ForegroundColor Cyan
    Write-Host "========================================" -ForegroundColor Cyan

    $allOk = $true
    foreach ($c in $Checks) {
        $ok = ($Results[$c.Name] -eq "ok")
        if (-not $ok) { $allOk = $false }
        $mark = if ($ok) { "OK  " } else { "FAIL" }
        $color = if ($ok) { "Green" } else { "Red" }
        $detail = if ($c.Url) { $c.Url } else { ":$($c.Port)" }
        Write-Host ("  {0}  {1,-18} {2}" -f $mark, $c.Label, $detail) -ForegroundColor $color
        if (-not $ok -and $c.Log) {
            Write-Host ("       log: {0}" -f $c.Log) -ForegroundColor Yellow
        }
    }

    foreach ($name in @("agent", "backend", "pva", "frontend")) {
        $errLog = Join-Path $LogDir ("worker-" + $name + ".log.err")
        if (-not (Test-Path -LiteralPath $errLog)) { continue }
        $rawErr = Get-Content -LiteralPath $errLog -Raw -ErrorAction SilentlyContinue
        if ($null -eq $rawErr) { continue }
        $errText = $rawErr.Trim()
        if ($errText) {
            Write-Host ""
            Write-Host "  worker-$name error:" -ForegroundColor Red
            Write-Host $errText -ForegroundColor Yellow
        }
    }

    Write-Host ""
    if ($allOk) {
        Write-Host "  ALL OK - local stack is running" -ForegroundColor Green
        Write-Host "  frontend  http://localhost:8091/main/" -ForegroundColor Green
        Write-Host "  backend   http://localhost:$Port/poi-api" -ForegroundColor Green
        Write-Host "  pva       http://127.0.0.1:8082/pva-api" -ForegroundColor Green
        Write-Host "  agent     http://127.0.0.1:18081" -ForegroundColor Green
    } else {
        Write-Host "  SOME FAILED - check logs under scripts/logs/" -ForegroundColor Red
    }
    Write-Host "  logs      $LogDir" -ForegroundColor Gray
    Write-Host "  stop      win-stop.bat" -ForegroundColor Yellow
    Write-Host "========================================" -ForegroundColor Cyan

    return $allOk
}
