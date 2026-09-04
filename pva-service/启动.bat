@echo off
chcp 65001 > nul
cd /d "%~dp0"
echo 启动 PVA 原始表导入服务...
call mvn spring-boot:run
pause
