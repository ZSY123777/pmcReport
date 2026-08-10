/**
 * 文件库共用登录模块（HttpOnly Cookie + 登录壳组件）
 *
 * 需要登录的页面：
 * 1. 用 FileVaultAuthShell 包裹业务内容
 * 2. API 请求带 AUTH_WITH_CREDENTIALS / withCredentials: true
 *
 * @example
 * import { FileVaultAuthShell, AUTH_WITH_CREDENTIALS } from '@fileVaultAuth'
 */
export * from './session'
export * from './api'
export * from './apiError'
export { default as FileVaultAuthShell } from './components/FileVaultAuthShell.vue'
