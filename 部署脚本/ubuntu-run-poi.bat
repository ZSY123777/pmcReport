@echo off
chcp 65001 >nul
title ubuntu-run-poi
echo.
echo  ===== ubuntu-run-poi =====
echo  只部署 poi-service：打 jar -^> 上传 -^> 只重启远程 :8081
echo  不打前端、不重启 pva、不碰 agent、不覆盖远端密码
echo  config: scripts\deploy.config
echo  options: -SkipBuild    不 mvn，用已有 deploy-build jar
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-run-poi.ps1" %*
echo.
pause
