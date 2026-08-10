<template>
  <div class="lplan-container" :class="{ 'merged-mode': mergedMode }">
    <!-- 顶部工具栏 -->
    <div class="top-toolbar">
      <div class="toolbar-content">
        <div class="toolbar-section">
          <span class="label">年份：</span>
          <el-date-picker
            v-model="queryYear"
            type="year"
            size="small" 
            format="YYYY"
            value-format="YYYY"
            placeholder="年份"
            style="width: 120px;"
            @change="handleYearChange"
            clearable>
          </el-date-picker>
          <el-button-group size="small" class="optical-plan-type-btns">
            <el-button
              :type="currentPlanType === 'month' ? 'primary' : 'default'"
              @click="switchOpticalPlanType('month')">
              月
            </el-button>
            <el-button
              :type="currentPlanType === 'week' ? 'primary' : 'default'"
              @click="switchOpticalPlanType('week')">
              周
            </el-button>
          </el-button-group>
        </div>
        
        <!-- 筛选 + 排序（排序在筛选后面，间隔 50px） -->
        <div class="filter-sort-wrapper">
          <div class="toolbar-section filter-section">
            <span class="label">筛选：</span>
            <div class="filter-conditions">
              <div 
                v-for="(filter, index) in filterConditions" 
                :key="index" 
                class="filter-item">
                <el-select 
                  v-model="filter.column"
                  size="small" 
                  placeholder="选择表头"
                  style="width: 140px;"
                  clearable>
                  <el-option
                    v-for="col in availableColumns"
                    :key="col.prop"
                    :label="col.label"
                    :value="col.prop">
                  </el-option>
                </el-select>
                <el-input
                  v-model="filter.keyword"
                  size="small"
                  placeholder="输入关键字"
                  style="width: 150px; margin-left: 8px;"
                  clearable>
                </el-input>
                <el-button
                  v-if="index === filterConditions.length - 1"
                  type="primary"
                  size="small"
                  :icon="Plus"
                  circle
                  style="margin-left: 8px;"
                  @click="addFilterCondition">
                </el-button>
                <el-button
                  v-else
                  type="danger"
                  size="small"
                  :icon="Close"
                  circle
                  style="margin-left: 8px;"
                  @click="removeFilterCondition(index)">
                </el-button>
              </div>
            </div>
          </div>
          <!-- 排序区域 -->
          <div class="toolbar-section sort-section">
            <span class="label">排序：</span>
            <div class="sort-conditions">
              <div v-if="sortRules.length === 0" class="sort-item">
                <span class="sort-none-tip">不排序</span>
                <el-button type="primary" size="small" :icon="Plus" circle @click="addSortRule"> </el-button>
              </div>
              <div
                v-for="(rule, index) in sortRules"
                :key="index"
                class="sort-item">
                <span class="sort-order-label">第{{ index + 1 }}排序</span>
                <el-select
                  :model-value="rule.column"
                  @update:model-value="(val) => setSortColumn(index, val)"
                  size="small"
                  placeholder="选择表头"
                  style="width: 140px;"
                  clearable>
                  <el-option
                    v-for="col in availableColumns"
                    :key="col.prop"
                    :label="col.label"
                    :value="col.prop">
                  </el-option>
                </el-select>
                <div class="sort-order-btns">
                  <el-button
                    :type="rule.column && rule.order === 'asc' ? 'primary' : 'default'"
                    size="small"
                    :icon="ArrowUp"
                    circle
                    title="正序"
                    class="sort-order-btn"
                    @click="setSortOrder(index, 'asc')">
                  </el-button>
                  <el-button
                    :type="rule.column && rule.order === 'desc' ? 'primary' : 'default'"
                    size="small"
                    :icon="ArrowDown"
                    circle
                    title="倒序"
                    class="sort-order-btn"
                    @click="setSortOrder(index, 'desc')">
                  </el-button>
                </div>
                <el-button
                  v-if="index === sortRules.length - 1"
                  type="primary"
                  size="small"
                  :icon="Plus"
                  circle
                  style="margin-left: 4px;"
                  @click="addSortRule">
                </el-button>
                <el-button
                  v-else
                  type="danger"
                  size="small"
                  :icon="Close"
                  circle
                  style="margin-left: 4px;"
                  @click="removeSortRule(index)">
                </el-button>
              </div>
            </div>
          </div>
        </div>
        
        <div class="toolbar-buttons-right">
          <el-button type="primary" size="small" @click="handleQueryClick" class="query-trigger-btn">
            <el-icon><Search /></el-icon>
            查询
          </el-button>
          <el-button type="primary" size="small" @click="clearAllLplanFilters">
            清除筛选
          </el-button>
          <el-button type="info" size="small" @click="exportCurrentTabData" class="export-data-btn">
            <el-icon><Download /></el-icon>
            导出数据
          </el-button>
        </div>
      </div>
    </div>

    <!-- Tab切换 -->
    <el-tabs v-model="activeTab" class="lplan-tabs" @tab-click="handleTabClick">
      <!-- 基础数据链接 -->
      <el-tab-pane name="baseLink">
        <template #label>
          <span 
            style="cursor: pointer; display: inline-block; width: 100%; height: 100%;" 
            @click.stop="openBaseInNewTab">
            基础数据
          </span>
        </template>
      </el-tab-pane>
      
      <!-- 光学投产计划：一个 Tab，由 [月][周] 按钮控制显示周表或月表 -->
      <el-tab-pane :label="planViewType === 'week' ? '光学投产计划-周' : '光学投产计划-月'" name="opticalPlan">
        <!-- 周：选中周时显示 -->
        <div class="table-container" data-tab="partSummaryWeek" v-show="planViewType === 'week'">
          <el-table
            :key="`psw-${partSummaryWeekColumns?.length || 0}-${sortTableKey}`"
            :data="partSummaryWeekDisplayData"
            class="table-part-summary-week"
            border
            height="calc(100vh - 220px)"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="getCellStyle"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            @sort-change="handleTableSortChange">
            <el-table-column type="index" label="序号" width="60" align="center" fixed="left" :index="(index) => (partSummaryWeekPageNum - 1) * partSummaryWeekPageSize + index + 1"></el-table-column>
            <el-table-column
              v-for="(col, index) in (partSummaryWeekColumns || [])"
              :key="`psw-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="isDateRelatedColumn(col.prop) ? getColumnWidth(col) : getHeaderAutoWidth(col.label)"
              :align="col.align || 'center'"
              :fixed="index < 3 ? 'left' : false"
              :header-cell-class-name="col.prop === firstAnchorWeekKey ? 'expired-header' : (isColumnExpired(col.prop) ? 'expired-header' : '')"
              :cell-class-name="col.prop === firstAnchorWeekKey ? 'expired-cell' : (isColumnExpired(col.prop) ? 'expired-cell' : '')"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getOpticalHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span v-if="col.prop === '总需求'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, calculateTotal(row)) }}
                </span>
                <span v-else style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                {{ formatValue(col.prop, row[col.prop]) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-container" data-tab="partSummaryWeek">
            <el-pagination
              v-model:current-page="partSummaryWeekPageNum"
              v-model:page-size="partSummaryWeekPageSize"
              :page-sizes="[10, 50, 100, 300]"
              :total="partSummaryWeekTotal"
              layout="total, sizes, prev, next, jumper"
              @size-change="handlePartSummaryWeekPageSizeChange"
              @current-change="handlePartSummaryWeekPageChange">
            </el-pagination>
          </div>
        </div>
        <!-- 月：选中月时显示 -->
        <div class="table-container" data-tab="partSummaryMonth" v-show="planViewType === 'month'">
          <el-table
            :key="`psm-${partSummaryMonthColumns?.length || 0}-${sortTableKey}`"
            :data="partSummaryMonthDisplayData"
            class="table-part-summary-month"
            border
            height="calc(100vh - 200px)"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="getCellStyle"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            @sort-change="handleTableSortChange">
            <el-table-column type="index" label="序号" width="60" align="center" fixed="left" :index="(index) => (partSummaryMonthPageNum - 1) * partSummaryMonthPageSize + index + 1"></el-table-column>
            <el-table-column
              v-for="(col, index) in (partSummaryMonthColumns || [])"
              :key="`psm-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="isDateRelatedColumn(col.prop) ? getColumnWidth(col) : getHeaderAutoWidth(col.label)"
              :align="col.align || 'center'"
              :header-cell-class-name="isColumnExpired(col.prop) ? 'expired-header' : ''"
              :cell-class-name="isColumnExpired(col.prop) ? 'expired-cell' : ''"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getOpticalHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span v-if="col.prop === '总需求'">
                  {{ formatValue(col.prop, calculateTotal(row)) }}
                </span>
                <span v-else-if="col.prop === '当月过期'">
                  {{ formatValue(col.prop, aggregateOpticalExpiredWeeksCurrentMonth(row)) }}
                </span>
                <span v-else-if="col.prop === 'Total-26'">
                  {{ formatValue(col.prop, getOpticalTotal26(row)) }}
                </span>
                <span v-else-if="col.prop.endsWith('月')">
                  {{ formatValue(col.prop, aggregateWeekToMonth(row, col.prop)) }}
                </span>
                <span v-else>
                {{ formatValue(col.prop, row[col.prop]) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-container" data-tab="partSummaryMonth">
            <el-pagination
              v-model:current-page="partSummaryMonthPageNum"
              v-model:page-size="partSummaryMonthPageSize"
              :page-sizes="[10, 50, 100, 300]"
              :total="partSummaryMonthTotal"
              layout="total, sizes, prev, next, jumper"
              @size-change="handlePartSummaryMonthPageSizeChange"
              @current-change="handlePartSummaryMonthPageChange">
            </el-pagination>
          </div>
        </div>
      </el-tab-pane>

      <!-- PCBA投产计划：同光学，[月][周] 切换表头（周=48周，月=12月每四周归属），其他表头不变 -->
      <el-tab-pane :label="planViewType === 'week' ? 'PCBA投产计划(前置两周)-周' : 'PCBA投产计划(前置两周)-月'" name="pcbaPlan">
        <div class="table-container" data-tab="pcbaPlan" v-show="activeTab === 'pcbaPlan'">
          <el-table
            :key="`pcba-plan-${planViewType}-${pcbaPlanDisplayColumns?.length || 0}-${sortTableKey}`"
            :data="pcbaDataDisplay"
            class="table-pcba-plan"
            border
            height="calc(100vh - 220px)"
            :header-cell-style="getPcbaHeaderCellStyle"
            :cell-style="getPcbaCellStyle"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            @sort-change="handleTableSortChange">
            <el-table-column type="index" label="序号" width="60" align="center" fixed="left" :index="(index) => (pcbaDataPageNum - 1) * pcbaDataPageSize + index + 1"></el-table-column>
            <!-- 前 9 列：项目 ~ PCB料号 -->
            <el-table-column
              v-for="(col, index) in pcbaPlanFirstCols"
              :key="`pcba-plan-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="getHeaderAutoWidth(col.label)"
              :align="col.align || 'center'"
              :fixed="index < 2 ? 'left' : false"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, row[col.prop]) }}
                </span>
              </template>
            </el-table-column>
            <!-- 一级表头 MFG：PCBA库存、PCBA OPO -->
            <el-table-column label="MFG" align="center" header-align="center" header-cell-class-name="pcba-group-header">
              <el-table-column
                v-for="(col, idx) in pcbaPlanMFGCols"
                :key="`pcba-mfg-${col.prop}-${idx}`"
                :prop="col.prop"
                :label="col.label"
                :column-key="col.prop"
                :sortable="false"
                :width="getHeaderAutoWidth(col.label)"
                align="center"
                show-overflow-tooltip>
                <template #header>
                  <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                  <LplanColumnHeaderFilter
                    v-else
                    :column-prop="col.prop"
                    :label="col.label"
                    :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                    :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                    :selected-values="getColumnFilteredValues(col.prop)"
                    :sort-order="getLplanHeaderSortOrder(col.prop)"
                    @sort-click="handleLplanHeaderSortClick(col.prop)"
                    @filter-commit="commitLplanHeaderColumnFilter"
                  />
                </template>
                <template #default="{ row }">
                  <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                    {{ formatValue(col.prop, row[col.prop]) }}
                  </span>
                </template>
              </el-table-column>
            </el-table-column>
            <!-- 一级表头 RD：PCBA库存、PCBA OPO、PCB库存、PCB OPO -->
            <el-table-column label="RD" align="center" header-align="center" header-cell-class-name="pcba-group-header">
              <el-table-column
                v-for="(col, idx) in pcbaPlanRDCols"
                :key="`pcba-rd-${col.prop}-${idx}`"
                :prop="col.prop"
                :label="col.label"
                :column-key="col.prop"
                :sortable="false"
                :width="getHeaderAutoWidth(col.label)"
                align="center"
                show-overflow-tooltip>
                <template #header>
                  <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                  <LplanColumnHeaderFilter
                    v-else
                    :column-prop="col.prop"
                    :label="col.label"
                    :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                    :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                    :selected-values="getColumnFilteredValues(col.prop)"
                    :sort-order="getLplanHeaderSortOrder(col.prop)"
                    @sort-click="handleLplanHeaderSortClick(col.prop)"
                    @filter-commit="commitLplanHeaderColumnFilter"
                  />
                </template>
                <template #default="{ row }">
                  <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                    {{ formatValue(col.prop, row[col.prop]) }}
                  </span>
                </template>
              </el-table-column>
            </el-table-column>
            <!-- 其余列：周/月 + 本月过期 + Total-25/26 -->
            <el-table-column
              v-for="(col, index) in pcbaPlanRestCols"
              :key="`pcba-plan-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="isDateRelatedColumn(col.prop) ? getColumnWidth(col) : getHeaderAutoWidth(col.label)"
              :align="col.align || 'center'"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span v-if="col.prop && col.prop.includes('`')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, getOpticalWeekValuePre2Weeks(row, col.prop)) }}
                </span>
                <span v-else-if="col.prop === '本月过期'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, aggregatePcbaExpiredWeeksCurrentMonth(row)) }}
                </span>
                <span v-else-if="col.prop && col.prop.endsWith('月')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, aggregatePcbaWeekToMonth(row, col.prop)) }}
                </span>
                <span v-else-if="col.prop === 'Total-25'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, getPcbaTotal25(row)) }}
                </span>
                <span v-else-if="col.prop === 'Total-26'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, getPcbaTotal26(row)) }}
                </span>
                <span v-else style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, row[col.prop]) }}
                </span>
              </template>
            </el-table-column>
            <!-- 仅周报表：一级表头 PCBA投产-光学投产，二级 校验-25、校验-26 -->
            <el-table-column v-if="planViewType === 'week'" label="PCBA投产-光学投产" align="center" header-align="center" header-cell-class-name="pcba-group-header">
              <el-table-column prop="校验-25" label="校验-25" width="100" align="center" show-overflow-tooltip>
                <template #default="{ row }">
                  <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                    {{ formatValue('校验-25', getPcbaVerify25(row)) }}
                  </span>
                </template>
              </el-table-column>
              <el-table-column prop="校验-26" label="校验-26" width="100" align="center" show-overflow-tooltip>
                <template #default="{ row }">
                  <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                    {{ formatValue('校验-26', getPcbaVerify26(row)) }}
                  </span>
                </template>
              </el-table-column>
            </el-table-column>
            <!-- 仅周报表：最后差异（与 PCBA投产-光学投产 同级，不分一二级） -->
            <el-table-column v-if="planViewType === 'week'" prop="最后差异" label="最后差异" width="100" align="center" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue('最后差异', getPcbaVerifyTotal(row)) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-container" data-tab="pcbaPlan">
            <el-pagination
              v-model:current-page="pcbaDataPageNum"
              v-model:page-size="pcbaDataPageSize"
              :page-sizes="[10, 50, 100, 300]"
              :total="pcbaDataTotal"
              layout="total, sizes, prev, next, jumper"
              @size-change="handlePcbaDataPageSizeChange"
              @current-change="handlePcbaDataPageChange">
            </el-pagination>
          </div>
        </div>
      </el-tab-pane>

      <!-- PCBA投产计划-周/月：表头与前置两周版一致，数据原汁原味匹配光学投产计划（无前置两周） -->
      <el-tab-pane :label="planViewType === 'week' ? 'PCBA投产计划-周' : 'PCBA投产计划-月'" name="pcbaPlanRaw">
        <div class="table-container" data-tab="pcbaPlanRaw" v-show="activeTab === 'pcbaPlanRaw'">
          <el-table
            :key="`pcba-plan-raw-${planViewType}-${pcbaPlanRawDisplayColumns?.length || 0}-${sortTableKey}`"
            :data="pcbaDataRawDisplay"
            class="table-pcba-plan"
            border
            height="calc(100vh - 220px)"
            :header-cell-style="getPcbaHeaderCellStyle"
            :cell-style="getPcbaCellStyle"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            @sort-change="handleTableSortChange">
            <el-table-column type="index" label="序号" width="60" align="center" fixed="left" :index="(index) => (pcbaDataRawPageNum - 1) * pcbaDataRawPageSize + index + 1"></el-table-column>
            <el-table-column
              v-for="(col, index) in pcbaPlanRawFirstCols"
              :key="`pcba-plan-raw-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="getHeaderAutoWidth(col.label)"
              :align="col.align || 'center'"
              :fixed="index < 2 ? 'left' : false"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, row[col.prop]) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="MFG" align="center" header-align="center" header-cell-class-name="pcba-group-header">
              <el-table-column
                v-for="(col, idx) in pcbaPlanRawMFGCols"
                :key="`pcba-raw-mfg-${col.prop}-${idx}`"
                :prop="col.prop"
                :label="col.label"
                :column-key="col.prop"
                :sortable="false"
                :width="getHeaderAutoWidth(col.label)"
                align="center"
                show-overflow-tooltip>
                <template #header>
                  <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                  <LplanColumnHeaderFilter
                    v-else
                    :column-prop="col.prop"
                    :label="col.label"
                    :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                    :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                    :selected-values="getColumnFilteredValues(col.prop)"
                    :sort-order="getLplanHeaderSortOrder(col.prop)"
                    @sort-click="handleLplanHeaderSortClick(col.prop)"
                    @filter-commit="commitLplanHeaderColumnFilter"
                  />
                </template>
                <template #default="{ row }">
                  <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                    {{ formatValue(col.prop, row[col.prop]) }}
                  </span>
                </template>
              </el-table-column>
            </el-table-column>
            <el-table-column label="RD" align="center" header-align="center" header-cell-class-name="pcba-group-header">
              <el-table-column
                v-for="(col, idx) in pcbaPlanRawRDCols"
                :key="`pcba-raw-rd-${col.prop}-${idx}`"
                :prop="col.prop"
                :label="col.label"
                :column-key="col.prop"
                :sortable="false"
                :width="getHeaderAutoWidth(col.label)"
                align="center"
                show-overflow-tooltip>
                <template #header>
                  <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                  <LplanColumnHeaderFilter
                    v-else
                    :column-prop="col.prop"
                    :label="col.label"
                    :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                    :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                    :selected-values="getColumnFilteredValues(col.prop)"
                    :sort-order="getLplanHeaderSortOrder(col.prop)"
                    @sort-click="handleLplanHeaderSortClick(col.prop)"
                    @filter-commit="commitLplanHeaderColumnFilter"
                  />
                </template>
                <template #default="{ row }">
                  <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                    {{ formatValue(col.prop, row[col.prop]) }}
                  </span>
                </template>
              </el-table-column>
            </el-table-column>
            <el-table-column
              v-for="(col, index) in pcbaPlanRawRestCols"
              :key="`pcba-plan-raw-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="isDateRelatedColumn(col.prop) ? getColumnWidth(col) : getHeaderAutoWidth(col.label)"
              :align="col.align || 'center'"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span v-if="col.prop && col.prop.includes('`')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, getOpticalWeekValue(row, col.prop)) }}
                </span>
                <span v-else-if="col.prop === '本月过期'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, aggregatePcbaExpiredWeeksCurrentMonthRaw(row)) }}
                </span>
                <span v-else-if="col.prop && col.prop.endsWith('月')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, aggregatePcbaWeekToMonthRaw(row, col.prop)) }}
                </span>
                <span v-else-if="col.prop === 'Total-25'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, getPcbaTotal25Raw(row)) }}
                </span>
                <span v-else-if="col.prop === 'Total-26'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, getPcbaTotal26Raw(row)) }}
                </span>
                <span v-else style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, row[col.prop]) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-container" data-tab="pcbaPlanRaw">
            <el-pagination
              v-model:current-page="pcbaDataRawPageNum"
              v-model:page-size="pcbaDataRawPageSize"
              :page-sizes="[10, 50, 100, 300]"
              :total="pcbaDataRawTotal"
              layout="total, sizes, prev, next, jumper"
              @size-change="handlePcbaDataRawPageSizeChange"
              @current-change="handlePcbaDataRawPageChange">
            </el-pagination>
          </div>
        </div>
      </el-tab-pane>

      <!-- PCBA累计差异：与 PCBA投产计划(前置两周)-周 同一数据集，表头不同，值后续补充 -->
      <el-tab-pane label="PCBA累计差异" name="pcbaCumulativeDiff">
        <div class="table-container" data-tab="pcbaCumulativeDiff" v-show="activeTab === 'pcbaCumulativeDiff'">
          <el-table
            :data="pcbaDataDisplay"
            class="table-pcba-plan"
            border
            height="calc(100vh - 220px)"
            :header-cell-style="getPcbaHeaderCellStyle"
            :cell-style="getPcbaCellStyle"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            @sort-change="handleTableSortChange">
            <el-table-column type="index" label="序号" width="60" align="center" fixed="left" :index="(index) => (pcbaDataPageNum - 1) * pcbaDataPageSize + index + 1"></el-table-column>
            <el-table-column
              v-for="(col, index) in cumulativeDiffColumns"
              :key="`cumulative-diff-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="col.width"
              :align="'center'"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getPcbaHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(col.prop, row[col.prop]) }}
                </span>
              </template>
            </el-table-column>
            <!-- 按前置两周周表的未过期周生成对应的累计差异周列表头 -->
            <el-table-column
              v-for="(weekProp, index) in pcbaActiveWeekHeaders"
              :key="`cumulative-week-${weekProp}-${index}`"
              :prop="weekProp"
              :label="weekProp"
              :column-key="weekProp"
              :sortable="false"
              :width="100"
              align="center"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(weekProp)">{{ weekProp }}</template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="weekProp"
                  :label="weekProp"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getPcbaHeaderFilterKeys(weekProp)"
                  :selected-values="getColumnFilteredValues(weekProp)"
                  :sort-order="getLplanHeaderSortOrder(weekProp)"
                  @sort-click="handleLplanHeaderSortClick(weekProp)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatValue(weekProp, getPcbaCumulativeDiff(row, weekProp)) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-container" data-tab="pcbaCumulativeDiff">
            <el-pagination
              v-model:current-page="pcbaDataPageNum"
              v-model:page-size="pcbaDataPageSize"
              :page-sizes="[10, 50, 100, 300]"
              :total="pcbaDataTotal"
              layout="total, sizes, prev, next, jumper"
              @size-change="handlePcbaDataPageSizeChange"
              @current-change="handlePcbaDataPageChange">
            </el-pagination>
          </div>
        </div>
      </el-tab-pane>

      <!-- BOM报表：以 base 上 BOM 清单基础数据为模板，先显示唯一主键 + 每月列；tab 名随 [月/周] 按钮切换 -->
      <el-tab-pane :label="planViewType === 'week' ? 'BOM报表-周' : 'BOM报表-月'" name="bomReport">
        <div
          class="table-container"
          data-tab="bomReport"
          v-show="activeTab === 'bomReport'"
          v-loading="bomLoading"
          element-loading-text="正在加载BOM清单，请稍候..."
          element-loading-background="rgba(0, 0, 0, 0.3)">
          <el-table
            :key="`bom-report-${bomReportDisplay?.length || 0}`"
            :data="bomReportDisplay"
            class="table-bom-report"
            border
            height="calc(100vh - 220px)"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="getCellStyle"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            @sort-change="handleTableSortChange">
            <el-table-column type="index" label="序号" width="60" align="center" fixed="left" :index="(index) => (bomReportPageNum - 1) * bomReportPageSize + index + 1"></el-table-column>
            <el-table-column
              v-for="(col, index) in bomReportAllColumns"
              :key="`bom-report-${col.prop}-${index}`"
              :prop="col.prop"
              :label="col.label"
              :column-key="col.prop"
              :sortable="false"
              :width="col.width"
              :align="col.align || 'center'"
              show-overflow-tooltip>
              <template #header>
                <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">
                  <template v-if="Array.isArray(col.label)">
                    <div v-for="(line, idx) in col.label" :key="idx">{{ line }}</div>
                  </template>
                  <template v-else>{{ col.label }}</template>
                </template>
                <LplanColumnHeaderFilter
                  v-else
                  :column-prop="col.prop"
                  :label="col.label"
                  :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                  :filter-keys="getBomReportHeaderFilterKeys(col.prop)"
                  :selected-values="getColumnFilteredValues(col.prop)"
                  :sort-order="getLplanHeaderSortOrder(col.prop)"
                  @sort-click="handleLplanHeaderSortClick(col.prop)"
                  @filter-commit="commitLplanHeaderColumnFilter"
                />
              </template>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ (col.isMonth || col.isWeek) ? formatBomMonthValue(row[col.prop]) : (row[col.prop] ?? '') }}
                </span>
              </template>
            </el-table-column>
            <!-- 6个月总需求：前6个月相加 -->
            <el-table-column
              label="6个月总需求"
              width="110"
              align="right"
              show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatBomMonthValue(getBomSixMonthTotal(row)) }}
                </span>
              </template>
            </el-table-column>
            <!-- 总需求：12个月相加 -->
            <el-table-column
              label="总需求"
              width="110"
              align="right"
              show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ formatBomMonthValue(getBomTwelveMonthTotal(row)) }}
                </span>
              </template>
            </el-table-column>
            <!-- MC：放在总需求之后 -->
            <el-table-column
              label="MC"
              width="100"
              align="center"
              show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                  {{ row['MC'] ?? '' }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <div class="pagination-container" data-tab="bomReport">
            <el-pagination
              v-model:current-page="bomReportPageNum"
              v-model:page-size="bomReportPageSize"
              :page-sizes="[10, 50, 100, 300]"
              :total="bomReportTotal"
              layout="total, sizes, prev, next, jumper"
              @size-change="handleBomReportPageSizeChange"
              @current-change="handleBomReportPageChange">
            </el-pagination>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, nextTick, watch } from 'vue'
