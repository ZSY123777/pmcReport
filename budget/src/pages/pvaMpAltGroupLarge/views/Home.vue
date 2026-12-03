<template>
  <div class="mp-page">
    <div class="mp-shell">
      <header class="mp-header">
        <div>
          <h1 class="mp-title">大替代组（实时计算）</h1>
          <p class="mp-sub">
            不需要维护，全部由 BOM维护 的「替代组」+ SAP 库存账龄实时算出。
            <b>大替代组</b> = 替代组的连通分量（A 与 B 互替、B 与 C 互替 ⇒ A/B/C 同属一个大替代组）；
            <b>优先级</b> = 同一组内按库存堆龄排，&gt;365 天库存最多的排 1（老料先出）。
          </p>
        </div>
        <div class="mp-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
          <el-tag type="info" effect="plain" size="small">只读 · 自动生成</el-tag>
        </div>
      </header>

      <el-alert
        v-if="lastError"
        class="mp-alert"
        type="error"
        :title="lastError"
        show-icon
        :closable="true"
        @close="lastError = ''"
      />

      <section class="mp-toolbar">
        <el-button :loading="loading" @click="reload">刷新数据</el-button>
        <span class="mp-hint">
          共 {{ rows.length }} 个料号 / {{ groupCount }} 个大替代组
        </span>
      </section>

      <section class="mp-filterbar">
        <el-input
          v-model="keyword"
          class="mp-kw"
          size="small"
          clearable
          placeholder="搜索 BOM料号 / 大替代组 / 替代组 / 机种"
          :prefix-icon="Search"
        />
        <el-select v-model="groupFilter" class="mp-f" size="small" clearable filterable placeholder="大替代组">
          <el-option v-for="g in allGroups" :key="g" :label="g" :value="g" />
        </el-select>
        <el-select v-model="adviceFilter" class="mp-f" size="small" clearable placeholder="采购建议">
          <el-option label="先消耗旧库存，不下单" value="先消耗旧库存，不下单" />
          <el-option label="建议下单" value="建议下单" />
        </el-select>
        <span class="mp-filter-hint">显示 <b>{{ visibleRows.length }}</b> / {{ rows.length }} 行</span>
      </section>

      <MpUniverSheet
        v-if="ready"
        ref="sheet"
        :model="model"
        :data-epoch="dataEpoch"
        :readonly="true"
        @change="() => {}"
      />

      <p class="mp-foot">
        列：大替代组 → BOM料号 → 替代组 → 大替代组优先级 → 机种 → 项目代码 → 库存 → &gt;365天库存 → 181~360天 → 需求用量 → 采购建议。<br>
        排序规则：组内先比 &gt;365 天库存（多的排 1），相等再比 181~360 天，依次往下 —— 库存压得越久优先级越高，先出老料。
      </p>
    </div>
  </div>
</template>

<script>
import { Search } from '@element-plus/icons-vue'
import MpUniverSheet from '../../pvaMpShared/MpUniverSheet.vue'
import { loadMcScope } from '../../pvaShared/mc'
import { loadAltGroupLarge, readMpError } from '../../pvaMpShared/mpApi'

const SHEET_ID = 'mp-alt-group-large'

export default {
  name: 'MpAltGroupLargeHome',
  components: { MpUniverSheet },
  data() {
    return {
      Search,
      backendOk: false,
      scopeLabel: '加载中…',
      loading: false,
      ready: false,
      lastError: '',
      dataEpoch: 0,
      columns: [],
      rows: [],
      keyword: '',
      groupFilter: '',
      adviceFilter: ''
    }
  },
  computed: {
    /** 所有出现的大替代组（q1、q2…），供下拉筛选 */
    allGroups() {
      const set = new Set()
      for (const row of this.rows || []) {
        const g = String(row?.altGroupLarge == null ? '' : row.altGroupLarge).trim()
        if (g) set.add(g)
      }
      return Array.from(set).sort((a, b) => {
        const na = Number(String(a).replace(/^q/i, '')) || 0
        const nb = Number(String(b).replace(/^q/i, '')) || 0
        return na - nb
      })
    },
    groupCount() {
      return this.allGroups.length
    },
    visibleRows() {
      const kw = String(this.keyword || '').trim().toLowerCase()
      const grp = String(this.groupFilter || '').trim()
      const adv = String(this.adviceFilter || '').trim()
      return (this.rows || []).filter((row) => {
        if (grp) {
          const v = String(row?.altGroupLarge == null ? '' : row.altGroupLarge).trim()
          if (v !== grp) return false
        }
        if (adv) {
          const v = String(row?.purchaseAdvice == null ? '' : row.purchaseAdvice).trim()
          if (v !== adv) return false
        }
        if (!kw) return true
        const hay = ['bomMaterialNo', 'altGroupLarge', 'altGroup', 'modelName', 'projectCode']
          .map((k) => String(row?.[k] == null ? '' : row[k]).toLowerCase())
          .join('\u0001')
        return hay.includes(kw)
      })
    },
    model() {
      return {
        sheetId: SHEET_ID,
        sheetName: '大替代组',
        workbookId: 'mp-alt-group-large-wb',
        workbookName: '大替代组',
        columns: this.columns,
        rows: this.visibleRows,
        periods: [],
        autofitRows: this.rows,
        // 同一大替代组为一组，组末画粗线
        groupBy: ['altGroupLarge']
      }
    }
  },
  async mounted() {
    await this.bootstrap()
  },
  methods: {
    async bootstrap() {
      const scope = await loadMcScope()
      this.scopeLabel = scope.label
      await this.reload()
    },
    async reload() {
      this.loading = true
      this.lastError = ''
      try {
        const data = await loadAltGroupLarge()
        this.columns = data?.columns || []
        this.rows = data?.rows || []
        this.ready = true
        this.backendOk = true
        this.dataEpoch += 1
      } catch (e) {
        this.lastError = readMpError(e)
        this.backendOk = false
        this.ready = false
      } finally {
        this.loading = false
      }
    }
  }
}
</script>

<style scoped>
.mp-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #f4f7fb 0%, #eef2f8 45%, #f8fafc 100%);
  padding: 24px;
}

.mp-shell {
  max-width: 1400px;
  margin: 0 auto;
}

.mp-header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.mp-title {
  font-size: 22px;
  margin-bottom: 8px;
}

.mp-sub {
  color: #64748b;
  line-height: 1.6;
  font-size: 13px;
  max-width: 900px;
}

.mp-tags {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  flex-wrap: wrap;
}

.mp-alert {
  margin-bottom: 12px;
}

.mp-toolbar,
.mp-filterbar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  margin-bottom: 12px;
}

.mp-kw {
  width: 260px;
}

.mp-f {
  width: 190px;
}

.mp-hint,
.mp-filter-hint {
  color: #64748b;
  font-size: 13px;
}

.mp-foot {
  margin-top: 12px;
  color: #94a3b8;
  font-size: 12px;
  line-height: 1.8;
}
</style>