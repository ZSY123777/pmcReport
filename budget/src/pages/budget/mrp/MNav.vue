<template>
  <aside class="side">
    <img v-if="false" alt="" />
    <!-- reference.html MNav 原样结构；主页嵌入时沿用 Main 现有侧栏，本组件供对照/复用 -->
    <div class="side-brand">
      <span class="side-mark"><MIcon name="boxes" :size="17" :stroke="1.6" /></span>
      <div>
        <div class="side-brand-name">物料组管理系统</div>
        <div class="side-brand-sub">MATERIAL PLANNING</div>
      </div>
    </div>
    <div class="side-search">
      <MIcon name="search" :size="13" />
      <span>搜索菜单</span>
    </div>
    <nav class="nav" style="flex: 1; min-height: 0; overflow: hidden; position: relative">
      <div>
        <div v-for="item in nav" :key="item.label">
          <div class="nav-row" :class="{ 'is-active': item.active }">
            <span style="display: flex" :style="{ opacity: item.active ? 1 : 0.72 }"><MIcon :name="item.icon || 'dot'" :size="16" /></span>
            <span class="nav-label">{{ item.label }}</span>
            <span v-if="item.children" class="nav-chev"><MIcon :name="item.open ? 'chevDown' : 'chevRight'" :size="12" /></span>
          </div>
        </div>
      </div>
      <div style="position: absolute; left: 0; right: 0; bottom: 0; height: 46px; background: linear-gradient(180deg, rgba(32,70,83,0), rgba(32,70,83,.72))" />
    </nav>
    <div class="side-foot">
      <span class="live-dot" />
      <span>SAP 同步 08:30</span>
    </div>
    <div class="side-collapse"><MIcon name="chevLeft" :size="13" /></div>
  </aside>
</template>

<script>
import MIcon from './MIcon.vue'

export default {
  name: 'MNav',
  components: { MIcon },
  props: {
    nav: { type: Array, default: () => [] },
    active: { type: String, default: '' }
  }
}
</script>
