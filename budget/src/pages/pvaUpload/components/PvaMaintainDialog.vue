<template>
  <el-dialog
    :model-value="modelValue"
    title="表数据维护"
    width="920px"
    top="5vh"
    align-center
    class="pva-upload-dialog pva-upload-dialog--maintain"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <p class="dlg-lead">
      按月表用上传时间生成版本号（如 {{ versionNo }}），只替换当月；BOM、清单类一次性整表替换。
    </p>
    <el-tabs v-model="activeTab" class="maintain-tabs">
      <el-tab-pane v-for="group in uploadGroups" :key="group.key" :name="group.key">
        <template #label>
          <span class="tab-label">{{ group.title }}</span>
          <el-tag size="small" effect="plain" class="tab-badge">{{ group.slots.length }}</el-tag>
        </template>
        <p class="tab-desc">{{ group.description }}</p>
        <div class="pva-grid">
          <el-card
            v-for="slot in group.slots"
            :key="slot.key"
            shadow="never"
            class="pva-card"
            :class="'card-' + group.key"
          >
            <div class="card-topline">
              <span class="card-dot"></span>
              <div class="card-title">{{ slot.label }}</div>
            </div>
            <p class="card-hint">{{ slot.hint }}</p>
            <div class="card-file-row">
              <FeishuUploadGate label="选择 Excel" type="default" size="small">
                <el-upload
                  :ref="'upload-' + slot.key"
                  :auto-upload="false"
                  :show-file-list="true"
                  :limit="1"
                  accept=".xlsx,.xls"
                  :on-change="(file) => $emit('file-change', slot, file)"
                  :on-remove="() => $emit('file-remove', slot)"
                  :on-exceed="() => $emit('exceed')"
                >
                  <el-button size="small">选择 Excel</el-button>
                </el-upload>
              </FeishuUploadGate>
              <el-button size="small" text type="primary" :loading="slot.templateLoading" @click="$emit('download-template', slot)">
                模板
              </el-button>
            </div>
            <div class="card-actions">
              <el-button
                type="success"
                size="small"
                :loading="slot.loading"
                :disabled="!slot.file || uploadingAll"
                @click="$emit('upload-one', slot)"
              >
                导入
              </el-button>
            </div>
            <p v-if="slot.result" class="card-result">{{ slot.result }}</p>
            <p v-if="slot.error" class="card-error">{{ slot.error }}</p>
          </el-card>
        </div>
      </el-tab-pane>
    </el-tabs>
    <template #footer>
      <div class="dlg-footer-row">
        <el-button type="primary" :loading="uploadingAll" :disabled="!canUploadAll" @click="$emit('upload-all')">
          {{ uploadingAll ? '批量导入中…' : '全部导入（已选文件）' }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script>
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'PvaMaintainDialog',
  components: { FeishuUploadGate },
  props: {
    modelValue: { type: Boolean, default: false },
    versionNo: { type: String, default: '' },
    uploadGroups: { type: Array, default: () => [] },
    uploadingAll: { type: Boolean, default: false },
    canUploadAll: { type: Boolean, default: false }
  },
  emits: [
    'update:modelValue',
    'file-change',
    'file-remove',
    'exceed',
    'download-template',
    'upload-one',
    'upload-all'
  ],
  data() {
    return {
      activeTab: 'monthly'
    }
  }
}
</script>

<style scoped>
.dlg-lead {
  margin: 0 0 8px;
  font-size: 13px;
  color: #606266;
  line-height: 1.45;
}
.tab-label {
  margin-right: 6px;
}
.tab-badge {
  vertical-align: middle;
}
.tab-desc {
  margin: 0 0 12px;
  font-size: 12px;
  color: #909399;
  line-height: 1.45;
}
.pva-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  max-height: 52vh;
  overflow-y: auto;
  padding-right: 4px;
}
.pva-card {
  border: 1px solid #e6edf5;
  border-radius: 10px;
}
.card-topline {
  display: flex;
  align-items: center;
  gap: 8px;
}
.card-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #409eff;
}
.card-yearly .card-dot {
  background: #e6a23c;
}
.card-once .card-dot {
  background: #67c23a;
}
.card-monthly :deep(.el-card__body) {
  border-top: 2px solid rgba(64, 158, 255, .45);
}
.card-yearly :deep(.el-card__body) {
  border-top: 2px solid rgba(230, 162, 60, .5);
}
.card-once :deep(.el-card__body) {
  border-top: 2px solid rgba(103, 194, 58, .5);
}
.card-title {
  font-size: 15px;
  font-weight: 650;
}
.card-hint {
  margin: 6px 0 10px;
  font-size: 11px;
  color: #909399;
  line-height: 1.4;
  max-height: 3.2em;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
}
.card-file-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}
.card-actions {
  margin-top: 8px;
}
.card-result {
  margin-top: 8px;
  font-size: 12px;
  color: #67c23a;
}
.card-error {
  margin-top: 8px;
  font-size: 12px;
  color: #f56c6c;
}
.dlg-footer-row {
  display: flex;
  justify-content: flex-end;
}
@media (max-width: 760px) {
  .pva-grid {
    grid-template-columns: 1fr;
  }
}
</style>
