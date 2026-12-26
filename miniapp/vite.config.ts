import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'

export default defineConfig(({ command }) => {
  // uni-app 的微信开发模式使用 build --watch，无需开启 Vite 的 HTTP 开发或预览服务。
  if (command !== 'build') {
    throw new Error('小程序禁用 Vite HTTP 服务，请使用 npm run dev:mp-weixin 或 npm run build')
  }
  return { plugins: [uni()] }
})
