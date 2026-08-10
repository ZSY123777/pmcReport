import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    name: 'ScriptVaultHome',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/scriptVault',
    name: 'ScriptVaultHomePath',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/scriptVault/',
    name: 'ScriptVaultHomeSlash',
    component: () => import('../views/Home.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
