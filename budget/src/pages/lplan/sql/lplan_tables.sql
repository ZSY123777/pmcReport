-- LPlan基础数据表和历史表SQL脚本

-- ============================================
-- 1. 基础数据表 (lplan_basic_data)
-- ============================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[lplan_basic_data]') AND type in (N'U'))
BEGIN
    CREATE TABLE [dbo].[lplan_basic_data] (
        [id] BIGINT IDENTITY(1,1) PRIMARY KEY,
        [category_item] NVARCHAR(200) NULL,
        [project] NVARCHAR(200) NOT NULL,
        [project_no] NVARCHAR(200) NOT NULL,
        [pm] NVARCHAR(100) NULL,
        [mc] NVARCHAR(100) NULL,
        [factory] NVARCHAR(100) NULL,
        [pic] NVARCHAR(100) NULL,
        [year] INT NOT NULL,
        [sort_order] INT NULL DEFAULT 0,  -- 排序字段，可编辑
        -- 48个周期列（周数据）
        [period_01_01_01_07] NVARCHAR(50) NULL,
        [period_01_08_01_14] NVARCHAR(50) NULL,
        [period_01_15_01_21] NVARCHAR(50) NULL,
        [period_01_22_01_31] NVARCHAR(50) NULL,
        [period_02_01_02_07] NVARCHAR(50) NULL,
        [period_02_08_02_14] NVARCHAR(50) NULL,
        [period_02_15_02_21] NVARCHAR(50) NULL,
        [period_02_22_02_28] NVARCHAR(50) NULL,
        [period_03_01_03_07] NVARCHAR(50) NULL,
        [period_03_08_03_14] NVARCHAR(50) NULL,
        [period_03_15_03_21] NVARCHAR(50) NULL,
        [period_03_22_03_31] NVARCHAR(50) NULL,
        [period_04_01_04_07] NVARCHAR(50) NULL,
        [period_04_08_04_14] NVARCHAR(50) NULL,
        [period_04_15_04_21] NVARCHAR(50) NULL,
        [period_04_22_04_30] NVARCHAR(50) NULL,
        [period_05_01_05_07] NVARCHAR(50) NULL,
        [period_05_08_05_14] NVARCHAR(50) NULL,
        [period_05_15_05_21] NVARCHAR(50) NULL,
        [period_05_22_05_31] NVARCHAR(50) NULL,
        [period_06_01_06_07] NVARCHAR(50) NULL,
        [period_06_08_06_14] NVARCHAR(50) NULL,
        [period_06_15_06_21] NVARCHAR(50) NULL,
        [period_06_22_06_30] NVARCHAR(50) NULL,
        [period_07_01_07_07] NVARCHAR(50) NULL,
        [period_07_08_07_14] NVARCHAR(50) NULL,
        [period_07_15_07_21] NVARCHAR(50) NULL,
        [period_07_22_07_31] NVARCHAR(50) NULL,
        [period_08_01_08_07] NVARCHAR(50) NULL,
        [period_08_08_08_14] NVARCHAR(50) NULL,
        [period_08_15_08_21] NVARCHAR(50) NULL,
        [period_08_22_08_31] NVARCHAR(50) NULL,
        [period_09_01_09_07] NVARCHAR(50) NULL,
        [period_09_08_09_14] NVARCHAR(50) NULL,
        [period_09_15_09_21] NVARCHAR(50) NULL,
        [period_09_22_09_30] NVARCHAR(50) NULL,
        [period_10_01_10_07] NVARCHAR(50) NULL,
        [period_10_08_10_14] NVARCHAR(50) NULL,
        [period_10_15_10_21] NVARCHAR(50) NULL,
        [period_10_22_10_31] NVARCHAR(50) NULL,
        [period_11_01_11_07] NVARCHAR(50) NULL,
        [period_11_08_11_14] NVARCHAR(50) NULL,
        [period_11_15_11_21] NVARCHAR(50) NULL,
        [period_11_22_11_30] NVARCHAR(50) NULL,
        [period_12_01_12_07] NVARCHAR(50) NULL,
        [period_12_08_12_14] NVARCHAR(50) NULL,
        [period_12_15_12_21] NVARCHAR(50) NULL,
        [period_12_22_12_31] NVARCHAR(50) NULL,
        [created_at] DATETIME DEFAULT GETDATE(),
        [updated_at] DATETIME DEFAULT GETDATE(),
        [created_by] NVARCHAR(100) NULL,
        [updated_by] NVARCHAR(100) NULL
    )
    
    -- 创建唯一索引：项目+项目号+年份
    CREATE UNIQUE INDEX [IX_lplan_basic_data_project_year] 
    ON [dbo].[lplan_basic_data] ([project], [project_no], [year])
    
    -- 创建年份索引
    CREATE INDEX [IX_lplan_basic_data_year] 
    ON [dbo].[lplan_basic_data] ([year])
    
    PRINT '表 lplan_basic_data 创建成功'
END
ELSE
BEGIN
    PRINT '表 lplan_basic_data 已存在'
END
GO

-- ============================================
-- 添加排序字段 (如果不存在)
-- ============================================
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'[dbo].[lplan_basic_data]') AND name = 'sort_order')
BEGIN
    ALTER TABLE [dbo].[lplan_basic_data]
    ADD [sort_order] INT NULL;
    
    PRINT '排序字段 sort_order 添加成功'
END
ELSE
BEGIN
    PRINT '排序字段 sort_order 已存在'
END
GO

