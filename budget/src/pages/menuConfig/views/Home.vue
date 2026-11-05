<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="菜单配置"
    login-title="菜单配置登录"
    :show-header="!embedInParent"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="mc-root">
      <div v-if="!authenticated" class="mc-placeholder" />
      <template v-else>
        <header class="mc-topbar">
          <h2 class="mc-title">菜单配置</h2>
          <div class="mc-topbar-right">
            <el-button :loading="saving" :disabled="!authIsManager" @click="addGroup">新增一级菜单</el-button>
            <el-button :loading="saving" :disabled="!authIsManager" @click="doReset">恢复默认</el-button>
            <el-button type="primary" :loading="saving" :disabled="!authIsManager" @click="doSave">保存生效</el-button>
          </div>
        </header>

        <div v-if="!authIsManager" class="mc-forbidden">仅超级管理员可操作</div>

        <div v-else v-loading="loading" class="mc-layout">
          <section v-for="(group, gi) in groups" :key="group.id" class="mc-group">
            <div class="mc-group-head">
              <div class="mc-actions">
                <el-button link :icon="arrowUp" :disabled="gi === 0" title="上移" @click="moveGroup(gi, -1)" />
                <el-button link :icon="arrowDown" :disabled="gi === groups.length - 1" title="下移" @click="moveGroup(gi, 1)" />
              </div>
              <span class="mc-kind">分组</span>
              <el-input v-model="group.title" size="small" class="mc-input-title" placeholder="分组名称" />
              <span class="mc-count">{{ groupItemCount(group) }} 项</span>
              <el-button
                v-if="!(group.sections && group.sections.length)"
                link
                type="primary"
                size="small"
                @click="openAddPage(gi, -1)"
              >新增页面</el-button>
              <el-button link type="primary" size="small" class="mc-add-sec" @click="addSection(gi)">新增子分组</el-button>
              <el-button link type="danger" size="small" class="mc-del" @click="deleteGroup(gi)">删除</el-button>
            </div>

            <template v-if="group.sections && group.sections.length">
              <div v-for="(sec, si) in group.sections" :key="sec.id" class="mc-section">
                <div class="mc-section-head">
                  <div class="mc-actions">
                    <el-button link :icon="arrowUp" :disabled="si === 0" title="上移" @click="moveSection(gi, si, -1)" />
                    <el-button link :icon="arrowDown" :disabled="si === group.sections.length - 1" title="下移" @click="moveSection(gi, si, 1)" />
                  </div>
                  <span class="mc-kind sub">子分组</span>
                  <el-input v-model="sec.title" size="small" class="mc-input-title" placeholder="子分组名称" />
                  <el-button link type="primary" size="small" @click="openAddPage(gi, si)">新增页面</el-button>
                  <el-button link type="danger" size="small" class="mc-del" @click="deleteSection(gi, si)">删除</el-button>
                </div>
                <div v-for="(item, ii) in sec.items" :key="item.id" class="mc-item">
                  <div class="mc-actions">
                    <el-button link :icon="arrowUp" :disabled="ii === 0" title="上移" @click="moveItem(gi, si, ii, -1)" />
                    <el-button link :icon="arrowDown" :disabled="ii === sec.items.length - 1" title="下移" @click="moveItem(gi, si, ii, 1)" />
                  </div>
                  <span class="mc-kind">菜单</span>
                  <el-input v-model="item.label" size="small" class="mc-input-label" placeholder="完整名称（悬浮提示）" />
                  <el-input v-model="item.desc" size="small" class="mc-input-desc" placeholder="侧栏显示名" />
                  <span v-if="isCustomMenuItem(item)" class="mc-pending">功能待开发</span>
                  <span class="mc-id">{{ item.id }}</span>
                  <el-button link type="primary" size="small" @click="openMoveForItem(gi, si, ii)">移动</el-button>
                  <el-button v-if="isCustomMenuItem(item)" link type="danger" size="small" @click="deleteCustomItem(gi, si, ii)">删除</el-button>
                </div>
              </div>
            </template>
            <template v-else>
              <div v-for="(item, ii) in group.items" :key="item.id" class="mc-item">
                <div class="mc-actions">
                  <el-button link :icon="arrowUp" :disabled="ii === 0" title="上移" @click="moveItem(gi, -1, ii, -1)" />
                  <el-button link :icon="arrowDown" :disabled="ii === group.items.length - 1" title="下移" @click="moveItem(gi, -1, ii, 1)" />
                </div>
                <span class="mc-kind">菜单</span>
                <el-input v-model="item.label" size="small" class="mc-input-label" placeholder="完整名称（悬浮提示）" />
                <el-input v-model="item.desc" size="small" class="mc-input-desc" placeholder="侧栏显示名" />
                <span v-if="isCustomMenuItem(item)" class="mc-pending">功能待开发</span>
                <span class="mc-id">{{ item.id }}</span>
                <el-button link type="primary" size="small" @click="openMoveForItem(gi, -1, ii)">移动</el-button>
                <el-button v-if="isCustomMenuItem(item)" link type="danger" size="small" @click="deleteCustomItem(gi, -1, ii)">删除</el-button>
              </div>
            </template>
          </section>

          <section v-if="unassignedItems.length" class="mc-group mc-unassigned">
            <div class="mc-group-head">
              <span class="mc-kind">未分组</span>
            </div>
            <div v-for="item in unassignedItems" :key="item.id" class="mc-item">
              <span class="mc-kind">菜单</span>
              <span class="mc-plain">{{ item.desc || item.label }}</span>
              <span class="mc-id">{{ item.id }}</span>
              <el-button link type="primary" size="small" @click="openMoveForUnassigned(item)">移入分组</el-button>
            </div>
          </section>
        </div>
      </template>
    </div>

    <el-dialog
      v-model="moveVisible"
      title="移动菜单项"
      width="420px"
      :append-to-body="true"
    >
      <p class="mc-dialog-src">移动：<b>{{ pendingMoveLabel }}</b></p>
      <el-form label-width="88px" size="small">
        <el-form-item label="目标分组">
          <el-select v-model="moveTargetGroupId" placeholder="选择一级菜单" style="width: 100%">
            <el-option
              v-for="g in groups"
              :key="g.id"
              :label="g.title"
              :value="g.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="moveTargetSections.length" label="目标子分组">
          <el-select v-model="moveTargetSectionId" placeholder="选择子分组" style="width: 100%">
            <el-option
              v-for="s in moveTargetSections"
              :key="s.id"
              :label="s.title"
              :value="s.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="moveVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="confirmMove">确定移动</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="addPageVisible"
      title="新增页面"
      width="460px"
      :append-to-body="true"
    >
      <el-form label-width="108px" size="small" @submit.prevent>
        <el-form-item label="侧栏显示名" required>
          <el-input v-model="addPageForm.desc" placeholder="侧栏上看到的短名称" />
        </el-form-item>
        <el-form-item label="完整名称" required>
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
import { FileVaultAuthShell, isManager as readIsManager, isEmbedInParentFrame } from '@fileVaultAuth'
import { ArrowUp, ArrowDown } from '@element-plus/icons-vue'
import { buildEditableGroups, serializeMenuConfig, CATALOG_ITEMS, isCustomMenuItem } from '@/shared/menuConfig'
import { fetchMenuConfig, saveMenuConfig } from '@/shared/menuConfigApi'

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
      embedInParent: isEmbedInParentFrame(),
      groups: buildEditableGroups(null),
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
    authIsManager(ok) {
      if (ok && this.authenticated && !this.loaded) this.load()
    },
    moveTargetGroupId() {
      this.moveTargetSectionId = ''
    }
  },
  mounted() {
    if (this.authenticated) this.syncAuthFromSession()
  },
  methods: {
    syncAuthFromSession() {
      if (readIsManager()) this.authIsManager = true
      if (this.authIsManager && !this.loaded) this.load()
    },
    onAuthReady(payload) {
      this.authUsername = payload?.username || this.authUsername
      this.authIsManager = !!(payload?.isManager ?? readIsManager())
      if (this.authIsManager && !this.loaded) this.load()
    },
    async load() {
      this.loading = true
      try {
        const config = await fetchMenuConfig()
        this.groups = buildEditableGroups(config)
        this.loaded = true
      } catch (e) {
        this.groups = buildEditableGroups(null)
        this.$message.error(e.message || '加载菜单配置失败')
      } finally {
        this.loading = false
      }
    },
    moveGroup(gi, dir) {
      this.swap(this.groups, gi, dir)
    },
    moveSection(gi, si, dir) {
      const sections = this.groups[gi]?.sections
      if (sections) this.swap(sections, si, dir)
    },
    moveItem(gi, si, ii, dir) {
      const group = this.groups[gi]
      if (!group) return
      const items = si >= 0 && group.sections?.[si] ? group.sections[si].items : group.items
      if (items) this.swap(items, ii, dir)
    },
    swap(arr, i, dir) {
      const j = dir === -1 ? i - 1 : i + 1
      if (j < 0 || j >= arr.length) return
      const t = arr[i]
      arr.splice(i, 1)
      arr.splice(j, 0, t)
    },
    isCustomMenuItem,
    openAddPage(gi, si) {
      this.addPageTarget = { gi, si }
      this.addPageForm = { label: '', desc: '' }
      this.addPageVisible = true
    },
    confirmAddPage() {
      const label = String(this.addPageForm.label || '').trim()
      const desc = String(this.addPageForm.desc || '').trim()
      if (!desc || !label) {
        this.$message.error('请同时填写侧栏显示名和完整名称')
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
          this.$message.error('子分组不存在')
          return
        }
        if (!sec.items) sec.items = []
        sec.items.push(item)
      } else {
        if (group.sections?.length) {
          this.$message.error('该分组已有子分组，请在子分组里新增页面')
          return
        }
        if (!group.items) group.items = []
        group.items.push(item)
      }
      this.addPageVisible = false
      this.$message.success('已新增页面，打开后显示「功能待开发」')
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
      this.groups.push({ id: `custom_${Date.now()}`, title: '新分组', items: [], sections: [] })
      this.$message.success('已新增一级菜单，请重命名后再把菜单项移动进去')
    },
    addSection(gi) {
      const g = this.groups[gi]
      if (!g) return
      if (!g.sections) g.sections = []
      const sec = { id: `sec_custom_${Date.now()}`, title: '新子分组', items: [] }
      if (g.sections.length === 0 && (g.items || []).length) {
        sec.items = g.items || []
        g.items = []
      }
      g.sections.push(sec)
      this.$message.success('已新增子分组（二级菜单）')
    },
    deleteSection(gi, si) {
      const g = this.groups[gi]
      const sec = g?.sections?.[si]
      if (!sec) return
      const count = (sec.items || []).length
      const note = count
        ? `其中有 ${count} 个菜单项。目录菜单会回到「未分组」，自定义页面会一并删除。`
        : '该子分组为空。'
      this.$confirm(`确认删除子分组「${sec.title}」？${note}`, '删除子分组', { type: 'warning' })
        .then(() => {
          g.sections.splice(si, 1)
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
          this.$message.error('目标子分组不存在')
          return
        }
        sec.items.push(removed)
      } else {
        targetGroup.items.push(removed)
      }
      this.moveVisible = false
      this.moveSrc = null
      this.moveTargetGroupId = ''
      this.moveTargetSectionId = ''
      this.$message.success('已移动')
    },
    async doSave() {
      const missing = this.customItemsMissingText()
      if (missing.length) {
        this.$message.error(`自定义页面需同时保留侧栏显示名和完整名称：${missing.join('、')}`)
        return
      }
      this.saving = true
      try {
        await saveMenuConfig(serializeMenuConfig(this.groups))
        this.$message.success('已保存并生效')
      } catch (e) {
        this.$message.error(e.message || '保存失败')
      } finally {
        this.saving = false
      }
    },
    async doReset() {
      try {
        await this.$confirm('恢复默认菜单结构（丢弃所有分组增删、重命名与排序）？', '恢复默认', { type: 'warning' })
      } catch {
        return
      }
      this.groups = buildEditableGroups(null)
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
.mc-title { font-size: 15px; font-weight: 600; margin: 0; }
.mc-topbar-right { display: flex; gap: 8px; flex-shrink: 0; }
.mc-forbidden { padding: 32px; text-align: center; color: #c45656; }
.mc-layout { flex: 1; min-height: 0; overflow: auto; padding: 10px 14px 16px; }
.mc-group {
  background: #fff; border: 1px solid #e6eef1; border-radius: 8px;
  padding: 8px 10px 10px; margin-bottom: 10px;
}
.mc-group-head, .mc-section-head {
  display: flex; align-items: center; gap: 6px; padding: 2px 0 6px;
}
.mc-section-head { padding-top: 6px; border-top: 1px dashed #e6eef1; margin-left: 20px; }
.mc-item {
  display: flex; align-items: center; gap: 6px;
  margin-left: 20px; padding: 3px 0;
}
.mc-actions { display: flex; flex-shrink: 0; }
.mc-actions .el-button { margin-left: 0; padding: 4px; }
.mc-kind {
  flex-shrink: 0; font-size: 11px; color: #0f7f8d;
  background: #e6f3f4; border-radius: 4px; padding: 1px 5px; width: 44px; text-align: center;
}
.mc-kind.sub { color: #6a5acd; background: #ede9fb; }
.mc-input-title { width: 150px; }
.mc-input-label { width: 220px; }
.mc-input-desc { width: 130px; }
.mc-pending {
  flex-shrink: 0; font-size: 11px; color: #8a6a2f;
  background: #fff6e5; border-radius: 4px; padding: 1px 6px;
}
.mc-count { flex-shrink: 0; font-size: 12px; color: #8b9ba6; }
.mc-id {
  flex-shrink: 0; font-size: 11px; color: #a9b7bf;
  font-family: ui-monospace, Consolas, monospace; max-width: 150px;
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.mc-add-sec { flex-shrink: 0; margin-left: auto; }
.mc-del { flex-shrink: 0; margin-left: auto; }
.mc-unassigned { border-style: dashed; background: #fafbfc; }
.mc-plain {
  flex: 1; min-width: 0; font-size: 13px; color: #1f2d38;
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.mc-dialog-src { margin: 0 0 12px; font-size: 13px; color: #5f7280; }
</style>