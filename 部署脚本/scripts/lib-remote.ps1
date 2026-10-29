# SSH/SCP: key (OpenSSH) or hand-typed password (portable plink/pscp, no system install)
# Windows OpenSSH ControlMaster is unreliable -> not used.

$script:SshPasswordPlain = $null
$global:ReportDeploySshPassword = $null
$script:SshKeyAuthOk = $null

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

function Test-SshKeyOptIn {
    param($Config)
    $flag = [string]$Config["SSH_USE_KEY"]
    return ($flag -eq "1" -or $flag -match '^(?i:true|yes|on)$')
}

function Test-HasSshKey {
    param($Config)
    # 默认关闭免密；须 SSH_USE_KEY=1 且密钥文件存在才启用
    if (-not (Test-SshKeyOptIn -Config $Config)) { return $false }
    return ($Config["SSH_KEY_PATH"] -and (Test-Path $Config["SSH_KEY_PATH"]))
}

function Test-OpenSshNoiseLine {
    param([string]$Line)
    if (-not $Line) { return $true }
    # Windows OpenSSH 成功收发后常见噪音；EAP=Stop + 2>&1 会当成 NativeCommandError
    return ($Line -match 'IO is still pending on closed socket' -or $Line -match '^close - ')
}

function Invoke-OpenSshNative {
    param(
        [scriptblock]$Action,
        [switch]$CaptureOutput
    )
    # ubuntu-run 等设了 $ErrorActionPreference=Stop；ssh/scp 写 stderr 会终止，须临时忽略。
    # 非捕获时不 2>&1，保留 scp 进度条；捕获时合并流并滤掉 Windows OpenSSH 噪音。
    $prevEap = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        if ($CaptureOutput) {
            $raw = & $Action 2>&1
            $code = $LASTEXITCODE
            $lines = @()
            foreach ($item in @($raw)) {
                $text = if ($item -is [System.Management.Automation.ErrorRecord]) {
                    [string]$item.Exception.Message
                } else {
                    [string]$item
                }
                if (Test-OpenSshNoiseLine -Line $text) { continue }
                if ($text) { $lines += $text }
            }
            return [pscustomobject]@{
                ExitCode = $code
                Output   = ($lines -join "`n").Trim()
                Lines    = $lines
            }
        }

        & $Action | Out-Null
        return [pscustomobject]@{
            ExitCode = $LASTEXITCODE
            Output   = $null
            Lines    = @()
        }
    } finally {
        $ErrorActionPreference = $prevEap
    }
}

function Test-SshKeyAuthWorks {
    param($Config)
    if (-not (Test-HasSshKey -Config $Config)) { return $false }
    if (-not (Get-Command ssh -ErrorAction SilentlyContinue)) { return $false }
    $target = Get-RemoteTarget $Config
    $r = Invoke-OpenSshNative -Action {
        & ssh -i $Config["SSH_KEY_PATH"] -o BatchMode=yes -o StrictHostKeyChecking=accept-new -o ConnectTimeout=15 $target "echo ok"
    }
    return ($r.ExitCode -eq 0)
}

# 仅 SSH_USE_KEY=1 且密钥可用时走 OpenSSH；否则 plink/pscp 手输密码（正式部署默认）
function Test-UseSshKeyAuth {
    param($Config)
    if ($null -ne $script:SshKeyAuthOk) { return $script:SshKeyAuthOk }
    if (-not (Test-HasSshKey -Config $Config)) {
        $script:SshKeyAuthOk = $false
        return $false
    }
    $script:SshKeyAuthOk = Test-SshKeyAuthWorks -Config $Config
    if (-not $script:SshKeyAuthOk) {
        Write-Host "SSH_USE_KEY=1 但密钥不可用，改用手输密码（只输一次）" -ForegroundColor Yellow
    }
    return $script:SshKeyAuthOk
}

