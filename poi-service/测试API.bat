@echo off
chcp 65001 > nul
echo ========================================
echo   POI-Service API测试脚本
echo ========================================
echo.

set BASE_URL=http://localhost:8080/api

echo [测试1] 健康检查
echo 请求: GET %BASE_URL%/test/health
curl -X GET "%BASE_URL%/test/health"
echo.
echo.

echo [测试2] 服务信息
echo 请求: GET %BASE_URL%/test/info
curl -X GET "%BASE_URL%/test/info"
echo.
echo.

echo [测试3] Excel分析（需要测试文件）
echo 说明：如果当前目录有test.xlsx文件，将会上传测试
if exist "test.xlsx" (
    echo 发现测试文件test.xlsx，正在上传...
    echo 请求: POST %BASE_URL%/budget/analyze
    curl -X POST -F "file=@test.xlsx" -F "time=2024-12-17 10:00:00" -F "remark=测试文件" "%BASE_URL%/budget/analyze"
    echo.
) else (
    echo 未找到test.xlsx文件，跳过此测试
    echo 提示：将Excel文件命名为test.xlsx放在此目录下即可测试
)
echo.

echo [测试4] 获取单元格值（需要测试文件）
if exist "test.xlsx" (
    echo 正在获取单元格值...
    echo 请求: POST %BASE_URL%/budget/cells
    curl -X POST -F "file=@test.xlsx" "%BASE_URL%/budget/cells"
    echo.
) else (
    echo 未找到test.xlsx文件，跳过此测试
)
echo.

echo ========================================
echo   测试完成！
echo ========================================
echo.
echo 如果所有测试都返回正常，说明POI-Service运行正常。
echo.
pause

