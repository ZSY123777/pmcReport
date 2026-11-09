/*==============================================================================
  PVA_QuarterlyReportSummary_BuildFromPva
  从「项目价值分析」同源表按六页 PPT 逻辑写入 dbo.PVA_QuarterlyReportSummary。

  单位：万元（ValueAmt / ValueText 均为整数万元；源表金额先按元 SUM 再 /10000）。

  写行约定（与手工 INSERT 一致，经 #Out 批量落库）：
    VersionNo = @VersionNo
    PageTitle / Title / SortNo = 六页固定语义
    ValueText = 展示文案（百分比、折线串等）
    ValueAmt  = 万元整数
    ProjectName / ProductGroup / Reason = 无则 NULL
    UploadTime = GETDATE()（最终 INSERT 时写入）

  物耗（与「分析汇总-PDM」一致，见 PvaWorkbookLogic.rdConsumeMonths / isDetailPivotRow / groupOf）：
    PVA_RdConsume.VersionNo=@ConsumeVer，PeriodMonth 1..@MonthEnd；
    SpecialAdj、WoYear2025 须为空或「(空白)/(blank)」（透视明细行）；
    分组键 = groupOf(ProductGroup4)（仅项目清单，与 Java 的 indexProjects「group」一致，不用预算表 ProductGroup 覆盖）；
    剔除「相干」= ListGroup<>相干（非 ProjectTeam）。
  四组 BucketLabel（ProductGroup）仍为 PPT 用名 1.6T&0.8T 等；源 ListGroup 可为 1.6T/0.8T，
    dbo.PVA_QR_FeeProductGroup 与预算使用率、项目分布（TOP4）共用同一分桶。
  项目分布按清单 ProjectName 归并别名；A 与 A-TH 同组合并为 A/TH（同 mergeThaiProjectGroups）。
  规则 ProjectMerge：按分析汇总项目名 SUM(ReportCnyAmt)/10000 万元，可含其它产品组行；占比=槽万元/本桶 @TotWan。
  OPO 环比：@PriorVersionNo 默认上一季度末月；SortNo 2010 总金额行带 Reason=Qx、ProductGroup=上涨|下跌。

  数据源（锁板按月表 VersionNo 须与 @VersionNo 完全一致，不用更早月份顶替）：
    PVA_RdInventory, PVA_Opo, PVA_Wip, PVA_DoWip, PVA_RdConsume, PVA_ProjectBudget,
    PVA_ProjectList, PVA_Pr, PVA_DoWipProject

  人工维护字段（校验后可手改库内 Reason / 页面说明 / OPO备注）：
    - 原材料/成品 明细 Reason：默认带 ConsumeRemark，重跑时保留原 Reason（若已有）
    - 研发价值分布：页面说明、交付说明（数量列暂不自动）
    - OPO：备注

  用法（ProjMTR，SSMS 整文件执行）：
    EXEC dbo.PVA_QuarterlyReportSummary_BuildFromPva
         @VersionNo = N'202609',
         @ReplaceExisting = 1;

  函数（本文件内联 DROP/CREATE，无新表）：
    dbo.PVA_QR_AnalysisListGroup = groupOf(ProductGroup4)；
    dbo.PVA_QR_ListGroupOfProjectKey = 清单匹配（同 backfill 优先级）+ AnalysisListGroup；
    dbo.PVA_QR_FeeProductGroup = 四组 PPT 桶名；
    dbo.PVA_QR_ThMergeBase / PVA_QR_IsThaiProjectKey = 泰国线 -TH、泰国 后缀合并。
  项目分布规则（表）：dbo.PVA_QuarterlyFeePgRule — TopSort、ProjectSummary、ProjectMerge
==============================================================================*/

SET NOCOUNT ON;
GO

IF OBJECT_ID(N'dbo.PVA_QR_ProjMergeMatch', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_ProjMergeMatch;
GO

IF OBJECT_ID(N'dbo.PVA_QR_FeeProductGroup', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_FeeProductGroup;
GO

IF OBJECT_ID(N'dbo.PVA_QR_ListGroupOfProjectKey', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_ListGroupOfProjectKey;
GO

IF OBJECT_ID(N'dbo.PVA_QR_AnalysisListGroup', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_AnalysisListGroup;
GO

IF OBJECT_ID(N'dbo.PVA_QR_IsThaiProjectKey', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_IsThaiProjectKey;
GO

IF OBJECT_ID(N'dbo.PVA_QR_ThMergeBase', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_ThMergeBase;
GO

CREATE FUNCTION dbo.PVA_QR_AnalysisListGroup (@ProductGroup4 NVARCHAR(400))
RETURNS NVARCHAR(200)
AS
BEGIN
    DECLARE @t NVARCHAR(400) = LTRIM(RTRIM(ISNULL(@ProductGroup4, N'')));
    IF @t = N'' OR @t IN (N'NA', N'N/A')
        RETURN N'其他';
    IF @t LIKE N'%成研%'
        RETURN N'其他';
    RETURN @t;
END;
GO

/* 锁板：去掉 -TH / 泰国 后缀得 base */
CREATE FUNCTION dbo.PVA_QR_ThMergeBase (@Name NVARCHAR(500))
RETURNS NVARCHAR(500)
AS
BEGIN
    DECLARE @t NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Name, N'')));
    IF @t = N''
        RETURN @t;
    IF LEN(@t) > 3 AND UPPER(RIGHT(@t, 3)) = N'-TH'
        RETURN LTRIM(RTRIM(LEFT(@t, LEN(@t) - 3)));
    IF LEN(@t) > 2 AND RIGHT(@t, 2) = N'泰国'
        RETURN LTRIM(RTRIM(LEFT(@t, LEN(@t) - 2)));
    IF LEN(@t) > 3 AND RIGHT(@t, 3) = N'/TH'
        RETURN LTRIM(RTRIM(LEFT(@t, LEN(@t) - 3)));
    RETURN @t;
END;
GO

CREATE FUNCTION dbo.PVA_QR_IsThaiProjectKey (@Name NVARCHAR(500))
RETURNS BIT
AS
BEGIN
    DECLARE @t NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Name, N'')));
    IF @t = N''
        RETURN 0;
    IF LEN(@t) >= 3 AND UPPER(RIGHT(@t, 3)) = N'-TH'
        RETURN 1;
    IF RIGHT(@t, 2) = N'泰国'
        RETURN 1;
    IF LEN(@t) >= 3 AND RIGHT(@t, 3) = N'/TH'
        RETURN 1;
    RETURN 0;
END;
GO

CREATE FUNCTION dbo.PVA_QR_ProjMergeMatch (@Token NVARCHAR(500), @Proj NVARCHAR(500))
RETURNS BIT
AS
BEGIN
    DECLARE @t NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Token, N'')));
    DECLARE @p NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Proj, N'')));
    IF @t = N'' OR @p = N''
        RETURN 0;
    IF @p = @t
        RETURN 1;
    IF UPPER(@p) = UPPER(@t)
        RETURN 1;
    IF REPLACE(@p, N'/TH', N'-TH') = REPLACE(@t, N'/TH', N'-TH')
        RETURN 1;
    DECLARE @tb NVARCHAR(500) = dbo.PVA_QR_ThMergeBase(@t);
    DECLARE @pb NVARCHAR(500) = dbo.PVA_QR_ThMergeBase(@p);
    IF @tb <> N'' AND @pb = @tb
        RETURN 1;
    IF @p = @tb + N'/TH' OR REPLACE(@p, N'/TH', N'-TH') = @tb + N'-TH'
        RETURN 1;
    IF @t = @pb + N'/TH' OR REPLACE(@t, N'/TH', N'-TH') = @pb + N'-TH'
        RETURN 1;
  IF @p = @tb OR @p = @tb + N'泰国' OR @t = @pb OR @t = @pb + N'泰国'
        RETURN 1;
    RETURN 0;
END;
GO

CREATE FUNCTION dbo.PVA_QR_ListGroupOfProjectKey (@ProjectKey NVARCHAR(500))
RETURNS NVARCHAR(200)
AS
BEGIN
    DECLARE @kn NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@ProjectKey, N'')));
    IF @kn = N''
        RETURN dbo.PVA_QR_AnalysisListGroup(NULL);

    DECLARE @knTh NVARCHAR(500) = REPLACE(@kn, N'/TH', N'-TH');
    DECLARE @knSlash NVARCHAR(500) = REPLACE(@kn, N'-TH', N'/TH');
    DECLARE @knBase NVARCHAR(500) = dbo.PVA_QR_ThMergeBase(@kn);
    DECLARE @pg NVARCHAR(400);

    SELECT TOP (1) @pg = p.ProductGroup4
    FROM dbo.PVA_ProjectList AS p WITH (NOLOCK)
    WHERE LTRIM(RTRIM(p.ProjectName)) = @kn
       OR LTRIM(RTRIM(p.ProjectNameMerged)) = @kn
       OR LTRIM(RTRIM(p.ProjectCode)) = @kn
       OR LTRIM(RTRIM(p.ProjectNo)) = @kn
       OR LTRIM(RTRIM(p.ProjectAlias)) = @kn
       OR LTRIM(RTRIM(p.ProjectNameMerged)) = @knTh
       OR LTRIM(RTRIM(p.ProjectName)) = @knTh
       OR LTRIM(RTRIM(p.ProjectNameMerged)) = @knSlash
       OR LTRIM(RTRIM(p.ProjectName)) = @knSlash
       OR (@knBase <> N'' AND (LTRIM(RTRIM(p.ProjectName)) = @knBase OR LTRIM(RTRIM(p.ProjectNameMerged)) = @knBase))
       OR (@knBase <> N'' AND (
            LTRIM(RTRIM(p.ProjectName)) IN (@knBase + N'-TH', @knBase + N'/TH', @knBase + N'泰国')
            OR LTRIM(RTRIM(p.ProjectNameMerged)) IN (@knBase + N'-TH', @knBase + N'/TH', @knBase + N'泰国')
       ))
    ORDER BY
        CASE
            WHEN LTRIM(RTRIM(p.ProjectName)) = @kn THEN 0
            WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = @kn THEN 1
            WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = @knTh THEN 2
            WHEN LTRIM(RTRIM(p.ProjectName)) = @knTh THEN 3
            WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = @knSlash THEN 4
            WHEN LTRIM(RTRIM(p.ProjectName)) = @knSlash THEN 5
            WHEN @knBase <> N'' AND LTRIM(RTRIM(p.ProjectName)) = @knBase THEN 6
            WHEN @knBase <> N'' AND LTRIM(RTRIM(p.ProjectNameMerged)) = @knBase THEN 7
            WHEN LTRIM(RTRIM(p.ProjectCode)) = @kn THEN 8
            WHEN LTRIM(RTRIM(p.ProjectNo)) = @kn THEN 9
            WHEN LTRIM(RTRIM(p.ProjectAlias)) = @kn THEN 10
            ELSE 99
        END;

    RETURN dbo.PVA_QR_AnalysisListGroup(@pg);
END;
GO

CREATE FUNCTION dbo.PVA_QR_FeeProductGroup (@Pg NVARCHAR(200))
RETURNS NVARCHAR(100)
AS
BEGIN
    DECLARE @t NVARCHAR(200) = LTRIM(RTRIM(ISNULL(@Pg, N'')));
    IF @t IN (N'', N'NA', N'N/A')
        RETURN N'预研&其他';
    IF @t = N'成研' OR @t LIKE N'成研%'
        RETURN N'预研&其他';
    IF @t LIKE N'1.6T%' OR @t LIKE N'0.8T%' OR @t IN (N'1.6T', N'0.8T', N'1.6T/0.8T')
        RETURN N'1.6T&0.8T';
    IF @t LIKE N'800G%' OR @t LIKE N'AOC%'
        RETURN N'800G&AOC';
    IF @t LIKE N'400G%' OR @t LIKE N'200G%'
        RETURN N'400G&200G';
    IF @t LIKE N'预研%' OR @t LIKE N'其他%'
        RETURN N'预研&其他';
    RETURN N'预研&其他';
