@echo off
chcp 65001 >nul
title ubuntu-run
echo.
echo  ===== ubuntu-run =====
echo  全量：前端 + poi + pva + agent -^> 远程（本地 win-run 可继续跑，jar 打到 target/deploy-build）
echo  config: scripts\deploy.config
echo  options: -ListVersions  -Version YYYYMMDD-HHMMSS-gitsha
echo           -PvaOnly              只部署 PVA（前端+pva，不动远程 POI）
echo           -PvaOnly -SkipFrontend -SkipBuild   等同 deploy-pva.ps1
echo  只前端请用: ubuntu-run-frontend.bat
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-run.ps1" %*
echo.
pause
