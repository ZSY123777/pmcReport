import { listProjectList as listProjectListInventory } from '../pvaInventoryEdit/api/pva'
import { listProjectList as listProjectListOpo } from '../pvaOpoEdit/api/pva'

const nameSetByKey = new Map()

function normName(v) {
  return String(v || '').trim()
}

function addName(set, v) {
  const n = normName(v)
  if (n) set.add(n.toUpperCase())
}

export function buildProjectListNameSet(rows) {
  const set = new Set()
  for (const row of rows || []) {
    addName(set, row.ProjectName)
    addName(set, row.ProjectNameMerged)
    addName(set, row.ProjectAlias)
    addName(set, row['项目名称'])
    addName(set, row['项目名称合并'])
  }
  return set
}

async function loadNameSet(cacheKey, fetcher) {
  if (nameSetByKey.has(cacheKey)) {
    return nameSetByKey.get(cacheKey)
  }
  const pending = (async () => {
    const res = await fetcher()
    const data = res.data?.data || {}
    const set = buildProjectListNameSet(data.rows || [])
    nameSetByKey.set(cacheKey, set)
    return set
  })()
  nameSetByKey.set(cacheKey, pending)
  return pending
}

export function inventoryProjectListNameSet() {
  return loadNameSet('inv', () => listProjectListInventory())
}

export function opoProjectListNameSet() {
  return loadNameSet('opo', () => listProjectListOpo())
}

/**
 * @param {{ materialNo?: string, projectName?: string }[]} items
 * @returns {string|null} 首条错误文案
 */
export function firstInvalidProjectName(items, nameSet) {
  for (const item of items || []) {
    const name = normName(item.projectName)
    if (!name) continue
    if (!nameSet.has(name.toUpperCase())) {
      const label = item.materialNo ? `物料号 ${item.materialNo}` : '当前行'
      return `${label}：项目名称「${name}」不在项目清单内`
    }
  }
  return null
}

export function collectChangedProjectNames(rows, buildChangedFields) {
  const out = []
  for (const row of rows || []) {
    const changed = buildChangedFields(row)
    if (changed.ProjectName == null) continue
    out.push({
      materialNo: row.MaterialNo == null ? '' : String(row.MaterialNo),
      projectName: changed.ProjectName
    })
  }
  return out
}
