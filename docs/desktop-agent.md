# desktop-agent 与 poi-service 同仓说明

## 项目位置

```text
D:\report\
├── poi-service\                    ← Java 后端（8081）
├── budget\                         ← 前端
└── desktop-agent\                  ← Python Agent（唯一位置）
    ├── run.ps1 / stop.ps1
    ├── windows-executor\           ← 18080
    └── ubuntu-agent\               ← 18081
```

Agent 代码**只在** `D:\report\desktop-agent`，不再使用其他目录。

## 职责划分

| 组件 | 路径 | 端口 | 作用 |
|------|------|------|------|
| poi-service | `report\poi-service` | 8081 | 对外 API、调试页、查库 |
| ubuntu-agent | `report\desktop-agent\ubuntu-agent` | 18081 | 规划、OCR、写 agent_command 表 |
| windows-executor | `report\desktop-agent\windows-executor` | 18080 | 截图、键鼠、浏览器 |

## 启动命令

**Agent（一条命令）：**

```powershell
powershell -ExecutionPolicy Bypass -File D:\report\desktop-agent\run.ps1
```

**poi-service（单独一条）：**

```powershell
cd D:\report\poi-service
mvn spring-boot:run
```

## 数据库

- 建表：`poi-service/sql/agent_command.sql`（BudgetDB / ProjMTR）
- Agent 与 poi-service **共用同一套库**

## 对外接口

- 飞书 / 调试页：`POST/GET /poi-api/agent/commands`
- budget 前端调试页：`http://localhost:8091/agentCommand/index.html`（`npm run dev:agentCommand`）
- Agent 内部：`POST/GET http://127.0.0.1:18081/commands`
