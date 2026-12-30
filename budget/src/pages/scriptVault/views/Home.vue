<template>

  <div class="macro-vault">

    <header class="page-header">

      <h1 class="title">宏 Excel 版本库</h1>

      <p class="subtitle">

        上传带宏的 Excel，文件保存在服务端（单文件最大 50MB）；每行一个名称的最新文件，点「替换」追加新版本。

      </p>

    </header>



    <div class="toolbar">

      <el-input

        v-model="keyword"

        placeholder="按名称搜索"

        clearable

        style="width: 240px"

        :prefix-icon="Search"

      />

      <el-input

        v-model="operator"

        placeholder="操作人（选填）"

        clearable

        style="width: 120px"

        @change="persistOperator"

      />

      <div class="toolbar-spacer" />

      <el-button type="primary" :loading="loading" @click="openCreate">新建</el-button>

    </div>



    <el-table

      v-loading="loading"

      :data="filteredRows"

      stripe

      empty-text="暂无记录，点「新建」上传第一个宏 Excel"

      class="main-table"

    >

      <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />

      <el-table-column label="版本" width="72" align="center">

        <template #default="{ row }">v{{ row.version }}</template>

      </el-table-column>

      <el-table-column prop="fileName" label="最新文件名" min-width="200" show-overflow-tooltip />

      <el-table-column label="大小" width="88">

        <template #default="{ row }">{{ formatFileSize(row.fileSize) }}</template>

      </el-table-column>

      <el-table-column label="更新时间" width="160">

        <template #default="{ row }">{{ formatTime(row.updatedAt) }}</template>

      </el-table-column>

      <el-table-column prop="operator" label="操作人" width="88" show-overflow-tooltip />

      <el-table-column label="操作" width="180" fixed="right">

        <template #default="{ row }">

          <el-button type="primary" link @click="openDetail(row)">历史</el-button>

          <el-button type="warning" link @click="openReplace(row)">替换</el-button>

          <el-button link @click="downloadLatest(row)">下载</el-button>

        </template>

      </el-table-column>

    </el-table>



    <!-- 历史版本 -->

    <el-dialog

      v-model="detailVisible"

      :title="detailItem ? `${detailItem.name} · 历史版本` : '历史版本'"

      width="720px"

      destroy-on-close

    >

      <el-table v-loading="detailLoading" :data="detailHistory" size="small" stripe>

        <el-table-column label="版本" width="64" align="center">

          <template #default="{ row }">v{{ row.version }}</template>

        </el-table-column>

        <el-table-column prop="fileName" label="文件名" min-width="180" show-overflow-tooltip />

        <el-table-column label="时间" width="156">

          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>

        </el-table-column>

        <el-table-column prop="operator" label="操作人" width="80" />

        <el-table-column label="" width="72" fixed="right">

          <template #default="{ row }">

            <el-button type="primary" link @click="downloadHistoryRow(row)">下载</el-button>

          </template>

        </el-table-column>

      </el-table>

      <el-empty v-if="!detailLoading && !detailHistory.length" description="无历史记录" />

    </el-dialog>



    <!-- 新建 / 替换：只上传 Excel -->

    <el-dialog

      v-model="editVisible"

      :title="editMode === 'create' ? '新建 · 上传宏 Excel' : `替换 · ${editTargetName}`"

      width="480px"

      destroy-on-close

      @closed="resetEdit"

    >

      <el-form label-width="72px">

        <el-form-item v-if="editMode === 'create'" label="名称" required>

          <el-input v-model="editName" placeholder="如 瓶颈集成6.24" />

        </el-form-item>

        <el-form-item label="Excel" required>

          <FeishuUploadGate label="上传 Excel" block>

          <el-upload

            drag

            :auto-upload="false"

            :limit="1"

            accept=".xlsm,.xlsx,.xls"

            :on-change="onFilePick"

            :on-remove="onFileRemove"

          >

            <div class="upload-hint">拖入或点击，支持 .xlsm / .xlsx（最大 50MB）</div>

          </el-upload>

          </FeishuUploadGate>

          <div v-if="pickedFileName" class="picked-name">{{ pickedFileName }}</div>

        </el-form-item>

      </el-form>

      <template #footer>

        <el-button @click="editVisible = false">取消</el-button>

        <el-button type="primary" :loading="saving" @click="submitEdit">保存</el-button>

      </template>

    </el-dialog>

  </div>

</template>



<script setup>

import { computed, onMounted, ref } from 'vue'

import { ElMessage } from 'element-plus'

import { Search } from '@element-plus/icons-vue'

import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

import {

  appendVersion,

  createItem,

  downloadVersion,

  fetchVersionHistory,

  formatFileSize,

  formatTime,

  loadOperator,

  loadVaultRows,

  saveOperator,

  validateExcelFile

} from '../utils/scriptStorage'



