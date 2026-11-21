<template>
  <div class="mrp mrp-home-embed">
    <div class="main">
      <MTopBar
        v-model:search="homeSearch"
        :period="d.period"
        title="首页"
        :menu-collapsed="menuCollapsed"
        :crumbs="[]"
        :user="d.user"
        :bell-count="bellCount"
        @bell="$emit('bell')"
        @title-click="$emit('title-click')"
        @search-apply="$emit('search-apply', $event)"
        @user-command="$emit('user-command', $event)"
      />
      <div class="body">
        <div class="row-hero">
          <section class="hero">
            <div class="hero-art hero-art-photo" :style="{ backgroundImage: 'url(' + d.heroImage + ')' }" />
            <div class="hero-glow" />
            <div class="hero-left">
              <h1 class="hero-title">
                <template v-if="d.user && d.user.name && d.user.name !== '访客'">欢迎回来，{{ d.user.name }}！</template>
                <template v-else>欢迎使用物料组管理系统！</template>
              </h1>
              <p v-if="d.heroSubtitle" class="hero-sub">{{ d.heroSubtitle }}</p>
            </div>
          </section>
        </div>

        <div class="row-stats">
          <div class="kpi-row">
            <div
              v-for="k in d.kpis"
              :key="k.lb"
              class="kpi"
              @click="$emit('kpi', k.kpiKey)"
            >
              <span class="kpi-ico" :style="icoStyle(k.tone)"><MIcon :name="k.ic" :size="19" /></span>
              <div>
                <div class="kpi-val">{{ k.val }}</div>
                <div class="kpi-lb">{{ k.lb }}</div>
                <div v-if="k.delta" class="kpi-delta" :class="k.dir">{{ k.delta }}</div>
              </div>
              <span class="kpi-spark">
                <MSpark :data="k.spark" :tone="k.dir === 'down' ? 'red' : k.tone" :w="64" :h="30" />
              </span>
            </div>
          </div>
        </div>

        <div class="row-main grid-home3">
          <MCard
            title="项目列表"
            class-name="pl-card-home"
            :count="projectListCountLabel"
            action="全部项目"
            body-class="flush"
            @action="openProjectList"
          >
            <div class="pl-list">
              <div
                v-for="(p, i) in displayProjects"
                :key="p.code + '-' + i"
                :class="'pl-row' + (i === plActive ? ' is-on' : '')"
                @click="plActive = i"
              >
                <img
                  class="pl-thumb"
                  :src="p.img"
                  alt=""
                  loading="lazy"
                  decoding="async"
                />
                <div class="pl-main">
                  <div class="pl-name">
                    <span v-if="p.code" class="pl-code mono">{{ p.code }}</span>{{ p.name }}
                  </div>
                  <div class="pl-date">{{ p.owner }}</div>
                  <div class="pl-bar"><i :style="{ width: p.progress + '%' }" /></div>
                </div>
                <div style="display: flex; flex-direction: column; align-items: flex-end; gap: 4px; flex: none">
                  <MChip :tone="p.tone">{{ p.status }}</MChip>
                  <span class="pl-pct">{{ p.progress }}%</span>
                </div>
              </div>
            </div>
          </MCard>

          <section
            class="card fp-card-home"
            :class="{ 'is-fn-tab': tab === 0 }"
            style="display: flex; flex-direction: column; min-height: 0"
          >
            <div class="fp-upper">
              <div class="fp-head">
                <div style="flex: 1; min-width: 0">
                  <div style="display: flex; align-items: center; gap: 9px">
                    <span class="fp-title">{{ fp.name }}</span>
                    <MChip :tone="fp.tone">{{ fp.status }}</MChip>
                  </div>
                  <div class="fp-meta">
                    <span><MIcon name="calendar" :size="15" />{{ fp.code }}</span>
                    <span><MIcon name="dashboard" :size="15" />MC：{{ fp.mc || '—' }}</span>
                    <span><MIcon name="file" :size="15" />PC：{{ fp.pc || '—' }}</span>
                  </div>
                </div>
              </div>
              <div class="fp-tabs">
                <span
                  v-for="(t2, i) in d.fpTabs"
                  :key="t2"
                  :class="'tab' + (i === tab ? ' is-on' : '')"
                  @click="tab = i"
                >{{ t2 }}</span>
              </div>
            </div>
            <div v-if="tab === 0" class="fn-grid">
              <div
                v-for="f in filteredFnTiles"
                :key="f.t"
                class="fn-tile"
                :class="{ 'fn-tile-static': !f.pageKey }"
                @click="f.pageKey && openByPageKey(f.pageKey)"
              >
                <span class="fn-ico" :style="icoStyle(f.tone)"><MIcon :name="f.ic" :size="18" /></span>
                <div style="min-width: 0">
                  <div class="fn-t">{{ f.t }}</div>
                  <div class="fn-d">{{ f.d }}</div>
                </div>
              </div>
            </div>
            <div v-else-if="tab === 1" class="tab-panel">
              <div class="ov-grid">
                <div v-for="s in ovStats" :key="s.k" class="ov-stat">
                  <div class="ov-v">{{ s.v }}</div>
                  <div class="ov-k">{{ s.k }}</div>
                </div>
              </div>
              <div class="ms-row">
                <div v-for="m in milestones" :key="m.t" :class="'ms-step ' + m.s">
                  <span class="ms-line" />
                  <span class="ms-dot" />
                  <div class="ms-t">{{ m.t }}</div>
                  <div class="ms-d">{{ m.d }}</div>
                </div>
              </div>
              <div style="margin-top: auto; padding-top: 9px; border-top: 1px dashed #E8F0F2; display: flex; align-items: center; gap: 12px">
                <span class="tiny muted">需求 <b class="mono" style="color: #304751">2,400</b> 件</span>
                <MGapMini :stock="1560" :transit="460" :gap="380" />
                <span class="tiny muted">库存 <b class="mono" style="color: #43798A">1,560</b></span>
                <span class="tiny muted">在途 <b class="mono" style="color: #6FA0B5">460</b></span>
                <span class="tiny" style="color: #A9803F; margin-left: auto; font-weight: 500">缺口 <b class="mono">380</b> 件 · 42 项料号</span>
              </div>
            </div>
            <div v-else-if="tab === 2" class="tab-panel">
              <div
                v-for="(r, i) in d.todos"
                :key="r.k"
                class="risk-row"
                @click="openByPageKey(r.pageKey)"
              >
                <span class="risk-ico" :style="icoStyle(i < 2 ? 'amber' : 'blue')"><MIcon :name="taskIc(i)" :size="13" /></span>
                <span class="risk-t">{{ r.k }} · <b class="mono">{{ r.v }}{{ r.u }}</b><span class="tiny muted" style="margin-left: 6px">{{ r.s }}</span></span>
                <span class="act-link">{{ r.a }}<MIcon name="chevRight" :size="10" /></span>
              </div>
              <div class="tiny muted" style="margin-top: auto; padding-top: 8px; border-top: 1px dashed #E8F0F2">
                最早需求日 <b class="mono" style="color: #A9803F">11-15</b> · 今日需审核 12 笔 · 预计耗时 40 分钟
              </div>
            </div>
            <div v-else-if="tab === 3" class="tab-panel">
              <div style="display: flex; align-items: center; gap: 8px">
                <template v-for="(m, i) in collabMembers" :key="m">
                  <span v-if="i > 0" style="color: #C6D6DA">·</span>
                  <span class="mb-ava">{{ m.slice(0, 1) }}</span>
                  <span class="tiny">{{ m }}{{ i === 0 ? '（负责）' : '' }}</span>
                </template>
                <span class="act-link" style="margin-left: auto">+ 邀请协作</span>
              </div>
              <div style="margin-top: 8px; border-top: 1px dashed #E8F0F2; padding-top: 4px">
                <div v-for="f2 in collabFeed" :key="f2.what" class="mb-row" style="padding: 5px 0">
                  <span class="dy-dot" />
                  <span class="tiny" style="flex: 1"><b>{{ f2.who }}</b> <span class="muted">{{ f2.what }}</span></span>
                  <span class="mono tiny muted">{{ f2.when }}</span>
                </div>
              </div>
              <div class="tiny muted" style="margin-top: auto; padding-top: 8px; border-top: 1px dashed #E8F0F2">
                项目群「物料协同」· 今日动态已同步
              </div>
            </div>
            <div v-else class="tab-panel">
              <div v-for="f2 in docRows" :key="f2.t" class="mb-row">
                <span class="risk-ico" :style="icoStyle(f2.tone)"><MIcon :name="f2.ic" :size="13" /></span>
                <span class="risk-t">{{ f2.t }}<span class="tiny muted" style="margin-left: 8px">{{ f2.m }}</span></span>
                <span class="act-link"><MIcon name="upload" :size="11" /></span>
              </div>
              <div class="tiny muted" style="margin-top: auto; padding-top: 8px; border-top: 1px dashed #E8F0F2">
                共 18 份文档 · 最近更新 <b class="mono">11-08</b> · 权限：项目组可见
              </div>
            </div>
          </section>

          <div class="stack">
            <MCard title="项目风险预警" count="3" action="缺料风险管理" style="flex: 1">
              <div
                v-for="r in d.risks"
                :key="r.t"
                class="risk-row"
                @click="onRisk(r)"
              >
                <span class="risk-ico" :style="icoStyle(r.tone)"><MIcon :name="r.ic" :size="13" /></span>
                <span class="risk-t">{{ r.t }}</span>
                <span class="risk-v" :style="{ color: toneFg(r.tone) }">{{ r.v }}</span>
              </div>
            </MCard>
            <MCard
              title="快捷入口"
              :count="quickCountLabel"
              :action="quickMoreAction"
              style="min-height: 122px; display: flex; flex-direction: column"
              @action="$emit('quick-more')"
            >
              <div class="q3">
                <div
                  v-for="q in d.quickRef"
                  :key="q.pageKey || q.t"
                  class="q3-tile"
                  :title="q.d"
                  @click="openByPageKey(q.pageKey)"
                >
                  <span class="fn-ico" :style="{ ...icoStyle(q.tone), width: '26px', height: '26px' }">
                    <MIcon :name="q.ic" :size="13" />
                  </span>
                  <span class="q3-t">{{ q.t }}</span>
                </div>
              </div>
            </MCard>
          </div>
        </div>

        <div class="row-charts grid-home2 grid-home-charts">
          <MCard title="MRP建议下单">
            <template #foot>
              <span class="legend-row">
                <span
                  v-for="s in d.progTrend.series"
                  :key="s.name"
                  class="it"
                >
                  <i class="lg-dot" :style="{ background: toneFg(s.tone) }" />{{ s.name }}
                </span>
              </span>
            </template>
            <MLineChart
              :labels="d.progTrend.labels"
              :series="d.progTrend.series"
              :height="112"
              :y-max="d.progTrend.yMax || 0"
              :ticks="d.progTrend.ticks || [0, 30, 60, 90, 120]"
              :unit="d.progTrend.unit != null ? d.progTrend.unit : ''"
            />
          </MCard>
          <MCard title="实投/计划投产">
            <template #foot>
              <span class="legend-row">
                <span
                  v-for="s in d.kitTrend.series"
                  :key="s.name"
                  class="it"
                >
                  <i class="lg-dot" :style="{ background: toneFg(s.tone) }" />{{ s.name }}
                </span>
              </span>
            </template>
            <MLineChart
              :labels="d.kitTrend.labels"
              :series="d.kitTrend.series"
              :height="112"
              :y-max="d.kitTrend.yMax || 0"
              :ticks="d.kitTrend.ticks || [0, 500, 1000, 1500, 2000]"
              :unit="d.kitTrend.unit != null ? d.kitTrend.unit : ''"
            />
          </MCard>
        </div>
      </div>
    </div>

    <HomeProjectListDialog
      v-model="projectDialogOpen"
      :rows="d.projectDialogRows || []"
      :loading="false"
    />
  </div>
