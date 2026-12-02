<template>
  <div ref="shell" class="aps-embed">
    <div v-if="blockedHint" class="aps-embed-fallback">
      <p>嵌入页未加载（需在本浏览器已登录飞书，且对在线表有访问权限）。</p>
      <a v-if="sheetUrl" class="aps-embed-link" :href="sheetUrl" target="_blank" rel="noopener">新标签打开（推荐）</a>
    </div>

    <iframe
      ref="frame"
      :key="iframeSrc"
      class="aps-frame"
      :title="title"
      :src="iframeSrc"
      allow="clipboard-read; clipboard-write; fullscreen"
      referrerpolicy="strict-origin-when-cross-origin"
      @load="onLoad"
    />
    <!-- 坐标由飞书页内扩展实时发来，布局一变就更新，不写死 -->
    <div
      v-for="p in pads"
      :key="p.key"
      class="aps-pad"
      :style="padStyle(p)"
      title="筛选已锁定"
      @mousedown.prevent.stop
      @click.prevent.stop
      @dblclick.prevent.stop
      @contextmenu.prevent.stop
    />
  </div>
</template>

<script>
/**
 * 遮罩坐标不写死。飞书页里的扩展每次布局变化都重新量「筛选 / 采购」，
 * 用 postMessage 把实时矩形发过来，这里只负责跟着画。
 */
const MSG = 'aps-feishu-filter-lock'

export default {
  name: 'FeishuSheetEmbed',
  props: {
    sheetUrl: { type: String, required: true },
    reloadKey: { type: Number, default: 0 },
    title: { type: String, default: '到料计划 · 飞书在线表' },
    lockFilterView: { type: Boolean, default: true }
  },
  data () {
    return { blockedHint: false, pads: [] }
  },
    computed: {
    iframeSrc () {
      // 只保留飞书认的参数。多加 from、t 时，飞书会忽略 filter_view_id，打开的是未筛选的表。
      return String(this.sheetUrl || '').trim()
    }
  },
  watch: {
    sheetUrl () {
      this.blockedHint = false
    }
  },
  mounted () {
    this._onMsg = (e) => this.onFilterRects(e)
    window.addEventListener('message', this._onMsg)
  },
  beforeUnmount () {
    window.removeEventListener('message', this._onMsg)
  },
  methods: {
    padStyle (p) {
      return {
        left: p.left + 'px',
        top: p.top + 'px',
        width: p.width + 'px',
        height: p.height + 'px'
      }
    },
    onFilterRects (e) {
      const data = e.data
      if (!data || data.source !== MSG || !Array.isArray(data.rects)) return
      if (!/feishu\.cn|larksuite\.com$/.test(e.origin || '')) return
      const frame = this.$refs.frame
      if (frame && e.source && e.source !== frame.contentWindow) return
      this.pads = data.rects
        .filter(r => r && r.width >= 8 && r.height >= 8)
        .map(r => ({
          key: r.key,
          left: r.left,
          top: r.top,
          width: r.width,
          height: r.height
        }))
    },
    onLoad () {
      this.blockedHint = false
      this.pads = []
      this.$emit('load')
    }
  }
}
</script>

<style scoped>
.aps-embed {
  position: relative;
  flex: 1;
  min-height: 0;
  width: 100%;
  overflow: hidden;
  background: #fff;
}
.aps-frame {
  width: 100%;
  height: 100%;
  border: none;
  display: block;
}
.aps-pad {
  position: absolute;
  z-index: 5;
  cursor: not-allowed;
  background: transparent;
}
.aps-embed-fallback {
  position: absolute;
  inset: 0;
  z-index: 6;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 16px;
  text-align: center;
  font-size: 13px;
  color: #616161;
  background: rgba(255, 255, 255, 0.92);
}
.aps-embed-link {
  color: #1456f0;
  text-decoration: none;
}
.aps-embed-link:hover {
  text-decoration: underline;
}
</style>
