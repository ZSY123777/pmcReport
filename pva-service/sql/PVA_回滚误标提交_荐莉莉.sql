-- 仅清除「不在本次导出白名单」上的误标提交标记，保留荐莉莉导出范围内的 308 行。
-- VersionNo / Mc 按实际修改。

DECLARE @VersionNo NVARCHAR(20) = N'202609';
DECLARE @Mc NVARCHAR(50) = N'荐莉莉';

-- 核对：误标行（应被清除）
SELECT COUNT(*) AS mis_marked
FROM dbo.PVA_RdInventory t
WHERE t.VersionNo = @VersionNo
  AND t.LastSubmitUser = @Mc
  AND NOT EXISTS (
    SELECT 1
    FROM dbo.PVA_InventoryExportStamp s
    WHERE s.VersionNo = t.VersionNo
      AND s.Mc = @Mc
      AND LTRIM(RTRIM(ISNULL(t.Plant, N''))) = s.Plant
      AND LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) = s.MaterialNo
      AND LTRIM(RTRIM(ISNULL(t.StorageLocation, N''))) = s.StorageLocation
      AND LTRIM(RTRIM(ISNULL(t.SpecialStock, N''))) = ISNULL(s.SpecialStock, N'')
      AND LTRIM(RTRIM(ISNULL(t.SpecialStockIndicator, N''))) = ISNULL(s.SpecialStockIndicator, N'')
  );

UPDATE t
SET t.LastSubmitUser = NULL,
    t.LastSubmitTime = NULL,
    t.UpdatedFlag = NULL
FROM dbo.PVA_RdInventory t
WHERE t.VersionNo = @VersionNo
  AND t.LastSubmitUser = @Mc
  AND NOT EXISTS (
    SELECT 1
    FROM dbo.PVA_InventoryExportStamp s
    WHERE s.VersionNo = t.VersionNo
      AND s.Mc = @Mc
      AND LTRIM(RTRIM(ISNULL(t.Plant, N''))) = s.Plant
      AND LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) = s.MaterialNo
      AND LTRIM(RTRIM(ISNULL(t.StorageLocation, N''))) = s.StorageLocation
      AND LTRIM(RTRIM(ISNULL(t.SpecialStock, N''))) = ISNULL(s.SpecialStock, N'')
      AND LTRIM(RTRIM(ISNULL(t.SpecialStockIndicator, N''))) = ISNULL(s.SpecialStockIndicator, N'')
  );

-- 回滚后应只剩白名单内的提交记录
SELECT COUNT(*) AS remain_marked
FROM dbo.PVA_RdInventory t
INNER JOIN dbo.PVA_InventoryExportStamp s
  ON s.VersionNo = t.VersionNo AND s.Mc = @Mc
 AND LTRIM(RTRIM(ISNULL(t.Plant, N''))) = s.Plant
 AND LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) = s.MaterialNo
 AND LTRIM(RTRIM(ISNULL(t.StorageLocation, N''))) = s.StorageLocation
 AND LTRIM(RTRIM(ISNULL(t.SpecialStock, N''))) = ISNULL(s.SpecialStock, N'')
 AND LTRIM(RTRIM(ISNULL(t.SpecialStockIndicator, N''))) = ISNULL(s.SpecialStockIndicator, N'')
WHERE t.VersionNo = @VersionNo
  AND t.LastSubmitUser = @Mc;
