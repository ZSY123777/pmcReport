import { match as pinyinMatch, pinyin } from 'pinyin-pro'

/**
 * 姓名模糊匹配：有关键字时只返回真正匹配的项（汉字包含 / 拼音连续 / 首字母）
 * 空关键字 = 显示全部
 */
export function fuzzyMatchUsername(name, keyword) {
  const n = String(name || '').trim()
  const k = String(keyword || '').trim()
  if (!k) return true
  if (!n) return false

  const nLower = n.toLowerCase()
  const kLower = k.toLowerCase()
  const key = kLower.replace(/\s+/g, '')

  // 汉字 / 原文包含
  if (nLower.includes(kLower)) return true

  // 纯中文关键字：按字顺序命中（李美 → 李美好）
  if (/^[\u4e00-\u9fff]+$/.test(k)) {
    let i = 0
    for (const ch of n) {
      if (ch === k[i]) i += 1
      if (i >= k.length) return true
    }
  }

  try {
    // continuous: true，避免单字母误匹配大量姓名
    if (pinyinMatch(n, key, { continuous: true })) return true
  } catch (_) {
    /* ignore */
  }

  try {
    const full = pinyin(n, { toneType: 'none', type: 'array' }).join('').toLowerCase()
    const initials = pinyin(n, { pattern: 'first', toneType: 'none', type: 'array' }).join('').toLowerCase()
    if (full.includes(key) || initials.includes(key)) return true
    if (full.startsWith(key) || initials.startsWith(key)) return true
  } catch (_) {
    /* ignore */
  }

  return false
}
