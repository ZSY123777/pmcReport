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
          <aside class="paper-panel mps-flow" aria-label="产销配置与说明">
            <div class="mps-flow-track">
              <div class="mps-chain-bar mps-chain-bar--side">
                <span class="mps-chain-label">目标月</span>
                <el-date-picker
                  v-model="collectPeriod"
                  type="month"
                  value-format="YYYY-MM"
                  format="YYYY年M月"
                  placeholder="目标月"
                  :clearable="false"
                  :disabled="!authenticated || backendOnline === false"
                  class="mps-chain-period"
                  teleported
                  @change="onCollectPeriodChange"
                />
                <button
                  type="button"
                  class="paper-btn paper-btn--ghost mps-head-btn mps-chain-refresh"
                  :disabled="!authenticated || panelOutputRefreshing || backendOnline === false"
                  @click="refreshPanelOutput"
                >
                  {{ panelOutputRefreshing ? '刷新中...' : '刷新' }}
                </button>
              </div>
                <button
                  type="button"
                  class="mps-flow-config-btn mps-flow-config-btn--gap"
                title="配置产销厂别名称"
                  @click="openPlantConfig"
                >
                  产销配置
                </button>
                    <button
                v-if="authenticated"
                      type="button"
                class="mps-flow-config-btn mps-flow-guide-btn"
                title="逻辑说明"
                @click="openGuide('g-fill')"
              >
                逻辑说明
                    </button>
              <button
                v-if="authenticated"
                type="button"
                class="mps-flow-config-btn"
                :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : '选择本机 Excel，注入宏后下载。不保存记录'"
                :disabled="backendOnline === false || macroInjecting || feishuInAppUploadBlocked"
                @click="pickMacroInjectFile"
              >
                {{ macroInjecting ? '注入中...' : '注入宏' }}
              </button>
              <input
                ref="macroInjectInputRef"
                type="file"
                accept=".xlsx,.xlsm,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,application/vnd.ms-excel.sheet.macroEnabled.12"
                style="display: none"
                @change="onMacroInjectFile"
              />
              <button
                v-if="authenticated && showLocalYearChange"
                type="button"
                class="mps-flow-config-btn"
                :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : '选择本机 Excel，按产销配置年窗出新文件并注入宏。原文件不动，不保存记录'"
                :disabled="backendOnline === false || yearChanging || feishuInAppUploadBlocked"
                @click="pickYearChangeFile"
              >
                {{ yearChanging ? '改年度中...' : '改年度' }}
              </button>
              <input
                v-if="showLocalYearChange"
                ref="yearChangeInputRef"
                type="file"
                accept=".xlsx,.xlsm,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,application/vnd.ms-excel.sheet.macroEnabled.12"
                style="display: none"
                @change="onYearChangeFile"
              />
              <ul class="mps-color-legend mps-color-legend--side">
                <li>
                  <span class="mps-swatch mps-swatch--yellow" aria-hidden="true"></span>
                  <span>黄底：本应是公式，现在是数值</span>
                </li>
                <li>
                  <span class="mps-swatch mps-swatch--red" aria-hidden="true"></span>
                  <span>红底：瓶颈投产大于投产计划</span>
                </li>
              </ul>
            </div>
          </aside>

          <div ref="mpsContentRef" class="mps-content">
            <div class="mps-modules" aria-label="产销步骤">
              <!-- 一、项目信息区 -->
              <section id="mps-mod-master" class="paper-panel mps-panel mps-module mps-module--full mps-panel--master">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('master')"
                    >
                      <h2 class="mps-panel-title">一、项目信息区</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      v-if="false"
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      :disabled="!authenticated || backendOnline === false"
                      @click="openMasterHistoryDrawer"
                    >
                      记录
                    </button>
                  </div>
                </div>
                <div class="mps-action-list mps-action-list--inline">
                  <div class="mps-action-row mps-suite-tools mps-suite-tools--clean">
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-head-btn"
                      :disabled="!authenticated || backendOnline === false || suiteOoOpening"
                      @click="openEmptySuiteSheet"
                    >
                      {{ suiteOoOpening ? '打开中...' : '打开空表并填入' }}
                    </button>
                  </div>
                </div>
                <div v-loading="mySuiteLoading" class="mps-own-suites mps-suite-files">
                  <el-table
                    :data="suiteVersionRows"
                    border
                    size="small"
                    class="paper-table"
                    empty-text="还没有版本，点「打开空表并填入」"
                  >
                    <el-table-column label="" width="92" align="center">
                      <template #default="{ row }">
                        <button
                          type="button"
                          class="paper-btn paper-btn--primary mps-row-btn"
                          :disabled="!authenticated || backendOnline === false"
                          title="按本行版本生成填写模板"
                          @click="openGenerateTemplateForVersion(row)"
                        >
                          生成模板
                        </button>
                      </template>
                    </el-table-column>
                    <el-table-column label="文件名" :width="suiteFileNameColWidth" show-overflow-tooltip>
                      <template #default="{ row }">
                        <span>{{ suiteFileName(row) }}</span>
                        <span v-if="isSuiteVersionCurrent(row)" class="mps-version-current">当前</span>
                      </template>
                    </el-table-column>
                    <el-table-column label="上传时间" width="168">
                      <template #default="{ row }">{{ formatUploadTime(row.created_at || row.updated_at) || '—' }}</template>
                    </el-table-column>
                    <el-table-column label="上传人" width="100" show-overflow-tooltip>
                      <template #default>{{ authUsername || '—' }}</template>
                    </el-table-column>
                    <el-table-column label="条数" width="88" align="right">
                      <template #default="{ row }">{{ row.suite_count || 0 }} 条</template>
                    </el-table-column>
                    <el-table-column label="操作" width="200" align="center">
                      <template #default="{ row }">
                        <div class="mps-suite-file-ops">
                          <el-button link type="primary" :disabled="suiteOoOpening" @click="openSuiteVersion(row, 'edit')">在线编辑</el-button>
                          <el-button link type="primary" @click="downloadSuiteVersion(row)">下载</el-button>
                          <el-button link type="danger" @click="deleteMySuiteVersion(row)">删除</el-button>
                        </div>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </section>

              <!-- 三、生成产销表：仿照项目信息 -->
              <section id="mps-mod-export" class="paper-panel mps-panel mps-module mps-module--half mps-panel--generate">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开生成记录"
                      @click="openExportHistoryDrawer"
                    >
                      <h2 class="mps-panel-title">二、生成产销表</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--soft mps-title-side-btn"
                      :disabled="!authenticated || backendOnline === false"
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
                </div>
                <div v-if="exporting || integratingPeriod" class="mps-progress">
                  <template v-if="exportProgressRows.length">
                    <table class="mps-progress-table">
                      <tbody>
                        <tr v-for="(row, i) in exportProgressRows" :key="i" :class="'is-' + row.status">
                          <td class="mps-progress-ico-cell">
                            <span v-if="row.status === 'done'" class="mps-progress-ico mps-progress-ico--done">✓</span>
                            <span v-else-if="row.status === 'running'" class="mps-progress-ico mps-progress-ico--running"></span>
                            <span v-else class="mps-progress-ico mps-progress-ico--pending"></span>
                          </td>
                          <td class="mps-progress-name">{{ row.name }}</td>
                          <td class="mps-progress-sec-cell">
                            <template v-if="row.status === 'running'">本步 {{ exportStepSec }} 秒</template>
                            <template v-else-if="row.status === 'done'">{{ row.elapsed_sec }} 秒</template>
                            <template v-else>待执行</template>
                          </td>
                        </tr>
                      </tbody>
                    </table>
                    <div class="mps-progress-total">
                      · 已用时
                      <span class="mps-progress-sec">{{ exportElapsedSec }}</span>
                      秒
                    </div>
                  </template>
                  <template v-else>
                    {{ exportStepText || exportProgressText }}
                    <template v-if="exportStepText"> · 本步 {{ exportStepSec }} 秒</template>
                    · 已用时
                    <span class="mps-progress-sec">{{ exportElapsedSec }}</span>
                    秒
                  </template>
                </div>
              </section>

              <!-- 四、产销表存储：月在上，左右两区，表格拘束宽 -->
              <section id="mps-mod-output" class="paper-panel mps-panel mps-module mps-module--output mps-module--full">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--wide mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('output')"
                    >
                      <h2 class="mps-panel-title">三、产销表存储</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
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
                        <span class="mps-history-count">{{ historyVisibleCountLabel }}</span>
                      </div>
                      <div class="mps-result-body mps-result-body--flush">
                        <div class="mps-table-block mps-table-block--tight">
                          <el-table
                            ref="historyOutputTableRef"
                            border
                            v-loading="historyLoading || panelOutputRefreshing"
                            class="paper-table mps-history-table"
                            size="small"
                            :height="MPS_OUTPUT_TABLE_HEIGHT"
                            :data="pagedHistoryRows"
                            :row-class-name="historyRowClassName"
                            empty-text="这个月还没有你的生成记录"
                            @filter-change="onHistoryTableFilterChange"
                          >
                            <el-table-column label="操作" :width="outputOpsColWidth" class-name="mps-col-ops" align="left">
                              <template #default="{ row }">
                                <div class="mps-row-ops">
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--confirm"
                                    :disabled="!canConfirmRow(row)"
                                    :title="confirmRowTitle(row)"
                                    @click="doConfirmRow(row)"
                                  >
                                    {{ confirmingFileId === row.file_id ? '定版中...' : '定版' }}
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--download"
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
                                    class="paper-btn mps-row-btn mps-row-btn--next"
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
                                  <button
                                    v-if="showCapacityFill"
                                    type="button"
                                    class="paper-btn paper-btn--ghost mps-row-btn"
                                    :disabled="!authenticated || backendOnline === false || isRunningHistoryRow(row) || !row.file_id"
                                    title="按选定的产能版本，只填瓶颈投产-产能和模块-产能"
                                    @click="openCapacityFill(row)"
                                  >
                                    填充产能
                                  </button>
                                </div>
                              </template>
                            </el-table-column>
                            <el-table-column v-if="showSheetChecks" label="校验" width="168" align="left">
                              <template #default="{ row }">
                                <div class="mps-row-ops">
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--compare"
                                    :disabled="isRunningHistoryRow(row) || !row.file_id || sheetCheckingKey === checkKey(row, 'project')"
                                    title="下载新文件：原表在前，有差异的格子标红，末尾加校验页。不改原文件，也不入库。"
                                    @click="runSheetCheck(row, 'project')"
                                  >
                                    对比项目
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--check"
                                    :disabled="isRunningHistoryRow(row) || !row.file_id || sheetCheckingKey === checkKey(row, 'group')"
                                    title="下载新文件：原表在前，有差异的格子标红，末尾加校验页。不改原文件，也不入库。"
                                    @click="runSheetCheck(row, 'group')"
                                  >
                                    校验汇总
                                  </button>
                                </div>
                              </template>
                            </el-table-column>
                            <el-table-column
                              prop="upload_time"
                              label="生成时间"
                              column-key="upload_day"
                              width="168"
                              show-overflow-tooltip
                              :filters="historyUploadDayFilterOptions"
                              filter-placement="bottom-end"
                            >
                              <template #default="{ row }">
                                <span>{{ formatUploadTime(row.upload_time) }}</span>
                                  <span v-if="isRunningHistoryRow(row)" class="mps-file-cell-tag mps-file-cell-tag--running">生成中</span>
                              </template>
                            </el-table-column>
                            <el-table-column
                              prop="uploader_username"
                              label="生成人"
                              column-key="uploader"
                              width="96"
                              show-overflow-tooltip
                              :filters="historyUploaderFilterOptions"
                              filter-placement="bottom-end"
                            >
                              <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
                            </el-table-column>
                            <el-table-column
                              label="类型"
                              column-key="type"
                              width="100"
                              align="center"
                              :filters="historyTypeFilterOptions"
                              filter-placement="bottom-end"
                            >
                              <template #default="{ row }">
                                <span class="mps-type-chip" :class="historyTypeChipClass(row)">{{ historyTypeLabel(row) }}</span>
                              </template>
                            </el-table-column>
                            <el-table-column
                              prop="file_name"
                              label="文件名"
                              column-key="file_name"
                              min-width="180"
                              show-overflow-tooltip
                              :filters="historyFileNameFilterOptions"
                              filter-placement="bottom-end"
                            />
                          </el-table>
                          <div class="mps-table-pager">
                            <el-pagination
                              v-model:current-page="historyTablePage"
                              v-model:page-size="historyTablePageSize"
                              :page-sizes="MPS_TABLE_PAGE_SIZES"
                              :total="filteredHistoryRows.length"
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
                        <span class="mps-history-count">{{ editedVisibleCountLabel }}</span>
                      </div>
                      <div class="mps-result-body mps-result-body--flush">
                        <div class="mps-table-block mps-table-block--tight">
                          <el-table
                            ref="editedOutputTableRef"
                            border
                            v-loading="rollupUploading || panelOutputRefreshing"
                            class="paper-table mps-history-table"
                            size="small"
                            :height="MPS_OUTPUT_TABLE_HEIGHT"
                            :data="filteredEditedSourceRows"
                            empty-text="可选手改后回传"
                            @filter-change="onEditedTableFilterChange"
                          >
                            <el-table-column label="操作" :width="outputOpsColWidth" class-name="mps-col-ops" align="left">
                              <template #default="{ row }">
                                <div class="mps-row-ops">
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--confirm"
                                    :disabled="!canConfirmRow(row)"
                                    :title="confirmRowTitle(row)"
                                    @click="doConfirmRow(row)"
                                  >
                                    {{ confirmingFileId === row.file_id ? '定版中...' : '定版' }}
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--download"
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
                                    class="paper-btn mps-row-btn mps-row-btn--next"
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
                                  <button
                                    v-if="showCapacityFill"
                                    type="button"
                                    class="paper-btn paper-btn--ghost mps-row-btn"
                                    :disabled="!authenticated || backendOnline === false || isRunningHistoryRow(row) || !row.file_id"
                                    title="按选定的产能版本，只填瓶颈投产-产能和模块-产能"
                                    @click="openCapacityFill(row)"
                                  >
                                    填充产能
                                  </button>
                                </div>
                              </template>
                            </el-table-column>
                            <el-table-column v-if="showSheetChecks" label="校验" width="168" align="left">
                              <template #default="{ row }">
                                <div class="mps-row-ops">
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--compare"
                                    :disabled="isRunningHistoryRow(row) || !row.file_id || sheetCheckingKey === checkKey(row, 'project')"
                                    title="下载新文件：原表在前，有差异的格子标红，末尾加校验页。不改原文件，也不入库。"
                                    @click="runSheetCheck(row, 'project')"
                                  >
                                    对比项目
                                  </button>
                                  <button
                                    type="button"
                                    class="paper-btn mps-row-btn mps-row-btn--check"
                                    :disabled="isRunningHistoryRow(row) || !row.file_id || sheetCheckingKey === checkKey(row, 'group')"
                                    title="下载新文件：原表在前，有差异的格子标红，末尾加校验页。不改原文件，也不入库。"
                                    @click="runSheetCheck(row, 'group')"
                                  >
                                    校验汇总
                                  </button>
                                </div>
                              </template>
                            </el-table-column>
                            <el-table-column
                              prop="file_name"
                              label="文件"
                              column-key="file_name"
                              min-width="140"
                              show-overflow-tooltip
                              :filters="editedFileNameFilterOptions"
                              filter-placement="bottom-end"
                            />
                            <el-table-column
                              prop="upload_time"
                              label="上传时间"
                              column-key="upload_day"
                              width="148"
                              show-overflow-tooltip
                              :filters="editedUploadDayFilterOptions"
                              filter-placement="bottom-end"
                            >
                              <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
                            </el-table-column>
                            <el-table-column
                              prop="uploader_username"
                              label="上传人"
                              column-key="uploader"
                              width="120"
                              show-overflow-tooltip
                              :filters="editedUploaderFilterOptions"
                              filter-placement="bottom-end"
                            >
                              <template #default="{ row }">
                                <span>{{ row.uploader_username || '—' }}</span>
                                <span
                                  v-if="isSplitEditedRow(row)"
                                  class="mps-file-cell-tag mps-file-cell-tag--split"
                                  :title="splitSourceTitle(row)"
                                >拆分</span>
                              </template>
                            </el-table-column>
                            <el-table-column
                              label="来源"
                              column-key="source"
                              min-width="160"
                              show-overflow-tooltip
                              :filters="editedSourceFilterOptions"
                              filter-placement="bottom-end"
                            >
                              <template #default="{ row }">{{ editedSourceDisplay(row) }}</template>
                            </el-table-column>
                          </el-table>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </section>

              <section id="mps-mod-confirm" class="paper-panel mps-panel mps-module mps-module--half">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开定版列表"
                      @click="openStepDetail('confirm')"
                    >
                      <h2 class="mps-panel-title">四、定版</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
                  </div>
                </div>
                <div class="paper-result mps-result mps-history">
                  <div v-if="myConfirmedMeta?.confirmed" class="paper-result-bar">
                    <span class="mps-history-count">本人：{{ myConfirmedMeta.file_name || '—' }}</span>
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
                        empty-text="暂无定版"
                      >
                        <el-table-column label="操作" width="120" align="left">
                          <template #default="{ row }">
                            <div class="mps-row-ops">
                              <button
                                v-if="isOwnUploadRow(row)"
                                type="button"
                                class="paper-btn mps-row-btn mps-row-btn--danger"
                                :disabled="!canUnconfirmRow(row)"
                                @click="doUnconfirmRow(row)"
                              >
                                {{ unconfirmingFileId === row.file_id ? '取消中...' : '取消定版' }}
                              </button>
                            </div>
                          </template>
                        </el-table-column>
                        <el-table-column prop="upload_time" label="定版时间" width="168" show-overflow-tooltip>
                          <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
                        </el-table-column>
                        <el-table-column prop="uploader_username" label="归属人" min-width="96" show-overflow-tooltip>
                          <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
                        </el-table-column>
                      </el-table>
                    </div>
                  </div>
                </div>
              </section>

              <!-- 六、产销汇总：月在上，按钮上下 + 说明 -->
              <section id="mps-mod-rollup" class="paper-panel mps-panel mps-module mps-module--half">
                <div class="mps-panel-head mps-panel-head--left">
                  <div class="mps-title-tools mps-title-tools--with-action">
                    <button
                      type="button"
                      class="mps-title-with-detail"
                      title="打开步骤说明"
                      @click="openStepDetail('rollup')"
                    >
                      <h2 class="mps-panel-title">五、产销汇总</h2>
                      <span class="mps-help-icon" aria-hidden="true">?</span>
                    </button>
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
                      {{ rollupping ? '汇总中...' : '汇总' }}
                    </button>
                    <button
                      type="button"
                      class="paper-btn paper-btn--ghost mps-head-btn"
                      :disabled="!canRollup || finalRollupUploading || feishuInAppUploadBlocked"
                      :title="feishuInAppUploadBlocked ? FEISHU_UPLOAD_BLOCK_TIP : '把一份 Excel 存成当月终表'"
                      @click="pickFinalRollupFile"
                    >
                      {{ finalRollupUploading ? '上传中...' : '上传终表' }}
                    </button>
                    <input
                      ref="finalRollupInputRef"
                      type="file"
                      accept=".xlsx,.xlsm,.xls"
                      class="mps-hidden-input"
                      :disabled="!canRollup || finalRollupUploading || feishuInAppUploadBlocked"
                      @change="onFinalRollupUpload"
                    >
                  </div>
                </div>
                <p v-else class="mps-action-hint mps-action-hint--solo">
                  普通用户可查看终表历史；产销汇总由管理用户执行。
                </p>

                <div v-if="rollupping" class="mps-progress">
                  正在汇总 · 已用时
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
                        <el-table-column label="操作" width="720" align="left">
                          <template #default="{ row }">
                            <div class="mps-row-ops">
                              <button
                                type="button"
                                class="paper-btn mps-row-btn mps-row-btn--download"
                                :disabled="isRunningHistoryRow(row)"
                                :title="isRunningHistoryRow(row) ? '生成中，完成后可下载' : '下载'"
                                @click="downloadMetaFile(row)"
                              >下载</button>
                              <button
                                type="button"
                                class="paper-btn mps-row-btn paper-btn--soft"
                                :disabled="isRunningHistoryRow(row) || splittingRollupFileId === row.file_id"
                                title="选一个人只下载。选全部时每个人写入手改产销表，上传人是这个人。不改这份终表"
                                @click="splitRollupLikeMacro(row)"
                              >{{ splittingRollupFileId === row.file_id ? '拆分中' : '拆分' }}</button>
                              <button
                                v-if="showExcelPreview"
                                type="button"
                                class="paper-btn mps-row-btn paper-btn--soft"
                                :disabled="isRunningHistoryRow(row) || !row.file_id"
                                :title="isRunningHistoryRow(row) ? '生成中，完成后可查看' : '用表格打开查看'"
                                @click="openExcelPreview(row)"
                              >Excel</button>
                              <button
                                type="button"
                                class="paper-btn mps-row-btn mps-row-btn--danger"
                                :disabled="!canDeleteRollupHistoryRow(row)"
                                :title="canDeleteRollupHistoryRow(row) ? '删除' : '只能删除本人生成的终表'"
                                @click="deleteUploadedMeta(row, 'rollup')"
                              >
                                删除
                              </button>
                              <button
                                v-if="showCapacityFill"
                                type="button"
                                class="paper-btn paper-btn--ghost mps-row-btn"
                                :disabled="!authenticated || backendOnline === false || isRunningHistoryRow(row) || !row.file_id"
                                title="按选定的产能版本，只填瓶颈投产-产能和模块-产能"
                                @click="openCapacityFill(row)"
                              >
                                填充产能
                              </button>
                            </div>
                          </template>
                        </el-table-column>
                        <el-table-column v-if="showSheetChecks" label="校验" width="280" align="left">
                          <template #default="{ row }">
                            <div class="mps-row-ops">
                              <button
                                type="button"
                                class="paper-btn mps-row-btn mps-row-btn--compare"
                                :disabled="isRunningHistoryRow(row) || !row.file_id || sheetCheckingKey === checkKey(row, 'project')"
                                title="下载新文件：原表在前，有差异的格子标红，末尾加校验页。不改原文件，也不入库。"
                                @click="runSheetCheck(row, 'project')"
                              >对比项目</button>
                              <button
                                type="button"
                                class="paper-btn mps-row-btn mps-row-btn--check"
                                :disabled="isRunningHistoryRow(row) || !row.file_id || sheetCheckingKey === checkKey(row, 'group')"
                                title="下载新文件：原表在前，有差异的格子标红，末尾加校验页。不改原文件，也不入库。"
                                @click="runSheetCheck(row, 'group')"
                              >校验汇总</button>
                              <button
                                type="button"
                                class="paper-btn mps-row-btn mps-row-btn--check"
                                :disabled="isRunningHistoryRow(row) || !row.file_id || sheetCheckingKey === checkKey(row, 'review')"
                                title="下载新文件：原表在前，有差异的格子标红，末尾加校验页。不改原文件，也不入库。"
                                @click="runSheetCheck(row, 'review')"
                              >校验审核</button>
                            </div>
                          </template>
                        </el-table-column>
                        <el-table-column prop="upload_time" label="生成时间" width="176" show-overflow-tooltip>
                          <template #default="{ row }">
                            <span>{{ formatUploadTime(row.upload_time) }}</span>
                              <span v-if="isRunningHistoryRow(row)" class="mps-file-cell-tag mps-file-cell-tag--running">生成中</span>
                          </template>
                        </el-table-column>
                        <el-table-column prop="uploader_username" label="生成人" width="120" show-overflow-tooltip>
                          <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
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
          <p v-if="activeFlowStep.drawerLead" class="mps-drawer-lead">{{ activeFlowStep.drawerLead }}</p>

          <!-- 步骤 1：公共坑位明细表 -->
          <template v-if="activeFlowKey === 'public'">
            <div class="mps-drawer-section-title">公共坑位</div>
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
            </el-table>
          </template>

          <!-- 步骤 2：项目信息工具 + 历史表 -->
          <template v-else-if="activeFlowKey === 'master'">
            <div class="mps-drawer-actions mps-drawer-actions--row">
              <button
                type="button"
                class="paper-btn paper-btn--primary"
                :disabled="!authenticated || backendOnline === false || !hasMasterFile"
                @click="openCurrentGenerateTemplate"
              >
                生成模板
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--soft"
                :disabled="!authenticated || backendOnline === false || suiteOoOpening"
                @click="openEmptySuiteSheet"
              >
                打开空表并填入
              </button>
            </div>
            <el-table
              border
              v-loading="masterUploading"
              class="paper-table mps-drawer-table"
              size="small"
              :height="drawerTableHeight"
              :data="masterRows"
              empty-text="暂无项目信息记录"
            >
              <el-table-column label="操作" width="220" align="left">
                <template #default="{ row }">
                  <div class="mps-row-ops">
                    <button
                      type="button"
                      class="paper-btn mps-row-btn mps-row-btn--download"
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
                      @click="deleteUploadedMeta(row, 'master')"
                    >
                      删除
                    </button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="时间" width="176" show-overflow-tooltip>
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column label="来源" width="100" align="center" show-overflow-tooltip>
                <template #default="{ row }">{{ row.source_label || 'Excel上传' }}</template>
              </el-table-column>
              <el-table-column prop="uploader_username" label="操作人" width="110" show-overflow-tooltip />
              <el-table-column prop="file_name" label="留档" min-width="220" show-overflow-tooltip />
            </el-table>
          </template>

          <div v-else-if="activeFlowKey === 'output'" class="mps-drawer-export">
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
                {{ panelOutputRefreshing ? '刷新中...' : '刷新' }}
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--soft"
                :disabled="!authenticated || backendOnline === false"
                @click="pickRollupEditedFile"
              >
                上传手改
              </button>
            </div>
            <div class="mps-drawer-section-title">直接生成</div>
            <el-table border class="paper-table" size="small" max-height="220" :data="outputHistoryRows" empty-text="本月还没有生成的表">
              <el-table-column label="操作" width="160">
                <template #default="{ row }">
                  <div class="mps-row-ops">
                    <button type="button" class="paper-btn mps-row-btn mps-row-btn--confirm" :disabled="!canConfirmRow(row)" @click="doConfirmRow(row)">定版</button>
                    <button type="button" class="paper-btn mps-row-btn mps-row-btn--download" @click="downloadMetaFile(row)">下载</button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="时间" width="168">
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="file_name" label="文件" min-width="180" show-overflow-tooltip />
            </el-table>
            <div class="mps-drawer-section-title">手改产销表</div>
            <el-table border class="paper-table" size="small" max-height="220" :data="editedSourceRows" empty-text="本月还没有手改表">
              <el-table-column label="操作" width="160">
                <template #default="{ row }">
                  <div class="mps-row-ops">
                    <button type="button" class="paper-btn mps-row-btn mps-row-btn--confirm" :disabled="!canConfirmRow(row)" @click="doConfirmRow(row)">定版</button>
                    <button type="button" class="paper-btn mps-row-btn mps-row-btn--download" @click="downloadMetaFile(row)">下载</button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="时间" width="168">
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="uploader_username" label="上传人" width="120" show-overflow-tooltip>
                <template #default="{ row }">
                  <span>{{ row.uploader_username || '—' }}</span>
                  <span
                    v-if="isSplitEditedRow(row)"
                    class="mps-file-cell-tag mps-file-cell-tag--split"
                    :title="splitSourceTitle(row)"
                  >拆分</span>
                </template>
              </el-table-column>
              <el-table-column prop="file_name" label="文件" min-width="160" show-overflow-tooltip />
              <el-table-column label="来源" min-width="160" show-overflow-tooltip>
                <template #default="{ row }">{{ editedSourceDisplay(row) }}</template>
              </el-table-column>
            </el-table>
          </div>

          <div v-else-if="activeFlowKey === 'confirm'" class="mps-drawer-export">
            <el-table border class="paper-table" size="small" :height="drawerTableHeight" :data="confirmedTableRows" empty-text="暂无定版">
              <el-table-column label="操作" width="120">
                <template #default="{ row }">
              <button
                    v-if="isOwnUploadRow(row)"
                type="button"
                    class="paper-btn mps-row-btn mps-row-btn--danger"
                    :disabled="!canUnconfirmRow(row)"
                    @click="doUnconfirmRow(row)"
                  >{{ unconfirmingFileId === row.file_id ? '取消中...' : '取消定版' }}</button>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="定版时间" width="168">
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="uploader_username" label="归属人" width="110" show-overflow-tooltip>
                <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
              </el-table-column>
              <el-table-column prop="file_name" label="文件" min-width="200" show-overflow-tooltip />
            </el-table>
          </div>

          <div v-else-if="activeFlowKey === 'rollup'" class="mps-drawer-export">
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
                  {{ rollupping ? '汇总中...' : '汇总' }}
                </button>
                <button
                  type="button"
                  class="paper-btn paper-btn--ghost"
                  :disabled="!authenticated || rollupUploading || backendOnline === false"
                  @click="pickFinalRollupFile"
                >
                  {{ rollupUploading ? '上传中...' : '上传终表' }}
                </button>
              </template>
            </div>
            <el-table border class="paper-table" size="small" :height="drawerTableHeight" :data="rollupHistoryRows" empty-text="暂无终表">
              <el-table-column label="操作" width="360">
                <template #default="{ row }">
                  <div class="mps-row-ops">
                    <button type="button" class="paper-btn mps-row-btn mps-row-btn--download" @click="downloadMetaFile(row)">下载</button>
                    <button
                      type="button"
                      class="paper-btn mps-row-btn paper-btn--soft"
                      :disabled="splittingRollupFileId === row.file_id"
                      title="选一个人只下载。选全部时每个人写入手改产销表，上传人是这个人。不改这份终表"
                      @click="splitRollupLikeMacro(row)"
                    >{{ splittingRollupFileId === row.file_id ? '拆分中' : '拆分' }}</button>
                    <button v-if="showSheetChecks" type="button" class="paper-btn mps-row-btn mps-row-btn--compare" @click="runSheetCheck(row, 'project')">对比项目</button>
                    <button v-if="showSheetChecks" type="button" class="paper-btn mps-row-btn mps-row-btn--check" @click="runSheetCheck(row, 'group')">校验汇总</button>
                    <button v-if="showSheetChecks" type="button" class="paper-btn mps-row-btn mps-row-btn--check" @click="runSheetCheck(row, 'review')">校验审核</button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="upload_time" label="时间" width="168">
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="file_name" label="文件" min-width="180" show-overflow-tooltip />
            </el-table>
          </div>
        </div>
      </el-drawer>

      <!-- 项目信息上传记录抽屉已按版本管理为主，不再列出文件 -->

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
            <el-table-column label="操作" width="148" align="left">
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
          </el-table>
        </div>
      </el-drawer>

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
        :title="rollupDialogSkipConfirm ? '非权限汇总 · 选择第三步产销表' : '汇总 · 选择产销表'"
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
              <strong>{{ rollupDialogSkipConfirm ? '第三步产销表存储' : '已定版产销表' }}</strong>
              <div class="mps-select-files-tools">
                <button type="button" class="paper-link" @click="toggleRollupSide('dialog', true)">全选</button>
                <button type="button" class="paper-link" @click="toggleRollupSide('dialog', false)">清空</button>
                <span class="mps-select-files-count">
                  已选 {{ rollupSelectedCountOf(rollupDialogTableRows) }} / {{ rollupDialogTableRows.length }}
                </span>
              </div>
            </div>
            <el-table
              border
              class="paper-table"
              size="small"
              max-height="320"
              :data="rollupDialogTableRows"
              :empty-text="rollupDialogSkipConfirm ? '本月第三步暂无产销表' : '本月暂无定版，请先在第四步定版'"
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
              <el-table-column v-if="rollupDialogSkipConfirm" prop="source_label" label="来源" width="120" show-overflow-tooltip />
              <el-table-column prop="upload_time" :label="rollupDialogSkipConfirm ? '上传时间' : '定版时间'" width="148" show-overflow-tooltip>
                <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
              </el-table-column>
              <el-table-column prop="uploader_username" :label="rollupDialogSkipConfirm ? '上传人' : '定版人'" width="88" show-overflow-tooltip />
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
            <el-table-column label="来源" width="120" show-overflow-tooltip>
              <template #default="{ row }">
                {{ row.source_type === 'confirmed' ? '已定版' : (row.source_label || '—') }}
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
              {{ rollupping ? '汇总中...' : '开始汇总' }}
            </button>
          </div>
        </template>
      </el-dialog>


      <el-dialog
        v-model="masterGridVisible"
        :title="masterGridFileId ? '项目修改' : '项目信息'"
        width="92vw"
        append-to-body
        :z-index="MPS_DIALOG_Z"
        class="mps-gen-dialog mps-master-grid-dialog"
        modal-class="mps-gen-dialog-modal"
      >
        <p v-if="masterGridFileId" class="mps-dialog-lead">
          改的是「{{ masterGridFileName || '这份 Excel' }}」里「项目」sheet 的项目信息，打开时已按每套第一行读进下面表格。只改值，不增删套；点保存写回这份 Excel，分厂表不动。
        </p>
        <div class="mps-master-grid-bar">
          <el-select
            v-if="!masterGridFileId"
            v-model="masterGridVersionPick"
            filterable
            placeholder="选择版本"
            class="mps-suite-select mps-suite-select--file"
            popper-class="mps-suite-version-popper"
            :fit-input-width="false"
            :disabled="masterGridSaving || masterGridLoading"
            @change="onMasterGridVersionChange"
          >
            <el-option
              label="新空版本"
              :value="MASTER_GRID_NEW_VERSION"
            />
            <el-option
              v-for="ver in mySuiteVersions"
              :key="'file-ver-' + ver.id"
              :label="versionOptionLabel(ver)"
              :value="ver.id"
            />
          </el-select>
          <button v-if="false" type="button" class="paper-btn paper-btn--ghost" :disabled="masterGridSaving" @click="addMasterGridRow">
            新增一行
          </button>
          <button
            type="button"
            class="paper-btn paper-btn--soft"
            :disabled="masterGridSaving || masterGridLoading"
            @click="saveMasterGrid(false)"
          >
            {{ masterGridSaving ? (masterGridFileId ? '修改中...' : '保存中...') : '保存' }}
          </button>
          <button
            v-if="!masterGridFileId"
            type="button"
            class="paper-btn paper-btn--download"
            :disabled="masterGridLoading"
            title="按空模板的表头下载当前项目信息"
            @click="downloadMasterGrid"
          >
            下载
          </button>
        </div>
        <p v-if="masterGridFileId && masterGridSaving" class="mps-dialog-lead">修改中</p>
        <div v-loading="masterGridLoading" class="mps-master-grid-body">
          <MpsProjectGrid
            v-if="masterGridHeaders.length"
            v-model:rows="masterGridRows"
            :headers="masterGridHeaders"
            :locked-headers="masterGridLockedHeaders"
            :header-tips="masterGridHeaderTips"
            :disabled="masterGridSaving"
            :allow-row-ops="!masterGridFileId"
          />
        </div>
      </el-dialog>

      <el-dialog
        v-model="nameCheckVisible"
        title="项目名核对"
        width="760px"
        append-to-body
        :z-index="MPS_DIALOG_Z + 20"
        class="mps-gen-dialog mps-name-check-dialog"
      >
        <p class="mps-dialog-lead">{{ nameCheckSavedText }}。下面这些套和项目库不一致。</p>
        <el-table
          :data="nameCheckRows"
          border
          size="small"
          max-height="360"
          class="paper-table mps-name-check-table"
          :row-class-name="nameCheckRowClass"
        >
          <el-table-column label="套" width="72" align="center">
            <template #default="{ row }">第{{ row.index }}套</template>
          </el-table-column>
          <el-table-column prop="code" :label="headerLabel('项目号')" width="120" show-overflow-tooltip />
          <el-table-column prop="current" :label="`当前${headerLabel('大机种')}`" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">{{ row.current || '—' }}</template>
          </el-table-column>
          <el-table-column prop="latest" label="项目库名称" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">{{ row.latest || '—' }}</template>
          </el-table-column>
          <el-table-column label="说明" width="108" align="center">
            <template #default="{ row }">{{ nameCheckKindLabel(row.kind) }}</template>
          </el-table-column>
        </el-table>
        <p v-if="nameCheckCanApply" class="mps-name-check-ask">
          是否按项目库里的最新项目名填写到项目信息？
        </p>
        <template #footer>
          <div class="mps-dialog-footer">
            <button type="button" class="paper-btn paper-btn--ghost" :disabled="nameCheckApplying" @click="nameCheckVisible = false">
              保持当前
            </button>
            <button
              v-if="nameCheckCanApply"
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="nameCheckApplying"
              @click="applyLatestProjectNames"
            >
              {{ nameCheckApplying ? '填写中...' : '按最新项目名填写' }}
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
        :width="plantConfigPane === 'capacity' || plantConfigPane === 'header' ? 'min(1680px, calc(100vw - 16px))' : plantConfigPane === 'top' ? 'min(1180px, calc(100vw - 24px))' : plantConfigPane ? 'min(960px, calc(100vw - 32px))' : 'min(640px, calc(100vw - 32px))'"
        append-to-body
        destroy-on-close
        :z-index="MPS_DIALOG_Z"
        class="mps-gen-dialog mps-plant-config-dialog"
        :class="{ 'is-capacity': plantConfigPane === 'capacity' }"
        @closed="onPlantConfigClosed"
      >
        <p v-if="!plantConfigPane" class="mps-dialog-lead">
          一次只进一块。厂别名称、排序映射、上部 Total、表头、年度窗口、公共数据、产能分开看。
        </p>
        <el-alert
          v-if="!mpsIsPageManager"
          type="info"
          :closable="false"
          show-icon
          class="mps-dialog-tip is-info"
          title="当前为只读：仅 PC 管理 / 超级管理员可保存。"
        />
        <div v-if="!plantConfigPane" class="mps-config-index">
          <button type="button" class="mps-config-entry" @click="plantConfigPane = 'plant'">
            <span class="mps-config-entry-main">
              <span class="mps-config-entry-title">厂别名称</span>
              <span class="mps-config-entry-note">决定模板和生成要哪些表，以及表的先后。</span>
            </span>
            <span class="mps-config-entry-go">进入</span>
          </button>
          <button type="button" class="mps-config-entry" @click="plantConfigPane = 'sort'">
            <span class="mps-config-entry-main">
              <span class="mps-config-entry-title">排序映射</span>
              <span class="mps-config-entry-note">部门加速率的先后。宏按这张表从上到下排整组数据。</span>
            </span>
            <span class="mps-config-entry-go">进入</span>
          </button>
          <button type="button" class="mps-config-entry" @click="plantConfigPane = 'top'">
            <span class="mps-config-entry-main">
              <span class="mps-config-entry-title">上部 Total</span>
              <span class="mps-config-entry-note">集团和部门各勾一套类别，再排后面的部门。行号按勾选结果算。</span>
            </span>
            <span class="mps-config-entry-go">进入</span>
          </button>
          <button type="button" class="mps-config-entry" @click="openStepHeaders('export')">
            <span class="mps-config-entry-main">
              <span class="mps-config-entry-title">表头</span>
              <span class="mps-config-entry-note">项目、分厂、集团汇总各一套。改名和换位只改这一套，旧名字留在「旧表头」。</span>
            </span>
            <span class="mps-config-entry-go">进入</span>
          </button>
          <button type="button" class="mps-config-entry" @click="plantConfigPane = 'year'">
            <span class="mps-config-entry-main">
              <span class="mps-config-entry-title">年度窗口</span>
              <span class="mps-config-entry-note">从哪个月版本起，项目、分厂、集团汇总各留哪些年。2026 各月仍用原来的两年、三年。</span>
            </span>
            <span class="mps-config-entry-go">进入</span>
          </button>
          <button type="button" class="mps-config-entry" @click="plantConfigPane = 'public'">
            <span class="mps-config-entry-main">
              <span class="mps-config-entry-title">公共数据</span>
              <span class="mps-config-entry-note">生成时引用的坑位。上传、下载、同步项目都在这里。</span>
            </span>
            <span class="mps-config-entry-go">进入</span>
          </button>
          <button type="button" class="mps-config-entry" @click="openCapacityPane">
            <span class="mps-config-entry-main">
              <span class="mps-config-entry-title">产能</span>
              <span class="mps-config-entry-note">上传分厂表，按项目键记住瓶颈投产-产能和模块-产能。之后再填进系统表。</span>
            </span>
            <span class="mps-config-entry-go">进入</span>
          </button>
        </div>
        <div v-else v-loading="plantConfigLoading" class="mps-config-detail">
          <div class="mps-config-toolbar">
            <button type="button" class="paper-btn paper-btn--ghost mps-config-back" @click="plantConfigPane = ''">
              返回
            </button>
            <button
              v-if="plantConfigPane === 'capacity' && capacityCanMaintain"
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="capacityUploading || backendOnline === false"
              @click="capacityFileRef && capacityFileRef.click()"
            >
              {{ capacityUploading ? '读取中...' : '上传分厂表' }}
            </button>
          </div>
        <div v-if="plantConfigPane === 'plant'" class="mps-config-grid mps-config-grid--single">
          <section class="mps-config-module">
            <div class="mps-config-module-head">
              <h3 class="mps-config-module-title">厂别名称</h3>
            </div>
            <p class="mps-config-module-note">数字或中文名都可以。不要括号，也不要 \ / ? * [ ]。5001 是公共坑位，不能配进来。改名后会记住旧页签，下次生成时把旧页签和公式里的引用改成新名称。</p>
            <div class="mps-config-list">
          <div
            v-for="(row, idx) in plantConfigRows"
            :key="'plant-' + row.uid"
            class="mps-plant-config-row"
          >
            <span class="mps-plant-config-idx">{{ idx + 1 }}</span>
            <el-input
              v-model="row.code"
              placeholder="厂别名称，如 1000 或 深圳厂"
              maxlength="31"
              :disabled="!mpsIsPageManager || plantConfigSaving"
            />
            <span v-if="plantFormerHint(row)" class="mps-plant-config-former" :title="'旧页签 ' + plantFormerHint(row)">
              旧页签 {{ plantFormerHint(row) }}
            </span>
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
                :disabled="plantConfigSaving || idx >= plantConfigRows.length - 1"
                title="下移"
                @click="movePlantConfigRow(idx, 1)"
              >
                下移
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--ghost mps-plant-config-del"
                :disabled="plantConfigSaving || plantConfigRows.length <= 1"
                title="删除"
                @click="removePlantConfigRow(idx)"
              >
                删除
              </button>
            </template>
          </div>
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
          </section>
        </div>
        <div v-else-if="plantConfigPane === 'year'" class="mps-config-grid mps-config-grid--single">
          <section class="mps-config-module">
            <div class="mps-config-module-head">
              <h3 class="mps-config-module-title">年度窗口</h3>
            </div>
            <p class="mps-config-module-note">生效月及之后，新生成按这里的年出列。分厂和集团汇总用分厂年，项目用项目年。项目年要包含全部分厂年。</p>
            <label class="mps-year-field">
              <span>生效起始月</span>
              <input v-model="yearEffectiveFrom" class="mps-year-input" :disabled="!mpsIsPageManager || plantConfigSaving" placeholder="2027-01">
            </label>
            <label class="mps-year-field">
              <span>分厂、集团汇总年度</span>
              <input v-model="yearPlantYearsText" class="mps-year-input" :disabled="!mpsIsPageManager || plantConfigSaving" placeholder="2027">
            </label>
            <label class="mps-year-field">
              <span>项目年度</span>
              <input v-model="yearProjectYearsText" class="mps-year-input" :disabled="!mpsIsPageManager || plantConfigSaving" placeholder="2027,2028">
            </label>
          </section>
        </div>
        <div v-else-if="plantConfigPane === 'sort'" class="mps-config-grid mps-config-grid--single">
          <section class="mps-config-module">
            <div class="mps-config-module-head">
              <h3 class="mps-config-module-title">排序映射</h3>
            </div>
            <p class="mps-config-module-note">上面的排在前面。部门和速率都要填。生成表里找不到的组合会排到最后。</p>
            <div class="mps-config-list">
              <p v-if="!plantConfigSortRows.length" class="mps-config-empty">还没有映射。生成的表里会留下空的排序表。</p>
              <div
                v-for="(row, idx) in plantConfigSortRows"
                :key="'sort-' + idx"
                class="mps-plant-config-row"
              >
                <span class="mps-plant-config-idx">{{ idx + 1 }}</span>
                <div class="mps-sort-fields">
                  <el-input
                    v-model="row.dept"
                    placeholder="部门，如 量产"
                    maxlength="64"
                    :disabled="!mpsIsPageManager || plantConfigSaving"
                  />
                  <el-input
                    v-model="row.speed"
                    placeholder="速率，如 800G"
                    maxlength="64"
                    :disabled="!mpsIsPageManager || plantConfigSaving"
                  />
                </div>
                <template v-if="mpsIsPageManager">
                  <button
                    type="button"
                    class="paper-btn paper-btn--ghost mps-plant-config-move"
                    :disabled="plantConfigSaving || idx === 0"
                    title="上移"
                    @click="moveSortConfigRow(idx, -1)"
                  >
                    上移
                  </button>
                  <button
                    type="button"
                    class="paper-btn paper-btn--ghost mps-plant-config-move"
                    :disabled="plantConfigSaving || idx >= plantConfigSortRows.length - 1"
                    title="下移"
                    @click="moveSortConfigRow(idx, 1)"
                  >
                    下移
                  </button>
                  <button
                    type="button"
                    class="paper-btn paper-btn--ghost mps-plant-config-del"
                    :disabled="plantConfigSaving"
                    title="删除"
                    @click="removeSortConfigRow(idx)"
                  >
                    删除
                  </button>
                </template>
              </div>
            </div>
            <button
              v-if="mpsIsPageManager"
              type="button"
              class="paper-btn paper-btn--soft mps-plant-config-add"
              :disabled="plantConfigSaving"
              @click="addSortConfigRow"
            >
              添加一行
            </button>
          </section>
        </div>
        <div v-else-if="plantConfigPane === 'top'" class="mps-top">
          <p class="mps-top-lead">集团用左边这一套。每个部门在中间自己勾选。右边是生成后每一行写什么。</p>
          <div class="mps-top-board">
            <section class="mps-top-card">
              <header class="mps-top-card-head">
                <h3>集团</h3>
                <span v-if="topLayoutPreview.group.lines.length">第 {{ topLayoutPreview.group.startRow }}–{{ topLayoutPreview.group.endRow }} 行</span>
                <span v-else>还没勾选</span>
              </header>
              <div class="mps-top-checks">
                <label
                  v-for="label in topGroupCatalog"
                  :key="'g-' + label"
                  class="mps-top-check"
                  :class="{ 'is-on': topGroupLabels.includes(label) }"
                >
                  <input
                    type="checkbox"
                    :checked="topGroupLabels.includes(label)"
                    :disabled="!mpsIsPageManager || plantConfigSaving"
                    @change="toggleTopGroup(label, $event.target.checked)"
                  >
                  <span>{{ label }}</span>
                  <em v-if="topGroupRow(label)">{{ topGroupRow(label) }}</em>
                </label>
              </div>
            </section>
            <section class="mps-top-card">
              <header class="mps-top-card-head">
                <h3>部门</h3>
                <span>每个部门 {{ topLayoutPreview.deptLineCount }} 行</span>
              </header>
              <div
                v-for="(name, idx) in topDeptNames"
                :key="'top-dept-' + idx"
                class="mps-top-dept-block"
              >
                <div class="mps-top-dept">
                  <span class="mps-top-dept-no">{{ idx + 1 }}</span>
                  <input
                    class="paper-input"
                    :value="name"
                    placeholder="部门，如 量产"
                    :disabled="!mpsIsPageManager || plantConfigSaving"
                    @input="setTopDept(idx, $event.target.value)"
                  >
                  <span class="mps-top-dept-range">{{ topDeptRange(idx) }}</span>
                  <button type="button" class="paper-btn paper-btn--ghost mps-plant-config-move" :disabled="plantConfigSaving || idx === 0" @click="moveTopDept(idx, -1)">上移</button>
                  <button type="button" class="paper-btn paper-btn--ghost mps-plant-config-move" :disabled="plantConfigSaving || idx >= topDeptNames.length - 1" @click="moveTopDept(idx, 1)">下移</button>
                  <button type="button" class="paper-btn paper-btn--ghost mps-plant-config-del" :disabled="plantConfigSaving || topDeptNames.length <= 1" @click="removeTopDept(idx)">删除</button>
                </div>
                <div class="mps-top-checks">
                  <label
                    v-for="label in topGroupCatalog"
                    :key="'d-' + idx + '-' + label"
                    class="mps-top-check"
                    :class="{ 'is-on': deptHasLabel(idx, label) }"
                  >
                    <input
                      type="checkbox"
                      :checked="deptHasLabel(idx, label)"
                      :disabled="!mpsIsPageManager || plantConfigSaving"
                      @change="toggleTopDeptLabel(idx, label, $event.target.checked)"
                    >
                    <span>{{ label }}</span>
                    <em v-if="deptHasLabel(idx, label)">块内 {{ topDeptOrder(idx, label) }}</em>
                  </label>
                </div>
              </div>
              <button
                v-if="mpsIsPageManager"
                type="button"
                class="paper-btn paper-btn--soft mps-plant-config-add"
                :disabled="plantConfigSaving"
                @click="addTopDept"
              >
                添加部门
              </button>
            </section>
            <section class="mps-top-map" aria-label="行位对应">
              <header class="mps-top-card-head">
                <h3>行位对应</h3>
                <span>A 部门，T 类别</span>
              </header>
              <div class="mps-xl">
                <table>
                  <thead>
                    <tr>
                      <th class="mps-xl-gutter"></th>
                      <th>A</th>
                      <th>T</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="row in topSheetRows" :key="row.n" :class="'is-' + row.kind">
                      <th>{{ row.n }}</th>
                      <td v-if="row.span" :rowspan="row.span">{{ row.dept }}</td>
                      <td>{{ row.label }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </section>
          </div>
        </div>
        <section v-else-if="plantConfigPane === 'capacity'" class="mps-cap">
          <input
            ref="capacityFileRef"
            class="mps-hidden-input"
            type="file"
            accept=".xlsx,.xls,.xlsm"
            @change="onCapacityFile"
          >
          <aside class="mps-cap-rail">
            <div class="mps-cap-rail-head">
              <h3>产能版本</h3>
              <p>记下瓶颈投产-产能和模块-产能。每次上传是一个新版本。</p>
              <p v-if="!capacityCanMaintain" class="mps-cap-lock">查看可以。上传、设为当前、删除只给产销管理用户。</p>
            </div>
            <div v-if="capacityCanMaintain && capacitySelected" class="mps-cap-actions">
              <button
                type="button"
                class="paper-btn paper-btn--primary"
                :disabled="capacitySaving || capacityLoading || !capacityRows.length"
                @click="saveCapacityEdits"
              >
                {{ capacitySaving ? '保存中...' : '保存' }}
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--ghost"
                :disabled="capacitySelected.current || capacityLoading"
                @click="restoreCapacity"
              >
                {{ capacitySelected.current ? '已是当前' : '设为当前' }}
              </button>
              <button
                type="button"
                class="paper-btn paper-btn--ghost mps-row-btn--danger"
                :disabled="capacityLoading"
                @click="deleteCapacity"
              >
                删除
              </button>
            </div>
            <div v-if="capacityVersions.length" class="mps-cap-list" role="listbox" aria-label="产能版本">
              <button
                v-for="ver in capacityVersions"
                :key="ver.id"
                type="button"
                class="mps-cap-ver"
                :class="{ 'is-on': ver.id === capacityVersionId }"
                role="option"
                :aria-selected="ver.id === capacityVersionId"
                :title="ver.source_label || '未命名'"
                @click="loadCapacity(ver.id)"
              >
                <span class="mps-cap-ver-name">{{ ver.source_label || '未命名' }}</span>
                <span class="mps-cap-ver-meta">{{ ver.created_at || '—' }}</span>
              </button>
            </div>
            <p v-else class="mps-cap-empty-rail">还没有版本。</p>
          </aside>
          <div v-loading="capacityLoading" class="mps-cap-main">
            <template v-if="capacitySelected">
              <CapacityGrid
                ref="capacityGridRef"
                :rows="capacityRows"
                :week-headers="capacityWeekHeaders"
                :key-headers="capacityKeyHeaders"
              />
            </template>
            <div v-else class="mps-cap-blank">
              <h3>还没有产能版本</h3>
              <p v-if="capacityCanMaintain">上传一份分厂表。系统按{{ headerLabel('项目号', 'plant') }}、{{ headerLabel('大机种', 'plant') }}、{{ headerLabel('机种-DP/MRP', 'plant') }}、{{ headerLabel('客户', 'plant') }}、{{ headerLabel('配置', 'plant') }}认套，只留下两行产能。</p>
              <p v-else>管理用户上传之后，这里会列出每个版本。填充产能时选用当前版本。</p>
            </div>
          </div>
        </section>
        <section v-else-if="plantConfigPane === 'public'" class="mps-config-module mps-plant-public">
          <h3 class="mps-config-module-title">公共数据</h3>
          <input
            ref="publicInputRef"
            class="mps-hidden-input"
            type="file"
            accept=".xlsx,.xls,.xlsm"
            :disabled="feishuInAppUploadBlocked"
            @change="onPublicFilePicked"
          >
          <el-table
            border
            v-loading="publicUploading"
            class="paper-table"
            size="small"
            :max-height="220"
            :data="publicRows"
            empty-text="暂无公共坑位"
          >
            <el-table-column label="上传人" width="120" class-name="mps-col-who">
              <template #default="{ row }">{{ row.uploader_username || '—' }}</template>
            </el-table-column>
            <el-table-column label="时间" width="168" class-name="mps-col-when">
              <template #default="{ row }">{{ formatUploadTime(row.upload_time) }}</template>
            </el-table-column>
            <el-table-column prop="slot_no" label="坑位" width="72" align="center" />
            <el-table-column prop="sheet_name" label="Sheet" width="120" show-overflow-tooltip />
            <el-table-column label="状态" width="72" align="center">
              <template #default="{ row }">
                <span :class="row.filled ? 'mps-status-on' : 'mps-status-off'">
                  {{ row.filled ? '已上传' : '空' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="操作" min-width="360" align="left">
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
          </el-table>
        </section>
        <section v-else-if="plantConfigPane === 'header'" class="mps-config-module mps-config-headers">
          <div v-if="stepHeadersLoading" class="mps-drawer-lead">加载表头配置中…</div>
          <div v-else-if="stepHeadersError" class="mps-drawer-lead" style="color:#c45656">
            {{ stepHeadersError }}
          </div>
          <template v-else>
            <div
              v-for="(table, idx) in stepHeadersTables"
              :key="'hdr' + idx"
              class="mps-headers-section"
            >
              <div v-if="table.name" class="mps-headers-section-title">{{ table.name }}</div>
              <div class="mps-headers-table-wrap">
                <table class="mps-headers-table">
                  <thead>
                    <tr>
                      <th class="mps-headers-row-label">列</th>
                      <th v-for="(cell, i) in table.cells" :key="'hc' + i">
                        <div class="mps-headers-colhead">
                          <span>{{ cell.col }}</span>
                          <button
                            v-if="cell._edit && !cell.dynamic"
                            type="button"
                            class="mps-headers-move-open"
                            @click="openHeaderMove(table, i)"
                          >挪动</button>
                        </div>
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td class="mps-headers-row-label">第几列</td>
                      <td v-for="(cell, i) in table.cells" :key="'hno' + i" class="mps-headers-colno">
                        {{ cell.col_no }}
                      </td>
                    </tr>
                    <tr>
                      <td class="mps-headers-row-label">表头</td>
                      <td v-for="(cell, i) in table.cells" :key="'hn' + i" class="mps-headers-name-cell">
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
                    <tr v-if="table.scope_key === 'master'">
                      <td class="mps-headers-row-label">必填</td>
                      <td v-for="(cell, i) in table.cells" :key="'hrq' + i" class="mps-headers-required-cell">
                        <el-select
                          v-if="cell._edit && !cell.dynamic"
                          :model-value="cell.is_required ? '必填' : '选填'"
                          size="small"
                          popper-class="mps-header-link-popper"
                          @change="value => onStepHeaderRequired(cell, value)"
                        >
                          <el-option label="必填" value="必填" />
                          <el-option label="选填" value="选填" />
                        </el-select>
                        <span v-else>{{ cell.is_required ? '必填' : '选填' }}</span>
                      </td>
                    </tr>
                    <tr v-if="table.scope_key === 'master'">
                      <td class="mps-headers-row-label">关联</td>
                      <td v-for="(cell, i) in table.cells" :key="'hlk' + i" class="mps-headers-link-cell">
                        <div v-if="cell._edit" class="mps-header-link-edit">
                          <div class="mps-header-link-line">
                            <span>分厂:</span>
                            <el-select
                              :model-value="linkedConfigId(cell, 'plant')"
                              size="small"
                              popper-class="mps-header-link-popper"
                              @change="value => setHeaderLink(cell, 'plant', value)"
                            >
                              <el-option label="不关联" :value="HEADER_LINK_NONE" />
                              <el-option
                                v-for="opt in linkChoices('plant')"
                                :key="'pl' + opt.id"
                                :label="opt.name"
                                :value="opt.id"
                              />
                            </el-select>
                          </div>
                          <div class="mps-header-link-line">
                            <span>汇总:</span>
                            <el-select
                              :model-value="linkedConfigId(cell, 'group')"
                              size="small"
                              popper-class="mps-header-link-popper"
                              @change="value => setHeaderLink(cell, 'group', value)"
                            >
                              <el-option label="不关联" :value="HEADER_LINK_NONE" />
                              <el-option
                                v-for="opt in linkChoices('group')"
                                :key="'gl' + opt.id"
                                :label="opt.name"
                                :value="opt.id"
                              />
                            </el-select>
                          </div>
                        </div>
                      </td>
                    </tr>
                    <tr>
                      <td class="mps-headers-row-label">旧表头</td>
                      <td v-for="(cell, i) in table.cells" :key="'hold' + i" class="mps-headers-former" :title="formerHeaderTitle(cell)">
                        {{ formerHeaderText(cell) }}
                      </td>
                    </tr>
                    <tr
                      v-for="(srow, sri) in (table._sampleRows || [])"
                      :key="'hsr' + sri"
                      class="mps-headers-sample-row"
                    >
                      <td class="mps-headers-row-label">
                        <template v-if="sri === 0">
                          示例数据<span v-if="(table._sampleRows || []).length > 1">（1套{{ table._sampleRows.length }}行）</span>
                          <div v-if="table.sample_set && table.sample_set.note" class="mps-headers-sample-note">{{ table.sample_set.note }}</div>
                        </template>
                      </td>
                      <template v-for="(cell, sci) in table.cells" :key="'hs' + sri + '-' + sci">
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
          <el-dialog
            v-model="headerMoveVisible"
            :title="headerMoveTitle"
            width="320px"
            append-to-body
            :z-index="MPS_DIALOG_Z + 40"
            class="mps-gen-dialog"
          >
            <p class="mps-header-move-lead">插到所选列的前面</p>
            <el-radio-group v-model="headerMoveSlot" class="mps-header-move-slots">
              <el-radio
                v-for="slot in headerMoveSlots"
                :key="'mv' + slot.at"
                :label="slot.at"
                :disabled="slot.current"
              >
                <span>{{ slot.name }}</span>
                <span v-if="slot.current" class="mps-header-move-now">当前</span>
              </el-radio>
            </el-radio-group>
        <template #footer>
              <div class="mps-dialog-footer">
                <button type="button" class="paper-btn paper-btn--ghost" @click="headerMoveVisible = false">取消</button>
                <button type="button" class="paper-btn paper-btn--primary" @click="applyHeaderMove">放到这里</button>
              </div>
            </template>
          </el-dialog>
        </section>
        </div>
        <template v-if="plantConfigPane !== 'capacity'" #footer>
          <div class="mps-dialog-footer">
            <button type="button" class="paper-btn paper-btn--ghost" @click="plantConfigVisible = false">
              关闭
            </button>
            <button
              v-if="mpsIsPageManager && plantConfigPane !== 'capacity'"
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="plantConfigPane === 'header'
                ? (stepHeadersSaving || stepHeadersLoading || !stepHeadersDirtyCount)
                : (plantConfigSaving || plantConfigLoading)"
              @click="plantConfigPane === 'header' ? saveStepHeaders() : (plantConfigPane === 'year' ? saveYearWindow() : savePlantConfig())"
            >
              {{ (plantConfigPane === 'header' ? stepHeadersSaving : plantConfigSaving) ? '保存中...' : '保存' }}
            </button>
          </div>
        </template>
      </el-dialog>

      <el-dialog
        v-model="capacityFillVisible"
        title="填充产能"
        width="min(1680px, calc(100vw - 16px))"
        append-to-body
        :z-index="MPS_DIALOG_Z"
        class="mps-gen-dialog mps-cap-fill-dialog"
      >
        <p v-if="capacityFillResult" class="mps-cap-fill-result">{{ capacityFillResult }}</p>
        <CapacityGrid
          ref="capacityFillGridRef"
          v-loading="capacityLoading || capacityFillComparing || capacityFillApplying"
          :rows="capacityRows"
          :week-headers="capacityWeekHeaders"
          :key-headers="capacityKeyHeaders"
          :marks="capacityFillMarks"
        />
        <template #footer>
          <div class="mps-dialog-footer">
            <button type="button" class="paper-btn paper-btn--ghost" @click="capacityFillVisible = false">
              取消
            </button>
            <button
              type="button"
              class="paper-btn paper-btn--primary"
              :disabled="capacityFillApplying || capacityFillComparing"
              @click="applyCapacityFill"
            >
              {{ capacityFillApplying ? '填充中...' : '填充' }}
            </button>
    </div>
        </template>
      </el-dialog>
    </div>

    <Teleport to="body">
      <div v-if="suiteOoVisible" class="mps-oo-layer">
        <div class="mps-oo-bar">
          <span class="mps-oo-title">{{ suiteOoTitle }}</span>
          <span v-if="suiteOoSaving" class="mps-oo-hint">{{ suiteOoHint }}</span>
          <span class="mps-oo-spacer"></span>
          <el-button
            v-if="suiteOoMode === 'edit'"
            type="success"
            :loading="suiteOoSaving"
            :disabled="suiteOoSaving || !suiteOoSrc"
            @click="saveSuiteEditor"
          >
            保存
          </el-button>
          <el-button :disabled="suiteOoSaving" @click="closeSuiteEditor">关闭</el-button>
        </div>
        <iframe
          v-if="suiteOoSrc"
          :key="suiteOoSrc"
          :src="suiteOoSrc"
          class="mps-oo-frame"
          frameborder="0"
          allow="clipboard-read; clipboard-write"
        ></iframe>
        <div v-if="suiteOoAlertText" class="mps-oo-alert" role="alertdialog" aria-modal="true">
          <div class="mps-oo-alert-card">
            <h3 class="mps-oo-alert-title">{{ suiteOoAlertTitle }}</h3>
            <p class="mps-oo-alert-text">{{ suiteOoAlertText }}</p>
            <div class="mps-oo-alert-actions">
              <el-button type="primary" @click="closeSuiteAlert">知道了</el-button>
            </div>
          </div>
        </div>
      </div>
    </Teleport>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, provide, ref, shallowRef, watch } from 'vue'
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
import CapacityGrid from '../components/CapacityGrid.vue'
import MpsProjectGrid from '../components/MpsProjectGrid.vue'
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
  downloadRollupSplit,
  downloadRollupSplitAll,
  injectRefreshMacro,
  yearChangeWorkbook,
  listRollupSplitPeople,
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
  getModelProdSalesMasterGrid,
  saveModelProdSalesMasterGrid,
  getMyProjectSuites,
  saveMyProjectSuites,
  syncMyProjectSuites,
  restoreMyProjectSuites,
  deleteMyProjectSuites,
  fetchMySuiteWorkbookBlob,
  importMySuiteWorkbook,
  readMyProjectSuites,
  saveFileProjectSuites,
  downloadProjectInfoSheet,
  applyMyProjectSuites,
  getModelProdSalesMineList,
  getModelProdSalesMineOverwriteHistory,
  getModelProdSalesPageRevision,
  getModelProdSalesFinalGenerateStatus,
  getModelProdSalesPeriodOverview,
  getModelProdSalesPersonalBundles,
  getModelProdSalesPublicSheets,
  getModelProdSalesHeaderMeta,
  saveModelProdSalesHeaderMeta,
  getModelProdSalesPlantConfig,
  saveModelProdSalesPlantConfig,
  saveModelProdSalesYearWindow,
  integrateModelProdSalesPeriod,
  rollupModelProdSales,
  uploadFinalRollup,
  uploadModelProdSalesRollupSource,
  uploadModelProdSalesMine,
  uploadModelProdSalesPublic,
  rollModelProdSalesMineNextMonth,
  rollModelProdSalesFinalNextMonth,
  downloadModelProdSalesCheckWorkbook,
  getCapacityVersions,
  uploadCapacityWorkbook,
  restoreCapacityVersion,
  deleteCapacityVersion,
  saveCapacityVersion,
  applyCapacityVersion,
  compareCapacityVersion
} from '../api/poi'
import {
  deleteFile as deleteOoFile,
  getScope as getOoScope,
  onlyOfficeFrameUrl,
  uploadMpsWorkbook
} from '../../pvaOoExcel/api/ooExcel'

/** 抽屉默认层；弹窗/确认框必须更高，否则会被抽屉遮住 */
const MPS_DRAWER_Z = 2000
const MPS_DIALOG_Z = 3400
const MPS_MSGBOX_Z = 9000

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
const stepHeadersOrderBaseline = ref('')
const stepHeadersOrderNow = ref('')
const stepHeadersOrderDirty = computed(() => stepHeadersOrderNow.value !== stepHeadersOrderBaseline.value)
const stepHeadersDirtyCount = computed(() =>
  Object.keys(stepHeadersEdits.value || {}).length + (stepHeadersOrderDirty.value ? 1 : 0)
)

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
      cell._edit = mpsIsPageManager.value
    }
  }
}

