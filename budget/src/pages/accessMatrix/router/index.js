import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/accessMatrix/' },
  { path: '/accessMatrix', redirect: '/accessMatrix/' },
  {
    path: '/accessMatrix/',
    name: 'AccessMatrixHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
