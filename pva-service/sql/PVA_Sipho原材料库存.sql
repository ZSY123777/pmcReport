/*
  8x200G OSFP224 2xDR4 Gen2,Sipho 全部原材料
  行数=项目数：按工厂、库位一对一（110-0771）
  行数>项目数：同库位多笔按工厂轮询，第二笔给下一个项目；单库位给项目号最小的（140-1473）
*/

USE ProjMTR;
GO

DECLARE @VersionNo   CHAR(6)       = N'202608';
DECLARE @ProjectName NVARCHAR(200) = N'8x200G OSFP224 2xDR4 Gen2,Sipho';

;WITH
pl AS (
    SELECT LTRIM(RTRIM(ProjectName)) AS ProjectName,
           LTRIM(RTRIM(ProjectNo))   AS ProjectNo
    FROM dbo.PVA_ProjectList
),
mapped AS (
    SELECT DISTINCT
        REPLACE(REPLACE(LTRIM(RTRIM(mp.MaterialNo)), N' ', N''), NCHAR(160), N'') AS MaterialNo,
        COALESCE(pl.ProjectNo, LTRIM(RTRIM(mp.ProjectNo)))   AS ProjectNo,
        COALESCE(pl.ProjectName, LTRIM(RTRIM(mp.ProjectNo))) AS ProjectName
    FROM dbo.PVA_MaterialProject AS mp
    LEFT JOIN pl ON pl.ProjectNo = LTRIM(RTRIM(mp.ProjectNo))
                 OR pl.ProjectName = LTRIM(RTRIM(mp.ProjectNo))
    WHERE (mp.MatchType LIKE N'%库存%' OR mp.MatchType IS NULL)
),
proj AS (
    SELECT MaterialNo, ProjectNo, ProjectName,
           ROW_NUMBER() OVER (PARTITION BY MaterialNo ORDER BY ProjectNo, ProjectName) AS rn,
           COUNT(*)     OVER (PARTITION BY MaterialNo) AS cnt
    FROM (SELECT DISTINCT MaterialNo, ProjectNo, ProjectName FROM mapped) AS x
),
inv AS (
    SELECT
        REPLACE(REPLACE(LTRIM(RTRIM(i.MaterialNo)), N' ', N''), NCHAR(160), N'') AS MaterialNo,
        i.MaterialDesc,
        i.Plant,
        i.StorageLocation,
        ISNULL(i.StockQty, 0) AS StockQty,
        ISNULL(i.GroupTotalAmt, 0) AS Amt,
        LEFT(SUBSTRING(i.MaterialField, NULLIF(PATINDEX(N'%[0-9]%', i.MaterialField), 0), 20), 3) AS FieldCode,
        i.MaterialCategoryDesc,
        ROW_NUMBER() OVER (
            PARTITION BY REPLACE(REPLACE(LTRIM(RTRIM(i.MaterialNo)), N' ', N''), NCHAR(160), N'')
            ORDER BY LEFT(REPLACE(ISNULL(i.Plant, N''), N'.', N''), 4),
                     i.StorageLocation,
                     ISNULL(i.GroupTotalAmt, 0) DESC
        ) AS line_rn,
        COUNT(*) OVER (
            PARTITION BY REPLACE(REPLACE(LTRIM(RTRIM(i.MaterialNo)), N' ', N''), NCHAR(160), N'')
        ) AS line_cnt,
        ROW_NUMBER() OVER (
            PARTITION BY REPLACE(REPLACE(LTRIM(RTRIM(i.MaterialNo)), N' ', N''), NCHAR(160), N''),
                         i.StorageLocation
            ORDER BY LEFT(REPLACE(ISNULL(i.Plant, N''), N'.', N''), 4),
                     ISNULL(i.GroupTotalAmt, 0)
        ) AS wh_rn,
        COUNT(*) OVER (
            PARTITION BY REPLACE(REPLACE(LTRIM(RTRIM(i.MaterialNo)), N' ', N''), NCHAR(160), N''),
                         i.StorageLocation
        ) AS wh_cnt
    FROM dbo.PVA_RdInventory AS i
    WHERE i.VersionNo = @VersionNo
)
SELECT
    i.MaterialNo      AS 物料号,
    i.MaterialDesc    AS 物料描述,
    i.Plant           AS 工厂,
    i.StorageLocation AS 库位,
    i.StockQty        AS 数量,
    CASE WHEN p.cnt <= 1 OR i.line_cnt < p.cnt THEN i.Amt / p.cnt ELSE i.Amt END AS 价值,
    p.ProjectNo       AS 项目号,
    p.ProjectName     AS 项目清单
FROM inv AS i
INNER JOIN proj AS p
        ON p.MaterialNo = i.MaterialNo
       AND (
            p.cnt <= 1
            OR i.line_cnt < p.cnt
            OR (i.line_cnt = p.cnt AND p.rn = ((i.line_rn - 1) % p.cnt) + 1)
            OR (i.line_cnt > p.cnt AND i.wh_cnt > 1 AND p.rn = ((i.wh_rn - 1) % p.cnt) + 1)
            OR (i.line_cnt > p.cnt AND i.wh_cnt = 1 AND p.rn = 1)
       )
WHERE ISNULL(i.FieldCode, N'') NOT IN (
        N'500', N'501', N'503', N'506', N'562', N'563',
        N'260', N'262', N'263', N'264'
      )
  AND NOT (
        (i.FieldCode = N'280'
         OR i.MaterialNo LIKE N'280-%')
        AND (
            ISNULL(i.MaterialCategoryDesc, N'') LIKE N'%半成品%'
            OR (ISNULL(i.MaterialCategoryDesc, N'') LIKE N'%成品%'
                AND ISNULL(i.MaterialCategoryDesc, N'') NOT LIKE N'%半%')
        )
      )
  AND p.ProjectName = @ProjectName
ORDER BY i.MaterialNo, i.Plant, i.StorageLocation;
