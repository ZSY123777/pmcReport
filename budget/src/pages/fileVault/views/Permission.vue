<template>
  <div class="redirect-box">正在跳转到用户管理…</div>
</template>

<script setup>
import { onMounted } from 'vue'

onMounted(() => {
  window.location.replace('/userManage/?tab=accounts')
})
</script>

<style scoped>
.redirect-box {
  min-height: 40vh;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #64748b;
  font-size: 14px;
}
</style>
