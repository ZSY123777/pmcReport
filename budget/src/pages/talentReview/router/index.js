import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/', redirect: '/talentReview/' },
  { path: '/talentReview', redirect: '/talentReview/' },
  {
    path: '/talentReview/',
    name: 'TalentReviewHome',
    component: () => import('../views/Home.vue')
  }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
