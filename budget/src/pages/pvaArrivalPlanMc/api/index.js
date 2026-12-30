/**
 * TOP7瓶颈明细MC填写 的 API 入口：复用「TOP7瓶颈明细汇总」那套。
 *
 * 过滤逻辑全在后端（按登录会话匹配 MC / 采购名），
 * 这里不传、也不能传「我是谁」。
 */
export {
  listArchives,
  readError,
  fetchArchiveExport,
  uploadArchiveImport,
  downloadBlob,
  getLastSave,
  prepareMyExportView,
  getMyViewReady,
  forceSaveOnlyOffice,
  getArchiveRevision
} from '../../pvaArrivalPlanArchive/api/arrivalPlanArchive'
