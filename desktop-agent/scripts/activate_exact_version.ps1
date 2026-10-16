#requires -Version 5.1
<#
.SYNOPSIS
  第三方 Agent 脚本：按版本中控所选 version 精确激活部署。

.DESCRIPTION
  给版本中控 / 手工运维用。必须传入 -Version（列表里的精确号，禁止 latest）。
  实际逻辑在 部署脚本/scripts/activate-exact-version.ps1。

.EXAMPLE
  # 切到版本中控里点选的 1014003
  powershell -NoProfile -ExecutionPolicy Bypass -File D:\report\desktop-agent\scripts\activate_exact_version.ps1 -Version 1014003

.EXAMPLE
  # 仅同步 Agent 标记并重启 Agent
  ...\activate_exact_version.ps1 -Version 1014003 -AgentOnly

.EXAMPLE
  # 激活成功后同时记为 last-success（供「回滚到上次成功」）
  ...\activate_exact_version.ps1 -Version 1014003 -MarkSuccess
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Version,

    [switch]$AgentOnly,
    [switch]$MarkSuccess,
    [switch]$SkipFrontend,
    [int]$VerifyTimeoutSec = 90
)

$ErrorActionPreference = "Stop"

$agentRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$repoRoot = (Resolve-Path (Join-Path $agentRoot "..")).Path
$scriptsDir = Join-Path $repoRoot "部署脚本\scripts"
$core = Join-Path $scriptsDir "activate-exact-version.ps1"

if (-not (Test-Path -LiteralPath $core)) {
    throw "缺少核心脚本: $core"
}

$deployDir = Join-Path $repoRoot ".local-deploy"
if (-not (Test-Path -LiteralPath $deployDir)) {
    # 兼容读配置里的 DEPLOY_DIR
    $envFile = Join-Path $scriptsDir "deploy.env"
    if (Test-Path $envFile) {
        Get-Content $envFile | ForEach-Object {
            if ($_ -match '^\s*DEPLOY_DIR\s*=\s*(.+)\s*$') { $deployDir = $Matches[1].Trim().Trim('"') }
        }
    }
}

Write-Host "== agent activate_exact_version ==" -ForegroundColor Cyan
Write-Host "version = $Version"
Write-Host "agent   = $agentRoot"
Write-Host "deploy  = $deployDir"

& $core `
    -Version $Version `
    -DeployDir $deployDir `
    -AgentDir $agentRoot `
    -ScriptsDir $scriptsDir `
    -RepoRoot $repoRoot `
    -AgentOnly:$AgentOnly `
    -MarkSuccess:$MarkSuccess `
    -SkipFrontend:$SkipFrontend `
    -VerifyTimeoutSec $VerifyTimeoutSec

if ($LASTEXITCODE -ne 0 -and $null -ne $LASTEXITCODE) {
    exit $LASTEXITCODE
}
