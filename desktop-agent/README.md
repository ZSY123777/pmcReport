# AI Desktop Agent

**位置：`D:\report\desktop-agent`（report 仓库内唯一 Agent 目录）**

```text
D:\report\
├── poi-service\              ← Java 8081（单独启动）
└── desktop-agent\            ← Python Agent（run.ps1 一条命令启动）
    ├── ubuntu-agent\         ← 大脑 18081
    └── windows-executor\     ← 手脚 18080
```

```text
飞书妙搭 → poi-service /poi-api/agent/commands → desktop-agent → Windows Executor
                ↓
           SQL Server（agent_command / agent_command_event）
```

## 当前进度（MVP）

已实现并按阶段可运行：

| Phase | 能力 | 状态 |
| --- | --- | --- |
| 1 | Windows 截图 / 鼠标 / 键盘 | 已实现 |
| 2 | Ubuntu 下发 click 等 Action | 已实现 |
| 3 | Ubuntu OCR，返回文字 + bbox | 已实现 |
| 4 | `click_text`：OCR 定位后点击 | 已实现 |
| 5 | Vision 接口（无 Key 时回退 OCR） | 已骨架 |
| 6 | 规则技能 + 可选 LLM 规划 | 百度 Demo 可用 |
| 7 | Observe → Act → Verify → Retry | 已实现 |
| 8 | `POST /tasks` 给现有后端对接 | 已实现 poi-service `/agent/commands` |

Chrome 优先走 Playwright DOM；失败再 OCR / Vision。坐标点击只作为最后兜底。

## 目录

```text
desktop-agent/                 # D:\report\desktop-agent
├── run.ps1                    # Agent 一条命令启动
├── stop.ps1                   # Agent 一条命令停止
├── ubuntu-agent/              # 大脑：规划、OCR、Vision、状态机（18081）
└── windows-executor/          # 手脚：截图、键鼠、窗口、文件、浏览器（18080）
```

## 业务交接文档

文档已统一归入 **[`docs/desktop-agent/`](../docs/desktop-agent/README.md)**（本目录下同名 `.md` 仅为跳转）。

| 文档 | 内容 |
|---|---|
| [`docs/desktop-agent/README.md`](../docs/desktop-agent/README.md) | Agent 文档索引 |
| [`docs/desktop-agent/AGENT_PORTAL_ICORD_STEPS.md`](../docs/desktop-agent/AGENT_PORTAL_ICORD_STEPS.md) | iCoRD 工单导出步骤 |
| [`docs/desktop-agent/AGENT_SAP_ZPPR041_STEPS.md`](../docs/desktop-agent/AGENT_SAP_ZPPR041_STEPS.md) | **SAP ZPPR041 物料库存综合查询** |
| [`docs/desktop-agent/BACKEND_HOOK.md`](../docs/desktop-agent/BACKEND_HOOK.md) | poi-service / businessType 对接契约 |

## 环境

建议 **Python 3.12 或 3.13**。不要用 3.14：`pywin32` / `playwright` 可能没有对应轮子。

> 本机已用 **Python 3.13.9** 验证通过。3.13 下 OCR 依赖不可用时会自动回退到浏览器 DOM 文本。

**唯一路径：** `D:\report\desktop-agent`（`.env`、任务日志、暂存文件均在此目录下）。

1. 复制环境变量（若尚无 `.env`）：

```powershell
copy D:\report\desktop-agent\.env.example D:\report\desktop-agent\.env
```

把 Ubuntu 侧 `WINDOWS_EXECUTOR_URL` 填成 Windows 的实际 IP，例如 `http://192.168.1.20:18080`。

2. Windows Executor（必须在被控 Windows 上）：

```powershell
cd D:\report\desktop-agent\windows-executor
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
python -m playwright install chromium
python main.py
```

3. Ubuntu Agent（生产放 Ubuntu；本机 Windows 也可先跑通）：

```bash
cd /path/desktop-agent/ubuntu-agent
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
python main.py --serve
```

Windows 本机联调：

```powershell
cd D:\report\desktop-agent\ubuntu-agent
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
python main.py --serve
```

默认端口：Executor `18080`，Agent `18081`。

## 启动（Agent 与 poi-service 分开）

