#requires -Version 5.1
# ENCODING: keep UTF-8 WITH BOM. Windows PowerShell 5.1 mis-parses Chinese strings if saved as UTF-8 no BOM.
<#
.SYNOPSIS
  精确激活指定部署版本（禁止 latest / 隐式回退）。

.DESCRIPTION
  版本中控「切换」的可靠落地脚本。只认 -Version 指向的 releases/<id>/，
  不会误用 last-success、也不会用「目录里随便一个 jar」。

  修复点相对旧 Invoke-LocalVersionActivate：
  1. 必须显式传入版本号，且通过格式校验
  2. 后端 jar 优先取 poi-service.jar（按名），禁止 Get-ChildItem *.jar | First
  3. 解压 desktop-agent.tgz 之后再写 DEPLOY_VERSION.json，防止旧包覆盖标记
  4. 成功后写 active-version.txt，可选 -MarkSuccess 写 last-success
  5. 探活校验 Agent health.deployVersion == 目标版本（失败则抛错）

.EXAMPLE
  powershell -NoProfile -ExecutionPolicy Bypass -File .\activate-exact-version.ps1 -Version 1014001
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Version,

    [string]$DeployDir = "",
    [string]$AgentDir = "",
    [string]$ScriptsDir = "",
    [string]$RepoRoot = "",
    [switch]$AgentOnly,
    [switch]$MarkSuccess,
    [switch]$SkipFrontend,
    [int]$VerifyTimeoutSec = 90
)

$ErrorActionPreference = "Stop"

if (-not $ScriptsDir) {
    $ScriptsDir = $PSScriptRoot
}
. (Join-Path $ScriptsDir "lib-version.ps1")
. (Join-Path $ScriptsDir "lib-config.ps1")
. (Join-Path $ScriptsDir "lib-win.ps1")

$Version = $Version.Trim()
if (-not (Test-DeployVersionId -Version $Version)) {
    throw "非法版本号: '$Version'（期望 MddNNN，如 1014001）"
}
# 禁止语义别名，避免「以为切了所选版、实际在 build/list」
if ($Version -match '^(?i:latest|new|list|active|last-success)$') {
    throw "禁止使用别名 '$Version'，必须传入列表中的精确版本号"
}

$config = Read-DeployConfig
if (-not $RepoRoot) {
    $RepoRoot = if ($config["_REPO_ROOT"]) { $config["_REPO_ROOT"] } else { (Resolve-Path (Join-Path $ScriptsDir "..\..")).Path }
}
if (-not $DeployDir) {
    $DeployDir = if ($config["DEPLOY_DIR"]) { $config["DEPLOY_DIR"] } else { Join-Path $RepoRoot ".local-deploy" }
}
if (-not $AgentDir) {
    $AgentDir = if ($config["AGENT_DIR"]) { $config["AGENT_DIR"] } else { Join-Path $RepoRoot "desktop-agent" }
}
$config["AGENT_DIR"] = $AgentDir

$ReleasesDir = Join-Path $DeployDir "releases"
$rel = Join-Path $ReleasesDir $Version
if (-not (Test-Path -LiteralPath $rel)) {
    throw "版本目录不存在: $rel（请确认版本中控列表里的 version 与 releases 一致）"
}

$logDir = Join-Path $ScriptsDir "logs"
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
$activeFile = Join-Path $DeployDir "active-version.txt"
$lastOkFile = Join-Path $DeployDir "last-success-version.txt"

function Resolve-ReleaseJar {
    param([string]$ReleaseDir, [string]$PreferName = "poi-service.jar")
    $prefer = Join-Path $ReleaseDir $PreferName
    if (Test-Path -LiteralPath $prefer) {
        return Get-Item -LiteralPath $prefer
    }
    $jars = @(Get-ChildItem -LiteralPath $ReleaseDir -Filter "*.jar" -File -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch '(?i)pva-service' })
    if ($jars.Count -eq 1) { return $jars[0] }
    if ($jars.Count -gt 1) {
        $poi = $jars | Where-Object { $_.Name -match '(?i)^poi-service' } | Select-Object -First 1
        if ($poi) { return $poi }
        throw "release $ReleaseDir 含多个 jar，且无明确的 poi-service.jar: $($jars.Name -join ', ')"
    }
    return $null
}

function Write-Utf8Text([string]$Path, [string]$Text) {
    $dir = Split-Path $Path -Parent
    if ($dir -and -not (Test-Path $dir)) {
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
    }
    $utf8 = New-Object System.Text.UTF8Encoding $false
    [IO.File]::WriteAllText($Path, ($Text.Trim() + "`n"), $utf8)
}

function Assert-AgentReportsVersion {
    param([string]$Expect, [int]$TimeoutSec)
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    $last = ""
    while ((Get-Date) -lt $deadline) {
        try {
            $raw = Invoke-RestMethod -Uri "http://127.0.0.1:18081/health" -TimeoutSec 3
            $got = [string]$raw.deployVersion
            if (-not $got) { $got = [string]$raw.version }
            $last = $got
            if ($got -eq $Expect) {
                Write-Host "[verify] agent deployVersion=$got OK" -ForegroundColor Green
                return
            }
        } catch {
            $last = $_.Exception.Message
        }
        Start-Sleep -Seconds 2
    }
    throw "激活后 Agent 未报告目标版本 $Expect（最后读到: $last）。请检查 $AgentDir\DEPLOY_VERSION.json 与 releases\$Expect"
}

