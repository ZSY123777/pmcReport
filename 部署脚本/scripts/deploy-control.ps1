# 本地 Windows 部署版本中控（与 deploy-control.sh 接口一致，输出 JSON）
param(
    [Parameter(Position = 0)]
    [string]$Command = "list",
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$Rest
)

$ErrorActionPreference = "Stop"

. (Join-Path $PSScriptRoot "lib-version.ps1")
. (Join-Path $PSScriptRoot "lib-config.ps1")
. (Join-Path $PSScriptRoot "lib-win.ps1")

$DeployDir = if ($env:DEPLOY_DIR) { $env:DEPLOY_DIR } else { "D:\report\.local-deploy" }
$AgentDir = if ($env:AGENT_DIR) { $env:AGENT_DIR } else { "D:\report\desktop-agent" }
$ReleasesDir = Join-Path $DeployDir "releases"
$ActiveFile = Join-Path $DeployDir "active-version.txt"
$LastOkFile = Join-Path $DeployDir "last-success-version.txt"
$JobsFile = Join-Path $DeployDir "deploy-jobs.json"
$ManifestLive = Join-Path $DeployDir "deploy.version.json"
$LabelsFile = Join-Path $DeployDir "deploy-version-labels.json"

function Read-AgentEnv {
    $map = @{}
    $envFile = Join-Path $AgentDir ".env"
    if (-not (Test-Path $envFile)) { return $map }
    Get-Content $envFile -Encoding UTF8 | ForEach-Object {
        $line = $_.Trim()
        if (-not $line -or $line.StartsWith("#")) { return }
        $idx = $line.IndexOf("=")
        if ($idx -lt 1) { return }
        $map[$line.Substring(0, $idx).Trim()] = $line.Substring($idx + 1).Trim()
    }
    return $map
}

function Get-AgentHealthUrls {
    $envMap = Read-AgentEnv
    $execPort = if ($envMap["EXECUTOR_PORT"]) { $envMap["EXECUTOR_PORT"] } else { "18080" }
    $agentPort = if ($envMap["AGENT_PORT"]) { $envMap["AGENT_PORT"] } else { "18081" }
    return @{
        Executor = "http://127.0.0.1:$execPort/health"
        Agent = "http://127.0.0.1:$agentPort/health"
        ExecutorPort = [int]$execPort
        AgentPort = [int]$agentPort
    }
}

function Ensure-Dirs {
    foreach ($p in @($DeployDir, $ReleasesDir)) {
        if (-not (Test-Path $p)) { New-Item -ItemType Directory -Force -Path $p | Out-Null }
    }
}

function Read-TextFile([string]$Path) {
    if (-not (Test-Path $Path)) { return "" }
    return (Get-Content -Path $Path -Raw -ErrorAction SilentlyContinue).Trim()
}

function Write-TextFile([string]$Path, [string]$Text) {
    $dir = Split-Path $Path -Parent
    if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    Set-Content -Path $Path -Value $Text -Encoding UTF8 -NoNewline
}

function Read-VersionLabels {
    if (-not (Test-Path $LabelsFile)) { return @{} }
    try {
        $obj = Get-Content $LabelsFile -Raw | ConvertFrom-Json
        $map = @{}
        if ($null -eq $obj) { return $map }
        $obj.PSObject.Properties | ForEach-Object { $map[$_.Name] = $_.Value }
        return $map
    } catch {
        return @{}
    }
}

function Write-VersionLabels([hashtable]$Labels) {
    Ensure-Dirs
    ($Labels | ConvertTo-Json -Depth 6) + "`n" | Set-Content -Path $LabelsFile -Encoding UTF8
}

function Set-VersionLabel {
    param([string]$Version, [string]$Status, [string]$Operator)
    $labels = Read-VersionLabels
    $labels[$Version] = [ordered]@{
        status = $Status
        operator = $Operator
        at = (Get-Date).ToString("o")
    }
    Write-VersionLabels $labels
}

function Remove-VersionLabel {
    param([string]$Version)
    $labels = Read-VersionLabels
    if ($labels.ContainsKey($Version)) {
        $labels.Remove($Version) | Out-Null
        Write-VersionLabels $labels
    }
}

function Clear-VersionPointerIfMatch {
    param([string]$Version)
    if ((Read-TextFile $ActiveFile) -eq $Version) { Write-TextFile $ActiveFile "" }
    if ((Read-TextFile $LastOkFile) -eq $Version) { Write-TextFile $LastOkFile "" }
}

