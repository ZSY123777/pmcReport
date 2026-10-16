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
| 表 | `dbo.sys_scheduled_task`（patch：`sys_scheduled_task.sql`） |
| 一句话 | 超管管理内置定时任务：暂停/运行、改名称/说明/调度 |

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

---

## 4. 会话/产品硬约定

- 表格为主；行内「编辑 / 暂停 / 运行」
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
