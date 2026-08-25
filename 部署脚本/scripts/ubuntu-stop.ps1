# [Ubuntu] SSH into server and run stop.sh

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

$remoteDir = $config["REMOTE_DIR"]
$remoteAgent = $config["REMOTE_AGENT_DIR"]

try {
    Connect-RemoteSession -Config $config
    Write-Host "[Ubuntu] stop remote services ..."
    $remoteCmd = "chmod +x $remoteDir/stop.sh 2>/dev/null; DEPLOY_DIR=$remoteDir AGENT_DIR=$remoteAgent bash $remoteDir/stop.sh"
    Invoke-RemoteCommand -Config $config -Command $remoteCmd
    Write-Host "[Ubuntu] stopped" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
