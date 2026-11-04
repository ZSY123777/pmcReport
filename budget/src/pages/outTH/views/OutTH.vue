<template>
  <FileVaultAuthShell
    class="out-th-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="外发泰国-台账"
    login-title="物料组管理中心登录"
    :show-register="false"
    :show-header="showLocalOutThHeader"
    :show-audit="false"
    :show-page-admin-grant="false"
    :show-permission="false"
    @ready="onAuthReady"
    @logout="onAuthLogout">
    <template #header-leading>
      <button
        v-if="authenticated && showLocalOutThHeader"
        type="button"
        class="out-th-header-guide-btn"
        title="操作说明书"
        @click="openGuide('g-life')">
        操作说明书
      </button>
    </template>
    <template #header-extra>
      <div v-if="authenticated && showLocalOutThHeader" class="out-th-header-status-center">
        <OutThStatusBoard
          :cards="statusBoardCards"
          :active-key="statusBoardActiveKey"
          :in-header="false"
          @card-click="onStatusBoardClick"
        />
      </div>
    </template>
    <div class="out-th-root">
    <div class="out-th-layout">
    <aside v-if="authenticated" class="out-th-side">
      <div class="out-th-side-nav">
        <el-menu
          ref="sideMenuRef"
          :key="sideMenuKey"
          :default-openeds="sideMenuDefaultOpeneds"
          :default-active="sideNavActive"
          class="out-th-side-menu"
          @close="onSideMenuClose"
          @select="onSideNavSelect">
          <el-sub-menu v-if="canCreateMaterial || canExtendedEntry" index="edit">
            <template #title>
              <span>编辑</span>
            </template>
            <el-menu-item v-if="canCreateMaterial" index="addMaterial" data-guide="addMaterial">
              <el-icon><Plus /></el-icon>
              <span class="out-th-side-item-text">新增物料</span>
            </el-menu-item>
            <el-menu-item v-if="canExtendedEntry" index="extendedEntry" data-guide="extendedEntry">
              <el-icon><Document /></el-icon>
              <span class="out-th-side-item-text">扩展录入</span>
            </el-menu-item>
          </el-sub-menu>
          <el-sub-menu index="query">
            <template #title>
              <span>物料操作</span>
            </template>
            <el-menu-item index="form" data-guide="navForm">
              <el-icon><Document /></el-icon>
              <span class="out-th-side-item-text">表单</span>
              <span class="out-th-side-badge out-th-side-badge-count">{{ sideFormBadgeText }}</span>
            </el-menu-item>
            <el-menu-item index="detail">
              <el-icon><List /></el-icon>
              <span class="out-th-side-item-text">物料列表</span>
            </el-menu-item>
            <el-menu-item v-if="canAccessTodo" index="todo">
              <el-icon><CircleCheck /></el-icon>
              <span class="out-th-side-item-text">重点待办</span>
              <span v-if="sideTodoBadgeCount > 0" class="out-th-side-badge">{{ sideTodoBadgeCount > 99 ? '99+' : sideTodoBadgeCount }}</span>
            </el-menu-item>
            <el-menu-item index="formClosed">
              <el-icon><CircleCheck /></el-icon>
              <span class="out-th-side-item-text">已完结表单</span>
            </el-menu-item>
            <el-menu-item index="detailClosed">
              <el-icon><CircleCheck /></el-icon>
              <span class="out-th-side-item-text">已完结物料列表</span>
            </el-menu-item>
          </el-sub-menu>
          <el-sub-menu v-if="canExport || canAccessFiles" index="extend">
            <template #title>
              <span>扩展</span>
            </template>
            <el-menu-item v-if="canExport" index="export">
              <el-icon><Download /></el-icon>
              <span class="out-th-side-item-text">导出</span>
            </el-menu-item>
            <el-menu-item index="files" v-if="canAccessFiles">
              <el-icon><FolderOpened /></el-icon>
              <span class="out-th-side-item-text">文件记录</span>
            </el-menu-item>
          </el-sub-menu>
          <el-sub-menu v-if="canViewBlocked || canViewCustoms || canViewWarehouse || canGrantRoles" index="config">
            <template #title>
              <span>配置</span>
            </template>
            <el-menu-item v-if="canViewBlocked" index="blocked">
              <el-icon><CircleClose /></el-icon>
              <span class="out-th-side-item-text">暂时无法出口</span>
            </el-menu-item>
            <el-menu-item v-if="canViewCustoms" index="customs" data-guide="customs">
              <el-icon><Document /></el-icon>
              <span class="out-th-side-item-text">报关资料</span>
              <span
                v-if="canSeeCustomsPendingBadge() && customsPendingBadgeCount > 0"
                class="out-th-side-badge"
                title="待物料管理员确认">
                {{ customsPendingBadgeCount > 99 ? '99+' : customsPendingBadgeCount }}
              </span>
            </el-menu-item>
            <el-menu-item v-if="canViewWarehouse" index="warehouseLocation">
              <el-icon><OfficeBuilding /></el-icon>
              <span class="out-th-side-item-text">仓位</span>
            </el-menu-item>
            <el-menu-item index="pageAdmin" v-if="canGrantRoles">
              <el-icon><UserFilled /></el-icon>
              <span class="out-th-side-item-text">权限管控</span>
            </el-menu-item>
          </el-sub-menu>
        </el-menu>
      </div>
      <div class="out-th-side-user">
        <span class="out-th-side-avatar">{{ sideUserInitial }}</span>
        <span class="out-th-side-name" :title="authUsername">{{ authUsername || '未登录' }}</span>
      </div>
    </aside>
    <div class="out-th-main">
    <div class="lplan-container" v-loading="loading" element-loading-text="处理中...">
    <div class="control-panel">
    <div class="top-toolbar">
      <div class="toolbar-content">
        <div class="toolbar-section">
          <span class="label">出苏州日期</span>
          <div class="month-range-dual">
            <el-date-picker
              v-model="monthStart"
              type="date"
              value-format="YYYY-MM-DD"
              format="YYYY/MM/DD"
              placeholder="开始日期"
              :clearable="false"
              :disabled-date="disableStartAfterEnd"
              class="out-th-date-bound"
              @change="onDateBoundChange" />
            <span class="month-range-sep">至</span>
            <el-date-picker
              v-model="monthEnd"
              type="date"
              value-format="YYYY-MM-DD"
              format="YYYY/MM/DD"
              placeholder="结束日期"
              :clearable="false"
              :disabled-date="disableEndBeforeStart"
              class="out-th-date-bound"
              @change="onDateBoundChange" />
          </div>
        </div>
      </div>
    </div>

    <div class="slicer-panel">
      <div class="slicer-panel-left">
      <div class="toolbar-buttons">
          <el-button type="primary" plain class="toolbar-btn" :loading="loading" :disabled="loading" @click="queryData">查询</el-button>
          <el-button
            v-if="activeTab === 'form' || activeTab === 'todo'"
            type="primary"
            plain
            class="toolbar-btn"
            :disabled="!selectedFormRows.length || loading"
            @click="openSelectedFormsMaterialPreview">
            查看{{ selectedFormRows.length ? `（${selectedFormRows.length}）` : '' }}
          </el-button>
          <el-button
            v-if="canAccessTodo && activeTab === 'form'"
            type="primary"
            plain
            class="toolbar-btn"
            data-guide="pushTodo"
            :loading="todoActionSaving"
            :disabled="!selectedFormRows.length || todoActionSaving || loading"
            @click="pushSelectedFormsToTodo">
            加入重点待办
          </el-button>
          <el-button
            v-if="canAccessTodo && activeTab === 'todo'"
            type="primary"
            plain
            class="toolbar-btn"
            :loading="todoActionSaving"
            :disabled="!hasSelectedFormInTodo || todoActionSaving || loading"
            @click="removeSelectedFormsFromTodo">
            取消重点待办
          </el-button>
          <el-button
            v-if="canManageOutTh && activeTab === 'detail'"
            type="primary"
            plain
            class="toolbar-btn"
            data-guide="batchExtended"
            :disabled="!canBatchExtendedEntry"
            @click="openBatchExtendedEntry">
            扩展录入{{ batchExtendedEntryCount ? `（${batchExtendedEntryCount}）` : '' }}
          </el-button>
          <el-button
            v-if="canManageOutTh && activeTab === 'form'"
            type="primary"
            plain
            class="toolbar-btn"
            data-guide="changeStatus"
            @click="openBatchFormStatusDialog">
            更改状态{{ selectedFormRows.length ? `（${selectedFormRows.length}）` : '' }}
          </el-button>
          <el-button
            v-if="canSplitMergeForm && activeTab === 'form'"
            type="primary"
            plain
            class="toolbar-btn"
            data-guide="mergeForm"
            :loading="formMergeSaving"
            @click="openMergeFormsDialog">
            合单{{ selectedFormRows.length >= 2 ? `（${selectedFormRows.length}）` : '' }}
          </el-button>
          <el-button
            v-if="canSplitMergeForm && activeTab === 'form'"
            type="primary"
            plain
            class="toolbar-btn"
            data-guide="splitForm"
            :loading="formSplitSaving"
            @click="openSplitForSelectedForm">
            拆单
          </el-button>
          <el-button
            type="primary"
            plain
            class="toolbar-btn"
            @click="openOpHistoryDialog">
            操作记录
          </el-button>
      </div>
      </div>
      <div class="out-th-schedule-hint">
        <p>（仓库外发TH需求每周<span class="is-time">二/四/六 14:00</span>前提供物料清单-PMC，后面填写延迟下一趟调）</p>
        <p>（仓库泰国外发出厂时间：每周<span class="is-time">一/三/五</span>）</p>
      </div>
      <div v-if="currentSlicerFields.length || showFormNoFilter || showWarehouseFilter || showModelFilter" class="slicer-panel-right">
        <span class="slicer-panel-label">筛选</span>
        <div class="slicer-panel-groups">
          <div v-if="showFormNoFilter" class="slicer-group slicer-group-formno">
            <div class="slicer-header">
              <span class="slicer-title">单号</span>
              <span
                v-if="formNoKeyword.trim()"
                class="slicer-clear-icon"
                title="清除"
                @click.stop="formNoKeyword = ''">✕</span>
            </div>
            <el-input
              v-model="formNoKeyword"
              clearable
              size="small"
              class="formno-filter-input"
              placeholder="模糊匹配表单号"
              @clear="formNoKeyword = ''" />
          </div>
          <div v-if="showWarehouseFilter" class="slicer-group slicer-group-formno">
            <div class="slicer-header">
              <span class="slicer-title">仓位</span>
              <span
                v-if="warehouseFilterKeyword.trim()"
                class="slicer-clear-icon"
                title="清除"
                @click.stop="warehouseFilterKeyword = ''">✕</span>
            </div>
            <el-input
              v-model="warehouseFilterKeyword"
              clearable
              size="small"
              class="formno-filter-input"
              placeholder="模糊匹配仓位"
              @clear="warehouseFilterKeyword = ''" />
          </div>
          <div v-if="showModelFilter" class="slicer-group slicer-group-formno">
            <div class="slicer-header">
              <span class="slicer-title">料号</span>
              <span
                v-if="modelKeyword.trim()"
                class="slicer-clear-icon"
                title="清除"
                @click.stop="clearModelKeywordFilter">✕</span>
            </div>
            <el-input
              v-model="modelKeywordInput"
              clearable
              size="small"
              class="formno-filter-input"
              type="textarea"
              :autosize="{ minRows: 1, maxRows: 4 }"
              placeholder="多料号：每行一个或逗号分隔；Enter 或点查询"
              @keydown.enter.exact.prevent="applyModelKeywordFilter()"
              @clear="clearModelKeywordFilter" />
            <el-button size="small" type="primary" plain class="model-filter-query-btn" @click="applyModelKeywordFilter()">查询</el-button>
          </div>
          <div
            v-for="field in currentSlicerFields"
            :key="field.key"
            class="slicer-group"
            :class="{ 'slicer-active': isSlicerActive(field.key), 'slicer-group-status': field.key === 'status' }">
            <div class="slicer-header">
              <span class="slicer-title">{{ field.label }}</span>
              <span class="slicer-header-icons">
                <span
                  v-if="isSlicerActive(field.key)"
                  class="slicer-clear-icon"
                  title="清除筛选"
                  @click.stop="clearSlicer(field.key)">✕</span>
                <span
                  class="slicer-icon slicer-icon-action"
                  title="全选"
                  @click.stop="selectAllSlicer(field.key)">≡</span>
              </span>
            </div>
            <div
              class="slicer-items"
              :class="getSlicerOptionCols(slicerOptions[field.key]) >= 2 ? 'is-cols-2' : 'is-cols-1'"
              :style="{ 'grid-template-columns': `repeat(${getSlicerOptionCols(slicerOptions[field.key])}, minmax(0, 1fr))` }">
              <button
                v-for="opt in (slicerOptions[field.key] || [])"
                :key="opt"
                class="slicer-btn"
                :class="{
                  active: !isSlicerActive(field.key) || slicerSelections[field.key].has(opt)
                }"
                :title="opt"
                @click="toggleSlicerItem(field.key, opt)">
                {{ opt }}
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
    </div>

    <div class="ledger-card">
      <div class="out-th-main-panels">
      <div v-show="activeTab === 'form' || activeTab === 'formClosed' || activeTab === 'todo'" ref="formTableContainerRef" class="table-container list-table-panel">
        <div ref="formTableWrapRef" class="table-body-wrap">
        <el-table
          ref="formTableRef"
          :data="pagedFormRows"
          class="out-th-table demand-plan-like-table table-detail-data table-list ledger-table form-ledger-table"
          border
          :height="outThTableHeight"
          :fit="false"
          scrollbar-always-on
          table-layout="fixed"
          style="width: 100%"
          :show-overflow-tooltip="true"
          @selection-change="onFormSelectionChange">
          <el-table-column v-if="!isClosedLedgerView" type="selection" width="42" fixed="left" align="center" :resizable="true" />
          <el-table-column v-if="!isClosedLedgerView" label="操作" :width="formRowOpColumnWidth" align="center" class-name="col-row-actions" :show-overflow-tooltip="false" :resizable="true">
            <template #header>
              <span data-guide="formOps">操作</span>
            </template>
            <template #default="{ row }">
              <div class="row-op-actions" @click.stop>
                <button type="button" class="row-op-chip is-blue" @click="onFormActionCommand('view', row)">详情</button>
                <button v-if="canOperateForm(row)" type="button" class="row-op-chip is-green" @click="onFormActionCommand('edit', row)">编辑</button>
                <button
                  v-if="canShareForm(row)"
                  type="button"
                  class="row-op-chip is-blue"
                  @click="openFormShareDialog(row)">
                  分享
                </button>
                <button
                  v-if="canManageOutTh && normalizeOutThStatus(row.status) !== '结案'"
                  type="button"
                  class="row-op-chip is-blue"
                  @click="onFormActionCommand('handle', row)">
                  改状态
                </button>
                <button
                  v-if="canAccessTodo && !row.inTodo && normalizeOutThStatus(row.status) !== '结案'"
                  type="button"
                  class="row-op-chip is-pink"
                  @click="onFormActionCommand('pushTodo', row)">
                  加入待办
                </button>
                <button
                  v-if="canAccessTodo && row.inTodo"
                  type="button"
                  class="row-op-chip is-muted"
                  @click="onFormActionCommand('removeTodo', row)">
                  取消待办
                </button>
                <button
                  v-if="canSplitForm(row) && Number(row.lineCount) > 1"
                  type="button"
                  class="row-op-chip is-blue"
                  @click="onFormActionCommand('split', row)">
                  拆单
                </button>
                <button
                  v-if="canDeleteForm(row)"
                  type="button"
                  class="row-op-chip is-pink"
                  @click="onFormActionCommand('delete', row)">
                  删除
                </button>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            v-for="col in FORM_TABLE_COLUMNS"
            :key="col.prop"
            :prop="col.prop"
            :label="col.label"
            :width="col.width"
            :align="col.align || undefined"
            :header-align="col.align || undefined"
            :resizable="true"
            :show-overflow-tooltip="col.prop !== 'remark'">
            <template #header>
              <div class="form-th" @click="handleHeaderClickSort('form', col.prop)">
                <span class="form-th-label" :title="col.tip || col.label">{{ col.label }}</span>
                <span class="form-th-tools">
                  <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder('form', col.prop) || 'none'}`">
                    <span class="sort-arrow up">▲</span>
                    <span class="sort-arrow down">▼</span>
                  </span>
                  <el-popover
                    placement="bottom-end"
                    :width="280"
                    trigger="click"
                    :focus-on-show="true"
                    @show="onFormFilterPopoverShow(col.prop)">
                    <template #reference>
                      <span class="excel-th-filter-trigger" :class="{ 'is-active': isFormHeaderFilterActive(col.prop) }" @click.stop>
                        <el-icon><Filter /></el-icon>
                      </span>
                    </template>
                    <div class="detail-header-filter-panel" @mousedown.stop>
                      <el-input
                        v-model="formFilterSearch"
                        size="small"
                        clearable
                        placeholder="搜索值"
                        class="detail-header-filter-search" />
                      <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                        <el-button
                          size="small"
                          :type="isFormFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                          :link="!isFormFilterDraftAllSelected(col.prop)"
                          @mousedown.prevent
                          @click.stop.prevent="toggleFormFilterDraft(col.prop)">
                          全选
                        </el-button>
                      </div>
                      <div class="detail-header-filter-list">
                        <el-checkbox-group v-model="formFilterDraftAsArray" @change="onFormHeaderCheckboxChange(col.prop)">
                          <div v-for="opt in formFilterVisibleOptions" :key="String(opt)" class="detail-header-filter-row">
                            <el-checkbox :label="opt">{{ displayFilterKey(opt) }}</el-checkbox>
                          </div>
                        </el-checkbox-group>
                      </div>
                    </div>
                  </el-popover>
                </span>
              </div>
            </template>
            <template #default="{ row }">
              <div v-if="col.prop === 'status'" class="status-cell" @click.stop>
                <el-dropdown
                  v-if="canManageOutTh && !isClosedLedgerView && getStatusStepOptions(row.status).length"
                  trigger="click"
                  @command="(cmd) => onFormStatusPick(row, cmd)">
                  <span
                    class="status-label is-clickable"
                    :class="`status-label-${statusBtnModifier(row.status)}`"
                    :title="formStatusHint(row.status) || '点击变更状态'">
                    <span>{{ normalizeOutThStatus(row.status) }}</span>
                    <el-icon class="status-label-caret"><ArrowDown /></el-icon>
                  </span>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item
                        v-for="opt in getStatusStepOptions(row.status)"
                        :key="opt.value"
                        :command="opt.value"
                        :disabled="opt.disabled">
                        {{ opt.label }}
                      </el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
                <span
                  v-else
                  class="status-label"
                  :class="`status-label-${statusBtnModifier(row.status)}`"
                  :title="formStatusHint(row.status)">
                  {{ normalizeOutThStatus(row.status) }}
                </span>
              </div>
              <button
                v-else-if="col.prop === 'formNo'"
                type="button"
                class="form-no-link"
                :class="{ 'is-empty': !String(row.formNo || '').trim() }"
                :title="row.formNo ? '查看该单物料明细' : ''"
                :disabled="!String(row.formNo || '').trim()"
                @click.stop="openFormMaterialPreview(row.formNo)">
                {{ row.formNo || '—' }}
                <span v-if="row.sharedToMe" class="form-share-badge">分享给我</span>
              </button>
              <span
                v-else-if="col.prop === 'customsSummary'"
                class="form-customs-flag"
                :class="`is-${customsSummaryTone(row.customsSummary)}`">
                {{ row.customsSummary || '全无' }}
              </span>
              <div v-else-if="col.prop === 'urgencyLevel'" class="urgency-cell">
                <span
                  class="urgency-label is-vivid-red"
                  :class="`urgency-label-${urgencyBtnModifier(row.urgencyLevel || '一般')}`">
                  {{ normalizeUrgencyLevel(row.urgencyLevel) || '一般' }}
                </span>
              </div>
              <span v-else-if="col.prop === 'inTodo'" class="form-todo-flag is-vivid-red" :class="{ 'is-on': row.inTodo }">
                {{ row.inTodo ? '是' : '—' }}
              </span>
              <span
                v-else-if="col.prop === 'actualSuzhouDate'"
                :title="row.actualSuzhouDateFromMaterial ? '取自物料首行' : '暂无物料日期'">
                {{ row[col.prop] || '—' }}
              </span>
              <span v-else-if="isOutThDateTimeColumn(col.prop)">
                {{ formatOutThDateTime(row[col.prop]) || '—' }}
              </span>
              <div
                v-else-if="col.prop === 'remark'"
                class="form-admin-remark"
                @mousedown.stop
                @mouseup.stop
                @click.stop>
                <el-input
                  v-if="canManageOutTh && formRemarkEditingId === row.id"
                  v-model="formRemarkDraft"
                  class="form-admin-remark-input"
                  size="small"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 3 }"
                  maxlength="2000"
                  placeholder="表单备注"
                  @mousedown.stop
                  @mouseup.stop
                  @click.stop
                  @blur="commitFormRemark(row)"
                  @keydown.enter.exact.prevent="commitFormRemark(row)" />
                <button
                  v-else-if="canManageOutTh"
                  type="button"
                  class="form-admin-remark-btn"
                  :title="row.remark || '填写表单备注'"
                  @click="beginFormRemarkEdit(row)">
                  {{ row.remark || '填写表单备注' }}
                </button>
                <span v-else class="form-admin-remark-text">{{ row.remark || '—' }}</span>
              </div>
              <span v-else>{{ row[col.prop] || '—' }}</span>
            </template>
          </el-table-column>
        </el-table>
        </div>
        <div ref="formPaginationRef" class="table-pagination pagination-container">
          <el-pagination v-model:current-page="formPage.pageNum" v-model:page-size="formPage.pageSize" :page-sizes="[20, 50, 100]" :layout="tablePaginationLayout" :total="finalFormRows.length" />
        </div>
      </div>
      <div v-show="activeTab === 'detail' || activeTab === 'detailClosed'" ref="detailTableContainerRef" class="table-container list-table-panel">
        <div ref="detailTableWrapRef" class="table-body-wrap">
        <el-table
          ref="detailTableRef"
          :data="pagedDetailRows"
          class="out-th-table demand-plan-like-table table-detail-data table-list ledger-table is-row-clickable"
          border
          :height="outThTableHeight"
          :fit="false"
          scrollbar-always-on
          table-layout="fixed"
          style="width: 100%"
          :show-overflow-tooltip="true"
          @row-click="(row, column) => onLedgerRowClick(row, column, 'detail')"
          @selection-change="onDetailSelectionChange">
          <el-table-column
            v-if="!isClosedLedgerView"
            type="selection"
            width="42"
            fixed="left"
            align="center"
            :resizable="true"
            :selectable="isDetailRowSelectable" />
          <el-table-column
            v-if="!isClosedLedgerView"
            label="操作"
            :width="detailRowOpColumnWidth"
            align="center"
            class-name="col-row-actions"
            :show-overflow-tooltip="false"
            :resizable="true">
            <template #default="{ row }">
              <div class="row-op-actions" @click.stop>
                <button type="button" class="row-op-chip is-blue" @click="onRowActionCommand('view', row, 'detail')">详情</button>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            v-for="(col, colIndex) in DETAIL_COLUMNS"
            :key="col.prop"
            :prop="col.prop"
            :width="getDetailListColumnWidth(col)"
            :resizable="true"
            show-overflow-tooltip>
            <template #header>
              <div class="excel-th-with-filter detail-col-header" @click="handleHeaderClickSort('detail', col.prop)">
                <span class="excel-th-label detail-col-header-label">
                  {{ col.label }}
                  <el-tooltip v-if="col.tip" :content="col.tip" placement="top" effect="light" :show-after="200">
                    <el-icon class="col-header-info" @click.stop><InfoFilled /></el-icon>
                  </el-tooltip>
                </span>
                <span class="detail-col-header-tools">
                  <span class="detail-col-sort-marker" :class="`is-${getHeaderSortOrder('detail', col.prop) || 'none'}`">
                    <span class="sort-arrow up">▲</span>
                    <span class="sort-arrow down">▼</span>
                  </span>
                  <el-popover
                    placement="bottom-end"
                    :width="280"
                    trigger="click"
                    :focus-on-show="true"
                    @show="onDetailFilterPopoverShow(col.prop)">
                    <template #reference>
                      <span class="excel-th-filter-trigger" :class="{ 'is-active': isDetailHeaderFilterActive(col.prop) }" @click.stop>
                        <el-icon><Filter /></el-icon>
                      </span>
                    </template>
                    <div class="detail-header-filter-panel" @mousedown.stop>
                      <el-input
                        v-model="detailFilterSearch"
                        size="small"
                        clearable
                        placeholder="搜索值"
                        class="detail-header-filter-search" />
                      <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
                        <el-button
                          size="small"
                          :type="isDetailFilterDraftAllSelected(col.prop) ? 'success' : 'default'"
                          :link="!isDetailFilterDraftAllSelected(col.prop)"
                          @mousedown.prevent
                          @click.stop.prevent="toggleDetailFilterDraft(col.prop)">
                          全选
                        </el-button>
                      </div>
                      <div class="detail-header-filter-list">
                        <el-checkbox-group v-model="detailFilterDraftAsArray" @change="onDetailHeaderCheckboxChange(col.prop)">
                          <div v-for="opt in detailFilterVisibleOptions" :key="String(opt)" class="detail-header-filter-row">
                            <el-checkbox :label="opt">{{ displayFilterKey(opt) }}</el-checkbox>
                          </div>
                        </el-checkbox-group>
                      </div>
                    </div>
                  </el-popover>
                </span>
              </div>
            </template>
            <template #default="{ row, $index }">
              <span
                class="ledger-copy-cell"
                :data-ledger-row="$index"
                :data-ledger-col="colIndex"
                :class="{ 'is-selected': isDetailLedgerCopyCellSelected($index, colIndex) }"
                @mousedown.stop.prevent="onDetailLedgerCopyMouseDown($event, $index, colIndex)"
                @mouseenter="onDetailLedgerCopyMouseEnter($index, colIndex)"
                @click.stop
                @dblclick.stop="openDetailDrawer(row, 'detail')">
                <div v-if="col.prop === 'status'" class="status-cell">
                  <span class="status-label" :class="`status-label-${statusBtnModifier(row.status)}`">
                    {{ normalizeOutThStatus(row.status) }}
                  </span>
                </div>
                <template v-else-if="col.prop === 'formNo'">{{ row.formNo || '—' }}</template>
                <template v-else-if="col.prop === 'model'">{{ row.model || '—' }}</template>
                <div v-else-if="col.prop === 'urgencyLevel'" class="urgency-cell">
                  <span
                    class="urgency-label"
                    :class="`urgency-label-${urgencyBtnModifier(row.urgencyLevel || '一般')}`">
                    {{ normalizeUrgencyLevel(row.urgencyLevel) || '一般' }}
                  </span>
                </div>
                <span
                  v-else-if="col.prop === 'warehouseLocation'"
                  :class="{ 'warehouse-alert-9036': isAlertWarehouse9036(row) }">
                  {{ formatWarehouseLocationDisplay(row) || '—' }}
                </span>
                <span
                  v-else-if="isOutThDateColumn(col.prop)"
                  class="out-th-date-cell"
                  :class="{ 'is-invalid': isInvalidOutThDate(row[col.prop]) }"
                  :title="outThDateTitle(row[col.prop])">
                  {{ displayOutThDate(row[col.prop]) }}
                </span>
                <template v-else>{{ row[col.prop] }}</template>
              </span>
            </template>
          </el-table-column>
        </el-table>
        </div>
        <div ref="detailPaginationRef" class="table-pagination pagination-container">
          <el-pagination
            v-model:current-page="detailPage.pageNum"
            v-model:page-size="detailPage.pageSize"
            :layout="tablePaginationLayout"
            :page-sizes="[20, 50, 100, 200]"
            :total="finalDetailRows.length" />
        </div>
      </div>
    </div>
    </div>

    <FormEditorDialog
      v-model="formEditorVisible"
      :mode="formEditorMode"
      :saving="formEditorSaving"
      :can-manage="canManageOutTh"
      :can-edit="formEditorCanEdit"
      :initial-form="formEditorInitial"
      :line-columns="FORM_LINE_COLUMNS"
      :urgency-options="OUT_TH_URGENCY_OPTIONS"
      :normalize-status="normalizeOutThStatus"
      :status-modifier="statusBtnModifier"
      :try-normalize-date="tryNormalizeOutThDate"
      :sync-customs="syncFillRowCustomsInfo"
      @save="onFormEditorSave"
      @change-status="onFormEditorChangeStatus"
      @switch-edit="formEditorMode = 'edit'"
      @closed="onFormEditorClosed" />

    <FormDrawer
      v-model="formDrawerVisible"
      :form="formDrawerForm"
      :logs="formDrawerLogs"
      :logs-loading="formDrawerLogsLoading"
      :op-logs="formDrawerOpLogs"
      :op-logs-loading="formDrawerOpLogsLoading"
      :form-no-trace="formDrawerNoTrace"
      :form-no-trace-loading="formDrawerNoTraceLoading"
      :normalize-status="normalizeOutThStatus" />

    <FormSplitDialog
      v-model="formSplitVisible"
      :form="formSplitForm"
      :saving="formSplitSaving"
      @confirm="onFormSplitConfirm" />

    <FormMaterialPreviewDialog
      v-model="formMaterialPreviewVisible"
      :form-nos="formMaterialPreviewFormNos"
      :rows="formMaterialPreviewRows"
      :columns="DETAIL_COLUMNS"
      :normalize-status="normalizeOutThStatus"
      :status-modifier="statusBtnModifier"
      :normalize-urgency="normalizeUrgencyLevel"
      :urgency-modifier="urgencyBtnModifier"
      :format-warehouse="formatWarehouseLocationDisplay"
      :is-alert9036="isAlertWarehouse9036"
      :is-date-column="isOutThDateColumn"
      :display-date="displayOutThDate"
      :is-invalid-date="isInvalidOutThDate"
      :date-title="outThDateTitle"
      :column-width="getDetailListColumnWidth"
      :format-cell-for-copy="formatDetailLedgerCellForCopy" />

    <FormMergeDialog
      v-model="formMergeVisible"
      :forms="formMergeForms"
      :saving="formMergeSaving"
      @confirm="onFormMergeConfirm" />

    <ImportExcelDialog
      ref="importExcelDialogRef"
      v-model="importDialogVisible"
      :title="importDialogMeta.title"
      :hint="importDialogMeta.hint"
      :columns="importDialogMeta.columns"
      :template-file-name="importDialogMeta.templateFileName"
      :confirming="importDialogSaving"
      :custom-download="importDialogType === 'extended'"
      :download-button-text="importDialogType === 'extended' ? '选择单号导出' : '下载模板'"
      @download-request="onExtendedImportDownloadRequest"
      @confirm="onImportDialogConfirm" />

    <el-dialog
      v-model="fillDialogVisible"
      :title="fillDialogTitle"
      :width="fillDialogWidth"
      class="fill-dialog"
      top="5vh"
      :close-on-click-modal="false"
      :close-on-press-escape="!fillDialogSaving"
      :show-close="!fillDialogSaving"
      :before-close="onFillDialogBeforeClose"
      @closed="onFillDialogClosed">
      <div class="fill-toolbar">
        <el-button
          v-if="fillDialogMode === 'extended'"
          type="primary"
          class="import-action-btn"
          size="small"
          :disabled="fillDialogSaving"
          @click="openExtendedFormPickForLoad">
          选择单号
        </el-button>
        <el-button
          v-if="fillDialogMode === 'extended'"
          plain
          class="import-action-btn"
          size="small"
          :disabled="fillDialogSaving"
          @click="openExtendedEntryHistoryDialog">
          录入历史
        </el-button>
        <el-button v-if="fillAllowRowMutate" type="primary" plain class="import-action-btn" size="small" :disabled="fillDialogSaving" @click="addFillRow">新增一行</el-button>
        <el-button v-if="fillIsSingleRowCreate" plain class="import-action-btn" size="small" :disabled="fillDialogSaving" @click="openMaterialImportDialog">Excel导入</el-button>
        <el-button
          v-if="fillShowMaterialAutofill"
          type="primary"
          plain
          class="import-action-btn"
          size="small"
          :loading="fillAutofillLoading"
          :disabled="fillDialogSaving || fillAutofillLoading"
          title="按料号取描述/项目；若已填项目号则按项目号取项目名；会覆盖已有内容；Enter 也可触发"
          @click="autofillFillRowsByModel">
          自动获取
        </el-button>
        <el-button v-if="fillDialogMode === 'extended'" plain class="import-action-btn" size="small" :disabled="fillDialogSaving" @click="openExtendedImportDialog">Excel导入</el-button>
        <div v-if="fillDialogMode === 'extended'" class="fill-waybill-banner">
          重点填写：<b>运单号</b>（必填）
        </div>
      </div>
      <div class="excel-editor-container">
        <div
          class="excel-table-wrapper import-flow-green-table-wrap"
          ref="fillTableWrapper"
          :style="fillTableWrapperStyle"
          tabindex="-1"
          @paste="handleFillPaste"
          @keydown="handleFillTableKeyDown">
          <table class="excel-table" cellspacing="0" cellpadding="0">
            <thead>
              <tr>
                <th class="index-header" :style="{ width: fillIndexColW + 'px', minWidth: fillIndexColW + 'px', textAlign: 'center' }">序号</th>
                <th
                  v-if="fillAllowRowMutate"
                  class="action-header"
                  :style="{ width: fillActionColW + 'px', minWidth: fillActionColW + 'px', textAlign: 'center' }">
                  操作
                </th>
                <th
                  v-for="(col, index) in fillColumns"
                  :key="`fill-header-${col.prop}-${index}`"
                  :class="{ 'is-waybill-key': fillDialogMode === 'extended' && col.prop === 'waybillNo' }"
                  :style="{ width: getFillHeaderColWidthPx(col) + 'px', minWidth: getFillHeaderColWidthPx(col) + 'px', maxWidth: getFillHeaderColWidthPx(col) + 'px' }">
                  <div class="excel-th-with-filter">
                    <span class="excel-th-label">
                      <span v-if="col.required" class="fill-required-mark">*</span>
                      {{ col.label }}
                      <span v-if="fillDialogMode === 'extended' && col.prop === 'waybillNo'" class="fill-waybill-tag">必填</span>
                      <el-tooltip v-if="col.tip" :content="col.tip" placement="top" effect="light" :show-after="200">
                        <el-icon class="col-header-info" @click.stop><InfoFilled /></el-icon>
                      </el-tooltip>
                    </span>
                  </div>
                  <span
                    class="excel-col-resizer"
                    title="拖动调整列宽"
                    @mousedown.stop.prevent="startFillColResize(col.prop, $event)"
                    @click.stop.prevent
                  ></span>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, rowIndex) in pagedFillRows" :key="`fill-row-${getFillActualRowIndex(rowIndex)}`">
                <td class="index-cell" style="text-align: center; background-color: #f5f7fa;">{{ getFillActualRowIndex(rowIndex) + 1 }}</td>
                <td v-if="fillAllowRowMutate" class="action-cell">
                  <div class="row-actions">
                    <el-button
                      link
                      type="danger"
                      size="small"
                      @click.stop="removeFillRow(getFillActualRowIndex(rowIndex))"
                      class="action-btn delete-btn">
                      删除
                    </el-button>
                  </div>
                </td>
                <td
                  v-for="(col, colIndex) in fillColumns"
                  :key="`fill-cell-${rowIndex}-${colIndex}`"
                  :data-fill-row="getFillActualRowIndex(rowIndex)"
                  :data-fill-prop="col.prop"
                  :style="{ width: getFillHeaderColWidthPx(col) + 'px', maxWidth: getFillHeaderColWidthPx(col) + 'px' }"
                  :class="{
                    editing: fillEditingCell.rowIndex === getFillActualRowIndex(rowIndex) && fillEditingCell.colIndex === colIndex,
                    selected: fillSelectedCell.rowIndex === getFillActualRowIndex(rowIndex) && fillSelectedCell.colIndex === colIndex,
                    'in-range': isFillCellInSelection(getFillActualRowIndex(rowIndex), colIndex),
                    'is-readonly-key': isFillReadonlyKeyProp(col.prop),
                    'is-waybill-key': fillDialogMode === 'extended' && col.prop === 'waybillNo',
                    'is-waybill-empty': fillDialogMode === 'extended' && col.prop === 'waybillNo' && !String(row.waybillNo || '').trim(),
                    'is-model-flash': fillFlashProp === col.prop && fillFlashRows.has(getFillActualRowIndex(rowIndex))
                  }"
                  :title="isFillDateColumn(col.prop) ? undefined : String(row[col.prop] || '')"
                  @mousedown.left="onFillCellMouseDown($event, getFillActualRowIndex(rowIndex), colIndex, col.prop)"
                  @mouseenter="onFillCellMouseEnter(getFillActualRowIndex(rowIndex), colIndex)"
                  @mouseup.left="onFillCellMouseUp($event, getFillActualRowIndex(rowIndex), colIndex, col.prop)"
                  @click="onFillCellClick($event, getFillActualRowIndex(rowIndex), colIndex, col.prop)"
                  @dblclick="onFillCellDblClick($event, getFillActualRowIndex(rowIndex), colIndex, col.prop)"
                  @keydown="handleFillCellKeyDown($event, getFillActualRowIndex(rowIndex), colIndex)"
                  @paste="handleFillPaste">
                  <div v-if="isFillUrgencyColumn(col.prop)" class="urgency-cell" @click.stop>
                    <el-dropdown trigger="click" @command="(cmd) => onFillUrgencyPick(row, cmd)">
                      <span
                        class="urgency-label is-clickable"
                        :class="`urgency-label-${urgencyBtnModifier(row[col.prop] || '一般')}`"
                        title="点击修改紧急程度">
                        <span>{{ normalizeUrgencyLevel(row[col.prop]) || '一般' }}</span>
                        <el-icon class="status-label-caret"><ArrowDown /></el-icon>
                      </span>
                      <template #dropdown>
                        <el-dropdown-menu>
                          <el-dropdown-item
                            v-for="opt in OUT_TH_URGENCY_OPTIONS"
                            :key="opt"
                            :command="opt"
                            :disabled="normalizeUrgencyLevel(row[col.prop]) === opt || (!normalizeUrgencyLevel(row[col.prop]) && opt === '一般')">
                            {{ opt }}
                          </el-dropdown-item>
                        </el-dropdown-menu>
                      </template>
                    </el-dropdown>
                  </div>
                  <div v-else-if="isFillPoSampleColumn(col.prop)" class="urgency-cell" @click.stop @paste.prevent="handleFillPaste">
                    <el-dropdown trigger="click" @command="(cmd) => onFillPoSamplePick(row, cmd)">
                      <span
                        class="urgency-label is-clickable"
                        :class="`urgency-label-${poSampleLabelModifier(row.poSample)}`"
                        title="只能选 PO 或样品；粘贴同样生效">
                        <span>{{ normalizePoSample(row.poSample) || row.poSample || '请选择' }}</span>
                        <el-icon class="status-label-caret"><ArrowDown /></el-icon>
                      </span>
                      <template #dropdown>
                        <el-dropdown-menu>
                          <el-dropdown-item
                            v-for="opt in PO_SAMPLE_OPTIONS"
                            :key="opt"
                            :command="opt"
                            :disabled="normalizePoSample(row.poSample) === opt">
                            {{ opt }}
                          </el-dropdown-item>
                        </el-dropdown-menu>
                      </template>
                    </el-dropdown>
                  </div>
                  <div
                    v-else-if="isFillWarehouseColumn(col.prop)"
                    class="warehouse-cell"
                    :class="{ 'warehouse-alert-9036': String(row.warehouseLocation || '').trim() === '9036' }"
                    @click.stop
                    @paste.prevent="handleFillPaste">
                    <el-select
                      class="warehouse-select"
                      :model-value="String(row.warehouseLocation || '').trim() || undefined"
                      filterable
                      :filter-method="filterWarehouseSelectOptions"
                      placeholder="输入模糊匹配仓位"
                      size="small"
                      teleported
                      popper-class="out-th-warehouse-select-popper"
                      @visible-change="(v) => onWarehouseSelectVisible(v)"
                      @update:model-value="(v) => onFillWarehousePick(row, v)"
                      @blur="() => onFillWarehouseBlur(row)">
                      <el-option
                        v-for="loc in filteredWarehouseSelectOptions"
                        :key="`${loc.factoryCode}-${loc.sapLocation}`"
                        :label="formatWarehouseOptionLabel(loc)"
                        :value="String(loc.sapLocation || '').trim()" />
                    </el-select>
                  </div>
                  <div
                    v-else-if="isFillReadonlyKeyProp(col.prop)"
                    class="cell-content is-readonly"
                    title="扩展录入中单号、料号不可修改">
                    {{ row[col.prop] || '' }}
                  </div>
                  <div
                    v-else-if="isFillDateColumn(col.prop) && fillEditingCell.rowIndex === getFillActualRowIndex(rowIndex) && fillEditingCell.colIndex === colIndex"
                    class="cell-date-edit"
                    @mousedown.stop="onFillDateCellMouseDown($event, getFillActualRowIndex(rowIndex), colIndex, col.prop)"
                    @click.stop
                  >
                    <el-date-picker
                      class="cell-date-picker cell-date-picker-full"
                      :model-value="fillDatePickerValue(row[col.prop])"
                      type="date"
                      size="small"
                      format="YYYY/MM/DD"
                      value-format="YYYY/MM/DD"
                      placeholder="YYYY/MM/DD"
                      :clearable="false"
                      editable
                      teleported
                      placement="bottom-end"
                      popper-class="out-th-fill-date-popper"
                      @update:model-value="(v) => onFillDatePicked(row, col.prop, v)"
                      @visible-change="onFillDatePickerVisible"
                      @blur="onFillDateBlur(row, col.prop)"
                      @mousedown.stop="onFillDatePickerMouseDown($event, getFillActualRowIndex(rowIndex), colIndex, col.prop)"
                      @click.stop
                    />
                  </div>
                  <div class="cell-content" v-else-if="isFillStatusColumn(col.prop) || isFillCustomsColumn(col.prop) || isFillWarehouseColumn(col.prop) || isFillPoSampleColumn(col.prop) || isFillDateColumn(col.prop) || (fillEditingCell.rowIndex !== getFillActualRowIndex(rowIndex) || fillEditingCell.colIndex !== colIndex)">
                    <el-tag v-if="isFillStatusColumn(col.prop)" size="small" :type="statusTagType(row[col.prop])">
                      {{ row[col.prop] || '待办' }}
                    </el-tag>
                    <el-tag v-else-if="isFillCustomsColumn(col.prop)" size="small" :type="row[col.prop] === '有' ? 'success' : 'info'">
                      {{ row[col.prop] || '无' }}
                    </el-tag>
                    <template v-else-if="isFillDateColumn(col.prop)">{{ displayOutThDate(row[col.prop]) || '—' }}</template>
                    <template v-else>{{ row[col.prop] || '' }}</template>
                  </div>
                  <input
                    v-else
                    ref="fillCellInput"
                    class="cell-input"
                    type="text"
                    v-model="row[col.prop]"
                    @keydown="handleFillInputKeyDown"
                    @blur="stopFillEdit"
                    @keydown.enter.prevent="finishFillCellAndMoveNext(row, col.prop, getFillActualRowIndex(rowIndex), colIndex)"
                    @keydown.tab.prevent="moveToFillNextCell(getFillActualRowIndex(rowIndex), colIndex, false)"
                    @keydown.esc="stopFillEdit"
                    @keydown.arrow-up.prevent="moveToFillCell(getFillActualRowIndex(rowIndex) - 1, colIndex)"
                    @keydown.arrow-down.prevent="moveToFillCell(getFillActualRowIndex(rowIndex) + 1, colIndex)"
                    @dblclick.prevent="onFillInputDblClick"
                    @paste="handleFillPaste" />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="excel-hint">
          <el-icon><InfoFilled /></el-icon>
          <span v-if="fillDialogMode === 'extended'">提示：单号/料号只读定位；仓位可输入模糊匹配或下拉（仅启用的 SAP 库存地点）；<b class="fill-waybill-em">运单号、版本、PO&样品必填</b>（PO&样品只能选「PO」或「样品」）；出苏州/到厂日期按行保存；其余空字段本次不改。通过「选择单号」或「Excel 导入（先选单号导出）」载入，不可手工增删行。复制/粘贴/撤销不额外受限。保存后符合条件的单据会自动转为已外发。</span>
          <span v-else-if="fillDialogMode === 'formEdit'">提示：按新增物料规则编辑明细；待办可增删行；仓位可模糊匹配或下拉选择；报关由料号清单自动关联。Ctrl+Z 撤销，Ctrl+X/C/V 剪切/复制/粘贴。</span>
          <span v-else-if="fillIsSingleRowEdit">提示：编辑物料行；状态只能在表单上改。</span>
          <span v-else-if="fillIsSingleRowCreate">
            提示：支持 Excel 多行粘贴；Shift+拖选；带 * 为必填；报关由料号清单自动关联；表头可拖拽调列宽；Ctrl+Z 撤销；可点「自动获取」或按 Enter：料号+项目号→描述+项目；仅料号→项目/项目号/描述（覆盖已有内容）。版本须在物料库同料号 Rev 中。保存后自动生成单号（同一批物料同一张表单）。
          </span>
          <span v-else>提示：带 * 为必填；Shift+拖选多格；Ctrl+Z 撤销，Ctrl+X/C/V 剪切/复制/粘贴；报关资料不可手改。</span>
        </div>
      </div>
      <div
        v-if="!fillIsSingleRowEdit && fillRows.length > fillPageSize"
        class="pagination-container"
        style="margin-top: 12px; display: flex; justify-content: center; padding: 0 20px;">
        <el-pagination
          v-model:current-page="fillPageNum"
          v-model:page-size="fillPageSize"
          :page-sizes="[20, 50, 100, 300, 500]"
          :total="fillRows.length"
          layout="total, sizes, prev, pager, next, jumper">
        </el-pagination>
      </div>
      <template #footer>
        <el-button class="dialog-btn-cancel" :disabled="fillDialogSaving" @click="fillDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          class="dialog-btn-primary"
          :loading="fillDialogSaving"
          :disabled="fillDialogSaving"
          @click="saveFillDialogData">
          {{ fillDialogSaveLabel }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 自动获取缺料号：箭头 + 文字指向料号格 -->
    <Teleport to="body">
      <div
        v-if="fillModelGuideVisible"
        class="fill-model-guide"
        :class="{ 'is-below': fillModelGuideBelow }"
        :style="fillModelGuideStyle"
        @click="clearFillModelFlash">
        <div class="fill-model-guide-bubble">
          <div class="fill-model-guide-title">请先填写「料号」或「项目号」</div>
          <div class="fill-model-guide-desc">有料号+项目号：按料号取描述、按项目号取项目；仅料号：取项目/项目号/描述</div>
        </div>
        <div class="fill-model-guide-arrow" aria-hidden="true" />
      </div>
    </Teleport>

    <!-- 扩展录入历史 -->
    <el-dialog
      v-model="extendedEntryHistoryVisible"
      title="录入历史"
      width="780px"
      append-to-body
      class="extended-entry-history-dialog"
      @opened="loadExtendedEntryHistory">
      <div class="eeh-toolbar">
        <el-input
          v-model="extendedEntryHistoryKeyword"
          clearable
          size="small"
          class="eeh-search"
          placeholder="搜索单号 / 操作人 / 内容"
          @keyup.enter="loadExtendedEntryHistory" />
        <el-button size="small" type="primary" plain :loading="extendedEntryHistoryLoading" @click="loadExtendedEntryHistory">
          查询
        </el-button>
        <span class="eeh-meta">最近 {{ extendedEntryHistoryRows.length }} 条</span>
      </div>
      <el-table
        v-loading="extendedEntryHistoryLoading"
        :data="extendedEntryHistoryRows"
        border
        size="small"
        max-height="440"
        empty-text="暂无扩展录入记录">
        <el-table-column prop="createdAt" label="时间" width="160">
          <template #default="{ row }">{{ formatOutThDateTime(row.createdAt) || '—' }}</template>
        </el-table-column>
        <el-table-column prop="username" label="操作人" width="100" show-overflow-tooltip />
        <el-table-column prop="formNo" label="涉及单号" min-width="160" show-overflow-tooltip />
        <el-table-column prop="detail" label="操作摘要" min-width="280" show-overflow-tooltip />
      </el-table>
      <p class="eeh-tip">每次点「确认批量保存」记一条；摘要含成功行数与涉及单号。</p>
      <template #footer>
        <el-button type="primary" @click="extendedEntryHistoryVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 全局操作记录：添加 / 修改 / 删除 -->
    <el-dialog
      v-model="opHistoryVisible"
      title="操作记录"
      width="920px"
      append-to-body
      class="extended-entry-history-dialog"
      @opened="loadOpHistory">
      <div class="eeh-toolbar">
        <el-input
          v-model="opHistoryKeyword"
          clearable
          size="small"
          class="eeh-search"
          placeholder="搜索单号 / 操作人 / 内容 / 类型"
          @keyup.enter="loadOpHistory" />
        <el-button size="small" type="primary" plain :loading="opHistoryLoading" @click="loadOpHistory">
          查询
        </el-button>
        <span class="eeh-meta">最近 {{ opHistoryRows.length }} 条</span>
      </div>
      <FormOpLogPanel :rows="opHistoryRows" :loading="opHistoryLoading" show-form-no />
      <p class="eeh-tip">修改记录会列出字段「旧值 → 新值」；删除单据后仍保留历史。</p>
      <template #footer>
        <el-button type="primary" @click="opHistoryVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 管理员：状态变更流程 -->
    <el-dialog
      v-model="statusChangeVisible"
      title="状态变更"
      width="420px"
      append-to-body
      class="out-th-status-dialog"
      :close-on-click-modal="false"
      @closed="resetStatusChangeForm">
      <div class="sc-confirm">
        <p class="sc-confirm-text">
          确认将状态从
          <b>{{ statusChangeForm.fromStatus || '待办' }}</b>
          变更为
          <b>{{ statusChangeForm.toStatus || '—' }}</b>
          ？
        </p>
        <div v-if="statusChangeForm.toStatus === '结案'" class="sc-arrive-row">
          <span class="sc-arrive-label">到厂日期<span class="sc-req">*</span></span>
          <el-date-picker
            v-model="statusChangeForm.arriveThailandDate"
            type="date"
            placeholder="请选择到厂日期"
            value-format="YYYY/MM/DD"
            format="YYYY/MM/DD"
            :clearable="false"
            class="sc-arrive-picker" />
        </div>
        <div
          v-if="statusChangeNeedsCustoms && !statusChangeCustomsOk"
          class="sc-prereq-warn">
          <span>请先维护报关资料</span>
          <el-button link type="primary" class="sc-prereq-link" @click="openCustomsGuideFromStatus">
            去维护
          </el-button>
        </div>
        <div
          v-if="statusChangeNeedsExtended && !statusChangeExtendedOk"
          class="sc-prereq-warn">
          <span>请先维护扩展录入（运单号）</span>
          <el-button link type="primary" class="sc-prereq-link" @click="openExtendedGuideFromStatus">
            去维护
          </el-button>
        </div>
      </div>
      <template #footer>
        <el-button class="dialog-btn-cancel" @click="statusChangeVisible = false">取消</el-button>
        <el-button
          type="primary"
          class="dialog-btn-primary"
          :loading="statusChangeSaving"
          :disabled="!statusChangeForm.toStatus || statusChangeSaving || statusChangeBlocked"
          @click="submitStatusChange">
          确认变更
        </el-button>
      </template>
    </el-dialog>

    <!-- 管理员：批量改状态 -->
    <el-dialog
      v-model="batchStatusVisible"
      title="批量改状态"
      width="400px"
      append-to-body
      class="out-th-status-dialog"
      :close-on-click-modal="false">
      <div class="sc-confirm">
        <p class="sc-confirm-text">
          已选 <b>{{ batchStatusForm.recordIds.length }}</b> 条（当前均为
          <b>{{ batchStatusForm.fromStatus || '—' }}</b>
          ），确认统一
          <b>{{ batchStatusForm.direction === 'prev' ? '退回' : '推进' }}</b>
          一步？
        </p>
        <div class="sc-confirm-dirs">
          <button
            type="button"
            class="sc-dir-link"
            :class="{ 'is-active': batchStatusForm.direction === 'prev' }"
            @click="batchStatusForm.direction = 'prev'">
            ← 退回
          </button>
          <button
            type="button"
            class="sc-dir-link"
            :class="{ 'is-active': batchStatusForm.direction === 'next' }"
            @click="batchStatusForm.direction = 'next'">
            推进 →
          </button>
        </div>
        <div v-if="batchNeedsArriveDate" class="sc-arrive-row">
          <span class="sc-arrive-label">到厂日期<span class="sc-req">*</span></span>
          <el-date-picker
            v-model="batchStatusForm.arriveThailandDate"
            type="date"
            placeholder="请选择到厂日期"
            value-format="YYYY/MM/DD"
            format="YYYY/MM/DD"
            :clearable="false"
            class="sc-arrive-picker" />
        </div>
      </div>
      <template #footer>
        <el-button class="dialog-btn-cancel" @click="batchStatusVisible = false">取消</el-button>
        <el-button
          type="primary"
          class="dialog-btn-primary"
          :loading="batchStatusSaving"
          :disabled="!batchStatusForm.direction || batchStatusSaving || (batchNeedsArriveDate && !String(batchStatusForm.arriveThailandDate || '').trim())"
          @click="submitBatchStatusChange">
          确认变更
        </el-button>
      </template>
    </el-dialog>

    <!-- 行详情右侧抽屉：仅状态流转 + 单号追溯 -->
    <el-drawer
      v-model="detailDrawerVisible"
      direction="rtl"
      size="52%"
      append-to-body
      class="out-th-detail-drawer"
      :with-header="false"
      destroy-on-close>
      <div v-if="detailDrawerRow" class="detail-drawer-body">
        <div class="detail-drawer-head">
          <div class="detail-drawer-head-main">
            <div class="detail-drawer-title">{{ detailDrawerRow.model || '—' }}</div>
          </div>
          <button type="button" class="detail-drawer-close" title="关闭" @click="detailDrawerVisible = false">×</button>
        </div>

        <section class="detail-drawer-section detail-drawer-flow-sec">
          <div class="detail-drawer-section-title">
            <el-icon><Clock /></el-icon>
            <span>状态流转</span>
          </div>
          <div v-loading="detailDrawerLogsLoading" class="detail-drawer-status-panel">
            <div class="detail-drawer-status-steps">
              <template v-for="(step, idx) in OUT_TH_STATUS_OPTIONS" :key="step">
                <div
                  class="detail-drawer-status-step"
                  :class="{
                    'is-active': step === detailDrawerCurrentStatus,
                    'is-done': getStatusStepIndex(step) < getStatusStepIndex(detailDrawerCurrentStatus)
                  }">
                  <span class="detail-drawer-status-dot" />
                  <span class="detail-drawer-status-label">{{ step }}</span>
                </div>
                <span
                  v-if="idx < OUT_TH_STATUS_OPTIONS.length - 1"
                  class="detail-drawer-status-line"
                  :class="{ 'is-filled': getStatusStepIndex(OUT_TH_STATUS_OPTIONS[idx + 1]) <= getStatusStepIndex(detailDrawerCurrentStatus) }" />
              </template>
            </div>
            <div v-if="detailDrawerStatusHistory.length" class="detail-drawer-status-history">
              <div
                v-for="(item, idx) in detailDrawerStatusHistory"
                :key="item.id || idx"
                class="detail-drawer-status-hist-item">
                <span class="detail-drawer-status-hist-change">{{ item.fromStatus }} → {{ item.toStatus }}</span>
                <span class="detail-drawer-status-hist-meta">{{ formatOutThDateTime(item.createdAt) || '—' }} · {{ item.username || '—' }}</span>
                <span v-if="item.reason" class="detail-drawer-status-hist-reason">{{ item.reason }}</span>
              </div>
            </div>
            <p v-else-if="!detailDrawerLogsLoading" class="detail-drawer-status-note">
              尚未发生状态变更，当前为「{{ detailDrawerCurrentStatus }}」
            </p>
          </div>
        </section>

        <section class="detail-drawer-section detail-drawer-trace-sec">
          <div class="detail-drawer-section-title">
            <el-icon><Document /></el-icon>
            <span>单号追溯</span>
            <em v-if="detailDrawerRow.formNo">当前 {{ detailDrawerRow.formNo }}</em>
          </div>
          <div class="detail-drawer-trace-panel">
            <FormNoTracePanel
              v-if="detailDrawerRow.formId"
              :trace="detailDrawerNoTrace"
              :loading="detailDrawerNoTraceLoading"
              :current-form-no="detailDrawerRow.formNo" />
            <p v-else class="detail-drawer-status-note">暂无关联单号</p>
          </div>
        </section>

        <section class="detail-drawer-section">
          <div class="detail-drawer-section-title">
            <el-icon><Clock /></el-icon>
            <span>操作记录</span>
            <em>添加 / 修改 / 删除</em>
          </div>
          <FormOpLogPanel
            :rows="detailDrawerOpLogs"
            :loading="detailDrawerOpLogsLoading"
            :show-form-no="!detailDrawerRow.formId" />
        </section>
      </div>
    </el-drawer>

    <!-- 状态变更记录 -->
    <el-dialog
      v-model="statusLogVisible"
      title="状态变更记录"
      width="640px"
      append-to-body>
      <el-table :data="statusChangeLogs" border size="small" max-height="420" empty-text="暂无变更记录">
        <el-table-column prop="createdAt" label="时间" min-width="160" :resizable="true">
          <template #default="{ row }">{{ formatOutThDateTime(row.createdAt) || '—' }}</template>
        </el-table-column>
        <el-table-column prop="username" label="操作人" width="100" :resizable="true" />
        <el-table-column label="变更" min-width="140" :resizable="true">
          <template #default="{ row }">
            {{ row.fromStatus }} → {{ row.toStatus }}
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="180" show-overflow-tooltip :resizable="true" />
      </el-table>
      <template #footer>
        <el-button type="primary" @click="statusLogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 暂时无法出口：主界面仅查询 + 列表 -->
    <el-dialog
      v-model="blockedModelVisible"
      title="暂时无法出口"
      width="920px"
      top="6vh"
      append-to-body
      destroy-on-close
      class="out-th-config-dialog"
      @open="loadBlockedModels">
      <div class="config-dialog-body">
        <p class="config-dialog-hint">维护暂时无法出口料号。</p>
        <div class="config-toolbar">
          <el-input
            v-model="blockedModelKeywordInput"
            clearable
            type="textarea"
            :autosize="{ minRows: 1, maxRows: 3 }"
            placeholder="查询料号：每行一个，或逗号 / 分号 / Tab 分隔"
            class="config-toolbar-search"
            @keydown.enter.exact.prevent="flushBlockedModelKeyword()"
            @clear="flushBlockedModelKeyword('')" />
          <div class="config-toolbar-actions">
            <el-button type="primary" size="small" @click="flushBlockedModelKeyword()">查询</el-button>
            <el-button v-if="canEditBlocked" size="small" @click="blockedAddVisible = true">新增</el-button>
            <el-button
              v-if="canEditBlocked"
              type="danger"
              plain
              size="small"
              :disabled="!blockedModelSelectedRows.length || blockedModelSaving"
              :loading="blockedModelSaving"
              @click="removeBlockedModelsBatch">
              批量删除{{ blockedModelSelectedRows.length ? `（${blockedModelSelectedRows.length}）` : '' }}
            </el-button>
          </div>
        </div>
        <div class="config-dialog-table-wrap">
          <el-table
            v-loading="blockedModelLoading"
            :data="blockedModelPagedRows"
            border
            size="small"
            empty-text="暂无记录"
            height="100%"
            @selection-change="onBlockedModelSelectionChange">
            <el-table-column v-if="canEditBlocked" type="selection" width="42" align="center" />
            <el-table-column prop="model" label="料号" min-width="160" :resizable="true">
              <template #default="{ row }">
                <el-input
                  v-if="canEditBlocked && blockedEditId === row.id"
                  v-model="blockedEditModel"
                  size="small"
                  @keyup.enter="saveBlockedModelEdit(row)" />
                <span v-else>{{ row.model }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="200" show-overflow-tooltip :resizable="true">
              <template #default="{ row }">
                <el-input
                  v-if="canEditBlocked && blockedEditId === row.id"
                  v-model="blockedEditRemark"
                  size="small"
                  class="blocked-remark-edit"
                  @keyup.enter="saveBlockedModelEdit(row)" />
                <el-tooltip
                  v-else
                  :content="row.remark || '—'"
                  :disabled="!row.remark"
                  placement="top"
                  :show-after="400">
                  <span class="blocked-remark-text">{{ row.remark || '—' }}</span>
                </el-tooltip>
              </template>
            </el-table-column>
            <el-table-column prop="createdBy" label="创建人" width="100" show-overflow-tooltip>
              <template #default="{ row }">{{ row.createdBy || '—' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="160">
              <template #default="{ row }">{{ formatOutThDateTime(row.createdAt) || '—' }}</template>
            </el-table-column>
            <el-table-column v-if="canEditBlocked" label="操作" width="132" align="center" fixed="right">
              <template #default="{ row }">
                <div class="row-op-actions">
                  <template v-if="blockedEditId === row.id">
                    <button type="button" class="row-op-chip is-green" :disabled="blockedModelSaving" @click="saveBlockedModelEdit(row)">保存</button>
                    <button type="button" class="row-op-chip is-muted" @click="cancelBlockedModelEdit">取消</button>
                  </template>
                  <template v-else>
                    <button type="button" class="row-op-chip is-green" @click="startBlockedModelEdit(row)">编辑</button>
                    <button type="button" class="row-op-chip is-pink" @click="removeBlockedModel(row)">删除</button>
                  </template>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div class="config-list-pager">
          <el-pagination
            v-model:current-page="blockedModelPage.pageNum"
            v-model:page-size="blockedModelPage.pageSize"
            :page-sizes="CONFIG_LIST_PAGE_SIZES"
            layout="total, sizes, prev, pager, next"
            :total="blockedModelFilteredRows.length" />
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="blockedModelVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="blockedAddVisible"
      title="新增 · 暂时无法出口"
      width="560px"
      append-to-body
      destroy-on-close
      class="out-th-config-add-dialog"
      @closed="blockedModelDraft = ''; blockedRemarkDraft = ''">
      <p class="config-dialog-hint">粘贴料号批量新增，或下载模板后 Excel 导入。</p>
      <el-input
        v-model="blockedModelDraft"
        type="textarea"
        :rows="6"
        placeholder="料号：每行一个，或逗号 / 分号 / Tab 分隔" />
      <el-input
        v-model="blockedRemarkDraft"
        type="textarea"
        :rows="2"
        resize="none"
        class="config-add-remark"
        placeholder="备注（可选，写入本次新增）" />
      <template #footer>
        <el-button @click="openBlockedImportDialog">Excel导入</el-button>
        <el-button @click="blockedAddVisible = false">取消</el-button>
        <el-button type="primary" :loading="blockedModelSaving" @click="addBlockedModelsBatch">批量新增</el-button>
      </template>
    </el-dialog>

    <!-- 报关资料：主界面仅查询 + 列表 -->
    <el-dialog
      v-model="customsModelVisible"
      title="报关资料"
      width="920px"
      top="6vh"
      append-to-body
      destroy-on-close
      class="out-th-config-dialog"
      @open="loadCustomsModels">
      <div class="config-dialog-body">
        <p class="config-dialog-hint">
          维护料号与品名；仅「已确认」计入台账报关「有」。PMC 新增需物料管理员确认。
        </p>
        <div class="config-toolbar">
          <el-input
            v-model="customsModelKeywordInput"
            clearable
            type="textarea"
            :autosize="{ minRows: 1, maxRows: 3 }"
            placeholder="查询料号：每行一个，或逗号 / 分号 / Tab 分隔"
            class="config-toolbar-search"
            @keydown.enter.exact.prevent="flushCustomsModelKeyword()"
            @clear="flushCustomsModelKeyword('')" />
          <div class="config-toolbar-actions">
            <el-button type="primary" size="small" @click="flushCustomsModelKeyword()">查询</el-button>
            <el-button v-if="canProposeCustomsModels" size="small" @click="customsAddVisible = true">新增</el-button>
            <el-button
              v-if="canEditCustomsModels"
              type="success"
              plain
              size="small"
              :disabled="!customsPendingSelectedRows.length || customsModelSaving"
              :loading="customsModelSaving"
              @click="confirmCustomsModelsBatch">
              批量确认{{ customsPendingSelectedRows.length ? `（${customsPendingSelectedRows.length}）` : '' }}
            </el-button>
            <el-button
              v-if="canProposeCustomsModels"
              type="danger"
              plain
              size="small"
              :disabled="!customsDeletableSelectedRows.length || customsModelSaving"
              :loading="customsModelSaving"
              @click="removeCustomsModelsBatch">
              批量删除{{ customsDeletableSelectedRows.length ? `（${customsDeletableSelectedRows.length}）` : '' }}
            </el-button>
          </div>
        </div>
        <div class="config-dialog-table-wrap">
          <el-table
            v-loading="customsModelLoading"
            :data="customsModelPagedRows"
            border
            size="small"
            empty-text="暂无记录"
            height="100%"
            @selection-change="onCustomsModelSelectionChange">
            <el-table-column
              v-if="canProposeCustomsModels"
              type="selection"
              width="42"
              align="center"
              :selectable="isCustomsRowSelectable" />
            <el-table-column prop="model" label="料号" min-width="160" :resizable="true">
              <template #default="{ row }">
                <el-input
                  v-if="canEditCustomsRow(row) && customsEditId === row.id"
                  v-model="customsEditModel"
                  size="small"
                  @keyup.enter="saveCustomsModelEdit(row)" />
                <span v-else>{{ row.model }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="productName" label="品名" min-width="160" :resizable="true">
              <template #default="{ row }">
                <el-input
                  v-if="canEditCustomsRow(row) && customsEditId === row.id"
                  v-model="customsEditProductName"
                  size="small"
                  @keyup.enter="saveCustomsModelEdit(row)" />
                <span v-else>{{ row.productName || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="confirmStatus" label="状态" width="88" align="center">
              <template #default="{ row }">
                <span
                  class="customs-confirm-flag"
                  :class="isCustomsPending(row) ? 'is-pending' : 'is-confirmed'">
                  {{ normalizeCustomsConfirmStatus(row.confirmStatus) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column prop="createdBy" label="创建人" width="100" show-overflow-tooltip>
              <template #default="{ row }">{{ row.createdBy || '—' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="160">
              <template #default="{ row }">{{ formatOutThDateTime(row.createdAt) || '—' }}</template>
            </el-table-column>
            <el-table-column
              v-if="canProposeCustomsModels"
              label="操作"
              width="168"
              align="center"
              fixed="right">
              <template #default="{ row }">
                <div class="row-op-actions">
                  <template v-if="customsEditId === row.id">
                    <button type="button" class="row-op-chip is-green" :disabled="customsModelSaving" @click="saveCustomsModelEdit(row)">保存</button>
                    <button type="button" class="row-op-chip is-muted" @click="cancelCustomsModelEdit">取消</button>
                  </template>
                  <template v-else>
                    <button
                      v-if="canEditCustomsModels && isCustomsPending(row)"
                      type="button"
                      class="row-op-chip is-green"
                      :disabled="customsModelSaving"
                      @click="confirmCustomsModel(row)">
                      确认
                    </button>
                    <button
                      v-if="canEditCustomsRow(row)"
                      type="button"
                      class="row-op-chip is-green"
                      @click="startCustomsModelEdit(row)">
                      编辑
                    </button>
                    <button
                      v-if="canDeleteCustomsRow(row)"
                      type="button"
                      class="row-op-chip is-pink"
                      @click="removeCustomsModel(row)">
                      删除
                    </button>
                  </template>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div class="config-list-pager">
          <el-pagination
            v-model:current-page="customsModelPage.pageNum"
            v-model:page-size="customsModelPage.pageSize"
            :page-sizes="CONFIG_LIST_PAGE_SIZES"
            layout="total, sizes, prev, pager, next"
            :total="customsModelFilteredRows.length" />
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="customsModelVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="customsAddVisible"
      title="新增 · 报关资料"
      width="560px"
      append-to-body
      destroy-on-close
      class="out-th-config-add-dialog"
      @closed="customsModelDraft = ''">
      <p class="config-dialog-hint">
        粘贴料号与品名批量新增，或下载模板后 Excel 导入。
        <template v-if="isPmc && !canEditCustomsModels">PMC 新增后为「待确认」，需物料管理员确认后才计入台账。</template>
      </p>
      <el-input
        v-model="customsModelDraft"
        type="textarea"
        :rows="8"
        placeholder="每行：料号[Tab或逗号]品名；也可只写料号" />
      <template #footer>
        <el-button @click="openCustomsImportDialog">Excel导入</el-button>
        <el-button @click="customsAddVisible = false">取消</el-button>
        <el-button type="primary" :loading="customsModelSaving" @click="addCustomsModelsBatch">批量新增</el-button>
      </template>
    </el-dialog>

    <!-- 仓位：主界面仅查询 + 列表 -->
    <el-dialog
      v-model="warehouseLocationVisible"
      title="仓位"
      width="960px"
      top="6vh"
      append-to-body
      destroy-on-close
      class="out-th-config-dialog"
      @open="loadWarehouseLocations">
      <div class="config-dialog-body">
        <p class="config-dialog-hint">工厂 + SAP 库存地点不可重复；列表按 SAP 排序。</p>
        <div class="config-toolbar">
          <el-input
            v-model="warehouseLocationKeywordInput"
            clearable
            type="textarea"
            :autosize="{ minRows: 1, maxRows: 3 }"
            placeholder="查询：工厂 / 仓库名称 / SAP 库存地点；每行一个或逗号分隔"
            class="config-toolbar-search"
            @keydown.enter.exact.prevent="flushWarehouseLocationKeyword()"
            @clear="flushWarehouseLocationKeyword('')" />
          <div class="config-toolbar-actions">
            <el-button type="primary" size="small" @click="flushWarehouseLocationKeyword()">查询</el-button>
            <el-button v-if="canEditWarehouse" size="small" @click="warehouseAddVisible = true">新增</el-button>
            <el-button
              v-if="canEditWarehouse"
              type="danger"
              plain
              size="small"
              :disabled="!warehouseLocationSelectedRows.length || warehouseLocationSaving"
              :loading="warehouseLocationSaving"
              @click="removeWarehouseLocationsBatch">
              批量删除{{ warehouseLocationSelectedRows.length ? `（${warehouseLocationSelectedRows.length}）` : '' }}
            </el-button>
          </div>
        </div>
        <div class="config-dialog-table-wrap">
          <el-table
            v-loading="warehouseLocationLoading"
            :data="warehouseLocationPagedRows"
            border
            size="small"
            empty-text="暂无记录"
            height="100%"
            @selection-change="onWarehouseLocationSelectionChange">
            <el-table-column v-if="canEditWarehouse" type="selection" width="40" align="center" />
            <el-table-column prop="factoryCode" label="工厂" width="72" align="center">
              <template #default="{ row }">
                <el-input
                  v-if="canEditWarehouse && warehouseEditId === row.id"
                  v-model="warehouseEditForm.factoryCode"
                  size="small" />
                <span v-else>{{ row.factoryCode || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="sapLocation" label="SAP库存地点" width="110" align="center" sortable>
              <template #default="{ row }">
                <el-input
                  v-if="canEditWarehouse && warehouseEditId === row.id"
                  v-model="warehouseEditForm.sapLocation"
                  size="small" />
                <span v-else>{{ row.sapLocation || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseName" label="仓库名称" min-width="180">
              <template #default="{ row }">
                <el-input
                  v-if="canEditWarehouse && warehouseEditId === row.id"
                  v-model="warehouseEditForm.warehouseName"
                  size="small" />
                <span v-else>{{ row.warehouseName || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseStatus" label="仓库状态" width="100" align="center">
              <template #default="{ row }">
                <el-select
                  v-if="canEditWarehouse && warehouseEditId === row.id"
                  v-model="warehouseEditForm.warehouseStatus"
                  size="small"
                  style="width: 100%;">
                  <el-option v-for="opt in WAREHOUSE_STATUS_OPTIONS" :key="opt" :label="opt" :value="opt" />
                </el-select>
                <span v-else>{{ row.warehouseStatus || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="createdBy" label="创建人" width="100" show-overflow-tooltip>
              <template #default="{ row }">{{ row.createdBy || '—' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="160">
              <template #default="{ row }">{{ formatOutThDateTime(row.createdAt) || '—' }}</template>
            </el-table-column>
            <el-table-column v-if="canEditWarehouse" label="操作" width="132" align="center" fixed="right">
              <template #default="{ row }">
                <div class="row-op-actions">
                  <template v-if="warehouseEditId === row.id">
                    <button type="button" class="row-op-chip is-green" :disabled="warehouseLocationSaving" @click="saveWarehouseLocationEdit(row)">保存</button>
                    <button type="button" class="row-op-chip is-muted" @click="cancelWarehouseLocationEdit">取消</button>
                  </template>
                  <template v-else>
                    <button type="button" class="row-op-chip is-green" @click="startWarehouseLocationEdit(row)">编辑</button>
                    <button type="button" class="row-op-chip is-pink" @click="removeWarehouseLocation(row)">删除</button>
                  </template>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div class="config-list-pager">
          <el-pagination
            v-model:current-page="warehouseLocationPage.pageNum"
            v-model:page-size="warehouseLocationPage.pageSize"
            :page-sizes="CONFIG_LIST_PAGE_SIZES"
            layout="total, sizes, prev, pager, next"
            :total="warehouseLocationFilteredRows.length" />
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="warehouseLocationVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="warehouseAddVisible"
      title="新增 · 仓位"
      width="480px"
      append-to-body
      destroy-on-close
      class="out-th-config-add-dialog">
      <p class="config-dialog-hint">请下载模板填写后 Excel 导入。工厂 + SAP 库存地点不可重复。</p>
      <template #footer>
        <el-button @click="warehouseAddVisible = false">取消</el-button>
        <el-button type="primary" @click="openWarehouseImportDialog">Excel导入</el-button>
      </template>
    </el-dialog>

    <!-- 表单分享 -->
    <el-dialog
      v-model="formShareVisible"
      :title="`分享 · ${formShareTarget?.formNo || ''}`"
      width="560px"
      top="18vh"
      append-to-body
      destroy-on-close
      :close-on-click-modal="false"
      :show-close="true"
      class="out-th-form-share-dialog"
      @open="loadFormShareDialog">
      <div class="form-share-body">
        <p class="config-dialog-hint">被分享人可在表单/物料列表看到本单，并按其角色权限编辑。</p>
        <div class="form-share-row">
          <el-select
            ref="formShareSelectRef"
            v-model="formShareUsernames"
            multiple
            filterable
            clearable
            collapse-tags
            collapse-tags-tooltip
            :max-collapse-tags="2"
            :reserve-keyword="false"
            placement="bottom-start"
            teleported
            popper-class="out-th-form-share-select-popper"
            placeholder="输入姓名模糊匹配，多选用户"
            class="form-share-select"
            :loading="formShareLoading"
            @change="clearFormShareFilterQuery"
            @visible-change="onFormShareSelectVisible">
            <el-option
              v-for="opt in formShareUserOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value" />
          </el-select>
          <div class="form-share-actions">
            <el-button @click="formShareVisible = false">取消</el-button>
            <el-button type="primary" :loading="formShareSaving" @click="saveFormShareDialog">保存</el-button>
          </div>
        </div>
      </div>
    </el-dialog>

    <!-- 文件记录（仅管理员：查看 / 上传 / 下载源文件） -->
    <el-dialog
      v-model="fileRecordVisible"
      title="文件记录"
      width="760px"
      append-to-body
      destroy-on-close
      @open="loadFileRecords">
      <p class="page-admin-hint">仅物料管理员可查看。上传与下载均为源文件原样，不做任何转换。</p>
      <div class="file-record-upload">
        <el-upload
          :auto-upload="false"
          :show-file-list="false"
          :disabled="fileRecordUploading"
          :on-change="onFileRecordPick">
          <el-button type="primary" :loading="fileRecordUploading">选择并上传</el-button>
        </el-upload>
        <el-input
          v-model="fileRecordRemark"
          class="file-record-remark"
          clearable
          placeholder="备注（可选，上传时一并写入）"
          maxlength="500" />
      </div>
      <el-table
        v-loading="fileRecordLoading"
        :data="fileRecordRows"
        border
        size="small"
        empty-text="暂无文件"
        style="margin-top: 12px;"
        max-height="400">
        <el-table-column prop="fileName" label="文件名" min-width="220" show-overflow-tooltip :resizable="true" />
        <el-table-column label="大小" width="100" align="right" :resizable="true">
          <template #default="{ row }">{{ formatFileSize(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column prop="uploadedBy" label="上传人" width="110" :resizable="true" />
        <el-table-column prop="uploadedAt" label="上传时间" min-width="160" :resizable="true">
          <template #default="{ row }">{{ formatOutThDateTime(row.uploadedAt) || '—' }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip :resizable="true" />
        <el-table-column label="操作" min-width="60" align="center" :resizable="true">
          <template #default="{ row }">
            <div class="row-op-actions">
              <button type="button" class="row-op-chip is-blue" @click="downloadFileRecord(row)">下载</button>
              <button type="button" class="row-op-chip is-pink" @click="removeFileRecord(row)">删除</button>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button type="primary" @click="fileRecordVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 系统配置：权限管控（与用户管理页共用组件） -->
    <el-dialog
      v-model="pageAdminVisible"
      title="权限管控 · 外发泰国"
      width="960px"
      append-to-body
      destroy-on-close
      class="out-th-sys-dialog"
    >
      <OutThRolesPanel v-if="pageAdminVisible" />
      <template #footer>
        <el-button @click="goUserManageOutTh">打开用户管理</el-button>
        <el-button type="primary" @click="pageAdminVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 扩展录入内：表格勾选单号（大数据量）；也用于 Excel「选择单号导出」 -->
    <el-dialog
      v-model="extendedFormPickVisible"
      :title="extendedFormPickPurpose === 'export' ? '选择单号并导出' : '选择单号'"
      width="820px"
      top="8vh"
      append-to-body
      class="extended-form-pick-dialog"
      :close-on-click-modal="false"
      @opened="onExtendedFormPickOpened"
      @closed="resetExtendedFormPick">
      <div class="efp-body">
        <div class="efp-toolbar">
          <el-input
            v-model="extendedFormPickKeyword"
            clearable
            size="small"
            class="efp-search"
            placeholder="搜索单号 / 创建人 / 备注"
            @input="onExtendedFormPickFilterChange" />
          <el-select
            v-model="extendedFormPickStatusFilter"
            multiple
            clearable
            collapse-tags
            collapse-tags-tooltip
            size="small"
            class="efp-status"
            placeholder="状态筛选"
            @change="onExtendedFormPickFilterChange">
            <el-option label="待办" value="待办" />
            <el-option label="已外发" value="已外发" />
          </el-select>
          <el-button size="small" plain @click="selectAllExtendedFormPickPage">本页全选</el-button>
          <el-button size="small" plain @click="clearExtendedFormPickSelection">清空已选</el-button>
          <span class="efp-meta">
            可选 {{ extendedFormPickFilteredRows.length }} 条 · 已选 {{ extendedFormPickIds.length }}
          </span>
        </div>
        <el-table
          ref="extendedFormPickTableRef"
          v-loading="extendedFormPickLoading"
          :data="extendedFormPickPagedRows"
          border
          size="small"
          height="440"
          row-key="id"
          class="efp-table"
          table-layout="fixed"
          empty-text="当前日期范围没有可载入单据（不含结案）"
          @selection-change="onExtendedFormPickSelectionChange"
          @row-click="onExtendedFormPickRowClick">
          <el-table-column type="selection" width="42" align="center" />
          <el-table-column prop="formNo" label="单号" width="132" show-overflow-tooltip />
      <el-table-column prop="status" label="状态" width="110" align="center">
        <template #default="{ row }">
          <span class="status-label" :class="`status-label-${statusBtnModifier(row.status)}`">
            {{ normalizeOutThStatus(row.status) }}
          </span>
        </template>
      </el-table-column>
          <el-table-column prop="urgencyLevel" label="紧急程度" width="88" align="center">
            <template #default="{ row }">
              <span class="urgency-label" :class="`urgency-label-${urgencyBtnModifier(row.urgencyLevel || '一般')}`">
                {{ normalizeUrgencyLevel(row.urgencyLevel) || '一般' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column prop="actualSuzhouDate" label="出苏州日期" width="112" show-overflow-tooltip>
            <template #default="{ row }">{{ displayOutThDate(row.actualSuzhouDate) || '—' }}</template>
          </el-table-column>
          <el-table-column prop="arriveThailandDate" label="到厂日期" width="112" show-overflow-tooltip>
            <template #default="{ row }">{{ displayOutThDate(row.arriveThailandDate) || '—' }}</template>
          </el-table-column>
          <el-table-column prop="customsSummary" label="报关" width="72" align="center">
            <template #default="{ row }">{{ row.customsSummary || '—' }}</template>
          </el-table-column>
          <el-table-column prop="createdBy" label="创建人" width="108" align="center" header-align="center" show-overflow-tooltip />
          <el-table-column prop="remark" label="备注" min-width="100" show-overflow-tooltip />
        </el-table>
        <div class="efp-pager">
          <el-pagination
            v-model:current-page="extendedFormPickPage.pageNum"
            v-model:page-size="extendedFormPickPage.pageSize"
            :page-sizes="[50, 100, 200]"
            layout="total, sizes, prev, pager, next"
            :total="extendedFormPickFilteredRows.length"
            @current-change="syncExtendedFormPickTableSelection"
            @size-change="onExtendedFormPickPageSizeChange" />
        </div>
        <p class="efp-tip">
          <template v-if="extendedFormPickPurpose === 'export'">
            确认后按所选单号导出明细 Excel（可多选）；填写运单号、PO&样品等后再导入，导入时会校验单号范围与必填项。跨页勾选会保留。
          </template>
          <template v-else>
            确认后载入明细到扩展录入表；已有相同「单号+料号」的行会跳过。跨页勾选会保留。
          </template>
        </p>
      </div>
      <template #footer>
        <el-button @click="extendedFormPickVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="extendedFormPickLoading"
          :disabled="!extendedFormPickIds.length || extendedFormPickLoading"
          @click="confirmExtendedFormPick">
          <template v-if="extendedFormPickPurpose === 'export'">
            确认导出（已选 {{ extendedFormPickIds.length }}）
          </template>
          <template v-else>
            确认载入（已选 {{ extendedFormPickIds.length }}）
          </template>
        </el-button>
      </template>
    </el-dialog>

    <FormGuideDialog
      v-model="guideVisible"
      :section="guideSection"
      @focus-action="onGuideFocusAction" />

    <ExportDialog
      v-model="exportDialogVisible"
      :exporting="exportSaving"
      :initial-start="monthStart"
      :initial-end="monthEnd"
      @confirm="onExportConfirm" />

    <!-- 删除单据：同时删除关联物料 -->
    <el-dialog
      v-model="deleteFormDialogVisible"
      title="删除单据"
      width="480px"
      append-to-body
      :close-on-click-modal="false">
      <p class="page-admin-hint">
        确认删除单据 <b>{{ deleteFormTarget?.formNo || '' }}</b>？关联物料明细将一并删除。
      </p>
      <template #footer>
        <el-button :disabled="deleteFormSaving" @click="deleteFormDialogVisible = false">取消</el-button>
        <el-button type="danger" :loading="deleteFormSaving" :disabled="deleteFormSaving" @click="confirmDeleteForm">确认删除</el-button>
      </template>
    </el-dialog>

    </div>
    </div>
    </div>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown, ArrowUp, CircleCheck, CircleClose, Clock, Document, Download, Filter, FolderOpened, InfoFilled, List, Loading, OfficeBuilding, Plus, Promotion, Setting, UserFilled } from '@element-plus/icons-vue'
import { FileVaultAuthShell, clearAuth, formatApiError, isEmbedRequested, OUT_TH_PARENT_SHELL_MSG, FV_REQUEST_PARENT_AUTH_MSG, FV_AUTH_ALIGNED_EVENT, isManager as readIsManager } from '@fileVaultAuth'
import { OutThRolesPanel } from '@userManage'
import FormDrawer from '../components/FormDrawer.vue'
import FormNoTracePanel from '../components/FormNoTracePanel.vue'
import FormOpLogPanel from '../components/FormOpLogPanel.vue'
import FormEditorDialog from '../components/FormEditorDialog.vue'
import FormGuideDialog from '../components/FormGuideDialog.vue'
import ExportDialog from '../components/ExportDialog.vue'
import ImportExcelDialog from '../components/ImportExcelDialog.vue'
import { EXPORT_SHEET_OPTIONS } from '../exportSheetOptions'
import FormMergeDialog from '../components/FormMergeDialog.vue'
import FormSplitDialog from '../components/FormSplitDialog.vue'
import FormMaterialPreviewDialog from '../components/FormMaterialPreviewDialog.vue'
import OutThStatusBoard from '../components/OutThStatusBoard.vue'
import { buildStatusBoardCards, emptyStatusBoardCounts } from '../constants/statusBoard.js'
import { FORM_TABLE_COLUMNS as FORM_TABLE_COLUMN_DEFS, FORM_STATUS_HINT, OUT_TH_DATETIME_PROPS, formatOutThDateTime, summarizeFormCustoms, customsSummaryTone, isValidPoSample, normalizePoSample, poSampleErrorMessage, PO_SAMPLE_OPTIONS, PO_SAMPLE_TIP } from '../formUtils'
import {
  changeOutThFormStatus,
  changeOutThFormStatusBatch,
  changeOutThStatus,
  createOutThBlockedModelsBatch,
  createOutThCustomsModelsBatch,
  confirmOutThCustomsModels,
  createOutThDetail,
  createOutThFormFromDetails,
  createOutThTodo,
  createOutThWarehouseLocationsBatch,
  createOutThWarehouseLocation,
  deleteOutThBlockedModel,
  deleteOutThCustomsModel,
  deleteOutThDetail,
  deleteOutThForm,
  deleteOutThFile,
  deleteOutThTodo,
  deleteOutThWarehouseLocation,
  downloadOutThFile,
  exportOutThData,
  exportOutThAll,
  getOutThCustomsPendingCount,
  getOutThForm,
  getOutThFormShares,
  getOutThFormStatusLogs,
  getOutThFormOpLogs,
  getOutThRecentOpLogs,
  getOutThFormNoTrace,
  getOutThLedger,
  getOutThLedgerReadonly,
  getOutThForms,
  getOutThStatusStats,
  getOutThPageAdminMe,
  getOutThStatusLogs,
  getOutThExtendedEntryHistory,
  listOutThBlockedModels,
  listOutThCustomsModels,
  listOutThWarehouseLocations,
  listOutThFiles,
  listOutThShareCandidates,
  mergeOutThForms,
  pushOutThDetailsToTodo,
  pushOutThFormsToTodo,
  removeOutThFormsFromTodo,
  saveOutThAdminRemarks,
  saveOutThExtendedEntries,
  saveOutThFormShares,
  splitOutThForm,
  updateOutThBlockedModel,
  updateOutThCustomsModel,
  updateOutThDetail,
  updateOutThForm,
  updateOutThTodo,
  updateOutThWarehouseLocation,
  uploadOutThFile,
  autofillOutThMaterialByPartNos,
  fetchOutThMaterialRevs
} from '../api/poi'

const FORM_TABLE_COLUMNS = FORM_TABLE_COLUMN_DEFS

/* 外发单详细 / 待办 / 填写弹窗：统一业务列 */
const UNIFIED_COLUMNS = [
  { prop: 'status', label: '状态', width: 118, tip: '待办 / 已外发 / 结案（仅管理员可通过变更流程修改）' },
  { prop: 'urgencyLevel', label: '紧急程度', width: 120, tip: '高 / 中 / 一般；新增默认「一般」，非必填' },
  { prop: 'warehouseLocation', label: '仓位', width: 148, required: true, tip: '必填；可输入模糊匹配 SAP/仓库名，或从下拉选择；导入可填 SAP 库存地点或仓库名称' },
  { prop: 'actualSuzhouDate', label: '出苏州日期', width: 140, tip: '必填；可键入、日历选择或从 Excel 粘贴；格式 YYYY/MM/DD', required: true },
  { prop: 'arriveThailandDate', label: '到泰国厂区日期', width: 140, tip: '可键入、日历选择或粘贴；格式 YYYY/MM/DD' },
  { prop: 'waybillNo', label: '运单号', width: 140, tip: '扩展录入重点字段；改为已外发前必填' },
  { prop: 'customsInfo', label: '报关资料', width: 100, tip: '行级：有 / 无（由「报关资料」料号清单自动关联）', readonly: true },
  { prop: 'project', label: '项目（可自动获取）', width: 148, required: true, tip: '可手填；也可点「自动获取」。有项目号时按项目号取项目名；仅料号时按料号取。自动获取会覆盖已有内容' },
  { prop: 'projectNo', label: '项目号（可自动获取）', width: 148, required: true, tip: '可手填；仅填料号时自动获取会带出项目号。自动获取会覆盖已有内容' },
  { prop: 'poSample', label: 'PO&样品', width: 140, required: true, tip: PO_SAMPLE_TIP },
  { prop: 'model', label: '料号', width: 132, required: true },
  { prop: 'version', label: '版本', width: 90, required: true, tip: '必填；须与物料库 Vw_MtrBasicInfo 同料号的 Rev 一致' },
  { prop: 'description', label: '描述（可自动获取）', width: 180, tip: '可手填；有料号时点「自动获取」按料号取描述。自动获取会覆盖已有内容' },
  { prop: 'boxCount', label: '箱数', width: 80 },
  { prop: 'quantityPc', label: '数量（PC）', width: 80, required: true, tip: '必填' },
  { prop: 'receiver', label: '接收人', width: 100 },
  { prop: 'pmc', label: 'PMC', width: 100 },
  { prop: 'outsourceStaff', label: '外发人员', width: 100 },
  { prop: 'remark', label: '物料备注', width: 140, tip: '在新增物料时填写' },
  { prop: 'typeName', label: '类型', width: 116 },
  { prop: 'quarter', label: '季度', width: 108 },
  { prop: 'oaNo', label: 'OA号', width: 120, tip: '扩展录入字段' },
  { prop: 'mcSyncNotice', label: '结案流程同步通知MC', width: 160, tip: '扩展录入字段' },
  { prop: 'productGroup', label: '产品组', width: 124 }
]

const DETAIL_COLUMNS = [
  { prop: 'formNo', label: '单号', width: 128, tip: '新增物料保存后自动生成。格式 YYMMDD+三位，拆单加 _1/_2…' },
  ...UNIFIED_COLUMNS
]
const TODO_COLUMNS = UNIFIED_COLUMNS

/** 新增物料：不展示（扩展录入再填）；物料列表仍展示 */
const FILL_CREATE_HIDE_PROPS = new Set([
  'customsInfo',
  'status',
  'waybillNo',
  'oaNo',
  'mcSyncNotice',
  'productGroup',
  'boxCount',
  'receiver',
  'outsourceStaff',
  'typeName',
  'quarter'
])
/** 新增物料填写列（顺序唯一来源） */
const MATERIAL_FILL_COLUMNS = UNIFIED_COLUMNS.filter(col => !FILL_CREATE_HIDE_PROPS.has(col.prop))
/** 新增物料 Excel 模板：含紧急程度（下拉限制：高/中/一般） */
const MATERIAL_IMPORT_COLUMNS = MATERIAL_FILL_COLUMNS

/** 扩展录入填写列（顺序唯一来源；Excel 模板同源） */
const EXTENDED_ENTRY_COLUMNS = [
  { prop: 'formNo', label: '单号', width: 140, required: true },
  { prop: 'model', label: '料号', width: 140, required: true },
  { prop: 'warehouseLocation', label: '仓位', width: 128, tip: '可改；输入模糊匹配或下拉选 SAP 库存地点' },
  { prop: 'version', label: '版本', width: 110, required: true },
  { prop: 'poSample', label: 'PO&样品', width: 140, required: true, tip: PO_SAMPLE_TIP },
  { prop: 'productGroup', label: '产品组', width: 124 },
  { prop: 'actualSuzhouDate', label: '出苏州日期', width: 160 },
  { prop: 'arriveThailandDate', label: '到泰国厂区日期', width: 160 },
  { prop: 'waybillNo', label: '运单号', width: 160, required: true },
  { prop: 'quantityPc', label: '数量（PC）', width: 128 },
  { prop: 'boxCount', label: '箱数', width: 108 },
  { prop: 'receiver', label: '接收人', width: 120 },
  { prop: 'outsourceStaff', label: '外发人员', width: 128 },
  { prop: 'typeName', label: '类型', width: 116 },
  { prop: 'quarter', label: '季度', width: 108 },
  { prop: 'oaNo', label: 'OA号', width: 140 },
  { prop: 'mcSyncNotice', label: '结案流程同步通知MC', width: 180 },
  { prop: 'remark', label: '物料备注', width: 160, tip: '新增物料时填写的行备注，扩展录入也可改' }
]
/** Excel 导入/导出：行 ID 用于同料号多行精确回写，勿改 */
const EXTENDED_IMPORT_COLUMNS = [
  { prop: '_lineId', label: '行ID(勿改)', width: 100 },
  ...EXTENDED_ENTRY_COLUMNS
]

/** 表单明细列：与新增物料同序，并保留只读报关 */
const FORM_LINE_COLUMNS = (() => {
  const map = new Map(UNIFIED_COLUMNS.map(c => [c.prop, c]))
  const props = [
    ...MATERIAL_FILL_COLUMNS.map(c => c.prop),
  ]
  // 报关插在料号后，便于查看
  const withCustoms = []
  for (const p of props) {
    withCustoms.push(p)
    if (p === 'model') withCustoms.push('customsInfo')
  }
  return withCustoms.map(p => {
    const c = map.get(p)
    if (!c) return null
    return {
      ...c,
      required: ['warehouseLocation', 'project', 'projectNo', 'poSample', 'model', 'version', 'quantityPc'].includes(c.prop),
      readonly: c.readonly || p === 'customsInfo'
    }
  }).filter(Boolean)
})()

const OUT_TH_DATE_PROPS = new Set(['actualSuzhouDate', 'arriveThailandDate'])
/** 扩展录入：行级字段不再整单合并，避免把某一行内容覆盖到整张表单 */
const EXTENDED_FORM_LEVEL_PROPS = []
const EXTENDED_READONLY_PROPS = new Set(['formNo', 'model'])

/** 导入模板样例值（与填写列 prop 对齐） */
const IMPORT_COL_SAMPLES = {
  formNo: '260721001',
  model: '260-0001',
  urgencyLevel: '一般',
  warehouseLocation: '9030',
  actualSuzhouDate: '2026/07/21',
  arriveThailandDate: '2026/07/25',
  waybillNo: 'SF123456',
  oaNo: 'OA-001',
  mcSyncNotice: '已通知',
  project: 'ProjectA',
  projectNo: 'PA001',
  productGroup: 'GroupA',
  poSample: 'PO',
  version: 'A1',
  description: '样例物料',
  boxCount: '1',
  quantityPc: '100',
  receiver: 'Tom',
  pmc: 'Jerry',
  outsourceStaff: 'Alice',
  remark: '',
  typeName: '量产',
  quarter: 'Q3',
  productName: '示例品名'
}

function toImportColumns(cols) {
  return (cols || []).map(col => ({
    key: col.prop,
    label: col.required ? `${col.label}*` : col.label,
    sample: IMPORT_COL_SAMPLES[col.prop] ?? '',
    minWidth: Math.max(80, Number(col.width) || 100),
    date: OUT_TH_DATE_PROPS.has(col.prop),
    listOptions: col.prop === 'urgencyLevel'
      ? [...OUT_TH_URGENCY_OPTIONS]
      : (col.prop === 'poSample' ? [...PO_SAMPLE_OPTIONS] : undefined)
  }))
}

function getOutThDateColumnLabel(prop) {
  const col = UNIFIED_COLUMNS.find(c => c.prop === prop)
  return col?.label || prop
}

function isValidOutThDateParts(year, month, day) {
  if (!Number.isInteger(year) || !Number.isInteger(month) || !Number.isInteger(day)) return false
  if (month < 1 || month > 12 || day < 1) return false
  const dt = new Date(year, month - 1, day)
  return dt.getFullYear() === year && dt.getMonth() === month - 1 && dt.getDate() === day
}

function formatOutThDateParts(year, month, day) {
  return `${year}/${String(month).padStart(2, '0')}/${String(day).padStart(2, '0')}`
}

function preprocessOutThDateText(raw) {
  let text = String(raw ?? '').trim()
  if (!text) return ''
  text = text.replace(/^\uFEFF/, '')
  text = text.replace(/[０-９]/g, ch => String.fromCharCode(ch.charCodeAt(0) - 0xFEE0))
  text = text.replace(/[／∕]/g, '/')
  // 去掉时间：2025/06/01 00:00:00、2025-06-01T00:00:00
  text = text.replace(/[T\s]+\d{1,2}:\d{2}(:\d{2})?(\.\d+)?(\s*(Z|[+-]\d{2}:?\d{2}))?$/i, '').trim()
  return text
}

/**
 * Excel 日序列：仅认约 1995–2064（35000–60000），避免把年份 2025 当成序列变成 1905/07/17。
 * 正确例：45809 → 2025/06/01。
 */
function tryParseExcelSerialDate(text) {
  const n = Number(String(text).trim())
  if (!Number.isFinite(n)) return null
  const serial = Math.round(n)
  if (serial < 35000 || serial > 60000) return null
  const base = new Date(Date.UTC(1899, 11, 30))
  const dt = new Date(base.getTime() + serial * 86400000)
  const year = dt.getUTCFullYear()
  const month = dt.getUTCMonth() + 1
  const day = dt.getUTCDate()
  if (year < 1995 || year > 2064) return null
  return { year, month, day }
}

/**
 * 解析并规范为 YYYY/MM/DD。
 * allowExcelSerial 仅粘贴时开启；列表展示/保存/静默规范化时关闭。
 */
function tryNormalizeOutThDate(raw, options = {}) {
  const allowExcelSerial = options.allowExcelSerial === true
  const text = preprocessOutThDateText(raw)
  if (!text) return { ok: true, value: '', normalized: true }

  const strict = text.match(/^(\d{4})\/(\d{2})\/(\d{2})$/)
  if (strict) {
    const y = +strict[1]
    const m = +strict[2]
    const d = +strict[3]
    if (isValidOutThDateParts(y, m, d)) return { ok: true, value: text, normalized: true }
    return { ok: false, value: text, message: `「${text}」不是有效的 YYYY/MM/DD 日期` }
  }

  // 2025/6/1、2025-06-01、2025年6月1日
  const loose = text.match(/^(\d{4})[\/\-年.](\d{1,2})[\/\-月.](\d{1,2})日?$/)
  if (loose) {
    const y = +loose[1]
    const m = +loose[2]
    const d = +loose[3]
    if (isValidOutThDateParts(y, m, d)) {
      const formatted = formatOutThDateParts(y, m, d)
      return { ok: true, value: formatted, normalized: formatted !== text, from: text }
    }
    return { ok: false, value: text, message: `「${text}」不是有效日期，请使用 YYYY/MM/DD（如 2026/07/13）` }
  }

  // 仅年月：强转为该月 1 日，如 2025/06 → 2025/06/01
  const ymOnly = text.match(/^(\d{4})[\/\-年.](\d{1,2})月?$/)
  if (ymOnly) {
    const y = +ymOnly[1]
    const m = +ymOnly[2]
    if (isValidOutThDateParts(y, m, 1)) {
      const formatted = formatOutThDateParts(y, m, 1)
      return {
        ok: true,
        value: formatted,
        normalized: true,
        from: text,
        coercedYm: true,
        message: `「${text}」已强转为 ${formatted}（缺日默认 01）`
      }
    }
    return { ok: false, value: text, message: `「${text}」年月无效，请使用 YYYY/MM/DD` }
  }

  if (/^\d{4}$/.test(text)) {
    const y = +text
    if (y >= 1900 && y <= 2100) {
      return {
        ok: false,
        value: text,
        message: `「${text}」不完整，禁止录入；请填写完整日期 YYYY/MM/DD（如 ${y}/01/01）`
      }
    }
  }

  if (allowExcelSerial && /^\d+(\.\d+)?$/.test(text)) {
    const parts = tryParseExcelSerialDate(text)
    if (parts && isValidOutThDateParts(parts.year, parts.month, parts.day)) {
      const formatted = formatOutThDateParts(parts.year, parts.month, parts.day)
      return { ok: true, value: formatted, normalized: true, from: text, excelSerial: true }
    }
    // 数字过小（如纯年份当成序列）一律拒绝，不写入
    return {
      ok: false,
      value: text,
      message: `「${text}」不是完整日期或合法 Excel 日期序列，禁止录入；请使用 YYYY/MM/DD`
    }
  }

  return { ok: false, value: text, message: `「${text}」不是 YYYY/MM/DD 格式（示例：2026/07/13），禁止录入` }
}

function displayOutThDate(value) {
  const text = String(value ?? '').trim()
  if (!text) return ''
  const result = tryNormalizeOutThDate(text, { allowExcelSerial: false })
  // 合法才正常展示；非法（如仅「2025」）原样标红，便于改
  return result.ok ? result.value : text
}

function isInvalidOutThDate(value) {
  const text = String(value ?? '').trim()
  if (!text) return false
  return !tryNormalizeOutThDate(text, { allowExcelSerial: false }).ok
}

function outThDateTitle(value) {
  const text = String(value ?? '').trim()
  if (!text) return ''
  const result = tryNormalizeOutThDate(text, { allowExcelSerial: false })
  if (result.ok) return result.value
  return result.message || '日期格式无效，应为 YYYY/MM/DD'
}

function isOutThDateColumn(prop) {
  return OUT_TH_DATE_PROPS.has(prop)
}

function isOutThDateTimeColumn(prop) {
  return OUT_TH_DATETIME_PROPS.has(prop)
}

function normalizeOutThRowDates(row, { silent = false } = {}) {
  OUT_TH_DATE_PROPS.forEach(prop => {
    const v = row?.[prop]
    if (!String(v ?? '').trim()) return
    const result = tryNormalizeOutThDate(v, { allowExcelSerial: false })
    if (result.ok) {
      row[prop] = result.value
    } else if (!silent) {
      ElMessage.error(`${getOutThDateColumnLabel(prop)}：${result.message}`)
    }
  })
}

/** 填写/粘贴：可强转则写入规范值；否则清空并提示，禁止留下不完整日期 */
function assignPastedDateCell(row, prop, rawValue, rowNo) {
  const label = getOutThDateColumnLabel(prop)
  const prefix = rowNo ? `第 ${rowNo} 行「${label}」` : `「${label}」`
  const raw = preprocessOutThDateText(rawValue)
  if (!raw) {
    row[prop] = ''
    return true
  }
  const result = tryNormalizeOutThDate(rawValue, { allowExcelSerial: true })
  if (!result.ok) {
    row[prop] = ''
    ElMessage.error(`${prefix}：${result.message}`)
    return false
  }
  row[prop] = result.value
  if (result.excelSerial) {
    ElMessage.info(`${prefix}：已将 Excel 日期序列「${result.from}」转换为 ${result.value}`)
  } else if (result.coercedYm) {
    ElMessage.info(`${prefix}：${result.message}`)
  } else if (result.normalized && result.from && result.from !== result.value) {
    ElMessage.info(`${prefix}：已自动转换为 ${result.value}`)
  } else if (result.normalized && preprocessOutThDateText(rawValue) !== result.value) {
    ElMessage.info(`${prefix}：已自动转换为 ${result.value}`)
  }
  return true
}

function validateRowsDateFormat(rows) {
  const errors = []
  rows.forEach((row, idx) => {
    OUT_TH_DATE_PROPS.forEach(prop => {
      const v = row?.[prop]
      if (!String(v ?? '').trim()) return
      const result = tryNormalizeOutThDate(v, { allowExcelSerial: false })
      if (!result.ok) {
        errors.push(`第 ${idx + 1} 行「${getOutThDateColumnLabel(prop)}」：${result.message}`)
        row[prop] = ''
      } else {
        row[prop] = result.value
      }
    })
  })
  return errors
}

function onFillDatePickerMouseDown(event, rowIndex, colIndex, prop) {
  // 必须早于 input blur 的延时逻辑，否则编辑态被卸掉、选不到日期
  fillDatePickerOpen.value = true
  // 日历图标上的 mousedown 被 stop，不会冒泡到 cell；这里显式定位到本行，避免写到上一编辑行
  if (rowIndex != null && colIndex != null) {
    startFillEdit(rowIndex, colIndex, prop, false)
  }
}

function onFillDateCellMouseDown(event, rowIndex, colIndex, prop) {
  fillSelectingDrag.value = false
  if (event.target?.closest?.('.cell-date-picker') || event.target?.closest?.('.el-input__prefix')) {
    fillDatePickerOpen.value = true
  }
  startFillEdit(rowIndex, colIndex, prop, true)
}

function onFillDatePickerVisible(open) {
  fillDatePickerOpen.value = !!open
}

function onFillDateBlur(row, prop) {
  // 点日历图标时 input 会先 blur；日历打开期间不要结束编辑（否则选择器被卸掉）
  const blurredRowIdx = fillEditingCell.value.rowIndex
  const blurredColIdx = fillEditingCell.value.colIndex
  window.setTimeout(() => {
    if (fillDatePickerOpen.value) return
    const active = document.activeElement
    if (
      active?.closest?.('.cell-date-edit')
      || active?.closest?.('.out-th-fill-date-popper')
    ) {
      return
    }
    if (document.querySelector('.out-th-fill-date-popper')) return

    // 已切到别的单元格则忽略这次滞后 blur
    if (
      fillEditingCell.value.rowIndex !== blurredRowIdx
      || fillEditingCell.value.colIndex !== blurredColIdx
    ) {
      return
    }
    const editingProp = fillColumns.value[fillEditingCell.value.colIndex]?.prop
    if (fillEditingCell.value.rowIndex < 0 || editingProp !== prop) return

    const rowIdx = fillEditingCell.value.rowIndex
    const target = fillRows.value[rowIdx] || row
    const val = target?.[prop]
    const raw = String(val ?? '').trim()
    if (!raw) {
      target[prop] = ''
      stopFillEdit()
      return
    }
    const result = tryNormalizeOutThDate(val, { allowExcelSerial: true })
    if (!result.ok) {
      ElMessage.error(`${getOutThDateColumnLabel(prop)}：${result.message}`)
      target[prop] = ''
    } else {
      target[prop] = result.value
      if (result.coercedYm || result.excelSerial || (result.normalized && result.from && result.from !== result.value)) {
        ElMessage.info(`${getOutThDateColumnLabel(prop)}：已转换为 ${result.value}`)
      }
    }
    stopFillEdit()
  }, 220)
}

/** 日历选中：必须写入本行（模板传入的 row），不可用 editingCell（点日历图标时可能仍是上一行） */
function onFillDatePicked(row, prop, value) {
  fillDatePickerOpen.value = false
  const target = row
  if (!target) return

  let next = ''
  if (value instanceof Date && !Number.isNaN(value.getTime())) {
    next = formatOutThDateParts(value.getFullYear(), value.getMonth() + 1, value.getDate())
  } else {
    next = String(value ?? '').trim()
  }
  if (!next) {
    target[prop] = ''
    touchFillCell(target, prop)
    stopFillEdit()
    return
  }
  const result = tryNormalizeOutThDate(next, { allowExcelSerial: false })
  if (!result.ok) {
    ElMessage.error(`${getOutThDateColumnLabel(prop)}：${result.message}`)
    target[prop] = ''
  } else {
    target[prop] = result.value
  }
  touchFillCell(target, prop)
  stopFillEdit()
}

/** 仅当已是合法日期时回填给日历，避免半成品键入被清掉 */
function fillDatePickerValue(raw) {
  const result = tryNormalizeOutThDate(raw, { allowExcelSerial: false })
  return result.ok && result.value ? result.value : null
}

function finishFillCellAndMoveNext(row, prop, rowIndex, colIndex) {
  if (isFillDateColumn(prop)) {
    onFillDateBlur(row, prop)
  } else {
    if (isFillCustomsColumn(prop)) {
      const v = String(row[prop] ?? '').trim()
      row[prop] = OUT_TH_CUSTOMS_OPTIONS.includes(v) ? v : (v.includes('有') ? '有' : (v.includes('无') ? '无' : v))
    }
    if (isFillUrgencyColumn(prop)) {
      const v = String(row[prop] ?? '').trim()
      if (OUT_TH_URGENCY_OPTIONS.includes(v)) row[prop] = v
      else if (v.includes('高')) row[prop] = '高'
      else if (v.includes('中')) row[prop] = '中'
      else if (v.includes('一般') || v.includes('普通') || v.includes('低')) row[prop] = '一般'
    }
    stopFillEdit()
  }
  moveToFillNextCell(rowIndex, colIndex, true)
  if (fillShowMaterialAutofill.value) {
    nextTick(() => { autofillFillRowsByModel() })
  }
}

function cloneFillRowsWithNormalizedDates(rows) {
  return rows.map(r => {
    const copy = { ...r }
    OUT_TH_DATE_PROPS.forEach(prop => {
      if (String(copy[prop] ?? '').trim()) {
        const res = tryNormalizeOutThDate(copy[prop], { allowExcelSerial: false })
        if (res.ok) copy[prop] = res.value
      }
    })
    return copy
  })
}

const OUT_TH_STATUS_OPTIONS = ['待办', '已外发', '结案']
const OUT_TH_CUSTOMS_OPTIONS = ['有', '无']
const OUT_TH_REQUIRED_PROPS = new Set(['warehouseLocation', 'actualSuzhouDate', 'project', 'projectNo', 'poSample', 'model', 'version', 'quantityPc'])
const EXTENDED_REQUIRED_PROPS = new Set(['formNo', 'model', 'version', 'poSample', 'waybillNo'])
const OUT_TH_URGENCY_OPTIONS = ['高', '中', '一般']

/** 参考 DemandPlan：以笔记本 1280 为基准缩放列宽；表头文字+排序+筛选不可压缩 */
const OUT_TH_LAYOUT_REF = 1280
/**
 * 表头控件预留：单元格左右内边距 + 排序 + 筛选 + 间距。
 * 宁可略宽，避免中文标题与图标重合。
 */
const OUT_TH_HEADER_CELL_PAD = 24
const OUT_TH_HEADER_SORT = 16
const OUT_TH_HEADER_FILTER = 20
const OUT_TH_HEADER_GAP = 10
const OUT_TH_HEADER_CHROME = OUT_TH_HEADER_CELL_PAD + OUT_TH_HEADER_SORT + OUT_TH_HEADER_FILTER + OUT_TH_HEADER_GAP
function estimateHeaderMinWidth(col) {
  const label = String(col?.label || '')
  if (!label) return 72
  let textW = 0
  for (const ch of label) {
    // 13px 表头字号下，汉字按 14、半角按 8 估宽
    textW += /[\u4e00-\u9fff]/.test(ch) ? 15 : 8.5
  }
  const tipW = col?.tip ? 16 : 0
  return Math.ceil(textW + tipW + OUT_TH_HEADER_CHROME + 4)
}
const layoutViewportWidth = ref(typeof window !== 'undefined' ? window.innerWidth : OUT_TH_LAYOUT_REF)
function outThLayoutScale() {
  const w = layoutViewportWidth.value || OUT_TH_LAYOUT_REF
  return Math.min(1.04, Math.max(0.85, w / OUT_TH_LAYOUT_REF))
}
function getAdaptiveColumnWidth(col, options = {}) {
  const base = Number(col?.width) || 100
  const headerFloor = options.ignoreHeaderFloor ? 0 : estimateHeaderMinWidth(col)
  let n = Math.round(base * outThLayoutScale())
  const floor = Math.max(
    typeof options.floor === 'number' ? options.floor : 64,
    headerFloor
  )
  n = Math.max(floor, n)
  if (typeof options.max === 'number') n = Math.min(Math.max(options.max, headerFloor || floor), n)
  return n
}

/** 物料列表列宽：配置值再减 10，且不强制表头最小宽（否则改 width 几乎无效） */
function getDetailListColumnWidth(col) {
  const base = Math.max(40, (Number(col?.width) || 100) - 10)
  return getAdaptiveColumnWidth({ ...col, width: base }, { ignoreHeaderFloor: true, floor: 48 })
}
const DETAIL_FLEX_PROPS = new Set(['description', 'remark'])
const TODO_FLEX_PROPS = new Set(['description', 'remark'])
function isDetailFlexColumn(col) {
  return DETAIL_FLEX_PROPS.has(col?.prop)
}
function isTodoFlexColumn(col) {
  return TODO_FLEX_PROPS.has(col?.prop)
}
function getSlicerOptionCols(options) {
  const list = Array.isArray(options) ? options : []
  const count = list.length
  if (count <= 1) return 1
  const maxLen = Math.max(...list.map(opt => String(opt ?? '').trim().length), 0)
  // 文案短（≤3 字）且至少 2 项 → 两列；文案长 → 一列，避免挤字
  if (maxLen <= 3) return 2
  return 1
}
function sumFixedTableWidth(columns, flexProps, leadingWidth = 0) {
  let sum = leadingWidth
  columns.forEach(col => {
    if (flexProps.has(col?.prop)) {
      sum += getAdaptiveColumnWidth(col, { floor: 96 })
    } else {
      sum += getAdaptiveColumnWidth(col)
    }
  })
  return sum
}
const detailTableMinWidth = computed(() => sumFixedTableWidth(
  DETAIL_COLUMNS,
  DETAIL_FLEX_PROPS,
  getAdaptiveColumnWidth({ width: 148 })
))
const todoTableMinWidth = computed(() => sumFixedTableWidth(
  TODO_COLUMNS,
  TODO_FLEX_PROPS,
  getAdaptiveColumnWidth({ width: 148 })
))

/** 表格可视区域宽度：用于列宽缩放 */
const tableLayoutWidth = ref(0)

let outThResizeTimer = null
let outThTableWrapObserver = null
const observedTableWraps = new Set()

function resolveOutThLedgerLayoutTargets() {
  const tab = String(activeTab.value || '')
  const onForm = tab === 'form' || tab === 'formClosed' || tab === 'todo'
  if (onForm) {
    return {
      container: formTableContainerRef.value,
      wrap: formTableWrapRef.value,
      pagination: formPaginationRef.value,
      tableRef: formTableRef.value
    }
  }
  return {
    container: detailTableContainerRef.value,
    wrap: detailTableWrapRef.value,
    pagination: detailPaginationRef.value,
    tableRef: detailTableRef.value
  }
}

function updateOutThTableLayout() {
  const { container, wrap, pagination, tableRef } = resolveOutThLedgerLayoutTargets()
  if (!container) return
  // v-show 隐藏时 clientHeight 为 0，勿用其 rect 回退成整窗高度（会裁掉横向滚动条）
  if (container.clientHeight <= 0) return

  if (wrap) {
    const wrapW = wrap.clientWidth
    if (wrapW > 0 && tableLayoutWidth.value !== wrapW) {
      tableLayoutWidth.value = wrapW
    }
    if (wrapW > 0 && layoutViewportWidth.value !== wrapW) {
      layoutViewportWidth.value = wrapW
    }
  }

  const containerRect = container.getBoundingClientRect()
  const paginationH = pagination?.getBoundingClientRect().height ?? 0
  const bottomGap = 6

  const hFromContainer = Math.floor(container.clientHeight - paginationH)
  const hFromViewport = Math.floor(window.innerHeight - containerRect.top - paginationH - bottomGap)

  let h = hFromContainer
  if (hFromViewport > 0) {
    h = hFromContainer > 0 ? Math.min(hFromContainer, hFromViewport) : hFromViewport
  }
  if (h <= 0) return
  if (outThTableHeight.value !== h) {
    outThTableHeight.value = h
  }
  nextTick(() => {
    nextTick(() => {
      tableRef?.doLayout?.()
    })
  })
}

function observeOutThTableWraps() {
  if (typeof ResizeObserver === 'undefined') return
  if (!outThTableWrapObserver) {
    outThTableWrapObserver = new ResizeObserver(() => {
      updateOutThTableLayout()
    })
  }
  ;[
    formTableContainerRef.value,
    formTableWrapRef.value,
    formPaginationRef.value,
    detailTableContainerRef.value,
    detailTableWrapRef.value,
    detailPaginationRef.value
  ].forEach(el => {
    if (el && !observedTableWraps.has(el)) {
      outThTableWrapObserver.observe(el)
      observedTableWraps.add(el)
    }
  })
}

function scheduleOutThLayoutRefresh() {
  if (typeof window === 'undefined') return
  clearTimeout(outThResizeTimer)
  outThResizeTimer = window.setTimeout(() => {
    updateOutThTableLayout()
  }, 100)
}

/** 外发单详细 / 待办 共用切片器（物料必须有单号，不再筛「有无表单」） */
const OUT_TH_SLICER_FIELDS = [
  { key: 'status', label: '状态' },
  { key: 'urgencyLevel', label: '紧急程度' },
  { key: 'customsInfo', label: '报关资料' }
]
const OUT_TH_DETAIL_SLICER_FIELDS = [
  { key: 'status', label: '状态' },
  { key: 'urgencyLevel', label: '紧急程度' },
  { key: 'customsInfo', label: '报关资料' }
]

/** 表格 body 高度：容器高度 − 底部分页栏，并与视口底部对齐 */
const outThTableHeight = ref(400)
const formTableContainerRef = ref(null)
const formTableWrapRef = ref(null)
const formPaginationRef = ref(null)
const detailTableContainerRef = ref(null)
const detailTableWrapRef = ref(null)
const detailPaginationRef = ref(null)
const todoTableContainerRef = ref(null)
const todoTableWrapRef = ref(null)
const todoPaginationRef = ref(null)

function ymdFromPickerTime(time) {
  if (!(time instanceof Date) || Number.isNaN(time.getTime())) return ''
  const y = time.getFullYear()
  const m = String(time.getMonth() + 1).padStart(2, '0')
  const d = String(time.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function parseYmd(ymd) {
  const t = String(ymd || '').replace(/\//g, '-').trim().slice(0, 10)
  return /^\d{4}-\d{2}-\d{2}$/.test(t) ? t : ''
}

/** 开始日期不能晚于结束日期 */
function disableStartAfterEnd(time) {
  const end = parseYmd(monthEnd.value)
  if (!end) return false
  return ymdFromPickerTime(time) > end
}

/** 结束日期不能早于开始日期 */
function disableEndBeforeStart(time) {
  const start = parseYmd(monthStart.value)
  if (!start) return false
  return ymdFromPickerTime(time) < start
}

function onDateBoundChange() {
  if (!authenticated.value) return
  if (!monthStart.value || !monthEnd.value) return
  if (monthStart.value > monthEnd.value) {
    monthEnd.value = monthStart.value
  }
  queryData()
}

/** 建单/保存等仍要 YYYY-MM 的 fallbackMonth */
function toFallbackMonth(dateOrMonth) {
  const t = String(dateOrMonth || '').replace(/\//g, '-').trim()
  const m = t.match(/^(\d{4}-\d{2})/)
  return m ? m[1] : ''
}

/** 默认：前三个月月初 → 后三个月末 */
function buildDefaultMonthRange() {
  const now = new Date()
  const prev = new Date(now.getFullYear(), now.getMonth() - 3, 1)
  const next = new Date(now.getFullYear(), now.getMonth() + 4, 0)
  const fmt = (d) =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  return [fmt(prev), fmt(next)]
}

const loading = ref(false)
/** 各类提交锁：按钮 loading + 函数入口防重入，避免连点重复建单/保存 */
const fillDialogSaving = ref(false)
/** 保存成功后允许关闭（绕过 saving 中 before-close 拦截） */
const fillDialogForceClose = ref(false)
const formEditorSaving = ref(false)
const todoActionSaving = ref(false)
const deleteFormSaving = ref(false)
const authenticated = ref(false)
const authUsername = ref('')
/** 超级管理员：文件库 admin，或本页授权的 super_admin；可「权限管控」 */
const authIsManager = ref(false)
/** 能力 flag：来自 /page-admins/me（角色权限矩阵） */
const canCreateMaterial = ref(false)
const canManageOutTh = ref(false) // changeStatus
const formRemarkEditingId = ref(null)
const formRemarkDraft = ref('')
const formRemarkSaving = ref(false)
const canDeleteOutTh = ref(false)
const canSplitMergeForm = ref(false)
const canExport = ref(false)
const canFormEdit = ref(false)
const canEditUrgencyFlag = ref(false)
const canCreateFormFromMaterials = ref(false)
const canExtendedEntry = ref(false)
const canViewBlocked = ref(false)
const canEditBlocked = ref(false)
const canViewCustoms = ref(false)
const canEditCustomsModels = ref(false)
const customsPendingCount = ref(0)
const customsPendingBadgeCount = computed(() => Math.max(0, Number(customsPendingCount.value) || 0))
const canViewWarehouse = ref(false)
const canEditWarehouse = ref(false)
const canAccessFiles = ref(false)
const canAccessTodo = ref(false)
/** 查看角色标记（展示用；具体能力以矩阵为准） */
const isViewer = ref(false)
/** PMC 角色（不含超级管理员） */
const isPmc = ref(false)
/** PMC：创建人默认筛「自己」是否已初始化（用户放开后不再强制改回） */
const pmcFormCreatorFilterInitialized = ref(false)
/** 权限管控入口 */
const canGrantRoles = ref(false)
function canEditUrgency(row) {
  if (!row) return false
  if (normalizeOutThStatus(row.status) === '结案') return false
  return canEditUrgencyFlag.value
}
const pageAdminVisible = ref(false)
const guideVisible = ref(false)
const guideSection = ref('')
const deleteFormDialogVisible = ref(false)
const deleteFormTarget = ref(null)

function openGuide(section = '') {
  const map = {
    'g-life': 'g-map',
    'g-mind': 'g-map',
    'g-mind-detail': 'g-map',
    'g-pages': 'g-zones',
    'g-menu': 'g-zones',
    'g-list': 'g-howto',
    'g-create': 'g-howto',
    'g-flow': 'g-howto',
    'g-extended': 'g-howto',
    'g-merge': 'g-howto',
    'g-faq': 'g-howto',
    'g-todo': 'g-status',
    'g-delete': 'g-howto',
    'g-customs': 'g-howto',
    'g-files': 'g-howto',
    'g-export': 'g-howto',
    'g-maintain': 'g-howto',
    'g-logic': 'g-objects',
    'g-role': 'g-role',
    'g-status': 'g-status'
  }
  const raw = String(section || '').trim()
  guideSection.value = map[raw] || raw || 'g-map'
  guideVisible.value = true
}

let guideFocusTimer = null
function clearGuideFocusPulse() {
  document.querySelectorAll('.guide-focus-pulse').forEach(el => el.classList.remove('guide-focus-pulse'))
  if (guideFocusTimer) {
    clearTimeout(guideFocusTimer)
    guideFocusTimer = null
  }
}

function pulseGuideTarget(selector, tip) {
  clearGuideFocusPulse()
  const el = typeof selector === 'string' ? document.querySelector(selector) : selector
  if (!el) {
    if (tip) ElMessage.info(tip)
    return false
  }
  el.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'nearest' })
  el.classList.add('guide-focus-pulse')
  guideFocusTimer = setTimeout(() => {
    el.classList.remove('guide-focus-pulse')
    guideFocusTimer = null
  }, 2800)
  return true
}

async function onGuideFocusAction(action) {
  guideVisible.value = false
  await nextTick()
  await new Promise(r => setTimeout(r, 120))

  const key = String(action || '').trim()
  if (key === 'status') {
    if (!canManageOutTh.value) {
      ElMessage.error('当前账号无更改状态权限')
      return
    }
    setViewTab('form')
    await nextTick()
    pulseGuideTarget('[data-guide="changeStatus"]', '请到「表单」页工具栏点「更改状态」')
    return
  }
  if (key === 'create') {
    if (!canCreateMaterial.value && !canSplitMergeForm.value) {
      ElMessage.error('当前账号无建单权限')
      return
    }
    setViewTab('detail')
    await nextTick()
    pulseGuideTarget('[data-guide="addMaterial"]', '请到侧栏点「新增物料」，保存后自动生成单号')
    return
  }
  if (key === 'extended') {
    if (!canExtendedEntry.value) {
      ElMessage.error('当前账号无扩展录入权限')
      return
    }
    setViewTab('detail')
    await nextTick()
    if (!pulseGuideTarget('[data-guide="batchExtended"]')) {
      pulseGuideTarget('[data-guide="extendedEntry"]', '请到侧栏或物料列表工具栏找「扩展录入」')
    }
    return
  }
  if (key === 'merge') {
    if (!canSplitMergeForm.value) {
      ElMessage.error('当前账号无合单权限')
      return
    }
    setViewTab('form')
    await nextTick()
    pulseGuideTarget('[data-guide="mergeForm"]', '请到「表单」页工具栏点「合单」')
    return
  }
  if (key === 'split') {
    if (!canSplitMergeForm.value) {
      ElMessage.error('当前账号无拆单权限')
      return
    }
    setViewTab('form')
    await nextTick()
    pulseGuideTarget('[data-guide="splitForm"]', '请到「表单」页工具栏点「拆单」')
    return
  }
  if (key === 'customs') {
    if (!canViewCustoms.value) {
      ElMessage.error('当前账号无报关资料查看权限')
      return
    }
    await nextTick()
    if (!pulseGuideTarget('[data-guide="customs"]')) {
      openCustomsModelDialog()
    }
    return
  }
  if (key === 'todo') {
    if (!canAccessTodo.value) {
      ElMessage.error('当前账号无重点待办权限')
      return
    }
    setViewTab('form')
    await nextTick()
    pulseGuideTarget('[data-guide="pushTodo"]', '请到「表单」页工具栏点「加入重点待办」')
    return
  }
  if (key === 'delete-form') {
    setViewTab('form')
    await nextTick()
    pulseGuideTarget('[data-guide="formOps"]', '在「表单」操作列点「删除」')
    return
  }
}

const exportDialogVisible = ref(false)
const exportSaving = ref(false)

function openExportDialog() {
  if (!canExport.value) {
    ElMessage.error('当前账号无导出权限')
    return
  }
  exportDialogVisible.value = true
}

function parseExportFormNos(formNosText) {
  return Array.from(new Set(
    String(formNosText || '')
      .split(/[\r\n,;；，]+/)
      .map(v => String(v || '').trim())
      .filter(Boolean)
  ))
}

async function onExportConfirm({ startMonth, endMonth, sheets, formNosText }) {
  if (!canExport.value) {
    ElMessage.error('当前账号无导出权限')
    return
  }
  if (exportSaving.value) return
  exportSaving.value = true
  loading.value = true
  try {
    const formNos = parseExportFormNos(formNosText)
    await exportOutThAll({ startMonth, endMonth, sheets, formNos })
    const labelMap = Object.fromEntries(EXPORT_SHEET_OPTIONS.map(o => [o.key, o.label]))
    const names = (sheets || []).map(k => labelMap[k] || k).filter(Boolean).join('、')
    const scopeText = formNos.length ? `（筛选 ${formNos.length} 个单号）` : ''
    ElMessage.success(names ? `已导出：${names}${scopeText}` : `导出完成${scopeText}`)
    exportDialogVisible.value = false
  } catch (error) {
    ElMessage.error(formatApiError(error, '导出失败'))
  } finally {
    exportSaving.value = false
    loading.value = false
  }
}
const blockedModelVisible = ref(false)
const blockedAddVisible = ref(false)
const blockedModelLoading = ref(false)
const blockedModelSaving = ref(false)
const blockedModelRows = ref([])
const blockedModelDraft = ref('')
const blockedRemarkDraft = ref('')
const blockedEditId = ref(null)
const blockedEditModel = ref('')
const blockedEditRemark = ref('')
const blockedModelKeywordInput = ref('')
const blockedModelKeyword = ref('')
const blockedModelSelectedRows = ref([])
const blockedModelPage = reactive({ pageNum: 1, pageSize: 50 })
const blockedModelFilteredRows = computed(() => {
  const tokens = parseModelKeywordTokens(blockedModelKeyword.value)
  if (!tokens.length) return blockedModelRows.value
  const set = new Set(tokens.map(t => t.toLowerCase()))
  return blockedModelRows.value.filter(row => {
    const model = String(row?.model || '').trim().toLowerCase()
    return model && set.has(model)
  })
})
const blockedModelPagedRows = computed(() => {
  const start = (blockedModelPage.pageNum - 1) * blockedModelPage.pageSize
  return blockedModelFilteredRows.value.slice(start, start + blockedModelPage.pageSize)
})

const customsModelVisible = ref(false)
const customsAddVisible = ref(false)
const customsModelLoading = ref(false)
const customsModelSaving = ref(false)
const customsModelRows = ref([])
const customsModelDraft = ref('')
const customsEditId = ref(null)
const customsEditModel = ref('')
const customsEditProductName = ref('')
const customsModelKeywordInput = ref('')
const customsModelKeyword = ref('')
const customsModelSelectedRows = ref([])
const customsModelPage = reactive({ pageNum: 1, pageSize: 50 })
/** PMC 可提报新增；物料管理员可编辑确认 */
const canProposeCustomsModels = computed(() => canEditCustomsModels.value || (isPmc.value && canViewCustoms.value))
const customsPendingSelectedRows = computed(() =>
  customsModelSelectedRows.value.filter((r) => isCustomsPending(r))
)
const customsDeletableSelectedRows = computed(() =>
  customsModelSelectedRows.value.filter((r) => canDeleteCustomsRow(r))
)
const customsModelFilteredRows = computed(() => {
  const tokens = parseModelKeywordTokens(customsModelKeyword.value)
  if (!tokens.length) return customsModelRows.value
  const set = new Set(tokens.map(t => t.toLowerCase()))
  return customsModelRows.value.filter(row => {
    const model = String(row?.model || '').trim().toLowerCase()
    return model && set.has(model)
  })
})
const customsModelPagedRows = computed(() => {
  const start = (customsModelPage.pageNum - 1) * customsModelPage.pageSize
  return customsModelFilteredRows.value.slice(start, start + customsModelPage.pageSize)
})
/** 报关资料料号匹配集合（完整键 + 核心键），用于填写弹窗即时显示有/无 */
const customsModelKeySet = ref(new Set())

const WAREHOUSE_STATUS_OPTIONS = ['仓库启用', '仓库停用']
const CONFIG_LIST_PAGE_SIZES = [20, 50, 100, 200]
const warehouseLocationVisible = ref(false)
const warehouseAddVisible = ref(false)
const warehouseLocationLoading = ref(false)
const warehouseLocationSaving = ref(false)
const warehouseLocationRows = ref([])
const warehouseLocationKeywordInput = ref('')
const warehouseLocationKeyword = ref('')
const warehouseLocationSelectedRows = ref([])
const warehouseLocationPage = reactive({ pageNum: 1, pageSize: 50 })
const warehouseEditId = ref(null)
const warehouseEditForm = reactive({
  factoryCode: '',
  warehouseName: '',
  sapLocation: '',
  warehouseStatus: '仓库启用'
})
/** 仓位按 SAP 排序（仅随源数据变化，避免每次模糊查询重排） */
const warehouseLocationSortedRows = computed(() => {
  const rows = Array.isArray(warehouseLocationRows.value) ? [...warehouseLocationRows.value] : []
  rows.sort((a, b) => {
    const sa = String(a?.sapLocation ?? '').trim()
    const sb = String(b?.sapLocation ?? '').trim()
    const c = sa.localeCompare(sb, 'zh-CN', { numeric: true, sensitivity: 'base' })
    if (c !== 0) return c
    const fa = String(a?.factoryCode ?? '').trim()
    const fb = String(b?.factoryCode ?? '').trim()
    return fa.localeCompare(fb, 'zh-CN', { numeric: true, sensitivity: 'base' })
  })
  return rows
})
const warehouseLocationFilteredRows = computed(() => {
  const tokens = parseModelKeywordTokens(warehouseLocationKeyword.value)
  const rows = warehouseLocationSortedRows.value
  if (!tokens.length) return rows
  const set = new Set(tokens.map(t => t.toLowerCase()))
  return rows.filter(row => {
    const keys = [
      row.factoryCode,
      row.warehouseName,
      row.sapLocation
    ].map(v => String(v ?? '').trim().toLowerCase()).filter(Boolean)
    return keys.some(k => set.has(k))
  })
})
const warehouseLocationPagedRows = computed(() => {
  const start = (warehouseLocationPage.pageNum - 1) * warehouseLocationPage.pageSize
  return warehouseLocationFilteredRows.value.slice(start, start + warehouseLocationPage.pageSize)
})

function clampConfigListPage(page, total) {
  const size = Math.max(1, Number(page.pageSize) || 50)
  const maxPage = Math.max(1, Math.ceil(Math.max(0, total) / size) || 1)
  if (page.pageNum > maxPage) page.pageNum = maxPage
  if (page.pageNum < 1) page.pageNum = 1
}

function createConfigListKeywordBinder(inputRef, keywordRef, pageState) {
  const flush = (val = inputRef.value) => {
    keywordRef.value = String(val ?? '')
    pageState.pageNum = 1
  }
  return flush
}

const flushBlockedModelKeyword = createConfigListKeywordBinder(
  blockedModelKeywordInput, blockedModelKeyword, blockedModelPage
)
const flushCustomsModelKeyword = createConfigListKeywordBinder(
  customsModelKeywordInput, customsModelKeyword, customsModelPage
)
const flushWarehouseLocationKeyword = createConfigListKeywordBinder(
  warehouseLocationKeywordInput, warehouseLocationKeyword, warehouseLocationPage
)

watch(() => blockedModelFilteredRows.value.length, (total) => clampConfigListPage(blockedModelPage, total))
watch(() => customsModelFilteredRows.value.length, (total) => clampConfigListPage(customsModelPage, total))
watch(() => warehouseLocationFilteredRows.value.length, (total) => clampConfigListPage(warehouseLocationPage, total))
watch(() => blockedModelPage.pageSize, () => { blockedModelPage.pageNum = 1 })
watch(() => customsModelPage.pageSize, () => { customsModelPage.pageNum = 1 })
watch(() => warehouseLocationPage.pageSize, () => { warehouseLocationPage.pageNum = 1 })
const importDialogVisible = ref(false)
const importDialogSaving = ref(false)
const importDialogType = ref('')
const importExcelDialogRef = ref(null)
/** 扩展录入 Excel：最近一次「选择单号导出」允许导入的单号集合 */
const extendedImportAllowedFormNos = ref(new Set())
/** 扩展录入 Excel：导出时的明细底稿（按行ID / 退化键），导入时用于校验与回写 _lineId */
const extendedImportBaseByLineId = ref(new Map())
const extendedImportBaseByFallbackKey = ref(new Map())

const fileRecordVisible = ref(false)
const fileRecordLoading = ref(false)
const fileRecordUploading = ref(false)
const fileRecordRows = ref([])
const fileRecordRemark = ref('')
const activeTab = ref('form')
const _defaultMonths = buildDefaultMonthRange()
const monthStart = ref(_defaultMonths[0])
const monthEnd = ref(_defaultMonths[1])
const monthRange = computed(() => [monthStart.value, monthEnd.value])

const detailRows = ref([])
const formRows = ref([])
const formShareVisible = ref(false)
const formShareLoading = ref(false)
const formShareSaving = ref(false)
const formShareTarget = ref(null)
const formShareUsernames = ref([])
const formShareUserOptions = ref([])
const formShareSelectRef = ref(null)
const selectedFormRows = ref([])
const formPage = reactive({ pageNum: 1, pageSize: 50 })
const formEditorVisible = ref(false)
const formEditorMode = ref('create')
const formEditorInitial = ref(null)
const formEditorCanEdit = computed(() => {
  if (formEditorMode.value === 'create') return true
  return formEditorInitial.value ? canOperateForm(formEditorInitial.value) : false
})
const formDrawerVisible = ref(false)
const formDrawerForm = ref(null)
const formDrawerLogs = ref([])
const formDrawerLogsLoading = ref(false)
const formDrawerOpLogs = ref([])
const formDrawerOpLogsLoading = ref(false)
const formDrawerNoTrace = ref(null)
const formDrawerNoTraceLoading = ref(false)
const formSplitVisible = ref(false)
const formSplitForm = ref(null)
const formSplitSaving = ref(false)
const formMergeVisible = ref(false)
const formMergeForms = ref([])
const formMergeSaving = ref(false)
const todoRows = ref([])
const fillDialogVisible = ref(false)
/** 从列表「操作」进入的单行修改：保存时走 PUT 单条更新，不整月覆盖 */
const fillIsSingleRowEdit = ref(false)
/** 从顶栏「新增」进入：保存时走 POST 单条新增，不整月覆盖 */
const fillIsSingleRowCreate = ref(false)
/** 表单编辑（表格模式）时保留单头，保存写回 updateForm */
const fillFormEditMeta = ref(null)
/** 填写弹窗表头列宽：紧凑展示，避免单行撑得过宽 */
const FILL_DIALOG_COL_WIDTH = {
  urgencyLevel: 72,
  warehouseLocation: 112,
  actualSuzhouDate: 88,
  arriveThailandDate: 88,
  waybillNo: 92,
  customsInfo: 72,
  project: 140,
  projectNo: 100,
  poSample: 92,
  model: 100,
  version: 52,
  description: 160,
  boxCount: 56,
  quantityPc: 64,
  receiver: 72,
  pmc: 64,
  outsourceStaff: 72,
  remark: 96,
  typeName: 72,
  quarter: 64,
  oaNo: 88,
  mcSyncNotice: 120,
  productGroup: 88,
  formNo: 100,
  status: 72
}
const fillIndexColW = 40
const fillActionColW = 50
/** 填写弹窗列宽拖拽覆盖（prop → px） */
const fillColWidths = reactive({})
const FILL_COL_MIN_WIDTH = 48
const fillColResizeState = {
  active: false,
  prop: '',
  startX: 0,
  startWidth: 0
}

function getFillHeaderColWidthPx(col) {
  const prop = col?.prop
  if (prop && fillColWidths[prop] != null) {
    return fillColWidths[prop]
  }
  if (prop && FILL_DIALOG_COL_WIDTH[prop] != null) {
    return FILL_DIALOG_COL_WIDTH[prop]
  }
  const base = Number(col?.width) || 96
  return Math.max(56, Math.round(base * 0.68))
}

function startFillColResize(prop, event) {
  if (!prop) return
  const col = fillColumns.value.find(c => c.prop === prop)
  fillColResizeState.active = true
  fillColResizeState.prop = prop
  fillColResizeState.startX = event.clientX
  fillColResizeState.startWidth = getFillHeaderColWidthPx(col || { prop })
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  window.addEventListener('mousemove', onFillColResizeMove)
  window.addEventListener('mouseup', onFillColResizeUp)
}

function onFillColResizeMove(event) {
  if (!fillColResizeState.active) return
  const delta = event.clientX - fillColResizeState.startX
  const next = Math.max(FILL_COL_MIN_WIDTH, Math.round(fillColResizeState.startWidth + delta))
  fillColWidths[fillColResizeState.prop] = next
}

function onFillColResizeUp() {
  fillColResizeState.active = false
  fillColResizeState.prop = ''
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  window.removeEventListener('mousemove', onFillColResizeMove)
  window.removeEventListener('mouseup', onFillColResizeUp)
}

const fillRows = ref([])
const fillPageNum = ref(1)
const fillPageSize = ref(100)
const fillDialogMode = ref('create')
const fillEditingCell = ref({ rowIndex: -1, colIndex: -1 })
const fillSelectedCell = ref({ rowIndex: 0, colIndex: 0 })
/** 框选锚点；与 fillSelectedCell 组成矩形选区 */
const fillSelectionAnchor = ref({ rowIndex: 0, colIndex: 0 })
const fillSelectingDrag = ref(false)
/** Ctrl+V 按下时冻结的选区，避免聚焦切换把多行选中冲成单格 */
let fillPasteSelectionSnapshot = null
const fillCellInput = ref(null)
/** 日历面板打开时禁止因 input blur 卸载编辑态 */
const fillDatePickerOpen = ref(false)
const fillTableWrapper = ref(null)
const FILL_HISTORY_MAX = 30
const fillUndoStack = ref([])
/** 自动获取时缺料号：闪烁提示的行号集合 */
const fillFlashRows = ref(new Set())
const fillFlashProp = ref('')
let fillFlashTimer = null
const fillModelGuideVisible = ref(false)
const fillModelGuideStyle = ref({})
const fillModelGuideBelow = ref(false)
let fillEditHistorySaved = false
/** 单元格编辑开始时的值，用于判断是否真正改过 */
let fillEditStartValue = null
/** 扩展录入字段改动序号，同单号表头字段按最近改动合并 */
let fillTouchSeq = 0
const detailTableRef = ref(null)
const formTableRef = ref(null)
const todoTableRef = ref(null)

const slicerSelections = reactive({})
const slicerOptions = reactive({})
const formNoKeyword = ref('')
const modelKeywordInput = ref('')
const modelKeyword = ref('')

function applyModelKeywordFilter() {
  modelKeyword.value = String(modelKeywordInput.value || '')
  detailPage.pageNum = 1
}

function clearModelKeywordFilter() {
  modelKeywordInput.value = ''
  modelKeyword.value = ''
  detailPage.pageNum = 1
}
const warehouseFilterKeyword = ref('')
const warehouseLocationOptions = ref([])

function selectAllSlicer(key) {
  const options = slicerOptions[key] || []
  if (!options.length) return
  const selected = slicerSelections[key]
  const allSelected = selected && options.every(opt => selected.has(opt))
  slicerSelections[key] = allSelected ? new Set() : new Set(options)
}

const showFormNoFilter = computed(() =>
  activeTab.value === 'detail'
  || activeTab.value === 'detailClosed'
  || activeTab.value === 'form'
  || activeTab.value === 'formClosed'
  || activeTab.value === 'todo'
)

/** 料号筛选项：物料列表 / 已完结物料 */
const showModelFilter = computed(() =>
  activeTab.value === 'detail' || activeTab.value === 'detailClosed'
)

/** 仓位筛选项：物料列表 / 已完结物料（单号之后） */
const showWarehouseFilter = computed(() =>
  activeTab.value === 'detail' || activeTab.value === 'detailClosed'
)

const enabledWarehouseLocations = computed(() =>
  (Array.isArray(warehouseLocationOptions.value) ? warehouseLocationOptions.value : [])
    .filter(row => String(row?.warehouseStatus || '仓库启用').trim() === '仓库启用')
)

/** 填写弹窗仓位下拉：支持输入模糊过滤 */
const warehouseSelectFilterKeyword = ref('')
const filteredWarehouseSelectOptions = computed(() => {
  const list = enabledWarehouseLocations.value
  const kw = String(warehouseSelectFilterKeyword.value || '').trim().toLowerCase()
  if (!kw) return list
  return list.filter(loc => {
    const name = String(loc?.warehouseName || '').trim().toLowerCase()
    const sap = String(loc?.sapLocation || '').trim().toLowerCase()
    const factory = String(loc?.factoryCode || '1000').trim().toLowerCase()
    const label = formatWarehouseOptionLabel(loc).toLowerCase()
    return name.includes(kw) || sap.includes(kw) || factory.includes(kw) || label.includes(kw)
  })
})

function filterWarehouseSelectOptions(query) {
  warehouseSelectFilterKeyword.value = String(query || '')
}

function onWarehouseSelectVisible(visible) {
  if (!visible) warehouseSelectFilterKeyword.value = ''
}

/** 已完结表单 / 已完结物料：只读浏览，无勾选与操作 */
const isClosedLedgerView = computed(() =>
  activeTab.value === 'formClosed' || activeTab.value === 'detailClosed'
)

const currentSlicerFields = computed(() => {
  if (activeTab.value === 'detail' || activeTab.value === 'detailClosed') return OUT_TH_DETAIL_SLICER_FIELDS
  return OUT_TH_SLICER_FIELDS
})

function matchFormNoKeyword(row) {
  const q = String(formNoKeyword.value || '').trim().toLowerCase()
  if (!q) return true
  return String(row?.formNo ?? '').toLowerCase().includes(q)
}

/** 解析侧栏料号筛选：换行 / 逗号 / 分号 / Tab（支持从 Excel 批量粘贴） */
function parseModelKeywordTokens(text) {
  return Array.from(new Set(
    String(text || '')
      .split(/[\r\n,;；，\t]+/)
      .map(s => s.trim())
      .filter(Boolean)
  ))
}

function matchModelKeyword(row) {
  const raw = String(modelKeyword.value || '').trim()
  if (!raw) return true
  const tokens = parseModelKeywordTokens(raw)
  if (!tokens.length) return true
  const rowModel = String(row?.model ?? '')
  const rowModelLc = rowModel.toLowerCase()
  const rowCoreLc = coreCustomsModelKey(rowModel).toLowerCase()
  if (tokens.length === 1) {
    return rowModelLc.includes(tokens[0].toLowerCase())
  }
  return tokens.some(token => {
    const q = token.toLowerCase()
    if (rowModelLc.includes(q)) return true
    const core = coreCustomsModelKey(token).toLowerCase()
    if (!core) return false
    return rowCoreLc === core || rowModelLc.includes(core)
  })
}

function matchWarehouseFilterKeyword(row) {
  const q = String(warehouseFilterKeyword.value || '').trim().toLowerCase()
  if (!q) return true
  const loc = findWarehouseByRow(row)
  const parts = [
    row?.warehouseLocation,
    row?.warehouseType,
    row?.factoryCode,
    loc?.warehouseName,
    loc?.sapLocation,
    formatWarehouseLocationDisplay(row)
  ].map(v => String(v ?? '').trim().toLowerCase()).filter(Boolean)
  return parts.some(p => p.includes(q))
}

/** 物料行是否属于「已完结」：有表单且表单状态为结案 */
function isDetailFormClosed(row) {
  if (!row) return false
  if (row.hasForm === false || row.formBound === '无表单') return false
  if (!row.formId && !String(row.formNo || '').trim()) return false
  return normalizeOutThStatus(row.status) === '结案'
}

const filteredDetailRows = computed(() => {
  let rows = applySlicerFilter(detailRows.value)
    .filter(matchFormNoKeyword)
    .filter(matchWarehouseFilterKeyword)
    .filter(matchModelKeyword)
  if (isPmc.value) {
    rows = rows.filter(isDetailRowViewableForPmc)
  }
  if (activeTab.value === 'detailClosed') {
    rows = rows.filter(row => isDetailFormClosed(row))
  } else if (activeTab.value === 'detail') {
    rows = rows.filter(row => !isDetailFormClosed(row))
  }
  return rows
})
const filteredFormRows = computed(() => {
  let rows = applySlicerFilter(formRows.value.map(row => ({
    ...row,
    status: normalizeOutThStatus(row.status)
  }))).filter(matchFormNoKeyword)
  if (activeTab.value === 'todo' && canAccessTodo.value) {
    rows = rows.filter(row => row.inTodo)
  } else if (activeTab.value === 'formClosed') {
    rows = rows.filter(row => normalizeOutThStatus(row.status) === '结案')
  } else if (activeTab.value === 'form') {
    rows = rows.filter(row => normalizeOutThStatus(row.status) !== '结案')
  }
  return rows
})
const filteredTodoRows = computed(() => filteredFormRows.value)
const detailHeaderFilterAllowed = reactive({})
const formHeaderFilterAllowed = reactive({})
const todoHeaderFilterAllowed = reactive({})
const detailSort = reactive({ prop: 'formNo', order: 'desc' })
const formSort = reactive({ prop: 'createdAt', order: 'desc' })
const todoSort = reactive({ prop: 'createdAt', order: 'desc' })
const detailPage = reactive({ pageNum: 1, pageSize: 50 })
const todoPage = reactive({ pageNum: 1, pageSize: 50 })
const detailFilterPopoverDraft = ref(new Set())
const detailFilterPopoverProp = ref('')
const detailFilterSearch = ref('')
const formFilterPopoverDraft = ref(new Set())
const formFilterPopoverProp = ref('')
const formFilterSearch = ref('')
const todoFilterPopoverDraft = ref(new Set())
const todoFilterPopoverProp = ref('')
const todoFilterSearch = ref('')

const finalDetailRows = computed(() => applyDetailHeaderFilterAndSort(filteredDetailRows.value, detailHeaderFilterAllowed, detailSort))
const finalFormRows = computed(() => applyHeaderFilterAndSort(filteredFormRows.value, formHeaderFilterAllowed, formSort))
const finalTodoRows = computed(() => finalFormRows.value)
const fillColumns = computed(() => {
  if (fillDialogMode.value === 'extended') {
    return EXTENDED_ENTRY_COLUMNS
  }
  // 新增/编辑物料、表单编辑：不含扩展录入字段（产品组/箱数/接收人/外发/类型/季度等）
  return MATERIAL_FILL_COLUMNS
})
const fillDialogTitle = computed(() => {
  if (fillDialogMode.value === 'extended') return '扩展录入 · 重点填写运单号'
  if (fillDialogMode.value === 'formEdit') {
    const no = fillFormEditMeta.value?.formNo
    return no ? `编辑物料 · ${no}` : '编辑物料'
  }
  if (fillIsSingleRowEdit.value) return '编辑物料'
  if (fillIsSingleRowCreate.value) return '新增物料（可粘贴多行）'
  return '填写 - 物料列表'
})

const fillDialogWidth = computed(() => {
  if (fillDialogMode.value === 'extended') return '98vw'
  return '90vw'
})

const fillDialogSaveLabel = computed(() => {
  if (fillDialogMode.value === 'extended') return '确认批量保存'
  if (fillDialogMode.value === 'formEdit') return '确认修改'
  if (fillIsSingleRowEdit.value) return '确认修改'
  if (fillIsSingleRowCreate.value) return '确认新增并建单'
  return '确认录入数据'
})
/** 扩展录入行只能来自「选择单号」，不可手工增删；待办表单编辑可增删明细行 */
const fillAllowRowMutate = computed(() => {
  if (fillIsSingleRowEdit.value) return false
  if (fillDialogMode.value === 'extended') return false
  if (fillDialogMode.value === 'formEdit') {
    return normalizeOutThStatus(fillFormEditMeta.value?.status) === '待办'
  }
  return true
})
/** 新增物料 / 编辑物料 / 表单明细编辑：可按料号自动获取项目信息 */
const fillShowMaterialAutofill = computed(() => {
  if (fillDialogMode.value === 'extended') return false
  return fillIsSingleRowCreate.value
    || fillIsSingleRowEdit.value
    || fillDialogMode.value === 'formEdit'
    || fillDialogMode.value === 'create'
})
const fillAutofillLoading = ref(false)
const IMPORT_DIALOG_COLUMNS = {
  blocked: [
    { key: 'model', label: '料号*', sample: '260-0001', minWidth: 160 },
    { key: 'remark', label: '备注', sample: '示例备注', minWidth: 220 }
  ],
  customs: [
    { key: 'model', label: '料号*', sample: '287-0134（东辉）', minWidth: 180 },
    { key: 'productName', label: '品名', sample: IMPORT_COL_SAMPLES.productName, minWidth: 180 }
  ],
  warehouse: [
    { key: 'factoryCode', label: '工厂*', sample: '1000', minWidth: 88 },
    { key: 'warehouseName', label: '仓库名称*', sample: 'RD原料仓', minWidth: 180 },
    { key: 'sapLocation', label: 'SAP库存地点*', sample: '9030', minWidth: 120 },
    { key: 'warehouseStatus', label: '仓库状态', sample: '仓库启用', minWidth: 120 }
  ]
}
const importDialogMeta = computed(() => {
  if (importDialogType.value === 'blocked') {
    return {
      title: '导入 - 暂时无法出口',
      hint: '表头顺序：料号、备注。选择 Excel 后将直接按料号批量导入。',
      columns: IMPORT_DIALOG_COLUMNS.blocked,
      templateFileName: 'OutTH_暂时无法出口_导入模板.xlsx'
    }
  }
  if (importDialogType.value === 'customs') {
    return {
      title: '导入 - 报关资料',
      hint: '表头顺序：料号、品名；料号支持「287-0134（东辉）」格式。选择 Excel 后将直接导入。',
      columns: IMPORT_DIALOG_COLUMNS.customs,
      templateFileName: 'OutTH_报关资料_导入模板.xlsx'
    }
  }
  if (importDialogType.value === 'warehouse') {
    return {
      title: '导入 - 仓位',
      hint: '表头顺序：工厂、仓库名称、SAP库存地点、仓库状态。工厂默认 1000；状态填「仓库启用」或「仓库停用」，空则默认启用。选择 Excel 后将直接导入。',
      columns: IMPORT_DIALOG_COLUMNS.warehouse,
      templateFileName: 'OutTH_仓位_导入模板.xlsx'
    }
  }
  if (importDialogType.value === 'extended') {
    return {
      title: '导入 - 扩展录入',
      hint: '请先点「选择单号导出」（可多选），按导出的明细填写后导入。表头须与导出列一致；行ID勿改；运单号、版本、PO&样品必填（PO&样品只能填「PO」或「样品」）；单号须在本次导出范围内。',
      columns: toImportColumns(EXTENDED_IMPORT_COLUMNS),
      templateFileName: 'OutTH_扩展录入_导入模板.xlsx'
    }
  }
  return {
    title: '导入 - 新增物料',
    hint: '表头与「新增物料」填写列一致（含顺序）；含紧急程度（仅高/中/一般）；PO&样品只能填「PO」或「样品」；仓位、出苏州日期、项目、项目号、PO&样品、料号、版本、数量（PC）必填；不含产品组/箱数/接收人/外发/类型/季度、运单号/OA/MC（改扩展录入填）。日期规范为 YYYY/MM/DD。',
    columns: toImportColumns(MATERIAL_IMPORT_COLUMNS),
    templateFileName: 'OutTH_新增物料_导入模板.xlsx'
  }
})
const tablePaginationLayout = 'total, prev, pager, next'

const pagedFormRows = computed(() => {
  const start = (formPage.pageNum - 1) * formPage.pageSize
  return finalFormRows.value.slice(start, start + formPage.pageSize)
})

const pagedDetailRows = computed(() => {
  const start = (detailPage.pageNum - 1) * detailPage.pageSize
  return finalDetailRows.value.slice(start, start + detailPage.pageSize)
})

const pagedTodoRows = computed(() => {
  const start = (todoPage.pageNum - 1) * todoPage.pageSize
  return finalTodoRows.value.slice(start, start + todoPage.pageSize)
})
const pagedFillRows = computed(() => {
  const start = (fillPageNum.value - 1) * fillPageSize.value
  return fillRows.value.slice(start, start + fillPageSize.value)
})

const fillTableWrapperStyle = computed(() => {
  const rowCount = Math.max(pagedFillRows.value.length, 1)
  const contentH = 32 + rowCount * 32 + 16
  const vh = typeof window !== 'undefined' ? window.innerHeight : 800
  const maxH = Math.max(380, Math.floor(vh * 0.58 - 210))
  const comfortMin = Math.min(320, maxH)
  const height = Math.min(Math.max(contentH, comfortMin), maxH)
  return {
    height: `${height}px`,
    maxHeight: `${maxH}px`
  }
})

function getSlicerCellValue(row, key) {
  if (key === 'status') return normalizeOutThStatus(row?.status)
  return String(row?.[key] ?? '').trim()
}

function applySlicerFilter(rows) {
  let out = rows
  currentSlicerFields.value.forEach(field => {
    const selected = slicerSelections[field.key]
    if (!selected || selected.size === 0) return
    out = out.filter(row => selected.has(getSlicerCellValue(row, field.key)))
  })
  return out
}

function isSlicerActive(key) {
  const selected = slicerSelections[key]
  const options = slicerOptions[key] || []
  return selected && selected.size > 0 && selected.size < options.length
}

function clearSlicer(key) {
  slicerSelections[key] = new Set()
}

function toggleSlicerItem(key, val) {
  if (!slicerSelections[key]) slicerSelections[key] = new Set()
  const set = slicerSelections[key]
  if (set.has(val)) set.delete(val)
  else set.add(val)
}

/** 顶部状态小看板：全库「表单」计数（不受日期查询影响），点击仍筛选当前列表 */
/** embed=1：优先用 Main 顶栏；父页未声明时再显示 OutTH 自有顶栏 */
const embedRequested = computed(() => isEmbedRequested())
const inParentFrame = typeof window !== 'undefined' && window.parent !== window
const parentShellConfirmed = ref(false)
const parentShellHeaderActive = ref(isEmbedRequested() && inParentFrame)
let parentShellFallbackTimer = null

const showLocalOutThHeader = computed(() => {
  if (!embedRequested.value) return true
  return !parentShellHeaderActive.value
})

function scheduleParentShellFallback() {
  if (parentShellFallbackTimer != null) {
    clearTimeout(parentShellFallbackTimer)
    parentShellFallbackTimer = null
  }
  if (!embedRequested.value || !inParentFrame) return
  parentShellFallbackTimer = setTimeout(() => {
    parentShellFallbackTimer = null
    if (!parentShellConfirmed.value) {
      parentShellHeaderActive.value = false
    }
  }, 800)
}

const statusBoardStatsCache = ref({
  form: emptyStatusBoardCounts(),
  todoMarked: 0
})

function getViewableFormRows(rows) {
  const list = Array.isArray(rows) ? rows : []
  if (!isPmc.value) return list
  const mine = String(authUsername.value || '').trim().toLowerCase()
  if (!mine) return list
  return list.filter((row) => {
    if (row?.sharedToMe) return true
    return String(row?.createdBy || '').trim().toLowerCase() === mine
  })
}

/** PMC 物料可见性：仅看自己创建的表单下的物料，与物料创建人无关 */
function getViewableFormKeySet(rows) {
  const formNos = new Set()
  const formIds = new Set()
  for (const row of getViewableFormRows(rows)) {
    const formNo = String(row?.formNo || '').trim()
    if (formNo) formNos.add(formNo)
    const formId = row?.formId ?? row?.id
    if (formId != null && String(formId).trim()) formIds.add(String(formId).trim())
  }
  return { formNos, formIds }
}

function isDetailRowViewableForPmc(row) {
  if (!isPmc.value) return true
  const { formNos, formIds } = getViewableFormKeySet(formRows.value)
  const formNo = String(row?.formNo || '').trim()
  if (formNo && formNos.has(formNo)) return true
  const formId = row?.formId
  if (formId != null && formIds.has(String(formId).trim())) return true
  return false
}

function refreshStatusBoardFormCounts() {
  const viewable = getViewableFormRows(formRows.value)
  const counts = emptyStatusBoardCounts()
  for (const row of viewable) {
    counts.total += 1
    const st = normalizeOutThStatus(row.status)
    if (Object.prototype.hasOwnProperty.call(counts, st)) {
      counts[st] += 1
    }
  }
  statusBoardStatsCache.value = {
    ...statusBoardStatsCache.value,
    form: counts
  }
  postStatusBoardStateToParent()
}

async function loadStatusBoardStats() {
  if (!authenticated.value) return
  try {
    const res = await getOutThStatusStats()
    const data = res?.data || {}
    statusBoardStatsCache.value = {
      ...statusBoardStatsCache.value,
      todoMarked: Number(data.todoMarked) || 0
    }
  } catch {
    /* 统计失败不阻断主流程 */
  }
}

function postStatusBoardStateToParent() {
  if (!embedRequested.value || !parentShellHeaderActive.value) return
  if (typeof window === 'undefined' || window.parent === window) return
  const cache = statusBoardStatsCache.value
  const form = cache?.form || {}
  window.parent.postMessage(
    {
      type: 'out-th-status-board-state',
      activeKey: String(statusBoardActiveKey.value || ''),
      stats: {
        form: {
          total: Number(form.total) || 0,
          待办: Number(form['待办']) || 0,
          已外发: Number(form['已外发']) || 0,
          结案: Number(form['结案']) || 0
        },
        todoMarked: Number(cache?.todoMarked) || 0
      }
    },
    window.location.origin
  )
}

function onEmbedStatusBoardMessage(ev) {
  if (typeof window === 'undefined') return
  if (ev.origin !== window.location.origin) return
  if (ev.data?.type === OUT_TH_PARENT_SHELL_MSG) {
    if (ev.data?.active) {
      parentShellConfirmed.value = true
      parentShellHeaderActive.value = true
      if (parentShellFallbackTimer != null) {
        clearTimeout(parentShellFallbackTimer)
        parentShellFallbackTimer = null
      }
      postStatusBoardStateToParent()
    }
    return
  }
  if (ev.data?.type === 'out-th-open-guide') {
    openGuide(ev.data?.section || 'g-life')
    return
  }
  if (ev.data?.type === 'out-th-home-action') {
    consumeHomeAction(ev.data || {})
    return
  }
  if (ev.data?.type !== 'out-th-status-board-click') return
  const key = String(ev.data.key || '')
  const card = statusBoardCards.value.find((item) => item.key === key) || { key }
  onStatusBoardClick(card)
}

/** 个人首页跳转动作：等数据加载/切片重建后再落地，避免被 rebuildSlicers 清掉 */
const pendingHomeAction = ref(null)

function readHomeActionFromUrl() {
  try {
    const q = new URLSearchParams(window.location.search)
    const open = String(q.get('open') || '').trim()
    const status = String(q.get('status') || '').trim()
    const formId = String(q.get('formId') || '').trim()
    const formNo = String(q.get('formNo') || '').trim()
    if (!open && !status && !formId && !formNo) return null
    return { open, status, formId, formNo }
  } catch (_) {
    return null
  }
}

function clearHomeActionFromUrl() {
  try {
    const url = new URL(window.location.href)
    const keys = ['open', 'status', 'formId', 'formNo']
    if (!keys.some((k) => url.searchParams.has(k))) return
    keys.forEach((k) => url.searchParams.delete(k))
    window.history.replaceState({}, '', `${url.pathname}${url.search}${url.hash}`)
  } catch (_) {
    /* ignore */
  }
}

function consumeHomeAction(raw = {}) {
  const open = String(raw.open || '').trim()
  const status = String(raw.status || '').trim()
  const formId = String(raw.formId || '').trim()
  const formNo = String(raw.formNo || '').trim()
  if (!open && !status && !formId && !formNo) return
  const prev = pendingHomeAction.value || {}
  pendingHomeAction.value = {
    open: open || prev.open || '',
    status: status || prev.status || '',
    formId: formId || prev.formId || '',
    formNo: formNo || prev.formNo || ''
  }
  // 状态可先落地；若随后 rebuildSlicers 清掉，load 结束还会再刷一次
  if (pendingHomeAction.value.status) {
    applyStatusFilterFromHome(pendingHomeAction.value.status)
  }
  // 无弹窗/打开单据需求时可立即清掉
  if (!pendingHomeAction.value.open && !pendingHomeAction.value.formId && !pendingHomeAction.value.formNo) {
    pendingHomeAction.value = null
    clearHomeActionFromUrl()
  }
}

/** 强制按状态筛选（不走顶栏 toggle 逻辑） */
function applyStatusFilterFromHome(statusKey) {
  const status = String(statusKey || '').trim()
  if (!status) return
  if (!slicerOptions.status?.length) {
    slicerOptions.status = [...OUT_TH_STATUS_OPTIONS]
  }
  // 先切页签（会 rebuildSlicers 清空筛选），再写入状态筛选
  if (status === 'all') {
    if (activeTab.value !== 'form') setViewTab('form')
    slicerSelections.status = new Set()
  } else if (status === '结案') {
    if (activeTab.value !== 'formClosed') setViewTab('formClosed')
    slicerSelections.status = new Set(['结案'])
  } else {
    if (activeTab.value === 'formClosed' || activeTab.value === 'detailClosed' || activeTab.value === 'todo') {
      setViewTab('form')
    } else if (activeTab.value !== 'form' && activeTab.value !== 'detail') {
      setViewTab('form')
    }
    slicerSelections.status = new Set([status])
  }
  formPage.pageNum = 1
  postStatusBoardStateToParent()
}

function reapplyPendingHomeStatus() {
  const status = String(pendingHomeAction.value?.status || '').trim()
  if (status) applyStatusFilterFromHome(status)
}

async function flushPendingHomeAction() {
  const action = pendingHomeAction.value
  if (!action) {
    // URL 上也可能带 open/status/formId（无 pending 时补读一次）
    const fromUrl = readHomeActionFromUrl()
    if (fromUrl) pendingHomeAction.value = fromUrl
  }
  const current = pendingHomeAction.value
  if (!current) return

  if (current.status) applyStatusFilterFromHome(current.status)

  const formIdRaw = String(current.formId || '').trim()
  const formNoRaw = String(current.formNo || '').trim()
  if (formIdRaw || formNoRaw) {
    try {
      if (formIdRaw) {
        const id = Number(formIdRaw)
        if (Number.isFinite(id) && id > 0) {
          await openFormDrawer({ id, formNo: formNoRaw })
        }
      } else if (formNoRaw) {
        jumpToDetailByFormNo(formNoRaw)
        const hit = (formRows.value || []).find(
          (r) => String(r?.formNo || '').trim() === formNoRaw
        )
        if (hit?.id) await openFormDrawer({ id: hit.id, formNo: formNoRaw })
      }
    } catch (_) {
      /* ignore */
    }
  } else if (current.open === 'addMaterial') {
    try {
      await openAddRowDialog()
    } catch (_) {
      /* 权限不足等，仍清理动作避免死循环 */
    }
  } else if (current.open === 'extendedEntry') {
    try {
      openExtendedEntryDialog()
    } catch (_) {
      /* ignore */
    }
  }
  pendingHomeAction.value = null
  clearHomeActionFromUrl()
}

const statusBoardCards = computed(() => buildStatusBoardCards(statusBoardStatsCache.value.form))

const statusBoardActiveKey = computed(() => {
  const selected = slicerSelections.status
  if (!selected || selected.size === 0) return 'all'
  if (selected.size === 1) {
    const only = [...selected][0]
    if (OUT_TH_STATUS_OPTIONS.includes(only)) return only
  }
  return ''
})

function onStatusBoardClick(card) {
  if (!slicerOptions.status?.length) {
    slicerOptions.status = [...OUT_TH_STATUS_OPTIONS]
  }
  const onDetailFamily = activeTab.value === 'detail' || activeTab.value === 'detailClosed'
  if (card.key === 'all') {
    slicerSelections.status = new Set()
    if (activeTab.value === 'formClosed') setViewTab('form')
    if (activeTab.value === 'detailClosed') setViewTab('detail')
  } else if (statusBoardActiveKey.value === card.key) {
    slicerSelections.status = new Set()
  } else {
    slicerSelections.status = new Set([card.key])
    if (card.key === '结案') {
      setViewTab(onDetailFamily ? 'detailClosed' : 'formClosed')
    } else if (activeTab.value === 'formClosed') {
      setViewTab('form')
    } else if (activeTab.value === 'detailClosed') {
      setViewTab('detail')
    }
  }
  if (activeTab.value === 'detail' || activeTab.value === 'detailClosed' || activeTab.value === 'form' || activeTab.value === 'formClosed' || activeTab.value === 'todo') {
    if (activeTab.value === 'detail' || activeTab.value === 'detailClosed') detailPage.pageNum = 1
    else formPage.pageNum = 1
  }
  postStatusBoardStateToParent()
}

watch(statusBoardActiveKey, () => {
  postStatusBoardStateToParent()
})

function rebuildSlicers() {
  const rows = (activeTab.value === 'detail' || activeTab.value === 'detailClosed') ? detailRows.value : formRows.value
  currentSlicerFields.value.forEach(field => {
    if (field.key === 'status') {
      slicerOptions[field.key] = [...OUT_TH_STATUS_OPTIONS]
    } else if (field.key === 'urgencyLevel') {
      slicerOptions[field.key] = [...OUT_TH_URGENCY_OPTIONS]
    } else if (field.key === 'customsInfo') {
      slicerOptions[field.key] = [...OUT_TH_CUSTOMS_OPTIONS]
    } else {
      const options = Array.from(new Set(rows.map(row => getSlicerCellValue(row, field.key)).filter(Boolean)))
      slicerOptions[field.key] = options
    }
    slicerSelections[field.key] = new Set()
  })
  resetHeaderFiltersAndSort('detail')
  detailPage.pageNum = 1
}

function onOutThTabChange(tabName) {
  rebuildSlicers()
  nextTick(() => {
    observeOutThTableWraps()
    requestAnimationFrame(() => {
      updateOutThTableLayout()
    })
  })
}

function setViewTab(tab) {
  if (tab === 'todo' && !canAccessTodo.value) return
  // 表单/重点待办页不沿用物料列表的单号筛选（含重复点侧栏时也清空）
  if (tab === 'form' || tab === 'formClosed' || tab === 'todo') {
    formNoKeyword.value = ''
  }
  if (activeTab.value === tab) return
  activeTab.value = tab
  if (tab === 'form' || tab === 'formClosed' || tab === 'todo') formPage.pageNum = 1
  if (tab === 'detail' || tab === 'detailClosed') detailPage.pageNum = 1
  onOutThTabChange(tab)
}

const sideNavActive = computed(() => {
  if (activeTab.value === 'form') return 'form'
  if (activeTab.value === 'formClosed') return 'formClosed'
  if (activeTab.value === 'detailClosed') return 'detailClosed'
  if (activeTab.value === 'todo' && canAccessTodo.value) return 'todo'
  if (activeTab.value === 'detail') return 'detail'
  return 'detail'
})
const sideMenuDefaultOpeneds = ['edit', 'query', 'extend', 'config']
const sideMenuRef = ref(null)
/** 强制 el-menu 随 activeTab / 弹窗点击后高亮回退重挂载（default-active 非受控） */
const sideMenuEpoch = ref(0)
const sideMenuKey = computed(() => `${sideNavActive.value}-${sideMenuEpoch.value}`)

function openAllSideMenus() {
  const menu = sideMenuRef.value
  if (!menu?.open) return
  sideMenuDefaultOpeneds.forEach(index => {
    try { menu.open(index) } catch { /* ignore */ }
  })
}

/** 一级菜单不允许收起：关闭时立刻重新展开 */
function onSideMenuClose() {
  nextTick(() => openAllSideMenus())
}

watch(sideMenuKey, () => {
  nextTick(() => openAllSideMenus())
})

watch(authenticated, async (ok) => {
  if (ok) {
    if (readIsManager()) authIsManager.value = true
    nextTick(() => openAllSideMenus())
    await refreshOutThManagePermission()
    if (!formRows.value.length && !detailRows.value.length) {
      queryData()
    }
  }
})

const sideUserInitial = computed(() => {
  const name = String(authUsername.value || '').trim()
  return name ? name.charAt(0) : '用'
})

const sideFormBadgeCount = computed(() =>
  getViewableFormRows(formRows.value).filter(r => normalizeOutThStatus(r.status) !== '结案').length
)
const sideFormBadgeText = computed(() => {
  const n = sideFormBadgeCount.value
  return n > 99 ? '99+' : String(n)
})

const hasSelectedFormInTodo = computed(() => selectedFormRows.value.some(r => r.inTodo))

/** 侧栏待办红点：全库待办标记数 */
const sideTodoBadgeCount = computed(() => {
  if (!canAccessTodo.value) return 0
  return Number(statusBoardStatsCache.value.todoMarked) || 0
})

function onSideNavSelect(index) {
  if (index === 'addMaterial') {
    openAddRowDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'extendedEntry') {
    openExtendedEntryDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'form' || index === 'formClosed' || index === 'detail' || index === 'detailClosed' || index === 'todo') {
    setViewTab(index)
    return
  }
  if (index === 'blocked') {
    openBlockedModelDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'customs') {
    openCustomsModelDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'warehouseLocation') {
    openWarehouseLocationDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'files') {
    openFileRecordDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'pageAdmin') {
    openPageAdminDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'guide') {
    openGuide('g-life')
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
    return
  }
  if (index === 'export') {
    openExportDialog()
    nextTick(() => {
      sideMenuEpoch.value += 1
    })
  }
}

function onBatchActionCommand(cmd) {
  if (cmd === 'pushTodo') {
    pushSelectedToTodo()
    return
  }
  if (cmd === 'removeTodo') {
    removeSelectedFromTodo()
    return
  }
  if (cmd === 'batchStatus') {
    openBatchStatusDialog('detail')
  }
}

function onRowActionCommand(cmd, row, tab) {
  if (isClosedLedgerView.value && cmd !== 'view') return
  if (cmd === 'view') {
    openDetailDrawer(row, tab)
    return
  }
  if (cmd === 'handle') {
    openStatusChangeDialog(row, tab)
    return
  }
  if (cmd === 'pushTodo') {
    pushRowToTodo(row)
    return
  }
  if (cmd === 'editForm') {
    openFormEditor({ id: row.formId, formNo: row.formNo, status: row.status }, 'edit')
    return
  }
  if (cmd === 'edit') openModifyRow(row, tab)
  else if (cmd === 'removeTodo') removeTodoFromMark(row)
  else if (cmd === 'delete') deleteTableRow(row)
}

const detailDrawerVisible = ref(false)
const detailDrawerRow = ref(null)
const detailDrawerTab = ref('detail')
const detailDrawerLogs = ref([])
const detailDrawerLogsLoading = ref(false)
const detailDrawerOpLogs = ref([])
const detailDrawerOpLogsLoading = ref(false)
const detailDrawerNoTrace = ref(null)
const detailDrawerNoTraceLoading = ref(false)

const detailDrawerCurrentStatus = computed(() =>
  normalizeOutThStatus(detailDrawerRow.value?.status)
)

const detailDrawerStatusHistory = computed(() =>
  [...(detailDrawerLogs.value || [])].reverse()
)

function onLedgerRowClick(row, column, tab) {
  if (!row) return
  const type = column?.type
  if (type === 'selection' || type === 'index') return
  const prop = String(column?.property || '')
  if (DETAIL_COLUMNS.some(col => col.prop === prop)) return
  const className = String(column?.className || prop || '')
  if (className.includes('col-row-actions') || column?.label === '操作') return
  openDetailDrawer(row, tab)
}

async function openDetailDrawer(row, tab) {
  if (!row) return
  detailDrawerRow.value = row
  detailDrawerTab.value = 'detail'
  detailDrawerVisible.value = true
  detailDrawerLogs.value = []
  detailDrawerOpLogs.value = []
  detailDrawerNoTrace.value = null
  const id = row?.id
  if (id == null || id === '') return
  detailDrawerLogsLoading.value = true
  detailDrawerOpLogsLoading.value = true
  detailDrawerNoTraceLoading.value = !!row.formId
  try {
    if (row.formId) {
      const [logsRes, opRes, traceRes] = await Promise.all([
        getOutThFormStatusLogs(row.formId),
        getOutThFormOpLogs(row.formId),
        getOutThFormNoTrace(row.formId)
      ])
      detailDrawerLogs.value = Array.isArray(logsRes?.data) ? logsRes.data : []
      detailDrawerOpLogs.value = Array.isArray(opRes?.data) ? opRes.data : []
      detailDrawerNoTrace.value = traceRes?.data || null
    } else {
      const [logsRes, opRes] = await Promise.all([
        getOutThStatusLogs({ tabName: detailDrawerTab.value, recordId: id }),
        getOutThRecentOpLogs({ keyword: `物料#${id}`, limit: 100 })
      ])
      detailDrawerLogs.value = Array.isArray(logsRes?.data) ? logsRes.data : []
      detailDrawerOpLogs.value = Array.isArray(opRes?.data) ? opRes.data : []
    }
  } catch (error) {
    detailDrawerLogs.value = []
    detailDrawerOpLogs.value = []
    detailDrawerNoTrace.value = null
    ElMessage.error(formatApiError(error, '加载状态流转失败'))
  } finally {
    detailDrawerLogsLoading.value = false
    detailDrawerOpLogsLoading.value = false
    detailDrawerNoTraceLoading.value = false
  }
}


function handleHeaderClickSort(tab, prop) {
  if (!prop) return
  const targetSort = tab === 'detail' ? detailSort : (tab === 'form' ? formSort : todoSort)
  if (targetSort.prop !== prop) {
    targetSort.prop = prop
    targetSort.order = 'asc'
    return
  }
  if (targetSort.order === 'asc') {
    targetSort.order = 'desc'
    return
  }
  targetSort.prop = tab === 'form' ? 'createdAt' : (tab === 'detail' ? 'formNo' : 'createdAt')
  targetSort.order = 'desc'
}

function getHeaderSortOrder(tab, prop) {
  const targetSort = tab === 'detail' ? detailSort : (tab === 'form' ? formSort : todoSort)
  if (targetSort.prop !== prop) return ''
  return targetSort.order
}

function displayFilterKey(key) {
  return key === '__EMPTY__' ? '(空白)' : String(key)
}

function toFilterKey(value) {
  const text = String(value ?? '').trim()
  return text === '' ? '__EMPTY__' : text
}

function getHeaderUniqueKeys(rows, prop) {
  const set = new Set()
  rows.forEach(row => set.add(toFilterKey(row[prop])))
  return Array.from(set).sort((a, b) => {
    if (a === '__EMPTY__') return -1
    if (b === '__EMPTY__') return 1
    return String(a).localeCompare(String(b), 'zh-CN')
  })
}

function isHeaderFilterDraftAllSelected(fullKeys, draftSet) {
  if (!fullKeys.length || !draftSet) return false
  if (fullKeys.length !== draftSet.size) return false
  return fullKeys.every(k => draftSet.has(k))
}

function onDetailFilterPopoverShow(prop) {
  detailFilterPopoverProp.value = prop
  const full = getHeaderUniqueKeys(filteredDetailRows.value, prop)
  const allowed = detailHeaderFilterAllowed[prop]
  detailFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  detailFilterSearch.value = ''
}

function onFormFilterPopoverShow(prop) {
  formFilterPopoverProp.value = prop
  const full = getHeaderUniqueKeys(filteredFormRows.value, prop)
  const allowed = formHeaderFilterAllowed[prop]
  formFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  formFilterSearch.value = ''
}

function onTodoFilterPopoverShow(prop) {
  todoFilterPopoverProp.value = prop
  const full = getHeaderUniqueKeys(filteredTodoRows.value, prop)
  const allowed = todoHeaderFilterAllowed[prop]
  todoFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  todoFilterSearch.value = ''
}

const detailFilterDraftAsArray = computed({
  get: () => Array.from(detailFilterPopoverDraft.value || []),
  set: arr => { detailFilterPopoverDraft.value = new Set(arr || []) }
})

const formFilterDraftAsArray = computed({
  get: () => Array.from(formFilterPopoverDraft.value || []),
  set: arr => { formFilterPopoverDraft.value = new Set(arr || []) }
})

const todoFilterDraftAsArray = computed({
  get: () => Array.from(todoFilterPopoverDraft.value || []),
  set: arr => { todoFilterPopoverDraft.value = new Set(arr || []) }
})

const detailFilterVisibleOptions = computed(() => {
  if (!detailFilterPopoverProp.value) return []
  const all = getHeaderUniqueKeys(filteredDetailRows.value, detailFilterPopoverProp.value)
  const q = (detailFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayFilterKey(k).toLowerCase().includes(q))
})

const formFilterVisibleOptions = computed(() => {
  if (!formFilterPopoverProp.value) return []
  const all = getHeaderUniqueKeys(filteredFormRows.value, formFilterPopoverProp.value)
  const q = (formFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayFilterKey(k).toLowerCase().includes(q))
})

const todoFilterVisibleOptions = computed(() => {
  if (!todoFilterPopoverProp.value) return []
  const all = getHeaderUniqueKeys(filteredTodoRows.value, todoFilterPopoverProp.value)
  const q = (todoFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter(k => displayFilterKey(k).toLowerCase().includes(q))
})

function commitHeaderFilter(tab, prop, draftSet) {
  const baseRows = tab === 'detail'
    ? filteredDetailRows.value
    : (tab === 'form' ? filteredFormRows.value : filteredTodoRows.value)
  const full = getHeaderUniqueKeys(baseRows, prop)
  const target = tab === 'detail'
    ? detailHeaderFilterAllowed
    : (tab === 'form' ? formHeaderFilterAllowed : todoHeaderFilterAllowed)
  if (!draftSet || draftSet.size === 0 || draftSet.size === full.length) delete target[prop]
  else target[prop] = new Set(draftSet)
  if (tab === 'detail') detailPage.pageNum = 1
  else formPage.pageNum = 1
}

function onDetailHeaderCheckboxChange(prop) {
  commitHeaderFilter('detail', prop, detailFilterPopoverDraft.value)
}

function onFormHeaderCheckboxChange(prop) {
  commitHeaderFilter('form', prop, formFilterPopoverDraft.value)
}

function onTodoHeaderCheckboxChange(prop) {
  commitHeaderFilter('todo', prop, todoFilterPopoverDraft.value)
}

function isDetailHeaderFilterActive(prop) {
  return !!detailHeaderFilterAllowed[prop]
}

function isFormHeaderFilterActive(prop) {
  return !!formHeaderFilterAllowed[prop]
}

function isTodoHeaderFilterActive(prop) {
  return !!todoHeaderFilterAllowed[prop]
}

function isDetailFilterDraftAllSelected(prop) {
  return isHeaderFilterDraftAllSelected(getHeaderUniqueKeys(filteredDetailRows.value, prop), detailFilterPopoverDraft.value)
}

function isFormFilterDraftAllSelected(prop) {
  return isHeaderFilterDraftAllSelected(getHeaderUniqueKeys(filteredFormRows.value, prop), formFilterPopoverDraft.value)
}

function isTodoFilterDraftAllSelected(prop) {
  return isHeaderFilterDraftAllSelected(getHeaderUniqueKeys(filteredTodoRows.value, prop), todoFilterPopoverDraft.value)
}

function toggleDetailFilterDraft(prop) {
  if (isDetailFilterDraftAllSelected(prop)) detailFilterPopoverDraft.value = new Set()
  else detailFilterPopoverDraft.value = new Set(getHeaderUniqueKeys(filteredDetailRows.value, prop))
  commitHeaderFilter('detail', prop, detailFilterPopoverDraft.value)
}

function toggleFormFilterDraft(prop) {
  if (isFormFilterDraftAllSelected(prop)) formFilterPopoverDraft.value = new Set()
  else formFilterPopoverDraft.value = new Set(getHeaderUniqueKeys(filteredFormRows.value, prop))
  commitHeaderFilter('form', prop, formFilterPopoverDraft.value)
}

function toggleTodoFilterDraft(prop) {
  if (isTodoFilterDraftAllSelected(prop)) todoFilterPopoverDraft.value = new Set()
  else todoFilterPopoverDraft.value = new Set(getHeaderUniqueKeys(filteredTodoRows.value, prop))
  commitHeaderFilter('todo', prop, todoFilterPopoverDraft.value)
}

function applyHeaderFilterAndSort(rows, headerFilterMap, sortState) {
  let out = rows
  Object.entries(headerFilterMap).forEach(([prop, selected]) => {
    if (!(selected instanceof Set)) return
    if (selected.size === 0) return
    out = out.filter(row => selected.has(toFilterKey(row[prop])))
  })
  const sorted = [...out]
  if (!sortState.prop || !sortState.order) return sorted
  sorted.sort((a, b) => compareCellValue(a[sortState.prop], b[sortState.prop]))
  if (sortState.order === 'desc') sorted.reverse()
  return sorted
}

/** 物料列表：先按单号（与表单列表同规则），再按用户选中的列 */
function applyDetailHeaderFilterAndSort(rows, headerFilterMap, sortState) {
  let out = rows
  Object.entries(headerFilterMap).forEach(([prop, selected]) => {
    if (!(selected instanceof Set)) return
    if (selected.size === 0) return
    out = out.filter(row => selected.has(toFilterKey(row[prop])))
  })
  const sorted = [...out]
  const prop = sortState.prop || 'formNo'
  const order = sortState.order || 'desc'
  if (!prop || !order) return sorted

  sorted.sort((a, b) => {
    const formCmp = compareCellValue(a.formNo, b.formNo)
    if (prop === 'formNo') {
      if (formCmp !== 0) return order === 'desc' ? -formCmp : formCmp
    } else if (formCmp !== 0) {
      return -formCmp
    }
    if (prop !== 'formNo') {
      const colCmp = compareCellValue(a[prop], b[prop])
      if (colCmp !== 0) return order === 'desc' ? -colCmp : colCmp
    }
    const dateCmp = compareCellValue(a.actualSuzhouDate, b.actualSuzhouDate)
    if (dateCmp !== 0) return -dateCmp
    const idA = Number(a?.id ?? a?.legacyDetailId ?? 0)
    const idB = Number(b?.id ?? b?.legacyDetailId ?? 0)
    return idA - idB
  })
  return sorted
}

function compareCellValue(a, b) {
  const as = String(a ?? '').trim()
  const bs = String(b ?? '').trim()
  if (!as && !bs) return 0
  if (!as) return 1
  if (!bs) return -1
  const da = parseYmdToSortNumber(as)
  const db = parseYmdToSortNumber(bs)
  if (da != null && db != null) return da - db
  const ta = Date.parse(as.includes('T') ? as : as.replace(/-/g, '/'))
  const tb = Date.parse(bs.includes('T') ? bs : bs.replace(/-/g, '/'))
  if (Number.isFinite(ta) && Number.isFinite(tb) && (as.includes(':') || bs.includes(':'))) return ta - tb
  const na = Number(as.replace(/,/g, ''))
  const nb = Number(bs.replace(/,/g, ''))
  if (!Number.isNaN(na) && !Number.isNaN(nb) && as !== '' && bs !== '') return na - nb
  return as.localeCompare(bs, 'zh-CN')
}

function parseYmdToSortNumber(text) {
  const m = String(text).trim().replace(/-/g, '/').match(/^(\d{4})\/(\d{1,2})\/(\d{1,2})$/)
  if (!m) return null
  const y = Number(m[1])
  const mo = Number(m[2])
  const d = Number(m[3])
  if (!Number.isFinite(y) || !Number.isFinite(mo) || !Number.isFinite(d)) return null
  if (mo < 1 || mo > 12 || d < 1 || d > 31) return null
  return y * 10000 + mo * 100 + d
}

function resetHeaderFiltersAndSort(tabName) {
  if (tabName === 'detail') {
    Object.keys(detailHeaderFilterAllowed).forEach(key => delete detailHeaderFilterAllowed[key])
    detailSort.prop = 'formNo'
    detailSort.order = 'desc'
    return
  }
  Object.keys(todoHeaderFilterAllowed).forEach(key => delete todoHeaderFilterAllowed[key])
  todoSort.prop = 'actualSuzhouDate'
  todoSort.order = 'desc'
}

async function refreshOutThManagePermission() {
  const loggedIn = authenticated.value || !!authUsername.value || readIsManager()
  function clearPerms() {
    canCreateMaterial.value = false
    canManageOutTh.value = false
    canDeleteOutTh.value = false
    canSplitMergeForm.value = false
    canExport.value = false
    canFormEdit.value = false
    canEditUrgencyFlag.value = false
    canCreateFormFromMaterials.value = false
    canExtendedEntry.value = false
    canViewBlocked.value = false
    canEditBlocked.value = false
    canViewCustoms.value = false
    canEditCustomsModels.value = false
    customsPendingCount.value = 0
    canViewWarehouse.value = false
    canEditWarehouse.value = false
    canAccessFiles.value = false
    canAccessTodo.value = false
    isViewer.value = false
    isPmc.value = false
    canGrantRoles.value = false
  }
  if (!loggedIn) {
    clearPerms()
    if (activeTab.value === 'todo') activeTab.value = 'form'
    return
  }
  try {
    const res = await getOutThPageAdminMe()
    const data = res?.data || {}
    canCreateMaterial.value = !!data.canCreateMaterial
    canManageOutTh.value = !!data.canManage
    canDeleteOutTh.value = !!data.canDelete
    canSplitMergeForm.value = !!data.canSplitMerge
    canExport.value = !!data.canExport
    canFormEdit.value = data.canFormEdit != null ? !!data.canFormEdit : (!!data.canCreateMaterial || !!data.canManage)
    canEditUrgencyFlag.value = data.canEditUrgency != null ? !!data.canEditUrgency : !!data.canCreateMaterial
    canCreateFormFromMaterials.value = data.canCreateFormFromMaterials != null
      ? !!data.canCreateFormFromMaterials
      : (!!data.canCreateMaterial || !!data.canManage)
    canExtendedEntry.value = data.canExtendedEntry != null ? !!data.canExtendedEntry : !!data.canManage
    canViewBlocked.value = data.canViewBlocked != null ? !!data.canViewBlocked : (!!data.canCreateMaterial || !!data.canManage)
    canEditBlocked.value = data.canEditBlocked != null ? !!data.canEditBlocked : (!!data.canCreateMaterial || !!data.canManage)
    canViewCustoms.value = data.canViewCustoms != null ? !!data.canViewCustoms : (!!data.canCreateMaterial || !!data.canManage)
    canEditCustomsModels.value = data.canEditCustoms != null ? !!data.canEditCustoms : !!data.canManage
    canViewWarehouse.value = data.canViewWarehouse != null ? !!data.canViewWarehouse : (!!data.canCreateMaterial || !!data.canManage)
    canEditWarehouse.value = data.canEditWarehouse != null ? !!data.canEditWarehouse : (!!data.canCreateMaterial || !!data.canManage)
    canAccessFiles.value = data.canAccessFiles != null ? !!data.canAccessFiles : !!data.canManage
    canAccessTodo.value = data.canAccessTodo != null ? !!data.canAccessTodo : !!data.canManage
    isViewer.value = !!data.isViewer
    isPmc.value = !!data.isPmc
    canGrantRoles.value = !!data.canGrantRoles
    if (data.isSuperAdmin || data.isGlobalManager) authIsManager.value = true
    if (!canAccessTodo.value && activeTab.value === 'todo') {
      activeTab.value = 'form'
    }
    await refreshCustomsPendingCount()
  } catch {
    const mgr = !!(authIsManager.value || readIsManager())
    clearPerms()
    canCreateMaterial.value = mgr
    canManageOutTh.value = mgr
    canSplitMergeForm.value = mgr
    canExport.value = mgr
    canFormEdit.value = mgr
    canEditUrgencyFlag.value = mgr
    canCreateFormFromMaterials.value = mgr
    canExtendedEntry.value = mgr
    canViewBlocked.value = mgr
    canEditBlocked.value = mgr
    canViewCustoms.value = mgr
    canEditCustomsModels.value = mgr
    canViewWarehouse.value = mgr
    canEditWarehouse.value = mgr
    canAccessFiles.value = mgr
    canAccessTodo.value = mgr
    canGrantRoles.value = mgr
    if (mgr) authIsManager.value = true
    if (!canAccessTodo.value && activeTab.value === 'todo') activeTab.value = 'form'
    await refreshCustomsPendingCount()
  }
}

async function onAuthReady(payload) {
  if (payload?.username) authUsername.value = payload.username
  authIsManager.value = !!(payload?.isManager ?? readIsManager())
  await refreshOutThManagePermission()
  queryData()
}

/** 表单编辑：矩阵 formEdit；结案不可改 */
function canOperateForm(row) {
  if (!row) return false
  if (normalizeOutThStatus(row.status) === '结案') return false
  return canFormEdit.value
}

/** 创建人或超管可分享 */
function canShareForm(row) {
  if (!row?.id) return false
  if (canGrantRoles.value || authIsManager.value) return true
  const mine = String(authUsername.value || '').trim()
  if (!mine) return false
  return mine.toLowerCase() === String(row.createdBy || '').trim().toLowerCase()
}

async function openFormShareDialog(row) {
  if (!canShareForm(row)) {
    ElMessage.error('仅创建人或超级管理员可设置分享')
    return
  }
  formShareTarget.value = row
  formShareUsernames.value = Array.isArray(row.sharedWith) ? [...row.sharedWith] : []
  formShareVisible.value = true
}

function clearFormShareFilterQuery() {
  nextTick(() => {
    const sel = formShareSelectRef.value
    if (!sel) return
    try {
      if (sel.states) {
        sel.states.inputValue = ''
        if (typeof sel.states.previousQuery !== 'undefined') sel.states.previousQuery = ''
      }
      if (typeof sel.query !== 'undefined') sel.query = ''
      const input = sel.input || sel.$el?.querySelector?.('input')
      if (input) input.value = ''
    } catch {
      /* ignore */
    }
  })
}

function onFormShareSelectVisible(visible) {
  if (!visible) clearFormShareFilterQuery()
}

async function loadFormShareDialog() {
  const target = formShareTarget.value
  if (!target?.id) return
  formShareLoading.value = true
  try {
    const [adminsRes, sharesRes] = await Promise.all([
      listOutThShareCandidates(),
      getOutThFormShares(target.id)
    ])
    const mine = String(authUsername.value || '').trim().toLowerCase()
    const admins = Array.isArray(adminsRes?.data) ? adminsRes.data : []
    formShareUserOptions.value = admins
      .map((a) => {
        const u = String(a.username || '').trim()
        if (!u) return null
        const role = String(a.roleLabel || a.roleCode || '').trim()
        return {
          value: u,
          label: role ? `${u}（${role}）` : u
        }
      })
      .filter((opt) => opt && opt.value.toLowerCase() !== mine)
    const data = sharesRes?.data || {}
    formShareUsernames.value = Array.isArray(data.usernames)
      ? data.usernames.map((u) => String(u || '').trim()).filter(Boolean)
      : []
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载分享名单失败'))
  } finally {
    formShareLoading.value = false
  }
}

async function saveFormShareDialog() {
  const target = formShareTarget.value
  if (!target?.id || formShareSaving.value) return
  formShareSaving.value = true
  try {
    const res = await saveOutThFormShares(target.id, formShareUsernames.value)
    const usernames = Array.isArray(res?.data?.usernames) ? res.data.usernames : formShareUsernames.value
    ElMessage.success(res?.message || '分享已保存')
    const row = formRows.value.find((r) => r.id === target.id)
    if (row) {
      row.sharedWith = [...usernames]
    }
    formShareVisible.value = false
  } catch (error) {
    ElMessage.error(formatApiError(error, '保存分享失败'))
  } finally {
    formShareSaving.value = false
  }
}

/** 仅 PMC 可删，且仅「待办」状态单据 */
function canDeleteForm(row) {
  if (!canDeleteOutTh.value || !row) return false
  return normalizeOutThStatus(row?.status) === '待办'
}

/** 仅 PMC 可删；无表单任意删；挂表单仅「待办」且非结案 */
function canDeleteDetailRow(row) {
  if (!canDeleteOutTh.value || !row) return false
  if (isDetailFormClosed(row)) return false
  if (isDetailBoundToForm(row)) {
    return normalizeOutThStatus(row?.status) === '待办'
  }
  return true
}

function deleteDetailDisabledHint(row) {
  if (!row) return '不可删除'
  if (isDetailFormClosed(row)) return '结案不可删'
  if (isDetailBoundToForm(row) && normalizeOutThStatus(row.status) !== '待办') {
    return '仅待办单据可删'
  }
  return '不可删除'
}

/** 结案不可拆；仅物料管理员 / 超级管理员可拆（须多明细） */
function canSplitForm(row) {
  if (!row) return false
  return canSplitMergeForm.value && normalizeOutThStatus(row.status) !== '结案'
}

function estimateRowOpColumnWidth(labels) {
  if (!labels?.length) return 56
  const gap = 4
  const cellPadding = 12
  let width = cellPadding
  labels.forEach((label, index) => {
    const btnW = Math.max(44, String(label).length * 11 + 20)
    width += btnW
    if (index > 0) width += gap
  })
  width += cellPadding
  return Math.min(Math.max(width, 56), 420)
}

function getFormRowActionLabels(row) {
  const labels = ['详情']
  if (canOperateForm(row)) labels.push('编辑')
  if (canShareForm(row)) labels.push('分享')
  if (canManageOutTh.value && normalizeOutThStatus(row.status) !== '结案') labels.push('改状态')
  if (canAccessTodo.value && !row.inTodo && normalizeOutThStatus(row.status) !== '结案') labels.push('加入待办')
  if (canAccessTodo.value && row.inTodo) labels.push('取消待办')
  if (canSplitForm(row) && Number(row.lineCount) > 1) labels.push('拆单')
  if (canDeleteForm(row)) labels.push('删除')
  return labels
}

const formRowOpColumnWidth = computed(() => {
  let maxW = estimateRowOpColumnWidth(['详情'])
  const sample = finalFormRows.value.length ? finalFormRows.value : formRows.value
  for (const row of sample) {
    maxW = Math.max(maxW, estimateRowOpColumnWidth(getFormRowActionLabels(row)))
  }
  if (!sample.length) {
    const labels = ['详情']
    if (canFormEdit.value) labels.push('编辑')
    if (canManageOutTh.value) labels.push('改状态')
    if (canAccessTodo.value) labels.push('加入待办')
    if (canSplitMergeForm.value) labels.push('拆单')
    if (canDeleteOutTh.value) labels.push('删除')
    maxW = Math.max(maxW, estimateRowOpColumnWidth(labels))
  }
  return maxW
})

const detailRowOpColumnWidth = computed(() => estimateRowOpColumnWidth(['详情']))

const canMergeSelectedForms = computed(() => {
  if (!canSplitMergeForm.value) return false
  const rows = selectedFormRows.value.filter(r => r?.id)
  if (rows.length < 2) return false
  const statuses = rows.map(r => normalizeOutThStatus(r.status))
  if (statuses.some(s => s === '结案')) return false
  return new Set(statuses).size === 1
})

const mergeDisabledHint = computed(() => {
  if (!canSplitMergeForm.value) return '无合单权限'
  const rows = selectedFormRows.value.filter(r => r?.id)
  if (rows.length < 2) return '请先勾选至少 2 张单据再合单'
  const statuses = rows.map(r => normalizeOutThStatus(r.status))
  if (statuses.some(s => s === '结案')) return '结案单据不可合单'
  if (new Set(statuses).size !== 1) {
    return `合单要求各单状态一致（当前含：${[...new Set(statuses)].join('、')}）`
  }
  return ''
})

const canSplitSelectedForm = computed(() => {
  const rows = selectedFormRows.value.filter(r => r?.id)
  if (rows.length !== 1) return false
  const row = rows[0]
  return canSplitForm(row) && Number(row.lineCount || 0) > 1
})

const splitDisabledHint = computed(() => {
  if (!canSplitMergeForm.value) return '无拆单权限'
  const n = selectedFormRows.value.filter(r => r?.id).length
  if (n === 0) return '请勾选 1 张单据再拆单'
  if (n > 1) return '拆单一次只能选 1 张单据'
  const row = selectedFormRows.value[0]
  if (normalizeOutThStatus(row?.status) === '结案') return '结案单据不可拆单'
  if (Number(row?.lineCount || 0) <= 1) return '该单只有 1 条明细，无法拆单'
  return ''
})

function formStatusHint(status) {
  const key = normalizeOutThStatus(status)
  return FORM_STATUS_HINT[key] || ''
}

function isDetailRowSelectable(row) {
  if (!row?.id) return false
  return !!String(row.formNo || '').trim()
}

function onFormSelectionChange(rows) {
  selectedFormRows.value = Array.isArray(rows) ? rows : []
}

/** 表单单号 / 工具栏「查看」：弹窗预览物料明细（支持多单合并） */
const formMaterialPreviewVisible = ref(false)
const formMaterialPreviewFormNos = ref([])

const formMaterialPreviewRows = computed(() => {
  const nos = (formMaterialPreviewFormNos.value || [])
    .map(n => String(n || '').trim())
    .filter(Boolean)
  if (!nos.length) return []
  const set = new Set(nos)
  let rows = (detailRows.value || []).filter(
    row => set.has(String(row?.formNo || '').trim())
  )
  if (isPmc.value) {
    rows = rows.filter(isDetailRowViewableForPmc)
  }
  return applyDetailHeaderFilterAndSort(rows, {}, { prop: 'formNo', order: 'desc' })
})

function openFormMaterialPreview(formNo) {
  const no = String(formNo || '').trim()
  if (!no) return
  formMaterialPreviewFormNos.value = [no]
  formMaterialPreviewVisible.value = true
}

function openSelectedFormsMaterialPreview() {
  const nos = Array.from(new Set(
    (selectedFormRows.value || [])
      .map(r => String(r?.formNo || '').trim())
      .filter(Boolean)
  ))
  if (!nos.length) {
    ElMessage.warning('请先勾选要查看的单据')
    return
  }
  formMaterialPreviewFormNos.value = nos
  formMaterialPreviewVisible.value = true
}

function jumpToDetailByFormNo(formNo) {
  openFormMaterialPreview(formNo)
}

function onFormActionCommand(cmd, row) {
  if (isClosedLedgerView.value && cmd !== 'view') return
  if (cmd === 'view') {
    openFormDrawer(row)
    return
  }
  if (cmd === 'edit') openFormEditor(row, 'edit')
  else if (cmd === 'handle') openFormStatusChangeDialog(row)
  else if (cmd === 'pushTodo') pushFormToTodo(row)
  else if (cmd === 'removeTodo') removeFormFromTodo(row)
  else if (cmd === 'split') openSplitFormDialog(row)
  else if (cmd === 'delete') deleteFormRow(row)
}

function onFormEditorClosed() {
  formEditorInitial.value = null
  formEditorMode.value = 'create'
}

async function openSplitForSelectedForm() {
  if (formSplitSaving.value || loading.value) return
  if (!canSplitSelectedForm.value) {
    ElMessage.error(splitDisabledHint.value || '当前不可拆单')
    return
  }
  await openSplitFormDialog(selectedFormRows.value[0])
}

function openFormFromLedgerRow(row) {
  const formId = row?.formId
  if (!formId) {
    ElMessage.error('该行尚未挂表单')
    return
  }
  detailDrawerVisible.value = false
  openFormDrawer({ id: formId, formNo: row.formNo })
}

async function openFormEditor(row, mode = 'edit') {
  if (!row?.id) return
  if (mode === 'edit' && normalizeOutThStatus(row.status) === '结案') {
    ElMessage.error('已完结单据不可编辑')
    return
  }
  if (mode === 'edit' && !canOperateForm(row)) {
    ElMessage.error('当前账号无表单编辑权限')
    return
  }
  loading.value = true
  try {
    await refreshCustomsModelKeySet()
    await refreshWarehouseLocationOptions()
    const res = await getOutThForm(row.id)
    const data = res?.data || {}
    const lines = Array.isArray(data.lines) ? data.lines : []
    if (!lines.length) {
      ElMessage.error('该单据暂无明细')
      return
    }
    // 表格模式编辑（同新增物料填写规则）：待办可增删明细行
    fillIsSingleRowEdit.value = false
    fillIsSingleRowCreate.value = false
    fillDialogMode.value = 'formEdit'
    fillFormEditMeta.value = {
      id: data.id,
      formNo: data.formNo || '',
      status: normalizeOutThStatus(data.status),
      actualSuzhouDate: displayOutThDate(data.actualSuzhouDate) || String(data.actualSuzhouDate || '').trim(),
      arriveThailandDate: displayOutThDate(data.arriveThailandDate) || String(data.arriveThailandDate || '').trim(),
      remark: String(data.remark || '').trim()
    }
    const fillList = lines.map(line => {
      const next = createEmptyFillRow()
      Object.keys(next).forEach(key => {
        if (line[key] != null && String(line[key]).trim() !== '') {
          next[key] = isOutThDateColumn(key) ? (displayOutThDate(line[key]) || line[key]) : line[key]
        }
      })
      if (!String(next.urgencyLevel || '').trim()) next.urgencyLevel = '一般'
      syncFillRowCustomsInfo(next)
      next._lineId = line.id
      next._legacyDetailId = line.legacyDetailId
      return next
    })
    initFillEditor(fillList)
    fillPageNum.value = 1
    fillDialogVisible.value = true
    formDrawerVisible.value = false
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载单据失败'))
  } finally {
    loading.value = false
  }
}

async function openFormDrawer(row) {
  if (!row?.id) return
  formDrawerVisible.value = true
  formDrawerLogs.value = []
  formDrawerOpLogs.value = []
  formDrawerNoTrace.value = null
  formDrawerLogsLoading.value = true
  formDrawerOpLogsLoading.value = true
  formDrawerNoTraceLoading.value = true
  try {
    const [formRes, logsRes, opRes, traceRes] = await Promise.all([
      getOutThForm(row.id),
      getOutThFormStatusLogs(row.id),
      getOutThFormOpLogs(row.id),
      getOutThFormNoTrace(row.id)
    ])
    formDrawerForm.value = formRes?.data || { ...row }
    formDrawerLogs.value = Array.isArray(logsRes?.data) ? logsRes.data : []
    formDrawerOpLogs.value = Array.isArray(opRes?.data) ? opRes.data : []
    formDrawerNoTrace.value = traceRes?.data || null
  } catch (error) {
    formDrawerForm.value = { ...row }
    formDrawerLogs.value = []
    formDrawerOpLogs.value = []
    formDrawerNoTrace.value = null
    ElMessage.error(formatApiError(error, '加载单据详情失败'))
  } finally {
    formDrawerLogsLoading.value = false
    formDrawerOpLogsLoading.value = false
    formDrawerNoTraceLoading.value = false
  }
}

async function onFormEditorSave(payload) {
  if (formEditorSaving.value) return
  const [startMonth] = monthRange.value || []
  formEditorSaving.value = true
  try {
    const lines = Array.isArray(payload?.lines) ? payload.lines : []
    const { errors: versionErrors } = await validateFillModelVersions(lines)
    if (versionErrors.length) {
      ElMessage.error(versionErrors[0])
      if (versionErrors.length > 1) {
        ElMessage.error(`另有 ${versionErrors.length - 1} 处版本与物料库 Rev 不匹配`)
      }
      return
    }
    if (formEditorMode.value === 'edit' && payload.id) {
      await updateOutThForm(payload.id, payload, toFallbackMonth(startMonth))
      ElMessage.success('单据已保存')
    } else {
      ElMessage.error('请使用「新增物料」创建单据（保存后自动生成单号）')
      return
    }
    formEditorVisible.value = false
    await queryData()
    if (formDrawerVisible.value && payload.id) {
      await openFormDrawer({ id: payload.id })
    }
  } catch (error) {
    ElMessage.error(formatApiError(error, '保存单据失败'))
  } finally {
    formEditorSaving.value = false
  }
}

function onFormEditorChangeStatus() {
  const form = formEditorInitial.value
  if (!form?.id) {
    ElMessage.error('请先保存单据后再更改状态')
    return
  }
  openFormStatusChangeDialog({
    ...form,
    actualSuzhouDate: form.actualSuzhouDate,
    arriveThailandDate: form.arriveThailandDate,
    status: form.status
  })
}

async function deleteFormRow(row) {
  if (!canDeleteForm(row)) {
    if (!canDeleteOutTh.value) {
      ElMessage.error('仅 PMC 可删除单据')
      return
    }
    ElMessage.error('仅流程状态为「待办」的单据可删除；已外发/结案请走状态流转')
    return
  }
  deleteFormTarget.value = row
  deleteFormDialogVisible.value = true
}

async function confirmDeleteForm() {
  if (deleteFormSaving.value) return
  const row = deleteFormTarget.value
  if (!row?.id) return
  deleteFormSaving.value = true
  try {
    await deleteOutThForm(row.id)
    deleteFormDialogVisible.value = false
    deleteFormTarget.value = null
    if (formDrawerVisible.value && formDrawerForm.value?.id === row.id) {
      formDrawerVisible.value = false
    }
    ElMessage.success('已删除单据及关联物料')
    try {
      await queryData()
    } catch (refreshError) {
      ElMessage.error(formatApiError(refreshError, '单据已删除，但列表刷新失败，请手动点查询'))
    }
  } catch (error) {
    const msg = formatApiError(error, '删除失败')
    // 列表可能是旧缓存：单据其实已删，关弹窗并刷新
    if (/不存在|已删除/.test(msg)) {
      deleteFormDialogVisible.value = false
      deleteFormTarget.value = null
      ElMessage.error(msg)
      try { await queryData() } catch (_) { /* ignore */ }
      return
    }
    ElMessage.error(msg)
  } finally {
    deleteFormSaving.value = false
  }
}

async function pushFormToTodo(row) {
  if (!canAccessTodo.value || !row?.id || todoActionSaving.value) return
  todoActionSaving.value = true
  try {
    await pushOutThFormsToTodo([row.id])
    await queryData()
    ElMessage.success('已加入重点待办')
  } catch (error) {
    ElMessage.error(formatApiError(error, '加入重点待办失败'))
  } finally {
    todoActionSaving.value = false
  }
}

async function pushSelectedFormsToTodo() {
  if (todoActionSaving.value) return
  const ids = selectedFormRows.value.map(r => r.id).filter(Boolean)
  if (!ids.length) return
  todoActionSaving.value = true
  try {
    await pushOutThFormsToTodo(ids)
    await queryData()
    ElMessage.success('已加入重点待办')
  } catch (error) {
    ElMessage.error(formatApiError(error, '加入重点待办失败'))
  } finally {
    todoActionSaving.value = false
  }
}

async function removeFormFromTodo(row) {
  if (!canAccessTodo.value || !row?.id || todoActionSaving.value) return
  todoActionSaving.value = true
  try {
    await removeOutThFormsFromTodo([row.id])
    await queryData()
    ElMessage.success('已取消重点待办')
  } catch (error) {
    ElMessage.error(formatApiError(error, '取消重点待办失败'))
  } finally {
    todoActionSaving.value = false
  }
}

async function removeSelectedFormsFromTodo() {
  if (todoActionSaving.value) return
  const ids = selectedFormRows.value.filter(r => r.inTodo).map(r => r.id).filter(Boolean)
  if (!ids.length) return
  todoActionSaving.value = true
  try {
    await removeOutThFormsFromTodo(ids)
    await queryData()
    ElMessage.success('已取消重点待办')
  } catch (error) {
    ElMessage.error(formatApiError(error, '取消重点待办失败'))
  } finally {
    todoActionSaving.value = false
  }
}

function onFormStatusClick(row) {
  if (!canManageOutTh.value) return
  if (isClosedLedgerView.value) return
  if (normalizeOutThStatus(row?.status) === '结案') return
  openFormStatusChangeDialog(row)
}

function getStatusStepOptions(status) {
  const current = normalizeOutThStatus(status)
  return OUT_TH_STATUS_OPTIONS.map(v => ({
    value: v,
    label: v,
    disabled: v === current || !isValidStatusStep(current, v)
  }))
}

function onFormStatusPick(row, toStatus) {
  if (!canManageOutTh.value || !toStatus) return
  openFormStatusChangeDialog(row, toStatus)
}

async function onDetailStatusPick(row, toStatus) {
  if (!canManageOutTh.value || !toStatus) return
  if (row?.formId) {
    loading.value = true
    try {
      const res = await getOutThForm(row.formId)
      const form = res?.data || {}
      openFormStatusChangeDialog({
        ...form,
        id: row.formId,
        formNo: row.formNo || form.formNo,
        status: row.status,
        arriveThailandDate: row.arriveThailandDate || form.arriveThailandDate
      }, toStatus)
    } catch (error) {
      ElMessage.error(formatApiError(error, '加载表单状态失败'))
    } finally {
      loading.value = false
    }
    return
  }
  openStatusChangeDialog(row, 'detail', toStatus)
}

/** 表单列表：紧急程度下拉直改，不弹确认框 */
async function onFormUrgencyPick(row, level) {
  if (!canEditUrgency(row) || !row?.id || loading.value) return
  const next = normalizeUrgencyLevel(level) || '一般'
  const cur = normalizeUrgencyLevel(row.urgencyLevel) || '一般'
  if (next === cur) return
  const [startMonth] = monthRange.value || []
  loading.value = true
  try {
    const res = await getOutThForm(row.id)
    const form = res?.data || res
    if (!form?.id) throw new Error('单据不存在')
    const lines = Array.isArray(form.lines) ? form.lines : []
    if (!lines.length) {
      ElMessage.error('单据无明细，无法修改紧急程度')
      return
    }
    await updateOutThForm(row.id, {
      actualSuzhouDate: form.actualSuzhouDate || '',
      arriveThailandDate: form.arriveThailandDate || '',
      remark: form.remark || '',
      lines: lines.map(line => ({ ...line, urgencyLevel: next }))
    }, toFallbackMonth(startMonth))
    row.urgencyLevel = next
    ElMessage.success(`紧急程度已改为「${next}」`)
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '修改紧急程度失败'))
  } finally {
    loading.value = false
  }
}

function pickLatestArriveThailandDate(lines, fallback = '') {
  const list = Array.isArray(lines) ? lines : []
  const values = list
    .map(line => displayOutThDate(line?.arriveThailandDate) || '')
    .filter(Boolean)
    .sort((a, b) => a.localeCompare(b))
  return values[values.length - 1] || displayOutThDate(fallback) || ''
}

function openFormStatusChangeDialog(row, presetToStatus = '') {
  if (!row?.id) return
  statusChangeForm.tabName = 'form'
  statusChangeForm.recordId = row.id
  statusChangeForm.fromStatus = normalizeOutThStatus(row.status)
  statusChangeForm.toStatus = String(presetToStatus || '').trim() || getNextStatus(statusChangeForm.fromStatus) || getPrevStatus(statusChangeForm.fromStatus) || ''
  statusChangeForm.arriveThailandDate = pickLatestArriveThailandDate(row.lines, row.arriveThailandDate)
  statusChangeForm.customsSummary = row.customsSummary || summarizeFormCustoms(row.lines) || '全无'
  statusChangeForm.customsInfo = '无'
  statusChangeForm.extendedEntryOk = true
  statusChangeForm.formIdForExtended = row.id
  statusChangeVisible.value = true
  refreshStatusChangeExtendedReady(row.id)
}

async function refreshStatusChangeExtendedReady(formId) {
  if (formId == null || formId === '') {
    statusChangeForm.extendedEntryOk = false
    return
  }
  try {
    const res = await getOutThForm(formId)
    const data = res?.data || {}
    const lines = Array.isArray(data.lines) ? data.lines : []
    statusChangeForm.arriveThailandDate = pickLatestArriveThailandDate(lines, data.arriveThailandDate)
    if (data.customsSummary) {
      statusChangeForm.customsSummary = data.customsSummary
    } else if (lines.length) {
      statusChangeForm.customsSummary = summarizeFormCustoms(lines)
    }
    statusChangeForm.extendedEntryOk = isFormExtendedEntryReady(lines)
  } catch {
    statusChangeForm.extendedEntryOk = false
  }
}

function isFormExtendedEntryReady(lines) {
  const list = Array.isArray(lines) ? lines : []
  if (!list.length) return false
  return list.every(line => String(line?.waybillNo || '').trim() !== '')
}

/** 批量改状态：所选行状态必须一致（与合单规则相同） */
function getBatchStatusUniform(rows) {
  const list = (Array.isArray(rows) ? rows : []).filter(r => r?.id != null && r.id !== '')
  if (!list.length) {
    return { ok: false, message: '请先勾选要修改状态的记录', statuses: [], fromStatus: '' }
  }
  const statuses = list.map(r => normalizeOutThStatus(r.status))
  const uniq = [...new Set(statuses)]
  if (uniq.length !== 1) {
    return {
      ok: false,
      message: `批量改状态要求所选单据状态一致（当前含：${uniq.join('、')}）`,
      statuses: uniq,
      fromStatus: ''
    }
  }
  return { ok: true, message: '', statuses: uniq, fromStatus: uniq[0] }
}

function openBatchFormStatusDialog() {
  if (!canManageOutTh.value) {
    ElMessage.error('无更改状态权限')
    return
  }
  const rows = selectedFormRows.value.filter(r => r?.id)
  const check = getBatchStatusUniform(rows)
  if (!check.ok) {
    ElMessage.error(check.message || '请先勾选单据')
    return
  }
  batchStatusForm.tabName = 'form'
  batchStatusForm.recordIds = rows.map(r => r.id)
  batchStatusForm.direction = 'next'
  batchStatusForm.arriveThailandDate = ''
  batchStatusForm.fromStatus = check.fromStatus
  batchStatusVisible.value = true
}

async function openMergeFormsDialog() {
  if (formMergeSaving.value || loading.value) return
  if (!canMergeSelectedForms.value) {
    ElMessage.error(mergeDisabledHint.value || '当前不可合单')
    return
  }
  const rows = selectedFormRows.value.filter(r => r?.id)
  formMergeForms.value = rows.map(r => ({
    ...r,
    status: normalizeOutThStatus(r.status),
    lineCount: Number(r.lineCount) || 0
  }))
  formMergeVisible.value = true
}

async function onFormMergeConfirm({ formIds, reason }) {
  if (formMergeSaving.value) return
  formMergeSaving.value = true
  try {
    await mergeOutThForms({ formIds, reason: reason || '' })
    formMergeVisible.value = false
    await queryData()
    ElMessage.success('合单成功')
  } catch (error) {
    ElMessage.error(formatApiError(error, '合单失败'))
  } finally {
    formMergeSaving.value = false
  }
}

async function openSplitFormDialog(row) {
  if (!canSplitMergeForm.value) {
    ElMessage.error('无拆单权限')
    return
  }
  if (!row?.id) return
  if (normalizeOutThStatus(row.status) === '结案') {
    ElMessage.error('结案单据不可拆单')
    return
  }
  try {
    const res = await getOutThForm(row.id)
    const data = res?.data || row
    if (normalizeOutThStatus(data.status) === '结案') {
      ElMessage.error('结案单据不可拆单')
      return
    }
    const lines = Array.isArray(data.lines) ? data.lines : []
    if (lines.length <= 1) {
      ElMessage.error('仅一条明细时无法拆单')
      return
    }
    formSplitForm.value = data
    formSplitVisible.value = true
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载明细失败'))
  }
}

async function onFormSplitConfirm({ formId, lineIds, mode, reason }) {
  if (formSplitSaving.value) return
  formSplitSaving.value = true
  try {
    const res = await splitOutThForm(formId, { lineIds, mode: mode || 'group', reason: reason || '拆单' })
    formSplitVisible.value = false
    await queryData()
    const data = res?.data || {}
    const targetIds = Array.isArray(data.targetFormIds) ? data.targetFormIds : []
    if (formDrawerVisible.value) {
      if (data.sourceDeleted) {
        formDrawerVisible.value = false
      } else if (formId) {
        await openFormDrawer({ id: formId })
      }
    }
    const n = targetIds.length || 1
    ElMessage.success(n > 1 ? `拆单成功，已生成 ${n} 张新单` : '拆单成功')
  } catch (error) {
    ElMessage.error(formatApiError(error, '拆单失败'))
  } finally {
    formSplitSaving.value = false
  }
}

function onAuthLogout() {
  detailRows.value = []
  statusBoardStatsCache.value = {
    form: emptyStatusBoardCounts(),
    todoMarked: 0
  }
  canCreateMaterial.value = false
  canManageOutTh.value = false
  canDeleteOutTh.value = false
  canSplitMergeForm.value = false
  canExport.value = false
  canFormEdit.value = false
  canEditUrgencyFlag.value = false
  canCreateFormFromMaterials.value = false
  canExtendedEntry.value = false
  canViewBlocked.value = false
  canEditBlocked.value = false
  canViewCustoms.value = false
  canEditCustomsModels.value = false
  canViewWarehouse.value = false
  canEditWarehouse.value = false
  canAccessFiles.value = false
  canAccessTodo.value = false
  isViewer.value = false
  isPmc.value = false
  canGrantRoles.value = false
  customsPendingCount.value = 0
  pmcFormCreatorFilterInitialized.value = false
  Object.keys(formHeaderFilterAllowed).forEach(key => delete formHeaderFilterAllowed[key])
  formRows.value = []
  activeTab.value = 'form'
}

async function queryData() {
  if (!authenticated.value) return
  const [startMonth, endMonth] = monthRange.value || []
  loading.value = true
  try {
    const ledgerScope = isPmc.value ? 'mine' : 'all'
    const [formsRes, ledgerRes] = await Promise.all([
      getOutThForms({ startMonth, endMonth, scope: ledgerScope }),
      getOutThLedgerReadonly({ startMonth, endMonth, scope: ledgerScope })
    ])
    const formsData = formsRes?.data || {}
    formRows.value = Array.isArray(formsData.formList) ? formsData.formList.map(r => ({
      ...r,
      status: normalizeOutThStatus(r.status),
      inTodo: !!r.inTodo,
      sharedToMe: !!r.sharedToMe,
      sharedWith: Array.isArray(r.sharedWith) ? r.sharedWith : [],
      lastStatusAt: formatOutThDateTime(r.lastStatusAt) || '',
      createdAt: formatOutThDateTime(r.createdAt) || '',
      updatedAt: formatOutThDateTime(r.updatedAt) || '',
      lineCount: Number(r.lineCount) || (Array.isArray(r.lines) ? r.lines.length : 0),
      customsSummary: r.customsSummary || summarizeFormCustoms(r.lines)
    })) : []
    const data = ledgerRes?.data || {}
    detailRows.value = Array.isArray(data.detailList) ? data.detailList.map(r => {
      const row = { ...r }
      row.status = normalizeOutThStatus(row.status)
      row.inTodo = !!row.inTodo
      row.hasForm = row.hasForm !== false && !!(row.formId || row.formNo)
      row.formBound = row.hasForm ? '有表单' : '无表单'
      row.formNo = row.formNo || ''
      if (row.customsInfo) row.customsInfo = OUT_TH_CUSTOMS_OPTIONS.includes(row.customsInfo) ? row.customsInfo : row.customsInfo
      normalizeOutThRowDates(row, { silent: true })
      return row
    }).filter(row => String(row.formNo || '').trim()) : []
    if (!canAccessTodo.value && activeTab.value === 'todo') {
      activeTab.value = 'form'
    }
    selectedDetailRows.value = []
    selectedFormRows.value = []
    rebuildSlicers()
    reapplyPendingHomeStatus()
    // PMC：后端已 scope=mine（含分享）；表头创建人默认勾选当前结果里出现的创建人，避免把「分享给我」的单滤掉
    if (isPmc.value && !pmcFormCreatorFilterInitialized.value) {
      const creators = new Set(
        formRows.value
          .map((r) => String(r?.createdBy || '').trim())
          .filter(Boolean)
      )
      const mine = String(authUsername.value || '').trim()
      if (mine) creators.add(mine)
      if (creators.size) {
        formHeaderFilterAllowed.createdBy = creators
      }
      pmcFormCreatorFilterInitialized.value = true
    }
    await loadStatusBoardStats()
    refreshStatusBoardFormCounts()
    refreshCustomsModelKeySet()
    refreshCustomsPendingCount()
    await flushPendingHomeAction()
    refreshWarehouseLocationOptions()
  } catch (error) {
    const authFail =
      error?.response?.status === 401 ||
      (error?.message && /登录|请先登录/.test(String(error.message)))
    // 鉴权清理由 poi 拦截器 + Shell（embed 会通知父页）；勿再向父页要失效 token
    ElMessage.error(authFail ? (error.message || '登录已失效，请重新登录') : formatApiError(error, '查询失败'))
  } finally {
    loading.value = false
    nextTick(() => {
      observeOutThTableWraps()
      updateOutThTableLayout()
    })
  }
}

function onFillDialogBeforeClose(done) {
  if (fillDialogSaving.value && !fillDialogForceClose.value) return
  fillDialogForceClose.value = false
  done()
}

function onFillDialogClosed() {
  fillDialogForceClose.value = false
  fillIsSingleRowEdit.value = false
  fillIsSingleRowCreate.value = false
  fillDialogMode.value = 'create'
  fillFormEditMeta.value = null
  resetFillHistory()
}

function resetFillHistory() {
  fillUndoStack.value = []
  fillEditHistorySaved = false
  fillEditStartValue = null
  clearFillModelFlash()
}

function clearFillModelFlash() {
  if (fillFlashTimer != null) {
    clearTimeout(fillFlashTimer)
    fillFlashTimer = null
  }
  fillFlashRows.value = new Set()
  fillFlashProp.value = ''
  fillModelGuideVisible.value = false
  fillModelGuideStyle.value = {}
  fillModelGuideBelow.value = false
}

function positionFillModelGuide(td) {
  if (!td || typeof window === 'undefined') {
    fillModelGuideVisible.value = false
    return
  }
  const rect = td.getBoundingClientRect()
  const bubbleW = 248
  const bubbleH = 68
  let left = rect.left + rect.width / 2 - bubbleW / 2
  left = Math.max(12, Math.min(left, window.innerWidth - bubbleW - 12))
  let top = rect.top - bubbleH - 16
  let placeBelow = false
  if (top < 8) {
    top = rect.bottom + 16
    placeBelow = true
  }
  fillModelGuideBelow.value = placeBelow
  fillModelGuideStyle.value = {
    left: `${Math.round(left)}px`,
    top: `${Math.round(top)}px`,
    width: `${bubbleW}px`,
    '--guide-arrow-left': `${Math.round(rect.left + rect.width / 2 - left)}px`
  }
  fillModelGuideVisible.value = true
}

/** 指定列闪红并聚焦首个错误格；showGuide 仅料号缺省提示气泡 */
function flashFillCells(prop, rowIndexes, { showGuide = false, startEdit = true } = {}) {
  const indexes = Array.isArray(rowIndexes) ? rowIndexes.filter(i => i >= 0) : []
  const set = new Set(indexes.length ? indexes : [])
  if (!set.size || !prop) return
  clearFillModelFlash()
  fillFlashProp.value = prop
  fillFlashRows.value = set
  const colIndex = fillColumns.value.findIndex(c => c.prop === prop)
  const first = [...set].sort((a, b) => a - b)[0]
  if (first != null && colIndex >= 0) {
    const targetPage = Math.floor(first / fillPageSize.value) + 1
    if (targetPage !== fillPageNum.value) fillPageNum.value = targetPage
    setFillSelection(first, colIndex)
    nextTick(() => {
      const td = fillTableWrapper.value?.querySelector?.(
        `td[data-fill-row="${first}"][data-fill-prop="${prop}"]`
      )
      td?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' })
      requestAnimationFrame(() => {
        if (showGuide) positionFillModelGuide(td)
        if (startEdit) startFillEdit(first, colIndex, prop, false, { selectAll: true })
      })
    })
  }
  if (fillFlashTimer != null) clearTimeout(fillFlashTimer)
  fillFlashTimer = setTimeout(() => {
    clearFillModelFlash()
  }, 3200)
}

/** 料号格闪烁提示，并定位到首个缺料号单元格 */
function flashFillModelCells(rowIndexes) {
  const indexes = Array.isArray(rowIndexes) ? rowIndexes.filter(i => i >= 0) : []
  flashFillCells('model', indexes.length ? indexes : (fillRows.value.length ? [0] : []), { showGuide: true })
}

function flashFillVersionCells(rowIndexes) {
  flashFillCells('version', rowIndexes, { showGuide: false, startEdit: true })
}

function snapshotFillRows() {
  return JSON.parse(JSON.stringify(fillRows.value))
}

function saveFillHistory() {
  fillUndoStack.value.push(snapshotFillRows())
  if (fillUndoStack.value.length > FILL_HISTORY_MAX) fillUndoStack.value.shift()
}

function restoreFillSnapshot(snapshot) {
  fillRows.value = JSON.parse(JSON.stringify(snapshot))
  if (!fillRows.value.length && fillDialogMode.value !== 'extended') {
    fillRows.value.push(createEmptyFillRow())
  }
  const maxRow = Math.max(0, fillRows.value.length - 1)
  const maxCol = Math.max(0, fillColumns.value.length - 1)
  const rowIndex = Math.min(Math.max(0, fillSelectedCell.value.rowIndex), maxRow)
  const colIndex = Math.min(Math.max(0, fillSelectedCell.value.colIndex), maxCol)
  fillSelectedCell.value = { rowIndex, colIndex }
  fillSelectionAnchor.value = { rowIndex, colIndex }
  fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
  fillEditHistorySaved = false
  const targetPage = Math.floor(rowIndex / fillPageSize.value) + 1
  if (targetPage !== fillPageNum.value) fillPageNum.value = targetPage
}

function undoFillChange() {
  stopFillEdit()
  if (!fillUndoStack.value.length) {
    ElMessage.error('暂无可撤销操作')
    return
  }
  const prev = fillUndoStack.value.pop()
  restoreFillSnapshot(prev)
}

function onFillDialogWindowKeyDown(event) {
  if (!fillDialogVisible.value || fillDialogSaving.value) return
  if (handleFillShortcut(event)) return
  // 粘贴后焦点可能不在表格上：全局 Enter 仍触发自动获取
  if (
    event.key === 'Enter'
    && !event.shiftKey
    && !event.ctrlKey
    && !event.metaKey
    && !event.altKey
    && fillShowMaterialAutofill.value
    && !fillAutofillLoading.value
  ) {
    const tag = String(event.target?.tagName || '').toUpperCase()
    const inOtherTextarea = tag === 'TEXTAREA' && !event.target?.closest?.('.excel-table-wrapper')
    if (inOtherTextarea) return
    // 单元格 input 内的 Enter 由 finishFillCellAndMoveNext 处理，避免重复触发
    if (event.target?.closest?.('input.cell-input')) return
    if (event.target?.closest?.('.cell-date-edit')) return
    if (event.target?.closest?.('.el-select')) return
    event.preventDefault()
    event.stopPropagation()
    autofillFillRowsByModel()
  }
}

watch(fillDialogVisible, (open) => {
  if (typeof window === 'undefined') return
  if (open) {
    window.addEventListener('keydown', onFillDialogWindowKeyDown, true)
  } else {
    window.removeEventListener('keydown', onFillDialogWindowKeyDown, true)
    onFillColResizeUp()
  }
})

function initFillEditor(rows) {
  resetFillHistory()
  fillRows.value = cloneFillRowsWithNormalizedDates(rows)
  fillSelectionAnchor.value = { rowIndex: 0, colIndex: 0 }
}

async function openAddRowDialog() {
  if (!canCreateMaterial.value) {
    ElMessage.error('仅 PMC 可新增物料')
    return
  }
  await refreshCustomsModelKeySet()
  await refreshWarehouseLocationOptions()
  fillIsSingleRowEdit.value = false
  fillIsSingleRowCreate.value = true
  fillDialogMode.value = 'create'
  const empty = createEmptyFillRow()
  syncFillRowCustomsInfo(empty)
  initFillEditor([empty])
  fillPageNum.value = 1
  fillPageSize.value = 100
  fillSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
  fillDialogVisible.value = true
  nextTick(() => {
    fillTableWrapper.value?.focus?.()
  })
}

function openExtendedEntryDialog() {
  if (!canExtendedEntry.value) {
    ElMessage.error('当前账号无扩展录入权限')
    return
  }
  // 扩展录入不预置空行，用「选择单号」载入
  openExtendedEntryWithRows([])
}

const extendedEntryHistoryVisible = ref(false)
const extendedEntryHistoryLoading = ref(false)
const extendedEntryHistoryKeyword = ref('')
const extendedEntryHistoryRows = ref([])

async function loadExtendedEntryHistory() {
  if (extendedEntryHistoryLoading.value) return
  extendedEntryHistoryLoading.value = true
  try {
    const res = await getOutThExtendedEntryHistory({
      keyword: String(extendedEntryHistoryKeyword.value || '').trim() || undefined,
      limit: 200
    })
    extendedEntryHistoryRows.value = Array.isArray(res?.data) ? res.data : []
  } catch (error) {
    extendedEntryHistoryRows.value = []
    ElMessage.error(formatApiError(error, '加载录入历史失败'))
  } finally {
    extendedEntryHistoryLoading.value = false
  }
}

function openExtendedEntryHistoryDialog() {
  extendedEntryHistoryVisible.value = true
}

const opHistoryVisible = ref(false)
const opHistoryLoading = ref(false)
const opHistoryKeyword = ref('')
const opHistoryRows = ref([])

async function loadOpHistory() {
  if (opHistoryLoading.value) return
  opHistoryLoading.value = true
  try {
    const res = await getOutThRecentOpLogs({
      keyword: String(opHistoryKeyword.value || '').trim() || undefined,
      limit: 200
    })
    opHistoryRows.value = Array.isArray(res?.data) ? res.data : []
  } catch (error) {
    opHistoryRows.value = []
    ElMessage.error(formatApiError(error, '加载操作记录失败'))
  } finally {
    opHistoryLoading.value = false
  }
}

function openOpHistoryDialog() {
  opHistoryVisible.value = true
}

const extendedFormPickVisible = ref(false)
/** load=载入到扩展录入表；export=Excel 选单号导出 */
const extendedFormPickPurpose = ref('load')
const extendedFormPickIds = ref([])
const extendedFormPickLoading = ref(false)
const extendedFormPickKeyword = ref('')
const extendedFormPickStatusFilter = ref([])
const extendedFormPickTableRef = ref(null)
const extendedFormPickSuppressSelection = ref(false)
const extendedFormPickPage = reactive({ pageNum: 1, pageSize: 50 })

/** 可选单据：当前出苏州日期范围内、非结案 */
const extendedFormPickSourceRows = computed(() => {
  const rows = Array.isArray(formRows.value) ? formRows.value : []
  return rows
    .filter(r => r?.id && String(r.formNo || '').trim() && normalizeOutThStatus(r.status) !== '结案')
    .map(r => ({
      ...r,
      status: normalizeOutThStatus(r.status),
      formNo: String(r.formNo || '').trim()
    }))
    .sort((a, b) => String(b.formNo).localeCompare(String(a.formNo)))
})

const extendedFormPickFilteredRows = computed(() => {
  const q = String(extendedFormPickKeyword.value || '').trim().toLowerCase()
  const statuses = Array.isArray(extendedFormPickStatusFilter.value)
    ? extendedFormPickStatusFilter.value.filter(Boolean)
    : []
  return extendedFormPickSourceRows.value.filter(row => {
    if (statuses.length && !statuses.includes(normalizeOutThStatus(row.status))) return false
    if (!q) return true
    const hay = [
      row.formNo,
      row.status,
      row.createdBy,
      row.remark,
      row.customsSummary,
      row.urgencyLevel
    ].map(v => String(v ?? '').toLowerCase()).join(' ')
    return hay.includes(q)
  })
})

const extendedFormPickPagedRows = computed(() => {
  const start = (extendedFormPickPage.pageNum - 1) * extendedFormPickPage.pageSize
  return extendedFormPickFilteredRows.value.slice(start, start + extendedFormPickPage.pageSize)
})

function resetExtendedFormPick() {
  extendedFormPickIds.value = []
  extendedFormPickLoading.value = false
  extendedFormPickKeyword.value = ''
  extendedFormPickStatusFilter.value = []
  extendedFormPickPage.pageNum = 1
  extendedFormPickSuppressSelection.value = false
  extendedFormPickPurpose.value = 'load'
}

function onExtendedFormPickFilterChange() {
  extendedFormPickPage.pageNum = 1
  nextTick(() => syncExtendedFormPickTableSelection())
}

function onExtendedFormPickPageSizeChange() {
  extendedFormPickPage.pageNum = 1
  nextTick(() => syncExtendedFormPickTableSelection())
}

function onExtendedFormPickSelectionChange(rows) {
  if (extendedFormPickSuppressSelection.value) return
  const pageIds = new Set(extendedFormPickPagedRows.value.map(r => r.id))
  const kept = extendedFormPickIds.value.filter(id => !pageIds.has(id))
  const selected = (Array.isArray(rows) ? rows : []).map(r => r.id).filter(Boolean)
  extendedFormPickIds.value = [...kept, ...selected]
}

/** 单击行即勾选/取消勾选 */
function onExtendedFormPickRowClick(row, column, event) {
  if (!row?.id) return
  if (column?.type === 'selection') return
  if (event?.target?.closest?.('.el-checkbox') || event?.target?.closest?.('.el-table-column--selection')) return
  const table = extendedFormPickTableRef.value
  if (!table) return
  const selected = extendedFormPickIds.value.includes(row.id)
  table.toggleRowSelection(row, !selected)
}

function syncExtendedFormPickTableSelection() {
  const table = extendedFormPickTableRef.value
  if (!table) return
  extendedFormPickSuppressSelection.value = true
  const idSet = new Set(extendedFormPickIds.value)
  extendedFormPickPagedRows.value.forEach(row => {
    table.toggleRowSelection(row, idSet.has(row.id))
  })
  nextTick(() => {
    extendedFormPickSuppressSelection.value = false
  })
}

function selectAllExtendedFormPickPage() {
  const table = extendedFormPickTableRef.value
  if (!table) return
  extendedFormPickPagedRows.value.forEach(row => table.toggleRowSelection(row, true))
}

function clearExtendedFormPickSelection() {
  extendedFormPickIds.value = []
  const table = extendedFormPickTableRef.value
  if (!table) return
  extendedFormPickSuppressSelection.value = true
  table.clearSelection()
  nextTick(() => {
    extendedFormPickSuppressSelection.value = false
  })
}

function onExtendedFormPickOpened() {
  nextTick(() => syncExtendedFormPickTableSelection())
}

function openExtendedFormPickForLoad() {
  extendedFormPickPurpose.value = 'load'
  openExtendedFormPickDialog()
}

function onExtendedImportDownloadRequest() {
  extendedFormPickPurpose.value = 'export'
  openExtendedFormPickDialog()
}

async function openExtendedFormPickDialog() {
  extendedFormPickIds.value = []
  extendedFormPickKeyword.value = ''
  extendedFormPickStatusFilter.value = []
  extendedFormPickPage.pageNum = 1
  extendedFormPickVisible.value = true
  if (!extendedFormPickSourceRows.value.length) {
    extendedFormPickLoading.value = true
    try {
      await queryData()
    } catch {
      /* queryData 自己会提示 */
    } finally {
      extendedFormPickLoading.value = false
    }
  }
  if (!extendedFormPickSourceRows.value.length) {
    ElMessage.error('当前日期范围没有可载入的单据（不含结案），请先建单或调整日期')
  }
  nextTick(() => syncExtendedFormPickTableSelection())
}

function extendedFillRowKey(row) {
  const lineId = row?._lineId ?? row?.id
  if (lineId != null && String(lineId).trim() !== '') return `line:${lineId}`
  const legacyId = row?._legacyDetailId ?? row?.legacyDetailId
  if (legacyId != null && String(legacyId).trim() !== '') return `legacy:${legacyId}`
  // 无主键时退化为单号+料号+数量+箱数，尽量区分同料号多行
  return [
    String(row?.formNo || '').trim(),
    String(row?.model || '').trim(),
    String(row?.quantityPc || row?.quantity || '').trim(),
    String(row?.boxCount || '').trim(),
    String(row?.poSample || '').trim()
  ].join('||')
}

function isBlankExtendedFillRow(row) {
  if (!row) return true
  return !hasExtendedRowIdentity(row)
}

function stripBlankExtendedFillRows(rows) {
  return (Array.isArray(rows) ? rows : []).filter(r => !isBlankExtendedFillRow(r))
}

/** 把选中单号的明细写入当前扩展录入表（不保留空行） */
function applyExtendedPickRows(rows) {
  const list = stripBlankExtendedFillRows(rows)
  if (!list.length) return 0
  saveFillHistory()
  const existing = stripBlankExtendedFillRows(fillRows.value)
  if (!existing.length) {
    fillRows.value = cloneFillRowsWithNormalizedDates(list)
    saveFillHistory()
    fillPageNum.value = 1
    fillSelectedCell.value = { rowIndex: 0, colIndex: 0 }
    fillSelectionAnchor.value = { rowIndex: 0, colIndex: 0 }
    return list.length
  }
  const have = new Set(existing.map(extendedFillRowKey).filter(Boolean))
  const toAdd = list.filter(r => {
    const k = extendedFillRowKey(r)
    return k && !have.has(k)
  })
  if (!toAdd.length) {
    // 即便没有新增，也清掉表里残留空行
    if (existing.length !== (fillRows.value || []).length) {
      fillRows.value = cloneFillRowsWithNormalizedDates(existing)
      saveFillHistory()
    }
    return 0
  }
  fillRows.value = [...existing, ...cloneFillRowsWithNormalizedDates(toAdd)]
  saveFillHistory()
  return toAdd.length
}

async function confirmExtendedFormPick() {
  if (extendedFormPickLoading.value) return
  const ids = (extendedFormPickIds.value || []).filter(Boolean)
  if (!ids.length) {
    ElMessage.error('请先选择至少一个单号')
    return
  }
  extendedFormPickLoading.value = true
  try {
    const all = []
    let skippedClosed = 0
    let skippedEmpty = 0
    for (const id of ids) {
      const res = await getOutThForm(id)
      const data = res?.data || {}
      if (normalizeOutThStatus(data.status) === '结案') {
        skippedClosed++
        continue
      }
      const lines = Array.isArray(data.lines) ? data.lines : []
      if (!lines.length) {
        skippedEmpty++
        continue
      }
      for (const line of lines) {
        const mapped = lineToExtendedFillRow(line, data)
        if (hasExtendedRowIdentity(mapped)) all.push(mapped)
      }
    }
    if (!all.length) {
      const tips = []
      if (skippedClosed) tips.push(`${skippedClosed} 张结案`)
      if (skippedEmpty) tips.push(`${skippedEmpty} 张无明细`)
      ElMessage.error(tips.length ? `所选单据无法载入（${tips.join('、')}）` : '所选单据没有可载入的明细行')
      return
    }

    // Excel：选单号后导出明细（含行ID），供填写后回导
    if (extendedFormPickPurpose.value === 'export') {
      rememberExtendedImportBase(all)
      const exportRows = all.map(row => {
        const out = {}
        EXTENDED_IMPORT_COLUMNS.forEach(col => {
          out[col.prop] = row[col.prop] ?? ''
        })
        return out
      })
      importExcelDialogRef.value?.downloadDataRows?.(
        exportRows,
        importDialogMeta.value.templateFileName || 'OutTH_扩展录入_导入模板.xlsx'
      )
      extendedFormPickVisible.value = false
      const skipHint = (skippedClosed || skippedEmpty)
        ? `；已跳过结案 ${skippedClosed}、无明细 ${skippedEmpty}`
        : ''
      ElMessage.success(`已导出 ${exportRows.length} 行（${extendedImportAllowedFormNos.value.size} 个单号）${skipHint}，填写后请选择 Excel 导入`)
      return
    }

    // 扩展录入已打开：载入到当前表；否则新开扩展录入
    if (fillDialogVisible.value && fillDialogMode.value === 'extended') {
      const added = applyExtendedPickRows(all)
      extendedFormPickVisible.value = false
      if (!added) {
        ElMessage.info('所选明细均已在表中，未新增行')
      } else {
        const skipHint = (skippedClosed || skippedEmpty)
          ? `；已跳过结案 ${skippedClosed}、无明细 ${skippedEmpty}`
          : ''
        ElMessage.success(`已载入 ${added} 行${skipHint}`)
      }
      nextTick(() => fillTableWrapper.value?.focus?.())
      return
    }
    if (skippedClosed || skippedEmpty) {
      ElMessage.info(`已跳过：结案 ${skippedClosed}、无明细 ${skippedEmpty}`)
    }
    extendedFormPickVisible.value = false
    openExtendedEntryWithRows(all)
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载单据失败'))
  } finally {
    extendedFormPickLoading.value = false
  }
}

/** 将表单明细/物料行映射为扩展录入表格行 */
function lineToExtendedFillRow(line, formHeader = {}) {
  const row = createEmptyFillRow()
  const src = { ...formHeader, ...line }
  EXTENDED_ENTRY_COLUMNS.forEach(col => {
    const p = col.prop
    if (src[p] != null && String(src[p]).trim() !== '') {
      row[p] = displayOutThDate(src[p]) || src[p]
    }
  })
  row.formNo = String(src.formNo || formHeader.formNo || line?.formNo || '').trim()
  row.model = String(src.model || line?.model || '').trim()
  row.factoryCode = String(src.factoryCode || line?.factoryCode || formHeader.factoryCode || '1000').trim()
  row.warehouseLocation = String(
    src.warehouseLocation || src.warehouseType || line?.warehouseLocation || line?.warehouseType || ''
  ).trim()
  // 明细行主键：同单号下可有多行相同料号，保存必须按行 id 定位
  const lineId = line?.id ?? line?._lineId ?? src.id ?? src._lineId
  if (lineId != null && lineId !== '') row._lineId = Number(lineId) || lineId
  const legacyId = line?.legacyDetailId ?? line?._legacyDetailId ?? src.legacyDetailId
  if (legacyId != null && legacyId !== '') row._legacyDetailId = Number(legacyId) || legacyId
  if (line?.lineNo != null) row._lineNo = line.lineNo
  if (!row.actualSuzhouDate) {
    row.actualSuzhouDate = displayOutThDate(line?.actualSuzhouDate) || ''
  }
  if (!row.arriveThailandDate) {
    row.arriveThailandDate = displayOutThDate(line?.arriveThailandDate) || ''
  }
  return row
}

function hasExtendedRowIdentity(row) {
  return !!String(row?.formNo || '').trim() && !!String(row?.model || '').trim()
}

function extendedImportFallbackKey(row) {
  return [
    String(row?.formNo || '').trim(),
    String(row?.model || '').trim(),
    String(row?.quantityPc || row?.quantity || '').trim(),
    String(row?.boxCount || '').trim(),
    String(row?.poSample || '').trim()
  ].join('||')
}

/** 记住本次导出范围，供导入校验与行ID回写 */
function rememberExtendedImportBase(rows) {
  const list = stripBlankExtendedFillRows(rows)
  const formNos = new Set()
  const byLineId = new Map()
  const byFallback = new Map()
  list.forEach(row => {
    const formNo = String(row.formNo || '').trim()
    if (formNo) formNos.add(formNo)
    const lineId = row._lineId ?? row.id
    if (lineId != null && String(lineId).trim() !== '') {
      byLineId.set(String(lineId), { ...row })
    }
    const fb = extendedImportFallbackKey(row)
    if (fb && !byFallback.has(fb)) byFallback.set(fb, { ...row })
  })
  extendedImportAllowedFormNos.value = formNos
  extendedImportBaseByLineId.value = byLineId
  extendedImportBaseByFallbackKey.value = byFallback
}

/**
 * 校验并规范化扩展录入 Excel 行：
 * - 须先「选择单号导出」
 * - 单号须在导出范围内
 * - 行须能匹配导出明细（行ID 优先）
 * - 运单号、PO&样品、版本必填且格式合法
 */
function validateAndNormalizeExtendedImportRows(list) {
  const allowed = extendedImportAllowedFormNos.value
  if (!allowed || !allowed.size) {
    return { ok: false, error: '请先点击「选择单号导出」并导出明细，再导入填写后的 Excel' }
  }
  const byLineId = extendedImportBaseByLineId.value || new Map()
  const byFallback = extendedImportBaseByFallbackKey.value || new Map()
  const usedLineIds = new Set()
  const normalized = []
  const errors = []

  ;(Array.isArray(list) ? list : []).forEach((row, idx) => {
    const lineNo = idx + 1
    const formNo = String(row.formNo || '').trim()
    const model = String(row.model || '').trim()
    if (!formNo && !model) return
    if (!formNo || !model) {
      errors.push(`第 ${lineNo} 行须同时填写单号与料号`)
      return
    }
    if (!allowed.has(formNo)) {
      errors.push(`第 ${lineNo} 行单号「${formNo}」不在本次导出范围内`)
      return
    }
    const waybillNo = String(row.waybillNo || '').trim()
    if (!waybillNo) {
      errors.push(`第 ${lineNo} 行请填写必填项「运单号」`)
      return
    }
    const version = String(row.version || '').trim()
    if (!version) {
      errors.push(`第 ${lineNo} 行请填写必填项「版本」`)
      return
    }
    const po = String(row.poSample || '').trim()
    if (!po) {
      errors.push(`第 ${lineNo} 行请填写必填项「PO&样品」`)
      return
    }
    if (!isValidPoSample(po)) {
      errors.push(`第 ${lineNo} 行${poSampleErrorMessage(po)}`)
      return
    }

    const rawLineId = row._lineId ?? row.lineId
    const lineIdText = rawLineId != null && String(rawLineId).trim() !== '' ? String(rawLineId).trim() : ''
    let base = lineIdText ? byLineId.get(lineIdText) : null
    if (base && usedLineIds.has(lineIdText)) {
      errors.push(`第 ${lineNo} 行行ID「${lineIdText}」重复`)
      return
    }
    if (!base) {
      const fb = extendedImportFallbackKey({ ...row, formNo, model, poSample: po })
      base = byFallback.get(fb) || null
      // 再退化为单号+料号（仅当导出底稿中该组合唯一）
      if (!base) {
        const candidates = []
        byLineId.forEach(v => {
          if (String(v.formNo || '').trim() === formNo && String(v.model || '').trim() === model) {
            candidates.push(v)
          }
        })
        if (candidates.length === 1) base = candidates[0]
      }
    }
    if (!base) {
      errors.push(`第 ${lineNo} 行「${formNo} / ${model}」无法匹配导出明细（请勿改行ID、单号、料号）`)
      return
    }
    const baseLineId = base._lineId ?? base.id
    if (baseLineId != null && String(baseLineId).trim() !== '') {
      usedLineIds.add(String(baseLineId))
    }

    const next = createEmptyFillRow()
    EXTENDED_ENTRY_COLUMNS.forEach(col => {
      const fromImport = row[col.prop]
      if (fromImport != null && String(fromImport).trim() !== '') {
        next[col.prop] = fromImport
      } else if (base[col.prop] != null && String(base[col.prop]).trim() !== '') {
        next[col.prop] = base[col.prop]
      }
    })
    next.formNo = formNo
    next.model = model
    next.waybillNo = waybillNo
    next.poSample = normalizePoSample(po)
    next.factoryCode = String(base.factoryCode || row.factoryCode || '1000').trim() || '1000'
    if (String(next.warehouseLocation || '').trim()) {
      const resolved = resolveWarehouseLocationInput(next.warehouseLocation)
      if (resolved) {
        next.warehouseLocation = resolved.warehouseLocation
        next.factoryCode = resolved.factoryCode || next.factoryCode
      }
    }
    if (baseLineId != null && String(baseLineId).trim() !== '') {
      next._lineId = Number(baseLineId) || baseLineId
    }
    if (base._legacyDetailId != null) next._legacyDetailId = base._legacyDetailId
    if (base._lineNo != null) next._lineNo = base._lineNo
    normalized.push(next)
  })

  if (errors.length) {
    return { ok: false, error: errors[0], extraCount: Math.max(0, errors.length - 1) }
  }
  if (!normalized.length) {
    return { ok: false, error: '导入数据缺少有效「单号+料号」行' }
  }
  return { ok: true, rows: stripBlankExtendedFillRows(normalized) }
}

function openExtendedEntryWithRows(rows) {
  fillIsSingleRowEdit.value = false
  fillIsSingleRowCreate.value = false
  fillDialogMode.value = 'extended'
  // 扩展录入只保留有单号+料号的行，不塞空行
  const list = stripBlankExtendedFillRows(rows)
  initFillEditor(list)
  fillPageNum.value = 1
  fillPageSize.value = 100
  fillSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
  fillDialogVisible.value = true
  refreshWarehouseLocationOptions()
  nextTick(() => {
    fillTableWrapper.value?.focus?.()
  })
}

function isMissingWaybillStatusError(msg) {
  const text = String(msg || '')
  return /尚未完成扩展录入|须填写运单号/.test(text)
}

/** 按表单 id 载入明细并打开扩展录入 */
async function openExtendedEntryByFormId(formId) {
  if (formId == null || formId === '') {
    ElMessage.error('缺少单据信息，无法打开扩展录入')
    return
  }
  loading.value = true
  try {
    const res = await getOutThForm(formId)
    const data = res?.data || {}
    const lines = Array.isArray(data.lines) ? data.lines : []
    if (!lines.length) {
      ElMessage.error(`单号 ${data.formNo || formId} 无明细`)
      return
    }
    openExtendedEntryWithRows(lines.map(line => lineToExtendedFillRow(line, data)).filter(hasExtendedRowIdentity))
  } catch (error) {
    ElMessage.error(formatApiError(error, '打开扩展录入失败'))
  } finally {
    loading.value = false
  }
}

/** 缺运单号导致无法改已外发时，引导去扩展录入 */
async function offerOpenExtendedEntry(formId) {
  statusChangeVisible.value = false
  batchStatusVisible.value = false
  statusChangeSaving.value = false
  batchStatusSaving.value = false
  try {
    await ElMessageBox.confirm(
      '改为已外发前，须先完成<strong style="color:#c45656">扩展录入（填写运单号）</strong>。是否现在去填写？',
      '无法改为已外发',
      {
        type: 'error',
        dangerouslyUseHTMLString: true,
        confirmButtonText: '去扩展录入',
        cancelButtonText: '关闭',
        distinguishCancelAndClose: true
      }
    )
  } catch {
    return false
  }
  await openExtendedEntryByFormId(formId)
  return true
}

const batchExtendedEntryCount = computed(() => {
  if (activeTab.value === 'form') {
    return selectedFormRows.value.filter(r => r?.id).length
  }
  if (activeTab.value === 'detail') {
    return selectedDetailRows.value.filter(r =>
      String(r?.formNo || '').trim() && String(r?.model || '').trim()
    ).length
  }
  return 0
})

const canBatchExtendedEntry = computed(() => canExtendedEntry.value && batchExtendedEntryCount.value > 0)

/** 勾选单据/物料后批量打开扩展录入表格 */
async function openBatchExtendedEntry() {
  if (activeTab.value === 'detail') {
    const src = selectedDetailRows.value.filter(r =>
      String(r?.formNo || '').trim() && String(r?.model || '').trim()
    )
    if (!src.length) {
      ElMessage.error('请勾选已有单号的物料行，再批量扩展录入')
      return
    }
    openExtendedEntryWithRows(src.map(r => lineToExtendedFillRow(r, r)).filter(hasExtendedRowIdentity))
    return
  }
  const forms = selectedFormRows.value.filter(r => r?.id)
  if (!forms.length) {
    ElMessage.error('请先勾选单据')
    return
  }
  loading.value = true
  try {
    const all = []
    for (const f of forms) {
      const res = await getOutThForm(f.id)
      const data = res?.data || {}
      const lines = Array.isArray(data.lines) ? data.lines : []
      if (!lines.length) {
        ElMessage.error(`单号 ${data.formNo || f.formNo || f.id} 无明细，已跳过`)
        continue
      }
      for (const line of lines) {
        const mapped = lineToExtendedFillRow(line, data)
        if (hasExtendedRowIdentity(mapped)) all.push(mapped)
      }
    }
    if (!all.length) {
      ElMessage.error('所选单据没有可扩展的明细行')
      return
    }
    openExtendedEntryWithRows(all)
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载单据明细失败'))
  } finally {
    loading.value = false
  }
}

function openMaterialImportDialog() {
  importDialogType.value = 'material'
  importDialogVisible.value = true
}

function openExtendedImportDialog() {
  importDialogType.value = 'extended'
  importDialogVisible.value = true
}

function openBlockedImportDialog() {
  importDialogType.value = 'blocked'
  importDialogVisible.value = true
}

function openCustomsImportDialog() {
  importDialogType.value = 'customs'
  importDialogVisible.value = true
}

function openWarehouseImportDialog() {
  importDialogType.value = 'warehouse'
  importDialogVisible.value = true
}

async function onImportDialogConfirm(rows) {
  if (importDialogSaving.value) return
  const list = Array.isArray(rows) ? rows : []
  if (!list.length) {
    ElMessage.error('请先选择 Excel 文件')
    return
  }
  importDialogSaving.value = true
  try {
    if (importDialogType.value === 'material') {
      await refreshCustomsModelKeySet()
      await refreshWarehouseLocationOptions()
      fillIsSingleRowEdit.value = false
      fillIsSingleRowCreate.value = true
      fillDialogMode.value = 'create'
      fillFormEditMeta.value = null
      const normalized = list.map(row => {
        const next = createEmptyFillRow()
        Object.keys(next).forEach(key => {
          if (row[key] != null) next[key] = row[key]
        })
        // 导入列可能比填写列多/少：按模板列再覆盖一次
        MATERIAL_IMPORT_COLUMNS.forEach(col => {
          if (row[col.prop] != null) next[col.prop] = row[col.prop]
        })
        if (!String(next.urgencyLevel || '').trim()) next.urgencyLevel = '一般'
        syncFillRowCustomsInfo(next)
        return next
      })
      const importErrors = []
      normalized.forEach((row, idx) => {
        if (isFillRowEmpty(row)) return
        const urgency = String(row.urgencyLevel || '').trim()
        if (urgency && !OUT_TH_URGENCY_OPTIONS.includes(urgency)) {
          importErrors.push(`第 ${idx + 1} 行「紧急程度」仅允许：高、中、一般（当前：${urgency}）`)
          return
        }
        if (!urgency) row.urgencyLevel = '一般'
        const po = normalizePoSample(row.poSample)
        row.poSample = po
        if (!po) {
          importErrors.push(`第 ${idx + 1} 行请填写必填项「PO&样品」`)
        } else if (!isValidPoSample(po)) {
          importErrors.push(`第 ${idx + 1} 行${poSampleErrorMessage(po)}`)
        }
        const whErr = validateWarehouseOnFillRow(row, idx)
        if (whErr) importErrors.push(whErr)
      })
      if (importErrors.length) {
        ElMessage.error(importErrors[0])
        if (importErrors.length > 1) {
          ElMessage.error(`另有 ${importErrors.length - 1} 处校验未通过`)
        }
        return
      }
      initFillEditor(normalized)
      fillDialogVisible.value = true
      importDialogVisible.value = false
      ElMessage.success(`已载入 ${normalized.length} 行，请确认后保存`)
      return
    }
    if (importDialogType.value === 'extended') {
      fillIsSingleRowEdit.value = false
      fillIsSingleRowCreate.value = false
      fillDialogMode.value = 'extended'
      fillFormEditMeta.value = null
      const checked = validateAndNormalizeExtendedImportRows(list)
      if (!checked.ok) {
        ElMessage.error(checked.error)
        if (checked.extraCount > 0) {
          ElMessage.error(`另有 ${checked.extraCount} 处校验未通过`)
        }
        return
      }
      const normalized = checked.rows
      initFillEditor(normalized)
      fillDialogVisible.value = true
      importDialogVisible.value = false
      ElMessage.success(`已载入 ${normalized.length} 行（校验通过），请确认后保存`)
      return
    }
    if (importDialogType.value === 'blocked') {
      const models = list.map(row => String(row.model || '').trim()).filter(Boolean)
      const remark = String(list[0]?.remark || '').trim()
      const res = await createOutThBlockedModelsBatch(models, remark)
      ElMessage.success(res?.message || '导入成功')
      importDialogVisible.value = false
      blockedAddVisible.value = false
      await loadBlockedModels()
      return
    }
    if (importDialogType.value === 'customs') {
      const rows = list
        .map(row => ({
          model: String(row.model || '').trim(),
          productName: String(row.productName || '').trim()
        }))
        .filter(row => row.model)
      if (!rows.length) {
        ElMessage.error('请至少填写一列料号')
        return
      }
      const res = await createOutThCustomsModelsBatch(rows)
      ElMessage.success(res?.message || '导入成功')
      importDialogVisible.value = false
      customsAddVisible.value = false
      await loadCustomsModels()
      await queryData()
      return
    }
    if (importDialogType.value === 'warehouse') {
      const rows = list
        .map(row => ({
          factoryCode: String(row.factoryCode || '1000').trim(),
          warehouseName: String(row.warehouseName || '').trim(),
          sapLocation: String(row.sapLocation || '').trim(),
          warehouseStatus: String(row.warehouseStatus || '仓库启用').trim()
        }))
        .filter(row => row.warehouseName && row.sapLocation)
      if (!rows.length) {
        ElMessage.error('请至少填写一行：仓库名称 + SAP 库存地点')
        return
      }
      const res = await importWarehouseLocationsRows(rows)
      const created = res?.data?.createdCount ?? 0
      const skipped = res?.data?.skippedCount ?? 0
      ElMessage.success(res?.message || `导入完成：新增 ${created} 条${skipped ? `，跳过 ${skipped} 条` : ''}`)
      importDialogVisible.value = false
      warehouseAddVisible.value = false
      await loadWarehouseLocations()
      await refreshWarehouseLocationOptions()
      return
    }
  } catch (error) {
    ElMessage.error(formatApiError(error, '导入失败'))
  } finally {
    importDialogSaving.value = false
  }
}

async function importWarehouseLocationsRows(rows) {
  try {
    return await createOutThWarehouseLocationsBatch(rows)
  } catch (error) {
    const status = error?.response?.status
    if (status !== 404 && status !== 405) throw error
    let created = 0
    let skipped = 0
    for (const row of rows) {
      try {
        await createOutThWarehouseLocation(row)
        created++
      } catch {
        skipped++
      }
    }
    if (created === 0 && skipped > 0) {
      throw error
    }
    return {
      message: `导入完成：新增 ${created} 条${skipped ? `，跳过 ${skipped} 条` : ''}`,
      data: { createdCount: created, skippedCount: skipped }
    }
  }
}

async function openModifyRow(row, tab) {
  if (isDetailFormClosed(row)) {
    ElMessage.error('已完结物料不可编辑')
    return
  }
  if (!canOperateRow(row)) {
    ElMessage.error('当前账号无物料编辑权限')
    return
  }
  const id = row?.id
  if (id == null || id === '') {
    ElMessage.error('该行没有数据库主键，无法编辑。请重新查询后重试。')
    return
  }
  await refreshCustomsModelKeySet()
  await refreshWarehouseLocationOptions()
  fillIsSingleRowEdit.value = true
  fillIsSingleRowCreate.value = false
  fillDialogMode.value = 'edit'
  const cloned = JSON.parse(JSON.stringify(row))
  syncFillRowCustomsInfo(cloned)
  initFillEditor([cloned])
  fillPageNum.value = 1
  fillPageSize.value = 100
  fillSelectedCell.value = { rowIndex: 0, colIndex: 0 }
  fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
  fillDialogVisible.value = true
  nextTick(() => {
    fillTableWrapper.value?.focus?.()
  })
}

function rowToUpdatePayload(row, tab) {
  // 物料新增/编辑只提交新增物料列，避免把扩展录入字段写成空串覆盖库内值
  const cols = MATERIAL_FILL_COLUMNS
  const o = {}
  cols.forEach(c => {
    o[c.prop] = row[c.prop] ?? ''
  })
  if (!String(o.urgencyLevel || '').trim()) o.urgencyLevel = '一般'
  const resolved = resolveWarehouseLocationInput(o.warehouseLocation)
  if (resolved) {
    o.factoryCode = resolved.factoryCode
    o.warehouseLocation = resolved.warehouseLocation
  } else if (String(row.factoryCode || '').trim()) {
    o.factoryCode = String(row.factoryCode).trim()
  }
  return o
}

async function removeTodoFromMark(row) {
  if (!canAccessTodo.value || todoActionSaving.value) {
    if (!canAccessTodo.value) ElMessage.error('仅物料管理员可挪出待办')
    return
  }
  const todoId = row?.todoId
  if (todoId == null || todoId === '') {
    ElMessage.error('该行未标记待办')
    return
  }
  try {
    await ElMessageBox.confirm(
      '确认将该条取消待办？列表中的对应记录不会被删除。',
      '取消待办',
      { type: 'error', confirmButtonText: '取消待办', cancelButtonText: '返回' }
    )
  } catch {
    return
  }
  if (todoActionSaving.value) return
  todoActionSaving.value = true
  try {
    await deleteOutThTodo(todoId)
    await queryData()
    ElMessage.success('已取消待办')
  } catch (error) {
    ElMessage.error(formatApiError(error, '取消待办失败'))
  } finally {
    todoActionSaving.value = false
  }
}

async function deleteTableRow(row) {
  if (loading.value) return
  if (!canDeleteOutTh.value) {
    ElMessage.error('仅 PMC 可删除物料')
    return
  }
  if (!canDeleteDetailRow(row)) {
    if (isDetailBoundToForm(row)) {
      ElMessage.error(deleteDetailDisabledHint(row) || '有表单号的物料仅「待办」状态可删；最后一条请删整张单据')
    } else {
      ElMessage.error('当前不可删除该行')
    }
    return
  }
  const id = row?.id
  if (id == null || id === '') {
    ElMessage.error('该行没有数据库主键，无法操作。请重新查询后重试。')
    return
  }
  const bound = isDetailBoundToForm(row)
  const modelHint = String(row?.model || '').trim()
  const modelPart = modelHint ? `（料号 ${modelHint}）` : ''
  try {
    await ElMessageBox.confirm(
      bound
        ? `删：将从单据 ${row.formNo || ''} 移除该物料行${modelPart}。\n\n仅「待办」可删；单据至少保留 1 条明细。`
        : `删：将从物料列表永久删除该行${modelPart}。`,
      '删除物料',
      { type: 'error', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  if (loading.value) return
  loading.value = true
  try {
    await deleteOutThDetail(id)
    if (detailDrawerVisible.value && detailDrawerRow.value?.id === id) {
      detailDrawerVisible.value = false
    }
    await queryData()
    ElMessage.success('已删除')
  } catch (error) {
    ElMessage.error(formatApiError(error, '删除失败'))
  } finally {
    loading.value = false
  }
}

function isDetailBoundToForm(row) {
  if (!row) return false
  if (row.hasForm === false || row.formBound === '无表单') return false
  return !!(row.formId || row.formNo)
}

function createEmptyFillRow() {
  const row = {}
  fillColumns.value.forEach(col => { row[col.prop] = '' })
  if (fillDialogMode.value === 'extended') return row
  row.status = '待办'
  row.urgencyLevel = '一般'
  row.customsInfo = '无'
  return row
}

function isFillStatusColumn(prop) {
  return prop === 'status'
}

function isFillCustomsColumn(prop) {
  return prop === 'customsInfo'
}

function isFillUrgencyColumn(prop) {
  return prop === 'urgencyLevel'
}

function isFillPoSampleColumn(prop) {
  return prop === 'poSample'
}

function beginFormRemarkEdit(row) {
  if (!canManageOutTh.value || !row?.id) return
  formRemarkEditingId.value = row.id
  formRemarkDraft.value = String(row.remark || '')
  nextTick(() => {
    const el = document.querySelector('.form-admin-remark-input textarea')
    el?.focus?.()
  })
}

function patchFormRowFromServer(id, data) {
  if (!id || !data) return
  const idx = formRows.value.findIndex(r => r.id === id)
  if (idx < 0) return
  const prev = formRows.value[idx]
  const lines = Array.isArray(data.lines) ? data.lines : prev.lines
  const nextData = { ...data }
  delete nextData.adminRemarkChanged
  delete nextData.creatorNotifyQueued
  delete nextData.creatorNotifyReason
  formRows.value[idx] = {
    ...prev,
    ...nextData,
    lines,
    status: normalizeOutThStatus(data.status || prev.status),
    remark: data.remark != null ? data.remark : prev.remark,
    inTodo: data.inTodo != null ? !!data.inTodo : prev.inTodo
  }
}

async function commitFormRemark(row) {
  if (!row?.id || formRemarkSaving.value) return
  if (formRemarkEditingId.value !== row.id) return
  const next = String(formRemarkDraft.value || '').trim()
  const prev = String(row.remark || '').trim()
  formRemarkEditingId.value = null
  if (next === prev) return
  formRemarkSaving.value = true
  try {
    const res = await saveOutThAdminRemarks(row.id, { formRemark: next })
    patchFormRowFromServer(row.id, res?.data)
    const changed = !!res?.data?.adminRemarkChanged
    if (!changed) {
      ElMessage.success('表单备注未变化')
    } else if (res?.data?.creatorNotifyQueued) {
      ElMessage.success('表单备注已保存，已通知创建人')
    } else {
      const reason = String(res?.data?.creatorNotifyReason || '').trim()
      ElMessage.warning(reason ? `表单备注已保存，未通知创建人：${reason}` : '表单备注已保存，未通知创建人')
    }
  } catch (error) {
    ElMessage.error(formatApiError(error, '保存表单备注失败'))
  } finally {
    formRemarkSaving.value = false
  }
}

function formatExtendedStatusResult(data) {
  const changed = Array.isArray(data?.statusChanged) ? data.statusChanged.filter(Boolean) : []
  const failed = Array.isArray(data?.statusFailed) ? data.statusFailed : []
  const parts = []
  if (changed.length) parts.push(`已自动转为已外发：${changed.join('、')}`)
  if (failed.length) {
    const detail = failed.slice(0, 2).map(item => {
      const no = item?.formNo || ''
      const msg = item?.message || '未能变更状态'
      return no ? `${no} ${msg}` : msg
    }).join('；')
    parts.push(`未自动转为已外发：${detail}${failed.length > 2 ? '…' : ''}`)
  }
  return parts.join('。')
}

function poSampleLabelModifier(value) {
  const next = normalizePoSample(value)
  if (next === 'PO') return 'po'
  if (next === '样品') return 'sample'
  return 'empty'
}

function onFillPoSamplePick(row, value) {
  if (!row) return
  const next = normalizePoSample(value)
  if (!PO_SAMPLE_OPTIONS.includes(next)) return
  if (normalizePoSample(row.poSample) === next) return
  saveFillHistory()
  row.poSample = next
  touchFillCell(row, 'poSample')
}

function isFillWarehouseColumn(prop) {
  return prop === 'warehouseLocation'
}

/** 扩展录入：单号、料号仅作定位键，不可改 */
function isFillReadonlyKeyProp(prop) {
  return fillDialogMode.value === 'extended' && EXTENDED_READONLY_PROPS.has(prop)
}

function touchFillCell(row, prop) {
  if (!row || !prop || isFillReadonlyKeyProp(prop)) return
  if (!row._touch) row._touch = {}
  row._touch[prop] = ++fillTouchSeq
}

/**
 * 同单号多行时，仅「备注」按最近改动合并。
 * 出苏州/到厂日期按行保留，避免整单被盖成同一天。
 */
function reconcileExtendedFormLevelFields(rows) {
  const groups = new Map()
  rows.forEach(row => {
    const formNo = String(row?.formNo || '').trim()
    if (!formNo) return
    if (!groups.has(formNo)) groups.set(formNo, [])
    groups.get(formNo).push(row)
  })
  groups.forEach(group => {
    if (group.length < 2) return
    EXTENDED_FORM_LEVEL_PROPS.forEach(prop => {
      const touched = group.some(row => (Number(row._touch?.[prop]) || 0) > 0)
      let bestVal = ''
      let bestTouch = -1
      group.forEach(row => {
        const v = String(row[prop] ?? '').trim()
        if (!v) return
        const t = Number(row._touch?.[prop]) || 0
        if (touched) {
          if (t > bestTouch) {
            bestTouch = t
            bestVal = v
          }
        } else {
          bestVal = v
        }
      })
      if (!bestVal) return
      group.forEach(row => {
        row[prop] = bestVal
      })
    })
  })
}

/** 把表格里仍聚焦/未 blur 的 input 值刷回 fillRows，避免「看着有字、保存却是旧值」 */
function syncFillInputsFromDom() {
  const wrap = fillTableWrapper.value
  if (!wrap?.querySelectorAll) return
  const inputs = wrap.querySelectorAll('input.cell-input, input.cell-date-text')
  inputs.forEach(input => {
    const td = input.closest?.('td')
    if (!td) return
    const rowAttr = td.getAttribute('data-fill-row')
    const prop = td.getAttribute('data-fill-prop')
    if (rowAttr == null || !prop) return
    const rowIdx = Number(rowAttr)
    if (!Number.isInteger(rowIdx) || rowIdx < 0) return
    const row = fillRows.value[rowIdx]
    if (!row) return
    if (isFillReadonlyKeyProp(prop) && String(row[prop] ?? '').trim()) return
    const next = String(input.value ?? '')
    if (String(row[prop] ?? '') === next) return
    row[prop] = next
    touchFillCell(row, prop)
  })
}

async function flushFillEditorBeforeSave() {
  // 先刷 DOM，再处理当前编辑格（日期规范化等）
  syncFillInputsFromDom()
  const el = document.activeElement
  const rowIdx = fillEditingCell.value.rowIndex
  const colIdx = fillEditingCell.value.colIndex
  if (
    rowIdx >= 0
    && colIdx >= 0
    && el
    && (el.classList?.contains('cell-input') || el.classList?.contains('cell-date-text'))
  ) {
    const prop = fillColumns.value[colIdx]?.prop
    const row = fillRows.value[rowIdx]
    if (row && prop && !(isFillReadonlyKeyProp(prop) && String(row[prop] ?? '').trim())) {
      const next = el.value
      if (String(row[prop] ?? '') !== String(next ?? '')) {
        row[prop] = next
        touchFillCell(row, prop)
      } else if (fillEditStartValue != null && String(row[prop] ?? '') !== fillEditStartValue) {
        touchFillCell(row, prop)
      }
    }
  }
  if (rowIdx >= 0 && colIdx >= 0) {
    const prop = fillColumns.value[colIdx]?.prop
    const row = fillRows.value[rowIdx]
    if (row && prop && isFillDateColumn(prop)) {
      const raw = String(row[prop] ?? '').trim()
      if (raw) {
        const result = tryNormalizeOutThDate(raw, { allowExcelSerial: true })
        if (result.ok && result.value !== row[prop]) {
          row[prop] = result.value
          touchFillCell(row, prop)
        }
      }
    }
  }
  // 全表日期再扫一遍（粘贴后可能未进编辑态）
  fillRows.value.forEach((row, idx) => {
    if (!row) return
    OUT_TH_DATE_PROPS.forEach(prop => {
      const raw = String(row[prop] ?? '').trim()
      if (!raw) return
      const result = tryNormalizeOutThDate(raw, { allowExcelSerial: true })
      if (result.ok && result.value !== row[prop]) {
        row[prop] = result.value
        touchFillCell(row, prop)
      } else if (!result.ok) {
        // 留给 validateRowsDateFormat 提示；这里不改写
        void idx
      }
    })
  })
  fillDatePickerOpen.value = false
  stopFillEdit()
  await nextTick()
  syncFillInputsFromDom()
  // 仓位下拉：保存前把每行输入框里的模糊文本尝试解析为 SAP（未点选选项时）
  const whInputs = document.querySelectorAll('.fill-dialog .warehouse-select input')
  fillRows.value.forEach((row, idx) => {
    if (!row) return
    const sap = String(row.warehouseLocation ?? '').trim()
    if (sap) {
      const resolved = resolveWarehouseLocationInput(sap)
      if (resolved) {
        row.factoryCode = resolved.factoryCode
        row.warehouseLocation = resolved.warehouseLocation
      }
      return
    }
    const el = whInputs[idx]
    const typed = String(el?.value ?? '').trim()
    if (typed) applyWarehouseToFillRow(row, typed)
  })
}

function onFillUrgencyPick(row, level) {
  if (!row) return
  const next = normalizeUrgencyLevel(level) || '一般'
  const cur = normalizeUrgencyLevel(row.urgencyLevel) || '一般'
  if (next === cur) return
  saveFillHistory()
  row.urgencyLevel = next
  fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

function onFillWarehousePick(row, sapLocation) {
  if (!row) return
  const raw = String(sapLocation ?? '').trim()
  if (!raw) {
    if (!String(row.warehouseLocation || '').trim() && !String(row.factoryCode || '').trim()) return
    saveFillHistory()
    row.factoryCode = ''
    row.warehouseLocation = ''
    fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
    return
  }
  // 下拉选中 / 输入模糊值：统一走解析（支持 SAP、仓库名、名称(SAP) 等）
  const resolved = resolveWarehouseLocationInput(raw)
  if (!resolved) {
    ElMessage.warning(`未匹配到启用仓位：${raw}`)
    return
  }
  const nextSap = resolved.warehouseLocation
  const nextFactory = resolved.factoryCode
  const curSap = String(row.warehouseLocation || '').trim()
  const curFactory = String(row.factoryCode || '').trim()
  if (nextSap === curSap && nextFactory === curFactory) return
  saveFillHistory()
  row.factoryCode = nextFactory
  row.warehouseLocation = nextSap
  fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
}

function onFillWarehouseBlur(row) {
  if (!row) return
  const idx = fillRows.value.indexOf(row)
  const inputs = document.querySelectorAll('.fill-dialog .warehouse-select input')
  const typed = String(inputs[idx]?.value ?? '').trim()
  if (!typed) return
  const cur = String(row.warehouseLocation ?? '').trim()
  // 输入框仍是当前 SAP 时无需再解析；输入模糊名/其它 SAP 时回车或失焦解析
  if (typed === cur) return
  onFillWarehousePick(row, typed)
}

function statusTagType(status) {
  const v = normalizeOutThStatus(status)
  if (v === '结案') return 'success'
  if (v === '已外发') return 'warning'
  return 'info'
}

/** 状态按钮底色修饰符 */
function statusBtnModifier(status) {
  const v = normalizeOutThStatus(status)
  if (v === '已外发') return 'processing'
  if (v === '结案') return 'done'
  return 'pending'
}

function normalizeUrgencyLevel(level) {
  const v = String(level || '').trim()
  if (OUT_TH_URGENCY_OPTIONS.includes(v)) return v
  return ''
}

function urgencyBtnModifier(level) {
  const v = normalizeUrgencyLevel(level)
  if (v === '高') return 'high'
  if (v === '中') return 'medium'
  return 'normal'
}

function normalizeOutThStatus(status) {
  const v = String(status || '').trim()
  if (v === '待处理' || v === '待办') return '待办'
  if (v === '处理中' || v === '报关反馈' || v === '进行中' || v === '已办' || v === '已外发') return '已外发'
  if (v === '结案' || v === '已完成' || v === '已关闭' || v === '结办') return '结案'
  if (OUT_TH_STATUS_OPTIONS.includes(v)) return v
  return '待办'
}

function getStatusStepIndex(status) {
  return OUT_TH_STATUS_OPTIONS.indexOf(normalizeOutThStatus(status))
}

function getPrevStatus(status) {
  const idx = getStatusStepIndex(status)
  return idx > 0 ? OUT_TH_STATUS_OPTIONS[idx - 1] : null
}

function getNextStatus(status) {
  const idx = getStatusStepIndex(status)
  return idx >= 0 && idx < OUT_TH_STATUS_OPTIONS.length - 1 ? OUT_TH_STATUS_OPTIONS[idx + 1] : null
}

function isValidStatusStep(from, to) {
  const prev = getPrevStatus(from)
  const next = getNextStatus(from)
  return to === prev || to === next
}

/** 物料行编辑：按角色（PMC），不限创建人；结案只读 */
function canOperateRow(row) {
  if (isDetailFormClosed(row)) return false
  return canCreateMaterial.value
}

function onDetailSelectionChange(rows) {
  selectedDetailRows.value = Array.isArray(rows) ? rows : []
}

/** 物料列表：全表拖选，松开鼠标自动复制（制表符分隔，可贴 Excel） */
const detailLedgerCopyAnchor = ref(null)
const detailLedgerCopyFocus = ref(null)
const detailLedgerCopyDragging = ref(false)
const detailLedgerLastDragClient = ref({ x: 0, y: 0 })
let detailLedgerAutoScrollRafId = null

function getDetailLedgerCopyRange() {
  if (!detailLedgerCopyAnchor.value || !detailLedgerCopyFocus.value) return null
  const a = detailLedgerCopyAnchor.value
  const f = detailLedgerCopyFocus.value
  return {
    r0: Math.min(a.rowIndex, f.rowIndex),
    r1: Math.max(a.rowIndex, f.rowIndex),
    c0: Math.min(a.colIndex, f.colIndex),
    c1: Math.max(a.colIndex, f.colIndex)
  }
}

function isDetailLedgerCopyCellSelected(rowIndex, colIndex) {
  const range = getDetailLedgerCopyRange()
  if (!range) return false
  return rowIndex >= range.r0
    && rowIndex <= range.r1
    && colIndex >= range.c0
    && colIndex <= range.c1
}

function setDetailLedgerCopySelection(rowIndex, colIndex, { extend = false } = {}) {
  const maxRow = Math.max(0, pagedDetailRows.value.length - 1)
  const maxCol = Math.max(0, DETAIL_COLUMNS.length - 1)
  const r = Math.max(0, Math.min(maxRow, rowIndex))
  const c = Math.max(0, Math.min(maxCol, colIndex))
  if (!extend) detailLedgerCopyAnchor.value = { rowIndex: r, colIndex: c }
  detailLedgerCopyFocus.value = { rowIndex: r, colIndex: c }
}

function clearDetailLedgerCopySelection() {
  detailLedgerCopyAnchor.value = null
  detailLedgerCopyFocus.value = null
  detailLedgerCopyDragging.value = false
  stopDetailLedgerDragListeners()
}

function getDetailLedgerScrollWrap() {
  const root = detailTableRef.value?.$el
  if (!root) return null
  return root.querySelector('.el-table__body-wrapper .el-scrollbar__wrap')
    || root.querySelector('.el-table__body-wrapper')
}

function getDetailLedgerHeaderScrollWrap() {
  const root = detailTableRef.value?.$el
  if (!root) return null
  return root.querySelector('.el-table__header-wrapper .el-scrollbar__wrap')
    || root.querySelector('.el-table__header-wrapper')
}

function syncDetailLedgerHeaderScroll(scrollLeft) {
  const header = getDetailLedgerHeaderScrollWrap()
  if (header && header.scrollLeft !== scrollLeft) {
    header.scrollLeft = scrollLeft
  }
}

function updateDetailLedgerCopyFromPoint(clientX, clientY) {
  const under = document.elementFromPoint(clientX, clientY)
  const cell = under?.closest?.('[data-ledger-row]')
  if (!cell || !detailTableWrapRef.value?.contains(cell)) return
  const rowIndex = Number(cell.dataset.ledgerRow)
  const colIndex = Number(cell.dataset.ledgerCol)
  if (Number.isNaN(rowIndex) || Number.isNaN(colIndex)) return
  setDetailLedgerCopySelection(rowIndex, colIndex, { extend: true })
}

function isNearDetailLedgerScrollEdge(clientX, clientY, rect, edgePx) {
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  return leftIn < edgePx || rightIn < edgePx || topIn < edgePx || bottomIn < edgePx
}

function applyDetailLedgerDragScrollAndHitTest(clientX, clientY) {
  const wrap = getDetailLedgerScrollWrap()
  if (!wrap || !detailLedgerCopyDragging.value) return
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
  if (dx !== 0) {
    wrap.scrollLeft += dx
    syncDetailLedgerHeaderScroll(wrap.scrollLeft)
  }
  if (dy !== 0) wrap.scrollTop += dy
  updateDetailLedgerCopyFromPoint(clientX, clientY)
}

function ensureDetailLedgerAutoScrollLoop() {
  if (detailLedgerAutoScrollRafId != null) return
  const wrap = getDetailLedgerScrollWrap()
  if (!wrap || !detailLedgerCopyDragging.value) return
  const EDGE = 48
  const { x, y } = detailLedgerLastDragClient.value
  const rect = wrap.getBoundingClientRect()
  if (!isNearDetailLedgerScrollEdge(x, y, rect, EDGE)) return

  const tick = () => {
    detailLedgerAutoScrollRafId = null
    if (!detailLedgerCopyDragging.value) return
    const wrap2 = getDetailLedgerScrollWrap()
    if (!wrap2) return
    const { x: lx, y: ly } = detailLedgerLastDragClient.value
    applyDetailLedgerDragScrollAndHitTest(lx, ly)
    const r = wrap2.getBoundingClientRect()
    if (detailLedgerCopyDragging.value && isNearDetailLedgerScrollEdge(lx, ly, r, EDGE)) {
      detailLedgerAutoScrollRafId = requestAnimationFrame(tick)
    }
  }
  detailLedgerAutoScrollRafId = requestAnimationFrame(tick)
}

function onDetailLedgerDragMouseMove(event) {
  if (!detailLedgerCopyDragging.value) return
  detailLedgerLastDragClient.value = { x: event.clientX, y: event.clientY }
  applyDetailLedgerDragScrollAndHitTest(event.clientX, event.clientY)
  ensureDetailLedgerAutoScrollLoop()
}

function stopDetailLedgerDragListeners() {
  if (typeof window !== 'undefined') {
    window.removeEventListener('mousemove', onDetailLedgerDragMouseMove)
  }
  if (detailLedgerAutoScrollRafId != null) {
    cancelAnimationFrame(detailLedgerAutoScrollRafId)
    detailLedgerAutoScrollRafId = null
  }
}

function onDetailLedgerCopyMouseDown(event, rowIndex, colIndex) {
  if (event.button !== 0) return
  detailLedgerCopyDragging.value = true
  setDetailLedgerCopySelection(rowIndex, colIndex, { extend: !!event.shiftKey })
  detailLedgerLastDragClient.value = { x: event.clientX, y: event.clientY }
  if (typeof window !== 'undefined') {
    window.addEventListener('mousemove', onDetailLedgerDragMouseMove, { passive: true })
  }
}

function onDetailLedgerCopyMouseEnter(rowIndex, colIndex) {
  if (!detailLedgerCopyDragging.value) return
  setDetailLedgerCopySelection(rowIndex, colIndex, { extend: true })
}

function endDetailLedgerCopyDrag() {
  if (!detailLedgerCopyDragging.value) return
  detailLedgerCopyDragging.value = false
  stopDetailLedgerDragListeners()
  if (getDetailLedgerCopyRange()) {
    void copyDetailLedgerSelectionToClipboard()
  }
}

function formatDetailLedgerCellForCopy(row, prop) {
  if (!row || !prop) return ''
  if (prop === 'status') return normalizeOutThStatus(row.status) || ''
  if (prop === 'formNo') return String(row.formNo || '').trim()
  if (prop === 'urgencyLevel') return normalizeUrgencyLevel(row.urgencyLevel || '一般') || '一般'
  if (prop === 'warehouseLocation') return formatWarehouseLocationDisplay(row) || ''
  if (isOutThDateColumn(prop)) return displayOutThDate(row[prop]) || ''
  const v = row[prop]
  if (v == null || v === '') return ''
  return String(v).trim()
}

async function copyDetailLedgerSelectionToClipboard() {
  const range = getDetailLedgerCopyRange()
  if (!range) return false
  const { r0, r1, c0, c1 } = range
  const rows = pagedDetailRows.value
  const lines = []
  for (let r = r0; r <= r1; r++) {
    const cells = []
    for (let c = c0; c <= c1; c++) {
      const prop = DETAIL_COLUMNS[c]?.prop
      cells.push(formatDetailLedgerCellForCopy(rows[r], prop))
    }
    lines.push(cells.join('\t'))
  }
  const text = lines.join('\n')
  if (!text.trim()) {
    ElMessage.warning('选区没有可复制的内容')
    return false
  }
  const rowCount = r1 - r0 + 1
  const colCount = c1 - c0 + 1
  const okMsg = rowCount === 1 && colCount === 1
    ? '已复制'
    : `已复制 ${rowCount} 行 × ${colCount} 列`
  const ok = await copyPlainTextToClipboard(text, okMsg)
  if (ok) clearDetailLedgerCopySelection()
  return ok
}

function onWindowMouseUpForCopy() {
  endFillSelectingDrag()
  endDetailLedgerCopyDrag()
}

watch(
  () => [activeTab.value, detailPage.pageNum, detailPage.pageSize],
  () => clearDetailLedgerCopySelection()
)

function onTodoSelectionChange(rows) {
  selectedTodoRows.value = Array.isArray(rows) ? rows : []
}

function onStatusTagClick(row, tab) {
  if (!canManageOutTh.value) {
    ElMessage.error('仅物料管理员可变更状态')
    return
  }
  openStatusChangeDialog(row, tab)
}

const statusChangeVisible = ref(false)
const statusLogVisible = ref(false)
const statusChangeSaving = ref(false)
const statusChangeLogs = ref([])
const statusChangeForm = reactive({
  tabName: 'detail',
  recordId: null,
  fromStatus: '待办',
  toStatus: '',
  arriveThailandDate: '',
  customsSummary: '全无',
  customsInfo: '无',
  extendedEntryOk: true,
  formIdForExtended: null
})
const selectedDetailRows = ref([])
const selectedTodoRows = ref([])
const hasSelectedInTodo = computed(() =>
  selectedDetailRows.value.some(r => r?.inTodo && r?.todoId != null && r.todoId !== '')
)
const batchStatusVisible = ref(false)
const batchStatusSaving = ref(false)
const batchStatusForm = reactive({
  tabName: 'detail',
  recordIds: [],
  direction: '',
  arriveThailandDate: '',
  fromStatus: ''
})

const batchNeedsArriveDate = computed(() => {
  if (batchStatusForm.direction !== 'next') return false
  const rows = batchStatusForm.tabName === 'form' ? selectedFormRows.value : selectedDetailRows.value
  return rows.some(row => getNextStatus(normalizeOutThStatus(row.status)) === '结案')
})

/** 改为已外发 / 结案时须报关齐全 */
const statusChangeNeedsCustoms = computed(() => {
  const to = String(statusChangeForm.toStatus || '').trim()
  return to === '已外发' || to === '结案'
})
const statusChangeCustomsOk = computed(() => {
  if (statusChangeForm.tabName === 'form') {
    return String(statusChangeForm.customsSummary || '').trim() === '全有'
  }
  return String(statusChangeForm.customsInfo || '').trim() === '有'
})
/** 改为已外发时须完成扩展录入（运单号） */
const statusChangeNeedsExtended = computed(() => {
  return String(statusChangeForm.toStatus || '').trim() === '已外发'
})
const statusChangeExtendedOk = computed(() => !!statusChangeForm.extendedEntryOk)
const statusChangeBlocked = computed(() =>
  (statusChangeNeedsCustoms.value && !statusChangeCustomsOk.value)
  || (statusChangeNeedsExtended.value && !statusChangeExtendedOk.value)
  || (String(statusChangeForm.toStatus || '').trim() === '结案'
    && !String(statusChangeForm.arriveThailandDate || '').trim())
)

function isFormCustomsReady(row) {
  return String(row?.customsSummary || summarizeFormCustoms(row?.lines) || '').trim() === '全有'
}

function isDetailCustomsReady(row) {
  return String(row?.customsInfo || '').trim() === '有'
}

function resetStatusChangeForm() {
  statusChangeForm.tabName = 'detail'
  statusChangeForm.recordId = null
  statusChangeForm.fromStatus = '待办'
  statusChangeForm.toStatus = ''
  statusChangeForm.arriveThailandDate = ''
  statusChangeForm.customsSummary = '全无'
  statusChangeForm.customsInfo = '无'
  statusChangeForm.extendedEntryOk = true
  statusChangeForm.formIdForExtended = null
  statusChangeLogs.value = []
}

async function loadStatusChangeLogs(tab, recordId) {
  try {
    const res = await getOutThStatusLogs({ tabName: tab, recordId })
    statusChangeLogs.value = Array.isArray(res?.data) ? res.data : []
  } catch (error) {
    statusChangeLogs.value = []
    ElMessage.error(formatApiError(error, '加载状态变更记录失败'))
  }
}

async function openStatusChangeDialog(row, tab, presetToStatus = '') {
  const id = row?.id
  if (id == null || id === '') {
    ElMessage.error('该行没有数据库主键，无法变更状态')
    return
  }
  statusChangeForm.tabName = 'detail'
  statusChangeForm.recordId = id
  statusChangeForm.fromStatus = normalizeOutThStatus(row.status)
  statusChangeForm.toStatus = String(presetToStatus || '').trim() || getNextStatus(statusChangeForm.fromStatus) || getPrevStatus(statusChangeForm.fromStatus) || ''
  statusChangeForm.arriveThailandDate = displayOutThDate(row.arriveThailandDate) || ''
  statusChangeForm.customsSummary = '全无'
  statusChangeForm.customsInfo = String(row.customsInfo || '').trim() === '有' ? '有' : '无'
  statusChangeForm.extendedEntryOk = String(row.waybillNo || '').trim() !== ''
  statusChangeForm.formIdForExtended = row.formId || null
  statusChangeVisible.value = true
  if (row.formId) {
    refreshStatusChangeExtendedReady(row.formId)
  }
}

async function openStatusLogDialog(row, tab) {
  const id = row?.id
  if (id == null || id === '') {
    ElMessage.error('该行没有数据库主键')
    return
  }
  statusLogVisible.value = true
  await loadStatusChangeLogs(tab, id)
}

async function submitStatusChange() {
  if (statusChangeSaving.value) return
  if (!canManageOutTh.value) {
    ElMessage.error('仅物料管理员可变更状态')
    return
  }
  const toStatus = String(statusChangeForm.toStatus || '').trim()
  if (!toStatus) {
    ElMessage.error('请选择目标状态')
    return
  }
  if (toStatus === statusChangeForm.fromStatus) {
    ElMessage.error('目标状态与当前状态相同')
    return
  }
  if (!isValidStatusStep(statusChangeForm.fromStatus, toStatus)) {
    ElMessage.error('状态只能逐级变更（上一步或下一步），不能跳步')
    return
  }
  if (statusChangeNeedsCustoms.value && !statusChangeCustomsOk.value) {
    ElMessage.error('请先维护报关资料')
    return
  }
  if (statusChangeNeedsExtended.value && !statusChangeExtendedOk.value) {
    ElMessage.error('请先维护扩展录入（运单号）')
    return
  }
  if (toStatus === '结案') {
    const arriveRaw = String(statusChangeForm.arriveThailandDate || '').trim()
    if (!arriveRaw) {
      ElMessage.error('结案须填写到厂日期')
      return
    }
    const arriveResult = tryNormalizeOutThDate(arriveRaw, { allowExcelSerial: false })
    if (!arriveResult.ok) {
      ElMessage.error(arriveResult.message || '到厂日期无效，请重新选择')
      return
    }
    statusChangeForm.arriveThailandDate = arriveResult.value
  }
  statusChangeSaving.value = true
  try {
    if (statusChangeForm.tabName === 'form') {
      await changeOutThFormStatus(statusChangeForm.recordId, {
        toStatus,
        arriveThailandDate: toStatus === '结案' ? statusChangeForm.arriveThailandDate : undefined
      })
    } else {
      await changeOutThStatus({
        tabName: 'detail',
        recordId: statusChangeForm.recordId,
        toStatus,
        arriveThailandDate: toStatus === '结案' ? statusChangeForm.arriveThailandDate : undefined
      })
    }
    ElMessage.success('状态变更成功')
    statusChangeVisible.value = false
    await queryData()
    if (statusChangeForm.tabName === 'form' && formDrawerVisible.value && formDrawerForm.value?.id === statusChangeForm.recordId) {
      await openFormDrawer({ id: statusChangeForm.recordId })
    }
    if (statusChangeForm.tabName === 'form' && formEditorVisible.value && formEditorInitial.value?.id === statusChangeForm.recordId) {
      const res = await getOutThForm(statusChangeForm.recordId)
      formEditorInitial.value = res?.data || formEditorInitial.value
    }
  } catch (error) {
    const msg = formatApiError(error, '状态变更失败')
    if (isMissingWaybillStatusError(msg) && statusChangeForm.tabName === 'form' && statusChangeForm.recordId) {
      await offerOpenExtendedEntry(statusChangeForm.recordId)
      return
    }
    ElMessage.error(msg)
  } finally {
    statusChangeSaving.value = false
  }
}

function openBatchStatusDialog(tab) {
  if (!canManageOutTh.value) {
    ElMessage.error('仅管理员可批量修改状态')
    return
  }
  const rows = selectedDetailRows.value.filter(r => r?.id != null && r.id !== '')
  const check = getBatchStatusUniform(rows)
  if (!check.ok) {
    ElMessage.error(check.message)
    return
  }
  batchStatusForm.tabName = 'detail'
  batchStatusForm.recordIds = rows.map(r => r.id)
  batchStatusForm.direction = 'next'
  batchStatusForm.arriveThailandDate = ''
  batchStatusForm.fromStatus = check.fromStatus
  batchStatusVisible.value = true
}

async function submitBatchStatusChange() {
  if (batchStatusSaving.value) return
  if (!canManageOutTh.value) {
    ElMessage.error('仅管理员可批量修改状态')
    return
  }
  const direction = batchStatusForm.direction
  if (direction !== 'prev' && direction !== 'next') {
    ElMessage.error('请选择变更方向（推进一步或退回上一步）')
    return
  }
  const allRows = batchStatusForm.tabName === 'form' ? selectedFormRows.value : selectedDetailRows.value
  const idSet = new Set(batchStatusForm.recordIds)
  const rows = allRows.filter(r => idSet.has(r?.id))
  const check = getBatchStatusUniform(rows)
  if (!check.ok) {
    ElMessage.error(check.message)
    return
  }
  if (direction === 'next') {
    const missingCustoms = rows.filter(row => {
      const from = normalizeOutThStatus(row.status)
      const to = getNextStatus(from)
      if (to !== '已外发' && to !== '结案') return false
      return batchStatusForm.tabName === 'form' ? !isFormCustomsReady(row) : !isDetailCustomsReady(row)
    })
    if (missingCustoms.length) {
      ElMessage.error('请先维护报关资料')
      return
    }
  }
  let arriveForClose = ''
  if (batchNeedsArriveDate.value) {
    const arriveRaw = String(batchStatusForm.arriveThailandDate || '').trim()
    if (!arriveRaw) {
      ElMessage.error('结案须填写到厂日期')
      return
    }
    const arriveResult = tryNormalizeOutThDate(arriveRaw, { allowExcelSerial: false })
    if (!arriveResult.ok) {
      ElMessage.error(arriveResult.message || '到厂日期无效，请重新选择')
      return
    }
    arriveForClose = arriveResult.value
    batchStatusForm.arriveThailandDate = arriveForClose
  }
  batchStatusSaving.value = true
  let ok = 0
  let fail = 0
  let firstWaybillError = ''
  let firstWaybillFormId = null
  try {
    if (batchStatusForm.tabName === 'form') {
      const targets = []
      for (const row of rows) {
        const from = normalizeOutThStatus(row.status)
        const to = direction === 'next' ? getNextStatus(from) : getPrevStatus(from)
        if (!to) { fail++; continue }
        targets.push({ id: row.id, to, arrive: to === '结案' ? (arriveForClose || displayOutThDate(row.arriveThailandDate) || undefined) : undefined })
      }
      for (const item of targets) {
        try {
          await changeOutThFormStatus(item.id, { toStatus: item.to, arriveThailandDate: item.arrive })
          ok++
        } catch (error) {
          fail++
          const msg = formatApiError(error, '')
          if (!firstWaybillError && isMissingWaybillStatusError(msg)) {
            firstWaybillError = msg
            firstWaybillFormId = item.id
          }
        }
      }
    } else {
      for (const row of rows) {
        const from = normalizeOutThStatus(row.status)
        const to = direction === 'next' ? getNextStatus(from) : getPrevStatus(from)
        if (!to) {
          fail++
          continue
        }
        try {
          await changeOutThStatus({
            tabName: 'detail',
            recordId: row.id,
            toStatus: to,
            arriveThailandDate: to === '结案' ? (arriveForClose || displayOutThDate(row.arriveThailandDate) || undefined) : undefined
          })
          ok++
        } catch {
          fail++
        }
      }
    }
    if (firstWaybillError && firstWaybillFormId != null) {
      batchStatusVisible.value = false
      if (ok > 0) {
        ElMessage.success(`成功 ${ok} 条，另有单据缺运单号`)
        await queryData()
      }
      await offerOpenExtendedEntry(firstWaybillFormId)
      return
    }
    if (ok === 0) {
      const dirLabel = direction === 'next' ? '推进一步' : '退回上一步'
      ElMessage.error('批量变更失败，请确认所选记录均可' + dirLabel)
    } else {
      ElMessage.success(fail ? `成功 ${ok} 条，失败 ${fail} 条` : `已批量变更 ${ok} 条`)
    }
    batchStatusVisible.value = false
    selectedDetailRows.value = []
    selectedFormRows.value = []
    detailTableRef.value?.clearSelection?.()
    formTableRef.value?.clearSelection?.()
    await queryData()
  } finally {
    batchStatusSaving.value = false
  }
}

async function pushRowToTodo(row) {
  if (!canAccessTodo.value) {
    ElMessage.error('仅物料管理员可将列表加入待办')
    return
  }
  if (todoActionSaving.value || loading.value) return
  const id = row?.id
  if (id == null || id === '') {
    ElMessage.error('该行没有数据库主键')
    return
  }
  if (row.inTodo) {
    ElMessage.info('该记录已在待办中')
    return
  }
  todoActionSaving.value = true
  loading.value = true
  try {
    const res = await pushOutThDetailsToTodo([id])
    const data = res?.data || {}
    ElMessage.success(`已加入待办（新建 ${data.createdCount || 0}，跳过 ${data.skippedCount || 0}）`)
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '加入待办失败'))
  } finally {
    todoActionSaving.value = false
    loading.value = false
  }
}

async function pushSelectedToTodo() {
  if (!canAccessTodo.value) {
    ElMessage.error('仅物料管理员可将列表加入待办')
    return
  }
  if (todoActionSaving.value || loading.value) return
  const ids = selectedDetailRows.value.map(r => r?.id).filter(id => id != null && id !== '')
  if (!ids.length) {
    ElMessage.error('请先勾选列表中的记录')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认将选中的 ${ids.length} 条加入待办？已在待办中的会自动跳过。`,
      '加入待办',
      { type: 'info', confirmButtonText: '加入待办', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  if (todoActionSaving.value) return
  todoActionSaving.value = true
  loading.value = true
  try {
    const res = await pushOutThDetailsToTodo(ids)
    const data = res?.data || {}
    ElMessage.success(`新建 ${data.createdCount || 0} 条，跳过 ${data.skippedCount || 0} 条`)
    selectedDetailRows.value = []
    detailTableRef.value?.clearSelection?.()
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '加入待办失败'))
  } finally {
    todoActionSaving.value = false
    loading.value = false
  }
}

async function removeSelectedFromTodo() {
  if (!canAccessTodo.value) {
    ElMessage.error('仅物料管理员可取消待办')
    return
  }
  if (todoActionSaving.value || loading.value) return
  const rows = selectedDetailRows.value.filter(r => r?.inTodo && r?.todoId != null && r.todoId !== '')
  if (!rows.length) {
    ElMessage.error('请先勾选已标记待办的记录')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认将选中的 ${rows.length} 条取消待办？列表记录不会删除。`,
      '取消待办',
      { type: 'error', confirmButtonText: '取消待办', cancelButtonText: '返回' }
    )
  } catch {
    return
  }
  if (todoActionSaving.value) return
  todoActionSaving.value = true
  loading.value = true
  let ok = 0
  let fail = 0
  try {
    for (const row of rows) {
      try {
        await deleteOutThTodo(row.todoId)
        ok++
      } catch {
        fail++
      }
    }
    if (ok === 0) ElMessage.error('取消待办失败')
    else ElMessage.success(fail ? `成功 ${ok} 条，失败 ${fail} 条` : `已取消待办 ${ok} 条`)
    selectedDetailRows.value = []
    detailTableRef.value?.clearSelection?.()
    await queryData()
  } finally {
    todoActionSaving.value = false
    loading.value = false
  }
}

function openPageAdminDialog() {
  if (!canGrantRoles.value) {
    ElMessage.error('当前账号无权限管控权限')
    return
  }
  pageAdminVisible.value = true
}

function goUserManageOutTh() {
  window.open('/userManage/?tab=outTH', '_blank')
}

function openBlockedModelDialog() {
  if (!authenticated.value) {
    ElMessage.error('请先登录')
    return
  }
  blockedModelVisible.value = true
}

async function loadBlockedModels() {
  blockedModelLoading.value = true
  blockedModelDraft.value = ''
  blockedRemarkDraft.value = ''
  blockedModelKeywordInput.value = ''
  blockedModelKeyword.value = ''
  blockedModelPage.pageNum = 1
  blockedModelSelectedRows.value = []
  cancelBlockedModelEdit()
  try {
    const res = await listOutThBlockedModels()
    blockedModelRows.value = Array.isArray(res?.data) ? res.data : []
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载暂时无法出口列表失败'))
  } finally {
    blockedModelLoading.value = false
  }
}

async function addBlockedModelsBatch() {
  if (!canEditBlocked.value) {
    ElMessage.error('当前账号无配置维护权限')
    return
  }
  if (blockedModelSaving.value) return
  const models = parseBlockedModelDraft(blockedModelDraft.value)
  if (!models.length) {
    ElMessage.error('请填写至少一个料号（每行一个，或用逗号/分号/Tab 分隔）')
    return
  }
  const remark = String(blockedRemarkDraft.value || '').trim()
  blockedModelSaving.value = true
  try {
    const res = await createOutThBlockedModelsBatch(models, remark)
    const data = res?.data || {}
    const created = Number(data.createdCount) || 0
    const skipped = Number(data.skippedCount) || 0
    if (created === 0 && skipped > 0) {
      ElMessage.error(`全部已存在，跳过 ${skipped} 条`)
    } else {
      ElMessage.success(res?.message || (`已新增 ${created} 条` + (skipped ? `，跳过 ${skipped} 条` : '')))
      blockedAddVisible.value = false
    }
    blockedModelDraft.value = ''
    blockedRemarkDraft.value = ''
    await loadBlockedModels()
  } catch (error) {
    ElMessage.error(formatApiError(error, '批量新增失败'))
  } finally {
    blockedModelSaving.value = false
  }
}

/** 解析批量料号：换行 / 逗号 / 分号 / Tab */
function parseBlockedModelDraft(text) {
  return String(text || '')
    .split(/[\n\r,;\t]+/)
    .map(s => s.trim())
    .filter(Boolean)
}

function startBlockedModelEdit(row) {
  blockedEditId.value = row.id
  blockedEditModel.value = String(row.model || '')
  blockedEditRemark.value = String(row.remark || '')
}

function cancelBlockedModelEdit() {
  blockedEditId.value = null
  blockedEditModel.value = ''
  blockedEditRemark.value = ''
}

async function saveBlockedModelEdit(row) {
  if (!canEditBlocked.value || blockedModelSaving.value) return
  const model = String(blockedEditModel.value || '').trim()
  if (!model) {
    ElMessage.error('请填写料号')
    return
  }
  const remark = String(blockedEditRemark.value || '').trim()
  blockedModelSaving.value = true
  try {
    await updateOutThBlockedModel(row.id, model, remark)
    ElMessage.success('已保存')
    cancelBlockedModelEdit()
    await loadBlockedModels()
  } catch (error) {
    ElMessage.error(formatApiError(error, '保存失败'))
  } finally {
    blockedModelSaving.value = false
  }
}

async function removeBlockedModel(row) {
  if (!canEditBlocked.value) return
  try {
    await ElMessageBox.confirm(`确定删除料号「${row.model}」？`, '删除确认', {
      type: 'error',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteOutThBlockedModel(row.id)
    ElMessage.success('已删除')
    await loadBlockedModels()
  } catch (error) {
    ElMessage.error(formatApiError(error, '删除失败'))
  }
}

function onBlockedModelSelectionChange(rows) {
  blockedModelSelectedRows.value = Array.isArray(rows) ? rows : []
}

async function removeBlockedModelsBatch() {
  if (!canEditBlocked.value || blockedModelSaving.value) return
  const rows = blockedModelSelectedRows.value.filter(r => r?.id)
  if (!rows.length) {
    ElMessage.error('请先勾选要删除的料号')
    return
  }
  try {
    await ElMessageBox.confirm(`确定删除已选 ${rows.length} 条料号？`, '批量删除', {
      type: 'error',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  blockedModelSaving.value = true
  try {
    const results = await Promise.allSettled(rows.map(r => deleteOutThBlockedModel(r.id)))
    const ok = results.filter(r => r.status === 'fulfilled').length
    const fail = results.length - ok
    if (ok === 0) {
      ElMessage.error('批量删除失败')
    } else if (fail > 0) {
      ElMessage.error(`已删除 ${ok} 条，失败 ${fail} 条`)
    } else {
      ElMessage.success(`已删除 ${ok} 条`)
    }
    await loadBlockedModels()
  } catch (error) {
    ElMessage.error(formatApiError(error, '批量删除失败'))
  } finally {
    blockedModelSaving.value = false
  }
}

function openCustomsModelDialog() {
  if (!canViewCustoms.value) {
    ElMessage.error('当前账号无报关资料查看权限')
    return
  }
  customsModelVisible.value = true
}

function openCustomsGuideFromStatus() {
  statusChangeVisible.value = false
  openCustomsModelDialog()
}

function openExtendedGuideFromStatus() {
  const formId = statusChangeForm.formIdForExtended || (
    statusChangeForm.tabName === 'form' ? statusChangeForm.recordId : null
  )
  statusChangeVisible.value = false
  if (formId == null || formId === '') {
    ElMessage.error('缺少单据信息，无法打开扩展录入')
    return
  }
  openExtendedEntryByFormId(formId)
}

async function refreshCustomsModelKeySet() {
  try {
    const res = await listOutThCustomsModels()
    const rows = Array.isArray(res?.data) ? res.data : []
    customsModelKeySet.value = buildCustomsModelKeySet(rows)
  } catch {
    customsModelKeySet.value = new Set()
  }
}

/** 红点仅对：物料管理员、超级管理员、本人有待确认提报的 PMC（后端已按角色过滤数量） */
function canSeeCustomsPendingBadge() {
  return !!(canEditCustomsModels.value || canGrantRoles.value || authIsManager.value || (isPmc.value && canViewCustoms.value))
}

async function refreshCustomsPendingCount() {
  if (!canSeeCustomsPendingBadge()) {
    customsPendingCount.value = 0
    return
  }
  try {
    const res = await getOutThCustomsPendingCount()
    const n = Number(res?.data?.count)
    customsPendingCount.value = Number.isFinite(n) ? Math.max(0, n) : 0
  } catch {
    customsPendingCount.value = 0
  }
}

async function refreshWarehouseLocationOptions() {
  try {
    const res = await listOutThWarehouseLocations()
    warehouseLocationOptions.value = Array.isArray(res?.data) ? res.data : []
  } catch {
    warehouseLocationOptions.value = []
  }
}

function formatWarehouseOptionLabel(loc) {
  const name = String(loc?.warehouseName || '').trim()
  const sap = String(loc?.sapLocation || '').trim()
  const factory = String(loc?.factoryCode || '1000').trim()
  // 展示顺序：SAP库存地点在前，仓库名称在后
  if (name && sap) return `${sap} (${name}) · ${factory}`
  return sap || name || '—'
}

function findWarehouseByRow(row) {
  const factory = String(row?.factoryCode || '1000').trim()
  const sap = String(row?.warehouseLocation ?? row?.warehouseType ?? '').trim()
  if (!sap) return null
  const enabled = enabledWarehouseLocations.value
  let hit = enabled.find(loc =>
    String(loc?.factoryCode || '1000').trim() === factory
    && String(loc?.sapLocation || '').trim() === sap
  )
  if (hit) return hit
  const matches = enabled.filter(loc => String(loc?.sapLocation || '').trim() === sap)
  return matches.length === 1 ? matches[0] : null
}

function formatWarehouseLocationDisplay(row) {
  // 列表/单元格只展示 SAP 库存地点；下拉选项仍用 formatWarehouseOptionLabel 显示全称
  const loc = findWarehouseByRow(row)
  if (loc) {
    const sap = String(loc.sapLocation || '').trim()
    if (sap) return sap
  }
  return String(row?.warehouseLocation ?? row?.warehouseType ?? '').trim()
}

/** 仓位 9036：列表加粗标红 */
function isAlertWarehouse9036(row) {
  const sap = formatWarehouseLocationDisplay(row)
  return String(sap || '').trim() === '9036'
}

function resolveWarehouseLocationInput(text) {
  const raw = String(text ?? '').trim()
  if (!raw) return null
  const enabled = enabledWarehouseLocations.value
  if (!enabled.length) return null

  const exactSap = enabled.find(loc => String(loc?.sapLocation || '').trim() === raw)
  if (exactSap) {
    return {
      factoryCode: String(exactSap.factoryCode || '1000').trim(),
      warehouseLocation: String(exactSap.sapLocation || '').trim()
    }
  }

  const exactName = enabled.filter(loc => String(loc?.warehouseName || '').trim() === raw)
  if (exactName.length === 1) {
    return {
      factoryCode: String(exactName[0].factoryCode || '1000').trim(),
      warehouseLocation: String(exactName[0].sapLocation || '').trim()
    }
  }

  const parenMatch = raw.match(/^(.+?)\s*[（(]\s*([^）)]+)\s*[）)]\s*(?:[·•].*)?$/)
  if (parenMatch) {
    const outer = String(parenMatch[1] || '').trim()
    const inner = String(parenMatch[2] || '').trim()
    // 新格式：SAP (仓库名称)；旧格式：仓库名称 (SAP) — 两种都认
    const bySapOuter = enabled.find(loc =>
      String(loc?.sapLocation || '').trim() === outer
      && String(loc?.warehouseName || '').trim() === inner
    )
    if (bySapOuter) {
      return {
        factoryCode: String(bySapOuter.factoryCode || '1000').trim(),
        warehouseLocation: String(bySapOuter.sapLocation || '').trim()
      }
    }
    const byNameOuter = enabled.find(loc =>
      String(loc?.warehouseName || '').trim() === outer
      && String(loc?.sapLocation || '').trim() === inner
    )
    if (byNameOuter) {
      return {
        factoryCode: String(byNameOuter.factoryCode || '1000').trim(),
        warehouseLocation: String(byNameOuter.sapLocation || '').trim()
      }
    }
    const bySapOnly = enabled.filter(loc =>
      String(loc?.sapLocation || '').trim() === outer
      || String(loc?.sapLocation || '').trim() === inner
    )
    if (bySapOnly.length === 1) {
      return {
        factoryCode: String(bySapOnly[0].factoryCode || '1000').trim(),
        warehouseLocation: String(bySapOnly[0].sapLocation || '').trim()
      }
    }
  }

  const splitMatch = raw.match(/^([^/／|]+)[/／|](.+)$/)
  if (splitMatch) {
    const factoryPart = String(splitMatch[1] || '').trim()
    const sapPart = String(splitMatch[2] || '').trim()
    const byFactorySap = enabled.find(loc =>
      String(loc?.factoryCode || '1000').trim() === factoryPart
      && String(loc?.sapLocation || '').trim() === sapPart
    )
    if (byFactorySap) {
      return {
        factoryCode: factoryPart,
        warehouseLocation: sapPart
      }
    }
  }

  const lower = raw.toLowerCase()
  const fuzzy = enabled.filter(loc => {
    const name = String(loc?.warehouseName || '').trim().toLowerCase()
    const sap = String(loc?.sapLocation || '').trim().toLowerCase()
    const factory = String(loc?.factoryCode || '1000').trim().toLowerCase()
    return (name && name.includes(lower)) || (sap && sap.includes(lower)) || (factory && factory.includes(lower))
  })
  if (fuzzy.length === 1) {
    return {
      factoryCode: String(fuzzy[0].factoryCode || '1000').trim(),
      warehouseLocation: String(fuzzy[0].sapLocation || '').trim()
    }
  }
  return null
}

function applyWarehouseToFillRow(row, text) {
  const resolved = resolveWarehouseLocationInput(text)
  if (!resolved) return false
  row.factoryCode = resolved.factoryCode
  row.warehouseLocation = resolved.warehouseLocation
  return true
}

function validateWarehouseOnFillRow(row, rowIndex) {
  const raw = String(row?.warehouseLocation ?? '').trim()
  if (!raw) return `第 ${rowIndex + 1} 行请填写必填项「仓位」`
  const resolved = resolveWarehouseLocationInput(raw)
  if (!resolved) return `第 ${rowIndex + 1} 行仓位无效或未启用：${raw}`
  row.factoryCode = resolved.factoryCode
  row.warehouseLocation = resolved.warehouseLocation
  return ''
}

function normalizeCustomsModelKey(model) {
  return String(model || '').trim().toUpperCase().replace(/　/g, ' ').replace(/\s+/g, ' ')
}

/** 去掉 （…）/(…) 后缀，得到核心料号，如 287-0134（东辉）→ 287-0134 */
function coreCustomsModelKey(model) {
  let v = normalizeCustomsModelKey(model)
  if (!v) return ''
  const idxFull = v.indexOf('（')
  const idxHalf = v.indexOf('(')
  let idx = -1
  if (idxFull >= 0 && idxHalf >= 0) idx = Math.min(idxFull, idxHalf)
  else if (idxFull >= 0) idx = idxFull
  else if (idxHalf >= 0) idx = idxHalf
  if (idx >= 0) v = v.slice(0, idx).trim()
  return v
}

function buildCustomsModelKeySet(rows) {
  const set = new Set()
  ;(Array.isArray(rows) ? rows : []).forEach(r => {
    if (normalizeCustomsConfirmStatus(r?.confirmStatus) !== '已确认') return
    const full = normalizeCustomsModelKey(r?.model)
    if (full) set.add(full)
    const core = coreCustomsModelKey(r?.model)
    if (core) set.add(core)
  })
  return set
}

function normalizeCustomsConfirmStatus(raw) {
  return String(raw || '').trim() === '待确认' ? '待确认' : '已确认'
}

function isCustomsPending(row) {
  return normalizeCustomsConfirmStatus(row?.confirmStatus) === '待确认'
}

function isCustomsOwnedByMe(row) {
  const mine = String(authUsername.value || '').trim().toLowerCase()
  if (!mine) return false
  return mine === String(row?.createdBy || '').trim().toLowerCase()
}

function canEditCustomsRow(row) {
  if (!row) return false
  if (canEditCustomsModels.value) return true
  return isPmc.value && isCustomsPending(row) && isCustomsOwnedByMe(row)
}

function canDeleteCustomsRow(row) {
  return canEditCustomsRow(row)
}

function isCustomsRowSelectable(row) {
  return canDeleteCustomsRow(row) || (canEditCustomsModels.value && isCustomsPending(row))
}

function resolveCustomsInfoByModel(model) {
  const full = normalizeCustomsModelKey(model)
  if (!full) return '无'
  if (customsModelKeySet.value.has(full)) return '有'
  const core = coreCustomsModelKey(model)
  return core && customsModelKeySet.value.has(core) ? '有' : '无'
}

function syncFillRowCustomsInfo(row) {
  if (!row) return
  row.customsInfo = resolveCustomsInfoByModel(row.model)
}

async function loadCustomsModels() {
  customsModelLoading.value = true
  customsModelDraft.value = ''
  customsModelKeywordInput.value = ''
  customsModelKeyword.value = ''
  customsModelPage.pageNum = 1
  customsModelSelectedRows.value = []
  cancelCustomsModelEdit()
  try {
    const res = await listOutThCustomsModels()
    customsModelRows.value = Array.isArray(res?.data) ? res.data : []
    customsModelKeySet.value = buildCustomsModelKeySet(customsModelRows.value)
    await refreshCustomsPendingCount()
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载报关资料失败'))
    customsModelRows.value = []
  } finally {
    customsModelLoading.value = false
  }
}

/** 解析报关批量草稿：每行「料号[Tab/逗号]品名」，也支持只写料号 */
function parseCustomsDraft(text) {
  const out = []
  const seen = new Set()
  String(text || '').split(/\r?\n/).forEach(line => {
    const raw = String(line || '').trim()
    if (!raw) return
    let model = ''
    let productName = ''
    if (raw.includes('\t')) {
      const parts = raw.split('\t')
      model = String(parts[0] || '').trim()
      productName = parts.slice(1).join('\t').trim()
    } else if (raw.includes(',')) {
      const idx = raw.indexOf(',')
      model = raw.slice(0, idx).trim()
      productName = raw.slice(idx + 1).trim()
    } else {
      model = raw
    }
    if (!model || seen.has(model)) return
    seen.add(model)
    out.push({ model, productName })
  })
  return out
}

async function addCustomsModelsBatch() {
  if (!canProposeCustomsModels.value || customsModelSaving.value) return
  const rows = parseCustomsDraft(customsModelDraft.value)
  if (!rows.length) {
    ElMessage.error('请填写料号')
    return
  }
  customsModelSaving.value = true
  try {
    const res = await createOutThCustomsModelsBatch(rows)
    const data = res?.data || {}
    const created = Number(data.createdCount) || 0
    const skipped = Number(data.skippedCount) || 0
    if (created === 0 && skipped > 0) {
      ElMessage.error(`全部已存在，跳过 ${skipped} 条`)
    } else {
      ElMessage.success(res?.message || (`已新增 ${created} 条` + (skipped ? `，跳过 ${skipped} 条` : '')))
      customsAddVisible.value = false
    }
    customsModelDraft.value = ''
    await loadCustomsModels()
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '批量新增失败'))
  } finally {
    customsModelSaving.value = false
  }
}

function startCustomsModelEdit(row) {
  if (!canEditCustomsRow(row)) return
  customsEditId.value = row.id
  customsEditModel.value = String(row.model || '')
  customsEditProductName.value = String(row.productName || '')
}

function cancelCustomsModelEdit() {
  customsEditId.value = null
  customsEditModel.value = ''
  customsEditProductName.value = ''
}

async function saveCustomsModelEdit(row) {
  if (!canEditCustomsRow(row) || customsModelSaving.value) return
  const model = String(customsEditModel.value || '').trim()
  if (!model) {
    ElMessage.error('请填写料号')
    return
  }
  customsModelSaving.value = true
  try {
    await updateOutThCustomsModel(row.id, model, String(customsEditProductName.value || '').trim())
    ElMessage.success('已保存')
    cancelCustomsModelEdit()
    await loadCustomsModels()
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '保存失败'))
  } finally {
    customsModelSaving.value = false
  }
}

async function confirmCustomsModel(row) {
  if (!canEditCustomsModels.value || !row?.id || customsModelSaving.value) return
  customsModelSaving.value = true
  try {
    const res = await confirmOutThCustomsModels([row.id])
    ElMessage.success(res?.message || '已确认')
    await loadCustomsModels()
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '确认失败'))
  } finally {
    customsModelSaving.value = false
  }
}

async function confirmCustomsModelsBatch() {
  if (!canEditCustomsModels.value || customsModelSaving.value) return
  const rows = customsPendingSelectedRows.value.filter((r) => r?.id)
  if (!rows.length) {
    ElMessage.error('请先勾选待确认的料号')
    return
  }
  customsModelSaving.value = true
  try {
    const res = await confirmOutThCustomsModels(rows.map((r) => r.id))
    ElMessage.success(res?.message || `已确认 ${rows.length} 条`)
    await loadCustomsModels()
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '批量确认失败'))
  } finally {
    customsModelSaving.value = false
  }
}

async function removeCustomsModel(row) {
  if (!canDeleteCustomsRow(row)) return
  try {
    await ElMessageBox.confirm(`确定删除料号「${row.model}」？删除后对应台账报关资料将变为「无」。`, '删除确认', {
      type: 'error',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteOutThCustomsModel(row.id)
    ElMessage.success('已删除')
    await loadCustomsModels()
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '删除失败'))
  }
}

function onCustomsModelSelectionChange(rows) {
  customsModelSelectedRows.value = Array.isArray(rows) ? rows : []
}

async function removeCustomsModelsBatch() {
  if (!canProposeCustomsModels.value || customsModelSaving.value) return
  const rows = customsDeletableSelectedRows.value.filter(r => r?.id)
  if (!rows.length) {
    ElMessage.error('请先勾选要删除的料号')
    return
  }
  try {
    await ElMessageBox.confirm(`确定删除已选 ${rows.length} 条？删除后对应台账报关资料将变为「无」。`, '批量删除', {
      type: 'error',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  customsModelSaving.value = true
  try {
    const results = await Promise.allSettled(rows.map(r => deleteOutThCustomsModel(r.id)))
    const ok = results.filter(r => r.status === 'fulfilled').length
    const fail = results.length - ok
    if (ok === 0) {
      ElMessage.error('批量删除失败')
    } else if (fail > 0) {
      ElMessage.error(`已删除 ${ok} 条，失败 ${fail} 条`)
    } else {
      ElMessage.success(`已删除 ${ok} 条`)
    }
    await loadCustomsModels()
    await queryData()
  } catch (error) {
    ElMessage.error(formatApiError(error, '批量删除失败'))
  } finally {
    customsModelSaving.value = false
  }
}

function openWarehouseLocationDialog() {
  if (!canViewWarehouse.value) {
    ElMessage.error('当前账号无仓位查看权限')
    return
  }
  warehouseLocationVisible.value = true
}

function cancelWarehouseLocationEdit() {
  warehouseEditId.value = null
  warehouseEditForm.factoryCode = ''
  warehouseEditForm.warehouseName = ''
  warehouseEditForm.sapLocation = ''
  warehouseEditForm.warehouseStatus = '仓库启用'
}

async function loadWarehouseLocations() {
  warehouseLocationLoading.value = true
  warehouseLocationKeywordInput.value = ''
  warehouseLocationKeyword.value = ''
  warehouseLocationPage.pageNum = 1
  warehouseLocationSelectedRows.value = []
  cancelWarehouseLocationEdit()
  try {
    const res = await listOutThWarehouseLocations()
    warehouseLocationRows.value = Array.isArray(res?.data) ? res.data : []
    warehouseLocationOptions.value = warehouseLocationRows.value
  } catch (error) {
    ElMessage.error(formatApiError(error, '加载仓位失败'))
    warehouseLocationRows.value = []
  } finally {
    warehouseLocationLoading.value = false
  }
}

function startWarehouseLocationEdit(row) {
  warehouseEditId.value = row.id
  warehouseEditForm.factoryCode = String(row.factoryCode || '')
  warehouseEditForm.warehouseName = String(row.warehouseName || '')
  warehouseEditForm.sapLocation = String(row.sapLocation || '')
  warehouseEditForm.warehouseStatus = String(row.warehouseStatus || '仓库启用')
}

async function saveWarehouseLocationEdit(row) {
  if (!canEditWarehouse.value || warehouseLocationSaving.value) return
  const factoryCode = String(warehouseEditForm.factoryCode || '').trim()
  const warehouseName = String(warehouseEditForm.warehouseName || '').trim()
  const sapLocation = String(warehouseEditForm.sapLocation || '').trim()
  const warehouseStatus = String(warehouseEditForm.warehouseStatus || '仓库启用').trim()
  if (!factoryCode || !warehouseName || !sapLocation) {
    ElMessage.error('请填写工厂、仓库名称、SAP 库存地点')
    return
  }
  warehouseLocationSaving.value = true
  try {
    await updateOutThWarehouseLocation(row.id, { factoryCode, warehouseName, sapLocation, warehouseStatus })
    ElMessage.success('已保存')
    cancelWarehouseLocationEdit()
    await loadWarehouseLocations()
  } catch (error) {
    ElMessage.error(formatApiError(error, '保存失败'))
  } finally {
    warehouseLocationSaving.value = false
  }
}

async function removeWarehouseLocation(row) {
  if (!canEditWarehouse.value) return
  const label = `${row.factoryCode || ''} / ${row.warehouseName || ''} / ${row.sapLocation || ''}`
  try {
    await ElMessageBox.confirm(`确定删除仓位「${label}」？`, '删除确认', {
      type: 'error',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteOutThWarehouseLocation(row.id)
    ElMessage.success('已删除')
    await loadWarehouseLocations()
  } catch (error) {
    ElMessage.error(formatApiError(error, '删除失败'))
  }
}

function onWarehouseLocationSelectionChange(rows) {
  warehouseLocationSelectedRows.value = Array.isArray(rows) ? rows : []
}

async function removeWarehouseLocationsBatch() {
  if (!canEditWarehouse.value || warehouseLocationSaving.value) return
  const rows = warehouseLocationSelectedRows.value.filter(r => r?.id)
  if (!rows.length) {
    ElMessage.error('请先勾选要删除的记录')
    return
  }
  try {
    await ElMessageBox.confirm(`确定删除已选 ${rows.length} 条仓位？`, '批量删除', {
      type: 'error',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  warehouseLocationSaving.value = true
  try {
    const results = await Promise.allSettled(rows.map(r => deleteOutThWarehouseLocation(r.id)))
    const ok = results.filter(r => r.status === 'fulfilled').length
    const fail = results.length - ok
    if (ok === 0) {
      ElMessage.error('批量删除失败')
    } else if (fail > 0) {
      ElMessage.error(`已删除 ${ok} 条，失败 ${fail} 条`)
    } else {
      ElMessage.success(`已删除 ${ok} 条`)
    }
    await loadWarehouseLocations()
  } catch (error) {
    ElMessage.error(formatApiError(error, '批量删除失败'))
  } finally {
    warehouseLocationSaving.value = false
  }
}

function openFileRecordDialog() {
  if (!canAccessFiles.value) {
    ElMessage.error('当前账号无文件记录权限')
    return
  }
  fileRecordVisible.value = true
}

function formatFileSize(size) {
  const n = Number(size) || 0
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  if (n < 1024 * 1024 * 1024) return `${(n / (1024 * 1024)).toFixed(1)} MB`
  return `${(n / (1024 * 1024 * 1024)).toFixed(2)} GB`
}

async function loadFileRecords() {
  if (!canAccessFiles.value) return
  fileRecordLoading.value = true
  fileRecordRemark.value = ''
  try {
    const res = await listOutThFiles()
    fileRecordRows.value = Array.isArray(res?.data) ? res.data : []
  } catch (error) {
    fileRecordRows.value = []
    ElMessage.error(formatApiError(error, '加载文件列表失败'))
  } finally {
    fileRecordLoading.value = false
  }
}

async function onFileRecordPick(uploadFile) {
  const raw = uploadFile?.raw
  if (!raw || fileRecordUploading.value) return
  if (!canAccessFiles.value) {
    ElMessage.error('当前账号无文件记录权限')
    return
  }
  fileRecordUploading.value = true
  try {
    await uploadOutThFile(raw, fileRecordRemark.value)
    ElMessage.success('上传成功（已按源文件原样保存）')
    fileRecordRemark.value = ''
    await loadFileRecords()
  } catch (error) {
    ElMessage.error(formatApiError(error, '上传失败'))
  } finally {
    fileRecordUploading.value = false
  }
}

async function downloadFileRecord(row) {
  try {
    await downloadOutThFile(row.id, row.fileName || 'download')
  } catch (error) {
    ElMessage.error(formatApiError(error, '下载失败'))
  }
}

async function removeFileRecord(row) {
  if (!canAccessFiles.value) return
  try {
    await ElMessageBox.confirm(`确定删除文件「${row.fileName}」？`, '删除确认', {
      type: 'error',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteOutThFile(row.id)
    ElMessage.success('已删除')
    await loadFileRecords()
  } catch (error) {
    ElMessage.error(formatApiError(error, '删除失败'))
  }
}

function isFillRowEmpty(row) {
  if (!row) return true
  if (fillDialogMode.value === 'extended') {
    return !String(row.formNo ?? '').trim() || !String(row.model ?? '').trim()
  }
  return fillColumns.value.every(col => {
    const val = String(row[col.prop] ?? '').trim()
    if (!val) return true
    if (col.prop === 'status' && val === '待办') return true
    if (col.prop === 'urgencyLevel' && val === '一般') return true
    if (col.prop === 'customsInfo' && (val === '无' || val === '有')) return true
    return false
  })
}

function validateFillRequiredFields(rows) {
  const errors = []
  const requiredProps = fillDialogMode.value === 'extended' ? EXTENDED_REQUIRED_PROPS : OUT_TH_REQUIRED_PROPS
  ;(rows || []).forEach((row, idx) => {
    if (isFillRowEmpty(row)) return
    if (fillDialogMode.value !== 'extended') syncFillRowCustomsInfo(row)
    for (const prop of requiredProps) {
      if (!String(row[prop] ?? '').trim()) {
        const label = fillColumns.value.find(c => c.prop === prop)?.label || prop
        errors.push(`第 ${idx + 1} 行请填写必填项「${label}」`)
        return
      }
    }
    if (requiredProps.has('poSample')) {
      const po = normalizePoSample(row.poSample)
      row.poSample = po
      if (po && !isValidPoSample(po)) {
        errors.push(`第 ${idx + 1} 行${poSampleErrorMessage(po)}`)
      }
    }
    // 扩展录入：仓位可改；有值则校验合法性（空则本次不覆盖库内仓位）
    if (fillDialogMode.value === 'extended') {
      if (String(row.warehouseLocation ?? '').trim()) {
        const whErr = validateWarehouseOnFillRow(row, idx)
        if (whErr) errors.push(whErr)
      }
    } else if (!isFillRowEmpty(row)) {
      const whErr = validateWarehouseOnFillRow(row, idx)
      if (whErr) errors.push(whErr)
    }
  })
  return errors
}

/** 保存前：料号+版本须命中 Vw_MtrBasicInfo.Rev（新增/编辑共用）
 * @returns {{ errors: string[], rowIndexes: number[] }}
 */
async function validateFillModelVersions(rows) {
  const targets = []
  ;(Array.isArray(rows) ? rows : []).forEach((row, idx) => {
    const model = String(row?.model || '').trim()
    const version = String(row?.version || '').trim()
    if (!model || !version) return
    targets.push({ idx, model, version })
  })
  if (!targets.length) return { errors: [], rowIndexes: [] }

  const partNos = [...new Set(targets.map(t => t.model))]
  const res = await fetchOutThMaterialRevs(partNos)
  const byPartNo = res?.data?.byPartNo || res?.byPartNo || {}
  const errors = []
  const rowIndexes = []
  for (const t of targets) {
    const revsRaw = byPartNo[t.model]
      || byPartNo[Object.keys(byPartNo).find(k => String(k).trim().toLowerCase() === t.model.toLowerCase())]
      || []
    const revs = Array.isArray(revsRaw) ? revsRaw : []
    if (!revs.length) {
      errors.push(`第 ${t.idx + 1} 行料号「${t.model}」在物料库中未找到版本(Rev)，无法校验「${t.version}」`)
      rowIndexes.push(t.idx)
      continue
    }
    const ok = revs.some(r => String(r || '').trim().toLowerCase() === t.version.toLowerCase())
    if (!ok) {
      errors.push(`第 ${t.idx + 1} 行料号「${t.model}」的版本「${t.version}」不在物料库 Rev 中（允许：${revs.join('、')}）`)
      rowIndexes.push(t.idx)
    }
  }
  return { errors, rowIndexes }
}

function addFillRow() {
  if (fillDialogMode.value === 'extended') {
    ElMessage.warning('扩展录入不可手工增行，请通过「选择单号」或 Excel 导入载入')
    return
  }
  saveFillHistory()
  fillRows.value.push(createEmptyFillRow())
}

/** 按料号 / 项目号批量回填（MTR 查询库）
 * 1) 料号+项目号：描述←料号，项目←项目号
 * 2) 仅料号：项目 / 项目号 / 描述 全取
 * 3) 都没有：提示
 * 有返回值则覆盖已有内容
 */
async function autofillFillRowsByModel() {
  if (fillAutofillLoading.value || fillDialogSaving.value) return
  stopFillEdit()
  clearFillModelFlash()
  const rows = fillRows.value || []
  const partNos = []
  const projectNos = []
  const seenPart = new Set()
  const seenProj = new Set()
  const missingBothRows = []
  const nonEmptyMissingBothRows = []

  rows.forEach((row, idx) => {
    const partNo = String(row.model || '').trim()
    const projectNo = String(row.projectNo || '').trim()
    if (!partNo && !projectNo) {
      missingBothRows.push(idx)
      if (!isFillRowEmpty(row)) nonEmptyMissingBothRows.push(idx)
      return
    }
    if (partNo && !seenPart.has(partNo)) {
      seenPart.add(partNo)
      partNos.push(partNo)
    }
    if (projectNo && !seenProj.has(projectNo)) {
      seenProj.add(projectNo)
      projectNos.push(projectNo)
    }
  })

  if (!partNos.length && !projectNos.length) {
    ElMessage.error('请先填写料号或项目号')
    flashFillModelCells(
      nonEmptyMissingBothRows.length ? nonEmptyMissingBothRows : missingBothRows
    )
    return
  }

  fillAutofillLoading.value = true
  try {
    const res = await autofillOutThMaterialByPartNos(partNos, projectNos)
    const byPartNo = res?.data?.byPartNo || res?.byPartNo || {}
    const byProjectNo = res?.data?.byProjectNo || res?.byProjectNo || {}
    saveFillHistory()
    let filled = 0
    let missed = 0

    const fillOverwrite = (row, prop, value) => {
      const next = String(value || '').trim()
      if (!next) return 'none'
      const prev = String(row[prop] || '').trim()
      row[prop] = next
      return prev === next ? 'same' : 'filled'
    }

    const resolvePartHit = (partNo) => {
      if (!partNo) return null
      if (byPartNo[partNo]) return byPartNo[partNo]
      const key = Object.keys(byPartNo).find(k => String(k).trim().toLowerCase() === partNo.toLowerCase())
      return key ? byPartNo[key] : null
    }
    const resolveProjHit = (projectNo) => {
      if (!projectNo) return null
      if (byProjectNo[projectNo]) return byProjectNo[projectNo]
      const key = Object.keys(byProjectNo).find(k => String(k).trim().toLowerCase() === projectNo.toLowerCase())
      return key ? byProjectNo[key] : null
    }

    rows.forEach(row => {
      if (isFillRowEmpty(row)) return
      const partNo = String(row.model || '').trim()
      const projectNo = String(row.projectNo || '').trim()
      if (!partNo && !projectNo) return

      let changed = false
      let anyHit = false

      if (partNo && projectNo) {
        // 料号+项目号：描述←料号，项目←项目号（不改项目号、不按料号覆写项目）
        const partHit = resolvePartHit(partNo)
        const projHit = resolveProjHit(projectNo)
        if (partHit?.found) anyHit = true
        if (projHit?.found) anyHit = true
        const rDesc = fillOverwrite(row, 'description', partHit?.description)
        const rProj = fillOverwrite(row, 'project', projHit?.project)
        if (rDesc === 'filled' || rProj === 'filled') changed = true
      } else if (partNo) {
        // 仅料号：取三个
        const hit = resolvePartHit(partNo)
        if (hit?.found) anyHit = true
        const r1 = fillOverwrite(row, 'project', hit?.project)
        const r2 = fillOverwrite(row, 'projectNo', hit?.projectNo)
        const r3 = fillOverwrite(row, 'description', hit?.description)
        if (r1 === 'filled' || r2 === 'filled' || r3 === 'filled') changed = true
      } else {
        // 仅项目号：取项目名
        const projHit = resolveProjHit(projectNo)
        if (projHit?.found) anyHit = true
        const rProj = fillOverwrite(row, 'project', projHit?.project)
        if (rProj === 'filled') changed = true
      }

      if (changed) filled++
      else if (!anyHit) missed++
    })

    const foundCount = Number(res?.data?.foundCount ?? res?.foundCount ?? 0)
    const projectFoundCount = Number(res?.data?.projectFoundCount ?? res?.projectFoundCount ?? 0)
    if (filled > 0) {
      ElMessage.success(
        `已自动填写 ${filled} 行（料号命中 ${foundCount}，项目号命中 ${projectFoundCount}）`
      )
      if (nonEmptyMissingBothRows.length) {
        flashFillModelCells(nonEmptyMissingBothRows)
      }
    } else {
      ElMessage.warning(missed ? `未匹配到物料库信息（${missed} 行）` : '未获取到可回填内容')
    }
  } catch (e) {
    ElMessage.error(formatApiError(e, '自动获取失败'))
  } finally {
    fillAutofillLoading.value = false
  }
}

function insertFillRowAbove(index) {
  if (fillDialogMode.value === 'extended') {
    ElMessage.warning('扩展录入不可手工增行，请通过「选择单号」或 Excel 导入载入')
    return
  }
  saveFillHistory()
  const i = Math.max(0, Math.min(index, fillRows.value.length))
  fillRows.value.splice(i, 0, createEmptyFillRow())
}

function removeFillRow(index) {
  if (fillDialogMode.value === 'extended') {
    ElMessage.warning('扩展录入不可删行；不需要的单号请勿载入，或关闭后重新选择')
    return
  }
  if (fillDialogMode.value === 'formEdit') {
    const removing = fillRows.value[index]
    const nonEmptyCount = fillRows.value.filter(r => !isFillRowEmpty(r)).length
    if (removing && !isFillRowEmpty(removing) && nonEmptyCount <= 1) {
      ElMessage.warning('单据至少保留一条明细')
      return
    }
  }
  saveFillHistory()
  fillRows.value.splice(index, 1)
  // 扩展录入删光后保持空表；其它模式保留一行空行便于继续填
  if (fillRows.value.length === 0 && fillDialogMode.value !== 'extended') {
    fillRows.value.push(createEmptyFillRow())
  }
  if (fillSelectedCell.value.rowIndex >= fillRows.value.length) {
    const rowIndex = Math.max(0, fillRows.value.length - 1)
    setFillSelection(rowIndex, fillSelectedCell.value.colIndex || 0)
  }
  if (fillEditingCell.value.rowIndex >= fillRows.value.length) {
    fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
  }
}

function getFillActualRowIndex(localIndex) {
  return (fillPageNum.value - 1) * fillPageSize.value + localIndex
}

function isFillDateColumn(prop) {
  return OUT_TH_DATE_PROPS.has(prop)
}

function getFillSelectionRect() {
  const a = fillSelectionAnchor.value || fillSelectedCell.value
  const f = fillSelectedCell.value
  const r0 = Math.min(a.rowIndex ?? 0, f.rowIndex ?? 0)
  const r1 = Math.max(a.rowIndex ?? 0, f.rowIndex ?? 0)
  const c0 = Math.min(a.colIndex ?? 0, f.colIndex ?? 0)
  const c1 = Math.max(a.colIndex ?? 0, f.colIndex ?? 0)
  return { r0, r1, c0, c1 }
}

function isFillCellInSelection(rowIndex, colIndex) {
  const { r0, r1, c0, c1 } = getFillSelectionRect()
  return rowIndex >= r0 && rowIndex <= r1 && colIndex >= c0 && colIndex <= c1
}

function setFillSelection(rowIndex, colIndex, { extend = false } = {}) {
  const maxRow = Math.max(0, fillRows.value.length - 1)
  const maxCol = Math.max(0, fillColumns.value.length - 1)
  const r = Math.max(0, Math.min(maxRow, rowIndex))
  const c = Math.max(0, Math.min(maxCol, colIndex))
  if (!extend) fillSelectionAnchor.value = { rowIndex: r, colIndex: c }
  fillSelectedCell.value = { rowIndex: r, colIndex: c }
}

function onFillCellMouseDown(event, rowIndex, colIndex, prop) {
  if (event.button !== 0) return
  if (event.target?.closest?.('.cell-date-edit') || event.target?.closest?.('.out-th-fill-date-popper')) {
    return
  }
  // 已在输入框内点击/双击：勿 stopFillEdit，否则双击全选会被打断
  if (event.target?.closest?.('input.cell-input')) {
    return
  }
  if (isFillReadonlyKeyProp(prop)) {
    fillSelectingDrag.value = false
    stopFillEdit()
    setFillSelection(rowIndex, colIndex, { extend: !!event.shiftKey })
    return
  }
  if (event.shiftKey) {
    event.preventDefault()
    stopFillEdit()
    setFillSelection(rowIndex, colIndex, { extend: true })
    return
  }
  fillSelectingDrag.value = true
  stopFillEdit()
  setFillSelection(rowIndex, colIndex, { extend: false })
}

function onFillCellMouseEnter(rowIndex, colIndex) {
  if (!fillSelectingDrag.value) return
  setFillSelection(rowIndex, colIndex, { extend: true })
}

function onFillCellMouseUp(event, rowIndex, colIndex, prop) {
  if (!fillSelectingDrag.value) return
  fillSelectingDrag.value = false
  if (isFillReadonlyKeyProp(prop)) return
  const { r0, r1, c0, c1 } = getFillSelectionRect()
  if (r0 === r1 && c0 === c1) {
    startFillEdit(rowIndex, colIndex, prop, true, { selectAll: false })
  }
}

function onFillCellClick(event, rowIndex, colIndex, prop) {
  // 拖选结束已由 mouseup 处理；Shift 单击在 mousedown 已处理
  if (event.shiftKey || fillSelectingDrag.value) return
}

/** 双击单元格 / 已在编辑的输入框：全选，便于整格覆盖 */
function onFillCellDblClick(event, rowIndex, colIndex, prop) {
  if (event.shiftKey) return
  if (isFillReadonlyKeyProp(prop) || isFillUrgencyColumn(prop) || isFillPoSampleColumn(prop) || isFillWarehouseColumn(prop)
    || isFillStatusColumn(prop) || isFillCustomsColumn(prop) || isFillDateColumn(prop)) {
    return
  }
  event.preventDefault()
  fillSelectingDrag.value = false
  startFillEdit(rowIndex, colIndex, prop, true, { selectAll: true })
}

function onFillInputDblClick(event) {
  const el = event?.target
  if (!el) return
  event.preventDefault()
  if (typeof el.select === 'function') el.select()
}

function endFillSelectingDrag() {
  fillSelectingDrag.value = false
}

function startFillEdit(rowIndex, colIndex, prop, saveHistory = true, { selectAll = false } = {}) {
  if (isFillReadonlyKeyProp(prop)) {
    setFillSelection(rowIndex, colIndex)
    fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
    fillEditStartValue = null
    return
  }
  if (isFillUrgencyColumn(prop) || isFillPoSampleColumn(prop)) {
    setFillSelection(rowIndex, colIndex)
    fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
    fillEditStartValue = null
    return
  }
  if (isFillWarehouseColumn(prop)) {
    // 多行选中时点到仓位控件：勿把选区压成单格，否则 Ctrl+V 只会贴第一行
    const { r0, r1, c0, c1 } = getFillSelectionRect()
    const multi = r0 !== r1 || c0 !== c1
    if (!multi || !isFillCellInSelection(rowIndex, colIndex)) {
      setFillSelection(rowIndex, colIndex)
    }
    fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
    fillEditStartValue = null
    return
  }
  if (isFillStatusColumn(prop)) {
    setFillSelection(rowIndex, colIndex)
    fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
    fillEditStartValue = null
    ElMessage.info('状态不可在此编辑，请由物料管理员在列表中走「状态变更」流程')
    return
  }
  if (isFillCustomsColumn(prop)) {
    setFillSelection(rowIndex, colIndex)
    fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
    fillEditStartValue = null
    ElMessage.info('报关资料由「报关资料」料号清单自动关联，不可手改')
    return
  }
  const entering = fillEditingCell.value.rowIndex !== rowIndex || fillEditingCell.value.colIndex !== colIndex
  if (entering && saveHistory && !fillEditHistorySaved) {
    saveFillHistory()
    fillEditHistorySaved = true
  }
  fillEditingCell.value = { rowIndex, colIndex }
  const row = fillRows.value[rowIndex]
  fillEditStartValue = row && prop != null ? String(row[prop] ?? '') : null
  setFillSelection(rowIndex, colIndex)
  nextTick(() => {
    focusFillCellInput({ selectAll })
  })
}

function focusFillCellInput({ selectAll = false } = {}) {
  const wrap = fillTableWrapper.value
  if (wrap) {
    const editingTd = wrap.querySelector?.('td.editing')
    const dateInput = editingTd?.querySelector?.('.cell-date-picker input')
    if (dateInput && typeof dateInput.focus === 'function') {
      dateInput.focus()
      if (selectAll && typeof dateInput.select === 'function') dateInput.select()
      return
    }
  }
  let input = fillCellInput.value
  if (Array.isArray(input)) {
    input = input.find(el => el && (typeof el.focus === 'function' || el.tagName === 'INPUT')) || input[0]
  }
  if (!input) return
  const native = input.tagName === 'INPUT' ? input : input?.$el?.querySelector?.('input')
  const target = native || input
  if (typeof target.focus === 'function') target.focus()
  // 鼠标点入不全选，便于改局部；键盘导航进入仍全选（可直接覆盖或 Ctrl+A）
  if (selectAll && typeof target.select === 'function') target.select()
}

function stopFillEdit() {
  const rowIdx = fillEditingCell.value.rowIndex
  const colIdx = fillEditingCell.value.colIndex
  let changed = false
  if (rowIdx >= 0) {
    const row = fillRows.value[rowIdx]
    const prop = fillColumns.value[colIdx]?.prop
    changed = !!(row && prop && fillEditStartValue != null && String(row[prop] ?? '') !== fillEditStartValue)
    if (changed) {
      touchFillCell(row, prop)
    } else if (fillEditHistorySaved && fillUndoStack.value.length) {
      // 进入编辑但未改值：丢掉空历史，避免 Ctrl+Z「点一下才生效」
      fillUndoStack.value.pop()
    }
    syncFillRowCustomsInfo(row)
  }
  fillDatePickerOpen.value = false
  fillEditingCell.value = { rowIndex: -1, colIndex: -1 }
  fillEditHistorySaved = false
  fillEditStartValue = null
}

function moveToFillCell(rowIndex, colIndex, { extend = false } = {}) {
  if (fillRows.value.length === 0) return
  rowIndex = Math.max(0, Math.min(fillRows.value.length - 1, rowIndex))
  colIndex = Math.max(0, Math.min(fillColumns.value.length - 1, colIndex))
  stopFillEdit()
  setFillSelection(rowIndex, colIndex, { extend })
  const targetPage = Math.floor(rowIndex / fillPageSize.value) + 1
  if (targetPage !== fillPageNum.value) {
    fillPageNum.value = targetPage
  }
  if (extend) return
  nextTick(() => startFillEdit(rowIndex, colIndex, fillColumns.value[colIndex]?.prop, false, { selectAll: true }))
}

function moveToFillNextCell(rowIndex, colIndex, isEnter) {
  stopFillEdit()
  if (isEnter) moveToFillCell(rowIndex + 1, colIndex)
  else moveToFillCell(rowIndex, colIndex + 1)
}

function handleFillInputKeyDown(event) {
  if (handleFillShortcut(event)) return
  // 编辑态：左右键在输入框内挪光标，阻止冒泡以免跳到相邻单元格；上下仍由模板跳行
  if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
    event.stopPropagation()
  }
}

function handleFillCellKeyDown(event, rowIndex, colIndex) {
  if (handleFillShortcut(event)) return
  // 正在输入框编辑时，左右键交给输入框（不跳格）
  if (
    (event.key === 'ArrowLeft' || event.key === 'ArrowRight')
    && event.target?.closest?.('input.cell-input')
  ) {
    return
  }
  const extend = event.shiftKey
  if (event.key === 'ArrowUp') {
    event.preventDefault()
    moveToFillCell(rowIndex - 1, colIndex, { extend })
  } else if (event.key === 'ArrowDown') {
    event.preventDefault()
    moveToFillCell(rowIndex + 1, colIndex, { extend })
  } else if (event.key === 'ArrowLeft') {
    event.preventDefault()
    moveToFillCell(rowIndex, colIndex - 1, { extend })
  } else if (event.key === 'ArrowRight') {
    event.preventDefault()
    moveToFillCell(rowIndex, colIndex + 1, { extend })
  } else if (event.key === 'Enter') moveToFillNextCell(rowIndex, colIndex, true)
  else if (event.key === 'Tab') moveToFillNextCell(rowIndex, colIndex, false)
  else if (fillEditingCell.value.rowIndex !== rowIndex || fillEditingCell.value.colIndex !== colIndex) {
    startFillEdit(rowIndex, colIndex, fillColumns.value[colIndex]?.prop, true, { selectAll: true })
  }
}

/** 解析粘贴文本，支持 Excel 引号包裹的换行/制表符单元格 */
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
  rows.push(currentRow)
  return rows
}

function getFillScalarPasteRawValue(lines) {
  if (!lines?.length) return null
  if (lines[0].length !== 1) return null
  const v0 = lines[0][0]
  if (lines.length === 1) return v0
  const trailingOk = lines.slice(1).every(r => r.length === 1 && String(r[0] ?? '').trim() === '')
  return trailingOk ? v0 : null
}

function applyPasteToFillRows(pasteRows, startRow, startCol) {
  if (!pasteRows.length) return 0
  const rowIndex = Math.max(0, startRow)
  const colIndex = Math.max(0, startCol)
  const requiredRows = rowIndex + pasteRows.length
  // 扩展录入不可因粘贴自动增行
  if (fillDialogMode.value !== 'extended') {
    while (fillRows.value.length < requiredRows) {
      fillRows.value.push(createEmptyFillRow())
    }
  }
  let maxCols = 0
  pasteRows.forEach((cells, rIdx) => {
    const targetRowIdx = rowIndex + rIdx
    if (targetRowIdx >= fillRows.value.length) return
    if (cells.length > maxCols) maxCols = cells.length
    cells.forEach((val, cIdx) => {
      const targetCol = colIndex + cIdx
      if (targetCol >= fillColumns.value.length) return
      const prop = fillColumns.value[targetCol].prop
      const target = fillRows.value[targetRowIdx]
      // 单号/料号：已有值不可粘贴改写；空位允许粘贴，便于整表导入定位
      if (isFillReadonlyKeyProp(prop) && String(target?.[prop] ?? '').trim()) return
      const raw = String(val).replace(/\n/g, ' ').trim()
      if (isFillStatusColumn(prop)) {
        // 状态不接受粘贴改写；新建保持待办，编辑保持原值
        if (!fillIsSingleRowEdit.value) {
          target[prop] = '待办'
        }
        return
      }
      if (isFillDateColumn(prop)) {
        assignPastedDateCell(target, prop, raw, targetRowIdx + 1)
      } else if (isFillCustomsColumn(prop)) {
        // 报关资料不可粘贴改写，由料号清单自动关联
        return
      } else if (isFillUrgencyColumn(prop)) {
        let u = raw
        if (OUT_TH_URGENCY_OPTIONS.includes(raw)) u = raw
        else if (raw.includes('高')) u = '高'
        else if (raw.includes('中')) u = '中'
        else if (raw.includes('一般') || raw.includes('普通') || raw.includes('低')) u = '一般'
        target[prop] = u
      } else if (isFillPoSampleColumn(prop)) {
        target[prop] = normalizePoSample(raw)
      } else if (isFillWarehouseColumn(prop)) {
        if (!applyWarehouseToFillRow(target, raw)) {
          // 未匹配到启用仓位时仍写入粘贴值，保存时再校验
          target.warehouseLocation = raw
          if (!String(target.factoryCode || '').trim()) target.factoryCode = '1000'
        }
      } else {
        target[prop] = raw
      }
      touchFillCell(target, prop)
    })
    syncFillRowCustomsInfo(fillRows.value[targetRowIdx])
  })
  return maxCols
}

function buildFillSelectionTsv() {
  const { r0, r1, c0, c1 } = getFillSelectionRect()
  const lines = []
  for (let r = r0; r <= r1; r++) {
    const row = fillRows.value[r]
    if (!row) continue
    const cells = []
    for (let c = c0; c <= c1; c++) {
      const prop = fillColumns.value[c]?.prop
      cells.push(String(row?.[prop] ?? ''))
    }
    lines.push(cells.join('\t'))
  }
  return lines.join('\n')
}

function clearFillSelectionValues() {
  saveFillHistory()
  const { r0, r1, c0, c1 } = getFillSelectionRect()
  for (let r = r0; r <= r1; r++) {
    const row = fillRows.value[r]
    if (!row) continue
    for (let c = c0; c <= c1; c++) {
      const prop = fillColumns.value[c]?.prop
      if (!prop) continue
      if (isFillReadonlyKeyProp(prop) || isFillStatusColumn(prop) || isFillCustomsColumn(prop)) continue
      if (isFillUrgencyColumn(prop)) row[prop] = '一般'
      else if (isFillPoSampleColumn(prop)) row[prop] = ''
      else if (isFillWarehouseColumn(prop)) {
        row[prop] = ''
        row.factoryCode = ''
      } else row[prop] = ''
      touchFillCell(row, prop)
    }
    syncFillRowCustomsInfo(row)
  }
}

function isFillInputTextPartialSelection() {
  const el = document.activeElement
  if (!el || el.tagName !== 'INPUT') return false
  if (
    !el.classList?.contains('cell-input')
    && !el.classList?.contains('cell-date-text')
    && !el.closest?.('.cell-date-edit')
  ) return false
  const start = el.selectionStart
  const end = el.selectionEnd
  if (start == null || end == null) return false
  const len = String(el.value ?? '').length
  // 全选或无选区 → 按单元格操作；部分选中 → 交给浏览器
  return end > start && !(start === 0 && end === len)
}

/** 仓位下拉过滤器内局部选中文字时，交给浏览器原生复制 */
function isFillWarehouseFilterPartialSelection() {
  const el = document.activeElement
  if (!el || el.tagName !== 'INPUT') return false
  if (!el.closest?.('.warehouse-cell')) return false
  const start = el.selectionStart
  const end = el.selectionEnd
  const len = String(el.value || '').length
  if (start == null || end == null) return false
  return len > 0 && start !== end && !(start === 0 && end === len)
}

async function copyPlainTextToClipboard(text, okMsg = '已复制') {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
      ElMessage.success(okMsg)
      return true
    }
    throw new Error('no clipboard api')
  } catch {
    try {
      const ta = document.createElement('textarea')
      ta.value = text
      ta.setAttribute('readonly', '')
      ta.style.position = 'fixed'
      ta.style.left = '-9999px'
      ta.style.top = '0'
      document.body.appendChild(ta)
      ta.select()
      const ok = document.execCommand('copy')
      document.body.removeChild(ta)
      if (!ok) throw new Error('execCommand failed')
      ElMessage.success(okMsg)
      return true
    } catch {
      ElMessage.error('复制失败，请检查浏览器剪贴板权限')
      return false
    }
  }
}

async function copyFillSelectionToClipboard() {
  const text = buildFillSelectionTsv()
  const { r0, r1, c0, c1 } = getFillSelectionRect()
  const rows = r1 - r0 + 1
  const cols = c1 - c0 + 1
  const okMsg = rows * cols > 1 ? `已复制 ${rows} 行 × ${cols} 列` : '已复制'
  await copyPlainTextToClipboard(text, okMsg)
}

async function cutFillSelectionToClipboard() {
  await copyFillSelectionToClipboard()
  clearFillSelectionValues()
}

function captureFillPasteSelection() {
  const rect = getFillSelectionRect()
  fillPasteSelectionSnapshot = {
    r0: rect.r0,
    r1: rect.r1,
    c0: rect.c0,
    c1: rect.c1
  }
  return fillPasteSelectionSnapshot
}

function takeFillPasteSelection() {
  const snap = fillPasteSelectionSnapshot
  fillPasteSelectionSnapshot = null
  return snap
}

function handleFillShortcut(event) {
  if (event.defaultPrevented) return true
  const ctrl = event.ctrlKey || event.metaKey
  if (!ctrl) return false
  const key = String(event.key || '').toLowerCase()
  if (key === 'z' && !event.shiftKey) {
    // 表格级撤销：结束当前格编辑后回滚（含粘贴/改格）；输入框内不再交给浏览器单字撤销
    event.preventDefault()
    undoFillChange()
    return true
  }
  if (key === 'c') {
    if (isFillInputTextPartialSelection()) return false
    if (isFillWarehouseFilterPartialSelection()) return false
    event.preventDefault()
    stopFillEdit()
    void copyFillSelectionToClipboard()
    return true
  }
  if (key === 'x') {
    if (isFillInputTextPartialSelection()) return false
    if (isFillWarehouseFilterPartialSelection()) return false
    event.preventDefault()
    stopFillEdit()
    void cutFillSelectionToClipboard()
    return true
  }
  if (key === 'v') {
    // 先冻结选区：后续 focus / 下拉开合会把多行选中冲成单格
    const preserved = captureFillPasteSelection()
    // 勿在此处 stopFillEdit / focus 表格，否则 paste 触发前选区已丢
    // 普通输入 / 仓位：优先交给 @paste（clipboardData 更稳）
    // 仓位 el-select（尤其 teleported 下拉）可能吞掉 paste：短延迟兜底主动粘贴
    const needClipboardFallback = !(
      event.target?.closest?.('input.cell-input')
      || event.target?.closest?.('.cell-date-edit')
    )
    if (needClipboardFallback) {
      window.setTimeout(() => {
        if (fillPasteSelectionSnapshot !== preserved) return
        fillPasteSelectionSnapshot = null
        void pasteFillFromClipboard(null, preserved)
      }, 0)
    }
    return false
  }
  return false
}

async function pasteFillFromClipboard(event, selectionOverride = null) {
  let text = event?.clipboardData?.getData('text/plain') || event?.clipboardData?.getData('text') || ''
  if (!text) {
    // 仅在已有 paste 事件但仍无数据时尝试；失败则静默返回，不弹「授权」提示
    try {
      if (navigator.clipboard?.readText) {
        text = await navigator.clipboard.readText()
      }
    } catch {
      // ignore
    }
  }
  if (!text) return

  const lines = parsePasteAsRows(text)
  if (!lines.length) return

  saveFillHistory()

  const snap = selectionOverride || takeFillPasteSelection()
  fillPasteSelectionSnapshot = null
  const rect = snap || getFillSelectionRect()
  let startRow = Math.max(0, rect.r0)
  let startCol = Math.max(0, rect.c0)
  const selRows = Math.max(1, rect.r1 - rect.r0 + 1)
  const selCols = Math.max(1, rect.c1 - rect.c0 + 1)

  // 按冻结选区恢复高亮，避免异步读剪贴板后只剩单格
  fillSelectionAnchor.value = { rowIndex: startRow, colIndex: startCol }
  fillSelectedCell.value = {
    rowIndex: startRow + selRows - 1,
    colIndex: startCol + selCols - 1
  }

  const scalar = getFillScalarPasteRawValue(lines)
  if (scalar !== null && (selRows > 1 || selCols > 1)) {
    const matrix = Array.from({ length: selRows }, () => Array.from({ length: selCols }, () => scalar))
    applyPasteToFillRows(matrix, startRow, startCol)
    await nextTick()
    fillSelectionAnchor.value = { rowIndex: startRow, colIndex: startCol }
    fillSelectedCell.value = {
      rowIndex: startRow + selRows - 1,
      colIndex: startCol + selCols - 1
    }
    ElMessage.success(`已粘贴到选区 ${selRows}×${selCols}`)
    nextTick(() => fillTableWrapper.value?.focus?.())
    return
  }

  if (scalar !== null && lines.length === 1 && lines[0].length === 1) {
    const targetRow = fillIsSingleRowEdit.value ? 0 : startRow
    applyPasteToFillRows([[scalar]], targetRow, startCol)
    await nextTick()
    setFillSelection(targetRow, startCol)
    ElMessage.success('已粘贴')
    nextTick(() => fillTableWrapper.value?.focus?.())
    return
  }

  const pasteLines = fillIsSingleRowEdit.value ? lines.slice(0, 1) : lines
  const maxCols = applyPasteToFillRows(pasteLines, startRow, startCol)
  const targetPage = Math.floor(startRow / fillPageSize.value) + 1
  if (targetPage !== fillPageNum.value) fillPageNum.value = targetPage

  await nextTick()
  const endRow = Math.min(fillRows.value.length - 1, startRow + pasteLines.length - 1)
  const endCol = Math.min(fillColumns.value.length - 1, startCol + Math.max(1, maxCols) - 1)
  fillSelectionAnchor.value = { rowIndex: startRow, colIndex: startCol }
  fillSelectedCell.value = { rowIndex: endRow, colIndex: endCol }
  ElMessage.success(`已粘贴 ${pasteLines.length} 行 × ${maxCols} 列`)
  nextTick(() => fillTableWrapper.value?.focus?.())
}

async function handleFillPaste(event) {
  const text = event?.clipboardData?.getData('text/plain') || event?.clipboardData?.getData('text')
  if (!text) return
  event.preventDefault()
  event.stopPropagation?.()
  // 若 Ctrl+V 已冻结选区则沿用；消费后兜底定时器不会再粘贴一次
  const preserved = takeFillPasteSelection()
  stopFillEdit()
  await pasteFillFromClipboard(event, preserved)
}

function handleFillTableKeyDown(event) {
  if (handleFillShortcut(event)) return
  // 单元格原生输入 / 仓位下拉搜索框：交给浏览器删字，不要清空整格
  if (
    event.target?.closest?.('input.cell-input')
    || event.target?.closest?.('.cell-date-edit')
    || event.target?.closest?.('.cell-date-input')
    || event.target?.closest?.('.warehouse-cell')
    || event.target?.closest?.('.el-select')
    || event.target?.tagName === 'INPUT'
    || event.target?.tagName === 'TEXTAREA'
  ) return
  const { rowIndex, colIndex } = fillSelectedCell.value
  const extend = event.shiftKey
  if (event.key === 'ArrowUp') { event.preventDefault(); moveToFillCell(rowIndex - 1, colIndex, { extend }) }
  else if (event.key === 'ArrowDown') { event.preventDefault(); moveToFillCell(rowIndex + 1, colIndex, { extend }) }
  else if (event.key === 'ArrowLeft') { event.preventDefault(); moveToFillCell(rowIndex, colIndex - 1, { extend }) }
  else if (event.key === 'ArrowRight') { event.preventDefault(); moveToFillCell(rowIndex, colIndex + 1, { extend }) }
  else if (event.key === 'Enter') {
    event.preventDefault()
    moveToFillCell(rowIndex, colIndex)
    if (fillShowMaterialAutofill.value) {
      nextTick(() => { autofillFillRowsByModel() })
    }
  }
  else if ((event.key === 'Delete' || event.key === 'Backspace') && rowIndex >= 0) {
    event.preventDefault()
    clearFillSelectionValues()
  }
}

async function saveFillDialogData() {
  if (fillDialogSaving.value) return
  fillDialogSaving.value = true
  try {
    await flushFillEditorBeforeSave()
    // 冻结当前表格快照，避免异步保存过程中被编辑态/撤销栈干扰
    const rowsNow = snapshotFillRows()
    const [startMonth, endMonth] = monthRange.value || []
    const dateErrors = validateRowsDateFormat(rowsNow)
    if (dateErrors.length) {
      ElMessage.error(dateErrors[0])
      if (dateErrors.length > 1) {
        ElMessage.error(`另有 ${dateErrors.length - 1} 处日期格式不符合 YYYY/MM/DD，请修正后再保存`)
      }
      // 把规范化后的日期写回界面
      fillRows.value = rowsNow
      return
    }
    const requiredErrors = validateFillRequiredFields(rowsNow)
    if (requiredErrors.length) {
      ElMessage.error(requiredErrors[0])
      return
    }
    if (fillDialogMode.value !== 'extended') {
      const { errors: versionErrors, rowIndexes: versionBadRows } = await validateFillModelVersions(rowsNow)
      if (versionErrors.length) {
        ElMessage.error(versionErrors[0])
        if (versionErrors.length > 1) {
          ElMessage.error(`另有 ${versionErrors.length - 1} 处版本与物料库 Rev 不匹配`)
        }
        flashFillVersionCells(versionBadRows)
        return
      }
    }
    if (fillIsSingleRowEdit.value) {
      const row = rowsNow[0]
      const id = row?._legacyDetailId ?? row?.legacyDetailId ?? row?.id
      if (id == null || id === '') {
        ElMessage.error('无法保存：缺少行 id')
        return
      }
      if (isFillRowEmpty(row)) {
        ElMessage.error('请至少填写一列业务数据后再保存')
        return
      }
      const fallback = toFallbackMonth(startMonth || endMonth || '')
      const payload = rowToUpdatePayload(row, 'detail')
      await updateOutThDetail(id, payload, fallback)
      fillIsSingleRowEdit.value = false
      fillDialogForceClose.value = true
      fillDialogVisible.value = false
      await queryData()
      ElMessage.success('已保存')
      return
    }
    if (fillIsSingleRowCreate.value) {
      const rowsToCreate = rowsNow.filter(row => !isFillRowEmpty(row))
      if (!rowsToCreate.length) {
        ElMessage.error('请至少填写一列数据后再保存')
        return
      }
      const missingDate = rowsToCreate.find(r => !String(r.actualSuzhouDate || '').trim())
      if (missingDate) {
        ElMessage.error('合并成表单时，每行都需填写出苏州日期（取自首行作为表单日期）')
        return
      }
      const fallback = toFallbackMonth(startMonth || endMonth || '')
      const createdIds = []
      for (const row of rowsToCreate) {
        const payload = rowToUpdatePayload(row, 'detail')
        // 强制带上本行日期，避免被表单头/空列逻辑冲掉
        payload.actualSuzhouDate = String(row.actualSuzhouDate || '').trim()
        payload.arriveThailandDate = String(row.arriveThailandDate || '').trim()
        payload.remark = String(row.remark || '').trim()
        const res = await createOutThDetail(payload, fallback)
        const newId = res?.data?.id ?? res?.id
        if (newId != null && newId !== '') createdIds.push(Number(newId))
      }
      let formNo = ''
      if (createdIds.length) {
        const formRes = await createOutThFormFromDetails({
          detailIds: createdIds,
          header: {
            actualSuzhouDate: String(rowsToCreate[0].actualSuzhouDate || '').trim(),
            arriveThailandDate: '',
            remark: ''
          }
        }, fallback)
        formNo = formRes?.data?.formNo || formRes?.formNo || ''
        if (!formNo) {
          ElMessage.error('物料已写入，但未能生成单号，请联系管理员')
          return
        }
      }
      fillIsSingleRowCreate.value = false
      fillDialogForceClose.value = true
      fillDialogVisible.value = false
      await queryData()
      ElMessage.success(`已新增 ${createdIds.length} 条物料，单号 ${formNo}`)
      return
    }
    if (fillDialogMode.value === 'formEdit') {
      const meta = fillFormEditMeta.value
      if (!meta?.id) {
        ElMessage.error('缺少单据信息，请重新打开')
        return
      }
      const rowsToSave = rowsNow.filter(row => !isFillRowEmpty(row))
      if (!rowsToSave.length) {
        ElMessage.error('请至少保留一条明细')
        return
      }
      const [startMonthOnly] = monthRange.value || []
      try {
        const lines = rowsToSave.map((row, idx) => {
          const payload = {}
          fillColumns.value.forEach(col => {
            payload[col.prop] = row[col.prop] ?? ''
          })
          if (row._lineId) payload.id = row._lineId
          if (row._legacyDetailId) payload.legacyDetailId = row._legacyDetailId
          payload.lineNo = idx + 1
          syncFillRowCustomsInfo(row)
          payload.customsInfo = row.customsInfo || '无'
          if (String(row.factoryCode || '').trim()) {
            payload.factoryCode = String(row.factoryCode).trim()
          }
          return payload
        })
        await updateOutThForm(meta.id, {
          arriveThailandDate: meta.arriveThailandDate || '',
          remark: meta.remark || '',
          lines
        }, toFallbackMonth(startMonthOnly))
        fillDialogForceClose.value = true
        fillDialogVisible.value = false
        await queryData()
        ElMessage.success('表单已保存')
        if (formDrawerVisible.value && formDrawerForm.value?.id === meta.id) {
          await openFormDrawer({ id: meta.id })
        }
      } catch (error) {
        ElMessage.error(formatApiError(error, '保存表单失败'))
      }
      return
    }
    if (fillDialogMode.value === 'extended') {
      // 再刷一次，确保与界面一致后落库
      syncFillInputsFromDom()
      reconcileExtendedFormLevelFields(fillRows.value)
      const rowsToSave = snapshotFillRows().filter(row => !isFillRowEmpty(row))
      if (!rowsToSave.length) {
        ElMessage.error('请至少填写一行「单号 + 料号 + 运单号」后再保存')
        return
      }
      const missingWaybill = rowsToSave.find(r => !String(r.waybillNo || '').trim())
      if (missingWaybill) {
        ElMessage.error('扩展录入每行运单号必填，请补全后再保存')
        return
      }
      const payloadRows = rowsToSave.map(row => {
        const next = {
          formNo: String(row.formNo || '').trim(),
          model: String(row.model || '').trim()
        }
        const lineId = row._lineId ?? row.id
        if (lineId != null && String(lineId).trim() !== '') next.lineId = Number(lineId) || lineId
        const legacyId = row._legacyDetailId ?? row.legacyDetailId
        if (legacyId != null && String(legacyId).trim() !== '') next.legacyDetailId = Number(legacyId) || legacyId
        fillColumns.value.forEach(col => {
          if (col.prop === 'formNo' || col.prop === 'model') return
          const raw = String(row[col.prop] ?? '').trim()
          const v = col.prop === 'poSample' ? normalizePoSample(raw) : raw
          if (v && v !== '/' && v !== '-') next[col.prop] = v
        })
        // 仓位随 SAP 地点一并带上工厂，便于后端写回物料表
        if (next.warehouseLocation) {
          next.factoryCode = String(row.factoryCode || '1000').trim() || '1000'
        }
        return next
      })
      const withFields = payloadRows.filter(r => Object.keys(r).length > 2)
      if (!withFields.length) {
        ElMessage.error('表格里没有可保存的字段内容，请先粘贴或填写后再保存')
        return
      }
      const res = await saveOutThExtendedEntries(payloadRows)
      const data = res?.data || {}
      const updated = Number(data.updatedCount) || 0
      const failed = Number(data.errorCount) || 0
      const errList = Array.isArray(data.errors) ? data.errors.filter(Boolean) : []
      fillDialogForceClose.value = true
      fillDialogVisible.value = false
      await queryData()
      const statusText = formatExtendedStatusResult(data)
      if (failed > 0) {
        const detail = errList.slice(0, 3).join('；')
        ElMessage.error(
          `已保存 ${updated} 行，失败 ${failed} 行`
          + (detail ? `：${detail}` : '')
          + (errList.length > 3 ? '…' : '')
          + (statusText ? `。${statusText}` : '')
        )
      } else if (Array.isArray(data.statusFailed) && data.statusFailed.length) {
        ElMessage.warning(`已保存 ${updated || rowsToSave.length} 行。${statusText}`)
      } else {
        ElMessage.success(`已保存 ${updated || rowsToSave.length} 行${statusText ? `。${statusText}` : ''}`)
      }
      return
    }
    ElMessage.error('已禁用整月覆盖录入，请用「新增物料」逐条添加')
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(formatApiError(error, '填写保存失败'))
  } finally {
    fillDialogSaving.value = false
  }
}

function onAuthAlignedRefreshPerms() {
  refreshOutThManagePermission().catch(() => {})
}

onMounted(() => {
  if (typeof window === 'undefined') return
  window.addEventListener(FV_AUTH_ALIGNED_EVENT, onAuthAlignedRefreshPerms)
  window.addEventListener('resize', scheduleOutThLayoutRefresh, { passive: true })
  window.addEventListener('mouseup', onWindowMouseUpForCopy)
  window.addEventListener('message', onEmbedStatusBoardMessage)
  if (embedRequested.value) scheduleParentShellFallback()
  const fromUrl = readHomeActionFromUrl()
  if (fromUrl) pendingHomeAction.value = fromUrl
  nextTick(() => {
    observeOutThTableWraps()
    updateOutThTableLayout()
  })
  postStatusBoardStateToParent()
})

onUnmounted(() => {
  if (typeof window !== 'undefined') {
    window.removeEventListener(FV_AUTH_ALIGNED_EVENT, onAuthAlignedRefreshPerms)
    window.removeEventListener('resize', scheduleOutThLayoutRefresh)
    window.removeEventListener('mouseup', onWindowMouseUpForCopy)
    window.removeEventListener('message', onEmbedStatusBoardMessage)
    window.removeEventListener('keydown', onFillDialogWindowKeyDown, true)
  }
  onFillColResizeUp()
  if (parentShellFallbackTimer != null) {
    clearTimeout(parentShellFallbackTimer)
    parentShellFallbackTimer = null
  }
  clearTimeout(outThResizeTimer)
  outThTableWrapObserver?.disconnect()
  outThTableWrapObserver = null
  observedTableWraps.clear()
  stopDetailLedgerDragListeners()
})
</script>

<style scoped>
.cell-select {
  width: 100%;
}

.ledger-copy-cell {
  display: block;
  width: 100%;
  min-height: 1.2em;
  margin: -4px -8px;
  padding: 4px 8px;
  cursor: cell;
  user-select: none;
  border-radius: 3px;
}

.ledger-copy-cell.is-selected {
  background: rgba(64, 158, 255, 0.22);
  box-shadow: inset 0 0 0 1px rgba(64, 158, 255, 0.55);
}

.ledger-copy-cell .status-cell,
.ledger-copy-cell .urgency-cell {
  pointer-events: none;
}

.out-th-root {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  /* 纸金暖调 */
  --out-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --out-paper: #f5f0e6;
  --out-paper-deep: #ebe4d6;
  --out-surface: #fffdf8;
  --out-text: #2c2820;
  --out-text-secondary: #6b6458;
  --out-text-tertiary: #9a9286;
  --out-text-quaternary: #c4bcb0;
  --out-primary: #b8956a;
  --out-primary-strong: #a67c52;
  --out-primary-soft: rgba(184, 149, 106, 0.14);
  --out-border: #e6ddd0;
  --out-op-col-bg: rgba(72, 130, 128, 0.07);
  --out-op-col-bg-hover: rgba(72, 130, 128, 0.11);
  --out-teal: #b8956a;
  --out-teal-soft: rgba(184, 149, 106, 0.12);
  --out-shadow: 0 10px 32px rgba(80, 60, 30, 0.08);
  --out-shadow-soft: 0 2px 8px rgba(80, 60, 30, 0.04);
  --out-radius: 8px;
  --out-radius-sm: 6px;
  --out-spring: 200ms ease;
  font-family: var(--out-font);
  font-size: 14px;
  line-height: 1.5715;
  color: var(--out-text);
  background: var(--out-paper);
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}

.out-th-layout {
  flex: 1;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: row;
  overflow: hidden;
}

.out-th-side {
  flex: 0 0 168px;
  width: 168px;
  display: flex;
  flex-direction: column;
  background: var(--out-paper-deep);
  border-right: 1px solid var(--out-border);
  min-height: 0;
  font-family: var(--out-font);
}

.out-th-side-nav {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 6px 4px;
}

.out-th-side-menu {
  border-right: none;
  background: transparent;
  --el-menu-bg-color: transparent;
  --el-menu-hover-bg-color: var(--out-primary-soft);
  --el-menu-active-color: var(--out-primary-strong);
  font-family: var(--out-font);
}

.out-th-side-menu :deep(.el-sub-menu__title),
.out-th-side-menu :deep(.el-menu-item) {
  height: 32px;
  line-height: 32px;
  border-radius: 6px;
  margin: 1px 0;
  font-size: 12px;
  font-weight: 700;
  color: var(--out-text);
  padding-left: 10px !important;
}

.out-th-side-menu :deep(.el-sub-menu__title) {
  height: 36px;
  line-height: 36px;
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 0.02em;
}

.out-th-side-menu :deep(.el-sub-menu__icon-arrow) {
  display: none;
}

.out-th-side-menu :deep(.el-sub-menu .el-menu-item) {
  padding-left: 28px !important;
  min-width: 0;
  height: 30px;
  line-height: 30px;
  font-size: 12px;
  font-weight: 650;
  color: var(--out-text);
}

.out-th-side-menu :deep(.el-sub-menu__title .el-icon),
.out-th-side-menu :deep(.el-menu-item .el-icon) {
  margin-right: 6px;
  font-size: 14px;
  color: inherit;
  width: 14px;
}

.out-th-side-menu :deep(.el-menu-item) {
  display: flex;
  align-items: center;
}

.out-th-side-item-text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: inherit;
  color: inherit;
}

.out-th-side-badge {
  flex-shrink: 0;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  margin-left: 6px;
  border-radius: 999px;
  background: #fff1f0;
  color: #ff4d4f;
  font-size: 12px;
  line-height: 20px;
  text-align: center;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.out-th-side-badge-count {
  color: #2c2820;
}

.out-th-side-menu :deep(.el-menu-item.is-active .out-th-side-badge) {
  background: #ffccc7;
}

.out-th-side-menu :deep(.el-menu-item.is-active .out-th-side-badge-count) {
  color: #1a1612;
}

.out-th-side-menu :deep(.el-sub-menu__title:hover),
.out-th-side-menu :deep(.el-menu-item:hover) {
  background: var(--out-primary-soft) !important;
  color: var(--out-text);
}

.out-th-side-menu :deep(.el-menu-item.is-active) {
  background: var(--out-surface) !important;
  color: var(--out-primary-strong);
  box-shadow: inset 3px 0 0 var(--out-primary);
}

.out-th-side-user {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  border-top: 1px solid var(--out-border);
  background: #e8e1d4;
}

.out-th-side-avatar {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: linear-gradient(135deg, #b8956a, #c9a87c);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.out-th-side-name {
  font-size: 12px;
  color: var(--out-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.out-th-main {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.ledger-card {
  flex: 1;
  min-height: 0;
  min-width: 0;
  margin: 2px var(--out-page-x) 4px;
  background: var(--out-surface);
  border: 1px solid var(--out-border);
  border-radius: var(--out-radius);
  box-shadow: var(--out-shadow-soft);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.ledger-card-view {
  margin-left: auto;
  font-size: 12px;
  color: var(--out-text-quaternary);
}
button.guide-jump {
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 0;
  font: inherit;
  color: var(--out-primary);
  text-align: left;
}
button.guide-jump:hover {
  color: var(--out-primary-strong);
  text-decoration: underline;
  text-underline-offset: 2px;
}

/* 整页布局：纸金暖调 */
.lplan-container {
  --out-page-x: 8px;
  --out-page-gap: 6px;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 100%;
  min-width: 0;
  flex: 1;
  min-height: 0;
  background: transparent;
  overflow: hidden;
  font-family: var(--out-font);
  box-sizing: border-box;
  font-size: 14px;
  line-height: 1.5715;
  color: var(--out-text);
  -webkit-font-smoothing: antialiased;
}

.control-panel {
  flex-shrink: 0;
  margin: 6px var(--out-page-x) 0;
  width: auto;
  background: var(--out-surface);
  border: 1px solid var(--out-border);
  border-radius: var(--out-radius);
  box-shadow: var(--out-shadow);
  overflow: hidden;
}

.top-toolbar {
  padding: 6px 12px;
  background: transparent;
  border-bottom: 1px solid var(--out-border);
}

.toolbar-content {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  width: 100%;
  min-width: 0;
}

.toolbar-section {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.month-range-dual {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.month-range-sep {
  color: var(--out-text-tertiary);
  font-size: 13px;
  line-height: 1;
  flex: 0 0 auto;
}

.out-th-date-bound {
  width: 148px;
}

.out-th-date-bound :deep(.el-input__wrapper) {
  min-height: 28px;
  border-radius: 8px;
}

.op-header-btn {
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.label {
  font-size: 13px;
  color: var(--out-text);
  font-weight: 700;
  letter-spacing: -0.01em;
  flex-shrink: 0;
}

.label::after {
  content: none;
}

.toolbar-buttons {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-left: 4px;
}

.toolbar-btn {
  min-width: 64px;
  height: 28px;
  font-size: 13px;
  font-weight: 560;
  border-radius: 980px;
  padding: 0 12px;
  box-shadow: none;
  transition: transform 100ms ease-out, opacity 160ms ease;
}

.toolbar-btn:active {
  transform: scale(0.97);
}

:deep(.guide-focus-pulse),
.guide-focus-pulse {
  position: relative;
  z-index: 3;
  animation: outThGuidePulse 0.9s ease-in-out 3;
  box-shadow: 0 0 0 3px rgba(184, 149, 106, 0.55), 0 0 16px rgba(184, 149, 106, 0.35) !important;
  border-radius: 8px;
}

@keyframes outThGuidePulse {
  0%, 100% {
    box-shadow: 0 0 0 3px rgba(184, 149, 106, 0.45), 0 0 10px rgba(184, 149, 106, 0.25);
  }
  50% {
    box-shadow: 0 0 0 6px rgba(184, 149, 106, 0.25), 0 0 22px rgba(230, 170, 90, 0.45);
  }
}

.toolbar-buttons :deep(.el-button.is-plain.el-button--primary) {
  background: rgba(184, 149, 106, 0.1);
  border-color: rgba(184, 149, 106, 0.42);
  color: var(--out-primary-strong, #a67c52);
}

.toolbar-buttons :deep(.el-button.is-plain.el-button--primary:hover) {
  background: rgba(184, 149, 106, 0.18);
  border-color: rgba(184, 149, 106, 0.55);
  color: var(--out-primary-strong, #a67c52);
}

.toolbar-buttons :deep(.el-button.is-plain.el-button--primary.is-disabled) {
  background: rgba(184, 149, 106, 0.06);
  border-color: rgba(184, 149, 106, 0.2);
  color: rgba(166, 124, 82, 0.45);
}

.row-action-cell {
  display: flex;
  flex-direction: row;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 0;
  flex-wrap: nowrap;
}

.row-action-muted {
  color: #cbd5e1;
  font-size: 12px;
}

.status-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-wrap: nowrap;
}

.status-step-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.status-step-hint {
  margin: 0;
  font-size: 12px;
  color: #9a9286;
}

.sc-confirm {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sc-confirm-text {
  margin: 0;
  font-size: 14px;
  line-height: 1.7;
  color: var(--out-text);
}

.sc-confirm-text b {
  color: var(--out-primary-strong);
  font-weight: 680;
}

.sc-confirm-dirs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.sc-dir-link {
  border: none;
  background: transparent;
  padding: 0;
  font-size: 13px;
  color: var(--out-text-secondary);
  cursor: pointer;
  letter-spacing: -0.01em;
}

.sc-dir-link:hover {
  color: var(--out-primary-strong);
}

.sc-dir-link.is-active {
  color: var(--out-primary-strong);
  font-weight: 650;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.sc-confirm-empty {
  margin: 0;
  font-size: 13px;
  color: var(--out-text-tertiary);
}

.sc-arrive-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.sc-arrive-label {
  flex: 0 0 auto;
  font-size: 13px;
  color: var(--out-text-secondary);
}

.sc-req {
  margin-left: 2px;
  color: #c45c3e;
  font-weight: 650;
}

.sc-arrive-picker {
  flex: 1;
  min-width: 0;
  width: 100%;
}

.sc-prereq-warn {
  margin: 12px 0 0;
  padding: 8px 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
  line-height: 1.45;
  color: #8a4b2a;
  background: #fff4e8;
  border: 1px solid #efd2b0;
  border-radius: 8px;
}

.sc-prereq-link {
  flex-shrink: 0;
  padding: 0;
}

.sc-customs-warn {
  margin: 12px 0 0;
  padding: 8px 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
  line-height: 1.45;
  color: #8a4b2a;
  background: #fff4e8;
  border: 1px solid #efd2b0;
  border-radius: 8px;
}

.sc-customs-link {
  flex-shrink: 0;
  padding: 0;
}

.sc-arrive-row :deep(.el-input),
.sc-arrive-row :deep(.el-date-editor) {
  flex: 1;
  width: 100%;
}

.sc-arrive-row :deep(.el-input__wrapper) {
  background: #fffcf6;
  box-shadow: 0 0 0 1px var(--out-border) inset;
}

.sc-arrive-row :deep(.el-input__wrapper:hover),
.sc-arrive-row :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px var(--out-primary) inset;
}

.extended-form-pick-dialog.el-dialog {
  width: 820px !important;
  max-width: min(820px, 96vw);
  margin-top: 8vh !important;
}

.extended-form-pick-dialog :deep(.el-dialog) {
  width: 820px !important;
  max-width: min(820px, 96vw);
}

.extended-form-pick-dialog :deep(.el-dialog__body) {
  padding: 10px 16px 6px;
}

.efp-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 0;
}

.efp-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.efp-search {
  width: 220px;
}

.efp-status {
  width: 150px;
}

.efp-meta {
  margin-left: auto;
  font-size: 12px;
  color: #6b6458;
  white-space: nowrap;
}

.efp-table {
  width: 100%;
}

.efp-table :deep(.el-table__row) {
  cursor: pointer;
}

.efp-table :deep(.el-table__body-wrapper) {
  overflow-x: auto !important;
}

.efp-pager {
  display: flex;
  justify-content: flex-end;
  padding-top: 4px;
}

.efp-tip {
  margin: 0;
  font-size: 12px;
  color: #9a9286;
  line-height: 1.4;
}

.eeh-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.eeh-search {
  width: 240px;
}

.eeh-meta {
  margin-left: auto;
  font-size: 12px;
  color: #6b6458;
  white-space: nowrap;
}

.eeh-tip {
  margin: 8px 0 0;
  font-size: 12px;
  color: #9a9286;
  line-height: 1.4;
}

.status-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-width: 64px;
  height: 24px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 5px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0;
  line-height: 1;
  cursor: default;
  white-space: nowrap;
  box-shadow: none;
  transition: background var(--out-spring), border-color var(--out-spring),
    color var(--out-spring), transform 100ms ease-out;
}

.status-btn-flow {
  min-width: 68px;
}

.status-btn-label {
  font-weight: 600;
}

.status-btn.is-clickable {
  cursor: pointer;
}

.status-btn.is-clickable:hover {
  filter: none;
  transform: none;
  box-shadow: none;
}

.status-btn.is-clickable:active {
  transform: scale(0.97);
  box-shadow: none;
}

.status-btn-caret {
  font-size: 11px;
  opacity: 0.75;
  margin-left: 1px;
}

.status-btn-pending {
  background: rgba(168, 132, 122, 0.12);
  border-color: rgba(168, 132, 122, 0.2);
  color: #8a736c;
}

.status-btn.is-clickable.status-btn-pending:hover {
  background: rgba(168, 132, 122, 0.18);
  border-color: rgba(168, 132, 122, 0.28);
  color: #7a645e;
}

.status-btn-processing {
  background: rgba(118, 148, 132, 0.12);
  border-color: rgba(118, 148, 132, 0.2);
  color: #6d8576;
}

.status-btn.is-clickable.status-btn-processing:hover {
  background: rgba(118, 148, 132, 0.18);
  border-color: rgba(118, 148, 132, 0.28);
  color: #5f7568;
}

.status-btn-customs {
  background: rgba(118, 142, 162, 0.12);
  border-color: rgba(118, 142, 162, 0.2);
  color: #6b7f92;
}

.status-btn.is-clickable.status-btn-customs:hover {
  background: rgba(118, 142, 162, 0.18);
  border-color: rgba(118, 142, 162, 0.28);
  color: #5d6f80;
}

.status-btn-done {
  background: rgba(130, 140, 155, 0.12);
  border-color: rgba(130, 140, 155, 0.2);
  color: #6b7280;
}

.status-btn.is-clickable.status-btn-done:hover {
  background: rgba(130, 140, 155, 0.18);
  border-color: rgba(130, 140, 155, 0.28);
  color: #5c6370;
}

.status-cell {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 28px;
}

.status-label {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 3px;
  min-width: 48px;
  height: 20px;
  padding: 0 9px;
  border-radius: 999px;
  border: none;
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  cursor: default;
  user-select: none;
  letter-spacing: 0.01em;
}

.status-label.is-clickable {
  cursor: pointer;
}

.status-label.is-clickable:hover {
  filter: brightness(0.95);
}

.status-label-caret {
  font-size: 10px;
  opacity: 0.7;
}

.status-label-pending {
  background: rgba(168, 132, 122, 0.16);
  color: #8a736c;
}

.status-label-processing {
  background: rgba(118, 148, 132, 0.16);
  color: #6d8576;
}

.status-label-customs {
  background: rgba(118, 142, 162, 0.16);
  color: #6b7f92;
}

.status-label-done {
  background: rgba(130, 140, 155, 0.16);
  color: #6b7280;
}

.urgency-label {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 3px;
  min-width: 40px;
  height: 20px;
  padding: 0 9px;
  border-radius: 999px;
  border: none;
  font-size: 11px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  cursor: default;
  user-select: none;
}

.urgency-label.is-clickable {
  cursor: pointer;
}

.urgency-label.is-clickable:hover {
  filter: brightness(0.95);
}

.urgency-label-high {
  background: rgba(180, 130, 130, 0.16);
  color: #8f6666;
}

.urgency-label-medium {
  background: rgba(180, 150, 120, 0.16);
  color: #8a7358;
}

.urgency-label-normal {
  background: rgba(118, 148, 132, 0.14);
  color: #6d8576;
}

.urgency-label-po {
  background: rgba(118, 148, 132, 0.14);
  color: #6d8576;
}

.urgency-label-sample {
  background: rgba(118, 142, 162, 0.16);
  color: #6b7f92;
}

.urgency-label-empty {
  background: rgba(148, 163, 184, 0.16);
  color: #94a3b8;
}

.urgency-cell {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 28px;
}

.warehouse-cell {
  display: flex;
  align-items: center;
  min-height: 28px;
  width: 100%;
}

.warehouse-select {
  width: 100%;
}

.warehouse-select :deep(.el-select__wrapper) {
  min-height: 28px;
  box-shadow: none;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: #fff;
}

.warehouse-select :deep(.el-select__wrapper.is-focused),
.warehouse-select :deep(.el-select__wrapper:hover) {
  border-color: #409eff;
  box-shadow: none;
}

.warehouse-pick-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
  padding: 2px 8px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: #fff;
  color: #303133;
  font-size: 12px;
  line-height: 1.4;
  cursor: pointer;
}

.warehouse-pick-btn.is-empty {
  color: #909399;
  border-style: dashed;
}

.warehouse-pick-btn:hover {
  border-color: #409eff;
  color: #409eff;
}

.in-todo-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 36px;
  padding: 1px 6px;
  border-radius: 999px;
  background: #fff7ed;
  color: #c2410c;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
}

.status-tag-clickable {
  cursor: pointer;
}

.status-tag-clickable:hover {
  opacity: 0.85;
  outline: 1px solid #79bbff;
}

.status-tag-lg {
  font-size: 12px;
  padding: 0 10px;
  height: 24px;
  line-height: 22px;
  min-width: 64px;
  text-align: center;
}

.status-radio-group {
  display: flex;
  flex-wrap: wrap;
}

.status-radio-group :deep(.el-radio-button__inner) {
  min-width: 80px;
  padding: 8px 12px;
  font-size: 12px;
}

.list-table-panel {
  padding-top: 0;
}

.table-list :deep(.el-table__header th) {
  background: #fafafa !important;
}

.status-log-link {
  padding: 0 2px;
  height: auto;
  font-size: 12px;
}

.page-admin-hint {
  margin: 0 0 12px;
  font-size: 13px;
  color: #64748b;
  line-height: 1.5;
}

:deep(.out-th-sys-dialog .el-dialog__body) {
  height: min(70vh, 640px);
  min-height: 420px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.page-admin-add {
  display: flex;
  gap: 8px;
  align-items: center;
}

.warehouse-import-actions {
  margin-bottom: 8px;
}

/* 仓位 / 报关资料 / 暂时无法出口：统一布局 */
:deep(.out-th-config-dialog.el-dialog) {
  max-width: 980px;
  margin-bottom: 4vh;
}

:deep(.out-th-config-dialog .el-dialog__body) {
  padding: 8px 16px 4px;
  height: min(78vh, 720px);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

:deep(.out-th-config-dialog .el-dialog__footer) {
  padding: 8px 16px 12px;
}

.config-dialog-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.config-dialog-hint {
  margin: 0;
  font-size: 12px;
  color: #64748b;
  line-height: 1.45;
}

.config-toolbar {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  flex-shrink: 0;
}

.config-toolbar-search {
  flex: 1;
  min-width: 0;
}

.config-toolbar-search :deep(textarea) {
  min-height: 32px !important;
  font-size: 13px;
  line-height: 1.4;
  padding: 6px 10px;
}

.config-toolbar-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: flex-start;
  flex-shrink: 0;
  padding-top: 1px;
}

.config-add-remark {
  margin-top: 10px;
}

:deep(.out-th-config-add-dialog .el-dialog__body) {
  padding-top: 8px;
  padding-bottom: 4px;
}

.config-dialog-table-wrap {
  flex: 1;
  min-height: 240px;
  height: 0;
  width: 100%;
  overflow: hidden;
}

.config-list-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
}

.config-list-toolbar--search {
  align-items: flex-start;
  flex-wrap: wrap;
}

.config-list-search {
  flex: 1;
  min-width: 0;
}

.config-list-search--large {
  flex: 1 1 100%;
  min-width: 280px;
}

.config-list-search--large :deep(textarea) {
  min-height: 72px !important;
  font-size: 13px;
  line-height: 1.45;
}

.model-filter-query-btn {
  margin-top: 6px;
  width: 100%;
}

.config-list-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 0;
  padding: 0 2px;
  flex-shrink: 0;
}

.blocked-remark-text {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
  line-height: 1.4;
}

.blocked-remark-edit {
  width: 100%;
}

.blocked-remark-draft :deep(textarea) {
  resize: none;
  overflow-y: auto;
}

.file-record-upload {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.file-record-remark {
  flex: 1;
  min-width: 180px;
}

.row-action-btn {
  min-width: 52px;
  height: 26px;
  padding: 0 10px;
  font-size: 12px;
  font-weight: 600;
  border-radius: 6px;
  margin: 0;
}

/* 切片器：左操作 · 右筛选（筛选贴右） */
.slicer-panel {
  display: flex;
  flex-wrap: nowrap;
  align-items: stretch;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 12px 10px;
  background: transparent;
  border-top: 1px solid var(--out-border);
  overflow-x: auto;
  overflow-y: hidden;
  scrollbar-width: thin;
}

.slicer-panel-left {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  align-self: stretch;
  justify-content: flex-start;
  gap: 6px;
  min-width: 0;
  max-width: 360px;
  min-height: 100%;
}

.slicer-panel .toolbar-buttons {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  width: 100%;
  align-items: center;
  justify-items: stretch;
  margin-left: 0;
  margin-right: 0;
  align-self: flex-start;
  max-width: none;
  min-width: 0;
  box-sizing: border-box;
}

.out-th-schedule-hint {
  flex: 1 1 auto;
  align-self: center;
  margin: 0;
  min-width: 200px;
  text-align: center;
  color: var(--out-text-secondary);
  font-size: 18px;
  font-weight: 600;
  line-height: 1.5;
}

.out-th-schedule-hint p {
  margin: 0;
}

.out-th-schedule-hint .is-time {
  color: #c2410c;
  font-size: 21px;
  font-weight: 800;
}

.form-admin-remark-btn {
  display: block;
  width: 100%;
  max-width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  color: #f08080;
  font: inherit;
  text-align: left;
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.form-admin-remark-btn:hover {
  text-decoration: underline;
}

.form-admin-remark-text {
  display: block;
  color: #f08080;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.form-admin-remark {
  width: 100%;
  min-width: 0;
}

.form-admin-remark-input :deep(textarea) {
  color: #f08080;
  cursor: text;
}

.slicer-panel-right {
  display: flex;
  flex-wrap: nowrap;
  align-items: flex-start;
  justify-content: flex-end;
  gap: 8px;
  flex: 0 0 auto;
  min-width: 0;
  max-width: none;
  box-sizing: border-box;
  overflow-x: auto;
  overflow-y: hidden;
  scrollbar-width: thin;
}

.slicer-panel-label {
  flex: 0 0 auto;
  align-self: center;
  font-size: 12px;
  color: var(--out-text-secondary);
  font-weight: 500;
  letter-spacing: -0.01em;
  white-space: nowrap;
  padding: 0 2px 0 0;
}

.slicer-panel-groups {
  display: flex;
  flex-wrap: nowrap;
  align-items: flex-start;
  justify-content: flex-end;
  gap: 8px;
  min-width: 0;
  flex: 0 1 auto;
}

.slicer-panel::-webkit-scrollbar {
  height: 5px;
}

.slicer-panel::-webkit-scrollbar-thumb {
  background: rgba(0, 0, 0, 0.18);
  border-radius: 4px;
}

.slicer-group {
  border: 1px solid var(--out-border);
  background: rgba(255, 255, 255, 0.85);
  flex: 0 0 auto;
  width: 120px;
  min-width: 120px;
  max-width: 120px;
  border-radius: var(--out-radius-sm);
  box-shadow: var(--out-shadow-soft);
  overflow: hidden;
}

.slicer-group-status {
  width: 136px;
  min-width: 136px;
  max-width: 136px;
}

.slicer-group-formno {
  width: 148px;
  min-width: 148px;
  max-width: 148px;
  padding: 4px 6px 6px;
}

.formno-filter-input {
  width: 100%;
}
.formno-filter-input :deep(.el-input__wrapper) {
  background: rgba(0, 0, 0, 0.03);
  box-shadow: 0 0 0 1px var(--out-border) inset;
  border-radius: 8px;
}

.slicer-group-view {
  width: 120px;
}

.slicer-items-view {
  grid-template-columns: 1fr 1fr;
}

.slicer-group-status .slicer-btn {
  font-size: 12px !important;
  padding: 3px 6px !important;
  min-height: 24px !important;
  line-height: 1.25 !important;
  border-radius: 6px;
}

.slicer-group.slicer-active {
  border-color: rgba(184, 149, 106, 0.35);
  background: rgba(184, 149, 106, 0.06);
  box-shadow: 0 0 0 1px rgba(184, 149, 106, 0.12);
}

.slicer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 4px 6px 4px 8px;
  background: rgba(0, 0, 0, 0.03);
  border-bottom: 1px solid var(--out-border);
  min-height: 28px;
  gap: 2px;
}

.slicer-group.slicer-active .slicer-header {
  background: var(--out-primary-soft);
  border-bottom-color: rgba(184, 149, 106, 0.18);
}

.slicer-title {
  font-size: 12px;
  font-weight: 600;
  letter-spacing: -0.01em;
  color: var(--out-text);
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
  font-size: 13px;
  color: var(--out-text-tertiary);
  padding: 0 2px;
  line-height: 1;
  user-select: none;
}

.slicer-icon-action {
  cursor: pointer;
  border-radius: 4px;
  transition: color 120ms ease, background 120ms ease, transform 100ms ease-out;
}

.slicer-icon-action:hover {
  color: var(--out-primary);
  background: rgba(184, 149, 106, 0.1);
}

.slicer-icon-action:active {
  transform: scale(0.92);
  background: rgba(184, 149, 106, 0.16);
}

.slicer-clear-icon {
  font-size: 13px;
  color: #ff3b30;
  cursor: pointer;
  padding: 0 2px;
  line-height: 1;
}

.slicer-clear-icon:hover {
  color: #d70015;
}

.slicer-items {
  display: grid;
  gap: 2px;
  overflow: hidden;
  padding: 4px;
}

.slicer-items.is-cols-1 {
  grid-template-columns: minmax(0, 1fr);
}

.slicer-items.is-cols-2 {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.slicer-btn {
  padding: 4px 8px;
  font-size: 12px;
  line-height: 18px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--out-text);
  cursor: pointer;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: background 120ms ease, color 120ms ease, transform 100ms ease-out;
  outline: none;
  font-family: inherit;
  font-weight: 500;
  letter-spacing: -0.01em;
  text-align: left;
  margin: 0;
  max-width: none;
  border-radius: 6px;
}

.slicer-btn:hover {
  background: rgba(0, 0, 0, 0.04);
}

.slicer-btn:active {
  transform: scale(0.97);
}

.slicer-btn.active {
  background: var(--out-primary);
  color: #fff;
  border-color: var(--out-primary);
}

.slicer-group.slicer-active .slicer-btn:not(.active) {
  background: transparent;
  color: var(--out-text-tertiary);
  border-color: transparent;
}

.slicer-group.slicer-active .slicer-btn:not(.active):hover {
  color: var(--out-text-secondary);
  background: rgba(0, 0, 0, 0.04);
}

/* 主内容区：列表/待办条件切换（非 Tab） */
.out-th-main-panels {
  flex: 1;
  min-height: 0;
  min-width: 0;
  width: 100%;
  max-width: 100%;
  align-self: stretch;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
}

.out-th-main-panels > .table-container {
  flex: 1;
  min-height: 0;
  margin: 0;
  border: none;
  border-radius: 0;
  box-shadow: none;
  background: transparent;
}

.row-op-actions {
  display: inline-flex;
  flex-wrap: nowrap;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 2px 0;
  width: max-content;
  max-width: none;
}

.row-op-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 44px;
  height: 24px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: var(--out-op-col-bg);
  color: var(--out-text-secondary);
  cursor: pointer;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: -0.01em;
  line-height: 1;
  white-space: nowrap;
  box-shadow: 0 1px 0 rgba(0, 0, 0, 0.04);
  transition: background var(--out-spring), border-color var(--out-spring),
    color var(--out-spring), box-shadow var(--out-spring), transform 100ms ease-out;
}

.row-op-chip:hover:not(:disabled):not(.is-blue):not(.is-green):not(.is-pink):not(.is-muted) {
  background: var(--out-op-col-bg-hover);
  color: #5f8572;
}

.row-op-chip:active:not(:disabled) {
  transform: scale(0.97);
}

.row-op-chip.is-blue {
  background: #f4f8fa;
  border-color: rgba(88, 130, 150, 0.35);
  color: #4f7184;
  box-shadow: 0 1px 0 rgba(88, 130, 150, 0.08);
}

.row-op-chip.is-blue:hover:not(:disabled) {
  background: #eaf2f6;
  border-color: rgba(88, 130, 150, 0.45);
  color: #3f6174;
  box-shadow: 0 1px 2px rgba(88, 130, 150, 0.12);
}

.row-op-chip.is-green {
  background: rgba(88, 140, 120, 0.12);
  border-color: rgba(88, 140, 120, 0.2);
  color: #5f8572;
}

.row-op-chip.is-green:hover:not(:disabled) {
  background: rgba(88, 140, 120, 0.18);
  border-color: rgba(88, 140, 120, 0.28);
  color: #517564;
}

.row-op-chip.is-pink,
.row-op-chip.is-danger {
  background: rgba(180, 130, 140, 0.12);
  border-color: rgba(180, 130, 140, 0.2);
  color: #946b76;
}

.row-op-chip.is-pink:hover:not(:disabled),
.row-op-chip.is-danger:hover:not(:disabled) {
  background: rgba(180, 130, 140, 0.18);
  border-color: rgba(180, 130, 140, 0.28);
  color: #805c66;
}

.row-op-chip.is-muted {
  background: rgba(0, 0, 0, 0.04);
  border-color: rgba(0, 0, 0, 0.06);
  color: var(--out-text-tertiary);
}

.row-op-chip.is-muted:hover:not(:disabled) {
  background: rgba(0, 0, 0, 0.07);
  color: var(--out-text-secondary);
}

.row-op-chip:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

:deep(.col-row-actions .cell) {
  overflow: visible !important;
  text-overflow: clip !important;
  white-space: nowrap;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 4px 6px;
  width: max-content;
  max-width: none;
}

:deep(.col-row-actions .el-tooltip) {
  display: inline-flex;
  max-width: none;
}

/* 表格区：笔记本宽度内横向滚动，列保持可读宽度 */
.table-container {
  flex: 1;
  min-height: 0;
  min-width: 0;
  width: auto;
  max-width: none;
  align-self: stretch;
  margin: var(--out-page-gap) var(--out-page-x) 8px;
  padding: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  background: var(--out-surface);
  border: 1px solid var(--out-border);
  border-radius: var(--out-radius);
  box-shadow: var(--out-shadow);
}

.table-body-wrap {
  flex: 1;
  min-height: 0;
  min-width: 0;
  width: 100%;
  overflow: hidden;
  position: relative;
}

:deep(.demand-plan-like-table) {
  --el-table-font-size: 12px;
  width: 100% !important;
  max-width: none !important;
  border-radius: 12px 12px 0 0;
  font-family: var(--out-font);
  -webkit-font-smoothing: antialiased;
  color: var(--out-text);
}
:deep(.demand-plan-like-table .el-table__inner-wrapper) {
  width: 100% !important;
}
:deep(.demand-plan-like-table .el-table__body-wrapper) {
  overflow-x: auto !important;
  overflow-y: auto !important;
}
:deep(.demand-plan-like-table .el-scrollbar__bar.is-horizontal) {
  height: 10px !important;
  display: block !important;
  opacity: 1 !important;
  bottom: 2px !important;
}
:deep(.demand-plan-like-table .el-scrollbar__bar.is-vertical) {
  width: 10px !important;
  opacity: 1 !important;
}
:deep(.demand-plan-like-table .el-scrollbar__thumb) {
  background: rgba(100, 116, 139, 0.55);
  border-radius: 4px;
}
:deep(.demand-plan-like-table .el-scrollbar__thumb:hover) {
  background: rgba(100, 116, 139, 0.75);
}
:deep(.demand-plan-like-table .el-table__header-wrapper) {
  overflow: hidden;
}

.table-pagination.pagination-container {
  padding: 6px 12px;
  display: flex;
  justify-content: flex-end;
  align-items: center;
  flex-shrink: 0;
  background: rgba(0, 0, 0, 0.02);
  border-top: 1px solid var(--out-border);
  border-radius: 0 0 var(--out-radius) var(--out-radius);
  min-height: 36px;
  box-sizing: border-box;
}
:deep(.table-pagination .el-pagination) {
  --el-pagination-button-height: 26px;
  --el-pagination-font-size: 14px;
  margin-left: auto;
}
:deep(.table-pagination .el-input__wrapper) {
  min-height: 22px;
}

:deep(.demand-plan-like-table .el-table__header th) {
  padding: 6px 0;
}
:deep(.demand-plan-like-table .el-table__body td) {
  padding: 5px 0;
}
:deep(.demand-plan-like-table .el-table__header th) {
  background: rgba(0, 0, 0, 0.02) !important;
  color: var(--out-text-tertiary) !important;
  font-size: 12px !important;
  font-weight: 600 !important;
  letter-spacing: -0.01em;
  border-color: transparent !important;
  border-bottom: 1px solid var(--out-border) !important;
}
/* 物料列表：表头列之间加竖线分隔 */
:deep(.demand-plan-like-table.table-detail-data .el-table__header th) {
  border-right: 1px solid #d0d7e5 !important;
  border-bottom: 1px solid var(--out-border) !important;
}
:deep(.demand-plan-like-table.table-detail-data .el-table__header th:last-child) {
  border-right: none !important;
}
:deep(.demand-plan-like-table .el-table__body td) {
  font-size: 13px !important;
  font-weight: 400 !important;
  color: var(--out-text);
  border-color: transparent !important;
  border-bottom: 1px solid rgba(0, 0, 0, 0.05) !important;
}
:deep(.is-row-clickable .el-table__body tr) {
  cursor: pointer;
}
:deep(.demand-plan-like-table.table-detail-data .el-table__body tr:nth-child(even) > td) {
  background: #fff !important;
}
:deep(.demand-plan-like-table.table-detail-data .el-table__body tr:hover > td) {
  background: rgba(184, 149, 106, 0.04) !important;
}
/* 固定列（勾选）与普通列同色；操作列不单独设底色 */
:deep(.out-th-table) {
  --el-table-bg-color: #fff;
  --el-table-tr-bg-color: #fff;
  --el-table-header-bg-color: rgba(0, 0, 0, 0.02);
  --el-fill-color-blank: #fff;
}
:deep(.out-th-table .el-table__body td.el-table-fixed-column--left),
:deep(.out-th-table .el-table__body td.el-table-fixed-column--right),
:deep(.out-th-table .el-table__body td.el-table__cell.is-hidden),
:deep(.out-th-table .el-table__fixed),
:deep(.out-th-table .el-table__fixed-right),
:deep(.out-th-table .el-table__fixed-left-patch),
:deep(.out-th-table .el-table__border-left-patch) {
  background-color: #fff !important;
  background: #fff !important;
}
:deep(.out-th-table .el-table__header th.el-table-fixed-column--left),
:deep(.out-th-table .el-table__header th.el-table-fixed-column--right),
:deep(.out-th-table .el-table__fixed .el-table__header th),
:deep(.out-th-table .el-table__fixed-right .el-table__header th) {
  background-color: rgba(0, 0, 0, 0.02) !important;
  background: rgba(0, 0, 0, 0.02) !important;
}
:deep(.out-th-table .el-table__body tr:hover > td.el-table-fixed-column--left),
:deep(.out-th-table .el-table__body tr:hover > td.el-table-fixed-column--right),
:deep(.out-th-table .el-table__body tr.hover-row > td.el-table-fixed-column--left),
:deep(.out-th-table .el-table__body tr.hover-row > td.el-table-fixed-column--right) {
  background-color: rgba(184, 149, 106, 0.04) !important;
  background: rgba(184, 149, 106, 0.04) !important;
}
:deep(.out-th-table .el-table__body tr:nth-child(even) > td.el-table-fixed-column--left),
:deep(.out-th-table .el-table__body tr:nth-child(even) > td.el-table-fixed-column--right) {
  background-color: #fff !important;
  background: #fff !important;
}
:deep(.out-th-table .el-table__body tr:nth-child(even):hover > td.el-table-fixed-column--left),
:deep(.out-th-table .el-table__body tr:nth-child(even):hover > td.el-table-fixed-column--right) {
  background-color: rgba(184, 149, 106, 0.04) !important;
  background: rgba(184, 149, 106, 0.04) !important;
}
/* 弹窗内带 fixed 的表格同样对齐 */
:deep(.el-table .el-table__body td.el-table-fixed-column--left),
:deep(.el-table .el-table__body td.el-table-fixed-column--right) {
  background-color: #fff !important;
  background: #fff !important;
}
:deep(.el-table .el-table__header th.el-table-fixed-column--left),
:deep(.el-table .el-table__header th.el-table-fixed-column--right) {
  background-color: rgba(0, 0, 0, 0.02) !important;
  background: rgba(0, 0, 0, 0.02) !important;
}
:deep(.ledger-table.el-table--border),
:deep(.ledger-table.el-table--group),
:deep(.ledger-table .el-table__inner-wrapper::before),
:deep(.ledger-table .el-table__border-left-patch) {
  border: none !important;
}
:deep(.ledger-table td.el-table__cell),
:deep(.ledger-table th.el-table__cell) {
  border-right: none !important;
}
/* 表单表：恢复列间边框，便于拉宽/对齐 */
:deep(.form-ledger-table.el-table--border) {
  border: 1px solid var(--out-border) !important;
}
:deep(.form-ledger-table th.el-table__cell),
:deep(.form-ledger-table td.el-table__cell) {
  border-right: 1px solid var(--out-border) !important;
  border-bottom: 1px solid rgba(0, 0, 0, 0.05) !important;
  border-color: var(--out-border) !important;
}
:deep(.form-ledger-table .el-table__inner-wrapper::before) {
  display: none !important;
}
:deep(.form-ledger-table .el-table__header th) {
  background: rgba(0, 0, 0, 0.02) !important;
  overflow: hidden !important;
}
:deep(.form-ledger-table .el-table__header .cell) {
  overflow: hidden !important;
  padding-left: 6px !important;
  padding-right: 6px !important;
}
:deep(.form-ledger-table .el-table__body .cell) {
  overflow: hidden !important;
}
:deep(.form-ledger-table th.el-table__cell.is-center .cell),
:deep(.form-ledger-table td.el-table__cell.is-center .cell) {
  text-align: center !important;
  justify-content: center;
}
:deep(.form-ledger-table th.el-table__cell.is-center .form-th) {
  justify-content: center;
}
:deep(.form-ledger-table th.el-table__cell.is-center .form-th-label) {
  flex: 0 1 auto;
}

.form-th {
  display: flex;
  align-items: center;
  gap: 4px;
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
}
.form-th-label {
  flex: 1 1 auto;
  min-width: 0;
  overflow: visible;
  white-space: nowrap;
  font-weight: 600;
}
.form-th-tools {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.form-lifecycle-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 14px;
  align-items: center;
  margin: 0 12px 8px;
  padding: 8px 12px;
  font-size: 12px;
  color: var(--out-text-secondary);
  background: rgba(0, 0, 0, 0.03);
  border: 1px solid var(--out-border);
  border-radius: var(--out-radius-sm);
}
.form-lifecycle-bar b {
  color: var(--out-primary);
}
.form-lifecycle-bar.is-create {
  background: rgba(52, 199, 89, 0.08);
  border-color: rgba(52, 199, 89, 0.22);
  color: #248a3d;
}
.form-lifecycle-bar.is-create b {
  color: #1b7a34;
}
.toolbar-btn-wrap {
  display: inline-flex;
}
.guide-body {
  color: var(--out-text);
  font-size: 13px;
  line-height: 1.55;
}
.guide-sec {
  margin-bottom: 14px;
}
.guide-sec h4 {
  margin: 0 0 6px;
  font-size: 14px;
  letter-spacing: -0.02em;
  color: var(--out-primary);
}
.guide-sec p,
.guide-sec ol {
  margin: 0 0 6px;
  padding-left: 0;
}
.guide-sec ol {
  padding-left: 18px;
}
.guide-sec li {
  margin-bottom: 4px;
}
:deep(.demand-plan-like-table.table-detail-data .el-table__body-wrapper) {
  background: #fff !important;
}
:deep(.demand-plan-like-table.table-detail-data .el-table__body tr) {
  background: #fff !important;
}
:deep(.demand-plan-like-table) {
  border: none !important;
}
:deep(.demand-plan-like-table .el-table__body .cell) {
  overflow: hidden;
}
:deep(.demand-plan-like-table .el-table__header .cell) {
  overflow: visible;
  padding-left: 8px;
  padding-right: 8px;
}
/* 内表紧凑化：仿产销汇总 paper-table，压低行高/内边距/字号（不触及勾选列） */
:deep(.demand-plan-like-table .el-table__header th.el-table__cell:not(.el-table-column--selection)) {
  padding: 1px 0 !important;
  line-height: 16px !important;
  font-size: 11px !important;
  white-space: nowrap !important;
}
:deep(.demand-plan-like-table .el-table__body td.el-table__cell:not(.el-table-column--selection)) {
  padding: 1px 0 !important;
  line-height: 16px !important;
  font-size: 12px !important;
  white-space: nowrap !important;
}
:deep(.demand-plan-like-table .el-table__header th.el-table__cell:not(.el-table-column--selection) .cell) {
  padding-left: 5px !important;
  padding-right: 5px !important;
  line-height: 16px !important;
  min-height: 16px !important;
  white-space: nowrap !important;
}
:deep(.demand-plan-like-table .el-table__body td.el-table__cell:not(.el-table-column--selection) .cell) {
  padding-left: 5px !important;
  padding-right: 5px !important;
  line-height: 16px !important;
  white-space: nowrap !important;
}
:deep(.demand-plan-like-table .status-cell),
:deep(.demand-plan-like-table .urgency-cell) {
  min-height: 24px !important;
}

.out-th-date-cell {
  color: var(--out-text-quaternary);
  font-weight: 400;
  font-size: 14px;
}

.out-th-text-cell {
  color: var(--out-text);
  font-size: 14px;
}

.out-th-date-cell.is-invalid {
  color: #ff4d4f;
  text-decoration: underline dotted;
  cursor: help;
}
:deep(.el-pagination .el-pager li.is-active) {
  background: var(--out-primary);
  color: #fff;
  border-radius: 6px;
  font-weight: 600;
}

.col-header-info {
  font-size: 13px;
  color: #c0c4cc;
  cursor: help;
  vertical-align: -2px;
  margin-left: 2px;
}

.col-header-info:hover {
  color: #909399;
}

.detail-col-header-label {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  min-width: 0;
  flex: 1 1 auto;
  overflow: hidden;
}

.excel-th-with-filter {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 6px;
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

.excel-th-label {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.fill-required-mark {
  color: #c45656;
  font-weight: 700;
  flex-shrink: 0;
}

.fill-waybill-banner {
  margin-left: auto;
  padding: 4px 12px;
  border-radius: 980px;
  background: rgba(196, 86, 86, 0.12);
  border: 1px solid rgba(196, 86, 86, 0.28);
  color: #8f3a3a;
  font-size: 13px;
  font-weight: 560;
  letter-spacing: -0.01em;
  white-space: nowrap;
}

.fill-waybill-banner b {
  color: #c45656;
  font-weight: 740;
}

.fill-waybill-tag {
  display: inline-flex;
  align-items: center;
  margin-left: 4px;
  padding: 0 6px;
  height: 18px;
  border-radius: 980px;
  background: #c45656;
  color: #fff;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1;
}

.fill-waybill-em {
  color: #c45656;
  font-weight: 740;
}

.fill-dialog .excel-table th.is-waybill-key {
  background: rgba(196, 86, 86, 0.12) !important;
  color: #8f3a3a;
}

.fill-dialog .excel-table td.is-waybill-key {
  background: rgba(196, 86, 86, 0.04);
}

.fill-dialog .excel-table td.is-waybill-empty {
  background: rgba(196, 86, 86, 0.1);
  box-shadow: inset 0 0 0 1px rgba(196, 86, 86, 0.22);
}

.detail-col-header-tools {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin-left: auto;
}

.detail-col-sort-marker {
  flex-shrink: 0;
  display: inline-flex;
  flex-direction: column;
  justify-content: center;
  gap: 0;
  width: 14px;
  color: #c0c4cc;
  line-height: 12px;
  font-size: 12px;
  user-select: none;
  cursor: pointer;
}
.detail-col-sort-marker .sort-arrow {
  display: block;
  height: 14px;
}
.detail-col-sort-marker.is-asc .sort-arrow.up {
  color: #909399;
}
.detail-col-sort-marker.is-desc .sort-arrow.down {
  color: #909399;
}

.excel-th-filter-trigger {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 2px;
  border-radius: 2px;
  color: #c0c4cc;
  line-height: 1;
}
.excel-th-filter-trigger .el-icon {
  font-size: 14px;
}
.excel-th-filter-trigger:hover {
  color: #909399;
  background: #f0f2f5;
}
.excel-th-filter-trigger.is-active {
  color: #606266;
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
.fill-dialog :deep(.el-dialog) {
  border-radius: 14px;
  overflow: hidden;
  box-shadow: 0 24px 64px rgba(15, 23, 42, 0.18);
  display: flex;
  flex-direction: column;
  max-height: 90vh;
  margin-bottom: 5vh;
}
.fill-dialog :deep(.el-dialog__header) {
  margin: 0;
  padding: 14px 18px;
  background: #f8fafc;
  border-bottom: 1px solid #e2e8f0;
}
.fill-dialog :deep(.el-dialog__title) {
  font-weight: 700;
  font-size: 16px;
  color: #0f172a;
}
.fill-dialog :deep(.el-dialog__body) {
  padding-top: 12px;
  padding-bottom: 10px;
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
}
.fill-dialog .excel-editor-container {
  height: auto;
  min-height: 0;
}
.fill-dialog .excel-table-wrapper {
  overflow: auto;
  scrollbar-width: thin;
  scrollbar-color: rgba(100, 116, 139, 0.45) transparent;
}
.fill-dialog .excel-table-wrapper::-webkit-scrollbar {
  width: 8px;
  height: 8px;
}
.fill-dialog .excel-table-wrapper::-webkit-scrollbar-thumb {
  border-radius: 999px;
  background: rgba(100, 116, 139, 0.45);
}
.fill-dialog .excel-table-wrapper::-webkit-scrollbar-thumb:hover {
  background: rgba(100, 116, 139, 0.62);
}
.fill-dialog .excel-table thead {
  background: #f5f7fa !important;
}
/* 填写弹窗内表格：固定列宽，长文本省略，不随内容撑开 */
.fill-dialog .excel-table {
  font-size: 14px;
  width: max-content;
  min-width: 100%;
  table-layout: fixed;
}
.fill-dialog .excel-table th {
  font-size: 12px;
  font-weight: 500;
  padding: 4px 6px;
  height: 32px !important;
  line-height: 18px !important;
  background: #f5f7fa !important;
  color: #8c8c8c !important;
  border-top: none !important;
  border-left: none !important;
  border-right: 1px solid #d0d7e5 !important;
  border-bottom: 1px solid #e8e8e8 !important;
  position: relative;
  overflow: hidden;
  box-sizing: border-box;
}
.fill-dialog .excel-table th .excel-col-resizer {
  position: absolute;
  top: 0;
  right: 0;
  width: 8px;
  height: 100%;
  cursor: col-resize;
  user-select: none;
  z-index: 3;
}
.fill-dialog .excel-table th .excel-col-resizer::after {
  content: '';
  position: absolute;
  right: 2px;
  top: 22%;
  height: 56%;
  border-right: 2px solid #94a3b8;
  opacity: 0.55;
}
.fill-dialog .excel-table th .excel-col-resizer:hover::after {
  opacity: 1;
  border-right-color: #64748b;
}
.fill-dialog .excel-table th .excel-th-label {
  font-size: 12px;
  font-weight: 500;
  color: #8c8c8c;
  letter-spacing: 0;
}
.fill-dialog .excel-table tr {
  height: 32px !important;
  max-height: 32px !important;
}
.fill-dialog .excel-table tbody tr {
  height: 32px !important;
  max-height: 32px !important;
}
.fill-dialog .excel-table th,
.fill-dialog .excel-table td {
  overflow: hidden;
  box-sizing: border-box;
}
.fill-dialog .excel-table td {
  height: 32px !important;
  max-height: 32px !important;
  line-height: 32px !important;
  padding: 0 4px;
  color: #1f1f1f;
  background: #fff;
  white-space: nowrap;
}
.fill-dialog .excel-table .cell-content {
  height: 32px !important;
  max-height: 32px !important;
  line-height: 30px !important;
  padding: 0 6px;
  font-size: 13px;
  font-weight: 500;
  color: #1f1f1f;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}
.fill-dialog .excel-table .cell-input {
  width: 100%;
  max-width: 100%;
  box-sizing: border-box;
  overflow: hidden;
  text-overflow: ellipsis;
}
.fill-dialog .excel-table td.action-cell {
  min-width: 50px;
  padding: 0 2px;
}
.fill-dialog .cell-input {
  height: 30px !important;
  max-height: 30px !important;
  line-height: 28px !important;
  padding: 0 6px;
  font-size: 13px;
  font-weight: 500;
  color: #1f1f1f;
}
.fill-dialog .cell-date-edit {
  display: flex;
  align-items: stretch;
  width: 100%;
  min-width: 0;
  height: 30px;
  gap: 0;
  position: relative;
  z-index: 3;
}
.fill-dialog .cell-date-picker-full {
  flex: 1 1 auto;
  width: 100% !important;
  min-width: 0;
}
.fill-dialog .cell-date-picker-full :deep(.el-input__wrapper) {
  width: 100%;
  height: 30px !important;
  min-height: 30px !important;
  padding: 0 6px 0 8px;
  border-radius: 6px;
  box-shadow: 0 0 0 1px var(--el-input-border-color, var(--el-border-color)) inset;
}
.fill-dialog .cell-date-picker-full :deep(.el-input__inner) {
  display: block;
  font-size: 12px;
  line-height: 28px;
  height: 28px;
}
.fill-dialog .cell-date-picker-full :deep(.el-input__prefix) {
  width: auto;
  justify-content: center;
}
.fill-dialog .excel-table td.is-readonly-key {
  background: #f8fafc !important;
}
.fill-dialog .excel-table td.is-readonly-key .cell-content.is-readonly {
  cursor: default;
  color: #64748b;
  background: #f8fafc;
}
.fill-dialog .warehouse-select {
  width: 100%;
  max-width: 100%;
}
.fill-dialog .warehouse-select :deep(.el-select__wrapper) {
  min-height: 28px;
  height: 28px;
  padding: 0 6px;
  font-size: 12px;
}
.fill-dialog .warehouse-select :deep(.el-select__selected-item) {
  font-size: 12px;
}
.fill-dialog .warehouse-cell.warehouse-alert-9036 :deep(.el-select__selected-item),
.fill-dialog .warehouse-cell.warehouse-alert-9036 :deep(.el-select__input) {
  color: #dc2626 !important;
  font-weight: 700 !important;
}
.fill-dialog .urgency-cell .urgency-label {
  min-width: 0;
  height: 22px;
  padding: 0 7px;
  font-size: 11px;
}
.fill-dialog .cell-date-input {
  width: 100%;
  min-width: 118px;
}
.fill-dialog .cell-date-input :deep(.el-input__wrapper) {
  height: 32px !important;
  min-height: 32px !important;
  padding: 0 6px;
}
.fill-dialog .cell-date-input :deep(.el-input__inner) {
  font-size: 14px;
  font-weight: 500;
  color: #1f1f1f;
  line-height: 30px !important;
}
.fill-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.import-action-btn {
  border-radius: 8px;
}
.excel-hint {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 13px;
  color: #475569;
  background: #f0fdfa;
  border: 1px solid #99f6e4;
}
.excel-hint .el-icon {
  color: var(--out-primary);
  font-size: 18px;
  flex-shrink: 0;
  margin-top: 1px;
}
.excel-editor-container {
  display: flex;
  flex-direction: column;
  width: 100%;
}
.excel-table-wrapper {
  flex: 0 1 auto;
  overflow: auto;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #fff;
  position: relative;
  outline: none;
  min-height: 0;
}
.excel-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
  font-size: 14px;
  user-select: none;
  border-top: 0.5px solid #D0D7E5;
  border-left: 0.5px solid #D0D7E5;
  font-family: '等线', DengXian, 'Microsoft YaHei UI', 'Microsoft YaHei', 'PingFang SC', sans-serif;
}
.excel-table thead {
  position: sticky;
  top: 0;
  z-index: 2;
  background: #e8eaed;
}
.import-flow-green-table-wrap .excel-table thead {
  background: #f5f7fa;
}
.import-flow-green-table-wrap .excel-table th {
  background: #f5f7fa;
  color: #606266;
}
.excel-table th {
  background: #e8eaed;
  border-right: 0.5px solid #D0D7E5;
  border-bottom: 0.5px solid #D0D7E5;
  border-top: none;
  border-left: none;
  padding: 1px 2px;
  text-align: center;
  font-weight: 600;
  color: #303133;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  height: 24px !important;
  line-height: 18px !important;
  position: relative;
  z-index: 2;
}
.excel-table th.index-header {
  background: #e8eaed;
  font-weight: 600;
  color: #303133;
  text-align: center;
  min-width: 50px;
}
.excel-table th.action-header {
  background: #e8eaed;
  font-weight: 600;
  color: #303133;
  text-align: center;
  min-width: 60px;
}
.import-flow-green-table-wrap .excel-table th.index-header,
.import-flow-green-table-wrap .excel-table th.action-header {
  background: #f5f7fa !important;
  color: #606266 !important;
}

.import-flow-green-table-wrap .col-header-info {
  color: #c0c4cc;
}

.import-flow-green-table-wrap .col-header-info:hover {
  color: #909399;
}
.excel-table thead tr:first-child th {
  border-top: 0.5px solid #D0D7E5;
}
.excel-table tr {
  height: 24px !important;
  max-height: 24px !important;
}
.excel-table tbody tr {
  height: 24px !important;
  max-height: 24px !important;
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
  height: 24px !important;
  max-height: 24px !important;
  line-height: 24px !important;
  vertical-align: middle !important;
  font-family: '等线', DengXian, 'Microsoft YaHei UI', 'Microsoft YaHei', 'PingFang SC', sans-serif;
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
.row-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0;
  flex-shrink: 0;
}
.row-actions .action-btn {
  padding: 0 4px;
  min-height: auto;
  height: auto;
  font-size: 12px;
}
.row-actions .delete-btn {
  color: #f56c6c;
}
.row-actions .delete-btn:hover {
  color: #f56c6c;
  background-color: #fef0f0;
}
.excel-table .cell-content {
  padding: 0 1px;
  height: 24px !important;
  max-height: 24px !important;
  line-height: 18px !important;
  display: block;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  cursor: cell;
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
}
.excel-table td.selected {
  background: #e6f7ff !important;
  border: 2px solid #1890ff !important;
  box-shadow: inset 0 0 0 1px #1890ff;
}
.excel-table td.in-range {
  background: rgba(24, 144, 255, 0.12) !important;
}
.excel-table td.in-range.selected {
  background: #e6f7ff !important;
  border: 2px solid #1890ff !important;
}
.excel-table td.editing {
  background: #f0f9ff !important;
}
.fill-dialog .excel-table td.is-model-flash {
  animation: fill-model-flash 0.4s ease-in-out 5;
  z-index: 2;
}
@keyframes fill-model-flash {
  0%,
  100% {
    background: #fff1f0 !important;
    box-shadow: inset 0 0 0 2px #f56c6c;
  }
  50% {
    background: #ffccc7 !important;
    box-shadow: inset 0 0 0 2px #cf1322;
  }
}

.fill-model-guide {
  position: fixed;
  z-index: 4010;
  pointer-events: auto;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  animation: fill-model-guide-in 0.22s ease-out;
  cursor: pointer;
}
.fill-model-guide.is-below {
  flex-direction: column-reverse;
}
.fill-model-guide-bubble {
  background: #cf1322;
  color: #fff;
  border-radius: 10px;
  padding: 10px 12px;
  box-shadow: 0 10px 28px rgba(207, 19, 34, 0.28);
  line-height: 1.35;
}
.fill-model-guide-title {
  font-size: 14px;
  font-weight: 700;
  margin-bottom: 4px;
}
.fill-model-guide-desc {
  font-size: 12px;
  opacity: 0.92;
}
.fill-model-guide-arrow {
  width: 0;
  height: 0;
  margin-left: calc(var(--guide-arrow-left, 50%) - 8px);
  border-left: 8px solid transparent;
  border-right: 8px solid transparent;
  border-top: 10px solid #cf1322;
  align-self: flex-start;
  animation: fill-model-arrow-bounce 0.7s ease-in-out infinite;
}
.fill-model-guide.is-below .fill-model-guide-arrow {
  border-top: none;
  border-bottom: 10px solid #cf1322;
}
@keyframes fill-model-guide-in {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}
@keyframes fill-model-arrow-bounce {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(3px);
  }
}

.fill-dialog .excel-table {
  user-select: none;
}
.cell-input {
  width: 100%;
  height: 24px !important;
  max-height: 24px !important;
  border: none;
  outline: none;
  padding: 0 1px;
  font-size: 14px;
  font-family: '等线', DengXian, 'Microsoft YaHei UI', 'Microsoft YaHei', 'PingFang SC', sans-serif;
  background: transparent;
  box-sizing: border-box;
  line-height: 18px !important;
}
.cell-date-input {
  width: 100%;
}
.cell-date-input :deep(.el-input__wrapper) {
  box-shadow: none;
  border-radius: 0;
  height: 24px !important;
  min-height: 24px !important;
  padding: 0 1px;
  background: transparent;
}
.cell-date-input :deep(.el-input__inner) {
  font-size: 14px;
  line-height: 18px !important;
  font-family: '等线', DengXian, 'Microsoft YaHei UI', 'Microsoft YaHei', 'PingFang SC', sans-serif;
}
.dialog-btn-cancel {
  min-width: 84px;
}
.dialog-btn-primary {
  min-width: 120px;
}

/* 右侧详情抽屉 */
.detail-drawer-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
  height: 100%;
  padding: 0 2px 12px;
  font-family: var(--out-font);
  font-size: 14px;
  color: var(--out-text);
}

.detail-drawer-head {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 4px 4px 14px;
  border-bottom: 1px solid var(--out-border);
  margin-bottom: 2px;
}

.detail-drawer-head-main {
  flex: 1;
  min-width: 0;
}

.detail-drawer-title {
  font-size: 18px;
  color: var(--out-text);
  line-height: 1.3;
  word-break: break-all;
  font-weight: 650;
  letter-spacing: -0.022em;
}

.detail-drawer-status-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 48px;
  padding: 12px;
  background: rgba(0, 0, 0, 0.02);
  border: 1px solid var(--out-border);
  border-radius: var(--out-radius-sm);
}

.detail-drawer-status-steps {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
}

.detail-drawer-status-step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  flex: 0 0 auto;
}

.detail-drawer-status-dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #fff;
  border: 2px solid #d2d2d7;
}

.detail-drawer-status-label {
  font-size: 12px;
  color: var(--out-text-tertiary);
  font-weight: 500;
  white-space: nowrap;
  letter-spacing: -0.01em;
}

.detail-drawer-status-step.is-done .detail-drawer-status-dot {
  border-color: rgba(184, 149, 106, 0.45);
  background: rgba(184, 149, 106, 0.2);
}

.detail-drawer-status-step.is-done .detail-drawer-status-label {
  color: var(--out-text-secondary);
}

.detail-drawer-status-step.is-active .detail-drawer-status-dot {
  border-color: var(--out-primary);
  background: var(--out-primary);
  box-shadow: 0 0 0 3px rgba(184, 149, 106, 0.18);
}

.detail-drawer-status-step.is-active .detail-drawer-status-label {
  color: var(--out-text);
  font-weight: 650;
}

.detail-drawer-status-line {
  flex: 1;
  height: 2px;
  margin-bottom: 22px;
  background: rgba(0, 0, 0, 0.08);
  border-radius: 1px;
}

.detail-drawer-status-line.is-filled {
  background: rgba(184, 149, 106, 0.45);
}

.detail-drawer-status-history {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: 4px;
  border-top: 1px dashed var(--out-border);
}

.detail-drawer-status-hist-item {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 10px;
  font-size: 12px;
  line-height: 1.45;
}

.detail-drawer-status-hist-change {
  font-weight: 600;
  color: var(--out-text);
}

.detail-drawer-status-hist-meta {
  color: var(--out-text-tertiary);
  font-size: 11px;
}

.detail-drawer-status-hist-reason {
  flex: 1 1 100%;
  color: var(--out-text-secondary);
  font-size: 11px;
}

.detail-drawer-status-note {
  margin: 0;
  font-size: 12px;
  color: var(--out-text-tertiary);
  text-align: center;
}

.detail-drawer-close {
  border: none;
  background: transparent;
  color: var(--out-text-tertiary);
  font-size: 22px;
  line-height: 1;
  cursor: pointer;
  padding: 0 4px;
  border-radius: 8px;
  transition: color 120ms ease, background 120ms ease, transform 100ms ease-out;
}

.detail-drawer-close:hover {
  color: var(--out-text);
  background: rgba(0, 0, 0, 0.04);
}

.detail-drawer-close:active {
  transform: scale(0.92);
}

.detail-drawer-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 0;
}

.detail-drawer-section-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 650;
  letter-spacing: -0.01em;
  color: var(--out-text);
  padding: 0 2px;
}

.detail-drawer-section-title .el-icon {
  color: var(--out-primary);
}

.detail-drawer-section-title em {
  margin-left: auto;
  font-style: normal;
  font-weight: 500;
  font-size: 12px;
  color: var(--out-primary);
}

.detail-drawer-trace-sec {
  margin-top: 4px;
}

.detail-drawer-trace-panel {
  padding: 10px 12px;
  background: rgba(0, 0, 0, 0.02);
  border: 1px solid var(--out-border);
  border-radius: var(--out-radius-sm);
}

.detail-drawer-panel,
.detail-drawer-fields {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0;
  padding: 0;
  overflow: hidden;
  background: #fff;
  border: 1px solid var(--out-border);
  border-radius: var(--out-radius-sm);
}

.detail-drawer-field {
  display: flex;
  flex-direction: row;
  align-items: center;
  gap: 8px;
  min-width: 0;
  min-height: 36px;
  padding: 8px 10px;
  border-right: 1px solid var(--out-border);
  border-bottom: 1px solid var(--out-border);
  box-sizing: border-box;
}

.detail-drawer-field:nth-child(4n) {
  border-right: none;
}

.detail-drawer-field.is-full {
  grid-column: 1 / -1;
  border-right: none;
}

.detail-drawer-label {
  flex: 0 0 auto;
  max-width: 42%;
  font-size: 12px;
  line-height: 1.3;
  color: var(--out-text-tertiary);
  letter-spacing: 0.01em;
  white-space: nowrap;
}

.detail-drawer-value {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 13px;
  line-height: 1.35;
  color: var(--out-text);
  word-break: break-word;
  letter-spacing: -0.01em;
}

.detail-drawer-value.is-date {
  color: var(--out-text-secondary);
}

.detail-drawer-value.is-invalid {
  color: #ff3b30;
}

.detail-drawer-flow-sec {
  margin-bottom: 2px;
}

.out-th-detail-drawer.el-drawer {
  width: min(720px, 55vw) !important;
  max-width: 55vw;
  background: #fffdf8;
}

@media (max-width: 1100px) {
  .detail-drawer-fields {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .detail-drawer-field:nth-child(4n) {
    border-right: 1px solid var(--out-border);
  }
  .detail-drawer-field:nth-child(3n) {
    border-right: none;
  }
  .out-th-detail-drawer.el-drawer {
    width: min(640px, 62vw) !important;
    max-width: 62vw;
  }
}

@media (max-width: 860px) {
  .detail-drawer-fields {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .detail-drawer-field:nth-child(3n) {
    border-right: 1px solid var(--out-border);
  }
  .detail-drawer-field:nth-child(2n) {
    border-right: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .out-th-root :is(
    .status-board-card,
    .month-wheel-trigger,
    .toolbar-btn,
    .status-label,
    .urgency-label,
    .slicer-btn,
    .row-op-chip,
    .detail-drawer-close
  ),
  .out-th-side-menu :deep(.el-sub-menu__title),
  .out-th-side-menu :deep(.el-menu-item) {
    transition: opacity 160ms ease, background 160ms ease, color 160ms ease !important;
    transform: none !important;
  }
}

@media (prefers-reduced-transparency: reduce) {
  .out-th-side,
  .control-panel,
  .status-board-card {
    backdrop-filter: none !important;
    -webkit-backdrop-filter: none !important;
    background: #fff !important;
  }
}

/* 笔记本分辨率：1366×768 / 1440×900 优先保证表格可视高度 */
@media (max-width: 1440px), (max-height: 900px) {
  .out-th-side {
    flex-basis: 156px;
    width: 156px;
  }
  .slicer-panel {
    padding: 2px 6px 3px;
  }
  .slicer-group {
    width: 108px;
    min-width: 108px;
    max-width: 108px;
  }
  .slicer-group-status {
    width: 120px;
    min-width: 120px;
    max-width: 120px;
  }
  .slicer-group-formno {
    width: 132px;
    min-width: 132px;
    max-width: 132px;
  }
}

/* 实在放不下：操作与筛选才上下换行 */
@media (max-width: 900px) {
  .slicer-panel {
    flex-wrap: wrap;
  }
  .slicer-panel-left,
  .slicer-panel .toolbar-buttons,
  .out-th-schedule-hint,
  .slicer-panel-right {
    flex: 1 1 100%;
    max-width: 100%;
    min-width: 0;
  }
  .slicer-panel-groups {
    flex-wrap: wrap;
  }
}

@media (max-height: 800px) {
  .control-panel {
    margin-top: 0;
  }
  .ledger-card {
    margin-bottom: 2px;
  }
  .slicer-header {
    min-height: 22px;
    padding: 1px 4px;
  }
  .slicer-group-status .slicer-btn {
    font-size: 11px !important;
    min-height: 20px !important;
  }
}
</style>

<style>
/* OutTH 纸金暖调：壳层 */
.out-th-paper-theme.fv-auth-shell-page,
.out-th-paper-theme .fv-auth-shell,
.out-th-paper-theme .fv-auth-shell-body {
  background: #f5f0e6 !important;
}
.out-th-paper-theme .page-header {
  background: #fffdf8;
  border-bottom: 1px solid #e6ddd0;
  box-shadow: none;
  padding: 4px 12px;
  min-height: 0;
  gap: 8px;
  position: relative;
}
.out-th-paper-theme .page-header .title {
  color: #2c2820;
  border-left: 3px solid #b8956a !important;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.02em;
  padding-left: 8px;
  line-height: 1.2;
}
.out-th-paper-theme .page-header .header-leading {
  margin-left: 8px;
  padding-left: 10px;
  border-left-color: #d9cfc0;
}
.out-th-paper-theme .page-header .header-extra {
  position: static;
  flex: 1 1 auto;
  min-width: 0;
  padding: 0;
  overflow: visible;
}
.out-th-header-status-center {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  z-index: 1;
  max-width: min(720px, calc(100vw - 360px));
  pointer-events: none;
}
.out-th-header-status-center > * {
  pointer-events: auto;
}
.out-th-header-guide-btn {
  height: 28px;
  padding: 0 12px;
  border: 1px solid #a67c52;
  border-radius: 8px;
  background: linear-gradient(180deg, #c9a87c 0%, #b8956a 100%);
  color: #fff;
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0.02em;
  cursor: pointer;
  box-shadow: 0 1px 2px rgba(140, 100, 50, 0.25);
  white-space: nowrap;
}
.out-th-header-guide-btn:hover {
  background: linear-gradient(180deg, #d4b48a 0%, #c9a87c 100%);
  color: #fff;
}
.out-th-paper-theme .user-avatar {
  background: linear-gradient(135deg, #b8956a, #c9a87c) !important;
  width: 24px;
  height: 24px;
  font-size: 11px;
}
.out-th-paper-theme .user-name {
  color: #6b6458;
  font-size: 12px;
}
.out-th-paper-theme .user-trigger {
  padding: 2px 6px 2px 2px;
  gap: 6px;
}

.out-th-row-action-popper.el-popper,
.out-th-row-action-popper {
  border: 1px solid #e6ddd0 !important;
  border-radius: 8px !important;
  background: #fffdf8 !important;
  box-shadow: 0 8px 24px rgba(80, 60, 30, 0.12) !important;
  padding: 4px 0 !important;
  overflow: hidden;
}
.out-th-row-action-popper .el-dropdown-menu {
  background: transparent;
  border: none;
  box-shadow: none;
  padding: 0;
}
.out-th-row-action-popper .el-dropdown-menu__item {
  color: #2c2820;
  font-size: 13px;
}
.out-th-row-action-popper .el-dropdown-menu__item:not(.is-disabled):hover,
.out-th-row-action-popper .el-dropdown-menu__item:focus {
  background: rgba(184, 149, 106, 0.14) !important;
  color: #a67c52 !important;
}
.out-th-row-action-popper .el-dropdown-menu__item.is-danger {
  color: #ff4d4f !important;
}
.out-th-row-action-popper .el-dropdown-menu__item.is-danger:hover {
  background: #fff1f0 !important;
  color: #ff4d4f !important;
}
.out-th-detail-drawer .el-drawer__body {
  padding: 16px 16px 12px;
  overflow: auto;
  background: #fffdf8;
}
.form-no-link {
  color: #1677ff;
  cursor: pointer;
  font-weight: 500;
  text-decoration: underline;
  text-underline-offset: 2px;
  letter-spacing: -0.01em;
  margin: 0;
  padding: 0;
  border: none;
  background: transparent;
  font: inherit;
  text-align: left;
}
.form-no-link:hover {
  color: #4096ff;
  text-decoration: underline;
  text-underline-offset: 2px;
}
.form-no-link:disabled {
  cursor: default;
}
.form-no-link.is-empty {
  color: #9a9286;
  cursor: default;
  font-weight: 400;
  text-decoration: none;
}
.form-share-badge {
  display: inline-block;
  margin-left: 6px;
  padding: 0 5px;
  border-radius: 4px;
  background: #eef2ff;
  color: #4338ca;
  font-size: 11px;
  line-height: 18px;
  font-weight: 600;
  text-decoration: none;
  vertical-align: middle;
}
.customs-confirm-flag {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  line-height: 18px;
}
.customs-confirm-flag.is-pending {
  background: #fff7ed;
  color: #c2410c;
}
.customs-confirm-flag.is-confirmed {
  background: #ecfdf5;
  color: #047857;
}

.form-customs-flag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 52px;
  padding: 2px 8px;
  border-radius: 980px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.4;
  border: 1px solid transparent;
  letter-spacing: -0.01em;
}
.form-customs-flag.is-all-yes {
  color: #248a3d;
  background: rgba(52, 199, 89, 0.12);
  border-color: rgba(52, 199, 89, 0.22);
}
.form-customs-flag.is-partial {
  color: #b8956a;
  background: rgba(184, 149, 106, 0.1);
  border-color: rgba(184, 149, 106, 0.2);
}
.form-customs-flag.is-all-no {
  color: #6b6458;
  background: rgba(0, 0, 0, 0.04);
  border-color: rgba(0, 0, 0, 0.06);
}
.form-bound-flag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 52px;
  padding: 2px 8px;
  border-radius: 980px;
  font-size: 12px;
  font-weight: 600;
  color: #6b6458;
  background: rgba(0, 0, 0, 0.04);
  border: 1px solid rgba(0, 0, 0, 0.06);
  letter-spacing: -0.01em;
}
.form-bound-flag.is-on {
  color: #248a3d;
  background: rgba(52, 199, 89, 0.12);
  border-color: rgba(52, 199, 89, 0.22);
}
.form-todo-flag {
  color: #9a9286;
}
.form-todo-flag.is-on {
  color: #b8956a;
  font-weight: 600;
}

/* 表单表：紧急程度 / 重点待办 列内容偏红、适中醒目 */
.urgency-label.is-vivid-red,
.urgency-label.is-vivid-red.urgency-label-high,
.urgency-label.is-vivid-red.urgency-label-medium,
.urgency-label.is-vivid-red.urgency-label-normal {
  background: rgba(220, 68, 68, 0.12) !important;
  color: #d04444 !important;
  font-weight: 600 !important;
}
.form-todo-flag.is-vivid-red,
.form-todo-flag.is-vivid-red.is-on {
  color: #d04444 !important;
  font-weight: 600 !important;
}

/* 仓位 9036：加粗标红 */
.warehouse-alert-9036 {
  color: #dc2626;
  font-weight: 700;
}

.out-th-month-wheel-popper.el-popper {
  padding: 0;
  border-radius: 10px;
  overflow: hidden;
  box-shadow: 0 10px 32px rgba(80, 60, 30, 0.12);
  border: 1px solid #e6ddd0;
  background: #fffdf8;
}
.out-th-month-wheel-popper .month-wheel-panel {
  position: relative;
  width: 220px;
  padding: 8px 0 0;
  background: transparent;
  user-select: none;
}
.out-th-month-wheel-popper .month-wheel-highlight {
  position: absolute;
  left: 8px;
  right: 8px;
  top: 80px;
  height: 36px;
  border-radius: 8px;
  background: rgba(184, 149, 106, 0.1);
  border: 1px solid rgba(184, 149, 106, 0.16);
  pointer-events: none;
  z-index: 0;
}
.out-th-month-wheel-popper .month-wheel-cols {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: 1fr 1fr;
  height: 180px;
  mask-image: linear-gradient(to bottom, transparent 0%, #000 18%, #000 82%, transparent 100%);
  -webkit-mask-image: linear-gradient(to bottom, transparent 0%, #000 18%, #000 82%, transparent 100%);
}
.out-th-month-wheel-popper .month-wheel-col {
  height: 180px;
  overflow-y: auto;
  scroll-snap-type: y mandatory;
  scrollbar-width: none;
}
.out-th-month-wheel-popper .month-wheel-col::-webkit-scrollbar {
  display: none;
}
.out-th-month-wheel-popper .month-wheel-pad {
  height: 72px;
  flex-shrink: 0;
}
.out-th-month-wheel-popper .month-wheel-item {
  height: 36px;
  line-height: 36px;
  text-align: center;
  font-size: 14px;
  color: #9a9286;
  scroll-snap-align: center;
  cursor: pointer;
  letter-spacing: -0.01em;
  transition: color 120ms ease, transform 100ms ease-out;
}
.out-th-month-wheel-popper .month-wheel-item:active {
  transform: scale(0.96);
}
.out-th-month-wheel-popper .month-wheel-item.active {
  color: #b8956a;
  font-weight: 650;
  font-size: 16px;
  letter-spacing: -0.02em;
}
.out-th-month-wheel-popper .month-wheel-actions {
  display: flex;
  border-top: 1px solid rgba(0, 0, 0, 0.08);
}
.out-th-month-wheel-popper .month-wheel-btn {
  flex: 1;
  height: 40px;
  border: none;
  background: transparent;
  font-size: 15px;
  color: #6b6458;
  cursor: pointer;
  letter-spacing: -0.01em;
  transition: background 120ms ease, transform 100ms ease-out;
}
.out-th-month-wheel-popper .month-wheel-btn + .month-wheel-btn {
  border-left: 1px solid rgba(0, 0, 0, 0.08);
}
.out-th-month-wheel-popper .month-wheel-btn.is-primary {
  color: #b8956a;
  font-weight: 650;
}
.out-th-month-wheel-popper .month-wheel-btn:hover {
  background: rgba(0, 0, 0, 0.03);
}
.out-th-month-wheel-popper .month-wheel-btn:active {
  transform: scale(0.98);
}

@media (prefers-reduced-transparency: reduce) {
  .out-th-paper-theme .page-header,
  .out-th-row-action-popper.el-popper,
  .out-th-month-wheel-popper.el-popper {
    backdrop-filter: none;
    -webkit-backdrop-filter: none;
    background: #fff !important;
  }
}

.out-th-status-dialog.el-dialog {
  border-radius: 14px;
  overflow: hidden;
  background: #fffdf8;
  box-shadow: 0 18px 48px rgba(80, 60, 30, 0.14);
}
.out-th-status-dialog .el-dialog__header {
  padding: 16px 20px 10px;
  margin-right: 0;
  border-bottom: 1px solid #efe6d8;
}
.out-th-status-dialog .el-dialog__title {
  font-size: 16px;
  font-weight: 680;
  color: #2c2820;
  letter-spacing: -0.02em;
}
.out-th-status-dialog .el-dialog__headerbtn {
  top: 16px;
  right: 16px;
  width: 28px;
  height: 28px;
}
.out-th-status-dialog .el-dialog__headerbtn .el-dialog__close {
  color: #9a9286;
}
.out-th-status-dialog .el-dialog__headerbtn:hover .el-dialog__close {
  color: #a67c52;
}
.out-th-status-dialog .el-dialog__body {
  padding: 16px 20px 8px;
  background: #fffdf8;
}
.out-th-status-dialog .el-dialog__footer {
  padding: 12px 20px 18px;
  border-top: 1px solid #efe6d8;
  background: #fffcf6;
}
.out-th-status-dialog .el-dialog__footer .el-button--primary {
  --el-button-bg-color: #b8956a;
  --el-button-border-color: #b8956a;
  --el-button-hover-bg-color: #a67c52;
  --el-button-hover-border-color: #a67c52;
  --el-button-active-bg-color: #967047;
  --el-button-active-border-color: #967047;
}

.out-th-form-share-dialog.el-dialog {
  width: 560px !important;
  max-width: calc(100vw - 32px);
}

.out-th-form-share-dialog .el-dialog__body {
  min-height: 160px;
  padding-top: 12px;
  padding-bottom: 16px;
  overflow: visible;
}

.out-th-form-share-dialog .el-dialog__footer {
  display: none;
}

.out-th-form-share-dialog .form-share-body {
  min-height: 120px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.out-th-form-share-dialog .form-share-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.out-th-form-share-dialog .form-share-select {
  flex: 1;
  min-width: 0;
}

.out-th-form-share-dialog .form-share-actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
  padding-top: 1px;
}

.out-th-form-share-select-popper.el-select__popper,
.out-th-form-share-select-popper {
  max-width: 360px;
  max-height: 420px;
  --el-select-dropdown-max-height: 400px;
}

.out-th-form-share-select-popper .el-select-dropdown__wrap {
  max-height: 400px !important;
}

</style>
