import { createRouter, createWebHistory } from 'vue-router'

const home = () => import('../views/Home.vue')

const routes = [
  { path: '/', name: 'PvaUploadHome', component: home },
  { path: '/pvaUpload', name: 'PvaUploadHomePath', component: home },
  { path: '/pvaUpload/', name: 'PvaUploadHomeSlash', component: home }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
