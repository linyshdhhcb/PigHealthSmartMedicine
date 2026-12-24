import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory, RouterView } from 'vue-router'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import './style.css'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: () => import('./views/WorkspaceView.vue') },
    { path: '/prototype', redirect: '/prototype/manager' },
    { path: '/health', component: () => import('./views/HomeView.vue') },
    { path: '/icons', component: () => import('./views/IconGallery.vue') },
    {
      path: '/prototype/:role(manager|worker|vet|admin)/:page?',
      component: () => import('./views/PrototypeView.vue'),
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

createApp(RouterView).use(createPinia()).use(router).mount('#app')
