<template>
  <div class="main-page">
    <div class="main-shell" :class="{ 'is-locked': showAuthMask }">
      <header class="page-header">
        <div class="header-left">
          <h1 class="title">管理中心</h1>
          <p class="subtitle">统一入口 · 新标签打开</p>
        </div>
        <div v-if="!showAuthMask" class="header-right">
          <el-tag v-if="fileVaultSession.username" type="success" effect="plain" size="small">
            文件库：{{ fileVaultSession.username }}
          </el-tag>
          <el-tag v-else type="info" effect="plain" size="small">文件库未登录</el-tag>
          <el-button size="small" text type="danger" @click="lockCenter">锁定</el-button>
        </div>
      </header>

      <div class="content-scroll">
        <section
          v-for="group in moduleGroups"
          :key="group.title"
          class="module-group"
        >
          <div class="group-head">
            <h2 class="group-title">{{ group.title }}</h2>
            <span class="group-count">{{ group.items.length }}</span>
          </div>
          <div class="button-grid">
            <button
              v-for="item in group.items"
              :key="item.path"
              type="button"
              class="route-card"
              :class="[
                `route-card--${item.type}`,
                { 'route-card--featured': item.featured }
              ]"
              @click="openInNewTab(item.path)"
            >
              <div class="card-top">
                <span class="card-name">{{ item.desc }}</span>
                <el-tag
                  v-if="item.badge"
                  size="small"
                  :type="item.badgeType || 'info'"
                  effect="dark"
                >{{ item.badge }}</el-tag>
              </div>
              <p class="card-desc">{{ item.label }}</p>
              <p v-if="item.hint" class="card-hint">{{ item.hint }}</p>
            </button>
          </div>
        </section>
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
              hint: '支持粘贴料号或 Excel 导入'
            }
          ]
        },
        {
          title: '脚本与工具',
          items: [
            { label: '瓶颈删除 T 周脚本', desc: 'Allocate', path: '/allocate', type: 'danger' },
            { label: '6.24 集成数据（公式版）', desc: '瓶颈集成', path: '/bottleneck', type: 'danger' },
            {
              label: '机种产销数据表 · 公式版/数据版',
              desc: '产销汇总',
              path: '/modelProdSales',
              type: 'danger'
            },
            { label: '替代料梳理脚本', desc: 'BOM Calc', path: '/bomCalc', type: 'info' },
            { label: '导入 Excel 对调', desc: 'GAP Swap', path: '/gapSwap', type: 'success' },
            {
              label: '按项目成套拆分并展开到料计划',
              desc: '到料计划展开',
              path: '/arrivePlanFill/',
              type: 'success',
              hint: '整/非整拆分；窄表按成套展开料号与周值（空替代组补 AA）'
            },
            {
              label: '批量拉取 Pit Time / Outbound · 导出 Excel',
              desc: '工单统计拉取',
              path: '/webFetch/',
              type: 'success',
              hint: 'Sub process 明细：Pit Time / Outbound'
            },
            {
              label: '批量拉取 Process 制程汇总 · 导出 Excel',
              desc: '工单制程汇总',
              path: '/webFetch2/',
              type: 'success',
              hint: 'Statistics 汇总行；首列工单号，支持多工单'
            },
            {
              label: '工单统计数据接口页',
              desc: '工单数据接口',
              path: '/workOrderFetch/',
              type: 'info',
              hint: '工单统计数据接口'
            }
          ]
        },
        {
          title: '测试页面',
          items: [
            {
              label: '下发/查询 Agent 指令 · 联调测试',
              desc: '测试 Agent',
              path: '/agentCommand/',
              type: 'warning',
              hint: 'agentCommand 测试页'
            },
            {
              label: 'Agent 流程图 · 架构与 iCoRD 链路',
              desc: 'Agent 流程图',
              path: '/main/agent_diagrams.html',
              type: 'info',
              hint: '介绍用静态页，含 Mermaid 流程图'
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
              hint: '登录后 Cookie 保存会话，下次自动进入'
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
      const fvItem = this.moduleGroups
        .flatMap((g) => g.items)
        .find((i) => i.path.includes('fileVault'))
      if (!fvItem) return
      if (this.fileVaultSession.loggedIn && this.fileVaultSession.username) {
        fvItem.badge = this.fileVaultSession.isManager ? '已登录·管理员' : '已登录'
        fvItem.badgeType = 'success'
        fvItem.hint = `${this.fileVaultSession.username} · Cookie 会话有效`
      } else {
        fvItem.badge = '需登录'
        fvItem.badgeType = 'warning'
        fvItem.hint = '登录后 Cookie 保存会话'
      }
    },
    async refreshFileVaultSession() {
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
  height: 100vh;
  height: 100dvh;
  overflow: hidden;
  background: linear-gradient(160deg, #eef4ff 0%, #f7fbff 45%, #f5f7fa 100%);
  padding: 16px 20px;
  font-family: "Microsoft YaHei", "PingFang SC", "Hiragino Sans GB", "Helvetica Neue", Arial, sans-serif;
}

.main-shell {
  margin: 0 auto;
  width: 100%;
  max-width: 1180px;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 14px;
  border: 1px solid #ebeef5;
  box-shadow: 0 10px 28px rgba(31, 45, 61, 0.08);
  overflow: hidden;
}

.main-shell.is-locked {
  filter: blur(2px);
  user-select: none;
}

.page-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 20px;
  border-bottom: 1px solid #eef1f6;
  background: #fff;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.title {
  margin: 0;
  font-size: 22px;
  line-height: 1.2;
  color: #1f2d3d;
}

.subtitle {
  margin: 4px 0 0;
  color: #909399;
  font-size: 12px;
}

.content-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 14px 20px 20px;
}

.module-group + .module-group {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px dashed #ebeef5;
}

.group-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.group-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}

