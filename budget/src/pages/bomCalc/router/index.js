import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    name: 'Home',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/bomCalc',
    name: 'HomeBomCalc',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/bomCalc/',
    name: 'HomeBomCalcSlash',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router

