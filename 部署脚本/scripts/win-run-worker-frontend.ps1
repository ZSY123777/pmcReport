param(
    [string]$ScriptsDir,
    [string]$LogDir
)
$ErrorActionPreference = "Stop"
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")
$config = Read-DeployConfig
Start-FrontendDevProcess -Config $config -LogDir $LogDir
Write-Output "started"
