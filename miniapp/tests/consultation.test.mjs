import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { compilePage } from './page-fixture.mjs'

const grant = { consultationId: 'invite', remainingMs: 90000 }
const summary = { id: 'case', owner: false, consultationId: 'invite', rowVersion: 3, caseNo: 'C-1' }
async function guest(t, check, details = summary, listing = summary) {
  t.mock.timers.enable({ apis: ['Date', 'setTimeout'], now: 100000 })
  const save = t.mock.fn()
  const { page, hooks } = await compilePage('clinical', {
    '../../core/outbox': { uuid: () => 'key' },
    '../../core/field': { owner: () => ({}) },
    '../../core/session': {
      downloadPhoto: async () => 'local.png',
      vet: { value: true },
      farm: { value: {} },
      scope: { value: 'F' },
      box: { save },
      describe: String,
      refresh: async () => {},
      field: async (path) => {
        if (path === '/casebook') return [listing]
        if (path === '/cases/case') return { ...details, sources: [{ description: 'private' }] }
        assert.equal(
          path,
          listing.owner ? '/cases/case/owner-access' : '/cases/case/consultations/invite/access',
        )
        return check()
      },
    },
  })
  const state = page.setup({}, { expose() {} })
  t.after(() => hooks.unload())
  hooks.load({ mode: 'cases', id: listing.owner ? 'case' : 'invite' })
  await flush()
  return { state, hooks, save }
}
test('复查筛选只选本人待复查，受邀身份不展示历史复查面板',async t=>{
  const {state}=await guest(t,()=>grant,{...summary,reviews:[{id:'private'}]})
  assert.deepEqual(state.followUps.value,[])
  state.cases.value=[summary,{id:'own',phase:'REVIEW',owner:true},{id:'other',phase:'REVIEW',owner:false}]
  state.reviewOnly.value=true
  assert.deepEqual(state.caseRows.value.map(c=>c.id),['own'])
})
test('主诊交接后清理照片、病例与未提交内容', async (t) => {
  const assigned = { ...summary, owner: true, consultationId: null }
  let calls = 0
  const { state } = await guest(
    t,
    () => {
      if (calls++) throw Error('NOT_FOUND')
      return { caseId: 'case', remainingMs: 30000 }
    },
    assigned,
    assigned,
  )
  assert.equal(state.record.value.owner, true)
  state.casePhoto('file')
  await flush()
  assert.equal(state.guestPhoto.value, 'local.png')
  state.body.value = 'private'
  t.mock.timers.tick(15000)
  await flush()
  assert.equal(calls, 2)
  assert.equal(state.record.value, undefined)
  assert.equal(state.guestPhoto.value, '')
  assert.equal(state.body.value, '')
  assert.equal(state.cases.value.length, 0)
})

test('主诊身份核对拒绝其他病例的响应', async (t) => {
  const assigned = { ...summary, owner: true, consultationId: null }
  const { state } = await guest(t, () => ({ caseId: 'other', remainingMs: 30000 }), assigned, assigned)
  assert.equal(state.record.value, undefined)
  assert.match(state.error.value, /授权/)
})

test('会诊意见草稿保存当前邀请编号', async (t) => {
  const { state, save } = await guest(t, () => grant)
  globalThis.uni = { showModal: async () => ({ confirm: true }) }
  t.after(() => {
    delete globalThis.uni
  })
  state.body.value = 'opinion'
  state.submit('OPINION', false)
  await flush()
  assert.equal(save.mock.callCount(), 1)
  assert.equal(save.mock.calls[0].arguments[0].payload.consultationId, 'invite')
})
test('会诊到期清除病例和未确认意见，旧弹窗不能保存', async (t) => {
  const { state, save } = await guest(t, () => ({ ...grant, remainingMs: 5000 }))
  assert.equal(state.record.value.caseNo, 'C-1')
  const modal = Promise.withResolvers()
  globalThis.uni = { showModal: () => modal.promise }
  t.after(() => {
    delete globalThis.uni
  })
  state.body.value = 'opinion'
  state.submit('OPINION', false)
  t.mock.timers.tick(5000)
  modal.resolve({ confirm: true })
  await flush()
  assert.equal(save.mock.callCount(), 0)
  assert.equal(state.record.value, undefined)
  assert.equal(state.body.value, '')
  assert.equal(state.cases.value.length, 0)
  assert.match(state.error.value, /会诊授权/)
})
test('会诊提前撤销或断网时关闭正文', async (t) => {
  let calls = 0
  const { state } = await guest(t, () => {
    if (calls++) throw Error('NOT_FOUND')
    return grant
  })
  assert.equal(state.record.value.id, 'case')
  t.mock.timers.tick(15000)
  await flush()
  assert.equal(calls, 2)
  assert.equal(state.record.value, undefined)
})
test('挂起的授权检查无法延长会诊或恢复已隐藏的病例', async (t) => {
  const pending = Promise.withResolvers()
  let calls = 0
  const { state } = await guest(t, () => (calls++ ? pending.promise : grant))
  assert.equal(state.record.value.id, 'case')
  t.mock.timers.tick(15000)
  t.mock.timers.tick(15000)
  assert.equal(state.record.value, undefined)
  pending.resolve(grant)
  await flush()
  assert.equal(state.record.value, undefined)
})
test('切后台清屏，旧请求迟到不恢复正文', async (t) => {
  const pending = Promise.withResolvers()
  const { state, hooks } = await guest(t, () => pending.promise)
  hooks.hide()
  pending.resolve(grant)
  await flush()
  assert.equal(state.record.value, undefined)
  assert.equal(state.cases.value.length, 0)
})
test('不能用新邀请续期旧病例窗口', async (t) => {
  const { state } = await guest(t, () => ({ ...grant, consultationId: 'next' }))
  assert.equal(state.record.value, undefined)
  assert.match(state.error.value, /会诊授权/)
})
test('受邀人只能在授权有效时页内查看现场照片', async (t) => {
  const { state } = await guest(t, () => ({ ...grant, remainingMs: 1000 }))
  state.casePhoto('file')
  await flush()
  assert.equal(state.guestPhoto.value, 'local.png')
  t.mock.timers.tick(1000)
  assert.equal(state.guestPhoto.value, '')
})
test('草稿预览在原会诊到期后清除', async (t) => {
  t.mock.timers.enable({ apis: ['Date', 'setTimeout'], now: 100000 })
  const { page, hooks, mock } = await compilePage('work', {
    '../../core/field': {
      draftList: () => [],
      previewDraft: async () => ({
        consultationId: 'invite',
        path: '/cases/case/notes',
        payload: { body: 'private' },
      }),
    },
    '../../core/outbox': {},
  })
  t.after(() => hooks.unload())
  mock.request = async (path) => {
    assert.equal(path, '/cases/case/consultations/invite/access')
    return { ...grant, remainingMs: 2000 }
  }
  const state = page.setup({}, { expose() {} })
  state.inspectDraft({})
  await flush()
  assert.equal(state.preview.value.payload.body, 'private')
  t.mock.timers.tick(2000)
  assert.equal(state.preview.value, undefined)
})
test('名单载入后邀请被替换时旧待办不能打开新会诊', async (t) => {
  const { state } = await guest(t, () => grant, { ...summary, consultationId: 'replacement' })
  assert.equal(state.record.value, undefined)
  assert.match(state.error.value, /邀请已变化/)
})
