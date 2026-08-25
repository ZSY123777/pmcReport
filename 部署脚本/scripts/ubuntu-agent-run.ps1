# ubuntu-agent-run: ONLY upload + start desktop-agent on Ubuntu
# Does NOT touch frontend / poi-service / local Win services.

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$DeployRoot = $ScriptsDir
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

function Write-Step([string]$Msg) {
    Write-Host ""
    Write-Host "========================" -ForegroundColor Cyan
    Write-Host $Msg -ForegroundColor Cyan
    Write-Host "========================" -ForegroundColor Cyan
}

function Write-UnixTextFile {
    param([string]$SourcePath, [string]$DestPath)
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

function Convert-AgentShellToLf {
    param([string]$AgentRoot)
    $shFiles = Get-ChildItem $AgentRoot -Recurse -Filter "*.sh" -ErrorAction SilentlyContinue |
        Where-Object { $_.FullName -notmatch '[\\/]\.venv[\\/]' }
    foreach ($f in $shFiles) {
        $text = [IO.File]::ReadAllText($f.FullName) -replace "`r`n", "`n" -replace "`r", "`n"
        [IO.File]::WriteAllText($f.FullName, $text, (New-Object System.Text.UTF8Encoding $false))
    }
    Write-Host "  normalized $($shFiles.Count) .sh -> LF" -ForegroundColor Gray
}

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

Write-Step "ubuntu-agent-run (agent only)"
Write-Host "  will NOT restart frontend / poi-service" -ForegroundColor Gray

if (-not (Get-Command tar -ErrorAction SilentlyContinue)) {
    throw "tar not found"
}
if (-not (Test-Path $StagingDir)) {
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
}

$remoteAgent = $config["REMOTE_AGENT_DIR"].TrimEnd('/')
$remoteParent = if ($remoteAgent.Contains('/')) {
    $remoteAgent.Substring(0, $remoteAgent.LastIndexOf('/'))
} else {
    throw "REMOTE_AGENT_DIR must be unix path: $remoteAgent"
}
$agentRoot = $config["AGENT_DIR"]
if (-not (Test-Path (Join-Path $agentRoot "run.py"))) {
    throw "local agent missing run.py: $agentRoot"
}

# ---------- 1. secrets ----------
Write-Step "agent secrets.env"
$stagingSecrets = Join-Path $StagingDir "secrets.env"
Write-AgentSecretsFile -Config $config -TargetPath $stagingSecrets
Write-Host "OK secrets -> $stagingSecrets" -ForegroundColor Green

# ---------- 2. pack agent (LF shell scripts) ----------
Write-Step "pack desktop-agent"
Convert-AgentShellToLf -AgentRoot $agentRoot
$agentTgz = Join-Path $StagingDir "desktop-agent-deploy.tgz"
if (Test-Path $agentTgz) { Remove-Item $agentTgz -Force }
$repoRoot = $config["_REPO_ROOT"]
Push-Location $repoRoot
& tar --exclude="desktop-agent/.venv" `
    --exclude="desktop-agent/**/.venv" `
    --exclude="desktop-agent/**/__pycache__" `
    --exclude="desktop-agent/.env" `
    --exclude="desktop-agent/data/chrome-profile" `
    --exclude="desktop-agent/data/staging" `
    --exclude="desktop-agent/data/downloads" `
    -czf $agentTgz desktop-agent
if ($LASTEXITCODE -ne 0) { throw "tar desktop-agent failed" }
Pop-Location
Write-Host "OK agent -> $agentTgz" -ForegroundColor Green

$startSh = Write-UnixTextFile `
    -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-agent-start.sh") `
    -DestPath (Join-Path $StagingDir "ubuntu-remote-agent-start.sh")

# ---------- 3. upload + start ----------
Write-Step "upload + start agent on $($config['REMOTE_IP'])"
Write-Host "  unpack to: $remoteParent/desktop-agent" -ForegroundColor Gray

try {
    Connect-RemoteSession -Config $config

    Copy-ToRemote -Config $config -LocalPath $agentTgz -RemotePath "/tmp/desktop-agent-deploy.tgz"
    Write-Host "  uploaded tgz" -ForegroundColor Gray

    $unpackCmd = @"
bash -lc 'set -euo pipefail; mkdir -p "$remoteParent" "$remoteAgent/data"; tar -xzf /tmp/desktop-agent-deploy.tgz -C "$remoteParent"; test -f "$remoteAgent/run.py"; test -f "$remoteAgent/scripts/ubuntu/start.sh"; rm -f /tmp/desktop-agent-deploy.tgz; chmod +x "$remoteAgent/run.py" "$remoteAgent/run.sh" "$remoteAgent/stop.sh" "$remoteAgent/scripts/ubuntu/"*.sh 2>/dev/null || true; echo AGENT_OK'
"@
    $unpackCmd = ($unpackCmd -replace "`r", "").Trim()
    Invoke-RemoteCommand -Config $config -Command $unpackCmd
    Write-Host "OK unpacked -> $remoteAgent" -ForegroundColor Green

    Copy-ToRemote -Config $config -LocalPath $stagingSecrets -RemotePath "$remoteAgent/data/secrets.env"
    Write-Host "  uploaded secrets.env" -ForegroundColor Gray
    Copy-ToRemote -Config $config -LocalPath $startSh -RemotePath "$remoteAgent/ubuntu-remote-agent-start.sh"
    Write-Host "  uploaded start helper" -ForegroundColor Gray
    Invoke-RemoteCommand -Config $config -Command "chmod +x $remoteAgent/ubuntu-remote-agent-start.sh"

    Write-Step "[Ubuntu] start desktop-agent"
    $sudoPrefix = ""
    $pw = $script:SshPasswordPlain
    if (-not $pw) { $pw = $global:ReportDeploySshPassword }
    if ($pw) {
        $escaped = $pw.Replace("'", "'\''")
        $sudoPrefix = "SUDO_PASS='$escaped' "
    }
    $startCmd = "${sudoPrefix}AGENT_DIR=$remoteAgent bash $remoteAgent/ubuntu-remote-agent-start.sh"
    Invoke-RemoteCommand -Config $config -Command $startCmd

    Write-Step "[Ubuntu] agent ready"
    Write-Host "  health: http://127.0.0.1:18081/health (on server)" -ForegroundColor Green
    Write-Host "  dir:    $remoteAgent" -ForegroundColor Green
    Write-Host "  logs:   $remoteAgent/data/agent.log" -ForegroundColor Green
    Write-Host "          $remoteAgent/data/executor.log" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
