<template>
  <!--
    关键：这一层不能有任何「占高度」的元素。
    ONLYOFFICE 按设备像素算点击坐标，编辑器起点一旦不是 (0,0)，
    就会带小数偏移（如 44px × 110% 缩放 = 48.4），表现为
    「点一个格子选中上面那个」—— 见 aps-oo.html 里的同类注释。
    所以顶栏改成 position:fixed 悬浮，完全脱离文档流，不占布局高度。
  -->
  <div class="apm">
    <!-- 顶栏：占用独立高度，不覆盖 Excel 任何一行 -->
    <div class="apm-bar">
      <span class="apm-title">{{ fileName || 'TOP7瓶颈明细MC填写' }}</span>
      <el-tag v-if="mc" size="small" type="success" effect="plain">{{ mc }}</el-tag>
      <el-tag v-if="uploadedAt" size="small" type="warning" effect="plain">
        最新：{{ uploadedAt }}
      </el-tag>
      <el-tag v-if="rowScope" size="small" type="info" effect="plain">{{ rowScope }}</el-tag>
      <span class="apm-spacer"></span>
      <span v-if="saving" class="apm-save-quiet">{{ saveHint || '正在核对…' }}</span>
      <el-button size="small" :disabled="busy" @click="reload(true)" :loading="loading">刷新</el-button>
      <el-button size="small" type="primary" :disabled="busy" @click="exportOffline">导出 Excel</el-button>
      <el-button
        size="small"
        :disabled="busy"
        :loading="openingBrowser"
        @click="importOffline"
      >
        {{ feishuInApp ? '导入（用浏览器打开）' : '导入' }}
      </el-button>
      <el-button
        native-type="button"
        size="small"
        type="success"
        :disabled="busy || loading || !frameSrc"
        :loading="saving"
        @click.prevent="requestSave"
      >
        保存
      </el-button>
      <el-button size="small" @click="toggleFullscreen">{{ isFull ? '退出全屏' : '全屏' }}</el-button>
    </div>

    <!-- Excel 主体：占据顶栏之外的剩余空间 -->
    <main class="apm-stage">
      <div v-if="loading" class="apm-mask">
        <span class="apm-spinner"></span>
        <span>{{ loadPhase || '正在打开 TOP7瓶颈明细MC填写…' }}</span>
      </div>
      <div v-else-if="errorText" class="apm-mask apm-error">
        <p>{{ errorText }}</p>
        <el-button size="small" @click="reload">重试</el-button>
      </div>
      <iframe
        v-else-if="frameSrc"
        :key="frameSrc"
        class="apm-frame"
        :src="frameSrc"
        frameborder="0"
        @load="relayoutFrame"
      />
      <div v-else class="apm-mask">
        <p>还没有释放给你的 TOP7瓶颈明细MC填写，请联系计划员。</p>
      </div>

      <!-- 耗时操作遮罩：锁住整页，显示进度文案，避免误以为没反应 -->
      <div v-if="busy" class="apm-busy">
        <span class="apm-spinner"></span>
        <p>{{ busyText }}</p>
        <p class="apm-busy-hint">请勿关闭页面或重复点击</p>
      </div>
    </main>
  </div>
</template>
<script>
import { ElMessage } from 'element-plus'
import { softAlert } from '../pvaShared/softAlert'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../utils/feishuInAppBrowser'
import {
  listArchives,
  readError,
  getLastSave,
  prepareMyExportView,
  getMyViewReady,
  forceSaveOnlyOffice,
  getArchiveRevision
} from './api/index'