function fixedHeaderIds(tables) {
  const ids = []
  for (const table of tables || []) {
    for (const cell of table?.cells || []) {
      if (!cell?.dynamic && cell.config_id != null) ids.push(cell.config_id)
    }
  }
  return ids
}

function rememberHeaderOrder() {
  const key = fixedHeaderIds(stepHeadersTables.value).join(',')
  stepHeadersOrderBaseline.value = key
  stepHeadersOrderNow.value = key
}

function excelColLetter(index) {
  let n = index
  let text = ''
  do {
    text = String.fromCharCode(65 + (n % 26)) + text
    n = Math.floor(n / 26) - 1
  } while (n >= 0)
  return text
}

const HEADER_LINK_NONE = '__none__'

function headerTable(scope) {
  return (stepHeadersTables.value || []).find(table => table?.scope_key === scope) || null
}

const HEADER_LINK_SKIP = new Set(['类别', '月份', 'Total', '备注', '周日期'])

function linkChoiceSkipped(cell) {
  if (!cell || cell.dynamic) return true
  const names = [cell.name, ...(Array.isArray(cell.former_names) ? cell.former_names : [])]
  return names.some(name => HEADER_LINK_SKIP.has(String(name || '').trim()))
}

function linkChoices(scope) {
  const seen = new Set()
  const out = []
  for (const cell of headerTable(scope)?.cells || []) {
    const id = cell?.config_id
    if (id == null || seen.has(id) || linkChoiceSkipped(cell)) continue
    seen.add(id)
    out.push({ id, name: cell.name || '未命名' })
  }
  return out
}

