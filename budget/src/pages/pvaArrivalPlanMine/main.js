import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { mountPvaApp } from '../pvaShared/mountPvaApp'

const app = createApp(App)
app.use(router)
app.use(ElementPlus, { locale: zhCn })

/**
 * documentMode 必须是 'lock'，不能是默认的 'scroll'。
 *
 * <p>'scroll' 会把 html/body 设成 height:auto + overflow:auto，
 * 页面变成「可滚动文档」—— 此时 iframe 处于滚动上下文里，
 * 它内部 ONLYOFFICE 算点击坐标的基准（视口原点）就不稳定，
 * 表现就是「点一个格子选中上面/下面那个」。</p>
 *
 * <p>'lock' 则锁定 height:100% + overflow:hidden，视口严格等于窗口，
 * 坐标 1:1 对应，和本地 Excel 一致。项目里其他密表格页
 * （pvaProdDemandPlanPersonal 等）也都用 'lock'。</p>
 */
mountPvaApp(app, '#app', { documentMode: 'lock' })