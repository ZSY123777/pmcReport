<template>
  <FileVaultAuthShell
    :class="['main-paper-theme', { 'main-has-out-th-embed': outThEmbedActive }]"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    :title="shellTitle"
    login-title="管理中心登录"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
    @logout="onLogout"
  >
    <template #header-leading>
      <button
        v-if="authenticated && outThEmbedActive"
        type="button"
        class="main-out-th-guide-btn"
        title="操作说明书"
        @click="onOutThOpenGuide"
      >
        操作说明书
      </button>
      <button
        v-else-if="authenticated && mpsEmbedActive"
        type="button"
        class="main-out-th-guide-btn"
        title="操作说明书"
        @click="onMpsOpenGuide"
      >
        操作说明书
      </button>
    </template>
    <template #header-extra>
      <div v-if="authenticated && outThEmbedActive" class="main-header-status-center">
        <OutThStatusBoard
          :cards="outThStatusBoardCards"
          :active-key="outThStatusBoardActiveKey"
          :in-header="false"
          @card-click="onOutThStatusBoardClick"
        />
      </div>
    </template>
    <div class="main-root">
      <div
        v-if="authenticated && sideCollapsed"
        class="main-side-hotzone"
        title="展开菜单"
        @mouseenter="expandSideByHover"
      />
      <button
        v-if="authenticated"
        type="button"
        class="main-side-toggle"
        :class="{ 'is-collapsed': sideIconCollapsed }"
        :style="sideToggleStyle"
        :title="sideIconCollapsed ? '展开菜单' : '收起菜单'"
        :disabled="sideAnimating"
        @mouseenter="expandSideByHover"
        @click="toggleSide"
      >
        <el-icon :size="16">
          <Expand v-if="sideIconCollapsed" />
          <Fold v-else />
        </el-icon>
      </button>

      <div class="main-layout">
        <aside
          v-if="authenticated"
          class="main-side"
          :class="{
            'is-collapsed': sideCollapsed,
            'anim-expand': sideAnimMode === 'expand',
            'anim-collapse': sideAnimMode === 'collapse'
          }"
          :style="sideBoxStyle"
          aria-label="功能菜单"
          @mouseenter="expandSideByHover"
          @transitionend="onSideTransitionEnd"
        >
          <div class="main-side-search">
            <el-input
              v-model="menuKeyword"
              clearable
              size="small"
              placeholder="搜索菜单"
              @keydown.enter.prevent
            />
          </div>
          <div class="main-side-nav">
            <el-menu
              :key="sideMenuKey + '-' + menuOpenKey"
              :default-openeds="menuOpeneds"
              :default-active="sideActive"
              class="main-side-menu"
              @select="onSideSelect"
            >
              <el-menu-item
                v-if="showPersonalCenterMenu"
                index="personal-center"
                class="main-side-home-item"
              >
                <span class="main-side-item-text" title="个人中心">个人中心</span>
              </el-menu-item>
              <el-sub-menu
                v-for="group in filteredGroups"
                :key="group.key"
                :index="group.key"
              >
                <template #title>
                  <span>{{ group.title }}</span>
                </template>
                <el-menu-item
                  v-for="item in group.items"
                  :key="item.path"
                  :index="item.key"
                >
                  <span class="main-side-item-text" :title="item.label">{{ item.desc }}</span>
                </el-menu-item>
              </el-sub-menu>
            </el-menu>
            <div v-if="!showPersonalCenterMenu && !filteredGroups.length" class="main-side-empty">无匹配菜单</div>
          </div>
          <div
            class="main-side-resizer"
            title="拖动调整宽度"
            @mousedown.prevent="onResizeStart"
          />
        </aside>

        <main class="main-main" @pointerdown="onRightContentPointerDown">
          <div v-if="!authenticated" class="main-placeholder" />
          <template v-else>
            <header v-if="!embedSrc" class="main-main-header">
              <div class="main-main-header-text">
                <h2 class="main-main-title">{{ currentTitle }}</h2>
                <p class="main-main-desc">{{ currentDesc }}</p>
              </div>
            </header>

            <div class="main-panel">
              <iframe
                ref="embedFrame"
                v-if="embedSrc"
                :key="embedSrc"
                class="main-embed"
                :src="embedSrc"
                :title="currentTitle"
                @load="onEmbedFrameLoad"
              />
              <!-- iframe 内点击不会冒泡；已聚焦时 window.blur 也不再触发，用遮罩保证点内容能收起侧栏。
                   遮罩会挡住滚轮，故在此把 wheel 转发给 iframe 内滚动容器，侧栏展开时也能滑页面。 -->
              <div
                v-if="embedSrc && !sideCollapsed"
                class="main-embed-clickcatch"
                aria-hidden="true"
                @pointerdown="onEmbedClickCatch"
                @wheel="onEmbedWheelCatch"
              />
              <div v-if="!embedSrc" class="main-home" v-loading="profileLoading">
                <div class="main-cockpit" aria-label="个人中心驾驶舱">
                  <section class="main-cockpit-welcome">
                    <div class="main-cockpit-welcome-main">
                      <div class="main-cockpit-avatar">{{ userInitial }}</div>
                      <div class="main-cockpit-welcome-text">
                        <h3 class="main-cockpit-hello">你好，{{ authUsername || '用户' }}</h3>
                        <p class="main-cockpit-role">
                          {{ authIsManager ? '超级管理员' : '普通用户' }}
                          <span>· 模块看板</span>
                        </p>
                      </div>
                    </div>
                    <div class="main-cockpit-welcome-stats">
                      <div class="main-cockpit-stat">
                        <span>登录次数</span>
                        <strong>{{ profile.loginCount ?? '—' }}</strong>
                      </div>
                      <div class="main-cockpit-stat">
                        <span>最近登录</span>
                        <strong>{{ formatTime(profile.lastLoginAt) }}</strong>
                      </div>
                      <div class="main-cockpit-stat">
                        <span>账号状态</span>
                        <strong>{{ profile.enabled === false ? '已禁用' : '正常' }}</strong>
                      </div>
                    </div>
                  </section>

                  <div class="main-cockpit-modules">
                    <article
                      v-for="slot in cockpitBoardSlots"
                      :key="slot.id"
                      class="main-cockpit-tile"
                      :style="{ gridArea: slot.area }"
                    >
                      <OutThHomeKanban
                        v-if="slot.type === 'outTH'"
                        :loading="homeBoardLoading"
                        :scope="homeBoardScope"
                        :action-kind="homeBoardActionKind"
                        :form-counts="homeBoardForm"
                        :delay="homeBoardDelay"
                        @open-module="openOutThFromHome"
                        @filter-status="openOutThWithStatus"
                        @add-material="openOutThAddMaterial"
                        @extended-entry="openOutThExtendedEntry"
                      />
                      <div v-else class="main-cockpit-pending" aria-label="待定模块" />
                    </article>
                  </div>
                </div>
              </div>
            </div>
          </template>
        </main>
      </div>
    </div>
  </FileVaultAuthShell>
</template>

<script>
import {
  FileVaultAuthShell,
  fetchCurrentUser,
  fuzzyMatchUsername,
  isManager as readIsManager,
  getToken,
  getUsername,
  notifyAuthExpired,
  FV_PARENT_AUTH_MSG,
  FV_REQUEST_PARENT_AUTH_MSG,
  FV_CHILD_AUTH_EXPIRED_MSG,
  FV_AUTH_ALIGNED_EVENT,
  OUT_TH_PARENT_SHELL_MSG,
  buildParentAuthPayload
} from '@fileVaultAuth'
import { Expand, Fold } from '@element-plus/icons-vue'
import { fetchMyVisiblePages } from '@userManage'
import OutThStatusBoard from '../../outTH/components/OutThStatusBoard.vue'
import OutThHomeKanban from '../../outTH/components/OutThHomeKanban.vue'
import { buildStatusBoardCards, emptyStatusBoardCounts } from '../../outTH/constants/statusBoard.js'
import { getOutThHomeBoard, getOutThPageAdminMe } from '../../outTH/api/poi.js'

