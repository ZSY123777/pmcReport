import {
  UNCATEGORIZED_ID,
  UNCATEGORIZED_NAME,
  createCategory,
  deleteCategory,
  renameCategory,
  reorderCategories,
  downloadItem,
  listCategoryTabs,
  listItemVersions,
  listItems,
  replaceItemContent,
  updateItemMeta,
  uploadNewItem,
  deleteItem,
  copyItem,
  rollbackItemVersion,
  fetchCategoryAcl,
  saveCategoryAcl,
  listUserOptions,
  listTrashItems,
  restoreTrashItem,
  purgeTrashItem,
  listAuditLogs
} from '../api/fileVault'

const OPERATOR_KEY = 'pmc-file-vault-operator'

export const TRASH_TAB_ID = -1

export { UNCATEGORIZED_ID, UNCATEGORIZED_NAME }

export function loadOperator() {
  return localStorage.getItem(OPERATOR_KEY) || ''
}

export function saveOperator(name) {
  localStorage.setItem(OPERATOR_KEY, (name || '').trim())
}

/** 解析目录 Tab 响应为扁平结构 */
export function parseCategoryResponse(data) {
  if (!data) {
    return { uncategorized: null, myCreated: [], sharedWithMe: [] }
  }
  if (Array.isArray(data)) {
    const unc = data.find((t) => t.builtin || t.id === UNCATEGORIZED_ID) || null
    const dirs = data.filter((t) => !t.builtin && t.id > 0)
    return { uncategorized: unc, myCreated: dirs, sharedWithMe: [] }
  }
  return {
    uncategorized: data.uncategorized || null,
    myCreated: data.myCreated || [],
    sharedWithMe: data.sharedWithMe || []
  }
}

export function allDirectoryTabs(parsed) {
  const tabs = []
  if (parsed.uncategorized) tabs.push(parsed.uncategorized)
  tabs.push(...(parsed.myCreated || []))
  tabs.push(...(parsed.sharedWithMe || []))
  return tabs
}

export function writableDirectories(parsed) {
  const list = []
  const unc = parsed.uncategorized
  if (unc?.permissions?.canUpload !== false) {
    list.push(unc || { id: UNCATEGORIZED_ID, name: UNCATEGORIZED_NAME, builtin: true })
  }
  ;[...(parsed.myCreated || []), ...(parsed.sharedWithMe || [])].forEach((d) => {
    if (d?.permissions?.canUpload) list.push(d)
  })
  return list
}

export function copyTargetDirectories(parsed, excludeCategoryId) {
  return writableDirectories(parsed).filter((d) => {
    if (!d || d.builtin || d.id <= 0) return false
    if (excludeCategoryId != null && d.id === excludeCategoryId) return false
    return true
  })
}

export async function fetchCategoryTabs() {
  const raw = await listCategoryTabs()
  return parseCategoryResponse(raw)
}

export async function addCategory(name) {
  return createCategory(name)
}

export async function removeCategory(categoryId) {
  return deleteCategory(categoryId)
}

export async function renameDirCategory(categoryId, name) {
  return renameCategory(categoryId, name)
}

export async function reorderDirCategories(orderedCategoryIds) {
  return reorderCategories(orderedCategoryIds)
}

export async function fetchItems(activeTab, { keyword, pageNum = 1, pageSize = 50 } = {}) {
  const params = { pageNum, pageSize, keyword }
  if (!activeTab || activeTab.id === UNCATEGORIZED_ID) {
    return listItems({ uncategorized: true, ...params })
  }
  return listItems({ categoryId: activeTab.id, ...params })
}

export function validateFile(file) {
  if (!file) {
    throw new Error('未选择文件')
  }
}

export async function uploadFile({ file, categoryId, remark, operator }) {
  return uploadNewItem({
    file,
    categoryId: categoryId > 0 ? categoryId : null,
    remark,
    operator
  })
}

export async function replaceFile({ itemId, file, remark, operator }) {
  return replaceItemContent({ itemId, file, remark, operator })
}

export async function classifyItem({ itemId, categoryId, uncategorized, remark }) {
  return updateItemMeta({ itemId, categoryId, uncategorized, remark })
}

export async function copyFileItem({ itemId, targetCategoryId, remark, operator }) {
  return copyItem({ itemId, targetCategoryId, remark, operator })
}

export async function deleteFileItem(itemId) {
  return deleteItem(itemId)
}

export async function fetchTrashItems({ keyword, pageNum = 1, pageSize = 50 } = {}) {
  return listTrashItems({ keyword, pageNum, pageSize })
}

export async function restoreFileItem(itemId) {
  return restoreTrashItem(itemId)
}

export async function purgeFileItem(itemId) {
  return purgeTrashItem(itemId)
}

export async function fetchAuditLogs({ keyword, pageNum = 1, pageSize = 50 } = {}) {
  return listAuditLogs({ keyword, pageNum, pageSize })
}

export async function fetchVersionHistory(itemId) {
  return listItemVersions(itemId)
}

export async function rollbackVersion(itemId, versionNo) {
  return rollbackItemVersion(itemId, versionNo)
}

export async function fetchCategoryPermissions(categoryId) {
  return fetchCategoryAcl(categoryId)
}

export async function saveCategoryPermissions(categoryId, entries) {
  return saveCategoryAcl(categoryId, entries)
}

export async function fetchUserOptions() {
  return listUserOptions()
}

export function downloadFileRow(row, versionNo) {
  if (!row?.id) return
  if (row.canDownload === false) return
  downloadItem(row.id, versionNo, row.fileName)
}

export function formatTime(iso) {
  if (!iso) return '—'
  try {
    return new Date(iso).toLocaleString('zh-CN', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hour12: false
    })
  } catch {
    return String(iso)
  }
}

export function formatFileSize(bytes) {
  if (!bytes || bytes < 1) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(2)} MB`
  return `${(bytes / 1024 / 1024 / 1024).toFixed(2)} GB`
}

/** @deprecated 使用 writableDirectories */
export function userCategories(tabs) {
  if (Array.isArray(tabs)) {
    return tabs.filter((t) => !t.builtin && t.id > 0)
  }
  return [...(tabs?.myCreated || []), ...(tabs?.sharedWithMe || [])]
}

export function permissionLabel(row) {
  const p = row?.permissions
  if (!p) return row?.canManage ? '可管理' : '仅查看'
  if (p.isManager) return '管理员'
  if (p.isOwner) return '创建者'
  const parts = []
  if (p.canMove) parts.push('归类')
  if (p.canDelete) parts.push('删除')
  if (p.canReplace) parts.push('覆盖')
  if (p.canUpload) parts.push('上传')
  if (p.canCopy) parts.push('复制')
  if (p.canDownload) parts.push('下载')
  return parts.length ? parts.join('·') : '仅查看'
}
