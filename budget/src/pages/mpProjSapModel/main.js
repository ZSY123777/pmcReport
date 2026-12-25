import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import '@/styles/paper-warm-theme.css'
import Home from '../deliveryRate/Home.vue'

const app = createApp(Home, {
  kind: 'sapmodel',
  pageTitle: '机种对应',
  plainHeader: true,
  versionInDialog: true,
  showTemplate: true,
  downloadBaseName: '机种对应',
  templateFileName: '机种对应-模板.xlsm',
  checkDupInColumn: true,
  greenHeader: true,
  versionButtonLabel: '历史版本',
  showEditor: false,
  showRemark: false,
  compactTable: true
})

app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
