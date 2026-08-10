import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/outTH',
    name: 'OutTH',
    component: () => import('../views/OutTH.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
