# Agent 一键停止（Windows）
# 跨平台请用：python run.py stop
powershell -ExecutionPolicy Bypass -File "$PSScriptRoot\scripts\win\stop.ps1" @args
