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

  物耗：Title=物耗，PVA_RdConsume.VersionNo=@ConsumeVer，PeriodMonth 1..@MonthEnd（@MonthEnd 默认 VersionNo 末两位）。
  OPO 环比：@PriorVersionNo 默认上一季度末月；SortNo 2010 总金额行带 Reason=Qx、ProductGroup=上涨|下跌。

  数据源（VersionNo 均取 <= @VersionNo 的 MAX，与 PvaReportService 一致）：
    PVA_RdInventory, PVA_Opo, PVA_Wip, PVA_DoWip, PVA_RdConsume, PVA_ProjectBudget,
    PVA_ProjectList, PVA_Pr, PVA_DoWipProject

  人工维护字段（校验后可手改库内 Reason / 页面说明 / OPO备注）：
    - 原材料/成品 明细 Reason：默认带 ConsumeRemark，重跑时保留原 Reason（若已有）
    - 研发价值分布：页面说明、交付说明（数量列暂不自动）
    - OPO：备注

  用法：
    EXEC dbo.PVA_QuarterlyReportSummary_BuildFromPva
         @VersionNo = N'202609',
         @ReplaceExisting = 1;

  Target: ProjMTR
==============================================================================*/

SET NOCOUNT ON;
GO

IF OBJECT_ID(N'dbo.PVA_QR_FeeProductGroup', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_FeeProductGroup;
GO

CREATE FUNCTION dbo.PVA_QR_FeeProductGroup (@ProductGroup NVARCHAR(200))
RETURNS NVARCHAR(100)
AS
BEGIN
    DECLARE @pg NVARCHAR(200) = LTRIM(RTRIM(ISNULL(@ProductGroup, N'')));
    IF @pg = N'' OR @pg IN (N'NA', N'N/A') RETURN NULL;
    IF @pg = N'相干' RETURN NULL;
    IF @pg = N'成研' OR @pg LIKE N'成研%' RETURN N'预研&其他';
    IF @pg LIKE N'1.6T%' OR @pg LIKE N'0.8T%' OR @pg IN (N'1.6T', N'0.8T', N'1.6T/0.8T')
        RETURN N'1.6T&0.8T';
    IF @pg LIKE N'800G%' OR @pg LIKE N'AOC%' RETURN N'800G&AOC';
    IF @pg LIKE N'400G%' OR @pg LIKE N'200G%' RETURN N'400G&200G';
    IF @pg LIKE N'预研%' OR @pg LIKE N'其他%' RETURN N'预研&其他';
    RETURN N'预研&其他';
END;
GO

IF OBJECT_ID(N'dbo.PVA_QR_InvStockKind', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_InvStockKind;
GO

/* 与 PvaStockKind / 物料分类 对齐：原材料 | 半成品 | 成品 */
CREATE FUNCTION dbo.PVA_QR_InvStockKind (
    @MaterialCategory NVARCHAR(50),
    @MaterialCategoryDesc NVARCHAR(100),
    @MaterialField NVARCHAR(20)
)
RETURNS NVARCHAR(20)
AS
BEGIN
    DECLARE @c NVARCHAR(150) = LTRIM(RTRIM(ISNULL(@MaterialCategory, N'')))
        + N' ' + LTRIM(RTRIM(ISNULL(@MaterialCategoryDesc, N'')));
    IF @c LIKE N'%半成品%' RETURN N'半成品';
    IF @c LIKE N'%成品%' AND @c NOT LIKE N'%半%' RETURN N'成品';
    IF @c LIKE N'%原材料%' OR @c LIKE N'%原料%' RETURN N'原材料';
    DECLARE @mf NVARCHAR(20) = LTRIM(RTRIM(ISNULL(@MaterialField, N'')));
    IF @mf IN (N'500', N'501', N'503', N'506', N'562', N'563') RETURN N'成品';
    IF @mf IN (N'260', N'262', N'263', N'264') RETURN N'半成品';
    RETURN N'原材料';
END;
GO

IF OBJECT_ID(N'dbo.PVA_QR_LatestVersionAtOrBefore', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_LatestVersionAtOrBefore;
GO

CREATE FUNCTION dbo.PVA_QR_LatestVersionAtOrBefore (
    @TableName SYSNAME,
    @VersionNo CHAR(6)
)
RETURNS CHAR(6)
AS
BEGIN
    DECLARE @v CHAR(6);
    DECLARE @sql NVARCHAR(400) = N'
        SELECT @o = MAX(LTRIM(RTRIM(CONVERT(varchar(6), VersionNo))))
        FROM dbo.' + QUOTENAME(@TableName) + N'
        WHERE LTRIM(RTRIM(CONVERT(varchar(6), VersionNo))) <= @vn';
    EXEC sp_executesql @sql, N'@vn char(6), @o char(6) OUTPUT', @vn = @VersionNo, @o = @v OUTPUT;
    RETURN @v;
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

    DECLARE @InvVer CHAR(6) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_RdInventory', @VersionNo);
    DECLARE @OpoVer CHAR(6) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_Opo', @VersionNo);
    DECLARE @PriorOpoVer CHAR(6) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_Opo', @PriorVersionNo);
    DECLARE @WipVer CHAR(6) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_Wip', @VersionNo);
    DECLARE @DoWipVer CHAR(6) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_DoWip', @VersionNo);
    DECLARE @ConsumeVer CHAR(6) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_RdConsume', @VersionNo);

    IF @InvVer IS NULL THROW 50010, N'无 PVA_RdInventory 快照', 1;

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
        dbo.PVA_QR_InvStockKind(i.MaterialCategory, i.MaterialCategoryDesc, i.MaterialField) AS StockKind,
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
    DECLARE @TotalBudgetYuan DECIMAL(18, 4) = (
        SELECT ISNULL(SUM(ISNULL(BudgetAmt, 0)), 0)
        FROM dbo.PVA_ProjectBudget WITH (NOLOCK)
        WHERE BudgetYear = @BudgetYear
          AND ISNULL(ProductGroup, N'') <> N'相干'
    );
    DECLARE @TotalBudgetWan DECIMAL(18, 4) = @TotalBudgetYuan / 10000.0;
    DECLARE @TotalBudgetWanRounded BIGINT = CAST(ROUND(@TotalBudgetWan, 0) AS BIGINT);
    DECLARE @TotalBudgetWanText NVARCHAR(32) = CONVERT(NVARCHAR(32), @TotalBudgetWanRounded);

    DECLARE @ActualYuan DECIMAL(18, 4) = 0;
    IF @ConsumeVer IS NOT NULL
    BEGIN
        SELECT @ActualYuan = ISNULL(SUM(ISNULL(ReportCnyAmt, 0)), 0)
        FROM dbo.PVA_RdConsume WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = @ConsumeVer
          AND TRY_CONVERT(INT, LTRIM(RTRIM(PeriodMonth))) BETWEEN 1 AND @MonthEnd;
    END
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

    /* 四产品组：预算使用率 + 物耗万元（项目清单 ProductGroup4 → 报告四组） */
    ;WITH Cons AS (
        SELECT
            dbo.PVA_QR_FeeProductGroup(COALESCE(b.ProductGroup, pl.ProductGroup4)) AS FeePg,
            SUM(ISNULL(c.ReportCnyAmt, 0)) / 10000.0 AS Wan
        FROM dbo.PVA_RdConsume AS c WITH (NOLOCK)
        LEFT JOIN dbo.PVA_ProjectList AS pl WITH (NOLOCK)
            ON pl.ProjectName = c.MaintProjectName OR pl.ProjectCode = c.MaintProjectName
        LEFT JOIN dbo.PVA_ProjectBudget AS b WITH (NOLOCK)
            ON b.BudgetYear = @BudgetYear AND b.ProjectName = c.MaintProjectName
        WHERE @ConsumeVer IS NOT NULL
          AND LTRIM(RTRIM(CONVERT(VARCHAR(6), c.VersionNo))) = @ConsumeVer
          AND TRY_CONVERT(INT, LTRIM(RTRIM(c.PeriodMonth))) BETWEEN 1 AND @MonthEnd
        GROUP BY dbo.PVA_QR_FeeProductGroup(COALESCE(b.ProductGroup, pl.ProductGroup4))
    ),
    Bud AS (
        SELECT dbo.PVA_QR_FeeProductGroup(ProductGroup) AS FeePg,
               SUM(ISNULL(BudgetAmt, 0)) / 10000.0 AS BudWan
        FROM dbo.PVA_ProjectBudget WITH (NOLOCK)
        WHERE BudgetYear = @BudgetYear
        GROUP BY dbo.PVA_QR_FeeProductGroup(ProductGroup)
    ),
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
           ROUND(Wan, 0), NULL, FeePg, NULL
    FROM Pg;

    /* 项目分布：每组 TOP4 + 其他（物耗，MaintProjectName） */
    IF @ConsumeVer IS NOT NULL
    BEGIN
        SELECT
            dbo.PVA_QR_FeeProductGroup(COALESCE(b.ProductGroup, pl.ProductGroup4)) AS FeePg,
            LTRIM(RTRIM(ISNULL(c.MaintProjectName, N''))) AS Proj,
            SUM(ISNULL(c.ReportCnyAmt, 0)) / 10000.0 AS Wan
        INTO #ProjFee
        FROM dbo.PVA_RdConsume AS c WITH (NOLOCK)
        LEFT JOIN dbo.PVA_ProjectList AS pl WITH (NOLOCK)
            ON pl.ProjectName = c.MaintProjectName OR pl.ProjectCode = c.MaintProjectName
        LEFT JOIN dbo.PVA_ProjectBudget AS b WITH (NOLOCK)
            ON b.BudgetYear = @BudgetYear AND b.ProjectName = c.MaintProjectName
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), c.VersionNo))) = @ConsumeVer
          AND TRY_CONVERT(INT, LTRIM(RTRIM(c.PeriodMonth))) BETWEEN 1 AND @MonthEnd
          AND LTRIM(RTRIM(ISNULL(c.MaintProjectName, N''))) <> N''
        GROUP BY dbo.PVA_QR_FeeProductGroup(COALESCE(b.ProductGroup, pl.ProductGroup4)),
                 LTRIM(RTRIM(ISNULL(c.MaintProjectName, N'')));

        DECLARE @FeePg NVARCHAR(100);
        DECLARE @SortFee INT = 300;
        DECLARE pg CURSOR LOCAL FAST_FORWARD FOR
            SELECT DISTINCT FeePg FROM #ProjFee WHERE FeePg IS NOT NULL ORDER BY FeePg;
        OPEN pg;
        FETCH NEXT FROM pg INTO @FeePg;
        WHILE @@FETCH_STATUS = 0
        BEGIN
            DECLARE @TotWan DECIMAL(18, 4) = (SELECT SUM(Wan) FROM #ProjFee WHERE FeePg = @FeePg);
            DECLARE @Top4Wan DECIMAL(18, 4) = (
                SELECT SUM(Wan) FROM (
                    SELECT TOP (4) Wan FROM #ProjFee WHERE FeePg = @FeePg ORDER BY Wan DESC
                ) t);
            INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
            VALUES (
                @SortFee, N'研发费用-财务', N'项目分布',
                CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND(@Top4Wan * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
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

            IF @TotWan > ISNULL(@Top4Wan, 0)
            BEGIN
                INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
                VALUES (
                    @SortFee, N'研发费用-财务', N'项目分布',
                    CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND((@TotWan - @Top4Wan) * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                    ROUND(@TotWan - @Top4Wan, 0), NULL, N'其他', @FeePg);
                SET @SortFee = @SortFee + 1;
            END
            FETCH NEXT FROM pg INTO @FeePg;
        END
        CLOSE pg;
        DEALLOCATE pg;
    END

    /*======================================================================
      页2 研发价值分布 — 近四季折线 + Top8+其他+相干 金额
    ======================================================================*/
    DECLARE @Q0 CHAR(6) = @VersionNo;
    DECLARE @Q1 CHAR(6), @Q2 CHAR(6), @Q3 CHAR(6);
    SELECT @Q1 = MAX(v) FROM (VALUES (@VersionNo),
        (CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -3, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM'))),
        (CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -6, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM'))),
        (CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -9, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM')))
    ) AS t(v);

    ;WITH Qver AS (
        SELECT Label, Ver FROM (
            SELECT N'Y' + RIGHT(CONVERT(NVARCHAR(4), @Year), 2) + N'/Q' + CONVERT(NVARCHAR(1), (@Mon - 1) / 3 + 1) AS Label, @Q0 AS Ver
            UNION ALL SELECT N'Y' + RIGHT(CONVERT(NVARCHAR(4), YEAR(DATEADD(MONTH, -3, DATEFROMPARTS(@Year, @Mon, 1)))), 2)
                + N'/Q' + CONVERT(NVARCHAR(1), (MONTH(DATEADD(MONTH, -3, DATEFROMPARTS(@Year, @Mon, 1))) - 1) / 3 + 1),
                dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_RdInventory', CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -3, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM')))
            UNION ALL SELECT N'Y' + RIGHT(CONVERT(NVARCHAR(4), YEAR(DATEADD(MONTH, -6, DATEFROMPARTS(@Year, @Mon, 1)))), 2)
                + N'/Q' + CONVERT(NVARCHAR(1), (MONTH(DATEADD(MONTH, -6, DATEFROMPARTS(@Year, @Mon, 1))) - 1) / 3 + 1),
                dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_RdInventory', CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -6, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM')))
            UNION ALL SELECT N'Y' + RIGHT(CONVERT(NVARCHAR(4), YEAR(DATEADD(MONTH, -9, DATEFROMPARTS(@Year, @Mon, 1)))), 2)
                + N'/Q' + CONVERT(NVARCHAR(1), (MONTH(DATEADD(MONTH, -9, DATEFROMPARTS(@Year, @Mon, 1))) - 1) / 3 + 1),
                dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_RdInventory', CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -9, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM')))
        ) x
    ),
    LineInv AS (
        SELECT q.Label,
               CAST(ROUND(ISNULL(SUM(i.GroupTotalAmt), 0) / 10000.0, 0) AS BIGINT) AS Wan
        FROM Qver q
        LEFT JOIN dbo.PVA_RdInventory i WITH (NOLOCK)
            ON LTRIM(RTRIM(CONVERT(VARCHAR(6), i.VersionNo))) = q.Ver
        GROUP BY q.Label
    ),
    LineOpo AS (
        SELECT q.Label,
               CAST(ROUND(ISNULL(SUM(o.LocalCurrencyTotalAmt), 0) / 10000.0, 0) AS BIGINT) AS Wan
        FROM Qver q
        LEFT JOIN dbo.PVA_Opo o WITH (NOLOCK)
            ON LTRIM(RTRIM(CONVERT(VARCHAR(6), o.VersionNo))) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_Opo', q.Ver)
        GROUP BY q.Label
    ),
    DoWipByVer AS (
        SELECT LTRIM(RTRIM(CONVERT(VARCHAR(6), d.VersionNo))) AS Ver,
               SUM(ISNULL(d.TotalActualCost, 0)) AS DoAmt
        FROM dbo.PVA_DoWip d WITH (NOLOCK)
        GROUP BY LTRIM(RTRIM(CONVERT(VARCHAR(6), d.VersionNo)))
    ),
    LineWip AS (
        SELECT q.Label,
               CAST(ROUND(
                   (ISNULL(SUM(w.WipTotalAmt), 0)
                    + ISNULL(MAX(dw.DoAmt), 0)) / 10000.0, 0) AS BIGINT) AS Wan
        FROM Qver q
        LEFT JOIN dbo.PVA_Wip w WITH (NOLOCK)
            ON LTRIM(RTRIM(CONVERT(VARCHAR(6), w.VersionNo))) = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_Wip', q.Ver)
        LEFT JOIN DoWipByVer dw
            ON dw.Ver = dbo.PVA_QR_LatestVersionAtOrBefore(N'PVA_DoWip', q.Ver)
        GROUP BY q.Label, q.Ver
    )
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1010, N'研发价值分布', N'折线图-库存',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), Wan), N';') WITHIN GROUP (ORDER BY Label) FROM LineInv),
           NULL, NULL, NULL, NULL;
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1011, N'研发价值分布', N'折线图-OPO',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), Wan), N';') WITHIN GROUP (ORDER BY Label) FROM LineOpo),
           NULL, NULL, NULL, NULL;
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1012, N'研发价值分布', N'折线图-WIP',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), Wan), N';') WITHIN GROUP (ORDER BY Label) FROM LineWip),
           NULL, NULL, NULL, NULL;

    DECLARE @CurInvWan BIGINT = (SELECT CAST(ROUND(SUM(AmtYuan) / 10000.0, 0) AS BIGINT) FROM #Inv);
    DECLARE @CurOpoWan BIGINT = (
        SELECT CAST(ROUND(ISNULL(SUM(LocalCurrencyTotalAmt), 0) / 10000.0, 0) AS BIGINT)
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

    /* 项目 Top8（扣相干/其他后）+ 其他 + 相干：库存+OPO+WIP 分列 */
    ;WITH Pj AS (
        SELECT ProjName AS Proj,
               SUM(CASE WHEN StockKind = N'原材料' THEN 0 ELSE AmtYuan END) / 10000.0 AS InvWan,
               CAST(0 AS DECIMAL(18,4)) AS OpoWan,
               CAST(0 AS DECIMAL(18,4)) AS WipWan
        FROM #Inv
        WHERE ProjName NOT IN (N'NA', N'其他', N'相干')
        GROUP BY ProjName
        UNION ALL
        SELECT COALESCE(NULLIF(LTRIM(RTRIM(o.ProjectName)), N''), pr.ProjectName, N'NA'),
               CAST(0 AS DECIMAL(18, 4)),
               SUM(ISNULL(o.LocalCurrencyTotalAmt, 0)) / 10000.0,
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
    ),
    Agg AS (
        SELECT Proj,
               SUM(InvWan) AS InvWan,
               SUM(OpoWan) AS OpoWan,
               SUM(WipWan) AS WipWan,
               SUM(InvWan) + SUM(OpoWan) + SUM(WipWan) AS Tot
        FROM Pj
        GROUP BY Proj
    ),
    RankedV AS (
        SELECT *, ROW_NUMBER() OVER (ORDER BY Tot DESC) AS rn
        FROM Agg
        WHERE Proj NOT IN (N'NA', N'相干', N'其他')
    )
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1100 + rn, N'研发价值分布', N'金额-库存', CONVERT(NVARCHAR(20), CAST(ROUND(InvWan, 0) AS BIGINT)), ROUND(InvWan, 0), NULL, Proj, NULL FROM RankedV WHERE rn <= 8
    UNION ALL
    SELECT 1110 + rn, N'研发价值分布', N'金额-OPO', CONVERT(NVARCHAR(20), CAST(ROUND(OpoWan, 0) AS BIGINT)), ROUND(OpoWan, 0), NULL, Proj, NULL FROM RankedV WHERE rn <= 8
    UNION ALL
    SELECT 1120 + rn, N'研发价值分布', N'金额-WIP', CONVERT(NVARCHAR(20), CAST(ROUND(WipWan, 0) AS BIGINT)), ROUND(WipWan, 0), NULL, Proj, NULL FROM RankedV WHERE rn <= 8;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1180, N'研发价值分布', N'金额-OPO', NULL, ROUND(SUM(OpoWan), 0), NULL, N'其他', NULL
    FROM Agg WHERE Proj NOT IN (N'NA', N'相干') AND Proj NOT IN (SELECT Proj FROM RankedV WHERE rn <= 8);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1190, N'研发价值分布', N'金额-OPO', NULL, ROUND(ISNULL(SUM(OpoWan), SUM(InvWan)), 0), NULL, N'相干', NULL
    FROM Agg WHERE Proj = N'相干';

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
                ISNULL(o.LocalCurrencyTotalAmt, 0) AS AmtYuan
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
            SELECT @PriorOpoTotWan = ISNULL(SUM(ISNULL(o.LocalCurrencyTotalAmt, 0)), 0) / 10000.0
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
