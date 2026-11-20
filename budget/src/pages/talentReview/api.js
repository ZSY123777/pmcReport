import { createAuthAxios, attachAuthRequest, watchAuthAlign } from '@fileVaultAuth'

/**
 * 组织人才盘点 · PPT 维护。
 * 后端在 pva-service（/pva-api/talent-ppt），与组织架构图（poi-service + 飞书多维表格）互相独立。
 */
const PVA_API_BASE = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'
const pvaAxios = createAuthAxios({
  baseURL: PVA_API_BASE,
  timeout: 300000
})
pvaAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(pvaAxios)

const PVA_PATH = '/talent-ppt'

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  throw new Error(String(body.message || body.msg || fallback))
}

async function call(promise, fallback) {
  try {
    const res = await promise
    return unwrap(res.data, fallback)
  } catch (e) {
    if (e?.response?.data?.message) throw new Error(e.response.data.message)
    throw e
  }
}

/**
 * 已上传的 PPT 列表（新的在前）
 * @returns {Promise<Array<{id:string,fileName:string,size:number,sizeText:string,uploadedAt:string,uploadedBy:string}>>}
 */
export function fetchTalentPptList() {
  return call(pvaAxios.get(PVA_PATH), '加载 PPT 列表失败').then((data) =>
    Array.isArray(data) ? data : []
  )
}

/** 当前登录人是否有上传 / 删除权限（与 pva 其它上传同口径） */
export function fetchTalentPptAccess() {
  return call(pvaAxios.get(`${PVA_PATH}/access`), '加载 PPT 权限失败').then((data) =>
    !!data?.canUpload
  )
}

/**
 * 让后端把 PPT 转成逐页 PNG，返回 { enabled, count }。
 * count = 0 表示后端无法转换（未装 LibreOffice/pdftoppm），此时只能下载。
 */
export function fetchTalentPptSlidesMeta(id) {
  return call(
    pvaAxios.get(`${PVA_PATH}/${encodeURIComponent(id)}/slides/meta`),
    '转换 PPT 失败'
  ).then((data) => ({ enabled: data?.enabled !== false, count: data?.count || 0 }))
}

/**
 * 第 index 页（从 0 开始）的图片地址。
 * 用 <img> 直接加载，鉴权由 cookie 携带（同源）。
 */
export function talentPptSlideUrl(id, index) {
  return `${PVA_API_BASE.replace(/\/$/, '')}${PVA_PATH}/${encodeURIComponent(id)}/slides/${index}`
}

/**
 * 上传 PPT（.pptx，每次上传都作为最新一份保留）
 * @param {File} file
 */
export function uploadTalentPpt(file) {
  const formData = new FormData()
  formData.append('file', file)
  return call(
    pvaAxios.post(PVA_PATH, formData, {
      transformRequest: [
        (data, headers) => {
          delete headers['Content-Type']
          return data
        }
      ]
    }),
    '上传 PPT 失败'
  )
}

export function deleteTalentPpt(id) {
  return call(pvaAxios.delete(`${PVA_PATH}/${encodeURIComponent(id)}`), '删除 PPT 失败')
}

/**
 * PPT 请求路径（相对 pvaAxios 的 baseURL）。
 *
 * 注意：不要在这里拼 /pva-api 前缀。pvaAxios 已经带 baseURL='/pva-api'，
 * 再拼一次会变成 /pva-api/pva-api/... 直接 404，页面显示「PPT 不存在或已被删除」。
 * 只有真正需要绝对地址（比如 window.open）时才用 talentPptAbsoluteUrl。
 */
export function talentPptUrl(id, { download = false } = {}) {
  const qs = download ? '?download=1' : ''
  return `${PVA_PATH}/${encodeURIComponent(id)}${qs}`
}

/** 绝对地址：仅在不能用 axios 的场景（如新窗口打开）使用 */
export function talentPptAbsoluteUrl(id, { download = false } = {}) {
  const qs = download ? '?download=1' : ''
  return `${PVA_API_BASE.replace(/\/$/, '')}${PVA_PATH}/${encodeURIComponent(id)}${qs}`
}

/** 预览用的 axios（已带登录态），组件里自行取 ArrayBuffer */
export function getTalentPptAxios() {
  return pvaAxios
}

/**
 * 下载 PPT：必须走带登录头的请求再存盘。
 * 直接 window.open 不会带 X-Budget-Fv-Auth，后端会 401，浏览器只显示一个空白错误页。
 *
 * @param {{id:string, fileName:string}} item
 */
export async function downloadTalentPptFile(item) {
  const res = await pvaAxios.get(talentPptUrl(item.id, { download: true }), {
    responseType: 'blob'
  })
  const blob = new Blob([res.data], {
    type: 'application/vnd.openxmlformats-officedocument.presentationml.presentation'
  })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = item.fileName || '人才盘点.pptx'
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  // 交给浏览器取完再释放，避免大文件下载被中断
  setTimeout(() => URL.revokeObjectURL(url), 10000)
}
