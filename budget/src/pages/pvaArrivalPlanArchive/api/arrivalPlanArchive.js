import { createAuthAxios } from '../../../modules/fileVaultAuth/createAuthAxios'
import { currentMc, withMc } from '../../pvaShared/mc'

const API_BASE = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'

const request = createAuthAxios({
  baseURL: API_BASE,
  timeout: 180000
})

/** 后端 message 提取（兼容 code=500 但 HTTP 200）。 */
export function readError (errOrRes) {
  const body = errOrRes?.response?.data ?? errOrRes?.data ?? errOrRes
  if (body && typeof body === 'object' && body.message) return String(body.message)
  return errOrRes?.message || '请求失败'
}

/** 权限摘要：能否上传、能否看全部行。 */
export function getScope () {
  return request.get('/arrival-plan-archive/scope', { params: withMc() })
}

/** 存档列表（后端已按 Sheet 授权过滤，看不到没释放给自己的存档）。 */
export function listArchives () {
  return request.get('/arrival-plan-archive/list', { params: withMc() })
}

/** 某份存档的 Sheet 释放配置（仅上传人/管理员可读）。 */
export function getPermissions (id) {
  return request.get(`/arrival-plan-archive/${id}/permissions`, { params: withMc() })
}

/** 保存 Sheet 释放配置：grants = { "采购名": ["sheet1", "sheet2"] }。 */
export function savePermissions (id, grants) {
  return request.post(`/arrival-plan-archive/${id}/permissions`, { grants }, { params: withMc() })
}

/** 触发后台预热（把该存档所有 sheet 解析成 JSON 落盘）。 */
export function warmupArchive (id) {
  return request.post(`/arrival-plan-archive/${id}/warmup`, {}, { params: withMc() })
}

/**
 * ONLYOFFICE 页面地址（与个人页 iframe 同一套 aps-oo）。
 *
 * @param {'edit'|'view'} mode edit=在线改；view=只读预览（折叠 +/- 与 Excel 一致）
 */
export function onlyOfficeFrameUrl (id, mode = 'edit', bust) {
  const q = new URLSearchParams()
  q.set('id', id)
  if (mode === 'view') q.set('mode', 'view')
  // 默认不传 t：t 会参与后端 documentKey 计算，每次打开都变会让
  // DS 把同一份文件当新文档重新下载+解析（打开慢的主因）。
  // 只有确实要强制刷新时才传 bust。
  if (bust) q.set('t', String(bust))
  q.set('oo', 'v27')
  return `/vendor/luckysheet/aps-oo.html?${q.toString()}`
}

/** 汇总页「查看」：只读整本工作簿（勿再用 Luckysheet，无分组折叠）。 */
export function sheetViewUrl (id) {
  return onlyOfficeFrameUrl(id, 'view')
}

/** 上传 xlsx（后端原样存档，保留全部样式）。 */
export function uploadArchive (file, onProgress) {
  const fd = new FormData()
  fd.append('file', file)
  return request.post('/arrival-plan-archive/upload', fd, {
    params: withMc(),
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
    onUploadProgress: (e) => {
      if (typeof onProgress === 'function' && e.total) {
        onProgress(Math.round((e.loaded / e.total) * 100))
      }
    }
  })
}

/** 取按登录人裁剪后的 xlsx 字节（管理员/上传人拿整个文件）。 */
export function fetchArchiveFile (id, { download = false } = {}) {
  return request.get(`/arrival-plan-archive/${id}/file`, {
    params: withMc({ download: download ? 'true' : 'false' }),
    responseType: 'blob',
    timeout: 300000
  })
}

/** 删除存档（仅上传人与管理员）。 */
export function deleteArchive (id) {
  return request.delete(`/arrival-plan-archive/${id}`, { params: withMc() })
}

/**
 * 线下改（第 1 步）：导出只含本人行的 xlsx。
 * 与在线编辑用同一套个人视图，行号与总表一致，改完可直接导入。
 */
export function fetchArchiveExport (id, sheet) {
  return request.get(`/arrival-plan-archive/${id}/export`, {
    params: withMc(sheet ? { sheet } : {}),
    responseType: 'blob',
    timeout: 300000
  })
}

