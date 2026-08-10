import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/bottleneck',
    name: 'Bottleneck',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/bottleneck/',
    name: 'BottleneckSlash',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
