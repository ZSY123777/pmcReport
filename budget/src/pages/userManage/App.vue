<template>
  <div class="um-app-shell">
    <router-view />
  </div>
</template>

<script>
export default {
  name: 'UserManageApp'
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
  max-width: 100%;
  margin: 0;
  overflow: hidden;
  height: 100%;
}

body {
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f5f0e6;
  color: #2c2820;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}

#app {
  width: 100%;
  max-width: 100%;
  height: 100%;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.um-app-shell {
  flex: 1;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 100%;
  min-width: 0;
  min-height: 0;
  height: 100%;
  overflow: hidden;
}

.um-app-shell .fv-auth-shell-page,
.um-app-shell .fv-auth-shell,
.um-app-shell .fv-auth-shell-body {
  height: 100%;
  min-height: 0;
  overflow: hidden;
}

.el-select__popper.el-popper {
  --el-color-primary: #b8956a;
}
</style>
