import { createRouter, createWebHistory } from 'vue-router'

const Home = () => import('../views/Home.vue')

const routes = [
  {
    path: '/',
    redirect: '/userManage/'
  },
  {
    path: '/userManage',
    redirect: '/userManage/'
  },
  {
    path: '/userManage/',
    name: 'UserManageHome',
    component: Home
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
