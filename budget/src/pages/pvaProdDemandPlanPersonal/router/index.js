import { createRouter, createWebHistory } from 'vue-router'
import Home from '../../pvaProdDemandPlan/views/Home.vue'

const router = createRouter({
  history: createWebHistory('/pvaProdDemandPlanPersonal/'),
  routes: [{ path: '/', name: 'home', component: Home }]
})

export default router
