/* 回滚 202609 荐莉莉 测试提交（mark-all / import-json），不删 SAP 库存行 */
SET NOCOUNT ON;
SET XACT_ABORT ON;

DECLARE @VersionNo NVARCHAR(20) = N'202609';
DECLARE @PrevVersion NVARCHAR(20) = N'202608';
DECLARE @Mc NVARCHAR(80) = N'荐莉莉';
DECLARE @Since DATETIME = N'2026-09-08';

BEGIN TRAN;

-- 1) 有上月同键的行：恢复黄列 + 项目，并清提交痕迹
UPDATE t
SET t.ProjectName = p.ProjectName,
    t.ProjectNo = p.ProjectNo,
    t.MaterialBelong = p.MaterialBelong,
    t.Advice = p.Advice,
    t.SharedType = p.SharedType,
    t.Remark = p.Remark,
    t.ConsumeRule = p.ConsumeRule,
    t.ConsumeRemark = p.ConsumeRemark,
    t.PrevConsumeRule = p.PrevConsumeRule,
    t.ProjectManual = 0,
    t.ConsumeManual = 0,
    t.LastSubmitUser = NULL,
    t.LastSubmitTime = NULL,
    t.UpdatedFlag = NULL
FROM dbo.PVA_RdInventory t
INNER JOIN dbo.PVA_RdInventory p
        ON p.VersionNo = @PrevVersion
       AND LTRIM(RTRIM(ISNULL(p.Plant, N''))) = LTRIM(RTRIM(ISNULL(t.Plant, N'')))
       AND LTRIM(RTRIM(ISNULL(p.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(t.MaterialNo, N'')))
       AND LTRIM(RTRIM(ISNULL(p.StorageLocation, N''))) = LTRIM(RTRIM(ISNULL(t.StorageLocation, N'')))
       AND LTRIM(RTRIM(ISNULL(p.SpecialStock, N''))) = LTRIM(RTRIM(ISNULL(t.SpecialStock, N'')))
       AND LTRIM(RTRIM(ISNULL(p.SpecialStockIndicator, N''))) = LTRIM(RTRIM(ISNULL(t.SpecialStockIndicator, N'')))
WHERE t.VersionNo = @VersionNo
  AND t.LastSubmitUser = @Mc
  AND t.LastSubmitTime >= @Since;

DECLARE @restored INT = @@ROWCOUNT;

-- 2) 无上月同键：仅清提交痕迹与手工标记
UPDATE t
SET t.ProjectManual = 0,
    t.ConsumeManual = 0,
    t.LastSubmitUser = NULL,
    t.LastSubmitTime = NULL,
    t.UpdatedFlag = NULL
FROM dbo.PVA_RdInventory t
WHERE t.VersionNo = @VersionNo
  AND t.LastSubmitUser = @Mc
  AND t.LastSubmitTime >= @Since;

DECLARE @cleared INT = @@ROWCOUNT;

-- 3) 去掉测试备注后缀
UPDATE dbo.PVA_RdInventory
SET Remark = REPLACE(REPLACE(REPLACE(LTRIM(RTRIM(Remark)),
    N'-导出测试', N''), N'-行数测试', N''), N'off-export-test', N'')
WHERE VersionNo = @VersionNo
  AND Remark LIKE N'%测试%';

DECLARE @remark INT = @@ROWCOUNT;

-- 4) 清导出白名单（需重新导出）
IF OBJECT_ID(N'dbo.PVA_InventoryExportStamp', N'U') IS NOT NULL
    DELETE FROM dbo.PVA_InventoryExportStamp
    WHERE VersionNo = @VersionNo AND Mc = @Mc;

DECLARE @stamp INT = @@ROWCOUNT;

COMMIT;

SELECT @restored AS restored_from_prev,
       @cleared AS cleared_submit_flags,
       @remark AS remark_fixed,
       @stamp AS export_stamp_deleted;

SELECT COUNT(*) AS remaining_jll_submit
FROM dbo.PVA_RdInventory
WHERE VersionNo = @VersionNo AND LastSubmitUser = @Mc;
