<template>
  <div class="topbar">
    <div class="row-8">
      <button
        v-if="title"
        type="button"
        class="topbar-title"
        :aria-label="menuCollapsed ? '展开导航' : '收起导航'"
        :title="menuCollapsed ? '展开导航' : '收起导航'"
        @click="$emit('title-click')"
      >
        <DArrowRight v-if="menuCollapsed" class="topbar-side-icon" />
        <DArrowLeft v-else class="topbar-side-icon" />
        <span>{{ title }}</span>
      </button>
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
          <img
            v-if="showAvatar"
            :src="user.avatarUrl"
            class="avatar avatar-img"
            alt=""
            referrerpolicy="no-referrer"
            @error="avatarBroken = true"
          />
          <span v-else class="avatar">{{ user.initial }}</span>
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
import { DArrowLeft, DArrowRight } from '@element-plus/icons-vue'

export default {
  name: 'MTopBar',
  components: { MIcon, DArrowLeft, DArrowRight },
  props: {
    period: { type: String, default: '' },
    title: { type: String, default: '' },
    menuCollapsed: { type: Boolean, default: false },
    crumbs: { type: Array, default: () => [] },
    user: { type: Object, default: () => ({ name: '', initial: '', avatarUrl: '', role: '', isManager: false }) },
    bellCount: { type: Number, default: 0 },
    search: { type: String, default: '' }
  },
  emits: ['bell', 'user-command', 'update:search', 'search', 'search-apply', 'title-click'],
  data() {
    return { searchLocal: this.search, avatarBroken: false }
  },
  computed: {
    showAvatar() {
      return !!String(this.user?.avatarUrl || '').trim() && !this.avatarBroken
    },
    bellBadge() {
      const n = this.bellCount
      return n > 99 ? '99+' : String(n)
    }
  },
  watch: {
    search(v) {
      if (v !== this.searchLocal) this.searchLocal = v
    },
    'user.avatarUrl'() {
      this.avatarBroken = false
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

<style scoped>
.topbar-title {
  margin: 0;
  padding: 0;
  border: 0;
  background: transparent;
  font: inherit;
  font-size: 16px;
  font-weight: 600;
  color: var(--text);
  letter-spacing: -0.01em;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.topbar-side-icon {
  width: 16px;
  height: 16px;
  color: var(--cyan);
  flex: none;
}
</style>
