/*
  项目价值分析查询 SQL
  页面明细最多显示 200 行；两个汇总页显示全部；导出时去掉 TOP 200。
  除 DO工单对应项目、项目清单、PR 外，均按 VersionNo 查询。
*/

/* 1. 分析汇总 */
SELECT
    N'汇总' AS 分析项,
    (SELECT SUM(ISNULL(GroupTotalAmt, 0))
       FROM dbo.PVA_RdInventory WHERE VersionNo = @VersionNo) AS 库存总价值,
    (SELECT SUM(ISNULL(LocalCurrencyTotalAmt, 0))
       FROM dbo.PVA_Opo WHERE VersionNo = @VersionNo) AS OPO总价值,
    (SELECT SUM(ISNULL(WipTotalAmt, 0))
       FROM dbo.PVA_Wip WHERE VersionNo = @VersionNo) AS WIP总价值;

/* 2. 分类汇总 */
SELECT
    MaterialCategory AS 物料分类,
    MaterialCategoryDesc AS 物料分类描述,
    SUM(ISNULL(GroupTotalAmt, 0)) AS 库存价值,
    SUM(ISNULL(StockQty, 0)) AS 库存数量
FROM dbo.PVA_RdInventory
WHERE VersionNo = @VersionNo
GROUP BY MaterialCategory, MaterialCategoryDesc
ORDER BY MaterialCategory;

/* 3. 库存分析 */
WITH base AS
(
    SELECT COALESCE(pl.Mc, N'NA') AS MC,
           i.MaterialCategory AS 物料分类,
           i.StorageLocation AS 库位,
           CASE WHEN pr.ProjectName IS NULL THEN N'无法消耗'
                WHEN ISNULL(i.QtyOver541Days, 0) > 0 THEN N'缓慢消耗'
                ELSE N'正常消耗' END AS 消耗状态,
           i.StockQty, i.GroupTotalAmt, i.Qty0To30Days,
           i.Qty31To60Days, i.QtyOver541Days
    FROM dbo.PVA_RdInventory AS i
    OUTER APPLY (SELECT TOP 1 ProjectName FROM dbo.PVA_Pr
                 WHERE MaterialNo = i.MaterialNo AND ProjectName IS NOT NULL
                 ORDER BY OrderTime DESC) AS pr
    OUTER APPLY (SELECT TOP 1 Mc FROM dbo.PVA_ProjectList
                 WHERE ProjectCode = pr.ProjectName OR ProjectName = pr.ProjectName) AS pl
    WHERE i.VersionNo = @VersionNo
)
SELECT CASE WHEN GROUPING(MC) = 1 THEN N'全部' ELSE MC END AS MC,
       CASE WHEN GROUPING(物料分类) = 1 THEN N'汇总' ELSE 物料分类 END AS 物料分类,
       CASE WHEN GROUPING(消耗状态) = 1 THEN N'汇总' ELSE 消耗状态 END AS 消耗状态,
       CASE WHEN GROUPING(MC) = 1 THEN N'总计'
            WHEN GROUPING(物料分类) = 1 THEN N'MC汇总'
            WHEN GROUPING(消耗状态) = 1 THEN N'分类汇总'
            ELSE N'明细' END AS 汇总层级,
       SUM(ISNULL(StockQty, 0)) AS 库存数量,
       SUM(ISNULL(GroupTotalAmt, 0)) AS 库存价值,
       SUM(ISNULL(Qty0To30Days, 0)) AS [0_30天],
       SUM(ISNULL(Qty31To60Days, 0)) AS [31_60天],
       SUM(ISNULL(QtyOver541Days, 0)) AS [541天以上]
FROM base
GROUP BY ROLLUP(MC, 物料分类, 消耗状态)
ORDER BY MC, 物料分类, 消耗状态;

/* 4. OPO 分析 */
SELECT
    COALESCE(pl.Mc, N'NA') AS MC,
    o.CompanyCode AS 公司代码,
    o.[Year] AS 年,
    o.[Month] AS 月,
    o.Currency AS 货币,
    SUM(ISNULL(o.LocalCurrencyTotalAmt, 0)) AS 本位币总额,
    SUM(ISNULL(o.UsdTotalAmt, 0)) AS USD总额,
    SUM(ISNULL(o.OpenQty, 0)) AS 未清数量
