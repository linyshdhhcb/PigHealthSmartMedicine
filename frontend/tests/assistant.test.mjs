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

function fixture(status, changed = false, overrides = {}) {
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
    ...overrides,
  }
  let vueId = 0
  const modules = {
    vue: {...vue, useId: () => 'test-' + vueId++, onMounted() {}, onUnmounted() {}},
    'element-plus': {ElMessage: {success() {}}},
    '@/stores/session': {useSession: () => session},
    '@/shared/utils/format': {err: e => e.message},
  }
  const exports = {}
  setup(exports, id => modules[id] ?? {}, {hidden:false})
  const state = exports.default.setup({target:''}, {expose() {}, emit() {}})
  return {state, posts}
}

const conversations = '/farms/F/conversations'
function questionFixture({ denyFirst = false, mismatched = false } = {}) {
  const writes = []
  const drafts = new Map()
  const threads = []
  const {state} = fixture({}, false, {
    saveDraft: (key, value) => drafts.set(key, value),
    draft: key => drafts.get(key),
    discard: key => drafts.delete(key),
    async api(path, method, body) {
      if (method === 'POST') {
        writes.push({path, body})
        if (path === conversations) {
          threads.push({...body, id: 'thread', publicOnly: mismatched ? !body.publicOnly : body.publicOnly})
          return 'thread'
        }
        if (denyFirst) {
          denyFirst = false
          throw new Error('未获授权')
        }
        return {runId: 'run'}
      }
      if (path === conversations) return [...threads]
      if (path.endsWith('/model-profiles')) {
        return ['FARM', 'PUBLIC', 'CLINICAL'].map(scope => ({
          id: scope, purpose: 'CHAT', permittedScope: scope, title: scope, revision: 1,
        }))
      }
      return []
    },
  })
  return {state, writes}
}

test('示例只填草稿，首次发送只建一次会话，默认不启用任何模型', async () => {
  const {state, writes} = questionFixture()
  await state.load()
  state.fillPrompt('  日常巡检\n需要记录什么？  ')
  assert.equal(writes.length, 0)
  await Promise.all([state.send(), state.send()])
  assert.deepEqual(writes, [
    {path: conversations, body: {title:'日常巡检 需要记录什么？', publicOnly:false, caseId:null, houseId:null, windowDays:null}},
    {path: conversations + '/thread/answers', body: {
      question:'日常巡检\n需要记录什么？', chatProfileId:null, embeddingProfileId:null, rerankProfileId:null,
    }},
  ])
  assert.equal(state.question.value, '')
})

test('资料范围限定可选模型，拒绝首问后重用已建会话并保留输入', async () => {
  const {state, writes} = questionFixture({denyFirst:true})
  await state.load()
  assert.deepEqual(state.options('CHAT').map(m => m.id), ['FARM'])
  state.quickPublicOnly.value = true
  assert.deepEqual(state.options('CHAT').map(m => m.id), ['PUBLIC'])
  state.choice.value.CHAT = 'PUBLIC'
  state.question.value = '资料名称'
  await state.send()
  assert.equal(state.error.value, '未获授权')
  assert.equal(state.question.value, '资料名称')
  assert.equal(writes[0].body.publicOnly, true)
  await state.send()
  assert.deepEqual(writes.map(w => w.path), [conversations, conversations + '/thread/answers', conversations + '/thread/answers'])
  assert.equal(writes[2].body.chatProfileId, 'PUBLIC')
})

test('新建后返回的范围不一致或模型越界时不发送问题', async () => {
  for (const mismatched of [true, false]) {
    const {state, writes} = questionFixture({mismatched})
    await state.load()
    state.question.value = '待核对'
    if (!mismatched) state.choice.value.CHAT = 'CLINICAL'
    await state.send()
    assert.ok(state.error.value)
    assert.equal(state.question.value, '待核对')
    assert.ok(!writes.some(w => w.path.endsWith('/answers')))
  }
})

test('快速提问和已有会话分别保留草稿，不跨会话带入或自动提交', async () => {
  const {state, writes} = questionFixture()
  await state.load()
  state.question.value = '快速提问'
  await state.select('history')
  assert.equal(state.question.value, '')
  state.question.value = '旧会话追问'
  await state.select('')
  assert.equal(state.question.value, '快速提问')
  await state.select('history')
  assert.equal(state.question.value, '旧会话追问')
  assert.deepEqual(writes, [])
})

test('建会话期间离开页面，迟到的响应不能继续提交首问', async () => {
  const {state, writes} = questionFixture()
  await state.load()
  state.question.value = '未发送的草稿'
  const sending = state.send()
  state.conceal()
  await sending
  assert.deepEqual(writes.map(w => w.path), [conversations])
  assert.equal(state.active.value, '')
  assert.equal(state.ready.value, false)
})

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

test('分页以当前消息最小序号为边界，网页展示区分冲突、待澄清和普通证据不足', () => {
  const {state} = fixture({})
  state.messages.value = [{sequence:41}]
  assert.equal(state.earlier.value,true)
  state.cursors.value = [41]
  assert.equal(state.pageQuery(),'/messages?limit=40&beforeSequence=41')
  state.messages.value = [{sequence:1}]
  assert.equal(state.earlier.value,false)
  assert.match(state.hints.EVIDENCE_CONFLICT,/冲突/)
  assert.match(state.hints.CLARIFY_TIME,/时间范围/)
  assert.match(state.hints.INSUFFICIENT_EVIDENCE,/依据不足/)
})
