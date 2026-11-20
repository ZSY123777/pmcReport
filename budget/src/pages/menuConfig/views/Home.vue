<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="菜单配置"
    login-title="菜单配置登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="mc-root">
      <div v-if="!authenticated" class="mc-placeholder" />
      <template v-else>
        <header class="mc-topbar">
          <div class="mc-topbar-left">
            <span class="mc-dirty" :class="{ 'is-on': dirty }">
              {{ dirty ? '有未保存改动 · 仅本浏览器生效' : '与已保存配置一致' }}
            </span>
            <span v-if="dirty" class="mc-dirty-tip">关掉浏览器会丢弃这些改动，不会影响其他人</span>
          </div>
          <div class="mc-topbar-right">
            <el-button :disabled="!dirty" @click="discardDraft">放弃改动</el-button>
            <el-button @click="doReset">恢复默认</el-button>
            <el-button type="primary" :loading="saving" @click="doSave">保存生效</el-button>
          </div>
        </header>

        <div v-loading="loading" class="mc-layout">
          <p class="mc-tip">
            从左往右：一级菜单 → 二级菜单 → 菜单项；最后一列是备注（鼠标悬浮侧栏时显示的完整名称）。
            每一级都只在自己列表的最下面新增；鼠标移到行上才出现排序 / 移动 / 删除。
          </p>

          <table class="mc-table">
            <colgroup>
              <col class="mc-col-l1" />
              <col class="mc-col-l2" />
              <col class="mc-col-item" />
              <col class="mc-col-note" />
            </colgroup>
            <thead>
              <tr>
                <th>一级菜单</th>
                <th>二级菜单</th>
                <th>菜单项（侧栏显示名）</th>
                <th>备注（完整名称 / 悬浮提示）</th>
              </tr>
            </thead>

            <tbody v-for="block in groupBlocks" :key="block.group.id" class="mc-group">
              <tr v-for="row in block.rows" :key="row.key" class="mc-tr" :class="`is-${row.kind}`">
                <!-- 一级菜单：跨该分组全部行 -->
                <td
                  v-if="row.l1Span"
                  :rowspan="row.l1Span"
                  class="mc-td mc-td-l1"
                  :data-group-anchor="block.group.id"
                >
                  <div class="mc-l1">
                    <span class="mc-group-no">组 {{ row.gi + 1 }}</span>
                    <el-input
                      v-model="block.group.title"
                      size="small"
                      placeholder="一级菜单名称"
                      @input="onEdit"
                    />
                    <div class="mc-sub">
                      <span class="mc-muted">{{ groupItemCount(block.group) }} 项</span>
                    </div>
                    <div class="mc-hover">
                      <el-button link :icon="arrowUp" :disabled="row.gi === 0" title="上移" @click="moveGroup(row.gi, -1)" />
                      <el-button link :icon="arrowDown" :disabled="row.gi === groups.length - 1" title="下移" @click="moveGroup(row.gi, 1)" />
                      <el-button link type="danger" size="small" @click="deleteGroup(row.gi)">删除</el-button>
                    </div>
                  </div>
                </td>
                <!-- 二级列：合并 / 底部新增 / 空占位 / 不输出（被 rowspan 覆盖） -->
                <td v-if="row.l2Cell === 'span'" :rowspan="row.l2Span" class="mc-td mc-td-l2">
                  <div class="mc-l2">
                    <el-input
                      v-model="block.group.sections[row.si].title"
                      size="small"
                      placeholder="二级菜单名称"
                      :data-section-input="block.group.sections[row.si].id"
                      @input="onEdit"
                    />
                    <div class="mc-sub">
                      <span class="mc-muted">{{ (block.group.sections[row.si].items || []).length }} 项</span>
                    </div>
                    <div class="mc-hover">
                      <el-button link :icon="arrowUp" :disabled="row.si === 0" title="上移" @click="moveSection(row.gi, row.si, -1)" />
                      <el-button
                        link
                        :icon="arrowDown"
                        :disabled="row.si === block.group.sections.length - 1"
                        title="下移"
                        @click="moveSection(row.gi, row.si, 1)"
                      />
                      <el-button link type="danger" size="small" @click="deleteSection(row.gi, row.si)">删除</el-button>
                    </div>
                  </div>
                </td>
                <td v-else-if="row.l2Cell === 'add'" class="mc-td mc-td-l2 mc-td-add">
                  <span v-if="row.noSectionHint" class="mc-muted mc-inline-hint">无二级</span>
                  <el-button link type="primary" size="small" @click="addSection(row.gi)">＋ 二级菜单</el-button>
                </td>
                <td v-else-if="row.l2Cell === 'blank'" class="mc-td mc-td-l2 mc-td-blank" />

                <!-- 菜单项列 -->
                <td class="mc-td mc-td-item" :class="{ 'mc-td-add': row.kind !== 'item' }">
                  <div v-if="row.kind === 'item'" class="mc-item">
                    <el-input
                      v-model="row.item.desc"
                      size="small"
                      class="mc-input-label"
                      placeholder="侧栏显示名"
                      :title="row.item.id"
                      :data-item-input="row.item.id"
                      @input="onEdit"
                    />
                    <span v-if="isCustomMenuItem(row.item)" class="mc-tag">待开发</span>
                    <span class="mc-hover mc-item-actions">
                      <el-button link :icon="arrowUp" :disabled="row.ii === 0" title="上移" @click="moveItem(row.gi, row.si, row.ii, -1)" />
                      <el-button
                        link
                        :icon="arrowDown"
                        :disabled="row.ii === itemSiblings(row).length - 1"
                        title="下移"
                        @click="moveItem(row.gi, row.si, row.ii, 1)"
                      />
                      <el-button link size="small" @click="openMoveForItem(row.gi, row.si, row.ii)">移动</el-button>
                      <el-button
                        v-if="isCustomMenuItem(row.item)"
                        link
                        type="danger"
                        size="small"
                        @click="deleteCustomItem(row.gi, row.si, row.ii)"
                      >删除</el-button>
                    </span>
                  </div>
                  <el-button
                    v-else-if="row.kind === 'add-item'"
                    link
                    type="primary"
                    size="small"
                    @click="openAddPage(row.gi, row.si)"
                  >＋ 菜单项</el-button>
                </td>

                <!-- 备注列：只有菜单项行有内容 -->
                <td class="mc-td mc-td-note" :class="{ 'mc-td-add': row.kind !== 'item' }">
                  <el-input
                    v-if="row.kind === 'item'"
                    v-model="row.item.label"
                    size="small"
                    class="mc-input-note"
                    placeholder="完整名称（悬浮提示）"
                    @input="onEdit"
                  />
                </td>
              </tr>
            </tbody>
          </table>

          <div class="mc-add-group">
            <el-button class="mc-add-group-btn" @click="addGroup">＋ 新增一级菜单</el-button>
          </div>

          <div v-if="unassignedItems.length" class="mc-unassigned">
            <div class="mc-unassigned-head">未分组（{{ unassignedItems.length }} 项：目录里有、但没挂到任何一级菜单）</div>
            <div v-for="item in unassignedItems" :key="item.id" class="mc-unassigned-row">
              <span class="mc-plain">{{ item.desc || item.label }}</span>
              <span class="mc-id">{{ item.id }}</span>
              <el-button link type="primary" size="small" @click="openMoveForUnassigned(item)">移入分组</el-button>
            </div>
          </div>
        </div>
      </template>
    </div>

    <el-dialog v-model="moveVisible" title="移动菜单项" width="420px" :append-to-body="true">
      <p class="mc-dialog-src">移动：<b>{{ pendingMoveLabel }}</b></p>
      <el-form label-width="88px" size="small">
        <el-form-item label="目标分组">
          <el-select v-model="moveTargetGroupId" placeholder="选择一级菜单" style="width: 100%">
            <el-option v-for="g in groups" :key="g.id" :label="g.title" :value="g.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="moveTargetSections.length" label="目标二级菜单">
          <el-select v-model="moveTargetSectionId" placeholder="选择二级菜单" style="width: 100%">
            <el-option v-for="s in moveTargetSections" :key="s.id" :label="s.title" :value="s.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="moveVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="confirmMove">确定移动</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="addPageVisible" title="新增菜单项" width="460px" :append-to-body="true">
      <el-form label-width="108px" size="small" @submit.prevent>
        <el-form-item label="侧栏显示名" required>
          <el-input v-model="addPageForm.desc" placeholder="侧栏上看到的短名称" />
        </el-form-item>
        <el-form-item label="备注 / 完整名称" required>
          <el-input v-model="addPageForm.label" placeholder="悬浮提示里的完整说明" />
        </el-form-item>
      </el-form>
      <p class="mc-dialog-src">保存后从侧栏打开，会进入「功能待开发」页面。</p>
      <template #footer>
        <el-button size="small" @click="addPageVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="confirmAddPage">确定新增</el-button>
      </template>
    </el-dialog>
  </FileVaultAuthShell>
