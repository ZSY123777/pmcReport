-- ============================================================
-- LPlan 基础数据与报表 完整建表脚本
-- 对应前端：/lplanBase（LplanBase.vue）、/lplanReport（LplanReport.vue）
-- ============================================================
-- 使用说明：
--   1. 本脚本不包含 USE。请在客户端或命令行中先连接到目标库（测试/正式库名可不同），再执行；
--      对象均使用 dbo 架构限定，落在「当前数据库」上。
--   2. 全新库：可整段执行。
--   3. 已有库：1～5 节为 IF NOT EXISTS，可重复执行；6～9 节会 DROP 再建 lplan_pcba / lplan_pcba_history / lplan_bom / lplan_bom_history（会清空数据），若需保留数据请注释掉 6～9 节，仅执行 10～11 节做增量升级。
-- ============================================================

GO

PRINT '========== LPlan Base & Report 建表脚本开始 ==========';
GO

-- ============================================================
-- 1. 光学基础数据表 (lplan_basic_data)
-- ============================================================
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
        [sort_order] INT NULL DEFAULT 0,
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
    );
    CREATE UNIQUE INDEX [IX_lplan_basic_data_project_year] ON [dbo].[lplan_basic_data] ([project], [project_no], [year]);
    CREATE INDEX [IX_lplan_basic_data_year] ON [dbo].[lplan_basic_data] ([year]);
    PRINT '表 lplan_basic_data 创建成功';
END
ELSE
    PRINT '表 lplan_basic_data 已存在';
GO

IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'[dbo].[lplan_basic_data]') AND name = 'sort_order')
BEGIN
    ALTER TABLE [dbo].[lplan_basic_data] ADD [sort_order] INT NULL;
    PRINT 'lplan_basic_data 排序字段 sort_order 添加成功';
END
GO

-- ============================================================
-- 2. 光学历史表 (lplan_history)
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[lplan_history]') AND type in (N'U'))
BEGIN
    CREATE TABLE [dbo].[lplan_history] (
        [id] BIGINT IDENTITY(1,1) PRIMARY KEY,
        [operation_type] NVARCHAR(20) NOT NULL,
        [table_name] NVARCHAR(100) NOT NULL,
        [record_id] BIGINT NULL,
        [project] NVARCHAR(200) NULL,
        [project_no] NVARCHAR(200) NULL,
        [year] INT NULL,
        [old_data] NVARCHAR(MAX) NULL,
        [new_data] NVARCHAR(MAX) NULL,
        [operation_time] DATETIME DEFAULT GETDATE(),
        [operator] NVARCHAR(100) NULL,
        [remarks] NVARCHAR(500) NULL
    );
    CREATE INDEX [IX_lplan_history_operation_type] ON [dbo].[lplan_history] ([operation_type]);
    CREATE INDEX [IX_lplan_history_operation_time] ON [dbo].[lplan_history] ([operation_time]);
    CREATE INDEX [IX_lplan_history_project_year] ON [dbo].[lplan_history] ([project], [project_no], [year]);
    PRINT '表 lplan_history 创建成功';
END
ELSE
    PRINT '表 lplan_history 已存在';
GO

-- ============================================================
-- 3. 光学基础数据触发器
-- ============================================================
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[TR_lplan_basic_data_insert]') AND type = 'TR')
    DROP TRIGGER [dbo].[TR_lplan_basic_data_insert];
GO
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[TR_lplan_basic_data_update]') AND type = 'TR')
    DROP TRIGGER [dbo].[TR_lplan_basic_data_update];
GO
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[TR_lplan_basic_data_delete]') AND type = 'TR')
    DROP TRIGGER [dbo].[TR_lplan_basic_data_delete];
GO