-- 更新现有数据的排序值（按ID顺序，每个年份内从1开始）
IF EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'[dbo].[lplan_basic_data]') AND name = 'sort_order')
BEGIN
    -- 使用临时表来存储排序值
    DECLARE @UpdateCount INT;
    
    -- 按年份分组，为每个年份的数据按ID顺序分配排序值
    UPDATE b
    SET b.sort_order = (
        SELECT COUNT(*) 
        FROM [dbo].[lplan_basic_data] b2 
        WHERE b2.year = b.year 
        AND b2.id <= b.id
    )
    FROM [dbo].[lplan_basic_data] b
    WHERE b.sort_order IS NULL OR b.sort_order = 0;
    
    SET @UpdateCount = @@ROWCOUNT;
    PRINT '已为 ' + CAST(@UpdateCount AS NVARCHAR(10)) + ' 条现有数据初始化排序值'
END
GO

-- ============================================
-- 2. 历史表 (lplan_history)
-- ============================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[lplan_history]') AND type in (N'U'))
BEGIN
    CREATE TABLE [dbo].[lplan_history] (
        [id] BIGINT IDENTITY(1,1) PRIMARY KEY,
        [operation_type] NVARCHAR(20) NOT NULL, -- INSERT, UPDATE, DELETE
        [table_name] NVARCHAR(100) NOT NULL, -- lplan_basic_data
        [record_id] BIGINT NULL, -- 关联的基础数据表ID
        [project] NVARCHAR(200) NULL,
        [project_no] NVARCHAR(200) NULL,
        [year] INT NULL,
        [old_data] NVARCHAR(MAX) NULL, -- JSON格式的旧数据
        [new_data] NVARCHAR(MAX) NULL, -- JSON格式的新数据
        [operation_time] DATETIME DEFAULT GETDATE(),
        [operator] NVARCHAR(100) NULL,
        [remarks] NVARCHAR(500) NULL
    )
    
    -- 创建操作类型索引
    CREATE INDEX [IX_lplan_history_operation_type] 
    ON [dbo].[lplan_history] ([operation_type])
    
    -- 创建操作时间索引
    CREATE INDEX [IX_lplan_history_operation_time] 
    ON [dbo].[lplan_history] ([operation_time])
    
    -- 创建项目+年份索引
    CREATE INDEX [IX_lplan_history_project_year] 
    ON [dbo].[lplan_history] ([project], [project_no], [year])
    
    PRINT '表 lplan_history 创建成功'
END
ELSE
BEGIN
    PRINT '表 lplan_history 已存在'
END
GO

-- ============================================
-- 3. 创建触发器：自动记录历史
-- ============================================

-- 删除已存在的触发器
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[TR_lplan_basic_data_insert]') AND type = 'TR')
    DROP TRIGGER [dbo].[TR_lplan_basic_data_insert]
GO

IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[TR_lplan_basic_data_update]') AND type = 'TR')
    DROP TRIGGER [dbo].[TR_lplan_basic_data_update]
GO

IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[TR_lplan_basic_data_delete]') AND type = 'TR')
    DROP TRIGGER [dbo].[TR_lplan_basic_data_delete]
GO

-- INSERT触发器
CREATE TRIGGER [dbo].[TR_lplan_basic_data_insert]
ON [dbo].[lplan_basic_data]
AFTER INSERT
AS
BEGIN
    SET NOCOUNT ON;
    
    INSERT INTO [dbo].[lplan_history] (
        [operation_type],
        [table_name],
        [record_id],
        [project],
        [project_no],
        [year],
        [new_data],
        [operation_time],
        [operator]
    )
    SELECT 
        'INSERT',
        'lplan_basic_data',
        [id],
        [project],
        [project_no],
        [year],
        (SELECT * FROM inserted FOR JSON AUTO),
        GETDATE(),
        SYSTEM_USER
    FROM inserted
END
GO

-- UPDATE触发器
CREATE TRIGGER [dbo].[TR_lplan_basic_data_update]
ON [dbo].[lplan_basic_data]
AFTER UPDATE
AS
BEGIN
    SET NOCOUNT ON;
    
    INSERT INTO [dbo].[lplan_history] (
        [operation_type],
        [table_name],
        [record_id],
        [project],
        [project_no],
        [year],
        [old_data],
        [new_data],
        [operation_time],
        [operator]
    )
    SELECT 
        'UPDATE',
        'lplan_basic_data',
        i.[id],
        i.[project],
        i.[project_no],
        i.[year],
        (SELECT * FROM deleted WHERE deleted.id = i.id FOR JSON AUTO),
        (SELECT * FROM inserted WHERE inserted.id = i.id FOR JSON AUTO),
        GETDATE(),
        SYSTEM_USER
    FROM inserted i
    INNER JOIN deleted d ON i.id = d.id
END
GO

-- DELETE触发器
CREATE TRIGGER [dbo].[TR_lplan_basic_data_delete]
ON [dbo].[lplan_basic_data]
AFTER DELETE
AS
BEGIN
    SET NOCOUNT ON;
    
    INSERT INTO [dbo].[lplan_history] (
        [operation_type],
        [table_name],
        [record_id],
        [project],
        [project_no],
        [year],
        [old_data],
        [operation_time],
        [operator]
    )
    SELECT 
        'DELETE',
        'lplan_basic_data',
        [id],
        [project],
        [project_no],
        [year],
        (SELECT * FROM deleted FOR JSON AUTO),
        GETDATE(),
        SYSTEM_USER
    FROM deleted
END
GO

PRINT '触发器创建成功'
GO
