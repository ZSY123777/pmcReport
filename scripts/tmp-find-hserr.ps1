Get-ChildItem 'D:\report\poi-service' -Filter 'hs_err_pid*' -ErrorAction SilentlyContinue | Select-Object FullName, LastWriteTime
Get-ChildItem 'D:\report' -Filter 'hs_err_pid*' -ErrorAction SilentlyContinue | Select-Object FullName, LastWriteTime
Get-ChildItem $env:TEMP -Filter 'hs_err_pid*' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 5 FullName, LastWriteTime
# recent java dumps
Get-ChildItem 'D:\report\poi-service' -Filter '*.log' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 10 Name, Length, LastWriteTime
Get-ChildItem 'D:\report\poi-service\logs' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 10 Name, Length, LastWriteTime
