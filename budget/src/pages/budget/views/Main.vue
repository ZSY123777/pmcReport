<template>
  <div class="main-page">
    <div class="main-card" :class="{ 'is-locked': showAuthMask }">
      <div class="header">
        <div class="header-left">
          <h2 class="title">管理中心</h2>
          <p class="subtitle">统一入口 · 新标签打开 · 本地记住登录态</p>
        </div>
        <div v-if="!showAuthMask" class="header-right">
          <el-tag v-if="fileVaultSession.username" type="success" effect="plain">
            文件库：{{ fileVaultSession.username }}
          </el-tag>
          <el-button size="small" text type="danger" @click="lockCenter">锁定</el-button>
        </div>
      </div>

      <div class="tip-row">
        <el-tag type="info" effect="plain">点击模块在新标签页打开</el-tag>
        <el-tag v-if="fileVaultSession.loggedIn" type="success" effect="plain">文件库已登录（Cookie 会话）</el-tag>
      </div>

      <div v-for="group in moduleGroups" :key="group.title" class="module-group">
        <h3 class="group-title">{{ group.title }}</h3>
        <div class="button-grid">
          <el-button
            v-for="item in group.items"
            :key="item.path"
            :type="item.type"
            class="route-btn"
            :class="[`route-btn--${item.type}`, { 'route-btn--featured': item.featured }]"
            @click="openInNewTab(item.path)"
          >
            <div class="btn-top">
              <span class="btn-title">{{ item.desc }}</span>
              <el-tag v-if="item.badge" size="small" :type="item.badgeType || 'info'" effect="dark">{{ item.badge }}</el-tag>
            </div>
            <div class="btn-desc">{{ item.label }}</div>
            <div v-if="item.hint" class="btn-hint">{{ item.hint }}</div>
          </el-button>
        </div>
      </div>
    </div>

    <div v-if="showAuthMask" class="auth-mask">
      <div class="auth-dialog">
        <div class="auth-title">管理中心验证</div>
        <div class="auth-desc">请输入超级管理员密码（与文件库 admin 账号一致）</div>
        <el-input
          v-model="passwordInput"
          ref="passwordInputRef"
          type="password"
          show-password
          placeholder="admin123"
          @keyup.enter="confirmPassword"
        />
        <div v-if="authError" class="auth-error">{{ authError }}</div>
        <el-button type="primary" class="auth-btn" @click="confirmPassword">进入管理中心</el-button>
        <p class="auth-foot">验证通过后本机长期记住，无需每次输入</p>
      </div>
    </div>
  </div>
</template>

<script>
import { fetchCurrentUser, peekFileVaultSession } from '@fileVaultAuth'

const CENTER_UNLOCK_KEY = 'main-center-unlocked'
const CENTER_PASSWORD = 'admin123'

