import { createAuthAxios } from '@fileVaultAuth'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_API_BASE_URL || '/poi-api',
  timeout: 120000
})

request.interceptors.response.use(
  (response) => response.data,
  (error) => {
    const message = error?.response?.data?.message
    return Promise.reject(message ? new Error(message) : error)
  }
)

function unwrap(res) {
  if (!res || res.code !== 200) {
    const message = (res && res.message) || '请求失败'
    throw new Error(message)
  }
  return res.data
}

export async function listDeliveryVersions(kind) {
  return unwrap(await request.get('/deliveryRate/versions', { params: { kind } }))
}

export async function getDeliveryVersion(kind, id) {
  return unwrap(await request.get(`/deliveryRate/versions/${id}`, { params: { kind } }))
}

export async function importDeliveryExcel(kind, file, remark) {
  const form = new FormData()
  form.append('kind', kind)
  form.append('file', file)
  if (remark) form.append('remark', remark)
  return unwrap(await request.post('/deliveryRate/import', form))
}

export async function saveDeliveryGrid(kind, payload) {
  return unwrap(await request.post('/deliveryRate/versions', { kind, ...payload }))
}

export async function deleteDeliveryVersion(kind, id) {
  return unwrap(await request.delete(`/deliveryRate/versions/${id}`, { params: { kind } }))
}
