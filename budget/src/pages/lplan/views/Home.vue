<template>
  <div></div>
</template>

<script setup>
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'

const router = useRouter()

onMounted(() => {
  // 重定向到 /lplan 统一页（默认基础数据）
  router.replace('/lplan?module=base')
})
</script>

<style scoped>
</style>
