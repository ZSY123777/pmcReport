<template>
  <MrpPageChrome
    title="库存原始表上传"
    crumb="基础参数"
    desc="分别上传临时料号库存、临时料号PO、PIC OPO。每次上传全表替换。SAP / MES禁用 / 库位归属沿用系统已有数据。"
    :backend-ok="backendOk"
  >
    <template #header-extra>
      <a class="inv-link" href="/pvaMrpInventory/">打开库存查询</a>
    </template>
    <template #alert>
      <el-alert v-if="lastError" type="error" :title="lastError" show-icon closable style="margin-bottom: 12px" @close="lastError = ''" />
    </template>
    <template #kpis>
      <div class="wb-stat"><span class="wb-stat__k">SAP 版本</span><span class="wb-stat__v">{{ sap.version || '—' }}<span class="wb-stat__suffix">{{ sap.rows || 0 }} 行</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">MES 禁用</span><span class="wb-stat__v">{{ status.mes || 0 }}<span class="wb-stat__suffix">行</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">库位归属</span><span class="wb-stat__v">{{ status.location || 0 }}<span class="wb-stat__suffix">行</span></span></div>
    </template>

    <div class="inv-grid">
      <section v-for="slot in slots" :key="slot.kind" class="inv-card">
        <header class="inv-card__head">
          <div>
            <h2>{{ slot.title }}</h2>
            <p>{{ slot.hint }}</p>
          </div>
          <el-tag effect="plain" size="small">{{ slot.rows }} 行</el-tag>
        </header>
        <p class="inv-card__meta">{{ slot.meta }}</p>
        <div class="inv-card__actions">
          <FeishuUploadGate :label="'上传 ' + slot.title">
            <el-button type="primary" size="small" :loading="slot.loading" @click="pick(slot)">上传 Excel</el-button>
          </FeishuUploadGate>
          <el-button size="small" :disabled="!slot.rows" @click="openPreview(slot)">查看已上传</el-button>
        </div>
        <input :ref="'file_' + slot.kind" class="inv-file" type="file" accept=".xlsx,.xlsm,.xls" @change="onFile($event, slot)" />
      </section>
    </div>

    <el-dialog v-model="previewOpen" :title="previewTitle" width="92%" destroy-on-close>
      <el-table :data="previewRows" border stripe height="480" size="small" v-loading="previewLoading">
        <el-table-column v-for="col in previewCols" :key="col" :prop="col" :label="col" min-width="120" show-overflow-tooltip />
      </el-table>
      <div class="inv-pager">
        <el-pagination
          background
          layout="total, prev, pager, next"
          :total="previewTotal"
          :page-size="previewSize"
          :current-page="previewPage"
          @current-change="onPreviewPage"
        />
      </div>
    </el-dialog>
  </MrpPageChrome>
</template>

<script>
import { ElMessage } from 'element-plus'
import MrpPageChrome from '../../pvaMrpShared/MrpPageChrome.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { isFeishuInAppBrowser, feishuRedirectUploadToSystemBrowser } from '../../../utils/feishuInAppBrowser'
import { fetchMrpInvStatus, fetchMrpInvPreview, uploadMrpInv } from '../../pvaMrpShared/mrpInvApi'
import '../../pvaMrpShared/mrpWorkbench.css'

const SLOT_META = {
  tempStock: {
    title: '临时料号库存',
    hint: 'icord 小程序导出。按 PartNo / Qty 入库，工厂空时按仓名补苏州或成都。'
  },
  tempPo: {
    title: '临时料号PO',
    hint: 'ZMMR006B 采购订单查询。物料号空时从物料描述截取，汇总未清数量。'
  },
  picOpo: {
    title: 'PIC OPO',
    hint: 'ME2M PIC OPO。按物料汇总仍要交货(数量)。'
  }
}

export default {
  name: 'PvaMrpInvUploadHome',
  components: { MrpPageChrome, FeishuUploadGate },
  data() {
    return {
      backendOk: false,
      lastError: '',
      status: {},
      slots: [
        { kind: 'tempStock', loading: false, rows: 0, meta: '尚未上传', ...SLOT_META.tempStock },
        { kind: 'tempPo', loading: false, rows: 0, meta: '尚未上传', ...SLOT_META.tempPo },
        { kind: 'picOpo', loading: false, rows: 0, meta: '尚未上传', ...SLOT_META.picOpo }
      ],
      previewOpen: false,
      previewKind: '',
      previewTitle: '',
      previewRows: [],
      previewCols: [],
      previewTotal: 0,
      previewPage: 1,
      previewSize: 50,
      previewLoading: false
    }
  },
  computed: {
    sap() {
      return this.status.sap || {}
    }
  },
  mounted() {
    this.reload()
  },
  methods: {
    async reload() {
      try {
        this.status = await fetchMrpInvStatus()
        this.backendOk = true
        this.slots.forEach((slot) => {
          const info = this.status[slot.kind] || {}
          slot.rows = info.rows || 0
          if (info.source_file || info.upload_time) {
            slot.meta = [info.source_file, info.upload_user, info.upload_time].filter(Boolean).join(' · ')
          } else {
            slot.meta = slot.rows ? `${slot.rows} 行` : '尚未上传'
          }
        })
      } catch (e) {
        this.backendOk = false
        this.lastError = e.message || '读取状态失败'
      }
    },
    pick(slot) {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      const el = this.$refs['file_' + slot.kind]
      const input = Array.isArray(el) ? el[0] : el
      if (!input) return
      input.value = ''
      input.click()
    },
    async onFile(evt, slot) {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      const file = evt?.target?.files?.[0]
      if (!file) return
      slot.loading = true
      this.lastError = ''
      try {
        const res = await uploadMrpInv(file, slot.kind)
        ElMessage.success(`${slot.title} 已写入 ${res.rows} 行`)
        await this.reload()
      } catch (e) {
        this.lastError = e.message || '上传失败'
      } finally {
        slot.loading = false
      }
    },
    async openPreview(slot) {
      this.previewKind = slot.kind
      this.previewTitle = slot.title
      this.previewPage = 1
      this.previewOpen = true
      await this.loadPreview()
    },
    async onPreviewPage(page) {
      this.previewPage = page
      await this.loadPreview()
    },
    async loadPreview() {
      this.previewLoading = true
      try {
        const data = await fetchMrpInvPreview(this.previewKind, this.previewPage, this.previewSize)
        this.previewRows = data.rows || []
        this.previewTotal = data.total || 0
        const skip = { id: 1 }
        this.previewCols = this.previewRows[0]
          ? Object.keys(this.previewRows[0]).filter((k) => !skip[k])
          : []
      } catch (e) {
        this.lastError = e.message || '预览失败'
      } finally {
        this.previewLoading = false
      }
    }
  }
}
</script>

<style scoped>
.inv-link { color: #3978d6; text-decoration: none; font-size: 13px; }
.inv-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; }
.inv-card { background: #fff; border: 1px solid #e9edf3; border-radius: 8px; padding: 14px 16px; }
.inv-card__head { display: flex; justify-content: space-between; gap: 8px; align-items: flex-start; }
.inv-card h2 { margin: 0 0 6px; font-size: 16px; }
.inv-card p { margin: 0; color: #778397; line-height: 1.5; }
.inv-card__meta { margin: 10px 0; min-height: 32px; color: #9aa4b2; font-size: 12px; }
.inv-card__actions { display: flex; gap: 8px; }
.inv-file { display: none; }
.inv-pager { display: flex; justify-content: flex-end; margin-top: 12px; }
@media (max-width: 1100px) { .inv-grid { grid-template-columns: 1fr; } }
</style>
