<template>
  <el-dialog
    :model-value="modelValue"
    title="库内版本"
    width="880px"
    align-center
    class="pva-upload-dialog"
    @update:model-value="$emit('update:modelValue', $event)"
    @opened="$emit('opened')"
  >
    <div class="stats-header">
      <span>共 <b>{{ stats.length }}</b> 张业务表</span>
      <el-button size="small" text type="primary" :loading="refreshing" @click="$emit('refresh')">刷新统计</el-button>
    </div>

    <div v-if="!stats.length" class="stats-empty">暂无统计，请先连接 pva-service 或导入数据。</div>

    <template v-else>
      <div v-for="block in groupedStats" :key="block.key" class="stats-block">
        <div class="stats-block-title">
          <span class="dot" :class="'dot-' + block.key"></span>
          {{ block.label }}
          <span class="stats-block-count">{{ block.rows.length }} 表</span>
        </div>
        <el-table :data="block.rows" size="small" border stripe class="stats-table">
          <el-table-column prop="label" label="表" width="128" show-overflow-tooltip />
          <el-table-column prop="totalRows" label="总行数" width="88" align="right">
            <template #default="{ row }">
              <span :class="{ 'num-zero': !row.totalRows }">{{ row.totalRows ?? 0 }}</span>
            </template>
          </el-table-column>
          <el-table-column label="版本 / 数据" min-width="200">
            <template #default="{ row }">
              <span v-if="row.error" class="stats-warn">{{ row.error }}</span>
              <span v-else-if="!row.useVersionNo" class="ver-plain">
                {{ row.totalRows ? `整表 · ${row.totalRows} 行` : '暂无数据' }}
              </span>
              <div v-else-if="!row.versions || !row.versions.length" class="ver-plain">暂无数据</div>
              <div v-else class="ver-chips">
                <el-tag
                  v-for="v in row.versions.slice(0, 6)"
                  :key="v.versionNo"
                  size="small"
                  effect="plain"
                  class="ver-chip"
                >
                  {{ v.versionNo }} · {{ v.rowCnt }}
                </el-tag>
                <span v-if="row.versions.length > 6" class="ver-more">+{{ row.versions.length - 6 }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="导出" width="220" align="center">
            <template #default="{ row }">
              <div class="stats-export">
                <el-select
                  v-if="row.useVersionNo && row.versions && row.versions.length"
                  :model-value="row.exportVersion"
                  size="small"
                  placeholder="版本"
                  style="width: 108px"
                  @update:model-value="(v) => $emit('export-version', row, v)"
                >
                  <el-option
                    v-for="v in row.versions"
                    :key="v.versionNo"
                    :label="v.versionNo"
                    :value="v.versionNo"
                  />
                </el-select>
                <span v-else class="stats-export-hint">{{ row.useVersionNo ? '无版本' : '全部' }}</span>
                <el-button
                  type="primary"
                  size="small"
                  :loading="row.exporting"
                  :disabled="!row.totalRows || (row.useVersionNo && !row.exportVersion)"
                  @click="$emit('export', row)"
                >
                  导出
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </template>
  </el-dialog>
</template>

<script>
export default {
  name: 'PvaStatsDialog',
  props: {
    modelValue: { type: Boolean, default: false },
    stats: { type: Array, default: () => [] },
    refreshing: { type: Boolean, default: false }
  },
  emits: ['update:modelValue', 'opened', 'refresh', 'export', 'export-version'],
  computed: {
    groupedStats() {
      const order = [
        { key: 'monthly', label: '按月维护' },
        { key: 'yearly', label: '年度维护' },
        { key: 'once', label: '一次性维护' }
      ]
      return order.map((def) => ({
        ...def,
        rows: this.stats.filter((r) => r.maintain === def.key)
      })).filter((b) => b.rows.length)
    }
  }
}
</script>

<style scoped>
.stats-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
  font-size: 13px;
  color: #606266;
}
.stats-header b {
  color: #303133;
}
.stats-empty {
  text-align: center;
  padding: 28px;
  color: #909399;
  font-size: 13px;
}
.stats-block {
  margin-bottom: 18px;
}
.stats-block:last-child {
  margin-bottom: 0;
}
.stats-block-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: #25364d;
  margin-bottom: 8px;
}
.stats-block-count {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
}
.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}
.dot-monthly {
  background: #409eff;
}
.dot-yearly {
  background: #e6a23c;
}
.dot-once {
  background: #67c23a;
}
.stats-table {
  border-radius: 8px;
  overflow: hidden;
}
.ver-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
}
.ver-chip {
  margin: 0;
}
.ver-more {
  font-size: 11px;
  color: #909399;
}
.ver-plain {
  font-size: 12px;
  color: #606266;
}
.num-zero {
  color: #c0c4cc;
}
.stats-export {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
}
.stats-export-hint {
  color: #909399;
  font-size: 12px;
}
.stats-warn {
  color: #e6a23c;
  font-size: 12px;
}
</style>
