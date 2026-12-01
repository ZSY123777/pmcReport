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
            <span class="oc-dirty" :class="{ 'is-on': dirty || draftOnly }">
              {{ statusText }}
            </span>
            <span v-if="dirty" class="oc-dirty-tip">点「保存生效」才写回飞书，关掉浏览器会丢弃</span>
            <span v-else-if="draftOnly" class="oc-dirty-tip">空的小组/角色列在飞书里没有对应行，加进人之后才会一起保存</span>
            <span v-else class="oc-dirty-tip">层级不能跳：部门「＋小组」只加同级小组，小组「＋角色」只加角色列，人员只能在角色列里「＋新增人员」</span>
          </div>
          <div class="oc-topbar-right">
            <el-button :disabled="!dirty && !draftOnly" @click="discardDraft">放弃改动</el-button>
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
                  <span class="oc-dept-count">{{ dept.count }}人</span>
                  <span class="oc-head-actions">
                    <el-button
                      link
                      size="small"
                      class="oc-add-btn"
                      :title="`在「${dept.dept}」下新增一个与现有小组并列的小组`"
                      @click="openGroupDialog(dept)"
                    >＋ 小组</el-button>
                  </span>
                </div>

                <div class="oc-groups">
                  <div v-for="group in dept.groups" :key="group.group" class="oc-group">
                    <div class="oc-group-stem" />
                    <div class="oc-group-head">
                      <span class="oc-group-title">{{ group.group }}</span>
                      <span class="oc-group-count">{{ group.count }}人</span>
                      <span class="oc-head-actions">
                        <el-button
                          link
                          size="small"
                          class="oc-add-btn"
                          :title="`在「${group.group}」下新增一个角色列（如 PM / PC / MC）`"
                          @click="openRoleDialog(dept, group)"
                        >＋ 角色</el-button>
                      </span>
                    </div>

                    <!-- 角色网格：一行一组，PM / PC / MC 横向对齐（按参考图） -->
                    <div class="oc-roles" :class="{ 'is-empty': !(group.roles || []).length }">
                      <div v-if="!(group.roles || []).length" class="oc-role-empty">
                        还没有角色列，点上方「＋ 角色」建一个（如 PM / PC / MC）
                      </div>
                      <table v-else class="oc-grid">
                        <thead>
                          <tr>
                            <th
                              v-for="role in group.roles"
                              :key="role.role"
                              class="oc-grid-th"
                            >
                              <span class="oc-role-title">{{ role.role }}</span>
                              <span class="oc-role-count">{{ role.count }}人</span>
                            </th>
                          </tr>
                        </thead>
                        <tbody>
                          <tr v-for="(row, ri) in gridRows(group)" :key="ri">
                            <td
                              v-for="(cell, ci) in row"
                              :key="ci"
                              class="oc-grid-td"
                              :class="{ 'is-add': cell.canAdd }"
                            >
                              <div
                                v-if="cell.person"
                                class="oc-person"
                                :class="{ 'is-dl': cell.person.dl, 'is-pending': cell.person.pending }"
                                :title="cell.person.remark || cell.person.name"
                                @click="openEdit(dept.dept, group.group, cell.role, cell.person)"
                              >
                                <img
                                  v-if="personAvatar(cell.person)"
                                  class="oc-avatar"
                                  :src="personAvatar(cell.person)"
                                  :alt="cell.person.name"
                                  loading="lazy"
                                />
                                <span v-else class="oc-avatar oc-avatar-text">{{ initial(cell.person.name) }}</span>
                                <span class="oc-name">{{ cell.person.name }}</span>
                                <span v-if="cell.person.pending" class="oc-badge">待入职</span>
                              </div>
                              <!-- 每列只在自己末尾留一个加人入口，其余格子纯留白 -->
                              <button
                                v-else-if="cell.canAdd"
                                type="button"
                                class="oc-cell-add"
                                :title="`在「${group.group} · ${cell.role}」新增人员`"
                                @click="openCreate({ dept: dept.dept, group: group.group, role: cell.role, groupNo: cell.groupNo, rowIds: cell.rowIds })"
                              >＋</button>
                            </td>
                          </tr>
                        </tbody>
                      </table>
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

    <!-- 新增 / 编辑人员：归属路径只读，人员只能加在某个角色列里 -->
    <el-dialog v-model="formVisible" :title="formTitle" width="460px" :append-to-body="true">
      <el-form label-width="86px" size="small" @submit.prevent>
        <el-form-item label="归属">
          <div class="oc-path">
            <span class="oc-path-chip">{{ form.dept }}</span>
            <span class="oc-path-sep">/</span>
            <span class="oc-path-chip">{{ form.group }}</span>
            <span class="oc-path-sep">/</span>
            <span class="oc-path-chip is-role">{{ form.role }}</span>
          </div>
          <p class="oc-path-tip">
            人员只能挂在「部门 → 小组 → 角色」的最末一级。要换组请删除后到目标角色列重新添加。
          </p>
        </el-form-item>
        <!-- 编辑时允许在本部门内挪组 / 挪角色列，但不允许凭空新建层级 -->
        <template v-if="formMode === 'edit'">
          <el-form-item label="调整小组">
            <el-select v-model="form.group" style="width: 100%" @change="onEditGroupChange">
              <el-option v-for="g in editGroupOptions" :key="g" :label="g" :value="g" />
            </el-select>
          </el-form-item>
          <el-form-item label="调整角色">
            <el-select v-model="form.role" style="width: 100%">
              <el-option v-for="r in editRoleOptions" :key="r" :label="r" :value="r" />
            </el-select>
            <p class="oc-path-tip">只能在本部门已有的小组 / 角色列之间移动；要加新层级请回架构图上建。</p>
          </el-form-item>
        </template>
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
        <el-form-item label="行号">
          <span class="oc-path-chip">{{ form.groupNo > 0 ? form.groupNo : '自动' }}</span>
          <span class="oc-form-tip">点哪个「＋」就排哪一排；最下面那行的「＋」自动开新行号</span>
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

    <!-- 新增小组：只加层级，不加人；新小组与同级小组并列 -->
    <el-dialog v-model="groupDialogVisible" title="新增小组" width="420px" :append-to-body="true">
      <el-form label-width="76px" size="small" @submit.prevent>
        <el-form-item label="所属部门">
          <div class="oc-path">
            <span class="oc-path-chip">{{ groupForm.dept }}</span>
          </div>
        </el-form-item>
        <el-form-item label="小组名称" required>
          <el-input
            v-model="groupForm.group"
            placeholder="输入新小组名称，如 硅光 / EML / 霞胜路"
            maxlength="30"
            clearable
          />
          <p v-if="groupSuggestions.length" class="oc-suggest">
            <span class="oc-suggest-label">已有小组：</span>
            <button
              v-for="g in groupSuggestions"
              :key="g"
              type="button"
              class="oc-suggest-chip"
              @click="groupForm.group = g"
            >{{ g }}</button>
          </p>
          <p class="oc-path-tip">
            新小组会和「{{ groupSiblingsText }}」并列挂在「{{ groupForm.dept }}」下，再往里「＋ 角色」才能加人。
          </p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="groupDialogVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="submitGroup">创建小组</el-button>
      </template>
    </el-dialog>

    <!-- 新增角色列：只加层级，不加人 -->
    <el-dialog v-model="roleDialogVisible" title="新增角色列" width="420px" :append-to-body="true">
      <el-form label-width="76px" size="small" @submit.prevent>
        <el-form-item label="所属">
          <div class="oc-path">
            <span class="oc-path-chip">{{ roleForm.dept }}</span>
            <span class="oc-path-sep">/</span>
            <span class="oc-path-chip">{{ roleForm.group }}</span>
          </div>
        </el-form-item>
        <el-form-item label="角色名称" required>
          <el-input
            v-model="roleForm.role"
            placeholder="输入角色名，如 PM / PC / MC / 物料员"
            maxlength="20"
            clearable
          />
          <p v-if="roleSuggestions.length" class="oc-suggest">
            <span class="oc-suggest-label">常用角色：</span>
            <button
              v-for="r in roleSuggestions"
              :key="r"
              type="button"
              class="oc-suggest-chip"
              @click="roleForm.role = r"
            >{{ r }}</button>
          </p>
          <p class="oc-path-tip">
            角色列会排在「{{ roleForm.group }}」下、与其他角色列并列；建好后在列里「＋ 新增人员」才能加人。
          </p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="roleDialogVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="submitRole">创建角色列</el-button>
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
    /** 组号：点某个「＋」时就定好——已有行沿用该行号，末尾新行才取最大号 + 1 */
    groupNo: 0,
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
      /** 新增时点击的那一行已有的人员 id：该行还没编号时，提交时整行补同一个号 */
      createRowIds: [],
      contactLoading: false,
      /** 通讯录是否可用；不可用时弹窗顶部给出开通指引 */
      contactReady: true,
      contactReason: '',
      /** 是否已经问过后端通讯录状态（避免状态回来前先闪一下选人框） */
      contactChecked: false,
      /** 新增小组弹窗：只加层级，不加人 */
      groupDialogVisible: false,
      groupForm: { dept: '', group: '' },
      /** 新增角色列弹窗：只加层级，不加人 */
      roleDialogVisible: false,
      roleForm: { dept: '', group: '', role: '' },
      /** 本次会话里新建、但还没写进飞书的小组/角色（空列会被后端清掉，需要前端记住） */
      draftGroups: [],
      draftRoles: []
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
    /** 只建了空小组/空角色列、还没加人：这类改动飞书里没有对应行，保存不会落盘 */
    draftOnly() {
      const p = this.pending
      const hasRowChange = p.create.length > 0 || p.update.length > 0 || p.remove.length > 0
      return !hasRowChange && (this.draftGroups.length > 0 || this.draftRoles.length > 0)
    },
    /** 顶栏状态：区分「飞书一致」「只建了空层级」「有人员改动」 */
    statusText() {
      if (this.dirty) return '有未保存改动 · 仅本浏览器预览'
      if (this.draftOnly) return '已新建空小组/角色列 · 加人后才写入飞书'
      return '与飞书表格一致'
    },
    formTitle() {
      return this.formMode === 'edit' ? '编辑人员' : '新增人员'
    },
    /** 「＋小组」弹窗里可选的小组名：只用同部门已有的，避免跨部门串名 */
    groupSuggestions() {
      const dept = this.localTree.find((d) => d.dept === this.groupForm.dept)
      return (dept?.groups || []).map((g) => g.group).filter(Boolean)
    },
    /** 「＋角色」弹窗里可选的现有角色名 + 架构图常用角色 */
    roleSuggestions() {
      const set = new Set(['PM', 'PC', 'MC', '物料员', '管理员', '开发员'])
      this.localTree.forEach((d) =>
        (d.groups || []).forEach((g) => (g.roles || []).forEach((r) => set.add(r.role)))
      )
      return [...set].filter(Boolean)
    },
    /** 当前部门下已有的小组，用来说明「新小组和它们并列」 */
    groupSiblingsText() {
      const dept = this.localTree.find((d) => d.dept === this.groupForm.dept)
      const names = (dept?.groups || []).map((g) => g.group).filter(Boolean)
      return names.length ? names.join('、') : '（暂无，这是第一个）'
    },
    /** 编辑人员时可移动的目标小组：只能是本部门已有的小组 */
    editGroupOptions() {
      const dept = this.localTree.find((d) => d.dept === this.form.dept)
      return (dept?.groups || []).map((g) => g.group).filter(Boolean)
    },
    /** 编辑人员时可移动的目标角色列：只能是所选小组下已有的角色列 */
    editRoleOptions() {
      const dept = this.localTree.find((d) => d.dept === this.form.dept)
      const group = (dept?.groups || []).find((g) => g.group === this.form.group)
      return (group?.roles || []).map((r) => r.role).filter(Boolean)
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
        // 之前新建但还没加人的小组/角色列，刷新后继续显示
        this.restoreDrafts()
        // 顺序统一：部门 → 按参考图排列的小组 → PM/PC/MC 角色列
        this.sortTree()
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
    /* ── 空层级（新建但还没加人的小组/角色列）本地留存 ──
       飞书表是一行一个人，空小组没有行可写；为了刷新后不丢，
       先记在本浏览器 localStorage，等加进第一个人时随人员行一起落到飞书。 */
    readDraftStorage() {
      try {
        const raw = localStorage.getItem('orgChart.draftHierarchy')
        const obj = raw ? JSON.parse(raw) : null
        return {
          groups: Array.isArray(obj?.groups) ? obj.groups.filter((g) => g?.dept && g?.group) : [],
          roles: Array.isArray(obj?.roles)
            ? obj.roles.filter((r) => r?.dept && r?.group && r?.role)
            : []
        }
      } catch {
        return { groups: [], roles: [] }
      }
    },
    persistDrafts() {
      try {
        localStorage.setItem(
          'orgChart.draftHierarchy',
          JSON.stringify({ groups: this.draftGroups, roles: this.draftRoles })
        )
      } catch {
        // 隐私模式下写不了 localStorage，不影响页面使用
      }
    },
    /** 把本地留存的空层级挂回树里；已在飞书里有数据的层级就不再算草稿 */
    restoreDrafts() {
      const stored = this.readDraftStorage()
      const keptGroups = []
      const keptRoles = []
      stored.groups.forEach((item) => {
        const dept = this.localTree.find((d) => d.dept === item.dept)
        const exists = (dept?.groups || []).some((g) => g.group === item.group)
        if (!exists) {
          keptGroups.push(item)
        }
      })
      stored.roles.forEach((item) => {
        const dept = this.localTree.find((d) => d.dept === item.dept)
        const group = (dept?.groups || []).find((g) => g.group === item.group)
        const exists = (group?.roles || []).some((r) => r.role === item.role)
        if (!exists) {
          keptRoles.push(item)
        }
      })
      this.draftGroups = keptGroups
      this.draftRoles = keptRoles
      keptGroups.forEach((item) => {
        this.ensureGroup(this.ensureDept(item.dept), item.group)
      })
      keptRoles.forEach((item) => {
        const dept = this.ensureDept(item.dept)
        this.ensureRole(this.ensureGroup(dept, item.group), item.role)
      })
      this.persistDrafts()
    },
    /** 彻底清掉空层级（放弃改动 / 保存成功后重新拉数时用） */
    clearDrafts() {
      this.draftGroups = []
      this.draftRoles = []
      try {
        localStorage.removeItem('orgChart.draftHierarchy')
      } catch {
        // ignore
      }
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
    /**
     * 角色网格的行数据：一行一组，PM / PC / MC 横向对齐（对齐参考图）。
     * 行数取人数最多的角色列，短列补空格子，方便直接在空格里加人。
     */
    /**
     * 角色网格的行数据：一行一组，PM / PC / MC 横向对齐（对齐参考图）。
     * 行数取最长的那一列；短列在末尾补一格「＋ 加人」，再往后的格子纯留白，
     * 不要每格都摆「＋」，否则看起来像一堆没人填的空位。
     */
    gridRows(group) {
      const roles = group?.roles || []
      if (!roles.length) return []
      const hasGroupNo = roles.some((r) => (r.people || []).some((p) => Number(p.groupNo) > 0))
      const rows = []

      if (hasGroupNo) {
        const rowNos = [
          ...new Set(
            roles.flatMap((r) => (r.people || []).map((p) => Number(p.groupNo) || 0)).filter((n) => n > 0)
          )
        ].sort((a, b) => a - b)
        const shown = new Set()
        rowNos.forEach((no) => {
          rows.push({
            groupNo: no,
            cells: roles.map((role) => {
              // 同一列同一行号只画第一个人；多出来的接在下面单独成行，不能凭空消失
              const hit = (role.people || []).find(
                (p) => Number(p.groupNo) === no && !shown.has(p.recordId)
              )
              if (hit) shown.add(hit.recordId)
              return { role: role.role, person: hit || null }
            })
          })
        })
        // 没编号的人（以及同号挤在同一列的富余人员）接在最后，各自单独一行
        roles.forEach((role) => {
          ;(role.people || [])
            .filter((p) => !shown.has(p.recordId))
            .forEach((p) => {
              shown.add(p.recordId)
              rows.push({
                groupNo: Number(p.groupNo) > 0 ? Number(p.groupNo) : 0,
                cells: roles.map((r) => ({ role: r.role, person: r.role === role.role ? p : null }))
              })
            })
        })
      } else {
        const maxRows = Math.max(...roles.map((r) => (r.people || []).length), 0)
        for (let i = 0; i < maxRows; i += 1) {
          rows.push({
            groupNo: 0,
            cells: roles.map((role) => ({
              role: role.role,
              person: (role.people || [])[i] || null
            }))
          })
        }
      }

      // 末尾补一整行空行当统一入口：点这里的「＋」才会生成新的行号（组号）
      const last = rows[rows.length - 1]
      const needNewRow = !last || last.cells.some((c) => !!c.person)
      if (needNewRow) {
        rows.push({ groupNo: null, cells: roles.map((role) => ({ role: role.role, person: null })) })
      }
      return rows.map((row) => {
        // 这一行已有的人：点本行任意「＋」时据此判断「沿用本行号」还是「先给整行补号」
        const rowIds = row.cells.filter((c) => c.person).map((c) => c.person.recordId)
        return row.cells.map((cell) => ({
          ...cell,
          // null 表示这是末尾新行：提交时才生成「最大号 + 1」
          groupNo: row.groupNo,
          rowIds,
          canAdd: !cell.person
        }))
      })
    },
    /* ── 层级维护：部门 → 小组 → 角色，一级一级加，不在部门/小组上直接加人 ── */
    openGroupDialog(dept) {
      if (!this.writable) {
        this.$message.warning('当前为只读模式，请在飞书表格里维护')
        return
      }
      this.groupForm = { dept: dept.dept, group: '' }
      this.groupDialogVisible = true
    },
    submitGroup() {
      const deptName = String(this.groupForm.dept || '').trim()
      const groupName = String(this.groupForm.group || '').trim()
      if (!groupName) {
        this.$message.error('请填写小组名称')
        return
      }
      const dept = this.ensureDept(deptName)
      if ((dept.groups || []).some((g) => g.group === groupName)) {
        this.$message.warning(`「${deptName}」下已有小组「${groupName}」，直接在它下面加角色即可`)
        this.groupDialogVisible = false
        return
      }
      const group = this.ensureGroup(dept, groupName)
      group.count = 0
      this.draftGroups.push({ dept: deptName, group: groupName })
      this.groupDialogVisible = false
      this.persistDrafts()
      this.recount()
      this.$message.success(`已在「${deptName}」下新建小组「${groupName}」，接着点它的「＋ 角色」再往里加人`)
    },
    openRoleDialog(dept, group) {
      if (!this.writable) {
        this.$message.warning('当前为只读模式，请在飞书表格里维护')
        return
      }
      this.roleForm = { dept: dept.dept, group: group.group, role: '' }
      this.roleDialogVisible = true
    },
    submitRole() {
      const deptName = String(this.roleForm.dept || '').trim()
      const groupName = String(this.roleForm.group || '').trim()
      const roleName = String(this.roleForm.role || '').trim()
      if (!roleName) {
        this.$message.error('请填写角色名称')
        return
      }
      const dept = this.ensureDept(deptName)
      const group = this.ensureGroup(dept, groupName)
      if ((group.roles || []).some((r) => r.role === roleName)) {
        this.$message.warning(`「${groupName}」下已有角色列「${roleName}」，直接在列里加人即可`)
        this.roleDialogVisible = false
        return
      }
      const role = this.ensureRole(group, roleName)
      role.count = 0
      this.draftRoles.push({ dept: deptName, group: groupName, role: roleName })
      this.roleDialogVisible = false
      this.persistDrafts()
      this.recount()
      this.$message.success(`已在「${groupName}」下新建角色列「${roleName}」，在列里点「＋ 新增人员」加人`)
    },
    /** 空的小组/角色：只有本次会话新建的才留着，避免刚建好就被清掉看不见 */
    isDraftGroup(dept, group) {
      return this.draftGroups.some((d) => d.dept === dept && d.group === group)
    },
    isDraftRole(dept, group, role) {
      return this.draftRoles.some((d) => d.dept === dept && d.group === group && d.role === role)
    },
    /** 某个层级有真人之后，把对应的空层级占位标记去掉（避免刷新后仍被当成新建） */
    clearDraftPlaceholders(payload) {
      const { dept, group, role } = payload || {}
      this.draftRoles = this.draftRoles.filter(
        (d) => !(d.dept === dept && d.group === group && d.role === role)
      )
      this.draftGroups = this.draftGroups.filter((d) => !(d.dept === dept && d.group === group))
      this.persistDrafts()
    },
    /** 编辑时换小组：角色自动退回到新小组的第一个角色列，避免停在已不存在的小组下 */
    onEditGroupChange() {
      const opts = this.editRoleOptions
      if (!opts.includes(this.form.role)) {
        this.form.role = opts[0] || ''
      }
    },
    openCreate(prefill = {}) {
      if (!this.writable) {
        this.$message.warning('当前为只读模式，请在飞书表格里维护')
        return
      }
      // 人员只能挂在完整路径（部门 → 小组 → 角色）的末级；缺任何一级都说明入口不对
      if (!prefill.dept || !prefill.group || !prefill.role) {
        this.$message.warning('人员只能加到角色列里：请先在部门下建小组、小组下建角色列')
        return
      }
      this.formMode = 'create'
      this.editingRecordId = ''
      // 记下这一行已有的人：本行还没编号时，提交那一刻才整行补号（取消不留痕迹）
      this.createRowIds = Number(prefill.groupNo) > 0 ? [] : (prefill.rowIds || [])
      this.form = {
        ...emptyForm(),
        dept: prefill.dept,
        group: prefill.group,
        role: prefill.role,
        // 点哪一行就加到哪一行：已有行沿用它的行号；最末尾的新行才生成「最大号 + 1」
        groupNo: prefill.groupNo === null
          ? this.nextGroupNo(prefill.dept, prefill.group)
          : Number(prefill.groupNo) || 0
      }
      this.formVisible = true
      this.checkContactReady()
    },
    /**
     * 给「本行还没编号」的老数据补号：取本组已有最大号 + 1，
     * 整行的人一起补成同一个号，保证这一排仍然是一个整体。
     * 本组从没用过组号时不动（返回 0，走按序对齐的老样式）。
     */
    adoptRowNo(rowIds, deptName, groupName) {
      const ids = (rowIds || []).filter(Boolean)
      if (!ids.length) return 0
      const dept = this.localTree.find((d) => d.dept === deptName)
      const group = (dept?.groups || []).find((g) => g.group === groupName)
      let max = 0
      const targets = []
      ;(group?.roles || []).forEach((role) => {
        ;(role.people || []).forEach((p) => {
          const no = Number(p.groupNo) || 0
          if (no > max) max = no
          if (ids.includes(p.recordId)) targets.push({ person: p, role: role.role })
        })
      })
      // 本组已有编号才补；本组完全没编号说明这张表不用行号，保持原样
      if (!max || !targets.length) return 0
      const no = max + 1
      targets.forEach(({ person, role }) => {
        person.groupNo = no
        // 已有人员改成待更新，保存时把组号一并写回飞书
        this.pending.update = this.pending.update.filter((u) => u.recordId !== person.recordId)
        this.pending.update.push({
          recordId: person.recordId,
          payload: {
            dept: deptName,
            group: groupName,
            role,
            name: person.name,
            dl: !!person.dl,
            pending: !!person.pending,
            remark: person.remark || '',
            sort: Number(person.sort) || 0,
            groupNo: no
          }
        })
      })
      return no
    },
    /** 该小组里当前最大组号 + 1；本组根本没用组号时返回 0（保持按顺序对齐的老样式） */
    nextGroupNo(deptName, groupName) {
      const dept = this.localTree.find((d) => d.dept === deptName)
      const group = (dept?.groups || []).find((g) => g.group === groupName)
      let max = 0
      ;(group?.roles || []).forEach((role) => {
        ;(role.people || []).forEach((p) => {
          const no = Number(p.groupNo) || 0
          if (no > max) max = no
        })
      })
      // max === 0：这一组还没有任何编号，就不要贸然起号，避免其余人被拆成一行一个
      return max > 0 ? max + 1 : 0
    },
    openEdit(dept, group, role, person) {
      if (!this.writable) {
        this.$message.warning('当前为只读模式，请在飞书表格里维护')
        return
      }
      this.formMode = 'edit'
      this.editingRecordId = person.recordId
      this.createRowIds = []
      this.form = {
        dept,
        group,
        role,
        name: person.name,
        dl: !!person.dl,
        pending: !!person.pending,
        remark: person.remark || '',
        sort: person.sort || 0,
        // 组号保持不变：编辑不会把人挪到别的行
        groupNo: Number(person.groupNo) || 0,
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
      if (!String(f.dept || '').trim()) missing.push('部门')
      if (!String(f.group || '').trim()) missing.push('小组')
      if (!String(f.role || '').trim()) missing.push('角色')
      if (missing.length) {
        // 归属是只读路径，缺了说明入口不对，提示回架构图上点对应角色列的「＋ 新增人员」
        this.$message.error(`缺少归属（${missing.join('、')}）：请回到架构图，在目标角色列点「＋ 新增人员」`)
        return
      }
      if (!String(f.name || '').trim()) {
        this.$message.error('请填写姓名')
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
      // 行号（组号）随点击的「＋」带下来：同号的 PM/PC/MC 排同一排。
      // 只有确实有行号时才提交，避免往没有「组号」列的表里写 0。
      if (Number(f.groupNo) > 0) {
        payload.groupNo = Number(f.groupNo)
      }
      // 通讯录选了人就把 open_id 一起写进「人员」字段（头像由飞书带出）
      if (String(f.openId || '').trim()) {
        payload.openId = String(f.openId).trim()
      }
      if (this.formMode === 'edit') {
        this.applyUpdate(this.editingRecordId, payload)
      } else {
        // 行号：弹窗里填了就用；没填（点了已有行但该行还没编号）→ 先给整行补号，
        // 还是没号（本组根本没编号）→ 才在最末尾开一个新号。
        if (!(Number(payload.groupNo) > 0)) {
          payload.groupNo = this.adoptRowNo(this.createRowIds, payload.dept, payload.group)
        }
        if (!(Number(payload.groupNo) > 0)) {
          payload.groupNo = this.nextGroupNo(payload.dept, payload.group)
        }
        if (!(Number(payload.groupNo) > 0)) delete payload.groupNo
        this.createRowIds = []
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
      // 这一格已经有真人了，就不再需要「空层级」保护标记
      this.clearDraftPlaceholders(payload)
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
      if (!this.dirty) {
        if (this.draftOnly) {
          this.$message.info('新建的小组/角色列还没有人，加进第一个人后才会写入飞书')
        }
        return
      }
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
      this.clearDrafts()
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
      // 清掉彻底空掉的层级，但保留本次会话刚建的空小组 / 空角色列（否则建完就消失）
      this.localTree = this.localTree
        .map((dept) => {
          dept.groups = (dept.groups || [])
            .map((group) => {
              group.roles = (group.roles || []).filter(
                (role) => (role.people || []).length > 0 || this.isDraftRole(dept.dept, group.group, role.role)
              )
              return group
            })
            .filter(
              (group) => (group.roles || []).length > 0 || this.isDraftGroup(dept.dept, group.group)
            )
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
        dept.groups.sort((a, b) => this.groupOrder(a.group) - this.groupOrder(b.group))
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
    /** 部门顺序：PMC → 物料间 → 公共支撑（与参考图一致） */
    deptOrder(dept) {
      const d = String(dept || '')
      if (d.includes('PMC')) return 0
      if (d.includes('物料')) return 1
      if (d.includes('公共') || d.includes('支撑')) return 2
      return 9
    },
    /** 全树统一排序，避免后端字符串排序把 EML 排到硅光前面 */
    sortTree() {
      this.localTree.sort((a, b) => {
        const c = this.deptOrder(a.dept) - this.deptOrder(b.dept)
        return c !== 0 ? c : String(a.dept).localeCompare(String(b.dept), 'zh-CN')
      })
      this.localTree.forEach((dept) => {
        ;(dept.groups || []).sort((a, b) => {
          const c = this.groupOrder(a.group) - this.groupOrder(b.group)
          return c !== 0 ? c : String(a.group).localeCompare(String(b.group), 'zh-CN')
        })
        ;(dept.groups || []).forEach((group) => {
          ;(group.roles || []).sort((a, b) => {
            const c = this.roleOrder(a.role) - this.roleOrder(b.role)
            return c !== 0 ? c : String(a.role).localeCompare(String(b.role), 'zh-CN')
          })
        })
      })
    },
    /** 小组顺序：按参考图 PMC(硅光→EML) / 物料间(霞胜路→产业园→新建元) / 公共支撑(部门管理→开发优化) */
    groupOrder(group) {
      const g = String(group || '')
      if (g.includes('硅光')) return 0
      if (g.includes('EML')) return 1
      if (g.includes('霞胜路')) return 10
      if (g.includes('产业园')) return 11
      if (g.includes('新建元')) return 12
      if (g.includes('部门管理')) return 20
      if (g.includes('开发优化')) return 21
      return 30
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

/* ── 角色网格：一行一组，PM / PC / MC 横向对齐（按参考图） ── */
.oc-roles {
  position: relative;
  display: flex; align-items: flex-start; gap: 14px;
  /* 34px = 14px 脖子（group-head → 横桥）+ 20px 竖线（横桥 → 网格顶） */
  padding: 34px 6px 6px;
}
/* 脖子①：group-head 底部到横桥的 14px 竖线 */
.oc-roles::before {
  content: ''; position: absolute;
  top: 0; left: 50%; width: 1px; height: 14px;
  background: #dde4e9;
}
/* 横桥到网格顶部的 20px 竖线 */
.oc-grid { position: relative; }
.oc-grid::before {
  content: ''; position: absolute; top: -20px; left: 50%;
  width: 1px; height: 20px; background: #dde4e9;
}

/* 表格本体：细边、紧凑，列宽随内容 */
.oc-grid {
  border-collapse: separate; border-spacing: 0;
  background: #fff;
  border: 1px solid #dfe6ea; border-radius: 6px;
  overflow: hidden;
}
.oc-grid-th {
  padding: 5px 10px;
  background: #f7fafc;
  border-bottom: 1px solid #e6ecf0;
  border-left: 1px solid #eef2f5;
  text-align: left; font-weight: 600;
  white-space: nowrap;
}
.oc-grid-th:first-child { border-left: none; }
/* 角色名与人数并排贴在一起：「PM 4人」 */
.oc-role-title {
  font-size: 12px; font-weight: 600; color: #35495a;
  white-space: nowrap;
}
.oc-role-count {
  margin-left: 5px; padding: 0 6px; border-radius: 8px;
  font-size: 11px; line-height: 16px; color: #7b8b96; background: #eef2f5;
}
.oc-grid-td {
  padding: 3px 6px;
  border-top: 1px solid #f0f4f7;
  border-left: 1px solid #f0f4f7;
  vertical-align: middle;
  min-width: 96px;
}
.oc-grid-td:first-child { border-left: none; }
/* 空格子里的加人入口：常态淡显虚线框，悬停加深（列中间被删出空位也能补） */
.oc-grid-td.is-add { background: #fff; }

/* 空格子里的加人入口：常态淡显虚线框，悬停加深（不留白得看不出能点） */
.oc-cell-add {
  width: 100%; height: 23px; padding: 0;
  border: 1px dashed #e2eaf0; border-radius: 10px;
  background: transparent; cursor: pointer;
  font-family: inherit; font-size: 12px; line-height: 1; color: #bccbd5;
  transition: color 0.1s ease, border-color 0.1s ease, background 0.1s ease;
}
.oc-cell-add:hover { color: #4b8fc0; border-color: #b9d6e8; background: #f6fafc; }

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

/* 人员弹窗里的归属路径：部门 / 小组 / 角色，只读展示，不允许跳级改挂 */
.oc-path { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; width: 100%; }
.oc-path-chip {
  padding: 1px 9px; border-radius: 10px; font-size: 12px;
  background: #eef2f5; color: #33495a;
}
.oc-path-chip.is-role { background: #e9f1fb; color: #234a7a; }
.oc-path-sep { font-size: 11px; color: #c3cdd4; }
.oc-path-tip {
  margin: 4px 0 0; font-size: 11.5px; line-height: 1.6; color: #a0aeb8;
}

/* 新增小组 / 角色弹窗里的「已有名称」快捷按钮 */
.oc-suggest {
  display: flex; align-items: center; gap: 6px; flex-wrap: wrap;
  margin: 6px 0 0; font-size: 11.5px; color: #a0aeb8;
}
.oc-suggest-label { flex-shrink: 0; }
.oc-suggest-chip {
  padding: 1px 8px; border: 1px solid #dfe6ea; border-radius: 10px;
  background: #fff; cursor: pointer; font-family: inherit;
  font-size: 11.5px; color: #4b7fa6;
}
.oc-suggest-chip:hover { background: #f0f7fc; border-color: #b9d6e8; }

/* 小组下面还没有角色列时的占位提示：不参与树形连线 */
.oc-role-empty {
  position: relative;
  padding: 8px 12px; border: 1px dashed #dfe6ea; border-radius: 6px;
  font-size: 11.5px; color: #a4b2bc; background: #fbfcfd;
}
.oc-roles.is-empty::before { display: none; }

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
