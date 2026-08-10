import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/allocate',
    name: 'Allocate',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/allocate/',
    name: 'AllocateSlash',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router

