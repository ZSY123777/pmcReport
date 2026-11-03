import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/feishuManage/' },
  { path: '/feishuManage', redirect: '/feishuManage/' },
  {
    path: '/feishuManage/',
    name: 'FeishuManageHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
