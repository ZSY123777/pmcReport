# 与 report / 飞书妙搭的对接契约

推荐飞书妙搭走 **poi-service**（同一套 SQL Server），不要直连 Python Agent。

## report 后端接口（飞书妙搭用这个）

Base: `http://<host>:8081/poi-api`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/agent/commands` | 下发指令（转发 desktop-agent，并落库） |
| GET | `/agent/commands/dispatch` | 调试下发，适合直接拼 URL 联调 |
| GET | `/agent/commands/{commandId}` | 查询执行进度与最近事件 |
| GET | `/agent/commands` | 列表（可筛 businessType / status / externalRef） |
| PUT | `/agent/commands/{commandId}` | 更新备注/状态等 |
| POST | `/agent/commands/{commandId}/cancel` | 取消 |
| DELETE | `/agent/commands/{commandId}` | 删除指令及事件 |

下发示例：

```http
POST /poi-api/agent/commands
Content-Type: application/json
```

```json
{
  "commandId": "PORTAL-WORKORDER-001",
  "businessType": "portal_icord",
  "source": "feishu_miaoda",
  "externalRef": "miaoda_record_abc123"
}
```

调试时也可直接用 GET：

```http
GET /poi-api/agent/commands/dispatch?businessType=portal_icord&source=debug_console
```

### 立即响应（下发）

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "commandId": "PORTAL-WORKORDER-001",
    "businessType": "portal_icord",
    "status": "CREATED",
    "source": "feishu_miaoda",
    "externalRef": "miaoda_record_abc123"
  }
}
```

### 执行反馈（轮询）

```http
GET /poi-api/agent/commands/PORTAL-WORKORDER-001
```

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "commandId": "PORTAL-WORKORDER-001",
    "businessType": "portal_icord",
    "status": "EXECUTING",
    "progress": {
      "current": 5,
      "total": 15,
      "currentDescription": "检测登录状态，必要时输入账号密码登录",
      "steps": [
        { "index": 1, "action": "ensure_app", "description": "打开或激活 Chrome", "status": "success", "logs": [] }
      ]
    },
    "filePath": null,
    "stagedPath": null,
    "error": null,
    "recentEvents": [
      {
        "eventType": "log",
        "message": "下一步 [5/15]：检测登录状态...",
        "step": 5
      }
    ]
  }
}
```

飞书妙搭侧建议轮询 `GET /poi-api/agent/commands/{commandId}`，直到 status 进入终态（`SUCCESS` / `FAILED` / `HUMAN_REQUIRED` / `CANCELLED`）。

## 本地调试页（Postman 替代）

先分别启动 Agent 与 poi-service，再打开：

```text
http://localhost:8081/poi-api/agent-command-debug.html
```

**Agent 一条命令启动：**

```powershell
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\run.ps1
```

**poi-service 单独启动：**

```powershell
cd D:\report\poi-service
mvn spring-boot:run
```

支持：下发、查询反馈、列表、取消、删除、下发后自动轮询；可切换 Base URL 指向其他环境。

## Python Agent 直连接口（内部）

原有 `/tasks` 接口保留兼容；Agent 内部仍提供 `/commands`，执行状态写入 **report 主库 SQL Server**。

## 指令下发（飞书妙搭 → Agent）

```http
POST /commands
Content-Type: application/json
```

### 请求体

| 字段 | 必填 | 说明 |
|------|------|------|
| `commandId` | 否 | 业务侧指令 ID，不传则自动生成 |
| `businessType` | 是 | 业务类型，见下表 |
| `instruction` | 否 | 自然语言指令；部分业务有默认模板 |
| `params` | 否 | 业务参数（JSON） |
| `source` | 否 | 来源标识，默认 `feishu_miaoda` |
| `externalRef` | 否 | 飞书妙搭记录 ID，便于回查 |

### businessType 枚举

| 值 | 说明 |
|----|------|
| `portal_icord` | iPortal → iCoRD → 工单 Excel 导出 |
| `out_th_export` | Report 管理中心 → 外发泰国 → 扩展导出 xlsx |
| `wms_material_stock` | WMS(旧) server21 → 材料库存 → 导出All库存 → PMC 飞书（Ubuntu Scheme B 可跑） |
| `wms_flux_material_stock` | WMS(新) FLUX → PMC材料库存 → 全选导出 → PMC 飞书（目前依赖 windows-executor） |
| `baidu_search` | 百度搜索 Demo |
| `sap` | SAP 导出**旧占位**骨架（勿当正式业务） |
| `sap_zppr041` | ZPPR041 物料库存综合查询 Phase1（登录→打开报表）；文档 [`../AGENT_SAP_ZPPR041_STEPS.md`](../AGENT_SAP_ZPPR041_STEPS.md) |
| `custom` | 自定义自然语言（需配置 LLM） |

### 示例：iPortal 工单导出

```json
{
  "commandId": "PORTAL-WORKORDER-001",
  "businessType": "portal_icord",
  "source": "feishu_miaoda",
  "externalRef": "miaoda_record_abc123"
}
```

### 示例：外发泰国台账导出

```json
{
  "commandId": "OUTTH-EXPORT-001",
  "businessType": "out_th_export",
  "source": "feishu_miaoda",
  "externalRef": "miaoda_record_outth_001"
}
```

流程：iPortal 登录（1–6）→ 进入 iCoRD（7–9，与工单导出相同）→ 在 iCoRD 内 **物料** / **外发泰国** → 切换到 `http://10.162.122.141/outTH/` 标签页 → 文件库登录 → 侧栏 **扩展** / **导出** → **开始导出** → 暂存 xlsx → 飞书推送。

