@echo off
chcp 65001 >nul
title ubuntu-run
echo.
echo  ===== ubuntu-run =====
echo  build:prod + pack dist/jar + upload -^> remote deploy
echo  win-run 只起本地 npm run dev，不会更新 dist；本脚本会重新打生产包
echo  config: scripts\deploy.config
echo  options: -ListVersions  -Version YYYYMMDD-HHMMSS-gitsha
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-run.ps1" %*
echo.
pause
