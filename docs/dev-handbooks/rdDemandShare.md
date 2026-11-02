# RD需求汇总（共享目录）（rdDemandShare）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。页面隔离：改本页勿整段搬其它页 UI。  
> 与 `pvaDemandSummary`（RD SMT 模版全表替换）不是同一页。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | `rdDemandShare` |
| 路由 | `/rdDemandShare/` |
| 前端 | `budget/src/pages/rdDemandShare/` |
| 后端 | `poi-service` `/rdDemandShare` |
| 建表 | `poi-service/sql/rd_demand_share.sql`（服务首次写入也会在本地库、生产库自行补齐） |
| 监视程序 | `D:\report\.local-deploy\rd-demand-watch\`（不参与 win-run / ubuntu-run） |
| 一句话 | 共享目录 xlsx 按导入日留档，原文件入库，每个 sheet 以 JSON 展示为标签页 |

---

## 2. 权限与登录

- 菜单在管理中心「MRP数据源」，侧栏名称为「RD需求共享」，页内标题为「RD需求汇总」。
- 超级管理员可见。其他角色需在用户管理里勾选 pageKey `rdDemandShare`。
- **查询页接口**（dates/files/sheets/rows/original/watchLogs）走文件库登录。
- **本机监视写入口**（`watchLog` / `watchManifest` / `import` / `importParsed` / `retryProdCopy`）：本机回环地址，或带合法 `X-Agent-Api-Key`，可无浏览器会话调用。

---

## 3. 业务边界

- 只接受 xlsx。每个 sheet 一个标签。表头按 sheet 动态识别，解析结果存 JSON，原文件字节存表。
- 共享目录上若是亿赛通密文（文件头可见 `E-Sa`），本机监视程序用 Excel COM 在内存读成 JSON 再上传；明文 zip/xlsx 仍走后端 POI 解析。
- 导入日期 `data_date` = 解析开始日。同一文件每次变化都新增一条，不覆盖。
- 查询页按导入日看**当天新导入**的文件，不把未变化文件补进当天。
- 页面可上传、可下载原文件。
- 打不开、不是合法表格、全部 sheet 数据行合计为 0：不入库。
- **监视日志三落点**：① 本机 `logs\watch.log`；② 本地库 `rd_demand_watch_log`；③ 开启 `rd-demand.prod-copy` 时同步写入生产 `ProjMTR.rd_demand_watch_log`（失败不回滚本地）。同一时刻同一句话不重复插入。
- 查询页「监视日志」改为按钮打开弹窗，按日期/关键字/类型查看。
- 「物料需求 (RD)」表头固定第 2 行；其他 sheet 在前 12 行里选最像表头的一行。
- 月份列表头若是 Excel 日期（如 `[$-409]mmm-yy`），按月份显示（`Feb-27` = 2027年2月），禁止显示序列号 `46419`。数量列仍按数字读。已入库的连续月初序列号在查询时同样改写表头。
- 本地 `BudgetDB` 写入成功后，立刻把同一批**文件**复制到生产 `ProjMTR`。生产复制失败不回滚本地，记下失败，下次扫描再补。
- 生产 poi-service 的 `rd-demand.prod-copy.enabled` 必须为 false。

---

## 4. 会话/产品硬约定

- 共享目录只读：`\\sznas01\MFGOA\PMC\PMC（物控组&RD物料组)`（全角左括号，半角右括号，与磁盘上的文件夹名一致），只扫这一层 `*.xlsx`，跳过 `~$` 开头。不把文件写回共享目录。
- 比对口径：文件名没见过，或与该文件名最近一次入库的大小不同，才上传（比的是共享目录上的字节大小）。
- 密文文件另存到本地仍可能被再加密，因此不以另存明文文件为准，只走 Excel 内存读 JSON。
- 正式调度登记在管理中心「定时任务」：`RdDemandWatchJob#scanOnce`（双数整点 Cron）。页面可「立马执行」。
- 本机 bat 仍可常驻或 `-Once`；与定时任务同时开时，大小未变会跳过。生产 `rd-demand.watch.enabled=false`。
- 程序目录在 `.local-deploy\rd-demand-watch`，与部署脚本无联动。
- **2026-11-02**：监视日志须写本地库并同步生产；页面改为弹窗展示；本机监视写入口允许 loopback / Agent API Key，避免再出现「请先登录」导致页面无日志。

---

## 5. 相关文档

- [项目架构入门](../项目架构入门.md)

---

## 6. 改本页检查清单

1. 是否只改本页目录、`com.poi.rddemand` 与对应菜单项？
2. 是否仍按导入日留档、不覆盖历史？
3. 0 行或非法文件是否仍然不入库？
4. 本地成功后是否仍会复制生产（文件 + 监视日志），且生产进程不会反向复制？
5. 改后端后是否重启 poi-service？

---

## 7. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-11-02 | 监视写入口本机免登/API Key；日志同步生产；监视日志改为弹窗 |
| 2026-10-16 | 监视扫描日志写入本地库，页面可按日期查询 |
| 2026-10-16 | 月份表头按 Excel 日期格式显示，不再输出 46419 这类序列号 |
| 2026-10-15 | 建档：共享目录 xlsx 入库与查询页 |
