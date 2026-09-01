@echo off
chcp 65001 >nul
title ubuntu-list-versions
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\ubuntu-list-versions.ps1"
echo.
pause
