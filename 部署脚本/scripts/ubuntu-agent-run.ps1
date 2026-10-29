# ubuntu-agent-run: ONLY upload + start desktop-agent on Ubuntu
# Does NOT touch frontend / poi-service / local Win services.
#
# 用法:
#   .\ubuntu-agent-run.ps1
#   .\ubuntu-agent-run.ps1 -Version 20260831-132045-a1b2c3d
#   .\ubuntu-agent-run.ps1 -ListVersions

param(
    [string]$Version = "",
    [switch]$ListVersions
)

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$DeployRoot = $ScriptsDir
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")
. (Join-Path $ScriptsDir "lib-version.ps1")

if ($ListVersions) {
    & (Join-Path $ScriptsDir "ubuntu-list-versions.ps1")
    return
}

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh
$versionPlan = Resolve-DeployVersionParam -Config $config -VersionParam $Version

if ($versionPlan.mode -eq "list") {
    & (Join-Path $ScriptsDir "ubuntu-list-versions.ps1")
    return
}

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

$remoteAgent = $config["REMOTE_AGENT_DIR"].TrimEnd('/')
$remoteDir = $config["REMOTE_DIR"]
$remoteParent = if ($remoteAgent.Contains('/')) {
    $remoteAgent.Substring(0, $remoteAgent.LastIndexOf('/'))
} else {
    throw "REMOTE_AGENT_DIR must be unix path: $remoteAgent"
}
$agentRoot = $config["AGENT_DIR"]
if (-not (Test-Path (Join-Path $agentRoot "run.py"))) {
    throw "local agent missing run.py: $agentRoot"
}

if (-not (Test-Path $StagingDir)) {
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
}

