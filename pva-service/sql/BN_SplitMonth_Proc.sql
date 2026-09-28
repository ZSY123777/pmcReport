-- 拆月成周：按 UploadUser 隔离；UPDATE 月列→第4周 + INSERT 前三周空
-- 投产计划/需求汇总须在 Excel 中先拆周并上传；Java 校验通过后本过程主要拆 RD/到料（投产/需求汇总无月列时自动跳过）
-- @Week1~@Week4 由 Java BnMonthWeekSplitter 传入（含反引号 `，如 7/1`7/7）；与此前验证通过的 6 参数版本一致
-- BN_WeekLabelsForMonth 仅作 sqlcmd 手测/校验，正常拆月走 Java 传参
-- 升级请手动执行本脚本（CREATE OR ALTER）；服务启动不会自动重跑

CREATE OR ALTER FUNCTION dbo.BN_WeekRangeLabel(
    @MonthNo   INT,
    @DayStart  INT,
    @DayEnd    INT)
RETURNS NVARCHAR(80)
AS
BEGIN
    IF @DayStart > @DayEnd SET @DayEnd = @DayStart;
    RETURN CAST(@MonthNo AS NVARCHAR(2)) + N'/'
         + CAST(@DayStart AS NVARCHAR(2)) + NCHAR(96)
         + CAST(@MonthNo AS NVARCHAR(2)) + N'/' + CAST(@DayEnd AS NVARCHAR(2));
END;
GO

CREATE OR ALTER FUNCTION dbo.BN_WeekLabelsForMonth(@MonthLabel NVARCHAR(80))
RETURNS @Weeks TABLE (WeekNo INT NOT NULL, WeekLabel NVARCHAR(80) NOT NULL)
AS
BEGIN
    DECLARE @mo INT = NULL;
    DECLARE @yy INT = NULL;
    DECLARE @lastDay INT;
    DECLARE @pos INT = CHARINDEX(NCHAR(26376), @MonthLabel); /* 月 */

    IF @pos > 1
    BEGIN
        SET @mo = TRY_CAST(LTRIM(RTRIM(LEFT(@MonthLabel, @pos - 1))) AS INT);
        SET @yy = TRY_CAST(LTRIM(RTRIM(SUBSTRING(@MonthLabel, @pos + 1, 80))) AS INT);
        IF @yy IS NOT NULL AND @yy < 100 SET @yy = 2000 + @yy;
    END;

    IF @mo IS NULL OR @yy IS NULL OR @mo NOT BETWEEN 1 AND 12
        RETURN;

    SET @lastDay = DAY(EOMONTH(DATEFROMPARTS(@yy, @mo, 1)));

    INSERT INTO @Weeks (WeekNo, WeekLabel) VALUES
        (1, dbo.BN_WeekRangeLabel(@mo, 1, CASE WHEN 7 > @lastDay THEN @lastDay ELSE 7 END)),
        (2, dbo.BN_WeekRangeLabel(@mo, 8, CASE WHEN 14 > @lastDay THEN @lastDay ELSE 14 END)),
        (3, dbo.BN_WeekRangeLabel(@mo, 15, CASE WHEN 21 > @lastDay THEN @lastDay ELSE 21 END)),
        (4, dbo.BN_WeekRangeLabel(@mo, 22, @lastDay));
    RETURN;
END;
GO

CREATE OR ALTER PROCEDURE dbo.BN_SplitMonthForUser
    @UploadUser   NVARCHAR(80),
    @MonthLabel   NVARCHAR(80),
    @Week1        NVARCHAR(80),
    @Week2        NVARCHAR(80),
    @Week3        NVARCHAR(80),
    @Week4        NVARCHAR(80)