/** 后台预热本人导出视图，打开页即可调，导出易走磁盘缓存。 */
export function prepareMyExportView (id, sync, personal) {
  const params = personal ? { personal: '1' } : {}
  if (sync) {
    params.sync = '1'
  }
  return request.post(`/arrival-plan-archive/${id}/prepare-my-view`, null, {
    params: withMc(params),
    timeout: sync ? 300000 : 60000
  })
}

/** 轻量轮询：个人视图是否与当前总表同步（与在线/导出同源）。 */
export function getMyViewReady (id, personal) {
  const params = personal ? { personal: '1' } : {}
  return request.get(`/arrival-plan-archive/${id}/my-view-ready`, {
    params: withMc(params),
    timeout: 15000
  })
}

/** 顶栏保存：对 DS 下发 forcesave（与表内 Ctrl+S 同源回调）。 */
export function forceSaveOnlyOffice (id, payload) {
  const body = typeof payload === 'string'
    ? { documentKey: payload }
    : (payload || {})
  return request.post(`/onlyoffice/${id}/forcesave`, body, {
    params: withMc(),
    timeout: 30000
  })
}

/**
 * 线下改（第 2 步）：导入改好的 xlsx，后端只采纳「采购列=本人」的行。
 *
 * <p>采购**不能新增行**：多出来的行会被后端拒绝，并在
 * {@code blockedInserts} 里带出 SHEET 名与料号，供页面弹窗提示。</p>
 */
export function uploadArchiveImport (id, file, opts = {}) {
  const fd = new FormData()
  fd.append('file', file)
  const params = withMc()
  if (opts.pasteRow) {
    params.pasteRow = String(opts.pasteRow)
  }
  return request.post(`/arrival-plan-archive/${id}/import`, fd, {
    params,
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000
  })
}

/**
 * 最近一次在线编辑保存的结果（含被拒绝的改动）。
 *
 * <p>ONLYOFFICE 的保存走文档服务器回调，浏览器端拿不到结果，
 * 所以保存后轮询这个接口，把「禁止新增 / 机种格被拒」弹给用户。</p>
 */
export function getLastSave (id) {
  return request.get(`/onlyoffice/${id}/last-save`, { params: withMc() })
}

/** 总表版本：采购保存后汇总页据此自动刷新。 */
export function getArchiveRevision (id, personal, mc) {
  const params = {}
  if (personal) {
    params.personal = '1'
  }
  if (mc) {
    params.mc = '1'
  }
  return request.get(`/arrival-plan-archive/${id}/revision`, { params: withMc(params) })
}

export function getWarmupStatus (id) {
  return request.get(`/arrival-plan-archive/${id}/warmup-status`, { params: withMc() })
}

/** 提交记录：谁在何时改了哪一行哪一格。 */
export function getSubmitLogs (id) {
  return request.get(`/arrival-plan-archive/${id}/submit-logs`, { params: withMc() })
}

/** 生成齐套率：按项目×周，木桶取最短，写进总表新 sheet「齐套率」。 */
export function generateKitRate (id) {
  return request.post(`/arrival-plan-archive/${id}/kit-rate`, {}, {
    params: withMc(),
    timeout: 300000
  })
}

/**
     * 浏览器下载 blob。
     *
     * <p>{@code revokeObjectURL} **不能**在 click() 后立刻调用：
     * 现代浏览器的 a.click() 是异步的，立刻 revoke 会让下载器读不到数据，
     * 表现就是「点了没反应」，而且不报错，极难排查。
     * 这里延迟 1 秒再释放。</p>
     */
    export function downloadBlob (blob, filename) {
        if (!(blob instanceof Blob)) {
            throw new Error('下载内容不是文件');
        }
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = filename;
        a.style.display = 'none';
        document.body.appendChild(a);
        a.click();
        // 延迟移除 + 释放，给浏览器留出读取时间
        setTimeout(function () {
            try {
                a.remove();
            } catch (e) { /* 忽略 */ }
            try {
                URL.revokeObjectURL(url);
            } catch (e) { /* 忽略 */ }
        }, 1000);
    }