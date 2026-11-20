<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="组织人才盘点"
    login-title="组织人才盘点登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="tr-root">
      <div v-if="!authenticated" class="tr-placeholder" />
      <header v-else class="tr-topbar">
        <div class="tr-topbar-left">
          <h1 class="tr-title">组织人才盘点</h1>
          <span class="tr-sub">上传 PPT 后在线逐页查看，最多保留 30 份</span>
        </div>
      </header>
      <TalentPptPanel v-if="authenticated" class="tr-body" />
    </div>
  </FileVaultAuthShell>
</template>

<script>
import { FileVaultAuthShell, isManager as readIsManager } from '@fileVaultAuth'
import TalentPptPanel from '../components/TalentPptPanel.vue'

export default {
  name: 'TalentReviewHome',
  components: { FileVaultAuthShell, TalentPptPanel },
  data() {
    return {
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      loadedOnce: false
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
      this.loadedOnce = true
    },
    onAuthReady(payload) {
      this.authUsername = payload?.username || this.authUsername
      this.authIsManager = !!(payload?.isManager ?? readIsManager())
      this.loadedOnce = true
    }
  }
}
</script>

<style scoped>
.tr-root {
  display: flex; flex-direction: column;
  /* 页面在 iframe 内跑：用 100% 撑满，vh 不可靠 */
  height: 100%; min-height: 0; flex: 1 1 auto;
  background: #f6f8fa;
}
.tr-placeholder { flex: 1; }
.tr-topbar {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  padding: 10px 18px; background: #fff; border-bottom: 1px solid #e3e9ee;
  flex-shrink: 0;
}
.tr-topbar-left { display: flex; align-items: baseline; gap: 10px; min-width: 0; }
.tr-title { margin: 0; font-size: 15px; font-weight: 700; color: #2f4a5a; }
.tr-sub { font-size: 12px; color: #a0aeb8; }
/* 面板占满剩余高度：左右分栏由组件内部 .tp-root 决定，这里只给高度 */
.tr-body { flex: 1 1 auto; min-height: 0; min-width: 0; }
</style>
