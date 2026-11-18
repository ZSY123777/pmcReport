# 快速重启本地 poi-service：跳过 clean，仅 package -DskipTests
$ErrorActionPreference = "Stop"
$ScriptsDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$LogDir = Join-Path $ScriptsDir "logs"
if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Force -Path $LogDir | Out-Null }

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")
$config = Read-DeployConfig
$backendDir = $config["BACKEND_DIR"]
if (-not $backendDir) { $backendDir = "d:\report\poi-service" }
$port = if ($config["POI_SERVICE_PORT"]) { [int]$config["POI_SERVICE_PORT"] } else { 8081 }
$jarName = if ($config["BACKEND_JAR_NAME"]) { $config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
$jarRel = Join-Path "target" $jarName
$javaOpts = if ($config["LOCAL_JAVA_OPTS"]) { $config["LOCAL_JAVA_OPTS"] } else { "-Xms1g -Xmx4g" }
$mvnLog = Join-Path $LogDir "mvn-build-fast.log"

Import-LocalAppSecrets -ScriptsDir $ScriptsDir
Clear-EmptyPoiDbEnvForLocalStart

Write-Host "[fast] stop :$port"
Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
    ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }

Push-Location $backendDir
try {
    Write-Host "[fast] mvn package -DskipTests (no clean)"
    cmd.exe /c "mvn package -DskipTests > `"$mvnLog`" 2>&1"
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $jarRel)) {
        throw "mvn failed, see $mvnLog"
    }
    $jvmArgs = $javaOpts.Split(" ", [System.StringSplitOptions]::RemoveEmptyEntries)
    $allArgs = @($jvmArgs + @("-jar", $jarRel))
    $profile = $config["LOCAL_SPRING_PROFILE"]
    if ($profile) { $allArgs += "--spring.profiles.active=$profile" }
    Start-HiddenWithLog -FilePath "java" `
        -ArgumentList $allArgs `
        -WorkingDirectory $backendDir `
        -LogPath (Join-Path $LogDir "poi-service.log")
} finally {
    Pop-Location
}

$deadline = (Get-Date).AddSeconds(90)
while ((Get-Date) -lt $deadline) {
    if (Test-PortListenQuiet -Port $port) {
        Write-Host "[fast] poi-service listening on :$port"
        exit 0
    }
    Start-Sleep -Seconds 1
}
throw "poi-service not listening on :$port within 90s (see $LogDir\poi-service.log)"
