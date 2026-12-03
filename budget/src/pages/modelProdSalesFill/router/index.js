import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/modelProdSales/fill',
    name: 'ModelProdSalesFill',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/modelProdSales/fill/',
    name: 'ModelProdSalesFillSlash',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/modelProdSales/fill/guide',
    name: 'ModelProdSalesFillGuide',
    component: () => import('../views/Guide.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
