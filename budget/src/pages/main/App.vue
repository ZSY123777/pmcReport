<template>
  <router-view />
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
  height: 100%;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
  overflow-x: hidden;
  overflow-y: auto;
}

#app {
  width: 100%;
  min-height: 100%;
}

*::-webkit-scrollbar {
  width: 10px;
  height: 10px;
}

*::-webkit-scrollbar-track {
  background: #eef1f6;
  border-radius: 5px;
}

*::-webkit-scrollbar-thumb {
  background: #b0b8c4;
  border-radius: 5px;
  border: 2px solid #eef1f6;
}

*::-webkit-scrollbar-thumb:hover {
  background: #8a93a0;
}

* {
  scrollbar-width: thin;
  scrollbar-color: #b0b8c4 #eef1f6;
}
</style>