function findLinkedCell(scope, linkKey) {
  if (!linkKey) return null
  for (const cell of headerTable(scope)?.cells || []) {
    if (cell?.link_key === linkKey) return cell
  }
  return null
}

function linkedConfigId(cell, scope) {
  const hit = findLinkedCell(scope, cell?.link_key)
  if (!hit || linkChoiceSkipped(hit)) return HEADER_LINK_NONE
  return hit.config_id
}

function ownLinkKey(configId) {
  return `col-${configId}`
}

function setHeaderLink(cell, scope, targetId) {
  if (!cell) return
  let key = cell.link_key
  if (!key) {
    key = ownLinkKey(cell.config_id)
    patchStepHeaderCells(cell.config_id, { link_key: key })
    markStepHeaderEdit(cell.config_id, { link_key: key })
  }
  const wanted = targetId == null || targetId === '' || targetId === HEADER_LINK_NONE ? null : targetId
  const seen = new Set()
  for (const other of headerTable(scope)?.cells || []) {
    const id = other?.config_id
    if (id == null || seen.has(id)) continue
    seen.add(id)
    if (id === wanted) {
      if (other.link_key !== key) {
        patchStepHeaderCells(id, { link_key: key })
        markStepHeaderEdit(id, { link_key: key })
      }
    } else if (other.link_key === key) {
      const solo = ownLinkKey(id)
      patchStepHeaderCells(id, { link_key: solo })
      markStepHeaderEdit(id, { link_key: solo })
    }
  }
}

const headerMoveVisible = ref(false)
const headerMoveTable = ref(null)
const headerMoveIndex = ref(-1)
const headerMoveSlot = ref(0)

const headerMoveTitle = computed(() => {
  const cell = headerMoveTable.value?.cells?.[headerMoveIndex.value]
  return cell?.name ? `挪动 ${cell.name}` : '挪动列'
})

const headerMoveSlots = computed(() => {
  const table = headerMoveTable.value
  const index = headerMoveIndex.value
  const cells = table?.cells || []
  const moving = cells[index]
  const others = cells.filter(cell => cell && !cell.dynamic && cell !== moving)
  const fixed = cells.filter(cell => cell && !cell.dynamic)
  const from = fixed.indexOf(moving)
  const slots = others.map((cell, i) => ({
    at: i,
    current: from === i,
    name: cell.name || '未命名'
  }))
  slots.push({
    at: others.length,
    current: from === others.length,
    name: '最后'
  })
  return slots
})

function openHeaderMove(table, index) {
  const cell = table?.cells?.[index]
  if (!cell || cell.dynamic || !cell._edit) return
  headerMoveTable.value = table
  headerMoveIndex.value = index
  const current = headerMoveSlots.value.find(slot => slot.current)
  headerMoveSlot.value = current ? current.at : 0
  headerMoveVisible.value = true
}

function applyHeaderMove() {
  const table = headerMoveTable.value
  const cells = table?.cells || []
  const moving = cells[headerMoveIndex.value]
  if (!table || !moving) {
    headerMoveVisible.value = false
    return
  }
  const chosen = headerMoveSlots.value.find(slot => slot.at === headerMoveSlot.value)
  if (!chosen || chosen.current) {
    headerMoveVisible.value = false
    return
  }
  const dynamic = cells.filter(cell => cell?.dynamic)
  const fixed = cells.filter(cell => cell && !cell.dynamic && cell !== moving)
  fixed.splice(chosen.at, 0, moving)
  table.cells = [...fixed, ...dynamic]
  let n = 0
  for (const cell of table.cells) {
    if (cell.dynamic) continue
    cell.index = n
    cell.col_no = n + 1
    cell.col = excelColLetter(n)
    n += 1
  }
  stepHeadersOrderNow.value = fixedHeaderIds(stepHeadersTables.value).join(',')
  recomputeStepHeaderGroups()
  headerMoveVisible.value = false
}

function canMoveHeader(table, index, dir) {
  const cells = table?.cells || []
  const cell = cells[index]
  if (!cell || cell.dynamic || !cell._edit) return false
  let j = index + dir
  while (j >= 0 && j < cells.length && cells[j]?.dynamic) j += dir
  return j >= 0 && j < cells.length && !cells[j]?.dynamic
}

