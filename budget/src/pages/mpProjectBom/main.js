import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import '@/styles/paper-warm-theme.css'
import Home from '../deliveryRate/Home.vue'

const app = createApp(Home, {
  kind: 'projbom',
  pageTitle: '项目BOM清单',
  useOnlyOffice: true
})

app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
