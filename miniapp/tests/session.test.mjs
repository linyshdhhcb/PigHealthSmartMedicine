import { test, after, beforeEach } from 'node:test'
import assert from 'node:assert/strict'
import { createServer } from 'vite'
const vite = await createServer({
  configFile: false,
  envFile: false,
  define: { 'import.meta.env.VITE_API_ORIGIN': JSON.stringify('https://farm.invalid') },
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true },
})
after(() => vite.close())
const s = await vite.ssrLoadModule('/src/core/session.ts')
const f = await vite.ssrLoadModule('/src/core/field.ts')
let data, actor, route
function ok(data) {
  return { statusCode: 200, data }
}
beforeEach(async () => {
  data = new Map()
  actor = {
    user: { id: 'A', login: 'worker', spaceId: null, contextVersion: 1, sessionId: 's' },
    spaces: [{ id: 'F' }, { id: 'G' }],
    bindings: [{ role: 'WORKER' }, { role: 'VET' }],
  }
  route = () => {
    throw Error('unknown')
  }
  globalThis.uni = {
    getStorageSync: (k) => data.get(k),
    setStorageSync: (k, v) => data.set(k, v),
    getStorageInfoSync: () => ({ keys: [...data.keys()] }),
    removeStorageSync: (k) => data.delete(k),
    login: async () => ({ code: 'single-use' }),
    request: async (req) => {
      const path = req.url.replace('https://farm.invalid/api/v1', '')
      if (path === '/auth/wechat-sessions') {
        assert.deepEqual(JSON.parse(req.data), {
          code: 'single-use',
          bind: true,
          login: 'worker',
          password: 'synthetic',
        })
        return ok({ accessToken: 'temporary' })
      }
      assert.equal(req.header.Authorization, 'Bearer temporary')
      if (path === '/me/context') {
        const body = JSON.parse(req.data)
        assert.equal(body.contextVersion, actor.user.contextVersion)
        actor.user.spaceId = body.spaceId
        actor.user.contextVersion++
        return ok(structuredClone(actor))
      }
      if (path === '/me') return ok(structuredClone(actor))
      return route(path, req)
    },
  }
  await s.login({ login: 'worker', password: 'synthetic' })
  await s.select('F')
})
const draft = () => ({
  ...f.owner(),
  key: 'k',
  state: 'draft',
  title: '现场',
  path: '/incidents',
  payload: { clientEventId: 'k' },
  saved: Date.now(),
  kind: 'health',
})
test('内存登录和切场会丢弃上一场迟到的响应', async () => {
  assert.equal(data.size, 0)
  let finish
  route = () => new Promise((resolve) => (finish = resolve))
  const stale = s.field('/dashboard')
  await s.select('G')
  finish(ok({ title: '旧场' }))
  await assert.rejects(stale, /SCOPE_CHANGED/)
  assert.equal(s.farm.value.id, 'G')
})
test('权限顺序变化不清空草稿，撤权后阻止补写', async () => {
  const d = draft()
  s.box.save(d)
  actor.bindings.reverse()
  await s.refresh()
  assert.equal(s.box.list(f.owner()).length, 1)
  actor.bindings = []
  await assert.rejects(f.transmit(d), /SCOPE_CHANGED/)
  assert.equal(data.size, 0)
})
test('存栏变更阻止上报', async () => {
  const d = { ...draft(), position: { batchId: 'b', penId: 'p', version: 1 } }
  s.box.save(d)
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    assert.equal(path, '/farms/F/directory')
    return ok({
      houses: [{ id: 'h' }],
      pens: [{ id: 'p', houseId: 'h' }],
      balances: [{ count: 4, batchId: 'b', penId: 'p', version: 2 }],
    })
  }
  await assert.rejects(f.transmit(d), /MOVED/)
  assert.equal(s.box.list(f.owner())[0].state, 'conflict')
})
test('病例提交携带原始版本、场次和幂等编号', async () => {
  const d = {
    ...draft(),
    kind: 'command',
    path: '/cases/11111111-1111-4111-8111-111111111111/notes',
    version: 4,
    payload: { kind: 'FACT', body: '合成事实' },
  }
  s.box.save(d)
  route = (path, req) => {
    if (req.method === 'GET') return ok({ rowVersion: 4, owner: true, phase: 'OPEN' })
    assert.equal(path, '/farms/F' + d.path)
    assert.equal(req.header['If-Match'], '"4"')
    assert.equal(req.header['X-Context-Version'], '2')
    assert.equal(req.header['Idempotency-Key'], 'k')
    assert.deepEqual(JSON.parse(req.data), d.payload)
    return ok('11111111-1111-4111-8111-111111111111')
  }
  assert.equal(await f.transmit(d), '11111111-1111-4111-8111-111111111111')
  assert.equal(data.size, 0)
})
test('会话已撤销时清理身份及本机草稿', async () => {
  s.box.save(draft())
  route = () => ({ statusCode: 401, data: { code: 'SESSION_EXPIRED' } })
  await assert.rejects(s.field('/dashboard'), /SESSION_EXPIRED/)
  assert.equal(s.me.value, undefined)
  assert.equal(data.size, 0)
})
test('待办来源只映射允许的小程序业务', () => {
  const id = '11111111-1111-4111-8111-111111111111'
  assert.equal(s.destination('CONSULT', id), '/pages/clinical/index?mode=cases&id=' + id)
  assert.equal(s.destination('INFO', id), '/pages/work/index?mode=incident&id=' + id)
  assert.equal(s.destination('EXECUTION', id), '/pages/clinical/index?mode=care&id=' + id)
  assert.equal(s.destination('DOCUMENT_REVIEW', id), '')
  assert.equal(s.destination('CASE', id + '&mode=care'), '')
})
test('照片请求携带当前场次，切场后拒绝展示迟到的图片', async () => {
  const id = '11111111-1111-4111-8111-111111111111'
  let finish,
    shown = false
  uni.downloadFile = (req) => {
    assert.equal(req.header['X-Context-Version'], '2')
    assert.equal(req.url, 'https://farm.invalid/api/v1/farms/F/files/' + id + '/content')
    return new Promise((resolve) => (finish = resolve))
  }
  uni.previewImage = () => (shown = true)
  const result = s.photo(id, () => true)
  await s.select('G')
  finish({ statusCode: 200, tempFilePath: 'local' })
  await assert.rejects(result, /SCOPE_CHANGED/)
  assert.equal(shown, false)
})
test('用药补传重新验证执行资格与药品状态，不下发失效版本', async () => {
  const id = '11111111-1111-4111-8111-111111111111'
  const d = {
    ...draft(),
    kind: 'command',
    version: 3,
    path: '/prescriptions/' + id + '/execute',
    payload: { reason: 'synthetic', targetChecked: true, restrictionsChecked: true },
  }
  assert.equal(s.destination('RX_EXECUTION', id), '/pages/prescriptions/index?mode=execute&id=' + id)
  assert.equal(s.destination('RX_REVIEW', id), '')
  s.box.save(d)
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    assert.equal(path, '/farms/F/prescriptions/' + id)
    return ok({ worker: true, status: 'ACTIVE', rowVersion: 3, blocked: 'MEDICINE_CHANGED' })
  }
  await assert.rejects(f.transmit(d), /RX_INVALID/)
  assert.equal(s.box.list(f.owner())[0].state, 'conflict')
})
test('防疫补传拒绝错过时间窗和移交后的旧派发', async () => {
  const id = '11111111-1111-4111-8111-111111111111'
  const d = {
    ...draft(),
    kind: 'command',
    version: 3,
    path: '/prevention-targets/' + id + '/feedback',
    payload: { completed: 2, occurredAt: '2026-10-01T15:00:00Z' },
  }
  assert.equal(s.destination('PREVENTION', id), '/pages/prevention/index?mode=task&id=' + id)
  s.box.save(d)
  const t = {
    worker: true,
    status: 'ASSIGNED',
    ownerActive: true,
    rowVersion: 3,
    windowStart: '2026-10-01T10:00:00Z',
    windowEnd: '2026-10-01T15:00:00Z',
  }
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    if (path.endsWith('/command-receipts/k')) return { statusCode: 404, data: { code: 'NOT_FOUND' } }
    return ok(t)
  }
  await assert.rejects(f.transmit(d), /PREVENTION_CONFLICT/)
  t.worker = false
  await assert.rejects(f.transmit(d), /ACTION_FORBIDDEN/)
  assert.equal(data.size, 0)
})
test('防疫旧版草稿限当前执行人同栏只读核对，不补传也不转为临床补录', async () => {
  const d = {
    ...draft(),
    kind: 'command',
    version: 3,
    preventionPenId: 'p',
    path: '/prevention-targets/11111111-1111-4111-8111-111111111111/feedback',
    payload: { completed: 2, occurredAt: '2026-10-01T12:00:00Z' },
  }
  const t = {
    penId: 'p',
    worker: true,
    status: 'ASSIGNED',
    ownerActive: true,
    rowVersion: 5,
    windowStart: '2026-10-01T10:00:00Z',
    windowEnd: '2026-10-01T15:00:00Z',
  }
  s.box.save(d)
  route = (_, req) => {
    assert.equal(req.method, 'GET')
    return ok(t)
  }
  const record = await f.previewDraft(d)
  assert.equal(record.readOnly, true)
  assert.equal(record.lateVersion, undefined)
  assert.equal(record.payload.completed, 2)
  await assert.rejects(f.transmit(d), /PREVENTION_CONFLICT/)
  t.penId = 'other'
  await assert.rejects(f.previewDraft(d), /MOVED/)
  t.penId = 'p'
  t.worker = false
  await assert.rejects(f.previewDraft(d), /ACTION_FORBIDDEN/)
  s.box.discard(d)
})
const note = () => ({
  ...draft(),
  kind: 'command',
  version: 4,
  path: '/cases/11111111-1111-4111-8111-111111111111/notes',
  title: '病例 ABC',
  payload: { kind: 'FACT', body: 'privatetext' },
})
test('重新登录后列表无正文、对象或标题，核验通过才显示，离线不丢草稿', async () => {
  const n = note()
  s.box.save(n)
  actor.user.sessionId = 'new'
  await s.login({ login: 'worker', password: 'synthetic' })
  const [item] = f.draftList()
  assert.deepEqual(Object.keys(item).sort(), ['account', 'category', 'farm', 'key', 'saved', 'state'])
  route = () => {
    throw Error('offline')
  }
  await assert.rejects(f.previewDraft(item), /offline/)
  assert.equal(f.draftList().length, 1)
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    assert.equal(path, '/farms/F/cases/11111111-1111-4111-8111-111111111111')
    return ok({ rowVersion: 4, owner: true, phase: 'OPEN' })
  }
  assert.deepEqual(await f.previewDraft(item), { ...n, readOnly: false })
})
test('原会诊邀请被替换后，相同病例版本也不能预览或补传旧意见', async () => {
  const n = note()
  n.payload = { kind: 'OPINION', body: 'private', consultationId: 'original' }
  s.box.save(n)
  const [item] = f.draftList()
  const grant = { rowVersion: 4, owner: false, phase: 'OPEN', consultationId: 'original' }
  route = (_path, req) => {
    assert.equal(req.method, 'GET')
    return ok(grant)
  }
  assert.equal((await f.previewDraft(item)).consultationId, 'original')
  grant.consultationId = 'replacement'
  await assert.rejects(f.previewDraft(item), /ACTION_FORBIDDEN/)
  await assert.rejects(f.transmit(item), /ACTION_FORBIDDEN/)
  assert.equal(f.draftList().length, 0)
})
test('病例责任转交或版本变更后不能展示旧正文或提交', async () => {
  const n = note()
  s.box.save(n)
  const [item] = f.draftList()
  const c = { rowVersion: 5, owner: true, phase: 'OPEN' }
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    return ok(c)
  }
  await assert.rejects(f.previewDraft(item), /CHANGED/)
  c.owner = false
  await assert.rejects(f.previewDraft(item), /ACTION_FORBIDDEN/)
  await assert.rejects(f.transmit(item), /ACTION_FORBIDDEN/)
  assert.equal(data.size, 0)
})
test('切场后同编号也不能使用旧场的草稿或确认弹窗', async () => {
  const old = s.scope.value
  s.box.save(note())
  const [item] = f.draftList()
  await s.select('G')
  s.box.save(note())
  assert.throws(() => f.owner(old), /SCOPE_CHANGED/)
  await assert.rejects(f.transmit(item), /SCOPE_CHANGED/)
  await assert.rejects(f.previewDraft(item), /SCOPE_CHANGED/)
  assert.equal(data.size, 2)
})
test('旧方案不自动改为补录，显式补录仅在原执行人有权限时发送', async () => {
  const d = { ...note(), path: '/care-tasks/11111111-1111-4111-8111-111111111111/executions' }
  const obj = {
    id: '11111111-1111-4111-8111-111111111111',
    records: [{ id: '11111111-1111-4111-8111-111111111111', action: 'LATE' }],
    worker: true,
    rowVersion: 4,
    validPosition: false,
    planStatus: 'REPLACED',
    status: 'STARTED',
  }
  route = (path, req) => (req.method === 'GET' ? ok(obj) : ok('11111111-1111-4111-8111-111111111111'))
  s.box.save(d)
  assert.equal((await f.previewDraft(d)).readOnly, true)
  await assert.rejects(f.transmit(d), /CHANGED/)
  const late = { ...d, key: 'late', path: d.path.replace('executions', 'late-feedback') }
  s.box.save(late)
  assert.equal(await f.transmit(late), '11111111-1111-4111-8111-111111111111')
  obj.worker = false
  const moved = { ...late, key: 'moved' }
  s.box.save(moved)
  await assert.rejects(f.transmit(moved), /ACTION_FORBIDDEN/)
})
test('巡检改派后旧执行人不能恢复现场文字，未发送写请求', async () => {
  const id = '11111111-1111-4111-8111-111111111111'
  const d = {
    ...draft(),
    version: 1,
    path: '/inspection-tasks/' + id + '/submit',
    position: { batchId: 'b', penId: 'p', version: 1 },
  }
  s.box.save(d)
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    if (path.endsWith('/directory'))
      return ok({
        houses: [{ id: 'h' }],
        pens: [{ id: 'p', houseId: 'h' }],
        balances: [{ count: 4, batchId: 'b', penId: 'p', version: 1 }],
      })
    return ok([{ id, rowVersion: 1, login: 'other', status: 'STARTED' }])
  }
  await assert.rejects(f.previewDraft(d), /ACTION_FORBIDDEN/)
  await assert.rejects(f.transmit(d), /ACTION_FORBIDDEN/)
})
test('上传返回无效编号或登录页时不允许挂接附件', async () => {
  uni.chooseImage = async () => ({ tempFilePaths: ['sample.png'] })
  for (const data of ['<html>login</html>', '{}', '{"id":"bad"}']) {
    uni.uploadFile = async () => ({ statusCode: 200, data })
    await assert.rejects(s.upload(), /未收到有效附件编号/)
  }
})
function oldExecution() {
  const d = {
    ...note(),
    path: '/care-tasks/11111111-1111-4111-8111-111111111111/executions',
    payload: {
      completedItems: 'observed',
      result: 'record',
      actualTarget: 'A',
      occurredAt: '2026-01-01T00:00:00Z',
      attachmentIds: ['fixture'],
      complete: true,
    },
  }
  s.box.save(d)
  const task = {
    worker: true,
    rowVersion: 5,
    validPosition: true,
    planStatus: 'SUPERSEDED',
    status: 'PAUSED',
  }
  const responses = { receipt: { statusCode: 404, data: { code: 'NOT_FOUND' } }, task }
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    if (path.endsWith('/command-receipts/k')) return responses.receipt
    return ok(task)
  }
  return { d, responses }
}
test('补录仅在原回执明确不存在时允许，查询异常不覆盖原草稿', async () => {
  const { d, responses } = oldExecution()
  const preview = await f.previewDraft(d)
  for (const [receipt, error] of [
    [ok({ id: '11111111-1111-4111-8111-111111111111' }), /ALREADY_RECEIVED/],
    [ok({}), /INVALID_RECEIPT/],
    [{ statusCode: 404, data: {} }, /FAILED/],
    [{ statusCode: 503, data: {} }, /FAILED/],
  ]) {
    responses.receipt = receipt
    await assert.rejects(
      f.convertToLate(preview, () => true),
      error,
    )
    assert.deepEqual(s.box.list(f.owner()), [d])
  }
})
test('补录前复核执行人、页面和任务版本，重复确认仅生成一份新编号草稿', async () => {
  const { d, responses } = oldExecution()
  const preview = await f.previewDraft(d)
  await assert.rejects(
    f.convertToLate(preview, () => false),
    /CHANGED/,
  )
  responses.task.worker = false
  await assert.rejects(
    f.convertToLate(preview, () => true),
    /ACTION_FORBIDDEN/,
  )
  responses.task.worker = true
  responses.task.rowVersion++
  await assert.rejects(
    f.convertToLate(preview, () => true),
    /CHANGED/,
  )
  responses.task.rowVersion--
  const converted = await f.convertToLate(preview, () => true)
  await assert.rejects(
    f.convertToLate(preview, () => true),
    /CHANGED/,
  )
  await assert.rejects(f.transmit(d), /CHANGED/)
  s.box.discard(d)
  assert.deepEqual(s.box.list(f.owner()), [converted])
  assert.equal(converted.saved, d.saved)
  assert.notEqual(converted.lateKey, d.key)
  assert.equal(converted.version, 5)
  assert.deepEqual(converted.payload, { ...d.payload, complete: false })
  const key = converted.lateKey
  route = (path, req) => {
    if (req.method === 'GET') return ok(responses.task)
    assert.equal(req.header['Idempotency-Key'], key)
    assert.equal(req.header['If-Match'], '"5"')
    assert.equal(path, '/farms/F' + d.path.replace('executions', 'late-feedback'))
    throw Error('offline')
  }
  await assert.rejects(f.transmit(converted), /offline/)
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    if (path === '/farms/F/care-tasks/11111111-1111-4111-8111-111111111111')
      return ok({
        id: '11111111-1111-4111-8111-111111111111',
        records: [{ id: '11111111-1111-4111-8111-111111111111', action: 'LATE' }],
      })
    assert.equal(path, '/farms/F/command-receipts/' + key)
    return ok({ id: '11111111-1111-4111-8111-111111111111' })
  }
  await f.transmit(f.draftList()[0])
  assert.equal(data.size, 0)
})
test('处方补传时核对目标栏和存栏版本，即使处方版本未变化也不跨栏提交', async () => {
  const d = {
    ...note(),
    path: '/prescriptions/11111111-1111-4111-8111-111111111111/execute',
    prescriptionTarget: { penId: 'p', version: 2 },
  }
  s.box.save(d)
  const rx = { worker: true, status: 'ACTIVE', rowVersion: 4, targetPenId: 'other', locationVersion: 2 }
  route = (path, req) => {
    assert.equal(req.method, 'GET')
    if (path.endsWith('/command-receipts/k')) return { statusCode: 404, data: { code: 'NOT_FOUND' } }
    return ok(rx)
  }
  await assert.rejects(f.transmit(d), /MOVED/)
  rx.targetPenId = 'p'
  rx.locationVersion = 3
  await assert.rejects(f.transmit(d), /MOVED/)
  assert.equal(f.draftList()[0].state, 'conflict')
})
test('单一兽医可在服务区上报，不能代填巡检或补传区外草稿', async () => {
  actor.bindings = [{ role: 'VET', houseId: 'h' }]
  await s.refresh()
  assert.equal(s.worker.value, false)
  assert.equal(s.canReport.value, true)
  const id = '11111111-1111-4111-8111-111111111111'
  const d = {
    ...draft(),
    position: { batchId: 'b', penId: 'p', version: 1 },
    payload: { clientEventId: 'k', batchId: 'b', houseId: 'h', penId: 'p' },
  }
  let posts = 0
  route = (path, req) => {
    if (req.method === 'GET') {
      assert.equal(path, '/farms/F/directory')
      return ok({
        houses: [{ id: 'h' }],
        pens: [{ id: 'p', houseId: 'h' }],
        balances: [{ count: 1, batchId: 'b', penId: 'p', version: 1 }],
      })
    }
    posts++
    assert.equal(path, '/farms/F/incidents')
    return ok({ id, clientEventId: 'k', submissionKind: 'INCIDENT' })
  }
  s.box.save(d)
  assert.equal((await f.transmit(d)).id, id)
  const inspection = { ...d, path: '/inspection-tasks/' + id + '/submit', version: 1 }
  s.box.save(inspection)
  await assert.rejects(f.transmit(inspection), /ACTION_FORBIDDEN/)
  const outside = {
    ...d,
    position: { ...d.position, penId: 'p2' },
    payload: { ...d.payload, penId: 'p2' },
  }
  s.box.save(outside)
  await assert.rejects(f.transmit(outside), /MOVED/)
  assert.equal(posts, 1)
})
test('上报换图二次核对存栏，旧卡片不能提交新草稿', async () => {
  const expired = '11111111-1111-4111-8111-111111111111',
    next = '22222222-2222-4222-8222-222222222222'
  const d = { ...draft(), position: { batchId: 'b', penId: 'p', version: 1 } }
  d.payload.attachmentIds = [expired]
  s.box.save(d)
  let version = 1
  route = (path) =>
    path.endsWith('/directory')
      ? ok({
          houses: [{ id: 'h' }],
          pens: [{ id: 'p', houseId: 'h' }],
          balances: [{ count: 4, batchId: 'b', penId: 'p', version }],
        })
      : { statusCode: 410, data: { code: 'UPLOAD_EXPIRED', expiredFileId: expired } }
  await assert.rejects(f.transmit(d), /UPLOAD_EXPIRED/)
  const [old] = f.draftList()
  assert.equal(old.state, 'photoExpired')
  const preview = await f.previewDraft(old)
  version = 2
  await assert.rejects(f.replaceDraftPhoto(preview, next), /MOVED/)
  version = 1
  await f.replaceDraftPhoto(preview, next)
  await assert.rejects(f.transmit(old), /CHANGED/)
  const [current] = f.draftList()
  assert.ok(current.retryKey)
  assert.deepEqual((await f.previewDraft(current)).payload.attachmentIds, [next])
})
test('同一猪场离开原详情后丢弃迟到的图片预览', async (t) => {
  const id = '11111111-1111-4111-8111-111111111111'
  const pending = Promise.withResolvers()
  uni.downloadFile = () => pending.promise
  uni.previewImage = t.mock.fn()
  let current = true
  const result = s.photo(id, () => current)
  current = false
  pending.resolve({ statusCode: 200, tempFilePath: 'local' })
  await result
  assert.equal(uni.previewImage.mock.callCount(), 0)
  await s.photo(id, () => true)
  assert.equal(uni.previewImage.mock.callCount(), 1)
})

