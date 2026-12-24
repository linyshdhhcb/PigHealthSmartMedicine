import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
class RequestError extends Error {}
const { page, hooks, mock } = await compilePage('work', {
  '../../core/field': { draftList: () => [] },
  '../../core/outbox': { RequestError },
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
