import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'
import { RequestError } from '../src/core/outbox.ts'

async function execution(t) {
  const base = {
    id: 'task',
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
        assert.equal(path, '/care-tasks/task')
        if (mock.latest instanceof Error) throw mock.latest
        return { ...mock.latest }
      },
    },
  })
  const state = page.setup({}, { expose() {} })
  t.after(() => hooks.unload())
  hooks.load({ mode: 'care', id: 'task' })
  await flush()
  assert.equal(state.task.value.id, 'task')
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
  assert.equal(reads.length, 2)
  pending.resolve()
  await flush()
  assert.equal(reads.length, 3)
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
