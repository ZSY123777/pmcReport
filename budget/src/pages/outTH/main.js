import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

if (process.env.NODE_ENV === 'development' && typeof window !== 'undefined') {
  const isResizeObserverNoise = (msg) =>
    typeof msg === 'string' && /ResizeObserver loop/i.test(msg)
  // 捕获阶段优先于 webpack-dev-server overlay 的冒泡监听，避免控制台刷屏
  window.addEventListener(
    'error',
    (event) => {
      const message = event?.message || ''
      if (isResizeObserverNoise(message)) {
        event.stopImmediatePropagation()
      }
    },
    true
  )
}

function redirectStandaloneToPortal() {
  if (typeof window === 'undefined') return false
  try {
    const inFrame = window.parent && window.parent !== window
    const current = new URLSearchParams(window.location.search)
    if (inFrame || current.get('embed') === '1') return false
    const next = new URLSearchParams(window.location.search)
    next.delete('embed')
    const hasTarget = ['formId', 'formNo', 'open', 'status', 'page'].some((key) =>
      String(next.get(key) || '').trim()
    )
    if (!hasTarget) next.set('page', '/outTH')
    const qs = next.toString()
    window.location.replace(`/main/${qs ? `?${qs}` : ''}${window.location.hash || ''}`)
    return true
  } catch (_) {
    return false
  }
}

if (!redirectStandaloneToPortal()) {
  const app = createApp(App)
  app.use(router)
  app.use(ElementPlus, { locale: zhCn })
  app.mount('#app')
}
