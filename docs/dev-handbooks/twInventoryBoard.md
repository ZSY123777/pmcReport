# 盘点结果（twInventoryBoard）

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。页面隔离：改本页勿整段搬其它页 UI。  
> 表格交互与 SMT 交付达成率同一套页面组件，版本按 `kind=inventory` 单独存放。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | `twInventoryBoard` |
| 路由 | `/twInventoryBoard/` |
| 前端 | `budget/src/pages/twInventoryBoard/main.js`，表格页复用 `budget/src/pages/deliveryRate/` |
| 后端 | poi-service `/deliveryRate`，`kind=inventory`，表 `delivery_rate_version` |
| 一句话 | 上传盘点结果 Excel，按版本查看、筛选、下载原文件、线上编辑后另存 |

---

## 2. 权限与登录

- 侧栏：角色拥有 `twInventoryBoard` 才显示。
- 打开页面前走文件库登录，与其它门户页相同。
- 普通 / 管理不区分；超管可进。

---

## 3. 业务边界

- 接受 .xlsx / .xlsm / .xls。只读第一张可见区域，行列、合并、样式按 Excel 原样显示。
- 上传和线上编辑都新增版本，不覆盖旧版本。版本号只在本页从 v1 递增。
- 下载只拿上传时留下的原文件。线上编辑另存的版本没有原文件。
- 没有版本时中间只放上传。

---

## 4. 会话/产品硬约定

- 页面和侧栏名称是「盘点结果」。库里旧名若仍带「待开发」或「分析看板」，侧栏显示「盘点结果」。
- 本页版本与 SMT 交付达成率、PCB 达成率、外协调料互不影响。
- 禁止前端假数据。

---

## 5. 相关文档

- [交付达成率](./deliveryRate.md)
- [外协调料](./twOutsourceCoord.md)
- [项目架构入门](../项目架构入门.md)

---

## 6. 改本页检查清单

1. 是否只改本页入口与 `kind=inventory` 相关落点？
2. 权限是否仍符合第 2 节？
3. 有无前端假数据 seed？
4. SMT 交付达成率打开、上传、切版本是否仍和原来一样？
5. 改后端后是否重启 poi-service？

---

## 7. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-12-25 | 按 SMT 交付达成率接上本页 |
| 2026-12-25 | 名称改为「盘点结果」 |
