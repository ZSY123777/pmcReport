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

### 2.3 月汇总列（仅展示，不落库）

「全部」视图在固定列之后、周列之前插入一段**月汇总块**：

- 表头：单元格真实值是**每月 1 号**的日期序列号（如 `46357` = 2026/12/1），
  数字格式 `[$-409]mmm-yy` → 显示 `Dec-26`（`[$-409]` 是 en-US locale 前缀，
  否则中文 locale 会渲染成「十二月-26」）；
- 数值：该月所有可见周列的求和，**只用于展示**，不写库、不参与提交；
- 个人视图不出现该块（周区间仍从 H 列开始，全部视图从 I 列开始 → 月块之后再是周列）；
- 样式：琥珀色表头 + 淡黄底数值列，与周列区分。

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

- **两个视图**（页面右上角切换，**默认进「个人」**）：
  - `个人`（`scope=self`）：默认只返回本人数据，可编辑、提交、导入，7 个固定列**不含版本号**（周区间从 H 列起）；
    **白名单账号**（`PVA_InventoryFullSubmitUser`：admin / 赵永晓 / 孙静）不拥有业务行，
    其「个人」视图返回**全部数据**且可编辑提交（否则按 `UploadUser` 过滤会是空表）；
  - `全部`（`scope=all`）：所有 MC 的数据，**一律只读**（提交/导入按钮不出现，只留导出）；版本号在**第一列（A 列）**，周区间从 I 列起。
- **版本号由后端按「年-月-WK」自动生成**，个人视图接口不回传、表格不显示。
  同一自然周内再次提交（如导出→改→导入）自动进位到 `2026-11-WK49.2`、`.3`…，保证版本号跟着变更。
- **导出 / 导入（Excel）**：
  - 个人视图：`导出我的` 导出本人全部数据（不含版本号）；`导入 Excel` 改完直接导入并提交，成功后版本号刷新。
  - 全部视图：`导出全部` 导出所有 MC 的数据（**版本号在 A 列**），供只读分发。
  - **导出带完整样式**（`exceljs`）：两行表头（年份合并 + 固定列纵向合并、蓝底加粗）、
    全表细边框、数量千分位 `#,##0`、`0` 显示 `-`、按「机种+项目号」组末加**粗线**、
    冻结前两行 + 固定列、自动筛选、横向 A4 打印、页脚页码。
  - 导入按「年份 + 区间文案」对齐周列，**不依赖列顺序**；文件里已过期的周列会被忽略并提示。
  - **导入归属校验**：MC 人员导入含其他 MC 的行会被**整批拒绝并弹窗**，逐行报出
    `第 N 行：<MC> / <机种> / <项目号> / <类型>`；后端 `saveDemand` 同样二次校验并一次性列出所有越权行。
    全量账号（admin 等）可代提交任意 MC。
- **提交按主键覆盖**：主键 = `机种 + 项目号 + 类型`（`ModelName` + `ProjectCode` + `MaterialType`）。
  只删/写本次提交涉及的主键，**没提交（被筛选掉）的行原样保留**，不再是整人全量替换。
- **只提交筛选后的行**：页面第二行筛选条 + Univer 表头筛选都会生效，被隐藏的行不提交，提交体积更小。
- **提交时清理过期区间**：结束日 < 今天的周区间不写入，并顺手删掉该用户名下这部分旧记录。
- **分组线**：按「机种 + 项目号」分组（不依赖固定行数，3 行/4 行一组都能正确分），组间用粗线（`THICK`），
  上下两侧同时画，避免被相邻单元格的细线盖掉。
- **列宽自适应**：初始加载按「表头 + 全量数据」的最长内容计算固定列宽，筛选后不会跳动。
- 提交时服务端二次校验：普通 MC 任一行 `MC` 非本人 → 抛「不是你本人的数据，不能提交」。

## 5. 接口

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | /mp-maintain/periods | 按服务器时间生成周区间 |
| GET | /mp-maintain/bom | 读 BOM维护 |
| POST | /mp-maintain/bom/save | 存 BOM维护（全量替换） |
| GET | /mp-maintain/demand?scope= | 读光学投产汇总（scope=self 本人 / all 全部） |
| GET | /mp-maintain/demand/mc-list | MC 下拉列表 |
| POST | /mp-maintain/demand/save | 存光学投产汇总（按主键覆盖，只处理筛选后的行） |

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
| 2026-12-02 | 个人/全部双视图（全部一律只读）；版本号在「全部」视图第一列 A（个人不显示，周区间从 H 列起）；提交改为主键（机种+项目号+类型）增量覆盖、只提交筛选后行、清理过期区间；分组线按机种+项目号粗线分组；列宽自适应；个人加导出/导入、全部只能导出全部；同周再提交版本号递增 .2/.3；白名单账号个人视图返回全表；**全部视图增加月汇总列（周列求和，显示 Dec-26、真实值每月1号）** |