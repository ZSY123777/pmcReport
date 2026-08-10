import { createRouter, createWebHistory } from 'vue-router'

const home = () => import('../views/Home.vue')

const routes = [
  { path: '/', name: 'ArrivePlanFillHome', component: home },
  { path: '/arrivePlanFill', name: 'ArrivePlanFillHomePath', component: home },
  { path: '/arrivePlanFill/', name: 'ArrivePlanFillHomeSlash', component: home }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
