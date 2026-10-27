<template>
  <router-view />
</template>

<script>
if (typeof document !== 'undefined') {
  document.documentElement.classList.add('pp-app')
}

export default {
  name: 'PvaProdDemandPlanApp'
}
</script>

<style>
/*
 * 全员页和个人页共用这份文件，样式会进 chunk-common，每个页面都会加载。
 * 用 :where(html.pp-app) 限定，其它页面的 html/body/#app 不会被改成 height:100% + overflow:hidden。
 * :where 不提高优先级，避免盖过本页里 Element Plus 的内边距。
 */
:where(html.pp-app) * {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

:where(html.pp-app),
:where(html.pp-app) body {
  height: 100%;
  margin: 0;
}

:where(html.pp-app) body {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
}

:where(html.pp-app) #app {
  width: 100%;
  height: 100%;
  overflow: hidden;
}
</style>
