import { matchesRoleName } from '../../pvaShared/projectScope.js'

const DECO_FILES = [
  'proj-deco-1.jpg',
  'proj-deco-2.jpg',
  'proj-deco-3.jpg',
  'proj-deco-4.jpg',
  'proj-deco-5.jpg',
  'proj-deco-6.jpg'
]

function hashCode(s) {
  let h = 0
  const t = String(s || '')
  for (let i = 0; i < t.length; i++) h = (h * 31 + t.charCodeAt(i)) | 0
  return Math.abs(h)
}

function pickDecoImage(images, code, index) {
  const file = DECO_FILES[(hashCode(code) + index * 17) % DECO_FILES.length]
  return images.deco?.[file] || images.m400
}

const PHASE_TONE = {
  量产: 'green',
  试产: 'cyan',
  设计: 'blue',
  暂停: 'amber',
  结案: 'neutral'
}

function toneFromPhase(phase) {
  const p = String(phase || '').trim()
  for (const [k, v] of Object.entries(PHASE_TONE)) {
    if (p.includes(k)) return v
  }
  return 'green'
}

function progressFromRow(row, index) {
  const ts = String(row.TransferStatus || row.Phase || '').trim()
  if (/100|完成|量产/.test(ts)) return 100
  if (/试产|验证/.test(ts)) return 72
  if (/设计|规划/.test(ts)) return 38
  return 48 + (index % 4) * 8
}

function displayOwner(row, viewer, viewAll) {
  const mc = String(row.Mc || '').trim()
  const pc = String(row.Pc || '').trim()
  if (viewAll && mc && pc) return `${mc} / ${pc}`
  if (viewer && matchesRoleName(pc, viewer) && !matchesRoleName(mc, viewer)) return pc || mc
  return mc || pc || viewer || '—'
}

export function mapHomeProjects(rows, ctx) {
  const { images = {}, viewer = '', viewAll = false } = ctx
  const list = Array.isArray(rows) ? rows : []

  return list.map((row, i) => {
    const name =
      String(row.ProjectNameMerged || row.ProjectName || row.ProjectNo || '未命名项目').trim()
    const code = String(row.ProjectNo || row.ProjectCode || `P${i + 1}`).trim()
    const phase = String(row.Phase || row.Status2 || '—').trim() || '—'
    const decoIdx = (hashCode(code) + i) % 6

    return {
      code,
      name,
      status: phase,
      tone: toneFromPhase(phase),
      period: String(row.ProductGroup4 || '—').trim() || '—',
      owner: displayOwner(row, viewer, viewAll),
      mc: String(row.Mc || '').trim(),
      pc: String(row.Pc || '').trim(),
      parts: 0,
      gapParts: 0,
      gapQty: 0,
      progress: progressFromRow(row, i),
      img: pickDecoImage(images, code, i),
      decoIdx,
      _raw: row,
      pageKey: 'pvaInventoryEdit'
    }
  })
}
