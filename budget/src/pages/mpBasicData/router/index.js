import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/mpBasicData', redirect: '/mpBasicData/' },
  {
    path: '/mpBasicData/',
    name: 'Home',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