</template>

<script>
import MIcon from './MIcon.vue'
import MChip from './MChip.vue'
import MCard from './MCard.vue'
import MTopBar from './MTopBar.vue'
import MGapMini from './MGapMini.vue'
import MSpark from './MSpark.vue'
import MLineChart from './MLineChart.vue'
import HomeProjectListDialog from './HomeProjectListDialog.vue'
import { toneBg, toneFg } from './mrpTones.js'

const TASK_ICS = ['receipt', 'clock', 'clipboard', 'globe']

export default {
  name: 'VariantLedger',
  components: { MIcon, MChip, MCard, MTopBar, MGapMini, MSpark, MLineChart, HomeProjectListDialog },
  props: {
    data: { type: Object, required: true },
    menuCollapsed: { type: Boolean, default: false }
  },
  emits: [
    'navigate-item',
    'navigate-page-key',
    'bell',
    'title-click',
    'search-apply',
    'user-command',
    'kpi',
    'out-th',
    'quick-more'
  ],
  data() {
    return {
      tab: 0,
      plActive: 0,
      homeSearch: '',
      homeSearchQ: '',
      projectDialogOpen: false,
      _searchTimer: null
    }
  },
  computed: {
    d() {
      return this.data || {}
    },
    displayProjects() {
      const q = String(this.homeSearchQ || '').trim().toLowerCase()
      const top = this.d.projects || []
      if (!q) return top
      return top.filter((p) => this.projectMatchesQuery(p, q))
    },
    projectListCountLabel() {
      const total = Number(this.d.projectTotal)
      const top = Math.min(5, (this.d.projects || []).length)
      if (String(this.homeSearchQ || '').trim()) {
        return `${this.displayProjects.length} 条匹配`
      }
      if (total > top) return `TOP ${top} · 共 ${total} 个`
      return `${top} 个`
    },
    filteredFnTiles() {
      const q = String(this.homeSearchQ || '').trim().toLowerCase()
      const tiles = this.d.fnTiles || []
      if (!q) return tiles
      return tiles.filter(
        (f) =>
          String(f.t || '').toLowerCase().includes(q) ||
          String(f.d || '').toLowerCase().includes(q)
      )
    },
    fp() {
      const list = this.displayProjects
      return list[this.plActive] || list[0] || {}
    },
    bellCount() {
      const p = Number(this.d.totals?.pendingOrders) || 0
      return p > 0 ? p : 3
    },
    quickCountLabel() {
      const n = (this.d.quickRef || []).length
      const total = Number(this.d.quickTotal) || n
      if (total > 3) return `展示 ${n} · 共 ${total}`
      if (total > 0) return `${total} 项`
      return '收藏菜单添加入口'
    },
    quickMoreAction() {
      const more = (this.d.quickMore || []).length
      return more > 0 ? `更多（${more}）` : ''
    },
    ovStats() {
      const fp = this.fp
      return [
        { v: String(fp.parts || 0), k: '项目料号' },
        { v: String(fp.gapParts || 0), k: '缺口料号' },
        { v: String(fp.gapQty || 0), k: '缺口（件）' },
        { v: '86%', k: '物料齐套率' }
      ]
    },
    milestones() {
      return [
        { t: '需求确认', d: '11.05', s: 'done' },
        { t: '核料运算', d: '11.09', s: 'doing' },
        { t: '物料齐套', d: '11.15', s: '' },
        { t: '试产验证', d: '11.22', s: '' },
        { t: '量产交付', d: '11.30', s: '' }
      ]
    },
    collabMembers() {
      return [this.fp.owner || '—', '王敏', '赵鹏']
    },
    collabFeed() {
      return [
        { who: '系统', what: '外发表单看板已同步', when: '今日 06:00' },
        { who: this.fp.owner, what: `打开模块 ${this.fp.name}`, when: '今日 10:24' }
      ]
    },
    docRows() {
      return [
        { ic: 'file', tone: 'green', t: '菜单配置导出.xlsx', m: '系统 · 只读' },
        { ic: 'chart', tone: 'blue', t: '外发状态分布.pdf', m: '系统生成' }
      ]
    }
  },
  watch: {
    homeSearch(v) {
      clearTimeout(this._searchTimer)
      this._searchTimer = setTimeout(() => {
        this.homeSearchQ = v
      }, 220)
    },
    displayProjects(list) {
      if (this.plActive >= (list?.length || 0)) this.plActive = 0
    }
  },
  beforeUnmount() {
    clearTimeout(this._searchTimer)
  },
  methods: {
    projectMatchesQuery(p, q) {
      const blob = [p.name, p.code, p.owner, p.mc, p.pc, p.status, p.period]
        .map((v) => String(v || '').toLowerCase())
        .join(' ')
      return blob.includes(q)
    },
    openProjectList() {
      this.projectDialogOpen = true
    },
    toneFg,
    taskIc(i) {
      return TASK_ICS[i] || 'receipt'
    },
    icoStyle(tone) {
      return { background: toneBg(tone), color: toneFg(tone) }
    },
    openByPageKey(pageKey) {
      if (!pageKey) return
      const hit = (this.d.menuItems || []).find((it) => it && it.pageKey === pageKey)
        || (this.fp._items || []).find((it) => it && it.pageKey === pageKey)
      if (hit && hit._gi != null) {
        this.$emit('navigate-item', hit)
        return
      }
      this.$emit('navigate-page-key', pageKey)
    },
    onRisk(r) {
      if (r.action === 'outTH') this.$emit('out-th', '')
      else this.openByPageKey(r.action)
    }
  }
}
</script>
