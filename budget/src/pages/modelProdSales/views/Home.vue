<template>
  <FileVaultAuthShell
    class="mps-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="机种产销数据表"
    login-title="机种产销登录"
    :show-header="showLocalMpsHeader"
    :show-audit="false"
    :show-permission="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
    @logout="onAuthLogout"
  >
    <div ref="mpsPageRef" class="paper-warm-root mps-page">
      <div class="mps-body">
        <el-alert
          v-if="backendOnline === false"
          type="error"
          :closable="false"
          show-icon
          class="mps-alert"
          title="POI 后端未连接"
          description="请先启动 poi-service，再回来上传或导出。"
        />

        <FeishuUploadGuardBanner :visible="feishuInAppUploadBlocked" />

        <div class="mps-layout">
          <button
            v-if="authenticated"
            type="button"
            class="mps-header-guide-btn mps-page-guide-fab"
            title="逻辑说明"
            @click="openGuide('g-fill')"
          >
            逻辑说明
          </button>
          <aside class="paper-panel mps-flow" aria-label="操作流程">
            <div class="mps-flow-track">
              <div
                v-for="(step, index) in flowSteps"
                :key="step.key"
                class="mps-flow-item"
                :class="{
                  'is-done': step.done,
                  'is-current': step.current,
                  'is-open': activeNavKey === step.key
                }"
              >
                <button
                  type="button"
                  class="mps-flow-node"
                  @click="scrollToModule(step)"
                >
                  <span class="mps-flow-no">{{ index + 1 }}</span>
                  <div class="mps-flow-text">
                    <strong>{{ step.title }}</strong>
                    <span v-if="step.desc">{{ step.desc }}</span>
                  </div>
                </button>
                <span v-if="index < flowSteps.length - 1" class="mps-flow-arrow" aria-hidden="true">↓</span>
              </div>
              <div class="mps-flow-config">
                <button
                  type="button"
                  class="mps-flow-config-btn"
                  title="配置产销厂别代码"
                  @click="openPlantConfig"
                >
                  产销配置
                </button>
              </div>
            </div>
          </aside>

          <div ref="mpsContentRef" class="mps-content">
            <div class="mps-modules" aria-label="产销六步模块">
              <!-- 一、公共数据：半宽 -->
              <section id="mps-mod-public" class="paper-panel mps-panel mps-module mps-module--half">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('public')"
                    >
                      <h2 class="mps-panel-title">一、公共数据</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      title="查看本步表头"
                      @click="openStepHeaders('public')"
                    >
                      表头
                    </button>
                  </div>
                </div>
                <input
                  ref="publicInputRef"
                  class="mps-hidden-input"
                  type="file"
                  accept=".xlsx,.xls,.xlsm"
                  :disabled="feishuInAppUploadBlocked"
                  @change="onPublicFilePicked"
                >
                <div class="mps-table-block">
                  <el-table
                    border
                    v-loading="publicUploading"
                    class="paper-table"
                    size="small"
                    :max-height="120"
                    :data="publicRows"
                    empty-text="暂无公共坑位"
                  >
                    <el-table-column label="操作" width="340" align="left">
                      <template #default="{ row }">
                        <div class="mps-row-ops">
                          <button
                            type="button"
                            class="paper-btn paper-btn--primary mps-row-btn"
                            :disabled="!authenticated || publicUploading || backendOnline === false || feishuInAppUploadBlocked"
                            :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : undefined"
                            @click="pickPublicSlot(row)"
                          >
                            上传
                          </button>
                          <button
                            type="button"
                            class="paper-btn paper-btn--ghost mps-row-btn"
                            :disabled="!authenticated || backendOnline === false"
                            @click="downloadPublicTemplate(row)"
                          >
                            下载模板
                          </button>
                          <button
                            v-if="row.file_id"
                            type="button"
                            class="paper-btn paper-btn--soft mps-row-btn"
                            @click="downloadMetaFile(row)"
                          >
                            下载
                          </button>
                          <button
                            v-if="showExcelPreview && row.file_id"
                            type="button"
                            class="paper-btn paper-btn--ghost mps-row-btn"
                            title="用表格打开查看"
                            @click="openExcelPreview(row)"
                          >
                            Excel
                          </button>
                          <button
                            v-if="row.file_id"
                            type="button"
                            class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                            :disabled="!authenticated || backendOnline === false"
                            @click="deleteUploadedMeta(row, 'public')"
                          >
                            删除
                          </button>
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column prop="upload_time" label="上传时间" width="156" show-overflow-tooltip>
                      <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
                    </el-table-column>
                    <el-table-column prop="uploader_username" label="上传人" width="90" show-overflow-tooltip>
                      <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
                    </el-table-column>
                    <el-table-column prop="slot_no" label="坑位" width="88" align="center" />
                    <el-table-column prop="sheet_name" label="Sheet" width="140" show-overflow-tooltip />
                    <el-table-column label="状态" width="72" align="center">
                      <template #default="{ row }">
                        <span :class="row.filled ? 'mps-status-on' : 'mps-status-off'">
                          {{ row.filled ? '已上传' : '空' }}
                        </span>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </section>

              <!-- 二、项目信息区：半宽，按钮上下 + 说明 -->
              <section id="mps-mod-master" class="paper-panel mps-panel mps-module mps-module--half mps-panel--master">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('master')"
                    >
                      <h2 class="mps-panel-title">二、项目信息区</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      title="查看本步表头"
                      @click="openStepHeaders('master')"
                    >
                      表头
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      :disabled="!authenticated || backendOnline === false"
                      :title="masterRows.length ? `共 ${masterRows.length} 条历史` : '记录'"
                      @click="openMasterHistoryDrawer"
                    >
                      记录
                    </button>
                  </div>
                </div>
                <input
                  ref="masterInputRef"
                  class="mps-hidden-input"
                  type="file"
                  accept=".xlsx,.xls,.xlsm"
                  :disabled="feishuInAppUploadBlocked"
                  @change="onMasterFilePicked"
                >
                <div class="mps-action-list">
                  <div class="mps-action-row">
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-head-btn"
                      :disabled="!authenticated || backendOnline === false"
                      @click="downloadMasterTemplate"
                    >
                      下载空模板
                    </button>
                  </div>
                  <div class="mps-action-row">
                    <button
                      type="button"
                      class="paper-btn paper-btn--primary mps-head-btn"
                      :disabled="!authenticated || masterUploading || backendOnline === false || feishuInAppUploadBlocked"
                      :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : undefined"
                      @click="pickMasterFile"
                    >
                      {{ masterUploading ? '上传中...' : '上传项目信息' }}
                    </button>
                  </div>
                </div>
              </section>

              <!-- 三、生成产销表：仿照项目信息 -->
              <section id="mps-mod-export" class="paper-panel mps-panel mps-module mps-module--half mps-panel--generate">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('export')"
                    >
                      <h2 class="mps-panel-title">三、生成产销表</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      title="查看本步表头"
                      @click="openStepHeaders('export')"
                    >
                      表头
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      :disabled="!authenticated || backendOnline === false"
                      :title="historyRows.length ? `共 ${historyRows.length} 条生成记录` : '记录'"
                      @click="openExportHistoryDrawer"
                    >
                      记录
                    </button>
                  </div>
                </div>
                <div class="mps-action-list">
                  <div class="mps-action-row">
                    <button
                      type="button"
                      class="paper-btn paper-btn--primary mps-head-btn"
                      :disabled="!canExport"
                      @click="exportFinal('formula')"
                    >
                      {{ exportBusyLabel('formula') }}
                    </button>
                  </div>
                  <div class="mps-action-row">
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-head-btn"
                      :disabled="!canExport"
                      @click="exportFinal('data')"
                    >
                      {{ exportBusyLabel('data') }}
                    </button>
                  </div>
                </div>
                <div v-if="exporting || integratingPeriod" class="mps-progress">
                  {{ exportProgressText }} · 已用时
                  <span class="mps-progress-sec">{{ exportElapsedSec }}</span>
                  秒
                </div>
              </section>

              <!-- 四、产销表存储：月在上，左右两区，表格拘束宽 -->
              <section id="mps-mod-output" class="paper-panel mps-panel mps-module mps-module--output mps-module--full">
                <div class="mps-panel-head mps-panel-head--stack">
                  <div class="mps-title-tools mps-title-tools--wide mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('output')"
                    >
                      <h2 class="mps-panel-title">四、产销表存储</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      title="查看本步表头"
                      @click="openStepHeaders('output')"
                    >
                      表头
                    </button>
                  </div>
                  <div class="mps-module-toolbar">
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-head-btn"
                      :disabled="!authenticated || panelOutputRefreshing || backendOnline === false"
                      @click="refreshPanelOutput"
                    >
                      {{ panelOutputRefreshing ? '刷新中...' : '刷新' }}
                    </button>
                    <div class="mps-period-slot paper-input">
                      <el-date-picker
                        v-model="collectPeriod"
                        type="month"
                        value-format="YYYY-MM"
                        format="YYYY年M月"
                        placeholder="选择月版本"
                        :clearable="false"
                        :disabled="!authenticated || backendOnline === false"
                        class="mps-period-picker"
                        @change="onCollectPeriodChange"
                      />
                    </div>
                  </div>
                </div>

                <div class="mps-stack mps-stack--output-split">
                  <div class="mps-output-block">
                    <div class="mps-panel-head mps-panel-head--compact">
                      <div class="mps-title-tools">
                        <h3 class="mps-panel-subtitle">直接生成区</h3>
                      </div>
                    </div>
                    <div class="paper-result mps-result mps-history">
                      <div v-if="outputHistoryRows.length" class="paper-result-bar">
                        <span class="mps-history-count">{{ outputHistoryRows.length }} 条</span>
                      </div>
                      <div class="mps-result-body mps-result-body--flush">
                        <div class="mps-table-block mps-table-block--tight">
                          <el-table
                            border
                            v-loading="historyLoading || panelOutputRefreshing"
                            class="paper-table mps-history-table"
                            size="small"
                            :max-height="140"
                            :data="pagedHistoryRows"
                            :row-class-name="historyRowClassName"
                            empty-text="暂无生成记录"
                          >
                            <el-table-column label="操作" :width="272" class-name="mps-col-ops" align="left">
                              <template #default="{ row }">
                                <div class="mps-row-ops">
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--primary mps-row-btn"
                                    :disabled="!canConfirmRow(row)"
                                    :title="confirmRowTitle(row)"
                                    @click="doConfirmRow(row)"
                                  >
                                    {{ confirmingFileId === row.file_id ? '确认中...' : '确认' }}
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--soft mps-row-btn"
                                    :disabled="isRunningHistoryRow(row)"
                                    :title="isRunningHistoryRow(row) ? '生成中，完成后可下载' : '下载'"
                                    @click="downloadMetaFile(row)"
                                  >
                                    下载
                                  </button>
                                  <button
                                    v-if="showExcelPreview"
                                    type="button"
                                    class="paper-btn paper-btn--ghost mps-row-btn"
                                    :disabled="isRunningHistoryRow(row) || !row.file_id"
                                    :title="isRunningHistoryRow(row) ? '生成中，完成后可修改' : '在表格里修改，保存到手改产销表'"
                                    @click="openExcelPreview(row, { edit: true })"
                                  >
                                    Excel
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--soft mps-row-btn"
                                    :disabled="!authenticated || backendOnline === false || finalRollingId === row.file_id || isRunningHistoryRow(row)"
                                    title="滚动生成下月并写入对应月列表"
                                    @click="rollFinalNextMonth(row)"
                                  >
                                    {{ finalRollingId === row.file_id || isRunningHistoryRow(row) ? '生成中...' : '生成下月' }}
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                                    :disabled="!canDeleteConfirmedSourceRow(row)"
                                    :title="deleteConfirmedSourceTitle(row)"
                                    @click="deleteUploadedMeta(row, 'history')"
                                  >
                                    删除
                                  </button>
                                </div>
                              </template>
                            </el-table-column>
                            <el-table-column prop="upload_time" label="生成时间" width="148" show-overflow-tooltip>
                              <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
                            </el-table-column>
                            <el-table-column prop="uploader_username" label="生成人" width="80" show-overflow-tooltip>
                              <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
                            </el-table-column>
                            <el-table-column prop="mode_label" label="类型" width="96" align="center">
                              <template #default="{ row }">
                                <span
                                  class="mps-type-chip"
                                  :class="historyTypeChipClass(row)"
                                >{{ historyTypeLabel(row) }}</span>
                              </template>
                            </el-table-column>
                            <el-table-column prop="file_name" label="文件" width="140" show-overflow-tooltip>
                              <template #default="{ row }">
                                <div class="mps-file-cell">
                                  <span class="mps-file-cell-name">{{ row.file_name || '—' }}</span>
                                  <span v-if="isRunningHistoryRow(row)" class="mps-file-cell-tag mps-file-cell-tag--running">生成中</span>
                                  <span v-else-if="isLatestHistoryRow(row)" class="mps-file-cell-tag">最近</span>
                                </div>
                              </template>
                            </el-table-column>
                          </el-table>
                          <div class="mps-table-pager">
                            <el-pagination
                              v-model:current-page="historyTablePage"
                              v-model:page-size="historyTablePageSize"
                              :page-sizes="MPS_TABLE_PAGE_SIZES"
                              :total="outputHistoryRows.length"
                              layout="total, sizes, prev, pager, next"
                              small
                              background
                            />
                          </div>
                        </div>
                      </div>
                    </div>
                  </div>

                  <div class="mps-output-block mps-output-block--optional">
                    <div class="mps-panel-head mps-panel-head--compact">
                      <div class="mps-title-tools">
                        <h3 class="mps-panel-subtitle">手改产销表</h3>
                        <span class="mps-optional-badge">可选</span>
                      </div>
                      <div class="mps-actions">
                        <button
                          type="button"
                          class="paper-btn paper-btn--ghost mps-head-btn"
                          :disabled="!authenticated || rollupUploading || backendOnline === false || !collectPeriod || feishuInAppUploadBlocked"
                          :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : undefined"
                          @click="pickRollupEditedFile"
                        >
                          {{ rollupUploading ? '上传中...' : '上传手改' }}
                        </button>
                        <input
                          ref="rollupEditedInputRef"
                          type="file"
                          accept=".xlsx,.xlsm,.xls"
                          class="mps-hidden-input"
                          :disabled="!authenticated || rollupUploading || backendOnline === false || !collectPeriod || feishuInAppUploadBlocked"
                          @change="onRollupEditedUpload"
                        >
                      </div>
                    </div>
                    <div class="paper-result mps-result mps-history">
                      <div v-if="editedSourceRows.length" class="paper-result-bar">
                        <span class="mps-history-count">{{ editedSourceRows.length }} 条</span>
                      </div>
                      <div class="mps-result-body mps-result-body--flush">
                        <div class="mps-table-block mps-table-block--tight">
                          <el-table
                            border
                            v-loading="rollupUploading || panelOutputRefreshing"
                            class="paper-table mps-history-table"
                            size="small"
                            :max-height="140"
                            :data="editedSourceRows"
                            empty-text="可选手改后回传"
                          >
                            <el-table-column label="操作" :width="272" class-name="mps-col-ops" align="left">
                              <template #default="{ row }">
                                <div class="mps-row-ops">
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--primary mps-row-btn"
                                    :disabled="!canConfirmRow(row)"
                                    :title="confirmRowTitle(row)"
                                    @click="doConfirmRow(row)"
                                  >
                                    {{ confirmingFileId === row.file_id ? '确认中...' : '确认' }}
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--soft mps-row-btn"
                                    :disabled="isRunningHistoryRow(row)"
                                    :title="isRunningHistoryRow(row) ? '生成中，完成后可下载' : '下载'"
                                    @click="downloadMetaFile(row)"
                                  >
                                    下载
                                  </button>
                                  <button
                                    v-if="showExcelPreview"
                                    type="button"
                                    class="paper-btn paper-btn--ghost mps-row-btn"
                                    :disabled="isRunningHistoryRow(row) || !row.file_id"
                                    :title="isRunningHistoryRow(row) ? '生成中，完成后可修改' : '在表格里修改，保存到手改产销表'"
                                    @click="openExcelPreview(row, { edit: true })"
                                  >
                                    Excel
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--soft mps-row-btn"
                                    :disabled="!authenticated || backendOnline === false || finalRollingId === row.file_id || isRunningHistoryRow(row)"
                                    title="滚动生成下月并写入对应月列表"
                                    @click="rollFinalNextMonth(row)"
                                  >
                                    {{ finalRollingId === row.file_id || isRunningHistoryRow(row) ? '生成中...' : '生成下月' }}
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                                    :disabled="!canDeleteConfirmedSourceRow(row) || isRunningHistoryRow(row)"
                                    :title="deleteConfirmedSourceTitle(row)"
                                    @click="deleteUploadedMeta(row, 'edited')"
                                  >
                                    删除
                                  </button>
                                </div>
                              </template>
                            </el-table-column>
                            <el-table-column prop="upload_time" label="上传时间" width="148" show-overflow-tooltip>
                              <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
                            </el-table-column>
                            <el-table-column prop="uploader_username" label="上传人" width="80" show-overflow-tooltip />
                            <el-table-column prop="file_name" label="文件" width="140" show-overflow-tooltip />
                          </el-table>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </section>

              <!-- 五、确认产销表：布局不变，说明精简 -->
              <section id="mps-mod-confirm" class="paper-panel mps-panel mps-module mps-module--half">
                <div class="mps-panel-head mps-panel-head--stack">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('confirm')"
                    >
                      <h2 class="mps-panel-title">五、确认产销表</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      title="查看本步表头"
                      @click="openStepHeaders('confirm')"
                    >
                      表头
                    </button>
                  </div>
                  <div class="mps-module-toolbar">
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-head-btn"
                      :disabled="!authenticated || panelConfirmRefreshing || backendOnline === false"
                      @click="refreshPanelConfirm"
                    >
                      {{ panelConfirmRefreshing ? '刷新中...' : '刷新' }}
                    </button>
                    <div class="mps-period-slot paper-input">
                      <el-date-picker
                        v-model="collectPeriod"
                        type="month"
                        value-format="YYYY-MM"
                        format="YYYY年M月"
                        placeholder="选择月版本"
                        :clearable="false"
                        :disabled="!authenticated || backendOnline === false || confirming"
                        class="mps-period-picker"
                        @change="onCollectPeriodChange"
                      />
                    </div>
                  </div>
                </div>
                <div class="paper-result mps-result mps-history">
                  <div v-if="myConfirmedMeta?.confirmed" class="paper-result-bar">
                    <span class="mps-history-count">
                      本人：{{ myConfirmedMeta.file_name || '—' }}
                    </span>
                  </div>
                  <div class="mps-result-body mps-result-body--flush">
                    <div class="mps-table-block">
                      <el-table
                        border
                        v-loading="panelConfirmRefreshing"
                        class="paper-table mps-history-table"
                        size="small"
                        :max-height="150"
                        :data="confirmedTableRows"
                        empty-text="暂无已确认表"
                      >
                        <el-table-column label="操作" width="240" align="left">
                          <template #default="{ row }">
                            <div class="mps-row-ops">
                              <button
                                v-if="isOwnUploadRow(row)"
                                type="button"
                                class="paper-btn paper-btn--ghost mps-row-btn"
                                :disabled="!canUnconfirmRow(row)"
                                @click="doUnconfirmRow(row)"
                              >
                                {{ unconfirmingFileId === row.file_id ? '取消中...' : '取消确认' }}
                              </button>
                              <button
                                type="button"
                                class="paper-btn paper-btn--soft mps-row-btn"
                                @click="downloadMetaFile(row)"
                              >
                                下载
                              </button>
                              <button
                                v-if="showExcelPreview"
                                type="button"
                                class="paper-btn paper-btn--ghost mps-row-btn"
                                :disabled="!row.file_id"
                                title="用表格打开查看"
                                @click="openExcelPreview(row)"
                              >
                                Excel
                              </button>
                            </div>
                          </template>
                        </el-table-column>
                        <el-table-column prop="upload_time" label="确认时间" width="168" show-overflow-tooltip>
                          <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
                        </el-table-column>
                        <el-table-column prop="uploader_username" label="确认人" width="100" show-overflow-tooltip />
                        <el-table-column prop="file_name" label="文件" width="200" show-overflow-tooltip />
                      </el-table>
                    </div>
                  </div>
                </div>
              </section>

              <!-- 六、产销汇总：月在上，按钮上下 + 说明 -->
              <section id="mps-mod-rollup" class="paper-panel mps-panel mps-module mps-module--half">
                <div class="mps-panel-head mps-panel-head--stack">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('rollup')"
                    >
                      <h2 class="mps-panel-title">六、产销汇总</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      title="查看本步表头"
                      @click="openStepHeaders('rollup')"
                    >
                      表头
                    </button>
                  </div>
                  <div class="mps-module-toolbar">
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-head-btn"
                      :disabled="!authenticated || panelRollupRefreshing || backendOnline === false"
                      @click="refreshPanelRollup"
                    >
                      {{ panelRollupRefreshing ? '刷新中...' : '刷新' }}
                    </button>
                    <div class="mps-period-slot paper-input">
                      <el-date-picker
                        v-model="collectPeriod"
                        type="month"
                        value-format="YYYY-MM"
                        format="YYYY年M月"
                        placeholder="选择月版本"
                        :clearable="false"
                        :disabled="!authenticated || backendOnline === false || rollupping"
                        class="mps-period-picker"
                        @change="onCollectPeriodChange"
                      />
                    </div>
                  </div>
                </div>

                <div v-if="mpsIsPageManager" class="mps-action-list">
                  <div class="mps-action-row">
                    <button
                      type="button"
                      class="paper-btn paper-btn--primary mps-head-btn"
                      :disabled="!canRollup"
                      @click="openRollupDialog('formula')"
                    >
                      {{ rollupping && rollupDialogMode === 'formula' ? '汇总中...' : '汇总（带公式）' }}
                    </button>
                  </div>
                  <div class="mps-action-row">
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-head-btn"
                      :disabled="!canRollup"
                      @click="openRollupDialog('data')"
                    >
                      {{ rollupping && rollupDialogMode === 'data' ? '汇总中...' : '汇总（纯数据）' }}
                    </button>
                  </div>
                </div>
                <p v-else class="mps-action-hint mps-action-hint--solo">
                  普通用户可查看终表历史；产销汇总由管理用户执行。
                </p>

                <div v-if="rollupping" class="mps-progress">
                  正在{{ rollupDialogMode === 'data' ? '汇总（纯数据）' : '汇总（带公式）' }} · 已用时
                  <span class="mps-progress-sec">{{ rollupElapsedSec }}</span>
                  秒
                </div>
                <div class="paper-result mps-result mps-history">
                  <div class="paper-result-bar">
                    <span>终表历史</span>
                    <span v-if="rollupHistoryRows.length" class="mps-history-count">{{ rollupHistoryRows.length }} 条</span>
                  </div>
                  <div class="mps-result-body mps-result-body--flush">
                    <div class="mps-table-block">
                      <el-table
                        border
                        v-loading="rollupHistoryLoading || panelRollupRefreshing"
                        class="paper-table mps-history-table"
                        size="small"
                        :max-height="160"
                        :data="pagedRollupHistoryRows"
                        :row-class-name="historyRowClassName"
                        empty-text="暂无终表"
                      >
                        <el-table-column label="操作" width="188" align="left">
                          <template #default="{ row }">
                            <div class="mps-row-ops mps-row-ops--links">
                              <button
                                type="button"
                                class="paper-link"
                                :disabled="isRunningHistoryRow(row)"
                                :title="isRunningHistoryRow(row) ? '生成中，完成后可下载' : '下载'"
                                @click="downloadMetaFile(row)"
                              >下载</button>
                              <button
                                v-if="showExcelPreview"
                                type="button"
                                class="paper-link"
                                :disabled="isRunningHistoryRow(row) || !row.file_id"
                                :title="isRunningHistoryRow(row) ? '生成中，完成后可查看' : '用表格打开查看'"
                                @click="openExcelPreview(row)"
                              >Excel</button>
                              <button
                                type="button"
                                class="paper-link mps-link-danger"
                                :disabled="!canDeleteRollupHistoryRow(row)"
                                :title="canDeleteRollupHistoryRow(row) ? '删除' : '只能删除本人生成的终表'"
                                @click="deleteUploadedMeta(row, 'rollup')"
                              >
                                删除
                              </button>
                            </div>
                          </template>
                        </el-table-column>
                        <el-table-column prop="upload_time" label="生成时间" width="176" show-overflow-tooltip>
                          <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
                        </el-table-column>
                        <el-table-column prop="mode_label" label="类型" width="140" align="center" show-overflow-tooltip>
                          <template #default="{ row }">
                            <span
                              class="mps-type-chip"
                              :class="historyTypeChipClass(row)"
                            >{{ historyTypeLabel(row) }}</span>
                          </template>
                        </el-table-column>
                        <el-table-column prop="uploader_username" label="生成人" width="120" show-overflow-tooltip>
                          <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
                        </el-table-column>
                        <el-table-column prop="file_name" label="文件" width="220" show-overflow-tooltip>
                          <template #default="{ row }">
                            <div class="mps-file-cell">
                              <span class="mps-file-cell-name">{{ row.file_name || '—' }}</span>
                              <span v-if="isRunningHistoryRow(row)" class="mps-file-cell-tag mps-file-cell-tag--running">生成中</span>
                            </div>
                          </template>
                        </el-table-column>
                      </el-table>
                      <div class="mps-table-pager">
                        <el-pagination
                          v-model:current-page="rollupTablePage"
                          v-model:page-size="rollupTablePageSize"
                          :page-sizes="MPS_TABLE_PAGE_SIZES"
                          :total="rollupHistoryRows.length"
                          layout="total, sizes, prev, pager, next"
                          small
                          background
                        />
                      </div>
                    </div>
                  </div>
                </div>
              </section>
            </div>
          </div>
        </div>
      </div>

      <el-drawer
        v-model="flowDrawerVisible"
        class="mps-flow-drawer"
        modal-class="mps-flow-drawer-modal"
        direction="rtl"
        size="52%"
        :title="activeFlowStep?.drawerTitle || '流程说明'"
        append-to-body
        destroy-on-close
        :z-index="MPS_DRAWER_Z"
      >
        <div v-if="activeFlowStep" class="mps-drawer-body paper-input">
          <p class="mps-drawer-lead">{{ activeFlowStep.drawerLead }}</p>
          <button
            type="button"
            class="mps-guide-inline"
            @click="openGuide(activeFlowStep.guideSection || 'g-fill')"
          >
            新标签页打开说明书 →
          </button>

          <!-- 步骤 1：公共坑位明细表 -->
          <template v-if="activeFlowKey === 'public'">
            <p class="mps-drawer-note">
              上传文件内<strong>必须</strong>有名为 <code>PCS_DP_DETAIL</code> 的 Sheet（名称中包含亦可）；
              缺少时会弹窗重点提示，并列出当前文件里的 Sheet 名。可先「下载模板」再填。
            </p>
            <div class="mps-drawer-section-title">公共坑位明细</div>
            <el-table border
              v-loading="publicUploading"
              class="paper-table mps-drawer-table"
              size="small"
              height="360"
              :data="publicRows"
              empty-text="暂无公共坑位"
            >
              <el-table-column label="操作" width="376" align="left">
                <template #default="{ row }">
                  <div class="mps-row-ops">
                    <button
                      type="button"
                      class="paper-btn paper-btn--primary mps-row-btn"
                      :disabled="!authenticated || publicUploading || backendOnline === false || feishuInAppUploadBlocked"
                      :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : undefined"
                      @click="pickPublicSlot(row)"
                    >
                      上传
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn"
                      :disabled="!authenticated || backendOnline === false"
                      @click="downloadPublicTemplate(row)"
                    >
                      下载模板
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-row-btn"
                      :disabled="!row.file_id"
                      @click="downloadMetaFile(row)"
                    >
                      下载
                    </button>
                    <button
                      v-if="showExcelPreview"
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn"
                      :disabled="!row.file_id"
                      title="用表格打开查看"
                      @click="openExcelPreview(row)"
                    >
                      Excel
                    </button>
                    <button
                      v-if="row.file_id"
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                      :disabled="!authenticated || backendOnline === false"
                      @click="deleteUploadedMeta(row, 'public')"
                    >
                      删除
                    </button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="上传时间" width="176" show-overflow-tooltip>
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="uploader_username" label="上传人" width="110" show-overflow-tooltip>
                <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
              </el-table-column>
              <el-table-column prop="slot_no" label="坑位" width="88" align="center" />
              <el-table-column prop="sheet_name" label="Sheet" min-width="160" show-overflow-tooltip />
              <el-table-column prop="label" label="坑位说明" min-width="140" show-overflow-tooltip>
                <template #default="{ row }">{{ row.label || row.sheet_name || '—' }}</template>
              </el-table-column>
              <el-table-column label="状态" width="96" align="center">
                <template #default="{ row }">
                  <span :class="row.filled ? 'mps-status-on' : 'mps-status-off'">
                    {{ row.filled ? '已上传' : '空' }}
                  </span>
                </template>
              </el-table-column>
              <el-table-column prop="file_name" label="当前文件名" min-width="200" show-overflow-tooltip>
                <template #default="{ row }">{{ row.file_name || '—' }}</template>
              </el-table-column>
              <el-table-column prop="file_id" label="文件 ID" width="100" align="center">
                <template #default="{ row }">{{ row.file_id || '—' }}</template>
              </el-table-column>
              <el-table-column label="模板表头" min-width="240" show-overflow-tooltip>
                <template #default="{ row }">
                  {{ publicSlotHeaderText(row.sheet_name) }}
                </template>
              </el-table-column>
            </el-table>
          </template>

          <!-- 步骤 2：项目信息工具 + 历史表 -->
          <template v-else-if="activeFlowKey === 'master'">
            <p class="mps-drawer-note">
              上传成功后弹出月版本 → 生成并下载「产销填写」模板 → 在 Excel 填周/月数量。
              下方为历史上传：可对单份再生成、下载源文件或删除。
            </p>
            <div class="mps-drawer-section-title">项目信息工具</div>
            <div class="mps-drawer-actions mps-drawer-actions--row">
              <button
                type="button"
                class="paper-btn paper-btn--ghost"
                :disabled="!authenticated || backendOnline === false"
                @click="downloadMasterTemplate"
              >
                下载空模板
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--soft"
                :disabled="!authenticated || backendOnline === false || !masterRows.length"
                @click="openAggregateMasterDateTemplate"
              >
                生成汇总版产销模板
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--ghost"
                :disabled="!authenticated || backendOnline === false"
                @click="openEmptyMasterDateTemplate"
              >
                仅生成空表头
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--primary"
                :disabled="!authenticated || masterUploading || backendOnline === false || feishuInAppUploadBlocked"
                :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : undefined"
                @click="pickMasterFile"
              >
                {{ masterUploading ? '上传中...' : '上传项目信息' }}
              </button>
            </div>
            <el-table
              border
              v-loading="masterUploading"
              class="paper-table mps-drawer-table"
              size="small"
              :height="drawerTableHeight"
              :data="masterRows"
              empty-text="暂无项目信息上传记录"
            >
              <el-table-column label="操作" width="436" align="left">
                <template #default="{ row }">
                  <div class="mps-row-ops">
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-row-btn"
                      :disabled="!authenticated || backendOnline === false"
                      @click="downloadMasterDateTemplate(row)"
                    >
                      生成产销数据模板
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn"
                      @click="downloadMetaFile(row)"
                    >
                      下载源文件
                    </button>
                    <button
                      v-if="showExcelPreview"
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn"
                      :disabled="!row.file_id"
                      title="用表格打开查看"
                      @click="openExcelPreview(row)"
                    >
                      Excel
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                      :disabled="!authenticated || backendOnline === false"
                      @click="deleteUploadedMeta(row, 'master')"
                    >
                      删除
                    </button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="上传时间" width="176" show-overflow-tooltip>
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="uploader_username" label="上传人" width="110" show-overflow-tooltip />
              <el-table-column prop="file_name" label="文件名" min-width="220" show-overflow-tooltip />
              <el-table-column prop="file_id" label="文件 ID" width="100" align="center">
                <template #default="{ row }">{{ row.file_id || '—' }}</template>
              </el-table-column>
            </el-table>
          </template>

          <div v-else-if="activeFlowKey === 'export' || activeFlowKey === 'collect'" class="mps-drawer-export">
            <div class="mps-drawer-actions mps-drawer-actions--row">
              <button
                type="button"
                class="paper-btn paper-btn--primary"
                :disabled="!canExport"
                @click="exportFinal('formula')"
              >
                {{ exportBusyLabel('formula') }}
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--ghost"
                :disabled="!canExport"
                @click="exportFinal('data')"
              >
                {{ exportBusyLabel('data') }}
              </button>
            </div>
            <div class="mps-drawer-section-title">中间集成历史</div>
            <el-table
              border
              class="paper-table mps-drawer-table"
              size="small"
              :height="drawerTableHeight"
              :data="allBundlesSorted"
              empty-text="暂无中间集成历史"
            >
              <el-table-column label="操作" width="224" align="left">
                <template #default="{ row }">
                  <div class="mps-row-ops">
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-row-btn"
                      :disabled="!authenticated || backendOnline === false"
                      @click="downloadMetaFile(row)"
                    >
                      下载
                    </button>
                    <button
                      v-if="showExcelPreview"
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn"
                      :disabled="!row.file_id"
                      title="用表格打开查看"
                      @click="openExcelPreview(row)"
                    >
                      Excel
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                      :disabled="!authenticated || backendOnline === false"
                      @click="deleteUploadedMeta(row, 'bundle')"
                    >
                      删除
                    </button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="月版本" width="120" show-overflow-tooltip>
                <template #default="{ row }">{{ periodLabelOf(row.period || row.sheet_name) }}</template>
              </el-table-column>
              <el-table-column prop="upload_time" label="生成时间" width="176" show-overflow-tooltip>
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="file_name" label="文件" min-width="200" show-overflow-tooltip />
              <el-table-column label="套数" width="88" align="center">
                <template #default="{ row }">{{ row.set_count != null ? row.set_count : '—' }}</template>
              </el-table-column>
              <el-table-column label="上传份数" width="96" align="center">
                <template #default="{ row }">{{ row.source_file_count != null ? row.source_file_count : '—' }}</template>
              </el-table-column>
            </el-table>
          </div>

          <div v-else-if="activeFlowKey === 'output'" class="mps-drawer-export">
            <p class="mps-drawer-note">
              本区按<strong>目标月</strong>过滤列表；生成成功后会自动切到对应月。
              「生成下月」会写入下一月列表并切换目标月；系统汇总请选与本区相同的目标月。
            </p>
            <div class="mps-drawer-section-title">本步怎么做</div>
            <ol class="mps-drawer-ol">
              <li>在页面顶栏选好目标月（与下方系统汇总同月）。</li>
              <li><strong>直接生成区</strong>：查看本月公式版 / 数据版；可确认、下载、生成下月（入库到下一月）；已确认源不可删。</li>
              <li><strong>手改产销表</strong>（可选）：下载后修改，再「上传手改」。行内亦可「确认」。</li>
              <li>点「确认」后进入第五步；已确认源须先取消确认才能删除或换表。</li>
            </ol>
            <div class="mps-drawer-actions mps-drawer-actions--row">
              <el-date-picker
                v-model="collectPeriod"
                type="month"
                value-format="YYYY-MM"
                format="YYYY年M月"
                placeholder="目标月"
                :clearable="false"
                class="mps-period-picker"
                teleported
                @change="onCollectPeriodChange"
              />
              <button
                type="button"
                class="paper-btn paper-btn--ghost"
                :disabled="!authenticated || panelOutputRefreshing || backendOnline === false"
                @click="refreshPanelOutput"
              >
                {{ panelOutputRefreshing ? '刷新中...' : '刷新产出' }}
              </button>
            </div>
            <div class="mps-drawer-section-title">本月速览</div>
            <div class="mps-drawer-stats">
              <span>直接生成 {{ outputHistoryRows.length }} 条</span>
              <span>手改 {{ editedSourceRows.length }} 条</span>
            </div>
          </div>

          <div v-else-if="activeFlowKey === 'rollup'" class="mps-drawer-export">
            <p class="mps-drawer-note">
              {{ mpsIsPageManager
                ? '选同月 → 汇总（带公式 / 纯数据）→ 勾选已确认表并调序 → 确认生成终表。默认推荐带公式。'
                : '普通用户可查看终表历史；产销汇总由管理用户执行。' }}
            </p>
            <div class="mps-drawer-actions mps-drawer-actions--row">
              <el-date-picker
                v-model="collectPeriod"
                type="month"
                value-format="YYYY-MM"
                format="YYYY年M月"
                placeholder="目标月"
                :clearable="false"
                class="mps-period-picker"
                teleported
                @change="onCollectPeriodChange"
              />
              <template v-if="mpsIsPageManager">
                <button
                  type="button"
                  class="paper-btn paper-btn--primary"
                  :disabled="!canRollup"
                  @click="openRollupDialog('formula')"
                >
                  {{ rollupping && rollupDialogMode === 'formula' ? '汇总中...' : '汇总（带公式）' }}
                </button>
                <button
                  type="button"
                  class="paper-btn paper-btn--soft"
                  :disabled="!canRollup"
                  @click="openRollupDialog('data')"
                >
                  {{ rollupping && rollupDialogMode === 'data' ? '汇总中...' : '汇总（纯数据）' }}
                </button>
              </template>
            </div>
          </div>
        </div>
      </el-drawer>

      <el-drawer
        v-model="masterHistoryVisible"
        class="mps-flow-drawer"
        modal-class="mps-flow-drawer-modal"
        direction="rtl"
        size="56%"
        title="项目信息 · 历史上传"
        append-to-body
        destroy-on-close
        :z-index="MPS_DRAWER_Z"
      >
        <div class="mps-drawer-body paper-input">
          <p class="mps-drawer-lead">
            已上传项目信息列表：可对单份再生成「产销填写」模板，或合并全部生成汇总版；下载源文件保留原名。
          </p>
          <div class="mps-drawer-actions mps-drawer-actions--row">
            <button
              type="button"
              class="paper-btn paper-btn--soft"
              :disabled="!authenticated || backendOnline === false || !masterRows.length"
              @click="openAggregateMasterDateTemplate"
            >
              生成汇总版产销模板
            </button>
            <button
              type="button"
              class="paper-btn paper-btn--ghost"
              :disabled="!authenticated || backendOnline === false"
              @click="openEmptyMasterDateTemplate"
            >
              仅生成空表头
            </button>
          </div>
          <el-table border
            v-loading="masterUploading"
            class="paper-table mps-drawer-table"
            size="small"
            :height="drawerTableHeight"
            :data="masterRows"
            empty-text="暂无项目信息上传记录"
          >
            <el-table-column label="操作" width="436" align="left">
              <template #default="{ row }">
                <div class="mps-row-ops">
                  <button
                    type="button"
                    class="paper-btn paper-btn--soft mps-row-btn"
                    :disabled="!authenticated || backendOnline === false"
                    @click="downloadMasterDateTemplate(row)"
                  >
                    生成产销数据模板
                  </button>
                  <button
                    type="button"
                    class="paper-btn paper-btn--ghost mps-row-btn"
                    @click="downloadMetaFile(row)"
                  >
                    下载源文件
                  </button>
                  <button
                    v-if="showExcelPreview"
                    type="button"
                    class="paper-btn paper-btn--ghost mps-row-btn"
                    :disabled="!row.file_id"
                    title="用表格打开查看"
                    @click="openExcelPreview(row)"
                  >
                    Excel
                  </button>
                  <button
                    type="button"
                    class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                    :disabled="!authenticated || backendOnline === false"
                    @click="deleteUploadedMeta(row, 'master')"
                  >
                    删除
                  </button>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="upload_time" label="上传时间" width="176" show-overflow-tooltip>
              <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
            </el-table-column>
            <el-table-column prop="uploader_username" label="上传人" width="110" show-overflow-tooltip />
            <el-table-column prop="file_name" label="文件名" min-width="220" show-overflow-tooltip />
            <el-table-column prop="file_id" label="文件 ID" width="100" align="center">
              <template #default="{ row }">{{ row.file_id || '—' }}</template>
            </el-table-column>
          </el-table>
        </div>
      </el-drawer>

      <el-drawer
        v-model="exportHistoryVisible"
        class="mps-flow-drawer"
        modal-class="mps-flow-drawer-modal"
        direction="rtl"
        size="56%"
        title="生成产销表 · 记录"
        append-to-body
        destroy-on-close
        :z-index="MPS_DRAWER_Z"
      >
        <div class="mps-drawer-body paper-input">
          <p class="mps-drawer-lead">
            已生成的产销表，含各月的公式版和数据版。可下载；已确认的来源须先取消确认才能删除。
          </p>
          <el-table
            border
            v-loading="historyLoading"
            class="paper-table mps-drawer-table"
            size="small"
            :height="drawerTableHeight"
            :data="exportHistoryRows"
            :row-class-name="historyRowClassName"
            empty-text="暂无生成记录"
          >
            <el-table-column label="操作" width="224" align="left">
              <template #default="{ row }">
                <div class="mps-row-ops">
                  <button
                    type="button"
                    class="paper-btn paper-btn--soft mps-row-btn"
                    :disabled="isRunningHistoryRow(row)"
                    :title="isRunningHistoryRow(row) ? '生成中，完成后可下载' : '下载'"
                    @click="downloadMetaFile(row)"
                  >
                    下载
                  </button>
                  <button
                    v-if="showExcelPreview"
                    type="button"
                    class="paper-btn paper-btn--ghost mps-row-btn"
                    :disabled="isRunningHistoryRow(row) || !row.file_id"
                    :title="isRunningHistoryRow(row) ? '生成中，完成后可查看' : '用表格打开查看'"
                    @click="openExcelPreview(row)"
                  >
                    Excel
                  </button>
                  <button
                    type="button"
                    class="paper-btn paper-btn--ghost mps-row-btn mps-row-btn--danger"
                    :disabled="!canDeleteConfirmedSourceRow(row) || isRunningHistoryRow(row)"
                    :title="deleteConfirmedSourceTitle(row)"
                    @click="deleteUploadedMeta(row, 'history')"
                  >
                    删除
                  </button>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="upload_time" label="生成时间" width="176" show-overflow-tooltip>
              <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
            </el-table-column>
            <el-table-column label="月版本" width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ periodLabelOf(row.period || row.sheet_name) }}</template>
            </el-table-column>
            <el-table-column prop="mode_label" label="类型" width="120" align="center">
              <template #default="{ row }">
                <span class="mps-type-chip" :class="historyTypeChipClass(row)">{{ historyTypeLabel(row) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="uploader_username" label="生成人" width="110" show-overflow-tooltip>
              <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
            </el-table-column>
            <el-table-column prop="file_name" label="文件名" min-width="220" show-overflow-tooltip />
            <el-table-column prop="file_id" label="文件 ID" width="100" align="center">
              <template #default="{ row }">{{ row.file_id || '—' }}</template>
            </el-table-column>
          </el-table>
        </div>
      </el-drawer>

      <el-dialog
        v-model="stepHeadersVisible"
        :title="stepHeadersDialogTitle"
        width="92%"
        top="8vh"
        append-to-body
        destroy-on-close
        class="mps-headers-dialog"
        :z-index="MPS_DIALOG_Z"
      >
        <div class="mps-headers-toolbar">
          <p v-if="stepHeadersDialogNote" class="mps-drawer-lead" style="margin: 0">
            {{ stepHeadersDialogNote }}
          </p>
          <div class="mps-headers-toolbar-right">
            <el-date-picker
              v-if="stepHeadersNeedsPeriod"
              v-model="stepHeadersPeriod"
              type="month"
              value-format="YYYY-MM"
              format="YYYY年M月"
              placeholder="月版本"
              :clearable="false"
              class="mps-period-picker"
              @change="reloadStepHeaders"
            />
            <span class="mps-headers-count">共 {{ stepHeadersColCount }} 列</span>
            <button
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="stepHeadersLoading || stepHeadersSaving || !stepHeadersDirtyCount"
              @click="saveStepHeaders"
            >
              {{ stepHeadersSaving ? '保存中…' : (stepHeadersDirtyCount ? `保存(${stepHeadersDirtyCount})` : '保存') }}
            </button>
          </div>
        </div>
        <div v-if="stepHeadersLoading" class="mps-drawer-lead">加载表头配置中…</div>
        <div v-else-if="stepHeadersError" class="mps-drawer-lead" style="color:#c45656">
          {{ stepHeadersError }}
        </div>
        <template v-else>
          <div
            v-for="(table, idx) in stepHeadersTables"
            :key="idx"
            class="mps-headers-section"
          >
            <div v-if="table.name" class="mps-headers-section-title">{{ table.name }}</div>
            <div class="mps-headers-table-wrap">
              <table class="mps-headers-table">
                <thead>
                  <tr>
                    <th class="mps-headers-row-label">列</th>
                    <th v-for="(cell, i) in table.cells" :key="'c' + i">{{ cell.col }}</th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <td class="mps-headers-row-label">第几列</td>
                    <td v-for="(cell, i) in table.cells" :key="'no' + i" class="mps-headers-colno">
                      {{ cell.col_no }}
                    </td>
                  </tr>
                  <tr>
                    <td class="mps-headers-row-label">表头</td>
                    <td v-for="(cell, i) in table.cells" :key="'n' + i" class="mps-headers-name-cell">
                      <input
                        v-if="cell._edit && cell.name_editable !== false"
                        class="mps-headers-name-input"
                        type="text"
                        :value="cell.name"
                        @change="onStepHeaderName(cell, $event.target.value)"
                      />
                      <span v-else>{{ cell.name }}</span>
                    </td>
                  </tr>
                  <tr>
                    <td class="mps-headers-row-label">分行/合并</td>
                    <td
                      v-for="(cell, i) in table.cells"
                      :key="'m' + i"
                      :class="cell.row_mode === '合并' ? 'is-merge' : 'is-split'"
                    >
                      <select
                        v-if="cell._edit"
                        class="mps-headers-select"
                        :value="cell.row_mode"
                        @change="onStepHeaderRowMode(cell, $event.target.value)"
                      >
                        <option value="分行">分行</option>
                        <option value="合并">合并</option>
                      </select>
                      <span v-else>{{ cell.row_mode }}</span>
                    </td>
                  </tr>
                  <tr>
                    <td class="mps-headers-row-label">显示/隐藏</td>
                    <td
                      v-for="(cell, i) in table.cells"
                      :key="'v' + i"
                      :class="cell.is_hidden ? 'is-hidden-col' : 'is-visible-col'"
                    >
                      <select
                        v-if="cell._edit"
                        class="mps-headers-select"
                        :value="cell.is_hidden ? '隐藏' : '显示'"
                        @change="onStepHeaderVisibility(cell, $event.target.value)"
                      >
                        <option value="显示">显示</option>
                        <option value="隐藏">隐藏</option>
                      </select>
                      <span v-else>{{ cell.is_hidden ? '隐藏' : '显示' }}</span>
                    </td>
                  </tr>
                  <tr>
                    <td class="mps-headers-row-label">组合</td>
                    <td
                      v-for="(cell, i) in table.cells"
                      :key="'g' + i"
                      class="mps-headers-group"
                    >{{ cell.group_label }}</td>
                  </tr>
                  <tr
                    v-for="(srow, sri) in (table._sampleRows || [])"
                    :key="'sr' + sri"
                    class="mps-headers-sample-row"
                  >
                    <td class="mps-headers-row-label">
                      <template v-if="sri === 0">
                        示例数据<span v-if="(table._sampleRows || []).length > 1">（1套{{ table._sampleRows.length }}行）</span>
                        <div v-if="table.sample_set && table.sample_set.note" class="mps-headers-sample-note">{{ table.sample_set.note }}</div>
                      </template>
                    </td>
                    <template v-for="(cell, sci) in table.cells" :key="'s' + sri + '-' + sci">
                      <td
                        v-if="!table._sampleRowSpan || table._sampleRowSpan[sci] <= 1 || sri === 0"
                        :rowspan="(table._sampleRowSpan && table._sampleRowSpan[sci]) || 1"
                        class="mps-headers-sample"
                        :class="(cell.row_mode === '合并' && (table._sampleRows || []).length > 1) ? 'is-sample-merge' : 'is-sample-split'"
                      >{{ srow[sci] || '—' }}</td>
                    </template>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </template>
      </el-dialog>

      <el-dialog
        v-model="genTemplateVisible"
        :title="genTemplateDialogTitle"
        width="440px"
        append-to-body
        destroy-on-close
        class="mps-gen-dialog"
        modal-class="mps-gen-dialog-modal"
        :z-index="MPS_DIALOG_Z"
        @closed="onGenTemplateDialogClosed"
      >
        <p class="mps-drawer-lead" style="margin-bottom: 12px">
          {{ genTemplateDialogLead }}
        </p>
        <div class="mps-gen-fields paper-input">
          <div class="mps-toolbar" style="justify-content: flex-start; margin-bottom: 10px">
            <span class="mps-field-label">月版本</span>
            <el-date-picker
              v-model="genTemplatePeriod"
              type="month"
              value-format="YYYY-MM"
              format="YYYY年M月"
              placeholder="选择月版本"
              :clearable="false"
              teleported
              popper-class="mps-period-picker-popper"
              class="mps-period-picker"
            />
          </div>
          <div
            v-if="!genTemplateAggregate && !genTemplateAfterUpload && genTemplateMode === 'empty'"
            class="mps-toolbar"
            style="justify-content: flex-start"
          >
            <span class="mps-field-label">说明</span>
            <span class="mps-tool-hint" style="margin: 0">仅生成表头，不含项目信息行。</span>
          </div>
        </div>
        <template #footer>
          <div class="mps-dialog-footer">
            <button type="button" class="paper-btn paper-btn--ghost" :disabled="genTemplateLoading" @click="genTemplateVisible = false">
              {{ genTemplateAfterUpload ? '稍后生成' : '取消' }}
            </button>
            <button
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="!genTemplatePeriod || genTemplateLoading"
              @click="confirmGenerateTemplate"
            >
              {{ genTemplateLoading ? '生成中...' : '生成并下载' }}
            </button>
          </div>
        </template>
      </el-dialog>

      <el-dialog
        v-model="exportFileDialogVisible"
        :title="exportFileDialogTitle"
        width="640px"
        append-to-body
        destroy-on-close
        @closed="onGenExportDialogClosed"
        class="mps-gen-dialog"
        modal-class="mps-gen-dialog-modal"
        :z-index="MPS_DIALOG_Z"
      >
        <p class="mps-dialog-lead">
          选目标月，上传产销填写 Excel，确认后写入「直接生成区」。
        </p>
        <FeishuUploadGuardBanner
          :visible="feishuInAppUploadBlocked"
          compact
          upload-target="mine"
        />
        <div
          v-if="genDialogTip"
          class="mps-dialog-tip"
          :class="'is-' + genDialogTipType"
          role="alert"
        >{{ genDialogTip }}</div>
        <div
          v-if="lastUploadIssues.length"
          class="mps-header-issues mps-header-issues--dialog"
          role="alert"
        >
          <div class="mps-header-issues-head">
            <strong>表头不对</strong>
            <button type="button" class="mps-header-issues-close" aria-label="关闭提示" @click="clearUploadIssues()">
              ×
            </button>
          </div>
          <ul>
            <li v-for="(issue, idx) in lastUploadIssues" :key="idx">{{ issue }}</li>
          </ul>
        </div>
        <div class="mps-gen-fields paper-input">
          <div class="mps-toolbar mps-gen-field-row">
            <span class="mps-field-label">目标月</span>
            <el-date-picker
              v-model="genDialogPeriod"
              type="month"
              value-format="YYYY-MM"
              format="YYYY年M月"
              placeholder="选择月版本"
              :clearable="false"
              :disabled="mineUploading || exporting"
              teleported
              popper-class="mps-period-picker-popper"
              class="mps-period-picker"
              @change="onGenDialogPeriodChange"
            />
          </div>
          <div class="mps-toolbar mps-gen-field-row">
            <span class="mps-field-label">产销填写</span>
            <button
              type="button"
              class="paper-btn paper-btn--ghost"
              :disabled="mineUploading || exporting || feishuInAppUploadBlocked"
              :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : undefined"
              @click="pickGenDialogFile"
            >
              选择 Excel
            </button>
            <span class="mps-file-name">{{ genDialogFileName || '未选择文件' }}</span>
            <input
              ref="genDialogInputRef"
              class="mps-hidden-input"
              type="file"
              accept=".xlsx,.xls,.xlsm"
              :disabled="feishuInAppUploadBlocked"
              @change="onGenDialogFilePicked"
            >
          </div>
        </div>
        <template #footer>
          <div class="mps-dialog-footer">
            <button
              type="button"
              class="paper-btn paper-btn--ghost"
              :disabled="mineUploading || exporting"
              @click="closeExportFileDialog(false)"
            >
              取消
            </button>
            <button
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="!canConfirmGenExport"
              @click="confirmGenExport()"
            >
              {{ genExportConfirmLabel }}
            </button>
          </div>
        </template>
      </el-dialog>

      <el-dialog
        v-model="mineHistoryVisible"
        :title="mineHistoryTitle"
        width="760px"
        append-to-body
        destroy-on-close
        class="mps-gen-dialog"
        modal-class="mps-gen-dialog-modal"
        :z-index="MPS_DIALOG_Z"
      >
        <el-table border
          v-loading="mineHistoryLoading"
          class="paper-table"
          size="small"
          max-height="420"
          :data="mineHistoryRows"
          empty-text="暂无覆盖前版本（尚未对该记录执行过覆盖）"
        >
          <el-table-column label="操作" width="276" align="left">
            <template #default="{ row }">
              <div class="mps-row-ops">
                <button type="button" class="paper-btn paper-btn--soft mps-row-btn" @click="downloadMetaFile(row)">下载</button>
                <button
                  v-if="showExcelPreview"
                  type="button"
                  class="paper-btn paper-btn--ghost mps-row-btn"
                  :disabled="!row.file_id"
                  title="用表格打开查看"
                  @click="openExcelPreview(row)"
                >
                  Excel
                </button>
                <button
                  type="button"
                  class="paper-btn paper-btn--ghost mps-row-btn"
                  :disabled="!authenticated || backendOnline === false || mineRollingId === row.file_id"
                  title="按该历史版本滚动生成下月 Excel（个人数据区仍仅下载）"
                  @click="rollPersonalNextMonth(row)"
                >
                  {{ mineRollingId === row.file_id ? '生成中...' : '生成下月' }}
                </button>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="月版本" width="120" show-overflow-tooltip>
            <template #default="{ row }">{{ periodLabelOf(row.period || row.sheet_name) }}</template>
          </el-table-column>
          <el-table-column prop="upload_time" label="上传时间" width="176" show-overflow-tooltip>
            <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
          </el-table-column>
          <el-table-column prop="uploader_username" label="上传人" width="110" show-overflow-tooltip />
          <el-table-column prop="file_name" label="文件名" min-width="220" show-overflow-tooltip />
        </el-table>
        <template #footer>
          <div class="mps-dialog-footer">
            <button type="button" class="paper-btn paper-btn--primary" @click="mineHistoryVisible = false">关闭</button>
          </div>
        </template>
      </el-dialog>

      <el-dialog
        v-model="rollupDialogVisible"
        :title="(rollupDialogMode === 'data' ? '汇总（纯数据）' : '汇总（带公式）') + ' · 选择产销表'"
        width="980px"
        append-to-body
        destroy-on-close
        :z-index="MPS_DIALOG_Z"
        class="mps-gen-dialog mps-rollup-dialog"
        @closed="onRollupDialogClosed"
      >
        <div
          v-if="rollupDialogTip"
          class="mps-dialog-tip"
          :class="'is-' + rollupDialogTipType"
          role="alert"
        >{{ rollupDialogTip }}</div>
        <div class="mps-rollup-split">
          <section class="mps-rollup-pane mps-rollup-pane--full">
            <div class="mps-rollup-pane-head">
              <strong>已确认产销表</strong>
              <div class="mps-select-files-tools">
                <button type="button" class="paper-link" @click="toggleRollupSide('confirmed', true)">全选</button>
                <button type="button" class="paper-link" @click="toggleRollupSide('confirmed', false)">清空</button>
                <span class="mps-select-files-count">
                  已选 {{ rollupSelectedCountOf(rollupConfirmedSourceRows) }} / {{ rollupConfirmedSourceRows.length }}
                </span>
              </div>
            </div>
            <el-table
              border
              class="paper-table"
              size="small"
              max-height="320"
              :data="rollupConfirmedSourceRows"
              empty-text="本月暂无已确认表，请先在第五步确认"
            >
              <el-table-column label="选择" width="56" align="center">
                <template #default="{ row }">
                  <el-checkbox
                    :model-value="rollupSelectedFileIds.includes(row.file_id)"
                    @change="checked => toggleRollupSource(row.file_id, checked)"
                  />
                </template>
              </el-table-column>
              <el-table-column label="顺序" width="56" align="center">
                <template #default="{ row }">
                  <span class="mps-rollup-ord">{{ rollupOrderIndexOf(row.file_id) }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="确认时间" width="148" show-overflow-tooltip>
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="uploader_username" label="确认人" width="88" show-overflow-tooltip />
              <el-table-column prop="file_name" label="文件名" min-width="160" show-overflow-tooltip />
            </el-table>
          </section>
        </div>
        <div class="mps-rollup-order">
          <div class="mps-rollup-order-head">
            <strong>合并顺序</strong>
            <button
              type="button"
              class="paper-link"
              :disabled="!rollupSelectedFileIds.length"
              @click="resetRollupOrderDefault"
            >
              恢复默认
            </button>
          </div>
          <el-table
            border
            class="paper-table"
            size="small"
            max-height="200"
            :data="rollupOrderedSelectedRows"
            empty-text="请先勾选要合并的表"
          >
            <el-table-column label="顺序" width="64" align="center">
              <template #default="{ $index }">{{ $index + 1 }}</template>
            </el-table-column>
            <el-table-column label="来源" width="88" show-overflow-tooltip>
              <template #default="{ row }">
                {{ row.source_type === 'confirmed' ? '已确认' : (row.source_label || '—') }}
              </template>
            </el-table-column>
            <el-table-column prop="upload_time" label="时间" width="148" show-overflow-tooltip>
              <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
            </el-table-column>
            <el-table-column prop="uploader_username" label="上传人" width="88" show-overflow-tooltip />
            <el-table-column prop="file_name" label="文件名" min-width="160" show-overflow-tooltip />
            <el-table-column label="调整" width="120" align="center">
              <template #default="{ row, $index }">
                <div class="mps-row-ops mps-row-ops--links">
                  <button
                    type="button"
                    class="paper-link"
                    :disabled="$index === 0"
                    @click="moveRollupOrder(row.file_id, -1)"
                  >上移</button>
                  <button
                    type="button"
                    class="paper-link"
                    :disabled="$index >= rollupSelectedFileIds.length - 1"
                    @click="moveRollupOrder(row.file_id, 1)"
                  >下移</button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <template #footer>
          <div class="mps-dialog-footer">
            <span class="mps-select-files-count mps-rollup-total">
              合计已选 {{ rollupSelectedFileIds.length }}
            </span>
            <button type="button" class="paper-btn paper-btn--ghost" @click="rollupDialogVisible = false">取消</button>
            <button
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="!rollupSelectedFileIds.length || rollupping"
              @click="confirmRollup"
            >
              {{ rollupping
                ? '汇总中...'
                : (rollupDialogMode === 'data' ? '确认汇总（纯数据）' : '确认汇总（带公式）') }}
            </button>
          </div>
        </template>
      </el-dialog>

      <OpsGuideDialog
        v-model="guideVisible"
        :section="guideSection"
      />

      <el-dialog
        v-model="plantConfigVisible"
        title="产销配置"
        width="520px"
        append-to-body
        destroy-on-close
        :z-index="MPS_DIALOG_Z"
        class="mps-gen-dialog mps-plant-config-dialog"
        @closed="onPlantConfigClosed"
      >
        <p class="mps-dialog-lead">
          配置厂别（可用数字或中文名，如 1000、深圳厂）。后续模板、生成、上传均按此列表校验；勿含括号与 Excel 非法字符；5001 公共坑位不可配。
        </p>
        <el-alert
          v-if="!mpsIsPageManager"
          type="info"
          :closable="false"
          show-icon
          class="mps-dialog-tip is-info"
          title="当前为只读：仅 PC 管理 / 超级管理员可保存。"
        />
        <div v-loading="plantConfigLoading" class="mps-plant-config-body">
          <div
            v-for="(code, idx) in plantConfigCodes"
            :key="'plant-' + idx"
            class="mps-plant-config-row"
          >
            <span class="mps-plant-config-idx">{{ idx + 1 }}</span>
            <el-input
              v-model="plantConfigCodes[idx]"
              placeholder="厂别，如 1000 或 深圳厂"
              maxlength="31"
              :disabled="!mpsIsPageManager || plantConfigSaving"
            />
            <template v-if="mpsIsPageManager">
              <button
                type="button"
                class="paper-btn paper-btn--ghost mps-plant-config-move"
                :disabled="plantConfigSaving || idx === 0"
                title="上移"
                @click="movePlantConfigRow(idx, -1)"
              >
                上移
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--ghost mps-plant-config-move"
                :disabled="plantConfigSaving || idx >= plantConfigCodes.length - 1"
                title="下移"
                @click="movePlantConfigRow(idx, 1)"
              >
                下移
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--ghost mps-plant-config-del"
                :disabled="plantConfigSaving || plantConfigCodes.length <= 1"
                title="删除"
                @click="removePlantConfigRow(idx)"
              >
                删除
              </button>
            </template>
          </div>
          <button
            v-if="mpsIsPageManager"
            type="button"
            class="paper-btn paper-btn--soft mps-plant-config-add"
            :disabled="plantConfigSaving"
            @click="addPlantConfigRow"
          >
            添加工厂
          </button>
        </div>
        <template #footer>
          <div class="mps-dialog-footer">
            <button type="button" class="paper-btn paper-btn--ghost" @click="plantConfigVisible = false">
              关闭
            </button>
            <button
              v-if="mpsIsPageManager"
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="plantConfigSaving || plantConfigLoading"
              @click="savePlantConfig"
            >
              {{ plantConfigSaving ? '保存中...' : '保存' }}
            </button>
          </div>
        </template>
      </el-dialog>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  FileVaultAuthShell,
  isEmbedInParentFrame,
  OUT_TH_PARENT_SHELL_MSG,
  FV_REQUEST_PARENT_AUTH_MSG,
  FV_AUTH_ALIGNED_EVENT
} from '@fileVaultAuth'
import OpsGuideDialog from '../components/OpsGuideDialog.vue'
import FeishuUploadGuardBanner from '../components/FeishuUploadGuardBanner.vue'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  MPS_UPLOAD_TARGETS,
  clearMpsUploadTargetFromUrl,
  isFeishuInAppBrowser,
  readMpsUploadTargetFromUrl
} from '../../../utils/feishuInAppBrowser'
import {
  checkPoiServiceHealth,
  deleteModelProdSalesFile,
  downloadModelProdSalesFile,
  downloadModelProdSalesMasterDateTemplate,
  downloadModelProdSalesMasterTemplate,
  downloadModelProdSalesPublicTemplate,
  exportModelProdSalesFinal,
  getModelProdSalesIntegrateHistory,
  getModelProdSalesRollupHistory,
  getModelProdSalesRollupSources,
  getModelProdSalesConfirmedMe,
  getModelProdSalesPageManagerMe,
  confirmModelProdSales,
  unconfirmModelProdSales,
  getModelProdSalesMasterList,
  getModelProdSalesMineList,
  getModelProdSalesMineOverwriteHistory,
  getModelProdSalesPageRevision,
  getModelProdSalesPeriodOverview,
  getModelProdSalesPersonalBundles,
  getModelProdSalesPublicSheets,
  getModelProdSalesHeaderMeta,
  saveModelProdSalesHeaderMeta,
  getModelProdSalesPlantConfig,
  saveModelProdSalesPlantConfig,
  integrateModelProdSalesPeriod,
  rollupModelProdSales,
  uploadModelProdSalesRollupSource,
  uploadModelProdSalesMaster,
  uploadModelProdSalesMine,
  uploadModelProdSalesPublic,
  rollModelProdSalesMineNextMonth,
  rollModelProdSalesFinalNextMonth
} from '../api/poi'

/** 抽屉默认层；弹窗/确认框必须更高，否则会被抽屉遮住 */
const MPS_DRAWER_Z = 2000
const MPS_DIALOG_Z = 3400
const MPS_MSGBOX_Z = 3800
/** tip 须高于弹窗(3400)/确认框(3800)/月份选择(4200)，否则会被挡住或看起来「层级乱」 */
const MPS_TIP_Z = 4500

function buildDefaultYears() {
  const year = new Date().getFullYear()
  return [year, year + 1]
}

function buildYearOptions() {
  const base = new Date().getFullYear()
  const list = []
  for (let year = base - 3; year <= base + 6; year++) {
    list.push(year)
  }
  return list
}

function currentPeriodValue() {
  const d = new Date()
  const pad = n => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}`
}

function periodLabelOf(period) {
  const m = String(period || '').match(/^(\d{4})-(\d{1,2})$/)
  if (!m) return period || '—'
  return `${Number(m[1])}年${Number(m[2])}月版本`
}

function bundleNameOf(period) {
  const m = String(period || '').match(/^(\d{4})-(\d{1,2})$/)
  if (!m) return '月集成'
  return `${Number(m[2])}月集成`
}

/** 上传时间展示到秒：2026-07-22 13:27:55 */
function formatUploadTime(value) {
  if (value == null || value === '') return '—'
  const raw = String(value).trim()
  const m = raw.match(/^(\d{4}-\d{2}-\d{2})[T\s](\d{2}:\d{2}:\d{2})/)
  if (m) return `${m[1]} ${m[2]}`
  const d = new Date(raw)
  if (Number.isNaN(d.getTime())) return raw
  const pad = n => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

const MASTER_HEADER_LABELS = [
  '部门', '速率', '量产PC', '项目号', 'RD/智禾 PC',
  'SM/MM', '平台', '大机种', '机种-DP/MRP', '客户', '配置',
  '上月未开工单', 'WIP(换算成模块产出)',
  'Module 库存', 'VIM库存', '未清销售PO', 'Total良率', 'PIC版本'
]

const PUBLIC_SLOT_HEADERS = {
  PCS_DP_DETAIL: [
    '业务分类', '厂区', '客户', '国别', '系列', '机种',
    '光源类型', '模块类型', '项目号', '项目描述', '版本', '状态',
    '应用场景', '备注'
  ]
}

const masterHeaderText = MASTER_HEADER_LABELS.join('、')

function publicSlotHeaderText(sheetName) {
  const key = String(sheetName || '').trim()
  const headers = PUBLIC_SLOT_HEADERS[key]
  return headers ? headers.join('、') : '—'
}

const stepHeadersVisible = ref(false)
const stepHeadersKey = ref('')
const stepHeadersPeriod = ref(currentPeriodValue())
const stepHeadersLoading = ref(false)
const stepHeadersSaving = ref(false)
const stepHeadersError = ref('')
const stepHeadersMeta = ref(null)
const stepHeadersEdits = ref({})
const stepHeadersDialogTitle = computed(() => stepHeadersMeta.value?.title || '表头')
const stepHeadersDialogNote = computed(() => stepHeadersMeta.value?.note || '')
const stepHeadersNeedsPeriod = computed(() => !!stepHeadersMeta.value?.needs_period)
const stepHeadersTables = computed(() => stepHeadersMeta.value?.tables || [])
const stepHeadersColCount = computed(() => Number(stepHeadersMeta.value?.col_count || 0))
const stepHeadersDirtyCount = computed(() => Object.keys(stepHeadersEdits.value || {}).length)

/** 同一 config_id 展开出的多列只保留首格可编辑，避免上百个重复 select */
function markHeaderEditCells(table) {
  const cells = table?.cells
  if (!Array.isArray(cells)) return
  const seen = new Set()
  for (const cell of cells) {
    const id = cell?.config_id
    const key = id == null ? `i:${cell.index}` : String(id)
    if (seen.has(key)) {
      cell._edit = false
    } else {
      seen.add(key)
      cell._edit = true
    }
  }
}

function buildSampleRowsCached(table) {
  if (!table) return []
  const cells = table.cells || []
  const set = table.sample_set || {}
  const cats = Array.isArray(set.categories) ? set.categories : []
  const values = Array.isArray(set.values) ? set.values : []
  const backendRows = Array.isArray(set.rows) ? set.rows : []
  const rowCount = cats.length > 0 ? cats.length : Math.max(1, backendRows.length || 1)
  const rows = []
  for (let ri = 0; ri < rowCount; ri++) {
    const row = []
    for (let ci = 0; ci < cells.length; ci++) {
      const cell = cells[ci] || {}
      const name = cell.name || ''
      const isCat = name === '类别' || name === '业务分类'
      if (isCat) {
        row.push(cats[ri] || (backendRows[ri] && backendRows[ri][ci]) || '—')
      } else if (cell.row_mode === '合并') {
        row.push((backendRows[0] && backendRows[0][ci]) || values[ci] || cell.sample || '—')
      } else if (backendRows[ri] && backendRows[ri][ci] != null && backendRows[ri][ci] !== '') {
        row.push(backendRows[ri][ci])
      } else {
        row.push(values[ci] || cell.sample || '—')
      }
    }
    rows.push(row)
  }
  return rows
}

function buildSampleRowSpanCached(table, sampleRows) {
  const cells = table?.cells || []
  const n = sampleRows?.length || 0
  return cells.map((cell) => {
    if (!cell || n <= 1) return 1
    if (cell.name === '类别' || cell.name === '业务分类') return 1
    return cell.row_mode === '合并' ? n : 1
  })
}

function recomputeStepHeaderGroups() {
  const tables = stepHeadersMeta.value?.tables
  if (!Array.isArray(tables)) return
  for (const table of tables) {
    const cells = table?.cells
    if (!Array.isArray(cells)) continue
    let groupNo = 0
    let prevHidden = null
    for (const cell of cells) {
      const hidden = !!cell.is_hidden
      if (prevHidden === null || hidden !== prevHidden) {
        groupNo += 1
        prevHidden = hidden
      }
      const vis = hidden ? '隐藏' : '显示'
      cell.visibility = vis
      cell.group_no = groupNo
      cell.group_label = `组合${groupNo}(${vis})`
    }
    markHeaderEditCells(table)
    const sampleRows = buildSampleRowsCached(table)
    table._sampleRows = sampleRows
    table._sampleRowSpan = buildSampleRowSpanCached(table, sampleRows)
  }
}

function patchStepHeaderCells(configId, patch) {
  if (configId == null) return
  const tables = stepHeadersMeta.value?.tables
  if (!Array.isArray(tables)) return
  for (const table of tables) {
    const cells = table?.cells
    if (!Array.isArray(cells)) continue
    for (const cell of cells) {
      if (cell.config_id === configId) {
        Object.assign(cell, patch)
      }
    }
  }
  recomputeStepHeaderGroups()
}

function markStepHeaderEdit(configId, fields) {
  if (configId == null) return
  const key = String(configId)
  const cur = { ...(stepHeadersEdits.value[key] || {}), id: configId, ...fields }
  stepHeadersEdits.value = { ...stepHeadersEdits.value, [key]: cur }
}

function onStepHeaderName(cell, raw) {
  if (!cell || cell.config_id == null) return
  if (cell.name_editable === false) return
  const name = String(raw == null ? '' : raw).trim()
  if (!name) {
    ElMessage.warning('表头名不能为空')
    return
  }
  if (name === cell.name) return
  patchStepHeaderCells(cell.config_id, { name })
  markStepHeaderEdit(cell.config_id, { header_name: name })
}

function onStepHeaderRowMode(cell, mode) {
  if (!cell || cell.config_id == null) return
  const rowMode = mode === '合并' ? '合并' : '分行'
  patchStepHeaderCells(cell.config_id, { row_mode: rowMode })
  markStepHeaderEdit(cell.config_id, { row_mode: rowMode })
}

function onStepHeaderVisibility(cell, value) {
  if (!cell || cell.config_id == null) return
  const hidden = value === '隐藏'
  patchStepHeaderCells(cell.config_id, {
    is_hidden: hidden,
    visibility: hidden ? '隐藏' : '显示'
  })
  markStepHeaderEdit(cell.config_id, { is_hidden: hidden })
}

async function reloadStepHeaders() {
  const key = stepHeadersKey.value
  if (!key) return
  stepHeadersLoading.value = true
  stepHeadersError.value = ''
  try {
    const needPeriod = ['export', 'output', 'confirm', 'rollup'].includes(key)
    const res = await getModelProdSalesHeaderMeta(
      key,
      needPeriod ? stepHeadersPeriod.value : null
    )
    const data = res?.data
    if (!data || !Array.isArray(data.tables)) {
      throw new Error(res?.message || '表头配置为空，请先执行 sql/model_prod_sales_header.sql')
    }
    stepHeadersEdits.value = {}
    stepHeadersMeta.value = data
    recomputeStepHeaderGroups()
  } catch (e) {
    stepHeadersMeta.value = null
    stepHeadersEdits.value = {}
    stepHeadersError.value = e?.message || String(e)
  } finally {
    stepHeadersLoading.value = false
  }
}

async function saveStepHeaders() {
  const edits = Object.values(stepHeadersEdits.value || {})
  if (!edits.length) return
  stepHeadersSaving.value = true
  try {
    const res = await saveModelProdSalesHeaderMeta(edits)
    if (res?.code !== undefined && res.code !== 0 && res.code !== 200) {
      throw new Error(res?.message || '保存失败')
    }
    ElMessage.success(res?.message || '表头配置已保存')
    stepHeadersEdits.value = {}
    await reloadStepHeaders()
  } catch (e) {
    ElMessage.error(e?.message || String(e))
  } finally {
    stepHeadersSaving.value = false
  }
}

async function openStepHeaders(key) {
  if (!key) return
  stepHeadersKey.value = key
  stepHeadersPeriod.value = collectPeriod.value || genTemplatePeriod.value || currentPeriodValue()
  stepHeadersMeta.value = null
  stepHeadersEdits.value = {}
  stepHeadersVisible.value = true
  await reloadStepHeaders()
}

const plantConfigVisible = ref(false)
const plantConfigLoading = ref(false)
const plantConfigSaving = ref(false)
const plantConfigCodes = ref([])

async function openPlantConfig() {
  plantConfigVisible.value = true
  plantConfigLoading.value = true
  plantConfigCodes.value = []
  try {
    const res = await getModelProdSalesPlantConfig()
    const data = res?.data
    const codes = Array.isArray(data?.plantCodes) ? data.plantCodes : []
    plantConfigCodes.value = codes.length ? codes.map((c) => String(c)) : ['']
  } catch (e) {
    ElMessage.error(e?.message || String(e))
    plantConfigCodes.value = ['']
  } finally {
    plantConfigLoading.value = false
  }
}

function onPlantConfigClosed() {
  plantConfigCodes.value = []
}

function addPlantConfigRow() {
  plantConfigCodes.value = [...plantConfigCodes.value, '']
}

function removePlantConfigRow(idx) {
  if (plantConfigCodes.value.length <= 1) return
  const next = plantConfigCodes.value.slice()
  next.splice(idx, 1)
  plantConfigCodes.value = next
}

function movePlantConfigRow(idx, delta) {
  const next = plantConfigCodes.value.slice()
  const to = idx + delta
  if (to < 0 || to >= next.length) return
  const tmp = next[idx]
  next[idx] = next[to]
  next[to] = tmp
  plantConfigCodes.value = next
}

async function savePlantConfig() {
  if (!mpsIsPageManager.value) {
    ElMessage.warning('仅管理用户可保存产销配置')
    return
  }
  const codes = plantConfigCodes.value
    .map((c) => String(c == null ? '' : c).trim())
    .filter(Boolean)
  if (!codes.length) {
    ElMessage.warning('至少配置一个厂别代码')
    return
  }
  plantConfigSaving.value = true
  try {
    const res = await saveModelProdSalesPlantConfig(codes)
    const code = res?.code
    const ok = code === undefined || code === 0 || code === 200 || code === '0' || code === '200'
    if (!ok) {
      throw new Error(res?.message || '保存失败')
    }
    plantConfigVisible.value = false
    ElMessage.success(res?.message || '产销配置已保存')
  } catch (e) {
    ElMessage.error(e?.message || String(e))
  } finally {
    plantConfigSaving.value = false
  }
}

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
/** 机种产销页管理用户（权限管理配置；含全局超管） */
const mpsIsPageManager = ref(false)
const backendOnline = ref(null)

const publicSheets = ref([])
const masterFiles = ref([])
const personalFiles = ref([])
const periodOverview = ref([])
const personalBundles = ref([])
const lastResult = ref(null)
const historyRows = ref([])
/** 个人上传 / 生成产销表 共用分页规格 */
const MPS_TABLE_PAGE_SIZES = [5, 10, 20, 50]
const collectTablePage = ref(1)
const collectTablePageSize = ref(5)
const historyTablePage = ref(1)
const historyTablePageSize = ref(5)
const rollupHistoryRows = ref([])
const rollupHistoryLoading = ref(false)
const panelRollupRefreshing = ref(false)
const rollupping = ref(false)
const rollupDialogMode = ref('formula')
const rollupDialogVisible = ref(false)
const rollupSourceChoices = ref([])
const rollupSelectedFileIds = ref([])
const rollupUploading = ref(false)
const rollupDialogTip = ref('')
const rollupDialogTipType = ref('error')
const rollupTablePage = ref(1)
const rollupTablePageSize = ref(5)
const lastRollupResult = ref(null)
const confirmedTableRows = ref([])
const myConfirmedMeta = ref({ confirmed: false })
const confirming = ref(false)
const confirmingFileId = ref(null)
const unconfirmingFileId = ref(null)
const panelConfirmRefreshing = ref(false)
const lastUploadIssues = ref([])
const collectPeriod = ref(currentPeriodValue())
const genTemplateVisible = ref(false)
const genTemplatePeriod = ref(currentPeriodValue())
const genTemplateLoading = ref(false)
const genTemplateMode = ref('master')
const genTemplateAggregate = ref(false)
/** 上传项目信息成功后强制选月并生成 */
const genTemplateAfterUpload = ref(false)
const pendingGenMasterFileId = ref(null)
const masterHistoryVisible = ref(false)
const exportHistoryVisible = ref(false)
const genDialogInputRef = ref(null)
const genDialogPeriod = ref(currentPeriodValue())
const genDialogFile = ref(null)
const genDialogFileName = ref('')
const genDialogTip = ref('')
const genDialogTipType = ref('error')
const mineHistoryVisible = ref(false)
const mineHistoryLoading = ref(false)
const mineHistoryRows = ref([])
const mineHistoryTitle = ref('个人上传历史记录')
const exportFileDialogVisible = ref(false)
const exportPendingResolve = ref(null)
const exportPendingMode = ref('')

const publicUploading = ref(false)
const masterUploading = ref(false)
const mineUploading = ref(false)
const integratingPeriod = ref(false)
const mineRollingId = ref(null)
const finalRollingId = ref(null)
const periodOverviewLoading = ref(false)
const exporting = ref(false)
const exportMode = ref('')
const historyLoading = ref(false)
const panelOutputRefreshing = ref(false)
/** 生成 / 汇总分表计时，避免互相 stop 把对方停在 0 */
const exportElapsedSec = ref(0)
const rollupElapsedSec = ref(0)

const publicInputRef = ref(null)
const masterInputRef = ref(null)
const rollupEditedInputRef = ref(null)
/** 飞书内置浏览器：DLP 不解密，禁止本页上传 */
const feishuInAppUploadBlocked = ref(isFeishuInAppBrowser())
const pendingPublicSheet = ref('')
const selectedBundleFileId = ref(null)
const selectedYears = ref(buildDefaultYears())
const yearOptions = buildYearOptions()

let exportTimerId = null
let rollupTimerId = null
let uploadIssuesTimerId = null
let pageRevisionTimerId = null
let pageRevisionBusy = false
let periodOverviewRequestSeq = 0
let personalListRequestSeq = 0
/** 上次四步指纹：public / master / collect / export */
const pageRevisionBaseline = ref(null)
const PAGE_REVISION_POLL_MS = 10000

const canExport = computed(() => {
  const hasFilledPublic = publicSheets.value.some(row => row?.filled)
  return authenticated.value
    && backendOnline.value !== false
    && !exporting.value
    && !integratingPeriod.value
    && !rollupping.value
    && hasFilledPublic
})

const canConfirmGenExport = computed(() => {
  if (feishuInAppUploadBlocked.value) return false
  if (!genDialogPeriod.value || mineUploading.value || exporting.value) return false
  return !!genDialogFile.value
})

function dpExportModeLabel(mode) {
  if (mode === 'data') return '数据版'
  if (mode === 'formula-dp-test') return '投产-DP测试A'
  if (mode === 'formula-dp-test-b') return '投产-DP测试B'
  if (mode === 'formula-dp-test-c') return '公式版·DP测试C'
  if (mode === 'formula-dp-test-week') return '公式版'
  return '公式版'
}

const genExportConfirmLabel = computed(() => {
  if (mineUploading.value) return '上传中...'
  if (exporting.value) return '生成中...'
  return `上传并生成${dpExportModeLabel(exportPendingMode.value)}`
})

const exportProgressText = computed(() => {
  if (integratingPeriod.value) return '正在准备本月数据…'
  if (exporting.value && exportMode.value === 'data') return '正在生成数据版…'
  if (exporting.value && exportMode.value === 'formula-dp-test') return '正在生成投产-DP测试A…'
  if (exporting.value && exportMode.value === 'formula-dp-test-b') return '正在生成投产-DP测试B…'
  if (exporting.value && exportMode.value === 'formula-dp-test-c') return '正在生成公式版·DP测试C…'
  if (exporting.value && exportMode.value === 'formula-dp-test-week') return '正在生成公式版…'
  if (exporting.value) return '正在生成公式版…'
  return '处理中…'
})

function exportBusyLabel(mode) {
  if (integratingPeriod.value && (exportMode.value === mode || !exportMode.value)) {
    return '准备中...'
  }
  if (exporting.value && exportMode.value === mode) {
    return '生成中...'
  }
  if (mode === 'data') return '数据版'
  if (mode === 'formula-dp-test') return '投产-DP测试A'
  if (mode === 'formula-dp-test-b') return '投产-DP测试B'
  if (mode === 'formula-dp-test-c') return '公式版·DP测试C'
  if (mode === 'formula-dp-test-week') return '公式版'
  return '公式版'
}

function closeExportFileDialog(confirm, fileIdsOverride = null) {
  const resolve = exportPendingResolve.value
  exportPendingResolve.value = null
  const selected = confirm
    ? (fileIdsOverride || [])
    : null
  exportFileDialogVisible.value = false
  if (resolve) resolve(selected)
}

function resetGenExportDialog() {
  genDialogFile.value = null
  genDialogFileName.value = ''
  genDialogTip.value = ''
  genDialogTipType.value = 'error'
  clearUploadIssues()
  resetInput(genDialogInputRef.value)
}

function onGenExportDialogClosed() {
  if (exportPendingResolve.value) {
    const resolve = exportPendingResolve.value
    exportPendingResolve.value = null
    resolve(null)
  }
  resetGenExportDialog()
}

function setGenDialogTip(type, message) {
  genDialogTipType.value = type
  genDialogTip.value = String(message || '')
}

function blockUploadIfFeishuInApp() {
  if (!feishuInAppUploadBlocked.value) return false
  ElMessage.warning({
    message: FEISHU_UPLOAD_BLOCK_TIP,
    duration: 5000,
    zIndex: MPS_TIP_Z
  })
  return true
}

function pickGenDialogFile() {
  if (blockUploadIfFeishuInApp()) return
  genDialogInputRef.value?.click()
}

function onGenDialogFilePicked(event) {
  const file = event.target?.files?.[0]
  resetInput(event.target)
  if (!file) return
  if (blockUploadIfFeishuInApp()) {
    genDialogFile.value = null
    genDialogFileName.value = ''
    return
  }
  clearUploadIssues()
  genDialogTip.value = ''
  genDialogFile.value = file
  genDialogFileName.value = file.name || ''
}

function onGenDialogPeriodChange() {
  // 换月后仍须重新选择本次要上传的 Excel
  genDialogTip.value = ''
}

function openGenExportDialog(mode = 'formula') {
  exportPendingMode.value = mode || 'formula'
  genDialogPeriod.value = collectPeriod.value || currentPeriodValue()
  resetGenExportDialog()
  exportFileDialogVisible.value = true
}

async function chooseExportFiles(mode) {
  openGenExportDialog(mode)
  return new Promise(resolve => {
    exportPendingResolve.value = resolve
  })
}

/** 外开链接 ?mpsUpload=public|master|mine|edited → 滚到上传区；mine 再打开上传弹窗 */
async function consumeMpsUploadDeepLink() {
  const target = readMpsUploadTargetFromUrl()
  if (!target) return
  clearMpsUploadTargetFromUrl()
  const meta = MPS_UPLOAD_TARGETS.find(item => item.key === target)
  if (!meta) return
  await nextTick()
  scrollToModule({ key: meta.stepKey, moduleId: meta.moduleId })
  if (target === 'mine') {
    openGenExportDialog('formula')
  }
}

function isRunningHistoryRow(row) {
  return row?.run_status === 'running'
    || (!row?.file_id && String(row?.mode_label || '').includes('生成中'))
}

function historyTypeLabel(row) {
  if (isRunningHistoryRow(row)) {
    return row?.mode_label || '生成中'
  }
  return row?.mode_label || '—'
}

function historyTypeChipClass(row) {
  if (isRunningHistoryRow(row)) return 'mps-type-chip--running'
  const label = String(row?.mode_label || '')
  if (label.includes('数据') || label.includes('纯数据')) return 'mps-type-chip--data'
  if (label.includes('编辑') || label.includes('手改')) return 'mps-type-chip--edited'
  return 'mps-type-chip--formula'
}

function isLatestHistoryRow(row) {
  if (!row?.file_id || isRunningHistoryRow(row)) return false
  if (lastResult.value?.file_id && row.file_id === lastResult.value.file_id) return true
  const firstDone = outputHistoryRows.value.find(r => r?.file_id && !isRunningHistoryRow(r))
  return firstDone?.file_id === row.file_id
}

function historyRowClassName({ row }) {
  if (isRunningHistoryRow(row)) return 'mps-history-row--running'
  return isLatestHistoryRow(row) ? 'mps-history-row--latest' : ''
}

const publicRows = computed(() => publicSheets.value)
const masterRows = computed(() => masterFiles.value)
function metaPeriodOf(row) {
  return row?.period || row?.sheet_name || ''
}

function filterRowsByCollectPeriod(rows) {
  const period = collectPeriod.value
  const list = Array.isArray(rows) ? rows : []
  if (!period) return list
  return list.filter(row => metaPeriodOf(row) === period)
}

const mineRows = computed(() => filterRowsByCollectPeriod(personalFiles.value))
const periodOverviewRows = computed(() => filterRowsByCollectPeriod(periodOverview.value))
const outputHistoryRows = computed(() => filterRowsByCollectPeriod(historyRows.value))

function sliceTablePage(rows, page, pageSize) {
  const list = Array.isArray(rows) ? rows : []
  const size = Math.max(1, Number(pageSize) || 5)
  const current = Math.max(1, Number(page) || 1)
  const start = (current - 1) * size
  return list.slice(start, start + size)
}

function clampTablePage(pageRef, pageSizeRef, total) {
  const size = Math.max(1, Number(pageSizeRef.value) || 5)
  const maxPage = Math.max(1, Math.ceil((Number(total) || 0) / size) || 1)
  if (pageRef.value > maxPage) pageRef.value = maxPage
  if (pageRef.value < 1) pageRef.value = 1
}

const pagedPeriodOverviewRows = computed(() =>
  sliceTablePage(periodOverviewRows.value, collectTablePage.value, collectTablePageSize.value)
)
const pagedHistoryRows = computed(() =>
  sliceTablePage(outputHistoryRows.value, historyTablePage.value, historyTablePageSize.value)
)
const pagedRollupHistoryRows = computed(() =>
  sliceTablePage(rollupHistoryRows.value, rollupTablePage.value, rollupTablePageSize.value)
)

const masterMeta = computed(() => masterFiles.value[0] || null)
const mineMeta = computed(() => mineRows.value[0] || null)

const genTemplateDialogTitle = computed(() => {
  if (genTemplateAfterUpload.value) return '选择产销数据模板月版本'
  if (genTemplateAggregate.value) return '生成汇总版产销数据模板'
  if (genTemplateMode.value === 'empty') return '生成空表头产销数据模板'
  return '生成产销数据模板'
})

const genTemplateDialogLead = computed(() => {
  if (genTemplateAfterUpload.value) {
    return '项目信息已上传。请选择表头对应的月版本，系统将据此生成并下载产销数据模板。'
  }
  if (genTemplateAggregate.value) {
    return '将您已上传的全部项目信息原样汇总成一份产销数据模板（全部项目信息列为唯一键，同键也不合并、多套并存）。'
  }
  if (genTemplateMode.value === 'empty') {
    return '不依赖项目信息行，仅按所选月版本生成表头。'
  }
  return '请选择月版本，基于该份项目信息生成并下载产销数据模板。'
})

const hasPublicFilled = computed(() => publicSheets.value.some(row => row?.filled))
const hasMasterFile = computed(() => masterFiles.value.length > 0)
const hasMineFile = computed(() => periodOverviewRows.value.length > 0 || mineRows.value.length > 0)
const hasBundle = computed(() => personalBundles.value.some(
  row => (row.period || row.sheet_name) === collectPeriod.value
))
const hasExportHistory = computed(() => historyRows.value.length > 0)
const hasRollupHistory = computed(() => rollupHistoryRows.value.length > 0)

const editedSourceRows = computed(() =>
  (rollupSourceChoices.value || []).filter(row => row?.source_type === 'edited_upload')
)

/** 第六步汇总弹窗：仅已确认 */
const rollupConfirmedSourceRows = computed(() =>
  (rollupSourceChoices.value || []).filter(row => row?.source_type === 'confirmed'
    || row?.file_category === 'model_prod_sales_confirmed')
)

/** @deprecated 兼容旧逻辑 */
const rollupAutoSourceRows = computed(() => rollupConfirmedSourceRows.value)

/** @deprecated */
const rollupEditedSourceRows = computed(() => [])

function isOwnUploadRow(row) {
  const me = String(authUsername.value || '').trim().toLowerCase()
  const up = String(row?.uploader_username || '').trim().toLowerCase()
  return !!me && !!up && me === up
}

function isAlreadyConfirmedSource(row) {
  if (!myConfirmedMeta.value?.confirmed) return false
  const srcId = myConfirmedMeta.value?.source_file_id
  if (srcId == null || row?.file_id == null) return false
  return Number(srcId) === Number(row.file_id)
}

function canManageOthersRow(row) {
  return mpsIsPageManager.value || isOwnUploadRow(row)
}

function canDeleteConfirmedSourceRow(row) {
  return authenticated.value
    && backendOnline.value !== false
    && !!row?.file_id
    && !isRunningHistoryRow(row)
    && !isAlreadyConfirmedSource(row)
    && canManageOthersRow(row)
}

function canDeleteRollupHistoryRow(row) {
  return authenticated.value
    && backendOnline.value !== false
    && !!row?.file_id
    && !isRunningHistoryRow(row)
    && canManageOthersRow(row)
}

function deleteConfirmedSourceTitle(row) {
  if (isAlreadyConfirmedSource(row)) {
    return '该文件已确认，请先到第五步「取消确认」后再删除'
  }
  return '删除'
}

function canConfirmRow(row) {
  return authenticated.value
    && backendOnline.value !== false
    && !!collectPeriod.value
    && !!row?.file_id
    && !isRunningHistoryRow(row)
    && isOwnUploadRow(row)
    && !isAlreadyConfirmedSource(row)
    && !confirming.value
}

function confirmRowTitle(row) {
  if (isRunningHistoryRow(row)) return '生成中，完成后可确认'
  if (!isOwnUploadRow(row)) return '只能确认本人生成或上传的表'
  if (isAlreadyConfirmedSource(row)) return '该文件已确认，不能再次确认'
  if (myConfirmedMeta.value?.confirmed) {
    return '本人本月已有确认表，再确认其它文件将报错；请先到第五步取消确认'
  }
  return '确认后进入第五步，供产销汇总勾选（人+月唯一）'
}

function canUnconfirmRow(row) {
  return authenticated.value
    && backendOnline.value !== false
    && !!collectPeriod.value
    && isOwnUploadRow(row)
    && !confirming.value
}

/** 已勾选且按合并顺序排列 */
const rollupOrderedSelectedRows = computed(() => {
  const byId = new Map(
    (rollupSourceChoices.value || [])
      .filter(row => row?.file_id != null)
      .map(row => [row.file_id, row])
  )
  return rollupSelectedFileIds.value
    .map(id => byId.get(id))
    .filter(Boolean)
})

const canRollup = computed(() =>
  authenticated.value
    && mpsIsPageManager.value
    && backendOnline.value !== false
    && !!collectPeriod.value
    && !rollupping.value
    && !exporting.value
    && !integratingPeriod.value
)

const FLOW_DETAIL_META = {
  public: {
    drawerTitle: '一、公共数据',
    drawerLead: '上传公共 PCS（坑位1）供填报按「项目号」匹配；坑位2「5001」可选上传，汇总时原样置末尾。同坑位再传覆盖。',
    guideSection: 'g-fill'
  },
  master: {
    drawerTitle: '二、项目信息区',
    drawerLead: '上传项目信息后选月，生成并下载「产销填写」模板；也可空表头或汇总版。',
    guideSection: 'g-fill'
  },
  collect: {
    drawerTitle: '三、生成产销表',
    drawerLead: '点「公式版 / 数据版」：弹窗选目标月并勾选填写 Excel，确认后写入第四步直接生成区（默认公式版）。瓶颈>DP 会标红提醒。',
    guideSection: 'g-plant'
  },
  export: {
    drawerTitle: '三、生成产销表',
    drawerLead: '点「公式版 / 数据版」弹窗选月并上传 → 写出进入第四步。确认在第五步，多份合并在第六步。',
    guideSection: 'g-plant'
  },
  output: {
    drawerTitle: '四、产销表存储、上传手改产销表',
    drawerLead: '先选目标月：左看自动表，右可选手改回传；行内「确认」后进入第五步（人+月唯一）。上传手改若瓶颈超限会弹确认框。',
    guideSection: 'g-plant'
  },
  confirm: {
    drawerTitle: '五、确认产销表',
    drawerLead: '本月每人仅一份已确认。换表或删源须先取消确认。',
    guideSection: 'g-fill'
  },
  rollup: {
    drawerTitle: '六、产销汇总',
    drawerLead: '管理用户：选月 → 汇总（带公式 / 纯数据）→ 勾选已确认并调序。普通用户可查看终表历史。',
    guideSection: 'g-sumrows'
  }
}

const flowSteps = computed(() => {
  const dPublic = hasPublicFilled.value
  const dMaster = hasMasterFile.value
  const dExport = hasExportHistory.value || !!lastResult.value?.file_id
  const dOutput = (outputHistoryRows.value?.length || 0) > 0 || dExport
  const dConfirm = (confirmedTableRows.value?.length || 0) > 0
  const dRollup = hasRollupHistory.value || !!lastRollupResult.value?.file_id
  const flags = [dPublic, dMaster, dExport, dOutput, dConfirm, dRollup]
  const currentIdx = flags.findIndex(done => !done)
  // 全部完成后不再标「当前步」，避免第六步一直像选中
  const current = currentIdx < 0 ? 0 : currentIdx + 1
  return [
    {
      key: 'public',
      title: '公共数据',
      desc: '上传PCS',
      moduleId: 'mps-mod-public',
      done: dPublic,
      current: current === 1
    },
    {
      key: 'master',
      title: '项目信息区',
      desc: '上传项目信息，生成填报模板',
      moduleId: 'mps-mod-master',
      done: dMaster,
      current: current === 2
    },
    {
      key: 'export',
      title: '生成产销表',
      desc: '根据个人填报信息生成个人产销数据表',
      moduleId: 'mps-mod-export',
      done: dExport,
      current: current === 3
    },
    {
      key: 'output',
      title: '产销表存储',
      desc: '上传个人产销数据表',
      moduleId: 'mps-mod-output',
      done: dOutput,
      current: current === 4
    },
    {
      key: 'confirm',
      title: '确认产销表',
      desc: '本月确认一份产销表（人+月唯一）',
      moduleId: 'mps-mod-confirm',
      done: dConfirm,
      current: current === 5
    },
    {
      key: 'rollup',
      title: '产销汇总',
      desc: '勾选已确认表，合并为终表',
      moduleId: 'mps-mod-rollup',
      done: dRollup,
      current: current === 6
    }
  ]
})

const exportFileDialogTitle = computed(() => `生成${dpExportModeLabel(exportPendingMode.value)}`)

const periodBundles = computed(() =>
  personalBundles.value.filter(row => (row.period || row.sheet_name) === collectPeriod.value)
)

const periodBundlesSorted = computed(() => {
  return [...periodBundles.value].sort((a, b) => {
    const ta = String(a?.upload_time || '')
    const tb = String(b?.upload_time || '')
    return tb.localeCompare(ta)
  })
})

/** 全部月份的中间集成，按生成时间倒序（步骤 4 抽屉内直接展示） */
const allBundlesSorted = computed(() => {
  return [...personalBundles.value].sort((a, b) => {
    const ta = String(a?.upload_time || '')
    const tb = String(b?.upload_time || '')
    if (tb !== ta) return tb.localeCompare(ta)
    const pa = String(a?.period || a?.sheet_name || '')
    const pb = String(b?.period || b?.sheet_name || '')
    return pb.localeCompare(pa)
  })
})

watch(periodBundlesSorted, (list) => {
  if (!list.length) {
    selectedBundleFileId.value = null
    return
  }
  const ids = new Set(list.map(row => row.file_id))
  if (!ids.has(selectedBundleFileId.value)) {
    selectedBundleFileId.value = list[0].file_id
  }
}, { immediate: true })

watch(periodOverviewRows, (rows) => {
  clampTablePage(collectTablePage, collectTablePageSize, rows.length)
})

watch(outputHistoryRows, (rows) => {
  clampTablePage(historyTablePage, historyTablePageSize, rows.length)
})

watch(rollupHistoryRows, (rows) => {
  clampTablePage(rollupTablePage, rollupTablePageSize, rows.length)
})

watch(collectTablePageSize, () => {
  clampTablePage(collectTablePage, collectTablePageSize, periodOverviewRows.value.length)
})

watch(historyTablePageSize, () => {
  clampTablePage(historyTablePage, historyTablePageSize, outputHistoryRows.value.length)
})

watch(rollupTablePageSize, () => {
  clampTablePage(rollupTablePage, rollupTablePageSize, rollupHistoryRows.value.length)
})

function openStepDetail(key) {
  if (!FLOW_DETAIL_META[key]) return
  activeFlowKey.value = key
  flowDrawerVisible.value = true
  refreshDrawerTableHeight()
  if (key === 'output' && collectPeriod.value) {
    refreshPanelOutput()
  } else if (key === 'confirm' && collectPeriod.value) {
    refreshPanelConfirm()
  } else if (key === 'rollup' && collectPeriod.value) {
    refreshPanelRollup()
  }
}

function scrollToModule(step) {
  if (!step?.moduleId) return
  activeNavKey.value = step.key
  const el = typeof document !== 'undefined' ? document.getElementById(step.moduleId) : null
  if (!el) return
  const root = mpsContentRef.value
  if (root) {
    const rootRect = root.getBoundingClientRect()
    const elRect = el.getBoundingClientRect()
    const nextTop = root.scrollTop + (elRect.top - rootRect.top)
    root.scrollTo({ top: Math.max(0, nextTop), behavior: 'smooth' })
    return
  }
  el.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

/** 抽屉内表格高度：吃满剩余视口，数据多时可滚动 */
const drawerTableHeight = ref(520)

function refreshDrawerTableHeight() {
  const vh = typeof window !== 'undefined' ? window.innerHeight : 800
  // 预留抽屉标题、导语、操作条等约 260px
  drawerTableHeight.value = Math.max(420, Math.min(720, vh - 260))
}

const flowDrawerVisible = ref(false)
const activeFlowKey = ref('')
const activeNavKey = ref('public')
const mpsPageRef = ref(null)
const mpsContentRef = ref(null)

/** 在 root 内找可纵向滚动的祖先（不含 root 本身） */
function findNestedVerticalScroller(startEl, root) {
  let node = startEl
  while (node && node !== root) {
    if (node.nodeType === 1) {
      const style = window.getComputedStyle(node)
      const oy = style.overflowY
      if (
        (oy === 'auto' || oy === 'scroll' || oy === 'overlay')
        && node.scrollHeight > node.clientHeight + 1
      ) {
        return node
      }
    }
    node = node.parentElement
  }
  return null
}

/**
 * 鼠标在表格/左栏等区域时，滚轮常被内部容器吃掉。
 * 内部还能滚则放行；到顶/到底或无内部滚动时，改滚右侧主内容区。
 */
function onMpsPageWheel(e) {
  const root = mpsContentRef.value
  const page = mpsPageRef.value
  if (!root || !page || e.ctrlKey || e.defaultPrevented) return
  if (!(e.target instanceof Node) || !page.contains(e.target)) return
  if (root.scrollHeight <= root.clientHeight + 1) return

  const searchRoot = root.contains(e.target) ? root : page
  const nested = findNestedVerticalScroller(e.target, searchRoot)
  if (nested && nested !== root) {
    const atTop = nested.scrollTop <= 0
    const atBottom = nested.scrollTop + nested.clientHeight >= nested.scrollHeight - 1
    if ((e.deltaY > 0 && !atBottom) || (e.deltaY < 0 && !atTop)) {
      return
    }
  }

  e.preventDefault()
  root.scrollTop += e.deltaY
}

let resizeLayoutTimer = null

/** 窗口尺寸稳定 0.5s 后重算布局（连续变化只触发一次） */
function refreshPageLayout() {
  refreshDrawerTableHeight()
  nextTick(() => {
    const page = mpsPageRef.value
    if (!page) return
    page.querySelectorAll('.el-table').forEach((el) => {
      const exposed = el.__vueParentComponent?.exposed
      if (exposed && typeof exposed.doLayout === 'function') {
        exposed.doLayout()
      }
    })
  })
}

function onWindowResizeForLayout() {
  if (resizeLayoutTimer) {
    clearTimeout(resizeLayoutTimer)
  }
  resizeLayoutTimer = setTimeout(() => {
    resizeLayoutTimer = null
    refreshPageLayout()
  }, 500)
}
/**
 * 管理中心 iframe（embed=1）内隐藏本页鉴权壳顶栏（用户区由 Main 提供），
 * 「逻辑说明」始终放在页内右上，不占用 Main / 本页顶栏。
 */
const embedInParent = isEmbedInParentFrame()
const showLocalMpsHeader = computed(() => !embedInParent)

function onEmbedParentShellMessage(ev) {
  if (typeof window === 'undefined') return
  if (ev.origin !== window.location.origin) return
  // 父页壳声明（与外发泰国同消息）；embed 下本就隐藏本地顶栏，这里只作同步确认
  if (ev.data?.type === OUT_TH_PARENT_SHELL_MSG) {
    return
  }
  if (ev.data?.type === 'mps-open-guide') {
    openGuide(ev.data?.section || 'g-fill')
  }
}

const activeFlowStep = computed(() => {
  const detail = FLOW_DETAIL_META[activeFlowKey.value]
  if (detail) {
    return { key: activeFlowKey.value, ...detail }
  }
  return null
})

/** 逻辑说明：页内弹窗（项目填写 / 分厂表 / 集团汇总） */
const guideVisible = ref(false)
const guideSection = ref('g-fill')

function openGuide(section = 'g-fill') {
  guideSection.value = section || 'g-fill'
  guideVisible.value = true
}


function startExportTimer() {
  stopExportTimer()
  exportElapsedSec.value = 0
  exportTimerId = setInterval(() => {
    exportElapsedSec.value += 1
  }, 1000)
}

function stopExportTimer() {
  if (exportTimerId) {
    clearInterval(exportTimerId)
    exportTimerId = null
  }
  exportElapsedSec.value = 0
}

function startRollupTimer() {
  stopRollupTimer()
  rollupElapsedSec.value = 0
  rollupTimerId = setInterval(() => {
    rollupElapsedSec.value += 1
  }, 1000)
}

function stopRollupTimer() {
  if (rollupTimerId) {
    clearInterval(rollupTimerId)
    rollupTimerId = null
  }
  rollupElapsedSec.value = 0
}

function onAuthAlignedRefreshRole() {
  refreshMpsPageRole().catch(() => {})
}

onMounted(() => {
  if (typeof window === 'undefined') return
  window.addEventListener(FV_AUTH_ALIGNED_EVENT, onAuthAlignedRefreshRole)
  window.addEventListener('storage', onHandEditSaved)
  window.addEventListener('message', onEmbedParentShellMessage)
  window.addEventListener('resize', onWindowResizeForLayout)
  const page = mpsPageRef.value
  if (page) {
    page.addEventListener('wheel', onMpsPageWheel, { passive: false })
  }
  refreshDrawerTableHeight()
  if (embedInParent) {
    window.parent.postMessage({ type: FV_REQUEST_PARENT_AUTH_MSG }, window.location.origin)
  }
})

onBeforeUnmount(() => {
  stopExportTimer()
  stopRollupTimer()
  stopUploadIssuesTimer()
  stopPageRevisionPoll()
  if (resizeLayoutTimer) {
    clearTimeout(resizeLayoutTimer)
    resizeLayoutTimer = null
  }
  if (typeof window !== 'undefined') {
    window.removeEventListener(FV_AUTH_ALIGNED_EVENT, onAuthAlignedRefreshRole)
    window.removeEventListener('storage', onHandEditSaved)
    window.removeEventListener('message', onEmbedParentShellMessage)
    window.removeEventListener('resize', onWindowResizeForLayout)
  }
  const page = mpsPageRef.value
  if (page) {
    page.removeEventListener('wheel', onMpsPageWheel)
  }
})

function stopPageRevisionPoll() {
  if (pageRevisionTimerId) {
    clearInterval(pageRevisionTimerId)
    pageRevisionTimerId = null
  }
}

function startPageRevisionPoll() {
  stopPageRevisionPoll()
  pageRevisionTimerId = setInterval(() => {
    pollPageRevision().catch(() => {})
  }, PAGE_REVISION_POLL_MS)
}

function shouldSkipPageRevisionPoll() {
  return !authenticated.value
    || backendOnline.value === false
    || exporting.value
    || integratingPeriod.value
    || publicUploading.value
    || masterUploading.value
    || mineUploading.value
    || panelOutputRefreshing.value
    || panelRollupRefreshing.value
    || rollupping.value
    || pageRevisionBusy
    || (typeof document !== 'undefined' && document.hidden)
}

async function fetchPageRevisionTokens() {
  const res = await getModelProdSalesPageRevision(collectPeriod.value)
  const data = res?.data || {}
  return {
    public: String(data.public || ''),
    master: String(data.master || ''),
    collect: String(data.collect || ''),
    export: String(data.export || ''),
    rollup: String(data.rollup || '')
  }
}

async function syncPageRevisionBaseline() {
  try {
    pageRevisionBaseline.value = await fetchPageRevisionTokens()
  } catch {
    // 基线失败不阻塞主流程；下次轮询再试
  }
}

async function refreshStepPublic() {
  const res = await getModelProdSalesPublicSheets()
  publicSheets.value = Array.isArray(res?.data) ? res.data : []
}

async function refreshStepMaster() {
  const res = await getModelProdSalesMasterList()
  masterFiles.value = Array.isArray(res?.data) ? res.data : []
}

async function refreshStepCollect() {
  await refreshPeriodOverview()
  const requestSeq = ++personalListRequestSeq
  const requestPeriod = collectPeriod.value
  const mineRes = await getModelProdSalesMineList(requestPeriod)
  if (requestSeq !== personalListRequestSeq || requestPeriod !== collectPeriod.value) {
    return
  }
  personalFiles.value = Array.isArray(mineRes?.data) ? mineRes.data : []
}

async function refreshStepExport() {
  const [historyRes, bundleRes] = await Promise.all([
    getModelProdSalesIntegrateHistory(),
    getModelProdSalesPersonalBundles()
  ])
  historyRows.value = Array.isArray(historyRes?.data) ? historyRes.data : []
  personalBundles.value = Array.isArray(bundleRes?.data) ? bundleRes.data : []
}

async function refreshStepRollup() {
  if (!collectPeriod.value) {
    rollupHistoryRows.value = []
    rollupSourceChoices.value = []
    return
  }
  const period = collectPeriod.value
  const [historyRes, sourcesRes] = await Promise.all([
    getModelProdSalesRollupHistory(period).catch(error => ({ __error: error })),
    getModelProdSalesRollupSources(period).catch(error => ({ __error: error }))
  ])
  if (period !== collectPeriod.value) return
  if (!historyRes?.__error) {
    rollupHistoryRows.value = Array.isArray(historyRes?.data) ? historyRes.data : []
  }
  if (!sourcesRes?.__error) {
    rollupSourceChoices.value = Array.isArray(sourcesRes?.data) ? sourcesRes.data : []
  }
  if (sourcesRes?.__error) throw sourcesRes.__error
  if (historyRes?.__error) throw historyRes.__error
}

async function patchPageRevisionBaseline(keys) {
  try {
    const next = await fetchPageRevisionTokens()
    if (!pageRevisionBaseline.value) {
      pageRevisionBaseline.value = next
      return
    }
    const patched = { ...pageRevisionBaseline.value }
    for (const key of keys) {
      patched[key] = next[key]
    }
    pageRevisionBaseline.value = patched
  } catch {
    // 手动刷新后基线失败不阻塞；下次轮询再对齐
  }
}

async function refreshPanelOutput() {
  if (!authenticated.value || panelOutputRefreshing.value) return
  panelOutputRefreshing.value = true
  try {
    if (!(await probeBackend())) {
      mpsTip('error', '后端未连接，无法刷新')
      return
    }
    // 左侧生成历史 + 右手改列表 + 本人确认状态（用于禁用「确认」）
    await Promise.all([
      refreshStepExport(),
      refreshStepRollup(),
      refreshStepConfirm()
    ])
    await patchPageRevisionBaseline(['export', 'rollup', 'confirm'])
  } catch (error) {
    mpsTip('error', error?.message || '刷新第四步失败')
  } finally {
    panelOutputRefreshing.value = false
  }
}

async function refreshPanelRollup() {
  if (!authenticated.value || panelRollupRefreshing.value) return
  panelRollupRefreshing.value = true
  try {
    if (!(await probeBackend())) {
      mpsTip('error', '后端未连接，无法刷新')
      return
    }
    await refreshStepRollup()
    await patchPageRevisionBaseline(['rollup'])
  } catch (error) {
    mpsTip('error', error?.message || '刷新产销终表失败')
  } finally {
    panelRollupRefreshing.value = false
  }
}

async function pollPageRevision() {
  if (shouldSkipPageRevisionPoll()) return
  pageRevisionBusy = true
  try {
    const next = await fetchPageRevisionTokens()
    const prev = pageRevisionBaseline.value
    if (!prev) {
      pageRevisionBaseline.value = next
      return
    }
    const tasks = []
    if (next.public !== prev.public) tasks.push(refreshStepPublic())
    if (next.master !== prev.master) tasks.push(refreshStepMaster())
    if (next.collect !== prev.collect) tasks.push(refreshStepCollect())
    if (next.export !== prev.export) tasks.push(refreshStepExport())
    if (next.confirm !== prev.confirm) tasks.push(refreshStepConfirm())
    if (next.rollup !== prev.rollup) tasks.push(refreshStepRollup())
    if (tasks.length) {
      await Promise.all(tasks)
    }
    pageRevisionBaseline.value = next
  } catch {
    // 轮询失败静默，下次再试
  } finally {
    pageRevisionBusy = false
  }
}

function stopUploadIssuesTimer() {
  if (uploadIssuesTimerId) {
    clearTimeout(uploadIssuesTimerId)
    uploadIssuesTimerId = null
  }
}

function clearUploadIssues() {
  stopUploadIssuesTimer()
  lastUploadIssues.value = []
}

function showUploadIssues(issues, autoHideMs = 12000) {
  const list = Array.isArray(issues) ? issues.filter(Boolean) : []
  stopUploadIssuesTimer()
  lastUploadIssues.value = list
  if (!list.length || autoHideMs <= 0) {
    return
  }
  uploadIssuesTimerId = setTimeout(() => {
    lastUploadIssues.value = []
    uploadIssuesTimerId = null
  }, autoHideMs)
}

function yearsParam() {
  return selectedYears.value.join(',')
}

function formatYears(years) {
  if (Array.isArray(years)) return years.join('、')
  if (typeof years === 'string') return years.replace(/,/g, '、')
  return yearsParam().replace(/,/g, '、')
}

function integrateStat(key, fallback = '—') {
  const stats = lastResult.value?.integrate_stats
  if (!stats || stats[key] === undefined || stats[key] === null) {
    return fallback
  }
  return stats[key]
}

async function probeBackend() {
  backendOnline.value = await checkPoiServiceHealth()
  return backendOnline.value
}

async function refreshMetas() {
  if (!authenticated.value) {
    publicSheets.value = []
    masterFiles.value = []
    personalFiles.value = []
    periodOverview.value = []
    personalBundles.value = []
    historyRows.value = []
    rollupHistoryRows.value = []
    rollupSourceChoices.value = []
    lastRollupResult.value = null
    confirmedTableRows.value = []
    myConfirmedMeta.value = { confirmed: false }
    confirmingFileId.value = null
    unconfirmingFileId.value = null
    pageRevisionBaseline.value = null
    return
  }
  if (!(await probeBackend())) {
    return
  }
  historyLoading.value = true
  rollupHistoryLoading.value = true
  try {
    const [publicRes, masterRes, mineRes, historyRes, bundleRes, rollupRes, sourcesRes] = await Promise.all([
      getModelProdSalesPublicSheets(),
      getModelProdSalesMasterList(),
      getModelProdSalesMineList(collectPeriod.value),
      getModelProdSalesIntegrateHistory(),
      getModelProdSalesPersonalBundles(),
      getModelProdSalesRollupHistory(collectPeriod.value),
      collectPeriod.value
        ? getModelProdSalesRollupSources(collectPeriod.value).catch(() => null)
        : Promise.resolve(null)
    ])
    publicSheets.value = Array.isArray(publicRes?.data) ? publicRes.data : []
    masterFiles.value = Array.isArray(masterRes?.data) ? masterRes.data : []
    personalFiles.value = Array.isArray(mineRes?.data) ? mineRes.data : []
    historyRows.value = Array.isArray(historyRes?.data) ? historyRes.data : []
    personalBundles.value = Array.isArray(bundleRes?.data) ? bundleRes.data : []
    rollupHistoryRows.value = Array.isArray(rollupRes?.data) ? rollupRes.data : []
    if (sourcesRes) {
      rollupSourceChoices.value = Array.isArray(sourcesRes?.data) ? sourcesRes.data : []
    } else if (!collectPeriod.value) {
      rollupSourceChoices.value = []
    }
    await refreshPeriodOverview()
    await refreshStepConfirm().catch(() => {})
    await syncPageRevisionBaseline()
  } finally {
    historyLoading.value = false
    rollupHistoryLoading.value = false
  }
}

async function refreshPeriodOverview() {
  if (!authenticated.value || !collectPeriod.value) {
    periodOverview.value = []
    return
  }
  const requestSeq = ++periodOverviewRequestSeq
  const requestPeriod = collectPeriod.value
  periodOverviewLoading.value = true
  try {
    const res = await getModelProdSalesPeriodOverview(requestPeriod)
    if (requestSeq !== periodOverviewRequestSeq || requestPeriod !== collectPeriod.value) {
      return
    }
    periodOverview.value = Array.isArray(res?.data) ? res.data : []
  } catch {
    if (requestSeq === periodOverviewRequestSeq && requestPeriod === collectPeriod.value) {
      periodOverview.value = []
    }
  } finally {
    if (requestSeq === periodOverviewRequestSeq) {
      periodOverviewLoading.value = false
    }
  }
}

function onCollectPeriodChange() {
  clearUploadIssues()
  collectTablePage.value = 1
  historyTablePage.value = 1
  rollupTablePage.value = 1
  // 目标月变了，个人上传指纹要重取基线
  if (pageRevisionBaseline.value) {
    pageRevisionBaseline.value = {
      ...pageRevisionBaseline.value,
      collect: '',
      confirm: '',
      rollup: ''
    }
  }
  refreshPeriodOverview()
    .then(() => Promise.all([refreshStepRollup(), refreshStepConfirm()]))
    .then(() => syncPageRevisionBaseline())
    .catch(() => {})
  const requestSeq = ++personalListRequestSeq
  const requestPeriod = collectPeriod.value
  getModelProdSalesMineList(requestPeriod)
    .then(res => {
      if (requestSeq !== personalListRequestSeq || requestPeriod !== collectPeriod.value) return
      personalFiles.value = Array.isArray(res?.data) ? res.data : []
    })
    .catch(() => {
      if (requestSeq !== personalListRequestSeq || requestPeriod !== collectPeriod.value) return
      personalFiles.value = []
    })
}

async function refreshMpsPageRole() {
  if (!authenticated.value) {
    mpsIsPageManager.value = false
    return
  }
  try {
    const res = await getModelProdSalesPageManagerMe()
    mpsIsPageManager.value = !!(res?.data?.isPageManager)
  } catch {
    // 接口失败时回退全局超管，避免误挡管理账号
    mpsIsPageManager.value = !!authIsManager.value
  }
}

function onAuthReady() {
  startPageRevisionPoll()
  refreshMpsPageRole().catch(() => {})
  refreshMetas()
    .catch(error => {
      mpsTip('error', error.message || '加载页面数据失败')
    })
    .finally(() => {
      consumeMpsUploadDeepLink().catch(() => {})
    })
}

function onAuthLogout() {
  stopPageRevisionPoll()
  pageRevisionBaseline.value = null
  mpsIsPageManager.value = false
  publicSheets.value = []
  masterFiles.value = []
  personalFiles.value = []
  periodOverview.value = []
  personalBundles.value = []
  clearUploadIssues()
  lastResult.value = null
  historyRows.value = []
  rollupHistoryRows.value = []
  lastRollupResult.value = null
}

function resetInput(el) {
  if (el?.value !== undefined) {
    el.value = ''
  }
}

function pickPublicSlot(row) {
  if (blockUploadIfFeishuInApp()) return
  if (!row?.sheet_name) return
  pendingPublicSheet.value = row.sheet_name
  publicInputRef.value?.click()
}

function pickMasterFile() {
  if (blockUploadIfFeishuInApp()) return
  masterInputRef.value?.click()
}

function pickRollupEditedFile() {
  if (blockUploadIfFeishuInApp()) return
  rollupEditedInputRef.value?.click()
}

async function openMineHistoryDialog() {
  mineHistoryTitle.value = '个人上传历史记录'
  mineHistoryVisible.value = true
  mineHistoryLoading.value = true
  try {
    const res = await getModelProdSalesMineList()
    mineHistoryRows.value = Array.isArray(res?.data) ? res.data : []
  } catch (error) {
    mineHistoryRows.value = []
    mpsTip('error', error.message || '个人上传历史加载失败')
  } finally {
    mineHistoryLoading.value = false
  }
}

async function openMineHistoryDialogForRow(row) {
  const period = row?.period || row?.sheet_name || ''
  const fileId = row?.file_id
  mineHistoryTitle.value = period
    ? `覆盖前历史 · ${periodLabelOf(period)}`
    : '覆盖前历史'
  mineHistoryVisible.value = true
  mineHistoryLoading.value = true
  try {
    if (!fileId) {
      mineHistoryRows.value = []
      return
    }
    const res = await getModelProdSalesMineOverwriteHistory(fileId)
    mineHistoryRows.value = Array.isArray(res?.data) ? res.data : []
  } catch (error) {
    mineHistoryRows.value = []
    mpsTip('error', error.message || '覆盖历史加载失败')
  } finally {
    mineHistoryLoading.value = false
  }
}

/** 上传产销填写文件；返回 meta、NEED_CONFIRM 或 null */
async function uploadMineFileCore(file, period, acceptHeaderMismatch, overwriteFileId) {
  const res = await uploadModelProdSalesMine(
    file,
    period,
    acceptHeaderMismatch,
    overwriteFileId
  )
  const meta = res?.data
  if (meta?.need_header_confirm) {
    const tipText = meta.message
      || (meta.suggested_period_label
        ? `目标月选错了。当前选择的是「${meta.period_label || periodLabelOf(period)}」，根据文件表头反推，建议改选「${meta.suggested_period_label}」后再上传。`
        : `该文件的表头不对。当前选择的是「${meta.period_label || periodLabelOf(period)}」，请改用系统下载的该月模板填写后再传。`)
    setGenDialogTip('error', tipText)
    clearUploadIssues()
    return 'NEED_CONFIRM'
  }
  const issues = Array.isArray(meta?.header_issues) ? meta.header_issues : []
  showUploadIssues(issues)
  if (meta?.file_id) {
    personalFiles.value = [meta, ...personalFiles.value.filter(row => row.file_id !== meta.file_id)]
    collectPeriod.value = period
    await refreshPeriodOverview()
    try {
      const bundleRes = await getModelProdSalesPersonalBundles()
      personalBundles.value = Array.isArray(bundleRes?.data) ? bundleRes.data : []
    } catch {
      /* ignore */
    }
  }
  return meta?.file_id ? meta : null
}

async function confirmGenExport() {
  genDialogTip.value = ''
  if (blockUploadIfFeishuInApp()) return
  const period = genDialogPeriod.value
  if (!period) {
    setGenDialogTip('warning', '请选择目标月')
    return
  }
  if (!genDialogFile.value) {
    setGenDialogTip('warning', '请选择要上传的产销填写 Excel')
    return
  }
  mineUploading.value = true
  try {
    const meta = await uploadMineFileCore(
      genDialogFile.value,
      period,
      false,
      null
    )
    if (meta === 'NEED_CONFIRM') return
    if (!meta?.file_id) {
      return
    }
    collectPeriod.value = period
    closeExportFileDialog(true, [meta.file_id])
  } catch (error) {
    await showHeaderOrGenericError(error, '产销数据上传失败')
  } finally {
    mineUploading.value = false
  }
}

/** 整页 tip：z-index 高于弹窗，避免被挡住 */
function mpsTip(type, message, opts = {}) {
  return ElMessage({
    type,
    message: String(message || ''),
    duration: opts.duration ?? (type === 'error' ? 6500 : 3200),
    showClose: opts.showClose ?? type === 'error',
    grouping: true,
    customClass: 'mps-page-tip',
    zIndex: MPS_TIP_Z,
    ...opts
  })
}

/** 有业务弹窗打开时：提示写在弹窗内；否则用整页 tip */
function setActiveDialogTip(type, message) {
  const text = String(message || '')
  if (exportFileDialogVisible.value) {
    setGenDialogTip(type, text)
    return
  }
  if (rollupDialogVisible.value) {
    rollupDialogTipType.value = type
    rollupDialogTip.value = text
    return
  }
  mpsTip(type, text)
}

function formatUploadHeaderIssues(issues) {
  const list = Array.isArray(issues) ? issues.filter(Boolean) : []
  if (!list.length) return '（未返回具体差异）'
  const top = list.slice(0, 6)
  const lines = top.map((item, idx) => `${idx + 1}. ${item}`)
  if (list.length > 6) {
    lines.push(`……另有 ${list.length - 6} 处`)
  }
  return lines.join('\n')
}

async function rollPersonalNextMonth(row) {
  const fileId = row?.file_id
  if (!fileId) {
    mpsTip('warning', '无效的文件记录')
    return
  }
  const sourcePeriod = row.period || row.sheet_name || collectPeriod.value
  const sourceLabel = periodLabelOf(sourcePeriod)
  let nextLabel = '下一月'
  let nextPeriod = ''
  const m = String(sourcePeriod || '').match(/^(\d{4})-(\d{1,2})$/)
  if (m) {
    const y = Number(m[1])
    const mo = Number(m[2])
    const next = mo === 12 ? { y: y + 1, m: 1 } : { y, m: mo + 1 }
    nextLabel = `${next.y}年${next.m}月`
    nextPeriod = `${next.y}-${String(next.m).padStart(2, '0')}`
  }
  try {
    await ElMessageBox.confirm(
      `将根据「${sourceLabel}」这份产销数据，滚动生成「${nextLabel}」版本并直接下载（不写入个人数据区）。\n\n`
        + '规则：近窗周列平移；新进入近窗的月份由月值拆成 4 周（数量÷4）；'
        + '良率与制程周期行四周原样等于月值；滚出近窗的月份保留在表头左侧「往前一年」历史周列（按表月默认折叠）。\n\n'
        + '是否继续？',
      '生成下月产销数据',
      {
        confirmButtonText: '生成并下载',
        cancelButtonText: '取消',
        type: 'info',
        customClass: 'mps-header-confirm-box',
        zIndex: MPS_MSGBOX_Z
      }
    )
  } catch {
    return
  }
  mineRollingId.value = fileId
  try {
    const fallbackName = nextPeriod
      ? `产销填写_${Number(String(nextPeriod).split('-')[1])}月.xlsx`
      : `产销填写_下月.xlsx`
    await rollModelProdSalesMineNextMonth(fileId, fallbackName)
    mpsTip('success', `已生成「${nextLabel}」并开始下载`)
  } catch (error) {
    mpsTip('error', error.message || '生成下月失败')
  } finally {
    mineRollingId.value = null
  }
}

async function rollFinalNextMonth(row) {
  const fileId = row?.file_id
  if (!fileId) {
    mpsTip('warning', '无效的文件记录')
    return
  }
  const sourcePeriod = row.period || row.sheet_name || collectPeriod.value
  const sourceLabel = periodLabelOf(sourcePeriod)
  let nextLabel = '下一月'
  let nextPeriod = ''
  const m = String(sourcePeriod || '').match(/^(\d{4})-(\d{1,2})$/)
  if (m) {
    const y = Number(m[1])
    const mo = Number(m[2])
    const next = mo === 12 ? { y: y + 1, m: 1 } : { y, m: mo + 1 }
    nextLabel = `${next.y}年${next.m}月`
    nextPeriod = `${next.y}-${String(next.m).padStart(2, '0')}`
  }
  const kind = row.source_label || row.mode_label || '产销表'
  const isEdited = row.source_type === 'edited_upload'
    || row.file_category === 'model_prod_sales_edited'
  const destHint = isEdited ? '手改区' : '直接生成区'
  try {
    await ElMessageBox.confirm(
      `将根据「${sourceLabel}」这份${kind}，滚动生成「${nextLabel}」并写入${destHint}（同时下载）。\n\n`
        + '漂移范围：项目、汇总、各产销xxxx。\n'
        + '规则：按标准表头标签对齐列；项目近窗平移，新进近窗月列数量÷4 拆四周（良率/周期/厂别比例原样）；'
        + '公式按旧列→新列重写列引用（含跨表），行号不变；历史周列按新月版本默认折叠。\n\n'
        + '是否继续？',
      '生成下月产销表',
      {
        confirmButtonText: '生成',
        cancelButtonText: '取消',
        type: 'info',
        customClass: 'mps-header-confirm-box',
        zIndex: MPS_MSGBOX_Z
      }
    )
  } catch {
    return
  }
  finalRollingId.value = fileId
  try {
    // 后端 DeferredResult：挂起到真正入库完成才返回；刷新中断等待不影响后台任务
    const res = await rollModelProdSalesFinalNextMonth(fileId)
    const meta = res?.data || {}
    const savedPeriod = meta.period || nextPeriod
    const savedLabel = meta.period_label || nextLabel
    if (savedPeriod) {
      collectPeriod.value = savedPeriod
    }
    await Promise.all([
      refreshStepExport(),
      refreshStepRollup().catch(() => {}),
      refreshStepConfirm().catch(() => {})
    ])
    if (meta.file_id) {
      await downloadMetaFile(meta, { silent: true }).catch(() => {})
    }
    const warnings = Array.isArray(meta.warnings) ? meta.warnings : []
    if (warnings.length > 0) {
      await ElMessageBox.alert(
        buildBnDpAlertHtml(warnings, { lead: '请核对' }),
        '存在[瓶颈投产-物料 > 投产计划-DP]',
        {
          type: 'error',
          dangerouslyUseHTMLString: true,
          confirmButtonText: '知道了',
          confirmButtonClass: 'mps-bn-dp-confirm-ok',
          customClass: 'mps-bn-dp-confirm-box',
          zIndex: MPS_MSGBOX_Z
        }
      )
    } else {
      mpsTip('success', meta.message || `已生成「${savedLabel}」并写入${destHint}`)
    }
  } catch (error) {
    const msg = String(error?.message || '')
    const aborted = error?.code === 'ECONNABORTED'
      || /timeout|超时|network|abort|取消|中断/i.test(msg)
    if (aborted) {
      mpsTip('info', '请求已中断，生成下月仍在后台继续，请稍后刷新列表查看')
    } else {
      mpsTip('error', msg || '生成下月失败')
    }
  } finally {
    finalRollingId.value = null
  }
}

async function onPublicFilePicked(event) {
  const file = event.target?.files?.[0]
  const sheetName = pendingPublicSheet.value
  resetInput(event.target)
  pendingPublicSheet.value = ''
  if (!file) return
  if (blockUploadIfFeishuInApp()) return
  if (!sheetName) {
    mpsTip('warning', '请先选择要上传的公共坑位')
    return
  }
  publicUploading.value = true
  try {
    const res = await uploadModelProdSalesPublic(file, sheetName)
    if (Array.isArray(res?.data?.slots)) {
      publicSheets.value = res.data.slots
    } else {
      await refreshMetas()
    }
    mpsTip('success', res?.data?.message || res?.message || `坑位「${sheetName}」上传成功`)
  } catch (error) {
    const msg = error?.message || '公共坑位上传失败'
    if (msg.includes('【缺少必需 Sheet】') || /未找到.*PCS_DP_DETAIL/i.test(msg)) {
      try {
        await ElMessageBox.alert(msg, '缺少必需 Sheet：PCS_DP_DETAIL', {
          type: 'error',
          confirmButtonText: '知道了',
          dangerouslyUseHTMLString: false
        })
      } catch (_) {
        /* 用户关闭弹窗 */
      }
    } else {
      mpsTip('error', msg)
    }
  } finally {
    publicUploading.value = false
  }
}

async function onMasterFilePicked(event) {
  const file = event.target?.files?.[0]
  resetInput(event.target)
  if (!file) return
  if (blockUploadIfFeishuInApp()) return
  masterUploading.value = true
  try {
    const res = await uploadModelProdSalesMaster(file)
    const meta = res?.data
    if (meta?.file_id) {
      masterFiles.value = [meta, ...masterFiles.value.filter(row => row.file_id !== meta.file_id)]
      openGenerateTemplateAfterUpload(meta)
      mpsTip('success', '项目信息上传成功，请选择月版本生成模板')
    } else {
      await refreshMetas()
      mpsTip('success', '项目信息上传成功')
    }
  } catch (error) {
    mpsTip('error', error.message || '项目信息上传失败')
  } finally {
    masterUploading.value = false
  }
}

function openMasterHistoryDrawer() {
  masterHistoryVisible.value = true
}

const exportHistoryRows = computed(() => {
  return [...(historyRows.value || [])].sort((a, b) => {
    const ta = String(a?.upload_time || '')
    const tb = String(b?.upload_time || '')
    return tb.localeCompare(ta)
  })
})

async function openExportHistoryDrawer() {
  exportHistoryVisible.value = true
  if (!authenticated.value || backendOnline.value === false) {
    return
  }
  try {
    await refreshStepExport()
  } catch {
    // 列表打不开时仍保留已加载的记录
  }
}

function openGenerateTemplateAfterUpload(meta) {
  pendingGenMasterFileId.value = meta?.file_id || null
  genTemplateAggregate.value = false
  genTemplateAfterUpload.value = true
  genTemplateMode.value = 'master'
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateVisible.value = true
}

function onGenTemplateDialogClosed() {
  genTemplateAfterUpload.value = false
}

async function downloadMasterDateTemplate(row) {
  const fileId = row?.file_id || masterMeta.value?.file_id || null
  pendingGenMasterFileId.value = fileId
  genTemplateAggregate.value = false
  genTemplateAfterUpload.value = false
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateMode.value = fileId ? 'master' : 'empty'
  genTemplateVisible.value = true
}

function openAggregateMasterDateTemplate() {
  if (!masterRows.value.length) {
    mpsTip('warning', '请先上传至少一份项目信息')
    return
  }
  pendingGenMasterFileId.value = null
  genTemplateAggregate.value = true
  genTemplateAfterUpload.value = false
  genTemplateMode.value = 'master'
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateVisible.value = true
}

function openEmptyMasterDateTemplate() {
  pendingGenMasterFileId.value = null
  genTemplateAggregate.value = false
  genTemplateAfterUpload.value = false
  genTemplateMode.value = 'empty'
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateVisible.value = true
}

async function ensurePeriodBundle({ download = false, fileIds = [] } = {}) {
  if (!collectPeriod.value) {
    throw new Error('请先选择目标月')
  }
  if (!periodOverviewRows.value.length) {
    throw new Error(`「${periodLabelOf(collectPeriod.value)}」尚无个人产销数据`)
  }
  if (!Array.isArray(fileIds) || !fileIds.length) {
    throw new Error('请至少勾选一份本月个人数据文件')
  }
  integratingPeriod.value = true
  try {
    let res = await integrateModelProdSalesPeriod(collectPeriod.value, false, fileIds)
    let meta = res?.data
    if (meta?.need_header_confirm) {
      integratingPeriod.value = false
      const detail = formatHeaderFileIssues(meta.header_file_issues)
      try {
        await ElMessageBox.confirm(
          `「${meta.period_label || periodLabelOf(collectPeriod.value)}」有上传 Excel 的表头与该月标准表头不一致。\n\n${detail}\n\n是否仍按标准表头去集成数据？`,
          '表头不一致',
          {
            type: 'warning',
            confirmButtonText: '按标准表头集成',
            cancelButtonText: '取消',
            customClass: 'mps-header-confirm-box',
            zIndex: MPS_MSGBOX_Z
          }
        )
      } catch {
        return null
      }
      integratingPeriod.value = true
      res = await integrateModelProdSalesPeriod(collectPeriod.value, true, fileIds)
      meta = res?.data
    }
    if (meta?.need_header_confirm) {
      mpsTip('warning', meta.message || '表头不一致，已取消')
      return null
    }
    await refreshMetas().catch(() => {})
    const bundleId = meta?.file_id || periodBundlesSorted.value[0]?.file_id || null
    if (!bundleId) {
      throw new Error('中间集成未生成，请确认该月已有个人上传')
    }
    selectedBundleFileId.value = bundleId
    if (download && meta?.file_id && !meta?.reused) {
      await downloadMetaFile(meta)
    }
    return { bundleId, reused: !!meta?.reused, message: meta?.message || '' }
  } finally {
    integratingPeriod.value = false
  }
}

function formatHeaderFileIssues(list) {
  if (!Array.isArray(list) || !list.length) {
    return '（未返回明细）'
  }
  const lines = []
  list.slice(0, 8).forEach((item, idx) => {
    const name = item.file_name || `文件#${item.file_id || idx + 1}`
    const user = item.uploader_username ? `（${item.uploader_username}）` : ''
    const issues = Array.isArray(item.header_issues) ? item.header_issues.slice(0, 3) : []
    lines.push(`${idx + 1}. ${name}${user}`)
    issues.forEach(issue => {
      lines.push(`   - ${issue}`)
    })
    if (Array.isArray(item.header_issues) && item.header_issues.length > 3) {
      lines.push(`   - ……另有 ${item.header_issues.length - 3} 处`)
    }
  })
  if (list.length > 8) {
    lines.push(`……另有 ${list.length - 8} 个文件未列出`)
  }
  return lines.join('\n')
}

