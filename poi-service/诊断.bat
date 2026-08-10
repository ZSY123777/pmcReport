@echo off
chcp 65001 > nul
title POI服务诊断工具
cls

echo.
echo ═══════════════════════════════════════════════════
echo   POI服务诊断工具
echo ═══════════════════════════════════════════════════
echo.

cd /d "%~dp0"

echo [1/4] 检查Java环境...
java -version
echo.

echo [2/4] 检查编译状态...
if exist "target\poi-service-1.0.0.jar" (
    echo ✅ jar包存在
) else (
    echo ❌ jar包不存在，请先编译
    pause
    exit /b 1
)
echo.

echo [3/4] 检查8080端口...
netstat -ano | findstr :8080
echo.

echo [4/4] 尝试启动服务（查看详细日志）...
echo ═══════════════════════════════════════════════════
echo   如果看到错误，请截图给我
echo ═══════════════════════════════════════════════════
echo.
timeout /t 3 /nobreak >nul

java -jar target\poi-service-1.0.0.jar

pause

