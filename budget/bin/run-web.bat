@echo off
echo.
echo [信息] 开始运行 Budget 前端页面...
echo.

cd %~dp0..

echo [信息] 检查 node_modules...
if not exist node_modules (
    echo [信息] 未找到依赖，正在安装...
    call npm install
)

echo.
echo [信息] 启动开发服务器...
npm run dev

pause
