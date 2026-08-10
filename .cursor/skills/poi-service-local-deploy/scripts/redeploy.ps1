# 停旧 poi-service Java → 编译 → 后台启动 jar → 一次性校验 8081
# 注意：本脚本只管理 Java 进程，不会关闭 Cursor Agent 的「background terminals」Shell 会话。
Set-Location D:\report\poi-service

$jarPath = (Resolve-Path ".\target\poi-service.jar" -ErrorAction SilentlyContinue)
$jarName = "poi-service.jar"

function Stop-PoiServiceJava {
    # 1) 按命令行匹配 jar（比仅杀端口更稳，避免残留实例）
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -like "*$jarName*" } |
    ForEach-Object {
        Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue
    }
    # 2) 兜底：仍占用 8081 的进程
    Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue |
    ForEach-Object {
        Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue
    }
    Start-Sleep -Seconds 1
}

Stop-PoiServiceJava

mvn clean package -DskipTests
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

Start-Process java -ArgumentList "-Xms1g", "-Xmx8g", "-jar", ".\target\poi-service.jar" -WorkingDirectory "D:\report\poi-service"
Start-Sleep -Seconds 8

$listen = Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue
if (-not $listen) {
    Start-Sleep -Seconds 5
    $listen = Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue
}
if ($listen) {
    $listen | Select-Object LocalAddress, LocalPort, OwningProcess
    exit 0
}
Write-Error "poi-service 未在 8081 监听"
exit 1