function Connect-RemoteSession {
    param($Config)

    $target = Get-RemoteTarget $Config

    if (Test-UseSshKeyAuth -Config $Config) {
        Write-Host "SSH key login -> $target (免密)" -ForegroundColor Green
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
    $script:SshKeyAuthOk = $null
}

function Invoke-RemoteCommand {
    param(
        $Config,
        [string]$Command
    )
    # Windows 多行字符串可能带 \r，远程 bash 会报 $'\r'
    $Command = ($Command -replace "`r", "").Trim()
    $target = Get-RemoteTarget $Config

    if (Test-UseSshKeyAuth -Config $Config) {
        $r = Invoke-OpenSshNative -Action {
            & ssh -i $Config["SSH_KEY_PATH"] -o BatchMode=yes -o StrictHostKeyChecking=accept-new $target $Command
        }
        if ($r.ExitCode -ne 0) { throw "ssh failed: $Command`n$($r.Lines -join "`n")" }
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

    if (Test-UseSshKeyAuth -Config $Config) {
        $r = Invoke-OpenSshNative -Action {
            & scp -i $Config["SSH_KEY_PATH"] -o BatchMode=yes -o StrictHostKeyChecking=accept-new $LocalPath "${target}:${RemotePath}"
        }
        if ($r.ExitCode -ne 0) { throw "scp failed: $LocalPath -> $RemotePath`n$($r.Lines -join "`n")" }
        return
    }

    $pscp = Resolve-PuttyTool -ExeName "pscp.exe"
    if (-not $pscp) { throw "pscp not found" }
    if (-not $script:SshPasswordPlain) { throw "请先 Connect-RemoteSession（手输密码）" }

    $hostKeyArgs = Get-PlinkHostKeyArgs -Config $Config
    & $pscp -batch -pw $script:SshPasswordPlain @hostKeyArgs $LocalPath "${target}:${RemotePath}"
    if ($LASTEXITCODE -ne 0) { throw "pscp failed: $LocalPath -> $RemotePath" }
}

function Invoke-RemoteCommandOutput {
    param(
        $Config,
        [string]$Command
    )
    $Command = ($Command -replace "`r", "").Trim()
    $target = Get-RemoteTarget $Config

    if (Test-UseSshKeyAuth -Config $Config) {
        $r = Invoke-OpenSshNative -CaptureOutput -Action {
            & ssh -i $Config["SSH_KEY_PATH"] -o BatchMode=yes -o StrictHostKeyChecking=accept-new $target $Command
        }
        if ($r.ExitCode -ne 0) { throw "ssh failed: $Command`n$($r.Output)" }
        return $r.Output
    }

    $plink = Resolve-PuttyTool -ExeName "plink.exe"
    if (-not $plink) { throw "plink not found" }
    if (-not $script:SshPasswordPlain) { throw "请先 Connect-RemoteSession（手输密码）" }

    $hostKeyArgs = Get-PlinkHostKeyArgs -Config $Config
    $out = & $plink -batch -pw $script:SshPasswordPlain @hostKeyArgs $target $Command 2>&1
    if ($LASTEXITCODE -ne 0) { throw "plink failed: $Command`n$out" }
    return ($out | Out-String).Trim()
}

function Test-LocalGzipTar {
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) {
        throw "local file not found: $Path"
    }
    & tar -tzf $Path 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "本地 tgz 包损坏（tar -tzf 失败），请重跑打包: $Path"
    }
}

function Copy-ToRemoteVerified {
    param(
        $Config,
        [string]$LocalPath,
        [string]$RemotePath,
        [switch]$TestGzip,
        [int]$MaxRetries = 2
    )
    if (-not (Test-Path -LiteralPath $LocalPath)) {
        throw "local file not found: $LocalPath"
    }
    $expected = (Get-Item -LiteralPath $LocalPath).Length
    $remotePathQ = $RemotePath -replace "'", "'\''"
    for ($attempt = 0; $attempt -le $MaxRetries; $attempt++) {
        if ($attempt -gt 0) {
            Write-Host "  retry upload ($attempt/$MaxRetries): $RemotePath" -ForegroundColor Yellow
        }
        Copy-ToRemote -Config $Config -LocalPath $LocalPath -RemotePath $RemotePath
        $sizeLine = Invoke-RemoteCommandOutput -Config $Config -Command "stat -c%s '$remotePathQ' 2>/dev/null || echo 0"
        $remoteSize = 0
        [void][long]::TryParse(($sizeLine -split "`n" | Select-Object -Last 1).Trim(), [ref]$remoteSize)
        if ($remoteSize -ne $expected) {
            if ($attempt -ge $MaxRetries) {
                throw "上传后大小不一致: $RemotePath local=$expected remote=$remoteSize（网络/pscp 可能传断，请重试 deploy）"
            }
            continue
        }
        if ($TestGzip) {
            try {
                Invoke-RemoteCommand -Config $Config -Command "gzip -t '$remotePathQ'"
            } catch {
                if ($attempt -ge $MaxRetries) {
                    throw "远程 gzip 校验失败: $RemotePath（文件不完整，已自动重传仍失败）"
                }
                continue
            }
        }
        return
    }
}