async function integratePeriod() {
  try {
    const selected = await chooseExportFiles('formula')
    if (!selected?.length) {
      return
    }
    const result = await ensurePeriodBundle({ download: true, fileIds: selected })
    if (result?.bundleId) {
      mpsTip('success', result.message || `${bundleNameOf(collectPeriod.value)} 已生成`)
    }
  } catch (error) {
    mpsTip('error', error.message || '月集成失败')
  }
}

async function exportFinal(mode) {
  if (!(await probeBackend())) {
    mpsTip('error', 'POI 后端未连接')
    return
  }
  const selected = await chooseExportFiles(mode)
  if (!selected?.length) {
    return
  }
  exportMode.value = mode
  startExportTimer()
  try {
    const ensured = await ensurePeriodBundle({ download: false, fileIds: selected })
    if (!ensured?.bundleId) {
      return
    }
    exporting.value = true
    refreshStepExport().catch(() => {})
    const res = await exportModelProdSalesFinal({
      mode,
      bundleFileId: ensured.bundleId
    })
    lastResult.value = res?.data || null
    if (lastResult.value?.period) {
      collectPeriod.value = lastResult.value.period
    }
    if (lastResult.value?.file_id) {
      await downloadMetaFile(lastResult.value, { silent: true })
    }
    await refreshPanelOutput().catch(() => {})
    const modeLabel = dpExportModeLabel(mode)
    const periodLabel = periodLabelOf(lastResult.value?.period || collectPeriod.value)
    const fileName = lastResult.value?.file_name
    const detail = fileName
      ? `文件「${fileName}」已开始下载，也可在「产销表产出 · 直接生成区」再次下载。`
      : '生成完成，请到「产销表产出 · 直接生成区」查看。'
    const warnings = Array.isArray(lastResult.value?.warnings) ? lastResult.value.warnings : []
    // 先停表、关进度条，再弹成功框（避免弹窗期间计时仍在走）
    stopExportTimer()
    exporting.value = false
    exportMode.value = ''
    if (warnings.length > 0) {
      await ElMessageBox.alert(
        buildBnDpAlertHtml(warnings, { lead: '请核对' }),
        '存在[瓶颈投产-物料 > 投产计划-DP]',
        {
          type: 'error',
          dangerouslyUseHTMLString: true,
          confirmButtonText: '知道了',
          confirmButtonClass: 'mps-bn-dp-confirm-ok',
          customClass: 'mps-bn-dp-confirm-box',
          zIndex: MPS_MSGBOX_Z
        }
      )
    } else {
      await ElMessageBox.alert(
        `「${periodLabel}」${modeLabel}已生成成功。\n${detail}`,
        '生成成功',
        {
          type: 'success',
          confirmButtonText: '知道了',
          customClass: 'mps-export-success-box',
          zIndex: MPS_MSGBOX_Z
        }
      )
    }
  } catch (error) {
    mpsTip('error', error.message || '导出失败')
  } finally {
    stopExportTimer()
    exporting.value = false
    exportMode.value = ''
  }
}

