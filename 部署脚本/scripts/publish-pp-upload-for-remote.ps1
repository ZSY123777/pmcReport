# 将 Windows 上已解密/标准化的投产计划模版同步到 Linux pva 工作目录，供远程导出使用。
# 来源：pva-service/data/pp-upload/admin/{VersionNo}.xlsx（bulk 导入或网页上传后会生成）
# 目标：$REMOTE_DIR/data/pp-upload/admin/（pva 启动 cwd 为 REMOTE_DIR，默认 /home/l/local/budget）
# 用法：.\publish-pp-upload-for-remote.ps1

$ErrorActionPreference = "Stop"
$ScriptsDir = $PSScriptRoot
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-remote.ps1")

$config = Read-DeployConfig
Test-DeployConfigReady -Config $config -RequireSsh

$pvaDir = $config["PVA_DIR"]
$localAdmin = Join-Path $pvaDir "data\pp-upload\admin"
if (-not (Test-Path -LiteralPath $localAdmin)) {
    throw "missing local dir: $localAdmin (run bulk import or web upload on Windows first)"
}

$files = Get-ChildItem -LiteralPath $localAdmin -Filter "*.xlsx" -File
if (-not $files) {
    throw "no xlsx under admin folder"
}

$remoteDir = $config["REMOTE_DIR"].TrimEnd('/')
$remoteAdmin = "$remoteDir/data/pp-upload/admin"
$remoteBundled = "$remoteDir/data/pp-bundled"

function Test-XlsxZipHeader([string]$path) {
    $b = [System.IO.File]::ReadAllBytes($path)
    if ($b.Length -lt 4) { return $false }
    return ($b[0] -eq 0x50 -and $b[1] -eq 0x4B)
}

Connect-RemoteSession -Config $config
try {
    Invoke-RemoteCommand -Config $config -Command "mkdir -p $remoteAdmin $remoteBundled"
    foreach ($f in $files) {
        if (-not (Test-XlsxZipHeader $f.FullName)) {
            throw "not plain xlsx PK header: $($f.Name)"
        }
        $remotePath = "$remoteAdmin/$($f.Name)"
        Write-Host "upload $($f.Name) -> $remotePath" -ForegroundColor Yellow
        Copy-ToRemote -Config $config -LocalPath $f.FullName -RemotePath $remotePath
    }

    # DLP：直接 scp resources 下的 xlsx 可能传密文；先经 python 读出明文再上传。
    $extractPy = Join-Path $pvaDir "scripts\extract_pp_template_plain.py"
    $plainBundled = Join-Path $env:TEMP "pp-template-plain.xlsx"
    if (Test-Path -LiteralPath $extractPy) {
        & python $extractPy $plainBundled
        if ($LASTEXITCODE -ne 0 -or -not (Test-XlsxZipHeader $plainBundled)) {
            throw "bundled template decrypt failed: $plainBundled"
        }
        $remoteTpl = "$remoteBundled/PP_ProdDemandPlan_template.xlsx"
        Write-Host "upload bundled template (plain) -> $remoteTpl" -ForegroundColor Yellow
        Copy-ToRemote -Config $config -LocalPath $plainBundled -RemotePath $remoteTpl
    }

    Write-Host "OK remote export uses $remoteAdmin/*.xlsx" -ForegroundColor Green
    Write-Host "No pva restart needed; retry export on summary page." -ForegroundColor Green
} finally {
    Disconnect-RemoteSession
}
