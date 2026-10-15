import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/materialStockExport',
    redirect: '/materialStockExport/'
  },
  {
    path: '/materialStockExport/',
    name: 'Home',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router