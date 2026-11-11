/**
 * 文件库共用登录模块（HttpOnly Cookie 优先 + localStorage 头兜底；跨刷新/标签复用）
 *
 * 需要登录的页面：
 * 1. 用 FileVaultAuthShell 包裹业务内容
 * 2. API 请求带 attachAuthRequest / withCredentials: true（专用头 X-Budget-Fv-Auth，不用 Authorization）
 *
 * @example
 * import { FileVaultAuthShell, attachAuthRequest } from '@fileVaultAuth'
 */
export * from './session'
export * from './api'
export * from './apiError'
export * from './usernameMatch'
export * from './embed'
export { createAuthAxios } from './createAuthAxios'
export { default as FileVaultAuthShell } from './components/FileVaultAuthShell.vue'