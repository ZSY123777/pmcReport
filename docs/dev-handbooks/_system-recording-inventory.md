# 系统记录能力盘点（2026-10-14）

> 目标：多多记录、可追查。改代码时同步回写本表。

## 已有（较完整）

| 模块 | 落库 | 说明 |
|------|------|------|
| 外发泰国 | `out_th_form_op_log` 等 | 单据操作 / 状态 / 拆并 |
| 外发泰国飞书 | `feishu_push_outbox` | 群+私信推送记录（botNotify 可查） |
| 需求计划 | `demand_plan_change_data_log` | 单元格变更批次 |
| 文件库 | `file_vault_operation_log` / `file_vault_login_log` | 操作审计 + 登录 |
| Agent | `agent_command` / `agent_command_event` | 指令与事件（agent 侧写） |
| 工单批量 | `work_order_batch_job*` | 任务与明细 |
| Excel 文档 | `excel_app_document_version` | 版本归档 |
| PVA 拉数 | `PVA_AutoFetchLog` | 自动抓取历史 |
| 瓶颈上传 | `BN_UploadLog` | 上传日志 |
| **库补丁** | `schema_patch_log` | 自动执行 SQL 的成败 |
| **系统异常** | `sys_exception_log` | API 非业务异常异步落库 |
| **慢 SQL** | `sys_slow_sql_log` | ≥2s MyBatis 异步落库 + 态势 recent |
| **运行采样** | `sys_runtime_metric_sample` | JVM/探活/HTTP/慢SQL/任务/飞书 折线 |

## 已补（2026-10-14）

| 项 | 落点 |
|----|------|
| 门户 RBAC 审计 | `sys_biz_audit_log` ← `PortalAccessServiceImpl` |
| 机种产销流水 | `sys_biz_audit_log` ← 集成/上传/确认/汇总/删除 |
| lplan / 物耗 / 预算 / 版本中控 | 导入/分析/切换/回滚/删除写入 `sys_biz_audit_log` |
| 统一记录中心 | 页面 `/sysRecords/` + API `/sys-records/*` |

## 仍缺

| 优先级 | 模块 | 缺什么 |
|--------|------|--------|
| P1 | PVA 库存飞书 | 无 outbox，推送成败不可查 |
| P2 | scriptVault / 瓶颈集成 | 宏库与集成痕迹未统一进库 |

## SQL 自动补齐

见 `poi-service/sql/README-auto-patch.md`：脚本打进 jar，启动+缺表报错自动补，结果写 `schema_patch_log`。
