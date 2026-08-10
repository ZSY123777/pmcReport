/**
 * 应用配置
 * 根据环境变量自动切换配置
 */

// 是否为生产环境
export const isProduction = process.env.NODE_ENV === 'production'

// 应用基础路径
export const publicPath = process.env.VUE_APP_PUBLIC_PATH || '/'

// API基础路径
export const apiBaseUrl = process.env.VUE_APP_API_BASE_URL || '/poi-api'

// 完整配置
export default {
  isProduction,
  publicPath,
  apiBaseUrl
}

