@echo off
chcp 65001 >nul
title ubuntu-stop
echo.
echo  ===== ubuntu-stop =====
echo  SSH and stop Ubuntu services
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-stop.ps1"
echo.
pause
