import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'

async function setup(saved = []) {
  const pending = Promise.withResolvers()
  const { page, hooks } = await compilePage('prescriptions', {
    '../../core/session': {
      box: { save: (d) => saved.push(d) },
      worker: { value: true },
      farm: { value: {} },
      scope: { value: 'F' },
      describe: String,
      refresh: async () => {},
      field: async (path) =>
        path === '/prescriptions' ? [{ id: 'new', worker: true }] : pending.promise,
    },
    '../../core/outbox': { uuid: () => 'test-key' },
    '../../core/field': {
      owner: () => ({ farm: 'F' }),
      transmit: async () => {
        throw Error('offline')
      },
    },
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
for (const block of [false, true])
  test(block ? '受阻草稿不包含未执行的批号' : '离线执行草稿保留原版本下的多个药品批号', async (t) => {
    const saved = []
    const { state, hooks } = await setup(saved)
    t.after(() => {
      hooks.unload()
      delete globalThis.uni
    })
    globalThis.uni = { showModal: async () => ({ confirm: true }) }
    state.detail.value = {
      id: 'rx',
      caseNo: 'case',
      revision: 1,
      rowVersion: 4,
      status: 'ACTIVE',
      locationVersion: 3,
      targetPenId: 'P',
      validUntil: new Date(Date.now() + 60000).toISOString(),
      lines: JSON.stringify([{ medicineRevisionId: 'r' }]),
    }
    state.reason.value = 'synthetic'
    state.target.value = state.limits.value = true
    state.lotInputs.value = { r: '001， 002' }
    state.submit(block)
    await flush()
    assert.equal(saved.length, 1)
    assert.equal(saved[0].version, 4)
    assert.deepEqual(
      saved[0].payload.lots,
      block
        ? undefined
        : [
            { medicineRevisionId: 'r', lotNo: '001' },
            { medicineRevisionId: 'r', lotNo: '002' },
          ],
    )
    assert.match(state.error.value, /offline/)
    assert.deepEqual(state.lotInputs.value, {})
  })
