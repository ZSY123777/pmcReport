import App from './App.vue'
import router from './router'
import { bootMrpApp } from '../pvaMrpShared/pageBoot'
bootMrpApp(App, router)
