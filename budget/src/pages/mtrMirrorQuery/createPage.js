import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import MirrorQueryHome from './MirrorQueryHome.vue'

export function mountMirrorQueryPage(tableKey, title) {
  const app = createApp(MirrorQueryHome, { tableKey, title })
  app.use(ElementPlus, { locale: zhCn })
  app.mount('#app')
}
