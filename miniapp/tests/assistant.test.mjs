import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
const { page, hooks, mock } = await compilePage('assistant')
test('到期引用保留历史正文和专属提示，普通归档及旧版引用沿用原状态', async (t) => {
  const state = page.setup({}, { expose() {} })
  t.after(() => hooks.unload())
  for (const [status, expected] of [
    [{ expired: true }, /已过期.*不能用于新病例草稿/],
    [{ expired: false, archived: true }, /历史快照/],
    [{ changed: true }, /历史快照/],
    [{ expired: false }, /^$/],
    [{}, /^$/],
  ]) {
    mock.request = async (path, method) => {
      assert.equal(path, '/messages/answer/citations/K1')
      assert.equal(method, undefined)
      return { body: '历史原文', ...status }
    }
    state.source('answer', 'K1')
    await flush()
    assert.equal(state.reference.value.body, '历史原文')
    assert.match(state.citationWarning.value, expected)
    state.back()
    assert.equal(state.citationWarning.value, '')
  }
})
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
test('失败后只回填对应问题，重置模型，不覆盖现有输入且不触发提交', async (t) => {
  const state = page.setup({}, { expose() {} })
  t.after(() => {
    hooks.unload()
    delete globalThis.uni
  })
  globalThis.uni = { showToast() {} }
  state.thread.value = { id: 'a' }
  state.choice.value = [1, 1, 1]
  const reply = { id: 'failed', role: 'ASSISTANT', replyTo: 'q1', status: 'FAILED' }
  const calls = []
  mock.request = async (path, method) => {
    calls.push([path, method])
    return path === '/model-profiles'
      ? []
      : [{ id: 'q1', role: 'USER', body: '原问题' }, reply, { id: 'q2', role: 'USER', body: '后续问题' }]
  }
  state.reuse(reply)
  await flush()
  assert.equal(state.question.value, '原问题')
  assert.deepEqual([...state.choice.value], [0, 0, 0])
  state.question.value = '新输入'
  state.reuse(reply)
  await flush()
  assert.equal(state.question.value, '新输入')
  assert.deepEqual(calls, [
    ['/model-profiles', undefined],
    ['/conversations/a/messages', undefined],
  ])
  state.question.value = ''
  reply.hidden = true
  state.reuse(reply)
  await flush()
  assert.equal(state.question.value, '')
})
test('回填原问题期间切后台，迟到的授权信息不得恢复内容', async () => {
  const state = page.setup({}, { expose() {} })
  state.thread.value = { id: 'a' }
  const pending = Promise.withResolvers()
  const calls = []
  mock.request = (path) => {
    calls.push(path)
    return pending.promise
  }
  state.reuse({ id: 'failed', replyTo: 'q1', status: 'FAILED' })
  hooks.hide()
  pending.resolve([])
  await flush()
  assert.deepEqual(calls, ['/model-profiles'])
  assert.equal(state.question.value, '')
  hooks.unload()
})
