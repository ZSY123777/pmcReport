<template>
  <div class="sr-app-shell">
    <router-view />
  </div>
</template>

<script>
export default { name: 'SysRecordsApp' }
</script>

<style>
@import url('https://fonts.googleapis.com/css2?family=IBM+Plex+Mono:wght@400;500&family=IBM+Plex+Sans:wght@400;500;600;700&display=swap');

* { margin: 0; padding: 0; box-sizing: border-box; }
html, body {
  width: 100%; height: 100%; overflow: hidden;
  font-family: 'IBM Plex Sans', 'Noto Sans SC', 'PingFang SC', 'Segoe UI', sans-serif;
  background: #07111f;
  color: #dceaf6;
}
#app { width: 100%; height: 100%; display: flex; flex-direction: column; overflow: hidden; }
.sr-app-shell {
  flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden;
}
.sr-app-shell .fv-auth-shell-page,
.sr-app-shell .fv-auth-shell,
.sr-app-shell .fv-auth-shell-body {
  height: 100%; min-height: 0; overflow: hidden;
  background: transparent !important;
}
.sr-app-shell .page-header { display: none !important; }
</style>