test('旧处方草稿先核对已收回执；未收旧草稿缺少实际库存不得重发', async () => {
  const id='11111111-1111-4111-8111-111111111111'
  const d={...note(),path:'/prescriptions/'+id+'/execute',prescriptionTarget:{penId:'p',version:2},state:'uncertain'}
  s.box.save(d)
  let received=false
  route=(path,req)=>{
    assert.equal(req.method,'GET')
    if(path.endsWith('/command-receipts/k')) return received ? ok({id}) : {statusCode:404,data:{code:'NOT_FOUND'}}
    assert.equal(path,'/farms/F/prescriptions/'+id)
    return ok({worker:true,status:'ACTIVE',rowVersion:4,targetPenId:'p',locationVersion:2})
  }
  const preview=await f.previewDraft(d);assert.equal(preview.stockReview,true);assert.equal(preview.readOnly,true)
  await assert.rejects(f.transmit(d),/STOCK_REQUIRED/)
  assert.equal(f.draftList()[0].state,'conflict')
  received=true;await f.transmit(d);assert.equal(f.draftList().length,0)
})
test('实际库存执行不重算原数量、批次版本或编号，断网后回执优先且不重复扣减', async()=>{
  const id='11111111-1111-4111-8111-111111111111'
  const consumptions=[{medicineRevisionId:'r',stockLotId:'l',quantity:'1.250',unit:'mL',lotVersion:7}]
  const d={...note(),path:'/prescriptions/'+id+'/execute',prescriptionTarget:{penId:'p',version:2},payload:{consumptions,reason:'synthetic'}}
  s.box.save(d);let posted=0,received=false
  route=(path,req)=>{
    if(path.endsWith('/command-receipts/k'))return received ? ok({id}) : {statusCode:404,data:{code:'NOT_FOUND'}}
    if(req.method==='GET')return ok({worker:true,status:'ACTIVE',rowVersion:4,targetPenId:'p',locationVersion:2})
    posted++;assert.equal(path,'/farms/F/prescriptions/'+id+'/execute')
    assert.deepEqual(JSON.parse(req.data),d.payload)
    assert.equal(req.header['Idempotency-Key'],'k')
    throw Error('offline')
  }
  await assert.rejects(f.transmit(d));assert.equal(f.draftList()[0].state,'uncertain')
  received=true;await f.transmit(d);assert.equal(posted,1);assert.equal(f.draftList().length,0)
})

