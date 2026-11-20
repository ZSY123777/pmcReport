/** 与后端 PvaMcScope.matches / viewerHoldsProjectMcOrPc 对齐（项目清单 MC、PC 列） */

export function matchesRoleName(rowValue, viewer) {
  const name = String(viewer || '').trim()
  if (!name) return false
  const value = String(rowValue ?? '').trim()
  if (!value || value.toUpperCase() === 'NA') return false
  if (name.toLowerCase() === value.toLowerCase()) return true
  const parts = value.split(/[/／,，;；\s]+/)
  return parts.some((p) => p.trim().toLowerCase() === name.toLowerCase())
}

/**
 * @param {object} row 项目清单行
 * @param {string} viewer 登录名
 * @param {boolean} viewAll PVA_ViewAllUser / admin 可看全部
 */
export function projectListVisible(row, viewer, viewAll) {
  if (viewAll) return true
  const name = String(viewer || '').trim()
  if (!name) return false
  const mc = row?.Mc ?? row?.MC
  const pc = row?.Pc ?? row?.PC
  return matchesRoleName(mc, name) || matchesRoleName(pc, name)
}

export function filterProjectListRows(rows, viewer, viewAll) {
  const list = Array.isArray(rows) ? rows : []
  return list.filter((row) => projectListVisible(row, viewer, viewAll))
}
