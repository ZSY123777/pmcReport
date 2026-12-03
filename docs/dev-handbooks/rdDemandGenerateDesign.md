# RD需求汇总 自动生成（光学投产汇总提交触发）—— 逻辑梳理与实施方案

> 目标：在「光学投产汇总」点「提交保存」时，除了写 `BN_DemandMaintain`，再同步算出一张 **RD需求汇总**（= 手工 Excel `RD物料总需求--2026.xlsx` 的 Sheet）。
> 先理清口径，再定 **Java 还是存储过程**，最后列出还需要你补充维护的输入表。

参考文件：`D:\h\RD物料总需求--2026(2).xlsx`（12791 行 × 172 列，过大，只取前几组行核对口径）。
工程里已有一份**同口径的 Java 实现**：`poi-service/src/main/java/com/poi/service/impl/LPlanBomServiceImpl.java#computeMonthlyFields`。

---

## 1. 链路：三段关联

```
光学投产汇总 BN_DemandMaintain            (机种 + 项目号 + 类型) × 54 周量
        │  ① 机种(+项目号) 关联
        ▼
BOM维护 BN_BomMaintain                    一行 = 一个 BOM 料号（Qty-BOM / 报废率 / 替代组 / 制程端 …）
        │  ② 项目号 关联项目价值分析「项目清单」
        ▼
项目清单 PVA_ProjectList                  项目号 ProjectNo → 项目名称 ProjectName（取第一条）
        │  ③ 按公式把周量摊到每个 BOM 料号
        ▼
RD需求汇总（派生结果）
```

关键点：**RD需求汇总的每一行 = BOM维护的一行**，只是把「Qty-BOM × 投产周量（或 PCBA 周量）」算成 54 个周列。
所以行数 = BOM 维护里能关联到投产汇总的料号数，不是投产汇总的行数。

---

## 2. 列清单（对照运行期实测表头）

表头 3 行：第 1 行分配类型（`光学投产-DP` / `瓶颈分配-物料`），第 2 行字段名，第 3 行起数据。

| # | 列 | 来源 | 说明 |
|---|----|------|------|
| A | 辅助列-公式 | **不要** | 你说没用，直接删除 |
| B | 项目清单名称 | `PVA_ProjectList.ProjectName` | 按项目号匹配，**同项目号取第一条** |
| C | 项目组 | BOM维护 `ProjectGroup` | |
| D | 物料类型 | BOM维护 `MaterialType` | `PCBA` / `EVB` / `原材料` |
| E | 机种 | BOM维护 `ModelName` | |
| F | 项目代码 | BOM维护 `ProjectCode` | |
| G | 制程端/PCBA料号 | BOM维护 `ProcessOrPcba` | |
| H | PCBA/EVB版本 | BOM维护 `PcbaEvbVer` | |
| I | BOM料号 | BOM维护 `BomMaterialNo` | |
| J | 版本version | BOM维护 `VersionRev` | |
| K | Part Type | BOM维护 `PartType` | |
| L | 描述 Description | BOM维护 `Description` | |
| M | Qty-BOM | BOM维护 `QtyBom` | |
| N | 报废率 | BOM维护 `ScrapRate` | Excel 里是文本，如 `3%` / `0.03` |
| O | Suppier | BOM维护 `Supplier` | |
| P | Remark | BOM维护 `Remark` | |
| Q | 替代组 AlternateGroup | BOM维护 `AltGroup` | |
| R | 优先级 Priority | BOM维护 `Priority` | |
| S | 材料阶段 Material Phase | BOM维护 `MaterialPhase` | |
| T | 大替代组优先级 | BOM维护（**缺**） | 见 §5 |
| U | 大替代组 | BOM维护（**缺**） | 见 §5 |
| V | 需求用量 | BOM维护 `QtyBom`（同 M） | 原表「需求用量」= 用量 |
| W… | 周列 × 54 | **公式算出** | `光学投产-DP` 块 + `瓶颈分配-物料` 块 |

> 注意：原表里「光学投产-DP」「瓶颈分配-物料」是**两块各 54 列并列**，
> 不是同一块的两种口径。`光学投产-DP` 用投产汇总匹配；
> `瓶颈分配-物料` 是瓶颈分配后的量（当前工程没有这张表，见 §5）。

---

## 3. 行级公式（你给的那条）

