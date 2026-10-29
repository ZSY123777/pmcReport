$ErrorActionPreference = "Stop"
$sshDir = Join-Path $env:USERPROFILE ".ssh"
if (-not (Test-Path $sshDir)) {
    New-Item -ItemType Directory -Force -Path $sshDir | Out-Null
}
$key = Join-Path $sshDir "id_ed25519"
$pub = "$key.pub"
if (-not (Test-Path $key)) {
    & ssh-keygen -t ed25519 -f $key -N '""' -q
}
Write-Host "KEY=$key"
Write-Host "PUB=$pub"
Get-Content $pub