CREATE TRIGGER [dbo].[TR_lplan_basic_data_insert] ON [dbo].[lplan_basic_data] AFTER INSERT AS
BEGIN SET NOCOUNT ON;
    INSERT INTO [dbo].[lplan_history] ([operation_type],[table_name],[record_id],[project],[project_no],[year],[new_data],[operation_time],[operator])
    SELECT 'INSERT','lplan_basic_data',[id],[project],[project_no],[year],(SELECT * FROM inserted FOR JSON AUTO),GETDATE(),SYSTEM_USER FROM inserted;
END
GO
CREATE TRIGGER [dbo].[TR_lplan_basic_data_update] ON [dbo].[lplan_basic_data] AFTER UPDATE AS
BEGIN SET NOCOUNT ON;
    INSERT INTO [dbo].[lplan_history] ([operation_type],[table_name],[record_id],[project],[project_no],[year],[old_data],[new_data],[operation_time],[operator])
    SELECT 'UPDATE','lplan_basic_data',i.[id],i.[project],i.[project_no],i.[year],(SELECT * FROM deleted WHERE deleted.id = i.id FOR JSON AUTO),(SELECT * FROM inserted WHERE inserted.id = i.id FOR JSON AUTO),GETDATE(),SYSTEM_USER FROM inserted i INNER JOIN deleted d ON i.id = d.id;
END
GO
CREATE TRIGGER [dbo].[TR_lplan_basic_data_delete] ON [dbo].[lplan_basic_data] AFTER DELETE AS
BEGIN SET NOCOUNT ON;
    INSERT INTO [dbo].[lplan_history] ([operation_type],[table_name],[record_id],[project],[project_no],[year],[old_data],[operation_time],[operator])
    SELECT 'DELETE','lplan_basic_data',[id],[project],[project_no],[year],(SELECT * FROM deleted FOR JSON AUTO),GETDATE(),SYSTEM_USER FROM deleted;
END
GO
PRINT '光学基础数据触发器创建成功';
GO

-- ============================================================
-- 4. LPlan 导入主表 (lplan_import_master)
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.lplan_import_master') AND type in (N'U'))
BEGIN
    CREATE TABLE dbo.lplan_import_master (
        import_id INT IDENTITY(1,1) PRIMARY KEY,
        year INT NOT NULL,
        month INT NOT NULL,
        version NVARCHAR(50) NOT NULL,
        remarks NVARCHAR(500) NULL,
        file_id INT NULL,
        html_file_path NVARCHAR(500) NULL,
        data_json NVARCHAR(MAX) NULL,
        created_at DATETIME2 DEFAULT GETDATE()
    );
    CREATE INDEX idx_lplan_import_year_month ON dbo.lplan_import_master(year, month);
    CREATE INDEX idx_lplan_import_version ON dbo.lplan_import_master(version);
    CREATE INDEX idx_lplan_import_created_at ON dbo.lplan_import_master(created_at DESC);
    PRINT '表 lplan_import_master 创建成功';
END
ELSE
    PRINT '表 lplan_import_master 已存在';
GO

-- ============================================================
-- 5. 报表列设置表 (report_column_settings) — LplanReport 列配置
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.report_column_settings') AND type in (N'U'))
BEGIN
    CREATE TABLE dbo.report_column_settings (
        id INT IDENTITY(1,1) PRIMARY KEY,
        report_type NVARCHAR(50) NOT NULL,
        user_id NVARCHAR(100) NULL,
        selected_columns NVARCHAR(MAX) NULL,
        column_groups NVARCHAR(MAX) NULL,
        current_group_id NVARCHAR(100) NULL,
        created_at DATETIME2 DEFAULT GETDATE(),
        updated_at DATETIME2 DEFAULT GETDATE()
    );
    CREATE INDEX idx_report_column_settings_report_type ON dbo.report_column_settings(report_type);
    CREATE INDEX idx_report_column_settings_user_id ON dbo.report_column_settings(user_id);
    CREATE UNIQUE INDEX idx_report_column_settings_unique ON dbo.report_column_settings(report_type, user_id);
    PRINT '表 report_column_settings 创建成功';
END
ELSE
    PRINT '表 report_column_settings 已存在';
GO

