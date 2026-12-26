import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
import { RequestError } from '../src/core/outbox.ts'

const taskId = '11111111-1111-4111-8111-111111111111'
test('处置直达不请求非法编号，权限拒绝或响应不匹配不显示任务', async t => {
  for (const mode of ['invalid', 'denied', 'mismatch', 'hidden']) {
    const pending = Promise.withResolvers()
    const field = t.mock.fn(() => pending.promise)
    const { page, hooks } = await compilePage('clinical', {
      '../../core/outbox': { RequestError },
      '../../core/field': {},
      '../../core/session': { scope: { value: 'F' }, farm: { value: {} }, describe: String, field },
    })
    const state = page.setup({}, { expose() {} })
    hooks.load({ mode: 'care', id: mode === 'invalid' ? '../other' : taskId })
    if (mode === 'hidden') hooks.hide()
    if (mode === 'denied') pending.reject(new RequestError(404, 'NOT_FOUND'))
    else pending.resolve({ id: mode === 'mismatch' ? 'another' : taskId })
    await flush()
    assert.equal(field.mock.calls.length, mode === 'invalid' ? 0 : 1)
    assert.equal(state.task.value, undefined)
    hooks.unload()
  }
})

async function execution(t) {
  const base = {
    id: taskId,
    caseNo: 'C1',
    status: 'STARTED',
    worker: true,
    rowVersion: 7,
    revision: 2,
    planStatus: 'ACTIVE',
    validPosition: true,
  }
  const picker = Promise.withResolvers()
  const mock = { latest: { ...base }, refresh: async () => {} }
  const save = t.mock.fn()
  const reads = []
  const { page, hooks } = await compilePage('clinical', {
    '../../core/outbox': { RequestError, uuid: () => 'test' },
    '../../core/field': { owner: () => ({}) },
    '../../core/session': {
      box: { save },
      scope: { value: 'F' },
      farm: { value: {} },
      describe: String,
      upload: () => picker.promise,
      refresh: () => mock.refresh(),
      field: async (path) => {
        reads.push(path)
        if (path === '/care-tasks') return [base]
        assert.equal(path, '/care-tasks/' + taskId)
        if (mock.latest instanceof Error) throw mock.latest
        return { ...mock.latest }
      },
    },
  })
  const state = page.setup({}, { expose() {} })
  t.after(() => hooks.unload())
  hooks.load({ mode: 'care', id: taskId })
  await flush()
  assert.equal(state.task.value.id, taskId)
  assert.deepEqual(reads, ['/care-tasks/' + taskId])
  state.body.value = '现场记录'
  state.items.value = '已执行'
  return { state, hooks, mock, reads, picker, save }
}
test('相机返回后等待上传并核对任务，核对期间隐藏，原版本保留输入及照片', async (t) => {
  const { state, hooks, mock, reads, picker } = await execution(t)
  const pending = Promise.withResolvers()
  mock.refresh = () => pending.promise
  state.picture()
  hooks.hide()
  hooks.show()
  picker.resolve('image')
  await flush()
  assert.equal(state.locked.value, true)
  assert.equal(reads.length, 1)
  pending.resolve()
  await flush()
  assert.equal(reads.length, 2)
  assert.equal(state.locked.value, false)
  assert.equal(state.body.value, '现场记录')
  assert.deepEqual([...state.files.value], ['image'])
})
test('同版本方案暂停不再恢复旧反馈', async (t) => {
  const { state, hooks, mock, picker } = await execution(t)
  state.picture()
  hooks.hide()
  mock.latest.planStatus = 'PAUSED'
  hooks.show()
  picker.resolve('private')
  await flush()
  assert.equal(state.task.value, undefined)
  assert.equal(state.body.value, '')
  assert.equal(state.files.value.length, 0)
  assert.match(state.error.value, /方案/)
})
test('离线保持遮挡，恢复联网后才能继续，权限被撤销则清空', async (t) => {
  const { state, hooks, mock } = await execution(t)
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
  assert.equal(state.body.value, '现场记录')
  hooks.hide()
  mock.latest = new RequestError(404, 'NOT_FOUND')
  hooks.show()
  await flush()
  assert.equal(state.task.value, undefined)
  assert.equal(state.body.value, '')
})
test('再次切后台时先前核验不得解锁，回前台按最新身份检查', async (t) => {
  const { state, hooks, mock } = await execution(t)
  const pending = Promise.withResolvers()
  mock.refresh = () => pending.promise
  hooks.hide()
  hooks.show()
  hooks.hide()
  hooks.show()
  mock.refresh = async () => {}
  mock.latest.worker = false
  pending.resolve()
  await flush()
  assert.equal(state.task.value, undefined)
  assert.equal(state.items.value, '')
  assert.equal(state.locked.value, false)
})
test('切后台前的提交确认不能在返回后写入草稿', async (t) => {
  const { state, hooks, save } = await execution(t)
  const pending = Promise.withResolvers()
  const modal = t.mock.fn(() => pending.promise)
  const previous = globalThis.uni
  globalThis.uni = { showModal: modal }
  t.after(() => {
    globalThis.uni = previous
  })
  state.target.value = '现场栏位'
  state.submit('PARTIAL', true)
  assert.equal(modal.mock.callCount(), 1)
  hooks.hide()
  hooks.show()
  pending.resolve({ confirm: true })
  await flush()
  assert.equal(save.mock.callCount(), 0)
  assert.equal(state.locked.value, false)
  assert.equal(state.body.value, '现场记录')
  assert.equal(state.error.value, '')
})
test('断网只能按原任务保存反馈，不发送、不显示病例编号、不重复保存', async (t) => {
  const { state, hooks, mock, picker, save, reads } = await execution(t)
  const modal = t.mock.fn(async () => ({ confirm: true }))
  globalThis.uni = { showModal: modal }
  t.after(() => {
    delete globalThis.uni
  })
  state.target.value = '现场栏位'
  state.picture()
  hooks.hide()
  mock.refresh = async () => {
    throw Error('offline')
  }
  hooks.show()
  picker.resolve('photo')
  await flush()
  state.submit('COMPLETE', true)
  state.submit('LATE', false)
  assert.equal(modal.mock.callCount(), 0)
  state.submit('PARTIAL', false)
  await flush()
  assert.equal(state.savedLocally.value, true)
  assert.equal(modal.mock.callCount(), 1)
  assert.doesNotMatch(modal.mock.calls[0].arguments[0].content, /C1|现场栏位/)
  state.submit('PARTIAL', false)
  assert.equal(save.mock.callCount(), 1)
  const d = save.mock.calls[0].arguments[0]
  assert.equal(d.path, '/care-tasks/' + taskId + '/executions')
  assert.equal(d.version, 7)
  assert.equal(d.payload.complete, false)
  assert.equal(d.payload.result, '现场记录')
  assert.deepEqual([...d.payload.attachmentIds], ['photo'])
  assert.equal(state.task.value, undefined)
  assert.equal(state.body.value, '')
  assert.equal(reads.length, 1)
})
test('主动保存受阻草稿不依赖列表刷新', async (t) => {
  const { state, save, reads } = await execution(t)
  globalThis.uni = { showModal: async () => ({ confirm: true }) }
  t.after(() => {
    delete globalThis.uni
  })
  state.target.value = '现场栏位'
  state.reason.value = '受阻事实'
  state.submit('BLOCK', false)
  await flush()
  assert.equal(state.savedLocally.value, true)
  assert.equal(save.mock.calls[0].arguments[0].path, '/care-tasks/' + taskId + '/block')
  assert.equal(reads.length, 1)
})
