<template>
  <div class="mc-app-shell">
    <router-view />
  </div>
</template>

<script>
export default { name: 'MenuConfigApp' }
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
html, body {
  width: 100%; height: 100%;
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f5f7f9; color: #1f2d38;
}
#app { width: 100%; height: 100%; }
.mc-app-shell { width: 100%; height: 100%; }
</style>