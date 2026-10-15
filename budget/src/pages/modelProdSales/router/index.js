import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/modelProdSales',
    name: 'ModelProdSales',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/modelProdSales/',
    name: 'ModelProdSalesSlash',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/modelProdSales/guide',
    name: 'ModelProdSalesGuide',
    component: () => import('../views/Guide.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
