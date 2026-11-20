<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="组织架构图"
    login-title="组织架构图登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="oc-root">
      <div v-if="!authenticated" class="oc-placeholder" />
      <template v-else>
        <header class="oc-topbar">
          <div class="oc-topbar-left">
            <span class="oc-dirty" :class="{ 'is-on': dirty }">
              {{ dirty ? '有未保存改动 · 仅本浏览器预览' : '与飞书表格一致' }}
            </span>
            <span v-if="dirty" class="oc-dirty-tip">点「保存生效」才写回飞书，关掉浏览器会丢弃</span>
            <span v-else class="oc-dirty-tip">部门可「＋小组」、小组可「＋角色」；点人员卡片可编辑，角色列底部可「＋新增人员」</span>
          </div>
          <div class="oc-topbar-right">
            <el-button :disabled="!dirty" @click="discardDraft">放弃改动</el-button>
            <el-button :loading="loading" @click="load">刷新</el-button>
            <el-button type="primary" :loading="saving" :disabled="!dirty || !writable" @click="saveAll">
              保存生效
            </el-button>
          </div>
        </header>

        <!-- 首次加载：只说加载中，不要先闪「未配置」 -->
        <div v-if="!loaded" class="oc-blocked">
          <el-alert type="info" :closable="false" show-icon title="组织架构图加载中…" />
        </div>

        <!-- 加载完确认未配置，才给排查指引 -->
        <div v-else-if="!ready" class="oc-blocked">
          <el-alert type="warning" :closable="false" show-icon :title="reason || '组织架构图未配置'">
            <p class="oc-blocked-tip">
              需要配置飞书多维表格：在 <code>部署脚本/scripts/local-app-secrets.env</code> 里填
              <code>ORG_CHART_APP_TOKEN</code>（飞书表格链接 /base/ 后面那段），并确认应用已开通
              <code>bitable:app</code>、已加入该 base 且有编辑权限。
            </p>
          </el-alert>
        </div>

        <div v-else class="oc-canvas">
            <!-- 不要把 v-loading 加在本元素：Element Plus 会给它套一层 wrapper，
                 那层在 iframe 里 display:none，导致整个画布高度为 0（白屏）。
                 加载状态单独用顶部细条提示。 -->
            <div v-if="loading" class="oc-loading-bar">加载中…</div>
            <!-- 根节点：固定为 PMC（不随飞书数据的部门名变化） -->
            <div class="oc-chart">
            <div class="oc-root-node">
              <span class="oc-root-title">{{ rootTitle }}</span>
              <span class="oc-root-count">{{ total }} 人</span>
            </div>
            <div class="oc-root-stem" />

            <!-- 部门（一级）：横线 + 竖线构成树形连接 -->
            <div class="oc-depts">
              <div v-for="dept in tree" :key="dept.dept" class="oc-dept">
                <div class="oc-dept-stem" />
                <div class="oc-dept-head" :class="deptTone(dept.dept)">
                  <span class="oc-dept-title">{{ dept.dept }}</span>
                  <span class="oc-dept-count">{{ dept.count }} 人</span>
                  <span class="oc-head-actions">
                    <el-button
                      link
                      size="small"
                      class="oc-add-btn"
                      title="在此部门新增小组"
                      @click="openCreate({ dept: dept.dept, group: '', role: '' })"
                    >＋ 小组</el-button>
                  </span>
                </div>

                <div class="oc-groups">
                  <div v-for="group in dept.groups" :key="group.group" class="oc-group">
                    <div class="oc-group-stem" />
                    <div class="oc-group-head">
                      <span class="oc-group-title">{{ group.group }}</span>
                      <span class="oc-group-count">{{ group.count }}</span>
                      <span class="oc-head-actions">
                        <el-button
                          link
                          size="small"
                          class="oc-add-btn"
                          title="在此小组新增角色列"
                          @click="openCreate({ dept: dept.dept, group: group.group, role: '' })"
                        >＋ 角色</el-button>
                      </span>
                    </div>

                    <!-- 角色列 -->
                    <div class="oc-roles">
                      <div v-for="role in group.roles" :key="role.role" class="oc-role">
                        <div class="oc-role-head">
                          <span class="oc-role-title">{{ role.role }}</span>
                          <span class="oc-role-count">-{{ role.count }}人</span>
                        </div>
                        <div class="oc-people">
                          <div
                            v-for="person in role.people"
                            :key="person.recordId"
                            class="oc-person"
                            :class="{ 'is-dl': person.dl, 'is-pending': person.pending }"
                            :title="person.remark || person.name"
                            @click="openEdit(dept.dept, group.group, role.role, person)"
                          >
                            <img
                              v-if="personAvatar(person)"
                              class="oc-avatar"
                              :src="personAvatar(person)"
                              :alt="person.name"
                              loading="lazy"
                            />
                            <span v-else class="oc-avatar oc-avatar-text">{{ initial(person.name) }}</span>
                            <span class="oc-name">{{ person.name }}</span>
                            <span v-if="person.pending" class="oc-badge">待入职</span>
                          </div>
                          <!-- 该角色列表底部常显新增入口 -->
                          <button
                            type="button"
                            class="oc-person-add"
                            @click="openCreate({ dept: dept.dept, group: group.group, role: role.role })"
                          >＋ 新增人员</button>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <!-- 图例：紧跟架构图最后一行（公共支撑 / 开发优化）之后，不脱离文档流 -->
            <div class="oc-legend">
              <div class="oc-legend-title">备注：</div>
              <div class="oc-legend-row"><span class="oc-swatch is-pending">红</span>待入职人员</div>
              <div class="oc-legend-row"><span class="oc-swatch is-dl">蓝</span>DL人员</div>
              <div class="oc-legend-tip">在飞书多维表格里增删行，这里刷新即同步</div>
            </div>
            </div>
        </div>
      </template>
    </div>

    <!-- 新增 / 编辑人员 -->
    <el-dialog v-model="formVisible" :title="formTitle" width="460px" :append-to-body="true">
      <el-form label-width="86px" size="small" @submit.prevent>
        <el-form-item label="部门" required>
          <el-select v-model="form.dept" filterable allow-create default-first-option style="width: 100%">
            <el-option v-for="d in deptNames" :key="d" :label="d" :value="d" />
          </el-select>
        </el-form-item>
        <el-form-item label="小组" required>
          <el-select v-model="form.group" filterable allow-create default-first-option style="width: 100%">
            <el-option v-for="g in groupNames" :key="g" :label="g" :value="g" />
          </el-select>
        </el-form-item>
        <el-form-item label="角色" required>
          <el-select v-model="form.role" filterable allow-create default-first-option style="width: 100%">
            <el-option v-for="r in roleNames" :key="r" :label="r" :value="r" />
          </el-select>
        </el-form-item>
        <el-form-item label="姓名" required>
          <!-- 通讯录选人：与多维表格「人员」字段同体验，选中自动带出姓名与头像 -->
          <div class="oc-picker">
            <!-- 通讯录不可用时直接隐藏选人框：那只是个 open_id 选择器，
                 在里面打字不会写进姓名，失焦还会清空，容易误以为「姓名被清掉」 -->
            <el-select
              v-if="contactChecked && contactReady"
              v-model="form.openId"
              class="oc-picker-select"
              filterable
              remote
              clearable
              reserve-keyword
              :remote-method="searchContacts"
              :loading="contactLoading"
              placeholder="搜通讯录选人（可选，选中自动带出姓名）"
              @change="onPickContact"
            >
              <el-option
                v-for="c in contactOptions"
                :key="c.openId"
                :label="c.name || c.enName || c.email"
                :value="c.openId"
              >
                <span class="oc-opt">
                  <img v-if="c.avatarUrl" class="oc-opt-avatar" :src="c.avatarUrl" alt="" />
                  <span class="oc-opt-name">{{ c.name || c.enName }}</span>
                  <span v-if="c.email" class="oc-opt-mail">{{ c.email }}</span>
                </span>
              </el-option>
            </el-select>
            <el-input
              v-model="form.name"
              :class="contactChecked && contactReady ? 'oc-picker-name' : 'oc-picker-name is-full'"
              placeholder="姓名（必填）"
              maxlength="30"
            />
          </div>
          <p v-if="contactChecked && !contactReady" class="oc-contact-warn">
            {{ contactReason || '通讯录未开通，直接填姓名即可（不影响保存）' }}<br />
            头像会显示为姓名首字；想显示飞书头像再开通通讯录权限。
          </p>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" />
          <span class="oc-form-tip">同角色内越小越靠上</span>
        </el-form-item>
        <el-form-item label="状态">
          <el-checkbox v-model="form.dl">DL人员（蓝底）</el-checkbox>
          <el-checkbox v-model="form.pending">待入职（红字）</el-checkbox>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="可选" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="formMode === 'edit'" type="danger" plain @click="removePerson">删除</el-button>
        <el-button size="small" @click="formVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>
  </FileVaultAuthShell>
