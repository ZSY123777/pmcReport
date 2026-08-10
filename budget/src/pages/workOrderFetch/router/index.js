import { createRouter, createWebHistory } from 'vue-router'

const home = () => import('../views/Home.vue')

export default createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'Home', component: home },
    { path: '/workOrderFetch', name: 'HomePath', component: home },
    { path: '/workOrderFetch/', name: 'HomeSlash', component: home }
  ]
})
