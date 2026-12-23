<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    title="宏注入"
    :show-header="false"
  >
    <div class="ops-page macro-inject-page">
      <div v-if="!authenticated" class="ops-gate">
        <h2>请先登录</h2>
      </div>

      <div v-else-if="checkingAccess" class="ops-empty-card">加载中…</div>

      <div v-else-if="noPermission" class="ops-gate">
        <h2>无权访问</h2>
      </div>

      <template v-else>
        <header class="ops-header">
          <div class="ops-header__title">
            <h1>宏注入</h1>
          </div>
        </header>

        <section class="mi-board">
          <p v-if="feishuInApp" class="mi-banner mi-banner--warn">
            请用系统浏览器打开后再上传
            <el-button type="primary" link :loading="openingBrowser" @click="openInBrowser">打开</el-button>
          </p>

          <div v-if="loadingPacks" class="mi-status">加载中…</div>
          <div v-else-if="!packs.length" class="mi-status">暂无宏</div>

          <template v-else>
            <div class="mi-pack-list" role="listbox" aria-label="选择宏">
              <button
                v-for="pack in packs"
                :key="pack.id"
                type="button"
                class="mi-pack"
                :class="{ 'is-selected': selectedId === pack.id }"
                role="option"
                :aria-selected="selectedId === pack.id"
                :disabled="injecting"
                @click="selectedId = pack.id"
              >
                <span class="mi-pack__mark" aria-hidden="true" />
                <span class="mi-pack__title">{{ pack.title }}</span>
              </button>
            </div>

            <el-upload
              class="mi-drop"
              :class="{ 'is-busy': injecting, 'is-disabled': feishuInApp || !selectedId }"
              drag
              :show-file-list="false"
              :before-upload="beforeUpload"
              accept=".xlsx,.xlsm"
              :disabled="injecting || feishuInApp || !selectedId"
            >
              <div class="mi-drop__inner">
                <el-button
                  type="primary"
                  size="large"
                  :loading="injecting"
                  :disabled="feishuInApp || !selectedId"
                >
                  {{ injecting ? '注入中…' : '注入' }}
                </el-button>
                <span class="mi-drop__ext">xlsx / xlsm</span>
              </div>
            </el-upload>
          </template>

          <p v-if="errorText" class="mi-banner mi-banner--err">{{ errorText }}</p>
          <p v-if="successText" class="mi-banner mi-banner--ok">{{ successText }}</p>
        </section>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { FileVaultAuthShell, isManager as readIsManager } from '@fileVaultAuth'
