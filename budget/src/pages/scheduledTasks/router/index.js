import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/scheduledTasks/' },
  { path: '/scheduledTasks', redirect: '/scheduledTasks/' },
  {
    path: '/scheduledTasks/',
    name: 'ScheduledTasksHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
