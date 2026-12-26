import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import assert from 'node:assert/strict'

test('light WeChat navigation bars keep a visible native title and back button', () => {
  const { globalStyle, pages } = JSON.parse(readFileSync(new URL('../src/pages.json', import.meta.url), 'utf8'))
  for (const { path, style } of pages) {
    const bar = { ...globalStyle, ...style }
    if (bar.navigationBarBackgroundColor === '#f5f9f7') {
      assert.equal(bar.navigationBarTextStyle, 'black', path)
    }
  }
})
