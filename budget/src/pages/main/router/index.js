import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    redirect: '/main/'
  },
  {
    path: '/main',
    name: 'Main',
    component: () => import('../../budget/views/Main.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
