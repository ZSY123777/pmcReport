@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo 正在生成 Excel 用户端测试工作簿（含宏）...
python create_excel_app_client_template.py
if errorlevel 1 goto err
python inject_excel_app_vba.py
if errorlevel 1 goto err
echo.
echo 完成: %~dp0Excel用户端模板.xlsm
echo 请用 Excel 打开，启用宏，在「用户端」配置 D1/D2 后测试按钮。
pause
exit /b 0
:err
echo 生成失败
pause
exit /b 1
