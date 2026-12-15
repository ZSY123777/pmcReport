<template>
  <MrpQueryHome view="result" title="运算结果与缺口" subtitle="按批次查看物料周度缺口与建议（默认仅缺口）" :gap-only-default="true" />
</template>
<script>
import MrpQueryHome from '../../pvaMrpShared/MrpQueryHome.vue'
export default { name: 'pvaMrpResultHome', components: { MrpQueryHome } }
</script>
