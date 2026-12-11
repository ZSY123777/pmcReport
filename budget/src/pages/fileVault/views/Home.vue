<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="文件库"
    login-title="文件库登录"
    :show-header="showLocalHeader"
    @ready="onAuthReady"
    @logout="onAuthLogout"
    @audit="openAuditDialog"
  >
    <div class="file-vault-page">
    <div class="main-shell">
    <div class="dir-panel">
      <div class="dir-group dir-group-mine">
        <div class="dir-group-label">
          <el-tooltip content="我创建的目录（含未分类）" placement="top">
            <span class="dir-group-badge">我的</span>
          </el-tooltip>
        </div>
        <div class="dir-group-chips">
          <button
            type="button"
            class="dir-chip"
            :class="{ active: activeTabId === uncategorizedTab.id }"
            @click="selectTab(uncategorizedTab.id)"
          >
            {{ uncategorizedTab.name }}
            <em v-if="uncategorizedTab.itemCount">{{ uncategorizedTab.itemCount }}</em>
          </button>
          <button
            v-for="tab in myCreatedTabs"
            :key="'mine-' + tab.id"
            type="button"
            class="dir-chip"
            :class="{ active: activeTabId === tab.id }"
            @click="selectTab(tab.id)"
          >
            {{ tab.name }}
            <em v-if="tab.itemCount">{{ tab.itemCount }}</em>
          </button>
        </div>
      </div>

      <div v-if="sharedTabs.length" class="dir-group dir-group-shared">
        <div class="dir-group-label">
          <el-tooltip content="他人授权给我的目录" placement="top">
            <span class="dir-group-badge">共享</span>
          </el-tooltip>
        </div>
        <div class="dir-group-chips">
          <button
            v-for="tab in sharedTabs"
            :key="'shared-' + tab.id"
            type="button"
            class="dir-chip"
            :class="{ active: activeTabId === tab.id }"
            @click="selectTab(tab.id)"
          >
            {{ tab.name }}
            <em v-if="tab.itemCount">{{ tab.itemCount }}</em>
          </button>
        </div>
      </div>

      <div class="dir-group dir-group-actions">
        <div class="dir-group-label">
          <el-tooltip content="新建、重命名、授权、删除当前目录" placement="top">
            <span class="dir-group-badge muted">操作</span>
          </el-tooltip>
        </div>
        <div class="dir-group-chips">
          <el-button class="dir-act-btn" type="primary" size="small" @click="openNewCategory">新建</el-button>
          <el-button
            v-if="canRenameActiveCategory"
            class="dir-act-btn"
            type="info"
            size="small"
            @click="openRenameCategory">
            重命名
          </el-button>
          <el-button
            v-if="canManageAclActive"
            class="dir-act-btn"
            type="warning"
            size="small"
            @click="openAclDialog">
            授权
          </el-button>
          <el-button
            v-if="canDeleteActiveCategory"
            class="dir-act-btn"
            type="danger"
            size="small"
            :loading="deletingCat"
            @click="confirmDeleteCategory">
            删除
          </el-button>
        </div>
      </div>
    </div>

    <div class="toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索"
        clearable
        class="search-input"
        :prefix-icon="Search"
      />
      <div class="toolbar-spacer" />
      <el-button v-if="!isTrashView" type="info" plain @click="openTrash">回收站</el-button>
      <el-button v-else type="info" plain @click="exitTrash">返回列表</el-button>
      <el-button
        v-if="canUploadActive"
        type="primary"
        :loading="uploading || openingBrowserForUpload"
        @click="openUpload"
      >
        {{ feishuInApp ? '上传（用浏览器打开）' : '上传' }}
      </el-button>
    </div>

    <div ref="tableWrapRef" class="table-wrap">
    <el-table
      ref="mainTableRef"
      v-loading="loading"
      :data="rows"
      stripe
      border
      empty-text="暂无文件"
      class="main-table"
      :class="{ 'is-trash-view': isTrashView }"
      :height="tableHeight"
      highlight-current-row
      @header-dragend="onMainTableHeaderDragEnd"
    >
      <el-table-column prop="categoryName" label="目录" :width="getColWidth('categoryName')" show-overflow-tooltip />
      <el-table-column prop="version" label="版本/总上传数" :width="getColWidth('version')" align="center">
        <template #default="{ row }">
          <span class="ver-badge">v{{ row.versionNo }}</span>
          <span class="ver-total">/{{ row.versionCount }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="fileName" label="文件名" :width="getColWidth('fileName')" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="file-name-cell">{{ row.fileName }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="fileSize" label="大小" :width="getColWidth('fileSize')" align="right">
        <template #default="{ row }">{{ formatFileSize(row.fileSize) }}</template>
      </el-table-column>
      <el-table-column prop="ownerUsername" label="上传人" :width="getColWidth('ownerUsername')" show-overflow-tooltip>
        <template #default="{ row }">{{ displayOwner(row) }}</template>
      </el-table-column>
      <el-table-column v-if="isTrashView" prop="deletedBy" label="删除人" width="100" show-overflow-tooltip />
      <el-table-column v-if="isTrashView" prop="deletedAt" label="删除时间" width="168">
        <template #default="{ row }">{{ formatTimeShort(row.deletedAt) }}</template>
      </el-table-column>
      <el-table-column v-if="!isTrashView" prop="permission" label="权限" :width="getColWidth('permission')" align="center">
        <template #default="{ row }">
          <el-tag :type="row.canManage ? 'success' : 'info'" size="small" effect="plain">
            {{ permissionLabel(row) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="lastUploadedAt" label="最近更新" :width="getColWidth('lastUploadedAt')">
        <template #default="{ row }">{{ formatTimeShort(row.lastUploadedAt) }}</template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" :width="getColWidth('remark')" show-overflow-tooltip />
      <el-table-column prop="actions" :width="getColWidth('actions')" fixed="right" align="center">
        <template #header>
          <span class="acl-col-header">
            操作
            <el-tooltip placement="top" effect="light" :show-after="200">
              <template #content>
                <div class="op-tip-list">
                  <div v-for="tip in fileOpTips" :key="tip.label">
                    <strong>{{ tip.label }}</strong>：{{ tip.desc }}
                  </div>
                </div>
              </template>
              <el-icon class="acl-col-info" @click.stop><InfoFilled /></el-icon>
            </el-tooltip>
          </span>
        </template>
        <template #default="{ row }">
          <div v-if="isTrashView" class="row-actions">
            <el-tooltip v-if="row.canRestore" content="恢复到原目录" placement="top" effect="light" :show-after="300">
              <el-button type="success" size="small" plain @click="confirmRestore(row)">恢复</el-button>
            </el-tooltip>
            <el-tooltip v-if="row.canPurge" content="永久删除，不可恢复" placement="top" effect="light" :show-after="300">
              <el-button type="danger" size="small" plain @click="confirmPurge(row)">彻底删除</el-button>
            </el-tooltip>
          </div>
          <div v-else class="row-actions">
            <el-tooltip v-if="row.canMove" :content="opTip('归类')" placement="top" effect="light" :show-after="300">
              <el-button type="primary" size="small" plain @click="openClassify(row)">归类</el-button>
            </el-tooltip>
            <el-tooltip v-if="row.canDelete" :content="opTip('删除')" placement="top" effect="light" :show-after="300">
              <el-button type="danger" size="small" plain @click="confirmDelete(row)">删除</el-button>
            </el-tooltip>
            <el-tooltip v-if="row.canReplace" :content="opTip('覆盖')" placement="top" effect="light" :show-after="300">
              <el-button type="warning" size="small" plain @click="openReplace(row)">覆盖</el-button>
            </el-tooltip>
            <el-tooltip v-if="row.canCopy" :content="opTip('复制')" placement="top" effect="light" :show-after="300">
              <el-button type="primary" size="small" plain @click="openCopy(row)">复制</el-button>
            </el-tooltip>
            <el-tooltip :content="opTip('历史')" placement="top" effect="light" :show-after="300">
              <el-button type="info" size="small" plain @click="openHistory(row)">历史</el-button>
            </el-tooltip>
            <el-tooltip v-if="row.canDownload" :content="opTip('下载')" placement="top" effect="light" :show-after="300">
              <el-button type="success" size="small" @click="downloadFileRow(row)">下载</el-button>
            </el-tooltip>
          </div>
        </template>
      </el-table-column>
    </el-table>
    <div class="table-pagination">
      <el-pagination
        v-model:current-page="pageNum"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[50, 100, 150]"
        layout="total, sizes, prev, pager, next, jumper"
        background
        @current-change="refreshRows"
        @size-change="onPageSizeChange"
      />
    </div>
    </div>

    <!-- 重命名目录 -->
    <el-dialog
      v-model="renameCatVisible"
      title="重命名目录"
      width="400px"
      destroy-on-close
      @keyup.enter="(e) => confirmOnEnter(e, submitRenameCategory, renamingCat)"
    >
      <el-input v-model="renameCatName" placeholder="目录名称" maxlength="80" />
      <template #footer>
        <el-button @click="renameCatVisible = false">取消</el-button>
        <el-button type="primary" :loading="renamingCat" @click="submitRenameCategory">保存</el-button>
      </template>
    </el-dialog>

    <!-- 新建目录 -->
    <el-dialog
      v-model="newCatVisible"
      title="新建目录"
      width="400px"
      destroy-on-close
      @keyup.enter="(e) => confirmOnEnter(e, submitNewCategory, creatingCat)"
    >
      <el-input v-model="newCatName" placeholder="如：项目资料、模板归档" maxlength="80" />
      <template #footer>
        <el-button @click="newCatVisible = false">取消</el-button>
        <el-button type="primary" :loading="creatingCat" @click="submitNewCategory">创建</el-button>
      </template>
    </el-dialog>

    <!-- 目录授权 -->
    <el-dialog
      v-model="aclVisible"
      :title="aclTarget ? `目录授权 · ${aclTarget.name}` : '目录授权'"
      width="480px"
      destroy-on-close
      @open="loadAclEntries"
      @keyup.enter="(e) => confirmOnEnter(e, submitAcl, aclSaving)"
    >
      <p class="acl-tip">
        勾选即授权：仅可查看、下载（含历史版本）。不可上传、归类、覆盖、复制、删除；删除仅上传者与 admin。
      </p>
      <div class="acl-picker">
        <el-input
          v-model="aclUserFilter"
          clearable
          placeholder="搜索用户"
          :prefix-icon="Search"
          class="acl-picker-search"
        />
        <div class="acl-picker-head">
          <el-checkbox
            :model-value="aclFilterAllChecked"
            :indeterminate="aclFilterIndeterminate"
            :disabled="!aclPickerFiltered.length"
            @change="toggleAclFilterAll"
          >
            全选当前列表
          </el-checkbox>
          <span class="acl-picker-count">已选 {{ aclCheckedUsers.length }} 人</span>
        </div>
        <el-scrollbar class="acl-picker-list" max-height="360px">
          <el-checkbox-group v-if="aclPickerFiltered.length" v-model="aclCheckedUsers" class="acl-picker-group">
            <el-checkbox
              v-for="u in aclPickerFiltered"
              :key="u.username"
              :label="u.username"
              class="acl-picker-row"
            />
          </el-checkbox-group>
          <p v-else class="acl-picker-empty">没有匹配的用户</p>
        </el-scrollbar>
      </div>
      <template #footer>
        <el-button @click="aclVisible = false">取消</el-button>
        <el-button type="primary" :loading="aclSaving" @click="submitAcl">保存授权</el-button>
      </template>
    </el-dialog>

    <!-- 上传 -->
    <el-dialog
      v-model="uploadVisible"
      title="上传文件"
      width="520px"
      destroy-on-close
      :close-on-click-modal="!uploading"
      :close-on-press-escape="!uploading"
      :show-close="!uploading"
      @closed="resetUpload"
      @keyup.enter="(e) => confirmOnEnter(e, submitUpload, uploading)"
    >
      <div
        v-loading="uploading"
        element-loading-text="上传中，请稍候…"
        element-loading-background="rgba(255, 255, 255, 0.75)"
        class="fv-dialog-mask-wrap"
      >
        <el-form label-width="80px">
          <el-form-item label="文件" required class="file-item">
            <el-upload
              ref="uploadRef"
              :auto-upload="false"
              :limit="1"
              :disabled="uploading"
              :on-change="onFilePick"
              :on-remove="onFileRemove"
              :on-exceed="onUploadExceed"
            >
              <el-button type="primary" :disabled="uploading">
                <el-icon><Upload /></el-icon> 选择文件
              </el-button>
            </el-upload>
            <div class="file-tip">
              <el-icon><InfoFilled /></el-icon> 任意类型文件，大小受服务器配置约束
            </div>
          </el-form-item>
          <el-form-item label="目录">
            <el-select v-model="uploadCategoryId" clearable placeholder="不选则为「未分类」" style="width: 100%" :disabled="uploading">
              <el-option
                v-for="c in writableDirList"
                :key="c.id"
                :label="c.name"
                :value="c.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="uploadRemark" type="textarea" :rows="2" placeholder="选填" :disabled="uploading" />
          </el-form-item>
        </el-form>
        <div class="fv-dialog-inner-footer">
          <el-button :disabled="uploading" @click="uploadVisible = false">取消</el-button>
          <el-button type="primary" :loading="uploading" @click="submitUpload">上传</el-button>
        </div>
      </div>
    </el-dialog>

    <!-- 归类到其他目录 -->
    <el-dialog
      v-model="classifyVisible"
      :title="classifyTarget ? `归类 · ${classifyTarget.fileName}` : '归类'"
      width="460px"
      destroy-on-close
      @keyup.enter="(e) => confirmOnEnter(e, submitClassify, classifying)"
    >
      <p class="replace-tip">将文件改到目标目录后，原目录中不再保留此文件。</p>
      <el-form label-width="80px">
        <el-form-item label="目标目录" required>
          <el-select v-model="classifyCategoryId" style="width: 100%">
            <el-option
              v-for="c in writableDirList"
              :key="c.id"
              :label="c.name"
              :value="c.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="classifyRemark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="classifyVisible = false">取消</el-button>
        <el-button type="primary" :loading="classifying" @click="submitClassify">保存</el-button>
      </template>
    </el-dialog>

    <!-- 复制到其他目录 -->
    <el-dialog
      v-model="copyVisible"
      :title="copyTarget ? `复制 · ${copyTarget.fileName}` : '复制'"
      width="460px"
      destroy-on-close
      @keyup.enter="(e) => confirmOnEnter(e, submitCopy, copying)"
    >
      <p class="replace-tip">复制后将生成独立的新文件（从 v1 开始），覆盖副本不会影响原文件。</p>
      <el-form label-width="80px">
        <el-form-item label="目标目录" required>
          <el-select v-model="copyCategoryId" placeholder="选择目标目录" style="width: 100%">
            <el-option
              v-for="c in copyTargetDirList"
              :key="c.id"
              :label="c.name"
              :value="c.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="copyRemark" type="textarea" :rows="2" placeholder="选填，默认沿用原备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="copyVisible = false">取消</el-button>
        <el-button type="primary" :loading="copying" @click="submitCopy">复制</el-button>
      </template>
    </el-dialog>

    <!-- 覆盖 -->
    <el-dialog
      v-model="replaceVisible"
      title="覆盖上传"
      width="520px"
      destroy-on-close
      :close-on-click-modal="!replacing"
      :close-on-press-escape="!replacing"
      :show-close="!replacing"
      @closed="resetReplace"
      @keyup.enter="(e) => confirmOnEnter(e, submitReplace, replacing)"
    >
      <div
        v-loading="replacing"
        element-loading-text="上传中，请稍候…"
        element-loading-background="rgba(255, 255, 255, 0.75)"
        class="fv-dialog-mask-wrap"
      >
        <p class="replace-tip">旧版本将自动留档，版本号 +1。</p>
        <el-form label-width="80px">
          <el-form-item v-if="replaceTarget" label="当前文件">
            <div class="file-name-line" :title="replaceTarget.fileName">{{ replaceTarget.fileName }}</div>
          </el-form-item>
          <el-form-item label="新文件" required class="file-item">
            <el-upload
              ref="replaceUploadRef"
              :auto-upload="false"
              :limit="1"
              :disabled="replacing"
              :on-change="onReplaceFilePick"
              :on-remove="onReplaceFileRemove"
              :on-exceed="onReplaceExceed"
            >
              <el-button type="primary" :disabled="replacing">
                <el-icon><Upload /></el-icon> 选择文件
              </el-button>
            </el-upload>
            <div class="file-tip">
              <el-icon><InfoFilled /></el-icon> 任意类型文件，大小受服务器配置约束
            </div>
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="replaceRemark" type="textarea" :rows="2" placeholder="选填" :disabled="replacing" />
          </el-form-item>
        </el-form>
        <div class="fv-dialog-inner-footer">
          <el-button :disabled="replacing" @click="replaceVisible = false">取消</el-button>
          <el-button type="primary" :loading="replacing" @click="submitReplace">覆盖上传</el-button>
        </div>
      </div>
    </el-dialog>

    <!-- 历史 -->
    <el-dialog
      v-model="historyVisible"
      :title="historyTarget ? `${historyTarget.fileName} · 历史版本` : '历史版本'"
      width="960px"
      destroy-on-close
    >
      <el-table v-loading="historyLoading" :data="historyRows" size="small" stripe>
        <el-table-column label="版本" width="88" align="center">
          <template #default="{ row }">
            v{{ row.versionNo }}
            <el-tag v-if="row.isCurrent || row.versionNo === historyTarget?.versionNo" size="small" type="success" effect="plain">当前</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="fileName" label="文件名" min-width="160" show-overflow-tooltip />
        <el-table-column label="大小" width="88">
          <template #default="{ row }">{{ formatFileSize(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="上传时间" width="168">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
        <el-table-column label="操作" width="160" fixed="right" align="center">
          <template #default="{ row }">
            <div class="history-row-actions">
              <el-tooltip :content="opTip('下载')" placement="top" effect="light" :show-after="300">
                <el-button type="success" size="small" @click="downloadHistory(row)">下载</el-button>
              </el-tooltip>
              <el-tooltip
                v-if="canRollbackHistory(row)"
                :content="opTip('回滚')"
                placement="top"
                effect="light"
                :show-after="300"
              >
                <el-button
                  type="warning"
                  size="small"
                  plain
                  :loading="rollbackVerNo === row.versionNo"
                  @click="confirmRollback(row)"
                >
                  回滚
                </el-button>
              </el-tooltip>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 操作审计 -->
    <el-dialog v-model="auditVisible" title="操作审计" width="960px" destroy-on-close @open="loadAuditLogs">
      <div class="audit-toolbar">
        <el-input
          v-model="auditKeyword"
          placeholder="搜索操作人、文件名、操作类型"
          clearable
          style="width: 280px"
          @keyup.enter="searchAuditLogs"
        />
        <el-button type="primary" :loading="auditLoading" @click="searchAuditLogs">查询</el-button>
      </div>
      <el-table v-loading="auditLoading" :data="auditRows" size="small" stripe empty-text="暂无记录">
        <el-table-column label="时间" width="168">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="username" label="操作人" width="100" />
        <el-table-column prop="actionLabel" label="操作" width="88" align="center" />
        <el-table-column prop="fileName" label="文件名" min-width="160" show-overflow-tooltip />
        <el-table-column prop="detail" label="说明" min-width="140" show-overflow-tooltip />
      </el-table>
      <div class="table-pagination">
        <el-pagination
          v-model:current-page="auditPageNum"
          v-model:page-size="auditPageSize"
          :total="auditTotal"
          :page-sizes="[50, 100, 150]"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="loadAuditLogs"
          @size-change="onAuditPageSizeChange"
        />
      </div>
    </el-dialog>
    </div>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Upload, InfoFilled } from '@element-plus/icons-vue'
import { FileVaultAuthShell, formatApiError, isEmbedInParentFrame } from '@fileVaultAuth'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../../utils/feishuInAppBrowser'

/** 管理中心 iframe 内：顶栏由 Main 提供，隐藏页内重复顶栏 */
const showLocalHeader = !isEmbedInParentFrame()
import {
  UNCATEGORIZED_ID,
  UNCATEGORIZED_NAME,
  TRASH_TAB_ID,
  addCategory,
  classifyItem,
  deleteFileItem,
  downloadFileRow,
  fetchCategoryTabs,
  fetchItems,
  fetchTrashItems,
  restoreFileItem,
  purgeFileItem,
  fetchAuditLogs,
  fetchVersionHistory,
  formatFileSize,
  formatTime,
  loadOperator,
  removeCategory,
  renameDirCategory,
  replaceFile,
  rollbackVersion,
  saveOperator,
  uploadFile,
  validateFile,
  allDirectoryTabs,
  writableDirectories,
  copyTargetDirectories,
  copyFileItem,
  fetchCategoryPermissions,
  saveCategoryPermissions,
  fetchUserOptions,
  permissionLabel
} from '../utils/fileStorage'

const feishuInApp = ref(isFeishuInAppBrowser())
const openingBrowserForUpload = ref(false)

const authenticated = ref(false)
const authIsManager = ref(false)
const authUsername = ref('')
const operator = ref('')
const keyword = ref('')
const categoryData = ref({ uncategorized: null, myCreated: [], sharedWithMe: [] })
const activeTabId = ref(UNCATEGORIZED_ID)
const rows = ref([])
const loading = ref(false)
const pageNum = ref(1)
const pageSize = ref(50)
const total = ref(0)

const newCatVisible = ref(false)
const newCatName = ref('')
const creatingCat = ref(false)
const deletingCat = ref(false)
const renameCatVisible = ref(false)
const renameCatName = ref('')
const renamingCat = ref(false)

const aclVisible = ref(false)
const aclTarget = ref(null)
const aclCheckedUsers = ref([])
const aclUserFilter = ref('')
const aclSaving = ref(false)
const userOptions = ref([])

const fileOpTips = [
  { label: '归类', desc: '将文件改到其他目录，原目录不再保留' },
  { label: '删除', desc: '移入回收站，可在回收站恢复或彻底删除' },
  { label: '覆盖', desc: '上传新版本，保留历史记录' },
  { label: '复制', desc: '复制到其他目录，生成独立新文件' },
  { label: '历史', desc: '查看版本列表，下载或回滚' },
  { label: '下载', desc: '下载当前版本文件' },
  { label: '回滚', desc: '基于该版本新建当前版本，原最新版及全部历史均保留' }
]

function opTip(label) {
  return fileOpTips.find((t) => t.label === label)?.desc || ''
}

function confirmOnEnter(e, submit, loading) {
  const isLoading = loading && typeof loading === 'object' ? loading.value : !!loading
  if (isLoading) return
  if (e.isComposing) return
  const tag = (e.target?.tagName || '').toLowerCase()
  if (tag === 'textarea' && !e.ctrlKey) return
  if (tag === 'textarea') e.preventDefault()
  if (tag === 'button') return
  if (e.target?.closest?.('.el-checkbox')) return
  if (e.target?.closest?.('.el-table__body')) return
  if (e.target?.closest?.('.el-upload')) return
  submit()
}

const uploadVisible = ref(false)
const uploadRef = ref(null)
const pickedFile = ref(null)
const uploadCategoryId = ref(UNCATEGORIZED_ID)
const uploadRemark = ref('')
const uploading = ref(false)

const classifyVisible = ref(false)
const classifyTarget = ref(null)
const classifyCategoryId = ref(UNCATEGORIZED_ID)
const classifyRemark = ref('')
const classifying = ref(false)

const replaceVisible = ref(false)
const replaceUploadRef = ref(null)
const replaceTarget = ref(null)
const replaceFileRaw = ref(null)
const replaceRemark = ref('')
const replacing = ref(false)

const copyVisible = ref(false)
const copyTarget = ref(null)
const copyCategoryId = ref(null)
const copyRemark = ref('')
const copying = ref(false)

const historyVisible = ref(false)
const historyTarget = ref(null)
const historyRows = ref([])
const historyLoading = ref(false)
const rollbackVerNo = ref(null)

const auditVisible = ref(false)
const auditRows = ref([])
const auditLoading = ref(false)
const auditKeyword = ref('')
const auditPageNum = ref(1)
const auditPageSize = ref(50)
const auditTotal = ref(0)

const lastTabBeforeTrash = ref(UNCATEGORIZED_ID)

const tableHeight = ref(560)
const tableWrapRef = ref(null)
const mainTableRef = ref(null)

const COLUMN_WIDTHS_STORAGE_KEY = 'file-vault-main-table-column-widths'
const COLUMN_PROPS = [
  'categoryName',
  'version',
  'fileName',
  'fileSize',
  'ownerUsername',
  'permission',
  'lastUploadedAt',
  'remark',
  'actions'
]
const DEFAULT_COLUMN_WIDTHS = {
  categoryName: 96,
  version: 108,
  fileName: 200,
  fileSize: 92,
  ownerUsername: 88,
  permission: 80,
  lastUploadedAt: 150,
  remark: 120,
  actions: 300
}
const COLUMN_MIN_WIDTHS = {
  categoryName: 72,
  version: 96,
  fileName: 160,
  fileSize: 72,
  ownerUsername: 72,
  permission: 68,
  lastUploadedAt: 120,
  remark: 80,
  actions: 240
}
const DEFAULT_COLUMN_TOTAL = COLUMN_PROPS.reduce(
  (sum, prop) => sum + DEFAULT_COLUMN_WIDTHS[prop],
  0
)

function loadStoredColumnWidths() {
  try {
    const raw = localStorage.getItem(COLUMN_WIDTHS_STORAGE_KEY)
    if (!raw) return {}
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

const storedColumnWidths = loadStoredColumnWidths()
const columnsCustomized = ref(Object.keys(storedColumnWidths).length > 0)
const columnWidths = ref(storedColumnWidths)
const fillColumnWidths = ref({ ...DEFAULT_COLUMN_WIDTHS })

function computeFillColumnWidths(containerWidth) {
  const scrollbar = 16
  const available = Math.max(DEFAULT_COLUMN_TOTAL, containerWidth - scrollbar)
  if (available <= DEFAULT_COLUMN_TOTAL) {
    return { ...DEFAULT_COLUMN_WIDTHS }
  }
  const ratio = available / DEFAULT_COLUMN_TOTAL
  const result = {}
  let assigned = 0
  COLUMN_PROPS.forEach((prop, index) => {
    const min = COLUMN_MIN_WIDTHS[prop] || 48
    if (index === COLUMN_PROPS.length - 1) {
      result[prop] = Math.max(min, available - assigned)
      return
    }
    const width = Math.max(min, Math.round(DEFAULT_COLUMN_WIDTHS[prop] * ratio))
    result[prop] = width
    assigned += width
  })
  return result
}

async function syncFillColumnWidths() {
  if (columnsCustomized.value) return
  const el = tableWrapRef.value
  if (!el) return
  const width = el.clientWidth
  if (width <= 0) return
  fillColumnWidths.value = computeFillColumnWidths(width)
  await nextTick()
  mainTableRef.value?.doLayout?.()
}

function getColWidth(prop) {
  if (columnsCustomized.value) {
    const saved = columnWidths.value[prop]
    if (saved && saved > 0) return saved
    return DEFAULT_COLUMN_WIDTHS[prop] || 100
  }
  return fillColumnWidths.value[prop] || DEFAULT_COLUMN_WIDTHS[prop] || 100
}

function persistColumnWidths(payload) {
  try {
    localStorage.setItem(COLUMN_WIDTHS_STORAGE_KEY, JSON.stringify(payload || {}))
  } catch {
    // ignore quota / private mode
  }
}

function onMainTableHeaderDragEnd(newWidth, _oldWidth, column) {
  const prop = column?.property
  if (!prop || !newWidth) return
  const updated = {}
  COLUMN_PROPS.forEach((key) => {
    updated[key] = key === prop
      ? Math.max(COLUMN_MIN_WIDTHS[key] || 48, Math.round(newWidth))
      : getColWidth(key)
  })
  columnWidths.value = updated
  columnsCustomized.value = true
  persistColumnWidths(updated)
}

function updateTableHeight() {
  const reserved = 228
  tableHeight.value = Math.max(480, window.innerHeight - reserved)
  syncFillColumnWidths()
}

let tableWrapObserver = null

const uncategorizedTab = computed(() =>
  categoryData.value.uncategorized || { id: UNCATEGORIZED_ID, name: UNCATEGORIZED_NAME, builtin: true, itemCount: 0 }
)

const myCreatedTabs = computed(() => categoryData.value.myCreated || [])

const sharedTabs = computed(() => categoryData.value.sharedWithMe || [])

const allTabs = computed(() => allDirectoryTabs(categoryData.value))

const writableDirList = computed(() => writableDirectories(categoryData.value))

const copyTargetDirList = computed(() =>
  copyTargetDirectories(categoryData.value, copyTarget.value?.categoryId)
)

const ACL_HIDDEN_USERS = new Set(['admin', '管理员'])

const aclPickerCandidates = computed(() => {
  const owner = aclTarget.value?.ownerUsername
  return (userOptions.value || []).filter((u) => {
    if (!u?.username) return false
    const name = u.username.trim()
    if (ACL_HIDDEN_USERS.has(name) || ACL_HIDDEN_USERS.has(name.toLowerCase())) return false
    if (owner && u.username === owner) return false
    if (u.username === authUsername.value) return false
    return true
  })
})

const aclPickerFiltered = computed(() => {
  const kw = aclUserFilter.value.trim().toLowerCase()
  if (!kw) return aclPickerCandidates.value
  return aclPickerCandidates.value.filter((u) => u.username.toLowerCase().includes(kw))
})

const aclFilterAllChecked = computed(() => {
  const list = aclPickerFiltered.value
  if (!list.length) return false
  const picked = new Set(aclCheckedUsers.value)
  return list.every((u) => picked.has(u.username))
})

const aclFilterIndeterminate = computed(() => {
  const list = aclPickerFiltered.value
  if (!list.length) return false
  const picked = new Set(aclCheckedUsers.value)
  let n = 0
  for (const u of list) {
    if (picked.has(u.username)) n += 1
  }
  return n > 0 && n < list.length
})

function toggleAclFilterAll(checked) {
  const names = aclPickerFiltered.value.map((u) => u.username)
  const set = new Set(aclCheckedUsers.value)
  if (checked) {
    names.forEach((n) => set.add(n))
  } else {
    names.forEach((n) => set.delete(n))
  }
  aclCheckedUsers.value = [...set]
}

function buildViewOnlyAclEntries(usernames) {
  return (usernames || []).map((username) => ({
    username,
    canUpload: false,
    canDownload: true,
    canReplace: false,
    canCopy: false,
    canMove: false
  }))
}

const activeTab = computed(() => {
  if (activeTabId.value === TRASH_TAB_ID) {
    return { id: TRASH_TAB_ID, name: '回收站', builtin: true }
  }
  return allTabs.value.find((t) => t.id === activeTabId.value) || uncategorizedTab.value
})

const isTrashView = computed(() => activeTabId.value === TRASH_TAB_ID)

const canUploadActive = computed(() => {
  if (isTrashView.value) return false
  const tab = activeTab.value
  if (!tab) return false
  if (authIsManager.value) return true
  if (tab.builtin || tab.id === UNCATEGORIZED_ID) return true
  if (tab.permissions?.isOwner || tab.permissions?.canManageAcl) return true
  return !!tab.permissions?.canUpload
})

const canManageAclActive = computed(() => {
  const tab = activeTab.value
  if (authIsManager.value && tab && !tab.builtin && tab.id > 0) return true
  return tab && !tab.builtin && tab.id > 0 && !!tab.permissions?.canManageAcl
})

const canDeleteActiveCategory = computed(() => {
  const tab = activeTab.value
  if (!tab || tab.builtin || tab.id <= 0) return false
  if (authIsManager.value) return true
  return !!tab.permissions?.isOwner || !!tab.permissions?.canManageAcl
})

const canRenameActiveCategory = computed(() => {
  const tab = activeTab.value
  if (!tab || tab.builtin || tab.id <= 0) return false
  if (authIsManager.value) return true
  return !!tab.permissions?.isOwner || !!tab.permissions?.canManageAcl
})

async function refreshRows() {
  loading.value = true
  try {
    const params = {
      keyword: keyword.value.trim(),
      pageNum: pageNum.value,
      pageSize: pageSize.value
    }
    const data = isTrashView.value
      ? await fetchTrashItems(params)
      : await fetchItems(activeTab.value, params)
    rows.value = data?.list || []
    total.value = data?.total ?? 0
    if (data?.pageNum) pageNum.value = data.pageNum
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载失败'))
  } finally {
    loading.value = false
  }
}

function onPageSizeChange() {
  pageNum.value = 1
  refreshRows()
}

let keywordTimer = null
watch(keyword, () => {
  clearTimeout(keywordTimer)
  keywordTimer = setTimeout(() => {
    pageNum.value = 1
    refreshRows()
  }, 350)
})

function displayOwner(row) {
  return row?.ownerUsername || row?.operator || '—'
}

function formatTimeShort(iso) {
  if (!iso) return '—'
  const s = formatTime(iso)
  return s.length > 16 ? s.slice(0, 16) : s
}

async function loadTabs() {
  categoryData.value = await fetchCategoryTabs()
  if (activeTabId.value !== TRASH_TAB_ID && !allTabs.value.some((t) => t.id === activeTabId.value)) {
    activeTabId.value = UNCATEGORIZED_ID
  }
}

function openTrash() {
  if (activeTabId.value !== TRASH_TAB_ID) {
    lastTabBeforeTrash.value = activeTabId.value
  }
  activeTabId.value = TRASH_TAB_ID
  pageNum.value = 1
  refreshRows()
}

function exitTrash() {
  activeTabId.value = lastTabBeforeTrash.value ?? UNCATEGORIZED_ID
  pageNum.value = 1
  refreshRows()
}

async function refreshAll() {
  await loadTabs()
  await refreshRows()
  await nextTick()
  syncFillColumnWidths()
}

function onTabChange() {
  pageNum.value = 1
  refreshRows()
}

function selectTab(tabId) {
  if (activeTabId.value === tabId) return
  activeTabId.value = tabId
  onTabChange()
}

function persistOperator() {
  saveOperator(operator.value)
}

function syncOperatorFromAuth() {
  if (authUsername.value) {
    operator.value = authUsername.value
    persistOperator()
  }
}

async function onAuthReady() {
  syncOperatorFromAuth()
  await refreshAll()
}

function onAuthLogout() {
  rows.value = []
  categoryData.value = { uncategorized: null, myCreated: [], sharedWithMe: [] }
  authUsername.value = ''
  authIsManager.value = false
}

async function openNewCategory() {
  newCatName.value = ''
  newCatVisible.value = true
}

async function submitNewCategory() {
  const name = newCatName.value.trim()
  if (!name) {
    ElMessage.warning('请填写目录名称')
    return
  }
  creatingCat.value = true
  try {
    await addCategory(name)
    ElMessage.success('目录已创建')
    newCatVisible.value = false
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '创建失败'))
  } finally {
    creatingCat.value = false
  }
}

async function openAclDialog() {
  const tab = activeTab.value
  if (!tab || tab.builtin || tab.id <= 0) return
  aclTarget.value = tab
  aclCheckedUsers.value = []
  aclUserFilter.value = ''
  aclVisible.value = true
  try {
    userOptions.value = await fetchUserOptions()
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载用户列表失败'))
  }
}

async function loadAclEntries() {
  if (!aclTarget.value?.id) return
  try {
    const rows = await fetchCategoryPermissions(aclTarget.value.id)
    aclCheckedUsers.value = (rows || []).map((e) => e.username).filter(Boolean)
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载授权失败'))
  }
}

async function submitAcl() {
  if (!aclTarget.value?.id) return
  aclSaving.value = true
  try {
    const entries = buildViewOnlyAclEntries(aclCheckedUsers.value)
    await saveCategoryPermissions(aclTarget.value.id, entries)
    ElMessage.success('授权已保存')
    aclVisible.value = false
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
  } finally {
    aclSaving.value = false
  }
}

async function confirmDeleteCategory() {
  const tab = activeTab.value
  if (!tab || tab.builtin || tab.id <= 0) return
  const count = tab.itemCount || 0
  const tip = count > 0
    ? `确定删除目录「${tab.name}」吗？其中 ${count} 个文件将移至「未分类」。`
    : `确定删除目录「${tab.name}」吗？`
  try {
    await ElMessageBox.confirm(tip, '删除目录', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
  } catch {
    return
  }
  deletingCat.value = true
  try {
    await removeCategory(tab.id)
    ElMessage.success(count > 0 ? '目录已删除，文件已移至未分类' : '目录已删除')
    activeTabId.value = UNCATEGORIZED_ID
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '删除失败'))
  } finally {
    deletingCat.value = false
  }
}

function openRenameCategory() {
  const tab = activeTab.value
  if (!tab || tab.builtin || tab.id <= 0) return
  renameCatName.value = tab.name || ''
  renameCatVisible.value = true
}

async function submitRenameCategory() {
  const tab = activeTab.value
  const name = renameCatName.value.trim()
  if (!tab || tab.id <= 0 || !name) {
    ElMessage.warning('请填写目录名称')
    return
  }
  renamingCat.value = true
  try {
    await renameDirCategory(tab.id, name)
    ElMessage.success('目录已重命名')
    renameCatVisible.value = false
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '重命名失败'))
  } finally {
    renamingCat.value = false
  }
}

