<template>
  <div class="apv">
    <header class="apv-head">
      <div>
        <h1 class="apv-title">权限验证 · 按采购查看行</h1>
        <p class="apv-sub">
          选存档 → 选 Sheet → 切换「以谁的身份看」，直接对比每个采购能看到的行。
          用来确认「每个 Sheet 都能打开，但只显示自己名下那些行」。
        </p>
      </div>
      <el-tag v-if="viewAll" type="success" effect="plain">管理员</el-tag>
    </header>

    <el-alert v-if="errorText" :title="errorText" type="error" show-icon class="apv-alert"
              @close="errorText = ''" />

    <section class="apv-bar">
      <span class="apv-label">存档</span>
      <el-select v-model="archiveId" size="small" style="width:300px" @change="onArchiveChange">
        <el-option
          v-for="a in archives"
          :key="a.id"
          :label="`${a.fileName}（${a.uploadedAt}）`"
          :value="a.id"
        />
      </el-select>

      <span class="apv-label">Sheet</span>
      <el-select v-model="sheetName" size="small" style="width:230px" @change="loadAs">
        <el-option v-for="s in sheetNames" :key="s" :label="s" :value="s" />
      </el-select>

      <span class="apv-label">以谁的身份看</span>
      <el-select v-model="viewAs" size="small" style="width:190px" @change="loadAs">
        <el-option label="全部行（管理员/上传人）" value="*" />
        <el-option v-for="o in owners" :key="o" :label="o" :value="o" />
      </el-select>

      <el-button size="small" :loading="loading" @click="loadAs">重新加载</el-button>
    </section>

    <section class="apv-stat">
      <el-tag type="info">可见行数：{{ keptRows }}</el-tag>
      <el-tag :type="viewAs === '*' ? 'success' : 'warning'">
        {{ viewAs === '*' ? '不过滤（全部行）' : `仅「采购 = ${viewAs}」的行` }}
      </el-tag>
      <span class="apv-muted">{{ hint }}</span>
    </section>

    <section class="apv-body" v-loading="loading">
      <div id="luckysheet" class="apv-sheet"></div>
      <p v-if="!loading && !keptRows" class="apv-empty">
        这个视角没有数据：该采购在这个 Sheet 里可能没有行，或采购列未识别到。
      </p>
    </section>
  </div>
</template>

<script>
import { createAuthAxios } from '../../../modules/fileVaultAuth/createAuthAxios'
import { currentMc } from '../../pvaShared/mc'

const API_BASE = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'
const request = createAuthAxios({ baseURL: API_BASE, timeout: 180000 })

export default {
  name: 'ArrivalPlanPermVerify',
  data () {
    return {
      loading: false,
      errorText: '',
      viewAll: false,
      mc: '',
      archives: [],
      archiveId: '',
      sheetNames: [],
      sheetName: '',
      owners: [],
      viewAs: '*',
      keptRows: 0,
      hint: '',
      _sheetInited: false
    }
  },
  async created () {
    await this.loadArchives()
  },
  beforeUnmount () {
    try {
      if (typeof luckysheet !== 'undefined') luckysheet.destroy()
    } catch (e) { /* 忽略 */ }
  },
  methods: {
    withMc (extra = {}) {
      return { ...extra, mc: this.mc || currentMc() }
    },
    readError (e) {
      const body = e?.response?.data ?? e?.data ?? e
      if (body && typeof body === 'object' && body.message) return String(body.message)
      return e?.message || '请求失败'
    },
    async loadArchives () {
      try {
        const [sres, lres] = await Promise.all([
          request.get('/arrival-plan-archive/scope', { params: this.withMc() }),
          request.get('/arrival-plan-archive/list', { params: this.withMc() })
        ])
        const s = sres.data?.data || {}
        this.viewAll = !!s.viewAll
        this.mc = s.mc || currentMc()
        this.archives = lres.data?.data || []
        if (this.archives.length) {
          this.archiveId = this.archives[0].id
          await this.onArchiveChange(this.archiveId)
        }
      } catch (e) {
        this.errorText = this.readError(e)
      }
    },
    async onArchiveChange (id) {
      const a = this.archives.find((x) => x.id === id)
      this.sheetNames = (a && a.visibleSheets) || []
      this.owners = (a && a.owners) || []
      this.sheetName = this.sheetNames[0] || ''
      await this.loadAs()
    },
    async loadAs () {
      if (!this.archiveId || !this.sheetName) return
      this.loading = true
      this.errorText = ''
      try {
        const res = await request.get(`/arrival-plan-archive/${this.archiveId}/preview-as`, {
          params: this.withMc({
            sheet: this.sheetName,
            as: this.viewAs === '*' ? '' : this.viewAs
          })
        })
        const data = res.data?.data || {}
        if (!data.sheet) {
          this.errorText = '没有拿到数据'
          return
        }
        this.keptRows = Number(data.keptRows || 0)
        this.hint = data.viewAs ? `视角：${data.viewAs}` : ''
        this.renderSheet(data.sheet)
      } catch (e) {
        this.errorText = this.readError(e)
      } finally {
        this.loading = false
      }
    },
    renderSheet (sheetObj) {
      sheetObj.status = 1
      sheetObj.defaultRowHeight = sheetObj.defaultRowHeight || 20
      const opts = {
        container: 'luckysheet',
        lang: 'zh',
        data: [sheetObj],
        showtoolbar: false,
        showsheetbar: false,
        showstatisticBar: false,
        sheetFormulaBar: false,
        enableAddRow: false,
        allowEdit: false,
        allowCopy: true,
        showinfos: false,
        userInfo: false,
        myFolderUrl: null,
        functionButton: null
      }
      if (this._sheetInited) {
        try {
          luckysheet.destroy()
        } catch (e) { /* 忽略 */ }
      }
      this.$nextTick(() => {
        try {
          luckysheet.create(opts)
          this._sheetInited = true
        } catch (e) {
          this.errorText = '渲染失败：' + (e && e.message ? e.message : e)
        }
      })
    }
  }
}
</script>

<style scoped>
.apv { display: flex; flex-direction: column; height: 100%; min-height: 0; background: #fff; }
.apv-head {
  display: flex; justify-content: space-between; align-items: flex-start; gap: 16px;
  padding: 14px 18px; border-bottom: 1px solid #e5e6eb;
  background: linear-gradient(180deg, #fafbfc 0%, #f2f4f7 100%);
}
.apv-title { margin: 0 0 4px; font-size: 16px; font-weight: 600; color: #1f2329; }
.apv-sub { margin: 0; font-size: 12px; color: #8a919f; line-height: 1.6; }
.apv-alert { margin: 8px 14px 0; }
.apv-bar {
  display: flex; align-items: center; gap: 8px; flex-wrap: wrap;
  padding: 10px 18px; border-bottom: 1px solid #f0f1f3;
}
.apv-label { font-size: 12px; color: #4e5969; }
.apv-stat { display: flex; align-items: center; gap: 10px; padding: 8px 18px; }
.apv-muted { font-size: 12px; color: #8a919f; }
.apv-body { flex: 1; min-height: 0; position: relative; }
.apv-sheet { width: 100%; height: 100%; }
.apv-empty {
  position: absolute; inset: 0; display: flex; align-items: center; justify-content: center;
  font-size: 13px; color: #8a919f; pointer-events: none;
}
</style>