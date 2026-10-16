<template>
  <PvaEditPageHero
    page-title="OPO 明细"
    variant="opo"
    :mc-scope="mcScope"
    :edit-status-type="editStatusType"
    :edit-status-label="editStatusLabel"
    :version-no="versionNo"
  />
</template>

<script>
import PvaEditPageHero from '../../pvaShared/PvaEditPageHero.vue'

export default {
  name: 'InventoryEditHeader',
  components: { PvaEditPageHero },
  props: {
    mcScope: { type: String, default: '' },
    editStatusType: { type: String, default: 'info' },
    editStatusLabel: { type: String, default: '' },
    versionNo: { type: String, default: '' }
  }
}
</script>
