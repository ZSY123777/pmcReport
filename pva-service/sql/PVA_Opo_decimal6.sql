-- 已有库：PVA_Opo 小数列改为 DECIMAL(38, 16)，上传按 Excel 原始小数入库。不删表、不丢数据。
-- 新库建表见 PVA_原始表.sql 里的 PVA_Opo。

ALTER TABLE dbo.PVA_Opo ALTER COLUMN LocalCurrencyMaterialAmt       DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN PoQty                          DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN DeliveredQty                   DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN DeliveredAmt                   DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN OpenQty                        DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN NetPrice                       DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN LocalCurrencyRate              DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN UsdRate                        DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN MaterialAmt                    DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN EngineeringFeeAmt              DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN UsdMaterialAmt                 DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN LocalCurrencyEngineeringFeeAmt DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN UsdEngineeringFeeAmt           DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN LocalCurrencyTotalAmt          DECIMAL(38, 16) NULL;
ALTER TABLE dbo.PVA_Opo ALTER COLUMN UsdTotalAmt                    DECIMAL(38, 16) NULL;
GO
