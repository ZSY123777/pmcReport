import {
  MAX_FILE_SIZE,
  MACRO_VAULT_PREFIX,
  createMacroVaultItem,
  downloadMacroVaultFile,
  itemIdFromDocKey,
  listMacroVaultItems,
  listVersionMetas,
  replaceMacroVaultItem
} from '../api/macroVault'

const OPERATOR_KEY = 'pmc-macro-excel-vault-operator'

function uid() {
  return `${Date.now()}-${Math.random().toString(36).slice(2, 9)}`
}

export { MAX_FILE_SIZE }

export function loadOperator() {
  return localStorage.getItem(OPERATOR_KEY) || ''
}

export function saveOperator(name) {
  localStorage.setItem(OPERATOR_KEY, (name || '').trim())
}

function mapApiItem(meta) {
  const docKey = meta.docKey || ''
  const id = itemIdFromDocKey(docKey)
  return {
    id,
    docKey,
    name: (meta.remark || '').trim() || id,
    version: meta.versionNo ?? 0,
    versionCount: meta.versionNo ?? 0,
    operator: meta.createdBy || '—',
    updatedAt: meta.updatedAt || meta.createdAt,
    fileName: meta.fileName || '—',
    fileSize: meta.fileSize ?? 0
  }
}

function mapVersionRow(v) {
  return {
    version: v.versionNo,
    fileName: v.fileName || '—',
    fileSize: v.fileSize ?? 0,
    operator: v.operator || '—',
    note: v.note || '',
    createdAt: v.createdAt
  }
}

export async function loadVaultRows() {
  const list = await listMacroVaultItems()
  return (list || [])
    .filter((m) => (m.docKey || '').startsWith(MACRO_VAULT_PREFIX))
    .map(mapApiItem)
    .sort((a, b) => new Date(b.updatedAt) - new Date(a.updatedAt))
}

export async function fetchVersionHistory(docKey) {
  const list = await listVersionMetas(docKey)
  return (list || []).map(mapVersionRow)
}

export function validateExcelFile(file) {
  if (!file) {
    throw new Error('未选择文件')
  }
  const name = (file.name || '').toLowerCase()
  if (!name.endsWith('.xlsm') && !name.endsWith('.xlsx') && !name.endsWith('.xls')) {
    throw new Error('请上传 Excel 文件（.xlsm / .xlsx / .xls）')
  }
  if (file.size > MAX_FILE_SIZE) {
    throw new Error('单文件不能超过 50MB')
  }
}

export async function createItem({ name, file, operator }) {
  const itemId = uid()
  const meta = await createMacroVaultItem({
    itemId,
    name: name.trim(),
    file,
    operator: operator || undefined
  })
  return mapApiItem(meta)
}

export async function appendVersion({ docKey, file, operator }) {
  const meta = await replaceMacroVaultItem({
    docKey,
    file,
    operator: operator || undefined
  })
  return mapApiItem({ ...meta, docKey, remark: meta.remark })
}

export function downloadVersion({ docKey, version, fileName }) {
  if (!docKey) return
  downloadMacroVaultFile(docKey, version, fileName)
}

export function formatTime(iso) {
  if (!iso) return '—'
  try {
    return new Date(iso).toLocaleString('zh-CN', { hour12: false })
  } catch {
    return String(iso)
  }
}

export function formatFileSize(bytes) {
  if (!bytes || bytes < 1) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`
}
