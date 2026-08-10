<template>
  <router-view />
</template>

<script>
export default {
  name: 'App'
}
</script>

<style>
* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

body {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
  overflow: hidden;
}

#app {
  width: 100%;
  height: 100vh;
}

/* 全局滚动条样式 - 更大更明显 */
/* Webkit 浏览器 (Chrome, Safari, Edge) */
*::-webkit-scrollbar {
  width: 12px;
  height: 12px;
}

*::-webkit-scrollbar-track {
  background: #f1f1f1;
  border-radius: 6px;
}

*::-webkit-scrollbar-thumb {
  background: #888;
  border-radius: 6px;
  border: 2px solid #f1f1f1;
}

*::-webkit-scrollbar-thumb:hover {
  background: #555;
}

/* Firefox */
* {
  scrollbar-width: thick;
  scrollbar-color: #888 #f1f1f1;
}

/* 全局表格字体样式 - 从 budget 页面抽取 */
/* 普通单元格字体样式 */
.table-cell-normal {
  font-size: 11px !important;
  color: #000000 !important;
  padding: 1px 6px !important;
}

/* 合计行字体样式 */
.table-cell-total {
  font-size: 14px !important;
  font-weight: bold !important;
  color: #000000 !important;
  padding: 1px 6px !important;
}

/* 合计行特定列（如"合计"文本）样式 */
.table-cell-total-label {
  font-size: 14px !important;
  font-weight: bold !important;
  color: #2e7d32 !important;
  padding: 1px 6px !important;
  text-align: center !important;
}
</style>
