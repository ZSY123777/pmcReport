<template>
  <el-dialog
    :model-value="modelValue"
    title="权限释放"
    width="520px"
    align-center
    class="pva-upload-dialog"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <p class="dlg-lead">名单内用户可查看全部 MC 项目；未在名单内仅能看到项目清单中 MC 为自己用户名的项目。</p>
    <div class="dlg-body">
      <div class="dlg-meta">
        <span class="dlg-count">{{ viewAllUsers.length }} 人已授权</span>
      </div>
      <div class="view-all-body">
        <el-tag
          v-for="name in viewAllUsers"
          :key="name"
          class="view-all-tag"
          :closable="viewAllCanEdit && name !== currentMcName"
          @close="$emit('remove', name)"
        >
          {{ name }}
        </el-tag>
        <div v-if="viewAllCanEdit" class="view-all-add">
          <el-select
            :model-value="viewAllAddName"
            filterable
            allow-create
            default-first-option
            clearable
            size="small"
            placeholder="选择或输入用户名"
            style="width: 220px"
            @update:model-value="$emit('update:viewAllAddName', $event)"
          >
            <el-option v-for="name in viewAllCandidates" :key="name" :label="name" :value="name" />
          </el-select>
          <el-button type="primary" size="small" :loading="viewAllSaving" @click="$emit('add')">加入</el-button>
        </div>
        <p v-else class="view-all-tip">你当前只能看自己的项目。需要看全部时，让已授权的人把你加进这份名单。</p>
      </div>
    </div>
  </el-dialog>
</template>

<script>
export default {
  name: 'PvaViewAllAccessDialog',
  props: {
    modelValue: { type: Boolean, default: false },
    viewAllUsers: { type: Array, default: () => [] },
    viewAllCandidates: { type: Array, default: () => [] },
    viewAllCanEdit: { type: Boolean, default: false },
    viewAllAddName: { type: String, default: '' },
    viewAllSaving: { type: Boolean, default: false },
    currentMcName: { type: String, default: '' }
  },
  emits: ['update:modelValue', 'update:viewAllAddName', 'add', 'remove']
}
</script>

<style scoped>
.dlg-lead {
  margin: 0 0 12px;
  font-size: 13px;
  color: #606266;
  line-height: 1.5;
}
.dlg-meta {
  margin-bottom: 10px;
}
.dlg-count {
  font-size: 12px;
  color: #909399;
  background: #f4f6f8;
  padding: 4px 10px;
  border-radius: 20px;
}
.view-all-body {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.view-all-tag {
  margin: 0;
}
.view-all-add {
  display: flex;
  gap: 8px;
  align-items: center;
}
.view-all-tip {
  margin: 0;
  font-size: 13px;
  color: #909399;
}
</style>
