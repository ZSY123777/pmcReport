# Agent 一键重启（Windows）
# 跨平台请用：python run.py start
powershell -ExecutionPolicy Bypass -File "$PSScriptRoot\scripts\win\start.ps1" @args
