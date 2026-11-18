import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/permReport/' },
  { path: '/permReport', redirect: '/permReport/' },
  {
    path: '/permReport/',
    name: 'PermReportHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
