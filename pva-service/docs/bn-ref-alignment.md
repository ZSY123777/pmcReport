# 瓶颈参考文件对齐说明

## 上传 SOP（业务）

1. **备注**：分机种 Sheet 上的备注/下单备注，请按**投产计划「SHEET 名称」列（C 列）**与导出后的**页签名称**对应填写后再上传；页签名须与 C 列一致，否则 `BN_SheetExtra` 无法回写。
2. **投产计划周期第 1 行**：各周/月列上方第 1 行须与 **RD需求汇总页**上传数据的分组一致，填写 **`瓶颈分配-物料`** 或 **`光学投产-DP`**（`PeriodRow1Caption`）；分机种机型行周量从库表取值。
3. **命名**：门户页「RD需求汇总」= 单独上传入口；瓶颈全量导出 Excel 内 Sheet 仍名 **「需求汇总」**（`BnOutLayout.DEMAND_DETAIL_SHEET`），勿改。

参考样例（仓库内）：

- `docs/samples/bn-export-ref-prodplan.xlsx` ← 瓶颈明细导出(1).xlsx
- `docs/samples/bn-summary-ref-tail.xlsm` ← 瓶颈明细汇总_6.16_15点(1)(2).xlsm

## 投产计划 Sheet（已对齐代码）

| 行/列 | 参考模板 | PVA |
|--------|-----------|-----|
| 第 4 行表头 | A 项目辅助、B 备注、C SHEET 名称、D 工厂、E 机种、F 制程端、G+ 周期 | `BnSheetHeaders.PROD_PLAN_FIXED` + 周期列 |
| 第 1 行 | 瓶颈分配-物料 / 光学投产-DP | `PeriodRow1Caption`；分机种需求按此匹配RD需求汇总 PeriodGroup |
| 第 2/3 行 | F 列 PCBA/光学，周期列序号/ID | `PeriodRow2Caption` / `PeriodRow3Caption` |
| 第 5 行起 A 列 | 每组前两行 `=E{row}&"光学投产-DP"` / 瓶颈分配-物料 | 库内只存后缀；第 3 行起制程行 A 列空 |
| 分机种 Sheet 名 | C 列 | `BN_ProdPlan.SheetTitle` → 导出瓶颈 |

旧四列模板（工厂 B 列起）导入仍兼容。

## 分机种其他机种 / 到料 / 缺口周列（666 / 100-0021）

| 行 | 参考 xlsm | PVA |
|----|-----------|-----|
| 机型 | 制程组头周列 × 用量 × (1+超领)（投产计划，非 RD 表） | `BnFormulaBuilder.mainWeekQty` |
| 其他机种 | `SUMIFS(RD总需求!周列, …)`（RD 已含用量，**不再乘用量**） | `BnFormulaBuilder.rdOtherWeekForMaterial` |
| 到料计划 | 单料号 `INDEX+MATCH($I4)`；大替代组 **各替代料到料相加** | `arrivalWeekForModelBlock` / 汇总 `arrivalWeekSumForMembers` |
| 投产缺口 | `SUM($O4:$O8)-SUM($S4:周5)+SUM($S6:周6)` | `gapProdCumulative` |
| 订单缺口 | `SUM($O4:$P8)-SUM($S4:周5)+SUM($G4:$G8)+SUM($S6:周6)` | `gapOrdCumulative` |

## 分机种投产/订单缺口（与 xlsm 8DR8…655）

- 投产缺口：`SUM($O套首:$O套末)-SUM($S机型:$周其他)+SUM($S到料:$周到料)`，库存仅 **RD库存-1000（O 列）**。
- 订单缺口：`SUM($O套首:$P套末)-SUM($S机型:$周其他)+SUM($G套首:$G套末)`（O+P 未清 + G 列 OPR）。
- 代码：`BnFormulaBuilder.gapProdCumulative` / `gapOrdCumulative`。

## 分机种尾部（与 xlsm）

公式**只在 pva-service** 拼写：`BnTailHeaders` + `BnTailFormulaBuilder`（对照 `docs/samples/bn-summary-ref-tail.xlsm` 第 48 列起）。

缺料天数 / L/T / 补单核算 / 补单数量为 **单格数组公式**（`BnWorksheetFormulaInjector` `t="array"`）；最小包装量 `INDEX/MATCH` 物料主数据 `MAT_MIN_PACK`。

对齐 **666 / 100-0021**（机型行 4、订单缺口行 8）：

- 缺料天数：`MIN(IF(S8:AT8<0,$S$1:$AT$1,MAX($S$1:$AT$1,0)))-M4`
- 最小包装量：`INDEX/MATCH` 物料主数据
- 项目/总需求 L/T：`SUMPRODUCT((天数行<=L/T)*周量行)`（总需求含其他机种行）
- 项目/总需求补单核算：`SUM(P:O 块)-对应 L/T 需求`（**不含 OPR**）
- 补单数量：`_xlfn.IFS(...)`；齐套：`SUM(O 块)/用量`；L/T 列：`matLt` 公式

## Excel「循环引用」排查

含义：某格公式直接或间接又算回自己（A→B→A），Excel 会弹窗且部分结果不准。

**在本导出里常见来源**

1. **RD总需求**：「六个月总需求 / 总需求」列若 `SUM` 扫到了 U/V 公式列本身（列号错位时）。代码已对周列起点 clamp 到第 23 列起。
2. **瓶颈汇总·总缺口（分配前）**：周列加项只加「分配后总需求行 + 到料行」两行，不用跨多行矩形 `SUM`（避免误含中间汇总行）。
3. **RD需求汇总**：月列求和用逐列 `SUM(A1,C1,…)`，不用 `SUM(A:Z)` 扫过汇总列（见 `DemandSummarySum`）。
4. **手工改公式 / 旧模板残留**：导入备注或复制公式到导出文件也可能形成环。

**怎么定位**

- Excel：**公式 → 错误检查 → 循环引用**，或看状态栏提示的单元格（如 `'瓶颈汇总'!$T$45`）。
- 把 **工作表名 + 单元格** 发开发，可对应该格公式是否导出逻辑问题。

**临时打开文件**：可启用「文件 → 选项 → 公式 → 启用迭代计算」（仅便于查看，不建议当正式算法）。

## 瓶颈汇总替代料库存

大替代组：`BnSummaryExporter.placeAltGroupPns` 按替代料行写各自 STK/PRPO/PO。

## RD 列

线边精确 `RD`；RD 库存按 1000/2000/5000 厂；RD OPR / 未清不含 MFG、RD-成都 等。

## 瓶颈汇总 / 分机种 · RD 与RD需求汇总周量

仅对**来自 RD 总需求、RD需求汇总**的周量：上传值已含用量 → **只乘 (1+报废/超领)**，不再乘「用量」列（见 `BnSummaryFormulaBuilder`、`BnSummaryPeriodDemand`）。

- **瓶颈汇总**：机种行周列直读RD需求汇总；总需求 `SUMPRODUCT(周列×(1+超领))`。
- **分机种**：**其他机种**行直读 RD（`rdOtherWeek`）；**机型**行仍为组头×用量（投产计划）。
- 投产计划驱动的机型行、库存/缺口累加等其余公式不变（`BnMaterialDemandQty.fromPlanWeek`）。
