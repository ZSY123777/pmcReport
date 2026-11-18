<template>
  <svg
    viewBox="0 0 24 24"
    :width="size"
    :height="size"
    fill="none"
    stroke="currentColor"
    :stroke-width="stroke"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    v-html="inner"
  />
</template>

<script>
import { MRP_ICON_PATHS } from './mrpIconPaths.js'

export default {
  name: 'MIcon',
  props: {
    name: { type: String, default: 'dot' },
    size: { type: [Number, String], default: 16 },
    stroke: { type: [Number, String], default: 1.5 }
  },
  computed: {
    inner() {
      return MRP_ICON_PATHS[this.name] || MRP_ICON_PATHS.dot
    }
  }
}
</script>