import { ElMessage, ElLoading, ElMessageBox } from 'element-plus'
import { InfoFilled, Plus, Delete, ArrowUp, ArrowDown, Upload, UploadFilled, DocumentCopy, Close, Download, Monitor, Cpu, Search } from '@element-plus/icons-vue'
import LplanColumnHeaderFilter from '../components/LplanColumnHeaderFilter.vue'
import * as XLSX from 'xlsx'
import { 
  getLPlanData, 
  saveLPlanBasicData, 
  saveLPlanProjects, 
  getLPlanBasicData,
  getLPlanBasicDataByProject,
  deleteLPlanProjects, 
  deleteLPlanProjectsByProject,
  savePCBAProjects,
  getPCBAData,
  saveBOMData,
  getBOMData
} from '../api/poi'
import {
  anchorKeysForYear,
  resolveLplanYear,
  formatLplanWeekHeaderLabel,
  buildWeekToMonthMap,
  parseAnchorKey,
  lplanAnchorSlotEndDate,
  isLplanAnchorWeekKey,
  isAnchorWeekExpired,
  isAnchorWeekFuture
} from '../utils/lplanWeekHeaders.js'

const props = defineProps({
  mergedMode: { type: Boolean, default: false },
  externalActiveTab: { type: String, default: '' },
  externalYear: { type: [String, Number], default: '' }
})

// Tab切换（光学投产计划合并为一个 Tab，由 [月][周] 按钮控制显示周表或月表）
const activeTab = ref('opticalPlan')  // 默认显示：光学投产计划

// 全局 月/周 切换：以 [月][周] 按钮为准，所有报表（光学、PCBA前置两周、PCBA原味）统一
const planViewType = ref('week')  // 'week' | 'month'
const currentPlanType = computed(() => planViewType.value)
const switchOpticalPlanType = (type) => {
  planViewType.value = type
}

// 筛选条件
const filterConditions = ref([
  { column: '', keyword: '' }  // 初始一个空的筛选条件
])

// 排序规则（支持多列排序；空数组表示不排序）
const sortRules = ref([])
const headerFilterState = ref({})
/** 表头勾选筛选中的「空白」，与需求计划投产明细 (空白) 一致 */
const LPLAN_HEADER_FILTER_EMPTY = '__LPLAN_FILTER_EMPTY__'

// 用 computed 显式依赖每条规则的 column/order，保证多列排序变化时表格会重新排序
const activeSortRules = computed(() => {
  return sortRules.value
    .filter(r => r && String(r.column || '').trim() !== '')
    .map(r => ({ column: r.column, order: r.order || 'asc' }))
})

// 表格 key 用排序状态，排序变化时强制表格重渲染以显示新顺序
const sortTableKey = computed(() =>
  activeSortRules.value.map(r => `${r.column}:${r.order}`).join('|') || 'no-sort'
)

const normalizeFilterValue = (value) => {
  if (value == null) return ''
  return String(value).trim()
}

/** 周列、月聚合列、过期/合计列：表头不提供筛选与排序（与 isDateRelatedColumn 一致） */
const isLplanPeriodTableHeaderColumn = (prop) => {
  if (!prop || typeof prop !== 'string') return false
  if (isLplanAnchorWeekKey(prop)) return true
  if (prop.includes('`')) return true
  if (prop.endsWith('月')) return true
  if (prop === '本月过期' || prop === '当月过期' || prop === 'Total-25' || prop === 'Total-26') return true
  return false
}

const getColumnFilteredValues = (prop) => {
  const values = headerFilterState.value?.[prop]
  return Array.isArray(values) ? values : []
}

const applyToolbarFilterConditions = (rows) => {
  const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
  if (!activeFilters.length) return rows || []
  return (rows || []).filter(row =>
    activeFilters.every(filter => {
      const columnValue = row[filter.column]
      if (columnValue == null || columnValue === '') return false
      return String(columnValue).toLowerCase().includes(filter.keyword.trim().toLowerCase())
    })
  )
}

const applyHeaderColumnFiltersSkip = (rows, skipProp) => {
  const entries = Object.entries(headerFilterState.value || {})
    .filter(([p, values]) => p !== skipProp && Array.isArray(values) && values.length > 0)
  if (!entries.length) return rows || []
  return (rows || []).filter((row) =>
    entries.every(([prop, values]) => {
      if (isLplanPeriodTableHeaderColumn(prop)) return true
      const rowNorm = normalizeFilterValue(row?.[prop])
      return values.some((v) => {
        if (v === LPLAN_HEADER_FILTER_EMPTY) return rowNorm === ''
        return rowNorm === normalizeFilterValue(v)
      })
    })
  )
}

const buildColumnFilterKeysFromRows = (rows, prop) => {
  if (!prop || !Array.isArray(rows) || rows.length === 0) return []
  const set = new Set()
  let hasEmpty = false
  rows.forEach((row) => {
    const key = normalizeFilterValue(row?.[prop])
    if (!key) hasEmpty = true
    else set.add(key)
  })
  const arr = Array.from(set).sort((a, b) => String(a).localeCompare(String(b), 'zh-CN'))
  const out = hasEmpty ? [LPLAN_HEADER_FILTER_EMPTY, ...arr] : arr
  return out.slice(0, 200)
}

/** 光学报表：与 getFilteredData 一致的年份 + 工具栏条件，不含表头列筛选 */
const reportOpticalToolbarOnlyRows = computed(() => {
  const year = queryYear.value
  return tableData.value.filter(row => {
    if (row.isImported !== true) return false
    if (!year) return true
    if ((row.year || '').toString() !== String(year)) return false
    const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
    if (activeFilters.length > 0) {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue == null || columnValue === undefined || columnValue === '') return false
        return String(columnValue).toLowerCase().includes(filter.keyword.trim().toLowerCase())
      })
    }
    return true
  })
})

const reportPcbaToolbarOnlyRows = computed(() => {
  const rows = tableData.value.filter(row => row.isPCBA === true)
  return applyToolbarFilterConditions(rows)
})

const reportBomToolbarOnlyRows = computed(() =>
  applyToolbarFilterConditions(tableData.value.filter(row => row.isBOM === true))
)

const getOpticalHeaderFilterKeys = (prop) =>
  buildColumnFilterKeysFromRows(applyHeaderColumnFiltersSkip(reportOpticalToolbarOnlyRows.value, prop), prop)

const getPcbaHeaderFilterKeys = (prop) =>
  buildColumnFilterKeysFromRows(applyHeaderColumnFiltersSkip(reportPcbaToolbarOnlyRows.value, prop), prop)

const getBomReportHeaderFilterKeys = (prop) =>
  buildColumnFilterKeysFromRows(applyHeaderColumnFiltersSkip(reportBomToolbarOnlyRows.value, prop), prop)

const getLplanHeaderSortOrder = (prop) => {
  const r = sortRules.value[0]
  if (!r || r.column !== prop) return null
  return r.order === 'desc' ? 'desc' : 'asc'
}

const handleLplanHeaderSortClick = (prop) => {
  if (isLplanPeriodTableHeaderColumn(prop)) return
  const cur = sortRules.value[0]
  if (!cur || cur.column !== prop) {
    sortRules.value = [{ column: prop, order: 'asc' }]
  } else if (cur.order === 'asc') {
    sortRules.value = [{ column: prop, order: 'desc' }]
  } else {
    sortRules.value = []
  }
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

const commitLplanHeaderColumnFilter = ({ prop, values }) => {
  if (!prop || isLplanPeriodTableHeaderColumn(prop)) return
  const next = { ...headerFilterState.value }
  if (values == null || !Array.isArray(values) || values.length === 0) {
    delete next[prop]
  } else {
    next[prop] = values.map((v) =>
      v === LPLAN_HEADER_FILTER_EMPTY ? LPLAN_HEADER_FILTER_EMPTY : normalizeFilterValue(v)
    )
  }
  headerFilterState.value = next
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

const applyHeaderColumnFilters = (rows) => {
  const entries = Object.entries(headerFilterState.value || {})
    .filter(([, values]) => Array.isArray(values) && values.length > 0)
  if (!entries.length) return rows
  return (rows || []).filter((row) =>
    entries.every(([prop, values]) => {
      if (isLplanPeriodTableHeaderColumn(prop)) return true
      const rowNorm = normalizeFilterValue(row?.[prop])
      return values.some((v) => {
        if (v === LPLAN_HEADER_FILTER_EMPTY) return rowNorm === ''
        return rowNorm === normalizeFilterValue(v)
      })
    })
  )
}

const handleTableSortChange = ({ prop, order }) => {
  if (isLplanPeriodTableHeaderColumn(prop)) return
  if (!prop || !order) {
    sortRules.value = []
  } else {
    sortRules.value = [{ column: prop, order: order === 'descending' ? 'desc' : 'asc' }]
  }
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

const addSortRule = () => {
  sortRules.value = [...sortRules.value, { column: '', order: 'asc' }]
  paginatedDataCache.value = {}
}

const removeSortRule = (index) => {
  sortRules.value = sortRules.value.filter((_, i) => i !== index)
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

const setSortColumn = (index, column) => {
  sortRules.value = sortRules.value.map((r, i) =>
    i === index ? { ...r, column } : { ...r }
  )
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

const setSortOrder = (index, order) => {
  sortRules.value = sortRules.value.map((r, i) =>
    i === index ? { ...r, order } : { ...r }
  )
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

// 单列比较：返回 <0 / 0 / >0，考虑 order（desc 时取反）
function compareOneRule(a, b, rule) {
  const key = rule.column
  const va = a[key]
  const vb = b[key]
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

// 多列排序：等价 SQL ORDER BY 第1排序, 第2排序, …（单遍比较，先比第1列，相等再比第2列）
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

// 表头定义
const allColumns = ref([])
const monthHeaders = ref([])
const weekHeaders = ref([])

function getEffectiveWeekHeaderKeys() {
  if (weekHeaders.value && weekHeaders.value.length) return weekHeaders.value
  return anchorKeysForYear(resolveLplanYear(queryYear.value))
}

// 两个tab的列定义
const partSummaryWeekColumns = ref([])   // 料号-汇总-周：BOM料号 + 总需求 + 周列（未过期在前、过期在末尾）
const weekColumnsInOrder = ref([])       // 周列按时间顺序（仅供变更数据弹窗用，不把过期放到后面）
const partSummaryMonthColumns = ref([])  // 料号-汇总-月：BOM料号 + 总需求 + 月份列 + Total
const basicDataColumns = ref([])         // 基础数据：归类项目 + 项目 + 项目号 + PM + MC + 工厂 + PIC

// PCBA投产计划-周 表头：PCBA基础列 + 48周（未过期在前、已过期置灰在末尾）
const pcbaPlanColumns = computed(() => {
  const weekCols = getEffectiveWeekHeaderKeys().map(header => ({
    prop: header,
    label: formatLplanWeekHeaderLabel(header),
    width: 100,
    align: 'center'
  }))
  const weekSorted = [
    ...weekCols.filter(col => !isColumnExpired(col.prop)),
    ...weekCols.filter(col => isColumnExpired(col.prop))
  ]
  return [
    ...importPCBAColumns,
    ...weekSorted,
    { prop: 'Total-25', label: 'Total-25', width: 100, align: 'center' },
    { prop: 'Total-26', label: 'Total-26', width: 100, align: 'center' }
  ]
})

// 前置两周周表中「未过期」的周列表头（用于累计差异 tab）
const pcbaActiveWeekHeaders = computed(() => {
  const headers = getEffectiveWeekHeaderKeys()
  if (!headers || !headers.length) return []
  return headers.filter(h => !isColumnExpired(h))
})

// PCBA投产计划-月 表头：PCBA基础列 + 12月（未过期在前、已过期置灰）+ 本月（置灰，已过期数量）+ Total-25/26
const pcbaPlanMonthColumns = computed(() => {
  const monthNames = ['1月', '2月', '3月', '4月', '5月', '6月', '7月', '8月', '9月', '10月', '11月', '12月']
  const monthCols = monthNames.map(month => ({
    prop: month,
    label: month,
    width: 110,
    align: 'center'
  }))
  const monthSorted = [
    ...monthCols.filter(col => !isMonthExpired(col.prop)),
    ...monthCols.filter(col => isMonthExpired(col.prop))
  ]
  // 本月：置灰列，表头为当前月份名（如 2月），含义为当月已过期的数量
  const currentMonthCol = {
    prop: '本月过期',
    label: getCurrentMonthLabel(),
    width: 110,
    align: 'center'
  }
  return [
    ...importPCBAColumns,
    ...monthSorted,
    currentMonthCol,
    { prop: 'Total-25', label: 'Total-25', width: 100, align: 'center' },
    { prop: 'Total-26', label: 'Total-26', width: 100, align: 'center' }
  ]
})

// PCBA 当前显示列（周 or 月，由 planViewType 决定）
const pcbaPlanDisplayColumns = computed(() => {
  return planViewType.value === 'week' ? pcbaPlanColumns.value : pcbaPlanMonthColumns.value
})

// PCBA 表头分组：前 9 列 | MFG(2 列) | RD(4 列) | 其余（周/月+Total）
const pcbaPlanFirstCols = computed(() => (pcbaPlanDisplayColumns.value || []).slice(0, 9))
const pcbaPlanMFGCols = computed(() => (pcbaPlanDisplayColumns.value || []).slice(9, 11))
const pcbaPlanRDCols = computed(() => (pcbaPlanDisplayColumns.value || []).slice(11, 15))
const pcbaPlanRestCols = computed(() => (pcbaPlanDisplayColumns.value || []).slice(15))
// PCBA投产计划-周/月（原味）显示列，表头与前置两周版一致
const pcbaPlanRawDisplayColumns = computed(() => {
  return planViewType.value === 'week' ? pcbaPlanColumns.value : pcbaPlanMonthColumns.value
})
const pcbaPlanRawFirstCols = computed(() => (pcbaPlanRawDisplayColumns.value || []).slice(0, 9))
const pcbaPlanRawMFGCols = computed(() => (pcbaPlanRawDisplayColumns.value || []).slice(9, 11))
const pcbaPlanRawRDCols = computed(() => (pcbaPlanRawDisplayColumns.value || []).slice(11, 15))
const pcbaPlanRawRestCols = computed(() => (pcbaPlanRawDisplayColumns.value || []).slice(15))

// 表格数据
const tableData = ref([])

// 基础数据tab相关
const selectedRows = ref([])  // 选中的行，用于删除
const yearDataMap = ref({})  // 按年份存储数据 {year: [data]}

// 记录上次查询时间，用于并发检测
const lastQueryTime = ref(null)  // 记录上次查询数据的时间

// 分页相关
const basicDataPageNum = ref(1)
const basicDataPageSize = ref(10)
const basicDataTotal = ref(0)

const partSummaryWeekPageNum = ref(1)
const partSummaryWeekPageSize = ref(10)
const partSummaryWeekTotal = ref(0)

const partSummaryMonthPageNum = ref(1)
const partSummaryMonthPageSize = ref(10)
const partSummaryMonthTotal = ref(0)

const pcbaDataPageNum = ref(1)
const pcbaDataPageSize = ref(50)
const pcbaDataTotal = ref(0)
// PCBA投产计划-周/月（原味）分页
const pcbaDataRawPageNum = ref(1)
const pcbaDataRawPageSize = ref(50)
const pcbaDataRawTotal = ref(0)

const bomDataPageNum = ref(1)
const bomDataPageSize = ref(50)
const bomDataTotal = ref(0)

// BOM报表：唯一主键列（与 base 上 BOM 清单一致，不含 MC，MC 单独放在总需求之后）
const bomReportColumns = [
  { prop: '项目清单名称', label: '项目清单名称', width: 150 },
  { prop: '项目代码', label: '项目代码', width: 120 },
  { prop: 'BOM料号', label: 'BOM料号', width: 150 }
]

// BOM报表：按照当前年份生成 12 个月的列（Jan-26, Feb-26, ...）
const monthShortNames = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
const bomReportMonthColumns = computed(() => {
  const yearStr = (queryYear.value || String(new Date().getFullYear())).toString()
  const yy = yearStr.slice(-2)
  return monthShortNames.map(name => {
    const label = `${name}-${yy}`
    return {
      prop: label,
      label,
      width: 90,
      align: 'right',
      isMonth: true
    }
  })
})

// BOM报表-周：周列表头，周名和顺序与「光学投产计划-周」保持一致
const bomReportWeekColumns = computed(() => {
  const headers = getEffectiveWeekHeaderKeys()
  return headers.map(header => ({
    prop: header,
    label: formatLplanWeekHeaderLabel(header),
    width: 90,
    align: 'right',
    isWeek: true
  }))
})

// BOM报表：月份列显示为取整整数
const formatBomMonthValue = (val) => {
  if (val === null || val === undefined || val === '') return ''
  const num = Number(val)
  if (Number.isNaN(num)) return val
  const rounded = Math.round(num)
  if (rounded === 0) return ''
  return rounded
}

// BOM报表：前6个月总需求
const getBomSixMonthTotal = (row) => {
  if (!row) return ''
  let sum = 0
  if (planViewType.value === 'week') {
    // 周模式：前半年 = 前 24 个周周期
    const headers = getEffectiveWeekHeaderKeys()
    const limit = Math.min(24, headers.length)
    for (let i = 0; i < limit; i++) {
      const key = headers[i]
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    }
  } else {
    // 月模式：前 6 个月
    const yearStr = (queryYear.value || String(new Date().getFullYear())).toString()
    const yy = yearStr.slice(-2)
    for (let i = 0; i < 6; i++) {
      const key = `${monthShortNames[i]}-${yy}`
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    }
  }
  return sum
}

// BOM报表：12个月总需求
const getBomTwelveMonthTotal = (row) => {
  if (!row) return ''
  let sum = 0
  if (planViewType.value === 'week') {
    // 周模式：一整年 = 当前滚动窗口内的所有周
    const headers = getEffectiveWeekHeaderKeys()
    headers.forEach(key => {
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    })
  } else {
    // 月模式：12 个月
    const yearStr = (queryYear.value || String(new Date().getFullYear())).toString()
    const yy = yearStr.slice(-2)
    for (let i = 0; i < 12; i++) {
      const key = `${monthShortNames[i]}-${yy}`
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    }
  }
  return sum
}

// BOM报表：总列 = 主键列 + 每月列 / 周列（随 [月/周] 按钮切换）
const bomReportAllColumns = computed(() => {
  return planViewType.value === 'week'
    ? [...bomReportColumns, ...(bomReportWeekColumns.value || [])]
    : [...bomReportColumns, ...bomReportMonthColumns.value]
})
const bomReportPageNum = ref(1)
const bomReportPageSize = ref(50)
const bomReportTotal = ref(0)

// 删除项目对话框相关
const deleteProjectDialogVisible = ref(false)
const deleteProjectSelectedRows = ref([])  // 删除项目弹窗中选中的行
const allProjectsData = computed(() => {
  // 获取所有已导入的项目（去重，按项目+项目号）
  const projectMap = new Map()
  tableData.value.forEach(row => {
    if (row.isImported) {
      const key = `${row['项目'] || ''}_${row['项目号'] || ''}`
      if (!projectMap.has(key)) {
        projectMap.set(key, {
          '归类项目': row['归类项目'] || '',
          '项目': row['项目'] || '',
          '项目号': row['项目号'] || '',
          'PM': row['PM'] || '',
          'MC': row['MC'] || '',
          '工厂': row['工厂'] || '',
          'PIC': row['PIC'] || ''
        })
      }
    }
  })
  return Array.from(projectMap.values())
})

// 变更数据相关
const addDataDialogVisible = ref(false)
const isSubmitting = ref(false)
const editableTableData = ref([])
const editableColumns = ref([])
const editingCell = ref({ rowIndex: -1, colIndex: -1 })
const selectedCell = ref({ rowIndex: 0, colIndex: 0 })
const currentCell = ref('')
const cellInput = ref(null)
const excelTableWrapper = ref(null)

// 撤销/重做相关
const undoStack = ref([])  // 撤销栈
const redoStack = ref([])  // 重做栈
const maxHistorySize = 15  // 最大历史记录数

// 导入项目相关
const importTypeDialogVisible = ref(false)
const importProjectDialogVisible = ref(false)
const isImporting = ref(false)
const currentImportType = ref('')
const importTableData = ref([])
const importUndoStack = ref([])  // 导入光学项目撤销栈
const importRedoStack = ref([])  // 导入光学项目重做栈
const importColumns = [
  { prop: '归类项目', label: '归类项目', width: 150 },
  { prop: '项目', label: '项目', width: 150 },
  { prop: '项目号', label: '项目号', width: 150 },
  { prop: 'PM', label: 'PM', width: 120 },
  { prop: 'MC', label: 'MC', width: 120 },
  { prop: '工厂', label: '工厂', width: 120 },
  { prop: 'PIC', label: 'PIC', width: 120 }
]
const importEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const importSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const importCurrentCell = ref('')
const importCellInput = ref(null)
const importTableWrapper = ref(null)

// 导入PCBA项目相关
const importPCBADialogVisible = ref(false)
const isImportingPCBA = ref(false)
const importPCBATableData = ref([])
const importPCBAUndoStack = ref([])  // 导入PCBA项目撤销栈
const importPCBARedoStack = ref([])  // 导入PCBA项目重做栈
const importPCBAColumns = [
  { prop: '项目', label: '项目', width: 150 },
  { prop: '项目号', label: '项目号', width: 150 },
  { prop: 'PM', label: 'PM', width: 120 },
  { prop: 'MC', label: 'MC', width: 120 },
  { prop: 'SMT类型', label: 'SMT类型', width: 120 },
  { prop: 'PCBA/EVB料号', label: 'PCBA/EVB料号', width: 150 },
  { prop: '版本', label: '版本', width: 100 },
  { prop: 'PCBA用量', label: 'PCBA用量', width: 120 },
  { prop: 'PCB料号', label: 'PCB料号', width: 150 },
  { prop: 'PCBA库存', label: 'PCBA库存', width: 120 },
  { prop: 'PCBA_OPO', label: 'PCBA OPO', width: 120 },
  { prop: 'PCBA库存2', label: 'PCBA库存', width: 120 },
  { prop: 'PCBA_OPO2', label: 'PCBA OPO', width: 120 },
  { prop: 'PCB库存', label: 'PCB库存', width: 120 },
  { prop: 'PCB_OPO', label: 'PCB OPO', width: 120 }
]
// 累计差异 tab 表头（与 PCBA 前置两周-周 同数据集，仅展示列不同；值后续补充）
const cumulativeDiffColumns = [
  { prop: '项目', label: '项目', width: 150 },
  { prop: '项目号', label: '项目号', width: 150 },
  { prop: 'PM', label: 'PM', width: 120 },
  { prop: 'MC', label: 'MC', width: 120 },
  { prop: 'SMT类型', label: 'SMT类型', width: 120 },
  { prop: 'PCBA/EVB料号', label: 'PCBA/EVB料号', width: 150 },
  { prop: 'PCBA用量', label: 'PCBA用量', width: 120 },
  { prop: 'PCBA出现次数最大值', label: 'PCBA出现次数最大值', width: 140 },
  { prop: '库存-调整后', label: '库存-调整后', width: 120 }
]
const importPCBAEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const importPCBASelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const importPCBACurrentCell = ref('')
const importPCBACellInput = ref(null)
const importPCBATableWrapper = ref(null)

// 导入BOM清单相关
const importBOMDialogVisible = ref(false)
const isImportingBOM = ref(false)
const importBOMTableData = ref([])
const importBOMUndoStack = ref([])  // 导入BOM清单撤销栈
const importBOMRedoStack = ref([])  // 导入BOM清单重做栈
const importBOMColumns = [
  { prop: '工厂', label: '工厂', width: 100 },
  { prop: '大制程', label: '大制程', width: 120 },
  { prop: '项目清单名称', label: '项目清单名称', width: 150 },
  { prop: '项目组', label: '项目组', width: 120 },
  { prop: '物料类型', label: '物料类型', width: 120 },
  { prop: '使用机种', label: '使用机种', width: 120 },
  { prop: '项目代码', label: '项目代码', width: 120 },
  { prop: '制程端/PCBA料号', label: '制程端/PCBA料号', width: 150 },
  { prop: 'PCBA/EVB版本', label: 'PCBA/EVB版本', width: 120 },
  { prop: 'Top_PN', label: 'Top PN', width: 120 },
  { prop: 'Parent_PN', label: 'Parent PN', width: 120 },
  { prop: 'BOM料号', label: 'BOM料号', width: 150 },
  { prop: '版本version', label: ['版本', 'version'], width: 120 },
  { prop: 'Owner', label: 'Owner', width: 100 },
  { prop: 'Part_Type', label: 'Part Type', width: 120 },
  { prop: '描述Description', label: ['描述', 'Description'], width: 200 },
  { prop: 'Qty_BOM', label: 'Qty-BOM', width: 100 },
  { prop: '报废率', label: '报废率', width: 100 },
  { prop: 'Supplier', label: 'Supplier', width: 150 },
  { prop: 'Remark', label: 'Remark', width: 150 },
  { prop: '替代组AlternateGroup', label: ['替代组', 'AlternateGroup'], width: 150 },
  { prop: '优先级Priority', label: ['优先级', 'Priority'], width: 120 },
  { prop: '需求用量', label: '需求用量', width: 100 },
  { prop: '材料阶段MaterialPhase', label: ['材料阶段', 'Material Phase'], width: 150 },
  { prop: '大替代组', label: '大替代组', width: 120 }
]
const importBOMEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const importBOMSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const importBOMCurrentCell = ref('')
const importBOMCellInput = ref(null)
const importBOMTableWrapper = ref(null)

const queryYear = ref('')
watch(() => props.externalActiveTab, (tab) => {
  if (!tab) return
  if (activeTab.value !== tab) activeTab.value = tab
}, { immediate: true })

watch(() => props.externalYear, (year) => {
  if (year == null || year === '') return
  const y = String(year)
  if (queryYear.value !== y) queryYear.value = y
}, { immediate: true })
const previousYear = ref('') // 保存上一次的年份值

const weekToMonthMap = computed(() => buildWeekToMonthMap(resolveLplanYear(queryYear.value)))

const firstAnchorWeekKey = computed(() => {
  const k = anchorKeysForYear(resolveLplanYear(queryYear.value))
  return k[0] || ''
})

// 根据当前日期，计算处于哪一个周周期（0~47），用于滚动一年的周窗口（按所选计划年的 48 个锚点）
const getCurrentWeekIndex = () => {
  try {
    const planY = resolveLplanYear(queryYear.value)
    const keys = anchorKeysForYear(planY)
    const today = new Date()
    const t0 = new Date(today.getFullYear(), today.getMonth(), today.getDate())
    t0.setHours(0, 0, 0, 0)
    for (let i = 0; i < keys.length; i++) {
      const parsed = parseAnchorKey(keys[i])
      if (!parsed) continue
      const start = new Date(parsed.year, parsed.month - 1, parsed.day)
      const end = lplanAnchorSlotEndDate(parsed)
      start.setHours(0, 0, 0, 0)
      end.setHours(0, 0, 0, 0)
      if (t0 >= start && t0 <= end) return i
    }
  } catch (e) {
    // ignore and fallback
  }
  return 0
}

// 获取「从当前周锚点槽起」轮转 48 个周期键（与料号汇总周表滚动逻辑一致）
const getRollingWeekHeadersForOneYear = () => {
  const startIdx = getCurrentWeekIndex()
  const keys = anchorKeysForYear(resolveLplanYear(queryYear.value))
  const headers = []
  const total = keys.length
  for (let i = 0; i < total; i++) {
    headers.push(keys[(startIdx + i) % total])
  }
  return headers
}


// 获取当前tab可用的列（用于筛选选择器）
const availableColumns = computed(() => {
  let columns = []
  switch (activeTab.value) {
    case 'basicData':
      columns = partSummaryWeekColumns.value
      break
    case 'pcbaData':
      columns = importPCBAColumns
      break
    case 'bomData':
      columns = importBOMColumns
      break
    case 'opticalPlan':
      columns = planViewType.value === 'week' ? partSummaryWeekColumns.value : partSummaryMonthColumns.value
      break
    case 'pcbaPlan':
      columns = pcbaPlanDisplayColumns.value
      break
    case 'pcbaPlanRaw':
      columns = pcbaPlanRawDisplayColumns.value
      break
    case 'pcbaCumulativeDiff':
      columns = cumulativeDiffColumns
      break
    case 'bomReport':
      columns = bomReportColumns
      break
    default:
      columns = []
  }
  return columns.filter(col => col && col.prop)
})

// 基础数据表格列
const basicDataColumnsWithoutSort = computed(() => {
  if (!partSummaryWeekColumns.value || partSummaryWeekColumns.value.length === 0) {
    return []
  }
  return partSummaryWeekColumns.value
})

// 计算属性
const visibleColumns = computed(() => {
  switch (activeTab.value) {
    case 'opticalPlan':
      return planViewType.value === 'week' ? partSummaryWeekColumns.value : partSummaryMonthColumns.value
    case 'pcbaPlan':
      return pcbaPlanDisplayColumns.value
    case 'pcbaPlanRaw':
      return pcbaPlanRawDisplayColumns.value
    case 'pcbaCumulativeDiff':
      return cumulativeDiffColumns
    default:
      return partSummaryWeekColumns.value
  }
})

// 缓存过滤后的数据，避免重复计算
const filteredDataCache = ref(null)
const filteredDataCacheYear = ref(null)
// 缓存每个tab的分页数据
const paginatedDataCache = ref({})

// PCBA项目基础数据显示（前端分页，应用排序）- 提前定义，避免被 watch 等在使用前访问
const pcbaDataDisplay = computed(() => {
  // 过滤出isPCBA为true的数据
  let filtered = tableData.value.filter(row => row.isPCBA === true)
  
  // 应用筛选条件（多个条件是AND关系，所有条件都满足才显示）
  const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
  if (activeFilters.length > 0) {
    filtered = filtered.filter(row => {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue === null || columnValue === undefined || columnValue === '') {
          return false
        }
        const valueStr = String(columnValue).toLowerCase()
        const keyword = filter.keyword.trim().toLowerCase()
        return valueStr.includes(keyword)
      })
    })
  }
  
  // 应用排序
  const rules = activeSortRules.value
  filtered = applyHeaderColumnFilters(filtered)
  const sorted = applySortToArray(filtered, rules)
  
  // 更新总数
  pcbaDataTotal.value = sorted.length
  
  // 生成缓存key
  const cacheKey = `pcbaData-${pcbaDataPageNum.value}-${pcbaDataPageSize.value}-${sorted.length}`
  
  // 如果缓存存在且key匹配，直接返回缓存
  if (paginatedDataCache.value[cacheKey]) {
    return paginatedDataCache.value[cacheKey]
  }
  
  // 分页
  const start = (pcbaDataPageNum.value - 1) * pcbaDataPageSize.value
  const end = start + pcbaDataPageSize.value
  const paginated = sorted.slice(start, end)
  
  // 更新缓存
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) {
    delete paginatedDataCache.value[keys[0]]
  }
  paginatedDataCache.value[cacheKey] = paginated
  
  return paginated
})

// PCBA投产计划-周/月（原味）显示数据：同数据源、同筛选排序，独立分页，日期列用光学原味数据
const pcbaDataRawDisplay = computed(() => {
  let filtered = tableData.value.filter(row => row.isPCBA === true)
  const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
  if (activeFilters.length > 0) {
    filtered = filtered.filter(row => {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue === null || columnValue === undefined || columnValue === '') return false
        const valueStr = String(columnValue).toLowerCase()
        const keyword = filter.keyword.trim().toLowerCase()
        return valueStr.includes(keyword)
      })
    })
  }
  const rules = activeSortRules.value
  filtered = applyHeaderColumnFilters(filtered)
  const sorted = applySortToArray(filtered, rules)
  pcbaDataRawTotal.value = sorted.length
  const cacheKey = `pcbaDataRaw-${pcbaDataRawPageNum.value}-${pcbaDataRawPageSize.value}-${sorted.length}`
  if (paginatedDataCache.value[cacheKey]) return paginatedDataCache.value[cacheKey]
  const start = (pcbaDataRawPageNum.value - 1) * pcbaDataRawPageSize.value
  const end = start + pcbaDataRawPageSize.value
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) delete paginatedDataCache.value[keys[0]]
  paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// 获取过滤后的数据（带缓存）
const getFilteredData = () => {
  const year = queryYear.value
  // 如果年份没变且缓存存在，直接返回缓存
  if (filteredDataCache.value && filteredDataCacheYear.value === year) {
    return filteredDataCache.value
  }
  
  // 重新过滤数据
  const filtered = tableData.value.filter(row => {
    if (row.isImported !== true) return false
    // 如果年份为空，显示所有数据；否则只显示匹配年份的数据
    if (!year) return true
    if ((row.year || '').toString() !== year.toString()) return false
    
    // 应用筛选条件（多个条件是AND关系，所有条件都满足才显示）
    const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
    if (activeFilters.length > 0) {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue === null || columnValue === undefined || columnValue === '') {
          return false
        }
        const valueStr = String(columnValue).toLowerCase()
        const keyword = filter.keyword.trim().toLowerCase()
        return valueStr.includes(keyword)
      })
    }
    
    return true
  })
  
  const headerFiltered = applyHeaderColumnFilters(filtered)

  // 更新缓存
  filteredDataCache.value = headerFiltered
  filteredDataCacheYear.value = year
  
  return headerFiltered
}

