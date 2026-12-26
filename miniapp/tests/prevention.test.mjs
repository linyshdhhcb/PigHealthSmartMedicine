import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'

async function setup() {
  const pending = Promise.withResolvers()
  const records = []
  const { page, hooks } = await compilePage('prevention', {
    '../../core/session': {
      farm: { value: {} },
      scope: { value: 'F' },
      describe: String,
      refresh: async () => {},
      field: async (path) => (path === '/prevention-targets' ? [{ id: 'new' }] : pending.promise),
      box: { list: () => records, save: (d) => records.push(d) },
    },
    '../../core/outbox': { uuid: () => 'id' },
    '../../core/field': { owner: () => ({ account: 'a', farm: 'F' }) },
  })
  return { state: page.setup({}, { expose() {} }), hooks, pending, records }
}
test('防疫详情返回前切后台，恢复后只展示重新核验的列表', async () => {
  const { state, hooks, pending } = await setup()
  hooks.load({ id: 'old' })
  await flush()
  hooks.hide()
  hooks.show()
  pending.resolve({ id: 'old' })
  await flush()
  assert.equal(state.item.value, undefined)
  assert.equal(state.rows.value[0].id, 'new')
  assert.equal(state.busy.value, false)
})
test('本次派发前的现场记录不能提交或写入离线草稿', async () => {
  const { state, records, hooks, pending } = await setup()
  const now = Date.now()
  const earlier = new Date(now - 600000)
  hooks.load({ id: 't' })
  pending.resolve({
    id: 't', revision: 2, targetCount: 1, completed: 0,
    windowStart: new Date(now - 3600000).toISOString(),
    windowEnd: new Date(now + 3600000).toISOString(),
    history: [
      { revision: 1, assignedAt: new Date(now - 1800000).toISOString() },
      { revision: 2, assignedAt: new Date(now - 1000).toISOString() },
    ],
  })
  await flush()
  const local = new Date(earlier.getTime() - earlier.getTimezoneOffset() * 60000).toISOString()
  state.day.value = local.slice(0, 10)
  state.clock.value = local.slice(11, 16)
  state.amount.value = '1'
  for (const submit of [false, true]) {
    state.save(submit)
    await flush()
    assert.match(state.error.value, /派发时间/)
    assert.equal(records.length, 0)
  }
  assert.match(state.labels.VET_HANDOVER, /交接/)
  assert.match(state.labels.VET_INACTIVE, /授权/)
})

test('同一防疫派发只保留一份草稿，不覆盖待核对回执，新版可单独保存', async (t) => {
  const { state, records, hooks, pending } = await setup()
  t.after(() => {
    delete globalThis.uni
  })
  globalThis.uni = { showModal: async () => ({ confirm: true }), showToast() {} }
  const task = {
    id: 't',
    code: 'P1',
    house: 'H',
    pen: 'A',
    penId: 'p',
    revision: 2,
    rowVersion: 5,
    targetCount: 12,
    completed: 5,
    windowStart: new Date(Date.now() - 3600000).toISOString(),
    windowEnd: new Date(Date.now() + 3600000).toISOString(),
  }
  hooks.load({ id: 't' })
  pending.resolve(task)
  await flush()
  const original = { path: '/prevention-targets/t/feedback', version: 5, state: 'uncertain' }
  records.push(original)
  state.amount.value = '7'
  state.save(true)
  await flush()
  assert.match(state.error.value, /已有本机记录/)
  assert.equal(records.length, 1)
  state.item.value = { ...task, rowVersion: 7, revision: 3 }
  state.save(false)
  await flush()
  assert.equal(records.length, 2)
  assert.equal(records[0], original)
  assert.equal(records[1].preventionPenId, 'p')
  assert.equal(records[1].version, 7)
  assert.match(records[1].title, /V3/)
  assert.equal(records[1].payload.completed, 7)
})
