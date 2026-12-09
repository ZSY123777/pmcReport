<template>
  <router-view />
</template>

<script>
import '@/styles/paper-warm-theme.css'

export default {
  name: 'ModelProdSalesFillApp'
}
</script>

<style>
* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

html,
body {
  width: 100%;
  height: 100%;
  overflow: hidden;
}

body {
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f5f0e6;
}

#app {
  width: 100%;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #f5f0e6;
  overflow: hidden;
}
</style>
