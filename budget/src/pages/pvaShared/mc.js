import { getUsername } from '../../modules/fileVaultAuth/session'
import { createAuthAxios } from '../../modules/fileVaultAuth/createAuthAxios'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 15000
})

export function currentMc() {
  return String(getUsername() || '').trim()
}

export function withMc(params = {}) {
  return { ...params, mc: currentMc() }
}

export async function loadMcScope(options = {}) {
  const mc = currentMc()
  if (!mc) {
    return { mc: '', viewAll: false, canEdit: false, label: '未登录，看不到项目数据' }
  }
  try {
    const res = await request.get('/mc-scope', {
      params: { mc },
      skipAuthExpire: !!options.skipAuthExpire
    })
    const data = res.data?.data || {}
    return {
      mc: data.mc || mc,
      viewAll: !!data.viewAll,
      canEdit: !!data.canEdit,
      label: data.label || (data.viewAll ? `${mc} · 可看全部（只读）` : `${mc} · MC/PC 本人范围可改`)
    }
  } catch (e) {
    return { mc, viewAll: false, canEdit: true, label: `${mc} · MC/PC 本人范围可改` }
  }
}
