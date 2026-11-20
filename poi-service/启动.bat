@echo off
chcp 65001 > nul
title POI-Service - Excel分析服务
cls

echo.
echo ========================================
echo   POI-Service - Excel分析服务
echo ========================================
echo.

cd /d "%~dp0"

set JAR=target\poi-service.jar
set PORT=8081

echo [1/3] 检查编译状态...
if not exist "%JAR%" (
    echo   未找到 %JAR%，开始自动编译...
    call mvn clean package -DskipTests
    if errorlevel 1 (
        echo.
        echo   编译失败！请检查 Maven 配置和网络连接。
        pause
        exit /b 1
    )
    echo   编译完成！
) else (
    echo   jar 包已存在
)
echo.

echo [2/3] 检查端口 %PORT% 占用...
netstat -ano | findstr ":%PORT%" | findstr "LISTENING" >nul
if %errorlevel% equ 0 (
    echo   端口 %PORT% 已被占用，正在停止旧进程...
    for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":%PORT%" ^| findstr "LISTENING"') do (
        taskkill /F /PID %%a >nul 2>&1
    )
    timeout /t 3 /nobreak >nul
    echo   旧进程已停止
) else (
    echo   端口 %PORT% 可用
)
echo.

echo [3/3] 启动服务...
echo.
echo   服务地址: http://localhost:%PORT%/poi-api
echo   数据库:   SQL Server (BudgetDB)
echo   前端代理: 8091 的 /poi-api 指向本服务
echo.
echo   按 Ctrl+C 可停止服务
echo.
echo ========================================
echo.

REM Java 9+ 模块系统下 MyBatis-Plus 需要 add-opens
java -Dfile.encoding=UTF-8 --add-opens java.base/java.lang.invoke=ALL-UNNAMED -jar "%JAR%"

echo.
echo ========================================
echo   服务已停止
echo.
pause