</template>

<script>
import { FileVaultAuthShell, isManager as readIsManager } from '@fileVaultAuth'
import { ArrowUp, ArrowDown } from '@element-plus/icons-vue'
import { buildEditableGroups, serializeMenuConfig, CATALOG_ITEMS, isCustomMenuItem } from '@/shared/menuConfig'
import { fetchMenuConfig, saveMenuConfig } from '@/shared/menuConfigApi'
import { readMenuDraft, clearMenuDraft, broadcastMenuDraft, broadcastMenuApplied } from '@/shared/menuConfigDraft'

/** 编辑模型 → 可比较快照（判断是否有未保存改动） */
function snapshot(groups) {
  return JSON.stringify(serializeMenuConfig(groups))
}

export default {
  name: 'MenuConfigHome',
  components: { FileVaultAuthShell, ArrowUp, ArrowDown },
  data() {
    return {
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      loading: false,
      saving: false,
      loaded: false,
      groups: buildEditableGroups(null),
      /** 已保存配置的快照：用来判断有没有未保存改动 */
      savedSnapshot: '',
      moveVisible: false,
      moveSrc: null,
      moveTargetGroupId: '',
      moveTargetSectionId: '',
      addPageVisible: false,
      addPageTarget: null,
      addPageForm: { label: '', desc: '' }
    }
  },
  computed: {
    arrowUp() { return ArrowUp },
    arrowDown() { return ArrowDown },
    dirty() {
      return this.loaded && snapshot(this.groups) !== this.savedSnapshot
    },
    /**
     * 表格行模型：一行一个菜单项，每级列表末尾单独一行给「＋」。
     * - l1Span：该组首行跨整组行数（其余行 l1Span=0，不输出一级单元格）
     * - l2Cell：'span' 输出合并二级单元格（l2Span 跨「菜单项行 + 自己底部的 ＋菜单项 行」）、
     *           'add' 输出该组二级列表最下面的 ＋二级菜单、'blank' 输出空占位、null 不输出（被合并覆盖）
     * 只有被 rowspan 覆盖的行才不输出单元格，其他行都补齐四列，列不会错位。
     */
    groupBlocks() {
      return this.groups.map((group, gi) => {
        const rows = []
        const hasSections = !!(group.sections && group.sections.length)

        if (hasSections) {
          group.sections.forEach((sec, si) => {
            const start = rows.length
            ;(sec.items || []).forEach((item, ii) => {
              rows.push({ kind: 'item', gi, si, ii, item, key: `${group.id}-${sec.id}-${item.id}`, l2Cell: null })
            })
            rows.push({ kind: 'add-item', gi, si, ii: -1, key: `${group.id}-${sec.id}-add-item`, l2Cell: null })
            const span = rows.length - start
            rows[start].l2Cell = 'span'
            rows[start].l2Span = span
          })
          // 该一级的二级列表最下面：唯一「＋二级菜单」
          rows.push({ kind: 'add-l2', gi, si: -1, ii: -1, key: `${group.id}-add-l2`, l2Cell: 'add' })
        } else {
          ;(group.items || []).forEach((item, ii) => {
            rows.push({ kind: 'item', gi, si: -1, ii, item, key: `${group.id}-${item.id}`, l2Cell: 'blank' })
          })
          // 无二级：底部一行同时给「＋菜单项」和「＋二级菜单」
          rows.push({
            kind: 'add-item', gi, si: -1, ii: -1,
            key: `${group.id}-add-item`, l2Cell: 'add', noSectionHint: true
          })
        }

        rows[0].l1Span = rows.length
        return { gi, group, rows }
      })
    },
    unassignedItems() {
      const assigned = new Set()
      this.groups.forEach((g) => {
        ;(g.items || []).forEach((i) => assigned.add(i.id))
        ;(g.sections || []).forEach((s) => (s.items || []).forEach((i) => assigned.add(i.id)))
      })
      return CATALOG_ITEMS.filter((i) => !assigned.has(i.id))
    },
    moveTargetGroup() {
      return this.groups.find((g) => g.id === this.moveTargetGroupId) || null
    },
    moveTargetSections() {
      return this.moveTargetGroup?.sections?.length ? this.moveTargetGroup.sections : []
    },
    pendingMoveLabel() {
      const s = this.moveSrc
      if (!s) return ''
      if (s.unassigned) return s.desc || s.label || s.id
      const g = this.groups[s.gi]
      if (!g) return s.id
      const item = s.si >= 0 ? g.sections?.[s.si]?.items?.[s.ii] : g.items?.[s.ii]
      return item ? (item.desc || item.label || item.id) : s.id
    }
  },
  watch: {
    authenticated(ok) {
      if (ok) this.syncAuthFromSession()
    },
    moveTargetGroupId() {
      this.moveTargetSectionId = ''
    }
  },
  mounted() {
    if (this.authenticated) this.syncAuthFromSession()
  },
  beforeUnmount() {
    // 离开页面前把排队中的输入落草稿，保证外层侧栏与最后一次输入一致
    if (this._draftTimer) {
      clearTimeout(this._draftTimer)
      this._draftTimer = null
      if (this.loaded) broadcastMenuDraft(serializeMenuConfig(this.groups))
    }
  },
  methods: {
    isCustomMenuItem,
    syncAuthFromSession() {
      if (readIsManager()) this.authIsManager = true
      if (this.authenticated && !this.loaded) this.load()
    },
    onAuthReady(payload) {
      this.authUsername = payload?.username || this.authUsername
      this.authIsManager = !!(payload?.isManager ?? readIsManager())
      if (this.authenticated && !this.loaded) this.load()
    },
    async load() {
      this.loading = true
      try {
        const config = await fetchMenuConfig()
        const draft = readMenuDraft()
        const saved = buildEditableGroups(config)
        this.savedSnapshot = snapshot(saved)
        // 本标签页有草稿就接着看草稿：外层侧栏此时也是草稿，两处必须一致
        this.groups = draft ? buildEditableGroups(draft) : saved
        this.loaded = true
      } catch (e) {
        this.groups = buildEditableGroups(null)
        this.savedSnapshot = snapshot(this.groups)
        this.$message.error(e.message || '加载菜单配置失败')
      } finally {
        this.loading = false
      }
    },
    /** 任何编辑：立刻让本浏览器的侧栏跟着变（不写库，不影响其他人） */
    onEdit() {
      if (!this.loaded) return
      clearTimeout(this._draftTimer)
      this._draftTimer = setTimeout(() => {
        this._draftTimer = null
        this.pushDraft()
      }, 150)
    },
    /** 把排队中的编辑立刻落草稿（保存前调用） */
    flushEdit() {
      if (this._draftTimer) {
        clearTimeout(this._draftTimer)
        this._draftTimer = null
      }
      this.pushDraft()
    },
    pushDraft() {
      if (!this.loaded) return
      // 改回原样了就撤掉草稿，避免留一份「等于已保存」的脏数据
      if (snapshot(this.groups) === this.savedSnapshot) {
        clearMenuDraft()
        broadcastMenuApplied()
        return
      }
      broadcastMenuDraft(serializeMenuConfig(this.groups))
    },
    /** 新增后滚到它并聚焦改名，避免「点了没反应」 */
    focusAnchor(selector) {
      this.$nextTick(() => {
        const box = this.$el.querySelector(selector)
        if (!box) return
        box.scrollIntoView({ block: 'center', behavior: 'smooth' })
        const input = box.querySelector('input')
        if (input) {
          input.focus()
          input.select()
        }
      })
    },
    itemSiblings(row) {
      const group = this.groups[row.gi]
      if (!group) return []
      return row.si >= 0 ? (group.sections?.[row.si]?.items || []) : (group.items || [])
    },
    moveGroup(gi, dir) {
      this.swap(this.groups, gi, dir)
      this.onEdit()
    },
    moveSection(gi, si, dir) {
      const sections = this.groups[gi]?.sections
      if (sections) this.swap(sections, si, dir)
      this.onEdit()
    },
    moveItem(gi, si, ii, dir) {
      const group = this.groups[gi]
      if (!group) return
      const items = si >= 0 && group.sections?.[si] ? group.sections[si].items : group.items
      if (items) this.swap(items, ii, dir)
      this.onEdit()
    },
    swap(arr, i, dir) {
      const j = dir === -1 ? i - 1 : i + 1
      if (j < 0 || j >= arr.length) return
      const t = arr[i]
      arr.splice(i, 1)
      arr.splice(j, 0, t)
    },
    openAddPage(gi, si) {
      this.addPageTarget = { gi, si }
      this.addPageForm = { label: '', desc: '' }
      this.addPageVisible = true
    },
    confirmAddPage() {
      const label = String(this.addPageForm.label || '').trim()
      const desc = String(this.addPageForm.desc || '').trim()
      if (!desc || !label) {
        this.$message.error('请同时填写侧栏显示名和备注')
        return
      }
      const target = this.addPageTarget
      const group = target ? this.groups[target.gi] : null
      if (!group) {
        this.$message.error('请选择要放入的分组')
        return
      }
      const id = `page_${Date.now()}`
      const item = { id, pageKey: id, label, desc, custom: true }
      if (target.si >= 0) {
        const sec = group.sections?.[target.si]
        if (!sec) {
          this.$message.error('二级菜单不存在')
          return
        }
        if (!sec.items) sec.items = []
        sec.items.push(item)
      } else {
        if (group.sections?.length) {
          this.$message.error('该分组已有二级菜单，请在二级菜单里新增')
          return
        }
        if (!group.items) group.items = []
        group.items.push(item)
      }
      this.addPageVisible = false
      this.onEdit()
      this.focusAnchor(`[data-item-input="${id}"]`)
      this.$message.success('已加到该列表最下面，打开后显示「功能待开发」')
    },
    deleteCustomItem(gi, si, ii) {
      const group = this.groups[gi]
      const items = si >= 0 ? group?.sections?.[si]?.items : group?.items
      const item = items?.[ii]
      if (!item || !this.isCustomMenuItem(item)) return
      const name = item.desc || item.label || item.id
      this.$confirm(`确认删除自定义页面「${name}」？`, '删除页面', { type: 'warning' })
        .then(() => {
          items.splice(ii, 1)
          this.onEdit()
          this.$message.success('已删除')
        })
        .catch(() => {})
    },
    customItemsMissingText() {
      const missing = []
      const walk = (items) => {
        for (const item of items || []) {
          if (!this.isCustomMenuItem(item)) continue
          const name = String(item.desc || item.label || item.id || '').trim() || '未命名页面'
          if (!String(item.label || '').trim() || !String(item.desc || '').trim()) {
            missing.push(name)
          }
        }
      }
      this.groups.forEach((g) => {
        walk(g.items)
        ;(g.sections || []).forEach((s) => walk(s.items))
      })
      return missing
    },
    addGroup() {
      const id = `custom_${Date.now()}`
      this.groups.push({ id, title: '新一级菜单', items: [], sections: [] })
      this.onEdit()
      this.focusAnchor(`[data-group-anchor="${id}"]`)
      this.$message.success('已加到一级菜单最下面，直接改名字即可')
    },
    addSection(gi) {
      const g = this.groups[gi]
      if (!g) return
      if (!g.sections) g.sections = []
      const sec = { id: `sec_custom_${Date.now()}`, title: '新二级菜单', items: [] }
      if (g.sections.length === 0 && (g.items || []).length) {
        sec.items = g.items || []
        g.items = []
      }
      g.sections.push(sec)
      this.onEdit()
      this.focusAnchor(`[data-section-input="${sec.id}"]`)
      this.$message.success('已加到该一级菜单的二级列表最下面')
    },
    deleteSection(gi, si) {
      const g = this.groups[gi]
      const sec = g?.sections?.[si]
      if (!sec) return
      const count = (sec.items || []).length
      const note = count
        ? `其中有 ${count} 个菜单项。目录菜单会回到「未分组」，自定义页面会一并删除。`
        : '该二级菜单为空。'
      this.$confirm(`确认删除二级菜单「${sec.title}」？${note}`, '删除二级菜单', { type: 'warning' })
        .then(() => {
          g.sections.splice(si, 1)
          this.onEdit()
          this.$message.success('已删除（其中菜单项已移入「未分组」）')
        })
        .catch(() => {})
    },
    groupItemCount(g) {
      const flat = (g.items || []).length
      const sections = (g.sections || []).reduce((n, s) => n + (s.items || []).length, 0)
      return flat + sections
    },
    deleteGroup(gi) {
      const g = this.groups[gi]
      if (!g) return
      const count = this.groupItemCount(g)
      const note = count
        ? `其中有 ${count} 个菜单项。目录菜单会回到「未分组」（并恢复默认名称），自定义页面会一并删除。`
        : '该分组为空。'
      this.$confirm(`确认删除一级菜单「${g.title}」？${note}`, '删除一级菜单', { type: 'warning' })
        .then(() => {
          this.groups.splice(gi, 1)
          this.onEdit()
          this.$message.success('已删除（其中菜单项已移入「未分组」）')
        })
        .catch(() => {})
    },
    openMoveForItem(gi, si, ii) {
      const group = this.groups[gi]
      const item = si >= 0 ? group?.sections?.[si]?.items?.[ii] : group?.items?.[ii]
      if (!item) return
      this.moveSrc = { gi, si, ii, id: item.id }
      this.moveTargetGroupId = ''
      this.moveTargetSectionId = ''
      this.moveVisible = true
    },
    openMoveForUnassigned(item) {
      this.moveSrc = { unassigned: true, id: item.id, label: item.label, desc: item.desc }
      this.moveTargetGroupId = ''
      this.moveTargetSectionId = ''
      this.moveVisible = true
    },
    confirmMove() {
      const src = this.moveSrc
      if (!src) return
      const targetGroup = this.groups.find((g) => g.id === this.moveTargetGroupId)
      if (!targetGroup) {
        this.$message.error('请选择目标分组')
        return
      }
      let removed
      if (src.unassigned) {
        removed = { id: src.id, label: src.label || '', desc: src.desc || '' }
      } else if (src.si >= 0) {
        const arr = this.groups[src.gi]?.sections?.[src.si]?.items
        if (!arr || !arr[src.ii]) {
          this.$message.error('源菜单项不存在')
          return
        }
        removed = arr.splice(src.ii, 1)[0]
      } else {
        const arr = this.groups[src.gi]?.items
        if (!arr || !arr[src.ii]) {
          this.$message.error('源菜单项不存在')
          return
        }
        removed = arr.splice(src.ii, 1)[0]
      }
      if (!removed) return
      if (targetGroup.sections?.length) {
        const sec = targetGroup.sections.find((s) => s.id === this.moveTargetSectionId) || targetGroup.sections[0]
        if (!sec) {
          this.$message.error('目标二级菜单不存在')
          return
        }
        if (!sec.items) sec.items = []
        sec.items.push(removed)
      } else {
        if (!targetGroup.items) targetGroup.items = []
        targetGroup.items.push(removed)
      }
      this.moveVisible = false
      this.moveSrc = null
      this.moveTargetGroupId = ''
      this.moveTargetSectionId = ''
      this.onEdit()
      this.$message.success('已移动到目标列表最下面')
    },
    async doSave() {
      const missing = this.customItemsMissingText()
      if (missing.length) {
        this.$message.error(`自定义页面需同时保留侧栏显示名和备注：${missing.join('、')}`)
        return
      }
      this.saving = true
      try {
        this.flushEdit()
        const payload = serializeMenuConfig(this.groups)
        await saveMenuConfig(payload)
        clearMenuDraft()
        this.savedSnapshot = snapshot(this.groups)
        broadcastMenuApplied()
        this.$message.success('已保存生效，其他人刷新后可见')
      } catch (e) {
        this.$message.error(e.message || '保存失败')
      } finally {
        this.saving = false
      }
    },
    /** 放弃本浏览器未保存改动，回到已保存配置 */
    async discardDraft() {
      try {
        await this.$confirm('放弃本浏览器所有未保存改动（只影响你自己）？', '放弃改动', { type: 'warning' })
      } catch {
        return
      }
      clearMenuDraft()
      broadcastMenuApplied()
      await this.reloadSaved()
      this.$message.success('已回到已保存配置')
    },
    async reloadSaved() {
      this.loading = true
      try {
        const config = await fetchMenuConfig()
        this.groups = buildEditableGroups(config)
        this.savedSnapshot = snapshot(this.groups)
      } catch (e) {
        this.$message.error(e.message || '加载已保存配置失败')
      } finally {
        this.loading = false
      }
    },
    async doReset() {
      try {
        await this.$confirm('恢复默认菜单结构（丢弃所有分组增删、重命名与排序）？', '恢复默认', { type: 'warning' })
      } catch {
        return
      }
      this.groups = buildEditableGroups(null)
      this.onEdit()
      await this.doSave()
    }
  }
}
</script>

