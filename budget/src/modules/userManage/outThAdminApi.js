import { createAuthAxios } from '@fileVaultAuth'
import { attachAuthRequest, formatApiError, watchAuthAlign } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 60000,
  withCredentials: true
})

poiRequest.interceptors.request.use((config) => attachAuthRequest(config))
watchAuthAlign(poiRequest)

poiRequest.interceptors.response.use(
  (response) => {
    const data = response.data
    if (data && data.code && data.code !== 200 && data.code !== 0) {
      const error = new Error(data.message || data.msg || '请求失败')
      error.response = response
      return Promise.reject(error)
    }
    return data
  },
  (error) => {
    if (error?.response?.status === 401) {
      error.message = error?.response?.data?.message || '登录已失效，请重新登录'
    } else {
      error.message = formatApiError(error, error.message || '请求失败')
    }
    return Promise.reject(error)
  }
)

export function getOutThPageAdminMe() {
  return poiRequest.get('/out-th/page-admins/me')
}

export function listOutThPageAdmins() {
  return poiRequest.get('/out-th/page-admins')
}

export function listOutThRoleAccounts() {
  return poiRequest.get('/out-th/page-admins/accounts')
}

export function addOutThPageAdmin(username, roleCode) {
  return poiRequest.post('/out-th/page-admins', { username, roleCode })
}

export function removeOutThPageAdmin(username) {
  return poiRequest.delete('/out-th/page-admins', { params: { username } })
}

export function getOutThRolePermissions() {
  return poiRequest.get('/out-th/role-permissions')
}

export function saveOutThRolePermissions(matrix) {
  return poiRequest.put('/out-th/role-permissions', { matrix })
}

export const OUT_TH_ROLE_OPTIONS = [
  { value: 'pmc', label: 'PMC' },
  { value: 'material_admin', label: '物料管理员' },
  { value: 'viewer', label: '查看' }
]

export const OUT_TH_ROLE_PERM_ROLE_LABELS = {
  pmc: 'PMC',
  material_admin: '物料管理员',
  viewer: '查看'
}
