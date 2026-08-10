import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/order',
    name: 'Order',
    component: () => import('../views/Order.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
