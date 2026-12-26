import test from 'node:test'
import assert from 'node:assert/strict'
import { createPinia, setActivePinia } from 'pinia'
import { useSession } from '../src/stores/session.ts'

const legacyKey = 'muzhi.web.session.v1'
const identity = { user: { id:'account-1', login:'demo', sessionId:'session-1', spaceId:'farm-1',
  contextVersion:7, admin:false, expiresAt:new Date(Date.now()+3600000).toISOString() },
  spaces:[{id:'farm-1'}], bindings:[{role:'FARM_MANAGER'}] }
const other = {...identity, user:{...identity.user, sessionId:'session-2', id:'account-2', login:'other'}}
const fresh = () => useSession(setActivePinia(createPinia()))
const metadata = id => ({sessionId:id.user.sessionId, expiresAt:id.user.expiresAt})
const response = (body,status=200) => Response.json(body,{status})
const noContent = () => new Response(null,{status:204})
let data
function reset() {
  data = new Map([[legacyKey,'old-token']])
  Object.defineProperty(globalThis,'sessionStorage',{configurable:true,value:{
    removeItem:k=>data.delete(k),
    getItem(){throw new Error('must not read legacy credentials')},
    setItem(){throw new Error('must not persist credentials')}
  }})
}
function check(req,expected) {
  assert.equal(req.credentials,'same-origin')
  assert.equal(req.headers['X-PigHealth-Web'],'1')
  assert.equal(req.headers.Authorization,undefined)
  assert.equal(req.headers['X-Web-Session-Id'],expected)
}
test('browser-wide cookie restores a new tab and reload from actual identity',async()=>{
  reset()
  let active
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/auth/web-sessions')){check(req,undefined);active=identity;return response(metadata(identity),201)}
    assert.equal(path,'/api/v1/me')
    check(req,req.headers['X-Web-Session-Id'])
    return active?response(active):response({code:'SESSION_EXPIRED'},401)
  }
  const first=fresh()
  assert.equal(data.has(legacyKey),false)
  await first.restore();assert.equal(first.me,undefined)
  await first.login('demo','not-stored')
  assert.equal(first.me.user.sessionId,'session-1')
  const tab=fresh();assert.equal(tab.me,undefined);await tab.restore()
  assert.equal(tab.restoreState,'ready');assert.equal(tab.me.user.sessionId,'session-1')
  assert.equal(tab.manager,true);assert.equal(tab.me.user.contextVersion,7)
  assert.equal(data.size,0)
})
test('server revoked or expired cookie returns login, never restores cached identity',async()=>{
  reset()
  globalThis.fetch=async(path,req)=>{check(req,undefined);return response({code:'SESSION_EXPIRED'},401)}
  const s=fresh();await s.restore()
  assert.equal(s.restoreState,'ready');assert.equal(s.me,undefined);assert.equal(data.size,0)
})
test('network/server faults offer retry without exposing permissions',async()=>{
  reset()
  const s=fresh()
  globalThis.fetch=async()=>{throw new TypeError('offline')}
  await s.restore();assert.equal(s.restoreState,'retry');assert.equal(s.me,undefined)
  globalThis.fetch=async()=>response({code:'FAILED'},503)
  await s.restore();assert.equal(s.restoreState,'retry')
  globalThis.fetch=async()=>response({})
  await s.restore();assert.equal(s.restoreState,'retry');assert.equal(s.me,undefined)
  globalThis.fetch=async()=>response(identity)
  await s.restore();assert.equal(s.restoreState,'ready');assert.equal(s.me.user.login,'demo')
})
test('late response from old account cannot clear or repopulate newly logged-in tab',async()=>{
  reset()
  let active=identity,finish,finishOk
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/old'))return new Promise(resolve=>{finish=resolve})
    if(path.endsWith('/old-success'))return new Promise(resolve=>{finishOk=resolve})
    if(path.endsWith('/auth/web-sessions/current')){check(req,'session-1');active=undefined;return noContent()}
    if(path.endsWith('/auth/web-sessions')){active=other;return response(metadata(other),201)}
    return active?response(active):response({code:'SESSION_EXPIRED'},401)
  }
  const s=fresh();await s.restore()
  const old=s.api('/old').catch(e=>e.code);const oldOk=s.api('/old-success').catch(e=>e.code)
  await s.logout();await s.login('other','not-stored')
  finish(response({code:'SESSION_EXPIRED'},401));finishOk(response({secret:'old data'}))
  assert.equal(await old,'SESSION_CHANGED');assert.equal(await oldOk,'SESSION_CHANGED')
  assert.equal(s.me.user.login,'other')
})
test('business requests bind session and context, stale context revalidates without replay',async()=>{
  reset()
  let current=identity,writes=0
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/me'))return response(current)
    check(req,'session-1');assert.equal(req.headers['X-Context-Version'],'7')
    writes++;current={...identity,user:{...identity.user,contextVersion:8,spaceId:null}}
    return response({code:'CONTEXT_CHANGED'},409)
  }
  const s=fresh();await s.restore()
  await assert.rejects(s.api('/write','POST',{x:1}),e=>e.code==='CONTEXT_CHANGED')
  await s.restore()
  assert.equal(writes,1);assert.equal(s.me.user.contextVersion,8);assert.equal(s.me.user.spaceId,null)
})
test('failed logout never claims session revoked; retry performs actual deletion',async()=>{
  reset();let active=identity,offline=true,deletes=0
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/auth/web-sessions/current')){
      check(req,'session-1');deletes++
      if(offline)throw new TypeError('offline')
      active=undefined;return noContent()
    }
    return active?response(active):response({code:'SESSION_EXPIRED'},401)
  }
  const s=fresh();await s.restore()
  await assert.rejects(s.logout(),TypeError)
  assert.equal(s.restoreState,'retry');assert.equal(s.me.user.sessionId,'session-1')
  offline=false;await s.logout()
  assert.equal(deletes,2);assert.equal(s.me,undefined);assert.equal(s.restoreState,'ready')
  await fresh().restore()
})
test('stale logout must not clear a different cookie login',async()=>{
  reset();let active=identity
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/auth/web-sessions/current')){
      check(req,'session-1');return response({code:'SESSION_CHANGED'},409)
    }
    return response(active)
  }
  const s=fresh();await s.restore();active=other
  await assert.rejects(s.logout(),e=>e.code==='SESSION_CHANGED')
  await s.restore()
  assert.equal(s.me.user.sessionId,'session-2')
})
test('unavailable storage does not prevent cookie login',async()=>{
  reset()
  Object.defineProperty(globalThis,'sessionStorage',{configurable:true,get(){throw new Error('storage disabled')}})
  let active
  globalThis.fetch=async(path)=>{
    if(path.endsWith('/auth/web-sessions')){active=identity;return response(metadata(identity),201)}
    return active?response(active):response({code:'SESSION_EXPIRED'},401)
  }
  const s=fresh();await s.restore();await s.login('demo','not-stored')
  assert.equal(s.me.user.login,'demo')
})

