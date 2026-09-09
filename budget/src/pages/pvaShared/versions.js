/** 查询页与看板共用版本列表：库存/OPO/WIP/物耗快照，默认最新有库存或 OPO 的版本。 */

const SNAPSHOT_KEYS = new Set(['opo', 'rdInventory', 'wip', 'rdConsume'])

/** 库存维护：当月 VersionNo（YYYYMM），与后端 PvaImportService.currentMonthVersion 一致。 */
export function currentMonthVersion() {
  const now = new Date()
  return `${now.getFullYear()}${String(now.getMonth() + 1).padStart(2, '0')}`
}

/** 仅当月库存可在线编辑 / 导出带提交按钮的 xlsm。 */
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
