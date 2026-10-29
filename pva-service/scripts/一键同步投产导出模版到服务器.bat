@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo 将弹出窗口：请输入 Ubuntu 用户 l 的 SSH 密码（只一次）。
echo 完成后会自动上传明文投产导出模版并验证导出接口。
pause
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0_install_key_and_publish_pp.ps1"
pause
