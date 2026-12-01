# 系统记录中心（sysRecords）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | `sysRecords` |
| 路由 | `/sysRecords/` |
| 前端 | `budget/src/pages/sysRecords/` |
| 后端 | `poi-service` `/sys-records/*` |
| 一句话 | 超管查看统一业务审计、异常、SQL 补丁、飞书推送，以及登录 Token |

---

## 2. 权限与登录

仅超级管理员（文件库登录 + isManager）

---

## 3. 业务边界

- Tab：业务审计 / 系统异常 / SQL补丁 / 飞书推送 / 登录 Token
- 数据表：`sys_biz_audit_log`、`sys_exception_log`、`schema_patch_log`、`feishu_push_outbox`、`file_vault_token`
- **登录 Token**：`GET /sys-records/tokens` 分页（用户名、状态），列表不返回 token 原文；`POST /sys-records/tokens/{id}/revoke` 吊销一条有效登录并清缓存，下次请求即失效。不进水位归档。概览 `tokens` 为当前有效条数（精确计数，表很小）
- 写入一律异步，失败不影响主业务
- **查询 &lt; 3 秒**：`LogQuerySupport` 语句超时 3s；列表 `OFFSET/FETCH`；有界/估算 COUNT；列表不拉 `detail_json` / `stack_trace` / `payload_text`（点「看」再取详情）；索引见 `sql/sys_log_query_perf_patch.sql`
- **插入**：业务侧异步写入，单行 INSERT + 自增主键，正常不拖慢主业务；非聚集索引会略增写成本，可接受
- **水位归档**：`log-watermark.archive-days` 默认 30；超期记录分批迁入 `*_archive`（不删）；定时每天 03:20；接口 `GET /sys-records/watermark`、`POST /sys-records/watermark/archive`
- **实时态势**：深色驾驶舱；`GET /sys-records/runtime-health` 聚合 Win Executor / Ubuntu Agent / JVM / DB 池 / HTTP RPS·P95 / 慢 SQL / 任务队列 / 飞书 24h / 端口保活；前端约 15s 轮询，端口块只读最近一次巡检；指标序列 `GET /sys-records/runtime-metrics`

---

## 4. 会话/产品硬约定

- 业务审计覆盖：门户 RBAC、机种产销、lplan 导入、物耗导入、预算分析、版本中控切换/回滚/删除
- 新增模块落库：调用 `SysBizAuditService.ok/fail`，并在本页模块筛选项登记
- **运行监控（P0/P1）**：
  - 慢 SQL：MyBatis 拦截，默认 `sys-monitor.slow-sql-ms=2000`，内存近期 + 异步表 `sys_slow_sql_log`（schema-patch：`sys_slow_sql_log`）
  - HTTP：Filter 记 RPS / P50·P95·P99 / 4xx·5xx / 慢路径 Top；不落库，采样进 `sys_runtime_metric_sample`（component=`http`）
  - DB 池：Druid `active/max/waitThread`；≥85% 或等待线程>0 告警
  - JVM：堆%、老年代、线程、GC 累计；堆/线程超阈值 `warn`
  - 任务：`work_order_batch_job` + `agent_command` pending + 慢 excel_files
  - 飞书：近 24h 成败率、重试耗尽
  - 端口：每 5 分钟看**正式机**（`10.162.122.141`），不看开发机自己的 8091/18081。办公网只通 80，所以 nginx / poi / pva 走站点反代（有 HTTP 响应即在听）。18080、18081、18082 防火墙超时不算挂掉，等正式机 `GET /poi-api/test/listen-ports`（本机连 127.0.0.1）回传。同一份结果写入本地库和正式库的 `sys_port_status` / `sys_port_probe_log`。系统记录中心态势里的「端口」列出最近巡检；本地页面读本地库，正式环境页面读正式库。未监听私信版本中控「部署私信通知」收件人；掉线当次发，持续未恢复每 30 分钟再发一次。曲线是未监听个数 `port/downCount`
  - P2（磁盘/补丁失败突增/登录失败突增）暂不做

---

## 5. 相关文档

- [系统记录盘点](./_system-recording-inventory.md)
- [SQL 自动补齐](../../poi-service/sql/README-auto-patch.md)

---

## 6. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-11-24 | 端口保活改为 5 分钟 TCP 巡检并落库；未监听私信部署通知收件人 |
| 2026-10-16 | 登录 Token 管理：列表（不回原文）与单条吊销 |
| 2026-10-15 | 运行态势 P0/P1：慢 SQL、HTTP、DB 池、JVM 阈值、任务/飞书/端口 |
| 2026-10-14 | 首版：统一记录中心 + 业务审计落库 |