```excel
AA5 = LET(
  isPCBAorEVB, OR($E5="PCBA", $E5="EVB"),
  isRaw,       $E5="原材料",
  isCOC,       $H5="COC",
  pcbaResult,  IF(isPCBAorEVB, VLOOKUP($B5 & "光学投产-DP", PCBA投产汇总!$C:$DX, AA$2, 0), 0),
  rawResult,   IF(isRaw,       VLOOKUP($F5 & "光学投产-DP", 光学投产汇总!$A:$DW, AA$3, 0), 0),
  IFS(
    isPCBAorEVB,       pcbaResult * $Z5,
    AND(isRaw, isCOC), rawResult / 0.9 * $Z5 * (1 + $R5),
    isRaw,             rawResult * $Z5 * (1 + $R5),
    TRUE, 0
  )
)
```

拆成三支业务口径：

| 分支 | 条件 | 公式 | 取数列 |
|------|------|------|--------|
| 1 | 物料类型 = `PCBA` 或 `EVB` | `PCBA周量 × 需求用量` | **PCBA投产汇总** |
| 2 | `原材料` 且 PCBA/EVB版本 = `COC` | `光学周量 ÷ 0.9 × 需求用量 × (1 + 报废率)` | **光学投产汇总** |
| 3 | `原材料`（其他） | `光学周量 × 需求用量 × (1 + 报废率)` | **光学投产汇总** |
| 4 | 其他 | 0 | — |

列对应：

- `$E5` 物料类型 → `BN_BomMaintain.MaterialType`
- `$H5` PCBA/EVB版本 → `BN_BomMaintain.PcbaEvbVer`（判 `COC`）
- `$Z5` 需求用量 → `BN_BomMaintain.QtyBom`
- `$R5` 报废率 → `BN_BomMaintain.ScrapRate`（文本 `3%` 需转 `0.03`）
- `$B5` 项目清单名称 → `PVA_ProjectList.ProjectName`
- `$F5` 机种 → `BN_BomMaintain.ModelName`
- `pcbaResult` key = `项目清单名称 & "光学投产-DP"`
- `rawResult` key = `机种 & "光学投产-DP"`

⚠️ 两个 VLOOKUP 的 **key 不一样**：PCBA 用「项目清单名称」，原材料用「机种」。
现成的 `LPlanBomServiceImpl` 用的是 `K + L + I`（制程端&版本&机种）与 `I`（机种），
和 Excel 的 `B` / `F` 不完全一致 —— 落地必须按 Excel 的 key，不能照抄。

---

## 4. Java 还是存储过程？

**结论：Java，在 `saveDemand` 同一个事务里做。不要写存储过程。**

1. 同口径逻辑已在 Java 跑通（`LPlanBomServiceImpl#computeMonthlyFields`，含 `1/0.9`、`(1+报废率)`、PCBA/原材料分支），抽公共类复用即可，不必 T-SQL 重写再维护两份。
2. 触发点是「点提交保存」= `MpMaintainService.saveDemand`，本来就是 `@Transactional` 的 Java 方法；同事务里 `DELETE + INSERT` 派生表天然原子，不需要额外事务或 SQL Agent。
3. 「项目清单名称取第一条」去重、报废率文本解析（`3%`→`0.03`）、`1/0.9` 的 10 位小数舍入，Java 更稳且可单测。
4. 存储过程写死公式后，口径一改就要改库对象；Java 有现成测试目录 `pva-service/src/test/java/com/pva/`。

**唯一例外**：若数据量极大（BOM 几千行 × 54 列 = 十几万单元格），
纯写库那一步可换 `SqlBulkCopy`/表值参数，但公式仍留在 Java。

---

## 5. 还需要补充维护的（当前缺的输入）

