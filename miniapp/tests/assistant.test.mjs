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
    ['/conversations/a/messages?limit=40', undefined],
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

test('发送前随本轮模型和范围更新外发说明，不调用模型', t => {
  const state = page.setup({}, { expose() {} })
  t.after(() => hooks.unload())
  state.thread.value = { id: 'm', publicOnly: true }
  assert.match(state.sendingNotice.value, /不向外部模型/)
  state.choice.value = [0,1,0]
  assert.match(state.sendingNotice.value, /公共服务/)
  assert.doesNotMatch(state.sendingNotice.value, /病例结构化摘要|资料片段/)
  state.thread.value = { id: 's', windowDays: 7 }
  state.choice.value = [1,0,0]
  assert.match(state.sendingNotice.value, /上报统计/)
  assert.doesNotMatch(state.sendingNotice.value, /历史问题/)
  state.thread.value = { id: 'c', caseId: 'f' }
  assert.match(state.sendingNotice.value, /临床授权服务.*病例结构化摘要/)
})
test('翻页按序号回看，新会话重置游标，澄清只能手动补充再发送', async t => {
  const state = page.setup({}, { expose() {} })
  globalThis.uni = {showToast() {}}
  t.after(() => {hooks.unload();delete globalThis.uni})
  const calls = []
  mock.request = async (url, method) => {
    calls.push(url)
    assert.equal(method, undefined)
    return url === '/model-profiles' ? [] : url.includes('beforeSequence') ? [
      {id:'q',sequence:1,role:'USER',body:'同名对象'},
      {id:'a',sequence:2,role:'ASSISTANT',replyTo:'q',status:'REFUSED',errorCode:'CLARIFY_OBJECT'},
    ] : [{sequence:41,role:'USER'}]
  }
  await state.open({id:'one'})
  assert.equal(state.earlier.value,true)
  state.page(true)
  await flush()
  assert.match(calls.at(-1),/beforeSequence=41/)
  state.reuse(state.messages.value[1])
  await flush()
  assert.equal(state.question.value,'同名对象')
  await state.open({id:'two'})
  assert.equal(state.question.value,'')
  assert.equal(calls.at(-1),'/conversations/two/messages?limit=40')
})

for (const visible of [true, false]) test('在途回来先重查授权，仅恢复可见会话 '+visible, async t => {
  const state = page.setup({}, { expose() {} })
  t.after(() => hooks.unload())
  state.thread.value = {id:'old'}
  state.messages.value = [{role:'ASSISTANT',id:'answer',status:'RUNNING',runId:'r'}]
  state.question.value = '不要重放'
  hooks.hide()
  const calls = []
  mock.request = async (url,method) => {
    calls.push(url)
    assert.equal(method,undefined)
    if (url === '/conversations') return visible ? [{id:'old'}] : []
    if (url === '/model-profiles') return []
    return [{id:'answer',status:'COMPLETED',body:'核验后返回结果'}]
  }
  hooks.show()
  await flush()
  assert.equal(state.question.value,'')
  assert.equal(state.thread.value?.id,visible?'old':undefined)
  assert.equal(calls.includes('/conversations/old/messages?limit=40'),visible)
  assert.equal(state.messages.value.length,visible?1:0)
})
