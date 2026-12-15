import { createRouter, createWebHistory } from 'vue-router'
import Home from '../views/Home.vue'
export default createRouter({
  history: createWebHistory('/pvaMrpNetting/'),
  routes: [{ path: '/', name: 'home', component: Home }]
})
