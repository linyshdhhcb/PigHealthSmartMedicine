import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'

async function setup() {
  const pending = Promise.withResolvers()
  const { page, hooks } = await compilePage('prescriptions', {
    '../../core/session': {
      worker: { value: true },
      farm: { value: {} },
      scope: { value: 'F' },
      describe: String,
      refresh: async () => {},
      field: async (path) =>
        path === '/prescriptions' ? [{ id: 'new', worker: true }] : pending.promise,
    },
    '../../core/outbox': {},
    '../../core/field': {},
  })
  return { state: page.setup({}, { expose() {} }), hooks, pending }
}
test('处方详情请求未结束时切后台，返回后重新核验，旧详情不能覆盖新列表', async (t) => {
  const { state, hooks, pending } = await setup()
  t.after(() => hooks.unload())
  hooks.load({ id: 'old' })
  await flush()
  assert.equal(state.busy.value, true)
  hooks.hide()
  hooks.show()
  await flush()
  assert.equal(state.rows.value[0].id, 'new')
  pending.resolve({ id: 'old', worker: true, status: 'ACTIVE' })
  await flush()
  assert.equal(state.detail.value, undefined)
  assert.equal(state.busy.value, false)
})
test('在处方确认框期间过期时不保存也不提交', async (t) => {
  const { state, hooks } = await setup()
  t.after(() => {
    hooks.unload()
    delete globalThis.uni
  })
  state.detail.value = {
    caseNo: 'case',
    revision: 1,
    status: 'ACTIVE',
    house: 'H',
    pen: 'P',
    batch: 'B',
    locationVersion: 3,
    validUntil: new Date(Date.now() + 60000).toISOString(),
  }
  state.reason.value = 'synthetic'
  state.target.value = state.limits.value = true
  let prompt = ''
  globalThis.uni = {
    showModal: async ({ content }) => {
      prompt = content
      state.detail.value.validUntil = '2000-01-01T00:00:00Z'
      return { confirm: true }
    },
  }
  state.submit(false)
  await flush()
  assert.match(prompt, /H · P · B · 存栏版本 3/)
  assert.match(state.error.value, /已过期/)
})
