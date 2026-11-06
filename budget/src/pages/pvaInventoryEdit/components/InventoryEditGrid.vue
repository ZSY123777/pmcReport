<template>
  <div v-loading="loading && !pageBusy" class="inv-grid-wrap">
    <table class="inv-grid">
      <thead>
        <tr>
          <th
            v-for="col in columns"
            :key="col.field"
            :class="cellClass(col, true)"
          >
            <PvaColumnHeaderFilter
              :column-field="col.field"
              :label="col.label"
              :filter-keys="filterKeysMap[col.field] || []"
              :selected-values="columnFilterSelection(col.field)"
              @filter-commit="onFilterCommit"
            />
          </th>
          <th v-if="canEdit" class="th-act sticky-right">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr
          v-for="row in rows"
          :key="row._key"
          :class="{ 'is-dirty': row._dirty, 'is-foreign-submit': row.foreignSubmit }"
        >
          <td
            v-for="col in columns"
            :key="col.field"
            :class="cellClass(col, false)"
            @click="canEdit && isEditableColumn(col.field) && !isSelectField(col.field) && $emit('begin-edit', row, col)"
          >
            <input
              v-if="isEditing(row, col)"
              ref="editInput"
              class="cell-input"
              :value="row[col.field] == null ? '' : row[col.field]"
              @input="$emit('edit-input', row, col, $event)"
              @blur="$emit('end-edit')"
              @keydown.enter.prevent="$emit('end-edit')"
              @click.stop
            />
            <select
              v-else-if="canEdit && isSelectField(col.field)"
              class="cell-native-select"
              :value="row[col.field] == null ? '' : row[col.field]"
              @change="onNativeSelectChange(row, col, $event)"
              @click.stop
            >
              <option value="">请选择</option>
              <option
                v-for="opt in optionsForField(col.field)"
                :key="opt"
                :value="opt"
              >
                {{ opt }}
              </option>
            </select>
            <span v-else class="cell-text" :title="cellTitle(row[col.field], col.field)">{{ formatCell(row[col.field], col.field) }}</span>
          </td>
          <td v-if="canEdit" class="td-act sticky-right">
            <el-button
              link
              type="primary"
              size="small"
              class="save-btn"
              :disabled="!row._dirty || row._saving"
              :loading="row._saving"
              @click="$emit('save', row)"
            >
              保存
            </el-button>
          </td>
        </tr>
        <tr v-if="!rows.length && !loading" class="empty-row">
          <td class="empty" :colspan="columns.length + (canEdit ? 1 : 0)">
            <div class="empty-box">
              <span class="empty-title">暂无数据</span>
              <span class="empty-hint">请切换版本或调整搜索条件后刷新</span>
            </div>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<script>
import { isEditableColumnField } from '../constants/editableColumns'
import { isSelectColumnField, optionsForField } from '../constants/fieldOptions'
import PvaColumnHeaderFilter from '../../pvaShared/PvaColumnHeaderFilter.vue'

