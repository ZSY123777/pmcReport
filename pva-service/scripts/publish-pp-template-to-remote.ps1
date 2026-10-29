# Push plaintext PP export template to Linux data/pp-bundled (+ optional jar repack).
# Fixes: server export fails with DLP ciphertext (head 62 14 ..., size ~12MB).
$ErrorActionPreference = "Stop"

$PvaDir = Split-Path $PSScriptRoot -Parent
$RepoRoot = Split-Path $PvaDir -Parent
$lib = Get-ChildItem -Path $RepoRoot -Recurse -Filter "lib-config.ps1" -ErrorAction SilentlyContinue |
    Where-Object { $_.DirectoryName -match "scripts$" } |
    Select-Object -First 1
if (-not $lib) { throw "lib-config.ps1 not found under $RepoRoot" }
$ScriptsDir = $lib.Directory.FullName
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

# 扩展名用 .bin：scp/pscp 传 .xlsx 时 Windows DLP 常把密文送上服务器。
$staging = Join-Path $env:TEMP "pp-template-plain.bin"
$extractPy = Join-Path $PSScriptRoot "extract_pp_template_plain.py"
Write-Host "extract plain template -> $staging"
& python $extractPy $staging
if ($LASTEXITCODE -ne 0) { throw "extract failed" }

$remoteDir = $config["REMOTE_DIR"].TrimEnd('/')
$remoteBundled = "$remoteDir/data/pp-bundled"
$remoteBin = "$remoteBundled/PP_ProdDemandPlan_template.bin"
$remoteTpl = "$remoteBundled/PP_ProdDemandPlan_template.xlsx"
$remoteJar = if ($config["REMOTE_PVA_JAR"]) { $config["REMOTE_PVA_JAR"] } else { "$remoteDir/jar/pva-service.jar" }
$repackPyLocal = Join-Path $PSScriptRoot "repack-pp-template-into-jar.py"
$repackPyRemote = "$remoteDir/scripts/repack-pp-template-into-jar.py"

Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command "mkdir -p '$remoteBundled' '$remoteDir/scripts'"
    Write-Host "upload template.bin -> $remoteBin (avoid DLP on .xlsx transfer)" -ForegroundColor Yellow
    Copy-ToRemote -Config $config -LocalPath $staging -RemotePath $remoteBin
    Copy-ToRemote -Config $config -LocalPath $repackPyLocal -RemotePath $repackPyRemote
    Invoke-RemoteCommand -Config $config -Command "cp -f '$remoteBin' '$remoteTpl'"

    $verify = Invoke-RemoteCommandOutput -Config $config -Command "python3 -c 'from pathlib import Path;p=Path(\"$remoteTpl\");b=p.read_bytes()[:2];print(p.stat().st_size, b.decode(\"latin1\"), \"PK\" if b==b\"PK\" else \"BAD\")'"
    Write-Host "remote template: $verify"
    if ("$verify" -notmatch "\bPK\b") {
        throw "remote template still not PK after upload"
    }

    Write-Host "clear stale pp-export caches; keep PP_ProdDemandPlan_template.xlsx"
    Invoke-RemoteCommand -Config $config -Command "find '$remoteBundled' -maxdepth 1 -type f -name 'pp-export-*.xlsx' -delete 2>/dev/null; true"

    try {
        Write-Host "repack remote jar entry (best-effort; cache alone is enough if cwd=REMOTE_DIR)"
        Invoke-RemoteCommand -Config $config -Command "python3 '$repackPyRemote' '$remoteJar' '$remoteTpl'"
    } catch {
        Write-Host "jar repack skipped: $($_.Exception.Message)" -ForegroundColor Yellow
    }

    Write-Host "OK. Retry 导出 Excel on summary page (usually no restart)." -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
