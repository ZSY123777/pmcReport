# 需求计划 Plan Output / 光学→模块 — 公式规则「唯一规则源」

本文档为 **唯一规则源（Single Source of Truth for behavior specification）**：凡涉及「制程周期偏移、良率乘法、光学 Plan Output 汇总到模块 Plan Input、手填与公式来源、周列锚点」等行为描述，**前后端实现与产品验收**均以本文为准；代码中的注释若与本文冲突，**以本文为准并应修正代码注释**。

> **说明**：算法123仍分别实现在前端（Vue）与后端（Java）两处，属「双实现」；本文约束的是 **规则语义一致**，不是「只保留一份代码」。任一侧修改规则时，**必须同步修改另一侧**，并更新本文版本记录。

---

## 1. 代码落点（修改规则时必改清单）

| 角色 | 路径 | 职责 |
|------|------|------|
| 前端 | `budget/src/pages/demandPlan/views/DemandPlan.vue` | `computeDemandPlanGroupPlanOutputCells`、`applyPlanOutputFormulaForYear` / `applyDemandPlanFormulaCascade`、`syncOpticalPlanOutputToModulePlanInput`、周轴 `getDemandPlanFormulaDateLabels`、良率五键 `buildYieldMatchKey` / `YIELD_MATCH_KEY_COLS` |
| 后端 | `poi-service/src/main/java/com/poi/demandplan/DemandPlanPlanOutputFormulaRunner.java` | 与前端同序的 Plan Output 计算 + 光学→模块同步 + 模块第二轮 |
| 后端 | `poi-service/src/main/java/com/poi/service/impl/DemandPlanFormulaRecalcScope.java` | 良率五键命中分组 + 光学↔模块扩展后「哪些 8 键分组允许落库」 |
| 查询 | `GET /lplan/demand-plan/change-data/dialog/list`（`startYear`/`endYear`/可选 `keyword`、`pc`） | 一次返回 `rows` + `yieldRows` + 统计字段；与 `DemandPlanYieldService.listByYearRange` 同年份区间 |
| 五键规范 | `poi-service/src/main/java/com/poi/util/DemandPlanYieldMatchKeys.java`（及前端同名逻辑） | 项目名称、项目代码、厂区、线别、制程 的规范化与拼接 1|

---

## 2. 数据与展示约定（与页面行为对齐）

1. **变更数据弹窗 — 查询/打开/刷新/改月份（只做查询链）**  
   **单一接口** `GET /lplan/demand-plan/change-data/dialog/list`（`startYear`、`endYear` 与投产列表同口径，按年区间查库）：一次返回 **`rows`**（投产明细行，含 `yieldMatched`）与 **`yieldRows`**（同年份区间内良率表行）。前端将 `yieldRows` 写入 `yieldTableData`（供失焦/粘贴乘良率），**不**再单独请求良率列表；**不**跑 Plan Output 公式；`changeDataOriginalData` 快照 = 当前表格。  
   实现：`getDemandPlanChangeDialogData` → `parseChangeDataDialogQueryResponse` → `yieldTableData` + `fillChangeDataWithDefaultData`。

2. **变更数据弹窗 — 编辑失焦 / 粘贴（局部公式，禁止整表重算）**  
   - **不得**对 `changeDataTableData` 全表调用 `applyDemandPlanFormulaCascade`。  
   - 应从编辑行出发，用 **八键分组** 与 **光学↔模块汇聚键** 扩展出「相关行集合」`touchRows`（与 `DemandPlanFormulaRecalcScope` 语义对齐），再执行 `applyDemandPlanFormulaCascade(touchRows, getChangeDataWeekLabels())`（两轮仍仅在子集上跑，但 `syncOpticalPlanOutputToModulePlanInput` 只看见子集内光学行，故扩组必须完整）。  
   - **保存**：仍以弹窗当前展示为准提交；保存前**不**再跑级联；后端 `saveChangeData` **不**做 Plan Output 重算。

3. **投产明细 Tab 首屏**  
   - 与 `loadYearDataByRange` 一致：查询加载后**不**自动跑全表 Plan Output 公式，仅灌 `_period_cell_source`。

4. **良率增删改、改项目周期**  
   - 由后端在落库后做 **与前端同一套规则** 的重算；落库范围见第 5 节 scoped 说明。  
   - 手填格不因重算被覆盖（见第 4 节 `manual`）。

---

## 3. 周列与分组键

