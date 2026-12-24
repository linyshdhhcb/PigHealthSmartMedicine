// Invoked by MobileReplayIT with ephemeral fixture data over stdin.
import { createServer } from 'vite'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { randomUUID } from 'node:crypto'
const fixture = JSON.parse(readFileSync(0, 'utf8'))
assert.ok(Number.isInteger(fixture.port))
const origin = 'http://127.0.0.1:' + fixture.port
const vite = await createServer({
  configFile: false,
  envFile: false,
  logLevel: 'silent',
  define: { 'import.meta.env.VITE_API_ORIGIN': JSON.stringify(origin) },
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true },
})
let phase = 'setup'
try {
  const s = await vite.ssrLoadModule('/src/core/session.ts')
  const f = await vite.ssrLoadModule('/src/core/field.ts')
  const photo = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=',
    'base64',
  )
  let previewed = false
  const data = new Map()
  let writes = 0,
    receipts = 0
  globalThis.uni = {
    getStorageSync: (k) => data.get(k),
    setStorageSync: (k, v) => data.set(k, v),
    removeStorageSync: (k) => data.delete(k),
    getStorageInfoSync: () => ({ keys: [...data.keys()] }),
    login: async () => ({ code: fixture.code }),
    chooseImage: async () => ({ tempFilePaths: ['fixture.png'] }),
    uploadFile: async ({ url, name, header, filePath }) => {
      assert.equal(new URL(url).origin, origin)
      const body = new FormData()
      body.append(name, new Blob([photo], { type: 'image/png' }), filePath)
      const response = await fetch(url, {
        method: 'POST',
        headers: header,
        body,
        redirect: 'error',
        signal: AbortSignal.timeout(8000),
      })
      return { statusCode: response.status, data: await response.text() }
    },
    downloadFile: async ({ url, header }) => {
      assert.equal(new URL(url).origin, origin)
      const response = await fetch(url, {
        headers: header,
        redirect: 'error',
        signal: AbortSignal.timeout(8000),
      })
      assert.deepEqual(Buffer.from(await response.arrayBuffer()), photo)
      return { statusCode: response.status, tempFilePath: 'verified.png' }
    },
    previewImage: async ({ urls }) => {
      assert.deepEqual(urls, ['verified.png'])
      previewed = true
    },
    request: async ({ url, method, header, data }) => {
      assert.equal(new URL(url).origin, origin)
      const response = await fetch(url, {
        method,
        headers: header,
        body: data,
        redirect: 'error',
        signal: AbortSignal.timeout(6000),
      })
      const body = await response.text()
      const result = body ? JSON.parse(body) : null
      if (method === 'POST' && url.includes('/incidents') && response.ok) {
        writes++
        throw Error('response dropped')
      }
      if (method === 'GET' && /\/(submissions|command-receipts)\//.test(url)) receipts++
      return { statusCode: response.status, data: result }
    },
  }
  phase = 'bind'
  await s.login({ login: fixture.login, password: fixture.password })
  await s.select(fixture.farm)
  phase = 'directory'
  const [p] = await f.positions()
  phase = 'photo upload'
  const attachment = await s.upload()
  const event = randomUUID(),
    command = randomUUID()
  const draft = {
    ...f.owner(),
    title: 'synthetic',
    saved: Date.now(),
    state: 'draft',
    kind: 'health',
    key: event,
    path: '/incidents',
    position: { batchId: p.batchId, penId: p.penId, version: p.version },
    payload: {
      clientEventId: event,
      batchId: p.batchId,
      penId: p.penId,
      houseId: p.houseId,
      description: 'mobile replay',
      priority: 'HIGH',
      countUnknown: true,
      occurredAt: new Date().toISOString(),
      attachmentIds: [attachment],
    },
  }
  async function replay(d) {
    s.box.save(d)
    await assert.rejects(f.transmit(d), /response dropped/)
    assert.equal(f.draftList()[0].state, 'uncertain')
    const result = await f.transmit(f.draftList()[0])
    assert.equal(f.draftList().length, 0)
    return result.id
  }
  phase = 'incident'
  const id = await replay(draft)
  phase = 'supplement'
  const row = await s.field('/incidents/' + id)
  phase = 'photo read'
  assert.equal(row.files[0].id, attachment)
  await s.photo(attachment)
  assert.ok(previewed)
  phase = 'supplement'
  const supplement = {
    ...f.owner(),
    key: command,
    title: 'follow-up',
    saved: Date.now(),
    state: 'draft',
    kind: 'command',
    version: row.rowVersion,
    path: '/incidents/' + id + '/supplements',
    payload: { description: 'mobile follow-up', attachmentIds: [] },
  }
  await replay(supplement)
  phase = 'stale version'
  const stale = { ...supplement, key: randomUUID() }
  s.box.save(stale)
  await assert.rejects(f.transmit(stale), /CHANGED/)
  assert.equal(f.draftList()[0].state, 'conflict')
  s.box.discard(stale)
  phase = 'same key different payload'
  const edited = { ...draft, payload: { ...draft.payload, description: 'changed after receipt' } }
  s.box.save(edited)
  await assert.rejects(f.transmit(edited), /KEY_REUSED/)
  assert.equal(f.draftList()[0].state, 'reused')
  await assert.rejects(f.transmit(edited), /KEY_REUSED/)
  assert.equal(writes, 2)
  assert.equal(receipts, 2)
  await s.logout()
  process.stdout.write(JSON.stringify({ id, event, command, attachment }))
} catch (error) {
  console.error(
    'Mobile replay failed at',
    phase,
    error.name,
    String(error.message).match(/^[A-Z_]+$/)?.[0] ?? '',
    error.stack?.split('\n').find((line) => line.includes('mobile-replay.mjs:')),
  )
  process.exitCode = 1
} finally {
  await vite.close()
}
