$ErrorActionPreference = "Continue"
Write-Host "=== SMB probe ==="
foreach ($p in @(
    '\\10.162.122.141\c$',
    '\\10.162.122.141\d$',
    '\\10.162.122.141\budget',
    '\\10.162.122.141\local',
    '\\10.162.122.141\share',
    '\\l-HP-Pro-Tower-480-G9-PCI-Desktop-PC\c$',
    '\\l-HP-Pro-Tower-480-G9-PCI-Desktop-PC\budget'
)) {
    Write-Host -NoNewline "$p -> "
    Write-Host (Test-Path $p)
}
Write-Host "=== ssh poll ==="
$key = Join-Path $env:USERPROFILE '.ssh\id_ed25519'
for ($i=1; $i -le 20; $i++) {
    & ssh -i $key -o BatchMode=yes -o ConnectTimeout=4 -o StrictHostKeyChecking=accept-new l@10.162.122.141 "echo KEY_OK; uname -a; ls -la /home/l/local/budget/data/pp-bundled 2>/dev/null | head"
    if ($LASTEXITCODE -eq 0) { Write-Host "AUTHORIZED at try $i"; exit 0 }
    Write-Host "wait $i exit=$LASTEXITCODE"
    Start-Sleep -Seconds 3
}
Write-Host "TIMEOUT"
exit 1
