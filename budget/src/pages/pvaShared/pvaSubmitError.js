import { ElMessage, ElMessageBox } from 'element-plus'

export function extractPvaApiMessage(err, fallback = '操作失败') {
  const raw = err?.response?.data?.message ?? err?.message ?? fallback
  return String(raw || fallback).trim()
}

export function isProjectListNameError(message) {
  return /不在项目清单/.test(message || '')
}

export function isSubmitValidationError(message) {
  return /提交校验失败/.test(message || '')
}

/** 项目名称等业务校验：须点「确定」；其余仍用顶部 Toast。 */
export async function showPvaSubmitError(err, fallback = '操作失败') {
  const message = extractPvaApiMessage(err, fallback)
  const modal = isProjectListNameError(message) || isSubmitValidationError(message)
    || message.includes('\n') || message.length > 80
  if (modal) {
    const title = isProjectListNameError(message) ? '项目名称校验' : '提交失败'
    await ElMessageBox.alert(message, title, {
      type: 'error',
      confirmButtonText: '确定',
      closeOnClickModal: false,
      closeOnPressEscape: false
    })
    return
  }
  ElMessage.error(message)
}

export async function showPvaSubmitErrorText(message, fallback = '操作失败') {
  await showPvaSubmitError({ message: message || fallback }, fallback)
}
