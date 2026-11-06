-- =============================================================================
-- 正式库：只追加「还没有」的待开发菜单（物料计划 / 调拨仓）
-- 库：ProjMTR.dbo.menu_config（config_key = main）
-- 做法：保留正式库现有 JSON，仅向对应一级菜单的 sections 末尾追加缺项。
-- 不覆盖其它分组；已含 mpBasicData 则跳过（可重复执行）。
--
-- 本脚本故意不含分号 ; —— Navicat 默认按 ; 拆批时，@变量无法跨批，
-- 会误报「必须声明标量变量 @cfg」。整文件一次执行即可（分隔符 GO 或 ; 都行）。
-- =============================================================================

SET NOCOUNT ON

IF OBJECT_ID(N'dbo.menu_config', N'U') IS NULL
BEGIN
    RAISERROR(N'menu_config 表不存在，请先执行 menu_config.sql', 16, 1)
    RETURN
END

DECLARE @cfg NVARCHAR(MAX) =
(
    SELECT config_json FROM dbo.menu_config WHERE config_key = N'main'
)

IF @cfg IS NULL OR LTRIM(RTRIM(@cfg)) = N''
BEGIN
    RAISERROR(N'menu_config.main 无配置，请先在菜单配置页保存一次基准菜单', 16, 1)
    RETURN
END

IF @cfg LIKE N'%mpBasicData%' AND @cfg LIKE N'%基础数据（待开发）%'
BEGIN
    PRINT N'[skip] 正式库已含待开发菜单，无需再追加'
    RETURN
END

-- 仅缺项片段（不是整份菜单）
DECLARE @mpAdd NVARCHAR(MAX) = N'
{"id":"mpMasterData","title":"主数据","items":[
  {"id":"mpBasicData","label":"基础数据：来源 SAP 物料主数据（功能待开发）","desc":"基础数据（待开发）","custom":true,"pageKey":"mpBasicData"},
  {"id":"mpProjectBom","label":"项目BOM清单（功能待开发）","desc":"项目BOM清单（待开发）","custom":true,"pageKey":"mpProjectBom"},
  {"id":"mpAltMaterialLib","label":"替代料库：从项目BOM清单获取（功能待开发）","desc":"替代料库（待开发）","custom":true,"pageKey":"mpAltMaterialLib"},
  {"id":"mpStockOpoQuery","label":"库存/OPO数据查询：来源 SAP（功能待开发）","desc":"库存/OPO数据查询（待开发）","custom":true,"pageKey":"mpStockOpoQuery"},
  {"id":"mpProjSapModel","label":"项目代码对应 SAP 机种代码（功能待开发）","desc":"项目代码对应SAP机种代码（待开发）","custom":true,"pageKey":"mpProjSapModel"},
  {"id":"mpPartReconcile","label":"料号对账（功能待开发）","desc":"料号对账（待开发）","custom":true,"pageKey":"mpPartReconcile"}
]},
{"id":"mpDemand","title":"物料需求","items":[
  {"id":"mpReqMgmt","label":"需求管理：版本变化差异对比（功能待开发）","desc":"需求管理（待开发）","custom":true,"pageKey":"mpReqMgmt"},
  {"id":"mpPlanCalc","label":"物料计划：BOM×需求−库存/在途自动算缺料，支持滚动调整（功能待开发）","desc":"物料计划（待开发）","custom":true,"pageKey":"mpPlanCalc"}
]},
{"id":"mpOrderTrack","title":"下单与交期跟踪","items":[
  {"id":"mpOrderDelivery","label":"下单与交期跟踪：缺料计算后生成下单明细，人工审核后提交（功能待开发）","desc":"下单与交期跟踪（待开发）","custom":true,"pageKey":"mpOrderDelivery"}
]},
{"id":"mpShortageRisk","title":"缺料风险管理","items":[
  {"id":"mpBottleneckBoard","label":"瓶颈物料看板（功能待开发）","desc":"瓶颈物料看板（待开发）","custom":true,"pageKey":"mpBottleneckBoard"}
]},
{"id":"mpSmt","title":"SMT相关","items":[
  {"id":"mpExpiryRecheck","label":"过期重检：放入 MC 确认（功能待开发）","desc":"过期重检（待开发）","custom":true,"pageKey":"mpExpiryRecheck"}
]}'