// 项目+项目号 统一成 key（trim、转字符串，保证光学与 PCBA 一致）
const projectKey = (row) => `${String(row['项目'] ?? '').trim()}_${String(row['项目号'] ?? '').trim()}`

// 光学投产计划按 项目+项目号 汇总的 48 周数据（按周索引 0~47 存数组，避免周列字符串不一致导致匹配失败）
const opticalWeekByProject = computed(() => {
  const filtered = getFilteredData()
  const map = new Map()
  // 与后端 convertToFrontendFormat 一致的 48 周锚点键顺序
  const headers = getEffectiveWeekHeaderKeys()
  filtered.forEach(row => {
    const key = projectKey(row)
    if (!key || key === '_') return
    if (!map.has(key)) {
      map.set(key, new Array(48).fill(0))
    }
    const arr = map.get(key)
    headers.forEach((header, idx) => {
      const raw = row[header]
      // 周列可能是 "1,250" 等带千分位逗号的字符串，需去掉逗号再解析
      const num = Number(String(raw ?? '').replace(/,/g, ''))
      arr[idx] = (Number(arr[idx]) || 0) + (isNaN(num) ? 0 : num)
    })
  })
  return map
})

// 按指定年份获取过滤后的光学数据（用于下一年周数据）
const getFilteredDataForYear = (year) => {
  if (!year) return []
  return tableData.value.filter(row => {
    if (row.isImported !== true) return false
    if ((row.year || '').toString() !== String(year)) return false
    const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
    if (activeFilters.length > 0) {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue === null || columnValue === undefined || columnValue === '') return false
        const valueStr = String(columnValue).toLowerCase()
        const keyword = filter.keyword.trim().toLowerCase()
        return valueStr.includes(keyword)
      })
    }
    return true
  })
}

// 下一年光学投产计划按 项目+项目号 汇总的 48 周数据（供 PCBA 最后两列用）
const opticalWeekByProjectNextYear = computed(() => {
  const nextYear = String(Number(queryYear.value) + 1)
  const filtered = getFilteredDataForYear(nextYear)
  const map = new Map()
  const headers = anchorKeysForYear(resolveLplanYear(queryYear.value) + 1)
  filtered.forEach(row => {
    const key = projectKey(row)
    if (!key || key === '_') return
    if (!map.has(key)) {
      map.set(key, new Array(48).fill(0))
    }
    const arr = map.get(key)
    headers.forEach((header, idx) => {
      const raw = row[header]
      const num = Number(String(raw ?? '').replace(/,/g, ''))
      arr[idx] = (Number(arr[idx]) || 0) + (isNaN(num) ? 0 : num)
    })
  })
  return map
})

// 取 PCBA 行对应的光学投产计划周数据：用周索引 0~47 取数，不依赖 col.prop 字符串匹配
const getOpticalWeekValue = (row, weekProp) => {
  const key = projectKey(row)
  if (!key || key === '_') return ''
  const weekArr = opticalWeekByProject.value.get(key)
  if (!weekArr || weekProp == null) return ''
  const idx = getEffectiveWeekHeaderKeys().indexOf(weekProp)
  if (idx < 0 || idx >= 48) return ''
  const v = weekArr[idx]
  if (v === undefined || v === null) return ''
  return String(v).trim() === '' ? '' : v
}

// PCBA 前置两周：PCBA 的某周列显示光学投产计划「两周后」那周的数据；最后两列（46、47）用下一年第1、2周
const getOpticalWeekValuePre2Weeks = (row, weekProp) => {
  const headers = getEffectiveWeekHeaderKeys()
  const idx = headers.indexOf(weekProp)
  if (idx === -1) return ''
  if (idx + 2 < headers.length) {
    const opticalProp = headers[idx + 2]
    return getOpticalWeekValue(row, opticalProp)
  }
  // 第 46、47 列：用下一年第 1、2 周（周索引 0、1）
  const nextYearWeekIndex = idx + 2 - 48 // 0 或 1
  const key = projectKey(row)
  if (!key || key === '_') return ''
  const weekArr = opticalWeekByProjectNextYear.value.get(key)
  if (!weekArr || nextYearWeekIndex < 0 || nextYearWeekIndex > 1) return ''
  const v = weekArr[nextYearWeekIndex]
  if (v === undefined || v === null) return ''
  return String(v).trim() === '' ? '' : v
}

