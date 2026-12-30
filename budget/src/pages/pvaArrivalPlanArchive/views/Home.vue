<template>
  <div class="apa">
    <header class="apa-hero">
      <div class="apa-hero-text">
        <h1 class="apa-title">TOP7瓶颈明细汇总</h1>
        <p class="apa-sub">
          Excel 原样存档；在线查看/编辑与个人页相同（ONLYOFFICE，列/行分组与 Excel 一致）。
        </p>
      </div>
      <div class="apa-hero-actions">
        <span v-if="mc" class="apa-user">{{ mc }}</span>
        <el-button class="apa-fs-btn" @click="openFullscreen">
          {{ isFullscreen ? '退出全屏' : '全屏' }}
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="errorText"
      :title="errorText"
      type="error"
      show-icon
      class="apa-alert"
      @close="errorText = ''"
    />

    <main class="apa-main">
      <section v-if="canUpload" class="apa-toolbar">
        <el-upload
          v-if="!feishuInApp"
          :show-file-list="false"
          :before-upload="beforeUpload"
          accept=".xlsx,.xlsm"
          :disabled="uploading"
        >
          <el-button type="primary" size="default" :loading="uploading">
            {{ uploading ? `上传中 ${uploadPercent}%` : '上传 Excel 存档' }}
          </el-button>
        </el-upload>
        <el-tooltip
          v-else
          placement="bottom"
          :show-after="200"
          content="公司加密 Excel 在飞书内置浏览器无法解密。点这里用系统浏览器打开本页后再上传"
        >
          <el-button
            type="primary"
            size="default"
            :loading="openingBrowser"
            class="apa-feishu-upload-btn"
            @click="openUploadInSystemBrowser"
          >
            上传 Excel 存档（用浏览器打开）
          </el-button>
        </el-tooltip>
        <span class="apa-hint">仅支持 .xlsx / .xlsm</span>
      </section>

      <section class="apa-card">
        <div class="apa-card-head">
          <span class="apa-card-title">存档列表</span>
          <span class="apa-card-head-right">
            <el-button
              v-if="archives.some(a => a.canManage)"
              size="small"
              type="warning"
              plain
              :loading="kitRateBusy"
              @click="generateKitRate"
            >
              生成齐套率
            </el-button>
            <span v-if="archives.length" class="apa-card-meta">共 {{ archives.length }} 份</span>
          </span>
        </div>
        <el-table
          :data="archives"
          v-loading="loading"
          class="apa-table"
          stripe
          empty-text="还没有存档"
          row-key="id"
          @expand-change="onExpandChange"
        >
          <el-table-column type="expand">
            <template #default="{ row }">
              <div class="apa-expand">
                <div class="apa-expand-head">
                  <span>提交记录</span>
                  <span class="apa-expand-meta">展开后可看到哪一行、哪一格、谁改的</span>
                </div>
                <div v-if="!row.canManage" class="apa-expand-empty">只有上传人或管理员可以查看提交记录</div>
                <div v-else-if="submitLogLoading[row.id]" class="apa-expand-empty">正在读取提交记录…</div>
                <div v-else-if="!(submitLogs[row.id] && submitLogs[row.id].length)" class="apa-expand-empty">还没有提交记录</div>
                <el-collapse v-else>
                  <el-collapse-item
                    v-for="item in submitLogs[row.id]"
                    :key="item.id"
                    :name="item.id"
                  >
                    <template #title>
                      <span class="apa-log-title">
                        {{ item.atText || '时间未知' }}
                        · {{ item.actor || '未记录操作人' }}
                        · {{ sourceLabel(item) }}
                        · {{ item.changeCount || (item.changes && item.changes.length) || 0 }} 格
                      </span>
                    </template>
                    <el-table :data="item.changes || []" size="small" max-height="320" empty-text="这次没有格子变化">
                      <el-table-column prop="sheet" label="Sheet" min-width="120" show-overflow-tooltip />
                      <el-table-column prop="rowNo" label="行" width="64" />
                      <el-table-column prop="cell" label="单元格" width="80" />
                      <el-table-column prop="header" label="列名" min-width="110" show-overflow-tooltip />
                      <el-table-column prop="partNo" label="料号" min-width="110" show-overflow-tooltip />
                      <el-table-column prop="owner" label="采购" width="80" show-overflow-tooltip />
                      <el-table-column prop="oldValue" label="原值" min-width="120" show-overflow-tooltip />
                      <el-table-column prop="newValue" label="新值" min-width="120" show-overflow-tooltip />
                    </el-table>
                    <div v-if="item.truncated" class="apa-expand-meta">改动较多，这里只列出前一部分。</div>
                  </el-collapse-item>
                </el-collapse>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="fileName" label="文件名" min-width="220" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="apa-file-name">{{ row.fileName }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="uploadedAt" label="上传时间" width="168" />
          <el-table-column prop="uploadedBy" label="上传人" width="100" show-overflow-tooltip />
          <el-table-column prop="sizeText" label="大小" width="88" align="right" />
          <el-table-column label="操作" width="280" align="center">
            <template #default="{ row }">
              <div class="apa-ops">
                <el-button link type="primary" @click="openOnlineEditor(row, 'edit')">在线编辑</el-button>
                <span class="apa-ops-sep" />
                <el-button link type="primary" @click="openSheet(row)">查看</el-button>
                <span class="apa-ops-sep" />
                <el-button link type="primary" @click="download(row)">下载</el-button>
                <template v-if="row.canManage">
                  <span class="apa-ops-sep" />
                  <el-button link type="danger" @click="remove(row)">删除</el-button>
                </template>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </main>

    <!-- Teleport 到 body：脱离管理中心滚动/transform 父级，fixed 才贴浏览器视口 -->
    <Teleport to="body">
    <div v-if="sheetDialog" ref="editorLayer" class="apa-editor-layer">
      <div class="apa-editor-bar">
        <span class="apa-editor-title">{{ sheetDialogTitle }}</span>
        <span v-if="ooSaving" class="apa-editor-save-hint">{{ ooSaveHint }}</span>
        <span class="apa-editor-spacer" />
        <el-button
          v-if="sheetEditorMode === 'edit'"
          size="small"
          type="success"
          :loading="ooSaving"
          :disabled="ooSaving || !sheetFrameSrc"
          @click="submitEditorSave"
        >
          保存
        </el-button>
        <el-button size="small" @click="toggleEditorFullscreen">
          {{ editorLayerFullscreen ? '退出全屏' : '全屏' }}
        </el-button>
        <el-button size="small" type="primary" plain @click="closeSheetEditor">关闭</el-button>
      </div>
      <main class="apa-editor-stage">
        <iframe
          v-if="sheetFrameSrc"
          :key="sheetFrameSrc"
          :src="sheetFrameSrc"
          class="apa-editor-frame"
          frameborder="0"
          allow="clipboard-read; clipboard-write"
          @load="relayoutSheetFrame"
        />
        <div v-else class="apa-editor-loading">
          <span class="apa-sheet-spin" />
          <span>{{ editorSyncHint || '正在同步总表，完成后显示…' }}</span>
        </div>
      </main>
    </div>
    </Teleport>
  </div>
</template>

<script>
import {
  deleteArchive,
  downloadBlob,
  fetchArchiveFile,
  getScope,
  listArchives,
  onlyOfficeFrameUrl,
  getLastSave,
  forceSaveOnlyOffice,
  getArchiveRevision,
  getSubmitLogs,
  getMyViewReady,
  getWarmupStatus,
  generateKitRate,
  readError,
  uploadArchive
} from '../api/arrivalPlanArchive'
import { relayoutOnlyOfficeIframe } from '../../pvaShared/onlyOfficeRelayout'
import { createArrivalPlanOoSavePoll } from '../../pvaShared/arrivalPlanOoSavePoll'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../../utils/feishuInAppBrowser'
import { ElMessage } from 'element-plus'

export default {
  name: 'ArrivalPlanArchiveHome',
  data () {
    return {
      feishuInApp: isFeishuInAppBrowser(),
      openingBrowser: false,
      loading: false,
      uploading: false,
      uploadPercent: 0,
      errorText: '',
      mc: '',
      canUpload: false,
      archives: [],
      isFullscreen: false,
      sheetDialog: false,
      sheetDialogTitle: '',
      sheetFrameSrc: '',
      sheetEditorMode: 'view',
      currentRow: null,
      editorLayerFullscreen: false,
      _ooRelayoutState: { lastDpr: undefined },
      ooSaveHint: '',
      ooSaving: false,
      submitLogs: {},
      submitLogLoading: {},
      editorRevision: 0,
      editorSyncHint: '',
      kitRateBusy: false
    }
  },
  created () {
    this._ooSavePoll = createArrivalPlanOoSavePoll({
      getArchiveId: () => (this.currentRow && this.currentRow.id) || null,
      getLastSave,
      onSavingChange: (saving, hint) => {
        this.ooSaving = saving
        this.ooSaveHint = hint || ''
      },
    })
    document.title = 'TOP7瓶颈明细汇总'
    this.reload()
    this._revisionWatch = setInterval(() => { this.checkEditorRevision() }, 1500)
    // ⚠️ 不再自动轮询保存结果（startWatch 已停用）。
    // 之前它会定时拉 /last-save，把历史记录当新结果弹出来，
    // 用户缩放一下页面就会看到「保存」相关提示。
    // 现在只有点保存 / Ctrl+S 之后才轮询（submitEditorSave 里驱动）。
    document.addEventListener('fullscreenchange', this.onFullscreenChange)
    this._onFsChange = () => this.syncEditorLayerFullscreen()
    document.addEventListener('fullscreenchange', this._onFsChange)
    this._onEditorMsg = (e) => {
      if (e.origin !== window.location.origin) return
      const d = e.data
      if (!d || typeof d !== 'object') return
      if (d.type === 'pva-editor-ready') {
        this.relayoutSheetFrame()
      } else if (d.type === 'pva-editor-timeout') {
        // 编辑器 25 秒没回报 ready：只是布局提示，别卡住用户
        this.relayoutSheetFrame()
        this.$message?.warning?.('表格加载较慢，已尝试显示。若空白请点「刷新」重试。')
      } else if (
        this.sheetDialog
        && this.sheetEditorMode === 'edit'
        && (d.type === 'pva-save-start' || d.type === 'pva-save-check')
      ) {
        this._ooSavePoll.onSaveSignal()
      } else if (d.type === 'pva-user-save') {
        // 用户在表格里按了 Ctrl+S / 点保存：后端要靠 /forcesave 才知道
        // 「这次是真保存」，否则会被防呆闸门拦掉。
        this.markUserSave()
      }
    }
    window.addEventListener('message', this._onEditorMsg)
    this._onWinResize = () => {
      if (!this.sheetDialog) return
      clearTimeout(this._sheetRelayoutTimer)
      this._sheetRelayoutTimer = setTimeout(() => this.relayoutSheetFrame(), 180)
    }
    window.addEventListener('resize', this._onWinResize)
  },
  beforeUnmount () {
    document.removeEventListener('fullscreenchange', this.onFullscreenChange)
    if (this._onFsChange) {
      document.removeEventListener('fullscreenchange', this._onFsChange)
    }
    window.removeEventListener('message', this._onEditorMsg)
    if (this._onWinResize) {
      window.removeEventListener('resize', this._onWinResize)
    }
    if (this._ooSavePoll) {
      this._ooSavePoll.dispose()
    }
    if (this._revisionWatch) {
      clearInterval(this._revisionWatch)
      this._revisionWatch = null
    }
    this.closeSheetEditor()
  },
  methods: {
    onFullscreenChange () {
      this.isFullscreen = !!document.fullscreenElement
    },
    /**
     * 在线编辑 / 查看：与个人页相同 ONLYOFFICE（aps-oo），弹窗内嵌 iframe，
     * 行/列折叠与 Excel 一致；坐标校正见 onlyOfficeRelayout.js。
     *
     * @param {'edit'|'view'} mode
     */
    openOnlineEditor (a, mode) {
      if (!a) {
        this.$message?.warning?.('还没有存档')
        return
      }
      const m = mode === 'view' ? 'view' : 'edit'
      this.currentRow = a
      this.sheetDialogTitle = (m === 'edit' ? '在线编辑 · ' : '查看 · ') + (a.fileName || '到料计划')
      this.sheetEditorMode = m
      this.sheetFrameSrc = ''
      this.sheetDialog = true
      this.editorRevision = 0
      this.editorSyncHint = '正在同步总表，完成后显示…'
      this.sheetFrameSrc = ''
      this.waitThenShowEditor(a.id, m)
    },
    async waitViewsReady (id) {
      const deadline = Date.now() + 90000
      while (Date.now() < deadline) {
        try {
          const rev = await getArchiveRevision(id)
          const d = rev.data?.data || {}
          if (d.viewsReady) {
            this.editorRevision = Number(d.mtime || 0)
            return true
          }
        } catch (e) { /* 下一轮 */ }
        try {
          const st = await getMyViewReady(id, false)
          if (st.data?.data?.ready) return true
        } catch (e) { /* 下一轮 */ }
        this.editorSyncHint = '总表正在同步，完成后显示…'
        await new Promise((resolve) => setTimeout(resolve, 800))
      }
      return false
    },
    async waitThenShowEditor (id, mode) {
      this._editorSyncing = true
      const ready = await this.waitViewsReady(id)
      if (!this.sheetDialog || !this.currentRow || this.currentRow.id !== id) {
        this._editorSyncing = false
        return
      }
      if (!ready) {
        this.editorSyncHint = '总表还在同步，请稍后再打开'
        this._editorSyncing = false
        return
      }
      this.editorSyncHint = ''
      this.sheetFrameSrc = onlyOfficeFrameUrl(id, mode, Date.now())
      setTimeout(() => this.relayoutSheetFrame(), 400)
      this._editorSyncing = false
    },
    async captureEditorRevision (id) {
      if (!id) return
      try {
        const res = await getArchiveRevision(id)
        this.editorRevision = Number(res.data?.data?.mtime || 0)
      } catch (e) { /* 忽略 */ }
    },
    async checkEditorRevision () {
      if (!this.sheetDialog || !this.currentRow || this.ooSaving || this._editorSyncing) return
      const id = this.currentRow.id
      this._editorSyncing = true
      try {
        const res = await getArchiveRevision(id)
        const data = res.data?.data || {}
        const mtime = Number(data.mtime || 0)
        const mcMerged = Number(data.mcMerged || 0)
        const ver = Math.max(mtime, mcMerged)
        const viewsReady = !!data.viewsReady
        if (!ver) return
        if (!this.editorRevision) {
          this.editorRevision = ver
        }
        if (ver === this.editorRevision && viewsReady && this.sheetFrameSrc) return
        this.sheetFrameSrc = ''
        this.editorSyncHint = '总表正在同步，完成后显示…'
        const ready = await this.waitViewsReady(id)
        if (!this.sheetDialog || !this.currentRow || this.currentRow.id !== id) return
        if (!ready) {
          this.editorSyncHint = '总表还在同步，请稍后再打开'
          this._editorSyncing = false
          return
        }
        this.editorSyncHint = ''
        this.editorRevision = ver
        this.sheetFrameSrc = onlyOfficeFrameUrl(id, this.sheetEditorMode, Date.now())
        setTimeout(() => this.relayoutSheetFrame(), 400)
        if (this.currentRow.canManage) {
          this.loadSubmitLogs(id, true)
        }
      } catch (e) { /* 忽略 */ }
      finally {
        this._editorSyncing = false
      }
    },
    sourceLabel (item) {
      const src = String(item && item.source || '')
      if (src === 'import') return '线下导入'
      if (src === 'restore') return '回退版本'
      if (src === 'history') return '历史保存'
      if (src === 'kitRate') return '生成齐套率'
      if (src === 'mc') return 'MC填写'
      if (item && item.type === 'all') return '汇总页保存'
      return '在线保存'
    },
    async onExpandChange (row, expandedRows) {
      const opened = (expandedRows || []).some((r) => r && row && r.id === row.id)
      if (!opened || !row || !row.canManage) return
      await this.loadSubmitLogs(row.id, false)
    },
    async loadSubmitLogs (id, force) {
      if (!id) return
      if (!force && this.submitLogs[id]) return
      this.submitLogLoading = { ...this.submitLogLoading, [id]: true }
      try {
        const res = await getSubmitLogs(id)
        this.submitLogs = { ...this.submitLogs, [id]: res.data?.data || [] }
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.submitLogLoading = { ...this.submitLogLoading, [id]: false }
      }
    },
    async generateKitRate () {
      const row = this.archives.find((a) => a.canManage)
      if (!row) return
      if (this.kitRateBusy) return
      this.kitRateBusy = true
      try {
        const res = await generateKitRate(row.id)
        this.$message?.success?.(res.data?.message || '齐套率已生成')
        await this.reload()
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.kitRateBusy = false
      }
    },
    closeSheetEditor () {
      if (this._ooSavePoll) {
        this._ooSavePoll.dispose()
      }
      this.ooSaving = false
      this.ooSaveHint = ''
      clearTimeout(this._sheetRelayoutTimer)
      if (this.editorLayerFullscreen) {
        try {
          const el = this.$refs.editorLayer
          const fs = document.fullscreenElement
          if (el && fs === el) {
            (document.exitFullscreen || document.webkitExitFullscreen)?.call(document)
          }
        } catch (e) { /* 忽略 */ }
      }
      this.sheetDialog = false
      this.sheetFrameSrc = ''
      this.currentRow = null
      this.editorLayerFullscreen = false
    },
    syncEditorLayerFullscreen () {
      const el = this.$refs.editorLayer
      this.editorLayerFullscreen = !!(el && document.fullscreenElement === el)
      if (this.sheetDialog) {
        this.$nextTick(() => this.relayoutSheetFrame())
      }
    },
    toggleEditorFullscreen () {
      const el = this.$refs.editorLayer
      if (!el) return
      if (!document.fullscreenElement || document.fullscreenElement !== el) {
        const req = el.requestFullscreen || el.webkitRequestFullscreen
        if (!req) {
          this.$message?.warning?.('当前浏览器不支持全屏，请按 F11')
          return
        }
        req.call(el).catch(() => {
          this.$message?.warning?.('浏览器拒绝全屏，请按 F11')
        })
      } else {
        (document.exitFullscreen || document.webkitExitFullscreen)?.call(document)
      }
    },
    openFullscreen () {
      const el = document.documentElement
      if (!document.fullscreenElement) {
        const req = el.requestFullscreen || el.webkitRequestFullscreen || el.msRequestFullscreen
        if (req) {
          req.call(el).catch(() => {
            this.$message?.warning?.('浏览器拒绝全屏，请按 F11 手动全屏')
          })
        } else {
          this.$message?.warning?.('当前浏览器不支持全屏，请按 F11')
        }
      } else {
        const exit = document.exitFullscreen || document.webkitExitFullscreen
          || document.msExitFullscreen
        if (exit) exit.call(document)
      }
    },
    async reload () {
      this.loading = true
      this.errorText = ''
      try {
        const [sres, lres] = await Promise.all([getScope(), listArchives()])
        const s = sres.data?.data || {}
        this.mc = s.mc || ''
        this.canUpload = !!s.canUpload
        this.archives = lres.data?.data || []
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.loading = false
      }
    },
    async openUploadInSystemBrowser () {
      this.openingBrowser = true
      try {
        const mode = await feishuRedirectUploadToSystemBrowser()
        if (mode === 'opened') {
          ElMessage.success('已尝试用系统浏览器打开，请在浏览器里点「上传 Excel 存档」')
          return
        }
        if (mode === 'copied') {
          ElMessage.warning('无法直接外开，本页链接已复制，请粘贴到 Chrome / Edge 打开后再上传')
          return
        }
        ElMessage.error(FEISHU_UPLOAD_BLOCK_TIP)
      } finally {
        this.openingBrowser = false
      }
    },
    async beforeUpload (file) {
      this.uploading = true
      this.uploadPercent = 0
      this.errorText = ''
      try {
        const res = await uploadArchive(file, (p) => { this.uploadPercent = p })
        const item = res.data?.data || {}
        const sheets = (item.sheetNames && item.sheetNames.length) || 0
        if (item.id) {
          // 上传本身已完成；采购视图预热放后台，不再让按钮一直转圈。
          this.$message?.info?.('已上传，采购视图正在后台生成，可先继续操作')
          this.waitUploadSynced(item.id).then((ok) => {
            if (ok) this.$message?.success?.('采购视图已生成完成')
          }).catch(() => {})
        }
        this.$message?.success?.(`已存档：${item.fileName || file.name}（${sheets} 个 Sheet）`)
        await this.reload()
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.uploading = false
        this.uploadPercent = 0
      }
      return false
    },
    async waitUploadSynced (id) {
      const deadline = Date.now() + 180000
      while (Date.now() < deadline) {
        try {
          const st = await getWarmupStatus(id)
          const d = st.data?.data || {}
          const total = Number(d.total || 0)
          const finished = Number(d.finished || 0)
          if (d.allReady && total > 0 && finished >= total) return true
        } catch (e) { /* 下一轮 */ }
        await new Promise((resolve) => setTimeout(resolve, 1000))
      }
      return false
    },
    openSheet (row) {
      this.openOnlineEditor(row, 'view')
    },
    /**
     * 用户在表格里按 Ctrl+S / 点保存时（iframe 发来 pva-user-save）。
     *
     * <p>后端有防呆闸门：callback 只有在收到过 {@code /forcesave} 请求后才写总表。
     * 编辑器内部保存不会自动走这个接口，所以这里补一次。</p>
     */
    async markUserSave () {
      if (!this.currentRow) return
      try {
        const host = this.$refs.editorLayer
        const f = host && host.querySelector('.apa-editor-frame')
        let docKey = ''
        try {
          const win = f && f.contentWindow
          if (win && typeof win.pvaDocumentKey === 'function') {
            docKey = win.pvaDocumentKey()
          }
        } catch (e) { /* 忽略 */ }
        await forceSaveOnlyOffice(this.currentRow.id, { documentKey: docKey })
      } catch (e) { /* 失败不打扰：编辑器自身的 forcesave 仍会回传 */ }
    },
    async submitEditorSave () {
      if (this.ooSaving || !this.currentRow || !this.sheetFrameSrc) return
      const host = this.$refs.editorLayer
      const f = host && host.querySelector('.apa-editor-frame')
      let win = null
      if (f) {
        try {
          win = f.contentWindow
          f.focus()
          if (win && typeof win.focus === 'function') win.focus()
        } catch (e) { /* 忽略 */ }
      }
      this._ooSavePoll.onSaveSignal()
      let docKey = ''
      try {
        if (win && typeof win.pvaDocumentKey === 'function') {
          docKey = win.pvaDocumentKey()
        }
        if (win && typeof win.pvaForceSave === 'function') {
          win.pvaForceSave()
        }
      } catch (e) { /* 忽略 */ }
      forceSaveOnlyOffice(this.currentRow.id, { documentKey: docKey }).catch(() => {})
    },
    relayoutSheetFrame () {
      const host = this.$refs.editorLayer || this.$el
      relayoutOnlyOfficeIframe(host, '.apa-editor-frame', this._ooRelayoutState)
    },
    async download (row) {
      if (!row || !row.id) return
      try {
        const res = await fetchArchiveFile(row.id, { download: true })
        const blob = res.data instanceof Blob ? res.data : new Blob([res.data])
        const cd = res.headers?.['content-disposition'] || ''
        let name = row.fileName || '到料计划.xlsx'
        const m = cd.match(/filename\*=UTF-8''([^;]+)/i)
        if (m) name = decodeURIComponent(m[1])
        downloadBlob(blob, name)
      } catch (e) {
        this.errorText = readError(e)
      }
    },
    async remove (row) {
      if (!row || !row.id) return
      try {
        await this.$confirm(
          `删除存档「${row.fileName}」？删除后所有采购都无法再查看。`,
          '确认删除',
          { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
        )
      } catch (e) {
        return
      }
      try {
        await deleteArchive(row.id)
        this.$message?.success?.('已删除')
        await this.reload()
      } catch (e) {
        this.errorText = readError(e)
      }
    }
  }
}
</script>

<style scoped>
.apa {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: #f5f6f8;
}

.apa-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 24px;
  background: #fff;
  border-bottom: 1px solid #e8eaed;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
}

.apa-title {
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 600;
  color: #1a1d24;
  letter-spacing: -0.02em;
}

.apa-sub {
  margin: 0;
  max-width: 520px;
  font-size: 13px;
  color: #6b7280;
  line-height: 1.55;
}

.apa-hero-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.apa-user {
  font-size: 13px;
  color: #4b5563;
  padding: 4px 10px;
  background: #f3f4f6;
  border-radius: 6px;
}

.apa-fs-btn {
  font-weight: 500;
}

.apa-alert {
  margin: 12px 24px 0;
}

.apa-main {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 24px 24px;
}

.apa-toolbar {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 16px;
  background: #fff;
  border-radius: 10px;
  border: 1px solid #e8eaed;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
}

.apa-hint {
  font-size: 12px;
  color: #9ca3af;
}

.apa-card {
  background: #fff;
  border-radius: 10px;
  border: 1px solid #e8eaed;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  overflow: hidden;
}

.apa-card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid #f0f1f3;
}

