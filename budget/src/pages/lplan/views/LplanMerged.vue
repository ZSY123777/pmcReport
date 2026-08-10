<template>
  <div class="lplan-merged-page">
    <div class="lplan-merged-header">
      <div class="lplan-merged-toolbar">
        <div class="lplan-merged-toolbar-left">
          <span class="toolbar-label">年份</span>
          <el-date-picker v-model="mergedYear" type="year" size="small" format="YYYY" value-format="YYYY" placeholder="年份" style="width: 120px;" />
        </div>
        <div class="lplan-merged-toolbar-right">
          <el-button type="primary" size="small" @click="triggerActiveQuery">查询</el-button>
          <el-button v-if="activeModule === 'base'" type="primary" size="small" class="detail-note-entry-btn" @click="openBasicCellNoteFromToolbar">
            单元格备注
          </el-button>
          <el-button type="warning" size="small" @click="triggerActiveEdit">基础数据编辑</el-button>
          <el-button type="info" size="small" @click="triggerActiveExport">导出</el-button>
        </div>
      </div>
      <el-tabs v-model="activeMergedTabKey" class="lplan-merged-tabs">
        <el-tab-pane v-for="item in mergedTabs" :key="item.key" :label="item.label" :name="item.key" />
      </el-tabs>
    </div>
    <div class="lplan-merged-content">
      <div class="lplan-merged-body">
        <div v-show="activeModule === 'base'" class="lplan-inline-base">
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
                  </div>
                </div>
              </div>

              <!-- Tab切换 -->
              <el-tabs v-model="activeTab" class="lplan-tabs" @tab-click="handleTabClick">
                <!-- 基础数据 -->
                <el-tab-pane label="光学投产基础数据" name="basicData" :key="'tab-basicData'">
                  <div class="table-container" data-tab="basicData" v-if="activeTab === 'basicData' && !switchingTab">
                    <div class="excel-table-wrapper detail-excel-wrapper" @scroll.passive="onBasicWrapperScroll">
                      <table class="excel-table" cellspacing="0" cellpadding="0">
                        <thead>
                          <tr>
                            <th class="row-header" style="width: 36px;">序号</th>
                            <th
                              v-for="col in availableColumns"
                              :key="`basic-head-${col.prop}`"
                              :class="{ 'expired-week-header': isColumnExpired(col.prop) }"
                              :style="{ width: `${getBasicExcelColumnWidth(col)}px`, minWidth: `${getBasicExcelColumnWidth(col)}px`, maxWidth: `${getBasicExcelColumnWidth(col)}px` }">
                              <template v-if="isLplanPeriodTableHeaderColumn(col.prop)">
                                <div class="excel-th-with-filter">
                                  <span class="excel-th-label">{{ col.label }}</span>
                                </div>
                              </template>
                              <LplanColumnHeaderFilter
                                v-else
                                :column-prop="col.prop"
                                :label="col.label"
                                :empty-token="LPLAN_HEADER_FILTER_EMPTY"
                                :filter-keys="getBasicHeaderFilterKeys(col.prop)"
                                :selected-values="getColumnFilteredValues(col.prop)"
                                :sort-order="getLplanHeaderSortOrder(col.prop)"
                                @sort-click="handleLplanHeaderSortClick(col.prop)"
                                @filter-commit="commitLplanHeaderColumnFilter"
                              />
                              <span
                                class="excel-col-resizer"
                                @mousedown.stop.prevent="startBasicHeaderResize(col, $event)"
                                @click.stop.prevent
                              ></span>
                            </th>
                          </tr>
                        </thead>
                        <tbody>
                          <tr v-for="(row, rowIndex) in basicDataDisplay" :key="`basic-row-${rowIndex}`">
                            <td
                              class="row-header"
                              @mousedown="onGridCellMouseDown('basicData', rowIndex, 0, $event)"
                              @mouseenter="onGridCellMouseEnter('basicData', rowIndex, 0)"
                              :class="{ selected: isCellInSelectionRange('basicData', rowIndex, 0) }">
                              <span class="row-number">{{ (basicDataPageNum - 1) * basicDataPageSize + rowIndex + 1 }}</span>
                            </td>
                            <td
                              v-for="(col, colIndex) in availableColumns"
                              :key="`basic-cell-${rowIndex}-${col.prop}`"
                              :style="{ width: `${getBasicExcelColumnWidth(col)}px`, minWidth: `${getBasicExcelColumnWidth(col)}px`, maxWidth: `${getBasicExcelColumnWidth(col)}px` }"
                              :class="{ selected: isCellInSelectionRange('basicData', rowIndex, colIndex + 1) }"
                              @mousedown="onGridCellMouseDown('basicData', rowIndex, colIndex + 1, $event)"
                              @mouseenter="onGridCellMouseEnter('basicData', rowIndex, colIndex + 1)"
                              @mouseenter.capture="onBasicCellMouseEnter($event, row, rowIndex, col.prop)"
                              @mouseleave="onBasicCellMouseLeave"
                              @dblclick.stop="openBasicCellNoteDialog(row, rowIndex, col)">
                              <span v-if="hasBasicCellNote(row, rowIndex, col.prop)" class="detail-note-marker"></span>
                              <div class="cell-content" :style="{ justifyContent: isBasicValueRightAligned(col.prop) ? 'flex-end' : 'flex-start', textAlign: isBasicValueRightAligned(col.prop) ? 'right' : 'left' }">
                                <template v-if="col.prop === '总需求'">
                                  {{ formatValue(col.prop, calculateTotal(row)) }}
                                </template>
                                <template v-else-if="col.prop === '剩余需求'">
                                  {{ formatValue(col.prop, calculateRemainingTotal(row)) }}
                                </template>
                                <template v-else>
                                  {{ formatValue(col.prop, row[col.prop]) }}
                                </template>
                              </div>
                            </td>
                          </tr>
                        </tbody>
                      </table>
                    </div>
                    <div
                      v-if="basicFloatingTooltip.visible"
                      class="detail-note-floating-tooltip"
                      :style="{ left: `${basicFloatingTooltip.left}px`, top: `${basicFloatingTooltip.top}px` }">
                      <div class="detail-note-floating-tooltip__content">{{ basicFloatingTooltip.text }}</div>
                      <span class="detail-note-floating-tooltip__arrow"></span>
                    </div>
                    <div class="change-data-selection-status detail-selection-status" v-if="basicDataDisplay?.length">
                      <div class="detail-selection-summary-box">
                        <span>选中：{{ tableSelectionStats.rows }} 行 × {{ tableSelectionStats.cols }} 列</span>
                        <span class="change-data-selection-status__sep">|</span>
                        <span>选中：{{ tableSelectionStats.cells }} 格</span>
                        <span class="change-data-selection-status__sep">|</span>
                        <span>计数：{{ tableSelectionStats.numericCount }}</span>
                        <span class="change-data-selection-status__sep">|</span>
                        <span>求和：{{ tableSelectionStats.numericCount > 0 ? formatTableSelectionSum(tableSelectionStats.sum) : '—' }}</span>
                      </div>
                    </div>
                    <div class="bottom-bar" data-tab="basicData">
                      <div class="bottom-bar-left"></div>
                      <div class="pagination-container detail-pagination-right" data-tab="basicData">
                        <span class="pagination-total-text">共 {{ basicDataTotal }} 条</span>
                        <el-pagination
                          v-model:current-page="basicDataPageNum"
                          v-model:page-size="basicDataPageSize"
                          :page-sizes="[100, 300, 500]"
                          :total="basicDataTotal"
                          layout="sizes, prev, next, jumper"
                          @size-change="handleBasicDataPageSizeChange"
                          @current-change="handleBasicDataPageChange">
                        </el-pagination>
                      </div>
                    </div>
                  </div>
                </el-tab-pane>
                <el-dialog
                  v-model="basicCellNoteDialogVisible"
                  title="单元格备注"
                  width="680px"
                  :close-on-click-modal="true">
                  <div class="detail-note-meta">
                    <span>列：{{ basicCellNoteCurrentCell?.colProp || '-' }}</span>
                    <span>项目：{{ basicCellNoteCurrentCell?.projectName || '-' }}（{{ basicCellNoteCurrentCell?.projectCode || '-' }}）</span>
                  </div>
                  <div class="detail-note-add">
                    <el-input
                      v-model="basicCellNoteInput"
                      type="textarea"
                      :rows="3"
                      maxlength="1000"
                      show-word-limit
                      placeholder="请输入备注内容" />
                    <el-button type="primary" @click="addBasicCellNote" :loading="basicCellNoteSubmitting">新增备注</el-button>
                  </div>
                  <div class="detail-note-list" v-loading="basicCellNoteLoading">
                    <div v-if="!basicCellNotes.length" class="detail-note-empty">暂无备注</div>
                    <div v-for="note in basicCellNotes" :key="note.id" class="detail-note-item">
                      <div class="detail-note-item__meta">
                        <span>{{ formatBasicCellNoteTime(note.createdAt) }}</span>
                        <el-button link type="danger" @click="deleteBasicCellNote(note.id)">删除</el-button>
                      </div>
                      <div class="detail-note-item__content">{{ note.noteContent }}</div>
                    </div>
                  </div>
                </el-dialog>
                
                <!-- PCBA项目基础数据 -->
                <el-tab-pane label="PCBA项目基础数据" name="pcbaData" :key="'tab-pcbaData'">
                  <div class="table-container" data-tab="pcbaData" v-if="activeTab === 'pcbaData' && !switchingTab">
                    <el-table
                      :key="`pcba-${pcbaDataDisplay?.length || 0}-${sortTableKey}`"
                      :data="pcbaDataDisplay"
                      class="table-pcba-data"
                      border
                      height="calc(100vh - 220px)"
                      table-layout="fixed"
                      :show-overflow-tooltip="true"
                      style="width: 100%;"
                      :header-cell-style="getHeaderCellStyle"
                      :cell-style="getCellStyle"
                      @sort-change="handleTableSortChange"
                      @cell-mousedown="(row, column, cell, event) => onTableCellMouseDown('pcbaData', pcbaDataDisplay, row, column, cell, event)"
                      @cell-mouse-enter="(row, column, cell) => onTableCellMouseEnter('pcbaData', pcbaDataDisplay, row, column, cell)"
                      @header-dragend="(newWidth, _d, column) => saveColumnWidth('pcbaData', column?.property, newWidth)">
                      <el-table-column type="index" label="序号" width="36" align="center" fixed="left" :index="(index) => (pcbaDataPageNum - 1) * pcbaDataPageSize + index + 1"></el-table-column>
                      <!-- 前 9 列：项目 ~ PCB料号 -->
                      <el-table-column
                        v-for="(col, index) in pcbaDataFirstCols"
                        :key="`pcba-${col.prop}-${index}`"
                        :prop="col.prop"
                        :label="col.label"
                        :column-key="col.prop"
                        :sortable="false"
                        :width="getDisplayColumnWidth('pcbaData', col)"
                        :align="col.align || 'center'"
                        :fixed="['项目', '项目号'].includes(col.prop) ? 'left' : false"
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
                          v-for="(col, idx) in pcbaDataMFGCols"
                          :key="`pcba-mfg-${col.prop}-${idx}`"
                          :prop="col.prop"
                          :label="col.label"
                          :column-key="col.prop"
                          :sortable="false"
                          :width="getDisplayColumnWidth('pcbaData', col)"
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
                          v-for="(col, idx) in pcbaDataRDCols"
                          :key="`pcba-rd-${col.prop}-${idx}`"
                          :prop="col.prop"
                          :label="col.label"
                          :column-key="col.prop"
                          :sortable="false"
                          :width="getDisplayColumnWidth('pcbaData', col)"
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
                    </el-table>
                    <div class="pagination-container" data-tab="pcbaData">
                      <el-pagination
                        v-model:current-page="pcbaDataPageNum"
                        v-model:page-size="pcbaDataPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="pcbaDataTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="handlePcbaDataPageSizeChange"
                        @current-change="handlePcbaDataPageChange">
                      </el-pagination>
                    </div>
                  </div>
                </el-tab-pane>
                
                <!-- BOM清单基础数据 -->
                <el-tab-pane label="BOM清单基础数据" name="bomData" :key="'tab-bomData'">
                  <div class="table-container" data-tab="bomData" v-if="activeTab === 'bomData' && !switchingTab">
                    <el-table
                      :key="`bom-${bomDataDisplay?.length || 0}-${sortTableKey}`"
                      :data="bomDataDisplay"
                      class="table-bom-data"
                      border
                      height="calc(100vh - 220px)"
                      :header-cell-style="getHeaderCellStyle"
                      :cell-style="getCellStyle"
                      table-layout="fixed"
                      :show-overflow-tooltip="true"
                      style="width: 100%;"
                      @sort-change="handleTableSortChange"
                      @cell-mousedown="(row, column, cell, event) => onTableCellMouseDown('bomData', bomDataDisplay, row, column, cell, event)"
                      @cell-mouse-enter="(row, column, cell) => onTableCellMouseEnter('bomData', bomDataDisplay, row, column, cell)"
                      @header-dragend="(newWidth, _d, column) => saveColumnWidth('bomData', column?.property, newWidth)">
                      <el-table-column type="index" label="序号" width="36" align="center" fixed="left" :index="(index) => (bomDataPageNum - 1) * bomDataPageSize + index + 1"></el-table-column>
                      <el-table-column
                        v-for="(col, index) in availableColumns"
                        :key="`bom-${col.prop}-${index}`"
                        :prop="col.prop"
                        :column-key="col.prop"
                        :sortable="false"
                        :align="col.align || 'center'"
                        :width="getDisplayColumnWidth('bomData', col)"
                        :fixed="index < 3 ? 'left' : false"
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
                            :filter-keys="getBomHeaderFilterKeys(col.prop)"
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
                    </el-table>
                    <div class="pagination-container" data-tab="bomData">
                      <el-pagination
                        v-model:current-page="bomDataPageNum"
                        v-model:page-size="bomDataPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="bomDataTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="handleBomDataPageSizeChange"
                        @current-change="handleBomDataPageChange">
                      </el-pagination>
                    </div>
                  </div>
                </el-tab-pane>
                
                <!-- 报表链接 -->
                <el-tab-pane name="reportLink">
                  <template #label>
                    <span 
                      style="cursor: pointer; display: inline-block; width: 100%; height: 100%;" 
                      @click.stop="openReportInNewTab">
                      报表
                    </span>
                  </template>
                </el-tab-pane>
              </el-tabs>
          
              <!-- 删除类型选择对话框 -->
              <el-dialog 
                v-model="deleteTypeDialogVisible"
                width="500px"
                :close-on-click-modal="false"
                title="请选择要删除的数据类型">
                <div style="display: flex; flex-direction: column; gap: 15px; padding: 20px;">
                  <el-button 
                    type="primary" 
                    size="large" 
                    @click="selectDeleteType('optical')"
                    style="height: 60px; font-size: 16px; width: 100%; position: relative; margin: 0;">
                    <span style="display: flex; align-items: center; justify-content: center; width: 100%;">
                      <el-icon style="margin-right: 8px;"><Monitor /></el-icon>
                      光学投产基础数据
                    </span>
                  </el-button>
                  <el-button 
                    type="success" 
                    size="large" 
                    @click="selectDeleteType('pcba')"
                    style="height: 60px; font-size: 16px; width: 100%; position: relative; margin: 0;">
                    <span style="display: flex; align-items: center; justify-content: center; width: 100%;">
                      <el-icon style="margin-right: 8px;"><Connection /></el-icon>
                      PCBA项目基础数据
                    </span>
                  </el-button>
                  <el-button 
                    type="warning" 
                    size="large" 
                    @click="selectDeleteType('bom')"
                    style="height: 60px; font-size: 16px; width: 100%; position: relative; margin: 0;">
                    <span style="display: flex; align-items: center; justify-content: center; width: 100%;">
                      <el-icon style="margin-right: 8px;"><List /></el-icon>
                      BOM清单基础数据
                    </span>
                  </el-button>
                </div>
              </el-dialog>
          
              <!-- 删除项目对话框 -->
              <el-dialog 
                v-model="deleteProjectDialogVisible"
                title="删除项目"
                width="80%"
                :close-on-click-modal="false">
                <el-table
                  :data="allProjectsData"
                  border
                  height="400px"
                  @selection-change="handleDeleteProjectSelectionChange">
                  <el-table-column type="selection" width="55" align="center"></el-table-column>
                  <el-table-column label="归类项目" prop="归类项目" width="150" align="center"></el-table-column>
                  <el-table-column label="项目" prop="项目" width="150" align="center"></el-table-column>
                  <el-table-column label="项目号" prop="项目号" width="150" align="center"></el-table-column>
                  <el-table-column label="PM" prop="PM" width="120" align="center"></el-table-column>
                  <el-table-column label="MC" prop="MC" width="120" align="center"></el-table-column>
                  <el-table-column label="工厂" prop="工厂" width="120" align="center"></el-table-column>
                  <el-table-column label="PIC" prop="PIC" width="120" align="center"></el-table-column>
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
                    确认删除 ({{ deleteProjectSelectedRows.length }})
                  </el-button>
                </template>
              </el-dialog>
          
              <!-- 删除PCBA项目对话框 -->
              <el-dialog 
                v-model="deletePCBADialogVisible"
                title="删除PCBA项目"
                width="80%"
                :close-on-click-modal="false">
                <el-table
                  :data="allPCBAProjectsData"
                  border
                  height="400px"
                  @selection-change="handleDeletePCBASelectionChange">
                  <el-table-column type="selection" width="55" align="center"></el-table-column>
                  <el-table-column label="项目" prop="项目" width="200" align="center"></el-table-column>
                  <el-table-column label="项目号" prop="项目号" width="200" align="center"></el-table-column>
                  <el-table-column label="PCBA/EVB料号" prop="PCBA/EVB料号" width="200" align="center"></el-table-column>
                </el-table>
                <div style="margin-top: 16px;">
                  <el-alert
                    type="warning"
                    :closable="false"
                    show-icon>
                    请选择要删除的PCBA项目，删除后该项目的所有数据将被永久删除，此操作不可恢复。
                  </el-alert>
                </div>
                <template #footer>
                  <el-button @click="closePCBADeleteDialog">取消</el-button>
                  <el-button 
                    type="danger" 
                    @click="confirmDeletePCBAProjects"
                    :loading="isDeletingPCBA"
                    :disabled="deletePCBASelectedRows.length === 0 || isDeletingPCBA">
                    确认删除 ({{ deletePCBASelectedRows.length }})
                  </el-button>
                </template>
              </el-dialog>
          
          
              <!-- 选择导入类型对话框 -->
              <el-dialog 
                v-model="importTypeDialogVisible"
                width="500px"
                :close-on-click-modal="false"
                title="请选择导入类型">
                <div style="display: flex; flex-direction: column; gap: 15px; padding: 20px;">
                  <el-button 
                    type="primary" 
                    size="large" 
                    @click="selectImportType('optical')"
                    style="height: 60px; font-size: 16px; width: 100%; position: relative; margin: 0;">
                    <span style="display: flex; align-items: center; justify-content: center; width: 100%;">
                      <el-icon style="margin-right: 8px;"><Monitor /></el-icon>
                      光学投产项目
                    </span>
                  </el-button>
                  <el-button 
                    type="success" 
                    size="large" 
                    @click="selectImportType('pcba')"
                    style="height: 60px; font-size: 16px; width: 100%; position: relative; margin: 0;">
                    <span style="display: flex; align-items: center; justify-content: center; width: 100%;">
                      <el-icon style="margin-right: 8px;"><Cpu /></el-icon>
                      PCBA项目
                    </span>
                  </el-button>
                  <el-button 
                    type="warning" 
                    size="large" 
                    @click="selectImportType('bom')"
                    style="height: 60px; font-size: 16px; width: 100%; position: relative; margin: 0;">
                    <span style="display: flex; align-items: center; justify-content: center; width: 100%;">
                      <el-icon style="margin-right: 8px;"><DocumentCopy /></el-icon>
                      BOM清单
                    </span>
                  </el-button>
                </div>
              </el-dialog>
          
              <!-- 导入光学项目对话框 -->
              <el-dialog 
                v-model="importProjectDialogVisible"
                width="95%"
                :close-on-click-modal="false"
                top="2vh"
                class="excel-dialog">
                <template #header>
                  <div class="dialog-header-custom">
                    <span class="dialog-title">导入光学项目</span>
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
                    提示：单击单元格编辑 | 方向键移动 | Tab/Enter 下一单元格 | Ctrl+C/V/Z 复制粘贴撤销 | 支持从Excel直接复制粘贴多行多列
                  </div>
                </div>
                
                <!-- 分页组件 -->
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
          
              <!-- 导入PCBA项目对话框 -->
              <el-dialog 
                v-model="importPCBADialogVisible"
                width="95%"
                :close-on-click-modal="false"
                top="2vh"
                class="excel-dialog">
                <template #header>
                  <div class="dialog-header-custom">
                    <span class="dialog-title">导入PCBA项目</span>
                    <div class="dialog-header-info">
                          <span class="row-count">共 {{ importPCBATableData?.length || 0 }} 行 × {{ importPCBAColumns?.length || 0 }} 列</span>
                    </div>
                  </div>
                </template>
                <div class="excel-editor-container">
                  <div class="excel-table-wrapper" ref="importPCBATableWrapper" @paste="handleImportPCBAPaste" @keydown="handleImportPCBAKeyDown">
                    <table class="excel-table" cellspacing="0" cellpadding="0">
                      <thead>
                        <!-- 一级表头行：前 9 列独立，PCBA库存/PCBA OPO 归 MFG，后四项归 RD -->
                        <tr>
                          <th class="index-header" rowspan="2" style="width: 50px; text-align: center;">序号</th>
                          <th class="action-header" rowspan="2" style="width: 60px;">操作</th>
                          <th
                            v-for="(col, index) in importPCBAColumns.slice(0, 9)"
                            :key="`import-pcba-header-${col.prop}-${index}`"
                            rowspan="2"
                            :style="{ width: (col.width || 150) + 'px', minWidth: (col.width || 150) + 'px' }">
                            {{ col.label }}
                          </th>
                          <th colspan="2" class="group-header" style="text-align: center;">MFG</th>
                          <th colspan="4" class="group-header" style="text-align: center;">RD</th>
                        </tr>
                        <!-- 二级表头行：仅 MFG / RD 下的子列 -->
                        <tr>
                          <th
                            v-for="(col, index) in importPCBAColumns.slice(9)"
                            :key="`import-pcba-sub-${col.prop}-${index}`"
                            :style="{ width: (col.width || 150) + 'px', minWidth: (col.width || 150) + 'px' }">
                            {{ col.label }}
                          </th>
                        </tr>
                      </thead>
                      <tbody>
                        <tr 
                          v-for="(row, rowIndex) in paginatedImportPCBATableData"
                          :key="`import-pcba-row-${getImportPCBAActualRowIndex(rowIndex)}`">
                          <td class="index-cell" style="text-align: center; background-color: #f5f7fa;">{{ getImportPCBAActualRowIndex(rowIndex) + 1 }}</td>
                          <td class="action-cell">
                            <div class="row-actions">
                              <el-tooltip content="向上插入一行" placement="top">
                                <el-button
                                  type="text"
                                  size="small"
                                  :icon="ArrowUp"
                                  @click.stop="insertImportPCBARowAbove(getImportPCBAActualRowIndex(rowIndex))"
                                  class="action-btn">
                                </el-button>
                              </el-tooltip>
                              <el-tooltip content="删除这一行" placement="top">
                                <el-button
                                  type="text"
                                  size="small"
                                  :icon="Delete"
                                  @click.stop="deleteImportPCBARow(getImportPCBAActualRowIndex(rowIndex))"
                                  class="action-btn delete-btn">
                                </el-button>
                              </el-tooltip>
                            </div>
                          </td>
                          <td
                            v-for="(col, colIndex) in importPCBAColumns"
                            :key="`import-pcba-cell-${rowIndex}-${colIndex}`"
                            :class="{ 
                              'editing': importPCBAEditingCell.rowIndex === getImportPCBAActualRowIndex(rowIndex) && importPCBAEditingCell.colIndex === colIndex,
                              'selected': importPCBASelectedCell.rowIndex === getImportPCBAActualRowIndex(rowIndex) && importPCBASelectedCell.colIndex === colIndex
                            }"
                            @click="startImportPCBAEdit(getImportPCBAActualRowIndex(rowIndex), colIndex, col.prop)"
                            @keydown="handleImportPCBACellKeyDown($event, getImportPCBAActualRowIndex(rowIndex), colIndex)">
                            <div class="cell-content" v-if="importPCBAEditingCell.rowIndex !== getImportPCBAActualRowIndex(rowIndex) || importPCBAEditingCell.colIndex !== colIndex">
                              {{ row[col.prop] || '' }}
                            </div>
                            <input
                              v-else
                              ref="importPCBACellInput"
                              class="cell-input"
                              type="text"
                              v-model="row[col.prop]"
                              @blur="stopImportPCBAEdit"
                              @keydown.enter.prevent="moveToImportPCBANextCell(getImportPCBAActualRowIndex(rowIndex), colIndex, true)"
                              @keydown.tab.prevent="moveToImportPCBANextCell(getImportPCBAActualRowIndex(rowIndex), colIndex, false)"
                              @keydown.esc="stopImportPCBAEdit"
                              @keydown.arrow-up.prevent="moveToImportPCBACell(getImportPCBAActualRowIndex(rowIndex) - 1, colIndex)"
                              @keydown.arrow-down.prevent="moveToImportPCBACell(getImportPCBAActualRowIndex(rowIndex) + 1, colIndex)"
                              @keydown.arrow-left.prevent="moveToImportPCBACell(getImportPCBAActualRowIndex(rowIndex), colIndex - 1)"
                              @keydown.arrow-right.prevent="moveToImportPCBACell(getImportPCBAActualRowIndex(rowIndex), colIndex + 1)"
                            />
                          </td>
                        </tr>
                      </tbody>
                    </table>
                  </div>
                  <div class="excel-hint">
                    <el-icon><InfoFilled /></el-icon>
                    提示：单击单元格编辑 | 方向键移动 | Tab/Enter 下一单元格 | Ctrl+C/V/Z 复制粘贴撤销 | 支持从Excel直接复制粘贴多行多列
                  </div>
                </div>
                
                <!-- 分页组件 -->
                <div class="pagination-container" style="margin-top: 20px; display: flex; justify-content: center; padding: 0 20px;">
                  <el-pagination
                    v-model:current-page="importPCBAPageNum"
                    v-model:page-size="importPCBAPageSize"
                    :page-sizes="[100, 200, 500]"
                    :total="importPCBATableData.length"
                    layout="total, sizes, prev, pager, next, jumper"
                    @size-change="handleImportPCBAPageSizeChange"
                    @current-change="handleImportPCBAPageChange">
                  </el-pagination>
                </div>
                
                <template #footer>
                  <el-button @click="closeImportPCBADialog">取消</el-button>
                  <el-button 
                    type="primary" 
                    @click="confirmImportPCBA"
                    :loading="isImportingPCBA">
                    {{ isImportingPCBA ? '导入中...' : '确认导入' }}
                  </el-button>
                </template>
              </el-dialog>
          
              <!-- 导入BOM清单对话框 -->
              <el-dialog 
                v-model="importBOMDialogVisible"
                width="95%"
                :close-on-click-modal="false"
                top="2vh"
                class="excel-dialog">
                <template #header>
                  <div class="dialog-header-custom">
                    <span class="dialog-title">导入BOM清单</span>
                    <div class="dialog-header-info">
                          <span class="row-count">共 {{ importBOMTableData?.length || 0 }} 行 × {{ importBOMColumns?.length || 0 }} 列</span>
                    </div>
                  </div>
                </template>
                <div class="excel-editor-container">
                  <div class="excel-table-wrapper" ref="importBOMTableWrapper" @paste="handleImportBOMPaste" @keydown="handleImportBOMKeyDown">
                    <table class="excel-table" cellspacing="0" cellpadding="0">
                      <thead>
                        <tr>
                          <th class="index-header" style="width: 50px; text-align: center;">序号</th>
                          <th class="action-header" style="width: 60px;">操作</th>
                          <th
                            v-for="(col, index) in importBOMColumns"
                            :key="`import-bom-header-${col.prop}-${index}`"
                            :style="{ width: (col.width || 120) + 'px', minWidth: (col.width || 120) + 'px' }">
                            <template v-if="Array.isArray(col.label)">
                              <div v-for="(line, idx) in col.label" :key="idx">{{ line }}</div>
                            </template>
                            <template v-else>
                              {{ col.label }}
                            </template>
                          </th>
                        </tr>
                      </thead>
                      <tbody>
                        <tr 
                          v-for="(row, rowIndex) in paginatedImportBOMTableData"
                          :key="`import-bom-row-${getImportBOMActualRowIndex(rowIndex)}`">
                          <td class="index-cell" style="text-align: center; background-color: #f5f7fa;">{{ getImportBOMActualRowIndex(rowIndex) + 1 }}</td>
                          <td class="action-cell">
                            <div class="row-actions">
                              <el-tooltip content="向上插入一行" placement="top">
                                <el-button
                                  type="text"
                                  size="small"
                                  :icon="ArrowUp"
                                  @click.stop="insertImportBOMRowAbove(getImportBOMActualRowIndex(rowIndex))"
                                  class="action-btn">
                                </el-button>
                              </el-tooltip>
                              <el-tooltip content="删除这一行" placement="top">
                                <el-button
                                  type="text"
                                  size="small"
                                  :icon="Delete"
                                  @click.stop="deleteImportBOMRow(getImportBOMActualRowIndex(rowIndex))"
                                  class="action-btn delete-btn">
                                </el-button>
                              </el-tooltip>
                            </div>
                          </td>
                          <td
                            v-for="(col, colIndex) in importBOMColumns"
                            :key="`import-bom-cell-${rowIndex}-${colIndex}`"
                            :class="{ 
                              'editing': importBOMEditingCell.rowIndex === getImportBOMActualRowIndex(rowIndex) && importBOMEditingCell.colIndex === colIndex,
                              'selected': importBOMSelectedCell.rowIndex === getImportBOMActualRowIndex(rowIndex) && importBOMSelectedCell.colIndex === colIndex,
                              'readonly': col.prop === '需求用量'
                            }"
                            @click="col.prop !== '需求用量' && startImportBOMEdit(getImportBOMActualRowIndex(rowIndex), colIndex, col.prop)"
                            @keydown="handleImportBOMCellKeyDown($event, getImportBOMActualRowIndex(rowIndex), colIndex)">
                            <div class="cell-content" v-if="col.prop === '需求用量' || importBOMEditingCell.rowIndex !== getImportBOMActualRowIndex(rowIndex) || importBOMEditingCell.colIndex !== colIndex">
                              {{ col.prop === '需求用量' ? calculateBOMRequiredQty(row) : (row[col.prop] || '') }}
                            </div>
                            <input
                              v-else
                              ref="importBOMCellInput"
                              class="cell-input"
                              type="text"
                              v-model="row[col.prop]"
                              @blur="stopImportBOMEdit"
                              @keydown.enter.prevent="moveToImportBOMNextCell(getImportBOMActualRowIndex(rowIndex), colIndex, true)"
                              @keydown.tab.prevent="moveToImportBOMNextCell(getImportBOMActualRowIndex(rowIndex), colIndex, false)"
                              @keydown.esc="stopImportBOMEdit"
                              @keydown.arrow-up.prevent="moveToImportBOMCell(getImportBOMActualRowIndex(rowIndex) - 1, colIndex)"
                              @keydown.arrow-down.prevent="moveToImportBOMCell(getImportBOMActualRowIndex(rowIndex) + 1, colIndex)"
                              @keydown.arrow-left.prevent="moveToImportBOMCell(getImportBOMActualRowIndex(rowIndex), colIndex - 1)"
                              @keydown.arrow-right.prevent="moveToImportBOMCell(getImportBOMActualRowIndex(rowIndex), colIndex + 1)"
                            />
                          </td>
                        </tr>
                      </tbody>
                    </table>
                  </div>
                  <div class="excel-hint">
                    <el-icon><InfoFilled /></el-icon>
                    提示：单击单元格编辑 | 方向键移动 | Tab/Enter 下一单元格 | Ctrl+C/V/Z 复制粘贴撤销 | 支持从Excel直接复制粘贴多行多列
                  </div>
                </div>
                
                <!-- 分页组件 -->
                <div class="pagination-container" style="margin-top: 20px; display: flex; justify-content: center; padding: 0 20px;">
                  <el-pagination
                    v-model:current-page="importBOMPageNum"
                    v-model:page-size="importBOMPageSize"
                    :page-sizes="[100, 200, 500]"
                    :total="importBOMTableData.length"
                    layout="total, sizes, prev, pager, next, jumper"
                    @size-change="handleImportBOMPageSizeChange"
                    @current-change="handleImportBOMPageChange">
                  </el-pagination>
                </div>
                
                <template #footer>
                  <div v-if="isImportingBOM" class="import-bom-progress" style="margin-bottom: 12px;">
                    <el-progress
                      :percentage="importBOMProgress"
                      :stroke-width="10"
                      :format="() => importBOMProgress + '%'"
                    />
                    <div class="import-bom-progress-text">{{ importBOMProgressText }}</div>
                  </div>
                  <el-button @click="closeImportBOMDialog" :disabled="isImportingBOM">取消</el-button>
                  <el-button 
                    type="primary" 
                    @click="confirmImportBOM"
                    :loading="isImportingBOM">
                    {{ isImportingBOM ? '导入中...' : '确认导入' }}
                  </el-button>
                </template>
              </el-dialog>
          
              <!-- 变更数据对话框 -->
              <el-dialog 
                v-model="addDataDialogVisible"
                width="95%"
                :close-on-click-modal="false"
                top="2vh"
                class="excel-dialog">
                <template #header>
                  <div class="dialog-header-custom">
                    <div class="dialog-title-with-buttons">
                      <span class="dialog-title">变更数据</span>
                      <div class="dialog-header-buttons">
                        <el-button type="primary" size="small" @click="fillChangeDataWithProjects" style="margin-right: 12px;">
                          查看项目
                        </el-button>
                        <el-button type="success" size="small" @click="fillDefaultData" style="margin-right: 12px;">
                          <el-icon><DocumentCopy /></el-icon>
                          填充默认数据
                        </el-button>
                      </div>
                    </div>
                    <span class="row-count">共 {{ editableTableData?.length || 0 }} 行 × {{ editableColumns?.length || 0 }} 列</span>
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
                            v-for="(col, index) in editableColumns"
                            :key="`header-${col.prop}-${index}`"
                            :style="{ width: (col.width || 120) + 'px', minWidth: (col.width || 120) + 'px' }">
                            {{ col.label }}
                          </th>
                        </tr>
                      </thead>
                      <tbody>
                        <tr 
                          v-for="(row, rowIndex) in editableTableData"
                          :key="`row-${rowIndex}`">
                          <td class="action-cell">
                            <div class="row-actions">
                              <el-tooltip content="向上插入一行" placement="top">
                                <el-button
                                  type="text"
                                  size="small"
                                  :icon="ArrowUp"
                                  @click.stop="insertChangeDataRowAbove(rowIndex)"
                                  class="action-btn">
                                </el-button>
                              </el-tooltip>
                              <el-tooltip content="删除这一行" placement="top">
                                <el-button
                                  type="text"
                                  size="small"
                                  :icon="Delete"
                                  @click.stop="deleteChangeDataRow(rowIndex)"
                                  class="action-btn delete-btn">
                                </el-button>
                              </el-tooltip>
                            </div>
                          </td>
                          <td class="row-header">
                            <span class="row-number">{{ rowIndex + 1 }}</span>
                          </td>
                          <td
                            v-for="(col, colIndex) in editableColumns"
                            :key="`cell-${rowIndex}-${colIndex}`"
                            :class="{ 
                              'editing': changeDataEditingCell.rowIndex === rowIndex && changeDataEditingCell.colIndex === colIndex,
                              'selected': changeDataSelectedCell.rowIndex === rowIndex && changeDataSelectedCell.colIndex === colIndex
                            }"
                            @click="startChangeDataEdit(rowIndex, colIndex, col.prop)"
                            @keydown="handleChangeDataCellKeyDown($event, rowIndex, colIndex)">
                            <div class="cell-content" v-if="changeDataEditingCell.rowIndex !== rowIndex || changeDataEditingCell.colIndex !== colIndex">
                              {{ row[col.prop] || '' }}
                            </div>
                            <input
                              v-else
                              ref="changeDataCellInput"
                              class="cell-input"
                              type="text"
                              v-model="row[col.prop]"
                              @blur="handleChangeDataCellBlur"
                              @keydown.enter.prevent.stop="handleChangeDataEnterKey"
                              @keydown.tab.prevent="moveToNextChangeDataCell(rowIndex, colIndex, false)"
                              @keydown.esc="stopChangeDataEdit"
                              @keydown.arrow-up.prevent="moveToChangeDataCell(rowIndex - 1, colIndex)"
                              @keydown.arrow-down.prevent="moveToChangeDataCell(rowIndex + 1, colIndex)"
                              @keydown.arrow-left.prevent="moveToChangeDataCell(rowIndex, colIndex - 1)"
                              @keydown.arrow-right.prevent="moveToChangeDataCell(rowIndex, colIndex + 1)"
                            />
                          </td>
                        </tr>
                      </tbody>
                    </table>
                  </div>
                  <div class="excel-hint">
                    <el-icon><InfoFilled /></el-icon>
                    提示:单击单元格编辑 | 方向键移动 | Tab 下一单元格 | Ctrl+C/V/Z 复制粘贴撤销 | 支持从Excel直接复制粘贴多行多列
                  </div>
                </div>
                
                <template #footer>
                  <el-button @click="closeAddDataDialog">取消</el-button>
                  <el-button 
                    type="primary" 
                    @click="confirmAddData"
                    :loading="isSubmittingChangeData">
                    {{ isSubmittingChangeData ? '提交中...' : '确认' }}
                  </el-button>
                </template>
              </el-dialog>
          
            </div>
        </div>
        <div v-show="activeModule === 'report'" class="lplan-inline-report">
            <div class="lplan-container" :class="{ 'merged-mode': mergedMode }">
              <!-- 顶部工具栏 -->
              <div class="top-toolbar">
                <div class="toolbar-content">
                  <div class="toolbar-section">
                    <span class="label">年份：</span>
                    <el-date-picker
                      v-model="rpt_queryYear"
                      type="year"
                      size="small" 
                      format="YYYY"
                      value-format="YYYY"
                      placeholder="年份"
                      style="width: 120px;"
                      @change="rpt_handleYearChange"
                      clearable>
                    </el-date-picker>
                    <el-button-group size="small" class="optical-plan-type-btns">
                      <el-button
                        :type="rpt_currentPlanType === 'month' ? 'primary' : 'default'"
                        @click="rpt_switchOpticalPlanType('month')">
                        月
                      </el-button>
                      <el-button
                        :type="rpt_currentPlanType === 'week' ? 'primary' : 'default'"
                        @click="rpt_switchOpticalPlanType('week')">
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
                          v-for="(filter, index) in rpt_filterConditions" 
                          :key="index" 
                          class="filter-item">
                          <el-select 
                            v-model="filter.column"
                            size="small" 
                            placeholder="选择表头"
                            style="width: 140px;"
                            clearable>
                            <el-option
                              v-for="col in rpt_availableColumns"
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
                            v-if="index === rpt_filterConditions.length - 1"
                            type="primary"
                            size="small"
                            :icon="Plus"
                            circle
                            style="margin-left: 8px;"
                            @click="rpt_addFilterCondition">
                          </el-button>
                          <el-button
                            v-else
                            type="danger"
                            size="small"
                            :icon="Close"
                            circle
                            style="margin-left: 8px;"
                            @click="rpt_removeFilterCondition(index)">
                          </el-button>
                        </div>
                      </div>
                    </div>
                    <!-- 排序区域 -->
                    <div class="toolbar-section sort-section">
                      <span class="label">排序：</span>
                      <div class="sort-conditions">
                        <div v-if="rpt_sortRules.length === 0" class="sort-item">
                          <span class="sort-none-tip">不排序</span>
                          <el-button type="primary" size="small" :icon="Plus" circle @click="rpt_addSortRule"> </el-button>
                        </div>
                        <div
                          v-for="(rule, index) in rpt_sortRules"
                          :key="index"
                          class="sort-item">
                          <span class="sort-order-label">第{{ index + 1 }}排序</span>
                          <el-select
                            :model-value="rule.column"
                            @update:model-value="(val) => rpt_setSortColumn(index, val)"
                            size="small"
                            placeholder="选择表头"
                            style="width: 140px;"
                            clearable>
                            <el-option
                              v-for="col in rpt_availableColumns"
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
                              @click="rpt_setSortOrder(index, 'asc')">
                            </el-button>
                            <el-button
                              :type="rule.column && rule.order === 'desc' ? 'primary' : 'default'"
                              size="small"
                              :icon="ArrowDown"
                              circle
                              title="倒序"
                              class="sort-order-btn"
                              @click="rpt_setSortOrder(index, 'desc')">
                            </el-button>
                          </div>
                          <el-button
                            v-if="index === rpt_sortRules.length - 1"
                            type="primary"
                            size="small"
                            :icon="Plus"
                            circle
                            style="margin-left: 4px;"
                            @click="rpt_addSortRule">
                          </el-button>
                          <el-button
                            v-else
                            type="danger"
                            size="small"
                            :icon="Close"
                            circle
                            style="margin-left: 4px;"
                            @click="rpt_removeSortRule(index)">
                          </el-button>
                        </div>
                      </div>
                    </div>
                  </div>
                  
                  <div class="toolbar-buttons-right">
                    <el-button type="primary" size="small" @click="rpt_handleQueryClick" class="query-trigger-btn">
                      <el-icon><Search /></el-icon>
                      查询
                    </el-button>
                    <el-button type="primary" size="small" @click="rpt_clearAllLplanFilters">
                      清除筛选
                    </el-button>
                    <el-button type="info" size="small" @click="rpt_exportCurrentTabData" class="export-data-btn">
                      <el-icon><Download /></el-icon>
                      导出数据
                    </el-button>
                  </div>
                </div>
              </div>
          
              <!-- Tab切换 -->
              <el-tabs v-model="rpt_activeTab" class="lplan-tabs" @tab-click="rpt_handleTabClick">
                <!-- 基础数据链接 -->
                <el-tab-pane name="baseLink">
                  <template #label>
                    <span 
                      style="cursor: pointer; display: inline-block; width: 100%; height: 100%;" 
                      @click.stop="rpt_openBaseInNewTab">
                      基础数据
                    </span>
                  </template>
                </el-tab-pane>
                
                <!-- 光学投产计划：一个 Tab，由 [月][周] 按钮控制显示周表或月表 -->
                <el-tab-pane :label="rpt_planViewType === 'week' ? '光学投产计划-周' : '光学投产计划-月'" name="opticalPlan">
                  <!-- 周：选中周时显示 -->
                  <div class="table-container" data-tab="partSummaryWeek" v-show="rpt_planViewType === 'week'">
                    <div class="excel-table-wrapper detail-excel-wrapper">
                      <table class="excel-table" cellspacing="0" cellpadding="0">
                        <thead>
                          <tr>
                            <th class="row-header">序号</th>
                            <th
                              v-for="(col, colIndex) in (rpt_partSummaryWeekColumns || [])"
                              :key="`psw-head-${col.prop}-${colIndex}`"
                              @click="!rpt_isLplanPeriodTableHeaderColumn(col.prop) && rpt_handleLplanHeaderSortClick(col.prop)">
                              <div class="excel-th-with-filter">
                                <span class="excel-th-label">{{ col.label }}</span>
                              </div>
                            </th>
                          </tr>
                        </thead>
                        <tbody>
                          <tr v-for="(row, rowIndex) in rpt_partSummaryWeekDisplayData" :key="`psw-row-${rowIndex}`">
                            <td
                              class="row-header"
                              @mousedown="onGridCellMouseDown('rpt_opticalPlan_week', rowIndex, 0, $event)"
                              @mouseenter="onGridCellMouseEnter('rpt_opticalPlan_week', rowIndex, 0)">
                              <span class="row-number">{{ (rpt_partSummaryWeekPageNum - 1) * rpt_partSummaryWeekPageSize + rowIndex + 1 }}</span>
                            </td>
                            <td
                              v-for="(col, colIndex) in (rpt_partSummaryWeekColumns || [])"
                              :key="`psw-cell-${rowIndex}-${col.prop}`"
                              :class="{ selected: isCellInSelectionRange('rpt_opticalPlan_week', rowIndex, colIndex + 1) }"
                              @mousedown="onGridCellMouseDown('rpt_opticalPlan_week', rowIndex, colIndex + 1, $event)"
                              @mouseenter="onGridCellMouseEnter('rpt_opticalPlan_week', rowIndex, colIndex + 1)">
                              <div class="cell-content">
                                <template v-if="col.prop === '总需求'">{{ rpt_formatValue(col.prop, rpt_calculateTotal(row)) }}</template>
                                <template v-else>{{ rpt_formatValue(col.prop, row[col.prop]) }}</template>
                              </div>
                            </td>
                          </tr>
                        </tbody>
                      </table>
                    </div>
                    <div class="pagination-container" data-tab="partSummaryWeek">
                      <el-pagination
                        v-model:current-page="rpt_partSummaryWeekPageNum"
                        v-model:page-size="rpt_partSummaryWeekPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="rpt_partSummaryWeekTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="rpt_handlePartSummaryWeekPageSizeChange"
                        @current-change="rpt_handlePartSummaryWeekPageChange">
                      </el-pagination>
                    </div>
                  </div>
                  <!-- 月：选中月时显示 -->
                  <div class="table-container" data-tab="partSummaryMonth" v-show="rpt_planViewType === 'month'">
                    <div class="excel-table-wrapper detail-excel-wrapper">
                      <table class="excel-table" cellspacing="0" cellpadding="0">
                        <thead>
                          <tr>
                            <th class="row-header">序号</th>
                            <th
                              v-for="(col, colIndex) in (rpt_partSummaryMonthColumns || [])"
                              :key="`psm-head-${col.prop}-${colIndex}`"
                              @click="!rpt_isLplanPeriodTableHeaderColumn(col.prop) && rpt_handleLplanHeaderSortClick(col.prop)">
                              <div class="excel-th-with-filter">
                                <span class="excel-th-label">{{ col.label }}</span>
                              </div>
                            </th>
                          </tr>
                        </thead>
                        <tbody>
                          <tr v-for="(row, rowIndex) in rpt_partSummaryMonthDisplayData" :key="`psm-row-${rowIndex}`">
                            <td
                              class="row-header"
                              @mousedown="onGridCellMouseDown('rpt_opticalPlan_month', rowIndex, 0, $event)"
                              @mouseenter="onGridCellMouseEnter('rpt_opticalPlan_month', rowIndex, 0)">
                              <span class="row-number">{{ (rpt_partSummaryMonthPageNum - 1) * rpt_partSummaryMonthPageSize + rowIndex + 1 }}</span>
                            </td>
                            <td
                              v-for="(col, colIndex) in (rpt_partSummaryMonthColumns || [])"
                              :key="`psm-cell-${rowIndex}-${col.prop}`"
                              :class="{ selected: isCellInSelectionRange('rpt_opticalPlan_month', rowIndex, colIndex + 1) }"
                              @mousedown="onGridCellMouseDown('rpt_opticalPlan_month', rowIndex, colIndex + 1, $event)"
                              @mouseenter="onGridCellMouseEnter('rpt_opticalPlan_month', rowIndex, colIndex + 1)">
                              <div class="cell-content">
                                <template v-if="col.prop === '总需求'">{{ rpt_formatValue(col.prop, rpt_calculateTotal(row)) }}</template>
                                <template v-else-if="col.prop === '当月过期'">{{ rpt_formatValue(col.prop, rpt_aggregateOpticalExpiredWeeksCurrentMonth(row)) }}</template>
                                <template v-else-if="col.prop === 'Total-26'">{{ rpt_formatValue(col.prop, rpt_getOpticalTotal26(row)) }}</template>
                                <template v-else-if="col.prop.endsWith('月')">{{ rpt_formatValue(col.prop, rpt_aggregateWeekToMonth(row, col.prop)) }}</template>
                                <template v-else>{{ rpt_formatValue(col.prop, row[col.prop]) }}</template>
                              </div>
                            </td>
                          </tr>
                        </tbody>
                      </table>
                    </div>
                    <div class="pagination-container" data-tab="partSummaryMonth">
                      <el-pagination
                        v-model:current-page="rpt_partSummaryMonthPageNum"
                        v-model:page-size="rpt_partSummaryMonthPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="rpt_partSummaryMonthTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="rpt_handlePartSummaryMonthPageSizeChange"
                        @current-change="rpt_handlePartSummaryMonthPageChange">
                      </el-pagination>
                    </div>
                  </div>
                </el-tab-pane>
          
                <!-- PCBA投产计划：同光学，[月][周] 切换表头（周=48周，月=12月每四周归属），其他表头不变 -->
                <el-tab-pane :label="rpt_planViewType === 'week' ? 'PCBA投产计划(前置两周)-周' : 'PCBA投产计划(前置两周)-月'" name="pcbaPlan">
                  <div class="table-container" data-tab="pcbaPlan" v-show="rpt_activeTab === 'pcbaPlan'">
                    <el-table
                      :key="`pcba-plan-${rpt_planViewType}-${rpt_pcbaPlanDisplayColumns?.length || 0}-${rpt_sortTableKey}`"
                      :data="rpt_pcbaDataDisplay"
                      class="table-pcba-plan"
                      border
                      height="calc(100vh - 220px)"
                      :header-cell-style="rpt_getPcbaHeaderCellStyle"
                      :cell-style="rpt_getPcbaCellStyle"
                      table-layout="fixed"
                      :show-overflow-tooltip="true"
                      style="width: 100%;"
                      @sort-change="rpt_handleTableSortChange"
                      @cell-mousedown="(row, column, cell, event) => onTableCellMouseDown('rpt_pcbaPlan', rpt_pcbaDataDisplay, row, column, cell, event)"
                      @cell-mouse-enter="(row, column, cell) => onTableCellMouseEnter('rpt_pcbaPlan', rpt_pcbaDataDisplay, row, column, cell)">
                      <el-table-column type="index" label="序号" width="36" align="center" fixed="left" :index="(index) => (rpt_pcbaDataPageNum - 1) * rpt_pcbaDataPageSize + index + 1"></el-table-column>
                      <!-- 前 9 列：项目 ~ PCB料号 -->
                      <el-table-column
                        v-for="(col, index) in rpt_pcbaPlanFirstCols"
                        :key="`pcba-plan-${col.prop}-${index}`"
                        :prop="col.prop"
                        :label="col.label"
                        :column-key="col.prop"
                        :sortable="false"
                        :width="rpt_getHeaderAutoWidth(col.label)"
                        :align="col.align || 'center'"
                        :fixed="index < 2 ? 'left' : false"
                        show-overflow-tooltip>
                        <template #header>
                          <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                          <LplanColumnHeaderFilter
                            v-else
                            :column-prop="col.prop"
                            :label="col.label"
                            :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                            :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                            :selected-values="rpt_getColumnFilteredValues(col.prop)"
                            :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                            @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                            @filter-commit="rpt_commitLplanHeaderColumnFilter"
                          />
                        </template>
                        <template #default="{ row }">
                          <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, row[col.prop]) }}
                          </span>
                        </template>
                      </el-table-column>
                      <!-- 一级表头 MFG：PCBA库存、PCBA OPO -->
                      <el-table-column label="MFG" align="center" header-align="center" header-cell-class-name="pcba-group-header">
                        <el-table-column
                          v-for="(col, idx) in rpt_pcbaPlanMFGCols"
                          :key="`pcba-mfg-${col.prop}-${idx}`"
                          :prop="col.prop"
                          :label="col.label"
                          :column-key="col.prop"
                          :sortable="false"
                          :width="rpt_getHeaderAutoWidth(col.label)"
                          align="center"
                          show-overflow-tooltip>
                          <template #header>
                            <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                            <LplanColumnHeaderFilter
                              v-else
                              :column-prop="col.prop"
                              :label="col.label"
                              :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                              :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                              :selected-values="rpt_getColumnFilteredValues(col.prop)"
                              :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                              @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                              @filter-commit="rpt_commitLplanHeaderColumnFilter"
                            />
                          </template>
                          <template #default="{ row }">
                            <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                              {{ rpt_formatValue(col.prop, row[col.prop]) }}
                            </span>
                          </template>
                        </el-table-column>
                      </el-table-column>
                      <!-- 一级表头 RD：PCBA库存、PCBA OPO、PCB库存、PCB OPO -->
                      <el-table-column label="RD" align="center" header-align="center" header-cell-class-name="pcba-group-header">
                        <el-table-column
                          v-for="(col, idx) in rpt_pcbaPlanRDCols"
                          :key="`pcba-rd-${col.prop}-${idx}`"
                          :prop="col.prop"
                          :label="col.label"
                          :column-key="col.prop"
                          :sortable="false"
                          :width="rpt_getHeaderAutoWidth(col.label)"
                          align="center"
                          show-overflow-tooltip>
                          <template #header>
                            <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                            <LplanColumnHeaderFilter
                              v-else
                              :column-prop="col.prop"
                              :label="col.label"
                              :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                              :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                              :selected-values="rpt_getColumnFilteredValues(col.prop)"
                              :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                              @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                              @filter-commit="rpt_commitLplanHeaderColumnFilter"
                            />
                          </template>
                          <template #default="{ row }">
                            <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                              {{ rpt_formatValue(col.prop, row[col.prop]) }}
                            </span>
                          </template>
                        </el-table-column>
                      </el-table-column>
                      <!-- 其余列：周/月 + 本月过期 + Total-25/26 -->
                      <el-table-column
                        v-for="(col, index) in rpt_pcbaPlanRestCols"
                        :key="`pcba-plan-${col.prop}-${index}`"
                        :prop="col.prop"
                        :label="col.label"
                        :column-key="col.prop"
                        :sortable="false"
                        :width="rpt_isDateRelatedColumn(col.prop) ? rpt_getColumnWidth(col) : rpt_getHeaderAutoWidth(col.label)"
                        :align="col.align || 'center'"
                        show-overflow-tooltip>
                        <template #header>
                          <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                          <LplanColumnHeaderFilter
                            v-else
                            :column-prop="col.prop"
                            :label="col.label"
                            :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                            :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                            :selected-values="rpt_getColumnFilteredValues(col.prop)"
                            :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                            @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                            @filter-commit="rpt_commitLplanHeaderColumnFilter"
                          />
                        </template>
                        <template #default="{ row }">
                          <span v-if="col.prop && col.prop.includes('`')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_getOpticalWeekValuePre2Weeks(row, col.prop)) }}
                          </span>
                          <span v-else-if="col.prop === '本月过期'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_aggregatePcbaExpiredWeeksCurrentMonth(row)) }}
                          </span>
                          <span v-else-if="col.prop && col.prop.endsWith('月')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_aggregatePcbaWeekToMonth(row, col.prop)) }}
                          </span>
                          <span v-else-if="col.prop === 'Total-25'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_getPcbaTotal25(row)) }}
                          </span>
                          <span v-else-if="col.prop === 'Total-26'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_getPcbaTotal26(row)) }}
                          </span>
                          <span v-else style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, row[col.prop]) }}
                          </span>
                        </template>
                      </el-table-column>
                      <!-- 仅周报表：一级表头 PCBA投产-光学投产，二级 校验-25、校验-26 -->
                      <el-table-column v-if="rpt_planViewType === 'week'" label="PCBA投产-光学投产" align="center" header-align="center" header-cell-class-name="pcba-group-header">
                        <el-table-column prop="校验-25" label="校验-25" width="100" align="center" show-overflow-tooltip>
                          <template #default="{ row }">
                            <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                              {{ rpt_formatValue('校验-25', rpt_getPcbaVerify25(row)) }}
                            </span>
                          </template>
                        </el-table-column>
                        <el-table-column prop="校验-26" label="校验-26" width="100" align="center" show-overflow-tooltip>
                          <template #default="{ row }">
                            <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                              {{ rpt_formatValue('校验-26', rpt_getPcbaVerify26(row)) }}
                            </span>
                          </template>
                        </el-table-column>
                      </el-table-column>
                      <!-- 仅周报表：最后差异（与 PCBA投产-光学投产 同级，不分一二级） -->
                      <el-table-column v-if="rpt_planViewType === 'week'" prop="最后差异" label="最后差异" width="100" align="center" show-overflow-tooltip>
                        <template #default="{ row }">
                          <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue('最后差异', rpt_getPcbaVerifyTotal(row)) }}
                          </span>
                        </template>
                      </el-table-column>
                    </el-table>
                    <div class="pagination-container" data-tab="pcbaPlan">
                      <el-pagination
                        v-model:current-page="rpt_pcbaDataPageNum"
                        v-model:page-size="rpt_pcbaDataPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="rpt_pcbaDataTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="rpt_handlePcbaDataPageSizeChange"
                        @current-change="rpt_handlePcbaDataPageChange">
                      </el-pagination>
                    </div>
                  </div>
                </el-tab-pane>
          
                <!-- PCBA投产计划-周/月：表头与前置两周版一致，数据原汁原味匹配光学投产计划（无前置两周） -->
                <el-tab-pane :label="rpt_planViewType === 'week' ? 'PCBA投产计划-周' : 'PCBA投产计划-月'" name="pcbaPlanRaw">
                  <div class="table-container" data-tab="pcbaPlanRaw" v-show="rpt_activeTab === 'pcbaPlanRaw'">
                    <el-table
                      :key="`pcba-plan-raw-${rpt_planViewType}-${rpt_pcbaPlanRawDisplayColumns?.length || 0}-${rpt_sortTableKey}`"
                      :data="rpt_pcbaDataRawDisplay"
                      class="table-pcba-plan"
                      border
                      height="calc(100vh - 220px)"
                      :header-cell-style="rpt_getPcbaHeaderCellStyle"
                      :cell-style="rpt_getPcbaCellStyle"
                      table-layout="fixed"
                      :show-overflow-tooltip="true"
                      style="width: 100%;"
                      @sort-change="rpt_handleTableSortChange"
                      @cell-mousedown="(row, column, cell, event) => onTableCellMouseDown('rpt_pcbaPlanRaw', rpt_pcbaDataRawDisplay, row, column, cell, event)"
                      @cell-mouse-enter="(row, column, cell) => onTableCellMouseEnter('rpt_pcbaPlanRaw', rpt_pcbaDataRawDisplay, row, column, cell)">
                      <el-table-column type="index" label="序号" width="36" align="center" fixed="left" :index="(index) => (rpt_pcbaDataRawPageNum - 1) * rpt_pcbaDataRawPageSize + index + 1"></el-table-column>
                      <el-table-column
                        v-for="(col, index) in rpt_pcbaPlanRawFirstCols"
                        :key="`pcba-plan-raw-${col.prop}-${index}`"
                        :prop="col.prop"
                        :label="col.label"
                        :column-key="col.prop"
                        :sortable="false"
                        :width="rpt_getHeaderAutoWidth(col.label)"
                        :align="col.align || 'center'"
                        :fixed="index < 2 ? 'left' : false"
                        show-overflow-tooltip>
                        <template #header>
                          <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                          <LplanColumnHeaderFilter
                            v-else
                            :column-prop="col.prop"
                            :label="col.label"
                            :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                            :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                            :selected-values="rpt_getColumnFilteredValues(col.prop)"
                            :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                            @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                            @filter-commit="rpt_commitLplanHeaderColumnFilter"
                          />
                        </template>
                        <template #default="{ row }">
                          <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, row[col.prop]) }}
                          </span>
                        </template>
                      </el-table-column>
                      <el-table-column label="MFG" align="center" header-align="center" header-cell-class-name="pcba-group-header">
                        <el-table-column
                          v-for="(col, idx) in rpt_pcbaPlanRawMFGCols"
                          :key="`pcba-raw-mfg-${col.prop}-${idx}`"
                          :prop="col.prop"
                          :label="col.label"
                          :column-key="col.prop"
                          :sortable="false"
                          :width="rpt_getHeaderAutoWidth(col.label)"
                          align="center"
                          show-overflow-tooltip>
                          <template #header>
                            <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                            <LplanColumnHeaderFilter
                              v-else
                              :column-prop="col.prop"
                              :label="col.label"
                              :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                              :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                              :selected-values="rpt_getColumnFilteredValues(col.prop)"
                              :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                              @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                              @filter-commit="rpt_commitLplanHeaderColumnFilter"
                            />
                          </template>
                          <template #default="{ row }">
                            <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                              {{ rpt_formatValue(col.prop, row[col.prop]) }}
                            </span>
                          </template>
                        </el-table-column>
                      </el-table-column>
                      <el-table-column label="RD" align="center" header-align="center" header-cell-class-name="pcba-group-header">
                        <el-table-column
                          v-for="(col, idx) in rpt_pcbaPlanRawRDCols"
                          :key="`pcba-raw-rd-${col.prop}-${idx}`"
                          :prop="col.prop"
                          :label="col.label"
                          :column-key="col.prop"
                          :sortable="false"
                          :width="rpt_getHeaderAutoWidth(col.label)"
                          align="center"
                          show-overflow-tooltip>
                          <template #header>
                            <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                            <LplanColumnHeaderFilter
                              v-else
                              :column-prop="col.prop"
                              :label="col.label"
                              :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                              :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                              :selected-values="rpt_getColumnFilteredValues(col.prop)"
                              :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                              @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                              @filter-commit="rpt_commitLplanHeaderColumnFilter"
                            />
                          </template>
                          <template #default="{ row }">
                            <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                              {{ rpt_formatValue(col.prop, row[col.prop]) }}
                            </span>
                          </template>
                        </el-table-column>
                      </el-table-column>
                      <el-table-column
                        v-for="(col, index) in rpt_pcbaPlanRawRestCols"
                        :key="`pcba-plan-raw-${col.prop}-${index}`"
                        :prop="col.prop"
                        :label="col.label"
                        :column-key="col.prop"
                        :sortable="false"
                        :width="rpt_isDateRelatedColumn(col.prop) ? rpt_getColumnWidth(col) : rpt_getHeaderAutoWidth(col.label)"
                        :align="col.align || 'center'"
                        show-overflow-tooltip>
                        <template #header>
                          <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                          <LplanColumnHeaderFilter
                            v-else
                            :column-prop="col.prop"
                            :label="col.label"
                            :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                            :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                            :selected-values="rpt_getColumnFilteredValues(col.prop)"
                            :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                            @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                            @filter-commit="rpt_commitLplanHeaderColumnFilter"
                          />
                        </template>
                        <template #default="{ row }">
                          <span v-if="col.prop && col.prop.includes('`')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_getOpticalWeekValue(row, col.prop)) }}
                          </span>
                          <span v-else-if="col.prop === '本月过期'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_aggregatePcbaExpiredWeeksCurrentMonthRaw(row)) }}
                          </span>
                          <span v-else-if="col.prop && col.prop.endsWith('月')" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_aggregatePcbaWeekToMonthRaw(row, col.prop)) }}
                          </span>
                          <span v-else-if="col.prop === 'Total-25'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_getPcbaTotal25Raw(row)) }}
                          </span>
                          <span v-else-if="col.prop === 'Total-26'" style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, rpt_getPcbaTotal26Raw(row)) }}
                          </span>
                          <span v-else style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, row[col.prop]) }}
                          </span>
                        </template>
                      </el-table-column>
                    </el-table>
                    <div class="pagination-container" data-tab="pcbaPlanRaw">
                      <el-pagination
                        v-model:current-page="rpt_pcbaDataRawPageNum"
                        v-model:page-size="rpt_pcbaDataRawPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="rpt_pcbaDataRawTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="rpt_handlePcbaDataRawPageSizeChange"
                        @current-change="rpt_handlePcbaDataRawPageChange">
                      </el-pagination>
                    </div>
                  </div>
                </el-tab-pane>
          
                <!-- PCBA累计差异：与 PCBA投产计划(前置两周)-周 同一数据集，表头不同，值后续补充 -->
                <el-tab-pane label="PCBA累计差异" name="pcbaCumulativeDiff">
                  <div class="table-container" data-tab="pcbaCumulativeDiff" v-show="rpt_activeTab === 'pcbaCumulativeDiff'">
                    <el-table
                      :data="rpt_pcbaDataDisplay"
                      class="table-pcba-plan"
                      border
                      height="calc(100vh - 220px)"
                      :header-cell-style="rpt_getPcbaHeaderCellStyle"
                      :cell-style="rpt_getPcbaCellStyle"
                      table-layout="fixed"
                      :show-overflow-tooltip="true"
                      style="width: 100%;"
                      @sort-change="rpt_handleTableSortChange"
                      @cell-mousedown="(row, column, cell, event) => onTableCellMouseDown('rpt_pcbaCumulativeDiff', rpt_pcbaDataDisplay, row, column, cell, event)"
                      @cell-mouse-enter="(row, column, cell) => onTableCellMouseEnter('rpt_pcbaCumulativeDiff', rpt_pcbaDataDisplay, row, column, cell)">
                      <el-table-column type="index" label="序号" width="36" align="center" fixed="left" :index="(index) => (rpt_pcbaDataPageNum - 1) * rpt_pcbaDataPageSize + index + 1"></el-table-column>
                      <el-table-column
                        v-for="(col, index) in rpt_cumulativeDiffColumns"
                        :key="`cumulative-diff-${col.prop}-${index}`"
                        :prop="col.prop"
                        :label="col.label"
                        :column-key="col.prop"
                        :sortable="false"
                        :width="col.width"
                        :align="'center'"
                        show-overflow-tooltip>
                        <template #header>
                          <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">{{ col.label }}</template>
                          <LplanColumnHeaderFilter
                            v-else
                            :column-prop="col.prop"
                            :label="col.label"
                            :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                            :filter-keys="rpt_getPcbaHeaderFilterKeys(col.prop)"
                            :selected-values="rpt_getColumnFilteredValues(col.prop)"
                            :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                            @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                            @filter-commit="rpt_commitLplanHeaderColumnFilter"
                          />
                        </template>
                        <template #default="{ row }">
                          <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(col.prop, row[col.prop]) }}
                          </span>
                        </template>
                      </el-table-column>
                      <!-- 按前置两周周表的未过期周生成对应的累计差异周列表头 -->
                      <el-table-column
                        v-for="(weekProp, index) in rpt_pcbaActiveWeekHeaders"
                        :key="`cumulative-week-${weekProp}-${index}`"
                        :prop="weekProp"
                        :label="weekProp"
                        :column-key="weekProp"
                        :sortable="false"
                        :width="100"
                        align="center"
                        show-overflow-tooltip>
                        <template #header>
                          <template v-if="rpt_isLplanPeriodTableHeaderColumn(weekProp)">{{ weekProp }}</template>
                          <LplanColumnHeaderFilter
                            v-else
                            :column-prop="weekProp"
                            :label="weekProp"
                            :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                            :filter-keys="rpt_getPcbaHeaderFilterKeys(weekProp)"
                            :selected-values="rpt_getColumnFilteredValues(weekProp)"
                            :sort-order="rpt_getLplanHeaderSortOrder(weekProp)"
                            @sort-click="rpt_handleLplanHeaderSortClick(weekProp)"
                            @filter-commit="rpt_commitLplanHeaderColumnFilter"
                          />
                        </template>
                        <template #default="{ row }">
                          <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ rpt_formatValue(weekProp, rpt_getPcbaCumulativeDiff(row, weekProp)) }}
                          </span>
                        </template>
                      </el-table-column>
                    </el-table>
                    <div class="pagination-container" data-tab="pcbaCumulativeDiff">
                      <el-pagination
                        v-model:current-page="rpt_pcbaDataPageNum"
                        v-model:page-size="rpt_pcbaDataPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="rpt_pcbaDataTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="rpt_handlePcbaDataPageSizeChange"
                        @current-change="rpt_handlePcbaDataPageChange">
                      </el-pagination>
                    </div>
                  </div>
                </el-tab-pane>
          
                <!-- BOM报表：以 base 上 BOM 清单基础数据为模板，先显示唯一主键 + 每月列；tab 名随 [月/周] 按钮切换 -->
                <el-tab-pane :label="rpt_planViewType === 'week' ? 'BOM报表-周' : 'BOM报表-月'" name="bomReport">
                  <div
                    class="table-container"
                    data-tab="bomReport"
                    v-show="rpt_activeTab === 'bomReport'"
                    v-loading="rpt_bomLoading"
                    element-loading-text="正在加载BOM清单，请稍候..."
                    element-loading-background="rgba(0, 0, 0, 0.3)">
                    <el-table
                      :key="`bom-report-${rpt_bomReportDisplay?.length || 0}`"
                      :data="rpt_bomReportDisplay"
                      class="table-bom-report"
                      border
                      height="calc(100vh - 220px)"
                      :header-cell-style="rpt_getHeaderCellStyle"
                      :cell-style="rpt_getCellStyle"
                      table-layout="fixed"
                      :show-overflow-tooltip="true"
                      style="width: 100%;"
                      @sort-change="rpt_handleTableSortChange"
                      @cell-mousedown="(row, column, cell, event) => onTableCellMouseDown('rpt_bomReport', rpt_bomReportDisplay, row, column, cell, event)"
                      @cell-mouse-enter="(row, column, cell) => onTableCellMouseEnter('rpt_bomReport', rpt_bomReportDisplay, row, column, cell)">
                      <el-table-column type="index" label="序号" width="36" align="center" fixed="left" :index="(index) => (rpt_bomReportPageNum - 1) * rpt_bomReportPageSize + index + 1"></el-table-column>
                      <el-table-column
                        v-for="(col, index) in rpt_bomReportAllColumns"
                        :key="`bom-report-${col.prop}-${index}`"
                        :prop="col.prop"
                        :label="col.label"
                        :column-key="col.prop"
                        :sortable="false"
                        :width="col.width"
                        :align="col.align || 'center'"
                        show-overflow-tooltip>
                        <template #header>
                          <template v-if="rpt_isLplanPeriodTableHeaderColumn(col.prop)">
                            <template v-if="Array.isArray(col.label)">
                              <div v-for="(line, idx) in col.label" :key="idx">{{ line }}</div>
                            </template>
                            <template v-else>{{ col.label }}</template>
                          </template>
                          <LplanColumnHeaderFilter
                            v-else
                            :column-prop="col.prop"
                            :label="col.label"
                            :empty-token="rpt_LPLAN_HEADER_FILTER_EMPTY"
                            :filter-keys="rpt_getBomReportHeaderFilterKeys(col.prop)"
                            :selected-values="rpt_getColumnFilteredValues(col.prop)"
                            :sort-order="rpt_getLplanHeaderSortOrder(col.prop)"
                            @sort-click="rpt_handleLplanHeaderSortClick(col.prop)"
                            @filter-commit="rpt_commitLplanHeaderColumnFilter"
                          />
                        </template>
                        <template #default="{ row }">
                          <span style="display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; width: 100%;">
                            {{ (col.isMonth || col.isWeek) ? rpt_formatBomMonthValue(row[col.prop]) : (row[col.prop] ?? '') }}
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
                            {{ rpt_formatBomMonthValue(rpt_getBomSixMonthTotal(row)) }}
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
                            {{ rpt_formatBomMonthValue(rpt_getBomTwelveMonthTotal(row)) }}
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
                        v-model:current-page="rpt_bomReportPageNum"
                        v-model:page-size="rpt_bomReportPageSize"
                        :page-sizes="[100, 300, 500]"
                        :total="rpt_bomReportTotal"
                        layout="total, sizes, prev, next, jumper"
                        @size-change="rpt_handleBomReportPageSizeChange"
                        @current-change="rpt_handleBomReportPageChange">
                      </el-pagination>
                    </div>
                  </div>
                </el-tab-pane>
              </el-tabs>
            </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { ElMessage, ElLoading, ElMessageBox } from 'element-plus'
