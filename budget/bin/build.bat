@echo off
chcp 65001 >nul
echo.
echo ====================================
echo    Budget 前端打包构建
echo ====================================
echo.

cd %~dp0..

echo [1/3] 检查依赖...
if not exist node_modules (
    echo 未找到依赖，正在安装...
    call npm install
    if errorlevel 1 (
        echo [错误] 依赖安装失败！
        pause
        exit /b 1
    )
)

echo.
echo [2/3] 清理旧的构建文件...
if exist dist (
    rmdir /s /q dist
    echo 已删除旧的 dist 目录
)

echo.
echo [3/3] 开始打包构建...
call npm run build

if errorlevel 1 (
    echo.
    echo [错误] 构建失败！
    pause
    exit /b 1
)

if exist dist (
    echo.
    echo ====================================
    echo [✓] 打包完成！
    echo ====================================
    echo.
    echo 构建产物: %~dp0..\dist
    echo.
    echo 部署说明:
    echo 1. 将 dist 目录内所有文件上传到服务器
    echo 2. 在 nginx 中配置访问路径为 /budget
    echo 3. 配置 /poi-api 代理到后端 http://localhost:8081/api
    echo.
) else (
    echo [错误] 构建失败，未找到 dist 目录！
)

pause