// PCBA 前置两周：Total-25 = 前半年（6/8`6/14 及之前）周数据 sum，不含已过期列
const getPcbaTotal25 = (row) => {
  const headers = getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 0; idx <= 21; idx++) {
    const weekProp = headers[idx]
    if (isColumnExpired(weekProp)) continue
    const v = getOpticalWeekValuePre2Weeks(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}

// PCBA 前置两周：Total-26 = 后半年（6/15`6/21 及之后）周数据 sum，不含已过期列
const getPcbaTotal26 = (row) => {
  const headers = getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 22; idx < headers.length; idx++) {
    const weekProp = headers[idx]
    if (isColumnExpired(weekProp)) continue
    const v = getOpticalWeekValuePre2Weeks(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}

// 光学投产计划按 项目+项目号 的 Total-26（48 周之和），供 PCBA 校验列用
const getOpticalTotal26ForPcbaRow = (row) => {
  const key = projectKey(row)
  if (!key || key === '_') return 0
  const weekArr = opticalWeekByProject.value.get(key)
  if (!weekArr || !Array.isArray(weekArr)) return 0
  let sum = 0
  weekArr.forEach(v => {
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  })
  return sum
}

// PCBA 前置两周周报表 - 校验-25：该表 Total-25 减去光学投产报表的 Total-26
const getPcbaVerify25 = (row) => {
  const pcba25 = Number(String(getPcbaTotal25(row) ?? '').replace(/,/g, '')) || 0
  const optical26 = getOpticalTotal26ForPcbaRow(row)
  const diff = pcba25 - optical26
  return diff === 0 ? '' : diff
}

// PCBA 前置两周周报表 - 校验-26：该表 Total-26 减去光学投产报表的 Total-26（光学无 Total-27，按同口径对比）
const getPcbaVerify26 = (row) => {
  const pcba26 = Number(String(getPcbaTotal26(row) ?? '').replace(/,/g, '')) || 0
  const optical26 = getOpticalTotal26ForPcbaRow(row)
  const diff = pcba26 - optical26
  return diff === 0 ? '' : diff
}

// PCBA 前置两周周报表 - 最后差异：校验-25 + 校验-26
const getPcbaVerifyTotal = (row) => {
  const v25 = getPcbaVerify25(row)
  const v26 = getPcbaVerify26(row)
  const n25 = Number(String(v25 ?? '').replace(/,/g, '')) || 0
  const n26 = Number(String(v26 ?? '').replace(/,/g, '')) || 0
  const sum = n25 + n26
  return sum === 0 ? '' : sum
}

// 累计差异 tab：某一周的累计差异 = 库存-调整后 − 从该周开始向后的前置两周周用量逐周扣减
// 实际实现为：库存-调整后 − 该周及之后所有「未过期周」的前置两周周用量前缀和
const getPcbaCumulativeDiff = (row, weekProp) => {
  const baseRaw = row['库存-调整后']
  if (baseRaw === null || baseRaw === undefined || baseRaw === '') return ''
  const base = parseFloat(String(baseRaw).replace(/[,，]/g, ''))
  if (isNaN(base)) return ''
  const headers = pcbaActiveWeekHeaders.value || []
  if (!headers.length) return ''
  const idx = headers.indexOf(weekProp)
  if (idx === -1) return ''
  let sum = 0
  for (let i = 0; i <= idx; i++) {
    const wp = headers[i]
    const v = getOpticalWeekValuePre2Weeks(row, wp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) sum += num
    }
  }
  const diff = base - sum
  if (!isFinite(diff) || diff === 0) return ''
  return diff
}

// PCBA 月表：根据 PCBA 投产计划的周数据汇总（与周表同源：getOpticalWeekValuePre2Weeks），每四周归属一月
const pcbaMonthToWeekProps = computed(() => buildWeekToMonthMap(resolveLplanYear(queryYear.value)))

// 未过期月份：只统计未过期周；已过期月份（置灰）：统计该月全部 4 周，显示有数据
const aggregatePcbaWeekToMonth = (row, monthProp) => {
  const weekProps = pcbaMonthToWeekProps.value[monthProp]
  if (!weekProps || weekProps.length === 0) return ''
  const monthIsExpired = isMonthExpired(monthProp)
  let total = 0
  weekProps.forEach(weekProp => {
    if (!monthIsExpired && isColumnExpired(weekProp)) return // 未过期月份：过期周不统计
    const v = getOpticalWeekValuePre2Weeks(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}

// 当前月份名（如 2月），用于「本月」列表头
const getCurrentMonthLabel = () => `${new Date().getMonth() + 1}月`

// 本月列：只统计当月已过期周的数量（置灰列）
const aggregatePcbaExpiredWeeksCurrentMonth = (row) => {
  const currentMonth = getCurrentMonthLabel()
  const weekProps = pcbaMonthToWeekProps.value[currentMonth]
  if (!weekProps || weekProps.length === 0) return ''
  let total = 0
  weekProps.forEach(weekProp => {
    if (!isColumnExpired(weekProp)) return // 只统计已过期的
    const v = getOpticalWeekValuePre2Weeks(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}

// PCBA投产计划-周/月（原味）：直接搬运光学数据，无前置两周
const getPcbaTotal25Raw = (row) => {
  const headers = getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 0; idx <= 21; idx++) {
    const weekProp = headers[idx]
    if (isColumnExpired(weekProp)) continue
    const v = getOpticalWeekValue(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}
const getPcbaTotal26Raw = (row) => {
  const headers = getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 22; idx < headers.length; idx++) {
    const weekProp = headers[idx]
    if (isColumnExpired(weekProp)) continue
    const v = getOpticalWeekValue(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}
const aggregatePcbaWeekToMonthRaw = (row, monthProp) => {
  const weekProps = pcbaMonthToWeekProps.value[monthProp]
  if (!weekProps || weekProps.length === 0) return ''
  const monthIsExpired = isMonthExpired(monthProp)
  let total = 0
  weekProps.forEach(weekProp => {
    if (!monthIsExpired && isColumnExpired(weekProp)) return
    const v = getOpticalWeekValue(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}
const aggregatePcbaExpiredWeeksCurrentMonthRaw = (row) => {
  const currentMonth = getCurrentMonthLabel()
  const weekProps = pcbaMonthToWeekProps.value[currentMonth]
  if (!weekProps || weekProps.length === 0) return ''
  let total = 0
  weekProps.forEach(weekProp => {
    if (!isColumnExpired(weekProp)) return
    const v = getOpticalWeekValue(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}

// 光学投产计划-周：独立数据源，不依赖 activeTab，切换 tab 时隐藏的周表不会因 displayData 变化而重渲染
const partSummaryWeekDisplayData = computed(() => {
  const filtered = getFilteredData()
  const rules = activeSortRules.value
  const sorted = applySortToArray(applyHeaderColumnFilters(filtered), rules)
  partSummaryWeekTotal.value = sorted.length
  const pageNum = partSummaryWeekPageNum.value
  const pageSize = partSummaryWeekPageSize.value
  const cacheKey = `partSummaryWeek-${pageNum}-${pageSize}-${sorted.length}`
  if (paginatedDataCache.value[cacheKey]) return paginatedDataCache.value[cacheKey]
  const start = (pageNum - 1) * pageSize
  const end = start + pageSize
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) delete paginatedDataCache.value[keys[0]]
  paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// 光学投产计划-月：独立数据源，不依赖 activeTab，切换 tab 时隐藏的月表不会因 displayData 变化而重渲染
const partSummaryMonthDisplayData = computed(() => {
  const filtered = getFilteredData()
  const rules = activeSortRules.value
  const sorted = applySortToArray(applyHeaderColumnFilters(filtered), rules)
  partSummaryMonthTotal.value = sorted.length
  const pageNum = partSummaryMonthPageNum.value
  const pageSize = partSummaryMonthPageSize.value
  const cacheKey = `partSummaryMonth-${pageNum}-${pageSize}-${sorted.length}`
  if (paginatedDataCache.value[cacheKey]) return paginatedDataCache.value[cacheKey]
  const start = (pageNum - 1) * pageSize
  const end = start + pageSize
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) delete paginatedDataCache.value[keys[0]]
  paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// 基础数据tab显示数据（根据年份过滤，不置灰，显示所有填充的数据，前端分页，优化版，带缓存）
const basicDataDisplay = computed(() => {
  if (!queryYear.value) return []
  const year = queryYear.value.toString()
  // 使用缓存的数据，避免重复过滤
  const filtered = getFilteredData()
  // 更新总数
  basicDataTotal.value = filtered.length
  
  // 生成缓存key
  const cacheKey = `basicData-${basicDataPageNum.value}-${basicDataPageSize.value}-${filtered.length}`
  
  // 如果缓存存在且key匹配，直接返回缓存
  if (paginatedDataCache.value[cacheKey]) {
    return paginatedDataCache.value[cacheKey]
  }
  
  // 分页
  const start = (basicDataPageNum.value - 1) * basicDataPageSize.value
  const end = start + basicDataPageSize.value
  const paginated = filtered.slice(start, end)
  
  // 更新缓存
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) {
    delete paginatedDataCache.value[keys[0]]
  }
  paginatedDataCache.value[cacheKey] = paginated
  
  return paginated
})

// 所有 BOM 行（只在 tableData 变化时重新计算，供多个 BOM 相关视图复用，避免重复 filter）
const bomAllData = computed(() => {
  return tableData.value.filter(row => row.isBOM === true)
})

// BOM报表显示（与 base 上 BOM 清单同数据源，后端分页，只对当前页做前端筛选）
const bomReportDisplay = computed(() => {
  let filtered = applyToolbarFilterConditions(bomAllData.value.slice())
  filtered = applyHeaderColumnFilters(filtered)
  // 不再在这里前端分页，直接返回当前页数据（后端已按 bomReportPageNum / bomReportPageSize 分页）
  return filtered
})

// BOM清单基础数据显示（前端分页）
const bomDataDisplay = computed(() => {
  // 过滤出isBOM为true的数据（使用共享的 bomAllData，避免重复对 tableData 做全量 filter）
  let filtered = bomAllData.value.slice()
  
  // 应用筛选条件（多个条件是AND关系，所有条件都满足才显示）
  const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
  if (activeFilters.length > 0) {
    filtered = filtered.filter(row => {
      return activeFilters.every(filter => {
        const columnValue = row[filter.column]
        if (columnValue === null || columnValue === undefined || columnValue === '') {
          return false
        }
        const valueStr = String(columnValue).toLowerCase()
        const keyword = filter.keyword.trim().toLowerCase()
        return valueStr.includes(keyword)
      })
    })
  }
  
  // 更新总数
  bomDataTotal.value = filtered.length
  
  // 生成缓存key
  const cacheKey = `bomData-${bomDataPageNum.value}-${bomDataPageSize.value}-${filtered.length}`
  
  // 如果缓存存在且key匹配，直接返回缓存
  if (paginatedDataCache.value[cacheKey]) {
    return paginatedDataCache.value[cacheKey]
  }
  
  // 分页
  const start = (bomDataPageNum.value - 1) * bomDataPageSize.value
  const end = start + bomDataPageSize.value
  const paginated = filtered.slice(start, end)
  
  // 计算需求用量：IF(优先级=\"\",Qty_BOM,IF(优先级=1,Qty_BOM,IF(优先级<>1,0)))
  // 如果后端已经填充了「需求用量」，则直接使用后端结果；仅在缺失时在前端兜底计算
  paginated.forEach(row => {
    const existing = row['需求用量']
    if (existing !== undefined && existing !== null && existing !== '') {
      return
    }

    const priority = row['优先级Priority']
    const qtyBom = row['Qty_BOM']
    
    let result
    if (priority === '' || priority === null || priority === undefined) {
      result = qtyBom
    } else if (String(priority).trim() === '1') {
      result = qtyBom
    } else {
      result = 0
    }
    
    // 如果结果是数字，保留两位小数（四舍五入）
    if (result !== '' && result !== null && result !== undefined) {
      const num = parseFloat(result)
      if (!isNaN(num)) {
        row['需求用量'] = formatTwoDecimals(num)
        return
      }
    }
    row['需求用量'] = result || ''
  })
  
  // 更新缓存
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) {
    delete paginatedDataCache.value[keys[0]]
  }
  paginatedDataCache.value[cacheKey] = paginated
  
  return paginated
})

// 处理基础数据tab的选择变化
const handleBasicDataSelectionChange = (selection) => {
  selectedRows.value = selection
}

// 编辑基础数据

// 分页处理函数
// 基础数据分页处理
const handleBasicDataPageChange = (page) => {
  basicDataPageNum.value = page
}

const handleBasicDataPageSizeChange = (size) => {
  basicDataPageSize.value = size
  basicDataPageNum.value = 1
}

// 料号-汇总-周分页处理
const handlePartSummaryWeekPageChange = (page) => {
  partSummaryWeekPageNum.value = page
}

const handlePartSummaryWeekPageSizeChange = (size) => {
  partSummaryWeekPageSize.value = size
  partSummaryWeekPageNum.value = 1
}

// 料号-汇总-月分页处理
const handlePartSummaryMonthPageChange = (page) => {
  partSummaryMonthPageNum.value = page
}

const handlePartSummaryMonthPageSizeChange = (size) => {
  partSummaryMonthPageSize.value = size
  partSummaryMonthPageNum.value = 1
}

// PCBA项目基础数据分页处理
const handlePcbaDataPageChange = (page) => {
  pcbaDataPageNum.value = page
}

const handlePcbaDataPageSizeChange = (size) => {
  pcbaDataPageSize.value = size
  pcbaDataPageNum.value = 1
}

// PCBA投产计划-周/月（原味）分页
const handlePcbaDataRawPageChange = (page) => {
  pcbaDataRawPageNum.value = page
}
const handlePcbaDataRawPageSizeChange = (size) => {
  pcbaDataRawPageSize.value = size
  pcbaDataRawPageNum.value = 1
}

// BOM清单基础数据分页处理
const handleBomDataPageChange = (page) => {
  bomDataPageNum.value = page
}

const handleBomDataPageSizeChange = (size) => {
  bomDataPageSize.value = size
  bomDataPageNum.value = 1
}

// BOM报表分页（后端分页：页码或每页条数变化时重新拉取数据）
const handleBomReportPageChange = async (page) => {
  bomReportPageNum.value = page
  await loadBOMData()
}
const handleBomReportPageSizeChange = async (size) => {
  bomReportPageSize.value = size
  bomReportPageNum.value = 1
  await loadBOMData()
}

// 简化样式
// 动态表头样式函数
const getHeaderCellStyle = ({ column, columnIndex }) => {
  if (!column || !column.property) {
    return {
      background: '#B7DEE8',
  color: '#1e293b',
  textAlign: 'center',
  fontSize: '12px',
  padding: '4px 10px',
      fontWeight: '600'
    }
  }
  
  // 判断是否过期
  // BOM报表-周：周期列不置灰（虽然仍然有“已过期”概念，但展示上保持统一颜色）
  let expired = isColumnExpired(column.property)
  if (activeTab.value === 'bomReport' && planViewType.value === 'week' && column.property &&
      (column.property.includes('`') || isLplanAnchorWeekKey(column.property))) {
    expired = false
  }
  
  
  // 如果是过期列，使用灰色背景
  if (expired) {
    return {
      background: '#d3d3d3',
      backgroundColor: '#d3d3d3',
      color: '#888888',
      textAlign: 'center',
      fontSize: '12px',
      padding: '4px 10px',
      fontWeight: '600'
    }
  }
  
  // 默认样式
  return {
    background: '#B7DEE8',
  color: '#1e293b',
  textAlign: 'center',
  fontSize: '12px',
  padding: '4px 10px',
    fontWeight: '600'
}
}

// 动态单元格样式函数
const getCellStyle = ({ column }) => {
  // 如果是过期列，使用灰色背景
  let expired = column && isColumnExpired(column.property)
  // BOM报表-周：周期列不置灰
  if (column && activeTab.value === 'bomReport' && planViewType.value === 'week' && column.property &&
      (column.property.includes('`') || isLplanAnchorWeekKey(column.property))) {
    expired = false
  }
  if (expired) {
    return {
  fontSize: '13px',
  padding: '6px 16px',
      background: '#e8e8e8',
      backgroundColor: '#e8e8e8',
      color: '#888888'
    }
}

  // 默认样式
  return {
    fontSize: '13px',
    padding: '6px 16px',
    color: '#475569'
  }
}

// PCBA 表专用：表头/单元格样式，对「本月过期」列和已过期月份列直接返回置灰样式（不依赖 class）
const PCBA_EXPIRED_HEADER_STYLE = {
  background: '#d3d3d3',
  backgroundColor: '#d3d3d3',
  color: '#888888',
  textAlign: 'center',
  fontSize: '12px',
  padding: '4px 10px',
  fontWeight: '600'
}
const PCBA_EXPIRED_CELL_STYLE = {
  fontSize: '13px',
  padding: '6px 16px',
  background: '#e8e8e8',
  backgroundColor: '#e8e8e8',
  color: '#888888'
}
const isPcbaColumnExpired = (property) => {
  if (!property) return false
  if (property === '本月过期') return true
  if (property.endsWith('月') && isMonthExpired(property)) return true
  if ((property.includes('`') || isLplanAnchorWeekKey(property)) && isColumnExpired(property)) return true
  return false
}
const getPcbaHeaderCellStyle = (params) => {
  const prop = params?.column?.property ?? params?.column?.prop
  if (isPcbaColumnExpired(prop)) return PCBA_EXPIRED_HEADER_STYLE
  return getHeaderCellStyle(params)
}
const getPcbaCellStyle = (params) => {
  const prop = params?.column?.property ?? params?.column?.prop
  if (isPcbaColumnExpired(prop)) return PCBA_EXPIRED_CELL_STYLE
  return getCellStyle(params)
}

// 根据表头文字长度自动计算列宽（只看表头，不看数据内容）
const getHeaderAutoWidth = (label) => {
  const text = String(label || '')
  // 中文和英文混排时，大致按字符数估算；8 字左右 ≈ 100px
  const base = 40
  const perChar = 12
  return Math.max(60, base + text.length * perChar)
}

// 是否为日期相关列（周列、月列、本月/当月过期、Total-25/26），这类列沿用之前固定宽度格式
const isDateRelatedColumn = (prop) => isLplanPeriodTableHeaderColumn(prop)

const headerCellStyle = {
  background: '#f5f7fa',
  color: '#1e293b',
  textAlign: 'center',
  fontSize: '12px',
  padding: '8px 12px',
  fontWeight: '600'
}

const cellStyle = {
  fontSize: '13px',
  padding: '6px 16px',
  color: '#475569'
}

// 计算总需求：该年 48 个周期列的值之和（使用与后端 convertToFrontendFormat 一致的字段名）
const calculateTotal = (row) => {
  let total = 0
  anchorKeysForYear(resolveLplanYear(queryYear.value)).forEach(periodKey => {
    const value = row[periodKey]
    if (value !== null && value !== undefined && value !== '') {
      const str = value.toString().replace(/[,，\s]/g, '')
      const numValue = parseFloat(str)
      if (!isNaN(numValue)) {
        total += numValue
      }
    }
  })
  return total
}

// 光学投产计划 Total-26：当年内所有周期数据之和（含已过期列）
const getOpticalTotal26 = (row) => {
  const headers = getEffectiveWeekHeaderKeys()
  let sum = 0
  headers.forEach(header => {
    const raw = row[header]
    const num = Number(String(raw ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  })
  return sum
}

// 保留两位小数（四舍五入）
const formatTwoDecimals = (num) => {
  if (num === null || num === undefined || num === '') {
    return ''
  }
  const numValue = parseFloat(num)
  if (isNaN(numValue)) {
    return num
  }
  // 四舍五入到两位小数
  return numValue.toFixed(2)
}

const formatValue = (prop, value) => {
  if (value === null || value === undefined || value === '') {
    return ''
  }
  
  // PCBA用量：空或 NA 不显示，返回空单元格
  if (prop === 'PCBA用量') {
    const str = String(value).trim()
    if (!str || /^N\/?A$/i.test(str)) {
      return ''
    }
  }
  
  // 项目号不按金额格式化，原样显示（不加千分位逗号）
  if (prop === '项目号') {
    return String(value).trim()
  }
  
  // 需求用量字段特殊处理：保留两位小数（四舍五入）
  if (prop === '需求用量') {
    return formatTwoDecimals(value)
  }
  
  if (typeof value === 'number') {
    return Math.round(value).toLocaleString('zh-CN')
  }
  
  if (typeof value === 'object') {
    const numValue = parseFloat(value.toString())
    if (!isNaN(numValue)) {
      return Math.round(numValue).toLocaleString('zh-CN')
    }
  }
  
  if (typeof value === 'string') {
    const strVal = value.toString().trim()
    const cleanStr = strVal.replace(/[,，]/g, '')
    if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
      const numValue = parseFloat(cleanStr)
      return Math.round(numValue).toLocaleString('zh-CN')
    }
    return strVal
  }
  
  return value
}

// 将周数据汇总到月份（与 PCBA 一致：未过期月只累加未过期周，过期月累加该月全部 4 周）
const aggregateWeekToMonth = (row, monthProp) => {
  const weekHeaders = weekToMonthMap.value[monthProp]
  if (!weekHeaders || weekHeaders.length === 0) {
    return ''
  }
  const monthIsExpired = isMonthExpired(monthProp)
  let total = 0
  weekHeaders.forEach(weekHeader => {
    if (!monthIsExpired && isColumnExpired(weekHeader)) return // 未过期月份：过期周不参与累加
    const value = row[weekHeader]
    if (value !== null && value !== undefined && value !== '') {
      const numValue = parseFloat(String(value).replace(/[,，]/g, ''))
      if (!isNaN(numValue)) {
        total += numValue
      }
    }
  })
  return total === 0 ? '' : total
}

// 光学投产计划-月：当月过期列，只统计当月已过期周的数量（置灰列，与 PCBA 本月过期一致）
const aggregateOpticalExpiredWeeksCurrentMonth = (row) => {
  const currentMonth = getCurrentMonthLabel()
  const weekHeaders = weekToMonthMap.value[currentMonth]
  if (!weekHeaders || weekHeaders.length === 0) return ''
  let total = 0
  weekHeaders.forEach(weekHeader => {
    if (!isColumnExpired(weekHeader)) return // 只统计已过期的周
    const value = row[weekHeader]
    if (value !== null && value !== undefined && value !== '') {
      const numValue = parseFloat(String(value).replace(/[,，]/g, ''))
      if (!isNaN(numValue)) total += numValue
    }
  })
  return total === 0 ? '' : total
}

// 判断周期是否已过期（yyyy/M/d 锚点周槽 或 旧 M/d`M/d）
const isWeekExpired = (weekProp) => {
  if (!weekProp || typeof weekProp !== 'string') {
    return false
  }
  if (isLplanAnchorWeekKey(weekProp)) {
    return isAnchorWeekExpired(weekProp)
  }
  if (!weekProp.includes('`') && !weekProp.includes('\\`')) {
    return false
  }
  try {
    const today = new Date()
    const currentYear = today.getFullYear()
    const currentMonth = today.getMonth() + 1 // 0-11 -> 1-12
    const currentDay = today.getDate()
    
    // 解析周期：1/1`1/7 或 1/1\`1/7
    // 先尝试用反引号分割，如果不行就用转义的反引号
    let parts = weekProp.split('`')
    if (parts.length !== 2) {
      parts = weekProp.split('\\`')
      if (parts.length !== 2) {
        return false
      }
    }
    
    const startParts = parts[0].split('/')
    const endParts = parts[1].split('/')
    
    if (startParts.length !== 2 || endParts.length !== 2) {
      return false
    }
    
    const endMonth = parseInt(endParts[0], 10)
    const endDay = parseInt(endParts[1], 10)
    
    if (isNaN(endMonth) || isNaN(endDay)) {
      return false
    }
    
    // 构建结束日期（使用当前年份）
    const endDate = new Date(currentYear, endMonth - 1, endDay)
    const todayDate = new Date(currentYear, currentMonth - 1, currentDay)
    
    // 清除时间部分，只比较日期
    endDate.setHours(0, 0, 0, 0)
    todayDate.setHours(0, 0, 0, 0)
    
    // 如果结束日期在今天之前（不包括今天），则已过期
    const isExpired = endDate < todayDate
    
    return isExpired
  } catch (error) {
    return false
  }
}

// 判断月份是否已过期
// 月份格式：1月、2月等
const isMonthExpired = (monthProp) => {
  if (!monthProp || !monthProp.endsWith('月')) {
    return false
  }
  
  try {
    const today = new Date()
    const currentMonth = today.getMonth() + 1 // 0-11 -> 1-12
    
    // 提取月份数字：1月 -> 1
    const monthNum = parseInt(monthProp.replace('月', ''))
    
    // 如果月份小于当前月份，则已过期
    return monthNum < currentMonth
  } catch (error) {
    return false
  }
}

// 统一判断列是否过期（支持周期、月份、当月过期）
const isColumnExpired = (colProp) => {
  if (!colProp || typeof colProp !== 'string') return false
  if (colProp === '当月过期') return true // 当月过期列始终置灰
  if (isLplanAnchorWeekKey(colProp) || colProp.includes('`')) {
    return isWeekExpired(colProp)
  }
  // 如果是月份列
  if (colProp.endsWith('月')) {
    return isMonthExpired(colProp)
  }
  return false
}

// 获取列的宽度（过期列宽度为原来的1/3）
const getColumnWidth = (col) => {
  // 优先使用width，如果没有则使用minWidth，最后默认100
  const originalWidth = col.width || col.minWidth || 100
  if (isColumnExpired(col.prop)) {
    return Math.max(30, Math.floor(originalWidth / 3)) // 置灰列宽度为正常列的1/3，最小宽度30px
  }
  return originalWidth
}

// 变更数据相关方法
const openAddDataDialog = async () => {
  // 只显示项目和项目号，以及周期列；周列按时间顺序（不把过期列放到后面）
  const projectCol = { prop: '项目', label: '项目', width: 150, align: 'center' }
  const projectNoCol = { prop: '项目号', label: '项目号', width: 100, align: 'center' }
  editableColumns.value = [projectCol, projectNoCol, ...(weekColumnsInOrder.value || [])]
  
  // 如果是从基础数据tab选中数据带入
  if (activeTab.value === 'basicData' && selectedRows.value && selectedRows.value.length > 0) {
    editableTableData.value = selectedRows.value.map(row => {
      const newRow = {}
      editableColumns.value.forEach(col => {
        newRow[col.prop] = row[col.prop] || ''
      })
      return newRow
    })
    // 如果选中的数据少于10行，补充空行到10行
    while (editableTableData.value.length < 10) {
      const newRow = {}
      editableColumns.value.forEach(col => {
        newRow[col.prop] = ''
      })
      editableTableData.value.push(newRow)
    }
  } else {
    // 没有勾选数据时，初始化10行空数据
  editableTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    editableColumns.value.forEach(col => {
      newRow[col.prop] = ''
    })
    editableTableData.value.push(newRow)
    }
  }
  
  // 清空历史记录
  undoStack.value = []
  redoStack.value = []
  
  editingCell.value = { rowIndex: -1, colIndex: -1 }
  selectedCell.value = { rowIndex: 0, colIndex: 0 }
  currentCell.value = ''
  addDataDialogVisible.value = true
  
  await nextTick()
  // 聚焦到第一个单元格
  if (excelTableWrapper.value) {
    excelTableWrapper.value.focus()
  }
}

const closeAddDataDialog = () => {
  addDataDialogVisible.value = false
  editableTableData.value = []
  editableColumns.value = []
  editingCell.value = { rowIndex: -1, colIndex: -1 }
  selectedCell.value = { rowIndex: 0, colIndex: 0 }
  currentCell.value = ''
}

const addNewRow = () => {
  const newRow = {}
  editableColumns.value.forEach(col => {
    newRow[col.prop] = ''
  })
  editableTableData.value.push(newRow)
}

// 删除指定行
const deleteRow = (rowIndex) => {
  if (editableTableData.value.length <= 1) {
    ElMessage.warning('至少需要保留一行数据')
    return
  }
  
  // 保存历史记录
  saveHistory()
  
  editableTableData.value.splice(rowIndex, 1)
  
  // 调整选中单元格
  if (selectedCell.value.rowIndex >= editableTableData.value.length) {
    selectedCell.value.rowIndex = Math.max(0, editableTableData.value.length - 1)
  }
  if (editingCell.value.rowIndex >= editableTableData.value.length) {
    editingCell.value = { rowIndex: -1, colIndex: -1 }
  }
  updateCurrentCell(selectedCell.value.rowIndex, selectedCell.value.colIndex)
  ElMessage.success('已删除该行')
}

// 在指定行上方插入一行
const insertRowAbove = (rowIndex) => {
  // 保存历史记录
  saveHistory()
  
  const newRow = {}
  editableColumns.value.forEach(col => {
    newRow[col.prop] = ''
  })
  editableTableData.value.splice(rowIndex, 0, newRow)
  
  // 调整选中单元格到新插入的行
  selectedCell.value = { rowIndex, colIndex: 0 }
  updateCurrentCell(rowIndex, 0)
  ElMessage.success('已在上方插入一行')
}

// 填充默认数据（从后台查询对应的项目和项目号的数据，填充所有匹配的行）
const fillDefaultData = async () => {
  if (editableTableData.value.length === 0) {
    ElMessage.warning('没有可填充的数据')
    return
  }
  
  const currentYear = queryYear.value || String(new Date().getFullYear())
  const year = parseInt(currentYear)
  
  if (!year) {
    ElMessage.error('请先选择年份')
    return
  }
  
  // 收集所有需要查询的项目和项目号
  const projectsToQuery = []
  editableTableData.value.forEach((row, rowIndex) => {
    const project = (row['项目'] || '').trim()
    const projectNo = (row['项目号'] || '').trim()
    
    // 如果项目和项目号都为空，跳过
    if (!project || !projectNo) {
      return
    }
    
    // 检查是否已经查询过（避免重复查询）
    const key = `${project}_${projectNo}`
    if (!projectsToQuery.find(p => p.key === key)) {
      projectsToQuery.push({
        key,
        project,
        projectNo,
        rowIndex
      })
    }
  })
  
  if (projectsToQuery.length === 0) {
    ElMessage.warning('没有可填充的数据（请先填写项目和项目号）')
    return
  }
  
  // 显示加载提示
  const loading = ElLoading.service({
    target: '.excel-dialog',
    text: '正在查询数据...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    let filledCount = 0
    let notFoundCount = 0
    const notFoundProjects = []
    const projectDataMap = new Map() // 缓存查询结果
    
    // 并发查询所有项目的数据
    const queryPromises = projectsToQuery.map(async ({ project, projectNo, key }) => {
      try {
        const response = await getLPlanBasicDataByProject(project, projectNo, year)
        let data = null
        
        // 处理响应数据
        if (response) {
          if (response.data) {
            data = response.data
          } else if (Array.isArray(response)) {
            data = response[0] || null
          } else {
            data = response
          }
        }
        
        if (data) {
          projectDataMap.set(key, data)
        }
      } catch (error) {
        // 查询失败，记录但不中断其他查询
        console.warn(`查询项目数据失败: ${project} - ${projectNo}`, error)
      }
    })
    
    // 等待所有查询完成
    await Promise.all(queryPromises)
    
    // 填充数据到对应的行
    editableTableData.value.forEach((row, rowIndex) => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      
      // 如果项目和项目号都为空，跳过
      if (!project || !projectNo) {
        return
      }
      
      const key = `${project}_${projectNo}`
      const projectData = projectDataMap.get(key)
      
      if (projectData) {
        // 复制周期列的数据
        editableColumns.value.forEach(col => {
          if (col.prop.includes('`')) {
            // 只复制周期列的数据
            const value = projectData[col.prop]
            row[col.prop] = value !== null && value !== undefined ? String(value) : ''
          }
        })
        filledCount++
      } else {
        notFoundCount++
        notFoundProjects.push(`第${rowIndex + 1}行：项目"${project}"、项目号"${projectNo}"`)
      }
    })
    
    // 显示结果消息
    if (filledCount > 0 && notFoundCount === 0) {
      ElMessage.success(`已填充 ${filledCount} 行默认数据`)
    } else if (filledCount > 0 && notFoundCount > 0) {
      ElMessage.warning(`已填充 ${filledCount} 行，${notFoundCount} 行未找到匹配项目：\n${notFoundProjects.join('\n')}`)
    } else if (notFoundCount > 0) {
      ElMessage.error(`未找到匹配项目：\n${notFoundProjects.join('\n')}`)
    } else {
      ElMessage.warning('没有可填充的数据（请先填写项目和项目号）')
    }
  } catch (error) {
    ElMessage.error('查询数据失败: ' + (error.message || '未知错误'))
  } finally {
    loading.close()
  }
}

const addMultipleRows = () => {
  ElMessageBox.prompt('请输入要添加的行数', '批量添加行', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    inputPattern: /^\d+$/,
    inputErrorMessage: '请输入有效的数字'
  }).then(({ value }) => {
    const count = parseInt(value)
    if (count > 0 && count <= 1000) {
      for (let i = 0; i < count; i++) {
        const newRow = {}
        editableColumns.value.forEach(col => {
          newRow[col.prop] = ''
        })
        editableTableData.value.push(newRow)
      }
      ElMessage.success(`成功添加 ${count} 行`)
    } else {
      ElMessage.warning('行数必须在1-1000之间')
    }
  }).catch(() => {})
}

const clearAllData = () => {
  ElMessageBox.confirm('确定要清空所有数据吗？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(() => {
    editableTableData.value = []
    ElMessage.success('已清空所有数据')
  }).catch(() => {})
}


// Excel式编辑功能
const startEdit = (rowIndex, colIndex, prop) => {
  editingCell.value = { rowIndex, colIndex }
  selectedCell.value = { rowIndex, colIndex }
  updateCurrentCell(rowIndex, colIndex)
  
  nextTick(() => {
    if (cellInput.value && Array.isArray(cellInput.value)) {
      const input = cellInput.value.find(el => el)
      if (input) {
        input.focus()
        input.select()
      }
    } else if (cellInput.value) {
      cellInput.value.focus()
      cellInput.value.select()
    }
  })
}

// 保存当前状态到历史记录
const saveHistory = () => {
  // 深拷贝当前数据
  const snapshot = JSON.parse(JSON.stringify(editableTableData.value))
  undoStack.value.push(snapshot)
  
  // 限制历史记录数量
  if (undoStack.value.length > maxHistorySize) {
    undoStack.value.shift()
  }
  
  // 执行新操作时，清空重做栈
  redoStack.value = []
}

// 撤销操作
const undo = () => {
  if (undoStack.value.length === 0) {
    return
  }
  
  // 将当前状态保存到重做栈
  const currentSnapshot = JSON.parse(JSON.stringify(editableTableData.value))
  redoStack.value.push(currentSnapshot)
  
  // 恢复上一个状态
  const previousSnapshot = undoStack.value.pop()
  editableTableData.value = JSON.parse(JSON.stringify(previousSnapshot))
}

// 重做操作
const redo = () => {
  if (redoStack.value.length === 0) {
    return
  }
  
  // 将当前状态保存到撤销栈
  const currentSnapshot = JSON.parse(JSON.stringify(editableTableData.value))
  undoStack.value.push(currentSnapshot)
  
  // 恢复下一个状态
  const nextSnapshot = redoStack.value.pop()
  editableTableData.value = JSON.parse(JSON.stringify(nextSnapshot))
}

const stopEdit = () => {
  editingCell.value = { rowIndex: -1, colIndex: -1 }
}

// 处理单元格失焦，保存历史记录
const handleCellBlur = () => {
  stopEdit()
  // 延迟保存历史记录，避免频繁保存
  setTimeout(() => {
    saveHistory()
  }, 100)
}

const selectCell = (rowIndex, colIndex) => {
  selectedCell.value = { rowIndex, colIndex }
  updateCurrentCell(rowIndex, colIndex)
  stopEdit()
}

const updateCurrentCell = (rowIndex, colIndex) => {
  if (rowIndex >= 0 && colIndex >= 0 && editableColumns.value[colIndex]) {
    const col = editableColumns.value[colIndex]
    currentCell.value = `${String.fromCharCode(65 + colIndex)}${rowIndex + 1}`
  } else {
    currentCell.value = ''
  }
}

const moveToCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= editableTableData.value.length) {
    // 自动添加新行
    addNewRow()
  }
  if (colIndex >= editableColumns.value.length) {
    colIndex = editableColumns.value.length - 1
  }
  
  stopEdit()
  selectCell(rowIndex, colIndex)
  
  // 延迟一下再开始编辑，让用户看到选中效果
  setTimeout(() => {
    if (editableColumns.value[colIndex]) {
      startEdit(rowIndex, colIndex, editableColumns.value[colIndex].prop)
    }
  }, 50)
}

const moveToNextCell = (rowIndex, colIndex, isEnter) => {
  stopEdit()
  if (isEnter) {
    // Enter键向下移动
    moveToCell(rowIndex + 1, colIndex)
  } else {
    // Tab键向右移动
    moveToCell(rowIndex, colIndex + 1)
  }
}

const handleCellKeyDown = (event, rowIndex, colIndex) => {
  // 处理方向键导航
  if (event.key === 'ArrowUp' && !event.shiftKey) {
    event.preventDefault()
    moveToCell(rowIndex - 1, colIndex)
  } else if (event.key === 'ArrowDown' && !event.shiftKey) {
    event.preventDefault()
    moveToCell(rowIndex + 1, colIndex)
  } else if (event.key === 'ArrowLeft' && !event.shiftKey) {
    event.preventDefault()
    moveToCell(rowIndex, colIndex - 1)
  } else if (event.key === 'ArrowRight' && !event.shiftKey) {
    event.preventDefault()
    moveToCell(rowIndex, colIndex + 1)
  } else if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    moveToNextCell(rowIndex, colIndex, true)
  } else if (event.key === 'Tab') {
    event.preventDefault()
    moveToNextCell(rowIndex, colIndex, false)
  } else if (event.key === 'F2' || (event.key.length === 1 && !event.ctrlKey && !event.metaKey)) {
    // F2或直接输入字符开始编辑
    if (editingCell.value.rowIndex !== rowIndex || editingCell.value.colIndex !== colIndex) {
      startEdit(rowIndex, colIndex, editableColumns.value[colIndex].prop)
      if (event.key.length === 1) {
        // 如果是字符，替换当前值
        nextTick(() => {
          if (editableTableData.value[rowIndex] && editableColumns.value[colIndex]) {
            editableTableData.value[rowIndex][editableColumns.value[colIndex].prop] = event.key
          }
        })
      }
    }
  }
}

// 处理粘贴功能
const handlePaste = async (event) => {
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  
  if (!text) return
  
  // 不过滤空行，保留所有行（包括空行），以便准确计算需要添加的行数
  const lines = text.split('\n')
  // 移除最后一个空行（如果存在，通常是复制时自动添加的）
  if (lines.length > 0 && lines[lines.length - 1].trim() === '') {
    lines.pop()
  }
  
  if (lines.length === 0) return
  
  const startRow = selectedCell.value.rowIndex
  const startCol = selectedCell.value.colIndex
  
  // 计算最大列数
  let maxCols = 0
  lines.forEach(line => {
    const cells = line.split('\t')
    if (cells.length > maxCols) {
      maxCols = cells.length
    }
  })
  
  // 计算需要的总行数（从起始行开始）
  const requiredRows = startRow + lines.length
  
  // 保存粘贴前的状态
  saveHistory()
  
  // 确保有足够的行，如果不够则自动添加
  while (editableTableData.value.length < requiredRows) {
    addNewRow()
  }
  
  // 粘贴数据
  lines.forEach((line, lineIndex) => {
    const cells = line.split('\t')
      const rowIndex = startRow + lineIndex
    
    // 确保行索引有效
    if (rowIndex >= 0 && rowIndex < editableTableData.value.length) {
      cells.forEach((cell, cellIndex) => {
      const colIndex = startCol + cellIndex
      
        // 确保列索引有效
        if (colIndex >= 0 && colIndex < editableColumns.value.length) {
        editableTableData.value[rowIndex][editableColumns.value[colIndex].prop] = cell.trim()
      }
    })
    }
  })
  
  // 计算实际粘贴的非空行数（用于提示）
  const nonEmptyLines = lines.filter(line => line.trim() !== '').length
  
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行 × ${maxCols} 列数据`)
}

// 处理键盘快捷键
const handleKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    undo()
    return
  }
  
  // Ctrl+Y 或 Ctrl+Shift+Z 重做
  if ((event.ctrlKey || event.metaKey) && (event.key === 'y' || (event.key === 'z' && event.shiftKey))) {
    event.preventDefault()
    redo()
    return
  }
  
  // Ctrl+C 复制
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = editableTableData.value[selectedCell.value.rowIndex]
    if (row && editableColumns.value[selectedCell.value.colIndex]) {
      const prop = editableColumns.value[selectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  // Delete键清空选中单元格
  if (event.key === 'Delete' && selectedCell.value.rowIndex >= 0) {
    const row = editableTableData.value[selectedCell.value.rowIndex]
    if (row && editableColumns.value[selectedCell.value.colIndex]) {
      const prop = editableColumns.value[selectedCell.value.colIndex].prop
      const oldValue = row[prop]
      row[prop] = ''
      // 保存历史记录
      saveHistory()
    }
  }
}

const confirmAddData = async () => {
  if (editableTableData.value.length === 0) {
    ElMessage.warning('请至少添加一行数据')
    return
  }
  
  isSubmitting.value = true
  
  try {
    // 只提取当前显示的列的数据，确保数据格式正确
    const submitData = editableTableData.value.map(row => {
      const cleanRow = {}
      editableColumns.value.forEach(col => {
        // 只包含当前显示的列
        const value = row[col.prop]
        cleanRow[col.prop] = value !== null && value !== undefined ? String(value).trim() : ''
      })
      return cleanRow
    })
    
    // 过滤掉完全空白的行，以及"项目"和"项目号"都为空的行
    const validData = submitData.filter(row => {
      // 先过滤掉完全空白的行
      const hasAnyValue = Object.values(row).some(val => val !== '')
      if (!hasAnyValue) return false
      
      // 过滤掉"项目"和"项目号"都为空的行
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      return project !== '' || projectNo !== ''
    })
    
    if (validData.length === 0) {
      ElMessage.warning('请至少填写一行有效数据（项目和项目号不能同时为空）')
    isSubmitting.value = false
    return
}

    // 验证：检查每一行的项目和项目号是否在已导入的项目中存在
    const importedProjects = tableData.value.filter(row => row.isImported === true)
    const invalidRows = []
    
    validData.forEach((row, index) => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      
      if (project === '' && projectNo === '') {
        return // 跳过空行（已经在前面过滤了）
      }
      
      // 查找是否存在匹配的已导入项目
      const exists = importedProjects.some(importedRow => {
        const importedProject = (importedRow['项目'] || '').trim()
        const importedProjectNo = (importedRow['项目号'] || '').trim()
        return importedProject === project && importedProjectNo === projectNo
      })
      
      if (!exists) {
        invalidRows.push({
          index: index + 1,
          project: project || '(空)',
          projectNo: projectNo || '(空)'
        })
  }
    })
    
    if (invalidRows.length > 0) {
      const errorMsg = invalidRows.map(row => 
        `第${row.index}行：项目"${row.project}"、项目号"${row.projectNo}"未导入`
      ).join('\n')
      ElMessage.error(`以下项目未导入，请先通过"导入项目"功能导入：\n${errorMsg}`)
      isSubmitting.value = false
    return
  }
  
    // 获取当前年份
    const currentYear = queryYear.value || String(new Date().getFullYear())
  
    // 构建完整的数据（包含基础信息和周期数据）
    const fullDataToSave = validData.map(newRow => {
      const project = (newRow['项目'] || '').trim()
      const projectNo = (newRow['项目号'] || '').trim()
  
      // 查找对应的已导入项目，获取完整的基础信息
      const existingRow = tableData.value.find(row => {
        const existingProject = (row['项目'] || '').trim()
        const existingProjectNo = (row['项目号'] || '').trim()
        const existingYear = (row.year || '').toString()
        return existingProject === project && existingProjectNo === projectNo && row.isImported === true && existingYear === currentYear
      })
      
      // 构建完整的数据行（包含基础信息和周期数据）
      const fullRow = {
        '归类项目': existingRow ? (existingRow['归类项目'] || '') : '',
        '项目': project,
        '项目号': projectNo,
        'PM': existingRow ? (existingRow['PM'] || '') : '',
        'MC': existingRow ? (existingRow['MC'] || '') : '',
        '工厂': existingRow ? (existingRow['工厂'] || '') : '',
        'PIC': existingRow ? (existingRow['PIC'] || '') : '',
        year: currentYear
      }
      
      // 添加所有周期列的数据
      Object.keys(newRow).forEach(key => {
        if (key.includes('`')) {
          fullRow[key] = newRow[key]
        }
      })
      
      return fullRow
    })
    
    // 保存到后台（传递查询时间用于并发检测）
    try {
      const response = await saveLPlanBasicData(fullDataToSave, currentYear, lastQueryTime.value)
      
      // 检查响应是否包含错误（响应拦截器已经处理，但这里再检查一次确保）
      if (response && response.code && response.code !== 200 && response.code !== 0) {
        // 后端返回了错误
        const errorMessage = response.message || response.msg || '保存失败'
        ElMessage.error('保存数据失败: ' + errorMessage)
        return // 保存失败时不关闭弹窗
      }
      
      // 清除缓存，强制重新计算
      filteredDataCache.value = null
      filteredDataCacheYear.value = null
      paginatedDataCache.value = {}
      
      // 等待一小段时间，确保后端数据已经落库
      await new Promise(resolve => setTimeout(resolve, 200))
      
      // 显示后端返回的实际更新数量
      const result = response?.data || response
      const updatedCount = result?.updatedCount || 0
      const savedCount = result?.savedCount || 0
      
      // 保存成功后，重新查询数据，确保数据与数据库同步（不要手动更新本地数据）
      const loading = ElLoading.service({
        target: '.lplan-container',
        text: '正在刷新数据...',
        background: 'rgba(0, 0, 0, 0.7)'
      })
      
      try {
        await loadYearData(currentYear)
        await refreshBOMIfActive()
        
        // 显示成功消息
        if (updatedCount > 0 && savedCount > 0) {
          ElMessage.success(`成功更新 ${updatedCount} 行，新增 ${savedCount} 行数据`)
        } else if (updatedCount > 0) {
          ElMessage.success(`成功更新 ${updatedCount} 行数据`)
        } else if (savedCount > 0) {
          ElMessage.success(`成功新增 ${savedCount} 行数据`)
      } else {
          ElMessage.success('数据已保存并刷新')
      }
      } finally {
        loading.close()
    }
  } catch (error) {
      // 处理后端返回的并发冲突错误
      const errorMessage = error.response?.data?.message || error.response?.data?.msg || error.message || '未知错误'
      ElMessage.error('保存数据失败: ' + errorMessage)
      return // 保存失败时不关闭弹窗
    }
    
    closeAddDataDialog()
  } catch (error) {
    ElMessage.error('提交失败: ' + (error.message || '未知错误'))
  } finally {
    isSubmitting.value = false
  }
}


// 处理年份变化
const handleYearChange = async () => {
  // 表头是固定的，不需要更新
  const currentYear = queryYear.value
  if (currentYear && currentYear !== previousYear.value) {
    // 重置所有分页到第一页
    basicDataPageNum.value = 1
    partSummaryWeekPageNum.value = 1
    partSummaryMonthPageNum.value = 1
    // 加载新年份的数据
    await loadYearData(currentYear)
    // 加载下一年数据（供 PCBA 投产计划最后两列用）
    await loadYearData(String(Number(currentYear) + 1))
    previousYear.value = currentYear
    await refreshBOMIfActive()
  }
}

// 生成表头（使用固定48周期，但根据当前日期滚动，取“当前周开始的一年内周”）
const generateColumns = async () => {
  try {
    // 使用按“当前日期之后最近一年的周”滚动后的 48 个周期
    weekHeaders.value = getRollingWeekHeadersForOneYear()
      
    // 创建基础列：归类项目 + 项目 + 项目号 + PM + MC + 工厂 + PIC
    const baseColumns = [
      {
        prop: '归类项目',
        label: '归类项目',
        width: 150,
        align: 'center'
      },
      {
        prop: '项目',
        label: '项目',
        width: 150,
        align: 'center'
      },
      {
        prop: '项目号',
        label: '项目号',
        width: 100,
        align: 'center'
      },
      {
        prop: 'PM',
        label: 'PM',
        width: 80,
        align: 'center'
      },
      {
        prop: 'MC',
        label: 'MC',
        width: 80,
        align: 'center'
      },
      {
        prop: '工厂',
        label: '工厂',
        width: 60,
        align: 'center'
      },
      {
        prop: 'PIC',
        label: 'PIC',
        width: 100,
        align: 'center'
      },
      {
        prop: '总需求',
        label: '总需求',
        width: 120,
        align: 'center'
      }
    ]
    
    // 周tab：添加48个固定周期列
    const weekColumns = weekHeaders.value.map(header => ({
          prop: header,
          label: formatLplanWeekHeaderLabel(header),
      width: 100,  // 固定宽度
          align: 'center'
    }))
    // 变更数据弹窗用：周列按时间顺序，不把过期列挪到后面
    weekColumnsInOrder.value = [...weekColumns]

    // 月tab：生成12个月份列
    const monthNames = ['1月', '2月', '3月', '4月', '5月', '6月', '7月', '8月', '9月', '10月', '11月', '12月']
    const monthColumns = monthNames.map(month => ({
      prop: month,
      label: month,
        width: 110,
        align: 'center'
    }))
    
    // 置灰（已过期）的周/月列放到表头末尾（已过期定义仍基于当前日期）
    const weekColumnsSorted = [
      ...weekColumns.filter(col => !isColumnExpired(col.prop)),
      ...weekColumns.filter(col => isColumnExpired(col.prop))
    ]
    const monthColumnsSorted = [
      ...monthColumns.filter(col => !isColumnExpired(col.prop)),
      ...monthColumns.filter(col => isColumnExpired(col.prop))
    ]
    // 当月过期：置灰列，表头为当前月份名（如 2月），含义为当月已过期周的数量，与 PCBA 本月过期一致
    const currentMonthExpiredCol = {
      prop: '当月过期',
      label: getCurrentMonthLabel(),
      width: 110,
      align: 'center'
    }
    
    // 周tab：归类项目 + 总需求(表头为Total-26) + 周列（未过期在前，已过期置灰在末尾）
    const weekBaseColumns = baseColumns.map(c => c.prop === '总需求' ? { ...c, label: 'Total-26' } : c)
    const weekCols = [...weekBaseColumns, ...weekColumnsSorted]
    
    // 月tab：归类项目 + 月份列（未过期在前、过期月置灰在末尾）+ 当月过期（置灰）+ Total-26
    const monthCols = [
      ...baseColumns,
      ...monthColumnsSorted,
      currentMonthExpiredCol,
      { prop: 'Total-26', label: 'Total-26', width: 100, align: 'center' }
    ]
    
    // 批量更新所有列定义，减少DOM操作
    // 直接赋值，Vue会自动处理响应式更新
    partSummaryWeekColumns.value = weekCols      // 料号-汇总-周：使用周列
    partSummaryMonthColumns.value = monthCols     // 料号-汇总-月：使用月份列
    
    // 使用 requestAnimationFrame 确保DOM更新在下一帧执行，减少卡顿
    await new Promise(resolve => requestAnimationFrame(resolve))
    
    // 保持allColumns（使用料号+机种-月的完整列）
    allColumns.value = [...monthCols]
    
    // 更新monthHeaders用于其他用途
    monthHeaders.value = monthNames
    
  } catch (error) {
    ElMessage.error('生成表头失败: ' + (error.message || '未知错误'))
  }
}

// 导入项目相关方法
const openImportProjectDialog = () => {
  // 打开选择类型弹窗
  importTypeDialogVisible.value = true
}

// 选择导入类型
const selectImportType = async (type) => {
  currentImportType.value = type
  importTypeDialogVisible.value = false
  
  if (type === 'optical') {
    // 光学投产项目 - 打开原有的导入项目弹窗
    await openOpticalProjectDialog()
  } else if (type === 'pcba') {
    // PCBA项目 - 打开PCBA导入弹窗
    await openPCBAProjectDialog()
  } else if (type === 'bom') {
    // BOM清单 - 打开BOM导入弹窗
    await openBOMDialog()
  }
}

// 打开光学投产项目导入弹窗
const openOpticalProjectDialog = async () => {
  // 初始化10行空数据
  importTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    importColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    importTableData.value.push(newRow)
  }
  
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importCurrentCell.value = ''
  importProjectDialogVisible.value = true
  
  await nextTick()
  // 聚焦到第一个单元格
  if (importTableWrapper.value) {
    importTableWrapper.value.focus()
  }
}

const closeImportProjectDialog = () => {
  importProjectDialogVisible.value = false
  importTableData.value = []
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importCurrentCell.value = ''
}


// 导入项目编辑功能
const startImportEdit = (rowIndex, colIndex, prop) => {
  importEditingCell.value = { rowIndex, colIndex }
  importSelectedCell.value = { rowIndex, colIndex }
  updateImportCurrentCell(rowIndex, colIndex)
  
  nextTick(() => {
    if (importCellInput.value && Array.isArray(importCellInput.value)) {
      const input = importCellInput.value.find(el => el)
      if (input) {
        input.focus()
        input.select()
      }
    } else if (importCellInput.value) {
      importCellInput.value.focus()
      importCellInput.value.select()
    }
  })
}

const stopImportEdit = () => {
  // 编辑结束时保存历史记录
  saveImportHistory()
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const updateImportCurrentCell = (rowIndex, colIndex) => {
  if (rowIndex >= 0 && colIndex >= 0 && importColumns[colIndex]) {
    const col = importColumns[colIndex]
    importCurrentCell.value = `${String.fromCharCode(65 + colIndex)}${rowIndex + 1}`
  } else {
    importCurrentCell.value = ''
  }
}

const moveToImportCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= importTableData.value.length) {
    addImportNewRow()
  }
  if (colIndex >= importColumns.length) {
    colIndex = importColumns.length - 1
  }
  
  stopImportEdit()
  importSelectedCell.value = { rowIndex, colIndex }
  updateImportCurrentCell(rowIndex, colIndex)
  
  setTimeout(() => {
    if (importColumns[colIndex]) {
      startImportEdit(rowIndex, colIndex, importColumns[colIndex].prop)
    }
  }, 50)
}

const moveToImportNextCell = (rowIndex, colIndex, isEnter) => {
  stopImportEdit()
  if (isEnter) {
    moveToImportCell(rowIndex + 1, colIndex)
  } else {
    moveToImportCell(rowIndex, colIndex + 1)
  }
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

const addImportNewRow = async () => {
  const newRow = {}
  importColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  importTableData.value.push(newRow)
}

const deleteImportRow = (rowIndex) => {
  if (importTableData.value.length <= 1) {
    ElMessage.warning('至少需要保留一行数据')
    return
  }
  
  // 删除前保存历史记录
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

const insertImportRowAbove = async (rowIndex) => {
  // 插入前保存历史记录
  saveImportHistory()
  
  const newRow = {}
  importColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  importTableData.value.splice(rowIndex, 0, newRow)
  
  importSelectedCell.value = { rowIndex, colIndex: 0 }
  updateImportCurrentCell(rowIndex, 0)
  ElMessage.success('已在上方插入一行')
}

// 导入光学项目 - 保存历史记录
const saveImportHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(importTableData.value))
  importUndoStack.value.push(snapshot)
  if (importUndoStack.value.length > maxHistorySize) {
    importUndoStack.value.shift()
  }
  importRedoStack.value = []
}

// 导入光学项目 - 撤销
const undoImport = () => {
  if (importUndoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(importTableData.value))
  importRedoStack.value.push(currentSnapshot)
  const previousSnapshot = importUndoStack.value.pop()
  importTableData.value = JSON.parse(JSON.stringify(previousSnapshot))
  ElMessage.success('已撤销')
}

// 导入光学项目 - 重做
const redoImport = () => {
  if (importRedoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(importTableData.value))
  importUndoStack.value.push(currentSnapshot)
  const nextSnapshot = importRedoStack.value.pop()
  importTableData.value = JSON.parse(JSON.stringify(nextSnapshot))
  ElMessage.success('已重做')
}

// 处理导入粘贴功能
const handleImportPaste = async (event) => {
  // 粘贴前保存历史记录
  saveImportHistory()
  
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  
  if (!text) return
  
  const lines = text.split('\n')
  if (lines.length > 0 && lines[lines.length - 1].trim() === '') {
    lines.pop()
  }
  
  if (lines.length === 0) return
  
  const startRow = importSelectedCell.value.rowIndex
  const startCol = importSelectedCell.value.colIndex
  
  let maxCols = 0
  lines.forEach(line => {
    const cells = line.split('\t')
    if (cells.length > maxCols) {
      maxCols = cells.length
    }
  })
  
  const requiredRows = startRow + lines.length
  while (importTableData.value.length < requiredRows) {
    await addImportNewRow()
  }
  
  lines.forEach((line, lineIndex) => {
    const cells = line.split('\t')
    const rowIndex = startRow + lineIndex
    
    if (rowIndex >= 0 && rowIndex < importTableData.value.length) {
      cells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        
        if (colIndex >= 0 && colIndex < importColumns.length) {
          importTableData.value[rowIndex][importColumns[colIndex].prop] = cell.trim()
        }
      })
    }
  })
  
  const nonEmptyLines = lines.filter(line => line.trim() !== '').length
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行 × ${maxCols} 列数据`)
}

// 处理导入键盘快捷键
const handleImportKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    undoImport()
    return
  }
  
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = importTableData.value[importSelectedCell.value.rowIndex]
    if (row && importColumns[importSelectedCell.value.colIndex]) {
      const prop = importColumns[importSelectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  if (event.key === 'Delete' && importSelectedCell.value.rowIndex >= 0) {
    saveImportHistory()
    const row = importTableData.value[importSelectedCell.value.rowIndex]
    if (row && importColumns[importSelectedCell.value.colIndex]) {
      const prop = importColumns[importSelectedCell.value.colIndex].prop
      row[prop] = ''
    }
  }
}

// 确认导入项目
const confirmImportProject = async () => {
  if (importTableData.value.length === 0) {
    ElMessage.warning('没有可导入的数据')
    return
  }
  
  isImporting.value = true
  
  try {
    // 将导入的项目数据转换为表格数据格式
    // 需要为每个项目添加48个周期列（初始值为空，键为当年 yyyy/M/d 锚点）
    const weekHeaders = anchorKeysForYear(resolveLplanYear(queryYear.value))
    
    const convertedData = importTableData.value.map((row, index) => {
      const newRow = {
        '归类项目': row['归类项目'] || '',
        '项目': row['项目'] || '',
        '项目号': row['项目号'] || '',
        'PM': row['PM'] || '',
        'MC': row['MC'] || '',
        '工厂': row['工厂'] || '',
        'PIC': row['PIC'] || '',
        isImported: true  // 标记为导入的项目
      }
      
      // 添加48个周期列，初始值为空
      weekHeaders.forEach(header => {
        newRow[header] = ''
      })
      
      return newRow
    })
    
    // 过滤掉项目和项目号都为空的行
    const validData = convertedData.filter(row => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      return project !== '' || projectNo !== ''
    })
    
    if (validData.length === 0) {
      ElMessage.warning('没有有效的数据（项目和项目号不能同时为空）')
      isImporting.value = false
      return
    }
    
    // 获取当前年份
    const currentYear = queryYear.value || String(new Date().getFullYear())
    
    // 以项目+项目号+年份为唯一标识，检查重复并覆盖
    let addedCount = 0
    let updatedCount = 0
    
    validData.forEach(newRow => {
      const project = (newRow['项目'] || '').trim()
      const projectNo = (newRow['项目号'] || '').trim()
      
      // 添加年份字段
      newRow.year = currentYear
      
      // 查找是否已存在相同的项目+项目号+年份
      const existingIndex = tableData.value.findIndex(row => {
        const existingProject = (row['项目'] || '').trim()
        const existingProjectNo = (row['项目号'] || '').trim()
        const existingYear = (row.year || '').toString()
        return existingProject === project && existingProjectNo === projectNo && existingYear === currentYear
      })
      
      if (existingIndex >= 0) {
        // 如果存在，只更新指定字段：归类项目、PM、MC、工厂、PIC
        // 其他字段（包括周期数据、项目、项目号等）保持不变
        const existingRow = tableData.value[existingIndex]
        
        // 只更新指定的字段
        if (newRow['归类项目'] !== undefined) {
          existingRow['归类项目'] = newRow['归类项目']
        }
        if (newRow['PM'] !== undefined) {
          existingRow['PM'] = newRow['PM']
        }
        if (newRow['MC'] !== undefined) {
          existingRow['MC'] = newRow['MC']
        }
        if (newRow['工厂'] !== undefined) {
          existingRow['工厂'] = newRow['工厂']
        }
        if (newRow['PIC'] !== undefined) {
          existingRow['PIC'] = newRow['PIC']
        }
        
        // 确保标记为导入的项目
        existingRow.isImported = true
        
        updatedCount++
      } else {
        // 如果不存在，添加新行
        tableData.value.push(newRow)
        addedCount++
      }
    })
    
    // 保存到后台
    try {
      await saveLPlanProjects(validData, currentYear)
      
      let message = ''
      if (addedCount > 0 && updatedCount > 0) {
        message = `成功导入：新增 ${addedCount} 条，更新 ${updatedCount} 条项目数据`
      } else if (addedCount > 0) {
        message = `成功导入 ${addedCount} 条项目数据`
      } else if (updatedCount > 0) {
        message = `成功更新 ${updatedCount} 条项目数据`
      }
      
      ElMessage.success(message)
      closeImportProjectDialog()
      
      // 清除缓存，强制重新计算
      filteredDataCache.value = null
      filteredDataCacheYear.value = null
      paginatedDataCache.value = {}
      
      // 重新查询数据，确保数据同步
      await loadYearData(currentYear)
      await refreshBOMIfActive()
  } catch (error) {
      ElMessage.error('保存项目数据失败: ' + (error.message || '未知错误'))
      // 保存失败时，不重新加载数据，保留本地已添加的数据
    }
  } catch (error) {
    ElMessage.error('导入失败: ' + (error.message || '未知错误'))
  } finally {
    isImporting.value = false
  }
}

// ========== PCBA项目导入相关方法 ==========

// 打开PCBA项目导入弹窗
const openPCBAProjectDialog = () => {
  // 初始化10行空数据
  importPCBATableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    importPCBAColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    importPCBATableData.value.push(newRow)
  }
  importPCBADialogVisible.value = true
  importPCBAEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importPCBASelectedCell.value = { rowIndex: 0, colIndex: 0 }
}

// 关闭PCBA项目导入弹窗
const closeImportPCBADialog = () => {
  importPCBADialogVisible.value = false
  importPCBATableData.value = []
}

// PCBA项目编辑功能
const startImportPCBAEdit = (rowIndex, colIndex, prop) => {
  importPCBAEditingCell.value = { rowIndex, colIndex }
  importPCBASelectedCell.value = { rowIndex, colIndex }
  importPCBACurrentCell.value = prop
  nextTick(() => {
    if (importPCBACellInput.value && importPCBACellInput.value.length > 0) {
      importPCBACellInput.value[0].focus()
      importPCBACellInput.value[0].select()
    }
  })
}

const stopImportPCBAEdit = () => {
  // 编辑结束时保存历史记录
  saveImportPCBAHistory()
  importPCBAEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const moveToImportPCBANextCell = (rowIndex, colIndex, isEnter) => {
  stopImportPCBAEdit()
  let nextRow = rowIndex
  let nextCol = colIndex + 1
  
  if (nextCol >= importPCBAColumns.length) {
    nextCol = 0
    nextRow = rowIndex + 1
    if (nextRow >= importPCBATableData.value.length) {
      const newRow = {}
      importPCBAColumns.forEach(col => {
        newRow[col.prop] = ''
      })
      importPCBATableData.value.push(newRow)
    }
  }
  
  nextTick(() => {
    startImportPCBAEdit(nextRow, nextCol, importPCBAColumns[nextCol].prop)
  })
}

const moveToImportPCBACell = (rowIndex, colIndex) => {
  if (rowIndex < 0 || rowIndex >= importPCBATableData.value.length) return
  if (colIndex < 0 || colIndex >= importPCBAColumns.length) return
  
  stopImportPCBAEdit()
  nextTick(() => {
    startImportPCBAEdit(rowIndex, colIndex, importPCBAColumns[colIndex].prop)
  })
}

const handleImportPCBACellKeyDown = (event, rowIndex, colIndex) => {
  // 处理键盘事件
}

// 导入PCBA项目 - 保存历史记录
const saveImportPCBAHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(importPCBATableData.value))
  importPCBAUndoStack.value.push(snapshot)
  if (importPCBAUndoStack.value.length > maxHistorySize) {
    importPCBAUndoStack.value.shift()
  }
  importPCBARedoStack.value = []
}

// 导入PCBA项目 - 撤销
const undoImportPCBA = () => {
  if (importPCBAUndoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(importPCBATableData.value))
  importPCBARedoStack.value.push(currentSnapshot)
  const previousSnapshot = importPCBAUndoStack.value.pop()
  importPCBATableData.value = JSON.parse(JSON.stringify(previousSnapshot))
  ElMessage.success('已撤销')
}

// 导入PCBA项目 - 重做
const redoImportPCBA = () => {
  if (importPCBARedoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(importPCBATableData.value))
  importPCBAUndoStack.value.push(currentSnapshot)
  const nextSnapshot = importPCBARedoStack.value.pop()
  importPCBATableData.value = JSON.parse(JSON.stringify(nextSnapshot))
  ElMessage.success('已重做')
}

const handleImportPCBAPaste = (event) => {
  // 粘贴前保存历史记录
  saveImportPCBAHistory()
  
  // 处理粘贴事件，类似光学项目
  const text = event.clipboardData.getData('text')
  if (!text) return
  
  event.preventDefault()
  const rows = text.split('\n').filter(r => r.trim())
  const startRowIndex = importPCBASelectedCell.value.rowIndex
  const startColIndex = importPCBASelectedCell.value.colIndex
  
  rows.forEach((rowText, i) => {
    const cells = rowText.split('\t')
    const targetRowIndex = startRowIndex + i
    
    if (targetRowIndex >= importPCBATableData.value.length) {
      const newRow = {}
      importPCBAColumns.forEach(col => {
        newRow[col.prop] = ''
      })
      importPCBATableData.value.push(newRow)
    }
    
    cells.forEach((cellValue, j) => {
      const targetColIndex = startColIndex + j
      if (targetColIndex < importPCBAColumns.length) {
        const col = importPCBAColumns[targetColIndex]
        importPCBATableData.value[targetRowIndex][col.prop] = cellValue.trim()
      }
    })
  })
  
  const nonEmptyLines = rows.filter(line => line.trim() !== '').length
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行数据`)
}

const handleImportPCBAKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    undoImportPCBA()
    return
  }
  
  // Ctrl+C 复制
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = importPCBATableData.value[importPCBASelectedCell.value.rowIndex]
    if (row && importPCBAColumns[importPCBASelectedCell.value.colIndex]) {
      const prop = importPCBAColumns[importPCBASelectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  // Delete 清空单元格
  if (event.key === 'Delete' && importPCBASelectedCell.value.rowIndex >= 0) {
    saveImportPCBAHistory()
    const row = importPCBATableData.value[importPCBASelectedCell.value.rowIndex]
    if (row && importPCBAColumns[importPCBASelectedCell.value.colIndex]) {
      const prop = importPCBAColumns[importPCBASelectedCell.value.colIndex].prop
      row[prop] = ''
    }
  }
}

const insertImportPCBARowAbove = (rowIndex) => {
  // 插入前保存历史记录
  saveImportPCBAHistory()
  
  const newRow = {}
  importPCBAColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  importPCBATableData.value.splice(rowIndex, 0, newRow)
}

const deleteImportPCBARow = (rowIndex) => {
  // 删除前保存历史记录
  saveImportPCBAHistory()
  
  if (importPCBATableData.value.length > 1) {
    importPCBATableData.value.splice(rowIndex, 1)
  } else {
    ElMessage.warning('至少保留一行')
  }
}

// 确认导入PCBA项目
const confirmImportPCBA = async () => {
  isImportingPCBA.value = true
  
  try {
    // 过滤空行（项目和项目号都为空的行）
    const validData = importPCBATableData.value.filter(row => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      return project !== '' && projectNo !== ''
    })
    
    if (validData.length === 0) {
      ElMessage.warning('请至少填写一条有效的PCBA项目数据（项目和项目号必填）')
      isImportingPCBA.value = false
      return
    }
    
    // 验证必填字段：项目、项目号
    const invalidRows = []
    validData.forEach((row, index) => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      
      if (!project || !projectNo) {
        invalidRows.push({
          rowIndex: index + 1,
          project: project || '未填写',
          projectNo: projectNo || '未填写'
        })
      }
    })
    
    if (invalidRows.length > 0) {
      const errorMessages = invalidRows.map(item => 
        `第 ${item.rowIndex} 行的项目"${item.project}"或项目号"${item.projectNo}"为空`
      ).join('；')
      ElMessage.error(`必填字段验证失败：${errorMessages}`)
      isImportingPCBA.value = false
      return
    }
    
    // 以项目+项目号为唯一标识，检查重复并覆盖
    let addedCount = 0
    let updatedCount = 0
    
    validData.forEach(newRow => {
      const project = (newRow['项目'] || '').trim()
      const projectNo = (newRow['项目号'] || '').trim()
      
      // 标记为PCBA项目
      newRow.isPCBA = true
      
      // 查找是否已存在相同的项目+项目号
      const existingIndex = tableData.value.findIndex(row => {
        const existingProject = (row['项目'] || '').trim()
        const existingProjectNo = (row['项目号'] || '').trim()
        return existingProject === project && existingProjectNo === projectNo && row.isPCBA === true
      })
      
      if (existingIndex >= 0) {
        // 如果存在，更新所有PCBA相关字段
        const existingRow = tableData.value[existingIndex]
        
        // 更新所有PCBA字段
        importPCBAColumns.forEach(col => {
          if (newRow[col.prop] !== undefined) {
            existingRow[col.prop] = newRow[col.prop]
          }
        })
        
        // 确保标记为PCBA项目
        existingRow.isPCBA = true
        
        updatedCount++
      } else {
        // 如果不存在，添加新行
        tableData.value.push(newRow)
        addedCount++
      }
    })
    
    // 将前端字段名映射到后端字段名（中文 -> camelCase）
    // 按照导入弹窗的顺序（从上到下），给每条数据添加导入序号，确保顺序
    const backendData = validData.map((row, index) => ({
      project: (row['项目'] || '').trim(),
      projectNo: (row['项目号'] || '').trim(),
      pm: (row['PM'] || '').trim(),
      mc: (row['MC'] || '').trim(),
      smtType: (row['SMT类型'] || '').trim(),
      pcbaEvbPn: (row['PCBA/EVB料号'] || '').trim(),
      version: (row['版本'] || '').trim(),
      pcbaUsage: (row['PCBA用量'] || '').trim(),
      pcbPn: (row['PCB料号'] || '').trim(),
      pcbaStock: (row['PCBA库存'] || '').trim(),
      pcbaOpo: (row['PCBA_OPO'] || '').trim(),
      pcbaStock2: (row['PCBA库存2'] || '').trim(),
      pcbaOpo2: (row['PCBA_OPO2'] || '').trim(),
      pcbStock: (row['PCB库存'] || '').trim(),
      pcbOpo: (row['PCB_OPO'] || '').trim(),
      importOrder: index + 1 // 导入序号，从1开始，按照导入弹窗的顺序
    }))
    
    // 调用后端API保存PCBA项目数据
    try {
      await savePCBAProjects(backendData)
      
      let message = ''
      if (addedCount > 0 && updatedCount > 0) {
        message = `成功导入：新增 ${addedCount} 条，更新 ${updatedCount} 条PCBA项目数据`
      } else if (addedCount > 0) {
        message = `成功导入 ${addedCount} 条PCBA项目数据`
      } else if (updatedCount > 0) {
        message = `成功更新 ${updatedCount} 条PCBA项目数据`
      }
      
      ElMessage.success(message)
      closeImportPCBADialog()
      
      // 清除缓存，强制重新计算
      filteredDataCache.value = null
      filteredDataCacheYear.value = null
      paginatedDataCache.value = {}
      
      // 重新加载PCBA数据
      await loadPCBAData()
    } catch (error) {
      ElMessage.error('保存PCBA项目失败: ' + (error.message || '未知错误'))
    }
    
  } catch (error) {
    ElMessage.error('导入PCBA项目失败: ' + (error.message || '未知错误'))
  } finally {
    isImportingPCBA.value = false
  }
}