async function redirectFeishuUpload(actionLabel = '上传') {
  openingBrowserForUpload.value = true
  try {
    const mode = await feishuRedirectUploadToSystemBrowser()
    if (mode === 'opened') {
      ElMessage.success(`已尝试用系统浏览器打开，请在浏览器里继续「${actionLabel}」`)
      return true
    }
    if (mode === 'copied') {
      ElMessage.warning('无法直接外开，本页链接已复制，请粘贴到 Chrome / Edge 打开后再上传')
      return true
    }
    ElMessage.error(FEISHU_UPLOAD_BLOCK_TIP)
    return true
  } finally {
    openingBrowserForUpload.value = false
  }
}

async function openUpload() {
  if (feishuInApp.value) {
    await redirectFeishuUpload('上传')
    return
  }
  uploadCategoryId.value = activeTabId.value ?? UNCATEGORIZED_ID
  uploadRemark.value = ''
  pickedFile.value = null
  uploadVisible.value = true
}

function resetUpload() {
  pickedFile.value = null
  uploadRef.value?.clearFiles()
}

function onUploadExceed(files) {
  uploadRef.value?.clearFiles()
  const raw = files[0]
  if (!raw) return
  uploadRef.value?.handleStart(raw)
  onFilePick({ raw, name: raw.name })
}

