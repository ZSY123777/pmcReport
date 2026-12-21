<template>
  <el-dropdown trigger="click">
    <el-button size="small">
      <el-icon style="margin-right: 4px"><Setting /></el-icon>
      列设置
    </el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <div class="mrp-col-set">
          <el-checkbox-group v-model="checked">
            <el-checkbox v-for="c in columns" :key="c.prop" :label="c.prop">
              {{ c.label }}
            </el-checkbox>
          </el-checkbox-group>
        </div>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script>
import { Setting } from '@element-plus/icons-vue'

export default {
  name: 'MrpColumnSettings',
  components: { Setting },
  props: {
    columns: { type: Array, default: () => [] },
    modelValue: { type: Array, default: () => [] }
  },
  emits: ['update:modelValue'],
  computed: {
    checked: {
      get() {
        return this.modelValue
      },
      set(v) {
        this.$emit('update:modelValue', v)
      }
    }
  }
}
</script>