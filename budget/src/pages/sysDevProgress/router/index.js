import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/sysDevProgress/' },
  { path: '/sysDevProgress', redirect: '/sysDevProgress/' },
  {
    path: '/sysDevProgress/',
    name: 'SysDevProgressHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