function moveHeaderColumn(table, index, dir) {
  if (!canMoveHeader(table, index, dir)) return
  const cells = table.cells
  let j = index + dir
  while (cells[j]?.dynamic) j += dir
  const moved = cells[index]
  cells.splice(index, 1)
  cells.splice(j, 0, moved)
  let n = 0
  for (const cell of cells) {
    if (cell.dynamic) continue
    cell.index = n
    cell.col_no = n + 1
    cell.col = excelColLetter(n)
    n += 1
  }
  stepHeadersOrderNow.value = fixedHeaderIds(stepHeadersTables.value).join(',')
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
    const sampleRows = table.sample_set ? buildSampleRowsCached(table) : []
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

function formerHeaderText(cell) {
  const names = Array.isArray(cell?.former_names) ? cell.former_names.filter(Boolean) : []
  return names.length ? names.join('、') : '—'
}

function formerHeaderTitle(cell) {
  const names = Array.isArray(cell?.former_names) ? cell.former_names.filter(Boolean) : []
  if (!names.length) return ''
  return `旧表头「${names.join('、')}」对应现在的「${cell?.name || ''}」`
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

function onStepHeaderRequired(cell, value) {
  if (!cell || cell.config_id == null || cell.dynamic) return
  const required = value === '必填'
  patchStepHeaderCells(cell.config_id, { is_required: required })
  markStepHeaderEdit(cell.config_id, { is_required: required })
}

function headerDefinitions(data) {
  const rows = Array.isArray(data?.editable_rows) ? data.editable_rows : []
  if (!rows.length) return data
  const tables = []
  const bySection = new Map()
  for (const row of rows) {
    const section = row.section_name || ''
    let table = bySection.get(section)
    if (!table) {
      table = { name: section, scope_key: row.scope_key, cells: [] }
      bySection.set(section, table)
      tables.push(table)
    }
    const rule = String(row.expand_rule || '')
    table.cells.push({
      config_id: row.id,
      col: row.col_letter || '',
      index: row.col_index,
      col_no: row.col_no,
      name: row.header_name,
      former_names: Array.isArray(row.former_names) ? row.former_names : [],
      link_key: row.link_key || '',
      row_mode: row.row_mode,
      is_hidden: !!row.is_hidden,
      is_required: !!row.is_required,
      dynamic: !!row.dynamic,
      name_editable: !rule || rule === 'plant_total' || rule === 'plant_remark'
    })
  }
  const colCount = tables.reduce((max, table) => Math.max(max, table.cells.length), 0)
  return { ...data, tables, col_count: colCount, needs_period: false }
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
    stepHeadersMeta.value = headerDefinitions(data)
    recomputeStepHeaderGroups()
    rememberHeaderOrder()
  } catch (e) {
    stepHeadersMeta.value = null
    stepHeadersEdits.value = {}
    stepHeadersOrderBaseline.value = ''
    stepHeadersOrderNow.value = ''
    stepHeadersError.value = e?.message || String(e)
  } finally {
    stepHeadersLoading.value = false
  }
}

async function reloadProjectInfoHeaders() {
  if (!authenticated.value || mySuiteDraft.value) return
  try {
    const res = await getMyProjectSuites(mySuiteVersionId.value || null)
    if (res?.data) takeMySuitePayload(res.data)
  } catch {
    // 表头已保存。下次进入页面或切换版本时再取项目信息。
  }
}

async function saveStepHeaders() {
  const edits = Object.values(stepHeadersEdits.value || {})
  const order = stepHeadersOrderDirty.value ? fixedHeaderIds(stepHeadersTables.value) : []
  if (!edits.length && !order.length) return
  stepHeadersSaving.value = true
  try {
    const res = await saveModelProdSalesHeaderMeta(edits, order)
    if (res?.code !== undefined && res.code !== 0 && res.code !== 200) {
      throw new Error(res?.message || '保存失败')
    }
    ElMessage.success(res?.message || '表头配置已保存')
    stepHeadersEdits.value = {}
    await reloadStepHeaders()
    await reloadProjectInfoHeaders()
  } catch (e) {
    ElMessage.error(e?.message || String(e))
  } finally {
    stepHeadersSaving.value = false
  }
}

async function openStepHeaders(key) {
  if (!key) return
  plantConfigPane.value = 'header'
  stepHeadersKey.value = key
  stepHeadersPeriod.value = collectPeriod.value || genTemplatePeriod.value || currentPeriodValue()
  stepHeadersMeta.value = null
  stepHeadersEdits.value = {}
  await reloadStepHeaders()
}

const plantConfigVisible = ref(false)
watch(plantConfigVisible, (open) => {
  if (!open) reloadProjectInfoHeaders()
})
const plantConfigLoading = ref(false)
const plantConfigSaving = ref(false)
const plantConfigRows = ref([])
const plantConfigSortRows = ref([])
const plantConfigPane = ref('')
const TOP_GROUP_FALLBACK = [
  '销售预测', 'PMC回复出货', '投产计划-DP', '瓶颈投产-物料', '瓶颈投产-产能',
  '投产-光学差异', '模块投入', '模块-产能', '投产-模块差异', '模块产出'
]
const TOP_GROUP_DEFAULT = ['销售预测', 'PMC回复出货', '投产计划-DP', '瓶颈投产-物料', '瓶颈投产-产能', '模块产出']
const topGroupCatalog = ref(TOP_GROUP_FALLBACK.slice())
const topGroupLabels = ref(TOP_GROUP_DEFAULT.slice())
const topDeptLabels = ref(TOP_GROUP_FALLBACK.slice())
const topDeptLabelSets = ref([TOP_GROUP_FALLBACK.slice(), TOP_GROUP_FALLBACK.slice(), TOP_GROUP_FALLBACK.slice()])
const topDeptNames = ref(['量产', 'RD', '智禾'])
const yearEffectiveFrom = ref('2027-01')
const yearPlantYearsText = ref('2027')
const yearProjectYearsText = ref('2027,2028')

function orderTopLabels(raw) {
  const picked = Array.isArray(raw) ? raw.map((item) => String(item)) : []
  return topGroupCatalog.value.filter((label) => picked.includes(label))
}

const topLayoutPreview = computed(() => {
  const picked = topGroupCatalog.value.filter((label) => topGroupLabels.value.includes(label))
  const depts = topDeptNames.value.map((name) => String(name || '').trim() || '未填写')
  const lines = []
  let row = 2
  const groupStart = row
  picked.forEach((label) => {
    lines.push({ dept: '集团', row, label })
    row += 1
  })
  const groupEnd = Math.max(groupStart, row - 1)
  const deptBlocks = depts.map((name, idx) => {
    const deptPicked = orderTopLabels(topDeptLabelSets.value[idx])
    const startRow = row
    const blockLines = []
    deptPicked.forEach((label) => {
      lines.push({ dept: name, row, label })
      blockLines.push(label)
      row += 1
    })
    return {
      name,
      startRow,
      endRow: blockLines.length ? row - 1 : startRow,
      lines: blockLines
    }
  })
  return {
    group: { startRow: groupStart, endRow: groupEnd, lines: picked },
    deptBlocks,
    lines,
    reconcile: row,
    header: row + 2,
    dataStart: row + 3
  }
})

function topGroupRow(label) {
  const line = topLayoutPreview.value.lines.find((item) => item.dept === '集团' && item.label === label)
  return line ? `第 ${line.row} 行` : ''
}

function topDeptOrder(idx, label) {
  const picked = orderTopLabels(topDeptLabelSets.value[idx])
  const index = picked.indexOf(label)
  return index < 0 ? '' : index + 1
}

function deptHasLabel(idx, label) {
  return orderTopLabels(topDeptLabelSets.value[idx]).includes(label)
}

function topDeptRange(idx) {
  const block = topLayoutPreview.value.deptBlocks[idx]
  if (!block || !block.lines.length) return '没有类别'
  if (block.startRow === block.endRow) return `第 ${block.startRow} 行`
  return `第 ${block.startRow}–${block.endRow} 行`
}

const topSheetRows = computed(() => {
  const preview = topLayoutPreview.value
  const rows = [{ n: 1, dept: '部门', label: '类别', span: 1, kind: 'head' }]
  const lines = preview.lines
  let index = 0
  while (index < lines.length) {
    let end = index + 1
    while (end < lines.length && lines[end].dept === lines[index].dept && lines[end].row === lines[end - 1].row + 1) {
      end += 1
    }
    const kind = lines[index].dept === '集团' ? 'group' : 'dept'
    rows.push({
      n: lines[index].row,
      dept: lines[index].dept,
      label: lines[index].label,
      span: end - index,
      kind
    })
    for (let cursor = index + 1; cursor < end; cursor += 1) {
      rows.push({ n: lines[cursor].row, dept: '', label: lines[cursor].label, span: 0, kind })
    }
    index = end
  }
  rows.push({ n: preview.reconcile, dept: '', label: '空白', span: 1, kind: 'tail' })
  rows.push({ n: preview.reconcile + 1, dept: '', label: '表头', span: 1, kind: 'head' })
  rows.push({ n: preview.header, dept: '部门', label: '类别', span: 1, kind: 'head' })
  rows.push({ n: preview.dataStart, dept: '', label: '数据从这里起', span: 1, kind: 'data' })
  return rows
})
let plantRowSeq = 1

function blankPlantRow(code, formers) {
  const text = String(code == null ? '' : code)
  return {
    uid: plantRowSeq++,
    code: text,
    origin: text.trim(),
    formers: Array.isArray(formers) ? formers.map((item) => String(item)) : []
  }
}

function plantFormerHint(row) {
  const current = String(row?.code || '').trim()
  const seen = new Set()
  const names = []
  const add = (value) => {
    const text = String(value == null ? '' : value).trim()
    if (!text || text === current || seen.has(text)) return
    seen.add(text)
    names.push(text)
  }
  ;(row?.formers || []).forEach(add)
  add(row?.origin)
  return names.join('、')
}

async function openPlantConfig() {
  plantConfigPane.value = ''
  plantConfigVisible.value = true
  plantConfigLoading.value = true
  plantConfigRows.value = []
  plantConfigSortRows.value = []
  try {
    const res = await getModelProdSalesPlantConfig()
    const data = res?.data
    const plants = Array.isArray(data?.plants) ? data.plants : []
    if (plants.length) {
      plantConfigRows.value = plants.map((item) => blankPlantRow(
        item?.plantCode,
        item?.formerCodes
      ))
    } else {
    const codes = Array.isArray(data?.plantCodes) ? data.plantCodes : []
      plantConfigRows.value = (codes.length ? codes : ['']).map((code) => blankPlantRow(code, []))
    }
    const sorts = Array.isArray(data?.sortRows) ? data.sortRows : []
    plantConfigSortRows.value = sorts.map((row) => ({
      dept: String(row?.dept ?? ''),
      speed: String(row?.speed ?? '')
    }))
    const catalog = Array.isArray(data?.topGroupCatalog) && data.topGroupCatalog.length
      ? data.topGroupCatalog.map((item) => String(item))
      : TOP_GROUP_FALLBACK.slice()
    topGroupCatalog.value = catalog
    const picked = Array.isArray(data?.topGroupLabels) ? data.topGroupLabels.map((item) => String(item)) : []
    topGroupLabels.value = catalog.filter((label) => picked.includes(label))
    if (!topGroupLabels.value.length) {
      topGroupLabels.value = catalog.filter((label) => TOP_GROUP_DEFAULT.includes(label))
    }
    const deptPicked = Array.isArray(data?.topDeptLabels) ? data.topDeptLabels.map((item) => String(item)) : []
    const shared = orderTopLabels(deptPicked)
    const sharedLabels = shared.length ? shared : catalog.slice()
    topDeptLabels.value = sharedLabels
    const depts = Array.isArray(data?.topDeptNames) ? data.topDeptNames.map((item) => String(item)) : []
    topDeptNames.value = depts.length ? depts : ['量产', 'RD', '智禾']
    const sets = Array.isArray(data?.topDeptLabelSets) ? data.topDeptLabelSets : null
    topDeptLabelSets.value = topDeptNames.value.map((_, idx) => {
      const raw = sets && Array.isArray(sets[idx]) ? sets[idx] : sharedLabels
      const ordered = orderTopLabels(raw)
      return ordered.length ? ordered : sharedLabels.slice()
    })
    yearEffectiveFrom.value = String(data?.yearEffectiveFrom || '2027-01')
    yearPlantYearsText.value = String(data?.yearPlantYearsText || '2027')
    yearProjectYearsText.value = String(data?.yearProjectYearsText || '2027,2028')
  } catch (e) {
    ElMessage.error(e?.message || String(e))
    plantConfigRows.value = [blankPlantRow('', [])]
    plantConfigSortRows.value = []
    topGroupLabels.value = TOP_GROUP_DEFAULT.slice()
    topDeptLabels.value = TOP_GROUP_FALLBACK.slice()
    topDeptNames.value = ['量产', 'RD', '智禾']
    topDeptLabelSets.value = topDeptNames.value.map(() => TOP_GROUP_FALLBACK.slice())
    yearEffectiveFrom.value = '2027-01'
    yearPlantYearsText.value = '2027'
    yearProjectYearsText.value = '2027,2028'
  } finally {
    plantConfigLoading.value = false
  }
}

function onPlantConfigClosed() {
  plantConfigPane.value = ''
  plantConfigRows.value = []
  plantConfigSortRows.value = []
}

const capacityLoading = ref(false)
const capacitySaving = ref(false)
const capacityGridRef = ref(null)
const capacityFillGridRef = ref(null)
const capacityUploading = ref(false)
const capacityFillApplying = ref(false)
const capacityFillComparing = ref(false)
const capacityFillVisible = ref(false)
const capacityFillFile = ref(null)
const capacityFillResult = ref('')
const capacityFillMarks = ref(null)
const capacityFileRef = ref(null)
const capacityVersions = ref([])
const capacityVersionId = ref(null)
const capacityRows = shallowRef([])
const capacityMonthHeaders = ref([])
const capacityWeekHeaders = ref([])
const capacityKeyHeaders = ref([])
const headerLabelScopes = ref({ master: {}, plant: {}, group: {} })

function headerLabel(name, scope = 'master') {
  const scoped = headerLabelScopes.value?.[scope]?.[name]
  if (scoped) return scoped
  return name
}

function rememberHeaderLabels(data) {
  const scopes = data?.header_label_scopes
  const next = {
    master: { ...(headerLabelScopes.value.master || {}) },
    plant: { ...(headerLabelScopes.value.plant || {}) },
    group: { ...(headerLabelScopes.value.group || {}) }
  }
  if (scopes && typeof scopes === 'object') {
    if (scopes.master) next.master = { ...next.master, ...scopes.master }
    if (scopes.plant) next.plant = { ...next.plant, ...scopes.plant }
    if (scopes.group) next.group = { ...next.group, ...scopes.group }
  }
  const labels = data?.header_labels
  const scope = data?.header_label_scope
  if (labels && typeof labels === 'object' && (scope === 'master' || scope === 'plant' || scope === 'group')) {
    next[scope] = { ...next[scope], ...labels }
  }
  headerLabelScopes.value = next
}
const capacityMaintainFlag = ref(null)

const capacityCanMaintain = computed(() => {
  if (capacityMaintainFlag.value === null) return mpsIsPageManager.value
  return capacityMaintainFlag.value
})

const capacitySelected = computed(() =>
  capacityVersions.value.find((ver) => ver.id === capacityVersionId.value) || null
)

function applyCapacityPayload(data) {
  const body = data || {}
  capacityVersions.value = Array.isArray(body.versions) ? body.versions : []
  capacityVersionId.value = body.version_id || null
  capacityRows.value = Array.isArray(body.rows) ? body.rows : []
  capacityMonthHeaders.value = Array.isArray(body.month_headers) ? body.month_headers : []
  capacityWeekHeaders.value = Array.isArray(body.week_headers) ? body.week_headers : []
  capacityKeyHeaders.value = Array.isArray(body.key_headers) ? body.key_headers : []
  rememberHeaderLabels(body)
  if (typeof body.can_maintain === 'boolean') {
    capacityMaintainFlag.value = body.can_maintain
  }
}

async function loadCapacity(versionId) {
  capacityLoading.value = true
  try {
    const id = versionId === undefined ? capacityVersionId.value : versionId
    const res = await getCapacityVersions(id || undefined)
    applyCapacityPayload(res?.data)
  } catch (error) {
    mpsTip('error', error.message || '读取产能版本失败')
  } finally {
    capacityLoading.value = false
  }
}

async function openCapacityPane() {
  plantConfigPane.value = 'capacity'
  await loadCapacity(null)
}

async function onCapacityFile(event) {
  const input = event?.target
  const file = input?.files?.[0]
  if (input) input.value = ''
  if (!file) return
  capacityUploading.value = true
  try {
    const res = await uploadCapacityWorkbook(file)
    applyCapacityPayload(res?.data)
    mpsTip('success', res?.message || res?.data?.message || '已读取产能')
  } catch (error) {
    mpsTip('error', error.message || '上传产能失败')
  } finally {
    capacityUploading.value = false
  }
}

async function saveCapacityEdits() {
  if (!capacityVersionId.value || !capacityGridRef.value?.readRows) return
  capacitySaving.value = true
  try {
    const rows = await capacityGridRef.value.readRows()
    const res = await saveCapacityVersion(capacityVersionId.value, rows)
    applyCapacityPayload(res?.data)
    mpsTip('success', res?.message || res?.data?.message || '已保存')
  } catch (error) {
    mpsTip('error', error.message || '保存失败')
  } finally {
    capacitySaving.value = false
  }
}

async function restoreCapacity() {
  if (!capacityVersionId.value) return
  capacityLoading.value = true
  try {
    const res = await restoreCapacityVersion(capacityVersionId.value)
    applyCapacityPayload(res?.data)
    mpsTip('success', '已设为当前版本')
  } catch (error) {
    mpsTip('error', error.message || '切换版本失败')
  } finally {
    capacityLoading.value = false
  }
}

async function deleteCapacity() {
  if (!capacityVersionId.value) return
  try {
    await ElMessageBox.confirm('删除后不能恢复。', '删除产能版本', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      customClass: 'mps-notice-box',
      zIndex: MPS_MSGBOX_Z
    })
  } catch {
    return
  }
  capacityLoading.value = true
  try {
    const res = await deleteCapacityVersion(capacityVersionId.value)
    applyCapacityPayload(res?.data)
    mpsTip('success', '已删除该版本')
  } catch (error) {
    mpsTip('error', error.message || '删除版本失败')
  } finally {
    capacityLoading.value = false
  }
}

async function openCapacityFill(row) {
  capacityFillFile.value = row || null
  capacityFillResult.value = ''
  capacityFillMarks.value = null
  capacityFillVisible.value = true
  capacityFillComparing.value = true
  try {
    await loadCapacity(capacityVersionId.value)
    await runCapacityCompare()
  } finally {
    capacityFillComparing.value = false
  }
}

async function runCapacityCompare() {
  const fileId = capacityFillFile.value?.file_id
  if (!fileId) return
  if (!capacityVersionId.value) {
    capacityFillResult.value = '还没有产能版本。'
    return
  }
  capacityFillResult.value = '正在比对这份表…'
  try {
    const res = await compareCapacityVersion(fileId, capacityVersionId.value)
    const meta = res?.data || {}
    capacityFillResult.value = res?.message || meta.message || '比对完成'
    capacityFillMarks.value = marksFromFill(meta)
  } catch (error) {
    capacityFillMarks.value = null
    capacityFillResult.value = error.message || '比对失败'
  }
}

async function applyCapacityFill() {
  const fileId = capacityFillFile.value?.file_id
  if (!fileId || capacityFillComparing.value) return
  if (!capacityVersionId.value) {
    await loadCapacity(null)
  }
  if (!capacityVersionId.value) {
    capacityFillResult.value = '还没有产能版本。'
    return
  }
  capacityFillApplying.value = true
  try {
    if (!capacityFillGridRef.value?.readRows) {
      capacityFillResult.value = '表格还没打开。'
      return
    }
    const rows = await capacityFillGridRef.value.readRows()
    const saved = await saveCapacityVersion(capacityVersionId.value, rows)
    applyCapacityPayload(saved?.data)
    const res = await applyCapacityVersion(fileId, capacityVersionId.value)
    const meta = res?.data || {}
    const text = res?.message || meta.message || '已填入'
    if (meta.file_name && capacityFillFile.value) {
      capacityFillFile.value.file_name = meta.file_name
    }
    capacityFillVisible.value = false
    mpsTip('success', text)
    await refreshPanelOutput().catch(() => {})
  } catch (error) {
    capacityFillResult.value = error.message || '填充产能失败'
  } finally {
    capacityFillApplying.value = false
  }
}

function marksFromFill(meta) {
  const marks = {}
  const ok = Array.isArray(meta?.matched_ids) ? meta.matched_ids : []
  const miss = Array.isArray(meta?.missed_ids) ? meta.missed_ids : []
  ok.forEach((id) => {
    const key = Number(id)
    if (Number.isFinite(key)) marks[key] = 'ok'
  })
  miss.forEach((id) => {
    const key = Number(id)
    if (Number.isFinite(key)) marks[key] = 'miss'
  })
  return marks
}

function addPlantConfigRow() {
  plantConfigRows.value = [...plantConfigRows.value, blankPlantRow('', [])]
}

function removePlantConfigRow(idx) {
  if (plantConfigRows.value.length <= 1) return
  const next = plantConfigRows.value.slice()
  next.splice(idx, 1)
  plantConfigRows.value = next
}

function movePlantConfigRow(idx, delta) {
  const next = plantConfigRows.value.slice()
  const to = idx + delta
  if (to < 0 || to >= next.length) return
  const tmp = next[idx]
  next[idx] = next[to]
  next[to] = tmp
  plantConfigRows.value = next
}

function addSortConfigRow() {
  plantConfigSortRows.value = [...plantConfigSortRows.value, { dept: '', speed: '' }]
}

function removeSortConfigRow(idx) {
  const next = plantConfigSortRows.value.slice()
  next.splice(idx, 1)
  plantConfigSortRows.value = next
}

function moveSortConfigRow(idx, delta) {
  const next = plantConfigSortRows.value.slice()
  const to = idx + delta
  if (to < 0 || to >= next.length) return
  const tmp = next[idx]
  next[idx] = next[to]
  next[to] = tmp
  plantConfigSortRows.value = next
}

function toggleTopGroup(label, on) {
  topGroupLabels.value = topGroupCatalog.value.filter((item) => {
    if (item === label) return on
    return topGroupLabels.value.includes(item)
  })
}

function toggleTopDeptLabel(idx, label, on) {
  const sets = topDeptLabelSets.value.map((row) => (Array.isArray(row) ? row.slice() : []))
  const current = new Set(sets[idx] || [])
  if (on) current.add(label)
  else current.delete(label)
  sets[idx] = topGroupCatalog.value.filter((item) => current.has(item))
  topDeptLabelSets.value = sets
}

function setTopDept(idx, value) {
  const next = topDeptNames.value.slice()
  next[idx] = value
  topDeptNames.value = next
}

function addTopDept() {
  const last = topDeptLabelSets.value[topDeptLabelSets.value.length - 1]
  const copy = Array.isArray(last) && last.length ? last.slice() : topGroupCatalog.value.slice()
  topDeptNames.value = [...topDeptNames.value, '']
  topDeptLabelSets.value = [...topDeptLabelSets.value, copy]
}

function removeTopDept(idx) {
  if (topDeptNames.value.length <= 1) return
  const next = topDeptNames.value.slice()
  const sets = topDeptLabelSets.value.slice()
  next.splice(idx, 1)
  sets.splice(idx, 1)
  topDeptNames.value = next
  topDeptLabelSets.value = sets
}

function moveTopDept(idx, delta) {
  const next = topDeptNames.value.slice()
  const sets = topDeptLabelSets.value.map((row) => (Array.isArray(row) ? row.slice() : []))
  const to = idx + delta
  if (to < 0 || to >= next.length) return
  const tmp = next[idx]
  next[idx] = next[to]
  next[to] = tmp
  const tmpSet = sets[idx]
  sets[idx] = sets[to]
  sets[to] = tmpSet
  topDeptNames.value = next
  topDeptLabelSets.value = sets
}

async function saveYearWindow() {
  if (!mpsIsPageManager.value) {
    ElMessage.warning('仅管理用户可保存产销配置')
    return
  }
  plantConfigSaving.value = true
  try {
    const res = await saveModelProdSalesYearWindow(
      yearEffectiveFrom.value,
      yearPlantYearsText.value,
      yearProjectYearsText.value
    )
    const code = res?.code
    const ok = code === undefined || code === 0 || code === 200 || code === '0' || code === '200'
    if (!ok) {
      throw new Error(res?.message || '保存失败')
    }
    const data = res?.data
    yearEffectiveFrom.value = String(data?.yearEffectiveFrom || yearEffectiveFrom.value)
    yearPlantYearsText.value = String(data?.yearPlantYearsText || yearPlantYearsText.value)
    yearProjectYearsText.value = String(data?.yearProjectYearsText || yearProjectYearsText.value)
    ElMessage.success(res?.message || '年度窗口已保存')
  } catch (e) {
    ElMessage.error(e?.message || String(e))
  } finally {
    plantConfigSaving.value = false
  }
}

