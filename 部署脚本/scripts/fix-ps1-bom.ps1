# Add UTF-8 BOM to all .ps1 under scripts (PowerShell 5.1)

$scriptsDir = $PSScriptRoot
Get-ChildItem -Path $scriptsDir -Filter "*.ps1" | ForEach-Object {
    $content = [System.IO.File]::ReadAllText($_.FullName, [System.Text.UTF8Encoding]::new($false))
    [System.IO.File]::WriteAllText($_.FullName, $content, [System.Text.UTF8Encoding]::new($true))
    Write-Host "BOM $($_.FullName)"
}
