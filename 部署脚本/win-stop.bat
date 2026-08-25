@echo off
chcp 65001 >nul
title win-stop
echo.
echo  ===== win-stop =====
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\win-stop.ps1"
echo.
pause
