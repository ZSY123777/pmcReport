Add-Type -AssemblyName System.Windows.Forms
[System.Windows.Forms.MessageBox]::Show(
    "接下来需要输入 Ubuntu 用户 l @ 10.162.122.141 的 SSH 密码（只一次）。`n`n完成后会同步明文投产导出模版，修复「导出 Excel」报错。",
    "投产导出模版同步",
    [System.Windows.Forms.MessageBoxButtons]::OK,
    [System.Windows.Forms.MessageBoxIcon]::Information
) | Out-Null
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "_install_key_and_publish_pp.ps1")