import { InfoFilled, Plus, Delete, ArrowUp, ArrowDown, Upload, UploadFilled, DocumentCopy, Close, Download, Monitor, Cpu, Connection, List, Search } from '@element-plus/icons-vue'
import LplanColumnHeaderFilter from '../components/LplanColumnHeaderFilter.vue'
import * as XLSX from 'xlsx'
import { getExcelFileList, downloadExcelTemplateWithSheets, getLPlanData, saveLPlanBasicData, saveLPlanProjects, getLPlanBasicData, getLPlanBasicDataByProject, deleteLPlanProjects, deleteLPlanProjectsByProject, savePCBAProjects, getPCBAData, deletePCBAProjects, saveBOMData, getBOMData, deleteBOMProjects, clearAllBOMData, listLplanCellNotes, listLplanCellNoteKeys, addLplanCellNote, deleteLplanCellNote } from '../api/poi'
import { anchorKeysForYear, resolveLplanYear, formatLplanWeekHeaderLabel, buildWeekToMonthMap, parseAnchorKey, lplanAnchorSlotEndDate, isLplanAnchorWeekKey, isAnchorWeekExpired, isAnchorWeekFuture } from '../utils/lplanWeekHeaders.js'

const mergedTabs = [
  { key: 'base:basicData', module: 'base', tab: 'basicData', label: '光学投产基础数据' },
  { key: 'base:pcbaData', module: 'base', tab: 'pcbaData', label: 'PCBA项目基础数据' },
  { key: 'base:bomData', module: 'base', tab: 'bomData', label: 'BOM清单基础数据' },
  { key: 'report:opticalPlan', module: 'report', tab: 'opticalPlan', label: '光学投产计划' },
  { key: 'report:pcbaPlan', module: 'report', tab: 'pcbaPlan', label: 'PCBA投产计划(前置两周)' },
  { key: 'report:pcbaPlanRaw', module: 'report', tab: 'pcbaPlanRaw', label: 'PCBA投产计划' },
  { key: 'report:pcbaCumulativeDiff', module: 'report', tab: 'pcbaCumulativeDiff', label: 'PCBA累计差异' },
  { key: 'report:bomReport', module: 'report', tab: 'bomReport', label: 'BOM报表' }
]

const defaultTabKey = 'base:basicData'
const getMetaByTabKey = (key) => mergedTabs.find(t => t.key === key) || mergedTabs[0]

const mergedMode = true
const mergedYear = ref(String(new Date().getFullYear()))
const activeMergedTabKey = ref(defaultTabKey)

const activeMeta = computed(() => getMetaByTabKey(activeMergedTabKey.value))
const activeModule = computed(() => activeMeta.value.module)
const activeBaseTab = computed(() => activeMeta.value.module === 'base' ? activeMeta.value.tab : '')
const activeReportTab = computed(() => activeMeta.value.module === 'report' ? activeMeta.value.tab : '')

// 表格拖拽多选（一比一对齐 demandPlan：行列范围 + 求和）
const tableSelection = ref({
  tableKey: '',
  dragging: false,
  startRow: -1,
  startCol: -1,
  endRow: -1,
  endCol: -1
})
const selectionDragContainer = ref(null)

const basicCellNoteMarkerSet = ref(new Set())
const basicCellNotePreviewMap = ref({})
const basicCellNoteDialogVisible = ref(false)
const basicCellNotes = ref([])
const basicCellNoteInput = ref('')
const basicCellNoteSubmitting = ref(false)
const basicCellNoteLoading = ref(false)
const basicCellNoteCurrentCell = ref(null)
let basicTooltipTimer = null
const basicFloatingTooltip = reactive({
  visible: false,
  left: 0,
  top: 0,
  text: ''
})

const normalizeSelectionRange = () => {
  const s = tableSelection.value
  if (!s.tableKey || s.startRow < 0 || s.startCol < 0 || s.endRow < 0 || s.endCol < 0) return null
  return {
    tableKey: s.tableKey,
    rowStart: Math.min(s.startRow, s.endRow),
    rowEnd: Math.max(s.startRow, s.endRow),
    colStart: Math.min(s.startCol, s.endCol),
    colEnd: Math.max(s.startCol, s.endCol)
  }
}