export default {
  name: 'ArrivalPlanMc',
  data () {
    return {
      loading: true,
      errorText: '',
      archives: [],
      activeId: '',
      fileName: '',
      mc: '',
      rowScope: '',
      uploadedAt: '',
      frameSrc: '',
      loadPhase: '',
      /**
       * 强制刷新计数。只有它为真时才给 iframe 带 `t` 参数（会改变 documentKey，
       * 让 DS 重新拉文件）。平时留空，保证 DS 复用已解析的文档、打开更快。
       */
      refreshKey: 0,
      isFull: false,
      /** 耗时操作进行中：锁住整页，避免用户重复点击 */
      busy: false,
      busyText: '',
      /** 在线保存进行中（转圈 + 等后端回调） */
      saving: false,
      saveHint: '',
      feishuInApp: isFeishuInAppBrowser(),
      openingBrowser: false,
      editorRevision: 0
    }
  },
  mounted () {
    // public/index.html 里 <title> 是写死的，这里按页面覆盖
    document.title = 'TOP7瓶颈明细MC填写'
    this._watchStartedAt = Date.now()
    // 建立基线：记下「本次页面打开时刻」，之后只处理这之后产生的结果。
    // 否则磁盘上的历史记录（例如上次被拒的旧结果）会在打开页面时被当成
    // 新错误弹出来 —— 之前就出现过「料号 160-2384 明明没改却弹拒绝」。
    this.reload()
    // ⚠️ 不再定时轮询「保存结果」。
    // 之前每 4 秒拉一次 /last-save，会把历史记录当成新结果弹出来
    // （实测：用户只是缩放了一下，就弹出上次的拒绝提示）。
    // 现在只有点保存 / Ctrl+S 之后才轮询（submitSave / beginSaveWait 里驱动）。
    // 窗口尺寸变化（含 DevTools 打开/关闭、分屏、全屏）：重新取整并让编辑器重算
    this._onCtrlS = (e) => {
      if (!(e.ctrlKey || e.metaKey) || e.altKey) return
      if (e.key !== 's' && e.key !== 'S') return
      e.preventDefault()
      this.requestSave()
    }
    this._onWinResize = () => {
      clearTimeout(this._relayoutTimer)
      this._relayoutTimer = setTimeout(() => this.relayoutFrame(), 180)
    }
    window.addEventListener('resize', this._onWinResize)
    this._onFrameMessage = (ev) => {
      if (ev.origin !== window.location.origin) return
      const d = ev.data
      if (!d || typeof d !== 'object') return
      if (d.type === 'pva-save-check' || d.type === 'pva-save-start') {
        this.beginSaveWait()
      }
      if (d.type === 'pva-user-save') {
        // 用户在表格里按了 Ctrl+S / 点保存：后端要靠 /forcesave 才知道
        // 「这次是真保存」，否则 callback 会被防呆闸门拦掉。
        this.markUserSave()
      }
      if (d.type === 'pva-loading-stage') {
        this.loadPhase = d.message || ''
      }
      if (d.type === 'pva-editor-ready') {
        this.loadPhase = ''
        this.loading = false
        this.$nextTick(() => this.relayoutFrame())
      }
      if (d.type === 'pva-editor-timeout') {
        // 编辑器 25 秒没回报 ready：撤掉遮罩，别让用户一直看转圈。
        // 表格通常其实已经能用了（ONLYOFFICE 会话已建），
        // 只是 onDocumentReady 没回调。
        this.loadPhase = ''
        this.loading = false
        this.$message?.warning?.(
          '表格加载较慢，已为你打开界面。若内容为空请点「刷新」重试。')
      }
    }
    window.addEventListener('message', this._onFrameMessage)
    window.addEventListener('keydown', this._onCtrlS, true)
    // 表格里的 Ctrl+S 在跨域格子里，父页面经常收不到按键。
    // 文档服务器仍会回调。这里只认「这次打开之后」的新结果，核对通过就弹保存完成。
    this._saveWatch = setInterval(() => {
      if (!this.activeId || this._checkingLastSave) return
      this.checkLastSave(true)
    }, 300)
    this._revisionWatch = setInterval(() => { this.checkEditorRevision() }, 1500)
  },
  beforeUnmount () {
    clearTimeout(this._relayoutTimer)
    clearTimeout(this._savePollDeadlineTimer)
    if (this._watchTimer) {
      clearInterval(this._watchTimer)
      this._watchTimer = null
    }
    if (this._saveWatch) {
      clearInterval(this._saveWatch)
      this._saveWatch = null
    }
    if (this._revisionWatch) {
      clearInterval(this._revisionWatch)
      this._revisionWatch = null
    }
    if (this._onCtrlS) {
      window.removeEventListener('keydown', this._onCtrlS, true)
    }
    if (this._onWinResize) {
      window.removeEventListener('resize', this._onWinResize)
    }
    if (this._onFrameMessage) {
      window.removeEventListener('message', this._onFrameMessage)
    }
  },
  methods: {
    /**
     * 让编辑器重算内部坐标，使点击与单元格 1:1。
     *
     * <p><b>不要在这里回写 iframe 的 width/height。</b>尺寸完全由 CSS 决定
     * （stage 是 flex 剩余空间，iframe 用 100% 铺满）。若用
     * {@code window.innerWidth/innerHeight} 回写像素值，会忽略顶栏高度、
     * 和 CSS 打架，ONLYOFFICE 在尺寸不一致的那一帧读到错误容器大小，
     * 点击就整体偏移。</p>
     *
     * <p>正确做法：只通知内部重算。真正的偏移根因是跨屏 DPR 变化，
     * 由 {@code pvaRecreateEditor()} 处理（见 aps-oo.js）。</p>
     */
    relayoutFrame () {
      const fix = () => {
        try {
          const f = this.$el.querySelector('.apm-frame')
          if (!f) {
            return
          }
          const win = f.contentWindow
          if (!win) {
            return
          }
          // 跨屏拖动会改变 devicePixelRatio。外层先检测，变了就让 iframe 重建
          // （iframe 内部自己也有监听，这里做兜底 —— 两层都触发时内部有幂等判断）。
          const dpr = window.devicePixelRatio || 1
          if (this._lastDpr && Math.abs(dpr - this._lastDpr) >= 0.01) {
            this._lastDpr = dpr
            if (typeof win.pvaRecreateEditor === 'function') {
              win.pvaRecreateEditor()
              return
            }
          }
          this._lastDpr = dpr
          if (typeof win.pvaFitEditorSize === 'function') {
            win.pvaFitEditorSize()
          }
          const ed = win.pvaEditorInstance
          if (ed && typeof ed.resizeEditor === 'function') {
            ed.resizeEditor()
          }
        } catch (e) {
          // 未就绪 / 跨域：忽略
        }
      }
      // 只校正一次。连打 resizeEditor 会让表格反复重排，打开时一直转圈。
      setTimeout(fix, 200)
    },
    /**
     * 打开页面就自动取「上传时间最新」的那份存档，直接进 ONLYOFFICE 编辑。
     *
     * <p>不依赖列表顺序：显式按 uploadedAt（yyyy-MM-dd HH:mm:ss）取最大。
     * 这种定长格式的字典序 == 时间序，所以直接用字符串比较即可。</p>
     */
    /**
     * 拉存档列表并（必要时）重建编辑器。
     *
     * @param {boolean} force 强制重建 iframe。默认只在「存档换了」时才重建，
     *   避免每次轮询刷新都把编辑器重载。但「保存被取消后要回滚显示」必须
     *   强制重建 —— 那时存档 id 没变，不重建的话编辑器还是旧内容。
     */
    async reload (force) {
      this.loading = true
      this.errorText = ''
      this.loadPhase = ''
      try {
        const res = await listArchives()
        const list = res.data?.data || []
        this.archives = list
        if (!list.length) {
          this.frameSrc = ''
          // 注意：这里不能 return，否则下面的 checkLastSave() 会被跳过
        } else {          const latest = this.pickLatest(list)
          const changed = force || !this.activeId || this.activeId !== latest.id
          this.activeId = latest.id
          this.fileName = latest.fileName || 'TOP7瓶颈明细MC填写'
          this.mc = latest.mc || ''
          // MC 模式不是按采购列裁行：基表共享只读，追加区只显示本人填写的行。
          this.rowScope = '基表共享 · 仅本人填写行'
          this.uploadedAt = latest.uploadedAt || ''
          if (changed) {
            this.frameSrc = ''
            if (force) {
              // 强制刷新才改 t，让 DS 重新拉取最新文件。
              // 下载失败会被记在旧钥匙上，不换钥匙再开还是同一句报错。
              this.refreshKey = Date.now()
            }
            // MC 视图（基础包+本人增量）由编辑器下载时现场生成，无需等采购视图缓存
            this.loadPhase = '正在打开…'
            this.buildFrame()
            this.captureEditorRevision(latest.id)
          }
        }
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.loading = false
      }
      // 记下当前已落盘的保存时间，避免一进页就把历史保存当成「刚保存成功」弹窗
      await this.syncSaveBaseline()
      // ⚠️ 不再在这里 checkLastSave：刷新页面会把历史拒绝记录当成新结果弹出来。
      // 保存结果只在用户点保存 / Ctrl+S 之后才查。
    },
    /** 后台预热个人 xlsx，让「导出 Excel」尽量秒开。 */
    prefetchExportView () {
      if (!this.activeId) return
      prepareMyExportView(this.activeId, false, true).catch(() => {})
    },
    /** 取 uploadedAt 最大的那份；时间缺失或格式异常时退回列表首项。 */
    pickLatest (list) {
      let best = list[0]
      let bestAt = ''
      for (const a of list) {
        const at = String(a.uploadedAt || '')
        if (at > bestAt) {
          bestAt = at
          best = a
        }
      }
      return best
    },
    /** 上传后的个人视图还在写盘时先等，避免编辑器去拉一个还不存在的文件。 */
    async waitOwnerView (id) {
      const deadline = Date.now() + 60000
      while (Date.now() < deadline) {
        try {
          const st = await getMyViewReady(id, true)
          if (st.data?.data?.ready) return true
        } catch (e) { /* 下一轮再问 */ }
        this.loadPhase = '正在生成个人视图，完成后自动打开…'
        await new Promise(resolve => setTimeout(resolve, 1500))
      }
      return false
    },
    /** iframe 指向 aps-oo（ONLYOFFICE）；身份由后端会话决定。 */
    buildFrame () {
      if (!this.activeId) {
        this.frameSrc = ''
        return
      }
      // 用 ONLYOFFICE 渲染，格式 100% 与 Excel 一致（Luckysheet 会丢样式/折叠/条件格式）。
      // 不传 sheet：整本工作簿交给 ONLYOFFICE，Sheet 切换用它自己的底部页签。
      const q = new URLSearchParams()
      q.set('id', this.activeId)
      q.set('mode', 'edit')
      // 个人入口：管理员也只看本人采购行（汇总页再开全表）
      q.set('mc', '1')
      // 只用来让浏览器拉到新的 aps-oo.html，不参与 document.key（key 只认 t）
      q.set('oo', 'v28')
      // 不要加 Date.now() 之类的时间戳：它会参与 documentKey 计算，
      // 导致 DS 每次都把同一份文件当新文档重新解析（打开慢的主因）。
      // 需要强制刷新时，用 refreshKey 手动递增即可。
      if (this.refreshKey) {
        q.set('t', String(this.refreshKey))
      }
      this.frameSrc = `/vendor/luckysheet/aps-oo.html?${q.toString()}`
    },
    /**
     * 导出 Excel。
     *
     * <p>走 axios（必须带 X-Budget-Fv-Auth 头，纯 window.open 会 401）。</p>
     *
     * <p><b>为什么要有全屏遮罩：</b>导出要先按登录人裁剪 8.8MB 工作簿，
     * 首次（缓存未命中）可能几十秒。之前只弹一条 $message，几秒后自动消失，
     * 用户以为没反应就反复点，反而更慢。现在用 {@link #busy} 锁住整页并显示
     * 可读进度文案，结束（无论成功失败）都弹窗告知，状态明确。</p>
     *
     * <p>之前「点了没反应」的另一个原因：{@code res.data} 在鉴权失败时是 JSON
     * 而不是 Blob，{@code URL.createObjectURL(json)} 抛错但被吞掉。
     * 所以这里显式校验类型。</p>
     */
    async exportOffline () {
      if (this.busy) return
      if (!this.activeId) {
        this.$message?.warning?.('还没有可导出的存档')
        return
      }
      this.busy = true
      this.busyText = '正在检查个人视图缓存…'
      const t0 = Date.now()
      try {
        const api = await import('./api')
        let ready = false
        try {
          const st = await getMyViewReady(this.activeId, true)
          ready = !!(st.data?.data?.ready)
        } catch (e) {
          /* 忽略 */
        }
        if (!ready) {
          this.busyText = '首次导出正在生成个人视图（大表约 15～45 秒，与在线打开同一步，仅需一次）…'
          await prepareMyExportView(this.activeId, true)
        } else {
          this.busyText = '正在下载与在线表格相同的个人视图…'
        }
        const res = await api.fetchArchiveExport(this.activeId)
        const blob = res.data
        if (!(blob instanceof Blob)) {
          throw new Error('导出返回的不是文件（可能是登录失效）')
        }
        if (blob.size < 4) {
          throw new Error('导出的文件是空的（' + blob.size + ' 字节）')
        }
        const base = (this.fileName || 'TOP7瓶颈明细MC填写').replace(/\.xlsx?$/i, '')
        const name = `编辑-${base}.xlsx`
        api.downloadBlob(blob, name)
        const sec = Math.round((Date.now() - t0) / 1000)
        const mb = (blob.size / 1024 / 1024).toFixed(1)
        await softAlert(
          `已导出：${name}\n大小：${mb} MB\n耗时：${sec} 秒\n\n`
          + '在 Excel 里粘贴带公式的行后，请点「导入」提交。\n'
          + '（在线里 Ctrl+V 从桌面 Excel 粘贴通常只有样式、不带公式。）',
          '导出成功',
          'info')
      } catch (e) {
        await softAlert(`导出失败：${readError(e)}`, '导出 Excel', 'warning')
      } finally {
        this.busy = false
        this.busyText = ''
      }
    },
    async openImportInSystemBrowser () {
      this.openingBrowser = true
      try {
        const mode = await feishuRedirectUploadToSystemBrowser()
        if (mode === 'opened') {
          ElMessage.success('已尝试用系统浏览器打开，请在浏览器里点「导入」')
          return
        }
        if (mode === 'copied') {
          ElMessage.warning('无法直接外开，本页链接已复制，请粘贴到 Chrome / Edge 打开后再导入')
          return
        }
        ElMessage.error(FEISHU_UPLOAD_BLOCK_TIP)
      } finally {
        this.openingBrowser = false
      }
    },
    importOffline () {
      if (this.busy) return
      if (this.feishuInApp) {
        this.openImportInSystemBrowser()
        return
      }
      const input = document.createElement('input')
      input.type = 'file'
      input.accept = '.xlsx,.xlsm'
      input.onchange = async () => {
        const file = input.files && input.files[0]
        if (!file) return
        const pasteRow = window.prompt(
          '若上传的是「只有粘贴块」的小文件，请填汇总表起始行号（Excel 行号）；\n'
          + '若是本页「导出」的完整文件，直接点确定留空即可。',
          ''
        )
        if (pasteRow === null) return
        this.busy = true
        this.busyText = '正在校验…'
        try {
          const api = await import('./api')
          const opts = {}
          const pr = String(pasteRow || '').trim()
          if (/^\d+$/.test(pr)) opts.pasteRow = pr
          const res = await api.uploadArchiveImport(this.activeId, file, opts)
          const d = res.data?.data || {}
          const skipped = d.skipped || []
          const blocked = d.blockedInserts || []

          // ── 采购被禁止新增到料行：单独弹一个醒目提示 ──────────────────
          // 需求：弹「禁止新增 SHEET xxx 中主料 yyy 的到料行…」。
          // 料号由后端按「该行所在组的第一个料号」回填，这里只负责展示。
          if (blocked.length) {
            await this.alertBlockedInserts(blocked)
          }

          const ins = d.insertedRows > 0 ? `\n新增行：${d.insertedRows}` : ''
          const otherSkip = skipped.filter((s) => typeof s === 'string'
            && !s.startsWith('禁止新增SHEET')
            && !s.startsWith('禁止新增')
            && !s.includes('机种格只允许改'))
          const sk = otherSkip.length
            ? `\n\n其他未保存（${otherSkip.length} 处）：\n` + otherSkip.slice(0, 5).join('\n')
            : ''
          // 只有在没有更醒目的拦截提示时，才弹普通结果框，避免连弹三个
          if (!blocked.length) {
            await softAlert((res.data?.message || '导入完成') + ins + sk,
              '导入结果', 'info')
          } else if (ins) {
            this.$message?.success?.((res.data?.message || '导入完成') + ins)
          }
          await this.reload()
        } catch (e) {
          const body = e?.response?.data
          const payload = body?.data
          const blocked = payload?.blockedInserts || []
          if (blocked.length) {
            await this.alertBlockedInserts(blocked)
          } else {
            await softAlert(`导入失败：${readError(e)}`, '导入', 'warning')
          }
        } finally {
          this.busy = false
          this.busyText = ''
        }
      }
      input.click()
    },
    async captureEditorRevision (id) {
      if (!id) return
      try {
        const res = await getArchiveRevision(id, false, true)
        this.editorRevision = Number(res.data?.data?.mtime || 0)
      } catch (e) { /* 忽略 */ }
    },
    async checkEditorRevision () {
      if (!this.activeId || !this.frameSrc || this.saving || this.busy || this.loading) return
      try {
        const res = await getArchiveRevision(this.activeId, false, true)
        const data = res.data?.data || {}
        const mtime = Number(data.mtime || 0)
        const viewsReady = !!data.viewsReady
        if (!mtime) return
        if (!this.editorRevision) {
          this.editorRevision = mtime
        }
        if (mtime === this.editorRevision && viewsReady && this.frameSrc) return
        this.frameSrc = ''
        this.loadPhase = '总表正在同步，完成后显示…'
        this.loading = true
        await this.reload(true)
      } catch (e) { /* 忽略 */ }
    },
    /** 同步「上次已成功落盘」时间戳，进页/刷新时调用，不弹窗。 */
    async syncSaveBaseline () {
      if (!this.activeId) return
      try {
        const res = await getLastSave(this.activeId)
        const d = res.data?.data
        if (d && d.mine && d.at != null) {
          this._lastKnownSaveAt = d.at
          this._lastNotifiedSaveAt = d.at
          this._saveBaselineReady = true
        }
      } catch (e) {
        /* 忽略 */
      }
    },
    saveRelevantSkipped (skipped) {
      const list = skipped || []
      return list.filter((s) => {
        if (typeof s !== 'string') return false
        return s.includes('不是你的')
          || s.includes('不可改')
          || s.includes('禁止新增')
          || s.includes('机种格')
          || s.includes('已忽略')
          || s.includes('已跳过')
      })
    },
    blockedInsertLine (b) {
      if (b && b.message) return String(b.message)
      const pn = (b && b.partNo) ? String(b.partNo).trim() : ''
      if (pn) return `料号${pn} 禁止新增到料行，请联系管理员添加`
      return '禁止新增到料行，请联系管理员添加'
    },
    alertBlockedInserts (blocked) {
      if (!blocked || !blocked.length) return Promise.resolve()
      const lines = blocked.slice(0, 10).map((b) => this.blockedInsertLine(b))
      const more = blocked.length > 10 ? `\n…还有 ${blocked.length - 10} 处` : ''
      return this.showSaveResultAlert(
        `${lines.join('\n')}${more}\n\n本次未写入总表，当前表格上的改动都还在。\n`
        + '请删掉误增的到料行后再保存。',
        '禁止新增到料行',
        'info'
      )
    },
    async alertBlockedModelEdits (blockedModel) {
      if (!blockedModel || !blockedModel.length) return
      const lines = blockedModel.slice(0, 10).map((b) => {
        let s = ''
        if (b.sheet) s += `SHEET ${b.sheet}`
        if (b.partNo) s += `${s ? ' · ' : ''}料号 ${b.partNo}`
        if (b.message) s = s ? `${s}\n${b.message}` : b.message
        if (b.oldValue != null || b.newValue != null) {
          s += `${s ? '\n' : ''}  「${b.oldValue ?? ''}」→「${b.newValue ?? ''}」`
        }
        return s || '机种格改动被拒绝'
      })
      const more = blockedModel.length > 10
        ? `\n…还有 ${blockedModel.length - 10} 处` : ''
      await this.showSaveResultAlert(
        `${lines.join('\n\n')}${more}\n\n机种格只允许改「到料计划」后面的编号，未通过的改动未写入总表。\n\n请点击「确定」。`,
        '机种格改动被拒绝',
        'warning'
      )
    },
    async alertForeignRowSkips (skipped, partialOk) {
      const lines = this.saveRelevantSkipped(skipped).slice(0, 12)
      if (!lines.length) return false
      const tail = partialOk
        ? '\n\n属于您的改动已写入；以上未写入部分已忽略。'
        : '\n\n以上改动未写入总表。'
      await this.showSaveResultAlert(
        `${lines.join('\n')}${tail}\n\n请点击「确定」。`,
        '部分改动未保存',
        'warning'
      )
      return true
    },
    beginSaveWait () {
      const fresh = !this._awaitingSaveAck
      this._awaitingSaveAck = true
      if (fresh) {
        this._saveWaitStartedAt = Date.now()
        this._saveAnnounced = false
      }
      if (!this.saving) {
        this.saving = true
        this.saveHint = '正在核对…'
      }
      if (fresh || !this._savePollDeadlineTimer) {
        this.scheduleSaveResultPoll()
      }
    },
  /** 保存结束：弹窗盖在 iframe 上，只能点「确定」关掉（不用 toast）。 */
    showSaveResultAlert (message, title, type) {
      const tone = type === 'warning' || type === 'error' ? 'warning' : 'info'
      return softAlert(message, title || '保存已完成', tone)
    },
    isSaveResultForThisAttempt (at) {
      if (at == null) return false
      if (this._saveWaitStartedAt) {
        // 大表 merge 可能几十秒；DS「已保存」往往早于 callback 写 last-save
        return at >= this._saveWaitStartedAt - 15000
      }
      return at !== this._lastKnownSaveAt
    },
    closeSavingOverlay () {
      this.saving = false
      this.saveHint = ''
    },
    finishSavingUi () {
      this.closeSavingOverlay()
      this._awaitingSaveAck = false
      this.clearSavePollTimers()
      // 保存结束后同步版本基线，避免自己的保存触发自动刷新
      if (this.activeId) { this.captureEditorRevision(this.activeId) }
    },
    scheduleSaveResultPoll () {
      // 先清掉上一轮所有定时器（包括那串 setTimeout），否则每次保存都会
      // 累加一批新定时器 —— 结果就是同一个结果被反复查到、反复弹窗。
      this.clearSavePollTimers()
      const DEADLINE_MS = 90000
      this._savePollDeadlineTimer = setTimeout(async () => {
        if (!this._awaitingSaveAck) return
        for (let i = 0; i < 6; i++) {
          await this.checkLastSave(true)
          if (!this._awaitingSaveAck) return
          await new Promise((r) => { setTimeout(r, 2000) })
        }
        if (!this._awaitingSaveAck) return
        this.finishSavingUi()
      }, DEADLINE_MS)
      this._savePollTimers = []
      ;[0, 500, 1000, 1500, 2500, 4000, 6000, 9000, 12000, 18000, 25000, 35000, 50000,
        65000, 80000].forEach((ms) => {
        const t = setTimeout(() => {
          if (this._awaitingSaveAck && this.activeId) {
            this.checkLastSave()
          }
        }, ms)
        this._savePollTimers.push(t)
      })
    },
    /** 清掉保存轮询的全部定时器：截止计时器 + 那一串进度检查。 */
    clearSavePollTimers () {
      if (this._savePollDeadlineTimer) {
        clearTimeout(this._savePollDeadlineTimer)
        this._savePollDeadlineTimer = null
      }
      if (Array.isArray(this._savePollTimers)) {
        this._savePollTimers.forEach((t) => clearTimeout(t))
      }
      this._savePollTimers = []
    },
    frameBustToken () {
      if (!this.frameSrc) return ''
      const i = this.frameSrc.indexOf('?')
      if (i < 0) return ''
      const p = new URLSearchParams(this.frameSrc.slice(i + 1))
      return (p.get('t') || '').trim()
    },
    /**
     * 用户在表格里按 Ctrl+S / 点保存时调用。
     *
     * <p>后端有防呆闸门：callback 只有在收到过 {@code /forcesave} 请求后
     * 才允许写总表（否则「插一行」也会触发保存）。编辑器内部的 Ctrl+S
     * 不会自动走这个接口，所以这里补一次。</p>
     */
    async markUserSave () {
      if (!this.activeId) return
      try {
        const f = this.$el.querySelector('.apm-frame')
        let docKey = ''
        try {
          const win = f && f.contentWindow
          if (win && typeof win.pvaDocumentKey === 'function') {
            docKey = win.pvaDocumentKey()
          }
        } catch (e) { /* 跨域忽略 */ }
        await forceSaveOnlyOffice(this.activeId, {
          documentKey: docKey,
          bust: this.frameBustToken(),
          mc: '1'
        })
      } catch (e) {
        /* 失败不打扰用户：编辑器自己的 forcesave 仍会回传，只是要多等一轮 */
      }
    },
    /**
     * 右上角保存与页面上的 Ctrl+S。
     * 直接下发和表格 Ctrl+S 相同的 forcesave，不等连接器，也不等写回总表。
     */
    requestSave () {
      if (this.busy || this._saveRequesting) return
      if (!this.activeId || !this.frameSrc) {
        this.$message?.warning?.('编辑器还没加载完，请稍后再保存')
        return
      }
      this._saveRequesting = true
      this.beginSaveWait()
      const f = this.$el.querySelector('.apm-frame')
      let docKey = ''
      try {
        const win = f && f.contentWindow
        if (win && typeof win.pvaDocumentKey === 'function') {
          docKey = win.pvaDocumentKey()
        }
        // 交给表格自己的保存（和格子里 Ctrl+S 同一条），同时下面的命令立刻发给文档服务器。
        if (win && typeof win.pvaForceSave === 'function') {
          win.pvaForceSave()
        }
      } catch (e) { /* 忽略 */ }
      forceSaveOnlyOffice(this.activeId, {
        documentKey: docKey,
        bust: this.frameBustToken(),
        mc: '1'
      }).catch(() => {})
      setTimeout(() => { this._saveRequesting = false }, 1500)
    },
    async submitSave () {
      this.requestSave()
    },
    async checkLastSave (allowRejectedOnIdle) {
      if (!this.activeId) return
      if (!allowRejectedOnIdle && !this._awaitingSaveAck) return
      if (this._checkingLastSave) return
      this._checkingLastSave = true
      try {
        const res = await getLastSave(this.activeId)
        const d = res.data?.data
        if (!d || !d.mine) {
          return
        }
        const at = d.at
        // 基线保护：只处理「本次页面打开之后」产生的结果。
        // 否则磁盘上的历史拒绝记录会在打开页面时被反复弹出
        // （实测：料号 160-2384 根本没改，却一直弹「非到料计划行」）。
        const since = this._awaitingSaveAck
          ? (this._saveWaitStartedAt || this._watchStartedAt || 0)
          : (this._watchStartedAt || 0)
        if (at != null && at + 2000 < since) {
          if (!this._awaitingSaveAck) {
            this._lastNotifiedSaveAt = at
            this._lastKnownSaveAt = at
          }
          return
        }
        const blocked = d.blockedInserts || []
        const saveType = String(d.type || '')
        const accepted = saveType === 'queued' || saveType === 'checking'
          || saveType === 'processing' || saveType === 'saving'
        if (accepted) {
          if (!this._awaitingSaveAck || this._saveAnnounced || this._lastSuccessPopupAt === at) {
            if (this._awaitingSaveAck) this.closeSavingOverlay()
            return
          }
          this._saveAnnounced = true
          this._lastKnownSaveAt = at
          this._lastNotifiedSaveAt = at
          this._lastSuccessPopupAt = at
          this.closeSavingOverlay()
          await this.showSaveResultAlert(
            '您的改动已提交。\n\n'
            + '后台正在排队写入总表（无需在本页等待）；若校验未通过会再提示。\n\n'
            + '请点击「确定」。',
            '已提交',
            'success'
          )
          return
        }
        const isSuccess = saveType === 'merged' || saveType === 'all'
        if (isSuccess) {
          if (this._awaitingSaveAck) {
            if (!this._saveAnnounced) {
              this._saveAnnounced = true
              this._lastKnownSaveAt = at
              this._lastNotifiedSaveAt = at
              this._lastSuccessPopupAt = at
              this.closeSavingOverlay()
              await this.showSaveResultAlert(
                '您的到料计划已写入总表。\n\n请点击「确定」。',
                '保存已完成',
                'success'
              )
            }
            this.finishSavingUi()
          }
          return
        }
        const isThisAttempt = this.isSaveResultForThisAttempt(at)
        if (!this._awaitingSaveAck && this._lastNotifiedSaveAt === at) {
          return
        }
        if (this._awaitingSaveAck && !isThisAttempt) {
          return
        }
        if (!this._awaitingSaveAck && !allowRejectedOnIdle) {
          return
        }
        const shouldNotify = this._awaitingSaveAck && isThisAttempt
            && this._lastSuccessPopupAt !== at
        if (!shouldNotify && !allowRejectedOnIdle) {
          if (this._saveBaselineReady && isThisAttempt && at != null) {
            this._lastKnownSaveAt = at
          }
          if (!this._awaitingSaveAck) {
            this._lastNotifiedSaveAt = at
          }
          return
        }

        const markNotified = () => {
          this._lastKnownSaveAt = at
          this._lastNotifiedSaveAt = at
          this._lastSuccessPopupAt = at
        }

        const hardReject = saveType === 'rejected' || blocked.length > 0
        if (hardReject) {
          markNotified()
          this.finishSavingUi()
          await this.alertBlockedInserts(
            blocked.length ? blocked : [{ message: '禁止新增到料行，本次保存已取消。' }])
          return
        }

        if (isSuccess && shouldNotify) {
          if (this._saveAnnounced) {
            markNotified()
            this.finishSavingUi()
            return
          }
          markNotified()
          this.finishSavingUi()
          this.prefetchExportView()
        }
      } catch (e) {
        /* 查询失败不打扰用户 */
      } finally {
        this._checkingLastSave = false
      }
    },
    toggleFullscreen () {
      const el = this.$el
      if (!document.fullscreenElement) {
        const fn = el.requestFullscreen || el.webkitRequestFullscreen
        if (fn) fn.call(el)
        this.isFull = true
      } else {
        const fn = document.exitFullscreen || document.webkitExitFullscreen
        if (fn) fn.call(document)
        this.isFull = false
      }
    }
  }
}
</script>