async function savePlantConfig() {
  if (!mpsIsPageManager.value) {
    ElMessage.warning('仅管理用户可保存产销配置')
    return
  }
  const plantRows = plantConfigRows.value
    .map((row) => {
      const code = String(row?.code == null ? '' : row.code).trim()
      const current = code
      const formers = []
      const seen = new Set()
      const add = (value) => {
        const text = String(value == null ? '' : value).trim()
        if (!text || text === current || seen.has(text)) return
        seen.add(text)
        formers.push(text)
      }
      ;(row?.formers || []).forEach(add)
      add(row?.origin)
      return { plantCode: code, formerCodes: formers }
    })
    .filter((row) => row.plantCode)
  if (!plantRows.length) {
    ElMessage.warning('至少配置一个厂别名称')
    return
  }
  const sortRows = plantConfigSortRows.value
    .map((row) => ({
      dept: String(row?.dept ?? '').trim(),
      speed: String(row?.speed ?? '').trim()
    }))
    .filter((row) => row.dept || row.speed)
  const groupLabels = topGroupCatalog.value.filter((label) => topGroupLabels.value.includes(label))
  const pairs = topDeptNames.value.map((name, idx) => ({
    name: String(name || '').trim(),
    labels: orderTopLabels(topDeptLabelSets.value[idx])
  })).filter((item) => item.name)
  const deptNames = pairs.map((item) => item.name)
  const deptLabelSets = pairs.map((item) => item.labels)
  const deptLabels = deptLabelSets[0] || []
  if (!groupLabels.length) {
    ElMessage.warning('集团至少勾选一个类别')
    return
  }
  if (!deptNames.length) {
    ElMessage.warning('至少配置一个上部部门')
    return
  }
  if (deptLabelSets.some((labels) => !labels.length)) {
    ElMessage.warning('每个部门至少勾选一个类别')
    return
  }
  plantConfigSaving.value = true
  try {
    const res = await saveModelProdSalesPlantConfig(
      plantRows.map((row) => row.plantCode),
      sortRows,
      plantRows,
      groupLabels,
      deptNames,
      deptLabels,
      deptLabelSets
    )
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
/** 第三步存储表固定可视高度：约为原先 140 的 1.5 倍 */
const MPS_OUTPUT_TABLE_HEIGHT = 210
const collectTablePage = ref(1)
const collectTablePageSize = ref(5)
const historyTablePage = ref(1)
const historyTablePageSize = ref(10)
const historyColumnFilters = ref({})
const editedColumnFilters = ref({})
const historyOutputTableRef = ref(null)
const editedOutputTableRef = ref(null)
const rollupHistoryRows = ref([])
const rollupHistoryLoading = ref(false)
const panelRollupRefreshing = ref(false)
const rollupping = ref(false)
const rollupDialogMode = ref('formula')
/** 临时：非权限汇总绕过第四步定版 */
const rollupDialogSkipConfirm = ref(false)
const rollupDialogVisible = ref(false)
const rollupSourceChoices = ref([])
const rollupSelectedFileIds = ref([])
const rollupUploading = ref(false)
const finalRollupUploading = ref(false)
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
const pendingGenSuiteVersionId = ref(null)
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
const exportStepText = ref('')
const exportStepSec = ref(0)
/** 后端回报的执行步骤（含进行中），未执行到的主阶段由 exportProgressRows 补上 */
const exportSteps = ref([])
const rollupElapsedSec = ref(0)

const publicInputRef = ref(null)
const rollupEditedInputRef = ref(null)
const finalRollupInputRef = ref(null)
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
  return authenticated.value
    && backendOnline.value !== false
    && !exporting.value
    && !integratingPeriod.value
    && !rollupping.value
})

const canConfirmGenExport = computed(() => {
  if (feishuInAppUploadBlocked.value) return false
  if (!genDialogPeriod.value || mineUploading.value || exporting.value) return false
  return !!genDialogFile.value
})

function dpExportModeLabel(mode) {
  if (mode === 'formula-dp-test') return '投产-DP测试A'
  if (mode === 'formula-dp-test-b') return '投产-DP测试B'
  return '生成产销'
}

const genExportConfirmLabel = computed(() => {
  if (mineUploading.value) return '上传中...'
  if (exporting.value) return '生成中...'
  return '确定'
})

const exportProgressText = computed(() => {
  if (integratingPeriod.value) return '正在准备本月数据…'
  if (exporting.value && exportMode.value === 'formula-dp-test') return '正在生成投产-DP测试A…'
  if (exporting.value && exportMode.value === 'formula-dp-test-b') return '正在生成投产-DP测试B…'
  if (exporting.value) return '正在生成产销…'
  return '处理中…'
})

/**
 * 生成产销完整步骤预告（与后端 planExportFinalSteps 对齐）。
 * 开跑时一次性罗列；执行中只改状态，不中途往表里插新行。
 */
const EXPORT_STEP_OUTLINE = [
  '月集成适配',
  '集成写表',
  '构建数据集',
  '写入各厂别产销 Sheet',
  '补齐厂别表',
  '分厂套周公式按宏写入',
  '项目瓶颈物料改为 SUM 分厂',
  '裁剪最终工作簿 Sheet',
  '项目/集团汇总标签色 + 项目隐藏1-12行并冻结表头',
  '项目信息套内对齐',
  '厂别月强制 SUM（跳过 5001；不改 Total）',
  'PMC与产能周格留空，项目废弃公式清掉',
  '分厂瓶颈>DP 条件格式（Excel 实时，无容差）',
  '输出 xlsx 文件',
  '按项目信息增量对齐',
  '保存结果'
]

function exportStepOutlineKey(name) {
  const n = String(name || '').trim()
  if (n.startsWith('补齐厂别表')) return '补齐厂别表'
  return n
}

const exportProgressRows = computed(() => {
  const busy = exporting.value || integratingPeriod.value
  const steps = Array.isArray(exportSteps.value) ? exportSteps.value : []
  if (!busy && !steps.length) return []

  const outline = EXPORT_STEP_OUTLINE.slice()

  const byKey = new Map()
  for (const name of outline) {
    byKey.set(exportStepOutlineKey(name), {
      name,
      elapsed_sec: 0,
      status: 'pending'
    })
  }
  for (const s of steps) {
    const name = String(s?.name || '').trim()
    if (!name) continue
    const key = exportStepOutlineKey(name)
    const status = s?.status === 'running'
      ? 'running'
      : s?.status === 'pending'
        ? 'pending'
        : 'done'
    byKey.set(key, {
      name,
      elapsed_sec: Number(s?.elapsed_sec) || 0,
      status
    })
  }

  const rows = outline.map((name) => byKey.get(exportStepOutlineKey(name))).filter(Boolean)
  // 后端若带出预告外步骤，按出现顺序接在对应预告之后；无锚点则追加末尾
  for (const s of steps) {
    const name = String(s?.name || '').trim()
    if (!name) continue
    const key = exportStepOutlineKey(name)
    if (outline.some((n) => exportStepOutlineKey(n) === key)) continue
    const status = s?.status === 'running'
      ? 'running'
      : s?.status === 'pending'
        ? 'pending'
        : 'done'
    rows.push({
      name,
      elapsed_sec: Number(s?.elapsed_sec) || 0,
      status
    })
  }
  return rows
})

