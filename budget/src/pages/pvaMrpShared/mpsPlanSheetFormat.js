/** 周格显示：与导入表头一致，保留原始 time_label（如 26/1/15） */
export function weekTitle(w) {
  if (!w) return ''
  return w.label != null && String(w.label).trim() !== '' ? String(w.label).trim() : w.key || ''
}

export function weekSubTitle(w) {
  if (!w || !w.range) return ''
  return String(w.range)
}

/** 表头底色：与模板按月交替（浅灰 / 浅绿） */
export function weekMonthBandClass(w) {
  if (!w) return 'is-month-a'
  const band = w.month_band
  if (band === 1 || band === '1') return 'is-month-b'
  return 'is-month-a'
}

export function isMonthBlockStart(weeks, index) {
  if (index <= 0) return true
  const prev = weeks[index - 1]
  const cur = weeks[index]
  if (!prev || !cur) return false
  if (cur.month_key && prev.month_key) return cur.month_key !== prev.month_key
  return false
}

/** 单元格文本：居中展示，数值去掉多余小数 */
export function formatPlanCellValue(raw, opts = {}) {
  if (raw == null) return ''
  const s = String(raw).trim()
  if (!s) return ''
  if (opts.percent) {
    return formatPercentDisplay(s)
  }
  const n = Number(s.replace(/,/g, ''))
  if (!Number.isNaN(n) && /^-?[\d,]+(\.\d+)?$/.test(s.replace(/\s/g, ''))) {
    if (Number.isInteger(n)) return String(n)
    const t = String(Math.round(n * 10000) / 10000)
    return t
  }
  return s
}

const PERCENT_PROPS = new Set(['total_yield'])

/** 项目套合并键（与 Excel 合并区一致） */
export function suiteGroupId(row, fixedColumns) {
  if (!row) return ''
  // 制程参数：一组 = 机种 + 项目名称 + 项目代码（组内多行制程共享同一分组）
  if (row.row_ord !== null && row.row_ord !== undefined && row.project_code) {
    return `rt:${row.machine_model || ''}\u0001${row.project_name || ''}\u0001${row.project_code}`
  }
  if (row.suite_seq != null && String(row.suite_seq).trim() !== '') {
    return `suite:${row.suite_seq}`
  }
  const a = row.suite_anchor_row ?? row.suiteAnchorRow
  if (a != null && String(a).trim() !== '') {
    return `anchor:${a}`
  }
  const parts = (fixedColumns || []).map((c) => String(row[c.prop] ?? '').trim())
  return `fp:${parts.join('\u0001')}`
}

export function isSalesForecastMetric(metric) {
  if (metric == null) return false
  return String(metric).trim().startsWith('销售预测')
}

/** 周列按占比/百分数展示（与 Excel 百分比格式一致） */
export function isPercentMetric(metric) {
  if (metric == null) return false
  const t = String(metric).trim()
  if (t.includes('良率') || t.includes('良 率')) return true
  if (t.includes('投产厂别')) return true
  return false
}

export function formatPercentDisplay(raw) {
  if (raw == null) return ''
  const s = String(raw).trim()
  if (!s || s === '-' || s === '—') return s
  if (s.endsWith('%')) return s
  const n = parseFloat(s.replace(/,/g, ''))
  if (Number.isNaN(n)) return s
  let pct = n
  if (pct > 0 && pct <= 1) {
    pct = n * 100
  } else if (pct > 1 && pct <= 100 && String(s).indexOf('%') < 0) {
    // 已是 0~100 的百分刻度（如投产厂别 100 表示 100%）
    pct = n
  }
  const digits = pct >= 100 || (pct > 0 && pct < 1) ? 0 : pct < 10 ? 2 : 1
  if (pct >= 99.95 && pct <= 100.05) {
    return '100%'
  }
  let text = String(Math.round(pct * Math.pow(10, digits)) / Math.pow(10, digits))
  if (text.includes('.')) {
    text = text.replace(/(\.\d*?)0+$/, '$1').replace(/\.$/, '')
  }
  return `${text}%`
}

export function fieldText(row, prop) {
  if (!row) return ''
  const v = row[prop]
  if (v == null) return ''
  const s = String(v).trim()
  if (PERCENT_PROPS.has(prop)) {
    return formatPercentDisplay(s)
  }
  return s
}