# 部署版本：生成 manifest、校验 sha256、写入 agent 版本文件

function Get-GitShortSha {
    param([string]$RepoRoot)
    if (-not (Get-Command git -ErrorAction SilentlyContinue)) { return "nogit" }
    Push-Location $RepoRoot
    try {
        $sha = (git rev-parse --short HEAD 2>$null)
        if ($sha) { return $sha.Trim() }
    } catch { }
    finally { Pop-Location }
    return "nogit"
}

function Get-GitBranchName {
    param([string]$RepoRoot)
    if (-not (Get-Command git -ErrorAction SilentlyContinue)) { return "" }
    Push-Location $RepoRoot
    try {
        $b = (git rev-parse --abbrev-ref HEAD 2>$null)
        if ($b) { return $b.Trim() }
    } catch { }
    finally { Pop-Location }
    return ""
}

# 构建时判定：工作区干净且相对上游无未推送提交 → 视为「本次文件已全部上传 git」
function Test-GitFilesUploaded {
    param([string]$RepoRoot)
    if (-not (Get-Command git -ErrorAction SilentlyContinue)) { return $false }
    if (-not $RepoRoot -or -not (Test-Path -LiteralPath $RepoRoot)) { return $false }
    Push-Location $RepoRoot
    try {
        $inside = (git rev-parse --is-inside-work-tree 2>$null)
        if (-not $inside -or $inside.Trim() -ne "true") { return $false }
        $porcelain = @(git status --porcelain 2>$null)
        if ($porcelain -and ($porcelain | Where-Object { $_ -and $_.Trim() }).Count -gt 0) {
            return $false
        }
        # Use single-quoted '@{u}' - double quotes make PowerShell parse a hashtable.
        $upstream = (git rev-parse --abbrev-ref '@{u}' 2>$null)
        if (-not $upstream -or -not "$upstream".Trim()) {
            # No upstream: cannot prove pushed
            return $false
        }
        $aheadRaw = (git rev-list --count '@{u}..HEAD' 2>$null)
        $ahead = 0
        if ($aheadRaw -and ("$aheadRaw").Trim() -match '^\d+$') {
            $ahead = [int]("$aheadRaw").Trim()
        }
        return ($ahead -eq 0)
    } catch {
        return $false
    } finally {
        Pop-Location
    }
}

# 版本号：月(1-2位，不补零) + 日(2位) + 当日序号(3位)，如 831001、105002、1015003
$script:DeployVersionIdPattern = '^([1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])\d{3}$'

function Get-DeployVersionDayPrefix {
    param([datetime]$When = (Get-Date))
    return "{0}{1:D2}" -f $When.Month, $When.Day
}

function Test-DeployVersionId {
    param([string]$Version)
    return [bool]($Version -match $script:DeployVersionIdPattern)
}

function New-DeployVersionId {
    param(
        [string]$RepoRoot,
        [string]$ReleasesDir = ""
    )
    $prefix = Get-DeployVersionDayPrefix
    $maxSeq = 0
    if ($ReleasesDir -and (Test-Path -LiteralPath $ReleasesDir)) {
        foreach ($d in Get-ChildItem -LiteralPath $ReleasesDir -Directory -ErrorAction SilentlyContinue) {
            if ($d.Name -match ('^' + [regex]::Escape($prefix) + '(\d{3})$')) {
                $seq = [int]$Matches[1]
                if ($seq -gt $maxSeq) { $maxSeq = $seq }
            }
        }
    }
    $next = $maxSeq + 1
    if ($next -gt 999) { throw "当日版本序号已满 (999)" }
    return "{0}{1:D3}" -f $prefix, $next
}

function Get-FileSha256Hex {
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) { return "" }
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function Write-JsonUtf8NoBom {
    param([string]$Path, $Object)
    $json = $Object | ConvertTo-Json -Depth 8 -Compress:$false
    $utf8 = New-Object System.Text.UTF8Encoding $false
    $dir = Split-Path $Path -Parent
    if ($dir -and -not (Test-Path $dir)) {
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
    }
    [IO.File]::WriteAllText($Path, $json + "`n", $utf8)
}

function New-DeployManifestObject {
    param(
        [string]$VersionId,
        [string]$RepoRoot,
        [hashtable]$Components
    )
    $uploaded = [bool](Test-GitFilesUploaded -RepoRoot $RepoRoot)
    return [ordered]@{
        version   = $VersionId
        builtAt   = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")
        gitCommit = (Get-GitShortSha -RepoRoot $RepoRoot)
        gitBranch = (Get-GitBranchName -RepoRoot $RepoRoot)
        gitFilesUploaded = $uploaded
        builtBy   = [Environment]::UserName
        components = $Components
    }
}

function Write-AgentDeployVersionFile {
    param(
        [string]$Path,
        [string]$VersionId,
        [string]$RepoRoot,
        [string]$Sha256 = ""
    )
    $obj = [ordered]@{
        version   = $VersionId
        builtAt   = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")
        gitCommit = (Get-GitShortSha -RepoRoot $RepoRoot)
        gitBranch = (Get-GitBranchName -RepoRoot $RepoRoot)
        component = "desktop-agent"
        sha256    = $Sha256
    }
    Write-JsonUtf8NoBom -Path $Path -Object $obj
}

