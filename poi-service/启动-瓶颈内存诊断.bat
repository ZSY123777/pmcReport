@echo off
chcp 65001 > nul
title POI-Service - 瓶颈内存诊断启动
cd /d "%~dp0"

if not exist "logs" mkdir logs

echo.
echo ========================================
echo   瓶颈集成内存诊断启动
echo ========================================
echo   GC日志: logs\gc-%%t.log
echo   业务堆日志关键字: [瓶颈堆]
echo   OOM堆转储: logs\heapdump.hprof
echo   可选: 加 -Dbottleneck.heap.forceGc=true 看 GC 后基线
echo ========================================
echo.

REM 停掉占用 8081 的旧进程
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":8081" ^| findstr "LISTENING"') do (
  echo 停止占用 8081 的进程 PID=%%a
  taskkill /F /PID %%a >nul 2>&1
)

if not exist "target\poi-service.jar" (
  echo 未找到 target\poi-service.jar，开始编译...
  call mvn clean package -DskipTests
  if errorlevel 1 (
    echo 编译失败
    pause
    exit /b 1
  )
)

REM 注意：-D / -Xlog 必须整体加引号；PowerShell 里直接写 -Dbottleneck... 会被拆成主类名
java -Xms1g -Xmx4g ^
  "-Dbottleneck.heap.forceGc=true" ^
  -XX:+HeapDumpOnOutOfMemoryError ^
  "-XX:HeapDumpPath=.\logs\heapdump.hprof" ^
  "-Xlog:gc*=info:file=./logs/gc-%%t.log:time,uptime,level,tags:filecount=5,filesize=20M" ^
  "-Dfile.encoding=UTF-8" ^
  --add-opens java.base/java.lang.invoke=ALL-UNNAMED ^
  -jar .\target\poi-service.jar

echo.
echo 服务已停止
pause