const SIDE_WIDTH_KEY = 'main-side-width'
const SIDE_COLLAPSE_KEY = 'main-side-collapsed'
const LAST_PAGE_KEY = 'main-last-page'
const SIDE_MIN = 160
const SIDE_MAX = 420
const SIDE_DEFAULT = 220

export default {
  name: 'Main',
  components: { FileVaultAuthShell, Expand, Fold, OutThStatusBoard, OutThHomeKanban },
  data() {
    return {
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      activeGroupIndex: -1,
      activeItemIndex: -1,
      sideMenuKey: 0,
      menuKeyword: '',
      sideWidth: SIDE_DEFAULT,
      sideCollapsed: false,
      // 按钮图标状态：等展开/收起动画结束后再同步
      sideIconCollapsed: false,
      sideAnimating: false,
      sideAnimMode: 'collapse',
      toggleTop: null,
      embedSrc: '',
      resizing: false,
      profileLoading: false,
      profile: {},
      visiblePageKeys: null,
      outThStatusBoardStats: { form: emptyStatusBoardCounts() },
      outThStatusBoardActiveKey: '',
      homeBoardLoading: false,
      homeBoardScope: 'mine',
      homeBoardActionKind: '',
      homeBoardForm: emptyStatusBoardCounts(),
      homeBoardDelay: { buckets: [], sampleCount: 0, ongoingCount: 0, averageDays: null },
      pendingOutThOpen: null,
      moduleGroups: [
        {
          title: '数据与计划',
          items: [
            { pageKey: 'budget', label: 'Budget 总览与数据管理', desc: '预算总览', path: '/budget/', type: 'primary' },
            { pageKey: 'outTH', label: '外发泰国-台账', desc: '外发泰国', path: '/outTH', type: 'warning' },
            { pageKey: 'materialCost', label: '月度物料成本', desc: '月度物耗', path: '/materialCost', type: 'primary' },
            {
              pageKey: 'mtrPartQuery',
              label: '按料号批量查询项目/制造商信息',
              desc: '料号查询',
              path: '/mtrPartQuery/',
              type: 'primary',
              hint: '支持粘贴料号或 Excel 导入'
            }
          ]
        },
        {
          title: 'MRP数据源',
          items: [
            { pageKey: 'materialStockExport', label: '材料库存导出', desc: '材料库存', path: '/materialStockExport/', type: 'primary', hint: 'FLUX 材料库存按天快照解析与查询' },
            { pageKey: 'rdDemandShare', label: 'RD需求汇总：共享目录 xlsx，按导入日留档', desc: 'RD需求共享', path: '/rdDemandShare/', type: 'primary', hint: '共享目录 xlsx 按文件大小变化入库，sheet 为标签' }
          ]
        },
        {
          title: '项目价值分析',
          items: [
            {
              pageKey: 'pvaUpload',
              label: '基础表数据维护：库存 / OPO / WIP / 物耗等',
              desc: '基础表数据维护',
              path: '/pvaUpload/',
              type: 'warning',
              hint: '按表上传 Excel，整表替换'
            },
            {
              pageKey: 'pvaReport',
              label: '按 VersionNo 查询分类汇总、分析汇总并导出',
              desc: '分析汇总查询',
              path: '/pvaReport/',
              type: 'success',
              hint: '分类汇总 / 分析汇总 / 明细导出'
            },
            {
              pageKey: 'pvaDashboard',
              label: '库存 / WIP / OPO / 消耗结构可视化',
              desc: '分析看板',
              path: '/pvaDashboard/',
              type: 'primary',
              hint: '按 VersionNo 看分类汇总'
            },
            {
              pageKey: 'pvaInventoryEdit',
              label: 'SAP 库存明细：在线维护 / 导出 Excel 提交',
              desc: '库存明细',
              path: '/pvaInventoryEdit/',
              type: 'warning',
              hint: '网格编辑或导出 .xlsm，改完可导入或点一键提交'
            },
            {
              pageKey: 'pvaOpoEdit',
              label: 'OPO 明细：MC/PC 维护 / 导出 Excel 提交',
              desc: 'OPO明细',
              path: '/pvaOpoEdit/',
              type: 'warning',
              hint: '项目、是否取消、备注、采购回复；含 PC 列'
            }
          ]
        },
        {
          title: '瓶颈',
          items: [
            {
              pageKey: 'pvaBottleneckDetail',
              label: '瓶颈明细：上传 Excel 原始表 / 按人替换 / 导出',
              desc: '瓶颈明细',
              path: '/pvaBottleneckDetail/',
              type: 'warning',
              hint: '大替代组、投产计划、BOM、库存等 9 张原始表'
            },
            {
              pageKey: 'pvaDemandSummary',
              label: 'RD需求汇总：上传 RD SMT 模版 / 全表替换',
              desc: 'RD需求汇总',
              path: '/pvaDemandSummary/',
              type: 'warning',
              hint: '页签「RD需求汇总」（兼容旧名「需求汇总」）；TRUNCATE 后全量导入'
            },
            {
              pageKey: 'pvaProdDemandPlan',
              label: '投产需求计划：Beta~Ramp / 良率 / 投产明细 上传导出',
              desc: '投产需求计划',
              path: '/pvaProdDemandPlan/',
              type: 'warning',
              hint: '版本 yyyyMMWn；导入跳过中文月份列，导出按周汇总 1月~12月'
            }
          ]
        },
        {
          title: '脚本与工具',
          items: [
            { pageKey: 'bottleneck', label: '6.24 集成数据（公式版）', desc: '瓶颈集成', path: '/bottleneck', type: 'danger' },
            {
              pageKey: 'modelProdSales',
              label: '机种产销数据表 · 公式版/数据版',
              desc: '产销汇总',
              path: '/modelProdSales',
              type: 'danger',
              hint: '页面授权分「普通 / 管理」；管理可看全部并汇总'
            },
            {
              pageKey: 'webFetch',
              label: '批量拉取 Pit Time / Outbound · 导出 Excel',
              desc: '工单统计批量',
              path: '/webFetch/',
              type: 'success',
              hint: 'Sub process 明细：Pit Time / Outbound'
            },
            {
              pageKey: 'webFetch2',
              label: '批量拉取 Process 制程汇总 · 导出 Excel',
              desc: '工单制程批量',
              path: '/webFetch2/',
              type: 'success',
              hint: 'Statistics 汇总行；首列工单号，支持多工单'
            }
          ]
        },
        {
          title: '测试页面',
          items: [
            {
              pageKey: 'agentCommand',
              label: '下发/查询 Agent 指令 · 联调测试',
              desc: '测试 Agent',
              path: '/agentCommand/',
              type: 'warning',
              hint: '页内含操作说明书（Agent 流程图）'
            }
          ]
        },
        {
          title: '文件与版本',
          items: [
            {
              pageKey: 'scriptVault',
              label: '宏代码 Excel 存档与版本',
              desc: '宏 Excel 版本库',
              path: '/scriptVault',
              type: 'info'
            },
            {
              pageKey: 'fileVault',
              label: '分类归档 · 覆盖留历史 · 登录态本地保存',
              desc: '文件库',
              path: '/fileVault/',
              type: 'info',
              featured: true,
              badge: '需登录',
              badgeType: 'warning',
              hint: '与本页共用同一登录态'
            }
          ]
        },
        {
          title: '其他',
          items: [
            { pageKey: 'lplan', label: '物料总需求', desc: '物料总需求', path: '/lplan', type: 'success' },
            { pageKey: 'demandPlan', label: '投产需求计划 · 产销表（线上）', desc: '产销表（线上）', path: '/demandPlan', type: 'warning' },
            { pageKey: 'order', label: '订单管理', desc: 'Order', path: '/order', type: 'success' },
            { pageKey: 'allocate', label: '瓶颈删除 T 周脚本', desc: 'Allocate', path: '/allocate', type: 'danger' },
            {
              pageKey: 'arrivePlanFill',
              label: '按项目成套拆分并展开到料计划',
              desc: '到料计划展开',
              path: '/arrivePlanFill/',
              type: 'success',
              hint: '整/非整拆分；窄表按成套展开料号与周值（空替代组补 AA）'
            },
            { pageKey: 'bomCalc', label: '替代料梳理脚本', desc: '替代组分组', path: '/bomCalc', type: 'info' },
            { pageKey: 'gapSwap', label: '导入 Excel 对调', desc: 'GAP Swap', path: '/gapSwap', type: 'success' }
          ]
        },
        {
          title: '系统与权限',
          requireSuperAdmin: true,
          items: [
            {
              pageKey: 'userManage',
              label: '全局账号：新增、改名、改密、启禁用',
              desc: '账号管理',
              path: '/userManage/?tab=accounts',
              type: 'warning'
            },
            {
              pageKey: 'userManage',
              label: 'OutTH 台账角色：超管 / PMC / 物料管理员 / 查看',
              desc: '外发泰国权限',
              path: '/userManage/?tab=outTH',
              type: 'warning'
            },
            {
              pageKey: 'userManage',
              label: '角色可见页面 + 用户挂角色',
              desc: '权限管理',
              path: '/userManage/?tab=pageAccess',
              type: 'warning'
            },
            {
              pageKey: 'botNotify',
              label: '飞书机器人：新增机器人 / 推送群 / 模板（数据库）',
              desc: '机器人配置',
              path: '/botNotify/',
              type: 'warning'
            },
            {
              pageKey: 'deployVersion',
              label: 'Ubuntu 部署版本：查看 / 切换 / 回滚',
              desc: '版本中控',
              path: '/deployVersion/',
              type: 'warning'
            },
            {
              pageKey: 'sysRecords',
              label: '业务审计 / 异常 / SQL补丁 / 飞书推送',
              desc: '系统记录中心',
              path: '/sysRecords/',
              type: 'warning'
            },
            {
              pageKey: 'scheduledTasks',
              label: 'Cron / 间隔任务一览 · 运行态',
              desc: '定时任务',
              path: '/scheduledTasks/',
              type: 'warning'
            }
          ]
        }
      ]
    }
  },
  computed: {
    showPersonalCenterMenu() {
      const kw = String(this.menuKeyword || '').trim()
      if (!kw) return true
      return fuzzyMatchUsername('个人中心', kw) || fuzzyMatchUsername('个人首页', kw)
    },
    filteredGroups() {
      const kw = String(this.menuKeyword || '').trim()
      const visible = this.visiblePageKeys
      return this.moduleGroups
        .map((group, gi) => {
          if (group.requireSuperAdmin && !this.authIsManager) {
            return { title: group.title, key: this.groupKey(gi), _gi: gi, items: [] }
          }
          const items = (group.items || [])
            .map((item, ii) => ({
              ...item,
              key: this.itemKey(gi, ii),
              _gi: gi,
              _ii: ii
            }))
            .filter((item) => {
              // 系统与权限：只认超级管理员，不受角色 pageKeys 裁剪（避免菜单时有时无）
              if (group.requireSuperAdmin) {
                if (!kw) return true
                return (
                  fuzzyMatchUsername(item.desc, kw) ||
                  fuzzyMatchUsername(item.label, kw) ||
                  fuzzyMatchUsername(group.title, kw) ||
                  fuzzyMatchUsername(item.hint || '', kw) ||
                  String(item.path || '').toLowerCase().includes(kw.toLowerCase())
                )
              }
              if (item.pageKey === 'pvaUpload' && !this.canOpenPvaUpload) return false
              // 超级管理员：菜单与 POI 门户一致，不因 pva-api 未返回 pageKeys 而整组消失
              if (!this.authIsManager && visible && item.pageKey
                  && !this.canShowPortalItem(item.pageKey, visible)) {
                return false
              }
              if (!kw) return true
              return (
                fuzzyMatchUsername(item.desc, kw) ||
                fuzzyMatchUsername(item.label, kw) ||
                fuzzyMatchUsername(group.title, kw) ||
                fuzzyMatchUsername(item.hint || '', kw) ||
                String(item.path || '').toLowerCase().includes(kw.toLowerCase())
              )
            })
          return {
            title: group.title,
            key: this.groupKey(gi),
            _gi: gi,
            items
          }
        })
        .filter((g) => g.items.length > 0)
    },
    menuOpeneds() {
      // 有搜索时展开命中分组；平时默认折叠
      if (!String(this.menuKeyword || '').trim()) return []
      return this.filteredGroups.map((g) => g.key)
    },
    menuOpenKey() {
      return this.menuOpeneds.join('|') + '|' + this.menuKeyword
    },
    sideActive() {
      if (!this.embedSrc) return 'personal-center'
      if (this.activeGroupIndex < 0 || this.activeItemIndex < 0) return ''
      return this.itemKey(this.activeGroupIndex, this.activeItemIndex)
    },
    canOpenPvaUpload() {
      const name = String(this.authUsername || '').trim().toLowerCase()
      return name === '赵永晓'.toLowerCase() || name === 'admin'
    },
    currentItem() {
      if (this.activeGroupIndex < 0 || this.activeItemIndex < 0) return null
      return this.moduleGroups[this.activeGroupIndex]?.items?.[this.activeItemIndex] || null
    },
    currentTitle() {
      if (!this.embedSrc) return '个人中心'
      return this.currentItem?.desc || '模块'
    },
    shellTitle() {
      if (!this.embedSrc) return '管理中心'
      return this.currentItem?.label || this.currentItem?.desc || '模块'
    },
    currentDesc() {
      if (!this.embedSrc) return '业务模块概览与账号信息'
      return this.currentItem?.label || this.currentItem?.hint || ''
    },
    canShowOutThHome() {
      if (this.authIsManager) return true
      if (!this.visiblePageKeys) return true
      return this.canShowPortalItem('outTH', this.visiblePageKeys)
    },
    /** 驾驶舱模块墙：外发泰国为真实模块，其余为待定占位（非菜单入口） */
    cockpitBoardSlots() {
      const pending = (id, area, title = '模块展示') => ({
        id,
        type: 'pending',
        title,
        subtitle: '待定',
        area
      })
      const slots = [
        this.canShowOutThHome
          ? { id: 'outTH', type: 'outTH', area: '1 / 1 / 4 / 5' }
          : pending('outTH-pending', '1 / 1 / 4 / 5', '外发泰国'),
        pending('m1', '1 / 5 / 3 / 9'),
        pending('m2', '1 / 9 / 3 / 13'),
        pending('m3', '3 / 5 / 5 / 9'),
        pending('m4', '3 / 9 / 5 / 13'),
        pending('m5', '4 / 1 / 7 / 5'),
        pending('m6', '5 / 5 / 7 / 9'),
        pending('m7', '5 / 9 / 7 / 13')
      ]
      return slots
    },
    userInitial() {
      const n = String(this.authUsername || '').trim()
      return n ? n.slice(0, 1).toUpperCase() : '?'
    },
    sideToggleStyle() {
      // 贴左侧固定，不随侧栏展开动画左右移动；仅纵向跟随鼠标
      const style = {
        left: '8px',
        transition: 'none'
      }
      if (this.toggleTop == null) {
        style.top = '50%'
        style.transform = 'translateY(-50%)'
      } else {
        style.top = `${this.toggleTop}px`
        style.transform = 'translateY(-50%)'
      }
      return style
    },
    sideBoxStyle() {
      if (this.sideCollapsed) {
        return { width: '0px', flexBasis: '0px' }
      }
      return { width: `${this.sideWidth}px`, flexBasis: `${this.sideWidth}px` }
    },
    outThEmbedActive() {
      return /\/outTH/i.test(String(this.embedSrc || ''))
    },
    mpsEmbedActive() {
      return /\/modelProdSales/i.test(String(this.embedSrc || ''))
    },
    outThStatusBoardCards() {
      return buildStatusBoardCards(this.outThStatusBoardStats?.form || {})
    }
  },
  watch: {
    embedSrc(next) {
      if (!/\/outTH/i.test(String(next || ''))) {
        this.outThStatusBoardStats = { form: emptyStatusBoardCounts() }
        this.outThStatusBoardActiveKey = ''
      }
      if (next) this.$nextTick(() => this.postEmbedAuth())
    },
    authenticated(next) {
      if (!next) return
      // Shell 偶发只翻了 authenticated、未及时写入 username
      if (!String(this.authUsername || '').trim()) {
        const name = String(getUsername() || '').trim()
        if (name) this.authUsername = name
        this.authIsManager = !!(this.authIsManager || readIsManager())
      }
      this.$nextTick(() => this.postEmbedAuth())
      if (!this.profileLoading && !this.profile?.username) {
        this.loadProfile()
      }
    }
  },
  mounted() {
    this.restoreSideWidth()
    this.restoreSideCollapsed()
    document.addEventListener('mousemove', this.onToggleMouseMove, { passive: true })
    window.addEventListener('blur', this.onWindowBlurForIframe)
    window.addEventListener('message', this.onEmbedMessage)
    window.addEventListener(FV_AUTH_ALIGNED_EVENT, this.onAuthAligned)
  },
  beforeUnmount() {
    this.stopResize()
    clearTimeout(this._sideAnimTimer)
    document.removeEventListener('mousemove', this.onToggleMouseMove)
    window.removeEventListener('blur', this.onWindowBlurForIframe)
    window.removeEventListener('message', this.onEmbedMessage)
    window.removeEventListener(FV_AUTH_ALIGNED_EVENT, this.onAuthAligned)
  },
  methods: {
    groupKey(gi) {
      return `g${gi}`
    },
    itemKey(gi, ii) {
      return `g${gi}:${ii}`
    },
    canShowPortalItem(pageKey, visible) {
      if (!pageKey || !visible) return true
      if (visible.has(pageKey)) return true
      // 产销汇总：普通或管理任一授权即可进页（页内能力由后端按管理 pageKey 区分）
      if (pageKey === 'modelProdSales') {
        return visible.has('modelProdSales') || visible.has('modelProdSalesManager')
      }
      if (pageKey === 'pvaInventoryEdit' || pageKey === 'pvaInventoryExport') {
        return visible.has('pvaInventoryEdit') || visible.has('pvaReport') || visible.has('pvaDashboard') || visible.has('pvaProjectList')
      }
      if (pageKey === 'pvaOpoEdit') {
        return visible.has('pvaOpoEdit') || visible.has('pvaReport') || visible.has('pvaDashboard') || visible.has('pvaInventoryEdit')
      }
      if (pageKey === 'pvaBottleneckDetail' || pageKey === 'pvaDemandSummary') {
        return visible.has(pageKey) || visible.has('pvaBottleneckDetail') || visible.has('pvaReport')
          || visible.has('pvaDashboard') || visible.has('pvaProjectList') || visible.has('pvaInventoryEdit')
      }
      return false
    },
    formatTime(v) {
      if (!v) return '—'
      const s = String(v).replace('T', ' ')
      return s.length > 19 ? s.slice(0, 19) : s
    },
    restoreSideWidth() {
      try {
        const n = Number(localStorage.getItem(SIDE_WIDTH_KEY))
        if (Number.isFinite(n)) {
          this.sideWidth = Math.min(SIDE_MAX, Math.max(SIDE_MIN, n))
        }
      } catch (_) {
        /* ignore */
      }
    },
    persistSideWidth() {
      try {
        localStorage.setItem(SIDE_WIDTH_KEY, String(this.sideWidth))
      } catch (_) {
        /* ignore */
      }
    },
    restoreSideCollapsed() {
      try {
        // 默认展开侧栏；仅显式存 '1' 表示折叠
        this.sideCollapsed = localStorage.getItem(SIDE_COLLAPSE_KEY) === '1'
      } catch (_) {
        this.sideCollapsed = false
      }
      this.sideIconCollapsed = this.sideCollapsed
      this.sideAnimating = false
    },
    persistSideCollapsed() {
      try {
        localStorage.setItem(SIDE_COLLAPSE_KEY, this.sideCollapsed ? '1' : '0')
      } catch (_) {
        /* ignore */
      }
    },
    toggleSide() {
      if (this.sideAnimating) return
      // 悬停已展开时，同一次“去点按钮打开”的点击不要立刻收起
      if (
        !this.sideCollapsed &&
        this._hoverExpandedAt &&
        Date.now() - this._hoverExpandedAt < 800
      ) {
        this._hoverExpandedAt = 0
        return
      }
      this._hoverExpandedAt = 0
      this.setSideCollapsed(!this.sideCollapsed)
    },
    onToggleMouseMove(e) {
      if (!this.authenticated) return
      // 仅在左侧交互带内跟随；鼠标离开该区域后按钮停在原处
      const followZone = this.sideCollapsed ? 56 : Math.max(56, this.sideWidth + 20)
      if (e.clientX > followZone) return
      const minY = 48
      const maxY = Math.max(minY, window.innerHeight - 48)
      this.toggleTop = Math.min(maxY, Math.max(minY, e.clientY))
    },
    expandSideByHover() {
      if (this.sideAnimating || !this.sideCollapsed) return
      this._hoverExpandedAt = Date.now()
      this.setSideCollapsed(false)
    },
    /** 统一收起侧栏；动画中则排队，避免点内容被丢掉 */
    requestSideCollapse() {
      if (!this.authenticated || this.sideCollapsed) return
      this._hoverExpandedAt = 0
      if (this.sideAnimating) {
        this._pendingSideCollapse = true
        return
      }
      this._pendingSideCollapse = false
      this.setSideCollapsed(true)
    },
    /** 点右侧内容区（个人首页等）时收起左侧菜单 */
    onRightContentPointerDown() {
      this.requestSideCollapse()
    },
    /** iframe 遮罩：侧栏展开时拦截首次点击并收起（不依赖 blur） */
    onEmbedClickCatch(e) {
      e.preventDefault()
      e.stopPropagation()
      this.requestSideCollapse()
    },
    /**
     * 侧栏展开时遮罩盖住 iframe，滚轮到不了子页。
     * 把 delta 转给 iframe 内主滚动区（如产销 .mps-content），不收起侧栏。
     */
    onEmbedWheelCatch(e) {
      if (e.ctrlKey) return
      const frame = this.$refs.embedFrame
      if (!frame) return
      let doc
      let win
      try {
        doc = frame.contentDocument
        win = frame.contentWindow
      } catch (_) {
        return
      }
      if (!doc || !win) return

      const canScrollY = (el) =>
        !!el && el.scrollHeight > el.clientHeight + 1

      const preferred =
        doc.querySelector('.mps-content')
        || doc.querySelector('.paper-warm-root [class$="-content"]')
        || doc.querySelector('.main-scroll, .page-scroll, .content-scroll')

      let scroller = canScrollY(preferred) ? preferred : null
      if (!scroller) {
        const nodes = doc.querySelectorAll('div, main, section, article')
        for (let i = 0; i < nodes.length; i++) {
          const el = nodes[i]
          let oy = ''
          try {
            oy = win.getComputedStyle(el).overflowY
          } catch (_) {
            continue
          }
          if (
            (oy === 'auto' || oy === 'scroll' || oy === 'overlay')
            && canScrollY(el)
            && el.clientHeight > 120
          ) {
            scroller = el
            break
          }
        }
      }
      if (!scroller) {
        const se = doc.scrollingElement || doc.documentElement
        if (canScrollY(se)) scroller = se
      }
      if (!scroller) return

      e.preventDefault()
      e.stopPropagation()
      scroller.scrollTop += e.deltaY
    },
    /** iframe 内点击不会冒泡，靠窗口失焦判断（遮罩的兜底） */
    onWindowBlurForIframe() {
      setTimeout(() => {
        if (!this.authenticated || this.sideCollapsed) return
        const el = document.activeElement
        if (el && el.tagName === 'IFRAME' && el.classList.contains('main-embed')) {
          this.requestSideCollapse()
        }
      }, 0)
    },
    setSideCollapsed(collapsed) {
      const next = !!collapsed
      if (next === this.sideCollapsed || this.sideAnimating) return
      if (!next) this._pendingSideCollapse = false
      this.sideAnimMode = next ? 'collapse' : 'expand'
      this.sideAnimating = true
      this.sideCollapsed = next
      this.persistSideCollapsed()
      // 展开时把焦点拉回父页，便于后续 iframe 点击再次触发 blur 兜底
      if (!next) {
        try {
          window.focus()
        } catch (_) {
          /* ignore */
        }
      }
      // 兜底：个别环境下 transitionend 可能不触发
      clearTimeout(this._sideAnimTimer)
      const ms = next ? 320 : 850
      this._sideAnimTimer = setTimeout(() => {
        this.finishSideAnim()
      }, ms)
    },
    onSideTransitionEnd(e) {
      if (e?.target !== e?.currentTarget) return
      if (e?.propertyName && e.propertyName !== 'width' && e.propertyName !== 'flex-basis') return
      this.finishSideAnim()
    },
    finishSideAnim() {
      if (!this.sideAnimating) return
      clearTimeout(this._sideAnimTimer)
      this._sideAnimTimer = null
      this.sideAnimating = false
      this.sideIconCollapsed = this.sideCollapsed
      if (this._pendingSideCollapse && !this.sideCollapsed) {
        this._pendingSideCollapse = false
        this.setSideCollapsed(true)
      } else {
        this._pendingSideCollapse = false
      }
    },
    onResizeStart(e) {
      this.resizing = true
      this._resizeStartX = e.clientX
      this._resizeStartW = this.sideWidth
      document.addEventListener('mousemove', this.onResizeMove)
      document.addEventListener('mouseup', this.onResizeEnd)
      document.body.style.cursor = 'col-resize'
      document.body.style.userSelect = 'none'
    },
    onResizeMove(e) {
      if (!this.resizing) return
      const next = this._resizeStartW + (e.clientX - this._resizeStartX)
      this.sideWidth = Math.min(SIDE_MAX, Math.max(SIDE_MIN, next))
    },
    onResizeEnd() {
      if (!this.resizing) return
      this.resizing = false
      this.persistSideWidth()
      this.stopResize()
    },
    stopResize() {
      document.removeEventListener('mousemove', this.onResizeMove)
      document.removeEventListener('mouseup', this.onResizeEnd)
      document.body.style.cursor = ''
      document.body.style.userSelect = ''
    },
    onAuthAligned(ev) {
      const data = ev?.detail || {}
      if (data.username) this.authUsername = data.username
      if (typeof data.isManager === 'boolean') this.authIsManager = data.isManager
      this.loadVisiblePages()
    },
    async onAuthReady(payload) {
      const name = String(payload?.username || this.authUsername || getUsername() || '').trim()
      if (name) this.authUsername = name
      this.authIsManager = !!(payload?.isManager ?? this.authIsManager ?? readIsManager())
      this.applyFileVaultBadge()
      this.sideMenuKey += 1
      await Promise.all([this.loadProfile(), this.loadVisiblePages(), this.loadHomeBoard()])
      this.restoreLastPage()
    },
    onLogout() {
      this.authUsername = ''
      this.authIsManager = false
      this.postEmbedLoggedOut()
      this.embedSrc = ''
      this.activeGroupIndex = -1
      this.activeItemIndex = -1
      this.profile = {}
      this.visiblePageKeys = null
      this.outThStatusBoardStats = { form: emptyStatusBoardCounts() }
      this.outThStatusBoardActiveKey = ''
      this.homeBoardScope = 'mine'
      this.homeBoardActionKind = ''
      this.homeBoardForm = emptyStatusBoardCounts()
      this.homeBoardDelay = { buckets: [], sampleCount: 0, ongoingCount: 0, averageDays: null }
      this.pendingOutThOpen = null
      this.applyFileVaultBadge()
    },
    onOutThStatusBoardClick(card) {
      const win = this.$refs.embedFrame?.contentWindow
      if (!win) return
      win.postMessage({ type: 'out-th-status-board-click', key: card.key }, window.location.origin)
    },
    onOutThOpenGuide() {
      const win = this.$refs.embedFrame?.contentWindow
      if (!win) return
      win.postMessage({ type: 'out-th-open-guide', section: 'g-life' }, window.location.origin)
    },
    /** 向 iframe 同步管理中心已登录态，避免子页再弹登录 */
    postEmbedAuth() {
      if (!this.authenticated) return
      const win = this.$refs.embedFrame?.contentWindow
      if (!win) return
      const snap = buildParentAuthPayload()
      const auth = {
        ...snap,
        username: this.authUsername || snap.username || getUsername(),
        isManager: !!(this.authIsManager || snap.isManager || readIsManager()),
        token: getToken() || snap.token,
        loggedIn: true
      }
      win.postMessage({ type: FV_PARENT_AUTH_MSG, auth }, window.location.origin)
      if (this.outThEmbedActive || this.mpsEmbedActive) {
        win.postMessage(
          { type: OUT_TH_PARENT_SHELL_MSG, active: true, auth },
          window.location.origin
        )
      }
    },
    postEmbedLoggedOut() {
      const win = this.$refs.embedFrame?.contentWindow
      if (!win) return
      try {
        win.postMessage({ type: FV_PARENT_AUTH_MSG, loggedOut: true }, window.location.origin)
      } catch {
        /* ignore */
      }
    },
    postOutThParentShell() {
      this.postEmbedAuth()
    },
    onEmbedFrameLoad() {
      this.postEmbedAuth()
      this.flushPendingOutThOpen()
    },
    onMpsOpenGuide() {
      const win = this.$refs.embedFrame?.contentWindow
      if (!win) return
      win.postMessage({ type: 'mps-open-guide', section: 'g-flow' }, window.location.origin)
    },
    findOutThMenuIndex() {
      for (let gi = 0; gi < this.moduleGroups.length; gi++) {
        const items = this.moduleGroups[gi]?.items || []
        for (let ii = 0; ii < items.length; ii++) {
          if (items[ii]?.pageKey === 'outTH') return { gi, ii, item: items[ii] }
        }
      }
      return null
    },
    openOutThEmbed({ open = '', status = '', formId = '', formNo = '' } = {}) {
      const found = this.findOutThMenuIndex()
      if (!found) return
      const action = {}
      if (open) action.open = open
      if (status) action.status = status
      if (formId) action.formId = String(formId)
      if (formNo) action.formNo = String(formNo)
      this.pendingOutThOpen = Object.keys(action).length ? action : null
      this.activeGroupIndex = found.gi
      this.activeItemIndex = found.ii
      try {
        const url = new URL(this.buildEmbedPath(found.item.path), window.location.origin)
        if (open) url.searchParams.set('open', open)
        else url.searchParams.delete('open')
        if (status) url.searchParams.set('status', status)
        else url.searchParams.delete('status')
        if (formId) url.searchParams.set('formId', String(formId))
        else url.searchParams.delete('formId')
        if (formNo) url.searchParams.set('formNo', String(formNo))
        else url.searchParams.delete('formNo')
        this.embedSrc = `${url.pathname}${url.search}`
      } catch (_) {
        this.embedSrc = this.buildEmbedPath(found.item.path)
      }
      this.persistLastPage(found.item.path)
      this.setSideCollapsed(true)
      // 若 iframe 已在外发泰国页，load 未必再触发，主动补发一次
      this.$nextTick(() => {
        if (this.outThEmbedActive) this.flushPendingOutThOpen()
      })
    },
    openOutThFromHome() {
      this.openOutThEmbed()
    },
    openOutThWithStatus(statusKey) {
      const status = String(statusKey || '').trim()
      if (!status || status === 'all') {
        this.openOutThEmbed()
        return
      }
      this.openOutThEmbed({ status })
    },
    openOutThAddMaterial() {
      this.openOutThEmbed({ open: 'addMaterial' })
    },
    openOutThExtendedEntry() {
      this.openOutThEmbed({ open: 'extendedEntry' })
    },
    /** PMC→新增物料；物料管理员→录入；超级管理员→无按钮 */
    resolveHomeBoardActionKind(me = {}) {
      if (this.authIsManager || me.isSuperAdmin || me.isGlobalManager) return ''
      if (me.isPmc || String(me.roleCode || '').toLowerCase() === 'pmc') return 'addMaterial'
      if (me.isMaterialAdmin || String(me.roleCode || '').toLowerCase() === 'material_admin') {
        return 'extendedEntry'
      }
      return ''
    },
    flushPendingOutThOpen() {
      if (!this.outThEmbedActive || !this.pendingOutThOpen) return
      const win = this.$refs.embedFrame?.contentWindow
      if (!win) return
      const payload = { ...this.pendingOutThOpen }
      // 保留到子页确认消费前：多次 flush 用同一动作；子页处理后会清 URL
      const send = () => {
        try {
          win.postMessage({ type: 'out-th-home-action', ...payload }, window.location.origin)
        } catch (_) {
          /* ignore */
        }
      }
      // 鉴权/首屏加载可能较慢，连发两次提高命中
      setTimeout(send, 200)
      setTimeout(() => {
        send()
        this.pendingOutThOpen = null
      }, 900)
    },
    async loadHomeBoard() {
      if (!this.authenticated) return
      if (!this.canShowOutThHome) {
        this.homeBoardScope = 'mine'
        this.homeBoardActionKind = ''
        this.homeBoardForm = emptyStatusBoardCounts()
        this.homeBoardDelay = { buckets: [], sampleCount: 0, ongoingCount: 0, averageDays: null }
        return
      }
      this.homeBoardLoading = true
      try {
        const [boardRes, meRes] = await Promise.all([
          getOutThHomeBoard(),
          getOutThPageAdminMe().catch(() => null)
        ])
        const data = boardRes?.data || boardRes || {}
        const me = meRes?.data || meRes || {}
        this.homeBoardScope = data.scope === 'all' ? 'all' : 'mine'
        this.homeBoardActionKind = this.resolveHomeBoardActionKind(me)
        this.homeBoardForm = {
          ...emptyStatusBoardCounts(),
          ...(data.form || {})
        }
        this.homeBoardDelay = {
          buckets: Array.isArray(data.delay?.buckets) ? data.delay.buckets : [],
          sampleCount: Number(data.delay?.sampleCount) || 0,
          ongoingCount: Number(data.delay?.ongoingCount) || 0,
          averageDays: data.delay?.averageDays ?? null
        }
      } catch (_) {
        this.homeBoardScope = 'mine'
        this.homeBoardActionKind = ''
        this.homeBoardForm = emptyStatusBoardCounts()
        this.homeBoardDelay = { buckets: [], sampleCount: 0, ongoingCount: 0, averageDays: null }
      } finally {
        this.homeBoardLoading = false
      }
    },
    onEmbedMessage(ev) {
      if (ev.origin !== window.location.origin) return
      if (ev.data?.type === FV_REQUEST_PARENT_AUTH_MSG) {
        this.postEmbedAuth()
        return
      }
      if (ev.data?.type === FV_CHILD_AUTH_EXPIRED_MSG) {
        this.onChildAuthExpired()
        return
      }
      if (ev.data?.type !== 'out-th-status-board-state') return
      if (!this.outThEmbedActive) return
      const stats = ev.data.stats
      if (stats?.form) {
        this.outThStatusBoardStats = {
          form: { ...stats.form },
          todoMarked: Number(stats.todoMarked) || 0
        }
      }
      this.outThStatusBoardActiveKey = ev.data.activeKey ?? ''
    },
    onChildAuthExpired() {
      // iframe 内接口 401：父页同步退出，避免顶栏仍显示已登录
      notifyAuthExpired()
      this.authenticated = false
      this.authUsername = ''
      this.authIsManager = false
      this.onLogout()
    },
    async loadVisiblePages() {
      try {
        const data = await fetchMyVisiblePages()
        const keys = Array.isArray(data?.pageKeys) ? data.pageKeys : []
        if (data?.isManager) {
          this.authIsManager = true
        }
        this.visiblePageKeys = new Set(keys)
      } catch (_) {
        // 接口失败时不拦菜单，避免整站不可用
        this.visiblePageKeys = null
      }
    },
    async loadProfile() {
      this.profileLoading = true
      try {
        const data = await fetchCurrentUser()
        const merged = data || {}
        // 兼容旧 /me：useCount/loginAt
        if (merged.loginCount == null && merged.useCount != null) {
          merged.loginCount = merged.useCount
        }
        if (!merged.lastLoginAt) {
          merged.lastLoginAt = merged.loginAt || merged.lastUsedAt || null
        }
        this.profile = merged
        if (merged?.username) this.authUsername = merged.username
        if (typeof merged?.isManager === 'boolean') {
          this.authIsManager = merged.isManager
        } else if (readIsManager()) {
          this.authIsManager = true
        }
        this.applyFileVaultBadge()
      } catch (_) {
        const name = String(this.authUsername || getUsername() || '').trim()
        const mgr = !!(this.authIsManager || readIsManager())
        if (name) this.authUsername = name
        this.authIsManager = mgr
        this.profile = {
          username: name,
          isManager: mgr,
          enabled: true
        }
        this.applyFileVaultBadge()
      } finally {
        this.profileLoading = false
      }
    },
    applyFileVaultBadge() {
      const fvItem = this.moduleGroups
        .flatMap((g) => g.items)
        .find((i) => i.path.includes('fileVault'))
      if (!fvItem) return
      if (this.authenticated && this.authUsername) {
        fvItem.badge = this.authIsManager ? '已登录·管理员' : '已登录'
        fvItem.badgeType = 'success'
        fvItem.hint = `${this.authUsername} · 与本页共用登录态`
      } else {
        fvItem.badge = '需登录'
        fvItem.badgeType = 'warning'
        fvItem.hint = '与本页共用登录态'
      }
    },
    onSideSelect(index) {
      if (index === 'personal-center') {
        this.goHome()
        this.setSideCollapsed(true)
        return
      }
      const m = String(index).match(/^g(\d+):(\d+)$/)
      if (!m) return
      this.openItem(Number(m[1]), Number(m[2]))
    },
    buildEmbedPath(path) {
      let raw = String(path || '').trim()
      if (!raw.startsWith('/')) raw = `/${raw}`
      if (!raw.endsWith('/')) raw = `${raw}/`
      try {
        const url = new URL(raw, window.location.origin)
        url.searchParams.set('embed', '1')
        return `${url.pathname}${url.search}${url.hash}`
      } catch (_) {
        return `${raw}?embed=1`
      }
    },
    openItem(gi, ii, opts = {}) {
      const item = this.moduleGroups[gi]?.items?.[ii]
      if (!item) return
      this.activeGroupIndex = gi
      this.activeItemIndex = ii
      this.embedSrc = this.buildEmbedPath(item.path)
      this.persistLastPage(item.path)
      if (!opts.keepSide) this.setSideCollapsed(true)
    },
    goHome() {
      this.embedSrc = ''
      this.activeGroupIndex = -1
      this.activeItemIndex = -1
      this.pendingOutThOpen = null
      this.persistLastPage('')
      this.loadProfile()
      this.loadHomeBoard()
    },
    persistLastPage(path) {
      const next = String(path || '').trim()
      try {
        if (next) sessionStorage.setItem(LAST_PAGE_KEY, next)
        else sessionStorage.removeItem(LAST_PAGE_KEY)
      } catch (_) {
        /* ignore */
      }
      try {
        const url = new URL(window.location.href)
        if (next) url.searchParams.set('page', next)
        else url.searchParams.delete('page')
        const qs = url.searchParams.toString()
        window.history.replaceState(null, '', `${url.pathname}${qs ? `?${qs}` : ''}${url.hash}`)
      } catch (_) {
        /* ignore */
      }
    },
    readLastPage() {
      try {
        const q = new URLSearchParams(window.location.search).get('page')
        if (q) return String(q).trim()
      } catch (_) {
        /* ignore */
      }
      try {
        return String(sessionStorage.getItem(LAST_PAGE_KEY) || '').trim()
      } catch (_) {
        return ''
      }
    },
    findMenuItem(path) {
      const want = String(path || '').trim()
      if (!want) return null
      const groups = this.filteredGroups || []
      let fallback = null
      for (const group of groups) {
        for (const item of group.items || []) {
          const p = String(item?.path || '')
          if (p === want) {
            return { gi: item._gi, ii: item._ii }
          }
          if (
            !fallback &&
            p &&
            (want.startsWith(p) || p.startsWith(want.split('?')[0]))
          ) {
            fallback = { gi: item._gi, ii: item._ii }
          }
        }
      }
      return fallback
    },
    restoreLastPage() {
      let formId = ''
      let formNo = ''
      try {
        const q = new URLSearchParams(window.location.search)
        formId = String(q.get('formId') || '').trim()
        formNo = String(q.get('formNo') || '').trim()
      } catch (_) {
        /* ignore */
      }
      if (formId || formNo) {
        this.openOutThEmbed({ formId, formNo })
        try {
          const url = new URL(window.location.href)
          url.searchParams.delete('formId')
          url.searchParams.delete('formNo')
          const qs = url.searchParams.toString()
          window.history.replaceState(null, '', `${url.pathname}${qs ? `?${qs}` : ''}${url.hash}`)
        } catch (_) {
          /* ignore */
        }
        return
      }
      const path = this.readLastPage()
      if (!path) return
      const found = this.findMenuItem(path)
      if (!found) return
      this.openItem(found.gi, found.ii, { keepSide: true })
    },
    openInNewTab(path) {
      window.open(path, '_blank')
    }
  }
}
</script>