Write-DeployStep "activate-exact $Version"
Write-Host "release = $rel"
Write-Host "deploy  = $DeployDir"
Write-Host "agent   = $AgentDir"
Write-Host "agentOnly=$AgentOnly markSuccess=$MarkSuccess"

# 给 Web pending 响应留一点时间（从版本中控触发时）
Start-Sleep -Seconds 2

# 1) Agent 包：先解压（若有），再强制写入目标版本标记（覆盖 tgz 内旧标记）
$agentTgz = Join-Path $rel "desktop-agent.tgz"
if (Test-Path -LiteralPath $agentTgz) {
    $parent = Split-Path $AgentDir -Parent
    if (-not (Test-Path $parent)) {
        New-Item -ItemType Directory -Force -Path $parent | Out-Null
    }
    & tar -xzf $agentTgz -C $parent
    if ($LASTEXITCODE -ne 0) { throw "解压 desktop-agent.tgz 失败" }
    Write-Host "[sync] desktop-agent.tgz -> $parent" -ForegroundColor Gray
}

$agentMarker = Join-Path $AgentDir "DEPLOY_VERSION.json"
$agentVerSrc = Join-Path $rel "agent-version.json"
if (Test-Path -LiteralPath $agentVerSrc) {
    $obj = Get-Content -LiteralPath $agentVerSrc -Raw -Encoding UTF8 | ConvertFrom-Json
    $obj.version = $Version
    Write-JsonUtf8NoBom -Path $agentMarker -Object $obj
} else {
    Write-AgentDeployVersionFile -Path $agentMarker -VersionId $Version -RepoRoot $RepoRoot
}
Write-Host "[sync] DEPLOY_VERSION.json version=$Version (written AFTER tgz)" -ForegroundColor Gray

$jar = $null
if (-not $AgentOnly) {
    $mf = Join-Path $rel "manifest.json"
    if (Test-Path -LiteralPath $mf) {
        Copy-Item -LiteralPath $mf -Destination (Join-Path $DeployDir "deploy.version.json") -Force
        Write-Host "[sync] deploy.version.json" -ForegroundColor Gray
    }

    $dist = Join-Path $rel "dist.zip"
    if (Test-Path -LiteralPath $dist) {
        $feRoot = if ($config["FRONTEND_DIR"]) { $config["FRONTEND_DIR"] } else { Join-Path $RepoRoot "budget" }
        $feDist = Join-Path $feRoot "dist"
        if (Test-Path $feDist) { Remove-Item $feDist -Recurse -Force }
        Expand-Archive -Path $dist -DestinationPath $feDist -Force
        Write-Host "[sync] dist.zip -> $feDist" -ForegroundColor Gray
    } else {
        Write-Host "[warn] release 无 dist.zip：本地前端仍会用当前源码 npm run dev（后端/Agent 已按 $Version 切换）" -ForegroundColor Yellow
    }

    $jar = Resolve-ReleaseJar -ReleaseDir $rel
    if (-not $jar) {
        throw "版本 $Version 缺少 poi-service.jar（目录: $rel）"
    }
    $jarStore = Join-Path $DeployDir "jar"
    New-Item -ItemType Directory -Force -Path $jarStore | Out-Null
    Copy-Item -LiteralPath $jar.FullName -Destination (Join-Path $jarStore "poi-service.jar") -Force
    Write-Host "[sync] backend jar = $($jar.Name) -> $jarStore\poi-service.jar" -ForegroundColor Gray
}

Stop-LocalStack -Config $config

Write-Host "[restart] agent ..." -ForegroundColor Cyan
Start-AgentProcesses -Config $config -LogDir $logDir
Start-Sleep -Seconds 2
Wait-HttpOk -Url "http://127.0.0.1:18080/health" -Name "executor :18080" -TimeoutSec 90
Wait-HttpOk -Url "http://127.0.0.1:18081/health" -Name "agent :18081" -TimeoutSec 90
Assert-AgentReportsVersion -Expect $Version -TimeoutSec $VerifyTimeoutSec

if (-not $AgentOnly) {
    if (-not $jar) { $jar = Resolve-ReleaseJar -ReleaseDir $rel }
    if (-not $jar) { throw "版本 $Version 无 jar，无法启动后端" }
    Start-BackendJarSilent -Config $config -JarPath $jar.FullName -LogDir $logDir
    if (-not $SkipFrontend) {
        Start-FrontendDevSilent -Config $config -LogDir $logDir
    }
}

Write-Utf8Text -Path $activeFile -Text $Version
if ($MarkSuccess) {
    Write-Utf8Text -Path $lastOkFile -Text $Version
    Write-Host "[ok] last-success-version.txt = $Version" -ForegroundColor Green
}

Write-Host "[ok] exact version $Version is now active" -ForegroundColor Green
@{
    ok            = $true
    version       = $Version
    activeFile    = $activeFile
    agentMarker   = $agentMarker
    agentOnly     = [bool]$AgentOnly
    markSuccess   = [bool]$MarkSuccess
    releaseDir    = $rel
} | ConvertTo-Json -Compress