const isCellInSelectionRange = (tableKey, rowIndex, columnIndex) => {
  const r = normalizeSelectionRange()
  if (!r || r.tableKey !== tableKey) return false
  return rowIndex >= r.rowStart && rowIndex <= r.rowEnd && columnIndex >= r.colStart && columnIndex <= r.colEnd
}

const applySelectionCellStyle = (tableKey, rowIndex, columnIndex, baseStyle = {}) => {
  if (!isCellInSelectionRange(tableKey, rowIndex, columnIndex)) return baseStyle
  return {
    ...baseStyle,
    background: '#e6f7ff',
    backgroundColor: '#e6f7ff',
    boxShadow: 'inset 0 0 0 1px #1890ff'
  }
}

const getTableColumnTokens = (tableKey) => {
  const withIndex = (arr) => ['__index', ...(arr || [])]
  switch (tableKey) {
    case 'basicData':
      return withIndex((availableColumns.value || []).map(c => c.prop).filter(Boolean))
    case 'pcbaData':
      return withIndex([
        ...(pcbaDataFirstCols.value || []).map(c => c.prop),
        ...(pcbaDataMFGCols.value || []).map(c => c.prop),
        ...(pcbaDataRDCols.value || []).map(c => c.prop)
      ].filter(Boolean))
    case 'bomData':
      return withIndex((availableColumns.value || []).map(c => c.prop).filter(Boolean))
    case 'rpt_opticalPlan_week':
      return withIndex((rpt_partSummaryWeekColumns.value || []).map(c => c.prop).filter(Boolean))
    case 'rpt_opticalPlan_month':
      return withIndex((rpt_partSummaryMonthColumns.value || []).map(c => c.prop).filter(Boolean))
    case 'rpt_pcbaPlan':
      return withIndex([
        ...(rpt_pcbaPlanFirstCols.value || []).map(c => c.prop),
        ...(rpt_pcbaPlanMFGCols.value || []).map(c => c.prop),
        ...(rpt_pcbaPlanRDCols.value || []).map(c => c.prop),
        ...(rpt_pcbaPlanRestCols.value || []).map(c => c.prop),
        ...(rpt_planViewType.value === 'week' ? ['校验-25', '校验-26', '最后差异'] : [])
      ].filter(Boolean))
    case 'rpt_pcbaPlanRaw':
      return withIndex([
        ...(rpt_pcbaPlanRawFirstCols.value || []).map(c => c.prop),
        ...(rpt_pcbaPlanRawMFGCols.value || []).map(c => c.prop),
        ...(rpt_pcbaPlanRawRDCols.value || []).map(c => c.prop),
        ...(rpt_pcbaPlanRawRestCols.value || []).map(c => c.prop)
      ].filter(Boolean))
    case 'rpt_pcbaCumulativeDiff':
      return withIndex([
        ...(rpt_cumulativeDiffColumns.value || []).map(c => c.prop),
        ...(rpt_pcbaActiveWeekHeaders.value || [])
      ].filter(Boolean))
    case 'rpt_bomReport':
      return withIndex([
        ...(rpt_bomReportAllColumns.value || []).map(c => c.prop),
        '6个月总需求',
        '总需求',
        'MC'
      ].filter(Boolean))
    default:
      return []
  }
}

const getTableRowsByKey = (tableKey) => {
  switch (tableKey) {
    case 'basicData': return basicDataDisplay.value || []
    case 'pcbaData': return pcbaDataDisplay.value || []
    case 'bomData': return bomDataDisplay.value || []
    case 'rpt_opticalPlan_week': return rpt_partSummaryWeekDisplayData.value || []
    case 'rpt_opticalPlan_month': return rpt_partSummaryMonthDisplayData.value || []
    case 'rpt_pcbaPlan': return rpt_pcbaDataDisplay.value || []
    case 'rpt_pcbaPlanRaw': return rpt_pcbaDataRawDisplay.value || []
    case 'rpt_pcbaCumulativeDiff': return rpt_pcbaDataDisplay.value || []
    case 'rpt_bomReport': return rpt_bomReportDisplay.value || []
    default: return []
  }
}

const toSelectionNumber = (v) => {
  if (v == null || v === '') return NaN
  const n = Number(String(v).replace(/[,，\s]/g, ''))
  return Number.isFinite(n) ? n : NaN
}

const getTableCellValueByToken = (tableKey, row, token, rowIndexInPage) => {
  if (token === '__index') return rowIndexInPage + 1
  if (!row) return ''
  if (tableKey === 'basicData' && token === '总需求') return calculateTotal(row)
  if (tableKey === 'basicData' && token === '剩余需求') return calculateRemainingTotal(row)
  if (tableKey === 'rpt_opticalPlan_week' && token === '总需求') return rpt_calculateTotal(row)
  if (tableKey === 'rpt_opticalPlan_month' && token === '总需求') return rpt_calculateTotal(row)
  if (tableKey === 'rpt_opticalPlan_month' && token === '当月过期') return rpt_aggregateOpticalExpiredWeeksCurrentMonth(row)
  if (tableKey === 'rpt_opticalPlan_month' && token === 'Total-26') return rpt_getOpticalTotal26(row)
  if (tableKey === 'rpt_pcbaPlan' && token === '校验-25') return rpt_getPcbaVerify25(row)
  if (tableKey === 'rpt_pcbaPlan' && token === '校验-26') return rpt_getPcbaVerify26(row)
  if (tableKey === 'rpt_pcbaPlan' && token === '最后差异') return rpt_getPcbaVerifyTotal(row)
  if (tableKey === 'rpt_pcbaCumulativeDiff' && (rpt_pcbaActiveWeekHeaders.value || []).includes(token)) return rpt_getPcbaCumulativeDiff(row, token)
  if (tableKey === 'rpt_bomReport' && token === '6个月总需求') return rpt_getBomSixMonthTotal(row)
  if (tableKey === 'rpt_bomReport' && token === '总需求') return rpt_getBomTwelveMonthTotal(row)
  if (tableKey === 'rpt_bomReport' && token === 'MC') return row['MC'] ?? ''
  return row[token]
}

const tableSelectionStats = computed(() => {
  const r = normalizeSelectionRange()
  if (!r) return { tableKey: '', rows: 0, cols: 0, cells: 0, numericCount: 0, sum: 0 }
  const rows = getTableRowsByKey(r.tableKey)
  const tokens = getTableColumnTokens(r.tableKey)
  let sum = 0
  let numericCount = 0
  for (let ri = r.rowStart; ri <= r.rowEnd; ri += 1) {
    for (let ci = r.colStart; ci <= r.colEnd; ci += 1) {
      const token = tokens[ci]
      if (!token) continue
      const v = getTableCellValueByToken(r.tableKey, rows[ri], token, ri)
      const n = toSelectionNumber(v)
      if (!Number.isNaN(n)) {
        numericCount += 1
        sum += n
      }
    }
  }
  return {
    tableKey: r.tableKey,
    rows: r.rowEnd - r.rowStart + 1,
    cols: r.colEnd - r.colStart + 1,
    cells: (r.rowEnd - r.rowStart + 1) * (r.colEnd - r.colStart + 1),
    numericCount,
    sum
  }
})

const formatTableSelectionSum = (value) => {
  const n = Number(value || 0)
  if (!Number.isFinite(n)) return '—'
  return Math.abs(n - Math.trunc(n)) < 1e-9 ? String(Math.trunc(n)) : n.toFixed(2)
}

const pickRowValue = (row, keys = []) => {
  for (const k of keys) {
    const v = row?.[k]
    if (v != null && String(v).trim() !== '') return String(v)
  }
  return ''
}

const getBasicCellDisplayValue = (row, colProp) => {
  if (colProp === '总需求') return formatValue(colProp, calculateTotal(row))
  if (colProp === '剩余需求') return formatValue(colProp, calculateRemainingTotal(row))
  return formatValue(colProp, row?.[colProp])
}

const buildLplanCellNotePayload = (row, colProp, tableTab) => {
  const payload = {
    year: Number(queryYear.value || 0),
    tableTab: tableTab || 'basicData',
    PC: '',
    产品组: '',
    PM: pickRowValue(row, ['PM']),
    项目名称: pickRowValue(row, ['项目', '项目名称']),
    项目代码: pickRowValue(row, ['项目号', '项目代码']),
    厂区: pickRowValue(row, ['工厂', '厂区']),
    线别: pickRowValue(row, ['线别']),
    制程: pickRowValue(row, ['制程']),
    制程周期: pickRowValue(row, ['制程周期']),
    Item: pickRowValue(row, ['Item', 'ITEM', 'PCBA/EVB料号', 'BOM料号', '料号']),
    columnKey: String(colProp || '')
  }
  if (tableTab === 'basicData') {
    payload.PC = pickRowValue(row, ['归类项目', 'PC'])
    payload.产品组 = pickRowValue(row, ['MC', '产品组'])
  } else if (tableTab === 'pcbaData') {
    payload.PC = pickRowValue(row, ['项目', '项目名称'])
    payload.产品组 = pickRowValue(row, ['SMT类型', 'MC', '产品组'])
  } else if (tableTab === 'bomData') {
    payload.PC = pickRowValue(row, ['项目组', '项目', '项目名称'])
    payload.产品组 = pickRowValue(row, ['物料类型', 'MC', '产品组'])
  }
  return payload
}

const makeLplanCellNoteKeyByPayload = (payload) => {
  return [
    String(payload?.year || ''),
    String(payload?.tableTab || ''),
    String(payload?.PC || '').trim(),
    String(payload?.产品组 || '').trim(),
    String(payload?.PM || '').trim(),
    String(payload?.项目名称 || '').trim(),
    String(payload?.项目代码 || '').trim(),
    String(payload?.厂区 || '').trim(),
    String(payload?.线别 || '').trim(),
    String(payload?.制程 || '').trim(),
    String(payload?.制程周期 || '').trim(),
    String(payload?.Item || '').trim(),
    String(payload?.columnKey || '').trim()
  ].join('::')
}

const loadBasicCellNoteMarkers = async () => {
  try {
    const year = Number(queryYear.value || 0)
    if (!year) {
      basicCellNoteMarkerSet.value = new Set()
      basicCellNotePreviewMap.value = {}
      return
    }
    const listRes = await listLplanCellNoteKeys({ year })
    const list = Array.isArray(listRes) ? listRes : (Array.isArray(listRes?.data) ? listRes.data : [])
    const set = new Set()
    ;(Array.isArray(list) ? list : []).forEach((it) => {
      const payload = {
        year: it?.year,
        tableTab: it?.tableTab || it?.table_tab,
        PC: it?.PC ?? it?.pc,
        产品组: it?.产品组 ?? it?.productGroup ?? it?.product_group,
        PM: it?.PM ?? it?.pm,
        项目名称: it?.项目名称 ?? it?.projectName ?? it?.project_name,
        项目代码: it?.项目代码 ?? it?.projectCode ?? it?.project_code,
        厂区: it?.厂区 ?? it?.site,
        线别: it?.线别 ?? it?.lineType ?? it?.line_type,
        制程: it?.制程 ?? it?.process,
        制程周期: it?.制程周期 ?? it?.processCycle ?? it?.process_cycle,
        Item: it?.Item ?? it?.item,
        columnKey: it?.columnKey ?? it?.column_key
      }
      const key = makeLplanCellNoteKeyByPayload(payload)
      set.add(key)
    })
    basicCellNoteMarkerSet.value = set
    basicCellNotePreviewMap.value = {}
  } catch (e) {
    console.warn('读取单元格备注红点失败', e)
  }
}

const hasBasicCellNote = (row, rowIndex, colProp) => {
  if (!colProp || !row) return false
  const payload = buildLplanCellNotePayload(row, colProp, 'basicData')
  const key = makeLplanCellNoteKeyByPayload(payload)
  return basicCellNoteMarkerSet.value.has(key)
}

const buildBasicCellNotePreviewText = (notes = []) => {
  if (!Array.isArray(notes) || notes.length === 0) return ''
  const latest = notes[0] || {}
  const content = String(latest.noteContent || '').trim() || '（无内容）'
  return `${content}\n\n\n（双击打开历史备注）`
}

const getBasicCellNoteTooltip = (row, rowIndex, colProp) => {
  const payload = buildLplanCellNotePayload(row, colProp, 'basicData')
  const key = makeLplanCellNoteKeyByPayload(payload)
  const preview = basicCellNotePreviewMap.value[key] || ''
  if (preview) return preview
  if (basicCellNoteMarkerSet.value.has(key)) return '（双击打开历史备注）'
  return ''
}

const hideBasicFloatingTooltip = () => {
  basicFloatingTooltip.visible = false
}

const showBasicFloatingTooltip = (cellEl, row, rowIndex, colProp, { delayed = false } = {}) => {
  if (basicTooltipTimer) {
    clearTimeout(basicTooltipTimer)
    basicTooltipTimer = null
  }
  const text = getBasicCellNoteTooltip(row, rowIndex, colProp)
  if (!text) {
    hideBasicFloatingTooltip()
    return
  }
  const render = () => {
    if (tableSelection.value.dragging) return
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
    basicFloatingTooltip.left = left
    basicFloatingTooltip.top = top
    basicFloatingTooltip.text = text
    basicFloatingTooltip.visible = true
  }
  if (delayed) {
    basicTooltipTimer = setTimeout(render, 1000)
    return
  }
  render()
}

const onBasicCellMouseEnter = (event, row, rowIndex, colProp) => {
  if (tableSelection.value.dragging) return
  showBasicFloatingTooltip(event?.currentTarget, row, rowIndex, colProp, { delayed: true })
}

const onBasicCellMouseLeave = () => {
  if (basicTooltipTimer) {
    clearTimeout(basicTooltipTimer)
    basicTooltipTimer = null
  }
  hideBasicFloatingTooltip()
}

const onBasicWrapperScroll = () => {
  onBasicCellMouseLeave()
}

const getActiveCellFromSelection = (tableTab) => {
  if (tableSelection.value.tableKey !== tableTab) return null
  const rowIndex = tableSelection.value.endRow
  const colIndex = tableSelection.value.endCol
  if (rowIndex == null || colIndex == null || rowIndex < 0 || colIndex < 1) return null
  const row = (getTableRowsByKey(tableTab) || [])[rowIndex]
  const tokens = getTableColumnTokens(tableTab)
  const token = tokens[colIndex]
  if (token === '__index') return null
  const col = { prop: token }
  if (!row || !col?.prop) return null
  return { row, rowIndex, colProp: col.prop, tableTab }
}

const openBasicCellNoteDialog = async (row, rowIndex, col, tableTab = 'basicData') => {
  if (!row || !col?.prop) return
  const payload = buildLplanCellNotePayload(row, col.prop, tableTab)
  const key = makeLplanCellNoteKeyByPayload(payload)
  basicCellNoteCurrentCell.value = {
    row,
    rowIndex,
    colProp: col.prop,
    tableTab,
    key,
    payload,
    projectName: payload['项目名称'],
    projectCode: payload['项目代码']
  }
  basicCellNoteLoading.value = true
  try {
    basicCellNotes.value = []
    const listRes = await listLplanCellNotes(payload)
    basicCellNotes.value = Array.isArray(listRes) ? listRes : (Array.isArray(listRes?.data) ? listRes.data : [])
    const previewMap = { ...(basicCellNotePreviewMap.value || {}) }
    previewMap[key] = buildBasicCellNotePreviewText(basicCellNotes.value || [])
    basicCellNotePreviewMap.value = previewMap
  } catch (e) {
    ElMessage.error('读取备注失败: ' + (e?.message || '未知错误'))
  } finally {
    basicCellNoteLoading.value = false
  }
  basicCellNoteInput.value = ''
  basicCellNoteDialogVisible.value = true
}

const openBasicCellNoteFromToolbar = () => {
  const tableTab = activeTab.value
  if (!['basicData', 'pcbaData', 'bomData'].includes(tableTab)) {
    ElMessage.warning('备注仅支持基础数据/PCBA/BOM 三个表格')
    return
  }
  const active = getActiveCellFromSelection(tableTab)
  if (!active) {
    ElMessage.warning('请先选中目标单元格')
    return
  }
  openBasicCellNoteDialog(active.row, active.rowIndex, { prop: active.colProp }, tableTab)
}

const addBasicCellNote = async () => {
  const current = basicCellNoteCurrentCell.value
  const content = String(basicCellNoteInput.value || '').trim()
  if (!current) return
  if (!content) {
    ElMessage.warning('备注内容不能为空')
    return
  }
  basicCellNoteSubmitting.value = true
  try {
    const res = await addLplanCellNote({
      ...current.payload,
      noteContent: content
    })
    const next = [{
      id: res?.id,
      noteContent: content,
      createdAt: res?.createdAt || Date.now()
    }, ...(basicCellNotes.value || [])]
    basicCellNotes.value = next
    basicCellNoteMarkerSet.value = new Set([...basicCellNoteMarkerSet.value, current.key])
    basicCellNotePreviewMap.value = {
      ...(basicCellNotePreviewMap.value || {}),
      [current.key]: buildBasicCellNotePreviewText(next)
    }
    basicCellNoteInput.value = ''
    ElMessage.success('备注已新增')
  } catch (e) {
    ElMessage.error('新增备注失败: ' + (e?.message || '未知错误'))
  } finally {
    basicCellNoteSubmitting.value = false
  }
}

const deleteBasicCellNote = async (id) => {
  const current = basicCellNoteCurrentCell.value
  if (!current) return
  try {
    await ElMessageBox.confirm('确认删除这条备注吗？', '提示', { type: 'warning' })
    await deleteLplanCellNote(id)
    const next = (basicCellNotes.value || []).filter((n) => Number(n?.id) !== Number(id))
    basicCellNotes.value = next
    if (!next.length) {
      const set = new Set(basicCellNoteMarkerSet.value)
      set.delete(current.key)
      basicCellNoteMarkerSet.value = set
      const previewMap = { ...(basicCellNotePreviewMap.value || {}) }
      delete previewMap[current.key]
      basicCellNotePreviewMap.value = previewMap
    } else {
      basicCellNotePreviewMap.value = {
        ...(basicCellNotePreviewMap.value || {}),
        [current.key]: buildBasicCellNotePreviewText(next)
      }
    }
    ElMessage.success('备注已删除')
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error('删除备注失败: ' + (e?.message || '未知错误'))
    }
  }
}

