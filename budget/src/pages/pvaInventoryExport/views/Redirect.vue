<template>
  <p style="padding:24px;color:#5b7384;">正在跳转到 SAP 库存明细…</p>
</template>

<script>
export default {
  name: 'PvaInventoryExportRedirect',
  mounted() {
    window.location.replace('/pvaInventoryEdit/')
  }
}
</script>
