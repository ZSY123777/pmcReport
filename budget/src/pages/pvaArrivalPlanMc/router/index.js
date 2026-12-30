import { createRouter, createWebHistory } from 'vue-router'
import Mc from '../Mc.vue'

const router = createRouter({
  history: createWebHistory('/pvaArrivalPlanMc/'),
  routes: [{ path: '/', name: 'mc', component: Mc }]
})

export default router
