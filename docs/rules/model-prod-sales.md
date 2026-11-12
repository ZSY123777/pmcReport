# 机种产销 · 规则速查（Agent / Excel）

完整开发手册：**[../dev-handbooks/modelProdSales.md](../dev-handbooks/modelProdSales.md)**

全页手册索引：[../dev-handbooks/README.md](../dev-handbooks/README.md)

## Excel 合并例外

- 默认（其它导出）：**禁止 Merge Cells**，用重复填充 + 边框做视觉分组。
- **例外**：机种产销「生成填写模板」——项目信息列必须**真实纵向合并**。

## 权限一句话

- `modelProdSales` = 普通（仅本人；可看终表历史）
- `modelProdSalesManager` = 管理（含普通 + 全量 + 可汇总）；超管无限制

## 生成下月一句话

异步入库；HTTP `DeferredResult` 挂到真正完成；刷新不断任务；**前端禁止轮询完成态**。

## BN-DP 一句话

周列：`瓶颈投产-物料 > 投产计划-DP` 标红；**DP 空/"-" 跳过**；DP 显式 0 与瓶颈空→0 仍比；**只比对已选月及之后周**；不中断生成。
