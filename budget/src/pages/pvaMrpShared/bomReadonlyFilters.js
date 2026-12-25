export const BOM_READONLY_FILTER_KEYS = [
  'modelName',
  'projectCode',
  'bomMaterialNo',
  'maintainUser',
  'projectGroup',
  'materialType',
  'processOrPcba',
  'topPn',
  'parentPn'
]

export const BOM_TABLE_WIDE_KEYS = new Set(['modelName', 'description', 'processOrPcba'])

export function normBomText(v) {
  return String(v == null ? '' : v).trim().toLowerCase()
}

export function filterBomRows(rows, columns, globalKw, colFilters) {
  const list = rows || []
  const g = normBomText(globalKw)
  const cf = colFilters || {}
  return list.filter((row) => {
    if (g) {
      const hit = (columns || []).some((c) => normBomText(row[c.key]).includes(g))
      if (!hit) return false
    }
    for (const key of BOM_READONLY_FILTER_KEYS) {
      const q = normBomText(cf[key])
      if (q && !normBomText(row[key]).includes(q)) return false
    }
    return true
  })
}

export function countActiveBomFilters(colFilters, globalKw) {
  let n = globalKw ? 1 : 0
  for (const k of BOM_READONLY_FILTER_KEYS) {
    if (normBomText(colFilters?.[k])) n++
  }
  return n
}

export function bomTableColumns(columns) {
  return (columns || []).map((c) => ({
    prop: c.key,
    label: c.label,
    minWidth: BOM_TABLE_WIDE_KEYS.has(c.key) ? 160 : 108
  }))
}