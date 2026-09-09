import { createRouter, createWebHistory } from 'vue-router'
import Redirect from '../views/Redirect.vue'

export default createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: Redirect },
    { path: '/pvaInventoryExport', component: Redirect },
    { path: '/pvaInventoryExport/', component: Redirect }
  ]
})
