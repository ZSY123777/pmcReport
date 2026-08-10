@echo off
REM 设置控制台为UTF-8编码
chcp 65001 > nul

title POI服务 - 自动编译启动（UTF-8编码）

cd /d "%~dp0"

echo.
echo ========================================
echo   POI服务 - 自动编译并启动
echo ========================================
echo.

REM [步骤1] 停止正在运行的服务
echo [步骤1] 检查并停止正在运行的服务...
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":8080" ^| findstr "LISTENING"') do (
    echo   发现进程 PID: %%a，正在停止...
    taskkill /F /PID %%a >nul 2>&1
    timeout /t 2 /nobreak >nul
)
echo   ✅ 端口检查完成
echo.

REM [步骤2] 清理并编译项目
echo [步骤2] 清理并编译项目...
echo   正在执行: mvn clean package -DskipTests
echo.
call mvn clean package -DskipTests
if errorlevel 1 (
    echo.
    echo ❌ 编译失败！请检查错误信息。
    echo.
    pause
    exit /b 1
)
echo.
echo   ✅ 编译完成
echo.

REM [步骤3] 检查jar包
echo [步骤3] 检查编译结果...
if not exist "target\poi-service-1.0.0.jar" (
    echo   ❌ 未找到jar包，编译可能失败
    pause
    exit /b 1
)
echo   ✅ jar包已生成
echo.

REM [步骤4] 启动服务
echo [步骤4] 启动服务...
echo.
echo   📍 服务地址: http://localhost:8080/api
echo   🏥 健康检查: http://localhost:8080/api/test/health
echo   📂 输出目录: %~dp0mdlog\
echo.
echo   💡 按 Ctrl+C 可停止服务
echo.
echo ========================================
echo.

REM 使用UTF-8启动Java应用
REM 添加 --add-opens 参数以消除 MyBatis-Plus 在 Java 9+ 模块系统下的警告
java -Dfile.encoding=UTF-8 --add-opens java.base/java.lang.invoke=ALL-UNNAMED -jar target\poi-service-1.0.0.jar

echo.
echo ========================================
echo 服务已停止
echo.
pause
