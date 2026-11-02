/*
  将按月 VersionNo 整体回退 1 个月（与「提交版本=自然月上一个月」规则对齐）。

  映射（必须按 From 从旧到新顺序执行，避免覆盖未迁移数据）：
    202607 -> 202606
    202608 -> 202607
    202609 -> 202608
    202610 -> 202609

  范围：ProjMTR 库内所有 dbo 表且含 VersionNo 列；排除 PP_*（生产计划为周次 VersionNo）。

  每步先 DELETE 目标 VersionNo（清除目标槽位旧数据，避免 PK/唯一键冲突），再 UPDATE 源版本。

  用法：
    1) 先 @Execute = 0 查看计数
    2) 确认后 @Execute = 1 执行（默认单事务，失败整批回滚）
*/
SET NOCOUNT ON;
SET XACT_ABORT ON;

DECLARE @Execute BIT = 0;  /* 改为 1 后执行 */

DECLARE @Steps TABLE (
    StepOrder INT NOT NULL PRIMARY KEY,
    FromVer   CHAR(6) NOT NULL,
    ToVer     CHAR(6) NOT NULL
);
INSERT INTO @Steps (StepOrder, FromVer, ToVer) VALUES
    (1, '202607', '202606'),
    (2, '202608', '202607'),
    (3, '202609', '202608'),
    (4, '202610', '202609');

IF OBJECT_ID('tempdb..#VersionTables') IS NOT NULL DROP TABLE #VersionTables;
SELECT t.name AS TableName
INTO #VersionTables
FROM sys.tables t
INNER JOIN sys.columns c ON c.object_id = t.object_id AND c.name = N'VersionNo'
INNER JOIN sys.schemas s ON s.schema_id = t.schema_id AND s.name = N'dbo'
WHERE t.name NOT LIKE N'PP[_]%'   /* 周次 VersionNo，不参与 YYYYMM 月批迁移 */
ORDER BY t.name;

PRINT '=== 含 VersionNo 的表（已排除 PP_*）===';
SELECT TableName FROM #VersionTables ORDER BY TableName;

PRINT '=== 迁移前：各表 VersionNo 行数（202606~202610）===';
DECLARE @PreviewSql NVARCHAR(MAX) = N'';
SELECT @PreviewSql = @PreviewSql + N'
SELECT ''' + REPLACE(TableName, '''', '''''') + N''' AS TableName, VersionNo, COUNT(1) AS Cnt
FROM dbo.' + QUOTENAME(TableName) + N'
WHERE LTRIM(RTRIM(CONVERT(NVARCHAR(20), VersionNo))) IN (''202606'',''202607'',''202608'',''202609'',''202610'')
GROUP BY VersionNo
UNION ALL'
FROM #VersionTables;

IF LEN(@PreviewSql) > 0
BEGIN
    SET @PreviewSql = LEFT(@PreviewSql, LEN(@PreviewSql) - LEN(N'UNION ALL')) + N' ORDER BY TableName, VersionNo;';
    EXEC sp_executesql @PreviewSql;
END

IF @Execute = 0
BEGIN
    PRINT '*** 预览模式：未改数据。确认后将脚本顶部 @Execute 设为 1 再执行。***';
    RETURN;
END

BEGIN TRANSACTION;

DECLARE @StepOrder INT;
DECLARE @FromVer CHAR(6);
DECLARE @ToVer CHAR(6);
DECLARE @TableName SYSNAME;
DECLARE @Sql NVARCHAR(MAX);
DECLARE @Deleted INT;
DECLARE @Updated INT;

DECLARE step_cur CURSOR LOCAL FAST_FORWARD FOR
    SELECT StepOrder, FromVer, ToVer FROM @Steps ORDER BY StepOrder;

OPEN step_cur;
FETCH NEXT FROM step_cur INTO @StepOrder, @FromVer, @ToVer;

WHILE @@FETCH_STATUS = 0
BEGIN
    PRINT '--- Step ' + CAST(@StepOrder AS NVARCHAR(10)) + ': ' + @FromVer + ' -> ' + @ToVer + ' ---';

    DECLARE tab_cur CURSOR LOCAL FAST_FORWARD FOR
        SELECT TableName FROM #VersionTables ORDER BY TableName;

    OPEN tab_cur;
    FETCH NEXT FROM tab_cur INTO @TableName;

    WHILE @@FETCH_STATUS = 0
    BEGIN
        SET @Sql = N'DELETE FROM dbo.' + QUOTENAME(@TableName)
            + N' WHERE LTRIM(RTRIM(CONVERT(NVARCHAR(20), VersionNo))) = @ToVer';
        EXEC sp_executesql @Sql, N'@ToVer CHAR(6)', @ToVer = @ToVer;
        SET @Deleted = @@ROWCOUNT;

        SET @Sql = N'UPDATE dbo.' + QUOTENAME(@TableName)
            + N' SET VersionNo = @ToVer'
            + N' WHERE LTRIM(RTRIM(CONVERT(NVARCHAR(20), VersionNo))) = @FromVer';
        EXEC sp_executesql @Sql, N'@FromVer CHAR(6), @ToVer CHAR(6)', @FromVer = @FromVer, @ToVer = @ToVer;
        SET @Updated = @@ROWCOUNT;

        IF @Deleted > 0 OR @Updated > 0
            PRINT @TableName + N': deleted(to)=' + CAST(@Deleted AS NVARCHAR(20))
                + N', updated(from)=' + CAST(@Updated AS NVARCHAR(20));

        FETCH NEXT FROM tab_cur INTO @TableName;
    END

    CLOSE tab_cur;
    DEALLOCATE tab_cur;

    FETCH NEXT FROM step_cur INTO @StepOrder, @FromVer, @ToVer;
END

CLOSE step_cur;
DEALLOCATE step_cur;

COMMIT TRANSACTION;

PRINT '=== 迁移后：各表 VersionNo 行数（202606~202610）===';
EXEC sp_executesql @PreviewSql;

PRINT '*** VersionNo 回退迁移完成 ***';
