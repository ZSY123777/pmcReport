<template>
  <FileVaultAuthShell
    class="pr-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="权限报表"
    login-title="权限报表登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="perm-report-page">
      <div v-if="!authenticated" class="perm-report-page__placeholder" />
      <div v-else class="perm-report-page__panel">
        <div class="perm-report-page__toolbar">
          <el-input
            v-model="keyword"
            clearable
            size="small"
            placeholder="搜索角色组、角色或人员"
            class="perm-report-page__search"
          />
          <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
          <el-button v-if="viewMode === 'table'" size="small" @click="openExcel">Excel</el-button>
          <el-button v-else size="small" @click="backToTable">返回表格</el-button>
          <span class="perm-report-page__meta">{{ filteredRows.length }} 行 · {{ leafCount }} 个菜单</span>
          <span class="perm-report-page__hint">✓ 表示该角色拥有该菜单。未单独分配的人按「全员默认」显示。</span>
        </div>
        <div v-if="viewMode === 'table'" v-loading="loading" class="perm-report-page__table-wrap">
          <el-table
            :data="filteredRows"
            border
            size="small"
            height="100%"
            row-key="key"
            class="perm-report-page__table"
            empty-text="暂无角色"
            :span-method="tableSpanMethod"
          >
            <el-table-column prop="groupName" label="角色组" fixed min-width="108" align="center" class-name="pr-merge">
              <template #default="{ row }">
                <span class="perm-report-page__merge">{{ row.groupName }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="roleName" label="角色" fixed min-width="108" align="center" class-name="pr-merge">
              <template #default="{ row }">
                <span class="perm-report-page__merge">{{ row.roleName }}</span>
              </template>
            </el-table-column>
            <el-table-column label="人员" fixed min-width="120" align="center" show-overflow-tooltip>
              <template #default="{ row }">
                <span v-if="row.username">{{ row.username }}</span>
                <span v-else class="perm-report-page__empty">—</span>
                <el-tag v-if="row.isManager" size="small" type="warning" class="perm-report-page__tag">超管</el-tag>
                <el-tag v-else-if="row.implicit" size="small" type="info" class="perm-report-page__tag">默认</el-tag>
              </template>
            </el-table-column>
            <el-table-column
              v-for="group in menuTree"
              :key="group.id"
              :label="group.title"
              align="center"
              label-class-name="pr-l1"
            >
              <el-table-column
                v-for="section in group.sections"
                :key="group.id + '-' + section.id"
                :label="section.title"
                align="center"
                label-class-name="pr-l2"
              >
                <el-table-column
                  v-for="item in section.items"
                  :key="item.colId"
                  :label="item.title"
                  min-width="76"
                  align="center"
                  label-class-name="pr-l3"
                >
                  <template #default="{ row }">
                    <span v-if="cellOn(row, item.pageKey)" class="perm-report-page__yes">✓</span>
                  </template>
                </el-table-column>
              </el-table-column>
            </el-table-column>
          </el-table>
        </div>
        <div v-else v-loading="loading || sheetLoading" class="perm-report-page__sheet">
          <div id="permLuckysheet" class="perm-report-page__luckysheet" />
        </div>
      </div>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchAdminUsers, FileVaultAuthShell, formatApiError } from '@fileVaultAuth'
import {
  listPortalPages,
  listPortalRoleGroups,
  listPortalRoles,
  listPortalUserRoles
} from '@userManage'
import { buildMenuColumnTree } from '@/shared/menuConfig'
import { loadMenuConfigForView } from '@/shared/menuConfigDraft'

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const loading = ref(false)
const sheetLoading = ref(false)
const viewMode = ref('table')
const keyword = ref('')
const menuTree = ref([])
const rows = ref([])
let renderSeq = 0

const LUCKY_CSS = [
  'https://cdn.jsdelivr.net/npm/luckysheet@2.1.13/dist/plugins/css/pluginsCss.css',
  'https://cdn.jsdelivr.net/npm/luckysheet@2.1.13/dist/plugins/plugins.css',
  'https://cdn.jsdelivr.net/npm/luckysheet@2.1.13/dist/css/luckysheet.css',
  'https://cdn.jsdelivr.net/npm/luckysheet@2.1.13/dist/assets/iconfont/iconfont.css'
]
const LUCKY_JS = [
  'https://cdn.jsdelivr.net/npm/luckysheet@2.1.13/dist/plugins/js/plugin.js',
  'https://cdn.jsdelivr.net/npm/luckysheet@2.1.13/dist/luckysheet.umd.js'
]
let luckyReady = null

