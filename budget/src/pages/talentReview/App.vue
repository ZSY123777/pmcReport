<template>
  <div class="tr-app-shell">
    <router-view />
  </div>
</template>

<script>
export default { name: 'TalentReviewApp' }
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
html, body, #app {
  width: 100%; height: 100%;
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f6f8fa; color: #1f2d38;
}
.tr-app-shell { width: 100%; height: 100%; display: flex; flex-direction: column; min-height: 0; }
</style>
