# 兼容旧命令 -> deploy-pva.ps1
param([switch]$ForceBuild, [switch]$SkipBuild)
if ($ForceBuild) { $SkipBuild = $false }
& (Join-Path $PSScriptRoot "deploy-pva.ps1") -SkipBuild:$SkipBuild
