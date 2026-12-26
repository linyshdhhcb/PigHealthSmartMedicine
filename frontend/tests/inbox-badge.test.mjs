import assert from 'node:assert/strict'
import test from 'node:test'
import { setImmediate as flush } from 'node:timers/promises'
import { createPinia, setActivePinia } from 'pinia'
import { computed, effectScope } from 'vue'
import { useSession } from '../src/stores/session.ts'
import { useInboxBadge } from '../src/features/notifications/useInboxBadge.ts'

const zero = { pending: 0, unread: 0 }
const current = { pending: 2, unread: 4 }
const farm = {
  user: { id: 'owner', sessionId: 'S1', contextVersion: 1, spaceId: 'F', admin: false,
    expiresAt: new Date(Date.now() + 3600000).toISOString() },
  spaces: [{ id: 'F' }], bindings: [{ role: 'WORKER' }],
}
const personal = {
  user: { ...farm.user, contextVersion: 2, spaceId: null }, spaces: [], bindings: [],
}
const platform = {
  ...personal, user: { ...personal.user, admin: true, id: 'admin', sessionId: 'S2' },
}

async function harness(t, identity = farm) {
  const previous = globalThis.document
  globalThis.document = Object.assign(new EventTarget(), { hidden: false })
  t.mock.timers.enable({ apis: ['setTimeout'] })
  const requests = []
  let checks = 0
  const actor = { identity }
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/v1/me') {
      checks++
      return Response.json(actor.identity)
    }
    return new Promise((resolve, reject) => {
      requests.push({ path, headers: options.headers, fail: reject,
        send: (body, status = 200) => resolve(Response.json(body, { status })) })
    })
  })
  const session = useSession(setActivePinia(createPinia()))
  await session.restore()
  const scope = effectScope()
  const badge = scope.run(() => useInboxBadge(session,
    computed(() => session.me ? JSON.stringify(session.me) : '')))
  t.after(() => {
    scope.stop()
    session.$dispose()
    if (previous) globalThis.document = previous
    else delete globalThis.document
  })
  function hide(hidden) {
    document.hidden = hidden
    document.dispatchEvent(new Event('visibilitychange'))
  }
  return { session, requests, actor, hide, checks: () => checks, scope, ...badge }
}

test('a slow read never overlaps a poll, multiple changes require just one follow-up', async t => {
  const { counts, requests, updateBadge } = await harness(t)
  assert.equal(requests[0].path, '/api/v1/farms/F/inbox-counts')
  t.mock.timers.tick(95000)
  assert.equal(requests.length, 1)
  updateBadge()
  updateBadge()
  assert.equal(requests.length, 1)
  requests[0].send({ pending: 8, unread: 7 })
  await flush()
  assert.deepEqual(counts.value, zero)
  assert.equal(requests.length, 2)
  requests[1].send(current)
  await flush()
  assert.deepEqual(counts.value, current)
  t.mock.timers.tick(29999)
  assert.equal(requests.length, 2)
  t.mock.timers.tick(1)
  assert.equal(requests.length, 3)
})

test('hidden, busy and disposed workspaces do not poll or install stale counts', async t => {
  const { session, counts, requests, hide, scope, updateBadge } = await harness(t)
  requests[0].send(current)
  await flush()
  hide(true)
  updateBadge()
  t.mock.timers.tick(90000)
  assert.equal(requests.length, 1)
  session.busy = true
  hide(false)
  await flush()
  assert.equal(requests.length, 1)
  session.busy = false
  await flush()
  assert.equal(requests.length, 2)
  scope.stop()
  requests[1].send(zero)
  hide(false)
  await flush()
  t.mock.timers.tick(90000)
  assert.deepEqual(counts.value, current)
  assert.equal(requests.length, 2)
})

test('late farm and account responses cannot clear a new user with the same context version', async t => {
  const { session, counts, requests, actor, checks } = await harness(t)
  actor.identity = personal
  await session.restore()
  await flush()
  assert.equal(requests[1].path, '/api/v1/me/inbox-counts')
  actor.identity = platform
  await session.restore()
  await flush()
  assert.equal(requests[2].path, '/api/v1/platform/inbox-counts')
  assert.equal(requests[2].headers['X-Web-Session-Id'], 'S2')
  requests[2].send(current)
  requests[0].send({ code: 'NOT_FOUND' }, 404)
  requests[1].send({ pending: 10, unread: 12 })
  await flush()
  assert.deepEqual(counts.value, current)
  assert.equal(checks(), 3)
  assert.equal(requests.length, 3)
})

test('network failures, malformed counts and 5xx keep the last value and never refresh identity', async t => {
  const { session, counts, requests, checks } = await harness(t)
  session.saveDraft('local', 'draft')
  requests[0].send(current)
  await flush()
  for (const respond of [
    request => request.fail(new TypeError('offline')),
    request => request.send({ pending: -1, unread: '2' }),
    request => request.send({ code: 'FAILED' }, 503),
  ]) {
    t.mock.timers.tick(30000)
    respond(requests.at(-1))
    await flush()
    assert.deepEqual(counts.value, current)
    assert.equal(checks(), 1)
    assert.equal(session.draft('local'), 'draft')
    assert.equal(session.restoreState, 'ready')
  }
  assert.equal(requests.length, 4)
})

for (const [identity, status, code] of [
  [farm, 404, 'NOT_FOUND'],
  [platform, 403, 'ACTION_FORBIDDEN'],
  [farm, 409, 'CONTEXT_CHANGED'],
]) {
  test(code + ' checks identity once and clears the former scope before counting again', async t => {
    const { counts, actor, requests, checks } = await harness(t, identity)
    requests[0].send(current)
    await flush()
    actor.identity = personal
    t.mock.timers.tick(30000)
    requests[1].send({ code }, status)
    await flush()
    assert.equal(checks(), 2)
    assert.deepEqual(counts.value, zero)
    assert.equal(requests.length, 3)
    assert.equal(requests[2].path, '/api/v1/me/inbox-counts')
  })
}

test('expired sessions return to login and cancel further counting', async t => {
  const { session, counts, requests, checks } = await harness(t)
  requests[0].send(current)
  await flush()
  t.mock.timers.tick(30000)
  requests[1].send({ code: 'SESSION_EXPIRED' }, 401)
  await flush()
  t.mock.timers.tick(90000)
  assert.equal(session.me, undefined)
  assert.deepEqual(counts.value, zero)
  assert.equal(checks(), 1)
  assert.equal(requests.length, 2)
})

test('denied counts with unchanged identity do not trigger an immediate retry loop', async t => {
  const { requests, checks, session } = await harness(t)
  requests[0].send({ code: 'NOT_FOUND' }, 404)
  await flush()
  assert.equal(session.restoreState, 'ready')
  assert.equal(checks(), 2)
  assert.equal(requests.length, 1)
  t.mock.timers.tick(30000)
  assert.equal(requests.length, 2)
  requests[1].send(current)
  await flush()
  assert.equal(checks(), 2)
})
