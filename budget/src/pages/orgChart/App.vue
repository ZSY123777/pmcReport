<template>
  <div class="oc-app-shell">
    <router-view />
  </div>
</template>

<script>
export default { name: 'OrgChartApp' }
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
html, body, #app {
  width: 100%; height: 100%;
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f6f8fa; color: #1f2d38;
}
.oc-app-shell { width: 100%; height: 100%; display: flex; flex-direction: column; min-height: 0; }
/* iframe 内 100vh 不可靠（会退化成内容高度），这里显式撑满并让子级能拿到确定高度 */
html, body, #app { height: 100%; min-height: 0; }
</style>