function Get-FlatJobs {
    if (-not (Test-Path $JobsFile)) { return @() }
    try {
        $parsed = Get-Content $JobsFile -Raw | ConvertFrom-Json
        return @(Expand-JobNodes $parsed)
    } catch {
        return @()
    }
}

function Expand-JobNodes($node) {
    $out = @()
    if ($null -eq $node) { return $out }
    foreach ($item in @($node)) {
        if ($null -eq $item) { continue }
        $names = @($item.PSObject.Properties.Name)
        if ($names -contains 'id' -and $names -contains 'action') {
            $out += $item
        }
        if ($names -contains 'value') {
            $out += @(Expand-JobNodes $item.value)
        }
    }
    return $out
}

function Add-Job([string]$Action, [string]$Version, [string]$Status, [string]$Operator, [string]$Message) {
    Ensure-Dirs
    $jobs = @(Get-FlatJobs)
    $entry = [ordered]@{
        id = (Get-Date).ToString("yyyyMMddHHmmssffffff")
        action = $Action
        version = $Version
        status = $Status
        operator = $Operator
        message = $Message
        at = (Get-Date).ToString("o")
    }
    $jobs = ,$entry + $jobs | Select-Object -First 80
    ($jobs | ConvertTo-Json -Depth 6) + "`n" | Set-Content -Path $JobsFile -Encoding UTF8
    return $entry.id
}

function Test-VersionId([string]$Version) {
    if (-not (Test-DeployVersionId $Version)) {
        throw ('非法版本号: ' + $Version + '，格式 Mdd001 如 831001')
    }
}

function Invoke-HealthJson([string]$Url) {
    try {
        $r = Invoke-RestMethod -Uri $Url -TimeoutSec 5
        if ($null -eq $r) { return @{ ok = $true } }
        if ($r -is [hashtable] -or $r.PSObject) { return $r }
        return @{ ok = $true; data = $r }
    } catch {
        return @{ ok = $false; error = $_.Exception.Message }
    }
}

function Stop-LocalAgent {
    $urls = Get-AgentHealthUrls
    foreach ($port in @($urls.ExecutorPort, $urls.AgentPort)) {
        Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
            ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
    }
}

function Start-LocalAgent {
    $executorPy = Join-Path $AgentDir 'windows-executor\.venv\Scripts\python.exe'
    $agentPy = Join-Path $AgentDir 'ubuntu-agent\.venv\Scripts\python.exe'
    if (-not (Test-Path -LiteralPath $executorPy)) { throw ('missing ' + $executorPy) }
    if (-not (Test-Path -LiteralPath $agentPy)) { throw ('missing ' + $agentPy) }
    $logDir = Join-Path (Split-Path $PSScriptRoot -Parent) 'logs'
    if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Force -Path $logDir | Out-Null }

    $executorDir = Join-Path $AgentDir 'windows-executor'
    $agentSubDir = Join-Path $AgentDir 'ubuntu-agent'
    Start-Process -FilePath $executorPy -ArgumentList "main.py" -WorkingDirectory $executorDir -WindowStyle Hidden
    Start-Sleep -Seconds 2
    Start-Process -FilePath $agentPy -ArgumentList @("main.py", "--serve") -WorkingDirectory $agentSubDir -WindowStyle Hidden
    Start-Sleep -Seconds 2
}

function Get-AgentDeployVersion {
    $path = Join-Path $AgentDir "DEPLOY_VERSION.json"
    if (Test-Path $path) {
        try {
            $obj = Get-Content $path -Raw | ConvertFrom-Json
            return @{
                version = $obj.version
                builtAt = $obj.builtAt
                gitCommit = $obj.gitCommit
                gitBranch = $obj.gitBranch
            }
        } catch { }
    }
    $urls = Get-AgentHealthUrls
    try {
        $h = Invoke-RestMethod -Uri $urls.Agent -TimeoutSec 5
        if ($h.deployVersion) {
            return @{ version = [string]$h.deployVersion; source = "health" }
        }
    } catch { }
    return @{}
}

function Get-DeployVersionChronologyRank([string]$Version) {
    if ($Version -match '^(\d{1,2})(\d{2})(\d{3})$') {
        $month = [int]$Matches[1]
        $day = [int]$Matches[2]
        $seq = [int]$Matches[3]
        if ($month -ge 1 -and $month -le 12 -and $day -ge 1 -and $day -le 31) {
            return ('{0:D2}{1:D2}{2:D3}' -f $month, $day, $seq)
        }
    }
    return '0000000'
}

