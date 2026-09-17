import { createRouter, createWebHistory } from 'vue-router'
import Home from '../views/Home.vue'

const routes = [
  { path: '/pvaAutoFetch', name: 'PvaAutoFetchHomePath', component: Home },
  { path: '/pvaAutoFetch/', name: 'PvaAutoFetchHomeSlash', component: Home }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
