<template>
  <header class="inv-hero">
    <div class="inv-hero-main">
      <h1 class="inv-title">
        <span class="inv-title-plaque">项目价值分析</span>
        <span class="inv-title-sub">SAP 库存明细</span>
      </h1>
      <p class="inv-desc">
        支持在线维护或导出 Excel 维护；仅当月黄色列可修改。保存单条更新，提交全部全表更新。每人只见本人 MC/PC 相关库存与项目清单；仅管理员可在 Excel「项目清单」改黄列并随库存提交（不可新增项目行）。
      </p>
    </div>
    <div class="inv-hero-tags">
      <el-tag effect="plain" round>{{ mcScope }}</el-tag>
      <el-tag :type="editStatusType" effect="light" round>{{ editStatusLabel }}</el-tag>
      <el-tag v-if="versionNo" effect="plain" type="info" round>Version {{ versionNo }}</el-tag>
    </div>
  </header>
</template>

<script>
export default {
  name: 'InventoryEditHeader',
  props: {
    mcScope: { type: String, default: '' },
    editStatusType: { type: String, default: 'info' },
    editStatusLabel: { type: String, default: '' },
    versionNo: { type: String, default: '' }
  }
}
</script>

<style scoped>
.inv-hero {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 20px;
  padding: 18px 20px;
  border-radius: 14px;
  border: 1px solid rgba(64, 158, 255, 0.14);
  background: linear-gradient(135deg, rgba(255, 255, 255, 0.94), rgba(240, 247, 255, 0.88));
  box-shadow: 0 10px 28px rgba(40, 100, 140, 0.08), inset 0 1px 0 rgba(255, 255, 255, 0.95);
  flex-shrink: 0;
}

.inv-title {
  margin: 0 0 8px;
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 10px;
}

.inv-title-plaque {
  font-size: 24px;
  font-weight: 700;
  color: #1a4f7a;
}

.inv-title-sub {
  font-size: 18px;
  font-weight: 600;
  color: #4f6f8c;
}

.inv-desc {
  margin: 0;
  max-width: 920px;
  color: #5f758a;
  font-size: 13px;
  line-height: 1.65;
}

.inv-hero-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: flex-end;
  padding-top: 4px;
}

@media (max-width: 960px) {
  .inv-hero { flex-direction: column; }
  .inv-hero-tags { justify-content: flex-start; }
}
</style>