test('binary preview uses authenticated context and never parses PDF/Markdown as JSON',async()=>{
  reset();const s=fresh()
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/me'))return response(identity)
    check(req,'session-1')
    assert.equal(req.headers['X-Context-Version'],'7')
    assert.equal(req.cache,'no-store')
    return new Response('%PDF-1.7',{headers:{'Content-Type':'application/pdf'}})
  }
  await s.restore()
  const blob=await s.apiBlob('/farm/original')
  assert.equal(blob.type,'application/pdf')
  assert.equal(await blob.text(),'%PDF-1.7')
  globalThis.fetch=async()=>response({code:'FORBIDDEN'},403)
  await assert.rejects(s.apiBlob('/farm/unauthorized'),e=>e.status===403)
})
test('attachment abort and stale identity discard late privileged bytes',async()=>{
  reset();const s=fresh();let active=identity,finish,signal
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/me'))return response(active)
    if(path.endsWith('/me/context')){
      active={...identity,user:{...identity.user,contextVersion:8,spaceId:null}}
      return response(active)
    }
    signal=req.signal
    return new Promise(resolve=>{finish=resolve})
  }
  await s.restore()
  const controller=new AbortController()
  const cancel=s.apiBlob('/file',controller.signal)
  controller.abort();assert.equal(signal.aborted,true)
  finish(new Response('late',{headers:{'Content-Type':'application/octet-stream'}}))
  await assert.rejects(cancel,e=>e.name==='AbortError')
  const old=s.apiBlob('/file')
  await s.select(null);assert.equal(signal.aborted,true)
  finish(new Response('old secret',{headers:{'Content-Type':'application/octet-stream'}}))
  await assert.rejects(old,e=>e.code==='SESSION_CHANGED')
})

