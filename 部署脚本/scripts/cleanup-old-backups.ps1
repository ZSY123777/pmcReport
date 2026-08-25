# 独立清理：rollback 目录最多保留 10 份最近旧文件。由启动脚本后台调用，自身不汇报。
param(
    [string]$TargetDir,
    [int]$Keep = 10
)

$ErrorActionPreference = "SilentlyContinue"
if (-not $TargetDir -or -not (Test-Path $TargetDir)) { exit 0 }
if ($Keep -lt 1) { $Keep = 10 }

Get-ChildItem -LiteralPath $TargetDir -Force |
    Sort-Object LastWriteTime -Descending |
    Select-Object -Skip $Keep |
    ForEach-Object {
        Remove-Item -LiteralPath $_.FullName -Recurse -Force -ErrorAction SilentlyContinue
    }

exit 0
