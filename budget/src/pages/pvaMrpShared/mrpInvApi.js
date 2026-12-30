import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../pvaShared/mc'
import { readMrpError } from './mrpApi'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

function unwrap(res) {
  if (res.data?.code !== 200) {
    throw new Error(readMrpError(res))
  }
  return res.data.data
}

export async function fetchMrpInvStatus() {
  return unwrap(await request.get('/mrp/inv/status'))
}

export async function fetchMrpInvPreview(kind, page = 1, size = 50) {
  return unwrap(await request.get('/mrp/inv/preview', { params: { kind, page, size } }))
}

export async function uploadMrpInv(file, kind) {
  const fd = new FormData()
  fd.append('file', file)
  fd.append('kind', kind)
  return unwrap(
    await request.post('/mrp/inv/upload', fd, {
      params: { kind, ...withMc() },
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  )
}

export async function fetchMrpInvQuery(params) {
  return unwrap(await request.get('/mrp/inv/query', { params }))
}

export async function exportMrpInv(materialNo) {
  const res = await request.post('/mrp/inv/export', { materialNo: materialNo || '' }, { responseType: 'blob' })
  return res.data
}

export function saveMrpInvBlob(blob, filename) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
