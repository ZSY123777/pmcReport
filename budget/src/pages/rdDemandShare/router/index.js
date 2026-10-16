import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/rdDemandShare',
    redirect: '/rdDemandShare/'
  },
  {
    path: '/rdDemandShare/',
    name: 'Home',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