const formatBasicCellNoteTime = (ts) => {
  if (!ts) return ''
  const d = new Date(ts)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

const onTableCellMouseDown = (tableKey, rows, row, _column, cell, event) => {
  if (event?.button !== 0 || !Array.isArray(rows)) return
  const rowIndex = rows.indexOf(row)
  if (rowIndex < 0) return
  const colIndex = Math.max(0, cell?.cellIndex ?? 0)
  tableSelection.value = {
    tableKey,
    dragging: true,
    startRow: rowIndex,
    startCol: colIndex,
    endRow: rowIndex,
    endCol: colIndex
  }
  document.body.style.userSelect = 'none'
}

const onTableCellMouseEnter = (tableKey, rows, row, _column, cell) => {
  if (!tableSelection.value.dragging || tableSelection.value.tableKey !== tableKey || !Array.isArray(rows)) return
  const rowIndex = rows.indexOf(row)
  if (rowIndex < 0) return
  const colIndex = Math.max(0, cell?.cellIndex ?? 0)
  tableSelection.value.endRow = rowIndex
  tableSelection.value.endCol = colIndex
}

const onGridCellMouseDown = (tableKey, rowIndex, colIndex, event) => {
  if (event?.button !== 0) return
  const target = event?.target
  selectionDragContainer.value = target?.closest?.('.excel-table-wrapper') || null
  tableSelection.value = {
    tableKey,
    dragging: true,
    startRow: rowIndex,
    startCol: colIndex,
    endRow: rowIndex,
    endCol: colIndex
  }
  document.body.style.userSelect = 'none'
}

const onGridCellMouseEnter = (tableKey, rowIndex, colIndex) => {
  if (!tableSelection.value.dragging || tableSelection.value.tableKey !== tableKey) return
  tableSelection.value.endRow = rowIndex
  tableSelection.value.endCol = colIndex
}

const stopTableSelectionDrag = () => {
  if (tableSelection.value.dragging) {
    tableSelection.value.dragging = false
    document.body.style.userSelect = ''
    selectionDragContainer.value = null
  }
}

const getDragScrollContainerByTableKey = (tableKey) => {
  const map = {
    basicData: 'basicData',
    rpt_opticalPlan_week: 'partSummaryWeek',
    rpt_opticalPlan_month: 'partSummaryMonth'
  }
  const tab = map[tableKey]
  if (!tab) return null
  return document.querySelector(`.table-container[data-tab="${tab}"] .excel-table-wrapper`)
}

const onSelectionDragAutoScroll = (event) => {
  if (!tableSelection.value.dragging) return
  const tableKey = tableSelection.value.tableKey
  if (!tableKey) return
  let container = selectionDragContainer.value
  if (!container) {
    container = getDragScrollContainerByTableKey(tableKey)
    if (!container) return
    selectionDragContainer.value = container
  }
  const rect = container.getBoundingClientRect()
  const threshold = 28
  const maxStep = 24
  if (event.clientX >= rect.right - threshold) {
    const ratio = (event.clientX - (rect.right - threshold)) / threshold
    const step = Math.max(6, Math.min(maxStep, Math.round(6 + ratio * 18)))
    container.scrollLeft += step
  } else if (event.clientX <= rect.left + threshold) {
    const ratio = ((rect.left + threshold) - event.clientX) / threshold
    const step = Math.max(6, Math.min(maxStep, Math.round(6 + ratio * 18)))
    container.scrollLeft -= step
  }
}

onMounted(() => {
  window.addEventListener('mouseup', stopTableSelectionDrag)
  window.addEventListener('mousemove', onSelectionDragAutoScroll)
})

onUnmounted(() => {
  window.removeEventListener('mouseup', stopTableSelectionDrag)
  window.removeEventListener('mousemove', onSelectionDragAutoScroll)
  window.removeEventListener('mousemove', onBasicHeaderResizeMove)
  window.removeEventListener('mouseup', stopBasicHeaderResize)
  if (basicTooltipTimer) {
    clearTimeout(basicTooltipTimer)
    basicTooltipTimer = null
  }
})

const triggerActiveQuery = async () => {
  if (activeModule.value === 'base') await triggerQuery()
  else await rpt_triggerQuery()
}

const triggerActiveEdit = async () => {
  if (activeModule.value === 'base') await openAddDataDialog()
  else await rpt_openAddDataDialog()
}

const triggerActiveExport = async () => {
  if (activeModule.value === 'base') await triggerExport()
  else await rpt_triggerExport()
}

// Tab切换
const activeTab = ref('basicData')  // 默认显示：基础数据

// 表头列宽缓存（按 tab + 列 prop 存储，刷新后恢复）
const COLUMN_WIDTHS_STORAGE_KEY = 'lplan-table-column-widths-v2'
const columnWidths = ref({ basicData: {}, pcbaData: {}, bomData: {} })

// 根据表头文字长度自动计算列宽（只看表头，不看数据内容）
const getHeaderAutoWidth = (label) => {
  const text = String(label || '')
  const base = 30
  const perChar = 10
  return Math.max(72, base + text.length * perChar)
}

// 是否为日期相关列（周列、月列、本月过期、Total-25/26），这类列沿用之前固定宽度格式
const isDateRelatedColumn = (prop) => {
  if (!prop || typeof prop !== 'string') return false
  if (isLplanAnchorWeekKey(prop)) return true
  if (prop.includes('`')) return true   // 周列（旧键）
  if (prop.endsWith('月')) return true  // 月列
  if (prop === '本月过期' || prop === 'Total-25' || prop === 'Total-26') return true
  return false
}

// 列宽：日期相关列用原固定宽度，其他列按表头文字自动（与 /report 一致，不再使用本地保存的列宽）
// BOM 中“替代组、优先级、材料阶段”三列用固定约 3 字宽，其余按表头文字自动
const BOM_NARROW_COLUMNS = ['替代组AlternateGroup', '优先级Priority', '材料阶段MaterialPhase']
function getDisplayColumnWidth(tab, col) {
  const saved = columnWidths.value?.[tab]?.[col.prop]
  if (saved != null && !Number.isNaN(Number(saved))) {
    return Math.max(40, Number(saved))
  }
  if (isDateRelatedColumn(col.prop)) return getColumnWidth(col)
  if (tab === 'bomData' && BOM_NARROW_COLUMNS.includes(col.prop)) return getColumnWidth(col)
  const label = Array.isArray(col.label) ? col.label.join('') : (col.label || col.prop || '')
  return getHeaderAutoWidth(label)
}

// 光学投产基础数据（excel-table）周日期列宽缩为原来的 2/3
const getBasicExcelColumnWidth = (col) => {
  const baseWidth = Number(getDisplayColumnWidth('basicData', col)) || 72
  if (isLplanAnchorWeekKey(col?.prop) || String(col?.prop || '').includes('`')) {
    return Math.max(40, Math.round(baseWidth * (2 / 3)))
  }
  return baseWidth
}

// 光学投产基础数据：从“总需求”开始（含）后续列值右对齐
const isBasicValueRightAligned = (prop) => {
  const cols = availableColumns.value || []
  const start = cols.findIndex((c) => c?.prop === '总需求')
  if (start < 0) return false
  const idx = cols.findIndex((c) => c?.prop === prop)
  return idx >= start
}

function saveColumnWidth(tab, prop, width) {
  const safeWidth = Math.max(40, Math.round(Number(width) || 40))
  const currentTab = { ...(columnWidths.value[tab] || {}) }
  currentTab[prop] = safeWidth
  columnWidths.value = {
    ...columnWidths.value,
    [tab]: currentTab
  }
  try {
    localStorage.setItem(COLUMN_WIDTHS_STORAGE_KEY, JSON.stringify(columnWidths.value))
  } catch (e) {
    console.warn('保存表头宽度失败', e)
  }
}

const basicHeaderResizeState = ref({
  resizing: false,
  prop: '',
  startX: 0,
  startWidth: 0
})

const startBasicHeaderResize = (col, event) => {
  if (!col?.prop) return
  const current = Number(getDisplayColumnWidth('basicData', col)) || 80
  basicHeaderResizeState.value = {
    resizing: true,
    prop: col.prop,
    startX: event.clientX,
    startWidth: current
  }
  document.body.style.cursor = 'col-resize'
  window.addEventListener('mousemove', onBasicHeaderResizeMove)
  window.addEventListener('mouseup', stopBasicHeaderResize)
}

const onBasicHeaderResizeMove = (event) => {
  const state = basicHeaderResizeState.value
  if (!state.resizing || !state.prop) return
  const delta = event.clientX - state.startX
  const nextWidth = Math.max(40, Math.round(state.startWidth + delta))
  saveColumnWidth('basicData', state.prop, nextWidth)
}

const stopBasicHeaderResize = () => {
  if (!basicHeaderResizeState.value.resizing) return
  basicHeaderResizeState.value.resizing = false
  document.body.style.cursor = ''
  window.removeEventListener('mousemove', onBasicHeaderResizeMove)
  window.removeEventListener('mouseup', stopBasicHeaderResize)
}

// 将周数据汇总到月份
const aggregateWeekToMonth = (row, monthProp) => {
  const wmap = buildWeekToMonthMap(resolveLplanYear(queryYear.value))
  const weekHeaders = wmap[monthProp]
  if (!weekHeaders || weekHeaders.length === 0) {
    return ''
  }
  
  let total = 0
  weekHeaders.forEach(weekHeader => {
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

// 生成基础数据的完整列定义（基础列 + 周期列）
const basicDataColumns = computed(() => {
  const baseColumns = [
    { prop: '归类项目', label: '归类项目', width: 150, align: 'center' },
    { prop: '项目', label: '项目', width: 150, align: 'center' },
    { prop: '项目号', label: '项目号', width: 100, align: 'center' },
    { prop: 'PM', label: 'PM', width: 80, align: 'center' },
    { prop: 'MC', label: 'MC', width: 80, align: 'center' },
    { prop: '工厂', label: '工厂', width: 60, align: 'center' },
    { prop: 'PIC', label: 'PIC', width: 100, align: 'center' },
    { prop: '总需求', label: '总需求', width: 120, align: 'center' },
    { prop: '剩余需求', label: '剩余需求', width: 120, align: 'center' }
  ]
  
  // 添加48个周期列（yyyy/M/d 键，表头展示 YY/M/D），列头时间大于当前时间的排到最后
  const weekColumns = anchorKeysForYear(resolveLplanYear(queryYear.value))
    .filter(header => header && typeof header === 'string')
    .map((header, index) => ({
      prop: header,
      label: formatLplanWeekHeaderLabel(header),
      width: 100,
      align: 'center',
      key: `week-${header}` // 使用 header 作为 key 保持稳定
    }))
  // 列头结束日期早于当前日期的周期列移到最后（如当前 1/29，则 1/1~1/7、1/8~1/14、1/15~1/21 排到最后）
  const sortedWeekColumns = [...weekColumns].sort((a, b) => {
    const aExpired = isWeekExpired(a.prop)
    const bExpired = isWeekExpired(b.prop)
    if (aExpired && !bExpired) return 1   // a 已过期 -> 排后
    if (!aExpired && bExpired) return -1   // a 未过期 -> 排前
    return 0
  })

  return [...baseColumns, ...sortedWeekColumns]
})

// 变更数据弹窗用：周列按时间顺序（不把过期列放到后面），只含 项目、项目号、周期列
const changeDataDialogColumns = computed(() => {
  const projectCol = { prop: '项目', label: '项目', width: 150, align: 'center' }
  const projectNoCol = { prop: '项目号', label: '项目号', width: 100, align: 'center' }
  const weekColsInOrder = (anchorKeysForYear(resolveLplanYear(queryYear.value)) || [])
    .filter(header => header && typeof header === 'string')
    .map(header => ({ prop: header, label: formatLplanWeekHeaderLabel(header), width: 100, align: 'center' }))
  return [projectCol, projectNoCol, ...weekColsInOrder]
})

// 筛选条件
const filterConditions = ref([
  { column: '', keyword: '' }  // 初始一个空的筛选条件
])

// 排序规则（支持多列排序；空数组表示不排序）
const sortRules = ref([])
const headerFilterState = ref({})
/** 表头勾选筛选「空白」，与需求计划 (空白) 一致 */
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

/** 周列、月聚合列、过期/合计列：表头不提供筛选与排序 */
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

/** 仅工具栏关键字筛选（不含表头列筛选） */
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

const basicDataToolbarOnlyRows = computed(() => {
  if (!queryYear.value) return []
  const year = queryYear.value.toString()
  const rows = tableData.value.filter(row =>
    row.isImported === true && row.isPCBA !== true && row.isBOM !== true &&
    (row.year || '').toString() === year
  )
  return applyToolbarFilterConditions(rows)
})

const pcbaToolbarOnlyRows = computed(() => {
  if (!queryYear.value) return []
  const year = queryYear.value.toString()
  const rows = tableData.value.filter(row =>
    row.isPCBA === true && !row.isImported && !row.isBOM &&
    (row.year || '').toString() === year
  )
  return applyToolbarFilterConditions(rows)
})

const bomToolbarOnlyRows = computed(() => {
  if (!queryYear.value) return []
  const year = queryYear.value.toString()
  const rows = tableData.value.filter(row =>
    row.isBOM === true && !row.isImported && !row.isPCBA &&
    (row.year || '').toString() === year
  )
  return applyToolbarFilterConditions(rows)
})

const getBasicHeaderFilterKeys = (prop) =>
  buildColumnFilterKeysFromRows(applyHeaderColumnFiltersSkip(basicDataToolbarOnlyRows.value, prop), prop)

const getPcbaHeaderFilterKeys = (prop) =>
  buildColumnFilterKeysFromRows(applyHeaderColumnFiltersSkip(pcbaToolbarOnlyRows.value, prop), prop)

const getBomHeaderFilterKeys = (prop) =>
  buildColumnFilterKeysFromRows(applyHeaderColumnFiltersSkip(bomToolbarOnlyRows.value, prop), prop)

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

// 修改某条规则的排序列（通过替换整个数组触发响应式，保证第2排序等生效）
const setSortColumn = (index, column) => {
  sortRules.value = sortRules.value.map((r, i) =>
    i === index ? { ...r, column } : { ...r }
  )
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
}

const setSortOrder = (index, order) => {
  // 通过替换整个数组触发响应式更新，确保第2排序及以后的正序/倒序都能生效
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

// 表格数据
const tableData = ref([])

// 基础数据tab相关
const selectedRows = ref([])  // 选中的行，用于删除
const yearDataMap = ref({})  // 按年份存储数据 {year: [data]}

// 记录上次查询时间，用于并发检测
const lastQueryTime = ref(null)  // 记录上次查询数据的时间

// 分页相关
const basicDataPageNum = ref(1)
const basicDataPageSize = ref(100)
const basicDataTotal = ref(0)

const pcbaDataPageNum = ref(1)
const pcbaDataPageSize = ref(100)
const pcbaDataTotal = ref(0)

const bomDataPageNum = ref(1)
const bomDataPageSize = ref(100)
const bomDataTotal = ref(0)

// 删除项目对话框相关
const deleteTypeDialogVisible = ref(false)  // 删除类型选择对话框
const deleteProjectDialogVisible = ref(false)
const deleteProjectSelectedRows = ref([])  // 删除项目弹窗中选中的行
const currentDeleteType = ref('optical')  // 当前删除类型
const isDeletingProjects = ref(false)  // 删除光学项目loading状态

// 删除PCBA项目对话框相关
const deletePCBADialogVisible = ref(false)
const deletePCBASelectedRows = ref([])
const isDeletingPCBA = ref(false)  // 删除PCBA项目loading状态


const allProjectsData = computed(() => {
  // 基于基础数据tab的所有数据（光学项目），确保与PCBA、BOM分开
  // 只获取基础数据tab的数据，排除PCBA和BOM类型
  const projectMap = new Map()
  tableData.value.forEach(row => {
    // 只选择光学项目：isImported为true，且不是PCBA和BOM类型
    if (row.isImported && !row.isPCBA && !row.isBOM) {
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

const allPCBAProjectsData = computed(() => {
  // 基于tableData中已加载的PCBA数据（isPCBA为true），按项目+项目号+PCBA/EVB料号去重（新的复合主键）
  // 确保只包含PCBA类型，排除光学和BOM类型
  const projectMap = new Map()
  tableData.value.forEach(row => {
    if (row.isPCBA === true && !row.isImported && !row.isBOM) {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      const pcbaEvbPn = (row['PCBA/EVB料号'] || '').trim()
      // 使用新的复合主键：项目-项目号-PCBA/EVB料号
      const key = `${project}_${projectNo}_${pcbaEvbPn}`
      if (!projectMap.has(key) && (project || projectNo || pcbaEvbPn)) {
        projectMap.set(key, {
          '项目': project,
          '项目号': projectNo,
          'PCBA/EVB料号': pcbaEvbPn
        })
      }
    }
  })
  return Array.from(projectMap.values())
})


// 变更数据相关
const addDataDialogVisible = ref(false)
const isSubmittingChangeData = ref(false)
const editableTableData = ref([])
const editableColumns = ref([])
const changeDataEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const changeDataSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const changeDataCurrentCell = ref('')
const changeDataCellInput = ref(null)
const changeDataTableWrapper = ref(null)
const changeDataUndoStack = ref([])  // 变更数据撤销栈
const changeDataRedoStack = ref([])  // 变更数据重做栈

// 导入项目相关
const importTypeDialogVisible = ref(false)
const importProjectDialogVisible = ref(false)
const isImporting = ref(false)
const currentImportType = ref('')
const importTableData = ref([])
const importUndoStack = ref([])  // 导入光学项目撤销栈
const importRedoStack = ref([])  // 导入光学项目重做栈
const importPageNum = ref(1)  // 导入项目分页：当前页码
const importPageSize = ref(100)  // 导入项目分页：每页大小（100条）

// 分页后的导入项目数据（只显示当前页，避免渲染上万条数据导致卡死）
const paginatedImportTableData = computed(() => {
  const start = (importPageNum.value - 1) * importPageSize.value
  const end = start + importPageSize.value
  return importTableData.value.slice(start, end)
})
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
const importPCBAPageNum = ref(1)  // 导入PCBA项目分页：当前页码
const importPCBAPageSize = ref(100)  // 导入PCBA项目分页：每页大小（100条）

// 分页后的导入PCBA项目数据（只显示当前页，避免渲染上万条数据导致卡死）
const paginatedImportPCBATableData = computed(() => {
  const start = (importPCBAPageNum.value - 1) * importPCBAPageSize.value
  const end = start + importPCBAPageSize.value
  return importPCBATableData.value.slice(start, end)
})
const importPCBAColumns = Object.freeze([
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
])

// PCBA项目基础数据表头分组：前 9 列 | MFG(2 列) | RD(4 列)
const pcbaDataFirstCols = importPCBAColumns.slice(0, 9)
const pcbaDataMFGCols = importPCBAColumns.slice(9, 11)
const pcbaDataRDCols = importPCBAColumns.slice(11, 15)
const importPCBAEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const importPCBASelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const importPCBACurrentCell = ref('')
const importPCBACellInput = ref(null)
const importPCBATableWrapper = ref(null)

// 导入BOM清单相关
const importBOMDialogVisible = ref(false)
const isImportingBOM = ref(false)
const importBOMProgress = ref(0)        // 导入进度 0-100
const importBOMProgressText = ref('')   // 导入进度文案
const importBOMTableData = ref([])
const importBOMUndoStack = ref([])  // 导入BOM清单撤销栈
const importBOMRedoStack = ref([])  // 导入BOM清单重做栈
const importBOMPageNum = ref(1)  // 导入BOM项目分页：当前页码
const importBOMPageSize = ref(100)  // 导入BOM项目分页：每页大小（100条）

// 分页后的导入BOM项目数据（只显示当前页，避免渲染上万条数据导致卡死）
const paginatedImportBOMTableData = computed(() => {
  const start = (importBOMPageNum.value - 1) * importBOMPageSize.value
  const end = start + importBOMPageSize.value
  return importBOMTableData.value.slice(start, end)
})

// 最大历史记录数
const maxHistorySize = 15

const importBOMColumns = Object.freeze([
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
  { prop: '替代组AlternateGroup', label: ['替代组', 'AlternateGroup'], width: 80 },
  { prop: '优先级Priority', label: ['优先级', 'Priority'], width: 80 },
  { prop: '材料阶段MaterialPhase', label: ['材料阶段', 'Material Phase'], width: 80 },
  { prop: '大替代组', label: '大替代组', width: 120 },
  { prop: '需求用量', label: '需求用量', width: 100 }
])
const importBOMEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const importBOMSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const importBOMCurrentCell = ref('')
const importBOMCellInput = ref(null)
const importBOMTableWrapper = ref(null)

const queryYear = ref('')
watch(() => activeBaseTab.value, (tab) => {
  if (!tab) return
  if (activeTab.value !== tab) activeTab.value = tab
}, { immediate: true })

watch(() => mergedYear.value, (year) => {
  if (year == null || year === '') return
  const y = String(year)
  if (queryYear.value !== y) queryYear.value = y
}, { immediate: true })
const previousYear = ref('') // 保存上一次的年份值

// 获取当前tab可用的列（用于筛选选择器）
const availableColumns = computed(() => {
  let columns = []
  switch (activeTab.value) {
    case 'basicData':
      // 基础数据使用完整列（基础列 + 周期列）
      columns = basicDataColumns.value || []
      break
    case 'pcbaData':
      columns = importPCBAColumns || []
      break
    case 'bomData':
      columns = importBOMColumns || []
      break
    default:
      columns = []
  }
  
  // 严格过滤，确保每个列对象都有 prop 和 label，并且是有效的数组
  if (!Array.isArray(columns)) {
    return []
  }
  
  return columns.filter(col => {
    // 确保col是对象，并且有必需的属性
    if (!col || typeof col !== 'object') {
      return false
    }
    
    // 检查prop和label是否存在且有效
    const hasProp = col.prop !== undefined && col.prop !== null && (typeof col.prop === 'string' || typeof col.prop === 'number')
    const hasLabel = col.label !== undefined && col.label !== null
    
    return hasProp && hasLabel
  })
})

// 基础数据表格列已通过 availableColumns 处理

// 判断周期是否已过期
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

// 判断周期列是否为未来（列头结束日期 > 当前日期，则移到最后）
const isWeekFuture = (weekProp) => {
  if (!weekProp || typeof weekProp !== 'string') {
    return false
  }
  if (isLplanAnchorWeekKey(weekProp)) {
    return isAnchorWeekFuture(weekProp)
  }
  if (!weekProp.includes('`') && !weekProp.includes('\\`')) {
    return false
  }
  try {
    const today = new Date()
    const currentYear = today.getFullYear()
    const currentMonth = today.getMonth() + 1
    const currentDay = today.getDate()
    let parts = weekProp.split('`')
    if (parts.length !== 2) {
      parts = weekProp.split('\\`')
      if (parts.length !== 2) return false
    }
    const endParts = parts[1].split('/')
    if (endParts.length !== 2) return false
    const endMonth = parseInt(endParts[0], 10)
    const endDay = parseInt(endParts[1], 10)
    if (isNaN(endMonth) || isNaN(endDay)) return false
    const endDate = new Date(currentYear, endMonth - 1, endDay)
    const todayDate = new Date(currentYear, currentMonth - 1, currentDay)
    endDate.setHours(0, 0, 0, 0)
    todayDate.setHours(0, 0, 0, 0)
    return endDate > todayDate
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

// 统一判断列是否过期（支持周期和月份）
const isColumnExpired = (colProp) => {
  if (!colProp || typeof colProp !== 'string') return false
  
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

// 缓存过滤后的数据，避免重复计算
const filteredDataCache = ref(null)
const filteredDataCacheYear = ref(null)
// 缓存每个tab的分页数据
const paginatedDataCache = ref({})

// 获取过滤后的数据（带缓存）
const getFilteredData = () => {
  const year = queryYear.value
  // 如果年份没变且缓存存在，直接返回缓存
  if (filteredDataCache.value && filteredDataCacheYear.value === year) {
    return filteredDataCache.value
  }
  
  // 重新过滤数据（只获取光学项目，排除PCBA和BOM类型）
  const filtered = tableData.value.filter(row => {
    // 只选择光学项目：isImported为true，且不是PCBA和BOM类型
    if (row.isImported !== true || row.isPCBA === true || row.isBOM === true) return false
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

// 基础数据tab显示数据（根据年份过滤，应用排序，前端分页，带缓存）
const basicDataDisplay = computed(() => {
  if (!queryYear.value) return []
  const year = queryYear.value.toString()
  // 显式依赖排序规则，保证光学 tab 多列排序变化时一定重算
  const rules = activeSortRules.value
  const rulesKey = rules.map(r => `${r.column}:${r.order}`).join(',')
  void rulesKey // 让 computed 依赖到 rules 内容

  // 有排序时不用筛选缓存，直接过滤再排序，保证第2排序生效
  let filtered
  if (rules.length > 0) {
    filtered = tableData.value.filter(row => {
      if (row.isImported !== true || row.isPCBA === true || row.isBOM === true) return false
      if ((row.year || '').toString() !== year) return false
      const activeFilters = filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
      if (activeFilters.length > 0) {
        return activeFilters.every(filter => {
          const columnValue = row[filter.column]
          if (columnValue == null || columnValue === '') return false
          return String(columnValue).toLowerCase().includes(filter.keyword.trim().toLowerCase())
        })
      }
      return true
    })
  } else {
    filtered = getFilteredData()
  }

  filtered = applyHeaderColumnFilters(filtered)
  const sorted = applySortToArray(filtered, rules)
  basicDataTotal.value = sorted.length

  if (rules.length > 0) {
    const start = (basicDataPageNum.value - 1) * basicDataPageSize.value
    const end = start + basicDataPageSize.value
    return sorted.slice(start, end)
  }
  const cacheKey = `basicData-${basicDataPageNum.value}-${basicDataPageSize.value}-${sorted.length}`
  if (paginatedDataCache.value[cacheKey]) {
    return paginatedDataCache.value[cacheKey]
  }
  const start = (basicDataPageNum.value - 1) * basicDataPageSize.value
  const end = start + basicDataPageSize.value
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) {
    delete paginatedDataCache.value[keys[0]]
  }
  paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// PCBA项目基础数据显示（按年过滤+前端分页，与光学投产一致）
const pcbaDataDisplay = computed(() => {
  if (!queryYear.value) return []
  const year = queryYear.value.toString()
  // 过滤出当前年份且 isPCBA 为 true 的数据
  let filtered = tableData.value.filter(row => {
    if (row.isPCBA !== true || row.isImported || row.isBOM) return false
    return (row.year || '').toString() === year
  })
  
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
  
  const rules = activeSortRules.value
  filtered = applyHeaderColumnFilters(filtered)
  const sorted = applySortToArray(filtered, rules)
  pcbaDataTotal.value = sorted.length
  
  if (rules.length > 0) {
    const start = (pcbaDataPageNum.value - 1) * pcbaDataPageSize.value
    const end = start + pcbaDataPageSize.value
    return sorted.slice(start, end)
  }
  const cacheKey = `pcbaData-${pcbaDataPageNum.value}-${pcbaDataPageSize.value}-${sorted.length}`
  if (paginatedDataCache.value[cacheKey]) {
    return paginatedDataCache.value[cacheKey]
  }
  const start = (pcbaDataPageNum.value - 1) * pcbaDataPageSize.value
  const end = start + pcbaDataPageSize.value
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(paginatedDataCache.value)
  if (keys.length > 10) {
    delete paginatedDataCache.value[keys[0]]
  }
  paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// BOM清单基础数据显示（按年过滤+前端分页，与光学投产一致）
const bomDataDisplay = computed(() => {
  if (!queryYear.value) return []
  const year = queryYear.value.toString()
  // 过滤出当前年份且 isBOM 为 true 的数据
  let filtered = tableData.value.filter(row => {
    if (row.isBOM !== true || row.isImported || row.isPCBA) return false
    return (row.year || '').toString() === year
  })
  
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
  
  const rules = activeSortRules.value
  filtered = applyHeaderColumnFilters(filtered)
  const sorted = applySortToArray(filtered, rules)
  bomDataTotal.value = sorted.length
  
  const start = (bomDataPageNum.value - 1) * bomDataPageSize.value
  const end = start + bomDataPageSize.value
  let paginated = sorted.slice(start, end)
  if (rules.length > 0) {
    // 有排序时不用缓存，对当前页计算需求用量后直接返回
    paginated.forEach(row => {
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
      if (result !== '' && result !== null && result !== undefined) {
        const num = parseFloat(result)
        if (!isNaN(num)) {
          row['需求用量'] = formatTwoDecimals(num)
          return
        }
      }
      row['需求用量'] = result || ''
    })
    return paginated
  }
  const cacheKey = `bomData-${bomDataPageNum.value}-${bomDataPageSize.value}-${sorted.length}`
  if (paginatedDataCache.value[cacheKey]) {
    return paginatedDataCache.value[cacheKey]
  }
  
  // 计算需求用量：IF(优先级="",Qty_BOM,IF(优先级=1,Qty_BOM,IF(优先级<>1,0)))
  paginated.forEach(row => {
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

// BOM清单基础数据分页处理
const handleBomDataPageChange = (page) => {
  bomDataPageNum.value = page
}

const handleBomDataPageSizeChange = (size) => {
  bomDataPageSize.value = size
  bomDataPageNum.value = 1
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
  padding: '4px 12px',
      fontWeight: '600'
    }
  }
  
  // 判断是否过期
  const expired = isColumnExpired(column.property)
  
  
  // 如果是过期列，使用灰色背景
  if (expired) {
    return {
      background: '#d3d3d3',
      backgroundColor: '#d3d3d3',
      color: '#888888',
      textAlign: 'center',
      fontSize: '12px',
      padding: '4px 12px',
      fontWeight: '600'
    }
  }
  
  // 默认样式
  return {
    background: '#B7DEE8',
  color: '#1e293b',
  textAlign: 'center',
  fontSize: '12px',
  padding: '4px 12px',
    fontWeight: '600'
}
}

// 动态单元格样式函数
const getCellStyle = ({ column, rowIndex, columnIndex }) => {
  // 如果是过期列，使用灰色背景
  if (column && isColumnExpired(column.property)) {
    const base = {
  fontSize: '13px',
  padding: '2px 12px',
      background: '#e8e8e8',
      backgroundColor: '#e8e8e8',
      color: '#888888'
    }
    return applySelectionCellStyle(activeTab.value, rowIndex, columnIndex, base)
}

  // 默认样式
  const base = {
    fontSize: '13px',
    padding: '2px 12px',
    color: '#475569'
  }
  return applySelectionCellStyle(activeTab.value, rowIndex, columnIndex, base)
}

const headerCellStyle = {
  background: '#f5f7fa',
  color: '#1e293b',
  textAlign: 'center',
  fontSize: '12px',
  padding: '4px 12px',
  fontWeight: '600'
}

const cellStyle = {
  fontSize: '13px',
  padding: '2px 12px',
  color: '#475569'
}

// 计算总需求：该年 48 个周期列的值之和（所有表头）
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

// 计算剩余需求：仅未过期周期列的值之和
const calculateRemainingTotal = (row) => {
  let total = 0
  anchorKeysForYear(resolveLplanYear(queryYear.value)).forEach(periodKey => {
    if (isWeekExpired(periodKey)) return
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
  
  // 项目号、项目代码等不是数字格式，原样显示，不加千分位逗号（光学/PCBA 项目号、BOM 项目代码）
  if (prop === '项目号' || prop === '项目代码') {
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

// 处理年份变化：按新年份加载光学、PCBA、BOM
const handleYearChange = async () => {
  const currentYear = queryYear.value
  if (currentYear && currentYear !== previousYear.value) {
    basicDataPageNum.value = 1
    await loadYearData(currentYear)
    await loadPCBAData()
    await loadBOMData()
    previousYear.value = currentYear
  }
}

// 查询触发按钮：按当前年份重新加载数据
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
    await loadYearData(year)
    await loadPCBAData()
    await loadBOMData()
    previousYear.value = year
    ElMessage.success('查询完成')
  } catch (e) {
    ElMessage.error('查询失败: ' + (e?.message || '未知错误'))
  } finally {
    loading.close()
  }
}

/** 与需求计划「清除筛选」一致：工具栏关键字 + 表头勾选筛选 + 排序 */
const clearAllLplanFilters = () => {
  filterConditions.value = [{ column: '', keyword: '' }]
  headerFilterState.value = {}
  sortRules.value = []
  filteredDataCache.value = null
  filteredDataCacheYear.value = null
  paginatedDataCache.value = {}
  basicDataPageNum.value = 1
  pcbaDataPageNum.value = 1
  bomDataPageNum.value = 1
  ElMessage.success('已清除所有筛选')
}

// 获取导入项目的实际行索引（考虑分页偏移）
const getImportActualRowIndex = (rowIndex) => {
  return (importPageNum.value - 1) * importPageSize.value + rowIndex
}

// 处理导入项目分页大小变化
const handleImportPageSizeChange = (val) => {
  importPageSize.value = val
  importPageNum.value = 1
  // 重置选中和编辑状态
  importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

// 处理导入项目页码变化
const handleImportPageChange = (val) => {
  importPageNum.value = val
  // 重置选中和编辑状态
  const firstRowIndex = (val - 1) * importPageSize.value
  importSelectedCell.value = { rowIndex: firstRowIndex, colIndex: 0 }
  importEditingCell.value = { rowIndex: -1, colIndex: -1 }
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
  importPageNum.value = 1  // 重置到第一页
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
  importPageNum.value = 1  // 重置分页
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
  
  // 如果目标行不在当前页，自动切换到对应页面
  const targetPage = Math.floor(rowIndex / importPageSize.value) + 1
  if (targetPage !== importPageNum.value) {
    importPageNum.value = targetPage
    // 等待页面切换后再设置选中状态
    nextTick(() => {
      stopImportEdit()
      importSelectedCell.value = { rowIndex, colIndex }
      updateImportCurrentCell(rowIndex, colIndex)
      setTimeout(() => {
        if (importColumns[colIndex]) {
          startImportEdit(rowIndex, colIndex, importColumns[colIndex].prop)
        }
      }, 50)
    })
    return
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
  
  // 粘贴后，如果粘贴的数据不在当前页，自动切换到包含粘贴起始行的页面
  const startRowPage = Math.floor(startRow / importPageSize.value) + 1
  if (startRowPage !== importPageNum.value) {
    importPageNum.value = startRowPage
  }
  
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
    // 需要为每个项目添加48个周期列（初始值为空）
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

// 获取导入PCBA项目的实际行索引（考虑分页偏移）
const getImportPCBAActualRowIndex = (rowIndex) => {
  return (importPCBAPageNum.value - 1) * importPCBAPageSize.value + rowIndex
}

// 处理导入PCBA项目分页大小变化
const handleImportPCBAPageSizeChange = (val) => {
  importPCBAPageSize.value = val
  importPCBAPageNum.value = 1
  // 重置选中和编辑状态
  importPCBASelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importPCBAEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

// 处理导入PCBA项目页码变化
const handleImportPCBAPageChange = (val) => {
  importPCBAPageNum.value = val
  // 重置选中和编辑状态
  const firstRowIndex = (val - 1) * importPCBAPageSize.value
  importPCBASelectedCell.value = { rowIndex: firstRowIndex, colIndex: 0 }
  importPCBAEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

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
  importPCBAPageNum.value = 1  // 重置到第一页
}

// 关闭PCBA项目导入弹窗
const closeImportPCBADialog = () => {
  importPCBADialogVisible.value = false
  importPCBATableData.value = []
  importPCBAPageNum.value = 1  // 重置分页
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
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= importPCBATableData.value.length) {
    // 如果超出范围，添加新行
    const newRow = {}
    importPCBAColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    importPCBATableData.value.push(newRow)
  }
  if (colIndex >= importPCBAColumns.length) {
    colIndex = importPCBAColumns.length - 1
  }
  
  // 如果目标行不在当前页，自动切换到对应页面
  const targetPage = Math.floor(rowIndex / importPCBAPageSize.value) + 1
  if (targetPage !== importPCBAPageNum.value) {
    importPCBAPageNum.value = targetPage
    // 等待页面切换后再设置选中状态
    nextTick(() => {
      stopImportPCBAEdit()
      importPCBASelectedCell.value = { rowIndex, colIndex }
      nextTick(() => {
        startImportPCBAEdit(rowIndex, colIndex, importPCBAColumns[colIndex].prop)
      })
    })
    return
  }
  
  stopImportPCBAEdit()
  importPCBASelectedCell.value = { rowIndex, colIndex }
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
  
  // 粘贴后，如果粘贴的数据不在当前页，自动切换到包含粘贴起始行的页面
  const startRowPage = Math.floor(startRowIndex / importPCBAPageSize.value) + 1
  if (startRowPage !== importPCBAPageNum.value) {
    importPCBAPageNum.value = startRowPage
  }
  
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
    // 过滤空行（项目、项目号和PCBA/EVB料号全部为空的行）
    // 允许部分字段为空，只要复合主键拼起来不重复即可
    const validData = importPCBATableData.value.filter(row => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      const pcbaEvbPn = (row['PCBA/EVB料号'] || '').trim()
      // 只要至少有一个字段不为空，就认为是有效数据
      return project !== '' || projectNo !== '' || pcbaEvbPn !== ''
    })
    
    if (validData.length === 0) {
      ElMessage.warning('请至少填写一条有效的PCBA项目数据（项目、项目号和PCBA/EVB料号不能全部为空）')
      isImportingPCBA.value = false
      return
    }
    
    // 以项目+项目号+PCBA/EVB料号为唯一标识（新的复合主键），检查重复并覆盖
    let addedCount = 0
    let updatedCount = 0
    
    validData.forEach(newRow => {
      const project = (newRow['项目'] || '').trim()
      const projectNo = (newRow['项目号'] || '').trim()
      const pcbaEvbPn = (newRow['PCBA/EVB料号'] || '').trim()
      
      // 标记为PCBA项目
      newRow.isPCBA = true
      
      // 查找是否已存在相同的项目+项目号+PCBA/EVB料号（新的复合主键）
      const existingIndex = tableData.value.findIndex(row => {
        const existingProject = (row['项目'] || '').trim()
        const existingProjectNo = (row['项目号'] || '').trim()
        const existingPcbaEvbPn = (row['PCBA/EVB料号'] || '').trim()
        return existingProject === project && 
               existingProjectNo === projectNo && 
               existingPcbaEvbPn === pcbaEvbPn &&
               row.isPCBA === true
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
    
    // 调用后端API保存PCBA项目数据（按年）
    const pcbaYear = queryYear.value ? parseInt(queryYear.value, 10) : null
    if (!pcbaYear) {
      ElMessage.error('请先选择年份')
      return
    }
    try {
      await savePCBAProjects(backendData, pcbaYear)
      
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

// 获取导入BOM项目的实际行索引（考虑分页偏移）
const getImportBOMActualRowIndex = (rowIndex) => {
  return (importBOMPageNum.value - 1) * importBOMPageSize.value + rowIndex
}

// 处理导入BOM项目分页大小变化
const handleImportBOMPageSizeChange = (val) => {
  importBOMPageSize.value = val
  importBOMPageNum.value = 1
  // 重置选中和编辑状态
  importBOMSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  importBOMEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

// 处理导入BOM项目页码变化
const handleImportBOMPageChange = (val) => {
  importBOMPageNum.value = val
  // 重置选中和编辑状态
  const firstRowIndex = (val - 1) * importBOMPageSize.value
  importBOMSelectedCell.value = { rowIndex: firstRowIndex, colIndex: 0 }
  importBOMEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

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
  importBOMPageNum.value = 1
  importBOMProgress.value = 0
  importBOMProgressText.value = ''
}

// 关闭BOM清单导入弹窗
const closeImportBOMDialog = () => {
  importBOMDialogVisible.value = false
  importBOMTableData.value = []
  importBOMPageNum.value = 1
  importBOMProgress.value = 0
  importBOMProgressText.value = ''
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
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= importBOMTableData.value.length) {
    // 如果超出范围，添加新行
    const newRow = {}
    importBOMColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    importBOMTableData.value.push(newRow)
  }
  if (colIndex >= importBOMColumns.length) {
    colIndex = importBOMColumns.length - 1
  }
  
  // 如果目标行不在当前页，自动切换到对应页面
  const targetPage = Math.floor(rowIndex / importBOMPageSize.value) + 1
  if (targetPage !== importBOMPageNum.value) {
    importBOMPageNum.value = targetPage
    // 等待页面切换后再设置选中状态
    nextTick(() => {
      stopImportBOMEdit()
      importBOMSelectedCell.value = { rowIndex, colIndex }
      nextTick(() => {
        startImportBOMEdit(rowIndex, colIndex, importBOMColumns[colIndex].prop)
      })
    })
    return
  }
  
  stopImportBOMEdit()
  importBOMSelectedCell.value = { rowIndex, colIndex }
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

// 智能解析粘贴的文本，处理包含换行符的单元格值
const parsePastedTextWithNewlines = (text, expectedColumns) => {
  const rawLines = text.split('\n')
  // 过滤掉空行
  const nonEmptyLines = rawLines.filter(line => line.trim() !== '')
  
  if (nonEmptyLines.length === 0) return []
  
  // 先统计第一行的列数作为参考
  const firstLineCells = nonEmptyLines[0].split('\t')
  const referenceColumnCount = firstLineCells.length
  
  const parsedRows = []
  let currentRowCells = []
  
  for (let i = 0; i < nonEmptyLines.length; i++) {
    const line = nonEmptyLines[i]
    const cells = line.split('\t')
    
    if (currentRowCells.length === 0) {
      // 开始新行
      currentRowCells = [...cells]
    } else {
      // 检查当前行的列数
      const currentColumnCount = currentRowCells.length
      
      // 如果当前行已经达到或超过预期列数，保存并开始新行
      if (currentColumnCount >= expectedColumns) {
        parsedRows.push([...currentRowCells])
        currentRowCells = [...cells]
      } else {
        // 当前行列数不足，检查这一行是否是上一行的继续
        // 判断标准：如果这一行的第一列很短（可能是换行符后的内容），且合并后不超过预期列数
        const firstCellLength = cells[0] ? cells[0].trim().length : 0
        const wouldBeColumnCount = currentColumnCount + cells.length - 1
        
        // 如果第一列很短（小于20个字符），且合并后不超过预期列数，则合并
        if (firstCellLength < 20 && wouldBeColumnCount <= expectedColumns) {
          // 合并：将当前行的第一列追加到上一行的最后一列（保留换行符）
          if (currentRowCells.length > 0) {
            currentRowCells[currentRowCells.length - 1] += '\n' + (cells[0] || '')
          }
          // 添加剩余列
          for (let j = 1; j < cells.length; j++) {
            currentRowCells.push(cells[j] || '')
          }
        } else {
          // 不是继续，保存上一行，开始新行
          parsedRows.push([...currentRowCells])
          currentRowCells = [...cells]
        }
      }
    }
  }
  
  // 保存最后一行
  if (currentRowCells.length > 0) {
    parsedRows.push(currentRowCells)
  }
  
  return parsedRows
}

const handleImportBOMPaste = async (event) => {
  // 粘贴前保存历史记录
  saveImportBOMHistory()
  
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  
  if (!text) return
  
  const expectedColumns = importBOMColumns.length
  const parsedRows = parsePastedTextWithNewlines(text, expectedColumns)
  
  if (parsedRows.length === 0) return
  
  const startRow = importBOMSelectedCell.value.rowIndex
  const startCol = importBOMSelectedCell.value.colIndex
  
  const requiredRows = startRow + parsedRows.length
  while (importBOMTableData.value.length < requiredRows) {
    const newRow = {}
    importBOMColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    importBOMTableData.value.push(newRow)
  }
  
  parsedRows.forEach((cells, rowIndex) => {
    const targetRowIndex = startRow + rowIndex
    
    if (targetRowIndex >= 0 && targetRowIndex < importBOMTableData.value.length) {
      cells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        
        if (colIndex >= 0 && colIndex < importBOMColumns.length) {
          importBOMTableData.value[targetRowIndex][importBOMColumns[colIndex].prop] = cell.trim()
        }
      })
    }
  })
  
  // 粘贴后，如果粘贴的数据不在当前页，自动切换到包含粘贴起始行的页面
  const startRowPage = Math.floor(startRow / importBOMPageSize.value) + 1
  if (startRowPage !== importBOMPageNum.value) {
    importBOMPageNum.value = startRowPage
  }
  
  ElMessage.success(`已粘贴 ${parsedRows.length} 行数据`)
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

// 确认导入BOM清单（分批请求以显示导入进度）
const BOM_IMPORT_CHUNK_SIZE = 1500  // 每批条数，便于前端显示进度

const confirmImportBOM = async () => {
  isImportingBOM.value = true
  importBOMProgress.value = 0
  importBOMProgressText.value = '准备导入...'

  try {
    // 不过滤空行，允许所有数据导入（包括字段为空的数据）
    const validData = importBOMTableData.value.filter(row => {
      // 至少有一个字段不为空即可
      return Object.values(row).some(value => value != null && String(value).trim() !== '')
    })

    if (validData.length === 0) {
      ElMessage.warning('请至少填写一条有效的BOM清单数据')
      isImportingBOM.value = false
      importBOMProgress.value = 0
      importBOMProgressText.value = ''
      return
    }

    // 不在前端做“项目清单名称+项目代码+BOM料号”的去重，保持每一行独立
    validData.forEach(newRow => {
      newRow.isBOM = true
    })

    // 将前端字段名映射到后端字段名，并添加导入序号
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
      importOrder: index + 1
    }))

    const bomYear = queryYear.value ? parseInt(queryYear.value, 10) : null
    if (!bomYear) {
      ElMessage.error('请先选择年份')
      return
    }

    const total = backendData.length
    const totalChunks = Math.ceil(total / BOM_IMPORT_CHUNK_SIZE)
    let totalInsertCount = 0
    let totalUpdateCount = 0
    let totalFailCount = 0
    const allFailMessages = []

    for (let i = 0; i < totalChunks; i++) {
      const start = i * BOM_IMPORT_CHUNK_SIZE
      const end = Math.min(start + BOM_IMPORT_CHUNK_SIZE, total)
      const chunk = backendData.slice(start, end)
      const sent = end

      importBOMProgressText.value = `正在导入第 ${i + 1}/${totalChunks} 批（${sent}/${total} 条）`
      importBOMProgress.value = Math.round((i / totalChunks) * 100)

      const response = await saveBOMData(chunk, bomYear)
      const result = response.data || response || {}
      totalInsertCount += result.insertCount || 0
      totalUpdateCount += result.updateCount || 0
      totalFailCount += result.failCount || 0
      if (Array.isArray(result.failMessages)) {
        allFailMessages.push(...result.failMessages)
      }

      importBOMProgress.value = Math.round(((i + 1) / totalChunks) * 100)
    }

    importBOMProgressText.value = '导入完成，正在刷新列表...'
    importBOMProgress.value = 100

    let message = ''
    if (totalInsertCount > 0 && totalUpdateCount > 0) {
      message = `成功导入：新增 ${totalInsertCount} 条，更新 ${totalUpdateCount} 条BOM清单数据`
    } else if (totalInsertCount > 0) {
      message = `成功导入 ${totalInsertCount} 条BOM清单数据`
    } else if (totalUpdateCount > 0) {
      message = `成功更新 ${totalUpdateCount} 条BOM清单数据`
    }

    if (totalFailCount > 0) {
      const displayFailMessages = allFailMessages.slice(0, 10)
      const moreFailCount = allFailMessages.length > 10 ? `等共 ${allFailMessages.length} 条失败信息` : ''
      const failInfo = displayFailMessages.join('；') + moreFailCount
      ElMessage.warning(`${message}，但有 ${totalFailCount} 条数据导入失败：${failInfo}`)
      console.warn('BOM导入失败详情：', allFailMessages)
    } else {
      ElMessage.success(message)
    }

    closeImportBOMDialog()
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    await loadBOMData()
  } catch (error) {
    ElMessage.error('导入BOM清单失败: ' + (error.message || '未知错误'))
    console.error('BOM导入错误：', error)
  } finally {
    isImportingBOM.value = false
    importBOMProgress.value = 0
    importBOMProgressText.value = ''
  }
}

// 打开删除项目对话框
// 打开删除类型选择对话框
const openDeleteProjectDialog = () => {
  deleteTypeDialogVisible.value = true
}

// 选择删除类型（点击每个按钮时先查询对应项目，再弹出删除弹窗）
const selectDeleteType = async (type) => {
  currentDeleteType.value = type
  deleteTypeDialogVisible.value = false
  
  try {
    if (type === 'optical') {
      // 查询当前年份的光学基础数据
      const currentYear = queryYear.value || String(new Date().getFullYear())
      await loadYearData(currentYear)
      deleteProjectSelectedRows.value = []
      deleteProjectDialogVisible.value = true
    } else if (type === 'pcba') {
      // 查询PCBA项目基础数据
      await loadPCBAData()
      deletePCBASelectedRows.value = []
      deletePCBADialogVisible.value = true
    } else if (type === 'bom') {
      // 直接清空BOM表
      console.log('[LPLAN][Delete] BOM清空流程开始')
      try {
        console.log('[LPLAN][Delete] 显示确认对话框')
        await ElMessageBox.confirm(
          '确定要清空所有BOM清单基础数据吗？此操作将删除所有BOM数据，且不可恢复。',
          '确认清空',
          {
            confirmButtonText: '确定',
            cancelButtonText: '取消',
            type: 'warning'
          }
        )

        console.log('[LPLAN][Delete] 用户确认，开始调用清空API')
        // 调用清空API
        const result = await clearAllBOMData()
        console.log('[LPLAN][Delete] 清空API返回结果:', result)
        const clearResult = result.data || result || {}
        console.log('[LPLAN][Delete] 处理后的结果:', clearResult)
        
        if (clearResult.success) {
          console.log('[LPLAN][Delete] 清空成功')
          ElMessage.success(clearResult.message || 'BOM表已成功清空')
          
          // 清除缓存
          filteredDataCache.value = null
          filteredDataCacheYear.value = null
          paginatedDataCache.value = {}

          // 重新加载BOM数据
          console.log('[LPLAN][Delete] 重新加载BOM数据')
          await loadBOMData()
          console.log('[LPLAN][Delete] BOM数据重新加载完成')
        } else {
          console.error('[LPLAN][Delete] 清空失败:', clearResult.message)
          ElMessage.error(clearResult.message || '清空BOM表失败')
        }
      } catch (error) {
        console.error('[LPLAN][Delete] 清空BOM数据异常:', error)
        if (error !== 'cancel') {
          ElMessage.error('清空BOM数据失败: ' + (error.message || '未知错误'))
        } else {
          console.log('[LPLAN][Delete] 用户取消了清空操作')
        }
      }
    }
  } catch (error) {
    ElMessage.error('加载可删除数据失败：' + (error.message || '未知错误'))
  }
}

// 关闭删除项目对话框
const closeDeleteProjectDialog = () => {
  deleteProjectDialogVisible.value = false
  deleteProjectSelectedRows.value = []
}

// 关闭删除PCBA对话框
const closePCBADeleteDialog = () => {
  deletePCBADialogVisible.value = false
  deletePCBASelectedRows.value = []
}


// 处理删除项目弹窗的选择变化
const handleDeleteProjectSelectionChange = (selection) => {
  deleteProjectSelectedRows.value = selection
}

// 处理删除PCBA弹窗的选择变化
const handleDeletePCBASelectionChange = (selection) => {
  deletePCBASelectedRows.value = selection
}


// ========== 变更数据相关方法 ==========
const openAddDataDialog = async () => {
  // 只显示项目和项目号、周期列；周列按时间顺序（不把过期列放到后面）
  editableColumns.value = [...(changeDataDialogColumns.value || [])]
  
  // 如果是从基础数据tab选中数据带入
  if (activeTab.value === 'basicData' && selectedRows.value && selectedRows.value.length > 0) {
    editableTableData.value = selectedRows.value.map(row => {
      const newRow = {}
      editableColumns.value.forEach(col => {
        newRow[col.prop] = row[col.prop] || ''
      })
      return newRow
    })
    // 如果选中的数据少于10行,补充空行到10行
    while (editableTableData.value.length < 10) {
      const newRow = {}
      editableColumns.value.forEach(col => {
        newRow[col.prop] = ''
      })
      editableTableData.value.push(newRow)
    }
  } else {
    // 没有勾选数据时,初始化10行空数据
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
  changeDataUndoStack.value = []
  changeDataRedoStack.value = []
  
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  changeDataSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  changeDataCurrentCell.value = ''
  addDataDialogVisible.value = true
  
  await nextTick()
  // 聚焦到第一个单元格
  if (changeDataTableWrapper.value) {
    changeDataTableWrapper.value.focus()
  }
}

const closeAddDataDialog = () => {
  addDataDialogVisible.value = false
  editableTableData.value = []
  editableColumns.value = []
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
  changeDataSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  changeDataCurrentCell.value = ''
}

const deleteChangeDataRow = (rowIndex) => {
  if (editableTableData.value.length <= 1) {
    ElMessage.warning('至少需要保留一行数据')
    return
  }
  editableTableData.value.splice(rowIndex, 1)
  ElMessage.success('已删除该行')
}

const insertChangeDataRowAbove = (rowIndex) => {
  const newRow = {}
  editableColumns.value.forEach(col => {
    newRow[col.prop] = ''
  })
  editableTableData.value.splice(rowIndex, 0, newRow)
  changeDataSelectedCell.value = { rowIndex, colIndex: 0 }
  ElMessage.success('已在上方插入一行')
}

// 查看项目：把当前所有数据的 项目-项目号 填充到变更数据表格
const fillChangeDataWithProjects = () => {
  const currentYear = (queryYear.value || String(new Date().getFullYear())).toString()
  if (!currentYear) {
    ElMessage.warning('请先选择年份')
    return
  }
  const list = tableData.value.filter(row => {
    if (row.isImported !== true || row.isPCBA === true || row.isBOM === true) return false
    return (row.year || '').toString() === currentYear
  })
  const seen = new Set()
  const rows = []
  list.forEach(row => {
    const project = (row['项目'] || '').trim()
    const projectNo = (row['项目号'] || '').trim()
    if (!project && !projectNo) return
    const key = `${project}\t${projectNo}`
    if (seen.has(key)) return
    seen.add(key)
    const newRow = {}
    editableColumns.value.forEach(col => {
      if (col.prop === '项目') newRow[col.prop] = project
      else if (col.prop === '项目号') newRow[col.prop] = projectNo
      else newRow[col.prop] = ''
    })
    rows.push(newRow)
  })
  if (rows.length === 0) {
    ElMessage.warning('当前年份暂无项目数据，请先查询或导入项目')
    return
  }
  editableTableData.value = rows
  changeDataUndoStack.value = []
  changeDataRedoStack.value = []
  ElMessage.success(`已填充 ${rows.length} 个项目`)
}

const fillDefaultData = async () => {
  if (!editableTableData.value || editableTableData.value.length === 0) {
    ElMessage.warning('没有可填充的数据')
    return
  }
  
  const currentYear = queryYear.value || String(new Date().getFullYear())
  const year = parseInt(currentYear)
  
  if (!year) {
    ElMessage.error('请先选择年份')
    return
  }
  
  ElMessage.info('正在查询数据...')
  
  // 收集需要查询的项目
  const projectsToFill = []
  editableTableData.value.forEach((row, rowIndex) => {
    const project = (row['项目'] || '').trim()
    const projectNo = (row['项目号'] || '').trim()
    if (project && projectNo) {
      projectsToFill.push({ project, projectNo, rowIndex })
    }
  })
  
  if (projectsToFill.length === 0) {
    ElMessage.warning('请先填写项目和项目号')
    return
  }
  
  // 从 tableData 中查找匹配的数据（必须匹配当前年份）
  let filledCount = 0
  projectsToFill.forEach(({ project, projectNo, rowIndex }) => {
    // 查找匹配的数据：项目名+项目号+年份 都要匹配
    const matchedRow = tableData.value.find(r => {
      const rProject = (r['项目'] || '').trim()
      const rProjectNo = (r['项目号'] || '').trim()
      const rYear = (r.year || '').toString()
      return rProject === project && rProjectNo === projectNo && rYear === currentYear
    })
    
    if (matchedRow) {
      // 填充周期数据
      editableColumns.value.forEach(col => {
        if (col.prop.includes('`')) {
          const value = matchedRow[col.prop]
          // 只填充有值的数据，空值不填充
          if (value !== '' && value !== null && value !== undefined) {
            editableTableData.value[rowIndex][col.prop] = value
          }
        }
      })
      filledCount++
    }
  })
  
  if (filledCount > 0) {
    ElMessage.success(`成功填充 ${filledCount} 行数据`)
  } else {
    ElMessage.warning('未找到匹配的数据')
  }
}

const startChangeDataEdit = (rowIndex, colIndex, prop) => {
  changeDataEditingCell.value = { rowIndex, colIndex }
  changeDataSelectedCell.value = { rowIndex, colIndex }
  changeDataCurrentCell.value = prop
  
  nextTick(() => {
    if (changeDataCellInput.value && Array.isArray(changeDataCellInput.value)) {
      const input = changeDataCellInput.value[0]
      if (input) {
        input.focus()
        input.select()
      }
    } else if (changeDataCellInput.value) {
      changeDataCellInput.value.focus()
      changeDataCellInput.value.select()
    }
  })
}

const stopChangeDataEdit = () => {
  changeDataEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const handleChangeDataCellBlur = () => {
  // 延迟停止编辑,给其他操作时间
  setTimeout(() => {
    stopChangeDataEdit()
  }, 200)
}

const handleChangeDataCellKeyDown = (event, rowIndex, colIndex) => {
  if (event.key === 'Enter') {
    event.preventDefault()
    event.stopPropagation()
    startChangeDataEdit(rowIndex, colIndex, editableColumns.value[colIndex].prop)
  }
}

const handleChangeDataEnterKey = (event) => {
  if (!event) return
  event.preventDefault()
  event.stopPropagation()
}

const moveToNextChangeDataCell = (rowIndex, colIndex, isEnter) => {
  let nextRow = rowIndex
  let nextCol = colIndex + 1
  
  if (nextCol >= editableColumns.value.length) {
    nextCol = 0
    nextRow++
    if (nextRow >= editableTableData.value.length) {
      // 到达最后,添加新行
      const newRow = {}
      editableColumns.value.forEach(col => {
        newRow[col.prop] = ''
      })
      editableTableData.value.push(newRow)
    }
  }
  
  startChangeDataEdit(nextRow, nextCol, editableColumns.value[nextCol].prop)
}

const moveToChangeDataCell = (rowIndex, colIndex) => {
  if (rowIndex < 0 || rowIndex >= editableTableData.value.length) return
  if (colIndex < 0 || colIndex >= editableColumns.value.length) return
  
  startChangeDataEdit(rowIndex, colIndex, editableColumns.value[colIndex].prop)
}

const handleChangeDataPaste = (event) => {
  event.preventDefault()
  const clipboardData = event.clipboardData || window.clipboardData
  const pastedData = clipboardData.getData('text')
  
  if (!pastedData) return
  
  // 与 Excel 一致：\n 表示下一行，\t 表示下一列
  // 保留空行（不过滤只有空白字符的行），以便识别空行
  const rows = pastedData.split('\n')
  const startRowIndex = changeDataSelectedCell.value.rowIndex
  const startColIndex = changeDataSelectedCell.value.colIndex
  
  // 统计非空行数和最大列数
  let nonEmptyRows = 0
  let maxCols = 0
  rows.forEach((row) => {
    const trimmedRow = row.trim()
    if (trimmedRow) {
      nonEmptyRows++
      const cells = row.split('\t')
      if (cells.length > maxCols) maxCols = cells.length
    } else {
      // 空行也算一列
      if (maxCols === 0) maxCols = 1
    }
  })
  
  rows.forEach((row, rowOffset) => {
    const cells = row.split('\t')
    const targetRowIndex = startRowIndex + rowOffset
    
    while (targetRowIndex >= editableTableData.value.length) {
      const newRow = {}
      editableColumns.value.forEach(col => {
        newRow[col.prop] = ''
      })
      editableTableData.value.push(newRow)
    }
    
    cells.forEach((cell, colOffset) => {
      const targetColIndex = startColIndex + colOffset
      if (targetColIndex < editableColumns.value.length) {
        const col = editableColumns.value[targetColIndex]
        // 单元格值 trim，但保留空行结构
        editableTableData.value[targetRowIndex][col.prop] = cell.trim()
      }
    })
  })
  
  ElMessage.success(`已粘贴 ${rows.length} 行（${nonEmptyRows} 行有数据）× ${maxCols} 列数据`)
}

const handleChangeDataKeyDown = (event) => {
  // 禁用 Enter，避免触发表单默认行为导致列表状态被重置
  if (event.key === 'Enter') {
    event.preventDefault()
    event.stopPropagation()
    return
  }
  // Ctrl+Z 撤销
  if (event.ctrlKey && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    // TODO: 实现撤销功能
  }
  // Ctrl+Y 重做
  if (event.ctrlKey && event.key === 'y') {
    event.preventDefault()
    // TODO: 实现重做功能
  }
}

const confirmAddData = async () => {
  // 过滤掉完全空的行
  const validData = editableTableData.value.filter(row => {
    return editableColumns.value.some(col => {
      const value = row[col.prop]
      return value !== '' && value !== null && value !== undefined
    })
  })
  
  if (validData.length === 0) {
    ElMessage.warning('请至少填写一行有效数据（项目和项目号不能同时为空）')
    return
  }
  
  isSubmittingChangeData.value = true
  
  try {
    const currentYear = queryYear.value || String(new Date().getFullYear())
    
    // 验证：检查每一行的项目和项目号是否在当前年份的已导入项目中存在
    // isImported=true 表示该项目已从数据库导入，必须先导入项目才能变更数据
    const importedProjects = tableData.value.filter(row => 
      row.isImported === true && row.year === currentYear
    )
    
    if (importedProjects.length === 0) {
      ElMessage.error(`${currentYear}年度尚未导入任何项目，请先通过"导入项目"功能导入项目数据`)
      isSubmittingChangeData.value = false
      return
    }
    
    const invalidRows = []
    
    validData.forEach((row, index) => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      
      if (project === '' && projectNo === '') {
        return // 跳过空行（已经在前面过滤了）
      }
      
      // 查找是否存在匹配的已导入项目（必须是当前年份且已导入）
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
        `第${row.index}行：项目"${row.project}"、项目号"${row.projectNo}"`
      ).join('\n')
      ElMessage.error({
        message: `以下项目在${currentYear}年度数据库中不存在，无法变更数据：\n${errorMsg}\n\n请先通过"导入项目"功能将这些项目导入到数据库中`,
        duration: 6000,
        dangerouslyUseHTMLString: false
      })
      isSubmittingChangeData.value = false
      return
    }
    
    // 构建要变更的数据（只包含项目信息和用户实际填写的周期数据）
    const fullDataToSave = validData.map(newRow => {
      const project = (newRow['项目'] || '').trim()
      const projectNo = (newRow['项目号'] || '').trim()
  
      // 构建变更数据：只包含项目标识和用户填写的周期数据
      const changeData = {
        '项目': project,
        '项目号': projectNo,
        year: currentYear
      }
      
      // 只添加用户实际填写的周期数据（非空、非null、非undefined）
      Object.keys(newRow).forEach(key => {
        if (key.includes('`')) {
          const value = newRow[key]
          // 只添加有值的字段，空值不发送给后端
          if (value !== '' && value !== null && value !== undefined) {
            changeData[key] = value
          }
        }
      })
      
      return changeData
    })
    
    // 只保留有周期数据的行：仅含项目、项目号的行不传输、不执行 SQL
    const dataToSave = fullDataToSave.filter(changeData => {
      const hasPeriodData = Object.keys(changeData).some(key => key.includes('`'))
      return hasPeriodData
    })
    
    if (dataToSave.length === 0) {
      ElMessage.warning('没有需要保存的变更数据（仅填写了项目、项目号的行已忽略，请至少填写周期数据）')
      isSubmittingChangeData.value = false
      return
    }
    
    // 保存到后台（传递查询时间用于并发检测）
    try {
      const response = await saveLPlanBasicData(dataToSave, currentYear, lastQueryTime.value)
      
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
    isSubmittingChangeData.value = false
  }
}

// 确认删除项目
// 导出所有tab数据
const exportCurrentTabData = async () => {
  const loading = ElLoading.service({
    lock: true,
    text: '正在导出数据，请稍候...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    await new Promise(resolve => setTimeout(resolve, 100))
    
    // 创建工作簿
    const workbook = XLSX.utils.book_new()
    
    // 获取光学投产基础数据的全部数据（不分页，不应用筛选条件）
    const getAllBasicData = () => {
      const year = queryYear.value
      return tableData.value.filter(row => {
        // 只选择光学项目：isImported为true，且不是PCBA和BOM类型
        if (row.isImported !== true || row.isPCBA === true || row.isBOM === true) return false
        // 如果年份为空，显示所有数据；否则只显示匹配年份的数据
        if (!year) return true
        if ((row.year || '').toString() !== year.toString()) return false
        return true
      })
    }
    
    // 获取PCBA项目基础数据的全部数据（不分页，不应用筛选条件）
    const getAllPCBAData = () => {
      return tableData.value.filter(row => row.isPCBA === true && !row.isImported && !row.isBOM)
    }
    
    // 获取BOM清单基础数据的全部数据（不分页，不应用筛选条件）
    const getAllBOMData = () => {
      return tableData.value.filter(row => row.isBOM === true && !row.isImported && !row.isPCBA)
    }
    
    // 定义所有tab的配置
    const tabConfigs = [
      {
        tabKey: 'basicData',
        tabName: '光学投产基础数据',
        getData: getAllBasicData,
        getColumns: () => {
          // 基础数据列定义（包含周期列）
          return basicDataColumns.value || []
        }
      },
      {
        tabKey: 'pcbaData',
        tabName: 'PCBA项目基础数据',
        getData: getAllPCBAData,
        getColumns: () => {
          return importPCBAColumns || []
        }
      },
      {
        tabKey: 'bomData',
        tabName: 'BOM清单基础数据',
        getData: getAllBOMData,
        getColumns: () => {
          return importBOMColumns || []
        }
      }
    ]
    
    // 为每个tab创建sheet
    tabConfigs.forEach(config => {
      const columns = config.getColumns()
      const allData = config.getData()
      
      if (!columns || columns.length === 0) {
        return // 跳过没有列定义的tab
      }
      
      if (allData.length === 0) {
        // 即使没有数据，也创建一个空的sheet
        const headers = columns.map(col => {
          if (Array.isArray(col.label)) {
            return col.label[0] || col.prop
          }
          return col.label || col.prop
        })
        const worksheet = XLSX.utils.json_to_sheet([], { header: headers })
        XLSX.utils.book_append_sheet(workbook, worksheet, config.tabName)
        return
      }
      
      // 构建表头
      const headers = columns.map(col => {
        if (Array.isArray(col.label)) {
          return col.label[0] || col.prop
        }
        return col.label || col.prop
      })
      
      // 构建数据行
      const rows = allData.map((row, index) => {
        const rowData = {}
        columns.forEach(col => {
          let value = ''
          if (col.prop === '总需求') {
            value = calculateTotal(row)
          } else if (col.prop === '剩余需求') {
            value = calculateRemainingTotal(row)
          } else if (col.prop && col.prop.endsWith('月')) {
            // 月份列需要聚合
            value = aggregateWeekToMonth(row, col.prop)
          } else if (col.prop === '需求用量') {
            // BOM需求用量需要计算
            value = calculateBOMRequiredQty(row)
          } else {
            value = row[col.prop] || ''
          }
          const headerLabel = Array.isArray(col.label) ? col.label[0] : (col.label || col.prop)
          rowData[headerLabel] = formatValue(col.prop, value)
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
}

const confirmDeleteProjects = async () => {
  // 防止重复点击
  if (isDeletingProjects.value) {
    return
  }
  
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
    
    isDeletingProjects.value = true
    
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
    }
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error('删除失败: ' + (error.message || '未知错误'))
    }
  } finally {
    isDeletingProjects.value = false
  }
}

// 确认删除PCBA项目
const confirmDeletePCBAProjects = async () => {
  // 防止重复点击
  if (isDeletingPCBA.value) {
    return
  }
  
  if (deletePCBASelectedRows.value.length === 0) {
    ElMessage.warning('请先选择要删除的PCBA项目')
    return
  }
  
  try {
    await ElMessageBox.confirm(
      `确定要删除选中的 ${deletePCBASelectedRows.value.length} 个PCBA项目吗？此操作将删除这些项目的所有数据，且不可恢复。`,
      '确认删除',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    
    isDeletingPCBA.value = true
    
    // 构建后端删除参数（按年+复合主键：年份-项目-项目号-PCBA/EVB料号）
    const pcbaYear = queryYear.value ? parseInt(queryYear.value, 10) : null
    const projects = deletePCBASelectedRows.value.map(row => ({
      project: (row['项目'] || '').trim(),
      projectNo: (row['项目号'] || '').trim(),
      pcbaEvbPn: (row['PCBA/EVB料号'] || '').trim(),
      year: pcbaYear
    }))
    
    console.log('[LPLAN][DeletePCBA] 准备删除的项目:', projects)
    
    // 调用后端API删除
    await deletePCBAProjects(projects)
    
    console.log('[LPLAN][DeletePCBA] 后端删除成功，开始刷新数据')
    
    // 清除缓存
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    ElMessage.success(`成功删除 ${deletePCBASelectedRows.value.length} 个PCBA项目`)
    closePCBADeleteDialog()
    
    // 重新加载PCBA数据，刷新页面
    await loadPCBAData()
    
    console.log('[LPLAN][DeletePCBA] 数据刷新完成')
  } catch (error) {
    console.error('[LPLAN][DeletePCBA] 删除失败:', error)
    if (error !== 'cancel') {
      ElMessage.error('删除失败: ' + (error.message || '未知错误'))
    }
  } finally {
    isDeletingPCBA.value = false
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
      
      // 确保所有必需的字段都存在
      if (!row['项目']) row['项目'] = ''
      if (!row['项目号']) row['项目号'] = ''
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
    await loadBasicCellNoteMarkers()
    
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
      await loadBasicCellNoteMarkers()
    } else {
      // 其他错误才提示
      ElMessage.warning(`加载 ${year} 年数据失败: ${error.message || '未知错误'}`)
    }
  }
}

// 加载PCBA数据（按年，与光学投产一致）
const loadPCBAData = async () => {
  const year = queryYear.value ? parseInt(queryYear.value, 10) : null
  if (!year) return
  try {
    const response = await getPCBAData(year)
    let data = []
    
    if (response) {
      if (Array.isArray(response)) {
        data = response
      } else if (response.data) {
        if (Array.isArray(response.data)) {
          data = response.data
        } else if (response.data.data && Array.isArray(response.data.data)) {
          data = response.data.data
        } else if (response.data.list && Array.isArray(response.data.list)) {
          data = response.data.list
        }
      }
    }
    
    const yearStr = year.toString()
    // 只移除当前年份的旧PCBA数据，保留其他年份
    tableData.value = tableData.value.filter(row => {
      if (!row.isPCBA) return true
      return (row.year || '').toString() !== yearStr
    })
    
    // 添加新的PCBA数据，并转换字段名，带上年份
    data.forEach(row => {
      const newRow = {
        year: yearStr,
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
        isPCBA: true
      }
      tableData.value.push(newRow)
    })
    
    // 清除缓存
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    await nextTick()
  } catch (error) {
    console.error('[LPLAN][LoadPCBA] error:', error)
    if (error.response && error.response.status !== 404) {
      ElMessage.error('加载PCBA数据失败: ' + (error.message || '未知错误'))
    }
  }
}

// 加载BOM数据（按年，与光学投产一致）
const loadBOMData = async () => {
  const year = queryYear.value ? parseInt(queryYear.value, 10) : null
  if (!year) return
  try {
    const response = await getBOMData(year)
    let data = []
    
    if (response) {
      if (Array.isArray(response)) {
        data = response
      } else if (response.data) {
        if (Array.isArray(response.data)) {
          data = response.data
        } else if (response.data.data && Array.isArray(response.data.data)) {
          data = response.data.data
        } else if (response.data.list && Array.isArray(response.data.list)) {
          data = response.data.list
        }
      }
    }
    
    const yearStr = year.toString()
    // 只移除当前年份的旧BOM数据，保留其他年份
    tableData.value = tableData.value.filter(row => {
      if (!row.isBOM) return true
      return (row.year || '').toString() !== yearStr
    })
    
    // 添加新的BOM数据，并转换字段名，带上年份
    data.forEach(row => {
      const newRow = {
        year: yearStr,
        '工厂': row.factory || '',
        '大制程': row.process || '',
        '项目清单名称': row.projectListName || '',
        '项目组': row.projectGroup || '',
        '物料类型': row.materialType || '',
        '使用机种': row.model || '',
        '项目代码': row.projectCode || '',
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
        isBOM: true
      }
      tableData.value.push(newRow)
    })
    
    // 清除缓存
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    await nextTick()
  } catch (error) {
    if (error.response && error.response.status !== 404) {
      console.error('加载BOM数据失败:', error)
    }
  }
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
      'basicData': 'tab-basic-data',
      'pcbaData': 'tab-pcba-data',
      'bomData': 'tab-bom-data',
      'partSummaryWeek': 'tab-part-summary-week',
      'partSummaryMonth': 'tab-part-summary-month',
      'reportLink': 'tab-report-link'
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

// 打开报表页面在新标签页
const openReportInNewTab = (e) => {
  if (e) {
    e.preventDefault()
    e.stopPropagation()
  }
  // 构建正确的URL：直接使用路径，去掉/#部分
  const basePath = window.location.pathname.split('/lplan')[0] || ''
  const reportUrl = `${window.location.origin}${basePath}/lplan?module=report`
  window.open(reportUrl, '_blank')
  // 阻止切换到该tab
  nextTick(() => {
    if (activeTab.value === 'reportLink') {
      activeTab.value = previousTab || 'basicData'
    }
  })
}

// 处理tab点击事件
let previousTab = 'basicData'
const handleTabClick = (tab) => {
  if (tab.name === 'reportLink') {
    // 打开新标签页到报表页面
    const basePath = window.location.pathname.split('/lplan')[0] || ''
    const reportUrl = `${window.location.origin}${basePath}/lplan?module=report`
    window.open(reportUrl, '_blank')
    // 阻止切换到该tab，恢复到之前的tab
    nextTick(() => {
      activeTab.value = previousTab
    })
  } else {
    // 保存当前tab作为previousTab
    previousTab = tab.name
  }
}

// 监听 tab 切换,确保 DOM 完全更新
let switchingTab = ref(false)
watch(activeTab, async (newTab, oldTab) => {
  if (newTab !== oldTab && newTab !== 'reportLink') {
    // 重置筛选条件（与需求计划切换 Tab 时清空表头筛选口径一致）
    filterConditions.value = [{ column: '', keyword: '' }]
    headerFilterState.value = {}
    sortRules.value = []
    filteredDataCache.value = null
    filteredDataCacheYear.value = null
    paginatedDataCache.value = {}
    
    // 设置切换状态,暂时隐藏内容
    switchingTab.value = true
    
    // 等待当前渲染完成
    await nextTick()
    
    // 短暂延迟,让 Vue 完全清理旧的 DOM
    await new Promise(resolve => setTimeout(resolve, 50))
    
    // 恢复显示
    switchingTab.value = false
    
    // 再次等待新内容渲染
    await nextTick()
  }
})

const triggerQuery = async () => {
  await handleQueryClick()
}

const triggerExport = async () => {
  await exportCurrentTabData()
}




onMounted(async () => {
  const loading = ElLoading.service({
    lock: true,
    text: '正在初始化，请稍候...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    // 恢复表头列宽缓存
    try {
      const saved = localStorage.getItem(COLUMN_WIDTHS_STORAGE_KEY)
      if (saved) {
        const parsed = JSON.parse(saved)
        if (parsed && typeof parsed === 'object') {
          columnWidths.value = { basicData: {}, pcbaData: {}, bomData: {}, ...parsed }
        }
      }
    } catch (_) {}
    const now = new Date()
    const currentYear = now.getFullYear()
    
    queryYear.value = String(currentYear)
    previousYear.value = String(currentYear) // 初始化时设置previousYear
    
    // 加载当前年份的数据
    await loadYearData(String(currentYear))
    
    // 加载PCBA和BOM数据
    await loadPCBAData()
    await loadBOMData()
    
    // 设置tab标签页背景色
    setupTabColors()
    
      loading.close()
  } catch (error) {
    loading.close()
    ElMessage.error('初始化失败')
  }
})

// Tab切换（光学投产计划合并为一个 Tab，由 [月][周] 按钮控制显示周表或月表）
const rpt_activeTab = ref('opticalPlan')  // 默认显示：光学投产计划

// 全局 月/周 切换：以 [月][周] 按钮为准，所有报表（光学、PCBA前置两周、PCBA原味）统一
const rpt_planViewType = ref('week')  // 'week' | 'month'
const rpt_currentPlanType = computed(() => rpt_planViewType.value)
const rpt_switchOpticalPlanType = (type) => {
  rpt_planViewType.value = type
}

// 筛选条件
const rpt_filterConditions = ref([
  { column: '', keyword: '' }  // 初始一个空的筛选条件
])

// 排序规则（支持多列排序；空数组表示不排序）
const rpt_sortRules = ref([])
const rpt_headerFilterState = ref({})
/** 表头勾选筛选中的「空白」，与需求计划投产明细 (空白) 一致 */
const rpt_LPLAN_HEADER_FILTER_EMPTY = '__LPLAN_FILTER_EMPTY__'

// 用 computed 显式依赖每条规则的 column/order，保证多列排序变化时表格会重新排序
const rpt_activeSortRules = computed(() => {
  return rpt_sortRules.value
    .filter(r => r && String(r.column || '').trim() !== '')
    .map(r => ({ column: r.column, order: r.order || 'asc' }))
})

// 表格 key 用排序状态，排序变化时强制表格重渲染以显示新顺序
const rpt_sortTableKey = computed(() =>
  rpt_activeSortRules.value.map(r => `${r.column}:${r.order}`).join('|') || 'no-sort'
)

const rpt_normalizeFilterValue = (value) => {
  if (value == null) return ''
  return String(value).trim()
}

/** 周列、月聚合列、过期/合计列：表头不提供筛选与排序（与 rpt_isDateRelatedColumn 一致） */
const rpt_isLplanPeriodTableHeaderColumn = (prop) => {
  if (!prop || typeof prop !== 'string') return false
  if (isLplanAnchorWeekKey(prop)) return true
  if (prop.includes('`')) return true
  if (prop.endsWith('月')) return true
  if (prop === '本月过期' || prop === '当月过期' || prop === 'Total-25' || prop === 'Total-26') return true
  return false
}

const rpt_getColumnFilteredValues = (prop) => {
  const values = rpt_headerFilterState.value?.[prop]
  return Array.isArray(values) ? values : []
}

const rpt_applyToolbarFilterConditions = (rows) => {
  const activeFilters = rpt_filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
  if (!activeFilters.length) return rows || []
  return (rows || []).filter(row =>
    activeFilters.every(filter => {
      const columnValue = row[filter.column]
      if (columnValue == null || columnValue === '') return false
      return String(columnValue).toLowerCase().includes(filter.keyword.trim().toLowerCase())
    })
  )
}

const rpt_applyHeaderColumnFiltersSkip = (rows, skipProp) => {
  const entries = Object.entries(rpt_headerFilterState.value || {})
    .filter(([p, values]) => p !== skipProp && Array.isArray(values) && values.length > 0)
  if (!entries.length) return rows || []
  return (rows || []).filter((row) =>
    entries.every(([prop, values]) => {
      if (rpt_isLplanPeriodTableHeaderColumn(prop)) return true
      const rowNorm = rpt_normalizeFilterValue(row?.[prop])
      return values.some((v) => {
        if (v === rpt_LPLAN_HEADER_FILTER_EMPTY) return rowNorm === ''
        return rowNorm === rpt_normalizeFilterValue(v)
      })
    })
  )
}

const rpt_buildColumnFilterKeysFromRows = (rows, prop) => {
  if (!prop || !Array.isArray(rows) || rows.length === 0) return []
  const set = new Set()
  let hasEmpty = false
  rows.forEach((row) => {
    const key = rpt_normalizeFilterValue(row?.[prop])
    if (!key) hasEmpty = true
    else set.add(key)
  })
  const arr = Array.from(set).sort((a, b) => String(a).localeCompare(String(b), 'zh-CN'))
  const out = hasEmpty ? [rpt_LPLAN_HEADER_FILTER_EMPTY, ...arr] : arr
  return out.slice(0, 200)
}

/** 光学报表：与 rpt_getFilteredData 一致的年份 + 工具栏条件，不含表头列筛选 */
const rpt_reportOpticalToolbarOnlyRows = computed(() => {
  const year = rpt_queryYear.value
  return rpt_tableData.value.filter(row => {
    if (row.isImported !== true) return false
    if (!year) return true
    if ((row.year || '').toString() !== String(year)) return false
    const activeFilters = rpt_filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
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

const rpt_reportPcbaToolbarOnlyRows = computed(() => {
  const rows = rpt_tableData.value.filter(row => row.isPCBA === true)
  return rpt_applyToolbarFilterConditions(rows)
})

const rpt_reportBomToolbarOnlyRows = computed(() =>
  rpt_applyToolbarFilterConditions(rpt_tableData.value.filter(row => row.isBOM === true))
)

const rpt_getOpticalHeaderFilterKeys = (prop) =>
  rpt_buildColumnFilterKeysFromRows(rpt_applyHeaderColumnFiltersSkip(rpt_reportOpticalToolbarOnlyRows.value, prop), prop)

const rpt_getPcbaHeaderFilterKeys = (prop) =>
  rpt_buildColumnFilterKeysFromRows(rpt_applyHeaderColumnFiltersSkip(rpt_reportPcbaToolbarOnlyRows.value, prop), prop)

const rpt_getBomReportHeaderFilterKeys = (prop) =>
  rpt_buildColumnFilterKeysFromRows(rpt_applyHeaderColumnFiltersSkip(rpt_reportBomToolbarOnlyRows.value, prop), prop)

const rpt_getLplanHeaderSortOrder = (prop) => {
  const r = rpt_sortRules.value[0]
  if (!r || r.column !== prop) return null
  return r.order === 'desc' ? 'desc' : 'asc'
}

const rpt_handleLplanHeaderSortClick = (prop) => {
  if (rpt_isLplanPeriodTableHeaderColumn(prop)) return
  const cur = rpt_sortRules.value[0]
  if (!cur || cur.column !== prop) {
    rpt_sortRules.value = [{ column: prop, order: 'asc' }]
  } else if (cur.order === 'asc') {
    rpt_sortRules.value = [{ column: prop, order: 'desc' }]
  } else {
    rpt_sortRules.value = []
  }
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
}

const rpt_commitLplanHeaderColumnFilter = ({ prop, values }) => {
  if (!prop || rpt_isLplanPeriodTableHeaderColumn(prop)) return
  const next = { ...rpt_headerFilterState.value }
  if (values == null || !Array.isArray(values) || values.length === 0) {
    delete next[prop]
  } else {
    next[prop] = values.map((v) =>
      v === rpt_LPLAN_HEADER_FILTER_EMPTY ? rpt_LPLAN_HEADER_FILTER_EMPTY : rpt_normalizeFilterValue(v)
    )
  }
  rpt_headerFilterState.value = next
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
}

const rpt_applyHeaderColumnFilters = (rows) => {
  const entries = Object.entries(rpt_headerFilterState.value || {})
    .filter(([, values]) => Array.isArray(values) && values.length > 0)
  if (!entries.length) return rows
  return (rows || []).filter((row) =>
    entries.every(([prop, values]) => {
      if (rpt_isLplanPeriodTableHeaderColumn(prop)) return true
      const rowNorm = rpt_normalizeFilterValue(row?.[prop])
      return values.some((v) => {
        if (v === rpt_LPLAN_HEADER_FILTER_EMPTY) return rowNorm === ''
        return rowNorm === rpt_normalizeFilterValue(v)
      })
    })
  )
}

const rpt_handleTableSortChange = ({ prop, order }) => {
  if (rpt_isLplanPeriodTableHeaderColumn(prop)) return
  if (!prop || !order) {
    rpt_sortRules.value = []
  } else {
    rpt_sortRules.value = [{ column: prop, order: order === 'descending' ? 'desc' : 'asc' }]
  }
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
}

const rpt_addSortRule = () => {
  rpt_sortRules.value = [...rpt_sortRules.value, { column: '', order: 'asc' }]
  rpt_paginatedDataCache.value = {}
}

const rpt_removeSortRule = (index) => {
  rpt_sortRules.value = rpt_sortRules.value.filter((_, i) => i !== index)
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
}

const rpt_setSortColumn = (index, column) => {
  rpt_sortRules.value = rpt_sortRules.value.map((r, i) =>
    i === index ? { ...r, column } : { ...r }
  )
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
}

const rpt_setSortOrder = (index, order) => {
  rpt_sortRules.value = rpt_sortRules.value.map((r, i) =>
    i === index ? { ...r, order } : { ...r }
  )
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
}

// 单列比较：返回 <0 / 0 / >0，考虑 order（desc 时取反）
function rpt_compareOneRule(a, b, rule) {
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
const rpt_applySortToArray = (arr, rules) => {
  if (!Array.isArray(rules) || rules.length === 0) return arr
  const copy = [...arr]
  copy.sort((a, b) => {
    for (const rule of rules) {
      const cmp = rpt_compareOneRule(a, b, rule)
      if (cmp !== 0) return cmp
    }
    return 0
  })
  return copy
}

// 表头定义
const rpt_allColumns = ref([])
const rpt_monthHeaders = ref([])
const rpt_weekHeaders = ref([])

function rpt_getEffectiveWeekHeaderKeys() {
  if (rpt_weekHeaders.value && rpt_weekHeaders.value.length) return rpt_weekHeaders.value
  return anchorKeysForYear(resolveLplanYear(rpt_queryYear.value))
}

// 两个tab的列定义
const rpt_partSummaryWeekColumns = ref([])   // 料号-汇总-周：BOM料号 + 总需求 + 周列（未过期在前、过期在末尾）
const rpt_weekColumnsInOrder = ref([])       // 周列按时间顺序（仅供变更数据弹窗用，不把过期放到后面）
const rpt_partSummaryMonthColumns = ref([])  // 料号-汇总-月：BOM料号 + 总需求 + 月份列 + Total
const rpt_basicDataColumns = ref([])         // 基础数据：归类项目 + 项目 + 项目号 + PM + MC + 工厂 + PIC

// PCBA投产计划-周 表头：PCBA基础列 + 48周（未过期在前、已过期置灰在末尾）
const rpt_pcbaPlanColumns = computed(() => {
  const weekCols = rpt_getEffectiveWeekHeaderKeys().map(header => ({
    prop: header,
    label: formatLplanWeekHeaderLabel(header),
    width: 100,
    align: 'center'
  }))
  const weekSorted = [
    ...weekCols.filter(col => !rpt_isColumnExpired(col.prop)),
    ...weekCols.filter(col => rpt_isColumnExpired(col.prop))
  ]
  return [
    ...rpt_importPCBAColumns,
    ...weekSorted,
    { prop: 'Total-25', label: 'Total-25', width: 100, align: 'center' },
    { prop: 'Total-26', label: 'Total-26', width: 100, align: 'center' }
  ]
})

// 前置两周周表中「未过期」的周列表头（用于累计差异 tab）
const rpt_pcbaActiveWeekHeaders = computed(() => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  if (!headers || !headers.length) return []
  return headers.filter(h => !rpt_isColumnExpired(h))
})

// PCBA投产计划-月 表头：PCBA基础列 + 12月（未过期在前、已过期置灰）+ 本月（置灰，已过期数量）+ Total-25/26
const rpt_pcbaPlanMonthColumns = computed(() => {
  const monthNames = ['1月', '2月', '3月', '4月', '5月', '6月', '7月', '8月', '9月', '10月', '11月', '12月']
  const monthCols = monthNames.map(month => ({
    prop: month,
    label: month,
    width: 110,
    align: 'center'
  }))
  const monthSorted = [
    ...monthCols.filter(col => !rpt_isMonthExpired(col.prop)),
    ...monthCols.filter(col => rpt_isMonthExpired(col.prop))
  ]
  // 本月：置灰列，表头为当前月份名（如 2月），含义为当月已过期的数量
  const currentMonthCol = {
    prop: '本月过期',
    label: rpt_getCurrentMonthLabel(),
    width: 110,
    align: 'center'
  }
  return [
    ...rpt_importPCBAColumns,
    ...monthSorted,
    currentMonthCol,
    { prop: 'Total-25', label: 'Total-25', width: 100, align: 'center' },
    { prop: 'Total-26', label: 'Total-26', width: 100, align: 'center' }
  ]
})

// PCBA 当前显示列（周 or 月，由 rpt_planViewType 决定）
const rpt_pcbaPlanDisplayColumns = computed(() => {
  return rpt_planViewType.value === 'week' ? rpt_pcbaPlanColumns.value : rpt_pcbaPlanMonthColumns.value
})

// PCBA 表头分组：前 9 列 | MFG(2 列) | RD(4 列) | 其余（周/月+Total）
const rpt_pcbaPlanFirstCols = computed(() => (rpt_pcbaPlanDisplayColumns.value || []).slice(0, 9))
const rpt_pcbaPlanMFGCols = computed(() => (rpt_pcbaPlanDisplayColumns.value || []).slice(9, 11))
const rpt_pcbaPlanRDCols = computed(() => (rpt_pcbaPlanDisplayColumns.value || []).slice(11, 15))
const rpt_pcbaPlanRestCols = computed(() => (rpt_pcbaPlanDisplayColumns.value || []).slice(15))
// PCBA投产计划-周/月（原味）显示列，表头与前置两周版一致
const rpt_pcbaPlanRawDisplayColumns = computed(() => {
  return rpt_planViewType.value === 'week' ? rpt_pcbaPlanColumns.value : rpt_pcbaPlanMonthColumns.value
})
const rpt_pcbaPlanRawFirstCols = computed(() => (rpt_pcbaPlanRawDisplayColumns.value || []).slice(0, 9))
const rpt_pcbaPlanRawMFGCols = computed(() => (rpt_pcbaPlanRawDisplayColumns.value || []).slice(9, 11))
const rpt_pcbaPlanRawRDCols = computed(() => (rpt_pcbaPlanRawDisplayColumns.value || []).slice(11, 15))
const rpt_pcbaPlanRawRestCols = computed(() => (rpt_pcbaPlanRawDisplayColumns.value || []).slice(15))

// 表格数据
const rpt_tableData = ref([])

// 基础数据tab相关
const rpt_selectedRows = ref([])  // 选中的行，用于删除
const rpt_yearDataMap = ref({})  // 按年份存储数据 {year: [data]}

// 记录上次查询时间，用于并发检测
const rpt_lastQueryTime = ref(null)  // 记录上次查询数据的时间

// 分页相关
const rpt_basicDataPageNum = ref(1)
const rpt_basicDataPageSize = ref(100)
const rpt_basicDataTotal = ref(0)

const rpt_partSummaryWeekPageNum = ref(1)
const rpt_partSummaryWeekPageSize = ref(100)
const rpt_partSummaryWeekTotal = ref(0)

const rpt_partSummaryMonthPageNum = ref(1)
const rpt_partSummaryMonthPageSize = ref(100)
const rpt_partSummaryMonthTotal = ref(0)

const rpt_pcbaDataPageNum = ref(1)
const rpt_pcbaDataPageSize = ref(100)
const rpt_pcbaDataTotal = ref(0)
// PCBA投产计划-周/月（原味）分页
const rpt_pcbaDataRawPageNum = ref(1)
const rpt_pcbaDataRawPageSize = ref(100)
const rpt_pcbaDataRawTotal = ref(0)

const rpt_bomDataPageNum = ref(1)
const rpt_bomDataPageSize = ref(100)
const rpt_bomDataTotal = ref(0)

// BOM报表：唯一主键列（与 base 上 BOM 清单一致，不含 MC，MC 单独放在总需求之后）
const rpt_bomReportColumns = [
  { prop: '项目清单名称', label: '项目清单名称', width: 150 },
  { prop: '项目代码', label: '项目代码', width: 120 },
  { prop: 'BOM料号', label: 'BOM料号', width: 150 }
]

// BOM报表：按照当前年份生成 12 个月的列（Jan-26, Feb-26, ...）
const rpt_monthShortNames = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
const rpt_bomReportMonthColumns = computed(() => {
  const yearStr = (rpt_queryYear.value || String(new Date().getFullYear())).toString()
  const yy = yearStr.slice(-2)
  return rpt_monthShortNames.map(name => {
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
const rpt_bomReportWeekColumns = computed(() => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  return headers.map(header => ({
    prop: header,
    label: formatLplanWeekHeaderLabel(header),
    width: 90,
    align: 'right',
    isWeek: true
  }))
})

// BOM报表：月份列显示为取整整数
const rpt_formatBomMonthValue = (val) => {
  if (val === null || val === undefined || val === '') return ''
  const num = Number(val)
  if (Number.isNaN(num)) return val
  const rounded = Math.round(num)
  if (rounded === 0) return ''
  return rounded
}

// BOM报表：前6个月总需求
const rpt_getBomSixMonthTotal = (row) => {
  if (!row) return ''
  let sum = 0
  if (rpt_planViewType.value === 'week') {
    // 周模式：前半年 = 前 24 个周周期
    const headers = rpt_getEffectiveWeekHeaderKeys()
    const limit = Math.min(24, headers.length)
    for (let i = 0; i < limit; i++) {
      const key = headers[i]
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    }
  } else {
    // 月模式：前 6 个月
    const yearStr = (rpt_queryYear.value || String(new Date().getFullYear())).toString()
    const yy = yearStr.slice(-2)
    for (let i = 0; i < 6; i++) {
      const key = `${rpt_monthShortNames[i]}-${yy}`
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    }
  }
  return sum
}

// BOM报表：12个月总需求
const rpt_getBomTwelveMonthTotal = (row) => {
  if (!row) return ''
  let sum = 0
  if (rpt_planViewType.value === 'week') {
    // 周模式：一整年 = 当前滚动窗口内的所有周
    const headers = rpt_getEffectiveWeekHeaderKeys()
    headers.forEach(key => {
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    })
  } else {
    // 月模式：12 个月
    const yearStr = (rpt_queryYear.value || String(new Date().getFullYear())).toString()
    const yy = yearStr.slice(-2)
    for (let i = 0; i < 12; i++) {
      const key = `${rpt_monthShortNames[i]}-${yy}`
      const val = Number(row[key] ?? 0)
      if (!Number.isNaN(val)) sum += val
    }
  }
  return sum
}

// BOM报表：总列 = 主键列 + 每月列 / 周列（随 [月/周] 按钮切换）
const rpt_bomReportAllColumns = computed(() => {
  return rpt_planViewType.value === 'week'
    ? [...rpt_bomReportColumns, ...(rpt_bomReportWeekColumns.value || [])]
    : [...rpt_bomReportColumns, ...rpt_bomReportMonthColumns.value]
})
const rpt_bomReportPageNum = ref(1)
const rpt_bomReportPageSize = ref(100)
const rpt_bomReportTotal = ref(0)

// 删除项目对话框相关
const rpt_deleteProjectDialogVisible = ref(false)
const rpt_deleteProjectSelectedRows = ref([])  // 删除项目弹窗中选中的行
const rpt_allProjectsData = computed(() => {
  // 获取所有已导入的项目（去重，按项目+项目号）
  const projectMap = new Map()
  rpt_tableData.value.forEach(row => {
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
const rpt_addDataDialogVisible = ref(false)
const rpt_isSubmitting = ref(false)
const rpt_editableTableData = ref([])
const rpt_editableColumns = ref([])
const rpt_editingCell = ref({ rowIndex: -1, colIndex: -1 })
const rpt_selectedCell = ref({ rowIndex: 0, colIndex: 0 })
const rpt_currentCell = ref('')
const rpt_cellInput = ref(null)
const rpt_excelTableWrapper = ref(null)

// 撤销/重做相关
const rpt_undoStack = ref([])  // 撤销栈
const rpt_redoStack = ref([])  // 重做栈
const rpt_maxHistorySize = 15  // 最大历史记录数

// 导入项目相关
const rpt_importTypeDialogVisible = ref(false)
const rpt_importProjectDialogVisible = ref(false)
const rpt_isImporting = ref(false)
const rpt_currentImportType = ref('')
const rpt_importTableData = ref([])
const rpt_importUndoStack = ref([])  // 导入光学项目撤销栈
const rpt_importRedoStack = ref([])  // 导入光学项目重做栈
const rpt_importColumns = [
  { prop: '归类项目', label: '归类项目', width: 150 },
  { prop: '项目', label: '项目', width: 150 },
  { prop: '项目号', label: '项目号', width: 150 },
  { prop: 'PM', label: 'PM', width: 120 },
  { prop: 'MC', label: 'MC', width: 120 },
  { prop: '工厂', label: '工厂', width: 120 },
  { prop: 'PIC', label: 'PIC', width: 120 }
]
const rpt_importEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const rpt_importSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const rpt_importCurrentCell = ref('')
const rpt_importCellInput = ref(null)
const rpt_importTableWrapper = ref(null)

// 导入PCBA项目相关
const rpt_importPCBADialogVisible = ref(false)
const rpt_isImportingPCBA = ref(false)
const rpt_importPCBATableData = ref([])
const rpt_importPCBAUndoStack = ref([])  // 导入PCBA项目撤销栈
const rpt_importPCBARedoStack = ref([])  // 导入PCBA项目重做栈
const rpt_importPCBAColumns = [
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
const rpt_cumulativeDiffColumns = [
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
const rpt_importPCBAEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const rpt_importPCBASelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const rpt_importPCBACurrentCell = ref('')
const rpt_importPCBACellInput = ref(null)
const rpt_importPCBATableWrapper = ref(null)

// 导入BOM清单相关
const rpt_importBOMDialogVisible = ref(false)
const rpt_isImportingBOM = ref(false)
const rpt_importBOMTableData = ref([])
const rpt_importBOMUndoStack = ref([])  // 导入BOM清单撤销栈
const rpt_importBOMRedoStack = ref([])  // 导入BOM清单重做栈
const rpt_importBOMColumns = [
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
const rpt_importBOMEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const rpt_importBOMSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
const rpt_importBOMCurrentCell = ref('')
const rpt_importBOMCellInput = ref(null)
const rpt_importBOMTableWrapper = ref(null)

const rpt_queryYear = ref('')
watch(() => activeReportTab.value, (tab) => {
  if (!tab) return
  if (rpt_activeTab.value !== tab) rpt_activeTab.value = tab
}, { immediate: true })

watch(() => mergedYear.value, (year) => {
  if (year == null || year === '') return
  const y = String(year)
  if (rpt_queryYear.value !== y) rpt_queryYear.value = y
}, { immediate: true })
const rpt_previousYear = ref('') // 保存上一次的年份值

const rpt_weekToMonthMap = computed(() => buildWeekToMonthMap(resolveLplanYear(rpt_queryYear.value)))

const rpt_firstAnchorWeekKey = computed(() => {
  const k = anchorKeysForYear(resolveLplanYear(rpt_queryYear.value))
  return k[0] || ''
})

// 根据当前日期，计算处于哪一个周周期（0~47），用于滚动一年的周窗口（按所选计划年的 48 个锚点）
const rpt_getCurrentWeekIndex = () => {
  try {
    const planY = resolveLplanYear(rpt_queryYear.value)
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
const rpt_getRollingWeekHeadersForOneYear = () => {
  const startIdx = rpt_getCurrentWeekIndex()
  const keys = anchorKeysForYear(resolveLplanYear(rpt_queryYear.value))
  const headers = []
  const total = keys.length
  for (let i = 0; i < total; i++) {
    headers.push(keys[(startIdx + i) % total])
  }
  return headers
}


// 获取当前tab可用的列（用于筛选选择器）
const rpt_availableColumns = computed(() => {
  let columns = []
  switch (rpt_activeTab.value) {
    case 'basicData':
      columns = rpt_partSummaryWeekColumns.value
      break
    case 'pcbaData':
      columns = rpt_importPCBAColumns
      break
    case 'bomData':
      columns = rpt_importBOMColumns
      break
    case 'opticalPlan':
      columns = rpt_planViewType.value === 'week' ? rpt_partSummaryWeekColumns.value : rpt_partSummaryMonthColumns.value
      break
    case 'pcbaPlan':
      columns = rpt_pcbaPlanDisplayColumns.value
      break
    case 'pcbaPlanRaw':
      columns = rpt_pcbaPlanRawDisplayColumns.value
      break
    case 'pcbaCumulativeDiff':
      columns = rpt_cumulativeDiffColumns
      break
    case 'bomReport':
      columns = rpt_bomReportColumns
      break
    default:
      columns = []
  }
  return columns.filter(col => col && col.prop)
})

// 基础数据表格列
const rpt_basicDataColumnsWithoutSort = computed(() => {
  if (!rpt_partSummaryWeekColumns.value || rpt_partSummaryWeekColumns.value.length === 0) {
    return []
  }
  return rpt_partSummaryWeekColumns.value
})

// 计算属性
const rpt_visibleColumns = computed(() => {
  switch (rpt_activeTab.value) {
    case 'opticalPlan':
      return rpt_planViewType.value === 'week' ? rpt_partSummaryWeekColumns.value : rpt_partSummaryMonthColumns.value
    case 'pcbaPlan':
      return rpt_pcbaPlanDisplayColumns.value
    case 'pcbaPlanRaw':
      return rpt_pcbaPlanRawDisplayColumns.value
    case 'pcbaCumulativeDiff':
      return rpt_cumulativeDiffColumns
    default:
      return rpt_partSummaryWeekColumns.value
  }
})

// 缓存过滤后的数据，避免重复计算
const rpt_filteredDataCache = ref(null)
const rpt_filteredDataCacheYear = ref(null)
// 缓存每个tab的分页数据
const rpt_paginatedDataCache = ref({})

// PCBA项目基础数据显示（前端分页，应用排序）- 提前定义，避免被 watch 等在使用前访问
const rpt_pcbaDataDisplay = computed(() => {
  // 过滤出isPCBA为true的数据
  let filtered = rpt_tableData.value.filter(row => row.isPCBA === true)
  
  // 应用筛选条件（多个条件是AND关系，所有条件都满足才显示）
  const activeFilters = rpt_filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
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
  const rules = rpt_activeSortRules.value
  filtered = rpt_applyHeaderColumnFilters(filtered)
  const sorted = rpt_applySortToArray(filtered, rules)
  
  // 更新总数
  rpt_pcbaDataTotal.value = sorted.length
  
  // 生成缓存key
  const cacheKey = `pcbaData-${rpt_pcbaDataPageNum.value}-${rpt_pcbaDataPageSize.value}-${sorted.length}`
  
  // 如果缓存存在且key匹配，直接返回缓存
  if (rpt_paginatedDataCache.value[cacheKey]) {
    return rpt_paginatedDataCache.value[cacheKey]
  }
  
  // 分页
  const start = (rpt_pcbaDataPageNum.value - 1) * rpt_pcbaDataPageSize.value
  const end = start + rpt_pcbaDataPageSize.value
  const paginated = sorted.slice(start, end)
  
  // 更新缓存
  const keys = Object.keys(rpt_paginatedDataCache.value)
  if (keys.length > 10) {
    delete rpt_paginatedDataCache.value[keys[0]]
  }
  rpt_paginatedDataCache.value[cacheKey] = paginated
  
  return paginated
})

// PCBA投产计划-周/月（原味）显示数据：同数据源、同筛选排序，独立分页，日期列用光学原味数据
const rpt_pcbaDataRawDisplay = computed(() => {
  let filtered = rpt_tableData.value.filter(row => row.isPCBA === true)
  const activeFilters = rpt_filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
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
  const rules = rpt_activeSortRules.value
  filtered = rpt_applyHeaderColumnFilters(filtered)
  const sorted = rpt_applySortToArray(filtered, rules)
  rpt_pcbaDataRawTotal.value = sorted.length
  const cacheKey = `pcbaDataRaw-${rpt_pcbaDataRawPageNum.value}-${rpt_pcbaDataRawPageSize.value}-${sorted.length}`
  if (rpt_paginatedDataCache.value[cacheKey]) return rpt_paginatedDataCache.value[cacheKey]
  const start = (rpt_pcbaDataRawPageNum.value - 1) * rpt_pcbaDataRawPageSize.value
  const end = start + rpt_pcbaDataRawPageSize.value
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(rpt_paginatedDataCache.value)
  if (keys.length > 10) delete rpt_paginatedDataCache.value[keys[0]]
  rpt_paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// 获取过滤后的数据（带缓存）
const rpt_getFilteredData = () => {
  const year = rpt_queryYear.value
  // 如果年份没变且缓存存在，直接返回缓存
  if (rpt_filteredDataCache.value && rpt_filteredDataCacheYear.value === year) {
    return rpt_filteredDataCache.value
  }
  
  // 重新过滤数据
  const filtered = rpt_tableData.value.filter(row => {
    if (row.isImported !== true) return false
    // 如果年份为空，显示所有数据；否则只显示匹配年份的数据
    if (!year) return true
    if ((row.year || '').toString() !== year.toString()) return false
    
    // 应用筛选条件（多个条件是AND关系，所有条件都满足才显示）
    const activeFilters = rpt_filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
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
  
  const headerFiltered = rpt_applyHeaderColumnFilters(filtered)

  // 更新缓存
  rpt_filteredDataCache.value = headerFiltered
  rpt_filteredDataCacheYear.value = year
  
  return headerFiltered
}

// 项目+项目号 统一成 key（trim、转字符串，保证光学与 PCBA 一致）
const rpt_projectKey = (row) => `${String(row['项目'] ?? '').trim()}_${String(row['项目号'] ?? '').trim()}`

// 光学投产计划按 项目+项目号 汇总的 48 周数据（按周索引 0~47 存数组，避免周列字符串不一致导致匹配失败）
const rpt_opticalWeekByProject = computed(() => {
  const filtered = rpt_getFilteredData()
  const map = new Map()
  // 与后端 convertToFrontendFormat 一致的 48 周锚点键顺序
  const headers = rpt_getEffectiveWeekHeaderKeys()
  filtered.forEach(row => {
    const key = rpt_projectKey(row)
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
const rpt_getFilteredDataForYear = (year) => {
  if (!year) return []
  return rpt_tableData.value.filter(row => {
    if (row.isImported !== true) return false
    if ((row.year || '').toString() !== String(year)) return false
    const activeFilters = rpt_filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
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
const rpt_opticalWeekByProjectNextYear = computed(() => {
  const nextYear = String(Number(rpt_queryYear.value) + 1)
  const filtered = rpt_getFilteredDataForYear(nextYear)
  const map = new Map()
  const headers = anchorKeysForYear(resolveLplanYear(rpt_queryYear.value) + 1)
  filtered.forEach(row => {
    const key = rpt_projectKey(row)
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
const rpt_getOpticalWeekValue = (row, weekProp) => {
  const key = rpt_projectKey(row)
  if (!key || key === '_') return ''
  const weekArr = rpt_opticalWeekByProject.value.get(key)
  if (!weekArr || weekProp == null) return ''
  const idx = rpt_getEffectiveWeekHeaderKeys().indexOf(weekProp)
  if (idx < 0 || idx >= 48) return ''
  const v = weekArr[idx]
  if (v === undefined || v === null) return ''
  return String(v).trim() === '' ? '' : v
}

// PCBA 前置两周：PCBA 的某周列显示光学投产计划「两周后」那周的数据；最后两列（46、47）用下一年第1、2周
const rpt_getOpticalWeekValuePre2Weeks = (row, weekProp) => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  const idx = headers.indexOf(weekProp)
  if (idx === -1) return ''
  if (idx + 2 < headers.length) {
    const opticalProp = headers[idx + 2]
    return rpt_getOpticalWeekValue(row, opticalProp)
  }
  // 第 46、47 列：用下一年第 1、2 周（周索引 0、1）
  const nextYearWeekIndex = idx + 2 - 48 // 0 或 1
  const key = rpt_projectKey(row)
  if (!key || key === '_') return ''
  const weekArr = rpt_opticalWeekByProjectNextYear.value.get(key)
  if (!weekArr || nextYearWeekIndex < 0 || nextYearWeekIndex > 1) return ''
  const v = weekArr[nextYearWeekIndex]
  if (v === undefined || v === null) return ''
  return String(v).trim() === '' ? '' : v
}

// PCBA 前置两周：Total-25 = 前半年（6/8`6/14 及之前）周数据 sum，不含已过期列
const rpt_getPcbaTotal25 = (row) => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 0; idx <= 21; idx++) {
    const weekProp = headers[idx]
    if (rpt_isColumnExpired(weekProp)) continue
    const v = rpt_getOpticalWeekValuePre2Weeks(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}

// PCBA 前置两周：Total-26 = 后半年（6/15`6/21 及之后）周数据 sum，不含已过期列
const rpt_getPcbaTotal26 = (row) => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 22; idx < headers.length; idx++) {
    const weekProp = headers[idx]
    if (rpt_isColumnExpired(weekProp)) continue
    const v = rpt_getOpticalWeekValuePre2Weeks(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}

// 光学投产计划按 项目+项目号 的 Total-26（48 周之和），供 PCBA 校验列用
const rpt_getOpticalTotal26ForPcbaRow = (row) => {
  const key = rpt_projectKey(row)
  if (!key || key === '_') return 0
  const weekArr = rpt_opticalWeekByProject.value.get(key)
  if (!weekArr || !Array.isArray(weekArr)) return 0
  let sum = 0
  weekArr.forEach(v => {
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  })
  return sum
}

// PCBA 前置两周周报表 - 校验-25：该表 Total-25 减去光学投产报表的 Total-26
const rpt_getPcbaVerify25 = (row) => {
  const pcba25 = Number(String(rpt_getPcbaTotal25(row) ?? '').replace(/,/g, '')) || 0
  const optical26 = rpt_getOpticalTotal26ForPcbaRow(row)
  const diff = pcba25 - optical26
  return diff === 0 ? '' : diff
}

// PCBA 前置两周周报表 - 校验-26：该表 Total-26 减去光学投产报表的 Total-26（光学无 Total-27，按同口径对比）
const rpt_getPcbaVerify26 = (row) => {
  const pcba26 = Number(String(rpt_getPcbaTotal26(row) ?? '').replace(/,/g, '')) || 0
  const optical26 = rpt_getOpticalTotal26ForPcbaRow(row)
  const diff = pcba26 - optical26
  return diff === 0 ? '' : diff
}

// PCBA 前置两周周报表 - 最后差异：校验-25 + 校验-26
const rpt_getPcbaVerifyTotal = (row) => {
  const v25 = rpt_getPcbaVerify25(row)
  const v26 = rpt_getPcbaVerify26(row)
  const n25 = Number(String(v25 ?? '').replace(/,/g, '')) || 0
  const n26 = Number(String(v26 ?? '').replace(/,/g, '')) || 0
  const sum = n25 + n26
  return sum === 0 ? '' : sum
}

// 累计差异 tab：某一周的累计差异 = 库存-调整后 − 从该周开始向后的前置两周周用量逐周扣减
// 实际实现为：库存-调整后 − 该周及之后所有「未过期周」的前置两周周用量前缀和
const rpt_getPcbaCumulativeDiff = (row, weekProp) => {
  const baseRaw = row['库存-调整后']
  if (baseRaw === null || baseRaw === undefined || baseRaw === '') return ''
  const base = parseFloat(String(baseRaw).replace(/[,，]/g, ''))
  if (isNaN(base)) return ''
  const headers = rpt_pcbaActiveWeekHeaders.value || []
  if (!headers.length) return ''
  const idx = headers.indexOf(weekProp)
  if (idx === -1) return ''
  let sum = 0
  for (let i = 0; i <= idx; i++) {
    const wp = headers[i]
    const v = rpt_getOpticalWeekValuePre2Weeks(row, wp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) sum += num
    }
  }
  const diff = base - sum
  if (!isFinite(diff) || diff === 0) return ''
  return diff
}

// PCBA 月表：根据 PCBA 投产计划的周数据汇总（与周表同源：rpt_getOpticalWeekValuePre2Weeks），每四周归属一月
const rpt_pcbaMonthToWeekProps = computed(() => buildWeekToMonthMap(resolveLplanYear(rpt_queryYear.value)))

// 未过期月份：只统计未过期周；已过期月份（置灰）：统计该月全部 4 周，显示有数据
const rpt_aggregatePcbaWeekToMonth = (row, monthProp) => {
  const weekProps = rpt_pcbaMonthToWeekProps.value[monthProp]
  if (!weekProps || weekProps.length === 0) return ''
  const monthIsExpired = rpt_isMonthExpired(monthProp)
  let total = 0
  weekProps.forEach(weekProp => {
    if (!monthIsExpired && rpt_isColumnExpired(weekProp)) return // 未过期月份：过期周不统计
    const v = rpt_getOpticalWeekValuePre2Weeks(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}

// 当前月份名（如 2月），用于「本月」列表头
const rpt_getCurrentMonthLabel = () => `${new Date().getMonth() + 1}月`

// 本月列：只统计当月已过期周的数量（置灰列）
const rpt_aggregatePcbaExpiredWeeksCurrentMonth = (row) => {
  const currentMonth = rpt_getCurrentMonthLabel()
  const weekProps = rpt_pcbaMonthToWeekProps.value[currentMonth]
  if (!weekProps || weekProps.length === 0) return ''
  let total = 0
  weekProps.forEach(weekProp => {
    if (!rpt_isColumnExpired(weekProp)) return // 只统计已过期的
    const v = rpt_getOpticalWeekValuePre2Weeks(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}

// PCBA投产计划-周/月（原味）：直接搬运光学数据，无前置两周
const rpt_getPcbaTotal25Raw = (row) => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 0; idx <= 21; idx++) {
    const weekProp = headers[idx]
    if (rpt_isColumnExpired(weekProp)) continue
    const v = rpt_getOpticalWeekValue(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}
const rpt_getPcbaTotal26Raw = (row) => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  let sum = 0
  for (let idx = 22; idx < headers.length; idx++) {
    const weekProp = headers[idx]
    if (rpt_isColumnExpired(weekProp)) continue
    const v = rpt_getOpticalWeekValue(row, weekProp)
    const num = Number(String(v ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  }
  return sum
}
const rpt_aggregatePcbaWeekToMonthRaw = (row, monthProp) => {
  const weekProps = rpt_pcbaMonthToWeekProps.value[monthProp]
  if (!weekProps || weekProps.length === 0) return ''
  const monthIsExpired = rpt_isMonthExpired(monthProp)
  let total = 0
  weekProps.forEach(weekProp => {
    if (!monthIsExpired && rpt_isColumnExpired(weekProp)) return
    const v = rpt_getOpticalWeekValue(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}
const rpt_aggregatePcbaExpiredWeeksCurrentMonthRaw = (row) => {
  const currentMonth = rpt_getCurrentMonthLabel()
  const weekProps = rpt_pcbaMonthToWeekProps.value[currentMonth]
  if (!weekProps || weekProps.length === 0) return ''
  let total = 0
  weekProps.forEach(weekProp => {
    if (!rpt_isColumnExpired(weekProp)) return
    const v = rpt_getOpticalWeekValue(row, weekProp)
    if (v !== null && v !== undefined && v !== '') {
      const num = parseFloat(String(v).replace(/[,，]/g, ''))
      if (!isNaN(num)) total += num
    }
  })
  return total === 0 ? '' : total
}

// 光学投产计划-周：独立数据源，不依赖 rpt_activeTab，切换 tab 时隐藏的周表不会因 displayData 变化而重渲染
const rpt_partSummaryWeekDisplayData = computed(() => {
  const filtered = rpt_getFilteredData()
  const rules = rpt_activeSortRules.value
  const sorted = rpt_applySortToArray(rpt_applyHeaderColumnFilters(filtered), rules)
  rpt_partSummaryWeekTotal.value = sorted.length
  const pageNum = rpt_partSummaryWeekPageNum.value
  const pageSize = rpt_partSummaryWeekPageSize.value
  const cacheKey = `partSummaryWeek-${pageNum}-${pageSize}-${sorted.length}`
  if (rpt_paginatedDataCache.value[cacheKey]) return rpt_paginatedDataCache.value[cacheKey]
  const start = (pageNum - 1) * pageSize
  const end = start + pageSize
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(rpt_paginatedDataCache.value)
  if (keys.length > 10) delete rpt_paginatedDataCache.value[keys[0]]
  rpt_paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// 光学投产计划-月：独立数据源，不依赖 rpt_activeTab，切换 tab 时隐藏的月表不会因 displayData 变化而重渲染
const rpt_partSummaryMonthDisplayData = computed(() => {
  const filtered = rpt_getFilteredData()
  const rules = rpt_activeSortRules.value
  const sorted = rpt_applySortToArray(rpt_applyHeaderColumnFilters(filtered), rules)
  rpt_partSummaryMonthTotal.value = sorted.length
  const pageNum = rpt_partSummaryMonthPageNum.value
  const pageSize = rpt_partSummaryMonthPageSize.value
  const cacheKey = `partSummaryMonth-${pageNum}-${pageSize}-${sorted.length}`
  if (rpt_paginatedDataCache.value[cacheKey]) return rpt_paginatedDataCache.value[cacheKey]
  const start = (pageNum - 1) * pageSize
  const end = start + pageSize
  const paginated = sorted.slice(start, end)
  const keys = Object.keys(rpt_paginatedDataCache.value)
  if (keys.length > 10) delete rpt_paginatedDataCache.value[keys[0]]
  rpt_paginatedDataCache.value[cacheKey] = paginated
  return paginated
})

// 基础数据tab显示数据（根据年份过滤，不置灰，显示所有填充的数据，前端分页，优化版，带缓存）
const rpt_basicDataDisplay = computed(() => {
  if (!rpt_queryYear.value) return []
  const year = rpt_queryYear.value.toString()
  // 使用缓存的数据，避免重复过滤
  const filtered = rpt_getFilteredData()
  // 更新总数
  rpt_basicDataTotal.value = filtered.length
  
  // 生成缓存key
  const cacheKey = `basicData-${rpt_basicDataPageNum.value}-${rpt_basicDataPageSize.value}-${filtered.length}`
  
  // 如果缓存存在且key匹配，直接返回缓存
  if (rpt_paginatedDataCache.value[cacheKey]) {
    return rpt_paginatedDataCache.value[cacheKey]
  }
  
  // 分页
  const start = (rpt_basicDataPageNum.value - 1) * rpt_basicDataPageSize.value
  const end = start + rpt_basicDataPageSize.value
  const paginated = filtered.slice(start, end)
  
  // 更新缓存
  const keys = Object.keys(rpt_paginatedDataCache.value)
  if (keys.length > 10) {
    delete rpt_paginatedDataCache.value[keys[0]]
  }
  rpt_paginatedDataCache.value[cacheKey] = paginated
  
  return paginated
})

// 所有 BOM 行（只在 rpt_tableData 变化时重新计算，供多个 BOM 相关视图复用，避免重复 filter）
const rpt_bomAllData = computed(() => {
  return rpt_tableData.value.filter(row => row.isBOM === true)
})

// BOM报表显示（与 base 上 BOM 清单同数据源，后端分页，只对当前页做前端筛选）
const rpt_bomReportDisplay = computed(() => {
  let filtered = rpt_applyToolbarFilterConditions(rpt_bomAllData.value.slice())
  filtered = rpt_applyHeaderColumnFilters(filtered)
  // 不再在这里前端分页，直接返回当前页数据（后端已按 rpt_bomReportPageNum / rpt_bomReportPageSize 分页）
  return filtered
})

// BOM清单基础数据显示（前端分页）
const rpt_bomDataDisplay = computed(() => {
  // 过滤出isBOM为true的数据（使用共享的 rpt_bomAllData，避免重复对 rpt_tableData 做全量 filter）
  let filtered = rpt_bomAllData.value.slice()
  
  // 应用筛选条件（多个条件是AND关系，所有条件都满足才显示）
  const activeFilters = rpt_filterConditions.value.filter(f => f.column && f.keyword && f.keyword.trim())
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
  rpt_bomDataTotal.value = filtered.length
  
  // 生成缓存key
  const cacheKey = `bomData-${rpt_bomDataPageNum.value}-${rpt_bomDataPageSize.value}-${filtered.length}`
  
  // 如果缓存存在且key匹配，直接返回缓存
  if (rpt_paginatedDataCache.value[cacheKey]) {
    return rpt_paginatedDataCache.value[cacheKey]
  }
  
  // 分页
  const start = (rpt_bomDataPageNum.value - 1) * rpt_bomDataPageSize.value
  const end = start + rpt_bomDataPageSize.value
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
        row['需求用量'] = rpt_formatTwoDecimals(num)
        return
      }
    }
    row['需求用量'] = result || ''
  })
  
  // 更新缓存
  const keys = Object.keys(rpt_paginatedDataCache.value)
  if (keys.length > 10) {
    delete rpt_paginatedDataCache.value[keys[0]]
  }
  rpt_paginatedDataCache.value[cacheKey] = paginated
  
  return paginated
})

// 处理基础数据tab的选择变化
const rpt_handleBasicDataSelectionChange = (selection) => {
  rpt_selectedRows.value = selection
}

// 编辑基础数据

// 分页处理函数
// 基础数据分页处理
const rpt_handleBasicDataPageChange = (page) => {
  rpt_basicDataPageNum.value = page
}

const rpt_handleBasicDataPageSizeChange = (size) => {
  rpt_basicDataPageSize.value = size
  rpt_basicDataPageNum.value = 1
}

// 料号-汇总-周分页处理
const rpt_handlePartSummaryWeekPageChange = (page) => {
  rpt_partSummaryWeekPageNum.value = page
}

const rpt_handlePartSummaryWeekPageSizeChange = (size) => {
  rpt_partSummaryWeekPageSize.value = size
  rpt_partSummaryWeekPageNum.value = 1
}

// 料号-汇总-月分页处理
const rpt_handlePartSummaryMonthPageChange = (page) => {
  rpt_partSummaryMonthPageNum.value = page
}

const rpt_handlePartSummaryMonthPageSizeChange = (size) => {
  rpt_partSummaryMonthPageSize.value = size
  rpt_partSummaryMonthPageNum.value = 1
}

// PCBA项目基础数据分页处理
const rpt_handlePcbaDataPageChange = (page) => {
  rpt_pcbaDataPageNum.value = page
}

const rpt_handlePcbaDataPageSizeChange = (size) => {
  rpt_pcbaDataPageSize.value = size
  rpt_pcbaDataPageNum.value = 1
}

// PCBA投产计划-周/月（原味）分页
const rpt_handlePcbaDataRawPageChange = (page) => {
  rpt_pcbaDataRawPageNum.value = page
}
const rpt_handlePcbaDataRawPageSizeChange = (size) => {
  rpt_pcbaDataRawPageSize.value = size
  rpt_pcbaDataRawPageNum.value = 1
}

// BOM清单基础数据分页处理
const rpt_handleBomDataPageChange = (page) => {
  rpt_bomDataPageNum.value = page
}

const rpt_handleBomDataPageSizeChange = (size) => {
  rpt_bomDataPageSize.value = size
  rpt_bomDataPageNum.value = 1
}

// BOM报表分页（后端分页：页码或每页条数变化时重新拉取数据）
const rpt_handleBomReportPageChange = async (page) => {
  rpt_bomReportPageNum.value = page
  await rpt_loadBOMData()
}
const rpt_handleBomReportPageSizeChange = async (size) => {
  rpt_bomReportPageSize.value = size
  rpt_bomReportPageNum.value = 1
  await rpt_loadBOMData()
}

// 简化样式
// 动态表头样式函数
const rpt_getHeaderCellStyle = ({ column, columnIndex }) => {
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
  let expired = rpt_isColumnExpired(column.property)
  if (rpt_activeTab.value === 'bomReport' && rpt_planViewType.value === 'week' && column.property &&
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
const rpt_getCellStyle = ({ column, rowIndex, columnIndex }) => {
  // 如果是过期列，使用灰色背景
  let expired = column && rpt_isColumnExpired(column.property)
  // BOM报表-周：周期列不置灰
  if (column && rpt_activeTab.value === 'bomReport' && rpt_planViewType.value === 'week' && column.property &&
      (column.property.includes('`') || isLplanAnchorWeekKey(column.property))) {
    expired = false
  }
  if (expired) {
    const base = {
  fontSize: '13px',
  padding: '6px 16px',
      background: '#e8e8e8',
      backgroundColor: '#e8e8e8',
      color: '#888888'
    }
    const tableKey = rpt_activeTab.value === 'opticalPlan'
      ? (rpt_planViewType.value === 'week' ? 'rpt_opticalPlan_week' : 'rpt_opticalPlan_month')
      : (rpt_activeTab.value === 'bomReport' ? 'rpt_bomReport' : rpt_activeTab.value)
    return applySelectionCellStyle(tableKey, rowIndex, columnIndex, base)
}

  // 默认样式
  const base = {
    fontSize: '13px',
    padding: '6px 16px',
    color: '#475569'
  }
  const tableKey = rpt_activeTab.value === 'opticalPlan'
    ? (rpt_planViewType.value === 'week' ? 'rpt_opticalPlan_week' : 'rpt_opticalPlan_month')
    : (rpt_activeTab.value === 'bomReport' ? 'rpt_bomReport' : rpt_activeTab.value)
  return applySelectionCellStyle(tableKey, rowIndex, columnIndex, base)
}

// PCBA 表专用：表头/单元格样式，对「本月过期」列和已过期月份列直接返回置灰样式（不依赖 class）
const rpt_PCBA_EXPIRED_HEADER_STYLE = {
  background: '#d3d3d3',
  backgroundColor: '#d3d3d3',
  color: '#888888',
  textAlign: 'center',
  fontSize: '12px',
  padding: '4px 10px',
  fontWeight: '600'
}
const rpt_PCBA_EXPIRED_CELL_STYLE = {
  fontSize: '13px',
  padding: '6px 16px',
  background: '#e8e8e8',
  backgroundColor: '#e8e8e8',
  color: '#888888'
}
const rpt_isPcbaColumnExpired = (property) => {
  if (!property) return false
  if (property === '本月过期') return true
  if (property.endsWith('月') && rpt_isMonthExpired(property)) return true
  if ((property.includes('`') || isLplanAnchorWeekKey(property)) && rpt_isColumnExpired(property)) return true
  return false
}
const rpt_getPcbaHeaderCellStyle = (params) => {
  const prop = params?.column?.property ?? params?.column?.prop
  if (rpt_isPcbaColumnExpired(prop)) return rpt_PCBA_EXPIRED_HEADER_STYLE
  return rpt_getHeaderCellStyle(params)
}
const rpt_getPcbaCellStyle = (params) => {
  const prop = params?.column?.property ?? params?.column?.prop
  const tableKey = rpt_activeTab.value === 'pcbaPlanRaw'
    ? 'rpt_pcbaPlanRaw'
    : (rpt_activeTab.value === 'pcbaCumulativeDiff' ? 'rpt_pcbaCumulativeDiff' : 'rpt_pcbaPlan')
  if (rpt_isPcbaColumnExpired(prop)) return applySelectionCellStyle(tableKey, params?.rowIndex, params?.columnIndex, rpt_PCBA_EXPIRED_CELL_STYLE)
  return applySelectionCellStyle(tableKey, params?.rowIndex, params?.columnIndex, rpt_getCellStyle(params))
}

// 根据表头文字长度自动计算列宽（只看表头，不看数据内容）
const rpt_getHeaderAutoWidth = (label) => {
  const text = String(label || '')
  const base = 30
  const perChar = 10
  return Math.max(72, base + text.length * perChar)
}

// 是否为日期相关列（周列、月列、本月/当月过期、Total-25/26），这类列沿用之前固定宽度格式
const rpt_isDateRelatedColumn = (prop) => rpt_isLplanPeriodTableHeaderColumn(prop)

const rpt_headerCellStyle = {
  background: '#f5f7fa',
  color: '#1e293b',
  textAlign: 'center',
  fontSize: '12px',
  padding: '8px 12px',
  fontWeight: '600'
}

const rpt_cellStyle = {
  fontSize: '13px',
  padding: '6px 16px',
  color: '#475569'
}

// 计算总需求：该年 48 个周期列的值之和（使用与后端 convertToFrontendFormat 一致的字段名）
const rpt_calculateTotal = (row) => {
  let total = 0
  anchorKeysForYear(resolveLplanYear(rpt_queryYear.value)).forEach(periodKey => {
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
const rpt_getOpticalTotal26 = (row) => {
  const headers = rpt_getEffectiveWeekHeaderKeys()
  let sum = 0
  headers.forEach(header => {
    const raw = row[header]
    const num = Number(String(raw ?? '').replace(/,/g, ''))
    if (!isNaN(num)) sum += num
  })
  return sum
}

// 保留两位小数（四舍五入）
const rpt_formatTwoDecimals = (num) => {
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

const rpt_formatValue = (prop, value) => {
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
    return rpt_formatTwoDecimals(value)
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
const rpt_aggregateWeekToMonth = (row, monthProp) => {
  const rpt_weekHeaders = rpt_weekToMonthMap.value[monthProp]
  if (!rpt_weekHeaders || rpt_weekHeaders.length === 0) {
    return ''
  }
  const monthIsExpired = rpt_isMonthExpired(monthProp)
  let total = 0
  rpt_weekHeaders.forEach(weekHeader => {
    if (!monthIsExpired && rpt_isColumnExpired(weekHeader)) return // 未过期月份：过期周不参与累加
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
const rpt_aggregateOpticalExpiredWeeksCurrentMonth = (row) => {
  const currentMonth = rpt_getCurrentMonthLabel()
  const rpt_weekHeaders = rpt_weekToMonthMap.value[currentMonth]
  if (!rpt_weekHeaders || rpt_weekHeaders.length === 0) return ''
  let total = 0
  rpt_weekHeaders.forEach(weekHeader => {
    if (!rpt_isColumnExpired(weekHeader)) return // 只统计已过期的周
    const value = row[weekHeader]
    if (value !== null && value !== undefined && value !== '') {
      const numValue = parseFloat(String(value).replace(/[,，]/g, ''))
      if (!isNaN(numValue)) total += numValue
    }
  })
  return total === 0 ? '' : total
}

// 判断周期是否已过期（yyyy/M/d 锚点周槽 或 旧 M/d`M/d）
const rpt_isWeekExpired = (weekProp) => {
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
const rpt_isMonthExpired = (monthProp) => {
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
const rpt_isColumnExpired = (colProp) => {
  if (!colProp || typeof colProp !== 'string') return false
  if (colProp === '当月过期') return true // 当月过期列始终置灰
  if (isLplanAnchorWeekKey(colProp) || colProp.includes('`')) {
    return rpt_isWeekExpired(colProp)
  }
  // 如果是月份列
  if (colProp.endsWith('月')) {
    return rpt_isMonthExpired(colProp)
  }
  return false
}

// 获取列的宽度（过期列宽度为原来的1/3）
const rpt_getColumnWidth = (col) => {
  // 优先使用width，如果没有则使用minWidth，最后默认100
  const originalWidth = col.width || col.minWidth || 100
  if (rpt_isColumnExpired(col.prop)) {
    return Math.max(30, Math.floor(originalWidth / 3)) // 置灰列宽度为正常列的1/3，最小宽度30px
  }
  return originalWidth
}

// 变更数据相关方法
const rpt_openAddDataDialog = async () => {
  // 只显示项目和项目号，以及周期列；周列按时间顺序（不把过期列放到后面）
  const projectCol = { prop: '项目', label: '项目', width: 150, align: 'center' }
  const projectNoCol = { prop: '项目号', label: '项目号', width: 100, align: 'center' }
  rpt_editableColumns.value = [projectCol, projectNoCol, ...(rpt_weekColumnsInOrder.value || [])]
  
  // 如果是从基础数据tab选中数据带入
  if (rpt_activeTab.value === 'basicData' && rpt_selectedRows.value && rpt_selectedRows.value.length > 0) {
    rpt_editableTableData.value = rpt_selectedRows.value.map(row => {
      const newRow = {}
      rpt_editableColumns.value.forEach(col => {
        newRow[col.prop] = row[col.prop] || ''
      })
      return newRow
    })
    // 如果选中的数据少于10行，补充空行到10行
    while (rpt_editableTableData.value.length < 10) {
      const newRow = {}
      rpt_editableColumns.value.forEach(col => {
        newRow[col.prop] = ''
      })
      rpt_editableTableData.value.push(newRow)
    }
  } else {
    // 没有勾选数据时，初始化10行空数据
  rpt_editableTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    rpt_editableColumns.value.forEach(col => {
      newRow[col.prop] = ''
    })
    rpt_editableTableData.value.push(newRow)
    }
  }
  
  // 清空历史记录
  rpt_undoStack.value = []
  rpt_redoStack.value = []
  
  rpt_editingCell.value = { rowIndex: -1, colIndex: -1 }
  rpt_selectedCell.value = { rowIndex: 0, colIndex: 0 }
  rpt_currentCell.value = ''
  rpt_addDataDialogVisible.value = true
  
  await nextTick()
  // 聚焦到第一个单元格
  if (rpt_excelTableWrapper.value) {
    rpt_excelTableWrapper.value.focus()
  }
}

const rpt_closeAddDataDialog = () => {
  rpt_addDataDialogVisible.value = false
  rpt_editableTableData.value = []
  rpt_editableColumns.value = []
  rpt_editingCell.value = { rowIndex: -1, colIndex: -1 }
  rpt_selectedCell.value = { rowIndex: 0, colIndex: 0 }
  rpt_currentCell.value = ''
}

const rpt_addNewRow = () => {
  const newRow = {}
  rpt_editableColumns.value.forEach(col => {
    newRow[col.prop] = ''
  })
  rpt_editableTableData.value.push(newRow)
}

// 删除指定行
const rpt_deleteRow = (rowIndex) => {
  if (rpt_editableTableData.value.length <= 1) {
    ElMessage.warning('至少需要保留一行数据')
    return
  }
  
  // 保存历史记录
  rpt_saveHistory()
  
  rpt_editableTableData.value.splice(rowIndex, 1)
  
  // 调整选中单元格
  if (rpt_selectedCell.value.rowIndex >= rpt_editableTableData.value.length) {
    rpt_selectedCell.value.rowIndex = Math.max(0, rpt_editableTableData.value.length - 1)
  }
  if (rpt_editingCell.value.rowIndex >= rpt_editableTableData.value.length) {
    rpt_editingCell.value = { rowIndex: -1, colIndex: -1 }
  }
  rpt_updateCurrentCell(rpt_selectedCell.value.rowIndex, rpt_selectedCell.value.colIndex)
  ElMessage.success('已删除该行')
}

// 在指定行上方插入一行
const rpt_insertRowAbove = (rowIndex) => {
  // 保存历史记录
  rpt_saveHistory()
  
  const newRow = {}
  rpt_editableColumns.value.forEach(col => {
    newRow[col.prop] = ''
  })
  rpt_editableTableData.value.splice(rowIndex, 0, newRow)
  
  // 调整选中单元格到新插入的行
  rpt_selectedCell.value = { rowIndex, colIndex: 0 }
  rpt_updateCurrentCell(rowIndex, 0)
  ElMessage.success('已在上方插入一行')
}

// 填充默认数据（从后台查询对应的项目和项目号的数据，填充所有匹配的行）
const rpt_fillDefaultData = async () => {
  if (rpt_editableTableData.value.length === 0) {
    ElMessage.warning('没有可填充的数据')
    return
  }
  
  const currentYear = rpt_queryYear.value || String(new Date().getFullYear())
  const year = parseInt(currentYear)
  
  if (!year) {
    ElMessage.error('请先选择年份')
    return
  }
  
  // 收集所有需要查询的项目和项目号
  const projectsToQuery = []
  rpt_editableTableData.value.forEach((row, rowIndex) => {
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
    rpt_editableTableData.value.forEach((row, rowIndex) => {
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
        rpt_editableColumns.value.forEach(col => {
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

const rpt_addMultipleRows = () => {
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
        rpt_editableColumns.value.forEach(col => {
          newRow[col.prop] = ''
        })
        rpt_editableTableData.value.push(newRow)
      }
      ElMessage.success(`成功添加 ${count} 行`)
    } else {
      ElMessage.warning('行数必须在1-1000之间')
    }
  }).catch(() => {})
}

const rpt_clearAllData = () => {
  ElMessageBox.confirm('确定要清空所有数据吗？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(() => {
    rpt_editableTableData.value = []
    ElMessage.success('已清空所有数据')
  }).catch(() => {})
}


// Excel式编辑功能
const rpt_startEdit = (rowIndex, colIndex, prop) => {
  rpt_editingCell.value = { rowIndex, colIndex }
  rpt_selectedCell.value = { rowIndex, colIndex }
  rpt_updateCurrentCell(rowIndex, colIndex)
  
  nextTick(() => {
    if (rpt_cellInput.value && Array.isArray(rpt_cellInput.value)) {
      const input = rpt_cellInput.value.find(el => el)
      if (input) {
        input.focus()
        input.select()
      }
    } else if (rpt_cellInput.value) {
      rpt_cellInput.value.focus()
      rpt_cellInput.value.select()
    }
  })
}

// 保存当前状态到历史记录
const rpt_saveHistory = () => {
  // 深拷贝当前数据
  const snapshot = JSON.parse(JSON.stringify(rpt_editableTableData.value))
  rpt_undoStack.value.push(snapshot)
  
  // 限制历史记录数量
  if (rpt_undoStack.value.length > rpt_maxHistorySize) {
    rpt_undoStack.value.shift()
  }
  
  // 执行新操作时，清空重做栈
  rpt_redoStack.value = []
}

// 撤销操作
const rpt_undo = () => {
  if (rpt_undoStack.value.length === 0) {
    return
  }
  
  // 将当前状态保存到重做栈
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_editableTableData.value))
  rpt_redoStack.value.push(currentSnapshot)
  
  // 恢复上一个状态
  const previousSnapshot = rpt_undoStack.value.pop()
  rpt_editableTableData.value = JSON.parse(JSON.stringify(previousSnapshot))
}

// 重做操作
const rpt_redo = () => {
  if (rpt_redoStack.value.length === 0) {
    return
  }
  
  // 将当前状态保存到撤销栈
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_editableTableData.value))
  rpt_undoStack.value.push(currentSnapshot)
  
  // 恢复下一个状态
  const nextSnapshot = rpt_redoStack.value.pop()
  rpt_editableTableData.value = JSON.parse(JSON.stringify(nextSnapshot))
}

const rpt_stopEdit = () => {
  rpt_editingCell.value = { rowIndex: -1, colIndex: -1 }
}

// 处理单元格失焦，保存历史记录
const rpt_handleCellBlur = () => {
  rpt_stopEdit()
  // 延迟保存历史记录，避免频繁保存
  setTimeout(() => {
    rpt_saveHistory()
  }, 100)
}

const rpt_selectCell = (rowIndex, colIndex) => {
  rpt_selectedCell.value = { rowIndex, colIndex }
  rpt_updateCurrentCell(rowIndex, colIndex)
  rpt_stopEdit()
}

const rpt_updateCurrentCell = (rowIndex, colIndex) => {
  if (rowIndex >= 0 && colIndex >= 0 && rpt_editableColumns.value[colIndex]) {
    const col = rpt_editableColumns.value[colIndex]
    rpt_currentCell.value = `${String.fromCharCode(65 + colIndex)}${rowIndex + 1}`
  } else {
    rpt_currentCell.value = ''
  }
}

const rpt_moveToCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= rpt_editableTableData.value.length) {
    // 自动添加新行
    rpt_addNewRow()
  }
  if (colIndex >= rpt_editableColumns.value.length) {
    colIndex = rpt_editableColumns.value.length - 1
  }
  
  rpt_stopEdit()
  rpt_selectCell(rowIndex, colIndex)
  
  // 延迟一下再开始编辑，让用户看到选中效果
  setTimeout(() => {
    if (rpt_editableColumns.value[colIndex]) {
      rpt_startEdit(rowIndex, colIndex, rpt_editableColumns.value[colIndex].prop)
    }
  }, 50)
}

const rpt_moveToNextCell = (rowIndex, colIndex, isEnter) => {
  rpt_stopEdit()
  if (isEnter) {
    // Enter键向下移动
    rpt_moveToCell(rowIndex + 1, colIndex)
  } else {
    // Tab键向右移动
    rpt_moveToCell(rowIndex, colIndex + 1)
  }
}

const rpt_handleCellKeyDown = (event, rowIndex, colIndex) => {
  // 处理方向键导航
  if (event.key === 'ArrowUp' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToCell(rowIndex - 1, colIndex)
  } else if (event.key === 'ArrowDown' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToCell(rowIndex + 1, colIndex)
  } else if (event.key === 'ArrowLeft' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToCell(rowIndex, colIndex - 1)
  } else if (event.key === 'ArrowRight' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToCell(rowIndex, colIndex + 1)
  } else if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToNextCell(rowIndex, colIndex, true)
  } else if (event.key === 'Tab') {
    event.preventDefault()
    rpt_moveToNextCell(rowIndex, colIndex, false)
  } else if (event.key === 'F2' || (event.key.length === 1 && !event.ctrlKey && !event.metaKey)) {
    // F2或直接输入字符开始编辑
    if (rpt_editingCell.value.rowIndex !== rowIndex || rpt_editingCell.value.colIndex !== colIndex) {
      rpt_startEdit(rowIndex, colIndex, rpt_editableColumns.value[colIndex].prop)
      if (event.key.length === 1) {
        // 如果是字符，替换当前值
        nextTick(() => {
          if (rpt_editableTableData.value[rowIndex] && rpt_editableColumns.value[colIndex]) {
            rpt_editableTableData.value[rowIndex][rpt_editableColumns.value[colIndex].prop] = event.key
          }
        })
      }
    }
  }
}

// 处理粘贴功能
const rpt_handlePaste = async (event) => {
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
  
  const startRow = rpt_selectedCell.value.rowIndex
  const startCol = rpt_selectedCell.value.colIndex
  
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
  rpt_saveHistory()
  
  // 确保有足够的行，如果不够则自动添加
  while (rpt_editableTableData.value.length < requiredRows) {
    rpt_addNewRow()
  }
  
  // 粘贴数据
  lines.forEach((line, lineIndex) => {
    const cells = line.split('\t')
      const rowIndex = startRow + lineIndex
    
    // 确保行索引有效
    if (rowIndex >= 0 && rowIndex < rpt_editableTableData.value.length) {
      cells.forEach((cell, cellIndex) => {
      const colIndex = startCol + cellIndex
      
        // 确保列索引有效
        if (colIndex >= 0 && colIndex < rpt_editableColumns.value.length) {
        rpt_editableTableData.value[rowIndex][rpt_editableColumns.value[colIndex].prop] = cell.trim()
      }
    })
    }
  })
  
  // 计算实际粘贴的非空行数（用于提示）
  const nonEmptyLines = lines.filter(line => line.trim() !== '').length
  
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行 × ${maxCols} 列数据`)
}

// 处理键盘快捷键
const rpt_handleKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    rpt_undo()
    return
  }
  
  // Ctrl+Y 或 Ctrl+Shift+Z 重做
  if ((event.ctrlKey || event.metaKey) && (event.key === 'y' || (event.key === 'z' && event.shiftKey))) {
    event.preventDefault()
    rpt_redo()
    return
  }
  
  // Ctrl+C 复制
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = rpt_editableTableData.value[rpt_selectedCell.value.rowIndex]
    if (row && rpt_editableColumns.value[rpt_selectedCell.value.colIndex]) {
      const prop = rpt_editableColumns.value[rpt_selectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  // Delete键清空选中单元格
  if (event.key === 'Delete' && rpt_selectedCell.value.rowIndex >= 0) {
    const row = rpt_editableTableData.value[rpt_selectedCell.value.rowIndex]
    if (row && rpt_editableColumns.value[rpt_selectedCell.value.colIndex]) {
      const prop = rpt_editableColumns.value[rpt_selectedCell.value.colIndex].prop
      const oldValue = row[prop]
      row[prop] = ''
      // 保存历史记录
      rpt_saveHistory()
    }
  }
}

const rpt_confirmAddData = async () => {
  if (rpt_editableTableData.value.length === 0) {
    ElMessage.warning('请至少添加一行数据')
    return
  }
  
  rpt_isSubmitting.value = true
  
  try {
    // 只提取当前显示的列的数据，确保数据格式正确
    const submitData = rpt_editableTableData.value.map(row => {
      const cleanRow = {}
      rpt_editableColumns.value.forEach(col => {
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
    rpt_isSubmitting.value = false
    return
}

    // 验证：检查每一行的项目和项目号是否在已导入的项目中存在
    const importedProjects = rpt_tableData.value.filter(row => row.isImported === true)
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
      rpt_isSubmitting.value = false
    return
  }
  
    // 获取当前年份
    const currentYear = rpt_queryYear.value || String(new Date().getFullYear())
  
    // 构建完整的数据（包含基础信息和周期数据）
    const fullDataToSave = validData.map(newRow => {
      const project = (newRow['项目'] || '').trim()
      const projectNo = (newRow['项目号'] || '').trim()
  
      // 查找对应的已导入项目，获取完整的基础信息
      const existingRow = rpt_tableData.value.find(row => {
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
      const response = await saveLPlanBasicData(fullDataToSave, currentYear, rpt_lastQueryTime.value)
      
      // 检查响应是否包含错误（响应拦截器已经处理，但这里再检查一次确保）
      if (response && response.code && response.code !== 200 && response.code !== 0) {
        // 后端返回了错误
        const errorMessage = response.message || response.msg || '保存失败'
        ElMessage.error('保存数据失败: ' + errorMessage)
        return // 保存失败时不关闭弹窗
      }
      
      // 清除缓存，强制重新计算
      rpt_filteredDataCache.value = null
      rpt_filteredDataCacheYear.value = null
      rpt_paginatedDataCache.value = {}
      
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
        await rpt_loadYearData(currentYear)
        await rpt_refreshBOMIfActive()
        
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
    
    rpt_closeAddDataDialog()
  } catch (error) {
    ElMessage.error('提交失败: ' + (error.message || '未知错误'))
  } finally {
    rpt_isSubmitting.value = false
  }
}


// 处理年份变化
const rpt_handleYearChange = async () => {
  // 表头是固定的，不需要更新
  const currentYear = rpt_queryYear.value
  if (currentYear && currentYear !== rpt_previousYear.value) {
    // 重置所有分页到第一页
    rpt_basicDataPageNum.value = 1
    rpt_partSummaryWeekPageNum.value = 1
    rpt_partSummaryMonthPageNum.value = 1
    // 加载新年份的数据
    await rpt_loadYearData(currentYear)
    // 加载下一年数据（供 PCBA 投产计划最后两列用）
    await rpt_loadYearData(String(Number(currentYear) + 1))
    rpt_previousYear.value = currentYear
    await rpt_refreshBOMIfActive()
  }
}

// 生成表头（使用固定48周期，但根据当前日期滚动，取“当前周开始的一年内周”）
const rpt_generateColumns = async () => {
  try {
    // 使用按“当前日期之后最近一年的周”滚动后的 48 个周期
    rpt_weekHeaders.value = rpt_getRollingWeekHeadersForOneYear()
      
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
    const weekColumns = rpt_weekHeaders.value.map(header => ({
          prop: header,
          label: formatLplanWeekHeaderLabel(header),
      width: 100,  // 固定宽度
          align: 'center'
    }))
    // 变更数据弹窗用：周列按时间顺序，不把过期列挪到后面
    rpt_weekColumnsInOrder.value = [...weekColumns]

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
      ...weekColumns.filter(col => !rpt_isColumnExpired(col.prop)),
      ...weekColumns.filter(col => rpt_isColumnExpired(col.prop))
    ]
    const monthColumnsSorted = [
      ...monthColumns.filter(col => !rpt_isColumnExpired(col.prop)),
      ...monthColumns.filter(col => rpt_isColumnExpired(col.prop))
    ]
    // 当月过期：置灰列，表头为当前月份名（如 2月），含义为当月已过期周的数量，与 PCBA 本月过期一致
    const currentMonthExpiredCol = {
      prop: '当月过期',
      label: rpt_getCurrentMonthLabel(),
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
    rpt_partSummaryWeekColumns.value = weekCols      // 料号-汇总-周：使用周列
    rpt_partSummaryMonthColumns.value = monthCols     // 料号-汇总-月：使用月份列
    
    // 使用 requestAnimationFrame 确保DOM更新在下一帧执行，减少卡顿
    await new Promise(resolve => requestAnimationFrame(resolve))
    
    // 保持allColumns（使用料号+机种-月的完整列）
    rpt_allColumns.value = [...monthCols]
    
    // 更新monthHeaders用于其他用途
    rpt_monthHeaders.value = monthNames
    
  } catch (error) {
    ElMessage.error('生成表头失败: ' + (error.message || '未知错误'))
  }
}

// 导入项目相关方法
const rpt_openImportProjectDialog = () => {
  // 打开选择类型弹窗
  rpt_importTypeDialogVisible.value = true
}

// 选择导入类型
const rpt_selectImportType = async (type) => {
  rpt_currentImportType.value = type
  rpt_importTypeDialogVisible.value = false
  
  if (type === 'optical') {
    // 光学投产项目 - 打开原有的导入项目弹窗
    await rpt_openOpticalProjectDialog()
  } else if (type === 'pcba') {
    // PCBA项目 - 打开PCBA导入弹窗
    await rpt_openPCBAProjectDialog()
  } else if (type === 'bom') {
    // BOM清单 - 打开BOM导入弹窗
    await rpt_openBOMDialog()
  }
}

// 打开光学投产项目导入弹窗
const rpt_openOpticalProjectDialog = async () => {
  // 初始化10行空数据
  rpt_importTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    rpt_importColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    rpt_importTableData.value.push(newRow)
  }
  
  rpt_importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  rpt_importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  rpt_importCurrentCell.value = ''
  rpt_importProjectDialogVisible.value = true
  
  await nextTick()
  // 聚焦到第一个单元格
  if (rpt_importTableWrapper.value) {
    rpt_importTableWrapper.value.focus()
  }
}

const rpt_closeImportProjectDialog = () => {
  rpt_importProjectDialogVisible.value = false
  rpt_importTableData.value = []
  rpt_importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  rpt_importSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  rpt_importCurrentCell.value = ''
}


// 导入项目编辑功能
const rpt_startImportEdit = (rowIndex, colIndex, prop) => {
  rpt_importEditingCell.value = { rowIndex, colIndex }
  rpt_importSelectedCell.value = { rowIndex, colIndex }
  rpt_updateImportCurrentCell(rowIndex, colIndex)
  
  nextTick(() => {
    if (rpt_importCellInput.value && Array.isArray(rpt_importCellInput.value)) {
      const input = rpt_importCellInput.value.find(el => el)
      if (input) {
        input.focus()
        input.select()
      }
    } else if (rpt_importCellInput.value) {
      rpt_importCellInput.value.focus()
      rpt_importCellInput.value.select()
    }
  })
}

const rpt_stopImportEdit = () => {
  // 编辑结束时保存历史记录
  rpt_saveImportHistory()
  rpt_importEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const rpt_updateImportCurrentCell = (rowIndex, colIndex) => {
  if (rowIndex >= 0 && colIndex >= 0 && rpt_importColumns[colIndex]) {
    const col = rpt_importColumns[colIndex]
    rpt_importCurrentCell.value = `${String.fromCharCode(65 + colIndex)}${rowIndex + 1}`
  } else {
    rpt_importCurrentCell.value = ''
  }
}

const rpt_moveToImportCell = (rowIndex, colIndex) => {
  if (rowIndex < 0) rowIndex = 0
  if (colIndex < 0) colIndex = 0
  if (rowIndex >= rpt_importTableData.value.length) {
    rpt_addImportNewRow()
  }
  if (colIndex >= rpt_importColumns.length) {
    colIndex = rpt_importColumns.length - 1
  }
  
  rpt_stopImportEdit()
  rpt_importSelectedCell.value = { rowIndex, colIndex }
  rpt_updateImportCurrentCell(rowIndex, colIndex)
  
  setTimeout(() => {
    if (rpt_importColumns[colIndex]) {
      rpt_startImportEdit(rowIndex, colIndex, rpt_importColumns[colIndex].prop)
    }
  }, 50)
}

const rpt_moveToImportNextCell = (rowIndex, colIndex, isEnter) => {
  rpt_stopImportEdit()
  if (isEnter) {
    rpt_moveToImportCell(rowIndex + 1, colIndex)
  } else {
    rpt_moveToImportCell(rowIndex, colIndex + 1)
  }
}

const rpt_handleImportCellKeyDown = (event, rowIndex, colIndex) => {
  if (event.key === 'ArrowUp' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToImportCell(rowIndex - 1, colIndex)
  } else if (event.key === 'ArrowDown' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToImportCell(rowIndex + 1, colIndex)
  } else if (event.key === 'ArrowLeft' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToImportCell(rowIndex, colIndex - 1)
  } else if (event.key === 'ArrowRight' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToImportCell(rowIndex, colIndex + 1)
  } else if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    rpt_moveToImportNextCell(rowIndex, colIndex, true)
  } else if (event.key === 'Tab') {
    event.preventDefault()
    rpt_moveToImportNextCell(rowIndex, colIndex, false)
  } else if (event.key === 'F2' || (event.key.length === 1 && !event.ctrlKey && !event.metaKey)) {
    if (rpt_importEditingCell.value.rowIndex !== rowIndex || rpt_importEditingCell.value.colIndex !== colIndex) {
      rpt_startImportEdit(rowIndex, colIndex, rpt_importColumns[colIndex].prop)
      if (event.key.length === 1) {
        nextTick(() => {
          if (rpt_importTableData.value[rowIndex] && rpt_importColumns[colIndex]) {
            rpt_importTableData.value[rowIndex][rpt_importColumns[colIndex].prop] = event.key
          }
        })
      }
    }
  }
}

const rpt_addImportNewRow = async () => {
  const newRow = {}
  rpt_importColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  rpt_importTableData.value.push(newRow)
}

const rpt_deleteImportRow = (rowIndex) => {
  if (rpt_importTableData.value.length <= 1) {
    ElMessage.warning('至少需要保留一行数据')
    return
  }
  
  // 删除前保存历史记录
  rpt_saveImportHistory()
  
  rpt_importTableData.value.splice(rowIndex, 1)
  
  if (rpt_importSelectedCell.value.rowIndex >= rpt_importTableData.value.length) {
    rpt_importSelectedCell.value.rowIndex = Math.max(0, rpt_importTableData.value.length - 1)
  }
  if (rpt_importEditingCell.value.rowIndex >= rpt_importTableData.value.length) {
    rpt_importEditingCell.value = { rowIndex: -1, colIndex: -1 }
  }
  rpt_updateImportCurrentCell(rpt_importSelectedCell.value.rowIndex, rpt_importSelectedCell.value.colIndex)
  ElMessage.success('已删除该行')
}

const rpt_insertImportRowAbove = async (rowIndex) => {
  // 插入前保存历史记录
  rpt_saveImportHistory()
  
  const newRow = {}
  rpt_importColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  rpt_importTableData.value.splice(rowIndex, 0, newRow)
  
  rpt_importSelectedCell.value = { rowIndex, colIndex: 0 }
  rpt_updateImportCurrentCell(rowIndex, 0)
  ElMessage.success('已在上方插入一行')
}

// 导入光学项目 - 保存历史记录
const rpt_saveImportHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(rpt_importTableData.value))
  rpt_importUndoStack.value.push(snapshot)
  if (rpt_importUndoStack.value.length > rpt_maxHistorySize) {
    rpt_importUndoStack.value.shift()
  }
  rpt_importRedoStack.value = []
}

// 导入光学项目 - 撤销
const rpt_undoImport = () => {
  if (rpt_importUndoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_importTableData.value))
  rpt_importRedoStack.value.push(currentSnapshot)
  const previousSnapshot = rpt_importUndoStack.value.pop()
  rpt_importTableData.value = JSON.parse(JSON.stringify(previousSnapshot))
  ElMessage.success('已撤销')
}

// 导入光学项目 - 重做
const rpt_redoImport = () => {
  if (rpt_importRedoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_importTableData.value))
  rpt_importUndoStack.value.push(currentSnapshot)
  const nextSnapshot = rpt_importRedoStack.value.pop()
  rpt_importTableData.value = JSON.parse(JSON.stringify(nextSnapshot))
  ElMessage.success('已重做')
}

// 处理导入粘贴功能
const rpt_handleImportPaste = async (event) => {
  // 粘贴前保存历史记录
  rpt_saveImportHistory()
  
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  
  if (!text) return
  
  const lines = text.split('\n')
  if (lines.length > 0 && lines[lines.length - 1].trim() === '') {
    lines.pop()
  }
  
  if (lines.length === 0) return
  
  const startRow = rpt_importSelectedCell.value.rowIndex
  const startCol = rpt_importSelectedCell.value.colIndex
  
  let maxCols = 0
  lines.forEach(line => {
    const cells = line.split('\t')
    if (cells.length > maxCols) {
      maxCols = cells.length
    }
  })
  
  const requiredRows = startRow + lines.length
  while (rpt_importTableData.value.length < requiredRows) {
    await rpt_addImportNewRow()
  }
  
  lines.forEach((line, lineIndex) => {
    const cells = line.split('\t')
    const rowIndex = startRow + lineIndex
    
    if (rowIndex >= 0 && rowIndex < rpt_importTableData.value.length) {
      cells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        
        if (colIndex >= 0 && colIndex < rpt_importColumns.length) {
          rpt_importTableData.value[rowIndex][rpt_importColumns[colIndex].prop] = cell.trim()
        }
      })
    }
  })
  
  const nonEmptyLines = lines.filter(line => line.trim() !== '').length
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行 × ${maxCols} 列数据`)
}

// 处理导入键盘快捷键
const rpt_handleImportKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    rpt_undoImport()
    return
  }
  
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = rpt_importTableData.value[rpt_importSelectedCell.value.rowIndex]
    if (row && rpt_importColumns[rpt_importSelectedCell.value.colIndex]) {
      const prop = rpt_importColumns[rpt_importSelectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  if (event.key === 'Delete' && rpt_importSelectedCell.value.rowIndex >= 0) {
    rpt_saveImportHistory()
    const row = rpt_importTableData.value[rpt_importSelectedCell.value.rowIndex]
    if (row && rpt_importColumns[rpt_importSelectedCell.value.colIndex]) {
      const prop = rpt_importColumns[rpt_importSelectedCell.value.colIndex].prop
      row[prop] = ''
    }
  }
}

// 确认导入项目
const rpt_confirmImportProject = async () => {
  if (rpt_importTableData.value.length === 0) {
    ElMessage.warning('没有可导入的数据')
    return
  }
  
  rpt_isImporting.value = true
  
  try {
    // 将导入的项目数据转换为表格数据格式
    // 需要为每个项目添加48个周期列（初始值为空，键为当年 yyyy/M/d 锚点）
    const rpt_weekHeaders = anchorKeysForYear(resolveLplanYear(rpt_queryYear.value))
    
    const convertedData = rpt_importTableData.value.map((row, index) => {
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
      rpt_weekHeaders.forEach(header => {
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
      rpt_isImporting.value = false
      return
    }
    
    // 获取当前年份
    const currentYear = rpt_queryYear.value || String(new Date().getFullYear())
    
    // 以项目+项目号+年份为唯一标识，检查重复并覆盖
    let addedCount = 0
    let updatedCount = 0
    
    validData.forEach(newRow => {
      const project = (newRow['项目'] || '').trim()
      const projectNo = (newRow['项目号'] || '').trim()
      
      // 添加年份字段
      newRow.year = currentYear
      
      // 查找是否已存在相同的项目+项目号+年份
      const existingIndex = rpt_tableData.value.findIndex(row => {
        const existingProject = (row['项目'] || '').trim()
        const existingProjectNo = (row['项目号'] || '').trim()
        const existingYear = (row.year || '').toString()
        return existingProject === project && existingProjectNo === projectNo && existingYear === currentYear
      })
      
      if (existingIndex >= 0) {
        // 如果存在，只更新指定字段：归类项目、PM、MC、工厂、PIC
        // 其他字段（包括周期数据、项目、项目号等）保持不变
        const existingRow = rpt_tableData.value[existingIndex]
        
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
        rpt_tableData.value.push(newRow)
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
      rpt_closeImportProjectDialog()
      
      // 清除缓存，强制重新计算
      rpt_filteredDataCache.value = null
      rpt_filteredDataCacheYear.value = null
      rpt_paginatedDataCache.value = {}
      
      // 重新查询数据，确保数据同步
      await rpt_loadYearData(currentYear)
      await rpt_refreshBOMIfActive()
  } catch (error) {
      ElMessage.error('保存项目数据失败: ' + (error.message || '未知错误'))
      // 保存失败时，不重新加载数据，保留本地已添加的数据
    }
  } catch (error) {
    ElMessage.error('导入失败: ' + (error.message || '未知错误'))
  } finally {
    rpt_isImporting.value = false
  }
}

// ========== PCBA项目导入相关方法 ==========

// 打开PCBA项目导入弹窗
const rpt_openPCBAProjectDialog = () => {
  // 初始化10行空数据
  rpt_importPCBATableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    rpt_importPCBAColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    rpt_importPCBATableData.value.push(newRow)
  }
  rpt_importPCBADialogVisible.value = true
  rpt_importPCBAEditingCell.value = { rowIndex: -1, colIndex: -1 }
  rpt_importPCBASelectedCell.value = { rowIndex: 0, colIndex: 0 }
}

// 关闭PCBA项目导入弹窗
const rpt_closeImportPCBADialog = () => {
  rpt_importPCBADialogVisible.value = false
  rpt_importPCBATableData.value = []
}

// PCBA项目编辑功能
const rpt_startImportPCBAEdit = (rowIndex, colIndex, prop) => {
  rpt_importPCBAEditingCell.value = { rowIndex, colIndex }
  rpt_importPCBASelectedCell.value = { rowIndex, colIndex }
  rpt_importPCBACurrentCell.value = prop
  nextTick(() => {
    if (rpt_importPCBACellInput.value && rpt_importPCBACellInput.value.length > 0) {
      rpt_importPCBACellInput.value[0].focus()
      rpt_importPCBACellInput.value[0].select()
    }
  })
}

const rpt_stopImportPCBAEdit = () => {
  // 编辑结束时保存历史记录
  rpt_saveImportPCBAHistory()
  rpt_importPCBAEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const rpt_moveToImportPCBANextCell = (rowIndex, colIndex, isEnter) => {
  rpt_stopImportPCBAEdit()
  let nextRow = rowIndex
  let nextCol = colIndex + 1
  
  if (nextCol >= rpt_importPCBAColumns.length) {
    nextCol = 0
    nextRow = rowIndex + 1
    if (nextRow >= rpt_importPCBATableData.value.length) {
      const newRow = {}
      rpt_importPCBAColumns.forEach(col => {
        newRow[col.prop] = ''
      })
      rpt_importPCBATableData.value.push(newRow)
    }
  }
  
  nextTick(() => {
    rpt_startImportPCBAEdit(nextRow, nextCol, rpt_importPCBAColumns[nextCol].prop)
  })
}

const rpt_moveToImportPCBACell = (rowIndex, colIndex) => {
  if (rowIndex < 0 || rowIndex >= rpt_importPCBATableData.value.length) return
  if (colIndex < 0 || colIndex >= rpt_importPCBAColumns.length) return
  
  rpt_stopImportPCBAEdit()
  nextTick(() => {
    rpt_startImportPCBAEdit(rowIndex, colIndex, rpt_importPCBAColumns[colIndex].prop)
  })
}

const rpt_handleImportPCBACellKeyDown = (event, rowIndex, colIndex) => {
  // 处理键盘事件
}

// 导入PCBA项目 - 保存历史记录
const rpt_saveImportPCBAHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(rpt_importPCBATableData.value))
  rpt_importPCBAUndoStack.value.push(snapshot)
  if (rpt_importPCBAUndoStack.value.length > rpt_maxHistorySize) {
    rpt_importPCBAUndoStack.value.shift()
  }
  rpt_importPCBARedoStack.value = []
}

// 导入PCBA项目 - 撤销
const rpt_undoImportPCBA = () => {
  if (rpt_importPCBAUndoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_importPCBATableData.value))
  rpt_importPCBARedoStack.value.push(currentSnapshot)
  const previousSnapshot = rpt_importPCBAUndoStack.value.pop()
  rpt_importPCBATableData.value = JSON.parse(JSON.stringify(previousSnapshot))
  ElMessage.success('已撤销')
}

// 导入PCBA项目 - 重做
const rpt_redoImportPCBA = () => {
  if (rpt_importPCBARedoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_importPCBATableData.value))
  rpt_importPCBAUndoStack.value.push(currentSnapshot)
  const nextSnapshot = rpt_importPCBARedoStack.value.pop()
  rpt_importPCBATableData.value = JSON.parse(JSON.stringify(nextSnapshot))
  ElMessage.success('已重做')
}

const rpt_handleImportPCBAPaste = (event) => {
  // 粘贴前保存历史记录
  rpt_saveImportPCBAHistory()
  
  // 处理粘贴事件，类似光学项目
  const text = event.clipboardData.getData('text')
  if (!text) return
  
  event.preventDefault()
  const rows = text.split('\n').filter(r => r.trim())
  const startRowIndex = rpt_importPCBASelectedCell.value.rowIndex
  const startColIndex = rpt_importPCBASelectedCell.value.colIndex
  
  rows.forEach((rowText, i) => {
    const cells = rowText.split('\t')
    const targetRowIndex = startRowIndex + i
    
    if (targetRowIndex >= rpt_importPCBATableData.value.length) {
      const newRow = {}
      rpt_importPCBAColumns.forEach(col => {
        newRow[col.prop] = ''
      })
      rpt_importPCBATableData.value.push(newRow)
    }
    
    cells.forEach((cellValue, j) => {
      const targetColIndex = startColIndex + j
      if (targetColIndex < rpt_importPCBAColumns.length) {
        const col = rpt_importPCBAColumns[targetColIndex]
        rpt_importPCBATableData.value[targetRowIndex][col.prop] = cellValue.trim()
      }
    })
  })
  
  const nonEmptyLines = rows.filter(line => line.trim() !== '').length
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行数据`)
}

const rpt_handleImportPCBAKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    rpt_undoImportPCBA()
    return
  }
  
  // Ctrl+C 复制
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = rpt_importPCBATableData.value[rpt_importPCBASelectedCell.value.rowIndex]
    if (row && rpt_importPCBAColumns[rpt_importPCBASelectedCell.value.colIndex]) {
      const prop = rpt_importPCBAColumns[rpt_importPCBASelectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  // Delete 清空单元格
  if (event.key === 'Delete' && rpt_importPCBASelectedCell.value.rowIndex >= 0) {
    rpt_saveImportPCBAHistory()
    const row = rpt_importPCBATableData.value[rpt_importPCBASelectedCell.value.rowIndex]
    if (row && rpt_importPCBAColumns[rpt_importPCBASelectedCell.value.colIndex]) {
      const prop = rpt_importPCBAColumns[rpt_importPCBASelectedCell.value.colIndex].prop
      row[prop] = ''
    }
  }
}

const rpt_insertImportPCBARowAbove = (rowIndex) => {
  // 插入前保存历史记录
  rpt_saveImportPCBAHistory()
  
  const newRow = {}
  rpt_importPCBAColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  rpt_importPCBATableData.value.splice(rowIndex, 0, newRow)
}

const rpt_deleteImportPCBARow = (rowIndex) => {
  // 删除前保存历史记录
  rpt_saveImportPCBAHistory()
  
  if (rpt_importPCBATableData.value.length > 1) {
    rpt_importPCBATableData.value.splice(rowIndex, 1)
  } else {
    ElMessage.warning('至少保留一行')
  }
}

// 确认导入PCBA项目
const rpt_confirmImportPCBA = async () => {
  rpt_isImportingPCBA.value = true
  
  try {
    // 过滤空行（项目和项目号都为空的行）
    const validData = rpt_importPCBATableData.value.filter(row => {
      const project = (row['项目'] || '').trim()
      const projectNo = (row['项目号'] || '').trim()
      return project !== '' && projectNo !== ''
    })
    
    if (validData.length === 0) {
      ElMessage.warning('请至少填写一条有效的PCBA项目数据（项目和项目号必填）')
      rpt_isImportingPCBA.value = false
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
      rpt_isImportingPCBA.value = false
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
      const existingIndex = rpt_tableData.value.findIndex(row => {
        const existingProject = (row['项目'] || '').trim()
        const existingProjectNo = (row['项目号'] || '').trim()
        return existingProject === project && existingProjectNo === projectNo && row.isPCBA === true
      })
      
      if (existingIndex >= 0) {
        // 如果存在，更新所有PCBA相关字段
        const existingRow = rpt_tableData.value[existingIndex]
        
        // 更新所有PCBA字段
        rpt_importPCBAColumns.forEach(col => {
          if (newRow[col.prop] !== undefined) {
            existingRow[col.prop] = newRow[col.prop]
          }
        })
        
        // 确保标记为PCBA项目
        existingRow.isPCBA = true
        
        updatedCount++
      } else {
        // 如果不存在，添加新行
        rpt_tableData.value.push(newRow)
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
      rpt_closeImportPCBADialog()
      
      // 清除缓存，强制重新计算
      rpt_filteredDataCache.value = null
      rpt_filteredDataCacheYear.value = null
      rpt_paginatedDataCache.value = {}
      
      // 重新加载PCBA数据
      await rpt_loadPCBAData()
    } catch (error) {
      ElMessage.error('保存PCBA项目失败: ' + (error.message || '未知错误'))
    }
    
  } catch (error) {
    ElMessage.error('导入PCBA项目失败: ' + (error.message || '未知错误'))
  } finally {
    rpt_isImportingPCBA.value = false
  }
}

// ========== BOM清单导入相关方法 ==========

// 计算BOM需求用量：IF(优先级="",Qty_BOM,IF(优先级=1,Qty_BOM,IF(优先级<>1,0)))
const rpt_calculateBOMRequiredQty = (row) => {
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
      return rpt_formatTwoDecimals(num)
    }
  }
  return result || ''
}

// 打开BOM清单导入弹窗
const rpt_openBOMDialog = () => {
  // 初始化10行空数据
  rpt_importBOMTableData.value = []
  for (let i = 0; i < 10; i++) {
    const newRow = {}
    rpt_importBOMColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    rpt_importBOMTableData.value.push(newRow)
  }
  rpt_importBOMDialogVisible.value = true
  rpt_importBOMEditingCell.value = { rowIndex: -1, colIndex: -1 }
  rpt_importBOMSelectedCell.value = { rowIndex: 0, colIndex: 0 }
}

// 关闭BOM清单导入弹窗
const rpt_closeImportBOMDialog = () => {
  rpt_importBOMDialogVisible.value = false
  rpt_importBOMTableData.value = []
}

// BOM清单编辑功能
const rpt_startImportBOMEdit = (rowIndex, colIndex, prop) => {
  rpt_importBOMEditingCell.value = { rowIndex, colIndex }
  rpt_importBOMSelectedCell.value = { rowIndex, colIndex }
  rpt_importBOMCurrentCell.value = prop
  nextTick(() => {
    if (rpt_importBOMCellInput.value && rpt_importBOMCellInput.value.length > 0) {
      rpt_importBOMCellInput.value[0].focus()
      rpt_importBOMCellInput.value[0].select()
    }
  })
}

const rpt_stopImportBOMEdit = () => {
  // 编辑结束时保存历史记录
  rpt_saveImportBOMHistory()
  rpt_importBOMEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

const rpt_moveToImportBOMNextCell = (rowIndex, colIndex, isEnter) => {
  rpt_stopImportBOMEdit()
  let nextRow = rowIndex
  let nextCol = colIndex + 1
  
  if (nextCol >= rpt_importBOMColumns.length) {
    nextCol = 0
    nextRow = rowIndex + 1
    if (nextRow >= rpt_importBOMTableData.value.length) {
      const newRow = {}
      rpt_importBOMColumns.forEach(col => {
        newRow[col.prop] = ''
      })
      rpt_importBOMTableData.value.push(newRow)
    }
  }
  
  nextTick(() => {
    rpt_startImportBOMEdit(nextRow, nextCol, rpt_importBOMColumns[nextCol].prop)
  })
}

const rpt_moveToImportBOMCell = (rowIndex, colIndex) => {
  if (rowIndex < 0 || rowIndex >= rpt_importBOMTableData.value.length) return
  if (colIndex < 0 || colIndex >= rpt_importBOMColumns.length) return
  
  rpt_stopImportBOMEdit()
  nextTick(() => {
    rpt_startImportBOMEdit(rowIndex, colIndex, rpt_importBOMColumns[colIndex].prop)
  })
}

const rpt_handleImportBOMCellKeyDown = (event, rowIndex, colIndex) => {
  // 处理键盘事件
}

// 导入BOM清单 - 保存历史记录
const rpt_saveImportBOMHistory = () => {
  const snapshot = JSON.parse(JSON.stringify(rpt_importBOMTableData.value))
  rpt_importBOMUndoStack.value.push(snapshot)
  if (rpt_importBOMUndoStack.value.length > rpt_maxHistorySize) {
    rpt_importBOMUndoStack.value.shift()
  }
  rpt_importBOMRedoStack.value = []
}

// 导入BOM清单 - 撤销
const rpt_undoImportBOM = () => {
  if (rpt_importBOMUndoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_importBOMTableData.value))
  rpt_importBOMRedoStack.value.push(currentSnapshot)
  const previousSnapshot = rpt_importBOMUndoStack.value.pop()
  rpt_importBOMTableData.value = JSON.parse(JSON.stringify(previousSnapshot))
  ElMessage.success('已撤销')
}

// 导入BOM清单 - 重做
const rpt_redoImportBOM = () => {
  if (rpt_importBOMRedoStack.value.length === 0) return
  const currentSnapshot = JSON.parse(JSON.stringify(rpt_importBOMTableData.value))
  rpt_importBOMUndoStack.value.push(currentSnapshot)
  const nextSnapshot = rpt_importBOMRedoStack.value.pop()
  rpt_importBOMTableData.value = JSON.parse(JSON.stringify(nextSnapshot))
  ElMessage.success('已重做')
}

const rpt_handleImportBOMPaste = async (event) => {
  // 粘贴前保存历史记录
  rpt_saveImportBOMHistory()
  
  event.preventDefault()
  const text = (event.clipboardData || window.clipboardData).getData('text')
  
  if (!text) return
  
  const lines = text.split('\n')
  if (lines.length > 0 && lines[lines.length - 1].trim() === '') {
    lines.pop()
  }
  
  if (lines.length === 0) return
  
  const startRow = rpt_importBOMSelectedCell.value.rowIndex
  const startCol = rpt_importBOMSelectedCell.value.colIndex
  
  let maxCols = 0
  lines.forEach(line => {
    const cells = line.split('\t')
    if (cells.length > maxCols) {
      maxCols = cells.length
    }
  })
  
  const requiredRows = startRow + lines.length
  while (rpt_importBOMTableData.value.length < requiredRows) {
    const newRow = {}
    rpt_importBOMColumns.forEach(col => {
      newRow[col.prop] = ''
    })
    rpt_importBOMTableData.value.push(newRow)
  }
  
  lines.forEach((line, lineIndex) => {
    const cells = line.split('\t')
    const rowIndex = startRow + lineIndex
    
    if (rowIndex >= 0 && rowIndex < rpt_importBOMTableData.value.length) {
      cells.forEach((cell, cellIndex) => {
        const colIndex = startCol + cellIndex
        
        if (colIndex >= 0 && colIndex < rpt_importBOMColumns.length) {
          rpt_importBOMTableData.value[rowIndex][rpt_importBOMColumns[colIndex].prop] = cell.trim()
        }
      })
    }
  })
  
  const nonEmptyLines = lines.filter(line => line.trim() !== '').length
  ElMessage.success(`已粘贴 ${nonEmptyLines} 行 × ${maxCols} 列数据`)
}

const rpt_handleImportBOMKeyDown = (event) => {
  // Ctrl+Z 撤销
  if ((event.ctrlKey || event.metaKey) && event.key === 'z' && !event.shiftKey) {
    event.preventDefault()
    rpt_undoImportBOM()
    return
  }
  
  // Ctrl+C 复制
  if ((event.ctrlKey || event.metaKey) && event.key === 'c') {
    const row = rpt_importBOMTableData.value[rpt_importBOMSelectedCell.value.rowIndex]
    if (row && rpt_importBOMColumns[rpt_importBOMSelectedCell.value.colIndex]) {
      const prop = rpt_importBOMColumns[rpt_importBOMSelectedCell.value.colIndex].prop
      const value = row[prop] || ''
      navigator.clipboard.writeText(value).then(() => {
        ElMessage.success('已复制到剪贴板')
      })
    }
  }
  
  // Delete 清空单元格
  if (event.key === 'Delete' && rpt_importBOMSelectedCell.value.rowIndex >= 0) {
    rpt_saveImportBOMHistory()
    const row = rpt_importBOMTableData.value[rpt_importBOMSelectedCell.value.rowIndex]
    if (row && rpt_importBOMColumns[rpt_importBOMSelectedCell.value.colIndex]) {
      const prop = rpt_importBOMColumns[rpt_importBOMSelectedCell.value.colIndex].prop
      row[prop] = ''
    }
  }
}

const rpt_insertImportBOMRowAbove = (rowIndex) => {
  // 插入前保存历史记录
  rpt_saveImportBOMHistory()
  
  const newRow = {}
  rpt_importBOMColumns.forEach(col => {
    newRow[col.prop] = ''
  })
  rpt_importBOMTableData.value.splice(rowIndex, 0, newRow)
}

const rpt_deleteImportBOMRow = (rowIndex) => {
  // 删除前保存历史记录
  rpt_saveImportBOMHistory()
  
  if (rpt_importBOMTableData.value.length > 1) {
    rpt_importBOMTableData.value.splice(rowIndex, 1)
  } else {
    ElMessage.warning('至少保留一行')
  }
}

// 确认导入BOM清单
const rpt_confirmImportBOM = async () => {
  rpt_isImportingBOM.value = true
  
  try {
    // 过滤空行（项目清单名称、项目代码、BOM料号都为空的行）
    const validData = rpt_importBOMTableData.value.filter(row => {
      const projectName = (row['项目清单名称'] || '').trim()
      const projectCode = (row['项目代码'] || '').trim()
      const bomCode = (row['BOM料号'] || '').trim()
      return projectName !== '' && projectCode !== '' && bomCode !== ''
    })
    
    if (validData.length === 0) {
      ElMessage.warning('请至少填写一条有效的BOM清单数据（项目清单名称、项目代码、BOM料号必填）')
      rpt_isImportingBOM.value = false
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
      rpt_isImportingBOM.value = false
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
      const existingIndex = rpt_tableData.value.findIndex(row => {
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
        const existingRow = rpt_tableData.value[existingIndex]
        
        // 更新所有BOM字段
        rpt_importBOMColumns.forEach(col => {
          if (newRow[col.prop] !== undefined) {
            existingRow[col.prop] = newRow[col.prop]
          }
        })
        
        // 确保标记为BOM清单
        existingRow.isBOM = true
        
        updatedCount++
      } else {
        // 如果不存在，添加新行
        rpt_tableData.value.push(newRow)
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
      rpt_closeImportBOMDialog()
      
      // 清除缓存，强制重新计算
      rpt_filteredDataCache.value = null
      rpt_filteredDataCacheYear.value = null
      rpt_paginatedDataCache.value = {}
      
      // 重新加载BOM数据
      await rpt_loadBOMData()
    } catch (error) {
      ElMessage.error('保存BOM清单失败: ' + (error.message || '未知错误'))
    }
    
  } catch (error) {
    ElMessage.error('导入BOM清单失败: ' + (error.message || '未知错误'))
  } finally {
    rpt_isImportingBOM.value = false
  }
}

// 打开删除项目对话框
const rpt_openDeleteProjectDialog = () => {
  rpt_deleteProjectSelectedRows.value = []
  rpt_deleteProjectDialogVisible.value = true
}

// 关闭删除项目对话框
const rpt_closeDeleteProjectDialog = () => {
  rpt_deleteProjectDialogVisible.value = false
  rpt_deleteProjectSelectedRows.value = []
}

// 处理删除项目弹窗的选择变化
const rpt_handleDeleteProjectSelectionChange = (selection) => {
  rpt_deleteProjectSelectedRows.value = selection
}

// 确认删除项目
// 导出所有tab数据
const rpt_exportCurrentTabData = async () => {
  try {
    // 获取所有过滤后的数据（不分页）
    const allFilteredData = rpt_getFilteredData()
    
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
            // 基础数据tab使用 rpt_basicDataColumnsWithoutSort
            return rpt_basicDataColumnsWithoutSort.value || []
          }
        },
        {
          tabKey: rpt_planViewType.value === 'week' ? '光学投产计划-周' : '光学投产计划-月',
          tabName: rpt_planViewType.value === 'week' ? '光学投产计划-周' : '光学投产计划-月',
          getColumns: () => (rpt_planViewType.value === 'week' ? rpt_partSummaryWeekColumns.value : rpt_partSummaryMonthColumns.value) || []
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
              value = rpt_calculateTotal(row)
            } else if (col.prop === '当月过期') {
              value = rpt_aggregateOpticalExpiredWeeksCurrentMonth(row)
            } else if (col.prop && col.prop.endsWith('月')) {
              // 月份列需要聚合（当月过期已在上方单独处理）
              value = rpt_aggregateWeekToMonth(row, col.prop)
            } else if (col.prop === 'Total-26') {
              value = rpt_getOpticalTotal26(row)
            } else {
              value = row[col.prop] || ''
            }
            rowData[col.label || col.prop] = rpt_formatValue(col.prop, value)
          })
          return rowData
        })
        
        // 创建工作表
        const worksheet = XLSX.utils.json_to_sheet(rows, { header: headers })
        
        // 将sheet添加到工作簿，sheet名称使用tab名称
        XLSX.utils.book_append_sheet(workbook, worksheet, config.tabName)
      })
      
      // 生成文件名
      const year = rpt_queryYear.value || new Date().getFullYear()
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

const rpt_confirmDeleteProjects = async () => {
  if (rpt_deleteProjectSelectedRows.value.length === 0) {
    ElMessage.warning('请先选择要删除的项目')
    return
  }
  
  try {
    await ElMessageBox.confirm(
      `确定要删除选中的 ${rpt_deleteProjectSelectedRows.value.length} 个项目吗？此操作将删除这些项目的所有数据，且不可恢复。`,
      '确认删除',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    
    const currentYear = rpt_queryYear.value || String(new Date().getFullYear())
    
    // 构建删除数据（删除所有年份的数据）
    const deleteProjects = rpt_deleteProjectSelectedRows.value.map(row => ({
      项目: (row['项目'] || '').trim(),
      项目号: (row['项目号'] || '').trim(),
      year: currentYear
    }))
    
    // 调用API删除
    await deleteLPlanProjectsByProject(deleteProjects)
    
    // 清除缓存，强制重新计算
    rpt_filteredDataCache.value = null
    rpt_filteredDataCacheYear.value = null
    rpt_paginatedDataCache.value = {}
    
    ElMessage.success(`成功删除 ${rpt_deleteProjectSelectedRows.value.length} 个项目`)
    rpt_closeDeleteProjectDialog()
    
    // 重新查询数据，确保数据同步
    if (rpt_queryYear.value) {
      await rpt_loadYearData(rpt_queryYear.value)
      await rpt_refreshBOMIfActive()
    }
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error('删除失败: ' + (error.message || '未知错误'))
  }
}
}

// 加载指定年份的数据
const rpt_loadYearData = async (year) => {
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
    rpt_lastQueryTime.value = new Date()
    
    // 先移除该年份的旧数据
    rpt_tableData.value = rpt_tableData.value.filter(row => {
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
      rpt_tableData.value.push(row)
    })
    
    // 清除缓存，强制重新计算
    rpt_filteredDataCache.value = null
    rpt_filteredDataCacheYear.value = null
    rpt_paginatedDataCache.value = {}
    
    // 强制触发响应式更新
    await nextTick()
    
  } catch (error) {
    // 404错误表示该年份没有数据，这是正常情况，不需要提示错误
    if (error.response && error.response.status === 404) {
      // 移除该年份的旧数据
      rpt_tableData.value = rpt_tableData.value.filter(row => {
        const rowYear = (row.year || '').toString()
        return rowYear !== year.toString()
      })
      // 清除缓存
      rpt_filteredDataCache.value = null
      rpt_filteredDataCacheYear.value = null
      rpt_paginatedDataCache.value = {}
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
const rpt_recomputePcbaDerivedFields = () => {
  if (!Array.isArray(rpt_tableData.value) || rpt_tableData.value.length === 0) return

  // 如果后端已经把 PCBA 衍生字段算好（例如已填充「PCBA出现次数最大值」或「库存-调整后」），则直接使用后端结果，不再在前端重复全量计算
  const hasBackendDerived = rpt_tableData.value.some(row => {
    if (!row || row.isPCBA !== true) return false
    const cnt = row['PCBA出现次数最大值']
    const adjustedStock = row['库存-调整后']
    return (cnt !== undefined && cnt !== null && cnt !== '') || (adjustedStock !== undefined && adjustedStock !== null && adjustedStock !== '')
  })
  if (hasBackendDerived) return
  const bomMap = new Map()   // key = BOM料号 + '||' + 使用机种, value = Qty_BOM
  const countMap = new Map()
  // 先单次遍历：同时构建 BOM 映射 & 统计 PCBA 料号出现次数
  rpt_tableData.value.forEach(row => {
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
  rpt_tableData.value.forEach(row => {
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
const rpt_loadPCBAData = async () => {
  try {
    const year = rpt_queryYear.value ? parseInt(rpt_queryYear.value, 10) : null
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
    rpt_tableData.value = rpt_tableData.value.filter(row => !row.isPCBA)
    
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
      rpt_tableData.value.push(newRow)
    })
    
    // 清除缓存
    rpt_filteredDataCache.value = null
    rpt_filteredDataCacheYear.value = null
    rpt_paginatedDataCache.value = {}
    
    await nextTick()
    // 加载 PCBA 后尝试根据 BOM / PCBA 数据回填衍生字段
    rpt_recomputePcbaDerivedFields()
  } catch (error) {
    if (error.response && error.response.status !== 404) {
      console.error('加载PCBA数据失败:', error)
    }
  }
}

// BOM 数据懒加载标记（避免首屏就加载 8000+ 行，按需加载）
const rpt_bomLoaded = ref(false)
const rpt_bomLoading = ref(false)

// 加载BOM数据（按当前报表年份 + BOM报表分页，从后端分页获取）
const rpt_loadBOMData = async () => {
  try {
    const year = rpt_queryYear.value ? parseInt(rpt_queryYear.value, 10) : new Date().getFullYear()
    const response = await getBOMData(year, rpt_bomReportPageNum.value, rpt_bomReportPageSize.value)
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
    const nonBomRows = rpt_tableData.value.filter(row => !row.isBOM)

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
      const yearStr = (rpt_queryYear.value || String(new Date().getFullYear())).toString()
      const yy = yearStr.slice(-2)
      rpt_monthShortNames.forEach(name => {
        const key = `${name}-${yy}`
        if (Object.prototype.hasOwnProperty.call(row, key)) {
          base[key] = row[key]
        }
      })

      // 同步后端返回的 48 周期列（yyyy/M/d 锚点），便于 BOM 报表-周按周键取值
      const allWeekKeys = anchorKeysForYear(resolveLplanYear(rpt_queryYear.value))
      allWeekKeys.forEach(weekKey => {
        if (Object.prototype.hasOwnProperty.call(row, weekKey)) {
          base[weekKey] = row[weekKey]
        }
      })

      return base
    })
    
    // 单次赋值替换 rpt_tableData，减少响应式开销
    rpt_tableData.value = nonBomRows.concat(bomRows)
    // 使用后端返回的 total 作为 BOM 报表总条数
    rpt_bomReportTotal.value = total
    
    // 清除缓存
    rpt_filteredDataCache.value = null
    rpt_filteredDataCacheYear.value = null
    rpt_paginatedDataCache.value = {}
    
    await nextTick()
    // 加载 BOM 后尝试根据 BOM / PCBA 数据回填衍生字段
    rpt_recomputePcbaDerivedFields()
  } catch (error) {
    if (error.response && error.response.status !== 404) {
      console.error('加载BOM数据失败:', error)
    }
  }
}

// 按需确保 BOM 已加载（首次点 BOM 报表时按当前年份查询；刷新时由 rpt_refreshBOMIfActive 先清 rpt_bomLoaded 再调用）
const rpt_ensureBOMLoaded = async () => {
  if (rpt_bomLoaded.value || rpt_bomLoading.value) return
  rpt_bomLoading.value = true
  try {
    await rpt_loadBOMData()
    rpt_bomLoaded.value = true
  } finally {
    rpt_bomLoading.value = false
  }
}

// 刷新 BOM 数据（用于刷新按钮或保存后刷新：按当前年份重新查，并强制重载）
const rpt_refreshBOMIfActive = async () => {
  if (rpt_activeTab.value !== 'bomReport') return
  rpt_bomLoaded.value = false
  await rpt_ensureBOMLoaded()
}

// 添加筛选条件
const rpt_addFilterCondition = () => {
  rpt_filterConditions.value.push({ column: '', keyword: '' })
  // 清除缓存，触发重新筛选
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
}

// 删除筛选条件
const rpt_removeFilterCondition = (index) => {
  if (rpt_filterConditions.value.length > 1) {
    rpt_filterConditions.value.splice(index, 1)
    // 清除缓存，触发重新筛选
    rpt_filteredDataCache.value = null
    rpt_filteredDataCacheYear.value = null
    rpt_paginatedDataCache.value = {}
  }
}

// 为tab标签页添加背景色class
const rpt_setupTabColors = () => {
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
watch([rpt_filterConditions, rpt_activeTab], () => {
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
  if (rpt_activeTab.value !== rpt_previousTab) {
    rpt_headerFilterState.value = {}
  }
  // tab切换时重新设置tab标签页背景色
  rpt_setupTabColors()
}, { deep: true })

// 打开基础数据页面在新标签页
const rpt_openBaseInNewTab = (e) => {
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
    if (rpt_activeTab.value === 'baseLink') {
      rpt_activeTab.value = rpt_previousTab || 'opticalPlan'
    }
  })
}

// 处理tab点击事件（仅拦截基础数据链接，避免误切换）
let rpt_previousTab = 'opticalPlan'
const rpt_handleTabClick = (tab) => {
  // Element Plus 这里传入的是 pane 实例，name/paneName 等属性都有可能存在
  const tabName = tab?.name || tab?.paneName
  if (tabName === 'baseLink') {
    // 打开新标签页到基础数据页面
    const basePath = window.location.pathname.split('/lplan')[0] || ''
    const baseUrl = `${window.location.origin}${basePath}/lplan?module=base`
    window.open(baseUrl, '_blank')
    // 阻止切换到该tab，恢复到之前的tab
    nextTick(() => {
      rpt_activeTab.value = rpt_previousTab
    })
  } else {
    // 保存当前tab作为previousTab
    rpt_previousTab = tabName || 'opticalPlan'
  }
}

// 监听 tab 切换，重置筛选条件 & 首次进入 BOM 报表时按当前年份加载 BOM
watch(rpt_activeTab, async (newTab, oldTab) => {
  if (newTab !== oldTab && newTab !== 'baseLink') {
    rpt_filterConditions.value = [{ column: '', keyword: '' }]
    rpt_headerFilterState.value = {}
    rpt_sortRules.value = []
    rpt_filteredDataCache.value = null
    rpt_filteredDataCacheYear.value = null
    rpt_paginatedDataCache.value = {}
  }
  if (newTab === 'bomReport' && newTab !== oldTab) {
    await rpt_ensureBOMLoaded()
  }
})

// 年份切换时，清空 BOM 已加载标记，并在当前处于 BOM 报表时自动按新年份重新加载
watch(rpt_queryYear, async (newYear, oldYear) => {
  if (newYear !== oldYear) {
    rpt_bomLoaded.value = false
    // 移除旧的 BOM 行，避免不同年份数据混在一起
    rpt_tableData.value = rpt_tableData.value.filter(row => !row.isBOM)
    if (rpt_activeTab.value === 'bomReport') {
      await rpt_ensureBOMLoaded()
    }
  }
})

/** 与需求计划顶部「清除筛选」一致：工具栏多列关键字 + 表头勾选筛选 + 排序 */
const rpt_clearAllLplanFilters = () => {
  rpt_filterConditions.value = [{ column: '', keyword: '' }]
  rpt_headerFilterState.value = {}
  rpt_sortRules.value = []
  rpt_filteredDataCache.value = null
  rpt_filteredDataCacheYear.value = null
  rpt_paginatedDataCache.value = {}
  rpt_basicDataPageNum.value = 1
  rpt_partSummaryWeekPageNum.value = 1
  rpt_partSummaryMonthPageNum.value = 1
  rpt_pcbaDataPageNum.value = 1
  rpt_pcbaDataRawPageNum.value = 1
  rpt_bomDataPageNum.value = 1
  rpt_bomReportPageNum.value = 1
  ElMessage.success('已清除所有筛选')
}

/** 按当前年份重新拉取数据（与需求计划「查询」一致） */
const rpt_handleQueryClick = async () => {
  const year = rpt_queryYear.value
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
    rpt_basicDataPageNum.value = 1
    rpt_partSummaryWeekPageNum.value = 1
    rpt_partSummaryMonthPageNum.value = 1
    rpt_pcbaDataPageNum.value = 1
    rpt_pcbaDataRawPageNum.value = 1
    rpt_bomDataPageNum.value = 1
    rpt_bomReportPageNum.value = 1
    await rpt_generateColumns()
    await rpt_loadYearData(year)
    await rpt_loadYearData(String(Number(year) + 1))
    await rpt_loadPCBAData()
    rpt_previousYear.value = year
    await rpt_refreshBOMIfActive()
    ElMessage.success('查询完成')
  } catch (e) {
    ElMessage.error('查询失败: ' + (e?.message || '未知错误'))
  } finally {
    loading.close()
  }
}

const rpt_triggerQuery = async () => {
  await rpt_handleQueryClick()
}

const rpt_triggerExport = async () => {
  await rpt_exportCurrentTabData()
}




onMounted(async () => {
  const loading = ElLoading.service({
    lock: true,
    text: '正在初始化，请稍候...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    const now = new Date()
    const currentYear = now.getFullYear()
    
    rpt_queryYear.value = String(currentYear)
    rpt_previousYear.value = String(currentYear) // 初始化时设置previousYear
    
    // 生成固定的表头
    await rpt_generateColumns()
    
    // 加载当前年份的数据
    await rpt_loadYearData(String(currentYear))
    // 加载下一年数据（供 PCBA 投产计划最后两列显示下一年第 1、2 周）
    await rpt_loadYearData(String(currentYear + 1))
    
    // 加载PCBA数据（BOM 改为按需懒加载）
    await rpt_loadPCBAData()
    
    // 设置tab标签页背景色
    rpt_setupTabColors()
    
      loading.close()
  } catch (error) {
    loading.close()
    ElMessage.error('初始化失败')
  }
})
</script>

<style scoped>
.lplan-merged-page { min-height: 100vh; background: #f0f2f5; color: #303133; }
.lplan-merged-header { position: sticky; top: 0; z-index: 30; background: #fff; }
.lplan-merged-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 8px 16px; border-bottom: 1px solid #e4e7ed; box-shadow: 0 2px 4px rgba(0, 0, 0, 0.05); }
.lplan-merged-toolbar-left,.lplan-merged-toolbar-right { display: flex; align-items: center; gap: 8px; }
.toolbar-label { font-size: 13px; color: #606266; font-weight: 500; }
.lplan-merged-tabs { background: #fff; border-bottom: 1px solid #e4e7ed; padding: 0 16px; }
.lplan-merged-content { padding: 0; }
.lplan-merged-body { min-height: calc(100vh - 112px); background: #fff; overflow: hidden; }
.lplan-merged-toolbar-right .export-data-btn { margin-left: 24px; }

:deep(.lplan-merged-tabs .el-tabs__header) { margin: 0; }
:deep(.lplan-merged-tabs .el-tabs__nav) { padding-left: 20px; }
:deep(.lplan-merged-tabs .el-tabs__nav .el-tabs__item:first-child) { padding-left: 0 !important; }
:deep(.lplan-merged-tabs .el-tabs__nav .el-tabs__item:nth-child(2)) { padding-left: 0 !important; }
:deep(.lplan-merged-tabs .el-tabs__item) { height: 36px; font-size: 13px; }
:deep(.lplan-merged-tabs .el-tabs__active-bar) { height: 2px; }
:deep(.lplan-merged-toolbar .el-input__wrapper) { box-shadow: 0 0 0 1px #dcdfe6 inset !important; }

:deep(.lplan-inline-base .top-toolbar),
:deep(.lplan-inline-base .lplan-tabs > .el-tabs__header),
:deep(.lplan-inline-base .filter-sort-wrapper),
:deep(.lplan-inline-report .top-toolbar),
:deep(.lplan-inline-report .lplan-tabs > .el-tabs__header),
:deep(.lplan-inline-report .filter-sort-wrapper) { display: none !important; }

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
  margin-left: 34px; /* 与 toolbar-content gap 16px 合计 = 50px，年份与筛选间隔 50px */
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
}

/* 与 /report 一致：tab 项基础样式 */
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

/* Tab 间距：与 report 一致，首尾用小 padding */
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
  margin-right: 0;
}

.lplan-tabs :deep(.el-tabs__item[aria-controls*="basicData"]) {
  margin-right: 30px;
}
.lplan-tabs :deep(.el-tabs__item[aria-controls*="pcbaData"]) {
  margin-right: 30px;
}
.lplan-tabs :deep(.el-tabs__item[aria-controls*="bomData"]) {
  margin-right: 30px;
}
.lplan-tabs :deep(.el-tabs__item[aria-controls*="reportLink"]) {
  margin-right: 0;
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

/* 报表 tab - 与 /report 的「基础数据」链接一致：浅底、蓝字、悬停下划线 */
.lplan-tabs :deep(.el-tabs__item.tab-report-link),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="reportLink"]) {
  background-color: rgba(0, 0, 0, 0.02) !important;
  color: #409EFF !important;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.05) !important;
  font-weight: 500;
}

.lplan-tabs :deep(.el-tabs__item.tab-report-link:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="reportLink"]:hover) {
  background-color: rgba(0, 0, 0, 0.05) !important;
  color: #66b1ff !important;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08) !important;
  transform: translateY(-1px);
}

.lplan-tabs :deep(.el-tabs__item.tab-report-link:hover span),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="reportLink"]:hover span) {
  text-decoration: underline;
}

.lplan-tabs :deep(.el-tabs__item.tab-report-link.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="reportLink"].is-active) {
  background-color: rgba(0, 0, 0, 0.06) !important;
  color: #409EFF !important;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6) !important;
  font-weight: 500;
  transform: translateY(-2px);
}

/* 基础数据tab - 仅背景色不同 */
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

/* 料号-汇总-周tab - 仅背景色不同 */
.lplan-tabs :deep(.el-tabs__item.tab-part-summary-week),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryWeek"]) {
  background-color: rgba(250, 252, 250, 0.6);
}

.lplan-tabs :deep(.el-tabs__item.tab-part-summary-week:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryWeek"]:hover) {
  background-color: rgba(250, 252, 250, 0.9);
  color: #409EFF;
  transform: translateY(-1px);
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08);
}

.lplan-tabs :deep(.el-tabs__item.tab-part-summary-week.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryWeek"].is-active) {
  background-color: #FAFCFA;
  color: #409EFF;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.6);
  z-index: 1;
  transform: translateY(-2px);
}

/* 料号-汇总-月tab - 仅背景色不同 */
.lplan-tabs :deep(.el-tabs__item.tab-part-summary-month),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryMonth"]) {
  background-color: rgba(252, 250, 253, 0.6);
}

.lplan-tabs :deep(.el-tabs__item.tab-part-summary-month:hover),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryMonth"]:hover) {
  background-color: rgba(252, 250, 253, 0.9);
  color: #409EFF;
  transform: translateY(-1px);
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.08);
}

.lplan-tabs :deep(.el-tabs__item.tab-part-summary-month.is-active),
.lplan-tabs :deep(.el-tabs__item[aria-controls*="partSummaryMonth"].is-active) {
  background-color: #FCFAFD;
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
.lplan-tabs :deep(.el-tab-pane[name="partSummaryWeek"]) {
  background: #FAFCFA;
}

/* 料号-汇总-月 - 非常浅的紫色 */
.lplan-tabs :deep(.el-tab-pane[name="partSummaryMonth"]) {
  background: #FCFAFD;
}

.table-container {
  flex: 1;
  min-height: 0;
  padding: 0 16px 12px 16px;
  overflow: auto;
  width: 100%;
  display: flex;
  flex-direction: column;
}

/* 基础数据表格容器背景 */
.table-container[data-tab="basicData"] {
  background-color: #F8FAFC;
}

/* PCBA项目基础数据表格容器背景 */
.table-container[data-tab="pcbaData"] {
  background-color: #FAFCFF;
}

/* BOM清单基础数据表格容器背景 */
.table-container[data-tab="bomData"] {
  background-color: #FFFCFA;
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

/* PCBA 一级表头 MFG / RD（PCBA项目基础数据、报表多级表头） */
:deep(.el-table th.pcba-group-header) {
  background: #e8eef2 !important;
  background-color: #e8eef2 !important;
  font-weight: 600;
  color: #303133;
  padding: 2px 8px !important;
}
:deep(.el-table th.pcba-group-header .cell) {
  padding: 0 2px !important;
  line-height: 1.3 !important;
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

:deep(.el-table .el-table__cell .cell) {
  height: 24px !important;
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
  height: 24px !important;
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

/* PCBA项目基础数据分页栏 */
.pagination-container[data-tab="pcbaData"] {
  background-color: #FAFCFF !important;
}

/* BOM清单基础数据分页栏 */
.pagination-container[data-tab="bomData"] {
  background-color: #FFFCFA !important;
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

.dialog-title-with-buttons {
  display: flex;
  align-items: center;
  gap: 40px;
  flex-shrink: 0;
}

.dialog-header-buttons {
  display: flex;
  align-items: center;
  gap: 0;
  flex-shrink: 0;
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

.dialog-header-custom .row-count {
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

.import-bom-progress {
  width: 100%;
}
.import-bom-progress-text {
  margin-top: 8px;
  font-size: 13px;
  color: #606266;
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
  padding: 2px 6px;
  text-align: center;
  font-weight: 600;
  color: #303133;
  position: relative;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  height: 26px !important;
  line-height: 20px !important;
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

/* 导入PCBA弹窗一级表头 MFG / RD */
.excel-table th.group-header {
  background: #e8eef2;
  font-weight: 600;
  color: #303133;
  padding: 2px 6px;
  height: 26px !important;
  line-height: 20px !important;
}

.excel-table thead th:first-child {
  border-left: 0.5px solid #D0D7E5;
}

.excel-table thead tr:first-child th {
  border-top: 0.5px solid #D0D7E5;
}

.excel-table thead tr {
  height: 26px !important;
  max-height: 26px !important;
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
  background: #e6f7ff !important;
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

.excel-col-resizer {
  position: absolute;
  top: 0;
  right: 0;
  width: 8px;
  height: 100%;
  cursor: col-resize;
  user-select: none;
  z-index: 3;
}

.excel-col-resizer::after {
  content: '';
  position: absolute;
  right: 2px;
  top: 20%;
  height: 60%;
  border-right: 1px solid #b9c2d0;
  opacity: 0.8;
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

/* ===== LplanMerged 一比一贴近 DemandPlan（强覆盖）===== */
.lplan-merged-page {
  background: #f0f2f5 !important;
  font-family: 'Microsoft YaHei', Arial, sans-serif !important;
}
.lplan-merged-header {
  background: #fff !important;
  border-bottom: 1px solid #e4e7ed !important;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.05) !important;
}
.lplan-merged-toolbar {
  padding: 8px 16px !important;
  background: #fff !important;
  border: 0 !important;
  border-bottom: 1px solid #e4e7ed !important;
  box-shadow: none !important;
  margin-bottom: 0 !important;
}
.lplan-merged-tabs {
  padding: 0 16px !important;
  background: #fff !important;
  border: 0 !important;
  border-bottom: 1px solid #e4e7ed !important;
}
.lplan-merged-content {
  padding: 0 !important;
}
.lplan-merged-body {
  border: 0 !important;
  border-radius: 0 !important;
  background: #fff !important;
}

:deep(.lplan-merged-tabs .el-tabs__header) {
  margin: 0 !important;
}
:deep(.lplan-merged-tabs .el-tabs__nav-wrap::after) {
  display: none !important;
}
:deep(.lplan-merged-tabs .el-tabs__nav) {
  padding-left: 20px !important;
}
:deep(.lplan-merged-tabs .el-tabs__item:first-child),
:deep(.lplan-merged-tabs .el-tabs__item:nth-child(2)) {
  padding-left: 0 !important;
}
:deep(.lplan-merged-tabs .el-tabs__item) {
  height: 34px !important;
  line-height: 34px !important;
  font-size: 13px !important;
  color: #606266 !important;
}
:deep(.lplan-merged-tabs .el-tabs__item.is-active) {
  color: #409eff !important;
  font-weight: 600 !important;
}
:deep(.lplan-merged-tabs .el-tabs__active-bar) {
  height: 2px !important;
  background: #409eff !important;
}

:deep(.lplan-merged-toolbar .el-input__wrapper) {
  box-shadow: 0 0 0 1px #dcdfe6 inset !important;
  border-radius: 2px !important;
}
:deep(.lplan-merged-toolbar .el-button) {
  min-height: 26px !important;
  font-size: 12px !important;
  border-radius: 3px !important;
}

/* 表格视觉对齐 demandPlan（含 el-table） */
:deep(.lplan-merged-body .el-table) {
  --el-table-border-color: #d0d7e5 !important;
  --el-table-header-bg-color: #e8eaed !important;
  --el-table-row-hover-bg-color: #f5f7fa !important;
  font-size: 12px !important;
  color: #303133 !important;
}
:deep(.lplan-merged-body .el-table th.el-table__cell) {
  background: #e8eaed !important;
  border-right: 0.5px solid #d0d7e5 !important;
  border-bottom: 0.5px solid #d0d7e5 !important;
  color: #303133 !important;
  font-weight: 600 !important;
  height: 26px !important;
  padding: 2px 0 !important;
}
:deep(.lplan-merged-body .el-table td.el-table__cell) {
  border-right: 0.5px solid #d0d7e5 !important;
  border-bottom: 0.5px solid #d0d7e5 !important;
  height: 26px !important;
  padding: 0 !important;
}
:deep(.lplan-merged-body .el-table .cell) {
  line-height: 20px !important;
  padding: 0 6px !important;
}
:deep(.lplan-merged-body .el-pagination) {
  padding: 8px 12px !important;
  border-top: 1px solid #e4e7ed !important;
  background: #fff !important;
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
.bottom-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 10px;
  border-top: 1px solid #e4e7ed;
  background: #fff;
}
.bottom-bar-left {
  display: flex;
  align-items: center;
  gap: 8px;
}
.bottom-bar .pagination-container.detail-pagination-right {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
  justify-content: flex-end;
}
.pagination-total-text {
  font-size: 12px;
  color: #606266;
  white-space: nowrap;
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
.change-data-selection-status__sep {
  color: #c0c4cc;
  user-select: none;
}

.detail-note-entry-btn {
  height: 24px;
  padding: 0 11px;
  background: #409eff;
  border-color: #409eff;
  color: #fff;
  font-weight: 600;
}

.detail-note-marker {
  position: absolute;
  right: 0;
  top: 0;
  width: 0;
  height: 0;
  border-top: 7px solid #f56c6c;
  border-left: 7px solid transparent;
  z-index: 2;
  pointer-events: none;
}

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
}

/* 全局压紧：行高/内边距归零 */
:deep(.lplan-merged-body .el-table th.el-table__cell),
:deep(.lplan-merged-body .el-table td.el-table__cell) {
  padding: 0 !important;
}
:deep(.lplan-merged-body .el-table .cell) {
  padding: 0 !important;
  line-height: 18px !important;
}
:deep(.lplan-merged-body .el-table__row),
:deep(.lplan-merged-body .el-table__body tr),
:deep(.lplan-merged-body .el-table__header tr) {
  height: 20px !important;
}
.excel-table th,
.excel-table td,
.excel-table .cell-content,
.excel-table .cell-input {
  padding: 0 !important;
}
.excel-table tr {
  height: 20px !important;
  max-height: 20px !important;
}

.excel-table th.expired-week-header {
  background: #8e939b !important;
  color: #ffffff !important;
}
</style>
