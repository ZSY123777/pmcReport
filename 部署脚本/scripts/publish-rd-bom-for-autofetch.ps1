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
    throw "NAS 不可访问: $nasDir"
}

$files = Get-ChildItem -LiteralPath $nasDir -Filter "RD需求汇总*.xlsx" -File |
    Where-Object { $_.Name -notmatch 'DP' } |
    Sort-Object LastWriteTime -Descending
if (-not $files) {
    throw "NAS 中未找到 RD需求汇总*.xlsx"
}
$pick = $files[0]
Write-Host "NAS 最新: $($pick.FullName)" -ForegroundColor Cyan

$pvaDir = $config["PVA_DIR"]
$readBinary = Join-Path $pvaDir "scripts\read_binary.py"
if (-not (Test-Path -LiteralPath $readBinary)) {
    $readBinary = Join-Path $pvaDir "src\main\resources\scripts\read_binary.py"
}
if (-not (Test-Path -LiteralPath $readBinary)) {
    throw "read_binary.py not found under $pvaDir"
}

if (-not (Test-Path $StagingDir)) {
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
}
$localOut = Join-Path $StagingDir $pick.Name

$python = (Get-Command python -ErrorAction SilentlyContinue)
if (-not $python) { $python = Get-Command py -ErrorAction SilentlyContinue }
if (-not $python) { throw "python not found" }

Write-Host "python decrypt copy -> $localOut ..."
$copyPy = Join-Path $StagingDir "copy_bom_plain.py"
@'
import sys
from pathlib import Path
src, dst = Path(sys.argv[1]), Path(sys.argv[2])
data = src.read_bytes()
if len(data) < 4 or data[0] != 0x50 or data[1] != 0x4B:
    sys.stderr.write("not xlsx zip after read, head=%s\n" % list(data[:8]))
    sys.exit(1)
dst.write_bytes(data)
print(len(data))
'@ | Set-Content -Encoding ascii $copyPy
$proc = Start-Process -FilePath $python.Source -ArgumentList @($copyPy, $pick.FullName, $localOut) -Wait -PassThru -NoNewWindow
if ($proc.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $localOut)) {
    throw "Windows 解密拷贝失败（DLP 未把文件解成 xlsx）"
}
$head = [System.IO.File]::ReadAllBytes($localOut)[0..1]
if ($head[0] -ne 0x50 -or $head[1] -ne 0x4B) {
    throw "解密后仍非 xlsx zip（文件头 $($head -join ',')）"
}

$remoteDir = $config["REMOTE_DIR"]
$remoteInbox = "$remoteDir/autofetch-inbox"
Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteInbox"
    $remotePath = "$remoteInbox/$($pick.Name)"
    Write-Host "upload -> $remotePath" -ForegroundColor Yellow
    Copy-ToRemote -Config $config -LocalPath $localOut -RemotePath $remotePath
    Write-Host "OK. 明文已写入: $remotePath" -ForegroundColor Green
    Write-Host "服务器 deploy.config 建议: PVA_AUTO_FETCH_BOM_PLAIN_DIR=$remoteInbox" -ForegroundColor Green
    Write-Host "然后 restart-pva-prod.ps1 或全量 ubuntu-run 重启 pva；网页/定时抓取会优先读 inbox。" -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
