import { createRouter, createWebHistory } from 'vue-router'
import Mine from '../Mine.vue'

const router = createRouter({
  history: createWebHistory('/pvaArrivalPlanMine/'),
  routes: [{ path: '/', name: 'mine', component: Mine }]
})

export default router