// ========== BOM清单导入相关方法 ==========

// 计算BOM需求用量：IF(优先级="",Qty_BOM,IF(优先级=1,Qty_BOM,IF(优先级<>1,0)))
const calculateBOMRequiredQty = (row) => {
  const priority = row['优先级Priority']
  const qtyBom = row['Qty_BOM']
  
  let result
  if (priority === '' || priority === null || priority === undefined) {
    result = qtyBom
  } else if (String(priority).trim() === '1') {
    result = qtyBom
  } else {
    result = 0
  }
  
  // 如果结果是数字，保留两位小数（四舍五入）
  if (result !== '' && result !== null && result !== undefined) {
    const num = parseFloat(result)
    if (!isNaN(num)) {
      return formatTwoDecimals(num)
    }
  }
  return result || ''
}

// 打开BOM清单导入弹窗
const openBOMDialog = () => {
  // 初始化10行空数据
  importBOMTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    importBOMColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    importBOMTableData.value.push(newRow)
  }
  importBOMDialogVisible.value = true
  importBOMEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importBOMSelectedCell.value = { rowIndex: 0, colIndex: 0 }
}

// 关闭BOM清单导入弹窗
const closeImportBOMDialog = () => {
  importBOMDialogVisible.value = false
  importBOMTableData.value = []
}

// BOM清单编辑功能
const startImportBOMEdit = (rowIndex, colIndex, prop) => {
  importBOMEditingCell.value = { rowIndex, colIndex }
  importBOMSelectedCell.value = { rowIndex, colIndex }
  importBOMCurrentCell.value = prop
  nextTick(() => {
    if (importBOMCellInput.value && importBOMCellInput.value.length > 0) {
      importBOMCellInput.value[0].focus()
      importBOMCellInput.value[0].select()
    }
  })
}

const stopImportBOMEdit = () => {
  // 编辑结束时保存历史记录
  saveImportBOMHistory()
  importBOMEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const moveToImportBOMNextCell = (rowIndex, colIndex, isEnter) => {
  stopImportBOMEdit()
  let nextRow = rowIndex
  let nextCol = colIndex + 1
  
  if (nextCol >= importBOMColumns.length) {
    nextCol = 0
    nextRow = rowIndex + 1
    if (nextRow >= importBOMTableData.value.length) {
      const newRow = {}
      importBOMColumns.forEach(col => {
        newRow[col.prop] = ''
      })
      importBOMTableData.value.push(newRow)
    }
  }
  
  nextTick(() => {
    startImportBOMEdit(nextRow, nextCol, importBOMColumns[nextCol].prop)
  })
}

const moveToImportBOMCell = (rowIndex, colIndex) => {
  if (rowIndex < 0 || rowIndex >= importBOMTableData.value.length) return
  if (colIndex < 0 || colIndex >= importBOMColumns.length) return
  
  stopImportBOMEdit()
  nextTick(() => {
    startImportBOMEdit(rowIndex, colIndex, importBOMColumns[colIndex].prop)
  })
}

const handleImportBOMCellKeyDown = (event, rowIndex, colIndex) => {
  // 处理键盘事件
}

// 导入BOM清单 - 保存历史记录
const saveImportBOMHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(importBOMTableData.value))
  importBOMUndoStack.value.push(snapshot)
  if (importBOMUndoStack.value.length > maxHistorySize) {
    importBOMUndoStack.value.shift()
  }
  importBOMRedoStack.value = []
}

// 导入BOM清单 - 撤销
const undoImportBOM = () => {
  if (importBOMUndoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(importBOMTableData.value))
  importBOMRedoStack.value.push(currentSnapshot)
  const previousSnapshot = importBOMUndoStack.value.pop()
  importBOMTableData.value = JSON.parse(JSON.stringify(previousSnapshot))
  ElMessage.success('已撤销')
}

// 导入BOM清单 - 重做
const redoImportBOM = () => {
  if (importBOMRedoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(importBOMTableData.value))
  importBOMUndoStack.value.push(currentSnapshot)
  const nextSnapshot = importBOMRedoStack.value.pop()
  importBOMTableData.value = JSON.parse(JSON.stringify(nextSnapshot))
  ElMessage.success('已重做')
}