const leafCount = computed(() =>
  menuTree.value.reduce(
    (sum, group) => sum + group.sections.reduce((inner, section) => inner + section.items.length, 0),
    0
  )
)

const filteredRows = computed(() => {
  const kw = String(keyword.value || '').trim().toLowerCase()
  if (!kw) return rows.value
  return rows.value.filter((row) =>
    [row.groupName, row.roleName, row.username].some((text) => String(text || '').toLowerCase().includes(kw))
  )
})

function buildSpanMap(list, same) {
  const map = new Array(list.length).fill(1)
  let index = 0
  while (index < list.length) {
    let end = index + 1
    while (end < list.length && same(list[index], list[end])) end += 1
    map[index] = end - index
    for (let cursor = index + 1; cursor < end; cursor += 1) map[cursor] = 0
    index = end
  }
  return map
}

const mergeSpans = computed(() => {
  const list = filteredRows.value
  const sameGroup = (a, b) => a.groupName === b.groupName && a.sortGroupId === b.sortGroupId
  return {
    group: buildSpanMap(list, sameGroup),
    role: buildSpanMap(list, (a, b) => sameGroup(a, b) && a.roleName === b.roleName && a.sortRole === b.sortRole)
  }
})

function tableSpanMethod({ column, rowIndex }) {
  const size = column.property === 'groupName'
    ? mergeSpans.value.group[rowIndex]
    : column.property === 'roleName'
      ? mergeSpans.value.role[rowIndex]
      : 1
  if (!size) return { rowspan: 0, colspan: 0 }
  return { rowspan: size, colspan: 1 }
}

function cellOn(row, pageKey) {
  if (!row || !pageKey) return false
  if (row.allPages) return true
  return (row.pageKeys || []).includes(pageKey)
}

function roleBase(role, groupById) {
  const group = role?.groupId ? groupById.get(Number(role.groupId)) : null
  return {
    groupName: group?.groupName || '未分组',
    roleName: role?.roleName || '—',
    pageKeys: Array.isArray(role?.pageKeys) ? role.pageKeys : [],
    sortGroup: group ? Number(group.sortNo || 0) : 900000,
    sortGroupId: group ? Number(group.id) : 900000,
    sortRole: Number(role?.id) || 0
  }
}

function compareRows(a, b) {
  if (a.sortGroup !== b.sortGroup) return a.sortGroup - b.sortGroup
  if (a.sortGroupId !== b.sortGroupId) return a.sortGroupId - b.sortGroupId
  if (a.groupName !== b.groupName) return String(a.groupName).localeCompare(String(b.groupName), 'zh')
  if (a.sortRole !== b.sortRole) return a.sortRole - b.sortRole
  if (!a.username !== !b.username) return a.username ? -1 : 1
  return String(a.username || '').localeCompare(String(b.username || ''), 'zh')
}

function buildRows(groups, roles, bindings, users) {
  const groupById = new Map()
  for (const group of groups || []) groupById.set(Number(group.id), group)

  const namesByRole = new Map()
  const bound = new Set()
  for (const binding of bindings || []) {
    const username = String(binding?.username || '').trim()
    if (!username) continue
    for (const raw of binding.roleIds || []) {
      const roleId = Number(raw)
      if (!Number.isFinite(roleId)) continue
      if (!namesByRole.has(roleId)) namesByRole.set(roleId, [])
      namesByRole.get(roleId).push(username)
      bound.add(username)
    }
  }

  const userByName = new Map()
  for (const user of users || []) {
    const username = String(user?.username || '').trim()
    if (username) userByName.set(username, user)
  }

  const next = []
  for (const role of roles || []) {
    const names = [...new Set(namesByRole.get(Number(role.id)) || [])]
    const base = roleBase(role, groupById)
    if (!names.length) {
      next.push({
        ...base,
        key: `role-${role.id}`,
        username: '',
        implicit: false,
        isManager: false,
        allPages: false
      })
      continue
    }
    for (const username of names) {
      const user = userByName.get(username)
      next.push({
        ...base,
        key: `role-${role.id}-${username}`,
        username,
        implicit: false,
        isManager: !!user?.isManager,
        allPages: false
      })
    }
  }

  const defaultRole = (roles || []).find((role) => role.roleKey === 'default')
    || (roles || []).find((role) => role.isSystem && role.roleName === '全员默认')
  const unbound = [...userByName.values()].filter((user) => !bound.has(String(user.username || '').trim()))
  for (const user of unbound) {
    const username = String(user.username)
    if (user.isManager) {
      next.push({
        key: `mgr-${username}`,
        groupName: '未分组',
        roleName: '—',
        username,
        pageKeys: [],
        implicit: false,
        isManager: true,
        allPages: true,
        sortGroup: 1000000,
        sortGroupId: 1000000,
        sortRole: 1000000
      })
      continue
    }
    if (!defaultRole) continue
    next.push({
      ...roleBase(defaultRole, groupById),
      key: `def-${username}`,
      username,
      implicit: true,
      isManager: false,
      allPages: false
    })
  }

  if (defaultRole && unbound.some((user) => !user.isManager)) {
    const emptyAt = next.findIndex((row) => row.key === `role-${defaultRole.id}` && !row.username)
    if (emptyAt >= 0) next.splice(emptyAt, 1)
  }

  next.sort(compareRows)
  return next
}

