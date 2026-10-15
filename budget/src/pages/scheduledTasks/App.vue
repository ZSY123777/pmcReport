<template>
  <div class="st-app-shell">
    <router-view />
  </div>
</template>

<script>
export default {
  name: 'ScheduledTasksApp',
  mounted() {
    document.documentElement.classList.add('ops-embed-root')
  },
  unmounted() {
    document.documentElement.classList.remove('ops-embed-root')
  }
}
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
html, body, #app {
  width: 100%;
  height: 100%;
  margin: 0;
  overflow: hidden;
}
.st-app-shell {
  flex: 1;
  min-width: 0;
  min-height: 0;
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
</style>
