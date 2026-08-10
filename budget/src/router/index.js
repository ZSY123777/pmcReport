import { createRouter, createWebHashHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    redirect: '/main'
  },
  {
    path: '/main',
    name: 'Main',
    component: () => import('../views/Main.vue')
  },
  {
    path: '/budget',
    name: 'Home',
    component: () => import('../views/Home.vue')
  },
  {
    path: '/allocate',
    name: 'Allocate',
    component: () => import('../pages/allocate/views/Home.vue')
  },
  {
    path: '/lplan',
    name: 'LplanMerged',
    component: () => import('../pages/lplan/views/LplanMerged.vue')
  },
  {
    path: '/demandPlan',
    name: 'DemandPlan',
    component: () => import('../pages/demandPlan/views/DemandPlan.vue')
  },
  {
    path: '/outTH',
    name: 'OutTH',
    component: () => import('../pages/outTH/views/OutTH.vue')
  },
  {
    path: '/order',
    name: 'Order',
    component: () => import('../pages/order/views/Order.vue')
  },
  {
    path: '/bomCalc',
    name: 'BomCalc',
    component: () => import('../pages/bomCalc/views/Home.vue')
  },
  {
    path: '/materialCost',
    name: 'MaterialCost',
    component: () => import('../pages/materialCost/views/Home.vue')
  },
  {
    path: '/lplan/base',
    redirect: '/lplan?module=base'
  },
  {
    path: '/lplan/report',
    redirect: '/lplan?module=report'
  }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

export default router

