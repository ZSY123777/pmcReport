<template>
  <span class="feishu-upload-gate" :class="{ 'is-block': block }">
    <slot v-if="!inFeishu" />
    <el-tooltip
      v-else
      placement="bottom"
      :show-after="200"
      :content="tip"
    >
      <el-button
        :type="type"
        :size="size"
        :plain="plain"
        :loading="opening"
        :disabled="disabled && !opening"
        class="pva-feishu-import-btn"
        @click="openInSystemBrowser"
      >
        {{ jumpText }}
      </el-button>
    </el-tooltip>
  </span>
</template>

<script>
import { ElMessage } from 'element-plus'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../utils/feishuInAppBrowser'

/**
 * 上传入口外壳。飞书内置浏览器读到的是公司加密 Excel 密文，
 * 所以这里把选文件换成「用系统浏览器打开本页」，跳到 Chrome/Edge 后再上传。
 */
export default {
  name: 'FeishuUploadGate',
  props: {
    /** 原上传按钮文案，飞书里会自动加上「（用浏览器打开）」 */
    label: { type: String, default: '上传' },
    type: { type: String, default: 'primary' },
    size: { type: String, default: 'default' },
    plain: { type: Boolean, default: false },
    disabled: { type: Boolean, default: false },
    /** 拖拽区等整块上传口用 block，按钮换成整行 */
    block: { type: Boolean, default: false },
    tip: { type: String, default: FEISHU_UPLOAD_BLOCK_TIP }
  },
  data() {
    return {
      inFeishu: false,
      opening: false
    }
  },
  computed: {
    jumpText() {
      const base = String(this.label || '上传').trim() || '上传'
      return `${base}（用浏览器打开）`
    }
  },
  mounted() {
    this.inFeishu = isFeishuInAppBrowser()
  },
  methods: {
    async openInSystemBrowser() {
      this.opening = true
      try {
        const mode = await feishuRedirectUploadToSystemBrowser(window.location.href)
        if (mode === 'opened') {
          ElMessage.success('已尝试用系统浏览器打开，请在浏览器里选择文件并上传')
          return
        }
        if (mode === 'copied') {
          ElMessage.warning('无法直接外开，本页链接已复制，请粘贴到 Chrome / Edge 打开后再上传')
          return
        }
        ElMessage.error(this.tip)
      } catch (error) {
        ElMessage.error(error?.message || this.tip)
      } finally {
        this.opening = false
      }
    }
  }
}
</script>

<style scoped>
.feishu-upload-gate {
  display: inline-flex;
  align-items: center;
  vertical-align: middle;
}
.feishu-upload-gate.is-block {
  display: flex;
  width: 100%;
}
.feishu-upload-gate.is-block .pva-feishu-import-btn {
  width: 100%;
}
.pva-feishu-import-btn {
  white-space: nowrap;
}
</style>
