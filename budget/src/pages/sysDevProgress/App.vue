<template>
  <div class="sdp-app-shell">
    <router-view />
  </div>
</template>

<script>
export default { name: 'SysDevProgressApp' }
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
html, body, #app {
  width: 100%; height: 100%; min-height: 0;
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f6f8fa; color: #1f2d38;
}
.sdp-app-shell { width: 100%; height: 100%; display: flex; flex-direction: column; min-height: 0; }
.sdp-app-shell .fv-auth-shell-page,
.sdp-app-shell .fv-auth-shell,
.sdp-app-shell .fv-auth-shell-body {
  height: 100%; min-height: 0;
}
</style>