export default {
  name: 'InventoryEditGrid',
  components: { PvaColumnHeaderFilter },
  props: {
    columns: { type: Array, default: () => [] },
    rows: { type: Array, default: () => [] },
    filterKeysMap: { type: Object, default: () => ({}) },
    columnFilters: { type: Object, default: () => ({}) },
    canEdit: { type: Boolean, default: false },
    editKey: { type: String, default: '' },
    loading: { type: Boolean, default: false },
    pageBusy: { type: Boolean, default: false }
  },
  emits: ['begin-edit', 'edit-input', 'select-input', 'end-edit', 'save', 'filter-commit'],
  methods: {
    columnFilterSelection(field) {
      if (!this.columnFilters || !Object.prototype.hasOwnProperty.call(this.columnFilters, field)) {
        return null
      }
      return this.columnFilters[field]
    },
    onFilterCommit(payload) {
      this.$emit('filter-commit', payload)
    },
    optionsForField,
    isSelectField(field) {
      return isSelectColumnField(field)
    },
    onNativeSelectChange(row, col, event) {
      this.$emit('select-input', row, col, event.target.value)
    },
    isEditableColumn(field) {
      return isEditableColumnField(field)
    },
    isStickyCol(field) {
      return field === 'Plant' || field === 'MaterialNo' || field === 'MaterialDesc'
        || field === 'MaterialCategory' || field === 'StorageLocation'
    },
    cellClass(col, isHeader) {
      const editable = this.isEditableColumn(col.field)
      const prefix = isHeader ? 'th' : 'td'
      return [
        `${prefix}-${col.field}`,
        {
          sticky: this.isStickyCol(col.field),
          editable,
          'col-editable': editable
        }
      ]
    },
    isEditing(row, col) {
      return this.editKey === `${row._key}:${col.field}`
    },
    cellTitle(v, field) {
      const text = this.formatCell(v, field)
      return text == null || text === '' ? '' : String(text)
    },
    formatCell(v, field) {
      if (field === 'LastSubmitTime' && v != null && v !== '') {
        const text = String(v)
        if (/^\d{4}-\d{2}-\d{2}T/.test(text)) {
          const d = new Date(text)
          if (!Number.isNaN(d.getTime())) {
            const pad = (n) => String(n).padStart(2, '0')
            return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
          }
        }
      }
      return v == null ? '' : v
    },
    focusEditInput() {
      this.$nextTick(() => {
        const el = this.$refs.editInput
        const input = Array.isArray(el) ? el[0] : el
        if (input) {
          input.focus()
          input.select()
        }
      })
    }
  }
}
</script>

<style scoped>
.inv-grid-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: #fff;
  border: 1px solid #dbe5ef;
  border-radius: 12px;
  box-shadow: 0 8px 24px rgba(31, 56, 88, 0.06), inset 0 1px 0 rgba(255, 255, 255, 0.9);
}

.inv-grid {
  border-collapse: separate;
  border-spacing: 0;
  width: max-content;
  min-width: 100%;
  font-size: 14px;
}

.inv-grid th,
.inv-grid td {
  border-bottom: 1px solid #edf2f7;
  border-right: 1px solid #f1f5f9;
  padding: 0 10px;
  height: 40px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  background: #fff;
}

