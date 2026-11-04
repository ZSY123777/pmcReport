<template>
  <div class="pva-dashboard-shell">
    <router-view />
  </div>
</template>

<script>
export default { name: 'PvaDashboardApp' }
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
.pva-dashboard-shell {
  width: 100%;
  height: 100%;
  min-height: 0;
  overflow: hidden;
  background: linear-gradient(180deg, #dceef8 0%, #d0e8f6 45%, #c8e4f4 100%);
}
</style>