function personText(row) {
  if (!row?.username) return '—'
  if (row.isManager) return `${row.username} 超管`
  if (row.implicit) return `${row.username} 默认`
  return row.username
}

function leafColumns(tree) {
  const leaves = []
  for (const group of tree || []) {
    for (const section of group.sections || []) {
      for (const item of section.items || []) leaves.push(item)
    }
  }
  return leaves
}

function contiguousSpans(list, same) {
  const spans = []
  let index = 0
  while (index < list.length) {
    let end = index + 1
    while (end < list.length && same(list[index], list[end])) end += 1
    spans.push([index, end - index])
    index = end
  }
  return spans
}

function sheetCell(row, col, text, extra = {}) {
  const value = text == null ? '' : String(text)
  const view = {
    v: value,
    m: value,
    ct: { fa: 'General', t: 'g' },
    ht: extra.ht ?? 0,
    vt: extra.vt ?? 0,
    tb: extra.tb ?? 2,
    fs: extra.fs ?? 10
  }
  if (extra.bg) view.bg = extra.bg
  if (extra.fc) view.fc = extra.fc
  if (extra.bl) view.bl = 1
  if (extra.mc) view.mc = extra.mc
  return { r: row, c: col, v: view }
}

function addMerge(cells, merge, row, col, rowSpan, colSpan, text, style) {
  merge[`${row}_${col}`] = { r: row, c: col, rs: rowSpan, cs: colSpan }
  cells.push(sheetCell(row, col, text, { ...style, mc: { r: row, c: col, rs: rowSpan, cs: colSpan } }))
  for (let r = row; r < row + rowSpan; r += 1) {
    for (let c = col; c < col + colSpan; c += 1) {
      if (r === row && c === col) continue
      cells.push({ r, c, v: { mc: { r: row, c: col } } })
    }
  }
}

