<template>
  <div class="topbar">
    <div class="row-8">
      <span style="width: 3px; height: 16px; border-radius: 2px; background: var(--cyan); flex: none; align-self: center" />
      <span v-if="title" style="font-size: 16px; font-weight: 600; color: var(--text); letter-spacing: -.01em">{{ title }}</span>
      <div v-if="crumbs && crumbs.length" class="tiny muted" style="margin-left: 4px; display: flex; align-items: center; gap: 5px">
        <span v-for="(c, i) in crumbs" :key="c" style="display: flex; align-items: center; gap: 5px">
          <span v-if="i > 0" style="color: #B5C8CC">/</span>
          <span :style="{ color: i === crumbs.length - 1 ? 'var(--text-2)' : 'var(--text-3)' }">{{ c }}</span>
        </span>
      </div>
    </div>
    <div class="topbar-right">
      <div class="period period-static">
        <MIcon name="calendar" :size="14" />
        <span>{{ period }}</span>
      </div>
      <div class="top-search top-search-live">
        <MIcon name="search" :size="13" />
        <input
          ref="searchInput"
          v-model="searchLocal"
          type="search"
          class="top-search-input"
          placeholder="搜索项目、料号或功能"
          autocomplete="off"
          @keydown.enter.prevent="submitSearch"
        />
      </div>
      <span class="bell" role="button" tabindex="0" @click="$emit('bell')" @keydown.enter.prevent="$emit('bell')">
        <MIcon name="bell" :size="17" />
        <span v-if="bellCount > 0" class="bell-badge">{{ bellBadge }}</span>
      </span>
      <el-dropdown trigger="click" @command="(cmd) => $emit('user-command', cmd)">
        <div class="user user-clickable">
          <span class="avatar">{{ user.initial }}</span>
          <span class="user-block">
            <span class="user-name">{{ user.name }}</span>
            <span v-if="user.role" class="user-role">{{ user.role }}</span>
          </span>
          <MIcon name="chevDown" :size="12" />
        </div>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="profile">个人中心</el-dropdown-item>
            <el-dropdown-item v-if="user.isManager" command="permission">用户管理</el-dropdown-item>
            <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </div>
</template>

<script>
import MIcon from './MIcon.vue'

export default {
  name: 'MTopBar',
  components: { MIcon },
  props: {
    period: { type: String, default: '' },
    title: { type: String, default: '' },
    crumbs: { type: Array, default: () => [] },
    user: { type: Object, default: () => ({ name: '', initial: '', role: '', isManager: false }) },
    bellCount: { type: Number, default: 0 },
    search: { type: String, default: '' }
  },
  emits: ['bell', 'user-command', 'update:search', 'search', 'search-apply'],
  data() {
    return { searchLocal: this.search }
  },
  computed: {
    bellBadge() {
      const n = this.bellCount
      return n > 99 ? '99+' : String(n)
    }
  },
  watch: {
    search(v) {
      if (v !== this.searchLocal) this.searchLocal = v
    },
    searchLocal(v) {
      this.$emit('update:search', v)
      this.$emit('search', v)
    }
  },
  mounted() {
    this._onKey = (e) => {
      if ((e.metaKey || e.ctrlKey) && String(e.key).toLowerCase() === 'k') {
        e.preventDefault()
        this.focusSearch()
      }
    }
    window.addEventListener('keydown', this._onKey)
  },
  beforeUnmount() {
    if (this._onKey) window.removeEventListener('keydown', this._onKey)
  },
  methods: {
    focusSearch() {
      const el = this.$refs.searchInput
      if (el && typeof el.focus === 'function') el.focus()
    },
    submitSearch() {
      this.$emit('search-apply', this.searchLocal)
    }
  }
}
</script>
