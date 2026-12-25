import { createRouter, createWebHistory } from 'vue-router'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: () => import('@/layouts/WorkspaceView.vue') },
    { path: '/prototype', redirect: '/prototype/manager' },
    { path: '/health', component: () => import('@/pages/HealthPage.vue') },
    { path: '/icons', component: () => import('@/pages/IconGallery.vue') },
    {
      path: '/prototype/:role(manager|worker|vet|admin)/:page?',
      component: () => import('@/prototype/PrototypeView.vue'),
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})
