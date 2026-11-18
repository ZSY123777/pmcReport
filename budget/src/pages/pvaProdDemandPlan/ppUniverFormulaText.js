/** 在线表公式栏：与导出 Excel 相同字符串（周列 + 月/年汇总列） */
import { isRollupPeriodCol, isWeekPeriodCol } from './ppPeriodGrid'
import { exportFormulaForCell } from './ppExportFormulaPort'

export { colToA1 } from './ppColA1'

export function ppUniverFormulaText(row, col, ctx) {
  if (!row || !col) return ''
  if (!isWeekPeriodCol(col) && !isRollupPeriodCol(col)) return ''
  const f = exportFormulaForCell(row, col, ctx)
  if (!f) return ''
  return f.startsWith('=') ? f : `=${f}`
}