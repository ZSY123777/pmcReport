import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/mpStockOpoQuery', redirect: '/mpStockOpoQuery/' },
  {
    path: '/mpStockOpoQuery/',
    name: 'Home',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