</template>

<script>
import { FileVaultAuthShell, isManager as readIsManager } from '@fileVaultAuth'
import {
  fetchOrgChart,
  createOrgPerson,
  updateOrgPerson,
  deleteOrgPerson,
  avatarSrc,
  searchOrgContacts,
  fetchContactStatus
} from '../api'

/** 页面上的待保存改动：直接按「新增 / 修改 / 删除」记账，保存时批量提交 */
function emptyForm() {
  return {
    dept: '',
    group: '',
    role: '',
    name: '',
    dl: false,
    pending: false,
    remark: '',
    sort: 0,
    /** 通讯录选中的 open_id：写入表格「人员」字段，头像随之而来 */
    openId: '',
    /** 通讯录返回的头像，用于预览时立即显示 */
    avatarUrl: ''
  }
}

export default {
  name: 'OrgChartHome',
  components: { FileVaultAuthShell },
  data() {
    return {
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      loading: false,
      saving: false,
      /** 是否已经完成一次加载：false 时只显示「加载中」，不要报「未配置」 */
      loaded: false,
      ready: false,
      writable: true,
      reason: '',
      rootTitle: '项目管理-运营组',
      total: 0,
      /** 服务器（飞书）数据 */
      serverTree: [],
      /** 本地预览树：改完先在这里生效，点保存才写回飞书 */
      localTree: [],
      /** 待提交改动 { create: [], update: [], remove: [] } */
      pending: { create: [], update: [], remove: [] },
      formVisible: false,
      formMode: 'create',
      form: emptyForm(),
      editingRecordId: '',
      /** 通讯录远端搜索结果 */
      contactOptions: [],
      contactLoading: false,
      /** 通讯录是否可用；不可用时弹窗顶部给出开通指引 */
      contactReady: true,
      contactReason: '',
      /** 是否已经问过后端通讯录状态（避免状态回来前先闪一下选人框） */
      contactChecked: false
    }
  },
  computed: {
    tree() {
      return this.localTree
    },
    dirty() {
      const p = this.pending
      return p.create.length > 0 || p.update.length > 0 || p.remove.length > 0
    },
    formTitle() {
      return this.formMode === 'edit' ? '编辑人员' : '新增人员'
    },
    deptNames() {
      const set = new Set(this.serverTree.map((d) => d.dept))
      this.localTree.forEach((d) => set.add(d.dept))
      return [...set].filter(Boolean)
    },
    groupNames() {
      const set = new Set()
      const dept = this.localTree.find((d) => d.dept === this.form.dept)
      ;(dept?.groups || []).forEach((g) => set.add(g.group))
      return [...set].filter(Boolean)
    },
    roleNames() {
      const set = new Set()
      const dept = this.localTree.find((d) => d.dept === this.form.dept)
      const group = (dept?.groups || []).find((g) => g.group === this.form.group)
      ;(group?.roles || []).forEach((r) => set.add(r.role))
      if (!set.size) ['PM', 'PC', 'MC', '物料员', '管理员', '开发员'].forEach((r) => set.add(r))
      return [...set].filter(Boolean)
    }
  },
  watch: {
    authenticated(ok) {
      if (ok) this.syncAuthFromSession()
    }
  },
  mounted() {
    if (this.authenticated) this.syncAuthFromSession()
  },
  methods: {
    syncAuthFromSession() {
      if (readIsManager()) this.authIsManager = true
      if (this.authenticated && !this.ready) this.load()
    },
    onAuthReady(payload) {
      this.authUsername = payload?.username || this.authUsername
      this.authIsManager = !!(payload?.isManager ?? readIsManager())
      if (this.authenticated && !this.ready) this.load()
    },
    async load() {
      this.loading = true
      try {
        const data = await fetchOrgChart()
        this.ready = !!data?.ready
        this.writable = data?.writable !== false
        this.reason = data?.reason || ''
        // 根标题由后端 org-chart.root-title（环境变量 ORG_CHART_ROOT_TITLE）下发
        this.rootTitle = data?.rootTitle || '项目管理-运营组'
        this.total = data?.total || 0
        this.serverTree = data?.tree || []
        this.localTree = JSON.parse(JSON.stringify(this.serverTree))
        this.resetPending()
      } catch (e) {
        this.ready = false
        // 401 是「没登录」，不要误导成「没配置多维表格」
        const status = e?.status || e?.response?.status
        const msg = String(e?.message || '')
        if (status === 401 || /请先登录|登录已失|未登录/.test(msg)) {
          this.reason = '登录已失效，请刷新页面重新登录'
        } else {
          this.reason = msg || '加载失败'
        }
        this.loading = false
        this.$message.error(this.reason)
      } finally {
        this.loaded = true
        this.loading = false
      }
    },
    resetPending() {
      this.pending = { create: [], update: [], remove: [] }
    },
    deptTone(dept) {
      // 与导图一致：PMC 暖色 / 物料间 绿 / 公共支撑 蓝
      const name = String(dept || '')
      if (name.includes('PMC')) return 'tone-pmc'
      if (name.includes('物料')) return 'tone-mat'
      if (name.includes('公共') || name.includes('支撑')) return 'tone-pub'
      return 'tone-default'
    },
    initial(name) {
      const s = String(name || '').trim()
      return s ? s.slice(0, 1) : '?'
    },
    personAvatar(person) {
      if (!person?.avatar) return ''
      return avatarSrc(person.avatar, person.recordId)
    },
    openCreate(prefill = {}) {
      if (!this.writable) {
        this.$message.warning('当前为只读模式，请在飞书表格里维护')
        return
      }
      this.formMode = 'create'
      this.editingRecordId = ''
      this.form = {
        ...emptyForm(),
        dept: prefill.dept || '',
        group: prefill.group || '',
        role: prefill.role || ''
      }
      this.formVisible = true
      this.checkContactReady()
    },
    openEdit(dept, group, role, person) {
      if (!this.writable) {
        this.$message.warning('当前为只读模式，请在飞书表格里维护')
        return
      }
      this.formMode = 'edit'
      this.editingRecordId = person.recordId
      this.form = {
        dept,
        group,
        role,
        name: person.name,
        dl: !!person.dl,
        pending: !!person.pending,
        remark: person.remark || '',
        sort: person.sort || 0,
        // 已有人保留原 openId（后端只在给了 openId 时才覆盖人员字段）
        openId: person.openId || ''
      }
      this.contactOptions = person.openId
        ? [{ openId: person.openId, name: person.name, avatarUrl: this.personAvatar(person) }]
        : []
      this.formVisible = true
      this.checkContactReady()
    },
    /** 通讯录远端搜索（像多维表格选人那样输入即搜） */
    async searchContacts(keyword) {
      const kw = String(keyword || '').trim()
      if (!kw) {
        this.contactOptions = []
        return
      }
      this.contactLoading = true
      try {
        this.contactOptions = await searchOrgContacts(kw, 20)
        if (!this.contactOptions.length && this.contactReady) {
          this.$message.info('通讯录里没匹配到人，可直接填姓名')
        }
      } catch (e) {
        this.contactOptions = []
        this.contactReady = false
        this.contactReason = e.message || '搜索通讯录失败'
      } finally {
        this.contactLoading = false
      }
    },
    /** 打开弹窗前先确认通讯录是否可用（不可用只提示，不影响手填） */
    async checkContactReady() {
      try {
        const st = await fetchContactStatus()
        this.contactReady = st.available
        this.contactReason = st.reason
      } catch (e) {
        this.contactReady = false
        this.contactReason = e.message || ''
      } finally {
        this.contactChecked = true
      }
    },
    /** 选中通讯录某人：自动带出姓名与头像 */
    onPickContact(openId) {
      if (!openId) return
      const hit = this.contactOptions.find((c) => c.openId === openId)
      if (hit) {
        if (!String(this.form.name || '').trim()) {
          this.form.name = hit.name || hit.enName || ''
        }
        this.form.avatarUrl = hit.avatarUrl || ''
      }
    },
    submitForm() {
      const f = this.form
      const missing = []
      if (!f.dept) missing.push('部门')
      if (!f.group) missing.push('小组')
      if (!f.role) missing.push('角色')
      if (!String(f.name || '').trim()) missing.push('姓名')
      if (missing.length) {
        this.$message.error(`请先填写：${missing.join('、')}`)
        return
      }
      const payload = {
        dept: f.dept.trim(),
        group: f.group.trim(),
        role: f.role.trim(),
        name: f.name.trim(),
        dl: !!f.dl,
        pending: !!f.pending,
        remark: String(f.remark || '').trim(),
        sort: Number(f.sort) || 0
      }
      // 通讯录选了人就把 open_id 一起写进「人员」字段（头像由飞书带出）
      if (String(f.openId || '').trim()) {
        payload.openId = String(f.openId).trim()
      }
      if (this.formMode === 'edit') {
        this.applyUpdate(this.editingRecordId, payload)
      } else {
        this.applyCreate(payload)
      }
      this.formVisible = false
    },
    applyCreate(payload) {
      const tempId = `tmp_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`
      // 通讯录选过人就先用其飞书头像，保存后由后端返回真实头像
      const avatar = payload.openId && this.form.avatarUrl ? { url: this.form.avatarUrl } : null
      this.insertIntoTree({ ...payload, recordId: tempId, avatar })
      this.pending.create.push({ tempId, payload })
      this.recount()
      this.$message.success('已加入预览，点「保存生效」写入飞书')
    },
    applyUpdate(recordId, payload) {
      const person = this.findPerson(recordId)
      if (!person) return
      const moved =
        person.dept !== payload.dept || person.group !== payload.group || person.role !== payload.role
      const avatar = payload.openId && this.form.avatarUrl
        ? { url: this.form.avatarUrl }
        : person.avatar
      if (moved) {
        this.removeFromTree(recordId)
        this.insertIntoTree({
          ...payload,
          recordId,
          avatar,
          name: payload.name
        })
      } else {
        Object.assign(person, payload)
        if (avatar) person.avatar = avatar
      }
      const exist = this.pending.update.find((u) => u.recordId === recordId)
      if (exist) exist.payload = payload
      else this.pending.update.push({ recordId, payload })
      this.recount()
      this.$message.success('已更新预览')
    },
    async removePerson() {
      const recordId = this.editingRecordId
      if (!recordId) return
      try {
        await this.$confirm('确认删除这个人员？（保存生效后才会从飞书表删除）', '删除人员', {
          type: 'warning'
        })
      } catch {
        return
      }
      const person = this.findPerson(recordId)
      this.removeFromTree(recordId)
      if (String(recordId).startsWith('tmp_')) {
        this.pending.create = this.pending.create.filter((c) => c.tempId !== recordId)
      } else {
        this.pending.update = this.pending.update.filter((u) => u.recordId !== recordId)
        if (!this.pending.remove.includes(recordId)) this.pending.remove.push(recordId)
      }
      this.recount()
      this.formVisible = false
      this.$message.success(person ? `已移除 ${person.name}` : '已移除')
    },
    async saveAll() {
      if (!this.dirty) return
      this.saving = true
      try {
        for (const item of this.pending.update) {
          // eslint-disable-next-line no-await-in-loop
          await updateOrgPerson(item.recordId, item.payload)
        }
        for (const recordId of this.pending.remove) {
          // eslint-disable-next-line no-await-in-loop
          await deleteOrgPerson(recordId)
        }
        for (const item of this.pending.create) {
          // eslint-disable-next-line no-await-in-loop
          await createOrgPerson(item.payload)
        }
        this.$message.success('已保存到飞书表格')
        await this.load()
      } catch (e) {
        this.$message.error(e.message || '保存失败')
      } finally {
        this.saving = false
      }
    },
    async discardDraft() {
      try {
        await this.$confirm('放弃本浏览器所有未保存改动？', '放弃改动', { type: 'warning' })
      } catch {
        return
      }
      this.localTree = JSON.parse(JSON.stringify(this.serverTree))
      this.resetPending()
      this.recount()
    },
    // ── 本地树操作 ────────────────────────────────
    recount() {
      let total = 0
      this.localTree.forEach((dept) => {
        let dc = 0
        ;(dept.groups || []).forEach((group) => {
          let gc = 0
          ;(group.roles || []).forEach((role) => {
            role.count = (role.people || []).length
            gc += role.count
          })
          group.count = gc
          dc += gc
        })
        dept.count = dc
        total += dc
      })
      this.total = total
      // 没有人员的分组 / 角色 / 部门清掉，保持图面干净
      this.localTree = this.localTree
        .map((dept) => {
          dept.groups = (dept.groups || [])
            .map((group) => {
              group.roles = (group.roles || []).filter((role) => (role.people || []).length > 0)
              return group
            })
            .filter((group) => (group.roles || []).length > 0)
          return dept
        })
        .filter((dept) => (dept.groups || []).length > 0)
    },
    findPerson(recordId) {
      for (const dept of this.localTree) {
        for (const group of dept.groups || []) {
          for (const role of group.roles || []) {
            const p = (role.people || []).find((x) => x.recordId === recordId)
            if (p) return { ...p, _dept: dept.dept, _group: group.group, _role: role.role }
          }
        }
      }
      return null
    },
    removeFromTree(recordId) {
      for (const dept of this.localTree) {
        for (const group of dept.groups || []) {
          for (const role of group.roles || []) {
            const i = (role.people || []).findIndex((x) => x.recordId === recordId)
            if (i >= 0) role.people.splice(i, 1)
          }
        }
      }
    },
    insertIntoTree(person) {
      const dept = this.ensureDept(person.dept)
      const group = this.ensureGroup(dept, person.group)
      const role = this.ensureRole(group, person.role)
      const { dept: _d, group: _g, role: _r, ...rest } = person
      role.people.push(rest)
      role.people.sort((a, b) => {
        const c = (a.sort || 0) - (b.sort || 0)
        return c !== 0 ? c : String(a.name).localeCompare(String(b.name), 'zh-CN')
      })
    },
    ensureDept(name) {
      let dept = this.localTree.find((d) => d.dept === name)
      if (!dept) {
        dept = { dept: name, count: 0, groups: [] }
        this.localTree.push(dept)
      }
      if (!dept.groups) dept.groups = []
      return dept
    },
    ensureGroup(dept, name) {
      let group = dept.groups.find((g) => g.group === name)
      if (!group) {
        group = { group: name, count: 0, roles: [] }
        dept.groups.push(group)
        dept.groups.sort((a, b) => String(a.group).localeCompare(String(b.group), 'zh-CN'))
      }
      if (!group.roles) group.roles = []
      return group
    },
    ensureRole(group, name) {
      let role = group.roles.find((r) => r.role === name)
      if (!role) {
        role = { role: name, count: 0, people: [] }
        group.roles.push(role)
        group.roles.sort((a, b) => this.roleOrder(a.role) - this.roleOrder(b.role))
      }
      if (!role.people) role.people = []
      return role
    },
    roleOrder(role) {
      const r = String(role || '').toUpperCase()
      if (r.startsWith('PM')) return 0
      if (r.startsWith('PC')) return 1
      if (r.startsWith('MC')) return 2
      if (r.includes('物料')) return 3
      if (r.includes('管理')) return 4
      if (r.includes('开发')) return 5
      return 9
    }
  }
}
</script>

