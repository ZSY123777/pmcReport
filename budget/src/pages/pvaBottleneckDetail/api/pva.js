import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'
import { bottleneckExportFallbackName, filenameFromResponse } from '../../pvaShared/download'

const pvaRequest = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

/** 从 axios 响应或 Error 中取出后端 message（含 code=500 但 HTTP 200 的情况） */
export function readPvaError(errOrRes) {
  if (!errOrRes) return '操作失败'
  if (errOrRes.data && typeof errOrRes.data === 'object') {
    return errOrRes.data.message || errOrRes.data.msg || '操作失败'
  }
  const res = errOrRes.response
  if (res?.data?.message) return res.data.message
  const code = errOrRes.code
  const msg = typeof errOrRes.message === 'string' ? errOrRes.message : ''
  if (code === 'ERR_NETWORK' || /network error/i.test(msg)) {
    return '网络连接中断（常见于大文件导出后立刻再上传）。请稍等几秒后重选文件，或刷新页面再试。'
  }
  if (msg) return msg
  return '操作失败'
}

export function checkPvaHealth() {
  return pvaRequest.get('/health')
}

export function getBnProdPlan() {
  return pvaRequest.get('/bottleneck-detail/prod-plan', { params: withMc() })
}

export function getBnScope() {
  return pvaRequest.get('/bottleneck-detail/scope', { params: withMc() })
}

export function getBnExportWarnings() {
  return pvaRequest.get('/bottleneck-detail/export-warnings', { params: withMc() })
}

export async function downloadBnImportTemplate() {
  const res = await pvaRequest.get('/bottleneck-detail/template', {
    params: withMc(),
    responseType: 'blob',
    timeout: 120000
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (contentType.includes('application/json')) {
    const text = await blob.text()
    try {
      const json = JSON.parse(text)
      throw new Error(json.message || json.msg || text)
    } catch (e) {
      if (e instanceof Error && e.message && !e.message.startsWith('{')) throw e
      throw new Error(text || '下载模板失败')
    }
  }
  saveBlob(blob, '瓶颈明细_上传模板.xlsx')
}

export async function importBnExcel(file) {
  const postOnce = () => {
    const formData = new FormData()
    formData.append('file', file)
    return pvaRequest.post('/bottleneck-detail/import', formData, {
      params: withMc(),
      timeout: 600000,
      responseType: 'json',
      transformRequest: [(data, headers) => {
        delete headers['Content-Type']
        return data
      }]
    })
  }
  try {
    return await postOnce()
  } catch (err) {
    if (err?.code === 'ERR_NETWORK') {
      await new Promise((r) => setTimeout(r, 800))
      return postOnce()
    }
    throw err
  }
}

function saveBlob(data, filename) {
  const url = URL.createObjectURL(data)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

async function readBlobError(blob) {
  try {
    const text = await blob.text()
    const json = JSON.parse(text)
    return json.message || json.msg || text
  } catch (e) {
    return '导出失败'
  }
}

export function formatBnDuration(ms) {
  const n = Number(ms)
  if (!Number.isFinite(n) || n < 0) return ''
  if (n < 1000) return `${Math.round(n)} 毫秒`
  const sec = n / 1000
  if (sec < 60) return `${sec.toFixed(1)} 秒`
  const min = Math.floor(sec / 60)
  const rem = Math.round(sec % 60)
  return rem > 0 ? `${min} 分 ${rem} 秒` : `${min} 分`
}

export function getBnSplitMonthMonths() {
  return pvaRequest.get('/bottleneck-detail/split-month/months', { params: withMc() })
}

export function applyBnSplitMonth(month) {
  return pvaRequest.post('/bottleneck-detail/split-month/apply', null, {
    params: withMc({ month }),
    // 同步校验 + 大库 COUNT 可能较慢，与导入/导出一致用 10 分钟
    timeout: 600000
  })
}

export function getBnSplitMonthJobStatus() {
  return pvaRequest.get('/bottleneck-detail/split-month/job-status', {
    params: withMc(),
    timeout: 120000
  })
}

/** 轮询后台拆月任务，直到 done / failed / 超时。 */
export async function waitBnSplitMonthDone(maxWaitMs = 600000, intervalMs = 3000) {
  const deadline = Date.now() + maxWaitMs
  while (Date.now() < deadline) {
    const res = await getBnSplitMonthJobStatus()
    if (res.data?.code !== 200) {
      throw new Error(readPvaError(res))
    }
    const job = res.data?.data || {}
    if (job.status === 'done') {
      return job.summary || '拆月成周完成'
    }
    if (job.status === 'failed') {
      throw new Error(job.error || '拆月成周失败')
    }
    if (job.status !== 'running') {
      return job.summary || '拆月成周完成'
    }
    await new Promise((r) => setTimeout(r, intervalMs))
  }
  throw new Error('拆月任务超时，请稍后点击「刷新投产计划」查看结果')
}

export async function exportBnExcel() {
  const clientT0 = Date.now()
  const res = await pvaRequest.get('/bottleneck-detail/export', {
    params: withMc(),
    responseType: 'blob',
    timeout: 600000
  })
  const clientMs = Date.now() - clientT0
  const numHeader = (key) => {
    const v = res.headers?.[key]
    if (v == null || v === '') return null
    const n = Number(v)
    return Number.isFinite(n) ? n : null
  }
  const serverMs = numHeader('x-bn-export-ms')
  const fillMs = numHeader('x-bn-export-fill-ms')
  const rawSheetsMs = numHeader('x-bn-export-rawsheets-ms')
  const integrateWriteMs = numHeader('x-bn-export-integratewrite-ms')
  const poiWriteMs = numHeader('x-bn-export-poiwrite-ms')
  const zipMs = numHeader('x-bn-export-zip-ms')
  const exportBuild = res.headers?.['x-bn-export-build'] || null
  const integratePrefetchMs = numHeader('x-bn-export-integrateprefetch-ms')
  const rawPrefetchMs = numHeader('x-bn-export-rawprefetch-ms')
  const formulaCount = numHeader('x-bn-export-formula-count')
  const modelSheetsMs = numHeader('x-bn-export-modelsheets-ms')
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (contentType.includes('application/json')) {
    throw new Error(await readBlobError(blob))
  }
  if (blob.size < 4096) {
    const head = await blob.slice(0, 1).text()
    if (head === '{') {
      throw new Error(await readBlobError(blob))
    }
  }
  const downloadName = filenameFromResponse(res, bottleneckExportFallbackName())
  saveBlob(blob, downloadName)
  return {
    clientMs,
    serverMs,
    fillMs,
    rawSheetsMs,
    integrateWriteMs,
    poiWriteMs,
    zipMs,
    exportBuild,
    integratePrefetchMs,
    rawPrefetchMs,
    formulaCount,
    modelSheetsMs
  }
}
