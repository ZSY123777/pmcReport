/*
  库存一对一分配对账（与 PvaWorkbookLogic.allocateInventoryShares 一致）

  规则：
    1. 料号只认 PVA_MaterialProject 且 MatchType 含「库存」
    2. 先分国内 / 泰国（项目号 L 开头、名称含 -TH / 泰国 = 泰国）
    3. 项目按项目号排序；库存行按 工厂 → 库位 → 价值从大到小
    4. 第 i 行给第 i 个项目，多出来的行轮询，不重复加
    5. 行数 < 项目数时，该行金额在组内项目间平分
    6. 原材料：MaterialField 前三位不是成品 500/501/503/506/562/563、半成品 260/262/263/264；
       280 字段或 280- 料号依 MaterialCategoryDesc 判定（与 PvaStockKind 一致）

  110-0771 / 202608 应对上原表：
    1000 / 9036 / 366997 → 8x200G OSFP224 2xDR4 Gen2,Sipho
    5000 / 9030 / 29993  → 8x200G OSFP224 DR8 TRO
*/

USE ProjMTR;
GO

DECLARE @VersionNo   CHAR(6)       = N'202608';
DECLARE @MaterialNo  NVARCHAR(50)  = N'110-0771';   -- 空=全部料号
DECLARE @ProjectName NVARCHAR(200) = NULL;          -- 空=全部分配结果

