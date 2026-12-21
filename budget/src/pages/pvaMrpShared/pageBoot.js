import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import './mrpErp.css'
import './mrpWorkbench.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { mountPvaApp } from '../pvaShared/mountPvaApp'

export function bootMrpApp(App, router) {
  const app = createApp(App)
  app.use(router)
  app.use(ElementPlus, { locale: zhCn })
  mountPvaApp(app, '#app', { documentMode: 'lock' })
}