function Invoke-CmdList {
    Ensure-Dirs
    $active = Read-TextFile $ActiveFile
    $lastOk = Read-TextFile $LastOkFile
    $labels = Read-VersionLabels
    $items = @()
    if (Test-Path $ReleasesDir) {
        Get-ChildItem $ReleasesDir -Directory | Sort-Object Name -Descending | ForEach-Object {
            $ver = $_.Name
            $mf = Join-Path $_.FullName "manifest.json"
            $meta = @{}
            if (Test-Path $mf) {
                try {
                    $m = Get-Content $mf -Raw | ConvertFrom-Json
                    $meta = @{
                        builtAt = $m.builtAt
                        gitCommit = $m.gitCommit
                        gitFilesUploaded = $m.gitFilesUploaded
                        builtBy = $m.builtBy
                    }
                } catch { $meta = @{} }
            }
            $label = $labels[$ver]
            $markStatus = ""
            if ($label -and $label.status) { $markStatus = [string]$label.status }
            $items += [ordered]@{
                version = $ver
                builtAt = $meta.builtAt
                gitCommit = $meta.gitCommit
                gitFilesUploaded = $meta.gitFilesUploaded
                builtBy = $meta.builtBy
                hasAgent = Test-Path (Join-Path $_.FullName "desktop-agent.tgz")
                hasFrontend = Test-Path (Join-Path $_.FullName "dist.zip")
                hasBackend = [bool](Get-ChildItem $_.FullName -Filter "*.jar" -ErrorAction SilentlyContinue)
                isActive = ($ver -eq $active)
                isLastSuccess = ($ver -eq $lastOk)
                markStatus = $markStatus
            }
        }
    }
    $jobs = @(Get-FlatJobs)
    $out = [ordered]@{
        activeVersion = $active
        lastSuccessVersion = $lastOk
        releases = @(
            $items | Sort-Object @{
                Expression = { if ($_.builtAt) { [string]$_.builtAt } else { '' } }
                Descending = $true
            }, @{
                Expression = { Get-DeployVersionChronologyRank ([string]$_.version) }
                Descending = $true
            }
        )
        recentJobs = @($jobs | Select-Object -First 20)
        agentDeployVersion = Get-AgentDeployVersion
        environment = "local-windows"
    }
    $out | ConvertTo-Json -Depth 8 -Compress
}

function Invoke-CmdStatus {
    $urls = Get-AgentHealthUrls
    $manifest = @{}
    if (Test-Path $ManifestLive) {
        try {
            $m = Get-Content $ManifestLive -Raw | ConvertFrom-Json
            $manifest = @{
                version = $m.version
                builtAt = $m.builtAt
                gitCommit = $m.gitCommit
            }
        } catch { $manifest = @{} }
    }
    $out = [ordered]@{
        activeVersion = Read-TextFile $ActiveFile
        lastSuccessVersion = Read-TextFile $LastOkFile
        manifest = $manifest
        agentHealth = Invoke-HealthJson $urls.Agent
        executorHealth = Invoke-HealthJson $urls.Executor
        environment = "local-windows"
    }
    $out | ConvertTo-Json -Depth 8 -Compress
}

function Invoke-CmdRegister {
    param([string]$Version, [string]$Operator, [string]$Note)
    Test-VersionId $Version
    $rel = Join-Path $ReleasesDir $Version
    $mf = Join-Path $rel "manifest.json"
    if (-not (Test-Path $mf)) { throw "未找到 $mf" }
    Copy-Item $mf $ManifestLive -Force
    Write-TextFile $ActiveFile $Version
    Write-TextFile $LastOkFile $Version
    Set-VersionLabel -Version $Version -Status "success" -Operator $Operator
    Add-Job "register" $Version "ok" $Operator $Note | Out-Null
    $pruned = @(Prune-OldDeployReleases -DeployDir $DeployDir)
    if ($pruned.Count -gt 0) {
        Add-Job "prune" "" "ok" $Operator ("removed: " + ($pruned -join ", ")) | Out-Null
    }
}

