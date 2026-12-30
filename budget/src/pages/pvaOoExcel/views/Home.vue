<template>
  <div class="ooe">
    <header class="ooe-hero">
      <div class="ooe-hero-text">
        <h1 class="ooe-title">Excel 在线编辑</h1>
        <p class="ooe-sub">
          上传 Excel 原样存档，用 ONLYOFFICE 打开整本工作簿。列、行分组与 Excel 一致。
        </p>
      </div>
      <div class="ooe-hero-actions">
        <span v-if="mc" class="ooe-user">{{ mc }}</span>
        <el-button class="ooe-fs-btn" @click="openFullscreen">
          {{ isFullscreen ? '退出全屏' : '全屏' }}
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="errorText"
      :title="errorText"
      type="error"
      show-icon
      class="ooe-alert"
      @close="errorText = ''"
    />
    <el-alert
      v-else-if="scopeReady && !onlyoffice"
      title="ONLYOFFICE 未启用，上传和下载仍可用，在线编辑暂时打不开。"
      type="warning"
      show-icon
      class="ooe-alert"
    />

    <main class="ooe-main">
      <section v-if="canUpload" class="ooe-toolbar">
        <FeishuUploadGate label="上传 Excel">
          <el-upload
            :show-file-list="false"
            :before-upload="beforeUpload"
            accept=".xlsx,.xlsm"
            :disabled="uploading"
          >
            <el-button type="primary" size="default" :loading="uploading">
              {{ uploading ? `上传中 ${uploadPercent}%` : '上传 Excel' }}
            </el-button>
          </el-upload>
        </FeishuUploadGate>
        <span class="ooe-hint">仅支持 .xlsx / .xlsm。保存会经文档服务器写回本机，请先保持 19080 隧道开着。</span>
      </section>

      <section class="ooe-card">
        <div class="ooe-card-head">
          <span class="ooe-card-title">文件列表</span>
          <span v-if="files.length" class="ooe-card-meta">共 {{ files.length }} 份</span>
        </div>
        <el-table
          :data="files"
          v-loading="loading"
          class="ooe-table"
          stripe
          empty-text="还没有文件，先上传一份 Excel"
        >
          <el-table-column prop="fileName" label="文件名" min-width="220" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="ooe-file-name">{{ row.fileName }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="uploadedAt" label="上传时间" width="168" />
          <el-table-column prop="uploadedBy" label="上传人" width="100" show-overflow-tooltip />
          <el-table-column prop="sizeText" label="大小" width="88" align="right" />
          <el-table-column label="操作" width="280" align="center">
            <template #default="{ row }">
              <div class="ooe-ops">
                <el-button link type="primary" :disabled="!onlyoffice" @click="openOnlineEditor(row, 'edit')">在线编辑</el-button>
                <span class="ooe-ops-sep" />
                <el-button link type="primary" :disabled="!onlyoffice" @click="openOnlineEditor(row, 'view')">查看</el-button>
                <span class="ooe-ops-sep" />
                <el-button link type="primary" @click="download(row)">下载</el-button>
                <span class="ooe-ops-sep" />
                <el-button link type="danger" @click="remove(row)">删除</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </main>

    <Teleport to="body">
      <div v-if="sheetDialog" ref="editorLayer" class="ooe-editor-layer">
        <div class="ooe-editor-bar">
          <span class="ooe-editor-title">{{ sheetDialogTitle }}</span>
          <span v-if="ooSaving" class="ooe-editor-save-hint">{{ ooSaveHint }}</span>
          <span class="ooe-editor-spacer" />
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
        <main class="ooe-editor-stage">
          <iframe
            v-if="sheetFrameSrc"
            :key="sheetFrameSrc"
            :src="sheetFrameSrc"
            class="ooe-editor-frame"
            frameborder="0"
            allow="clipboard-read; clipboard-write"
            @load="relayoutSheetFrame"
          />
          <div v-else class="ooe-editor-loading">
            <span class="ooe-sheet-spin" />
            <span>正在打开表格…</span>
          </div>
        </main>
      </div>
    </Teleport>
  </div>
</template>

<script>
import {
  deleteFile,
  downloadBlob,
  fetchFile,
  forceSave,
  getLastSave,
  getScope,
  listFiles,
  onlyOfficeFrameUrl,
  readError,
  uploadFile
} from '../api/ooExcel'
import { relayoutOnlyOfficeIframe } from '../../pvaShared/onlyOfficeRelayout'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'OoExcelHome',
  components: { FeishuUploadGate },
  data () {
    return {
      loading: false,
      uploading: false,
      uploadPercent: 0,
      errorText: '',
      mc: '',
      canUpload: false,
      onlyoffice: false,
      scopeReady: false,
      files: [],
      isFullscreen: false,
      sheetDialog: false,
      sheetDialogTitle: '',
      sheetFrameSrc: '',
      sheetEditorMode: 'view',
      currentRow: null,
      editorLayerFullscreen: false,
      _ooRelayoutState: { lastDpr: undefined },
      ooSaveHint: '',
      ooSaving: false
    }
  },
  created () {
    document.title = 'Excel 在线编辑'
    this.reload()
    document.addEventListener('fullscreenchange', this.onFullscreenChange)
    this._onEditorMsg = (e) => {
      if (e.origin !== window.location.origin) return
      const d = e.data
      if (!d || typeof d !== 'object') return
      if (d.type === 'pva-editor-ready' || d.type === 'pva-editor-timeout') {
        this.relayoutSheetFrame()
      } else if (d.type === 'pva-user-save' && this.sheetDialog && this.sheetEditorMode === 'edit') {
        this.submitEditorSave()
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
    window.removeEventListener('message', this._onEditorMsg)
    if (this._onWinResize) window.removeEventListener('resize', this._onWinResize)
    clearTimeout(this._savePollTimer)
    this.closeSheetEditor()
  },
  methods: {
    onFullscreenChange () {
      this.isFullscreen = !!document.fullscreenElement
      const el = this.$refs.editorLayer
      this.editorLayerFullscreen = !!(el && document.fullscreenElement === el)
    },
    openOnlineEditor (row, mode) {
      if (!row) return
      if (!this.onlyoffice) {
        this.$message?.warning?.('ONLYOFFICE 未启用')
        return
      }
      const m = mode === 'view' ? 'view' : 'edit'
      this.currentRow = row
      this.sheetDialogTitle = (m === 'edit' ? '在线编辑 · ' : '查看 · ') + (row.fileName || 'Excel')
      this.sheetEditorMode = m
      this.sheetFrameSrc = ''
      this.ooSaving = false
      this.ooSaveHint = ''
      this.sheetDialog = true
      this.$nextTick(() => {
        this.sheetFrameSrc = onlyOfficeFrameUrl(row.id, m)
        setTimeout(() => this.relayoutSheetFrame(), 400)
      })
    },
    closeSheetEditor () {
      clearTimeout(this._savePollTimer)
      this.ooSaving = false
      this.ooSaveHint = ''
      if (this.editorLayerFullscreen) {
        try {
          const el = this.$refs.editorLayer
          if (el && document.fullscreenElement === el) {
            (document.exitFullscreen || document.webkitExitFullscreen)?.call(document)
          }
        } catch (e) { /* 忽略 */ }
      }
      this.sheetDialog = false
      this.sheetFrameSrc = ''
      this.currentRow = null
      this.editorLayerFullscreen = false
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
        }
      } else {
        const exit = document.exitFullscreen || document.webkitExitFullscreen || document.msExitFullscreen
        if (exit) exit.call(document)
      }
    },
    async reload () {
      this.loading = true
      this.errorText = ''
      try {
        const [sres, lres] = await Promise.all([getScope(), listFiles()])
        const s = sres.data?.data || {}
        this.mc = s.mc || ''
        this.canUpload = !!s.canUpload
        this.onlyoffice = !!s.onlyoffice
        this.scopeReady = true
        this.files = lres.data?.data || []
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.loading = false
      }
    },
    async beforeUpload (file) {
      const name = String(file?.name || '')
      if (!/\.xlsx$|\.xlsm$/i.test(name)) {
        this.errorText = '只支持 .xlsx / .xlsm'
        return false
      }
      this.uploading = true
      this.uploadPercent = 0
      this.errorText = ''
      try {
        const res = await uploadFile(file, (p) => { this.uploadPercent = p })
        const item = res.data?.data || {}
        const sheets = item.sheetCount ? `（${item.sheetCount} 个 Sheet）` : ''
        this.$message?.success?.(`已存档：${item.fileName || file.name}${sheets}`)
        await this.reload()
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.uploading = false
        this.uploadPercent = 0
      }
      return false
    },
    editorWindow () {
      const host = this.$refs.editorLayer
      const f = host && host.querySelector('.ooe-editor-frame')
      try {
        return f && f.contentWindow
      } catch (e) {
        return null
      }
    },
    async submitEditorSave () {
      if (this.ooSaving || !this.currentRow || !this.sheetFrameSrc) return
      if (this._saveLock) return
      this._saveLock = true
      const started = Date.now()
      this.ooSaving = true
      this.ooSaveHint = '正在保存…'
      let docKey = ''
      try {
        const win = this.editorWindow()
        if (win && typeof win.pvaForceSave === 'function') win.pvaForceSave()
        if (win && typeof win.pvaDocumentKey === 'function') {
          docKey = win.pvaDocumentKey() || ''
        }
      } catch (e) { /* 忽略 */ }
      try {
        await forceSave(this.currentRow.id, { documentKey: docKey })
        this.pollSave(started, 0)
      } catch (e) {
        this.ooSaving = false
        this.ooSaveHint = ''
        this._saveLock = false
        this.$message?.error?.(readError(e))
      }
    },
    async pollSave (started, n) {
      if (!this.sheetDialog || !this.currentRow) {
        this._saveLock = false
        return
      }
      try {
        const res = await getLastSave(this.currentRow.id)
        const row = res.data?.data
        const at = row && Number(row.at)
        if (row && at >= started - 2000) {
          if (row.status === 'saved') {
            this.ooSaving = false
            this.ooSaveHint = ''
            this._saveLock = false
            this.$message?.success?.('已保存')
            return
          }
          if (row.status === 'error') {
            this.ooSaving = false
            this.ooSaveHint = ''
            this._saveLock = false
            this.$message?.error?.(row.message || '保存失败')
            return
          }
        }
      } catch (e) { /* 下一轮再问 */ }
      if (n >= 40) {
        this.ooSaving = false
        this.ooSaveHint = ''
        this._saveLock = false
        this.$message?.error?.('文档服务器没有回写。请确认 19080 隧道开着，本机 8082 也在运行。')
        return
      }
      this._savePollTimer = setTimeout(() => this.pollSave(started, n + 1), 1000)
    },
    relayoutSheetFrame () {
      const host = this.$refs.editorLayer || this.$el
      relayoutOnlyOfficeIframe(host, '.ooe-editor-frame', this._ooRelayoutState)
    },
    async download (row) {
      if (!row || !row.id) return
      try {
        const res = await fetchFile(row.id)
        const blob = res.data instanceof Blob ? res.data : new Blob([res.data])
        downloadBlob(blob, row.fileName || 'workbook.xlsx')
      } catch (e) {
        this.errorText = readError(e)
      }
    },
    async remove (row) {
      if (!row || !row.id) return
      try {
        await this.$confirm(`删除「${row.fileName}」？`, '确认删除', {
          type: 'warning',
          confirmButtonText: '删除',
          cancelButtonText: '取消'
        })
      } catch (e) {
        return
      }
      try {
        await deleteFile(row.id)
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
.ooe {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: #f5f6f8;
}
.ooe-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 24px;
  background: #fff;
  border-bottom: 1px solid #e8eaed;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
}
.ooe-title {
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 600;
  color: #1a1d24;
  letter-spacing: -0.02em;
}
.ooe-sub {
  margin: 0;
  max-width: 560px;
  font-size: 13px;
  color: #6b7280;
  line-height: 1.55;
}
.ooe-hero-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}
.ooe-user {
  font-size: 13px;
  color: #4b5563;
  padding: 4px 10px;
  background: #f3f4f6;
  border-radius: 6px;
}
.ooe-alert { margin: 12px 24px 0; }
.ooe-main {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 24px 24px;
}
.ooe-toolbar {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 16px;
  background: #fff;
  border-radius: 10px;
  border: 1px solid #e8eaed;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
}
.ooe-hint { font-size: 12px; color: #9ca3af; }
.ooe-card {
  background: #fff;
  border-radius: 10px;
  border: 1px solid #e8eaed;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  overflow: hidden;
}
.ooe-card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid #f0f1f3;
}
.ooe-card-title { font-size: 14px; font-weight: 600; color: #374151; }
.ooe-card-meta { font-size: 12px; color: #9ca3af; }
.ooe-table { width: 100%; }
.ooe-table :deep(.el-table__header th) {
  background: #fafbfc !important;
  color: #4b5563;
  font-weight: 600;
  font-size: 12px;
}
.ooe-table :deep(.el-table__body td) { font-size: 13px; }
.ooe-file-name { color: #1f2937; font-weight: 500; }
.ooe-ops {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
}
.ooe-ops-sep {
  width: 1px;
  height: 12px;
  margin: 0 4px;
  background: #e5e7eb;
}
.ooe-editor-layer {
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
.ooe-editor-bar {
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
.ooe-editor-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}
.ooe-editor-save-hint { font-size: 12px; color: #e6a23c; flex-shrink: 0; }
.ooe-editor-spacer { flex: 1 1 auto; }
.ooe-editor-stage {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
  background: #fff;
}
.ooe-editor-frame {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
}
.ooe-editor-loading {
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
.ooe-sheet-spin {
  width: 28px;
  height: 28px;
  border: 3px solid #e5e7eb;
  border-top-color: #409eff;
  border-radius: 50%;
  animation: ooe-spin 0.85s linear infinite;
}
@keyframes ooe-spin { to { transform: rotate(360deg); } }
</style>
