import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/lplan',
    name: 'LplanMerged',
    component: () => import('../views/LplanMerged.vue')
  },
  {
    path: '/lplan/report',
    redirect: '/lplan'
  },
  {
    path: '/lplan/base',
    redirect: '/lplan'
  },
  {
    path: '/lplan/excel-template',
    name: 'ExcelTemplate',
    component: () => import('../views/ExcelTemplate.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router

