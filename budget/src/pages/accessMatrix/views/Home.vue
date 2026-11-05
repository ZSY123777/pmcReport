<template>
  <FileVaultAuthShell
    class="am-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="权限矩阵"
    login-title="权限矩阵登录"
    :show-header="showLocalHeader"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="am-root">
      <div v-if="!authenticated" class="am-placeholder" />
      <div v-else-if="forbidden" class="am-forbidden">无权访问</div>
      <div v-else class="am-panel">
        <AccessMatrixPanel />
      </div>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { ref } from 'vue'
import { FileVaultAuthShell, isManager, isEmbedInParentFrame } from '@fileVaultAuth'
import { AccessMatrixPanel } from '@userManage'

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const forbidden = ref(false)
const showLocalHeader = !isEmbedInParentFrame()

async function onAuthReady() {
  const ok = !!(authIsManager.value || isManager())
  forbidden.value = !ok
}
</script>

<style scoped>
.am-root {
  --am-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --am-paper: #f5f0e6;
  --am-surface: #fffdf8;
  --am-text: #2c2820;
  --am-border: #e6ddd0;
  --am-primary: #b8956a;

  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: var(--am-font);
  color: var(--am-text);
  background: var(--am-paper);
  padding: 10px 12px 12px;
  box-sizing: border-box;
}
.am-placeholder { flex: 1; }
.am-forbidden {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #9a9286;
  font-size: 14px;
}
.am-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--am-surface);
  border: 1px solid var(--am-border);
  padding: 10px 12px;
  overflow: hidden;
}
</style>

<style>
.am-paper-theme.fv-auth-shell-page,
.am-paper-theme .fv-auth-shell,
.am-paper-theme .fv-auth-shell-body {
  background: #f5f0e6 !important;
}
.am-paper-theme .page-header {
  background: #fffdf8;
  border-bottom: 1px solid #e6ddd0;
  min-height: 0;
  padding: 4px 12px;
}
.am-paper-theme .page-header .title {
  color: #2c2820;
  border-left: 3px solid #b8956a !important;
  font-size: 14px;
  font-weight: 650;
  padding-left: 8px;
}
</style>
