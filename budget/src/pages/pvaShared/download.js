/** 从 Content-Disposition 解析下载文件名（与后端 inventoryXlsmNames 一致）。 */
export function filenameFromResponse(res, fallback) {
  const raw = String(res?.headers?.['content-disposition'] || '')
  const utf8 = raw.match(/filename\*=UTF-8''([^;]+)/i)
  if (utf8) {
    try {
      return decodeURIComponent(utf8[1])
    } catch {
      // ignore
    }
  }
  const ascii = raw.match(/filename="([^"]+)"/i)
  if (ascii) {
    return ascii[1]
  }
  return fallback
}

export function inventoryXlsmFallbackName() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const stamp = `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}${pad(d.getHours())}${pad(d.getMinutes())}`
  return `库存明细_${stamp}.xlsm`
}

export function inventoryXlsxFallbackName() {
  return inventoryXlsmFallbackName().replace(/\.xlsm$/i, '.xlsx')
}

/** OPO 维护导出：OPO + yyyyMMddHHmm（与后端 opoOfficeNames 一致） */
export function opoExportFallbackName(macro = true) {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const stamp = `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}${pad(d.getHours())}${pad(d.getMinutes())}`
  return macro ? `OPO${stamp}.xlsm` : `OPO${stamp}.xlsx`
}

/** 瓶颈明细页导出：瓶颈汇总 + yyyyMMddHHmmss.xlsx */
export function bottleneckExportFallbackName(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0')
  const stamp =
    `${date.getFullYear()}${pad(date.getMonth() + 1)}${pad(date.getDate())}` +
    `${pad(date.getHours())}${pad(date.getMinutes())}${pad(date.getSeconds())}`
  return `瓶颈汇总${stamp}.xlsx`
}
