@echo off
echo.
echo [信息] 安装 Budget 项目依赖...
echo.

cd %~dp0..

echo [信息] 开始安装 npm 依赖包...
call npm install

if %errorlevel% == 0 (
    echo.
    echo [成功] 依赖安装完成！
    echo.
) else (
    echo.
    echo [错误] 依赖安装失败！
    echo.
)

pause
