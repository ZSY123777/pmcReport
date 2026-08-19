import { createRouter, createWebHistory } from 'vue-router'

const home = () => import('../views/Home.vue')

const routes = [
  { path: '/', name: 'SplitMonthHome', component: home },
  { path: '/splitMonth', name: 'SplitMonthHomePath', component: home },
  { path: '/splitMonth/', name: 'SplitMonthHomeSlash', component: home }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
