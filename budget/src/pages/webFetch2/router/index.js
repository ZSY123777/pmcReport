import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    name: 'WebFetch2Home',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/webFetch2',
    name: 'WebFetch2HomePath',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/webFetch2/',
    name: 'WebFetch2HomeSlash',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
