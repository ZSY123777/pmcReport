<template>
  <FileVaultAuthShell
    ref="authShell"
    :class="['main-paper-theme', { 'main-has-out-th-embed': outThEmbedActive }]"
    :style="mainChromeStyle"
    :show-header="!isHomeActive"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    :title="headerBarTitle"
    login-title="物料组管理中心登录"
    :show-register="false"
    :show-when-no-role="true"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
    @logout="onLogout"
  >
    <template #header-extra>
      <div v-if="authenticated" class="main-header-tabs" role="tablist" aria-label="已打开页面">
        <div class="main-tab-strip-scroll">
          <button
            v-for="tab in openedTabs"
            :key="tab.id"
            type="button"
            role="tab"
            class="main-tab"
            :class="{
              'is-active': tab.id === activeTabId,
              'is-home': tab.kind === 'home' || tab.id === 'home'
            }"
            :aria-selected="tab.id === activeTabId ? 'true' : 'false'"
            @click="onTabClick(tab)"
          >
            <span class="main-tab-title">{{ tab.kind === 'home' || tab.id === 'home' ? '首页' : tab.title }}</span>
            <span
              v-if="!tab.pinned"
              class="main-tab-close"
              role="button"
              tabindex="0"
              title="关闭"
              aria-label="关闭"
              @click.stop="closeTab(tab.id)"
              @keydown.enter.stop.prevent="closeTab(tab.id)"
            >×</span>
          </button>
        </div>
      </div>
    </template>
    <div class="main-root">
      <button
        v-if="authenticated"
        type="button"
        class="main-side-toggle"
        :class="{
          'is-collapsed': sideCollapsed,
          'anim-expand': sideAnimMode === 'expand',
          'anim-collapse': sideAnimMode === 'collapse',
          'is-resizing': resizing
        }"
        :style="sideToggleStyle"
        :aria-label="sideCollapsed ? '展开导航' : '收起导航'"
        :disabled="sideAnimating"
        @click="toggleSide"
      >
        <el-icon :size="18" class="main-side-toggle-icon">
          <DArrowRight v-if="sideIconCollapsed" />
          <DArrowLeft v-else />
        </el-icon>
        <span class="main-side-toggle-tip" aria-hidden="true">
          {{ sideCollapsed ? '展开导航' : '收起导航' }}
        </span>
      </button>

      <div class="main-layout">
        <aside
          v-if="authenticated"
          class="main-side"
          :class="{
            'is-collapsed': sideCollapsed,
            'is-resizing': resizing,
            'anim-expand': sideAnimating && sideAnimMode === 'expand',
            'anim-collapse': sideAnimating && sideAnimMode === 'collapse'
          }"
          :style="sideBoxStyle"
          aria-label="功能菜单"
          @transitionend="onSideTransitionEnd"
        >
          <div class="main-side-brand" title="回到主页" @click="onBrandClick">
            <div class="main-side-brand-logo" aria-hidden="true">
              <img
                class="main-side-brand-logo-img"
                src="/brand/logo-128.png"
                alt=""
                width="40"
                height="40"
                draggable="false"
              />
            </div>
            <div class="main-side-brand-text">
              <strong>物料组管理系统</strong>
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
              <el-sub-menu
                v-for="group in filteredGroups"
                :key="group.key"
                :index="group.key"
              >
                <template #title>
                  <span class="main-side-group-title">
                    <span class="main-side-group-ic" aria-hidden="true">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" v-html="groupIconSvg(group)"></svg>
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
                      <span class="main-side-section-title">{{ sec.title }}</span>
                    </template>
                    <el-menu-item
                      v-for="item in sec.items"
                      :key="item.key"
                      :index="item.key"
                    >
                      <span class="main-side-item-row">
                        <span class="main-side-item-text" :title="item.label">{{ item.desc }}</span>
                        <button
                          v-if="item.pageKey && !item.custom"
                          type="button"
                          class="main-side-fav"
                          :class="{ 'is-on': isHomeFavorite(item.pageKey) }"
                          :title="isHomeFavorite(item.pageKey) ? '取消首页快捷收藏' : '加入首页快捷入口'"
                          @click.stop="toggleHomeFavoriteKey(item.pageKey)"
                        >★</button>
                      </span>
                    </el-menu-item>
                  </el-sub-menu>
                </template>
                <template v-else>
                  <el-menu-item
                    v-for="item in group.items"
                    :key="item.key"
                    :index="item.key"
                  >
                    <span class="main-side-item-row">
                      <span class="main-side-item-text" :title="item.label">{{ item.desc }}</span>
                      <button
                        v-if="item.pageKey && !item.custom"
                        type="button"
                        class="main-side-fav"
                        :class="{ 'is-on': isHomeFavorite(item.pageKey) }"
                        :title="isHomeFavorite(item.pageKey) ? '取消首页快捷收藏' : '加入首页快捷入口'"
                        @click.stop="toggleHomeFavoriteKey(item.pageKey)"
                      >★</button>
                    </span>
                  </el-menu-item>
                </template>
              </el-sub-menu>
            </el-menu>
            <div v-if="!filteredGroups.length" class="main-side-empty">{{ sideEmptyText }}</div>
          </div>
          <div
            class="main-side-resizer"
            title="拖动调整宽度"
            @mousedown.prevent="onResizeStart"
          />
        </aside>

        <main class="main-main" :class="{ 'is-showing-home': isHomeActive, 'is-mrp-home': isHomeActive }">
          <div v-if="!authenticated" class="main-placeholder" />
          <template v-else>
            <div class="main-panel" :class="{ 'is-home': isHomeActive }">
              <div v-show="isHomeActive" class="main-home main-home-mrp">
                <VariantLedger
                  :data="mrpHomeData"
                  :menu-collapsed="sideIconCollapsed"
                  @navigate-item="openPortalItem"
                  @bell="openOutThWithStatus('待办')"
                  @out-th="openOutThWithStatus"
                  @search-apply="onHomeSearchApply"
                  @user-command="onHomeUserCommand"
                  @title-click="toggleSide"
                  @kpi="onMrpKpi"
                  @navigate-page-key="openPortalByPageKey"
                  @quick-more="homeQuickMoreOpen = true"
                />
              </div>
              <div
                v-for="tab in pendingTabs"
                :key="tab.id"
                v-show="activeTabId === tab.id"
                class="pending-page"
              >
                <div class="pending-card">
                  <h2>功能待开发</h2>
                  <p class="pending-note">「{{ tab.title }}」已加入菜单，功能尚未上线。</p>
                </div>
              </div>
              <iframe
                v-for="tab in embedTabs"
                :key="tab.id"
                :ref="bindEmbedRef(tab.id)"
                v-show="activeTabId === tab.id"
                class="main-embed"
                :src="tab.embedSrc"
                :title="tab.title"
                @load="onEmbedFrameLoad"
              />
            </div>
          </template>
        </main>
      </div>
    </div>
  </FileVaultAuthShell>
  <el-dialog
    v-model="homeQuickMoreOpen"
    title="快捷入口 · 更多"
    width="440px"
    append-to-body
    destroy-on-close
  >
    <p v-if="!homeQuickMoreList.length" class="main-quick-more-empty">
      暂无更多收藏。请在左侧菜单项右侧点 ★ 收藏，首页快捷区会优先展示前 3 个。
    </p>
    <ul v-else class="main-quick-more-list">
      <li v-for="q in homeQuickMoreList" :key="q.pageKey">
        <button type="button" class="main-quick-more-btn" @click="onHomeQuickMorePick(q.pageKey)">
          <span class="main-quick-more-title">{{ q.t }}</span>
          <span class="main-quick-more-hint">{{ q.d }}</span>
        </button>
      </li>
    </ul>
  </el-dialog>
</template>

