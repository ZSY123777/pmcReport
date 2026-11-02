param(
    [string]$ScriptsDir,
    [string]$LogDir
)
$ErrorActionPreference = "Stop"
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")
$config = Read-DeployConfig
# Agent 读 application-*.yml 里的 ${POI_DB_*}；需先注入 local-app-secrets.env
Import-LocalAppSecrets -ScriptsDir $ScriptsDir
Start-AgentProcesses -Config $config -LogDir $LogDir
Write-Output "started"