function toggleRollupSource(fileId, checked) {
  const id = fileId
  if (id == null) return
  const next = [...rollupSelectedFileIds.value]
  const idx = next.indexOf(id)
  if (checked) {
    if (idx < 0) next.push(id)
  } else if (idx >= 0) {
    next.splice(idx, 1)
  }
  rollupSelectedFileIds.value = next
}

function rollupSelectedCountOf(rows) {
  const list = Array.isArray(rows) ? rows : []
  const selected = new Set(rollupSelectedFileIds.value)
  return list.filter(row => selected.has(row?.file_id)).length
}

function rollupOrderIndexOf(fileId) {
  const idx = rollupSelectedFileIds.value.indexOf(fileId)
  return idx >= 0 ? idx + 1 : '—'
}

/** 默认顺序：已确认表自上而下 */
function buildDefaultRollupOrder(ids = null) {
  const selected = new Set(
    Array.isArray(ids) ? ids : rollupSelectedFileIds.value
  )
  const ordered = []
  rollupConfirmedSourceRows.value.forEach(row => {
    if (row?.file_id != null && selected.has(row.file_id)) ordered.push(row.file_id)
  })
  return ordered
}

function resetRollupOrderDefault() {
  rollupSelectedFileIds.value = buildDefaultRollupOrder()
}

