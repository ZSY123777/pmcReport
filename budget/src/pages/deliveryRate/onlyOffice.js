import { createAuthAxios } from '@fileVaultAuth'

const poi = createAuthAxios({
  baseURL: process.env.VUE_APP_API_BASE_URL || '/poi-api',
  timeout: 180000
})

const pva = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 180000
})

function unwrap(res) {
  const body = res && res.data
  if (!body || body.code !== 200) {
    const message = (body && body.message) || '请求失败'
    throw new Error(message)
  }
  return body.data
}

function poiError(err) {
  const body = err?.response?.data ?? err?.data ?? err
  if (body && typeof body === 'object' && body.message) return String(body.message)
  return err?.message || '请求失败'
}

function pvaError(err) {
  const body = err?.response?.data ?? err?.data ?? err
  if (body && typeof body === 'object' && body.message) return String(body.message)
  return err?.message || '请求失败'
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

export function defaultSheetStorageKey(kind, username) {
  const user = String(username || '').trim() || 'guest'
  return `dr-oo-sheet:${kind}:${user}`
}

export function readDefaultSheet(kind, username) {
  try {
    return String(localStorage.getItem(defaultSheetStorageKey(kind, username)) || '').trim()
  } catch (e) {
    return ''
  }
}

export function writeDefaultSheet(kind, username, sheet) {
  const key = defaultSheetStorageKey(kind, username)
  const value = String(sheet || '').trim()
  try {
    if (value) localStorage.setItem(key, value)
    else localStorage.removeItem(key)
  } catch (e) { /* 忽略 */ }
}

export async function getOnlyOfficeScope() {
  try {
    return unwrap(await pva.get('/oo-excel/scope'))
  } catch (e) {
    throw new Error(pvaError(e))
  }
}

export async function fetchDeliveryWorkbook(kind, id, sheet) {
  let blob
  try {
    const params = { kind }
    if (sheet) params.sheet = sheet
    const res = await poi.get(`/deliveryRate/versions/${id}/workbook`, {
      params,
      responseType: 'blob',
      timeout: 180000
    })
    blob = res.data
  } catch (e) {
    throw new Error(await blobMessage(e && e.response && e.response.data, e.message || '打开失败'))
  }
  if (!(blob instanceof Blob)) {
    throw new Error('打开失败')
  }
  if (blob.type && blob.type.indexOf('application/json') >= 0) {
    throw new Error(await blobMessage(blob, '打开失败'))
  }
  return blob
}

export async function fetchDeliverySheets(kind, id) {
  try {
    return unwrap(await poi.get(`/deliveryRate/versions/${id}/sheets`, { params: { kind } }))
  } catch (e) {
    throw new Error(poiError(e))
  }
}

export async function saveDeliveryWorkbook(kind, file, remark, fileName) {
  const form = new FormData()
  form.append('kind', kind)
  form.append('file', file, fileName || (file && file.name) || 'delivery.xlsx')
  if (fileName) form.append('fileName', fileName)
  if (remark) form.append('remark', remark)
  try {
    return unwrap(await poi.post('/deliveryRate/versions/workbook', form, { timeout: 180000 }))
  } catch (e) {
    throw new Error(poiError(e))
  }
}

export async function uploadDeliveryWorkbook(file) {
  const fd = new FormData()
  fd.append('file', file)
  try {
    return unwrap(await pva.post('/oo-excel/delivery/upload', fd, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 180000
    }))
  } catch (e) {
    throw new Error(pvaError(e))
  }
}

export async function deleteOoFile(id) {
  if (!id) return
  try {
    await pva.delete(`/oo-excel/${id}`)
  } catch (e) { /* 临时文件关掉即可 */ }
}

export async function forceSaveOo(id, payload) {
  try {
    return unwrap(await pva.post(`/oo-excel/${id}/forcesave`, payload || {}, { timeout: 30000 }))
  } catch (e) {
    throw new Error(pvaError(e))
  }
}

export async function getOoLastSave(id) {
  try {
    return unwrap(await pva.get(`/oo-excel/${id}/last-save`, { timeout: 15000 }))
  } catch (e) {
    throw new Error(pvaError(e))
  }
}

export function onlyOfficeFrameUrl(id, mode = 'view') {
  const q = new URLSearchParams()
  q.set('id', id)
  if (mode === 'view') q.set('mode', 'view')
  q.set('oo', 'v4')
  return `/vendor/luckysheet/oo-excel.html?${q.toString()}`
}
