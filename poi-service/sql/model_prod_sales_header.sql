-- 机种产销：各步骤表头列（列号 + 表头名 + 分行/合并）
-- 开发库 BudgetDB / 生产库 ProjMTR，在目标库执行一次
-- 改表头或分行/合并规则时改本表数据即可，不必改代码

IF OBJECT_ID(N'dbo.model_prod_sales_header_step', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_header_step (
        step_key      NVARCHAR(32)  NOT NULL,
        title         NVARCHAR(128) NOT NULL,
        note          NVARCHAR(500) NULL,
        needs_period  BIT           NOT NULL CONSTRAINT DF_mps_hdr_step_period DEFAULT 0,
        sort_order    INT           NOT NULL CONSTRAINT DF_mps_hdr_step_sort DEFAULT 0,
        updated_at    DATETIME2     NOT NULL CONSTRAINT DF_mps_hdr_step_updated DEFAULT SYSDATETIME(),
        CONSTRAINT PK_model_prod_sales_header_step PRIMARY KEY (step_key)
    );
END
GO

IF OBJECT_ID(N'dbo.model_prod_sales_header_col', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.model_prod_sales_header_col (
        id            BIGINT IDENTITY(1,1) NOT NULL,
        -- 配置域：public / master / plant / fill（UI 步骤映射到这些域）
        scope_key     NVARCHAR(32)  NOT NULL,
        section_name  NVARCHAR(64)  NULL,
        sort_order    INT           NOT NULL,
        col_letter    NVARCHAR(16)  NULL,
        col_index     INT           NULL,
        header_name   NVARCHAR(128) NOT NULL,
        -- 分行 = 每业务行各自一格；合并 = 同一套产品多行纵向合并
        row_mode      NVARCHAR(16)  NOT NULL,
        -- NULL=固定列；plant_months / plant_total / plant_remark / plant_weeks /
        -- fill_history_weeks / fill_near_weeks / fill_far_months = 按月版本展开
        expand_rule   NVARCHAR(32)  NULL,
        is_hidden     BIT           NOT NULL CONSTRAINT DF_mps_hdr_col_hidden DEFAULT 0,
        enabled       BIT           NOT NULL CONSTRAINT DF_mps_hdr_col_enabled DEFAULT 1,
        remark        NVARCHAR(256) NULL,
        updated_at    DATETIME2     NOT NULL CONSTRAINT DF_mps_hdr_col_updated DEFAULT SYSDATETIME(),
        CONSTRAINT PK_model_prod_sales_header_col PRIMARY KEY (id)
    );
    CREATE INDEX IX_mps_hdr_col_scope ON dbo.model_prod_sales_header_col(scope_key, sort_order);
END
GO

-- ---------- 步骤说明（UI 六步） ----------
MERGE dbo.model_prod_sales_header_step AS t
USING (VALUES
    (N'public',  N'一、公共数据 · 表头',   N'PCS_DP_DETAIL 上传模板，列从 A 起；均为分行。', 0, 1),
    (N'master',  N'二、项目信息 · 表头',   N'项目信息上传模板 A–S（含总生产周期、PIC版本）；均为分行（一行一个项目）。', 0, 2),
    (N'export',  N'三、生成产销表 · 表头', N'产销表：A–S 项目信息为合并，T 类别及月/Total/备注/周为分行；动态列仅今年+明年。', 1, 3),
    (N'output',  N'四、产销表存储 · 表头', N'与第三步产销表同结构。', 1, 4),
    (N'confirm', N'五、确认产销表 · 表头', N'与第三步产销表同结构。', 1, 5),
    (N'rollup',  N'六、产销汇总 · 表头',   N'厂别表/汇总同产销表；项目汇总为填写模板（项目信息列合并，业务分类与动态列分行）。', 1, 6)
) AS s(step_key, title, note, needs_period, sort_order)
ON t.step_key = s.step_key
WHEN MATCHED THEN UPDATE SET
    title = s.title, note = s.note, needs_period = s.needs_period,
    sort_order = s.sort_order, updated_at = SYSDATETIME()
WHEN NOT MATCHED THEN INSERT (step_key, title, note, needs_period, sort_order)
VALUES (s.step_key, s.title, s.note, s.needs_period, s.sort_order);
GO

-- 已有列配置时不重复灌入（清空后可再执行本段）
IF NOT EXISTS (SELECT 1 FROM dbo.model_prod_sales_header_col)
BEGIN
    -- ===== public：PCS_DP_DETAIL =====
    INSERT INTO dbo.model_prod_sales_header_col
        (scope_key, section_name, sort_order, col_letter, col_index, header_name, row_mode, expand_rule)
    VALUES
    (N'public', N'PCS_DP_DETAIL', 1,  N'A', 0,  N'业务分类', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 2,  N'B', 1,  N'厂区', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 3,  N'C', 2,  N'客户', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 4,  N'D', 3,  N'国别', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 5,  N'E', 4,  N'系列', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 6,  N'F', 5,  N'机种', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 7,  N'G', 6,  N'光源类型', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 8,  N'H', 7,  N'模块类型', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 9,  N'I', 8,  N'项目号', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 10, N'J', 9,  N'项目描述', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 11, N'K', 10, N'版本', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 12, N'L', 11, N'状态', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 13, N'M', 12, N'应用场景', N'分行', NULL),
    (N'public', N'PCS_DP_DETAIL', 14, N'N', 13, N'备注', N'分行', NULL);

    -- ===== master：项目信息（分行） =====
    INSERT INTO dbo.model_prod_sales_header_col
        (scope_key, section_name, sort_order, col_letter, col_index, header_name, row_mode, expand_rule)
    VALUES
    (N'master', NULL, 1,  N'A', 0,  N'部门', N'分行', NULL),
    (N'master', NULL, 2,  N'B', 1,  N'速率', N'分行', NULL),
    (N'master', NULL, 3,  N'C', 2,  N'量产PC', N'分行', NULL),
    (N'master', NULL, 4,  N'D', 3,  N'项目号', N'分行', NULL),
    (N'master', NULL, 5,  N'E', 4,  N'RD/智禾 PC', N'分行', NULL),
    (N'master', NULL, 6,  N'F', 5,  N'SM/MM', N'分行', NULL),
    (N'master', NULL, 7,  N'G', 6,  N'平台', N'分行', NULL),
    (N'master', NULL, 8,  N'H', 7,  N'大机种', N'分行', NULL),
    (N'master', NULL, 9,  N'I', 8,  N'机种-DP/MRP', N'分行', NULL),
    (N'master', NULL, 10, N'J', 9,  N'客户', N'分行', NULL),
    (N'master', NULL, 11, N'K', 10, N'配置', N'分行', NULL),
    (N'master', NULL, 12, N'L', 11, N'上月未开工单', N'分行', NULL),
    (N'master', NULL, 13, N'M', 12, N'WIP(换算成模块产出)', N'分行', NULL),
    (N'master', NULL, 14, N'N', 13, N'Module 库存', N'分行', NULL),
    (N'master', NULL, 15, N'O', 14, N'VIM库存', N'分行', NULL),
    (N'master', NULL, 16, N'P', 15, N'未清销售PO', N'分行', NULL),
    (N'master', NULL, 17, N'Q', 16, N'Total良率', N'分行', NULL),
    (N'master', NULL, 18, N'R', 17, N'总生产周期', N'分行', NULL),
    (N'master', NULL, 19, N'S', 18, N'PIC版本', N'分行', NULL),
    (N'master', NULL, 20, N'T', 19, N'倍数', N'分行', NULL);

    -- ===== plant：产销表 / 厂别表 / 汇总（A–R 合并，其余分行） =====
    INSERT INTO dbo.model_prod_sales_header_col
        (scope_key, section_name, sort_order, col_letter, col_index, header_name, row_mode, expand_rule)
    VALUES
    (N'plant', N'厂别表 / 汇总', 1,  N'A', 0,  N'部门', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 2,  N'B', 1,  N'速率', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 3,  N'C', 2,  N'量产PC', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 4,  N'D', 3,  N'项目号', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 5,  N'E', 4,  N'RD/智禾 PC', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 6,  N'F', 5,  N'SM/MM', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 7,  N'G', 6,  N'平台', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 8,  N'H', 7,  N'大机种', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 9,  N'I', 8,  N'机种-DP/MRP', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 10, N'J', 9,  N'客户', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 11, N'K', 10, N'配置', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 12, N'L', 11, N'上月未开工单', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 13, N'M', 12, N'WIP(换算成模块产出)', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 14, N'N', 13, N'Module 库存', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 15, N'O', 14, N'VIM库存', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 16, N'P', 15, N'未清销售PO', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 17, N'Q', 16, N'Total良率', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 18, N'R', 17, N'总生产周期', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 19, N'S', 18, N'PIC版本', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 20, N'T', 19, N'倍数', N'合并', NULL),
    (N'plant', N'厂别表 / 汇总', 21, N'U', 20, N'类别', N'分行', NULL),
    (N'plant', N'厂别表 / 汇总', 22, N'V', 21, N'月份', N'分行', N'plant_months'),
    (N'plant', N'厂别表 / 汇总', 23, NULL, NULL, N'Total', N'分行', N'plant_total'),
    (N'plant', N'厂别表 / 汇总', 24, NULL, NULL, N'备注', N'分行', N'plant_remark'),
    (N'plant', N'厂别表 / 汇总', 25, NULL, NULL, N'周日期', N'分行', N'plant_weeks');

    -- ===== fill：填写模板 / 项目汇总（项目信息合并，业务分类与动态列分行） =====
    INSERT INTO dbo.model_prod_sales_header_col
        (scope_key, section_name, sort_order, col_letter, col_index, header_name, row_mode, expand_rule)
    VALUES
    (N'fill', N'项目汇总', 1,  N'A', 0,  N'部门', N'合并', NULL),
    (N'fill', N'项目汇总', 2,  N'B', 1,  N'速率', N'合并', NULL),
    (N'fill', N'项目汇总', 3,  N'C', 2,  N'量产PC', N'合并', NULL),
    (N'fill', N'项目汇总', 4,  N'D', 3,  N'项目号', N'合并', NULL),
    (N'fill', N'项目汇总', 5,  N'E', 4,  N'RD/智禾 PC', N'合并', NULL),
    (N'fill', N'项目汇总', 6,  N'F', 5,  N'SM/MM', N'合并', NULL),
    (N'fill', N'项目汇总', 7,  N'G', 6,  N'平台', N'合并', NULL),
    (N'fill', N'项目汇总', 8,  N'H', 7,  N'大机种', N'合并', NULL),
    (N'fill', N'项目汇总', 9,  N'I', 8,  N'机种-DP/MRP', N'合并', NULL),
    (N'fill', N'项目汇总', 10, N'J', 9,  N'客户', N'合并', NULL),
    (N'fill', N'项目汇总', 11, N'K', 10, N'配置', N'合并', NULL),
    (N'fill', N'项目汇总', 12, N'L', 11, N'上月未开工单', N'合并', NULL),
    (N'fill', N'项目汇总', 13, N'M', 12, N'WIP(换算成模块产出)', N'合并', NULL),
    (N'fill', N'项目汇总', 14, N'N', 13, N'Module 库存', N'合并', NULL),
    (N'fill', N'项目汇总', 15, N'O', 14, N'VIM库存', N'合并', NULL),
    (N'fill', N'项目汇总', 16, N'P', 15, N'未清销售PO', N'合并', NULL),
    (N'fill', N'项目汇总', 17, N'Q', 16, N'Total良率', N'合并', NULL),
    (N'fill', N'项目汇总', 18, N'R', 17, N'总生产周期', N'合并', NULL),
    (N'fill', N'项目汇总', 19, N'S', 18, N'PIC版本', N'合并', NULL),
    (N'fill', N'项目汇总', 20, N'T', 19, N'倍数', N'合并', NULL),
    (N'fill', N'项目汇总', 21, N'U', 20, N'业务分类', N'分行', NULL),
    (N'fill', N'项目汇总', 22, N'V', 21, N'历史周', N'分行', N'fill_history_weeks'),
    (N'fill', N'项目汇总', 23, NULL, NULL, N'近窗周', N'分行', N'fill_near_weeks'),
    (N'fill', N'项目汇总', 24, NULL, NULL, N'远月', N'分行', N'fill_far_months');
END
GO

-- 隐藏字段：新库已含 is_hidden；已有库请再执行 model_prod_sales_header_patch_hidden.sql