function toggleRollupSide(side, checked) {
  const rows = side === 'edited'
    ? rollupEditedSourceRows.value
    : (side === 'confirmed' ? rollupConfirmedSourceRows.value : rollupAutoSourceRows.value)
  const sideIds = rows.map(row => row.file_id).filter(id => id != null)
  const sideSet = new Set(sideIds)
  const kept = rollupSelectedFileIds.value.filter(id => !sideSet.has(id))
  if (!checked) {
    rollupSelectedFileIds.value = kept
    return
  }
  const next = [...kept]
  sideIds.forEach(id => {
    if (!next.includes(id)) next.push(id)
  })
  rollupSelectedFileIds.value = next
}

async function refreshStepConfirm() {
  if (!collectPeriod.value) {
    confirmedTableRows.value = []
    myConfirmedMeta.value = { confirmed: false }
    return
  }
  const period = collectPeriod.value
  const [mineRes, sourcesRes] = await Promise.all([
    getModelProdSalesConfirmedMe(period).catch(error => ({ __error: error })),
    getModelProdSalesRollupSources(period).catch(error => ({ __error: error }))
  ])
  if (period !== collectPeriod.value) return
  if (!sourcesRes?.__error) {
    const sources = Array.isArray(sourcesRes?.data) ? sourcesRes.data : []
    rollupSourceChoices.value = sources
    confirmedTableRows.value = sources.filter(row =>
      row?.source_type === 'confirmed' || row?.file_category === 'model_prod_sales_confirmed'
    )
  }
  if (!mineRes?.__error) {
    myConfirmedMeta.value = mineRes?.data || { confirmed: false }
  }
  if (sourcesRes?.__error) throw sourcesRes.__error
  if (mineRes?.__error) throw mineRes.__error
}

