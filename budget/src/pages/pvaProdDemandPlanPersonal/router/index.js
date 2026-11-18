import { createRouter, createWebHistory } from 'vue-router'
import HomePersonalEntry from '../HomePersonalEntry.vue'

const router = createRouter({
  history: createWebHistory('/pvaProdDemandPlanPersonal/'),
  routes: [{ path: '/', name: 'home', component: HomePersonalEntry }]
})

export default router
