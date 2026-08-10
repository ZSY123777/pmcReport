---
name: poi-service-local-deploy
description: >-
  report 项目 poi-service 本地部署。会话进行中只做编译/单测（不动 8081）；会话结束且改过 poi-service 时
  再执行停服 → mvn package → 后台 Start-Process java → 一次性校验 8081。禁止会话中监听端口或挂后台 Java。
---

# poi-service 本地部署

## 时机（重要）

| 阶段 | 做什么 | 不做什么 |
|------|--------|----------|
| **会话进行中** | 改代码、跑相关 `mvn test` / 必要时 `mvn package -DskipTests` 验证编译 | 不停 8081、不 `Start-Process java`、不 `Await`/轮询端口、不 `block_until: 0` 挂 Java |
| **本会话即将结束** | 若本次改过 `poi-service/**`（或用户明确要求部署），**只在这一刻**跑完整部署脚本 | 不要在任务中途部署后继续监听 |

**例外**：用户说「先别部署」「现在部署一下」等——按用户原话调整。

用户说「部署/重启」且任务还要继续时：可立即部署一次，但**仍不要**在会话里持续监听 8081。

**收尾硬规则（防漏重启）**：本会话只要改过 `poi-service/**`，最后一轮回复前必须先跑 `redeploy.ps1` 并确认 8081 Listen；**禁止**用「要不要部署 / 需要的话我可以重启」收尾代替实际部署（用户明确说先别部署除外）。

## 会话中：代码检测（部署之前）

在 `D:\report\poi-service` 下，按改动范围跑单测或编译，确认通过后再结束会话：

```powershell
cd D:\report\poi-service
mvn test "-Dtest=改动的测试类" -q
```

或仅验证能编过（**不重启服务**）：

```powershell
cd D:\report\poi-service
mvn clean package -DskipTests
```

检测失败：在会话内修完再继续，**不要**在编译/测试未通过时跑部署脚本。

## 会话结束：部署（仅一次）

在 **`D:\report\poi-service`** 执行。`java` 用 **Start-Process 后台启动**，命令正常结束，不前台挂住。

```powershell
powershell -ExecutionPolicy Bypass -File D:\report\.cursor\skills\poi-service-local-deploy\scripts\redeploy.ps1
```

脚本等价于：

```powershell
cd D:\report\poi-service
Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue |
ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
mvn clean package -DskipTests
if ($LASTEXITCODE -eq 0) {
    Start-Process java -ArgumentList "-Xms1g", "-Xmx8g", "-jar", ".\target\poi-service.jar" -WorkingDirectory "D:\report\poi-service"
    Start-Sleep -Seconds 8
    Get-NetTCPConnection -LocalPort 8081 -State Listen
}
```

## 如何判断成功（仅在会话结束部署时查一次）

| 步骤 | 成功标志 |
|------|----------|
| 编译 | `mvn` 退出码 0，`BUILD SUCCESS` |
| 启动 | `Get-NetTCPConnection -LocalPort 8081 -State Listen` 有输出 |
| 结束 | Shell 正常返回；**查完端口即结束，不要循环监听** |

若 8 秒后未监听：可再 `Start-Sleep 5` **重查一次**；仍失败则汇报，不要声称部署成功。

## 会话收尾

部署脚本跑完（或编译/测试结论已明确）后，**尽快结束当轮回复**：简短说明结果即可，不要加长说明、不要继续轮询 8081、不要追问「还要我做什么」。

## 环境约定

| 项 | 值 |
|----|-----|
| 工作目录 | `D:\report\poi-service` |
| 端口 | 8081 |
| Jar | `target\poi-service.jar` |
| API 前缀 | `/poi-api` |

不要用 `启动.bat`（8080 已过时）。

## 禁止

- 会话中途改完代码就停服/重启（除非用户当场要求）
- 部署后用 `Await`、反复 `Get-NetTCPConnection`、或后台终端**持续监听** 8081
- 部署脚本已跑过后，**禁止再另开 Shell 重复 `Start-Process java`**（上轮端口未就绪应改脚本等待，不要二次启动）
- 禁止 `curl` / `Invoke-WebRequest` **挂后台**轮询 `integrate-progress`（会残留 background terminals）
- 前台 `java -jar` 占住 Agent 终端
- 只贴命令不执行（用户说先别部署时除外）
- 擅自改 jar 名、省略 `clean`、加未授权的 JVM 参数

## background terminals 说明

Cursor 侧栏「N background terminals」是 **Agent 历史 Shell 会话**，不是 poi-service 进程本身。
`redeploy.ps1` **无法自动关闭**这些会话；避免堆积的做法：

1. 部署只跑 **一次** `redeploy.ps1`，`block_until_ms` 给足（≥120000），不要 `block_until_ms: 0` 挂起
2. 不要用 `curl` 长时间轮询接口
3. 旧会话可在 Cursor 终端面板手动结束

## 失败后

汇报 `mvn` 错误尾部；编译失败不启动 java；端口未监听则说明「已编译但未就绪」。
