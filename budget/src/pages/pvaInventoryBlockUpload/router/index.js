import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/pvaInventoryBlockUpload',
    redirect: '/pvaInventoryBlockUpload/'
  },
  {
    path: '/pvaInventoryBlockUpload/',
    name: 'Home',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
