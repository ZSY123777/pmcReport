# win-run 成功后：在 .local-deploy/releases 登记当前本地版本快照
param(
    [hashtable]$Config
)

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
. (Join-Path $ScriptsDir "lib-version.ps1")

if (-not $Config) {
    . (Join-Path $ScriptsDir "lib-config.ps1")
    $Config = Read-DeployConfig
}

$repoRoot = $Config["_REPO_ROOT"]
$localDeploy = if ($Config["LOCAL_DEPLOY_DIR"]) {
    $Config["LOCAL_DEPLOY_DIR"]
} else {
    Join-Path $repoRoot ".local-deploy"
}
$agentRoot = $Config["AGENT_DIR"]
$backendJar = $Config["BACKEND_JAR_PATH"]
$jarName = if ($Config["BACKEND_JAR_NAME"]) { $Config["BACKEND_JAR_NAME"] } else { "poi-service.jar" }

$releasesDir = Join-Path $localDeploy "releases"
$versionId = New-DeployVersionId -RepoRoot $repoRoot -ReleasesDir $releasesDir
$relDir = Join-Path $releasesDir $versionId
New-Item -ItemType Directory -Force -Path $relDir | Out-Null

$jarSha = ""
if ($backendJar -and (Test-Path -LiteralPath $backendJar)) {
    $jarSha = Get-FileSha256Hex -Path $backendJar
    Copy-Item -LiteralPath $backendJar -Destination (Join-Path $relDir $jarName) -Force
}

$manifest = New-DeployManifestObject -VersionId $versionId -RepoRoot $repoRoot -Components @{
    agent = @{
        marker = "desktop-agent/DEPLOY_VERSION.json"
        note   = "local win-run"
    }
    backend = @{
        file   = $jarName
        sha256 = $jarSha
    }
    frontend = @{
        note = "npm run dev (8091), not dist zip"
    }
}

$agentVerFile = Join-Path $agentRoot "DEPLOY_VERSION.json"
Write-AgentDeployVersionFile -Path $agentVerFile -VersionId $versionId -RepoRoot $repoRoot
Copy-Item -LiteralPath $agentVerFile -Destination (Join-Path $relDir "agent-version.json") -Force

Write-DeployManifestFile -Path (Join-Path $relDir "manifest.json") -ManifestObject $manifest
Write-DeployManifestFile -Path (Join-Path $localDeploy "deploy.version.json") -ManifestObject $manifest

Set-Content -Path (Join-Path $localDeploy "active-version.txt") -Value $versionId -Encoding UTF8 -NoNewline
Set-Content -Path (Join-Path $localDeploy "last-success-version.txt") -Value $versionId -Encoding UTF8 -NoNewline

$winUser = if ($env:USERNAME) { $env:USERNAME } else { "local" }
$env:DEPLOY_DIR = $localDeploy
$env:AGENT_DIR = $agentRoot
$controlPs1 = Join-Path $ScriptsDir "deploy-control.ps1"
try {
    & powershell -NoProfile -ExecutionPolicy Bypass -File $controlPs1 register $versionId $winUser "win-run" | Out-Null
} catch {
    Write-Host "warn: deploy-control register skipped: $_" -ForegroundColor Yellow
    $pruned = @(Prune-OldDeployReleases -DeployDir $localDeploy)
    if ($pruned.Count -gt 0) {
        Write-Host "pruned old releases: $($pruned -join ', ')" -ForegroundColor DarkGray
    }
}

Write-Host "OK local version registered: $versionId" -ForegroundColor Green
Write-Host "  dir: $relDir" -ForegroundColor Gray

return $versionId
