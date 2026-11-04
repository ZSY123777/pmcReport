@echo off
chcp 65001 >nul
title ubuntu-run
echo.
echo  ===== ubuntu-run =====
echo  全量：前端 + poi + pva -^> 远程（不含 agent，不动远端 agent）
echo  config: scripts\deploy.config
echo  options: -ListVersions  -Version YYYYMMDD-HHMMSS-gitsha
echo           -PvaOnly  只部署 PVA 前端+pva
echo           -PvaOnly -SkipFrontend -SkipBuild
echo  只前端: ubuntu-run-frontend.bat
echo  只后端 poi: ubuntu-run-poi.bat
echo  只 agent: ubuntu-agent-run.bat
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-run.ps1" %*
echo.
pause