### 示例：WMS 材料库存导出（旧 / server21）

```json
{
  "commandId": "WMS-MATERIAL-STOCK-001",
  "businessType": "wms_material_stock",
  "source": "debug_console",
  "params": { "materialNo": "100-0002", "chatId": "oc_359ce8d4f71deb6b4c41f7368c3cc3f3", "botKey": "pmc" }
}
```

流程：server21 登录（厂区苏州）→ frameset 内打开材料库存查询 → 料号/fac → Total 新标签 → 导出All库存 → 暂存 → PMC 飞书。详见 [`../AGENT_WMS_MATERIAL_STOCK_STEPS.md`](../AGENT_WMS_MATERIAL_STOCK_STEPS.md)。Ubuntu 生产与外发泰国同为 Scheme B（本机无头 Playwright）。

### 示例：百度搜索

```json
{
  "businessType": "baidu_search",
  "params": { "query": "中际旭创" }
}
```

### 立即响应

```json
{
  "commandId": "PORTAL-WORKORDER-001",
  "businessType": "portal_icord",
  "status": "CREATED"
}
```

任务在后台异步执行，状态写入 report 主库（`agent_command` / `agent_command_event`）。

## 数据库准备

在 **BudgetDB**（开发）或 **ProjMTR**（生产）执行建表脚本：

```
d:\report\poi-service\sql\agent_command.sql
```

Agent 数据库连接默认从 report 读取：

- `d:\report\poi-service\src\main\resources\application-dev.yml` → `spring.datasource`
- 通过环境变量 `REPORT_ROOT`、`REPORT_PROFILE=dev|prod` 切换
- 也可用 `MSSQL_HOST` 等变量覆盖

## 查询执行反馈

```http
GET /commands/{commandId}
```

取消指令：

```http
POST /commands/{commandId}/cancel
```

### 响应示例（执行中）

```json
{
  "commandId": "PORTAL-WORKORDER-001",
  "businessType": "portal_icord",
  "instruction": "打开 https://portal.innolight.com:50001/ ...",
  "status": "EXECUTING",
  "source": "feishu_miaoda",
  "externalRef": "miaoda_record_abc123",
  "progress": {
    "current": 5,
    "total": 15,
    "currentDescription": "检测登录状态，必要时输入账号密码登录",
    "steps": [
      { "index": 1, "action": "ensure_app", "description": "打开或激活 Chrome", "status": "success", "logs": [] },
      { "index": 5, "action": "login_if_needed", "description": "检测登录状态...", "status": "running", "logs": [] }
    ]
  },
  "filePath": null,
  "stagedPath": null,
  "error": null,
  "reason": null,
  "planSummary": "iPortal 登录 → iCoRD → 工单信息（苏州）→ Excel 导出 → 暂存目录",
  "createdAt": "2026-08-20 09:00:00",
  "updatedAt": "2026-08-20 09:01:30",
  "recentEvents": [
    { "timestamp": "2026-08-20 09:01:30", "eventType": "log", "message": "下一步 [5/15]：检测登录状态...", "step": 5, "result": null }
  ]
}
```

### status 终态

| status | 含义 |
|--------|------|
| `SUCCESS` | 全部步骤完成，`stagedPath` / `filePath` 可能有导出文件 |
| `FAILED` | 失败，见 `error` |
| `HUMAN_REQUIRED` | 需人工介入（验证码等），见 `reason` |
| `CANCELLED` | 已取消 |

飞书妙搭侧建议轮询 `GET /commands/{commandId}`，直到 status 进入终态。

## 兼容接口（旧版）

仍可使用：

- `POST /tasks` — 下发任务（不落 businessType，走关键词匹配）
- `GET /tasks/{taskId}` — 查询完整 TaskRecord

## 人工介入

`status=HUMAN_REQUIRED` 时暂停。人工处理完：

```http
POST /tasks/{commandId}/resume
```

## 数据存储

- **SQL Server（默认）**：report 主库 `agent_command` / `agent_command_event`
  - 建表脚本：`d:\report\poi-service\sql\agent_command.sql`
  - 连接配置：自动读取 `application-{REPORT_PROFILE}.yml`，或 `.env` 中 `MSSQL_*` 覆盖
- **SQLite（可选）**：`DB_BACKEND=sqlite`，文件路径 `DB_PATH`
- **文件**：`data/tasks/{commandId}/` 仍保留 task.json / events.jsonl / step.log

## Ubuntu → Windows Action

```json
{
  "requestId": "REQ-001",
  "actionId": "ACTION-001",
  "action": "click",
  "x": 640,
  "y": 400
}
```

同一 `actionId` 重复请求直接返回上次结果，不再点击。
