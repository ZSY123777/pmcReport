/** 季度标签 Y25/Q4 → 排序键（时间升序：最左最旧） */
export function quarterCatKey(label) {
  const s = String(label || '').trim()
  const m = /^Y(\d{2,4})\/Q([1-4])$/i.exec(s)
  if (!m) return 0
  let y = parseInt(m[1], 10)
  if (y < 100) y += 2000
  return y * 10 + parseInt(m[2], 10)
}

/** 折线/小表：左 Y25/Q4 … 右当季 */
export function normalizeValueLine(line) {
  if (!line || !Array.isArray(line.cats) || !line.cats.length) return line
  const cats = line.cats
  const perm = cats
    .map((c, i) => ({ c, i, k: quarterCatKey(c) }))
    .sort((a, b) => a.k - b.k || a.i - b.i)
  const sorted = perm.every((p, idx) => p.i === idx)
  if (sorted) return line
  const nextCats = perm.map((p) => p.c)
  const series = (line.series || []).map((s) => ({
    ...s,
    data: perm.map((p) => (s.data || [])[p.i])
  }))
  return { ...line, cats: nextCats, series }
}
