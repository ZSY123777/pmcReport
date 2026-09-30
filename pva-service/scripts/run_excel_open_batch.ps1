param([string[]]$Paths)
foreach ($p in $Paths) {
    Write-Host "=== $p ==="
    & "$PSScriptRoot\excel-open-test.ps1" -Path $p
}
