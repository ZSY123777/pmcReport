@echo off
chcp 65001 >nul
title ubuntu-agent-run
echo.
echo  ===== ubuntu-agent-run =====
echo  ONLY upload + start desktop-agent on Ubuntu
echo  does NOT touch frontend / poi-service / local Win
echo  config: scripts\deploy.config
echo  options: -ListVersions  -Version YYYYMMDD-HHMMSS-gitsha
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-agent-run.ps1" %*
echo.
pause