async function refreshPanelConfirm() {
  if (!authenticated.value || panelConfirmRefreshing.value) return
  panelConfirmRefreshing.value = true
  try {
    if (!(await probeBackend())) {
      mpsTip('error', '后端未连接，无法刷新')
      return
    }
    await refreshStepConfirm()
    await patchPageRevisionBaseline(['confirm', 'rollup'])
  } catch (error) {
    mpsTip('error', error?.message || '刷新确认区失败')
  } finally {
    panelConfirmRefreshing.value = false
  }
}

async function doConfirmRow(row) {
  if (!row?.file_id) {
    mpsTip('warning', '请选择要确认的产销表')
    return
  }
  if (!canConfirmRow(row)) {
    mpsTip('warning', confirmRowTitle(row) || '无法确认')
    return
  }
  confirming.value = true
  confirmingFileId.value = row.file_id
  try {
    if (!(await probeBackend())) {
      mpsTip('error', 'POI 后端未连接')
      return
    }
    const res = await confirmModelProdSales(row.file_id)
    mpsTip('success', res?.message || res?.data?.message || '已确认，已进入第五步')
    await Promise.all([refreshStepConfirm(), refreshStepRollup()])
    await patchPageRevisionBaseline(['confirm', 'rollup'])
  } catch (error) {
    await showHeaderOrGenericError(error, '确认失败')
  } finally {
    confirming.value = false
    confirmingFileId.value = null
  }
}

