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

function compiledColumnFilters(columnFilters) {
  const compiled = []
  if (!columnFilters) return compiled
  const fields = Object.keys(columnFilters)
  for (let i = 0; i < fields.length; i++) {
    const selected = columnFilters[fields[i]]
    if (!Array.isArray(selected)) continue
    compiled.push(selected.length ? [fields[i], new Set(selected)] : [fields[i], null])
  }
  return compiled
}

function rowMatchesCompiled(row, compiled, exceptField) {
  for (let i = 0; i < compiled.length; i++) {
    const field = compiled[i][0]
    if (field === exceptField) continue
    const selected = compiled[i][1]
    if (!selected) return false
    if (!selected.has(pvaCellFilterKey(row, field))) return false
  }
  return true
}

/** 多列 AND 筛选；columnFilters[field] 为空或未设置表示该列不筛 */
export function applyPvaColumnFilters(rows, columnFilters) {
  if (!rows || !rows.length || !columnFilters) return rows || []
  const compiled = compiledColumnFilters(columnFilters)
  if (!compiled.length) return rows
  const out = []
  for (let i = 0; i < rows.length; i++) {
    if (rowMatchesCompiled(rows[i], compiled)) out.push(rows[i])
  }
  return out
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

/** 搜索框：有与输入完全相同的项时只保留这些项，否则按包含匹配 */
export function filterOptionKeys(keys, query, labelOf) {
  const q = String(query || '').trim().toLowerCase()
  const list = keys || []
  if (!q) return list
  const exact = []
  const partial = []
  const label = typeof labelOf === 'function' ? labelOf : (k) => String(k)
  for (let i = 0; i < list.length; i++) {
    const text = String(label(list[i]) || '').toLowerCase()
    if (text === q) exact.push(list[i])
    else if (text.includes(q)) partial.push(list[i])
  }
  return exact.length ? exact : partial
}

/**
 * 有搜索词时只提交「当前能看到且勾选」的项。
 * 打开面板时默认全选，不能把搜不到的项一并提交。
 */
export function selectionForCommit(allKeys, draft, query, labelOf) {
  const selected = draft || new Set()
  const q = String(query || '').trim()
  if (!q) return Array.from(selected)
  const visible = filterOptionKeys(allKeys, q, labelOf)
  const out = []
  for (let i = 0; i < visible.length; i++) {
    if (selected.has(visible[i])) out.push(visible[i])
  }
  return out
}

/** 各列表头筛选项（级联：算某列时排除该列自身条件），一次扫完全表 */
export function buildColumnFilterKeysMap(rows, columnFilters, fields) {
  const list = fields || []
  const map = {}
  if (!list.length) return map
  const buckets = {}
  for (let i = 0; i < list.length; i++) buckets[list[i]] = new Set()
  const compiled = compiledColumnFilters(columnFilters)
  const base = rows || []
  for (let r = 0; r < base.length; r++) {
    const row = base[r]
    for (let i = 0; i < list.length; i++) {
      const field = list[i]
      if (!rowMatchesCompiled(row, compiled, field)) continue
      buckets[field].add(pvaCellFilterKey(row, field))
    }
  }
  for (let i = 0; i < list.length; i++) {
    map[list[i]] = sortFilterKeys(buckets[list[i]])
  }
  return map
}

function sortFilterKeys(set, emptyToken = PVA_FILTER_EMPTY) {
  return Array.from(set).sort((a, b) => {
    if (a === emptyToken) return 1
    if (b === emptyToken) return -1
    return a < b ? -1 : a > b ? 1 : 0
  })
}

export function pvaFilterDisplayLabel(key, emptyToken = PVA_FILTER_EMPTY) {
  return key === emptyToken ? '(空白)' : String(key)
}

/** 提交列筛选时拷贝条件；不在其它列变更时自动改/删已设好的列（须用户点「清除筛选」） */
export function pruneColumnFilters(_keywordFilteredRows, columnFilters) {
  if (!columnFilters || !Object.keys(columnFilters).length) {
    return columnFilters || {}
  }
  return { ...columnFilters }
}
