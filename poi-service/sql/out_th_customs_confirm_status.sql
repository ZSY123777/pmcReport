/* ============================================================
-- OutTH 报关资料确认状态：待确认 / 已确认
-- PMC 新增 → 待确认；物料管理员新增 → 已确认；管理员可确认
============================================================ */
IF OBJECT_ID(N'dbo.out_th_customs_model', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.out_th_customs_model', 'confirm_status') IS NULL
    BEGIN
        ALTER TABLE dbo.out_th_customs_model
            ADD confirm_status NVARCHAR(20) NOT NULL
                CONSTRAINT DF_out_th_customs_model_confirm_status DEFAULT N'已确认';
    END
END
GO

-- 历史数据统一为已确认
IF OBJECT_ID(N'dbo.out_th_customs_model', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.out_th_customs_model', 'confirm_status') IS NOT NULL
BEGIN
    UPDATE dbo.out_th_customs_model
    SET confirm_status = N'已确认'
    WHERE confirm_status IS NULL
       OR LTRIM(RTRIM(confirm_status)) = N'';
END
GO
