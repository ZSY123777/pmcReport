<template>
  <el-upload
    v-if="!inFeishu"
    :show-file-list="false"
    accept=".xlsx,.xlsm,.xls"
    :auto-upload="false"
    :disabled="busy"
    :on-change="onFileChange"
  >
    <el-button type="warning" plain :loading="importing" :disabled="busy && !importing">
      {{ label }}
    </el-button>
  </el-upload>

  <el-tooltip
    v-else
    placement="bottom"
    :show-after="200"
    content="本地 Excel 是公司加密文件，飞书内置浏览器读不到明文。点这里用系统浏览器打开本页后再导入"
  >
    <el-button
      type="warning"
      plain
      :loading="opening"
      :disabled="busy && !opening"
      class="pva-feishu-import-btn"
      @click="openInSystemBrowser"
    >
      {{ label }}（用浏览器打开）
    </el-button>
  </el-tooltip>
</template>

<script>
import { ElMessage } from 'element-plus'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  copyPageUrlForExternalBrowser,
  isFeishuInAppBrowser,
  tryOpenInSystemBrowser,
  withFeishuJumpToBrowser
} from '../../utils/feishuInAppBrowser'

/**
 * Excel 导入入口。
 *
 * 公司 DLP 只对 Chrome/Edge 白名单进程透明解密；飞书内置 WebView 读到的还是密文，
 * 所以选文件必然失败。在飞书里把按钮改成「用系统浏览器打开本页」，
 * 跳到 Chrome/Edge 后同一页的导入就正常了。
 */
export default {
  name: 'PvaExcelImportButton',
  props: {
    /** 按钮文案，各页可覆写（默认「Excel 导入」） */
    label: { type: String, default: 'Excel 导入' },
    /** 页面正忙（导出/提交中）时禁用 */
    busy: { type: Boolean, default: false },
    importing: { type: Boolean, default: false },
    /** 导入失败时提示用的文案，各页可覆写 */
    feishuTip: { type: String, default: FEISHU_UPLOAD_BLOCK_TIP }
  },
  emits: ['import'],
  data() {
    return {
      inFeishu: false,
      opening: false
    }
  },
  mounted() {
    this.inFeishu = isFeishuInAppBrowser()
  },
  methods: {
    onFileChange(file) {
      this.$emit('import', file)
    },
    /**
     * 跳系统浏览器。优先官方 openSchema(external)，不行再退到带
     * lk_jump_to_browser 的链接；实在打不开就把链接复制到剪贴板。
     */
    async openInSystemBrowser() {
      this.opening = true
      try {
        const url = withFeishuJumpToBrowser(window.location.href)
        const result = tryOpenInSystemBrowser(url)
        if (result.opened) {
          ElMessage.success('已尝试用系统浏览器打开，请在浏览器里点「Excel 导入」')
          return
        }
        await copyPageUrlForExternalBrowser(url)
        ElMessage.warning('无法直接外开，本页链接已复制，请粘贴到 Chrome / Edge 打开后再导入')
      } catch (error) {
        ElMessage.error(error?.message || this.feishuTip)
      } finally {
        this.opening = false
      }
    }
  }
}
</script>

<style scoped>
.pva-feishu-import-btn {
  /* 飞书里按钮文案更长，避免和旁边按钮挤在一起 */
  white-space: nowrap;
}
</style>