| 缺的东西 | 用途 | 现状 | 建议 |
|---------|------|------|------|
| **PCBA投产汇总** | 分支 1：`PCBA/EVB` 的周量 | 代码里**没有**这张表（`grep` 零命中）；lplan 里叫 `lplan_pcba`（项目+PCBA料号+版本）配 `lplan_basic_data` 的 48 周 | 新增 `BN_PcbaDemandMaintain`，或复用 lplan 的 `lplan_pcba` |
| **瓶颈分配-物料** | 右半块 54 列 | 瓶颈导出里是**生成结果**（`BN_DemandSummary` 的「瓶颈分配-物料」组），不是维护输入 | 先确认这块要不要；要就从瓶颈结果回读 |
| **大替代组 / 大替代组优先级** | 列 T、U | `BN_BomMaintain` **没有**这两个字段（只有 `AltGroup`） | BOM维护加两列，或确认可由 `AltGroup` 派生 |
| **机种信息表「是否量产」** | 原表「新旧料」列（你说可不要） | 不存在 | 不要就跳过 |
| **报废率格式** | `(1+报废率)` | `ScrapRate` 是 `NVARCHAR(500)`，可能 `3%`/`0.03`/空 | 需你确认口径；我按 `3%`→`0.03`、纯数字原样解析，两种都兼容 |
| **项目清单名称取首条** | 列 B | `PVA_ProjectList.ProjectNo` 不唯一 | 已按「第一条」；排序依据要定（建议 `UploadTime, Id` 取最早），是否按 `ListInOut`/`Status` 过滤也请定 |
| **项目号口径** | 关联键 | 投产汇总 `ProjectCode`、BOM维护 `ProjectCode`、项目清单 `ProjectNo` | 三者是否同一套编码？原表 `500375` vs `504-2699` 看似不同层级 |

---

## 6. 落地步骤（确认后执行）

1. 抽公共类 `pva-service/.../materialplan/RdDemandCalculator.java`：输入 BOM 行 + 光学/PCBA 周量 Map，输出行级 54 列（三支公式 + `1/0.9` + 报废率）。
2. `MpMaintainService.saveDemand` 末尾（同事务）调用，`DELETE ... WHERE UploadUser=?` 后批量写派生表。
3. 新增 `pva-service/sql/RdDemandCalc.sql`（去掉辅助列 A，固定列 B~V + 动态周列，列项存储同 `BN_DemandMaintain`）。
4. `pvaDemandSummary` 页加「按投产+BOM 重新生成」入口，或改为读派生表导出。
5. 单测：三支分支各一例 + `COC` 的 `/0.9` + 报废率 `3%` 解析 + 项目清单取首条。

---

## 7. 口径确认（2026-12-02 已答复）

### 7.1 PCBA 的判定 → 不用 PCBA投产汇总

物料类型 `PCBA` / `EVB` 的行，周量直接取**光学投产汇总（BN_DemandMaintain）**，
判定按 BOM 里的料号：**制程端/PCBA料号以 `504-` 开头，或本身就是 `PCBA`**。

所以公式变成：

| 分支 | 条件 | 周量来源 |
|------|------|---------|
| 1 | `MaterialType = PCBA/EVB`（料号 `504-` 开头或 `PCBA`） | **光学投产汇总**（按 `ProcessOrPcba` 匹配，机种/项目号对齐） |
| 2 | `MaterialType = 原材料` 且 `PcbaEvbVer = COC` | 光学投产汇总（按机种）÷ 0.9 |
| 3 | `MaterialType = 原材料` 其他 | 光学投产汇总（按机种） |

→ **不需要 PCBA投产汇总这张表**，`504-` 开头的行改用 `ProcessOrPcba` 作为匹配键即可。

### 7.2 「两块日期列」的意思是并列

`RD需求汇总` 右侧是**两块各 N 列**并列，不是一块：

```
W … (N列) 光学投产-DP      ← 光学的周量摊到每个 BOM 料号
   … (N列) 瓶颈分配-物料    ← 瓶颈分配后的周量摊到每个 BOM 料号
```

两块用同一套行列公式，只是取数列换成「光学投产汇总」或「瓶颈分配」。
`瓶颈分配-物料` 的数据来自瓶颈导出的分配结果（`BN_DemandSummary` 的对应组），
属于**生成结果回读**，不是用户维护的输入。

### 7.3 项目代码 ≠ PCBA料号，是不同维度

- `500375` 是**项目代码**（`ProjectCode` / 项目清单的 `ProjectNo`）
- `504-2699` 是**PCBA 料号**（`ProcessOrPcba` / BOM 的 `MaterialNo`）

两者不在同一列、不是一个维度，关联时：
- **项目代码** 关联项目清单，拿「项目清单名称」
- **PCBA料号** 关联光学投产汇总的 `ProcessOrPcba`（`504-` 开头即视为 PCBA）

→ 参考瓶颈明细的关联方式，但**不改瓶颈明细任何代码**。

