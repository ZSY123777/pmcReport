@echo off
chcp 65001 >nul
title ubuntu-run-pva
echo.
echo  ===== ubuntu-run-pva =====
echo  只部署 PVA：前端 dist + pva-service.jar -^> 远程 :8082
echo  不编译、不上传、不重启 poi-service（ubuntu-run 因 POI 缺类失败时用这个）
echo  config: scripts\deploy.config
echo  options: -SkipFrontend   不打前端，只更 jar
echo           -SkipBuild      不 mvn，用已有 pva-service.jar
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-run-pva.ps1" %*
echo.
pause
