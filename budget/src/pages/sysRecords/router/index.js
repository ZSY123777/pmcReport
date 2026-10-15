import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/sysRecords/' },
  { path: '/sysRecords', redirect: '/sysRecords/' },
  {
    path: '/sysRecords/',
    name: 'SysRecordsHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
