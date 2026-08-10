import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    name: 'WebFetchHome',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/webFetch',
    name: 'WebFetchHomePath',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/webFetch/',
    name: 'WebFetchHomeSlash',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
