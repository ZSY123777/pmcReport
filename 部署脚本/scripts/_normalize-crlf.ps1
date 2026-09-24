param([string[]]$Files = @('ubuntu-run.ps1', 'ubuntu-run-pva.ps1'))
foreach ($name in $Files) {
    $path = Join-Path $PSScriptRoot $name
    if (-not (Test-Path -LiteralPath $path)) { continue }
    $text = [IO.File]::ReadAllText($path) -replace "`r?`n", "`r`n"
    $utf8 = New-Object System.Text.UTF8Encoding $true
    [IO.File]::WriteAllText($path, $text, $utf8)
    $errs = $null
    $null = [System.Management.Automation.Language.Parser]::ParseFile($path, [ref]$null, [ref]$errs)
    if ($errs) { throw "$name still fails parse: $($errs[0].Message)" }
    Write-Host "OK CRLF + parse: $name"
}