;WITH
pl AS (
    SELECT
        LTRIM(RTRIM(ProjectName)) AS ProjectName,
        LTRIM(RTRIM(ProjectNo))   AS ProjectNo,
        LTRIM(RTRIM(ISNULL(ProjectCode, N''))) AS ProjectCode,
        LTRIM(RTRIM(ISNULL(ProjectAlias, N''))) AS ProjectAlias,
        CASE
            WHEN UPPER(LTRIM(RTRIM(ProjectName))) LIKE N'%-TH%'
              OR LTRIM(RTRIM(ProjectName)) LIKE N'%泰国%'
              OR LEFT(LTRIM(RTRIM(ProjectNo)), 1) IN (N'L', N'l')
            THEN N'TH' ELSE N'CN'
        END AS Region
    FROM dbo.PVA_ProjectList
),
mp AS (
    SELECT DISTINCT
        REPLACE(REPLACE(LTRIM(RTRIM(mp.MaterialNo)), N' ', N''), NCHAR(160), N'') AS MaterialNo,
        LTRIM(RTRIM(mp.ProjectNo)) AS MappedKey
    FROM dbo.PVA_MaterialProject AS mp
    WHERE NULLIF(LTRIM(RTRIM(mp.MaterialNo)), N'') IS NOT NULL
      AND NULLIF(LTRIM(RTRIM(mp.ProjectNo)), N'') IS NOT NULL
      AND (mp.MatchType LIKE N'%库存%' OR mp.MatchType IS NULL)
),
mapped AS (
    SELECT
        mp.MaterialNo,
        COALESCE(p.ProjectNo, mp.MappedKey)   AS ProjectNo,
        COALESCE(p.ProjectName, mp.MappedKey) AS ProjectName,
        COALESCE(p.Region, N'CN')             AS Region
    FROM mp
    OUTER APPLY (
        SELECT TOP 1 pl.ProjectNo, pl.ProjectName, pl.Region
        FROM pl
        WHERE pl.ProjectNo = mp.MappedKey
           OR pl.ProjectName = mp.MappedKey
           OR pl.ProjectCode = mp.MappedKey
           OR (pl.ProjectAlias <> N'' AND pl.ProjectAlias = mp.MappedKey)
        ORDER BY CASE
            WHEN pl.ProjectNo = mp.MappedKey THEN 0
            WHEN pl.ProjectName = mp.MappedKey THEN 1
            ELSE 2 END
    ) AS p
),
inv0 AS (
    SELECT
        i.Plant,
        LEFT(REPLACE(ISNULL(i.Plant, N''), N'.', N''), 4) AS PlantCode,
        i.StorageLocation,
        REPLACE(REPLACE(LTRIM(RTRIM(i.MaterialNo)), N' ', N''), NCHAR(160), N'') AS MaterialNo,
        i.MaterialDesc,
        i.MaterialField,
        i.MaterialCategoryDesc,
        LEFT(SUBSTRING(i.MaterialField, NULLIF(PATINDEX(N'%[0-9]%', i.MaterialField), 0), 20), 3) AS FieldCode,
        ISNULL(i.StockQty, 0)      AS StockQty,
        ISNULL(i.GroupTotalAmt, 0) AS Amt,
        i.Amt31To60Days,
        i.AmtWithin180Days,
        i.Amt181To360Days,
        i.AmtOver541Days,
        CASE WHEN LEFT(REPLACE(ISNULL(i.Plant, N''), N'.', N''), 4) = N'5000'
             THEN N'TH' ELSE N'CN' END AS PlantRegion
    FROM dbo.PVA_RdInventory AS i
    WHERE i.VersionNo = @VersionNo
      AND (@MaterialNo IS NULL OR @MaterialNo = N''
           OR REPLACE(REPLACE(LTRIM(RTRIM(i.MaterialNo)), N' ', N''), NCHAR(160), N'') = @MaterialNo)
),
inv AS (
    SELECT
        i.*,
        CASE
            WHEN i.FieldCode IN (N'500', N'501', N'503', N'506', N'562', N'563') THEN N'成品'
            WHEN i.FieldCode IN (N'260', N'262', N'263', N'264') THEN N'半成品'
            WHEN i.FieldCode IN (N'203', N'280', N'564')
                 OR i.MaterialNo LIKE N'203-%'
                 OR i.MaterialNo LIKE N'280-%'
                 OR i.MaterialNo LIKE N'564-%' THEN
                CASE
                    WHEN ISNULL(i.MaterialCategoryDesc, N'') LIKE N'%半成品%' THEN N'半成品'
                    WHEN ISNULL(i.MaterialCategoryDesc, N'') LIKE N'%成品%'
                         AND ISNULL(i.MaterialCategoryDesc, N'') NOT LIKE N'%半%' THEN N'成品'
                    ELSE N'原材料'
                END
            ELSE N'原材料'
        END AS 物料分类
    FROM inv0 AS i
),
partProj AS (
    SELECT
        MaterialNo,
        ProjectNo,
        ProjectName,
        Region,
        ROW_NUMBER() OVER (PARTITION BY MaterialNo, Region ORDER BY ProjectNo, ProjectName) AS ProjRn,
        COUNT(*) OVER (PARTITION BY MaterialNo, Region) AS ProjCntRegion,
        COUNT(*) OVER (PARTITION BY MaterialNo) AS ProjCntAll
    FROM (
        SELECT DISTINCT MaterialNo, ProjectNo, ProjectName, Region
        FROM mapped
    ) AS x
),
partStat AS (
    SELECT
        i.MaterialNo,
        COUNT(*) AS LineCnt,
        SUM(CASE WHEN i.PlantRegion = N'CN' THEN 1 ELSE 0 END) AS ChinaLineCnt,
        SUM(CASE WHEN i.PlantRegion = N'TH' THEN 1 ELSE 0 END) AS ThaiLineCnt,
        ISNULL(MAX(CASE WHEN p.Region = N'CN' THEN p.ProjCntRegion END), 0) AS ChinaProjCnt,
        ISNULL(MAX(CASE WHEN p.Region = N'TH' THEN p.ProjCntRegion END), 0) AS ThaiProjCnt,
        ISNULL(MAX(p.ProjCntAll), 0) AS ProjCntAll
    FROM inv AS i
    LEFT JOIN partProj AS p ON p.MaterialNo = i.MaterialNo
    GROUP BY i.MaterialNo
),
mode AS (
    SELECT
        s.*,
        CASE
            WHEN s.ProjCntAll = 0 THEN N'NA'
            WHEN s.LineCnt < s.ProjCntAll THEN N'ALL'
            WHEN s.ThaiProjCnt = 0 THEN N'CN'
            WHEN s.ChinaProjCnt = 0 THEN N'TH'
            ELSE N'SPLIT'
        END AS AssignMode
    FROM partStat AS s
),
/* SPLIT 时若一侧有项目没库存、另一侧行数多于项目，挪排序最后一行过去 */
invRegion AS (
    SELECT
        i.*,
        m.AssignMode,
        CASE
            WHEN m.AssignMode IN (N'ALL', N'NA', N'CN', N'TH') THEN m.AssignMode
            WHEN m.AssignMode = N'SPLIT'
             AND m.ThaiProjCnt > 0 AND m.ThaiLineCnt = 0
             AND m.ChinaLineCnt > m.ChinaProjCnt
             AND i.PlantRegion = N'CN'
             AND ROW_NUMBER() OVER (
                    PARTITION BY i.MaterialNo, i.PlantRegion
                    ORDER BY i.PlantCode, i.StorageLocation, i.Amt DESC
                 ) = m.ChinaLineCnt
            THEN N'TH'
            WHEN m.AssignMode = N'SPLIT'
             AND m.ChinaProjCnt > 0 AND m.ChinaLineCnt = 0
             AND m.ThaiLineCnt > m.ThaiProjCnt
             AND i.PlantRegion = N'TH'
             AND ROW_NUMBER() OVER (
                    PARTITION BY i.MaterialNo, i.PlantRegion
                    ORDER BY i.PlantCode, i.StorageLocation, i.Amt DESC
                 ) = m.ThaiLineCnt
            THEN N'CN'
            ELSE i.PlantRegion
        END AS AssignGroup
    FROM inv AS i
    INNER JOIN mode AS m ON m.MaterialNo = i.MaterialNo
),
lineRn AS (
    SELECT
        r.*,
        ROW_NUMBER() OVER (
            PARTITION BY r.MaterialNo, r.AssignGroup
            ORDER BY r.PlantCode, r.StorageLocation, r.Amt DESC
        ) AS LineRn,
        COUNT(*) OVER (PARTITION BY r.MaterialNo, r.AssignGroup) AS LineCntGroup
    FROM invRegion AS r
),
projRn AS (
    SELECT
        p.*,
        CASE
            WHEN m.AssignMode = N'ALL' THEN N'ALL'
            WHEN m.AssignMode = N'NA' THEN N'NA'
            ELSE p.Region
        END AS AssignGroup
    FROM partProj AS p
    INNER JOIN mode AS m ON m.MaterialNo = p.MaterialNo
),
projGrp AS (
    SELECT
        *,
        ROW_NUMBER() OVER (PARTITION BY MaterialNo, AssignGroup ORDER BY ProjectNo, ProjectName) AS ProjRn,
        COUNT(*) OVER (PARTITION BY MaterialNo, AssignGroup) AS ProjCntGroup
    FROM projRn
),
alloc AS (
    SELECT
        l.MaterialNo,
        l.MaterialDesc,
        l.物料分类,
        l.Plant,
        l.StorageLocation,
        l.StockQty,
        l.Amt,
        l.AssignMode,
        l.AssignGroup,
        l.LineRn,
        CASE
            WHEN ISNULL(g.ProjCntGroup, 1) <= 1 OR l.LineCntGroup < ISNULL(g.ProjCntGroup, 1)
            THEN l.Amt / NULLIF(ISNULL(g.ProjCntGroup, 1), 0)
            ELSE l.Amt
        END AS 分配价值,
        CASE
            WHEN ISNULL(g.ProjCntGroup, 1) <= 1 OR l.LineCntGroup < ISNULL(g.ProjCntGroup, 1)
            THEN g.ProjectNo
            ELSE x.ProjectNo
        END AS 项目号,
        CASE
            WHEN ISNULL(g.ProjCntGroup, 1) <= 1 OR l.LineCntGroup < ISNULL(g.ProjCntGroup, 1)
            THEN g.ProjectName
            ELSE x.ProjectName
        END AS 项目清单
    FROM lineRn AS l
    LEFT JOIN projGrp AS g
           ON g.MaterialNo = l.MaterialNo
          AND g.AssignGroup = l.AssignGroup
          AND (
                ISNULL(g.ProjCntGroup, 1) <= 1
                OR l.LineCntGroup < ISNULL(g.ProjCntGroup, 1)
                OR g.ProjRn = ((l.LineRn - 1) % NULLIF(g.ProjCntGroup, 0)) + 1
              )
    OUTER APPLY (
        SELECT TOP 1 p2.ProjectNo, p2.ProjectName
        FROM projGrp AS p2
        WHERE p2.MaterialNo = l.MaterialNo
          AND p2.AssignGroup = l.AssignGroup
          AND p2.ProjRn = ((l.LineRn - 1) % NULLIF(p2.ProjCntGroup, 0)) + 1
    ) AS x
)
SELECT
    MaterialNo      AS 物料号,
    物料分类,
    Plant           AS 工厂,
    StorageLocation AS 库位,
    StockQty        AS 库存数量,
    Amt             AS 行价值,
    分配价值,
    项目号,
    项目清单,
    AssignMode      AS 分配模式
FROM alloc
WHERE (@ProjectName IS NULL OR @ProjectName = N''
       OR 项目清单 = @ProjectName OR 项目号 = @ProjectName)
ORDER BY MaterialNo, 项目号, Plant, StorageLocation;

/* 按项目汇总（看某个项目拿到多少） */
-- SELECT 项目号, 项目清单, 物料分类, SUM(分配价值) AS 分配价值, COUNT(*) AS 行数
-- FROM alloc
-- WHERE (@ProjectName IS NULL OR 项目清单 = @ProjectName OR 项目号 = @ProjectName)
-- GROUP BY 项目号, 项目清单, 物料分类
-- ORDER BY 项目号;
GO
