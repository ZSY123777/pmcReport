<template>
  <div class="otp-root" />
</template>

<script setup>
import { onMounted } from 'vue'

onMounted(() => {
  const embed = window.location.search.includes('embed=1') ? '?embed=1' : ''
  window.location.replace('/outTH/' + embed)
})
</script>

<style scoped>
.otp-root { flex: 1; background: #f5f0e6; }
</style>
