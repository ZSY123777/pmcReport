Get-ChildItem $PSScriptRoot | Select-Object Name, Length | Format-Table -AutoSize | Out-String -Width 200