function Invoke-CmdActivate {
    param([string]$Version, [switch]$AgentOnly, [string]$Operator)
    Test-VersionId $Version
    $rel = Join-Path $ReleasesDir $Version
    if (-not (Test-Path $rel)) { throw "版本目录不存在: $rel" }
    Add-Job "activate" $Version "running" $Operator "" | Out-Null

    Invoke-LocalVersionActivate -Version $Version -DeployDir $DeployDir -AgentDir $AgentDir `
        -ReleasesDir $ReleasesDir -ScriptsDir $PSScriptRoot -AgentOnly:$AgentOnly

    Write-TextFile $ActiveFile $Version
    Add-Job "activate" $Version "ok" $Operator "completed" | Out-Null
}

function Invoke-CmdMarkSuccess {
    param([string]$Version, [string]$Operator)
    if (-not $Version) { $Version = Read-TextFile $ActiveFile }
    if (-not $Version) { throw "无版本可标记" }
    Test-VersionId $Version
    $rel = Join-Path $ReleasesDir $Version
    if (-not (Test-Path $rel)) { throw "版本不存在: $Version" }
    Write-TextFile $LastOkFile $Version
    Set-VersionLabel -Version $Version -Status "success" -Operator $Operator
    Add-Job "mark-success" $Version "ok" $Operator "" | Out-Null
}

function Invoke-CmdMarkFailed {
    param([string]$Version, [string]$Operator)
    if (-not $Version) { throw "version 不能为空" }
    Test-VersionId $Version
    $rel = Join-Path $ReleasesDir $Version
    if (-not (Test-Path $rel)) { throw "版本不存在: $Version" }
    Set-VersionLabel -Version $Version -Status "failed" -Operator $Operator
    if ((Read-TextFile $LastOkFile) -eq $Version) { Write-TextFile $LastOkFile "" }
    Add-Job "mark-failed" $Version "ok" $Operator "" | Out-Null
}

function Invoke-CmdDelete {
    param([string]$Version, [string]$Operator)
    if (-not $Version) { throw "version 不能为空" }
    Test-VersionId $Version
    $rel = Join-Path $ReleasesDir $Version
    if (-not (Test-Path $rel)) { throw "版本不存在: $Version" }
    Remove-Item -LiteralPath $rel -Recurse -Force
    Remove-VersionLabel -Version $Version
    Clear-VersionPointerIfMatch -Version $Version
    Add-Job "delete" $Version "ok" $Operator "" | Out-Null
}

Ensure-Dirs

switch ($Command) {
    "list" { Invoke-CmdList }
    "status" { Invoke-CmdStatus }
    "register" {
        $ver = $Rest[0]
        $op = if ($Rest.Count -gt 1) { $Rest[1] } else { "" }
        $note = if ($Rest.Count -gt 2) { $Rest[2] } else { "" }
        Invoke-CmdRegister -Version $ver -Operator $op -Note $note
        @{ ok = $true; version = $ver } | ConvertTo-Json -Compress
    }
    "activate" {
        $ver = $Rest[0]
        $agentOnly = $Rest -contains "--agent-only"
        $op = ($Rest | Where-Object { $_ -ne "--agent-only" -and $_ -ne $ver } | Select-Object -Last 1)
        if (-not $op) { $op = "" }
        Invoke-CmdActivate -Version $ver -AgentOnly:$agentOnly -Operator $op
        @{ ok = $true; version = $ver } | ConvertTo-Json -Compress
    }
    "rollback-last-success" {
        $op = if ($Rest.Count -gt 0) { $Rest[0] } else { "" }
        $ver = Read-TextFile $LastOkFile
        if (-not $ver) { throw "无 last-success-version" }
        Invoke-CmdActivate -Version $ver -Operator $op
        @{ ok = $true; version = $ver } | ConvertTo-Json -Compress
    }
    "mark-success" {
        $ver = if ($Rest.Count -gt 0) { $Rest[0] } else { "" }
        $op = if ($Rest.Count -gt 1) { $Rest[1] } else { "" }
        Invoke-CmdMarkSuccess -Version $ver -Operator $op
        @{ ok = $true; version = $ver } | ConvertTo-Json -Compress
    }
    "mark-failed" {
        $ver = $Rest[0]
        $op = if ($Rest.Count -gt 1) { $Rest[1] } else { "" }
        Invoke-CmdMarkFailed -Version $ver -Operator $op
        @{ ok = $true; version = $ver } | ConvertTo-Json -Compress
    }
    "delete" {
        $ver = $Rest[0]
        $op = if ($Rest.Count -gt 1) { $Rest[1] } else { "" }
        Invoke-CmdDelete -Version $ver -Operator $op
        @{ ok = $true; version = $ver } | ConvertTo-Json -Compress
    }
    default { throw "unknown command: $Command" }
}