<style scoped>
.mc-root { display: flex; flex-direction: column; height: 100%; min-height: 0; background: #f5f7f9; }
.mc-placeholder { flex: 1; }

.mc-topbar {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  padding: 8px 14px; border-bottom: 1px solid #e6eef1; background: #fff;
}
.mc-topbar-left { display: flex; align-items: center; gap: 8px; min-width: 0; }
.mc-topbar-right { display: flex; gap: 8px; flex-shrink: 0; }
.mc-dirty {
  flex-shrink: 0; font-size: 12px; color: #5f7280;
  background: #eef2f5; border-radius: 10px; padding: 2px 10px;
}
.mc-dirty.is-on { color: #8a6a2f; background: #fff6e5; }
.mc-dirty-tip { font-size: 12px; color: #a9b7bf; }

.mc-layout { flex: 1; min-height: 0; overflow: auto; padding: 10px 14px 20px; }
.mc-tip { margin: 0 0 10px; font-size: 12px; color: #8b9ba6; line-height: 1.6; }

/* ── 四列：一级 → 二级 → 菜单项 → 备注 ── */
.mc-table {
  width: 100%; border-collapse: separate; border-spacing: 0;
  table-layout: fixed; background: #fff;
  border: 1px solid #b9ced7; border-radius: 10px;
}
.mc-col-l1 { width: 224px; }
.mc-col-l2 { width: 234px; }
.mc-col-item { width: auto; }
.mc-col-note { width: 320px; }

.mc-table thead th {
  position: sticky; top: 0; z-index: 3;
  background: #eaf2f5; color: #3d5566; font-size: 12px; font-weight: 700;
  text-align: left; padding: 9px 12px;
  border-bottom: 2px solid #b9ced7;
  border-left: 1px solid #cfdee4;
}
.mc-table thead th:first-child { border-left: none; }

/* 分组：每个一级菜单一整块，块与块之间画一条粗实线 */
.mc-group + .mc-group > tr:first-child > .mc-td { border-top: 3px solid #7fa2b0; }

.mc-td {
  vertical-align: top; padding: 8px 12px;
  border-top: 1px solid #dae7ec;
  border-left: 1px solid #dae7ec;
}
.mc-td:first-child { border-left: none; }
/* 一级列：左侧色条 + 灰底，标出「这一竖块是一组」 */
.mc-td-l1 { background: #f4f9fb; box-shadow: inset 4px 0 0 #8fb2bf; }
.mc-td-l2 { background: #f8fcfd; }
.mc-td-blank { background: transparent; }

/* 奇偶分组交替底色：相邻两组一眼能分开 */
.mc-group:nth-of-type(even) > tr > .mc-td-l1 { background: #e9f3f6; box-shadow: inset 4px 0 0 #5f8fa0; }
.mc-group:nth-of-type(even) > tr > .mc-td-l2 { background: #eef7fa; }
.mc-group:nth-of-type(even) > tr > .mc-td-item,
.mc-group:nth-of-type(even) > tr > .mc-td-note,
.mc-group:nth-of-type(even) > tr > .mc-td-blank { background: #f9fdfd; }

/* 一级 / 二级单元格 */
.mc-l1 { padding-left: 10px; }
.mc-l2 { padding-left: 8px; border-left: 2px solid #cfe2e8; }
.mc-l1, .mc-l2 { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.mc-l1 :deep(.el-input__inner) { font-weight: 700; color: #1d3b49; }
.mc-l2 :deep(.el-input__inner) { font-weight: 600; color: #2b4b5a; }
.mc-group-no {
  align-self: flex-start; font-size: 11px; font-weight: 700; color: #fff;
  background: #6d97a6; border-radius: 3px; padding: 0 6px; line-height: 16px;
}
.mc-group:nth-of-type(even) .mc-group-no { background: #3f6d7e; }
.mc-sub { display: flex; align-items: center; min-height: 18px; font-size: 12px; }

/* 列表底部的「＋」行：贴底、不抢眼，但保留分隔线 */
.mc-td-add {
  padding-top: 2px; padding-bottom: 8px;
}
.mc-td-add .el-button { margin-left: 0; height: 22px; padding: 0; color: #6f9aa4; }
.mc-td-add .el-button:hover { color: #0f7f8d; }
.mc-inline-hint { margin-right: 8px; }

/* 悬浮操作：默认隐藏，鼠标移到行上才出来 */
.mc-hover {
  display: inline-flex; align-items: center; gap: 2px;
  opacity: 0; transition: opacity 0.12s ease;
}
.mc-hover .el-button { margin-left: 0; padding: 0 3px; height: 20px; }
.mc-tr:hover .mc-hover { opacity: 1; }

/* 菜单项行 */
.mc-item { display: flex; align-items: center; gap: 8px; min-width: 0; min-height: 24px; }
.mc-item-actions { flex-shrink: 0; }
.mc-input-label { flex: 1 1 auto; min-width: 120px; max-width: 460px; }
.mc-input-note { width: 100%; }
.mc-tag {
  flex-shrink: 0; font-size: 11px; color: #8a6a2f;
  background: #fff6e5; border-radius: 4px; padding: 1px 6px;
}
.mc-muted { font-size: 12px; color: #a9b7bf; }

/* 底部新增一级 */
.mc-add-group { margin-top: 12px; }
.mc-add-group-btn {
  width: 100%; height: 40px; border-style: dashed;
  color: #0f7f8d; border-color: #b9d7dc; background: #fbfefe;
}
.mc-add-group-btn:hover { color: #0b6875; border-color: #8fc4cc; background: #f2fafb; }

/* 未分组 */
.mc-unassigned {
  margin-top: 12px; background: #fafbfc; border: 1px dashed #dbe7ec; border-radius: 10px;
  padding: 8px 12px 10px;
}
.mc-unassigned-head { font-size: 12px; font-weight: 600; color: #5b7080; margin-bottom: 6px; }
.mc-unassigned-row { display: flex; align-items: center; gap: 8px; padding: 3px 0; }
.mc-plain {
  flex: 1; min-width: 0; font-size: 13px; color: #1f2d38;
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.mc-id {
  flex-shrink: 0; font-size: 11px; color: #b6c2c9;
  font-family: ui-monospace, Consolas, monospace;
}
.mc-dialog-src { margin: 0 0 12px; font-size: 13px; color: #5f7280; }
</style>