AS
BEGIN
    SET NOCOUNT ON;
    SET XACT_ABORT ON;

    DECLARE @MonthCol INT = NULL;
    DECLARE @ActiveBatchId BIGINT = 0;
    DECLARE @Col INT = NULL;

    IF @Week1 IS NULL OR @Week2 IS NULL OR @Week3 IS NULL OR @Week4 IS NULL
       OR CHARINDEX(NCHAR(96), @Week1) = 0 OR CHARINDEX(NCHAR(96), @Week2) = 0
       OR CHARINDEX(NCHAR(96), @Week3) = 0 OR CHARINDEX(NCHAR(96), @Week4) = 0
    BEGIN
        RAISERROR(N'周标签须含区间分隔符（`），请由服务端 BnMonthWeekSplitter 生成后传入', 16, 1);
        RETURN;
    END;

    IF OBJECT_ID(N'dbo.BN_ImportActive', N'U') IS NOT NULL
        SELECT @ActiveBatchId = COALESCE(ActiveBatchId, 0)
        FROM dbo.BN_ImportActive WHERE UploadUser = @UploadUser;

    BEGIN TRANSACTION;
    BEGIN TRY
        SELECT TOP 1 @MonthCol = PeriodColNo
        FROM dbo.BN_ProdPlan
        WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel AND PeriodColNo IS NOT NULL
        ORDER BY PeriodColNo;

        IF @MonthCol IS NULL
            SELECT TOP 1 @MonthCol = PeriodColNo
            FROM dbo.BN_RdDemand
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel AND PeriodColNo IS NOT NULL
            ORDER BY PeriodColNo;

        IF @MonthCol IS NULL
            SELECT TOP 1 @MonthCol = PeriodColNo
            FROM dbo.BN_ArrivalPlan
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel AND PeriodColNo IS NOT NULL
            ORDER BY PeriodColNo;

        IF @MonthCol IS NULL
            SELECT TOP 1 @MonthCol = PeriodColNo
            FROM dbo.BN_DemandSummary_Column
            WHERE PeriodLabel = @MonthLabel AND PeriodColNo IS NOT NULL
            ORDER BY PeriodColNo;

        IF @MonthCol IS NULL
        BEGIN
            RAISERROR(N'未找到月份列：%s（用户 %s）', 16, 1, @MonthLabel, @UploadUser);
            RETURN;
        END;

        /* 投产/RD/到货：按 UploadUser+ImportBatchId 隔离，PeriodColNo 无全局唯一约束，可一次 CASE UPDATE */

        /* ---------- BN_ProdPlan ---------- */
        SET @Col = NULL;
        SELECT TOP 1 @Col = PeriodColNo
        FROM dbo.BN_ProdPlan
        WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel AND PeriodColNo IS NOT NULL
        ORDER BY PeriodColNo;

        IF @Col IS NOT NULL
        BEGIN
            IF OBJECT_ID(N'tempdb..#bn_split_pp') IS NOT NULL DROP TABLE #bn_split_pp;
            SELECT RowNo, Factory, ModelName, ProcessStage
            INTO #bn_split_pp
            FROM dbo.BN_ProdPlan
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel;

            /* 同批同 RowNo 若已有四周列（Excel 预填 /4 或重复拆月），先删再拆，避免中间周残留数量 */
            DELETE FROM dbo.BN_ProdPlan
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId
              AND PeriodLabel IN (@Week1, @Week2, @Week3, @Week4)
              AND RowNo IN (SELECT RowNo FROM #bn_split_pp);

            UPDATE dbo.BN_ProdPlan WITH (ROWLOCK)
            SET PeriodLabel = CASE WHEN PeriodLabel = @MonthLabel THEN @Week4 ELSE PeriodLabel END,
                PeriodColNo = CASE
                    WHEN PeriodLabel = @MonthLabel THEN @Col + 3
                    WHEN PeriodColNo > @Col THEN PeriodColNo + 3
                    ELSE PeriodColNo END
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId
              AND (PeriodLabel = @MonthLabel OR PeriodColNo > @Col);

            INSERT INTO dbo.BN_ProdPlan (UploadUser, RowNo, PeriodLabel, PeriodColNo, QtyValue, Factory, ModelName,
                    ProcessStage, ImportBatchId, SheetTitle, Remark, ProjectAux, PeriodRow1Caption, PeriodRow2Caption, PeriodRow3Caption)
            SELECT @UploadUser, pp.RowNo, @Week1, @Col, NULL, pp.Factory, pp.ModelName, pp.ProcessStage, @ActiveBatchId,
                    m.SheetTitle, m.Remark, m.ProjectAux, m.PeriodRow1Caption, m.PeriodRow2Caption, m.PeriodRow3Caption
            FROM #bn_split_pp pp
            OUTER APPLY (
                SELECT TOP 1 SheetTitle, Remark, ProjectAux, PeriodRow1Caption, PeriodRow2Caption, PeriodRow3Caption
                FROM dbo.BN_ProdPlan p
                WHERE p.UploadUser = @UploadUser AND p.ImportBatchId = @ActiveBatchId AND p.RowNo = pp.RowNo
                ORDER BY p.Id
            ) m
            UNION ALL
            SELECT @UploadUser, pp.RowNo, @Week2, @Col + 1, NULL, pp.Factory, pp.ModelName, pp.ProcessStage, @ActiveBatchId,
                    m.SheetTitle, m.Remark, m.ProjectAux, m.PeriodRow1Caption, m.PeriodRow2Caption, m.PeriodRow3Caption
            FROM #bn_split_pp pp
            OUTER APPLY (
                SELECT TOP 1 SheetTitle, Remark, ProjectAux, PeriodRow1Caption, PeriodRow2Caption, PeriodRow3Caption
                FROM dbo.BN_ProdPlan p
                WHERE p.UploadUser = @UploadUser AND p.ImportBatchId = @ActiveBatchId AND p.RowNo = pp.RowNo
                ORDER BY p.Id
            ) m
            UNION ALL
            SELECT @UploadUser, pp.RowNo, @Week3, @Col + 2, NULL, pp.Factory, pp.ModelName, pp.ProcessStage, @ActiveBatchId,
                    m.SheetTitle, m.Remark, m.ProjectAux, m.PeriodRow1Caption, m.PeriodRow2Caption, m.PeriodRow3Caption
            FROM #bn_split_pp pp
            OUTER APPLY (
                SELECT TOP 1 SheetTitle, Remark, ProjectAux, PeriodRow1Caption, PeriodRow2Caption, PeriodRow3Caption
                FROM dbo.BN_ProdPlan p
                WHERE p.UploadUser = @UploadUser AND p.ImportBatchId = @ActiveBatchId AND p.RowNo = pp.RowNo
                ORDER BY p.Id
            ) m;

            DROP TABLE #bn_split_pp;
        END;

        /* ---------- BN_RdDemand ---------- */
        SET @Col = NULL;
        SELECT TOP 1 @Col = PeriodColNo
        FROM dbo.BN_RdDemand
        WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel AND PeriodColNo IS NOT NULL
        ORDER BY PeriodColNo;

        IF @Col IS NOT NULL
        BEGIN
            IF OBJECT_ID(N'tempdb..#bn_split_rd') IS NOT NULL DROP TABLE #bn_split_rd;
            SELECT RowNo, ModelName, BomMaterialNo, VersionRev
            INTO #bn_split_rd
            FROM dbo.BN_RdDemand
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel;

            DELETE FROM dbo.BN_RdDemand
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId
              AND PeriodLabel IN (@Week1, @Week2, @Week3, @Week4)
              AND RowNo IN (SELECT RowNo FROM #bn_split_rd);

            UPDATE dbo.BN_RdDemand WITH (ROWLOCK)
            SET PeriodLabel = CASE WHEN PeriodLabel = @MonthLabel THEN @Week4 ELSE PeriodLabel END,
                PeriodColNo = CASE
                    WHEN PeriodLabel = @MonthLabel THEN @Col + 3
                    WHEN PeriodColNo > @Col THEN PeriodColNo + 3
                    ELSE PeriodColNo END
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId
              AND (PeriodLabel = @MonthLabel OR PeriodColNo > @Col);

            INSERT INTO dbo.BN_RdDemand (UploadUser, RowNo, PeriodLabel, PeriodColNo, QtyValue, ModelName, BomMaterialNo, VersionRev, ImportBatchId)
            SELECT @UploadUser, RowNo, @Week1, @Col, NULL, ModelName, BomMaterialNo, VersionRev, @ActiveBatchId FROM #bn_split_rd
            UNION ALL
            SELECT @UploadUser, RowNo, @Week2, @Col + 1, NULL, ModelName, BomMaterialNo, VersionRev, @ActiveBatchId FROM #bn_split_rd
            UNION ALL
            SELECT @UploadUser, RowNo, @Week3, @Col + 2, NULL, ModelName, BomMaterialNo, VersionRev, @ActiveBatchId FROM #bn_split_rd;

            DROP TABLE #bn_split_rd;
        END;

        /* ---------- BN_ArrivalPlan ---------- */
        SET @Col = NULL;
        SELECT TOP 1 @Col = PeriodColNo
        FROM dbo.BN_ArrivalPlan
        WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel AND PeriodColNo IS NOT NULL
        ORDER BY PeriodColNo;

        IF @Col IS NOT NULL
        BEGIN
            IF OBJECT_ID(N'tempdb..#bn_split_ap') IS NOT NULL DROP TABLE #bn_split_ap;
            SELECT RowNo, MaterialNo INTO #bn_split_ap
            FROM dbo.BN_ArrivalPlan
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId AND PeriodLabel = @MonthLabel;

            DELETE FROM dbo.BN_ArrivalPlan
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId
              AND PeriodLabel IN (@Week1, @Week2, @Week3, @Week4)
              AND RowNo IN (SELECT RowNo FROM #bn_split_ap);

            UPDATE dbo.BN_ArrivalPlan WITH (ROWLOCK)
            SET PeriodLabel = CASE WHEN PeriodLabel = @MonthLabel THEN @Week4 ELSE PeriodLabel END,
                PeriodColNo = CASE
                    WHEN PeriodLabel = @MonthLabel THEN @Col + 3
                    WHEN PeriodColNo > @Col THEN PeriodColNo + 3
                    ELSE PeriodColNo END
            WHERE UploadUser = @UploadUser AND ImportBatchId = @ActiveBatchId
              AND (PeriodLabel = @MonthLabel OR PeriodColNo > @Col);

            INSERT INTO dbo.BN_ArrivalPlan (UploadUser, RowNo, PeriodLabel, PeriodColNo, QtyValue, MaterialNo, ImportBatchId)
            SELECT @UploadUser, RowNo, @Week1, @Col, NULL, MaterialNo, @ActiveBatchId FROM #bn_split_ap
            UNION ALL
            SELECT @UploadUser, RowNo, @Week2, @Col + 1, NULL, MaterialNo, @ActiveBatchId FROM #bn_split_ap
            UNION ALL
            SELECT @UploadUser, RowNo, @Week3, @Col + 2, NULL, MaterialNo, @ActiveBatchId FROM #bn_split_ap;

            DROP TABLE #bn_split_ap;
        END;

        /* ---------- 需求汇总列（PK=PeriodGroup+PeriodColNo；列元数据全局一份，拆月须串行） ---------- */
        IF OBJECT_ID(N'dbo.BN_DemandSummary_Column', N'U') IS NOT NULL
           AND EXISTS (SELECT 1 FROM dbo.BN_DemandSummary_Column WHERE PeriodLabel = @MonthLabel)
        BEGIN
            DECLARE @DscLock INT;
            EXEC @DscLock = sp_getapplock
                @Resource = N'BN_DemandSummary_Column_Split',
                @LockMode = N'Exclusive',
                @LockOwner = N'Session',
                @LockTimeout = 60000;
            IF @DscLock < 0
            BEGIN
                RAISERROR(N'需求汇总列正在被其他用户拆月，请稍后重试', 16, 1);
                RETURN;
            END;

            IF OBJECT_ID(N'tempdb..#bn_split_dsc') IS NOT NULL DROP TABLE #bn_split_dsc;
            SELECT PeriodGroup, ColKind, PeriodColNo AS MonthCol
            INTO #bn_split_dsc
            FROM dbo.BN_DemandSummary_Column WHERE PeriodLabel = @MonthLabel;

            /* 各 PeriodGroup 内独立顺延（与 RD/投产按 UploadUser 隔离同理，不用 +10000） */
            UPDATE c
            SET PeriodLabel = CASE WHEN c.PeriodLabel = @MonthLabel THEN @Week4 ELSE c.PeriodLabel END,
                PeriodColNo = CASE
                    WHEN c.PeriodLabel = @MonthLabel THEN d.MonthCol + 3
                    WHEN c.PeriodColNo > d.MonthCol THEN c.PeriodColNo + 3
                    ELSE c.PeriodColNo END,
                ColKind = CASE WHEN c.PeriodLabel = @MonthLabel THEN N'WEEK' ELSE c.ColKind END
            FROM dbo.BN_DemandSummary_Column c
            INNER JOIN #bn_split_dsc d ON d.PeriodGroup = c.PeriodGroup
            WHERE c.PeriodLabel = @MonthLabel OR c.PeriodColNo > d.MonthCol;

            INSERT INTO dbo.BN_DemandSummary_Column (PeriodGroup, PeriodColNo, PeriodLabel, ColKind)
            SELECT d.PeriodGroup, d.MonthCol, @Week1, N'WEEK' FROM #bn_split_dsc d
            UNION ALL
            SELECT d.PeriodGroup, d.MonthCol + 1, @Week2, N'WEEK' FROM #bn_split_dsc d
            UNION ALL
            SELECT d.PeriodGroup, d.MonthCol + 2, @Week3, N'WEEK' FROM #bn_split_dsc d;

            DROP TABLE #bn_split_dsc;
        END;

        /* ---------- 需求汇总行（仅当前 UploadUser；各 PeriodGroup 列号独立；仅顺延月份行） ---------- */
        IF OBJECT_ID(N'dbo.BN_DemandSummary', N'U') IS NOT NULL
           AND EXISTS (
                SELECT 1 FROM dbo.BN_DemandSummary
                WHERE UploadUser = @UploadUser AND PeriodLabel = @MonthLabel)
        BEGIN
            IF OBJECT_ID(N'tempdb..#bn_split_ds') IS NOT NULL DROP TABLE #bn_split_ds;
            SELECT RowNo, ModelName, BomMaterialNo, VersionRev, PeriodGroup, Mc, PeriodColNo AS MonthCol
            INTO #bn_split_ds
            FROM dbo.BN_DemandSummary
            WHERE UploadUser = @UploadUser AND PeriodLabel = @MonthLabel;

            DELETE s
            FROM dbo.BN_DemandSummary s
            INNER JOIN #bn_split_ds base
                ON base.RowNo = s.RowNo AND base.PeriodGroup = s.PeriodGroup
            WHERE s.UploadUser = @UploadUser
              AND s.PeriodLabel IN (@Week1, @Week2, @Week3, @Week4);

            IF OBJECT_ID(N'tempdb..#bn_split_ds_grp') IS NOT NULL DROP TABLE #bn_split_ds_grp;
            SELECT DISTINCT PeriodGroup, MonthCol INTO #bn_split_ds_grp FROM #bn_split_ds;

            UPDATE s
            SET PeriodLabel = CASE WHEN s.PeriodLabel = @MonthLabel THEN @Week4 ELSE s.PeriodLabel END,
                PeriodColNo = CASE
                    WHEN s.PeriodLabel = @MonthLabel THEN g.MonthCol + 3
                    WHEN s.PeriodColNo > g.MonthCol AND s.PeriodLabel LIKE N'%月-%' THEN s.PeriodColNo + 3
                    ELSE s.PeriodColNo END
            FROM dbo.BN_DemandSummary s
            INNER JOIN #bn_split_ds_grp g ON g.PeriodGroup = s.PeriodGroup
            WHERE s.UploadUser = @UploadUser
              AND (s.PeriodLabel = @MonthLabel
                   OR (s.PeriodColNo > g.MonthCol AND s.PeriodLabel LIKE N'%月-%'));

            INSERT INTO dbo.BN_DemandSummary (
                ModelName, BomMaterialNo, VersionRev, PeriodGroup, PeriodLabel, PeriodColNo,
                QtyValue, RowNo, UploadUser, Mc)
            SELECT base.ModelName, base.BomMaterialNo, base.VersionRev, base.PeriodGroup, @Week1, base.MonthCol,
                   NULL, base.RowNo, @UploadUser, base.Mc FROM #bn_split_ds base
            UNION ALL
            SELECT base.ModelName, base.BomMaterialNo, base.VersionRev, base.PeriodGroup, @Week2, base.MonthCol + 1,
                   NULL, base.RowNo, @UploadUser, base.Mc FROM #bn_split_ds base
            UNION ALL
            SELECT base.ModelName, base.BomMaterialNo, base.VersionRev, base.PeriodGroup, @Week3, base.MonthCol + 2,
                   NULL, base.RowNo, @UploadUser, base.Mc FROM #bn_split_ds base;

            DROP TABLE #bn_split_ds_grp;
            DROP TABLE #bn_split_ds;
        END;

        IF OBJECT_ID(N'dbo.BN_PeriodSplitMeta', N'U') IS NOT NULL
        BEGIN
            DELETE FROM dbo.BN_PeriodSplitMeta WHERE UploadUser = @UploadUser;
            INSERT INTO dbo.BN_PeriodSplitMeta (UploadUser, SourceMonth, Week1Label, Week2Label, Week3Label, Week4Label)
            VALUES (@UploadUser, @MonthLabel, @Week1, @Week2, @Week3, @Week4);
        END;

        COMMIT TRANSACTION;
    END TRY
    BEGIN CATCH
        IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
        IF OBJECT_ID(N'tempdb..#bn_split_pp') IS NOT NULL DROP TABLE #bn_split_pp;
        IF OBJECT_ID(N'tempdb..#bn_split_rd') IS NOT NULL DROP TABLE #bn_split_rd;
        IF OBJECT_ID(N'tempdb..#bn_split_ap') IS NOT NULL DROP TABLE #bn_split_ap;
        IF OBJECT_ID(N'tempdb..#bn_split_dsc') IS NOT NULL DROP TABLE #bn_split_dsc;
        IF OBJECT_ID(N'tempdb..#bn_split_ds') IS NOT NULL DROP TABLE #bn_split_ds;
        IF OBJECT_ID(N'tempdb..#bn_split_ds_grp') IS NOT NULL DROP TABLE #bn_split_ds_grp;
        THROW;
    END CATCH;
END;
GO

PRINT 'BN_SplitMonthForUser updated.';
GO
