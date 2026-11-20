import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/orgChart/' },
  { path: '/orgChart', redirect: '/orgChart/' },
  {
    path: '/orgChart/',
    name: 'OrgChartHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
