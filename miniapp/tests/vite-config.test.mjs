import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'
import { test } from 'node:test'
import { loadConfigFromFile } from 'vite'

// Resolve the real project config without binding a port, even if the guard regresses.
for (const isPreview of [false, true]) {
  test('微信编译配置拒绝 Vite ' + (isPreview ? '预览服务' : '开发服务'), async () => {
    await assert.rejects(
      loadConfigFromFile(
        { command: 'serve', mode: isPreview ? 'production' : 'development', isPreview },
        undefined,
        fileURLToPath(new URL('../', import.meta.url)),
        'silent',
      ),
      /小程序禁用 Vite HTTP 服务/,
    )
  })
}
