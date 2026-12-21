# 机种产销：空模板全链路案例（7000/8000）

自动化：`ModelProdSalesEmptyTemplateFullPipelineE2ETest`  
命令：`mvn -DskipTests=false -Dtest=ModelProdSalesEmptyTemplateFullPipelineE2ETest surefire:test`

## 覆盖步骤

| 步 | 动作 |
|----|------|
| ① | `buildEmptyMasterTemplate` 空主数据 |
| ② | 填一行项目信息 |
| ③ | 上传 PCS_DP_DETAIL |
| ④ | `buildDateTemplateFromMasterRows` → 填写模板（含 7000/8000 比例行） |
| ⑤ | 填周：销售/瓶颈/良率/周期/厂别比例 |
| ⑥ | `extractAndValidate` 上传强校验 |
| ⑦⑧ | `BundleSourceAdapter` → `IntegrateEngine` 公式版/数据版 / DP 测试 C |
| ⑨ | `RollupEngine` 两份终表叠套 |
| ⑩ | 结构/瓶颈数值/DP 落周公式形态/集团 SUM 引用 vs 手算期望 |

> POI 无法求值中文 `LET`/`_xlpm.*`（Excel 可求）。DP **数量**用手算期望 + 断言落周格为含 `ROUND`/`LET` 的公式；瓶颈为生成时写入的**数值**，可直接比对。

## 案例

| ID | 场景 | 手算要点 |
|----|------|----------|
| A | 销售 7000，光/模 100% | DP@7/22=`ROUND(1100/(0.9×0.8))=1528`；瓶颈=1100 |
| B | 销售 8000 | 六厂空表齐全；页签 1000→8000 |
| C | 跨厂 7000/8000，光 50%/50%，模仅 8000 | 7000 跨份额 0.5 → DP@7/15=764；瓶颈=550 |
| D | DP 测试 C vs 正式 | 同落 W_normal，公式形态一致 |
| E | 汇总两份 | `7000` 套数=2，两套 DP 公式落周 |
| F | 旧 14 行套 | 仍可校验+生成，并补 7000/8000 空表 |
| G | 项目瓶颈 | 厂别瓶颈数值；项目公式含 `7000` SUM |

锚点：`2026-08`；销售周 `26/9/1`；周期 4+1 → `W_normal=26/7/22`，跨厂 `W_cross=26/7/15`。
