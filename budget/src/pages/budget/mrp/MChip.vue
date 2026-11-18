<template>
  <span :class="'chip ' + tone"><slot /></span>
</template>

<script>
export default {
  name: 'MChip',
  props: {
    tone: { type: String, default: 'neutral' }
  }
}
</script>
