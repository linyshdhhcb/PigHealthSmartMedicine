import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'

// Resolve the source alias on Windows and POSIX without another dev dependency.
const sourceUrl = new URL('./src', import.meta.url)
const sourcePath = (sourceUrl.hostname ? '//' + sourceUrl.hostname : '') +
  decodeURIComponent(sourceUrl.pathname).replace(/^\/(?=[A-Za-z]:\/)/, '')

export default defineConfig({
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
  server: { proxy: { '/api': 'http://127.0.0.1:18080' } },
})
