$key = Join-Path $env:USERPROFILE ".ssh\id_ed25519"
ssh -i $key -o BatchMode=yes -o ConnectTimeout=8 -o StrictHostKeyChecking=accept-new l@10.162.122.141 "echo KEY_OK"
Write-Host "exit=$LASTEXITCODE"
