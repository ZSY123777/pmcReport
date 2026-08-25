# 一键下发 Agent 指令（无需打开调试页）
# 用法:
#   powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\cmd.ps1
#   powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\cmd.ps1 portal

param(
  [ValidateSet("portal", "outth")]
  [string]$Task = "portal",
  [string]$ApiBase = "http://127.0.0.1:8081/poi-api",
  [int]$PollSeconds = 180
)

$ErrorActionPreference = "Stop"

function Write-Step([string]$msg) {
  Write-Host "[$(Get-Date -Format 'HH:mm:ss')] $msg"
}

if ($Task -eq "outth") {
  $body = @{
    businessType = "out_th_export"
    source       = "one_click"
  }
  $label = "外发泰国台账导出"
} else {
  $body = @{
    businessType = "portal_icord"
    source       = "one_click"
  }
  $label = "iPortal 工单导出"
}

Write-Step "任务: $label"
Write-Step "下发中 ..."

try {
  $created = Invoke-RestMethod -Method POST `
    -Uri "$ApiBase/agent/commands" `
    -ContentType "application/json; charset=utf-8" `
    -Body ($body | ConvertTo-Json -Depth 5)
} catch {
  throw "下发失败。请确认 poi-service 已启动: cd D:\report\poi-service; mvn spring-boot:run`n$($_.Exception.Message)"
}

if ($created.code -ne 200) {
  throw "下发失败: $($created.message)"
}

$commandId = $created.data.commandId
Write-Step "commandId = $commandId"
Write-Step "轮询结果 ..."
$printed = 0

for ($i = 0; $i -lt $PollSeconds; $i++) {
  Start-Sleep -Seconds 2
  $detail = Invoke-RestMethod -Uri "$ApiBase/agent/commands/$commandId"
  $data = $detail.data
  $status = $data.status
  $lines = @()
  if ($data.progress -and $data.progress.log) {
    $lines = @($data.progress.log)
  } elseif ($data.progressLog) {
    $lines = @($data.progressLog -split "`n")
  }
  if ($lines.Count -gt $printed) {
    for ($n = $printed; $n -lt $lines.Count; $n++) {
      Write-Host $lines[$n]
    }
    $printed = $lines.Count
  }
  if ($status -in @("SUCCESS", "FAILED", "HUMAN_REQUIRED", "CANCELLED")) {
    Write-Host ""
    Write-Step $status
    if ($data.stagedPath) { Write-Host "文件: $($data.stagedPath)" }
    if ($data.filePath) { Write-Host "路径: $($data.filePath)" }
    if ($data.error) { Write-Host "错误: $($data.error)" -ForegroundColor Red }
    if ($status -eq "SUCCESS") {
      Write-Host "完成" -ForegroundColor Green
      exit 0
    }
    exit 1
  }
}

Write-Host "超时，请手动查询: $ApiBase/agent/commands/$commandId" -ForegroundColor Yellow
exit 1
