import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { RouterView } from 'vue-router'
import { router } from './router'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/styles/index.css'
import { installScrollbarActivity } from '@/shared/utils/scrollbar-activity'

const disposeScrollbars = installScrollbarActivity()
if (import.meta.hot) import.meta.hot.dispose(disposeScrollbars)

createApp(RouterView).use(createPinia()).use(router).mount('#app')