function Write-DeployManifestFile {
    param([string]$Path, $ManifestObject)
    Write-JsonUtf8NoBom -Path $Path -Object $ManifestObject
}

function Read-DeployManifestFile {
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) { return $null }
    return (Get-Content -LiteralPath $Path -Raw -Encoding UTF8 | ConvertFrom-Json)
}

function Resolve-DeployVersionParam {
    param(
        $Config,
        [string]$VersionParam
    )
    $v = if ($VersionParam) { $VersionParam.Trim() } else { "" }
    if (-not $v) {
        $cfgVal = $Config["DEPLOY_VERSION"]
        $v = if ($cfgVal) { [string]$cfgVal.Trim() } else { "" }
    }
    if (-not $v -or $v -eq "latest" -or $v -eq "new") {
        return @{ mode = "build"; versionId = $null }
    }
    if ($v -eq "list") {
        return @{ mode = "list"; versionId = $null }
    }
    return @{ mode = "activate"; versionId = $v }
}

function Get-DeployReleaseSortKey {
    param([string]$ReleaseDir)
    $mf = Join-Path $ReleaseDir "manifest.json"
    if (Test-Path -LiteralPath $mf) {
        try {
            $m = Get-Content -LiteralPath $mf -Raw -Encoding UTF8 | ConvertFrom-Json
            if ($m.builtAt) { return [string]$m.builtAt }
        } catch { }
    }
    return (Get-Item -LiteralPath $ReleaseDir).LastWriteTimeUtc.ToString("o")
}

function Get-DeployRetentionKeep {
    param([int]$Default = 10)
    $raw = if ($env:DEPLOY_RETENTION_COUNT) { $env:DEPLOY_RETENTION_COUNT } else { "$Default" }
    try {
        $n = [int]$raw
        if ($n -lt 1) { return $Default }
        return $n
    } catch {
        return $Default
    }
}

function Remove-DeployVersionLabels {
    param([string]$LabelsFile, [string[]]$Versions)
    if (-not $Versions -or -not (Test-Path -LiteralPath $LabelsFile)) { return }
    try {
        $labels = Get-Content -LiteralPath $LabelsFile -Raw -Encoding UTF8 | ConvertFrom-Json
        $map = @{}
        if ($labels) {
            $labels.PSObject.Properties | ForEach-Object { $map[$_.Name] = $_.Value }
        }
        $changed = $false
        foreach ($v in $Versions) {
            if ($map.ContainsKey($v)) {
                $map.Remove($v) | Out-Null
                $changed = $true
            }
        }
        if ($changed) {
            ($map | ConvertTo-Json -Depth 6) + "`n" | Set-Content -Path $LabelsFile -Encoding UTF8
        }
    } catch { }
}

function Prune-OldDeployReleases {
    param(
        [string]$DeployDir,
        [int]$Keep = 10,
        [string[]]$ProtectVersions
    )
    if ($Keep -lt 1) {
        $Keep = Get-DeployRetentionKeep
    }
    if ($null -eq $ProtectVersions) {
        $ProtectVersions = @()
    }

    $releasesDir = Join-Path $DeployDir 'releases'
    if (-not (Test-Path -LiteralPath $releasesDir)) {
        return @()
    }

    $protect = @{}
    foreach ($v in $ProtectVersions) {
        if ($v) {
            $protect[$v.Trim()] = $true
        }
    }
    foreach ($name in @('active-version.txt', 'last-success-version.txt')) {
        $f = Join-Path $DeployDir $name
        if (Test-Path -LiteralPath $f) {
            $txt = (Get-Content -LiteralPath $f -Raw -Encoding UTF8).Trim()
            if ($txt) {
                $protect[$txt] = $true
            }
        }
    }

    $dirRows = @()
    $children = Get-ChildItem -LiteralPath $releasesDir -Directory -ErrorAction SilentlyContinue
    foreach ($child in $children) {
        $sortKey = Get-DeployReleaseSortKey -ReleaseDir $child.FullName
        $dirRows += New-Object pscustomobject -Property @{
            Version = $child.Name
            Path    = $child.FullName
            SortKey = $sortKey
        }
    }
    $dirRows = @($dirRows | Sort-Object SortKey -Descending)

    $keepSet = @{}
    $idx = 0
    foreach ($row in $dirRows) {
        if ($idx -lt $Keep) {
            $keepSet[$row.Version] = $true
            $idx = $idx + 1
        }
    }
    foreach ($k in $protect.Keys) {
        $keepSet[$k] = $true
    }

    $removed = @()
    foreach ($row in $dirRows) {
        if ($keepSet.ContainsKey($row.Version)) {
            continue
        }
        Remove-Item -LiteralPath $row.Path -Recurse -Force -ErrorAction SilentlyContinue
        $removed += $row.Version
    }
    if ($removed.Count -gt 0) {
        $labelsFile = Join-Path $DeployDir 'deploy-version-labels.json'
        Remove-DeployVersionLabels -LabelsFile $labelsFile -Versions $removed
    }
    return $removed
}
