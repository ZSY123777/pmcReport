# SSH/SCP: key (OpenSSH) or hand-typed password (portable plink/pscp, no system install)
# Windows OpenSSH ControlMaster is unreliable -> not used.

$script:SshPasswordPlain = $null
$global:ReportDeploySshPassword = $null

function Get-RemoteTarget {
    param($Config)
    return "$($Config.REMOTE_USER)@$($Config.REMOTE_IP)"
}

function Resolve-PuttyTool {
    param([string]$ExeName)
    $bundled = Join-Path $PSScriptRoot "tools\putty\$ExeName"
    if (Test-Path $bundled) { return (Resolve-Path $bundled).Path }
    $cmd = Get-Command $ExeName -ErrorAction SilentlyContinue
    if ($cmd -and (Test-Path $cmd.Source)) { return $cmd.Source }
    foreach ($dir in @(
        "${env:ProgramFiles}\PuTTY",
        "${env:ProgramFiles(x86)}\PuTTY"
    )) {
        if (-not $dir) { continue }
        $candidate = Join-Path $dir $ExeName
        if (Test-Path $candidate) { return (Resolve-Path $candidate).Path }
    }
    return $null
}

function ConvertFrom-SecureStringPlain {
    param([SecureString]$Secure)
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secure)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}

function Get-PlinkHostKeyArgs {
    param($Config)
    $hostKey = $Config["SSH_HOST_KEY"]
    if (-not $hostKey) { return @() }
    return @("-hostkey", $hostKey)
}

function Test-HasSshKey {
    param($Config)
    return ($Config["SSH_KEY_PATH"] -and (Test-Path $Config["SSH_KEY_PATH"]))
}

function Connect-RemoteSession {
    param($Config)

    $target = Get-RemoteTarget $Config

    if (Test-HasSshKey -Config $Config) {
        if (-not (Get-Command ssh -ErrorAction SilentlyContinue)) {
            throw "未找到 ssh。请启用 Windows OpenSSH 客户端，或改用手输密码模式。"
        }
        Write-Host "SSH key login -> $target" -ForegroundColor Gray
        & ssh -i $Config["SSH_KEY_PATH"] -o StrictHostKeyChecking=accept-new $target "echo ok"
        if ($LASTEXITCODE -ne 0) { throw "ssh 登录失败: $target" }
        return
    }

    $plink = Resolve-PuttyTool -ExeName "plink.exe"
    $pscp = Resolve-PuttyTool -ExeName "pscp.exe"
    if (-not $plink -or -not $pscp) {
        throw @"
未找到便携版 plink/pscp（手输密码需要它们，无需管理员安装）。

请运行一次:
  powershell -ExecutionPolicy Bypass -File `"$PSScriptRoot\install-putty-portable.ps1`"
"@
    }

    Write-Host "SSH 连接 $target" -ForegroundColor Yellow
    $plainFromEnv = $env:REPORT_SSH_PASSWORD
    $plainFromCfg = $Config["SSH_PASSWORD"]
    if ($plainFromEnv) {
        Write-Host "使用环境变量 REPORT_SSH_PASSWORD" -ForegroundColor Gray
        $script:SshPasswordPlain = $plainFromEnv
    } elseif ($plainFromCfg -and $plainFromCfg -notmatch "^请填写" -and $plainFromCfg.Trim().Length -gt 0) {
        Write-Host "使用 deploy.config 中的 SSH_PASSWORD" -ForegroundColor Gray
        $script:SshPasswordPlain = $plainFromCfg.Trim()
    } else {
        Write-Host "请输入 Ubuntu 密码（只输一次，输入时不显示）：" -ForegroundColor Yellow
        $secure = Read-Host -AsSecureString
        if (-not $secure -or $secure.Length -eq 0) {
            throw "密码为空，已取消"
        }
        $script:SshPasswordPlain = ConvertFrom-SecureStringPlain -Secure $secure
    }
    $global:ReportDeploySshPassword = $script:SshPasswordPlain

    $hostKeyArgs = Get-PlinkHostKeyArgs -Config $Config
    & $plink -batch -pw $script:SshPasswordPlain @hostKeyArgs $target "echo ok"
    if ($LASTEXITCODE -ne 0) {
        $script:SshPasswordPlain = $null
        $global:ReportDeploySshPassword = $null
        throw @"
ssh 登录失败: $target

若提示 host key / Cannot confirm a host key：
  把 plink 打印的 SHA256 指纹填到 deploy.config 的 SSH_HOST_KEY=
"@
    }
    Write-Host "SSH 已登录（后续上传复用本次密码）" -ForegroundColor Green
}

function Disconnect-RemoteSession {
    $script:SshPasswordPlain = $null
    $global:ReportDeploySshPassword = $null
}

function Invoke-RemoteCommand {
    param(
        $Config,
        [string]$Command
    )
    # Windows 多行字符串可能带 \r，远程 bash 会报 $'\r'
    $Command = ($Command -replace "`r", "").Trim()
    $target = Get-RemoteTarget $Config

    if (Test-HasSshKey -Config $Config) {
        & ssh -i $Config["SSH_KEY_PATH"] -o StrictHostKeyChecking=accept-new $target $Command
        if ($LASTEXITCODE -ne 0) { throw "ssh failed: $Command" }
        return
    }

    $plink = Resolve-PuttyTool -ExeName "plink.exe"
    if (-not $plink) { throw "plink not found" }
    if (-not $script:SshPasswordPlain) { throw "请先 Connect-RemoteSession（手输密码）" }

    $hostKeyArgs = Get-PlinkHostKeyArgs -Config $Config
    & $plink -batch -pw $script:SshPasswordPlain @hostKeyArgs $target $Command
    if ($LASTEXITCODE -ne 0) { throw "plink failed: $Command" }
}

function Copy-ToRemote {
    param(
        $Config,
        [string]$LocalPath,
        [string]$RemotePath
    )
    if (-not (Test-Path $LocalPath)) {
        throw "local file not found: $LocalPath"
    }
    $target = Get-RemoteTarget $Config

    if (Test-HasSshKey -Config $Config) {
        & scp -i $Config["SSH_KEY_PATH"] -o StrictHostKeyChecking=accept-new $LocalPath "${target}:${RemotePath}"
        if ($LASTEXITCODE -ne 0) { throw "scp failed: $LocalPath -> $RemotePath" }
        return
    }

    $pscp = Resolve-PuttyTool -ExeName "pscp.exe"
    if (-not $pscp) { throw "pscp not found" }
    if (-not $script:SshPasswordPlain) { throw "请先 Connect-RemoteSession（手输密码）" }

    $hostKeyArgs = Get-PlinkHostKeyArgs -Config $Config
    & $pscp -batch -pw $script:SshPasswordPlain @hostKeyArgs $LocalPath "${target}:${RemotePath}"
    if ($LASTEXITCODE -ne 0) { throw "pscp failed: $LocalPath -> $RemotePath" }
}