function buildSheetData(tree, list) {
  const leaves = leafColumns(tree)
  const cells = []
  const merge = {}
  const columnlen = { 0: 120, 1: 120, 2: 130 }
  const head = { bl: true, fs: 11, bg: '#d9cbb6' }
  addMerge(cells, merge, 0, 0, 3, 1, '角色组', head)
  addMerge(cells, merge, 0, 1, 3, 1, '角色', head)
  addMerge(cells, merge, 0, 2, 3, 1, '人员', head)

  let col = 3
  for (const group of tree || []) {
    const span = (group.sections || []).reduce((sum, section) => sum + (section.items || []).length, 0)
    if (!span) continue
    addMerge(cells, merge, 0, col, 1, span, group.title, { bl: true, fs: 11, bg: '#e4d9c8' })
    let sectionCol = col
    for (const section of group.sections || []) {
      const count = (section.items || []).length
      if (!count) continue
      addMerge(cells, merge, 1, sectionCol, 1, count, section.title, { bl: true, fs: 10, bg: '#efe6d8' })
      section.items.forEach((item, index) => {
        const leafCol = sectionCol + index
        cells.push(sheetCell(2, leafCol, item.title, { bl: true, fs: 9, bg: '#f7f1e6' }))
        columnlen[leafCol] = 72
      })
      sectionCol += count
    }
    col += span
  }

  const body = list || []
  contiguousSpans(body, (a, b) => a.groupName === b.groupName).forEach(([start, span]) => {
    const row = 3 + start
    if (span > 1) addMerge(cells, merge, row, 0, span, 1, body[start].groupName, { ht: 0, vt: 0, fs: 11 })
    else cells.push(sheetCell(row, 0, body[start].groupName, { ht: 0, vt: 0, fs: 11 }))
  })
  contiguousSpans(body, (a, b) => a.groupName === b.groupName && a.roleName === b.roleName).forEach(([start, span]) => {
    const row = 3 + start
    if (span > 1) addMerge(cells, merge, row, 1, span, 1, body[start].roleName, { ht: 0, vt: 0, fs: 11 })
    else cells.push(sheetCell(row, 1, body[start].roleName, { ht: 0, vt: 0, fs: 11 }))
  })

  body.forEach((row, index) => {
    const sheetRow = 3 + index
    cells.push(sheetCell(sheetRow, 2, personText(row), { ht: 1, fs: 11 }))
    leaves.forEach((item, leafIndex) => {
      if (!cellOn(row, item.pageKey)) return
      cells.push(sheetCell(sheetRow, 3 + leafIndex, '✓', { fc: '#217346', fs: 12, bl: true }))
    })
  })

  return {
    name: '权限报表',
    index: 0,
    status: 1,
    order: 0,
    row: Math.max(body.length + 3, 30),
    column: Math.max(leaves.length + 3, 16),
    defaultRowHeight: 22,
    defaultColWidth: 72,
    celldata: cells,
    config: {
      merge,
      columnlen,
      rowlen: { 0: 26, 1: 26, 2: 58 }
    },
    frozen: {
      type: 'rangeBoth',
      range: { row_focus: 2, column_focus: 2 }
    }
  }
}

function ensureCss(href) {
  if (document.querySelector(`link[data-perm-lucky="${href}"]`)) return
  const link = document.createElement('link')
  link.rel = 'stylesheet'
  link.href = href
  link.dataset.permLucky = href
  document.head.appendChild(link)
}

function ensureScript(src) {
  return new Promise((resolve, reject) => {
    const existing = document.querySelector(`script[data-perm-lucky="${src}"]`)
    if (existing) {
      if (existing.dataset.ready === '1') resolve()
      else existing.addEventListener('load', () => resolve(), { once: true })
      return
    }
    const script = document.createElement('script')
    script.src = src
    script.async = false
    script.dataset.permLucky = src
    script.onload = () => {
      script.dataset.ready = '1'
      resolve()
    }
    script.onerror = () => reject(new Error('Luckysheet 脚本加载失败'))
    document.body.appendChild(script)
  })
}

function luckysheetApi() {
  const api = window.luckysheet
  return api && typeof api.create === 'function' ? api : null
}

function loadLuckysheet() {
  if (luckysheetApi()) return Promise.resolve()
  if (!luckyReady) {
    luckyReady = (async () => {
      LUCKY_CSS.forEach(ensureCss)
      for (const src of LUCKY_JS) await ensureScript(src)
      if (!luckysheetApi()) throw new Error('Luckysheet 未就绪')
    })().catch((error) => {
      luckyReady = null
      throw error
    })
  }
  return luckyReady
}

function destroySheet() {
  try {
    luckysheetApi()?.destroy?.()
  } catch {
    /* 重复销毁时忽略 */
  }
  const host = document.getElementById('permLuckysheet')
  if (host) host.innerHTML = ''
}

async function renderSheet() {
  const seq = ++renderSeq
  if (!authenticated.value) return
  sheetLoading.value = true
  try {
    await loadLuckysheet()
    if (seq !== renderSeq) return
    await nextTick()
    const host = document.getElementById('permLuckysheet')
    if (!host) return
    destroySheet()
    luckysheetApi().create({
      container: 'permLuckysheet',
      lang: 'zh',
      title: '权限报表',
      data: [buildSheetData(menuTree.value, filteredRows.value)],
      userInfo: false,
      showtoolbar: false,
      showinfobar: false,
      showsheetbar: false,
      showstatisticBar: true,
      sheetFormulaBar: false,
      allowEdit: false,
      enableAddRow: false,
      enableAddCol: false,
      allowCopy: true,
      showConfigWindowResize: true
    })
  } catch (e) {
    if (seq === renderSeq) ElMessage.error(formatApiError(e, '表格加载失败'))
  } finally {
    if (seq === renderSeq) sheetLoading.value = false
  }
}

