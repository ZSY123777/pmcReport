/**
 * 基于正式库现有 menu_config，只合并「物料计划 / 调拨仓」待开发缺项，
 * 生成正式库专用、只执行一次的 SQL 补丁。
 *
 * 用法（仓库根目录）:
 *   node poi-service/sql/_gen_prod_menu_pending_patch.js .tmp-prod-menu.json
 */
const fs = require('fs')
const path = require('path')
const { serializeMenuConfig, buildEditableGroups } = require('../../budget/src/shared/menuConfig.js')

const inJson = process.argv[2] || path.resolve(__dirname, '../../.tmp-prod-menu.json')
const outSql = path.join(__dirname, 'patch_menu_material_plan_transfer_wh_prod.sql')

const cfg = JSON.parse(fs.readFileSync(inJson, 'utf8'))
if (!Array.isArray(cfg.groups)) throw new Error('invalid menu config: no groups')

const scaffold = buildEditableGroups(null).filter(
  (g) => g.id === 'materialPlan' || g.id === 'transferWh'
)
const scJson = serializeMenuConfig(scaffold).groups
for (const g of scJson) {
  const walk = (items) =>
    (items || []).forEach((it) => {
      if (String(it.id || '').startsWith('mp') || String(it.id || '').startsWith('tw')) {
        it.custom = true
        it.pageKey = it.pageKey || it.id
      }
    })
  ;(g.sections || []).forEach((s) => walk(s.items))
  walk(g.items)
}
const byId = Object.fromEntries(scJson.map((g) => [g.id, g]))

function existingIds(group) {
  const ids = new Set()
  const mark = (items) => (items || []).forEach((i) => i?.id && ids.add(i.id))
  ;(group.sections || []).forEach((s) => mark(s.items))
  mark(group.items)
  return ids
}

function mergeSections(target, source) {
  if (!target.sections) target.sections = []
  // 若目标只有扁平 items、没有 sections，先保留扁平项，再追加新 sections
  const present = existingIds(target)
  for (const sec of source.sections || []) {
    const existingSec = target.sections.find((s) => s.id === sec.id || s.title === sec.title)
    if (existingSec) {
      if (!existingSec.items) existingSec.items = []
      for (const it of sec.items || []) {
        if (!present.has(it.id)) {
          existingSec.items.push(it)
          present.add(it.id)
        }
      }
    } else {
      const items = (sec.items || []).filter((it) => !present.has(it.id))
      items.forEach((it) => present.add(it.id))
      if (items.length) target.sections.push({ id: sec.id, title: sec.title, items })
    }
  }
}

function findOrCreateGroup(groups, { ids, titles, fallback }) {
  let g = groups.find((x) => ids.includes(x.id) || titles.includes(x.title))
  if (!g) {
    g = JSON.parse(JSON.stringify(fallback))
    groups.push(g)
  }
  return g
}

const mp = findOrCreateGroup(cfg.groups, {
  ids: ['mcControl', 'materialPlan'],
  titles: ['物料计划', 'MC｜物料控制'],
  fallback: byId.materialPlan
})
const tw = findOrCreateGroup(cfg.groups, {
  ids: ['materialExec', 'transferWh'],
  titles: ['调拨仓', '物料员｜物料执行'],
  fallback: byId.transferWh
})

// 标题统一为业务名（不改 id，避免打乱已有归属）
if (mp.id === 'mcControl' || mp.id === 'materialPlan' || mp.title.includes('物料')) {
  mp.title = '物料计划'
}
if (tw.id === 'materialExec' || tw.id === 'transferWh' || tw.title.includes('调拨')) {
  tw.title = '调拨仓'
}

mergeSections(mp, byId.materialPlan)
mergeSections(tw, byId.transferWh)
cfg.version = 2

const outJson = JSON.stringify(cfg)
const sqlLiteral = outJson.replace(/'/g, "''")

const sql = `-- 正式库菜单配置补丁：仅合并「物料计划」「调拨仓」导图缺项（待开发）
-- 库：ProjMTR.dbo.menu_config（config_key = main）
-- 基于正式库现有 JSON 合并生成，不是本地 BudgetDB 整份覆盖。
-- 【只执行一次】已含正确节点则跳过；勿重复执行以免覆盖后续菜单配置页改动。
-- 生成：node poi-service/sql/_gen_prod_menu_pending_patch.js .tmp-prod-menu.json

IF OBJECT_ID(N'dbo.menu_config', N'U') IS NULL
BEGIN
    RAISERROR(N'menu_config 表不存在，请先执行 menu_config.sql', 16, 1);
    RETURN;
END
GO

IF EXISTS (
    SELECT 1 FROM dbo.menu_config
    WHERE config_key = N'main'
      AND config_json LIKE N'%mpBasicData%'
      AND config_json LIKE N'%基础数据（待开发）%'
)
BEGIN
    PRINT N'[skip] 正式库 menu_config 已含物料计划待开发节点，本补丁只执行一次，已跳过';
END
ELSE
BEGIN
    UPDATE dbo.menu_config
    SET config_json = N'${sqlLiteral}',
        updated_by = N'sql-patch-prod-once',
        updated_at = SYSUTCDATETIME()
    WHERE config_key = N'main';

    IF @@ROWCOUNT = 0
    BEGIN
        INSERT INTO dbo.menu_config (config_key, config_json, updated_by, created_at, updated_at)
        VALUES (N'main', N'${sqlLiteral}', N'sql-patch-prod-once', SYSUTCDATETIME(), SYSUTCDATETIME());
    END

    PRINT N'[ok] 正式库 menu_config 已合并物料计划/调拨仓待开发节点（仅此一次）';
END
GO
`

fs.writeFileSync(outSql, '\ufeff' + sql, 'utf8')
fs.writeFileSync(path.join(__dirname, '_prod_menu_merged.json'), outJson, 'utf8')

const addedMp = (mp.sections || []).filter((s) => String(s.id || '').startsWith('mp'))
const addedTw = (tw.sections || []).filter((s) => String(s.id || '').startsWith('tw'))
console.log('wrote', outSql)
console.log('mp group', mp.id, mp.title, '→', addedMp.map((s) => `${s.title}(${s.items.length})`).join(', '))
console.log('tw group', tw.id, tw.title, '→', addedTw.map((s) => `${s.title}(${s.items.length})`).join(', '))
console.log('total groups', cfg.groups.length, 'json chars', outJson.length)
