import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { fileURLToPath } from 'node:url'
import { test } from 'node:test'
import { loadConfigFromFile, version } from 'vite'

test('uni-app 和配套插件只使用锁文件中的同一份已升级 Vite', async () => {
  const lock = JSON.parse(await readFile(new URL('../package-lock.json', import.meta.url), 'utf8'))
  const paths = Object.keys(lock.packages).filter(path => path.endsWith('node_modules/vite'))
  assert.deepEqual(paths, ['node_modules/vite'])
  assert.equal(lock.packages['node_modules/vite'].version, version)
  // Minimum common fix in the 6.x line for CVE-2026-140097 and CVE-2026-112942.
  const [major, minor, patch] = version.split('.').map(Number)
  assert.ok(major > 6 || (major === 6 && (minor > 4 || (minor === 4 && patch >= 6))))

  const root = createRequire(import.meta.url)
  const uni = createRequire(root.resolve('@dcloudio/vite-plugin-uni'))
  const expected = root.resolve('vite/package.json')
  assert.equal(uni.resolve('vite/package.json'), expected)
  for (const plugin of ['plugin-vue', 'plugin-vue-jsx', 'plugin-legacy']) {
    const fromPlugin = createRequire(uni.resolve('@vitejs/' + plugin))
    assert.equal(fromPlugin.resolve('vite/package.json'), expected, plugin)
  }
})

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
