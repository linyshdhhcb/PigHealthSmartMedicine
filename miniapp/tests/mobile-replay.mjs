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
      if (
        method === 'POST' &&
        (url.includes('/incidents') || /\/(executions|late-feedback|feedback|start|submit)$/.test(url)) &&
        response.ok
      ) {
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
  const row = await s.field('/incidents/' + id)
  phase = 'photo read'
  assert.equal(row.files[0].id, attachment)
  await s.photo(attachment, () => false)
  assert.ok(!previewed)
  await s.photo(attachment, () => row.files[0].id === attachment)
  assert.ok(previewed)
  phase = 'same key different payload'
  const edited = { ...draft, payload: { ...draft.payload, description: 'changed after receipt' } }
  s.box.save(edited)
  await assert.rejects(f.transmit(edited), /KEY_REUSED/)
  assert.equal(f.draftList()[0].state, 'reused')
  await assert.rejects(f.transmit(edited), /KEY_REUSED/)
  assert.equal(writes, 1)
  assert.equal(receipts, 1)
  s.box.discard(edited)
  phase = 'clinical handoff'
  const { manager, vet, vetId, workerId } = fixture.web
  async function web(token, path, body, version = 1, key = randomUUID()) {
    const response = await fetch(origin + '/api/v1/farms/' + fixture.farm + path, {
      method: body ? 'POST' : 'GET',
      headers: {
        Authorization: 'Bearer ' + token,
        'X-Context-Version': '2',
        'Content-Type': 'application/json',
        'Idempotency-Key': key,
        'If-Match': '"' + version + '"',
      },
      body: body ? JSON.stringify(body) : undefined,
      redirect: 'error',
      signal: AbortSignal.timeout(6000),
    })
    const data = await response.json()
    if (!response.ok) throw Error(data.code || 'WEB_FAILED')
    return data
  }
  const pendingWork = async (kind, source) =>
    (await s.field('/work-items?status=PENDING')).items.filter(
      (w) => w.kind === kind && w.sourceId === source,
    )
  phase = 'inspection start recovery'
  await web(manager, '/inspection-plans', {
    name: 'once',
    cadenceDays: 0,
    deadlineMinutes: 30,
    memberId: workerId,
    penId: p.penId,
    batchId: p.batchId,
    checklist: ['check'],
  })
  const inspection = async () => (await s.field('/inspection-tasks'))[0]
  const task = await inspection()
  const taskPath = '/inspection-tasks/' + task.id
  assert.equal(task.status, 'PENDING')
  assert.equal((await pendingWork('INSPECTION', task.id)).length, 1)
  await assert.rejects(
    f.onlineDecision(s.scope.value, taskPath + '/start', task.rowVersion),
    /DECISION_UNCERTAIN/,
  )
  const [startHandle] = f.draftList()
  assert.equal(startHandle.decision, 'start')
  assert.equal((await f.transmit(startHandle)).id, task.id)
  const started = await inspection()
  assert.equal(started.status, 'STARTED')
  assert.equal(started.rowVersion, task.rowVersion + 1)
  phase = 'inspection submission recovery'
  const checkKey = randomUUID()
  const checkId = await replay({
    ...draft,
    key: checkKey,
    path: taskPath + '/submit',
    version: started.rowVersion,
    payload: {
      clientEventId: checkKey,
      observedCount: task.stock,
      observedAt: new Date().toISOString(),
      outcome: 'NORMAL',
      answers: ['NORMAL'],
    },
  })
  assert.equal((await inspection()).status, 'DONE')
  assert.equal((await pendingWork('INSPECTION', task.id)).length, 0)
  const records = await s.field('/inspection-records')
  assert.deepEqual(
    records.filter((r) => r.taskId === task.id).map((r) => r.id),
    [checkId],
  )
  assert.equal(writes, 3)
  assert.equal(receipts, 3)
  const incident = '/incidents/' + id
  const incidentVersion = async () => (await s.field(incident)).rowVersion
  await web(
    manager,
    incident + '/assign',
    { memberId: vetId, reason: 'dispatch' },
    await incidentVersion(),
  )
  phase = 'triage receipt recovery'
  const vetScope = { account: vetId, farm: fixture.farm }
  for (const action of ['claim', 'request-info', 'open-case']) {
    phase = 'triage receipt ' + action
    let posts = 0
    const relay = async (path, method, body, version, key) => {
      const result = await web(vet, path, body, version, key)
      if (method === 'POST') {
        posts++
        assert.equal(result, id)
        throw Error('response dropped')
      }
      return result
    }
    const version = await incidentVersion()
    await assert.rejects(
      s.box.online(vetScope, incident + '/' + action, version, { reason: 'review' }, relay, () => true),
      /DECISION_UNCERTAIN/,
    )
    const [pending] = s.box.list(vetScope)
    assert.equal(pending.kind, 'receipt')
    assert.equal(s.box.list(f.owner()).length, 0)
    const seen = await s.box.submit(
      vetScope,
      pending.key,
      relay,
      async () => assert.fail(),
      () => true,
    )
    assert.equal(seen.id, id)
    assert.equal(posts, 1)
    assert.equal(s.box.list(vetScope).length, 0)
    if (action === 'request-info') {
      const waiting = await s.field(incident)
      assert.equal(waiting.status, 'NEEDS_INFO')
      assert.equal(waiting.canRespond, true)
      assert.equal((await pendingWork('INFO', id)).length, 1)
      phase = 'supplement'
      const supplement = {
        ...f.owner(),
        key: command,
        title: 'follow-up',
        saved: Date.now(),
        state: 'draft',
        kind: 'command',
        version: waiting.rowVersion,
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

      const returned = await s.field(incident)
      assert.equal(returned.status, 'IN_TRIAGE')
      assert.equal(returned.canRespond, false)
      assert.equal((await pendingWork('INFO', id)).length, 0)
      assert.equal(writes, 4)
      assert.equal(receipts, 4)
    }
  }
  const casePath = '/cases/' + (await web(vet, '/casebook'))[0].id
  const read = () => web(vet, casePath)
  const record = await read()
  await web(vet, casePath + '/notes', { kind: 'CONFIRMATION', body: 'checked' }, record.rowVersion)
  const issue = async (action, position) => {
    const plan = await web(
      vet,
      casePath + '/plans',
      {
        incidentId: id,
        locationVersion: position?.locationVersion ?? record.sources[0].locationVersion,
        targetPenId: position?.penId,
        memberId: position ? null : workerId,
        body: 'observe',
        feedbackRequired: 'record',
        reason: 'reviewed',
        dueAt: new Date(Date.now() + 7200000).toISOString(),
        followUpDueAt: new Date(Date.now() + 18000000).toISOString(),
      },
      (await read()).rowVersion,
    )
    await web(vet, '/plans/' + plan + '/' + action, { caseVersion: (await read()).rowVersion })
  }
  phase = 'first plan'
  await issue('sign')
  async function start(revision) {
    const task = (await s.field('/care-tasks')).find((t) => t.revision === revision)
    const path = '/care-tasks/' + task.id
    await assert.rejects(
      f.onlineDecision(s.scope.value, path + '/start', task.rowVersion),
      /DECISION_UNCERTAIN/,
    )
    const pending = f.draftList().find((d) => d.decision === 'start')
    assert.equal(pending.category, 'care-tasks')
    const receipt = await f.transmit(pending)
    assert.ok((await s.field(path)).records.some((r) => r.action === 'START' && r.id === receipt.id))
    const current = await s.field(path)
    assert.equal(current.status, 'STARTED')
    return {
      ...f.owner(),
      key: randomUUID(),
      saved: Date.now(),
      title: 'execution',
      kind: 'command',
      state: 'draft',
      version: current.rowVersion,
      path: path + '/executions',
      payload: {
        actualTarget: current.pen,
        completedItems: 'observe',
        result: 'mobile feedback',
        complete: true,
        occurredAt: new Date().toISOString(),
        attachmentIds: [],
      },
    }
  }
  const original = await start(1)
  const old = original.path.replace('/executions', '')
  phase = 'partial'
  await replay({ ...original, key: randomUUID(), payload: { ...original.payload, complete: false } })
  original.version = (await s.field(old)).rowVersion
  original.payload.occurredAt = new Date().toISOString()
  original.payload.result = 'offline observation'
  s.box.save(original)
  phase = 'transfer'
  const to = await web(manager, '/pens', { houseId: p.houseId, code: 'Q', name: 'target pen' })
  const unrelated = await web(manager, '/pens', { houseId: p.houseId, code: 'R', name: 'unrelated' })
  await web(manager, '/stock-events', {
    target: { penId: unrelated, batchId: p.batchId, version: 0 },
    count: 3,
    reason: 'separate stock',
  })
  await web(manager, '/stock-events', {
    source: draft.position,
    target: { penId: to, batchId: p.batchId, version: 0 },
    count: p.count,
    reason: 'move',
  })
  const moved = await read()
  assert.equal(moved.phase, 'PAUSED')
  assert.equal(moved.positions.length, 1)
  assert.equal(moved.positions[0].penId, to)
  assert.equal(moved.positions[0].stock, p.count)
  assert.equal((await s.field(old)).validPosition, false)
  await assert.rejects(issue('supersede', { ...moved.positions[0], penId: unrelated }), /NOT_FOUND/)
  phase = 'supersede'
  await issue('supersede', moved.positions[0])
  const updated = await read()
  assert.equal(updated.plans[0].targetPenId, to)
  assert.equal(updated.plans[1].targetPenId, p.penId)
  const pending = (await web(manager, '/care-tasks')).find((t) => t.revision === 2)
  assert.equal(pending.workStatus, 'UNASSIGNED')
  assert.equal(pending.penId, to)
  await web(
    manager,
    '/care-tasks/' + pending.id + '/assign',
    { memberId: workerId, reason: 'new location' },
    pending.rowVersion,
  )
  assert.equal((await s.field('/care-tasks/' + pending.id)).pen, 'target pen')
  await assert.rejects(f.transmit(original), /CHANGED/)
  assert.equal((await f.previewDraft(original)).readOnly, true)
  const previous = await s.field(old)
  assert.equal(previous.planStatus, 'SUPERSEDED')
  assert.ok(!previous.records.some((r) => r.action === 'COMPLETE'))
  phase = 'manual late feedback'
  const converted = await f.convertToLate(await f.previewDraft(original), () => true)
  assert.notEqual(converted.lateKey, original.key)
  assert.equal(converted.payload.occurredAt, original.payload.occurredAt)
  assert.equal(converted.payload.complete, false)
  assert.equal(f.draftList().length, 1)
  await assert.rejects(f.transmit(converted), /response dropped/)
  const late = (await f.transmit(f.draftList()[0])).id
  assert.equal(f.draftList().length, 0)
  const priorTask = async () => (await read()).tasks.find((t) => t.revision === 1)
  assert.equal((await priorTask()).pendingVerifications, 1)
  assert.equal((await priorTask()).planStatus, 'SUPERSEDED')
  const history = await web(vet, old)
  assert.equal(history.records.filter((r) => r.action === 'LATE').length, 1)
  assert.ok(history.records.some((r) => r.id === late && r.verificationStatus === 'PENDING'))
  assert.equal((await s.field('/care-tasks')).find((t) => t.revision === 2).status, 'PENDING')
  await web(vet, old + '/verify', { recordId: late, reason: 'verified' }, history.rowVersion)
  assert.ok(
    (await s.field(old)).records.some((r) => r.id === late && r.verificationStatus === 'VERIFIED'),
  )
  assert.equal((await priorTask()).pendingVerifications, 0)
  phase = 'replacement execution'
  const replacement = await start(2)
  await replay(replacement)
  phase = 'unfinished old task'
  const paused = await read()
  assert.equal(paused.phase, 'PAUSED')
  await assert.rejects(
    web(
      vet,
      casePath + '/follow-ups',
      { findings: 'checked', remaining: 'none', nextSteps: 'observe', decision: 'READY' },
      paused.rowVersion,
    ),
    /REVIEW_REQUIRED/,
  )
  await web(
    vet,
    old + '/terminate',
    { reason: 'superseded after verified partial work' },
    (await web(vet, old)).rowVersion,
  )
  assert.equal((await s.field(old)).status, 'CANCELLED')
  phase = 'review'
  const finished = await read()
  assert.equal(finished.phase, 'REVIEW')
  await web(
    vet,
    casePath + '/follow-ups',
    { findings: 'checked', remaining: 'none', nextSteps: 'observe', decision: 'READY' },
    finished.rowVersion,
  )
  await web(
    vet,
    casePath + '/close',
    { summary: 'reviewed', conclusion: 'private details' },
    (await read()).rowVersion,
  )
  assert.equal((await read()).phase, 'CLOSED')
  assert.equal(writes, 9)
  assert.equal(receipts, 10)
  phase = 'prevention partial response lost'
  const windowStart = new Date(Date.now() - 3600000).toISOString()
  const windowEnd = new Date(Date.now() + 3600000).toISOString()
  const target = { penId: to, locationVersion: 1, count: 3 }
  const plan = await web(vet, '/prevention-plans', {
    title: 'test',
    code: 'P1',
    batchId: p.batchId,
    windowStart,
    windowEnd,
    reviewRequired: 'check',
    targets: [target],
    medicated: false,
  })
  await web(vet, '/prevention-plans/' + plan + '/confirm', {})
  const [entry] = await web(manager, '/prevention-targets')
  const path = '/prevention-targets/' + entry.id
  const fetchTarget = () => web(vet, path)
  async function assignFeedback(completed) {
    await web(manager, path + '/assign', { memberId: workerId }, (await fetchTarget()).rowVersion)
    const task = await s.field(path)
    return {
      ...f.owner(),
      key: randomUUID(),
      saved: Date.now(),
      title: 'prevention',
      kind: 'command',
      state: 'draft',
      version: task.rowVersion,
      preventionPenId: task.penId,
      path: path + '/feedback',
      payload: { completed, reason: 'checked', occurredAt: new Date().toISOString() },
    }
  }
  const partial = await assignFeedback(1)
  s.box.save(partial)
  await assert.rejects(f.transmit(partial), /response dropped/)
  const hold = await fetchTarget()
  assert.equal(hold.status, 'HOLD')
  assert.equal(hold.completed, 1)
  assert.deepEqual(hold.eligiblePenIds, [to])
  phase = 'prevention reschedule before receipt'
  await web(
    vet,
    path + '/reschedule',
    { penId: to, locationVersion: 1, windowStart, windowEnd, reason: 'reschedule' },
    hold.rowVersion,
  )
  const rest = await assignFeedback(2)
  assert.equal((await f.previewDraft(partial)).readOnly, true)
  assert.equal((await f.transmit(partial)).id, entry.id)
  assert.equal((await fetchTarget()).completed, 1)
  assert.equal(writes, 10)
  phase = 'prevention finish and review'
  assert.equal(await replay(rest), entry.id)
  const check = await fetchTarget()
  assert.equal(check.status, 'REVIEW')
  assert.equal(check.completed, 3)
  assert.deepEqual(
    check.history.map((x) => x.completed),
    [1, 2],
  )
  await web(vet, path + '/review', { reason: 'verified' }, check.rowVersion)
  assert.equal((await fetchTarget()).status, 'CLOSED')
  assert.equal(writes, 11)
  assert.equal(receipts, 12)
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
