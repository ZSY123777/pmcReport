import {
  applyParentAuthPayload,
  FV_PARENT_AUTH_MSG,
  FV_REQUEST_PARENT_AUTH_MSG,
  isEmbedInParentFrame
} from '@fileVaultAuth/embed'
import { fetchCurrentUser } from '@fileVaultAuth/api'
import { getUsername } from '@fileVaultAuth/session'

function waitForParentAuth(timeoutMs) {
  if (!isEmbedInParentFrame()) return Promise.resolve(false)
  if (getUsername()) return Promise.resolve(true)

  return new Promise((resolve) => {
    let settled = false
    const finish = (ok) => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      window.removeEventListener('message', onMessage)
      resolve(!!ok)
    }
    const onMessage = (ev) => {
      if (ev.origin !== window.location.origin) return
      if (ev.data?.type !== FV_PARENT_AUTH_MSG || ev.data?.loggedOut) return
      applyParentAuthPayload(ev.data.auth || ev.data)
      finish(!!getUsername())
    }
    const timer = setTimeout(() => finish(!!getUsername()), timeoutMs)
    window.addEventListener('message', onMessage)
    try {
      window.parent.postMessage({ type: FV_REQUEST_PARENT_AUTH_MSG }, window.location.origin)
    } catch {
      finish(false)
    }
  })
}

/** iframe 子页启动前：向父页要登录态，或用 Cookie /me 补全 mc */
export async function bootstrapPvaAuth(timeoutMs = 1800) {
  if (typeof window === 'undefined') return
  if (getUsername()) return

  await waitForParentAuth(timeoutMs)
  if (getUsername()) return

  try {
    await fetchCurrentUser()
  } catch {
    /* 仍无 mc 时页面会提示未登录 */
  }
}
