<template>
  <div class="aps">
    <div class="aps-bar">
      <div class="aps-bar-left">
        <span class="aps-title">{{ sheetName || '到料计划' }}</span>
        <span class="aps-chip" :class="{ 'is-admin': viewAll }">
          <template v-if="viewAll">全部行</template>
          <template v-else>仅 {{ mc || '本人' }} 的行</template>
        </span>
        <span class="aps-sub">共 {{ rows.length }} 行 · 仅「到料计划」行可编辑保存</span>
      </div>
      <div class="aps-bar-right">
        <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
        <el-tooltip
          :disabled="!dirtyCount"
          content="新增到料行前请先提交保存页面原有内容"
          placement="bottom"
        >
          <span class="aps-btn-wrap">
            <el-button
              size="small"
              :loading="inserting"
              :disabled="dirtyCount > 0"
              @click="addRows"
            >新增到料行</el-button>
          </span>
        </el-tooltip>
        <el-button size="small" type="primary" :disabled="!dirtyCount" :loading="saving" @click="save">
          保存{{ dirtyCount ? ` (${dirtyCount})` : '' }}
        </el-button>
        <el-button size="small" :loading="exporting" @click="doExport">导出到Excel</el-button>
        <FeishuUploadGate label="导入提交" size="small">
          <el-upload
            :show-file-list="false"
            :before-upload="beforeImport"
            accept=".xlsx,.xlsm,.xls"
            style="display:inline-block"
          >
            <el-button size="small" :loading="importing">导入提交</el-button>
          </el-upload>
        </FeishuUploadGate>
      </div>
    </div>

    <el-alert v-if="errorText" :title="errorText" type="error" :closable="true" show-icon
              class="aps-alert" @close="errorText = ''" />
    <div v-loading="loading" :element-loading-text="loadingHint" class="aps-body">
      <ApsUniverSheet
        ref="univer"
        :headers="headers"
        :rows="rows"
        :formulas="formulas"
        :row-nos="rowNos"
        :merges="merges"
        :header-row="headerRow"
        :sheet-name="sheetName"
        :data-epoch="dataEpoch"
        :style-catalog="styleCatalog"
        :lock-owner-col="!viewAll"
        @dirty="onDirty"
        @render-error="onRenderError"
        @edit-rejected="onEditRejected"
      />
    </div>
  </div>
</template>

<script>
import ApsUniverSheet from '../components/ApsUniverSheet.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { getScope, getSheet, saveCells, insertRows, exportXlsx, importXlsx, readError } from '../api/arrivalPlan'
import { ElLoading } from 'element-plus'
import { computeInsertBeforeRowNo, resolveInsertSeedRowNo } from '../apsUniverData'