-- ============================================================
-- 6. PCBA 项目表 (lplan_pcba)
-- ============================================================
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.lplan_pcba') AND type in (N'U'))
BEGIN
    DROP TABLE dbo.lplan_pcba;
    PRINT '已删除旧表 lplan_pcba';
END
GO
CREATE TABLE dbo.lplan_pcba (
    id INT IDENTITY(1,1) PRIMARY KEY,
    project NVARCHAR(200) NOT NULL,
    project_no NVARCHAR(200) NOT NULL,
    pm NVARCHAR(100) NULL,
    mc NVARCHAR(100) NULL,
    smt_type NVARCHAR(100) NULL,
    pcba_evb_pn NVARCHAR(200) NULL,
    version NVARCHAR(100) NULL,
    pcba_usage NVARCHAR(100) NULL,
    pcb_pn NVARCHAR(200) NULL,
    pcba_stock NVARCHAR(100) NULL,
    pcba_opo NVARCHAR(100) NULL,
    pcba_stock2 NVARCHAR(100) NULL,
    pcba_opo2 NVARCHAR(100) NULL,
    pcb_stock NVARCHAR(100) NULL,
    pcb_opo NVARCHAR(100) NULL,
    created_at DATETIME2 DEFAULT GETDATE(),
    updated_at DATETIME2 DEFAULT GETDATE(),
    created_by NVARCHAR(100) NULL,
    updated_by NVARCHAR(100) NULL,
    is_deleted BIT DEFAULT 0
);
CREATE UNIQUE INDEX idx_lplan_pcba_project_no ON dbo.lplan_pcba (project, project_no) WHERE is_deleted = 0;
CREATE INDEX idx_lplan_pcba_pm ON dbo.lplan_pcba (pm);
CREATE INDEX idx_lplan_pcba_mc ON dbo.lplan_pcba (mc);
CREATE INDEX idx_lplan_pcba_created_at ON dbo.lplan_pcba (created_at DESC);
PRINT '表 lplan_pcba 创建成功';
GO

-- ============================================================
-- 7. PCBA 历史表及触发器
-- ============================================================
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.lplan_pcba_history') AND type in (N'U'))
BEGIN
    DROP TABLE dbo.lplan_pcba_history;
    PRINT '已删除旧表 lplan_pcba_history';
END
GO
CREATE TABLE dbo.lplan_pcba_history (
    history_id INT IDENTITY(1,1) PRIMARY KEY,
    id INT NOT NULL,
    project NVARCHAR(200) NOT NULL,
    project_no NVARCHAR(200) NOT NULL,
    pm NVARCHAR(100) NULL,
    mc NVARCHAR(100) NULL,
    smt_type NVARCHAR(100) NULL,
    pcba_evb_pn NVARCHAR(200) NULL,
    version NVARCHAR(100) NULL,
    pcba_usage NVARCHAR(100) NULL,
    pcb_pn NVARCHAR(200) NULL,
    pcba_stock NVARCHAR(100) NULL,
    pcba_opo NVARCHAR(100) NULL,
    pcba_stock2 NVARCHAR(100) NULL,
    pcba_opo2 NVARCHAR(100) NULL,
    pcb_stock NVARCHAR(100) NULL,
    pcb_opo NVARCHAR(100) NULL,
    operation_type NVARCHAR(20) NOT NULL,
    operation_time DATETIME2 DEFAULT GETDATE(),
    operation_by NVARCHAR(100) NULL
);
CREATE INDEX idx_lplan_pcba_history_id ON dbo.lplan_pcba_history (id);
CREATE INDEX idx_lplan_pcba_history_project ON dbo.lplan_pcba_history (project, project_no);
CREATE INDEX idx_lplan_pcba_history_time ON dbo.lplan_pcba_history (operation_time DESC);
CREATE INDEX idx_lplan_pcba_history_operation ON dbo.lplan_pcba_history (operation_type);
GO