<script>
import {
  FileVaultAuthShell,
  fetchCurrentUser,
  fuzzyMatchUsername,
  isManager as readIsManager,
  getToken,
  getUsername,
  getRoleLabel,
  getAvatarUrl,
  notifyAuthExpired,
  FV_PARENT_AUTH_MSG,
  FV_REQUEST_PARENT_AUTH_MSG,
  FV_CHILD_AUTH_EXPIRED_MSG,
  FV_AUTH_ALIGNED_EVENT,
  OUT_TH_PARENT_SHELL_MSG,
  buildParentAuthPayload
} from '@fileVaultAuth'
import { DArrowLeft, DArrowRight } from '@element-plus/icons-vue'
import { fetchMyVisiblePages } from '@userManage'
import { buildStatusBoardCards, emptyStatusBoardCounts } from '../../outTH/constants/statusBoard.js'
import { getOutThHomeBoard, getOutThPageAdminMe } from '../../outTH/api/poi.js'
import {
  buildMenu,
  groupIconSvg as menuGroupIconSvg,
  locateMenuEmbedByPath,
  menuTabTitle,
  normalizePortalPagePath
} from '@/shared/menuConfig'
import { loadMenuConfigForView, clearMenuDraft, MENU_DRAFT_MSG, MENU_APPLIED_MSG } from '@/shared/menuConfigDraft'
import '../styles/mrp-reference.css'
import VariantLedger from '../mrp/VariantLedger.vue'
import { buildMrpData } from '../mrp/buildMrpData.js'
import { prepareHomeProjectRows } from '../mrp/sortHomeProjectRows.js'
import { loadMcScope } from '../../pvaShared/mc.js'
import { filterProjectListRows } from '../../pvaShared/projectScope.js'
import { listProjectList } from '../../pvaInventoryEdit/api/pva.js'
import { loadHomeFavorites, toggleHomeFavorite } from '../mrp/homeFavorites.js'

const SIDE_WIDTH_KEY = 'main-side-width'
const SIDE_COLLAPSE_KEY = 'main-side-collapsed'
const LAST_PAGE_KEY = 'main-last-page'
const TABS_KEY = 'main-opened-tabs'
const HOME_TAB_ID = 'home'
/** 含固定「工作台」在内的页签上限；超出自动关掉最早打开的非固定页，避免顶栏出现横向滚动 */
const TABS_MAX = 7
/** 侧栏默认略宽、字号 15px */
const SIDE_MIN = 168
const SIDE_MAX = 420
const SIDE_DEFAULT = 232
const SIDE_LEGACY_DEFAULTS = [180, 200, 208, 220, 260]

function makeHomeTab() {
  return {
    id: HOME_TAB_ID,
    title: '首页',
    path: '',
    embedSrc: '',
    kind: 'home',
    pinned: true,
    gi: -1,
    si: -1,
    ii: -1
  }
}