async function doUnconfirmRow(row) {
  if (!canUnconfirmRow(row)) {
    mpsTip('warning', '只能取消本人的确认')
    return
  }
  confirming.value = true
  unconfirmingFileId.value = row?.file_id ?? null
  try {
    if (!(await probeBackend())) {
      mpsTip('error', 'POI 后端未连接')
      return
    }
    const res = await unconfirmModelProdSales(collectPeriod.value)
    mpsTip('success', res?.message || res?.data?.message || '已取消确认')
    await Promise.all([refreshStepConfirm(), refreshStepRollup()])
    await patchPageRevisionBaseline(['confirm', 'rollup'])
  } catch (error) {
    mpsTip('error', error?.message || '取消确认失败')
  } finally {
    confirming.value = false
    unconfirmingFileId.value = null
  }
}

function moveRollupOrder(fileId, delta) {
  const next = [...rollupSelectedFileIds.value]
  const idx = next.indexOf(fileId)
  if (idx < 0) return
  const target = idx + delta
  if (target < 0 || target >= next.length) return
  const tmp = next[idx]
  next[idx] = next[target]
  next[target] = tmp
  rollupSelectedFileIds.value = next
}

function onRollupDialogClosed() {
  rollupSelectedFileIds.value = []
  rollupDialogTip.value = ''
  rollupDialogTipType.value = 'error'
}

async function openRollupDialog(mode = 'formula') {
  if (!mpsIsPageManager.value) {
    mpsTip('warning', '仅管理用户可执行产销汇总')
    return
  }
  if (!(await probeBackend())) {
    mpsTip('error', 'POI 后端未连接')
    return
  }
  if (!collectPeriod.value) {
    mpsTip('warning', '请先选择目标月')
    return
  }
  rollupDialogMode.value = mode === 'data' ? 'data' : 'formula'
  try {
    const res = await getModelProdSalesRollupSources(collectPeriod.value)
    rollupSourceChoices.value = Array.isArray(res?.data) ? res.data : []
    rollupSelectedFileIds.value = buildDefaultRollupOrder(
      rollupSourceChoices.value.map(r => r.file_id).filter(id => id != null)
    )
    rollupDialogTip.value = ''
    rollupDialogVisible.value = true
  } catch (error) {
    mpsTip('error', error.message || '加载可选产销表失败')
  }
}

