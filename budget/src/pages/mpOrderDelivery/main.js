import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import '@/styles/paper-warm-theme.css'
import Home from '../deliveryRate/Home.vue'

const app = createApp(Home, {
  kind: 'orderdlv',
  pageTitle: '下单与交期跟踪',
  useOnlyOffice: true
})

app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
