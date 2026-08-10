@echo off
echo ================================
echo   编译打包POI服务
echo ================================
echo.

cd /d %~dp0

echo 正在清理旧文件...
call mvn clean

echo.
echo 正在编译打包...
call mvn package -DskipTests

echo.
echo 编译完成！
echo 输出文件: target\poi-service-1.0.0.jar
echo.

pause

