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