test('encoded preview reconstructs exact original bytes and rejects digest mismatch',async()=>{
  reset();const s=fresh();const bytes=new Uint8Array([37,80,68,70,45,255,0,1])
  const hash=new Uint8Array(await crypto.subtle.digest('SHA-256',bytes))
  const sha256=Array.from(hash,n=>n.toString(16).padStart(2,'0')).join('')
  let actual=sha256
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/me'))return response(identity)
    check(req,'session-1')
    return response({contentType:'application/pdf',sha256:actual,data:Buffer.from(bytes).toString('base64')})
  }
  await s.restore()
  const blob=await s.apiBlob('/file?preview=true&encoding=base64',undefined,'preview')
  assert.equal(blob.type,'application/pdf')
  assert.deepEqual(new Uint8Array(await blob.arrayBuffer()),bytes)
  actual='0'.repeat(64)
  await assert.rejects(s.apiBlob('/file',undefined,'preview'),/原件摘要校验失败/)
})

test('new stock threshold version zero is sent as explicit If-Match and preserves idempotency key',async()=>{
  reset();let writes=0
  globalThis.fetch=async(path,req)=>{
    if(path.endsWith('/me'))return response(identity)
    check(req,'session-1')
    assert.equal(req.method,'PUT')
    assert.equal(req.headers['If-Match'],'"0"')
    assert.equal(req.headers['Idempotency-Key'],'12345678-1234-4234-8234-123456789abc')
    writes++;return response({version:1})
  }
  const s=fresh();await s.restore()
  assert.equal((await s.api('/farms/farm-1/medicine-stock/thresholds','PUT',{minimumBalance:'0.000'},0,'12345678-1234-4234-8234-123456789abc')).version,1)
  assert.equal(writes,1)
})

for (const phase of ['anonymous', 'revalidating', 'retry', 'logging out']) {
  test('business requests never leave the tab while ' + phase, async () => {
    reset()
    const s = fresh()
    const pending = Promise.withResolvers()
    const requests = []
    let attempts = 0, publicRequests = 0
    globalThis.fetch = async (path, req) => {
      if (path === '/api/v1/me') {
        attempts++
        if (attempts === 1) return phase === 'anonymous' ? response({}, 401) : response(identity)
        if (attempts === 2 && phase === 'retry') return response({}, 503)
        if (attempts === 2 && phase === 'revalidating') return pending.promise
      }
      if (path === '/api/v1/auth/web-sessions/current') return pending.promise
      if (path === '/api/v1/auth/password-resets' && req.method === 'POST') {
        publicRequests++
        return noContent()
      }
      requests.push(req.method)
      return noContent()
    }
    await s.restore()
    let completion
    if (phase === 'revalidating') completion = s.restore()
    if (phase === 'retry') await s.restore()
    if (phase === 'logging out') completion = s.logout()
    if (phase === 'anonymous') {
      await s.api('/auth/password-resets', 'POST', {})
      assert.equal(publicRequests, 1)
    }
    const calls = ['POST', 'PUT', 'DELETE'].map(method => s.api('/write', method, {}))
    calls.push(s.refresh(), s.apiBlob('/file'), s.events('/events', new AbortController().signal, () => assert.fail()))
    if (phase !== 'revalidating') calls.push(s.api('/read'))
    const results = await Promise.allSettled(calls)
    pending.resolve(phase === 'logging out' ? noContent() : response(identity))
    await completion
    assert.deepEqual(requests, [])
    assert.ok(results.every(result => result.status === 'rejected' && result.reason.code === 'SESSION_CHANGED'))
  })
}

