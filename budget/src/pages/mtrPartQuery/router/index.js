import { createRouter, createWebHistory } from 'vue-router'

const home = () => import('../views/Home.vue')

const routes = [
  { path: '/', name: 'MtrPartQueryHome', component: home },
  { path: '/mtrPartQuery', name: 'MtrPartQueryHomePath', component: home },
  { path: '/mtrPartQuery/', name: 'MtrPartQueryHomeSlash', component: home }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
