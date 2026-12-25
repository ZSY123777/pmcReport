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
  const uploadName = file && file.name ? file.name : ''
  if (uploadName) {
    form.append('file', file, uploadName)
    form.append('fileName', uploadName)
  } else {
    form.append('file', file)
  }
  if (remark) form.append('remark', remark)
  return unwrap(await request.post('/deliveryRate/import', form))
}

export async function saveDeliveryGrid(kind, payload) {
  return unwrap(await request.post('/deliveryRate/versions', { kind, ...payload }))
}

export async function deleteDeliveryVersion(kind, id) {
  return unwrap(await request.delete(`/deliveryRate/versions/${id}`, { params: { kind } }))
}

export async function downloadDeliveryTemplate(kind, fallbackName) {
  let blob
  try {
    blob = await request.get('/deliveryRate/template', {
      params: { kind },
      responseType: 'blob',
      timeout: 120000
    })
  } catch (e) {
    throw new Error(await blobMessage(e && e.response && e.response.data, e.message || '下载失败'))
  }
  saveBlob(blob, fallbackName || '机种维护-模板.xlsm')
}

export async function getSapModelCurrent(scope) {
  return unwrap(await request.get('/deliveryRate/sapmodel/current', { params: { scope: scope || 'personal' } }))
}

export async function downloadSapModelCurrent(scope, fallbackName) {
  let blob
  try {
    blob = await request.get('/deliveryRate/sapmodel/current/file', {
      params: { scope: scope || 'personal' },
      responseType: 'blob',
      timeout: 120000
    })
  } catch (e) {
    throw new Error(await blobMessage(e && e.response && e.response.data, e.message || '下载失败'))
  }
  saveBlob(blob, fallbackName || '机种维护.xlsm')
}

export async function downloadDeliveryOriginal(kind, id, fallbackName) {
  let blob
  try {
    blob = await request.get(`/deliveryRate/versions/${id}/original`, {
      params: { kind },
      responseType: 'blob',
      timeout: 120000
    })
  } catch (e) {
    throw new Error(await blobMessage(e && e.response && e.response.data, e.message || '下载失败'))
  }
  saveBlob(blob, fallbackName || 'delivery.xlsx')
}

async function saveBlob(blob, name) {
  if (!(blob instanceof Blob)) {
    throw new Error('下载失败')
  }
  if (blob.type && blob.type.indexOf('application/json') >= 0) {
    throw new Error(await blobMessage(blob, '下载失败'))
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = name
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}

async function blobMessage(data, fallback) {
  if (!data) return fallback
  try {
    const text = typeof data === 'string' ? data : await data.text()
    const parsed = JSON.parse(text)
    return (parsed && (parsed.message || parsed.error)) || fallback
  } catch (e) {
    return fallback
  }
}
