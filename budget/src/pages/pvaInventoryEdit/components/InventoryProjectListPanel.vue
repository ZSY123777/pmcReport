<template>
  <div class="pl-panel">
    <p class="pl-hint">
      仅显示本人 MC/PC 相关项目。Excel 第二 Sheet「项目清单」除管理员（赵永晓、孙静等）外均为只读；管理员可在导出文件中改黄列并随库存一并提交。
    </p>
    <div class="pl-toolbar">
      <el-input
        v-model="keyword"
        clearable
        size="default"
        placeholder="搜索项目号 / 名称 / MC / PC"
        class="pl-search"
        :prefix-icon="Search"
      />
      <el-button type="primary" plain :loading="loading" @click="load">刷新</el-button>
      <span class="pl-meta">{{ visibleRows.length }} / {{ rows.length }} 条</span>
    </div>
    <div v-loading="loading" class="pl-grid-wrap">
      <table class="pl-grid">
        <thead>
          <tr>
            <th
              v-for="col in displayColumns"
              :key="col.field"
              :class="['th-' + col.field, { sticky: isStickyCol(col.field) }]"
            >
              {{ col.label }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in visibleRows" :key="row._key">
            <td
              v-for="col in displayColumns"
              :key="col.field"
              :class="['td-' + col.field, { sticky: isStickyCol(col.field) }]"
            >
              <span class="cell-text">{{ formatCell(row[col.field], col.field) }}</span>
            </td>
          </tr>
          <tr v-if="!visibleRows.length && !loading">
            <td class="empty" :colspan="displayColumns.length">暂无数据</td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script>
import { Search } from '@element-plus/icons-vue'
import { listProjectList } from '../api/pva'

export default {
  name: 'InventoryProjectListPanel',
  data() {
    return {
      Search,
      loading: false,
      keyword: '',
      keywordQ: '',
      columns: [],
      rows: [],
      _searchTimer: null
    }
  },
  computed: {
    displayColumns() {
      const order = ['ProjectNo', 'ProjectName', 'Mc', 'Pc', 'Pm2', 'ProductGroup4', 'Phase', 'TransferStatus']
      const rank = (field) => {
        const i = order.indexOf(field)
        return i === -1 ? order.length : i
      }
      return [...this.columns].sort((a, b) => rank(a.field) - rank(b.field))
    },
    visibleRows() {
      const q = this.keywordQ
      if (!q) return this.rows
      return this.rows.filter((row) => row._search.includes(q))
    }
  },
  watch: {
    keyword() {
      clearTimeout(this._searchTimer)
      this._searchTimer = setTimeout(() => {
        this.keywordQ = this.keyword.trim().toLowerCase()
      }, 200)
    }
  },
  mounted() {
    this.load()
  },
  beforeUnmount() {
    clearTimeout(this._searchTimer)
  },
  methods: {
    isStickyCol(field) {
      return field === 'ProjectNo' || field === 'ProjectName'
    },
    formatCell(v, field) {
      if (field === 'UploadTime' && v != null && v !== '') {
        const text = String(v)
        if (/^\d{4}-\d{2}-\d{2}T/.test(text)) {
          const d = new Date(text)
          if (!Number.isNaN(d.getTime())) {
            const pad = (n) => String(n).padStart(2, '0')
            return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
          }
        }
      }
      return v == null ? '' : v
    },
    async load() {
      this.loading = true
      try {
        const res = await listProjectList()
        const data = res.data?.data || {}
        this.columns = data.columns || []
        this.rows = (data.rows || []).map((row, idx) => ({
          ...row,
          _key: `${row.ProjectNo || ''}-${row.Mc || ''}-${idx}`,
          _search: [row.ProjectNo, row.ProjectName, row.Mc, row.Pc, row.Pm2, row.ProductGroup4]
            .map((v) => String(v || '').toLowerCase())
            .join(' ')
        }))
      } catch {
        this.columns = []
        this.rows = []
      } finally {
        this.loading = false
      }
    }
  }
}
</script>

<style scoped>
.pl-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
  flex: 1;
  min-height: 0;
}

.pl-hint {
  margin: 0;
  font-size: 14px;
  color: #8a9bab;
}

.pl-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.pl-search { width: min(360px, 40vw); }
.pl-meta { font-size: 14px; color: #8a9bab; margin-left: auto; }

.pl-grid-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: #fff;
  border: 1px solid #dbe5ef;
  border-radius: 12px;
}

.pl-grid {
  border-collapse: separate;
  border-spacing: 0;
  width: max-content;
  min-width: 100%;
  font-size: 14px;
}

.pl-grid th,
.pl-grid td {
  border-bottom: 1px solid #edf2f7;
  border-right: 1px solid #f1f5f9;
  padding: 0 10px;
  height: 38px;
  white-space: nowrap;
  background: #fff;
}

.pl-grid thead th {
  position: sticky;
  top: 0;
  z-index: 2;
  background: #f3f7fb;
  font-weight: 600;
  color: #35566f;
}

.th-ProjectNo, .td-ProjectNo { width: 88px; min-width: 88px; }
.th-ProjectName, .td-ProjectName { width: 200px; min-width: 200px; max-width: 320px; }

.th-ProjectNo.sticky, .td-ProjectNo.sticky { position: sticky; left: 0; z-index: 1; }
.th-ProjectName.sticky, .td-ProjectName.sticky { position: sticky; left: 88px; z-index: 1; }
.pl-grid thead .sticky { z-index: 3; background: #f3f7fb; }

.pl-grid tbody tr:nth-child(even) td { background: #fafcfe; }
.pl-grid tbody tr:hover td { background: #f2f8ff; }

.cell-text { display: block; overflow: hidden; text-overflow: ellipsis; max-width: 280px; }
.empty { text-align: center; color: #8a9bab; height: 120px; }
</style>