test('personal profile uses own-account identity, If-Match, safe base64 and reloads latest cross-device version', async()=>{
 const p={accountId:'A',login:'worker',displayName:'old',realName:'',phone:'',email:null,emailVerifiedAt:null,bio:'',
  avatarData:'https://evil.invalid',rowVersion:1,updatedAt:null,emailVerificationEnabled:false}
 route=(path,req)=>{
  assert.equal(path,'/me/profile')
  if(req.method==='PUT') {assert.equal(req.header['If-Match'],'"1"');assert.equal(JSON.parse(req.data).displayName,'new');return ok({...p,displayName:'new',rowVersion:2})}
  return ok(p)
 }
 const current=await s.loadProfile();assert.equal(current.avatarData,null)
 await s.saveProfile({displayName:'new',realName:'',phone:'',email:'',bio:''},current)
 assert.equal(s.profile.value.rowVersion,2)
 p.rowVersion=3;p.displayName='web changed';await s.loadProfile();assert.equal(s.profile.value.displayName,'web changed')
 await s.select('G');assert.equal(s.profile.value,undefined)
})
test('actual avatar upload uses native picker, auth and version; rejected local files never upload',async()=>{
 const p={accountId:'A',login:'worker',displayName:'',realName:'',phone:'',email:null,emailVerifiedAt:null,bio:'',
 avatarData:null,rowVersion:1,updatedAt:null,emailVerificationEnabled:false}
 route=(path,req)=>{assert.equal(path,'/me/profile');return ok(p)}
 const current=await s.loadProfile();let uploads=0, type='svg'
 uni.chooseImage=async()=>({tempFilePaths:['wxfile://tmp_avatar.png'],tempFiles:[{size:100}]})
 uni.getImageInfo=async()=>({type,width:192,height:192})
 uni.uploadFile=async req=>{
  uploads++;assert.match(req.url,/\/me\/profile\/avatar$/);assert.equal(req.header.Authorization,'Bearer temporary')
  assert.equal(req.header['If-Match'],'"1"');assert.equal(req.name,'file')
  return {statusCode:200,data:JSON.stringify({...p,rowVersion:2,avatarData:'data:image/png;base64,iVBORw0KGgoAAA='})}
 }
 await assert.rejects(s.uploadProfileAvatar(current,()=>true),/PNG/)
 assert.equal(uploads,0);type='png';await s.uploadProfileAvatar(current,()=>true);assert.equal(uploads,1)
 assert.equal(s.profile.value.rowVersion,2)
})