---

## 7.4 大替代组（实时计算，不落表）

> 2026-12-02 改版：原来是「维护表 + 手工重算」，现改为**后台实时计算、无单独表**。

| 项 | 内容 |
|----|------|
| 建表 | **不需要**（表只作为历史遗留，代码已不读写） |
| 后端 | `com.pva.materialplan.AltGroupLargeService#computeRows` |
| 接口 | `GET /mp-alt-group-large/load`（只读） |
| 前端 | `budget/src/pages/pvaMpAltGroupLarge/`（只读，带筛选，`groupBy: ['altGroupLarge']` 组末粗线） |
| 单测 | `AltGroupLargeServiceTest`（5 项）+ `MpDemandWorkbookBuilderTest`（3 项），共 8 项全过 |

### 大替代组 = 替代组的连通分量

把 BOM 里的「替代组」当无向图的边，用**并查集**求连通分量：

```
A 与 B 互为替代组  → 边 A-B
B 与 C 互为替代组  → 边 B-C
⇒ A、B、C 传递连通，同属一个大替代组 q1
```

实现：`AltGroupLargeService.UnionFind`（路径压缩）。
同一替代组里的料号两两 union，最后按 `find()` 的 root 归组，编号 `q1`、`q2`… 按首次出现顺序。

### 大替代组优先级 = 组内按库存堆龄排

同一个大替代组内，**库存压得越久优先级越高（先出老料）**：

| 顺序 | 比较的库存档（`PVA_RdInventory`） |
|------|--------------------------------|
| 1 | `Qty361To540Days + QtyOver541Days`（**>365 天**，最多的排 1） |
| 2 | `Qty181To360Days` |
| 3 | `Qty91To180Days` |
| 4 | `Qty61To90Days` |
| 5 | `Qty31To60Days` |
| 6 | `Qty0To30Days`（新料，最后） |

逐档降序比较，前面相等才比下一档 → 优先级 `1`、`2`、`3`…（每组各自从 1 开始）。

### 采购建议

| 条件 | 建议 |
|------|------|
| 组内优先级 1 且 `>365天` 有库存 | `先消耗旧库存，不下单` |
| 无任何库存 | `建议下单` |
| 有库存但不满足上两条 | 空（够用，不必下单） |

---

## 8. BOM维护 按机种增量更新

> 2026-12-02 改版：原来是「按提交人整人全量替换」，现改为**按机种全量覆盖**。

### 为什么改

用户会经常把某个机种里的某个料号**换掉 / 新增 / 删掉**，
而页面可能只筛选了部分机种就提交。整人全量替换会把没提交的机种也一起删掉。

### 现在的规则

| 情况 | 处理 |
|------|------|
| 本次提交里出现的机种 | 先 `DELETE ... WHERE UploadUser=? AND ModelName=?` 删掉该机种旧行，再写入新行 |
| 料号被**替换** | 旧料号行随「按机种删除」一起没了，新料号行写入 → 正确 |
| 料号被**删除** | 提交里没有它，旧行被删 → 正确 |
| 料号**新增** | 提交里有它，直接写入 → 正确 |
| **没提交的机种** | 一行不动（`UploadUser + ModelName` 两个条件，别人/别的机种都不受影响） |
| 机种为空的行 | 只替换**本人**的「空机种」行（无法定位到具体机种，退化为本人范围） |

### 返回字段

`saveBom` 现在多返回几个字段，方便前端提示：

| 字段 | 含义 |
|------|------|
| `saved` | 写入行数 |
| `models` | 本次涉及的机种数 |
| `deleted` | 被删掉的旧行数 |
| `mode` | 固定 `byModel` |

### 测试

- `MpDemandWorkbookBuilderTest`（3 项）验证多 Sheet 导出；
- 按机种更新的行为由 SQL 条件保证（`UploadUser + ModelName`），
  替换/删除/新增三种场景都只需「删该机种 + 写新行」即可正确。

---

## 9. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-12-02 | 建档：链路、列清单、三支公式口径、Java vs 存储过程结论、缺失输入清单 |
| 2026-12-02 | 口径确认（PCBA 按 504-/PCBA 判定、两块日期列并列、项目代码≠PCBA料号） |
| 2026-12-02 | 大替代组改版：并查集求互替组 + 库存堆龄排优先级，**不再需要单独的表** |
| 2026-12-02 | BOM维护改为**按机种增量更新**（替换/删除/新增都正确，不动未提交的机种） |
| 2026-12-02 | 整包多 Sheet 导出（9 张，跳过 Sheet1/2/3） |

