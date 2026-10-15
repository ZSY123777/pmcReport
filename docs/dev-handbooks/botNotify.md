# 机器人配置（botNotify）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。页面隔离：改本页勿整段搬其它页 UI。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | botNotify |
| 路由 | /botNotify/ |
| 前端 | budget/src/pages/botNotify/ |
| 后端 | poi-service feishu/notify |
| 一句话 | 飞书等机器人推送配置 |

---

## 2. 权限与登录

仅超管菜单

---

## 3. 业务边界（待补全）

- [ ] 主流程步骤（用户怎么用）
- [ ] 关键校验 / 红规则
- [ ] 异步任务：是否 DeferredResult / Guard；**禁止前端轮询完成态**（除非本页文档明确例外）
- [ ] 列表过滤：本人 vs 管理

---

## 4. 会话/产品硬约定

> 在此追加本页会话中确认的规则（权限、空值语义、禁假数据、异步等）。有约定必须写进本节，勿只留在聊天记录。

- **推送记录**：外发泰国群通知（`group_text` / `image`）与私信（`dm` / `dm_image`）一律先入 `feishu_push_outbox`；发送结果写 `result_detail`、收件人写 `recipients`。页面「推送记录」Tab 调 `GET /feishu/pmc-notify/outbox` 分页查询。群/私信测试发送也直写一条记录。
- 库表补丁：`poi-service/sql/feishu_push_outbox_result_patch.sql`（`result_detail`、`recipients` 列）；已纳入 **schema-patch 自动执行**（见 `poi-service/sql/README-auto-patch.md`），部署后不必再手工先跑 SQL。
- 系统级记录盘点：`docs/dev-handbooks/_system-recording-inventory.md`

---

## 5. 相关文档

- [项目架构入门](../项目架构入门.md)
- 页内操作说明 / 泳道图（若有）

---

## 6. 改本页检查清单

1. 是否只改本页目录与对应后端包？
2. 权限是否仍符合上表？
3. 有无引入前端假数据 seed？
4. 长任务是否刷新不断、受理≠完成？
5. 改 Java/yml 后是否重启对应后端（poi / pva）？

---

## 7. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-10-14 | 推送记录：Outbox 落库字段 + 查询 API + botNotify「推送记录」Tab |
| 2026-10-12 | 建档（骨架）；细则随改页会话回写 |