function escapeMpsHtml(text) {
  return String(text ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

/** 与手改上传共用的瓶颈超限标红弹窗正文（文案保持简洁） */
function buildBnDpAlertHtml(warnings, opts = {}) {
  const list = Array.isArray(warnings) ? warnings : []
  const maxShow = 10
  const lead = opts.lead || '请核对'
  const items = list.slice(0, maxShow).map((w, i) =>
    `<li><span class="mps-bn-dp-idx">${i + 1}</span>${escapeMpsHtml(w)}</li>`
  ).join('')
  const more = list.length > maxShow
    ? `<p class="mps-bn-dp-more">另有 ${list.length - maxShow} 处未列出</p>`
    : ''
  return (
    `<div class="mps-bn-dp-confirm-body">` +
      `<div class="mps-bn-dp-banner">` +
        `<div class="mps-bn-dp-banner-title">瓶颈投产超限 · ${list.length} 处</div>` +
      `</div>` +
      `<p class="mps-bn-dp-lead">${escapeMpsHtml(lead)}</p>` +
      `<ol class="mps-bn-dp-list">${items}</ol>` +
      more +
    `</div>`
  )
}

function buildBnDpConfirmHtml(warnings) {
  return buildBnDpAlertHtml(warnings, { lead: '请核对' })
}

async function confirmBnDpUploadOrCancel(meta) {
  const warnings = Array.isArray(meta?.warnings) ? meta.warnings : []
  try {
    await ElMessageBox.confirm(
      buildBnDpConfirmHtml(warnings),
      '存在[瓶颈投产-物料 > 投产计划-DP]',
      {
        type: 'error',
        dangerouslyUseHTMLString: true,
        distinguishCancelAndClose: true,
        confirmButtonText: '仍要上传',
        cancelButtonText: '取消上传',
        confirmButtonClass: 'mps-bn-dp-confirm-ok',
        cancelButtonClass: 'mps-bn-dp-confirm-cancel',
        customClass: 'mps-bn-dp-confirm-box',
        zIndex: MPS_MSGBOX_Z
      }
    )
    return true
  } catch {
    return false
  }
}

async function finishRollupEditedUpload(meta) {
  setActiveDialogTip('success', meta?.message || '手改产销表已上传')
  const refreshed = await getModelProdSalesRollupSources(collectPeriod.value)
  rollupSourceChoices.value = Array.isArray(refreshed?.data) ? refreshed.data : []
  if (meta?.file_id && !rollupSelectedFileIds.value.includes(meta.file_id)) {
    rollupSelectedFileIds.value = [...rollupSelectedFileIds.value, meta.file_id]
  }
  await patchPageRevisionBaseline(['rollup'])
  await showFormulaWarningsIfAny(meta?.formula_warnings)
}

/** 月格/Total 未用公式：仅提示，不阻断 */
async function showFormulaWarningsIfAny(warnings) {
  const list = Array.isArray(warnings) ? warnings.filter(Boolean) : []
  if (!list.length) return
  const maxShow = 12
  const items = list.slice(0, maxShow).map((w, i) =>
    `<li><span class="mps-bn-dp-idx">${i + 1}</span>${escapeMpsHtml(w)}</li>`
  ).join('')
  const more = list.length > maxShow
    ? `<p class="mps-bn-dp-more">另有 ${list.length - maxShow} 处未列出</p>`
    : ''
  const html =
    `<div class="mps-bn-dp-confirm-body">` +
      `<div class="mps-bn-dp-banner">` +
        `<div class="mps-bn-dp-banner-title">月格 / Total 建议用公式 · ${list.length} 处</div>` +
      `</div>` +
      `<p class="mps-bn-dp-lead">不影响上传。生成时月=SUM(四周)、Total=SUM(各月)；手改可写常数，但汇总列更建议保留公式。</p>` +
      `<ol class="mps-bn-dp-list">${items}</ol>` +
      more +
    `</div>`
  try {
    await ElMessageBox.alert(html, '月格/Total 公式提示', {
      type: 'warning',
      dangerouslyUseHTMLString: true,
      confirmButtonText: '知道了',
      customClass: 'mps-bn-dp-confirm-box',
      zIndex: MPS_MSGBOX_Z
    })
  } catch {
    /* ignore */
  }
}

async function onRollupEditedUpload(event) {
  const input = event?.target
  const file = input?.files?.[0]
  resetInput(input)
  if (!file) return
  if (blockUploadIfFeishuInApp()) return
  if (!(await probeBackend())) {
    setActiveDialogTip('error', 'POI 后端未连接')
    return
  }
  rollupUploading.value = true
  rollupDialogTip.value = ''
  try {
    let res = await uploadModelProdSalesRollupSource(file, collectPeriod.value, false)
    let meta = res?.data
    if (meta?.need_bn_dp_confirm) {
      rollupUploading.value = false
      const ok = await confirmBnDpUploadOrCancel(meta)
      if (!ok) {
        setActiveDialogTip('warning', '已取消上传（存在瓶颈投产超限）')
        return
      }
      rollupUploading.value = true
      res = await uploadModelProdSalesRollupSource(file, collectPeriod.value, true)
      meta = res?.data
    }
    await finishRollupEditedUpload(meta)
  } catch (error) {
    await showRollupHeaderOrError(error, '上传手改产销表失败')
  } finally {
    rollupUploading.value = false
  }
}

async function confirmRollup() {
  if (!rollupSelectedFileIds.value.length) {
    setActiveDialogTip('warning', '请至少勾选一份产销表')
    return
  }
  rollupDialogVisible.value = false
  startRollupTimer()
  rollupping.value = true
  refreshStepRollup().catch(() => {})
  try {
    const res = await rollupModelProdSales(
      collectPeriod.value,
      rollupSelectedFileIds.value,
      rollupDialogMode.value
    )
    lastRollupResult.value = res?.data || null
    await refreshStepRollup()
    await patchPageRevisionBaseline(['rollup'])
    if (lastRollupResult.value?.file_id) {
      await downloadMetaFile(lastRollupResult.value, { silent: true })
    }
    mpsTip('success', res?.message || '汇总完成')
    await showFormulaWarningsIfAny(lastRollupResult.value?.formula_warnings)
  } catch (error) {
    await showRollupHeaderOrError(error, '汇总失败')
  } finally {
    stopRollupTimer()
    rollupping.value = false
  }
}

async function showRollupHeaderOrError(error, fallback) {
  await showHeaderOrGenericError(error, fallback)
}

/** 表头/业务错误：弹窗打开时写在弹窗内 tip；否则整页 tip（抬高层级） */
async function showHeaderOrGenericError(error, fallback) {
  const raw = String(error?.message || fallback || '操作失败')
  // 已是「目标月选错了… / 该文件的表头不对」等完整文案时不再加前缀
  if (/目标月选错|建议改选|该文件的表头不对/.test(raw)) {
    setActiveDialogTip('error', raw)
    return
  }
  const isHeader = /表头|缺列|多了不该有|Sheet|标准模板|产销数据模板|缺少「项目」|缺少「项目汇总」/.test(raw)
  const msg = isHeader && !raw.startsWith('表头不对') && !raw.startsWith('该文件的表头不对')
    ? `该文件的表头不对：${raw}`
    : raw
  setActiveDialogTip('error', msg)
}

async function downloadMetaFile(meta, options = {}) {
  if (!meta?.file_id) {
    mpsTip('warning', '没有可下载的文件')
    return
  }
  try {
    await downloadModelProdSalesFile(meta.file_id, meta.file_name)
    if (!options.silent) {
      mpsTip('success', '已开始下载')
    }
  } catch (error) {
    mpsTip('error', error.message || '下载失败')
  }
}

/** 行内「Excel」预览先隐藏。改成 true 即恢复按钮，打开逻辑仍在。 */
const showExcelPreview = false

function openExcelPreview(meta, options = {}) {
  if (!meta?.file_id) {
    mpsTip('warning', '没有可查看的文件')
    return
  }
  const query = new URLSearchParams({ fileId: String(meta.file_id), source: 'mps' })
  const name = meta.file_name || meta.sheet_name || ''
  if (name) query.set('name', name)
  if (options.edit) {
    query.set('edit', '1')
    const period = meta.period || collectPeriod.value || ''
    if (period) query.set('period', period)
  }
  window.open(`/budget/viewer.html?${query.toString()}`, '_blank', 'noopener')
}

function onHandEditSaved(event) {
  if (!event || event.key !== 'mps-hand-edit-saved' || !event.newValue) return
  refreshPanelOutput().catch(() => {})
  mpsTip('success', '已保存到手改产销表')
}

async function deleteUploadedMeta(meta, scope = '') {
  if (!meta?.file_id) {
    mpsTip('warning', '没有可删除的文件')
    return
  }
  if ((scope === 'history' || scope === 'edited') && isAlreadyConfirmedSource(meta)) {
    mpsTip('warning', '该文件已确认，请先到第五步「取消确认」后再删除')
    return
  }
  const name = meta.file_name || meta.sheet_name || `#${meta.file_id}`
  const scopeLabel = {
    public: '公共坑位文件',
    master: '项目信息模板',
    personal: '个人产销数据',
    bundle: '中间集成',
    history: '导出历史',
    edited: '手改产销表',
    rollup: '产销终表'
  }[scope] || '文件'
  try {
    await ElMessageBox.confirm(
      `确认删除${scopeLabel}「${name}」？删除后不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', zIndex: MPS_MSGBOX_Z }
    )
  } catch {
    return
  }
  try {
    const res = await deleteModelProdSalesFile(meta.file_id)
    if (scope === 'public' && Array.isArray(res?.data?.slots)) {
      publicSheets.value = res.data.slots
    } else if (scope === 'master') {
      masterFiles.value = masterFiles.value.filter(row => row.file_id !== meta.file_id)
    } else if (scope === 'personal') {
      personalFiles.value = personalFiles.value.filter(row => row.file_id !== meta.file_id)
      periodOverview.value = periodOverview.value.filter(row => row.file_id !== meta.file_id)
    } else if (scope === 'bundle') {
      personalBundles.value = personalBundles.value.filter(row => row.file_id !== meta.file_id)
    } else if (scope === 'history') {
      historyRows.value = historyRows.value.filter(row => row.file_id !== meta.file_id)
      // 后端软删公式/数据时会级联同月同人中间集成
      const period = meta.period || meta.sheet_name
      const uploader = meta.uploader_username
      if (period && uploader) {
        personalBundles.value = personalBundles.value.filter(row =>
          !((row.period || row.sheet_name) === period && row.uploader_username === uploader)
        )
      }
      if (lastResult.value?.file_id === meta.file_id) {
        lastResult.value = null
      }
    } else if (scope === 'edited') {
      rollupSourceChoices.value = rollupSourceChoices.value.filter(row => row.file_id !== meta.file_id)
      rollupSelectedFileIds.value = rollupSelectedFileIds.value.filter(id => id !== meta.file_id)
    } else if (scope === 'rollup') {
      rollupHistoryRows.value = rollupHistoryRows.value.filter(row => row.file_id !== meta.file_id)
      if (lastRollupResult.value?.file_id === meta.file_id) {
        lastRollupResult.value = null
      }
    } else {
      await refreshMetas()
    }
    mpsTip('success', '已删除')
  } catch (error) {
    mpsTip('error', error.message || '删除失败')
  }
}

async function downloadPublicTemplate(row) {
  if (!row?.sheet_name) return
  try {
    await downloadModelProdSalesPublicTemplate(row.sheet_name)
    mpsTip('success', '模板已开始下载')
  } catch (error) {
    mpsTip('error', error.message || '下载模板失败')
  }
}

async function downloadMasterTemplate() {
  try {
    await downloadModelProdSalesMasterTemplate()
    mpsTip('success', '项目信息模板已开始下载')
  } catch (error) {
    mpsTip('error', error.message || '下载模板失败')
  }
}

async function confirmGenerateTemplate() {
  const aggregateAll = !!genTemplateAggregate.value
  const headerOnly = !aggregateAll && genTemplateMode.value === 'empty'
  const fileId = headerOnly || aggregateAll
    ? null
    : (pendingGenMasterFileId.value || masterMeta.value?.file_id)
  if (!headerOnly && !aggregateAll && !fileId) {
    mpsTip('warning', '请先上传项目信息，或改选「空模板（仅表头）」')
    return
  }
  if (aggregateAll && !masterRows.value.length) {
    mpsTip('warning', '请先上传至少一份项目信息')
    return
  }
  if (!genTemplatePeriod.value) {
    mpsTip('warning', '请选择月版本')
    return
  }
  genTemplateLoading.value = true
  try {
    const dl = await downloadModelProdSalesMasterDateTemplate(
      yearsParam(),
      fileId,
      genTemplatePeriod.value,
      headerOnly,
      aggregateAll
    )
    collectPeriod.value = genTemplatePeriod.value
    onCollectPeriodChange()
    genTemplateVisible.value = false
    genTemplateAfterUpload.value = false
    const label = periodLabelOf(genTemplatePeriod.value)
    const kind = headerOnly
      ? '空表头产销数据模板'
      : aggregateAll
        ? '汇总版产销数据模板'
        : '产销数据模板'
    await ElMessageBox.alert(
      `「${label}」${kind}已生成成功，并且已经下载。`,
      '已生成成功',
      {
        type: 'success',
        confirmButtonText: '知道了',
        customClass: 'mps-export-success-box',
        zIndex: MPS_MSGBOX_Z
      }
    )
  } catch (error) {
    mpsTip('error', error.message || '生成产销数据模板失败')
  } finally {
    genTemplateLoading.value = false
  }
}
</script>

<style scoped>
/* 整体密度对齐截图：12px 字号 + 紧间距 */
.mps-page {
  --mps-fs: 12px;
  --mps-fs-sm: 11px;
  --mps-fs-title: 13px;
  --mps-gap: 6px;
  --mps-pad: 6px 8px;
  --mps-btn-h: 24px;
  --mps-ctrl-h: 24px;
  --mps-radius: 8px;
  --paper-radius-lg: 10px;
  --paper-radius-md: 8px;
  --paper-radius-sm: 6px;
  --paper-shadow: 0 2px 8px rgba(80, 60, 30, 0.06);
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 100%;
  overflow: hidden;
  font-size: var(--mps-fs);
  line-height: 1.4;
}

.mps-page :deep(.paper-btn),
.mps-page .paper-btn {
  padding: 0 10px !important;
  height: var(--mps-btn-h);
  min-height: var(--mps-btn-h);
  font-size: var(--mps-fs) !important;
  line-height: calc(var(--mps-btn-h) - 2px);
  border-radius: var(--mps-radius);
  box-shadow: none;
}

.mps-page :deep(.paper-btn--primary:hover:not(:disabled)),
.mps-page .paper-btn--primary:hover:not(:disabled) {
  transform: none;
}

.mps-page :deep(.paper-link),
.mps-page .paper-link {
  font-size: var(--mps-fs);
}

.mps-page :deep(.paper-result),
.mps-page .paper-result {
  margin-top: 6px;
  border-radius: var(--mps-radius);
  box-shadow: none;
}

.mps-page :deep(.paper-result-bar),
.mps-page .paper-result-bar {
  padding: 4px 8px;
  font-size: var(--mps-fs-sm);
}

.mps-page :deep(.el-input__wrapper),
.mps-page :deep(.el-date-editor .el-input__wrapper) {
  min-height: var(--mps-ctrl-h) !important;
  height: var(--mps-ctrl-h);
  padding: 0 8px;
}

.mps-page :deep(.el-input__inner) {
  height: var(--mps-ctrl-h);
  line-height: var(--mps-ctrl-h);
  font-size: var(--mps-fs);
}

.mps-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 4px 6px 6px;
  box-sizing: border-box;
  overflow: hidden;
}

.mps-layout {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  align-items: stretch;
  gap: 6px;
}

/* 浮在内容区右上角，不单独占一行 */
.mps-page-guide-fab {
  position: absolute;
  top: 8px;
  right: 8px;
  z-index: 8;
}

.mps-content {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  overflow-x: hidden;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}

.mps-modules {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  padding: 0 0 4px;
}

.mps-module {
  min-width: 0;
  min-height: 0;
  height: auto;
  width: fit-content;
  max-width: 100%;
  align-self: flex-start;
  display: flex;
  flex-direction: column;
  padding: 6px 8px 8px !important;
  box-sizing: border-box;
  background: #f5f6f8 !important;
  scroll-margin-top: 4px;
  border-color: #e4e7ec !important;
  border-radius: var(--mps-radius) !important;
  box-shadow: none !important;
}

/* 前三步（及同用 --half 的卡片）统一宽度，避免随内容一宽一窄 */
.mps-module--half {
  --mps-half-card-w: min(900px, 100%);
  width: var(--mps-half-card-w);
  max-width: 100%;
  box-sizing: border-box;
  align-self: flex-start;
  overflow-x: auto;
}

.mps-module--full {
  width: 100%;
  max-width: 100%;
}

.mps-module.mps-module--full {
  width: 100%;
  max-width: 100%;
  align-self: stretch;
}

.mps-module--output {
  border-color: #e4e7ec !important;
  background: #f5f6f8 !important;
}

.mps-title-tools--wide {
  width: auto;
  min-width: var(--mps-title-col-w, 118px);
  max-width: none;
}

.mps-title-tools--with-action {
  width: auto;
  min-width: 0;
  max-width: none;
  gap: 4px;
}

.mps-title-side-btn {
  flex: 0 0 auto;
  height: 22px !important;
  min-width: 2.8em;
  padding: 0 8px !important;
  font-size: var(--mps-fs-sm) !important;
  line-height: 20px;
}

.mps-headers-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.mps-headers-toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
}

.mps-headers-count {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.mps-headers-section {
  margin-bottom: 16px;
}

.mps-headers-section:last-child {
  margin-bottom: 0;
}

.mps-headers-section-title {
  font-size: 13px;
  font-weight: 700;
  color: #1f2329;
  margin-bottom: 8px;
}

.mps-headers-table-wrap {
  overflow-x: auto;
  border: 1px solid #d9d9d9;
  background: #fff;
}

.mps-headers-table {
  border-collapse: collapse;
  table-layout: auto;
  min-width: 100%;
  font-size: 12px;
  line-height: 1.3;
}

.mps-headers-table th,
.mps-headers-table td {
  border: 1px solid #d9d9d9;
  padding: 6px 10px;
  white-space: nowrap;
  text-align: center;
  vertical-align: middle;
}

.mps-headers-table th {
  background: #f5f6f8;
  color: #606266;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.mps-headers-table td {
  color: #1f2329;
  background: #fff;
}

.mps-headers-row-label {
  position: sticky;
  left: 0;
  z-index: 1;
  background: #f5f6f8 !important;
  color: #606266 !important;
  font-weight: 700;
  text-align: left !important;
  min-width: 5.5em;
}

.mps-headers-colno {
  font-variant-numeric: tabular-nums;
  color: #606266 !important;
  background: #fafafa !important;
}

.mps-headers-group {
  color: #5b6b7c !important;
  background: #f7f9fb !important;
  font-size: 11px;
}

.mps-headers-sample-row td {
  border-top: 2px solid #c5ccd6;
}

.mps-headers-sample {
  color: #3d6b40 !important;
  background: #f3faf3 !important;
  font-variant-numeric: tabular-nums;
}

.mps-headers-sample.is-sample-merge {
  background: #e8f5e9 !important;
  font-weight: 600;
  vertical-align: middle;
}

.mps-headers-sample.is-sample-split {
  background: #f3faf3 !important;
  font-weight: 400;
}

.mps-headers-sample-note {
  margin-top: 2px;
  font-size: 11px;
  font-weight: 400;
  color: #6b7280;
  white-space: normal;
  line-height: 1.25;
  max-width: 9em;
}

.mps-headers-select {
  min-width: 4.5em;
  border: 1px solid #d0d5dd;
  border-radius: 4px;
  padding: 2px 4px;
  background: #fff;
  font-size: 12px;
}

.mps-headers-name-input {
  width: 100%;
  min-width: 4.5em;
  max-width: 10em;
  box-sizing: border-box;
  border: 1px solid #d0d5dd;
  border-radius: 4px;
  padding: 2px 6px;
  background: #fff;
  font-size: 12px;
  text-align: center;
}

.mps-headers-name-cell {
  background: #fffef5 !important;
}

.mps-headers-table td.is-hidden-col {
  background: #f3f4f6;
}

.mps-headers-table td.is-visible-col {
  background: #fff;
}

.mps-headers-table td.is-merge {
  color: #b88230;
  background: #fff8e6;
}

.mps-headers-table td.is-split {
  color: #2f6b4f;
  background: #f0faf4;
}

.mps-panel-subtitle {
  margin: 0;
  font-size: var(--mps-fs);
  font-weight: 700;
  color: #1f2329;
  letter-spacing: 0.01em;
}

.mps-action-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 2px;
}

.mps-action-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 8px;
  min-width: 0;
  width: 100%;
}

.mps-action-row .mps-head-btn,
.mps-action-row .paper-btn {
  flex: 0 0 auto;
  min-width: 6.5em;
}

.mps-action-hint {
  flex: 1 1 12em;
  min-width: 0;
  color: #8a8276;
  font-size: var(--mps-fs-sm);
  line-height: 1.35;
}

.mps-action-hint--solo {
  margin: 2px 0 6px;
  flex: none;
}

.mps-panel-head--stack {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  width: 100%;
  max-width: 100%;
  margin-bottom: 4px;
}

.mps-panel-head.mps-panel-head--stack {
  display: flex !important;
  flex-direction: column;
  align-items: flex-start;
  justify-content: flex-start;
  gap: 4px;
  width: 100%;
  max-width: 100%;
  grid-template-columns: unset;
}

.mps-module-toolbar {
  display: flex;
  flex-direction: row;
  flex-wrap: nowrap;
  align-items: center;
  gap: 6px;
  width: max-content;
  max-width: 100%;
  min-width: 0;
}

.mps-module-toolbar .mps-head-btn {
  flex: 0 0 auto;
}

.mps-module-toolbar .mps-period-slot {
  flex: 0 0 auto;
}

.mps-stack--output-inner {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  flex: 1;
}

.mps-output-block {
  min-width: 0;
  max-width: 100%;
  padding: 4px 6px 6px;
  border-radius: var(--mps-radius);
  border: 1px solid #e4e7ec;
  background: #fafbfc;
  overflow-x: auto;
}

.mps-output-block--optional {
  border-style: dashed;
  background: #f7f8fa;
}

.mps-table-block--tight {
  width: fit-content;
  max-width: 100%;
}

.mps-title-tools {
  width: var(--mps-title-col-w, 118px);
  min-width: var(--mps-title-col-w, 118px);
  display: flex;
  align-items: center;
  flex-shrink: 0;
}

.mps-refresh-slot {
  width: var(--mps-refresh-col-w, 4.8em);
  min-width: var(--mps-refresh-col-w, 4.8em);
  display: flex;
  align-items: center;
  flex-shrink: 0;
}

.mps-refresh-slot .mps-head-btn {
  width: 100%;
  min-width: 0;
}

.mps-period-slot {
  width: var(--mps-period-slot-w, 132px);
  min-width: var(--mps-period-slot-w, 132px);
  max-width: var(--mps-period-slot-w, 132px);
  height: var(--mps-ctrl-h);
  display: flex;
  align-items: center;
  box-sizing: border-box;
  overflow: hidden;
}

.mps-period-slot :deep(.el-date-editor.mps-period-picker),
.mps-period-slot :deep(.el-date-editor) {
  width: 100% !important;
  max-width: 100% !important;
}

.mps-period-slot--empty {
  visibility: hidden;
  pointer-events: none;
}

.mps-head-btn {
  box-sizing: border-box;
  flex: 0 0 auto;
  min-width: 5.5em;
  height: var(--mps-btn-h);
  padding: 0 8px;
  font-size: var(--mps-fs);
  line-height: calc(var(--mps-btn-h) - 2px);
  text-align: center;
  white-space: nowrap;
}

.mps-stack {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.mps-stack--tight {
  gap: 4px;
}

.mps-stack--parallel {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 6px;
  align-items: stretch;
  min-width: 0;
}

.mps-stack--parallel > .mps-panel {
  min-width: 0;
  overflow: hidden;
}

/* 必须写在 .mps-stack 之后，否则会被 flex 列布局覆盖 */
.mps-stack.mps-stack--output-split {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 6px;
  align-items: start;
  min-width: 0;
  width: 100%;
}

.mps-stack.mps-stack--output-split > .mps-output-block {
  width: 100%;
  max-width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

.mps-output-stage {
  padding: 10px 12px 12px;
  border-radius: 12px;
  border: 2px solid #d4b896;
  background: linear-gradient(180deg, #fff9f0 0%, #f5ebe0 100%);
  box-shadow: 0 2px 10px rgba(155, 112, 58, 0.1);
}

.mps-output-stage-head {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  flex-wrap: wrap;
  gap: 10px 14px;
  margin-bottom: 8px;
  padding-bottom: 6px;
  border-bottom: 1px dashed #d9c4a8;
}

.mps-output-stage-title {
  font-size: 14px;
  font-weight: 700;
  color: #6b4e24;
  letter-spacing: 0.02em;
}

.mps-output-stage-mark {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 650;
  color: #8a6a3e;
  padding: 3px 10px;
  border-radius: 999px;
  border: 1px solid #dcc9ad;
  background: rgba(255, 253, 248, 0.9);
  white-space: nowrap;
}

.mps-stack--output > .mps-panel--output {
  border-color: #e4e7ec;
  background: #fafbfc;
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.04);
}

.mps-panel--output .mps-panel-title {
  font-weight: 700;
  color: #141414;
}

.mps-panel--output .paper-result-bar {
  background: #eef0f3;
  border-color: #e4e7ec;
}

.mps-panel--generate {
  border-color: #e4e7ec !important;
  background: #f5f6f8 !important;
}

.mps-panel--master,
.mps-panel--generate {
  width: var(--mps-half-card-w, min(900px, 100%));
  max-width: 100%;
  align-self: flex-start;
  flex: 0 0 auto;
  min-height: 0;
  box-sizing: border-box;
}

.mps-panel--master .mps-panel-head--left,
.mps-panel--generate .mps-panel-head--left {
  width: 100%;
  max-width: 100%;
}

.mps-panel--generate .mps-progress {
  width: 100%;
  max-width: 100%;
}

.mps-gen-field-row {
  justify-content: flex-start;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.mps-header-issues--dialog {
  margin-bottom: 10px;
}

.mps-bridge-tag--accent {
  border-color: #c9a87c;
  border-style: solid;
  background: #f3e6d4;
  color: #6b4e24;
  font-size: 12px;
  padding: 3px 12px;
}

.mps-bridge {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin: 2px 0;
}

.mps-bridge-arrow {
  color: var(--paper-primary, #b8956a);
  font-size: 14px;
  line-height: 1;
}

.mps-bridge-tag {
  padding: 2px 10px;
  border-radius: 999px;
  border: 1px dashed #c9b89a;
  background: #faf6ef;
  font-size: 11px;
  font-weight: 650;
  color: #8a6a3e;
  line-height: 1.4;
  white-space: nowrap;
}

.mps-join-action {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 4px 0 2px;
}

.mps-join-arrows {
  display: flex;
  flex-direction: column;
  align-items: center;
  color: var(--paper-primary, #b8956a);
  font-size: 13px;
  line-height: 1.05;
}

.mps-join-btn {
  min-width: 96px;
  height: 34px;
  padding: 0 18px;
  font-weight: 650;
}

.mps-join-action--inline {
  flex-direction: row;
  justify-content: flex-start;
  padding: 0 2px 4px;
}

.mps-panel-head--compact {
  margin-bottom: 8px;
}

.mps-optional-badge {
  margin-left: 6px;
  padding: 1px 6px;
  border-radius: 999px;
  border: 1px dashed #c9b89a;
  background: #faf6ef;
  font-size: 10px;
  font-weight: 650;
  color: #8a8276;
  line-height: 1.4;
}

.mps-panel--optional {
  border-style: dashed;
}

.mps-title-tools .mps-panel-title {
  display: inline;
}

.paper-btn.is-disabled,
label.paper-btn.is-disabled {
  opacity: 0.55;
  pointer-events: none;
  cursor: not-allowed;
}

.mps-alert {
  flex-shrink: 0;
}

.mps-flow {
  flex: 0 0 148px;
  width: 148px;
  align-self: stretch;
  padding: 4px 4px !important;
  overflow: auto;
  position: sticky;
  top: 0;
  max-height: 100%;
  border-radius: var(--mps-radius) !important;
  box-shadow: none !important;
}

.mps-flow-track {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0;
}

.mps-flow-item {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  width: 100%;
  min-width: 0;
}

.mps-flow-node {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-width: 0;
  margin: 0;
  padding: 3px 5px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.mps-flow-node:hover {
  background: var(--paper-hover-bg);
  border-color: var(--paper-border);
}

.mps-flow-item.is-open .mps-flow-node {
  background: var(--paper-primary-soft);
  border-color: rgba(184, 149, 106, 0.35);
}

.mps-flow-no {
  flex: 0 0 18px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  border: 1px solid var(--paper-border);
  background: var(--paper-input-bg);
  color: var(--paper-text-secondary);
  font-size: 11px;
  font-weight: 600;
  line-height: 16px;
  text-align: center;
}

.mps-flow-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.mps-flow-text strong {
  color: var(--paper-text);
  font-size: var(--mps-fs);
  font-weight: 600;
  line-height: 1.2;
  white-space: normal;
}

.mps-flow-text span {
  color: var(--paper-text-tertiary);
  font-size: 10px;
  line-height: 1.3;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.mps-flow-config {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed var(--paper-border, #e6ddd0);
}

.mps-flow-config-btn {
  appearance: none;
  width: 100%;
  border: 1px solid var(--paper-border, #e6ddd0);
  border-radius: 8px;
  padding: 10px 12px;
  background: var(--paper-muted-bg, #faf4ea);
  color: var(--paper-text, #2c2820);
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  text-align: center;
}

.mps-flow-config-btn:hover {
  background: var(--paper-hover-bg, #f5ebe0);
  border-color: var(--paper-primary, #b8956a);
  color: var(--paper-primary-strong, #a67c52);
}

.mps-plant-config-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 80px;
  margin-top: 12px;
}

.mps-plant-config-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mps-plant-config-idx {
  width: 22px;
  flex: none;
  text-align: center;
  color: var(--paper-text-secondary, #6b6458);
  font-size: 12px;
}

.mps-plant-config-del,
.mps-plant-config-move {
  flex: none;
  padding: 6px 10px !important;
}

.mps-plant-config-add {
  align-self: flex-start;
}

.mps-flow-arrow {
  margin: 0 0 0 10px;
  color: var(--paper-primary);
  font-size: 10px;
  opacity: 0.55;
  user-select: none;
  line-height: 1;
}

.mps-flow-item.is-done .mps-flow-no {
  border-color: var(--paper-primary);
  background: linear-gradient(180deg, #d4b896 0%, var(--paper-primary) 100%);
  color: #fff;
}

/* 进度「当前步」只标序号，不铺选中底色（选中底色仅 is-open） */
.mps-flow-item.is-current:not(.is-done):not(.is-open) .mps-flow-no {
  border-color: var(--paper-primary-strong);
  box-shadow: 0 0 0 3px rgba(184, 149, 106, 0.18);
  color: var(--paper-primary-strong);
  font-weight: 700;
}

.mps-flow-item.is-open .mps-flow-no {
  border-color: var(--paper-primary-strong);
  box-shadow: 0 0 0 3px rgba(184, 149, 106, 0.18);
  color: var(--paper-primary-strong);
  font-weight: 700;
  background: var(--paper-input-bg);
}

.mps-flow-item.is-open.is-done .mps-flow-no {
  background: linear-gradient(180deg, #d4b896 0%, var(--paper-primary) 100%);
  color: #fff;
}

.mps-flow-item.is-open .mps-flow-text strong {
  color: var(--paper-primary-strong);
}

.mps-drawer-body {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 14px;
  box-sizing: border-box;
}

.mps-drawer-simple {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 12px;
}

.mps-drawer-export {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 12px;
  width: 100%;
  min-height: 0;
  flex: 1;
}

.mps-drawer-lead {
  margin: 0;
  color: var(--paper-text-secondary);
  font-size: 13px;
  line-height: 1.6;
}

.mps-drawer-list {
  margin: 0;
  padding-left: 18px;
  color: var(--paper-text);
  font-size: 13px;
  line-height: 1.7;
}

.mps-drawer-section-title {
  margin: 0 0 6px;
  color: var(--paper-text);
  font-size: 13px;
  font-weight: 600;
}

.mps-drawer-table :deep(.mps-row-ops) {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 6px;
  justify-content: flex-start;
}

.mps-drawer-table :deep(.mps-row-btn) {
  white-space: nowrap;
}

.mps-drawer-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  margin-top: 4px;
  width: 100%;
}

.mps-drawer-actions--row {
  flex-direction: row;
  flex-wrap: wrap;
  align-items: center;
}

.mps-drawer-actions .paper-btn {
  width: auto;
  min-width: 120px;
  justify-content: center;
}

.mps-drawer-note {
  margin: 0;
  color: var(--paper-text-tertiary);
  font-size: 12px;
  line-height: 1.5;
}

.mps-drawer-note code {
  font-size: 12px;
  padding: 0 4px;
  border-radius: 4px;
  background: #f3ebe0;
  color: #6b4e24;
}

.mps-drawer-ol {
  margin: 0 0 10px;
  padding-left: 18px;
  color: var(--paper-text);
  font-size: 13px;
  line-height: 1.7;
}

.mps-drawer-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 16px;
  margin: 0 0 4px;
  font-size: 13px;
  color: var(--paper-text-secondary);
}

.mps-drawer-years {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 4px;
}

.mps-drawer-years .mps-year-select {
  flex: 1;
  max-width: 360px;
}

/* 抽屉 append-to-body 后 :deep 无效，改用全局类名 */
</style>

<style>
/* 机种产销：表头/单元格收紧，行内不换行 */
.mps-page .el-table.paper-table .el-table__header th.el-table__cell,
.mps-page .el-table.mps-history-table .el-table__header th.el-table__cell,
.mps-flow-drawer .el-table.paper-table .el-table__header th.el-table__cell,
.mps-gen-dialog .el-table.paper-table .el-table__header th.el-table__cell {
  padding: 1px 5px !important;
  height: 22px !important;
  line-height: 16px !important;
  vertical-align: middle !important;
  background: #eef0f3 !important;
  color: #3d3d3d !important;
  font-size: 11px !important;
  font-weight: 650;
  white-space: nowrap !important;
}

.mps-page .el-table.paper-table .el-table__header th.el-table__cell .cell,
.mps-page .el-table.mps-history-table .el-table__header th.el-table__cell .cell,
.mps-flow-drawer .el-table.paper-table .el-table__header th.el-table__cell .cell,
.mps-gen-dialog .el-table.paper-table .el-table__header th.el-table__cell .cell {
  line-height: 16px !important;
  min-height: 16px !important;
  white-space: nowrap !important;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mps-page .el-table.paper-table .el-table__body td.el-table__cell,
.mps-page .el-table.mps-history-table .el-table__body td.el-table__cell,
.mps-flow-drawer .el-table.paper-table .el-table__body td.el-table__cell,
.mps-gen-dialog .el-table.paper-table .el-table__body td.el-table__cell {
  padding: 1px 5px !important;
  height: 24px !important;
  line-height: 16px !important;
  font-size: 12px !important;
  white-space: nowrap !important;
}

.mps-page .el-table.paper-table .el-table__body td.el-table__cell .cell,
.mps-page .el-table.mps-history-table .el-table__body td.el-table__cell .cell,
.mps-flow-drawer .el-table.paper-table .el-table__body td.el-table__cell .cell,
.mps-gen-dialog .el-table.paper-table .el-table__body td.el-table__cell .cell {
  line-height: 16px !important;
  white-space: nowrap !important;
}

/* 纸金变量：抽屉 teleport 到 body，脱离 .paper-warm-root */
.mps-flow-drawer.el-drawer {
  --paper-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --paper-surface: #fffdf8;
  --paper-input-bg: #fffcf6;
  --paper-muted-bg: #faf4ea;
  --paper-bar-bg: #faf6ee;
  --paper-hover-bg: #f5ebe0;
  --paper-text: #2c2820;
  --paper-text-secondary: #6b6458;
  --paper-text-tertiary: #9a9286;
  --paper-primary: #b8956a;
  --paper-primary-strong: #a67c52;
  --paper-primary-soft: rgba(184, 149, 106, 0.16);
  --paper-primary-gradient: linear-gradient(180deg, #c9a87c 0%, #b8956a 100%);
  --paper-border: #e6ddd0;
  --paper-shadow-primary: 0 1px 2px rgba(140, 100, 50, 0.25);
  --paper-radius-sm: 8px;
  --paper-radius-md: 12px;
  background: var(--paper-surface);
  width: min(96vw, 1200px) !important;
  max-width: 1200px;
  font-family: var(--paper-font);
  color: var(--paper-text);
}

.mps-flow-drawer .el-drawer__header {
  margin-bottom: 12px;
  padding: 16px 20px 12px;
  border-bottom: 1px solid var(--paper-border);
  color: var(--paper-text);
}

.mps-flow-drawer .el-drawer__title {
  font-size: 16px;
  font-weight: 600;
  color: var(--paper-text);
}

.mps-flow-drawer .el-drawer__body {
  padding: 8px 20px 20px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  height: calc(100% - 60px);
  box-sizing: border-box;
}

.mps-flow-drawer .paper-btn {
  appearance: none;
  border: none;
  border-radius: var(--paper-radius-sm);
  padding: 8px 18px;
  font-family: var(--paper-font);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  line-height: 1.2;
}

.mps-flow-drawer .paper-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.mps-flow-drawer .paper-btn--primary {
  background: var(--paper-primary-gradient);
  color: #fffdf8;
  box-shadow: var(--paper-shadow-primary);
}

.mps-flow-drawer .paper-btn--ghost {
  background: #fffdf8;
  color: var(--paper-primary-strong);
  border: 1px solid var(--paper-border);
}

.mps-flow-drawer .paper-btn--soft {
  background: var(--paper-muted-bg);
  color: var(--paper-text-secondary);
  border: 1px solid var(--paper-border);
}

.mps-flow-drawer .paper-link {
  color: var(--paper-text-tertiary);
  font-family: var(--paper-font);
}

.mps-flow-drawer .paper-link:hover {
  color: var(--paper-primary-strong);
}

.mps-flow-drawer .paper-table {
  --el-table-border-color: var(--paper-border);
  --el-table-header-bg-color: var(--paper-muted-bg);
  --el-table-row-hover-bg-color: var(--paper-bar-bg);
  --el-table-bg-color: var(--paper-surface);
  --el-table-tr-bg-color: var(--paper-surface);
  --el-table-text-color: var(--paper-text);
  --el-table-header-text-color: var(--paper-text-secondary);
  border-radius: 8px;
  overflow: hidden;
}

.mps-flow-drawer .paper-table .el-table__body td.el-table__cell {
  border-color: var(--paper-border);
  padding: 2px 6px;
}

.mps-flow-drawer .paper-input :is(.el-input__wrapper, .el-textarea__inner) {
  border: 1px solid var(--paper-border);
  border-radius: var(--paper-radius-md);
  background: var(--paper-input-bg);
  color: var(--paper-text);
  box-shadow: none;
}

.mps-flow-drawer .paper-input :is(.el-input__wrapper.is-focus, .el-textarea__inner:focus) {
  border-color: var(--paper-primary);
  box-shadow: 0 0 0 3px var(--paper-primary-soft);
}

/* 弹窗必须高于抽屉（抽屉 z=2000） */
.mps-gen-dialog-modal.el-overlay,
.mps-guide-dialog-modal.el-overlay {
  z-index: 3400 !important;
}

/* 弹窗内 tip：跟弹窗同层，不抢整页顶栏 */
.mps-dialog-tip {
  margin: 0 0 12px;
  padding: 8px 10px;
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.55;
  white-space: pre-line;
  word-break: break-word;
}
.mps-dialog-tip.is-error {
  background: #fef3f2;
  border: 1px solid #fecdca;
  color: #b42318;
}
.mps-dialog-tip.is-warning {
  background: #fffaeb;
  border: 1px solid #fedf89;
  color: #b54708;
}
.mps-dialog-tip.is-success {
  background: #ecfdf3;
  border: 1px solid #abefc6;
  color: #067647;
}
.mps-dialog-tip.is-info {
  background: #f7f1e8;
  border: 1px solid #e6ddd0;
  color: #6b6458;
}

.mps-header-confirm-box {
  --el-color-primary: #b8956a;
  max-width: min(720px, 92vw);
}

.mps-header-confirm-box .el-message-box__title {
  color: #b42318;
  font-weight: 700;
}

.mps-header-confirm-box .el-message-box__message {
  white-space: pre-line;
  line-height: 1.65;
}

.mps-bn-dp-confirm-box {
  --el-color-primary: #c62828;
  width: min(640px, 94vw);
  max-width: 94vw;
  padding-bottom: 8px;
  border: 2px solid #e53935;
  box-shadow: 0 12px 40px rgba(198, 40, 40, 0.22);
}

.mps-bn-dp-confirm-box .el-message-box__header {
  padding-bottom: 6px;
}

.mps-bn-dp-confirm-box .el-message-box__title {
  color: #b71c1c;
  font-weight: 800;
  font-size: 18px;
  letter-spacing: 0.02em;
}

.mps-bn-dp-confirm-box .el-message-box__status {
  color: #e53935 !important;
}

.mps-bn-dp-confirm-box .el-message-box__message {
  padding-left: 0;
  max-height: min(52vh, 420px);
  overflow: auto;
}

.mps-bn-dp-confirm-body {
  font-size: 13px;
  line-height: 1.55;
  color: #3d2c2c;
}

.mps-bn-dp-banner {
  margin: 0 0 12px;
  padding: 12px 14px;
  border-radius: 8px;
  background: linear-gradient(135deg, #ffebee 0%, #ffcdd2 55%, #ef9a9a 100%);
  border: 1px solid #e57373;
}

.mps-bn-dp-banner-title {
  font-size: 16px;
  font-weight: 800;
  color: #b71c1c;
}

.mps-bn-dp-banner-sub {
  margin-top: 4px;
  font-size: 12px;
  color: #7f1d1d;
}

.mps-bn-dp-lead {
  margin: 0 0 10px;
  font-weight: 600;
  color: #5c2121;
}

.mps-bn-dp-list {
  margin: 0;
  padding: 0;
  list-style: none;
  border: 1px solid #f0b4b4;
  border-radius: 8px;
  background: #fff8f8;
  overflow: hidden;
}

.mps-bn-dp-list li {
  display: flex;
  gap: 8px;
  padding: 8px 10px;
  border-bottom: 1px solid #f5d0d0;
  font-size: 12px;
  word-break: break-all;
}

.mps-bn-dp-list li:last-child {
  border-bottom: 0;
}

.mps-bn-dp-idx {
  flex: 0 0 auto;
  min-width: 1.4em;
  font-weight: 800;
  color: #c62828;
}

.mps-bn-dp-more {
  margin: 10px 0 0;
  font-size: 12px;
  color: #8a4a4a;
}

.mps-bn-dp-confirm-box .mps-bn-dp-confirm-ok {
  background: #c62828 !important;
  border-color: #b71c1c !important;
  font-weight: 700;
}

.mps-bn-dp-confirm-box .mps-bn-dp-confirm-cancel {
  color: #5c2121;
  font-weight: 600;
  border-color: #e57373;
}

.mps-export-success-box {
  --el-color-primary: #b8956a;
}

.mps-export-success-box .el-message-box__message {
  white-space: pre-line;
  line-height: 1.6;
}

.mps-header-error-box {
  --el-color-primary: #b42318;
  max-width: min(720px, 92vw);
}

.mps-header-error-box .el-message-box__title {
  color: #b42318;
  font-weight: 700;
}

.mps-header-error-box .el-message-box__message {
  white-space: pre-line;
  line-height: 1.65;
  font-size: 13px;
  color: #5c564c;
  word-break: break-word;
}

/* teleport 弹窗：补齐纸金变量，避免按钮变成纯文字 */
.mps-gen-dialog.el-dialog {
  --paper-primary: #b8956a;
  --paper-primary-strong: #a67c52;
  --paper-primary-gradient: linear-gradient(180deg, #c9a87c 0%, #b8956a 100%);
  --paper-primary-soft: rgba(184, 149, 106, 0.14);
  --paper-border: #e6ddd0;
  --paper-text: #2c2820;
  --paper-text-secondary: #6b6458;
  --paper-text-tertiary: #9a9286;
  --paper-muted-bg: #f7f1e8;
  --paper-hover-bg: #f3ebe0;
  --paper-radius-sm: 8px;
  --paper-font: inherit;
  --paper-shadow-primary: 0 1px 2px rgba(140, 100, 50, 0.25);
}

.mps-gen-dialog .el-dialog__footer {
  padding-top: 8px;
}

.mps-gen-dialog .mps-dialog-footer {
  display: flex;
  justify-content: flex-start;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.mps-gen-dialog .mps-dialog-lead {
  margin: 0 0 10px;
  color: #6b6458;
  font-size: 13px;
  line-height: 1.55;
}

.mps-gen-dialog .mps-select-files-tools {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-start;
  gap: 12px;
  margin: 0 0 10px;
}

.mps-gen-dialog .mps-select-files-tools .paper-link {
  appearance: none;
  border: none;
  background: none;
  padding: 0;
  font-size: 13px;
  color: #9a9286;
  cursor: pointer;
}

.mps-gen-dialog .mps-select-files-tools .paper-link:hover {
  color: #a67c52;
}

.mps-gen-dialog .mps-select-files-count {
  color: #9a9286;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.mps-gen-dialog .paper-btn {
  appearance: none;
  border: none;
  border-radius: 8px;
  padding: 8px 18px;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  line-height: 1.2;
}

.mps-gen-dialog .paper-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.mps-gen-dialog .paper-btn--primary {
  background: linear-gradient(180deg, #c9a87c 0%, #b8956a 100%);
  color: #fffdf8;
  box-shadow: 0 1px 2px rgba(140, 100, 50, 0.25);
}

.mps-gen-dialog .paper-btn--ghost {
  background: #fffdf8;
  color: #a67c52;
  border: 1px solid #e6ddd0;
}

.mps-gen-dialog .paper-btn--soft {
  background: #f7f1e8;
  color: #6b6458;
  border: 1px solid #e6ddd0;
}

.mps-gen-dialog .mps-drawer-lead {
  margin: 0;
  color: #6b6458;
  font-size: 13px;
  line-height: 1.55;
}

.mps-gen-dialog .mps-file-name {
  margin-left: 8px;
  color: #9a9286;
  font-size: 12px;
}
</style>

<style scoped>
.mps-panel {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  padding: 6px 8px !important;
}

.mps-panel--collect,
.mps-panel--bottom {
  flex: 0 0 auto;
  max-height: none;
  overflow: visible;
}

.mps-bottom {
  flex: 1 1 auto;
  min-height: 140px;
}

.mps-panel--master,
.mps-panel--generate {
  width: var(--mps-half-card-w, min(900px, 100%));
  max-width: 100%;
  align-self: flex-start;
  flex: 0 0 auto;
  min-height: 0;
  box-sizing: border-box;
}

.mps-panel--master .mps-panel-head--left,
.mps-panel--generate .mps-panel-head--left {
  width: 100%;
  max-width: 100%;
}

.mps-panel-head--left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-start;
  gap: 4px 8px;
  width: 100%;
  max-width: 100%;
}

.mps-panel-head--left .mps-actions {
  justify-self: unset;
}

.mps-panel-head {
  --mps-title-col-w: 132px;
  --mps-refresh-col-w: 6.2em;
  --mps-period-slot-w: 156px;
  display: grid;
  grid-template-columns: var(--mps-title-col-w) var(--mps-refresh-col-w) var(--mps-period-slot-w) max-content;
  column-gap: 16px;
  align-items: center;
  justify-content: start;
  justify-items: start;
  margin-bottom: 6px;
  flex-shrink: 0;
  width: max-content;
  max-width: 100%;
}

.mps-panel-head.mps-panel-head--left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-start;
  gap: 10px 14px;
  width: 100%;
  max-width: 100%;
  grid-template-columns: unset;
}

.mps-panel-head.mps-panel-head--left .mps-title-tools,
.mps-panel-head.mps-panel-head--left .mps-period-slot,
.mps-panel-head.mps-panel-head--left .mps-actions {
  flex: 0 0 auto;
}

.mps-panel-head.mps-panel-head--left .mps-period-slot {
  width: var(--mps-period-slot-w);
  min-width: var(--mps-period-slot-w);
  max-width: var(--mps-period-slot-w);
}

.mps-tool-hint {
  margin: 0;
  padding: 0 2px 2px;
  font-size: 12px;
  line-height: 1.45;
  color: var(--paper-text-tertiary, #9a9286);
}

.mps-title-with-detail {
  display: inline-flex;
  align-items: center;
  flex-wrap: nowrap;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  box-sizing: border-box;
  margin: 0;
  padding: 5px 8px 5px 10px;
  border: 1px solid var(--paper-border, #e6ddd0);
  border-radius: 8px;
  background: #efe6d8;
  color: inherit;
  font: inherit;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
  white-space: nowrap;
}

.mps-title-with-detail--inline {
  width: auto;
  flex-shrink: 0;
  padding: 4px 8px 4px 10px;
}

.mps-title-with-detail--inline .mps-output-stage-title {
  margin: 0;
}

.mps-title-with-detail:hover {
  background: #e8dcc8;
  border-color: #d9cbb8;
}

.mps-title-with-detail:focus-visible {
  outline: 2px solid rgba(184, 149, 106, 0.45);
  outline-offset: 1px;
}

.mps-help-icon {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  border: 1px solid #c4b5a0;
  background: #fffdf8;
  color: #6b4f2e;
  font-size: 10px;
  font-weight: 700;
  line-height: 1;
}

.mps-detail-btn {
  flex-shrink: 0;
  padding: 0 8px !important;
  font-size: var(--mps-fs-sm) !important;
  min-height: 22px !important;
  height: 22px !important;
}

.mps-file-name {
  margin-left: 8px;
  color: var(--paper-text-secondary, #6b6458);
  font-size: 12px;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mps-panel-head--stack {
  /* 与上方 .mps-panel-head.mps-panel-head--stack 保持一致，避免被 grid 覆盖 */
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.mps-panel-title {
  margin: 0;
  font-size: var(--mps-fs-title);
  font-weight: 700;
  color: #141414;
  line-height: 1.2;
}

.mps-title-with-detail .mps-panel-title {
  color: #141414;
}

.mps-panel-subtitle {
  margin: 0 0 2px;
  color: #1f2329;
  font-size: var(--mps-fs);
  font-weight: 700;
  line-height: 1.2;
}

/* 标题加深；说明保持；按钮恢复纸金色（勿透出模块灰底） */
.mps-module :deep(.paper-btn--primary) {
  background: linear-gradient(135deg, #c4a574, #b8956a) !important;
  color: #fffdf8 !important;
  border: 1px solid #a67c52 !important;
  box-shadow: none;
  font-weight: 700;
}

.mps-module :deep(.paper-btn--primary:hover:not(:disabled)) {
  background: linear-gradient(135deg, #d0b486, #c4a574) !important;
}

.mps-module :deep(.paper-btn--ghost) {
  background: #fffdf8 !important;
  color: #6b4e24 !important;
  border: 1px solid #d4b896 !important;
  font-weight: 650;
}

.mps-module :deep(.paper-btn--ghost:hover:not(:disabled)) {
  background: #f7efe4 !important;
  border-color: #b8956a !important;
  color: #5a3f1c !important;
}

.mps-module :deep(.paper-btn--soft) {
  background: #f5ebe0 !important;
  color: #5c4528 !important;
  border: 1px solid #e0d0bc !important;
  font-weight: 650;
}

.mps-module :deep(.paper-btn--soft:hover:not(:disabled)) {
  background: #efe4d4 !important;
  color: #4a371f !important;
  border-color: #c9a87c !important;
}

.mps-module :deep(.paper-link) {
  color: #6b4e24;
  font-weight: 650;
}

.mps-module :deep(.mps-row-btn--danger),
.mps-module :deep(.mps-link-danger) {
  color: #b42318 !important;
  border-color: #f0b8b0 !important;
  background: #fffdf8 !important;
}

.mps-module :deep(.mps-row-btn--danger:hover:not(:disabled)) {
  background: #fff5f4 !important;
}

.mps-actions,
.mps-toolbar {
  display: flex;
  flex-wrap: nowrap;
  justify-content: flex-start;
  justify-self: start;
  align-items: center;
  gap: 4px;
  width: max-content;
  max-width: 100%;
  min-width: 0;
}

.mps-panel-head--stack .mps-toolbar {
  justify-content: flex-start;
}

.mps-period-picker {
  width: 132px;
  max-width: 100%;
}

.mps-period-hint {
  margin: 0 0 6px;
  font-size: 11px;
  line-height: 1.45;
  color: var(--paper-text-secondary);
}

.mps-header-issues {
  margin: 0 0 8px;
  padding: 8px 10px;
  border: 1px solid #f0b8b0;
  border-radius: 8px;
  background: #fff5f4;
  color: #b42318;
  font-size: 12px;
  line-height: 1.45;
}

.mps-header-issues-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.mps-header-issues strong {
  display: block;
  margin-bottom: 4px;
}

.mps-header-issues-close {
  flex: 0 0 auto;
  min-width: 24px;
  height: 24px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  color: inherit;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
}

.mps-header-issues-close:hover,
.mps-header-issues-close:focus-visible {
  background: rgba(180, 35, 24, 0.08);
  outline: none;
}

.mps-header-issues ul {
  margin: 0;
  padding-left: 18px;
}

.mps-bundle-block {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--paper-border);
}

.mps-field-label {
  color: var(--paper-text-tertiary);
  font-size: 12px;
  white-space: nowrap;
}

.mps-export-bar {
  display: flex;
  flex-wrap: nowrap;
  align-items: center;
  justify-content: flex-start;
  gap: 8px;
  margin-bottom: 0;
  min-width: 0;
}

.mps-year-select {
  min-width: 160px;
  width: min(240px, 100%);
}

.mps-progress {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 6px 8px;
  margin-top: 10px;
  color: var(--paper-primary-strong);
  font-size: 13px;
  line-height: 1.2;
}

.mps-progress-sec {
  display: inline-block;
  min-width: 0.6em;
  font-size: 100px;
  font-weight: 700;
  line-height: 1;
  color: #e11d48;
  font-variant-numeric: tabular-nums;
}

.mps-result {
  margin-top: 6px;
}

.mps-history {
  margin-top: 4px;
}

.mps-history .paper-result-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.mps-history-count {
  color: var(--paper-text-tertiary);
  font-size: var(--mps-fs-sm);
  font-variant-numeric: tabular-nums;
}

.mps-result-body {
  padding: 4px;
}

.mps-result-body--flush {
  padding: 0;
}

.mps-table-block {
  display: flex;
  flex-direction: column;
  gap: 0;
  width: fit-content;
  max-width: 100%;
  min-width: 0;
  overflow-x: auto;
  overflow-y: hidden;
  box-sizing: border-box;
  border: 1px solid #d0d5dd;
  border-radius: 6px;
  background: #fff;
}

/* 勿拆开 header/body 各自设宽，否则表头列线错位 */
.mps-module :deep(.el-table.paper-table) {
  max-width: 100%;
  --el-table-border-color: #d0d5dd;
  border: none !important;
}

/* 历史表按列宽之和排，操作列只留五个按钮的宽度 */
.mps-module :deep(.el-table.mps-history-table) {
  width: max-content !important;
  max-width: none !important;
  --el-table-border-color: #d0d5dd;
  border: none !important;
}

.mps-history-table :deep(th.mps-col-ops),
.mps-history-table :deep(td.mps-col-ops) {
  width: 272px !important;
  max-width: 272px !important;
}

.mps-history-table :deep(th.mps-col-ops .cell),
.mps-history-table :deep(td.mps-col-ops .cell) {
  padding: 0 6px !important;
  overflow: visible;
  white-space: nowrap !important;
}

.mps-module :deep(.el-table .el-table__header th.el-table__cell),
.mps-module :deep(.el-table .el-table__body td.el-table__cell) {
  vertical-align: middle;
  border-color: #d0d5dd !important;
}

.mps-module .paper-result,
.mps-module .mps-result,
.mps-module .mps-output-block {
  width: fit-content;
  max-width: 100%;
  background: #fafbfc;
  border-color: #e4e7ec;
}

.mps-module .paper-result-bar {
  background: #eef0f3;
  border-color: #e4e7ec;
}

.mps-table-pager {
  display: flex;
  justify-content: flex-end;
  padding: 2px 6px;
  border-top: 1px solid #d0d5dd;
  background: #f7f8fa;
}

.mps-table-pager :deep(.el-pagination) {
  --el-pagination-button-height: 22px;
  --el-pagination-button-width: 22px;
  --el-pagination-font-size: 11px;
  flex-wrap: wrap;
  justify-content: flex-end;
  row-gap: 2px;
}

.mps-table-pager :deep(.el-pagination .el-select) {
  width: 96px;
}

.mps-history-table :deep(.el-table__header th.el-table__cell) {
  font-size: var(--mps-fs-sm);
  letter-spacing: 0.01em;
  background: #eef0f3 !important;
}

.mps-module :deep(.paper-table .el-table__header th.el-table__cell) {
  background: #eef0f3 !important;
}

.mps-history-table :deep(.el-table__body td.el-table__cell) {
  padding: 2px 6px;
}

.mps-history-table :deep(.el-table__row.mps-history-row--latest td.el-table__cell) {
  background: #f3f5f7;
}

.mps-history-table :deep(.el-table__row.mps-history-row--running td.el-table__cell) {
  background: #fff8eb;
}

/* 外框交给 .mps-table-block，去掉 el-table 自带伪边线避免双边框 */
.mps-table-block :deep(.el-table__inner-wrapper::before),
.mps-table-block :deep(.el-table--border::before),
.mps-table-block :deep(.el-table--border::after),
.mps-table-block :deep(.el-table--border .el-table__inner-wrapper::after),
.mps-history-table :deep(.el-table__inner-wrapper::before) {
  display: none !important;
}

.mps-table-block :deep(.el-table--border .el-table__cell) {
  border-right: 1px solid #d0d5dd;
}

.mps-table-block :deep(.el-table--border .el-table__cell:last-child) {
  border-right: none;
}

.mps-table-block :deep(.el-table__body tr:last-child td.el-table__cell) {
  border-bottom: none;
}

.mps-type-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 40px;
  height: 16px;
  padding: 0 5px;
  border-radius: 999px;
  font-size: 10px;
  line-height: 1;
  border: 1px solid transparent;
}

.mps-type-chip--formula {
  color: var(--paper-primary-strong);
  background: rgba(184, 149, 106, 0.12);
  border-color: rgba(184, 149, 106, 0.28);
}

.mps-type-chip--data {
  color: #6b6458;
  background: #f3eee4;
  border-color: #e6ddd0;
}

.mps-type-chip--edited {
  color: #7a5a2e;
  background: rgba(196, 140, 64, 0.14);
  border-color: rgba(196, 140, 64, 0.28);
}

.mps-type-chip--running {
  color: #9a6700;
  background: #fff4d6;
  border-color: #f5d78e;
  min-width: 72px;
}

.mps-hidden-file {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  border: 0;
}

.mps-dialog-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.mps-dialog-toolbar label.paper-btn {
  position: relative;
  cursor: pointer;
}

.mps-dialog-toolbar label.paper-btn.is-disabled {
  opacity: 0.55;
  pointer-events: none;
}

.mps-rollup-split {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  min-width: 0;
}

.mps-rollup-pane {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border: 1px solid #e6ddd0;
  border-radius: 10px;
  background: #fffdf8;
}

.mps-rollup-pane-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.mps-rollup-pane-head strong {
  font-size: 13px;
  color: #6b4e24;
}

.mps-rollup-pane-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mps-rollup-pane-actions label.paper-btn {
  position: relative;
  cursor: pointer;
}

.mps-rollup-pane-actions label.paper-btn.is-disabled {
  opacity: 0.55;
  pointer-events: none;
}

.mps-rollup-total {
  margin-right: auto;
}

.mps-rollup-order {
  margin-top: 12px;
  padding: 10px;
  border: 1px solid #e6ddd0;
  border-radius: 10px;
  background: #fffaf3;
}

.mps-rollup-order-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
  margin-bottom: 8px;
}

.mps-rollup-order-head strong {
  font-size: 13px;
  color: #6b4e24;
}

.mps-rollup-ord {
  font-variant-numeric: tabular-nums;
  color: #8a6a3e;
  font-weight: 650;
}

@media (max-width: 900px) {
  .mps-rollup-split {
    grid-template-columns: 1fr;
  }
}

.mps-file-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.mps-file-cell-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mps-file-cell-tag {
  flex: 0 0 auto;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  color: var(--paper-primary-strong);
  background: rgba(184, 149, 106, 0.14);
}

.mps-file-cell-tag--running {
  color: #9a6700;
  background: #fff4d6;
}

.mps-row-ops--links {
  gap: 12px;
}

.mps-link-danger {
  color: #b42318 !important;
}

.mps-link-danger:hover:not(:disabled) {
  color: #912018 !important;
}

.paper-link:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}


.mps-hidden-input {
  display: none;
}

.mps-row-ops {
  display: inline-flex;
  flex-wrap: nowrap;
  align-items: center;
  justify-content: flex-start;
  gap: 4px;
  padding: 0;
  white-space: nowrap;
}

.mps-row-btn {
  height: 20px !important;
  padding: 0 5px !important;
  font-size: var(--mps-fs-sm) !important;
  line-height: 18px !important;
  border-radius: 4px;
  white-space: nowrap;
}

.mps-row-btn--danger {
  color: #b42318 !important;
  border-color: #f0b8b0 !important;
}

.mps-row-btn--danger:hover:not(:disabled) {
  background: #fff5f4 !important;
  border-color: #e8a09a !important;
}

.mps-status-on {
  color: var(--paper-primary-strong);
  font-size: 12px;
}

.mps-status-off {
  color: var(--paper-text-tertiary);
  font-size: 12px;
}

.mps-panel :deep(.paper-btn:disabled),
.mps-panel :deep(.paper-link:disabled) {
  opacity: 0.45;
  cursor: not-allowed;
}

.mps-panel :deep(.paper-table .el-table__body td.el-table__cell) {
  padding: 1px 5px;
}

.mps-panel :deep(.paper-table.el-table--border) {
  --el-table-border-color: #d0d5dd;
}

/* 无 .mps-table-block 包裹时，表格自身保留圆角外框 */
.mps-panel :deep(.paper-table.el-table--border:not(.mps-history-table)) {
  border: 1px solid #d0d5dd !important;
  border-radius: 6px;
  overflow: hidden;
}

.mps-panel :deep(.paper-btn) {
  height: var(--mps-btn-h) !important;
  min-height: var(--mps-btn-h) !important;
  padding: 0 8px !important;
  font-size: var(--mps-fs) !important;
  line-height: calc(var(--mps-btn-h) - 2px) !important;
}

/* Element 控件暖色对齐（日期/下拉） */
.mps-page.paper-warm-root :deep(.paper-input .el-input__wrapper),
.mps-page.paper-warm-root :deep(.paper-input .el-select__wrapper),
.mps-page.paper-warm-root :deep(.paper-input .el-select .el-input__wrapper) {
  background: var(--paper-input-bg);
  box-shadow: 0 0 0 1px var(--paper-border) inset;
  border-radius: 8px;
}

.mps-page.paper-warm-root :deep(.paper-input .el-input__wrapper.is-focus),
.mps-page.paper-warm-root :deep(.paper-input .el-select__wrapper.is-focused),
.mps-page.paper-warm-root :deep(.paper-input .el-select .el-input.is-focus .el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--paper-primary) inset, 0 0 0 3px var(--paper-primary-soft);
}

.mps-page.paper-warm-root :deep(.el-tag) {
  --el-tag-bg-color: var(--paper-primary-soft);
  --el-tag-border-color: rgba(184, 149, 106, 0.35);
  --el-tag-text-color: var(--paper-primary-strong);
}

@media (max-width: 1200px) {
  .mps-module--half {
    width: fit-content;
    max-width: 100%;
  }

  .mps-stack--parallel {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 960px) {
  .mps-layout {
    flex-direction: column;
  }

  .mps-stack.mps-stack--output-split,
  .mps-stack--parallel {
    grid-template-columns: 1fr;
  }

  .mps-modules {
    gap: 12px;
  }

  .mps-module--half,
  .mps-module.mps-module--full {
    width: 100%;
    max-width: 100%;
  }

  .mps-action-row {
    flex-direction: column;
    align-items: stretch;
  }

  .mps-action-row .mps-head-btn,
  .mps-action-row .paper-btn {
    width: 100%;
  }

  .mps-action-hint {
    flex-basis: auto;
  }

  .mps-flow {
    flex: 0 0 auto;
    width: 100%;
    max-height: none;
    position: static;
  }

  .mps-flow-track {
    flex-direction: row;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px;
  }

  .mps-flow-item {
    flex-direction: row;
    align-items: center;
    width: auto;
  }

  .mps-flow-node {
    width: auto;
  }

  .mps-flow-arrow {
    margin: 0 2px;
    transform: rotate(-90deg);
  }

  .mps-panel-head {
    grid-template-columns: var(--mps-title-col-w) var(--mps-refresh-col-w) var(--mps-period-slot-w) max-content;
    width: max-content;
    max-width: 100%;
  }

  .mps-actions,
  .mps-toolbar,
  .mps-export-bar {
    justify-content: flex-start;
    flex-wrap: wrap;
    width: max-content;
  }

  .mps-year-select {
    width: 100%;
    max-width: none;
  }
}

@media (max-width: 640px) {
  .mps-body {
    padding: 8px;
    gap: 8px;
  }

  .mps-modules {
    gap: 10px;
  }

  .mps-panel--master,
  .mps-panel--generate {
    width: 100%;
  }

  .mps-panel--master .mps-panel-head--left,
  .mps-panel--generate .mps-panel-head--left {
    width: 100%;
  }

  .mps-period-picker {
    width: 100%;
  }

  .mps-toolbar .paper-btn {
    flex: 1 1 auto;
    min-width: 110px;
    justify-content: center;
  }
}
</style>

<style>
/* 顶栏对齐 OutTH：矮高度 + 纸金底色；整页上下铺满 */
.mps-paper-theme.fv-auth-shell-page,
.mps-paper-theme .fv-auth-shell,
.mps-paper-theme .fv-auth-shell-body {
  background: #f5f0e6 !important;
  height: 100%;
  min-height: 0;
}
.mps-paper-theme .fv-auth-shell-body {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.mps-paper-theme .page-header {
  background: #fffdf8;
  border-bottom: 1px solid #e6ddd0;
  box-shadow: none;
  padding: 2px 8px;
  min-height: 0;
  gap: 6px;
}
.mps-paper-theme .page-header .header-extra {
  justify-content: flex-end;
  padding: 0 2px 0 0;
}
.mps-header-guide-btn {
  height: 24px;
  padding: 0 10px;
  border: 1px solid #a67c52;
  border-radius: 6px;
  background: linear-gradient(180deg, #c9a87c 0%, #b8956a 100%);
  color: #fff;
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0.02em;
  cursor: pointer;
  box-shadow: none;
}
.mps-header-guide-btn:hover {
  background: linear-gradient(180deg, #d4b48a 0%, #c9a87c 100%);
  color: #fff;
}
.mps-drawer-guide-bar {
  margin: 0 0 12px;
}
.mps-guide-inline {
  align-self: flex-start;
  margin: -2px 0 6px;
  padding: 0;
  border: none;
  background: transparent;
  color: #a67c52;
  font-size: 13px;
  cursor: pointer;
  text-decoration: underline;
}
.mps-guide-inline:hover {
  color: #8b6914;
}
.mps-paper-theme .page-header .title {
  color: #2c2820;
  border-left-color: #b8956a;
  font-size: 13px;
  padding-left: 6px;
  line-height: 1.2;
}
.mps-paper-theme .user-avatar {
  background: linear-gradient(135deg, #b8956a, #c9a87c) !important;
  width: 20px;
  height: 20px;
  font-size: 10px;
}
.mps-paper-theme .user-name {
  color: #6b6458;
  font-size: 12px;
}
.mps-paper-theme .user-trigger {
  padding: 2px 6px 2px 2px;
  gap: 6px;
}
</style>

<style>
/* 月份选择弹出层（teleport 到 body，需全局） */
.el-picker-panel,
.el-date-picker,
.el-select__popper.el-popper {
  --el-datepicker-active-color: #b8956a;
  --el-datepicker-hover-text-color: #a67c52;
  --el-color-primary: #b8956a;
}

/* 弹窗内月份选择器须高于 mps 弹窗（z=3400）与确认框（z=3800） */
.mps-period-picker-popper.el-popper,
.mps-period-picker-popper {
  z-index: 4200 !important;
}

/* 整页 tip 须高于弹窗/确认框/月份面板，避免被挡住或「层级乱」 */
.el-message,
.el-message.mps-page-tip {
  z-index: 4500 !important;
}
</style>