1. **周锚点字段名**  
   - 与 `LPlanWeekHeaderKeys.isApiWeekAnchorKey` 一致：`YYYY/M/D`，且日仅为 **1、8、15、22**。

2. **投产明细分组（八键）**  
   - `PC`、`产品组`、`PM`、`项目名称`、`项目代码`、`厂区`、`线别`、`制程`。  
   - 前端 `DemandPlanPlanOutputFormulaRunner.buildDetailGroupKey` 与后端 `DemandPlanPlanOutputFormulaRunner.buildDetailGroupKey` 语义一致。

3. **良率匹配五键**  
   - `DemandPlanYieldMatchKeys.COLS`：项目名称、项目代码、厂区、线别、制程。  
   - 变更弹窗列表接口 `yieldMatched`：**五键在良率表存在即视为匹配**（不过滤周格是否为空）。

---

## 4. Plan Output 单组计算（核心公式）

对每组内 `Item` 为 **Plan Input / Real Input / Plan Output** 的三行（允许宽松匹配 Item 文本）：

1. **制程周期**  
   - 整数周；优先取 Plan Output 行，否则 Plan Input，否则 Real Input；非法或 0 则整组不产出公式 Plan Output。

2. **产出周 `outLabel` = 周轴第 `i` 列**  
   - **投入周 `srcLabel` = 周轴第 `i + cycle` 列**（越界则该产出周无公式值）。

3. **基数**  
   - 若 Real Input 在 `srcLabel` 有非空值，则用 Real；否则用 Plan Input 在 `srcLabel` 的值。

4. **良率**  
   - **仅读取** `yieldRow[srcLabel]`（投入周列上的良率格）。**禁止**用产出周列或其它列顶替；为空则不乘良率（保持与「公式严谨」一致）。

5. **良率数值解析**  
   - 与前端 `parseYieldRate` 一致：支持百分号（如 `85%` → 0.85）；否则按数值解析。

6. **乘完结果**  
   - 四舍五入为整数（`Math.round`）。

7. **手填保护**  
   - 若该产出周 `Plan Output` 在 `_period_cell_source` 为 **`manual`** 且单元格已有非空展示值，**不覆盖**数值与来源。

8. **公式写入**  
   - 非 manual 保护下，有计算结果则写值并标 **`formula`**；否则清空并清除来源（与现有实现对齐）。

---

## 5. 光学 → 模块（第一轮全部组算完后执行）

规则与前端 `syncOpticalPlanOutputToModulePlanInput` 一致（摘要）：

1. 仅处理 **光学** 制程的 **Plan Output** 与 **模块** 制程的 **Plan Input**。  
2. **项目基键**：`PC + 产品组 + PM + 项目名称 + 项目代码`（规范化与前端一致：去空白、NBSP、前导单引号、`.0` 后缀等）。  
3. **厂区/线别映射**（光学 → 目标模块厂区/线别）：  
   - 1000 Lab → 1000 Lab；5000 Lab → 5000 Lab；1000 MFG → 5000 MFG；5000 MFG → 5000 MFG。  
4. 同一「汇聚键」上多行光学 Plan Output 的数值按周 **相加** 后写入模块 Plan Input。  
5. **模块 Plan Input** 周格：尊重已有 `manual`；无来源且有值时按「与应写入值是否一致」推断 formula/manual（与前端一致）。

**第二轮**：对 **模块** 制程分组再执行一遍第 4 节 Plan Output 计算（因模块 Plan Input 可能已被更新）。

---

## 6. 后端 scoped 落库（良率 / 改周期触发）

1. **内存**仍加载 **当年全部** `demand_plan_data` 行跑第 4～5 节（保证光学→模块看见全表）。  
2. **持久化**仅允许更新：  
   - 五键与本次变更良率行 **命中** 的 Plan Output 所在 **八键分组**；  
   - 经 `DemandPlanFormulaRecalcScope.expandPersistGroupKeys` 扩展的 **光学 / 模块** 相关分组。  
3. 仅当 `period_data` 或 `period_cell_source` 相对库内原值发生变化时 `UPDATE`。

**整年删除良率**：使用全表 `recalculatePlanOutputFormulasForYear`（无五键集合时的产品约定）。

---

## 7. 变更记录（维护时请追加一行）

| 日期 | 作者 | 摘要 |
|------|------|------|
| 2026-05-12 | — | 变更弹窗查询：`/change-data/dialog/list` 同包返回 `yieldRows`；前端取消二次拉良率 |
