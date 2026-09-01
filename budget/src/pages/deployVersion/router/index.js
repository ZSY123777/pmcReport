import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/deployVersion/' },
  { path: '/deployVersion', redirect: '/deployVersion/' },
  {
    path: '/deployVersion/',
    name: 'DeployVersionHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