test('foreground reads wait for verification and only continue in the same scope', async () => {
  for (const next of [identity, other, {...identity, user:{...identity.user,contextVersion:8}}, {...identity, bindings:[]}]) {
    reset()
    const s = fresh()
    const pending = Promise.withResolvers()
    let reads = 0
    globalThis.fetch = async () => response(identity)
    await s.restore()
    globalThis.fetch = async (path, req) => {
      if (path.endsWith('/me')) return pending.promise
      check(req, identity.user.sessionId)
      reads++
      return response({ok:true})
    }
    const restoring = s.restore()
    const read = s.api('/read')
    assert.equal(reads, 0)
    pending.resolve(response(next))
    await restoring
    if (next === identity) assert.deepEqual(await read, {ok:true})
    else await assert.rejects(read, e => e.code === 'SESSION_CHANGED')
    assert.equal(reads, next === identity ? 1 : 0)
  }
})

test('a verified stream keeps its session and context and stops on revalidation', async () => {
  reset()
  const s = fresh()
  const received = []
  let next = identity
  globalThis.fetch = async (path, req) => {
    if (path.endsWith('/me')) return response(next)
    check(req, identity.user.sessionId)
    assert.equal(req.headers['X-Context-Version'], '7')
    assert.equal(req.headers.Accept, 'text/event-stream')
    return new Response('event: delta\ndata: {"text":"first"}\n\nevent: delta\ndata: {"text":"later"}\n\n')
  }
  await s.restore()
  await s.events('/events', new AbortController().signal, (event, data) => {
    received.push([event, data.text])
    next = other
    void s.restore()
  })
  await s.restore()
  assert.equal(s.me.user.id, other.user.id)
  assert.deepEqual(received, [['delta', 'first']])
})

test('streaming questions use the authenticated POST channel across fragmented UTF-8 events', async () => {
  reset()
  const s = fresh()
  const post = { body: { question: '合成问题', requestId: 'one' }, key: 'one' }
  const received = []
  globalThis.fetch = async (path, req) => {
    if (path.endsWith('/me')) return response(identity)
    assert.equal(path, '/api/v1/me/portal-conversations/stream')
    check(req, identity.user.sessionId)
    assert.equal(req.method, 'POST')
    assert.equal(req.cache, 'no-store')
    assert.equal(req.headers['X-Context-Version'], '7')
    assert.equal(req.headers.Accept, 'text/event-stream, application/json')
    assert.equal(req.headers['Content-Type'], 'application/json')
    assert.equal(req.headers['Idempotency-Key'], post.key)
    assert.deepEqual(JSON.parse(req.body), post.body)
    const bytes = new TextEncoder().encode(
      ': ready\r\n\r\nevent:delta\r\ndata:{"text":"引用"}\r\n\r\nevent:completed\ndata:{"id":"ok"}\n\n')
    return new Response(new ReadableStream({
      start(controller) {
        for (const byte of bytes) controller.enqueue(Uint8Array.of(byte))
        controller.close()
      }
    }), {headers:{'Content-Type':'text/event-stream;charset=UTF-8'}})
  }
  await s.restore()
  await s.events('/me/portal-conversations/stream', new AbortController().signal,
    (event, data) => received.push([event, data]), post)
  assert.deepEqual(received, [['delta', {text:'引用'}], ['completed', {id:'ok'}]])
  assert.equal(data.size, 0)
})

