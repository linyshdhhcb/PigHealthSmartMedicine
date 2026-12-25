import test from 'node:test'
import assert from 'node:assert/strict'
import { createPinia, setActivePinia } from 'pinia'
import { useSession } from '../src/workspace/session.ts'

const key = 'muzhi.web.session.v1'
const token = 'A'.repeat(43)
const identity = { user: { login: 'demo', sessionId: 'session-1', spaceId: 'farm-1', contextVersion: 7, admin: false }, spaces: [{ id: 'farm-1' }], bindings: [{ role: 'FARM_MANAGER' }] }
const fresh = () => useSession(setActivePinia(createPinia()))
const credential = () => ({ accessToken: token, expiresAt: new Date(Date.now() + 3_600_000).toISOString() })
const response = (body, status = 200) => Response.json(body, { status })
let data
function reset() {
  data = new Map()
  Object.defineProperty(globalThis, 'sessionStorage', {
    configurable: true, value: {
      getItem: k => data.get(k) ?? null,
      setItem: (k, v) => data.set(k, v),
      removeItem: k => data.delete(k),
    },
  })
}
test('reload validates the same session and restores current server context', async () => {
  reset()
  globalThis.fetch = async (path, req) => {
    if (path.endsWith('/auth/sessions')) return response(credential(), 201)
    assert.equal(path, '/api/v1/me')
    assert.equal(req.headers.Authorization, 'Bearer ' + token)
    return response(identity)
  }
  const first = fresh()
  await first.restore()
  await first.login('demo', 'not-stored')
  assert.deepEqual(Object.keys(JSON.parse(data.get(key))).sort(), ['accessToken', 'expiresAt'])
  const reloaded = fresh()
  assert.equal(reloaded.me, undefined)
  await reloaded.restore()
  assert.equal(reloaded.restoreState, 'ready')
  assert.equal(reloaded.me.user.sessionId, 'session-1')
  assert.equal(reloaded.me.user.contextVersion, 7)
  assert.equal(reloaded.manager, true)
  reloaded.clear()
  assert.equal(data.has(key), false)
  await fresh().restore()
})
test('revoked or expired server session clears stored token on 401', async () => {
  reset()
  data.set(key, JSON.stringify(credential()))
  globalThis.fetch = async () => response({ code: 'SESSION_EXPIRED' }, 401)
  const store = fresh()
  await store.restore()
  assert.equal(store.restoreState, 'ready')
  assert.equal(store.me, undefined)
  assert.equal(data.has(key), false)
})
test('local expiry and corrupt data never trigger authenticated requests', async () => {
  reset()
  let requests = 0
  globalThis.fetch = async () => { requests++; throw new Error('unexpected') }
  for (const invalid of ['not-json', JSON.stringify({ ...credential(), expiresAt: '2000-01-01T00:00:00Z' })]) {
    data.set(key, invalid)
    const store = fresh()
    await store.restore()
    assert.equal(store.restoreState, 'ready')
    assert.equal(data.has(key), false)
  }
  assert.equal(requests, 0)
})
test('network and server outages retain credential without showing unverified identity', async () => {
  reset()
  data.set(key, JSON.stringify(credential()))
  const store = fresh()
  globalThis.fetch = async () => { throw new TypeError('offline') }
  await store.restore()
  assert.equal(store.restoreState, 'retry')
  assert.equal(store.me, undefined)
  assert.equal(data.has(key), true)
  globalThis.fetch = async () => response({ code: 'FAILED' }, 503)
  await store.restore()
  assert.equal(store.restoreState, 'retry')
  assert.equal(data.has(key), true)
  globalThis.fetch = async () => response({})
  await store.restore()
  assert.equal(store.restoreState, 'retry')
  assert.equal(store.me, undefined)
  globalThis.fetch = async () => response(identity)
  await store.restore()
  assert.equal(store.restoreState, 'ready')
  assert.equal(store.me.user.login, 'demo')
})
test('late unauthorized response from previous session does not remove new login', async () => {
  reset()
  const next = 'B'.repeat(43)
  let finish
  globalThis.fetch = async (path, req) => {
    if (path.endsWith('/auth/sessions')) return response({ ...credential(), accessToken: next }, 201)
    if (path.endsWith('/old')) return new Promise(resolve => { finish = resolve })
    return response(identity)
  }
  data.set(key, JSON.stringify(credential()))
  const store = fresh()
  await store.restore()
  const old = store.api('/old').catch(e => e.status)
  store.clear()
  await store.login('demo', 'not-stored')
  finish(response({ code: 'SESSION_EXPIRED' }, 401))
  assert.equal(await old, 401)
  assert.equal(store.me.user.login, 'demo')
  assert.equal(JSON.parse(data.get(key)).accessToken, next)
})

test('blocked browser storage does not prevent manual login', async () => {
  reset()
  Object.defineProperty(globalThis, 'sessionStorage', {
    configurable: true,
    get() { throw new Error('storage disabled') },
  })
  globalThis.fetch = async path => path.endsWith('/auth/sessions') ? response(credential(), 201) : response(identity)
  const store = fresh()
  await store.restore()
  assert.equal(store.restoreState, 'ready')
  await store.login('demo', 'not-stored')
  assert.equal(store.me.user.login, 'demo')
  store.clear()
})