const operator = ref('')

const keyword = ref('')

const rows = ref([])

const loading = ref(false)



const detailVisible = ref(false)

const detailItem = ref(null)

const detailHistory = ref([])

const detailLoading = ref(false)



const editVisible = ref(false)

const editMode = ref('create')

const editTargetDocKey = ref('')

const editTargetName = ref('')

const editName = ref('')

const pickedFile = ref(null)

const pickedFileName = ref('')

const saving = ref(false)



const filteredRows = computed(() => {

  const kw = keyword.value.trim().toLowerCase()

  if (!kw) return rows.value

  return rows.value.filter((row) => row.name.toLowerCase().includes(kw))

})



async function refresh() {

  loading.value = true

  try {

    rows.value = await loadVaultRows()

  } catch (e) {

    ElMessage.error(e.response?.data?.message || e.message || '加载列表失败')

  } finally {

    loading.value = false

  }

}



function persistOperator() {

  saveOperator(operator.value)

}



async function openDetail(row) {

  detailItem.value = row

  detailHistory.value = []

  detailVisible.value = true

  detailLoading.value = true

  try {

    detailHistory.value = await fetchVersionHistory(row.docKey)

  } catch (e) {

    ElMessage.error(e.response?.data?.message || e.message || '加载历史失败')

  } finally {

    detailLoading.value = false

  }

}



function downloadLatest(row) {

  downloadVersion({ docKey: row.docKey, version: row.version, fileName: row.fileName })

}



function downloadHistoryRow(row) {

  if (!detailItem.value) return

  downloadVersion({

    docKey: detailItem.value.docKey,

    version: row.version,

    fileName: row.fileName

  })

}



function openCreate() {

  editMode.value = 'create'

  editTargetDocKey.value = ''

  editName.value = ''

  pickedFile.value = null

  pickedFileName.value = ''

  editVisible.value = true

}



function openReplace(row) {

  editMode.value = 'replace'

  editTargetDocKey.value = row.docKey

  editTargetName.value = row.name

  pickedFile.value = null

  pickedFileName.value = ''

  editVisible.value = true

}



function resetEdit() {

  pickedFile.value = null

  pickedFileName.value = ''

}



function onFilePick(uploadFile) {

  pickedFile.value = uploadFile?.raw || null

  pickedFileName.value = pickedFile.value?.name || ''

  if (editMode.value === 'create' && !editName.value && pickedFileName.value) {

    const base = pickedFileName.value.replace(/\.(xlsm|xlsx|xls)$/i, '')

    editName.value = base

  }

}



function onFileRemove() {

  pickedFile.value = null

  pickedFileName.value = ''

}



async function submitEdit() {

  if (!pickedFile.value) {

    ElMessage.warning('请选择 Excel 文件')

    return

  }

  if (editMode.value === 'create' && !editName.value.trim()) {

    ElMessage.warning('请填写名称')

    return

  }

  try {

    validateExcelFile(pickedFile.value)

  } catch (e) {

    ElMessage.warning(e.message)

    return

  }

  saving.value = true

  try {

    const op = operator.value.trim() || undefined

    if (editMode.value === 'create') {

      await createItem({

        name: editName.value,

        file: pickedFile.value,

        operator: op

      })

      ElMessage.success('已保存')

    } else {

      const prev = rows.value.find((r) => r.docKey === editTargetDocKey.value)

      const meta = await appendVersion({

        docKey: editTargetDocKey.value,

        file: pickedFile.value,

        operator: op

      })

      ElMessage.success(`已更新为 v${meta.version || (prev?.version || 0) + 1}`)

    }

    editVisible.value = false

    await refresh()

  } catch (e) {

    ElMessage.error(e.response?.data?.message || e.message || '保存失败')

  } finally {

    saving.value = false

  }

}



onMounted(() => {

  operator.value = loadOperator()

  refresh()

})

</script>



<style scoped>

.macro-vault {

  max-width: 1100px;

  margin: 0 auto;

  padding: 24px 20px 48px;

}



.page-header {

  margin-bottom: 20px;

}



.title {

  margin: 0;

  font-size: 20px;

  color: #303133;

}



.subtitle {

  margin: 8px 0 0;

  font-size: 13px;

  color: #909399;

  line-height: 1.5;

}



.toolbar {

  display: flex;

  align-items: center;

  gap: 10px;

  margin-bottom: 16px;

}



.toolbar-spacer {

  flex: 1;

}



.main-table {

  background: #fff;

  border-radius: 8px;

}



.upload-hint {

  padding: 12px 0;

  color: #909399;

  font-size: 13px;

}



.picked-name {

  margin-top: 8px;

  font-size: 13px;

  color: #606266;

}

</style>