<style scoped>
.main-root {
  --main-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --main-paper: #f5f0e6;
  --main-surface: #fffdf8;
  --main-text: #2c2820;
  --main-text-secondary: #6b6458;
  --main-text-tertiary: #9a9286;
  --main-primary: #b8956a;
  --main-border: #e6ddd0;
  --main-side-bg: #e8f2fb;
  --main-menu-l1: #d4e8f8;
  --main-menu-l2: #eef6fc;
  --main-menu-hover: #c8dff3;
  --main-menu-active: #b7d6f0;

  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: var(--main-font);
  font-size: 14px;
  color: var(--main-text);
  background: var(--main-paper);
}

.main-side-toggle {
  position: fixed;
  top: 50%;
  transform: translateY(-50%);
  z-index: 2147483000;
  width: 28px;
  height: 56px;
  padding: 0;
  border: 1px solid #9bbfdc;
  border-radius: 8px;
  background: linear-gradient(180deg, #f4f9fd 0%, #dcecf8 100%);
  color: #1f4e79;
  font-size: 16px;
  font-weight: 700;
  line-height: 1;
  cursor: pointer;
  box-shadow: 0 4px 14px rgba(40, 80, 120, 0.22);
  transition: left 0s, background 0.15s ease;
}

.main-side-toggle.is-collapsed {
  border-color: #b8956a;
  color: #a67c52;
  background: linear-gradient(180deg, #fffdf8 0%, #f0e4d0 100%);
}

.main-side-toggle:hover {
  background: linear-gradient(180deg, #ffffff 0%, #cfe4f5 100%);
}

.main-side-toggle.is-collapsed:hover {
  background: linear-gradient(180deg, #fffdf8 0%, #e8d9c0 100%);
}

.main-side-toggle:disabled {
  cursor: wait;
  opacity: 0.92;
}

.main-side-toggle :deep(.el-icon) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.main-side-hotzone {
  position: fixed;
  top: 0;
  left: 0;
  width: 14px;
  height: 100%;
  z-index: 2147482990;
  cursor: e-resize;
  background: transparent;
}

.main-layout {
  flex: 1;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: row;
  overflow: hidden;
}

.main-side {
  position: relative;
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  background: var(--main-side-bg);
  border-right: 1px solid #c5d9eb;
  min-height: 0;
  min-width: 0;
  overflow: hidden;
  will-change: width, flex-basis;
}

.main-side.anim-expand {
  transition: width 0.8s ease, flex-basis 0.8s ease, border-color 0.8s ease;
}

.main-side.anim-collapse {
  transition: width 0.28s ease, flex-basis 0.28s ease, border-color 0.28s ease;
}

.main-side.is-collapsed {
  border-right-color: transparent;
  pointer-events: none;
}

.main-side-search {
  flex-shrink: 0;
  padding: 8px 8px 6px;
  border-bottom: 1px solid #c5d9eb;
  background: #dff0fb;
}

.main-side-search :deep(.el-input__wrapper) {
  background: #f7fbfe;
  box-shadow: 0 0 0 1px #b9d4ea inset;
}

.main-side-search :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #7eb3d9 inset;
}

.main-side-nav {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 6px 6px 10px;
}

.main-side-empty {
  padding: 16px 8px;
  text-align: center;
  color: #7a93a8;
  font-size: 12px;
}

.main-side-resizer {
  position: absolute;
  top: 0;
  right: -3px;
  width: 6px;
  height: 100%;
  cursor: col-resize;
  z-index: 5;
  background: transparent;
}

.main-side-resizer:hover,
.main-side-resizer:active {
  background: rgba(90, 150, 200, 0.35);
}

.main-side-menu {
  border-right: none;
  background: transparent;
  --el-menu-bg-color: transparent;
  --el-menu-hover-bg-color: var(--main-menu-hover);
  --el-menu-active-color: #1f4e79;
  --el-menu-text-color: #243447;
  font-family: var(--main-font);
}

.main-side-menu :deep(.el-sub-menu__title),
.main-side-menu :deep(.el-menu-item) {
  height: 32px;
  line-height: 32px;
  border-radius: 6px;
  margin: 2px 0;
  font-size: 12px;
  font-weight: 700;
  color: #243447;
  padding-left: 10px !important;
  background: var(--main-menu-l1);
}

.main-side-menu :deep(.main-side-home-item) {
  height: 36px;
  line-height: 36px;
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 800;
  letter-spacing: 0.02em;
  color: #1f4e79;
  background: rgba(183, 214, 240, 0.55);
}

.main-side-menu :deep(.main-side-home-item.is-active) {
  background: var(--main-menu-active) !important;
  color: #1f4e79 !important;
}

.main-side-menu :deep(.el-sub-menu__title) {
  height: 36px;
  line-height: 36px;
  font-size: 13px;
  font-weight: 800;
  letter-spacing: 0.02em;
  background: var(--main-menu-l1);
}

.main-side-menu :deep(.el-sub-menu__title:hover) {
  background: var(--main-menu-hover) !important;
}

.main-side-menu :deep(.el-sub-menu__icon-arrow) {
  display: inline-block !important;
  right: 8px;
  margin-top: -6px;
  font-size: 12px;
  color: #5a7a96;
}

.main-side-menu :deep(.el-sub-menu .el-menu) {
  background: transparent !important;
}

.main-side-menu :deep(.el-sub-menu .el-menu-item) {
  padding-left: 22px !important;
  min-width: 0;
  height: 30px;
  line-height: 30px;
  font-size: 12px;
  font-weight: 650;
  background: var(--main-menu-l2);
}

.main-side-menu :deep(.el-sub-menu .el-menu-item:hover) {
  background: var(--main-menu-hover) !important;
}

.main-side-menu :deep(.el-menu-item.is-active) {
  background: var(--main-menu-active) !important;
  color: #1f4e79;
}

.main-side-item-text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.main-main {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  /* 全屏工作区：内边距收紧，避免 iframe 两侧再吃空白 */
  padding: 0;
  box-sizing: border-box;
  overflow: hidden;
}

.main-placeholder {
  flex: 1;
}

.main-main-header {
  flex-shrink: 0;
  margin: 0;
  padding: 10px 14px 8px;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.main-main-title {
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  color: var(--main-text);
  border-left: 3px solid var(--main-primary);
  padding-left: 10px;
  line-height: 1.3;
}

.main-main-desc {
  margin: 4px 0 0 13px;
  font-size: 12px;
  color: var(--main-text-tertiary);
}

.main-panel {
  position: relative;
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 0;
  overflow: hidden;
}

.main-panel:has(.main-home) {
  border: 0;
  background: transparent;
}

.main-embed {
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
  background: #fff;
}

.main-embed-clickcatch {
  position: absolute;
  inset: 0;
  z-index: 2;
  background: transparent;
  cursor: default;
}

.main-home {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  padding: 10px 12px 12px;
  background: linear-gradient(180deg, #f4f8fc 0%, #eef4f9 100%);
}

.main-cockpit {
  width: 100%;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
  overflow: hidden;
}

.main-cockpit-welcome {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 18px;
  border: 0;
  background: #fff;
  box-shadow: 0 10px 28px rgba(47, 95, 138, 0.08);
}

.main-cockpit-welcome-main {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.main-cockpit-avatar {
  width: 40px;
  height: 40px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  font-weight: 750;
  color: #fff;
  background: linear-gradient(135deg, #4d8bff, #2f6fed);
  box-shadow: 0 6px 14px rgba(47, 111, 237, 0.28);
  flex-shrink: 0;
}

.main-cockpit-hello {
  margin: 0;
  font-size: 16px;
  font-weight: 750;
  color: #1e293b;
  line-height: 1.2;
}

.main-cockpit-role {
  margin: 2px 0 0;
  font-size: 11px;
  font-weight: 650;
  color: #64748b;
}

.main-cockpit-role span {
  color: #94a3b8;
  font-weight: 600;
}

.main-cockpit-welcome-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: flex-end;
}

.main-cockpit-stat {
  min-width: 96px;
  padding: 8px 12px;
  border-radius: 14px;
  border: 0;
  background: #f5f8fd;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.main-cockpit-stat span {
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.03em;
  text-transform: uppercase;
  color: #94a3b8;
}

.main-cockpit-stat strong {
  font-size: 12px;
  font-weight: 720;
  color: #1e293b;
  font-variant-numeric: tabular-nums;
}

.main-cockpit-modules {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(12, minmax(0, 1fr));
  grid-template-rows: repeat(6, minmax(0, 1fr));
  gap: 10px;
  overflow: hidden;
}

.main-cockpit-tile {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.main-cockpit-tile > * {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.main-cockpit-pending {
  height: 100%;
  box-sizing: border-box;
  border-radius: 18px;
  border: 0;
  background: #fff;
  box-shadow: 0 10px 28px rgba(47, 95, 138, 0.08);
}

@media (max-width: 960px) {
  .main-cockpit-welcome {
    flex-direction: column;
    align-items: stretch;
  }

  .main-cockpit-welcome-stats {
    justify-content: flex-start;
  }
}

</style>

<style>
/* 管理中心：纸金暖调壳层 */
.main-paper-theme.fv-auth-shell-page,
.main-paper-theme .fv-auth-shell,
.main-paper-theme .fv-auth-shell-body {
  background: #f5f0e6 !important;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}
.main-paper-theme .page-header {
  background: #fffdf8;
  border-bottom: 1px solid #e6ddd0;
  box-shadow: none;
  padding: 4px 12px;
  min-height: 0;
  gap: 8px;
  position: relative;
}
.main-paper-theme.main-has-out-th-embed .page-header .header-extra {
  position: static;
  flex: 1 1 auto;
  min-width: 0;
  padding: 0;
  overflow: visible;
}
.main-header-status-center {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  z-index: 1;
  max-width: min(720px, calc(100vw - 360px));
  pointer-events: none;
}
.main-header-status-center > * {
  pointer-events: auto;
}
.main-out-th-guide-btn {
  height: 28px;
  padding: 0 12px;
  border: 1px solid #a67c52;
  border-radius: 8px;
  background: linear-gradient(180deg, #c9a87c 0%, #b8956a 100%);
  color: #fff;
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0.02em;
  cursor: pointer;
  box-shadow: 0 1px 2px rgba(140, 100, 50, 0.25);
  white-space: nowrap;
}
.main-out-th-guide-btn:hover {
  background: linear-gradient(180deg, #d4b48a 0%, #c9a87c 100%);
  color: #fff;
}
.main-paper-theme .page-header .title {
  color: #2c2820;
  border-left: 3px solid #b8956a !important;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.02em;
  padding-left: 8px;
  line-height: 1.2;
}
.main-paper-theme .page-header .header-leading {
  margin-left: 8px;
  padding-left: 10px;
  border-left-color: #d9cfc0;
}
.main-paper-theme .page-header .header-extra {
  justify-content: flex-end;
  padding: 0 4px 0 0;
}
.main-paper-theme .user-avatar {
  background: linear-gradient(135deg, #b8956a, #c9a87c) !important;
  width: 24px;
  height: 24px;
  font-size: 11px;
}
.main-paper-theme .user-name {
  color: #6b6458;
  font-size: 12px;
}
.main-paper-theme .user-trigger {
  padding: 2px 6px 2px 2px;
  gap: 6px;
}
</style>