function onFilePick(uploadFile) {
  pickedFile.value = uploadFile?.raw || null
}

function onFileRemove() {
  pickedFile.value = null
}

async function submitUpload() {
  if (!pickedFile.value) {
    ElMessage.warning('请选择文件')
    return
  }
  try {
    validateFile(pickedFile.value)
  } catch (e) {
    ElMessage.warning(e.message)
    return
  }
  uploading.value = true
  try {
    const catId = uploadCategoryId.value
    await uploadFile({
      file: pickedFile.value,
      categoryId: catId === UNCATEGORIZED_ID ? null : catId,
      remark: uploadRemark.value.trim(),
      operator: operator.value.trim() || authUsername.value || undefined
    })
    ElMessage.success('上传成功')
    uploadVisible.value = false
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '上传失败'))
  } finally {
    uploading.value = false
  }
}

async function confirmDelete(row) {
  if (!row?.canDelete) {
    ElMessage.warning('无权删除此文件')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定删除「${row.fileName}」？文件将移入回收站，可在回收站恢复或彻底删除。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '移入回收站', cancelButtonText: '取消' }
    )
    await deleteFileItem(row.id)
    ElMessage.success('已移入回收站')
    await refreshAll()
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error(formatApiError(e, '删除失败'))
    }
  }
}