.inv-grid thead th {
  position: sticky;
  top: 0;
  z-index: 3;
  background: linear-gradient(180deg, #f7fbff, #edf4fb);
  font-weight: 600;
  color: #35566f;
  text-align: left;
  box-shadow: 0 1px 0 #dbe5ef;
}

.inv-grid thead th.col-editable,
.inv-grid td.col-editable {
  background: #fffbe6;
  border-right-color: #ffe58f;
}

.inv-grid thead th.col-editable {
  background: linear-gradient(180deg, #fff9e6, #fff1b8);
  color: #874d00;
}

.inv-grid tbody tr:nth-child(even) td:not(.col-editable) {
  background: #fafcfe;
}

.inv-grid tbody tr:nth-child(even) td.col-editable {
  background: #fff8dc;
}

.th-Plant, .td-Plant { width: 64px; min-width: 64px; }
.th-MaterialNo, .td-MaterialNo { width: 108px; min-width: 108px; }
.th-MaterialDesc, .td-MaterialDesc { width: 200px; min-width: 200px; max-width: 280px; }
.th-MaterialCategory, .td-MaterialCategory { width: 88px; min-width: 88px; }
.th-StorageLocation, .td-StorageLocation { width: 68px; min-width: 68px; }
.th-StockQty, .td-StockQty { width: 88px; min-width: 88px; }
.th-GroupTotalAmt, .td-GroupTotalAmt { width: 100px; min-width: 100px; }
.th-ProjectName, .td-ProjectName { width: 180px; min-width: 180px; max-width: 320px; }
.th-MaterialBelong, .td-MaterialBelong,
.th-Advice, .td-Advice,
.th-SharedType, .td-SharedType { width: 96px; min-width: 96px; }
.th-Remark, .td-Remark,
.th-ConsumeRemark, .td-ConsumeRemark { width: 96px; min-width: 96px; max-width: 140px; }
.th-ConsumeRule, .td-ConsumeRule { width: 108px; min-width: 108px; }
.th-ProjectNo, .td-ProjectNo { width: 88px; min-width: 88px; }
.th-LastSubmitUser, .td-LastSubmitUser { width: 88px; min-width: 88px; }
.th-LastSubmitTime, .td-LastSubmitTime { width: 148px; min-width: 148px; }

.th-Plant.sticky, .td-Plant.sticky { position: sticky; left: 0; z-index: 2; }
.th-MaterialNo.sticky, .td-MaterialNo.sticky { position: sticky; left: 64px; z-index: 2; }
.th-MaterialDesc.sticky, .td-MaterialDesc.sticky { position: sticky; left: 172px; z-index: 2; }
.th-MaterialCategory.sticky, .td-MaterialCategory.sticky { position: sticky; left: 372px; z-index: 2; }
.th-StorageLocation.sticky, .td-StorageLocation.sticky { position: sticky; left: 460px; z-index: 2; }

.inv-grid thead .sticky:not(.col-editable) {
  z-index: 5;
  background: linear-gradient(180deg, #f7fbff, #edf4fb);
}

.inv-grid thead .sticky.col-editable {
  z-index: 5;
  background: linear-gradient(180deg, #fff9e6, #fff1b8);
}

.th-act, .td-act { width: 72px; min-width: 72px; max-width: 72px; text-align: center; }
.sticky-right { position: sticky; right: 0; z-index: 2; box-shadow: -4px 0 8px rgba(31, 56, 88, 0.04); }
.inv-grid thead .sticky-right {
  z-index: 5;
  background: linear-gradient(180deg, #f7fbff, #edf4fb);
}

.inv-grid tbody tr:hover td:not(.col-editable) { background: #f2f8ff; }
.inv-grid tbody tr:hover td.col-editable { background: #fff3bf; }

.is-dirty td.col-editable { background: #ffe58f !important; }
.is-dirty td:not(.col-editable) { background: #fff8e8 !important; }
.is-foreign-submit td.col-editable { background: #ffe7ba !important; }
.is-foreign-submit td:not(.col-editable) { background: #fff1e0 !important; }

.col-editable { cursor: text; }
.td-SharedType.col-editable,
.td-ConsumeRule.col-editable { cursor: pointer; }
.col-editable:hover { outline: 1px solid #fadb14; outline-offset: -1px; }

.cell-text { display: block; overflow: hidden; text-overflow: ellipsis; }

.cell-input {
  width: 100%;
  height: 32px;
  border: 1px solid #faad14;
  border-radius: 6px;
  padding: 0 8px;
  font: inherit;
  font-size: 14px;
  box-sizing: border-box;
  background: #fff;
  box-shadow: 0 0 0 2px rgba(250, 173, 20, 0.18);
}

.cell-native-select {
  width: 100%;
  height: 32px;
  border: 1px solid #d9d9d9;
  border-radius: 6px;
  padding: 0 8px;
  font: inherit;
  font-size: 14px;
  color: #1f2d3d;
  background: #fff;
  box-sizing: border-box;
  cursor: pointer;
}

.cell-native-select:focus {
  outline: none;
  border-color: #faad14;
  box-shadow: 0 0 0 2px rgba(250, 173, 20, 0.18);
}

.save-btn { padding: 0 4px; }

.empty-row .empty {
  height: 180px;
  text-align: center;
  background: #fafcfe !important;
}

.empty-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 24px;
}

.empty-title {
  font-size: 15px;
  font-weight: 600;
  color: #6b7f93;
}

.empty-hint {
  font-size: 12px;
  color: #a0aec0;
}
</style>
