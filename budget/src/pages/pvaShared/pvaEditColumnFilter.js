/** 列筛选空白占位，与展示「(空白)」对应 */
export const PVA_FILTER_EMPTY = '\u0000EMPTY'

export function pvaCellFilterKey(row, field) {
  if (!row) return PVA_FILTER_EMPTY
  if (row._fk && Object.prototype.hasOwnProperty.call(row._fk, field)) {
    return row._fk[field]
  }
  const v = row[field]
  if (v == null || v === '') return PVA_FILTER_EMPTY
  return String(v)
}

/** 加载/编辑后刷新行上筛选键，避免列筛选反复读单元格 */
export function attachRowFilterKeys(row, fields) {
  if (!row || !fields || !fields.length) return
  const fk = row._fk || {}
  for (const field of fields) {
    const v = row[field]
    fk[field] = v == null || v === '' ? PVA_FILTER_EMPTY : String(v)
  }
  row._fk = fk
}

export function touchRowFilterKey(row, field) {
  if (!row || !field) return
  const v = row[field]
  if (!row._fk) row._fk = {}
  row._fk[field] = v == null || v === '' ? PVA_FILTER_EMPTY : String(v)
}

/** 多列 AND 筛选，可排除某一列（用于 Excel 式级联：其它列筛完后算本列可选项） */
export function applyPvaColumnFiltersExcept(rows, columnFilters, exceptField) {
  if (!columnFilters || !exceptField) {
    return applyPvaColumnFilters(rows, columnFilters)
  }
  const rest = { ...columnFilters }
  delete rest[exceptField]
  return applyPvaColumnFilters(rows, rest)
}

/** 多列 AND 筛选；columnFilters[field] 为空或未设置表示该列不筛 */
export function applyPvaColumnFilters(rows, columnFilters) {
  if (!rows || !rows.length || !columnFilters) return rows || []
  const entries = Object.entries(columnFilters).filter(([, sel]) => Array.isArray(sel))
  if (!entries.length) return rows
  return rows.filter((row) => {
    for (const [field, selected] of entries) {
      if (selected.length === 0) return false
      const key = pvaCellFilterKey(row, field)
      if (!selected.includes(key)) return false
    }
    return true
  })
}

export function buildPvaFilterKeys(rows, field, emptyToken = PVA_FILTER_EMPTY) {
  const set = new Set()
  for (const row of rows || []) {
    set.add(pvaCellFilterKey(row, field))
  }
  return Array.from(set).sort((a, b) => {
    if (a === emptyToken) return 1
    if (b === emptyToken) return -1
    return String(a).localeCompare(String(b), 'zh-CN')
  })
}

/** 各列表头筛选项（级联：算某列时排除该列自身条件），一次算齐避免每列重复扫全表 */
export function buildColumnFilterKeysMap(rows, columnFilters, fields) {
  const map = {}
  const list = fields || []
  if (!list.length) return map
  const base = rows || []
  for (const field of list) {
    map[field] = buildPvaFilterKeys(
      applyPvaColumnFiltersExcept(base, columnFilters, field),
      field
    )
  }
  return map
}

export function pvaFilterDisplayLabel(key, emptyToken = PVA_FILTER_EMPTY) {
  return key === emptyToken ? '(空白)' : String(key)
}

/** 其它列筛选变化后，去掉已不可能命中的勾选项 */
export function pruneColumnFilters(keywordFilteredRows, columnFilters) {
  if (!columnFilters || !Object.keys(columnFilters).length) {
    return columnFilters || {}
  }
  const base = keywordFilteredRows || []
  const next = { ...columnFilters }
  let touched = false
  for (const field of Object.keys(next)) {
    const allowed = new Set(
      buildPvaFilterKeys(applyPvaColumnFiltersExcept(base, next, field), field)
    )
    const sel = (next[field] || []).filter((v) => allowed.has(v))
    if (sel.length !== (next[field] || []).length) {
      touched = true
      if (!sel.length) {
        delete next[field]
      } else {
        next[field] = sel
      }
    }
  }
  return { ...next }
}
