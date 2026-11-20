import axios from 'axios'
import { attachAuthRequest, watchAuthAlign, watchAuthExpired } from './session'

/**
 * 带文件库登录态的 axios（Cookie + X-Budget-Fv-Auth）。
 */
export function createAuthAxios(config = {}) {
  const client = axios.create({
    timeout: 20000,
    ...config
  })
  client.interceptors.request.use((cfg) => attachAuthRequest(cfg))
  watchAuthAlign(client)
  watchAuthExpired(client)
  return client
}