IF EXISTS (SELECT * FROM sys.triggers WHERE name = 'trg_lplan_pcba_insert') DROP TRIGGER dbo.trg_lplan_pcba_insert;
IF EXISTS (SELECT * FROM sys.triggers WHERE name = 'trg_lplan_pcba_update') DROP TRIGGER dbo.trg_lplan_pcba_update;
IF EXISTS (SELECT * FROM sys.triggers WHERE name = 'trg_lplan_pcba_delete') DROP TRIGGER dbo.trg_lplan_pcba_delete;
GO
CREATE TRIGGER trg_lplan_pcba_insert ON dbo.lplan_pcba AFTER INSERT AS BEGIN SET NOCOUNT ON;
    INSERT INTO dbo.lplan_pcba_history (id,project,project_no,pm,mc,smt_type,pcba_evb_pn,version,pcba_usage,pcb_pn,pcba_stock,pcba_opo,pcba_stock2,pcba_opo2,pcb_stock,pcb_opo,operation_type,operation_by)
    SELECT id,project,project_no,pm,mc,smt_type,pcba_evb_pn,version,pcba_usage,pcb_pn,pcba_stock,pcba_opo,pcba_stock2,pcba_opo2,pcb_stock,pcb_opo,'INSERT',created_by FROM inserted;
END
GO
CREATE TRIGGER trg_lplan_pcba_update ON dbo.lplan_pcba AFTER UPDATE AS BEGIN SET NOCOUNT ON;
    INSERT INTO dbo.lplan_pcba_history (id,project,project_no,pm,mc,smt_type,pcba_evb_pn,version,pcba_usage,pcb_pn,pcba_stock,pcba_opo,pcba_stock2,pcba_opo2,pcb_stock,pcb_opo,operation_type,operation_by)
    SELECT id,project,project_no,pm,mc,smt_type,pcba_evb_pn,version,pcba_usage,pcb_pn,pcba_stock,pcba_opo,pcba_stock2,pcba_opo2,pcb_stock,pcb_opo,'UPDATE',updated_by FROM inserted;
END
GO
CREATE TRIGGER trg_lplan_pcba_delete ON dbo.lplan_pcba AFTER DELETE AS BEGIN SET NOCOUNT ON;
    INSERT INTO dbo.lplan_pcba_history (id,project,project_no,pm,mc,smt_type,pcba_evb_pn,version,pcba_usage,pcb_pn,pcba_stock,pcba_opo,pcba_stock2,pcba_opo2,pcb_stock,pcb_opo,operation_type,operation_by)
    SELECT id,project,project_no,pm,mc,smt_type,pcba_evb_pn,version,pcba_usage,pcb_pn,pcba_stock,pcba_opo,pcba_stock2,pcba_opo2,pcb_stock,pcb_opo,'DELETE',updated_by FROM deleted;
END
GO
PRINT 'PCBA 历史表及触发器创建成功';
GO

-- ============================================================
-- 8. BOM 清单表 (lplan_bom) — scrap_rate 直接建为 NVARCHAR(1000)
-- ============================================================
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.lplan_bom') AND type in (N'U'))
BEGIN
    DROP TABLE dbo.lplan_bom;
    PRINT '已删除旧表 lplan_bom';
