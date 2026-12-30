<template>
  <section v-if="visible" class="paper-panel mps-panel mps-module mps-lab">
    <div class="mps-panel-head">
      <h2 class="mps-panel-title">试验 · 产销模板</h2>
      <span class="mps-lab-badge">未启动 · 仅超级管理员</span>
    </div>
    <p class="mps-lab-lead">
      和正式的表头、生成、手改、汇总按钮分开。模板可随时下载再上传。套用只读最新一份生成结果，另存，不改旧文件。
      启动之后才改为：PC管理可上传，其他人只能查看和下载。
    </p>

    <div class="mps-lab-grid">
      <div class="mps-lab-card">
        <h3>模板</h3>
        <p>表格区样式以「版式」Sheet 为准。没有上传过时，下载的是内置模板。</p>
        <div class="mps-lab-ops">
          <button type="button" class="paper-btn paper-btn--soft" :disabled="busy" @click="downloadTemplate">下载模板</button>
          <FeishuUploadGate label="上传模板">
            <button type="button" class="paper-btn paper-btn--primary" :disabled="busy || !backendOnline" @click="pickTemplate">上传模板</button>
          </FeishuUploadGate>
          <button type="button" class="paper-btn paper-btn--ghost" :disabled="busy || !backendOnline" @click="applyLatest">套用到最新生成</button>
        </div>
        <input ref="templateInput" class="mps-lab-file" type="file" accept=".xlsx,.xlsm" @change="onTemplate">
        <p v-if="status.template" class="mps-lab-meta">当前模板：{{ status.template.file_name }}</p>
        <ul v-if="styled.length" class="mps-lab-list">
          <li v-for="row in styled" :key="row.file_id">
            <span>套用结果 · {{ row.file_name }}</span>
            <button type="button" class="paper-btn paper-btn--ghost" @click="downloadFile(row)">下载</button>
          </li>
        </ul>
      </div>

      <div class="mps-lab-card">
        <h3>最终汇总拆分</h3>
        <p>上传一份汇总。按「RD/智禾 PC」拆成每人一份，标明归属，不覆盖第四步已有手改表，也不写进正式手改区。</p>
        <div class="mps-lab-ops">
          <FeishuUploadGate label="上传汇总">
            <button type="button" class="paper-btn paper-btn--primary" :disabled="busy || !backendOnline" @click="pickRollup">上传汇总</button>
          </FeishuUploadGate>
        </div>
        <input ref="rollupInput" class="mps-lab-file" type="file" accept=".xlsx,.xlsm" @change="onRollup">
        <ul v-if="rollups.length" class="mps-lab-list">
          <li v-for="row in rollups" :key="'r' + row.file_id">
            <span>{{ row.file_name }}</span>
            <button type="button" class="paper-btn paper-btn--ghost" :disabled="busy" @click="split(row)">按 PC 拆分</button>
            <button type="button" class="paper-btn paper-btn--ghost" @click="downloadFile(row)">下载</button>
          </li>
        </ul>
        <ul v-if="splits.length" class="mps-lab-list">
          <li v-for="row in splits" :key="'s' + row.file_id">
            <span class="mps-lab-mark">{{ row.mark || '试验拆分' }}</span>
            <span>{{ row.pc || row.sheet_name || '—' }} · {{ row.file_name }}</span>
            <button type="button" class="paper-btn paper-btn--ghost" @click="downloadFile(row)">下载</button>
          </li>
        </ul>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  applyModelProdSalesLabLatest,
  downloadModelProdSalesLabFile,
  downloadModelProdSalesLabTemplate,
  getModelProdSalesLabStatus,
  splitModelProdSalesLabRollup,
  uploadModelProdSalesLabRollup,
  uploadModelProdSalesLabTemplate
} from '../api/poi'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

defineProps({
  backendOnline: { type: Boolean, default: true }
})

const visible = ref(false)
const busy = ref(false)
const status = ref({})
const templateInput = ref(null)
const rollupInput = ref(null)

const styled = computed(() => (status.value.styled || []).slice(0, 5))
const rollups = computed(() => (status.value.rollups || []).slice(0, 8))
const splits = computed(() => (status.value.splits || []).slice(0, 12))

async function load() {
  try {
    const res = await getModelProdSalesLabStatus()
    status.value = res?.data || {}
    visible.value = !!status.value.visible
  } catch {
    visible.value = false
  }
}

function tip(type, text) {
  ElMessage({ type, message: text, duration: 4500, offset: 72 })
}

async function downloadTemplate() {
  busy.value = true
  try {
    await downloadModelProdSalesLabTemplate()
  } catch (error) {
    tip('error', error.message || '下载模板失败')
  } finally {
    busy.value = false
  }
}

function pickTemplate() {
  templateInput.value && templateInput.value.click()
}

async function onTemplate(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  busy.value = true
  try {
    const res = await uploadModelProdSalesLabTemplate(file)
    tip('success', res?.data?.message || '模板已上传')
    await load()
  } catch (error) {
    tip('error', error.message || '上传模板失败')
  } finally {
    busy.value = false
  }
}

async function applyLatest() {
  busy.value = true
  try {
    const res = await applyModelProdSalesLabLatest()
    tip('success', res?.data?.message || '已另存套用结果')
    await load()
  } catch (error) {
    tip('error', error.message || '套用失败')
  } finally {
    busy.value = false
  }
}

function pickRollup() {
  rollupInput.value && rollupInput.value.click()
}

async function onRollup(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  busy.value = true
  try {
    const res = await uploadModelProdSalesLabRollup(file)
    tip('success', res?.data?.message || '汇总已上传到试验区')
    await load()
  } catch (error) {
    tip('error', error.message || '上传汇总失败')
  } finally {
    busy.value = false
  }
}

async function split(row) {
  busy.value = true
  try {
    const res = await splitModelProdSalesLabRollup(row.file_id)
    tip('success', res?.data?.message || '已拆分')
    await load()
  } catch (error) {
    tip('error', error.message || '拆分失败')
  } finally {
    busy.value = false
  }
}

async function downloadFile(row) {
  try {
    await downloadModelProdSalesLabFile(row.file_id, row.file_name)
  } catch (error) {
    tip('error', error.message || '下载失败')
  }
}

onMounted(load)
</script>

<style scoped>
.mps-lab {
  margin-bottom: 12px;
}
.mps-lab-badge {
  margin-left: 8px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  color: #8a5a12;
  background: #f8ecd4;
}
.mps-lab-lead,
.mps-lab-card p,
.mps-lab-meta {
  margin: 8px 0;
  color: #5c6570;
  font-size: 13px;
  line-height: 1.5;
}
.mps-lab-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.mps-lab-card {
  padding: 12px;
  border: 1px solid rgba(20, 24, 28, 0.08);
  border-radius: 10px;
}
.mps-lab-card h3 {
  margin: 0;
  font-size: 15px;
}
.mps-lab-ops {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.mps-lab-file {
  display: none;
}
.mps-lab-list {
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}
.mps-lab-list li {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-top: 6px;
  font-size: 13px;
}
.mps-lab-mark {
  color: #8a5a12;
}
@media (max-width: 900px) {
  .mps-lab-grid {
    grid-template-columns: 1fr;
  }
}
</style>