async function confirmRestore(row) {
  if (!row?.canRestore) {
    ElMessage.warning('无权恢复此文件')
    return
  }
  try {
    await restoreFileItem(row.id)
    ElMessage.success('已恢复')
    await refreshRows()
    await loadTabs()
  } catch (e) {
    ElMessage.error(formatApiError(e, '恢复失败'))
  }
}

async function confirmPurge(row) {
  if (!row?.canPurge) {
    ElMessage.warning('无权彻底删除此文件')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定彻底删除「${row.fileName}」？所有历史版本将永久删除，不可恢复。`,
      '彻底删除',
      { type: 'error', confirmButtonText: '彻底删除', cancelButtonText: '取消' }
    )
    await purgeFileItem(row.id)
    ElMessage.success('已彻底删除')
    await refreshRows()
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error(formatApiError(e, '删除失败'))
    }
  }
}

function openAuditDialog() {
  auditKeyword.value = ''
  auditPageNum.value = 1
  auditVisible.value = true
}

function searchAuditLogs() {
  auditPageNum.value = 1
  loadAuditLogs()
}

function onAuditPageSizeChange() {
  auditPageNum.value = 1
  loadAuditLogs()
}

async function loadAuditLogs() {
  auditLoading.value = true
  try {
    const data = await fetchAuditLogs({
      keyword: auditKeyword.value.trim(),
      pageNum: auditPageNum.value,
      pageSize: auditPageSize.value
    })
    auditRows.value = data?.list || []
    auditTotal.value = data?.total ?? 0
    if (data?.pageNum) auditPageNum.value = data.pageNum
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载审计日志失败'))
  } finally {
    auditLoading.value = false
  }
}

function openClassify(row) {
  if (!row?.canMove) {
    ElMessage.warning('无权归类此文件')
    return
  }
  classifyTarget.value = row
  classifyCategoryId.value = row.categoryId && row.categoryId > 0 ? row.categoryId : UNCATEGORIZED_ID
  classifyRemark.value = row.remark || ''
  classifyVisible.value = true
}

async function submitClassify() {
  if (!classifyTarget.value) return
  classifying.value = true
  try {
    const uncategorized = classifyCategoryId.value === UNCATEGORIZED_ID
    await classifyItem({
      itemId: classifyTarget.value.id,
      categoryId: uncategorized ? null : classifyCategoryId.value,
      uncategorized,
      remark: classifyRemark.value.trim()
    })
    ElMessage.success('已归类')
    classifyVisible.value = false
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '归类失败'))
  } finally {
    classifying.value = false
  }
}

async function openReplace(row) {
  if (!row?.canReplace) {
    ElMessage.warning('无权覆盖此文件')
    return
  }
  if (feishuInApp.value) {
    await redirectFeishuUpload('覆盖上传')
    return
  }
  replaceTarget.value = row
  replaceFileRaw.value = null
  replaceRemark.value = row.remark || ''
  replaceVisible.value = true
}

function resetReplace() {
  replaceFileRaw.value = null
  replaceUploadRef.value?.clearFiles()
}

function onReplaceExceed(files) {
  replaceUploadRef.value?.clearFiles()
  const raw = files[0]
  if (!raw) return
  replaceUploadRef.value?.handleStart(raw)
  onReplaceFilePick({ raw, name: raw.name })
}

function onReplaceFilePick(uploadFile) {
  replaceFileRaw.value = uploadFile?.raw || null
}

function onReplaceFileRemove() {
  replaceFileRaw.value = null
}

async function submitReplace() {
  if (!replaceTarget.value || !replaceFileRaw.value) {
    ElMessage.warning('请选择新文件')
    return
  }
  replacing.value = true
  try {
    await replaceFile({
      itemId: replaceTarget.value.id,
      file: replaceFileRaw.value,
      remark: replaceRemark.value.trim(),
      operator: operator.value.trim() || authUsername.value || undefined
    })
    ElMessage.success(`已覆盖为 v${(replaceTarget.value.versionNo || 0) + 1}`)
    replaceVisible.value = false
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '覆盖失败'))
  } finally {
    replacing.value = false
  }
}

function openCopy(row) {
  if (!row?.canCopy) {
    ElMessage.warning('无权复制此文件')
    return
  }
  copyTarget.value = row
  copyCategoryId.value = null
  copyRemark.value = row.remark || ''
  copyVisible.value = true
}

async function submitCopy() {
  if (!copyTarget.value || !copyCategoryId.value) {
    ElMessage.warning('请选择目标目录')
    return
  }
  copying.value = true
  try {
    await copyFileItem({
      itemId: copyTarget.value.id,
      targetCategoryId: copyCategoryId.value,
      remark: copyRemark.value.trim(),
      operator: operator.value.trim() || authUsername.value || undefined
    })
    ElMessage.success('已复制到目标目录')
    copyVisible.value = false
    await refreshAll()
  } catch (e) {
    ElMessage.error(formatApiError(e, '复制失败'))
  } finally {
    copying.value = false
  }
}

async function openHistory(row) {
  historyTarget.value = row
  historyRows.value = []
  historyVisible.value = true
  historyLoading.value = true
  try {
    historyRows.value = await fetchVersionHistory(row.id)
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载历史失败'))
  } finally {
    historyLoading.value = false
  }
}

function downloadHistory(ver) {
  if (!historyTarget.value) return
  downloadFileRow({ id: historyTarget.value.id, fileName: ver.fileName }, ver.versionNo)
}

function canRollbackHistory(ver) {
  if (!historyTarget.value?.canReplace || !ver?.versionNo) return false
  if (ver.isCurrent || ver.versionNo === historyTarget.value.versionNo) return false
  return true
}

async function confirmRollback(ver) {
  if (!historyTarget.value || !canRollbackHistory(ver)) return
  try {
    await ElMessageBox.confirm(
      `确定基于 v${ver.versionNo}「${ver.fileName}」回滚吗？将新建一个版本作为当前文件，原有最新版本及全部历史均保留。`,
      '版本回滚',
      { type: 'warning', confirmButtonText: '回滚', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  rollbackVerNo.value = ver.versionNo
  try {
    const updated = await rollbackVersion(historyTarget.value.id, ver.versionNo)
    const newVer = updated?.versionNo
    ElMessage.success(newVer ? `已回滚，当前为 v${newVer}` : '已回滚')
    historyTarget.value = {
      ...historyTarget.value,
      versionNo: newVer ?? historyTarget.value.versionNo,
      fileName: updated?.fileName ?? ver.fileName,
      canReplace: updated?.canReplace ?? historyTarget.value.canReplace
    }
    historyRows.value = await fetchVersionHistory(historyTarget.value.id)
    await refreshRows()
    await loadTabs()
  } catch (e) {
    ElMessage.error(formatApiError(e, '回滚失败'))
  } finally {
    rollbackVerNo.value = null
  }
}

onMounted(async () => {
  operator.value = loadOperator()
  updateTableHeight()
  window.addEventListener('resize', updateTableHeight)
  await nextTick()
  syncFillColumnWidths()
  if (tableWrapRef.value && typeof ResizeObserver !== 'undefined') {
    tableWrapObserver = new ResizeObserver(() => syncFillColumnWidths())
    tableWrapObserver.observe(tableWrapRef.value)
  }
})

onUnmounted(() => {
  window.removeEventListener('resize', updateTableHeight)
  tableWrapObserver?.disconnect()
})
</script>

<style scoped>
.file-vault-page {
  position: relative;
  min-height: calc(100vh - 56px);
  padding: 0 12px 24px;
}

.main-shell {
  flex: 1;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 14px;
  border: 1px solid #ebeef5;
  box-shadow: 0 10px 32px rgba(31, 45, 61, 0.06);
  padding: 22px 28px 20px;
  min-height: 0;
}

.search-input {
  width: 260px;
}

.dir-panel {
  margin-bottom: 8px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.dir-group {
  display: flex;
  align-items: stretch;
  gap: 0;
  padding: 6px 12px 6px 0;
  min-height: 40px;
  border-radius: 8px;
  border: 1px solid #ebeef5;
  overflow: hidden;
}

.dir-group-mine {
  border-left: 4px solid #52c41a;
  background: #fafff5;
}

.dir-group-shared {
  border-left: 4px solid #faad14;
  background: #fffdf5;
}

.dir-group-actions {
  border-left: 4px solid #dcdfe6;
  background: #fafafa;
}

.dir-group-label {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 88px;
  padding: 0 20px 0 12px;
  margin-right: 20px;
  border-right: 1px dashed #dcdfe6;
  background: rgba(255, 255, 255, 0.45);
}

.dir-group-mine .dir-group-label {
  border-right-color: #b7eb8f;
  background: rgba(255, 255, 255, 0.55);
}

.dir-group-shared .dir-group-label {
  border-right-color: #ffd591;
  background: rgba(255, 255, 255, 0.55);
}

.dir-group-actions .dir-group-label {
  border-right-color: #dcdfe6;
  background: rgba(255, 255, 255, 0.6);
}

.dir-group-badge {
  flex-shrink: 0;
  display: inline-block;
  min-width: 52px;
  padding: 6px 12px;
  text-align: center;
  font-size: 16px;
  font-weight: 700;
  border-radius: 6px;
  line-height: 1.3;
  letter-spacing: 0.04em;
  cursor: default;
}

.dir-group-mine .dir-group-badge {
  color: #389e0d;
  background: #d9f7be;
}

.dir-group-shared .dir-group-badge {
  color: #d48806;
  background: #ffe58f;
}

.dir-group-badge.muted {
  color: #909399;
  background: #ebeef5;
}

.dir-group-chips {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  align-content: center;
  gap: 6px;
  padding: 4px 12px 4px 0;
}

.dir-group-mine .dir-chip:not(.active) {
  border-color: #c8e6b4;
  background: #fff;
}

.dir-group-mine .dir-chip:not(.active):hover {
  border-color: #52c41a;
  color: #389e0d;
}

.dir-group-shared .dir-chip:not(.active) {
  border-color: #ffe58f;
  background: #fff;
}

.dir-group-shared .dir-chip:not(.active):hover {
  border-color: #faad14;
  color: #d48806;
}

.dir-chip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 24px;
  padding: 0 8px;
  border: 1px solid #dcdfe6;
  border-radius: 12px;
  background: #fff;
  color: #606266;
  font-size: 12px;
  line-height: 1;
  cursor: pointer;
  transition: all 0.15s ease;
  white-space: nowrap;
}

.dir-chip:hover {
  border-color: #409eff;
  color: #409eff;
}

.dir-chip.active {
  border-color: #409eff;
  background: #409eff;
  color: #fff;
  font-weight: 600;
  box-shadow: 0 2px 6px rgba(64, 158, 255, 0.35);
}

.dir-chip em {
  font-style: normal;
  font-size: 10px;
  font-weight: 600;
  min-width: 14px;
  height: 14px;
  padding: 0 3px;
  border-radius: 7px;
  background: rgba(0, 0, 0, 0.06);
  color: inherit;
  line-height: 16px;
  text-align: center;
}

.table-pagination {
  display: flex;
  justify-content: flex-end;
  padding: 10px 0 4px;
  flex-shrink: 0;
}

.dir-chip.active em {
  background: rgba(255, 255, 255, 0.25);
}

.dir-act-btn {
  margin: 0 !important;
  padding: 3px 10px !important;
  height: 24px !important;
  font-size: 12px !important;
}

.acl-tip {
  margin: 0 0 12px;
  font-size: 13px;
  color: #909399;
}

.acl-col-header {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  white-space: nowrap;
}

.acl-col-info {
  font-size: 13px;
  color: #909399;
  cursor: help;
  vertical-align: middle;
}

.acl-col-info:hover {
  color: #409eff;
}

.op-tip-list {
  max-width: 260px;
  line-height: 1.6;
  font-size: 12px;
}

.op-tip-list strong {
  font-weight: 600;
}

.audit-toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.main-table.is-trash-view :deep(.el-table__empty-text) {
  color: #909399;
}

.acl-picker {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 10px 12px;
  background: #fff;
}

.acl-picker-search {
  margin-bottom: 10px;
}

.acl-picker-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 0 8px;
  border-bottom: 1px solid #ebeef5;
  margin-bottom: 4px;
}

.acl-picker-count {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.acl-picker-group {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  width: 100%;
}

.acl-picker-row {
  display: flex;
  margin: 0;
  padding: 6px 4px;
  border-radius: 4px;
}

.acl-picker-row:hover {
  background: #f5f7fa;
}

.acl-picker-empty {
  margin: 16px 0;
  text-align: center;
  color: #909399;
  font-size: 13px;
}

.ver-badge {
  font-weight: 600;
  color: #409eff;
}

.ver-total {
  color: #c0c4cc;
  font-size: 12px;
}

.file-name-cell {
  font-weight: 500;
  color: #303133;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
  flex-shrink: 0;
}

.toolbar-spacer {
  flex: 1;
}

.table-wrap {
  flex: 1;
  min-height: 0;
  width: 100%;
}

.main-table {
  width: 100%;
  border-radius: 8px;
}

.main-table :deep(.el-table__body),
.main-table :deep(.el-table__header) {
  width: 100% !important;
}

.main-table :deep(.el-table__header th) {
  background: #f5f7fa;
  color: #606266;
  font-weight: 600;
}

.row-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  justify-content: center;
  align-items: center;
  padding: 2px 0;
}

.row-actions .el-button {
  margin: 0;
  padding: 5px 10px;
}

.history-row-actions {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
  justify-content: center;
  align-items: center;
}

.history-row-actions .el-button {
  margin: 0;
}

.replace-tip {
  color: #909399;
  font-size: 13px;
  margin: 0 0 12px;
}

.fv-dialog-mask-wrap {
  min-height: 120px;
}

.fv-dialog-inner-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 8px;
  margin-top: 4px;
  border-top: 1px solid #ebeef5;
}

.file-item :deep(.el-upload-list) {
  margin-top: 8px;
}

.file-tip {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
  display: flex;
  align-items: center;
  gap: 4px;
}

.file-name-line {
  font-size: 13px;
  color: #606266;
  line-height: 1.5;
  word-break: break-all;
}
</style>