<style scoped>
/*
  页面骨架：顶栏占位 + 下面 iframe 铺满剩余空间。

  历史教训（别再改回去）：
  - 早前误以为是「顶栏占高度导致 ONLYOFFICE 坐标偏移」，于是把顶栏做成
    position:fixed 悬浮在底部 —— 结果压在 Sheet 页签和状态栏上，挡视线。
  - 真正的原因是跨屏 DPR 变化（见 aps-oo.js 的 recreateEditor），已经修好。
  - 所以顶栏可以正常占位了：ONLYOFFICE 容器高度 = 视口高 - 顶栏高，
    它自己会按实际容器算，不需要任何整数取整。
*/
.apm {
  position: fixed;
  inset: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
}

/* 顶栏：正常占位（flex 子项），不覆盖 Excel 任何区域 */
.apm-bar {
  flex: 0 0 auto;
  position: relative;
  z-index: 100;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 10px;
  height: 40px;
  background: #f5f7fa;
  border-bottom: 1px solid #dcdfe6;
  white-space: nowrap;
  overflow: hidden;
}
.apm-bar .apm-spacer { flex: 1 1 auto; }
.apm-save-quiet {
  font-size: 12px;
  color: #909399;
  flex: 0 0 auto;
}
.apm-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 240px;
  flex: 0 1 auto;
}

/* stage 占据顶栏之外的剩余空间 */
.apm-stage {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;      /* flex 子项默认 min-height:auto 会撑破容器，必须清零 */
  overflow: hidden;
  background: #fff;
}

/* iframe 铺满 stage，尺寸完全交给 CSS，不做像素计算 */
.apm-frame {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
}
.apm-mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #909399;
  font-size: 14px;
}
.apm-error {
  color: #f56c6c;
}
/* 耗时操作遮罩：盖住 iframe 并拦截点击，明确显示当前进度 */
.apm-busy {
  position: absolute;
  inset: 0;
  z-index: 200;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: blur(1px);
  color: #303133;
  font-size: 14px;
  cursor: wait;
}
.apm-busy p {
  margin: 0;
}
.apm-busy-hint {
  color: #909399;
  font-size: 12px;
}
/* 纯 CSS 转圈：不依赖任何图标库，避免部署环境缺包导致白屏 */
.apm-spinner {
  width: 26px;
  height: 26px;
  border: 3px solid #dcdfe6;
  border-top-color: #409eff;
  border-radius: 50%;
  animation: apm-spin 0.8s linear infinite;
}
@keyframes apm-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>