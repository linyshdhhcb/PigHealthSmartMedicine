import { field, box, me, farm, refresh, scope, worker, vet, canReport } from './session'
import { RequestError, requireIdentifier, type Draft } from './outbox'
export type Position = {
  batchId: string
  houseId: string
  penId: string
  version: number
  count: number
  label: string
}
export type Row = {
  files?: { id: string }[]
  id: string
  status: string
  rowVersion: number
  login: string
  name: string
  pen: string
  batch: string
  house: string
  batchId: string
  penId: string
  checklist: string
  description: string
  canWithdraw?: boolean
  canRespond: boolean
  canTriage: boolean
  mine: boolean
  vet: string
  priority: string
  dueAt: string
  slotStart?: string
  occurredAt?: string
  receivedAt?: string
  countUnknown?: boolean
  affectedCount?: number
  stock?: number | string
  discrepancy?: string
  attachmentPending?: boolean
  reporter?: string
  firstAcceptedAt?: string
  closedAt?: string
  originalStatus?: string
  caseNo?: string
  caseProgress?: string
  confirmed?: boolean
  caseSummary?: string
  feedback?: string
  supplements?: { description: string; author: string }[]
  events?: { note: string; action: string; happenedAt: string; feedback?: string }[]
}
export function owner(expected = scope.value) {
  if (!me.value || !farm.value || expected !== scope.value) throw new RequestError(403, 'SCOPE_CHANGED')
  return { account: me.value.user.id, farm: farm.value.id }
}
export async function positions() {
  type Unit = { id: string; name: string; houseId: string }
  const dir = await field<{ houses: Unit[]; pens: Unit[]; balances: (Position & { code: string })[] }>(
    '/directory',
  )
  return dir.balances
    .filter((b) => b.count > 0)
    .map((b) => {
      const pen = dir.pens.find((p) => p.id === b.penId)!
      const house = dir.houses.find((h) => h.id === pen.houseId)!
      return {
        ...b,
        houseId: house.id,
        label: [house.name, pen.name, b.code, b.count + ' 头'].join(' · '),
      }
    })
}

