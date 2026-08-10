/**
 * 解析料号输入：支持换行、逗号、分号、Tab
 */
export function parsePartNoLines(text) {
  if (!text || !String(text).trim()) {
    return []
  }
  const seen = new Set()
  const result = []
  String(text)
    .split(/[\r\n,;，；\t]+/)
    .map((s) => s.trim())
    .filter(Boolean)
    .forEach((partNo) => {
      if (!seen.has(partNo)) {
        seen.add(partNo)
        result.push(partNo)
      }
    })
  return result
}

export function downloadBlob(blob, fileName) {
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.setAttribute('download', fileName)
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}

export function resolveFileNameFromDisposition(disposition, fallback) {
  if (!disposition) {
    return fallback
  }
  const match = disposition.match(/filename\*=UTF-8''([^;]+)|filename="([^"]+)"/i)
  if (!match) {
    return fallback
  }
  return decodeURIComponent((match[1] || match[2] || fallback).trim())
}
