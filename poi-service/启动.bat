@echo off
chcp 65001 > nul
title POI-Service - Excel分析服务
cls

echo.
echo ╔════════════════════════════════════════╗
echo ║   POI-Service - Excel分析服务          ║
echo ╚════════════════════════════════════════╝
echo.
echo 【功能特点】
echo   ✅ 分析Excel文件，提取所有单元格数据
echo   ✅ 自动生成MD + HTML双格式报告
echo   ✅ HTML文件带美观表格，可直接浏览器查看
echo   ✅ 结果保存到 mdlog 目录
echo.
echo ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
echo.

cd /d "%~dp0"

echo [1/3] 检查编译状态...
if not exist "target\poi-service-1.0.0.jar" (
    echo.
    echo ⚠️  未找到jar包，开始自动编译...
    echo.
    call mvn clean package -DskipTests
    if errorlevel 1 (
        echo.
        echo ❌ 编译失败！请检查Maven配置和网络连接。
        echo.
        pause
        exit /b 1
    )
    echo.
    echo ✅ 编译完成！
    echo.
) else (
    echo ✅ jar包已存在
    echo.
)

echo [2/3] 检查端口占用...
netstat -ano | findstr ":8080" | findstr "LISTENING" >nul
if %errorlevel% equ 0 (
    echo ⚠️  端口8080已被占用，请先关闭占用端口的程序
    echo.
    echo 查看占用端口的进程：
    netstat -ano | findstr ":8080"
    echo.
    pause
    exit /b 1
) else (
    echo ✅ 端口8080可用
    echo.
)

echo [3/3] 启动服务...
echo.
echo 📍 服务地址: http://localhost:8080/api
echo 🏥 健康检查: http://localhost:8080/api/test/health
echo 📂 输出目录: %~dp0mdlog\
echo.
echo 💡 按 Ctrl+C 可停止服务
echo.
echo ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
echo.

REM 添加 --add-opens 参数以消除 MyBatis-Plus 在 Java 9+ 模块系统下的警告
java --add-opens java.base/java.lang.invoke=ALL-UNNAMED -jar target\poi-service-1.0.0.jar

echo.
echo ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
echo 服务已停止
echo.
pause
