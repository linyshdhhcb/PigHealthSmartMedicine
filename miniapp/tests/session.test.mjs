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
    if (req.method === 'GET') return ok({ rowVersion: 4 })
    assert.equal(path, '/farms/F' + d.path)
    assert.equal(req.header['If-Match'], '"4"')
    assert.equal(req.header['X-Context-Version'], '2')
    assert.equal(req.header['Idempotency-Key'], 'k')
    assert.deepEqual(JSON.parse(req.data), d.payload)
    return ok('receipt')
  }
  assert.equal(await f.transmit(d), 'receipt')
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
  const result = s.photo(id)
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
    if (path.endsWith('/command-receipts/k')) return { statusCode: 404, data: {} }
    return ok(t)
  }
  await assert.rejects(f.transmit(d), /PREVENTION_CONFLICT/)
  t.worker = false
  await assert.rejects(f.transmit(d), /ACTION_FORBIDDEN/)
  assert.equal(data.size, 0)
})
