import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/quarterlyReport',
    redirect: '/quarterlyReport/'
  },
  {
    path: '/quarterlyReport/',
    name: 'Home',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
