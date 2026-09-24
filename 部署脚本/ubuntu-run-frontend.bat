@echo off
chcp 65001 >nul
title ubuntu-run-frontend
echo.
echo  ===== ubuntu-run-frontend =====
echo  只部署前端：build:prod -^> dist.zip -^> 远程换 dist/（不重启 jar/agent）
echo  config: scripts\deploy.config
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\deploy-frontend-only.ps1" %*
echo.
pause