END;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary_BuildFromPva', N'P') IS NOT NULL
    DROP PROCEDURE dbo.PVA_QuarterlyReportSummary_BuildFromPva;
GO

CREATE PROCEDURE dbo.PVA_QuarterlyReportSummary_BuildFromPva
    @VersionNo       CHAR(6),           -- 报告版本 YYYYMM（与 PVA 快照对齐）
    @BudgetYear      INT          = NULL,
    @MonthEnd        TINYINT      = NULL,  -- 物耗累计截止月；默认 = 版本月
    @PriorVersionNo  CHAR(6)      = NULL,  -- OPO 环比对比版本上限 YYYYMM；默认上一季度末月（3/6/9/12）
    @ReplaceExisting BIT          = 1
AS
BEGIN
    SET NOCOUNT ON;
    SET XACT_ABORT ON;

    IF @VersionNo IS NULL OR LEN(LTRIM(RTRIM(@VersionNo))) <> 6
        THROW 50001, N'@VersionNo 须为 YYYYMM', 1;

    DECLARE @Year INT = TRY_CONVERT(INT, LEFT(@VersionNo, 4));
    DECLARE @Mon TINYINT = TRY_CONVERT(TINYINT, RIGHT(@VersionNo, 2));
    IF @Year IS NULL OR @Mon IS NULL OR @Mon < 1 OR @Mon > 12
        THROW 50002, N'@VersionNo 年月无效', 1;

    IF @BudgetYear IS NULL SET @BudgetYear = @Year;
    /* 物耗累计月：默认 = @VersionNo 末两位（202610→1~10 月；202601→仅 1 月） */
    IF @MonthEnd IS NULL SET @MonthEnd = @Mon;
    IF @MonthEnd < 1 SET @MonthEnd = 1;
    IF @MonthEnd > 12 SET @MonthEnd = 12;

    IF @PriorVersionNo IS NULL
    BEGIN
        /* 环比基准 = 上一自然季度末月（11 月版 → 9 月，非 10 月） */
        DECLARE @CurQ TINYINT = (@Mon - 1) / 3 + 1;
        DECLARE @PriYear INT = @Year;
        DECLARE @PriMon TINYINT;
        IF @CurQ = 1
        BEGIN
            SET @PriYear = @Year - 1;
            SET @PriMon = 12;
        END
        ELSE
            SET @PriMon = (@CurQ - 1) * 3;
        SET @PriorVersionNo = CONVERT(CHAR(6), FORMAT(DATEFROMPARTS(@PriYear, @PriMon, 1), N'yyyyMM'));
    END

    DECLARE @PriorQLabel NVARCHAR(4) = N'Q' + CONVERT(NVARCHAR(1), CASE WHEN (@Mon - 1) / 3 + 1 = 1 THEN 4 ELSE (@Mon - 1) / 3 END);

    DECLARE @InvVer CHAR(6) = @VersionNo;
    DECLARE @OpoVer CHAR(6) = @VersionNo;
    DECLARE @PriorOpoVer CHAR(6) = @PriorVersionNo;
    DECLARE @WipVer CHAR(6) = @VersionNo;
    DECLARE @DoWipVer CHAR(6) = @VersionNo;
    DECLARE @ConsumeVer CHAR(6) = @VersionNo;

    IF NOT EXISTS (
        SELECT 1 FROM dbo.PVA_RdInventory WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = @VersionNo
    )
        THROW 50010, N'PVA_RdInventory 无与 @VersionNo 一致的版本数据', 1;

    DECLARE @MonthRangeLabel NVARCHAR(20) = N'1~' + CONVERT(NVARCHAR(2), @MonthEnd) + N'月';

    CREATE TABLE #KeepReason (
        PageTitle    NVARCHAR(200) NOT NULL,
        Title        NVARCHAR(500) NOT NULL,
        ProjectName  NVARCHAR(500) NULL,
        ProductGroup NVARCHAR(200) NULL,
        Reason       NVARCHAR(2000) NOT NULL
    );

    IF @ReplaceExisting = 1
    BEGIN
        INSERT INTO #KeepReason (PageTitle, Title, ProjectName, ProductGroup, Reason)
        SELECT PageTitle, Title, ProjectName, ProductGroup, Reason
        FROM dbo.PVA_QuarterlyReportSummary WITH (NOLOCK)
        WHERE VersionNo = @VersionNo
          AND NULLIF(LTRIM(RTRIM(Reason)), N'') IS NOT NULL;

        DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = @VersionNo;
    END

    CREATE TABLE #Out (
        SortNo       INT NOT NULL,
        PageTitle    NVARCHAR(200) NOT NULL,
        Title        NVARCHAR(500) NOT NULL,
        ValueText    NVARCHAR(1000) NULL,
        ValueAmt     DECIMAL(18, 4) NULL,
        Reason       NVARCHAR(2000) NULL,
        ProjectName  NVARCHAR(500) NULL,
        ProductGroup NVARCHAR(200) NULL
    );

    /* 清单键 → groupOf：一次展开，避免逐行标量函数扫全表（锁板会超时） */
    IF OBJECT_ID(N'tempdb..#ListKey', N'U') IS NOT NULL DROP TABLE #ListKey;
    CREATE TABLE #ListKey (
        ProjectKey NVARCHAR(500) NOT NULL PRIMARY KEY,
        ListGroup  NVARCHAR(200) NOT NULL,
        CanonName  NVARCHAR(500) NOT NULL
    );
    INSERT INTO #ListKey (ProjectKey, ListGroup, CanonName)
    SELECT ProjectKey, ListGroup, CanonName
    FROM (
        SELECT
            LTRIM(RTRIM(k.ProjectKey)) AS ProjectKey,
            dbo.PVA_QR_AnalysisListGroup(p.ProductGroup4) AS ListGroup,
            LTRIM(RTRIM(p.ProjectName)) AS CanonName,
            ROW_NUMBER() OVER (PARTITION BY LTRIM(RTRIM(k.ProjectKey)) ORDER BY k.Pri) AS rn
        FROM dbo.PVA_ProjectList AS p WITH (NOLOCK)
        CROSS APPLY (VALUES
            (p.ProjectName, 0),
            (p.ProjectNameMerged, 1),
            (REPLACE(p.ProjectNameMerged, N'-TH', N'/TH'), 2),
            (REPLACE(p.ProjectName, N'-TH', N'/TH'), 3),
            (REPLACE(p.ProjectNameMerged, N'/TH', N'-TH'), 4),
            (REPLACE(p.ProjectName, N'/TH', N'-TH'), 5),
            (p.ProjectCode, 6),
            (p.ProjectNo, 7),
            (p.ProjectAlias, 8)
        ) AS k(ProjectKey, Pri)
        WHERE k.ProjectKey IS NOT NULL
          AND LTRIM(RTRIM(k.ProjectKey)) <> N''
          AND UPPER(LTRIM(RTRIM(k.ProjectKey))) <> N'NA'
    ) AS d
    WHERE d.rn = 1;

    /* TH 别名：按 PVA_QR_ThMergeBase 合并族各展开一套（锁板索引；不对 #ListKey 每条键重复 CROSS APPLY） */
    INSERT INTO #ListKey (ProjectKey, ListGroup, CanonName)
    SELECT LTRIM(RTRIM(v.AliasKey)), fam.ListGroup, fam.CanonName
    FROM (
        SELECT
            dbo.PVA_QR_ThMergeBase(lk.ProjectKey) AS ThBase,
            lk.ListGroup,
            lk.CanonName,
            ROW_NUMBER() OVER (
                PARTITION BY dbo.PVA_QR_ThMergeBase(lk.ProjectKey)
                ORDER BY
                    CASE WHEN lk.ProjectKey = lk.CanonName THEN 0 ELSE 1 END,
                    lk.ProjectKey
            ) AS rn
        FROM #ListKey AS lk
        WHERE LEN(LTRIM(RTRIM(dbo.PVA_QR_ThMergeBase(lk.ProjectKey)))) > 0
    ) AS fam
    CROSS APPLY (
        VALUES
            (fam.ThBase),
            (fam.ThBase + N'-TH'),
            (fam.ThBase + N'/TH'),
            (fam.ThBase + N'泰国')
    ) AS v(AliasKey)
    WHERE fam.rn = 1
      AND v.AliasKey IS NOT NULL
      AND LEN(LTRIM(RTRIM(v.AliasKey))) > 0
      AND UPPER(LTRIM(RTRIM(v.AliasKey))) NOT IN (N'NA', N'N/A')
      AND NOT EXISTS (
          SELECT 1 FROM #ListKey AS x WHERE x.ProjectKey = LTRIM(RTRIM(v.AliasKey)));

    /* 清单正式名 → ListGroup（#ListCanon，供项目分布归并） */
    IF OBJECT_ID(N'tempdb..#ListCanon', N'U') IS NOT NULL DROP TABLE #ListCanon;
    CREATE TABLE #ListCanon (
        CanonName NVARCHAR(500) NOT NULL PRIMARY KEY,
        ListGroup  NVARCHAR(200) NOT NULL
    );
    INSERT INTO #ListCanon (CanonName, ListGroup)
    SELECT CanonName, ListGroup
    FROM (
        SELECT
            LTRIM(RTRIM(p.ProjectName)) AS CanonName,
            dbo.PVA_QR_AnalysisListGroup(p.ProductGroup4) AS ListGroup,
            ROW_NUMBER() OVER (
                PARTITION BY LTRIM(RTRIM(p.ProjectName))
                ORDER BY LTRIM(RTRIM(p.ProjectCode)), LTRIM(RTRIM(p.ProjectNo))
            ) AS rn
        FROM dbo.PVA_ProjectList AS p WITH (NOLOCK)
        WHERE LTRIM(RTRIM(ISNULL(p.ProjectName, N''))) <> N''
          AND UPPER(LTRIM(RTRIM(p.ProjectName))) NOT IN (N'NA', N'N/A')
    ) AS canon0
    WHERE canon0.rn = 1;

    /* 泰国合并族只展开一次（CanonName 全局唯一，不能按 ListGroup 再拆族） */
    INSERT INTO #ListCanon (CanonName, ListGroup)
    SELECT LTRIM(RTRIM(v.AliasName)), fam.ListGroup
    FROM (
        SELECT
            dbo.PVA_QR_ThMergeBase(c.CanonName) AS ThBase,
            c.ListGroup,
            c.CanonName,
            ROW_NUMBER() OVER (
                PARTITION BY dbo.PVA_QR_ThMergeBase(c.CanonName)
                ORDER BY c.CanonName
            ) AS rn
        FROM #ListCanon AS c
        WHERE LEN(LTRIM(RTRIM(dbo.PVA_QR_ThMergeBase(c.CanonName)))) > 0
    ) AS fam
    CROSS APPLY (
        VALUES
            (fam.ThBase),
            (fam.ThBase + N'/TH'),
            (fam.ThBase + N'-TH'),
            (fam.ThBase + N'泰国')
    ) AS v(AliasName)
    WHERE fam.rn = 1
      AND v.AliasName IS NOT NULL
      AND LEN(LTRIM(RTRIM(v.AliasName))) > 0
      AND UPPER(LTRIM(RTRIM(v.AliasName))) NOT IN (N'NA', N'N/A')
      AND NOT EXISTS (
          SELECT 1 FROM #ListCanon AS x WHERE x.CanonName = LTRIM(RTRIM(v.AliasName)));

    /* 物耗行：isDetailPivotRow + 清单 groupOf，与 rdConsumeMonths 同源 */
    IF OBJECT_ID(N'tempdb..#RdConsumePivot', N'U') IS NOT NULL DROP TABLE #RdConsumePivot;
    SELECT
        LTRIM(RTRIM(ISNULL(c.MaintProjectName, N''))) AS MaintProjectName,
        dbo.PVA_QR_ThMergeBase(LTRIM(RTRIM(ISNULL(c.MaintProjectName, N'')))) AS ThBase,
        TRY_CONVERT(INT, LTRIM(RTRIM(c.PeriodMonth))) AS PeriodMonthInt,
        ISNULL(c.ReportCnyAmt, 0) AS ReportCnyAmtYuan,
        ISNULL(lk.ListGroup, N'其他') AS ListGroup
    INTO #RdConsumePivot
    FROM dbo.PVA_RdConsume AS c WITH (NOLOCK)
    LEFT JOIN #ListKey AS lk
        ON lk.ProjectKey = LTRIM(RTRIM(ISNULL(c.MaintProjectName, N'')))
    WHERE @ConsumeVer IS NOT NULL
      AND LTRIM(RTRIM(CONVERT(VARCHAR(6), c.VersionNo))) = @ConsumeVer
      AND TRY_CONVERT(INT, LTRIM(RTRIM(c.PeriodMonth))) BETWEEN 1 AND @MonthEnd
      AND (
          c.SpecialAdj IS NULL
          OR LTRIM(RTRIM(CONVERT(NVARCHAR(200), c.SpecialAdj))) = N''
          OR LTRIM(RTRIM(CONVERT(NVARCHAR(200), c.SpecialAdj))) = N'(空白)'
          OR LOWER(LTRIM(RTRIM(CONVERT(NVARCHAR(200), c.SpecialAdj)))) = N'(blank)'
      )
      AND (
          c.WoYear2025 IS NULL
          OR LTRIM(RTRIM(CONVERT(NVARCHAR(200), c.WoYear2025))) = N''
          OR LTRIM(RTRIM(CONVERT(NVARCHAR(200), c.WoYear2025))) = N'(空白)'
          OR LOWER(LTRIM(RTRIM(CONVERT(NVARCHAR(200), c.WoYear2025)))) = N'(blank)'
      )
      AND ISNULL(lk.ListGroup, N'其他') <> N'相干';

    CREATE NONCLUSTERED INDEX IX_RdPivot_Maint ON #RdConsumePivot (MaintProjectName)
        INCLUDE (ThBase, ReportCnyAmtYuan, ListGroup);
    CREATE NONCLUSTERED INDEX IX_RdPivot_ThBase ON #RdConsumePivot (ThBase)
        INCLUDE (MaintProjectName, ReportCnyAmtYuan);

    /*----- 库存行：项目 + 消耗规则 + 分类 + 金额（元）-----*/
    SELECT
        i.MaterialNo,
        COALESCE(NULLIF(LTRIM(RTRIM(i.ProjectName)), N''), NULLIF(pr.ProjectName, N''), N'NA') AS ProjName,
        COALESCE(NULLIF(LTRIM(RTRIM(i.ConsumeRule)), N''),
            CASE
                WHEN NULLIF(pr.ProjectName, N'') IS NULL THEN N'无法消耗'
                WHEN ISNULL(i.QtyOver541Days, 0) > 0 THEN N'缓慢消耗'
                ELSE N'正常消耗'
            END) AS ConsumeRule,
        CASE
            WHEN (LTRIM(RTRIM(ISNULL(i.MaterialCategory, N''))) + N' ' + LTRIM(RTRIM(ISNULL(i.MaterialCategoryDesc, N'')))) LIKE N'%半成品%' THEN N'半成品'
            WHEN (LTRIM(RTRIM(ISNULL(i.MaterialCategory, N''))) + N' ' + LTRIM(RTRIM(ISNULL(i.MaterialCategoryDesc, N'')))) LIKE N'%成品%'
                 AND (LTRIM(RTRIM(ISNULL(i.MaterialCategory, N''))) + N' ' + LTRIM(RTRIM(ISNULL(i.MaterialCategoryDesc, N'')))) NOT LIKE N'%半%' THEN N'成品'
            WHEN (LTRIM(RTRIM(ISNULL(i.MaterialCategory, N''))) + N' ' + LTRIM(RTRIM(ISNULL(i.MaterialCategoryDesc, N'')))) LIKE N'%原材料%'
                 OR (LTRIM(RTRIM(ISNULL(i.MaterialCategory, N''))) + N' ' + LTRIM(RTRIM(ISNULL(i.MaterialCategoryDesc, N'')))) LIKE N'%原料%' THEN N'原材料'
            WHEN LTRIM(RTRIM(ISNULL(i.MaterialField, N''))) IN (N'500', N'501', N'503', N'506', N'562', N'563') THEN N'成品'
            WHEN LTRIM(RTRIM(ISNULL(i.MaterialField, N''))) IN (N'260', N'262', N'263', N'264') THEN N'半成品'
            ELSE N'原材料'
        END AS StockKind,
        ISNULL(i.GroupTotalAmt, 0) AS AmtYuan,
        ISNULL(i.AmtOver541Days, 0) AS AmtOver541,
        NULLIF(LTRIM(RTRIM(i.ConsumeRemark)), N'') AS ConsumeRemark,
        COALESCE(NULLIF(LTRIM(RTRIM(pl.ProductGroup4)), N''), NULLIF(LTRIM(RTRIM(pl.ProjectName)), N''), N'NA') AS ProductGroup4
    INTO #Inv
    FROM dbo.PVA_RdInventory AS i WITH (NOLOCK)
    OUTER APPLY (
        SELECT TOP (1) LTRIM(RTRIM(ProjectName)) AS ProjectName
        FROM dbo.PVA_Pr WITH (NOLOCK)
        WHERE MaterialNo = i.MaterialNo AND ProjectName IS NOT NULL AND LTRIM(RTRIM(ProjectName)) <> N''
        ORDER BY OrderTime DESC
    ) AS pr
    OUTER APPLY (
        SELECT TOP (1) ProductGroup4, ProjectName
        FROM dbo.PVA_ProjectList WITH (NOLOCK)
        WHERE ProjectCode = COALESCE(NULLIF(i.ProjectName, N''), pr.ProjectName)
           OR ProjectName = COALESCE(NULLIF(i.ProjectName, N''), pr.ProjectName)
    ) AS pl
    WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), i.VersionNo))) = @InvVer;

    SELECT * INTO #Raw FROM #Inv WHERE StockKind = N'原材料';
    SELECT * INTO #Fg FROM #Inv WHERE StockKind IN (N'半成品', N'成品');

    /*======================================================================
      页1 研发费用-财务 — 先算再 INSERT（SortNo 110~140、200+、300+）
    ======================================================================*/
    /* 总预算：分析汇总「非相干」分母 — #ListKey，剔除相干 */
    DECLARE @TotalBudgetYuan DECIMAL(18, 4) = (
        SELECT ISNULL(SUM(ISNULL(b.BudgetAmt, 0)), 0)
        FROM dbo.PVA_ProjectBudget AS b WITH (NOLOCK)
        LEFT JOIN #ListKey AS lk
            ON lk.ProjectKey = LTRIM(RTRIM(ISNULL(b.ProjectName, N'')))
        WHERE b.BudgetYear = @BudgetYear
          AND ISNULL(lk.ListGroup, N'其他') <> N'相干'
    );
    DECLARE @TotalBudgetWan DECIMAL(18, 4) = @TotalBudgetYuan / 10000.0;
    DECLARE @TotalBudgetWanRounded BIGINT = CAST(ROUND(@TotalBudgetWan, 0) AS BIGINT);
    DECLARE @TotalBudgetWanText NVARCHAR(32) = CONVERT(NVARCHAR(32), @TotalBudgetWanRounded);

    /* 物耗（元）：与四产品组物耗同源；总预算/分母已按清单剔除「相干」，与「非相干 汇总」一致 */
    DECLARE @ActualYuan DECIMAL(18, 4) = 0;
    IF @ConsumeVer IS NOT NULL
        SELECT @ActualYuan = ISNULL(SUM(ReportCnyAmtYuan), 0)
        FROM #RdConsumePivot;
    DECLARE @ActualWan DECIMAL(18, 4) = @ActualYuan / 10000.0;
    DECLARE @ActualWanRounded BIGINT = CAST(ROUND(@ActualWan, 0) AS BIGINT);
    DECLARE @ActualWanText NVARCHAR(32) = CONVERT(NVARCHAR(32), @ActualWanRounded);

    DECLARE @UsagePct INT = CASE WHEN @TotalBudgetWan > 0
        THEN CAST(ROUND(@ActualWan * 100.0 / @TotalBudgetWan, 0) AS INT) ELSE 0 END;
    DECLARE @StdPct INT = CAST(ROUND(@MonthEnd * 100.0 / 12.0, 0) AS INT);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    VALUES
        (110, N'研发费用-财务', N'总预算', @TotalBudgetWanText, @TotalBudgetWanRounded, NULL, NULL, NULL),
        (120, N'研发费用-财务', N'物耗', @ActualWanText, @ActualWanRounded, NULL, NULL, NULL),
        (130, N'研发费用-财务', N'使用率', CONVERT(NVARCHAR(10), @UsagePct) + N'%', NULL, NULL, NULL, NULL),
        (140, N'研发费用-财务', N'标准值', CONVERT(NVARCHAR(10), @StdPct) + N'%', NULL, NULL, NULL, NULL);

    /* 四产品组：预算使用率 + 物耗万元（物耗= groupOf(ProductGroup4) → 报告四组） */
    ;WITH ConsBase AS (
        SELECT r.ListGroup AS Pg,
               SUM(r.ReportCnyAmtYuan) / 10000.0 AS Wan
        FROM #RdConsumePivot r
        WHERE @ConsumeVer IS NOT NULL
        GROUP BY r.ListGroup
    ),
    ConsMap AS (
        SELECT dbo.PVA_QR_FeeProductGroup(Pg) AS FeePg, Wan
        FROM ConsBase
    ),
    Cons AS (SELECT FeePg, SUM(Wan) AS Wan FROM ConsMap GROUP BY FeePg),
    BudBase AS (
        SELECT dbo.PVA_QR_FeeProductGroup(ISNULL(lk.ListGroup, N'其他')) AS FeePg,
               SUM(ISNULL(b.BudgetAmt, 0)) / 10000.0 AS BudWan
        FROM dbo.PVA_ProjectBudget AS b WITH (NOLOCK)
        LEFT JOIN #ListKey AS lk
            ON lk.ProjectKey = LTRIM(RTRIM(ISNULL(b.ProjectName, N'')))
        WHERE b.BudgetYear = @BudgetYear
          AND ISNULL(lk.ListGroup, N'其他') <> N'相干'
        GROUP BY dbo.PVA_QR_FeeProductGroup(ISNULL(lk.ListGroup, N'其他'))
    ),
    Bud AS (SELECT FeePg, SUM(BudWan) AS BudWan FROM BudBase GROUP BY FeePg),
    Pg AS (
        SELECT v.FeePg,
               ISNULL(b.BudWan, 0) AS BudWan,
               ISNULL(c.Wan, 0) AS Wan
        FROM (VALUES (N'1.6T&0.8T'), (N'800G&AOC'), (N'400G&200G'), (N'预研&其他')) AS v(FeePg)
        LEFT JOIN Bud b ON b.FeePg = v.FeePg
        LEFT JOIN Cons c ON c.FeePg = v.FeePg
    )
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 200 + ROW_NUMBER() OVER (ORDER BY FeePg),
           N'研发费用-财务', N'预算使用率',
           CONVERT(NVARCHAR(10), CASE WHEN BudWan > 0 THEN CAST(ROUND(Wan * 100.0 / BudWan, 0) AS INT) ELSE 0 END) + N'%',
           ROUND(Wan, 0), NULL, NULL, FeePg
    FROM Pg;

    /* 项目分布：TOP4 + 其他；正式名 + TH 合并为 base/TH；分桶 FeeProductGroup(ListGroup) */
    IF @ConsumeVer IS NOT NULL
    BEGIN
        SELECT
            line.FeePg,
            CASE
                WHEN COUNT(DISTINCT line.Proj) > 1
                     AND MAX(CAST(dbo.PVA_QR_IsThaiProjectKey(line.Proj) AS INT)) = 1
                    THEN LTRIM(RTRIM(line.ThBase)) + N'/TH'
                ELSE MAX(line.Proj)
            END AS Proj,
            SUM(line.Wan) AS Wan
        INTO #ProjFee
        FROM (
            SELECT
                dbo.PVA_QR_FeeProductGroup(COALESCE(lc.ListGroup, r.ListGroup)) AS FeePg,
                COALESCE(lc.CanonName, LTRIM(RTRIM(r.MaintProjectName))) AS Proj,
                dbo.PVA_QR_ThMergeBase(COALESCE(lc.CanonName, LTRIM(RTRIM(r.MaintProjectName)))) AS ThBase,
                SUM(r.ReportCnyAmtYuan) / 10000.0 AS Wan
            FROM #RdConsumePivot r
            LEFT JOIN #ListKey AS lk
                ON lk.ProjectKey = LTRIM(RTRIM(ISNULL(r.MaintProjectName, N'')))
            LEFT JOIN #ListCanon AS lc
                ON lc.CanonName = COALESCE(NULLIF(lk.CanonName, N''), LTRIM(RTRIM(r.MaintProjectName)))
            WHERE LTRIM(RTRIM(ISNULL(r.MaintProjectName, N''))) <> N''
            GROUP BY
                dbo.PVA_QR_FeeProductGroup(COALESCE(lc.ListGroup, r.ListGroup)),
                COALESCE(lc.CanonName, LTRIM(RTRIM(r.MaintProjectName))),
                dbo.PVA_QR_ThMergeBase(COALESCE(lc.CanonName, LTRIM(RTRIM(r.MaintProjectName))))
        ) AS line
        GROUP BY line.FeePg, line.ThBase;

        IF OBJECT_ID(N'tempdb..#RdConsumeByMaint', N'U') IS NOT NULL DROP TABLE #RdConsumeByMaint;
        SELECT
            dbo.PVA_QR_FeeProductGroup(r.ListGroup) AS FeePg,
            LTRIM(RTRIM(r.MaintProjectName)) AS MaintProjectName,
            SUM(r.ReportCnyAmtYuan) AS ReportCnyAmtYuan
        INTO #RdConsumeByMaint
        FROM #RdConsumePivot AS r
        WHERE LTRIM(RTRIM(ISNULL(r.MaintProjectName, N''))) <> N''
        GROUP BY dbo.PVA_QR_FeeProductGroup(r.ListGroup), LTRIM(RTRIM(r.MaintProjectName));
        CREATE CLUSTERED INDEX IX_RdConsumeByMaint ON #RdConsumeByMaint (FeePg, MaintProjectName);

        IF OBJECT_ID(N'tempdb..#ProjTopRule', N'U') IS NOT NULL DROP TABLE #ProjTopRule;
        CREATE TABLE #ProjTopRule (
            BucketLabel    NVARCHAR(100)  NOT NULL,
            TopSort        INT            NOT NULL,
            ProjectSummary NVARCHAR(500)  NOT NULL,
            ProjectMerge   NVARCHAR(4000) NOT NULL
        );
        /* 动态 SQL：旧表未迁列时仍可 CREATE PROCEDURE；须先执行 PVA_QuarterlyFeePgRule.sql */
        IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
           AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NOT NULL
        BEGIN
            DECLARE @LoadProjTopSql NVARCHAR(MAX) = N'
                INSERT INTO #ProjTopRule (BucketLabel, TopSort, ProjectSummary, ProjectMerge)
                SELECT
                    /* PPT 四组名：页面上 800G / AOC 规则都归入 800G&AOC；合计=FeeProductGroup 已含 800G+AOC 物耗 */
                    CASE LTRIM(RTRIM(BucketLabel))
                        WHEN N''800G'' THEN N''800G&AOC''
                        WHEN N''AOC'' THEN N''800G&AOC''
                        WHEN N''800G&AOC'' THEN N''800G&AOC''
                        WHEN N''1.6T/0.8T'' THEN N''1.6T&0.8T''
                        ELSE LTRIM(RTRIM(BucketLabel))
                    END,
                    TopSort,
                    ProjectSummary,
                    ISNULL(ProjectMerge, N'''')
                FROM dbo.PVA_QuarterlyFeePgRule WITH (NOLOCK)
                WHERE BudgetYear = @BY
                  AND TopSort BETWEEN 1 AND 5
                  AND NULLIF(LTRIM(RTRIM(ProjectSummary)), N'''') IS NOT NULL';
            EXEC sys.sp_executesql @LoadProjTopSql, N'@BY INT', @BY = @BudgetYear;
        END

        IF OBJECT_ID(N'tempdb..#ProjConsumed', N'U') IS NOT NULL DROP TABLE #ProjConsumed;
        CREATE TABLE #ProjConsumed (
            FeePg NVARCHAR(100) NOT NULL,
            Proj  NVARCHAR(500) NOT NULL,
            PRIMARY KEY (FeePg, Proj)
        );

        DECLARE @FeePg NVARCHAR(100);
        DECLARE @SortFee INT = 300;
        DECLARE pg CURSOR LOCAL FAST_FORWARD FOR
            SELECT v.FeePg
            FROM (VALUES
                (1, N'1.6T&0.8T'),
                (2, N'800G&AOC'),
                (3, N'400G&200G'),
                (4, N'预研&其他')) AS v(Ord, FeePg)
            WHERE EXISTS (SELECT 1 FROM #ProjFee AS pf WHERE pf.FeePg = v.FeePg)
            ORDER BY v.Ord;
        OPEN pg;
        FETCH NEXT FROM pg INTO @FeePg;
        WHILE @@FETCH_STATUS = 0
        BEGIN
            DECLARE @TotWan DECIMAL(18, 4) = (SELECT SUM(Wan) FROM #ProjFee WHERE FeePg = @FeePg);
            DECLARE @UseTopRule BIT = CASE
                WHEN EXISTS (SELECT 1 FROM #ProjTopRule WHERE BucketLabel = @FeePg) THEN 1 ELSE 0 END;

            IF @UseTopRule = 0
            BEGIN
                DECLARE @Top4WanAuto DECIMAL(18, 4) = (
                    SELECT SUM(Wan) FROM (
                        SELECT TOP (4) Wan FROM #ProjFee WHERE FeePg = @FeePg ORDER BY Wan DESC
                    ) t);
                INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
                VALUES (
                    @SortFee, N'研发费用-财务', N'项目分布',
                    CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND(@Top4WanAuto * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                    ROUND(@TotWan, 0), NULL, N'合计', @FeePg);
                SET @SortFee = @SortFee + 1;

                INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
                SELECT @SortFee + ROW_NUMBER() OVER (ORDER BY Wan DESC),
                       N'研发费用-财务', N'项目分布',
                       CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND(Wan * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                       ROUND(Wan, 0), NULL, Proj, @FeePg
                FROM (
                    SELECT TOP (4) Proj, Wan FROM #ProjFee WHERE FeePg = @FeePg ORDER BY Wan DESC
                ) t;
                SET @SortFee = @SortFee + 4;

                IF @TotWan > ISNULL(@Top4WanAuto, 0)
                BEGIN
                    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
                    VALUES (
                        @SortFee, N'研发费用-财务', N'项目分布',
                        CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND((@TotWan - @Top4WanAuto) * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                        ROUND(@TotWan - @Top4WanAuto, 0), NULL, N'其他', @FeePg);
                    SET @SortFee = @SortFee + 1;
                END
            END
            ELSE
            BEGIN
                DELETE FROM #ProjConsumed WHERE FeePg = @FeePg;

                IF OBJECT_ID(N'tempdb..#FeeSlots', N'U') IS NOT NULL DROP TABLE #FeeSlots;
                CREATE TABLE #FeeSlots (
                    TopSort INT NOT NULL PRIMARY KEY,
                    Proj    NVARCHAR(500) NOT NULL,
                    Wan     DECIMAL(18, 4) NOT NULL
                );
                IF OBJECT_ID(N'tempdb..#PivotAssigned', N'U') IS NOT NULL DROP TABLE #PivotAssigned;
                CREATE TABLE #PivotAssigned (
                    MaintProjectName NVARCHAR(500) NOT NULL,
                    PRIMARY KEY (MaintProjectName)
                );

                DECLARE @TopSort INT;
                DECLARE @Summary NVARCHAR(500);
                DECLARE @Merge NVARCHAR(4000);
                DECLARE @SlotWan DECIMAL(18, 4);
                DECLARE @RestMerge NVARCHAR(4000);
                DECLARE @PosMerge INT;
                DECLARE @PieceMerge NVARCHAR(500);
                DECLARE rule_c CURSOR LOCAL FAST_FORWARD FOR
                    SELECT TopSort, ProjectSummary, ProjectMerge
                    FROM #ProjTopRule
                    WHERE BucketLabel = @FeePg
                    ORDER BY TopSort;
                OPEN rule_c;
                FETCH NEXT FROM rule_c INTO @TopSort, @Summary, @Merge;
                WHILE @@FETCH_STATUS = 0
                BEGIN
                    SET @SlotWan = 0;
                    IF OBJECT_ID(N'tempdb..#MergeTok', N'U') IS NOT NULL DROP TABLE #MergeTok;
                    CREATE TABLE #MergeTok (
                        Token     NVARCHAR(500) NOT NULL,
                        TokThBase NVARCHAR(500) NOT NULL
                    );
                    IF NULLIF(LTRIM(RTRIM(@Merge)), N'') IS NOT NULL
                    BEGIN
                        /* ProjectMerge：只按 || 分段；换行视为 ||；项目名中间空格原样保留（仅去段首段尾空白） */
                        SET @RestMerge = LTRIM(RTRIM(@Merge));
                        SET @RestMerge = REPLACE(REPLACE(REPLACE(@RestMerge, NCHAR(13) + NCHAR(10), N'||'), NCHAR(10), N'||'), NCHAR(13), N'||');
                        WHILE LEN(@RestMerge) > 0
                        BEGIN
                            SET @PosMerge = CHARINDEX(N'||', @RestMerge);
                            IF @PosMerge = 0
                            BEGIN
                                SET @PieceMerge = LTRIM(RTRIM(@RestMerge));
                                IF @PieceMerge <> N''
                                    INSERT INTO #MergeTok (Token, TokThBase)
                                    VALUES (@PieceMerge, dbo.PVA_QR_ThMergeBase(@PieceMerge));
                                SET @RestMerge = N'';
                            END
                            ELSE
                            BEGIN
                                SET @PieceMerge = LTRIM(RTRIM(LEFT(@RestMerge, @PosMerge - 1)));
                                IF @PieceMerge <> N''
                                    INSERT INTO #MergeTok (Token, TokThBase)
                                    VALUES (@PieceMerge, dbo.PVA_QR_ThMergeBase(@PieceMerge));
                                SET @RestMerge = SUBSTRING(@RestMerge, @PosMerge + 2, 4000);
                            END
                        END;
                    END
                    ELSE IF NULLIF(LTRIM(RTRIM(@Summary)), N'') IS NOT NULL
                    BEGIN
                        SET @Summary = LTRIM(RTRIM(@Summary));
                        INSERT INTO #MergeTok (Token, TokThBase)
                        VALUES (@Summary, dbo.PVA_QR_ThMergeBase(@Summary));
                        /* 未填合并：项目汇总 → 同 Canon 下 #ListKey 全部键（含 ProjectNameMerged、/TH 别名） */
                        INSERT INTO #MergeTok (Token, TokThBase)
                        SELECT DISTINCT lk.ProjectKey, dbo.PVA_QR_ThMergeBase(lk.ProjectKey)
                        FROM #ListKey AS anchor
                        INNER JOIN #ListKey AS lk ON lk.CanonName = anchor.CanonName
                        WHERE (
                            anchor.ProjectKey = @Summary
                            OR anchor.CanonName = @Summary
                            OR UPPER(anchor.CanonName) = UPPER(@Summary)
                        )
                          AND NOT EXISTS (SELECT 1 FROM #MergeTok AS t WHERE t.Token = lk.ProjectKey);
                    END;

                    IF EXISTS (SELECT 1 FROM #MergeTok)
                       AND NOT (
                           LTRIM(RTRIM(@Summary)) = N'其他'
                           AND NULLIF(LTRIM(RTRIM(@Merge)), N'') IS NULL
                       )
                    BEGIN
                        /* 与「分析汇总-PDM」一致：ThBase 等值 JOIN 代替逐行 ProjMergeMatch（锁板主要耗时点） */
                        IF OBJECT_ID(N'tempdb..#RuleMaintHit', N'U') IS NOT NULL DROP TABLE #RuleMaintHit;
                        SELECT DISTINCT r.MaintProjectName
                        INTO #RuleMaintHit
                        FROM #RdConsumePivot AS r
                        LEFT JOIN #ListKey AS lk ON lk.ProjectKey = r.MaintProjectName
                        INNER JOIN #MergeTok AS tok ON (
                            r.MaintProjectName = tok.Token
                            OR (lk.CanonName IS NOT NULL AND lk.CanonName = tok.Token)
                            OR (
                                r.ThBase <> N'' AND tok.TokThBase <> N'' AND r.ThBase = tok.TokThBase
                            )
                            OR REPLACE(r.MaintProjectName, N'/TH', N'-TH') = REPLACE(tok.Token, N'/TH', N'-TH')
                        )
                        WHERE NOT EXISTS (
                              SELECT 1 FROM #PivotAssigned AS pa
                              WHERE pa.MaintProjectName = r.MaintProjectName);

                        SELECT @SlotWan = ISNULL(SUM(r.ReportCnyAmtYuan), 0) / 10000.0
                        FROM #RdConsumePivot AS r
                        INNER JOIN #RuleMaintHit AS h ON h.MaintProjectName = r.MaintProjectName;

                        INSERT INTO #PivotAssigned (MaintProjectName)
                        SELECT MaintProjectName FROM #RuleMaintHit;

                        DROP TABLE #RuleMaintHit;

                        INSERT INTO #ProjConsumed (FeePg, Proj)
                        SELECT DISTINCT @FeePg, pf.Proj
                        FROM #ProjFee AS pf
                        WHERE pf.FeePg = @FeePg
                          AND EXISTS (
                              SELECT 1 FROM #MergeTok AS tok
                              WHERE dbo.PVA_QR_ProjMergeMatch(tok.Token, pf.Proj) = 1)
                          AND NOT EXISTS (
                              SELECT 1 FROM #ProjConsumed AS c
                              WHERE c.FeePg = @FeePg AND c.Proj = pf.Proj);
                    END;

                    IF ISNULL(@SlotWan, 0) = 0 AND NULLIF(LTRIM(RTRIM(@Summary)), N'') IS NOT NULL
                    BEGIN
                        SELECT @SlotWan = ISNULL(SUM(pf.Wan), 0)
                        FROM #ProjFee AS pf
                        INNER JOIN #ListKey AS anchor
                            ON anchor.ProjectKey = LTRIM(RTRIM(@Summary))
                                OR anchor.CanonName = LTRIM(RTRIM(@Summary))
                        INNER JOIN #ListKey AS lk ON lk.CanonName = anchor.CanonName
                        WHERE pf.FeePg = @FeePg
                          AND (pf.Proj = lk.ProjectKey OR pf.Proj = lk.CanonName);

                        IF @SlotWan > 0
                        BEGIN
                            INSERT INTO #ProjConsumed (FeePg, Proj)
                            SELECT DISTINCT @FeePg, pf.Proj
                            FROM #ProjFee AS pf
                            INNER JOIN #ListKey AS anchor
                                ON anchor.ProjectKey = LTRIM(RTRIM(@Summary))
                                    OR anchor.CanonName = LTRIM(RTRIM(@Summary))
                            INNER JOIN #ListKey AS lk ON lk.CanonName = anchor.CanonName
                            WHERE pf.FeePg = @FeePg
                              AND (pf.Proj = lk.ProjectKey OR pf.Proj = lk.CanonName)
                              AND NOT EXISTS (
                                  SELECT 1 FROM #ProjConsumed AS c
                                  WHERE c.FeePg = @FeePg AND c.Proj = pf.Proj);
                        END
                    END;

                    IF OBJECT_ID(N'tempdb..#MergeTok', N'U') IS NOT NULL DROP TABLE #MergeTok;

                    IF NOT EXISTS (SELECT 1 FROM #FeeSlots WHERE TopSort = @TopSort)
                        INSERT INTO #FeeSlots (TopSort, Proj, Wan)
                        VALUES (@TopSort, LTRIM(RTRIM(@Summary)), ISNULL(@SlotWan, 0));

                    FETCH NEXT FROM rule_c INTO @TopSort, @Summary, @Merge;
                END
                CLOSE rule_c;
                DEALLOCATE rule_c;

                SET @TopSort = 1;
                WHILE @TopSort <= 5
                BEGIN
                    IF NOT EXISTS (SELECT 1 FROM #FeeSlots WHERE TopSort = @TopSort)
                    BEGIN
                        SELECT TOP (1) @Summary = p.Proj, @SlotWan = p.Wan
                        FROM #ProjFee AS p
                        WHERE p.FeePg = @FeePg
                          AND NOT EXISTS (
                              SELECT 1 FROM #ProjConsumed AS c
                              WHERE c.FeePg = @FeePg AND c.Proj = p.Proj)
                        ORDER BY p.Wan DESC;
                        IF @@ROWCOUNT > 0
                        BEGIN
                            INSERT INTO #ProjConsumed (FeePg, Proj) VALUES (@FeePg, @Summary);
                            INSERT INTO #FeeSlots (TopSort, Proj, Wan)
                            VALUES (@TopSort, @Summary, @SlotWan);
                        END
                    END
                    SET @TopSort = @TopSort + 1;
                END

                DELETE FROM #FeeSlots
                WHERE LTRIM(RTRIM(Proj)) = N'其他' AND ISNULL(Wan, 0) = 0;

                DECLARE @Top5WanRule DECIMAL(18, 4) = (
                    SELECT ISNULL(SUM(Wan), 0) FROM #FeeSlots WHERE TopSort <= 5);
                INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
                VALUES (
                    @SortFee, N'研发费用-财务', N'项目分布',
                    CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND(@Top5WanRule * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                    ROUND(@TotWan, 0), NULL, N'合计', @FeePg);
                SET @SortFee = @SortFee + 1;

                INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
                SELECT @SortFee + ROW_NUMBER() OVER (ORDER BY s.TopSort),
                       N'研发费用-财务', N'项目分布',
                       CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND(s.Wan * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                       ROUND(s.Wan, 0), NULL, s.Proj, @FeePg
                FROM #FeeSlots AS s;
                SET @SortFee = @SortFee + (SELECT COUNT(*) FROM #FeeSlots);

                DECLARE @OtherWan DECIMAL(18, 4) = (
                    SELECT ISNULL(SUM(p.Wan), 0)
                    FROM #ProjFee AS p
                    WHERE p.FeePg = @FeePg
                      AND NOT EXISTS (
                          SELECT 1 FROM #ProjConsumed AS c
                          WHERE c.FeePg = @FeePg AND c.Proj = p.Proj));

                IF @OtherWan > 0
                BEGIN
                    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
                    VALUES (
                        @SortFee, N'研发费用-财务', N'项目分布',
                        CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND(@OtherWan * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                        ROUND(@OtherWan, 0), NULL, N'其他', @FeePg);
                    SET @SortFee = @SortFee + 1;
                END

                DROP TABLE #FeeSlots;
                IF OBJECT_ID(N'tempdb..#PivotAssigned', N'U') IS NOT NULL DROP TABLE #PivotAssigned;
            END
            FETCH NEXT FROM pg INTO @FeePg;
        END
        CLOSE pg;
        DEALLOCATE pg;
    END

    /*======================================================================
      页2 研发价值分布 — 近四季折线 + Top8+其他+相干 金额
      折线：当季点本版 PVA 重算；前 3 季优先沿用上版锁板同 Label 的点（PVA_QuarterlyReportSummary）
    ======================================================================*/
    IF OBJECT_ID(N'tempdb..#ValDistQ', N'U') IS NOT NULL DROP TABLE #ValDistQ;
    CREATE TABLE #ValDistQ (
        Ord   TINYINT     NOT NULL PRIMARY KEY,
        Label NVARCHAR(20) NOT NULL,
        Ver   CHAR(6)     NOT NULL
    );

    DECLARE @ValDistQi TINYINT = 0;
    DECLARE @Qd DATE;
    DECLARE @Qy INT;
    DECLARE @Qn TINYINT;
    DECLARE @QEndMon TINYINT;
    DECLARE @ValDistQLabel NVARCHAR(20);
    DECLARE @ValDistQVer CHAR(6);
    WHILE @ValDistQi < 4
    BEGIN
        SET @Qd = DATEADD(QUARTER, -@ValDistQi, DATEFROMPARTS(@Year, @Mon, 1));
        SET @Qy = YEAR(@Qd);
        SET @Qn = (MONTH(@Qd) - 1) / 3 + 1;
        SET @QEndMon = @Qn * 3;
        SET @ValDistQLabel = N'Y' + RIGHT(CONVERT(NVARCHAR(4), @Qy), 2) + N'/Q' + CONVERT(NVARCHAR(1), @Qn);
        SET @ValDistQVer = CASE
            WHEN @ValDistQi = 0 THEN @VersionNo
            ELSE CONVERT(CHAR(6), FORMAT(DATEFROMPARTS(@Qy, @QEndMon, 1), N'yyyyMM'))
        END;
        INSERT INTO #ValDistQ (Ord, Label, Ver) VALUES (@ValDistQi, @ValDistQLabel, @ValDistQVer);
        SET @ValDistQi = @ValDistQi + 1;
    END;

    IF OBJECT_ID(N'tempdb..#ValDistFresh', N'U') IS NOT NULL DROP TABLE #ValDistFresh;
    CREATE TABLE #ValDistFresh (
        Ord    TINYINT NOT NULL,
        Label  NVARCHAR(20) NOT NULL,
        InvWan BIGINT    NOT NULL,
        OpoWan BIGINT    NOT NULL,
        WipWan BIGINT    NOT NULL,
        PRIMARY KEY (Ord)
    );

    INSERT INTO #ValDistFresh (Ord, Label, InvWan, OpoWan, WipWan)
    SELECT q.Ord,
           q.Label,
           ISNULL(inv.Wan, 0),
           ISNULL(opo.Wan, 0),
           ISNULL(wip.Wan, 0)
    FROM #ValDistQ q
    OUTER APPLY (
        SELECT CAST(ROUND(ISNULL(SUM(
            CASE
                WHEN (
                    (LTRIM(RTRIM(ISNULL(i.MaterialCategory, N''))) + N' ' + LTRIM(RTRIM(ISNULL(i.MaterialCategoryDesc, N'')))) LIKE N'%半成品%'
                    OR (LTRIM(RTRIM(ISNULL(i.MaterialCategory, N''))) + N' ' + LTRIM(RTRIM(ISNULL(i.MaterialCategoryDesc, N'')))) LIKE N'%成品%'
                    OR LTRIM(RTRIM(ISNULL(i.MaterialField, N''))) IN (N'500', N'501', N'503', N'506', N'562', N'563', N'260', N'262', N'263', N'264')
                ) THEN ISNULL(i.GroupTotalAmt, 0)
                ELSE 0
            END
        ), 0) / 10000.0, 0) AS BIGINT) AS Wan
        FROM dbo.PVA_RdInventory i WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), i.VersionNo))) = q.Ver
    ) inv
    OUTER APPLY (
        SELECT CAST(ROUND(ISNULL(SUM(
            ISNULL(
                NULLIF(o.LocalCurrencyTotalAmt, 0),
                ISNULL(o.OpenQty, 0) * ISNULL(o.NetPrice, 0) * ISNULL(NULLIF(o.LocalCurrencyRate, 0), 1)
            )
        ), 0) / 10000.0, 0) AS BIGINT) AS Wan
        FROM dbo.PVA_Opo o WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), o.VersionNo))) = q.Ver
    ) opo
    OUTER APPLY (
        SELECT CAST(ROUND((
            ISNULL((
                SELECT SUM(ISNULL(w.WipTotalAmt, 0))
                FROM dbo.PVA_Wip w WITH (NOLOCK)
                WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), w.VersionNo))) = q.Ver
            ), 0)
            + ISNULL((
                SELECT SUM(ISNULL(d.TotalActualCost, 0))
                FROM dbo.PVA_DoWip d WITH (NOLOCK)
                WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), d.VersionNo))) = q.Ver
            ), 0)
        ) / 10000.0, 0) AS BIGINT) AS Wan
    ) wip;

    DECLARE @PrevLockVer CHAR(6) = (
        SELECT MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_QuarterlyReportSummary WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) < LTRIM(RTRIM(@VersionNo)));

    IF OBJECT_ID(N'tempdb..#ValDistPrevPts', N'U') IS NOT NULL DROP TABLE #ValDistPrevPts;
    CREATE TABLE #ValDistPrevPts (
        Series NVARCHAR(20) NOT NULL,
        Label  NVARCHAR(20) NOT NULL,
        Wan    BIGINT       NOT NULL,
        PRIMARY KEY (Series, Label)
    );

    IF @PrevLockVer IS NOT NULL
    BEGIN
        ;WITH Src AS (
            SELECT
                CASE Title
                    WHEN N'折线图-库存' THEN N'库存'
                    WHEN N'折线图-OPO' THEN N'OPO'
                    WHEN N'折线图-WIP' THEN N'WIP'
                END AS Series,
                ValueText
            FROM dbo.PVA_QuarterlyReportSummary WITH (NOLOCK)
            WHERE VersionNo = @PrevLockVer
              AND PageTitle = N'研发价值分布'
              AND Title IN (N'折线图-库存', N'折线图-OPO', N'折线图-WIP')
        ),
        Parts AS (
            SELECT Series, LTRIM(RTRIM(s.value)) AS Part
            FROM Src
            CROSS APPLY STRING_SPLIT(ValueText, N';') AS s
            WHERE ValueText IS NOT NULL AND LTRIM(RTRIM(ValueText)) <> N''
        )
        INSERT INTO #ValDistPrevPts (Series, Label, Wan)
        SELECT Series,
               LTRIM(RTRIM(LEFT(Part, NULLIF(CHARINDEX(N':', Part), 0) - 1))),
               ISNULL(TRY_CONVERT(BIGINT, LTRIM(RTRIM(SUBSTRING(Part, CHARINDEX(N':', Part) + 1, 400)))), 0)
        FROM Parts
        WHERE CHARINDEX(N':', Part) > 0
          AND Series IS NOT NULL;
    END;

    IF OBJECT_ID(N'tempdb..#ValDistLine', N'U') IS NOT NULL DROP TABLE #ValDistLine;
    CREATE TABLE #ValDistLine (
        Ord    TINYINT NOT NULL,
        Label  NVARCHAR(20) NOT NULL,
        InvWan BIGINT    NOT NULL,
        OpoWan BIGINT    NOT NULL,
        WipWan BIGINT    NOT NULL,
        PRIMARY KEY (Ord)
    );

    INSERT INTO #ValDistLine (Ord, Label, InvWan, OpoWan, WipWan)
    SELECT f.Ord,
           f.Label,
           CASE
               WHEN f.Ord = 0 THEN f.InvWan
               ELSE COALESCE(pInv.Wan, f.InvWan)
           END,
           CASE
               WHEN f.Ord = 0 THEN f.OpoWan
               ELSE COALESCE(pOpo.Wan, f.OpoWan)
           END,
           CASE
               WHEN f.Ord = 0 THEN f.WipWan
               ELSE COALESCE(pWip.Wan, f.WipWan)
           END
    FROM #ValDistFresh f
    LEFT JOIN #ValDistPrevPts pInv ON pInv.Series = N'库存' AND pInv.Label = f.Label
    LEFT JOIN #ValDistPrevPts pOpo ON pOpo.Series = N'OPO' AND pOpo.Label = f.Label
    LEFT JOIN #ValDistPrevPts pWip ON pWip.Series = N'WIP' AND pWip.Label = f.Label;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1010, N'研发价值分布', N'折线图-库存',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), InvWan), N';') WITHIN GROUP (ORDER BY Ord) FROM #ValDistLine),
           NULL, NULL, NULL, NULL
    UNION ALL
    SELECT 1011, N'研发价值分布', N'折线图-OPO',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), OpoWan), N';') WITHIN GROUP (ORDER BY Ord) FROM #ValDistLine),
           NULL, NULL, NULL, NULL
    UNION ALL
    SELECT 1012, N'研发价值分布', N'折线图-WIP',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), WipWan), N';') WITHIN GROUP (ORDER BY Ord) FROM #ValDistLine),
           NULL, NULL, NULL, NULL;

    DECLARE @CurInvWan BIGINT = (
        SELECT CAST(ROUND(SUM(CASE WHEN StockKind = N'原材料' THEN 0 ELSE AmtYuan END) / 10000.0, 0) AS BIGINT) FROM #Inv);
    DECLARE @CurOpoWan BIGINT = (
        SELECT CAST(ROUND(ISNULL(SUM(
            ISNULL(
                NULLIF(LocalCurrencyTotalAmt, 0),
                ISNULL(OpenQty, 0) * ISNULL(NetPrice, 0) * ISNULL(NULLIF(LocalCurrencyRate, 0), 1)
            )
        ), 0) / 10000.0, 0) AS BIGINT)
        FROM dbo.PVA_Opo WITH (NOLOCK) WHERE @OpoVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = @OpoVer);
    DECLARE @CurWipWan BIGINT = (
        SELECT CAST(ROUND(
            (ISNULL((SELECT SUM(WipTotalAmt) FROM dbo.PVA_Wip WITH (NOLOCK) WHERE @WipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = @WipVer), 0)
            + ISNULL((SELECT SUM(TotalActualCost) FROM dbo.PVA_DoWip WITH (NOLOCK) WHERE @DoWipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = @DoWipVer), 0))
            / 10000.0, 0) AS BIGINT));

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    VALUES
        (1020, N'研发价值分布', N'合计-库存', CONVERT(NVARCHAR(20), @CurInvWan), @CurInvWan, NULL, NULL, NULL),
        (1021, N'研发价值分布', N'合计-OPO', CONVERT(NVARCHAR(20), @CurOpoWan), @CurOpoWan, NULL, NULL, NULL),
        (1022, N'研发价值分布', N'合计-WIP', CONVERT(NVARCHAR(20), @CurWipWan), @CurWipWan, NULL, NULL, NULL);

    /* 项目 Top8（扣相干/其他后，成研归其他）+ 其他 + 相干：库存+OPO+WIP；数量/交付说明仍手工 */
    IF OBJECT_ID(N'tempdb..#ValDistRaw', N'U') IS NOT NULL DROP TABLE #ValDistRaw;
    CREATE TABLE #ValDistRaw (
        ProjKey NVARCHAR(500) NOT NULL,
        InvWan  DECIMAL(18, 4) NOT NULL DEFAULT 0,
        OpoWan  DECIMAL(18, 4) NOT NULL DEFAULT 0,
        WipWan  DECIMAL(18, 4) NOT NULL DEFAULT 0
    );

    INSERT INTO #ValDistRaw (ProjKey, InvWan, OpoWan, WipWan)
    SELECT ProjKey, SUM(InvWan), SUM(OpoWan), SUM(WipWan)
    FROM (
        SELECT LTRIM(RTRIM(ProjName)) AS ProjKey,
               SUM(CASE WHEN StockKind = N'原材料' THEN 0 ELSE AmtYuan END) / 10000.0 AS InvWan,
               CAST(0 AS DECIMAL(18, 4)) AS OpoWan,
               CAST(0 AS DECIMAL(18, 4)) AS WipWan
        FROM #Inv
        GROUP BY LTRIM(RTRIM(ProjName))
        UNION ALL
        SELECT LTRIM(RTRIM(COALESCE(NULLIF(LTRIM(RTRIM(o.ProjectName)), N''), pr.ProjectName, N'NA'))),
               CAST(0 AS DECIMAL(18, 4)),
               SUM(ISNULL(
                   NULLIF(o.LocalCurrencyTotalAmt, 0),
                   ISNULL(o.OpenQty, 0) * ISNULL(o.NetPrice, 0) * ISNULL(NULLIF(o.LocalCurrencyRate, 0), 1)
               )) / 10000.0,
               CAST(0 AS DECIMAL(18, 4))
        FROM dbo.PVA_Opo o WITH (NOLOCK)
        OUTER APPLY (
            SELECT TOP (1) LTRIM(RTRIM(ProjectName)) AS ProjectName
            FROM dbo.PVA_Pr WITH (NOLOCK)
            WHERE MaterialNo = o.MaterialNo AND ProjectName IS NOT NULL
            ORDER BY OrderTime DESC
        ) pr
        WHERE @OpoVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), o.VersionNo))) = @OpoVer
        GROUP BY COALESCE(NULLIF(LTRIM(RTRIM(o.ProjectName)), N''), pr.ProjectName, N'NA')
        UNION ALL
        SELECT LTRIM(RTRIM(COALESCE(NULLIF(LTRIM(RTRIM(w.ProjectName)), N''), pl.ProjectName, N'其他'))),
               CAST(0 AS DECIMAL(18, 4)),
               CAST(0 AS DECIMAL(18, 4)),
               SUM(ISNULL(w.WipTotalAmt, 0)) / 10000.0
        FROM dbo.PVA_Wip w WITH (NOLOCK)
        OUTER APPLY (
            SELECT TOP (1) LTRIM(RTRIM(ProjectName)) AS ProjectName
            FROM dbo.PVA_ProjectList WITH (NOLOCK)
            WHERE ProjectNo = w.ProjectCode OR ProjectCode = w.ProjectCode
        ) pl
        WHERE @WipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), w.VersionNo))) = @WipVer
        GROUP BY COALESCE(NULLIF(LTRIM(RTRIM(w.ProjectName)), N''), pl.ProjectName, N'其他')
        UNION ALL
        SELECT LTRIM(RTRIM(COALESCE(NULLIF(LTRIM(RTRIM(p.ProjectName)), N''), N'其他'))),
               CAST(0 AS DECIMAL(18, 4)),
               CAST(0 AS DECIMAL(18, 4)),
               SUM(ISNULL(d.TotalActualCost, 0)) / 10000.0
        FROM dbo.PVA_DoWip d WITH (NOLOCK)
        OUTER APPLY (
            SELECT TOP (1) ProjectName
            FROM dbo.PVA_DoWipProject WITH (NOLOCK)
            WHERE MaterialGroup1 = d.MaterialGroup1
        ) p
        WHERE @DoWipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), d.VersionNo))) = @DoWipVer
        GROUP BY COALESCE(NULLIF(LTRIM(RTRIM(p.ProjectName)), N''), N'其他')
    ) AS u
    GROUP BY ProjKey;

    SELECT
        CASE
            WHEN ISNULL(lk.ListGroup, N'') = N'相干' OR r.ProjKey = N'相干' THEN N'相干'
            WHEN r.ProjKey LIKE N'成研%'
                OR r.ProjKey IN (N'其他', N'NA', N'')
                OR ISNULL(lk.ListGroup, N'其他') = N'其他' THEN N'其他'
            ELSE COALESCE(NULLIF(lk.CanonName, N''), r.ProjKey)
        END AS Proj,
        SUM(r.InvWan) AS InvWan,
        SUM(r.OpoWan) AS OpoWan,
        SUM(r.WipWan) AS WipWan,
        SUM(r.InvWan) + SUM(r.OpoWan) + SUM(r.WipWan) AS Tot
    INTO #ValDistAgg
    FROM #ValDistRaw r
    LEFT JOIN #ListKey lk ON lk.ProjectKey = r.ProjKey
    GROUP BY
        CASE
            WHEN ISNULL(lk.ListGroup, N'') = N'相干' OR r.ProjKey = N'相干' THEN N'相干'
            WHEN r.ProjKey LIKE N'成研%'
                OR r.ProjKey IN (N'其他', N'NA', N'')
                OR ISNULL(lk.ListGroup, N'其他') = N'其他' THEN N'其他'
            ELSE COALESCE(NULLIF(lk.CanonName, N''), r.ProjKey)
        END;

    SELECT *, ROW_NUMBER() OVER (ORDER BY Tot DESC) AS rn
    INTO #ValDistRank
    FROM #ValDistAgg
    WHERE Proj NOT IN (N'相干', N'其他');

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1100 + rn, N'研发价值分布', N'金额-库存', CONVERT(NVARCHAR(20), CAST(ROUND(InvWan, 0) AS BIGINT)), ROUND(InvWan, 0), NULL, Proj, NULL FROM #ValDistRank WHERE rn <= 8
    UNION ALL
    SELECT 1110 + rn, N'研发价值分布', N'金额-OPO', CONVERT(NVARCHAR(20), CAST(ROUND(OpoWan, 0) AS BIGINT)), ROUND(OpoWan, 0), NULL, Proj, NULL FROM #ValDistRank WHERE rn <= 8
    UNION ALL
    SELECT 1120 + rn, N'研发价值分布', N'金额-WIP', CONVERT(NVARCHAR(20), CAST(ROUND(WipWan, 0) AS BIGINT)), ROUND(WipWan, 0), NULL, Proj, NULL FROM #ValDistRank WHERE rn <= 8;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1180, N'研发价值分布', N'金额-库存',
           CONVERT(NVARCHAR(20), CAST(ROUND(SUM(InvWan), 0) AS BIGINT)), ROUND(SUM(InvWan), 0), NULL, N'其他', NULL
    FROM (
        SELECT InvWan FROM #ValDistAgg WHERE Proj = N'其他'
        UNION ALL
        SELECT InvWan FROM #ValDistRank WHERE rn > 8
    ) AS oth
    UNION ALL
    SELECT 1181, N'研发价值分布', N'金额-OPO',
           CONVERT(NVARCHAR(20), CAST(ROUND(SUM(OpoWan), 0) AS BIGINT)), ROUND(SUM(OpoWan), 0), NULL, N'其他', NULL
    FROM (
        SELECT OpoWan FROM #ValDistAgg WHERE Proj = N'其他'
        UNION ALL
        SELECT OpoWan FROM #ValDistRank WHERE rn > 8
    ) AS oth2
    UNION ALL
    SELECT 1182, N'研发价值分布', N'金额-WIP',
           CONVERT(NVARCHAR(20), CAST(ROUND(SUM(WipWan), 0) AS BIGINT)), ROUND(SUM(WipWan), 0), NULL, N'其他', NULL
    FROM (
        SELECT WipWan FROM #ValDistAgg WHERE Proj = N'其他'
        UNION ALL
        SELECT WipWan FROM #ValDistRank WHERE rn > 8
    ) AS oth3;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1190, N'研发价值分布', N'金额-库存',
           CONVERT(NVARCHAR(20), CAST(ROUND(InvWan, 0) AS BIGINT)), ROUND(InvWan, 0), NULL, N'相干', NULL
    FROM #ValDistAgg WHERE Proj = N'相干'
    UNION ALL
    SELECT 1191, N'研发价值分布', N'金额-OPO',
           CONVERT(NVARCHAR(20), CAST(ROUND(OpoWan, 0) AS BIGINT)), ROUND(OpoWan, 0), NULL, N'相干', NULL
    FROM #ValDistAgg WHERE Proj = N'相干'
    UNION ALL
    SELECT 1192, N'研发价值分布', N'金额-WIP',
           CONVERT(NVARCHAR(20), CAST(ROUND(WipWan, 0) AS BIGINT)), ROUND(WipWan, 0), NULL, N'相干', NULL
    FROM #ValDistAgg WHERE Proj = N'相干';

    /*======================================================================
      页3 研发价值-OPO — #OpoCat 物化后逐段 INSERT
    ======================================================================*/
    IF @OpoVer IS NOT NULL
    BEGIN
        SELECT
            ol.Proj,
            CASE
                WHEN ol.Cat IN (N'CHIP set', N'PIC') OR ol.MatDesc LIKE N'%PIC%' THEN N'CHIP set'
                WHEN ol.MatDesc LIKE N'%DSP%' OR ol.Cat LIKE N'%DSP%' THEN N'DSP套片'
                WHEN ol.Cat LIKE N'%电子%' OR ol.MatDesc LIKE N'%电子%' THEN N'电子'
                WHEN ol.MatDesc LIKE N'%REC-FA%' OR ol.MatDesc LIKE N'%MT-FA%' OR ol.MatDesc LIKE N'%MT FA%' THEN N'光无源-MT FA'
                WHEN ol.MatDesc LIKE N'%光无源组件%' THEN N'光无源-OB'
                WHEN ol.Cat LIKE N'%光无源%' OR ol.MatDesc LIKE N'%光无源%' THEN N'光无源-其他'
                WHEN ol.MatDesc LIKE N'%HOUSING%' OR ol.MatDesc LIKE N'%锻造产品外壳%' OR ol.MatDesc LIKE N'%锌/铝合金产品外壳%'
                    OR ol.MatDesc LIKE N'%HOUSING组装件%' THEN N'机构-Housing'
                WHEN ol.Cat = N'机构' OR ol.Cat LIKE N'%机构%' THEN N'机构-其他'
                WHEN ol.Cat = N'辅耗材' THEN N'机构-其他'
                ELSE N'电子'
            END AS DistCat,
            CASE WHEN (
                ol.Cat IN (N'CHIP set', N'PIC')
                OR ol.MatDesc LIKE N'%DSP%'
                OR ol.Cat LIKE N'%电子%'
            ) THEN N'策略' ELSE N'非策略' END AS Strat,
            ol.AmtYuan
        INTO #OpoCat
        FROM (
            SELECT
                COALESCE(NULLIF(LTRIM(RTRIM(o.ProjectName)), N''), pr.ProjectName, N'NA') AS Proj,
                o.Category AS Cat,
                o.MaterialDesc AS MatDesc,
                ISNULL(
                    NULLIF(o.LocalCurrencyTotalAmt, 0),
                    ISNULL(o.OpenQty, 0) * ISNULL(o.NetPrice, 0) * ISNULL(NULLIF(o.LocalCurrencyRate, 0), 1)
                ) AS AmtYuan
            FROM dbo.PVA_Opo AS o WITH (NOLOCK)
            OUTER APPLY (
                SELECT TOP (1) LTRIM(RTRIM(ProjectName)) AS ProjectName
                FROM dbo.PVA_Pr WITH (NOLOCK)
                WHERE MaterialNo = o.MaterialNo AND ProjectName IS NOT NULL
                ORDER BY OrderTime DESC
            ) pr
            WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), o.VersionNo))) = @OpoVer
        ) AS ol;

        DECLARE @OpoTotWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #OpoCat);

        INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
        SELECT 2000 + ROW_NUMBER() OVER (ORDER BY Wan DESC),
               N'研发价值-OPO', N'占比',
               CONVERT(NVARCHAR(10), CAST(ROUND(Wan * 100.0 / NULLIF(@OpoTotWan, 0), 0) AS INT)) + N'%',
               ROUND(Wan, 0), NULL, PieName, NULL
        FROM (
            SELECT CASE
                WHEN DistCat LIKE N'%光无源%' THEN N'光无源'
                WHEN DistCat LIKE N'%机构%' THEN N'机构'
                WHEN DistCat = N'DSP套片' THEN N'DSP套片'
                WHEN DistCat = N'CHIP set' THEN N'CHIP set'
                ELSE N'电子' END AS PieName,
                SUM(AmtYuan) / 10000.0 AS Wan
            FROM #OpoCat
            GROUP BY CASE
                WHEN DistCat LIKE N'%光无源%' THEN N'光无源'
                WHEN DistCat LIKE N'%机构%' THEN N'机构'
                WHEN DistCat = N'DSP套片' THEN N'DSP套片'
                WHEN DistCat = N'CHIP set' THEN N'CHIP set'
                ELSE N'电子' END
        ) AS Pie;

        DECLARE @StratWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #OpoCat WHERE Strat = N'策略');
        DECLARE @NonStratWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #OpoCat WHERE Strat = N'非策略');

        DECLARE @PriorOpoTotWan DECIMAL(18, 4) = 0;
        IF @PriorOpoVer IS NOT NULL
        BEGIN
            SELECT @PriorOpoTotWan = ISNULL(SUM(ISNULL(
                NULLIF(o.LocalCurrencyTotalAmt, 0),
                ISNULL(o.OpenQty, 0) * ISNULL(o.NetPrice, 0) * ISNULL(NULLIF(o.LocalCurrencyRate, 0), 1)
            )), 0) / 10000.0
            FROM dbo.PVA_Opo AS o WITH (NOLOCK)
            WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), o.VersionNo))) = @PriorOpoVer;
        END

        DECLARE @OpoChgPct INT = CASE
            WHEN @PriorOpoTotWan > 0
                THEN CAST(ROUND((@OpoTotWan - @PriorOpoTotWan) * 100.0 / @PriorOpoTotWan, 0) AS INT)
            ELSE 0 END;
        DECLARE @OpoVsPg NVARCHAR(10) = CASE WHEN @OpoChgPct >= 0 THEN N'上涨' ELSE N'下跌' END;
        DECLARE @OpoVsPctText NVARCHAR(20) = CONVERT(NVARCHAR(10), ABS(@OpoChgPct)) + N'%';

        INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
        VALUES
            (2010, N'研发价值-OPO', N'总金额', @OpoVsPctText, ROUND(@OpoTotWan, 0), @PriorQLabel, NULL, @OpoVsPg),
            (2011, N'研发价值-OPO', N'总金额', NULL, ROUND(@StratWan, 0), NULL, N'策略金额', NULL),
            (2012, N'研发价值-OPO', N'总金额', NULL, ROUND(@NonStratWan, 0), NULL, N'非策略金额', NULL);

        INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
        SELECT 2020 + ROW_NUMBER() OVER (PARTITION BY Strat ORDER BY Wan DESC),
               N'研发价值-OPO', N'主要分布',
               CASE WHEN ROW_NUMBER() OVER (PARTITION BY Strat ORDER BY Wan DESC) = 1
                    THEN CONVERT(NVARCHAR(10), CAST(ROUND(Wan * 100.0 / NULLIF(@OpoTotWan, 0), 0) AS INT)) + N'%'
                    ELSE NULL END,
               ROUND(Wan, 0), NULL, Strat, DistCat
        FROM (
            SELECT Strat, DistCat, SUM(AmtYuan) / 10000.0 AS Wan
            FROM #OpoCat
            GROUP BY Strat, DistCat
        ) AS d;

        ;WITH TopOpo AS (
            SELECT Proj, SUM(AmtYuan) / 10000.0 AS Wan,
                   ROW_NUMBER() OVER (ORDER BY SUM(AmtYuan) DESC) AS rn
            FROM #OpoCat
            WHERE Proj NOT IN (N'NA')
            GROUP BY Proj
        )
        INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
        SELECT 2040 + rn, N'研发价值-OPO', N'OPOTOP10', NULL, ROUND(Wan, 0), NULL, Proj, NULL
        FROM TopOpo
        WHERE rn <= 8
        UNION ALL
        SELECT 2049, N'研发价值-OPO', N'OPOTOP10', NULL, ROUND(SUM(Wan), 0), NULL, N'其他', NULL
        FROM TopOpo WHERE rn > 8
        UNION ALL
        SELECT 2050, N'研发价值-OPO', N'OPOTOP10', NULL, ROUND(Wan, 0), NULL, N'相干', NULL
        FROM TopOpo WHERE Proj = N'相干';
    END

    /*======================================================================
      页4 研发价值-原材料（#Raw）
    ======================================================================*/
    DECLARE @RawTotWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #Raw);
    DECLARE @RawLt1yWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan - AmtOver541), 0) / 10000.0 FROM #Raw);
    DECLARE @RawTotRounded BIGINT = CAST(ROUND(@RawTotWan, 0) AS BIGINT);
    DECLARE @RawLt1yPct INT = CASE WHEN @RawTotWan > 0 THEN CAST(ROUND(@RawLt1yWan * 100.0 / @RawTotWan, 0) AS INT) ELSE 0 END;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    VALUES
        (3000, N'研发价值-原材料', N'汇总', NULL, @RawTotRounded, NULL, N'TOTAL', NULL),
        (3001, N'研发价值-原材料', N'汇总', CONVERT(NVARCHAR(10), @RawLt1yPct) + N'%', NULL, NULL, N'<1年占比', NULL);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 3002 + CASE ConsumeRule WHEN N'无法消耗' THEN 0 WHEN N'缓慢消耗' THEN 1 ELSE 2 END,
           N'研发价值-原材料', N'汇总',
           CONVERT(NVARCHAR(10), CAST(ROUND(Wan * 100.0 / NULLIF(@RawTotWan, 0), 0) AS INT)) + N'%',
           ROUND(Wan, 0), NULL, ConsumeRule, NULL
    FROM (
        SELECT ConsumeRule, SUM(AmtYuan) / 10000.0 AS Wan
        FROM #Raw
        GROUP BY ConsumeRule
    ) AS RawRule;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 3010 + ROW_NUMBER() OVER (ORDER BY ConsumeRule, rn),
           N'研发价值-原材料', ConsumeRule, NULL, ROUND(Wan, 0), Rmk, ProjName, NULL
    FROM (
        SELECT ConsumeRule, ProjName, SUM(AmtYuan) / 10000.0 AS Wan,
               MAX(ConsumeRemark) AS Rmk,
               ROW_NUMBER() OVER (PARTITION BY ConsumeRule ORDER BY SUM(AmtYuan) DESC) AS rn
        FROM #Raw
        WHERE ConsumeRule IN (N'无法消耗', N'缓慢消耗')
        GROUP BY ConsumeRule, ProjName
    ) AS D
    WHERE (ConsumeRule = N'无法消耗' AND rn <= 7)
       OR (ConsumeRule = N'缓慢消耗' AND rn <= 6 AND ProjName <> N'相干');

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 3035, N'研发价值-原材料', N'缓慢消耗', NULL, ROUND(SUM(AmtYuan) / 10000.0, 0), NULL, N'相干', NULL
    FROM #Raw WHERE ConsumeRule = N'缓慢消耗' AND ProjName = N'相干';

    /*======================================================================
      页5 研发价值-成品&半成品（#Fg）
    ======================================================================*/
    DECLARE @FgTotWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #Fg);
    DECLARE @FgLt1yWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan - AmtOver541), 0) / 10000.0 FROM #Fg);
    DECLARE @FgTotRounded BIGINT = CAST(ROUND(@FgTotWan, 0) AS BIGINT);
    DECLARE @FgLt1yPct INT = CASE WHEN @FgTotWan > 0 THEN CAST(ROUND(@FgLt1yWan * 100.0 / @FgTotWan, 0) AS INT) ELSE 0 END;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    VALUES
        (4000, N'研发价值-成品&半成品', N'汇总', NULL, @FgTotRounded, NULL, N'总库存金额', NULL),
        (4001, N'研发价值-成品&半成品', N'汇总', CONVERT(NVARCHAR(10), @FgLt1yPct) + N'%', NULL, NULL, N'库龄<1年占比', NULL);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 4002 + CASE ConsumeRule WHEN N'无法消耗' THEN 0 WHEN N'缓慢消耗' THEN 1 ELSE 2 END,
           N'研发价值-成品&半成品', N'汇总',
           CONVERT(NVARCHAR(10), CAST(ROUND(Wan * 100.0 / NULLIF(@FgTotWan, 0), 0) AS INT)) + N'%',
           ROUND(Wan, 0), NULL, ConsumeRule, NULL
    FROM (
        SELECT ConsumeRule, SUM(AmtYuan) / 10000.0 AS Wan
        FROM #Fg
        GROUP BY ConsumeRule
    ) AS FgRule;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 4010 + ROW_NUMBER() OVER (ORDER BY ConsumeRule, rn),
           N'研发价值-成品&半成品', ConsumeRule,
           N'半成品:' + CONVERT(NVARCHAR(20), CAST(ROUND(SemiWan, 0) AS BIGINT))
           + N';成品:' + CONVERT(NVARCHAR(20), CAST(ROUND(FinWan, 0) AS BIGINT))
           + N';合计:' + CONVERT(NVARCHAR(20), CAST(ROUND(TotWan, 0) AS BIGINT)),
           ROUND(TotWan, 0), Rmk, ProjName, NULL
    FROM (
        SELECT ConsumeRule, ProjName,
               SUM(CASE WHEN StockKind = N'半成品' THEN AmtYuan ELSE 0 END) / 10000.0 AS SemiWan,
               SUM(CASE WHEN StockKind = N'成品' THEN AmtYuan ELSE 0 END) / 10000.0 AS FinWan,
               SUM(AmtYuan) / 10000.0 AS TotWan,
               MAX(ConsumeRemark) AS Rmk,
               ROW_NUMBER() OVER (PARTITION BY ConsumeRule ORDER BY SUM(AmtYuan) DESC) AS rn
        FROM #Fg
        WHERE ConsumeRule IN (N'无法消耗', N'缓慢消耗')
        GROUP BY ConsumeRule, ProjName
    ) AS FgD
    WHERE (ConsumeRule = N'无法消耗' AND rn <= 4)
       OR (ConsumeRule = N'缓慢消耗' AND rn <= 6 AND ProjName <> N'相干');

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 4033, N'研发价值-成品&半成品', N'缓慢消耗',
           N'半成品:' + CONVERT(NVARCHAR(20), CAST(ROUND(SUM(CASE WHEN StockKind = N'半成品' THEN AmtYuan ELSE 0 END) / 10000.0, 0) AS BIGINT))
           + N';成品:' + CONVERT(NVARCHAR(20), CAST(ROUND(SUM(CASE WHEN StockKind = N'成品' THEN AmtYuan ELSE 0 END) / 10000.0, 0) AS BIGINT))
           + N';合计:' + CONVERT(NVARCHAR(20), CAST(ROUND(SUM(AmtYuan) / 10000.0, 0) AS BIGINT)),
           ROUND(SUM(AmtYuan) / 10000.0, 0), NULL, N'相干', NULL
    FROM #Fg WHERE ConsumeRule = N'缓慢消耗' AND ProjName = N'相干';

    /*======================================================================
      页6 研发价值-WIP
    ======================================================================*/
    DECLARE @IcWipYuan DECIMAL(18,4) = (
        SELECT ISNULL(SUM(WipTotalAmt), 0) FROM dbo.PVA_Wip WITH (NOLOCK)
        WHERE @WipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = @WipVer);
    DECLARE @DoWipYuan DECIMAL(18,4) = (
        SELECT ISNULL(SUM(TotalActualCost), 0) FROM dbo.PVA_DoWip WITH (NOLOCK)
        WHERE @DoWipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = @DoWipVer);

    DECLARE @IcWipWanRounded BIGINT = CAST(ROUND(@IcWipYuan / 10000.0, 0) AS BIGINT);
    DECLARE @DoWipWanRounded BIGINT = CAST(ROUND(@DoWipYuan / 10000.0, 0) AS BIGINT);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    VALUES
        (5000, N'研发价值-WIP', N'汇总', CONVERT(NVARCHAR(20), @IcWipWanRounded), @IcWipWanRounded, NULL, N'iCord WIP总金额', NULL),
        (5001, N'研发价值-WIP', N'汇总', CONVERT(NVARCHAR(20), @DoWipWanRounded), @DoWipWanRounded, NULL, N'DO WIP总金额', NULL);

    ;WITH Ic AS (
        SELECT COALESCE(NULLIF(LTRIM(RTRIM(w.ProjectName)), N''), pl.ProjectName, N'其他') AS Proj,
               SUM(ISNULL(w.WipTotalAmt, 0)) / 10000.0 AS Wan
        FROM dbo.PVA_Wip w WITH (NOLOCK)
        OUTER APPLY (
            SELECT TOP (1) ProjectName FROM dbo.PVA_ProjectList WITH (NOLOCK)
            WHERE ProjectNo = w.ProjectCode OR ProjectCode = w.ProjectCode
        ) pl
        WHERE @WipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), w.VersionNo))) = @WipVer
        GROUP BY COALESCE(NULLIF(LTRIM(RTRIM(w.ProjectName)), N''), pl.ProjectName, N'其他')
    ),
    IcRank AS (
        SELECT *, ROW_NUMBER() OVER (ORDER BY Wan DESC) AS rn FROM Ic
    )
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 5010 + rn, N'研发价值-WIP', N'iCord WIP', CONVERT(NVARCHAR(20), CAST(ROUND(Wan, 0) AS BIGINT)), ROUND(Wan, 0), NULL, Proj, NULL
    FROM IcRank WHERE rn <= 7
    UNION ALL
    SELECT 5019, N'研发价值-WIP', N'iCord WIP', NULL, ROUND(SUM(Wan), 0), NULL, N'其他', NULL
    FROM IcRank WHERE rn > 7;

    ;WITH Do AS (
        SELECT COALESCE(p.ProjectName, N'其他') AS Proj,
               SUM(ISNULL(d.TotalActualCost, 0)) / 10000.0 AS Wan
        FROM dbo.PVA_DoWip d WITH (NOLOCK)
        OUTER APPLY (
            SELECT TOP (1) ProjectName FROM dbo.PVA_DoWipProject WITH (NOLOCK)
            WHERE MaterialGroup1 = d.MaterialGroup1
        ) p
        WHERE @DoWipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), d.VersionNo))) = @DoWipVer
        GROUP BY COALESCE(p.ProjectName, N'其他')
    ),
    DoRank AS (SELECT *, ROW_NUMBER() OVER (ORDER BY Wan DESC) AS rn FROM Do)
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 5020 + rn, N'研发价值-WIP', N'DO WIP', CONVERT(NVARCHAR(20), CAST(ROUND(Wan, 0) AS BIGINT)), ROUND(Wan, 0), NULL, Proj, NULL
    FROM DoRank WHERE rn <= 7
    UNION ALL
    SELECT 5029, N'研发价值-WIP', N'DO WIP', NULL, ROUND(SUM(Wan), 0), NULL, N'其他', NULL
    FROM DoRank WHERE rn > 7;

    /*----- 写回 dbo.PVA_QuarterlyReportSummary（与手工 INSERT 列序一致）+ 恢复人工 Reason -----*/
    UPDATE o
    SET Reason = k.Reason
    FROM #Out o
    INNER JOIN #KeepReason k
        ON k.PageTitle = o.PageTitle
       AND k.Title = o.Title
       AND ISNULL(k.ProjectName, N'') = ISNULL(o.ProjectName, N'')
       AND ISNULL(k.ProductGroup, N'') = ISNULL(o.ProductGroup, N'');

    INSERT INTO dbo.PVA_QuarterlyReportSummary (
        VersionNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup, SortNo, UploadTime
    )
    SELECT @VersionNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup, SortNo, GETDATE()
    FROM #Out
    ORDER BY SortNo;

    SELECT @VersionNo AS VersionNo,
           @@ROWCOUNT AS RowsInserted,
           @InvVer AS InvVersionUsed,
           @OpoVer AS OpoVersionUsed,
           @PriorVersionNo AS PriorVersionNo,
           @PriorOpoVer AS PriorOpoVersionUsed,
           @WipVer AS WipVersionUsed,
           @DoWipVer AS DoWipVersionUsed,
           @ConsumeVer AS ConsumeVersionUsed,
           @MonthRangeLabel AS MonthRangeLabel;
END;
GO
