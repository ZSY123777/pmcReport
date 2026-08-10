@echo off
echo ================================
echo   安装项目依赖
echo ================================
echo.

cd /d %~dp0

echo 正在下载安装依赖包，请稍候...
call mvn clean install -DskipTests

echo.
echo 依赖安装完成！
echo.

pause

