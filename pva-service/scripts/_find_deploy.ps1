$ErrorActionPreference = "Stop"
$repo = "d:\new\pmcReport"
$lib = Get-ChildItem -Path $repo -Recurse -Filter "lib-config.ps1" -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -match "scripts" } |
    Select-Object -First 1
if (-not $lib) { throw "lib-config.ps1 not found" }
Write-Host "LIB=$($lib.FullName)"
$scriptsDir = $lib.Directory.FullName
Write-Host "SCRIPTS=$scriptsDir"
. (Join-Path $scriptsDir "lib-config.ps1")
. (Join-Path $scriptsDir "lib-remote.ps1")
$config = Read-DeployConfig
Write-Host "REMOTE=$($config['REMOTE_USER'])@$($config['REMOTE_IP'])"
Write-Host "REMOTE_DIR=$($config['REMOTE_DIR'])"
Write-Host "SSH_KEY=$($config['SSH_KEY_PATH']) keyExists=$(Test-Path -LiteralPath $config['SSH_KEY_PATH'])"
Write-Host "SSH_PASSWORD_SET=$([bool]($config['SSH_PASSWORD'] -and $config['SSH_PASSWORD'].Trim().Length -gt 0))"
Write-Host "plink=$(Resolve-PuttyTool -ExeName 'plink.exe')"