import {
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../../utils/feishuInAppBrowser'
import { fetchVisiblePages, injectMacro, listMacroPacks } from '../api/macroInject'

const PAGE_KEY = 'macroInject'

const authenticated = ref(false)
const checkingAccess = ref(false)
const noPermission = ref(false)
const loadingPacks = ref(false)
const packs = ref([])
const selectedId = ref('')
const injecting = ref(false)
const errorText = ref('')
const successText = ref('')
const feishuInApp = isFeishuInAppBrowser()
const openingBrowser = ref(false)

async function refreshAccess() {
  if (!authenticated.value) {
    noPermission.value = false
    packs.value = []
    return
  }
  checkingAccess.value = true
  errorText.value = ''
  try {
    const visible = await fetchVisiblePages()
    const keys = Array.isArray(visible?.pageKeys) ? visible.pageKeys.map(String) : []
    const manager = !!(visible?.isManager ?? readIsManager())
    noPermission.value = !(manager || keys.includes(PAGE_KEY))
    if (!noPermission.value) {
      await loadPacks()
    }
  } catch (e) {
    noPermission.value = true
    errorText.value = e?.message || '加载失败'
  } finally {
    checkingAccess.value = false
  }
}

async function loadPacks() {
  loadingPacks.value = true
  try {
    const list = await listMacroPacks()
    packs.value = Array.isArray(list) ? list : []
    if (!selectedId.value && packs.value.length) {
      selectedId.value = packs.value[0].id
    }
  } catch (e) {
    packs.value = []
    const msg = e?.response?.data?.message || e?.message || '加载失败'
    if (String(msg).includes('无权')) {
      noPermission.value = true
    } else {
      errorText.value = msg
    }
  } finally {
    loadingPacks.value = false
  }
}

function beforeUpload(file) {
  runInject(file)
  return false
}

async function runInject(file) {
  if (!file || !selectedId.value) return
  const name = String(file.name || '')
  if (!/\.(xlsx|xlsm)$/i.test(name)) {
    errorText.value = '请选择 Excel'
    return
  }
  injecting.value = true
  errorText.value = ''
  successText.value = ''
  try {
    const base = name.replace(/\.(xlsx|xlsm)$/i, '') || '宏注入'
    const saved = await injectMacro(file, selectedId.value, `${base}.xlsm`)
    successText.value = `已下载 ${saved}`
  } catch (e) {
    errorText.value = e?.message || '注入失败'
  } finally {
    injecting.value = false
  }
}

async function openInBrowser() {
  openingBrowser.value = true
  try {
    await feishuRedirectUploadToSystemBrowser()
  } finally {
    openingBrowser.value = false
  }
}

watch(authenticated, () => {
  refreshAccess()
})

onMounted(() => {
  if (authenticated.value) refreshAccess()
})
</script>

<style scoped>
.macro-inject-page {
  overflow: auto;
}

.mi-board {
  display: flex;
  flex-direction: column;
  gap: 16px;
  flex: 1;
  min-height: 0;
  background: var(--ops-surface);
  border: 1px solid var(--ops-border);
  border-radius: var(--ops-radius);
  box-shadow: var(--ops-shadow);
  padding: 20px;
}

.mi-pack-list {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.mi-pack {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 196px;
  min-height: 64px;
  padding: 14px 18px 14px 16px;
  border: 1px solid var(--ops-border);
  border-radius: var(--ops-radius);
  background: #f7fafc;
  color: var(--ops-text);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease, box-shadow 0.15s ease;
}

.mi-pack__mark {
  width: 10px;
  height: 10px;
  border: 2px solid #b7c7d8;
  border-radius: 50%;
  flex-shrink: 0;
}

.mi-pack__title {
  font-size: 15px;
  font-weight: 650;
  line-height: 1.3;
}

.mi-pack:hover:not(:disabled) {
  border-color: #9fb4c8;
  background: #fff;
}

.mi-pack.is-selected {
  border-color: var(--ops-primary);
  background: var(--ops-primary-soft);
  color: var(--ops-primary);
  box-shadow: 0 0 0 1px var(--ops-primary);
}

.mi-pack.is-selected .mi-pack__mark {
  border-color: var(--ops-primary);
  background: var(--ops-primary);
}

.mi-pack:disabled {
  cursor: default;
  opacity: 0.7;
}

.mi-pack:focus-visible {
  outline: 2px solid var(--ops-primary);
  outline-offset: 2px;
}

.mi-drop {
  width: 100%;
}

.mi-drop :deep(.el-upload),
.mi-drop :deep(.el-upload-dragger) {
  width: 100%;
}

.mi-drop :deep(.el-upload-dragger) {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 220px;
  padding: 36px 20px;
  border: 1px dashed #b7c7d8;
  border-radius: var(--ops-radius);
  background: linear-gradient(180deg, #fbfcfe 0%, #f4f7fb 100%);
}

.mi-drop :deep(.el-upload-dragger:hover) {
  border-color: var(--ops-primary);
  background: #f5f9fc;
}

.mi-drop.is-busy :deep(.el-upload-dragger),
.mi-drop.is-disabled :deep(.el-upload-dragger) {
  background: #f7f9fb;
}

.mi-drop__inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14px;
}

.mi-drop :deep(.el-button) {
  min-width: 128px;
  height: 40px;
  font-size: 15px;
  font-weight: 600;
}

.mi-drop__ext {
  display: inline-flex;
  align-items: center;
  padding: 3px 10px;
  border: 1px solid var(--ops-border);
  border-radius: var(--ops-radius-sm);
  background: #fff;
  color: var(--ops-text-muted);
  font-family: var(--ops-font-mono);
  font-size: 12px;
}

.mi-status {
  color: var(--ops-text-muted);
  font-size: 13px;
}

.mi-banner {
  margin: 0;
  padding: 10px 12px;
  border-radius: var(--ops-radius-sm);
  font-size: 13px;
  line-height: 1.5;
}

.mi-banner--warn {
  background: var(--ops-warning-soft);
  color: var(--ops-warning);
}

.mi-banner--err {
  background: var(--ops-danger-soft);
  color: var(--ops-danger);
}

.mi-banner--ok {
  background: var(--ops-success-soft);
  color: var(--ops-success);
}

@media (max-width: 640px) {
  .mi-pack {
    width: 100%;
  }
}
</style>
