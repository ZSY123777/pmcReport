-- ============================================================
-- Demand Plan：项目导入序号排序迁移脚本（一次执行）
-- 目标：
-- 1) demand_plan_data 增加 project_sort_order（项目级排序号）
-- 2) 创建 (year, project_sort_order) 索引
-- 3) 为历史数据回填 project_sort_order（按每年项目最早 id 顺序）
-- 说明：
-- - 幂等，可重复执行
-- - 不删除任何数据
-- ============================================================

SET NOCOUNT ON;
PRINT '========== demand_plan_data project_sort_order 迁移开始 =========='; 
GO

-- 可按需手工指定数据库
-- USE ProjMTR;
-- GO

IF OBJECT_ID(N'dbo.demand_plan_data', N'U') IS NULL
BEGIN
    PRINT '错误：表 dbo.demand_plan_data 不存在，终止执行';
    RETURN;
END
GO

-- 1) 新增字段：project_sort_order
IF COL_LENGTH('dbo.demand_plan_data', 'project_sort_order') IS NULL
BEGIN
    ALTER TABLE dbo.demand_plan_data ADD project_sort_order INT NULL;
    PRINT '已添加字段 dbo.demand_plan_data.project_sort_order';
END
ELSE
BEGIN
    PRINT '字段 dbo.demand_plan_data.project_sort_order 已存在';
END
GO

-- 2) 新增索引：按年份+项目排序号
IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = N'idx_demand_plan_data_year_sort'
      AND object_id = OBJECT_ID(N'dbo.demand_plan_data')
)
BEGIN
    CREATE INDEX idx_demand_plan_data_year_sort
        ON dbo.demand_plan_data (year, project_sort_order);
    PRINT '已创建索引 idx_demand_plan_data_year_sort';
END
ELSE
BEGIN
    PRINT '索引 idx_demand_plan_data_year_sort 已存在';
END
GO

-- 3) 历史数据回填排序号
-- 规则：同一年内，按项目维度 key 的最小 id 作为项目首次出现顺序；
--      再对项目进行 DENSE_RANK，得到 project_sort_order（从 1 开始）。
;WITH project_seed AS (
    SELECT
        year,
        ISNULL(pc, '') AS pc_n,
        ISNULL(product_group, '') AS pg_n,
        ISNULL(pm, '') AS pm_n,
        ISNULL(project_name, '') AS pn_n,
        ISNULL(project_code, '') AS pcode_n,
        ISNULL(site, '') AS site_n,
        ISNULL(line_type, '') AS lt_n,
        ISNULL(process, '') AS proc_n,
        MIN(id) AS min_id
    FROM dbo.demand_plan_data
    GROUP BY
        year,
        ISNULL(pc, ''),
        ISNULL(product_group, ''),
        ISNULL(pm, ''),
        ISNULL(project_name, ''),
        ISNULL(project_code, ''),
        ISNULL(site, ''),
        ISNULL(line_type, ''),
        ISNULL(process, '')
),
project_rank AS (
    SELECT
        year, pc_n, pg_n, pm_n, pn_n, pcode_n, site_n, lt_n, proc_n,
        DENSE_RANK() OVER (PARTITION BY year ORDER BY min_id ASC) AS sort_no
    FROM project_seed
)
UPDATE t
SET t.project_sort_order = r.sort_no
FROM dbo.demand_plan_data t
INNER JOIN project_rank r
    ON t.year = r.year
   AND ISNULL(t.pc, '') = r.pc_n
   AND ISNULL(t.product_group, '') = r.pg_n
   AND ISNULL(t.pm, '') = r.pm_n
   AND ISNULL(t.project_name, '') = r.pn_n
   AND ISNULL(t.project_code, '') = r.pcode_n
   AND ISNULL(t.site, '') = r.site_n
   AND ISNULL(t.line_type, '') = r.lt_n
   AND ISNULL(t.process, '') = r.proc_n
WHERE t.project_sort_order IS NULL;
GO

-- 4) 快速校验
SELECT TOP 20
    year, pc, product_group, pm, project_name, project_code, site, line_type, process, item, project_sort_order, id
FROM dbo.demand_plan_data
ORDER BY
    year ASC,
    ISNULL(project_sort_order, 2147483647) ASC,
    CASE LOWER(LTRIM(RTRIM(ISNULL(item, ''))))
        WHEN 'plan input' THEN 1
        WHEN 'real input' THEN 2
        WHEN 'plan output' THEN 3
        ELSE 99
    END ASC,
    id ASC;
GO

PRINT '========== demand_plan_data project_sort_order 迁移完成 =========='; 
GO

