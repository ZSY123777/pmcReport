/*
  Backfill PVA_ProjectBudget.ProductGroup from PVA_ProjectList (ProductGroup4),
  same rules as PvaWorkbookLogic.groupOf (成研 -> 其他, empty -> 其他).

  Match budget ProjectName to list: ProjectName, ProjectNameMerged, ProjectCode,
  ProjectNo, ProjectAlias, and /TH <-> -TH variant.
*/
SET NOCOUNT ON;

;WITH map AS (
    SELECT
        b.BudgetYear,
        b.ProjectName,
        pg = (
            SELECT TOP 1 p.ProductGroup4
            FROM dbo.PVA_ProjectList p
            WHERE LTRIM(RTRIM(p.ProjectName)) = LTRIM(RTRIM(b.ProjectName))
               OR LTRIM(RTRIM(p.ProjectNameMerged)) = LTRIM(RTRIM(b.ProjectName))
               OR LTRIM(RTRIM(p.ProjectCode)) = LTRIM(RTRIM(b.ProjectName))
               OR LTRIM(RTRIM(p.ProjectNo)) = LTRIM(RTRIM(b.ProjectName))
               OR LTRIM(RTRIM(p.ProjectAlias)) = LTRIM(RTRIM(b.ProjectName))
               OR LTRIM(RTRIM(p.ProjectNameMerged)) = LTRIM(RTRIM(REPLACE(b.ProjectName, N'/TH', N'-TH')))
               OR LTRIM(RTRIM(p.ProjectName)) = LTRIM(RTRIM(REPLACE(b.ProjectName, N'/TH', N'-TH')))
            ORDER BY
                CASE
                    WHEN LTRIM(RTRIM(p.ProjectName)) = LTRIM(RTRIM(b.ProjectName)) THEN 0
                    WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = LTRIM(RTRIM(b.ProjectName)) THEN 1
                    WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = LTRIM(RTRIM(REPLACE(b.ProjectName, N'/TH', N'-TH'))) THEN 2
                    WHEN LTRIM(RTRIM(p.ProjectName)) = LTRIM(RTRIM(REPLACE(b.ProjectName, N'/TH', N'-TH'))) THEN 3
                    ELSE 9
                END
        )
    FROM dbo.PVA_ProjectBudget b
)
UPDATE b
SET ProductGroup = CASE
        WHEN m.pg IS NULL OR LTRIM(RTRIM(m.pg)) IN (N'', N'NA', N'N/A', N'null') THEN N'其他'
        WHEN m.pg LIKE N'%成研%' THEN N'其他'
        ELSE LTRIM(RTRIM(m.pg))
    END
FROM dbo.PVA_ProjectBudget b
INNER JOIN map m
    ON m.BudgetYear = b.BudgetYear
   AND m.ProjectName = b.ProjectName;

SELECT ProductGroup, COUNT(*) AS cnt
FROM dbo.PVA_ProjectBudget
GROUP BY ProductGroup
ORDER BY ProductGroup;

SELECT COUNT(*) AS still_empty
FROM dbo.PVA_ProjectBudget
WHERE ProductGroup IS NULL OR LTRIM(RTRIM(ProductGroup)) = N'';
GO
