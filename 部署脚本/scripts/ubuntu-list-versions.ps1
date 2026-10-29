# 列出 Ubuntu 上已保存的部署版本

param(
    [string]$ConfigPath = ""
)

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

$config = Read-DeployConfig -ConfigPath $ConfigPath
Test-DeployConfigReady -Config $config -RequireSsh

$remoteDir = $config["REMOTE_DIR"]
$remoteAgent = $config["REMOTE_AGENT_DIR"]

Write-Host ""
Write-Host "Ubuntu $($config['REMOTE_IP']) 部署版本" -ForegroundColor Cyan
Write-Host "  budget: $remoteDir" -ForegroundColor Gray
Write-Host "  agent:  $remoteAgent" -ForegroundColor Gray
Write-Host ""

$listCmd = @"
bash -lc 'set -euo pipefail;
D="$remoteDir"; A="$remoteAgent";
echo "=== active ===";
if [[ -f "\$D/active-version.txt" ]]; then cat "\$D/active-version.txt"; else echo "(none)"; fi;
if [[ -f "\$D/deploy.version.json" ]]; then echo "--- deploy.version.json ---"; cat "\$D/deploy.version.json"; fi;
if [[ -f "\$A/DEPLOY_VERSION.json" ]]; then echo "--- agent DEPLOY_VERSION.json ---"; cat "\$A/DEPLOY_VERSION.json"; fi;
echo "";
echo "=== releases (newest last) ===";
if [[ -d "\$D/releases" ]]; then ls -1 "\$D/releases" | tail -n 30; else echo "(no releases dir)"; fi;
echo "";
echo "=== health ===";
curl -sf "http://127.0.0.1:18081/health" 2>/dev/null || echo "agent health: FAIL";
echo "";
curl -sf "http://127.0.0.1:18080/health" 2>/dev/null || echo "executor health: FAIL";
'
"@

try {
    Connect-RemoteSession -Config $config
    Invoke-RemoteCommand -Config $config -Command $listCmd
} finally {
    Disconnect-RemoteSession
}
