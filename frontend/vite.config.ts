import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'

// Resolve the source alias on Windows and POSIX without another dev dependency.
const sourceUrl = new URL('./src', import.meta.url)
const sourcePath = (sourceUrl.hostname ? '//' + sourceUrl.hostname : '') +
  decodeURIComponent(sourceUrl.pathname).replace(/^\/(?=[A-Za-z]:\/)/, '')

export default defineConfig(({ mode }) => {
  const apiPort = Number(loadEnv(mode, '.', 'PIGHEALTH_DEV_API_PORT').PIGHEALTH_DEV_API_PORT ?? '18080')
  if (!Number.isInteger(apiPort) || apiPort < 1 || apiPort > 65535) throw new Error('Invalid development API port')
  return {
    resolve: { alias: { "@": sourcePath } },
    plugins: [vue(), tailwindcss()],
    build: {
      rollupOptions: {
        output: {
          manualChunks(id) {
            if (id.includes('/node_modules/zrender/')) return 'chart-renderer'
          },
        },
      },
    },
    server: { proxy: { '/api': { target: 'http://127.0.0.1:' + apiPort, changeOrigin: false } } },
  }
})
