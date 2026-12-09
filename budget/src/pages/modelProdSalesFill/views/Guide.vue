<template>
  <div class="mps-guide-route">
    <OpsGuideDialog
      :model-value="visible"
      standalone
      :section="section"
      @update:model-value="onDialogVisible"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import OpsGuideDialog from '../components/OpsGuideDialog.vue'

const route = useRoute()
const router = useRouter()
const visible = ref(true)

const section = computed(() => {
  const q = route.query?.section
  if (typeof q === 'string' && q.trim()) return q.trim()
  const hash = String(route.hash || '').replace(/^#/, '').trim()
  return hash || 'g-fill'
})

function syncTitle() {
  document.title = '机种产销 · 逻辑说明'
}

function onDialogVisible(v) {
  visible.value = !!v
  if (v) return
  // 从主站 window.open 打开：关标签；同页打开则回主页，避免空白
  if (window.opener && !window.opener.closed) {
    window.close()
    return
  }
  router.replace({ path: '/modelProdSales/fill' }).catch(() => {
    visible.value = true
  })
}

onMounted(() => {
  syncTitle()
  visible.value = true
})
watch(section, syncTitle)
</script>

<style scoped>
.mps-guide-route {
  width: 100%;
  height: 100%;
  min-height: 0;
  overflow: hidden;
  background: #f5f0e6;
}
</style>