async function reload() {
  loading.value = true
  try {
    const [pageList, roleList, groupList, bindings, users, menuConfig] = await Promise.all([
      listPortalPages(),
      listPortalRoles(),
      listPortalRoleGroups(),
      listPortalUserRoles(),
      fetchAdminUsers(),
      loadMenuConfigForView().catch(() => null)
    ])
    const userList = Array.isArray(users) ? users : users?.list || []
    menuTree.value = buildMenuColumnTree(menuConfig, Array.isArray(pageList) ? pageList : [])
    rows.value = buildRows(
      Array.isArray(groupList) ? groupList : [],
      Array.isArray(roleList) ? roleList : [],
      Array.isArray(bindings) ? bindings : [],
      userList
    )
    if (viewMode.value === 'excel') await renderSheet()
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载失败'))
  } finally {
    loading.value = false
  }
}

function openExcel() {
  viewMode.value = 'excel'
  renderSheet()
}

function backToTable() {
  viewMode.value = 'table'
  renderSeq += 1
  destroySheet()
}

watch(keyword, () => {
  if (viewMode.value === 'excel' && authenticated.value && !loading.value) renderSheet()
})

async function onAuthReady() {
  await reload()
}

onBeforeUnmount(destroySheet)
</script>

<style scoped>
.perm-report-page {
  --pr-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --pr-paper: #f5f0e6;
  --pr-surface: #fffdf8;
  --pr-text: #2c2820;
  --pr-muted: #9a9286;
  --pr-primary: #b8956a;
  --pr-head: #f3ebe0;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: var(--pr-font);
  color: var(--pr-text);
  background: var(--pr-paper);
  padding: 10px 12px 12px;
  box-sizing: border-box;
}
.perm-report-page__placeholder { flex: 1; }
.perm-report-page__panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--pr-surface);
  border: 1px solid #e6ddd0;
  padding: 10px 12px;
  overflow: hidden;
}
.perm-report-page__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.perm-report-page__search { width: 220px; }
.perm-report-page__meta,
.perm-report-page__hint {
  font-size: 12px;
  color: var(--pr-muted);
}
.perm-report-page__table-wrap {
  flex: 1;
  min-height: 0;
  border: 1px solid #000;
  background: var(--pr-surface);
  overflow: hidden;
}
.perm-report-page__table {
  --el-table-header-bg-color: var(--pr-head);
  --el-table-border-color: #000;
  --el-table-row-hover-bg-color: rgba(184, 149, 106, 0.08);
  --el-table-bg-color: var(--pr-surface);
  width: 100%;
}
.perm-report-page__table :deep(th.el-table__cell) {
  color: var(--pr-text);
  font-weight: 700;
  font-size: 11px;
}
.perm-report-page__table :deep(th.el-table__cell .cell) {
  white-space: normal;
  line-height: 1.25;
  word-break: break-word;
  padding: 4px 4px;
}
.perm-report-page__table :deep(th.pr-l1) {
  background: #e4d9c8 !important;
  font-size: 12px;
}
.perm-report-page__table :deep(th.pr-l2) {
  background: #efe6d8 !important;
}
.perm-report-page__table :deep(td.el-table__cell) {
  padding: 3px 0;
}
.perm-report-page__table :deep(td.pr-merge) {
  vertical-align: middle;
  text-align: center;
}
.perm-report-page__merge {
  display: inline-block;
  line-height: 1.3;
}
.perm-report-page__yes {
  color: #8a6238;
  font-weight: 750;
  font-size: 13px;
}
.perm-report-page__empty { color: var(--pr-muted); }
.perm-report-page__tag {
  margin-left: 4px;
  vertical-align: middle;
}
.perm-report-page__sheet {
  position: relative;
  flex: 1;
  min-height: 0;
  border: 1px solid #d0d7de;
  background: #fff;
  overflow: hidden;
}
.perm-report-page__luckysheet {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}
</style>

<style>
.pr-paper-theme.fv-auth-shell-page,
.pr-paper-theme .fv-auth-shell,
.pr-paper-theme .fv-auth-shell-body {
  background: #f5f0e6 !important;
}
.pr-paper-theme .page-header {
  background: #fffdf8;
  border-bottom: 1px solid #e6ddd0;
  min-height: 0;
  padding: 4px 12px;
}
.pr-paper-theme .page-header .title {
  color: #2c2820;
  border-left: 3px solid #b8956a !important;
  font-size: 14px;
  font-weight: 650;
  padding-left: 8px;
}
</style>
