import { createApp } from 'vue'
import App from '../pvaProdDemandPlan/App.vue'
import router from './router'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { mountPvaApp } from '../pvaShared/mountPvaApp'

const app = createApp(App)
app.provide('ppPageMode', 'personal')
app.use(router)
app.use(ElementPlus, { locale: zhCn })
mountPvaApp(app, '#app', { documentMode: 'lock' })
