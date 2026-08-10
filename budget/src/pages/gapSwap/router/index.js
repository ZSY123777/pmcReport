import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    name: 'GapSwapHome',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/gapSwap',
    name: 'GapSwapHomePath',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/gapSwap/',
    name: 'GapSwapHomePathSlash',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
