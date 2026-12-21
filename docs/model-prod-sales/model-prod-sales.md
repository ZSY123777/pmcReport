# 机种产销 · 规则速查（Agent / Excel）

完整开发手册：**[../dev-handbooks/modelProdSales.md](../dev-handbooks/modelProdSales.md)**

全页手册索引：[../dev-handbooks/README.md](../dev-handbooks/README.md)

产销文档目录：[README.md](./README.md)

## Excel 合并例外

- 默认（其它导出）：**禁止 Merge Cells**，用重复填充 + 边框做视觉分组。
- 机种产销套内项目信息每一行都写公式或等于套首行，**不 Merge Cells**。表头同年、同周的横向标题仍合并。
- **条数**：填写项目信息有内容的行输入多少就多少套，内容相同也各自成套，不去重；生成厂别表也不按唯一键合成一块。

## 权限一句话

- `modelProdSales` = 普通（仅本人；可看终表历史）
- `modelProdSalesManager` = 管理（含普通 + 全量 + 可汇总）；超管无限制

## 生成下月一句话

异步入库；HTTP `DeferredResult` 挂到真正完成；刷新不断任务；**前端禁止轮询完成态**。

## BN-DP 一句话

周列：`瓶颈投产-物料 > 投产计划-DP` 标红；**DP 空/"-" 跳过**；DP 显式 0 与瓶颈空→0 仍比；**只比对已选月及之后周**；不中断生成。

## 标准厂别一句话

厂别以库表 `model_prod_sales_plant`（页内「产销配置」）为准，可用数字或中文名（如 `1000`、`深圳厂`）；默认种子六厂数字码（常量仅作库空兜底）。5001 透传不进分厂、不可配。旧四厂 14 行套、以及套行数对不上当前配置的个人旧月份，都不用改表再传：对不上的厂别名和 Sheet 原样保留，生成和汇总都算进集团汇总。