END
GO
CREATE TABLE dbo.lplan_bom (
    id INT IDENTITY(1,1) PRIMARY KEY,
    factory NVARCHAR(100) NULL,
    process NVARCHAR(200) NULL,
    project_list_name NVARCHAR(300) NOT NULL,
    project_group NVARCHAR(200) NULL,
    material_type NVARCHAR(100) NULL,
    model NVARCHAR(200) NULL,
    project_code NVARCHAR(200) NOT NULL,
    process_pcba_pn NVARCHAR(200) NULL,
    pcba_evb_version NVARCHAR(100) NULL,
    top_pn NVARCHAR(200) NULL,
    parent_pn NVARCHAR(200) NULL,
    bom_pn NVARCHAR(200) NOT NULL,
    version NVARCHAR(100) NULL,
    owner NVARCHAR(100) NULL,
    part_type NVARCHAR(100) NULL,
    description NVARCHAR(500) NULL,
    qty_bom NVARCHAR(100) NULL,
    scrap_rate NVARCHAR(1000) NULL,
    supplier NVARCHAR(200) NULL,
    remark NVARCHAR(500) NULL,
    alternate_group NVARCHAR(200) NULL,
    priority NVARCHAR(100) NULL,
    material_phase NVARCHAR(200) NULL,
    main_alternate_group NVARCHAR(200) NULL,
    created_at DATETIME2 DEFAULT GETDATE(),
    updated_at DATETIME2 DEFAULT GETDATE(),
    created_by NVARCHAR(100) NULL,
    updated_by NVARCHAR(100) NULL,
    is_deleted BIT DEFAULT 0
);
-- 唯一索引使用 6 字段（与业务一致）
CREATE UNIQUE INDEX idx_lplan_bom_unique ON dbo.lplan_bom (project_list_name, model, project_code, parent_pn, bom_pn, version) WHERE is_deleted = 0;
CREATE INDEX idx_lplan_bom_factory ON dbo.lplan_bom (factory);
CREATE INDEX idx_lplan_bom_project_code ON dbo.lplan_bom (project_code);
CREATE INDEX idx_lplan_bom_bom_pn ON dbo.lplan_bom (bom_pn);
CREATE INDEX idx_lplan_bom_owner ON dbo.lplan_bom (owner);
CREATE INDEX idx_lplan_bom_created_at ON dbo.lplan_bom (created_at DESC);
PRINT '表 lplan_bom 创建成功';
GO

-- ============================================================
-- 9. BOM 历史表及触发器
-- ============================================================
IF EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'dbo.lplan_bom_history') AND type in (N'U'))
BEGIN
    DROP TABLE dbo.lplan_bom_history;
    PRINT '已删除旧表 lplan_bom_history';
END
GO
CREATE TABLE dbo.lplan_bom_history (
    history_id INT IDENTITY(1,1) PRIMARY KEY,
    id INT NOT NULL,
    factory NVARCHAR(100) NULL,
    process NVARCHAR(200) NULL,
    project_list_name NVARCHAR(300) NOT NULL,
    project_group NVARCHAR(200) NULL,
    material_type NVARCHAR(100) NULL,
    model NVARCHAR(200) NULL,
    project_code NVARCHAR(200) NOT NULL,
    process_pcba_pn NVARCHAR(200) NULL,
    pcba_evb_version NVARCHAR(100) NULL,
    top_pn NVARCHAR(200) NULL,
    parent_pn NVARCHAR(200) NULL,
    bom_pn NVARCHAR(200) NOT NULL,
    version NVARCHAR(100) NULL,
    owner NVARCHAR(100) NULL,
    part_type NVARCHAR(100) NULL,
    description NVARCHAR(500) NULL,
    qty_bom NVARCHAR(100) NULL,
    scrap_rate NVARCHAR(1000) NULL,
    supplier NVARCHAR(200) NULL,
    remark NVARCHAR(500) NULL,
    alternate_group NVARCHAR(200) NULL,
    priority NVARCHAR(100) NULL,
    material_phase NVARCHAR(200) NULL,
    main_alternate_group NVARCHAR(200) NULL,
    operation_type NVARCHAR(20) NOT NULL,
    operation_time DATETIME2 DEFAULT GETDATE(),
    operation_by NVARCHAR(100) NULL
);
CREATE INDEX idx_lplan_bom_history_id ON dbo.lplan_bom_history (id);
CREATE INDEX idx_lplan_bom_history_project ON dbo.lplan_bom_history (project_list_name, project_code, bom_pn);
CREATE INDEX idx_lplan_bom_history_time ON dbo.lplan_bom_history (operation_time DESC);
CREATE INDEX idx_lplan_bom_history_operation ON dbo.lplan_bom_history (operation_type);
CREATE INDEX idx_lplan_bom_history_bom_pn ON dbo.lplan_bom_history (bom_pn);
GO

