# Agent 调试（agentCommand）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。页面隔离：改本页勿整段搬其它页 UI。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | agentCommand |
| 路由 | /agentCommand/ |
| 前端 | budget/src/pages/agentCommand/ |
| 后端 | poi-service agent_command；desktop-agent |
| 一句话 | 桌面 Agent 指令调试 |
| UI 规范 | [ops-workbench-ui.md](./ops-workbench-ui.md)（与定时任务页统一） |

---

## 2. 权限与登录

测试页；按门户授权

---

## 3. 业务边界（待补全）

- [ ] 主流程步骤（用户怎么用）
- [ ] 关键校验 / 红规则
- [ ] 异步任务：是否 DeferredResult / Guard；**禁止前端轮询完成态**（除非本页文档明确例外）
- [ ] 列表过滤：本人 vs 管理

---

## 4. 会话/产品硬约定

> 在此追加本页会话中确认的规则（权限、空值语义、禁假数据、异步等）。有约定必须写进本节，勿只留在聊天记录。

- （暂无额外条目时保留本行，改代码前先扫一眼）

---

## 5. 相关文档

- [项目架构入门](../项目架构入门.md)
- [Desktop Agent 文档目录](../desktop-agent/README.md)
- [对接契约 BACKEND_HOOK](../desktop-agent/BACKEND_HOOK.md)
- [ops-workbench-ui](./ops-workbench-ui.md)（与定时任务页统一）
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
| 2026-10-12 | 建档（骨架）；细则随改页会话回写 |
