<template>
  <div class="mp-page">
    <div class="mp-shell">
      <header class="mp-header">
        <div>
          <h1 class="mp-title">BOM维护</h1>
          <p class="mp-sub">
            物料计划 · 缺料管理。在线 Excel 编辑；提交时按当前登录人整人替换，并记录提交人与提交时间。
          </p>
        </div>
        <div class="mp-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
          <el-tag v-if="dirty" type="warning" effect="plain" size="small">有未提交修改</el-tag>
        </div>
      </header>

      <el-alert
        v-if="lastError"
        class="mp-alert"
        type="error"
        :title="lastError"
        show-icon
        :closable="true"
        @close="lastError = ''"
      />

      <section class="mp-toolbar">
        <el-button :loading="loading" @click="reload">刷新数据</el-button>
        <el-button :loading="saving" type="primary" @click="submit">
          {{ saving ? '提交中…' : '提交保存' }}
        </el-button>
        <el-button text @click="addRows">插入空行</el-button>
        <span class="mp-hint">
          <template v-if="versionNo">本次版本号：<b>{{ versionNo }}</b>（按年月WK自动生成）</template>
          共 {{ rows.length }} 行
        </span>
      </section>

      <MpUniverSheet
        v-if="ready"
        ref="sheet"
        :model="model"
        :data-epoch="dataEpoch"
        @change="dirty = true"
      />

      <p class="mp-foot">
        列顺序：版本号 → 项目组 → 物料类型 → 机种 → 项目代码 → 制程端/PCBA料号 → PCBA/EVB版本 →
        Top PN → Parent PN → BOM料号 → 版本version → Owner → Part Type → 描述 → Qty-BOM → 报废率 →
        Suppier → Remark → 替代组 → 优先级 → 材料阶段。
      </p>
    </div>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import MpUniverSheet from '../../pvaMpShared/MpUniverSheet.vue'
import { loadMpBom, readMpError, saveMpBom, getMpVersionNo } from '../../pvaMpShared/mpApi'
import { loadMcScope } from '../../pvaShared/mc'

const SHEET_ID = 'mp-bom'

export default {
  name: 'MpBomMaintainHome',
  components: { MpUniverSheet },
  data() {
    return {
      backendOk: false,
      scopeLabel: '加载中…',
      loading: false,
      saving: false,
      dirty: false,
      ready: false,
      lastError: '',
      dataEpoch: 0,
      versionNo: '',
      columns: [],
      rows: []
    }
  },
  computed: {
    model() {
      return {
        sheetId: SHEET_ID,
        sheetName: 'BOM维护',
        workbookId: 'mp-bom-wb',
        workbookName: 'BOM维护',
        columns: this.columns,
        rows: this.rows,
        periods: []
      }
    }
  },
  async mounted() {
    await this.bootstrap()
  },
  methods: {
    async bootstrap() {
      const scope = await loadMcScope()
      this.scopeLabel = scope.label
      try {
        const v = await getMpVersionNo()
        this.versionNo = v?.versionNo || ''
      } catch (e) {
        this.versionNo = ''
      }
      await this.reload()
    },
    async reload() {
      this.loading = true
      this.lastError = ''
      try {
        const data = await loadMpBom()
        this.columns = data?.columns || []
        this.rows = data?.rows || []
        this.dataEpoch += 1
        this.ready = true
        this.dirty = false
        this.backendOk = true
      } catch (e) {
        this.lastError = readMpError(e)
        this.backendOk = false
        this.ready = false
      } finally {
        this.loading = false
      }
    },
    addRows() {
      const current = this.$refs.sheet?.readRows?.() || this.rows
      const blank = () => {
        const row = {}
        for (const c of this.columns) row[c.key] = ''
        return row
      }
      this.rows = [...current, ...Array.from({ length: 5 }, blank)]
      this.dataEpoch += 1
      this.dirty = true
    },
    async submit() {
      const current = this.$refs.sheet?.readRows?.()
      if (!current) {
        this.lastError = '表格尚未就绪'
        return
      }
      try {
        await ElMessageBox.confirm(
          '提交将用当前表格内容替换你名下的全部 BOM 维护数据，确定继续？',
          '确认提交',
          { type: 'warning', confirmButtonText: '确定提交', cancelButtonText: '取消' }
        )
      } catch (e) {
        return
      }
      this.saving = true
      this.lastError = ''
      try {
        const res = await saveMpBom(current)
        ElMessage.success(
          `已提交 ${res?.rows ?? 0} 行，版本号 ${res?.versionNo || this.versionNo || ''}`
        )
        if (res?.versionNo) this.versionNo = res.versionNo
        this.dirty = false
        await this.reload()
      } catch (e) {
        this.lastError = readMpError(e)
      } finally {
        this.saving = false
      }
    }
  }
}
</script>

<style scoped>
.mp-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #f4f7fb 0%, #eef2f8 45%, #f8fafc 100%);
  padding: 20px 28px 32px;
}
.mp-shell { width: 100%; max-width: none; }
.mp-header { display: flex; justify-content: space-between; gap: 16px; margin-bottom: 16px; }
.mp-title { font-size: 24px; margin: 0 0 8px; }
.mp-sub { margin: 0; font-size: 13px; line-height: 1.6; color: #52616f; }
.mp-tags { display: flex; flex-direction: column; gap: 8px; align-items: flex-end; }
.mp-alert { margin-bottom: 12px; }
.mp-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
.mp-hint { font-size: 12px; color: #6b7c8f; }
.mp-foot { margin-top: 10px; font-size: 12px; color: #7a8a99; line-height: 1.6; }
</style>