export default {
  name: 'Main',
  components: { FileVaultAuthShell, DArrowLeft, DArrowRight, VariantLedger },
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
      openedTabs: [makeHomeTab()],
      activeTabId: HOME_TAB_ID,
      _embedFrameRefs: Object.create(null),
      resizing: false,
      profileLoading: false,
      profile: {},
      visiblePageKeys: null,
      homeBoardLoading: false,
      homeBoardScope: 'mine',
      homeBoardActionKind: '',
      homeBoardForm: emptyStatusBoardCounts(),
      homeBoardDelay: { buckets: [], sampleCount: 0, ongoingCount: 0, averageDays: null },
      homePva: { stockText: '—', wipText: '—', opoText: '—', totalText: '—', versionNo: '' },
      pendingOutThOpen: null,
      portalAccessMode: '',
      moduleGroups: [],  // 等 loadMenuConfig；勿先塞 MENU_DEFAULT，否则会闪出配置里没有的一级分组
      homeMonth: `${new Date().getFullYear()}-${String(new Date().getMonth() + 1).padStart(2, '0')}`,
      homeMcViewAll: false,
      homeProjectRows: [],
      homeProjectsReady: false,
      homeProjectsLoading: false,
      homeFavoriteKeys: [],
      homeQuickMoreOpen: false
    }
  },
  computed: {
    mrpHomeData() {
      return buildMrpData({
        authUsername: this.authUsername,
        menuGroups: this.moduleGroups,
        flatGroupItems: (g) => this.flatGroupItems(g),
        homeBoardForm: this.homeBoardForm,
        homeBoardDelay: this.homeBoardDelay,
        homeMonth: this.homeMonth,
        entryDateLabel: this.entryDateLabel,
        authRoleLabel: this.shellRoleLabel,
        authIsManager: this.authIsManager,
        authAvatarUrl: this.profile?.avatarUrl || getAvatarUrl() || '',
        canShowOutThHome: this.canShowOutThHome,
        homeProjectRows: this.homeProjectRows,
        homeMcViewAll: this.homeMcViewAll,
        homeProjectsReady: this.homeProjectsReady,
        homeQuickEntries: this.buildHomeQuickEntries()
      })
    },
    homeQuickMoreList() {
      return this.mrpHomeData.quickMore || []
    },
    noPortalPages() {
      return this.portalAccessMode === 'no_user'
    },
    sideEmptyText() {
      if (this.noPortalPages) return '暂无可用页面'
      return '无匹配菜单'
    },
    filteredGroups() {
      const kw = String(this.menuKeyword || '').trim()
      const visible = this.visiblePageKeys
      const itemVisible = (item, group, sectionTitle = '') => {
        if (this.noPortalPages) return false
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
        // 有 pageKey 的项：未加载可见页列表前或列表里没有 → 不展示（避免 visiblePageKeys=null 时整站菜单泄露）
        if (!this.authIsManager && item.pageKey) {
          if (!visible) return false
          if (!this.canShowPortalItem(item.pageKey, visible)) return false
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
            return { id: group.id, title: group.title, key: this.groupKey(gi), _gi: gi, items: [], sections: [] }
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
              // 空子分组隐藏：非超管没有任何可见项时，不再留空标题占位
              .filter((sec) => {
                if (sec.items.length) return true
                return this.authIsManager && !kw
              })
            return {
              id: group.id,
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
            id: group.id,
            title: group.title,
            key: this.groupKey(gi),
            _gi: gi,
            items,
            sections: []
          }
        })
        // 空分组隐藏：非超管整组都无权限时不显示该一级菜单；超管保留空分组（便于配置页新建后立刻可见）
        .filter((group) => {
          const itemCount = (group.items || []).length
          const sectionCount = (group.sections || []).filter((s) => (s.items || []).length).length
          if (itemCount || sectionCount) return true
          return this.authIsManager && !kw
        })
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
    activeTab() {
      return (this.openedTabs || []).find((t) => t && t.id === this.activeTabId) || this.openedTabs[0] || makeHomeTab()
    },
    embedSrc() {
      const tab = this.activeTab
      return tab && tab.kind === 'embed' ? String(tab.embedSrc || '') : ''
    },
    embedTabs() {
      return (this.openedTabs || []).filter((t) => t && t.kind === 'embed' && t.embedSrc)
    },
    pendingTabs() {
      return (this.openedTabs || []).filter((t) => t && t.kind === 'pending')
    },
    isHomeActive() {
      return this.activeTabId === HOME_TAB_ID || this.activeTab?.kind === 'home'
    },
    sideActive() {
      if (this.activeGroupIndex < 0 || this.activeItemIndex < 0) return ''
      return this.itemKey(this.activeGroupIndex, this.activeItemIndex, this.activeSectionIndex)
    },
    currentItem() {
      if (this.activeGroupIndex < 0 || this.activeItemIndex < 0) return null
      return this.resolveMenuItem(this.activeGroupIndex, this.activeSectionIndex, this.activeItemIndex)
    },
    showingPending() {
      return this.activeTab?.kind === 'pending'
    },
    pendingDetail() {
      const item = this.currentItem
      if (!item) return ''
      const label = String(item.label || '').trim()
      const desc = String(item.desc || '').trim()
      return label && label !== desc ? label : ''
    },
    currentTitle() {
      return this.activeTab?.title || '首页'
    },
    shellTitle() {
      if (this.isHomeActive) return '物料组管理系统'
      return this.activeTab?.title || this.currentItem?.label || this.currentItem?.desc || '模块'
    },
    /** 顶栏留给页签，不再放大当前页标题 */
    headerBarTitle() {
      return ''
    },
    mainChromeStyle() {
      const side = this.sideCollapsed ? 0 : this.sideWidth || SIDE_DEFAULT
      return {
        '--main-side-offset': `${side}px`,
        '--main-topbar-h': this.isHomeActive ? '0px' : '40px'
      }
    },
    currentDesc() {
      if (this.showingPending) return this.pendingDetail
      if (this.isHomeActive) return ''
      return this.currentItem?.label || this.currentItem?.hint || ''
    },
    dashboardDateLabel() {
      const d = new Date()
      const pad = (n) => String(n).padStart(2, '0')
      return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
    },
    entryDateLabel() {
      const d = new Date()
      return `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日`
    },
    shellRoleLabel() {
      return getRoleLabel() || (this.authIsManager ? '超级管理员' : '普通用户')
    },
    canShowOutThHome() {
      if (this.authIsManager) return true
      if (!this.visiblePageKeys) return false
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
      // 固定垂直居中；展开时圆心压在侧栏右缘，收起时贴页面最左
      return {
        left: this.sideCollapsed ? '0px' : `${this.sideWidth}px`,
        top: '50%',
        transform: this.sideCollapsed ? 'translateY(-50%)' : 'translate(-50%, -50%)'
      }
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
  },
  watch: {
    embedSrc(next) {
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
    },
    isHomeActive(active) {
      if (!active || !this.authenticated) return
      // 工作台需要左侧系统菜单；收起时在主页自动展开（此前隐藏了折叠钮会导致菜单「消失」）
      if (this.sideCollapsed) {
        this.setSideCollapsed(false)
      }
    }
  },
  mounted() {
    this.restoreSideWidth()
    this.restoreSideCollapsed()
    if (this.isHomeActive && this.sideCollapsed) {
      this.setSideCollapsed(false)
    }
    window.addEventListener('message', this.onEmbedMessage)
    window.addEventListener(FV_AUTH_ALIGNED_EVENT, this.onAuthAligned)
  },
  beforeUnmount() {
    this.stopResize()
    clearTimeout(this._sideAnimTimer)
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
      if (this.noPortalPages) return false
      if (!pageKey) return true
      if (!visible) return false
      if (visible.has(pageKey)) return true
      // 产销汇总：普通或管理任一授权即可进页（页内能力由后端按管理 pageKey 区分）
      if (pageKey === 'modelProdSales') {
        return visible.has('modelProdSales') || visible.has('modelProdSalesManager')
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
          // 旧下限过窄会挤省略号；旧默认过宽/过窄则迁到 200
          let next
          if (SIDE_LEGACY_DEFAULTS.includes(n) || n < SIDE_MIN) {
            next = SIDE_DEFAULT
          } else {
            next = Math.min(SIDE_MAX, Math.max(SIDE_MIN, n))
          }
          this.sideWidth = next
          if (next !== n) this.persistSideWidth()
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
      this.setSideCollapsed(!this.sideCollapsed)
    },
    setSideCollapsed(collapsed) {
      const next = !!collapsed
      if (next === this.sideCollapsed || this.sideAnimating) return
      this.sideAnimMode = next ? 'collapse' : 'expand'
      this.sideAnimating = true
      this.sideCollapsed = next
      this.persistSideCollapsed()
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
    },
    onResizeStart(e) {
      this.resizing = true
      this._resizeStartX = e.clientX
      this._resizeStartW = this.sideWidth
      // iframe 会吞掉拖动过程中的 mousemove/mouseup，导致只能向左拖、难向右拉宽
      this.setAllEmbedPointerEvents('none')
      document.addEventListener('mousemove', this.onResizeMove)
      document.addEventListener('mouseup', this.onResizeEnd)
      window.addEventListener('mouseup', this.onResizeEnd)
      window.addEventListener('blur', this.onResizeEnd)
      document.body.style.cursor = 'col-resize'
      document.body.style.userSelect = 'none'
    },
    onResizeMove(e) {
      if (!this.resizing) return
      const next = this._resizeStartW + (e.clientX - this._resizeStartX)
      const clamped = Math.min(SIDE_MAX, Math.max(SIDE_MIN, next))
      if (clamped === this.sideWidth) return
      this.sideWidth = clamped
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
      window.removeEventListener('mouseup', this.onResizeEnd)
      window.removeEventListener('blur', this.onResizeEnd)
      this.setAllEmbedPointerEvents('')
      document.body.style.cursor = ''
      document.body.style.userSelect = ''
    },
    bindEmbedRef(tabId) {
      return (el) => this.setEmbedFrameRef(tabId, el)
    },
    setEmbedFrameRef(tabId, el) {
      if (!this._embedFrameRefs) this._embedFrameRefs = Object.create(null)
      if (el) this._embedFrameRefs[tabId] = el
      else delete this._embedFrameRefs[tabId]
    },
    getActiveEmbedEl() {
      return this._embedFrameRefs?.[this.activeTabId] || null
    },
    setAllEmbedPointerEvents(value) {
      const map = this._embedFrameRefs || {}
      Object.keys(map).forEach((id) => {
        const frame = map[id]
        if (frame && frame.style) frame.style.pointerEvents = value
      })
    },
    embedPathKey(path) {
      try {
        const url = new URL(this.buildEmbedPath(path), window.location.origin)
        let p = url.pathname || '/'
        if (!p.endsWith('/')) p = `${p}/`
        const params = new URLSearchParams(url.search)
        params.delete('embed')
        const q = params.toString()
        return q ? `${p}?${q}` : p
      } catch (_) {
        let raw = String(path || '').trim()
        if (!raw.startsWith('/')) raw = `/${raw}`
        return raw
      }
    },
    embedTabId(path) {
      return `embed:${this.embedPathKey(path)}`
    },
    upgradeLegacyPortalTab(tab) {
      if (!tab) return tab
      const rawPath = String(tab.path || '').trim()
      const resolved = normalizePortalPagePath(rawPath)
      const wantEmbed =
        tab.kind === 'pending' && resolved.startsWith('/') && !resolved.startsWith('pending:')
      if (!wantEmbed && !(tab.kind === 'embed' && resolved !== rawPath && resolved.startsWith('/'))) {
        return tab
      }
      const path = resolved.startsWith('/') ? resolved : rawPath
      return {
        ...tab,
        kind: 'embed',
        path,
        id: this.embedTabId(path),
        embedSrc: this.buildEmbedPath(path),
        title: tab.title && tab.title !== '功能待开发' ? tab.title : '需求查询'
      }
    },
    persistTabs() {
      try {
        const payload = {
          tabs: (this.openedTabs || []).map((t) => ({
            id: t.id,
            title: t.title,
            path: t.path,
            embedSrc: t.embedSrc,
            kind: t.kind,
            pinned: !!t.pinned,
            gi: t.gi,
            si: t.si,
            ii: t.ii
          })),
          activeTabId: this.activeTabId
        }
        sessionStorage.setItem(TABS_KEY, JSON.stringify(payload))
      } catch (_) {
        /* ignore */
      }
    },
    clearPersistedTabs() {
      try {
        sessionStorage.removeItem(TABS_KEY)
      } catch (_) {
        /* ignore */
      }
    },
    openOrActivateTab(tab) {
      if (!tab || !tab.id) return
      const list = this.openedTabs || []
      const idx = list.findIndex((t) => t.id === tab.id)
      if (idx >= 0) {
        const prev = list[idx]
        const pathChanged =
          tab.kind === 'embed' &&
          tab.path &&
          prev.path &&
          String(tab.path).trim() !== String(prev.path).trim()
        const merged = {
          ...prev,
          ...tab,
          pinned: prev.pinned || tab.pinned,
          embedSrc:
            tab.kind === 'embed'
              ? pathChanged
                ? tab.embedSrc
                : tab.embedSrc || prev.embedSrc
              : tab.embedSrc
        }
        this.openedTabs.splice(idx, 1, merged)
        this.activateTab(tab.id)
        return
      }
      // 总数上限（含工作台）；先关最早打开的非固定、非当前页签
      while (list.length >= TABS_MAX) {
        const victim = list.find((t) => !t.pinned && t.id !== this.activeTabId && t.id !== tab.id)
        if (!victim) break
        this.removeTabById(victim.id, false)
      }
      this.openedTabs.push({
        pinned: false,
        gi: -1,
        si: -1,
        ii: -1,
        ...tab
      })
      this.activateTab(tab.id)
    },
    onTabClick(tab) {
      if (!tab) return
      this.activateTab(tab.id)
      if (tab.kind === 'home' || tab.id === HOME_TAB_ID) {
        this.expandSide()
      }
    },
    expandSide() {
      this.setSideCollapsed(false)
    },
    activateTab(tabId) {
      const tab = (this.openedTabs || []).find((t) => t && t.id === tabId)
      if (!tab) return
      this.activeTabId = tab.id
      if (tab.kind !== 'home') {
        this.activeGroupIndex = tab.gi != null ? tab.gi : -1
        this.activeSectionIndex = tab.si != null ? tab.si : -1
        this.activeItemIndex = tab.ii != null ? tab.ii : -1
      }
      this.persistTabs()
      this.persistLastPage(tab.path || '')
      this.$nextTick(() => {
        this.postEmbedAuth()
        if (this.outThEmbedActive) this.flushPendingOutThOpen()
      })
    },
    removeTabById(tabId, activateNeighbor = true) {
      const list = this.openedTabs || []
      const idx = list.findIndex((t) => t.id === tabId)
      if (idx < 0) return
      const tab = list[idx]
      if (tab.pinned) return
      const wasActive = this.activeTabId === tabId
      list.splice(idx, 1)
      if (tab.kind === 'embed' && this._embedFrameRefs) {
        delete this._embedFrameRefs[tabId]
      }
      if (wasActive && activateNeighbor) {
        const next = list[idx] || list[idx - 1] || list[0] || makeHomeTab()
        if (!list.length) this.openedTabs = [makeHomeTab()]
        this.activateTab(next.id || HOME_TAB_ID)
      } else {
        this.persistTabs()
      }
    },
    closeTab(tabId) {
      this.removeTabById(tabId, true)
    },
    restoreOpenedTabs() {
      let raw = ''
      try {
        raw = sessionStorage.getItem(TABS_KEY) || ''
      } catch (_) {
        return false
      }
      if (!raw) return false
      try {
        const parsed = JSON.parse(raw)
        const tabs = Array.isArray(parsed?.tabs) ? parsed.tabs : []
        const cleaned = []
        const seen = new Set()
        for (const t of tabs) {
          if (!t || !t.id || seen.has(t.id)) continue
          if (t.kind === 'home' || t.id === HOME_TAB_ID) {
            if (!seen.has(HOME_TAB_ID)) {
              cleaned.push(makeHomeTab())
              seen.add(HOME_TAB_ID)
            }
            continue
          }
          if (t.kind === 'embed' && t.embedSrc) {
            cleaned.push({
              id: t.id,
              title: t.title || '模块',
              path: t.path || '',
              embedSrc: t.embedSrc,
              kind: 'embed',
              pinned: false,
              gi: t.gi != null ? t.gi : -1,
              si: t.si != null ? t.si : -1,
              ii: t.ii != null ? t.ii : -1
            })
            seen.add(t.id)
            continue
          }
          if (t.kind === 'pending') {
            const upgraded = this.upgradeLegacyPortalTab({
              id: t.id,
              title: t.title || '功能待开发',
              path: t.path || '',
              embedSrc: '',
              kind: 'pending',
              pinned: false,
              gi: t.gi != null ? t.gi : -1,
              si: t.si != null ? t.si : -1,
              ii: t.ii != null ? t.ii : -1
            })
            if (upgraded.kind === 'embed' && upgraded.embedSrc) {
              if (!seen.has(upgraded.id)) {
                cleaned.push(upgraded)
                seen.add(upgraded.id)
              }
              continue
            }
            cleaned.push({
              id: t.id,
              title: t.title || '功能待开发',
              path: t.path || '',
              embedSrc: '',
              kind: 'pending',
              pinned: false,
              gi: t.gi != null ? t.gi : -1,
              si: t.si != null ? t.si : -1,
              ii: t.ii != null ? t.ii : -1
            })
            seen.add(t.id)
          }
        }
        if (!cleaned.some((t) => t.id === HOME_TAB_ID)) cleaned.unshift(makeHomeTab())
        if (cleaned.length <= 1 && cleaned[0]?.id === HOME_TAB_ID) return false
        const want = String(parsed?.activeTabId || '')
        while (cleaned.length > TABS_MAX) {
          const dropAt = cleaned.findIndex((t) => !t.pinned && t.id !== HOME_TAB_ID && t.id !== want)
          if (dropAt < 0) break
          cleaned.splice(dropAt, 1)
        }
        this.openedTabs = cleaned
        const active = cleaned.some((t) => t.id === want) ? want : cleaned[0].id
        this.activateTab(active)
        return true
      } catch (_) {
        return false
      }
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
      this.syncHomeFavoritesFromStorage()
      this.authIsManager = !!(payload?.isManager ?? this.authIsManager ?? readIsManager())
      // 飞书/密码登录响应已带 pageKeys 时先落菜单，再拉 /me 对齐
      this.portalAccessMode = payload?.accessMode || ''
      if (this.portalAccessMode === 'no_user') {
        this.visiblePageKeys = new Set()
      } else if (Array.isArray(payload?.pageKeys)) {
        this.visiblePageKeys = new Set(payload.pageKeys)
      }
      this.sideMenuKey += 1
      await Promise.all([
        this.loadProfile(),
        this.loadVisiblePages(),
        this.loadHomeBoard(),
        this.loadMenuConfig()
      ])
      this.applyFileVaultBadge()
      void this.loadHomeProjects()
      if (!this.noPortalPages) {
        const restored = this.restoreOpenedTabs()
        this.syncEmbedTabsMenuMeta()
        const deep = this.consumeOutThEntry()
        if (!restored && !deep) this.restoreLastPage()
      }
    },
    onLogout() {
      this.authUsername = ''
      this.authIsManager = false
      this.postEmbedLoggedOut()
      this.openedTabs = [makeHomeTab()]
      this.activeTabId = HOME_TAB_ID
      this._embedFrameRefs = Object.create(null)
      this.clearPersistedTabs()
      this.activeGroupIndex = -1
      this.activeSectionIndex = -1
      this.activeItemIndex = -1
      this.profile = {}
      this.visiblePageKeys = null
      this.portalAccessMode = ''
      this.homeBoardScope = 'mine'
      this.homeBoardActionKind = ''
      this.homeBoardForm = emptyStatusBoardCounts()
      this.homeBoardDelay = { buckets: [], sampleCount: 0, ongoingCount: 0, averageDays: null }
      this.homeMcViewAll = false
      this.homeProjectRows = []
      this.homeProjectsReady = false
      this.homeProjectsLoading = false
      this.pendingOutThOpen = null
      this.homeFavoriteKeys = []
      this.homeQuickMoreOpen = false
      this.persistLastPage('')
      this.applyFileVaultBadge()
    },
    /** 向 iframe 同步管理中心已登录态，避免子页再弹登录 */
    postEmbedAuth() {
      if (!this.authenticated) return
      const win = this.getActiveEmbedEl()?.contentWindow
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
      const map = this._embedFrameRefs || {}
      Object.keys(map).forEach((id) => {
        const win = map[id]?.contentWindow
        if (!win) return
        try {
          win.postMessage({ type: FV_PARENT_AUTH_MSG, loggedOut: true }, window.location.origin)
        } catch {
          /* ignore */
        }
      })
    },
    postOutThParentShell() {
      this.postEmbedAuth()
    },
    onEmbedFrameLoad() {
      this.postEmbedAuth()
      this.flushPendingOutThOpen()
    },
    findOutThMenuIndex() {
      const groups = this.moduleGroups || []
      for (let gi = 0; gi < groups.length; gi++) {
        const group = groups[gi] || {}
        const top = group.items || []
        for (let ii = 0; ii < top.length; ii++) {
          if (top[ii]?.pageKey === 'outTH' || top[ii]?.id === 'outTH') {
            return { gi, si: -1, ii, item: top[ii] }
          }
        }
        const sections = group.sections || []
        for (let si = 0; si < sections.length; si++) {
          const items = sections[si]?.items || []
          for (let ii = 0; ii < items.length; ii++) {
            if (items[ii]?.pageKey === 'outTH' || items[ii]?.id === 'outTH') {
              return { gi, si, ii, item: items[ii] }
            }
          }
        }
      }
      return null
    },
    openOutThEmbed({ open = '', status = '', formId = '', formNo = '' } = {}) {
      const found = this.findOutThMenuIndex()
      if (!found) return false
      const action = {}
      if (open) action.open = open
      if (status) action.status = status
      if (formId) action.formId = String(formId)
      if (formNo) action.formNo = String(formNo)
      this.pendingOutThOpen = Object.keys(action).length ? action : null
      const embedSrc = this.buildEmbedPath(found.item.path)
      this.openOrActivateTab({
        id: this.embedTabId(found.item.path),
        title: menuTabTitle(found.item) || '外发泰国',
        path: found.item.path,
        embedSrc,
        kind: 'embed',
        gi: found.gi,
        si: found.si != null ? found.si : -1,
        ii: found.ii
      })
      this.setSideCollapsed(true)
      this.$nextTick(() => {
        if (this.outThEmbedActive) this.flushPendingOutThOpen()
      })
      return true
    },
    consumeOutThEntry() {
      let formId = ''
      let formNo = ''
      let open = ''
      let status = ''
      let page = ''
      try {
        const q = new URLSearchParams(window.location.search)
        formId = String(q.get('formId') || '').trim()
        formNo = String(q.get('formNo') || '').trim()
        open = String(q.get('open') || '').trim()
        status = String(q.get('status') || '').trim()
        page = String(q.get('page') || '').trim()
      } catch (_) {
        return false
      }
      const pageIsOutTh = page === '/outTH' || page === '/outTH/'
      if (!formId && !formNo && !open && !status && !pageIsOutTh) return false
      const opened = this.openOutThEmbed({ open, status, formId, formNo })
      if (!opened) return false
      try {
        const url = new URL(window.location.href)
        ;['formId', 'formNo', 'open', 'status'].forEach((key) => url.searchParams.delete(key))
        if (pageIsOutTh) url.searchParams.delete('page')
        const qs = url.searchParams.toString()
        window.history.replaceState(null, '', `${url.pathname}${qs ? `?${qs}` : ''}${url.hash}`)
      } catch (_) {
        /* ignore */
      }
      return true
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
      const win = this.getActiveEmbedEl()?.contentWindow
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
    async loadHomeProjects() {
      if (!this.authenticated) return
      this.homeProjectsLoading = true
      try {
        const scope = await loadMcScope({ skipAuthExpire: true })
        this.homeMcViewAll = !!scope.viewAll
        const res = await listProjectList({ skipAuthExpire: true })
        const rows = res.data?.data?.rows || []
        const viewer = String(this.authUsername || scope.mc || '').trim()
        const visible = filterProjectListRows(rows, viewer, this.homeMcViewAll)
        this.homeProjectRows = prepareHomeProjectRows(visible)
        this.homeProjectsReady = true
      } catch (_) {
        this.homeMcViewAll = false
        this.homeProjectRows = []
        this.homeProjectsReady = false
      } finally {
        this.homeProjectsLoading = false
      }
    },
    onEmbedMessage(ev) {
      if (ev.origin !== window.location.origin) return
      if (ev.data?.type === FV_REQUEST_PARENT_AUTH_MSG) {
        this.postEmbedAuth()
        return
      }
      if (ev.data?.type === MENU_DRAFT_MSG || ev.data?.type === MENU_APPLIED_MSG) {
        this.onMenuDraftMessage(ev)
        return
      }
      if (ev.data?.type === FV_CHILD_AUTH_EXPIRED_MSG) {
        this.onChildAuthExpired()
      }
    },
    onChildAuthExpired() {
      // 浏览器里还有 token 时，子页 401 只说明那一次请求没带上登录，不把整站打回授权
      if (getToken()) {
        this.postEmbedAuth()
        return
      }
      notifyAuthExpired()
      this.authenticated = false
      this.authUsername = ''
      this.authIsManager = false
      this.onLogout()
    },
    async loadVisiblePages() {
      try {
        const data = await fetchMyVisiblePages()
        const mode = data?.mode || data?.accessMode || ''
        this.portalAccessMode = mode
        if (mode === 'no_user') {
          this.visiblePageKeys = new Set()
          return
        }
        const keys = Array.isArray(data?.pageKeys) ? data.pageKeys : []
        if (data?.isManager) {
          this.authIsManager = true
        }
        this.visiblePageKeys = new Set(keys)
      } catch (_) {
        if (this.portalAccessMode === 'no_user') {
          this.visiblePageKeys = new Set()
          return
        }
        // 失败时按无权限收敛菜单，避免 null 导致侧栏 fail-open 露出全部入口
        this.visiblePageKeys = new Set()
      }
    },
    async loadProfile() {
      this.profileLoading = true
      try {
        const data = await fetchCurrentUser({ skipAuthExpire: true })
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
    async loadMenuConfig() {
      try {
        // 本标签页有菜单配置草稿时先看草稿：改完立刻生效，但不写库、不影响其他人
        const config = await loadMenuConfigForView()
        this.moduleGroups = buildMenu(config)
        this.activeGroupIndex = -1
        this.activeSectionIndex = -1
        this.activeItemIndex = -1
        this.sideMenuKey += 1
        this.syncEmbedTabsMenuMeta()
      } catch {
        // 拉不到配置时保持空侧栏（不回退 MENU_DEFAULT，避免出现配置外一级分组）
        this.moduleGroups = []
      }
    },
    /** 菜单配置页改一下 → 侧栏立刻跟着变（仅本浏览器，关掉即回到已保存配置） */
    async onMenuDraftMessage(ev) {
      if (ev.origin !== window.location.origin) return
      const type = ev.data?.type
      if (type === MENU_DRAFT_MSG) {
        const config = ev.data?.config
        if (!config) return
        this.moduleGroups = buildMenu(config)
        this.sideMenuKey += 1
        this.syncEmbedTabsMenuMeta()
        return
      }
      if (type === MENU_APPLIED_MSG) {
        clearMenuDraft()
        await this.loadMenuConfig()
      }
    },
    onSideSelect(index) {
      const nested = String(index).match(/^g(\d+):s(\d+):(\d+)$/)
      if (nested) {
        this.openItem(Number(nested[1]), Number(nested[3]), Number(nested[2]))
        return
      }
      const flat = String(index).match(/^g(\d+):(\d+)$/)
      if (flat) {
        this.openItem(Number(flat[1]), Number(flat[2]))
      }
    },
    onBrandClick() {
      this.goHome()
      this.setSideCollapsed(true)
    },
    buildEmbedPath(path) {
      let raw = String(path || '').trim()
      if (/^https?:\/\//i.test(raw)) {
        try {
          const url = new URL(raw)
          url.searchParams.set('embed', '1')
          return url.toString()
        } catch (_) {
          return raw
        }
      }
      if (!raw.startsWith('/')) raw = `/${raw}`
      const cut = raw.search(/[?#]/)
      let pathPart = cut >= 0 ? raw.slice(0, cut) : raw
      const rest = cut >= 0 ? raw.slice(cut) : ''
      if (!pathPart.endsWith('/')) pathPart = `${pathPart}/`
      try {
        const url = new URL(pathPart + rest, window.location.origin)
        url.searchParams.set('embed', '1')
        return `${url.pathname}${url.search}${url.hash}`
      } catch (_) {
        return `${pathPart}?embed=1`
      }
    },
    hasHomePage(pageKey) {
      if (this.authIsManager) return true
      if (!this.visiblePageKeys) return false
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
      this.openItem(found.gi, found.ii, found.si ?? -1)
    },
    openPortalItem(item) {
      if (!item || item._gi == null || item._ii == null) return
      this.openItem(item._gi, item._ii, item._si >= 0 ? item._si : -1)
    },
    openItem(gi, ii, si = -1) {
      const item = this.resolveMenuItem(gi, si, ii)
      if (!item) return
      if (item.custom && !String(item.path || '').startsWith('/')) {
        this.openOrActivateTab({
          id: `pending:${item.id || item.path || `${gi}-${si}-${ii}`}`,
          title: item.desc || item.label || '功能待开发',
          path: item.path || `pending:${item.id || ''}`,
          embedSrc: '',
          kind: 'pending',
          gi,
          si,
          ii
        })
        return
      }
      this.openOrActivateTab({
        id: this.embedTabId(item.path),
        title: menuTabTitle(item),
        path: item.path,
        embedSrc: this.buildEmbedPath(item.path),
        kind: 'embed',
        gi,
        si,
        ii
      })
    },
    /** 已打开页签的标题 / 侧栏高亮与当前菜单配置对齐（避免 path 对了但仍高亮 TOP7） */
    syncEmbedTabsMenuMeta() {
      const groups = this.filteredGroups || []
      if (!groups.length) return
      let activeSynced = false
      for (const tab of this.openedTabs || []) {
        if (tab.kind !== 'embed' || !tab.path) continue
        const hit = locateMenuEmbedByPath(groups, tab.path)
        if (!hit?.item) continue
        tab.title = menuTabTitle(hit.item)
        tab.gi = hit.gi
        tab.si = hit.si
        tab.ii = hit.ii
        if (tab.id === this.activeTabId) activeSynced = true
      }
      if (activeSynced) {
        const tab = (this.openedTabs || []).find((t) => t.id === this.activeTabId)
        if (tab && tab.kind !== 'home') {
          this.activeGroupIndex = tab.gi != null ? tab.gi : -1
          this.activeSectionIndex = tab.si != null ? tab.si : -1
          this.activeItemIndex = tab.ii != null ? tab.ii : -1
        }
        this.persistTabs()
      }
    },
    goHome() {
      this.pendingOutThOpen = null
      if (!(this.openedTabs || []).some((t) => t.id === HOME_TAB_ID)) {
        this.openedTabs.unshift(makeHomeTab())
      }
      this.activateTab(HOME_TAB_ID)
      this.loadProfile()
      this.loadHomeBoard()
    },
    persistLastPage(path) {
      const next = normalizePortalPagePath(String(path || '').trim())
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
      let raw = ''
      try {
        const q = new URLSearchParams(window.location.search).get('page')
        if (q) raw = String(q).trim()
      } catch (_) {
        /* ignore */
      }
      if (!raw) {
        try {
          raw = String(sessionStorage.getItem(LAST_PAGE_KEY) || '').trim()
        } catch (_) {
          return ''
        }
      }
      return normalizePortalPagePath(raw)
    },
    syncHomeFavoritesFromStorage() {
      const name = String(this.authUsername || getUsername() || '').trim()
      this.homeFavoriteKeys = loadHomeFavorites(name)
    },
    isHomeFavorite(pageKey) {
      const pk = String(pageKey || '').trim()
      if (!pk) return false
      return (this.homeFavoriteKeys || []).includes(pk)
    },
    toggleHomeFavoriteKey(pageKey) {
      const name = String(this.authUsername || getUsername() || '').trim()
      this.homeFavoriteKeys = toggleHomeFavorite(name, pageKey)
    },
    buildHomeQuickEntries() {
      const keys = this.homeFavoriteKeys || []
      const out = []
      for (const pk of keys) {
        const meta = this.findMenuMetaByPageKey(pk)
        if (!meta) continue
        out.push({
          pageKey: pk,
          t: meta.desc || meta.label || pk,
          d: meta.hint || meta.label || '',
          ic: 'cube',
          tone: 'blue'
        })
      }
      return out
    },
    findMenuMetaByPageKey(pageKey) {
      const want = String(pageKey || '').trim()
      if (!want) return null
      for (const group of this.filteredGroups || []) {
        const scan = (list) => (list || []).find((it) => String(it?.pageKey || '') === want)
        const hit = scan(group.items)
        if (hit) return hit
        for (const sec of group.sections || []) {
          const secHit = scan(sec.items)
          if (secHit) return secHit
        }
      }
      return null
    },
    findMenuByPageKey(pageKey) {
      const want = String(pageKey || '').trim()
      if (!want) return null
      for (const group of this.filteredGroups || []) {
        const scan = (list) => {
          for (const item of list || []) {
            if (String(item?.pageKey || '') === want) {
              return { gi: item._gi, si: item._si ?? -1, ii: item._ii, item }
            }
          }
          return null
        }
        const hit = scan(group.items)
        if (hit) return hit
        for (const sec of group.sections || []) {
          const secHit = scan(sec.items)
          if (secHit) return secHit
        }
      }
      return null
    },
    openPortalByPageKey(pageKey) {
      const found = this.findMenuByPageKey(pageKey)
      if (!found || found.gi == null) return
      this.openItem(found.gi, found.ii, found.si ?? -1)
    },
    onHomeQuickMorePick(pageKey) {
      this.openPortalByPageKey(pageKey)
      this.homeQuickMoreOpen = false
    },
    findMenuItem(path) {
      const hit = locateMenuEmbedByPath(this.filteredGroups || [], path)
      if (!hit) return null
      return { gi: hit.gi, si: hit.si ?? -1, ii: hit.ii }
    },
    restoreLastPage() {
      if (this.noPortalPages) return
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
      this.openItem(found.gi, found.ii, found.si ?? -1)
    },
    openInNewTab(path) {
      window.open(path, '_blank')
    },
    groupIconSvg(group) {
      return menuGroupIconSvg(group)
    },
    focusSideMenuSearch() {
      this.setSideCollapsed(false)
      this.$nextTick(() => {
        const el = this.$el?.querySelector?.('.main-side-search input')
        if (el && typeof el.focus === 'function') el.focus()
      })
    },
    onHomeSearchApply(keyword) {
      const kw = String(keyword || '').trim()
      if (!kw) return
      this.menuKeyword = kw
      this.setSideCollapsed(false)
      this.$nextTick(() => {
        const el = this.$el?.querySelector?.('.main-side-search input')
        if (el && typeof el.focus === 'function') {
          el.focus()
          if (typeof el.select === 'function') el.select()
        }
      })
    },
    onHomeUserCommand(command) {
      const shell = this.$refs.authShell
      if (shell && typeof shell.onUserCommand === 'function') {
        shell.onUserCommand(command)
      } else if (command === 'logout') {
        this.onLogout()
      }
    },
    onMrpKpi(key) {
      if (key === 'outTh' && this.canShowOutThHome) {
        this.openOutThEmbed()
        return
      }
      if (key === 'alert' && this.canShowOutThHome) {
        this.openOutThWithStatus('待办')
        return
      }
      if (key === 'modules') {
        this.focusSideMenuSearch()
      }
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
  /* 同色系深浅：一级最深 → 三级最浅 */
  --main-menu-l1: #103e4c;
  --main-menu-l2: #155466;
  --main-menu-l3: #1a6578;
  --main-menu-hover: rgba(255, 255, 255, 0.1);
  --main-menu-active: #1a93a2;
  --main-side-text: rgba(255, 255, 255, 0.92);
  --main-side-text-muted: rgba(255, 255, 255, 0.55);

  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: var(--main-font);
  font-size: 12px;
  color: var(--main-text);
  background: var(--main-paper);
}

.main-side-toggle {
  position: fixed;
  top: 50%;
  z-index: 2147483000;
  width: 36px;
  height: 36px;
  padding: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid #d9dde3;
  border-radius: 50%;
  background: #ffffff;
  color: #409eff;
  font-size: 18px;
  line-height: 1;
  cursor: pointer;
  box-shadow: 0 1px 4px rgba(15, 35, 55, 0.08);
  transition: left 0.28s ease, transform 0.28s ease, background 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease, border-radius 0.15s ease, width 0.15s ease, height 0.15s ease;
}

.main-side-toggle.anim-expand {
  transition: left 0.8s ease, transform 0.8s ease, background 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease, border-radius 0.15s ease, width 0.15s ease, height 0.15s ease;
}

.main-side-toggle.is-resizing {
  transition: left 0s, transform 0s, background 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease;
}

.main-side-toggle.is-collapsed {
  width: 29px;
  height: 47px;
  border-radius: 0 24px 24px 0;
  border-left-color: transparent;
  box-shadow: 1px 1px 4px rgba(15, 35, 55, 0.08);
}

.main-side-toggle:hover {
  background: #ffffff;
  border-color: #c8ced6;
  box-shadow: 0 2px 8px rgba(15, 35, 55, 0.12);
  color: #2f8df0;
}

.main-side-toggle.is-collapsed:hover {
  background: #ffffff;
  border-color: #c8ced6;
}

.main-side-toggle:disabled {
  cursor: wait;
  opacity: 0.92;
}

.main-side-toggle-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: inherit;
  width: 18px;
  height: 18px;
  font-size: 18px;
}

.main-side-toggle :deep(.el-icon) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: inherit;
  width: 18px !important;
  height: 18px !important;
  font-size: 18px !important;
}

.main-side-toggle :deep(.el-icon svg) {
  width: 18px;
  height: 18px;
}

.main-side-toggle-tip {
  position: absolute;
  left: calc(100% + 10px);
  top: 50%;
  transform: translateY(-50%);
  padding: 6px 10px;
  border-radius: 4px;
  background: #303133;
  color: #fff;
  font-size: 12px;
  font-weight: 400;
  line-height: 1.2;
  white-space: nowrap;
  pointer-events: none;
  opacity: 0;
  visibility: hidden;
  transition: opacity 0.12s ease, visibility 0.12s ease;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.18);
  z-index: 1;
}

.main-side-toggle-tip::before {
  content: '';
  position: absolute;
  left: -5px;
  top: 50%;
  margin-top: -5px;
  width: 0;
  height: 0;
  border-style: solid;
  border-width: 5px 5px 5px 0;
  border-color: transparent #303133 transparent transparent;
}

.main-side-toggle:hover .main-side-toggle-tip,
.main-side-toggle:focus-visible .main-side-toggle-tip {
  opacity: 1;
  visibility: visible;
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
  /* 默认无过渡：拖拽改宽必须跟手；仅折叠/展开动画时再开 transition */
  transition: none;
  /* 不要常驻 will-change：侧栏宽度变化会让右侧主内容整体重排，
     常驻合成层会导致滚动/悬停时一顿一顿。只在动画期间提升。 */
  will-change: auto;
}

.main-side.anim-expand {
  transition: width 0.8s ease, flex-basis 0.8s ease, border-color 0.8s ease;
  will-change: width, flex-basis;
}

.main-side.anim-collapse {
  transition: width 0.28s ease, flex-basis 0.28s ease, border-color 0.28s ease;
  will-change: width, flex-basis;
}

.main-side.is-resizing {
  transition: none !important;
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
  cursor: pointer;
}

.main-side-brand:hover {
  background: rgba(255, 255, 255, 0.06);
}

.main-side-brand-logo {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: transparent;
  box-shadow: none;
  flex-shrink: 0;
  overflow: hidden;
}

.main-side-brand-logo-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.main-side-brand-text {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
  line-height: 1.2;
}

.main-side-brand-text strong {
  font-size: 14px;
  font-weight: 700;
  color: #fff;
  letter-spacing: 0.02em;
  line-height: 1.25;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.main-side-brand-text span {
  font-size: 10px;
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
  font-size: 14px;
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
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.main-side-nav::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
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
  /* 贴右缘并向外伸出一半，加宽命中区；父级 overflow:hidden 会裁外半，内侧仍约 5px 可拖 */
  right: 0;
  width: 10px;
  margin-right: -5px;
  height: 100%;
  cursor: col-resize;
  z-index: 20;
  background: transparent;
  box-sizing: border-box;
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
.main-side-item-row {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-width: 0;
}

.main-side-fav {
  flex: none;
  width: 22px;
  height: 22px;
  margin-left: auto;
  padding: 0;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: rgba(255, 255, 255, 0.35);
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
  opacity: 0;
  transition: opacity 0.12s ease, color 0.12s ease, background 0.12s ease;
}

.main-side-menu :deep(.el-menu-item:hover) .main-side-fav,
.main-side-menu :deep(.el-sub-menu .el-menu-item:hover) .main-side-fav,
.main-side-fav.is-on {
  opacity: 1;
}

.main-side-fav:hover {
  background: rgba(255, 255, 255, 0.12);
  color: #ffe08a;
}

.main-side-fav.is-on {
  color: #ffd76a;
  opacity: 1;
}

.main-quick-more-empty {
  margin: 0;
  font-size: 13px;
  color: #64748b;
  line-height: 1.6;
}

.main-quick-more-list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.main-quick-more-list li + li {
  margin-top: 8px;
}

.main-quick-more-btn {
  width: 100%;
  text-align: left;
  padding: 10px 12px;
  border: 1px solid #d8e6ec;
  border-radius: 10px;
  background: #f8fbfc;
  cursor: pointer;
  font-family: inherit;
}

.main-quick-more-btn:hover {
  border-color: #7eb8c4;
  background: #eef7f9;
}

.main-quick-more-title {
  display: block;
  font-size: 14px;
  font-weight: 600;
  color: #0f4d5c;
}

.main-quick-more-hint {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  color: #64748b;
}

.main-side-menu :deep(.el-menu-item) {
  font-size: 15px;
  height: 38px;
  line-height: 38px;
  border-radius: 8px;
  margin: 2px 6px;
  font-weight: 500;
  letter-spacing: 0.02em;
  color: #fff;
  padding-left: 12px !important;
  padding-right: 28px !important;
  background: transparent;
  display: flex !important;
  align-items: center;
  min-width: 0;
  box-sizing: border-box;
}

/* 一级：侧栏底色（各业务分组统一高度与折叠箭头位） */
.main-side-menu > :deep(.el-sub-menu > .el-sub-menu__title) {
  color: #fff !important;
  background: var(--main-menu-l1) !important;
  box-shadow: none;
  height: 42px;
  line-height: 42px;
  margin: 2px 4px;
  border-radius: 8px;
  padding-left: 12px !important;
  padding-right: 32px !important;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.main-side-menu :deep(.el-sub-menu__title .main-side-group-title) {
  display: flex;
  align-items: center;
  gap: 9px;
  flex: 1 1 auto;
  min-width: 0;
  max-width: 100%;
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

.main-side-menu :deep(.el-sub-menu__title .main-side-group-text) {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.main-side-menu :deep(.el-sub-menu__title:hover),
.main-side-menu :deep(.el-menu-item:hover) {
  background: var(--main-menu-hover) !important;
}

.main-side-menu :deep(.el-sub-menu__icon-arrow) {
  display: inline-flex !important;
  align-items: center;
  justify-content: center;
  right: 12px;
  margin-top: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 16px;
  height: 16px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.55);
}
.main-side-section-title {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 二级容器：中层青 */
.main-side-menu > :deep(.el-sub-menu > .el-menu) {
  margin: 2px 8px 8px 10px;
  padding: 4px 0 4px;
  border-left: none;
  border-radius: 10px;
  background: var(--main-menu-l2) !important;
}

/* 二级叶子项 */
.main-side-menu > :deep(.el-sub-menu > .el-menu > .el-menu-item) {
  padding-left: 14px !important;
  min-width: 0;
  height: 30px;
  line-height: 30px;
  margin: 2px 6px;
  border-radius: 8px;
  font-size: 13.5px;
  font-weight: 500;
  letter-spacing: 0.02em;
  color: rgba(255, 255, 255, 0.9);
  background: transparent;
}

/* 二级分组标题 */
.main-side-menu > :deep(.el-sub-menu > .el-menu > .el-sub-menu > .el-sub-menu__title) {
  padding-left: 14px !important;
  min-width: 0;
  height: 30px;
  line-height: 30px;
  margin: 2px 6px;
  border-radius: 8px;
  font-size: 13.5px;
  font-weight: 500;
  letter-spacing: 0.01em;
  color: rgba(255, 255, 255, 0.88) !important;
  background: transparent;
  box-shadow: none;
}

/* 三级容器：更浅一层 */
.main-side-menu > :deep(.el-sub-menu > .el-menu > .el-sub-menu > .el-menu) {
  margin: 2px 6px 6px 10px;
  padding: 2px 0 4px;
  border-left: none;
  border-radius: 8px;
  background: var(--main-menu-l3) !important;
}

/* 三级叶子项 */
.main-side-menu > :deep(.el-sub-menu > .el-menu > .el-sub-menu > .el-menu > .el-menu-item) {
  padding-left: 14px !important;
  min-width: 0;
  height: 30px;
  line-height: 30px;
  margin: 2px 6px;
  border-radius: 8px;
  font-size: 13.5px;
  font-weight: 500;
  letter-spacing: 0.02em;
  color: rgba(255, 255, 255, 0.9);
  background: transparent;
}

.main-side-menu :deep(.el-menu-item.is-active) {
  background: rgba(255, 255, 255, 0.14) !important;
  color: #fff;
  font-weight: 600;
  box-shadow: none;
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

.main-main.is-showing-home {
  margin: 10px 12px 10px 10px;
  border: 1px solid #dce4ef;
  border-radius: 16px;
  background: #eff4f9;
  box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.75) inset;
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

.main-panel.is-home {
  border: 0;
  background: transparent;
}

.main-embed {
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
  background: #fff;
  background: #fff;
}

.pending-page {
  flex: 1;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px 20px;
  background:
    radial-gradient(520px 280px at 50% 0%, rgba(214, 236, 246, 0.95), transparent 70%),
    #f7fbfc;
}

.pending-card {
  width: min(420px, 100%);
  text-align: center;
  padding: 36px 28px 32px;
  border: 1px solid #d5e6ec;
  border-radius: 16px;
  background: #fff;
  box-shadow: 0 10px 28px rgba(26, 109, 128, 0.08);
}

.pending-card h2 {
  margin: 0;
  font-size: 22px;
  font-weight: 600;
  color: #1f4f5c;
  letter-spacing: 0.04em;
}

.pending-note {
  margin: 14px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: #8aa0a8;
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

.main-home.main-home-mrp {
  padding: 0;
  overflow: hidden;
  background: #EEF3FB;
}

.main-home-mrp {
  flex: 1;
  width: 100%;
  min-width: 0;
  max-width: 100%;
  min-height: 0;
  max-height: 100%;
  padding: 0;
  background: #EEF3FB;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  align-items: stretch;
}

.main-home-mrp > .mrp {
  flex: 1 1 auto;
  width: 100%;
  min-width: 0;
  min-height: 0;
  max-height: 100%;
  overflow: hidden;
}

.main-main.is-mrp-home {
  margin: 0;
  border: 0;
  border-radius: 0;
  background: transparent;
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
/* 管理中心：左侧栏通顶 + 右侧顶栏页签 */
.main-paper-theme.fv-auth-shell-page,
.main-paper-theme .fv-auth-shell,
.main-paper-theme .fv-auth-shell-body {
  background: #eef1f6 !important;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}
.main-paper-theme .fv-auth-shell-body {
  position: relative;
}
.main-paper-theme .page-header {
  position: absolute;
  top: 0;
  left: var(--main-side-offset, 200px);
  right: 0;
  z-index: 100;
  box-sizing: border-box;
  height: var(--main-topbar-h, 44px);
  min-height: var(--main-topbar-h, 44px);
  padding: 0 12px 0 8px;
  gap: 8px;
  background: #ffffff;
  border-bottom: 1px solid #d8e6ec;
  box-shadow: none;
  transition: left 0.2s ease;
  overflow: hidden;
  isolation: isolate;
}
.main-paper-theme .page-header .title {
  display: none;
}
.main-paper-theme .page-header .header-leading {
  margin-left: 0;
  padding-left: 0;
  border-left: none;
  order: 2;
}
.main-paper-theme .page-header .header-extra {
  order: 1;
  flex: 1 1 auto;
  min-width: 0;
  justify-content: flex-start;
  padding: 0;
  overflow: visible;
  position: relative;
}
.main-paper-theme .page-header .header-user {
  order: 3;
}
.main-header-tabs {
  flex: 1 1 auto;
  min-width: 0;
  height: 100%;
  display: flex;
  align-items: flex-end;
}
.main-tab-strip-scroll {
  display: flex;
  align-items: flex-end;
  gap: 2px;
  min-width: 0;
  width: 100%;
  height: 100%;
  overflow: hidden;
}
.main-tab {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 112px;
  height: 30px;
  margin-bottom: 0;
  padding: 0 8px 0 10px;
  border: 1px solid transparent;
  border-bottom: none;
  border-radius: 8px 8px 0 0;
  background: transparent;
  color: #5f7280;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  flex: 0 1 auto;
  font-family: inherit;
}
.main-tab:hover {
  color: #1a5562;
  background: rgba(20, 158, 174, 0.08);
}
.main-tab.is-active {
  color: #0f6f7c;
  background: #fff;
  border-color: #d8e6ec;
  font-weight: 600;
  box-shadow: 0 1px 0 #fff;
}
/* 工作台与系统纸色底一致（非白色内容页） */
.main-tab.is-home {
  background: var(--main-paper, #f5f7f9);
  border-color: #d8e6ec;
  color: #3d5a66;
}
.main-tab.is-home:hover {
  background: #eef2f5;
  color: #1a5562;
}
.main-tab.is-home.is-active {
  background: var(--main-paper, #f5f7f9);
  border-color: #d8e6ec;
  color: #0f6f7c;
  box-shadow: 0 1px 0 var(--main-paper, #f5f7f9);
}
.main-tab-title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.main-tab-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  border-radius: 4px;
  color: #8b9ba6;
  font-size: 14px;
  line-height: 1;
  flex-shrink: 0;
}
.main-tab-close:hover {
  color: #1a5562;
  background: rgba(15, 61, 74, 0.08);
}
.main-paper-theme .main-root {
  padding-top: 0;
  min-height: 0;
  overflow: hidden;
}
.main-paper-theme .main-side {
  position: relative;
  z-index: 110;
}
.main-paper-theme .main-main {
  padding-top: var(--main-topbar-h, 40px);
  box-sizing: border-box;
  min-height: 0;
  overflow: hidden;
  position: relative;
  z-index: 1;
}
.main-paper-theme .main-panel {
  position: relative;
  z-index: 0;
  min-height: 0;
  overflow: hidden;
}
.main-paper-theme .main-embed {
  position: relative;
  z-index: 0;
}
.main-paper-theme .user-avatar,
.main-paper-theme .user-avatar-img {
  width: 26px;
  height: 26px;
}
.main-paper-theme .user-avatar {
  background: #149eae !important;
  font-size: 11px;
  font-weight: 650;
}
.main-paper-theme .user-avatar-img {
  border: 1px solid #dbe9ee;
  background: #fff;
}
.main-paper-theme .user-name {
  color: #1d3b46;
  font-size: 12px;
  font-weight: 600;
}
.main-paper-theme .user-role {
  font-size: 10px;
}
.main-paper-theme .user-trigger {
  padding: 2px 6px 2px 2px;
  gap: 6px;
  border-radius: 999px;
  background: #eef6f8;
  border: 1px solid #dbe9ee;
}
</style>