IF EXISTS (SELECT * FROM sys.triggers WHERE name = 'trg_lplan_bom_insert') DROP TRIGGER dbo.trg_lplan_bom_insert;
IF EXISTS (SELECT * FROM sys.triggers WHERE name = 'trg_lplan_bom_update') DROP TRIGGER dbo.trg_lplan_bom_update;
IF EXISTS (SELECT * FROM sys.triggers WHERE name = 'trg_lplan_bom_delete') DROP TRIGGER dbo.trg_lplan_bom_delete;
GO
CREATE TRIGGER trg_lplan_bom_insert ON dbo.lplan_bom AFTER INSERT AS BEGIN SET NOCOUNT ON;
    INSERT INTO dbo.lplan_bom_history (id,factory,process,project_list_name,project_group,material_type,model,project_code,process_pcba_pn,pcba_evb_version,top_pn,parent_pn,bom_pn,version,owner,part_type,description,qty_bom,scrap_rate,supplier,remark,alternate_group,priority,material_phase,main_alternate_group,operation_type,operation_by)
    SELECT id,factory,process,project_list_name,project_group,material_type,model,project_code,process_pcba_pn,pcba_evb_version,top_pn,parent_pn,bom_pn,version,owner,part_type,description,qty_bom,scrap_rate,supplier,remark,alternate_group,priority,material_phase,main_alternate_group,'INSERT',created_by FROM inserted;
END
GO
CREATE TRIGGER trg_lplan_bom_update ON dbo.lplan_bom AFTER UPDATE AS BEGIN SET NOCOUNT ON;
    INSERT INTO dbo.lplan_bom_history (id,factory,process,project_list_name,project_group,material_type,model,project_code,process_pcba_pn,pcba_evb_version,top_pn,parent_pn,bom_pn,version,owner,part_type,description,qty_bom,scrap_rate,supplier,remark,alternate_group,priority,material_phase,main_alternate_group,operation_type,operation_by)
    SELECT id,factory,process,project_list_name,project_group,material_type,model,project_code,process_pcba_pn,pcba_evb_version,top_pn,parent_pn,bom_pn,version,owner,part_type,description,qty_bom,scrap_rate,supplier,remark,alternate_group,priority,material_phase,main_alternate_group,'UPDATE',updated_by FROM inserted;
END
GO
CREATE TRIGGER trg_lplan_bom_delete ON dbo.lplan_bom AFTER DELETE AS BEGIN SET NOCOUNT ON;
    INSERT INTO dbo.lplan_bom_history (id,factory,process,project_list_name,project_group,material_type,model,project_code,process_pcba_pn,pcba_evb_version,top_pn,parent_pn,bom_pn,version,owner,part_type,description,qty_bom,scrap_rate,supplier,remark,alternate_group,priority,material_phase,main_alternate_group,operation_type,operation_by)
    SELECT id,factory,process,project_list_name,project_group,material_type,model,project_code,process_pcba_pn,pcba_evb_version,top_pn,parent_pn,bom_pn,version,owner,part_type,description,qty_bom,scrap_rate,supplier,remark,alternate_group,priority,material_phase,main_alternate_group,'DELETE',updated_by FROM deleted;
END
GO
PRINT 'BOM 历史表及触发器创建成功';
GO

-- ============================================================
-- 10. lplan_pcba / lplan_bom 增加 year 字段（若不存在）
-- 说明：ALTER 与 UPDATE 必须分批次执行，否则同批编译时 [year] 尚未存在会报“列名无效”
-- ============================================================
IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.lplan_pcba') AND name = 'year')
BEGIN
    ALTER TABLE dbo.lplan_pcba ADD [year] INT NULL;
    PRINT 'lplan_pcba 已添加 year 列';
