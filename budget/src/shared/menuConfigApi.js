import axios from 'axios'
import { attachAuthRequest, watchAuthAlign } from '@fileVaultAuth'

const authAxios = axios.create()
authAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(authAxios)

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const CONFIG_KEY = 'main'

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  const err = new Error(String(body.message || body.msg || fallback))
  throw err
}

async function call(promise, fallback) {
  try {
    const res = await promise
    return unwrap(res.data, fallback)
  } catch (e) {
    if (e?.response?.data?.message) {
      throw new Error(e.response.data.message)
    }
    throw e
  }
}

/** 拉取菜单覆盖配置（无配置返回 null） */
export async function fetchMenuConfig() {
  return call(
    authAxios.get(`${POI_BASE_URL}/portal/menu-config/${CONFIG_KEY}`),
    '加载菜单配置失败'
  )
}

/** 保存菜单覆盖配置（后端仅超级管理员可写） */
export async function saveMenuConfig(config) {
  return call(
    authAxios.post(`${POI_BASE_URL}/portal/menu-config/${CONFIG_KEY}`, config),
    '保存菜单配置失败'
  )
}