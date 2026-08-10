-- 周列单元格来源（manual / formula），与 demand_plan_data 同行存储，多用户共享
IF NOT EXISTS (
    SELECT 1 FROM sys.columns
    WHERE object_id = OBJECT_ID(N'dbo.demand_plan_data') AND name = N'period_cell_source'
) BEGIN
    ALTER TABLE dbo.demand_plan_data ADD period_cell_source NVARCHAR(MAX) NULL;
    PRINT '已添加列 demand_plan_data.period_cell_source';
END ELSE BEGIN
    PRINT '列 period_cell_source 已存在，跳过';
END
GO