test('a cancelled or replaced account cannot receive subsequent POST stream events', async () => {
  for (const changeAccount of [true, false]) {
    reset()
    const s = fresh()
    const received = [], control = new AbortController()
    let next = identity
    globalThis.fetch = async (path) => {
      if (path.endsWith('/me')) return response(next)
      return new Response('event:delta\ndata:{"text":"first"}\n\nevent:completed\ndata:{"text":"later"}\n\n',
        {headers:{'Content-Type':'text/event-stream'}})
    }
    await s.restore()
    await s.events('/me/portal-conversations/stream', control.signal, (event, value) => {
      received.push([event, value.text])
      if (changeAccount) { next = other; void s.restore() }
      else control.abort()
    }, { body: {}, key: 'test' })
    await s.restore()
    assert.deepEqual(received, [['delta', 'first']])
    assert.equal(s.me.user.id, next.user.id)
  }
})

test('POST stream preflight handles version conflicts without retry and clears an expired identity', async () => {
  reset()
  const s = fresh()
  let reads = 0, writes = 0
  globalThis.fetch = async (path) => {
    if (path.endsWith('/me')) { reads++; return response(identity) }
    return ++writes === 1 ? response({code:'VERSION_CONFLICT'},409) : response({code:'SESSION_EXPIRED'},401)
  }
  await s.restore()
  const request = () => s.events('/me/portal-conversations/stream', new AbortController().signal,
    () => assert.fail(), { body: {}, key: 'test' })
  await assert.rejects(request(), e => e.code === 'VERSION_CONFLICT')
  assert.equal(reads, 1)
  assert.equal(writes, 1)
  await assert.rejects(request())
  assert.equal(s.me, undefined)
  assert.equal(writes, 2)
})

test('incomplete identities never supply a fallback account or context for writes', async () => {
  reset()
  const s = fresh()
  for (const fields of [
    { id: undefined }, { id: ' ' }, { id: 1 }, { sessionId: [] }, { admin: 'false' },
    { contextVersion: undefined }, { contextVersion: 0 }, { contextVersion: 1.5 },
  ]) {
    globalThis.fetch = async () => response({...identity, user:{...identity.user, ...fields}})
    await s.restore()
    assert.equal(s.restoreState, 'retry')
    assert.equal(s.me, undefined)
  }
})

test('malformed JSON never reaches the user and a 401 still clears local state', async () => {
  reset()
  const s = fresh()
  globalThis.fetch = async () => response(identity)
  await s.restore()
  s.saveDraft('sample', 'draft')
  for (const status of [200, 401]) {
    globalThis.fetch = async () => new Response('truncated', {status, headers:{'Content-Type':'application/json'}})
    await assert.rejects(s.api('/read'), e => e.status === (status === 200 ? 502 : status) && !e.message.includes('truncated'))
  }
  assert.equal(s.me, undefined)
  assert.equal(s.draft('sample'), undefined)
})

test('only verified own-account profile versions and bounded PNG avatars reach the UI', async () => {
  reset()
  const s = fresh()
  const png = 'data:image/png;base64,iVBORw0KGgoAAA='
  const current = {accountId: identity.user.id, rowVersion: 3, avatarData: png}
  let profile = current
  globalThis.fetch = async path => response(path.endsWith('/me') ? identity : profile)
  await s.restore()
  assert.equal((await s.loadProfile()).avatarData, png)
  for (const bad of [{accountId: other.user.id}, {rowVersion: 0}, {rowVersion: 1.5}]) {
    profile = {...current, ...bad}
    await assert.rejects(s.loadProfile(), e => e.code === 'SESSION_CHANGED')
    assert.deepEqual(s.profile, current)
  }
  profile = {...current, rowVersion: 2, avatarData: null}
  assert.deepEqual(await s.loadProfile(), current)
  for (const avatarData of ['https://example.invalid/avatar.png', 'data:image/svg+xml;base64,aQ==',
    'data:image/png;base64,invalid', 'data:image/png;base64,iVBORw0KGgo' + 'A'.repeat(350000)]) {
    profile = {...current, rowVersion: 4, avatarData}
    assert.equal((await s.loadProfile()).avatarData, null)
    assert.equal(s.profile.avatarData, null)
  }
})
