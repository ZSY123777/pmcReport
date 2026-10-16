<template>
  <header class="pva-edit-hero">
    <div class="pva-edit-hero__head">
      <div class="pva-edit-hero__left">
        <h1 class="pva-edit-hero__page">{{ pageTitle }}</h1>
        <PvaEditPageHelp :variant="variant" inline />
      </div>
      <div v-if="hasTags" class="pva-edit-hero__tags">
        <el-tag effect="plain" round>{{ mcScope }}</el-tag>
        <el-tag :type="editStatusType" effect="light" round>{{ editStatusLabel }}</el-tag>
        <el-tag v-if="versionNo" effect="plain" type="info" round>Version {{ versionNo }}</el-tag>
      </div>
    </div>
  </header>
</template>

<script>
import PvaEditPageHelp from './PvaEditPageHelp.vue'

export default {
  name: 'PvaEditPageHero',
  components: { PvaEditPageHelp },
  props: {
    pageTitle: { type: String, required: true },
    variant: { type: String, required: true },
    mcScope: { type: String, default: '' },
    editStatusType: { type: String, default: 'info' },
    editStatusLabel: { type: String, default: '' },
    versionNo: { type: String, default: '' }
  },
  computed: {
    hasTags() {
      return !!(this.mcScope || this.editStatusLabel || this.versionNo)
    }
  }
}
</script>

<style scoped>
.pva-edit-hero {
  flex-shrink: 0;
  padding: 14px 18px;
  border-radius: 12px;
  border: 1px solid #e4edf5;
  background: #fff;
  box-shadow: 0 1px 4px rgba(30, 60, 90, 0.06);
}

.pva-edit-hero__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.pva-edit-hero__left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  min-width: 0;
}

.pva-edit-hero__page {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  line-height: 1.3;
  color: #1e3a5f;
}

.pva-edit-hero__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: flex-end;
  padding-top: 2px;
}

@media (max-width: 960px) {
  .pva-edit-hero__tags {
    width: 100%;
    justify-content: flex-start;
  }
}
</style>
