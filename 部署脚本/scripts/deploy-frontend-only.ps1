# Build prod frontend, upload dist.zip, swap dist/ on server (no jar restart)
$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

function Write-UnixTextFile {
    param([string]$SourcePath, [string]$DestPath)
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

function Get-NpmCmd {
    $npm = (Get-Command npm.cmd -ErrorAction SilentlyContinue).Source
    if ($npm) { return $npm }
    $npm = (Get-Command npm -ErrorAction SilentlyContinue).Source
    if ($npm) { return $npm }
    throw "npm not found"
}

function New-UnixStyleZip {
    param([string]$SourceDir, [string]$ZipPath)
    if (-not (Test-Path $SourceDir)) { throw "source not found: $SourceDir" }
    $zipDir = Split-Path $ZipPath -Parent
    if (-not (Test-Path $zipDir)) { New-Item -ItemType Directory -Force -Path $zipDir | Out-Null }
    if (Test-Path $ZipPath) { Remove-Item $ZipPath -Force }
    $zipFull = [IO.Path]::GetFullPath($ZipPath)
    Push-Location $SourceDir
    try {
        & tar.exe -a -cf $zipFull *
        if ($LASTEXITCODE -ne 0) { throw "tar zip failed: $zipFull" }
    } finally {
        Pop-Location
    }
    return $zipFull
}

function Build-FrontendZip {
    param($Config, [string]$OutDir)
    if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Force -Path $OutDir | Out-Null }
    $frontendDir = $Config["FRONTEND_DIR"]
    $distDir = Join-Path $frontendDir "dist"
    $distEntry = Join-Path $distDir "main\index.html"
    $stagingZip = Join-Path $OutDir "dist.zip"
    $buildLog = Join-Path $OutDir "npm-build-prod.log"
    [void](Get-NpmCmd)

    Write-Host "npm run build:prod ..." -ForegroundColor Yellow
    Write-Host "  log -> $buildLog" -ForegroundColor Gray
    Push-Location $frontendDir
    try {
        Clear-MpaProdBuildEnv
        cmd.exe /c "npm run build:prod > `"$buildLog`" 2>&1"
        if (-not (Test-Path -LiteralPath $distEntry)) {
            throw "npm run build:prod failed (exit=$LASTEXITCODE). See $buildLog"
        }
    } finally {
        Pop-Location
    }

    Write-Host "pack dist/ -> unix zip" -ForegroundColor Gray
    return (New-UnixStyleZip -SourceDir $distDir -ZipPath $stagingZip)
}

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh
$remoteDir = $config["REMOTE_DIR"]

Write-Host "deploy-frontend-only -> $remoteDir/dist" -ForegroundColor Cyan
$distZip = Build-FrontendZip -Config $config -OutDir $StagingDir

$localSh = Join-Path $ScriptsDir "ubuntu-remote-deploy-frontend-only.sh"
$stagingSh = Write-UnixTextFile -SourcePath $localSh -DestPath (Join-Path $StagingDir "ubuntu-remote-deploy-frontend-only.sh")
$remoteSh = "$remoteDir/scripts/ubuntu-remote-deploy-frontend-only.sh"

Connect-RemoteSession -Config $config
try {
    Copy-ToRemote -Config $config -LocalPath $distZip -RemotePath "$remoteDir/dist.zip"
    Copy-ToRemote -Config $config -LocalPath $stagingSh -RemotePath $remoteSh
    Invoke-RemoteCommand -Config $config -Command "chmod +x $remoteSh && DEPLOY_DIR=$remoteDir bash $remoteSh"
    Write-Host "OK frontend deployed -> $remoteDir/dist" -ForegroundColor Green
    Write-Host "  check: http://$($config['REMOTE_IP'])/pvaInventoryEdit/" -ForegroundColor Cyan
} finally {
    Disconnect-RemoteSession
}
