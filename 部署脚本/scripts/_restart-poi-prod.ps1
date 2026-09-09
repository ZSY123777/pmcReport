$ErrorActionPreference = "Stop"
. "$PSScriptRoot\lib-config.ps1"
. "$PSScriptRoot\lib-remote.ps1"

$cfg = Read-DeployConfig
Connect-RemoteSession -Config $cfg
try {
    $remoteDir = $cfg["REMOTE_DIR"]
    $jarName = if ($cfg["BACKEND_JAR_NAME"]) { $cfg["BACKEND_JAR_NAME"] } else { "poi-service.jar" }
    $cmd = @"
bash -lc 'set -e
DEPLOY_DIR="$remoteDir"
JAR_PATH="$remoteDir/jar/$jarName"
mkdir -p "$remoteDir/logs"
if [ -f "$remoteDir/poi-service.pid" ]; then
  rm -f "$remoteDir/poi-service.pid"
fi
pkill -f "$jarName" 2>/dev/null || true
sleep 1
nohup java -Xms8g -Xmx24g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -jar "`$JAR_PATH" --spring.profiles.active=prod >"$remoteDir/logs/poi-service.log" 2>&1 &
echo `$! >"$remoteDir/poi-service.pid"
sleep 8
echo ===PID===
cat "$remoteDir/poi-service.pid"
echo ===PORT===
ss -ltnp | grep ":8081" || true
echo ===HTTP===
curl -sS -o /tmp/poi_http.out -w "%{http_code}\n" "http://127.0.0.1:8081/poi-api/agent/commands?limit=1" || true
echo ===LOG===
tail -n 80 "$remoteDir/logs/poi-service.log" 2>/dev/null || true
' 
"@
    Invoke-RemoteCommand -Config $cfg -Command $cmd
} finally {
    Disconnect-RemoteSession
}
