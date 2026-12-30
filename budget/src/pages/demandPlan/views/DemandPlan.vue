<template>
  <div
    class="lplan-container"
    v-loading="demandPlanUiLock"
    element-loading-text="处理中..."
    element-loading-background="rgba(0, 0, 0, 0.45)">
    <!-- 顶部工具栏 -->
    <div class="top-toolbar">
      <div class="toolbar-content">
        <div class="toolbar-section">
          <span class="label">月份范围：</span>
          <el-date-picker
            v-model="queryYear"
            type="monthrange"
            size="small"
            format="YYYY/MM"
            value-format="YYYY-MM"
            start-placeholder="开始月份"
            end-placeholder="结束月份"
            style="width: 220px;"
            @change="handleYearChange"
            clearable>
          </el-date-picker>
        </div>

        <div class="toolbar-buttons-right">
          <el-button type="primary" size="small" @click="handleQueryClick" class="query-trigger-btn ant-btn-query">
            <el-icon><Search /></el-icon>
            查询
          </el-button>
          <el-button type="info" size="small" @click="clearAllTabFilters" class="ant-btn-clear">
            清除筛选
          </el-button>
          <el-button
            v-if="activeTab === 'detail' || activeTab === 'betaRamp'"
            size="small"
            class="detail-freeze-toggle-btn ant-btn-freeze"
            type="warning"
            @click="toggleDetailFreeze">
            冻结列
          </el-button>
          <el-button
            v-if="activeTab === 'detail' || activeTab === 'betaRamp'"
            size="small"
            class="detail-note-entry-btn ant-btn-note"
            type="success"
            @click="openDetailCellNoteDialog">
            单元格备注
          </el-button>
          <el-button type="danger" size="small" @click="openImportEntryDialog" class="ant-btn-import">
            <el-icon><Upload /></el-icon>
            导入数据
          </el-button>
          <el-button type="primary" size="small" @click="exportCurrentTabData" class="export-data-btn ant-btn-export">
            <el-icon><Download /></el-icon>
            导出数据
          </el-button>
        </div>
      </div>
    </div>

    <!-- 切片器面板：根据当前 Tab 显示对应切片器 -->
    <div class="slicer-panel" v-if="activeTab === 'detail'">
      <div
        v-for="field in DETAIL_SLICER_FIELDS"
        :key="field.key"
        class="slicer-group"
        :class="{ 'slicer-active': isDetailSlicerActive(field.key) }">
        <div class="slicer-header">
          <span class="slicer-title">{{ field.label }}</span>
          <span class="slicer-header-icons">
            <span
              v-if="isDetailSlicerActive(field.key)"
              class="slicer-clear-icon"
              title="清除筛选"
              @click.stop="clearDetailSlicer(field.key)">✕</span>
            <span class="slicer-icon">≡</span>
            <span class="slicer-icon">▼</span>
          </span>
        </div>
        <div class="slicer-items" :style="{ 'grid-template-columns': `repeat(${getSlicerColsFor2Rows(detailSlicerOptions[field.key])}, 1fr)` }">
          <button
            v-for="opt in (detailSlicerOptions[field.key] || [])"
            :key="opt"
            class="slicer-btn"
            :class="{ active: !isDetailSlicerActive(field.key) || detailSlicerSelections[field.key].has(opt) }"
            @click="toggleDetailSlicerItem(field.key, opt)">
            {{ opt }}
          </button>
        </div>
      </div>
    </div>
    <div class="slicer-panel" v-if="activeTab === 'summaryIrrelevant'">
      <div
        v-for="field in DETAIL_SLICER_FIELDS"
        :key="field.key"
        class="slicer-group"
        :class="{ 'slicer-active': isDetailSlicerActive(field.key) }">
        <div class="slicer-header">
          <span class="slicer-title">{{ field.label }}</span>
          <span class="slicer-header-icons">
            <span
              v-if="isDetailSlicerActive(field.key)"
              class="slicer-clear-icon"
              title="清除筛选"
              @click.stop="clearDetailSlicer(field.key)">✕</span>
            <span class="slicer-icon">≡</span>
            <span class="slicer-icon">▼</span>
          </span>
        </div>
        <div class="slicer-items" :style="{ 'grid-template-columns': `repeat(${getSlicerColsFor2Rows(detailSlicerOptions[field.key])}, 1fr)` }">
          <button
            v-for="opt in (detailSlicerOptions[field.key] || [])"
            :key="opt"
            class="slicer-btn"
            :class="{ active: !isDetailSlicerActive(field.key) || detailSlicerSelections[field.key].has(opt) }"
            @click="toggleDetailSlicerItem(field.key, opt)">
            {{ opt }}
          </button>
        </div>
      </div>
    </div>
    <div class="slicer-panel" v-if="activeTab === 'summary'">
      <div
        v-for="field in WEEKLY_SLICER_FIELDS"
        :key="field.key"
        class="slicer-group"
        :class="{ 'slicer-active': isWeeklySlicerActive(field.key) }">
        <div class="slicer-header">
          <span class="slicer-title">{{ field.label }}</span>
          <span class="slicer-header-icons">
            <span
              v-if="isWeeklySlicerActive(field.key)"
              class="slicer-clear-icon"
              title="清除筛选"
              @click.stop="clearWeeklySlicer(field.key)">✕</span>
            <span class="slicer-icon">≡</span>
            <span class="slicer-icon">▼</span>
          </span>
        </div>
        <div class="slicer-items" :style="{ 'grid-template-columns': `repeat(${getSlicerColsFor2Rows(weeklySlicerOptions[field.key])}, 1fr)` }">
          <button
            v-for="opt in (weeklySlicerOptions[field.key] || [])"
            :key="opt"
            class="slicer-btn"
            :class="{ active: !isWeeklySlicerActive(field.key) || weeklySlicerSelections[field.key].has(opt) }"
            @click="toggleWeeklySlicerItem(field.key, opt)">
            {{ opt }}
          </button>
        </div>
      </div>
    </div>
    <div class="slicer-panel" v-if="activeTab === 'summaryMonthly'">
      <div
        v-for="field in MONTHLY_SLICER_FIELDS"
        :key="field.key"
        class="slicer-group"
        :class="{ 'slicer-active': isMonthlySlicerActive(field.key) }">
        <div class="slicer-header">
          <span class="slicer-title">{{ field.label }}</span>
          <span class="slicer-header-icons">
            <span
              v-if="isMonthlySlicerActive(field.key)"
              class="slicer-clear-icon"
              title="清除筛选"
              @click.stop="clearMonthlySlicer(field.key)">✕</span>
            <span class="slicer-icon">≡</span>
            <span class="slicer-icon">▼</span>
          </span>
        </div>
        <div class="slicer-items" :style="{ 'grid-template-columns': `repeat(${getSlicerColsFor2Rows(monthlySlicerOptions[field.key])}, 1fr)` }">
          <button
            v-for="opt in (monthlySlicerOptions[field.key] || [])"
            :key="opt"
            class="slicer-btn"
            :class="{ active: !isMonthlySlicerActive(field.key) || monthlySlicerSelections[field.key].has(opt) }"
            @click="toggleMonthlySlicerItem(field.key, opt)">
            {{ opt }}
          </button>
        </div>
      </div>
    </div>

    <div class="slicer-panel" v-if="activeTab === 'betaRamp'">
      <div
        v-for="field in BETA_RAMP_SLICER_FIELDS"
        :key="field.key"
        class="slicer-group"
        :class="{ 'slicer-active': isBetaRampSlicerActive(field.key) }">
        <div class="slicer-header">
          <span class="slicer-title">{{ field.label }}</span>
          <span class="slicer-header-icons">
            <span
              v-if="isBetaRampSlicerActive(field.key)"
              class="slicer-clear-icon"
              title="清除筛选"
              @click.stop="clearBetaRampSlicer(field.key)">✕</span>
            <span class="slicer-icon">≡</span>
            <span class="slicer-icon">▼</span>
          </span>
        </div>
        <div class="slicer-items" :style="{ 'grid-template-columns': `repeat(${getSlicerColsFor2Rows(betaRampSlicerOptions[field.key])}, 1fr)` }">
          <button
            v-for="opt in (betaRampSlicerOptions[field.key] || [])"
            :key="opt"
            class="slicer-btn"
            :class="{ active: !isBetaRampSlicerActive(field.key) || betaRampSlicerSelections[field.key].has(opt) }"
            @click="toggleBetaRampSlicerItem(field.key, opt)">
            {{ opt }}
          </button>
        </div>
      </div>
    </div>
    <div class="slicer-panel" v-if="activeTab === 'yield'">
      <div
        v-for="field in YIELD_SLICER_FIELDS"
        :key="field.key"
        class="slicer-group"
        :class="{ 'slicer-active': isYieldSlicerActive(field.key) }">
        <div class="slicer-header">
          <span class="slicer-title">{{ field.label }}</span>
          <span class="slicer-header-icons">
            <span
              v-if="isYieldSlicerActive(field.key)"
              class="slicer-clear-icon"
              title="清除筛选"
              @click.stop="clearYieldSlicer(field.key)">✕</span>
            <span class="slicer-icon">≡</span>
            <span class="slicer-icon">▼</span>
          </span>
        </div>
        <div class="slicer-items" :style="{ 'grid-template-columns': `repeat(${getSlicerColsFor2Rows(yieldSlicerOptions[field.key])}, 1fr)` }">
          <button
            v-for="opt in (yieldSlicerOptions[field.key] || [])"
            :key="opt"
            class="slicer-btn"
            :class="{ active: !isYieldSlicerActive(field.key) || yieldSlicerSelections[field.key].has(opt) }"
            @click="toggleYieldSlicerItem(field.key, opt)">
            {{ opt }}
          </button>
        </div>
      </div>
    </div>

    <!-- Tab：投产明细、Beta~Ramp 项目、汇总、良率、总结 -->
    <el-tabs ref="demandPlanTabsRef" v-model="activeTab" class="demand-plan-tabs" @tab-change="handleTabChange">
      <el-tab-pane label="投产明细" name="detail" :key="'tab-detail'">
        <div class="table-container" data-tab="detail" v-if="activeTab === 'detail'">
          <div class="excel-editor-container detail-excel-editor">
            <div
              class="excel-table-wrapper detail-excel-wrapper"
              ref="detailTableWrapper"
              tabindex="-1"
              @scroll="onDetailWrapperScroll"
              @keydown="handleDetailTableKeyDown">
              <table class="excel-table" cellspacing="0" cellpadding="0">
                <thead>
                  <tr>
                    <th class="row-header" :style="getDetailRowHeaderStickyStyle(true)">序号</th>
                    <th class="change-data-yield-match-header" :style="getDetailYieldMatchHeaderStyle()">
                      <span class="excel-th-label">良率匹配</span>
                    </th>
                    <th
                      v-for="col in DETAIL_TABLE_DIMENSION_COLS"
                      :key="`detail-excel-dim-${col.prop}`"
                      :style="getDetailHeaderCellStyle(col)">
                      <div class="excel-th-with-filter detail-col-header" @click="handleHeaderClickSort({ property: col.prop })">
                        <span class="excel-th-label detail-col-header-label">{{ col.label }}</span>
                        <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder(col.prop) || 'none'}`">
                          <span class="sort-arrow up">▲</span>
                          <span class="sort-arrow down">▼</span>
                        </span>
                        <el-popover
                          :ref="(el) => setDetailFilterPopoverRef(col.prop, el)"
                          placement="bottom-end"
                          :width="280"
                          trigger="click"
                          :focus-on-show="true"
                          @show="onDetailFilterPopoverShow(col.prop)">
                          <template #reference>
                            <span
                              class="excel-th-filter-trigger"
                              :class="{ 'is-active': isDetailHeaderFilterActive(col.prop) }"
                              @click.stop>
                              <el-icon><Filter /></el-icon>
                            </span>
                          </template>
                          <div class="detail-header-filter-panel" @mousedown.stop>
                            <el-input
                              v-model="detailFilterSearch"
                              size="small"
                              clearable
                              placeholder="搜索值"
                              class="detail-header-filter-search"
                            />
                            <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                              <el-button
                                size="small"
                                :type="isDetailFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                                :link="!isDetailFilterDraftAllSelected(col.prop)"
                                @mousedown.prevent
                                @click.stop.prevent="toggleDetailFilterDraft(col.prop)"
                              >全选</el-button>
                            </div>
                            <div class="detail-header-filter-list">
                              <el-checkbox-group
                                v-model="detailFilterDraftAsArray"
                                @change="onDetailHeaderCheckboxChange(col.prop)">
                                <div
                                  v-for="opt in detailFilterVisibleOptions"
                                  :key="String(opt)"
                                  class="detail-header-filter-row">
                                  <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                                </div>
                              </el-checkbox-group>
                            </div>
                          </div>
                        </el-popover>
                      </div>
                      <span
                        class="excel-col-resizer"
                        @mousedown.stop.prevent="startDetailHeaderResize(col.prop, $event)"
                        @click.stop.prevent
                      ></span>
                    </th>
                    <th
                      class="detail-excel-metric-header"
                      :style="{ width: getDetailExtraColumnWidth('__row_total', 100) + 'px' }"
                      @click="handleHeaderClickSort({ property: '__row_total' })">
                      汇总
                      <span
                        class="excel-col-resizer"
                        @mousedown.stop.prevent="startDetailHeaderResize('__row_total', $event)"
                        @click.stop.prevent
                      ></span>
                    </th>
                    <th
                      v-for="date in CHANGE_DATA_DATE_LABELS"
                      :key="`detail-excel-date-${date}`"
                      class="detail-excel-metric-header"
                      :style="{ width: getDetailExtraColumnWidth(date, 72) + 'px', background: getDetailWeeklyHeaderBg(date) }"
                      @click="handleHeaderClickSort({ property: date })">
                      {{ getDateColumnDisplayLabel(date) }}
                      <span
                        class="excel-col-resizer"
                        @mousedown.stop.prevent="startDetailHeaderResize(date, $event)"
                        @click.stop.prevent
                      ></span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="(row, rowIndex) in detailDisplay"
                    :key="`detail-excel-row-${rowIndex}`"
                    :class="{ 'plan-output-row': isRowItemPlanOutput(row) }">
                    <td class="row-header" :style="getDetailRowHeaderStickyStyle(false)">
                      <span class="row-number">{{ (detailPageNum - 1) * detailPageSize + rowIndex + 1 }}</span>
                    </td>
                    <td
                      class="change-data-yield-match-cell"
                      :class="{
                        'is-yield-matched': isChangeDataRowYieldMatched(row),
                        'is-yield-unmatched': getChangeDataYieldMatchDisplayText(row) === '否'
                      }"
                      :style="getDetailYieldMatchCellStickyStyle()"
                      @mousedown.stop
                      @click.stop>
                      <div class="cell-content">{{ getChangeDataYieldMatchDisplayText(row) }}</div>
                    </td>
                    <template v-for="(col, colIndex) in (DETAIL_TABLE_DIMENSION_COLS || []).filter(Boolean)" :key="`detail-excel-cell-wrap-${rowIndex}-${col?.prop || colIndex}`">
                      <td
                        v-if="isDetailMergeColumn(col?.prop) && getDetailMergeRowspan(rowIndex) > 0"
                        :key="`detail-excel-cell-merge-${rowIndex}-${col?.prop || colIndex}`"
                        class="detail-merge-dim-cell detail-tooltip-cell"
                        :rowspan="getDetailMergeRowspan(rowIndex)"
                        :data-tooltip="getDetailCellNoteTooltip(row, col?.prop)"
                        :data-detail-row="rowIndex"
                        :data-detail-col="colIndex"
                        :style="getDetailDataCellStyle(colIndex)"
                        :class="{ selected: isDetailCellInSelection(rowIndex, colIndex) }"
                        @mousedown="onDetailCellMouseDown($event, rowIndex, colIndex)"
                        @mouseenter="onDetailCellMouseEnter($event, rowIndex, colIndex)"
                        @mouseleave="onDetailCellMouseLeave"
                        @click="onDetailCellClick($event, rowIndex, colIndex)"
                        @dblclick.stop="onDetailCellDblClick($event, rowIndex, colIndex)">
                        <span v-if="hasDetailCellNote(row, col?.prop)" class="detail-note-marker"></span>
                        <div class="cell-content">
                          <button
                            v-if="isProjectLinkColumn(col?.prop)"
                            type="button"
                            class="project-link-cell-btn"
                            @click.stop.prevent="openChangeDataDialogByProject(row, col?.prop)">
                            {{ formatValue(col?.prop, row[col?.prop]) }}
                          </button>
                          <template v-else>{{ formatValue(col?.prop, row[col?.prop]) }}</template>
                        </div>
                      </td>
                      <td
                        v-else-if="!isDetailMergeColumn(col?.prop)"
                        :key="`detail-excel-cell-normal-${rowIndex}-${col?.prop || colIndex}`"
                        class="detail-tooltip-cell"
                        :data-tooltip="getDetailCellNoteTooltip(row, col?.prop)"
                        :data-detail-row="rowIndex"
                        :data-detail-col="colIndex"
                        :style="getDetailDataCellStyle(colIndex)"
                        :class="{ selected: isDetailCellInSelection(rowIndex, colIndex) }"
                        @mousedown="onDetailCellMouseDown($event, rowIndex, colIndex)"
                        @mouseenter="onDetailCellMouseEnter($event, rowIndex, colIndex)"
                        @mouseleave="onDetailCellMouseLeave"
                        @click="onDetailCellClick($event, rowIndex, colIndex)"
                        @dblclick.stop="onDetailCellDblClick($event, rowIndex, colIndex)">
                        <span v-if="hasDetailCellNote(row, col?.prop)" class="detail-note-marker"></span>
                        <div class="cell-content">
                          <button
                            v-if="isProjectLinkColumn(col?.prop)"
                            type="button"
                            class="project-link-cell-btn"
                            @click.stop.prevent="openChangeDataDialogByProject(row, col?.prop)">
                            {{ formatValue(col?.prop, row[col?.prop]) }}
                          </button>
                          <template v-else>{{ formatValue(col?.prop, row[col?.prop]) }}</template>
                        </div>
                      </td>
                    </template>
                    <td
                      class="detail-total-cell detail-tooltip-cell"
                      :data-tooltip="getDetailCellNoteTooltip(row, '__row_total')"
                      :data-detail-row="rowIndex"
                      :data-detail-col="DETAIL_TABLE_DIMENSION_COLS.length"
                      :class="{ selected: isDetailCellInSelection(rowIndex, DETAIL_TABLE_DIMENSION_COLS.length) }"
                      @mousedown="onDetailCellMouseDown($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length)"
                      @mouseenter="onDetailCellMouseEnter($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length)"
                      @mouseleave="onDetailCellMouseLeave"
                      @click="onDetailCellClick($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length)"
                      @dblclick.stop="onDetailCellDblClick($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length)">
                      <span v-if="hasDetailCellNote(row, '__row_total')" class="detail-note-marker"></span>
                      <div class="cell-content">{{ formatValue('__row_total', getRowTotalByLabels(row, CHANGE_DATA_DATE_LABELS)) }}</div>
                    </td>
                    <td
                      v-for="(date, dateIndex) in CHANGE_DATA_DATE_LABELS"
                      :key="`detail-excel-week-cell-${rowIndex}-${date}`"
                      :class="[
                        'detail-week-cell',
                        'detail-tooltip-cell',
                        {
                          selected: isDetailCellInSelection(rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)
                        }
                      ]"
                      :data-tooltip="getDetailCellNoteTooltip(row, date)"
                      :data-detail-row="rowIndex"
                      :data-detail-col="DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex"
                      :style="getChangeDataCellStyle(row, date)"
                      @mousedown="onDetailCellMouseDown($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)"
                      @mouseenter="onDetailCellMouseEnter($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)"
                      @mouseleave="onDetailCellMouseLeave"
                      @click="onDetailCellClick($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)"
                      @dblclick.stop="onDetailCellDblClick($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)">
                      <span v-if="hasDetailCellNote(row, date)" class="detail-note-marker"></span>
                      <div class="cell-content">{{ formatValue(date, row[date]) }}</div>
                    </td>
                  </tr>
                </tbody>
              </table>
              <div
                v-if="detailFloatingTooltip.visible"
                class="detail-note-floating-tooltip"
                :style="{ left: `${detailFloatingTooltip.left}px`, top: `${detailFloatingTooltip.top}px` }">
                <div class="detail-note-floating-tooltip__content">{{ detailFloatingTooltip.text }}</div>
                <span class="detail-note-floating-tooltip__arrow"></span>
              </div>
            </div>
            <div class="change-data-selection-status detail-selection-status" v-if="detailDisplay?.length">
              <div class="detail-selection-summary-box">
                <span>选中：{{ detailSelectionStats.spanRows }} 行 × {{ detailSelectionStats.spanCols }} 列</span>
                <span class="change-data-selection-status__sep">|</span>
                <span>选中：{{ detailSelectionStats.cellCount }} 格</span>
                <span class="change-data-selection-status__sep">|</span>
                <span>计数：{{ detailSelectionStats.numericCount }}</span>
                <span class="change-data-selection-status__sep">|</span>
                <span>求和：{{ detailSelectionStats.numericCount > 0 ? formatChangeDataSelectionSum(detailSelectionStats.sum) : '—' }}</span>
              </div>
            </div>
          </div>
          <div class="bottom-bar" data-tab="detail">
            <div class="bottom-bar-left">
              <div class="fill-rule-trigger op-manual-trigger" role="button" tabindex="0" @click="openPageManualDialog" @keydown.enter.prevent="openPageManualDialog">
                <el-icon class="hint-icon"><InfoFilled /></el-icon>
                <span class="hint-label">操作说明书</span>
              </div>
              <el-tooltip
              placement="top-start"
              effect="light"
              popper-class="fill-rule-tooltip"
              :show-after="200">
              <template #content>
                <div class="fill-rule-content">
                  <div class="fill-rule-title">填写规则：</div>
                  <div class="fill-rule-list">1、B-C辅助列下拉公式；</div>
                  <div class="fill-rule-list">2、Output根据制程周期填写公式，已投产根据Real Input计算，未投入根据Plan Input计算；</div>
                  <div class="fill-rule-list">3、Module投入需匹配光学产出，特殊情况可备注说明；</div>
                  <div class="fill-rule-list">4、同一项目苏州投产与泰国产投请保持项目名称与项目代码一致；</div>
                  <div class="fill-rule-list">5、如有新增项目需在产出VS订单sheet同步增加。</div>
                </div>
              </template>
              <div class="fill-rule-trigger">
                <el-icon class="hint-icon"><InfoFilled /></el-icon>
                <span class="hint-label">填写规则</span>
              </div>
              </el-tooltip>
              <el-tooltip
              placement="top-start"
              effect="light"
              popper-class="formula-rule-tooltip"
              :show-after="200">
              <template #content>
                <div class="fill-rule-content">
                  <div class="fill-rule-title">公式规则：</div>
                  <div class="fill-rule-list">1、优先级：手填值 > 公式生成值 > Plan Output 行默认底色 > 空白。</div>
                  <div class="fill-rule-list">2、Plan Output：已投产（Real Input &gt; 0）时，Plan Output = Real Input × 良率。</div>
                  <div class="fill-rule-list">3、Plan Output：未投产时，Plan Output = Plan Input × 良率。</div>
                  <div class="fill-rule-list">4、模块 Plan Input 同步：将光学 Plan Output 按映射关系汇总后，回填到对应模块 Plan Input（1000-Lab→1000-Lab；5000-Lab→5000-Lab；1000-MFG→5000-MFG；5000-MFG→5000-MFG，其中 5000-MFG 为多来源映射，按来源累加后回填）。</div>
                </div>
              </template>
              <div class="fill-rule-trigger">
                <el-icon class="hint-icon"><InfoFilled /></el-icon>
                <span class="hint-label">公式规则</span>
              </div>
              </el-tooltip>
              <div class="fill-color-legend">
              <div class="legend-item">
                <span class="legend-swatch legend-manual"></span>
                <span class="legend-text">手填值（Plan Output）</span>
              </div>
              <div class="legend-item">
                <span class="legend-swatch legend-formula"></span>
                <span class="legend-text">公式生成（Plan Output）</span>
              </div>
              <div class="legend-item">
                <span class="legend-swatch legend-row-default"></span>
                <span class="legend-text">Plan Output 行默认（无值）</span>
              </div>
              <div class="legend-item">
                <span class="legend-swatch legend-empty"></span>
                <span class="legend-text">其他单元格无底色</span>
              </div>
            </div>
            </div>
            <div class="pagination-container" data-tab="detail">
              <span class="pagination-total-text" title="条=数据行；项目=按 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程 去重，1 项目对应 3 条（Plan Input/Real Input/Plan Output）">共 {{ detailTotal }} 条（{{ detailUniqueProjectCount }} 个项目）</span>
              <el-pagination
                v-model:current-page="detailPageNum"
                v-model:page-size="detailPageSize"
                :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
                :total="detailTotal"
                layout="total, sizes, prev, next, jumper"
                @size-change="handleDetailPageSizeChange"
                @current-change="handleDetailPageChange">
              </el-pagination>
            </div>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="Beta~Ramp 项目" name="betaRamp" :key="'tab-betaRamp'">
        <div class="table-container" data-tab="betaRamp" v-if="activeTab === 'betaRamp'">
          <div class="table-wrap">
            <div
              class="excel-table-wrapper detail-excel-wrapper"
              ref="betaRampTableWrapper"
              tabindex="-1"
              @scroll="onBetaRampWrapperScroll"
              @keydown="handleBetaRampTableKeyDown">
              <table class="excel-table" cellspacing="0" cellpadding="0">
                <thead>
                  <tr>
                    <th class="row-header" :style="getDetailRowHeaderStickyStyle(true)">序号</th>
                    <th class="change-data-yield-match-header" :style="getDetailYieldMatchHeaderStyle()">
                      <span class="excel-th-label">良率匹配</span>
                    </th>
                    <th
                      v-for="col in DETAIL_TABLE_DIMENSION_COLS"
                      :key="`beta-excel-dim-${col.prop}`"
                      :style="getDetailHeaderCellStyle(col)">
                      <div class="excel-th-with-filter detail-col-header" @click="handleHeaderClickSort({ property: col.prop })">
                        <span class="excel-th-label detail-col-header-label">{{ col.label }}</span>
                        <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder(col.prop) || 'none'}`">
                          <span class="sort-arrow up">▲</span>
                          <span class="sort-arrow down">▼</span>
                        </span>
                        <el-popover
                          :ref="(el) => setBetaRampFilterPopoverRef(col.prop, el)"
                          placement="bottom-end"
                          :width="280"
                          trigger="click"
                          :focus-on-show="true"
                          @show="onBetaRampFilterPopoverShow(col.prop)">
                          <template #reference>
                            <span
                              class="excel-th-filter-trigger"
                              :class="{ 'is-active': isBetaRampHeaderFilterActive(col.prop) }"
                              @click.stop>
                              <el-icon><Filter /></el-icon>
                            </span>
                          </template>
                          <div class="detail-header-filter-panel" @mousedown.stop>
                            <el-input
                              v-model="betaRampFilterSearch"
                              size="small"
                              clearable
                              placeholder="搜索值"
                              class="detail-header-filter-search"
                            />
                            <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                              <el-button
                                size="small"
                                :type="isBetaRampFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                                :link="!isBetaRampFilterDraftAllSelected(col.prop)"
                                @mousedown.prevent
                                @click.stop.prevent="toggleBetaRampFilterDraft(col.prop)"
                              >全选</el-button>
                            </div>
                            <div class="detail-header-filter-list">
                              <el-checkbox-group
                                v-model="betaRampFilterDraftAsArray"
                                @change="onBetaRampHeaderCheckboxChange(col.prop)">
                                <div
                                  v-for="opt in betaRampFilterVisibleOptions"
                                  :key="String(opt)"
                                  class="detail-header-filter-row">
                                  <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                                </div>
                              </el-checkbox-group>
                            </div>
                          </div>
                        </el-popover>
                      </div>
                      <span
                        class="excel-col-resizer"
                        @mousedown.stop.prevent="startDetailHeaderResize(col.prop, $event)"
                        @click.stop.prevent
                      ></span>
                    </th>
                    <th
                      class="detail-excel-metric-header"
                      :style="{ width: getDetailExtraColumnWidth('__row_total', 100) + 'px' }"
                      @click="handleHeaderClickSort({ property: '__row_total' })">
                      汇总
                      <span
                        class="excel-col-resizer"
                        @mousedown.stop.prevent="startDetailHeaderResize('__row_total', $event)"
                        @click.stop.prevent
                      ></span>
                    </th>
                    <th
                      v-for="date in CHANGE_DATA_DATE_LABELS"
                      :key="`beta-excel-date-${date}`"
                      class="detail-excel-metric-header"
                      :style="{ width: getDetailExtraColumnWidth(date, 72) + 'px' }"
                      @click="handleHeaderClickSort({ property: date })">
                      {{ getDateColumnDisplayLabel(date) }}
                      <span
                        class="excel-col-resizer"
                        @mousedown.stop.prevent="startDetailHeaderResize(date, $event)"
                        @click.stop.prevent
                      ></span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="(row, rowIndex) in betaRampDisplay"
                    :key="`beta-excel-row-${rowIndex}`"
                    :class="{ 'plan-output-row': isRowItemPlanOutput(row) }">
                    <td class="row-header" :style="getDetailRowHeaderStickyStyle(false)">
                      <span class="row-number">{{ (betaRampPageNum - 1) * betaRampPageSize + rowIndex + 1 }}</span>
                    </td>
                    <td
                      class="change-data-yield-match-cell"
                      :class="{
                        'is-yield-matched': isChangeDataRowYieldMatched(row),
                        'is-yield-unmatched': getChangeDataYieldMatchDisplayText(row) === '否'
                      }"
                      :style="getDetailYieldMatchCellStickyStyle()"
                      @mousedown.stop
                      @click.stop>
                      <div class="cell-content">{{ getChangeDataYieldMatchDisplayText(row) }}</div>
                    </td>
                    <template v-for="(col, colIndex) in (DETAIL_TABLE_DIMENSION_COLS || []).filter(Boolean)" :key="`beta-excel-cell-wrap-${rowIndex}-${col?.prop || colIndex}`">
                      <td
                        v-if="isDetailMergeColumn(col?.prop) && getBetaRampMergeRowspan(rowIndex) > 0"
                        :key="`beta-excel-cell-merge-${rowIndex}-${col?.prop || colIndex}`"
                        class="detail-merge-dim-cell detail-tooltip-cell"
                        :rowspan="getBetaRampMergeRowspan(rowIndex)"
                        :data-tooltip="getDetailCellNoteTooltip(row, col?.prop)"
                        :data-beta-row="rowIndex"
                        :data-beta-col="colIndex"
                        :style="getDetailDataCellStyle(colIndex)"
                        :class="{ selected: isBetaRampCellInSelection(rowIndex, colIndex) }"
                        @mousedown="onBetaRampCellMouseDown($event, rowIndex, colIndex)"
                        @mouseenter="onBetaRampCellMouseEnter($event, rowIndex, colIndex)"
                        @mouseleave="onBetaRampCellMouseLeave"
                        @click="onBetaRampCellClick($event, rowIndex, colIndex)"
                        @dblclick.stop="onBetaRampCellDblClick(row, { property: col?.prop })">
                        <span v-if="hasDetailCellNote(row, col?.prop)" class="detail-note-marker"></span>
                        <div class="cell-content">
                          <button
                            v-if="isProjectLinkColumn(col?.prop)"
                            type="button"
                            class="project-link-cell-btn"
                            @click.stop.prevent="openChangeDataDialogByProject(row, col?.prop)">
                            {{ formatValue(col?.prop, row[col?.prop]) }}
                          </button>
                          <template v-else>{{ formatValue(col?.prop, row[col?.prop]) }}</template>
                        </div>
                      </td>
                      <td
                        v-else-if="!isDetailMergeColumn(col?.prop)"
                        :key="`beta-excel-cell-normal-${rowIndex}-${col?.prop || colIndex}`"
                        class="detail-tooltip-cell"
                        :data-tooltip="getDetailCellNoteTooltip(row, col?.prop)"
                        :data-beta-row="rowIndex"
                        :data-beta-col="colIndex"
                        :style="getDetailDataCellStyle(colIndex)"
                        :class="{ selected: isBetaRampCellInSelection(rowIndex, colIndex) }"
                        @mousedown="onBetaRampCellMouseDown($event, rowIndex, colIndex)"
                        @mouseenter="onBetaRampCellMouseEnter($event, rowIndex, colIndex)"
                        @mouseleave="onBetaRampCellMouseLeave"
                        @click="onBetaRampCellClick($event, rowIndex, colIndex)"
                        @dblclick.stop="onBetaRampCellDblClick(row, { property: col?.prop })">
                        <span v-if="hasDetailCellNote(row, col?.prop)" class="detail-note-marker"></span>
                        <div class="cell-content">
                          <button
                            v-if="isProjectLinkColumn(col?.prop)"
                            type="button"
                            class="project-link-cell-btn"
                            @click.stop.prevent="openChangeDataDialogByProject(row, col?.prop)">
                            {{ formatValue(col?.prop, row[col?.prop]) }}
                          </button>
                          <template v-else>{{ formatValue(col?.prop, row[col?.prop]) }}</template>
                        </div>
                      </td>
                    </template>
                    <td
                      class="detail-total-cell detail-tooltip-cell"
                      :data-tooltip="getDetailCellNoteTooltip(row, '__row_total')"
                      :data-beta-row="rowIndex"
                      :data-beta-col="DETAIL_TABLE_DIMENSION_COLS.length"
                      :class="{ selected: isBetaRampCellInSelection(rowIndex, DETAIL_TABLE_DIMENSION_COLS.length) }"
                      @mousedown="onBetaRampCellMouseDown($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length)"
                      @mouseenter="onBetaRampCellMouseEnter($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length)"
                      @mouseleave="onBetaRampCellMouseLeave"
                      @click="onBetaRampCellClick($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length)"
                      @dblclick.stop="onBetaRampCellDblClick(row, { property: '__row_total' })">
                      <span v-if="hasDetailCellNote(row, '__row_total')" class="detail-note-marker"></span>
                      <div class="cell-content">{{ formatValue('__row_total', getRowTotalByLabels(row, CHANGE_DATA_DATE_LABELS)) }}</div>
                    </td>
                    <td
                      v-for="(date, dateIndex) in CHANGE_DATA_DATE_LABELS"
                      :key="`beta-excel-week-cell-${rowIndex}-${date}`"
                      class="detail-week-cell detail-tooltip-cell"
                      :data-tooltip="getDetailCellNoteTooltip(row, date)"
                      :data-beta-row="rowIndex"
                      :data-beta-col="DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex"
                      :style="getChangeDataCellStyle(row, date)"
                      :class="{ selected: isBetaRampCellInSelection(rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex) }"
                      @mousedown="onBetaRampCellMouseDown($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)"
                      @mouseenter="onBetaRampCellMouseEnter($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)"
                      @mouseleave="onBetaRampCellMouseLeave"
                      @click="onBetaRampCellClick($event, rowIndex, DETAIL_TABLE_DIMENSION_COLS.length + 1 + dateIndex)"
                      @dblclick.stop="onBetaRampCellDblClick(row, { property: date })">
                      <span v-if="hasDetailCellNote(row, date)" class="detail-note-marker"></span>
                      <div class="cell-content">{{ formatValue(date, row[date]) }}</div>
                    </td>
                  </tr>
                </tbody>
              </table>
              <div
                v-if="betaRampFloatingTooltip.visible"
                class="detail-note-floating-tooltip"
                :style="{ left: `${betaRampFloatingTooltip.left}px`, top: `${betaRampFloatingTooltip.top}px` }">
                <div class="detail-note-floating-tooltip__content">{{ betaRampFloatingTooltip.text }}</div>
                <span class="detail-note-floating-tooltip__arrow"></span>
              </div>
            </div>
            <div class="change-data-selection-status detail-selection-status" v-if="betaRampDisplay?.length">
              <div class="detail-selection-summary-box">
                <span>选中：{{ betaRampSelectionStats.spanRows }} 行 × {{ betaRampSelectionStats.spanCols }} 列</span>
                <span class="change-data-selection-status__sep">|</span>
                <span>选中：{{ betaRampSelectionStats.cellCount }} 格</span>
                <span class="change-data-selection-status__sep">|</span>
                <span>计数：{{ betaRampSelectionStats.numericCount }}</span>
                <span class="change-data-selection-status__sep">|</span>
                <span>求和：{{ betaRampSelectionStats.numericCount > 0 ? formatChangeDataSelectionSum(betaRampSelectionStats.sum) : '—' }}</span>
              </div>
            </div>
          </div>
          <div class="bottom-bar" data-tab="betaRamp">
            <div class="bottom-bar-left">
              <div class="fill-rule-trigger op-manual-trigger" role="button" tabindex="0" @click="openPageManualDialog" @keydown.enter.prevent="openPageManualDialog">
                <el-icon class="hint-icon"><InfoFilled /></el-icon>
                <span class="hint-label">操作说明书</span>
              </div>
              <el-tooltip
              placement="top-start"
              effect="light"
              popper-class="fill-rule-tooltip"
              :show-after="200">
              <template #content>
                <div class="fill-rule-content">
                  <div class="fill-rule-title">填写规则：</div>
                  <div class="fill-rule-list">1、B-C辅助列下拉公式；</div>
                  <div class="fill-rule-list">2、Output根据制程周期填写公式，已投产根据Real Input计算，未投入根据Plan Input计算；</div>
                  <div class="fill-rule-list">3、Module投入需匹配光学产出，特殊情况可备注说明；</div>
                  <div class="fill-rule-list">4、同一项目苏州投产与泰国产投请保持项目名称与项目代码一致；</div>
                  <div class="fill-rule-list">5、如有新增项目需在产出VS订单sheet同步增加。</div>
                </div>
              </template>
              <div class="fill-rule-trigger">
                <el-icon class="hint-icon"><InfoFilled /></el-icon>
                <span class="hint-label">填写规则</span>
              </div>
              </el-tooltip>
              <el-tooltip
              placement="top-start"
              effect="light"
              popper-class="formula-rule-tooltip"
              :show-after="200">
              <template #content>
                <div class="fill-rule-content">
                  <div class="fill-rule-title">公式规则：</div>
                  <div class="fill-rule-list">1、优先级：手填值 > 公式生成值 > Plan Output 行默认底色 > 空白。</div>
                  <div class="fill-rule-list">2、Plan Output：已投产（Real Input &gt; 0）时，Plan Output = Real Input × 良率。</div>
                  <div class="fill-rule-list">3、Plan Output：未投产时，Plan Output = Plan Input × 良率。</div>
                  <div class="fill-rule-list">4、模块 Plan Input 同步：将光学 Plan Output 按映射关系汇总后，回填到对应模块 Plan Input（1000-Lab→1000-Lab；5000-Lab→5000-Lab；1000-MFG→5000-MFG；5000-MFG→5000-MFG，其中 5000-MFG 为多来源映射，按来源累加后回填）。</div>
                </div>
              </template>
              <div class="fill-rule-trigger">
                <el-icon class="hint-icon"><InfoFilled /></el-icon>
                <span class="hint-label">公式规则</span>
              </div>
              </el-tooltip>
              <div class="fill-color-legend">
              <div class="legend-item">
                <span class="legend-swatch legend-manual"></span>
                <span class="legend-text">手填值（Plan Output）</span>
              </div>
              <div class="legend-item">
                <span class="legend-swatch legend-formula"></span>
                <span class="legend-text">公式生成（Plan Output）</span>
              </div>
              <div class="legend-item">
                <span class="legend-swatch legend-row-default"></span>
                <span class="legend-text">Plan Output 行默认（无值）</span>
              </div>
              <div class="legend-item">
                <span class="legend-swatch legend-empty"></span>
                <span class="legend-text">其他单元格无底色</span>
              </div>
            </div>
            </div>
            <div class="pagination-container" data-tab="betaRamp">
              <span class="pagination-total-text">共 {{ betaRampTotal }} 条（{{ betaRampUniqueProjectCount }} 个项目）</span>
              <el-pagination
                v-model:current-page="betaRampPageNum"
                v-model:page-size="betaRampPageSize"
                :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
                :total="betaRampTotal"
                layout="sizes, prev, next, jumper"
                @size-change="handleBetaRampPageSizeChange"
                @current-change="handleBetaRampPageChange">
              </el-pagination>
            </div>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="投产汇总-周" name="summary" :key="'tab-summary'">
        <div class="table-container" data-tab="summary" v-if="activeTab === 'summary'">
          <el-table
            :key="`summary-${sortTableKey}`"
            :data="summaryDisplay"
            class="table-detail-data"
            border
            height="calc(100vh - 300px)"
            table-layout="fixed"
            style="width: 100%;"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="cellStyle"
            :row-style="compactRowStyle"
            :row-class-name="demandPlanGroupBottomRowClassName"
            :span-method="summarySpanMethod"
            @header-click="handleHeaderClickSort"
            @header-dragend="(newWidth, _d, column) => saveSummaryColumnWidth(column?.property, newWidth)">
            <el-table-column type="index" label="序号" width="60" align="left" :index="(index) => index + 1"></el-table-column>
            <el-table-column
              v-for="col in SUMMARY_WEEK_FILTER_COLS"
              :key="`summary-week-${col.prop}`"
              :prop="col.prop"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="col.label"
              :width="getSummaryColumnWidth(col)"
              align="left">
              <template #header>
                <div class="detail-col-header">
                  <span class="detail-col-header-label">{{ col.label }}</span>
                  <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder(col.prop) || 'none'}`">
                    <span class="sort-arrow up">▲</span>
                    <span class="sort-arrow down">▼</span>
                  </span>
                  <el-popover
                    :ref="(el) => setSummaryFilterPopoverRef(col.prop, el)"
                    placement="bottom-end"
                    :width="280"
                    trigger="click"
                    :focus-on-show="true"
                    @show="onSummaryFilterPopoverShow(col.prop)">
                    <template #reference>
                      <span
                        class="detail-col-filter-trigger"
                        :class="{ 'is-active': isSummaryHeaderFilterActive(col.prop) }"
                        @click.stop>
                        <el-icon><Filter /></el-icon>
                      </span>
                    </template>
                    <div class="detail-header-filter-panel" @mousedown.stop>
                      <el-input
                        v-model="summaryFilterSearch"
                        size="small"
                        clearable
                        placeholder="搜索值"
                        class="detail-header-filter-search"
                      />
                      <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                        <el-button
                          size="small"
                          :type="isSummaryFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                          :link="!isSummaryFilterDraftAllSelected(col.prop)"
                          @mousedown.prevent
                          @click.stop.prevent="toggleSummaryFilterDraft(col.prop)"
                        >全选</el-button>
                      </div>
                      <div class="detail-header-filter-list">
                        <el-checkbox-group
                          v-model="summaryFilterDraftAsArray"
                          @change="onSummaryHeaderCheckboxChange(col.prop)">
                          <div
                            v-for="opt in summaryFilterVisibleOptions"
                            :key="String(opt)"
                            class="detail-header-filter-row">
                            <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                          </div>
                        </el-checkbox-group>
                      </div>
                    </div>
                  </el-popover>
                </div>
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(col.prop, row[col.prop]) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="__row_total"
              label="汇总"
              width="100"
              align="right"
              class-name="detail-date-column">
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('__row_total', getRowTotalByLabels(row, CHANGE_DATA_DATE_LABELS)) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              v-for="date in CHANGE_DATA_DATE_LABELS"
              :key="`summary-date-${date}`"
              :prop="date"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="getDateColumnDisplayLabel(date)"
              width="88"
              align="right"
              class-name="detail-date-column">
              <template #default="{ row }">
                <div
                  class="summary-note-cell-wrap"
                  @dblclick.stop="openSummaryWeeklyNoteDialog(row, date)">
                  <span v-if="hasSummaryWeeklyCellNote(row, date)" class="detail-note-marker"></span>
                  <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(date, row[date]) }}</span>
                </div>
              </template>
            </el-table-column>
          </el-table>
          <div class="bottom-bar" data-tab="summary">
            <div class="pagination-container summary-pagination-right" data-tab="summary">
              <span class="pagination-total-text">共 {{ summaryDisplay.length }} 条（{{ summaryPlantCount }} 个厂区）</span>
            </div>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="项目投产汇总-月度" name="summaryMonthly" :key="'tab-summary-monthly'">
        <div class="table-container" data-tab="summaryMonthly" v-if="activeTab === 'summaryMonthly'">
          <el-table
            :key="`summary-monthly-${sortTableKey}`"
            :data="summaryMonthlyDisplay"
            class="table-detail-data"
            border
            height="calc(100vh - 300px)"
            table-layout="fixed"
            style="width: 100%;"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="cellStyle"
            :row-style="compactRowStyle"
            :span-method="summaryMonthlySpanMethod"
            show-summary
            :summary-method="summaryMonthlySummaryMethod"
            @header-click="handleHeaderClickSort"
            @header-dragend="(newWidth, _d, column) => saveSummaryMonthlyColumnWidth(column?.property, newWidth)">
            <el-table-column type="index" label="序号" width="60" align="left" :index="(index) => index + 1"></el-table-column>
            <el-table-column
              v-for="col in SUMMARY_MONTHLY_FILTER_COLS"
              :key="`summary-monthly-dim-${col.prop}`"
              :prop="col.prop"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="col.label"
              :width="getSummaryMonthlyColumnWidth(col)"
              align="left">
              <template #header>
                <div class="detail-col-header">
                  <span class="detail-col-header-label">{{ col.label }}</span>
                  <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder(col.prop) || 'none'}`">
                    <span class="sort-arrow up">▲</span>
                    <span class="sort-arrow down">▼</span>
                  </span>
                  <el-popover
                    :ref="(el) => setSummaryMonthlyFilterPopoverRef(col.prop, el)"
                    placement="bottom-end"
                    :width="280"
                    trigger="click"
                    :focus-on-show="true"
                    @show="onSummaryMonthlyFilterPopoverShow(col.prop)">
                    <template #reference>
                      <span
                        class="detail-col-filter-trigger"
                        :class="{ 'is-active': isSummaryMonthlyHeaderFilterActive(col.prop) }"
                        @click.stop>
                        <el-icon><Filter /></el-icon>
                      </span>
                    </template>
                    <div class="detail-header-filter-panel" @mousedown.stop>
                      <el-input
                        v-model="summaryMonthlyFilterSearch"
                        size="small"
                        clearable
                        placeholder="搜索值"
                        class="detail-header-filter-search"
                      />
                      <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                        <el-button
                          size="small"
                          :type="isSummaryMonthlyFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                          :link="!isSummaryMonthlyFilterDraftAllSelected(col.prop)"
                          @mousedown.prevent
                          @click.stop.prevent="toggleSummaryMonthlyFilterDraft(col.prop)"
                        >全选</el-button>
                      </div>
                      <div class="detail-header-filter-list">
                        <el-checkbox-group
                          v-model="summaryMonthlyFilterDraftAsArray"
                          @change="onSummaryMonthlyHeaderCheckboxChange(col.prop)">
                          <div
                            v-for="opt in summaryMonthlyFilterVisibleOptions"
                            :key="String(opt)"
                            class="detail-header-filter-row">
                            <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                          </div>
                        </el-checkbox-group>
                      </div>
                    </div>
                  </el-popover>
                </div>
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(col.prop, row[col.prop]) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="__row_total"
              label="汇总"
              width="100"
              align="right"
              class-name="detail-date-column">
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('__row_total', getRowTotalByLabels(row, MONTHLY_DATE_LABELS)) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              v-for="date in MONTHLY_DATE_LABELS"
              :key="`summary-monthly-date-${date}`"
              :prop="date"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="getMonthlyColumnDisplayLabel(date)"
              width="88"
              align="right"
              class-name="detail-date-column">
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(date, row[date]) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="bottom-bar" data-tab="summaryMonthly">
            <div class="pagination-container summary-pagination-right" data-tab="summaryMonthly">
              <span class="pagination-total-text">共 {{ summaryMonthlyDisplay.length }} 条（{{ summaryMonthlyPlantCount }} 个厂区）</span>
            </div>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="总结" name="summaryIrrelevant" :key="'tab-summary-irrelevant'">
        <div class="table-container" data-tab="summaryIrrelevant" v-if="activeTab === 'summaryIrrelevant'">
          <el-table
            :key="`summary-irrelevant-${sortTableKey}`"
            :data="summaryIrrelevantDisplay"
            class="table-detail-data summary-irrelevant-table"
            border
            height="calc(100vh - 300px)"
            table-layout="fixed"
            style="width: 100%;"
            :header-cell-style="getSummaryIrrelevantHeaderCellStyle"
            :cell-style="cellStyle"
            :row-style="summaryIrrelevantRowStyle"
            :row-class-name="demandPlanGroupBottomRowClassName"
            :span-method="summaryIrrelevantSpanMethod"
            @header-click="handleHeaderClickSort"
            @header-dragend="(newWidth, _d, column) => saveSummaryIrrelevantColumnWidth(column?.property, newWidth)">
            <el-table-column
              v-for="col in SUMMARY_IRRELEVANT_FILTER_COLS"
              :key="`sirr-${col.prop}`"
              :prop="col.prop"
              fixed="left"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="col.label"
              :width="getSummaryIrrelevantColumnWidth(col)"
              align="left"
              class-name="summary-irrelevant-strong-col">
              <template #header>
                <div class="detail-col-header">
                  <span class="detail-col-header-label">{{ col.label || '\u00a0' }}</span>
                  <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder(col.prop) || 'none'}`">
                    <span class="sort-arrow up">▲</span>
                    <span class="sort-arrow down">▼</span>
                  </span>
                  <el-popover
                    :ref="(el) => setSummaryIrrelevantFilterPopoverRef(col.prop, el)"
                    placement="bottom-end"
                    :width="280"
                    trigger="click"
                    :focus-on-show="true"
                    @show="onSummaryIrrelevantFilterPopoverShow(col.prop)">
                    <template #reference>
                      <span
                        class="detail-col-filter-trigger"
                        :class="{ 'is-active': isSummaryIrrelevantHeaderFilterActive(col.prop) }"
                        @click.stop>
                        <el-icon><Filter /></el-icon>
                      </span>
                    </template>
                    <div class="detail-header-filter-panel" @mousedown.stop>
                      <el-input
                        v-model="summaryIrrelevantFilterSearch"
                        size="small"
                        clearable
                        placeholder="搜索值"
                        class="detail-header-filter-search"
                      />
                      <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                        <el-button
                          size="small"
                          :type="isSummaryIrrelevantFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                          :link="!isSummaryIrrelevantFilterDraftAllSelected(col.prop)"
                          @mousedown.prevent
                          @click.stop.prevent="toggleSummaryIrrelevantFilterDraft(col.prop)"
                        >全选</el-button>
                      </div>
                      <div class="detail-header-filter-list">
                        <el-checkbox-group
                          v-model="summaryIrrelevantFilterDraftAsArray"
                          @change="onSummaryIrrelevantHeaderCheckboxChange(col.prop)">
                          <div
                            v-for="opt in summaryIrrelevantFilterVisibleOptions"
                            :key="String(opt)"
                            class="detail-header-filter-row">
                            <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                          </div>
                        </el-checkbox-group>
                      </div>
                    </div>
                  </el-popover>
                </div>
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ row[col.prop] }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="__row_total"
              label="汇总"
              fixed="left"
              width="100"
              align="right"
              class-name="detail-date-column summary-irrelevant-strong-col">
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ row.rowType === 'input 达成' ? '-' : formatValue('__row_total', getRowTotalByLabels(row, SUMMARY_IRRELEVANT_DATE_LABELS)) }}
                </span>
              </template>
            </el-table-column>
            <!-- 周列：汇总数值；达成行显示 xx% 且 <100% 红色+下箭头 -->
            <el-table-column
              v-for="date in SUMMARY_IRRELEVANT_DATE_LABELS"
              :key="`summary-irrelevant-date-${date}`"
              :prop="date"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="getDateColumnDisplayLabel(date)"
              width="88"
              align="right"
              class-name="detail-date-column">
              <template #default="{ row }">
                <div
                  class="summary-note-cell-wrap"
                  @dblclick.stop="openSummaryIrrelevantWeeklyNoteDialog(row, date)">
                  <span v-if="hasSummaryIrrelevantWeeklyCellNote(row, date)" class="detail-note-marker"></span>
                  <span
                    :class="{ 'summary-irrelevant-achievement': row.rowType === 'input 达成' }"
                    style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                    <template v-if="row.rowType === 'input 达成'">{{ formatSummaryIrrelevantAchievementCell(row[date]) }}</template>
                    <template v-else>{{ formatValue(date, row[date]) }}</template>
                  </span>
                </div>
              </template>
            </el-table-column>
          </el-table>
          <div class="bottom-bar" data-tab="summaryIrrelevant">
            <div class="pagination-container summary-pagination-right" data-tab="summaryIrrelevant">
              <span class="pagination-total-text">共 {{ summaryIrrelevantTotal }} 条</span>
            </div>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="良率" name="yield" :key="'tab-yield'">
        <div class="table-container" data-tab="yield" v-if="activeTab === 'yield'">
          <el-table
            :key="`yield-${sortTableKey}`"
            :data="yieldDisplay"
            class="table-detail-data"
            border
            height="calc(100vh - 300px)"
            table-layout="fixed"
            style="width: 100%;"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="cellStyle"
            :row-style="compactRowStyle"
            @selection-change="handleYieldSelectionChange"
            @header-click="handleHeaderClickSort"
            @header-dragend="(newWidth, _d, column) => saveYieldColumnWidth(column?.property, newWidth)">
            <el-table-column type="index" label="序号" width="60" align="left" fixed="left" :index="(index) => (yieldPageNum - 1) * yieldPageSize + index + 1"></el-table-column>
            <el-table-column
              v-for="col in YIELD_FIXED_COLUMNS"
              :key="`yield-dim-${col.prop}`"
              :prop="col.prop"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="col.label"
              :width="getYieldColumnWidth(col)"
              align="left">
              <template #header>
                <div class="detail-col-header">
                  <span class="detail-col-header-label">{{ col.label }}</span>
                  <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder(col.prop) || 'none'}`">
                    <span class="sort-arrow up">▲</span>
                    <span class="sort-arrow down">▼</span>
                  </span>
                  <el-popover
                    :ref="(el) => setYieldTabFilterPopoverRef(col.prop, el)"
                    placement="bottom-end"
                    :width="280"
                    trigger="click"
                    :focus-on-show="true"
                    @show="onYieldTabFilterPopoverShow(col.prop)">
                    <template #reference>
                      <span
                        class="detail-col-filter-trigger"
                        :class="{ 'is-active': isYieldTabHeaderFilterActive(col.prop) }"
                        @click.stop>
                        <el-icon><Filter /></el-icon>
                      </span>
                    </template>
                    <div class="detail-header-filter-panel" @mousedown.stop>
                      <el-input
                        v-model="yieldTabFilterSearch"
                        size="small"
                        clearable
                        placeholder="搜索值"
                        class="detail-header-filter-search"
                      />
                      <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                        <el-button
                          size="small"
                          :type="isYieldTabFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                          :link="!isYieldTabFilterDraftAllSelected(col.prop)"
                          @mousedown.prevent
                          @click.stop.prevent="toggleYieldTabFilterDraft(col.prop)"
                        >全选</el-button>
                      </div>
                      <div class="detail-header-filter-list">
                        <el-checkbox-group
                          v-model="yieldTabFilterDraftAsArray"
                          @change="onYieldTabHeaderCheckboxChange(col.prop)">
                          <div
                            v-for="opt in yieldTabFilterVisibleOptions"
                            :key="String(opt)"
                            class="detail-header-filter-row">
                            <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                          </div>
                        </el-checkbox-group>
                      </div>
                    </div>
                  </el-popover>
                </div>
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(col.prop, row[col.prop]) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              v-for="col in yieldTabDateTableColumns"
              :key="`yield-date-${col.prop}`"
              :prop="col.prop"
              sortable="custom"
              :sort-orders="['ascending', 'descending', null]"
              :label="col.label"
              :width="getYieldColumnWidth(col)"
              align="right"
              class-name="detail-date-column">
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(col.prop, row[col.prop]) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="bottom-bar" data-tab="yield">
            <div class="bottom-bar-left">
            <div class="fill-rule-trigger op-manual-trigger" role="button" tabindex="0" @click="openPageManualDialog" @keydown.enter.prevent="openPageManualDialog">
              <el-icon class="hint-icon"><InfoFilled /></el-icon>
              <span class="hint-label">操作说明书</span>
            </div>
            <el-tooltip
              placement="top-start"
              effect="light"
              popper-class="fill-rule-tooltip"
              :show-after="200">
              <template #content>
                <div class="fill-rule-content">
                  <div class="fill-rule-title">填写规则：</div>
                  <div class="fill-rule-list">1、B-C辅助列下拉公式；</div>
                  <div class="fill-rule-list">2、Output根据制程周期填写公式，已投产根据Real Input计算，未投入根据Plan Input计算；</div>
                  <div class="fill-rule-list">3、Module投入需匹配光学产出，特殊情况可备注说明；</div>
                  <div class="fill-rule-list">4、同一项目苏州投产与泰国产投请保持项目名称与项目代码一致；</div>
                  <div class="fill-rule-list">5、如有新增项目需在产出VS订单sheet同步增加。</div>
                </div>
              </template>
              <div class="fill-rule-trigger">
                <el-icon class="hint-icon"><InfoFilled /></el-icon>
                <span class="hint-label">填写规则</span>
              </div>
            </el-tooltip>
            </div>
            <div class="pagination-container" data-tab="yield">
              <span class="pagination-total-text" title="筛选与切片后的良率数据条数">共 {{ yieldTotal }} 条</span>
              <el-pagination
                v-model:current-page="yieldPageNum"
                v-model:page-size="yieldPageSize"
                :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
                :total="yieldTotal"
                layout="sizes, prev, next, jumper"
                @size-change="handleYieldPageSizeChange"
                @current-change="handleYieldPageChange">
              </el-pagination>
            </div>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 操作说明书：首图 + pptx / 链接预览 -->
    <el-dialog
      v-model="pageManualDialogVisible"
      title="操作说明书"
      width="920px"
      class="page-manual-dialog"
      append-to-body
      destroy-on-close
      :close-on-click-modal="true">
      <div class="page-manual-body">
        <div class="page-manual-toolbar">
          <input
            ref="pageManualCoverInputRef"
            type="file"
            accept="image/*"
            class="page-manual-file-input"
            @change="onPageManualCoverFileChange"
          />
          <input
            ref="pageManualPptInputRef"
            type="file"
            accept=".pptx,application/vnd.openxmlformats-officedocument.presentationml.presentation"
            class="page-manual-file-input"
            @change="onPageManualPptxFileChange"
          />
          <FeishuUploadGate label="上传首图" size="small" plain>
            <el-button size="small" type="primary" plain @click="triggerPageManualCoverSelect">上传首图</el-button>
          </FeishuUploadGate>
          <FeishuUploadGate label="上传 pptx" size="small" plain>
            <el-button size="small" type="primary" plain @click="triggerPageManualPptSelect">上传 pptx</el-button>
          </FeishuUploadGate>
        </div>
        <div class="page-manual-main">
          <div v-if="pageManualCoverUrl" class="page-manual-cover-aside">
            <div class="page-manual-cover-title">首图<span class="page-manual-cover-title-hint">（点击放大）</span></div>
            <el-image
              class="page-manual-cover-img"
              :src="pageManualCoverUrl"
              :preview-src-list="pageManualCoverPreviewList"
              fit="contain"
              preview-teleported
              alt="首图预览"
            />
          </div>
          <div class="page-manual-ppt-wrap">
            <div class="page-manual-ppt-placeholder">
              <div class="page-manual-ppt-title">说明书 PPTX</div>
              <div class="page-manual-ppt-desc">PPTX 仅用于下载后本地浏览，上传后会永久保存在服务器，再次上传会覆盖旧文件。</div>
              <el-button type="primary" :disabled="!pageManualHasPptx" @click="downloadPageManualPptx">
                {{ pageManualHasPptx ? '下载并浏览 PPTX' : '暂无可下载 PPTX' }}
              </el-button>
            </div>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="pageManualDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- Beta~Ramp 指定弹窗 -->
    <el-dialog
      v-model="betaRampDialogVisible"
      title="指定 Beta~Ramp 项目"
      width="1100px"
      class="beta-ramp-dialog"
      :close-on-click-modal="false"
      destroy-on-close>
      <div style="margin-bottom: 8px; color: #666; font-size: 13px;">
        勾选的项目将标记为 Beta~Ramp 项目，未勾选的保留在投产明细中。
      </div>
      <div style="margin-bottom: 8px;">
        <el-button size="small" @click="clearBetaRampDialogFilters">清除筛选</el-button>
      </div>
      <el-table
        ref="betaRampDialogTableRef"
        :data="betaRampDialogProjects"
        border
        height="60vh"
        style="width: 100%;"
        table-layout="fixed"
        :header-cell-style="getImportChainDialogHeaderCellStyle"
        :row-style="compactRowStyle"
        :cell-style="cellStyle"
        :show-overflow-tooltip="true"
        @selection-change="handleBetaRampDialogSelectionChange">
        <el-table-column type="selection" width="50" align="center"></el-table-column>
        <el-table-column
          v-for="col in BETA_RAMP_DIALOG_DIMENSION_COLS"
          :key="`beta-ramp-dialog-dim-${col.prop}`"
          :prop="col.prop"
          :min-width="col.minWidth"
          align="left"
          show-overflow-tooltip>
          <template #header>
            <div class="detail-col-header delete-project-col-header">
              <span class="detail-col-header-label">{{ col.label }}</span>
              <el-popover
                :ref="(el) => setBetaRampDialogFilterPopoverRef(col.prop, el)"
                placement="bottom-end"
                :width="280"
                trigger="click"
                :focus-on-show="true"
                @show="onBetaRampDialogFilterPopoverShow(col.prop)">
                <template #reference>
                  <span
                    class="detail-col-filter-trigger"
                    :class="{ 'is-active': isBetaRampDialogHeaderFilterActive(col.prop) }"
                    @click.stop>
                    <el-icon><Filter /></el-icon>
                  </span>
                </template>
                <div class="detail-header-filter-panel" @mousedown.stop>
                  <el-input
                    v-model="betaRampDialogFilterSearch"
                    size="small"
                    clearable
                    placeholder="搜索值"
                    class="detail-header-filter-search"
                  />
                  <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                    <el-button
                      size="small"
                      :type="isBetaRampDialogFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                      :link="!isBetaRampDialogFilterDraftAllSelected(col.prop)"
                      @mousedown.prevent
                      @click.stop.prevent="toggleBetaRampDialogFilterDraft(col.prop)"
                    >全选</el-button>
                  </div>
                  <div class="detail-header-filter-list">
                    <el-checkbox-group
                      v-model="betaRampDialogFilterDraftAsArray"
                      @change="onBetaRampDialogHeaderCheckboxChange(col.prop)">
                      <div
                        v-for="opt in betaRampDialogFilterVisibleOptions"
                        :key="String(opt)"
                        class="detail-header-filter-row">
                        <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                      </div>
                    </el-checkbox-group>
                  </div>
                </div>
              </el-popover>
            </div>
          </template>
          <template #default="{ row }">
            <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(col.prop, row[col.prop]) }}</span>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <div style="display:flex;align-items:center;width:100%;">
          <span style="color:#999;font-size:12px;margin-right:auto;">已选 {{ betaRampDialogSelectedKeys.size }} / {{ betaRampDialogAllProjects.length }} 个项目</span>
          <el-button @click="betaRampDialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="betaRampSaving" @click="confirmBetaRampDialog">确认保存</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 删除项目对话框 -->
    <el-dialog
      v-model="deleteProjectDialogVisible"
      title="删除项目"
      width="80%"
      class="delete-project-dialog"
      :close-on-click-modal="false">
      <el-table
        class="lplan-delete-project-table import-flow-green-header"
        :data="filteredDeleteProjectData"
        border
        height="60vh"
        style="width: 100%"
        table-layout="fixed"
        :header-cell-style="getImportChainDialogHeaderCellStyle"
        @selection-change="handleDeleteProjectSelectionChange">
        <el-table-column type="selection" width="55" align="center"></el-table-column>
        <el-table-column
          v-for="col in DELETE_PROJECT_FILTER_COLS"
          :key="`delete-project-${col.prop}`"
          :label="col.label"
          :prop="col.prop"
          :width="col.width"
          :min-width="col.minWidth"
          :align="col.align || 'left'"
          show-overflow-tooltip>
          <template #header>
            <div class="detail-col-header">
              <span class="detail-col-header-label">{{ col.label }}</span>
              <el-popover
                :ref="(el) => setDeleteProjectFilterPopoverRef(col.prop, el)"
                placement="bottom-end"
                :width="280"
                trigger="click"
                :focus-on-show="true"
                @show="onDeleteProjectFilterPopoverShow(col.prop)">
                <template #reference>
                  <span
                    class="detail-col-filter-trigger delete-project-filter-trigger"
                    :class="{ 'is-active': isDeleteProjectHeaderFilterActive(col.prop) }"
                    @click.stop>
                    <el-icon><Filter /></el-icon>
                  </span>
                </template>
                <div class="detail-header-filter-panel" @mousedown.stop>
                  <el-input
                    v-model="deleteProjectFilterSearch"
                    size="small"
                    clearable
                    placeholder="搜索值"
                    class="detail-header-filter-search"
                  />
                  <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                    <el-button
                      size="small"
                      :type="isDeleteProjectFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                      :link="!isDeleteProjectFilterDraftAllSelected(col.prop)"
                      @mousedown.prevent
                      @click.stop.prevent="toggleDeleteProjectFilterDraft(col.prop)"
                    >全选</el-button>
                  </div>
                  <div class="detail-header-filter-list">
                    <el-checkbox-group
                      v-model="deleteProjectFilterDraftAsArray"
                      @change="onDeleteProjectHeaderCheckboxChange(col.prop)">
                      <div
                        v-for="opt in deleteProjectFilterVisibleOptions"
                        :key="String(opt)"
                        class="detail-header-filter-row">
                        <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                      </div>
                    </el-checkbox-group>
                  </div>
                </div>
              </el-popover>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <div style="margin-top: 16px;">
        <el-alert
          type="warning"
          :closable="false"
          show-icon>
          请选择要删除的项目，删除后该项目的所有数据将被永久删除，此操作不可恢复。
        </el-alert>
      </div>
      <template #footer>
        <el-button @click="closeDeleteProjectDialog">取消</el-button>
        <el-button
          type="danger"
          @click="confirmDeleteProjects"
          :loading="isDeletingProjects"
          :disabled="deleteProjectSelectedRows.length === 0 || isDeletingProjects">
          确认删除 ({{ deleteProjectSelectedRows.length }} 个项目)
        </el-button>
      </template>
    </el-dialog>

    <!-- 导入项目入口：导入项目 / 变更项目 -->
    <el-dialog
      v-model="importEntryDialogVisible"
      title="项目操作"
      width="760px"
      class="import-entry-dialog"
      :close-on-click-modal="false">
      <div class="import-excel-dialog">
        <div class="import-excel-title-row">
          <div class="import-excel-title-left">项目需求</div>
          <div class="import-excel-title-right">良率</div>
        </div>

        <div class="import-excel-body">
          <!-- 左：项目需求（2列 x 3行） -->
          <div class="iex-left">
            <div class="iex-left-grid">
              <!-- 行1 -->
              <div class="iex-cell">
                <el-button
                  class="import-entry-btn import-entry-btn--import"
                  size="large"
                  @click="openImportProjectDialogByMode('import')">
              导入项目
                </el-button>
              </div>
              <div class="iex-cell">
                <el-button
                  class="import-entry-btn import-entry-btn--change"
                  size="large"
                  @click="openImportProjectDialogByMode('change')">
                  变更项目
                </el-button>
              </div>

              <!-- 行2 -->
              <div class="iex-cell">
                <el-button
                  class="import-entry-btn import-entry-btn--primary"
                  size="large"
                  @click="openChangeDataPcSelectDialog">
                  变更数据
                </el-button>
              </div>
              <div class="iex-cell">
                <el-button
                  class="import-entry-btn import-entry-btn--danger"
                  size="large"
                  @click="importEntryDialogVisible = false; openDeleteProjectDialog()">
                  删除项目
                </el-button>
              </div>

              <!-- 行3：指定Beta~Ramp项目（只占左列，右列留空 cell） -->
              <div class="iex-cell">
                <el-button
                  class="import-entry-btn import-entry-btn--teal"
                  size="large"
                  @click="importEntryDialogVisible = false; openBetaRampDialog()">
                  指定Beta~Ramp项目
                </el-button>
              </div>
              <div class="iex-cell iex-cell--empty" aria-hidden="true"></div>
            </div>
          </div>

          <!-- 右：良率（1列 x 3行） -->
          <div class="iex-right">
            <div class="iex-right-grid">
              <div class="iex-cell iex-cell--yield">
                <el-button
                  class="import-entry-btn import-entry-btn--change"
                  size="large"
                  @click="importEntryDialogVisible = false; openYieldAddDialog()">
                  良率增加
                </el-button>
              </div>
              <div class="iex-cell iex-cell--yield">
                <el-button
                  class="import-entry-btn import-entry-btn--primary"
                  size="large"
                  @click="importEntryDialogVisible = false; openYieldEditDialog()">
                  良率修改
                </el-button>
              </div>
              <div class="iex-cell iex-cell--yield">
                <el-button
                  class="import-entry-btn import-entry-btn--danger"
                  size="large"
                  @click="importEntryDialogVisible = false; openYieldDeleteDialog()">
                  良率删除
                </el-button>
              </div>
              <div class="iex-cell iex-cell--empty" aria-hidden="true"></div>
            </div>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button class="dialog-btn-cancel" @click="importEntryDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="changeDataPcSelectDialogVisible"
      title="选择PC"
      width="620px"
      :close-on-click-modal="false">
      <div style="margin-bottom:10px;color:#64748b;">请选择一个PC后进入变更数据弹窗</div>
      <div class="change-data-pc-grid">
        <button
          v-for="pc in changeDataPcOptions"
          :key="pc"
          type="button"
          class="change-data-pc-btn"
          :class="{ active: changeDataPcCandidate === pc }"
          @click="selectChangeDataPcAndOpen(pc)">
          {{ pc }}
        </button>
      </div>
      <template #footer>
        <el-button @click="changeDataPcSelectDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 导入项目对话框 -->
    <el-dialog
      v-model="importProjectDialogVisible"
      width="95%"
      :close-on-click-modal="false"
      top="2vh"
      class="excel-dialog import-project-dialog">
      <template #header>
        <div class="dialog-header-custom import-project-header">
          <div class="import-header-top">
            <div class="dialog-title-with-buttons">
              <span class="dialog-title">{{ importProjectMode === 'change' ? '变更项目' : '导入数据' }}</span>
            </div>
          </div>
          <div class="import-header-sub">
            <div class="import-header-sub-left">
              <div v-if="importProjectMode !== 'change'" class="import-box import-box--actions">
                <el-tooltip :content="hasMergedImport ? '已合并，不可再次点击' : '将每3行合并为1行（仅可点击一次）'" placement="bottom">
                  <el-button
                    type="warning"
                    class="import-action-btn"
                    size="small"
                    :disabled="hasMergedImport || importProjectMode === 'change'"
                    @click="mergeImport">
                    合并
                  </el-button>
                </el-tooltip>
                <el-button
                  type="primary"
                  class="import-action-btn"
                  size="small"
                  :disabled="hasMergedImport || importProjectMode === 'change'"
                  @click="removeEmptyImportRows">
                  去空
                </el-button>
              </div>
              <div
                v-if="importProjectMode === 'change'"
                class="import-box import-box--switch">
                <span class="import-switch-label">显示已修改的数据行</span>
                <el-switch
                  v-model="importShowModifiedOnly"
                  inline-prompt
                  active-text="已修改"
                  inactive-text="全部"
                />
              </div>
            </div>
            <div class="dialog-header-info">
              <div class="import-box import-box--count">
                <span class="row-count">当前显示 {{ visibleImportIndexes.length }} 行</span>
              </div>
            </div>
          </div>
        </div>
      </template>
      <div class="excel-editor-container">
        <div class="excel-table-wrapper import-flow-green-table-wrap" ref="importTableWrapper" @paste="handleImportPaste" @keydown="handleImportKeyDown">
          <table class="excel-table" cellspacing="0" cellpadding="0">
            <thead>
              <tr>
                <th class="index-header" style="width: 50px; text-align: center;">序号</th>
                <th class="action-header" style="width: 60px;">操作</th>
                <th
                  v-for="(col, index) in importColumns"
                  :key="`import-header-${col.prop}-${index}`"
                  :style="{ width: (col.width || 150) + 'px', minWidth: (col.width || 150) + 'px' }">
                  <div class="excel-th-with-filter">
                    <span class="excel-th-label">{{ col.label }}</span>
                    <el-popover
                      :ref="(el) => setImportFilterPopoverRef(col.prop, el)"
                      placement="bottom-end"
                      :width="280"
                      trigger="click"
                      :focus-on-show="true"
                      @show="onImportFilterPopoverShow(col.prop)">
                      <template #reference>
                        <span
                          class="excel-th-filter-trigger"
                          :class="{ 'is-active': isImportHeaderFilterActive(col.prop) }"
                          @click.stop>
                          <el-icon><Filter /></el-icon>
                        </span>
                      </template>
                      <div class="detail-header-filter-panel" @mousedown.stop>
                        <el-input
                          v-model="importFilterSearch"
                          size="small"
                          clearable
                          placeholder="搜索值"
                          class="detail-header-filter-search"
                        />
                        <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                          <el-button
                            size="small"
                            :type="isImportFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                            :link="!isImportFilterDraftAllSelected(col.prop)"
                            @mousedown.prevent
                            @click.stop.prevent="toggleImportFilterDraft(col.prop)"
                          >全选</el-button>
                        </div>
                        <div class="detail-header-filter-list">
                          <el-checkbox-group
                            v-model="importHeaderFilterDraftAsArray"
                            @change="onImportHeaderCheckboxChange(col.prop)">
                            <div
                              v-for="opt in importHeaderFilterVisibleOptions"
                              :key="String(opt)"
                              class="detail-header-filter-row">
                              <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                            </div>
                          </el-checkbox-group>
                        </div>
                      </div>
                    </el-popover>
                  </div>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, rowIndex) in paginatedImportTableData"
                :key="`import-row-${getImportActualRowIndex(rowIndex)}`">
                <td class="index-cell" style="text-align: center; background-color: #f5f7fa;">{{ getImportDisplayRowNumber(rowIndex) }}</td>
                <td class="action-cell">
                  <div class="row-actions">
                    <el-tooltip content="向上插入一行" placement="top">
                      <el-button
                        type="text"
                        size="small"
                        :icon="ArrowUp"
                        @click.stop="insertImportRowAbove(getImportActualRowIndex(rowIndex))"
                        class="action-btn">
                      </el-button>
                    </el-tooltip>
                    <el-tooltip content="删除这一行" placement="top">
                      <el-button
                        type="text"
                        size="small"
                        :icon="Delete"
                        @click.stop="deleteImportRow(getImportActualRowIndex(rowIndex))"
                        class="action-btn delete-btn">
                      </el-button>
                    </el-tooltip>
                  </div>
                </td>
                <td
                  v-for="(col, colIndex) in importColumns"
                  :key="`import-cell-${rowIndex}-${colIndex}`"
                  :class="{
                    'editing': importEditingCell.rowIndex === getImportActualRowIndex(rowIndex) && importEditingCell.colIndex === colIndex,
                    'selected': importSelectedCell.rowIndex === getImportActualRowIndex(rowIndex) && importSelectedCell.colIndex === colIndex,
                    'modified-cell': importProjectMode === 'change' && isImportCellModified(getImportActualRowIndex(rowIndex), col.prop)
                  }"
                  @click="startImportEdit(getImportActualRowIndex(rowIndex), colIndex, col.prop)"
                  @keydown="handleImportCellKeyDown($event, getImportActualRowIndex(rowIndex), colIndex)">
                  <div class="cell-content" v-if="importEditingCell.rowIndex !== getImportActualRowIndex(rowIndex) || importEditingCell.colIndex !== colIndex">
                    {{ row[col.prop] || '' }}
                  </div>
                  <input
                    v-else
                    ref="importCellInput"
                    class="cell-input"
                    type="text"
                    v-model="row[col.prop]"
                    @blur="stopImportEdit"
                    @keydown.enter.prevent="moveToImportNextCell(getImportActualRowIndex(rowIndex), colIndex, true)"
                    @keydown.tab.prevent="moveToImportNextCell(getImportActualRowIndex(rowIndex), colIndex, false)"
                    @keydown.esc="stopImportEdit"
                    @keydown.arrow-up.prevent="moveToImportCell(getImportActualRowIndex(rowIndex) - 1, colIndex)"
                    @keydown.arrow-down.prevent="moveToImportCell(getImportActualRowIndex(rowIndex) + 1, colIndex)"
                    @keydown.arrow-left.prevent="moveToImportCell(getImportActualRowIndex(rowIndex), colIndex - 1)"
                    @keydown.arrow-right.prevent="moveToImportCell(getImportActualRowIndex(rowIndex), colIndex + 1)"
                  />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="excel-hint">
          <el-icon><InfoFilled /></el-icon>
          {{ importProjectMode === 'change'
            ? '提示：默认载入当前年份项目；可通过表头筛选快速定位并修改，提交时仅保存有变化的行。'
            : '提示：复制粘贴后请先点击「合并」将每3行合并为1行，再确认导入数据。'
          }}
        </div>
      </div>

      <div class="pagination-container" style="margin-top: 20px; display: flex; justify-content: center; padding: 0 20px;">
        <el-pagination
          v-model:current-page="importPageNum"
          v-model:page-size="importPageSize"
          :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
          :total="visibleImportIndexes.length"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleImportPageSizeChange"
          @current-change="handleImportPageChange">
        </el-pagination>
      </div>

      <template #footer>
        <el-button class="dialog-btn-cancel" @click="closeImportProjectDialog">取消</el-button>
        <el-button
          type="primary"
          class="dialog-btn-primary"
          @click="confirmImportProject"
          :loading="isImporting">
          {{ isImporting ? (importProjectMode === 'change' ? '变更中...' : '导入中...') : (importProjectMode === 'change' ? '确认变更' : '确认导入数据') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 上传模板对话框（仅保留最新一版） -->
    <el-dialog
      v-model="templateDialogVisible"
      title="上传模板"
      width="760px"
      :close-on-click-modal="false">
      <div class="template-toolbar">
        <FeishuUploadGate label="选择并上传模板">
          <el-upload
            :auto-upload="false"
            :limit="1"
            accept=".xlsx,.xls"
            :show-file-list="false"
            :on-change="handleTemplateFileChange">
            <el-button type="primary" :loading="templateUploading">
              <el-icon><Upload /></el-icon>
              {{ templateUploading ? '上传中...' : '选择并上传模板' }}
            </el-button>
          </el-upload>
        </FeishuUploadGate>
        <el-button type="success" @click="exportTemplateFile">
          <el-icon><Download /></el-icon>
          导出模板
        </el-button>
      </div>
      <div class="template-tip">
        <p><strong>联动说明：</strong>上传 → 可「导出模板」下载备份 →「导出数据」将按本模板填充（保留切片器）。须先上传再导出。</p>
        <p><strong>布局：</strong>第 1～10 行留给切片器与表头；系统从<strong>第 11 行</strong>起写入数据，表头以<strong>第 10 行</strong>为准做列匹配。</p>
        <p><strong>工作表名称</strong>须与下列 Tab 一致（否则该 sheet 不会填充）：{{ EXPORT_TEMPLATE_SHEET_NAMES.join('、') }}</p>
        <p class="template-tip-muted">多次上传使用同一分类，列表按时间取最新一条作为当前导出模板。</p>
      </div>
      <el-table
        :data="latestTemplateFile ? [latestTemplateFile] : []"
        v-loading="templateListLoading"
        border
        stripe
        max-height="320">
        <el-table-column prop="id" label="模板ID" width="100" align="center" />
        <el-table-column prop="file_name" label="文件名" min-width="280" show-overflow-tooltip />
        <el-table-column prop="upload_time" label="上传时间" width="180" align="center" />
        <el-table-column label="状态" width="120" align="center">
          <template #default>
            <el-tag type="success">当前版本</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!latestTemplateFile && !templateListLoading" class="template-empty">暂无模板，先上传后即可导出。</div>
      <template #footer>
        <el-button @click="closeTemplateDialog">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 良率管理对话框（删除 / 增加）-->
    <el-dialog
      v-model="yieldManageDialogVisible"
      title="良率管理"
      width="480px"
      :close-on-click-modal="false">
      <div class="yield-manage-buttons">
        <el-button type="danger" size="large" @click="openYieldDeleteDialog">
          <el-icon><Delete /></el-icon>
          删除
        </el-button>
        <el-button type="primary" size="large" @click="openYieldEditDialog">
          <el-icon><Edit /></el-icon>
          修改
        </el-button>
        <el-button type="success" size="large" @click="openYieldAddDialog">
          <el-icon><Plus /></el-icon>
          增加
        </el-button>
      </div>
      <template #footer>
        <el-button @click="yieldManageDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="yieldDeleteDialogVisible"
      title="良率删除（勾选）"
      width="92%"
      top="4vh"
      :close-on-click-modal="false">
      <el-table
        ref="yieldDeleteTableRef"
        :data="yieldDeleteDisplay"
        row-key="id"
        border
        height="560"
        table-layout="fixed"
        style="width: 100%"
        @selection-change="handleYieldDeleteSelectionChange"
        @header-dragend="(newWidth, _d, column) => saveYieldColumnWidth(column?.property, newWidth)">
        <el-table-column type="selection" width="54" reserve-selection :resizable="false" />
        <el-table-column type="index" label="序号" width="60" :resizable="false" :index="(index) => (yieldDeletePageNum - 1) * yieldDeletePageSize + index + 1" />
        <el-table-column
          v-for="col in YIELD_FIXED_COLUMNS"
          :key="`yield-delete-dim-${col.prop}`"
          :prop="col.prop"
          :label="col.label"
          :width="getYieldColumnWidth(col)"
          show-overflow-tooltip>
          <template #header>
            <div class="detail-col-header">
              <span class="detail-col-header-label">{{ col.label }}</span>
              <el-popover
                :ref="(el) => setYieldDeleteFilterPopoverRef(col.prop, el)"
                placement="bottom-end"
                :width="280"
                trigger="click"
                :focus-on-show="true"
                @show="onYieldDeleteFilterPopoverShow(col.prop)">
                <template #reference>
                  <span
                    class="detail-col-filter-trigger"
                    :class="{ 'is-active': isYieldDeleteHeaderFilterActive(col.prop) }"
                    @click.stop>
                    <el-icon><Filter /></el-icon>
                  </span>
                </template>
                <div class="detail-header-filter-panel" @mousedown.stop>
                  <el-input
                    v-model="yieldDeleteFilterSearch"
                    size="small"
                    clearable
                    placeholder="搜索值"
                    class="detail-header-filter-search"
                  />
                  <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                    <el-button
                      size="small"
                      :type="isYieldDeleteFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                      :link="!isYieldDeleteFilterDraftAllSelected(col.prop)"
                      @mousedown.prevent
                      @click.stop.prevent="toggleYieldDeleteFilterDraft(col.prop)"
                    >全选</el-button>
                  </div>
                  <div class="detail-header-filter-list">
                    <el-checkbox-group
                      v-model="yieldDeleteFilterDraftAsArray"
                      @change="onYieldDeleteHeaderCheckboxChange(col.prop)">
                      <div
                        v-for="opt in yieldDeleteFilterVisibleOptions"
                        :key="String(opt)"
                        class="detail-header-filter-row">
                        <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                      </div>
                    </el-checkbox-group>
                  </div>
                </div>
              </el-popover>
            </div>
          </template>
        </el-table-column>
        <el-table-column
          v-for="col in yieldTabDateTableColumns"
          :key="`yield-delete-date-${col.prop}`"
          :prop="col.prop"
          :label="col.label"
          :width="getYieldColumnWidth(col)"
          align="right"
          show-overflow-tooltip />
      </el-table>
      <div style="margin-top:12px;display:flex;justify-content:center;">
        <el-pagination
          v-model:current-page="yieldDeletePageNum"
          v-model:page-size="yieldDeletePageSize"
          :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
          :total="yieldDeleteTotal"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleYieldDeletePageSizeChange"
          @current-change="handleYieldDeletePageChange"
        />
      </div>
      <template #footer>
        <el-button @click="closeYieldDeleteDialog">取消</el-button>
        <el-button type="danger" :loading="isYieldDeletingBatch" @click="confirmYieldDeleteSelected">删除选中</el-button>
      </template>
    </el-dialog>

    <!-- 良率增加（导入）对话框 -->
    <el-dialog
      v-model="yieldAddDialogVisible"
      width="95%"
      :close-on-click-modal="false"
      top="2vh"
      class="excel-dialog"
      title="良率 - 增加数据">
      <div class="excel-editor-container">
        <div class="excel-table-wrapper import-flow-green-table-wrap" ref="yieldImportTableWrapper" @paste="handleYieldImportPaste" @keydown="handleYieldImportKeyDown">
          <table class="excel-table" cellspacing="0" cellpadding="0">
            <thead>
              <tr>
                <th class="index-header" style="width: 50px; text-align: center;">序号</th>
                <th class="action-header" style="width: 60px;">操作</th>
                <th
                  v-for="(col, index) in YIELD_TABLE_COLUMNS"
                  :key="`yield-import-header-${col.prop}-${index}`"
                  :style="{ width: (col.width || 100) + 'px', minWidth: (col.width || 100) + 'px' }">
                  {{ col.label }}
                  <span
                    class="excel-col-resizer"
                    @mousedown.stop.prevent="startYieldExcelColumnResize(col, $event)"
                    @click.stop.prevent
                  ></span>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, rowIndex) in paginatedYieldImportData"
                :key="`yield-import-row-${getYieldImportActualRowIndex(rowIndex)}`">
                <td class="index-cell" style="text-align: center; background-color: #f5f7fa;">{{ getYieldImportActualRowIndex(rowIndex) + 1 }}</td>
                <td class="action-cell">
                  <div class="row-actions">
                    <el-tooltip content="向上插入一行" placement="top">
                      <el-button type="text" size="small" :icon="ArrowUp" @click.stop="insertYieldImportRowAbove(getYieldImportActualRowIndex(rowIndex))" class="action-btn"></el-button>
                    </el-tooltip>
                    <el-tooltip content="删除这一行" placement="top">
                      <el-button type="text" size="small" :icon="Delete" @click.stop="deleteYieldImportRow(getYieldImportActualRowIndex(rowIndex))" class="action-btn delete-btn"></el-button>
                    </el-tooltip>
                  </div>
                </td>
                <td
                  v-for="(col, colIndex) in YIELD_TABLE_COLUMNS"
                  :key="`yield-import-cell-${rowIndex}-${colIndex}`"
                  :class="{
                    'editing': yieldImportEditingCell.rowIndex === getYieldImportActualRowIndex(rowIndex) && yieldImportEditingCell.colIndex === colIndex,
                    'selected': yieldImportSelectedCell.rowIndex === getYieldImportActualRowIndex(rowIndex) && yieldImportSelectedCell.colIndex === colIndex
                  }"
                  @click="startYieldImportEdit(getYieldImportActualRowIndex(rowIndex), colIndex, col.prop)"
                  @keydown="handleYieldImportCellKeyDown($event, getYieldImportActualRowIndex(rowIndex), colIndex)">
                  <div class="cell-content" v-if="yieldImportEditingCell.rowIndex !== getYieldImportActualRowIndex(rowIndex) || yieldImportEditingCell.colIndex !== colIndex">
                    {{ row[col.prop] || '' }}
                  </div>
                  <input
                    v-else
                    ref="yieldImportCellInput"
                    class="cell-input"
                    type="text"
                    v-model="row[col.prop]"
                    @blur="stopYieldImportEdit"
                    @keydown.enter.prevent="moveToYieldImportNextCell(getYieldImportActualRowIndex(rowIndex), colIndex, true)"
                    @keydown.tab.prevent="moveToYieldImportNextCell(getYieldImportActualRowIndex(rowIndex), colIndex, false)"
                    @keydown.esc="stopYieldImportEdit"
                    @keydown.arrow-up.prevent="moveToYieldImportCell(getYieldImportActualRowIndex(rowIndex) - 1, colIndex)"
                    @keydown.arrow-down.prevent="moveToYieldImportCell(getYieldImportActualRowIndex(rowIndex) + 1, colIndex)"
                    @keydown.arrow-left.prevent="moveToYieldImportCell(getYieldImportActualRowIndex(rowIndex), colIndex - 1)"
                    @keydown.arrow-right.prevent="moveToYieldImportCell(getYieldImportActualRowIndex(rowIndex), colIndex + 1)"
                  />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
      <div class="pagination-container" style="margin-top: 20px; display: flex; justify-content: center; padding: 0 20px;">
        <el-pagination
          v-model:current-page="yieldImportPageNum"
          v-model:page-size="yieldImportPageSize"
          :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
          :total="yieldImportTableData.length"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleYieldImportPageSizeChange"
          @current-change="handleYieldImportPageChange">
        </el-pagination>
      </div>
      <template #footer>
        <el-button @click="closeYieldAddDialog">取消</el-button>
        <el-button type="primary" @click="confirmYieldAdd" :loading="isYieldImporting">
          {{ isYieldImporting ? '保存中...' : '确认保存' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 良率修改对话框 -->
    <el-dialog
      v-model="yieldEditDialogVisible"
      width="95%"
      :close-on-click-modal="false"
      top="2vh"
      class="excel-dialog"
      title="良率 - 修改数据">
      <template #header>
        <div class="dialog-header-custom import-project-header">
          <div class="import-header-top">
            <div class="dialog-title-with-buttons">
              <span class="dialog-title">良率修改</span>
            </div>
          </div>
          <div class="import-header-sub">
            <div class="dialog-header-info">
              <div class="import-box import-box--count">
                <span class="row-count">
                  当前可见：{{ visibleYieldEditIndexes.length }} 行（总 {{ yieldEditTableData?.length || 0 }} 行） × {{ YIELD_TABLE_COLUMNS?.length || 0 }} 列
                </span>
              </div>
            </div>
          </div>
        </div>
      </template>
      <div class="excel-editor-container">
        <div class="excel-table-wrapper import-flow-green-table-wrap" ref="yieldEditTableWrapper" @paste="handleYieldEditPaste" @keydown="handleYieldEditKeyDown">
          <table class="excel-table" cellspacing="0" cellpadding="0">
            <thead>
              <tr>
                <th class="row-header" style="width: 60px;">序号</th>
                <th
                  v-for="(col, index) in YIELD_TABLE_COLUMNS"
                  :key="`yield-edit-header-${col.prop}-${index}`"
                  :style="{ width: (col.width || 100) + 'px', minWidth: (col.width || 100) + 'px' }">
                  <div class="excel-th-with-filter">
                    <span class="excel-th-label">{{ col.label }}</span>
                    <el-popover
                      :ref="(el) => setYieldEditFilterPopoverRef(col.prop, el)"
                      placement="bottom-end"
                      :width="280"
                      trigger="click"
                      :focus-on-show="true"
                      @show="onYieldEditFilterPopoverShow(col.prop)">
                      <template #reference>
                        <span
                          class="excel-th-filter-trigger"
                          :class="{ 'is-active': isYieldEditHeaderFilterActive(col.prop) }"
                          @click.stop>
                          <el-icon><Filter /></el-icon>
                        </span>
                      </template>
                      <div class="detail-header-filter-panel" @mousedown.stop>
                        <el-input
                          v-model="yieldEditFilterSearch"
                          size="small"
                          clearable
                          placeholder="搜索值"
                          class="detail-header-filter-search"
                        />
                        <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                          <el-button
                            size="small"
                            :type="isYieldEditFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                            :link="!isYieldEditFilterDraftAllSelected(col.prop)"
                            @mousedown.prevent
                            @click.stop.prevent="toggleYieldEditFilterDraft(col.prop)"
                          >全选</el-button>
                        </div>
                        <div class="detail-header-filter-list">
                          <el-checkbox-group
                            v-model="yieldEditFilterDraftAsArray"
                            @change="onYieldEditHeaderCheckboxChange(col.prop)">
                            <div
                              v-for="opt in yieldEditFilterVisibleOptions"
                              :key="String(opt)"
                              class="detail-header-filter-row">
                              <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                            </div>
                          </el-checkbox-group>
                        </div>
                      </div>
                    </el-popover>
                  </div>
                  <span
                    class="excel-col-resizer"
                    @mousedown.stop.prevent="startYieldExcelColumnResize(col, $event)"
                    @click.stop.prevent
                  ></span>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, rowIndex) in paginatedYieldEditTableData"
                :key="`yield-edit-row-${getYieldEditActualRowIndex(rowIndex)}`">
                <td class="row-header">
                  <span class="row-number">{{ getYieldEditDisplayRowNumber(rowIndex) }}</span>
                </td>
                <td
                  v-for="(col, colIndex) in YIELD_TABLE_COLUMNS"
                  :key="`yield-edit-cell-${getYieldEditActualRowIndex(rowIndex)}-${colIndex}`"
                  :class="{
                    'editing': yieldEditEditingCell.rowIndex === getYieldEditActualRowIndex(rowIndex) && yieldEditEditingCell.colIndex === colIndex,
                    'selected': yieldEditSelectedCell.rowIndex === getYieldEditActualRowIndex(rowIndex) && yieldEditSelectedCell.colIndex === colIndex
                  }"
                  @click="startYieldEdit(getYieldEditActualRowIndex(rowIndex), colIndex, col.prop)"
                  @keydown="handleYieldEditCellKeyDown($event, getYieldEditActualRowIndex(rowIndex), colIndex)">
                  <div class="cell-content" v-if="yieldEditEditingCell.rowIndex !== getYieldEditActualRowIndex(rowIndex) || yieldEditEditingCell.colIndex !== colIndex">
                    {{ row[col.prop] || '' }}
                  </div>
                  <input
                    v-else
                    ref="yieldEditCellInput"
                    class="cell-input"
                    type="text"
                    v-model="row[col.prop]"
                    @blur="stopYieldEdit"
                    @keydown.enter.prevent="moveToNextYieldEditCell(getYieldEditActualRowIndex(rowIndex), colIndex, true)"
                    @keydown.tab.prevent="moveToNextYieldEditCell(getYieldEditActualRowIndex(rowIndex), colIndex, false)"
                    @keydown.esc="stopYieldEdit"
                    @keydown.arrow-up.prevent="moveToYieldEditCell(getYieldEditActualRowIndex(rowIndex) - 1, colIndex)"
                    @keydown.arrow-down.prevent="moveToYieldEditCell(getYieldEditActualRowIndex(rowIndex) + 1, colIndex)"
                    @keydown.arrow-left.prevent="moveToYieldEditCell(getYieldEditActualRowIndex(rowIndex), colIndex - 1)"
                    @keydown.arrow-right.prevent="moveToYieldEditCell(getYieldEditActualRowIndex(rowIndex), colIndex + 1)"
                  />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
      <div class="pagination-container" style="margin-top: 20px; display: flex; justify-content: center; padding: 0 20px;">
        <el-pagination
          v-model:current-page="yieldEditPageNum"
          v-model:page-size="yieldEditPageSize"
          :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
          :total="visibleYieldEditIndexes.length"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleYieldEditPageSizeChange"
          @current-change="handleYieldEditPageChange">
        </el-pagination>
      </div>
      <template #footer>
        <el-button @click="closeYieldEditDialog">取消</el-button>
        <el-button type="primary" @click="confirmYieldEditSave" :loading="isYieldEditingSave">
          {{ isYieldEditingSave ? '保存中...' : '确认保存' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 变更数据对话框（头/表/尾同置于 dialog body，便于 v-loading 盖住整块；el-dialog 挂 body，全页遮罩盖不住） -->
    <el-dialog
      v-model="changeDataDialogVisible"
      width="95%"
      :close-on-click-modal="false"
      top="2vh"
      @close="closeChangeDataDialog"
      class="excel-dialog change-data-dialog--body-only">
      <div
        class="change-data-dialog-loading-root"
        v-loading="isRefreshingChangeData"
        element-loading-text="加载中..."
        element-loading-background="rgba(255, 255, 255, 0.72)">
        <div class="dialog-header-custom import-project-header change-data-header">
          <div class="import-header-top">
            <span class="dialog-title">变更数据</span>
            <div class="change-data-header-actions">
              <div class="import-box change-data-month-range-box">
                <span class="import-switch-label">月份范围</span>
                <el-date-picker
                  v-model="changeDataMonthRange"
                  type="monthrange"
                  size="small"
                  format="YYYY/MM"
                  value-format="YYYY-MM"
                  start-placeholder="开始月份"
                  end-placeholder="结束月份"
                  style="width: 230px;"
                  @change="onChangeDataMonthRangeChange"
                  clearable />
              </div>
              <div class="import-box import-box--switch change-data-header-switch">
                <span class="import-switch-label">显示已修改的数据行</span>
                <el-switch
                  v-model="changeDataShowModifiedOnly"
                  inline-prompt
                  active-text="已修改"
                  inactive-text="全部"
                />
              </div>
              <el-button
                type="primary"
                class="change-data-action-btn"
                :loading="isRefreshingChangeData"
                @click="refreshChangeDataDialogData">
                查询
              </el-button>
              <el-button
                type="primary"
                class="change-data-action-btn"
                :disabled="changeDataUndoStack.length === 0"
                @click="undoLastChangeDataStep">
                撤销上一步修改
              </el-button>
              <el-button type="info" class="change-data-action-btn" @click="openChangeDataLogDialog">
                修改记录
              </el-button>
              <el-button
                type="primary"
                class="change-data-action-btn change-data-expired-lock-btn"
                :class="{ 'is-active': changeDataExpiredLockEnabled }"
                @click="toggleChangeDataExpiredLock">
                锁定过期数据
              </el-button>
              <el-popover
                placement="bottom-start"
                :width="320"
                trigger="click">
                <template #reference>
                  <el-button type="danger" class="change-data-action-btn">隐藏列头</el-button>
                </template>
                <div style="max-height:260px;overflow:auto;">
                  <div style="margin-bottom:8px;color:#64748b;font-size:12px;">勾选=显示；取消勾选=隐藏</div>
                  <div v-for="col in changeDataHideableColumns" :key="`chg-hide-col-${col.prop}`" style="margin:6px 0;">
                    <el-checkbox
                      :model-value="isChangeDataColumnVisible(col.prop)"
                      @change="(val) => setChangeDataColumnVisible(col.prop, !!val)">
                      {{ col.label }}
                    </el-checkbox>
                  </div>
                </div>
              </el-popover>
              <el-button type="warning" class="change-data-action-btn" @click="openChangeDataCellNoteDialog">
                单元格备注
              </el-button>
            </div>
          </div>
        </div>
        <div class="excel-editor-container change-data-editor-flex">
        <div
          class="excel-table-wrapper import-flow-green-table-wrap"
          ref="changeDataTableWrapper"
          tabindex="-1"
          @contextmenu.prevent="onChangeDataTableContextMenu"
          @paste="handleChangeDataPaste"
          @keydown="handleChangeDataKeyDown">
          <table class="excel-table" cellspacing="0" cellpadding="0">
            <thead>
              <tr>
                <th class="row-header" :style="getChangeDataRowHeaderStickyStyle(true)">序号</th>
                <th class="change-data-yield-match-header" :style="getChangeDataYieldMatchHeaderStyle()">
                  <span class="excel-th-label">良率匹配</span>
                </th>
                <th
                  v-for="(col, index) in changeDataVisibleColumns"
                  :key="`change-header-${col.prop}-${index}`"
                  :style="getChangeDataHeaderCellStyle(col, index)">
                  <div v-if="isChangeDataColumnHeaderFilterable(col.prop)" class="excel-th-with-filter">
                    <span class="excel-th-label">{{ col.label }}</span>
                    <el-popover
                      :ref="(el) => setChangeDataFilterPopoverRef(col.prop, el)"
                      placement="bottom-end"
                      :width="280"
                      trigger="click"
                      :focus-on-show="true"
                      @show="onChangeDataFilterPopoverShow(col.prop)">
                      <template #reference>
                        <span
                          class="excel-th-filter-trigger"
                          :class="{ 'is-active': isChangeDataHeaderFilterActive(col.prop) }"
                          @click.stop>
                          <el-icon><Filter /></el-icon>
                        </span>
                      </template>
                      <div class="detail-header-filter-panel" @mousedown.stop>
                        <el-input
                          v-model="changeDataFilterSearch"
                          size="small"
                          clearable
                          placeholder="搜索值"
                          class="detail-header-filter-search"
                        />
                        <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                          <el-button
                            size="small"
                            :type="isChangeDataFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                            :link="!isChangeDataFilterDraftAllSelected(col.prop)"
                            @mousedown.prevent
                            @click.stop.prevent="toggleChangeDataFilterDraft(col.prop)"
                          >全选</el-button>
                        </div>
                        <div class="detail-header-filter-list">
                          <el-checkbox-group
                            v-model="changeDataFilterDraftAsArray"
                            @change="onChangeDataHeaderCheckboxChange(col.prop)">
                            <div
                              v-for="opt in changeDataFilterVisibleOptions"
                              :key="String(opt)"
                              class="detail-header-filter-row">
                              <el-checkbox :label="opt">{{ displayDetailFilterKey(opt) }}</el-checkbox>
                            </div>
                          </el-checkbox-group>
                        </div>
                      </div>
                    </el-popover>
                  </div>
                  <template v-else>{{ col.label }}</template>
                  <span
                    class="excel-col-resizer"
                    @mousedown.stop.prevent="startChangeDataHeaderResize(col.prop, $event)"
                    @click.stop.prevent
                  ></span>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, rowIndex) in paginatedChangeDataTableData"
                :key="`change-row-${getChangeDataActualRowIndex(rowIndex)}`">
                <td class="row-header" :style="getChangeDataRowHeaderStickyStyle(false)">
                  <span class="row-number">{{ getChangeDataDisplayRowNumber(rowIndex) }}</span>
                </td>
                <td
                  class="change-data-yield-match-cell"
                  :class="{
                    'is-yield-matched': isChangeDataRowYieldMatched(row),
                    'is-yield-unmatched': getChangeDataYieldMatchDisplayText(row) === '否'
                  }"
                  :style="getChangeDataYieldMatchCellStickyStyle()"
                  :data-change-row="getChangeDataActualRowIndex(rowIndex)"
                  @mousedown.stop
                  @click.stop>
                  <div class="cell-content">{{ getChangeDataYieldMatchDisplayText(row) }}</div>
                </td>
                <template
                  v-for="(col, colIndex) in changeDataVisibleColumns"
                  :key="`change-cell-wrap-${getChangeDataActualRowIndex(rowIndex)}-${colIndex}`">
                  <td
                    v-if="isChangeDataMergeColumn(col.prop) && getChangeDataMergeRowspan(rowIndex) > 0"
                    :key="`change-cell-merge-${getChangeDataActualRowIndex(rowIndex)}-${colIndex}`"
                    class="detail-merge-dim-cell"
                    :rowspan="getChangeDataMergeRowspan(rowIndex)"
                    :data-change-row="getChangeDataActualRowIndex(rowIndex)"
                    :data-change-col="colIndex"
                    :style="getChangeDataCellFullStyle(row, col, colIndex)"
                    :class="{
                      editing: changeDataEditingCell.rowIndex === getChangeDataActualRowIndex(rowIndex) && changeDataEditingCell.colIndex === colIndex,
                      selected: isChangeDataCellInSelection(getChangeDataActualRowIndex(rowIndex), colIndex)
                    }"
                    @click="onChangeDataCellClick($event, getChangeDataActualRowIndex(rowIndex), colIndex, col.prop)"
                    @mousedown="onChangeDataCellMouseDown($event, getChangeDataActualRowIndex(rowIndex), colIndex)"
                    @mouseenter="onChangeDataCellMouseEnter($event, getChangeDataActualRowIndex(rowIndex), colIndex)"
                    @keydown="handleChangeDataCellKeyDown($event, getChangeDataActualRowIndex(rowIndex), colIndex)">
                    <span v-if="hasDetailCellNote(row, col?.prop)" class="detail-note-marker"></span>
                    <div
                      v-if="changeDataEditingCell.rowIndex !== getChangeDataActualRowIndex(rowIndex) || changeDataEditingCell.colIndex !== colIndex"
                      class="cell-content">
                      {{ row[col.prop] || '' }}
                    </div>
                    <input
                      v-else
                      ref="changeDataCellInput"
                      class="cell-input"
                      type="text"
                      v-model="row[col.prop]"
                      @input="onChangeDataWeekInput($event, row, col.prop)"
                      @keydown="onChangeDataCellInputCopyKeydown"
                      @blur="handleChangeDataCellBlur(getChangeDataActualRowIndex(rowIndex), colIndex, col.prop, row)"
                      @keydown.enter.prevent.stop
                      @keydown.tab.prevent="moveToNextChangeDataCell(getChangeDataActualRowIndex(rowIndex), colIndex, false)"
                      @keydown.esc="stopChangeDataEdit"
                      @keydown.arrow-up.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex) - 1, colIndex)"
                      @keydown.arrow-down.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex) + 1, colIndex)"
                      @keydown.arrow-left.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex), colIndex - 1)"
                      @keydown.arrow-right.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex), colIndex + 1)"
                    />
                  </td>
                  <td
                    v-else-if="!isChangeDataMergeColumn(col.prop)"
                    :key="`change-cell-${getChangeDataActualRowIndex(rowIndex)}-${colIndex}`"
                    :data-change-row="getChangeDataActualRowIndex(rowIndex)"
                    :data-change-col="colIndex"
                    :style="getChangeDataCellFullStyle(row, col, colIndex)"
                    :class="{
                      editing: changeDataEditingCell.rowIndex === getChangeDataActualRowIndex(rowIndex) && changeDataEditingCell.colIndex === colIndex,
                      selected: isChangeDataCellInSelection(getChangeDataActualRowIndex(rowIndex), colIndex)
                    }"
                    @click="onChangeDataCellClick($event, getChangeDataActualRowIndex(rowIndex), colIndex, col.prop)"
                    @mousedown="onChangeDataCellMouseDown($event, getChangeDataActualRowIndex(rowIndex), colIndex)"
                    @mouseenter="onChangeDataCellMouseEnter($event, getChangeDataActualRowIndex(rowIndex), colIndex)"
                    @keydown="handleChangeDataCellKeyDown($event, getChangeDataActualRowIndex(rowIndex), colIndex)">
                    <span v-if="hasDetailCellNote(row, col?.prop)" class="detail-note-marker"></span>
                    <div
                      v-if="changeDataEditingCell.rowIndex !== getChangeDataActualRowIndex(rowIndex) || changeDataEditingCell.colIndex !== colIndex"
                      class="cell-content">
                      {{ row[col.prop] || '' }}
                    </div>
                    <input
                      v-else
                      ref="changeDataCellInput"
                      class="cell-input"
                      type="text"
                      v-model="row[col.prop]"
                      @input="onChangeDataWeekInput($event, row, col.prop)"
                      @keydown="onChangeDataCellInputCopyKeydown"
                      @blur="handleChangeDataCellBlur(getChangeDataActualRowIndex(rowIndex), colIndex, col.prop, row)"
                      @keydown.enter.prevent.stop
                      @keydown.tab.prevent="moveToNextChangeDataCell(getChangeDataActualRowIndex(rowIndex), colIndex, false)"
                      @keydown.esc="stopChangeDataEdit"
                      @keydown.arrow-up.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex) - 1, colIndex)"
                      @keydown.arrow-down.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex) + 1, colIndex)"
                      @keydown.arrow-left.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex), colIndex - 1)"
                      @keydown.arrow-right.prevent="onChangeDataArrowNav($event, getChangeDataActualRowIndex(rowIndex), colIndex + 1)"
                    />
                  </td>
                </template>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="excel-hint change-data-hint">
          <div class="change-data-hint-left">
          <div class="fill-rule-trigger op-manual-trigger" role="button" tabindex="0" @click="openPageManualDialog" @keydown.enter.prevent="openPageManualDialog">
            <el-icon class="hint-icon"><InfoFilled /></el-icon>
            <span class="hint-label">操作说明书</span>
          </div>
          <el-tooltip
            placement="top-start"
            effect="light"
            popper-class="fill-rule-tooltip"
            :show-after="200">
            <template #content>
              <div class="fill-rule-content">
                <div class="fill-rule-title">填写规则：</div>
                <div class="fill-rule-list">1、B-C辅助列下拉公式；</div>
                <div class="fill-rule-list">2、Output根据制程周期填写公式，已投产根据Real Input计算，未投入根据Plan Input计算；</div>
                <div class="fill-rule-list">3、Module投入需匹配光学产出，特殊情况可备注说明；</div>
                <div class="fill-rule-list">4、同一项目苏州投产与泰国产投请保持项目名称与项目代码一致；</div>
                <div class="fill-rule-list">5、如有新增项目需在产出VS订单sheet同步增加。</div>
              </div>
            </template>
            <div class="fill-rule-trigger">
              <el-icon class="hint-icon"><InfoFilled /></el-icon>
              <span class="hint-label">填写规则</span>
            </div>
          </el-tooltip>
          <el-tooltip
            placement="top-start"
            effect="light"
            popper-class="formula-rule-tooltip"
            :show-after="200">
            <template #content>
              <div class="fill-rule-content">
                <div class="fill-rule-title">公式规则：</div>
                <div class="fill-rule-list">1、优先级：手填值 > 公式生成值 > Plan Output 行默认底色 > 空白。</div>
                <div class="fill-rule-list">2、Plan Output：已投产（Real Input &gt; 0）时，Plan Output = Real Input × 良率。</div>
                <div class="fill-rule-list">3、Plan Output：未投产时，Plan Output = Plan Input × 良率。</div>
                <div class="fill-rule-list">4、模块 Plan Input 同步：将光学 Plan Output 按映射关系汇总后，回填到对应模块 Plan Input（1000-Lab→1000-Lab；5000-Lab→5000-Lab；1000-MFG→5000-MFG；5000-MFG→5000-MFG，其中 5000-MFG 为多来源映射，按来源累加后回填）。</div>
              </div>
            </template>
            <div class="fill-rule-trigger">
              <el-icon class="hint-icon"><InfoFilled /></el-icon>
              <span class="hint-label">公式规则</span>
            </div>
          </el-tooltip>
          <div class="fill-color-legend">
            <div class="legend-item">
              <span class="legend-swatch legend-manual"></span>
              <span class="legend-text">手填值（Plan Output）</span>
            </div>
            <div class="legend-item">
              <span class="legend-swatch legend-formula"></span>
              <span class="legend-text">公式生成（Plan Output）</span>
            </div>
            <div class="legend-item">
              <span class="legend-swatch legend-row-default"></span>
              <span class="legend-text">Plan Output 行默认（无值）</span>
            </div>
            <div class="legend-item">
              <span class="legend-swatch legend-empty"></span>
              <span class="legend-text">其他单元格无底色</span>
            </div>
          </div>
          </div>
          <div class="import-box import-box--count change-data-stats-box">
            <span class="row-count change-data-dialog-stats">
              选中：{{ changeDataSelectionStats.spanRows }} 行 × {{ changeDataSelectionStats.spanCols }} 列
              <span class="change-data-selection-status__sep">|</span>
              选中：{{ changeDataSelectionStats.cellCount }} 格
              <span class="change-data-selection-status__sep">|</span>
              计数：{{ changeDataSelectionStats.numericCount }}
              <span class="change-data-selection-status__sep">|</span>
              求和：{{ changeDataSelectionStats.numericCount > 0 ? formatChangeDataSelectionSum(changeDataSelectionStats.sum) : '—' }}
            </span>
          </div>
        </div>
        </div>
        <div class="change-data-dialog-footer-row">
          <div class="change-data-dialog-footer-pagination">
            <el-pagination
              v-model:current-page="changeDataPageNum"
              v-model:page-size="changeDataPageSize"
              :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
              :total="visibleChangeDataIndexes.length"
              layout="total, sizes, prev, pager, next, jumper"
              @size-change="handleChangeDataPageSizeChange"
              @current-change="handleChangeDataPageChange">
            </el-pagination>
          </div>
          <div class="change-data-dialog-footer-actions">
            <el-button @click="closeChangeDataDialog">取消</el-button>
            <el-button type="primary" @click="confirmChangeData" :loading="isSubmittingChangeData">
              {{ isSubmittingChangeData ? '提交中...' : '确认' }}
            </el-button>
          </div>
        </div>
      </div>
    </el-dialog>

    <el-dialog
      v-model="detailCellNoteDialogVisible"
      title="单元格备注"
      width="680px"
      :close-on-click-modal="true">
      <div class="detail-note-meta">
        <span>列：{{ detailCellNoteContext.columnKey || '-' }}</span>
        <span>项目：{{ detailCellNoteContext.projectName || '-' }}（{{ detailCellNoteContext.projectCode || '-' }}）</span>
      </div>
      <div class="detail-note-add">
        <el-input
          v-model="detailCellNoteDraft"
          type="textarea"
          :rows="3"
          maxlength="1000"
          show-word-limit
          placeholder="请输入备注内容"
        />
        <el-button type="primary" @click="addDetailCellNote" :loading="detailCellNoteSubmitting">新增备注</el-button>
      </div>
      <div class="detail-note-list" v-loading="detailCellNoteLoading">
        <div v-if="!detailCellNotes.length" class="detail-note-empty">暂无备注</div>
        <div v-for="note in detailCellNotes" :key="note.id" class="detail-note-item">
          <div class="detail-note-item__meta">
            <span>{{ formatTimeHms(note.createdAt) }}</span>
            <el-button link type="danger" @click="deleteDetailCellNote(note.id)">删除</el-button>
          </div>
          <div class="detail-note-item__content">{{ note.noteContent }}</div>
        </div>
      </div>
    </el-dialog>

    <el-dialog
      v-model="summaryWeeklyNoteDialogVisible"
      title="汇总差异备注"
      width="78vw"
      top="6vh"
      class="summary-weekly-note-dialog"
      :close-on-click-modal="true">
      <div class="detail-note-meta">
        <span>周日期：{{ summaryWeeklyNoteDialogColumn || '-' }}</span>
        <span>{{ summaryWeeklyNoteDialogGroupLabel || '-' }}</span>
      </div>
      <el-table
        :data="summaryWeeklyNoteDialogRows"
        class="lplan-delete-project-table"
        border
        height="60vh"
        style="width: 100%;">
        <el-table-column prop="PC" label="PC" width="110" />
        <el-table-column prop="projectName" label="项目名称" min-width="220" />
        <el-table-column prop="planInput" label="Plan Input" width="140" align="right" />
        <el-table-column prop="realInput" label="Real Input" width="140" align="right" />
        <el-table-column prop="diffValue" label="差值" width="120" align="right" />
        <el-table-column prop="noteContent" label="备注" min-width="360">
          <template #default="{ row }">
            <div class="summary-weekly-note-content">{{ row.noteContent }}</div>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <el-dialog
      v-model="exportModeDialogVisible"
      title="导出选项"
      width="420px"
      :close-on-click-modal="true">
      <div class="export-mode-dialog-tip">请选择导出方式</div>
      <div class="export-mode-dialog-month-range">
        <div class="export-mode-dialog-month-range__label">月份范围（用于导出表头）：</div>
        <el-date-picker
          v-model="exportModeMonthRange"
          type="monthrange"
          format="YYYY/MM"
          value-format="YYYY-MM"
          start-placeholder="开始月份"
          end-placeholder="结束月份"
          :clearable="false"
          style="width: 100%;"
        />
      </div>
      <div class="export-mode-dialog-actions">
        <el-button type="primary" @click="handleExportModeSelect('all')">导出全数据</el-button>
        <el-button type="success" @click="handleExportModeSelect('filtered')">按筛选导出</el-button>
        <el-button
          v-if="!exportModeFromLog"
          type="warning"
          @click="handleExportModeSelect('node')">
          选择节点导出
        </el-button>
      </div>
    </el-dialog>

    <!-- 变更数据修改记录对话框（项目 + 变更数据栏） -->
    <el-dialog
      v-model="changeDataLogDialogVisible"
      width="92%"
      :close-on-click-modal="false"
      top="5vh"
      class="excel-dialog">
      <template #header>
        <div class="dialog-header-custom">
          <div class="dialog-title-with-buttons">
            <span class="dialog-title">变更数据修改记录</span>
          </div>
          <span class="row-count">
            共 {{ changeDataLogTotal }} 条
          </span>
        </div>
      </template>

      <div class="change-data-log-toolbar">
        <span class="change-data-log-toolbar__label">操作时间</span>
        <div class="change-data-log-time-pickers">
          <el-date-picker
            v-model="changeDataLogTimeStart"
            type="datetime"
            placeholder="开始时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="MM-DD HH:mm"
            clearable
            class="change-data-log-dt"
            @change="onChangeDataLogTimePickerChange"
          />
          <span class="change-data-log-time-sep">至</span>
          <el-date-picker
            v-model="changeDataLogTimeEnd"
            type="datetime"
            placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="MM-DD HH:mm"
            clearable
            class="change-data-log-dt"
            @change="onChangeDataLogTimePickerChange"
          />
        </div>
        <el-button size="small" type="primary" @click="queryChangeDataLogList">查询</el-button>
        <el-button size="small" link type="primary" @click="clearChangeDataLogTimeFilter">清空时间</el-button>
      </div>

      <el-table
        v-loading="changeDataLogLoading"
        :data="changeDataLogList"
        :row-class-name="changeDataLogTableRowClassName"
        border
        size="small"
        height="520">
        <el-table-column prop="createdAt" label="操作时间" width="168">
          <template #default="{ row }">
            {{ formatTimeHms(row?.createdAt) }}
          </template>
        </el-table-column>
        <el-table-column prop="operationId" label="批次" width="180" show-overflow-tooltip />
        <el-table-column prop="PC" label="PC" width="86" show-overflow-tooltip />
        <el-table-column prop="项目名称" label="项目名称" min-width="220" show-overflow-tooltip />
        <el-table-column prop="项目代码" label="项目代码" width="140" show-overflow-tooltip />
        <el-table-column prop="Item" label="Item" width="120" show-overflow-tooltip />
        <el-table-column prop="affectedProjects" label="项目数" width="86" />
        <el-table-column prop="affectedRows" label="影响行数" width="96" />
        <el-table-column label="变更列" min-width="260">
          <template #default="{ row }">
            <span>{{ row.changedPeriodCount || 0 }} 列</span>
            <span style="color:#999;margin-left:10px;">
              {{ formatChangedKeysPreview(row.changedPeriodKeys) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300">
          <template #default="{ row }">
            <template v-if="!row?.obsolete && String(row?.changeType || '').toUpperCase() !== 'ROLLBACK'">
              <el-button type="text" size="small" @click="openChangeDataLogDetail(row.id)">查看明细</el-button>
              <el-button type="text" size="small" @click="exportCutoffFromLog(row.createdAt)">导出该时点</el-button>
            </template>
          </template>
        </el-table-column>
      </el-table>

      <div class="change-data-log-pagination" style="margin-top:14px;display:flex;justify-content:center;">
        <el-pagination
          v-model:current-page="changeDataLogPageNum"
          v-model:page-size="changeDataLogPageSize"
          :page-sizes="UNIFIED_PAGE_SIZE_OPTIONS"
          :total="changeDataLogTotal"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleChangeDataLogPageSizeChange"
          @current-change="handleChangeDataLogPageChange"
        />
      </div>

      <template #footer>
        <el-button @click="closeChangeDataLogDialog">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 变更数据修改明细对话框 -->
    <el-dialog
      v-model="changeDataLogDetailDialogVisible"
      width="82%"
      :close-on-click-modal="false"
      top="8vh"
      class="excel-dialog">
      <template #header>
        <div class="dialog-header-custom">
          <div class="dialog-title-with-buttons">
            <span class="dialog-title">变更明细</span>
          </div>
        </div>
      </template>

      <div class="change-log-detail-top" style="margin-bottom:14px;">
        <div style="margin-bottom:8px;">
          批次：{{ changeDataLogDetail?.operationId || '-' }} |
          影响项目：{{ changeDataLogDetail?.affectedProjects ?? 0 }} |
          影响行：{{ changeDataLogDetail?.affectedRows ?? 0 }}
        </div>
        <div style="color:#64748b;font-size:12px;">
          类型：{{ changeDataLogDetail?.changeType || '-' }} |
          时间：{{ formatTimeHms(changeDataLogDetail?.createdAt) }}
          <span v-if="changeDataLogDetail?.obsolete" style="margin-left:10px;color:#94a3b8;">（已失效）</span>
        </div>
      </div>

      <el-table
        :data="changeDataLogDetailRows"
        border
        size="small"
        height="520">
        <el-table-column prop="项目名称" label="项目名称" min-width="100" show-overflow-tooltip />
        <el-table-column prop="项目代码" label="项目代码" width="96" show-overflow-tooltip />
        <el-table-column prop="Item" label="Item" width="92" show-overflow-tooltip />
        <el-table-column prop="厂区" label="厂区" width="72" />
        <el-table-column prop="线别" label="线别" width="72" />
        <el-table-column prop="制程" label="制程" width="80" />
        <el-table-column prop="label" label="日期列" min-width="100" />
        <el-table-column prop="beforeVal" label="变更前" min-width="120" />
        <el-table-column prop="afterVal" label="变更后" min-width="120" />
      </el-table>

      <template #footer>
        <el-button @click="closeChangeDataLogDetailDialog">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="changeDataRestorePreviewDialogVisible"
      width="82%"
      :close-on-click-modal="false"
      top="8vh"
      class="excel-dialog">
      <template #header>
        <div class="dialog-header-custom">
          <div class="dialog-title-with-buttons">
            <span class="dialog-title">恢复预览</span>
          </div>
        </div>
      </template>

      <div class="change-log-detail-top" style="margin-bottom:14px;">
        <div style="margin-bottom:8px;">
          批次链：{{ (changeDataRestorePreview?.rolledBackOperations || []).join(' -> ') || '-' }} |
          影响项目：{{ changeDataRestorePreview?.affectedProjects ?? 0 }} |
          影响行：{{ changeDataRestorePreview?.affectedRows ?? 0 }}
        </div>
        <div style="color:#64748b;font-size:12px;">
          说明：按列表顺序逐条恢复（第1行 -> 第2行 -> ... -> 当前行）
        </div>
        <div style="color:#64748b;font-size:12px;margin-top:4px;">
          变更前=当前值，变更后=回滚后值（目标节点前）
        </div>
      </div>

      <el-table
        :data="changeDataRestorePreviewRows"
        border
        size="small"
        height="520">
        <el-table-column prop="项目名称" label="项目名称" min-width="100" show-overflow-tooltip />
        <el-table-column prop="项目代码" label="项目代码" width="96" show-overflow-tooltip />
        <el-table-column prop="Item" label="Item" width="92" show-overflow-tooltip />
        <el-table-column prop="厂区" label="厂区" width="72" />
        <el-table-column prop="线别" label="线别" width="72" />
        <el-table-column prop="制程" label="制程" width="80" />
        <el-table-column prop="label" label="日期列" min-width="100" />
        <el-table-column prop="key" label="Key" min-width="160" show-overflow-tooltip />
        <el-table-column prop="beforeVal" label="变更前" min-width="120" />
        <el-table-column prop="afterVal" label="变更后" min-width="120" />
      </el-table>

      <template #footer>
        <el-button @click="closeChangeDataRestorePreviewDialog">取消</el-button>
        <el-button type="warning" @click="submitRestoreFromChangeLog">确定回滚</el-button>
      </template>
    </el-dialog>

    <Teleport to="body">
      <div
        v-if="changeDataContextMenu.visible"
        class="change-data-ctx-backdrop"
        @mousedown="closeChangeDataContextMenu"
      />
      <ul
        v-if="changeDataContextMenu.visible"
        class="change-data-ctx-menu"
        role="menu"
        :style="{ left: changeDataContextMenu.x + 'px', top: changeDataContextMenu.y + 'px' }"
        @mousedown.stop>
        <li class="change-data-ctx-menu__item" role="menuitem" tabindex="-1" @mousedown.prevent="onChangeDataCtxMenuCopy">
          <span class="change-data-ctx-menu__icon" aria-hidden="true"><el-icon :size="16"><DocumentCopy /></el-icon></span>
          <span class="change-data-ctx-menu__label">复制</span>
        </li>
        <li class="change-data-ctx-menu__item" role="menuitem" tabindex="-1" @mousedown.prevent="onChangeDataCtxMenuPaste">
          <span class="change-data-ctx-menu__icon" aria-hidden="true"><el-icon :size="16"><DocumentAdd /></el-icon></span>
          <span class="change-data-ctx-menu__label">粘贴</span>
        </li>
        <li class="change-data-ctx-menu__item" role="menuitem" tabindex="-1" @mousedown.prevent="onChangeDataCtxMenuClear">
          <span class="change-data-ctx-menu__icon" aria-hidden="true"><el-icon :size="16"><Delete /></el-icon></span>
          <span class="change-data-ctx-menu__label">清空</span>
        </li>
        <li class="change-data-ctx-menu__item" role="menuitem" tabindex="-1" @mousedown.prevent="onChangeDataCtxMenuFillZero">
          <span class="change-data-ctx-menu__icon" aria-hidden="true"><el-icon :size="16"><Coin /></el-icon></span>
          <span class="change-data-ctx-menu__label">输入 0</span>
        </li>
      </ul>
    </Teleport>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { ElMessage, ElLoading, ElMessageBox } from 'element-plus'
import { InfoFilled, Plus, Delete, ArrowUp, ArrowDown, Upload, Close, Download, Search, Edit, Filter, DocumentCopy, DocumentAdd, Coin } from '@element-plus/icons-vue'
import * as XLSX from 'xlsx'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import {
  getDemandPlanDataByRange,
  getDemandPlanChangeDialogData,
  getDemandPlanYieldData,
  saveDemandPlanProjects,
  updateDemandPlanProjects,
  saveDemandPlanChangeData,
  getDemandPlanChangeDataLogList,
  getDemandPlanChangeDataLogDetail,
  getDemandPlanChangeDataLogRestorePreview,
  restoreDemandPlanChangeDataLog,
  addDemandPlanCellNote,
  deleteDemandPlanCellNote,
  deleteDemandPlanProjects,
  saveDemandPlanYieldData,
  updateDemandPlanYieldData,
  deleteAllDemandPlanYieldData,
  deleteDemandPlanYieldData,
  getBetaRampListByRange,
  saveBetaRampProjects,
  getExcelFileList,
  uploadExcelTemplate,
  downloadExcelTemplate,
  exportDemandPlanStyled,
  DEMAND_PLAN_EXPORT_TEMPLATE_CATEGORY,
  getDemandPlanPageManualMeta,
  uploadDemandPlanPageManualCover,
  uploadDemandPlanPageManualPptx,
  getDemandPlanPageManualCoverUrl,
  getDemandPlanPageManualPptxUrl
} from '../api/poi'

const activeTab = ref('detail')
const demandPlanTabsRef = ref(null)

// ========== 页面说明书 ==========
const pageManualDialogVisible = ref(false)
const pageManualCoverUrl = ref('')
const pageManualCoverPreviewList = computed(() => (pageManualCoverUrl.value ? [pageManualCoverUrl.value] : []))
const pageManualPptUrl = ref('')
const pageManualHasPptx = ref(false)
const pageManualCoverInputRef = ref(null)
const pageManualPptInputRef = ref(null)

function applyPageManualFromMeta (meta) {
  const m = meta && typeof meta === 'object' ? meta : {}
  const v = m.version != null ? m.version : 0
  revokePageManualCoverIfNeeded()
  pageManualCoverUrl.value = m.hasCover ? getDemandPlanPageManualCoverUrl(v) : ''
  pageManualHasPptx.value = !!m.hasPptx
  pageManualPptUrl.value = m.hasPptx ? getDemandPlanPageManualPptxUrl(v) : ''
}

function revokePageManualCoverIfNeeded () {
  const u = pageManualCoverUrl.value
  if (u && String(u).startsWith('blob:')) {
    try {
      URL.revokeObjectURL(u)
    } catch (_) { /* noop */ }
  }
}

function resetPageManualState () {
  revokePageManualCoverIfNeeded()
  pageManualCoverUrl.value = ''
  pageManualHasPptx.value = false
  pageManualPptUrl.value = ''
}

async function openPageManualDialog () {
  pageManualDialogVisible.value = true
  await nextTick()
  try {
    const meta = await getDemandPlanPageManualMeta()
    applyPageManualFromMeta(meta || {})
  } catch (e) {
    console.error('加载页面说明书元信息失败', e)
    ElMessage.warning('加载已保存的页面说明书失败，仍可本地上传')
  }
}

function triggerPageManualCoverSelect () {
  pageManualCoverInputRef.value?.click()
}

function triggerPageManualPptSelect () {
  pageManualPptInputRef.value?.click()
}

async function onPageManualCoverFileChange (e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  if (!file.type || !file.type.startsWith('image/')) {
    ElMessage.warning('请选择图片文件作为首图')
    return
  }
  try {
    const meta = await uploadDemandPlanPageManualCover(file)
    applyPageManualFromMeta(meta || {})
    ElMessage.success('首图已保存到服务器')
  } catch (err) {
    ElMessage.error('首图上传失败：' + (err?.message || '未知错误'))
  }
}

async function onPageManualPptxFileChange (e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  const name = (file.name || '').toLowerCase()
  if (!name.endsWith('.pptx')) {
    ElMessage.warning('请上传 .pptx 文件')
    return
  }
  try {
    const meta = await uploadDemandPlanPageManualPptx(file)
    applyPageManualFromMeta(meta || {})
    ElMessage.success('pptx 已保存到服务器')
  } catch (err) {
    ElMessage.error('pptx 上传失败：' + (err?.message || '未知错误'))
  }
}

function downloadPageManualPptx () {
  if (!pageManualPptUrl.value) {
    ElMessage.warning('暂无可下载的 pptx')
    return
  }
  window.open(pageManualPptUrl.value, '_blank')
}

watch(pageManualDialogVisible, (visible) => {
  if (!visible) resetPageManualState()
})

/** 全页遮罩：Tab 切换、查询、改年份、切片器/表头筛选等耗时操作时显示 */
const demandPlanMaskDepth = ref(0)
const demandPlanUiLock = computed(() => demandPlanMaskDepth.value > 0)
async function withDemandPlanMask (runner) {
  demandPlanMaskDepth.value++
  await nextTick()
  await new Promise(resolve => {
    requestAnimationFrame(() => requestAnimationFrame(resolve))
  })
  try {
    const ret = runner()
    if (ret != null && typeof ret.then === 'function') await ret
  } finally {
    demandPlanMaskDepth.value--
  }
}

// 投产明细表头：PC, 产品组, PM, 项目名称, 项目代码, 厂区, 线别, 制程, 制程周期, Item
// 与下方 DETAIL_TABLE_DIMENSION_COLS 默认列宽保持一致（导入等 el-table 场景）
const detailColumns = [
  { prop: 'PC', label: 'PC', width: 72, align: 'center' },
  { prop: '产品组', label: '产品组', width: 72, align: 'center' },
  { prop: 'PM', label: 'PM', width: 72, align: 'center' },
  { prop: '项目名称', label: '项目名称', width: 120, align: 'center' },
  { prop: '项目代码', label: '项目代码', width: 72, align: 'center' },
  { prop: '厂区', label: '厂区', width: 72, align: 'center' },
  { prop: '线别', label: '线别', width: 72, align: 'center' },
  { prop: '制程', label: '制程', width: 72, align: 'center' },
  { prop: '制程周期', label: '制程周期', width: 30, align: 'center' },
  { prop: 'Item', label: 'Item', width: 80, align: 'center' }
]

// 导入弹窗列：与表头一致，但不含 Item
const importColumns = detailColumns.filter(col => col.prop !== 'Item')
const DELETE_PROJECT_FILTER_COLS = [
  { prop: 'PC', label: 'PC', width: 80, align: 'left' },
  { prop: '产品组', label: '产品组', width: 80, align: 'left' },
  { prop: 'PM', label: 'PM', width: 200, align: 'left' },
  { prop: '项目名称', label: '项目名称', minWidth: 180, align: 'left' },
  { prop: '项目代码', label: '项目代码', width: 120, align: 'left' },
  { prop: '厂区', label: '厂区', width: 100, align: 'left' },
  { prop: '线别', label: '线别', width: 100, align: 'left' },
  { prop: '制程', label: '制程', width: 120, align: 'left' },
  { prop: '所属', label: '所属', width: 100, align: 'left' },
  { prop: '制程周期', label: '制程周期', width: 100, align: 'left' }
]

// 变更数据周列（按月份范围动态生成）：每月 1/8/15/22
const CHANGE_DATA_DATE_LABELS = reactive([])
const buildWeeklyLabelsByMonthRange = (startMonth, endMonth) => {
  if (!startMonth || !endMonth) return []
  const labels = []
  let y = startMonth.year
  let m = startMonth.month
  while (y < endMonth.year || (y === endMonth.year && m <= endMonth.month)) {
    labels.push(`${y}/${m}/1`, `${y}/${m}/8`, `${y}/${m}/15`, `${y}/${m}/22`)
    m++
    if (m > 12) {
      m = 1
      y++
    }
  }
  return labels
}
// 日期列显示名：统一为 YY/M/D（例如 2026/1/1 -> 26/1/1）
function getDateColumnDisplayLabel(fullLabel) {
  if (fullLabel == null || fullLabel === '') return ''
  const s = String(fullLabel).trim()
  const parts = s.split('/').filter(Boolean)
  if (parts.length < 3) return s
  const year = parts[0].slice(-2)
  const month = String(parseInt(parts[1], 10))
  const day = String(parseInt(parts[2], 10))
  return `${year}/${month}/${day}`
}
// 月度列显示名（去掉年份并加“月”）：2026/1 -> 1月
function getMonthlyColumnDisplayLabel(fullLabel) {
  if (fullLabel == null || fullLabel === '') return ''
  const month = String(fullLabel).replace(/^\d{4}\//, '')
  return month ? `${month}月` : ''
}

// 汇总 Tab 列：厂区、线别、制程、Item + 48 个日期列（数据来源于投产明细 group by 厂区、线别、制程、Item 汇总）
const SUMMARY_FIXED_COLUMNS = [
  { prop: '厂区', label: '厂区', width: 80 },
  { prop: '线别', label: '线别', width: 80 },
  { prop: '制程', label: '制程', width: 80 },
  { prop: 'Item', label: 'Item', width: 140 }
]
const SUMMARY_TABLE_COLUMNS = reactive([...SUMMARY_FIXED_COLUMNS])

// 总结：当前日期前后 3 个自然月内的周（共 6 个月）
/**
 * 周锚点列名：YYYY/M/D（月 1–12，日仅 1/8/15/22）。
 * 与后端 LPlanWeekHeaderKeys#isApiWeekAnchorKey 一致；避免「项目名称」等含 “/” 的文案被误当周列或误解析为日期。
 */
function isDemandPlanWeekAnchorProp (prop) {
  const s = String(prop ?? '').trim()
  const m = s.match(/^(\d{4})\/(\d{1,2})\/(1|8|15|22)$/)
  if (!m) return false
  const month = parseInt(m[2], 10)
  return month >= 1 && month <= 12
}
function parseWeekLabelToDate(label) {
  const s = String(label || '').trim()
  if (!s) return null
  if (!isDemandPlanWeekAnchorProp(s)) return null
  const parts = s.split('/').map(p => parseInt(p, 10))
  if (parts.length < 3 || parts.some(n => Number.isNaN(n))) return null
  return new Date(parts[0], parts[1] - 1, parts[2])
}

// 投产明细：周日期表头颜色按“月份”交替（4月浅蓝、5月浅橙、6月浅蓝...）
const DETAIL_WEEK_HEADER_BG_BLUE = '#B7DEE8'
const DETAIL_WEEK_HEADER_BG_ORANGE = '#f2dec2'
function getDetailWeeklyHeaderBg (weeklyLabel) {
  const d = parseWeekLabelToDate(weeklyLabel)
  if (!d) return '#e1f3d8'
  const month = d.getMonth() + 1
  // 偶数月：蓝；奇数月：橙
  return month % 2 === 0 ? DETAIL_WEEK_HEADER_BG_BLUE : DETAIL_WEEK_HEADER_BG_ORANGE
}
const SUMMARY_IRRELEVANT_DATE_LABELS = computed(() => {
  const now = new Date()
  const y = now.getFullYear()
  const m = now.getMonth()
  const start = new Date(y, m - 3, 1)
  const end = new Date(y, m + 3 + 1, 0)
  return CHANGE_DATA_DATE_LABELS.filter((label) => {
    const d = parseWeekLabelToDate(label)
    return d && d >= start && d <= end
  })
})

// 月度日期列（用于项目投产汇总-月度）：2026/1 ~ 2026/12，由周汇总成月
const MONTHLY_DATE_LABELS = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return []
  const labels = []
  years.forEach(y => {
    for (let i = 1; i <= 12; i++) labels.push(`${y}/${i}`)
  })
  return labels
})
function getMonthKeyFromWeeklyLabel(weeklyLabel) {
  if (!isDemandPlanWeekAnchorProp(weeklyLabel)) return ''
  const parts = String(weeklyLabel).split('/').filter(Boolean)
  if (parts.length >= 2) return `${parts[0]}/${parseInt(parts[1], 10)}`
  return ''
}

// 良率 Tab 列：PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item、AVG + 周日期列（辅助列类字段不在界面录入/展示，后端仍可存历史数据）
const YIELD_FIXED_COLUMNS = [
  { prop: 'PC', label: 'PC', width: 80 },
  { prop: '产品组', label: '产品组', width: 80 },
  { prop: 'PM', label: 'PM', width: 80 },
  { prop: '项目名称', label: '项目名称', width: 250 },
  { prop: '项目代码', label: '项目代码', width: 80 },
  { prop: '厂区', label: '厂区', width: 80 },
  { prop: '线别', label: '线别', width: 80 },
  { prop: '制程', label: '制程', width: 80 },
  { prop: '制程周期', label: '制程周期', width: 80 },
  { prop: 'Item', label: 'Item', width: 140 },
  { prop: 'AVG', label: 'AVG', width: 60 }
]
const YIELD_DATE_LABELS = reactive([])
const YIELD_TABLE_COLUMNS = reactive([...YIELD_FIXED_COLUMNS])
const yieldTabDateTableColumns = reactive([])
const changeDataDialogColumns = reactive([
  { prop: 'PC', label: 'PC', width: 120, align: 'center' },
  { prop: '产品组', label: '产品组', width: 120, align: 'center' },
  { prop: 'PM', label: 'PM', width: 100, align: 'center' },
  { prop: '项目名称', label: '项目名称', width: 180, align: 'center' },
  { prop: '项目代码', label: '项目代码', width: 120, align: 'center' },
  { prop: '厂区', label: '厂区', width: 100, align: 'center' },
  { prop: '线别', label: '线别', width: 100, align: 'center' },
  { prop: '制程', label: '制程', width: 120, align: 'center' },
  { prop: '制程周期', label: '制程周期', width: 100, align: 'center' },
  { prop: 'Item', label: 'Item', width: 180, align: 'center' }
])

const getHeaderAutoWidth = (label) => {
  const text = String(label || '')
  return Math.max(60, 40 + text.length * 12)
}

const DETAIL_COLUMN_WIDTHS_STORAGE_KEY = 'demandPlan.detailColumnWidths.v1'
const DETAIL_EXTRA_COLUMN_WIDTHS_STORAGE_KEY = 'demandPlan.detailExtraColumnWidths.v1'
const CHANGE_DATA_COLUMN_WIDTHS_STORAGE_KEY = 'demandPlan.changeDataColumnWidths.v1'
const CHANGE_DATA_HIDDEN_COLUMNS_STORAGE_KEY = 'demandPlan.changeDataHiddenColumns.v1'
const DETAIL_COLUMN_MIN_WIDTH = 1
const detailHeaderMeasureCanvas = typeof document !== 'undefined' ? document.createElement('canvas') : null
const detailHeaderMeasureCtx = detailHeaderMeasureCanvas?.getContext?.('2d') || null
const measureHeaderTextWidth = (text) => {
  const s = String(text || '')
  if (!s) return 0
  if (detailHeaderMeasureCtx) {
    // 与当前表头字号/字重接近，保证“最小宽度=列头内容可读”
    detailHeaderMeasureCtx.font = '600 12px Arial, "Microsoft YaHei", sans-serif'
    return detailHeaderMeasureCtx.measureText(s).width
  }
  // 无 canvas 上下文时的兜底估算
  return s.length * 12
}
const calcDetailHeaderMinWidthByLabel = (label, { hasFilter = false, hasSort = false } = {}) => {
  const textWidth = measureHeaderTextWidth(label)
  const basePadding = 14 // th 左右 padding + 安全余量
  const filterWidth = hasFilter ? 20 : 0
  const sortWidth = hasSort ? 14 : 0
  const resizeHandleWidth = 10
  const raw = Math.ceil(textWidth + basePadding + filterWidth + sortWidth + resizeHandleWidth)
  return Math.max(36, raw)
}
const getDetailHeaderMinWidth = (prop) => {
  if (!prop) return DETAIL_COLUMN_MIN_WIDTH
  if (prop === '__row_total') return calcDetailHeaderMinWidthByLabel('汇总')
  if (CHANGE_DATA_DATE_LABELS.includes(prop)) {
    return calcDetailHeaderMinWidthByLabel(getDateColumnDisplayLabel(prop) || prop)
  }
  const col = DETAIL_TABLE_DIMENSION_COLS.find(c => c?.prop === prop)
  if (!col) return DETAIL_COLUMN_MIN_WIDTH
  return calcDetailHeaderMinWidthByLabel(col.label || col.prop, { hasFilter: true, hasSort: true })
}
const loadStoredColumnWidths = (key) => {
  try {
    const raw = localStorage.getItem(key)
    if (!raw) return {}
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch (_) {
    return {}
  }
}
const persistColumnWidths = (key, payload) => {
  try {
    localStorage.setItem(key, JSON.stringify(payload || {}))
  } catch (_) {}
}
const columnWidths = ref(loadStoredColumnWidths(DETAIL_COLUMN_WIDTHS_STORAGE_KEY))
const detailExtraColumnWidths = ref(loadStoredColumnWidths(DETAIL_EXTRA_COLUMN_WIDTHS_STORAGE_KEY))
const detailFreezeEnabled = ref(false)
const DETAIL_ROW_HEADER_WIDTH = 40
/** 投产明细 / Beta / 变更弹窗：序号与 PC（维度列）之间的「良率匹配」列宽 */
const CHANGE_DATA_YIELD_MATCH_COL_WIDTH = 80
function toggleDetailFreeze () {
  detailFreezeEnabled.value = !detailFreezeEnabled.value
  ElMessage.success(detailFreezeEnabled.value ? '已开启冻结列（汇总前列已固定）' : '已取消冻结列')
}
const changeDataColumnWidths = ref(loadStoredColumnWidths(CHANGE_DATA_COLUMN_WIDTHS_STORAGE_KEY))
function getDisplayColumnWidth(col) {
  const minW = getDetailHeaderMinWidth(col?.prop)
  const w = columnWidths.value[col.prop]
  if (w) return Math.max(minW, w)
  // 优先使用 DETAIL_TABLE_DIMENSION_COLS 各列的 width
  if (col.width) return Math.max(minW, col.width)
  const base = getHeaderAutoWidth(col.label)
  if (col.prop === '项目名称') return Math.max(minW, base * 3)
  return Math.max(minW, base)
}
const getDetailFrozenLeft = (colIndex) => {
  let left = DETAIL_ROW_HEADER_WIDTH + CHANGE_DATA_YIELD_MATCH_COL_WIDTH
  for (let i = 0; i < colIndex; i++) {
    left += getDisplayColumnWidth(DETAIL_TABLE_DIMENSION_COLS[i] || {})
  }
  return left
}
function getDetailRowHeaderStickyStyle (isHeader = false) {
  const style = {
    width: `${DETAIL_ROW_HEADER_WIDTH}px`,
    minWidth: `${DETAIL_ROW_HEADER_WIDTH}px`
  }
  if (!detailFreezeEnabled.value) return style
  style.position = 'sticky'
  style.left = '0px'
  style.zIndex = isHeader ? 9 : 7
  if (!isHeader) style.background = '#f5f7fa'
  return style
}
/** 投产明细 / Beta 表：序号与 PC 之间「良率匹配」列（与变更弹窗列样式一致） */
function getDetailYieldMatchHeaderStyle () {
  const w = CHANGE_DATA_YIELD_MATCH_COL_WIDTH
  const base = {
    width: `${w}px`,
    minWidth: `${w}px`,
    boxSizing: 'border-box',
    textAlign: 'center',
    background: '#e1f3d8'
  }
  if (!detailFreezeEnabled.value) return base
  return {
    ...base,
    position: 'sticky',
    left: `${DETAIL_ROW_HEADER_WIDTH}px`,
    zIndex: 8
  }
}
function getDetailYieldMatchCellStickyStyle () {
  const w = CHANGE_DATA_YIELD_MATCH_COL_WIDTH
  const base = {
    width: `${w}px`,
    minWidth: `${w}px`,
    boxSizing: 'border-box',
    textAlign: 'center',
    background: '#f5f7fa'
  }
  if (!detailFreezeEnabled.value) return base
  return {
    ...base,
    position: 'sticky',
    left: `${DETAIL_ROW_HEADER_WIDTH}px`,
    zIndex: 6
  }
}
function getDetailHeaderCellStyle (col) {
  const colIndex = DETAIL_TABLE_DIMENSION_COLS.findIndex(c => c?.prop === col?.prop)
  const style = { width: `${getDisplayColumnWidth(col)}px` }
  if (!detailFreezeEnabled.value || colIndex < 0) return style
  style.position = 'sticky'
  style.left = `${getDetailFrozenLeft(colIndex)}px`
  style.zIndex = 8
  style.background = '#e1f3d8'
  return style
}
function getDetailDataCellStyle (colIndex) {
  if (!detailFreezeEnabled.value) return {}
  return {
    position: 'sticky',
    left: `${getDetailFrozenLeft(colIndex)}px`,
    zIndex: 6,
    background: '#fff'
  }
}
function saveColumnWidth(prop, width) {
  if (!prop) return
  const finalWidth = Math.max(getDetailHeaderMinWidth(prop), Math.round(Number(width) || 0))
  columnWidths.value[prop] = finalWidth
  persistColumnWidths(DETAIL_COLUMN_WIDTHS_STORAGE_KEY, columnWidths.value)
}
function getDetailExtraColumnWidth(prop, defaultWidth = 60) {
  const minW = getDetailHeaderMinWidth(prop)
  const w = detailExtraColumnWidths.value[prop]
  if (w) return Math.max(minW, w)
  return Math.max(minW, defaultWidth)
}
function saveDetailExtraColumnWidth(prop, width) {
  if (!prop) return
  const finalWidth = Math.max(getDetailHeaderMinWidth(prop), Math.round(Number(width) || 0))
  detailExtraColumnWidths.value[prop] = finalWidth
  persistColumnWidths(DETAIL_EXTRA_COLUMN_WIDTHS_STORAGE_KEY, detailExtraColumnWidths.value)
}
const detailResizeState = reactive({
  active: false,
  prop: '',
  startX: 0,
  startWidth: 0
})
const getDetailHeaderCurrentWidth = (prop) => {
  if (prop === '__row_total' || CHANGE_DATA_DATE_LABELS.includes(prop)) {
    return getDetailExtraColumnWidth(prop, prop === '__row_total' ? 100 : 72)
  }
  const col = DETAIL_TABLE_DIMENSION_COLS.find(c => c?.prop === prop)
  if (!col) return 72
  return getDisplayColumnWidth(col)
}
const startDetailHeaderResize = (prop, event) => {
  if (!prop) return
  detailResizeState.active = true
  detailResizeState.prop = prop
  detailResizeState.startX = event.clientX
  detailResizeState.startWidth = getDetailHeaderCurrentWidth(prop)
  window.addEventListener('mousemove', onDetailHeaderResizeMove)
  window.addEventListener('mouseup', onDetailHeaderResizeUp)
}
const onDetailHeaderResizeMove = (event) => {
  if (!detailResizeState.active) return
  const delta = event.clientX - detailResizeState.startX
  const nextWidth = Math.max(DETAIL_COLUMN_MIN_WIDTH, detailResizeState.startWidth + delta)
  const prop = detailResizeState.prop
  if (prop === '__row_total' || CHANGE_DATA_DATE_LABELS.includes(prop)) {
    saveDetailExtraColumnWidth(prop, nextWidth)
    return
  }
  saveColumnWidth(prop, nextWidth)
}
const onDetailHeaderResizeUp = () => {
  detailResizeState.active = false
  detailResizeState.prop = ''
  window.removeEventListener('mousemove', onDetailHeaderResizeMove)
  window.removeEventListener('mouseup', onDetailHeaderResizeUp)
}

const getChangeDataHeaderMetaByProp = (prop) => {
  if (!prop) return null
  const cols = changeDataColumns.value?.length ? changeDataColumns.value : changeDataDialogColumns
  return (cols || []).find(c => c?.prop === prop) || null
}
/** 变更数据周列：表头最小宽上限（日期文案较长，仍允许列略窄 + ellipsis） */
const CHANGE_DATA_DATE_HEADER_MAX_MIN_WIDTH = 72
const getChangeDataHeaderMinWidth = (prop) => {
  const meta = getChangeDataHeaderMetaByProp(prop)
  const label = meta?.label || prop
  // 变更数据列头有筛选入口，统一预留漏斗图标空间
  let w = calcDetailHeaderMinWidthByLabel(label, { hasFilter: true, hasSort: false })
  if (CHANGE_DATA_DATE_LABELS.includes(prop)) {
    w = Math.min(w, CHANGE_DATA_DATE_HEADER_MAX_MIN_WIDTH)
  }
  return w
}
function getChangeDataColumnWidth (col) {
  const prop = col?.prop
  if (!prop) return 80
  const minW = getChangeDataHeaderMinWidth(prop)
  const stored = changeDataColumnWidths.value?.[prop]
  if (stored) return Math.max(minW, stored)
  return Math.max(minW, Number(col?.width) || 80)
}
function saveChangeDataColumnWidth (prop, width) {
  if (!prop) return
  const finalWidth = Math.max(getChangeDataHeaderMinWidth(prop), Math.round(Number(width) || 0))
  changeDataColumnWidths.value[prop] = finalWidth
  persistColumnWidths(CHANGE_DATA_COLUMN_WIDTHS_STORAGE_KEY, changeDataColumnWidths.value)
}
const changeDataResizeState = reactive({
  active: false,
  prop: '',
  startX: 0,
  startWidth: 0
})
const startChangeDataHeaderResize = (prop, event) => {
  if (!prop) return
  changeDataResizeState.active = true
  changeDataResizeState.prop = prop
  changeDataResizeState.startX = event.clientX
  changeDataResizeState.startWidth = getChangeDataColumnWidth(getChangeDataHeaderMetaByProp(prop) || { prop, width: 100 })
  window.addEventListener('mousemove', onChangeDataHeaderResizeMove)
  window.addEventListener('mouseup', onChangeDataHeaderResizeUp)
}
const onChangeDataHeaderResizeMove = (event) => {
  if (!changeDataResizeState.active) return
  const delta = event.clientX - changeDataResizeState.startX
  const nextWidth = changeDataResizeState.startWidth + delta
  saveChangeDataColumnWidth(changeDataResizeState.prop, nextWidth)
}
const onChangeDataHeaderResizeUp = () => {
  changeDataResizeState.active = false
  changeDataResizeState.prop = ''
  window.removeEventListener('mousemove', onChangeDataHeaderResizeMove)
  window.removeEventListener('mouseup', onChangeDataHeaderResizeUp)
}

/** 变更数据表：序号列宽（与投产明细序号列宽一致） */
const CHANGE_DATA_ROW_HEADER_WIDTH = 40
const getChangeDataFreezeEndIndex = () => {
  const cols = changeDataVisibleColumns.value || []
  const idx = cols.findIndex(c => c?.prop === 'Item')
  return idx >= 0 ? idx : -1
}
const getChangeDataFrozenLeft = (colIndex) => {
  let left = CHANGE_DATA_ROW_HEADER_WIDTH + CHANGE_DATA_YIELD_MATCH_COL_WIDTH
  const cols = changeDataVisibleColumns.value || []
  for (let i = 0; i < colIndex; i++) {
    left += getChangeDataColumnWidth(cols[i] || {})
  }
  return left
}
function getChangeDataYieldMatchHeaderStyle () {
  return {
    width: `${CHANGE_DATA_YIELD_MATCH_COL_WIDTH}px`,
    minWidth: `${CHANGE_DATA_YIELD_MATCH_COL_WIDTH}px`,
    position: 'sticky',
    left: `${CHANGE_DATA_ROW_HEADER_WIDTH}px`,
    zIndex: 35,
    boxSizing: 'border-box'
  }
}
function getChangeDataYieldMatchCellStickyStyle () {
  return {
    width: `${CHANGE_DATA_YIELD_MATCH_COL_WIDTH}px`,
    minWidth: `${CHANGE_DATA_YIELD_MATCH_COL_WIDTH}px`,
    position: 'sticky',
    left: `${CHANGE_DATA_ROW_HEADER_WIDTH}px`,
    zIndex: 6,
    background: '#f5f7fa',
    textAlign: 'center',
    boxSizing: 'border-box'
  }
}
const getChangeDataRowHeaderStickyStyle = (isHeader = false) => ({
  width: `${CHANGE_DATA_ROW_HEADER_WIDTH}px`,
  minWidth: `${CHANGE_DATA_ROW_HEADER_WIDTH}px`,
  position: 'sticky',
  left: '0px',
  zIndex: isHeader ? 36 : 7
})
const getChangeDataHeaderCellStyle = (col, colIndex) => {
  const width = getChangeDataColumnWidth(col)
  const style = { width: `${width}px` }
  const prop = col?.prop
  if (changeDataExpiredLockEnabled.value && isChangeDataExpiredWeekLabel(prop)) {
    style.background = '#e5e7eb'
    style.color = '#6b7280'
  } else if (isWeeklyPeriodLabel(prop)) {
    style.background = getDetailWeeklyHeaderBg(prop)
    style.color = '#303133'
  }
  if (colIndex <= getChangeDataFreezeEndIndex()) {
    style.position = 'sticky'
    style.left = `${getChangeDataFrozenLeft(colIndex)}px`
    style.zIndex = 35
  }
  return style
}
const getChangeDataCellFullStyle = (row, col, colIndex) => {
  const baseStyle = getChangeDataCellStyle(row, col?.prop) || {}
  if (changeDataExpiredLockEnabled.value && isChangeDataExpiredWeekLabel(col?.prop)) {
    baseStyle.background = '#f3f4f6'
    baseStyle.color = '#6b7280'
  }
  if (colIndex > getChangeDataFreezeEndIndex()) return baseStyle
  const stickyStyle = {
    position: 'sticky',
    left: `${getChangeDataFrozenLeft(colIndex)}px`,
    zIndex: 6
  }
  if (!Object.prototype.hasOwnProperty.call(baseStyle, 'background')) {
    stickyStyle.background = '#fff'
  }
  return { ...baseStyle, ...stickyStyle }
}

// ========== 周列来源：与 DB demand_plan_data.period_cell_source 一致（唯一索引行 + 周列 key）==========
const DEMAND_PLAN_CELL_SOURCE = {
  manual: 'manual',
  formula: 'formula'
}
/** 将接口/库 JSON 中的来源值规范为 manual | formula，其它值忽略（避免灌入失败导致整格被误判） */
function normalizePersistedCellSource (v) {
  if (v == null) return null
  const s = String(v).trim().toLowerCase()
  if (s === DEMAND_PLAN_CELL_SOURCE.manual) return DEMAND_PLAN_CELL_SOURCE.manual
  if (s === DEMAND_PLAN_CELL_SOURCE.formula) return DEMAND_PLAN_CELL_SOURCE.formula
  return null
}
/** 手填 > 公式 > Plan Output 行默认（周列空）> 空白 */
const PLAN_OUTPUT_CELL_BG = {
  // 折中：manual(0) -> formula(1)，希望 manual=0.3、formula=0.7（插值）
  manual: '#F3F5E2',
  formula: '#E2F2F3',
  rowDefault: '#E0E0E0'
}
function normDemandPlanFieldKey (v) {
  if (v == null) return ''
  const s = String(v).replace(/\u00A0/g, ' ').replace(/\s+/g, ' ').trim()
  return s.replace(/\.0$/, '')
}
/**
 * 标准千分位数字与无逗号数字统一（如 5,000 -> 5000），用于键匹配。
 * 不匹配含字母或夹杂逗号的文案（如 1,6T），避免误伤。
 */
function stripThousandsSeparatorsInNumericKey (s) {
  const t = String(s).trim()
  if (!t) return t
  if (/^-?\d{1,3}(,\d{3})+(\.\d+)?$/.test(t)) return t.replace(/,/g, '')
  return t
}
/** 与库表唯一索引对齐：year + PC…制程 + item(小写无空格) + 周列 */
const DB_UNIQUE_KEY_COLS_FOR_SOURCE = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程']
const demandPlanCellSourceMap = reactive(new Map())
const YIELD_MATCH_KEY_COLS = ['项目名称', '项目代码', '厂区', '线别', '制程']
/** 与后端 DemandPlanYieldMatchKeys 字段顺序、别名一致 */
const YIELD_MATCH_FIELD_ALIASES = {
  项目名称: ['项目名称', 'ProjectName', 'projectName'],
  项目代码: ['项目代码', 'ProjectCode', 'projectCode'],
  厂区: ['厂区', '厂别', 'Site', 'site'],
  线别: ['线别', '线程', 'LineType', 'lineType'],
  制程: ['制程', 'Process', 'process']
}
function getYieldMatchField (row, field) {
  const keys = YIELD_MATCH_FIELD_ALIASES[field] || [field]
  for (const k of keys) {
    if (row && Object.prototype.hasOwnProperty.call(row, k)) return row[k]
  }
  return row ? row[field] : undefined
}
function buildYieldMatchKey (row) {
  return YIELD_MATCH_KEY_COLS.map(k => normKeyPartForMatch(getYieldMatchField(row, k))).join('\t')
}
function normKeyPartForMatch(v) {
  if (v == null) return ''
  let s = String(v).replace(/[\u200B-\u200D\uFEFF]/g, '').replace(/\u00A0/g, ' ').replace(/\s+/g, ' ').trim()
  s = s.replace(/\.0$/, '')
  return stripThousandsSeparatorsInNumericKey(s)
}
function buildYieldMatchKeyFromRow(row) {
  return buildYieldMatchKey(row)
}
function resolveRowYearForCellSourceKey (row) {
  const raw = row?.year
  if (raw != null && String(raw).trim() !== '') {
    return normKeyPartForMatch(raw)
  }
  const [start] = getSelectedYearRange()
  return start != null ? String(start) : ''
}
function buildDemandPlanCellSourceKey (row, weekLabel) {
  const y = resolveRowYearForCellSourceKey(row)
  const base = DB_UNIQUE_KEY_COLS_FOR_SOURCE.map(k => normKeyPartForMatch(row?.[k])).join('\t')
  const item = normDemandPlanFieldKey(row?.Item).replace(/\s+/g, '').toLowerCase()
  const w = normKeyPartForMatch(weekLabel)
  return `${y}\t${base}\t${item}\t${w}`
}
function markDemandPlanCellSource (row, weekLabel, source) {
  const k = buildDemandPlanCellSourceKey(row, weekLabel)
  if (!k) return
  if (!source) demandPlanCellSourceMap.delete(k)
  else demandPlanCellSourceMap.set(k, source)
  syncRowPeriodCellSourceField(row, weekLabel, source)
}
function getDemandPlanCellSource (row, weekLabel) {
  const k = buildDemandPlanCellSourceKey(row, weekLabel)
  return k ? demandPlanCellSourceMap.get(k) : null
}
/** 与行数据上的 _period_cell_source 同步，提交变更数据时一并写入后端 */
function syncRowPeriodCellSourceField (row, weekLabel, source) {
  if (!row || !weekLabel) return
  if (!row._period_cell_source || typeof row._period_cell_source !== 'object') {
    row._period_cell_source = {}
  }
  if (!source) delete row._period_cell_source[weekLabel]
  else row._period_cell_source[weekLabel] = source
}
/** 从接口下发的 _period_cell_source 灌入内存 Map（不覆盖行上 JSON） */
function hydrateDemandPlanCellSourcesFromRows (rows) {
  if (!Array.isArray(rows)) return
  rows.forEach(row => {
    const src = row?._period_cell_source
    if (!src || typeof src !== 'object') return
    Object.keys(src).forEach((w) => {
      const v = normalizePersistedCellSource(src[w])
      if (v) {
        const k = buildDemandPlanCellSourceKey(row, w)
        if (k) demandPlanCellSourceMap.set(k, v)
      }
    })
  })
}
function isRowItemPlanOutput (row) {
  const s = normDemandPlanFieldKey(row?.Item)
  return s.replace(/\s+/g, '').toLowerCase() === 'planoutput'
}

/** Tab 表格：在 Plan Output 行或 input 达成 行画分组底边（与筛选后合并块末端对齐） */
function isDemandPlanGroupBottomMarkerRow (row) {
  if (!row) return false
  const rt = (row.rowType ?? '').toString().trim()
  if (rt === 'input 达成') return true
  if (isRowItemPlanOutput(row)) return true
  const item = (row.Item ?? '').toString().trim()
  if (item === 'input 达成') return true
  return false
}

function demandPlanGroupBottomRowClassName ({ row }) {
  if (!isDemandPlanGroupBottomMarkerRow(row)) return ''
  const parts = ['demand-plan-group-bottom-row']
  if ((row?.rowType ?? '').toString().trim() === 'input 达成') {
    parts.push('summary-irrelevant-achievement-row')
  }
  return parts.join(' ')
}
function getDemandPlanItemType (row) {
  const s = normDemandPlanFieldKey(row?.Item).replace(/\s+/g, '').toLowerCase()
  if (s === 'planoutput') return 'planoutput'
  if (s === 'planinput') return 'planinput'
  if (s === 'realinput') return 'realinput'
  return ''
}
/** 用户编辑周列：三种 Item 均可能手填，统一记 manual */
function markDemandPlanManualFromEdit (row, weekLabel) {
  if (!row || !weekLabel) return
  const raw = row?.[weekLabel]
  const s = raw == null ? '' : String(raw).trim()
  if (!s) {
    markDemandPlanCellSource(row, weekLabel, null)
    return
  }
  markDemandPlanCellSource(row, weekLabel, DEMAND_PLAN_CELL_SOURCE.manual)
}

function getChangeDataWeekCellSource (row, weekLabel) {
  if (!row || !weekLabel) return null
  let src = getDemandPlanCellSource(row, weekLabel)
  if (!src && row?._period_cell_source && typeof row._period_cell_source === 'object') {
    src = normalizePersistedCellSource(row._period_cell_source[weekLabel])
  }
  return src
}

/** 变更数据「输入 0」第二步：选区内有展示值且来源为 formula */
function isChangeDataFormulaValueWeekCell (row, weekLabel) {
  if (!row || !weekLabel || !isWeeklyPeriodLabel(weekLabel)) return false
  const curStr = row[weekLabel] == null ? '' : String(row[weekLabel]).trim()
  if (curStr === '') return false
  return getChangeDataWeekCellSource(row, weekLabel) === DEMAND_PLAN_CELL_SOURCE.formula
}
function ensureDemandPlanCellSource (row, weekLabel) {
  const raw = row?.[weekLabel]
  const val = raw == null ? '' : String(raw).trim()
  if (!val) return null
  const src = getDemandPlanCellSource(row, weekLabel)
  if (src) return src
  const item = getDemandPlanItemType(row)
  if (item === 'planoutput') {
    markDemandPlanCellSource(row, weekLabel, DEMAND_PLAN_CELL_SOURCE.formula)
    return DEMAND_PLAN_CELL_SOURCE.formula
  }
  if (item === 'planinput' || item === 'realinput') {
    markDemandPlanCellSource(row, weekLabel, DEMAND_PLAN_CELL_SOURCE.manual)
    return DEMAND_PLAN_CELL_SOURCE.manual
  }
  return null
}

/**
 * 强制补齐周列来源标记：
 * - 非空周格必须有 manual/formula
 * - 空周格不保留来源标记
 * 说明：先做一次 Plan Output 手填推断，再对缺失来源逐格兜底。
 */
function ensureAllDemandPlanCellSources (rows, dateLabels = [], { unknownAsManual = false } = {}) {
  if (!Array.isArray(rows) || rows.length === 0) return
  const weekLabels = Array.isArray(dateLabels) && dateLabels.length > 0
    ? dateLabels
    : getDemandPlanFormulaDateLabels(rows, null)
  if (!weekLabels.length) return
  rows.forEach((row) => {
    weekLabels.forEach((w) => {
      const cur = row?.[w] != null ? String(row[w]).trim() : ''
      if (!cur) {
        markDemandPlanCellSource(row, w, null)
        return
      }
      let src = getDemandPlanCellSource(row, w)
      if (!src) {
        if (unknownAsManual) {
          markDemandPlanCellSource(row, w, DEMAND_PLAN_CELL_SOURCE.manual)
          src = DEMAND_PLAN_CELL_SOURCE.manual
        } else {
          src = ensureDemandPlanCellSource(row, w)
        }
      }
      if (src !== DEMAND_PLAN_CELL_SOURCE.manual && src !== DEMAND_PLAN_CELL_SOURCE.formula) {
        // 最后兜底：非空值绝不允许无来源
        markDemandPlanCellSource(row, w, DEMAND_PLAN_CELL_SOURCE.manual)
      }
    })
  })
}

function getDemandPlanWeeklyCellBg (row, weekLabel) {
  const raw = row?.[weekLabel]
  const val = raw == null ? '' : String(raw).trim()
  if (!val) {
    return isRowItemPlanOutput(row) ? PLAN_OUTPUT_CELL_BG.rowDefault : null
  }
  let src = getDemandPlanCellSource(row, weekLabel)
  if (!src && row?._period_cell_source && typeof row._period_cell_source === 'object') {
    src = normalizePersistedCellSource(row._period_cell_source[weekLabel])
  }
  if (src === DEMAND_PLAN_CELL_SOURCE.manual) return PLAN_OUTPUT_CELL_BG.manual
  if (src === DEMAND_PLAN_CELL_SOURCE.formula) return PLAN_OUTPUT_CELL_BG.formula
  // 无合法来源标记：不着手填/公式专色（后端 list 已应对齐；此处不再推断）
  return isRowItemPlanOutput(row) ? PLAN_OUTPUT_CELL_BG.rowDefault : null
}

const getHeaderCellStyle = () => ({
  background: '#e1f3d8',
  color: '#303133',
  textAlign: 'left',
  fontSize: '12px',
  padding: '4px 12px',
  fontWeight: '600'
})

/** 「总结」Tab：表头字号/内边距略放大，和单元格风格一致 */
const getSummaryIrrelevantHeaderCellStyle = () => ({
  background: '#e1f3d8',
  color: '#303133',
  textAlign: 'left',
  fontSize: '15px',
  padding: '8px 12px',
  fontWeight: '600'
})

/** 导入入口 → 各子弹窗内表格表头：与「变更数据」一致（Element Plus 表头用内联样式） */
const getImportChainDialogHeaderCellStyle = () => ({
  background: '#67C23A',
  color: '#050e0d',
  textAlign: 'left',
  fontSize: '12px',
  padding: '4px 12px',
  fontWeight: '600'
})

const compactRowStyle = () => ({
  height: '20px',
  maxHeight: '20px',
  lineHeight: '18px'
})

/** 「总结」Tab：行高略放大，避免 12px 字体 + 0 padding 显得过挤 */
const summaryIrrelevantRowStyle = () => ({
  height: '42px',
  maxHeight: '42px',
  lineHeight: '38px'
})

const cellStyle = ({ row, column }) => {
  const isSummaryIrrelevantTab = activeTab.value === 'summaryIrrelevant'
  const base = isSummaryIrrelevantTab
    ? {
        fontSize: '15px',
        padding: '8px 10px',
        height: '42px',
        lineHeight: '28px',
        color: '#334155'
      }
    : {
        fontSize: '12px',
        padding: '0',
        height: '20px',
        lineHeight: '18px',
        color: '#475569'
      }
  const prop = column?.property
  const isWeeklyDateCol = prop && CHANGE_DATA_DATE_LABELS.includes(prop)
  const isSummaryIrrelevantWeeklyCol = prop && (SUMMARY_IRRELEVANT_DATE_LABELS.value || []).includes(prop)
  const isMonthlyDateCol = prop && (MONTHLY_DATE_LABELS.value || []).includes(prop)
  const isDetailOrBeta = activeTab.value === 'detail' || activeTab.value === 'betaRamp'
  const strip = PLAN_OUTPUT_CELL_BG.rowDefault

  if (isSummaryIrrelevantTab && prop && SUMMARY_IRRELEVANT_STRONG_COL_PROPS.has(prop)) {
    return { ...base, fontWeight: '600' }
  }

  // Plan Output 整行先统一「行默认」灰带（含序号/维度/汇总）；周列再叠手填/公式（强逻辑可见）
  if (isDetailOrBeta && isRowItemPlanOutput(row)) {
    if (isWeeklyDateCol) {
      const bg = getDemandPlanWeeklyCellBg(row, prop)
      if (bg) return { ...base, background: bg }
      return { ...base, background: strip }
    }
    return { ...base, background: strip }
  }
  // 投产明细 / Beta~Ramp：Plan Input、Real Input 周列与变更数据弹窗 getChangeDataCellStyle 一致（手填黄 / 公式蓝）
  if (isDetailOrBeta && isWeeklyDateCol) {
    const bg = getDemandPlanWeeklyCellBg(row, prop)
    if (bg) return { ...base, background: bg }
    return base
  }
  // 汇总 Tab 仍保留“>0 淡黄”规则；detail/betaRamp 已在上方按优先级处理
  if (activeTab.value === 'summary' && isWeeklyDateCol) {
    const raw = row?.[prop]
    // 兼容千分位（2,800）和前后空格
    const normalized =
      raw === null || raw === undefined
        ? ''
        : String(raw).trim().replace(/,/g, '')
    const num = Number(normalized)
    if (!Number.isNaN(num) && num > 0) {
      return {
        ...base,
        background: '#F3F5E2'
      }
    }
  }
  if (activeTab.value === 'summaryIrrelevant' && isSummaryIrrelevantWeeklyCol) {
    const raw = row?.[prop]
    const normalized =
      raw === null || raw === undefined
        ? ''
        : String(raw).trim().replace(/,/g, '')
    const num = Number(normalized)
    if (!Number.isNaN(num) && num > 0) {
      return {
        ...base,
        background: '#F3F5E2'
      }
    }
  }
  if (activeTab.value === 'summaryMonthly' && isMonthlyDateCol) {
    const raw = row?.[prop]
    const normalized =
      raw === null || raw === undefined
        ? ''
        : String(raw).trim().replace(/,/g, '')
    const num = Number(normalized)
    if (!Number.isNaN(num) && num > 0) {
      return {
        ...base,
        background: '#F3F5E2'
      }
    }
  }
  return base
}

const formatValue = (prop, value) => {
  if (value === null || value === undefined) return ''
  const tab = activeTab.value
  const isYieldTab = tab === 'yield'
  const raw = String(value).trim()
  // 良率整表不展示千分位；若库/导入里存成 5,000，与投产明细 5000 对齐为纯数字展示
  const yieldDisplayRaw =
    isYieldTab && raw !== '' ? stripThousandsSeparatorsInNumericKey(raw) : raw

  const weekLabels = CHANGE_DATA_DATE_LABELS || []
  const monthlyLabels = MONTHLY_DATE_LABELS.value || []
  const sirrWeekLabels = SUMMARY_IRRELEVANT_DATE_LABELS.value || []
  const isWeeklyDateCol = weekLabels.includes(prop)
  const isMonthlyDateCol = monthlyLabels.includes(prop)
  const isSirrWeeklyCol = sirrWeekLabels.includes(prop)

  const shouldFormatWithThousands =
    !isYieldTab &&
    (
      (tab === 'detail' || tab === 'betaRamp') && (prop === '__row_total' || isWeeklyDateCol) ||
      tab === 'summary' && (prop === '__row_total' || isWeeklyDateCol) ||
      tab === 'summaryMonthly' && (prop === '__row_total' || isMonthlyDateCol) ||
      tab === 'summaryIrrelevant' && (prop === '__row_total' || isSirrWeeklyCol)
    )

  if (!shouldFormatWithThousands) {
    return isYieldTab ? (yieldDisplayRaw === '' ? '' : yieldDisplayRaw) : String(value)
  }
  if (raw === '') return ''

  const normalized = raw.replace(/,/g, '')
  const num = Number(normalized)
  if (!Number.isFinite(num)) return String(value)

  return num.toLocaleString('en-US')
}

// 固定左侧列：按所需列顺序固定，避免 fixed 造成视觉顺序变化
const DETAIL_FIXED_LEFT_PROPS = new Set(['PC', '产品组', 'PM', '项目名称', '项目代码'])

// ========== 投产明细：每3行合并（PC~制程周期）==========
const MERGE_DETAIL_COL_PROPS = new Set([
  'PC',
  '产品组',
  'PM',
  '项目名称',
  '项目代码',
  '厂区',
  '线别',
  '制程',
  '制程周期'
])

const getDetailGroupKey = (row) => {
  // 用「这几个要合并的列」做 key，避免误合并
  return [
    row?.PC,
    row?.['产品组'],
    row?.PM,
    row?.['项目名称'],
    row?.['项目代码'],
    row?.['厂区'],
    row?.['线别'],
    row?.['制程'],
    row?.['制程周期']
  ]
    .map(v => (v ?? '').toString().trim())
    .join('||')
}

function _spanByData(data, { row, column, rowIndex }) {
  const prop = column?.property
  if (!prop || !MERGE_DETAIL_COL_PROPS.has(prop)) return { rowspan: 1, colspan: 1 }
  const key = getDetailGroupKey(row)
  if (rowIndex > 0) {
    const prevKey = getDetailGroupKey(data[rowIndex - 1])
    if (prevKey === key) return { rowspan: 0, colspan: 0 }
  }
  let rowspan = 1
  for (let i = rowIndex + 1; i < data.length && rowspan < 3; i++) {
    if (getDetailGroupKey(data[i]) !== key) break
    rowspan++
  }
  return { rowspan, colspan: 1 }
}
const detailSpanMethod = (params) => _spanByData(detailDisplay.value || [], params)
const betaRampSpanMethod = (params) => _spanByData(betaRampDisplay.value || [], params)
const DETAIL_MERGE_END_PROP = '制程周期'
const isDetailMergeColumn = (prop) => {
  if (!prop || !MERGE_DETAIL_COL_PROPS.has(prop)) return false
  const cols = DETAIL_TABLE_DIMENSION_COLS || []
  const endIndex = cols.findIndex(c => c?.prop === DETAIL_MERGE_END_PROP)
  const currentIndex = cols.findIndex(c => c?.prop === prop)
  if (endIndex < 0 || currentIndex < 0) return false
  return currentIndex <= endIndex
}
const detailMergeRowspans = computed(() => {
  const data = detailDisplay.value || []
  const spans = Array(data.length).fill(1)
  for (let i = 0; i < data.length; i++) {
    const key = getDetailGroupKey(data[i])
    let rowspan = 1
    for (let j = i + 1; j < data.length && rowspan < 3; j++) {
      if (getDetailGroupKey(data[j]) !== key) break
      rowspan++
    }
    spans[i] = rowspan
    for (let k = 1; k < rowspan; k++) spans[i + k] = 0
    i += (rowspan - 1)
  }
  return spans
})
const getDetailMergeRowspan = (rowIndex) => detailMergeRowspans.value[rowIndex] ?? 1
const betaRampMergeRowspans = computed(() => {
  const data = betaRampDisplay.value || []
  const spans = Array(data.length).fill(1)
  for (let i = 0; i < data.length; i++) {
    const key = getDetailGroupKey(data[i])
    let rowspan = 1
    for (let j = i + 1; j < data.length && rowspan < 3; j++) {
      if (getDetailGroupKey(data[j]) !== key) break
      rowspan++
    }
    spans[i] = rowspan
    for (let k = 1; k < rowspan; k++) spans[i + k] = 0
    i += (rowspan - 1)
  }
  return spans
})
const getBetaRampMergeRowspan = (rowIndex) => betaRampMergeRowspans.value[rowIndex] ?? 1

// 筛选与排序
const filterConditions = ref([{ column: '', keyword: '' }])
const tabSortRules = reactive({
  detail: [],
  betaRamp: [],
  summary: [],
  summaryMonthly: [],
  summaryIrrelevant: [],
  yield: []
})
const getTabSortRules = (tab) => {
  const raw = tabSortRules[tab] || []
  return raw
    .filter(r => r && String(r.column || '').trim() !== '')
    .map(r => ({ column: r.column, order: r.order || 'asc' }))
}
const setTabSortRules = (tab, rules) => {
  tabSortRules[tab] = Array.isArray(rules) ? rules : []
}
const activeSortRules = computed(() => getTabSortRules(activeTab.value))
const sortTableKey = computed(() =>
  activeSortRules.value.map(r => `${r.column}:${r.order}`).join('|') || 'no-sort'
)

const addFilterCondition = () => {
  filterConditions.value = [...filterConditions.value, { column: '', keyword: '' }]
}
const removeFilterCondition = (index) => {
  filterConditions.value = filterConditions.value.filter((_, i) => i !== index)
}
const handleHeaderClickSort = (column) => {
  void withDemandPlanMask(() => {
    const prop = column?.property
    if (!prop) return
    // 仅在显式标记 sortable=false 时禁止排序（自定义表头只会传 { property }）
    if (column?.sortable === false) return
    const tab = activeTab.value
    const cur = getTabSortRules(tab)[0]
    if (!cur || cur.column !== prop) {
      setTabSortRules(tab, [{ column: prop, order: 'asc' }])
      return
    }
    if (cur.order === 'asc') {
      setTabSortRules(tab, [{ column: prop, order: 'desc' }])
      return
    }
    setTabSortRules(tab, [])
  })
}
const getHeaderSortOrder = (prop) => {
  if (!prop) return ''
  const hit = activeSortRules.value.find(r => r.column === prop)
  return hit ? hit.order : ''
}

function compareOneRule(a, b, rule) {
  const key = rule.column
  let va = a[key]
  let vb = b[key]
  if (key === '__row_total') {
    const labels = CHANGE_DATA_DATE_LABELS || []
    const sumRow = (row) => labels.reduce((acc, lab) => {
      const raw = row?.[lab]
      if (raw == null || raw === '') return acc
      const n = Number(String(raw).trim().replace(/,/g, ''))
      return acc + (Number.isNaN(n) ? 0 : n)
    }, 0)
    va = sumRow(a)
    vb = sumRow(b)
  }
  const emptyA = va == null || va === ''
  const emptyB = vb == null || vb === ''
  let cmp = 0
  if (emptyA && emptyB) cmp = 0
  else if (emptyA) cmp = 1
  else if (emptyB) cmp = -1
  else {
    const na = Number(va)
    const nb = Number(vb)
    if (!isNaN(na) && !isNaN(nb)) cmp = na - nb
    else cmp = String(va).localeCompare(String(vb), 'zh-CN')
  }
  return rule.order === 'desc' ? -cmp : cmp
}
function getDemandPlanDefaultProjectKey (row) {
  return [
    row?.PC,
    row?.['产品组'],
    row?.PM,
    row?.['项目名称'],
    row?.['项目代码'],
    row?.['厂区'],
    row?.['线别'],
    row?.['制程'],
    row?.['制程周期']
  ]
    .map(v => (v ?? '').toString().trim())
    .join('||')
}
function getDemandPlanItemOrder (item) {
  const s = (item ?? '').toString().trim().toLowerCase()
  if (s === 'plan input') return 1
  if (s === 'real input') return 2
  if (s === 'plan output') return 3
  return 99
}
function getDemandPlanProjectSortOrder (row) {
  const raw = row?.projectSortOrder
  if (raw == null || raw === '') return Number.MAX_SAFE_INTEGER
  const n = Number(raw)
  return Number.isFinite(n) ? n : Number.MAX_SAFE_INTEGER
}
function getDemandPlanYearOrder (row) {
  const raw = row?.year
  if (raw == null || raw === '') return Number.MAX_SAFE_INTEGER
  const n = Number(raw)
  return Number.isFinite(n) ? n : Number.MAX_SAFE_INTEGER
}
function sortDemandPlanRowsByDefault (rows) {
  const copy = [...(rows || [])]
  copy.sort((a, b) => {
    const yearCmp = getDemandPlanYearOrder(a) - getDemandPlanYearOrder(b)
    if (yearCmp !== 0) return yearCmp
    const orderCmp = getDemandPlanProjectSortOrder(a) - getDemandPlanProjectSortOrder(b)
    if (orderCmp !== 0) return orderCmp
    const keyCmp = getDemandPlanDefaultProjectKey(a).localeCompare(getDemandPlanDefaultProjectKey(b), 'zh-CN')
    if (keyCmp !== 0) return keyCmp
    const itemCmp = getDemandPlanItemOrder(a?.Item) - getDemandPlanItemOrder(b?.Item)
    if (itemCmp !== 0) return itemCmp
    return String(a?.Item ?? '').localeCompare(String(b?.Item ?? ''), 'zh-CN')
  })
  return copy
}
function sortDemandPlanProjectRowsByDefault (rows) {
  const copy = [...(rows || [])]
  copy.sort((a, b) => {
    const yearCmp = getDemandPlanYearOrder(a) - getDemandPlanYearOrder(b)
    if (yearCmp !== 0) return yearCmp
    const orderCmp = getDemandPlanProjectSortOrder(a) - getDemandPlanProjectSortOrder(b)
    if (orderCmp !== 0) return orderCmp
    const keyCmp = getDemandPlanDefaultProjectKey(a).localeCompare(getDemandPlanDefaultProjectKey(b), 'zh-CN')
    if (keyCmp !== 0) return keyCmp
    return String(a?.['项目代码'] ?? '').localeCompare(String(b?.['项目代码'] ?? ''), 'zh-CN')
  })
  return copy
}
const applySortToArray = (arr, rules) => {
  if (!Array.isArray(rules) || rules.length === 0) return arr
  const copy = [...arr]
  copy.sort((a, b) => {
    for (const rule of rules) {
      const cmp = compareOneRule(a, b, rule)
      if (cmp !== 0) return cmp
    }
    return 0
  })
  return copy
}

// 表格数据
/** 各 Tab、变更数据弹窗等分页「条/页」统一选项 */
const UNIFIED_PAGE_SIZE_OPTIONS = [100, 300, 500, 800]

const tableData = ref([])
const formatYm = (y, m) => `${y}-${String(m).padStart(2, '0')}`
const addMonths = (dateLike, offset) => {
  const d = new Date(dateLike)
  d.setDate(1)
  d.setMonth(d.getMonth() + offset)
  return d
}
const getDefaultMonthRange = (baseDate = new Date()) => {
  const start = addMonths(baseDate, 0)
  const end = addMonths(baseDate, 11)
  return [
    formatYm(start.getFullYear(), start.getMonth() + 1),
    formatYm(end.getFullYear(), end.getMonth() + 1)
  ]
}
const getChangeDataDefaultMonthRange = (baseDate = new Date()) => {
  const start = addMonths(baseDate, 0)
  const end = addMonths(baseDate, 11)
  return [
    formatYm(start.getFullYear(), start.getMonth() + 1),
    formatYm(end.getFullYear(), end.getMonth() + 1)
  ]
}
const nowDate = new Date()
const queryYear = ref(getDefaultMonthRange(nowDate))
const detailPageNum = ref(1)
const detailPageSize = ref(500)
const selectedRows = ref([])

const normalizeYearValue = (v) => {
  if (v == null || v === '') return null
  const n = parseInt(String(v), 10)
  return Number.isFinite(n) ? n : null
}
const normalizeYearMonthValue = (v) => {
  if (v == null || v === '') return null
  const s = String(v).trim().replace(/\//g, '-')
  const m = s.match(/^(\d{4})(?:-(\d{1,2}))?$/)
  if (!m) return null
  const year = parseInt(m[1], 10)
  const monthRaw = m[2] == null ? 1 : parseInt(m[2], 10)
  if (!Number.isFinite(year) || !Number.isFinite(monthRaw)) return null
  const month = Math.min(12, Math.max(1, monthRaw))
  return { year, month }
}
const compareYearMonth = (a, b) => {
  if (!a || !b) return 0
  if (a.year !== b.year) return a.year - b.year
  return a.month - b.month
}
const getSelectedMonthRange = () => {
  if (Array.isArray(queryYear.value) && queryYear.value.length === 2) {
    const a = normalizeYearMonthValue(queryYear.value[0])
    const b = normalizeYearMonthValue(queryYear.value[1])
    if (!a || !b) return [null, null]
    return compareYearMonth(a, b) <= 0 ? [a, b] : [b, a]
  }
  const one = normalizeYearMonthValue(queryYear.value)
  return one ? [one, one] : [null, null]
}
const getSelectedYearRange = () => {
  const [startMonth, endMonth] = getSelectedMonthRange()
  if (!startMonth || !endMonth) return [null, null]
  return [startMonth.year, endMonth.year]
}
const getPrimaryYear = () => {
  const [start] = getSelectedYearRange()
  return start
}
const getSelectedYearList = () => {
  const [start, end] = getSelectedYearRange()
  if (start == null || end == null) return []
  const years = []
  for (let y = start; y <= end; y++) years.push(y)
  return years
}
const rebuildDateDrivenColumns = () => {
  const [startMonth, endMonth] = getSelectedMonthRange()
  const weekLabels = buildWeeklyLabelsByMonthRange(startMonth, endMonth)
  CHANGE_DATA_DATE_LABELS.splice(0, CHANGE_DATA_DATE_LABELS.length, ...weekLabels)
  YIELD_DATE_LABELS.splice(0, YIELD_DATE_LABELS.length, ...weekLabels)

  SUMMARY_TABLE_COLUMNS.splice(0, SUMMARY_TABLE_COLUMNS.length, ...SUMMARY_FIXED_COLUMNS)
  SUMMARY_TABLE_COLUMNS.push(...weekLabels.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 88 })))

  YIELD_TABLE_COLUMNS.splice(0, YIELD_TABLE_COLUMNS.length, ...YIELD_FIXED_COLUMNS)
  YIELD_TABLE_COLUMNS.push(...weekLabels.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 88 })))

  yieldTabDateTableColumns.splice(0, yieldTabDateTableColumns.length, ...weekLabels.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 88 })))

  const fixedChangeCols = [
    { prop: 'PC', label: 'PC', width: 72, align: 'center' },
    { prop: '产品组', label: '产品组', width: 70, align: 'center' },
    { prop: 'PM', label: 'PM', width: 64, align: 'center' },
    { prop: '项目名称', label: '项目名称', width: 80, align: 'center' },
    { prop: '项目代码', label: '项目代码', width: 80, align: 'center' },
    { prop: '厂区', label: '厂区', width: 72, align: 'center' },
    { prop: '线别', label: '线别', width: 72, align: 'center' },
    { prop: '制程', label: '制程', width: 80, align: 'center' },
    { prop: '制程周期', label: '制程周期', width: 72, align: 'center' },
    { prop: 'Item', label: 'Item', width: 80, align: 'center' }
  ]
  changeDataDialogColumns.splice(0, changeDataDialogColumns.length, ...fixedChangeCols)
  changeDataDialogColumns.push(...weekLabels.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 70, align: 'center' })))
}
const queryYearDisplay = computed(() => {
  const [start, end] = getSelectedMonthRange()
  if (!start || !end) return '-'
  const startText = `${start.year}/${start.month}`
  const endText = `${end.year}/${end.month}`
  return startText === endText ? startText : `${startText} - ${endText}`
})
const isYearInSelectedRange = (yearVal) => {
  const [start, end] = getSelectedYearRange()
  if (start == null || end == null) return false
  const y = normalizeYearValue(yearVal)
  if (y == null) return false
  return y >= start && y <= end
}

// ========== Beta~Ramp 项目 ==========
const betaRampSet = ref(new Set())
const betaRampPageNum = ref(1)
const betaRampPageSize = ref(500)
const betaRampTotal = ref(0)
const betaRampUniqueProjectCount = ref(0)
const betaRampDialogVisible = ref(false)
const betaRampDialogSelectedKeys = ref(new Set())
const betaRampSaving = ref(false)

function makeBetaRampKey(row) {
  return [
    (row['PC'] ?? '').toString().trim(),
    (row['产品组'] ?? '').toString().trim(),
    (row['PM'] ?? '').toString().trim(),
    (row['项目名称'] ?? '').toString().trim(),
    (row['项目代码'] ?? '').toString().trim(),
    (row['厂区'] ?? '').toString().trim(),
    (row['线别'] ?? '').toString().trim(),
    (row['制程'] ?? '').toString().trim()
  ].join('\t')
}

async function loadBetaRampList (useMask = true) {
  if (useMask) return withDemandPlanMask(() => loadBetaRampList(false))
  const years = getSelectedYearList()
  if (!years.length) { betaRampSet.value = new Set(); return }
  try {
    const s = new Set()
    // 项目标记不受当前年月范围限制：固定拉取全量年份区间
    const res = await getBetaRampListByRange(2000, 2100)
    const list = res?.data || []
    list.forEach(item => s.add(makeBetaRampKey(item)))
    betaRampSet.value = s
  } catch (e) {
    console.error('加载 Beta~Ramp 标记失败', e)
    betaRampSet.value = new Set()
  }
}

const allProjectsData = computed(() => {
  const list = sortDemandPlanRowsByDefault(tableData.value || [])
  const map = new Map()
  list.forEach(row => {
    const key = [
      (row['PC'] || '').trim(),
      (row['产品组'] || '').trim(),
      (row['PM'] || '').trim(),
      (row['项目名称'] || '').trim(),
      (row['项目代码'] || '').trim(),
      (row['厂区'] || '').trim(),
      (row['线别'] || '').trim(),
      (row['制程'] || '').trim()
    ].join('\t')
    const isBetaProject = betaRampSet.value.has(makeBetaRampKey(row))
    if (!map.has(key)) {
      map.set(key, {
        PC: row['PC'] || '',
        产品组: row['产品组'] || '',
        PM: row['PM'] || '',
        项目名称: row['项目名称'] || '',
        项目代码: row['项目代码'] || '',
        厂区: row['厂区'] || '',
        线别: row['线别'] || '',
        制程: row['制程'] || '',
        所属: isBetaProject ? 'Beta~Ramp' : '投产明细',
        制程周期: row['制程周期'] || '',
        Item: row['Item'] || ''
      })
      return
    }
    // 同一 key 只展示 1 行，但若该 key 在 Beta 集合中，需在删除弹窗里可见地标识出来
    if (isBetaProject) {
      const hit = map.get(key)
      if (hit) hit['所属'] = 'Beta~Ramp'
    }
  })
  return sortDemandPlanProjectRowsByDefault(Array.from(map.values()))
})

const deleteProjectHeaderFilterAllowed = reactive({})
const deleteProjectFilterCommitSuppressed = ref(false)
const deleteProjectFilterPopoverDraft = ref(new Set())
const deleteProjectFilterPopoverProp = ref('')
const deleteProjectFilterSearch = ref('')
const deleteProjectFilterPopoverRefs = ref({})

function setDeleteProjectFilterPopoverRef (prop, el) {
  if (el) deleteProjectFilterPopoverRefs.value[prop] = el
  else delete deleteProjectFilterPopoverRefs.value[prop]
}

function clearAllDeleteProjectHeaderFilters () {
  Object.keys(deleteProjectHeaderFilterAllowed).forEach(k => {
    delete deleteProjectHeaderFilterAllowed[k]
  })
}

function getDeleteProjectHeaderUniqueKeys (prop) {
  const set = new Set()
  ;(allProjectsData.value || []).forEach((row) => {
    set.add(toDetailFilterKey(row?.[prop]))
  })
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isDeleteProjectHeaderFilterActive (prop) {
  return !!(deleteProjectHeaderFilterAllowed[prop])
}

function onDeleteProjectFilterPopoverShow (prop) {
  deleteProjectFilterCommitSuppressed.value = true
  deleteProjectFilterPopoverProp.value = prop
  const full = getDeleteProjectHeaderUniqueKeys(prop)
  const allowed = deleteProjectHeaderFilterAllowed[prop]
  if (!allowed) deleteProjectFilterPopoverDraft.value = new Set(full)
  else deleteProjectFilterPopoverDraft.value = new Set(allowed)
  deleteProjectFilterSearch.value = ''
  nextTick(() => {
    deleteProjectFilterCommitSuppressed.value = false
  })
}

const deleteProjectFilterDraftAsArray = computed({
  get () {
    return Array.from(deleteProjectFilterPopoverDraft.value || [])
  },
  set (arr) {
    deleteProjectFilterPopoverDraft.value = new Set(arr || [])
  }
})

const deleteProjectFilterVisibleOptions = computed(() => {
  const prop = deleteProjectFilterPopoverProp.value
  if (!prop) return []
  const all = getDeleteProjectHeaderUniqueKeys(prop)
  const q = (deleteProjectFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitDeleteProjectHeaderFilter (colProp) {
  const full = getDeleteProjectHeaderUniqueKeys(colProp)
  const draft = deleteProjectFilterPopoverDraft.value
  if (draft.size === full.length) delete deleteProjectHeaderFilterAllowed[colProp]
  else deleteProjectHeaderFilterAllowed[colProp] = new Set(draft)
}

function onDeleteProjectHeaderCheckboxChange (colProp) {
  if (deleteProjectFilterCommitSuppressed.value) return
  commitDeleteProjectHeaderFilter(colProp)
}

function selectAllDeleteProjectFilterDraft (colProp) {
  deleteProjectFilterPopoverDraft.value = new Set(getDeleteProjectHeaderUniqueKeys(colProp))
  commitDeleteProjectHeaderFilter(colProp)
}

function clearDeleteProjectFilterDraft (colProp) {
  deleteProjectFilterPopoverDraft.value = new Set()
  commitDeleteProjectHeaderFilter(colProp)
}

function isDeleteProjectFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getDeleteProjectHeaderUniqueKeys(colProp), deleteProjectFilterPopoverDraft.value)
}

function toggleDeleteProjectFilterDraft (colProp) {
  if (isDeleteProjectFilterDraftAllSelected(colProp)) clearDeleteProjectFilterDraft(colProp)
  else selectAllDeleteProjectFilterDraft(colProp)
}

function applyDeleteProjectHeaderFilters (rows) {
  let out = rows || []
  for (const prop of Object.keys(deleteProjectHeaderFilterAllowed)) {
    const allowed = deleteProjectHeaderFilterAllowed[prop]
    if (!allowed) continue
    if (allowed.size === 0) return []
    out = out.filter(row => allowed.has(toDetailFilterKey(row?.[prop])))
  }
  return out
}

const filteredDeleteProjectData = computed(() => applyDeleteProjectHeaderFilters(allProjectsData.value || []))

const getFilteredData = () => {
  const years = getSelectedYearList()
  if (!years.length) return []
  let filtered = tableData.value || []
  const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
  if (activeFilters.length > 0) {
    filtered = filtered.filter(row => {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue == null || columnValue === '') return false
        return String(columnValue).toLowerCase().includes(filter.keyword.trim().toLowerCase())
      })
    })
  }
  return filtered
}

const getFilteredYieldData = () => {
  const years = getSelectedYearList()
  if (!years.length) return []
  let filtered = [...(yieldTableData.value || [])]
  const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
  if (activeFilters.length > 0) {
    filtered = filtered.filter(row => {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue == null || columnValue === '') return false
        return String(columnValue).toLowerCase().includes(filter.keyword.trim().toLowerCase())
      })
    })
  }
  YIELD_SLICER_FIELDS.forEach(({ key }) => {
    const sel = yieldSlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has(normKeyPartForMatch(row[key] ?? '')))
    }
  })
  return filtered
}

// 良率：切片器（PC、产品组、PM、厂区、线别）
const YIELD_SLICER_FIELDS = [
  { key: 'PC', label: 'PC' },
  { key: '产品组', label: '产品组' },
  { key: 'PM', label: 'PM' },
  { key: '厂区', label: '厂区' },
  { key: '线别', label: '线别' },
]
const yieldSlicerSelections = reactive({
  'PC': new Set(),
  '产品组': new Set(),
  'PM': new Set(),
  '厂区': new Set(),
  '线别': new Set(),
})
const yieldSlicerOptions = computed(() => {
  const rows = yieldTableData.value || []
  const result = {}
  YIELD_SLICER_FIELDS.forEach(({ key }) => {
    const set = new Set()
    rows.forEach(row => {
      const v = normKeyPartForMatch(row[key] ?? '')
      if (v) set.add(v)
    })
    result[key] = Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(key, a, b))
  })
  return result
})
function toggleYieldSlicerItem(field, value) {
  void withDemandPlanMask(() => {
    const set = yieldSlicerSelections[field]
    if (set.has(value)) { set.delete(value) } else { set.add(value) }
    yieldPageNum.value = 1
  })
}
function clearYieldSlicer(field) {
  void withDemandPlanMask(() => {
    yieldSlicerSelections[field].clear()
    yieldPageNum.value = 1
  })
}
function clearAllYieldSlicers() {
  YIELD_SLICER_FIELDS.forEach(({ key }) => { yieldSlicerSelections[key].clear() })
}
function isYieldSlicerActive(field) {
  return yieldSlicerSelections[field].size > 0
}

// 投产明细：切片器
const DETAIL_SLICER_FIELDS = [
  { key: 'PC', label: 'PC' },
  { key: '产品组', label: '产品组' },
  { key: 'PM', label: 'PM' },
  { key: '厂区', label: '厂区' },
  { key: '线别', label: '线别' },
  { key: '制程', label: '制程' },
  { key: 'Item', label: 'Item' },
]
const detailSlicerSelections = reactive({
  'PC': new Set(),
  '产品组': new Set(),
  'PM': new Set(),
  '厂区': new Set(),
  '线别': new Set(),
  '制程': new Set(),
  'Item': new Set(),
})
const detailSlicerOptions = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return {}
  const rows = tableData.value || []
  const result = {}
  DETAIL_SLICER_FIELDS.forEach(({ key }) => {
    const set = new Set()
    rows.forEach(row => {
      const v = (row[key] ?? '').toString().trim()
      if (v) set.add(v)
    })
    result[key] = Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(key, a, b))
  })
  return result
})
function toggleDetailSlicerItem(field, value) {
  void withDemandPlanMask(() => {
    const set = detailSlicerSelections[field]
    if (set.has(value)) { set.delete(value) } else { set.add(value) }
  })
}
function clearDetailSlicer(field) {
  void withDemandPlanMask(() => {
    detailSlicerSelections[field].clear()
  })
}
function clearAllDetailSlicers() {
  DETAIL_SLICER_FIELDS.forEach(({ key }) => { detailSlicerSelections[key].clear() })
}
function isDetailSlicerActive(field) {
  return detailSlicerSelections[field].size > 0
}

// 投产明细表头：Excel 式列筛选（勾选要保留的值；空白格用「(空白)」）
const DETAIL_EMPTY_FILTER_KEY = '__EMPTY__'
const DETAIL_TABLE_DIMENSION_COLS = [
  { prop: 'PC', label: 'PC', width: 72, fixed: 'left' },
  { prop: '产品组', label: '产品组', width: 72, fixed: 'left' },
  { prop: 'PM', label: 'PM', width: 72, fixed: 'left' },
  { prop: '项目名称', label: '项目名称', width: 120, fixed: 'left' },
  { prop: '项目代码', label: '项目代码', width: 72, fixed: 'left' },
  { prop: '厂区', label: '厂区', width: 72, fixed: false },
  { prop: '线别', label: '线别', width: 72, fixed: false },
  { prop: '制程', label: '制程', width: 72, fixed: false },
  { prop: '制程周期', label: '制程周期', width: 30, fixed: false },
  { prop: 'Item', label: 'Item', width: 80, fixed: false }
]

const detailHeaderFilterAllowed = reactive({})
const detailFilterPopoverDraft = ref(new Set())
const detailFilterPopoverProp = ref('')
const detailFilterSearch = ref('')
const detailFilterPopoverRefs = ref({})

function setDetailFilterPopoverRef (prop, el) {
  if (el) detailFilterPopoverRefs.value[prop] = el
  else delete detailFilterPopoverRefs.value[prop]
}

function toDetailFilterKey (cellVal) {
  if (cellVal == null || cellVal === '') return DETAIL_EMPTY_FILTER_KEY
  return String(cellVal).trim()
}

/** 良率 Tab 表头筛选：与 normKeyPartForMatch 一致，避免「5,000」与「5000」拆成两项或筛不掉 */
function toYieldTabFilterKey (cellVal) {
  if (cellVal == null || String(cellVal).trim() === '') return DETAIL_EMPTY_FILTER_KEY
  return normKeyPartForMatch(cellVal)
}

function displayDetailFilterKey (k) {
  return k === DETAIL_EMPTY_FILTER_KEY ? '(空白)' : String(k)
}

/** Item 筛选项顺序：与三行结构 Plan Input → Real Input → Plan Output 一致（避免按字典序成 Plan Input / Plan Output / Real Input） */
const DEMAND_PLAN_ITEM_FILTER_ORDER = ['Plan Input', 'Real Input', 'Plan Output']
/** 总结 Tab rowType 列筛选项顺序（与 SUMMARY_IRRELEVANT_ROW_TYPES 一致） */
const DEMAND_PLAN_ROWTYPE_FILTER_ORDER = ['Plan Input', 'Real Input', 'input 达成']

function compareDetailFilterKeysForProp (prop, a, b) {
  if (a === DETAIL_EMPTY_FILTER_KEY) return -1
  if (b === DETAIL_EMPTY_FILTER_KEY) return 1
  if (prop === 'Item' || prop === 'rowType') {
    const order = prop === 'rowType' ? DEMAND_PLAN_ROWTYPE_FILTER_ORDER : DEMAND_PLAN_ITEM_FILTER_ORDER
    const ia = order.indexOf(String(a))
    const ib = order.indexOf(String(b))
    const hasA = ia >= 0
    const hasB = ib >= 0
    if (hasA && hasB) return ia - ib
    if (hasA && !hasB) return -1
    if (!hasA && hasB) return 1
  }
  return String(a).localeCompare(String(b), 'zh-CN')
}

function getDetailRowsBeforeHeaderFilter () {
  let filtered = getFilteredData()
  filtered = filtered.filter(row => !betaRampSet.value.has(makeBetaRampKey(row)))
  DETAIL_SLICER_FIELDS.forEach(({ key }) => {
    const sel = detailSlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has((row[key] ?? '').toString().trim()))
    }
  })
  return filtered
}

function getDetailHeaderUniqueKeys (prop) {
  const rows = getDetailRowsBeforeHeaderFilter()
  const set = new Set()
  rows.forEach(row => {
    set.add(toDetailFilterKey(row[prop]))
  })
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function applyTabColumnFilters (rows, allowedReactive, options = {}) {
  const rowKeyFn = options.rowKeyFn || toDetailFilterKey
  let out = rows
  for (const prop of Object.keys(allowedReactive)) {
    const allowed = allowedReactive[prop]
    if (!allowed) continue
    if (allowed.size === 0) return []
    out = out.filter(row => allowed.has(rowKeyFn(row[prop])))
  }
  return out
}

function applyDetailHeaderFilters (rows) {
  return applyTabColumnFilters(rows, detailHeaderFilterAllowed)
}

function clearAllDetailHeaderFilters () {
  Object.keys(detailHeaderFilterAllowed).forEach(k => {
    delete detailHeaderFilterAllowed[k]
  })
}

function isDetailHeaderFilterActive (prop) {
  return !!(detailHeaderFilterAllowed[prop])
}

const detailFilterCommitSuppressed = ref(false)

function onDetailFilterPopoverShow (prop) {
  detailFilterCommitSuppressed.value = true
  detailFilterPopoverProp.value = prop
  const full = getDetailHeaderUniqueKeys(prop)
  const allowed = detailHeaderFilterAllowed[prop]
  if (!allowed) {
    detailFilterPopoverDraft.value = new Set(full)
  } else {
    detailFilterPopoverDraft.value = new Set(allowed)
  }
  detailFilterSearch.value = ''
  nextTick(() => {
    detailFilterCommitSuppressed.value = false
  })
}

const detailFilterDraftAsArray = computed({
  get () {
    return Array.from(detailFilterPopoverDraft.value || [])
  },
  set (arr) {
    detailFilterPopoverDraft.value = new Set(arr || [])
  }
})

const detailFilterVisibleOptions = computed(() => {
  const prop = detailFilterPopoverProp.value
  if (!prop) return []
  const all = getDetailHeaderUniqueKeys(prop)
  const q = (detailFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitDetailHeaderFilter (colProp) {
  void withDemandPlanMask(() => {
    const full = getDetailHeaderUniqueKeys(colProp)
    const draft = detailFilterPopoverDraft.value
    if (draft.size === full.length) {
      delete detailHeaderFilterAllowed[colProp]
    } else {
      detailHeaderFilterAllowed[colProp] = new Set(draft)
    }
    detailPageNum.value = 1
  })
}

function onDetailHeaderCheckboxChange (colProp) {
  if (detailFilterCommitSuppressed.value) return
  commitDetailHeaderFilter(colProp)
}

function selectAllDetailFilterDraft (colProp) {
  const full = getDetailHeaderUniqueKeys(colProp)
  detailFilterPopoverDraft.value = new Set(full)
  commitDetailHeaderFilter(colProp)
}

function clearDetailFilterDraft (colProp) {
  detailFilterPopoverDraft.value = new Set()
  commitDetailHeaderFilter(colProp)
}

/** 表头筛选合并按钮：绿色=已全选（点此清空）；无底色=未全选（点此全选） */
function isHeaderFilterDraftAllSelected (fullKeys, draftSet) {
  const full = fullKeys || []
  if (full.length === 0) return false
  const d = draftSet || new Set()
  if (d.size !== full.length) return false
  return full.every(k => d.has(k))
}

function isDetailFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getDetailHeaderUniqueKeys(colProp), detailFilterPopoverDraft.value)
}
function toggleDetailFilterDraft (colProp) {
  if (isDetailFilterDraftAllSelected(colProp)) clearDetailFilterDraft(colProp)
  else selectAllDetailFilterDraft(colProp)
}

// 投产明细：切片器 + 表头勾选筛选 + 工具栏排序后的全量结果（未分页）
const detailSortedUnpaginated = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return []
  let filtered = getFilteredData()
  filtered = filtered.filter(row => !betaRampSet.value.has(makeBetaRampKey(row)))
  DETAIL_SLICER_FIELDS.forEach(({ key }) => {
    const sel = detailSlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has((row[key] ?? '').toString().trim()))
    }
  })
  filtered = applyDetailHeaderFilters(filtered)
  const rules = getTabSortRules('detail')
  if (!rules.length) return sortDemandPlanRowsByDefault(filtered)
  return applySortToArray(filtered, rules)
})

const detailTotal = computed(() => (detailSortedUnpaginated.value || []).length)

const detailUniqueProjectCount = computed(() => {
  const sorted = detailSortedUnpaginated.value || []
  const projectKeySet = new Set()
  sorted.forEach(row => projectKeySet.add(makeBetaRampKey(row)))
  return projectKeySet.size
})

// ---------- 其他 Tab：表头筛选（投产汇总周/月、总结、良率、Beta~Ramp）----------
const SUMMARY_WEEK_FILTER_COLS = [
  { prop: '厂区', label: '厂区', width: 80 },
  { prop: '线别', label: '线别', width: 80 },
  { prop: '制程', label: '制程', width: 80 },
  { prop: 'Item', label: 'Item', width: 140 }
]
const SUMMARY_MONTHLY_FILTER_COLS = [
  { prop: '厂区', label: '厂区', width: 80 },
  { prop: '线别', label: '线别', width: 80 },
  { prop: '项目名称', label: '项目名称', width: 200 },
  { prop: '制程', label: '制程', width: 80 }
]
const SUMMARY_IRRELEVANT_FILTER_COLS = [
  { prop: 'product_link', label: '产品组', width: 140 },
  { prop: '厂别+线别+制程', label: '厂别+线别+制程', width: 240 },
  { prop: 'rowType', label: '', width: 120 }
]

const SUMMARY_IRRELEVANT_STRONG_COL_PROPS = new Set([
  ...(SUMMARY_IRRELEVANT_FILTER_COLS || []).map(c => c?.prop).filter(Boolean),
  '__row_total'
])

const betaRampHeaderFilterAllowed = reactive({})
const betaRampFilterPopoverDraft = ref(new Set())
const betaRampFilterPopoverProp = ref('')
const betaRampFilterSearch = ref('')
const betaRampFilterPopoverRefs = ref({})
const betaRampFilterCommitSuppressed = ref(false)

function setBetaRampFilterPopoverRef (prop, el) {
  if (el) betaRampFilterPopoverRefs.value[prop] = el
  else delete betaRampFilterPopoverRefs.value[prop]
}

function getBetaRampRowsBeforeHeaderFilter () {
  const years = getSelectedYearList()
  if (!years.length) return []
  let filtered = getFilteredData()
  filtered = filtered.filter(row => betaRampSet.value.has(makeBetaRampKey(row)))
  BETA_RAMP_SLICER_FIELDS.forEach(({ key }) => {
    const sel = betaRampSlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has((row[key] ?? '').toString().trim()))
    }
  })
  return filtered
}

function getBetaRampHeaderUniqueKeys (prop) {
  const rows = getBetaRampRowsBeforeHeaderFilter()
  const set = new Set()
  rows.forEach(row => set.add(toDetailFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isBetaRampHeaderFilterActive (prop) {
  return !!(betaRampHeaderFilterAllowed[prop])
}

function onBetaRampFilterPopoverShow (prop) {
  betaRampFilterCommitSuppressed.value = true
  betaRampFilterPopoverProp.value = prop
  const full = getBetaRampHeaderUniqueKeys(prop)
  const allowed = betaRampHeaderFilterAllowed[prop]
  betaRampFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  betaRampFilterSearch.value = ''
  nextTick(() => { betaRampFilterCommitSuppressed.value = false })
}

const betaRampFilterDraftAsArray = computed({
  get () { return Array.from(betaRampFilterPopoverDraft.value || []) },
  set (arr) { betaRampFilterPopoverDraft.value = new Set(arr || []) }
})

const betaRampFilterVisibleOptions = computed(() => {
  const prop = betaRampFilterPopoverProp.value
  if (!prop) return []
  const all = getBetaRampHeaderUniqueKeys(prop)
  const q = (betaRampFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitBetaRampHeaderFilter (colProp) {
  void withDemandPlanMask(() => {
    const full = getBetaRampHeaderUniqueKeys(colProp)
    const draft = betaRampFilterPopoverDraft.value
    if (draft.size === full.length) delete betaRampHeaderFilterAllowed[colProp]
    else betaRampHeaderFilterAllowed[colProp] = new Set(draft)
    betaRampPageNum.value = 1
  })
}

function onBetaRampHeaderCheckboxChange (colProp) {
  if (betaRampFilterCommitSuppressed.value) return
  commitBetaRampHeaderFilter(colProp)
}

function selectAllBetaRampFilterDraft (colProp) {
  betaRampFilterPopoverDraft.value = new Set(getBetaRampHeaderUniqueKeys(colProp))
  commitBetaRampHeaderFilter(colProp)
}

function clearBetaRampFilterDraft (colProp) {
  betaRampFilterPopoverDraft.value = new Set()
  commitBetaRampHeaderFilter(colProp)
}

function isBetaRampFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getBetaRampHeaderUniqueKeys(colProp), betaRampFilterPopoverDraft.value)
}
function toggleBetaRampFilterDraft (colProp) {
  if (isBetaRampFilterDraftAllSelected(colProp)) clearBetaRampFilterDraft(colProp)
  else selectAllBetaRampFilterDraft(colProp)
}

function clearBetaRampHeaderFilters () {
  Object.keys(betaRampHeaderFilterAllowed).forEach(k => delete betaRampHeaderFilterAllowed[k])
}

// 投产汇总-周
const summaryHeaderFilterAllowed = reactive({})
const summaryFilterPopoverDraft = ref(new Set())
const summaryFilterPopoverProp = ref('')
const summaryFilterSearch = ref('')
const summaryFilterPopoverRefs = ref({})
const summaryFilterCommitSuppressed = ref(false)

function setSummaryFilterPopoverRef (prop, el) {
  if (el) summaryFilterPopoverRefs.value[prop] = el
  else delete summaryFilterPopoverRefs.value[prop]
}

function getSummaryHeaderUniqueKeys (prop) {
  const rows = summaryAggregatedData.value || []
  const set = new Set()
  rows.forEach(row => set.add(toDetailFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isSummaryHeaderFilterActive (prop) {
  return !!(summaryHeaderFilterAllowed[prop])
}

function onSummaryFilterPopoverShow (prop) {
  summaryFilterCommitSuppressed.value = true
  summaryFilterPopoverProp.value = prop
  const full = getSummaryHeaderUniqueKeys(prop)
  const allowed = summaryHeaderFilterAllowed[prop]
  summaryFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  summaryFilterSearch.value = ''
  nextTick(() => { summaryFilterCommitSuppressed.value = false })
}

const summaryFilterDraftAsArray = computed({
  get () { return Array.from(summaryFilterPopoverDraft.value || []) },
  set (arr) { summaryFilterPopoverDraft.value = new Set(arr || []) }
})

const summaryFilterVisibleOptions = computed(() => {
  const prop = summaryFilterPopoverProp.value
  if (!prop) return []
  const all = getSummaryHeaderUniqueKeys(prop)
  const q = (summaryFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitSummaryHeaderFilter (colProp) {
  void withDemandPlanMask(() => {
    const full = getSummaryHeaderUniqueKeys(colProp)
    const draft = summaryFilterPopoverDraft.value
    if (draft.size === full.length) delete summaryHeaderFilterAllowed[colProp]
    else summaryHeaderFilterAllowed[colProp] = new Set(draft)
  })
}

function onSummaryHeaderCheckboxChange (colProp) {
  if (summaryFilterCommitSuppressed.value) return
  commitSummaryHeaderFilter(colProp)
}

function selectAllSummaryFilterDraft (colProp) {
  summaryFilterPopoverDraft.value = new Set(getSummaryHeaderUniqueKeys(colProp))
  commitSummaryHeaderFilter(colProp)
}

function clearSummaryFilterDraft (colProp) {
  summaryFilterPopoverDraft.value = new Set()
  commitSummaryHeaderFilter(colProp)
}

function isSummaryFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getSummaryHeaderUniqueKeys(colProp), summaryFilterPopoverDraft.value)
}
function toggleSummaryFilterDraft (colProp) {
  if (isSummaryFilterDraftAllSelected(colProp)) clearSummaryFilterDraft(colProp)
  else selectAllSummaryFilterDraft(colProp)
}

function clearSummaryHeaderFilters () {
  Object.keys(summaryHeaderFilterAllowed).forEach(k => delete summaryHeaderFilterAllowed[k])
}

// 项目投产汇总-月度
const summaryMonthlyHeaderFilterAllowed = reactive({})
const summaryMonthlyFilterPopoverDraft = ref(new Set())
const summaryMonthlyFilterPopoverProp = ref('')
const summaryMonthlyFilterSearch = ref('')
const summaryMonthlyFilterPopoverRefs = ref({})
const summaryMonthlyFilterCommitSuppressed = ref(false)

function setSummaryMonthlyFilterPopoverRef (prop, el) {
  if (el) summaryMonthlyFilterPopoverRefs.value[prop] = el
  else delete summaryMonthlyFilterPopoverRefs.value[prop]
}

function getSummaryMonthlyHeaderUniqueKeys (prop) {
  const rows = summaryMonthlyAggregatedData.value || []
  const set = new Set()
  rows.forEach(row => set.add(toDetailFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isSummaryMonthlyHeaderFilterActive (prop) {
  return !!(summaryMonthlyHeaderFilterAllowed[prop])
}

function onSummaryMonthlyFilterPopoverShow (prop) {
  summaryMonthlyFilterCommitSuppressed.value = true
  summaryMonthlyFilterPopoverProp.value = prop
  const full = getSummaryMonthlyHeaderUniqueKeys(prop)
  const allowed = summaryMonthlyHeaderFilterAllowed[prop]
  summaryMonthlyFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  summaryMonthlyFilterSearch.value = ''
  nextTick(() => { summaryMonthlyFilterCommitSuppressed.value = false })
}

const summaryMonthlyFilterDraftAsArray = computed({
  get () { return Array.from(summaryMonthlyFilterPopoverDraft.value || []) },
  set (arr) { summaryMonthlyFilterPopoverDraft.value = new Set(arr || []) }
})

const summaryMonthlyFilterVisibleOptions = computed(() => {
  const prop = summaryMonthlyFilterPopoverProp.value
  if (!prop) return []
  const all = getSummaryMonthlyHeaderUniqueKeys(prop)
  const q = (summaryMonthlyFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitSummaryMonthlyHeaderFilter (colProp) {
  void withDemandPlanMask(() => {
    const full = getSummaryMonthlyHeaderUniqueKeys(colProp)
    const draft = summaryMonthlyFilterPopoverDraft.value
    if (draft.size === full.length) delete summaryMonthlyHeaderFilterAllowed[colProp]
    else summaryMonthlyHeaderFilterAllowed[colProp] = new Set(draft)
  })
}

function onSummaryMonthlyHeaderCheckboxChange (colProp) {
  if (summaryMonthlyFilterCommitSuppressed.value) return
  commitSummaryMonthlyHeaderFilter(colProp)
}

function selectAllSummaryMonthlyFilterDraft (colProp) {
  summaryMonthlyFilterPopoverDraft.value = new Set(getSummaryMonthlyHeaderUniqueKeys(colProp))
  commitSummaryMonthlyHeaderFilter(colProp)
}

function clearSummaryMonthlyFilterDraft (colProp) {
  summaryMonthlyFilterPopoverDraft.value = new Set()
  commitSummaryMonthlyHeaderFilter(colProp)
}

function isSummaryMonthlyFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getSummaryMonthlyHeaderUniqueKeys(colProp), summaryMonthlyFilterPopoverDraft.value)
}
function toggleSummaryMonthlyFilterDraft (colProp) {
  if (isSummaryMonthlyFilterDraftAllSelected(colProp)) clearSummaryMonthlyFilterDraft(colProp)
  else selectAllSummaryMonthlyFilterDraft(colProp)
}

function clearSummaryMonthlyHeaderFilters () {
  Object.keys(summaryMonthlyHeaderFilterAllowed).forEach(k => delete summaryMonthlyHeaderFilterAllowed[k])
}

// 总结 Tab
const summaryIrrelevantHeaderFilterAllowed = reactive({})
const summaryIrrelevantFilterPopoverDraft = ref(new Set())
const summaryIrrelevantFilterPopoverProp = ref('')
const summaryIrrelevantFilterSearch = ref('')
const summaryIrrelevantFilterPopoverRefs = ref({})
const summaryIrrelevantFilterCommitSuppressed = ref(false)

function setSummaryIrrelevantFilterPopoverRef (prop, el) {
  if (el) summaryIrrelevantFilterPopoverRefs.value[prop] = el
  else delete summaryIrrelevantFilterPopoverRefs.value[prop]
}

function getSummaryIrrelevantRowsBeforeHeaderFilter () {
  return buildSummaryIrrelevantRows()
}

function getSummaryIrrelevantHeaderUniqueKeys (prop) {
  const rows = getSummaryIrrelevantRowsBeforeHeaderFilter()
  const set = new Set()
  rows.forEach(row => set.add(toDetailFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isSummaryIrrelevantHeaderFilterActive (prop) {
  return !!(summaryIrrelevantHeaderFilterAllowed[prop])
}

function onSummaryIrrelevantFilterPopoverShow (prop) {
  summaryIrrelevantFilterCommitSuppressed.value = true
  summaryIrrelevantFilterPopoverProp.value = prop
  const full = getSummaryIrrelevantHeaderUniqueKeys(prop)
  const allowed = summaryIrrelevantHeaderFilterAllowed[prop]
  summaryIrrelevantFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  summaryIrrelevantFilterSearch.value = ''
  nextTick(() => { summaryIrrelevantFilterCommitSuppressed.value = false })
}

const summaryIrrelevantFilterDraftAsArray = computed({
  get () { return Array.from(summaryIrrelevantFilterPopoverDraft.value || []) },
  set (arr) { summaryIrrelevantFilterPopoverDraft.value = new Set(arr || []) }
})

const summaryIrrelevantFilterVisibleOptions = computed(() => {
  const prop = summaryIrrelevantFilterPopoverProp.value
  if (!prop) return []
  const all = getSummaryIrrelevantHeaderUniqueKeys(prop)
  const q = (summaryIrrelevantFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitSummaryIrrelevantHeaderFilter (colProp) {
  void withDemandPlanMask(() => {
    const full = getSummaryIrrelevantHeaderUniqueKeys(colProp)
    const draft = summaryIrrelevantFilterPopoverDraft.value
    if (draft.size === full.length) delete summaryIrrelevantHeaderFilterAllowed[colProp]
    else summaryIrrelevantHeaderFilterAllowed[colProp] = new Set(draft)
  })
}

function onSummaryIrrelevantHeaderCheckboxChange (colProp) {
  if (summaryIrrelevantFilterCommitSuppressed.value) return
  commitSummaryIrrelevantHeaderFilter(colProp)
}

function selectAllSummaryIrrelevantFilterDraft (colProp) {
  summaryIrrelevantFilterPopoverDraft.value = new Set(getSummaryIrrelevantHeaderUniqueKeys(colProp))
  commitSummaryIrrelevantHeaderFilter(colProp)
}

function clearSummaryIrrelevantFilterDraft (colProp) {
  summaryIrrelevantFilterPopoverDraft.value = new Set()
  commitSummaryIrrelevantHeaderFilter(colProp)
}

function isSummaryIrrelevantFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getSummaryIrrelevantHeaderUniqueKeys(colProp), summaryIrrelevantFilterPopoverDraft.value)
}
function toggleSummaryIrrelevantFilterDraft (colProp) {
  if (isSummaryIrrelevantFilterDraftAllSelected(colProp)) clearSummaryIrrelevantFilterDraft(colProp)
  else selectAllSummaryIrrelevantFilterDraft(colProp)
}

function clearSummaryIrrelevantHeaderFilters () {
  Object.keys(summaryIrrelevantHeaderFilterAllowed).forEach(k => delete summaryIrrelevantHeaderFilterAllowed[k])
}

// 良率 Tab
const yieldHeaderFilterAllowed = reactive({})
const yieldTabFilterPopoverDraft = ref(new Set())
const yieldTabFilterPopoverProp = ref('')
const yieldTabFilterSearch = ref('')
const yieldTabFilterPopoverRefs = ref({})
const yieldTabFilterCommitSuppressed = ref(false)
const yieldDeleteHeaderFilterAllowed = reactive({})
const yieldDeleteFilterPopoverDraft = ref(new Set())
const yieldDeleteFilterPopoverProp = ref('')
const yieldDeleteFilterSearch = ref('')
const yieldDeleteFilterPopoverRefs = ref({})
const yieldDeleteFilterCommitSuppressed = ref(false)

function setYieldTabFilterPopoverRef (prop, el) {
  if (el) yieldTabFilterPopoverRefs.value[prop] = el
  else delete yieldTabFilterPopoverRefs.value[prop]
}

function getYieldRowsBeforeHeaderFilter () {
  return getFilteredYieldData()
}

function getYieldTabHeaderUniqueKeys (prop) {
  const rows = getYieldRowsBeforeHeaderFilter()
  const set = new Set()
  rows.forEach(row => set.add(toYieldTabFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isYieldTabHeaderFilterActive (prop) {
  return !!(yieldHeaderFilterAllowed[prop])
}

function onYieldTabFilterPopoverShow (prop) {
  yieldTabFilterCommitSuppressed.value = true
  yieldTabFilterPopoverProp.value = prop
  const full = getYieldTabHeaderUniqueKeys(prop)
  const allowed = yieldHeaderFilterAllowed[prop]
  yieldTabFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  yieldTabFilterSearch.value = ''
  nextTick(() => { yieldTabFilterCommitSuppressed.value = false })
}

const yieldTabFilterDraftAsArray = computed({
  get () { return Array.from(yieldTabFilterPopoverDraft.value || []) },
  set (arr) { yieldTabFilterPopoverDraft.value = new Set(arr || []) }
})

const yieldTabFilterVisibleOptions = computed(() => {
  const prop = yieldTabFilterPopoverProp.value
  if (!prop) return []
  const all = getYieldTabHeaderUniqueKeys(prop)
  const q = (yieldTabFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitYieldTabHeaderFilter (colProp) {
  void withDemandPlanMask(() => {
    const full = getYieldTabHeaderUniqueKeys(colProp)
    const draft = yieldTabFilterPopoverDraft.value
    if (draft.size === full.length) delete yieldHeaderFilterAllowed[colProp]
    else yieldHeaderFilterAllowed[colProp] = new Set(draft)
    yieldPageNum.value = 1
  })
}

function onYieldTabHeaderCheckboxChange (colProp) {
  if (yieldTabFilterCommitSuppressed.value) return
  commitYieldTabHeaderFilter(colProp)
}

function selectAllYieldTabFilterDraft (colProp) {
  yieldTabFilterPopoverDraft.value = new Set(getYieldTabHeaderUniqueKeys(colProp))
  commitYieldTabHeaderFilter(colProp)
}

function clearYieldTabFilterDraft (colProp) {
  yieldTabFilterPopoverDraft.value = new Set()
  commitYieldTabHeaderFilter(colProp)
}

function isYieldTabFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getYieldTabHeaderUniqueKeys(colProp), yieldTabFilterPopoverDraft.value)
}
function toggleYieldTabFilterDraft (colProp) {
  if (isYieldTabFilterDraftAllSelected(colProp)) clearYieldTabFilterDraft(colProp)
  else selectAllYieldTabFilterDraft(colProp)
}

function clearYieldHeaderFilters () {
  Object.keys(yieldHeaderFilterAllowed).forEach(k => delete yieldHeaderFilterAllowed[k])
}

function setYieldDeleteFilterPopoverRef (prop, el) {
  if (el) yieldDeleteFilterPopoverRefs.value[prop] = el
  else delete yieldDeleteFilterPopoverRefs.value[prop]
}

function getYieldDeleteRowsBeforeHeaderFilter () {
  return getFilteredYieldData()
}

function getYieldDeleteHeaderUniqueKeys (prop) {
  const rows = getYieldDeleteRowsBeforeHeaderFilter()
  const set = new Set()
  rows.forEach(row => set.add(toYieldTabFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isYieldDeleteHeaderFilterActive (prop) {
  return !!yieldDeleteHeaderFilterAllowed[prop]
}

function onYieldDeleteFilterPopoverShow (prop) {
  yieldDeleteFilterCommitSuppressed.value = true
  yieldDeleteFilterPopoverProp.value = prop
  const full = getYieldDeleteHeaderUniqueKeys(prop)
  const allowed = yieldDeleteHeaderFilterAllowed[prop]
  yieldDeleteFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  yieldDeleteFilterSearch.value = ''
  nextTick(() => { yieldDeleteFilterCommitSuppressed.value = false })
}

const yieldDeleteFilterDraftAsArray = computed({
  get () { return Array.from(yieldDeleteFilterPopoverDraft.value || []) },
  set (arr) { yieldDeleteFilterPopoverDraft.value = new Set(arr || []) }
})

const yieldDeleteFilterVisibleOptions = computed(() => {
  const prop = yieldDeleteFilterPopoverProp.value
  if (!prop) return []
  const all = getYieldDeleteHeaderUniqueKeys(prop)
  const q = (yieldDeleteFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitYieldDeleteHeaderFilter (colProp) {
  const full = getYieldDeleteHeaderUniqueKeys(colProp)
  const draft = yieldDeleteFilterPopoverDraft.value
  if (draft.size === full.length) delete yieldDeleteHeaderFilterAllowed[colProp]
  else yieldDeleteHeaderFilterAllowed[colProp] = new Set(draft)
  yieldDeletePageNum.value = 1
}

function onYieldDeleteHeaderCheckboxChange (colProp) {
  if (yieldDeleteFilterCommitSuppressed.value) return
  commitYieldDeleteHeaderFilter(colProp)
}

function selectAllYieldDeleteFilterDraft (colProp) {
  yieldDeleteFilterPopoverDraft.value = new Set(getYieldDeleteHeaderUniqueKeys(colProp))
  commitYieldDeleteHeaderFilter(colProp)
}

function clearYieldDeleteFilterDraft (colProp) {
  yieldDeleteFilterPopoverDraft.value = new Set()
  commitYieldDeleteHeaderFilter(colProp)
}

function isYieldDeleteFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getYieldDeleteHeaderUniqueKeys(colProp), yieldDeleteFilterPopoverDraft.value)
}

function toggleYieldDeleteFilterDraft (colProp) {
  if (isYieldDeleteFilterDraftAllSelected(colProp)) clearYieldDeleteFilterDraft(colProp)
  else selectAllYieldDeleteFilterDraft(colProp)
}

function clearYieldDeleteHeaderFilters () {
  Object.keys(yieldDeleteHeaderFilterAllowed).forEach(k => delete yieldDeleteHeaderFilterAllowed[k])
}

function clearAllDemandPlanTabHeaderFilters () {
  clearAllDetailHeaderFilters()
  clearBetaRampHeaderFilters()
  clearSummaryHeaderFilters()
  clearSummaryMonthlyHeaderFilters()
  clearSummaryIrrelevantHeaderFilters()
  clearYieldHeaderFilters()
}

/** 顶部「清除筛选」：清空所有 Tab 的切片器、表头筛选、排序及工具栏多列筛选（不改年份范围） */
function clearAllTabFilters () {
  void withDemandPlanMask(() => {
    filterConditions.value = [{ column: '', keyword: '' }]
    clearAllDemandPlanTabHeaderFilters()
    clearAllDetailSlicers()
    clearAllBetaRampSlicers()
    clearAllWeeklySlicers()
    clearAllMonthlySlicers()
    clearAllYieldSlicers()
    setTabSortRules('detail', [])
    setTabSortRules('betaRamp', [])
    setTabSortRules('summary', [])
    setTabSortRules('summaryMonthly', [])
    setTabSortRules('summaryIrrelevant', [])
    setTabSortRules('yield', [])
    detailPageNum.value = 1
    betaRampPageNum.value = 1
    yieldPageNum.value = 1
    ElMessage.success('已清除所有 Tab 筛选')
  })
}

// 投产汇总-周：切片器
const WEEKLY_SLICER_FIELDS = [
  { key: '厂区', label: '厂区' },
  { key: '线别', label: '线别' },
  { key: '制程', label: '制程' },
  { key: 'Item', label: 'Item' },
  { key: 'PM', label: 'PM' },
]
const weeklySlicerSelections = reactive({
  '厂区': new Set(),
  '线别': new Set(),
  '制程': new Set(),
  'Item': new Set(),
  'PM': new Set(),
})
const weeklySlicerOptions = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return {}
  const rows = tableData.value || []
  const result = {}
  WEEKLY_SLICER_FIELDS.forEach(({ key }) => {
    const set = new Set()
    rows.forEach(row => {
      const v = (row[key] ?? '').toString().trim()
      if (v) set.add(v)
    })
    result[key] = Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(key, a, b))
  })
  return result
})
function toggleWeeklySlicerItem(field, value) {
  void withDemandPlanMask(() => {
    const set = weeklySlicerSelections[field]
    if (set.has(value)) { set.delete(value) } else { set.add(value) }
  })
}
function clearWeeklySlicer(field) {
  void withDemandPlanMask(() => {
    weeklySlicerSelections[field].clear()
  })
}
function clearAllWeeklySlicers() {
  WEEKLY_SLICER_FIELDS.forEach(({ key }) => { weeklySlicerSelections[key].clear() })
}
function isWeeklySlicerActive(field) {
  return weeklySlicerSelections[field].size > 0
}
function getSlicerColsFor2Rows(options) {
  const count = (options || []).length
  return Math.max(1, Math.ceil(count / 2))
}
watch(queryYear, () => {
  void withDemandPlanMask(() => {
    rebuildDateDrivenColumns()
    clearAllDemandPlanTabHeaderFilters()
    clearAllDetailSlicers(); clearAllBetaRampSlicers(); clearAllWeeklySlicers(); clearAllMonthlySlicers(); clearAllYieldSlicers()
  })
})

// 汇总：从投产明细按 厂区、线别、制程、Item 分组，日期列求和
function parseNum(v) {
  if (v == null || v === '') return 0
  const s = String(v).trim().replace(/,/g, '')
  const n = Number(s)
  return Number.isNaN(n) ? 0 : n
}
function getRowTotalByLabels(row, labels) {
  if (!row || !Array.isArray(labels) || labels.length === 0) return 0
  return labels.reduce((sum, label) => sum + parseNum(row?.[label]), 0)
}

const getDemandPlanDetailHeaderCellStyle = () => ({
  background: '#B7DEE8',
  color: '#1e293b',
  textAlign: 'center',
  fontSize: '12px',
  padding: '4px 12px',
  fontWeight: '600'
})

function detailElColumnFixed(prop) {
  const cols = DETAIL_TABLE_DIMENSION_COLS || []
  const idx = cols.findIndex(c => c.prop === prop)
  if (idx < 0) return false
  if (!detailFreezeEnabled.value) {
    return cols[idx].fixed === 'left' ? 'left' : false
  }
  const endIdx = cols.findIndex(c => c.prop === 'Item')
  const end = endIdx >= 0 ? endIdx : cols.length - 1
  return idx <= end ? 'left' : false
}

function onDetailElTableHeaderDrag(newWidth, _oldWidth, column) {
  const prop = column?.property
  if (!prop) return
  const labels = CHANGE_DATA_DATE_LABELS || []
  if (prop === '__row_total' || labels.includes(prop)) {
    detailExtraColumnWidths.value = { ...detailExtraColumnWidths.value, [prop]: newWidth }
    persistColumnWidths(DETAIL_EXTRA_COLUMN_WIDTHS_STORAGE_KEY, detailExtraColumnWidths.value)
  } else {
    columnWidths.value = { ...columnWidths.value, [prop]: newWidth }
    persistColumnWidths(DETAIL_COLUMN_WIDTHS_STORAGE_KEY, columnWidths.value)
  }
}

const detailIndexMethod = (index) => (detailPageNum.value - 1) * detailPageSize.value + index + 1

const detailSummaryMethod = ({ columns }) => {
  const allRows = detailSortedUnpaginated.value || []
  const labels = CHANGE_DATA_DATE_LABELS || []
  const sums = []
  columns.forEach((col, index) => {
    const prop = col.property
    if (index === 0) {
      sums.push('合计')
      return
    }
    if (!prop) {
      sums.push('')
      return
    }
    if (prop === '__row_total') {
      sums.push(allRows.reduce((acc, row) => acc + parseNum(getRowTotalByLabels(row, labels)), 0))
      return
    }
    if (labels.includes(prop)) {
      sums.push(allRows.reduce((acc, row) => acc + parseNum(row?.[prop]), 0))
      return
    }
    sums.push('')
  })
  return sums
}

const summaryAggregatedData = computed(() => {
  let filtered = getFilteredData()
  WEEKLY_SLICER_FIELDS.forEach(({ key }) => {
    const sel = weeklySlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has((row[key] ?? '').toString().trim()))
    }
  })
  const keyCols = ['厂区', '线别', '制程', 'Item']
  const map = new Map()
  filtered.forEach(row => {
    const key = keyCols.map(c => (row[c] ?? '').toString().trim()).join('\t')
    if (!map.has(key)) {
      const rec = {}
      keyCols.forEach(c => { rec[c] = row[c] ?? '' })
      CHANGE_DATA_DATE_LABELS.forEach(d => { rec[d] = 0 })
      map.set(key, rec)
    }
    const rec = map.get(key)
    CHANGE_DATA_DATE_LABELS.forEach(d => {
      rec[d] = (rec[d] || 0) + parseNum(row[d])
    })
  })
  return Array.from(map.values())
})

// 项目投产汇总-月度：按厂区、线别、项目名称、制程 分组（不含 Item），月度数据 = Plan Input + Plan Output + Real Input 之和
const SUMMARY_MONTHLY_KEY_COLS = ['厂区', '线别', '项目名称', '制程']

// 项目投产汇总-月度：切片器
const MONTHLY_SLICER_FIELDS = [
  { key: '厂区', label: '厂区' },
  { key: '线别', label: '线别' },
  { key: 'Item', label: 'Item' },
  { key: 'PM', label: 'PM' },
  { key: '产品组', label: '产品组' },
]
const monthlySlicerSelections = reactive({
  '厂区': new Set(),
  '线别': new Set(),
  'Item': new Set(),
  'PM': new Set(),
  '产品组': new Set(),
})
const monthlySlicerOptions = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return {}
  const rows = tableData.value || []
  const result = {}
  MONTHLY_SLICER_FIELDS.forEach(({ key }) => {
    const set = new Set()
    rows.forEach(row => {
      const v = (row[key] ?? '').toString().trim()
      if (v) set.add(v)
    })
    result[key] = Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(key, a, b))
  })
  return result
})
function toggleMonthlySlicerItem(field, value) {
  void withDemandPlanMask(() => {
    const set = monthlySlicerSelections[field]
    if (set.has(value)) {
      set.delete(value)
    } else {
      set.add(value)
    }
  })
}
function clearMonthlySlicer(field) {
  void withDemandPlanMask(() => {
    monthlySlicerSelections[field].clear()
  })
}
function clearAllMonthlySlicers() {
  MONTHLY_SLICER_FIELDS.forEach(({ key }) => { monthlySlicerSelections[key].clear() })
}
function isMonthlySlicerActive(field) {
  return monthlySlicerSelections[field].size > 0
}

const summaryMonthlyAggregatedData = computed(() => {
  let filtered = getFilteredData()
  MONTHLY_SLICER_FIELDS.forEach(({ key }) => {
    const sel = monthlySlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has((row[key] ?? '').toString().trim()))
    }
  })
  const keyCols = SUMMARY_MONTHLY_KEY_COLS
  const monthLabels = MONTHLY_DATE_LABELS.value || []
  const map = new Map()
  filtered.forEach(row => {
    const key = keyCols.map(c => (row[c] ?? '').toString().trim()).join('\t')
    if (!map.has(key)) {
      const rec = {}
      keyCols.forEach(c => { rec[c] = row[c] ?? '' })
      monthLabels.forEach(m => { rec[m] = 0 })
      map.set(key, rec)
    }
    const rec = map.get(key)
    CHANGE_DATA_DATE_LABELS.forEach(weeklyLabel => {
      const monthKey = getMonthKeyFromWeeklyLabel(weeklyLabel)
      if (monthLabels.includes(monthKey)) rec[monthKey] = (rec[monthKey] || 0) + parseNum(row[weeklyLabel])
    })
  })
  return Array.from(map.values())
})

// 汇总平铺数据：排序行为与投产明细一致（仅使用当前 Tab 的表头点击排序）
const summaryDisplay = computed(() => {
  const rules = getTabSortRules('summary')
  let data = applyTabColumnFilters([...(summaryAggregatedData.value || [])], summaryHeaderFilterAllowed)
  return applySortToArray(data, rules)
})
const summaryPlantCount = computed(() => {
  const set = new Set((summaryDisplay.value || []).map(row => (row['厂区'] ?? '').toString().trim()).filter(Boolean))
  return set.size
})

// 汇总合并单元格：厂区、线别、制程 同值连续行合并，实现图2层级视觉效果（无展开折叠）
const SUMMARY_MERGE_PROPS = new Set(['厂区', '线别', '制程'])
function getSummaryMergeKey(row, prop) {
  const 厂区 = (row['厂区'] ?? '').toString().trim()
  const 线别 = (row['线别'] ?? '').toString().trim()
  const 制程 = (row['制程'] ?? '').toString().trim()
  if (prop === '厂区') return 厂区
  if (prop === '线别') return `${厂区}\t${线别}`
  if (prop === '制程') return `${厂区}\t${线别}\t${制程}`
  return ''
}
const summarySpanMethod = ({ row, column, rowIndex }) => {
  const prop = column?.property
  if (!prop || !SUMMARY_MERGE_PROPS.has(prop)) return { rowspan: 1, colspan: 1 }
  const data = summaryDisplay.value || []
  const key = getSummaryMergeKey(row, prop)
  if (rowIndex > 0 && getSummaryMergeKey(data[rowIndex - 1], prop) === key) return { rowspan: 0, colspan: 0 }
  let rowspan = 1
  for (let i = rowIndex + 1; i < data.length; i++) {
    if (getSummaryMergeKey(data[i], prop) !== key) break
    rowspan++
  }
  return { rowspan, colspan: 1 }
}

const summaryColumnWidths = ref({})
function getSummaryColumnWidth(col) {
  const w = summaryColumnWidths.value[col.prop]
  if (w) return w
  return col.width || 88
}
function saveSummaryColumnWidth(prop, width) {
  if (prop) summaryColumnWidths.value[prop] = width
}

const summaryMonthlyDisplay = computed(() => {
  const rules = getTabSortRules('summaryMonthly')
  let data = applyTabColumnFilters([...(summaryMonthlyAggregatedData.value || [])], summaryMonthlyHeaderFilterAllowed)
  return applySortToArray(data, rules)
})
const summaryMonthlyPlantCount = computed(() => {
  const set = new Set((summaryMonthlyDisplay.value || []).map(row => (row['厂区'] ?? '').toString().trim()).filter(Boolean))
  return set.size
})
// 项目投产汇总-月度：厂区、线别、项目名称、制程 不合并单元格
const summaryMonthlySpanMethod = () => ({ rowspan: 1, colspan: 1 })

// 项目投产汇总-月度：底部合计行（按厂区、线别汇总即整表合计，月度列求和）
const summaryMonthlySummaryMethod = ({ columns, data }) => {
  const result = []
  const monthLabels = MONTHLY_DATE_LABELS.value || []
  columns.forEach((col, index) => {
    const prop = col.property
    if (index === 0) {
      result.push('合计')
      return
    }
    if (prop === '厂区' || prop === '线别' || prop === '项目名称' || prop === '制程') {
      result.push('')
      return
    }
    if (prop && monthLabels.includes(prop)) {
      const sum = (data || []).reduce((acc, row) => acc + parseNum(row[prop]), 0)
      result.push(Number.isFinite(sum) ? sum.toLocaleString('en-US') : '')
      return
    }
    result.push('')
  })
  return result
}
const summaryMonthlyColumnWidths = ref({})
function getSummaryMonthlyColumnWidth(col) {
  const w = summaryMonthlyColumnWidths.value[col.prop]
  if (w) return w
  return col.width || 88
}
function saveSummaryMonthlyColumnWidth(prop, width) {
  if (prop) summaryMonthlyColumnWidths.value[prop] = width
}

// 总结：数据 = 投产明细 + Beta 合集，按“产品组是否为相干”拆分两段，并在段内按 厂别+线别+制程 分组
const SUMMARY_IRRELEVANT_ROW_TYPES = [...DEMAND_PLAN_ROWTYPE_FILTER_ORDER]
function buildSummaryIrrelevantAggregatedData (weekLabels = []) {
  let filtered = getFilteredData()
  // 切片器：与投产明细一致
  DETAIL_SLICER_FIELDS.forEach(({ key }) => {
    const sel = detailSlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has((row[key] ?? '').toString().trim()))
    }
  })

  const map = new Map()
  const getOrInit = (product_link, keyLabel, 厂别, 线别, 制程) => {
    const key = `${product_link}\t${keyLabel}`
    if (!map.has(key)) {
      const rec = { product_link, keyLabel, 厂别, 线别, 制程, planByWeek: {}, realByWeek: {}, _hasAny: false }
      weekLabels.forEach(w => { rec.planByWeek[w] = 0; rec.realByWeek[w] = 0 })
      map.set(key, rec)
    }
    return map.get(key)
  }

  filtered.forEach(row => {
    const 产品组 = (row['产品组'] ?? '').toString().trim()
    const product_link = (产品组 === '相干') ? '相干' : '非相干'
    const 厂别 = (row['厂区'] ?? '').toString().trim()
    const 线别 = (row['线别'] ?? '').toString().trim()
    const 制程 = (row['制程'] ?? '').toString().trim()
    const keyLabel = `${厂别} ${线别} ${制程}`.trim()
    const rec = getOrInit(product_link, keyLabel, 厂别, 线别, 制程)
    const item = (row['Item'] ?? '').toString().trim()
    if (item === 'Plan Input' || item === 'Real Input') rec._hasAny = true
    weekLabels.forEach(w => {
      const num = parseNum(row[w])
      if (item === 'Plan Input') rec.planByWeek[w] += num
      else if (item === 'Real Input') rec.realByWeek[w] += num
    })
  })

  const all = Array.from(map.values()).filter(r => r._hasAny)
  const FACTORY_ORDER = ['1000Lab', '1000MFG', '5000Lab', '5000MFG']
  const LINE_ORDER = ['Module', '光学']
  const PROCESS_ORDER = ['Module', '光学']
  const rankByList = (v, list) => {
    const s = (v ?? '').toString().trim()
    const idx = list.indexOf(s)
    return idx >= 0 ? idx : Number.MAX_SAFE_INTEGER
  }
  const compareSummaryIrrelevantKey = (a, b) => {
    const f = rankByList(a.厂别, FACTORY_ORDER) - rankByList(b.厂别, FACTORY_ORDER)
    if (f !== 0) return f
    const l = rankByList(a.线别, LINE_ORDER) - rankByList(b.线别, LINE_ORDER)
    if (l !== 0) return l
    const p = rankByList(a.制程, PROCESS_ORDER) - rankByList(b.制程, PROCESS_ORDER)
    if (p !== 0) return p
    return String(a.keyLabel).localeCompare(String(b.keyLabel), 'zh-CN')
  }
  // 展示顺序：非相干在上，相干在下；段内按「厂别 -> 线别 -> 制程」固定顺序
  const nonRelated = all.filter(r => r.product_link === '非相干').sort(compareSummaryIrrelevantKey)
  const related = all.filter(r => r.product_link === '相干').sort(compareSummaryIrrelevantKey)
  return [...nonRelated, ...related]
}
const summaryIrrelevantAggregatedData = computed(() => buildSummaryIrrelevantAggregatedData(SUMMARY_IRRELEVANT_DATE_LABELS.value || []))

/** 与页面「总结」表格同源；导出时直接调用并 JSON 深拷贝，避免序列化丢列 */
function buildSummaryIrrelevantRows (weekLabels = SUMMARY_IRRELEVANT_DATE_LABELS.value || []) {
  const rows = []
  const calcInputAchievementRate = (planRaw, realRaw) => {
    // 先按表格展示口径取整，再计算达成率，避免“显示值”和“达成率分子分母”口径不一致
    const plan = Math.round(Number(planRaw) || 0)
    const real = Math.round(Number(realRaw) || 0)
    return plan > 0 ? Math.round((real / plan) * 100) : 0
  }
  buildSummaryIrrelevantAggregatedData(weekLabels).forEach(agg => {
    const baseRow = {
      product_link: agg.product_link,
      '厂别+线别+制程': agg.keyLabel,
      '厂区': agg.厂别 || '',
      '线别': agg.线别 || '',
      '制程': agg.制程 || ''
    }
    const planRow = { ...baseRow, rowType: 'Plan Input' }
    const realRow = { ...baseRow, rowType: 'Real Input' }
    const achRow = { ...baseRow, rowType: 'input 达成' }
    weekLabels.forEach(w => {
      const planRaw = agg.planByWeek[w] ?? 0
      const realRaw = agg.realByWeek[w] ?? 0
      const planRounded = Math.round(Number(planRaw) || 0)
      const realRounded = Math.round(Number(realRaw) || 0)
      // 同一组同一周 plan/real 均为 0 时，三行都留空，便于聚焦有内容周
      if (planRounded === 0 && realRounded === 0) {
        planRow[w] = ''
        realRow[w] = ''
        achRow[w] = ''
        return
      }
      planRow[w] = planRaw
      realRow[w] = realRaw
      achRow[w] = calcInputAchievementRate(planRaw, realRaw)
    })
    rows.push(planRow, realRow, achRow)
  })
  return rows
}

function formatSummaryIrrelevantAchievementCell (val) {
  if (val === '' || val == null) return ''
  return `${val}%`
}

const summaryIrrelevantDisplay = computed(() => {
  const rows = buildSummaryIrrelevantRows()
  const filtered = applyTabColumnFilters(rows, summaryIrrelevantHeaderFilterAllowed)
  return applySortToArray(filtered, getTabSortRules('summaryIrrelevant'))
})
const summaryIrrelevantTotal = computed(() => (summaryIrrelevantDisplay.value || []).length)

// 总结：产品组列按段合并；厂别+线别+制程 按当前连续分组合并
const summaryIrrelevantSpanMethod = ({ row, column, rowIndex }) => {
  const prop = column?.property
  const data = summaryIrrelevantDisplay.value || []
  if (prop === 'product_link') {
    // 产品组保留大合并（非相干一块、相干一块）
    const cur = row?.product_link
    if (rowIndex > 0 && data[rowIndex - 1]?.product_link === cur) return { rowspan: 0, colspan: 0 }
    let rowspan = 1
    for (let i = rowIndex + 1; i < data.length; i++) {
      if (data[i]?.product_link !== cur) break
      rowspan++
    }
    return { rowspan, colspan: 1 }
  }
  if (prop === '厂别+线别+制程') {
    // 按「产品组 + 厂别+线别+制程」连续行合并（筛选后行数未必为 3 的倍数）
    const groupKey = (r) => `${(r?.product_link ?? '').toString().trim()}\t${(r?.['厂别+线别+制程'] ?? '').toString().trim()}`
    const key = groupKey(row)
    if (rowIndex > 0 && groupKey(data[rowIndex - 1]) === key) return { rowspan: 0, colspan: 0 }
    let rowspan = 1
    for (let i = rowIndex + 1; i < data.length; i++) {
      if (groupKey(data[i]) !== key) break
      rowspan++
    }
    return { rowspan, colspan: 1 }
  }
  return { rowspan: 1, colspan: 1 }
}
const summaryIrrelevantColumnWidths = ref({})
function getSummaryIrrelevantColumnWidth(col) {
  const key = col?.prop || col?.label
  if (!key) return col.width || 120
  const saved = summaryIrrelevantColumnWidths.value[key]
  return saved || col.width || 120
}

function saveSummaryIrrelevantColumnWidth (prop, width) {
  if (!prop) return
  summaryIrrelevantColumnWidths.value[prop] = width
}

const detailDisplay = computed(() => {
  const sorted = detailSortedUnpaginated.value || []
  const start = (detailPageNum.value - 1) * detailPageSize.value
  const end = start + detailPageSize.value
  return sorted.slice(start, end)
})

const detailExcelColumns = computed(() => {
  const dimCols = (DETAIL_TABLE_DIMENSION_COLS || []).map(col => ({ prop: col.prop }))
  const weekCols = (CHANGE_DATA_DATE_LABELS || []).map(date => ({ prop: date }))
  return [...dimCols, { prop: '__row_total' }, ...weekCols]
})

const detailTableWrapper = ref(null)
let detailTooltipTimer = null
const detailFloatingTooltip = reactive({
  visible: false,
  left: 0,
  top: 0,
  text: ''
})
const detailSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const detailRangeAnchor = ref({ rowIndex: 0, colIndex: 0 })
const detailMouseSelecting = ref(false)
const detailDragMoved = ref(false)
const detailLastDragClient = ref({ x: 0, y: 0 })
let detailAutoScrollRafId = null

function clampDetailCoord (rowIndex, colIndex) {
  const maxR = Math.max(0, (detailDisplay.value?.length ?? 1) - 1)
  const maxC = Math.max(0, (detailExcelColumns.value?.length ?? 1) - 1)
  return {
    rowIndex: Math.max(0, Math.min(rowIndex, maxR)),
    colIndex: Math.max(0, Math.min(colIndex, maxC))
  }
}

function setDetailSelectionSingle (rowIndex, colIndex) {
  const c = clampDetailCoord(rowIndex, colIndex)
  detailRangeAnchor.value = { ...c }
  detailSelectedCell.value = { ...c }
}

function getDetailSelectionBounds () {
  const a = detailRangeAnchor.value
  const f = detailSelectedCell.value
  return {
    r1: Math.min(a.rowIndex, f.rowIndex),
    r2: Math.max(a.rowIndex, f.rowIndex),
    c1: Math.min(a.colIndex, f.colIndex),
    c2: Math.max(a.colIndex, f.colIndex)
  }
}

function isDetailCellInSelection (rowIndex, colIndex) {
  const { r1, r2, c1, c2 } = getDetailSelectionBounds()
  return rowIndex >= r1 && rowIndex <= r2 && colIndex >= c1 && colIndex <= c2
}

const detailSelectionStats = computed(() => {
  const rows = detailDisplay.value || []
  const cols = detailExcelColumns.value || []
  if (!rows.length || !cols.length) return { spanRows: 0, spanCols: 0, cellCount: 0, numericCount: 0, sum: 0 }
  const { r1, r2, c1, c2 } = getDetailSelectionBounds()
  const spanRows = r2 - r1 + 1
  const spanCols = c2 - c1 + 1
  let cellCount = 0
  let numericCount = 0
  let sum = 0
  for (let r = r1; r <= r2; r++) {
    for (let c = c1; c <= c2; c++) {
      cellCount++
      const raw = getDetailCellRawValue(rows[r], cols[c]?.prop)
      const n = parseCellAsNumberForSum(raw)
      if (n != null) {
        numericCount++
        sum += n
      }
    }
  }
  return { spanRows, spanCols, cellCount, numericCount, sum }
})

function onDetailCellMouseDown (event, rowIndex, colIndex) {
  if (event.button !== 0) return
  if (event.shiftKey) return
  detailMouseSelecting.value = true
  detailDragMoved.value = false
  detailLastDragClient.value = { x: event.clientX, y: event.clientY }
  setDetailSelectionSingle(rowIndex, colIndex)
  event.preventDefault()
  window.addEventListener('mousemove', onDetailDragMouseMove, true)
  applyDetailDragScrollAndHitTest(event.clientX, event.clientY)
  ensureDetailAutoScrollLoop()
}

function onDetailCellMouseEnter (event, rowIndex, colIndex) {
  if (!detailMouseSelecting.value || event.buttons !== 1) {
    showDetailFloatingTooltip(event?.currentTarget, rowIndex, colIndex, { delayed: true })
    return
  }
  const c = clampDetailCoord(rowIndex, colIndex)
  const prev = detailSelectedCell.value
  if (c.rowIndex === prev.rowIndex && c.colIndex === prev.colIndex) return
  detailDragMoved.value = true
  detailSelectedCell.value = { ...c }
}

const hideDetailFloatingTooltip = () => {
  detailFloatingTooltip.visible = false
}

const showDetailFloatingTooltip = (cellEl, rowIndex, colIndex, { delayed = false } = {}) => {
  if (detailTooltipTimer) {
    clearTimeout(detailTooltipTimer)
    detailTooltipTimer = null
  }
  const row = detailDisplay.value?.[rowIndex]
  const colProp = getDetailColumnKeyByIndex(colIndex)
  const text = getDetailCellNoteTooltip(row, colProp)
  if (!text) {
    hideDetailFloatingTooltip()
    return
  }
  const render = () => {
    const td = cellEl
    if (!td || typeof td.getBoundingClientRect !== 'function') return
    const rect = td.getBoundingClientRect()
    const width = 260
    const height = 108
    let left = rect.right - width
    if (left < 8) left = 8
    if (left + width > window.innerWidth - 8) left = window.innerWidth - width - 8
    let top = rect.top - height - 14
    if (top < 8) top = rect.bottom + 14
    detailFloatingTooltip.left = left
    detailFloatingTooltip.top = top
    detailFloatingTooltip.text = text
    detailFloatingTooltip.visible = true
  }
  if (delayed) {
    detailTooltipTimer = setTimeout(render, 1000)
    return
  }
  render()
}

function onDetailCellMouseLeave () {
  if (detailTooltipTimer) {
    clearTimeout(detailTooltipTimer)
    detailTooltipTimer = null
  }
  hideDetailFloatingTooltip()
}

function onDetailWrapperScroll () {
  onDetailCellMouseLeave()
}

function isNearDetailScrollEdge (clientX, clientY, rect, edgePx) {
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  return leftIn < edgePx || rightIn < edgePx || topIn < edgePx || bottomIn < edgePx
}

function applyDetailDragScrollAndHitTest (clientX, clientY) {
  const wrap = detailTableWrapper.value
  if (!wrap || !detailMouseSelecting.value) return
  const rect = wrap.getBoundingClientRect()
  const EDGE = 48
  const MAX_STEP = 24
  let dx = 0
  let dy = 0
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  if (leftIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - leftIn) / EDGE))
    dx = -Math.max(1, Math.round(t * MAX_STEP))
  } else if (rightIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - rightIn) / EDGE))
    dx = Math.max(1, Math.round(t * MAX_STEP))
  }
  if (topIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - topIn) / EDGE))
    dy = -Math.max(1, Math.round(t * MAX_STEP))
  } else if (bottomIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - bottomIn) / EDGE))
    dy = Math.max(1, Math.round(t * MAX_STEP))
  }
  if (dx !== 0) wrap.scrollLeft += dx
  if (dy !== 0) wrap.scrollTop += dy

  const under = document.elementFromPoint(clientX, clientY)
  const td = under?.closest?.('td[data-detail-row]')
  if (td && wrap.contains(td)) {
    const rowIndex = Number(td.dataset.detailRow)
    const colIndex = Number(td.dataset.detailCol)
    if (!Number.isNaN(rowIndex) && !Number.isNaN(colIndex)) {
      const c = clampDetailCoord(rowIndex, colIndex)
      const prev = detailSelectedCell.value
      if (c.rowIndex !== prev.rowIndex || c.colIndex !== prev.colIndex) {
        detailDragMoved.value = true
        detailSelectedCell.value = { ...c }
      }
    }
  }
}

function ensureDetailAutoScrollLoop () {
  if (detailAutoScrollRafId != null) return
  const wrap = detailTableWrapper.value
  if (!wrap || !detailMouseSelecting.value) return
  const EDGE = 48
  const { x, y } = detailLastDragClient.value
  const rect = wrap.getBoundingClientRect()
  if (!isNearDetailScrollEdge(x, y, rect, EDGE)) return

  const tick = () => {
    detailAutoScrollRafId = null
    if (!detailMouseSelecting.value) return
    const wrap2 = detailTableWrapper.value
    if (!wrap2) return
    const { x: lx, y: ly } = detailLastDragClient.value
    applyDetailDragScrollAndHitTest(lx, ly)
    const r = wrap2.getBoundingClientRect()
    if (detailMouseSelecting.value && isNearDetailScrollEdge(lx, ly, r, EDGE)) {
      detailAutoScrollRafId = requestAnimationFrame(tick)
    }
  }
  detailAutoScrollRafId = requestAnimationFrame(tick)
}

function onDetailDragMouseMove (event) {
  if (!detailMouseSelecting.value || event.buttons !== 1) return
  detailLastDragClient.value = { x: event.clientX, y: event.clientY }
  applyDetailDragScrollAndHitTest(event.clientX, event.clientY)
  ensureDetailAutoScrollLoop()
}

async function onDetailCellClick (event, rowIndex, colIndex) {
  if (detailDragMoved.value) {
    detailDragMoved.value = false
    event.preventDefault()
    event.stopPropagation()
    return
  }
  if (event.shiftKey) {
    const c = clampDetailCoord(rowIndex, colIndex)
    detailSelectedCell.value = { ...c }
    nextTick(() => detailTableWrapper.value?.focus())
    return
  }
  setDetailSelectionSingle(rowIndex, colIndex)
  const cellEl = event?.currentTarget
  showDetailFloatingTooltip(cellEl, rowIndex, colIndex, { delayed: false })
  nextTick(() => detailTableWrapper.value?.focus())
}

function onDetailCellDblClick (event, rowIndex, colIndex) {
  setDetailSelectionSingle(rowIndex, colIndex)
  openDetailCellNoteDialog()
}

function getDetailCellRawValue (row, colProp) {
  if (!row) return ''
  if (colProp === '__row_total') return getRowTotalByLabels(row, CHANGE_DATA_DATE_LABELS)
  return row[colProp]
}

async function copyDetailSelectionToClipboard () {
  const rows = detailDisplay.value || []
  const cols = detailExcelColumns.value || []
  if (!rows.length || !cols.length) return
  const { r1, r2, c1, c2 } = getDetailSelectionBounds()
  const lines = []
  for (let r = r1; r <= r2; r++) {
    const line = []
    for (let c = c1; c <= c2; c++) {
      const prop = cols[c]?.prop
      const raw = getDetailCellRawValue(rows[r], prop)
      line.push(raw == null ? '' : String(raw))
    }
    lines.push(line.join('\t'))
  }
  const text = lines.join('\n')
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制选区（投产明细）')
  } catch (_) {
    ElMessage.error('复制失败，请检查浏览器权限')
  }
}

function handleDetailTableKeyDown (event) {
  if ((event.ctrlKey || event.metaKey) && (event.key === 'c' || event.key === 'C')) {
    event.preventDefault()
    copyDetailSelectionToClipboard()
    return
  }
  const { rowIndex, colIndex } = detailSelectedCell.value
  if (event.key === 'ArrowUp' || event.key === 'ArrowDown' || event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
    event.preventDefault()
    let nr = rowIndex
    let nc = colIndex
    if (event.key === 'ArrowUp') nr--
    if (event.key === 'ArrowDown') nr++
    if (event.key === 'ArrowLeft') nc--
    if (event.key === 'ArrowRight') nc++
    const c = clampDetailCoord(nr, nc)
    if (event.shiftKey) detailSelectedCell.value = { ...c }
    else setDetailSelectionSingle(c.rowIndex, c.colIndex)
  }
}

const betaRampExcelColumns = computed(() => {
  const dimCols = (DETAIL_TABLE_DIMENSION_COLS || []).map(col => ({ prop: col.prop }))
  const weekCols = (CHANGE_DATA_DATE_LABELS || []).map(date => ({ prop: date }))
  return [...dimCols, { prop: '__row_total' }, ...weekCols]
})
const betaRampTableWrapper = ref(null)
let betaRampTooltipTimer = null
const betaRampFloatingTooltip = reactive({ visible: false, left: 0, top: 0, text: '' })
const betaRampSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const betaRampRangeAnchor = ref({ rowIndex: 0, colIndex: 0 })
const betaRampMouseSelecting = ref(false)
const betaRampDragMoved = ref(false)
const betaRampLastDragClient = ref({ x: 0, y: 0 })
let betaRampAutoScrollRafId = null
function clampBetaRampCoord (rowIndex, colIndex) {
  const maxR = Math.max(0, (betaRampDisplay.value?.length ?? 1) - 1)
  const maxC = Math.max(0, (betaRampExcelColumns.value?.length ?? 1) - 1)
  return { rowIndex: Math.max(0, Math.min(rowIndex, maxR)), colIndex: Math.max(0, Math.min(colIndex, maxC)) }
}
function setBetaRampSelectionSingle (rowIndex, colIndex) {
  const c = clampBetaRampCoord(rowIndex, colIndex)
  betaRampRangeAnchor.value = { ...c }
  betaRampSelectedCell.value = { ...c }
}
function getBetaRampSelectionBounds () {
  const a = betaRampRangeAnchor.value
  const f = betaRampSelectedCell.value
  return { r1: Math.min(a.rowIndex, f.rowIndex), r2: Math.max(a.rowIndex, f.rowIndex), c1: Math.min(a.colIndex, f.colIndex), c2: Math.max(a.colIndex, f.colIndex) }
}
function isBetaRampCellInSelection (rowIndex, colIndex) {
  const { r1, r2, c1, c2 } = getBetaRampSelectionBounds()
  return rowIndex >= r1 && rowIndex <= r2 && colIndex >= c1 && colIndex <= c2
}
const betaRampSelectionStats = computed(() => {
  const rows = betaRampDisplay.value || []
  const cols = betaRampExcelColumns.value || []
  if (!rows.length || !cols.length) return { spanRows: 0, spanCols: 0, cellCount: 0, numericCount: 0, sum: 0 }
  const { r1, r2, c1, c2 } = getBetaRampSelectionBounds()
  const spanRows = r2 - r1 + 1
  const spanCols = c2 - c1 + 1
  let cellCount = 0
  let numericCount = 0
  let sum = 0
  for (let r = r1; r <= r2; r++) for (let c = c1; c <= c2; c++) {
    cellCount++
    const raw = getDetailCellRawValue(rows[r], cols[c]?.prop)
    const n = parseCellAsNumberForSum(raw)
    if (n != null) { numericCount++; sum += n }
  }
  return { spanRows, spanCols, cellCount, numericCount, sum }
})
const hideBetaRampFloatingTooltip = () => { betaRampFloatingTooltip.visible = false }
const showBetaRampFloatingTooltip = (cellEl, rowIndex, colIndex, { delayed = false } = {}) => {
  if (betaRampTooltipTimer) { clearTimeout(betaRampTooltipTimer); betaRampTooltipTimer = null }
  const row = betaRampDisplay.value?.[rowIndex]
  const colProp = betaRampExcelColumns.value?.[colIndex]?.prop
  const text = getDetailCellNoteTooltip(row, colProp)
  if (!text) return hideBetaRampFloatingTooltip()
  const render = () => {
    const rect = cellEl?.getBoundingClientRect?.()
    if (!rect) return
    const width = 260
    const height = 108
    let left = rect.right - width
    if (left < 8) left = 8
    if (left + width > window.innerWidth - 8) left = window.innerWidth - width - 8
    let top = rect.top - height - 14
    if (top < 8) top = rect.bottom + 14
    betaRampFloatingTooltip.left = left
    betaRampFloatingTooltip.top = top
    betaRampFloatingTooltip.text = text
    betaRampFloatingTooltip.visible = true
  }
  if (delayed) betaRampTooltipTimer = setTimeout(render, 1000)
  else render()
}
function onBetaRampCellMouseDown (event, rowIndex, colIndex) {
  if (event.button !== 0 || event.shiftKey) return
  betaRampMouseSelecting.value = true
  betaRampDragMoved.value = false
  betaRampLastDragClient.value = { x: event.clientX, y: event.clientY }
  setBetaRampSelectionSingle(rowIndex, colIndex)
  event.preventDefault()
  window.addEventListener('mousemove', onBetaRampDragMouseMove, true)
  applyBetaRampDragScrollAndHitTest(event.clientX, event.clientY)
  ensureBetaRampAutoScrollLoop()
}
function onBetaRampCellMouseEnter (event, rowIndex, colIndex) {
  if (!betaRampMouseSelecting.value || event.buttons !== 1) return showBetaRampFloatingTooltip(event?.currentTarget, rowIndex, colIndex, { delayed: true })
  const c = clampBetaRampCoord(rowIndex, colIndex)
  const prev = betaRampSelectedCell.value
  if (c.rowIndex === prev.rowIndex && c.colIndex === prev.colIndex) return
  betaRampDragMoved.value = true
  betaRampSelectedCell.value = { ...c }
}
function onBetaRampCellMouseLeave () {
  if (betaRampTooltipTimer) { clearTimeout(betaRampTooltipTimer); betaRampTooltipTimer = null }
  hideBetaRampFloatingTooltip()
}
function onBetaRampWrapperScroll () { onBetaRampCellMouseLeave() }
function applyBetaRampDragScrollAndHitTest (clientX, clientY) {
  const wrap = betaRampTableWrapper.value
  if (!wrap || !betaRampMouseSelecting.value) return
  const rect = wrap.getBoundingClientRect()
  const EDGE = 48
  const MAX_STEP = 24
  let dx = 0; let dy = 0
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  if (leftIn < EDGE) dx = -Math.max(1, Math.round(Math.min(1, Math.max(0, (EDGE - leftIn) / EDGE)) * MAX_STEP))
  else if (rightIn < EDGE) dx = Math.max(1, Math.round(Math.min(1, Math.max(0, (EDGE - rightIn) / EDGE)) * MAX_STEP))
  if (topIn < EDGE) dy = -Math.max(1, Math.round(Math.min(1, Math.max(0, (EDGE - topIn) / EDGE)) * MAX_STEP))
  else if (bottomIn < EDGE) dy = Math.max(1, Math.round(Math.min(1, Math.max(0, (EDGE - bottomIn) / EDGE)) * MAX_STEP))
  if (dx !== 0) wrap.scrollLeft += dx
  if (dy !== 0) wrap.scrollTop += dy
  const td = document.elementFromPoint(clientX, clientY)?.closest?.('td[data-beta-row]')
  if (!td || !wrap.contains(td)) return
  const rowIndex = Number(td.dataset.betaRow)
  const colIndex = Number(td.dataset.betaCol)
  if (Number.isNaN(rowIndex) || Number.isNaN(colIndex)) return
  const c = clampBetaRampCoord(rowIndex, colIndex)
  const prev = betaRampSelectedCell.value
  if (c.rowIndex !== prev.rowIndex || c.colIndex !== prev.colIndex) { betaRampDragMoved.value = true; betaRampSelectedCell.value = { ...c } }
}
function ensureBetaRampAutoScrollLoop () {
  if (betaRampAutoScrollRafId != null) return
  const wrap = betaRampTableWrapper.value
  if (!wrap || !betaRampMouseSelecting.value) return
  const EDGE = 48
  const tick = () => {
    betaRampAutoScrollRafId = null
    if (!betaRampMouseSelecting.value) return
    const wrap2 = betaRampTableWrapper.value
    if (!wrap2) return
    const { x, y } = betaRampLastDragClient.value
    applyBetaRampDragScrollAndHitTest(x, y)
    const r = wrap2.getBoundingClientRect()
    if (isNearDetailScrollEdge(x, y, r, EDGE)) betaRampAutoScrollRafId = requestAnimationFrame(tick)
  }
  const r = wrap.getBoundingClientRect()
  const { x, y } = betaRampLastDragClient.value
  if (!isNearDetailScrollEdge(x, y, r, EDGE)) return
  betaRampAutoScrollRafId = requestAnimationFrame(tick)
}
function onBetaRampDragMouseMove (event) {
  if (!betaRampMouseSelecting.value || event.buttons !== 1) return
  betaRampLastDragClient.value = { x: event.clientX, y: event.clientY }
  applyBetaRampDragScrollAndHitTest(event.clientX, event.clientY)
  ensureBetaRampAutoScrollLoop()
}
function onBetaRampCellClick (event, rowIndex, colIndex) {
  if (betaRampDragMoved.value) { betaRampDragMoved.value = false; event.preventDefault(); event.stopPropagation(); return }
  if (event.shiftKey) {
    betaRampSelectedCell.value = { ...clampBetaRampCoord(rowIndex, colIndex) }
    return nextTick(() => betaRampTableWrapper.value?.focus())
  }
  setBetaRampSelectionSingle(rowIndex, colIndex)
  showBetaRampFloatingTooltip(event?.currentTarget, rowIndex, colIndex, { delayed: false })
  nextTick(() => betaRampTableWrapper.value?.focus())
}
async function copyBetaRampSelectionToClipboard () {
  const rows = betaRampDisplay.value || []
  const cols = betaRampExcelColumns.value || []
  if (!rows.length || !cols.length) return
  const { r1, r2, c1, c2 } = getBetaRampSelectionBounds()
  const text = Array.from({ length: r2 - r1 + 1 }).map((_, rOffset) => {
    const r = r1 + rOffset
    return Array.from({ length: c2 - c1 + 1 }).map((__, cOffset) => {
      const c = c1 + cOffset
      const raw = getDetailCellRawValue(rows[r], cols[c]?.prop)
      return raw == null ? '' : String(raw)
    }).join('\t')
  }).join('\n')
  try { await navigator.clipboard.writeText(text); ElMessage.success('已复制选区（Beta~Ramp）') } catch (_) { ElMessage.error('复制失败，请检查浏览器权限') }
}
function handleBetaRampTableKeyDown (event) {
  if ((event.ctrlKey || event.metaKey) && (event.key === 'c' || event.key === 'C')) {
    event.preventDefault()
    copyBetaRampSelectionToClipboard()
    return
  }
  const { rowIndex, colIndex } = betaRampSelectedCell.value
  if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'].includes(event.key)) return
  event.preventDefault()
  let nr = rowIndex; let nc = colIndex
  if (event.key === 'ArrowUp') nr--
  if (event.key === 'ArrowDown') nr++
  if (event.key === 'ArrowLeft') nc--
  if (event.key === 'ArrowRight') nc++
  const c = clampBetaRampCoord(nr, nc)
  if (event.shiftKey) betaRampSelectedCell.value = { ...c }
  else setBetaRampSelectionSingle(c.rowIndex, c.colIndex)
}

const handleDetailSelectionChange = (rows) => {
  selectedRows.value = rows || []
}

const handleDetailPageChange = (page) => {
  detailPageNum.value = page
  setDetailSelectionSingle(0, 0)
}
const handleDetailPageSizeChange = (size) => {
  detailPageSize.value = size
  detailPageNum.value = 1
  setDetailSelectionSingle(0, 0)
}

const detailCellNoteDialogVisible = ref(false)
const detailCellNoteLoading = ref(false)
const detailCellNoteSubmitting = ref(false)
const detailCellNotes = ref([])
const detailCellNoteDraft = ref('')
const detailCellNotePreviewMap = ref({})
const detailCellNoteMarkerSet = ref(new Set())
const summaryWeeklyNoteDialogVisible = ref(false)
const summaryWeeklyNoteDialogRows = ref([])
const summaryWeeklyNoteDialogColumn = ref('')
const summaryWeeklyNoteDialogGroupLabel = ref('')
const detailCellNoteContext = reactive({
  year: '',
  PC: '',
  '产品组': '',
  PM: '',
  '项目名称': '',
  '项目代码': '',
  '厂区': '',
  '线别': '',
  '制程': '',
  '制程周期': '',
  Item: '',
  columnKey: '',
  projectName: '',
  projectCode: ''
})

const makeDetailCellNoteKey = (payload) => [
  payload?.year || '',
  payload?.PC || '',
  payload?.['产品组'] || '',
  payload?.PM || '',
  payload?.['项目名称'] || '',
  payload?.['项目代码'] || '',
  payload?.['厂区'] || '',
  payload?.['线别'] || '',
  payload?.['制程'] || '',
  payload?.['制程周期'] || '',
  payload?.Item || '',
  payload?.columnKey || ''
].join('\t')

const getSummaryProductLink = (row) => ((row?.['产品组'] ?? '').toString().trim() === '相干' ? '相干' : '非相干')

const makeSummaryWeeklyDiffCellKey = (row, weekLabel) => [
  getSummaryProductLink(row),
  row?.['厂区'] || '',
  row?.['线别'] || '',
  row?.['制程'] || '',
  weekLabel || ''
].join('\t')

const makeSummaryWeeklyDiffCellKeyByParts = (productLink, plant, line, process, weekLabel) => [
  productLink || '',
  plant || '',
  line || '',
  process || '',
  weekLabel || ''
].join('\t')

const pickLatestNoteForWeek = (row, weekLabel) => {
  const noteMap = row?._note_map && typeof row._note_map === 'object' ? row._note_map : {}
  const notes = Array.isArray(noteMap?.[weekLabel]) ? noteMap[weekLabel] : []
  if (notes.length <= 0) return { content: '', ts: 0 }
  const latest = notes[0] || {}
  const content = String(latest.noteContent || '').trim()
  const ts = new Date(latest.createdAt || 0).getTime() || 0
  return { content, ts }
}

const summaryWeeklyDiffRowsMap = computed(() => {
  const cellMap = new Map()
  const sourceRows = getFilteredData() || []
  sourceRows.forEach((srcRow) => {
    const item = String(srcRow?.Item || '').trim()
    if (item !== 'Plan Input' && item !== 'Real Input') return
    ;(CHANGE_DATA_DATE_LABELS || []).forEach((weekLabel) => {
      const cellKey = makeSummaryWeeklyDiffCellKey(srcRow, weekLabel)
      if (!cellMap.has(cellKey)) cellMap.set(cellKey, new Map())
      const projectKey = [
        srcRow?.['项目名称'] || '',
        srcRow?.['项目代码'] || '',
        srcRow?.PC || '',
        srcRow?.PM || '',
        srcRow?.['产品组'] || '',
        srcRow?.['厂区'] || '',
        srcRow?.['线别'] || '',
        srcRow?.['制程'] || '',
        srcRow?.['制程周期'] || ''
      ].join('\t')
      const projectMap = cellMap.get(cellKey)
      if (!projectMap.has(projectKey)) {
        projectMap.set(projectKey, {
          __uniqueKey: projectKey,
          PC: srcRow?.PC || '',
          projectName: srcRow?.['项目名称'] || '',
          planInput: 0,
          realInput: 0,
          diffValue: 0,
          notePlanInput: '',
          noteRealInput: '',
          __notePlanInputTs: 0,
          __noteRealInputTs: 0
        })
      }
      const rec = projectMap.get(projectKey)
      const val = parseNum(srcRow?.[weekLabel])
      if (item === 'Plan Input') rec.planInput += val
      else rec.realInput += val
      const latestNote = pickLatestNoteForWeek(srcRow, weekLabel)
      if (latestNote.content && item === 'Plan Input' && latestNote.ts >= rec.__notePlanInputTs) {
        rec.notePlanInput = latestNote.content
        rec.__notePlanInputTs = latestNote.ts
      }
      if (latestNote.content && item === 'Real Input' && latestNote.ts >= rec.__noteRealInputTs) {
        rec.noteRealInput = latestNote.content
        rec.__noteRealInputTs = latestNote.ts
      }
    })
  })
  const result = new Map()
  cellMap.forEach((projectMap, cellKey) => {
    const rows = Array.from(projectMap.values())
      .map((rec) => {
        const diff = rec.planInput - rec.realInput
        return {
          PC: rec.PC,
          projectName: rec.projectName,
          planInput: rec.planInput,
          realInput: rec.realInput,
          diffValue: diff,
          noteContent: [
            rec.notePlanInput ? `Plan Input：${rec.notePlanInput}` : '',
            rec.noteRealInput ? `Real Input：${rec.noteRealInput}` : ''
          ].filter(Boolean).join('\n')
        }
      })
      .filter(rec => Math.abs(rec.diffValue) > 0)
      .sort((a, b) => String(a.projectName || '').localeCompare(String(b.projectName || ''), 'zh-CN'))
    if (rows.length > 0) result.set(cellKey, rows)
  })
  return result
})

const makeSummaryIrrelevantWeeklyDiffCellKey = (row, weekLabel) => [
  (row?.product_link ?? '').toString().trim(),
  row?.['厂区'] || '',
  row?.['线别'] || '',
  row?.['制程'] || '',
  weekLabel || ''
].join('\t')

const hasSummaryWeeklyDiffNote = (rows = []) => {
  return (rows || []).some(item => String(item?.noteContent || '').trim().length > 0)
}

const hasSummaryIrrelevantWeeklyCellNote = (row, weekLabel) => {
  const list = summaryWeeklyDiffRowsMap.value.get(makeSummaryIrrelevantWeeklyDiffCellKey(row, weekLabel)) || []
  return hasSummaryWeeklyDiffNote(list)
}

const openSummaryIrrelevantWeeklyNoteDialog = (row, weekLabel) => {
  const list = summaryWeeklyDiffRowsMap.value.get(makeSummaryIrrelevantWeeklyDiffCellKey(row, weekLabel)) || []
  if (list.length <= 0) {
    ElMessage.warning('无差异内容')
    return
  }
  summaryWeeklyNoteDialogRows.value = [...list]
  summaryWeeklyNoteDialogColumn.value = weekLabel
  summaryWeeklyNoteDialogGroupLabel.value = `${row?.['厂区'] || '-'} / ${row?.['线别'] || '-'} / ${row?.['制程'] || '-'}`
  summaryWeeklyNoteDialogVisible.value = true
}

const hasSummaryWeeklyCellNote = (row, weekLabel) => {
  if (!row || !weekLabel) return false
  const plant = row?.['厂区'] || ''
  const line = row?.['线别'] || ''
  const process = row?.['制程'] || ''
  const keyRelated = makeSummaryWeeklyDiffCellKeyByParts('相干', plant, line, process, weekLabel)
  const keyNonRelated = makeSummaryWeeklyDiffCellKeyByParts('非相干', plant, line, process, weekLabel)
  const list = [
    ...(summaryWeeklyDiffRowsMap.value.get(keyRelated) || []),
    ...(summaryWeeklyDiffRowsMap.value.get(keyNonRelated) || [])
  ]
  return hasSummaryWeeklyDiffNote(list)
}

const openSummaryWeeklyNoteDialog = (row, weekLabel) => {
  const plant = row?.['厂区'] || ''
  const line = row?.['线别'] || ''
  const process = row?.['制程'] || ''
  const keyRelated = makeSummaryWeeklyDiffCellKeyByParts('相干', plant, line, process, weekLabel)
  const keyNonRelated = makeSummaryWeeklyDiffCellKeyByParts('非相干', plant, line, process, weekLabel)
  const list = [
    ...(summaryWeeklyDiffRowsMap.value.get(keyRelated) || []),
    ...(summaryWeeklyDiffRowsMap.value.get(keyNonRelated) || [])
  ]
  if (list.length <= 0) {
    ElMessage.warning('无差异内容')
    return
  }
  summaryWeeklyNoteDialogRows.value = [...list]
  summaryWeeklyNoteDialogColumn.value = weekLabel
  summaryWeeklyNoteDialogGroupLabel.value = `${row?.['厂区'] || '-'} / ${row?.['线别'] || '-'} / ${row?.['制程'] || '-'}`
  summaryWeeklyNoteDialogVisible.value = true
}

const hasDetailCellNote = (row, prop) => {
  const key = makeDetailCellNoteKey({
    year: row?.year || getPrimaryYear() || '',
    PC: row?.PC || '',
    '产品组': row?.['产品组'] || '',
    PM: row?.PM || '',
    '项目名称': row?.['项目名称'] || '',
    '项目代码': row?.['项目代码'] || '',
    '厂区': row?.['厂区'] || '',
    '线别': row?.['线别'] || '',
    '制程': row?.['制程'] || '',
    '制程周期': row?.['制程周期'] || '',
    Item: row?.Item || '',
    columnKey: prop || ''
  })
  return detailCellNoteMarkerSet.value.has(key)
}

const rebuildDetailNoteMarkerSetFromRows = () => {
  const set = new Set()
  const previewMap = {}
  ;(tableData.value || []).forEach((row) => {
    const noteColumns = Array.isArray(row?._note_columns) ? row._note_columns : []
    const noteMap = row?._note_map && typeof row._note_map === 'object' ? row._note_map : {}
    noteColumns.forEach((columnKey) => {
      const cellKey = makeDetailCellNoteKey({
        year: row?.year || '',
        PC: row?.PC || '',
        '产品组': row?.['产品组'] || '',
        PM: row?.PM || '',
        '项目名称': row?.['项目名称'] || '',
        '项目代码': row?.['项目代码'] || '',
        '厂区': row?.['厂区'] || '',
        '线别': row?.['线别'] || '',
        '制程': row?.['制程'] || '',
        '制程周期': row?.['制程周期'] || '',
        Item: row?.Item || '',
        columnKey
      })
      set.add(cellKey)
      const notes = Array.isArray(noteMap?.[columnKey]) ? noteMap[columnKey] : []
      if (notes.length > 0) previewMap[cellKey] = buildDetailCellNotePreviewText(notes)
    })
  })
  detailCellNoteMarkerSet.value = set
  detailCellNotePreviewMap.value = previewMap
}

const buildDetailCellNotePreviewText = (notes = []) => {
  if (!Array.isArray(notes) || notes.length === 0) return ''
  const latest = notes[0] || {}
  const content = String(latest.noteContent || '').trim() || '（无内容）'
  return `${content}\n\n\n（双击打开历史备注）`
}

const getDetailCellNoteTooltip = (row, prop) => {
  const key = makeDetailCellNoteKey({
    year: row?.year || getPrimaryYear() || '',
    PC: row?.PC || '',
    '产品组': row?.['产品组'] || '',
    PM: row?.PM || '',
    '项目名称': row?.['项目名称'] || '',
    '项目代码': row?.['项目代码'] || '',
    '厂区': row?.['厂区'] || '',
    '线别': row?.['线别'] || '',
    '制程': row?.['制程'] || '',
    '制程周期': row?.['制程周期'] || '',
    Item: row?.Item || '',
    columnKey: prop || ''
  })
  const preview = detailCellNotePreviewMap.value[key] || ''
  if (preview) return preview
  if (detailCellNoteMarkerSet.value.has(key)) return '（双击打开历史备注）'
  return ''
}

const getDetailColumnKeyByIndex = (colIndex) => {
  const dimLen = DETAIL_TABLE_DIMENSION_COLS.length
  if (colIndex < dimLen) return DETAIL_TABLE_DIMENSION_COLS[colIndex]?.prop || ''
  if (colIndex === dimLen) return '__row_total'
  const weekIndex = colIndex - dimLen - 1
  return CHANGE_DATA_DATE_LABELS[weekIndex] || ''
}

const buildDetailCellNoteContext = () => {
  const isBetaRampTab = activeTab.value === 'betaRamp'
  const selectedCell = isBetaRampTab ? betaRampSelectedCell.value : detailSelectedCell.value
  const r = selectedCell?.rowIndex ?? 0
  const c = selectedCell?.colIndex ?? 0
  const row = isBetaRampTab ? betaRampDisplay.value?.[r] : detailDisplay.value?.[r]
  const columnKey = getDetailColumnKeyByIndex(c)
  return buildDetailCellNoteContextByRow(row, columnKey)
}

const buildDetailCellNoteContextByRow = (row, columnKey) => {
  if (!row || !columnKey) return null
  return {
    year: row?.year || getPrimaryYear() || '',
    PC: row?.PC || '',
    '产品组': row?.['产品组'] || '',
    PM: row?.PM || '',
    '项目名称': row?.['项目名称'] || '',
    '项目代码': row?.['项目代码'] || '',
    '厂区': row?.['厂区'] || '',
    '线别': row?.['线别'] || '',
    '制程': row?.['制程'] || '',
    '制程周期': row?.['制程周期'] || '',
    Item: row?.Item || '',
    columnKey,
    projectName: row?.['项目名称'] || '',
    projectCode: row?.['项目代码'] || ''
  }
}

const getDetailCellNotesFromMainRows = (params) => {
  if (!params) return []
  const rows = tableData.value || []
  const row = rows.find(r =>
    String(r?.year || '') === String(params.year || '') &&
    String(r?.PC || '') === String(params.PC || '') &&
    String(r?.['产品组'] || '') === String(params['产品组'] || '') &&
    String(r?.PM || '') === String(params.PM || '') &&
    String(r?.['项目名称'] || '') === String(params['项目名称'] || '') &&
    String(r?.['项目代码'] || '') === String(params['项目代码'] || '') &&
    String(r?.['厂区'] || '') === String(params['厂区'] || '') &&
    String(r?.['线别'] || '') === String(params['线别'] || '') &&
    String(r?.['制程'] || '') === String(params['制程'] || '') &&
    String(r?.['制程周期'] || '') === String(params['制程周期'] || '') &&
    String(r?.Item || '') === String(params.Item || '')
  )
  const noteMap = row?._note_map && typeof row._note_map === 'object' ? row._note_map : {}
  return Array.isArray(noteMap?.[params.columnKey]) ? noteMap[params.columnKey] : []
}

const writeDetailCellNotesToMainRows = (params, notes) => {
  if (!params) return
  const rows = tableData.value || []
  const row = rows.find(r =>
    String(r?.year || '') === String(params.year || '') &&
    String(r?.PC || '') === String(params.PC || '') &&
    String(r?.['产品组'] || '') === String(params['产品组'] || '') &&
    String(r?.PM || '') === String(params.PM || '') &&
    String(r?.['项目名称'] || '') === String(params['项目名称'] || '') &&
    String(r?.['项目代码'] || '') === String(params['项目代码'] || '') &&
    String(r?.['厂区'] || '') === String(params['厂区'] || '') &&
    String(r?.['线别'] || '') === String(params['线别'] || '') &&
    String(r?.['制程'] || '') === String(params['制程'] || '') &&
    String(r?.['制程周期'] || '') === String(params['制程周期'] || '') &&
    String(r?.Item || '') === String(params.Item || '')
  )
  if (!row) return
  if (!row._note_map || typeof row._note_map !== 'object') row._note_map = {}
  row._note_map[params.columnKey] = Array.isArray(notes) ? notes : []
  const colSet = new Set(Array.isArray(row._note_columns) ? row._note_columns : [])
  if ((notes || []).length > 0) colSet.add(params.columnKey)
  else colSet.delete(params.columnKey)
  row._note_columns = Array.from(colSet)
}

const loadDetailCellNoteMarkers = async () => {
  rebuildDetailNoteMarkerSetFromRows()
}

const loadDetailCellNotesByParams = async (params) => {
  if (!params) {
    ElMessage.warning('请先选中一个单元格')
    return
  }
  Object.assign(detailCellNoteContext, params)
  detailCellNoteLoading.value = true
  try {
    const cellKey = makeDetailCellNoteKey(params)
    detailCellNotes.value = getDetailCellNotesFromMainRows(params)
    detailCellNotePreviewMap.value[cellKey] = buildDetailCellNotePreviewText(detailCellNotes.value)
    if ((detailCellNotes.value || []).length > 0) detailCellNoteMarkerSet.value.add(cellKey)
    else detailCellNoteMarkerSet.value.delete(cellKey)
  } finally {
    detailCellNoteLoading.value = false
  }
}

const loadDetailCellNotes = async () => {
  const params = buildDetailCellNoteContext()
  await loadDetailCellNotesByParams(params)
}

const openDetailCellNoteDialogByParams = async (params) => {
  detailCellNoteDraft.value = ''
  detailCellNoteDialogVisible.value = true
  await loadDetailCellNotesByParams(params)
}

const openDetailCellNoteDialog = async () => {
  await openDetailCellNoteDialogByParams(buildDetailCellNoteContext())
}

const buildChangeDataCellNoteContext = () => {
  const rowIndex = changeDataSelectedCell.value?.rowIndex ?? -1
  const colIndex = changeDataSelectedCell.value?.colIndex ?? -1
  if (rowIndex < 0 || colIndex < 0) return null
  const row = changeDataTableData.value?.[rowIndex]
  const columnKey = changeDataVisibleColumns.value?.[colIndex]?.prop || ''
  return buildDetailCellNoteContextByRow(row, columnKey)
}

const openChangeDataCellNoteDialog = async () => {
  await openDetailCellNoteDialogByParams(buildChangeDataCellNoteContext())
}

function onDetailElTableCellClick (row, column) {
  const rows = detailDisplay.value || []
  const rowIndex = rows.indexOf(row)
  if (rowIndex < 0) return
  const prop = column?.property
  const dimLen = DETAIL_TABLE_DIMENSION_COLS.length
  let colIndex = DETAIL_TABLE_DIMENSION_COLS.findIndex(c => c.prop === prop)
  if (colIndex < 0 && prop === '__row_total') colIndex = dimLen
  if (colIndex < 0) {
    const wi = (CHANGE_DATA_DATE_LABELS || []).indexOf(prop)
    if (wi >= 0) colIndex = dimLen + 1 + wi
  }
  if (colIndex >= 0) setDetailSelectionSingle(rowIndex, colIndex)
}

async function onDetailElTableCellDblClick (row, column) {
  const prop = column?.property
  if (!row || !prop) return
  await openDetailCellNoteDialogByParams(buildDetailCellNoteContextByRow(row, prop))
}

const onBetaRampCellDblClick = async (row, column) => {
  const columnKey = column?.property
  if (!columnKey) return
  await openDetailCellNoteDialogByParams(buildDetailCellNoteContextByRow(row, columnKey))
}

const addDetailCellNote = async () => {
  const content = (detailCellNoteDraft.value || '').trim()
  if (!content) {
    ElMessage.warning('备注内容不能为空')
    return
  }
  detailCellNoteSubmitting.value = true
  try {
    const addRes = await addDemandPlanCellNote({
      ...detailCellNoteContext,
      noteContent: content
    })
    const createdAt = addRes?.data?.createdAt || addRes?.createdAt || new Date().toISOString()
    const id = addRes?.data?.id || addRes?.id
    const next = [{ id, noteContent: content, createdAt }, ...(detailCellNotes.value || [])]
    detailCellNotes.value = next
    writeDetailCellNotesToMainRows(detailCellNoteContext, next)
    rebuildDetailNoteMarkerSetFromRows()
    detailCellNoteDraft.value = ''
    detailCellNoteDialogVisible.value = false
    ElMessage.success('备注已新增')
  } catch (e) {
    ElMessage.error('新增备注失败: ' + (e.message || '未知错误'))
  } finally {
    detailCellNoteSubmitting.value = false
  }
}

const deleteDetailCellNote = async (id) => {
  try {
    await ElMessageBox.confirm('确认删除这条备注吗？', '提示', { type: 'warning' })
    await deleteDemandPlanCellNote(id)
    const next = (detailCellNotes.value || []).filter(note => Number(note?.id) !== Number(id))
    detailCellNotes.value = next
    writeDetailCellNotesToMainRows(detailCellNoteContext, next)
    rebuildDetailNoteMarkerSetFromRows()
    ElMessage.success('备注已删除')
  } catch (_) {}
}

// Beta~Ramp 切片器
const BETA_RAMP_SLICER_FIELDS = [
  { key: 'PC', label: 'PC' },
  { key: '产品组', label: '产品组' },
  { key: 'PM', label: 'PM' },
  { key: '厂区', label: '厂区' },
  { key: '线别', label: '线别' },
  { key: '制程', label: '制程' },
  { key: 'Item', label: 'Item' },
]
const betaRampSlicerSelections = reactive({
  'PC': new Set(), '产品组': new Set(), 'PM': new Set(),
  '厂区': new Set(), '线别': new Set(), '制程': new Set(), 'Item': new Set(),
})
const betaRampSlicerOptions = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return {}
  const rows = tableData.value.filter(row =>
    betaRampSet.value.has(makeBetaRampKey(row))
  )
  const result = {}
  BETA_RAMP_SLICER_FIELDS.forEach(({ key }) => {
    const set = new Set()
    rows.forEach(row => {
      const v = (row[key] ?? '').toString().trim()
      if (v) set.add(v)
    })
    result[key] = Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(key, a, b))
  })
  return result
})
function toggleBetaRampSlicerItem(field, value) {
  void withDemandPlanMask(() => {
    const set = betaRampSlicerSelections[field]
    if (set.has(value)) { set.delete(value) } else { set.add(value) }
  })
}
function clearBetaRampSlicer(field) {
  void withDemandPlanMask(() => {
    betaRampSlicerSelections[field].clear()
  })
}
function clearAllBetaRampSlicers() { BETA_RAMP_SLICER_FIELDS.forEach(({ key }) => { betaRampSlicerSelections[key].clear() }) }
function isBetaRampSlicerActive(field) { return betaRampSlicerSelections[field].size > 0 }

const betaRampDisplay = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return []
  let filtered = getFilteredData()
  filtered = filtered.filter(row => betaRampSet.value.has(makeBetaRampKey(row)))
  BETA_RAMP_SLICER_FIELDS.forEach(({ key }) => {
    const sel = betaRampSlicerSelections[key]
    if (sel.size > 0) {
      filtered = filtered.filter(row => sel.has((row[key] ?? '').toString().trim()))
    }
  })
  filtered = applyTabColumnFilters(filtered, betaRampHeaderFilterAllowed)
  const rules = getTabSortRules('betaRamp')
  const sorted = rules.length ? applySortToArray(filtered, rules) : sortDemandPlanRowsByDefault(filtered)
  betaRampTotal.value = sorted.length
  const projectKeySet = new Set()
  sorted.forEach(row => projectKeySet.add(makeBetaRampKey(row)))
  betaRampUniqueProjectCount.value = projectKeySet.size
  const start = (betaRampPageNum.value - 1) * betaRampPageSize.value
  const end = start + betaRampPageSize.value
  return sorted.slice(start, end)
})

const handleBetaRampPageChange = (page) => { betaRampPageNum.value = page }
const handleBetaRampPageSizeChange = (size) => { betaRampPageSize.value = size; betaRampPageNum.value = 1 }

// Beta~Ramp 指定弹窗逻辑（表头筛选与投产明细 Tab 一致：Popover + 搜索 + 全选 + 多选）
const BETA_RAMP_DIALOG_DIMENSION_COLS = [
  { prop: 'PC', label: 'PC', minWidth: 80 },
  { prop: '产品组', label: '产品组', minWidth: 80 },
  { prop: 'PM', label: 'PM', minWidth: 80 },
  { prop: '项目名称', label: '项目名称', minWidth: 200 },
  { prop: '项目代码', label: '项目代码', minWidth: 100 },
  { prop: '厂区', label: '厂区', minWidth: 80 },
  { prop: '线别', label: '线别', minWidth: 80 },
  { prop: '制程', label: '制程', minWidth: 80 }
]
const betaRampDialogHeaderFilterAllowed = reactive({})
const betaRampDialogFilterPopoverDraft = ref(new Set())
const betaRampDialogFilterPopoverProp = ref('')
const betaRampDialogFilterSearch = ref('')
const betaRampDialogFilterPopoverRefs = ref({})
const betaRampDialogFilterCommitSuppressed = ref(false)

function setBetaRampDialogFilterPopoverRef (prop, el) {
  if (el) betaRampDialogFilterPopoverRefs.value[prop] = el
  else delete betaRampDialogFilterPopoverRefs.value[prop]
}

function getBetaRampDialogRowsBeforeHeaderFilter () {
  return betaRampDialogAllProjects.value || []
}

function getBetaRampDialogHeaderUniqueKeys (prop) {
  const rows = getBetaRampDialogRowsBeforeHeaderFilter()
  const set = new Set()
  rows.forEach(row => set.add(toDetailFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isBetaRampDialogHeaderFilterActive (prop) {
  return !!(betaRampDialogHeaderFilterAllowed[prop])
}

function onBetaRampDialogFilterPopoverShow (prop) {
  betaRampDialogFilterCommitSuppressed.value = true
  betaRampDialogFilterPopoverProp.value = prop
  const full = getBetaRampDialogHeaderUniqueKeys(prop)
  const allowed = betaRampDialogHeaderFilterAllowed[prop]
  betaRampDialogFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  betaRampDialogFilterSearch.value = ''
  nextTick(() => { betaRampDialogFilterCommitSuppressed.value = false })
}

const betaRampDialogFilterDraftAsArray = computed({
  get () { return Array.from(betaRampDialogFilterPopoverDraft.value || []) },
  set (arr) { betaRampDialogFilterPopoverDraft.value = new Set(arr || []) }
})

const betaRampDialogFilterVisibleOptions = computed(() => {
  const prop = betaRampDialogFilterPopoverProp.value
  if (!prop) return []
  const all = getBetaRampDialogHeaderUniqueKeys(prop)
  const q = (betaRampDialogFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitBetaRampDialogHeaderFilter (colProp) {
  const full = getBetaRampDialogHeaderUniqueKeys(colProp)
  const draft = betaRampDialogFilterPopoverDraft.value
  if (draft.size === full.length) {
    delete betaRampDialogHeaderFilterAllowed[colProp]
  } else {
    betaRampDialogHeaderFilterAllowed[colProp] = new Set(draft)
  }
}

function onBetaRampDialogHeaderCheckboxChange (colProp) {
  if (betaRampDialogFilterCommitSuppressed.value) return
  commitBetaRampDialogHeaderFilter(colProp)
}

function selectAllBetaRampDialogFilterDraft (colProp) {
  betaRampDialogFilterPopoverDraft.value = new Set(getBetaRampDialogHeaderUniqueKeys(colProp))
  commitBetaRampDialogHeaderFilter(colProp)
}

function clearBetaRampDialogFilterDraft (colProp) {
  betaRampDialogFilterPopoverDraft.value = new Set()
  commitBetaRampDialogHeaderFilter(colProp)
}

function isBetaRampDialogFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getBetaRampDialogHeaderUniqueKeys(colProp), betaRampDialogFilterPopoverDraft.value)
}

function toggleBetaRampDialogFilterDraft (colProp) {
  if (isBetaRampDialogFilterDraftAllSelected(colProp)) clearBetaRampDialogFilterDraft(colProp)
  else selectAllBetaRampDialogFilterDraft(colProp)
}

function clearBetaRampDialogFilters () {
  Object.keys(betaRampDialogHeaderFilterAllowed).forEach(k => {
    delete betaRampDialogHeaderFilterAllowed[k]
  })
}

const betaRampDialogAllProjects = computed(() => {
  const years = getSelectedYearList()
  if (!years.length) return []
  const rows = sortDemandPlanRowsByDefault(tableData.value || [])
  const map = new Map()
  rows.forEach(row => {
    const key = makeBetaRampKey(row)
    if (!map.has(key)) {
      map.set(key, {
        _key: key,
        PC: row['PC'] || '',
        产品组: row['产品组'] || '',
        PM: row['PM'] || '',
        项目名称: row['项目名称'] || '',
        项目代码: row['项目代码'] || '',
        厂区: row['厂区'] || '',
        线别: row['线别'] || '',
        制程: row['制程'] || ''
      })
    }
  })
  return sortDemandPlanProjectRowsByDefault(Array.from(map.values()))
})

const betaRampDialogProjects = computed(() => {
  return applyTabColumnFilters(betaRampDialogAllProjects.value || [], betaRampDialogHeaderFilterAllowed)
})

const betaRampDialogTableRef = ref(null)

function openBetaRampDialog() {
  if (!getSelectedYearList().length) {
    ElMessage.warning('请先选择月份范围并查询')
    return
  }
  clearBetaRampDialogFilters()
  betaRampDialogSelectedKeys.value = new Set(betaRampSet.value)
  betaRampDialogVisible.value = true
  nextTick(() => syncDialogTableSelection())
}

let _syncingSelection = false
function syncDialogTableSelection() {
  const tableRef = betaRampDialogTableRef.value
  if (!tableRef) return
  _syncingSelection = true
  tableRef.clearSelection()
  betaRampDialogProjects.value.forEach(row => {
    if (betaRampDialogSelectedKeys.value.has(row._key)) {
      tableRef.toggleRowSelection(row, true)
    }
  })
  nextTick(() => { _syncingSelection = false })
}

watch(betaRampDialogProjects, () => {
  if (betaRampDialogVisible.value) {
    nextTick(() => syncDialogTableSelection())
  }
}, { deep: true })

function handleBetaRampDialogSelectionChange(rows) {
  if (_syncingSelection) return
  const selectedKeys = new Set((rows || []).map(r => r._key))
  betaRampDialogProjects.value.forEach(row => {
    if (selectedKeys.has(row._key)) {
      betaRampDialogSelectedKeys.value.add(row._key)
    } else {
      betaRampDialogSelectedKeys.value.delete(row._key)
    }
  })
}

async function confirmBetaRampDialog() {
  const year = getPrimaryYear()
  if (!year) return
  betaRampSaving.value = true
  try {
    const allProjects = betaRampDialogAllProjects.value
    const projects = allProjects
      .filter(row => betaRampDialogSelectedKeys.value.has(row._key))
      .map(row => ({
        PC: row.PC, 产品组: row.产品组, PM: row.PM,
        项目名称: row.项目名称, 项目代码: row.项目代码,
        厂区: row.厂区, 线别: row.线别, 制程: row.制程
      }))
    await saveBetaRampProjects(projects, year)
    betaRampDialogVisible.value = false
    await refreshDemandPlanAfterDialogSave()
    ElMessage.success(`已保存 ${projects.length} 个 Beta~Ramp 项目`)
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || '未知错误'))
  } finally {
    betaRampSaving.value = false
  }
}

const handleYearChange = async () => {
  await withDemandPlanMask(async () => {
    rebuildDateDrivenColumns()
    clearAllDemandPlanTabHeaderFilters()
    detailPageNum.value = 1
    betaRampPageNum.value = 1
    yieldPageNum.value = 1
    if (activeTab.value === 'yield') await loadYieldDataByRange(false)
  })
}

const handleTabChange = async (tabName) => {
  await withDemandPlanMask(async () => {
    await nextTick()
    if (tabName === 'yield' && getSelectedYearList().length) await loadYieldDataByRange(false)
  })
}

function normalizeDemandPlanYieldRows (response) {
  if (!response) return []
  if (Array.isArray(response)) return response
  if (response.data && Array.isArray(response.data)) return response.data
  if (response.data?.data && Array.isArray(response.data.data)) return response.data.data
  if (response.result && Array.isArray(response.result)) return response.result
  return []
}

const loadYieldDataByRange = async (useMask = true) => {
  if (useMask) return withDemandPlanMask(() => loadYieldDataByRange(false))
  const years = getSelectedYearList()
  if (!years.length) return
  try {
    let data = []
    for (const year of years) {
      const response = await getDemandPlanYieldData(year)
      data.push(...normalizeDemandPlanYieldRows(response))
    }
    yieldTableData.value = data
    yieldPageNum.value = 1
  } catch (e) {
    if (e.response && e.response.status === 404) {
      yieldTableData.value = []
    } else {
      ElMessage.warning(`加载良率数据失败: ${e.message || '未知错误'}`)
    }
  }
}

const recalculateDetailByYieldChange = async (year) => {
  const years = getSelectedYearList()
  if (!years.length) return
  const yearStr = year != null && String(year).trim() !== '' ? String(year).trim() : String(getPrimaryYear() || new Date().getFullYear())
  const hasRangeData = (tableData.value || []).length > 0
  // 要求：良率触发后的项目数据重算必须留痕到变更日志。
  // 即使当前页面还未加载投产明细，也要先加载后再走“差异保存”链路。
  if (!hasRangeData) {
    await loadYearDataByRange(false)
    reconcilePlanOutputCellSourcesAfterLoad()
  }
  await loadYieldDataByRange(false)
  const yearRows = (tableData.value || []).filter(r => String(r?.year ?? '').trim() === yearStr)
  if (!yearRows.length) return
  const dateLabels = getDemandPlanFormulaDateLabels(tableData.value || [], null)
  applyPlanOutputFormulaForYear(yearStr, null)
  // 苯：该年全部业务行按当前周轴整表落库，避免 digest 漏掉公式联动行（光学→模块等）
  try {
    await persistDemandPlanFormulaRows(yearRows, dateLabels, yearStr)
  } catch (e) {
    console.warn('[demandPlan] persist after yield recalc failed', e)
    ElMessage.warning('良率已更新，但投产明细自动保存失败，请通过「变更数据」提交或重新查询后重试')
  }
  detailPageNum.value = 1
}

const loadYearDataByRange = async (useMask = true) => {
  if (useMask) return withDemandPlanMask(() => loadYearDataByRange(false))
  const years = getSelectedYearList()
  if (!years.length) return
  try {
    // 项目数据不受年月范围限制：固定拉取全量项目；月份范围仅控制表头列显示
    const response = await getDemandPlanDataByRange(2000, 2100)
    let merged = []
    if (response) {
      if (Array.isArray(response)) {
        merged = response
      } else if (response.data && Array.isArray(response.data)) {
        merged = response.data
      } else if (response.data && response.data.data && Array.isArray(response.data.data)) {
        merged = response.data.data
      } else if (response.result && Array.isArray(response.result)) {
        merged = response.result
      }
    }
    tableData.value = sortDemandPlanRowsByDefault(merged)
    await loadDetailCellNoteMarkers()
    // 投产明细列表加载后仅灌入 period_cell_source；Plan Output 公式重算仅在变更保存/周期保存/良率修改等入口落库
    detailPageNum.value = 1
  } catch (e) {
    if (e.response && e.response.status === 404) {
      tableData.value = []
      detailPageNum.value = 1
    } else {
      ElMessage.warning(`加载年份范围数据失败: ${e.message || '未知错误'}`)
    }
  }
}

function isWeeklyPeriodLabelByText (prop) {
  return isDemandPlanWeekAnchorProp(prop)
}

function weekLabelSortKey (label) {
  const s = String(label || '').trim()
  if (!isDemandPlanWeekAnchorProp(s)) return s
  const m = s.match(/^(\d{4})\/(\d{1,2})\/(1|8|15|22)$/)
  if (!m) return s
  const y = m[1]
  const mo = String(parseInt(m[2], 10)).padStart(2, '0')
  const d = String(parseInt(m[3], 10)).padStart(2, '0')
  return `${y}${mo}${d}`
}

function getWeekLabelsFromRows (rows, fallback = []) {
  const set = new Set()
  ;(rows || []).forEach((row) => {
    Object.keys(row || {}).forEach((k) => {
      if (isWeeklyPeriodLabelByText(k)) set.add(k)
    })
  })
  const labels = Array.from(set).sort((a, b) => weekLabelSortKey(a).localeCompare(weekLabelSortKey(b)))
  if (labels.length > 0) return labels
  return Array.isArray(fallback) ? [...fallback] : []
}

/**
 * Plan Output / 光学→模块 等公式使用的周列顺序必须与当前 UI 周轴一致。
 * 不能使用 getWeekLabelsFromRows（行对象上所有周键的并集）：库表常带多年周列，下标与「当前月份范围表头」错位会导致同一日历周算出不同值（投产明细 vs 变更数据弹窗）。
 * @param {any[]} rows 参与计算的行（仅在不传轴且无 CHANGE_DATA_DATE_LABELS 时用于兜底扫描）
 * @param {string[]|null|undefined} axisLabels 显式周轴；变更数据弹窗应传 getChangeDataFormulaBufferWeekLabels()（含前后缓冲月）
 */
function getDemandPlanFormulaDateLabels (rows, axisLabels) {
  if (Array.isArray(axisLabels) && axisLabels.length > 0) {
    return axisLabels.filter((k) => isWeeklyPeriodLabelByText(k))
  }
  if (CHANGE_DATA_DATE_LABELS && CHANGE_DATA_DATE_LABELS.length > 0) {
    return [...CHANGE_DATA_DATE_LABELS]
  }
  return getWeekLabelsFromRows(rows, [])
}

/** 与投产明细/变更表两处 Item 匹配口径对齐 */
function demandPlanGroupFindPlanRows (groupRows) {
  const match = (label) => groupRows.find((r) => {
    const t = (r.Item ?? '').toString().trim()
    return t === label || normKeyPartForMatch(r.Item) === label
  })
  return {
    planInputRow: match('Plan Input'),
    realInputRow: match('Real Input'),
    planOutputRow: match('Plan Output')
  }
}

function isDemandPlanModuleProcessRow (planOutputRow) {
  const p = String(planOutputRow?.['制程'] ?? '').trim()
  const pl = p.toLowerCase()
  return p === '模块' || pl === 'module'
}

function isDemandPlanOpticalProcessRow (row) {
  const p = String(row?.['制程'] ?? '').trim()
  const pl = p.toLowerCase()
  return p === '光学' || pl === 'optical'
}

/**
 * 单组：按制程周期 + Plan/Real Input + 源周良率计算 Plan Output（先清非手填公式格再回填）
 */
function computeDemandPlanGroupPlanOutputCells (groupRows, dateLabels, yieldMap) {
  const { planInputRow, realInputRow, planOutputRow } = demandPlanGroupFindPlanRows(groupRows)
  if (!planOutputRow) return

  const yieldKey = buildYieldMatchKey(planOutputRow)
  const yieldRow = yieldKey ? yieldMap.get(yieldKey) : null

  const cycleStr = (
    (planOutputRow['制程周期'] ??
      planInputRow?.['制程周期'] ??
      realInputRow?.['制程周期'] ??
      ''
    ).toString().trim()
  )
  const cycle = parseInt(cycleStr, 10)
  if (!Number.isFinite(cycle) || cycle === 0) return

  for (let i = 0; i < dateLabels.length; i++) {
    const outLabel = dateLabels[i]
    const curRaw = planOutputRow[outLabel]
    const curStr = curRaw == null ? '' : String(curRaw).trim()
    const existingSrc = getDemandPlanCellSource(planOutputRow, outLabel)
    if (existingSrc === DEMAND_PLAN_CELL_SOURCE.manual && curStr) {
      continue
    }
    planOutputRow[outLabel] = ''
    markDemandPlanCellSource(planOutputRow, outLabel, null)
  }

  for (let i = 0; i < dateLabels.length; i++) {
    const outLabel = dateLabels[i]
    const targetIndex = i + cycle
    if (targetIndex < 0 || targetIndex >= dateLabels.length) {
      continue
    }
    const srcLabel = dateLabels[targetIndex]
    const realVal = realInputRow ? realInputRow[srcLabel] : null
    const hasReal =
      realVal !== null &&
      realVal !== undefined &&
      String(realVal).trim() !== ''

    const baseVal = hasReal ? realVal : (planInputRow ? planInputRow[srcLabel] : '')
    let computedVal = baseVal
    if (computedVal != null && String(computedVal).trim() !== '' && yieldRow) {
      const baseNum = parseNum(computedVal)
      if (baseNum !== 0) {
        const yRaw = yieldRow[srcLabel]
        if (yRaw != null && yRaw !== '') {
          const y = parseYieldRate(yRaw)
          if (y !== 0 && !Number.isNaN(y)) {
            computedVal = Math.round(baseNum * y)
          }
        }
      }
    }

    const curRaw = planOutputRow[outLabel]
    const curStr = curRaw == null ? '' : String(curRaw).trim()
    const computedStr = computedVal == null ? '' : String(computedVal).trim()
    const existingSrc = getDemandPlanCellSource(planOutputRow, outLabel)

    if (existingSrc === DEMAND_PLAN_CELL_SOURCE.manual && curStr) {
      markDemandPlanCellSource(planOutputRow, outLabel, DEMAND_PLAN_CELL_SOURCE.manual)
      continue
    }

    if (computedStr) {
      planOutputRow[outLabel] = computedVal
      markDemandPlanCellSource(planOutputRow, outLabel, DEMAND_PLAN_CELL_SOURCE.formula)
    } else {
      planOutputRow[outLabel] = ''
      markDemandPlanCellSource(planOutputRow, outLabel, null)
    }
  }
}

// 仅针对 Item = 'Plan Output' 行，按制程周期与同项目的 Plan Input/Real Input 计算各周 Output 值
function applyPlanOutputFormulaForYear(year, axisLabels) {
  const rows = tableData.value.filter(row => (row.year || '').toString() === year.toString())
  if (!rows.length) return
  const keyCols = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程']

  // 良率行映射：YIELD_MATCH_KEY_COLS + buildYieldMatchKey（与后端 DemandPlanYieldMatchKeys 一致）
  const normKeyPart = normKeyPartForMatch
  const yieldMap = new Map()
  ;(yieldTableData.value || []).forEach(row => {
    const key = buildYieldMatchKey(row)
    // 同 key 有重复时，按“随便取一个”处理：取第一条，避免后续覆盖导致不稳定
    if (key && !yieldMap.has(key)) yieldMap.set(key, row)
  })

  const groupMap = new Map()
  rows.forEach(row => {
    const key = keyCols.map(c => normKeyPart(row[c])).join('\t')
    if (!groupMap.has(key)) groupMap.set(key, [])
    groupMap.get(key).push(row)
  })

  const dateLabels = getDemandPlanFormulaDateLabels(rows, axisLabels)
  // 诊断：打印投产明细 Plan Output key 与 良率 key 的交集情况（每年仅打印一次）
  if (!_yieldMatchDebugOnce.has(year.toString())) {
    _yieldMatchDebugOnce.add(year.toString())
    try {
      const yieldKeys = Array.from(yieldMap.keys())
      const detailPlanOutputKeys = []
      groupMap.forEach(groupRows => {
        const { planOutputRow } = demandPlanGroupFindPlanRows(groupRows)
        if (!planOutputRow) return
        const k = buildYieldMatchKey(planOutputRow)
        if (k) detailPlanOutputKeys.push(k)
      })
      const yieldKeySet = new Set(yieldKeys)
      const intersectionCount = detailPlanOutputKeys.reduce((acc, k) => acc + (yieldKeySet.has(k) ? 1 : 0), 0)
      console.warn('[demandPlan] yield match debug', {
        year: year.toString(),
        detailPlanOutputKeyCount: detailPlanOutputKeys.length,
        yieldKeyCount: yieldKeys.length,
        intersectionCount,
        sampleDetailKeys: detailPlanOutputKeys.slice(0, 5),
        sampleYieldKeys: yieldKeys.slice(0, 5),
        sampleMissedDetailKeys: detailPlanOutputKeys.filter(k => !yieldKeySet.has(k)).slice(0, 5)
      })
    } catch (e) {
      console.warn('[demandPlan] yield match debug failed', e)
    }
  }
  groupMap.forEach((groupRows) => {
    computeDemandPlanGroupPlanOutputCells(groupRows, dateLabels, yieldMap)
  })
  // 光学 Plan Output -> 模块 Plan Input 后，模块 Output 必须用更新后的模块 Input 再算一遍（否则仍用同步前的偏移周输入）
  syncOpticalPlanOutputToModulePlanInput(rows, dateLabels)
  groupMap.forEach((groupRows) => {
    const { planOutputRow } = demandPlanGroupFindPlanRows(groupRows)
    if (!planOutputRow || !isDemandPlanModuleProcessRow(planOutputRow)) return
    computeDemandPlanGroupPlanOutputCells(groupRows, dateLabels, yieldMap)
  })
}

function applyPlanOutputFormulaForRange() {
  const years = Array.from(new Set((tableData.value || [])
    .map(row => normalizeYearValue(row?.year))
    .filter(y => y != null)))
    .sort((a, b) => a - b)
  if (!years.length) return
  years.forEach((y) => applyPlanOutputFormulaForYear(String(y)))
}

function buildDemandPlanProjectBaseKey (row) {
  return DB_UNIQUE_KEY_COLS_FOR_SOURCE.map(k => normKeyPartForMatch(row?.[k])).join('\t')
}

function buildDemandPlanPersistPayloadRows (rows, dateLabels) {
  if (!Array.isArray(rows) || rows.length === 0) return []
  const baseCols = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程', '制程周期', 'Item', 'year']
  const weekCols = Array.isArray(dateLabels) && dateLabels.length > 0
    ? dateLabels
    : getDemandPlanFormulaDateLabels(rows, null)
  ensureAllDemandPlanCellSources(rows, weekCols)
  return rows
    .filter(r => (String(r?.['项目名称'] || '').trim() !== '' || String(r?.['项目代码'] || '').trim() !== ''))
    .map((row) => {
      const o = {}
      baseCols.forEach((k) => {
        o[k] = row?.[k] != null ? String(row[k]) : ''
      })
      const srcObj = {}
      weekCols.forEach((k) => {
        o[k] = row?.[k] != null ? String(row[k]) : ''
        const v = String(o[k] ?? '').trim()
        if (!v) return
        let s = getDemandPlanCellSource(row, k)
        if (!s && row?._period_cell_source && typeof row._period_cell_source === 'object') {
          s = normalizePersistedCellSource(row._period_cell_source[k])
        }
        if (s !== DEMAND_PLAN_CELL_SOURCE.manual && s !== DEMAND_PLAN_CELL_SOURCE.formula) {
          s = getDemandPlanItemType(row) === 'planoutput'
            ? DEMAND_PLAN_CELL_SOURCE.formula
            : DEMAND_PLAN_CELL_SOURCE.manual
        }
        srcObj[k] = s
      })
      if (Object.keys(srcObj).length > 0) {
        o._period_cell_source = srcObj
      }
      return o
    })
}

/** 投产明细行稳定键（含 year / Item，用于良率重算前后对比） */
function demandPlanStableRowKey (row) {
  const keys = ['year', 'PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程', '制程周期', 'Item']
  return keys.map((k) => String(row?.[k] ?? '').trim()).join('\t')
}

/** 周列 + 单元格来源摘要，用于检测良率触发的公式回填是否改变行数据 */
function demandPlanRowWeeklyDigest (row, dateLabels) {
  const w = (dateLabels || []).map((d) => String(row?.[d] ?? '').trim()).join('\u0001')
  const src = row?._period_cell_source && typeof row._period_cell_source === 'object'
    ? JSON.stringify(row._period_cell_source)
    : ''
  return `${w}\u0002${src}`
}

async function persistDemandPlanFormulaRows (rows, dateLabels, yearOverride) {
  const payloadRows = buildDemandPlanPersistPayloadRows(rows, dateLabels)
  if (!payloadRows.length) return
  const year = yearOverride != null && String(yearOverride).trim() !== ''
    ? String(yearOverride).trim()
    : String(getPrimaryYear() || new Date().getFullYear())
  await saveDemandPlanChangeData(payloadRows, year)
}

async function forceRecalculatePlanOutputByProjectKeys (projectKeys) {
  if (!(projectKeys instanceof Set) || projectKeys.size === 0) return
  const allRows = tableData.value || []
  if (!allRows.length) return
  await loadYieldDataByRange(false)
  const groupRows = allRows.filter(r => projectKeys.has(buildDemandPlanProjectBaseKey(r)))
  if (!groupRows.length) return
  const dateLabels = getDemandPlanFormulaDateLabels(allRows, null)
  const norm = (v) => {
    if (v == null) return ''
    let s = String(v).replace(/\u00A0/g, ' ').replace(/\s+/g, ' ').trim()
    s = s.replace(/^'+/, '')
    return s.replace(/\.0$/, '')
  }
  const lower = (v) => norm(v).toLowerCase()
  const eqNorm = (a, b) => lower(a) === lower(b)
  const compactLower = (v) => lower(v).replace(/\s+/g, '')
  const isPlanOutputItem = (v) => compactLower(v) === 'planoutput'
  const isPlanInputItem = (v) => compactLower(v) === 'planinput'
  const isOpticalProcess = (v) => eqNorm(v, '光学') || eqNorm(v, 'optical')
  const isModuleProcess = (v) => eqNorm(v, '模块') || eqNorm(v, 'module')
  const isLab = (v) => eqNorm(v, 'lab')
  const isMfg = (v) => eqNorm(v, 'mfg')
  const is1000 = (v) => norm(v) === '1000'
  const is5000 = (v) => norm(v) === '5000'
  const buildBase5Key = (row) => [
    row?.PC,
    row?.['产品组'],
    row?.PM,
    row?.['项目名称'],
    row?.['项目代码']
  ].map(norm).join('\t')
  const getTargetSiteLine = (site, lineType) => {
    if (is1000(site) && isLab(lineType)) return { site: '1000', lineType: 'Lab' }
    if (is5000(site) && isLab(lineType)) return { site: '5000', lineType: 'Lab' }
    if (is1000(site) && isMfg(lineType)) return { site: '5000', lineType: 'MFG' }
    if (is5000(site) && isMfg(lineType)) return { site: '5000', lineType: 'MFG' }
    return null
  }
  const buildMappedKey = (base5, site, lineType) => `${base5}\t${norm(site)}\t${norm(lineType)}`
  const sourceMappedSet = new Set()
  groupRows.forEach((r) => {
    if (!isPlanOutputItem(r?.Item) || !isOpticalProcess(r?.['制程'])) return
    const base5 = buildBase5Key(r)
    if (!base5) return
    const target = getTargetSiteLine(r?.['厂区'], r?.['线别'])
    if (!target) return
    sourceMappedSet.add(buildMappedKey(base5, target.site, target.lineType))
  })
  const formula4TargetRows = allRows.filter((r) => {
    if (!isPlanInputItem(r?.Item) || !isModuleProcess(r?.['制程'])) return false
    const mk = buildMappedKey(buildBase5Key(r), r?.['厂区'], r?.['线别'])
    return sourceMappedSet.has(mk)
  })

  // 1) 本项目：清掉 Plan Output 的旧公式结果（公式1/2/3），再按新制程周期重算
  groupRows.forEach((r) => {
    const item = normDemandPlanFieldKey(r?.Item).replace(/\s+/g, '').toLowerCase()
    if (item !== 'planoutput') return
    dateLabels.forEach((w) => {
      markDemandPlanCellSource(r, w, null)
    })
  })

  // 2) 关联项目：清掉公式4回填到模块 Plan Input 的旧公式结果
  // 仅清“公式来源”的值；手填值（含历史无标识但有值）必须保留，避免被覆盖。
  formula4TargetRows.forEach((r) => {
    dateLabels.forEach((w) => {
      const curRaw = r?.[w]
      const curStr = curRaw == null ? '' : String(curRaw).trim()
      const src = getDemandPlanCellSource(r, w)
      // 明确手填：保留
      if (src === DEMAND_PLAN_CELL_SOURCE.manual && curStr) return
      // 无来源但有值：按历史手填保护（避免误删用户旧手填）
      if (!src && curStr) return
      // 仅清公式来源或空值
      r[w] = ''
      markDemandPlanCellSource(r, w, null)
    })
  })

  // 清理后做全局级联重算（多轮），让“公式生成值继续衍生公式生成值”
  for (let i = 0; i < 4; i++) {
    applyPlanOutputFormulaForRange()
  }

  // 一次落库：手填 + 公式结果与标志一并写入（避免中间态落库）
  await persistDemandPlanFormulaRows(allRows, dateLabels)
}

/** 主表：查询/刷新列表后把接口下发的 _period_cell_source 灌入内存 Map；数值与来源以后端 list 为准，不在此推断。 */
function reconcilePlanOutputCellSourcesAfterLoad () {
  demandPlanCellSourceMap.clear()
  const rows = tableData.value || []
  hydrateDemandPlanCellSourcesFromRows(rows)
}

// 提交变更数据前：仅对传入 rows 中的 Plan Output 行应用公式（偏移 Real/Plan + 乘良率）
function applyPlanOutputFormulaForRows(rows, axisLabels) {
  if (!Array.isArray(rows) || rows.length === 0) return
  const normKeyPart = normKeyPartForMatch
  const keyCols = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程']
  const yieldMap = new Map()
  ;(yieldTableData.value || []).forEach(row => {
    const key = buildYieldMatchKey(row)
    if (key && !yieldMap.has(key)) yieldMap.set(key, row)
  })

  const groupMap = new Map()
  rows.forEach(row => {
    const key = keyCols.map(c => normKeyPart(row[c])).join('\t')
    if (!groupMap.has(key)) groupMap.set(key, [])
    groupMap.get(key).push(row)
  })

  const dateLabels = getDemandPlanFormulaDateLabels(rows, axisLabels)
  groupMap.forEach((groupRows) => {
    computeDemandPlanGroupPlanOutputCells(groupRows, dateLabels, yieldMap)
  })
  syncOpticalPlanOutputToModulePlanInput(rows, dateLabels)
  groupMap.forEach((groupRows) => {
    const { planOutputRow } = demandPlanGroupFindPlanRows(groupRows)
    if (!planOutputRow || !isDemandPlanModuleProcessRow(planOutputRow)) return
    computeDemandPlanGroupPlanOutputCells(groupRows, dateLabels, yieldMap)
  })
}

function applyDemandPlanFormulaCascade(rows, axisLabels) {
  if (!Array.isArray(rows) || rows.length === 0) return
  // 第一轮：执行规则2/3并同步规则4；第二轮：消费规则4回填结果，补齐后续联动
  applyPlanOutputFormulaForRows(rows, axisLabels)
  applyPlanOutputFormulaForRows(rows, axisLabels)
}

/** 光学→模块汇聚键：与 syncOpticalPlanOutputToModulePlanInput 一致（供变更弹窗局部重算扩组） */
function changeDataOpticalSyncNorm (v) {
  if (v == null) return ''
  let s = String(v).replace(/\u00A0/g, ' ').replace(/\s+/g, ' ').trim()
  s = s.replace(/^'+/, '')
  return s.replace(/\.0$/, '')
}

function opticalPlanOutputSyncKeyFromRow (opticalPlanOutputRow) {
  const norm = changeDataOpticalSyncNorm
  const normLower = (v) => norm(v).toLowerCase()
  const eqNorm = (a, b) => normLower(a) === normLower(b)
  const isLab = (v) => eqNorm(v, 'Lab')
  const isMfg = (v) => eqNorm(v, 'MFG')
  const is1000 = (v) => norm(v) === '1000'
  const is5000 = (v) => norm(v) === '5000'
  const getTargetSiteLine = (site, lineType) => {
    if (is1000(site) && isLab(lineType)) return { site: '1000', lineType: 'Lab' }
    if (is5000(site) && isLab(lineType)) return { site: '5000', lineType: 'Lab' }
    if (is1000(site) && isMfg(lineType)) return { site: '5000', lineType: 'MFG' }
    if (is5000(site) && isMfg(lineType)) return { site: '5000', lineType: 'MFG' }
    return null
  }
  const buildBaseKey = (row) => [
    row?.PC, row?.['产品组'], row?.PM, row?.['项目名称'], row?.['项目代码']
  ].map(norm).join('\t')
  const target = getTargetSiteLine(opticalPlanOutputRow?.['厂区'], opticalPlanOutputRow?.['线别'])
  if (!target) return null
  const k = buildBaseKey(opticalPlanOutputRow)
  if (!k) return null
  return `${k}\t${norm(target.site)}\t${norm(target.lineType)}`
}

function modulePlanInputSyncKeyFromRow (modulePlanInputRow) {
  const norm = changeDataOpticalSyncNorm
  const buildBaseKey = (row) => [
    row?.PC, row?.['产品组'], row?.PM, row?.['项目名称'], row?.['项目代码']
  ].map(norm).join('\t')
  const k = buildBaseKey(modulePlanInputRow)
  if (!k) return null
  return `${k}\t${norm(modulePlanInputRow?.['厂区'])}\t${norm(modulePlanInputRow?.['线别'])}`
}

const CHANGE_DATA_FORMULA_GROUP_COLS = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程']

function buildChangeDataDetailGroupKey (row) {
  if (!row) return ''
  return CHANGE_DATA_FORMULA_GROUP_COLS.map(c => normKeyPartForMatch(row[c])).join('\t')
}

function findOpticalPlanOutputInGroup (groupRows) {
  const { planOutputRow } = demandPlanGroupFindPlanRows(groupRows)
  if (!planOutputRow || !isDemandPlanOpticalProcessRow(planOutputRow)) return null
  return planOutputRow
}

function findModulePlanInputInGroup (groupRows) {
  const { planInputRow } = demandPlanGroupFindPlanRows(groupRows)
  if (!planInputRow || !isDemandPlanModuleProcessRow(planInputRow)) return null
  return planInputRow
}

/**
 * 变更弹窗内：从编辑行出发，扩展光学↔模块涉及的八键分组；仅这些行的对象参与公式（不扫其它制程/项目）
 */
function expandChangeDataFormulaTouchRows (allRows, editedRow) {
  const rowsArr = allRows || []
  if (!editedRow) return []
  const groups = new Map()
  rowsArr.forEach((r) => {
    const gk = buildChangeDataDetailGroupKey(r)
    if (!groups.has(gk)) groups.set(gk, [])
    groups.get(gk).push(r)
  })
  const seedGk = buildChangeDataDetailGroupKey(editedRow)
  if (!seedGk) return []
  const outGk = new Set([seedGk])
  let changed = true
  let guard = 0
  while (changed && guard++ < 10) {
    changed = false
    const snapshot = [...outGk]
    for (const gk of snapshot) {
      const grp = groups.get(gk) || []
      const optPo = findOpticalPlanOutputInGroup(grp)
      if (optPo) {
        const omk = opticalPlanOutputSyncKeyFromRow(optPo)
        if (omk) {
          for (const [gk2, g2] of groups) {
            const modPi = findModulePlanInputInGroup(g2)
            if (modPi && modulePlanInputSyncKeyFromRow(modPi) === omk && !outGk.has(gk2)) {
              outGk.add(gk2)
              changed = true
            }
          }
        }
      }
      const modPi = findModulePlanInputInGroup(grp)
      if (modPi) {
        const mmk = modulePlanInputSyncKeyFromRow(modPi)
        if (mmk) {
          for (const [gk2, g2] of groups) {
            const optPo2 = findOpticalPlanOutputInGroup(g2)
            if (optPo2 && opticalPlanOutputSyncKeyFromRow(optPo2) === mmk && !outGk.has(gk2)) {
              outGk.add(gk2)
              changed = true
            }
          }
        }
      }
    }
  }
  const out = []
  outGk.forEach((gk) => {
    out.push(...(groups.get(gk) || []))
  })
  return out
}

/** 变更弹窗失焦：仅对相关八键分组（含光学↔模块扩组）跑两轮公式，避免整表重算 */
function applyDemandPlanFormulaCascadeForChangeDataBlur (editedRow) {
  const all = changeDataTableData.value || []
  const touch = expandChangeDataFormulaTouchRows(all, editedRow)
  if (!touch.length) return
  applyDemandPlanFormulaCascade(touch, getChangeDataFormulaBufferWeekLabels())
}

function parseYieldRate(v) {
  if (v == null || v === '') return 0
  const s = String(v).trim()
  if (!s) return 0
  // 兼容百分号：85% -> 0.85
  if (s.includes('%')) {
    const num = Number(s.replace(/%/g, '').trim())
    if (Number.isNaN(num)) return 0
    return num / 100
  }
  return parseNum(s)
}

// 业务规则：将“光学 Plan Output”按映射同步到“模块 Plan Input”同项目行（按 PC/产品组/PM/项目名称/项目代码 匹配）
// 映射关系：
// 1) 1000 Lab 光学 -> 1000 Lab 模块
// 2) 5000 Lab 光学 -> 5000 Lab 模块
// 3) 1000 MFG 光学 -> 5000 MFG 模块
// 4) 5000 MFG 光学 -> 5000 MFG 模块
function syncOpticalPlanOutputToModulePlanInput(rows, dateLabels) {
  if (!Array.isArray(rows) || rows.length === 0 || !Array.isArray(dateLabels) || dateLabels.length === 0) return
  const norm = (v) => {
    if (v == null) return ''
    let s = String(v).replace(/\u00A0/g, ' ').replace(/\s+/g, ' ').trim()
    // 兼容 Excel 粘贴常见前导单引号（如 '1000）
    s = s.replace(/^'+/, '')
    return s.replace(/\.0$/, '')
  }
  const normLower = (v) => norm(v).toLowerCase()
  const eqNorm = (a, b) => normLower(a) === normLower(b)
  const compactLower = (v) => normLower(v).replace(/\s+/g, '')
  const isPlanOutputItem = (v) => compactLower(v) === 'planoutput'
  const isPlanInputItem = (v) => compactLower(v) === 'planinput'
  const isOpticalProcess = (v) => eqNorm(v, '光学') || eqNorm(v, 'optical')
  const isModuleProcess = (v) => eqNorm(v, '模块') || eqNorm(v, 'module')
  const isLab = (v) => eqNorm(v, 'Lab')
  const isMfg = (v) => eqNorm(v, 'MFG')
  const is1000 = (v) => norm(v) === '1000'
  const is5000 = (v) => norm(v) === '5000'
  const buildBaseKey = (row) => [
    row?.PC,
    row?.['产品组'],
    row?.PM,
    row?.['项目名称'],
    row?.['项目代码']
  ].map(norm).join('\t')
  const getTargetSiteLine = (site, lineType) => {
    if (is1000(site) && isLab(lineType)) return { site: '1000', lineType: 'Lab' }
    if (is5000(site) && isLab(lineType)) return { site: '5000', lineType: 'Lab' }
    if (is1000(site) && isMfg(lineType)) return { site: '5000', lineType: 'MFG' }
    if (is5000(site) && isMfg(lineType)) return { site: '5000', lineType: 'MFG' }
    return null
  }
  const buildMappedKey = (baseKey, site, lineType) => `${baseKey}\t${norm(site)}\t${norm(lineType)}`

  const sourceMap = new Map()
  rows.forEach((row) => {
    if (!isPlanOutputItem(row?.Item)) return
    if (!isOpticalProcess(row?.['制程'])) return
    const target = getTargetSiteLine(row?.['厂区'], row?.['线别'])
    if (!target) return
    const k = buildBaseKey(row)
    if (!k) return
    const mk = buildMappedKey(k, target.site, target.lineType)
    let agg = sourceMap.get(mk)
    if (!agg) {
      agg = {}
      sourceMap.set(mk, agg)
    }
    dateLabels.forEach((label) => {
      const nextVal = row?.[label]
      if (nextVal == null || String(nextVal).trim() === '') return
      const curNum = parseNum(agg[label])
      const addNum = parseNum(nextVal)
      agg[label] = curNum + addNum
    })
  })

  rows.forEach((row) => {
    if (!isPlanInputItem(row?.Item)) return
    if (!isModuleProcess(row?.['制程'])) return
    const k = buildBaseKey(row)
    const src = k ? sourceMap.get(buildMappedKey(k, row?.['厂区'], row?.['线别'])) : null
    if (!src) return
    dateLabels.forEach((label) => {
      const curRaw = row?.[label]
      const curStr = curRaw == null ? '' : String(curRaw).trim()
      const nextVal = src[label] != null ? src[label] : ''
      const nextStr = nextVal == null ? '' : String(nextVal).trim()
      let existingSrc = getDemandPlanCellSource(row, label)
      // 来源缺失时做一次口径推断：
      // - 当前有值且与应算值不同 => 手填（保护不覆盖）
      // - 当前有值且与应算值相同 => 公式
      if (!existingSrc && curStr) {
        if (nextStr && String(curStr) === String(nextStr)) {
          markDemandPlanCellSource(row, label, DEMAND_PLAN_CELL_SOURCE.formula)
          existingSrc = DEMAND_PLAN_CELL_SOURCE.formula
        } else {
          markDemandPlanCellSource(row, label, DEMAND_PLAN_CELL_SOURCE.manual)
          existingSrc = DEMAND_PLAN_CELL_SOURCE.manual
        }
      }
      if (existingSrc === DEMAND_PLAN_CELL_SOURCE.manual && curStr) {
        markDemandPlanCellSource(row, label, DEMAND_PLAN_CELL_SOURCE.manual)
        return
      }
      if (nextStr) {
        row[label] = nextVal
        markDemandPlanCellSource(row, label, DEMAND_PLAN_CELL_SOURCE.formula)
      } else {
        row[label] = ''
        markDemandPlanCellSource(row, label, null)
      }
    })
  })
}

function formatTimeHms(v) {
  if (v == null || v === '') return '-'
  const s = String(v).trim()
  if (!s) return '-'
  const m = s.match(/(\d{4})[-/](\d{1,2})[-/](\d{1,2})\s+(\d{1,2}:\d{2}:\d{2})/)
  if (m) {
    const y = m[1]
    const mo = String(m[2]).padStart(2, '0')
    const d = String(m[3]).padStart(2, '0')
    return `${y}-${mo}-${d} ${m[4]}`
  }
  const d = new Date(s)
  if (Number.isNaN(d.getTime())) return s
  const yy = d.getFullYear()
  const mo = String(d.getMonth() + 1).padStart(2, '0')
  const dd = String(d.getDate()).padStart(2, '0')
  const hh = String(d.getHours()).padStart(2, '0')
  const mm = String(d.getMinutes()).padStart(2, '0')
  const ss = String(d.getSeconds()).padStart(2, '0')
  return `${yy}-${mo}-${dd} ${hh}:${mm}:${ss}`
}

/** 与修改月份时 watch(queryYear) 保持一致：重建周列 + 清空各 Tab 表头筛选与切片器，再拉主表/Beta/可选良率并灌入来源 */
async function reloadDemandPlanMainTables () {
  const years = getSelectedYearList()
  if (!years.length) return false
  rebuildDateDrivenColumns()
  clearAllDemandPlanTabHeaderFilters()
  clearAllDetailSlicers()
  clearAllBetaRampSlicers()
  clearAllWeeklySlicers()
  clearAllMonthlySlicers()
  clearAllYieldSlicers()
  detailPageNum.value = 1
  betaRampPageNum.value = 1
  yieldPageNum.value = 1
  const tasks = [loadYearDataByRange(false), loadBetaRampList(false)]
  if (activeTab.value === 'yield') tasks.push(loadYieldDataByRange(false))
  await Promise.all(tasks)
  reconcilePlanOutputCellSourcesAfterLoad()
  return true
}

const handleQueryClick = async () => {
  const years = getSelectedYearList()
  if (!years.length) {
    ElMessage.warning('请先选择月份范围')
    return
  }
  await withDemandPlanMask(async () => {
    const ok = await reloadDemandPlanMainTables()
    if (ok) ElMessage.success('查询完成')
  })
}

const refreshDemandPlanAfterDialogSave = async () => {
  await withDemandPlanMask(async () => {
    await reloadDemandPlanMainTables()
  })
}

// 删除项目
const deleteProjectDialogVisible = ref(false)
const deleteProjectSelectedRows = ref([])
const isDeletingProjects = ref(false)

const openDeleteProjectDialog = () => {
  if (!getSelectedYearList().length) {
    ElMessage.warning('请先选择月份范围并查询')
    return
  }
  clearAllDeleteProjectHeaderFilters()
  deleteProjectSelectedRows.value = []
  deleteProjectDialogVisible.value = true
}

const closeDeleteProjectDialog = () => {
  clearAllDeleteProjectHeaderFilters()
  deleteProjectDialogVisible.value = false
}

const handleDeleteProjectSelectionChange = (rows) => {
  deleteProjectSelectedRows.value = rows || []
}

const confirmDeleteProjects = async () => {
  if (isDeletingProjects.value || deleteProjectSelectedRows.value.length === 0) return
  const rows = deleteProjectSelectedRows.value
  const ITEM_DELETE_ORDER = ['Plan Input', 'Real Input', 'Plan Output']
  const projectMap = new Map()
  rows.forEach(row => {
    const key = [
      (row['PC'] || '').trim(),
      (row['产品组'] || '').trim(),
      (row['PM'] || '').trim(),
      (row['项目名称'] || '').trim(),
      (row['项目代码'] || '').trim(),
      (row['厂区'] || '').trim(),
      (row['线别'] || '').trim(),
      (row['制程'] || '').trim()
    ].join('\t')
    if (!projectMap.has(key)) {
      projectMap.set(key, {
        PC: (row['PC'] || '').trim(),
        产品组: (row['产品组'] || '').trim(),
        PM: (row['PM'] || '').trim(),
        项目名称: (row['项目名称'] || '').trim(),
        项目代码: (row['项目代码'] || '').trim(),
        厂区: (row['厂区'] || '').trim(),
        线别: (row['线别'] || '').trim(),
        制程: (row['制程'] || '').trim()
      })
    }
  })
  const uniqueProjects = Array.from(projectMap.values())
  const deletedProjectKeys = new Set(uniqueProjects.map(project => makeBetaRampKey(project)))
  // 删除时显式展开三种 Item，确保“指定 1 个项目 key = 删除该 key 下三行 Item”
  const deletePayload = uniqueProjects.flatMap(project => {
    return ITEM_DELETE_ORDER.map(item => ({ ...project, Item: item }))
  })
  try {
    await ElMessageBox.confirm(
      `确定要删除选中的 ${uniqueProjects.length} 个项目吗？将按每个项目的 Plan Input / Real Input / Plan Output 三行一起删除，此操作不可恢复。`,
      '确认删除',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  isDeletingProjects.value = true
  const year = String(getPrimaryYear() || new Date().getFullYear())
  try {
    const res = await deleteDemandPlanProjects(deletePayload, year)
    // 删除项目时，同步清理 Beta~Ramp 标记，避免后续同项目再导入被默认分流到 Beta Tab
    const nextBetaKeys = new Set(
      Array.from(betaRampSet.value || []).filter(key => !deletedProjectKeys.has(key))
    )
    if (nextBetaKeys.size !== (betaRampSet.value?.size || 0)) {
      const projectByKey = new Map()
      ;(tableData.value || []).forEach((row) => {
        const key = makeBetaRampKey(row)
        if (projectByKey.has(key)) return
        projectByKey.set(key, {
          PC: row['PC'] || '',
          产品组: row['产品组'] || '',
          PM: row['PM'] || '',
          项目名称: row['项目名称'] || '',
          项目代码: row['项目代码'] || '',
          厂区: row['厂区'] || '',
          线别: row['线别'] || '',
          制程: row['制程'] || ''
        })
      })
      const betaProjectsToSave = Array.from(nextBetaKeys)
        .map(key => projectByKey.get(key))
        .filter(Boolean)
      await saveBetaRampProjects(betaProjectsToSave, year)
    }
    const data = res?.data ?? res
    const deleteCount = data?.deleteCount ?? data?.data?.deleteCount ?? 0
    const msg = deleteCount > 0
      ? `成功删除 ${uniqueProjects.length} 个项目（共 ${deleteCount} 条数据）`
      : `已删除 0 个项目`
    ElMessage.success(msg)
    closeDeleteProjectDialog()
    await refreshDemandPlanAfterDialogSave()
  } catch (e) {
    if (e !== 'cancel') ElMessage.error('删除失败: ' + (e.message || '未知错误'))
  } finally {
    isDeletingProjects.value = false
  }
}

// 良率管理
const openYieldManageDialog = () => {
  if (!getSelectedYearList().length) {
    ElMessage.warning('请先选择月份范围')
    return
  }
  yieldManageDialogVisible.value = true
}

const openYieldDeleteDialog = async () => {
  await loadYieldDataByRange()
  clearYieldDeleteHeaderFilters()
  yieldDeleteSelectedRows.value = []
  yieldDeletePageNum.value = 1
  yieldDeleteDialogVisible.value = true
  nextTick(() => {
    yieldDeleteTableRef.value?.clearSelection?.()
  })
}

const closeYieldDeleteDialog = () => {
  yieldDeleteDialogVisible.value = false
  clearYieldDeleteHeaderFilters()
  yieldDeleteSelectedRows.value = []
  yieldDeletePageNum.value = 1
}

const handleYieldDeleteSelectionChange = (rows) => {
  yieldDeleteSelectedRows.value = rows || []
}

const handleYieldDeletePageChange = (page) => {
  yieldDeletePageNum.value = page
}

const handleYieldDeletePageSizeChange = (size) => {
  yieldDeletePageSize.value = size
  yieldDeletePageNum.value = 1
}

const confirmYieldDeleteSelected = async () => {
  if (isYieldDeletingBatch.value) return
  if (!yieldDeleteSelectedRows.value.length) {
    ElMessage.warning('请先勾选要删除的良率行')
    return
  }
  const year = String(getPrimaryYear() || '')
  if (!year) {
    ElMessage.warning('请先选择年份')
    return
  }
  const ids = Array.from(new Set(
    yieldDeleteSelectedRows.value
      .map(r => Number(r?.id))
      .filter(v => Number.isFinite(v) && v > 0)
  ))
  if (!ids.length) {
    ElMessage.warning('选中数据缺少有效 id，无法删除')
    return
  }
  try {
    await ElMessageBox.confirm(`确定删除已勾选的 ${ids.length} 条良率数据吗？此操作不可恢复。`, '确认删除', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  isYieldDeletingBatch.value = true
  try {
    const res = await deleteDemandPlanYieldData(ids, Number(year))
    const d = res?.data ?? res
    const deleted = d?.deleteCount ?? 0
    const skipped = d?.skipCount ?? 0
    await recalculateDetailByYieldChange(year)
    ElMessage.success(`已删除 ${deleted} 条良率数据${skipped > 0 ? `（跳过 ${skipped} 条）` : ''}，已触发投产明细重算`)
    closeYieldDeleteDialog()
    if (yieldManageDialogVisible.value) yieldManageDialogVisible.value = false
  } catch (e) {
    ElMessage.error('删除失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isYieldDeletingBatch.value = false
  }
}

const confirmYieldDeleteAll = async () => {
  try {
    await ElMessageBox.confirm('确定要删除当前年份下所有良率数据吗？此操作不可恢复。', '确认删除', { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' })
  } catch {
    return
  }
  const year = String(getPrimaryYear() || '')
  if (!year) return
  isYieldDeleting.value = true
  try {
    const res = await deleteAllDemandPlanYieldData(year)
    const d = res?.data ?? res
    const count = d?.deleteCount ?? d?.data?.deleteCount ?? 0
    await recalculateDetailByYieldChange(year)
    ElMessage.success(`已删除 ${count} 条良率数据，已触发投产明细重算`)
    yieldManageDialogVisible.value = false
  } catch (e) {
    ElMessage.error('删除失败: ' + (e.message || '未知错误'))
  } finally {
    isYieldDeleting.value = false
  }
}

const openYieldAddDialog = () => {
  yieldImportTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    YIELD_TABLE_COLUMNS.forEach(col => { newRow[col.prop] = '' })
    yieldImportTableData.value.push(newRow)
  }
  yieldImportEditingCell.value = { rowIndex: -1, colIndex: -1 }
  yieldImportSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  yieldImportPageNum.value = 1
  yieldAddDialogVisible.value = true
  nextTick(() => yieldImportTableWrapper.value?.focus())
}

const buildYieldEditableRow = (row = {}) => {
  const out = {}
  out.id = row?.id ?? row?.__id ?? ''
  YIELD_TABLE_COLUMNS.forEach(col => {
    const v = row[col.prop]
    out[col.prop] = v == null ? '' : String(v)
  })
  return out
}

const openYieldEditDialog = async () => {
  const year = String(getPrimaryYear() || '')
  if (!year) {
    ElMessage.warning('请先选择年份')
    return
  }
  await loadYieldDataByRange()
  const rows = (yieldTableData.value || []).map(buildYieldEditableRow)
  yieldEditTableData.value = rows
  yieldEditOriginalTableData.value = rows.map(r => ({ ...r }))
  clearYieldEditHeaderFilters()
  yieldEditEditingCell.value = { rowIndex: -1, colIndex: -1 }
  yieldEditSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  yieldEditPageNum.value = 1
  yieldEditDialogVisible.value = true
  nextTick(() => yieldEditTableWrapper.value?.focus())
}

const closeYieldEditDialog = () => {
  yieldEditDialogVisible.value = false
  yieldEditTableData.value = []
  yieldEditOriginalTableData.value = []
  clearYieldEditHeaderFilters()
  yieldEditEditingCell.value = { rowIndex: -1, colIndex: -1 }
  yieldEditSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  yieldEditPageNum.value = 1
}

const closeYieldAddDialog = () => {
  yieldAddDialogVisible.value = false
  yieldImportTableData.value = []
  yieldImportEditingCell.value = { rowIndex: -1, colIndex: -1 }
  yieldImportSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  yieldImportPageNum.value = 1
}

function setYieldEditFilterPopoverRef (prop, el) {
  if (el) yieldEditFilterPopoverRefs.value[prop] = el
  else delete yieldEditFilterPopoverRefs.value[prop]
}

function getYieldEditHeaderUniqueKeys (prop) {
  const set = new Set()
  ;(yieldEditTableData.value || []).forEach(row => {
    const v = row?.[prop]
    set.add(v == null || String(v).trim() === '' ? '' : normKeyPartForMatch(v))
  })
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isYieldEditHeaderFilterActive (prop) {
  return !!yieldEditHeaderFilterAllowed[prop]
}

function onYieldEditFilterPopoverShow (prop) {
  yieldEditFilterCommitSuppressed.value = true
  yieldEditFilterPopoverProp.value = prop
  const full = getYieldEditHeaderUniqueKeys(prop)
  const allowed = yieldEditHeaderFilterAllowed[prop]
  yieldEditFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  yieldEditFilterSearch.value = ''
  nextTick(() => { yieldEditFilterCommitSuppressed.value = false })
}

const yieldEditFilterDraftAsArray = computed({
  get () { return Array.from(yieldEditFilterPopoverDraft.value || []) },
  set (arr) { yieldEditFilterPopoverDraft.value = new Set(arr || []) }
})

const yieldEditFilterVisibleOptions = computed(() => {
  const prop = yieldEditFilterPopoverProp.value
  if (!prop) return []
  const all = getYieldEditHeaderUniqueKeys(prop)
  const q = (yieldEditFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => String(k).toLowerCase().includes(q))
})

function commitYieldEditHeaderFilter (colProp) {
  const full = getYieldEditHeaderUniqueKeys(colProp)
  const draft = yieldEditFilterPopoverDraft.value
  if (draft.size === full.length) delete yieldEditHeaderFilterAllowed[colProp]
  else yieldEditHeaderFilterAllowed[colProp] = new Set(draft)
  yieldEditPageNum.value = 1
}

function onYieldEditHeaderCheckboxChange (colProp) {
  if (yieldEditFilterCommitSuppressed.value) return
  commitYieldEditHeaderFilter(colProp)
}

function selectAllYieldEditFilterDraft (colProp) {
  yieldEditFilterPopoverDraft.value = new Set(getYieldEditHeaderUniqueKeys(colProp))
  commitYieldEditHeaderFilter(colProp)
}

function clearYieldEditFilterDraft (colProp) {
  yieldEditFilterPopoverDraft.value = new Set()
  commitYieldEditHeaderFilter(colProp)
}

function isYieldEditFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getYieldEditHeaderUniqueKeys(colProp), yieldEditFilterPopoverDraft.value)
}
function toggleYieldEditFilterDraft (colProp) {
  if (isYieldEditFilterDraftAllSelected(colProp)) clearYieldEditFilterDraft(colProp)
  else selectAllYieldEditFilterDraft(colProp)
}

function clearYieldEditHeaderFilters () {
  Object.keys(yieldEditHeaderFilterAllowed).forEach(k => delete yieldEditHeaderFilterAllowed[k])
}

function applyYieldEditHeaderFiltersToIndexes (indexes) {
  const data = yieldEditTableData.value || []
  const originals = yieldEditOriginalTableData.value || []
  const editing = yieldEditEditingCell.value
  const editingColProp =
    editing?.rowIndex >= 0 && editing?.colIndex >= 0
      ? YIELD_TABLE_COLUMNS[editing.colIndex]?.prop
      : null
  return (indexes || []).filter(idx => {
    const row = data[idx]
    return Object.keys(yieldEditHeaderFilterAllowed).every(prop => {
      const allowed = yieldEditHeaderFilterAllowed[prop]
      if (!allowed || allowed.size === 0) return false
      // 正在编辑的列若参与表头筛选，应用「打开弹窗时的值」判断可见性，避免键入过程中
      // 中间态不匹配筛选集导致整行从列表消失、输入框被卸载。
      const v =
        editingColProp === prop && editing.rowIndex === idx ? originals[idx]?.[prop] : row?.[prop]
      const key = v == null || String(v).trim() === '' ? '' : normKeyPartForMatch(v)
      return allowed.has(key)
    })
  })
}

/** 失焦/结束编辑时：若该列有表头筛选，把当前格子的规范化取值并入允许集，避免改完后整行被筛掉 */
function expandYieldEditFilterToKeepRowVisible (rowIndex, colIndex) {
  const prop = YIELD_TABLE_COLUMNS[colIndex]?.prop
  if (prop == null || rowIndex < 0) return
  const allowed = yieldEditHeaderFilterAllowed[prop]
  if (!allowed || !(allowed instanceof Set) || allowed.size === 0) return
  const row = yieldEditTableData.value[rowIndex]
  if (!row) return
  const v = row[prop]
  const key = v == null || String(v).trim() === '' ? '' : normKeyPartForMatch(v)
  if (allowed.has(key)) return
  yieldEditHeaderFilterAllowed[prop] = new Set([...allowed, key])
}

const startYieldEdit = (rowIndex, colIndex) => {
  if (rowIndex < 0) return
  yieldEditEditingCell.value = { rowIndex, colIndex }
  yieldEditSelectedCell.value = { rowIndex, colIndex }
  nextTick(() => {
    const input = yieldEditCellInput.value
    if (input && (Array.isArray(input) ? input[0] : input)) {
      const el = Array.isArray(input) ? input[0] : input
      el.focus()
      el.select()
    }
  })
}

const stopYieldEdit = () => {
  const { rowIndex, colIndex } = yieldEditEditingCell.value
  if (rowIndex >= 0 && colIndex >= 0) {
    expandYieldEditFilterToKeepRowVisible(rowIndex, colIndex)
  }
  yieldEditEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const moveToYieldEditCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  const idxs = visibleYieldEditIndexes.value
  if (idxs.length === 0) return
  if (rowIndex >= yieldEditTableData.value.length) rowIndex = yieldEditTableData.value.length - 1
  if (colIndex >= YIELD_TABLE_COLUMNS.length) colIndex = YIELD_TABLE_COLUMNS.length - 1
  const targetPage = Math.floor(idxs.indexOf(rowIndex) / yieldEditPageSize.value) + 1
  if (targetPage > 0 && targetPage !== yieldEditPageNum.value) {
    yieldEditPageNum.value = targetPage
    nextTick(() => {
      stopYieldEdit()
      yieldEditSelectedCell.value = { rowIndex, colIndex }
      setTimeout(() => startYieldEdit(rowIndex, colIndex), 50)
    })
    return
  }
  stopYieldEdit()
  yieldEditSelectedCell.value = { rowIndex, colIndex }
  setTimeout(() => startYieldEdit(rowIndex, colIndex), 50)
}

const moveToNextYieldEditCell = (rowIndex, colIndex, isEnter) => {
  stopYieldEdit()
  if (isEnter) moveToYieldEditCell(rowIndex + 1, colIndex)
  else moveToYieldEditCell(rowIndex, colIndex + 1)
}

const handleYieldEditCellKeyDown = (event, rowIndex, colIndex) => {
  if (event.key === 'ArrowUp' && !event.shiftKey) { event.preventDefault(); moveToYieldEditCell(rowIndex - 1, colIndex) }
  else if (event.key === 'ArrowDown' && !event.shiftKey) { event.preventDefault(); moveToYieldEditCell(rowIndex + 1, colIndex) }
  else if (event.key === 'ArrowLeft' && !event.shiftKey) { event.preventDefault(); moveToYieldEditCell(rowIndex, colIndex - 1) }
  else if (event.key === 'ArrowRight' && !event.shiftKey) { event.preventDefault(); moveToYieldEditCell(rowIndex, colIndex + 1) }
  else if (event.key === 'Enter' && !event.shiftKey) { event.preventDefault(); moveToNextYieldEditCell(rowIndex, colIndex, true) }
  else if (event.key === 'Tab') { event.preventDefault(); moveToNextYieldEditCell(rowIndex, colIndex, false) }
  else if (event.key === 'F2' || (event.key.length === 1 && !event.ctrlKey && !event.metaKey)) {
    if (yieldEditEditingCell.value.rowIndex !== rowIndex || yieldEditEditingCell.value.colIndex !== colIndex) {
      startYieldEdit(rowIndex, colIndex)
      if (event.key.length === 1) {
        nextTick(() => {
          if (yieldEditTableData.value[rowIndex] && YIELD_TABLE_COLUMNS[colIndex]) {
            yieldEditTableData.value[rowIndex][YIELD_TABLE_COLUMNS[colIndex].prop] = event.key
          }
        })
      }
    }
  }
}

const handleYieldEditPaste = (event) => {
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  if (!text) return
  const rows = parsePasteAsRows(text)
  if (rows.length === 0) return
  const visibleIndexes = (visibleYieldEditIndexes.value || []).filter(i => i >= 0 && i < yieldEditTableData.value.length)
  const startRow = yieldEditSelectedCell.value.rowIndex
  const startCol = yieldEditSelectedCell.value.colIndex
  let maxCols = 0
  rows.forEach(row => { if (row.length > maxCols) maxCols = row.length })
  let visiblePos = visibleIndexes.indexOf(startRow)
  if (visiblePos === -1) {
    const pageOffset = (yieldEditPageNum.value - 1) * yieldEditPageSize.value
    visiblePos = pageOffset < visibleIndexes.length ? pageOffset : 0
  }
  const pasteTouchedCells = []
  rows.forEach((rowCells, lineIndex) => {
    const visIndex = visiblePos + lineIndex
    if (visIndex < 0 || visIndex >= visibleIndexes.length) return
    const rowIndex = visibleIndexes[visIndex]
    if (rowIndex >= 0 && rowIndex < yieldEditTableData.value.length) {
      rowCells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        if (colIndex >= 0 && colIndex < YIELD_TABLE_COLUMNS.length) {
          yieldEditTableData.value[rowIndex][YIELD_TABLE_COLUMNS[colIndex].prop] = String(cell).replace(/\n/g, ' ')
          pasteTouchedCells.push({ rowIndex, colIndex })
        }
      })
    }
  })
  const seenPaste = new Set()
  pasteTouchedCells.forEach(({ rowIndex, colIndex }) => {
    const k = `${rowIndex},${colIndex}`
    if (seenPaste.has(k)) return
    seenPaste.add(k)
    expandYieldEditFilterToKeepRowVisible(rowIndex, colIndex)
  })
  ElMessage.success(`已粘贴 ${rows.length} 行 × ${maxCols} 列数据`)
}

const handleYieldEditKeyDown = (event) => {
  if (event.key === 'Delete' && yieldEditSelectedCell.value.rowIndex >= 0) {
    const r = yieldEditSelectedCell.value.rowIndex
    const c = yieldEditSelectedCell.value.colIndex
    const row = yieldEditTableData.value[r]
    if (row && YIELD_TABLE_COLUMNS[c]) {
      row[YIELD_TABLE_COLUMNS[c].prop] = ''
      expandYieldEditFilterToKeepRowVisible(r, c)
    }
  }
}

const handleYieldEditPageSizeChange = (val) => {
  yieldEditPageSize.value = val
  yieldEditPageNum.value = 1
  yieldEditSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  yieldEditEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleYieldEditPageChange = (val) => {
  yieldEditPageNum.value = val
  const firstVisibleIndex = (val - 1) * yieldEditPageSize.value
  const indexes = visibleYieldEditIndexes.value
  const realRowIndex = indexes[firstVisibleIndex] ?? indexes[0] ?? 0
  yieldEditSelectedCell.value = { rowIndex: realRowIndex, colIndex: 0 }
  yieldEditEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const confirmYieldEditSave = async () => {
  const year = String(getPrimaryYear() || '')
  if (!year) {
    ElMessage.warning('请先选择年份')
    return
  }
  const currentRows = (yieldEditTableData.value || []).map(buildYieldEditableRow)
  const originalRows = yieldEditOriginalTableData.value || []
  const changedRows = []
  currentRows.forEach((row, idx) => {
    const old = originalRows[idx] || {}
    const changed = YIELD_TABLE_COLUMNS.some(col => (row[col.prop] || '') !== (old[col.prop] || ''))
    if (changed) changedRows.push(row)
  })
  if (changedRows.length === 0) {
    ElMessage.warning('未检测到修改内容，无需保存')
    return
  }
  const missingId = changedRows.find(r => !r.id)
  if (missingId) {
    ElMessage.error('检测到部分修改行缺少 id，无法保存，请刷新后重试')
    return
  }
  if (changedRows.length > 50) {
    try {
      await ElMessageBox.confirm(`检测到将修改 ${changedRows.length} 行，是否继续？`, '修改确认', {
        confirmButtonText: '继续保存',
        cancelButtonText: '取消',
        type: 'warning'
      })
    } catch {
      return
    }
  }
  isYieldEditingSave.value = true
  try {
    const res = await updateDemandPlanYieldData(changedRows, year)
    await recalculateDetailByYieldChange(year)
    const d = res?.data ?? res
    const updated = d?.updateCount ?? 0
    const fail = d?.failCount ?? 0
    ElMessage.success(`修改成功：提交 ${changedRows.length} 行，实际更新 ${updated} 行${fail > 0 ? `，失败 ${fail} 行` : ''}，已触发投产明细重算`)
    closeYieldEditDialog()
    if (yieldManageDialogVisible.value) yieldManageDialogVisible.value = false
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isYieldEditingSave.value = false
  }
}

const getYieldImportActualRowIndex = (rowIndex) => {
  return (yieldImportPageNum.value - 1) * yieldImportPageSize.value + rowIndex
}

const startYieldImportEdit = (rowIndex, colIndex, prop) => {
  yieldImportEditingCell.value = { rowIndex, colIndex }
  yieldImportSelectedCell.value = { rowIndex, colIndex }
  nextTick(() => {
    const input = yieldImportCellInput.value
    if (input && (Array.isArray(input) ? input[0] : input)) (Array.isArray(input) ? input[0] : input).focus()
  })
}

const stopYieldImportEdit = () => {
  yieldImportEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const moveToYieldImportCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= yieldImportTableData.value.length) {
    const newRow = {}
    YIELD_TABLE_COLUMNS.forEach(col => { newRow[col.prop] = '' })
    yieldImportTableData.value.push(newRow)
  }
  if (colIndex >= YIELD_TABLE_COLUMNS.length) colIndex = YIELD_TABLE_COLUMNS.length - 1
  const targetPage = Math.floor(rowIndex / yieldImportPageSize.value) + 1
  if (targetPage !== yieldImportPageNum.value) {
    yieldImportPageNum.value = targetPage
    nextTick(() => {
      stopYieldImportEdit()
      yieldImportSelectedCell.value = { rowIndex, colIndex }
      setTimeout(() => startYieldImportEdit(rowIndex, colIndex, YIELD_TABLE_COLUMNS[colIndex].prop), 50)
    })
    return
  }
  stopYieldImportEdit()
  yieldImportSelectedCell.value = { rowIndex, colIndex }
  setTimeout(() => startYieldImportEdit(rowIndex, colIndex, YIELD_TABLE_COLUMNS[colIndex].prop), 50)
}

const moveToYieldImportNextCell = (rowIndex, colIndex, isEnter) => {
  stopYieldImportEdit()
  if (isEnter) moveToYieldImportCell(rowIndex + 1, colIndex)
  else moveToYieldImportCell(rowIndex, colIndex + 1)
}

const handleYieldImportCellKeyDown = (event, rowIndex, colIndex) => {
  if (event.key === 'ArrowUp' && !event.shiftKey) { event.preventDefault(); moveToYieldImportCell(rowIndex - 1, colIndex) }
  else if (event.key === 'ArrowDown' && !event.shiftKey) { event.preventDefault(); moveToYieldImportCell(rowIndex + 1, colIndex) }
  else if (event.key === 'ArrowLeft' && !event.shiftKey) { event.preventDefault(); moveToYieldImportCell(rowIndex, colIndex - 1) }
  else if (event.key === 'ArrowRight' && !event.shiftKey) { event.preventDefault(); moveToYieldImportCell(rowIndex, colIndex + 1) }
  else if (event.key === 'Enter' && !event.shiftKey) { event.preventDefault(); moveToYieldImportNextCell(rowIndex, colIndex, true) }
  else if (event.key === 'Tab') { event.preventDefault(); moveToYieldImportNextCell(rowIndex, colIndex, false) }
  else if (event.key === 'F2' || (event.key.length === 1 && !event.ctrlKey && !event.metaKey)) {
    if (yieldImportEditingCell.value.rowIndex !== rowIndex || yieldImportEditingCell.value.colIndex !== colIndex) {
      startYieldImportEdit(rowIndex, colIndex, YIELD_TABLE_COLUMNS[colIndex].prop)
      if (event.key.length === 1) nextTick(() => { if (yieldImportTableData.value[rowIndex] && YIELD_TABLE_COLUMNS[colIndex]) yieldImportTableData.value[rowIndex][YIELD_TABLE_COLUMNS[colIndex].prop] = event.key })
    }
  }
}

const insertYieldImportRowAbove = (rowIndex) => {
  const newRow = {}
  YIELD_TABLE_COLUMNS.forEach(col => { newRow[col.prop] = '' })
  yieldImportTableData.value.splice(rowIndex, 0, newRow)
  yieldImportSelectedCell.value = { rowIndex, colIndex: 0 }
  ElMessage.success('已在上方插入一行')
}

const deleteYieldImportRow = (rowIndex) => {
  if (yieldImportTableData.value.length <= 1) { ElMessage.warning('至少需要保留一行数据'); return }
  yieldImportTableData.value.splice(rowIndex, 1)
  if (yieldImportSelectedCell.value.rowIndex >= yieldImportTableData.value.length) yieldImportSelectedCell.value.rowIndex = Math.max(0, yieldImportTableData.value.length - 1)
  if (yieldImportEditingCell.value.rowIndex >= yieldImportTableData.value.length) yieldImportEditingCell.value = { rowIndex: -1, colIndex: -1 }
  ElMessage.success('已删除该行')
}

const handleYieldImportPaste = (event) => {
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  if (!text) return
  const rows = parsePasteAsRows(text)
  if (rows.length === 0) return
  const startRow = yieldImportSelectedCell.value.rowIndex
  const startCol = yieldImportSelectedCell.value.colIndex
  let maxCols = 0
  rows.forEach(row => { if (row.length > maxCols) maxCols = row.length })
  const requiredRows = startRow + rows.length
  while (yieldImportTableData.value.length < requiredRows) {
    const newRow = {}
    YIELD_TABLE_COLUMNS.forEach(col => { newRow[col.prop] = '' })
    yieldImportTableData.value.push(newRow)
  }
  rows.forEach((rowCells, lineIndex) => {
    const rowIndex = startRow + lineIndex
    if (rowIndex >= 0 && rowIndex < yieldImportTableData.value.length) {
      rowCells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        if (colIndex >= 0 && colIndex < YIELD_TABLE_COLUMNS.length) {
          const val = String(cell).replace(/\n/g, ' ')
          yieldImportTableData.value[rowIndex][YIELD_TABLE_COLUMNS[colIndex].prop] = val
        }
      })
    }
  })
  const startRowPage = Math.floor(startRow / yieldImportPageSize.value) + 1
  if (startRowPage !== yieldImportPageNum.value) yieldImportPageNum.value = startRowPage
  ElMessage.success(`已粘贴 ${rows.length} 行 × ${maxCols} 列数据`)
}

const handleYieldImportKeyDown = (event) => {
  if (event.key === 'Delete' && yieldImportSelectedCell.value.rowIndex >= 0) {
    const row = yieldImportTableData.value[yieldImportSelectedCell.value.rowIndex]
    if (row && YIELD_TABLE_COLUMNS[yieldImportSelectedCell.value.colIndex]) {
      row[YIELD_TABLE_COLUMNS[yieldImportSelectedCell.value.colIndex].prop] = ''
    }
  }
}

const handleYieldImportPageSizeChange = (val) => {
  yieldImportPageSize.value = val
  yieldImportPageNum.value = 1
  yieldImportSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  yieldImportEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleYieldImportPageChange = (val) => {
  yieldImportPageNum.value = val
  const firstRowIndex = (val - 1) * yieldImportPageSize.value
  yieldImportSelectedCell.value = { rowIndex: firstRowIndex, colIndex: 0 }
  yieldImportEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const confirmYieldAdd = async () => {
  const validData = yieldImportTableData.value.filter(row =>
    YIELD_TABLE_COLUMNS.some(col => {
      const v = row[col.prop]
      return v !== '' && v != null && v !== undefined
    })
  )
  if (validData.length === 0) {
    ElMessage.warning('请至少填写一行有效数据')
    return
  }
  const year = String(getPrimaryYear() || new Date().getFullYear())
  const dataToSave = validData.map(row => {
    const o = {}
    YIELD_TABLE_COLUMNS.forEach(col => {
      o[col.prop] = row[col.prop] !== null && row[col.prop] !== undefined ? String(row[col.prop]) : ''
    })
    return o
  })
  isYieldImporting.value = true
  try {
    const res = await saveDemandPlanYieldData(dataToSave, year)
    await recalculateDetailByYieldChange(year)
    const d = res?.data ?? res
    const inserted = d?.insertCount ?? 0
    ElMessage.success(`已保存：新增 ${inserted} 条良率数据，已触发投产明细重算`)
    closeYieldAddDialog()
    yieldAddDialogVisible.value = false
    if (yieldManageDialogVisible.value) yieldManageDialogVisible.value = false
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isYieldImporting.value = false
  }
}

const yieldSelectedRows = ref([])
const handleYieldSelectionChange = (rows) => {
  yieldSelectedRows.value = rows || []
}
const handleYieldPageChange = (page) => { yieldPageNum.value = page }
const handleYieldPageSizeChange = (size) => { yieldPageSize.value = size; yieldPageNum.value = 1 }

/** 与后端按 sheet 名匹配：模板中工作表名称需与下列之一一致（含空格/全角差异时会 trim 后匹配） */
const EXPORT_TEMPLATE_SHEET_NAMES = Object.freeze([
  '投产明细',
  'Beta~Ramp项目',
  '投产汇总-周',
  '项目投产汇总-月度',
  '总结',
  '良率'
])

/** 导出：序列化各 Tab 切片器 / 表头筛选 / 排序，供后端与页面同口径过滤 */
function serializeSlicerSelections (fields, selections) {
  const o = {}
  for (const { key } of fields) {
    const set = selections[key]
    o[key] = set ? Array.from(set) : []
  }
  return o
}
function serializeHeaderFilterAllowed (reactiveObj) {
  const out = {}
  if (!reactiveObj) return out
  for (const k of Object.keys(reactiveObj)) {
    const v = reactiveObj[k]
    if (v && v.size > 0) out[k] = Array.from(v)
  }
  return out
}
function buildExportFiltersPayload () {
  return {
    filterConditions: (filterConditions.value || []).filter(f => f.column && f.keyword && String(f.keyword).trim()).map(f => ({ column: f.column, keyword: String(f.keyword).trim() })),
    detailSlicers: serializeSlicerSelections(DETAIL_SLICER_FIELDS, detailSlicerSelections),
    betaRampSlicers: serializeSlicerSelections(BETA_RAMP_SLICER_FIELDS, betaRampSlicerSelections),
    weeklySlicers: serializeSlicerSelections(WEEKLY_SLICER_FIELDS, weeklySlicerSelections),
    monthlySlicers: serializeSlicerSelections(MONTHLY_SLICER_FIELDS, monthlySlicerSelections),
    yieldSlicers: serializeSlicerSelections(YIELD_SLICER_FIELDS, yieldSlicerSelections),
    detailHeaderFilters: serializeHeaderFilterAllowed(detailHeaderFilterAllowed),
    betaRampHeaderFilters: serializeHeaderFilterAllowed(betaRampHeaderFilterAllowed),
    summaryHeaderFilters: serializeHeaderFilterAllowed(summaryHeaderFilterAllowed),
    summaryMonthlyHeaderFilters: serializeHeaderFilterAllowed(summaryMonthlyHeaderFilterAllowed),
    summaryIrrelevantHeaderFilters: serializeHeaderFilterAllowed(summaryIrrelevantHeaderFilterAllowed),
    yieldHeaderFilters: serializeHeaderFilterAllowed(yieldHeaderFilterAllowed),
    tabSortRules: {
      detail: [...(tabSortRules.detail || [])],
      betaRamp: [...(tabSortRules.betaRamp || [])],
      summary: [...(tabSortRules.summary || [])],
      summaryMonthly: [...(tabSortRules.summaryMonthly || [])],
      summaryIrrelevant: [...(tabSortRules.summaryIrrelevant || [])],
      yield: [...(tabSortRules.yield || [])]
    }
  }
}

/** 模板填充：第 10 行表头、第 11 行起数据；投产明细/Beta 周列底色与页面一致 */
function attachExportCellBgForRow (row, sheetName, columns) {
  const out = { ...row }
  const bg = {}
  if (sheetName !== '投产明细' && sheetName !== 'Beta~Ramp项目') {
    out.__cellBg = bg
    return out
  }
  for (const col of columns) {
    const p = col.prop
    if (!p || !CHANGE_DATA_DATE_LABELS.includes(p)) continue
    const color = getDemandPlanWeeklyCellBg(row, p)
    if (color) bg[p] = color
  }
  out.__cellBg = bg
  return out
}

const EXPORT_SCOPE = {
  ALL: 'all',
  DETAIL_FILTERED: 'detailFiltered'
}
const EXPORT_MODE = {
  ALL: 'all',
  FILTERED: 'filtered',
  NODE: 'node'
}
const exportModeDialogVisible = ref(false)
const exportModeCutoffTime = ref(null)
const exportModeFromLog = ref(false)
const exportModeMonthRange = ref(getDefaultMonthRange(nowDate))
const exportNodeMonthRange = ref(null)

const openExportModeDialog = ({ cutoffTime = null, fromLog = false } = {}) => {
  exportModeCutoffTime.value = cutoffTime
  exportModeFromLog.value = !!fromLog
  exportModeMonthRange.value = Array.isArray(queryYear.value) && queryYear.value.length === 2
    ? [...queryYear.value]
    : getDefaultMonthRange(new Date())
  exportModeDialogVisible.value = true
}

const closeExportModeDialog = () => {
  exportModeDialogVisible.value = false
}

const handleExportModeSelect = async (mode) => {
  const cutoffTime = exportModeCutoffTime.value
  const monthRange = Array.isArray(exportModeMonthRange.value) ? [...exportModeMonthRange.value] : null
  closeExportModeDialog()
  if (mode === EXPORT_MODE.ALL) {
    await doExportDemandPlan(EXPORT_SCOPE.ALL, cutoffTime, monthRange)
    return
  }
  if (mode === EXPORT_MODE.FILTERED) {
    await doExportDemandPlan(EXPORT_SCOPE.DETAIL_FILTERED, cutoffTime, monthRange)
    return
  }
  if (mode === EXPORT_MODE.NODE && !exportModeFromLog.value) {
    await openChangeDataLogDialog(monthRange)
  }
}

const exportCutoffFromLog = async (cutoffTime) => {
  const monthRange = Array.isArray(exportNodeMonthRange.value) ? [...exportNodeMonthRange.value] : null
  await doExportDemandPlan(EXPORT_SCOPE.ALL, cutoffTime, monthRange)
}

// 导出：后端 POI 新建工作簿与各 Sheet，首行表头、第二行起数据
const exportCurrentTabData = async () => {
  openExportModeDialog()
}

const normalizeMonthRangeInput = (rangeValue) => {
  if (Array.isArray(rangeValue) && rangeValue.length === 2) {
    const a = normalizeYearMonthValue(rangeValue[0])
    const b = normalizeYearMonthValue(rangeValue[1])
    if (!a || !b) return [null, null]
    return compareYearMonth(a, b) <= 0 ? [a, b] : [b, a]
  }
  const one = normalizeYearMonthValue(rangeValue)
  return one ? [one, one] : [null, null]
}

const doExportDemandPlan = async (exportScope, cutoffTime = null, monthRange = null) => {
  const [startMonthObj, endMonthObj] = normalizeMonthRangeInput(monthRange ?? queryYear.value)
  if (!startMonthObj || !endMonthObj) {
    ElMessage.warning('请先选择月份范围')
    return
  }
  const years = []
  for (let y = startMonthObj.year; y <= endMonthObj.year; y++) years.push(y)
  if (!years.length) {
    ElMessage.warning('请先选择月份范围')
    return
  }
  const yearText = `${startMonthObj.year}-${endMonthObj.year}`
  const startYear = startMonthObj.year
  const endYear = endMonthObj.year
  const startMonth = startMonthObj ? formatYm(startMonthObj.year, startMonthObj.month) : null
  const endMonth = endMonthObj ? formatYm(endMonthObj.year, endMonthObj.month) : null
  const loading = ElLoading.service({ lock: true, text: '正在导出...', background: 'rgba(0, 0, 0, 0.7)' })
  try {
    const payload = {
      year: yearText,
      startYear,
      endYear,
      startMonth,
      endMonth,
      exportFilters: buildExportFiltersPayload(),
      exportScope,
      cutoffTime
    }
    // 按投产明细筛选导出：把页面当前基础明细（含前端已重算值）传给后端，避免前后口径不一致
    if (exportScope === EXPORT_SCOPE.DETAIL_FILTERED && !cutoffTime) {
      payload.baseRows = JSON.parse(JSON.stringify(getFilteredData()))
    }
    await exportDemandPlanStyled(payload)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败: ' + (e.message || '未知错误'))
  } finally {
    loading.close()
  }
}

// ========== 上传模板 ==========
const templateDialogVisible = ref(false)
const templateUploading = ref(false)
const templateListLoading = ref(false)
const latestTemplateFile = ref(null)

const openTemplateDialog = async () => {
  templateDialogVisible.value = true
  await loadLatestTemplateFile()
}
const closeTemplateDialog = () => {
  templateDialogVisible.value = false
}
const loadLatestTemplateFile = async (useMask = true) => {
  if (useMask) return withDemandPlanMask(() => loadLatestTemplateFile(false))
  templateListLoading.value = true
  try {
    const list = await getExcelFileList({ category: DEMAND_PLAN_EXPORT_TEMPLATE_CATEGORY })
    const arr = Array.isArray(list) ? [...list] : []
    arr.sort((a, b) => Number(b?.id || 0) - Number(a?.id || 0))
    // 同一分类下仅取最新一条（多次上传产生多条记录时仍取 id 最大）
    latestTemplateFile.value = arr[0] || null
  } catch (e) {
    latestTemplateFile.value = null
    ElMessage.error('加载模板信息失败: ' + (e?.message || '未知错误'))
  } finally {
    templateListLoading.value = false
  }
}
const handleTemplateFileChange = async (uploadFile) => {
  const file = uploadFile?.raw
  if (!file) return
  templateUploading.value = true
  try {
    await uploadExcelTemplate(file)
    await loadLatestTemplateFile()
    ElMessage.success('模板已上传并覆盖为最新版本')
  } catch (e) {
    ElMessage.error('模板上传失败: ' + (e?.message || e?.response?.data?.message || '未知错误'))
  } finally {
    templateUploading.value = false
  }
}
const exportTemplateFile = async () => {
  if (!latestTemplateFile.value?.id) {
    ElMessage.warning('暂无已上传的导出模板，请先「选择并上传模板」。')
    return
  }
  try {
    await downloadExcelTemplate(latestTemplateFile.value.id)
    ElMessage.success('已下载当前导出模板（含切片器布局与第 1～10 行区域）')
  } catch (e) {
    ElMessage.error('模板导出失败: ' + (e?.message || '未知错误'))
  }
}

// ========== 导入项目 ==========
const importEntryDialogVisible = ref(false)
const importProjectDialogVisible = ref(false)
const importProjectMode = ref('import') // import | change
const isImporting = ref(false)
const importTableData = ref([])
// 前端集成后的导入数据集（确认导入时生成，暂不保存到后台）
const importMergedData = ref([])
const importProjectOriginalData = ref([])
const importFilterColumns = importColumns.map(c => ({ prop: c.prop, label: c.label }))
const importFilterConditions = ref([{ column: '', keyword: '' }])
const importHeaderFilterAllowed = reactive({})
const importFilterPopoverDraft = ref(new Set())
const importFilterPopoverProp = ref('')
const importFilterSearch = ref('')
const importFilterPopoverRefs = ref({})

function setImportFilterPopoverRef (prop, el) {
  if (el) importFilterPopoverRefs.value[prop] = el
  else delete importFilterPopoverRefs.value[prop]
}

const importShowModifiedOnly = ref(false)
const importPageNum = ref(1)
const importPageSize = ref(500)
const maxHistorySize = 15
const importUndoStack = ref([])
const importRedoStack = ref([])
const importEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const importSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const importCurrentCell = ref('')
const importCellInput = ref(null)
const importTableWrapper = ref(null)
// 是否已执行过“合并”（用于确认导入前的拦截）
const hasMergedImport = ref(false)

// ========== 变更数据弹窗 ==========
const changeDataDialogVisible = ref(false)
const changeDataPcSelectDialogVisible = ref(false)
const changeDataPcCandidate = ref('')
const changeDataSelectedPc = ref('')
const isRefreshingChangeData = ref(false)
const isSubmittingChangeData = ref(false)
const changeDataColumns = ref([]) // 列定义，与 changeDataDialogColumns 一致
const changeDataTableData = ref([])
const changeDataMonthRange = ref([])
// 保存打开弹窗/填充默认数据时的“原始快照”，用于提交前对比
const changeDataOriginalData = ref([])
/** 弹窗会话内按行稳定键缓存编辑（切换月份范围后回填，关闭弹窗时清空） */
const changeDataSessionEditCache = new Map()
const changeDataShowModifiedOnly = ref(false)
const changeDataPageNum = ref(1)
const changeDataPageSize = ref(500)
const changeDataEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const changeDataSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
/** 矩形选区锚点（Shift+点击/方向键扩展时固定不动，焦点在 changeDataSelectedCell） */
const changeDataRangeAnchor = ref({ rowIndex: 0, colIndex: 0 })
/** 左键按住拖拽选区中（mousedown 起、mouseup 止） */
const changeDataMouseSelecting = ref(false)
/** 本次按下后是否已拖过到其他格（用于区分单击进入编辑） */
const changeDataDragMoved = ref(false)
/** 拖拽选区时最近一次指针位置（用于边缘自动滚动） */
const changeDataLastDragClient = ref({ x: 0, y: 0 })
let changeDataAutoScrollRafId = null
const changeDataEditingProp = ref('')
const changeDataEditingInitialValue = ref('')
const changeDataEditingSnapshot = ref(null)
const changeDataCellInput = ref(null)
const changeDataTableWrapper = ref(null)
const changeDataUndoStack = ref([])
const changeDataRedoStack = ref([])
const changeDataMaxHistorySize = 15
const changeDataContextMenu = ref({ visible: false, x: 0, y: 0 })
watch(changeDataDialogVisible, (visible) => {
  if (!visible) changeDataContextMenu.value = { visible: false, x: 0, y: 0 }
})
const changeDataExpiredLockEnabled = ref(true)
const getTodayStart = () => {
  const now = new Date()
  return new Date(now.getFullYear(), now.getMonth(), now.getDate())
}
/** 变更数据「过期」截止：在「周锚点 ≤ 今天零点」基础上再往前一周（自然日减 7 天，非滚动 168 小时） */
const getChangeDataExpiredCutoffStart = () => {
  const t = getTodayStart()
  return new Date(t.getFullYear(), t.getMonth(), t.getDate() - 7)
}
const isChangeDataExpiredWeekLabel = (label) => {
  const d = parseWeekLabelToDate(label)
  if (!d) return false
  return d <= getChangeDataExpiredCutoffStart()
}
const isChangeDataWeekPropEditable = (prop) => {
  if (!isWeeklyPeriodLabel(prop)) return false
  if (!changeDataExpiredLockEnabled.value) return true
  return !isChangeDataExpiredWeekLabel(prop)
}
const toggleChangeDataExpiredLock = () => {
  changeDataExpiredLockEnabled.value = !changeDataExpiredLockEnabled.value
  stopChangeDataEdit()
  ElMessage.success(changeDataExpiredLockEnabled.value ? '已锁定过期周数据（周锚点≤今天零点再往前一周不可修改）' : '已取消锁定过期周数据')
}
const CHANGE_DATA_HIDEABLE_PROPS = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程', '制程周期', 'Item']
const changeDataHiddenColumns = ref(loadStoredColumnWidths(CHANGE_DATA_HIDDEN_COLUMNS_STORAGE_KEY))
const isChangeDataColumnVisible = (prop) => !(CHANGE_DATA_HIDEABLE_PROPS.includes(prop) && !!changeDataHiddenColumns.value?.[prop])
const changeDataVisibleColumns = computed(() => (changeDataColumns.value || []).filter(c => isChangeDataColumnVisible(c?.prop)))
const changeDataHideableColumns = computed(() => (changeDataColumns.value || []).filter(c => CHANGE_DATA_HIDEABLE_PROPS.includes(c?.prop)))
const setChangeDataColumnVisible = (prop, visible) => {
  if (!prop || !CHANGE_DATA_HIDEABLE_PROPS.includes(prop)) return
  if (visible) delete changeDataHiddenColumns.value[prop]
  else changeDataHiddenColumns.value[prop] = true
  persistColumnWidths(CHANGE_DATA_HIDDEN_COLUMNS_STORAGE_KEY, changeDataHiddenColumns.value)
}
const changeDataPcOptions = computed(() => {
  const opts = detailSlicerOptions.value?.PC
  return Array.isArray(opts) ? opts : []
})
const isWeeklyPeriodLabel = isDemandPlanWeekAnchorProp
const getChangeDataWeekLabels = () => {
  const cols = changeDataColumns.value?.length ? changeDataColumns.value : changeDataDialogColumns
  return (cols || []).map(c => c?.prop).filter(isWeeklyPeriodLabel)
}
/** 变更数据弹窗当前「可见」月份范围（与表头周列一致）；无选择时回落到主筛选月份 */
const getChangeDataDialogVisibleMonthRange = () => {
  if (Array.isArray(changeDataMonthRange.value) && changeDataMonthRange.value.length === 2) {
    const a = normalizeYearMonthValue(changeDataMonthRange.value[0])
    const b = normalizeYearMonthValue(changeDataMonthRange.value[1])
    if (a && b) return compareYearMonth(a, b) <= 0 ? [a, b] : [b, a]
  }
  return getSelectedMonthRange()
}
/** 相对可见范围前后各多取 N 个月周锚点，仅作公式/良率上下文，不在表头展示 */
const CHANGE_DATA_FORMULA_CONTEXT_BUFFER_MONTHS = 3
const shiftYearMonthByMonths = (ym, deltaMonths) => {
  if (!ym || !Number.isFinite(ym.year) || !Number.isFinite(ym.month)) return null
  const d = new Date(ym.year, ym.month - 1 + deltaMonths, 1)
  return { year: d.getFullYear(), month: d.getMonth() + 1 }
}
const getChangeDataFormulaBufferWeekLabels = () => {
  const [startMonth, endMonth] = getChangeDataDialogVisibleMonthRange()
  if (!startMonth || !endMonth) return []
  const bufStart = shiftYearMonthByMonths(startMonth, -CHANGE_DATA_FORMULA_CONTEXT_BUFFER_MONTHS)
  const bufEnd = shiftYearMonthByMonths(endMonth, CHANGE_DATA_FORMULA_CONTEXT_BUFFER_MONTHS)
  if (!bufStart || !bufEnd) return []
  return buildWeeklyLabelsByMonthRange(bufStart, bufEnd)
}
/** 良率行补齐与公式轴一致的周键，避免偏移周落在弹窗可见范围外时读不到良率 */
function augmentYieldRowsWithFormulaBufferWeeks (yieldRows) {
  const labels = getChangeDataFormulaBufferWeekLabels()
  if (!labels.length) return yieldRows || []
  return (yieldRows || []).map((row) => {
    const o = { ...row }
    labels.forEach((k) => {
      if (Object.prototype.hasOwnProperty.call(o, k) && o[k] != null && String(o[k]).trim() !== '') return
      const v = row?.[k]
      o[k] = v != null && v !== '' ? String(v) : ''
    })
    return o
  })
}

const rebuildChangeDataDialogColumnsByMonthRange = () => {
  const [startMonth, endMonth] = getChangeDataDialogVisibleMonthRange()
  const weekLabels = buildWeeklyLabelsByMonthRange(startMonth, endMonth)
  const fixedChangeCols = [
    { prop: 'PC', label: 'PC', width: 72, align: 'center' },
    { prop: '产品组', label: '产品组', width: 70, align: 'center' },
    { prop: 'PM', label: 'PM', width: 64, align: 'center' },
    { prop: '项目名称', label: '项目名称', width: 80, align: 'center' },
    { prop: '项目代码', label: '项目代码', width: 80, align: 'center' },
    { prop: '厂区', label: '厂区', width: 72, align: 'center' },
    { prop: '线别', label: '线别', width: 72, align: 'center' },
    { prop: '制程', label: '制程', width: 80, align: 'center' },
    { prop: '制程周期', label: '制程周期', width: 72, align: 'center' },
    { prop: 'Item', label: 'Item', width: 80, align: 'center' }
  ]
  changeDataDialogColumns.splice(0, changeDataDialogColumns.length, ...fixedChangeCols)
  changeDataDialogColumns.push(...weekLabels.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 70, align: 'center' })))
  changeDataColumns.value = [...changeDataDialogColumns]
}
const onChangeDataMonthRangeChange = async () => {
  if (!changeDataDialogVisible.value) return
  rebuildChangeDataDialogColumnsByMonthRange()
  const [startYear, endYear] = getSelectedYearRange()
  if (startYear == null || endYear == null) {
    ElMessage.warning('请先选择月份范围')
    return
  }
  isRefreshingChangeData.value = true
  try {
    const planResponse = await getDemandPlanChangeDialogData(startYear, endYear, null, changeDataSelectedPc.value || null)
    const { rows, yieldRows } = parseChangeDataDialogQueryResponse(planResponse)
    yieldTableData.value = augmentYieldRowsWithFormulaBufferWeeks(Array.isArray(yieldRows) ? yieldRows : [])
    yieldPageNum.value = 1
    fillChangeDataWithDefaultData(changeDataSelectedPc.value, rows, {
      preserveFilters: true,
      preserveModifiedOnly: true,
      preserveSessionEdits: true,
      skipSuccessMessage: true
    })
  } catch (e) {
    ElMessage.error('加载变更数据失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isRefreshingChangeData.value = false
  }
}

// ========== 变更数据修改记录（日志）==========
const changeDataLogDialogVisible = ref(false)
const changeDataLogList = ref([])
const changeDataLogLoading = ref(false)
const changeDataLogTotal = ref(0)
const changeDataLogPageNum = ref(1)
const changeDataLogPageSize = ref(500)
const changeDataLogTimeStart = ref(null)
const changeDataLogTimeEnd = ref(null)
const changeDataLogDetailDialogVisible = ref(false)
const changeDataLogDetail = ref(null)
const changeDataLogDetailRows = ref([])
const changeDataRestorePreviewDialogVisible = ref(false)
const changeDataRestorePreview = ref(null)
const changeDataRestorePreviewRows = ref([])
const changeDataRestoreTargetLogId = ref(null)
const _yieldMatchDebugOnce = new Set()

// ========== 调试：打印“投产明细 key / 良率 key”（便于复制排查）==========
function debugPrintYieldAndDetailKeys({ year, detailRows }) {
  try {
    const y = year != null ? year.toString() : ''
    const normKeyPart = normKeyPartForMatch
    const yieldKeys = (yieldTableData.value || [])
      .map(r => buildYieldMatchKey(r))
      .filter(Boolean)
    const yieldKeySet = new Set(yieldKeys)
    const yieldRowByKey = new Map()
    ;(yieldTableData.value || []).forEach(r => {
      const k = buildYieldMatchKey(r)
      if (k && !yieldRowByKey.has(k)) yieldRowByKey.set(k, r)
    })

    const detailKeys = (detailRows || [])
      .filter(r => normKeyPart(r?.Item) === 'Plan Output' || normKeyPart(r?.Item) === 'Plan Input' || normKeyPart(r?.Item) === 'Real Input')
      .map(r => ({
        item: normKeyPart(r.Item),
        key: buildYieldMatchKey(r)
      }))
      .filter(x => x.key)

    console.warn('[demandPlan][debug] year=', y)
    console.warn('[demandPlan][debug] detail keys (Item\\tkey\\tFOUND) ↓\\n' + detailKeys.map(x => `${x.item}\t${x.key}\tFOUND=${yieldKeySet.has(x.key)}`).join('\n'))
    console.warn('[demandPlan][debug] yield keys (one per line) ↓\\n' + yieldKeys.join('\n'))

    // 进一步诊断：对本次提交涉及的 Plan Output，打印前几周的偏移来源与良率乘法链路
    const keyColsAll = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程']
    const groupMap = new Map()
    ;(detailRows || []).forEach(r => {
      const k = keyColsAll.map(c => normKeyPart(r?.[c])).join('\t')
      if (!k) return
      if (!groupMap.has(k)) groupMap.set(k, [])
      groupMap.get(k).push(r)
    })
    const dateLabels = CHANGE_DATA_DATE_LABELS || []
    groupMap.forEach(groupRows => {
      const planInputRow = groupRows.find(r => normKeyPart(r?.Item) === 'Plan Input')
      const realInputRow = groupRows.find(r => normKeyPart(r?.Item) === 'Real Input')
      const planOutputRow = groupRows.find(r => normKeyPart(r?.Item) === 'Plan Output')
      if (!planOutputRow) return
      const yieldKey = buildYieldMatchKey(planOutputRow)
      const yRow = yieldRowByKey.get(yieldKey)
      const cycle = parseInt(normKeyPart(planOutputRow['制程周期'] ?? planInputRow?.['制程周期'] ?? realInputRow?.['制程周期'] ?? ''), 10)
      const yieldWeekPairs = []
      if (yRow) {
        ;(CHANGE_DATA_DATE_LABELS || []).forEach(w => {
          const v = yRow[w]
          if (v != null && String(v).trim() !== '') {
            yieldWeekPairs.push(`${w}=${String(v).trim()}`)
          }
        })
      }
      const preview = []
      for (let i = 0; i < Math.min(8, dateLabels.length); i++) {
        const outLabel = dateLabels[i]
        const srcIndex = i + (Number.isFinite(cycle) ? cycle : 0)
        const srcLabel = srcIndex >= 0 && srcIndex < dateLabels.length ? dateLabels[srcIndex] : ''
        const realVal = realInputRow ? realInputRow[srcLabel] : ''
        const planVal = planInputRow ? planInputRow[srcLabel] : ''
        const hasReal = realVal != null && String(realVal).trim() !== ''
        const baseVal = hasReal ? realVal : planVal
        const yVal = yRow ? yRow[outLabel] : ''
        preview.push(`${outLabel}<- ${srcLabel} | base=${baseVal} (from ${hasReal ? 'Real' : 'Plan'}) | yield=${yVal}`)
      }
      console.warn('[demandPlan][debug] yield row weeks', {
        yieldKey,
        weekValues: yieldWeekPairs.join('\n') || '(all empty)'
      })
      console.warn('[demandPlan][debug] Plan Output calc preview', { yieldKey, cycle, preview: preview.join('\n') })
    })
  } catch (e) {
    console.warn('[demandPlan][debug] print keys failed', e)
  }
}

// 允许直接在控制台调用：window.__demandPlanDebug.printYieldKeys()
try {
  if (typeof window !== 'undefined') {
    window.__demandPlanDebug = window.__demandPlanDebug || {}
    window.__demandPlanDebug.printYieldKeys = (year) => {
      debugPrintYieldAndDetailKeys({ year: year ?? queryYear.value, detailRows: [] })
    }
  }
} catch {}

const changeDataHeaderFilterAllowed = reactive({})
const changeDataFilterPopoverDraft = ref(new Set())
const changeDataFilterPopoverProp = ref('')
const changeDataFilterSearch = ref('')
const changeDataFilterPopoverRefs = ref({})

function setChangeDataFilterPopoverRef (prop, el) {
  if (el) changeDataFilterPopoverRefs.value[prop] = el
  else delete changeDataFilterPopoverRefs.value[prop]
}

function isChangeDataColumnHeaderFilterable (prop) {
  return !CHANGE_DATA_DATE_LABELS.includes(prop)
}

function applyChangeDataHeaderFiltersToIndexes (indexes) {
  let out = indexes
  const data = changeDataTableData.value
  for (const prop of Object.keys(changeDataHeaderFilterAllowed)) {
    const allowed = changeDataHeaderFilterAllowed[prop]
    if (!allowed) continue
    if (allowed.size === 0) return []
    out = out.filter(i => allowed.has(toDetailFilterKey(data[i][prop])))
  }
  return out
}

function clearAllChangeDataHeaderFilters () {
  Object.keys(changeDataHeaderFilterAllowed).forEach(k => {
    delete changeDataHeaderFilterAllowed[k]
  })
}

function getChangeDataHeaderUniqueKeys (prop) {
  const idxs = changeDataTableData.value.map((_, idx) => idx)
  const set = new Set()
  const data = changeDataTableData.value
  idxs.forEach(i => {
    set.add(toDetailFilterKey(data[i][prop]))
  })
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isChangeDataHeaderFilterActive (prop) {
  return !!(changeDataHeaderFilterAllowed[prop])
}

const changeDataFilterCommitSuppressed = ref(false)

function onChangeDataFilterPopoverShow (prop) {
  changeDataFilterCommitSuppressed.value = true
  changeDataFilterPopoverProp.value = prop
  const full = getChangeDataHeaderUniqueKeys(prop)
  const allowed = changeDataHeaderFilterAllowed[prop]
  if (!allowed) {
    changeDataFilterPopoverDraft.value = new Set(full)
  } else {
    changeDataFilterPopoverDraft.value = new Set(allowed)
  }
  changeDataFilterSearch.value = ''
  nextTick(() => {
    changeDataFilterCommitSuppressed.value = false
  })
}

const changeDataFilterDraftAsArray = computed({
  get () {
    return Array.from(changeDataFilterPopoverDraft.value || [])
  },
  set (arr) {
    changeDataFilterPopoverDraft.value = new Set(arr || [])
  }
})

const changeDataFilterVisibleOptions = computed(() => {
  const prop = changeDataFilterPopoverProp.value
  if (!prop) return []
  const all = getChangeDataHeaderUniqueKeys(prop)
  const q = (changeDataFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitChangeDataHeaderFilter (colProp) {
  const full = getChangeDataHeaderUniqueKeys(colProp)
  const draft = changeDataFilterPopoverDraft.value
  if (draft.size === full.length) {
    delete changeDataHeaderFilterAllowed[colProp]
  } else {
    changeDataHeaderFilterAllowed[colProp] = new Set(draft)
  }
  changeDataPageNum.value = 1
}

function onChangeDataHeaderCheckboxChange (colProp) {
  if (changeDataFilterCommitSuppressed.value) return
  commitChangeDataHeaderFilter(colProp)
}

function selectAllChangeDataFilterDraft (colProp) {
  changeDataFilterPopoverDraft.value = new Set(getChangeDataHeaderUniqueKeys(colProp))
  commitChangeDataHeaderFilter(colProp)
}

function clearChangeDataFilterDraft (colProp) {
  changeDataFilterPopoverDraft.value = new Set()
  commitChangeDataHeaderFilter(colProp)
}

function isChangeDataFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getChangeDataHeaderUniqueKeys(colProp), changeDataFilterPopoverDraft.value)
}
function toggleChangeDataFilterDraft (colProp) {
  if (isChangeDataFilterDraftAllSelected(colProp)) clearChangeDataFilterDraft(colProp)
  else selectAllChangeDataFilterDraft(colProp)
}

// ========== 良率 Tab ==========
const yieldTableData = ref([])
function isChangeDataRowYieldMatched (row) {
  const matched = row?.yieldMatched
  if (typeof matched === 'boolean') return matched
  return false
}
function getChangeDataYieldMatchDisplayText (row) {
  if (row?.yieldMatchText != null && String(row.yieldMatchText).trim() !== '') {
    return String(row.yieldMatchText).trim()
  }
  return isChangeDataRowYieldMatched(row) ? '是' : '否'
}
const yieldPageNum = ref(1)
const yieldPageSize = ref(100)
const yieldTotal = ref(0)
const yieldColumnWidths = ref({})
const yieldManageDialogVisible = ref(false)
const yieldDeleteDialogVisible = ref(false)
const yieldDeleteTableRef = ref(null)
const yieldDeleteSelectedRows = ref([])
const yieldDeletePageNum = ref(1)
const yieldDeletePageSize = ref(500)
const yieldDeleteTotal = ref(0)
const isYieldDeletingBatch = ref(false)
const yieldAddDialogVisible = ref(false)
const yieldEditDialogVisible = ref(false)
const yieldImportTableData = ref([])
const yieldImportPageNum = ref(1)
const yieldImportPageSize = ref(500)
const yieldImportEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const yieldImportSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const yieldImportCellInput = ref(null)
const yieldImportTableWrapper = ref(null)
const isYieldImporting = ref(false)
const isYieldDeleting = ref(false)
const isYieldEditingSave = ref(false)
const yieldEditTableData = ref([])
const yieldEditOriginalTableData = ref([])
const yieldEditPageNum = ref(1)
const yieldEditPageSize = ref(500)
const yieldEditEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const yieldEditSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const yieldEditCellInput = ref(null)
const yieldEditTableWrapper = ref(null)
const yieldEditHeaderFilterAllowed = reactive({})
const yieldEditFilterPopoverDraft = ref(new Set())
const yieldEditFilterPopoverProp = ref('')
const yieldEditFilterSearch = ref('')
const yieldEditFilterPopoverRefs = ref({})
const yieldEditFilterCommitSuppressed = ref(false)

const yieldDisplay = computed(() => {
  let filtered = getFilteredYieldData()
  filtered = applyTabColumnFilters(filtered, yieldHeaderFilterAllowed, { rowKeyFn: toYieldTabFilterKey })
  const sorted = applySortToArray(filtered, getTabSortRules('yield'))
  yieldTotal.value = sorted.length
  const start = (yieldPageNum.value - 1) * yieldPageSize.value
  const end = start + yieldPageSize.value
  return sorted.slice(start, end)
})

const yieldDeleteDisplay = computed(() => {
  let filtered = getFilteredYieldData()
  filtered = applyTabColumnFilters(filtered, yieldDeleteHeaderFilterAllowed, { rowKeyFn: toYieldTabFilterKey })
  const sorted = applySortToArray(filtered, getTabSortRules('yield'))
  yieldDeleteTotal.value = sorted.length
  const start = (yieldDeletePageNum.value - 1) * yieldDeletePageSize.value
  const end = start + yieldDeletePageSize.value
  return sorted.slice(start, end)
})

const paginatedYieldImportData = computed(() => {
  const start = (yieldImportPageNum.value - 1) * yieldImportPageSize.value
  return yieldImportTableData.value.slice(start, start + yieldImportPageSize.value)
})

const visibleYieldEditIndexes = computed(() => {
  const base = yieldEditTableData.value.map((_, idx) => idx)
  return applyYieldEditHeaderFiltersToIndexes(base)
})

const paginatedYieldEditTableData = computed(() => {
  const indexes = visibleYieldEditIndexes.value
  const start = (yieldEditPageNum.value - 1) * yieldEditPageSize.value
  const slice = indexes.slice(start, start + yieldEditPageSize.value)
  return slice.map(i => yieldEditTableData.value[i])
})

const getYieldEditActualRowIndex = (rowIndex) => {
  const pageOffset = (yieldEditPageNum.value - 1) * yieldEditPageSize.value
  const indexes = visibleYieldEditIndexes.value
  return indexes[pageOffset + rowIndex] ?? -1
}
const getYieldEditDisplayRowNumber = (rowIndex) => {
  const pageOffset = (yieldEditPageNum.value - 1) * yieldEditPageSize.value
  return pageOffset + rowIndex + 1
}

function getYieldColumnWidth(col) {
  const w = yieldColumnWidths.value[col.prop]
  if (w) return w
  return col.width || 88
}
function saveYieldColumnWidth(prop, width) {
  if (prop) yieldColumnWidths.value[prop] = width
}

const YIELD_EXCEL_COL_MIN_WIDTH = 40
const yieldExcelColResizeState = reactive({
  active: false,
  col: null,
  startX: 0,
  startWidth: 0
})
const startYieldExcelColumnResize = (col, event) => {
  if (!col?.prop) return
  yieldExcelColResizeState.active = true
  yieldExcelColResizeState.col = col
  yieldExcelColResizeState.startX = event.clientX
  yieldExcelColResizeState.startWidth = Number(col.width) || 100
  window.addEventListener('mousemove', onYieldExcelColumnResizeMove)
  window.addEventListener('mouseup', onYieldExcelColumnResizeUp)
}
const onYieldExcelColumnResizeMove = (event) => {
  if (!yieldExcelColResizeState.active || !yieldExcelColResizeState.col) return
  const delta = event.clientX - yieldExcelColResizeState.startX
  const next = Math.max(YIELD_EXCEL_COL_MIN_WIDTH, Math.round(yieldExcelColResizeState.startWidth + delta))
  yieldExcelColResizeState.col.width = next
}
const onYieldExcelColumnResizeUp = () => {
  const col = yieldExcelColResizeState.col
  if (yieldExcelColResizeState.active && col?.prop) {
    const w = Math.max(YIELD_EXCEL_COL_MIN_WIDTH, Math.round(Number(col.width) || 100))
    col.width = w
    saveYieldColumnWidth(col.prop, w)
    const tabCol = yieldTabDateTableColumns.find(c => c.prop === col.prop)
    if (tabCol) tabCol.width = w
  }
  yieldExcelColResizeState.active = false
  yieldExcelColResizeState.col = null
  window.removeEventListener('mousemove', onYieldExcelColumnResizeMove)
  window.removeEventListener('mouseup', onYieldExcelColumnResizeUp)
}

const isChangeDataRowModified = (rowIndex) => {
  if (rowIndex == null || rowIndex < 0) return false
  const curRow = changeDataTableData.value?.[rowIndex]
  const origRow = changeDataOriginalData.value?.[rowIndex]
  if (!curRow || !origRow) return false
  return (changeDataColumns.value || []).some(col => {
    const p = col?.prop
    if (!p) return false
    return String(curRow[p] ?? '') !== String(origRow[p] ?? '')
  })
}

// 当前筛选条件下“可见行”的原始索引列表（指向 changeDataTableData）
const changeDataBaseVisibleIndexes = computed(() => {
  const base = changeDataTableData.value.map((_, idx) => idx)
  if (!changeDataShowModifiedOnly.value) return base
  return base.filter(idx => isChangeDataRowModified(idx))
})
const visibleChangeDataIndexes = computed(() => applyChangeDataHeaderFiltersToIndexes(changeDataBaseVisibleIndexes.value))

const paginatedChangeDataTableData = computed(() => {
  const indexes = visibleChangeDataIndexes.value
  const start = (changeDataPageNum.value - 1) * changeDataPageSize.value
  const slice = indexes.slice(start, start + changeDataPageSize.value)
  return slice.map(i => changeDataTableData.value[i])
})

const getChangeDataActualRowIndex = (rowIndex) => {
  // rowIndex 为当前页中的行下标，需要映射到 changeDataTableData 中的原始下标（考虑筛选）
  const pageOffset = (changeDataPageNum.value - 1) * changeDataPageSize.value
  const indexes = visibleChangeDataIndexes.value
  return indexes[pageOffset + rowIndex] ?? -1
}
const getChangeDataDisplayRowNumber = (rowIndex) => {
  const pageOffset = (changeDataPageNum.value - 1) * changeDataPageSize.value
  return pageOffset + rowIndex + 1
}

// 变更数据弹窗：与投产明细相同的「PC～制程周期」按组 key 合并，每组最多 3 行（当前页切片内计算）
const changeDataMergeRowspans = computed(() => {
  const data = paginatedChangeDataTableData.value || []
  const spans = Array(data.length).fill(1)
  for (let i = 0; i < data.length; i++) {
    const key = getDetailGroupKey(data[i])
    let rowspan = 1
    for (let j = i + 1; j < data.length && rowspan < 3; j++) {
      if (getDetailGroupKey(data[j]) !== key) break
      rowspan++
    }
    spans[i] = rowspan
    for (let k = 1; k < rowspan; k++) spans[i + k] = 0
    i += (rowspan - 1)
  }
  return spans
})
const getChangeDataMergeRowspan = (pageRowIndex) => changeDataMergeRowspans.value[pageRowIndex] ?? 1
const isChangeDataMergeColumn = (prop) => !!(prop && MERGE_DETAIL_COL_PROPS.has(prop))

function clampChangeDataCoord (rowIndex, colIndex) {
  const maxR = Math.max(0, (changeDataTableData.value?.length ?? 1) - 1)
  const maxC = Math.max(0, (changeDataVisibleColumns.value?.length ?? 1) - 1)
  return {
    rowIndex: Math.max(0, Math.min(rowIndex, maxR)),
    colIndex: Math.max(0, Math.min(colIndex, maxC))
  }
}

function setChangeDataSelectionSingle (rowIndex, colIndex) {
  const c = clampChangeDataCoord(rowIndex, colIndex)
  changeDataRangeAnchor.value = { ...c }
  changeDataSelectedCell.value = { ...c }
}

function getChangeDataSelectionBounds () {
  const a = changeDataRangeAnchor.value
  const f = changeDataSelectedCell.value
  return {
    r1: Math.min(a.rowIndex, f.rowIndex),
    r2: Math.max(a.rowIndex, f.rowIndex),
    c1: Math.min(a.colIndex, f.colIndex),
    c2: Math.max(a.colIndex, f.colIndex)
  }
}

function isChangeDataCellInSelection (rowIndex, colIndex) {
  const { r1, r2, c1, c2 } = getChangeDataSelectionBounds()
  return rowIndex >= r1 && rowIndex <= r2 && colIndex >= c1 && colIndex <= c2
}

function parseCellAsNumberForSum (raw) {
  if (raw == null) return null
  const s = String(raw).trim()
  if (s === '') return null
  const n = Number(s.replace(/,/g, ''))
  return Number.isFinite(n) ? n : null
}

const changeDataSelectionStats = computed(() => {
  const rows = changeDataTableData.value
  const cols = changeDataVisibleColumns.value
  if (!rows?.length || !cols?.length) {
    return { cellCount: 0, numericCount: 0, sum: 0, spanRows: 0, spanCols: 0 }
  }
  const { r1, r2, c1, c2 } = getChangeDataSelectionBounds()
  const spanRows = r2 - r1 + 1
  const spanCols = c2 - c1 + 1
  let cellCount = 0
  let numericCount = 0
  let sum = 0
  for (let r = r1; r <= r2; r++) {
    const row = rows[r]
    for (let c = c1; c <= c2; c++) {
      cellCount++
      const prop = cols[c]?.prop
      const n = parseCellAsNumberForSum(row?.[prop])
      if (n != null) {
        numericCount++
        sum += n
      }
    }
  }
  return { cellCount, numericCount, sum, spanRows, spanCols }
})

function formatChangeDataSelectionSum (sum) {
  if (!Number.isFinite(sum)) return '—'
  if (Math.abs(sum - Math.round(sum)) < 1e-9) return String(Math.round(sum))
  return String(sum)
}

async function copyChangeDataSelectionToClipboard () {
  const cols = changeDataVisibleColumns.value
  const rows = changeDataTableData.value
  if (!cols?.length || !rows?.length) return
  const { r1, r2, c1, c2 } = getChangeDataSelectionBounds()
  const lines = []
  for (let r = r1; r <= r2; r++) {
    const cells = []
    for (let c = c1; c <= c2; c++) {
      const prop = cols[c]?.prop
      const val = prop != null && rows[r] ? rows[r][prop] : ''
      cells.push(val == null ? '' : String(val))
    }
    lines.push(cells.join('\t'))
  }
  const text = lines.join('\n')
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制选区（制表符分隔）')
  } catch (_) {
    try {
      const ta = document.createElement('textarea')
      ta.value = text
      ta.style.position = 'fixed'
      ta.style.left = '-9999px'
      document.body.appendChild(ta)
      ta.select()
      document.execCommand('copy')
      document.body.removeChild(ta)
      ElMessage.success('已复制选区（制表符分隔）')
    } catch (e2) {
      ElMessage.error('复制失败，请检查浏览器权限')
    }
  }
}

function isNearChangeDataScrollEdge (clientX, clientY, rect, edgePx) {
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  return leftIn < edgePx || rightIn < edgePx || topIn < edgePx || bottomIn < edgePx
}

function applyChangeDataDragScrollAndHitTest (clientX, clientY) {
  const wrap = changeDataTableWrapper.value
  if (!wrap || !changeDataMouseSelecting.value) return
  const rect = wrap.getBoundingClientRect()
  const EDGE = 48
  const MAX_STEP = 26
  let dx = 0
  let dy = 0
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  if (leftIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - leftIn) / EDGE))
    dx = -Math.max(1, Math.round(t * MAX_STEP))
  } else if (rightIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - rightIn) / EDGE))
    dx = Math.max(1, Math.round(t * MAX_STEP))
  }
  if (topIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - topIn) / EDGE))
    dy = -Math.max(1, Math.round(t * MAX_STEP))
  } else if (bottomIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - bottomIn) / EDGE))
    dy = Math.max(1, Math.round(t * MAX_STEP))
  }
  if (dx !== 0) wrap.scrollLeft += dx
  if (dy !== 0) wrap.scrollTop += dy

  const under = document.elementFromPoint(clientX, clientY)
  const td = under?.closest?.('td[data-change-row]')
  if (td && wrap.contains(td)) {
    const rowIndex = Number(td.dataset.changeRow)
    const colIndex = Number(td.dataset.changeCol)
    if (!Number.isNaN(rowIndex) && !Number.isNaN(colIndex)) {
      const c = clampChangeDataCoord(rowIndex, colIndex)
      const prev = changeDataSelectedCell.value
      if (c.rowIndex !== prev.rowIndex || c.colIndex !== prev.colIndex) {
        changeDataDragMoved.value = true
        changeDataSelectedCell.value = { ...c }
        stopChangeDataEdit()
      }
    }
  }
}

function ensureChangeDataAutoScrollLoop () {
  if (changeDataAutoScrollRafId != null) return
  const wrap = changeDataTableWrapper.value
  if (!wrap || !changeDataMouseSelecting.value) return
  const EDGE = 48
  const { x, y } = changeDataLastDragClient.value
  const rect = wrap.getBoundingClientRect()
  if (!isNearChangeDataScrollEdge(x, y, rect, EDGE)) return

  const tick = () => {
    changeDataAutoScrollRafId = null
    if (!changeDataMouseSelecting.value) return
    const wrap2 = changeDataTableWrapper.value
    if (!wrap2) return
    const { x: lx, y: ly } = changeDataLastDragClient.value
    applyChangeDataDragScrollAndHitTest(lx, ly)
    const r = wrap2.getBoundingClientRect()
    if (changeDataMouseSelecting.value && isNearChangeDataScrollEdge(lx, ly, r, EDGE)) {
      changeDataAutoScrollRafId = requestAnimationFrame(tick)
    }
  }
  changeDataAutoScrollRafId = requestAnimationFrame(tick)
}

function onChangeDataDragMouseMove (event) {
  if (!changeDataMouseSelecting.value) return
  if (event.buttons !== 1) return
  changeDataLastDragClient.value = { x: event.clientX, y: event.clientY }
  applyChangeDataDragScrollAndHitTest(event.clientX, event.clientY)
  ensureChangeDataAutoScrollLoop()
}

function onChangeDataCellMouseDown (event, rowIndex, colIndex) {
  if (event.button !== 0) return
  if (event.shiftKey) return
  if (event.target?.closest?.('input.cell-input')) return
  changeDataMouseSelecting.value = true
  changeDataDragMoved.value = false
  changeDataLastDragClient.value = { x: event.clientX, y: event.clientY }
  const c = clampChangeDataCoord(rowIndex, colIndex)
  setChangeDataSelectionSingle(c.rowIndex, c.colIndex)
  stopChangeDataEdit()
  event.preventDefault()
  window.addEventListener('mousemove', onChangeDataDragMouseMove, true)
  applyChangeDataDragScrollAndHitTest(event.clientX, event.clientY)
  ensureChangeDataAutoScrollLoop()
}

function onChangeDataCellMouseEnter (event, rowIndex, colIndex) {
  if (!changeDataMouseSelecting.value) return
  if (event.buttons !== 1) return
  const c = clampChangeDataCoord(rowIndex, colIndex)
  const prev = changeDataSelectedCell.value
  if (c.rowIndex === prev.rowIndex && c.colIndex === prev.colIndex) return
  changeDataDragMoved.value = true
  changeDataSelectedCell.value = { ...c }
  stopChangeDataEdit()
}

function onChangeDataGlobalMouseUp () {
  if (detailMouseSelecting.value) {
    detailMouseSelecting.value = false
    window.removeEventListener('mousemove', onDetailDragMouseMove, true)
    if (detailAutoScrollRafId != null) {
      cancelAnimationFrame(detailAutoScrollRafId)
      detailAutoScrollRafId = null
    }
    nextTick(() => detailTableWrapper.value?.focus())
  }
  if (betaRampMouseSelecting.value) {
    betaRampMouseSelecting.value = false
    window.removeEventListener('mousemove', onBetaRampDragMouseMove, true)
    if (betaRampAutoScrollRafId != null) {
      cancelAnimationFrame(betaRampAutoScrollRafId)
      betaRampAutoScrollRafId = null
    }
    nextTick(() => betaRampTableWrapper.value?.focus())
  }
  window.removeEventListener('mousemove', onChangeDataDragMouseMove, true)
  if (changeDataAutoScrollRafId != null) {
    cancelAnimationFrame(changeDataAutoScrollRafId)
    changeDataAutoScrollRafId = null
  }
  if (!changeDataMouseSelecting.value) return
  changeDataMouseSelecting.value = false
  nextTick(() => changeDataTableWrapper.value?.focus())
}

function onChangeDataCellClick (event, rowIndex, colIndex, prop) {
  if (changeDataDragMoved.value) {
    changeDataDragMoved.value = false
    event.preventDefault()
    event.stopPropagation()
    return
  }
  if (event.shiftKey) {
    const c = clampChangeDataCoord(rowIndex, colIndex)
    changeDataSelectedCell.value = { ...c }
    stopChangeDataEdit()
    nextTick(() => changeDataTableWrapper.value?.focus())
    return
  }
  startChangeDataEdit(rowIndex, colIndex, prop)
}

function onChangeDataArrowNav (event, nr, nc) {
  const c = clampChangeDataCoord(nr, nc)
  if (event.shiftKey) {
    changeDataSelectedCell.value = { ...c }
    stopChangeDataEdit()
    return
  }
  moveToChangeDataCell(c.rowIndex, c.colIndex)
}

function onChangeDataCellInputCopyKeydown (event) {
  if (!(event.ctrlKey || event.metaKey) || (event.key !== 'c' && event.key !== 'C')) return
  const el = event.target
  if (el && typeof el.selectionStart === 'number' && el.selectionEnd > el.selectionStart) return
  event.preventDefault()
  copyChangeDataSelectionToClipboard()
}

const handleChangeDataPageSizeChange = (val) => {
  changeDataPageSize.value = val
  changeDataPageNum.value = 1
  setChangeDataSelectionSingle(0, 0)
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleChangeDataPageChange = (val) => {
  changeDataPageNum.value = val
  const firstVisibleIndex = (val - 1) * changeDataPageSize.value
  const indexes = visibleChangeDataIndexes.value
  const realRowIndex = indexes[firstVisibleIndex] ?? indexes[0] ?? 0
  setChangeDataSelectionSingle(realRowIndex, 0)
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const paginatedImportTableData = computed(() => {
  const indexes = visibleImportIndexes.value
  const start = (importPageNum.value - 1) * importPageSize.value
  const slice = indexes.slice(start, start + importPageSize.value)
  return slice.map(i => importTableData.value[i])
})

const getImportActualRowIndex = (rowIndex) => {
  const pageOffset = (importPageNum.value - 1) * importPageSize.value
  const indexes = visibleImportIndexes.value
  return indexes[pageOffset + rowIndex] ?? -1
}
const getImportDisplayRowNumber = (rowIndex) => {
  const pageOffset = (importPageNum.value - 1) * importPageSize.value
  return pageOffset + rowIndex + 1
}

const handleImportPageSizeChange = (val) => {
  importPageSize.value = val
  importPageNum.value = 1
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleImportPageChange = (val) => {
  importPageNum.value = val
  const firstVisibleIndex = (val - 1) * importPageSize.value
  const indexes = visibleImportIndexes.value
  const realRowIndex = indexes[firstVisibleIndex] ?? indexes[0] ?? 0
  importSelectedCell.value = { rowIndex: realRowIndex, colIndex: 0 }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const importBaseVisibleIndexes = computed(() => {
  const source = importTableData.value || []
  const active = (importFilterConditions.value || []).filter(f => f.column && f.keyword && f.keyword.trim())
  return source
    .map((row, index) => ({ row, index }))
    .filter(({ row, index }) => {
      if (importProjectMode.value === 'change' && importShowModifiedOnly.value) {
        const oldRow = importProjectOriginalData.value?.[index] || {}
        const changed = importColumns.some(col => {
          const p = col.prop
          const a = row[p] ?? ''
          const b = oldRow[p] ?? ''
          return String(a) !== String(b)
        })
        if (!changed) return false
      }
      if (active.length === 0 || importProjectMode.value !== 'change') return true
      return active.every(f => {
        const v = row[f.column]
        if (v == null || v === '') return false
        return String(v).toLowerCase().includes(f.keyword.trim().toLowerCase())
      })
    })
    .map(({ index }) => index)
})

function applyImportHeaderFiltersToIndexes (indexes) {
  let out = indexes
  const data = importTableData.value
  for (const prop of Object.keys(importHeaderFilterAllowed)) {
    const allowed = importHeaderFilterAllowed[prop]
    if (!allowed) continue
    if (allowed.size === 0) return []
    out = out.filter(i => allowed.has(toDetailFilterKey(data[i][prop])))
  }
  return out
}

function clearAllImportHeaderFilters () {
  Object.keys(importHeaderFilterAllowed).forEach(k => {
    delete importHeaderFilterAllowed[k]
  })
}

function getImportHeaderUniqueKeys (prop) {
  const idxs = importBaseVisibleIndexes.value
  const set = new Set()
  const data = importTableData.value
  idxs.forEach(i => {
    set.add(toDetailFilterKey(data[i][prop]))
  })
  return Array.from(set).sort((a, b) => compareDetailFilterKeysForProp(prop, a, b))
}

function isImportHeaderFilterActive (prop) {
  return !!(importHeaderFilterAllowed[prop])
}

const importFilterCommitSuppressed = ref(false)

function onImportFilterPopoverShow (prop) {
  importFilterCommitSuppressed.value = true
  importFilterPopoverProp.value = prop
  const full = getImportHeaderUniqueKeys(prop)
  const allowed = importHeaderFilterAllowed[prop]
  if (!allowed) {
    importFilterPopoverDraft.value = new Set(full)
  } else {
    importFilterPopoverDraft.value = new Set(allowed)
  }
  importFilterSearch.value = ''
  nextTick(() => {
    importFilterCommitSuppressed.value = false
  })
}

const importHeaderFilterDraftAsArray = computed({
  get () {
    return Array.from(importFilterPopoverDraft.value || [])
  },
  set (arr) {
    importFilterPopoverDraft.value = new Set(arr || [])
  }
})

const importHeaderFilterVisibleOptions = computed(() => {
  const prop = importFilterPopoverProp.value
  if (!prop) return []
  const all = getImportHeaderUniqueKeys(prop)
  const q = (importFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayDetailFilterKey(k).toLowerCase().includes(q))
})

function commitImportHeaderFilter (colProp) {
  const full = getImportHeaderUniqueKeys(colProp)
  const draft = importFilterPopoverDraft.value
  if (draft.size === full.length) {
    delete importHeaderFilterAllowed[colProp]
  } else {
    importHeaderFilterAllowed[colProp] = new Set(draft)
  }
  importPageNum.value = 1
}

function onImportHeaderCheckboxChange (colProp) {
  if (importFilterCommitSuppressed.value) return
  commitImportHeaderFilter(colProp)
}

function selectAllImportFilterDraft (colProp) {
  importFilterPopoverDraft.value = new Set(getImportHeaderUniqueKeys(colProp))
  commitImportHeaderFilter(colProp)
}

function clearImportFilterDraft (colProp) {
  importFilterPopoverDraft.value = new Set()
  commitImportHeaderFilter(colProp)
}

function isImportFilterDraftAllSelected (colProp) {
  return isHeaderFilterDraftAllSelected(getImportHeaderUniqueKeys(colProp), importFilterPopoverDraft.value)
}
function toggleImportFilterDraft (colProp) {
  if (isImportFilterDraftAllSelected(colProp)) clearImportFilterDraft(colProp)
  else selectAllImportFilterDraft(colProp)
}

const visibleImportIndexes = computed(() => {
  return applyImportHeaderFiltersToIndexes(importBaseVisibleIndexes.value)
})

const addImportFilterCondition = () => {
  importFilterConditions.value.push({ column: '', keyword: '' })
}
const removeImportFilterCondition = (index) => {
  importFilterConditions.value.splice(index, 1)
  if (importFilterConditions.value.length === 0) importFilterConditions.value.push({ column: '', keyword: '' })
}

const openImportEntryDialog = () => {
  importEntryDialogVisible.value = true
}

function buildCurrentProjectRowsForChange () {
  const year = String(getPrimaryYear() || '')
  const list = sortDemandPlanRowsByDefault(
    (tableData.value || []).filter(r => (r.year || '').toString() === year)
  )
  const map = new Map()
  const keyProps = ['PC', '产品组', 'PM', '项目名称', '项目代码', '厂区', '线别', '制程']
  for (const r of list) {
    const key = keyProps.map(p => (r?.[p] ?? '').toString().trim()).join('\t')
    if (!key) continue
    if (map.has(key)) continue
    const row = {}
    importColumns.forEach(col => {
      row[col.prop] = (r?.[col.prop] ?? '').toString()
    })
    row.projectSortOrder = r?.projectSortOrder ?? ''
    map.set(key, row)
  }
  return sortDemandPlanProjectRowsByDefault(Array.from(map.values()))
}

const openImportProjectDialogByMode = async (mode = 'import') => {
  importProjectMode.value = mode === 'change' ? 'change' : 'import'
  importEntryDialogVisible.value = false
  importTableData.value = []
  if (importProjectMode.value === 'change') {
    const rows = buildCurrentProjectRowsForChange()
    if (rows.length === 0) {
      ElMessage.warning('当前年份暂无可变更项目，请先选择年份并加载数据')
      return
    }
    importTableData.value = rows
    importProjectOriginalData.value = JSON.parse(JSON.stringify(rows))
    hasMergedImport.value = true
  } else {
    for (let i = 0; i < 10; i++) {
      const newRow = {}
      importColumns.forEach(col => { newRow[col.prop] = '' })
      importTableData.value.push(newRow)
    }
    importProjectOriginalData.value = []
    hasMergedImport.value = false
  }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importPageNum.value = 1
  importFilterConditions.value = [{ column: '', keyword: '' }]
  clearAllImportHeaderFilters()
  importShowModifiedOnly.value = false
  importProjectDialogVisible.value = true
  await nextTick()
  if (importTableWrapper.value) importTableWrapper.value.focus()
}

const closeImportProjectDialog = () => {
  clearAllImportHeaderFilters()
  importProjectDialogVisible.value = false
  importTableData.value = []
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importPageNum.value = 1
  importProjectMode.value = 'import'
  importProjectOriginalData.value = []
  importFilterConditions.value = [{ column: '', keyword: '' }]
  importShowModifiedOnly.value = false
  hasMergedImport.value = false
}

const updateImportCurrentCell = (rowIndex, colIndex) => {
  if (rowIndex >= 0 && colIndex >= 0 && importColumns[colIndex]) {
    importCurrentCell.value = `${String.fromCharCode(65 + colIndex)}${rowIndex + 1}`
  } else {
    importCurrentCell.value = ''
  }
}

const startImportEdit = (rowIndex, colIndex, prop) => {
  importEditingCell.value = { rowIndex, colIndex }
  importSelectedCell.value = { rowIndex, colIndex }
  updateImportCurrentCell(rowIndex, colIndex)
  nextTick(() => {
    const input = importCellInput.value
    if (input && (Array.isArray(input) ? input[0] : input)) {
      (Array.isArray(input) ? input[0] : input).focus()
    }
  })
}

// 变更项目：对比当前值与原始快照；用于给“已修改的 cell”上淡黄色底色
const isImportCellModified = (actualRowIndex, prop) => {
  if (importProjectMode.value !== 'change') return false
  if (actualRowIndex == null || actualRowIndex < 0) return false
  if (!prop) return false

  const curRow = (importTableData.value || [])[actualRowIndex]
  const origRow = (importProjectOriginalData.value || [])[actualRowIndex]

  const a = curRow && curRow[prop] != null ? String(curRow[prop]) : ''
  const b = origRow && origRow[prop] != null ? String(origRow[prop]) : ''

  return a !== b
}

const stopImportEdit = () => {
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const moveToImportCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= importTableData.value.length) {
    const newRow = {}
    importColumns.forEach(col => { newRow[col.prop] = '' })
    importTableData.value.push(newRow)
  }
  if (colIndex >= importColumns.length) colIndex = importColumns.length - 1
  const targetPage = Math.floor(rowIndex / importPageSize.value) + 1
  if (targetPage !== importPageNum.value) {
    importPageNum.value = targetPage
    nextTick(() => {
      stopImportEdit()
      importSelectedCell.value = { rowIndex, colIndex }
      updateImportCurrentCell(rowIndex, colIndex)
      setTimeout(() => {
        if (importColumns[colIndex]) startImportEdit(rowIndex, colIndex, importColumns[colIndex].prop)
      }, 50)
    })
    return
  }
  stopImportEdit()
  importSelectedCell.value = { rowIndex, colIndex }
  updateImportCurrentCell(rowIndex, colIndex)
  setTimeout(() => {
    if (importColumns[colIndex]) startImportEdit(rowIndex, colIndex, importColumns[colIndex].prop)
  }, 50)
}

const moveToImportNextCell = (rowIndex, colIndex, isEnter) => {
  stopImportEdit()
  if (isEnter) moveToImportCell(rowIndex + 1, colIndex)
  else moveToImportCell(rowIndex, colIndex + 1)
}

const handleImportCellKeyDown = (event, rowIndex, colIndex) => {
  if (event.key === 'ArrowUp' && !event.shiftKey) {
    event.preventDefault()
    moveToImportCell(rowIndex - 1, colIndex)
  } else if (event.key === 'ArrowDown' && !event.shiftKey) {
    event.preventDefault()
    moveToImportCell(rowIndex + 1, colIndex)
  } else if (event.key === 'ArrowLeft' && !event.shiftKey) {
    event.preventDefault()
    moveToImportCell(rowIndex, colIndex - 1)
  } else if (event.key === 'ArrowRight' && !event.shiftKey) {
    event.preventDefault()
    moveToImportCell(rowIndex, colIndex + 1)
  } else if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    moveToImportNextCell(rowIndex, colIndex, true)
  } else if (event.key === 'Tab') {
    event.preventDefault()
    moveToImportNextCell(rowIndex, colIndex, false)
  } else if (event.key === 'F2' || (event.key.length === 1 && !event.ctrlKey && !event.metaKey)) {
    if (importEditingCell.value.rowIndex !== rowIndex || importEditingCell.value.colIndex !== colIndex) {
      startImportEdit(rowIndex, colIndex, importColumns[colIndex].prop)
      if (event.key.length === 1) {
        nextTick(() => {
          if (importTableData.value[rowIndex] && importColumns[colIndex]) {
            importTableData.value[rowIndex][importColumns[colIndex].prop] = event.key
          }
        })
      }
    }
  }
}

const addImportNewRow = () => {
  const newRow = {}
  importColumns.forEach(col => { newRow[col.prop] = '' })
  importTableData.value.push(newRow)
}

const deleteImportRow = (rowIndex) => {
  if (importTableData.value.length <= 1) {
    ElMessage.warning('至少需要保留一行数据')
    return
  }
  saveImportHistory()
  importTableData.value.splice(rowIndex, 1)
  if (importSelectedCell.value.rowIndex >= importTableData.value.length) {
    importSelectedCell.value.rowIndex = Math.max(0, importTableData.value.length - 1)
  }
  if (importEditingCell.value.rowIndex >= importTableData.value.length) {
    importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  }
  updateImportCurrentCell(importSelectedCell.value.rowIndex, importSelectedCell.value.colIndex)
  ElMessage.success('已删除该行')
}

const insertImportRowAbove = (rowIndex) => {
  saveImportHistory()
  const newRow = {}
  importColumns.forEach(col => { newRow[col.prop] = '' })
  importTableData.value.splice(rowIndex, 0, newRow)
  importSelectedCell.value = { rowIndex, colIndex: 0 }
  updateImportCurrentCell(rowIndex, 0)
  ElMessage.success('已在上方插入一行')
}

const saveImportHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(importTableData.value))
  importUndoStack.value.push(snapshot)
  if (importUndoStack.value.length > maxHistorySize) importUndoStack.value.shift()
  importRedoStack.value = []
}

/**
 * 解析粘贴文本为「行×列」二维数组，支持 Excel 合并单元格/含换行单元格：
 * - 被双引号包裹的内容视为一个单元格，内部的 \n、\t 不拆行不拆列
 * - 双引号用 "" 转义
 */
function parsePasteAsRows(text) {
  if (!text || typeof text !== 'string') return []
  const normalized = text.replace(/\r\n/g, '\n').replace(/\r/g, '\n')
  const rows = []
  let currentRow = []
  let currentCell = ''
  let i = 0
  let inQuotes = false
  while (i < normalized.length) {
    const c = normalized[i]
    if (inQuotes) {
      if (c === '"') {
        if (normalized[i + 1] === '"') {
          currentCell += '"'
          i += 2
          continue
        }
        inQuotes = false
        i += 1
        continue
      }
      currentCell += c
      i += 1
      continue
    }
    if (c === '"') {
      inQuotes = true
      i += 1
      continue
    }
    if (c === '\t') {
      currentRow.push(currentCell)
      currentCell = ''
      i += 1
      continue
    }
    if (c === '\n') {
      currentRow.push(currentCell)
      currentCell = ''
      rows.push(currentRow)
      currentRow = []
      i += 1
      continue
    }
    currentCell += c
    i += 1
  }
  currentRow.push(currentCell)
  // 最后一行也加入，保证行数与粘贴来源一致（含整行为空）
  rows.push(currentRow)
  return rows
}

/**
 * 若剪贴板可视为「单个单元格」的原始文本（如 9000、或 9000+末尾空行），返回该字符串；否则返回 null（按多行多列网格粘贴）。
 * 末尾若干行且每行仅一格且 trim 为空，视为 OS/Excel 复制单格时带的换行尾。
 */
function getChangeDataScalarPasteRawValue (lines) {
  if (!lines?.length) return null
  if (lines[0].length !== 1) return null
  const v0 = lines[0][0]
  if (lines.length === 1) return v0
  const trailingOk = lines.slice(1).every((r) => r.length === 1 && String(r[0] ?? '').trim() === '')
  return trailingOk ? v0 : null
}

const handleImportPaste = async (event) => {
  saveImportHistory()
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  if (!text) return
  const rows = parsePasteAsRows(text)
  // 不过滤任何行，保证粘贴后行数与来源一致（如 63 行即显示 63 行；整行空单元格也保留）
  const lines = rows
  if (lines.length === 0) return
  const startRow = importSelectedCell.value.rowIndex
  const startCol = importSelectedCell.value.colIndex
  // 自动扩容：保证“从当前起始行粘贴 N 行”时，底层数据至少有 startRow + N 行
  const requiredRows = Math.max(0, startRow) + lines.length
  while (importTableData.value.length < requiredRows) {
    const newRow = {}
    importColumns.forEach(col => { newRow[col.prop] = '' })
    importTableData.value.push(newRow)
  }
  const visibleIndexes = (visibleImportIndexes.value || []).filter(i => i >= 0 && i < importTableData.value.length)
  let maxCols = 0
  lines.forEach(row => {
    if (row.length > maxCols) maxCols = row.length
  })
  let visiblePos = visibleIndexes.indexOf(startRow)
  if (visiblePos === -1) {
    const pageOffset = (importPageNum.value - 1) * importPageSize.value
    visiblePos = pageOffset < visibleIndexes.length ? pageOffset : 0
  }
  lines.forEach((rowCells, lineIndex) => {
    const visIndex = visiblePos + lineIndex
    let rowIndex = -1
    if (visIndex >= 0 && visIndex < visibleIndexes.length) {
      rowIndex = visibleIndexes[visIndex]
    } else {
      // 可见索引不足时，回退按绝对行写入，避免后续行被静默丢弃
      rowIndex = Math.max(0, startRow) + lineIndex
    }
    if (rowIndex >= 0 && rowIndex < importTableData.value.length) {
      rowCells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        if (colIndex >= 0 && colIndex < importColumns.length) {
          // 不 trim，保留 Tab、空格等符号；仅将单元格内换行转为空格
          const val = String(cell).replace(/\n/g, ' ')
          importTableData.value[rowIndex][importColumns[colIndex].prop] = val
        }
      })
    }
  })
  const startRowPage = Math.floor(startRow / importPageSize.value) + 1
  if (startRowPage !== importPageNum.value) importPageNum.value = startRowPage
  ElMessage.success(`已粘贴 ${lines.length} 行 × ${maxCols} 列数据（已支持合并单元格/换行单元格）`)
}

const handleImportKeyDown = (event) => {
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    if (importUndoStack.value.length === 0) return
    const currentSnapshot = JSON.parse(JSON.stringify(importTableData.value))
    importRedoStack.value.push(currentSnapshot)
    const previousSnapshot = importUndoStack.value.pop()
    importTableData.value = JSON.parse(JSON.stringify(previousSnapshot))
    ElMessage.success('已撤销')
  }
  if (event.key === 'Delete' && importSelectedCell.value.rowIndex >= 0) {
    saveImportHistory()
    const row = importTableData.value[importSelectedCell.value.rowIndex]
    if (row && importColumns[importSelectedCell.value.colIndex]) {
      row[importColumns[importSelectedCell.value.colIndex].prop] = ''
    }
  }
}

// 合并：每3行为一组，合并成1行；全空行不参与计数与合并；多值冲突时弹窗询问是否按最上一行确认
const isRowAllEmpty = (row) => {
  return importColumns.every(col => (row[col.prop] ?? '').toString().trim() === '')
}

// 去空：删除表格里的空白数据行
const removeEmptyImportRows = (options = {}) => {
  const { silent = false, saveHistory = true } = options
  const rows = importTableData.value || []
  const effectiveRows = rows.filter(r => !isRowAllEmpty(r))
  const removedCount = rows.length - effectiveRows.length

  if (removedCount <= 0) {
    if (!silent) ElMessage.info('没有可删除的空白行')
    return
  }

  if (saveHistory) saveImportHistory()
  // 若去空后没有任何有效行，则恢复成初始的 10 行空白行
  if (effectiveRows.length === 0) {
    importTableData.value = []
    for (let i = 0; i < 10; i++) addImportNewRow()
    importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
    importEditingCell.value = { rowIndex: -1, colIndex: -1 }
    importPageNum.value = 1
    hasMergedImport.value = false
    if (!silent) ElMessage.success(`已去空：删除 ${removedCount} 行空白数据（已恢复 10 行空白行）`)
    return
  }

  importTableData.value = effectiveRows

  // 修正选中/编辑位置，避免越界
  if (importSelectedCell.value.rowIndex >= effectiveRows.length) {
    importSelectedCell.value = { rowIndex: Math.max(0, effectiveRows.length - 1), colIndex: 0 }
  }
  if (importEditingCell.value.rowIndex >= effectiveRows.length) {
    importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  }

  // 同步页码：把选中行所在页跳转到正确页
  const selRow = importSelectedCell.value.rowIndex
  const targetPage = Math.floor(selRow / importPageSize.value) + 1
  if (targetPage !== importPageNum.value) importPageNum.value = targetPage

  hasMergedImport.value = false
  if (!silent) ElMessage.success(`已去空：删除 ${removedCount} 行空白数据`)
}

const mergeImport = async () => {
  // 合并前先统一执行一次“去空”，避免用户手动合并时残留空白行
  removeEmptyImportRows({ silent: true, saveHistory: false })
  const rows = importTableData.value
  const effectiveRows = rows.filter(r => !isRowAllEmpty(r))
  if (effectiveRows.length === 0) {
    ElMessage.warning('没有可合并的数据（有效行为空）')
    return
  }
  if (effectiveRows.length % 3 !== 0) {
    ElMessage.error(`有效行数必须为3的倍数才能合并（已排除全空行），当前有效 ${effectiveRows.length} 行`)
    return
  }
  saveImportHistory()
  const merged = []
  const conflicts = []
  for (let g = 0; g < effectiveRows.length; g += 3) {
    const r0 = effectiveRows[g]
    const r1 = effectiveRows[g + 1]
    const r2 = effectiveRows[g + 2]
    const startRow = g + 1
    const endRow = g + 3
    const newRow = {}
    for (const col of importColumns) {
      const prop = col.prop
      const v0 = (r0[prop] ?? '').toString().trim()
      const v1 = (r1[prop] ?? '').toString().trim()
      const v2 = (r2[prop] ?? '').toString().trim()
      const values = [v0, v1, v2].filter(Boolean)
      if (values.length === 0) {
        // 只提示行号，避免信息过多
        ElMessage.error(`第 ${startRow}-${endRow} 行存在空值，请检查后再重试合并`)
        return
      }
      const uniq = [...new Set(values)]
      if (uniq.length > 1) {
        conflicts.push({ startRow, endRow, label: col.label, values: uniq })
        newRow[prop] = v0
      } else {
        newRow[prop] = uniq[0]
      }
    }
    merged.push(newRow)
  }
  if (conflicts.length > 0) {
    const list = conflicts
      .map(c => `第 ${c.startRow}-${c.endRow} 行 列【${c.label}】：${c.values.join('、')}`)
      .join('<br>')
    try {
      await ElMessageBox.confirm(
        `以下列存在多个不同值：<br><br>${list}<br><br>是否按照每组最上面一行去确认最终值？`,
        '合并确认',
        {
          confirmButtonText: '按最上一行确认',
          cancelButtonText: '取消',
          type: 'warning',
          dangerouslyUseHTMLString: true
        }
      )
    } catch {
      return
    }
  }
  // 按复合主键（8 列）去重：PC、产品组、PM、项目名称、项目代码、厂区、线别、制程，保留首次出现，并记录被去重的行信息
  const trimStr = (v) => (v != null ? String(v).trim() : '')
  const projectKey8 = (row) => [
    trimStr(row['PC']),
    trimStr(row['产品组']),
    trimStr(row['PM']),
    trimStr(row['项目名称']),
    trimStr(row['项目代码']),
    trimStr(row['厂区']),
    trimStr(row['线别']),
    trimStr(row['制程'])
  ].join('\t')
  const seen = new Set()
  const dedupedRows = [] // 被去重的行（用于提示）
  const mergedDeduped = merged.filter((row, idx) => {
    const k = projectKey8(row)
    if (seen.has(k)) {
      dedupedRows.push({ index: idx + 1, row })
      return false
    }
    seen.add(k)
    return true
  })
  importTableData.value = mergedDeduped
  hasMergedImport.value = true
  const dropped = rows.length - effectiveRows.length
  const dedupCount = merged.length - mergedDeduped.length
  let msg = `已合并：${effectiveRows.length} 行 → ${mergedDeduped.length} 行（每3行合并为1行${dedupCount > 0 ? `，按复合主键去重 ${dedupCount} 行` : ''}）`
  if (dropped > 0) msg += `；已忽略 ${dropped} 行全空`
  if (conflicts.length > 0) msg += `；${conflicts.length} 处已按最上一行取值`
  if (dedupedRows.length > 0) {
    const dedupDetail = dedupedRows.slice(0, 10).map(({ index, row }) => {
      const parts = [trimStr(row['项目名称']), trimStr(row['项目代码']), trimStr(row['PC']), trimStr(row['制程']), trimStr(row['厂区']), trimStr(row['线别'])].filter(Boolean)
      return `第${index}行（${parts.join('、')}）`
    }).join('；')
    msg += `。被去重的行：${dedupDetail}${dedupedRows.length > 10 ? ` 等共 ${dedupedRows.length} 行` : ''}`
  }
  ElMessage.success(msg)
}

const confirmImportProject = async () => {
  if (importProjectMode.value === 'change') {
    const year = String(getPrimaryYear() || new Date().getFullYear())
    const currentRows = importTableData.value
      .map(row => {
        const o = {}
        importColumns.forEach(col => { o[col.prop] = row[col.prop] !== null && row[col.prop] !== undefined ? String(row[col.prop]) : '' })
        return o
      })
      .filter(row => (row['项目名称'] || '').trim() !== '' || (row['项目代码'] || '').trim() !== '')

    if (currentRows.length === 0) {
      ElMessage.warning('没有可变更的数据')
      return
    }

    const originalRows = Array.isArray(importProjectOriginalData.value) ? importProjectOriginalData.value : []
    const changedRows = currentRows
      .map((row, index) => {
        const oldRow = originalRows[index] || {}
        const changed = importColumns.some(col => {
          const p = col.prop
          const a = row[p] ?? ''
          const b = oldRow[p] ?? ''
          return String(a) !== String(b)
        })
        if (!changed) return null
        return {
          ...row,
          __old_PC: oldRow['PC'] ?? '',
          __old_产品组: oldRow['产品组'] ?? '',
          __old_PM: oldRow['PM'] ?? '',
          __old_项目名称: oldRow['项目名称'] ?? '',
          __old_项目代码: oldRow['项目代码'] ?? '',
          __old_厂区: oldRow['厂区'] ?? '',
          __old_线别: oldRow['线别'] ?? '',
          __old_制程: oldRow['制程'] ?? '',
          __old_制程周期: oldRow['制程周期'] ?? ''
        }
      })
      .filter(Boolean)

    if (changedRows.length === 0) {
      ElMessage.info('未检测到项目字段变更，无需提交')
      return
    }

    // 前端校验：变更项目会对旧项目下的多个 Item 行一起改 base 字段，
    // 可能触发 demand_plan_data 唯一索引冲突。
    // 点击确认后立刻开始校验，避免先打后端再失败。
    isImporting.value = true
    const uniqueChangeOk = validateDemandPlanProjectChangeUniqueIndex(changedRows, year)
    if (!uniqueChangeOk) {
      isImporting.value = false
      return
    }

    try {
      const cycleChangedProjectKeys = new Set(
        changedRows
          .filter((r) => String(r?.['制程周期'] ?? '') !== String(r?.__old_制程周期 ?? ''))
          .map((r) => buildDemandPlanProjectBaseKey(r))
          .filter(Boolean)
      )
      const res = await updateDemandPlanProjects(changedRows, year)
      await refreshDemandPlanAfterDialogSave()
      if (cycleChangedProjectKeys.size > 0) {
        await forceRecalculatePlanOutputByProjectKeys(cycleChangedProjectKeys)
        await refreshDemandPlanAfterDialogSave()
      }
      const d = res?.data || res
      const updated = d?.updateCount ?? 0
      const skipped = d?.skipCount ?? 0
      ElMessage.success(`项目信息变更完成：更新 ${updated} 条，跳过 ${skipped} 条`)
      closeImportProjectDialog()
    } catch (e) {
      ElMessage.error('变更失败: ' + (e.message || e.response?.data?.message || '未知错误'))
    } finally {
      isImporting.value = false
    }
    return
  }

  if (importTableData.value.length === 0) {
    ElMessage.warning('没有可导入的数据')
    return
  }
  // 未合并过时：若有效行是 3 的倍数则自动触发合并，再继续导入
  if (!hasMergedImport.value) {
    const n = importTableData.value.filter(r => !isRowAllEmpty(r)).length
    if (n % 3 === 0 && n >= 3) {
      await mergeImport()
      if (!hasMergedImport.value) return // 合并失败或用户取消冲突确认，则不再继续
    }
  }
  const optionalProps = new Set(['制程周期'])
  const invalidRows = []
  importTableData.value.forEach((row, index) => {
    const hasProject = (row['项目名称'] || '').trim() !== '' || (row['项目代码'] || '').trim() !== ''
    if (!hasProject) return
    const emptyCols = importColumns.filter(col => !optionalProps.has(col.prop) && (row[col.prop] ?? '').toString().trim() === '')
    if (emptyCols.length > 0) {
      invalidRows.push({ rowIndex: index + 1, cols: emptyCols.map(c => c.label) })
    }
  })
  if (invalidRows.length > 0) {
    const msg = invalidRows.slice(0, 5).map(({ rowIndex, cols }) => `第${rowIndex}行：${cols.join('、')}为空`).join('；')
    ElMessage.warning(`存在空值，请填写完整后再导入。${invalidRows.length > 5 ? `（仅前5条）` : ''} ${msg}`)
    return
  }
  const validData = importTableData.value
    .map(row => ({
      PC: row['PC'] || '',
      产品组: row['产品组'] || '',
      PM: row['PM'] || '',
      项目名称: row['项目名称'] || '',
      项目代码: row['项目代码'] || '',
      厂区: row['厂区'] || '',
      线别: row['线别'] || '',
      制程: row['制程'] || '',
      制程周期: row['制程周期'] || ''
    }))
    .filter(row => (row['项目名称'] || '').trim() !== '' || (row['项目代码'] || '').trim() !== '')
  if (validData.length === 0) {
    ElMessage.warning('没有有效的数据（项目名称和项目代码不能同时为空）')
    return
  }
  // 导入表几行就按几行展开：每行 → 3 条（Plan Input / Real Input / Plan Output），不再前端去重，与「合并后 288 条」一致
  const itemTypes = ['Plan Input', 'Real Input', 'Plan Output']
  const expandedData = validData.flatMap(row =>
    itemTypes.map(item => ({ ...row, Item: item }))
  )
  const projectCount = validData.length

  isImporting.value = true
  const year = String(getPrimaryYear() || new Date().getFullYear())

  // 前端校验：避免提交的数据本身就违反 demand_plan_data 唯一索引
  const uniqueOk = validateDemandPlanDataUniqueIndex(expandedData, year, {
    getRowDisplay: (idx, r) => `项目第${Math.floor(idx / 3) + 1}行(${r?.Item || ''})`
  })
  if (!uniqueOk) {
    isImporting.value = false
    return
  }

  try {
    const res = await saveDemandPlanProjects(expandedData, year)
    importMergedData.value = expandedData
    await refreshDemandPlanAfterDialogSave()
    // 新增项目：库内先落主表行；拉良率并跑公式后，把本批项目（同项目代码下各制程/Item 行）整周写入 period_data，查询即见最终数
    await loadYieldDataByRange(false)
    applyPlanOutputFormulaForRange()
    const dateLabels = getDemandPlanFormulaDateLabels(tableData.value || [], null)
    const importedNameCodes = new Set(
      validData.map((rd) =>
        `${normKeyPartForMatch(rd['项目名称'])}\t${normKeyPartForMatch(rd['项目代码'])}`
      )
    )
    const rowsToPersist = (tableData.value || []).filter((r) =>
      importedNameCodes.has(
        `${normKeyPartForMatch(r['项目名称'])}\t${normKeyPartForMatch(r['项目代码'])}`
      )
    )
    if (rowsToPersist.length) {
      try {
        await persistDemandPlanFormulaRows(rowsToPersist, dateLabels, year)
      } catch (persistEx) {
        console.warn('[demandPlan] post-import formula persist failed', persistEx)
        ElMessage.warning('项目已导入，但 Plan Output 公式自动落库失败，请通过「变更数据」或调整良率后保存以落库')
      }
    }
    await refreshDemandPlanAfterDialogSave()
    const d = res?.data || res
    const inserted = d?.insertCount ?? 0
    const skipped = d?.skipCount ?? 0
    const msg = skipped > 0
      ? `已保存：新增 ${inserted} 条（${projectCount} 个项目），跳过重复 ${skipped} 条`
      : `已保存：新增 ${inserted} 条（${projectCount} 个项目）`
    ElMessage.success(msg)
    closeImportProjectDialog()
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isImporting.value = false
  }
}

// ========== 变更数据弹窗方法 ==========
/** 从 getDemandPlanDataByRange 等接口响应中解析行数组（变更数据弹窗专用，不依赖主表 tableData） */
const parseDemandPlanListResponse = (response) => {
  if (Array.isArray(response)) return response
  if (response?.data?.rows && Array.isArray(response.data.rows)) return response.data.rows
  if (response?.data && Array.isArray(response.data)) return response.data
  if (response?.data?.data && Array.isArray(response.data.data)) return response.data.data
  if (response?.result && Array.isArray(response.result)) return response.result
  return []
}

/** 变更弹窗 /change-data/dialog/list：一次解析 rows + yieldRows（Result.data 为 payload） */
function parseChangeDataDialogQueryResponse (response) {
  const inner = response?.data && typeof response.data === 'object' && !Array.isArray(response.data)
    ? response.data
    : response
  const rows = Array.isArray(inner?.rows) ? inner.rows : parseDemandPlanListResponse(response)
  const yieldRows = Array.isArray(inner?.yieldRows) ? inner.yieldRows : []
  return { rows, yieldRows }
}

const openChangeDataDialog = async (selectedPc = '') => {
  changeDataSelectedPc.value = selectedPc != null ? String(selectedPc).trim() : ''
  // 每次打开弹窗都恢复默认：锁定过期数据
  changeDataExpiredLockEnabled.value = true
  const [startYear, endYear] = getSelectedYearRange()
  if (startYear == null || endYear == null) {
    ElMessage.warning('请先选择月份范围')
    return
  }
  clearAllChangeDataHeaderFilters()
  clearChangeDataSessionEditCache()
  changeDataShowModifiedOnly.value = false
  changeDataMonthRange.value = getChangeDataDefaultMonthRange(new Date())
  rebuildChangeDataDialogColumnsByMonthRange()
  changeDataTableData.value = []
  changeDataOriginalData.value = []
  changeDataPageNum.value = 1
  changeDataUndoStack.value = []
  changeDataRedoStack.value = []
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  setChangeDataSelectionSingle(0, 0)
  isRefreshingChangeData.value = true
  changeDataDialogVisible.value = true
  await nextTick()
  try {
    const planResponse = await getDemandPlanChangeDialogData(startYear, endYear, null, changeDataSelectedPc.value || null)
    const { rows, yieldRows } = parseChangeDataDialogQueryResponse(planResponse)
    yieldTableData.value = augmentYieldRowsWithFormulaBufferWeeks(Array.isArray(yieldRows) ? yieldRows : [])
    yieldPageNum.value = 1
    fillChangeDataWithDefaultData(changeDataSelectedPc.value, rows)
  } catch (e) {
    ElMessage.error('加载变更数据失败: ' + (e.message || e.response?.data?.message || '未知错误'))
    try {
      yieldTableData.value = []
    } catch (_) { /* 忽略 */ }
    fillChangeDataWithDefaultData(changeDataSelectedPc.value, [])
  } finally {
    isRefreshingChangeData.value = false
  }
  await nextTick()
  if (changeDataTableWrapper.value) changeDataTableWrapper.value.focus()
}

const refreshChangeDataDialogData = async () => {
  if (!changeDataDialogVisible.value) return
  const [startYear, endYear] = getSelectedYearRange()
  if (startYear == null || endYear == null) {
    ElMessage.warning('请先选择月份范围')
    return
  }
  isRefreshingChangeData.value = true
  try {
    const planResponse = await getDemandPlanChangeDialogData(startYear, endYear, null, changeDataSelectedPc.value || null)
    const { rows, yieldRows } = parseChangeDataDialogQueryResponse(planResponse)
    yieldTableData.value = augmentYieldRowsWithFormulaBufferWeeks(Array.isArray(yieldRows) ? yieldRows : [])
    yieldPageNum.value = 1
    fillChangeDataWithDefaultData(changeDataSelectedPc.value, rows)
  } catch (e) {
    ElMessage.error('刷新变更数据失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isRefreshingChangeData.value = false
  }
}

const openChangeDataPcSelectDialog = () => {
  const options = changeDataPcOptions.value || []
  if (!options.length) {
    ElMessage.warning('当前切片器无可选PC，请先查询加载数据')
    return
  }
  const selectedFromSlicer = detailSlicerSelections.PC && detailSlicerSelections.PC.size === 1
    ? Array.from(detailSlicerSelections.PC)[0]
    : ''
  changeDataPcCandidate.value = selectedFromSlicer || changeDataSelectedPc.value || options[0] || ''
  importEntryDialogVisible.value = false
  changeDataPcSelectDialogVisible.value = true
}

const selectChangeDataPcAndOpen = async (pc) => {
  const p = (pc || '').toString().trim()
  if (!p) return
  changeDataPcCandidate.value = p
  changeDataPcSelectDialogVisible.value = false
  await openChangeDataDialog(p)
}

const isProjectLinkColumn = (prop) => prop === 'PC' || prop === '项目名称' || prop === '项目代码'

const openChangeDataDialogByProject = async (row, prop) => {
  if (!isProjectLinkColumn(prop)) return
  const raw = row?.[prop]
  const keyword = toDetailFilterKey(raw)
  if (keyword === DETAIL_EMPTY_FILTER_KEY) {
    ElMessage.warning(`${prop} 为空，无法按该字段筛选`)
    return
  }
  // 从首页点击“项目名称/项目代码”进入时，不限制单 PC，仅按点击字段筛选
  const selectedPc = prop === 'PC' ? (row?.PC || '') : ''
  await openChangeDataDialog(selectedPc)
  const full = getChangeDataHeaderUniqueKeys(prop)
  if (!full.includes(keyword)) {
    ElMessage.warning(`未在变更数据中匹配到该${prop}`)
    return
  }
  changeDataHeaderFilterAllowed[prop] = new Set([keyword])
  changeDataPageNum.value = 1
  ElMessage.success(`已按照 ${prop}：${displayDetailFilterKey(keyword)} 进行筛选`)
}

const closeChangeDataDialog = () => {
  isRefreshingChangeData.value = false
  clearAllChangeDataHeaderFilters()
  clearChangeDataSessionEditCache()
  changeDataShowModifiedOnly.value = false
  changeDataMonthRange.value = []
  changeDataDialogVisible.value = false
  changeDataTableData.value = []
  changeDataOriginalData.value = []
  changeDataColumns.value = []
  changeDataPageNum.value = 1
  changeDataUndoStack.value = []
  changeDataRedoStack.value = []
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  changeDataEditingProp.value = ''
  changeDataSelectedPc.value = ''
  changeDataExpiredLockEnabled.value = true
  setChangeDataSelectionSingle(0, 0)
  // 取消/关闭时丢弃弹窗内可能对来源 map 的编辑，主表底色回到「当前主表行 + 库 period_cell_source」一致状态
  reconcilePlanOutputCellSourcesAfterLoad()
}

// ========== 变更数据修改记录弹窗 ==========
function safeJsonParse (s, fallback) {
  try {
    if (s == null || s === '') return fallback
    return JSON.parse(s)
  } catch (_) {
    return fallback
  }
}

// demand_plan_data 唯一索引：
// (year, pc, product_group, pm, project_name, project_code, site, line_type, process, item)
function normalizeKeyPart (v) {
  if (v == null) return ''
  return String(v).replace(/\u00A0/g, ' ').replace(/\s+/g, ' ').trim()
}

function buildDemandPlanDataUniqueIndexKey (year, row) {
  const y = parseInt(String(year ?? ''), 10)
  return [
    Number.isNaN(y) ? String(year ?? '') : y,
    normalizeKeyPart(row?.PC),
    normalizeKeyPart(row?.['产品组']),
    normalizeKeyPart(row?.PM),
    normalizeKeyPart(row?.['项目名称']),
    normalizeKeyPart(row?.['项目代码']),
    normalizeKeyPart(row?.['厂区']),
    normalizeKeyPart(row?.['线别']),
    normalizeKeyPart(row?.['制程']),
    normalizeKeyPart(row?.Item)
  ].join('\t')
}

function validateDemandPlanDataUniqueIndex (rows, year, options = {}) {
  const seen = new Map()
  const duplicates = []

  ;(rows || []).forEach((row, idx) => {
    const key = buildDemandPlanDataUniqueIndexKey(year, row)
    if (!seen.has(key)) seen.set(key, idx)
    else duplicates.push({ firstIdx: seen.get(key), idx, key })
  })

  if (duplicates.length === 0) return true

  const firstDup = duplicates[0]
  const firstRow = rows?.[firstDup?.idx] || rows?.[firstDup?.firstIdx] || {}
  const msg = [
    '提交前校验失败：检测到重复唯一索引键',
    `PC: ${normalizeKeyPart(firstRow?.PC)}`,
    `产品组: ${normalizeKeyPart(firstRow?.['产品组'])}`,
    `PM: ${normalizeKeyPart(firstRow?.PM)}`,
    `项目名称: ${normalizeKeyPart(firstRow?.['项目名称'])}`,
    `项目代码: ${normalizeKeyPart(firstRow?.['项目代码'])}`,
    `厂区: ${normalizeKeyPart(firstRow?.['厂区'])}`,
    `线别: ${normalizeKeyPart(firstRow?.['线别'])}`,
    `制程: ${normalizeKeyPart(firstRow?.['制程'])}`,
    '重复了'
  ].join('；')

  ElMessage.warning(msg)
  return false
}

// 变更项目：会对一个“项目(8列去重键)”下的多条 Item 行一起改 base 字段，
// 因此需要校验：本次更新后的唯一索引键，是否会与当前库中“未被替换的行”冲突，
// 或者本次更新内部会映射到同一个唯一索引键。
function validateDemandPlanProjectChangeUniqueIndex (changedRows, year) {
  const yearStr = String(year ?? '')
  const sourceRows = (tableData.value || []).filter(r => (r.year || '').toString() === yearStr)
  if (sourceRows.length === 0) {
    ElMessage.warning('当前年份投产明细数据未加载，无法在前端完整校验唯一索引，仍将提交到后端。')
    return true
  }

  const buildBaseKey8 = (r) => [
    normalizeKeyPart(r?.PC),
    normalizeKeyPart(r?.['产品组']),
    normalizeKeyPart(r?.PM),
    normalizeKeyPart(r?.['项目名称']),
    normalizeKeyPart(r?.['项目代码']),
    normalizeKeyPart(r?.['厂区']),
    normalizeKeyPart(r?.['线别']),
    normalizeKeyPart(r?.['制程'])
  ].join('\t')

  const baseKeyToRows = new Map()
  const currentUniqueKeys = new Set()
  sourceRows.forEach(r => {
    const baseKey8 = buildBaseKey8(r)
    if (!baseKeyToRows.has(baseKey8)) baseKeyToRows.set(baseKey8, [])
    baseKeyToRows.get(baseKey8).push(r)

    const uk = buildDemandPlanDataUniqueIndexKey(year, r)
    currentUniqueKeys.add(uk)
  })

  const keysToReplace = new Set() // 将被更新离开的旧唯一键
  const newKeyCounts = new Map() // 更新后唯一键 -> 命中的“旧行数量”

  ;(changedRows || []).forEach((changedRow, changedIdx) => {
    const oldBase = {
      PC: changedRow?.__old_PC ?? '',
      '产品组': changedRow?.__old_产品组 ?? '',
      PM: changedRow?.__old_PM ?? '',
      '项目名称': changedRow?.__old_项目名称 ?? '',
      '项目代码': changedRow?.__old_项目代码 ?? '',
      '厂区': changedRow?.__old_厂区 ?? '',
      '线别': changedRow?.__old_线别 ?? '',
      '制程': changedRow?.__old_制程 ?? ''
    }
    const oldBaseKey8 = buildBaseKey8(oldBase)
    const matchedRows = baseKeyToRows.get(oldBaseKey8) || []
    if (matchedRows.length === 0) return

    const newBase = {
      PC: changedRow?.PC ?? '',
      '产品组': changedRow?.['产品组'] ?? '',
      PM: changedRow?.PM ?? '',
      '项目名称': changedRow?.['项目名称'] ?? '',
      '项目代码': changedRow?.['项目代码'] ?? '',
      '厂区': changedRow?.['厂区'] ?? '',
      '线别': changedRow?.['线别'] ?? '',
      '制程': changedRow?.['制程'] ?? ''
    }

    matchedRows.forEach(oldRow => {
      const oldUk = buildDemandPlanDataUniqueIndexKey(year, oldRow)
      keysToReplace.add(oldUk)

      const newUk = buildDemandPlanDataUniqueIndexKey(year, {
        ...oldRow,
        ...newBase
      })
      const prev = newKeyCounts.get(newUk) || 0
      newKeyCounts.set(newUk, prev + 1)
    })
  })

  const duplicateFinalKeys = Array.from(newKeyCounts.entries())
    .filter(([_, cnt]) => cnt > 1)
    .map(([k]) => k)

  const collisionExistingKeys = Array.from(newKeyCounts.keys())
    .filter(newUk => currentUniqueKeys.has(newUk) && !keysToReplace.has(newUk))

  if (duplicateFinalKeys.length === 0 && collisionExistingKeys.length === 0) return true

  const parseUk = (uk) => {
    const parts = String(uk).split('\t')
    return {
      year: parts[0],
      pc: parts[1],
      productGroup: parts[2],
      pm: parts[3],
      projectName: parts[4],
      projectCode: parts[5],
      site: parts[6],
      lineType: parts[7],
      process: parts[8],
      item: parts[9]
    }
  }

  const groupByBase = (keys) => {
    const map = new Map()
    ;(keys || []).forEach((uk) => {
      const p = parseUk(uk)
      const baseKey = [
        p.year, p.pc, p.productGroup, p.pm, p.projectName, p.projectCode, p.site, p.lineType, p.process
      ].join('\t')
      if (!map.has(baseKey)) {
        map.set(baseKey, {
          ...p,
          items: new Set()
        })
      }
      map.get(baseKey).items.add(p.item)
    })
    return Array.from(map.values())
  }

  const formatGroup = (g) => {
    // 简化提示：不展示 item 列表，只给出冲突定位所需的项目维度
    return `${g.year}/${g.pc}/${g.projectCode}/${g.site}/${g.lineType}/${g.process}`
  }

  const collisionGroups = groupByBase(collisionExistingKeys)
  const duplicateGroups = groupByBase(duplicateFinalKeys)

  if (collisionGroups.length > 0) {
    const preview = collisionGroups.slice(0, 2).map(formatGroup).join('；')
    const tail = collisionGroups.length > 2 ? `（共 ${collisionGroups.length} 处）` : ''
    ElMessage.warning(`变更项目校验失败：唯一索引与现有数据冲突。冲突示例：${preview}${tail}`)
    return false
  }

  if (duplicateGroups.length > 0) {
    const preview = duplicateGroups.slice(0, 2).map(formatGroup).join('；')
    const tail = duplicateGroups.length > 2 ? `（共 ${duplicateGroups.length} 处）` : ''
    ElMessage.warning(`变更项目校验失败：本次变更生成重复唯一索引。冲突示例：${preview}${tail}`)
    return false
  }

  ElMessage.warning('提交前校验失败：变更项目会触发唯一索引冲突，请调整后重试。')
  return false
}

function parseChangeDataLogListResponse (res) {
  const inner = res?.data !== undefined ? res.data : res
  if (inner && typeof inner === 'object' && Array.isArray(inner.list)) {
    return {
      list: inner.list,
      total: Number(inner.total) || 0
    }
  }
  if (Array.isArray(inner)) {
    return { list: inner, total: inner.length }
  }
  return { list: [], total: 0 }
}

const CHANGE_LOG_QUERY_MIN_YEAR = 2000
const CHANGE_LOG_QUERY_MAX_YEAR = 2100

const loadChangeDataLogList = async (useMask = true) => {
  if (useMask) return withDemandPlanMask(() => loadChangeDataLogList(false))
  changeDataLogLoading.value = true
  try {
    const params = {
      startYear: CHANGE_LOG_QUERY_MIN_YEAR,
      endYear: CHANGE_LOG_QUERY_MAX_YEAR,
      pageNum: changeDataLogPageNum.value,
      pageSize: changeDataLogPageSize.value
    }
    const ts = changeDataLogTimeStart.value
    const te = changeDataLogTimeEnd.value
    if (ts && te) {
      params.timeStart = ts
      params.timeEnd = te
    }
    const res = await getDemandPlanChangeDataLogList(params)
    const { list, total } = parseChangeDataLogListResponse(res)
    changeDataLogList.value = list || []
    changeDataLogTotal.value = total
  } catch (e) {
    ElMessage.error('加载修改记录失败: ' + (e.message || e.response?.data?.message || '未知错误'))
    changeDataLogList.value = []
    changeDataLogTotal.value = 0
  } finally {
    changeDataLogLoading.value = false
  }
}

/** 开始/结束时间选择完成（两者都有值）时自动查询，通常发生在选完结束时刻后 */
const onChangeDataLogTimePickerChange = () => {
  const ts = changeDataLogTimeStart.value
  const te = changeDataLogTimeEnd.value
  if (ts && te) {
    changeDataLogPageNum.value = 1
    loadChangeDataLogList()
  }
}

const queryChangeDataLogList = () => {
  const ts = changeDataLogTimeStart.value
  const te = changeDataLogTimeEnd.value
  if ((ts && !te) || (!ts && te)) {
    ElMessage.warning('请同时选择开始时间与结束时间，或清空后再查询')
    return
  }
  changeDataLogPageNum.value = 1
  loadChangeDataLogList()
}

const clearChangeDataLogTimeFilter = () => {
  changeDataLogTimeStart.value = null
  changeDataLogTimeEnd.value = null
  changeDataLogPageNum.value = 1
  loadChangeDataLogList()
}

const handleChangeDataLogPageChange = (p) => {
  changeDataLogPageNum.value = p
  loadChangeDataLogList()
}

const handleChangeDataLogPageSizeChange = () => {
  changeDataLogPageNum.value = 1
  loadChangeDataLogList()
}

const openChangeDataLogDialog = async (monthRange = null) => {
  exportNodeMonthRange.value = Array.isArray(monthRange) && monthRange.length === 2 ? [...monthRange] : null
  changeDataLogDialogVisible.value = true
  changeDataLogDetailDialogVisible.value = false
  changeDataLogDetailRows.value = []
  changeDataLogDetail.value = null
  changeDataLogPageNum.value = 1
  changeDataLogTimeStart.value = null
  changeDataLogTimeEnd.value = null
  await loadChangeDataLogList()
}

const closeChangeDataLogDialog = () => {
  changeDataLogDialogVisible.value = false
}

const formatChangedKeysPreview = (changedKeysJson) => {
  const keys = safeJsonParse(changedKeysJson, [])
  if (!Array.isArray(keys) || keys.length === 0) return '-'
  const preview = keys
    .slice(0, 6)
    .map(k => getDateColumnDisplayLabel(k))
    .filter(Boolean)
  const extra = keys.length > 6 ? ` +${keys.length - 6}` : ''
  return preview.join(', ') + extra
}

const changeDataLogTableRowClassName = ({ row }) => (row?.obsolete ? 'change-data-log-row-obsolete' : '')
const getDemandPlanItemDisplayRank = (item) => {
  const s = String(item || '').trim().toLowerCase()
  if (s === 'plan input') return 1
  if (s === 'real input') return 2
  if (s === 'plan output') return 3
  return 99
}

const confirmRestoreFromChangeLog = async (logId) => {
  if (logId == null || logId === '') return
  try {
    const previewRes = await getDemandPlanChangeDataLogRestorePreview(logId)
    const preview = previewRes?.data && typeof previewRes.data === 'object' ? previewRes.data : (previewRes?.data || previewRes)
    changeDataRestoreTargetLogId.value = logId
    changeDataRestorePreview.value = preview || {}
    changeDataRestorePreviewRows.value = (Array.isArray(preview?.rows) ? preview.rows : []).map(r => ({
      ...r,
      label: getDateColumnDisplayLabel(r?.key) || r?.label || r?.key || '-'
    }))
    changeDataRestorePreviewDialogVisible.value = true
  } catch (e) {
    ElMessage.error('加载恢复预览失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  }
}

const closeChangeDataRestorePreviewDialog = () => {
  changeDataRestorePreviewDialogVisible.value = false
}

const submitRestoreFromChangeLog = async () => {
  const logId = changeDataRestoreTargetLogId.value
  if (logId == null || logId === '') return
  try {
    const res = await restoreDemandPlanChangeDataLog(logId)
    const inner = res?.data !== undefined ? res.data : res
    const n = inner?.markedObsoleteCount ?? inner?.data?.markedObsoleteCount
    const rolledBackOps = inner?.rolledBackOperations ?? inner?.data?.rolledBackOperations
    const rolledBackCount = Array.isArray(rolledBackOps) ? rolledBackOps.length : null
    const restoredRows = inner?.restoredRows ?? inner?.data?.restoredRows
    const prefix = typeof restoredRows === 'number' && restoredRows > 1 ? `已回滚 ${restoredRows} 行数据` : '已回滚数据'
    const batchTip = typeof rolledBackCount === 'number' && rolledBackCount > 0 ? `（共 ${rolledBackCount} 个批次）` : ''
    ElMessage.success(typeof n === 'number' && n > 0 ? `${prefix}${batchTip}，已置灰 ${n} 条记录` : `${prefix}${batchTip}`)
    closeChangeDataRestorePreviewDialog()
    await loadChangeDataLogList()
    await loadYearDataByRange(false)
    reconcilePlanOutputCellSourcesAfterLoad()
    if (changeDataLogDetailDialogVisible.value && changeDataLogDetail.value?.id === logId) {
      await openChangeDataLogDetail(logId)
    }
  } catch (e) {
    ElMessage.error('恢复失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  }
}

const openChangeDataLogDetail = async (id) => {
  if (!id) return
  changeDataLogDetailDialogVisible.value = true
  changeDataLogDetailRows.value = []
  changeDataLogDetail.value = null
  try {
    const res = await getDemandPlanChangeDataLogDetail(id)
    const detail = res?.data && typeof res.data === 'object' ? res.data : (res?.data || res)
    changeDataLogDetail.value = detail || {}

    const logRows = Array.isArray(detail?.rows) && detail.rows.length > 0
      ? detail.rows
      : [detail]
    const diffRows = []
    for (const r of logRows) {
      const changedKeys = safeJsonParse(r?.changedPeriodKeys, [])
      const beforeObj = safeJsonParse(r?.periodBefore, {})
      const afterObj = safeJsonParse(r?.periodAfter, {})
      const keys = Array.isArray(changedKeys) && changedKeys.length > 0
        ? changedKeys
        : Array.from(new Set([...(beforeObj ? Object.keys(beforeObj) : []), ...(afterObj ? Object.keys(afterObj) : [])]))
      keys.forEach((key) => {
        const beforeVal = beforeObj ? (beforeObj[key] ?? '') : ''
        const afterVal = afterObj ? (afterObj[key] ?? '') : ''
        const b = beforeVal === null || beforeVal === undefined ? '' : String(beforeVal)
        const a = afterVal === null || afterVal === undefined ? '' : String(afterVal)
        if (b === a) return
        diffRows.push({
          PC: r?.PC || '-',
          产品组: r?.产品组 || '-',
          PM: r?.PM || '-',
          项目名称: r?.项目名称 || '-',
          项目代码: r?.项目代码 || '-',
          Item: r?.Item || '-',
          厂区: r?.厂区 || '-',
          线别: r?.线别 || '-',
          制程: r?.制程 || '-',
          key,
          label: getDateColumnDisplayLabel(key),
          beforeVal: b,
          afterVal: a
        })
      })
    }
    diffRows.sort((a, b) => {
      const ka = `${a.PC}\t${a.产品组}\t${a.PM}\t${a.项目名称}\t${a.项目代码}\t${a.厂区}\t${a.线别}\t${a.制程}`
      const kb = `${b.PC}\t${b.产品组}\t${b.PM}\t${b.项目名称}\t${b.项目代码}\t${b.厂区}\t${b.线别}\t${b.制程}`
      if (ka !== kb) return ka.localeCompare(kb)
      const itemCmp = getDemandPlanItemDisplayRank(a.Item) - getDemandPlanItemDisplayRank(b.Item)
      if (itemCmp !== 0) return itemCmp
      const ia = (CHANGE_DATA_DATE_LABELS || []).indexOf(a.key)
      const ib = (CHANGE_DATA_DATE_LABELS || []).indexOf(b.key)
      if (ia === -1 && ib === -1) return a.key.localeCompare(b.key)
      if (ia === -1) return 1
      if (ib === -1) return -1
      return ia - ib
    })
    changeDataLogDetailRows.value = diffRows
  } catch (e) {
    ElMessage.error('加载变更明细失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  }
}

const closeChangeDataLogDetailDialog = () => {
  changeDataLogDetailDialogVisible.value = false
}

function clearChangeDataSessionEditCache () {
  changeDataSessionEditCache.clear()
}

function snapshotChangeDataSessionEditCache () {
  (changeDataTableData.value || []).forEach((row) => {
    const k = demandPlanStableRowKey(row)
    if (!k) return
    changeDataSessionEditCache.set(k, JSON.parse(JSON.stringify(row)))
  })
}

function collectChangeDataWeekKeysForCacheMerge (cachedRow, targetRow) {
  const set = new Set()
  getChangeDataFormulaBufferWeekLabels().forEach((wk) => set.add(wk))
  if (cachedRow) {
    Object.keys(cachedRow).forEach((k) => {
      if (isWeeklyPeriodLabel(k)) set.add(k)
    })
  }
  if (targetRow) {
    Object.keys(targetRow).forEach((k) => {
      if (isWeeklyPeriodLabel(k)) set.add(k)
    })
  }
  return set
}

function mergeChangeDataSessionCacheIntoRows (rows) {
  if (!changeDataSessionEditCache.size) return rows
  return (rows || []).map((row) => {
    const k = demandPlanStableRowKey(row)
    const cached = k ? changeDataSessionEditCache.get(k) : null
    if (!cached) return row
    const merged = { ...row }
    collectChangeDataWeekKeysForCacheMerge(cached, row).forEach((wk) => {
      if (Object.prototype.hasOwnProperty.call(cached, wk)) {
        merged[wk] = cached[wk] == null ? '' : String(cached[wk])
      }
    })
    if (cached._period_cell_source && typeof cached._period_cell_source === 'object') {
      merged._period_cell_source = JSON.parse(JSON.stringify(cached._period_cell_source))
    }
    if (typeof cached.yieldMatched === 'boolean') merged.yieldMatched = cached.yieldMatched
    if (cached.yieldMatchText != null && String(cached.yieldMatchText).trim() !== '') {
      merged.yieldMatchText = String(cached.yieldMatchText).trim()
    }
    return merged
  })
}

// 默认数据：变更弹窗数据与良率均由 /change-data/dialog/list 一次返回；此处只做灌表 + 快照，不跑公式
const fillChangeDataWithDefaultData = (selectedPc = '', sourceRows = null, options = {}) => {
  const preserveFilters = !!options?.preserveFilters
  const preserveModifiedOnly = !!options?.preserveModifiedOnly
  const preserveSessionEdits = !!options?.preserveSessionEdits
  const skipSuccessMessage = !!options?.skipSuccessMessage
  if (preserveSessionEdits && (changeDataTableData.value || []).length > 0) {
    snapshotChangeDataSessionEditCache()
  }
  const prevHeaderFilters = preserveFilters
    ? Object.fromEntries(Object.entries(changeDataHeaderFilterAllowed).map(([k, v]) => [k, new Set(v || [])]))
    : null
  const prevShowModifiedOnly = changeDataShowModifiedOnly.value
  if (!preserveFilters) clearAllChangeDataHeaderFilters()
  if (!preserveModifiedOnly) changeDataShowModifiedOnly.value = false
  const targetPc = selectedPc != null ? String(selectedPc).trim() : ''
  const allList = Array.isArray(sourceRows) ? sourceRows : []
  const list = targetPc
    ? allList.filter(row => String(row?.PC || '').trim() === targetPc)
    : allList
  const orderedList = sortDemandPlanRowsByDefault(list)
  if (orderedList.length === 0) {
    if (targetPc) ElMessage.warning(`PC「${targetPc}」暂无可变更数据`)
    else ElMessage.warning('当前所选年份范围内接口未返回可变更数据，请调整筛选或联系管理员')
    return
  }
  const rows = orderedList.map(row => {
    const newRow = {}
    changeDataDialogColumns.forEach(col => {
      const val = row[col.prop]
      newRow[col.prop] = val !== null && val !== undefined ? String(val) : ''
    })
    const dialogPropSet = new Set((changeDataDialogColumns || []).map(c => c?.prop).filter(Boolean))
    getChangeDataFormulaBufferWeekLabels().forEach((wk) => {
      if (dialogPropSet.has(wk)) return
      if (!isWeeklyPeriodLabel(wk)) return
      const val = row[wk]
      newRow[wk] = val !== null && val !== undefined ? String(val) : ''
    })
    // 与主表一致写入 year，否则来源 key 会误用年份范围首年
    if (row.year != null && String(row.year).trim() !== '') {
      newRow.year = String(row.year).trim()
    }
    if (row._period_cell_source && typeof row._period_cell_source === 'object') {
      newRow._period_cell_source = JSON.parse(JSON.stringify(row._period_cell_source))
    } else {
      newRow._period_cell_source = {}
    }
    // 保留后端返回的良率匹配结果，避免在弹窗填充阶段丢失
    if (typeof row.yieldMatched === 'boolean') {
      newRow.yieldMatched = row.yieldMatched
    }
    if (row.yieldMatchText != null && String(row.yieldMatchText).trim() !== '') {
      newRow.yieldMatchText = String(row.yieldMatchText).trim()
    }
    return newRow
  })
  const mergedRows = preserveSessionEdits ? mergeChangeDataSessionCacheIntoRows(rows) : rows
  // 与主表一致：来源以后端 list 下发的 _period_cell_source 为准，仅灌入 Map，不在弹窗填充时推断
  hydrateDemandPlanCellSourcesFromRows(mergedRows)
  changeDataTableData.value = mergedRows
  if (preserveFilters && prevHeaderFilters) {
    clearAllChangeDataHeaderFilters()
    const colPropSet = new Set((changeDataColumns.value || []).map(c => c?.prop).filter(Boolean))
    Object.entries(prevHeaderFilters).forEach(([prop, allowedSet]) => {
      if (!colPropSet.has(prop)) return
      const full = new Set(getChangeDataHeaderUniqueKeys(prop))
      const nextAllowed = Array.from(allowedSet || []).filter(k => full.has(k))
      if (nextAllowed.length === 0 || nextAllowed.length === full.size) return
      changeDataHeaderFilterAllowed[prop] = new Set(nextAllowed)
    })
    changeDataShowModifiedOnly.value = prevShowModifiedOnly
  }
  changeDataPageNum.value = 1
  changeDataUndoStack.value = []
  changeDataRedoStack.value = []
  if (changeDataSelectedCell.value.rowIndex >= rows.length) {
    setChangeDataSelectionSingle(Math.max(0, rows.length - 1), 0)
  }
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  // 首屏严格等于接口/库：打开/刷新/换月不重算公式；公式仅在用户编辑周格失焦、粘贴等路径触发（见 stopChangeDataEdit、handleChangeDataPaste）
  if (!preserveSessionEdits) {
    changeDataOriginalData.value = JSON.parse(JSON.stringify(changeDataTableData.value))
  }
  if (!skipSuccessMessage) {
    ElMessage.success(targetPc ? `已填充 PC「${targetPc}」共 ${rows.length} 行默认数据` : `已填充 ${rows.length} 行默认数据`)
  }
}

const saveChangeDataHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(changeDataTableData.value))
  changeDataUndoStack.value.push(snapshot)
  if (changeDataUndoStack.value.length > changeDataMaxHistorySize) changeDataUndoStack.value.shift()
  changeDataRedoStack.value = []
}

const undoLastChangeDataStep = () => {
  if (changeDataUndoStack.value.length === 0) {
    ElMessage.warning('暂无可撤销修改')
    return
  }
  const current = JSON.parse(JSON.stringify(changeDataTableData.value))
  changeDataRedoStack.value.push(current)
  changeDataTableData.value = JSON.parse(JSON.stringify(changeDataUndoStack.value.pop()))
  ElMessage.success('已撤销上一步修改')
}

const isChangeDataWeekEditableProp = (prop) => getChangeDataWeekLabels().includes(prop)
const sanitizeWeekNumericValue = (value) => {
  const digitsOnly = String(value ?? '').replace(/\D+/g, '')
  if (!digitsOnly) return ''
  const normalized = digitsOnly.replace(/^0+(?=\d)/, '')
  return normalized === '' ? '0' : normalized
}
const normalizeChangeDataWeekCell = (rowObj, prop) => {
  if (!rowObj || !isChangeDataWeekEditableProp(prop)) return
  rowObj[prop] = sanitizeWeekNumericValue(rowObj[prop])
}
const onChangeDataWeekInput = (event, rowObj, prop) => {
  if (!isChangeDataWeekPropEditable(prop)) return
  const sanitized = sanitizeWeekNumericValue(event?.target?.value ?? rowObj?.[prop] ?? '')
  rowObj[prop] = sanitized
  if (event?.target && event.target.value !== sanitized) {
    event.target.value = sanitized
  }
}

const startChangeDataEdit = (rowIndex, colIndex, prop) => {
  // 仅允许编辑周列，项目字段保持只读
  setChangeDataSelectionSingle(rowIndex, colIndex)
  if (!isChangeDataWeekPropEditable(prop)) {
    changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
    changeDataEditingProp.value = ''
    changeDataEditingInitialValue.value = ''
    nextTick(() => changeDataTableWrapper.value?.focus())
    return
  }
  const rowObj = changeDataTableData.value?.[rowIndex]
  // 记录进入编辑前快照：用于“撤销上一步修改”（仅针对单元格编辑）
  changeDataEditingSnapshot.value = JSON.parse(JSON.stringify(changeDataTableData.value))
  changeDataEditingCell.value = { rowIndex, colIndex }
  changeDataEditingProp.value = prop || ''
  changeDataEditingInitialValue.value = String(rowObj?.[prop] ?? '')
  nextTick(() => {
    const input = changeDataCellInput.value
    if (input && (Array.isArray(input) ? input[0] : input)) {
      const el = Array.isArray(input) ? input[0] : input
      el.focus()
      el.select()
    }
  })
}

const stopChangeDataEdit = () => {
  // 仅在值确实发生变化时，才打“手填”标记并触发重算/判色
  const rowIndex = changeDataEditingCell.value?.rowIndex ?? -1
  const prop = changeDataEditingProp.value
  const rowObj = changeDataTableData.value?.[rowIndex]
  if (rowIndex >= 0 && prop) normalizeChangeDataWeekCell(rowObj, prop)
  const curVal = String(rowObj?.[prop] ?? '')
  const changed = curVal !== changeDataEditingInitialValue.value
  const shouldRecalc = rowIndex >= 0 && prop && isChangeDataWeekEditableProp(prop) && changed
  if (changed && Array.isArray(changeDataEditingSnapshot.value)) {
    changeDataUndoStack.value.push(changeDataEditingSnapshot.value)
    if (changeDataUndoStack.value.length > changeDataMaxHistorySize) changeDataUndoStack.value.shift()
    changeDataRedoStack.value = []
  }
  if (shouldRecalc) {
    markDemandPlanManualFromEdit(rowObj, prop)
  }
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  changeDataEditingProp.value = ''
  changeDataEditingInitialValue.value = ''
  changeDataEditingSnapshot.value = null
  if (shouldRecalc) {
    // 下一帧再跑公式：确保手填标记已写入 demandPlanCellSourceMap，避免与公式 key 不一致时覆盖手填
    nextTick(() => {
      applyDemandPlanFormulaCascadeForChangeDataBlur(rowObj)
    })
  }
}

const handleChangeDataCellBlur = (rowIndex, colIndex, prop, rowObj) => {
  // 失焦立即结束编辑并触发重算，避免切换单元格时被后续点击打断
  stopChangeDataEdit()
}

const getChangeDataCellStyle = (row, prop) => {
  const strip = PLAN_OUTPUT_CELL_BG.rowDefault
  if (isRowItemPlanOutput(row)) {
    if (prop && isChangeDataWeekEditableProp(prop)) {
      const bg = getDemandPlanWeeklyCellBg(row, prop)
      if (bg) return { background: bg }
      return { background: strip }
    }
    return { background: strip }
  }
  if (prop && isChangeDataWeekEditableProp(prop)) {
    const bg = getDemandPlanWeeklyCellBg(row, prop)
    if (bg) return { background: bg }
  }
  return {}
}

const getDemandPlanDetailElCellStyle = ({ row, column }) => {
  const prop = column?.property
  const base = { fontSize: '13px', padding: '2px 12px', color: '#475569' }
  const colored = getChangeDataCellStyle(row, prop) || {}
  return { ...base, ...colored }
}

const handleChangeDataCellKeyDown = (event, rowIndex, colIndex) => {
  // 焦点在单元格 input 内时，由 input 上的处理器负责，避免冒泡到此再次 startChangeDataEdit
  if (event.target?.closest?.('input.cell-input')) return
  if (event.key === 'Enter') {
    // 变更数据弹窗中禁用 Enter，避免触发编辑或跳格
    event.preventDefault()
    event.stopPropagation()
    return
  }
  if (event.key === 'Tab') {
    event.preventDefault()
    moveToNextChangeDataCell(rowIndex, colIndex, false)
  }
}

const moveToChangeDataCell = (rowIndex, colIndex) => {
  const cols = changeDataVisibleColumns.value
  if (!cols?.length) return
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= changeDataTableData.value.length) return
  if (colIndex >= cols.length) colIndex = cols.length - 1
  const page = Math.floor(rowIndex / changeDataPageSize.value) + 1
  if (page !== changeDataPageNum.value) changeDataPageNum.value = page
  const prop = cols[colIndex]?.prop
  startChangeDataEdit(rowIndex, colIndex, prop)
}

const moveToNextChangeDataCell = (rowIndex, colIndex, isEnter) => {
  const cols = changeDataVisibleColumns.value
  if (!cols?.length) return
  stopChangeDataEdit()
  let nextRow = rowIndex
  let nextCol = colIndex + 1
  if (isEnter) {
    nextRow = rowIndex + 1
    nextCol = colIndex
  }
  if (nextCol >= cols.length) {
    nextCol = 0
    nextRow++
  }
  if (nextRow >= changeDataTableData.value.length) nextRow = changeDataTableData.value.length - 1
  while (nextRow >= 0 && nextRow < changeDataTableData.value.length) {
    const p = cols[nextCol]?.prop
    if (isChangeDataWeekPropEditable(p)) break
    nextCol++
    if (nextCol >= cols.length) {
      nextCol = 0
      nextRow++
      if (nextRow >= changeDataTableData.value.length) {
        nextRow = changeDataTableData.value.length - 1
        break
      }
    }
  }
  const page = Math.floor(nextRow / changeDataPageSize.value) + 1
  if (page !== changeDataPageNum.value) changeDataPageNum.value = page
  startChangeDataEdit(nextRow, nextCol, cols[nextCol].prop)
}

function applyChangeDataBulkScalarToEditableWeekSelection (rawScalar, { skipHistory = false } = {}) {
  if (!skipHistory) saveChangeDataHistory()
  const cols = changeDataVisibleColumns.value
  const rowsData = changeDataTableData.value
  if (!cols?.length || !rowsData?.length) return { filled: 0 }
  const { r1, r2, c1, c2 } = getChangeDataSelectionBounds()
  const isClear = rawScalar === '' || rawScalar == null || (typeof rawScalar === 'string' && rawScalar.trim() === '')
  const val = isClear ? '' : sanitizeWeekNumericValue(String(rawScalar).replace(/\n/g, ' '))
  const touchedRowObjs = new Set()
  let filled = 0
  for (let r = r1; r <= r2; r++) {
    if (r < 0 || r >= rowsData.length) continue
    for (let c = c1; c <= c2; c++) {
      if (c < 0 || c >= cols.length) continue
      const prop = cols[c]?.prop
      if (!isChangeDataWeekPropEditable(prop)) continue
      rowsData[r][prop] = val
      const rowObj = rowsData[r]
      markDemandPlanManualFromEdit(rowObj, prop)
      touchedRowObjs.add(rowObj)
      filled++
    }
  }
  const mergedTouch = new Set()
  touchedRowObjs.forEach((ro) => {
    expandChangeDataFormulaTouchRows(rowsData, ro).forEach((rr) => mergedTouch.add(rr))
  })
  if (mergedTouch.size > 0) {
    applyDemandPlanFormulaCascade([...mergedTouch], getChangeDataFormulaBufferWeekLabels())
  }
  return { filled }
}

function applyChangeDataPasteFromText (text) {
  saveChangeDataHistory()
  if (!text) return
  const rows = parsePasteAsRows(text)
  // 不过滤任何行，保证粘贴后行数与来源一致（如 63 行即显示 63 行；整行空单元格也保留）
  const lines = rows
  if (lines.length === 0) return
  const { r1, r2, c1, c2 } = getChangeDataSelectionBounds()
  const scalarRaw = getChangeDataScalarPasteRawValue(lines)
  if (scalarRaw !== null) {
    const val = sanitizeWeekNumericValue(String(scalarRaw).replace(/\n/g, ' '))
    const { filled } = applyChangeDataBulkScalarToEditableWeekSelection(val, { skipHistory: true })
    if (filled > 0) {
      ElMessage.success(`已将相同内容粘贴至 ${filled} 个周格`)
    } else {
      ElMessage.warning('当前选区内没有可编辑的周列')
    }
    return
  }
  // 计算起始位置：在“筛选后的可见行”列表中的下标，粘贴沿着可见行顺序往下填充
  const visibleIndexes = (visibleChangeDataIndexes.value || []).filter(i => i >= 0 && i < changeDataTableData.value.length)
  const currentRealRow = r1
  const pageOffset = (changeDataPageNum.value - 1) * changeDataPageSize.value
  let visiblePos = visibleIndexes.indexOf(currentRealRow)
  if (visiblePos === -1) {
    // 选中行不在当前筛选结果中：从当前页第一行开始；若当前页无行，则从整体第一行开始
    visiblePos = pageOffset < visibleIndexes.length ? pageOffset : 0
  }
  const startCol = c1
  let maxCols = 0
  lines.forEach(row => { if (row.length > maxCols) maxCols = row.length })
  const cols = changeDataVisibleColumns.value
  const touchedRowObjs = new Set()
  // 实际需要写入的行数：仅在“可见行”范围内写入，超出的部分丢弃，避免越界
  lines.forEach((rowCells, lineIndex) => {
    const visIndex = visiblePos + lineIndex
    if (visIndex < 0 || visIndex >= visibleIndexes.length) return
    const rowIndex = visibleIndexes[visIndex]
    if (rowIndex < 0 || rowIndex >= changeDataTableData.value.length) return
    if (rowIndex < 0 || rowIndex >= changeDataTableData.value.length) return
    rowCells.forEach((cell, cellIndex) => {
      const colIndex = startCol + cellIndex
      if (colIndex >= 0 && colIndex < cols.length) {
        const prop = cols[colIndex].prop
        if (!isChangeDataWeekPropEditable(prop)) return
        // 周列仅保留数字字符，并去掉前导 0（如 0098 -> 98）
        const val = sanitizeWeekNumericValue(String(cell).replace(/\n/g, ' '))
        changeDataTableData.value[rowIndex][prop] = val
        const rowObj = changeDataTableData.value[rowIndex]
        markDemandPlanManualFromEdit(rowObj, prop)
        touchedRowObjs.add(rowObj)
      }
    })
  })
  const mergedTouch = new Set()
  touchedRowObjs.forEach((ro) => {
    expandChangeDataFormulaTouchRows(changeDataTableData.value, ro).forEach((r) => mergedTouch.add(r))
  })
  if (mergedTouch.size > 0) {
    applyDemandPlanFormulaCascade([...mergedTouch], getChangeDataFormulaBufferWeekLabels())
  }
  ElMessage.success(`已粘贴 ${lines.length} 行 × ${maxCols} 列数据`)
}

const handleChangeDataPaste = (event) => {
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  applyChangeDataPasteFromText(text)
}

const handleChangeDataKeyDown = (event) => {
  if ((event.ctrlKey || event.metaKey) && (event.key === 'c' || event.key === 'C')) {
    event.preventDefault()
    copyChangeDataSelectionToClipboard()
    return
  }
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    undoLastChangeDataStep()
  }
  if ((event.ctrlKey || event.metaKey) && event.key === 'y') {
    event.preventDefault()
    if (changeDataRedoStack.value.length === 0) return
    const current = JSON.parse(JSON.stringify(changeDataTableData.value))
    changeDataUndoStack.value.push(current)
    changeDataTableData.value = JSON.parse(JSON.stringify(changeDataRedoStack.value.pop()))
    ElMessage.success('已重做')
  }
}

function closeChangeDataContextMenu () {
  changeDataContextMenu.value.visible = false
}

function onChangeDataTableContextMenu (event) {
  stopChangeDataEdit()
  const td = event.target?.closest?.('td[data-change-col]')
  if (td) {
    const ri = Number(td.dataset.changeRow)
    const ci = Number(td.dataset.changeCol)
    if (!Number.isNaN(ri) && !Number.isNaN(ci)) {
      const c = clampChangeDataCoord(ri, ci)
      // 右键落在当前矩形选区内：保留多行多列选区；落在选区外：以该格为新的单格选区
      if (!isChangeDataCellInSelection(c.rowIndex, c.colIndex)) {
        setChangeDataSelectionSingle(c.rowIndex, c.colIndex)
      }
    }
  }
  const MENU_W = 168
  const MENU_H = 176
  let x = event.clientX
  let y = event.clientY
  x = Math.max(8, Math.min(x, window.innerWidth - MENU_W - 8))
  y = Math.max(8, Math.min(y, window.innerHeight - MENU_H - 8))
  changeDataContextMenu.value = { visible: true, x, y }
}

async function onChangeDataCtxMenuCopy () {
  closeChangeDataContextMenu()
  await copyChangeDataSelectionToClipboard()
}

async function onChangeDataCtxMenuPaste () {
  closeChangeDataContextMenu()
  let text = ''
  try {
    text = await navigator.clipboard.readText()
  } catch (_) {
    ElMessage.error('无法读取剪贴板，请检查浏览器权限或使用 Ctrl+V 粘贴')
    return
  }
  applyChangeDataPasteFromText(text)
}

function onChangeDataCtxMenuClear () {
  closeChangeDataContextMenu()
  const { filled } = applyChangeDataBulkScalarToEditableWeekSelection('')
  if (filled > 0) {
    ElMessage.success(`已清空 ${filled} 个周格`)
  } else {
    ElMessage.warning('当前选区内没有可编辑的周列')
  }
}

function applyChangeDataFillZeroInSelection () {
  saveChangeDataHistory()
  const cols = changeDataVisibleColumns.value
  const rowsData = changeDataTableData.value
  if (!cols?.length || !rowsData?.length) return { clearedCount: 0, filledFormula: 0 }
  // 第一步：选区内可编辑周列全部清空，并触发公式重算（清空后部分格可能变为公式生成值）
  const { filled: clearedCount } = applyChangeDataBulkScalarToEditableWeekSelection('', { skipHistory: true })
  const { r1, r2, c1, c2 } = getChangeDataSelectionBounds()
  const touchedRowObjs = new Set()
  let filledFormula = 0
  // 第二步：在选区内查找所有公式生成值，统一填入 0
  for (let r = r1; r <= r2; r++) {
    if (r < 0 || r >= rowsData.length) continue
    for (let c = c1; c <= c2; c++) {
      if (c < 0 || c >= cols.length) continue
      const prop = cols[c]?.prop
      if (!isChangeDataWeekPropEditable(prop)) continue
      const rowObj = rowsData[r]
      if (!isChangeDataFormulaValueWeekCell(rowObj, prop)) continue
      const curStr = rowObj[prop] == null ? '' : String(rowObj[prop]).trim()
      if (curStr === '0') continue
      rowObj[prop] = '0'
      markDemandPlanManualFromEdit(rowObj, prop)
      touchedRowObjs.add(rowObj)
      filledFormula++
    }
  }
  if (touchedRowObjs.size > 0) {
    const mergedTouch = new Set()
    touchedRowObjs.forEach((ro) => {
      expandChangeDataFormulaTouchRows(rowsData, ro).forEach((rr) => mergedTouch.add(rr))
    })
    if (mergedTouch.size > 0) {
      applyDemandPlanFormulaCascade([...mergedTouch], getChangeDataFormulaBufferWeekLabels())
    }
  }
  return { clearedCount, filledFormula }
}

function onChangeDataCtxMenuFillZero () {
  closeChangeDataContextMenu()
  const { clearedCount, filledFormula } = applyChangeDataFillZeroInSelection()
  if (clearedCount === 0) {
    ElMessage.warning('当前选区内没有可编辑的周列')
    return
  }
  if (filledFormula > 0) {
    ElMessage.success(`已清空选区 ${clearedCount} 个周格；已对 ${filledFormula} 个公式生成格填入 0`)
  } else {
    ElMessage.success(`已清空选区 ${clearedCount} 个周格；选区内无公式生成值，未填入 0`)
  }
}

const insertChangeDataRowAbove = (rowIndex) => {
  saveChangeDataHistory()
  const newRow = {}
  changeDataDialogColumns.forEach(col => { newRow[col.prop] = '' })
  const yRef = changeDataTableData.value[rowIndex]?.year ?? changeDataTableData.value[rowIndex + 1]?.year
  if (yRef != null && String(yRef).trim() !== '') newRow.year = String(yRef).trim()
  else {
    const py = getPrimaryYear()
    if (py != null) newRow.year = String(py)
  }
  changeDataTableData.value.splice(rowIndex, 0, newRow)
  setChangeDataSelectionSingle(rowIndex, 0)
  ElMessage.success('已在上方插入一行')
}

const deleteChangeDataRow = (rowIndex) => {
  if (changeDataTableData.value.length <= 1) {
    ElMessage.warning('至少需要保留一行数据')
    return
  }
  saveChangeDataHistory()
  changeDataTableData.value.splice(rowIndex, 1)
  if (changeDataSelectedCell.value.rowIndex >= changeDataTableData.value.length) {
    setChangeDataSelectionSingle(Math.max(0, changeDataTableData.value.length - 1), changeDataSelectedCell.value.colIndex)
  }
  if (changeDataEditingCell.value.rowIndex >= changeDataTableData.value.length) {
    changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  }
  ElMessage.success('已删除该行')
}

const confirmChangeData = async () => {
  stopChangeDataEdit()
  await nextTick()
  const hasAnyValidRow = (changeDataTableData.value || []).some((row) =>
    changeDataColumns.value.some((col) => {
      const v = row[col.prop]
      return v !== '' && v != null && v !== undefined
    })
  )
  if (!hasAnyValidRow) {
    ElMessage.warning('请至少填写一行有效数据')
    return
  }
  // 编辑过程中已在周格失焦/粘贴等处跑全量公式；保存仅提交当前表格，不在此再跑一遍，也不走后端全量重算
  const weekLabels = getChangeDataWeekLabels()
  const nonWeekCols = (changeDataDialogColumns || []).map(c => c?.prop).filter(p => p && !isWeeklyPeriodLabel(p))
  const originalList = Array.isArray(changeDataOriginalData.value) ? changeDataOriginalData.value : []
  const origByKey = new Map()
  originalList.forEach((or) => {
    const k = demandPlanStableRowKey(or)
    if (k) origByKey.set(k, or)
  })

  // 与打开弹窗时的快照对比，只提交「有变更」的行；匹配键为业务稳定键（避免仅按行号对照时排序/插行错位）
  const rowsToSubmit = (changeDataTableData.value || []).filter((row) => {
    const hasAny = changeDataColumns.value.some((col) => {
      const v = row[col.prop]
      return v !== '' && v != null && v !== undefined
    })
    if (!hasAny) return false
    const k = demandPlanStableRowKey(row)
    const orig = k ? origByKey.get(k) : null
    const changedWeekKeys = weekLabels.filter((w) => {
      const a = row[w] != null ? String(row[w]) : ''
      const b = orig && orig[w] != null ? String(orig[w]) : ''
      return a !== b
    })
    const changedNonWeek = nonWeekCols.some((prop) => {
      const a = row[prop] != null ? String(row[prop]) : ''
      const b = orig && orig[prop] != null ? String(orig[prop]) : ''
      return a !== b
    })
    if (!orig && changedWeekKeys.length === 0 && !changedNonWeek) return false
    if (orig && changedWeekKeys.length === 0 && !changedNonWeek) return false
    return true
  })

  if (rowsToSubmit.length === 0) {
    ElMessage.info('未检测到变更内容，无需提交')
    return
  }

  // 调试：只打印本次「实际发生变更并将提交」的行 key + 良率所有 key（便于复制排查匹配）
  const year = String(getPrimaryYear() || new Date().getFullYear())

  // 前端校验：避免提交的数据本身就违反 demand_plan_data 唯一索引
  const uniqueOk = validateDemandPlanDataUniqueIndex(rowsToSubmit, year, {
    getRowDisplay: (idx, r) => `第${idx + 1}条(${r?.Item || ''})`
  })
  if (!uniqueOk) return

  debugPrintYieldAndDetailKeys({ year, detailRows: rowsToSubmit })

  // 与公式落库同一套 payload：周轴上每格值 + 非空格必有 manual/formula（buildDemandPlanPersistPayloadRows）
  const dataToSave = buildDemandPlanPersistPayloadRows(rowsToSubmit, weekLabels)
  isSubmittingChangeData.value = true
  try {
    const res = await saveDemandPlanChangeData(dataToSave, year)
    await refreshDemandPlanAfterDialogSave()
    const d = res?.data || res
    const inserted = d?.insertCount ?? 0
    const updated = d?.updateCount ?? 0
    const skipped = d?.skipCount ?? 0
    let msg = `变更数据已保存：新增 ${inserted} 条，更新 ${updated} 条`
    if (skipped > 0) msg += `，跳过重复 ${skipped} 条`
    ElMessage.success(msg)
    clearChangeDataSessionEditCache()
    closeChangeDataDialog()
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isSubmittingChangeData.value = false
  }
}

onMounted(async () => {
  // 不在此重复赋值 queryYear：与 setup 中 getDefaultMonthRange 一致即可，避免触发 watch 与首屏 load 并发导致筛选/切片器状态与「再点查询」不一致
  rebuildDateDrivenColumns()
  await withDemandPlanMask(async () => {
    await reloadDemandPlanMainTables()
    await loadLatestTemplateFile(false)
  })
  // 首次渲染时 TabBar 的选中条在 tab ref 就绪前就计算了，导致往左突；布局稳定后强制重算一次
  nextTick(() => {
    setTimeout(() => {
      demandPlanTabsRef.value?.tabNavRef?.tabBarRef?.update()
    }, 0)
  })
  window.addEventListener('mouseup', onChangeDataGlobalMouseUp, true)
})

onUnmounted(() => {
  window.removeEventListener('mouseup', onChangeDataGlobalMouseUp, true)
  window.removeEventListener('mousemove', onDetailHeaderResizeMove)
  window.removeEventListener('mouseup', onDetailHeaderResizeUp)
  window.removeEventListener('mousemove', onChangeDataHeaderResizeMove)
  window.removeEventListener('mouseup', onChangeDataHeaderResizeUp)
  window.removeEventListener('mousemove', onYieldExcelColumnResizeMove)
  window.removeEventListener('mouseup', onYieldExcelColumnResizeUp)
})
</script>

<style scoped>
/* 与 LplanBase 保持一致 */
.lplan-container {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: #f0f2f5;
  overflow: hidden;
  font-family: 'Microsoft YaHei', Arial, sans-serif;
}

.top-toolbar {
  padding: 8px 16px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.05);
  position: relative;
  z-index: 10;
}

.toolbar-content {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
  flex-wrap: wrap;
}

.query-trigger-btn {
  flex-shrink: 0;
}

.toolbar-section {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-shrink: 0;
}

.toolbar-buttons-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-left: auto;
}

.toolbar-buttons-right .export-data-btn {
  margin-left: 24px;
}

.label {
  font-size: 13px;
  color: #606266;
  font-weight: 500;
  flex-shrink: 0;
}

/* 修正默认 tab 选中条向左凸出：nav 整体左内边距 20px，首项无左内边距，选中条与文字左对齐 */
.demand-plan-tabs :deep(.el-tabs__nav) {
  padding-left: 20px;
}
.demand-plan-tabs :deep(.el-tabs__nav .el-tabs__item:first-child) {
  padding-left: 0 !important;
}
/* 若 active-bar 在 nav 内为首个子元素，则第一个 tab 为第二子元素 */
.demand-plan-tabs :deep(.el-tabs__nav .el-tabs__item:nth-child(2)) {
  padding-left: 0 !important;
}

.yield-manage-buttons {
  display: flex;
  gap: 24px;
  justify-content: center;
  padding: 24px 0;
}

/* 表格容器 */
/* 切片器面板 - Excel 风格 */
.slicer-panel {
  display: flex;
  flex-wrap: nowrap;
  gap: 12px;
  padding: 6px 16px 4px 16px;
  background: #fff;
  overflow-x: auto;
}
.slicer-group {
  border: 1.5px solid #9bb7d6;
  flex: 0 0 auto;
}
.slicer-group.slicer-active {
  border-color: #4472c4;
}
.slicer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 1px 4px 1px 6px;
  background: linear-gradient(180deg, #dce6f0 0%, #c5d4e4 100%);
  border-bottom: 1px solid #9bb7d6;
  min-height: 20px;
  gap: 2px;
}
.slicer-group.slicer-active .slicer-header {
  background: linear-gradient(180deg, #c8d8ea 0%, #a8bed6 100%);
  border-bottom-color: #4472c4;
}
.slicer-title {
  font-size: 11px;
  font-weight: 700;
  color: #1f3864;
  user-select: none;
  white-space: nowrap;
}
.slicer-header-icons {
  display: flex;
  align-items: center;
  gap: 1px;
  flex-shrink: 0;
}
.slicer-icon {
  font-size: 10px;
  color: #5b7a9d;
  cursor: default;
  padding: 0 2px;
  line-height: 1;
  user-select: none;
}
.slicer-clear-icon {
  font-size: 10px;
  color: #e74c3c;
  cursor: pointer;
  padding: 0 2px;
  line-height: 1;
  font-weight: bold;
}
.slicer-clear-icon:hover {
  color: #c0392b;
}
.slicer-items {
  display: grid;
  gap: 0;
}
.slicer-btn {
  padding: 1px 8px;
  font-size: 11px;
  line-height: 18px;
  border: 0.5px solid #c4d4e4;
  background: #fff;
  color: #1f3864;
  cursor: pointer;
  white-space: nowrap;
  transition: background 0.12s;
  outline: none;
  font-family: inherit;
  text-align: left;
  margin: 0;
}
.slicer-btn:hover {
  background: #dce6f0;
}
.slicer-btn.active {
  background: #c5d9ed;
  color: #1f3864;
  border-color: #8faacc;
}
.slicer-group.slicer-active .slicer-btn:not(.active) {
  background: #f0f0f0;
  color: #aaa;
  border-color: #ddd;
}
.slicer-group.slicer-active .slicer-btn:not(.active):hover {
  background: #e0e0e0;
  color: #777;
}

.table-container {
  flex: 1;
  min-height: 0;
  padding: 0 16px 6px 16px;
  overflow: auto;
  width: 100%;
  display: flex;
  flex-direction: column;
}

.table-container[data-tab="detail"],
.table-container[data-tab="yield"] {
  background-color: #F8FAFC;
}

/* detail tab：表格区域固定贴底，滚动只在该 tab 的表格容器内发生 */
.detail-excel-editor {
  flex: 1;
  min-height: 0;
}

.detail-excel-wrapper {
  flex: 1;
  min-height: 0;
  max-height: none;
}

.detail-el-table-focus-wrap {
  flex: 1;
  min-height: 0;
  outline: none;
  display: flex;
  flex-direction: column;
}

.detail-el-table-th {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  flex-wrap: wrap;
  width: 100%;
}

.detail-el-table-th-label {
  line-height: 1.2;
}

.demand-plan-cell-inner {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  max-width: 100%;
}

:deep(.demand-detail-el-table .el-table__footer-wrapper .cell) {
  font-weight: 600;
  color: #303133;
}

.detail-excel-wrapper .excel-table {
  width: 100%;
  min-width: 100%;
}

/* 表格样式 - 与 LplanBase 一致 */
:deep(.el-table) {
  --el-table-row-hover-bg-color: #f5f7fa;
  --el-table-border: 2px solid #1e293b;
  --el-table-border-color: #1e293b;
  background: #ffffff;
  border-radius: 4px;
  overflow: hidden;
  border: 2px solid #1e293b;
  font-size: 12px;
}
:deep(.el-table .el-table__body-wrapper .el-table__body td.el-table__cell) {
  padding: 0 !important;
}
:deep(.el-table .el-table__body-wrapper .el-table__body td.el-table__cell > .cell) {
  padding: 0 6px !important;
  line-height: 20px !important;
  min-height: auto !important;
}

/* 「总结」Tab：覆盖上面全局 el-table 的 0 padding，让行内上下留白更明显 */
.table-container[data-tab="summaryIrrelevant"] :deep(.summary-irrelevant-table.el-table) {
  font-size: 15px !important;
}
.table-container[data-tab="summaryIrrelevant"] :deep(.summary-irrelevant-table.el-table .el-table__body-wrapper .el-table__body td.el-table__cell) {
  padding: 8px 0 !important;
}
.table-container[data-tab="summaryIrrelevant"] :deep(.summary-irrelevant-table.el-table .el-table__body-wrapper .el-table__body td.el-table__cell > .cell) {
  padding: 0 10px !important;
  line-height: 28px !important;
}
.table-container[data-tab="summaryIrrelevant"] :deep(.summary-irrelevant-table.el-table .el-table__cell) {
  height: auto !important;
  max-height: none !important;
  line-height: normal !important;
}
.table-container[data-tab="summaryIrrelevant"] :deep(.summary-irrelevant-table.el-table .el-table__cell .cell) {
  height: auto !important;
  max-height: none !important;
}
.table-container[data-tab="summaryIrrelevant"] :deep(.summary-irrelevant-table.el-table th .cell) {
  padding: 6px 8px !important;
  line-height: 1.35 !important;
  font-size: 15px !important;
  font-weight: 600 !important;
}

:deep(.table-detail-data) {
  background: #FBFCFE !important;
}

:deep(.table-detail-data .el-table__body-wrapper) {
  background: #FBFCFE !important;
}

:deep(.table-detail-data .el-table__body tr) {
  background: #FBFCFE !important;
}

:deep(.table-detail-data .el-table__body tr:hover) {
  background: #F5F8FC !important;
}

:deep(.el-table__header-wrapper) {
  background: #e1f3d8 !important;
}

:deep(.el-table th) {
  user-select: none;
  background: #e1f3d8;
  border-bottom: 2px solid #1e293b !important;
  border-right: 2px solid #1e293b !important;
  padding: 3px 4px !important;
}

:deep(.el-table th:first-child) {
  border-left: none;
}

:deep(.el-table th:last-child) {
  border-right: none;
}

:deep(.el-table th .cell) {
  padding: 3px 2px !important;
  line-height: 1.3 !important;
  font-weight: 500;
  font-size: 12px;
  white-space: normal !important;
  word-break: break-word !important;
  color: #303133 !important;
  text-align: left !important;
}
/* 覆盖全局 20px 单元格高度：表头保留 3px 上下内边距 */
:deep(.el-table__header th.el-table__cell) {
  height: auto !important;
  min-height: 26px !important;
  max-height: none !important;
}
:deep(.el-table__header th.el-table__cell > .cell) {
  height: auto !important;
  max-height: none !important;
}

/* 投产明细：维度列表头筛选（漏斗图标） */
:deep(.table-detail-data .el-table__header th .detail-col-header) {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 4px;
  width: 100%;
  min-width: 0;
}
:deep(.table-detail-data .el-table__header th .detail-col-header .detail-col-header-label) {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.detail-col-sort-marker {
  flex-shrink: 0;
  display: inline-flex;
  flex-direction: column;
  justify-content: center;
  gap: 0;
  margin-left: 4px;
  color: #c0c4cc;
  line-height: 12px;
  font-size: 13px;
  user-select: none;
}
.detail-col-sort-marker .sort-arrow {
  display: block;
  height: 12px;
}
.detail-col-sort-marker.is-asc .sort-arrow.up {
  color: #409eff;
}
.detail-col-sort-marker.is-desc .sort-arrow.down {
  color: #409eff;
}
.detail-col-filter-trigger {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 2px;
  border-radius: 2px;
  color: #909399;
  line-height: 1;
}
.detail-col-filter-trigger .el-icon {
  font-size: 17px;
}
.detail-col-filter-trigger:hover {
  color: #409eff;
  background: rgba(64, 158, 255, 0.08);
}
.detail-col-filter-trigger.is-active {
  color: #409eff;
}
:deep(.table-detail-data .el-table__column-sorter) {
  display: none !important;
}
:deep(.table-detail-data .caret-wrapper) {
  display: none !important;
}
:deep(.table-detail-data .sort-caret) {
  display: none !important;
}
.detail-header-filter-panel {
  padding: 0 2px;
}
.detail-header-filter-search {
  width: 100%;
}
.detail-header-filter-actions {
  display: flex;
  justify-content: flex-start;
  gap: 12px;
  margin-top: 8px;
}
.detail-header-filter-list {
  max-height: 260px;
  overflow: auto;
  margin: 8px 0;
  padding-right: 4px;
}
.detail-header-filter-row {
  line-height: 1.5;
}

/* selection 列表头/数据行单独居中（覆盖上面的 left） */
:deep(.table-detail-data .el-table__header th.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection .cell),
:deep(.table-detail-data .el-table__body td.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection .cell) {
  text-align: center !important;
}

:deep(.el-table td) {
  padding: 0 !important;
  border-bottom: 2px solid #1e293b;
  border-right: 2px solid #1e293b;
  height: 20px !important;
  max-height: 20px !important;
  line-height: 18px !important;
  vertical-align: middle !important;
}

/* 汇总列、日期/周列：去掉单元格网格线（与投产明细 Excel 区「汇总+周」一致） */
:deep(.el-table th.detail-date-column),
:deep(.el-table td.detail-date-column),
:deep(.el-table .el-table__footer-wrapper td.detail-date-column) {
  border-right: none !important;
  border-bottom: none !important;
}

/* Plan Output / input 达成：整行底边（筛选后仍落在该行；合并列 rowspan 底边与行一致） */
:deep(.el-table tr.demand-plan-group-bottom-row td.el-table__cell) {
  border-bottom: 3px solid #0f172a !important;
}

:deep(.el-table .el-table__row) {
  height: 20px !important;
  max-height: 20px !important;
}

:deep(.el-table .el-table__body tr) {
  height: 20px !important;
  max-height: 20px !important;
}

:deep(.el-table .el-table__body-wrapper tr) {
  height: 32px !important;
  max-height: 32px !important;
}

:deep(.el-table .el-table__cell) {
  padding: 0 !important;
  height: 20px !important;
  max-height: 20px !important;
  line-height: 18px !important;
  vertical-align: middle !important;
}

/* .cell 为单元格内容区：100% 表示占满当前 td，列宽由 el-table-column 的 width 控制（如 Item 300px） */
:deep(.el-table .el-table__cell .cell) {
  height: 18px !important;
  max-height: 18px !important;
  line-height: 18px !important;
  padding: 0 6px !important;
  overflow: hidden !important;
  text-overflow: ellipsis !important;
  white-space: nowrap !important;
  display: block !important;
  width: 100%;
  box-sizing: border-box !important;
  text-align: left !important;
}

/* 投产明细中日期列（CHANGE_DATA_DATE_LABELS）右对齐显示数值 */
:deep(.el-table .detail-date-column .cell) {
  text-align: right !important;
}

/* 总结：input 达成 行红色 */
.summary-irrelevant-achievement {
  color: #f56c6c !important;
}

/* 总结：input 达成 整行加粗、字号略大于 Plan/Real（.cell 覆盖 cellStyle 写在 td 上的字号） */
.table-container[data-tab="summaryIrrelevant"] :deep(.summary-irrelevant-table tr.summary-irrelevant-achievement-row td.el-table__cell .cell) {
  font-weight: 700 !important;
  font-size: 16px !important;
  line-height: 1.4 !important;
}

/* 主表 & 删除项目弹窗：selection 列表头/单元格统一居中 */
:deep(.table-detail-data .el-table__header th.el-table-column--selection),
:deep(.table-detail-data .el-table__body td.el-table-column--selection),
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection) {
  text-align: center !important;
}
:deep(.table-detail-data .el-table__header th.el-table-column--selection .cell),
:deep(.table-detail-data .el-table__body td.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection .cell) {
  padding: 0 !important;
  display: flex;
  align-items: center;
  justify-content: center;
}

:deep(.el-table td:first-child) {
  border-left: none;
}

:deep(.el-table td:last-child) {
  border-right: none;
}

:deep(.el-table .el-table__row:hover td) {
  background-color: #f5f7fa !important;
}

:deep(.el-table .el-table__row:nth-child(even)) {
  background-color: #fafafa;
}

:deep(.el-table .el-table__row:nth-child(even):hover) {
  background-color: #f0f2f5 !important;
}

/* 变更数据修改记录弹窗：操作时间（双列布局，避免范围选择器内部留白不均） */
/* 修改记录：已失效（被恢复操作置灰） */
:deep(.el-table .change-data-log-row-obsolete td) {
  background: #f1f5f9 !important;
  color: #94a3b8;
}
:deep(.el-table .change-data-log-row-obsolete .cell) {
  color: #94a3b8;
}

.change-data-log-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 12px;
  margin-bottom: 12px;
  padding: 10px 12px;
  background: #f8fafc;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
}

.change-data-pc-grid {
  max-height: 320px;
  overflow: auto;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(110px, 1fr));
  gap: 8px;
  padding: 2px 0;
}

.change-data-pc-btn {
  border: 1px solid #d1d5db;
  background: #ffffff;
  color: #334155;
  border-radius: 6px;
  height: 32px;
  padding: 0 10px;
  text-align: center;
  cursor: pointer;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.change-data-pc-btn:hover {
  border-color: #93c5fd;
  background: #eff6ff;
}

.change-data-pc-btn.active {
  border-color: #3b82f6;
  background: #dbeafe;
  color: #1e3a8a;
}

/* 回滚预览弹窗加宽（MessageBox 挂载到 body，需用 global 选择器） */
:global(.rollback-preview-message-box) {
  width: min(60vw, 800px) !important;
  max-width: 60vw !important;
}
:global(.rollback-preview-message-box.el-message-box) {
  width: min(60vw, 800px) !important;
  max-width: 60vw !important;
}
:global(.rollback-preview-message-box .el-message-box__content) {
  max-height: 68vh;
  overflow: auto;
}
.change-data-log-toolbar__label {
  color: #64748b;
  font-size: 13px;
  font-weight: 500;
  flex-shrink: 0;
}
.change-data-log-toolbar__label::after {
  content: '：';
}
.change-data-log-time-pickers {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.change-data-log-time-sep {
  color: #94a3b8;
  font-size: 13px;
  flex-shrink: 0;
}
.change-data-log-dt {
  width: 200px;
  max-width: min(200px, 46vw);
}
@media (max-width: 640px) {
  .change-data-log-dt {
    width: 100%;
    max-width: 100%;
  }
}

.export-mode-dialog-tip {
  margin-bottom: 10px;
  color: #606266;
}

.export-mode-dialog-month-range {
  margin-bottom: 12px;
}

.export-mode-dialog-month-range__label {
  margin-bottom: 6px;
  font-size: 13px;
  color: #303133;
}

.export-mode-dialog-actions {
  display: flex;
  flex-direction: row;
  flex-wrap: nowrap;
  gap: 10px;
}

.export-mode-dialog-actions .el-button {
  flex: 1 1 0;
  min-width: 0;
  white-space: nowrap;
  margin-left: 0;
}

/* 底栏：左下角填写规则提示 + 右侧分页 */
.bottom-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 4px 16px;
  background-color: #F8FAFC;
  min-height: 0;
  border-top: 1px solid #e8eaed;
}

.bottom-bar-left {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.bottom-bar[data-tab="detail"] {
  background-color: #F8FAFC !important;
}

/* 填写规则：仅显示明显 i 图标+短文案，悬停显示详情 */
.fill-rule-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  padding: 4px 10px;
  border-radius: 6px;
  background: #ecf5ff;
  border: 1px solid #b3d8ff;
  transition: background 0.2s, border-color 0.2s;
}

.fill-rule-trigger:hover {
  background: #d9ecff;
  border-color: #409EFF;
}

.fill-rule-trigger .hint-icon {
  flex-shrink: 0;
  font-size: 18px;
  color: #409EFF;
  font-weight: bold;
}

.fill-rule-trigger .hint-label {
  font-size: 12px;
  font-weight: 600;
  color: #409EFF;
}
.op-manual-trigger .hint-label {
  color: #F56C6C;
}

/* 删除项目弹窗：筛选图标固定靠右 */
:deep(.lplan-delete-project-table .el-table__header th .detail-col-header) {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 4px;
  width: 100%;
  min-width: 0;
}
:deep(.lplan-delete-project-table .el-table__header th .detail-col-header .detail-col-header-label) {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.delete-project-col-header {
  width: 100%;
}
.delete-project-filter-trigger {
  margin-left: auto;
}

/* 颜色说明：手填(黄) / 公式(蓝) / 空白(白) */
.fill-color-legend {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-left: 0;
}
.fill-color-legend .legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #64748b;
  user-select: none;
  white-space: nowrap;
}
.fill-color-legend .legend-swatch {
  width: 14px;
  height: 14px;
  border-radius: 3px;
  border: 1px solid #cbd5e1;
  box-sizing: border-box;
}
.fill-color-legend .legend-manual { background: #F3F5E2; }
.fill-color-legend .legend-formula { background: #E2F2F3; }
.fill-color-legend .legend-row-default { background: #E0E0E0; border: 1px solid #D0D0D0; }
.fill-color-legend .legend-empty { background: #ffffff; }

/* 上传模板对话框 */
.template-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}
.template-tip {
  font-size: 13px;
  color: #334155;
  line-height: 1.55;
  margin-bottom: 10px;
}
.template-tip p {
  margin: 6px 0;
}
.template-tip-muted {
  color: #909399;
  font-size: 12px;
}
.template-tip-strong {
  font-weight: 600;
}
.template-empty {
  padding: 10px 0 2px;
  font-size: 12px;
  color: #94a3b8;
}

/* 分页 - 与 LplanBase 一致 */
.pagination-container {
  padding: 8px 8px;
  display: flex;
  justify-content: flex-end;
  background: transparent;
  min-height: 20px;
}

.bottom-bar .pagination-container[data-tab="detail"],
.bottom-bar .pagination-container[data-tab="yield"] {
  background-color: transparent !important;
  min-width: 720px;
  align-items: center;
  gap: 12px;
}

.bottom-bar .pagination-container.summary-pagination-right {
  margin-left: auto;
  min-width: 720px;
  align-items: center;
  gap: 12px;
}

.pagination-total-text {
  font-size: 12px;
  color: #606266;
  margin-right: 4px;
}

:deep(.el-pagination) {
  font-weight: 500;
  font-size: 12px !important;
  display: flex !important;
  align-items: center !important;
  gap: 4px !important;
}

:deep(.el-pagination .el-pager) {
  margin: 0 2px !important;
}

:deep(.el-pagination .el-pager li) {
  border-radius: 3px;
  margin: 0 1px;
  transition: all 0.2s ease;
  min-width: 20px !important;
  height: 20px !important;
  line-height: 20px !important;
  font-size: 12px !important;
  padding: 0 4px !important;
}

:deep(.el-pagination .el-pager li:hover) {
  background: #f1f5f9;
  color: #3b82f6;
}

:deep(.el-pagination .el-pager li.is-active) {
  background: linear-gradient(135deg, #3b82f6 0%, #60a5fa 100%);
  color: #fff;
  font-weight: 600;
}

:deep(.el-pagination .btn-prev),
:deep(.el-pagination .btn-next) {
  border-radius: 3px;
  transition: all 0.2s ease;
  width: 20px !important;
  height: 20px !important;
  line-height: 20px !important;
  font-size: 12px !important;
  padding: 0 !important;
  margin: 0 2px !important;
}

:deep(.el-pagination .btn-prev:hover),
:deep(.el-pagination .btn-next:hover) {
  background: #f1f5f9;
}

:deep(.el-pagination .el-pagination__total),
:deep(.el-pagination .el-pagination__jump) {
  font-size: 12px !important;
  height: 20px !important;
  line-height: 20px !important;
  display: flex !important;
  align-items: center !important;
  margin: 0 !important;
}

/* 每页条数选择框容器：不限制高度，避免裁掉内容 */
:deep(.el-pagination .el-pagination__sizes) {
  font-size: 12px !important;
  height: auto !important;
  min-height: 32px !important;
  line-height: 32px !important;
  display: flex !important;
  align-items: center !important;
  margin: 0 !important;
}

/* 每页条数 select：不写死 width，让内容撑开，选中值才能显示 */
:deep(.el-pagination .el-pagination__sizes .el-select) {
  height: 32px !important;
  min-width: 120px !important;
  width: auto !important;
  max-width: none !important;
}

:deep(.el-pagination .el-pagination__sizes .el-select .el-input__wrapper) {
  height: 32px !important;
  min-height: 32px !important;
  min-width: 130px !important;
  width: auto !important;
  padding: 0 28px 0 12px !important;
  box-shadow: none !important;
  border: 1px solid #dcdfe6;
  border-radius: 3px;
}

/* 强制每页条数输入框内文字可见（Element Plus 可能用 input 或内部 span 显示） */
:deep(.el-pagination .el-pagination__sizes .el-select .el-input__inner) {
  height: auto !important;
  min-height: 20px !important;
  line-height: 20px !important;
  font-size: 12px !important;
  color: #303133 !important;
  opacity: 1 !important;
  width: 100% !important;
  min-width: 2em !important;
}

:deep(.el-pagination .el-pagination__sizes .el-select .el-input__wrapper *) {
  color: #303133 !important;
  opacity: 1 !important;
  font-size: 12px !important;
}

:deep(.el-pagination .el-pagination__jump .el-input__inner) {
  height: 20px !important;
  line-height: 20px !important;
  font-size: 12px !important;
  padding: 0 4px !important;
}

:deep(.el-pagination .el-pagination__jump .el-input__wrapper) {
  height: 20px !important;
  min-height: 20px !important;
  padding: 0 4px !important;
  box-shadow: none !important;
  border: 1px solid #dcdfe6;
  border-radius: 3px;
}

/* 按钮样式 - 与 LplanBase 一致 */
:deep(.el-button) {
  border-radius: 4px;
  font-weight: 500;
  transition: all 0.2s ease;
}

/* 顶部工具栏按钮：Ant Design 六色（固色，覆盖 Element Plus type/plain 渐变） */
:deep(.ant-btn-query) {
  background: #1677ff !important;
  border-color: #1677ff !important;
  color: #fff !important;
}
:deep(.ant-btn-query:hover) {
  background: #1677ff !important;
  border-color: #1677ff !important;
}
:deep(.ant-btn-clear) {
  background: #13c2c2 !important;
  border-color: #13c2c2 !important;
  color: #fff !important;
}
:deep(.ant-btn-clear:hover) {
  background: #13c2c2 !important;
  border-color: #13c2c2 !important;
}
:deep(.ant-btn-freeze) {
  background: #722ed1 !important;
  border-color: #722ed1 !important;
  color: #fff !important;
}
:deep(.ant-btn-freeze:hover) {
  background: #722ed1 !important;
  border-color: #722ed1 !important;
}
:deep(.ant-btn-note) {
  background: #eb2f96 !important;
  border-color: #eb2f96 !important;
  color: #fff !important;
}
:deep(.ant-btn-note:hover) {
  background: #eb2f96 !important;
  border-color: #eb2f96 !important;
}
:deep(.ant-btn-import) {
  background: #fa541c !important;
  border-color: #fa541c !important;
  color: #fff !important;
}
:deep(.ant-btn-import:hover) {
  background: #fa541c !important;
  border-color: #fa541c !important;
}
:deep(.ant-btn-export) {
  background: #52c41a !important;
  border-color: #52c41a !important;
  color: #fff !important;
}
:deep(.ant-btn-export:hover) {
  background: #52c41a !important;
  border-color: #52c41a !important;
}

:deep(.el-button--primary) {
  background: #409EFF;
  color: #fff;
  border-color: #409EFF;
}

:deep(.el-button--primary:hover) {
  background: #66b1ff;
  border-color: #66b1ff;
}

:deep(.el-button--success) {
  background: linear-gradient(135deg, #10b981 0%, #059669 100%);
  border: none;
  color: #fff;
}

:deep(.el-button--info) {
  background: linear-gradient(135deg, #6366f1 0%, #4f46e5 100%);
  border: none;
  color: #fff;
}

:deep(.el-input__wrapper) {
  border-radius: 4px;
  box-shadow: 0 0 0 1px #dcdfe6;
  transition: all 0.2s ease;
  background: #ffffff;
}

:deep(.el-date-editor) {
  border-radius: 8px;
}

/* 对话框 - 与 LplanBase 一致 */
:deep(.el-dialog) {
  border-radius: 4px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.15);
  overflow: hidden;
  border: 1px solid #e4e7ed;
}

:deep(.el-dialog__header) {
  padding: 16px 20px;
  background: #ffffff;
  border-bottom: 1px solid #e4e7ed;
}

:deep(.el-dialog__title) {
  font-weight: 600;
  font-size: 16px;
  color: #303133;
}

.dialog-header-custom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.import-project-header {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
}

.import-header-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  width: 100%;
}

.import-header-sub {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
}

.import-header-sub-left {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  flex-wrap: wrap;
}

.import-box {
  border: 1px solid #dbeafe;
  background: #f8fbff;
  border-radius: 8px;
  padding: 0px 10px;
  display: inline-flex;
  align-items: flex-start;
  gap: 8px;
}

.import-box--switch {
  margin-left: 28px;
  background: #fef7e7; /* 金色系，区分筛选框 */
  border-color: #fde68a;
  align-self: stretch;
  min-height: 44px;
  align-items: center;
}

.import-box--count {
  background: #eef2ff; /* 藏蓝/紫系，区分其他模块 */
  border-color: #c7d2fe;
  min-height: 44px;
  align-items: center;
  padding: 8px 10px;
}

.import-switch-label {
  font-size: 12px;
  color: #475569;
  font-weight: 600;
  letter-spacing: 0.2px;
  min-width: 170px;
  white-space: nowrap;
}

.dialog-title-with-buttons {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-shrink: 0;
}

.change-data-header {
  gap: 8px;
}

.change-data-header .import-header-top {
  align-items: center;
}

.change-data-header-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 10px;
}

.change-data-header .import-box--switch {
  margin-left: 0;
}

.change-data-header-switch {
  min-height: 32px;
}

.change-data-month-range-box {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 32px;
}

.change-data-action-btn {
  min-height: 32px;
  padding: 8px 14px;
  font-size: 13px;
  font-weight: 600;
}
.change-data-expired-lock-btn.is-active {
  background: #67C23A !important;
  border-color: #67C23A !important;
  color: #fff !important;
}

.change-data-stats-box {
  margin-left: auto;
  align-self: flex-end;
}

/* 导入入口链路上的自定义 excel 表：表头与「变更数据」同色（含序号/操作列） */
.import-flow-green-table-wrap .excel-table thead {
  background: #67C23A;
}
.import-flow-green-table-wrap .excel-table th {
  background: #67C23A;
  color: #050e0d;
}
.import-flow-green-table-wrap .excel-table th.row-header,
.import-flow-green-table-wrap .excel-table th.index-header,
.import-flow-green-table-wrap .excel-table th.action-header {
  background: #67C23A;
  color: #050e0d;
}

.import-flow-green-table-wrap .excel-table th.change-data-yield-match-header .excel-th-label {
  display: block;
  white-space: nowrap;
}

.import-flow-green-table-wrap .excel-table td.change-data-yield-match-cell .cell-content {
  color: #94a3b8;
  font-weight: 500;
}

.import-flow-green-table-wrap .excel-table td.change-data-yield-match-cell.is-yield-matched .cell-content {
  color: #14532d;
  font-weight: 600;
}

.import-flow-green-table-wrap .excel-table td.change-data-yield-match-cell.is-yield-unmatched .cell-content {
  background: #fecaca;
  color: #991b1b;
  font-weight: 600;
  border-radius: 4px;
  padding: 2px 6px;
}

/* 投产明细 / Beta：良率匹配列文案色（与变更弹窗 import-flow 规则一致） */
.detail-excel-wrapper .excel-table th.change-data-yield-match-header .excel-th-label {
  display: block;
  white-space: nowrap;
}
.detail-excel-wrapper .excel-table td.change-data-yield-match-cell .cell-content {
  color: #94a3b8;
  font-weight: 500;
}
.detail-excel-wrapper .excel-table td.change-data-yield-match-cell.is-yield-matched .cell-content {
  color: #14532d;
  font-weight: 600;
}
.detail-excel-wrapper .excel-table td.change-data-yield-match-cell.is-yield-unmatched .cell-content {
  background: #fecaca;
  color: #991b1b;
  font-weight: 600;
  border-radius: 4px;
  padding: 2px 6px;
}

.dialog-header-buttons {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.merge-button {
  padding: 6px 18px;
  font-size: 14px;
  font-weight: 600;
  border-radius: 6px;
  box-shadow: 0 6px 12px rgba(245, 158, 11, 0.2);
}

.import-entry-actions {
  display: flex;
  justify-content: center;
  gap: 18px;
  padding: 18px 0 8px;
}

.import-entry-actions--more {
  padding: 10px 0 8px;
  gap: 14px;
  flex-wrap: wrap;
}

.import-entry-grid {
  display: grid;
  grid-template-columns: 1.5fr 0.9fr;
  gap: 14px;
  padding: 12px 0 6px;
}

.import-entry-col {
  border: 1px solid #e4e7ed;
  border-radius: 10px;
  background: #ffffff;
  padding: 12px 12px 10px;
  display: flex;
  flex-direction: column;
}

.import-entry-col-title {
  font-weight: 700;
  color: #303133;
  font-size: 13px;
  margin-bottom: 10px;
}

.import-entry-col-wrap {
  display: flex;
  flex-direction: column;
}

.import-entry-section-title {
  font-weight: 900;
  color: #303133;
  font-size: 16px;
  margin: 4px 0 10px 12px;
}

.import-entry-btn-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.import-entry-btn-grid--single {
  grid-template-columns: 1fr;
}

.import-entry-col .el-button {
  width: 100%;
}

/* Element Plus row/col 布局：确保每列按钮都等高并居中 */
.import-entry-row :deep(.el-col) {
  display: flex;
}

.import-entry-row {
  width: 100%;
}

.import-entry-btn {
  min-width: 132px;
  border-radius: 10px;
  font-weight: 700;
  letter-spacing: 0.4px;
  border: none;
  color: #fff;
  box-shadow: 0 8px 18px rgba(15, 23, 42, 0.12);
  height: 44px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

/* =========================
   项目操作弹窗：Excel cell 网格
   ========================= */
.import-excel-dialog {
  padding: 12px 10px 6px;
}

.import-excel-title-row {
  display: grid;
  grid-template-columns: 1fr 0.85fr;
  gap: 16px;
  align-items: end;
  margin-bottom: 10px;
}

.import-excel-title-left {
  font-weight: 900;
  font-size: 16px;
  color: #303133;
  padding-left: 8px;
}

.import-excel-title-right {
  font-weight: 900;
  font-size: 16px;
  color: #303133;
  padding-left: 8px;
}

.import-excel-body {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.iex-left {
  flex: 1;
  border: 1px solid #e4e7ed;
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.iex-left-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  grid-template-rows: repeat(3, var(--iex-cell-h, 56px));
  gap: 12px;
}

.iex-right {
  width: 280px;
  border: 1px solid #e4e7ed;
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.iex-right-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  grid-template-rows: repeat(2, var(--iex-cell-h, 56px));
  gap: 12px;
}

.iex-cell {
  /* 不画内部 border：只保留外层容器 border */
  border: none;
  background: transparent;
  height: var(--iex-cell-h, 56px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
}

.iex-cell--empty {
  opacity: 0; /* 保留高度占位，但不显示 */
}

.iex-cell--yield {
  /* 良率按钮居中即可，不需要跨满两类 cell */
  height: 100%;
  width: 100%;
}

.import-entry-btn--import {
  background: linear-gradient(135deg, #16a34a, #22c55e);
}

.import-entry-btn--danger {
  background: linear-gradient(135deg, #ef4444 0%, #f97316 100%);
  border: none;
  color: #fff;
}

.import-entry-btn--primary {
  background: linear-gradient(135deg, #2563eb 0%, #3b82f6 100%);
  border: none;
  color: #fff;
}

.import-entry-btn--info {
  background: linear-gradient(135deg, #7c3aed 0%, #a78bfa 100%);
  border: none;
  color: #fff;
}

.import-entry-btn--teal {
  background: linear-gradient(135deg, #0ea5a4 0%, #14b8a6 100%);
  border: none;
  color: #fff;
}

.import-entry-btn--change {
  background: linear-gradient(135deg, #d97706, #f59e0b);
}

.import-entry-btn:hover {
  transform: translateY(-1px);
  filter: brightness(1.04);
}

@media (max-width: 520px) {
  .import-entry-grid {
    grid-template-columns: 1fr;
  }
}

.dialog-btn-cancel {
  min-width: 92px;
  border-radius: 8px;
}

.dialog-btn-primary {
  min-width: 108px;
  border-radius: 8px;
  font-weight: 600;
  box-shadow: 0 8px 14px rgba(64, 158, 255, 0.2);
}

.import-filter-bar {
  margin-top: 0;
  padding: 8px 10px;
  border: 1px solid #dbeafe;
  background: #f8fbff;
  border-radius: 8px;
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.import-project-dialog :deep(.el-dialog__header) {
  padding-top: 8px;
  padding-bottom: 10px;
}

.dialog-title {
  font-weight: 600;
  font-size: 16px;
  color: #303133;
}

.dialog-header-info {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-left: auto;
}

.dialog-header-info .row-count {
  font-size: 13px;
  color: #606266;
  font-weight: 500;
}

.import-box--actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  min-height: 44px;
}

.import-action-btn {
  height: 28px;
  padding: 0 14px;
  font-weight: 600;
  border-radius: 6px;
}

:deep(.el-dialog__body) {
  padding: 16px;
  background: #ffffff;
}

:deep(.el-dialog__footer) {
  padding: 16px 20px;
  background: #f5f7fa;
  border-top: 1px solid #e4e7ed;
}

/* 导入弹窗 Excel 表格 - 与 LplanBase 一致 */
.excel-dialog :deep(.el-dialog__body) {
  padding: 8px 12px;
  height: calc(80vh - 100px);
  display: flex;
  flex-direction: column;
}

/* excel-dialog：缩窄上下 padding，让表格区域尽量多展示 */
.excel-dialog :deep(.el-dialog__header) {
  padding: 10px 20px;
}

.excel-dialog :deep(.el-dialog__footer) {
  padding: 10px 20px;
}

/* 非 excel-dialog：也缩窄上下 padding，保证表格可视面积 */
.beta-ramp-dialog :deep(.el-dialog__header),
.delete-project-dialog :deep(.el-dialog__header),
.import-entry-dialog :deep(.el-dialog__header) {
  padding: 10px 20px;
}

.beta-ramp-dialog :deep(.el-dialog__body),
.delete-project-dialog :deep(.el-dialog__body),
.import-entry-dialog :deep(.el-dialog__body) {
  padding: 8px 12px;
}

.beta-ramp-dialog :deep(.el-dialog__footer),
.delete-project-dialog :deep(.el-dialog__footer),
.import-entry-dialog :deep(.el-dialog__footer) {
  padding: 10px 20px;
}

.excel-editor-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: #fff;
}

.excel-table-wrapper {
  flex: 1;
  overflow: auto;
  border: 2px solid #1e293b;
  border-radius: 4px;
  background: #fff;
  position: relative;
  outline: none;
  max-height: calc(80vh - 80px);
  min-height: 420px;
}

.excel-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
  font-size: 13px;
  user-select: none;
  border-top: 2px solid #1e293b;
  border-left: 2px solid #1e293b;
}

.excel-table thead {
  position: sticky;
  top: 0;
  z-index: 20;
  background: #e1f3d8;
}

.excel-table th {
  background: #e1f3d8;
  border-right: 2px solid #1e293b;
  border-bottom: 2px solid #1e293b;
  border-top: none;
  border-left: none;
  padding: 2px 6px;
  text-align: center;
  font-weight: 600;
  color: #303133;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  height: 26px !important;
  line-height: 20px !important;
  position: relative;
  z-index: 21;
}

.excel-col-resizer {
  position: absolute;
  top: 0;
  right: 0;
  width: 8px;
  height: 100%;
  cursor: col-resize;
  user-select: none;
}

.excel-col-resizer::after {
  content: '';
  position: absolute;
  right: 2px;
  top: 20%;
  height: 60%;
  border-right: 2px solid #334155;
  opacity: 0.85;
}

.excel-table th .excel-th-with-filter {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  width: 100%;
  min-width: 0;
}
.excel-table th .excel-th-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.excel-th-filter-trigger {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 1px;
  border-radius: 2px;
  color: #909399;
  line-height: 1;
}
.excel-th-filter-trigger:hover {
  color: #409eff;
  background: rgba(64, 158, 255, 0.08);
}
.excel-th-filter-trigger.is-active {
  color: #409eff;
}

.excel-table th.index-header {
  background: #e1f3d8;
  font-weight: 600;
  color: #303133;
  text-align: center;
  min-width: 50px;
}

.excel-table th.action-header {
  background: #e1f3d8;
  font-weight: 600;
  color: #303133;
  text-align: center;
  min-width: 60px;
}

.excel-table thead tr:first-child th {
  border-top: 2px solid #1e293b;
}

.excel-table tr {
  height: 26px !important;
  max-height: 26px !important;
}

.excel-table tbody tr {
  height: 26px !important;
  max-height: 26px !important;
}

/* Plan Output 行默认灰底：整行生效；周列的手填/公式色由单元格内联样式继续覆盖 */
.excel-table tbody tr.plan-output-row td {
  background: #e0e0e0;
}

.excel-table td {
  border-right: 2px solid #1e293b;
  border-bottom: 2px solid #1e293b;
  border-top: none;
  border-left: none;
  padding: 0;
  position: relative;
  background: #fff;
  transition: background-color 0.15s;
  height: 26px !important;
  max-height: 26px !important;
  line-height: 26px !important;
  vertical-align: middle !important;
}

.excel-table td:first-child {
  border-left: 2px solid #1e293b;
}

/* 投产明细 / Beta：汇总列、周列去掉格子线 */
.excel-table th.detail-excel-metric-header,
.excel-table td.detail-total-cell,
.excel-table td.detail-week-cell {
  border-right: none !important;
  border-bottom: none !important;
  border-top: none !important;
}

/* 投产明细 / Beta / 变更数据：每个三行合并块末端加粗底边（与「总结 / 投产汇总-周」一致；rowspan 格画在块底缘） */
.detail-excel-wrapper .excel-table tbody td.detail-merge-dim-cell[rowspan],
.import-flow-green-table-wrap .excel-table tbody td.detail-merge-dim-cell[rowspan] {
  border-bottom: 3px solid #0f172a !important;
}
.detail-excel-wrapper .excel-table tbody tr.plan-output-row td {
  border-bottom: 3px solid #0f172a !important;
}

.excel-table td.index-cell {
  background: #f5f7fa;
  text-align: center;
  font-weight: 500;
  color: #606266;
}

.excel-table td.action-cell {
  background: #f0f2f5;
  text-align: center;
  padding: 4px;
  min-width: 60px;
}

.excel-table th.row-header {
  background: #e1f3d8;
  font-weight: 600;
  color: #303133;
  text-align: center;
  min-width: 60px;
}

.excel-table td.row-header {
  background: #f5f7fa;
  text-align: center;
  font-weight: 500;
  color: #606266;
}

.excel-table .row-number {
  display: inline-block;
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0;
  flex-shrink: 0;
}

.row-actions .action-btn {
  padding: 1px 2px;
  min-height: auto;
  height: 18px;
  width: 18px;
  font-size: 12px;
  color: #606266;
}

.row-actions .action-btn:hover {
  color: #409EFF;
  background-color: #ecf5ff;
}

.row-actions .delete-btn:hover {
  color: #f56c6c;
  background-color: #fef0f0;
}

.excel-table td.selected {
  background: #e6f7ff !important;
  border: 2px solid #1890ff !important;
  box-shadow: inset 0 0 0 1px #1890ff;
}

.change-data-selection-status {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  padding: 8px 12px;
  margin-top: 8px;
  font-size: 13px;
  color: #606266;
  background: #f5f7fa;
  border-radius: 4px;
  border: 1px solid #e4e7ed;
}

.detail-selection-status {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 8px;
  justify-content: flex-end;
  text-align: right;
}

.detail-freeze-toggle-btn {
  height: 24px;
  padding: 0 11px;
}

.detail-note-entry-btn {
  height: 24px;
  padding: 0 11px;
}

.detail-selection-summary-box {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  background: #f5f7fa;
}

.change-data-dialog-stats {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  line-height: 1.5;
}

.change-data-selection-status__sep {
  color: #c0c4cc;
  user-select: none;
}

.excel-table td.editing {
  background: #fff !important;
  border-right: 0.5px solid #409EFF !important;
  border-bottom: 0.5px solid #409EFF !important;
  border-top: 0.5px solid #409EFF !important;
  border-left: 0.5px solid #409EFF !important;
}

/* 变更项目：已修改 cell 淡黄色（选中/编辑状态仍由其 !important 覆盖） */
.excel-table td.modified-cell {
  background: #F3F5E2;
}

.excel-table .cell-content {
  padding: 0 2px;
  height: 26px !important;
  max-height: 26px !important;
  line-height: 20px !important;
  display: block;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  cursor: cell;
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
}

.project-link-cell-btn {
  display: inline-block;
  max-width: 100%;
  padding: 0;
  margin: 0;
  border: none;
  background: transparent;
  color: #409eff;
  text-decoration: underline;
  text-decoration-style: solid;
  cursor: pointer;
  font: inherit;
  line-height: inherit;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  text-align: left;
}
.project-link-cell-btn:hover {
  color: #66b1ff;
}

/* 投产明细自定义表：周日期列数字右对齐 */
.excel-table td.detail-week-cell .cell-content {
  text-align: right;
}

/* 投产明细自定义表：汇总列右对齐 */
.excel-table td.detail-total-cell .cell-content {
  text-align: right;
  font-weight: 700;
}

/* 投产明细自定义表：前面合并列内容居中 */
.excel-table td.detail-merge-dim-cell .cell-content {
  text-align: center;
}

/* 投产明细自定义表：hover 或聚焦(选中)时显示提示气泡 */
.excel-table td.detail-tooltip-cell {
  position: relative;
  overflow: visible !important;
  z-index: 1;
}

.detail-note-marker {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 0;
  height: 0;
  border-top: 8px solid #f56c6c;
  border-left: 8px solid transparent;
  z-index: 30;
  pointer-events: none;
}

.summary-note-cell-wrap {
  position: relative;
  display: block;
  width: 100%;
  min-height: 18px;
}

:deep(.summary-weekly-note-dialog .el-dialog) {
  width: 78vw !important;
  max-width: 1400px;
}
:deep(.summary-weekly-note-dialog .el-dialog__body) {
  font-size: 15px;
}
:deep(.summary-weekly-note-dialog .detail-note-meta) {
  justify-content: flex-start;
  align-items: center;
  text-align: left;
  font-size: 15px;
  margin-bottom: 12px;
}
:deep(.summary-weekly-note-dialog .el-table th .cell),
:deep(.summary-weekly-note-dialog .el-table td .cell) {
  font-size: 15px !important;
  line-height: 1.5 !important;
}
:deep(.summary-weekly-note-dialog .el-table .el-table__body tr) {
  height: auto !important;
  max-height: none !important;
}
:deep(.summary-weekly-note-dialog .el-table .el-table__body td.el-table__cell) {
  height: auto !important;
  max-height: none !important;
  line-height: normal !important;
  padding-top: 8px !important;
  padding-bottom: 8px !important;
}
:deep(.summary-weekly-note-dialog .el-table .el-table__body td.el-table__cell .cell) {
  height: auto !important;
  max-height: none !important;
  line-height: 1.5 !important;
  white-space: normal !important;
}
:deep(.summary-weekly-note-dialog .summary-weekly-note-content) {
  white-space: pre-line !important;
  word-break: break-word;
  line-height: 1.5;
}
:deep(.summary-weekly-note-dialog .el-table td .cell) {
  white-space: normal !important;
}

.excel-table td.detail-tooltip-cell::after {
  content: attr(data-tooltip);
  position: absolute;
  right: -2px;
  bottom: calc(100% + 12px);
  width: 260px;
  min-width: 260px;
  max-width: 260px;
  height: 108px;
  min-height: 108px;
  max-height: 108px;
  padding: 10px 10px 8px;
  border-radius: 6px;
  border: 1px solid #dcdfe6;
  background: #fff;
  color: #303133;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-line;
  overflow: auto;
  pointer-events: none;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.12);
  z-index: 9999;
  opacity: 0;
  visibility: hidden;
  transition: opacity 0.12s ease;
  transition-delay: 0s;
}

.excel-table td.detail-tooltip-cell::before {
  content: '';
  position: absolute;
  right: 18px;
  bottom: calc(100% + 5px);
  width: 10px;
  height: 10px;
  background: #fff;
  border-left: 1px solid #dcdfe6;
  border-bottom: 1px solid #dcdfe6;
  transform: rotate(-45deg) scaleX(0.8);
  box-sizing: border-box;
  opacity: 0;
  visibility: hidden;
  z-index: 81;
  pointer-events: none;
}

.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']):hover::after,
.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']).selected::after {
  content: attr(data-tooltip);
  position: absolute;
  right: -2px;
  bottom: calc(100% + 12px);
  width: 260px;
  min-width: 260px;
  max-width: 260px;
  height: 108px;
  min-height: 108px;
  max-height: 108px;
  padding: 10px 10px 8px;
  border-radius: 6px;
  border: 1px solid #dcdfe6;
  background: #fff;
  color: #303133;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-line;
  overflow: auto;
  pointer-events: none;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.12);
  z-index: 9999;
  opacity: 1;
  visibility: visible;
  transition: opacity 0.15s ease;
  transition-delay: 0s;
}

.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']):hover::before,
.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']).selected::before {
  opacity: 1;
  visibility: visible;
  transition: opacity 0.15s ease;
  transition-delay: 0s;
  z-index: 10000;
}

.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']):hover,
.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']).selected {
  z-index: 10001;
}

/* hover 保留 1 秒延迟；单击选中（selected）立即显示 */
.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']):hover::after,
.excel-table td.detail-tooltip-cell[data-tooltip]:not([data-tooltip='']):hover::before {
  transition-delay: 1s;
}

/* 备注浮层改为 fixed，避免被 sticky 表头和滚动容器遮挡 */
.excel-table td.detail-tooltip-cell::before,
.excel-table td.detail-tooltip-cell::after {
  display: none !important;
}

.detail-note-floating-tooltip {
  position: fixed;
  width: 260px;
  height: 108px;
  background: #fffbe6;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  box-shadow: 0 6px 16px rgba(0, 0, 0, 0.14);
  z-index: 200000;
  pointer-events: none;
}

.detail-note-floating-tooltip__content {
  width: 100%;
  height: 100%;
  padding: 10px 10px 8px;
  color: #303133;
  font-size: 14px;
  line-height: 1.6;
  white-space: pre-line;
  overflow: auto;
  box-sizing: border-box;
}

.detail-note-floating-tooltip__arrow {
  position: absolute;
  right: 16px;
  bottom: -6px;
  width: 10px;
  height: 10px;
  background: #fffbe6;
  border-right: 1px solid #dcdfe6;
  border-bottom: 1px solid #dcdfe6;
  transform: rotate(45deg);
}

.excel-table .cell-input {
  width: 100%;
  height: 26px !important;
  max-height: 26px !important;
  border: none;
  outline: none;
  padding: 0 2px;
  font-size: 13px;
  font-family: inherit;
  background: transparent;
  box-sizing: border-box;
  line-height: 20px !important;
}

.excel-hint {
  margin-top: 12px;
  padding: 8px 12px;
  background: #f0f9ff;
  border: 1px solid #bae6fd;
  border-radius: 4px;
  font-size: 12px;
  color: #0369a1;
  display: flex;
  align-items: center;
  gap: 8px;
}

.excel-hint .el-icon {
  font-size: 14px;
}

.change-data-hint {
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.change-data-hint-left {
  display: flex;
  align-items: center;
  gap: 28px;
  min-width: 0;
}

.change-data-dialog-loading-root {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.change-data-dialog-loading-root > .change-data-editor-flex {
  flex: 1 1 auto;
  min-height: 0;
  height: auto;
}

/* 变更数据：标准标题栏后 body 顶内边距与工具栏-表格留白叠加，收紧为与改版前相近 */
.excel-dialog.change-data-dialog--body-only :deep(.el-dialog__body) {
  padding: 0 12px 8px;
}

.excel-dialog.change-data-dialog--body-only .change-data-dialog-loading-root > .change-data-editor-flex > .import-flow-green-table-wrap {
  margin-top: 20px;
}

.change-data-ctx-backdrop {
  position: fixed;
  inset: 0;
  z-index: 10000;
  background: transparent;
}

.change-data-ctx-menu {
  position: fixed;
  z-index: 10001;
  margin: 0;
  padding: 6px;
  min-width: 132px;
  list-style: none;
  background: #e4f2ef;
  border: 1px solid #c5e4dd;
  border-radius: 10px;
  box-shadow: 0 8px 22px rgba(15, 23, 42, 0.1);
  font-size: 13px;
  --change-data-ctx-teal: #6abfb2;
  --change-data-ctx-teal-hover: #7bc9bd;
}

.change-data-ctx-menu__item {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin: 4px 0;
  padding: 4px 12px;
  min-height: 0;
  cursor: pointer;
  user-select: none;
  border-radius: 6px;
  color: #fff;
  font-weight: 500;
  line-height: 1.25;
  letter-spacing: 0.04em;
  border: none;
  background: var(--change-data-ctx-teal);
  text-shadow: 0 1px 0 rgba(0, 0, 0, 0.08);
  transition: filter 0.12s ease, transform 0.08s ease, background 0.12s ease;
}

.change-data-ctx-menu__icon {
  display: inline-flex;
  flex-shrink: 0;
  font-size: 15px;
  line-height: 1;
}

.change-data-ctx-menu__icon .el-icon {
  vertical-align: middle;
}

.change-data-ctx-menu__label {
  flex: 0 1 auto;
}

.change-data-ctx-menu__item:first-child {
  margin-top: 0;
}

.change-data-ctx-menu__item:last-child {
  margin-bottom: 0;
}

.change-data-ctx-menu__item:hover {
  background: var(--change-data-ctx-teal-hover);
  filter: none;
}

.change-data-ctx-menu__item:active {
  filter: brightness(0.94);
  transform: scale(0.98);
}

.change-data-dialog-footer-row {
  flex-shrink: 0;
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 180px;
  padding: 10px 20px;
  background: #f5f7fa;
  border-top: 1px solid #e4e7ed;
}

.change-data-dialog-footer-pagination {
  flex: 0 1 auto;
  min-width: 0;
  display: flex;
  justify-content: flex-end;
  align-items: center;
}

.change-data-dialog-footer-pagination :deep(.el-pagination) {
  flex-wrap: wrap;
  row-gap: 6px;
}

.change-data-dialog-footer-actions {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 12px;
}

.detail-note-meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
  color: #606266;
  font-size: 12px;
}

.detail-note-add {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 12px;
}

.detail-note-list {
  max-height: 360px;
  overflow: auto;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 8px;
}

.detail-note-empty {
  text-align: center;
  color: #909399;
  padding: 24px 0;
}

.detail-note-item {
  border-bottom: 1px dashed #ebeef5;
  padding: 8px 0;
}

.detail-note-item:last-child {
  border-bottom: none;
}

.detail-note-item__meta {
  display: flex;
  justify-content: space-between;
  color: #909399;
  font-size: 12px;
  margin-bottom: 4px;
}

.detail-note-item__content {
  color: #303133;
  line-height: 1.5;
  white-space: pre-wrap;
}

/* 表格区域滚动条 */
.table-container::-webkit-scrollbar {
  width: 6px;
  height: 6px;
}

.table-container::-webkit-scrollbar-track {
  background: #f1f5f9;
  border-radius: 3px;
}

.table-container::-webkit-scrollbar-thumb {
  background: #cbd5e1;
  border-radius: 3px;
  transition: background 0.2s ease;
}

.table-container::-webkit-scrollbar-thumb:hover {
  background: #94a3b8;
}
</style>

<!-- 填写规则 tooltip 内容（popper 在 body，需非 scoped）- 更明显、加粗 -->
<!-- 删除项目弹窗表格：弹窗内容 Teleport 到 body，需非 scoped 样式列宽才生效 -->
<style>
/* 删除项目弹窗 el-table：表头/表体各一张表，须同宽且 table-layout:fixed，否则列竖线错位 */
.lplan-delete-project-table .el-table__header-wrapper table,
.lplan-delete-project-table .el-table__body-wrapper table {
  table-layout: fixed !important;
  width: 100% !important;
}
.lplan-delete-project-table .el-table__header-wrapper colgroup col,
.lplan-delete-project-table .el-table__body-wrapper colgroup col {
  min-width: 0;
}

/* 删除项目弹窗：选择列样式优化（对齐主表选择列风格） */
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection) {
  background-color: #f5f7fa;
  text-align: center !important;
}

/* 导入入口链：删除项目表头绿色（覆盖上方选择列表头灰底；与变更数据表头一致） */
.lplan-delete-project-table.import-flow-green-header .el-table__header-wrapper th {
  background-color: #67C23A !important;
}
.lplan-delete-project-table.import-flow-green-header .el-table__header-wrapper th .cell {
  color: #050e0d !important;
}
.lplan-delete-project-table.import-flow-green-header .el-table__body td.el-table-column--selection {
  background-color: #f5f7fa;
}
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection .cell) {
  padding: 0 !important;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* 页面说明书弹窗：与填写/公式规则提示条同款主色与描边 */
.page-manual-dialog.el-dialog {
  max-width: 94vw;
  border-radius: 8px;
  border: 2px solid #409eff;
  box-shadow: 0 4px 20px rgba(64, 158, 255, 0.25);
}
.page-manual-dialog .el-dialog__header {
  padding-bottom: 12px;
  margin-right: 0;
  border-bottom: 2px solid #409eff;
}
.page-manual-dialog .el-dialog__title {
  font-weight: 700;
  color: #409eff;
  font-size: 16px;
}
.page-manual-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.page-manual-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  background: #f8fafc;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
}
.page-manual-file-input {
  position: absolute;
  width: 0;
  height: 0;
  opacity: 0;
  pointer-events: none;
}
.page-manual-main {
  display: flex;
  gap: 12px;
  align-items: stretch;
  min-height: 420px;
  max-height: min(72vh, 720px);
}
.page-manual-cover-aside {
  flex: 1 1 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.page-manual-cover-title {
  font-size: 12px;
  font-weight: 700;
  color: #409eff;
}
.page-manual-cover-title-hint {
  font-weight: 500;
  color: #64748b;
  margin-left: 4px;
}
.page-manual-cover-img.el-image {
  width: 100%;
  max-height: min(66vh, 620px);
  border-radius: 6px;
  border: 1px solid #b3d8ff;
  background: #fff;
  cursor: zoom-in;
}
.page-manual-cover-img.el-image .el-image__inner {
  max-height: min(66vh, 620px);
  object-fit: contain;
}
.page-manual-ppt-wrap {
  flex: 0 0 260px;
  width: 260px;
  border: 1px solid #b3d8ff;
  border-radius: 8px;
  background: #fff;
  overflow: auto;
}
.page-manual-ppt-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  min-height: 380px;
  padding: 24px;
  text-align: center;
  color: #64748b;
  font-size: 13px;
  line-height: 1.6;
}
.page-manual-ppt-title {
  color: #409eff;
  font-size: 14px;
  font-weight: 700;
}
.page-manual-ppt-desc {
  max-width: 420px;
}

.fill-rule-tooltip.fill-rule-tooltip,
.formula-rule-tooltip.formula-rule-tooltip {
  max-width: 480px;
  padding: 16px 20px !important;
  background: #fff !important;
  border: 2px solid #409EFF !important;
  box-shadow: 0 4px 20px rgba(64, 158, 255, 0.25) !important;
  border-radius: 8px !important;
}
.fill-rule-tooltip .fill-rule-content,
.formula-rule-tooltip .fill-rule-content {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  line-height: 1.7;
  text-align: left;
}
.fill-rule-tooltip .fill-rule-title,
.formula-rule-tooltip .fill-rule-title {
  font-size: 14px;
  font-weight: 700;
  color: #409EFF;
  margin-bottom: 10px;
  padding-bottom: 6px;
  border-bottom: 2px solid #409EFF;
}
.fill-rule-tooltip .fill-rule-list,
.formula-rule-tooltip .fill-rule-list {
  margin-bottom: 6px;
  font-weight: 600;
}
.fill-rule-tooltip .fill-rule-list:last-child,
.formula-rule-tooltip .fill-rule-list:last-child {
  margin-bottom: 0;
}

/* 全局紧凑表格行高 - 覆盖 Element Plus 默认 */
.table-detail-data.el-table .el-table__body tr {
  height: auto !important;
}
.table-detail-data.el-table .el-table__body td.el-table__cell {
  padding: 0 !important;
}
.table-detail-data.el-table .cell {
  padding: 0 6px !important;
  line-height: 20px !important;
  height: auto !important;
  min-height: 0 !important;
}
.table-detail-data.el-table .el-table__body .cell > span {
  line-height: 20px !important;
  font-size: 12px !important;
}
</style>
