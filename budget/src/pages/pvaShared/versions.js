/** 查询页与看板共用版本列表：库存/OPO/WIP/物耗快照，默认最新有库存或 OPO 的版本。 */

const SNAPSHOT_KEYS = new Set(['opo', 'rdInventory', 'wip', 'rdConsume'])

/**
 * 提交/维护数据版本（YYYYMM）= 自然月上一个月，与后端 PvaImportService.currentMonthVersion 一致。
 * 例：11 月操作 → 202610；2027-01-01 → 202612；2027-02-03 → 202701。
 * @param {Date} [asOf=new Date()] 以哪天的日历月为准（与服务器本地日一致）
 */
export function currentMonthVersion(asOf = new Date()) {
  const d = new Date(asOf.getFullYear(), asOf.getMonth(), 1)
  d.setMonth(d.getMonth() - 1)
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** 仅当前提交版本可在线编辑 / 导出带提交按钮的 xlsm；更早版本只读。 */
export function isEditableInventoryVersion(versionNo) {
  const v = String(versionNo || '').trim()
  return v.length > 0 && v === currentMonthVersion()
}

export function collectVersionOptions(tables) {
  const byVersion = {}
  ;(tables || []).forEach((table) => {
    if (!SNAPSHOT_KEYS.has(table.tableKey)) return
    ;(table.versions || []).forEach((ver) => {
      const no = String(ver.versionNo || '').trim()
      if (!no) return
      const cur = byVersion[no] || { value: no, tables: {} }
      cur.tables[table.tableKey] = Number(ver.rowCnt || 0)
      byVersion[no] = cur
    })
  })
  const ranked = Object.values(byVersion).sort((a, b) => b.value.localeCompare(a.value))
  const preferred = ranked.find((item) => (item.tables.opo || 0) > 0 || (item.tables.rdInventory || 0) > 0)
    || ranked[0]
  return {
    options: ranked.map((item) => ({ value: item.value, label: item.value })),
    preferred: preferred ? preferred.value : ''
  }
}

export function isTotalRow(row) {
  return String(row?._id || '') === 'total' || String(row?.['项目清单'] || '') === '合计'
}

export function isLayerSection(row) {
  if (isTotalRow(row)) return false
  const id = String(row?._id || '')
  if (id === 'non-coherent' || id === 'coherent') return true
  return Number(row?._level) === 1
}

export function isLeafProject(row) {
  if (isTotalRow(row)) return false
  const id = String(row?._id || '')
  if (!id || id === 'non-coherent' || id === 'coherent') return false
  if (id.startsWith('group:') && id.split(':').length === 2) return false
  const name = String(row?.['项目清单'] || '')
  if (!name || name.endsWith('汇总')) return false
  return Number(row?._level) > 1
}
