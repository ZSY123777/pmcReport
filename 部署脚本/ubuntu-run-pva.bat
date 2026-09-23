@echo off
chcp 65001 >nul
title ubuntu-run-pva
echo.
echo  ===== ubuntu-run-pva =====
echo  推荐改用: ubuntu-run.bat -PvaOnly
echo  只部署 PVA：前端 dist + pva-service.jar -^> 远程 :8082（不动 POI）
echo  config: scripts\deploy.config
echo  options: -SkipFrontend   不打前端，只更 jar
echo           -SkipBuild      不 mvn，用已有 deploy-build jar
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-run.ps1" -PvaOnly %*
echo.
pause