export default {
  name: 'Main',
  data() {
    return {
      showAuthMask: true,
      passwordInput: '',
      authError: '',
      fileVaultSession: { username: '', isManager: false, loggedIn: false },
      moduleGroups: [
        {
          title: '数据与计划',
          items: [
            { label: 'Budget 总览与数据管理', desc: '预算总览', path: '/budget/', type: 'primary' },
            { label: '物料总需求', desc: 'LPlan', path: '/lplan', type: 'success' },
            { label: '投产需求计划', desc: 'Demand Plan', path: '/demandPlan', type: 'warning' },
            { label: '外发泰国-台账', desc: 'OutTH', path: '/outTH', type: 'warning' },
            { label: '订单管理', desc: 'Order', path: '/order', type: 'success' },
            { label: '月度物料成本', desc: 'Material Cost', path: '/materialCost', type: 'primary' },
            {
              label: '按料号批量查询项目/制造商信息',
              desc: '料号查询',
              path: '/mtrPartQuery/',
              type: 'primary',
              hint: '支持粘贴料号或 Excel 导入，自动导出五列结果'
            }
          ]
        },
        {
          title: '脚本与工具',
          items: [
            { label: '瓶颈删除 T 周脚本', desc: 'Allocate', path: '/allocate', type: 'danger' },
            { label: '6.24 集成数据（公式版）', desc: '瓶颈集成', path: '/bottleneck', type: 'danger' },
            { label: '机种产销数据表', desc: '产销汇总 · 公式版/数据版', path: '/modelProdSales', type: 'danger' },
            { label: '替代料梳理脚本', desc: 'BOM Calc', path: '/bomCalc', type: 'info' },
            { label: 'GAP Swap', desc: '导入 Excel 对调', path: '/gapSwap', type: 'success' },
            {
              label: '按替代组展开「到料计划」到新 sheet',
              desc: '到料计划展开',
              path: '/arrivePlanFill/',
              type: 'success',
              hint: '上传看板 Excel，组内每个料号复制同一套到料计划周值'
            },
            {
              label: '批量拉取 Pit Time / Outbound · 导出 Excel',
              desc: '工单统计拉取',
              path: '/webFetch/',
              type: 'success',
              hint: '填 Cookies + 工单号，自动解析 FormID 并拉取'
            }
          ]
        },
        {
          title: '文件与版本',
          items: [
            {
              label: '宏代码 Excel 存档与版本',
              desc: '宏 Excel 版本库',
              path: '/scriptVault',
              type: 'info'
            },
            {
              label: '分类归档 · 覆盖留历史 · 登录态本地保存',
              desc: '文件库',
              path: '/fileVault/',
              type: 'info',
              featured: true,
              badge: '需登录',
              badgeType: 'warning',
              hint: '登录后 HttpOnly Cookie 保存会话，下次自动进入'
            }
          ]
        }
      ]
    }
  },
  mounted() {
    this.refreshFileVaultSession()
    if (localStorage.getItem(CENTER_UNLOCK_KEY) === '1') {
      this.showAuthMask = false
    }
    this.$nextTick(() => {
      if (this.showAuthMask && this.$refs.passwordInputRef?.focus) {
        this.$refs.passwordInputRef.focus()
      }
    })
  },
  methods: {
    applyFileVaultBadge() {
      const fvItem = this.moduleGroups[2].items.find((i) => i.path.includes('fileVault'))
      if (!fvItem) return
      if (this.fileVaultSession.loggedIn && this.fileVaultSession.username) {
        fvItem.badge = this.fileVaultSession.isManager ? '已登录·管理员' : '已登录'
        fvItem.badgeType = 'success'
        fvItem.hint = `${this.fileVaultSession.username} · Cookie 会话有效`
      } else {
        fvItem.badge = '需登录'
        fvItem.badgeType = 'warning'
        fvItem.hint = '登录后 HttpOnly Cookie 保存会话，下次自动进入'
      }
    },
    async refreshFileVaultSession() {
      // 先用本页 sessionStorage 快速展示；再调 /auth/me（读 HttpOnly Cookie，跨标签页有效）
      const peeked = peekFileVaultSession()
      this.fileVaultSession = {
        username: peeked.username,
        isManager: peeked.isManager,
        loggedIn: peeked.loggedIn
      }
      this.applyFileVaultBadge()
      try {
        const data = await fetchCurrentUser()
        this.fileVaultSession = {
          username: data.username || '',
          isManager: !!data.isManager,
          loggedIn: true
        }
      } catch {
        this.fileVaultSession = { username: '', isManager: false, loggedIn: false }
      }
      this.applyFileVaultBadge()
    },
    confirmPassword() {
      if (this.passwordInput === CENTER_PASSWORD) {
        this.authError = ''
        this.showAuthMask = false
        this.passwordInput = ''
        localStorage.setItem(CENTER_UNLOCK_KEY, '1')
        this.refreshFileVaultSession()
        return
      }
      this.authError = '密码错误'
    },
    lockCenter() {
      localStorage.removeItem(CENTER_UNLOCK_KEY)
      this.showAuthMask = true
      this.passwordInput = ''
      this.authError = ''
    },
    openInNewTab(path) {
      window.open(path, '_blank')
    }
  }
}
</script>