FROM dbo.PVA_Opo AS o
OUTER APPLY (SELECT TOP 1 ProjectName FROM dbo.PVA_Pr
             WHERE MaterialNo = o.MaterialNo AND ProjectName IS NOT NULL
             ORDER BY OrderTime DESC) AS pr
OUTER APPLY (SELECT TOP 1 Mc FROM dbo.PVA_ProjectList
             WHERE ProjectCode = pr.ProjectName OR ProjectName = pr.ProjectName) AS pl
WHERE o.VersionNo = @VersionNo
GROUP BY pl.Mc, o.CompanyCode, o.[Year], o.[Month], o.Currency
ORDER BY pl.Mc, o.[Year], o.[Month];

/* 5. WIP 分析
   源表：WIP导出_*.xlsx / Sheet「工单WIP信息汇总」
   项目代码 = 项目号，按项目清单 ProjectNo / ProjectCode / ProjectAlias 关联。 */
SELECT
    COALESCE(pl.Mc, N'NA') AS MC,
    COALESCE(pl.ProjectNo, w.ProjectCode) AS 项目号,
    w.ProjectCode AS 项目代码,
    w.ProjectName AS 项目名称,
    SUM(ISNULL(w.WipQty, 0)) AS WIP数量,
    SUM(ISNULL(w.WipTotalAmt, 0)) AS WIP价值
FROM dbo.PVA_Wip AS w
OUTER APPLY (
    SELECT TOP 1 ProjectNo, Mc, Pdm2
    FROM dbo.PVA_ProjectList
    WHERE LTRIM(RTRIM(ProjectNo)) = LTRIM(RTRIM(w.ProjectCode))
       OR LTRIM(RTRIM(ProjectCode)) = LTRIM(RTRIM(w.ProjectCode))
       OR LTRIM(RTRIM(ProjectAlias)) = LTRIM(RTRIM(w.ProjectCode))
       OR (NULLIF(LTRIM(RTRIM(w.ProjectName)), N'') IS NOT NULL
           AND LTRIM(RTRIM(ProjectName)) = LTRIM(RTRIM(w.ProjectName)))
    ORDER BY CASE
        WHEN LTRIM(RTRIM(ProjectNo)) = LTRIM(RTRIM(w.ProjectCode)) THEN 0
        WHEN LTRIM(RTRIM(ProjectCode)) = LTRIM(RTRIM(w.ProjectCode)) THEN 1
        WHEN LTRIM(RTRIM(ProjectAlias)) = LTRIM(RTRIM(w.ProjectCode)) THEN 2
        ELSE 3 END
) AS pl
WHERE w.VersionNo = @VersionNo
GROUP BY pl.Mc, pl.ProjectNo, w.ProjectCode, w.ProjectName
ORDER BY pl.Mc, COALESCE(pl.ProjectNo, w.ProjectCode);

/* 6. SAP库存值明细
   项目匹配：当前库内已有批次没有保存 Excel 的辅助列，因此先按 PR 料号匹配；
   无匹配时由服务调用 MTRDB_V2 的料号-项目关系作为最后一级。 */
SELECT
    COALESCE(pr.ProjectName, N'NA') AS 项目,
    i.*
FROM dbo.PVA_RdInventory AS i
OUTER APPLY
(
    SELECT TOP 1 ProjectName
    FROM dbo.PVA_Pr
    WHERE MaterialNo = i.MaterialNo
      AND ProjectName IS NOT NULL
      AND LTRIM(RTRIM(ProjectName)) <> N''
    ORDER BY OrderTime DESC
) AS pr
WHERE i.VersionNo = @VersionNo;

/* 7. OPO明细
   A列周别由上传日期计算；B列按原规则识别 PIC；项目先按 PR 料号匹配。 */
