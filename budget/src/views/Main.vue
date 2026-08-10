<template>
  <div class="main-page">
    <div class="main-card">
      <h2 class="title">总项目管理中心</h2>
      <p class="subtitle">点击按钮将在新标签页打开对应模块</p>
      <div class="button-grid">
        <el-button
          v-for="item in routeButtons"
          :key="item.path"
          type="primary"
          plain
          class="route-btn"
          @click="openRouteInNewTab(item.path)"
        >
          {{ item.label }}
        </el-button>
      </div>
    </div>
  </div>
</template>

<script>
export default {
  name: 'Main',
  data() {
    return {
      routeButtons: [
        { label: '预算总览', path: '/budget' },
        { label: 'LPlan', path: '/lplan' },
        { label: 'Demand Plan', path: '/demandPlan' },
        { label: '外发泰国-台账', path: '/outTH' },
        { label: 'Order', path: '/order' },
        { label: 'Allocate', path: '/allocate' },
        { label: '瓶颈集成(6.24)', path: '/bottleneck' },
        { label: 'BOM Calc', path: '/bomCalc' },
        { label: 'Material Cost', path: '/materialCost' },
        { label: '宏 Excel 版本库', path: '/scriptVault' }
      ]
    }
  },
  methods: {
    openRouteInNewTab(path) {
      const { href } = this.$router.resolve(path)
      window.open(href, '_blank')
    }
  }
}
</script>

<style scoped>
.main-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f5f7fa;
  padding: 24px;
}

.main-card {
  width: 100%;
  max-width: 900px;
  background: #fff;
  border-radius: 10px;
  padding: 28px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.08);
}

.title {
  margin: 0;
  font-size: 24px;
  color: #303133;
}

.subtitle {
  margin: 8px 0 20px;
  color: #606266;
}

.button-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
  gap: 12px;
}

.route-btn {
  width: 100%;
}
</style>
