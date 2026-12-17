# Desktop Agent 文档

本目录集中存放桌面自动化 Agent（`desktop-agent`）相关说明、对接契约、业务步骤与泳道图。

代码仍在仓库根目录：`desktop-agent/`（`run.ps1` 一条命令启动）。  
页面开发手册按约定仍在：[`../dev-handbooks/agentCommand.md`](../dev-handbooks/agentCommand.md)（索引见 [`../dev-handbooks/README.md`](../dev-handbooks/README.md)）。

## 索引

### 总览与同仓

| 文档 | 说明 |
|------|------|
| [desktop-agent.md](./desktop-agent.md) | 与 poi-service 同仓位置、端口、启动 |
| [AGENT_INTRO.md](./AGENT_INTRO.md) | 框架与业务目标总览 |
| [AGENT_FRAMEWORK_SIMPLE.md](./AGENT_FRAMEWORK_SIMPLE.md) | 框架简版说明 |
| [PHASES.md](./PHASES.md) | MVP 分阶段进度 |

### 对接与部署

| 文档 | 说明 |
|------|------|
| [BACKEND_HOOK.md](./BACKEND_HOOK.md) | poi-service / businessType 对接契约 |
| [RPA-LINUX-DEPLOY.md](./RPA-LINUX-DEPLOY.md) | 外发泰国 / FLUX 在 Ubuntu 上的执行方案 |

### 业务步骤

| 文档 | 说明 |
|------|------|
| [AGENT_PORTAL_ICORD_STEPS.md](./AGENT_PORTAL_ICORD_STEPS.md) | iCoRD 门户工单导出步骤 |
| [AGENT_SAP_ZPPR041_STEPS.md](./AGENT_SAP_ZPPR041_STEPS.md) | SAP ZPPR041 物料库存综合查询 |
| [AGENT_WMS_MATERIAL_STOCK_STEPS.md](./AGENT_WMS_MATERIAL_STOCK_STEPS.md) | 旧 WMS 材料库存导出（对比用） |

### WMS FLUX 文档

| 文档 | 说明 |
|------|------|
| [REQ-WMS-FLUX-DOC.md](./REQ-WMS-FLUX-DOC.md) | 新 WMS（FLUX）材料库存导出文档需求 |
| [wms-flux-swim-mindmap.html](./wms-flux-swim-mindmap.html) | FLUX 导出竖向泳道图 |
| [wms-flux-doc-assets/](./wms-flux-doc-assets/) | FLUX 文档截图资源 |
| [sap_zppr041/](./sap_zppr041/) | SAP ZPPR041 步骤截图 |

### 相关（仍留原位）

| 文档 | 说明 |
|------|------|
| [agentCommand 开发手册](../dev-handbooks/agentCommand.md) | Agent 调试页 MPA 手册 |
| [ops-workbench-ui.md](../dev-handbooks/ops-workbench-ui.md) | 执行/查询工作台 UI 规范 |
| [业务逻辑说明 · Agent 节](../业务逻辑说明.md) | 业务侧一句话说明 |
| [飞书功能实现计划](../飞书功能实现计划.md) | Agent 导出完成/失败推送 |
