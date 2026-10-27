<template>
  <router-view />
</template>

<script>
export default {
  name: 'PvaUploadApp'
}
</script>

<style>
* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

/*
 * 本页样式打进 pvaUpload.css，排在 chunk-common 之后。
 * 投产需求页和本页共用 chunk-common，里面有 html/body/#app { height:100%; overflow:hidden }，
 * 会把本页裁成一屏。这里把文档滚动收回来，不依赖 Home.vue。
 */
html,
body {
  height: auto;
  min-height: 100%;
  overflow: auto;
}

body {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
}

#app {
  width: 100%;
  height: auto;
  min-height: 100%;
  overflow: visible;
}
</style>
