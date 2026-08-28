import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/botNotify/' },
  { path: '/botNotify', redirect: '/botNotify/' },
  {
    path: '/botNotify/',
    name: 'BotNotifyHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
