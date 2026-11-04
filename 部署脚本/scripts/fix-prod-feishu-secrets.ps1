# 将本地 prod-app-secrets.env 中非空项合并到远端 local-app-secrets.env，并重启 poi
$ErrorActionPreference = "Stop"
. "$PSScriptRoot\lib-config.ps1"
. "$PSScriptRoot\lib-remote.ps1"

function Write-UnixTextFile {
    param([string]$SourcePath, [string]$DestPath)
    $text = [IO.File]::ReadAllText($SourcePath) -replace "`r`n", "`n" -replace "`r", "`n"
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $DestPath -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($DestPath, $text, $utf8)
    return $DestPath
}

$cfg = Read-DeployConfig
Test-DeployConfigReady -Config $cfg -RequireSsh
$remoteDir = $cfg["REMOTE_DIR"]
$remoteScripts = "$remoteDir/scripts"
$staging = Join-Path $PSScriptRoot "staging"
if (-not (Test-Path $staging)) { New-Item -ItemType Directory -Force -Path $staging | Out-Null }

$prodAppSecrets = Join-Path $PSScriptRoot "prod-app-secrets.env"
if (-not (Test-Path -LiteralPath $prodAppSecrets)) {
    throw "缺少 prod-app-secrets.env"
}

Connect-RemoteSession -Config $cfg
try {
    Copy-ToRemote -Config $cfg -LocalPath $prodAppSecrets -RemotePath "$remoteDir/local-app-secrets.env.incoming"
    $mergePyLocal = Join-Path $PSScriptRoot "merge-app-secrets-env.py"
    $mergePyStaged = Write-UnixTextFile -SourcePath $mergePyLocal -DestPath (Join-Path $staging "merge-app-secrets-env.py")
    Copy-ToRemote -Config $cfg -LocalPath $mergePyStaged -RemotePath "$remoteScripts/merge-app-secrets-env.py"
    $live = "$remoteDir/local-app-secrets.env"
    $incoming = "$remoteDir/local-app-secrets.env.incoming"
    $cmd = "test -f $live && cp -f $live $remoteDir/.rollback/local-app-secrets.env.bak.`$(date +%Y%m%d%H%M%S) || true; python3 $remoteScripts/merge-app-secrets-env.py $live $incoming $live && rm -f $incoming"
    Invoke-RemoteCommand -Config $cfg -Command $cmd | Out-Host
    Invoke-RemoteCommand -Config $cfg -Command "chmod +x $remoteScripts/restart-poi-remote.sh && DEPLOY_DIR=$remoteDir bash $remoteScripts/restart-poi-remote.sh" | Out-Host
    Write-Host "OK Feishu secrets merged + poi restarted." -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