### Agent — 一条命令（18080 + 18081）

```powershell
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\run.ps1
```

停止 Agent：

```powershell
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\stop.ps1
```

启动后**等待 API 下发**，不会自动执行 Demo。

### poi-service — 单独启动（8081）

```powershell
cd D:\report\poi-service
mvn spring-boot:run
```

### 调试页（budget 前端）

开发环境：

```powershell
cd D:\report\budget
npm run dev:agentCommand
```

访问：

```text
http://localhost:8091/agentCommand/index.html
```

选任务 → 点「执行」即可（通过 `/poi-api` 代理到 poi-service）。

也可继续用 poi-service 静态页（需重启 poi-service）：

```text
http://localhost:8081/poi-api/agent-command-debug.html
```

### 一键下发指令（推荐，不用开网页）

先确保 **Agent + poi-service** 都已启动，然后：

```powershell
# 百度搜索 Demo（默认）
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\cmd.ps1

# iPortal 工单导出
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\cmd.ps1 portal
```

或更短的别名：

```powershell
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\cmd-baidu.ps1
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\cmd-portal.ps1
```

脚本会自动下发并轮询，直到 SUCCESS / FAILED。

## 本机已验证（2026-08-19）

**一键 Demo（跑 portal 工单并自动清理，不要与 run.ps1 连写）：**

```powershell
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\scripts\run_ocr_agent_cleanup.ps1
```

验证结果（Demo）：

- Windows Executor `18080` 健康检查通过
- Ubuntu Agent `18081` 健康检查通过，且能连通 Executor
- 百度搜索 Demo `LOCAL-DEMO-002` 返回 `SUCCESS`
- 日志：`D:\report\desktop-agent\ubuntu-agent\data\tasks\LOCAL-DEMO-002\events.jsonl`

## iPortal 业务 Demo

```powershell
# 首次写入登录密码（不会写入代码/日志）
powershell -File D:\report\desktop-agent\scripts\setup_portal_credentials.ps1 -Password '<your-password>'

# 启动服务后执行：登录 → iCoRD → 工单信息（苏州）→ Excel 导出并打开
D:\report\desktop-agent\ubuntu-agent\.venv\Scripts\python.exe D:\report\desktop-agent\scripts\run_portal_workorder_demo.py
```

流程：打开 [iPortal](https://portal.innolight.com:50001/) → 按需登录 → 点击 **iCoRD** → 左侧菜单 **生产 / 工单信息（苏州）** → 点击 **Excel导出** → 等待下载并用 Excel 打开。

## 第一阶段 Demo

先启动 Windows Executor，再执行：

```powershell
cd D:\report\desktop-agent\ubuntu-agent
python main.py "打开Chrome，进入百度，搜索“中际旭创”"
```

或通过 HTTP（给现有后端预留，本仓库不会去改旧后端）：

```http
POST http://<ubuntu>:18081/tasks
Content-Type: application/json

{
  "taskId": "TASK-001",
  "instruction": "打开Chrome，进入百度，搜索“中际旭创”"
}
```

任务结束后查询：

```http
GET http://<ubuntu>:18081/tasks/TASK-001
```

成功时 `status=SUCCESS`。现有后端后续只需接这个接口，继续做文件上传和飞书通知。

## 设计要点

- Agent 输出标准 Action，不直接操作桌面。
- 每个 Action 带 `actionId`，Windows 端做幂等，避免断线重试导致重复点击。
- 内网 HTTP 直连，无 Token 鉴权；文件路径限制在白名单目录；禁止 shutdown / format / 任意 shell。
- 密码只存 Windows Credential Manager，Agent 只传 `credential_id`。
- 验证码、MFA、连续失败会进入 `HUMAN_REQUIRED`，人工处理后 `POST /tasks/{id}/resume`。

写入凭证：

```powershell
cd D:\report\desktop-agent\windows-executor
python scripts_set_credential.py SAP_PROD
```

## 测试

不驱动真实桌面的单元测试：

```powershell
cd D:\report\desktop-agent\ubuntu-agent
python tests\test_planner.py
```

## 明确不做

- 不改飞书妙搭前端
- 不改现有后端通信 / 上传 / 群通知
- 不把 LLM / OCR / 数据库部署到 Windows
