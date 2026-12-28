<template>
  <div class="apa">
    <header class="apa-hero">
      <div class="apa-hero-text">
        <h1 class="apa-title">数据清洗</h1>
        <p class="apa-sub">
          上传后把公式断链转成纯值（<b>PIC需求</b> 表除外，保留公式以便联动本簿「光学投产汇总」），样式 / 合并 / 列宽 / 图表全保留，清洗完直接下载。
          RD 物料总需求：第一次上传只做清洗；从第二次起与同账号上一份清洗档自动比对并生成「光学投产汇总变更」（只比两份「光学投产汇总」，不读变更表本身）。
          洗完会在后台自动同步「大替代组」与「BOM清单&amp;需求-DP」→ RD需求汇总库（规范第 1 行分配类型，不改你下载的清洗档）。文件保留 {{ retentionDays }} 天后自动清理。
        </p>
      </div>
      <div class="apa-hero-actions">
        <span v-if="mc" class="apa-user">{{ mc }}</span>
        <el-button v-if="viewAll" class="apa-fs-btn" :loading="purging" @click="purge">清理过期</el-button>
        <el-button class="apa-fs-btn" @click="reload" :loading="loading">刷新</el-button>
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

    <el-alert
      v-if="noPermission"
      title="没有「数据清洗」权限：请在 系统与权限 → 权限矩阵 里给该账号勾选「数据清洗」页面"
      type="warning"
      show-icon
      :closable="false"
      class="apa-alert"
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
            {{ uploading ? (uploadPercent > 0 && uploadPercent < 100 ? `上传中 ${uploadPercent}%` : '清洗中…') : '上传并清洗' }}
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
            上传并清洗（用浏览器打开）
          </el-button>
        </el-tooltip>
        <span class="apa-hint">
          仅支持 .xlsx / .xlsm；除「PIC需求」外公式会变成值，之后再改数字<b>不会</b>自动联动；「PIC需求」不洗公式、保持与本表光学投产汇总联动。
          大文件清洗会多核加速，仍可能要几分钟。
        </span>
        <span v-if="usedText" class="apa-hint apa-used">已占用 {{ usedText }}</span>
      </section>

      <section class="apa-card">
        <div class="apa-card-head">
          <span class="apa-card-title">清洗记录</span>
          <span v-if="archives.length" class="apa-card-meta">共 {{ archives.length }} 份</span>
        </div>
        <el-table
          :data="archives"
          v-loading="loading"
          class="apa-table"
          stripe
          empty-text="还没有清洗记录"
        >
          <el-table-column prop="fileName" label="文件名" min-width="240" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="apa-file-name">{{ row.fileName }}</span>
              <span v-if="!row.mine" class="apa-tag-other">他人</span>
            </template>
          </el-table-column>
          <el-table-column label="清洗结果" min-width="230">
            <template #default="{ row }">
              <span class="apa-stat">{{ statText(row.stats) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="uploadedAt" label="上传时间" width="168" />
          <el-table-column prop="uploadedBy" label="上传人" width="100" show-overflow-tooltip />
          <el-table-column prop="sizeText" label="大小" width="88" align="right" />
          <el-table-column label="剩余" width="86" align="center">
            <template #default="{ row }">
              <span :class="['apa-left', { warn: row.daysLeft <= 5 }]">
                {{ row.daysLeft == null ? '—' : `${row.daysLeft} 天` }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="230" align="center">
            <template #default="{ row }">
              <div class="apa-ops">
                <el-button link type="primary" @click="download(row)">下载</el-button>
                <span class="apa-ops-sep" />
                <el-button link type="primary" @click="showStats(row)">明细</el-button>
                <template v-if="row.canDelete">
                  <span class="apa-ops-sep" />
                  <el-button link type="danger" @click="remove(row)">删除</el-button>
                </template>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </main>

    <!-- 清洗明细：公式格 / 转值 / 置空（断链）/ 外链 -->
    <el-dialog v-model="statsDialog" title="清洗明细" width="580px" append-to-body>
      <div v-if="statsRow" class="apa-stats">
        <div class="apa-stats-head">{{ statsRow.fileName }}</div>
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="公式格总数">{{ n('formulaCells') }}</el-descriptions-item>
          <el-descriptions-item label="转成纯值">{{ n('convertedCells') }}</el-descriptions-item>
          <el-descriptions-item label="无缓存→空白">
            <span :class="{ 'apa-danger': n('blankedCells') > 0 }">{{ n('blankedCells') }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="外部链接清理">{{ n('externalLinkParts') }} 个部件</el-descriptions-item>
          <el-descriptions-item label="数组公式">{{ n('arrayFormulaCells') }}</el-descriptions-item>
          <el-descriptions-item label="共享公式">{{ n('sharedFormulaCells') }}</el-descriptions-item>
          <el-descriptions-item label="解压体积">{{ mbText('inBytes') }}</el-descriptions-item>
          <el-descriptions-item label="清洗耗时">{{ msText('elapsedMs') }}</el-descriptions-item>
        </el-descriptions>
        <div v-if="sheetStats.length" class="apa-stats-sheets">
          <div class="apa-stats-sub">按 Sheet 分布</div>
          <div v-for="s in sheetStats" :key="s.name" class="apa-stats-line">
            <span class="apa-stats-sheet">{{ s.name }}</span>
            <span>{{ s.count }} 个公式格</span>
          </div>
        </div>
        <div v-if="warnings.length" class="apa-stats-warn">
          <div v-for="(w, i) in warnings" :key="i">· {{ w }}</div>
        </div>
      </div>
      <template #footer>
        <el-button @click="statsDialog = false">关闭</el-button>
        <el-button v-if="statsRow" type="primary" @click="download(statsRow)">下载文件</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import {
  deleteArchive,
  downloadBlob,
  fetchCleanFile,
  getScope,
  listArchives,
  purgeExpired,
  readError,
  uploadAndClean
} from '../api/dataClean'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../../utils/feishuInAppBrowser'
import { ElMessage } from 'element-plus'

export default {
  name: 'DataCleanHome',
  data () {
    return {
      feishuInApp: isFeishuInAppBrowser(),
      openingBrowser: false,
      loading: false,
      uploading: false,
      uploadPercent: 0,
      purging: false,
      errorText: '',
      mc: '',
      canUpload: false,
      viewAll: false,
      noPermission: false,
      retentionDays: 30,
      usedText: '',
      archives: [],
      isFullscreen: false,
      statsDialog: false,
      statsRow: null
    }
  },
  computed: {
    sheetStats () {
      const map = this.statsRow?.stats?.formulaBySheet
      if (!map || typeof map !== 'object') return []
      return Object.keys(map)
        .map((name) => ({ name, count: map[name] }))
        .sort((a, b) => b.count - a.count)
    },
    warnings () {
      const list = this.statsRow?.stats?.warnings
      return Array.isArray(list) ? list : []
    }
  },
  created () {
    document.title = '数据清洗'
    this.reload()
    document.addEventListener('fullscreenchange', this.onFullscreenChange)
  },
  beforeUnmount () {
    document.removeEventListener('fullscreenchange', this.onFullscreenChange)
  },
  methods: {
    n (key) {
      const v = this.statsRow?.stats?.[key]
      return v == null ? 0 : v
    },
    mbText (key) {
      const v = this.statsRow?.stats?.[key]
      if (!v) return '—'
      return `${(v / 1024 / 1024).toFixed(1)} MB`
    },
    msText (key) {
      const v = this.statsRow?.stats?.[key]
      if (v == null) return '—'
      return v >= 1000 ? `${(v / 1000).toFixed(1)} 秒` : `${v} ms`
    },
    onFullscreenChange () {
      this.isFullscreen = !!document.fullscreenElement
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
    statText (stats) {
      if (!stats) return '—'
      const f = stats.formulaCells || 0
      const b = stats.blankedCells || 0
      if (!f) return '无公式（原样另存）'
      return b > 0 ? `${f} 格转值 · ${b} 格空` : `${f} 格全部转值`
    },
    async reload () {
      this.loading = true
      this.errorText = ''
      try {
        const [sres, lres] = await Promise.all([getScope(), listArchives()])
        const s = sres.data?.data || {}
        this.mc = s.mc || ''
        this.canUpload = !!s.canUpload
        this.viewAll = !!s.viewAll
        this.noPermission = !s.canUpload
        this.retentionDays = s.retentionDays || 30
        this.usedText = s.usedText || ''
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
          ElMessage.success('已尝试用系统浏览器打开，请在浏览器里点「上传并清洗」')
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
        const res = await uploadAndClean(file, (p) => { this.uploadPercent = p })
        const body = res.data || {}
        if (body.code !== 200 && body.code !== 0) {
          throw Object.assign(new Error(body.message || '清洗失败'), { response: res })
        }
        const stats = body.data?.stats || {}
        const demandDiff = body.data?.demandDiff
        const blanked = stats.blankedCells || 0
        const mainMsg = body.message || (blanked > 0
          ? `清洗完成，但有 ${blanked} 个格子断链变空白`
          : '清洗完成')
        if (blanked > 0) {
          this.$message?.warning?.(mainMsg)
        } else {
          this.$message?.success?.(mainMsg)
        }
        if (demandDiff && demandDiff.reason === 'no_previous' && !demandDiff.compared) {
          const info = demandDiff.message
            || '库内尚无上一份 RD 物料总需求清洗档，本次未比对；下次上传将与本次结果自动比对'
          this.$message?.info?.(info)
        }
        const srcName = String(file?.name || '')
        if (/RD\s*物料\s*总需求|RD\s*总需求/i.test(srcName)) {
          this.$message?.info?.('大替代组与 RD需求汇总正在后台同步，不影响本次下载')
        }
        await this.reload()
      } catch (e) {
        const msg = readError(e)
        this.errorText = msg
        this.$message?.error?.(msg)
      } finally {
        this.uploading = false
        this.uploadPercent = 0
      }
      // 阻止 el-upload 自己发请求，上传逻辑由上面接管
      return false
    },
    showStats (row) {
      this.statsRow = row
      this.statsDialog = true
    },
    async download (row) {
      if (!row || !row.id) return
      try {
        const res = await fetchCleanFile(row.id)
        const blob = res.data instanceof Blob ? res.data : new Blob([res.data])
        const cd = res.headers?.['content-disposition'] || ''
        let name = row.fileName || '数据清洗.xlsx'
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
          `删除清洗结果「${row.fileName}」？删除后无法恢复。`,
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
    },
    async purge () {
      this.purging = true
      try {
        const res = await purgeExpired()
        const removed = res.data?.data?.removed || 0
        if (removed > 0) {
          this.$message?.success?.(res.data?.message || `已清理 ${removed} 份`)
          await this.reload()
        } else {
          this.$message?.info?.(res.data?.message || '没有过期文件')
        }
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.purging = false
      }
    }
  }
}
</script>

<style scoped>
/* 与「TOP7瓶颈明细汇总」同一套视觉，切换页面不会有割裂感 */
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
  max-width: 640px;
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
  overflow: auto;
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

.apa-used {
  margin-left: auto;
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

.apa-tag-other {
  margin-left: 6px;
  padding: 0 6px;
  font-size: 11px;
  color: #9ca3af;
  background: #f3f4f6;
  border-radius: 4px;
}

.apa-stat {
  font-size: 12px;
  color: #4b5563;
}

.apa-left {
  font-size: 12px;
  color: #6b7280;
}

.apa-left.warn {
  color: #e6a23c;
  font-weight: 600;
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

.apa-stats-head {
  font-size: 13px;
  font-weight: 600;
  color: #1f2937;
  margin-bottom: 10px;
  word-break: break-all;
}

.apa-danger {
  color: #f56c6c;
  font-weight: 600;
}

.apa-stats-sheets {
  margin-top: 14px;
}

.apa-stats-sub {
  font-size: 12px;
  font-weight: 600;
  color: #6b7280;
  margin-bottom: 6px;
}

.apa-stats-line {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
  color: #4b5563;
  padding: 3px 0;
  border-bottom: 1px dashed #f0f1f3;
}

.apa-stats-sheet {
  color: #1f2937;
  word-break: break-all;
}

.apa-stats-warn {
  margin-top: 14px;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #8a6100;
  background: #fdf6ec;
  border: 1px solid #faecd8;
  border-radius: 6px;
}
</style>
