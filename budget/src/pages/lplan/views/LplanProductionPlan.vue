<template>
  <div class="lplan-container">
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
        </div>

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
                    v-for="col in currentTabColumns"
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
                    v-for="col in currentTabColumns"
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
                    @click="setSortOrder(index, 'asc')">
                  </el-button>
                  <el-button
                    :type="rule.column && rule.order === 'desc' ? 'primary' : 'default'"
                    size="small"
                    :icon="ArrowDown"
                    circle
                    title="倒序"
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
          <el-button type="danger" size="small" @click="openDeleteProjectDialog">
            <el-icon><Delete /></el-icon>
            删除项目
          </el-button>
          <el-button type="success" size="small" @click="openImportProjectDialog">
            <el-icon><Upload /></el-icon>
            导入项目
          </el-button>
          <el-button type="primary" size="small" @click="openChangeDataDialog">
            <el-icon><Edit /></el-icon>
            变更数据
          </el-button>
          <el-button type="warning" size="small" @click="openYieldManageDialog">
            良率管理
          </el-button>
          <el-button type="info" size="small" @click="exportCurrentTabData" class="export-data-btn">
            <el-icon><Download /></el-icon>
            导出数据
          </el-button>
        </div>
      </div>
    </div>

    <!-- Tab：投产明细、良率 -->
    <el-tabs v-model="activeTab" @tab-change="handleTabChange">
      <el-tab-pane label="投产明细" name="detail" :key="'tab-detail'">
        <div class="table-container" data-tab="detail" v-if="activeTab === 'detail'">
          <el-table
            :key="`detail-${detailDisplay?.length || 0}-${sortTableKey}`"
            :data="detailDisplay"
            class="table-detail-data"
            border
            height="calc(100vh - 220px)"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="cellStyle"
            :span-method="detailSpanMethod"
            @selection-change="handleDetailSelectionChange"
            @header-dragend="(newWidth, _d, column) => saveColumnWidth(column?.property, newWidth)">
            <el-table-column type="selection" width="55" align="center" fixed="left"></el-table-column>
            <el-table-column type="index" label="序号" width="60" align="left" fixed="left" :index="(index) => (detailPageNum - 1) * detailPageSize + index + 1"></el-table-column>
            <el-table-column prop="PC" label="PC" :width="getDisplayColumnWidth({ prop: 'PC', label: 'PC', width: 80 })" align="left" fixed="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('PC', row.PC) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="产品组" label="产品组" :width="getDisplayColumnWidth({ prop: '产品组', label: '产品组', width: 80 })" align="left" fixed="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('产品组', row['产品组']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="PM" label="PM" :width="getDisplayColumnWidth({ prop: 'PM', label: 'PM', width: 80 })" align="left" fixed="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('PM', row.PM) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="项目名称" label="项目名称" :width="getDisplayColumnWidth({ prop: '项目名称', label: '项目名称', width: 250 })" align="left" fixed="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('项目名称', row['项目名称']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="项目代码" label="项目代码" :width="getDisplayColumnWidth({ prop: '项目代码', label: '项目代码', width: 80 })" align="left" fixed="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('项目代码', row['项目代码']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="厂区" label="厂区" :width="getDisplayColumnWidth({ prop: '厂区', label: '厂区', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('厂区', row['厂区']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="线别" label="线别" :width="getDisplayColumnWidth({ prop: '线别', label: '线别', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('线别', row['线别']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="制程" label="制程" :width="getDisplayColumnWidth({ prop: '制程', label: '制程', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('制程', row['制程']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="制程周期" label="制程周期" :width="getDisplayColumnWidth({ prop: '制程周期', label: '制程周期', width: 60 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('制程周期', row['制程周期']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="Item" label="Item" :width="getDisplayColumnWidth({ prop: 'Item', label: 'Item', width: 140 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('Item', row.Item) }}</span>
              </template>
            </el-table-column>
            <!-- 日期列：与变更数据弹窗一致，在投产明细中一并展示 -->
            <el-table-column
              v-for="date in CHANGE_DATA_DATE_LABELS"
              :key="`detail-date-${date}`"
              :prop="date"
              :label="getDateColumnDisplayLabel(date)"
              width="88"
              align="right"
              class-name="detail-date-column"
              show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(date, row[date]) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="bottom-bar" data-tab="detail">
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
            <div class="pagination-container" data-tab="detail">
              <span class="pagination-total-text" title="条=数据行；项目=按 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程 去重，1 项目对应 3 条（Plan Input/Real Input/Plan Output）">共 {{ detailTotal }} 条（{{ detailUniqueProjectCount }} 个项目）</span>
              <el-pagination
                v-model:current-page="detailPageNum"
                v-model:page-size="detailPageSize"
                :page-sizes="[30, 150, 300, 600]"
                :total="detailTotal"
                layout="sizes, prev, next, jumper"
                @size-change="handleDetailPageSizeChange"
                @current-change="handleDetailPageChange">
              </el-pagination>
            </div>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="投产汇总-周" name="summary" :key="'tab-summary'">
        <div class="table-container" data-tab="summary" v-if="activeTab === 'summary'">
          <el-table
            :key="`summary-${summaryDisplay?.length || 0}-${sortTableKey}`"
            :data="summaryDisplay"
            class="table-detail-data"
            border
            height="calc(100vh - 220px)"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="cellStyle"
            :span-method="summarySpanMethod"
            @header-dragend="(newWidth, _d, column) => saveSummaryColumnWidth(column?.property, newWidth)">
            <el-table-column type="index" label="序号" width="60" align="left" :index="(index) => index + 1"></el-table-column>
            <el-table-column prop="厂区" label="厂区" :width="getSummaryColumnWidth({ prop: '厂区', label: '厂区', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('厂区', row['厂区']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="线别" label="线别" :width="getSummaryColumnWidth({ prop: '线别', label: '线别', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('线别', row['线别']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="制程" label="制程" :width="getSummaryColumnWidth({ prop: '制程', label: '制程', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('制程', row['制程']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="Item" label="Item" :width="getSummaryColumnWidth({ prop: 'Item', label: 'Item', width: 140 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('Item', row.Item) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              v-for="date in CHANGE_DATA_DATE_LABELS"
              :key="`summary-date-${date}`"
              :prop="date"
              :label="getDateColumnDisplayLabel(date)"
              width="88"
              align="right"
              class-name="detail-date-column"
              show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(date, row[date]) }}</span>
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
            :key="`summary-monthly-${summaryMonthlyDisplay?.length || 0}-${sortTableKey}`"
            :data="summaryMonthlyDisplay"
            class="table-detail-data"
            border
            height="calc(100vh - 220px)"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="cellStyle"
            :span-method="summaryMonthlySpanMethod"
            show-summary
            :summary-method="summaryMonthlySummaryMethod"
            @header-dragend="(newWidth, _d, column) => saveSummaryMonthlyColumnWidth(column?.property, newWidth)">
            <el-table-column type="index" label="序号" width="60" align="left" :index="(index) => index + 1"></el-table-column>
            <el-table-column prop="厂区" label="厂区" :width="getSummaryMonthlyColumnWidth({ prop: '厂区', label: '厂区', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('厂区', row['厂区']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="线别" label="线别" :width="getSummaryMonthlyColumnWidth({ prop: '线别', label: '线别', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('线别', row['线别']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="项目名称" label="项目名称" :width="getSummaryMonthlyColumnWidth({ prop: '项目名称', label: '项目名称', width: 200 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('项目名称', row['项目名称']) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="制程" label="制程" :width="getSummaryMonthlyColumnWidth({ prop: '制程', label: '制程', width: 80 })" align="left" show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue('制程', row['制程']) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              v-for="date in MONTHLY_DATE_LABELS"
              :key="`summary-monthly-date-${date}`"
              :prop="date"
              :label="getMonthlyColumnDisplayLabel(date)"
              width="88"
              align="right"
              class-name="detail-date-column"
              show-overflow-tooltip>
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
      <el-tab-pane label="良率" name="yield" :key="'tab-yield'">
        <div class="table-container" data-tab="yield" v-if="activeTab === 'yield'">
          <el-table
            :key="`yield-${yieldTableData?.length || 0}-${sortTableKey}`"
            :data="yieldDisplay"
            class="table-detail-data"
            border
            height="calc(100vh - 220px)"
            table-layout="fixed"
            :show-overflow-tooltip="true"
            style="width: 100%;"
            :header-cell-style="getHeaderCellStyle"
            :cell-style="cellStyle"
            @header-dragend="(newWidth, _d, column) => saveYieldColumnWidth(column?.property, newWidth)">
            <el-table-column type="index" label="序号" width="60" align="left" :index="(index) => (yieldPageNum - 1) * yieldPageSize + index + 1"></el-table-column>
            <el-table-column
              v-for="col in YIELD_TABLE_COLUMNS"
              :key="`yield-${col.prop}`"
              :prop="col.prop"
              :label="col.label"
              :width="getYieldColumnWidth(col)"
              :align="YIELD_DATE_LABELS.includes(col.prop) ? 'right' : 'left'"
              show-overflow-tooltip>
              <template #default="{ row }">
                <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">{{ formatValue(col.prop, row[col.prop]) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="bottom-bar" data-tab="yield">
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
            <div class="pagination-container yield-pagination-right" data-tab="yield">
              <span class="pagination-total-text">共 {{ yieldTotal }} 条</span>
              <el-pagination
                v-model:current-page="yieldPageNum"
                v-model:page-size="yieldPageSize"
                :page-sizes="[30, 150, 300, 600]"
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

    <!-- 删除项目对话框 -->
    <el-dialog
      v-model="deleteProjectDialogVisible"
      title="删除项目"
      width="80%"
      :close-on-click-modal="false">
      <el-table
        class="lplan-delete-project-table"
        :data="allProjectsData"
        border
        height="400px"
        table-layout="fixed"
        @selection-change="handleDeleteProjectSelectionChange">
        <el-table-column type="selection" width="55" align="center"></el-table-column>
        <el-table-column label="PC" prop="PC" width="80" align="left"></el-table-column>
        <el-table-column label="产品组" prop="产品组" width="80" align="left"></el-table-column>
        <el-table-column label="PM" prop="PM" width="200" align="left"></el-table-column>
        <el-table-column label="项目名称" prop="项目名称" width="220" align="left"></el-table-column>
        <el-table-column label="项目代码" prop="项目代码" width="140" align="left"></el-table-column>
        <el-table-column label="厂区" prop="厂区" width="120" align="left"></el-table-column>
        <el-table-column label="线别" prop="线别" width="120" align="left"></el-table-column>
        <el-table-column label="制程" prop="制程" width="160" align="left"></el-table-column>
        <el-table-column label="制程周期" prop="制程周期" width="100" align="left"></el-table-column>
        <el-table-column label="Item" prop="Item" width="360" align="left"></el-table-column>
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

    <!-- 导入项目对话框 -->
    <el-dialog
      v-model="importProjectDialogVisible"
      width="95%"
      :close-on-click-modal="false"
      top="2vh"
      class="excel-dialog">
      <template #header>
        <div class="dialog-header-custom">
          <div class="dialog-title-with-buttons">
            <span class="dialog-title">导入项目</span>
            <div class="dialog-header-buttons">
              <el-tooltip :content="hasMergedImport ? '已合并，不可再次点击' : '将每3行合并为1行（仅可点击一次）'" placement="bottom">
                <el-button
                  type="warning"
                  class="merge-button"
                  :disabled="hasMergedImport"
                  @click="mergeImport">
                  合并
                </el-button>
              </el-tooltip>
            </div>
          </div>
          <div class="dialog-header-info">
            <span class="row-count">共 {{ importTableData?.length || 0 }} 行 × {{ importColumns?.length || 0 }} 列</span>
          </div>
        </div>
      </template>
      <div class="excel-editor-container">
        <div class="excel-table-wrapper" ref="importTableWrapper" @paste="handleImportPaste" @keydown="handleImportKeyDown">
          <table class="excel-table" cellspacing="0" cellpadding="0">
            <thead>
              <tr>
                <th class="index-header" style="width: 50px; text-align: center;">序号</th>
                <th class="action-header" style="width: 60px;">操作</th>
                <th
                  v-for="(col, index) in importColumns"
                  :key="`import-header-${col.prop}-${index}`"
                  :style="{ width: (col.width || 150) + 'px', minWidth: (col.width || 150) + 'px' }">
                  {{ col.label }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, rowIndex) in paginatedImportTableData"
                :key="`import-row-${getImportActualRowIndex(rowIndex)}`">
                <td class="index-cell" style="text-align: center; background-color: #f5f7fa;">{{ getImportActualRowIndex(rowIndex) + 1 }}</td>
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
                    'selected': importSelectedCell.rowIndex === getImportActualRowIndex(rowIndex) && importSelectedCell.colIndex === colIndex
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
          提示：复制粘贴后请先点击「合并」将每3行合并为1行，再确认导入；单击单元格编辑 | 方向键移动 | Tab/Enter 下一单元格 | Ctrl+C/V/Z 复制粘贴撤销
        </div>
      </div>

      <div class="pagination-container" style="margin-top: 20px; display: flex; justify-content: center; padding: 0 20px;">
        <el-pagination
          v-model:current-page="importPageNum"
          v-model:page-size="importPageSize"
          :page-sizes="[100, 200, 500]"
          :total="importTableData.length"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleImportPageSizeChange"
          @current-change="handleImportPageChange">
        </el-pagination>
      </div>

      <template #footer>
        <el-button @click="closeImportProjectDialog">取消</el-button>
        <el-button
          type="primary"
          @click="confirmImportProject"
          :loading="isImporting">
          {{ isImporting ? '导入中...' : '确认导入' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 良率管理对话框（删除 / 增加）-->
    <el-dialog
      v-model="yieldManageDialogVisible"
      title="良率管理"
      width="480px"
      :close-on-click-modal="false">
      <div class="yield-manage-buttons">
        <el-button type="danger" size="large" @click="confirmYieldDeleteAll">
          <el-icon><Delete /></el-icon>
          删除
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

    <!-- 良率增加（导入）对话框 -->
    <el-dialog
      v-model="yieldAddDialogVisible"
      width="95%"
      :close-on-click-modal="false"
      top="2vh"
      class="excel-dialog"
      title="良率 - 增加数据">
      <div class="excel-editor-container">
        <div class="excel-table-wrapper" ref="yieldImportTableWrapper" @paste="handleYieldImportPaste" @keydown="handleYieldImportKeyDown">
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
        <div class="excel-hint">
          <el-icon><InfoFilled /></el-icon>
          提示：单击单元格编辑 | 方向键移动 | Tab/Enter 下一单元格 | 支持从 Excel 复制粘贴
        </div>
      </div>
      <div class="pagination-container" style="margin-top: 20px; display: flex; justify-content: center; padding: 0 20px;">
        <el-pagination
          v-model:current-page="yieldImportPageNum"
          v-model:page-size="yieldImportPageSize"
          :page-sizes="[100, 200, 500]"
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

    <!-- 变更数据对话框 -->
    <el-dialog
      v-model="changeDataDialogVisible"
      width="95%"
      :close-on-click-modal="false"
      top="2vh"
      class="excel-dialog">
      <template #header>
        <div class="dialog-header-custom">
          <div class="dialog-title-with-buttons">
            <span class="dialog-title">变更数据</span>
            <el-button type="primary" size="small" @click="fillChangeDataWithDefaultData">
              默认数据
            </el-button>
            <!-- 变更数据筛选：放在“默认数据”按钮后面，只按复合主键字段筛选 -->
            <div class="change-filter-bar">
              <span class="label">筛选：</span>
              <div class="filter-conditions">
                <div
                  v-for="(filter, index) in changeFilterConditions"
                  :key="`change-filter-${index}`"
                  class="filter-item">
                  <el-select
                    v-model="filter.column"
                    size="small"
                    placeholder="选择字段"
                    style="width: 140px;"
                    clearable>
                    <el-option
                      v-for="col in changeFilterColumns"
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
                    v-if="index === changeFilterConditions.length - 1"
                    type="primary"
                    size="small"
                    :icon="Plus"
                    circle
                    style="margin-left: 8px;"
                    @click="addChangeFilterCondition">
                  </el-button>
                  <el-button
                    v-else
                    type="danger"
                    size="small"
                    :icon="Close"
                    circle
                    style="margin-left: 8px;"
                    @click="removeChangeFilterCondition(index)">
                  </el-button>
                </div>
              </div>
            </div>
          </div>
          <span class="row-count">
            当前筛选：{{ visibleChangeDataIndexes.length }} 行（总 {{ changeDataTableData?.length || 0 }} 行） × {{ changeDataColumns?.length || 0 }} 列
          </span>
        </div>
      </template>
      <div class="excel-editor-container">
        <div class="excel-table-wrapper" ref="changeDataTableWrapper" @paste="handleChangeDataPaste" @keydown="handleChangeDataKeyDown">
          <table class="excel-table" cellspacing="0" cellpadding="0">
            <thead>
              <tr>
                <th class="action-header" style="width: 60px;">操作</th>
                <th class="row-header" style="width: 60px;">序号</th>
                <th
                  v-for="(col, index) in changeDataColumns"
                  :key="`change-header-${col.prop}-${index}`"
                  :style="{ width: (col.width || 100) + 'px', minWidth: (col.width || 100) + 'px' }">
                  {{ col.label }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, rowIndex) in paginatedChangeDataTableData"
                :key="`change-row-${getChangeDataActualRowIndex(rowIndex)}`">
                <td class="action-cell">
                  <div class="row-actions">
                    <el-tooltip content="向上插入一行" placement="top">
                      <el-button type="text" size="small" :icon="ArrowUp" @click.stop="insertChangeDataRowAbove(getChangeDataActualRowIndex(rowIndex))" class="action-btn"></el-button>
                    </el-tooltip>
                    <el-tooltip content="删除这一行" placement="top">
                      <el-button type="text" size="small" :icon="Delete" @click.stop="deleteChangeDataRow(getChangeDataActualRowIndex(rowIndex))" class="action-btn delete-btn"></el-button>
                    </el-tooltip>
                  </div>
                </td>
                <td class="row-header">
                  <span class="row-number">{{ getChangeDataActualRowIndex(rowIndex) + 1 }}</span>
                </td>
                <td
                  v-for="(col, colIndex) in changeDataColumns"
                  :key="`change-cell-${getChangeDataActualRowIndex(rowIndex)}-${colIndex}`"
                  :class="{
                    'editing': changeDataEditingCell.rowIndex === getChangeDataActualRowIndex(rowIndex) && changeDataEditingCell.colIndex === colIndex,
                    'selected': changeDataSelectedCell.rowIndex === getChangeDataActualRowIndex(rowIndex) && changeDataSelectedCell.colIndex === colIndex
                  }"
                  @click="startChangeDataEdit(getChangeDataActualRowIndex(rowIndex), colIndex, col.prop)"
                  @keydown="handleChangeDataCellKeyDown($event, getChangeDataActualRowIndex(rowIndex), colIndex)">
                  <div class="cell-content" v-if="changeDataEditingCell.rowIndex !== getChangeDataActualRowIndex(rowIndex) || changeDataEditingCell.colIndex !== colIndex">
                    {{ row[col.prop] || '' }}
                  </div>
                  <input
                    v-else
                    ref="changeDataCellInput"
                    class="cell-input"
                    type="text"
                    v-model="row[col.prop]"
                    @blur="handleChangeDataCellBlur"
                    @keydown.enter.prevent="moveToNextChangeDataCell(getChangeDataActualRowIndex(rowIndex), colIndex, true)"
                    @keydown.tab.prevent="moveToNextChangeDataCell(getChangeDataActualRowIndex(rowIndex), colIndex, false)"
                    @keydown.esc="stopChangeDataEdit"
                    @keydown.arrow-up.prevent="moveToChangeDataCell(getChangeDataActualRowIndex(rowIndex) - 1, colIndex)"
                    @keydown.arrow-down.prevent="moveToChangeDataCell(getChangeDataActualRowIndex(rowIndex) + 1, colIndex)"
                    @keydown.arrow-left.prevent="moveToChangeDataCell(getChangeDataActualRowIndex(rowIndex), colIndex - 1)"
                    @keydown.arrow-right.prevent="moveToChangeDataCell(getChangeDataActualRowIndex(rowIndex), colIndex + 1)"
                  />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="excel-hint">
          <el-icon><InfoFilled /></el-icon>
          提示:单击单元格编辑 | 方向键移动 | Tab/Enter 下一单元格 | Ctrl+C/V/Z 复制粘贴撤销 | 支持从Excel直接复制粘贴多行多列
        </div>
        <div class="change-data-pagination">
          <el-pagination
            v-model:current-page="changeDataPageNum"
            v-model:page-size="changeDataPageSize"
            :page-sizes="[30, 50, 100, 200]"
            :total="visibleChangeDataIndexes.length"
            layout="total, sizes, prev, pager, next, jumper"
            @size-change="handleChangeDataPageSizeChange"
            @current-change="handleChangeDataPageChange">
          </el-pagination>
        </div>
      </div>
      <template #footer>
        <el-button @click="closeChangeDataDialog">取消</el-button>
        <el-button type="primary" @click="confirmChangeData" :loading="isSubmittingChangeData">
          {{ isSubmittingChangeData ? '提交中...' : '确认' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, nextTick } from 'vue'
import { ElMessage, ElLoading, ElMessageBox } from 'element-plus'
import { InfoFilled, Plus, Delete, ArrowUp, ArrowDown, Upload, Close, Download, Search, Edit } from '@element-plus/icons-vue'
import * as XLSX from 'xlsx'
import {
  getDemandPlanData,
  getDemandPlanYieldData,
  saveDemandPlanProjects,
  saveDemandPlanChangeData,
  deleteDemandPlanProjects,
  saveDemandPlanYieldData,
  deleteAllDemandPlanYieldData
} from '../api/poi'

const activeTab = ref('detail')

// 投产明细表头：PC, 产品组, PM, 项目名称, 项目代码, 厂区, 线别, 制程, 制程周期, Item
const detailColumns = [
  { prop: 'PC', label: 'PC', width: 140, align: 'center' },
  { prop: '产品组', label: '产品组', width: 140, align: 'center' },
  { prop: 'PM', label: 'PM', width: 140, align: 'center' },
  { prop: '项目名称', label: '项目名称', width: 220, align: 'center' },
  { prop: '项目代码', label: '项目代码', width: 140, align: 'center' },
  { prop: '厂区', label: '厂区', width: 120, align: 'center' },
  { prop: '线别', label: '线别', width: 120, align: 'center' },
  { prop: '制程', label: '制程', width: 160, align: 'center' },
  { prop: '制程周期', label: '制程周期', width: 100, align: 'center' },
  { prop: 'Item', label: 'Item', width: 360, align: 'center' }
]

// 导入弹窗列：与表头一致，但不含 Item
const importColumns = detailColumns.filter(col => col.prop !== 'Item')

// 变更数据弹窗列：PC, 产品组, PM, 项目名称, 项目代码, 厂区, 线别, 制程, 制程周期, Item + 48 个日期列
const CHANGE_DATA_DATE_LABELS = [
  '2026/1/1', '2026/1/8', '2026/1/15', '2026/1/22', '2026/2/1', '2026/2/8', '2026/2/15', '2026/2/22',
  '2026/3/1', '2026/3/8', '2026/3/15', '2026/3/22', '2026/4/1', '2026/4/8', '2026/4/15', '2026/4/22',
  '2026/5/1', '2026/5/8', '2026/5/15', '2026/5/22', '2026/6/1', '2026/6/8', '2026/6/15', '2026/6/22',
  '2026/7/1', '2026/7/8', '2026/7/15', '2026/7/22', '2026/8/1', '2026/8/8', '2026/8/15', '2026/8/22',
  '2026/9/1', '2026/9/8', '2026/9/15', '2026/9/22', '2026/10/1', '2026/10/8', '2026/10/15', '2026/10/22',
  '2026/11/1', '2026/11/8', '2026/11/15', '2026/11/22', '2026/12/1', '2026/12/8', '2026/12/15', '2026/12/22'
]
// 日期列显示名（去掉年份）：2026/1/1 -> 1/1，用于所有表格列头、导出表头等
function getDateColumnDisplayLabel(fullLabel) {
  if (fullLabel == null || fullLabel === '') return ''
  return String(fullLabel).replace(/^\d{4}\//, '')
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
const SUMMARY_TABLE_COLUMNS = [
  ...SUMMARY_FIXED_COLUMNS,
  ...CHANGE_DATA_DATE_LABELS.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 88 }))
]

// 月度日期列（用于项目投产汇总-月度）：2026/1 ~ 2026/12，由周汇总成月
const MONTHLY_DATE_LABELS = computed(() => {
  const year = queryYear.value ? String(queryYear.value) : '2026'
  return Array.from({ length: 12 }, (_, i) => `${year}/${i + 1}`)
})
function getMonthKeyFromWeeklyLabel(weeklyLabel) {
  const parts = String(weeklyLabel).split('/').filter(Boolean)
  if (parts.length >= 2) return `${parts[0]}/${parseInt(parts[1], 10)}`
  return weeklyLabel
}

// 良率 Tab 列：辅助列、辅助项目、ModuleOutput辅助列、投产月度汇总辅助列、PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item、AVG + 52 个日期列
const YIELD_FIXED_COLUMNS = [
  { prop: '辅助列', label: '辅助列', width: 100 },
  { prop: '辅助项目', label: '辅助项目', width: 100 },
  { prop: 'ModuleOutput辅助列', label: 'ModuleOutput辅助列', width: 140 },
  { prop: '投产月度汇总辅助列', label: '投产月度汇总辅助列', width: 140 },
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
const YIELD_DATE_LABELS = [...CHANGE_DATA_DATE_LABELS]
const YIELD_TABLE_COLUMNS = [
  ...YIELD_FIXED_COLUMNS,
  ...YIELD_DATE_LABELS.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 88 }))
]
const changeDataDialogColumns = [
  { prop: 'PC', label: 'PC', width: 120, align: 'center' },
  { prop: '产品组', label: '产品组', width: 120, align: 'center' },
  { prop: 'PM', label: 'PM', width: 100, align: 'center' },
  { prop: '项目名称', label: '项目名称', width: 180, align: 'center' },
  { prop: '项目代码', label: '项目代码', width: 120, align: 'center' },
  { prop: '厂区', label: '厂区', width: 100, align: 'center' },
  { prop: '线别', label: '线别', width: 100, align: 'center' },
  { prop: '制程', label: '制程', width: 120, align: 'center' },
  { prop: '制程周期', label: '制程周期', width: 100, align: 'center' },
  { prop: 'Item', label: 'Item', width: 260, align: 'center' },
  ...CHANGE_DATA_DATE_LABELS.map(l => ({ prop: l, label: getDateColumnDisplayLabel(l), width: 88, align: 'center' }))
]

const getHeaderAutoWidth = (label) => {
  const text = String(label || '')
  return Math.max(60, 40 + text.length * 12)
}

const columnWidths = ref({})
function getDisplayColumnWidth(col) {
  const w = columnWidths.value[col.prop]
  if (w) return w
  // 优先使用 detailColumns 中配置的列宽
  if (col.width) return col.width
  const base = getHeaderAutoWidth(col.label)
  if (col.prop === '项目名称') return base * 3
  return base
}
function saveColumnWidth(prop, width) {
  if (prop) columnWidths.value[prop] = width
}

const getHeaderCellStyle = () => ({
  background: '#B7DEE8',
  color: '#1e293b',
  textAlign: 'left',
  fontSize: '12px',
  padding: '4px 12px',
  fontWeight: '600'
})

const cellStyle = ({ row, column }) => {
  const base = {
    fontSize: '13px',
    padding: '2px 12px',
    color: '#475569'
  }
  const prop = column?.property
  const isWeeklyDateCol = prop && CHANGE_DATA_DATE_LABELS.includes(prop)
  const isMonthlyDateCol = prop && (MONTHLY_DATE_LABELS.value || []).includes(prop)
  if ((activeTab.value === 'detail' || activeTab.value === 'summary') && isWeeklyDateCol) {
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
        background: '#FFF7D6'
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
        background: '#FFF7D6'
      }
    }
  }
  return base
}

const formatValue = (prop, value) => {
  if (value === null || value === undefined) return ''
  return String(value)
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

const detailSpanMethod = ({ row, column, rowIndex }) => {
  const prop = column?.property
  if (!prop || !MERGE_DETAIL_COL_PROPS.has(prop)) return { rowspan: 1, colspan: 1 }

  const data = detailDisplay.value || []
  const key = getDetailGroupKey(row)

  // 如果与上一行属于同组，则隐藏（rowspan=0）
  if (rowIndex > 0) {
    const prevKey = getDetailGroupKey(data[rowIndex - 1])
    if (prevKey === key) return { rowspan: 0, colspan: 0 }
  }

  // 计算本组需要合并多少行：最多 3 行（“每三行合并”）
  let rowspan = 1
  for (let i = rowIndex + 1; i < data.length && rowspan < 3; i++) {
    const nextKey = getDetailGroupKey(data[i])
    if (nextKey !== key) break
    rowspan++
  }
  return { rowspan, colspan: 1 }
}

// 筛选与排序
const filterConditions = ref([{ column: '', keyword: '' }])
const sortRules = ref([])
const activeSortRules = computed(() => {
  return sortRules.value
    .filter(r => r && String(r.column || '').trim() !== '')
    .map(r => ({ column: r.column, order: r.order || 'asc' }))
})
const sortTableKey = computed(() =>
  activeSortRules.value.map(r => `${r.column}:${r.order}`).join('|') || 'no-sort'
)

// 当前 Tab 对应的表头（投产明细、投产汇总-周、项目投产汇总-月度 共用 detailColumns 作为筛选项，良率用 YIELD_TABLE_COLUMNS 且排除日期列），用于筛选/排序下拉
const currentTabColumns = computed(() => {
  if (activeTab.value === 'yield') {
    return YIELD_TABLE_COLUMNS.filter(col => !YIELD_DATE_LABELS.includes(col.prop))
  }
  if (activeTab.value === 'summary' || activeTab.value === 'summaryMonthly') {
    return detailColumns
  }
  return detailColumns
})

const addFilterCondition = () => {
  filterConditions.value = [...filterConditions.value, { column: '', keyword: '' }]
}
const removeFilterCondition = (index) => {
  filterConditions.value = filterConditions.value.filter((_, i) => i !== index)
}
const addSortRule = () => {
  sortRules.value = [...sortRules.value, { column: '', order: 'asc' }]
}
const removeSortRule = (index) => {
  sortRules.value = sortRules.value.filter((_, i) => i !== index)
}
const setSortColumn = (index, column) => {
  sortRules.value = sortRules.value.map((r, i) => (i === index ? { ...r, column } : r))
}
const setSortOrder = (index, order) => {
  sortRules.value = sortRules.value.map((r, i) => (i === index ? { ...r, order } : r))
}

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
const tableData = ref([])
const queryYear = ref('')
const detailPageNum = ref(1)
const detailPageSize = ref(30)
const detailTotal = ref(0)
// 项目数：与导入一致，按 8 列去重（PC、产品组、PM、项目名称、项目代码、厂区、线别、制程），1 项目 = 3 条
const detailUniqueProjectCount = ref(0)
const selectedRows = ref([])

const allProjectsData = computed(() => {
  const year = queryYear.value ? queryYear.value.toString() : ''
  if (!year) return []
  const list = tableData.value.filter(row => (row.year || '').toString() === year)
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
        制程周期: row['制程周期'] || '',
        Item: row['Item'] || ''
      })
    }
  })
  return Array.from(map.values())
})

const getFilteredData = () => {
  const year = queryYear.value ? queryYear.value.toString() : ''
  if (!year) return []
  let filtered = tableData.value.filter(row => (row.year || '').toString() === year)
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
  const year = queryYear.value ? queryYear.value.toString() : ''
  if (!year) return []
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
  return filtered
}

// 汇总：从投产明细按 厂区、线别、制程、Item 分组，日期列求和
function parseNum(v) {
  if (v == null || v === '') return 0
  const s = String(v).trim().replace(/,/g, '')
  const n = Number(s)
  return Number.isNaN(n) ? 0 : n
}
const summaryAggregatedData = computed(() => {
  const filtered = getFilteredData()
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
const summaryMonthlyAggregatedData = computed(() => {
  const filtered = getFilteredData()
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

// 汇总默认排序：先厂区，再线别，再制程，再 Item（再叠加工具栏中的排序规则）
const SUMMARY_DEFAULT_SORT_RULES = [
  { column: '厂区', order: 'asc' },
  { column: '线别', order: 'asc' },
  { column: '制程', order: 'asc' },
  { column: 'Item', order: 'asc' }
]
// 汇总平铺数据：按厂区、线别、制程、Item 排序，用于表格展示（无树形，仅分类合并单元格）
const summaryDisplay = computed(() => {
  const rules = [...SUMMARY_DEFAULT_SORT_RULES, ...activeSortRules.value]
  return applySortToArray(summaryAggregatedData.value, rules)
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

// 项目投产汇总-月度：默认排序（厂区→线别→项目名称→制程）
const SUMMARY_MONTHLY_DEFAULT_SORT_RULES = [
  { column: '厂区', order: 'asc' },
  { column: '线别', order: 'asc' },
  { column: '项目名称', order: 'asc' },
  { column: '制程', order: 'asc' }
]
const summaryMonthlyDisplay = computed(() => {
  const rules = [...SUMMARY_MONTHLY_DEFAULT_SORT_RULES, ...activeSortRules.value]
  return applySortToArray(summaryMonthlyAggregatedData.value, rules)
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
      result.push(sum)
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

const detailDisplay = computed(() => {
  const year = queryYear.value ? queryYear.value.toString() : ''
  if (!year) return []
  const filtered = getFilteredData()
  const sorted = applySortToArray(filtered, activeSortRules.value)
  detailTotal.value = sorted.length
  const projectKey8 = (row) => [
    (row['PC'] ?? '').toString().trim(),
    (row['产品组'] ?? '').toString().trim(),
    (row['PM'] ?? '').toString().trim(),
    (row['项目名称'] ?? '').toString().trim(),
    (row['项目代码'] ?? '').toString().trim(),
    (row['厂区'] ?? '').toString().trim(),
    (row['线别'] ?? '').toString().trim(),
    (row['制程'] ?? '').toString().trim()
  ].join('\t')
  const projectKeySet = new Set()
  sorted.forEach(row => projectKeySet.add(projectKey8(row)))
  detailUniqueProjectCount.value = projectKeySet.size
  const start = (detailPageNum.value - 1) * detailPageSize.value
  const end = start + detailPageSize.value
  return sorted.slice(start, end)
})

const handleDetailSelectionChange = (rows) => {
  selectedRows.value = rows || []
}

const handleDetailPageChange = (page) => {
  detailPageNum.value = page
}
const handleDetailPageSizeChange = (size) => {
  detailPageSize.value = size
  detailPageNum.value = 1
}

const handleYearChange = () => {
  detailPageNum.value = 1
  yieldPageNum.value = 1
  if (activeTab.value === 'yield') loadYieldData(queryYear.value)
}

const handleTabChange = (tabName) => {
  if (tabName === 'yield' && queryYear.value) loadYieldData(queryYear.value)
}

const loadYieldData = async (year) => {
  if (!year) return
  try {
    const response = await getDemandPlanYieldData(year)
    let data = []
    if (response) {
      if (Array.isArray(response)) data = response
      else if (response.data && Array.isArray(response.data)) data = response.data
      else if (response.data?.data && Array.isArray(response.data.data)) data = response.data.data
      else if (response.result && Array.isArray(response.result)) data = response.result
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

const loadYearData = async (year) => {
  if (!year) return
  try {
    const response = await getDemandPlanData(year)
    let data = []
    if (response) {
      if (Array.isArray(response)) {
        data = response
      } else if (response.data && Array.isArray(response.data)) {
        data = response.data
      } else if (response.data && response.data.data && Array.isArray(response.data.data)) {
        data = response.data.data
      } else if (response.result && Array.isArray(response.result)) {
        data = response.result
      }
    }
    tableData.value = tableData.value.filter(row => (row.year || '').toString() !== year.toString())
    data.forEach(row => {
      row.year = year.toString()
      tableData.value.push(row)
    })
    detailPageNum.value = 1
  } catch (e) {
    if (e.response && e.response.status === 404) {
      tableData.value = tableData.value.filter(row => (row.year || '').toString() !== year.toString())
      detailPageNum.value = 1
    } else {
      ElMessage.warning(`加载 ${year} 年数据失败: ${e.message || '未知错误'}`)
    }
  }
}

const handleQueryClick = async () => {
  const year = queryYear.value
  if (!year) {
    ElMessage.warning('请先选择年份')
    return
  }
  const loading = ElLoading.service({ lock: true, text: '查询中...', background: 'rgba(0, 0, 0, 0.6)' })
  try {
    detailPageNum.value = 1
    await loadYearData(year)
    ElMessage.success('查询完成')
  } finally {
    loading.close()
  }
}

// 删除项目
const deleteProjectDialogVisible = ref(false)
const deleteProjectSelectedRows = ref([])
const isDeletingProjects = ref(false)

const openDeleteProjectDialog = () => {
  if (!queryYear.value) {
    ElMessage.warning('请先选择年份并查询')
    return
  }
  deleteProjectSelectedRows.value = []
  deleteProjectDialogVisible.value = true
}

const closeDeleteProjectDialog = () => {
  deleteProjectDialogVisible.value = false
}

const handleDeleteProjectSelectionChange = (rows) => {
  deleteProjectSelectedRows.value = rows || []
}

const confirmDeleteProjects = async () => {
  if (isDeletingProjects.value || deleteProjectSelectedRows.value.length === 0) return
  const rows = deleteProjectSelectedRows.value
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
        制程: (row['制程'] || '').trim(),
        Item: '' // 按项目删除，不区分 Item，由后端按项目删三条
      })
    }
  })
  const uniqueProjects = Array.from(projectMap.values())
  try {
    await ElMessageBox.confirm(
      `确定要删除选中的 ${uniqueProjects.length} 个项目吗？每个项目下的所有 Item 行都会被删除，此操作不可恢复。`,
      '确认删除',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  isDeletingProjects.value = true
  const year = queryYear.value || String(new Date().getFullYear())
  try {
    const res = await deleteDemandPlanProjects(uniqueProjects, year)
    const data = res?.data ?? res
    const deleteCount = data?.deleteCount ?? data?.data?.deleteCount ?? 0
    const msg = deleteCount > 0
      ? `成功删除 ${uniqueProjects.length} 个项目（共 ${deleteCount} 条数据）`
      : `已删除 0 个项目`
    ElMessage.success(msg)
    closeDeleteProjectDialog()
    await loadYearData(year)
  } catch (e) {
    if (e !== 'cancel') ElMessage.error('删除失败: ' + (e.message || '未知错误'))
  } finally {
    isDeletingProjects.value = false
  }
}

// 良率管理
const openYieldManageDialog = () => {
  if (!queryYear.value) {
    ElMessage.warning('请先选择年份')
    return
  }
  yieldManageDialogVisible.value = true
}

const confirmYieldDeleteAll = async () => {
  try {
    await ElMessageBox.confirm('确定要删除当前年份下所有良率数据吗？此操作不可恢复。', '确认删除', { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' })
  } catch {
    return
  }
  const year = queryYear.value ? String(queryYear.value) : ''
  if (!year) return
  isYieldDeleting.value = true
  try {
    const res = await deleteAllDemandPlanYieldData(year)
    const d = res?.data ?? res
    const count = d?.deleteCount ?? d?.data?.deleteCount ?? 0
    ElMessage.success(`已删除 ${count} 条良率数据`)
    yieldManageDialogVisible.value = false
    await loadYieldData(year)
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

const closeYieldAddDialog = () => {
  yieldAddDialogVisible.value = false
  yieldImportTableData.value = []
  yieldImportEditingCell.value = { rowIndex: -1, colIndex: -1 }
  yieldImportSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  yieldImportPageNum.value = 1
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
  const year = queryYear.value || String(new Date().getFullYear())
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
    await loadYieldData(year)
    const d = res?.data ?? res
    const inserted = d?.insertCount ?? 0
    ElMessage.success(`已保存：新增 ${inserted} 条良率数据`)
    closeYieldAddDialog()
    yieldAddDialogVisible.value = false
    if (yieldManageDialogVisible.value) yieldManageDialogVisible.value = false
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isYieldImporting.value = false
  }
}

const handleYieldPageChange = (page) => { yieldPageNum.value = page }
const handleYieldPageSizeChange = (size) => { yieldPageSize.value = size; yieldPageNum.value = 1 }

// 导出
const exportCurrentTabData = async () => {
  const year = queryYear.value ? queryYear.value.toString() : ''
  const loading = ElLoading.service({ lock: true, text: '正在导出...', background: 'rgba(0, 0, 0, 0.7)' })
  try {
    const workbook = XLSX.utils.book_new()

    // Sheet1: 投产明细
    const list = year ? getFilteredData() : []
    const allExportColumns = [
      ...detailColumns,
      ...CHANGE_DATA_DATE_LABELS.map(label => ({ prop: label, label: getDateColumnDisplayLabel(label) }))
    ]
    const headers = allExportColumns.map(c => c.label || c.prop)
    const rows = list.map(row => {
      const obj = {}
      allExportColumns.forEach(col => { obj[col.label || col.prop] = formatValue(col.prop, row[col.prop]) })
      return obj
    })
    const worksheetDetail = XLSX.utils.json_to_sheet(rows, { header: headers })
    XLSX.utils.book_append_sheet(workbook, worksheetDetail, '投产明细')

    // Sheet2: 良率（新增）- 导出时按年份拉取良率数据
    let yieldList = []
    if (year) {
      try {
        const yieldRes = await getDemandPlanYieldData(year)
        if (Array.isArray(yieldRes)) yieldList = yieldRes
        else if (yieldRes?.data && Array.isArray(yieldRes.data)) yieldList = yieldRes.data
        else if (yieldRes?.data?.data && Array.isArray(yieldRes.data.data)) yieldList = yieldRes.data.data
        else if (yieldRes?.result && Array.isArray(yieldRes.result)) yieldList = yieldRes.result
      } catch (_) {}
    }
    const yieldExportColumns = YIELD_TABLE_COLUMNS.map(c => ({ prop: c.prop, label: c.label }))
    const yieldHeaders = yieldExportColumns.map(c => c.label || c.prop)
    const yieldRows = yieldList.map(row => {
      const obj = {}
      yieldExportColumns.forEach(col => { obj[col.label || col.prop] = formatValue(col.prop, row[col.prop]) })
      return obj
    })
    const worksheetYield = XLSX.utils.json_to_sheet(yieldRows, { header: yieldHeaders })
    XLSX.utils.book_append_sheet(workbook, worksheetYield, '良率')

    // Sheet3: 汇总（按厂区、线别、制程、Item 汇总）
    const summaryList = summaryAggregatedData.value || []
    const summaryExportColumns = SUMMARY_TABLE_COLUMNS.map(c => ({ prop: c.prop, label: c.label }))
    const summaryHeaders = summaryExportColumns.map(c => c.label || c.prop)
    const summaryRows = summaryList.map(row => {
      const obj = {}
      summaryExportColumns.forEach(col => { obj[col.label || col.prop] = formatValue(col.prop, row[col.prop]) })
      return obj
    })
    const worksheetSummary = XLSX.utils.json_to_sheet(summaryRows, { header: summaryHeaders })
    XLSX.utils.book_append_sheet(workbook, worksheetSummary, '投产汇总-周')

    // Sheet4: 投产汇总-月度（周汇总成月）
    const summaryMonthlyList = summaryMonthlyAggregatedData.value || []
    const summaryMonthlyExportColumns = [
      ...SUMMARY_MONTHLY_KEY_COLS.map(prop => ({ prop, label: prop, width: prop === '项目名称' ? 200 : 88 })),
      ...(MONTHLY_DATE_LABELS.value || []).map(l => ({ prop: l, label: getMonthlyColumnDisplayLabel(l), width: 88 }))
    ].map(c => ({ prop: c.prop, label: c.label }))
    const summaryMonthlyHeaders = summaryMonthlyExportColumns.map(c => c.label || c.prop)
    const summaryMonthlyRows = summaryMonthlyList.map(row => {
      const obj = {}
      summaryMonthlyExportColumns.forEach(col => { obj[col.label || col.prop] = formatValue(col.prop, row[col.prop]) })
      return obj
    })
    const worksheetSummaryMonthly = XLSX.utils.json_to_sheet(summaryMonthlyRows, { header: summaryMonthlyHeaders })
    XLSX.utils.book_append_sheet(workbook, worksheetSummaryMonthly, '投产汇总-月度')

    XLSX.writeFile(workbook, `投产需求计划_${year || '全部'}_${Date.now()}.xlsx`)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败: ' + (e.message || '未知错误'))
  } finally {
    loading.close()
  }
}

// ========== 导入项目 ==========
const importProjectDialogVisible = ref(false)
const isImporting = ref(false)
const importTableData = ref([])
// 前端集成后的导入数据集（确认导入时生成，暂不保存到后台）
const importMergedData = ref([])
const importPageNum = ref(1)
const importPageSize = ref(100)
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
const isSubmittingChangeData = ref(false)
const changeDataColumns = ref([]) // 列定义，与 changeDataDialogColumns 一致
const changeDataTableData = ref([])
const changeDataPageNum = ref(1)
const changeDataPageSize = ref(50)
const changeDataEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const changeDataSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const changeDataCellInput = ref(null)
const changeDataTableWrapper = ref(null)
const changeDataUndoStack = ref([])
const changeDataRedoStack = ref([])
const changeDataMaxHistorySize = 15

// 变更数据筛选：只允许按复合主键字段筛选
const changeFilterColumns = [
  { prop: 'PC', label: 'PC' },
  { prop: '产品组', label: '产品组' },
  { prop: 'PM', label: 'PM' },
  { prop: '项目名称', label: '项目名称' },
  { prop: '项目代码', label: '项目代码' },
  { prop: '厂区', label: '厂区' },
  { prop: '线别', label: '线别' },
  { prop: '制程', label: '制程' },
  { prop: 'Item', label: 'Item' }
]
const changeFilterConditions = ref([{ column: '', keyword: '' }])

// ========== 良率 Tab ==========
const yieldTableData = ref([])
const yieldPageNum = ref(1)
const yieldPageSize = ref(30)
const yieldTotal = ref(0)
const yieldColumnWidths = ref({})
const yieldManageDialogVisible = ref(false)
const yieldAddDialogVisible = ref(false)
const yieldImportTableData = ref([])
const yieldImportPageNum = ref(1)
const yieldImportPageSize = ref(100)
const yieldImportEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const yieldImportSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const yieldImportCellInput = ref(null)
const yieldImportTableWrapper = ref(null)
const isYieldImporting = ref(false)
const isYieldDeleting = ref(false)

const yieldDisplay = computed(() => {
  const filtered = getFilteredYieldData()
  const sorted = applySortToArray(filtered, activeSortRules.value)
  yieldTotal.value = sorted.length
  const start = (yieldPageNum.value - 1) * yieldPageSize.value
  const end = start + yieldPageSize.value
  return sorted.slice(start, end)
})

const paginatedYieldImportData = computed(() => {
  const start = (yieldImportPageNum.value - 1) * yieldImportPageSize.value
  return yieldImportTableData.value.slice(start, start + yieldImportPageSize.value)
})

function getYieldColumnWidth(col) {
  const w = yieldColumnWidths.value[col.prop]
  if (w) return w
  return col.width || 88
}
function saveYieldColumnWidth(prop, width) {
  if (prop) yieldColumnWidths.value[prop] = width
}

const addChangeFilterCondition = () => {
  changeFilterConditions.value = [...changeFilterConditions.value, { column: '', keyword: '' }]
}
const removeChangeFilterCondition = (index) => {
  changeFilterConditions.value = changeFilterConditions.value.filter((_, i) => i !== index)
}

// 当前筛选条件下“可见行”的原始索引列表（指向 changeDataTableData）
const visibleChangeDataIndexes = computed(() => {
  const active = changeFilterConditions.value.filter(
    f => f.column && f.keyword && f.keyword.trim()
  )
  const source = changeDataTableData.value
  if (active.length === 0) return source.map((_, idx) => idx)
  return source
    .map((row, index) => ({ row, index }))
    .filter(({ row }) =>
      active.every(f => {
        const v = row[f.column]
        if (v == null || v === '') return false
        return String(v).toLowerCase().includes(f.keyword.trim().toLowerCase())
      })
    )
    .map(({ index }) => index)
})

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

const handleChangeDataPageSizeChange = (val) => {
  changeDataPageSize.value = val
  changeDataPageNum.value = 1
  changeDataSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleChangeDataPageChange = (val) => {
  changeDataPageNum.value = val
  const firstVisibleIndex = (val - 1) * changeDataPageSize.value
  const indexes = visibleChangeDataIndexes.value
  const realRowIndex = indexes[firstVisibleIndex] ?? indexes[0] ?? 0
  changeDataSelectedCell.value = { rowIndex: realRowIndex, colIndex: 0 }
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const paginatedImportTableData = computed(() => {
  const start = (importPageNum.value - 1) * importPageSize.value
  return importTableData.value.slice(start, start + importPageSize.value)
})

const getImportActualRowIndex = (rowIndex) => {
  return (importPageNum.value - 1) * importPageSize.value + rowIndex
}

const handleImportPageSizeChange = (val) => {
  importPageSize.value = val
  importPageNum.value = 1
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleImportPageChange = (val) => {
  importPageNum.value = val
  const firstRowIndex = (val - 1) * importPageSize.value
  importSelectedCell.value = { rowIndex: firstRowIndex, colIndex: 0 }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const openImportProjectDialog = async () => {
  importTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    importColumns.forEach(col => { newRow[col.prop] = '' })
    importTableData.value.push(newRow)
  }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importPageNum.value = 1
  hasMergedImport.value = false
  importProjectDialogVisible.value = true
  await nextTick()
  if (importTableWrapper.value) importTableWrapper.value.focus()
}

const closeImportProjectDialog = () => {
  importProjectDialogVisible.value = false
  importTableData.value = []
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importPageNum.value = 1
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
  let maxCols = 0
  lines.forEach(row => {
    if (row.length > maxCols) maxCols = row.length
  })
  const requiredRows = startRow + lines.length
  while (importTableData.value.length < requiredRows) addImportNewRow()
  lines.forEach((rowCells, lineIndex) => {
    const rowIndex = startRow + lineIndex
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

const mergeImport = async () => {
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
  // 导入的 cell 不允许有空值
  const invalidRows = []
  importTableData.value.forEach((row, index) => {
    const hasProject = (row['项目名称'] || '').trim() !== '' || (row['项目代码'] || '').trim() !== ''
    if (!hasProject) return
    const emptyCols = importColumns.filter(col => (row[col.prop] ?? '').toString().trim() === '')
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
  const year = queryYear.value || String(new Date().getFullYear())
  try {
    const res = await saveDemandPlanProjects(expandedData, year)
    importMergedData.value = expandedData
    await loadYearData(year)
    detailPageNum.value = 1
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
const openChangeDataDialog = async () => {
  changeDataColumns.value = [...changeDataDialogColumns]
  changeDataTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    changeDataDialogColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    changeDataTableData.value.push(newRow)
  }
  changeDataPageNum.value = 1
  changeDataUndoStack.value = []
  changeDataRedoStack.value = []
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  changeDataSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  changeDataDialogVisible.value = true
  await nextTick()
  if (changeDataTableWrapper.value) changeDataTableWrapper.value.focus()
}

const closeChangeDataDialog = () => {
  changeDataDialogVisible.value = false
  changeDataTableData.value = []
  changeDataColumns.value = []
  changeDataPageNum.value = 1
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  changeDataSelectedCell.value = { rowIndex: 0, colIndex: 0 }
}

// 默认数据：用当前年份已加载的投产明细数据填充变更数据表格
const fillChangeDataWithDefaultData = () => {
  const year = queryYear.value ? String(queryYear.value) : String(new Date().getFullYear())
  const list = tableData.value.filter(row => (row.year || '').toString() === year)
  if (list.length === 0) {
    ElMessage.warning('当前年份暂无数据，请先选择年份并点击「查询」加载数据')
    return
  }
  const rows = list.map(row => {
    const newRow = {}
    changeDataDialogColumns.forEach(col => {
      const val = row[col.prop]
      newRow[col.prop] = val !== null && val !== undefined ? String(val) : ''
    })
    return newRow
  })
  changeDataTableData.value = rows
  changeDataPageNum.value = 1
  changeDataUndoStack.value = []
  changeDataRedoStack.value = []
  if (changeDataSelectedCell.value.rowIndex >= rows.length) {
    changeDataSelectedCell.value = { rowIndex: Math.max(0, rows.length - 1), colIndex: 0 }
  }
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  ElMessage.success(`已填充 ${rows.length} 行默认数据`)
}

const saveChangeDataHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(changeDataTableData.value))
  changeDataUndoStack.value.push(snapshot)
  if (changeDataUndoStack.value.length > changeDataMaxHistorySize) changeDataUndoStack.value.shift()
  changeDataRedoStack.value = []
}

const startChangeDataEdit = (rowIndex, colIndex, prop) => {
  changeDataEditingCell.value = { rowIndex, colIndex }
  changeDataSelectedCell.value = { rowIndex, colIndex }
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
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleChangeDataCellBlur = () => {
  setTimeout(() => stopChangeDataEdit(), 200)
}

const handleChangeDataCellKeyDown = (event, rowIndex, colIndex) => {
  if (event.key === 'Enter') {
    event.preventDefault()
    startChangeDataEdit(rowIndex, colIndex, changeDataColumns.value[colIndex].prop)
  }
}

const moveToChangeDataCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= changeDataTableData.value.length) return
  if (colIndex >= changeDataColumns.value.length) colIndex = changeDataColumns.value.length - 1
  const page = Math.floor(rowIndex / changeDataPageSize.value) + 1
  if (page !== changeDataPageNum.value) changeDataPageNum.value = page
  startChangeDataEdit(rowIndex, colIndex, changeDataColumns.value[colIndex].prop)
}

const moveToNextChangeDataCell = (rowIndex, colIndex, isEnter) => {
  stopChangeDataEdit()
  let nextRow = rowIndex
  let nextCol = colIndex + 1
  if (isEnter) {
    nextRow = rowIndex + 1
    nextCol = colIndex
  }
  if (nextCol >= changeDataColumns.value.length) {
    nextCol = 0
    nextRow++
  }
  if (nextRow >= changeDataTableData.value.length) {
    const newRow = {}
    changeDataDialogColumns.forEach(col => { newRow[col.prop] = '' })
    changeDataTableData.value.push(newRow)
  }
  const page = Math.floor(nextRow / changeDataPageSize.value) + 1
  if (page !== changeDataPageNum.value) changeDataPageNum.value = page
  startChangeDataEdit(nextRow, nextCol, changeDataColumns.value[nextCol].prop)
}

const handleChangeDataPaste = (event) => {
  saveChangeDataHistory()
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  if (!text) return
  const rows = parsePasteAsRows(text)
  // 不过滤任何行，保证粘贴后行数与来源一致（如 63 行即显示 63 行；整行空单元格也保留）
  const lines = rows
  if (lines.length === 0) return
  // 计算起始位置：在“筛选后的可见行”列表中的下标，粘贴沿着可见行顺序往下填充
  const indexes = visibleChangeDataIndexes.value
  const currentRealRow = changeDataSelectedCell.value.rowIndex
  const pageOffset = (changeDataPageNum.value - 1) * changeDataPageSize.value
  let visiblePos = indexes.indexOf(currentRealRow)
  if (visiblePos === -1) {
    // 选中行不在当前筛选结果中：从当前页第一行开始；若当前页无行，则从整体第一行开始
    visiblePos = pageOffset < indexes.length ? pageOffset : 0
  }
  const startCol = changeDataSelectedCell.value.colIndex
  let maxCols = 0
  lines.forEach(row => { if (row.length > maxCols) maxCols = row.length })
  const cols = changeDataColumns.value
  // 实际需要写入的行数：仅在“可见行”范围内写入，超出的部分丢弃，避免越界
  lines.forEach((rowCells, lineIndex) => {
    const visIndex = visiblePos + lineIndex
    if (visIndex < 0 || visIndex >= indexes.length) return
    const rowIndex = indexes[visIndex]
    if (rowIndex < 0 || rowIndex >= changeDataTableData.value.length) return
    if (rowIndex < 0 || rowIndex >= changeDataTableData.value.length) return
    rowCells.forEach((cell, cellIndex) => {
      const colIndex = startCol + cellIndex
      if (colIndex >= 0 && colIndex < cols.length) {
        // 不 trim，保留 Tab、空格等符号；仅将单元格内换行转为空格
        const val = String(cell).replace(/\n/g, ' ')
        changeDataTableData.value[rowIndex][cols[colIndex].prop] = val
      }
    })
  })
  ElMessage.success(`已粘贴 ${lines.length} 行 × ${maxCols} 列数据`)
}

const handleChangeDataKeyDown = (event) => {
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    if (changeDataUndoStack.value.length === 0) return
    const current = JSON.parse(JSON.stringify(changeDataTableData.value))
    changeDataRedoStack.value.push(current)
    changeDataTableData.value = JSON.parse(JSON.stringify(changeDataUndoStack.value.pop()))
    ElMessage.success('已撤销')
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

const insertChangeDataRowAbove = (rowIndex) => {
  saveChangeDataHistory()
  const newRow = {}
  changeDataDialogColumns.forEach(col => { newRow[col.prop] = '' })
  changeDataTableData.value.splice(rowIndex, 0, newRow)
  changeDataSelectedCell.value = { rowIndex, colIndex: 0 }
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
    changeDataSelectedCell.value.rowIndex = Math.max(0, changeDataTableData.value.length - 1)
  }
  if (changeDataEditingCell.value.rowIndex >= changeDataTableData.value.length) {
    changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  }
  ElMessage.success('已删除该行')
}

const confirmChangeData = async () => {
  const validData = changeDataTableData.value.filter(row =>
    changeDataColumns.value.some(col => {
      const v = row[col.prop]
      return v !== '' && v != null && v !== undefined
    })
  )
  if (validData.length === 0) {
    ElMessage.warning('请至少填写一行有效数据')
    return
  }
  const year = queryYear.value || String(new Date().getFullYear())
  const dataToSave = validData.map(row => {
    const o = {}
    changeDataDialogColumns.forEach(col => {
      o[col.prop] = row[col.prop] !== null && row[col.prop] !== undefined ? String(row[col.prop]) : ''
    })
    return o
  })
  isSubmittingChangeData.value = true
  try {
    const res = await saveDemandPlanChangeData(dataToSave, year)
    await loadYearData(year)
    const d = res?.data || res
    const inserted = d?.insertCount ?? 0
    const updated = d?.updateCount ?? 0
    const skipped = d?.skipCount ?? 0
    let msg = `变更数据已保存：新增 ${inserted} 条，更新 ${updated} 条`
    if (skipped > 0) msg += `，跳过重复 ${skipped} 条`
    ElMessage.success(msg)
    closeChangeDataDialog()
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || e.response?.data?.message || '未知错误'))
  } finally {
    isSubmittingChangeData.value = false
  }
}

onMounted(() => {
  queryYear.value = String(new Date().getFullYear())
  loadYearData(queryYear.value)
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

.filter-sort-wrapper {
  display: flex;
  align-items: flex-start;
  gap: 50px;
  flex: 1;
  min-width: 0;
  margin-left: 34px;
}

.filter-section {
  min-width: 400px;
  padding: 0 80px 0 0;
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

.yield-manage-buttons {
  display: flex;
  gap: 24px;
  justify-content: center;
  padding: 24px 0;
}

/* 表格容器 */
.table-container {
  flex: 1;
  min-height: 0;
  padding: 0 16px 12px 16px;
  overflow: auto;
  width: 100%;
  display: flex;
  flex-direction: column;
}

.table-container[data-tab="detail"],
.table-container[data-tab="yield"] {
  background-color: #F8FAFC;
}

/* 表格样式 - 与 LplanBase 一致 */
:deep(.el-table) {
  background: #ffffff;
  border-radius: 4px;
  overflow: hidden;
  border: 1px solid #e4e7ed;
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
  background: #FFFEFE !important;
}

:deep(.el-table th) {
  user-select: none;
  background: #B7DEE8;
  border-bottom: 1px solid #e8eaed !important;
  border-right: 1px solid #e8eaed !important;
  padding: 0px 4px !important;
}

:deep(.el-table th:first-child) {
  border-left: none;
}

:deep(.el-table th:last-child) {
  border-right: none;
}

:deep(.el-table th .cell) {
  padding: 0 2px !important;
  line-height: 1.3 !important;
  font-weight: 500;
  font-size: 12px;
  white-space: normal !important;
  word-break: break-word !important;
  color: #333333 !important;
  text-align: left !important;
}

/* selection 列表头/数据行单独居中（覆盖上面的 left） */
:deep(.table-detail-data .el-table__header th.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection .cell),
:deep(.table-detail-data .el-table__body td.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection .cell) {
  text-align: center !important;
}

:deep(.el-table td) {
  padding: 2px 12px !important;
  border-bottom: 1px solid #e8eaed;
  border-right: 1px solid #e8eaed;
  transition: background-color 0.15s ease;
  height: 32px !important;
  max-height: 32px !important;
  line-height: 28px !important;
  vertical-align: middle !important;
}

:deep(.el-table .el-table__row) {
  height: 32px !important;
  max-height: 32px !important;
}

:deep(.el-table .el-table__body tr) {
  height: 32px !important;
  max-height: 32px !important;
}

:deep(.el-table .el-table__body-wrapper tr) {
  height: 32px !important;
  max-height: 32px !important;
}

:deep(.el-table .el-table__cell) {
  padding: 0 !important;
  height: 32px !important;
  max-height: 32px !important;
  line-height: 28px !important;
  vertical-align: middle !important;
}

/* .cell 为单元格内容区：100% 表示占满当前 td，列宽由 el-table-column 的 width 控制（如 Item 300px） */
:deep(.el-table .el-table__cell .cell) {
  height: 24px !important;
  max-height: 24px !important;
  line-height: 24px !important;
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

/* 底栏：左下角填写规则提示 + 右侧分页 */
.bottom-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 8px 16px;
  background-color: #F8FAFC;
  min-height: 20px;
  border-top: 1px solid #e8eaed;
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

/* 分页 - 与 LplanBase 一致 */
.pagination-container {
  padding: 8px 8px;
  display: flex;
  justify-content: flex-end;
  background: transparent;
  min-height: 20px;
}

.bottom-bar .pagination-container[data-tab="detail"] {
  background-color: transparent !important;
  min-width: 720px;
  align-items: center;
  gap: 12px;
}

.bottom-bar .pagination-container.yield-pagination-right,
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

.dialog-title-with-buttons {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-shrink: 0;
}

.dialog-header-buttons {
  display: flex;
  align-items: center;
  gap: 0;
  flex-shrink: 0;
}

.merge-button {
  padding: 6px 18px;
  font-size: 14px;
  font-weight: 600;
  border-radius: 6px;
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
  padding: 2px 6px;
  text-align: center;
  font-weight: 600;
  color: #303133;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  height: 26px !important;
  line-height: 20px !important;
}

.excel-table th.index-header {
  background: #f0f2f5;
  font-weight: 600;
  color: #606266;
  text-align: center;
  min-width: 50px;
}

.excel-table th.action-header {
  background: #f0f2f5;
  font-weight: 600;
  color: #606266;
  text-align: center;
  min-width: 60px;
}

.excel-table thead tr:first-child th {
  border-top: 0.5px solid #D0D7E5;
}

.excel-table tr {
  height: 32px !important;
  max-height: 32px !important;
}

.excel-table tbody tr {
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
  background: #f0f2f5;
  font-weight: 600;
  color: #606266;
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

.excel-table td.editing {
  background: #fff !important;
  border-right: 0.5px solid #409EFF !important;
  border-bottom: 0.5px solid #409EFF !important;
  border-top: 0.5px solid #409EFF !important;
  border-left: 0.5px solid #409EFF !important;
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

.change-data-pagination {
  margin-top: 16px;
  display: flex;
  justify-content: center;
  padding: 0 20px;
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
/* 删除项目弹窗 el-table：强制内部 table 按列宽撑开，你改 el-table-column 的 width 会生效 */
.lplan-delete-project-table .el-table__header-wrapper table,
.lplan-delete-project-table .el-table__body-wrapper table {
  table-layout: fixed !important;
  width: auto !important;
}

/* 删除项目弹窗：选择列样式优化（对齐主表选择列风格） */
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection) {
  background-color: #f5f7fa;
  text-align: center !important;
}
:deep(.lplan-delete-project-table .el-table__header th.el-table-column--selection .cell),
:deep(.lplan-delete-project-table .el-table__body td.el-table-column--selection .cell) {
  padding: 0 !important;
  display: flex;
  align-items: center;
  justify-content: center;
}

.fill-rule-tooltip.fill-rule-tooltip {
  max-width: 480px;
  padding: 16px 20px !important;
  background: #fff !important;
  border: 2px solid #409EFF !important;
  box-shadow: 0 4px 20px rgba(64, 158, 255, 0.25) !important;
  border-radius: 8px !important;
}
.fill-rule-tooltip .fill-rule-content {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  line-height: 1.7;
  text-align: left;
}
.fill-rule-tooltip .fill-rule-title {
  font-size: 14px;
  font-weight: 700;
  color: #409EFF;
  margin-bottom: 10px;
  padding-bottom: 6px;
  border-bottom: 2px solid #409EFF;
}
.fill-rule-tooltip .fill-rule-list {
  margin-bottom: 6px;
  font-weight: 600;
}
.fill-rule-tooltip .fill-rule-list:last-child {
  margin-bottom: 0;
}
</style>
