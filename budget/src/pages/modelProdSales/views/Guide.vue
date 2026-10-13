<template>
  <div class="mps-guide-route">
    <OpsGuideDialog :section="section" />
  </div>
</template>

<script setup>
import { computed, onMounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import OpsGuideDialog from '../components/OpsGuideDialog.vue'

const route = useRoute()

const section = computed(() => {
  const q = route.query?.section
  if (typeof q === 'string' && q.trim()) return q.trim()
  const hash = String(route.hash || '').replace(/^#/, '').trim()
  return hash || 'g-flow'
})

function syncTitle() {
  document.title = '机种产销 · 操作说明'
}

onMounted(syncTitle)
watch(section, syncTitle)
</script>

<style scoped>
.mps-guide-route {
  width: 100%;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}
</style>
