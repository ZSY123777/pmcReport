<template>
  <div
    v-if="visible"
    class="mps-feishu-upload-guard"
    :class="{ 'is-compact': compact }"
    role="alert"
  >
    <p class="mps-feishu-upload-guard__text">
      本地 Excel 本身是公司加密文件：Chrome/Edge 上传时系统会自动解密，飞书内置浏览器不会。
      无法把内置「变成」上传浏览器，请外开系统浏览器再上传。本页上传已禁用；下方可选直达上传口。
    </p>
    <div v-if="!compact" class="mps-feishu-upload-guard__targets" role="group" aria-label="外开直达上传口">
      <button
        v-for="item in MPS_UPLOAD_TARGETS"
        :key="item.key"
        type="button"
        class="mps-feishu-upload-guard__chip"
        :class="{ 'is-active': selectedTarget === item.key }"
        :disabled="busy"
        @click="selectedTarget = item.key"
      >
        {{ item.label }}
      </button>
    </div>
    <div class="mps-feishu-upload-guard__actions">
      <button
        type="button"
        class="paper-btn paper-btn--primary"
        :disabled="busy"
        @click="onCopy"
      >
        {{ copied ? '已复制' : '复制上传链接' }}
      </button>
      <button
        type="button"
        class="paper-btn paper-btn--ghost"
        :disabled="busy"
        @click="onOpen"
      >
        用系统浏览器打开
      </button>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  MPS_UPLOAD_TARGETS,
  buildPageUrlForUploadTarget,
  copyPageUrlForExternalBrowser,
  normalizeMpsUploadTarget,
  tryOpenInSystemBrowser
} from '../../../utils/feishuInAppBrowser'

const props = defineProps({
  visible: { type: Boolean, default: false },
  compact: { type: Boolean, default: false },
  /** public | master | mine | edited */
  uploadTarget: { type: String, default: 'mine' }
})

const busy = ref(false)
const copied = ref(false)
const selectedTarget = ref(normalizeMpsUploadTarget(props.uploadTarget) || 'mine')
let copiedTimer = 0

watch(
  () => props.uploadTarget,
  (value) => {
    const next = normalizeMpsUploadTarget(value)
    if (next) selectedTarget.value = next
  }
)

const deepLinkUrl = computed(() => buildPageUrlForUploadTarget(selectedTarget.value))

async function onCopy() {
  busy.value = true
  try {
    await copyPageUrlForExternalBrowser(deepLinkUrl.value)
    copied.value = true
    window.clearTimeout(copiedTimer)
    copiedTimer = window.setTimeout(() => {
      copied.value = false
    }, 2000)
    ElMessage.success('上传直达链接已复制，请粘贴到 Chrome / Edge 打开')
  } catch (error) {
    ElMessage.error(error?.message || '复制失败，请手动复制地址栏链接')
  } finally {
    busy.value = false
  }
}

async function onOpen() {
  busy.value = true
  try {
    const url = deepLinkUrl.value
    const result = tryOpenInSystemBrowser(url)
    if (result.opened) {
      ElMessage.info('若仍停在飞书内，请点「复制上传链接」粘贴到 Chrome / Edge')
    } else {
      await copyPageUrlForExternalBrowser(url)
      copied.value = true
      ElMessage.warning('无法直接外开，上传直达链接已复制，请粘贴到 Chrome / Edge')
    }
  } catch (error) {
    ElMessage.error(error?.message || '外开失败，请手动用 Chrome / Edge 打开本页')
  } finally {
    busy.value = false
  }
}
</script>

<style scoped>
.mps-feishu-upload-guard {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
  margin: 0 0 12px;
  padding: 10px 12px;
  border: 1px solid #f0c36d;
  border-radius: 8px;
  background: #fff8e8;
  color: #6b4e16;
}

.mps-feishu-upload-guard.is-compact {
  margin: 0 0 10px;
  padding: 8px 10px;
}

.mps-feishu-upload-guard__text {
  flex: 1 1 100%;
  margin: 0;
  font-size: 13px;
  line-height: 1.45;
}

.mps-feishu-upload-guard__targets {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  flex: 1 1 100%;
}

.mps-feishu-upload-guard__chip {
  border: 1px solid #e0c080;
  background: #fff;
  color: #6b4e16;
  border-radius: 999px;
  padding: 2px 10px;
  font-size: 12px;
  line-height: 1.6;
  cursor: pointer;
}

.mps-feishu-upload-guard__chip.is-active {
  border-color: #c9891a;
  background: #ffe6b0;
  font-weight: 600;
}

.mps-feishu-upload-guard__chip:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.mps-feishu-upload-guard__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  flex: 0 0 auto;
}
</style>
