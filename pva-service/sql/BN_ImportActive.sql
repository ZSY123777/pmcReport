-- 瓶颈明细：按 UploadUser 批次指针，导入时只 INSERT 新批次，后台再删旧批次（避免大表 DELETE 阻塞导入）。
-- 执行一次；已有数据 ImportBatchId 默认为 0，首次导入后异步清理。

IF OBJECT_ID(N'dbo.BN_ImportActive', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_ImportActive
    (
        UploadUser     NVARCHAR(80) NOT NULL,
        ActiveBatchId  BIGINT       NOT NULL CONSTRAINT DF_BN_ImportActive_Batch DEFAULT (0),
        UpdatedAt      DATETIME     NOT NULL CONSTRAINT DF_BN_ImportActive_Updated DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_ImportActive PRIMARY KEY CLUSTERED (UploadUser)
    );
END
GO

DECLARE @tbl SYSNAME;
DECLARE c CURSOR LOCAL FAST_FORWARD FOR
    SELECT name FROM sys.tables
    WHERE schema_id = SCHEMA_ID(N'dbo')
      AND name IN (N'BN_AltGroup', N'BN_ProdPlan', N'BN_BomList', N'BN_MaterialMaster', N'BN_RdDemand',
                   N'BN_Inventory', N'BN_InventoryBlock', N'BN_ArrivalPlan', N'BN_LocationOwner', N'BN_SheetExtra');
OPEN c;
FETCH NEXT FROM c INTO @tbl;
WHILE @@FETCH_STATUS = 0
BEGIN
    IF COL_LENGTH(N'dbo.' + @tbl, N'ImportBatchId') IS NULL
    BEGIN
        EXEC(N'ALTER TABLE dbo.' + @tbl
             + N' ADD ImportBatchId BIGINT NOT NULL CONSTRAINT DF_' + @tbl + N'_ImportBatch DEFAULT (0);');
    END
    FETCH NEXT FROM c INTO @tbl;
END
CLOSE c;
DEALLOCATE c;
GO