try {
    Connect-RemoteSession -Config $config

    $remoteScripts = "$remoteDir/scripts"
    $deployControlSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "deploy-control.sh") -DestPath (Join-Path $StagingDir "deploy-control.sh")
    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteScripts"
    Copy-ToRemote -Config $config -LocalPath $deployControlSh -RemotePath "$remoteScripts/deploy-control.sh"
    Invoke-RemoteCommand -Config $config -Command "chmod +x $remoteScripts/deploy-control.sh"

    $activeVersionId = ""

    if ($versionPlan.mode -eq "activate") {
        Write-Step "ubuntu-agent-run (activate $($versionPlan.versionId))"
        $activateSh = Write-UnixTextFile -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-activate-version.sh") -DestPath (Join-Path $StagingDir "ubuntu-remote-activate-version.sh")
        Copy-ToRemote -Config $config -LocalPath $activateSh -RemotePath "$remoteDir/scripts/ubuntu-remote-activate-version.sh"
        Invoke-RemoteCommand -Config $config -Command "chmod +x $remoteDir/scripts/ubuntu-remote-activate-version.sh"
        $actCmd = "DEPLOY_DIR=$remoteDir AGENT_DIR=$remoteAgent DEPLOY_VERSION=$($versionPlan.versionId) bash $remoteDir/scripts/ubuntu-remote-activate-version.sh"
        Invoke-RemoteCommand -Config $config -Command $actCmd
        $activeVersionId = $versionPlan.versionId
    } else {
        $deployVersionId = New-DeployVersionId -RepoRoot $config["_REPO_ROOT"] -ReleasesDir (Join-Path $config["_REPO_ROOT"] ".local-deploy\releases")
        Write-Step "ubuntu-agent-run (agent only) version: $deployVersionId"

        $stagingSecrets = $null
        if (Test-HasIportalPassword -Config $config) {
            Write-Step "agent secrets.env"
            $stagingSecrets = Join-Path $StagingDir "secrets.env"
            Write-AgentSecretsFile -Config $config -TargetPath $stagingSecrets
        } else {
            Write-Step "agent secrets.env (skip)"
            Write-Host "IPORTAL_PASSWORD 未填：不覆盖远端 secrets.env" -ForegroundColor Yellow
        }

        Write-Step "pack desktop-agent"
        Convert-AgentShellToLf -AgentRoot $agentRoot
        $agentTgz = Join-Path $StagingDir "desktop-agent-deploy.tgz"
        if (Test-Path $agentTgz) { Remove-Item $agentTgz -Force }
        $agentVersionFile = Join-Path $agentRoot "DEPLOY_VERSION.json"
        try {
            Write-AgentDeployVersionFile -Path $agentVersionFile -VersionId $deployVersionId -RepoRoot $config["_REPO_ROOT"]
            Push-Location $config["_REPO_ROOT"]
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
        } finally {
            if (Test-Path $agentVersionFile) { Remove-Item $agentVersionFile -Force }
        }
        Test-LocalGzipTar -Path $agentTgz
        $agentSha = Get-FileSha256Hex -Path $agentTgz
        $manifest = New-DeployManifestObject -VersionId $deployVersionId -RepoRoot $config["_REPO_ROOT"] -Components @{
            agent = @{ file = "desktop-agent.tgz"; sha256 = $agentSha; marker = "desktop-agent/DEPLOY_VERSION.json" }
        }
        $manifestPath = Join-Path $StagingDir "deploy.version.json"
        Write-DeployManifestFile -Path $manifestPath -ManifestObject $manifest
        Write-Host "  agent sha256: $agentSha" -ForegroundColor Gray

        Copy-ToRemoteVerified -Config $config -LocalPath $agentTgz -RemotePath "/tmp/desktop-agent-deploy.tgz" -TestGzip
        Copy-ToRemote -Config $config -LocalPath $manifestPath -RemotePath "$remoteDir/deploy.version.json"
        Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteDir/releases/$deployVersionId"
        Copy-ToRemote -Config $config -LocalPath $manifestPath -RemotePath "$remoteDir/releases/$deployVersionId/manifest.json"
        Copy-ToRemoteVerified -Config $config -LocalPath $agentTgz -RemotePath "$remoteDir/releases/$deployVersionId/desktop-agent.tgz" -TestGzip

        $winUser = if ($env:USERNAME) { $env:USERNAME } else { "windows" }
        $regCmd = "DEPLOY_DIR=$remoteDir AGENT_DIR=$remoteAgent bash $remoteScripts/deploy-control.sh register $deployVersionId $winUser agent-uploaded"
        try {
            Invoke-RemoteCommand -Config $config -Command $regCmd | Out-Null
            Write-Host "OK version registered: $deployVersionId" -ForegroundColor Green
        } catch {
            Write-Host "warn: register version failed (non-fatal): $_" -ForegroundColor Yellow
        }

        $unpackCmd = @"
bash -lc 'set -euo pipefail; mkdir -p "$remoteParent" "$remoteAgent/data"; gzip -t /tmp/desktop-agent-deploy.tgz; tar -xzf /tmp/desktop-agent-deploy.tgz -C "$remoteParent"; test -f "$remoteAgent/run.py"; rm -f /tmp/desktop-agent-deploy.tgz; chmod +x "$remoteAgent/run.py" "$remoteAgent/scripts/ubuntu/"*.sh 2>/dev/null || true; echo AGENT_OK'
"@
        Invoke-RemoteCommand -Config $config -Command (($unpackCmd -replace "`r", "").Trim())
        if ($stagingSecrets) {
            Copy-ToRemote -Config $config -LocalPath $stagingSecrets -RemotePath "$remoteAgent/data/secrets.env"
        }
        # PowerShell 无 printf；版本号写入远程 active-version.txt
        Invoke-RemoteCommand -Config $config -Command "printf '%s\n' '$deployVersionId' > '$remoteDir/active-version.txt'"
        $activeVersionId = $deployVersionId
    }

    $startSh = Write-UnixTextFile `
        -SourcePath (Join-Path $ScriptsDir "ubuntu-remote-agent-start.sh") `
        -DestPath (Join-Path $StagingDir "ubuntu-remote-agent-start.sh")
    Copy-ToRemote -Config $config -LocalPath $startSh -RemotePath "$remoteAgent/ubuntu-remote-agent-start.sh"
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

    $verifyCmd = @"
bash -lc 'AGENT_DIR="$remoteAgent"; if [[ -f "\$AGENT_DIR/DEPLOY_VERSION.json" ]]; then echo "--- agent version ---"; cat "\$AGENT_DIR/DEPLOY_VERSION.json"; fi; curl -sf http://127.0.0.1:18081/health; echo; curl -sf http://127.0.0.1:18080/health; echo'
"@
    Invoke-RemoteCommand -Config $config -Command $verifyCmd

    if ($activeVersionId) {
        $markCmd = "DEPLOY_DIR=$remoteDir AGENT_DIR=$remoteAgent bash $remoteScripts/deploy-control.sh mark-success $activeVersionId"
        try {
            Invoke-RemoteCommand -Config $config -Command $markCmd | Out-Null
        } catch {
            Write-Host "warn: mark-success failed (non-fatal): $_" -ForegroundColor Yellow
        }
    }

    Write-Step "[Ubuntu] agent ready"
} finally {
    Disconnect-RemoteSession
}