<style scoped>
.main-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #eef4ff 0%, #f7fbff 45%, #f5f7fa 100%);
  padding: 40px 24px;
  font-family: "Microsoft YaHei", "PingFang SC", "Hiragino Sans GB", "Helvetica Neue", Arial, sans-serif;
}

.main-card {
  margin: 0 auto;
  width: 100%;
  max-width: 1120px;
  background: #fff;
  border-radius: 16px;
  padding: 28px 30px 30px;
  box-shadow: 0 12px 36px rgba(31, 45, 61, 0.08);
  border: 1px solid #ebeef5;
}

.main-card.is-locked {
  filter: blur(2px);
  user-select: none;
}

.header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 10px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.title {
  margin: 0;
  font-size: 28px;
  letter-spacing: 0.3px;
  color: #1f2d3d;
}

.subtitle {
  margin: 8px 0 0;
  color: #606266;
  font-size: 14px;
}

.tip-row {
  margin-bottom: 22px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.module-group {
  margin-bottom: 22px;
}

.module-group:last-child {
  margin-bottom: 0;
}

.group-title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 600;
  color: #303133;
  padding-left: 10px;
  border-left: 3px solid #409eff;
}

.button-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.route-btn {
  width: 100%;
  min-height: 88px;
  justify-content: flex-start;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding: 12px 14px;
  border-width: 1px;
  border-style: solid;
  border-radius: 10px;
  color: #1f2d3d;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
  text-align: left;
}

.route-btn--featured {
  box-shadow: 0 0 0 1px rgba(64, 158, 255, 0.25);
}

.route-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 16px rgba(0, 0, 0, 0.08);
}

.btn-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
  margin-bottom: 6px;
}

.btn-title {
  font-weight: 700;
  line-height: 1.2;
  font-size: 15px;
  color: #1f2d3d;
}

.btn-desc {
  width: 100%;
  font-size: 12px;
  line-height: 1.35;
  color: #606266;
}

.btn-hint {
  margin-top: 6px;
  font-size: 11px;
  color: #909399;
  line-height: 1.3;
}

.route-btn--primary { background: #d9ecff; border-color: #79bbff; }
.route-btn--success { background: #e1f3d8; border-color: #95d475; }
.route-btn--warning { background: #faecd8; border-color: #e6a23c; }
.route-btn--danger { background: #fde2e2; border-color: #f89898; }
.route-btn--info { background: #e9e9eb; border-color: #a6a9ad; }

:deep(.route-btn.el-button) { color: #1f2d3d; height: auto; white-space: normal; }

.auth-mask {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 2000;
  backdrop-filter: blur(1px);
}

.auth-dialog {
  width: 360px;
  background: #ffffff;
  border-radius: 12px;
  padding: 24px;
  box-shadow: 0 16px 34px rgba(0, 0, 0, 0.2);
}

.auth-title {
  font-size: 20px;
  font-weight: 700;
  color: #1f2d3d;
}

.auth-desc {
  margin: 8px 0 14px;
  font-size: 13px;
  color: #606266;
  line-height: 1.5;
}

.auth-error {
  margin-top: 8px;
  color: #f56c6c;
  font-size: 12px;
}

.auth-btn {
  margin-top: 14px;
  width: 100%;
}

.auth-foot {
  margin: 12px 0 0;
  font-size: 12px;
  color: #909399;
  text-align: center;
}

@media (max-width: 768px) {
  .main-page { padding: 18px; }
  .main-card { padding: 20px 16px; }
  .title { font-size: 22px; }
  .button-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .header { flex-direction: column; }
}

@media (max-width: 520px) {
  .button-grid { grid-template-columns: 1fr; }
}
</style>
