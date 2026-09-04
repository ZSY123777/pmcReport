<template>
  <div class="pl-page">
    <div class="pl-shell">
      <header class="pl-header">
        <div>
          <h1>项目价值分析 · 项目清单维护</h1>
          <p>除项目号外，其余字段均可维护。支持按项目逐条保存，亦可一键提交：将当前 MC 下全部项目标记为已更新，并同步最后更新人、UploadTime。一键导出按当前筛选结果输出，未筛选时导出全部。已更新、最后更新为系统维护字段，不包含在 Excel 原表中。</p>
        </div>
        <div class="toolbar">
          <el-tag effect="plain" size="small">{{ mcScope }}</el-tag>
          <el-input v-model="keyword" clearable size="small" placeholder="搜索项目号 / 名称 / MC" class="search" />
          <el-button type="primary" size="small" :loading="loading" @click="load">刷新</el-button>
          <el-button type="warning" size="small" :loading="markingAll" :disabled="!rows.length" @click="markAll">
            一键提交
          </el-button>
          <el-button size="small" :disabled="!visibleRows.length" @click="exportVisible">
            一键导出{{ keywordQ ? `（${visibleRows.length}）` : '' }}
          </el-button>
        </div>
      </header>
      <p v-if="error" class="pl-error">{{ error }}</p>
      <p class="pl-meta">
        {{ visibleRows.length }} / {{ rows.length }} 条 · 点格子编辑
        <span v-if="dupCount" class="pl-dup"> · {{ dupCount }} 个项目号在清单里出现多次</span>
      </p>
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
              <th class="th-act sticky-right">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in visibleRows"
              :key="row._key"
              :class="{ 'is-updated': isUpdated(row), 'is-dirty': row._dirty, 'is-dup': row._dup }"
            >
              <td
                v-for="col in displayColumns"
                :key="col.field"
                :class="['td-' + col.field, { sticky: isStickyCol(col.field), editable: col.editable }]"
                @click="col.editable && beginEdit(row, col)"
              >
                <span v-if="col.field === 'UpdatedFlag'" class="flag">{{ isUpdated(row) ? 'Y' : '' }}</span>
                <input
                  v-else-if="isEditing(row, col)"
                  ref="editInput"
                  class="cell-input"
                  :value="row[col.field] == null ? '' : row[col.field]"
                  @input="onEditInput(row, $event)"
                  @blur="endEdit"
                  @keydown.enter.prevent="endEdit"
                  @click.stop
                />
                <span v-else class="cell-text">{{ row[col.field] == null ? '' : row[col.field] }}</span>
              </td>
              <td class="td-act sticky-right">
                <button
                  type="button"
                  class="save-btn"
                  :disabled="!row._dirty || row._saving"
                  @click="save(row)"
                >
                  {{ row._saving ? '…' : '保存' }}
                </button>
              </td>
            </tr>
            <tr v-if="!visibleRows.length && !loading">
              <td class="empty" :colspan="displayColumns.length + 1">暂无数据</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import * as XLSX from 'xlsx'
import { listProjectList, saveProjectList, markAllProjectList } from '../api/pva'
import { currentMc, loadMcScope } from '../../pvaShared/mc'

