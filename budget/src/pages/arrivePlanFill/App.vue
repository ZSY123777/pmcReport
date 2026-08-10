<template>
  <router-view />
</template>

<script>
import '@/styles/paper-warm-theme.css'

export default {
  name: 'ArrivePlanFillApp'
}
</script>

<style>
* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

body {
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f5f0e6;
}

#app {
  width: 100%;
  min-height: 100vh;
  background: #f5f0e6;
}
</style>
