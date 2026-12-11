@echo off
chcp 65001 >nul
title win-run
echo.
echo  ===== win-run =====
echo  stop old -^> parallel start (agent + backend + pva + frontend) -^> summary
echo  services run in background; this window exits when done
echo  logs: scripts\logs\
echo.
powershell -ExecutionPolicy Bypass -File "%~dp0scripts\win-run.ps1"
set EXITCODE=%ERRORLEVEL%
if %EXITCODE% NEQ 0 (
  echo.
  echo  FAILED - see scripts\logs\
  pause
  exit /b %EXITCODE%
)
exit /b 0
