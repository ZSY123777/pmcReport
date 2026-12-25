import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import '@/styles/paper-warm-theme.css'
import Home from '../deliveryRate/Home.vue'

const app = createApp(Home, {
  kind: 'sapmodel',
  pageTitle: '机种维护',
  plainHeader: true,
  versionInDialog: true,
  showTemplate: true,
  downloadBaseName: '机种维护',
  templateFileName: '机种维护-模板.xlsm',
  sapModelQuery: true,
  checkDupInColumn: true,
  greenHeader: true,
  versionButtonLabel: '历史版本',
  showEditor: false,
  showRemark: false,
  compactTable: true
})

app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
