param(
    [string]$ScriptsDir,
    [string]$LogDir
)
$ErrorActionPreference = "Stop"
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")
$config = Read-DeployConfig
Invoke-PvaServiceBuildAndStart -Config $config -LogDir $LogDir
Write-Output "done"
