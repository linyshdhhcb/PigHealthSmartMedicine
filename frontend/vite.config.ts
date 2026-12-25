import { defineConfig, loadEnv, type Plugin } from 'vite'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'

// Resolve the source alias on Windows and POSIX without another dev dependency.
const sourceUrl = new URL('./src', import.meta.url)
const sourcePath = (sourceUrl.hostname ? '//' + sourceUrl.hostname : '') +
  decodeURIComponent(sourceUrl.pathname).replace(/^\/(?=[A-Za-z]:\/)/, '')

// Packaging these resources locally preserves CJK glyph mapping and embedded
// image decoding without a CDN. Neither fonts nor WASM are fetched until PDF
// rendering needs them. Exact allowlisted paths prevent arbitrary file serving.
function pdfAssets(): Plugin {
  const assets = new Map<string, URL>()
  for (const dir of ['cmaps', 'standard_fonts', 'wasm', 'iccs']) {
    const folder = new URL('./node_modules/pdfjs-dist/' + dir + '/', import.meta.url)
    for (const f of readdirSync(fileURLToPath(folder), { withFileTypes: true })) {
      if (f.isFile() && !f.name.startsWith('quickjs')) assets.set(dir + '/' + f.name, new URL(f.name, folder))
    }
  }
  return {
    name: 'local-pdf-preview-assets',
    configureServer(server) {
      server.middlewares.use('/pdf-preview-assets/', (req, res, next) => {
        const name = req.url?.replace(/^\//, '').split('?')[0] ?? ''
        const file = assets.get(name)
        if (!file || req.method !== 'GET') return next()
        res.setHeader('Content-Type', name.endsWith('.wasm') ? 'application/wasm' :
          name.endsWith('.js') ? 'application/javascript' : 'application/octet-stream')
        res.setHeader('X-Content-Type-Options', 'nosniff')
        res.end(readFileSync(file))
      })
    },
    generateBundle() {
      for (const [name, file] of assets) this.emitFile({
        type: 'asset', fileName: 'pdf-preview-assets/' + name, source: readFileSync(file),
      })
    },
  }
}

export default defineConfig(({ mode }) => {
  const apiPort = Number(loadEnv(mode, '.', 'PIGHEALTH_DEV_API_PORT').PIGHEALTH_DEV_API_PORT ?? '18080')
  if (!Number.isInteger(apiPort) || apiPort < 1 || apiPort > 65535) throw new Error('Invalid development API port')
  return {
    resolve: { alias: { "@": sourcePath } },
    plugins: [vue(), tailwindcss(), pdfAssets()],
    build: {
      rollupOptions: {
        output: {
          manualChunks(id) {
            if (id.includes('/node_modules/zrender/') && !id.includes('/node_modules/vue-files-preview/')) return 'chart-renderer'
          },
        },
      },
    },
    server: { proxy: { '/api': { target: 'http://127.0.0.1:' + apiPort, changeOrigin: false } } },
  }
})
