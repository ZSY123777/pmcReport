# 兼容入口 -> ubuntu-run.ps1 -PvaOnly -SkipFrontend（只更 pva jar，不打前端）
# 要前端 + PVA 一次部署：.\ubuntu-run.ps1 -PvaOnly
param([switch]$SkipBuild)

$ErrorActionPreference = "Stop"
& (Join-Path $PSScriptRoot "ubuntu-run.ps1") -PvaOnly -SkipFrontend -SkipBuild:$SkipBuild
