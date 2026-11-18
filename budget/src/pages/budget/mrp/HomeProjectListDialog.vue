<template>
  <el-dialog
    v-model="visible"
    title="项目清单"
    width="min(920px, 92vw)"
    append-to-body
    destroy-on-close
    class="home-pl-dialog"
    @closed="$emit('closed')"
  >
    <div class="home-pl-dialog-toolbar">
      <el-input
        v-model="keyword"
        clearable
        size="default"
        placeholder="搜索项目号 / 名称 / MC / PC / 产品组"
        class="home-pl-dialog-search"
      />
      <span class="home-pl-dialog-meta">{{ filtered.length }} 条</span>
    </div>
    <el-table
      v-loading="loading"
      :data="filtered"
      height="min(420px, 55vh)"
      stripe
      size="small"
      empty-text="暂无项目"
    >
      <el-table-column prop="ProjectNo" label="项目号" min-width="100" show-overflow-tooltip />
      <el-table-column prop="ProjectName" label="项目名称" min-width="160" show-overflow-tooltip />
      <el-table-column prop="Mc" label="MC" width="88" show-overflow-tooltip />
      <el-table-column prop="Pc" label="PC" width="88" show-overflow-tooltip />
      <el-table-column prop="ProductGroup4" label="产品组4" width="88" show-overflow-tooltip />
      <el-table-column prop="Status2" label="状态2" width="72" show-overflow-tooltip />
      <el-table-column prop="Phase" label="阶段" width="80" show-overflow-tooltip />
      <el-table-column prop="TransferStatus" label="转产状态" width="88" show-overflow-tooltip />
      <el-table-column prop="CreateTime" label="创建时间" width="108" show-overflow-tooltip />
    </el-table>
  </el-dialog>
</template>

<script>
export default {
  name: 'HomeProjectListDialog',
  props: {
    modelValue: { type: Boolean, default: false },
    rows: { type: Array, default: () => [] },
    loading: { type: Boolean, default: false }
  },
  emits: ['update:modelValue', 'closed'],
  data() {
    return { keyword: '' }
  },
  computed: {
    visible: {
      get() {
        return this.modelValue
      },
      set(v) {
        this.$emit('update:modelValue', v)
      }
    },
    filtered() {
      const q = this.keyword.trim().toLowerCase()
      const list = Array.isArray(this.rows) ? this.rows : []
      if (!q) return list
      return list.filter((row) => {
        const blob = [
          row.ProjectNo,
          row.ProjectName,
          row.ProjectNameMerged,
          row.Mc,
          row.Pc,
          row.ProductGroup4,
          row.Phase,
          row.Status2,
          row.TransferStatus
        ]
          .map((v) => String(v || '').toLowerCase())
          .join(' ')
        return blob.includes(q)
      })
    }
  }
}
</script>

<style scoped>
.home-pl-dialog-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}
.home-pl-dialog-search {
  flex: 1;
  max-width: 400px;
}
.home-pl-dialog-meta {
  font-size: 13px;
  color: #8a9bab;
  margin-left: auto;
}
</style>
