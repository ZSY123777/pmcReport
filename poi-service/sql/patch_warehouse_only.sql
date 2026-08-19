IF OBJECT_ID(N'dbo.out_th_warehouse_location', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_warehouse_location (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_out_th_warehouse_location PRIMARY KEY,
        factory_code NVARCHAR(20) NOT NULL,
        warehouse_name NVARCHAR(200) NOT NULL,
        sap_location NVARCHAR(20) NOT NULL,
        warehouse_status NVARCHAR(50) NOT NULL CONSTRAINT DF_out_th_wh_loc_status DEFAULT N'仓库启用',
        created_by NVARCHAR(80) NULL,
        updated_by NVARCHAR(80) NULL,
        created_at DATETIME2 NULL CONSTRAINT DF_out_th_wh_loc_created_at DEFAULT GETDATE(),
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_wh_loc_updated_at DEFAULT GETDATE()
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'UQ_out_th_wh_loc_factory_sap' AND object_id = OBJECT_ID(N'dbo.out_th_warehouse_location'))
    CREATE UNIQUE INDEX UQ_out_th_wh_loc_factory_sap ON dbo.out_th_warehouse_location (factory_code, sap_location);
GO

IF OBJECT_ID(N'dbo.out_th_warehouse_location', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM dbo.out_th_warehouse_location)
BEGIN
    INSERT INTO dbo.out_th_warehouse_location (factory_code, warehouse_name, sap_location, warehouse_status, created_by, updated_by)
    VALUES
        (N'1000', N'RD原料仓', N'9030', N'仓库启用', N'system', N'system'),
        (N'1000', N'RD成品仓', N'9031', N'仓库启用', N'system', N'system'),
        (N'1000', N'RD策略仓', N'9039', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发二供仓', N'9034', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发待确认仓', N'9035', N'仓库启用', N'system', N'system'),
        (N'1000', N'研发二供调拨仓', N'903A', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD原材料仓', N'930N', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD成品仓', N'931N', N'仓库启用', N'system', N'system'),
        (N'1000', N'美产保税RD成品仓', N'931U', N'仓库启用', N'system', N'system'),
        (N'1000', N'非美产保税RD策略仓', N'939N', N'仓库启用', N'system', N'system'),
        (N'1000', N'美产保税RD策略仓', N'939U', N'仓库启用', N'system', N'system');
END
GO
