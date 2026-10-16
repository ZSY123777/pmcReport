<template>
  <router-view />
</template>

<script>
export default {
  name: 'AgentCommandApp',
  mounted() {
    document.documentElement.classList.add('ops-embed-root')
  },
  unmounted() {
    document.documentElement.classList.remove('ops-embed-root')
  }
}
</script>

<style>
html,
body,
#app {
  width: 100%;
  height: 100%;
  margin: 0;
}
</style>
