# 缺料管理两张表维护（BOM维护 / 光学投产汇总）开发手册

> 物料计划 · 缺料管理下的两个**独立 MPA 页面**，互不影响、也不影响主页加载。

---

## 1. 落点

| 项 | BOM维护 | 光学投产汇总 |
|----|---------|--------------|
| pageKey | pvaMpBomMaintain | pvaMpDemandSummary |
| 路由 | /pvaMpBomMaintain/ | /pvaMpDemandSummary/ |
| 前端 | budget/src/pages/pvaMpBomMaintain/ | budget/src/pages/pvaMpDemandSummary/ |
| 共享 | budget/src/pages/pvaMpShared/（mpPeriods / mpBuildWorkbook / MpUniverSheet / mpApi） | 同左 |
| 后端 | pva-service：com.pva.materialplan + MpMaintainController | 同左 |
| 建表 | pva-service/sql/MaterialPlanBomMaintain.sql（**只两张表**） | 同左 |

两个页面各自是独立 webpack 入口（`vue.config.js` 里两个 page），Univer 只在该页 chunk 内加载；
`splitChunks` 已把 `@univerjs` 固定为 `chunks: 'async'`，禁止抽进 `chunk-vendors` / `chunk-common`。

---

## 2. 表结构（仅两张表）

### 2.1 dbo.BN_BomMaintain（BOM维护）

版本号在最前，随后是图1 的 20 列：

`VersionNo` 版本号 → `ProjectGroup` 项目组 → `MaterialType` 物料类型 → `ModelName` 机种 →
`ProjectCode` 项目代码 → `ProcessOrPcba` 制程端/PCBA料号 → `PcbaEvbVer` PCBA/EVB版本 →
`TopPn` → `ParentPn` → `BomMaterialNo` BOM料号 → `VersionRev` 版本version → `OwnerName` →
`PartType` → `Description` → `QtyBom` Qty-BOM → `ScrapRate` 报废率 → `Supplier` Suppier →
`Remark` → `AltGroup` 替代组 → `Priority` 优先级 → `MaterialPhase` 材料阶段

尾部：`RowNo`、`UploadUser`（提交人）、`UploadTime`（提交时间）。

### 2.2 dbo.BN_DemandMaintain（光学投产汇总，列项存储）

固定列：`VersionNo` 版本号 / `ModelName` 机种 / `ProjectCode` 项目号 / `Pm` PM / `Mc` MC /
`Factory` 工厂 / `Pic` PIC / `MaterialType` 类型

期间列（列项存储）：`PeriodYear` 年份、`PeriodLabel` 区间、`PeriodColNo` 列序、`QtyValue` 值

尾部：`RowNo`、`UploadUser`、`UploadTime`

> **不建期间列元数据表**：表头年份/区间直接从 `BN_DemandMaintain` 按
> `GROUP BY PeriodColNo, PeriodYear, PeriodLabel` 还原。

---

## 3. 动态周区间规则

`MpPeriodGenerator`（Java）与 `mpPeriods.js`（前端）同算法：

- 每月均分 4 段：1\~7、8\~14、15\~21、22\~月末；
- 从**今天所在那一段**开始；
- 铺到**今天起第 13 个月**的最后一段；
- 文案用反引号：`11/15`11/21`；第 1 行年份、第 2 行区间、第 3 行起数据。

以 2026/11/17 执行 → 首列 `11/15`11/21`，末列（2027 年）`12/22`12/31`，共 **54 列**（已用 Java 与 Node 双向验证）。

---

## 4. 权限与提交（光学投产汇总）

- 默认只查本人（`UploadUser = 当前登录人`）；
- 切换 MC 下拉可查别人：返回 `canEdit=false`、`viewAll=true`，前端 `setEditable(false)` 锁定并隐藏提交；
- 提交时服务端二次校验：任一行 `MC` 非本人 → 抛「不是你本人的数据，不能提交」；
- 提交为**整人全量替换**，写入 `UploadUser` + `UploadTime`。

## 5. 接口

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | /mp-maintain/periods | 按服务器时间生成周区间 |
| GET | /mp-maintain/bom | 读 BOM维护 |
| POST | /mp-maintain/bom/save | 存 BOM维护（全量替换） |
| GET | /mp-maintain/demand?owner= | 读光学投产汇总（owner 为空＝本人） |
| GET | /mp-maintain/demand/mc-list | MC 下拉列表 |
| POST | /mp-maintain/demand/save | 存光学投产汇总（全量替换） |

---

## 6. 改本页检查清单

1. 周区间规则改动是否 `mpPeriods.js` 与 `MpPeriodGenerator.java` 同步？
2. 新增列是否同步 SQL 与 `BOM_COLUMNS` / `DEMAND_COLUMNS`？
3. 是否仍然只有两张表？期间表头必须从 `BN_DemandMaintain` 去重，不得新增元数据表。
4. Univer 是否仍只在本页 chunk（`@univerjs` 保持 `chunks: 'async'`）？
5. 改 Java/yml 后重启 pva-service。

---

## 7. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-11-17 | 建档：拆为两个独立页面；表名统一 BN_ 前缀；取消第三张期间表；MC 归属与只读 |