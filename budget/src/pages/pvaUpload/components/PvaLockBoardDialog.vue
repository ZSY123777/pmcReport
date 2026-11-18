<template>
  <el-dialog
    :model-value="modelValue"
    title="季度报告锁板"
    width="720px"
    align-center
    class="pva-upload-dialog"
    @update:model-value="$emit('update:modelValue', $event)"
    @opened="$emit('opened')"
  >
    <p class="dlg-lead">选定各按月表均有数据的 VersionNo，校验通过后可生成 Y26 季度汇总。</p>
    <section v-if="backendOk" class="lock-body" :class="{ 'lock-body--warn': !lockPreview.canLock && lockPreview.message }">
      <div class="field lock-board-head">
        <span class="label">锁板版本</span>
        <el-select
          :model-value="lockBoardVersion"
          filterable
          clearable
          :placeholder="lockVersionOptions.length ? '选择 YYYYMM' : '无共有版本'"
          size="small"
          style="width: 148px"
          :disabled="!lockVersionOptions.length"
          @update:model-value="onVersionChange"
        >
          <el-option v-for="v in lockVersionOptions" :key="v" :label="v" :value="v" />
        </el-select>
      </div>
      <p class="hint block-hint">下拉仅列出锁板校验涉及的全部按月表都有数据的 VersionNo。</p>
      <p v-if="lockPreview.message" class="lock-warn-text" :class="{ 'lock-ok-text': lockPreview.canLock }">
        {{ lockPreview.message }}
      </p>
      <table v-if="(lockPreview.tables || []).length && lockBoardVersion" class="lock-board-table">
        <thead>
          <tr>
            <th>按月表</th>
            <th>库内最新</th>
            <th>VersionNo={{ lockBoardVersion }}</th>
            <th>行数</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, idx) in lockPreview.tables" :key="idx" :class="{ 'lock-row-bad': !row.ok }">
            <td>{{ row.label }}</td>
            <td>{{ row.maxVersion || '—' }}</td>
            <td>{{ row.resolvedVersion || '—' }}</td>
            <td>{{ row.rowsAtMonth ?? 0 }}</td>
          </tr>
        </tbody>
      </table>
      <div class="lock-actions">
        <el-button
          type="warning"
          :disabled="!lockPreview.canLock || !lockBoardVersion"
          :loading="lockBoardLoading"
          @click="$emit('lock')"
        >
          {{ lockBoardLoading ? '锁板中…' : '锁板（生成 Y26 季度汇总）' }}
        </el-button>
      </div>
    </section>
    <el-alert v-else type="warning" :closable="false" show-icon title="pva-service 未连接，无法锁板" />
  </el-dialog>
</template>

<script>
export default {
  name: 'PvaLockBoardDialog',
  props: {
    modelValue: { type: Boolean, default: false },
    backendOk: { type: Boolean, default: false },
    lockPreview: { type: Object, default: () => ({}) },
    lockBoardVersion: { type: String, default: '' },
    lockVersionOptions: { type: Array, default: () => [] },
    lockBoardLoading: { type: Boolean, default: false }
  },
  emits: ['update:modelValue', 'update:lockBoardVersion', 'version-change', 'lock', 'opened'],
  methods: {
    onVersionChange(v) {
      this.$emit('update:lockBoardVersion', v)
      this.$emit('version-change')
    }
  }
}
</script>

<style scoped>
.dlg-lead {
  margin: 0 0 14px;
  font-size: 13px;
  color: #606266;
  line-height: 1.5;
}
.lock-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.field {
  display: flex;
  align-items: center;
  gap: 8px;
}
.label {
  font-size: 13px;
  color: #606266;
}
.hint {
  font-size: 12px;
  color: #909399;
}
.block-hint {
  margin: 0;
}
.lock-warn-text {
  margin: 0;
  font-size: 13px;
  line-height: 1.5;
  color: #e6a23c;
}
.lock-ok-text {
  color: #67c23a;
}
.lock-board-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}
.lock-board-table th,
.lock-board-table td {
  border: 1px solid #ebeef5;
  padding: 6px 8px;
  text-align: left;
}
.lock-board-table th {
  background: #f5f7fa;
  color: #606266;
}
.lock-board-table tr.lock-row-bad td {
  color: #e6a23c;
}
.lock-actions {
  margin-top: 4px;
}
</style>