function exportBusyLabel(mode) {
  if (integratingPeriod.value && (exportMode.value === mode || !exportMode.value)) {
    return '准备中...'
  }
  if (exporting.value && exportMode.value === mode) {
    return '生成中...'
  }
  if (mode === 'formula-dp-test') return '投产-DP测试A'
  if (mode === 'formula-dp-test-b') return '投产-DP测试B'
  return '生成产销'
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

function latestRecord(rows) {
  const list = Array.isArray(rows) ? rows.filter(row => row && (row.upload_time || row.uploader_username || row.file_name)) : []
  list.sort((a, b) => String(b?.upload_time || '').localeCompare(String(a?.upload_time || '')))
  const row = list[0]
  if (!row) return { who: '还没有', when: '', file: '' }
  return {
    who: row.uploader_username || '—',
    when: formatUploadTime(row.upload_time),
    file: row.file_name || ''
  }
}

const masterLatest = computed(() => latestRecord(masterRows.value))
const exportLatest = computed(() => latestRecord(historyRows.value))
const outputLatest = computed(() => latestRecord(outputHistoryRows.value))
const editedLatest = computed(() => latestRecord(editedSourceRows.value))
const confirmLatest = computed(() => latestRecord(confirmedTableRows.value))
const rollupLatest = computed(() => latestRecord(rollupHistoryRows.value))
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
const outputHistoryRows = computed(() =>
  filterRowsByCollectPeriod(historyRows.value).filter(isOwnHistoryRow)
)

function isOwnHistoryRow(row) {
  const me = String(authUsername.value || '').trim()
  if (!me) return true
  const who = String(row?.uploader_username || '').trim()
  return who === me
}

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

function buildColumnFilterOptions(values) {
  const seen = new Set()
  const out = []
  for (const raw of values) {
    const text = String(raw ?? '').trim() || '—'
    if (seen.has(text)) continue
    seen.add(text)
    out.push({ text, value: text })
  }
  return out.sort((a, b) => a.text.localeCompare(b.text, 'zh-CN'))
}

function uploadTimeDayLabel(row) {
  const formatted = formatUploadTime(row?.upload_time)
  if (!formatted || formatted === '—') return '—'
  return formatted.slice(0, 10)
}

function historyRowFilterValue(row, key) {
  if (key === 'upload_day') return uploadTimeDayLabel(row)
  if (key === 'uploader') return String(row?.uploader_username || '').trim() || '—'
  if (key === 'type') return historyTypeLabel(row)
  if (key === 'file_name') return String(row?.file_name || '').trim() || '—'
  return ''
}

function editedRowFilterValue(row, key) {
  if (key === 'upload_day') return uploadTimeDayLabel(row)
  if (key === 'uploader') return String(row?.uploader_username || '').trim() || '—'
  if (key === 'source') return editedSourceDisplay(row)
  if (key === 'file_name') return String(row?.file_name || '').trim() || '—'
  return ''
}

function rowMatchesColumnFilters(row, filters, valueOf) {
  const map = filters || {}
  for (const [key, selected] of Object.entries(map)) {
    if (!Array.isArray(selected) || !selected.length) continue
    if (!selected.includes(valueOf(row, key))) return false
  }
  return true
}

function onHistoryTableFilterChange(filters) {
  historyColumnFilters.value = filters || {}
  historyTablePage.value = 1
}

function onEditedTableFilterChange(filters) {
  editedColumnFilters.value = filters || {}
}

function resetOutputTableFilters() {
  historyColumnFilters.value = {}
  editedColumnFilters.value = {}
  historyOutputTableRef.value?.clearFilter?.()
  editedOutputTableRef.value?.clearFilter?.()
}

const historyUploadDayFilterOptions = computed(() =>
  buildColumnFilterOptions(outputHistoryRows.value.map(row => historyRowFilterValue(row, 'upload_day')))
)
const historyUploaderFilterOptions = computed(() =>
  buildColumnFilterOptions(outputHistoryRows.value.map(row => historyRowFilterValue(row, 'uploader')))
)
const historyTypeFilterOptions = computed(() =>
  buildColumnFilterOptions(outputHistoryRows.value.map(row => historyRowFilterValue(row, 'type')))
)
const historyFileNameFilterOptions = computed(() =>
  buildColumnFilterOptions(outputHistoryRows.value.map(row => historyRowFilterValue(row, 'file_name')))
)

const filteredHistoryRows = computed(() =>
  outputHistoryRows.value.filter(row =>
    rowMatchesColumnFilters(row, historyColumnFilters.value, historyRowFilterValue)
  )
)

const historyVisibleCountLabel = computed(() => {
  const total = outputHistoryRows.value.length
  const shown = filteredHistoryRows.value.length
  if (!total) return '0 条'
  if (shown === total) return `${total} 条`
  return `${shown} / ${total} 条`
})

const pagedPeriodOverviewRows = computed(() =>
  sliceTablePage(periodOverviewRows.value, collectTablePage.value, collectTablePageSize.value)
)
const pagedHistoryRows = computed(() =>
  sliceTablePage(filteredHistoryRows.value, historyTablePage.value, historyTablePageSize.value)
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
  if (pendingGenSuiteVersionId.value) {
    return '请选择月版本，按项目信息区已定版的「当前」生成并下载产销数据模板。'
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

function isSplitEditedRow(row) {
  if (!row) return false
  if (row.split_mark) return true
  const label = String(row.source_label || '')
  if (label === '拆分' || label.startsWith('拆分自')) return true
  const name = String(row.file_name || '')
  return name.startsWith('拆分_')
}

function splitSourceTitle(row) {
  if (!row) return '拆分'
  if (row.source_file_name) return `来自 ${row.source_file_name}`
  if (row.source_label && String(row.source_label).startsWith('拆分自')) return String(row.source_label)
  return '拆分'
}

function editedSourceDisplay(row) {
  if (!row) return '—'
  if (isSplitEditedRow(row)) {
    if (row.source_file_name) return `拆分自「${row.source_file_name}」`
    if (row.source_label) return String(row.source_label)
    return '拆分'
  }
  return row.source_label || '手改上传'
}

const editedUploadDayFilterOptions = computed(() =>
  buildColumnFilterOptions(editedSourceRows.value.map(row => editedRowFilterValue(row, 'upload_day')))
)
const editedUploaderFilterOptions = computed(() =>
  buildColumnFilterOptions(editedSourceRows.value.map(row => editedRowFilterValue(row, 'uploader')))
)
const editedSourceFilterOptions = computed(() =>
  buildColumnFilterOptions(editedSourceRows.value.map(row => editedRowFilterValue(row, 'source')))
)
const editedFileNameFilterOptions = computed(() =>
  buildColumnFilterOptions(editedSourceRows.value.map(row => editedRowFilterValue(row, 'file_name')))
)

const filteredEditedSourceRows = computed(() =>
  editedSourceRows.value.filter(row =>
    rowMatchesColumnFilters(row, editedColumnFilters.value, editedRowFilterValue)
  )
)

const editedVisibleCountLabel = computed(() => {
  const total = editedSourceRows.value.length
  const shown = filteredEditedSourceRows.value.length
  if (!total) return '0 条'
  if (shown === total) return `${total} 条`
  return `${shown} / ${total} 条`
})

/** 第六步汇总弹窗：仅已确认 */
const rollupConfirmedSourceRows = computed(() =>
  (rollupSourceChoices.value || []).filter(row => row?.source_type === 'confirmed'
    || row?.file_category === 'model_prod_sales_confirmed')
)

/** 临时非权限汇总：第三步公式/数据/手改 */
const rollupStep3SourceRows = computed(() =>
  (rollupSourceChoices.value || []).filter(row => {
    const cat = String(row?.file_category || '')
    const type = String(row?.source_type || '')
    return cat === 'model_prod_sales_formula'
      || cat === 'model_prod_sales_data'
      || cat === 'model_prod_sales_edited'
      || type === 'history_formula'
      || type === 'history_data'
      || type === 'edited_upload'
  })
)

const rollupDialogTableRows = computed(() =>
  rollupDialogSkipConfirm.value ? rollupStep3SourceRows.value : rollupConfirmedSourceRows.value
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
    return '该文件已定版，请先到第四步「取消定版」后再删除'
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
  if (isRunningHistoryRow(row)) return '生成中，完成后可定版'
  if (!isOwnUploadRow(row)) return '只能定版本人生成或上传的表'
  if (isAlreadyConfirmedSource(row)) return '该文件已定版，不能再次定版'
  if (myConfirmedMeta.value?.confirmed) {
    return '本人本月已有定版，再定版其它文件将报错；请先到第四步取消定版'
  }
  return '定版后进入第四步，供产销汇总勾选（人+月唯一）'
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
    drawerTitle: '公共数据',
    drawerLead: '',
    guideSection: 'g-fill'
  },
  master: {
    drawerTitle: '一、项目信息区',
    drawerLead: '',
    guideSection: 'g-fill'
  },
  collect: {
    drawerTitle: '二、生成产销表',
    drawerLead: '',
    guideSection: 'g-plant'
  },
  export: {
    drawerTitle: '二、生成产销表',
    drawerLead: '',
    guideSection: 'g-plant'
  },
  output: {
    drawerTitle: '三、产销表存储',
    drawerLead: '',
    guideSection: 'g-plant'
  },
  confirm: {
    drawerTitle: '四、定版',
    drawerLead: '',
    guideSection: 'g-fill'
  },
  rollup: {
    drawerTitle: '五、产销汇总',
    drawerLead: '',
    guideSection: 'g-sumrows'
  }
}

const flowSteps = computed(() => {
  const dMaster = hasMasterFile.value
  const dExport = hasExportHistory.value || !!lastResult.value?.file_id
  const dOutput = (outputHistoryRows.value?.length || 0) > 0 || dExport
  const dConfirm = (confirmedTableRows.value?.length || 0) > 0
  const dRollup = hasRollupHistory.value || !!lastRollupResult.value?.file_id
  const flags = [dMaster, dExport, dOutput, dConfirm, dRollup]
  const currentIdx = flags.findIndex(done => !done)
  const current = currentIdx < 0 ? 0 : currentIdx + 1
  return [
    {
      key: 'master',
      title: '项目信息区',
      desc: '填写项目信息，生成填报模板',
      moduleId: 'mps-mod-master',
      done: dMaster,
      current: current === 1
    },
    {
      key: 'export',
      title: '生成产销表',
      desc: '根据个人填报信息生成个人产销数据表',
      moduleId: 'mps-mod-export',
      done: dExport,
      current: current === 2
    },
    {
      key: 'output',
      title: '产销表存储',
      desc: '上传个人产销数据表',
      moduleId: 'mps-mod-output',
      done: dOutput,
      current: current === 3
    },
    {
      key: 'confirm',
      title: '定版',
      desc: '本月定版一份产销表（人+月唯一）',
      moduleId: 'mps-mod-confirm',
      done: dConfirm,
      current: current === 4
    },
    {
      key: 'rollup',
      title: '产销汇总',
      desc: '勾选定版表，合并为终表',
      moduleId: 'mps-mod-rollup',
      done: dRollup,
      current: current === 5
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

watch(filteredHistoryRows, (rows) => {
  clampTablePage(historyTablePage, historyTablePageSize, rows.length)
})

watch(rollupHistoryRows, (rows) => {
  clampTablePage(rollupTablePage, rollupTablePageSize, rows.length)
})

watch(collectTablePageSize, () => {
  clampTablePage(collectTablePage, collectTablePageSize, periodOverviewRows.value.length)
})

watch(historyTablePageSize, () => {
  clampTablePage(historyTablePage, historyTablePageSize, filteredHistoryRows.value.length)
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
 * 「逻辑说明」放在左侧「产销配置」下方，不占用 Main / 本页顶栏。
 */
const embedInParent = isEmbedInParentFrame()
const showLocalMpsHeader = computed(() => !embedInParent)
const showLocalYearChange = (() => {
  if (typeof window === 'undefined') return false
  const host = String(window.location.hostname || '').toLowerCase()
  return host === 'localhost' || host === '127.0.0.1' || host === '::1'
})()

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
  if (!detail) return null
  const step = { key: activeFlowKey.value, ...detail }
  if (step.key === 'public') {
    step.drawerLead = `已放在「产销配置」里。上传公共 PCS（坑位1）供填报按「${headerLabel('项目号')}」匹配。坑位2「5001」可以上传，生成产销不会把它贴进结果。`
  }
  return step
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
  exportStepText.value = ''
  exportStepSec.value = 0
  // 开跑即整表罗列（pending）；后端 poll 只更新状态，不靠执行途中再插行
  exportSteps.value = EXPORT_STEP_OUTLINE
    .map((name) => ({ name, elapsed_sec: 0, status: 'pending' }))
  exportTimerId = setInterval(() => {
    exportElapsedSec.value += 1
    if (exportElapsedSec.value % 2 === 0) {
      pollExportStep()
    }
  }, 1000)
  pollExportStep()
}

async function pollExportStep() {
  if (!exporting.value && !integratingPeriod.value) return
  try {
    const res = await getModelProdSalesFinalGenerateStatus()
    const jobs = res?.data?.jobs
    const job = Array.isArray(jobs) ? jobs[0] : null
    if (job?.step) {
      exportStepText.value = job.step
      exportStepSec.value = Number(job.step_elapsed_sec) || 0
    }
    exportSteps.value = Array.isArray(job?.steps) ? job.steps : []
  } catch (error) {
    /* 轮询失败不影响生成 */
  }
}

function stopExportTimer() {
  if (exportTimerId) {
    clearInterval(exportTimerId)
    exportTimerId = null
  }
  exportElapsedSec.value = 0
  exportStepText.value = ''
  exportStepSec.value = 0
  exportSteps.value = []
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
    mpsTip('error', error?.message || '刷新失败')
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
    mySuiteHeaders.value = []
    mySuiteRows.value = []
    mySuiteRequiredHeaders.value = []
    mySuiteVersions.value = []
    mySuiteVersionId.value = null
    mySuiteCurrentVersionId.value = null
    mySuiteDraft.value = false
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
  const suiteQuiet = mySuiteRows.value.length > 0
  if (!suiteQuiet) mySuiteLoading.value = true
  try {
    const [publicRes, masterRes, mineRes, historyRes, bundleRes, rollupRes, sourcesRes, suiteRes] = await Promise.all([
      getModelProdSalesPublicSheets(),
      getModelProdSalesMasterList(),
      getModelProdSalesMineList(collectPeriod.value),
      getModelProdSalesIntegrateHistory(),
      getModelProdSalesPersonalBundles(),
      getModelProdSalesRollupHistory(collectPeriod.value),
      collectPeriod.value
        ? getModelProdSalesRollupSources(collectPeriod.value).catch(() => null)
        : Promise.resolve(null),
      getMyProjectSuites(mySuiteVersionId.value || null).catch(() => null)
    ])
    publicSheets.value = Array.isArray(publicRes?.data) ? publicRes.data : []
    masterFiles.value = Array.isArray(masterRes?.data) ? masterRes.data : []
    historyRows.value = Array.isArray(historyRes?.data) ? historyRes.data : []
    personalBundles.value = Array.isArray(bundleRes?.data) ? bundleRes.data : []
    if (suiteRes?.data && !mySuiteDraft.value) {
      takeMySuitePayload(suiteRes.data)
    }
    personalFiles.value = Array.isArray(mineRes?.data) ? mineRes.data : []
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
    mySuiteLoading.value = false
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
  resetOutputTableFilters()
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

async function onAuthReady() {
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

function pickRollupEditedFile() {
  if (blockUploadIfFeishuInApp()) return
  rollupEditedInputRef.value?.click()
}

function pickFinalRollupFile() {
  if (blockUploadIfFeishuInApp()) return
  finalRollupInputRef.value?.click()
}

async function onFinalRollupUpload(event) {
  const input = event?.target
  const file = input?.files?.[0]
  resetInput(input)
  if (!file) return
  if (blockUploadIfFeishuInApp()) return
  if (!(await probeBackend())) {
    mpsTip('error', 'POI 后端未连接')
    return
  }
  finalRollupUploading.value = true
  try {
    const res = await uploadFinalRollup(file, collectPeriod.value)
    mpsTip('success', res?.data?.message || res?.message || '终表已上传')
    await refreshStepRollup()
  } catch (error) {
    mpsTip('error', error.message || '上传终表失败')
  } finally {
    finalRollupUploading.value = false
  }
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
  clearUploadIssues()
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
        customClass: 'mps-notice-box mps-notice-box--wide',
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
      `根据「${sourceLabel}」生成「${nextLabel}」，写入${destHint}。`,
      '生成下月产销表',
      {
        confirmButtonText: '生成',
        cancelButtonText: '取消',
        type: 'warning',
        customClass: 'mps-notice-box',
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
          confirmButtonText: '确定',
          customClass: 'mps-notice-box mps-notice-box--wide',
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
          confirmButtonText: '确定',
          customClass: 'mps-notice-box',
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

function openMasterHistoryDrawer() {
  masterHistoryVisible.value = true
}

const mySuiteLoading = ref(false)
const mySuiteBusy = ref(false)
const mySuiteHeaders = ref([])
const mySuiteRows = ref([])
const mySuiteReadFileId = ref(null)
const mySuiteApplyIds = ref([])
const mySuiteDraft = ref(false)
const mySuiteVersions = ref([])
const mySuiteVersionId = ref(null)
const mySuiteCurrentVersionId = ref(null)
const syncingFileId = ref(null)
const mySuiteVersionGuard = ref(false)

const SUITE_MIN_ROWS = 10

const suiteDisplayRows = computed(() =>
  (mySuiteRows.value || []).filter(row => !row.deleted)
)

const mySuiteFileOptions = computed(() => {
  const seen = new Set()
  const out = []
  const push = (row, tag) => {
    const id = row?.file_id
    if (!id || seen.has(id)) return
    seen.add(id)
    const name = row.file_name || row.fileName || `文件 ${id}`
    out.push({ file_id: id, label: `${tag} · ${name}` })
  }
  ;(personalFiles.value || []).forEach(row => push(row, '个人'))
  ;(historyRows.value || []).forEach(row => push(row, '生成'))
  ;(editedSourceRows.value || []).forEach(row => push(row, '手改'))
  ;(rollupHistoryRows.value || []).forEach(row => push(row, '汇总'))
  return out
})

function mapSuiteRows(data) {
  const headers = Array.isArray(data?.headers) ? data.headers : []
  const rows = (Array.isArray(data?.suites) ? data.suites : []).map(suite => ({
    uid: suite?.uid || '',
    deleted: !!suite?.deleted,
    fields: { ...(suite?.fields || {}) },
    origin: { ...(suite?.origin || suite?.fields || {}) }
  }))
  return { headers, rows }
}

function mySuiteRowClass({ row }) {
  return row?.deleted ? 'mps-suite-deleted' : ''
}

function versionIdOf(value) {
  if (value == null || value === '') return null
  const id = Number(value)
  return Number.isFinite(id) ? id : null
}

function takeMySuitePayload(data) {
  const mapped = mapSuiteRows(data)
  rememberHeaderLabels(data)
  mySuiteHeaders.value = mapped.headers
  mySuiteRows.value = mapped.rows
  mySuiteRequiredHeaders.value = Array.isArray(data?.required_headers)
    ? data.required_headers.map(name => String(name || '').trim()).filter(Boolean)
    : []
  mySuiteVersions.value = (Array.isArray(data?.versions) ? data.versions : []).map(ver => ({
    ...ver,
    id: versionIdOf(ver?.id)
  })).filter(ver => ver.id != null)
  mySuiteVersionGuard.value = true
  mySuiteVersionId.value = versionIdOf(data?.version_id)
  mySuiteCurrentVersionId.value = versionIdOf(data?.current_version_id)
  mySuiteDraft.value = false
  nextTick(() => {
    mySuiteVersionGuard.value = false
  })
}

function versionOptionLabel(ver) {
  const time = formatUploadTime(ver?.created_at || ver?.updated_at)
  let n = Number(ver?.suite_count)
  if (!Number.isFinite(n)) n = 0
  if (ver?.id != null && ver.id === mySuiteVersionId.value) n = suiteDisplayRows.value.length
  return time ? `${time} · ${n}条` : `${n}条`
}

const MY_SUITE_VERSION_LIMIT = 3

async function trimMySuiteVersions() {
  const list = mySuiteVersions.value || []
  if (list.length <= MY_SUITE_VERSION_LIMIT) return
  const overflow = list.slice(MY_SUITE_VERSION_LIMIT)
  for (const ver of overflow) {
    if (!ver?.id) continue
    try {
      const res = await deleteMyProjectSuites(ver.id)
      takeMySuitePayload(res?.data)
    } catch {
      break
    }
  }
  if (overflow.length) {
    mpsTip('info', `版本最多保留 ${MY_SUITE_VERSION_LIMIT} 个，已删除最旧的`)
  }
}

const suiteVersionRows = computed(() => (mySuiteVersions.value || []).slice(0, MY_SUITE_VERSION_LIMIT))
const hasCurrentSuiteVersion = computed(() =>
  suiteVersionRows.value.some(row => isSuiteVersionCurrent(row))
)
const suiteFileNameColWidth = computed(() => {
  let maxChars = 4
  for (const row of suiteVersionRows.value) {
    let text = suiteFileName(row) || ''
    if (isSuiteVersionCurrent(row)) text += ' 当前'
    maxChars = Math.max(maxChars, text.length)
  }
  return Math.min(Math.max(maxChars * 8 + 28, 140), 360)
})

function isSuiteVersionCurrent(row) {
  if (!row) return false
  if (row.current) return true
  const id = versionIdOf(row.id)
  return id != null && id === mySuiteCurrentVersionId.value
}

async function finalizeSuiteVersion(row) {
  if (mySuiteBusy.value) return
  const id = versionIdOf(row?.id)
  if (!id) {
    mpsTip('warning', '请选择一版项目信息')
    return
  }
  if (isSuiteVersionCurrent(row)) {
    mpsTip('info', '这一版已经是「当前」')
    return
  }
  mySuiteBusy.value = true
  try {
    const res = await restoreMyProjectSuites(id)
    takeMySuitePayload(res?.data)
    mpsTip('success', '已标成「当前」')
  } catch (error) {
    mpsTip('error', error.message || '选择当前失败')
  } finally {
    mySuiteBusy.value = false
  }
}

const suiteOoOpening = ref(false)
const suiteOoVisible = ref(false)
const suiteOoSrc = ref('')
const suiteOoTitle = ref('')
const suiteOoMode = ref('edit')
const suiteOoSaving = ref(false)
const suiteOoHint = ref('')
const suiteOoFile = ref(null)
const suiteOoAlertTitle = ref('提示')
const suiteOoAlertText = ref('')
let suiteOoPoll = null
let suiteOoSaveLock = false

function showSuiteAlert(title, text) {
  suiteOoAlertTitle.value = title || '提示'
  suiteOoAlertText.value = text || ''
}

function closeSuiteAlert() {
  suiteOoAlertText.value = ''
  suiteOoAlertTitle.value = '提示'
}

function suiteFileName(ver) {
  const time = formatUploadTime(ver?.created_at || ver?.updated_at)
  const n = Number(ver?.suite_count)
  const count = Number.isFinite(n) ? n : 0
  return time ? `项目信息 ${time} ${count}条.xlsm` : `项目信息 ${count}条.xlsm`
}

function saveBlobAs(blob, name) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.style.display = 'none'
  document.body.appendChild(a)
  a.click()
  setTimeout(() => {
    try { a.remove() } catch { /* 忽略 */ }
    try { URL.revokeObjectURL(url) } catch { /* 忽略 */ }
  }, 1000)
}

async function downloadSuiteVersion(ver) {
  try {
    const blob = await fetchMySuiteWorkbookBlob({
      versionId: ver?.id,
      period: collectPeriod.value
    })
    saveBlobAs(blob, suiteFileName(ver))
  } catch (error) {
    mpsTip('error', error.message || '下载失败')
  }
}

const suiteOoVersionId = ref(null)

async function openSuiteWorkbook({ versionId, empty, title, mode }) {
  if (suiteOoOpening.value) return
  suiteOoOpening.value = true
  try {
    const scope = await getOoScope()
    const enabled = !!(scope?.data?.data?.onlyoffice)
    if (!enabled) {
      mpsTip('error', 'ONLYOFFICE 未启用，在线打开暂时不可用')
      return
    }
    const blob = await fetchMySuiteWorkbookBlob({
      versionId,
      empty,
      period: collectPeriod.value
    })
    const name = title || (empty ? '项目信息-空表.xlsm' : '项目信息.xlsm')
    const file = new File([blob], name, {
      type: 'application/vnd.ms-excel.sheet.macroEnabled.12'
    })
    const uploaded = await uploadMpsWorkbook(file)
    const item = uploaded?.data?.data
    if (!item?.id) throw new Error('在线表没有打开')
    suiteOoFile.value = { id: item.id, fileName: item.fileName || name }
    suiteOoTitle.value = item.fileName || name
    suiteOoMode.value = mode === 'view' ? 'view' : 'edit'
    suiteOoVersionId.value = empty ? null : versionIdOf(versionId)
    suiteOoSrc.value = onlyOfficeFrameUrl(item.id, suiteOoMode.value)
    suiteOoVisible.value = true
  } catch (error) {
    mpsTip('error', error.message || '打开失败')
  } finally {
    suiteOoOpening.value = false
  }
}

function openEmptySuiteSheet() {
  openSuiteWorkbook({ empty: true, title: '项目信息-空表.xlsm', mode: 'edit' })
}

function openSuiteVersion(ver, mode) {
  openSuiteWorkbook({
    versionId: ver?.id,
    empty: false,
    title: suiteFileName(ver),
    mode
  })
}

function suiteOoWindow() {
  const host = document.querySelector('.mps-oo-layer')
  const frame = host && host.querySelector('.mps-oo-frame')
  try {
    return frame && frame.contentWindow
  } catch {
    return null
  }
}

async function closeSuiteEditor() {
  if (suiteOoPoll) {
    clearTimeout(suiteOoPoll)
    suiteOoPoll = null
  }
  const id = suiteOoFile.value?.id
  suiteOoVisible.value = false
  suiteOoSrc.value = ''
  suiteOoSaving.value = false
  suiteOoHint.value = ''
  suiteOoSaveLock = false
  suiteOoFile.value = null
  suiteOoVersionId.value = null
  closeSuiteAlert()
  if (id) {
    try { await deleteOoFile(id) } catch { /* 临时表关掉即可 */ }
  }
}

const mySuiteRequiredHeaders = ref([])

async function saveSuiteEditor() {
  if (suiteOoSaving.value || suiteOoSaveLock || !suiteOoFile.value?.id) return
  closeSuiteAlert()
  const win = suiteOoWindow()
  suiteOoHint.value = '正在核对必填…'
  try {
    if (win && typeof win.pvaCheckSuiteRequired === 'function') {
      const checked = await win.pvaCheckSuiteRequired(mySuiteRequiredHeaders.value || [])
      if (checked && !checked.skip && checked.gap) {
        suiteOoHint.value = ''
        showSuiteAlert('必填还没填', checked.gap)
        return
      }
    }
  } catch { /* 核对不了就继续，导入时后端还会再查 */ }

  if (!win || typeof win.pvaExportWorkbook !== 'function') {
    suiteOoHint.value = ''
    showSuiteAlert('保存失败', '编辑器还不能导出当前表，请关掉后重新打开再试')
    return
  }

  suiteOoSaveLock = true
  suiteOoSaving.value = true
  suiteOoHint.value = '正在导出当前表…'
  try {
    const blob = await win.pvaExportWorkbook()
    suiteOoHint.value = '正在核对必填…'
    const file = new File([blob], suiteOoFile.value.fileName || '项目信息.xlsm', {
      type: 'application/vnd.ms-excel.sheet.macroEnabled.12'
    })
    const targetVersionId = suiteOoVersionId.value
    const imported = await importMySuiteWorkbook(file, targetVersionId)
    if (imported?.data) takeMySuitePayload(imported.data)
    if (!targetVersionId) await trimMySuiteVersions()
    suiteOoSaving.value = false
    suiteOoHint.value = ''
    suiteOoSaveLock = false
    await closeSuiteEditor()
    mpsTip('success', targetVersionId ? '已保存到这一版' : '已保存，并记为一个新版本')
  } catch (error) {
    suiteOoSaving.value = false
    suiteOoHint.value = ''
    suiteOoSaveLock = false
    const text = suiteSaveErrorText(error)
    const title = /还没填|必填/.test(text) ? '必填还没填' : '保存失败'
    showSuiteAlert(title, text)
  }
}

function suiteSaveErrorText(error) {
  const raw = (error && error.message) ? String(error.message) : String(error || '')
  if (!raw) return '保存失败'
  if (/Failed to fetch|NetworkError|Load failed|network/i.test(raw)) {
    return '本机页面保存时，编辑器导出地址在远端文档服务上，浏览器直连会被跨域拦住；现已改由本机 PVA 代拉。若仍出现这句话，请确认本机 pva-service（8082）和 poi 都在跑，然后关掉表重开再保存。'
  }
  return raw
}

async function deleteMySuiteVersion(ver) {
  const id = ver?.id
  if (!id || mySuiteBusy.value) return
  const label = versionOptionLabel(ver)
  try {
    await ElMessageBox.confirm(`删除 ${label} ？`, '删除版本', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      customClass: 'mps-notice-box',
      zIndex: MPS_MSGBOX_Z
    })
  } catch {
    return
  }
  mySuiteVersionGuard.value = true
  mySuiteBusy.value = true
  try {
    const res = await deleteMyProjectSuites(id)
    takeMySuitePayload(res?.data)
    mpsTip('success', '已删除该版本')
  } catch (error) {
    mySuiteVersionGuard.value = false
    mpsTip('error', error.message || '删除版本失败')
  } finally {
    mySuiteBusy.value = false
  }
}

async function selectMySuiteVersion(id) {
  if (mySuiteVersionGuard.value || !id) return
  const chosen = (mySuiteVersions.value || []).find(item => item.id === id)
  const alreadyCurrent = !!(chosen && (chosen.current || chosen.id === mySuiteCurrentVersionId.value))
  mySuiteLoading.value = true
  try {
    const res = alreadyCurrent
      ? await getMyProjectSuites(id)
      : await restoreMyProjectSuites(id)
    takeMySuitePayload(res?.data)
  } catch (error) {
    mpsTip('error', error.message || '切换版本失败')
  } finally {
    mySuiteLoading.value = false
  }
}

async function syncProjectFromFile(row) {
  const fileId = row?.file_id
  if (!fileId) return
  syncingFileId.value = fileId
  mySuiteBusy.value = true
  try {
    const res = await syncMyProjectSuites(fileId)
    takeMySuitePayload(res?.data)
    const name = row.file_name || `文件 ${fileId}`
    mpsTip('success', `已从「${name}」同步 ${mySuiteRows.value.length} 套，记为新版本`)
    document.getElementById('mps-mod-master')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  } catch (error) {
    mpsTip('error', error.message || '同步项目失败')
  } finally {
    syncingFileId.value = null
    mySuiteBusy.value = false
  }
}

async function readMySuiteFile() {
  if (!mySuiteReadFileId.value) {
    mpsTip('error', '先选择一个 Excel')
    return
  }
  mySuiteBusy.value = true
  try {
    const res = await readMyProjectSuites(mySuiteReadFileId.value)
    takeMySuitePayload(res?.data)
    mySuiteDraft.value = true
    mpsTip('success', `已读取 ${mySuiteRows.value.length} 套，保存后才写入数据库`)
  } catch (error) {
    mpsTip('error', error.message || '读取失败')
  } finally {
    mySuiteBusy.value = false
  }
}

const nameCheckVisible = ref(false)
const nameCheckRows = ref([])
const nameCheckSavedText = ref('')
const nameCheckMode = ref('')
const nameCheckApplying = ref(false)
const nameCheckCanApply = computed(() => nameCheckRows.value.some(row => String(row.latest || '').trim()))

function nameWarningRows(data) {
  const list = data && data.name_warnings
  if (!Array.isArray(list)) return []
  return list.filter(item => item && typeof item === 'object').map(item => ({
    index: Number(item.index) || 0,
    code: item.code || '',
    current: item.current || '',
    latest: item.latest || '',
    kind: item.kind || 'mismatch'
  }))
}

function showNameCheck(data, savedText, mode) {
  const rows = nameWarningRows(data)
  if (!rows.length) {
    nameCheckVisible.value = false
    mpsTip('success', savedText)
    return false
  }
  nameCheckRows.value = rows
  nameCheckSavedText.value = savedText
  nameCheckMode.value = mode
  nameCheckVisible.value = true
  return true
}

function nameCheckKindLabel(kind) {
  if (kind === 'missing') return '库中没有'
  if (kind === 'empty') return `${headerLabel('大机种')}为空`
  return '名称不同'
}

function nameCheckRowClass({ row }) {
  return row?.kind === 'missing' ? 'is-missing' : 'is-diff'
}

function applyLatestName(fields, latest) {
  const key = headerLabel('大机种')
  const next = { ...(fields || {}) }
  next[key] = latest
  if (key !== '大机种') delete next['大机种']
  return next
}

function applyLatestToSuiteRows(hits) {
  const byIndex = new Map(hits.map(item => [Number(item.index), item.latest]))
  let n = 0
  mySuiteRows.value = (mySuiteRows.value || []).map(item => {
    if (item?.deleted) return item
    n += 1
    const latest = byIndex.get(n)
    if (!latest) return item
    return { ...item, fields: applyLatestName(item.fields, latest) }
  })
}

function gridRowInNameCheck(row) {
  if (nameCheckMode.value === 'file') {
    return masterGridHeaders.value.some(header => header !== 'Total良率' && String(row?.[header] ?? '').trim())
  }
  return masterGridRowHasContent(row)
}

function applyLatestToGridRows(hits) {
  const byIndex = new Map(hits.map(item => [Number(item.index), item.latest]))
  let n = 0
  const rows = masterGridRows.value.map(row => {
    if (!gridRowInNameCheck(row)) return row
    n += 1
    const latest = byIndex.get(n)
    if (!latest) return row
    const key = headerLabel('大机种')
    const next = { ...row, [key]: latest }
    if (key !== '大机种') delete next['大机种']
    return next
  })
  masterGridRows.value = rows
}

async function applyLatestProjectNames() {
  const hits = nameCheckRows.value.filter(row => String(row.latest || '').trim())
  if (!hits.length) {
    nameCheckVisible.value = false
    return
  }
  nameCheckApplying.value = true
  const mode = nameCheckMode.value
  try {
    if (mode === 'list') {
      applyLatestToSuiteRows(hits)
      const res = await saveMyProjectSuites(mySuiteRows.value, mySuiteVersionId.value)
      takeMySuitePayload(res?.data)
      mySuiteDraft.value = false
      showNameCheck(res?.data, `已按项目库名称更新 ${hits.length} 套`, 'list')
      return
    }
    applyLatestToGridRows(hits)
    nameCheckVisible.value = false
    await saveMasterGrid(false)
  } catch (error) {
    mpsTip('error', error.message || '按最新项目名填写失败')
  } finally {
    nameCheckApplying.value = false
  }
}

async function saveMySuites() {
  mySuiteBusy.value = true
  try {
    const res = await saveMyProjectSuites(mySuiteRows.value, mySuiteVersionId.value)
    takeMySuitePayload(res?.data)
    await trimMySuiteVersions()
    mySuiteDraft.value = false
    showNameCheck(res?.data, '项目信息已保存，并记为一个新版本', 'list')
    return true
  } catch (error) {
    mpsTip('error', error.message || '保存失败')
    return false
  } finally {
    mySuiteBusy.value = false
  }
}

async function applyMySuites() {
  if (!mySuiteApplyIds.value.length) {
    mpsTip('error', '先选择要填入的 Excel')
    return
  }
  const saved = await saveMySuites()
  if (!saved) return
  mySuiteBusy.value = true
  try {
    const res = await applyMyProjectSuites(mySuiteApplyIds.value)
    const files = res?.data?.files || []
    const updated = files.reduce((sum, file) => sum + (Number(file.updated) || 0), 0)
    const appended = files.reduce((sum, file) => sum + (Number(file.appended) || 0), 0)
    mpsTip('success', `已填入 ${files.length} 个文件，更新 ${updated} 套，新增 ${appended} 套`)
  } catch (error) {
    mpsTip('error', error.message || '填入失败')
  } finally {
    mySuiteBusy.value = false
  }
}

const masterGridVisible = ref(false)
const masterGridLoading = ref(false)
const masterGridSaving = ref(false)
const masterGridHeaders = ref([])
const masterGridLockedHeaders = computed(() => [headerLabel('Total良率')])
const masterGridHeaderTips = computed(() => {
  const tips = {}
  tips[headerLabel('Total良率')] = '当月取良率'
  return tips
})
const masterGridRows = ref([])
const masterGridFileId = ref(null)
const masterGridFileName = ref('')
const masterGridVersionPick = ref(null)
const masterGridVersionGuard = ref(false)
const MASTER_GRID_NEW_VERSION = '__new_empty__'

function blankMasterGridRow() {
  const row = {}
  for (const header of masterGridHeaders.value) row[header] = ''
  return row
}

function padMasterGridRows() {
  if (masterGridFileId.value) return
  if (!masterGridHeaders.value.length || masterGridRows.value.length >= SUITE_MIN_ROWS) return
  const rows = masterGridRows.value.slice()
  while (rows.length < SUITE_MIN_ROWS) rows.push(blankMasterGridRow())
  masterGridRows.value = rows
}

function suitesFromMasterGrid(rows) {
  const prev = (mySuiteRows.value || []).filter(item => !item.deleted)
  const edited = (rows || []).map(row => {
    const fields = {}
    Object.keys(row || {}).forEach(key => {
      if (key === '_uid' || key === '_sheetRow') return
      fields[key] = row[key] == null ? '' : String(row[key])
    })
    const old = prev.find(item => item.uid && item.uid === row?._uid)
    return {
      uid: row?._uid || '',
      deleted: false,
      fields,
      origin: old?.origin && Object.keys(old.origin).length ? { ...old.origin } : { ...fields }
    }
  }).filter(item => Object.keys(item.fields).some(key => String(item.fields[key] || '').trim()))
  return edited
}

async function openMasterGrid() {
  masterGridFileId.value = null
  masterGridFileName.value = ''
  masterGridVersionGuard.value = true
  masterGridVersionPick.value = null
  masterGridVisible.value = true
  masterGridLoading.value = true
  try {
    const suiteHeaders = mySuiteHeaders.value || []
    const savedRows = (mySuiteRows.value || []).filter(item => !item.deleted)
    if (suiteHeaders.length) {
      masterGridHeaders.value = suiteHeaders.slice()
      masterGridRows.value = savedRows.length
        ? savedRows.map(item => ({ ...blankMasterGridRow(), ...(item.fields || {}), _uid: item.uid || '' }))
        : [blankMasterGridRow()]
    } else {
      const res = await getModelProdSalesMasterGrid()
      const data = res?.data || {}
      masterGridHeaders.value = Array.isArray(data.headers) ? data.headers : []
      const rows = Array.isArray(data.rows) ? data.rows : []
      masterGridRows.value = rows.length
        ? rows.map(item => ({ ...blankMasterGridRow(), ...item }))
        : [blankMasterGridRow()]
    }
    padMasterGridRows()
    masterGridVersionPick.value = mySuiteVersionId.value != null
      ? mySuiteVersionId.value
      : MASTER_GRID_NEW_VERSION
  } catch (error) {
    mpsTip('error', error.message || '读取项目信息失败')
  } finally {
    masterGridLoading.value = false
    nextTick(() => {
      masterGridVersionGuard.value = false
    })
  }
}

function addMasterGridRow() {
  masterGridRows.value = [...masterGridRows.value, blankMasterGridRow()]
}

function masterGridRowHasContent(row) {
  return masterGridHeaders.value.some(header => String(row?.[header] ?? '').trim())
}

watch(masterGridRows, () => {
  if (!masterGridVisible.value || masterGridLoading.value) return
  padMasterGridRows()
})

function suitesFromFileGrid(rows) {
  return (rows || []).map(row => {
    const fields = {}
    Object.keys(row || {}).forEach(key => {
      if (key === '_sheetRow') return
      fields[key] = row[key] == null ? '' : String(row[key])
    })
    const sheetRow = row && row._sheetRow != null && row._sheetRow !== '' ? row._sheetRow : null
    return { sheet_row: sheetRow, fields }
  }).filter(item => Object.keys(item.fields).some(key => key !== 'Total良率' && String(item.fields[key] || '').trim()))
}

function applyFileReadToGrid(data) {
  const headers = Array.isArray(data?.headers) ? data.headers : []
  if (headers.length) masterGridHeaders.value = headers
  const suites = Array.isArray(data?.suites) ? data.suites : []
  const rows = suites.filter(item => !item?.deleted).map(item => ({
    ...blankMasterGridRow(),
    ...(item.fields || {}),
    _sheetRow: item.sheet_row
  }))
  masterGridRows.value = rows
  padMasterGridRows()
  return suites.filter(item => !item?.deleted).length
}

async function openMasterGridFromFile(row) {
  const fileId = row?.file_id
  if (!fileId) return
  masterGridFileId.value = fileId
  masterGridFileName.value = row.file_name || row.fileName || ''
  masterGridVersionPick.value = null
  masterGridVisible.value = true
  masterGridLoading.value = true
  try {
    const res = await readMyProjectSuites(fileId)
    applyFileReadToGrid(res?.data || {})
  } catch (error) {
    masterGridVisible.value = false
    mpsTip('error', error.message || '读取项目表失败')
  } finally {
    masterGridLoading.value = false
  }
}

async function syncProjectsFromOpenFile() {
  const fileId = masterGridFileId.value
  if (!fileId || masterGridSaving.value || masterGridLoading.value) return
  masterGridLoading.value = true
  try {
    const read = await readMyProjectSuites(fileId)
    const count = applyFileReadToGrid(read?.data || {})
    const synced = await syncMyProjectSuites(fileId)
    takeMySuitePayload(synced?.data)
    masterGridVersionGuard.value = true
    masterGridVersionPick.value = versionIdOf(synced?.data?.version_id)
    nextTick(() => {
      masterGridVersionGuard.value = false
    })
    const name = masterGridFileName.value || `文件 ${fileId}`
    mpsTip('success', `已从「${name}」读取 ${count} 套，并记为新版本`)
  } catch (error) {
    mpsTip('error', error.message || '同步项目失败')
  } finally {
    masterGridLoading.value = false
  }
}

provide('openProjectEdit', openMasterGridFromFile)

async function onMasterGridVersionChange(id) {
  if (masterGridVersionGuard.value) return
  if (id === MASTER_GRID_NEW_VERSION) {
    masterGridRows.value = [blankMasterGridRow()]
    padMasterGridRows()
    mpsTip('success', '已换成空表。填写后点保存，记为一个新版本')
    return
  }
  if (id == null || id === '') return
  masterGridLoading.value = true
  try {
    const res = await getMyProjectSuites(id)
    const data = res?.data || {}
    const headers = Array.isArray(data.headers) ? data.headers : []
    if (headers.length) masterGridHeaders.value = headers.slice()
    const suites = Array.isArray(data.suites) ? data.suites : []
    const rows = suites.filter(item => !item?.deleted).map(item => ({
      ...blankMasterGridRow(),
      ...(item.fields || {}),
      _uid: masterGridFileId.value ? '' : (item.uid || '')
    }))
    masterGridRows.value = rows.length ? rows : [blankMasterGridRow()]
    padMasterGridRows()
    const chosen = (mySuiteVersions.value || []).find(item => item.id === id)
    const label = versionOptionLabel(chosen)
    mpsTip('success', masterGridFileId.value
      ? `已填入「${label}」。点保存才写回这份 Excel`
      : `已填入「${label}」。点保存才记为新版本`)
  } catch (error) {
    mpsTip('error', error.message || '读取版本失败')
  } finally {
    masterGridLoading.value = false
  }
}

async function downloadMasterGrid() {
  try {
    await downloadProjectInfoSheet(collectPeriod.value, suitesFromFileGrid(masterGridRows.value))
    mpsTip('success', '项目信息已开始下载')
  } catch (error) {
    mpsTip('error', error.message || '下载项目信息失败')
  }
}

function suiteRequiredGap(rows) {
  const required = (mySuiteRequiredHeaders.value || [])
    .map(name => String(name || '').trim())
    .filter(Boolean)
  if (!required.length) return ''
  const gaps = []
  let n = 0
  for (const row of rows || []) {
    const started = (masterGridHeaders.value || []).some(header => String(row?.[header] ?? '').trim())
    if (!started) continue
    n += 1
    const miss = required.filter(name => !String(row?.[name] ?? '').trim())
    if (miss.length) gaps.push(`第${n}套还没填：${miss.join('、')}`)
  }
  return gaps.join('；')
}

async function saveMasterGrid(thenGenerate) {
  const gap = suiteRequiredGap(masterGridRows.value)
  if (gap) {
    mpsTip('error', gap)
    return
  }
  if (masterGridFileId.value) {
    masterGridSaving.value = true
    let editingTip = mpsTip('info', '修改中', { duration: 0, showClose: false, grouping: false })
    const closeEditingTip = () => {
      const tip = editingTip
      editingTip = null
      if (tip && typeof tip.close === 'function') {
        tip.close()
      }
    }
    try {
      const res = await saveFileProjectSuites(masterGridFileId.value, suitesFromFileGrid(masterGridRows.value))
      const data = res?.data || {}
      const updated = Number(data.updated) || 0
      const appended = Number(data.appended) || 0
      const deleted = Number(data.deleted) || 0
      const savedText = `修改完成，文件已开始下载。项目表改 ${updated} 套，分厂表不动`
      closeEditingTip()
      masterGridVisible.value = false
      const opened = showNameCheck(data, savedText, 'file')
      if (opened) {
        mpsTip('success', '修改完成，文件已开始下载', { grouping: false })
      }
      const fileId = data.file_id || masterGridFileId.value
      const fileName = data.file_name || masterGridFileName.value
      if (fileName) masterGridFileName.value = fileName
      await downloadMetaFile({ file_id: fileId, file_name: fileName }, { silent: true })
    } catch (error) {
      closeEditingTip()
      mpsTip('error', error.message || '写回 Excel 失败')
    } finally {
      closeEditingTip()
      masterGridSaving.value = false
    }
    return
  }
  masterGridSaving.value = true
  try {
    const res = await saveModelProdSalesMasterGrid(masterGridRows.value)
    const meta = res?.data
    if (meta?.file_id) {
      masterFiles.value = [meta, ...masterFiles.value.filter(row => row.file_id !== meta.file_id)]
    } else {
      await refreshMetas()
    }
    try {
      const suiteRes = await saveMyProjectSuites(suitesFromMasterGrid(masterGridRows.value), null)
      if (suiteRes?.data) takeMySuitePayload(suiteRes.data)
      await trimMySuiteVersions()
      masterGridVisible.value = false
      showNameCheck(suiteRes?.data, '项目信息已保存，并记为一个新版本', 'grid')
    } catch (suiteError) {
      mpsTip('warning', suiteError.message || '模板已保存，下方列表未更新')
    }
    if (thenGenerate && meta) {
      masterGridVisible.value = false
      openGenerateTemplateAfterUpload(meta)
    }
  } catch (error) {
    mpsTip('error', error.message || '保存项目信息失败')
  } finally {
    masterGridSaving.value = false
  }
}

const exportHistoryRows = computed(() => {
  return [...(historyRows.value || [])].filter(isOwnHistoryRow).sort((a, b) => {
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
  pendingGenSuiteVersionId.value = null
  genTemplateAggregate.value = false
  genTemplateAfterUpload.value = true
  genTemplateMode.value = 'master'
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateVisible.value = true
}

function onGenTemplateDialogClosed() {
  genTemplateAfterUpload.value = false
}

function openCurrentGenerateTemplate() {
  const currentId = mySuiteCurrentVersionId.value
    || versionIdOf(suiteVersionRows.value.find(row => isSuiteVersionCurrent(row))?.id)
  if (!currentId) {
    mpsTip('warning', '请先在项目信息区点「当前」定版一版')
    return
  }
  pendingGenMasterFileId.value = null
  pendingGenSuiteVersionId.value = currentId
  genTemplateAggregate.value = false
  genTemplateAfterUpload.value = false
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateMode.value = 'master'
  genTemplateVisible.value = true
}

function openGenerateTemplateForVersion(row) {
  const id = versionIdOf(row?.id)
  if (!id) {
    mpsTip('warning', '该版本缺少版本号')
    return
  }
  pendingGenMasterFileId.value = null
  pendingGenSuiteVersionId.value = id
  genTemplateAggregate.value = false
  genTemplateAfterUpload.value = false
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateMode.value = 'master'
  genTemplateVisible.value = true
}

async function downloadMasterDateTemplate(row) {
  const fileId = row?.file_id || masterMeta.value?.file_id || null
  pendingGenMasterFileId.value = fileId
  pendingGenSuiteVersionId.value = null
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
  pendingGenSuiteVersionId.value = null
  genTemplateAggregate.value = true
  genTemplateAfterUpload.value = false
  genTemplateMode.value = 'master'
  genTemplatePeriod.value = collectPeriod.value || currentPeriodValue()
  genTemplateVisible.value = true
}

function openEmptyMasterDateTemplate() {
  pendingGenMasterFileId.value = null
  pendingGenSuiteVersionId.value = null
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
            customClass: 'mps-notice-box mps-notice-box--wide',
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
    // 暂时关闭：生成后「瓶颈超限 / 项目信息比对」告警弹窗（2026-12-03）
    // const warnings = Array.isArray(lastResult.value?.warnings) ? lastResult.value.warnings : []
    // 先停表、关进度条，再弹成功框（避免弹窗期间计时仍在走）
    stopExportTimer()
    exporting.value = false
    exportMode.value = ''
    // if (warnings.length > 0) {
    //   await ElMessageBox.alert(
    //     buildBnDpAlertHtml(warnings, { lead: '请核对' }),
    //     '存在[瓶颈投产-物料 > 投产计划-DP]',
    //     {
    //       type: 'error',
    //       dangerouslyUseHTMLString: true,
    //       confirmButtonText: '知道了',
    //       confirmButtonClass: 'mps-bn-dp-confirm-ok',
    //       customClass: 'mps-bn-dp-confirm-box',
    //       zIndex: MPS_MSGBOX_Z
    //     }
    //   )
    // } else {
    await ElMessageBox.alert(
      `「${periodLabel}」${modeLabel}已生成成功。`,
      '生成成功',
      {
        type: 'success',
        confirmButtonText: '确定',
        customClass: 'mps-notice-box',
        zIndex: MPS_MSGBOX_Z
      }
    )
    // }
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

/** 默认顺序：当前弹窗列表自上而下 */
function buildDefaultRollupOrder(ids = null) {
  const selected = new Set(
    Array.isArray(ids) ? ids : rollupSelectedFileIds.value
  )
  const ordered = []
  rollupDialogTableRows.value.forEach(row => {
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
    : (side === 'dialog' || side === 'confirmed'
      ? rollupDialogTableRows.value
      : rollupAutoSourceRows.value)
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
    mpsTip('error', error?.message || '刷新定版区失败')
  } finally {
    panelConfirmRefreshing.value = false
  }
}

async function doConfirmRow(row) {
  if (!row?.file_id) {
    mpsTip('warning', '请选择要定版的产销表')
    return
  }
  if (!canConfirmRow(row)) {
    mpsTip('warning', confirmRowTitle(row) || '无法定版')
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
    mpsTip('success', res?.message || res?.data?.message || '已定版，可在第四步查看')
    document.getElementById('mps-mod-confirm')?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
    await Promise.all([refreshStepConfirm(), refreshStepRollup()])
    await patchPageRevisionBaseline(['confirm', 'rollup'])
  } catch (error) {
    await showHeaderOrGenericError(error, '定版失败')
  } finally {
    confirming.value = false
    confirmingFileId.value = null
  }
}

async function doUnconfirmRow(row) {
  if (!canUnconfirmRow(row)) {
    mpsTip('warning', '只能取消本人的定版')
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
    mpsTip('success', res?.message || res?.data?.message || '已取消定版')
    await Promise.all([refreshStepConfirm(), refreshStepRollup()])
    await patchPageRevisionBaseline(['confirm', 'rollup'])
  } catch (error) {
    mpsTip('error', error?.message || '取消定版失败')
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
  rollupDialogSkipConfirm.value = false
}

async function openRollupDialog(mode = 'formula', skipConfirm = false) {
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
  rollupDialogSkipConfirm.value = !!skipConfirm
  try {
    const res = await getModelProdSalesRollupSources(collectPeriod.value, rollupDialogSkipConfirm.value)
    rollupSourceChoices.value = Array.isArray(res?.data) ? res.data : []
    rollupSelectedFileIds.value = buildDefaultRollupOrder(
      rollupDialogTableRows.value.map(r => r.file_id).filter(id => id != null)
    )
    rollupDialogTip.value = ''
    rollupDialogVisible.value = true
  } catch (error) {
    rollupDialogSkipConfirm.value = false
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

async function finishRollupEditedUpload(meta) {
  setActiveDialogTip('success', meta?.message || '手改产销表已上传')
  const refreshed = await getModelProdSalesRollupSources(collectPeriod.value)
  rollupSourceChoices.value = Array.isArray(refreshed?.data) ? refreshed.data : []
  if (meta?.file_id && !rollupSelectedFileIds.value.includes(meta.file_id)) {
    rollupSelectedFileIds.value = [...rollupSelectedFileIds.value, meta.file_id]
  }
  await patchPageRevisionBaseline(['rollup'])
}

/** 表头反推的推荐月：弹「上传到*年*月去」，确定后改传到该月 */
async function confirmUploadToSuggestedPeriod(meta) {
  const suggested = String(meta?.suggested_period || '').trim()
  if (!suggested) return null
  const plain = String(meta?.message || '').trim()
    || (() => {
      const m = suggested.match(/^(\d{4})-(\d{1,2})$/)
      return m ? `上传到${Number(m[1])}年${Number(m[2])}月去` : `上传到${suggested}去`
    })()
  try {
    await ElMessageBox.confirm(plain, '目标月不一致', {
      type: 'warning',
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      customClass: 'mps-notice-box',
      zIndex: MPS_MSGBOX_Z
    })
    return suggested
  } catch {
    return null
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
    let res = await uploadModelProdSalesRollupSource(file, collectPeriod.value)
    let meta = res?.data
    if (meta?.need_period_confirm) {
      rollupUploading.value = false
      const suggested = await confirmUploadToSuggestedPeriod(meta)
      if (!suggested) {
        setActiveDialogTip('warning', '已取消上传')
        return
      }
      collectPeriod.value = suggested
      rollupUploading.value = true
      res = await uploadModelProdSalesRollupSource(file, suggested)
      meta = res?.data
      if (meta?.need_period_confirm) {
        setActiveDialogTip('error', meta.message || '目标月仍不一致，请核对文件表头')
        return
      }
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
  const skipConfirm = rollupDialogSkipConfirm.value
  const selectedIds = [...rollupSelectedFileIds.value]
  const mode = rollupDialogMode.value
  rollupDialogVisible.value = false
  startRollupTimer()
  rollupping.value = true
  refreshStepRollup().catch(() => {})
  try {
    const res = await rollupModelProdSales(
      collectPeriod.value,
      selectedIds,
      mode,
      skipConfirm
    )
    lastRollupResult.value = res?.data || null
    await refreshStepRollup()
    await patchPageRevisionBaseline(['rollup'])
    if (lastRollupResult.value?.file_id) {
      await downloadMetaFile(lastRollupResult.value, { silent: true })
    }
    mpsTip('success', res?.message || (skipConfirm ? '非权限汇总完成' : '汇总完成'))
  } catch (error) {
    await showRollupHeaderOrError(error, skipConfirm ? '非权限汇总失败' : '汇总失败')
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

const sheetCheckingKey = ref('')

function checkKey(row, kind) {
  return `${row?.file_id || ''}:${kind}`
}

async function runSheetCheck(row, kind) {
  if (!row?.file_id) {
    mpsTip('warning', '没有可校验的文件')
    return
  }
  const key = checkKey(row, kind)
  sheetCheckingKey.value = key
  try {
    const downloaded = await downloadModelProdSalesCheckWorkbook(row.file_id, kind, row.file_name)
    const summary = downloaded?.warning || '校验表已开始下载'
    mpsTip(summary.includes('不一致') || summary.includes('差额不为 0') ? 'warning' : 'success', summary)
  } catch (error) {
    mpsTip('error', error.message || '校验失败')
  } finally {
    if (sheetCheckingKey.value === key) sheetCheckingKey.value = ''
  }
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

const splittingRollupFileId = ref(null)
const macroInjecting = ref(false)
const macroInjectInputRef = ref(null)
const yearChanging = ref(false)
const yearChangeInputRef = ref(null)

function pickMacroInjectFile() {
  if (feishuInAppUploadBlocked.value) {
    mpsTip('warning', FEISHU_UPLOAD_BLOCK_TIP)
    return
  }
  const input = macroInjectInputRef.value
  if (!input) return
  input.value = ''
  input.click()
}

async function onMacroInjectFile(event) {
  const file = event.target && event.target.files ? event.target.files[0] : null
  if (event.target) event.target.value = ''
  if (!file) return
  const name = String(file.name || '')
  if (!/\.(xlsx|xlsm)$/i.test(name)) {
    mpsTip('warning', '请选择 xlsx 或 xlsm')
    return
  }
  const base = name.replace(/\.(xlsx|xlsm)$/i, '') || '产销'
  macroInjecting.value = true
  try {
    await injectRefreshMacro(file, `${base}.xlsm`)
    mpsTip('success', '已下载，未保存记录')
  } catch (error) {
    mpsTip('error', error.message || '注入宏失败')
  } finally {
    macroInjecting.value = false
  }
}

function pickYearChangeFile() {
  if (feishuInAppUploadBlocked.value) {
    mpsTip('warning', FEISHU_UPLOAD_BLOCK_TIP)
    return
  }
  const input = yearChangeInputRef.value
  if (!input) return
  input.value = ''
  input.click()
}

async function onYearChangeFile(event) {
  const file = event.target && event.target.files ? event.target.files[0] : null
  if (event.target) event.target.value = ''
  if (!file) return
  const name = String(file.name || '')
  if (!/\.(xlsx|xlsm)$/i.test(name)) {
    mpsTip('warning', '请选择 xlsx 或 xlsm')
    return
  }
  const base = name.replace(/\.(xlsx|xlsm)$/i, '') || '产销'
  yearChanging.value = true
  try {
    await yearChangeWorkbook(file, `${base}_改年度.xlsm`)
    mpsTip('success', '已下载新文件，原文件未改')
  } catch (error) {
    mpsTip('error', error.message || '改年度失败')
  } finally {
    yearChanging.value = false
  }
}

function escapeSplitName(text) {
  return String(text)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

async function askSplitPerson(people) {
  const options = ['<option value="__ALL__">全部</option>'].concat(people.map((name) => {
    const safe = escapeSplitName(name)
    return `<option value="${safe}">${safe}</option>`
  })).join('')
  let picked = people[0]
  await ElMessageBox({
    title: '拆给谁',
    message: '<div>选一个人，或选「全部」。全部会给每个人各出一份，写入手改产销表，上传人是这个人，并打成压缩包。只留下这个人的项目和分厂，上部合计和返修会清空。</div><select id="mps-split-pc" style="margin-top:12px;width:100%;height:32px">' + options + '</select>',
    dangerouslyUseHTMLString: true,
    confirmButtonText: '下载',
    cancelButtonText: '取消',
    distinguishCancelAndClose: true,
    beforeClose: (action, instance, done) => {
      if (action === 'confirm') {
        const el = document.getElementById('mps-split-pc')
        picked = el && el.value ? el.value : people[0]
      }
      done()
    }
  })
  return picked
}

async function splitRollupLikeMacro(row) {
  if (!row?.file_id) {
    mpsTip('warning', '没有可拆分的终表')
    return
  }
  if (splittingRollupFileId.value) {
    return
  }
  splittingRollupFileId.value = row.file_id
  try {
    const res = await listRollupSplitPeople(row.file_id)
    const people = (res && res.data && res.data.people) || []
    if (!people.length) {
      mpsTip('warning', '这份终表里没有 RD/智禾 PC')
      return
    }
    splittingRollupFileId.value = null
    const pc = await askSplitPerson(people)
    splittingRollupFileId.value = row.file_id
    if (pc === '__ALL__') {
      const fallback = `拆分_全部_${row.file_name || '终表.zip'}`
      try {
        const result = await downloadRollupSplitAll(row.file_id, fallback)
        await refreshStepRollup().catch(() => {})
        if (result && result.warning) {
          mpsTip('warning', result.warning)
        } else {
          mpsTip('success', '已按人写入手改产销表，并开始下载')
        }
      } catch (error) {
        await refreshStepRollup().catch(() => {})
        const msg = typeof error === 'string' ? error : (error && error.message) || ''
        if (msg === 'cancel' || msg === 'close') {
          return
        }
        if (/504|timeout|超时|network|abort|中断|断开/i.test(msg)) {
          mpsTip('info', '页面等待已断开。已经拆完的人在手改产销表，上传人是各自的「RD/智禾 PC」')
          return
        }
        throw error
      }
      return
    }
    const fallback = `拆分_${pc}_${row.file_name || '终表.xlsm'}`
    await downloadRollupSplit(row.file_id, pc, fallback)
    mpsTip('success', '已开始下载')
  } catch (error) {
    const msg = typeof error === 'string' ? error : (error && error.message) || ''
    if (msg === 'cancel' || msg === 'close') {
      return
    }
    mpsTip('error', msg || '拆分失败')
  } finally {
    splittingRollupFileId.value = null
  }
}

/** 行内 Excel 预览和校验先不放出来。填充产能写出瓶颈投产-产能和模块-产能。 */
const showExcelPreview = false
const showCapacityFill = false
const showSheetChecks = false

/** 第三步操作列：按当前露出的按钮收紧宽度，避免叠到下一列 */
const outputOpsColWidth = computed(() => {
  // 定版 + 下载 + 生成下月 + 删除 + 间距/内边距
  let width = 228
  if (showExcelPreview) width += 48
  if (showCapacityFill) width += 72
  return width
})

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
    mpsTip('warning', '该文件已定版，请先到第四步「取消定版」后再删除')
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
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', customClass: 'mps-notice-box', zIndex: MPS_MSGBOX_Z }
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
  const suiteVersionId = headerOnly || aggregateAll
    ? null
    : pendingGenSuiteVersionId.value
  const fileId = headerOnly || aggregateAll || suiteVersionId
    ? null
    : (pendingGenMasterFileId.value || masterMeta.value?.file_id)
  if (!headerOnly && !aggregateAll && !suiteVersionId && !fileId) {
    mpsTip('warning', '请先在项目信息区点「当前」定版，或改选「空模板（仅表头）」')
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
      aggregateAll,
      suiteVersionId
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
        confirmButtonText: '确定',
        customClass: 'mps-notice-box',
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
  gap: 24px;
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

.mps-chain-bar {
  position: sticky;
  top: 0;
  z-index: 6;
  display: flex;
  align-items: center;
  gap: 10px;
  width: fit-content;
  max-width: 100%;
  box-sizing: border-box;
  margin: 0;
  padding: 6px 10px;
  border: 1px solid #e4e7ec;
  border-radius: 8px;
  background: #fff;
}

.mps-chain-bar--side {
  position: static;
  z-index: auto;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  width: 100%;
  box-sizing: border-box;
  padding: 10px;
  border: 1px solid #bfd7f2;
  border-radius: 10px;
  background: #eaf3fc;
  overflow: hidden;
}

.mps-flow-config-btn--gap {
  margin-top: 12px;
}

.mps-chain-bar--side .mps-chain-refresh {
  width: 100%;
  box-sizing: border-box;
}

.mps-chain-bar--side .mps-chain-period {
  width: 100%;
  max-width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

.mps-chain-bar--side .mps-chain-period :deep(.el-input__wrapper) {
  width: 100%;
  box-sizing: border-box;
}

.mps-chain-bar--side .mps-chain-period :deep(.el-input__inner) {
  font-size: 14px;
}

.mps-chain-label {
  flex: 0 0 auto;
  font-size: 14px;
  font-weight: 700;
  color: #3d3428;
}

.mps-chain-bar .mps-chain-period {
  width: 196px;
  min-width: 196px;
  max-width: 196px;
  height: 36px;
}

.mps-chain-bar :deep(.el-date-editor.el-input) {
  height: 36px;
}

.mps-chain-bar :deep(.el-input__wrapper) {
  height: 36px;
  padding: 0 10px;
  background: #fff;
  box-shadow: 0 0 0 1px #d5d8de inset;
}

.mps-chain-bar :deep(.el-input__inner) {
  height: 36px;
  font-size: 15px;
  font-weight: 700;
  color: #1c1915;
}

.mps-chain-bar .mps-chain-refresh {
  height: 36px !important;
  min-height: 36px;
  padding: 0 12px !important;
  font-size: 13px !important;
  line-height: 34px;
}

.mps-modules {
  display: flex;
  flex-direction: column;
  gap: 22px;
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

.mps-headers-colhead {
  display: inline-flex;
  flex-direction: row;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
}

.mps-headers-move-open {
  border: 1px solid #409eff;
  background: #ecf5ff;
  color: #409eff;
  border-radius: 4px;
  padding: 0 8px;
  height: 22px;
  line-height: 20px;
  font-size: 12px;
  cursor: pointer;
}

.mps-headers-table td.mps-headers-link-cell {
  vertical-align: middle;
  white-space: normal;
}

.mps-header-link-edit {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 4px;
}

.mps-header-link-line {
  display: flex;
  align-items: center;
  gap: 4px;
}

.mps-header-link-line > span {
  flex: 0 0 auto;
  color: #909399;
  font-size: 12px;
}

.mps-header-link-line .el-select {
  flex: 1;
  min-width: 88px;
}

.mps-header-move-lead {
  margin: 0 0 8px;
  color: #909399;
  font-size: 12px;
}

.mps-header-move-slots {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 0;
  max-height: 360px;
  overflow: auto;
}

.mps-header-move-now {
  margin-left: 8px;
  color: #909399;
  font-size: 12px;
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

.mps-headers-move {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.mps-headers-move-btn {
  border: 0;
  background: transparent;
  color: #606266;
  padding: 0 2px;
  cursor: pointer;
  font-size: 14px;
  line-height: 1;
}

.mps-headers-move-btn:disabled {
  color: #c0c4cc;
  cursor: default;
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

.mps-headers-former {
  color: #8a7560 !important;
  background: #fbf8f3 !important;
  font-size: 12px;
  line-height: 1.4;
  max-width: 8em;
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
  gap: 2px;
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
  flex: 0 1 auto;
  min-width: 0;
  margin: 0;
  color: #8a8276;
  font-size: var(--mps-fs-sm);
  line-height: 1.35;
}

.mps-action-hint--solo {
  margin: 2px 0 6px;
  flex: none;
}

.mps-action-list--inline .mps-action-hint {
  flex: 1 1 auto;
  margin: 0;
}

.mps-record-btn {
  display: inline-flex;
  align-items: baseline;
  gap: 10px;
  min-height: 32px;
  padding: 4px 12px;
  border: none;
  border-radius: 8px;
  background: #8a3b12;
  color: #fff;
  font-weight: 700;
  cursor: pointer;
}

.mps-record-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.mps-record-k {
  font-size: 12px;
  letter-spacing: 0.08em;
}

.mps-record-who,
.mps-record-when {
  font-size: 15px;
  font-weight: 700;
  line-height: 1.2;
}

.mps-record-btn .mps-record-who,
.mps-record-btn .mps-record-when {
  color: #fff;
}

.mps-record-banner {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px 14px;
}

.mps-record-banner .mps-record-k {
  color: #8a3b12;
}

.mps-record-banner .mps-record-who {
  color: #1f2329;
}

.mps-record-banner .mps-record-when {
  color: #8a3b12;
}

.mps-version-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 6px;
}

.mps-suite-tools {
  margin-top: 2px;
}

.mps-suite-tools--clean {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.mps-own-suites {
  margin-top: 4px;
  width: 100%;
  min-width: 0;
}

.mps-version-stamp {
  display: inline-flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.mps-version-stamp .mps-record-k,
.mps-version-stamp .mps-record-when {
  color: #8a3b12;
}

.mps-version-stamp .mps-record-who {
  color: #1f2329;
}

.mps-version-current {
  padding: 0 6px;
  border-radius: 999px;
  background: #e5f6ea;
  color: #1f7a3a;
  font-size: 12px;
  font-weight: 700;
}

.mps-plant-public {
  margin-top: 0;
}

.mps-col-who .cell,
.mps-col-when .cell {
  font-weight: 700;
}

.mps-col-when .cell {
  color: #8a3b12;
}

.mps-suite-select {
  width: 280px;
  max-width: 100%;
  flex: 0 1 280px;
}

.mps-suite-select--apply {
  width: 220px;
  flex: 0 1 220px;
}

.mps-suite-select--file {
  width: 280px;
  flex: 0 0 280px;
}

.mps-own-suites {
  margin-top: 4px;
  width: 100%;
  min-width: 0;
}

.mps-own-suites--summary {
  padding: 2px 0;
}

.mps-suite-current {
  margin: 0;
  padding: 10px 12px;
  border: 1px dashed #e4e7ec;
  border-radius: 8px;
  background: #fffdf8;
  color: #3d3428;
  font-size: 13px;
  line-height: 1.5;
}

.mps-suite-current--empty {
  color: #8a8276;
}

.mps-suite-files {
  margin-top: 8px;
}

.mps-suite-file-ops {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
}


.mps-oo-layer {
  position: fixed;
  inset: 0;
  z-index: 8000;
  display: flex;
  flex-direction: column;
  background: #fff;
  overflow: hidden;
  isolation: isolate;
}

.mps-oo-bar {
  position: relative;
  z-index: 2;
  flex: 0 0 56px;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 56px;
  min-height: 56px;
  padding: 0 16px;
  background: #fff;
  border-bottom: 1px solid #d9dee7;
  box-shadow: 0 1px 4px rgba(28, 25, 21, 0.08);
}

.mps-oo-title {
  font-size: 14px;
  font-weight: 700;
  color: #1c1915;
}

.mps-oo-hint {
  font-size: 13px;
  color: #8a3b12;
}

.mps-oo-spacer {
  flex: 1;
}

.mps-oo-frame {
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  border: 0;
}

.mps-oo-alert {
  position: absolute;
  inset: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(28, 25, 23, 0.45);
}

.mps-oo-alert-card {
  width: min(420px, 100%);
  padding: 18px 20px 16px;
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 12px 32px rgba(28, 25, 23, 0.28);
}

.mps-oo-alert-title {
  margin: 0 0 10px;
  font-size: 16px;
  font-weight: 700;
  color: #b42318;
}

.mps-oo-alert-text {
  margin: 0;
  font-size: 14px;
  line-height: 1.6;
  color: #3d3428;
  white-space: pre-wrap;
}

.mps-oo-alert-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.mps-own-suites-empty {
  margin: 0;
  padding: 10px 12px;
  border: 1px solid #e4e7ec;
  border-radius: 6px;
  background: #fff;
  color: #8a8276;
  font-size: 13px;
  line-height: 1.4;
}

.mps-suite-table {
  width: 100%;
}

.mps-suite-table :deep(td.mps-yield-locked) {
  background: #ececec !important;
  color: #8c8c8c;
}

.mps-suite-table :deep(.el-scrollbar__bar.is-vertical) {
  opacity: 1 !important;
}

.mps-suite-head {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
}

.mps-suite-head.is-yield {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0;
  white-space: normal;
}

.mps-suite-tip {
  color: #8c8c8c;
  font-size: 11px;
  font-weight: 400;
  line-height: 1.2;
}

.mps-suite-table :deep(th.mps-yield-head .cell) {
  overflow: visible;
  white-space: normal;
  line-height: 1.25;
}

.mps-help-icon--info {
  width: 13px;
  height: 13px;
  font-size: 9px;
  font-style: italic;
  cursor: help;
}

.mps-page :deep(.mps-suite-deleted) {
  color: #9a9286;
}

.mps-master-grid-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 0 0 8px;
}

.mps-color-legend {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 0;
  color: #8a8276;
  font-size: 12px;
  line-height: 1.45;
}

.mps-color-legend--side {
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  margin: 4px 0 0;
  padding: 14px 0 0;
  list-style: none;
  border-top: 1px dashed var(--paper-border, #e6ddd0);
}

.mps-color-legend--side li {
  display: flex;
  align-items: flex-start;
  gap: 6px;
}

.mps-swatch {
  flex: 0 0 auto;
  width: 14px;
  height: 14px;
  margin-top: 2px;
  border-radius: 2px;
  border: 1px solid rgba(90, 70, 20, 0.28);
}

.mps-swatch--yellow {
  background: #ffff99;
}

.mps-swatch--red {
  background: #ffc7ce;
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

.mps-panel--master {
  width: 100%;
  max-width: 100%;
  align-self: stretch;
  flex: 1 1 auto;
  min-height: 0;
  box-sizing: border-box;
}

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
  flex: 0 0 188px;
  width: 188px;
  align-self: stretch;
  padding: 12px 10px !important;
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
  align-items: stretch;
  gap: 12px;
  width: 100%;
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

.mps-flow-guide-btn {
  margin-top: 0;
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

.mps-flow-config-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.mps-plant-config-dialog {
  max-width: calc(100vw - 24px);
}


.mps-config-index {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 4px;
}

.mps-capacity-tools {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin: 8px 0 12px;
}

.mps-capacity-version {
  width: min(420px, 100%);
}

.mps-cap {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  min-height: 460px;
  border: 1px solid var(--paper-border, #e6ddd0);
  border-radius: 12px;
  overflow: hidden;
  background: #fffdf8;
}

.mps-cap-rail {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: #f6f1e8;
  border-right: 1px solid var(--paper-border, #e6ddd0);
}

.mps-cap-rail-head {
  padding: 16px 16px 12px;
}

.mps-cap-rail-head h3,
.mps-cap-blank h3 {
  margin: 0;
  color: var(--paper-text, #2c2820);
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0;
}

.mps-cap-rail-head p,
.mps-cap-blank p,
.mps-cap-lock,
.mps-cap-empty-rail {
  margin: 6px 0 0;
  color: var(--paper-text-secondary, #6d6458);
  font-size: 12px;
  line-height: 1.5;
}

.mps-cap-list {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 6px;
  min-height: 0;
  padding: 0 10px 12px;
  overflow: auto;
}

.mps-cap-ver {
  appearance: none;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  width: 100%;
  padding: 10px 12px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.mps-cap-ver:hover {
  background: rgba(255, 255, 255, 0.7);
}

.mps-cap-ver.is-on {
  background: #fff;
  border-color: #c4a574;
  box-shadow: inset 3px 0 0 #8d6a3f;
}

.mps-cap-ver:focus-visible {
  outline: 2px solid #8d6a3f;
  outline-offset: 1px;
}

.mps-cap-ver-name {
  max-width: 100%;
  font-size: 13px;
  line-height: 1.4;
  word-break: break-all;
}

.mps-cap-ver-meta {
  color: var(--paper-text-tertiary, #8a8176);
  font-size: 11px;
}

.mps-cap-empty-rail {
  padding: 0 16px 16px;
}

.mps-cap-main {
  min-width: 0;
  padding: 8px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.mps-cap-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
  padding: 4px 12px 10px;
}

.mps-cap-actions .paper-btn {
  width: auto;
  height: 32px;
  padding: 0 14px !important;
}

.mps-cap-blank {
  margin: auto;
  max-width: 36em;
  text-align: left;
}

@media (max-width: 800px) {
  .mps-cap {
    grid-template-columns: 1fr;
  }

  .mps-cap-rail {
    border-right: 0;
    border-bottom: 1px solid var(--paper-border, #e6ddd0);
    max-height: 280px;
  }
}

.mps-config-entry {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  width: 100%;
  padding: 14px 16px;
  border: 1px solid var(--paper-border, #e6ddd0);
  border-radius: 10px;
  background: #fffdf8;
  text-align: left;
  cursor: pointer;
}

.mps-config-entry:hover {
  border-color: var(--paper-primary, #b8956a);
  background: var(--paper-hover-bg, #f5ebe0);
}

.mps-config-entry-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.mps-config-entry-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--paper-text, #2c2820);
}

.mps-config-entry-note {
  font-size: 12px;
  line-height: 1.5;
  color: var(--paper-text-secondary, #6b6458);
}

.mps-config-entry-go {
  flex: none;
  font-size: 13px;
  font-weight: 700;
  color: var(--paper-primary-strong, #a67c52);
}

.mps-config-detail {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mps-config-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mps-config-back {
  align-self: center;
}

.mps-config-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  align-items: stretch;
}

.mps-config-grid--single {
  grid-template-columns: minmax(0, 1fr);
}

.mps-config-module {
  min-width: 0;
  border: 1px solid var(--paper-border, #e6ddd0);
  border-radius: 10px;
  background: #fffdf8;
  padding: 12px 12px 14px;
}

.mps-config-module-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.mps-config-module-title {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  color: var(--paper-text, #2c2820);
}

.mps-config-module-note {
  margin: 6px 0 10px;
  color: var(--paper-text-secondary, #6b6458);
  font-size: 12px;
  line-height: 1.55;
}

.mps-year-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0 0 12px;
  font-size: 13px;
}

.mps-year-input {
  height: 32px;
  padding: 0 10px;
  border: 1px solid #d8d0c4;
  border-radius: 6px;
  font-size: 13px;
}

.mps-config-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 480px;
  overflow: auto;
  padding-right: 2px;
}

.mps-config-empty {
  margin: 0;
  color: var(--paper-text-secondary, #6b6458);
  font-size: 12px;
}

.mps-sort-fields {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 8px;
  flex: 1;
  min-width: 0;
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

.mps-plant-config-former {
  flex: none;
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--paper-text-secondary, #6b6458);
  font-size: 12px;
}

.mps-plant-config-del,
.mps-plant-config-move {
  flex: none;
  padding: 6px 10px !important;
}

.mps-plant-config-add {
  margin-top: 8px;
  align-self: flex-start;
}

.mps-top-lead {
  margin: 0 0 12px;
  color: var(--paper-text-secondary, #6b6458);
  font-size: 13px;
  line-height: 1.5;
}

.mps-top-board {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 1.15fr) minmax(240px, 0.8fr);
  gap: 12px;
  align-items: start;
}

.mps-top-card,
.mps-top-map {
  min-width: 0;
  border: 1px solid #eadfce;
  border-radius: 12px;
  background: #fffdf8;
  padding: 12px;
}

.mps-top-card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.mps-top-card-head h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
}

.mps-top-card-head span {
  color: #6d4e28;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.mps-top-checks {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.mps-top-check {
  display: grid;
  grid-template-columns: 16px minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px;
  margin: 0;
  padding: 6px 8px;
  border-radius: 8px;
  font-size: 13px;
}

.mps-top-check.is-on {
  background: #f6efe4;
}

.mps-top-check em {
  color: #6d4e28;
  font-style: normal;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.mps-top-dept {
  display: grid;
  grid-template-columns: 22px minmax(88px, 1fr) auto auto auto auto;
  align-items: center;
  gap: 6px;
}

.mps-top-dept-block {
  margin-top: 10px;
  padding-bottom: 8px;
  border-bottom: 1px solid #eadfce;
}

.mps-top-dept-block .mps-top-checks {
  margin: 6px 0 0 28px;
}

.mps-top-sub {
  margin: 14px 0 8px;
  color: #6b6458;
  font-size: 12px;
}

.mps-top-dept-no {
  text-align: center;
  color: #6b6458;
  font-size: 12px;
}

.mps-top-dept-range {
  color: #6d4e28;
  font-size: 12px;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.mps-xl {
  max-height: 560px;
  overflow: auto;
  border: 1px solid #b4b4b4;
  background: #fff;
}

.mps-xl table {
  width: 100%;
  border-collapse: separate;
  border-spacing: 0;
  font-size: 12px;
  line-height: 1.35;
}

.mps-xl th,
.mps-xl td {
  border-right: 1px solid #d4d4d4;
  border-bottom: 1px solid #d4d4d4;
  padding: 4px 8px;
  background: #fff;
  vertical-align: middle;
}

.mps-xl thead th {
  position: sticky;
  top: 0;
  z-index: 2;
  background: #f3f3f3;
  color: #333;
  font-weight: 600;
  text-align: center;
}

.mps-xl tbody th {
  position: sticky;
  left: 0;
  z-index: 1;
  width: 36px;
  background: #f3f3f3;
  color: #666;
  font-weight: 500;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.mps-xl .mps-xl-gutter {
  width: 36px;
  left: 0;
  z-index: 3;
}

.mps-xl td:nth-child(2),
.mps-xl tr.is-group td[rowspan],
.mps-xl tr.is-dept td[rowspan] {
  width: 72px;
  text-align: center;
}

.mps-xl tr.is-head td {
  font-weight: 600;
  background: #f7f7f7;
}

.mps-xl tr.is-tail td,
.mps-xl tr.is-data td {
  color: #555;
}

.mps-xl tr.is-data td {
  font-weight: 600;
}

@media (max-width: 980px) {
  .mps-top-board {
    grid-template-columns: 1fr;
  }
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
.mps-header-link-popper {
  z-index: 3800 !important;
}

.mps-gen-dialog .mps-header-move-slots {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 0;
  max-height: 360px;
  overflow: auto;
}

.mps-gen-dialog .mps-header-move-slots .el-radio {
  height: 28px;
  margin-right: 0;
}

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

/* 第三步存储表：表头筛选图标在收紧行高里仍可点 */
.mps-page .el-table.mps-history-table .el-table__column-filter-trigger {
  margin-left: 2px;
  line-height: 16px;
  vertical-align: middle;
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
  width: min(420px, 92vw);
  max-width: 92vw;
}

.mps-header-confirm-box .el-message-box__title {
  font-weight: 700;
}

.mps-header-confirm-box .el-message-box__message {
  white-space: pre-line;
  line-height: 1.6;
  font-size: 14px;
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

.mps-notice-box {
  --el-color-primary: #b8956a;
  width: 400px;
  max-width: 92vw;
  border-radius: 14px;
  padding: 26px 28px 20px;
  box-shadow: 0 14px 44px rgba(96, 68, 38, 0.16);
}

.mps-notice-box .el-message-box__header {
  text-align: center;
}

.mps-notice-box .el-message-box__title {
  font-size: 17px;
  font-weight: 700;
  color: #3d2f22;
}

.mps-notice-box .el-message-box__container {
  flex-direction: column;
  align-items: center;
}

.mps-notice-box .el-message-box__status {
  position: static;
  transform: none;
  font-size: 46px !important;
}

.mps-notice-box .el-message-box__message {
  margin-top: 12px;
  font-size: 14px;
  line-height: 1.7;
  text-align: center;
  color: #5a4a36;
  white-space: pre-line;
}

.mps-notice-box .el-message-box__btns {
  padding-top: 20px;
  justify-content: center;
  text-align: center;
}

.mps-notice-box .el-message-box__btns .el-button {
  min-width: 104px;
  border-radius: 999px;
  font-weight: 600;
}

.mps-notice-box .el-message-box__btns .el-button--primary {
  min-width: 132px;
  border-radius: 999px;
  font-weight: 600;
  letter-spacing: 2px;
}

/* 带明细列表的提示：加宽、正文左对齐、超高可滚动 */
.mps-notice-box--wide {
  width: min(640px, 94vw);
}

.mps-notice-box--wide .el-message-box__message {
  width: 100%;
  text-align: left;
  max-height: min(52vh, 420px);
  overflow: auto;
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
.mps-plant-config-dialog.is-capacity .el-dialog__footer {
  display: none;
}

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

.mps-cap-fill-dialog .mps-dialog-footer {
  justify-content: flex-end;
}

.mps-cap-fill-result {
  margin: 0 0 8px;
  color: #3d3832;
  font-size: 14px;
  line-height: 1.5;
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

.mps-gen-dialog .paper-btn--download {
  background: #e8f2fc;
  color: #1d5c99;
  border: 1px solid #b9d4f0;
}

.mps-gen-dialog .paper-btn--download:hover:not(:disabled) {
  background: #d4e6f8;
}

.mps-master-grid-dialog.el-dialog {
  height: 88vh;
  max-height: 88vh;
  margin: 4vh auto !important;
  display: flex;
  flex-direction: column;
  border-radius: 12px;
  overflow: hidden;
  box-shadow: 0 12px 40px rgba(96, 74, 52, 0.14);
}

.mps-master-grid-dialog .el-dialog__body {
  flex: 1;
  min-height: 0;
  max-height: none;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.mps-master-grid-dialog .mps-dialog-lead {
  padding: 8px 12px;
  border-left: 3px solid #d9c7b0;
  border-radius: 0 8px 8px 0;
  background: #fbf7f1;
  color: #7a6f62;
}

.mps-master-grid-dialog .mps-master-grid-bar {
  gap: 10px;
  margin: 0 0 12px;
  padding: 2px 0;
}

.mps-master-grid-dialog .mps-suite-select--file {
  min-width: 220px;
}

.mps-master-grid-dialog .mps-master-grid-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.mps-master-grid-dialog .mps-master-grid-body .mps-project-grid {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.mps-name-check-dialog.el-dialog {
  width: min(860px, 94vw) !important;
  max-width: 94vw;
}

.mps-name-check-dialog .mps-name-check-ask {
  margin: 12px 0 0;
  color: #6b6458;
  font-size: 13px;
  line-height: 1.55;
}

.mps-name-check-table .cell {
  white-space: normal;
  line-height: 1.45;
  word-break: break-word;
}

.mps-name-check-table .is-diff td {
  background: #fff7e8;
}

.mps-name-check-table .is-missing td {
  background: #f7f1e8;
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

.mps-panel--master {
  width: 100%;
  max-width: 100%;
  align-self: stretch;
  flex: 1 1 auto;
  min-height: 0;
  box-sizing: border-box;
}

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
  border: 1px solid #f0b8b0 !important;
  background: #fdecec !important;
}

.mps-module :deep(.mps-row-btn--danger:hover:not(:disabled)),
.mps-module :deep(.mps-link-danger:hover:not(:disabled)) {
  background: #f8d7d4 !important;
  color: #8f1d14 !important;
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

.mps-progress-table {
  border-collapse: collapse;
  width: 100%;
  max-width: 520px;
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.35;
  background: #fffdf8;
  border: 1px solid rgba(120, 90, 50, 0.18);
  border-radius: 8px;
  overflow: hidden;
}

.mps-progress-table td {
  padding: 6px 10px;
  border-bottom: 1px solid rgba(120, 90, 50, 0.1);
}

.mps-progress-table tr:last-child td {
  border-bottom: 0;
}

.mps-progress-ico-cell {
  width: 28px;
  text-align: center;
}

.mps-progress-ico {
  display: inline-block;
  width: 14px;
  height: 14px;
  line-height: 14px;
  text-align: center;
  border-radius: 50%;
}

.mps-progress-ico--done {
  color: #fff;
  background: #67c23a;
  font-size: 11px;
}

.mps-progress-ico--running {
  border: 2px solid #e0cfb2;
  border-top-color: #b8956a;
  animation: mpsProgressSpin 0.8s linear infinite;
}

.mps-progress-ico--pending {
  border: 2px solid #ddd5c8;
}

@keyframes mpsProgressSpin {
  to {
    transform: rotate(360deg);
  }
}

.mps-progress-table .is-running td {
  background: #faf3e6;
}

.mps-progress-table .is-done td {
  background: #f0f7e8;
}

.mps-progress-table .is-done .mps-progress-name {
  color: #3e8e1f;
  font-weight: 700;
}

.mps-progress-table .is-running .mps-progress-name {
  color: #8a6a3a;
  font-weight: 700;
}

.mps-progress-table .is-pending .mps-progress-name,
.mps-progress-table .is-pending .mps-progress-sec-cell {
  color: #b3a898;
}

.mps-progress-sec-cell {
  width: 110px;
  text-align: right;
  font-variant-numeric: tabular-nums;
  color: #6b5d4d;
  white-space: nowrap;
}

.mps-progress-table .is-running .mps-progress-sec-cell {
  color: #b8956a;
  font-weight: 700;
}

.mps-progress-total {
  margin-top: 6px;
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

/* 操作列宽度由列 width 决定；禁止溢出叠到文件名 */
.mps-history-table :deep(th.mps-col-ops),
.mps-history-table :deep(td.mps-col-ops) {
  white-space: nowrap !important;
}

.mps-history-table :deep(th.mps-col-ops .cell),
.mps-history-table :deep(td.mps-col-ops .cell) {
  padding: 0 6px !important;
  overflow: hidden;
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

.mps-file-cell-tag--split {
  margin-left: 6px;
  color: #24527a;
  background: #e7f0f8;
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
  background: #fdecec !important;
  color: #b42318 !important;
  border: 1px solid #f0b8b0 !important;
}

.mps-row-btn--danger:hover:not(:disabled) {
  background: #f8d7d4 !important;
  border-color: #e8a09a !important;
  color: #8f1d14 !important;
}

.mps-module :deep(.mps-row-btn--confirm) {
  background: #1f8a4c !important;
  color: #fff !important;
  border: 1px solid #187a42 !important;
}

.mps-module :deep(.mps-row-btn--confirm:hover:not(:disabled)) {
  background: #187a42 !important;
}

.mps-module :deep(.mps-row-btn--download) {
  background: #e8f2fc !important;
  color: #1d5c99 !important;
  border: 1px solid #b9d4f0 !important;
}

.mps-module :deep(.mps-row-btn--download:hover:not(:disabled)) {
  background: #d4e6f8 !important;
}

.mps-module :deep(.mps-row-btn--next) {
  background: #e7f6f3 !important;
  color: #0f766e !important;
  border: 1px solid #b7e0d8 !important;
}

.mps-module :deep(.mps-row-btn--next:hover:not(:disabled)) {
  background: #d2efe9 !important;
}

.mps-module :deep(.mps-row-btn--edit) {
  background: #eef3f8 !important;
  color: #24527a !important;
  border: 1px solid #c5d6e6 !important;
}

.mps-module :deep(.mps-row-btn--edit:hover:not(:disabled)) {
  background: #e0ebf5 !important;
}

.mps-module :deep(.mps-row-btn--sync) {
  background: #efeaf8 !important;
  color: #5b4b8a !important;
  border: 1px solid #d4c8ea !important;
}

.mps-module :deep(.mps-row-btn--sync:hover:not(:disabled)) {
  background: #e3daf3 !important;
}

.mps-module :deep(.mps-row-btn--compare) {
  background: #fff6e8 !important;
  color: #b86e00 !important;
  border: 1px solid #f0d3a2 !important;
}

.mps-module :deep(.mps-row-btn--compare:hover:not(:disabled)) {
  background: #ffedd0 !important;
}

.mps-module :deep(.mps-row-btn--check) {
  background: #f3eefb !important;
  color: #6d4bb5 !important;
  border: 1px solid #d9cbf0 !important;
}

.mps-module :deep(.mps-link-download) {
  color: #1d5c99 !important;
}

.mps-module :deep(.mps-link-compare) {
  color: #b86e00 !important;
}

.mps-module :deep(.mps-link-check) {
  color: #6d4bb5 !important;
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
    gap: 22px;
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

  .mps-suite-select,
  .mps-suite-select--apply {
    width: 100%;
    flex-basis: auto;
  }

  .mps-flow {
    flex: 0 0 auto;
    width: 100%;
    max-height: none;
    position: static;
  }

  .mps-flow-track {
    flex-direction: column;
    align-items: stretch;
    gap: 16px;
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
    gap: 22px;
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

/* 弹窗内月份选择器、版本下拉须高于 mps 弹窗（z=3400）与确认框（z=3800） */
.mps-period-picker-popper.el-popper,
.mps-period-picker-popper,
.mps-suite-version-popper.el-popper,
.mps-suite-version-popper {
  z-index: 4200 !important;
}

/* 整页 tip 须高于弹窗/确认框/月份面板，避免被挡住或「层级乱」 */
.el-message,
.el-message.mps-page-tip {
  z-index: 4500 !important;
}

.mps-suite-version-popper .mps-ver-opt {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-width: 148px;
}

.mps-suite-version-popper .mps-ver-del {
  border: 0;
  background: transparent;
  color: #c45656;
  cursor: pointer;
  font-size: 12px;
  padding: 0;
}
</style>
