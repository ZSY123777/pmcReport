<template>
  <PvaProdDemandPlanHome />
</template>

<script>
/** 个人填写独立入口：仅在此启用 Univer 电子表格，不影响汇总页 / 主页 / 登录。 */
import PvaProdDemandPlanHome from '../pvaProdDemandPlan/views/Home.vue'

export default {
  name: 'PpHomePersonalEntry',
  components: { PvaProdDemandPlanHome },
  provide() {
    return {
      ppPageMode: 'personal',
      ppUseUniverSheet: true
    }
  }
}
</script>