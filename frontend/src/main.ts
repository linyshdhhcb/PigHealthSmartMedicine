import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { RouterView } from 'vue-router'
import { router } from './router'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/styles/index.css'
import { installMotionInput } from '@/shared/utils/motion-input'
import { installScrollbarActivity } from '@/shared/utils/scrollbar-activity'

const disposeMotion = installMotionInput()
const disposeScrollbars = installScrollbarActivity()
if (import.meta.hot) import.meta.hot.dispose(() => {
  disposeMotion()
  disposeScrollbars()
})

createApp(RouterView).use(createPinia()).use(router).mount('#app')
