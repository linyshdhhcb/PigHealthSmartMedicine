import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { setImmediate as flush } from 'node:timers/promises'
import { compileFunction } from 'node:vm'
import { parse, compileScript } from 'vue/compiler-sfc'
import * as vue from 'vue'
import ts from 'typescript'

// Exercise the actual review and submission handlers without a browser or a backend.
const filename = 'AssistantPanel.vue'
const file = new URL('../src/features/ai/AssistantPanel.vue', import.meta.url)
const { descriptor } = parse(await readFile(file, 'utf8'), { filename })
const script = compileScript(descriptor, { id: 'assistant' })
const { outputText } = ts.transpileModule(script.content, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
})
const setup = compileFunction(outputText, ['exports', 'require', 'document'], { filename })

function fixture(status, changed = false) {
  const posts = []
  const session = {
    base: '/farms/F',
    async api(path, method, body, version) {
      if (method === 'POST') {
        posts.push({path, body, version})
        return
      }
      const key = path.split('/').at(-1)
      if (key === 'D1') return { caseId: 'case', caseVersion: 3, changed }
      return {key, body: '原文', archived: false, ...(key === 'K2' ? status : {})}
    },
  }
  const modules = {
    vue: {...vue, onMounted() {}, onUnmounted() {}},
    'element-plus': {ElMessage: {success() {}}},
    '@/stores/session': {useSession: () => session},
  }
  const exports = {}
  setup(exports, id => modules[id] ?? {}, {hidden:false})
  const state = exports.default.setup({target:''}, {expose() {}, emit() {}})
  return {state, posts}
}

const message = {id:'answer', citationKeys:'D1,K1,K2', body:'原回答 [D1] [K1]'}
const draft = {id:message.id, version:3, text:'编辑内容 [D1] [K1]', keys:['D1','K1']}

for (const [reason, status, changed] of [
  ['expired', {expired:true}, false],
  ['archived', {archived:true}, false],
  ['changed case', {}, true],
]) {
  test(reason + ' evidence keeps history but blocks even a manually deselected citation', async () => {
    const {state, posts} = fixture(status, changed)
    await state.readSource(message, 'K2', false)
    assert.equal(state.citation.value.body, '原文')
    await state.readSource(message, 'D1', true, draft)
    assert.equal(state.edited.value, message.body)
    assert.deepEqual(state.expiredKeys.value, status.expired ? ['K2'] : [])
    state.selected.value = ['D1', 'K1']
    state.confirmed.value = true
    state.adopt()
    await flush()
    assert.deepEqual(posts, [])
    assert.equal(state.canAdopt.value, false)
  })
}

test('current and legacy citations restore edits and require fresh confirmation', async () => {
  for (const status of [{expired:false}, {}]) {
    const {state, posts} = fixture(status)
    await state.readSource(message, 'D1', true, draft)
    assert.equal(state.edited.value, draft.text)
    state.adopt()
    assert.deepEqual(posts, [])
    state.confirmed.value = true
    state.adopt()
    await flush()
    assert.deepEqual(posts, [{
      path:'/farms/F/cases/case/adoptions', version:3,
      body:{messageId:message.id, selectedEvidence:draft.keys, editedText:draft.text, confirmed:true},
    }])
  }
})
