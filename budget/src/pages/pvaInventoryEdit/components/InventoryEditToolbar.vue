<template>
  <section class="inv-toolbar-card">
    <div class="inv-toolbar-left">
      <div class="inv-field">
        <span class="inv-field-label">版本</span>
        <el-select
          :model-value="versionNo"
          size="default"
          class="ver"
          placeholder="VersionNo"
          :disabled="pageBusy"
          @update:model-value="$emit('update:versionNo', $event)"
          @change="$emit('load')"
        >
          <el-option v-for="v in versionOptions" :key="v" :label="v" :value="v" />
        </el-select>
      </div>
      <div class="inv-field inv-field-grow">
        <span class="inv-field-label">搜索</span>
        <el-input
          :model-value="keyword"
          clearable
          size="default"
          placeholder="物料号 / 项目 / 仓库 / 提交人"
          class="search"
          :disabled="pageBusy"
          :prefix-icon="Search"
          @update:model-value="$emit('update:keyword', $event)"
        />
      </div>
      <el-button type="primary" :loading="loading" :disabled="pageBusy && !loading" @click="$emit('load')">
        刷新
      </el-button>
    </div>
    <div class="inv-toolbar-right">
      <el-button
        type="primary"
        plain
        :loading="exporting"
        :disabled="!hasRows || (pageBusy && !exporting)"
        @click="$emit('export')"
      >
        导出 Excel
      </el-button>
      <el-upload
        v-if="canEdit"
        :show-file-list="false"
        accept=".xlsx,.xlsm,.xls"
        :auto-upload="false"
        :disabled="pageBusy"
        :on-change="(file) => $emit('import', file)"
      >
        <el-button type="warning" plain :loading="importing" :disabled="pageBusy && !importing">
          Excel 导入
        </el-button>
      </el-upload>
      <el-button
        v-if="canEdit"
        type="success"
        plain
        :loading="submittingModified"
        :disabled="modifiedCount < 1 || (pageBusy && !submittingModified)"
        @click="$emit('submit-modified')"
      >
        提交修改
      </el-button>
      <el-button
        v-if="canEdit"
        type="success"
        :loading="markingAll"
        :disabled="!hasRows || (pageBusy && !markingAll)"
        @click="$emit('mark-all')"
      >
        提交全部
      </el-button>
    </div>
  </section>
</template>

<script>
import { Search } from '@element-plus/icons-vue'

export default {
  name: 'InventoryEditToolbar',
  props: {
    versionNo: { type: String, default: '' },
    versionOptions: { type: Array, default: () => [] },
    keyword: { type: String, default: '' },
    pageBusy: { type: Boolean, default: false },
    loading: { type: Boolean, default: false },
    exporting: { type: Boolean, default: false },
    importing: { type: Boolean, default: false },
    markingAll: { type: Boolean, default: false },
    submittingModified: { type: Boolean, default: false },
    modifiedCount: { type: Number, default: 0 },
    hasRows: { type: Boolean, default: false },
    canEdit: { type: Boolean, default: false }
  },
  emits: ['update:versionNo', 'update:keyword', 'load', 'export', 'import', 'submit-modified', 'mark-all'],
  data() {
    return { Search }
  }
}
</script>

<style scoped>
.inv-toolbar-card {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  padding: 12px 14px;
  border-radius: 12px;
  background: #fff;
  border: 1px solid #e3ebf3;
  box-shadow: 0 4px 14px rgba(31, 56, 88, 0.04);
  flex-shrink: 0;
}

.inv-toolbar-left,
.inv-toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.inv-field {
  display: flex;
  align-items: center;
  gap: 8px;
}

.inv-field-grow {
  flex: 1;
  min-width: 220px;
}

.inv-field-label {
  font-size: 14px;
  color: #7a8ea3;
  white-space: nowrap;
}

.search { width: min(420px, 42vw); }
.ver { width: 132px; }
</style>
