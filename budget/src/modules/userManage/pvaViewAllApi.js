import { createAuthAxios } from '@fileVaultAuth'
import { getUsername } from '@fileVaultAuth'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 60000
})

function unwrap(body, fallback) {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  throw new Error(String(body.message || fallback))
}

export async function listPvaViewAllUsers() {
  const res = await request.get('/view-all-users')
  return unwrap(res.data, '加载 PVA 看全部名单失败') || []
}

export async function savePvaViewAllUsers(usernames) {
  const res = await request.put('/view-all-users', { usernames }, {
    params: { mc: getUsername() || '' }
  })
  return unwrap(res.data, '保存 PVA 看全部名单失败') || []
}

/**
 * 当前登录人是否有「基础表数据维护」的操作权限。
 *
 * <p>以后端 pva-service 的 {@code PvaUploadAccess} 为唯一口径：
 * 权限矩阵勾了 pvaUpload 页面即可，另加矩阵之外的兜底账号（赵永晓 / admin，
 * 在 pva.upload.bootstrap-users 里配置）。这里不再另写一份人名名单。</p>
 */
export async function fetchPvaUploadAccess() {
  const username = String(getUsername() || '').trim()
  const res = await request.get('/portal/me/visible-pages', {
    params: { mc: username }
  })
  const data = unwrap(res.data, '加载页面权限失败') || {}
  // 后端已按「矩阵 + 兜底账号」算好，直接用它，避免前后端两套规则
  if (typeof data.canUpload === 'boolean') return data.canUpload
  const keys = Array.isArray(data.pageKeys) ? data.pageKeys : []
  return keys.includes('pvaUpload')
}