/** 到料计划_yyyymmddhhmi（本地时间），与后端 Content-Disposition 一致 */
function stampNow () {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}${p(d.getHours())}${p(d.getMinutes())}`
}

export default {
  name: 'ArrivalPlanSheetHome',
  components: { ApsUniverSheet, FeishuUploadGate },
  data () {
    return {
      loading: false,
      inserting: false,
      saving: false,
      exporting: false,
      importing: false,
      errorText: '',
      sheetName: '',
      mc: '',
      viewAll: false,
      headers: [],
      rows: [],
      formulas: [],
      rowNos: [],
      merges: [],
      headerRow: 8,
      edits: {},
      dataEpoch: 0,
      styleCatalog: {}
    }
  },
  computed: {
    dirtyCount () {
      return Object.keys(this.edits).length
    },
    loadingHint () {
      if (this.inserting) return '正在新增单元行至飞书…'
      if (this.saving) return '正在提交…'
      return '正在拉取飞书数据…'
    }
  },
  created () {
    this.reload()
  },
  methods: {
    onEditRejected (msg) {
      this.errorText = msg || '该行无法保存'
    },
    onRenderError (e) {
      const msg = e?.message || String(e || '表格渲染失败')
      if (!this.errorText) {
        this.errorText = `表格渲染失败：${msg}。可点「刷新」重试。`
      }
    },
    async reload () {
      this.loading = true
      this.errorText = ''
      try {
        const [sres, dres] = await Promise.all([getScope(), getSheet()])
        const s = sres.data?.data || {}
        const d = dres.data?.data || {}
        this.viewAll = !!d.viewAll || !!s.viewAll
        this.mc = d.mc || s.mc || ''
        this.sheetName = d.sheetName || '到料计划'
        this.headerRow = d.headerRow || 8
        this.headers = d.headers || []
        this.rows = d.rows || []
        this.formulas = d.formulas || []
        this.rowNos = d.rowNos || []
        this.merges = d.merges || []
        this.styleCatalog = d.styleCatalog || {}
        this.edits = {}
        this.dataEpoch += 1
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.loading = false
      }
    },
    onDirty (payload) {
      this.edits = payload || {}
    },
    async addRows () {
      this.inserting = true
      this.loading = true
      let pageLoad = null
      await this.$nextTick()
      pageLoad = ElLoading.service({
        target: this.$el.querySelector('.aps-body') || this.$el,
        text: '正在新增单元行至飞书…',
        lock: true,
        background: 'rgba(255, 255, 255, 0.72)'
      })
      try {
        const anchor = this.$refs.univer?.getSelectedDataRowIndex?.() ?? -1
        const beforeRowNo = computeInsertBeforeRowNo(this.headers, this.rows, this.rowNos, anchor)
        const seedRowNo = resolveInsertSeedRowNo(this.headers, this.rows, this.rowNos, anchor)
        const res = await insertRows({ beforeRowNo, count: 1, seedRowNo })
        const payload = res?.data?.data || {}
        const first = payload.firstRowNo
        await this.reload()
        if (first) {
          this.errorText = ''
          const ok = `已在飞书第 ${first} 行插入到料行（已带出本组项目/类型/采购，机种默认「到料计划」可改），请编辑后保存。`
          // styleWarning 非空 = 后端写边框/底色样式失败（里面是失败原因），
          // 数据已经插进去了，只是新行可能缺框线，必须让用户知道而不是报成功。
          if (payload.styleWarning) {
            this.$message?.warning?.(`${ok} 但新行样式未完全套用：${payload.styleWarning}`)
          } else {
            this.$message?.success?.(ok)
          }
        }
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        pageLoad?.close?.()
        this.inserting = false
      }
    },
    async save () {
      const list = Object.keys(this.edits).map((k) => {
        const [rowNo, colKey] = k.split(':')
        return { rowNo: Number(rowNo), colKey, value: this.edits[k] }
      })
      if (!list.length) return
      this.saving = true
      this.loading = true
      this.errorText = ''
      try {
        await saveCells(list)
        // 提交成功后整表重拉，edits 由 reload() 里的 dataEpoch 重建一并清空。
        // 保存期间表格被 v-loading 遮罩锁住，用户改不了，所以这里不需要再单独保留在途改动。
        this.edits = {}
        await this.reload()
      } catch (e) {
        // 保存失败：edits 原样保留，用户可修正后重试（不清空，否则改动白改）
        this.errorText = readError(e)
        this.loading = false
      } finally {
        this.saving = false
      }
    },
    async doExport () {
      if (this.dirtyCount > 0) {
        this.errorText = '有未保存的修改，请先保存再导出（导出文件用于导入比对）'
        return
      }
      this.exporting = true
      this.errorText = ''
      try {
        const res = await exportXlsx()
        const blob = res.data instanceof Blob
          ? res.data
          : new Blob([res.data], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' })
        const url = URL.createObjectURL(blob)
        const a = document.createElement('a')
        a.href = url
        // 从 Content-Disposition 取中文名；取不到用默认名
        const cd = res.headers?.['content-disposition'] || ''
        let name = '到料计划_' + stampNow() + '.xlsx'
        const m = cd.match(/filename\*=UTF-8''([^;]+)/i)
        if (m) name = decodeURIComponent(m[1])
        a.download = name
        document.body.appendChild(a)
        a.click()
        a.remove()
        URL.revokeObjectURL(url)
        this.$message?.success?.('已导出。改好后用右侧「导入提交」上传，只识别新增到料行和时间列数量变化。')
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.exporting = false
      }
    },
    async beforeImport (file) {
      this.importing = true
      this.errorText = ''
      try {
        const res = await importXlsx(file)
        const payload = res?.data?.data || {}
        const cells = payload.changedCells || 0
        const newRows = payload.newRows || 0
        const skipped = payload.skippedRows || 0
        let msg = `导入完成：提交 ${cells} 格`
        if (newRows > 0) msg += `，新增 ${newRows} 行到料计划`
        if (skipped > 0) msg += `，跳过 ${skipped} 行（非到料/缺口行或未改动）`
        this.$message?.success?.(msg)
        await this.reload()
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.importing = false
      }
      return false
    }
  }
}
</script>

<style scoped>
.aps { display: flex; flex-direction: column; height: 100%; min-height: 0; min-width: 0; background: #fff; }
.aps-bar {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  padding: 8px 14px; border-bottom: 1px solid #e5e6eb;
  background: linear-gradient(180deg, #fafbfc 0%, #f2f4f7 100%);
}
.aps-bar-left { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.aps-title { font-size: 15px; font-weight: 600; color: #1f2329; }
.aps-chip {
  font-size: 12px; color: #1a5fb4; background: #e8f1fd;
  padding: 3px 10px; border-radius: 12px;
}
.aps-chip.is-admin { color: #1a6b3c; background: #e6f4ea; }
.aps-sub { font-size: 12px; color: #8a919f; }
.aps-bar-right { display: flex; align-items: center; gap: 8px; }
/* 禁用按钮也要能触发 tooltip，故外层包一层 span */
.aps-btn-wrap { display: inline-flex; }
.aps-alert { margin: 8px 14px 0; }
.aps-body { flex: 1; min-height: 0; min-width: 0; display: flex; }
</style>