const handleImportBOMPaste = async (event) => {
  // 粘贴前保存历史记录
  saveImportBOMHistory()
  
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  
  if (!text) return
  
  const lines = text.split('\n')
  if (lines.length > 0 && lines[lines.length - 1].trim() === '') {
    lines.pop()
  }
  
  if (lines.length === 0) return
  
  const startRow = importBOMSelectedCell.value.rowIndex
  const startCol = importBOMSelectedCell.value.colIndex
  
  let maxCols = 0
  lines.forEach(line => {
    const cells = line.split('\t')
    if (cells.length > maxCols) {
      maxCols = cells.length
    }
  })
  
  const requiredRows = startRow + lines.length
  while (importBOMTableData.value.length < requiredRows) {
    const newRow = {}
    importBOMColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    importBOMTableData.value.push(newRow)
  }
  
  lines.forEach((line, lineIndex) => {
    const cells = line.split('\t')
    const rowIndex = startRow + lineIndex
    
    if (rowIndex >= 0 && rowIndex < importBOMTableData.value.length) {
      cells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        
        if (colIndex >= 0 && colIndex < importBOMColumns.length) {
          importBOMTableData.value[rowIndex][importBOMColumns[colIndex].prop] = cell.trim()
        }
      })
    }
  })
  
  const nonEmptyLines = lines.filter(line => line.trim() !== '').length
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行 × ${maxCols} 列数据`)
}

const handleImportBOMKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    undoImportBOM()
    return
  }
  
  // Ctrl+C 复制
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = importBOMTableData.value[importBOMSelectedCell.value.rowIndex]
    if (row && importBOMColumns[importBOMSelectedCell.value.colIndex]) {
      const prop = importBOMColumns[importBOMSelectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  // Delete 清空单元格
  if (event.key === 'Delete' && importBOMSelectedCell.value.rowIndex >= 0) {
    saveImportBOMHistory()
    const row = importBOMTableData.value[importBOMSelectedCell.value.rowIndex]
    if (row && importBOMColumns[importBOMSelectedCell.value.colIndex]) {
      const prop = importBOMColumns[importBOMSelectedCell.value.colIndex].prop
      row[prop] = ''
    }
  }
}

const insertImportBOMRowAbove = (rowIndex) => {
  // 插入前保存历史记录
  saveImportBOMHistory()
  
  const newRow = {}
  importBOMColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  importBOMTableData.value.splice(rowIndex, 0, newRow)
}

const deleteImportBOMRow = (rowIndex) => {
  // 删除前保存历史记录
  saveImportBOMHistory()
  
  if (importBOMTableData.value.length > 1) {
    importBOMTableData.value.splice(rowIndex, 1)
  } else {
    ElMessage.warning('至少保留一行')
  }
}

// 确认导入BOM清单
const confirmImportBOM = async () => {
  isImportingBOM.value = true
  
  try {
    // 过滤空行（项目清单名称、项目代码、BOM料号都为空的行）
    const validData = importBOMTableData.value.filter(row => {
      const projectName = (row['项目清单名称'] || '').trim()
      const projectCode = (row['项目代码'] || '').trim()
      const bomCode = (row['BOM料号'] || '').trim()
      return projectName !== '' && projectCode !== '' && bomCode !== ''
    })
    
    if (validData.length === 0) {
      ElMessage.warning('请至少填写一条有效的BOM清单数据（项目清单名称、项目代码、BOM料号必填）')
      isImportingBOM.value = false
      return
    }
    
    // 验证必填字段：项目清单名称、项目代码、BOM料号
    const invalidRows = []
    validData.forEach((row, index) => {
      const projectName = (row['项目清单名称'] || '').trim()
      const projectCode = (row['项目代码'] || '').trim()
      const bomCode = (row['BOM料号'] || '').trim()
      
      if (!projectName || !projectCode || !bomCode) {
        invalidRows.push({
          rowIndex: index + 1,
          projectName: projectName || '未填写',
          projectCode: projectCode || '未填写',
          bomCode: bomCode || '未填写'
        })
      }
    })
    
    if (invalidRows.length > 0) {
      const errorMessages = invalidRows.map(item => 
        `第 ${item.rowIndex} 行的项目清单名称"${item.projectName}"、项目代码"${item.projectCode}"或BOM料号"${item.bomCode}"为空`
      ).join('；')
      ElMessage.error(`必填字段验证失败：${errorMessages}`)
      isImportingBOM.value = false
      return
    }
    
    // 以项目清单名称+项目代码+BOM料号为唯一标识，检查重复并覆盖
    let addedCount = 0
    let updatedCount = 0
    
    validData.forEach(newRow => {
      const projectName = (newRow['项目清单名称'] || '').trim()
      const projectCode = (newRow['项目代码'] || '').trim()
      const bomCode = (newRow['BOM料号'] || '').trim()
      
      // 标记为BOM清单
      newRow.isBOM = true
      
      // 查找是否已存在相同的项目清单名称+项目代码+BOM料号
      const existingIndex = tableData.value.findIndex(row => {
        const existingProjectName = (row['项目清单名称'] || '').trim()
        const existingProjectCode = (row['项目代码'] || '').trim()
        const existingBOMCode = (row['BOM料号'] || '').trim()
        return existingProjectName === projectName && 
               existingProjectCode === projectCode && 
               existingBOMCode === bomCode && 
               row.isBOM === true
      })
      
      if (existingIndex >= 0) {
        // 如果存在，更新所有BOM相关字段
        const existingRow = tableData.value[existingIndex]
        
        // 更新所有BOM字段
        importBOMColumns.forEach(col => {
          if (newRow[col.prop] !== undefined) {
            existingRow[col.prop] = newRow[col.prop]
          }
        })
        
        // 确保标记为BOM清单
        existingRow.isBOM = true
        
        updatedCount++
      } else {
        // 如果不存在，添加新行
        tableData.value.push(newRow)
        addedCount++
      }
    })
    
    // 将前端字段名映射到后端字段名（中文 -> camelCase）
    // 按照导入弹窗的顺序（从上到下），给每条数据添加导入序号，确保顺序
    const backendData = validData.map((row, index) => ({
      factory: (row['工厂'] || '').trim(),
      process: (row['大制程'] || '').trim(),
      projectListName: (row['项目清单名称'] || '').trim(),
      projectGroup: (row['项目组'] || '').trim(),
      materialType: (row['物料类型'] || '').trim(),
      model: (row['使用机种'] || '').trim(),
      projectCode: (row['项目代码'] || '').trim(),
      processPcbaPn: (row['制程端/PCBA料号'] || '').trim(),
      pcbaEvbVersion: (row['PCBA/EVB版本'] || '').trim(),
      topPn: (row['Top_PN'] || '').trim(),
      parentPn: (row['Parent_PN'] || '').trim(),
      bomPn: (row['BOM料号'] || '').trim(),
      version: (row['版本version'] || '').trim(),
      owner: (row['Owner'] || '').trim(),
      partType: (row['Part_Type'] || '').trim(),
      description: (row['描述Description'] || '').trim(),
      qtyBom: (row['Qty_BOM'] || '').trim(),
      scrapRate: (row['报废率'] || '').trim(),
      supplier: (row['Supplier'] || '').trim(),
      remark: (row['Remark'] || '').trim(),
      alternateGroup: (row['替代组AlternateGroup'] || '').trim(),
      priority: (row['优先级Priority'] || '').trim(),
      materialPhase: (row['材料阶段MaterialPhase'] || '').trim(),
      mainAlternateGroup: (row['大替代组'] || '').trim(),
      importOrder: index + 1 // 导入序号，从1开始，按照导入弹窗的顺序
    }))
    
    // 调用后端API保存BOM清单数据
    try {
      await saveBOMData(backendData)
      
      let message = ''
      if (addedCount > 0 && updatedCount > 0) {
        message = `成功导入：新增 ${addedCount} 条，更新 ${updatedCount} 条BOM清单数据`
      } else if (addedCount > 0) {
        message = `成功导入 ${addedCount} 条BOM清单数据`
      } else if (updatedCount > 0) {
        message = `成功更新 ${updatedCount} 条BOM清单数据`
      }
      
      ElMessage.success(message)
      closeImportBOMDialog()
      
      // 清除缓存，强制重新计算
      filteredDataCache.value = null
      filteredDataCacheYear.value = null
      paginatedDataCache.value = {}
      
      // 重新加载BOM数据
      await loadBOMData()
    } catch (error) {
      ElMessage.error('保存BOM清单失败: ' + (error.message || '未知错误'))
    }
    
  } catch (error) {
    ElMessage.error('导入BOM清单失败: ' + (error.message || '未知错误'))
  } finally {
    isImportingBOM.value = false
  }
}

// 打开删除项目对话框
const openDeleteProjectDialog = () => {
  deleteProjectSelectedRows.value = []
  deleteProjectDialogVisible.value = true
}

// 关闭删除项目对话框
const closeDeleteProjectDialog = () => {
  deleteProjectDialogVisible.value = false
  deleteProjectSelectedRows.value = []
}

// 处理删除项目弹窗的选择变化
const handleDeleteProjectSelectionChange = (selection) => {
  deleteProjectSelectedRows.value = selection
}

// 确认删除项目
// 导出所有tab数据
const exportCurrentTabData = async () => {
  try {
    // 获取所有过滤后的数据（不分页）
    const allFilteredData = getFilteredData()
    
    if (allFilteredData.length === 0) {
      ElMessage.warning('没有数据可导出')
      return
    }
    
    const loading = ElLoading.service({
      lock: true,
      text: '正在导出数据，请稍候...',
      background: 'rgba(0, 0, 0, 0.7)'
    })
    
    try {
      await new Promise(resolve => setTimeout(resolve, 100))
      
      // 创建工作簿
      const workbook = XLSX.utils.book_new()
      
      // 定义所有tab的配置
      const tabConfigs = [
        {
          tabKey: 'basicData',
          tabName: '基础数据',
          getColumns: () => {
            // 基础数据tab使用 basicDataColumnsWithoutSort
            return basicDataColumnsWithoutSort.value || []
          }
        },
        {
          tabKey: planViewType.value === 'week' ? '光学投产计划-周' : '光学投产计划-月',
          tabName: planViewType.value === 'week' ? '光学投产计划-周' : '光学投产计划-月',
          getColumns: () => (planViewType.value === 'week' ? partSummaryWeekColumns.value : partSummaryMonthColumns.value) || []
        }
      ]
      
      // 为每个tab创建sheet
      tabConfigs.forEach(config => {
        const columns = config.getColumns()
        
        if (!columns || columns.length === 0) {
          return // 跳过没有列定义的tab
        }
        
        // 构建表头
        const headers = columns.map(col => col.label || col.prop)
        
        // 构建数据行
        const rows = allFilteredData.map((row, index) => {
          const rowData = {}
          columns.forEach(col => {
            let value = ''
            if (col.prop === '总需求') {
              // 总需求需要计算
              value = calculateTotal(row)
            } else if (col.prop === '当月过期') {
              value = aggregateOpticalExpiredWeeksCurrentMonth(row)
            } else if (col.prop && col.prop.endsWith('月')) {
              // 月份列需要聚合（当月过期已在上方单独处理）
              value = aggregateWeekToMonth(row, col.prop)
            } else if (col.prop === 'Total-26') {
              value = getOpticalTotal26(row)
            } else {
              value = row[col.prop] || ''
            }
            rowData[col.label || col.prop] = formatValue(col.prop, value)
          })
          return rowData
        })
        
        // 创建工作表
        const worksheet = XLSX.utils.json_to_sheet(rows, { header: headers })
        
        // 将sheet添加到工作簿，sheet名称使用tab名称
        XLSX.utils.book_append_sheet(workbook, worksheet, config.tabName)
      })
      
      // 生成文件名
      const year = queryYear.value || new Date().getFullYear()
      const fileName = `LPlan_全部数据_${year}_${new Date().getTime()}.xlsx`
      
      // 导出文件
      XLSX.writeFile(workbook, fileName)
      
      loading.close()
      ElMessage.success('导出成功')
    } catch (error) {
      loading.close()
      ElMessage.error('导出失败: ' + (error.message || '未知错误'))
    }
  } catch (error) {
    ElMessage.error('导出失败: ' + (error.message || '未知错误'))
  }
}

const confirmDeleteProjects = async () => {
  if (deleteProjectSelectedRows.value.length === 0) {
    ElMessage.warning('请先选择要删除的项目')
    return
  }
  
  try {
    await ElMessageBox.confirm(
      `确定要删除选中的 ${deleteProjectSelectedRows.value.length} 个项目吗？此操作将删除这些项目的所有数据，且不可恢复。`,
      '确认删除',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    
    const currentYear = queryYear.value || String(new Date().getFullYear())
    
    // 构建删除数据（删除所有年份的数据）
    const deleteProjects = deleteProjectSelectedRows.value.map(row => ({
      项目: (row['项目'] || '').trim(),
      项目号: (row['项目号'] || '').trim(),
      year: currentYear
    }))
    
    // 调用API删除
    await deleteLPlanProjectsByProject(deleteProjects)
    
    // 清除缓存，强制重新计算
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    ElMessage.success(`成功删除 ${deleteProjectSelectedRows.value.length} 个项目`)
    closeDeleteProjectDialog()
    
    // 重新查询数据，确保数据同步
    if (queryYear.value) {
      await loadYearData(queryYear.value)
      await refreshBOMIfActive()
    }
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error('删除失败: ' + (error.message || '未知错误'))
  }
}
}

// 加载指定年份的数据
const loadYearData = async (year) => {
  if (!year) return
  
  try {
    const response = await getLPlanBasicData(year)
    let data = []
    
    // 处理响应数据
    // 后端返回格式: Result.success("查询成功", { data: [...], total: ... })
    // 所以 response.data 是 { data: [...], total: ... }
    if (response) {
      if (Array.isArray(response)) {
        data = response
      } else if (response.data) {
        // response.data 可能是数组，也可能是包含 data 和 total 的对象
        if (Array.isArray(response.data)) {
          data = response.data
        } else if (response.data.data && Array.isArray(response.data.data)) {
          // 如果 response.data 是对象，取 response.data.data
          data = response.data.data
        }
      } else if (response.result) {
        data = Array.isArray(response.result) ? response.result : []
      }
    }
    
    
    // 记录查询时间（用于并发检测）
    lastQueryTime.value = new Date()
    
    // 先移除该年份的旧数据
    tableData.value = tableData.value.filter(row => {
      const rowYear = (row.year || '').toString()
      return rowYear !== year.toString() // 只保留其他年份的数据
    })
    
    // 添加新加载的数据
    data.forEach(row => {
      // 确保数据格式正确
      row.year = year.toString()
      row.isImported = true  // 从后端加载的数据都标记为已导入
      // 统一 项目/项目号（兼容后端返回 project/projectNo），便于与 PCBA 按 key 对标
      if (row['项目'] == null || row['项目'] === '') row['项目'] = row.project != null ? String(row.project).trim() : ''
      if (row['项目号'] == null || row['项目号'] === '') row['项目号'] = row.projectNo != null ? String(row.projectNo).trim() : ''
      if (!row['归类项目']) row['归类项目'] = ''
      if (!row['PM']) row['PM'] = ''
      if (!row['MC']) row['MC'] = ''
      if (!row['工厂']) row['工厂'] = ''
      if (!row['PIC']) row['PIC'] = ''
      // 直接添加，因为已经移除了该年份的所有旧数据
      tableData.value.push(row)
    })
    
    // 清除缓存，强制重新计算
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    // 强制触发响应式更新
    await nextTick()
    
  } catch (error) {
    // 404错误表示该年份没有数据，这是正常情况，不需要提示错误
    if (error.response && error.response.status === 404) {
      // 移除该年份的旧数据
      tableData.value = tableData.value.filter(row => {
        const rowYear = (row.year || '').toString()
        return rowYear !== year.toString()
      })
      // 清除缓存
      filteredDataCache.value = null
      filteredDataCacheYear.value = null
      paginatedDataCache.value = {}
    } else {
      // 其他错误才提示
      ElMessage.warning(`加载 ${year} 年数据失败: ${error.message || '未知错误'}`)
    }
  }
}

// 根据 BOM / PCBA 数据回填衍生字段：
// 1）PCBA用量：PCBA 行的「PCBA/EVB料号 + 项目」匹配 BOM 行的「BOM料号 + 使用机种」，取首次匹配到的 Qty_BOM
// 2）PCBA出现次数最大值：统计每个「PCBA/EVB料号」在 PCBA 数据集中出现的次数
// 3）库存-调整后：基于 RD 侧库存与 MFG 侧 PCBA库存、PCBA用量、PCBA出现次数最大值计算
const recomputePcbaDerivedFields = () => {
  if (!Array.isArray(tableData.value) || tableData.value.length === 0) return

  // 如果后端已经把 PCBA 衍生字段算好（例如已填充「PCBA出现次数最大值」或「库存-调整后」），则直接使用后端结果，不再在前端重复全量计算
  const hasBackendDerived = tableData.value.some(row => {
    if (!row || row.isPCBA !== true) return false
    const cnt = row['PCBA出现次数最大值']
    const adjustedStock = row['库存-调整后']
    return (cnt !== undefined && cnt !== null && cnt !== '') || (adjustedStock !== undefined && adjustedStock !== null && adjustedStock !== '')
  })
  if (hasBackendDerived) return
  const bomMap = new Map()   // key = BOM料号 + '||' + 使用机种, value = Qty_BOM
  const countMap = new Map()
  // 先单次遍历：同时构建 BOM 映射 & 统计 PCBA 料号出现次数
  tableData.value.forEach(row => {
    if (!row) return
    if (row.isBOM === true) {
      const bomCode = String(row['BOM料号'] ?? '').trim()
      const model = String(row['使用机种'] ?? '').trim()
      if (!bomCode || !model) return
      const key = `${bomCode}||${model}`
      if (!bomMap.has(key)) {
        bomMap.set(key, row['Qty_BOM'])
      }
    } else if (row.isPCBA === true) {
      const pn = String(row['PCBA/EVB料号'] ?? '').trim()
      if (!pn) return
      const prev = countMap.get(pn) || 0
      countMap.set(pn, prev + 1)
    }
  })
  if (bomMap.size === 0 && countMap.size === 0) return
  // 再把统计结果 & BOM 匹配结果回填到每个 PCBA 行
  tableData.value.forEach(row => {
    if (!row || row.isPCBA !== true) return
    const pn = String(row['PCBA/EVB料号'] ?? '').trim()
    const project = String(row['项目'] ?? '').trim()
    if (pn) {
      const cnt = countMap.get(pn)
      if (cnt !== undefined) {
        row['PCBA出现次数最大值'] = cnt
      }
    }
    if (pn && project) {
      const key = `${pn}||${project}`
      if (bomMap.has(key)) {
        row['PCBA用量'] = bomMap.get(key)
      }
    }

    // 计算「库存-调整后」
    const usageStr = String(row['PCBA用量'] ?? '').trim()
    const usage = usageStr ? parseFloat(usageStr.replace(/[,，]/g, '')) : NaN
    if (isNaN(usage) || usage === 0) {
      row['库存-调整后'] = ''
      return
    }
    const appearCntRaw = row['PCBA出现次数最大值']
    const appearCnt = Number(String(appearCntRaw ?? '').replace(/[,，]/g, '')) || 0
    // RD-PCBA库存：指 RD 分组下的 PCBA库存 列，即 PCBA库存2
    const rdPcbaStock = Number(String(row['PCBA库存2'] ?? '').replace(/[,，]/g, '')) || 0
    let adjusted
    if (appearCnt <= 1) {
      // RD-PCBA库存 / PCBA用量
      adjusted = rdPcbaStock / usage
    } else {
      // (RD-PCBA库存 / PCBA出现次数最大值) / PCBA用量
      adjusted = (rdPcbaStock / appearCnt) / usage
    }
    // 若结果为 0 或非数，则置空
    if (!isFinite(adjusted) || adjusted === 0) {
      row['库存-调整后'] = ''
    } else {
      row['库存-调整后'] = adjusted
    }
  })
}

// 加载PCBA数据（按当前报表年份）
const loadPCBAData = async () => {
  try {
    const year = queryYear.value ? parseInt(queryYear.value, 10) : null
    const response = await getPCBAData(year)
    let data = []
    
    if (response) {
      if (Array.isArray(response)) {
        // 直接返回数组
        data = response
      } else if (response.data) {
        // axios 原始响应：data 里再包一层 Result.data
        if (Array.isArray(response.data)) {
          data = response.data
        } else if (response.data.data && Array.isArray(response.data.data)) {
          // 形如 { code, message, data: { data: [...], total: ... } }
          data = response.data.data
        } else if (response.data.list && Array.isArray(response.data.list)) {
          // 形如 { code, message, data: { list: [...], total: ... } }
          data = response.data.list
        }
      } else if (response.list && Array.isArray(response.list)) {
        // poiRequest 已经帮忙解包 Result.data 的场景：直接是 { list: [...], total: ... }
        data = response.list
      }
    }
    
    // 移除旧的PCBA数据
    tableData.value = tableData.value.filter(row => !row.isPCBA)
    
    // 添加新的PCBA数据，并转换字段名
    data.forEach(row => {
      const newRow = {
        '项目': row.project || '',
        '项目号': row.projectNo || '',
        'PM': row.pm || '',
        'MC': row.mc || '',
        'SMT类型': row.smtType || '',
        'PCBA/EVB料号': row.pcbaEvbPn || '',
        '版本': row.version || '',
        'PCBA用量': row.pcbaUsage || '',
        'PCB料号': row.pcbPn || '',
        'PCBA库存': row.pcbaStock || '',
        'PCBA_OPO': row.pcbaOpo || '',
        'PCBA库存2': row.pcbaStock2 || '',
        'PCBA_OPO2': row.pcbaOpo2 || '',
        'PCB库存': row.pcbStock || '',
        'PCB_OPO': row.pcbOpo || '',
        // 后端已计算好的 PCBA 派生字段（如有则直接使用，避免前端全量计算）
        'PCBA出现次数最大值': row.pcbaAppearMax ?? '',
        '库存-调整后': row.adjustedStock ?? '',
        isPCBA: true
      }
      tableData.value.push(newRow)
    })
    
    // 清除缓存
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    await nextTick()
    // 加载 PCBA 后尝试根据 BOM / PCBA 数据回填衍生字段
    recomputePcbaDerivedFields()
  } catch (error) {
    if (error.response && error.response.status !== 404) {
      console.error('加载PCBA数据失败:', error)
    }
  }
}

// BOM 数据懒加载标记（避免首屏就加载 8000+ 行，按需加载）
const bomLoaded = ref(false)
const bomLoading = ref(false)

// 加载BOM数据（按当前报表年份 + BOM报表分页，从后端分页获取）
const loadBOMData = async () => {
  try {
    const year = queryYear.value ? parseInt(queryYear.value, 10) : new Date().getFullYear()
    const response = await getBOMData(year, bomReportPageNum.value, bomReportPageSize.value)
    let data = []
    let total = 0
    
    if (response) {
      if (Array.isArray(response)) {
        data = response
        total = response.length
      } else if (response.data) {
        if (Array.isArray(response.data)) {
          data = response.data
          total = response.data.length
        } else if (response.data.data && Array.isArray(response.data.data)) {
          data = response.data.data
          total = response.data.total ?? response.data.data.length
        } else if (response.data.list && Array.isArray(response.data.list)) {
          // 形如 { code, message, data: { list: [...], total: ... } }
          data = response.data.list
          total = response.data.total ?? response.data.list.length
        }
      } else if (response.list && Array.isArray(response.list)) {
        // 拦截器已解包：直接是 { list, total }
        data = response.list
        total = response.total ?? response.list.length
      }
    }
    
    if (!Array.isArray(data)) {
      data = []
    }
    
    // 移除旧的BOM数据，保留其它类型行
    const nonBomRows = tableData.value.filter(row => !row.isBOM)

    // 基于当前表中的光学投产数据，构建【项目 -> MC】映射，用于给 BOM 报表补 MC
    const projectToMcMap = {}
    nonBomRows.forEach(row => {
      const project = row['项目']
      const mc = row['MC']
      if (project && mc && !projectToMcMap[project]) {
        projectToMcMap[project] = mc
      }
    })
    
    // 将新的BOM数据一次性映射成前端行，避免对响应式数组做 8000+ 次 push
    const bomRows = data.map(row => {
      const base = {
        '工厂': row.factory || '',
        '大制程': row.process || '',
        '项目清单名称': row.projectListName || '',
        '项目组': row.projectGroup || '',
        '物料类型': row.materialType || '',
        '使用机种': row.model || '',
        '项目代码': row.projectCode || '',
        // BOM 的 MC：用【使用机种】去光学投产数据集的【项目】匹配
        'MC': projectToMcMap[row.model] || '',
        '制程端/PCBA料号': row.processPcbaPn || '',
        'PCBA/EVB版本': row.pcbaEvbVersion || '',
        'Top_PN': row.topPn || '',
        'Parent_PN': row.parentPn || '',
        'BOM料号': row.bomPn || '',
        '版本version': row.version || '',
        'Owner': row.owner || '',
        'Part_Type': row.partType || '',
        '描述Description': row.description || '',
        'Qty_BOM': row.qtyBom || '',
        '报废率': row.scrapRate || '',
        'Supplier': row.supplier || '',
        'Remark': row.remark || '',
        '替代组AlternateGroup': row.alternateGroup || '',
        '优先级Priority': row.priority || '',
        '材料阶段MaterialPhase': row.materialPhase || '',
        '大替代组': row.mainAlternateGroup || '',
        // 如果后端已经算好了需求用量（如字段名为 requiredQty），则直接带过来，前端只在缺失时再兜底计算
        '需求用量': row.requiredQty ?? '',
        isBOM: true
      }

      // 同步后端返回的 12 个月份列（Jan-26, Feb-26, ...），便于 BOM 报表直接使用 row['Jan-26']
      const yearStr = (queryYear.value || String(new Date().getFullYear())).toString()
      const yy = yearStr.slice(-2)
      monthShortNames.forEach(name => {
        const key = `${name}-${yy}`
        if (Object.prototype.hasOwnProperty.call(row, key)) {
          base[key] = row[key]
        }
      })

      // 同步后端返回的 48 周期列（yyyy/M/d 锚点），便于 BOM 报表-周按周键取值
      const allWeekKeys = anchorKeysForYear(resolveLplanYear(queryYear.value))
      allWeekKeys.forEach(weekKey => {
        if (Object.prototype.hasOwnProperty.call(row, weekKey)) {
          base[weekKey] = row[weekKey]
        }
      })

      return base
    })
    
    // 单次赋值替换 tableData，减少响应式开销
    tableData.value = nonBomRows.concat(bomRows)
    // 使用后端返回的 total 作为 BOM 报表总条数
    bomReportTotal.value = total
    
    // 清除缓存
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    await nextTick()
    // 加载 BOM 后尝试根据 BOM / PCBA 数据回填衍生字段
    recomputePcbaDerivedFields()
  } catch (error) {
    if (error.response && error.response.status !== 404) {
      console.error('加载BOM数据失败:', error)
    }
  }
}

// 按需确保 BOM 已加载（首次点 BOM 报表时按当前年份查询；刷新时由 refreshBOMIfActive 先清 bomLoaded 再调用）
const ensureBOMLoaded = async () => {
  if (bomLoaded.value || bomLoading.value) return
  bomLoading.value = true
  try {
    await loadBOMData()
    bomLoaded.value = true
  } finally {
    bomLoading.value = false
  }
}

// 刷新 BOM 数据（用于刷新按钮或保存后刷新：按当前年份重新查，并强制重载）
const refreshBOMIfActive = async () => {
  if (activeTab.value !== 'bomReport') return
  bomLoaded.value = false
  await ensureBOMLoaded()
}

// 添加筛选条件
const addFilterCondition = () => {
  filterConditions.value.push({ column: '', keyword: '' })
  // 清除缓存，触发重新筛选
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

// 删除筛选条件
const removeFilterCondition = (index) => {
  if (filterConditions.value.length > 1) {
    filterConditions.value.splice(index, 1)
    // 清除缓存，触发重新筛选
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
  }
}

// 为tab标签页添加背景色class
const setupTabColors = () => {
  nextTick(() => {
    const tabMap = {
      'baseLink': 'tab-base-link',
      'basicData': 'tab-basic-data',
      'pcbaData': 'tab-pcba-data',
      'bomData': 'tab-bom-data',
      'bomReport': 'tab-bom-data',
      'opticalPlan': 'tab-optical-plan',
      'pcbaPlan': 'tab-pcba-plan',
      'pcbaPlanRaw': 'tab-pcba-plan',
      'pcbaCumulativeDiff': 'tab-pcba-plan'
    }
    
    Object.keys(tabMap).forEach(tabName => {
      const tabItems = document.querySelectorAll(`.lplan-tabs .el-tabs__item[aria-controls*="${tabName}"]`)
      tabItems.forEach(item => {
        item.classList.add(tabMap[tabName])
      })
    })
  })
}

// 监听筛选条件变化，清除缓存
watch([filterConditions, activeTab], () => {
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
  if (activeTab.value !== previousTab) {
    headerFilterState.value = {}
  }
  // tab切换时重新设置tab标签页背景色
  setupTabColors()
}, { deep: true })

// 打开基础数据页面在新标签页
const openBaseInNewTab = (e) => {
  if (e) {
    e.preventDefault()
    e.stopPropagation()
  }
  // 构建正确的URL：直接使用路径，去掉/#部分
  const basePath = window.location.pathname.split('/lplan')[0] || ''
  const baseUrl = `${window.location.origin}${basePath}/lplan?module=base`
  window.open(baseUrl, '_blank')
  // 阻止切换到该tab
  nextTick(() => {
    if (activeTab.value === 'baseLink') {
      activeTab.value = previousTab || 'opticalPlan'
    }
  })
}

// 处理tab点击事件（仅拦截基础数据链接，避免误切换）
let previousTab = 'opticalPlan'
const handleTabClick = (tab) => {
  // Element Plus 这里传入的是 pane 实例，name/paneName 等属性都有可能存在
  const tabName = tab?.name || tab?.paneName
  if (tabName === 'baseLink') {
    // 打开新标签页到基础数据页面
    const basePath = window.location.pathname.split('/lplan')[0] || ''
    const baseUrl = `${window.location.origin}${basePath}/lplan?module=base`
    window.open(baseUrl, '_blank')
    // 阻止切换到该tab，恢复到之前的tab
    nextTick(() => {
      activeTab.value = previousTab
    })
  } else {
    // 保存当前tab作为previousTab
    previousTab = tabName || 'opticalPlan'
  }
}

// 监听 tab 切换，重置筛选条件 & 首次进入 BOM 报表时按当前年份加载 BOM
watch(activeTab, async (newTab, oldTab) => {
  if (newTab !== oldTab && newTab !== 'baseLink') {
    filterConditions.value = [{ column: '', keyword: '' }]
    headerFilterState.value = {}
    sortRules.value = []
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
  }
  if (newTab === 'bomReport' && newTab !== oldTab) {
    await ensureBOMLoaded()
  }
})

// 年份切换时，清空 BOM 已加载标记，并在当前处于 BOM 报表时自动按新年份重新加载
watch(queryYear, async (newYear, oldYear) => {
  if (newYear !== oldYear) {
    bomLoaded.value = false
    // 移除旧的 BOM 行，避免不同年份数据混在一起
    tableData.value = tableData.value.filter(row => !row.isBOM)
    if (activeTab.value === 'bomReport') {
      await ensureBOMLoaded()
    }
  }
})

/** 与需求计划顶部「清除筛选」一致：工具栏多列关键字 + 表头勾选筛选 + 排序 */
const clearAllLplanFilters = () => {
  filterConditions.value = [{ column: '', keyword: '' }]
  headerFilterState.value = {}
  sortRules.value = []
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
  basicDataPageNum.value = 1
  partSummaryWeekPageNum.value = 1
  partSummaryMonthPageNum.value = 1
  pcbaDataPageNum.value = 1
  pcbaDataRawPageNum.value = 1
  bomDataPageNum.value = 1
  bomReportPageNum.value = 1
  ElMessage.success('已清除所有筛选')
}

/** 按当前年份重新拉取数据（与需求计划「查询」一致） */
const handleQueryClick = async () => {
  const year = queryYear.value
  if (!year) {
    ElMessage.warning('请先选择年份')
    return
  }
  const loading = ElLoading.service({
    lock: true,
    text: '查询中...',
    background: 'rgba(0, 0, 0, 0.6)'
  })
  try {
    basicDataPageNum.value = 1
    partSummaryWeekPageNum.value = 1
    partSummaryMonthPageNum.value = 1
    pcbaDataPageNum.value = 1
    pcbaDataRawPageNum.value = 1
    bomDataPageNum.value = 1
    bomReportPageNum.value = 1
    await generateColumns()
    await loadYearData(year)
    await loadYearData(String(Number(year) + 1))
    await loadPCBAData()
    previousYear.value = year
    await refreshBOMIfActive()
    ElMessage.success('查询完成')
  } catch (e) {
    ElMessage.error('查询失败: ' + (e?.message || '未知错误'))
  } finally {
    loading.close()
  }
}

const triggerQuery = async () => {
  await handleQueryClick()
}

const triggerExport = async () => {
  await exportCurrentTabData()
}

const setMergedActiveTab = (tab) => {
  if (!tab) return
  activeTab.value = tab
}

const setMergedYear = (year) => {
  if (year == null || year === '') return
  queryYear.value = String(year)
}

defineExpose({
  triggerQuery,
  triggerExport,
  triggerEdit: openAddDataDialog,
  setMergedActiveTab,
  setMergedYear
})

onMounted(async () => {
  const loading = ElLoading.service({
    lock: true,
    text: '正在初始化，请稍候...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    const now = new Date()
    const currentYear = now.getFullYear()
    
    queryYear.value = String(currentYear)
    previousYear.value = String(currentYear) // 初始化时设置previousYear
    
    // 生成固定的表头
    await generateColumns()
    
    // 加载当前年份的数据
    await loadYearData(String(currentYear))
    // 加载下一年数据（供 PCBA 投产计划最后两列显示下一年第 1、2 周）
    await loadYearData(String(currentYear + 1))
    
    // 加载PCBA数据（BOM 改为按需懒加载）
    await loadPCBAData()
    
    // 设置tab标签页背景色
    setupTabColors()
    
      loading.close()
  } catch (error) {
    loading.close()
    ElMessage.error('初始化失败')
  }
})
</script>

<style scoped>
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

/* 年份后的 [月][周] 按钮组，黏在一起，选中变色 */
.optical-plan-type-btns {
  margin-left: 8px;
  vertical-align: middle;
}
.optical-plan-type-btns .el-button {
  margin-left: -1px; /* 贴紧无缝隙 */
}
.optical-plan-type-btns .el-button:first-child {
  margin-left: 0;
  border-top-right-radius: 0;
  border-bottom-right-radius: 0;
}
.optical-plan-type-btns .el-button:last-child {
  border-top-left-radius: 0;
  border-bottom-left-radius: 0;
}

.filter-sort-wrapper {
  display: flex;
  align-items: flex-start;
  gap: 50px;
  flex: 1;
  min-width: 0;
  margin-left: 34px; /* 与 toolbar-content gap 16px 合计 = 50px，年份与筛选间隔 50px */
}

.filter-section {
  min-width: 400px;
  padding: 0 80px 0 0;
}

.sort-section {
  flex: 0 1 auto;
  min-width: 0;
}

.sort-conditions {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.sort-item {
  display: flex;
  align-items: center;
  gap: 2px;
}

.sort-none-tip {
  font-size: 12px;
  color: #909399;
  margin-right: 6px;
}

.sort-order-label {
  font-size: 12px;
  color: #606266;
  margin-right: 4px;
  min-width: 48px;
}

.sort-order-btns {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 0;
  margin-left: 4px;
  line-height: 0;
}

.sort-order-btns .sort-order-btn {
  margin: 0;
  width: 20px;
  height: 12px;
  min-width: 20px;
  min-height: 12px;
  padding: 0;
  border-radius: 2px;
}

.sort-order-btns .sort-order-btn .el-icon {
  font-size: 9px;
}

.sort-order-btns .el-button + .el-button {
  margin-left: 0;
}

.filter-conditions {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.filter-item {
  display: flex;
  align-items: center;
  gap: 2px;
}

.toolbar-section {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-shrink: 0;
}

.toolbar-divider {
  color: rgba(0, 0, 0, 0.1);
  font-size: 14px;
  padding: 0 8px;
  flex-shrink: 0;
}

.toolbar-buttons-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-left: auto;
}

.query-trigger-btn {
  flex-shrink: 0;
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

.lplan-tabs {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: transparent;
}

.lplan-tabs :deep(.el-tabs__header) {
  margin: 0;
  padding: 8px 16px 8px 16px;
  background: transparent;
  border-bottom: none;
}

.lplan-tabs :deep(.el-tabs__nav-wrap::after) {
  display: none;
}

.lplan-tabs :deep(.el-tabs__nav) {
  padding: 0;
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
}

.lplan-tabs :deep(.el-tabs__item) {
  padding: 8px 8px !important;
  height: auto;
  min-height: 36px;
  line-height: 20px;
  font-size: 13px;
  font-weight: 500;
  color: #606266;
  border: none;
  border-radius: 8px;
  margin-right: 2px;
  background-color: rgba(0, 0, 0, 0.02);
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);
  position: relative;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.05);
  text-align: center !important;
  display: inline-flex !important;
  align-items: center !important;
  justify-content: center !important;
  flex: 0 0 auto !important;
  width: max-content !important;
  min-width: fit-content;
  max-width: none;
}

/* Tab 间距：基础数据|大|光学周|小|光学月|大|PCBA投产计划（按 name 指定，避免 DOM 顺序影响） */
.lplan-tabs :deep(.el-tabs__item[aria-controls*="baseLink"]) {
  margin-right: 30px;  /* 基础数据 后 大间隔 */
}
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryWeek"]) {
  margin-right: 2px;  /* 光学投产计划-周 后 小间隔 */
}
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryMonth"]) {
  margin-right: 30px;  /* 光学投产计划-月 后 大间隔 */
}
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaPlan"]) {
  margin-right: 0;     /* PCBA投产计划 后 无 */
}

.lplan-tabs :deep(.el-tabs__item:first-child) {
  text-align: center !important;
  display: flex !important;
  align-items: center !important;
  justify-content: center !important;
  padding-left: 4px !important;
  padding-right: 4px !important;
}

.lplan-tabs :deep(.el-tabs__item:last-child) {
  text-align: center !important;
  display: flex !important;
  align-items: center !important;
  justify-content: center !important;
  padding-left: 8px !important;
  padding-right: 8px !important;
  /* margin-right 由 nth-child 规则控制 */
}

.lplan-tabs :deep(.el-tabs__item > *) {
  text-align: center !important;
  width: auto;
  display: flex !important;
  align-items: center !important;
  justify-content: center !important;
}

.lplan-tabs :deep(.el-tabs__item span) {
  text-align: center !important;
  display: inline-block !important;
  width: auto !important;
  white-space: nowrap;
}

/* 基础数据 tab - 背景与其他 tab 一致，文字保持链接蓝色、悬停下划线 */
.lplan-tabs :deep(.el-tabs__item.tab-base-link),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="baseLink"]) {
  background-color: rgba(0, 0, 0, 0.02) !important;
  color: #409EFF !important;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.05) !important;
  font-weight: 500;
}

.lplan-tabs :deep(.el-tabs__item.tab-base-link:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="baseLink"]:hover) {
  background-color: rgba(0, 0, 0, 0.05) !important;
  color: #66b1ff !important;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08) !important;
  transform: translateY(-1px);
}

.lplan-tabs :deep(.el-tabs__item.tab-base-link:hover span),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="baseLink"]:hover span) {
  text-decoration: underline;
}

.lplan-tabs :deep(.el-tabs__item.tab-base-link.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="baseLink"].is-active) {
  background-color: rgba(0, 0, 0, 0.06) !important;
  color: #409EFF !important;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6) !important;
  font-weight: 500;
  transform: translateY(-2px);
}

/* 其他 tab - 基础数据（basicData）仅背景色不同 */
.lplan-tabs :deep(.el-tabs__item.tab-basic-data),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="basicData"]) {
  background-color: rgba(248, 250, 252, 0.6);
}

.lplan-tabs :deep(.el-tabs__item.tab-basic-data:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="basicData"]:hover) {
  background-color: rgba(248, 250, 252, 0.9);
  color: #409EFF;
  transform: translateY(-1px);
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08);
}

.lplan-tabs :deep(.el-tabs__item.tab-basic-data.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="basicData"].is-active) {
  background-color: #F8FAFC;
  color: #409EFF;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6);
  z-index: 1;
  transform: translateY(-2px);
}

/* 光学投产计划 tab（月/周由按钮切换，仅一个 tab） */
.lplan-tabs :deep(.el-tabs__item.tab-optical-plan),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="opticalPlan"]) {
  background-color: rgba(250, 252, 250, 0.6);
}

.lplan-tabs :deep(.el-tabs__item.tab-optical-plan:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="opticalPlan"]:hover) {
  background-color: rgba(250, 252, 250, 0.9);
  color: #409EFF;
  transform: translateY(-1px);
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08);
}

.lplan-tabs :deep(.el-tabs__item.tab-optical-plan.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="opticalPlan"].is-active) {
  background-color: #FAFCFA;
  color: #409EFF;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6);
  z-index: 1;
  transform: translateY(-2px);
}

/* PCBA投产计划 tab - 仅背景色不同 */
.lplan-tabs :deep(.el-tabs__item.tab-pcba-plan),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaPlan"]) {
  background-color: rgba(250, 252, 255, 0.6);
}

.lplan-tabs :deep(.el-tabs__item.tab-pcba-plan:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaPlan"]:hover) {
  background-color: rgba(250, 252, 255, 0.9);
  color: #409EFF;
  transform: translateY(-1px);
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08);
}

.lplan-tabs :deep(.el-tabs__item.tab-pcba-plan.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaPlan"].is-active) {
  background-color: #FAFCFF;
  color: #409EFF;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6);
  z-index: 1;
  transform: translateY(-2px);
}

/* PCBA项目基础数据tab - 仅背景色不同 */
.lplan-tabs :deep(.el-tabs__item.tab-pcba-data),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaData"]) {
  background-color: rgba(250, 252, 255, 0.6);
}

.lplan-tabs :deep(.el-tabs__item.tab-pcba-data:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaData"]:hover) {
  background-color: rgba(250, 252, 255, 0.9);
  color: #409EFF;
  transform: translateY(-1px);
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08);
}

.lplan-tabs :deep(.el-tabs__item.tab-pcba-data.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaData"].is-active) {
  background-color: #FAFCFF;
  color: #409EFF;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6);
  z-index: 1;
  transform: translateY(-2px);
}

/* BOM清单基础数据tab - 仅背景色不同 */
.lplan-tabs :deep(.el-tabs__item.tab-bom-data),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="bomData"]) {
  background-color: rgba(255, 252, 250, 0.6);
}

.lplan-tabs :deep(.el-tabs__item.tab-bom-data:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="bomData"]:hover) {
  background-color: rgba(255, 252, 250, 0.9);
  color: #409EFF;
  transform: translateY(-1px);
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08);
}

.lplan-tabs :deep(.el-tabs__item.tab-bom-data.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="bomData"].is-active) {
  background-color: #FFFCFA;
  color: #409EFF;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6);
  z-index: 1;
  transform: translateY(-2px);
}

.lplan-tabs :deep(.el-tabs__active-bar) {
  display: none; /* Mac风格不使用底部指示条 */
}

.lplan-tabs :deep(.el-tabs__content) {
  flex: 1;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  padding: 0;
  background: transparent;
}

.lplan-tabs :deep(.el-tab-pane) {
  flex: 1;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

/* 基础数据 - 非常浅的蓝色 */
.lplan-tabs :deep(.el-tab-pane[name="basicData"]) {
  background: #F8FAFC;
}

/* 料号-汇总-周 - 非常浅的绿色 */
/* 光学投产计划（月/周同一 tab） */
.lplan-tabs :deep(.el-tab-pane[name="opticalPlan"]) {
  background: #FAFCFA;
}

/* PCBA投产计划 - 非常浅的蓝色 */
.lplan-tabs :deep(.el-tab-pane[name="pcbaPlan"]) {
  background: #FAFCFF;
}

.lplan-tabs :deep(.el-tab-pane[name="pcbaPlanRaw"]) {
  background: #FAFCFF;
}

.lplan-tabs :deep(.el-tab-pane[name="pcbaCumulativeDiff"]) {
  background: #FAFCFF;
}

/* BOM报表 - 与 base 上 BOM 清单风格一致 */
.lplan-tabs :deep(.el-tab-pane[name="bomReport"]) {
  background: #FFFCFA;
}

.table-container {
  flex: 1;
  padding: 0px 16px 16px 16px;
  overflow: auto;
  width: 100%;
  display: flex;
  flex-direction: column;
  /* 布局/绘制隔离，切换 tab 时减少对其它表格的重排重绘 */
  contain: layout paint;
}

/* 基础数据表格容器背景 */
.table-container[data-tab="basicData"] {
  background-color: #F8FAFC;
}

/* 料号-汇总-周表格容器背景 */
.table-container[data-tab="partSummaryWeek"] {
  background-color: #FAFCFA;
}

/* 料号-汇总-月表格容器背景 */
.table-container[data-tab="partSummaryMonth"] {
  background-color: #FCFAFD;
}

/* PCBA投产计划表格容器背景 */
.table-container[data-tab="pcbaPlan"] {
  background-color: #FAFCFF;
}

.table-container[data-tab="pcbaPlanRaw"] {
  background-color: #FAFCFF;
}

.table-container[data-tab="pcbaCumulativeDiff"] {
  background-color: #FAFCFF;
}

/* PCBA 月表「本月」列及已过期月列：强制置灰（表头为 2 月等，表示当月已过期周统计） */
.table-pcba-plan :deep(.el-table__header-wrapper th.expired-header),
.table-pcba-plan :deep(thead th.expired-header) {
  background: #d3d3d3 !important;
  background-color: #d3d3d3 !important;
  color: #888888 !important;
}
.table-pcba-plan :deep(.el-table__header-wrapper th.expired-header .cell),
.table-pcba-plan :deep(thead th.expired-header .cell) {
  color: #888888 !important;
}
/* PCBA 一级表头 MFG / RD */
.table-pcba-plan :deep(th.pcba-group-header) {
  background: #e8eef2 !important;
  background-color: #e8eef2 !important;
  font-weight: 600;
  color: #303133;
  padding: 4px 10px !important;
}
.table-pcba-plan :deep(th.pcba-group-header .cell),
.table-pcba-plan :deep(thead th .cell) {
  padding: 2px 4px !important;
  line-height: 1.3 !important;
}
.table-pcba-plan :deep(.el-table__body-wrapper td.expired-cell),
.table-pcba-plan :deep(tbody td.expired-cell) {
  background-color: #e8e8e8 !important;
  color: #888888 !important;
}

:deep(.el-table) {
  background: #ffffff;
  border-radius: 4px;
  overflow: hidden;
  border: 1px solid #e4e7ed;
}

/* 基础数据表格 - 非常浅的蓝色背景 */
:deep(.table-basic-data) {
  background: #FBFCFE !important;
}

:deep(.table-basic-data .el-table__body-wrapper) {
  background: #FBFCFE !important;
}

:deep(.table-basic-data .el-table__body tr) {
  background: #FBFCFE !important;
}

:deep(.table-basic-data .el-table__body tr:hover) {
  background: #F5F8FC !important;
}

/* 料号-汇总-周表格 - 非常浅的绿色背景 */
:deep(.table-part-summary-week) {
  background: #FCFEFC !important;
}

:deep(.table-part-summary-week .el-table__body-wrapper) {
  background: #FCFEFC !important;
}

:deep(.table-part-summary-week .el-table__body tr) {
  background: #FCFEFC !important;
}

:deep(.table-part-summary-week .el-table__body tr:hover) {
  background: #F7FCF9 !important;
}

/* 料号-汇总-月表格 - 非常浅的紫色背景 */
:deep(.table-part-summary-month) {
  background: #FEFCFE !important;
}

:deep(.table-part-summary-month .el-table__body-wrapper) {
  background: #FEFCFE !important;
}

:deep(.table-part-summary-month .el-table__body tr) {
  background: #FEFCFE !important;
}

:deep(.table-part-summary-month .el-table__body tr:hover) {
  background: #FBF8FC !important;
}

:deep(.el-table__header-wrapper) {
  background: #FFFEFE !important;
}

:deep(.table-part-model-month .el-table__body-wrapper) {
  background: #FFFEFE !important;
}

:deep(.table-part-model-month .el-table__body tr) {
  background: #FFFEFE !important;
}

:deep(.table-part-model-month .el-table__body tr:hover) {
  background: #FFFCFC !important;
}

:deep(.el-table th) {
  user-select: none;
  background: #B7DEE8;
  border-bottom: 1px solid #e8eaed !important;
  border-right: 1px solid #e8eaed !important;
  padding: 4px 10px !important;
}

:deep(.el-table th:first-child) {
  border-left: none;
}

:deep(.el-table th:last-child) {
  border-right: none;
}

:deep(.el-table th .cell) {
  padding: 0;
  line-height: 1.4;
  font-weight: 500;
  font-size: 12px;
  white-space: normal !important;
  word-break: break-word !important;
  color: #333333 !important;
}

/* 过期表头样式 - 必须在默认样式之后，确保优先级 */
:deep(.el-table th.expired-header) {
  background: #d3d3d3 !important;
  background-color: #d3d3d3 !important;
}

:deep(.el-table th.expired-header .cell) {
  color: #888888 !important;
}

/* 过期周期的置灰样式 - 使用最高优先级覆盖默认样式 */
:deep(.el-table .el-table__header-wrapper th.expired-header),
:deep(.el-table thead th.expired-header),
:deep(.el-table th.expired-header) {
  background: #d3d3d3 !important;
  background-color: #d3d3d3 !important;
  color: #888888 !important;
}

:deep(.el-table .el-table__header-wrapper th.expired-header .cell),
:deep(.el-table thead th.expired-header .cell),
:deep(.el-table th.expired-header .cell) {
  color: #888888 !important;
}

:deep(.el-table .el-table__body-wrapper td.expired-cell),
:deep(.el-table tbody td.expired-cell),
:deep(.el-table td.expired-cell),
:deep(.el-table .el-table__body td.expired-cell) {
  background-color: #e8e8e8 !important;
  background: #e8e8e8 !important;
  color: #888888 !important;
}

:deep(.el-table .el-table__body-wrapper tr:hover td.expired-cell),
:deep(.el-table tbody tr:hover td.expired-cell) {
  background-color: #dcdcdc !important;
  background: #dcdcdc !important;
}

:deep(.el-table .el-table__body-wrapper tr:nth-child(even) td.expired-cell),
:deep(.el-table tbody tr:nth-child(even) td.expired-cell) {
  background-color: #e0e0e0 !important;
  background: #e0e0e0 !important;
}

:deep(.el-table .el-table__body-wrapper tr:nth-child(even):hover td.expired-cell),
:deep(.el-table tbody tr:nth-child(even):hover td.expired-cell) {
  background-color: #d3d3d3 !important;
  background: #d3d3d3 !important;
}


:deep(.el-table td) {
  padding: 6px 12px !important;
  border-bottom: 1px solid #e8eaed;
  border-right: 1px solid #e8eaed;
  transition: background-color 0.15s ease;
  height: 40px !important;
  max-height: 40px !important;
  line-height: 28px !important;
  vertical-align: middle !important;
}

:deep(.el-table .el-table__row) {
  height: 32px !important;
  max-height: 32px !important;
}

:deep(.el-table .el-table__body tr) {
  height: 40px !important;
  max-height: 40px !important;
}

:deep(.el-table .el-table__body-wrapper tr) {
  height: 40px !important;
  max-height: 40px !important;
}

:deep(.el-table .el-table__cell) {
  padding: 0 !important;
  height: 32px !important;
  max-height: 32px !important;
  line-height: 28px !important;
  vertical-align: middle !important;
}

:deep(.el-table .el-table__cell .cell) {
  height: 20px !important;
  max-height: 24px !important;
  line-height: 24px !important;
  overflow: hidden !important;
  text-overflow: ellipsis !important;
  white-space: nowrap !important;
  display: block !important;
  width: 100% !important;
  box-sizing: border-box !important;
}

:deep(.el-table[table-layout="auto"] .el-table__cell .cell) {
  height: 20px !important;
  max-height: 24px !important;
  line-height: 24px !important;
  overflow: hidden !important;
  text-overflow: ellipsis !important;
  white-space: nowrap !important;
  display: block !important;
  width: 100% !important;
  box-sizing: border-box !important;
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

:deep(.el-table .el-table__cell) {
  padding: 0;
  height: 20px !important;
  line-height: 24px !important;
}

:deep(.el-table .el-table__cell .cell) {
  height: 24px !important;
  line-height: 24px !important;
  overflow: hidden !important;
  text-overflow: ellipsis !important;
  white-space: nowrap !important;
  display: block !important;
}

/* 按钮样式优化 */
:deep(.el-button) {
  border-radius: 4px;
  font-weight: 500;
  transition: all 0.2s ease;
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

:deep(.el-button--warning) {
  background: linear-gradient(135deg, #f59e0b 0%, #f97316 100%);
  border: none;
  color: #fff;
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

/* 输入框和选择器样式 */
:deep(.el-input__wrapper) {
  border-radius: 4px;
  box-shadow: 0 0 0 1px #dcdfe6;
  transition: all 0.2s ease;
  background: #ffffff;
}

:deep(.el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px #c0c4cc;
}

:deep(.el-input.is-focus .el-input__wrapper) {
  box-shadow: 0 0 0 1px #409EFF;
}

:deep(.el-select .el-input__wrapper) {
  border-radius: 4px;
}

/* 分页样式 */
:deep(.el-pagination) {
  font-weight: 500;
  font-size: 11px !important; /* 减小字体大小 */
}

:deep(.el-pagination .el-pager) {
  margin: 0 2px !important; /* 减小组件之间的间距 */
}

:deep(.el-pagination .el-pager li) {
  border-radius: 3px;
  margin: 0 1px;
  transition: all 0.2s ease;
  min-width: 20px !important; /* 减小按钮宽度 */
  height: 20px !important; /* 减小按钮高度 */
  line-height: 20px !important;
  font-size: 11px !important; /* 减小字体大小 */
  padding: 0 4px !important; /* 减小内边距 */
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
  width: 20px !important; /* 减小按钮宽度 */
  height: 20px !important; /* 减小按钮高度 */
  line-height: 20px !important;
  font-size: 11px !important; /* 减小字体大小 */
  padding: 0 !important;
  margin: 0 2px !important; /* 减小组件之间的间距 */
}

:deep(.el-pagination .btn-prev:hover),
:deep(.el-pagination .btn-next:hover) {
  background: #f1f5f9;
}

:deep(.el-pagination) {
  display: flex !important;
  align-items: center !important;
  gap: 4px !important; /* 减小组件之间的间距 */
}

:deep(.el-pagination .el-pagination__total),
:deep(.el-pagination .el-pagination__sizes),
:deep(.el-pagination .el-pagination__jump) {
  font-size: 11px !important; /* 减小字体大小 */
  height: 20px !important; /* 减小高度 */
  line-height: 20px !important;
  display: flex !important;
  align-items: center !important; /* 垂直居中 */
  margin: 0 !important; /* 移除默认边距 */
}

:deep(.el-pagination .el-pagination__sizes) {
  margin-right: 0 !important; /* 移除右边距，使用gap控制间距 */
}

/* 分页选择框 - 固定尺寸 80px × 32px */
:deep(.el-pagination .el-select) {
  height: 32px !important; /* 设置选择框高度为32px */
  line-height: 32px !important;
  display: flex !important;
  align-items: center !important; /* 垂直居中 */
  width: 80px !important; /* 固定宽度为80px */
  min-width: 80px !important;
  max-width: 80px !important;
  box-sizing: border-box !important;
}

:deep(.el-pagination .el-select__wrapper) {
  height: 32px !important;
  width: 80px !important;
  min-width: 80px !important;
  max-width: 80px !important;
  box-sizing: border-box !important;
}

:deep(.el-pagination .el-select .el-input) {
  height: 32px !important; /* 设置输入框高度为32px */
  line-height: 32px !important;
  width: 80px !important; /* 固定宽度为80px */
  min-width: 80px !important;
  max-width: 80px !important;
  box-sizing: border-box !important;
}

:deep(.el-pagination .el-select .el-input__wrapper) {
  height: 32px !important; /* 设置输入框包装器高度为32px */
  min-height: 32px !important;
  max-height: 32px !important;
  width: 80px !important; /* 固定宽度为80px */
  min-width: 80px !important;
  max-width: 80px !important;
  padding: 0 20px 0 8px !important; /* 增加左右内边距，右侧留空间给下拉图标 */
  box-shadow: none !important;
  border: 1px solid #dcdfe6;
  border-radius: 3px;
  overflow: visible !important; /* 确保内容不被隐藏 */
  box-sizing: border-box !important;
}

:deep(.el-pagination .el-select .el-input__inner) {
  height: 32px !important; /* 设置输入框内部高度为32px */
  line-height: 32px !important;
  font-size: 11px !important; /* 减小字体大小 */
  padding: 0 !important;
  margin: 0 !important;
  width: 100% !important;
  color: #606266 !important; /* 确保文字颜色可见 */
  overflow: visible !important; /* 确保文字不被隐藏 */
  text-overflow: clip !important; /* 不截断文字 */
  white-space: nowrap !important; /* 不换行 */
  max-width: none !important; /* 不限制最大宽度 */
}

/* Element Plus 选择框选中值的显示元素 */
:deep(.el-pagination .el-select .el-select__selected-item) {
  color: #606266 !important; /* 确保文字颜色可见 */
  font-size: 11px !important;
  line-height: 32px !important; /* 设置行高为32px */
  height: 32px !important; /* 设置高度为32px */
  display: inline-block !important;
  visibility: visible !important;
  opacity: 1 !important;
}

:deep(.el-pagination .el-select .el-select__input) {
  color: #606266 !important;
  font-size: 11px !important;
  line-height: 32px !important; /* 设置行高为32px */
  height: 32px !important; /* 设置高度为32px */
}

:deep(.el-pagination .el-select .el-input__inner::placeholder) {
  color: #c0c4cc !important;
}

:deep(.el-pagination .el-select .el-input.is-focus .el-input__wrapper) {
  border-color: #409EFF !important;
}

:deep(.el-pagination .el-select .el-input__suffix) {
  height: 32px !important; /* 设置后缀图标容器高度为32px */
  line-height: 32px !important;
  top: 0 !important;
  right: 6px !important;
}

:deep(.el-pagination .el-select .el-input__suffix .el-icon) {
  font-size: 10px !important; /* 减小图标大小 */
}

/* 确保选择框选中值可见 - Element Plus 选择框的实际显示元素（静态显示选中项） */
:deep(.el-pagination .el-select .el-select__selected-item) {
  color: #606266 !important; /* 确保文字颜色可见 */
  font-size: 11px !important;
  line-height: 32px !important; /* 设置行高为32px */
  height: 32px !important; /* 设置高度为32px */
  display: inline-block !important;
  visibility: visible !important;
  opacity: 1 !important;
  max-width: none !important;
  overflow: visible !important;
  white-space: nowrap !important; /* 不换行 */
}

:deep(.el-pagination .el-select .el-select__input) {
  color: #606266 !important;
  font-size: 11px !important;
  line-height: 32px !important; /* 设置行高为32px */
  height: 32px !important; /* 设置高度为32px */
  /* width: auto !important; */
  overflow: visible !important;
}

/* 删除重复的样式定义，统一使用上面的样式 */

/* 确保输入框包装器不隐藏内容 */
:deep(.el-pagination .el-select .el-input__wrapper) {
  overflow: visible !important;
}

/* 确保输入框内部不隐藏内容 */
:deep(.el-pagination .el-select .el-input__inner) {
  min-width: 60px !important; /* 增加最小宽度 */
  max-width: none !important; /* 不限制最大宽度 */
  overflow: visible !important;
  text-overflow: clip !important;
}

:deep(.el-pagination .el-input__inner) {
  height: 20px !important; /* 减小输入框高度 */
  line-height: 20px !important;
  font-size: 11px !important; /* 减小字体大小 */
  padding: 0 4px !important; /* 减小内边距 */
}

:deep(.el-pagination .el-input) {
  height: 20px !important; /* 减小输入框高度 */
  line-height: 20px !important;
}

:deep(.el-pagination .el-input__wrapper) {
  height: 20px !important;
  min-height: 20px !important;
  padding: 0 4px !important;
  box-shadow: none !important;
  border: 1px solid #dcdfe6;
  border-radius: 3px;
}

.pagination-container {
  padding: 8px 8px; /* 减小到原来的一半 */
  display: flex;
  justify-content: flex-end;
  background: #ffffff;
  min-height: 20px; /* 减小最小高度 */
}

/* 基础数据分页栏 - 非常浅的蓝色背景 */
.pagination-container[data-tab="basicData"] {
  background-color: #F8FAFC !important;
}

/* 料号-汇总-周分页栏 - 非常浅的绿色背景 */
.pagination-container[data-tab="partSummaryWeek"] {
  background-color: #FAFCFA !important;
}

/* 料号-汇总-月分页栏 - 非常浅的紫色背景 */
.pagination-container[data-tab="partSummaryMonth"] {
  background-color: #FCFAFD !important;
}

/* 操作列图标按钮样式 - 无背景色 */
.action-icon-btn {
  color: #333 !important;
  background: transparent !important;
  border: none !important;
  padding: 4px !important;
}

.action-icon-btn:hover {
  background: transparent !important;
  color: #409EFF !important;
}

.action-icon-btn:focus {
  background: transparent !important;
}

/* 对话框样式 */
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

.dialog-header-info .cell-info {
  font-size: 12px;
  color: #909399;
  background: #f5f7fa;
  padding: 4px 8px;
  border-radius: 4px;
  border: 1px solid #dcdfe6;
}

.dialog-header-info .row-count {
  font-size: 13px;
  color: #606266;
  font-weight: 500;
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

/* 滚动条样式 */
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

/* 加载动画 */
:deep(.el-loading-mask) {
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(4px);
  -webkit-backdrop-filter: blur(4px);
}

/* 日期选择器样式 */
:deep(.el-date-editor) {
  border-radius: 8px;
}

/* 消息提示样式 */
:deep(.el-message) {
  border-radius: 12px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
}

/* Excel式表格编辑器样式 */
.excel-dialog :deep(.el-dialog__body) {
  padding: 16px;
  height: calc(90vh - 120px);
  display: flex;
  flex-direction: column;
}

.excel-editor-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: #fff;
}

.excel-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  margin-bottom: 12px;
}

.excel-toolbar .toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.excel-toolbar .toolbar-right {
  display: flex;
  align-items: center;
  gap: 16px;
}

.excel-toolbar .row-count {
  font-size: 13px;
  color: #606266;
  font-weight: 500;
}

.excel-toolbar .cell-info {
  font-size: 12px;
  color: #909399;
  background: #fff;
  padding: 4px 8px;
  border-radius: 4px;
  border: 1px solid #dcdfe6;
}

.excel-table-wrapper {
  flex: 1;
  overflow: auto;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  background: #fff;
  position: relative;
  outline: none;
  max-height: calc(90vh - 200px);
  min-height: 400px;
}

.excel-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: auto;
  font-size: 13px;
  user-select: none;
  border-top: 0.5px solid #D0D7E5;
  border-left: 0.5px solid #D0D7E5;
}

.excel-table thead {
  position: sticky;
  top: 0;
  z-index: 10;
  background: #f5f7fa;
}

.excel-table th {
  background: #f5f7fa;
  border-right: 0.5px solid #D0D7E5;
  border-bottom: 0.5px solid #D0D7E5;
  border-top: none;
  border-left: none;
  padding: 0px 4px;
  text-align: center;
  font-weight: 600;
  color: #303133;
  position: relative;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  height: 20px !important;
  line-height: 24px !important;
}

.excel-table th.action-header {
  background: #f0f2f5;
  font-weight: 600;
  color: #606266;
  text-align: center;
  min-width: 60px;
}

.excel-table th.row-header {
  background: #f0f2f5;
  font-weight: 600;
  color: #606266;
  text-align: center;
  min-width: 60px;
}

.excel-table thead th:first-child {
  border-left: 0.5px solid #D0D7E5;
}

.excel-table thead tr:first-child th {
  border-top: 0.5px solid #D0D7E5;
}

.excel-table tr {
  height: 32px !important;
  max-height: 32px !important;
}

.excel-table td {
  border-right: 0.5px solid #D0D7E5;
  border-bottom: 0.5px solid #D0D7E5;
  border-top: none;
  border-left: none;
  padding: 0;
  position: relative;
  background: #fff;
  transition: background-color 0.15s;
  height: 32px !important;
  max-height: 32px !important;
  line-height: 32px !important;
  vertical-align: middle !important;
}

.excel-table td:first-child {
  border-left: 0.5px solid #D0D7E5;
}

.excel-table td.action-cell {
  background: #f0f2f5;
  text-align: center;
  padding: 4px;
  min-width: 60px;
}

.excel-table td.row-header {
  background: #f0f2f5;
  text-align: center;
  font-weight: 500;
  color: #606266;
  min-width: 60px;
  padding: 8px 4px;
}

.row-number {
  text-align: center;
  font-weight: 500;
  display: block;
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

.excel-table td.editing {
  background: #fff !important;
  border-right: 0.5px solid #409EFF !important;
  border-bottom: 0.5px solid #409EFF !important;
  border-top: 0.5px solid #409EFF !important;
  border-left: 0.5px solid #409EFF !important;
}

.excel-table td.readonly {
  background: #f5f7fa !important;
  cursor: not-allowed;
}

.excel-table td.readonly .cell-content {
  color: #909399;
  cursor: not-allowed;
}

.excel-table tr:hover td:not(.row-header) {
  background: #f5f7fa;
}

.excel-table tr:hover td.selected,
.excel-table tr:hover td.editing {
  background: #ffe6ed !important;
}

.excel-table .cell-content {
  padding: 4px 8px;
  height: 32px !important;
  max-height: 32px !important;
  line-height: 24px !important;
  display: flex;
  align-items: center;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  cursor: cell;
  box-sizing: border-box;
}

.excel-table .cell-input {
  width: 100%;
  height: 32px !important;
  max-height: 32px !important;
  border: none;
  outline: none;
  padding: 4px 8px;
  font-size: 13px;
  font-family: inherit;
  background: transparent;
  box-sizing: border-box;
  line-height: 24px !important;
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

/* 滚动条样式 */
.excel-table-wrapper::-webkit-scrollbar {
  width: 12px;
  height: 12px;
}

.excel-table-wrapper::-webkit-scrollbar-track {
  background: #f1f1f1;
  border-radius: 6px;
}

.excel-table-wrapper::-webkit-scrollbar-thumb {
  background: #c1c1c1;
  border-radius: 6px;
  border: 2px solid #f1f1f1;
}

.excel-table-wrapper::-webkit-scrollbar-thumb:hover {
  background: #a8a8a8;
}
</style>