export default {
  name: 'PvaProjectListHome',
  data() {
    return {
      loading: false,
      markingAll: false,
      error: '',
      keyword: '',
      keywordQ: '',
      columns: [],
      rows: [],
      mcScope: '',
      editKey: '',
      _searchTimer: null
    }
  },
  computed: {
    displayColumns() {
      const order = ['UpdatedFlag', 'LastUpdateUser', 'ProjectNo']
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
    },
    dupCount() {
      const seen = new Set()
      this.rows.forEach((row) => {
        if (row._dup && row.ProjectNo) seen.add(String(row.ProjectNo))
      })
      return seen.size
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
    this.refreshMcScope()
    this.load()
  },
  beforeUnmount() {
    clearTimeout(this._searchTimer)
  },
  methods: {
    isStickyCol(field) {
      return field === 'UpdatedFlag' || field === 'LastUpdateUser' || field === 'ProjectNo'
    },
    nowText() {
      const d = new Date()
      const p = (n) => String(n).padStart(2, '0')
      return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
    },
    isUpdated(row) {
      return String(row.UpdatedFlag || '').toUpperCase() === 'Y'
    },
    isEditing(row, col) {
      return this.editKey === `${row._key}:${col.field}`
    },
    beginEdit(row, col) {
      this.editKey = `${row._key}:${col.field}`
      this.$nextTick(() => {
        const el = this.$refs.editInput
        const input = Array.isArray(el) ? el[0] : el
        if (input) {
          input.focus()
          input.select()
        }
      })
    },
    onEditInput(row, e) {
      const field = this.editKey.split(':').slice(1).join(':')
      if (!field) return
      row[field] = e.target.value
      row._dirty = true
    },
    endEdit() {
      this.editKey = ''
    },
    async refreshMcScope() {
      const scope = await loadMcScope()
      this.mcScope = scope.label
    },
    async load() {
      this.loading = true
      this.error = ''
      this.editKey = ''
      try {
        const res = await listProjectList()
        const data = res.data?.data || {}
        this.columns = data.columns || []
        const mapped = (data.rows || []).map((row, idx) => {
          const no = String(row.ProjectNo || '').trim()
          return {
            ...row,
            _key: `${idx}-${no}`,
            _dirty: false,
            _saving: false,
            _search: [row.ProjectNo, row.ProjectName, row.ProjectNameMerged, row.Mc, row.Pm, row.Pdm]
              .map((v) => String(v || '').toLowerCase())
              .join(' ')
          }
        }).sort((a, b) => {
          const mc = String(a.Mc || '').localeCompare(String(b.Mc || ''), 'zh')
          if (mc !== 0) return mc
          return String(a.ProjectNo || '').localeCompare(String(b.ProjectNo || ''), 'zh')
        })
        const noCount = {}
        mapped.forEach((row) => {
          const no = String(row.ProjectNo || '').trim()
          if (no) noCount[no] = (noCount[no] || 0) + 1
        })
        mapped.forEach((row) => {
          const no = String(row.ProjectNo || '').trim()
          row._dup = !!(no && noCount[no] > 1)
        })
        this.rows = mapped
        if (!currentMc()) {
          this.error = '未登录，请先登录后再维护项目清单'
        }
      } catch (e) {
        this.error = e.response?.data?.message || e.message || '读取项目清单失败'
        this.columns = []
        this.rows = []
      } finally {
        this.loading = false
      }
    },
    async save(row) {
      const projectNo = String(row.ProjectNo || '').trim()
      if (!projectNo) {
        ElMessage.warning('项目号为空，不能保存')
        return
      }
      const fields = {}
      this.columns.forEach((col) => {
        if (!col.editable) return
        fields[col.field] = row[col.field]
      })
      row._saving = true
      try {
        await saveProjectList(projectNo, fields)
        row.LastUpdateUser = currentMc()
        row.UpdatedFlag = 'Y'
        row.UploadTime = nowText()
        row._dirty = false
        ElMessage.success(`已更新 ${projectNo}`)
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '保存失败')
      } finally {
        row._saving = false
      }
    },
    async markAll() {
      const mc = currentMc()
      if (!mc) {
        ElMessage.warning('未登录，无法一键提交')
        return
      }
      const mine = this.rows.filter((row) => String(row.Mc || '').trim().toLowerCase() === mc.toLowerCase())
      const count = mine.length || this.rows.length
      try {
        await ElMessageBox.confirm(
          `把当前 MC「${mc}」下全部项目标为已更新 = Y？共 ${count} 条。未点行内保存的格子改动不会写入。`,
          '一键提交',
          { type: 'warning', confirmButtonText: '全部提交', cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      this.markingAll = true
      try {
        const res = await markAllProjectList()
        const n = res.data?.data?.updated ?? 0
        const who = currentMc()
        this.rows.forEach((row) => {
          if (String(row.Mc || '').trim().toLowerCase() === mc.toLowerCase()) {
            row.UpdatedFlag = 'Y'
            row.LastUpdateUser = who
            row.UploadTime = nowText()
          }
        })
        ElMessage.success(`已把 ${n} 条标为已更新`)
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '一键提交失败')
      } finally {
        this.markingAll = false
      }
    },
    exportVisible() {
      const cols = this.displayColumns
      const list = this.visibleRows
      if (!cols.length || !list.length) {
        ElMessage.warning('没有可导出的行')
        return
      }
      const header = cols.map((col) => col.label)
      const body = list.map((row) => cols.map((col) => {
        if (col.field === 'UpdatedFlag') return this.isUpdated(row) ? 'Y' : ''
        const v = row[col.field]
        return v == null ? '' : v
      }))
      const ws = XLSX.utils.aoa_to_sheet([header, ...body])
      const wb = XLSX.utils.book_new()
      XLSX.utils.book_append_sheet(wb, ws, '项目清单')
      const tag = this.keywordQ ? `筛选${list.length}条` : `全部${list.length}条`
      XLSX.writeFile(wb, `项目清单_${tag}.xlsx`)
      ElMessage.success(`已导出 ${list.length} 条`)
    }
  }
}
</script>

<style scoped>
.pl-page {
  min-height: 100vh;
  background: #f4f7fb;
  color: #1e3a4c;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.pl-shell { padding: 16px 18px 12px; display: flex; flex-direction: column; height: 100vh; box-sizing: border-box; }
.pl-header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: flex-start;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.pl-header h1 { margin: 0 0 6px; font-size: 22px; }
.pl-header p { margin: 0; color: #5b7384; font-size: 13px; max-width: 760px; }
.toolbar { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.search { width: 240px; }
.pl-error { color: #c43d48; margin: 0 0 6px; font-size: 13px; }
.pl-meta { margin: 0 0 6px; color: #7a8d9b; font-size: 12px; flex-shrink: 0; }
.pl-dup { color: #c47a12; }
.pl-grid-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: #fff;
  border: 1px solid #d7e1ea;
  border-radius: 6px;
}
.pl-grid {
  border-collapse: separate;
  border-spacing: 0;
  width: max-content;
  min-width: 100%;
  font-size: 12px;
}
.pl-grid th,
.pl-grid td {
  border-bottom: 1px solid #e8eef3;
  border-right: 1px solid #eef3f7;
  padding: 0 8px;
  height: 34px;
  white-space: nowrap;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  background: #fff;
}
.pl-grid thead th {
  position: sticky;
  top: 0;
  z-index: 3;
  background: #f3f7fb;
  font-weight: 600;
  color: #3d5566;
  text-align: left;
}
.th-UpdatedFlag, .td-UpdatedFlag { width: 64px; min-width: 64px; max-width: 64px; text-align: center; }
.th-LastUpdateUser, .td-LastUpdateUser { width: 88px; min-width: 88px; max-width: 88px; }
.th-ProjectNo, .td-ProjectNo { width: 110px; min-width: 110px; }
.th-UpdatedFlag, .td-UpdatedFlag.sticky,
.th-LastUpdateUser, .td-LastUpdateUser.sticky,
.th-ProjectNo, .td-ProjectNo.sticky { position: sticky; z-index: 2; }
.th-UpdatedFlag { left: 0; z-index: 5; }
.td-UpdatedFlag.sticky { left: 0; }
.th-LastUpdateUser { left: 64px; z-index: 5; }
.td-LastUpdateUser.sticky { left: 64px; }
.th-ProjectNo { left: 152px; z-index: 5; }
.td-ProjectNo.sticky { left: 152px; }
.th-act, .td-act { width: 64px; min-width: 64px; max-width: 64px; }
.sticky-right { position: sticky; right: 0; z-index: 2; }
.pl-grid thead .sticky-right { z-index: 5; background: #f3f7fb; }
.is-updated td { background: #eefbf3; }
.is-dirty td { background: #fff8e8; }
.is-dup td { background: #fff4e5; }
.is-dup td.td-ProjectNo { color: #b86b00; font-weight: 600; }
.td-UpdatedFlag .flag { color: #1a8f4a; font-weight: 700; }
.editable { cursor: text; }
.editable:hover { outline: 1px solid #9ec3df; outline-offset: -1px; }
.cell-text { display: block; overflow: hidden; text-overflow: ellipsis; }
.cell-input {
  width: 100%;
  height: 26px;
  border: 1px solid #3d8fd1;
  border-radius: 3px;
  padding: 0 4px;
  font: inherit;
  box-sizing: border-box;
}
.save-btn {
  border: 0;
  background: none;
  color: #1d6fa8;
  cursor: pointer;
  padding: 0;
  font-size: 12px;
}
.save-btn:disabled { color: #b7c3cc; cursor: default; }
.empty { text-align: center; color: #8a9bab; }
</style>
