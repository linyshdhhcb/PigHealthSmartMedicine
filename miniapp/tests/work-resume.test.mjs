import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
import { RequestError } from '../src/core/outbox.ts'

const place = { penId: 'pen', batchId: 'batch', houseId: 'house', version: 3, label: '原栏', count: 12 }
async function setup(t) {
  const picker = Promise.withResolvers()
  const mock = {
    places: [place],
    task: {
      ...place,
      id: 'task',
      rowVersion: 1,
      status: 'STARTED',
      login: 'worker',
      checklist: '["现场"]',
    },
    refresh: async () => {},
  }
  const save = t.mock.fn()
  const discard = t.mock.fn()
  const { page, hooks } = await compilePage('work', {
    '../../core/outbox': { RequestError, uuid: () => 'key' },
    '../../core/field': { draftList: () => [], positions: async () => mock.places, owner: () => ({}) },
    '../../core/session': {
      farm: { value: {} },
      scope: { value: 'F' },
      worker: { value: true },
      canReport: { value: true },
      me: { value: { user: { login: 'worker' } } },
      box: { discard, save },
      refresh: () => mock.refresh(),
      describe: String,
      upload: () => picker.promise,
      field: async (path) => (path === '/inspection-tasks' ? [mock.task] : mock.task),
    },
  })
  const state = page.setup({}, { expose() {} })
  t.after(() => hooks.unload())
  return { state, hooks, mock, picker, discard, save }
}
test('相机返回按原批次与栏位恢复，列表重排不能改变上报对象', async (t) => {
  const { state, hooks, mock, picker } = await setup(t)
  hooks.load({ mode: 'report' })
  await flush()
  state.choose({ detail: { value: '0' } })
  state.desc.value = '记录'
  state.number.value = '1'
  const time = state.when.value
  state.picture()
  hooks.hide()
  mock.places = [{ ...place, penId: 'other' }, place]
  hooks.show()
  assert.ok(state.locked.value)
  picker.resolve('photo')
  await flush()
  assert.equal(state.locked.value, false)
  assert.equal(state.index.value, 1)
  const { payload } = state.make()
  assert.equal(payload.penId, 'pen')
  assert.equal(payload.occurredAt, time)
  assert.equal(payload.description, '记录')
  assert.deepEqual([...payload.attachmentIds], ['photo'])
})
test('存栏变化不把旧上报绑定到新位置版本', async (t) => {
  const { state, hooks, mock } = await setup(t)
  await state.edit('临时上报')
  state.choose({ detail: { value: 0 } })
  state.desc.value = 'private'
  hooks.hide()
  mock.places = [{ ...place, version: 4 }]
  hooks.show()
  await flush()
  assert.match(state.error.value, /MOVED/)
  assert.equal(state.form.value, '')
  assert.equal(state.desc.value, '')
})
test('巡检改派且账号仍有养殖身份时清除原任务与未提交内容', async (t) => {
  const { state, hooks, mock } = await setup(t)
  state.mode.value = 1
  await state.edit('填写巡检', mock.task)
  state.notes.value = 'private'
  hooks.hide()
  mock.task = { ...mock.task, login: 'another' }
  hooks.show()
  await flush()
  assert.equal(state.detail.value, undefined)
  assert.equal(state.notes.value, '')
  assert.match(state.error.value, /ACTION_FORBIDDEN/)
})
test('离线恢复不展示旧内容，恢复时复核补充材料权限', async (t) => {
  const { state, hooks, mock } = await setup(t)
  await state.edit('补充材料', { ...mock.task, canRespond: true })
  state.desc.value = 'private'
  hooks.hide()
  mock.refresh = async () => {
    throw Error('offline')
  }
  hooks.show()
  await flush()
  assert.equal(state.locked.value, true)
  mock.refresh = async () => {}
  state.retryResume()
  await flush()
  assert.equal(state.locked.value, false)
  assert.equal(state.detail.value, undefined)
  assert.equal(state.desc.value, '')
})
test('离开页面后迟到的移除确认不删除本地草稿', async (t) => {
  const { state, hooks, discard } = await setup(t)
  const result = Promise.withResolvers()
  globalThis.uni = { showModal: () => result.promise }
  t.after(() => {
    delete globalThis.uni
  })
  state.remove({ key: 'old' })
  hooks.hide()
  result.resolve({ confirm: true })
  await flush()
  assert.equal(discard.mock.callCount(), 0)
})
test('离线保存仅写一次原现场快照，恢复后进入草稿，不自动补传', async (t) => {
  const { state, hooks, save, mock } = await setup(t)
  await state.edit('临时上报')
  state.choose({ detail: { value: 0 } })
  state.desc.value = '原始观察'
  state.number.value = '2'
  const observed = state.when.value
  hooks.hide()
  mock.refresh = async () => {
    throw Error('offline')
  }
  hooks.show()
  await flush()
  state.storeOffline()
  state.storeOffline()
  assert.equal(save.mock.callCount(), 1)
  const draft = save.mock.calls[0].arguments[0]
  assert.equal(draft.position.version, 3)
  assert.equal(draft.payload.occurredAt, observed)
  assert.equal(draft.payload.description, '原始观察')
  assert.equal(state.desc.value, '')
  assert.equal(state.locked.value, true)
  mock.refresh = async () => {}
  state.retryResume()
  await flush()
  assert.equal(state.mode.value, 3)
  assert.equal(state.locked.value, false)
})
test('核验拒绝不允许离线保存', async (t) => {
  const { state, hooks, save, mock } = await setup(t)
  await state.edit('临时上报')
  state.choose({ detail: { value: 0 } })
  state.desc.value = '原始观察'
  state.number.value = '1'
  hooks.hide()
  mock.refresh = async () => {
    throw new RequestError(403, 'ACTION_FORBIDDEN')
  }
  hooks.show()
  await flush()
  state.storeOffline()
  assert.equal(save.mock.callCount(), 0)
  assert.equal(state.desc.value, '')
})
