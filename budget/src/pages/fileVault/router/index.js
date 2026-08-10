import { createRouter, createWebHistory } from 'vue-router'
const Home = () => import('../views/Home.vue')
const Permission = () => import('../views/Permission.vue')

const routes = [
  {
    path: '/',
    name: 'FileVaultHome',
    component: Home
  },
  {
    path: '/fileVault',
    name: 'FileVaultHomePath',
    component: Home
  },
  {
    path: '/fileVault/',
    name: 'FileVaultHomeSlash',
    component: Home
  },
  {
    path: '/fileVault/permission',
    name: 'FileVaultPermission',
    component: Permission
  },
  {
    path: '/fileVault/login',
    redirect: '/fileVault/'
  },
  {
    path: '/login',
    redirect: '/'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router