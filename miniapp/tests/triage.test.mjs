import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
class RequestError extends Error {}
const { page, hooks, mock } = await compilePage('work', {
  '../../core/field': { draftList: () => [], onlineDecision: (_, path) => mock.request(path) },
  '../../core/outbox': { RequestError },
})
const incident = '11111111-1111-4111-8111-111111111111'
test('从待办或巡检进入异常只取授权详情，返回时才查列表', async () => {
  const state = page.setup({}, { expose() {} })
  const calls = []
  mock.request = async path => {
    calls.push(path)
    return path === '/incidents' ? [{ id: incident }] : { id: incident, rowVersion: 7 }
  }
  hooks.load({ mode: 'incident', id: incident })
  await flush()
  assert.deepEqual(calls, ['/incidents/' + incident])
  assert.equal(state.detail.value.rowVersion, 7)
  assert.deepEqual(state.rows.value, [])
  state.back()
  await flush()
  assert.deepEqual(calls, ['/incidents/' + incident, '/incidents'])
  assert.equal(state.detail.value, undefined)
  assert.equal(state.rows.value[0].id, incident)
})
test('异常深链接拒绝非法标识、失权和错配响应，不拉取整场列表', async () => {
  for (const reason of ['malformed', 'denied', 'mismatch']) {
    const state = page.setup({}, { expose() {} })
    const calls = []
    mock.request = async path => {
      calls.push(path)
      if (reason === 'denied') throw Object.assign(new RequestError('NOT_FOUND'), { status: 404 })
      return { id: 'another' }
    }
    hooks.load({ mode: 'incident', id: reason === 'malformed' ? '../settings' : incident })
    await flush()
    assert.deepEqual(calls, reason === 'malformed' ? [] : ['/incidents/' + incident])
    assert.equal(state.detail.value, undefined)
    assert.deepEqual(state.rows.value, [])
    assert.match(state.error.value, /记录已移交或无权查看/)
  }
})
test('小程序隐藏时异常详情的迟到响应不可恢复旧内容', async () => {
  const state = page.setup({}, { expose() {} })
  const pending = Promise.withResolvers()
  mock.request = () => pending.promise
  hooks.load({ mode: 'incident', id: incident })
  hooks.hide()
  pending.resolve({ id: incident })
  await flush()
  assert.equal(state.detail.value, undefined)
  assert.deepEqual(state.rows.value, [])
})
test('stale claim closes the detail and reloads the queue exactly once', async (t) => {
  const state = page.setup({}, { expose() {} })
  const calls = []
  globalThis.uni = { showModal: async () => ({ confirm: true }) }
  t.after(() => {
    delete globalThis.uni
  })
  mock.request = async (path) => {
    calls.push(path)
    if (path.endsWith('/claim'))
      throw Object.assign(new RequestError('TRIAGE_CLAIMED'), { status: 412, vet: '周医生' })
    return [{ id: 'new' }]
  }
  state.detail.value = { id: 'old', rowVersion: 1 }
  state.act('claim', '确认接诊')
  await flush()
  assert.equal(state.detail.value, undefined)
  assert.match(state.error.value, /周医生/)
  assert.deepEqual(state.rows.value, [{ id: 'new' }])
  state.detail.value = { id: 'new', rowVersion: 1 }
  state.act('claim', '确认接诊')
  hooks.hide()
  await flush()
  assert.deepEqual(calls, ['/incidents/old/claim', '/incidents'])
})
test('lost response opens receipt list without retaining a stale decision', async (t) => {
  const state = page.setup({}, { expose() {} })
  globalThis.uni = { showModal: async () => ({ confirm: true }) }
  t.after(() => {
    delete globalThis.uni
  })
  mock.request = async () => {
    throw new RequestError('DECISION_UNCERTAIN')
  }
  state.detail.value = { id: 'old', rowVersion: 2 }
  state.desc.value = 'review'
  state.act('open-case', '新建病例')
  await flush()
  assert.equal(state.mode.value, 3)
  assert.equal(state.detail.value, undefined)
  assert.match(state.error.value, /DECISION_UNCERTAIN/)
})
test('hide while waiting removes stale controls even if response arrives after return', async (t) => {
  const state = page.setup({}, { expose() {} })
  globalThis.uni = { showModal: async () => ({ confirm: true }) }
  t.after(() => {
    delete globalThis.uni
  })
  const pending = Promise.withResolvers()
  mock.request = () => pending.promise
  state.detail.value = { id: 'old', rowVersion: 2 }
  state.act('claim', '确认接诊')
  await flush()
  hooks.hide()
  hooks.show()
  pending.reject(new RequestError('DECISION_UNCERTAIN'))
  await flush()
  assert.equal(state.mode.value, 3)
  assert.equal(state.detail.value, undefined)
  assert.equal(state.busy.value, false)
})
test('withdraw requires eligibility and confirmation and refreshes stale reports', async (t) => {
  const state = page.setup({}, { expose() {} })
  const calls = []
  let confirm = false
  globalThis.uni = { showModal: async () => ({ confirm }) }
  t.after(() => { delete globalThis.uni })
  mock.request = async (path) => {
    calls.push(path)
    if (path.endsWith('/withdraw')) throw Object.assign(new RequestError('STALE'), { status: 412 })
    return [{ id: 'new' }]
  }
  state.detail.value = { id: 'old', rowVersion: 1 }
  state.desc.value = '误选栏位'
  state.act('withdraw', '撤销上报')
  await flush()
  state.detail.value.canWithdraw = true
  state.act('withdraw', '撤销上报')
  await flush()
  assert.deepEqual(calls, [])
  confirm = true
  state.act('withdraw', '撤销上报')
  await flush()
  assert.equal(state.detail.value, undefined)
  assert.match(state.error.value, /核对撤销结果/)
  assert.deepEqual(calls, ['/incidents/old/withdraw', '/incidents'])
})
