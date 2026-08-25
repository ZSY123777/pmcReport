import { createRouter, createWebHistory } from 'vue-router'

const home = () => import('../views/Home.vue')

const routes = [
  { path: '/', name: 'AgentCommandHome', component: home },
  { path: '/agentCommand', name: 'AgentCommandHomePath', component: home },
  { path: '/agentCommand/', name: 'AgentCommandHomeSlash', component: home },
  { path: '/agentCommand/index.html', name: 'AgentCommandHomeIndex', component: home }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
