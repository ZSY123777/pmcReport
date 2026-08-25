$ErrorActionPreference = "Stop"
. "$PSScriptRoot\lib-config.ps1"
. "$PSScriptRoot\lib-remote.ps1"
$cfg = Read-DeployConfig
$agent = $cfg["REMOTE_AGENT_DIR"].TrimEnd('/')
$pw = $env:REPORT_SSH_PASSWORD
if (-not $pw) { throw "set REPORT_SSH_PASSWORD first" }
$pwEsc = $pw.Replace("'", "'\''")
try {
    Connect-RemoteSession -Config $cfg
    $cmd = @"
set -e
echo '--- wait apt lock ---'
for i in `$(seq 1 60); do
  if ! pgrep -x unattended-upgr >/dev/null 2>&1 && ! pgrep -x apt-get >/dev/null 2>&1; then
    break
  fi
  echo wait `$i/60 ...
  sleep 10
done
echo '--- install unixodbc ---'
echo '$pwEsc' | sudo -S DEBIAN_FRONTEND=noninteractive apt-get install -y unixodbc unixodbc-dev 2>&1 | tail -20
ldconfig -p | grep libodbc || true
grep find_window '$agent/ubuntu-executor/window/controller.py' || true
AGENT_DIR='$agent' SUDO_PASS='$pwEsc' bash '$agent/ubuntu-remote-agent-start.sh'
"@
    Invoke-RemoteCommand -Config $cfg -Command $cmd
} finally {
    Disconnect-RemoteSession
}
