<template>
  <p class="redirect-msg">正在跳转到 SAP 库存明细 · 项目清单…</p>
</template>

<script>
export default {
  name: 'PvaProjectListRedirect',
  mounted() {
    window.location.replace('/pvaInventoryEdit/?tab=projects')
  }
}
</script>

<style scoped>
.redirect-msg {
  padding: 24px;
  color: #5b7384;
  font-size: 14px;
}
</style>
