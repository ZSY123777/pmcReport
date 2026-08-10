-- ============================================================
-- demand_plan_change_data_log：恢复功能用「已失效」标记
-- ============================================================
-- 说明：is_obsolete = 1 表示该条记录在「按某条历史恢复」后被置为失效，仅 UI 置灰，不删除。
-- ============================================================

SET NOCOUNT ON;
GO

IF OBJECT_ID(N'dbo.demand_plan_change_data_log', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH(N'dbo.demand_plan_change_data_log', N'is_obsolete') IS NULL
    BEGIN
        ALTER TABLE dbo.demand_plan_change_data_log
            ADD is_obsolete BIT NOT NULL CONSTRAINT DF_demand_plan_change_log_is_obsolete DEFAULT 0;
        PRINT '已添加列 dbo.demand_plan_change_data_log.is_obsolete';
    END
    ELSE
        PRINT '列 dbo.demand_plan_change_data_log.is_obsolete 已存在';
END
ELSE
    PRINT '警告：表 dbo.demand_plan_change_data_log 不存在，跳过 is_obsolete';
GO
