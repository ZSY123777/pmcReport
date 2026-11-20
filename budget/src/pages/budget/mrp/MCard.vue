<template>
  <section :class="cardClass" :style="style">
    <header v-if="title" class="card-hd">
      <div class="card-title">
        <span>{{ title }}</span>
        <span v-if="count" class="card-count">{{ count }}</span>
      </div>
      <button
        v-if="action"
        type="button"
        class="card-action"
        @click="$emit('action')"
      >
        {{ action }}<MIcon name="chevRight" :size="11" />
      </button>
    </header>
    <div :class="'card-bd ' + (bodyClass || '')"><slot /></div>
    <div v-if="$slots.foot || foot" class="card-foot"><slot name="foot">{{ foot }}</slot></div>
  </section>
</template>

<script>
import MIcon from './MIcon.vue'

export default {
  name: 'MCard',
  components: { MIcon },
  props: {
    title: { type: String, default: '' },
    count: { type: String, default: '' },
    action: { type: String, default: '' },
    foot: { type: String, default: '' },
    bodyClass: { type: String, default: '' },
    className: { type: String, default: '' },
    style: { type: Object, default: null }
  },
  computed: {
    cardClass() {
      return 'card ' + (this.className || '')
    }
  },
  emits: ['action']
}
</script>
