<template>
  <router-view />
</template>

<script>
export default {
  name: 'FileVaultApp'
}
</script>

<style>
* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

body {
  font-family: "Microsoft YaHei", "PingFang SC", -apple-system, BlinkMacSystemFont, sans-serif;
  background: linear-gradient(165deg, #eef4ff 0%, #f7fbff 42%, #f0f2f5 100%);
}

#app {
  width: 100%;
  min-height: 100vh;
}
</style>
