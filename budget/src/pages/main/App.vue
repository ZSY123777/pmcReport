<template>
  <div class="main-app-shell">
    <router-view />
  </div>
</template>

<script>
export default {
  name: 'MainApp'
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

.main-app-shell {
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

.main-app-shell .fv-auth-shell-page,
.main-app-shell .fv-auth-shell,
.main-app-shell .fv-auth-shell-body {
  height: 100%;
  min-height: 0;
  overflow: hidden;
}

*::-webkit-scrollbar {
  width: 10px;
  height: 10px;
}

*::-webkit-scrollbar-track {
  background: #ebe4d6;
  border-radius: 5px;
}

*::-webkit-scrollbar-thumb {
  background: #c4bcb0;
  border-radius: 5px;
  border: 2px solid #ebe4d6;
}

*::-webkit-scrollbar-thumb:hover {
  background: #a67c52;
}

* {
  scrollbar-width: thin;
  scrollbar-color: #c4bcb0 #ebe4d6;
}
</style>
