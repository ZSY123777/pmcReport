<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="系统开发进度汇总"
    login-title="系统开发进度汇总登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="sdp-root">
      <div v-if="!authenticated" class="sdp-placeholder" />
      <template v-else>
        <header class="sdp-topbar">
          <div class="sdp-topbar-left">
            <h1 class="sdp-title">系统开发进度汇总</h1>
            <span class="sdp-sub">飞书多维表格 · 使用当前浏览器已登录的飞书账号访问</span>
          </div>
          <div class="sdp-topbar-right">
            <el-button size="small" @click="reloadFrame">刷新</el-button>
          </div>
        </header>
        <div class="sdp-frame-wrap">
          <iframe
            :key="frameKey"
            class="sdp-frame"
            :src="bitableUrl"
            title="系统开发进度汇总"
            allow="clipboard-read; clipboard-write; fullscreen"
            referrerpolicy="strict-origin-when-cross-origin"
          />
        </div>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script>
import { FileVaultAuthShell, isManager as readIsManager } from '@fileVaultAuth'
import { SYS_DEV_PROGRESS_BITABLE_URL } from '../bitable'

export default {
  name: 'SysDevProgressHome',
  components: { FileVaultAuthShell },
  data() {
    return {
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      frameKey: 0,
      bitableUrl: SYS_DEV_PROGRESS_BITABLE_URL
    }
  },
  watch: {
    authenticated(ok) {
      if (ok) this.syncAuthFromSession()
    }
  },
  mounted() {
    if (this.authenticated) this.syncAuthFromSession()
  },
  methods: {
    syncAuthFromSession() {
      if (readIsManager()) this.authIsManager = true
    },
    onAuthReady(payload) {
      this.authUsername = payload?.username || this.authUsername
      this.authIsManager = !!(payload?.isManager ?? readIsManager())
    },
    reloadFrame() {
      this.frameKey += 1
    }
  }
}
</script>

<style scoped>
.sdp-root {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  flex: 1 1 auto;
  background: #f6f8fa;
}
.sdp-placeholder { flex: 1; }
.sdp-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 18px;
  background: #fff;
  border-bottom: 1px solid #e3e9ee;
  flex-shrink: 0;
}
.sdp-topbar-left { display: flex; align-items: baseline; gap: 10px; min-width: 0; }
.sdp-title { margin: 0; font-size: 15px; font-weight: 700; color: #2f4a5a; }
.sdp-sub { font-size: 12px; color: #a0aeb8; }
.sdp-topbar-right { display: flex; align-items: center; gap: 8px; flex-shrink: 0; }
.sdp-frame-wrap { flex: 1 1 auto; min-height: 0; background: #fff; }
.sdp-frame { width: 100%; height: 100%; border: none; display: block; }
</style>
