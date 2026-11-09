/*==============================================================================
  锁板存储过程 — 必须更新（VersionNo 精确等于 @VersionNo）

  改动要点（相对旧版「<= 取 MAX」）：
    @InvVer / @OpoVer / @WipVer / @DoWipVer / @ConsumeVer  均 = @VersionNo
    @PriorOpoVer = @PriorVersionNo（环比上一季度末月，也是精确 VersionNo）
    折线图各季 join 也用 q.Ver 精确匹配，不再调 PVA_QR_LatestVersionAtOrBefore

  【在 ProjMTR / SSMS】整文件执行（仅一个存储过程，约 700+ 行）：
    pva-service\sql\PVA_QuarterlyReportSummary_BuildProc.sql

  下面仅：部署后自检 + 试跑 202609（可按需改版本号）
==============================================================================*/
SET NOCOUNT ON;
GO

-- 1) 确认过程存在
SELECT OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary_BuildFromPva', N'P') AS ProcObjectId;
GO

-- 2) 各按月表是否存在 VersionNo=202609（与页面锁板校验一致）
SELECT N'PVA_RdInventory' AS T, COUNT(*) AS Cnt FROM dbo.PVA_RdInventory WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'PVA_Opo', COUNT(*) FROM dbo.PVA_Opo WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'PVA_Wip', COUNT(*) FROM dbo.PVA_Wip WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'PVA_DoWip', COUNT(*) FROM dbo.PVA_DoWip WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'PVA_RdConsume', COUNT(*) FROM dbo.PVA_RdConsume WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'PVA_Pr', COUNT(*) FROM dbo.PVA_Pr WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'PVA_BomCatalog', COUNT(*) FROM dbo.PVA_BomCatalog WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'PVA_EvbBom', COUNT(*) FROM dbo.PVA_EvbBom WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609'
UNION ALL SELECT N'SAP_MAINMATERIAL', COUNT(*) FROM dbo.SAP_MAINMATERIAL WITH (NOLOCK) WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) = N'202609';
GO

-- 3) 试跑锁板（汇总表 VersionNo 写入 202609）
EXEC dbo.PVA_QuarterlyReportSummary_BuildFromPva
     @VersionNo = N'202609',
     @BudgetYear = 2026,
     @MonthEnd = 9,
     @PriorVersionNo = NULL,
     @ReplaceExisting = 1;
GO

-- 4) 确认汇总行数
SELECT COUNT(*) AS SummaryRows
FROM dbo.PVA_QuarterlyReportSummary WITH (NOLOCK)
WHERE VersionNo = N'202609';
GO