.group-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: 10px;
  background: #f0f2f5;
  color: #909399;
  font-size: 11px;
}

.button-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}

.route-card {
  width: 100%;
  min-height: 72px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  padding: 10px 12px;
  border: 1px solid transparent;
  border-radius: 10px;
  cursor: pointer;
  text-align: left;
  transition: transform 0.15s ease, box-shadow 0.15s ease, border-color 0.15s ease;
  font: inherit;
  color: #1f2d3d;
}

.route-card:hover {
  transform: translateY(-1px);
  box-shadow: 0 6px 14px rgba(0, 0, 0, 0.08);
}

.route-card--featured {
  box-shadow: 0 0 0 1px rgba(64, 158, 255, 0.28);
}

.card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
}

.card-name {
  font-weight: 700;
  font-size: 14px;
  line-height: 1.25;
  color: #1f2d3d;
}

.card-desc {
  margin: 0;
  width: 100%;
  font-size: 12px;
  line-height: 1.35;
  color: #606266;
}

.card-hint {
  margin: 2px 0 0;
  font-size: 11px;
  line-height: 1.3;
  color: #909399;
}

.route-card--primary { background: #d9ecff; border-color: #79bbff; }
.route-card--success { background: #e1f3d8; border-color: #95d475; }
.route-card--warning { background: #faecd8; border-color: #e6a23c; }
.route-card--danger { background: #fde2e2; border-color: #f89898; }
.route-card--info { background: #e9e9eb; border-color: #a6a9ad; }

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

@media (max-width: 1100px) {
  .button-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .main-page {
    padding: 10px;
  }

  .page-header {
    padding: 12px 14px;
    flex-direction: column;
    align-items: flex-start;
  }

  .content-scroll {
    padding: 12px 14px 16px;
  }

  .title {
    font-size: 20px;
  }

  .button-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 520px) {
  .button-grid {
    grid-template-columns: 1fr;
  }
}
</style>
