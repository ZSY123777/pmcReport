<template>
  <div class="mrp-wb">
    <div class="mrp-wb__inner">
      <header v-if="!hideHead" class="wb-head">
        <div class="wb-head__main">
          <p v-if="crumb && crumb !== title" class="wb-crumb">MRP管理 / {{ crumb }}</p>
          <h1 class="wb-head__title">{{ title }}</h1>
          <p v-if="desc" class="wb-head__desc" :title="desc">{{ desc }}</p>
        </div>
        <div class="wb-head__meta wb-head__meta--row">
          <slot name="header-extra" />
          <span class="wb-dot" :class="{ 'is-bad': !backendOk }">
            {{ backendOk ? '数据已更新' : '服务未连接' }}{{ updatedAt ? ` · ${updatedAt}` : '' }}
          </span>
        </div>
      </header>

      <slot name="alert" />

      <div v-if="ledger" class="wb-ledger" aria-label="计算链路">
        <span class="wb-ledger__step">期初库存</span>
        <span class="wb-ledger__arrow">→</span>
        <span class="wb-ledger__step">毛需求</span>
        <span class="wb-ledger__arrow">→</span>
        <span class="wb-ledger__step">供给</span>
        <span class="wb-ledger__arrow">→</span>
        <span class="wb-ledger__step">净需求 / 缺口</span>
      </div>

      <section v-if="$slots.filters || $slots.kpis" class="wb-panel">
        <div v-if="$slots.filters" class="wb-filter">
          <slot name="filters" />
        </div>
        <div v-if="$slots.kpis" class="wb-stats">
          <slot name="kpis" />
        </div>
      </section>

      <section v-if="$slots.default" class="wb-card wb-card--grow">
        <div v-if="$slots['table-bar']" class="wb-card__bar">
          <slot name="table-bar" />
        </div>
        <div class="wb-card__body">
          <slot />
        </div>
        <div v-if="$slots.footer" class="wb-card__foot">
          <slot name="footer" />
        </div>
      </section>

      <slot name="after" />
    </div>
  </div>
</template>

<script>
export default {
  name: 'MrpPageChrome',
  props: {
    title: { type: String, required: true },
    desc: { type: String, default: '' },
    crumb: { type: String, default: '' },
    backendOk: { type: Boolean, default: false },
    updatedAt: { type: String, default: '' },
    ledger: { type: Boolean, default: false },
    hideHead: { type: Boolean, default: false }
  }
}
</script>