IF OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary_BuildFromPva', N'P') IS NOT NULL
    DROP PROCEDURE dbo.PVA_QuarterlyReportSummary_BuildFromPva;
GO
CREATE PROCEDURE dbo.PVA_QuarterlyReportSummary_BuildFromPva
    @VersionNo       CHAR(6),           -- 鎶ュ憡鐗堟湰 YYYYMM锛堜笌 PVA 蹇収瀵归綈锛?
    @BudgetYear      INT          = NULL,
    @MonthEnd        TINYINT      = NULL,  -- 鐗╄€楃疮璁℃埅姝㈡湀锛涢粯璁?= 鐗堟湰鏈?
    @PriorVersionNo  CHAR(6)      = NULL,  -- OPO 鐜瘮瀵规瘮鐗堟湰涓婇檺 YYYYMM锛涢粯璁や笂涓€瀛ｅ害鏈湀锛?/6/9/12锛?
    @ReplaceExisting BIT          = 1
AS
BEGIN
    SET NOCOUNT ON;
    SET XACT_ABORT ON;

    IF @VersionNo IS NULL OR LEN(LTRIM(RTRIM(@VersionNo))) <> 6
        THROW 50001, N'@VersionNo 椤讳负 YYYYMM', 1;

    DECLARE @Year INT = TRY_CONVERT(INT, LEFT(@VersionNo, 4));
    DECLARE @Mon TINYINT = TRY_CONVERT(TINYINT, RIGHT(@VersionNo, 2));
    IF @Year IS NULL OR @Mon IS NULL OR @Mon < 1 OR @Mon > 12
        THROW 50002, N'@VersionNo 骞存湀鏃犳晥', 1;

    IF @BudgetYear IS NULL SET @BudgetYear = @Year;
    /* 鐗╄€楃疮璁℃湀锛氶粯璁?= @VersionNo 鏈袱浣嶏紙202610鈫?~10 鏈堬紱202601鈫掍粎 1 鏈堬級 */
    IF @MonthEnd IS NULL SET @MonthEnd = @Mon;
    IF @MonthEnd < 1 SET @MonthEnd = 1;
    IF @MonthEnd > 12 SET @MonthEnd = 12;

    IF @PriorVersionNo IS NULL
    BEGIN
        /* 鐜瘮鍩哄噯 = 涓婁竴鑷劧瀛ｅ害鏈湀锛?1 鏈堢増 鈫?9 鏈堬紝闈?10 鏈堬級 */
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
        THROW 50010, N'PVA_RdInventory 鏃犱笌 @VersionNo 涓€鑷寸殑鐗堟湰鏁版嵁', 1;

    DECLARE @MonthRangeLabel NVARCHAR(20) = N'1~' + CONVERT(NVARCHAR(2), @MonthEnd) + N'鏈?;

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

    /*----- 搴撳瓨琛岋細椤圭洰 + 娑堣€楄鍒?+ 鍒嗙被 + 閲戦锛堝厓锛?----*/
    SELECT
        i.MaterialNo,
        COALESCE(NULLIF(LTRIM(RTRIM(i.ProjectName)), N''), NULLIF(pr.ProjectName, N''), N'NA') AS ProjName,
        COALESCE(NULLIF(LTRIM(RTRIM(i.ConsumeRule)), N''),
            CASE
                WHEN NULLIF(pr.ProjectName, N'') IS NULL THEN N'鏃犳硶娑堣€?
                WHEN ISNULL(i.QtyOver541Days, 0) > 0 THEN N'缂撴參娑堣€?
                ELSE N'姝ｅ父娑堣€?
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

    SELECT * INTO #Raw FROM #Inv WHERE StockKind = N'鍘熸潗鏂?;
    SELECT * INTO #Fg FROM #Inv WHERE StockKind IN (N'鍗婃垚鍝?, N'鎴愬搧');

    /*======================================================================
      椤? 鐮斿彂璐圭敤-璐㈠姟 鈥?鍏堢畻鍐?INSERT锛圫ortNo 110~140銆?00+銆?00+锛?
    ======================================================================*/
    DECLARE @TotalBudgetYuan DECIMAL(18, 4) = (
        SELECT ISNULL(SUM(ISNULL(BudgetAmt, 0)), 0)
        FROM dbo.PVA_ProjectBudget WITH (NOLOCK)
        WHERE BudgetYear = @BudgetYear
          AND ISNULL(ProductGroup, N'') <> N'鐩稿共'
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
        (110, N'鐮斿彂璐圭敤-璐㈠姟', N'鎬婚绠?, @TotalBudgetWanText, @TotalBudgetWanRounded, NULL, NULL, NULL),
        (120, N'鐮斿彂璐圭敤-璐㈠姟', N'鐗╄€?, @ActualWanText, @ActualWanRounded, NULL, NULL, NULL),
        (130, N'鐮斿彂璐圭敤-璐㈠姟', N'浣跨敤鐜?, CONVERT(NVARCHAR(10), @UsagePct) + N'%', NULL, NULL, NULL, NULL),
        (140, N'鐮斿彂璐圭敤-璐㈠姟', N'鏍囧噯鍊?, CONVERT(NVARCHAR(10), @StdPct) + N'%', NULL, NULL, NULL, NULL);

    /* 鍥涗骇鍝佺粍锛氶绠椾娇鐢ㄧ巼 + 鐗╄€椾竾鍏冿紙椤圭洰娓呭崟 ProductGroup4 鈫?鎶ュ憡鍥涚粍锛?*/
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
        FROM (VALUES (N'1.6T&0.8T'), (N'800G&AOC'), (N'400G&200G'), (N'棰勭爺&鍏朵粬')) AS v(FeePg)
        LEFT JOIN Bud b ON b.FeePg = v.FeePg
        LEFT JOIN Cons c ON c.FeePg = v.FeePg
    )
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 200 + ROW_NUMBER() OVER (ORDER BY FeePg),
           N'鐮斿彂璐圭敤-璐㈠姟', N'棰勭畻浣跨敤鐜?,
           CONVERT(NVARCHAR(10), CASE WHEN BudWan > 0 THEN CAST(ROUND(Wan * 100.0 / BudWan, 0) AS INT) ELSE 0 END) + N'%',
           ROUND(Wan, 0), NULL, FeePg, NULL
    FROM Pg;

    /* 椤圭洰鍒嗗竷锛氭瘡缁?TOP4 + 鍏朵粬锛堢墿鑰楋紝MaintProjectName锛?*/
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
                @SortFee, N'鐮斿彂璐圭敤-璐㈠姟', N'椤圭洰鍒嗗竷',
                CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND(@Top4Wan * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                ROUND(@TotWan, 0), NULL, N'鍚堣', @FeePg);
            SET @SortFee = @SortFee + 1;

            INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
            SELECT @SortFee + ROW_NUMBER() OVER (ORDER BY Wan DESC),
                   N'鐮斿彂璐圭敤-璐㈠姟', N'椤圭洰鍒嗗竷',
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
                    @SortFee, N'鐮斿彂璐圭敤-璐㈠姟', N'椤圭洰鍒嗗竷',
                    CONVERT(NVARCHAR(10), CASE WHEN @TotWan > 0 THEN CAST(ROUND((@TotWan - @Top4Wan) * 100.0 / @TotWan, 0) AS INT) ELSE 0 END) + N'%',
                    ROUND(@TotWan - @Top4Wan, 0), NULL, N'鍏朵粬', @FeePg);
                SET @SortFee = @SortFee + 1;
            END
            FETCH NEXT FROM pg INTO @FeePg;
        END
        CLOSE pg;
        DEALLOCATE pg;
    END

    /*======================================================================
      椤? 鐮斿彂浠峰€煎垎甯?鈥?杩戝洓瀛ｆ姌绾?+ Top8+鍏朵粬+鐩稿共 閲戦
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
                CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -3, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM'))
            UNION ALL SELECT N'Y' + RIGHT(CONVERT(NVARCHAR(4), YEAR(DATEADD(MONTH, -6, DATEFROMPARTS(@Year, @Mon, 1)))), 2)
                + N'/Q' + CONVERT(NVARCHAR(1), (MONTH(DATEADD(MONTH, -6, DATEFROMPARTS(@Year, @Mon, 1))) - 1) / 3 + 1),
                CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -6, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM'))
            UNION ALL SELECT N'Y' + RIGHT(CONVERT(NVARCHAR(4), YEAR(DATEADD(MONTH, -9, DATEFROMPARTS(@Year, @Mon, 1)))), 2)
                + N'/Q' + CONVERT(NVARCHAR(1), (MONTH(DATEADD(MONTH, -9, DATEFROMPARTS(@Year, @Mon, 1))) - 1) / 3 + 1),
                CONVERT(CHAR(6), FORMAT(DATEADD(MONTH, -9, DATEFROMPARTS(@Year, @Mon, 1)), 'yyyyMM'))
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
            ON LTRIM(RTRIM(CONVERT(VARCHAR(6), o.VersionNo))) = q.Ver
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
            ON LTRIM(RTRIM(CONVERT(VARCHAR(6), w.VersionNo))) = q.Ver
        LEFT JOIN DoWipByVer dw
            ON dw.Ver = q.Ver
        GROUP BY q.Label, q.Ver
    )
    /* CTE 鍙兘璺熶竴鏉¤鍙ワ細涓夋潯鎶樼嚎鍚堝苟涓轰竴娆?INSERT */
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1010, N'鐮斿彂浠峰€煎垎甯?, N'鎶樼嚎鍥?搴撳瓨',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), Wan), N';') WITHIN GROUP (ORDER BY Label) FROM LineInv),
           NULL, NULL, NULL, NULL
    UNION ALL
    SELECT 1011, N'鐮斿彂浠峰€煎垎甯?, N'鎶樼嚎鍥?OPO',
           (SELECT STRING_AGG(Label + N':' + CONVERT(NVARCHAR(20), Wan), N';') WITHIN GROUP (ORDER BY Label) FROM LineOpo),
           NULL, NULL, NULL, NULL
    UNION ALL
    SELECT 1012, N'鐮斿彂浠峰€煎垎甯?, N'鎶樼嚎鍥?WIP',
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
        (1020, N'鐮斿彂浠峰€煎垎甯?, N'鍚堣-搴撳瓨', CONVERT(NVARCHAR(20), @CurInvWan), @CurInvWan, NULL, NULL, NULL),
        (1021, N'鐮斿彂浠峰€煎垎甯?, N'鍚堣-OPO', CONVERT(NVARCHAR(20), @CurOpoWan), @CurOpoWan, NULL, NULL, NULL),
        (1022, N'鐮斿彂浠峰€煎垎甯?, N'鍚堣-WIP', CONVERT(NVARCHAR(20), @CurWipWan), @CurWipWan, NULL, NULL, NULL);

    /* 椤圭洰 Top8锛堟墸鐩稿共/鍏朵粬鍚庯級+ 鍏朵粬 + 鐩稿共锛氬簱瀛?OPO+WIP 鍒嗗垪 */
    ;WITH Pj AS (
        SELECT ProjName AS Proj,
               SUM(CASE WHEN StockKind = N'鍘熸潗鏂? THEN 0 ELSE AmtYuan END) / 10000.0 AS InvWan,
               CAST(0 AS DECIMAL(18,4)) AS OpoWan,
               CAST(0 AS DECIMAL(18,4)) AS WipWan
        FROM #Inv
        WHERE ProjName NOT IN (N'NA', N'鍏朵粬', N'鐩稿共')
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
        WHERE Proj NOT IN (N'NA', N'鐩稿共', N'鍏朵粬')
    )
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1100 + rn, N'鐮斿彂浠峰€煎垎甯?, N'閲戦-搴撳瓨', CONVERT(NVARCHAR(20), CAST(ROUND(InvWan, 0) AS BIGINT)), ROUND(InvWan, 0), NULL, Proj, NULL FROM RankedV WHERE rn <= 8
    UNION ALL
    SELECT 1110 + rn, N'鐮斿彂浠峰€煎垎甯?, N'閲戦-OPO', CONVERT(NVARCHAR(20), CAST(ROUND(OpoWan, 0) AS BIGINT)), ROUND(OpoWan, 0), NULL, Proj, NULL FROM RankedV WHERE rn <= 8
    UNION ALL
    SELECT 1120 + rn, N'鐮斿彂浠峰€煎垎甯?, N'閲戦-WIP', CONVERT(NVARCHAR(20), CAST(ROUND(WipWan, 0) AS BIGINT)), ROUND(WipWan, 0), NULL, Proj, NULL FROM RankedV WHERE rn <= 8;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1180, N'鐮斿彂浠峰€煎垎甯?, N'閲戦-OPO', NULL, ROUND(SUM(OpoWan), 0), NULL, N'鍏朵粬', NULL
    FROM Agg WHERE Proj NOT IN (N'NA', N'鐩稿共') AND Proj NOT IN (SELECT Proj FROM RankedV WHERE rn <= 8);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 1190, N'鐮斿彂浠峰€煎垎甯?, N'閲戦-OPO', NULL, ROUND(ISNULL(SUM(OpoWan), SUM(InvWan)), 0), NULL, N'鐩稿共', NULL
    FROM Agg WHERE Proj = N'鐩稿共';

    /*======================================================================
      椤? 鐮斿彂浠峰€?OPO 鈥?#OpoCat 鐗╁寲鍚庨€愭 INSERT
    ======================================================================*/
    IF @OpoVer IS NOT NULL
    BEGIN
        SELECT
            ol.Proj,
            CASE
                WHEN ol.Cat IN (N'CHIP set', N'PIC') OR ol.MatDesc LIKE N'%PIC%' THEN N'CHIP set'
                WHEN ol.MatDesc LIKE N'%DSP%' OR ol.Cat LIKE N'%DSP%' THEN N'DSP濂楃墖'
                WHEN ol.Cat LIKE N'%鐢靛瓙%' OR ol.MatDesc LIKE N'%鐢靛瓙%' THEN N'鐢靛瓙'
                WHEN ol.MatDesc LIKE N'%REC-FA%' OR ol.MatDesc LIKE N'%MT-FA%' OR ol.MatDesc LIKE N'%MT FA%' THEN N'鍏夋棤婧?MT FA'
                WHEN ol.MatDesc LIKE N'%鍏夋棤婧愮粍浠?' THEN N'鍏夋棤婧?OB'
                WHEN ol.Cat LIKE N'%鍏夋棤婧?' OR ol.MatDesc LIKE N'%鍏夋棤婧?' THEN N'鍏夋棤婧?鍏朵粬'
                WHEN ol.MatDesc LIKE N'%HOUSING%' OR ol.MatDesc LIKE N'%閿婚€犱骇鍝佸澹?' OR ol.MatDesc LIKE N'%閿?閾濆悎閲戜骇鍝佸澹?'
                    OR ol.MatDesc LIKE N'%HOUSING缁勮浠?' THEN N'鏈烘瀯-Housing'
                WHEN ol.Cat = N'鏈烘瀯' OR ol.Cat LIKE N'%鏈烘瀯%' THEN N'鏈烘瀯-鍏朵粬'
                WHEN ol.Cat = N'杈呰€楁潗' THEN N'鏈烘瀯-鍏朵粬'
                ELSE N'鐢靛瓙'
            END AS DistCat,
            CASE WHEN (
                ol.Cat IN (N'CHIP set', N'PIC')
                OR ol.MatDesc LIKE N'%DSP%'
                OR ol.Cat LIKE N'%鐢靛瓙%'
            ) THEN N'绛栫暐' ELSE N'闈炵瓥鐣? END AS Strat,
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
               N'鐮斿彂浠峰€?OPO', N'鍗犳瘮',
               CONVERT(NVARCHAR(10), CAST(ROUND(Wan * 100.0 / NULLIF(@OpoTotWan, 0), 0) AS INT)) + N'%',
               ROUND(Wan, 0), NULL, PieName, NULL
        FROM (
            SELECT CASE
                WHEN DistCat LIKE N'%鍏夋棤婧?' THEN N'鍏夋棤婧?
                WHEN DistCat LIKE N'%鏈烘瀯%' THEN N'鏈烘瀯'
                WHEN DistCat = N'DSP濂楃墖' THEN N'DSP濂楃墖'
                WHEN DistCat = N'CHIP set' THEN N'CHIP set'
                ELSE N'鐢靛瓙' END AS PieName,
                SUM(AmtYuan) / 10000.0 AS Wan
            FROM #OpoCat
            GROUP BY CASE
                WHEN DistCat LIKE N'%鍏夋棤婧?' THEN N'鍏夋棤婧?
                WHEN DistCat LIKE N'%鏈烘瀯%' THEN N'鏈烘瀯'
                WHEN DistCat = N'DSP濂楃墖' THEN N'DSP濂楃墖'
                WHEN DistCat = N'CHIP set' THEN N'CHIP set'
                ELSE N'鐢靛瓙' END
        ) AS Pie;

        DECLARE @StratWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #OpoCat WHERE Strat = N'绛栫暐');
        DECLARE @NonStratWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #OpoCat WHERE Strat = N'闈炵瓥鐣?);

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
        DECLARE @OpoVsPg NVARCHAR(10) = CASE WHEN @OpoChgPct >= 0 THEN N'涓婃定' ELSE N'涓嬭穼' END;
        DECLARE @OpoVsPctText NVARCHAR(20) = CONVERT(NVARCHAR(10), ABS(@OpoChgPct)) + N'%';

        INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
        VALUES
            (2010, N'鐮斿彂浠峰€?OPO', N'鎬婚噾棰?, @OpoVsPctText, ROUND(@OpoTotWan, 0), @PriorQLabel, NULL, @OpoVsPg),
            (2011, N'鐮斿彂浠峰€?OPO', N'鎬婚噾棰?, NULL, ROUND(@StratWan, 0), NULL, N'绛栫暐閲戦', NULL),
            (2012, N'鐮斿彂浠峰€?OPO', N'鎬婚噾棰?, NULL, ROUND(@NonStratWan, 0), NULL, N'闈炵瓥鐣ラ噾棰?, NULL);

        INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
        SELECT 2020 + ROW_NUMBER() OVER (PARTITION BY Strat ORDER BY Wan DESC),
               N'鐮斿彂浠峰€?OPO', N'涓昏鍒嗗竷',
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
        SELECT 2040 + rn, N'鐮斿彂浠峰€?OPO', N'OPOTOP10', NULL, ROUND(Wan, 0), NULL, Proj, NULL
        FROM TopOpo
        WHERE rn <= 8
        UNION ALL
        SELECT 2049, N'鐮斿彂浠峰€?OPO', N'OPOTOP10', NULL, ROUND(SUM(Wan), 0), NULL, N'鍏朵粬', NULL
        FROM TopOpo WHERE rn > 8
        UNION ALL
        SELECT 2050, N'鐮斿彂浠峰€?OPO', N'OPOTOP10', NULL, ROUND(Wan, 0), NULL, N'鐩稿共', NULL
        FROM TopOpo WHERE Proj = N'鐩稿共';
    END

    /*======================================================================
      椤? 鐮斿彂浠峰€?鍘熸潗鏂欙紙#Raw锛?
    ======================================================================*/
    DECLARE @RawTotWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #Raw);
    DECLARE @RawLt1yWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan - AmtOver541), 0) / 10000.0 FROM #Raw);
    DECLARE @RawTotRounded BIGINT = CAST(ROUND(@RawTotWan, 0) AS BIGINT);
    DECLARE @RawLt1yPct INT = CASE WHEN @RawTotWan > 0 THEN CAST(ROUND(@RawLt1yWan * 100.0 / @RawTotWan, 0) AS INT) ELSE 0 END;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    VALUES
        (3000, N'鐮斿彂浠峰€?鍘熸潗鏂?, N'姹囨€?, NULL, @RawTotRounded, NULL, N'TOTAL', NULL),
        (3001, N'鐮斿彂浠峰€?鍘熸潗鏂?, N'姹囨€?, CONVERT(NVARCHAR(10), @RawLt1yPct) + N'%', NULL, NULL, N'<1骞村崰姣?, NULL);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 3002 + CASE ConsumeRule WHEN N'鏃犳硶娑堣€? THEN 0 WHEN N'缂撴參娑堣€? THEN 1 ELSE 2 END,
           N'鐮斿彂浠峰€?鍘熸潗鏂?, N'姹囨€?,
           CONVERT(NVARCHAR(10), CAST(ROUND(Wan * 100.0 / NULLIF(@RawTotWan, 0), 0) AS INT)) + N'%',
           ROUND(Wan, 0), NULL, ConsumeRule, NULL
    FROM (
        SELECT ConsumeRule, SUM(AmtYuan) / 10000.0 AS Wan
        FROM #Raw
        GROUP BY ConsumeRule
    ) AS RawRule;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 3010 + ROW_NUMBER() OVER (ORDER BY ConsumeRule, rn),
           N'鐮斿彂浠峰€?鍘熸潗鏂?, ConsumeRule, NULL, ROUND(Wan, 0), Rmk, ProjName, NULL
    FROM (
        SELECT ConsumeRule, ProjName, SUM(AmtYuan) / 10000.0 AS Wan,
               MAX(ConsumeRemark) AS Rmk,
               ROW_NUMBER() OVER (PARTITION BY ConsumeRule ORDER BY SUM(AmtYuan) DESC) AS rn
        FROM #Raw
        WHERE ConsumeRule IN (N'鏃犳硶娑堣€?, N'缂撴參娑堣€?)
        GROUP BY ConsumeRule, ProjName
    ) AS D
    WHERE (ConsumeRule = N'鏃犳硶娑堣€? AND rn <= 7)
       OR (ConsumeRule = N'缂撴參娑堣€? AND rn <= 6 AND ProjName <> N'鐩稿共');

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 3035, N'鐮斿彂浠峰€?鍘熸潗鏂?, N'缂撴參娑堣€?, NULL, ROUND(SUM(AmtYuan) / 10000.0, 0), NULL, N'鐩稿共', NULL
    FROM #Raw WHERE ConsumeRule = N'缂撴參娑堣€? AND ProjName = N'鐩稿共';

    /*======================================================================
      椤? 鐮斿彂浠峰€?鎴愬搧&鍗婃垚鍝侊紙#Fg锛?
    ======================================================================*/
    DECLARE @FgTotWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan), 0) / 10000.0 FROM #Fg);
    DECLARE @FgLt1yWan DECIMAL(18, 4) = (SELECT ISNULL(SUM(AmtYuan - AmtOver541), 0) / 10000.0 FROM #Fg);
    DECLARE @FgTotRounded BIGINT = CAST(ROUND(@FgTotWan, 0) AS BIGINT);
    DECLARE @FgLt1yPct INT = CASE WHEN @FgTotWan > 0 THEN CAST(ROUND(@FgLt1yWan * 100.0 / @FgTotWan, 0) AS INT) ELSE 0 END;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    VALUES
        (4000, N'鐮斿彂浠峰€?鎴愬搧&鍗婃垚鍝?, N'姹囨€?, NULL, @FgTotRounded, NULL, N'鎬诲簱瀛橀噾棰?, NULL),
        (4001, N'鐮斿彂浠峰€?鎴愬搧&鍗婃垚鍝?, N'姹囨€?, CONVERT(NVARCHAR(10), @FgLt1yPct) + N'%', NULL, NULL, N'搴撻緞<1骞村崰姣?, NULL);

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 4002 + CASE ConsumeRule WHEN N'鏃犳硶娑堣€? THEN 0 WHEN N'缂撴參娑堣€? THEN 1 ELSE 2 END,
           N'鐮斿彂浠峰€?鎴愬搧&鍗婃垚鍝?, N'姹囨€?,
           CONVERT(NVARCHAR(10), CAST(ROUND(Wan * 100.0 / NULLIF(@FgTotWan, 0), 0) AS INT)) + N'%',
           ROUND(Wan, 0), NULL, ConsumeRule, NULL
    FROM (
        SELECT ConsumeRule, SUM(AmtYuan) / 10000.0 AS Wan
        FROM #Fg
        GROUP BY ConsumeRule
    ) AS FgRule;

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 4010 + ROW_NUMBER() OVER (ORDER BY ConsumeRule, rn),
           N'鐮斿彂浠峰€?鎴愬搧&鍗婃垚鍝?, ConsumeRule,
           N'鍗婃垚鍝?' + CONVERT(NVARCHAR(20), CAST(ROUND(SemiWan, 0) AS BIGINT))
           + N';鎴愬搧:' + CONVERT(NVARCHAR(20), CAST(ROUND(FinWan, 0) AS BIGINT))
           + N';鍚堣:' + CONVERT(NVARCHAR(20), CAST(ROUND(TotWan, 0) AS BIGINT)),
           ROUND(TotWan, 0), Rmk, ProjName, NULL
    FROM (
        SELECT ConsumeRule, ProjName,
               SUM(CASE WHEN StockKind = N'鍗婃垚鍝? THEN AmtYuan ELSE 0 END) / 10000.0 AS SemiWan,
               SUM(CASE WHEN StockKind = N'鎴愬搧' THEN AmtYuan ELSE 0 END) / 10000.0 AS FinWan,
               SUM(AmtYuan) / 10000.0 AS TotWan,
               MAX(ConsumeRemark) AS Rmk,
               ROW_NUMBER() OVER (PARTITION BY ConsumeRule ORDER BY SUM(AmtYuan) DESC) AS rn
        FROM #Fg
        WHERE ConsumeRule IN (N'鏃犳硶娑堣€?, N'缂撴參娑堣€?)
        GROUP BY ConsumeRule, ProjName
    ) AS FgD
    WHERE (ConsumeRule = N'鏃犳硶娑堣€? AND rn <= 4)
       OR (ConsumeRule = N'缂撴參娑堣€? AND rn <= 6 AND ProjName <> N'鐩稿共');

    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 4033, N'鐮斿彂浠峰€?鎴愬搧&鍗婃垚鍝?, N'缂撴參娑堣€?,
           N'鍗婃垚鍝?' + CONVERT(NVARCHAR(20), CAST(ROUND(SUM(CASE WHEN StockKind = N'鍗婃垚鍝? THEN AmtYuan ELSE 0 END) / 10000.0, 0) AS BIGINT))
           + N';鎴愬搧:' + CONVERT(NVARCHAR(20), CAST(ROUND(SUM(CASE WHEN StockKind = N'鎴愬搧' THEN AmtYuan ELSE 0 END) / 10000.0, 0) AS BIGINT))
           + N';鍚堣:' + CONVERT(NVARCHAR(20), CAST(ROUND(SUM(AmtYuan) / 10000.0, 0) AS BIGINT)),
           ROUND(SUM(AmtYuan) / 10000.0, 0), NULL, N'鐩稿共', NULL
    FROM #Fg WHERE ConsumeRule = N'缂撴參娑堣€? AND ProjName = N'鐩稿共';

    /*======================================================================
      椤? 鐮斿彂浠峰€?WIP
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
        (5000, N'鐮斿彂浠峰€?WIP', N'姹囨€?, CONVERT(NVARCHAR(20), @IcWipWanRounded), @IcWipWanRounded, NULL, N'iCord WIP鎬婚噾棰?, NULL),
        (5001, N'鐮斿彂浠峰€?WIP', N'姹囨€?, CONVERT(NVARCHAR(20), @DoWipWanRounded), @DoWipWanRounded, NULL, N'DO WIP鎬婚噾棰?, NULL);

    ;WITH Ic AS (
        SELECT COALESCE(NULLIF(LTRIM(RTRIM(w.ProjectName)), N''), pl.ProjectName, N'鍏朵粬') AS Proj,
               SUM(ISNULL(w.WipTotalAmt, 0)) / 10000.0 AS Wan
        FROM dbo.PVA_Wip w WITH (NOLOCK)
        OUTER APPLY (
            SELECT TOP (1) ProjectName FROM dbo.PVA_ProjectList WITH (NOLOCK)
            WHERE ProjectNo = w.ProjectCode OR ProjectCode = w.ProjectCode
        ) pl
        WHERE @WipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), w.VersionNo))) = @WipVer
        GROUP BY COALESCE(NULLIF(LTRIM(RTRIM(w.ProjectName)), N''), pl.ProjectName, N'鍏朵粬')
    ),
    IcRank AS (
        SELECT *, ROW_NUMBER() OVER (ORDER BY Wan DESC) AS rn FROM Ic
    )
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 5010 + rn, N'鐮斿彂浠峰€?WIP', N'iCord WIP', CONVERT(NVARCHAR(20), CAST(ROUND(Wan, 0) AS BIGINT)), ROUND(Wan, 0), NULL, Proj, NULL
    FROM IcRank WHERE rn <= 7
    UNION ALL
    SELECT 5019, N'鐮斿彂浠峰€?WIP', N'iCord WIP', NULL, ROUND(SUM(Wan), 0), NULL, N'鍏朵粬', NULL
    FROM IcRank WHERE rn > 7;

    ;WITH Do AS (
        SELECT COALESCE(p.ProjectName, N'鍏朵粬') AS Proj,
               SUM(ISNULL(d.TotalActualCost, 0)) / 10000.0 AS Wan
        FROM dbo.PVA_DoWip d WITH (NOLOCK)
        OUTER APPLY (
            SELECT TOP (1) ProjectName FROM dbo.PVA_DoWipProject WITH (NOLOCK)
            WHERE MaterialGroup1 = d.MaterialGroup1
        ) p
        WHERE @DoWipVer IS NOT NULL AND LTRIM(RTRIM(CONVERT(VARCHAR(6), d.VersionNo))) = @DoWipVer
        GROUP BY COALESCE(p.ProjectName, N'鍏朵粬')
    ),
    DoRank AS (SELECT *, ROW_NUMBER() OVER (ORDER BY Wan DESC) AS rn FROM Do)
    INSERT INTO #Out (SortNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup)
    SELECT 5020 + rn, N'鐮斿彂浠峰€?WIP', N'DO WIP', CONVERT(NVARCHAR(20), CAST(ROUND(Wan, 0) AS BIGINT)), ROUND(Wan, 0), NULL, Proj, NULL
    FROM DoRank WHERE rn <= 7
    UNION ALL
    SELECT 5029, N'鐮斿彂浠峰€?WIP', N'DO WIP', NULL, ROUND(SUM(Wan), 0), NULL, N'鍏朵粬', NULL
    FROM DoRank WHERE rn > 7;

    /*----- 鍐欏洖 dbo.PVA_QuarterlyReportSummary锛堜笌鎵嬪伐 INSERT 鍒楀簭涓€鑷达級+ 鎭㈠浜哄伐 Reason -----*/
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

