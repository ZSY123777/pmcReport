/**
 * 上传前校验：xlsx/xlsm 必须是明文 ZIP（PK 头）。
 * 飞书内置浏览器或未解密的 NAS 拷贝常得到公司 DLP 密文（头非 PK），Linux 服务器无法解开。
 */

const DLP_TIP =
  '选中的 Excel 不是可解析的明文文件（文件头不是 PK）。' +
  '常见原因：① 飞书内置浏览器无法解密公司加密表；② 从网盘/共享盘直接拷出的仍是密文。' +
  '请用 Chrome / Edge 打开本页，并重新选择文件（可先在本机用 Excel 打开另存一次）后再上传。'

function readFileHead(file, length = 8) {
  return new Promise((resolve, reject) => {
    if (!file || typeof file.slice !== 'function') {
      reject(new Error('无效文件'))
      return
    }
    const blob = file.slice(0, length)
    const reader = new FileReader()
    reader.onload = () => {
      const buf = reader.result
      resolve(buf instanceof ArrayBuffer ? new Uint8Array(buf) : new Uint8Array(0))
    }
    reader.onerror = () => reject(new Error('无法读取本地文件头'))
    reader.readAsArrayBuffer(blob)
  })
}

function hexHead(bytes, max = 8) {
  const n = Math.min(max, bytes?.length || 0)
  const parts = []
  for (let i = 0; i < n; i += 1) {
    parts.push(bytes[i].toString(16).padStart(2, '0'))
  }
  return parts.join(' ')
}

/** @returns {boolean} */
export function isZipMagic(bytes) {
  return !!(bytes && bytes.length >= 2 && bytes[0] === 0x50 && bytes[1] === 0x4b)
}

/**
 * 校验本地 File/Blob 是否为明文 xlsx/xlsm。
 * @param {File|Blob} file
 * @returns {Promise<void>}
 */
export async function assertPlainExcelFile(file) {
  if (!file) {
    throw new Error('请选择 Excel 文件')
  }
  const name = String(file.name || '').toLowerCase()
  if (name && !/\.(xlsx|xlsm|xls)$/.test(name)) {
    throw new Error('只支持 .xlsx / .xlsm / .xls')
  }
  // 老版 .xls 无 PK 头，跳过魔数校验（后端另有路径）
  if (name.endsWith('.xls') && !name.endsWith('.xlsx') && !name.endsWith('.xlsm')) {
    return
  }
  const head = await readFileHead(file, 8)
  if (isZipMagic(head)) {
    return
  }
  const tip = `${DLP_TIP}（本地文件头 ${hexHead(head) || '空'}）`
  throw new Error(tip)
}

export { DLP_TIP as PLAIN_EXCEL_UPLOAD_TIP }