SELECT
    CONCAT(DATEPART(ISO_WEEK, CAST(o.UploadTime AS date)), N'W') AS 周别,
    CASE WHEN COALESCE(pr.ProjectName, N'NA') = N'400G OFC-EMLITFLN/Sipho'
         THEN N'PIC' ELSE N'原材料' END AS 物料分类,
    COALESCE(pl.ProjectNo, N'NA') AS 项目组,
    COALESCE(pl.Pdm2, N'NA') AS PDM,
    COALESCE(pr.ProjectName, N'NA') AS 项目,
    o.CompanyCode AS 工厂,
    o.*
FROM dbo.PVA_Opo AS o
OUTER APPLY
(
    SELECT TOP 1 ProjectName
    FROM dbo.PVA_Pr
    WHERE MaterialNo = o.MaterialNo
      AND ProjectName IS NOT NULL
      AND LTRIM(RTRIM(ProjectName)) <> N''
    ORDER BY OrderTime DESC
) AS pr
OUTER APPLY
(
    SELECT TOP 1 ProjectNo, Pdm2
    FROM dbo.PVA_ProjectList
    WHERE ProjectCode = pr.ProjectName OR ProjectName = pr.ProjectName
) AS pl
WHERE o.VersionNo = @VersionNo;

/* 8. WIP明细
   源表：WIP导出_20260731151402.xlsx Sheet「工单WIP信息汇总」
   项目代码 = 项目号；按项目清单 ProjectNo 优先匹配。 */
SELECT
    CONCAT(DATEPART(ISO_WEEK, CAST(w.UploadTime AS date)), N'W') AS 周别,
    COALESCE(pl.ProjectNo, w.ProjectCode, N'NA') AS 项目号,
    COALESCE(pl.ProductGroup4, N'NA') AS 产品组,
    COALESCE(pl.Pdm2, N'NA') AS PDM,
    CASE WHEN NULLIF(LTRIM(RTRIM(w.ProjectName)), N'') IS NULL
         THEN N'' ELSE N'正常WIP' END AS 工单归类,
    w.*
FROM dbo.PVA_Wip AS w
OUTER APPLY (
    SELECT TOP 1 ProjectNo, ProductGroup4, Pdm2
    FROM dbo.PVA_ProjectList
    WHERE LTRIM(RTRIM(ProjectNo)) = LTRIM(RTRIM(w.ProjectCode))
       OR LTRIM(RTRIM(ProjectCode)) = LTRIM(RTRIM(w.ProjectCode))
       OR LTRIM(RTRIM(ProjectAlias)) = LTRIM(RTRIM(w.ProjectCode))
       OR (NULLIF(LTRIM(RTRIM(w.ProjectName)), N'') IS NOT NULL
           AND LTRIM(RTRIM(ProjectName)) = LTRIM(RTRIM(w.ProjectName)))
    ORDER BY CASE
        WHEN LTRIM(RTRIM(ProjectNo)) = LTRIM(RTRIM(w.ProjectCode)) THEN 0
        WHEN LTRIM(RTRIM(ProjectCode)) = LTRIM(RTRIM(w.ProjectCode)) THEN 1
        WHEN LTRIM(RTRIM(ProjectAlias)) = LTRIM(RTRIM(w.ProjectCode)) THEN 2
        ELSE 3 END
) AS pl
WHERE w.VersionNo = @VersionNo;

/* 9. DO工单明细
   Excel A列：=VLOOKUP(K2,DO工单对应项目!A:C,3,0)
   SQL 使用 OUTER APPLY + TOP 1 模拟 VLOOKUP 首个匹配结果。 */
SELECT p.ProjectName AS 项目, d.*
FROM dbo.PVA_DoWip AS d
OUTER APPLY
(
    SELECT TOP 1 ProjectName
    FROM dbo.PVA_DoWipProject
    WHERE MaterialGroup1 = d.MaterialGroup1
) AS p
WHERE d.VersionNo = @VersionNo;

/* 10. DO工单对应项目 */
SELECT * FROM dbo.PVA_DoWipProject
ORDER BY MaterialGroup1;

/* 11. 项目清单 */
SELECT * FROM dbo.PVA_ProjectList
ORDER BY ProjectCode;

/* 12. PR（按要求不使用 VersionNo 筛选；导入服务保留最近三个月） */
SELECT * FROM dbo.PVA_Pr
ORDER BY OrderTime DESC, MaterialNo ASC;
