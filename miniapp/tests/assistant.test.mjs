import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { parse, compileScript } from 'vue/compiler-sfc'
import ts from 'typescript'
import * as vue from 'vue'
import { compileFunction } from 'node:vm'
import { setImmediate as flush } from 'node:timers/promises'

// Exercise the actual setup script with delayed network replies and WeChat lifecycle hooks.
const filename = 'src/pages/assistant/index.vue'
const { descriptor } = parse(await readFile(filename, 'utf8'), { filename })
const script = compileScript(descriptor, { id: 'assistant' })
const hooks = {},
  mock = {}
const modules = {
  vue,
  '@dcloudio/uni-app': {
    onShow: (f) => (hooks.show = f),
    onHide: (f) => (hooks.hide = f),
    onLoad: (f) => (hooks.load = f),
    onUnload: (f) => (hooks.unload = f),
  },
  '../../core/session': {
    farm: { value: {} },
    scope: { value: 'F' },
    describe: String,
    refresh: async () => {},
    field: (...args) => mock.request(...args),
  },
}
const code = ts.transpileModule(script.content, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
}).outputText
const exports = {}
compileFunction(code, ['exports', 'require'], { filename })(exports, (id) => modules[id])
const page = exports.default
for (const task of ['source', 'detail', 'ask', 'create'])
  test('ignore late ' + task + ' after hiding and returning', async () => {
    const state = page.setup({}, { expose() {} })
    const pending = Promise.withResolvers()
    const calls = []
    mock.request = (path) => {
      calls.push(path)
      return pending.promise
    }
    state.thread.value = { id: 'old' }
    state.question.value = 'old question'
    state.title.value = 'old title'
    if (task === 'source') state.source('old', 'D1')
    if (task === 'detail') state.detail({ id: 'old' })
    if (task === 'ask') state.ask()
    if (task === 'create') state.create(false)
    assert.equal(calls.length, 1)
    hooks.hide()
    mock.request = async (path) => {
      calls.push(path)
      return []
    }
    hooks.show()
    await flush()
    state.question.value = 'new question'
    state.title.value = 'new title'
    const count = calls.length
    pending.resolve(task === 'create' ? 'old' : { body: 'previously visible' })
    await flush()
    assert.equal(state.reference.value, undefined)
    assert.equal(state.entry.value, undefined)
    assert.equal(state.question.value, 'new question')
    assert.equal(state.title.value, 'new title')
    assert.equal(calls.length, count)
    hooks.unload()
  })
