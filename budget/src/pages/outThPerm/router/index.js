import { createRouter, createWebHistory } from 'vue-router'

const Home = () => import('../views/Home.vue')

const routes = [
  { path: '/', redirect: '/outThPerm/' },
  { path: '/outThPerm', redirect: '/outThPerm/' },
  {
    path: '/outThPerm/',
    name: 'OutThPermHome',
    component: Home
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
