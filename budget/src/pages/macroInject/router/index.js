import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/macroInject/' },
  { path: '/macroInject', redirect: '/macroInject/' },
  {
    path: '/macroInject/',
    name: 'MacroInjectHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
