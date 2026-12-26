import { createRouter, createWebHistory } from 'vue-router'

export const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: (to, from, saved) => saved ?? (to.path === from.path ? false : { top: 0 }),
  routes: [
    {
      path: '/',
      component: () => import('@/features/portal/PortalPage.vue'),
      beforeEnter: to => to.hash.startsWith('#work/') ? { path: '/workspace', hash: to.hash } : true,
      children: [
        { path: '', component: () => import('@/features/portal/PortalHome.vue') },
        { path: ':section(diseases|medicines|search)/:slug?', component: () => import('@/features/portal/PortalCatalog.vue') },
        { path: 'ask', component: () => import('@/features/portal/PortalAsk.vue') },
      ],
    },
    { path: '/:entry(login|register|workspace)', component: () => import('@/layouts/SessionEntry.vue') },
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
