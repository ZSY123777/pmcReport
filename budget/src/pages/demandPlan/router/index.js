import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/demandPlan',
    name: 'DemandPlan',
    component: () => import('../views/DemandPlan.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