<style scoped>
.oc-root {
  display: flex; flex-direction: column;
  /* 用 100% 而不是 100vh：页面在 iframe 里，vh 会退化成内容高度导致画布塌成 0 */
  height: 100%; min-height: 0; flex: 1 1 auto;
  position: relative;
  background: #f6f8fa;
}
.oc-placeholder { flex: 1; }

.oc-topbar {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  padding: 8px 16px; border-bottom: 1px solid #e3e9ee; background: #fff;
}
.oc-topbar-left { display: flex; align-items: center; gap: 8px; min-width: 0; }
.oc-topbar-right { display: flex; gap: 8px; flex-shrink: 0; }

.oc-dirty {
  flex-shrink: 0; font-size: 12px; color: #6b7c88;
  background: #eef2f5; border-radius: 10px; padding: 2px 10px;
}
.oc-dirty.is-on { color: #8a6a2f; background: #fff6e5; }
.oc-dirty-tip { font-size: 12px; color: #a9b7bf; }

.oc-blocked { padding: 16px; }
.oc-blocked-tip { margin: 6px 0 0; font-size: 12px; line-height: 1.7; color: #7a6a4a; }
.oc-blocked-tip code { background: #fff8e8; padding: 1px 4px; border-radius: 3px; }

.oc-canvas {
  flex: 1; min-height: 0; overflow: auto;
  padding: 26px 24px 40px;
  background: #fff;
  position: relative;
}
.oc-loading-bar {
  margin: -12px 0 12px; padding: 6px 12px; border-radius: 6px;
  font-size: 12px; color: #2b6f9e; background: #eaf4fb;
}

/* ── 架构图本体：图例挂在它下面（正常文档流），随页面缩放永远压不到图形 ── */
.oc-chart {
  display: flex; flex-direction: column;
  width: fit-content; margin: 0 auto;
}

/* ── 根节点：深灰圆角块 ── */
.oc-root-node {
  display: flex; align-items: center; justify-content: center; gap: 8px;
  width: fit-content; margin: 0 auto; padding: 9px 20px;
  background: #5f6b73; color: #fff; border-radius: 6px;
}
.oc-root-title { font-size: 15px; font-weight: 600; letter-spacing: 0.3px; }
.oc-root-count { font-size: 12.5px; opacity: 0.9; }
.oc-root-stem { width: 1px; height: 20px; margin: 0 auto; background: #cfd6dc; }

/* ── 部门行：1px 细线树形连接 ── */
.oc-depts {
  position: relative;
  display: flex; align-items: flex-start; justify-content: center;
  gap: 40px; min-width: min-content;
  padding-top: 20px;
}
.oc-dept { position: relative; display: flex; flex-direction: column; align-items: center; }
/* 横桥：从自身中心连到相邻节点中心（gap 40 → 两侧各伸出 20px）。
   首/末节点只画一半，所以单子节点时宽度为 0，不会出现溢出的悬空端点。 */
.oc-dept::before {
  content: ''; position: absolute; top: -20px; height: 1px;
  left: -20px; right: -20px; background: #cfd6dc;
}
.oc-dept:first-child::before { left: 50%; }
.oc-dept:last-child::before { right: 50%; }
.oc-dept-stem {
  width: 1px; height: 20px; background: #cfd6dc;
  margin-top: -20px;
}

.oc-dept-head {
  position: relative; display: inline-flex; align-items: center; gap: 6px;
  padding: 6px 14px; border-radius: 6px; font-size: 13.5px; font-weight: 600;
  border: 1px solid transparent;
}
.oc-dept-count { font-size: 12px; font-weight: 400; opacity: 0.8; }
/* 参考图配色：黄 / 绿 / 蓝，浅底细边 */
.tone-pmc { background: #fdf7e3; border-color: #ead9a6; color: #6b5518; }
.tone-mat { background: #ebf5e6; border-color: #b7d8a9; color: #2f6327; }
.tone-pub { background: #e9f1fb; border-color: #b3cbe8; color: #234a7a; }
.tone-default { background: #f4f6f8; border-color: #d5dde3; color: #445a68; }

/* 新增入口：常态淡显，悬停加深 */
.oc-head-actions { display: inline-flex; align-items: center; flex-shrink: 0; }
.oc-head-actions .el-button {
  margin-left: 4px; padding: 0 3px; height: 17px;
  font-size: 11px; font-weight: 500; color: inherit; opacity: 0.45;
}
.oc-head-actions .el-button:hover { opacity: 1; }
.oc-add-btn { flex-shrink: 0; }

/* ── 小组：白底细边圆角框 ── */
.oc-groups {
  position: relative;
  display: flex; align-items: flex-start; gap: 22px;
  /* 34px = 14px 脖子（dept-head → 横桥）+ 20px 向下竖线（横桥 → group-head） */
  padding-top: 34px;
}
/* 脖子①：dept-head 底部到横桥的 14px 竖线 */
.oc-groups::before {
  content: ''; position: absolute;
  top: 0; left: 50%; width: 1px; height: 14px;
  background: #d5dde3;
}
.oc-group { position: relative; display: flex; flex-direction: column; align-items: center; }
/* 横桥：gap 22 → 两侧各伸出 11px；首/末节点只画一半，单子节点时宽度为 0，无悬空端点 */
.oc-group::before {
  content: ''; position: absolute; top: -20px; height: 1px;
  left: -11px; right: -11px; background: #d5dde3;
}
.oc-group:first-child::before { left: 50%; }
.oc-group:last-child::before { right: 50%; }
.oc-group-stem {
  width: 1px; height: 20px; background: #d5dde3;
  margin-top: -20px;
}
.oc-group-head {
  display: inline-flex; align-items: center; gap: 5px;
  padding: 5px 12px; border-radius: 6px;
  background: #fff; border: 1px solid #d5dde3; color: #33495a;
  font-size: 12.5px; font-weight: 500;
}
.oc-group-count { font-size: 11px; color: #9aa8b3; }

/* ── 角色列：白底细边卡片，列头带底色 + 人数徽标 ── */
.oc-roles {
  position: relative;
  display: flex; align-items: flex-start; gap: 14px;
  /* 34px = 14px 脖子（group-head → 横桥）+ 20px 各列脖子（横桥 → 卡片顶） */
  padding: 34px 6px 6px;
}
.oc-role {
  position: relative;
  min-width: 132px; max-width: 172px;
  background: #fff; border: 1px solid #dfe6ea; border-radius: 6px;
}
/* 脖子①：group-head 底部到横桥的 14px 竖线 */
.oc-roles::before {
  content: ''; position: absolute;
  top: 0; left: 50%; width: 1px; height: 14px;
  background: #dde4e9;
}
/* 横桥：gap 14 → 两侧各伸出 7px；首/末列只画一半，单列时退化为 0 宽无悬空端点 */
.oc-role::after {
  content: ''; position: absolute; top: -20px; height: 1px;
  left: -7px; right: -7px; background: #dde4e9;
}
.oc-role:first-child::after { left: 50%; }
.oc-role:last-child::after { right: 50%; }
/* 脖子②：横桥到每列卡片顶部的 20px 竖线（每列一根，端点正好落在卡片边框上） */
.oc-role::before {
  content: ''; position: absolute; top: -20px; left: 50%;
  width: 1px; height: 20px; background: #dde4e9;
}
.oc-role-head {
  display: flex; align-items: center; gap: 6px;
  padding: 5px 8px;
  background: #f7fafc;
  border-bottom: 1px solid #e6ecf0;
  border-radius: 5px 5px 0 0;
}
.oc-role-title {
  flex: 1; min-width: 0; font-size: 12px; font-weight: 600; color: #35495a;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
/* 人数紧贴标题，做成浅灰小徽标，避免被 flex 顶到最右边像另一块内容 */
.oc-role-count {
  flex-shrink: 0; padding: 0 6px; border-radius: 8px;
  font-size: 11px; line-height: 16px; color: #7b8b96; background: #eef2f5;
}
.oc-people { display: flex; flex-direction: column; gap: 3px; padding: 6px; }

/* 角色列底部的新增人员入口 */
.oc-person-add {
  width: 100%; margin-top: 3px; padding: 3px 6px;
  border: 1px dashed #dfe6ea; border-radius: 10px;
  background: transparent; cursor: pointer;
  font-family: inherit; font-size: 11px; color: #a4b2bc; text-align: center;
  transition: background 0.1s ease, color 0.1s ease, border-color 0.1s ease;
}
.oc-person-add:hover { background: #f6fafc; color: #4b8fc0; border-color: #b9d6e8; }

/* ── 人员：灰色小胶囊（对齐参考图）── */
.oc-person {
  display: flex; align-items: center; gap: 6px;
  padding: 3px 9px 3px 4px; cursor: pointer;
  border-radius: 12px;
  background: #f2f4f6;
  transition: background 0.1s ease;
}
.oc-person:hover { background: #e6ebef; }
.oc-person.is-dl { background: #dcebfb; }
.oc-person.is-dl:hover { background: #cfe2f7; }
.oc-person.is-pending { background: #fdf0ef; }
.oc-person.is-pending .oc-name { color: #d9483f; }

.oc-avatar {
  width: 17px; height: 17px; border-radius: 50%;
  object-fit: cover; flex-shrink: 0; background: #dfe8ee;
}
.oc-avatar-text {
  display: inline-flex; align-items: center; justify-content: center;
  font-size: 9.5px; font-weight: 600; color: #5b7280;
}
.oc-name {
  font-size: 12px; color: #2b3b47; line-height: 1.5;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
/* 「待入职」角标：模板里一直在用，之前缺样式会渲染成裸文字 */
.oc-badge {
  flex-shrink: 0; margin-left: auto; padding: 0 5px;
  border-radius: 7px; font-size: 9.5px; line-height: 14px;
  color: #d9483f; background: #fbdcd9;
}

/* ── 图例 / 备注：属正常文档流（在 .oc-chart 内架构图之后），
      并跟随 .oc-chart 定位，缩放页面时只会把整块内容一起推下去，不可能盖住架构图 ── */
.oc-legend {
  width: fit-content; margin: 22px 0 0 auto; padding: 10px 12px;
  background: #fdf7e3; border: 1px solid #ead9a6; border-radius: 4px;
  box-shadow: 0 2px 6px rgba(107, 85, 24, 0.08);
  font-size: 11.5px; color: #6b5518; line-height: 1.7;
}
.oc-legend-title { font-size: 12px; font-weight: 600; color: #6b5518; margin-bottom: 2px; }
.oc-legend-row { display: flex; align-items: center; gap: 6px; }
.oc-swatch {
  display: inline-flex; align-items: center; justify-content: center;
  width: 16px; height: 16px; border-radius: 3px; font-size: 9px; font-weight: 600;
}
.oc-swatch.is-pending { background: #fdecea; color: #d9483f; }
.oc-swatch.is-dl { background: #dcebfb; color: #2b5f9e; }
.oc-legend-tip { margin-top: 6px; font-size: 10.5px; color: #a8935c; }

.oc-form-tip { margin-left: 8px; font-size: 12px; color: #a9b7bf; }

/* 通讯录选人 */
.oc-picker { display: flex; gap: 8px; width: 100%; }
.oc-picker-select { flex: 1 1 auto; min-width: 0; }
.oc-picker-name { flex: 0 0 128px; }
/* 通讯录不可用时选人框不渲染，姓名框占满整行 */
.oc-picker-name.is-full { flex: 1 1 auto; width: 100%; }
.oc-opt { display: inline-flex; align-items: center; gap: 6px; min-width: 0; }
.oc-opt-avatar { width: 18px; height: 18px; border-radius: 50%; object-fit: cover; flex-shrink: 0; }
.oc-opt-name { flex-shrink: 0; }
.oc-opt-mail {
  margin-left: 6px; font-size: 11px; color: #a9b7bf;
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.oc-contact-warn {
  width: 100%; margin: 4px 0 0; font-size: 11.5px; line-height: 1.6; color: #b5762a;
}
</style>