END
GO
UPDATE dbo.lplan_pcba SET [year] = YEAR(GETDATE()) WHERE [year] IS NULL;
IF NOT EXISTS (SELECT * FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.lplan_pcba') AND name = 'idx_lplan_pcba_year')
BEGIN
    CREATE INDEX idx_lplan_pcba_year ON dbo.lplan_pcba ([year]);
    PRINT 'lplan_pcba 已创建 year 索引';
END
GO

IF NOT EXISTS (SELECT * FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.lplan_bom') AND name = 'year')
BEGIN
    ALTER TABLE dbo.lplan_bom ADD [year] INT NULL;
    PRINT 'lplan_bom 已添加 year 列';
END
GO
UPDATE dbo.lplan_bom SET [year] = YEAR(GETDATE()) WHERE [year] IS NULL;
IF NOT EXISTS (SELECT * FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.lplan_bom') AND name = 'idx_lplan_bom_year')
BEGIN
    CREATE INDEX idx_lplan_bom_year ON dbo.lplan_bom ([year]);
    PRINT 'lplan_bom 已创建 year 索引';
END
GO

-- ============================================================
-- 11. lplan_bom / lplan_bom_history scrap_rate 扩展为 1000（若当前为 100）
-- ============================================================
IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA='dbo' AND TABLE_NAME='lplan_bom' AND COLUMN_NAME='scrap_rate' AND CHARACTER_MAXIMUM_LENGTH < 1000)
BEGIN
    ALTER TABLE dbo.lplan_bom ALTER COLUMN scrap_rate NVARCHAR(1000) NULL;
    PRINT 'lplan_bom.scrap_rate 已扩展为 NVARCHAR(1000)';
END
IF EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA='dbo' AND TABLE_NAME='lplan_bom_history' AND COLUMN_NAME='scrap_rate' AND CHARACTER_MAXIMUM_LENGTH < 1000)
BEGIN
    ALTER TABLE dbo.lplan_bom_history ALTER COLUMN scrap_rate NVARCHAR(1000) NULL;
    PRINT 'lplan_bom_history.scrap_rate 已扩展为 NVARCHAR(1000)';
END
GO

-- ============================================================
-- 12. 周列 JSON 字段名（API / 导入 JSON）说明（非 DDL）
-- ============================================================
-- lplan_basic_data 的 period_* 物理列名与顺序未变。
-- 光学等接口中 Map 的「周列键」由旧格式「M/d`M/d」改为「yyyy/M/d」锚点（每月 1、8、15、22），
-- 与前端 /lplan、/lplanReport 表头一致。若 lplan_import_master.data_json 等仍存旧键，需按年重导或脚本迁移键名。

-- ============================================================
-- 13. LPlan 单元格备注表（按表格 tab 维度隔离）
-- ============================================================
IF OBJECT_ID(N'dbo.lplan_cell_note', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.lplan_cell_note (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_lplan_cell_note PRIMARY KEY,
        year INT NOT NULL,
        table_tab NVARCHAR(64) NOT NULL,
        pc NVARCHAR(255) NULL,
        product_group NVARCHAR(255) NULL,
        pm NVARCHAR(255) NULL,
        project_name NVARCHAR(255) NULL,
        project_code NVARCHAR(255) NULL,
        site NVARCHAR(255) NULL,
        line_type NVARCHAR(255) NULL,
        process NVARCHAR(255) NULL,
        process_cycle NVARCHAR(255) NULL,
        item NVARCHAR(255) NULL,
        column_key NVARCHAR(255) NULL,
        note_content NVARCHAR(1000) NOT NULL,
        created_at DATETIME2(0) NOT NULL CONSTRAINT DF_lplan_cell_note_created_at DEFAULT SYSUTCDATETIME()
    );
    CREATE INDEX idx_lplan_cell_note_lookup
        ON dbo.lplan_cell_note(year, table_tab, project_name, project_code, item, column_key, created_at);
    PRINT '表 lplan_cell_note 创建成功';
END
ELSE
BEGIN
    PRINT '表 lplan_cell_note 已存在';
END
GO

PRINT '========== LPlan Base & Report 建表脚本结束 ==========';
GO