DECLARE @twAdd NVARCHAR(MAX) = N'
{"id":"twInventory","title":"库存管理","items":[
  {"id":"twInventoryBoard","label":"盘点结果分析看板（功能待开发）","desc":"盘点结果分析看板（待开发）","custom":true,"pageKey":"twInventoryBoard"}
]},
{"id":"twTransfer","title":"调拨管理","items":[
  {"id":"twOutsourceCoord","label":"外协调料：索米、富钧等（功能待开发）","desc":"外协调料（待开发）","custom":true,"pageKey":"twOutsourceCoord"}
]}'

DECLARE @groups TABLE (
    ord INT NOT NULL,
    gid NVARCHAR(128) NULL,
    gtitle NVARCHAR(256) NULL,
    gobj NVARCHAR(MAX) NOT NULL
)

INSERT INTO @groups (ord, gid, gtitle, gobj)
SELECT
    CAST([key] AS INT),
    JSON_VALUE([value], '$.id'),
    JSON_VALUE([value], '$.title'),
    [value]
FROM OPENJSON(@cfg, '$.groups')

IF NOT EXISTS (
    SELECT 1 FROM @groups
    WHERE gid IN (N'mcControl', N'materialPlan')
       OR gtitle IN (N'物料计划', N'MC｜物料控制')
)
BEGIN
    RAISERROR(N'正式库未找到一级菜单「物料计划」(mcControl)，请先在菜单配置里建好该分组', 16, 1)
    RETURN
END

IF NOT EXISTS (
    SELECT 1 FROM @groups
    WHERE gid IN (N'materialExec', N'transferWh')
       OR gtitle IN (N'调拨仓', N'物料员｜物料执行')
)
BEGIN
    RAISERROR(N'正式库未找到一级菜单「调拨仓」(materialExec)，请先在菜单配置里建好该分组', 16, 1)
    RETURN
END

-- 向「物料计划」sections 追加
UPDATE g
SET gobj = (
    SELECT
        CASE
            WHEN JSON_QUERY(g.gobj, '$.sections') IS NULL
                 OR JSON_QUERY(g.gobj, '$.sections') = N'[]'
            THEN JSON_MODIFY(
                    JSON_MODIFY(g.gobj, '$.title', N'物料计划'),
                    '$.sections',
                    JSON_QUERY(N'[' + @mpAdd + N']')
                 )
            ELSE JSON_MODIFY(
                    JSON_MODIFY(g.gobj, '$.title', N'物料计划'),
                    '$.sections',
                    JSON_QUERY(
                        STUFF(JSON_QUERY(g.gobj, '$.sections'),
                              LEN(JSON_QUERY(g.gobj, '$.sections')), 1, N',')
                        + @mpAdd + N']'
                    )
                 )
        END
)
FROM @groups g
WHERE g.gid IN (N'mcControl', N'materialPlan')
   OR g.gtitle IN (N'物料计划', N'MC｜物料控制')

-- 向「调拨仓」sections 追加
UPDATE g
SET gobj = (
    SELECT
        CASE
            WHEN JSON_QUERY(g.gobj, '$.sections') IS NULL
                 OR JSON_QUERY(g.gobj, '$.sections') = N'[]'
            THEN JSON_MODIFY(
                    JSON_MODIFY(g.gobj, '$.title', N'调拨仓'),
                    '$.sections',
                    JSON_QUERY(N'[' + @twAdd + N']')
                 )
            ELSE JSON_MODIFY(
                    JSON_MODIFY(g.gobj, '$.title', N'调拨仓'),
                    '$.sections',
                    JSON_QUERY(
                        STUFF(JSON_QUERY(g.gobj, '$.sections'),
                              LEN(JSON_QUERY(g.gobj, '$.sections')), 1, N',')
                        + @twAdd + N']'
                    )
                 )
        END
)
FROM @groups g
WHERE g.gid IN (N'materialExec', N'transferWh')
   OR g.gtitle IN (N'调拨仓', N'物料员｜物料执行')

DECLARE @newGroupsJson NVARCHAR(MAX)
SELECT @newGroupsJson = N'[' + STRING_AGG(gobj, N',') WITHIN GROUP (ORDER BY ord) + N']'
FROM @groups

DECLARE @newCfg NVARCHAR(MAX) =
    JSON_MODIFY(@cfg, '$.groups', JSON_QUERY(@newGroupsJson))

UPDATE dbo.menu_config
SET config_json = @newCfg,
    updated_by = N'sql-add-pending',
    updated_at = SYSUTCDATETIME()
WHERE config_key = N'main'

PRINT N'[ok] 已向正式库「物料计划」「调拨仓」追加待开发菜单（仅追加缺项）'
GO
