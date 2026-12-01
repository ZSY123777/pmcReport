# 定时任务（scheduledTasks）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。页面隔离：改本页勿整段搬其它页 UI。

布局参考：`ops-workbench-ui.md`（与 Agent 页统一 token）+ skill `office-web-ui-system`（CRUD/list）。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | `scheduledTasks` |
| 路由 | `/scheduledTasks/` |
| 前端 | `budget/src/pages/scheduledTasks/` |
| 后端 | `poi-service` `/scheduled-tasks` |
| 表 | `dbo.sys_scheduled_task`（patch：`sys_scheduled_task.sql`）；运行日志 `dbo.sys_scheduled_task_run`（`sys_scheduled_task_run.sql`） |
| 一句话 | 超管管理内置定时任务：暂停/运行、立马执行、改名称/说明/调度、查运行日志/详情 |

---

## 2. 权限与登录

- 管理中心 iframe 内嵌（`embed=1`），继承门户登录态，不单独弹登录
- 接口仅超级管理员

---

## 3. 业务边界

- 目录：`ScheduledTaskDefinitions`（代码登记）
- 配置落库：`sys_scheduled_task`（名称、说明、schedule_type、cron/interval、enabled）
- poi-service 任务：由 `ScheduledTaskSchedulerService` **动态调度**（已去掉各 Job 上 `@Scheduled`）；改调度/启停**立即重调度**
- pva-service 任务：仅存元数据；启停不控制远端进程（页面有提示）
- API：
  - `GET /scheduled-tasks`
  - `PUT /scheduled-tasks/{taskId}`（taskId 需 URL encode，含 `#`）
  - `POST /scheduled-tasks/{taskId}/pause|resume`
  - `POST /scheduled-tasks/{taskId}/run-now`（立刻异步执行一次；仅 `locallySchedulable` 任务）
  - `GET /scheduled-tasks/runs?taskId=&page=&pageSize=`
  - `GET /scheduled-tasks/runs/{runId}`
- 运行日志：调度/手动执行都会落库；高频固定间隔任务的「短成功」默认不写，失败与耗时≥5s 必写；每任务保留最近 200 条。
- 内置含「RD共享目录盯盘」`RdDemandWatchJob#scanOnce`：默认 Cron `0 0 0/2 * * ?`（每双数整点）；本地 `rd-demand.watch.enabled=true`，生产 `false`。实际调用本机 `watch.ps1 -Once`。
- 内置含「端口保活巡检」`SysPortKeepaliveJob#scanOnce`：固定间隔 5 分钟（`port-keepalive.enabled` 默认开）。TCP 探测本机端口，写入系统记录中心；未监听则私信版本中控部署收件人。

---

## 4. 会话/产品硬约定

- 表格为主；行内「编辑 / 运行日志 / 立马执行 / 暂停 / 运行」；列表展示最近运行状态
- 「立马执行」：不改变启停状态，后台跑一轮；跨服务任务不显示
- 「运行日志」：抽屉列表；点行看详情（摘要 + 异常堆栈）
- 可改：任务名称、说明、调度类型、Cron/间隔、启停
- 新增内置任务：在 `ScheduledTaskDefinitions` 登记，并在 `ScheduledTaskSchedulerService#resolveRunnable` 接线

---

## 5. 相关文档

- skill：`.agents/skills/office-web-ui-system/SKILL.md`

---

## 6. 改本页检查清单

1. 是否只改本页目录与 `com.poi.schedule` / 对应 Job？
2. 权限是否仍仅超管？
3. 有无前端假数据 seed？
4. 新增任务是否同时登记 Definitions + Runnable？
5. 改后端后是否重启 poi-service？

---

## 7. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-10-15 | 可编辑：暂停/运行、名称/说明/调度；动态调度 + 落库 |
| 2026-10-15 | 内嵌管理中心：去掉本页登录表单 |
| 2026-10-15 | 首版：独立定时任务页 + 列表 API |
| 2026-10-19 | 登记 RD 共享盯盘；行内「立马执行」 |
| 2026-11-24 | 登记端口保活巡检，每 5 分钟 |
| 2026-10-19 | 运行日志表 + 列表/详情 API + 页面抽屉 |
