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
          <div class="main-side-brand">
            <div class="main-side-brand-logo" aria-hidden="true">
              <svg viewBox="0 0 24 24" width="22" height="22" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M3 17.5 8.2 9.2l3.3 4.4 2.2-3.1L21 17.5H3Z" fill="#fff"/>
                <path d="M13.2 8.2 16.6 4.2l4.4 6.2" fill="#fff" opacity="0.72"/>
              </svg>
            </div>
            <div class="main-side-brand-text">
              <strong>PMC系统管理中心</strong>
            </div>
          </div>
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
                <span class="main-side-group-title">
                  <span class="main-side-group-ic" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M4 11.2 12 4l8 7.2"/><path d="M6.5 10.2V20h11V10.2"/></svg>
                  </span>
                  <span class="main-side-item-text" title="个人中心">个人中心</span>
                </span>
              </el-menu-item>
              <el-sub-menu
                v-for="group in filteredGroups"
                :key="group.key"
                :index="group.key"
              >
                <template #title>
                  <span class="main-side-group-title">
                    <span class="main-side-group-ic" aria-hidden="true">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" v-html="groupIconSvg(group.title)"></svg>
                    </span>
                    <span class="main-side-group-text">{{ group.title }}</span>
                  </span>
                </template>
                <template v-if="group.sections && group.sections.length">
                  <el-sub-menu
                    v-for="sec in group.sections"
                    :key="sec.key"
                    :index="sec.key"
                  >
                    <template #title>
                      <span>{{ sec.title }}</span>
                    </template>
                    <el-menu-item
                      v-for="item in sec.items"
                      :key="item.key"
                      :index="item.key"
                    >
                      <span class="main-side-item-text" :title="item.label">{{ item.desc }}</span>
                    </el-menu-item>
                  </el-sub-menu>
                </template>
                <template v-else>
                  <el-menu-item
                    v-for="item in group.items"
                    :key="item.key"
                    :index="item.key"
                  >
                    <span class="main-side-item-text" :title="item.label">{{ item.desc }}</span>
                  </el-menu-item>
                </template>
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
            <header v-if="!embedSrc" class="main-main-header main-dash-page-head">
              <div class="main-main-header-text">
                <h2 class="main-main-title">{{ currentTitle }}</h2>
                <p v-if="currentDesc" class="main-main-desc">{{ currentDesc }}</p>
              </div>
              <div class="main-dash-head-meta">
                <span class="main-dash-head-date">{{ dashboardDateLabel }}</span>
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
              <div v-if="!embedSrc" class="main-home">
                <div class="home-stage">
                  <section v-if="canShowOutThHome" class="home-forms" aria-label="外发表单">
                    <span class="home-forms-label">
                      <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M7 3.5h7l5 5V20a1.5 1.5 0 0 1-1.5 1.5h-10.5A1.5 1.5 0 0 1 5.5 20V5A1.5 1.5 0 0 1 7 3.5Z"/><path d="M14 3.5V9h5.5"/><path d="M8.5 13h7M8.5 16.5h5"/></svg>
                      外发表单
                    </span>
                    <div class="home-kpi-row">
                      <button
                        v-for="card in homeOutThKpis"
                        :key="card.key"
                        type="button"
                        class="home-kpi"
                        :class="card.tone"
                        @click="openOutThWithStatus(card.key === 'all' ? '' : card.key)"
                      >
                        <span>{{ card.label }}</span>
                        <strong>{{ card.count }}</strong>
                      </button>
                    </div>
                  </section>
                  <div class="home-welcome">
                    <div class="home-art" aria-hidden="true">
                      <svg viewBox="0 0 320 230" width="320" height="230">
                        <defs>
                          <linearGradient id="homeFolderFace" x1="0" y1="0" x2="0" y2="1">
                            <stop offset="0" stop-color="#b7eef4"/>
                            <stop offset="1" stop-color="#6ec4d4"/>
                          </linearGradient>
                          <linearGradient id="homeFolderSide" x1="0" y1="0" x2="1" y2="1">
                            <stop offset="0" stop-color="#4aa8bc"/>
                            <stop offset="1" stop-color="#2d879c"/>
                          </linearGradient>
                          <linearGradient id="homePaper" x1="0" y1="0" x2="0" y2="1">
                            <stop offset="0" stop-color="#ffffff"/>
                            <stop offset="1" stop-color="#e7f6f8"/>
                          </linearGradient>
                          <filter id="homeSoft" x="-20%" y="-20%" width="140%" height="140%">
                            <feDropShadow dx="0" dy="8" stdDeviation="6" flood-color="#1a6d80" flood-opacity="0.18"/>
                          </filter>
                        </defs>
                        <ellipse cx="160" cy="198" rx="92" ry="14" fill="#c5e4ea" opacity="0.85"/>
                        <path d="M214 118 248 96v78l-34 22Z" fill="url(#homeFolderSide)"/>
                        <path filter="url(#homeSoft)" d="M72 108h132l16 18v64a14 14 0 0 1-14 14H70a14 14 0 0 1-14-14v-68a14 14 0 0 1 16-14Z" fill="url(#homeFolderFace)"/>
                        <path d="M72 108h58l16 18h62l-8-6a14 14 0 0 0-10-4H72Z" fill="#e9fbfe"/>
                        <g filter="url(#homeSoft)">
                          <rect x="118" y="46" width="92" height="78" rx="8" fill="url(#homePaper)" transform="rotate(-6 164 85)"/>
                          <rect x="132" y="62" width="52" height="7" rx="3" fill="#8fd0da" transform="rotate(-6 158 65)"/>
                          <rect x="134" y="76" width="38" height="5" rx="2.5" fill="#c5e6ec" transform="rotate(-6 153 78)"/>
                          <rect x="136" y="88" width="46" height="5" rx="2.5" fill="#c5e6ec" transform="rotate(-6 159 90)"/>
                        </g>
                        <path d="M228 62c34 6 48 34 40 62" fill="none" stroke="#5ec8be" stroke-width="3.2" stroke-linecap="round"/>
                        <path d="M58 132l14-8 14 8v14l-14 8-14-8Z" fill="#7fd4cc"/>
                        <path d="M72 124l14 8v14l-14 8Z" fill="#4eaea6"/>
                        <path d="M236 142l12-7 12 7v12l-12 7-12-7Z" fill="#d4f3f6"/>
                        <path d="M248 135l12 7v12l-12 7Z" fill="#8ec9d4"/>
                      </svg>
                    </div>
                    <h2>WELCOME!</h2>
                    <p class="home-stage-kicker">PMC系统管理中心</p>
                    <span class="home-stage-rule" aria-hidden="true"></span>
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
  components: { FileVaultAuthShell, Expand, Fold, OutThStatusBoard },
  data() {
    return {
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      activeGroupIndex: -1,
      activeSectionIndex: -1,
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
      homePva: { stockText: '—', wipText: '—', opoText: '—', totalText: '—', versionNo: '' },
      pendingOutThOpen: null,
      moduleGroups: [
        {
          title: '数据与计划',
          items: [
            { pageKey: 'budget', label: 'Budget 总览与数据管理', desc: '预算总览', path: '/budget/', type: 'primary' },
            { pageKey: 'outTH', label: '外发泰国-台账', desc: '外发泰国', path: '/outTH', type: 'warning' },
            { pageKey: 'materialCost', label: '月度物料成本', desc: '月度物耗', path: '/materialCost', type: 'primary' }
          ]
        },
        {
          title: '料号查询',
          items: [
            {
              pageKey: 'mtrPartQuery',
              label: '按料号批量查询项目/制造商信息',
              desc: '料号对应项目查询',
              path: '/mtrPartQuery/',
              type: 'primary',
              hint: '支持粘贴料号或 Excel 导入'
            },
            {
              pageKey: 'modelProjQuery',
              label: 'ICoRD 机种、项目与物料对应关系',
              desc: '机种项目物料关系查询',
              path: 'https://rdcs.innolight.com:20080/vue/old-vue2/#/Model/ModelProjQuery',
              type: 'primary',
              hint: 'ICoRD 机种项目物料关系（内嵌打开，需网络可达）'
            }
          ]
        },
        {
          title: 'MRP',
          sections: [
            {
              title: 'MRP数据源',
              items: [
                { pageKey: 'materialStockExport', label: '材料库存导出', desc: '材料库存', path: '/materialStockExport/', type: 'primary', hint: 'FLUX 材料库存按天快照解析与查询' },
                { pageKey: 'rdDemandShare', label: 'RD需求汇总：共享目录 xlsx，按导入日留档', desc: 'RD需求共享', path: '/rdDemandShare/', type: 'primary', hint: '共享目录 xlsx 按文件大小变化入库，sheet 为标签' }
              ]
            },
            {
              title: '计划输入',
              items: [
                {
                  label: '投产需求汇总：全员浏览 / 全量维护',
                  desc: '投产需求汇总',
                  path: '/pvaProdDemandPlan/',
                  type: 'warning',
                  hint: '登录即可看全版本；上传/全量导出仍限维护账号'
                },
                {
                  pageKey: 'pvaProdDemandPlanPersonal',
                  label: '投产需求个人填写：PC 权限 · 计划输入与良率',
                  desc: '投产需求个人填写',
                  path: '/pvaProdDemandPlanPersonal/',
                  type: 'warning',
                  hint: '导出 .xlsm 宏提交；仅本人 PC 与关联项目良率'
                }
              ]
            }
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
      const itemVisible = (item, group, sectionTitle = '') => {
        if (group.requireSuperAdmin) {
          if (!kw) return true
          return (
            fuzzyMatchUsername(item.desc, kw) ||
            fuzzyMatchUsername(item.label, kw) ||
            fuzzyMatchUsername(group.title, kw) ||
            fuzzyMatchUsername(sectionTitle, kw) ||
            fuzzyMatchUsername(item.hint || '', kw) ||
            String(item.path || '').toLowerCase().includes(kw.toLowerCase())
          )
        }
        if (item.pageKey === 'pvaUpload' && !this.canOpenPvaUpload) return false
        if (!this.authIsManager && visible && item.pageKey
            && !this.canShowPortalItem(item.pageKey, visible)) {
          return false
        }
        if (!kw) return true
        return (
          fuzzyMatchUsername(item.desc, kw) ||
          fuzzyMatchUsername(item.label, kw) ||
          fuzzyMatchUsername(group.title, kw) ||
          fuzzyMatchUsername(sectionTitle, kw) ||
          fuzzyMatchUsername(item.hint || '', kw) ||
          String(item.path || '').toLowerCase().includes(kw.toLowerCase())
        )
      }
      return this.moduleGroups
        .map((group, gi) => {
          if (group.requireSuperAdmin && !this.authIsManager) {
            return { title: group.title, key: this.groupKey(gi), _gi: gi, items: [], sections: [] }
          }
          if (group.sections?.length) {
            const sections = group.sections
              .map((sec, si) => {
                const items = (sec.items || [])
                  .map((item, ii) => ({
                    ...item,
                    key: this.itemKey(gi, ii, si),
                    _gi: gi,
                    _si: si,
                    _ii: ii
                  }))
                  .filter((item) => itemVisible(item, group, sec.title))
                return {
                  title: sec.title,
                  key: this.sectionKey(gi, si),
                  items
                }
              })
              .filter((s) => s.items.length > 0)
            return {
              title: group.title,
              key: this.groupKey(gi),
              _gi: gi,
              items: [],
              sections
            }
          }
          const items = (group.items || [])
            .map((item, ii) => ({
              ...item,
              key: this.itemKey(gi, ii),
              _gi: gi,
              _si: -1,
              _ii: ii
            }))
            .filter((item) => itemVisible(item, group))
          return {
            title: group.title,
            key: this.groupKey(gi),
            _gi: gi,
            items,
            sections: []
          }
        })
        .filter((g) => g.items.length > 0 || (g.sections && g.sections.length > 0))
    },
    menuOpeneds() {
      // 有搜索时展开命中分组；平时默认折叠
      if (!String(this.menuKeyword || '').trim()) return []
      const keys = []
      for (const g of this.filteredGroups) {
        keys.push(g.key)
        for (const s of g.sections || []) keys.push(s.key)
      }
      return keys
    },
    menuOpenKey() {
      return this.menuOpeneds.join('|') + '|' + this.menuKeyword
    },
    sideActive() {
      if (!this.embedSrc) return 'personal-center'
      if (this.activeGroupIndex < 0 || this.activeItemIndex < 0) return ''
      return this.itemKey(this.activeGroupIndex, this.activeItemIndex, this.activeSectionIndex)
    },
    canOpenPvaUpload() {
      const name = String(this.authUsername || '').trim().toLowerCase()
      return name === '赵永晓'.toLowerCase() || name === 'admin'
    },
    currentItem() {
      if (this.activeGroupIndex < 0 || this.activeItemIndex < 0) return null
      return this.resolveMenuItem(this.activeGroupIndex, this.activeSectionIndex, this.activeItemIndex)
    },
    currentTitle() {
      if (!this.embedSrc) return '工作台'
      return this.currentItem?.desc || '模块'
    },
    shellTitle() {
      if (!this.embedSrc) return 'PMC系统管理中心'
      return this.currentItem?.label || this.currentItem?.desc || '模块'
    },
    currentDesc() {
      if (!this.embedSrc) return ''
      return this.currentItem?.label || this.currentItem?.hint || ''
    },
    dashboardDateLabel() {
      const d = new Date()
      const pad = (n) => String(n).padStart(2, '0')
      return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
    },
    canShowOutThHome() {
      if (this.authIsManager) return true
      if (!this.visiblePageKeys) return true
      return this.canShowPortalItem('outTH', this.visiblePageKeys)
    },
    canShowPvaTop() {
      return this.hasHomePage('pvaDashboard') || this.hasHomePage('pvaReport')
    },
    canShowPvaStock() {
      return this.canShowPvaTop || this.hasHomePage('pvaInventoryEdit')
    },
    canShowPvaOpo() {
      return this.canShowPvaTop || this.hasHomePage('pvaOpoEdit')
    },
    canShowPvaGlance() {
      return this.canShowPvaTop || this.canShowPvaStock || this.canShowPvaOpo
    },
    homeOutThKpis() {
      if (!this.canShowOutThHome) return []
      return buildStatusBoardCards(this.homeBoardForm || {})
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
    sectionKey(gi, si) {
      return `g${gi}:s${si}`
    },
    itemKey(gi, ii, si = -1) {
      if (si >= 0) return `g${gi}:s${si}:${ii}`
      return `g${gi}:${ii}`
    },
    resolveMenuItem(gi, si, ii) {
      const group = this.moduleGroups[gi]
      if (!group) return null
      if (si >= 0 && group.sections?.length) {
        return group.sections[si]?.items?.[ii] || null
      }
      return group.items?.[ii] || null
    },
    flatGroupItems(group) {
      if (group?.sections?.length) {
        return group.sections.flatMap((s) => s.items || [])
      }
      return group?.items || []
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
      if (pageKey === 'pvaProdDemandPlan') {
        return true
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
      this.activeSectionIndex = -1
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
      this.activeSectionIndex = -1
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
        .flatMap((g) => this.flatGroupItems(g))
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
      const nested = String(index).match(/^g(\d+):s(\d+):(\d+)$/)
      if (nested) {
        this.openItem(Number(nested[1]), Number(nested[3]), {}, Number(nested[2]))
        return
      }
      const flat = String(index).match(/^g(\d+):(\d+)$/)
      if (flat) {
        this.openItem(Number(flat[1]), Number(flat[2]))
      }
    },
    buildEmbedPath(path) {
      let raw = String(path || '').trim()
      if (/^https?:\/\//i.test(raw)) {
        return raw
      }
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
    hasHomePage(pageKey) {
      if (this.authIsManager) return true
      if (!this.visiblePageKeys) return true
      return this.canShowPortalItem(pageKey, this.visiblePageKeys)
    },
    onHomePvaSummary(summary) {
      this.homePva = {
        stockText: summary?.stockText || '—',
        wipText: summary?.wipText || '—',
        opoText: summary?.opoText || '—',
        totalText: summary?.totalText || '—',
        versionNo: summary?.versionNo || ''
      }
    },
    openMenuPath(path) {
      const found = this.findMenuItem(path)
      if (!found) return
      this.openItem(found.gi, found.ii, {}, found.si ?? -1)
    },
    openPortalItem(item) {
      if (!item || item._gi == null || item._ii == null) return
      this.openItem(item._gi, item._ii, {}, item._si >= 0 ? item._si : -1)
    },
    openItem(gi, ii, opts = {}, si = -1) {
      const item = this.resolveMenuItem(gi, si, ii)
      if (!item) return
      this.activeGroupIndex = gi
      this.activeSectionIndex = si
      this.activeItemIndex = ii
      this.embedSrc = this.buildEmbedPath(item.path)
      this.persistLastPage(item.path)
      if (!opts.keepSide) this.setSideCollapsed(true)
    },
    goHome() {
      this.embedSrc = ''
      this.activeGroupIndex = -1
      this.activeSectionIndex = -1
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
      const scan = (list) => {
        for (const item of list || []) {
          const p = String(item?.path || '')
          if (p === want) {
            return { gi: item._gi, si: item._si ?? -1, ii: item._ii }
          }
          if (
            !fallback &&
            p &&
            (want.startsWith(p) || p.startsWith(want.split('?')[0]))
          ) {
            fallback = { gi: item._gi, si: item._si ?? -1, ii: item._ii }
          }
        }
        return null
      }
      for (const group of groups) {
        const hit = scan(group.items)
        if (hit) return hit
        for (const sec of group.sections || []) {
          const secHit = scan(sec.items)
          if (secHit) return secHit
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
      this.openItem(found.gi, found.ii, { keepSide: true }, found.si ?? -1)
    },
    openInNewTab(path) {
      window.open(path, '_blank')
    },
    groupIconSvg(title) {
      const icons = {
        '数据与计划': '<ellipse cx="12" cy="7" rx="7" ry="2.6"/><path d="M5 7v10c0 1.5 3.1 2.7 7 2.7s7-1.2 7-2.7V7"/><path d="M5 12c0 1.5 3.1 2.6 7 2.6s7-1.1 7-2.6"/>',
        料号查询: '<path d="m12 4 7 3.5L12 11 5 7.5 12 4Z"/><path d="m5 12 7 3.5L19 12"/><path d="m5 16.2 7 3.5 7-3.5"/>',
        MRP: '<circle cx="12" cy="12" r="3"/><path d="M12 3.8v2.2M12 18v2.2M3.8 12h2.2M18 12h2.2M6.1 6.1l1.6 1.6M16.3 16.3l1.6 1.6M17.9 6.1l-1.6 1.6M7.7 16.3l-1.6 1.6"/>',
        项目价值分析: '<path d="M5 19V9"/><path d="M10 19V5"/><path d="M15 19v-6"/><path d="M20 19V8"/><path d="M3.5 19h17"/>',
        瓶颈: '<path d="M12 4 3.8 19h16.4L12 4Z"/><path d="M12 10v4.2"/><path d="M12 16.6h.01"/>',
        脚本与工具: '<path d="m8 8-4 4 4 4"/><path d="m16 8 4 4-4 4"/>',
        测试页面: '<path d="M9 3h6"/><path d="M10 3v6.2L5.2 19a2 2 0 0 0 1.8 2.8h10a2 2 0 0 0 1.8-2.8L14 9.2V3"/>',
        文件与版本: '<path d="M4 8a2 2 0 0 1 2-2h4l2 2h6a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2Z"/>',
        其他: '<circle cx="6" cy="12" r="1.4"/><circle cx="12" cy="12" r="1.4"/><circle cx="18" cy="12" r="1.4"/>',
        系统与权限: '<path d="M12 3.5 5.5 6.2v5.6c0 3.8 2.6 6.6 6.5 7.7 3.9-1.1 6.5-3.9 6.5-7.7V6.2L12 3.5Z"/>'
      }
      return icons[title] || icons['其他']
    }
  }
}
</script>

<style scoped>
.main-root {
  --main-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --main-paper: #f5f7f9;
  --main-surface: #ffffff;
  --main-text: #1f2d38;
  --main-text-secondary: #5f7280;
  --main-text-tertiary: #8b9ba6;
  --main-primary: #149eae;
  --main-primary-deep: #0f7f8d;
  --main-border: #e6eef1;
  --main-side-bg: #103e4c;
  --main-menu-l1: transparent;
  --main-menu-l2: transparent;
  --main-menu-hover: rgba(255, 255, 255, 0.08);
  --main-menu-active: #1a93a2;
  --main-side-text: rgba(255, 255, 255, 0.92);
  --main-side-text-muted: rgba(255, 255, 255, 0.55);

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
  border: 1px solid rgba(255, 255, 255, 0.22);
  border-radius: 8px;
  background: #103e4c;
  color: #fff;
  font-size: 16px;
  font-weight: 700;
  line-height: 1;
  cursor: pointer;
  box-shadow: 0 4px 14px rgba(40, 80, 120, 0.22);
  transition: left 0s, background 0.15s ease;
}

.main-side-toggle.is-collapsed {
  border-color: var(--main-primary);
  color: var(--main-primary);
  background: linear-gradient(180deg, #ffffff 0%, #eef1f6 100%);
}

.main-side-toggle:hover {
  background: #185266;
}

.main-side-toggle.is-collapsed:hover {
  background: linear-gradient(180deg, #ffffff 0%, #e8f4f2 100%);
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
  border-right: 1px solid #7eb8c4;
  box-shadow: 1px 0 0 rgba(255, 255, 255, 0.16);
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

.main-side-brand {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 14px 12px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.14);
}

.main-side-brand-logo {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: #14b4c4;
  box-shadow: none;
  flex-shrink: 0;
}

.main-side-brand-text {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
  line-height: 1.2;
}

.main-side-brand-text strong {
  font-size: 17px;
  font-weight: 700;
  color: #fff;
  letter-spacing: 0.02em;
  line-height: 1.25;
}

.main-side-brand-text span {
  font-size: 12px;
  font-weight: 450;
  color: rgba(255, 255, 255, 0.62);
  letter-spacing: 0.04em;
}

.main-side-search {
  flex-shrink: 0;
  padding: 8px 10px 8px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.14);
  background: transparent;
}

.main-side-search :deep(.el-input__wrapper) {
  background: rgba(0, 0, 0, 0.22);
  box-shadow: none;
  border-radius: 10px;
}

.main-side-search :deep(.el-input__inner) {
  color: #fff;
}

.main-side-search :deep(.el-input__inner::placeholder) {
  color: rgba(255, 255, 255, 0.45);
}

.main-side-search :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #fff inset;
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
  color: rgba(255, 255, 255, 0.8);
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
  --el-menu-active-color: #fff;
  --el-menu-text-color: var(--main-side-text);
  font-family: var(--main-font);
}

.main-side-menu :deep(.el-sub-menu) {
  margin: 0;
  padding: 0;
  background: transparent;
}

.main-side-menu :deep(.el-sub-menu__title),
.main-side-menu :deep(.el-menu-item) {
  height: 42px;
  line-height: 42px;
  border-radius: 10px;
  margin: 2px 6px;
  font-size: 15px;
  font-weight: 500;
  letter-spacing: 0.03em;
  color: #fff;
  padding-left: 12px !important;
  background: transparent;
}

.main-side-menu :deep(.el-sub-menu__title) {
  color: #fff !important;
  background: transparent !important;
  box-shadow: none;
}

.main-side-menu :deep(.main-side-home-item) {
  height: 42px;
  line-height: 42px;
  margin: 2px 8px 6px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: #fff;
  background: transparent;
  box-shadow: none;
  padding-left: 12px !important;
}

.main-side-menu :deep(.main-side-home-item.is-active) {
  background: #1a93a2 !important;
  color: #fff !important;
  border-radius: 10px;
}

.main-side-menu :deep(.el-sub-menu__title .main-side-group-title) {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.main-side-menu :deep(.main-side-group-ic) {
  width: 18px;
  height: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: transparent;
  flex-shrink: 0;
}

.main-side-menu :deep(.main-side-group-ic svg) {
  width: 18px;
  height: 18px;
  display: block;
}

.main-side-menu :deep(.main-side-home-item .main-side-group-ic) {
  background: transparent;
  color: #fff;
}

.main-side-menu :deep(.main-side-home-item .main-side-group-title) {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.main-side-menu :deep(.el-sub-menu__title .main-side-group-text) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.main-side-menu :deep(.el-sub-menu__title:hover) {
  background: var(--main-menu-hover) !important;
}

.main-side-menu :deep(.el-sub-menu__icon-arrow) {
  display: inline-block !important;
  right: 10px;
  margin-top: -7px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.55);
}

.main-side-menu :deep(.el-sub-menu .el-menu) {
  margin: 0 10px 8px 28px;
  padding: 4px 0 2px;
  border-left: 1px solid rgba(255, 255, 255, 0.18);
  background: transparent !important;
}

.main-side-menu :deep(.el-sub-menu .el-menu-item) {
  padding-left: 14px !important;
  min-width: 0;
  height: 32px;
  line-height: 32px;
  margin: 2px 8px;
  border-radius: 8px;
  font-size: 14px;
  font-weight: 500;
  letter-spacing: 0.02em;
  color: rgba(255, 255, 255, 0.9);
  background: rgba(255, 255, 255, 0.06);
}

.main-side-menu :deep(.el-sub-menu .el-menu-item:hover) {
  background: var(--main-menu-hover) !important;
}

.main-side-menu :deep(.el-sub-menu .el-sub-menu > .el-sub-menu__title) {
  padding-left: 14px !important;
  min-width: 0;
  height: 32px;
  line-height: 32px;
  margin: 2px 8px;
  border-radius: 8px;
  font-size: 14px;
  font-weight: 500;
  letter-spacing: 0.01em;
  color: rgba(255, 255, 255, 0.72) !important;
  background: transparent !important;
  box-shadow: none;
}

.main-side-menu :deep(.el-sub-menu .el-sub-menu .el-menu-item) {
  padding-left: 14px !important;
  font-size: 14px;
  font-weight: 500;
  letter-spacing: 0.02em;
}

.main-side-menu :deep(.el-menu-item.is-active) {
  background: rgba(255, 255, 255, 0.1) !important;
  color: #fff;
  font-weight: 600;
  box-shadow: none;
}

.main-side-menu :deep(.main-side-home-item.is-active) {
  background: #1a93a2 !important;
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

.main-main:has(.main-home) {
  margin: 10px 12px 10px 10px;
  border: 1px solid #b7d0d8;
  border-radius: 16px;
  background: #f7fbfc;
  box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.6) inset;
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

.main-dash-page-head {
  align-items: center;
  min-height: 52px;
  margin: 12px 16px 0;
  padding: 0 18px;
  background: linear-gradient(90deg, #e2f1f6 0%, #fff 58%);
  border: 1px solid #bcd8e2;
  border-radius: 14px;
  box-shadow: 0 2px 6px rgba(20, 158, 174, 0.05);
}

.main-dash-head-meta {
  flex-shrink: 0;
  align-self: center;
}

.main-dash-head-date {
  display: inline-flex;
  align-items: center;
  height: 32px;
  padding: 0 14px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 500;
  color: #5d7a86;
  background: #fff;
  border: 1px solid #e6eef1;
  border-radius: 999px;
  font-variant-numeric: tabular-nums;
}

.main-main-title {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  letter-spacing: 0.08em;
  color: #1a5562;
  border-left: 3px solid #149eae;
  padding-left: 12px;
  line-height: 1.25;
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
  overflow: auto;
  display: flex;
  align-items: stretch;
  justify-content: stretch;
  padding: 12px 16px 20px;
  background:
    radial-gradient(560px 340px at 12% 86%, rgba(186, 224, 236, 0.55), transparent 70%),
    radial-gradient(680px 420px at 92% 12%, rgba(214, 236, 246, 0.9), transparent 68%),
    radial-gradient(420px 260px at 96% 92%, rgba(190, 228, 236, 0.4), transparent 72%),
    #f6fbfd;
}

.home-stage {
  position: relative;
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  padding: 4px 4px 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  box-shadow: none;
}

.home-welcome {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 14px;
  padding: 28px 24px;
  text-align: center;
  border: 1px solid #c5dde4;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.42);
}

.home-chart {
  width: min(560px, 100%);
  text-align: left;
}

.home-art {
  width: 320px;
  height: 230px;
  margin-bottom: 2px;
}

.home-welcome h2 {
  margin: 0;
  font-size: clamp(44px, 5.4vw, 60px);
  font-weight: 650;
  line-height: 1.05;
  letter-spacing: 0.22em;
  text-indent: 0.22em;
  color: #163e4a;
}

.home-stage-kicker {
  margin: 14px 0 0;
  font-size: 14px;
  font-weight: 500;
  letter-spacing: 0.18em;
  text-indent: 0.18em;
  color: #7d97a2;
}

.home-stage-rule {
  display: block;
  width: 72px;
  height: 2px;
  margin-top: 14px;
  border-radius: 2px;
  background: linear-gradient(90deg, transparent, #3ec4c0, transparent);
}

.home-forms {
  display: flex;
  align-items: center;
  gap: 28px;
  padding: 18px 26px;
  border: 1px solid #cfe3e9;
  border-radius: 16px;
  background: linear-gradient(90deg, #eaf5f7 0%, #fbfdfe 60%);
  box-shadow: 0 8px 22px rgba(22, 62, 74, 0.04);
}

.home-forms-label {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 17px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: #1d3b46;
}

.home-forms-label svg {
  color: #149eae;
}

.home-kpi-row {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0;
}

.home-kpi {
  text-align: left;
  padding: 8px 22px 10px;
  border: 0;
  border-radius: 10px;
  background: transparent;
  box-shadow: none;
  cursor: pointer;
}

.home-kpi + .home-kpi {
  border-left: 1px solid #edf1f3;
}

.home-kpi:hover {
  background: #f3f8f9;
}

.home-kpi span {
  display: block;
  font-size: 14px;
  font-weight: 500;
  letter-spacing: 0.04em;
  color: #6a808c;
}

.home-kpi strong {
  display: block;
  margin-top: 6px;
  font-size: 34px;
  line-height: 1.1;
  font-weight: 600;
  color: #1f2d38;
  font-variant-numeric: tabular-nums;
}

.home-kpi small {
  margin-left: 4px;
  font-size: 11px;
  font-weight: 500;
  color: #94a3b8;
}

.home-kpi.tone-pending strong { color: #149eae; }
.home-kpi.tone-processing strong { color: #1d3b46; }
.home-kpi.tone-done strong { color: #2f9d78; }
.home-kpi.tone-total strong { color: #1d3b46; }
.home-kpi.tone-stock { border-top-color: #1aa3d8; }
.home-kpi.tone-wip { border-top-color: #7c6cf0; }
.home-kpi.tone-opo { border-top-color: #e26a2c; }

.home-chart-row {
  flex: 1;
  min-height: 420px;
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(340px, 0.8fr);
  gap: 14px;
  align-items: stretch;
}

.home-chart-row.is-single {
  grid-template-columns: minmax(0, 1fr);
}

@media (max-width: 1100px) {
  .home-chart-row {
    grid-template-columns: 1fr;
    grid-auto-rows: auto;
  }
}

.main-cockpit {
  width: 100%;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
  overflow: hidden;
}

.main-dash-kpi-row {
  flex-shrink: 0;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.main-dash-kpi-card {
  padding: 16px 18px;
  border-radius: 12px;
  background: var(--main-surface);
  border: 1px solid var(--main-border);
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.04);
  min-width: 0;
}

.main-dash-kpi-label {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--main-text-tertiary);
}

.main-dash-kpi-value {
  margin: 8px 0 0;
  font-size: 26px;
  font-weight: 750;
  line-height: 1.1;
  color: var(--main-text);
  font-variant-numeric: tabular-nums;
}

.main-dash-kpi-sub {
  margin: 6px 0 0;
  font-size: 11px;
  font-weight: 600;
  color: var(--main-primary-deep);
}

.main-dash-kpi-card.is-todo .main-dash-kpi-value {
  color: #d97706;
}

.main-dash-kpi-card.is-status .main-dash-kpi-value {
  font-size: 18px;
}

.main-dash-user-bar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  padding: 12px 16px;
  border-radius: 12px;
  background: var(--main-surface);
  border: 1px solid var(--main-border);
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.04);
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
  background: linear-gradient(135deg, #3dd4c4, #2db8a8);
  box-shadow: 0 6px 14px rgba(45, 184, 168, 0.35);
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

.main-cockpit-modules {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  grid-auto-rows: 168px;
  gap: 12px;
  align-content: start;
}

.main-board-slot {
  min-width: 0;
  min-height: 0;
  display: flex;
}

.main-board-slot.is-feature {
  grid-column: span 2;
  grid-row: span 2;
}

.main-board-slot.is-wide {
  grid-column: span 2;
}

.main-board-slot.is-tall {
  grid-row: span 2;
}

.main-board-slot > * {
  flex: 1;
  min-height: 0;
  width: 100%;
}

.main-board-panel {
  border: 1px solid var(--main-border);
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 8px 22px rgba(15, 23, 42, 0.05);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px 18px;
}

.main-board-panel:hover {
  border-color: #99f6e4;
  box-shadow: 0 10px 24px rgba(45, 184, 168, 0.16);
}

.main-board-panel-title {
  font-size: 16px;
  font-weight: 750;
  color: #0f172a;
  line-height: 1.35;
  text-align: center;
}

.main-board-empty {
  grid-column: 1 / -1;
  margin: 24px 0 0;
  text-align: center;
  font-size: 13px;
  font-weight: 650;
  color: #94a3b8;
}

@media (max-width: 1100px) {
  .main-dash-kpi-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .main-cockpit-modules {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .main-board-slot.is-feature,
  .main-board-slot.is-wide,
  .main-board-slot.is-tall {
    grid-column: span 2;
    grid-row: span 1;
  }
  .main-board-slot.is-feature {
    grid-row: span 2;
  }
}

@media (max-width: 640px) {
  .main-dash-kpi-row,
  .main-cockpit-modules {
    grid-template-columns: 1fr;
  }
  .main-board-slot.is-feature,
  .main-board-slot.is-wide,
  .main-board-slot.is-tall {
    grid-column: span 1;
    grid-row: span 1;
  }
}

</style>

<style>
/* 管理中心：Dashboard 壳层（深侧栏 + 浅内容区） */
.main-paper-theme.fv-auth-shell-page,
.main-paper-theme .fv-auth-shell,
.main-paper-theme .fv-auth-shell-body {
  background: #eef1f6 !important;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}
.main-paper-theme .page-header {
  background: #ffffff;
  border-bottom: 1px solid #d8e6ec;
  box-shadow: 0 1px 0 rgba(255, 255, 255, 0.7) inset, 0 1px 3px rgba(15, 23, 42, 0.04);
  padding: 10px 20px;
  min-height: 56px;
  gap: 16px;
  position: relative;
}
.main-paper-theme .page-header .title {
  flex-shrink: 0;
  margin: 0;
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
  border: 1px solid #1f9a8c;
  border-radius: 8px;
  background: linear-gradient(180deg, #3dd4c4 0%, #2db8a8 100%);
  color: #fff;
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0.02em;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(45, 184, 168, 0.28);
  white-space: nowrap;
}
.main-out-th-guide-btn:hover {
  background: linear-gradient(180deg, #4de0d0 0%, #32c4b4 100%);
  color: #fff;
}
.main-paper-theme .page-header .title {
  color: #0d4d5b;
  border-left: 4px solid #149eae !important;
  font-size: 25px;
  font-weight: 700;
  letter-spacing: 0.03em;
  padding-left: 14px;
  line-height: 1.1;
}
.main-paper-theme .page-header .header-leading {
  margin-left: 8px;
  padding-left: 10px;
  border-left-color: #e2e8f0;
}
.main-paper-theme .page-header .header-extra {
  justify-content: flex-end;
  padding: 0 4px 0 0;
}
.main-paper-theme .user-avatar {
  background: #149eae !important;
  width: 30px;
  height: 30px;
  font-size: 13px;
  font-weight: 650;
}
.main-paper-theme .user-name {
  color: #1d3b46;
  font-size: 13px;
  font-weight: 600;
}
.main-paper-theme .user-trigger {
  padding: 3px 8px 3px 3px;
  gap: 8px;
  border-radius: 999px;
  background: #eef6f8;
  border: 1px solid #dbe9ee;
}
</style>
