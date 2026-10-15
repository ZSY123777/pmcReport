# [Win] ????????????

function Write-DeployStep([string]$Msg) {
    Write-Host ""
    Write-Host "== $Msg ==" -ForegroundColor Cyan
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
    $frontendPort = if ($Config["LOCAL_FRONTEND_PORT"]) { [int]$Config["LOCAL_FRONTEND_PORT"] } else { 8091 }
    Stop-PortListeners -Ports @($port, $frontendPort, 18080, 18081)

    $jarName = if ($Config["BACKEND_JAR_NAME"]) { $Config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -match [regex]::Escape($jarName) } |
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

    Write-DeployStep "?????"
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

    Start-HiddenWithLog -FilePath $npm `
        -ArgumentList @("run", "dev") `
        -WorkingDirectory $frontendDir `
        -LogPath (Join-Path $LogDir "frontend-dev.log")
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

    . (Join-Path $ScriptsDir "lib-config.ps1")
    $config = Read-DeployConfig
    if ($AgentDir) { $config["AGENT_DIR"] = $AgentDir }

    $rel = Join-Path $ReleasesDir $Version
    if (-not (Test-Path -LiteralPath $rel)) {
        throw "???????????: $rel"
    }

    $logDir = Join-Path $ScriptsDir "logs"
    if (-not (Test-Path $logDir)) {
        New-Item -ItemType Directory -Force -Path $logDir | Out-Null
    }

    Write-DeployStep "activate $Version : sync files + restart stack"
    # ?? Web API ????? pending????? poi-service?????????????????????
    Start-Sleep -Seconds 3

    $agentVer = Join-Path $rel "agent-version.json"
    if (Test-Path -LiteralPath $agentVer) {
        Copy-Item -LiteralPath $agentVer -Destination (Join-Path $AgentDir "DEPLOY_VERSION.json") -Force
        Write-Host "[sync] agent DEPLOY_VERSION.json" -ForegroundColor Gray
    }

    $agentTgz = Join-Path $rel "desktop-agent.tgz"
    if (Test-Path -LiteralPath $agentTgz) {
        $parent = Split-Path $AgentDir -Parent
        if (-not (Test-Path $parent)) {
            New-Item -ItemType Directory -Force -Path $parent | Out-Null
        }
        & tar -xzf $agentTgz -C $parent
        Write-Host "[sync] desktop-agent.tgz extracted" -ForegroundColor Gray
    }

    if (-not $AgentOnly) {
        $mf = Join-Path $rel "manifest.json"
        if (Test-Path -LiteralPath $mf) {
            Copy-Item -LiteralPath $mf -Destination (Join-Path $DeployDir "deploy.version.json") -Force
            Write-Host "[sync] deploy.version.json" -ForegroundColor Gray
        }

        $dist = Join-Path $rel "dist.zip"
        if (Test-Path -LiteralPath $dist) {
            $feDist = Join-Path $config["FRONTEND_DIR"] "dist"
            if (Test-Path $feDist) { Remove-Item $feDist -Recurse -Force }
            Expand-Archive -Path $dist -DestinationPath $feDist -Force
            Write-Host "[sync] frontend dist.zip -> $feDist" -ForegroundColor Gray
        }

        $jar = Get-ChildItem $rel -Filter "*.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($jar) {
            $jarStore = Join-Path $DeployDir "jar"
            New-Item -ItemType Directory -Force -Path $jarStore | Out-Null
            Copy-Item $jar.FullName (Join-Path $jarStore "poi-service.jar") -Force
            Write-Host "[sync] backend jar -> $jarStore" -ForegroundColor Gray
        }
    }

    Stop-LocalStack -Config $config

    Write-Host "[restart] agent ..." -ForegroundColor Cyan
    Start-AgentProcesses -Config $config -LogDir $logDir
    Start-Sleep -Seconds 2
    Wait-HttpOk -Url "http://127.0.0.1:18080/health" -Name "executor :18080" -TimeoutSec 90
    Wait-HttpOk -Url "http://127.0.0.1:18081/health" -Name "agent :18081" -TimeoutSec 90

    if (-not $AgentOnly) {
        $jar = Get-ChildItem $rel -Filter "*.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $jar) {
            throw "??? $Version ???? jar?????????"
        }
        Start-BackendJarSilent -Config $config -JarPath $jar.FullName -LogDir $logDir
        Start-FrontendDevSilent -Config $config -LogDir $logDir
    }

    Write-Host "[ok] version $Version is now running" -ForegroundColor Green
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

    foreach ($name in @("agent", "backend", "frontend")) {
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
        Write-Host "  agent     http://127.0.0.1:18081" -ForegroundColor Green
    } else {
        Write-Host "  SOME FAILED - check logs under scripts/logs/" -ForegroundColor Red
    }
    Write-Host "  logs      $LogDir" -ForegroundColor Gray
    Write-Host "  stop      win-stop.bat" -ForegroundColor Yellow
    Write-Host "========================================" -ForegroundColor Cyan

    return $allOk
}
