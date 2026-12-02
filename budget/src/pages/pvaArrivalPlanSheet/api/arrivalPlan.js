import { createAuthAxios } from '../../../modules/fileVaultAuth/createAuthAxios'
import { withMc } from '../../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 120000
})

/** 后端 message 提取（兼容 code=500 但 HTTP 200）。 */
export function readError (errOrRes) {
  const body = errOrRes?.response?.data ?? errOrRes?.data ?? errOrRes
  if (body && typeof body === 'object' && body.message) return String(body.message)
  return errOrRes?.message || '请求失败'
}

/** 权限摘要：是否管理员。 */
export function getScope () {
  return request.get('/arrival-plan-sheet/scope', { params: withMc() })
}

/** 表头 + 数据（后端已按登录人过滤，拿不到别人的行）。 */
export function getSheet () {
  return request.get('/arrival-plan-sheet/data', { params: withMc() })
}

/** 保存单元格到飞书。edits: [{rowNo, colKey, value}] */
export function saveCells (edits) {
  return request.post('/arrival-plan-sheet/save', { edits }, { params: withMc() })
}

/** 新增行（同步插入飞书）。beforeRowNo=0 表示追加末尾。 */
export function insertRows (payload) {
  return request.post('/arrival-plan-sheet/insert-rows', payload, { params: withMc() })
}

/** 导出当前表格为 xlsx（改好后可导入）。 */
export function exportXlsx () {
  return request.get('/arrival-plan-sheet/export-xlsx', {
    params: withMc(),
    responseType: 'blob',
    timeout: 180000
  })
}

/** 导入改好的 xlsx：对比快照，新增到料行 + 时间列数量变化一起提交。 */
export function importXlsx (file) {
  const fd = new FormData()
  fd.append('file', file)
  return request.post('/arrival-plan-sheet/import-xlsx', fd, {
    params: withMc(),
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 180000
  })
}