---

## 10. 整包导出（多 Sheet）

**入口**：光学投产汇总页顶部「整包导出（多 Sheet）」按钮 → `GET /mp-maintain/demand/export-full?scope=self|all`

输出 = 一个 xlsx，按参考文件 `RD物料总需求--2026.xlsx` 的 Sheet 顺序铺 **9 张主要 Sheet**
（跳过 `Sheet1/Sheet2/Sheet3` 三张手工临时页）。

| # | Sheet | 数据来源 | 状态 |
|---|-------|---------|------|
| 1 | 光学投产汇总 | `BN_DemandMaintain`（页面同款：第 1 行年份 / 第 2 行周区间 / 第 3 行起数据） | ✅ 直出 |
| 2 | PCBA投产汇总 | `BN_BomMaintain` 里 类型=PCBA/EVB 或 制程端 `504-`/`PCBA` | ✅ 派生 |
| 3 | 库存 | **项目价值分析 · SAP库存值明细（`PVA_RdInventory`）最新版本** | ✅ 直出（临时取数） |
| 4 | PIC需求 | — | ⚠️ 占位（需 PIC 用量/料号主数据） |
| 5 | 透视数据-DP2 | — | ⚠️ 占位（Excel 透视表，不还原） |
| 6 | 透视数据-DP1 | — | ⚠️ 占位（Excel 透视表，不还原） |
| 7 | BOM清单&需求-DP | `BN_BomMaintain` + 实时大替代组 | ✅ 派生 |
| 8 | 大替代组 | 实时计算（并查集 + 库存堆龄） | ✅ 直出 |
| 9 | 大制程 | `BN_BomMaintain` 制程端去重 | ✅ 派生 |

**占位 Sheet 的呈现**：第 1 行黄底写「【待接入】…需要什么数据」，第 2 行才是表头，
用户一眼看出这页还没接数据，不会误以为导出失败。

### 10.1 新增文件

| 文件 | 作用 |
|------|------|
| `MpDemandExportSheets.java` | Sheet 名常量、导出顺序、各 Sheet 固定列表头 |
| `MpDemandWorkbookBuilder.java` | SXSSF 工作簿构建（两行表头 + 单表头 + 统一样式） |
| `MpDemandFullExportService.java` | 各 Sheet 数据组装（含 `isPcbaOrEvb` 判定） |
| `MpDemandWorkbookBuilderTest.java` | 3 项单测：Sheet 齐全/顺序、两行表头与数值、占位提示行 |

### 10.2 库存 Sheet 取数口径（临时方案）

> 需求方确认：**暂时先取项目价值分析里的库存表**（`PVA_RdInventory`），
> 等 SAP 库存清单正式接入再换。

| 项 | 内容 |
|----|------|
| 表 | `dbo.PVA_RdInventory`（SAP库存值明细） |
| 版本 | `WHERE VersionNo = (SELECT MAX(VersionNo) ...)` 只取最新，避免多月叠加 |
| 失败兜底 | 若 `VersionNo` 过滤报错（表结构差异），退化为全表查询 |
| 无表时 | 返回空行（表头照出，不报错） |

**导出的列**：

| 列 | 字段 |
|----|------|
| 料号 / 物料描述 | `MaterialNo` / `MaterialDesc` |
| 工厂 / 库位 | `Plant` / `StorageLocation` |
| 库存数量 | `StockQty` |
| 0~30 / 31~60 / 61~90 / 91~180 / 181~360 / 361~540 / 541天以上 | 对应 `Qty*Days` 字段 |
| **>365天合计** | `Qty361To540Days + QtyOver541Days`（导出时算） |
| 项目号 / 项目 / 消耗规则 | `ProjectNo` / `ProjectName` / `ConsumeRule` |

> 注意：`VersionNo` 不是 `Version` —— 这个字段名之前写错过，已修正。

### 10.3 后续可补的 3 张 Sheet

- **PIC需求**：需 PIC 用量 + PIC 料号主数据
- **透视数据-DP1/DP2**：本质是 Excel 透视表，程序侧只能用「明细 + 汇总行」近似，需先确认要不要做
