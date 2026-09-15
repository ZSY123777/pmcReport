<template>
  <div class="out-th-app-shell">
    <router-view />
  </div>
</template>

<script>
export default {
  name: 'OutTHApp'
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

/* 保证子页面（含 el-tabs）在主轴上拉满宽度，避免右侧大块留白 */
.out-th-app-shell {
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

/* 登录壳占满视口剩余高度，避免 100vh 叠在顶栏之上导致整页溢出 */
.out-th-app-shell .fv-auth-shell-page,
.out-th-app-shell .fv-auth-shell,
.out-th-app-shell .fv-auth-shell-body {
  height: 100%;
  min-height: 0;
  overflow: hidden;
}

/* 日期选择器主色对齐纸金（出苏州日期范围） */
.el-picker-panel,
.el-date-picker,
.el-select__popper.el-popper {
  --el-datepicker-active-color: #b8956a;
  --el-datepicker-hover-text-color: #a67c52;
  --el-color-primary: #b8956a;
}
</style>