.apa-card-head-right {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.apa-card-title {
  font-size: 14px;
  font-weight: 600;
  color: #374151;
}

.apa-card-meta {
  font-size: 12px;
  color: #9ca3af;
}

.apa-table {
  width: 100%;
}

.apa-table :deep(.el-table__header th) {
  background: #fafbfc !important;
  color: #4b5563;
  font-weight: 600;
  font-size: 12px;
}

.apa-table :deep(.el-table__body td) {
  font-size: 13px;
}

.apa-file-name {
  color: #1f2937;
  font-weight: 500;
}

.apa-expand {
  padding: 8px 16px 16px 48px;
}

.apa-expand-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #374151;
}

.apa-expand-meta,
.apa-expand-empty {
  font-size: 12px;
  color: #9ca3af;
  font-weight: 400;
}

.apa-log-title {
  font-size: 13px;
  color: #374151;
}

.apa-ops {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 2px 0;
}

.apa-ops-sep {
  width: 1px;
  height: 12px;
  margin: 0 4px;
  background: #e5e7eb;
}

.apa-editor-layer {
  position: fixed;
  inset: 0;
  z-index: 4000;
  width: 100vw;
  height: 100vh;
  height: 100dvh;
  display: flex;
  flex-direction: column;
  background: #fff;
}

.apa-editor-bar {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 0 12px;
  background: #f5f7fa;
  border-bottom: 1px solid #dcdfe6;
  white-space: nowrap;
  overflow: hidden;
}

.apa-editor-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.apa-editor-save-hint {
  font-size: 12px;
  color: #e6a23c;
  flex-shrink: 0;
}

.apa-editor-spacer {
  flex: 1 1 auto;
}

.apa-editor-stage {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
  background: #fff;
}

.apa-editor-saving {
  position: absolute;
  inset: 0;
  z-index: 5;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  background: rgba(255, 255, 255, 0.92);
  font-size: 14px;
  color: #374151;
  pointer-events: all;
}

.apa-editor-frame {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
}

.apa-editor-loading {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #6b7280;
  font-size: 13px;
}

.apa-sheet-spin {
  width: 28px;
  height: 28px;
  border: 3px solid #e5e7eb;
  border-top-color: #409eff;
  border-radius: 50%;
  animation: apa-spin 0.85s linear infinite;
}

@keyframes apa-spin {
  to { transform: rotate(360deg); }
}

.apa-frame {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  border: 0;
  background: #fff;
}
</style>