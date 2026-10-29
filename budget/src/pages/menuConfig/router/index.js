import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/menuConfig/' },
  { path: '/menuConfig', redirect: '/menuConfig/' },
  {
    path: '/menuConfig/',
    name: 'MenuConfigHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})