async function validate(
  d: Draft,
  current: () => boolean,
  review = false,
): Promise<{ readOnly: boolean; lateVersion?: number; consultationId?: string; stockReview?: boolean }> {
  await refresh()
  if (!current()) throw new RequestError(403, 'SCOPE_CHANGED')
  if (d.kind === 'working') {
    if (!review) throw new RequestError(422, 'INVALID_DRAFT')
    if (d.path === '/incidents' && !d.position) {
      if (!canReport.value || d.version !== undefined) throw new RequestError(403, 'ACTION_FORBIDDEN')
      return { readOnly: false }
    }
    d = { ...d, kind: d.path.endsWith('/supplements') ? 'command' : 'health' }
  }
  if (d.kind === 'health' && !(d.path === '/incidents' ? canReport.value : worker.value))
    throw new RequestError(403, 'ACTION_FORBIDDEN')
  if (d.kind === 'command' && d.version === undefined) throw new RequestError(400, 'INVALID_DRAFT')
  let consultationId: string | undefined
  const pos = d.position
  if (d.kind === 'health' && (!pos || (d.path !== '/incidents' && d.version === undefined)))
    throw new RequestError(400, 'INVALID_DRAFT')
  if (
    pos &&
    !(await positions()).some(
      (p) => p.penId === pos.penId && p.batchId === pos.batchId && p.version === pos.version,
    )
  )
    throw new RequestError(412, 'MOVED')
  if (d.version !== undefined) {
    const [, kind, id] = d.path.split('/')
    const item =
      kind === 'inspection-tasks'
        ? (await field<Row[]>('/inspection-tasks')).find((t) => t.id === id)
        : await field<Row>('/' + kind + '/' + id)
    if (!item) throw new RequestError(403, 'ACTION_FORBIDDEN')
    if (kind === 'inspection-tasks') {
      if (item.login !== me.value?.user.login) throw new RequestError(403, 'ACTION_FORBIDDEN')
      if (item.status !== 'STARTED') throw new RequestError(412, 'CHANGED')
    }
    if (kind === 'cases') {
      const c = item as Row & { owner: boolean; phase: string; consultationId?: string }
      if (!vet.value || d.payload.kind !== (c.owner ? 'FACT' : 'OPINION'))
        throw new RequestError(403, 'ACTION_FORBIDDEN')
      if (!c.owner) {
        if (!c.consultationId || d.payload.consultationId !== c.consultationId)
          throw new RequestError(403, 'ACTION_FORBIDDEN')
        consultationId = c.consultationId
      }
      if (c.phase === 'CLOSED') throw new RequestError(412, 'CHANGED')
    }
    if (kind === 'care-tasks') {
      const t = item as Row & { worker: boolean; validPosition: boolean; planStatus: string }
      if (!t.worker) throw new RequestError(403, 'ACTION_FORBIDDEN')
      // The original worker can check a superseded execution before explicitly recording late feedback.
      const live =
        t.validPosition && t.planStatus === 'ACTIVE' && !['CANCELLED', 'DONE'].includes(t.status)
      if (review && (!live || item.rowVersion !== d.version)) {
        const eligible =
          t.planStatus === 'SUPERSEDED' &&
          d.path.endsWith('/executions') &&
          d.state !== 'reused' &&
          d.state !== 'sending'
        return { readOnly: true, lateVersion: eligible ? t.rowVersion : undefined }
      }
      if (
        live === d.path.endsWith('/late-feedback') ||
        (live && t.status !== 'STARTED' && !(t.status === 'PENDING' && d.path.endsWith('/block')))
      )
        throw new RequestError(412, 'CHANGED')
    }
    if (
      kind === 'incidents' &&
      !item.canRespond &&
      !(
        ['WAITING', 'IN_TRIAGE', 'UNASSIGNED'].includes(item.status) &&
        (item.mine || item.vet === me.value?.user.login)
      )
    )
      throw new RequestError(412, 'CHANGED')
    if (kind === 'prevention-targets' && item) {
      const t = item as Row & {
        worker: boolean
        penId: string
        ownerActive: boolean
        blocked?: string
        windowStart: string
        windowEnd: string
      }
      if (!t.worker) throw new RequestError(403, 'ACTION_FORBIDDEN')
      if (d.preventionPenId && t.penId !== d.preventionPenId) throw new RequestError(412, 'MOVED')
      const when = Date.parse(String(d.payload.occurredAt))
      if (
        t.rowVersion !== d.version ||
        !t.ownerActive ||
        t.status !== 'ASSIGNED' ||
        t.blocked ||
        !(when >= Date.parse(t.windowStart) && when < Date.parse(t.windowEnd))
      ) {
        if (review && d.preventionPenId && t.penId === d.preventionPenId) return { readOnly: true }
        throw new RequestError(412, 'PREVENTION_CONFLICT')
      }
    }
    if (kind === 'prescriptions' && item) {
      const rx = item as Row & {
        blocked?: string
        worker: boolean
        targetPenId: string
        locationVersion: number
      }
      if (!rx.worker) throw new RequestError(403, 'ACTION_FORBIDDEN')
      if (
        d.prescriptionTarget &&
        (d.prescriptionTarget.penId !== rx.targetPenId ||
          d.prescriptionTarget.version !== rx.locationVersion)
      )
        throw new RequestError(412, 'MOVED')
      if (rx.status !== 'ACTIVE' || (rx.blocked && d.path.endsWith('/execute')))
        throw new RequestError(412, 'RX_INVALID')
      if (d.path.endsWith('/execute') &&
          !(Array.isArray(d.payload.consumptions) && d.payload.consumptions.length) &&
          !(typeof d.payload.legacyUntrackedReason === 'string' && d.payload.legacyUntrackedReason.trim())) {
        // Replayed receipts are checked before validation by outbox; do not alter or
        // resend pre-upgrade drafts that never specified actual stock usage.
        if (review) return { readOnly: true, stockReview: true }
        throw new RequestError(422, 'STOCK_REQUIRED')
      }
    }
    if (item.rowVersion !== d.version) throw new RequestError(412, 'CHANGED')
  }
  return consultationId ? { readOnly: false, consultationId } : { readOnly: false }
}
type Handle = Pick<Draft, 'account' | 'farm' | 'key' | 'lateKey' | 'retryKey'>
function guard(d: Handle) {
  const context = scope.value
  const o = owner(context)
  if (d.account !== o.account || d.farm !== o.farm) throw new RequestError(403, 'SCOPE_CHANGED')
  const latest = box.list(o).find((x) => x.key === d.key)
  if (!latest) throw new RequestError(404, 'DRAFT_EXPIRED')
  if (latest.lateKey !== d.lateKey || latest.retryKey !== d.retryKey)
    throw new RequestError(409, 'CHANGED')
  return () => scope.value === context
}
export function onlineDecision(context: string, path: string, version: number, reason?: string) {
  const identity = owner(context)
  return box.online(
    identity,
    path,
    version,
    reason === undefined ? {} : { reason },
    field,
    () => scope.value === context,
  )
}
export function draftList() {
  return box.list(owner()).map(({ account, farm, key, saved, state, path, lateKey, retryKey, kind }) => ({
    account,
    farm,
    key,
    saved,
    state,
    ...(retryKey ? { retryKey } : {}),
    ...(lateKey ? { lateKey } : {}),
    ...(kind === 'receipt' ? { decision: path.split('/')[3] } : {}),
    ...(kind === 'working' ? { unfinished: true } : {}),
    category: path.split('/')[1],
  }))
}
export async function previewDraft(handle: Handle) {
  const current = guard(handle)
  const d = box.list(owner()).find((x) => x.key === handle.key)
  if (!d) throw new RequestError(404, 'DRAFT_EXPIRED')
  if (d.kind === 'receipt') throw new RequestError(400, 'INVALID_DRAFT')
  const check = await validate(d, current, true)
  if (
    !current() ||
    !box
      .list(owner())
      .some(
        (x) =>
          x.key === d.key && x.saved === d.saved && x.lateKey === d.lateKey && x.retryKey === d.retryKey,
      )
  )
    throw new RequestError(403, 'SCOPE_CHANGED')
  return { ...d, ...check }
}
export async function replaceDraftPhoto(
  preview: Awaited<ReturnType<typeof previewDraft>>,
  fileId: string,
) {
  const current = guard(preview)
  const { readOnly, lateVersion, consultationId, ...original } = preview
  const check = await validate(original, current, true)
  if (
    !current() ||
    check.readOnly !== readOnly ||
    check.consultationId !== consultationId ||
    check.lateVersion !== lateVersion ||
    (readOnly && lateVersion === undefined)
  )
    throw new RequestError(409, 'CHANGED')
  return box.replacePhoto(original, fileId)
}
export async function convertToLate(
  preview: Awaited<ReturnType<typeof previewDraft>>,
  visible: () => boolean,
) {
  const current = guard(preview)
  const { readOnly, lateVersion, ...original } = preview
  if (!readOnly || lateVersion === undefined || !visible()) throw new RequestError(409, 'CHANGED')
  const check = await validate(original, current, true)
  if (check.lateVersion !== lateVersion || !current() || !visible())
    throw new RequestError(409, 'CHANGED')
  try {
    const receipt = await field('/command-receipts/' + (original.retryKey ?? original.key))
    requireIdentifier(receipt)
    throw new RequestError(409, 'ALREADY_RECEIVED')
  } catch (e) {
    if (!(e instanceof RequestError && e.status === 404 && e.message === 'NOT_FOUND')) throw e
  }
  if (!current() || !visible()) throw new RequestError(403, 'SCOPE_CHANGED')
  return box.prepareLate(original, lateVersion)
}
export async function transmit(draft: Handle) {
  const current = guard(draft)
  return box.submit(
    owner(),
    draft.key,
    field,
    async (d) => {
      await validate(d, current)
    },
    current,
  )
}
