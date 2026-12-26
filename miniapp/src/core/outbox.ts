import { matchesHealthReceipt } from '../../../shared/health-receipt.ts'
export type Owner = { account: string; farm: string }
export type Draft = Owner & {
  key: string
  lateKey?: string
  retryKey?: string
  expiredFileId?: string
  title: string
  path: string
  preventionPenId?: string
  prescriptionTarget?: { penId: string; version: number }
  prescriptionStockLabels?: Record<string, { lotNo: string; title: string }>
  position?: { batchId: string; penId: string; version: number }
  version?: number
  payload: Record<string, unknown>
  kind: 'health' | 'command' | 'receipt' | 'working'
  saved: number
  state: 'draft' | 'sending' | 'uncertain' | 'conflict' | 'reused' | 'photoExpired'
}
type Store = {
  get: (key: string) => string
  set: (key: string, value: string) => void
  remove: (key: string) => void
  keys: () => string[]
}
type Send = (
  path: string,
  method: 'GET' | 'POST',
  body?: unknown,
  version?: number,
  key?: string,
) => Promise<unknown>
export class RequestError extends Error {
  status: number
  readonly vet?: string
  readonly expiredFileId?: string
  constructor(status: number, code: string, vet?: string, expiredFileId?: string) {
    super(code)
    this.expiredFileId = expiredFileId
    this.status = status
    this.vet = vet
  }
}
const prefix = 'muzhi:pending:'
const ttl = 24 * 60 * 60 * 1000
export function requireIdentifier(result: unknown, directCommand = false) {
  const id = directCommand ? result : (result as { id?: unknown } | null)?.id
  if (typeof id !== 'string' || !/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id))
    throw new RequestError(502, 'INVALID_RECEIPT')
  return id
}
// Commands competing for the same version share a target, even when they return an event ID.
function exclusiveTarget(r: Draft) {
  if (r.kind === 'receipt') return /^\/(incidents|inspection-tasks|care-tasks|work-items)\/([^/]+)\//.exec(r.path)
  return /^\/(prescriptions|prevention-targets|care-tasks)\/([^/]+)\//.exec(r.path)
}
async function verifyResult(r: Draft, result: unknown, send: Send, directCommand = false) {
  const id = requireIdentifier(result, directCommand)
  if (r.kind === 'health') {
    const task = r.path === '/incidents' ? undefined : r.path.split('/')[2]
    const count = Array.isArray(r.payload.incidents) ? r.payload.incidents.length : 0
    if (!matchesHealthReceipt(result, r.retryKey ?? r.key, task, count))
      throw new RequestError(502, 'INVALID_RECEIPT')
    return
  }
  const target = exclusiveTarget(r)
  if (target?.[1] === 'care-tasks') {
    const expected =
      r.kind === 'receipt'
        ? 'START'
        : r.path.endsWith('/block')
          ? 'BLOCK'
          : r.path.endsWith('/late-feedback')
            ? 'LATE'
            : r.payload.complete === true
              ? 'COMPLETE'
              : 'PARTIAL'
    const task = (await send('/care-tasks/' + target[2], 'GET').catch((e) => {
      // Missing task detail does not mean the original command is missing.
      if (e instanceof RequestError && e.status === 404) throw new RequestError(502, 'INVALID_RECEIPT')
      throw e
    })) as {
      id: string
      records?: { id: string; action: string }[]
    }
    if (
      task?.id !== target[2] ||
      !Array.isArray(task.records) ||
      !task.records.some((entry) => entry?.id === id && entry.action === expected)
    )
      throw new RequestError(502, 'INVALID_RECEIPT')
    return task
  }
  if (target && id !== target[2]) throw new RequestError(502, 'INVALID_RECEIPT')
}
export function expiredAttachment(r: Draft) {
  const groups = [r.payload, ...(Array.isArray(r.payload.incidents) ? r.payload.incidents : [])]
  if (!r.expiredFileId) return
  for (const [index, group] of groups.entries()) {
    const ids: unknown = group?.attachmentIds
    if (Array.isArray(ids) && ids.includes(r.expiredFileId))
      return { ids, index, position: ids.indexOf(r.expiredFileId) }
  }
}
function allowed(r: Draft) {
  if (
    r.retryKey !== undefined &&
    (r.kind === 'receipt' ||
      !/^[a-f0-9-]{36}$/.test(r.retryKey) ||
      r.retryKey === r.key ||
      r.retryKey === r.lateKey)
  )
    return false
  if (!/^[a-zA-Z0-9-]+$/.test(r.key)) return false
  // Incomplete field forms never have a server receipt or a sendable command.
  if (r.kind === 'working')
    return r.state === 'draft' && !r.retryKey && !r.lateKey &&
      (r.path === '/incidents' || /^\/(inspection-tasks\/[a-f0-9-]{36}\/submit|incidents\/[a-f0-9-]{36}\/supplements)$/.test(r.path))
  if (
    r.lateKey !== undefined &&
    (!r.path.endsWith('/late-feedback') || !/^[a-f0-9-]{36}$/.test(r.lateKey) || r.lateKey === r.key)
  )
    return false
  if (r.kind === 'receipt')
    return (
      r.state === 'uncertain' &&
      Number.isSafeInteger(r.version) &&
      !!r.version &&
      /^\/(incidents\/[a-f0-9-]{36}\/(claim|withdraw|open-case|request-info)|(inspection-tasks|care-tasks)\/[a-f0-9-]{36}\/start|work-items\/[a-f0-9-]{36}\/complete)$/.test(
        r.path,
      )
    )
  if (r.kind === 'health')
    return (
      r.payload.clientEventId === (r.retryKey ?? r.key) &&
      (r.path === '/incidents' || /^\/inspection-tasks\/[a-f0-9-]{36}\/submit$/.test(r.path))
    )
  return (
    r.kind === 'command' &&
    /^\/(prevention-targets\/[a-f0-9-]{36}\/feedback|prescriptions\/[a-f0-9-]{36}\/(execute|block)|incidents\/[a-f0-9-]{36}\/supplements|cases\/[a-f0-9-]{36}\/notes|care-tasks\/[a-f0-9-]{36}\/(executions|block|late-feedback))$/.test(
      r.path,
    )
  )
}
export function uuid() {
  // Correlation identifier only. Authentication uses a server-issued session.
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (ch) => {
    const n = Math.floor(Math.random() * 16)
    return (ch === 'x' ? n : 8 + (n & 3)).toString(16)
  })
}
export function outbox(store: Store, now = Date.now) {
  const locks = new Set<string>()
  const address = (o: Owner) => prefix + o.account + ':' + o.farm + ':'
  function entries() {
    const all: Draft[] = []
    for (const key of store.keys().filter((k) => k.startsWith(prefix))) {
      try {
        const r = JSON.parse(store.get(key)) as Draft
        if (
          !Number.isFinite(r.saved) ||
          r.saved + ttl <= now() ||
          address(r) + r.key !== key ||
          !allowed(r)
        ) {
          store.remove(key)
          continue
        }
        if (r.state === 'sending' && !locks.has(key)) r.state = 'uncertain'
        all.push(r)
      } catch {
        store.remove(key)
      }
    }
    return all
  }
  function list(owner: Owner) {
    return entries()
      .filter((r) => r.account === owner.account && r.farm === owner.farm)
      .sort((a, b) => b.saved - a.saved)
  }
  function clear(account: string, farm?: string) {
    for (const key of store.keys())
      if (key.startsWith(prefix + account + ':' + (farm ? farm + ':' : ''))) store.remove(key)
  }
  function save(r: Draft) {
    if (!allowed(r)) throw new RequestError(400, 'INVALID_DRAFT')
    const key = address(r) + r.key
    if (locks.has(key)) throw new RequestError(409, 'IN_PROGRESS')
    const target = exclusiveTarget(r)
    if (
      target &&
      !r.path.endsWith('/late-feedback') &&
      list(r).some(
        (other) =>
          other.version === r.version &&
          (target[1] === 'care-tasks' || (other.kind === 'receipt') === (r.kind === 'receipt')) &&
          !other.path.endsWith('/late-feedback') &&
          other.path.startsWith(target[0]),
      )
    )
      throw new RequestError(409, 'PENDING_FEEDBACK')
    const existing = store.get(key)
    const previous: Draft | undefined = existing ? JSON.parse(existing) : undefined
    if (
      previous &&
      (previous.state !== 'draft' || previous.retryKey !== r.retryKey || previous.lateKey !== r.lateKey)
    )
      throw new RequestError(409, 'FROZEN')
    store.set(key, JSON.stringify(r))
  }
  // Keep one storage slot across conversion, but never reuse the original submission key.
  function replacePhoto(original: Draft, fileId: string) {
    const slot = address(original) + original.key
    const latest = list(original).find((d) => d.key === original.key)
    if (
      locks.has(slot) ||
      !latest ||
      latest.state !== 'photoExpired' ||
      JSON.stringify(latest) !== JSON.stringify(original)
    )
      throw new RequestError(409, 'CHANGED')
    const part = expiredAttachment(latest)
    if (!part || part.ids.includes(fileId)) throw new RequestError(400, 'INVALID_DRAFT')
    part.ids[part.position] = requireIdentifier({ id: fileId })
    delete latest.expiredFileId
    latest.retryKey = uuid()
    if (latest.kind === 'health') latest.payload.clientEventId = latest.retryKey
    latest.state = 'draft'
    store.set(slot, JSON.stringify(latest))
    return latest
  }
  function prepareLate(original: Draft, version: number) {
    const slot = address(original) + original.key
    const latest = list(original).find((d) => d.key === original.key)
    if (
      locks.has(slot) ||
      !latest ||
      latest.state === 'reused' ||
      latest.state === 'sending' ||
      latest.state === 'photoExpired' ||
      !latest.path.endsWith('/executions') ||
      JSON.stringify(latest) !== JSON.stringify(original)
    )
      throw new RequestError(409, 'CHANGED')
    delete latest.retryKey
    const next: Draft = {
      ...latest,
      lateKey: uuid(),
      version,
      state: 'draft',
      path: latest.path.replace(/executions$/, 'late-feedback'),
      title: '历史补录 · ' + latest.title,
      payload: { ...latest.payload, complete: false },
    }
    store.set(slot, JSON.stringify(next))
    return next
  }
  function discard(r: Pick<Draft, 'account' | 'farm' | 'key' | 'lateKey' | 'retryKey'>) {
    const key = address(r) + r.key
    const latest = list(r).find((x) => x.key === r.key)
    if (!locks.has(key) && latest && latest.lateKey === r.lateKey && latest.retryKey === r.retryKey)
      store.remove(key)
  }
  // Persist only correlation data before the online decision leaves the device.
  async function online(
    owner: Owner,
    path: string,
    version: number,
    body: unknown,
    send: Send,
    active: () => boolean,
  ) {
    if (!active()) throw new RequestError(403, 'SCOPE_CHANGED')
    const key = uuid()
    const r: Draft = {
      ...owner,
      key,
      path,
      version,
      kind: 'receipt',
      state: 'uncertain',
      saved: now(),
      payload: {},
      title: '',
    }
    save(r)
    const slot = address(owner) + key
    locks.add(slot)
    try {
      const result = await send(path, 'POST', body, version, key)
      if (!active()) throw new RequestError(403, 'SCOPE_CHANGED')
      const verified = await verifyResult(r, result, send, true)
      if (!active() || !store.get(slot)) throw new RequestError(403, 'SCOPE_CHANGED')
      store.remove(slot)
      return verified
    } catch (e) {
      if (
        e instanceof RequestError &&
        !['FAILED', 'SCOPE_CHANGED'].includes(e.message) &&
        [400, 401, 403, 404, 409, 412, 422, 428].includes(e.status)
      ) {
        store.remove(slot)
        throw e
      }
      throw new RequestError(502, 'DECISION_UNCERTAIN')
    } finally {
      locks.delete(slot)
    }
  }
  async function submit(
    owner: Owner,
    id: string,
    send: Send,
    validate: (draft: Draft) => Promise<void>,
    active: () => boolean,
  ) {
    const addressKey = address(owner) + id
    const r = list(owner).find((x) => x.key === id)
    if (!r || !active()) throw new RequestError(403, 'SCOPE_CHANGED')
    if (r.kind === 'working') throw new RequestError(422, 'INVALID_DRAFT')
    if (locks.has(addressKey)) throw new RequestError(409, 'IN_PROGRESS')
    if (r.state === 'reused') throw new RequestError(409, 'KEY_REUSED')
    if (r.state === 'photoExpired') throw new RequestError(410, 'UPLOAD_EXPIRED')
    const submissionKey = r.retryKey ?? r.lateKey ?? id
    locks.add(addressKey)
    const check = () => {
      if (!active() || !store.get(addressKey)) throw new RequestError(403, 'SCOPE_CHANGED')
    }
    const mark = (state: Draft['state']) => {
      check()
      r.state = state
      store.set(addressKey, JSON.stringify(r))
    }
    try {
      if (r.state !== 'draft') {
        try {
          const seen = await send(
            (r.kind === 'health' ? '/submissions/' : '/command-receipts/') + submissionKey,
            'GET',
          )
          check()
          await verifyResult(r, seen, send)
          check()
          store.remove(addressKey)
          return seen
        } catch (e) {
          if (!(e instanceof RequestError && e.status === 404)) throw e
          if (e.message !== 'NOT_FOUND') throw new RequestError(502, 'INVALID_RECEIPT')
          if (r.kind === 'receipt') throw new RequestError(502, 'RECEIPT_PENDING')
        }
      }
      check()
      await validate(r)
      check()
      if (r.saved + ttl <= now()) {
        store.remove(addressKey)
        throw new RequestError(410, 'DRAFT_EXPIRED')
      }
      mark('sending')
      const result = await send(r.path, 'POST', r.payload, r.version, submissionKey)
      check()
      await verifyResult(r, result, send, r.kind === 'command')
      check()
      store.remove(addressKey)
      return result
    } catch (e) {
      if (active() && store.get(addressKey)) {
        if (e instanceof RequestError && [401, 403, 404].includes(e.status)) store.remove(addressKey)
        else if (r.kind === 'receipt') throw e
        else if (
          r.state === 'sending' &&
          e instanceof RequestError &&
          e.status === 410 &&
          e.message === 'UPLOAD_EXPIRED' &&
          e.expiredFileId &&
          expiredAttachment({ ...r, expiredFileId: e.expiredFileId })
        ) {
          r.expiredFileId = e.expiredFileId
          mark('photoExpired')
        } else if (e instanceof RequestError && e.status === 409 && e.message === 'KEY_REUSED')
          mark('reused')
        else if (e instanceof RequestError && [409, 412, 422].includes(e.status)) mark('conflict')
        else if (r.state === 'sending') mark('uncertain')
      }
      throw e
    } finally {
      locks.delete(addressKey)
    }
  }
  return { list, save, online, discard, clear, submit, prepareLate, replacePhoto }
}
