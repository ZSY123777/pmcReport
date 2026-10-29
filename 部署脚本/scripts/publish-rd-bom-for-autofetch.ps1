# 在 Windows 上从 NAS（DLP 透明解密）读取最新 RD需求汇总*.xlsx，上传到 Linux 服务器 autofetch-inbox。
# 服务器自动抓取会优先使用该目录（见 PvaAutoFetchService.watchDirCandidates）。
# 用法：.\publish-rd-bom-for-autofetch.ps1
# 建议：任务计划程序工作日 8:20 运行，早于 8:30 定时抓取。

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
$StagingDir = Join-Path $ScriptsDir "staging"

. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

$nasDir = $env:PVA_BOM_NAS_DIR
if (-not $nasDir) {
    $nasDir = "\\sznas01\MFGOA\PMC\PMC（物控组&RD物料组)"
}
if (-not (Test-Path -LiteralPath $nasDir)) {
    throw "NAS not accessible: $nasDir"
}

$files = Get-ChildItem -LiteralPath $nasDir -Filter "RD需求汇总*.xlsx" -File |
    Where-Object { $_.Name -notmatch 'DP' } |
    Sort-Object LastWriteTime -Descending
if (-not $files) {
    throw "No RD BOM xlsx found on NAS"
}
$pick = $files[0]
Write-Host "NAS latest: $($pick.FullName)" -ForegroundColor Cyan

$python = (Get-Command python -ErrorAction SilentlyContinue)
if (-not $python) { $python = Get-Command py -ErrorAction SilentlyContinue }
if (-not $python) { throw "python not found" }

if (-not (Test-Path $StagingDir)) {
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
}
# ASCII staging name: PS 5.1 + Chinese path can open a different/stale file than python wrote.
$localOut = Join-Path $StagingDir "rd-bom-plain.xlsx"
$copyPy = Join-Path $StagingDir "copy_bom_plain.py"
@'
import sys
from pathlib import Path
src, dst = Path(sys.argv[1]), Path(sys.argv[2])
data = src.read_bytes()
if len(data) < 4 or data[0] != 0x50 or data[1] != 0x4B:
    sys.stderr.write("not xlsx zip after read, head=%s size=%s\n" % (list(data[:8]), len(data)))
    sys.exit(1)
dst.parent.mkdir(parents=True, exist_ok=True)
dst.write_bytes(data)
print(len(data))
'@ | Set-Content -Encoding ascii $copyPy

# Must read NAS path via python so Windows DLP decrypts; Copy-Item gets ciphertext.
# Call python in-process (&) so Unicode paths with spaces are not truncated by Start-Process.
Write-Host "python NAS decrypt -> $localOut ..."
& $python.Source $copyPy $pick.FullName $localOut
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $localOut)) {
    throw "Windows decrypt copy failed (DLP did not yield xlsx). Try open the NAS file once in Excel, then re-run."
}
$head = [System.IO.File]::ReadAllBytes($localOut)[0..1]
if ($head[0] -ne 0x50 -or $head[1] -ne 0x4B) {
    throw ("Still not xlsx zip. head=" + ($head -join ','))
}
Write-Host ("OK plain xlsx bytes=" + (Get-Item -LiteralPath $localOut).Length) -ForegroundColor Green

$remoteDir = $config["REMOTE_DIR"]
$remoteInbox = "$remoteDir/autofetch-inbox"
Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteInbox"
    $remotePath = "$remoteInbox/$($pick.Name)"
    Write-Host "upload -> $remotePath" -ForegroundColor Yellow
    Copy-ToRemote -Config $config -LocalPath $localOut -RemotePath $remotePath
    Write-Host "OK plaintext uploaded: $remotePath" -ForegroundColor Green
    Write-Host "deploy.config: PVA_AUTO_FETCH_BOM_PLAIN_DIR=$remoteInbox" -ForegroundColor Green
    Write-Host "Then restart-pva-prod.ps1 or ubuntu-run; web/cron fetch prefers inbox." -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
