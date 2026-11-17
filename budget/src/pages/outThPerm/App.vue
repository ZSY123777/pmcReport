<template>
  <div class="otp-app-shell">
    <router-view />
  </div>
</template>

<script>
export default { name: 'OutThPermApp' }
</script>

<style>
* { margin: 0; padding: 0; box-sizing: border-box; }
html, body {
  width: 100%; height: 100%; overflow: hidden;
  font-family: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  background: #f5f0e6; color: #2c2820;
}
#app { width: 100%; height: 100%; display: flex; flex-direction: column; overflow: hidden; }
.otp-app-shell {
  flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden;
}
.otp-app-shell .fv-auth-shell-page,
.otp-app-shell .fv-auth-shell,
.otp-app-shell .fv-auth-shell-body {
  height: 100%; min-height: 0; overflow: hidden;
}
</style>
