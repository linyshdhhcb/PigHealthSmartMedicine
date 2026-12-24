import { field, box, me, farm, refresh, scope } from './session'
import { RequestError, type Draft } from './outbox'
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
  canRespond: boolean
  canTriage: boolean
  mine: boolean
  vet: string
  priority: string
  dueAt: string
  supplements?: { description: string; author: string }[]
  events?: { note: string; action: string }[]
}
export const owner = () => ({ account: me.value!.user.id, farm: farm.value!.id })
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
export async function transmit(draft: Draft) {
  const context = scope.value
  const current = () => scope.value === context
  return box.submit(
    owner(),
    draft.key,
    field,
    async (d) => {
      await refresh()
      if (!current()) throw new RequestError(403, 'SCOPE_CHANGED')
      const pos = d.position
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
        if (kind === 'prevention-targets' && item) {
          const t = item as Row & {
            worker: boolean
            ownerActive: boolean
            blocked?: string
            windowStart: string
            windowEnd: string
          }
          if (!t.worker) throw new RequestError(403, 'ACTION_FORBIDDEN')
          const when = Date.parse(String(d.payload.occurredAt))
          if (
            !t.ownerActive ||
            t.status !== 'ASSIGNED' ||
            t.blocked ||
            !(when >= Date.parse(t.windowStart) && when < Date.parse(t.windowEnd))
          )
            throw new RequestError(412, 'PREVENTION_CONFLICT')
        }
        if (kind === 'prescriptions' && item) {
          const rx = item as Row & { blocked?: string; worker: boolean }
          if (!rx.worker) throw new RequestError(403, 'ACTION_FORBIDDEN')
          if (rx.status !== 'ACTIVE' || (rx.blocked && d.path.endsWith('/execute')))
            throw new RequestError(412, 'RX_INVALID')
        }
        if (!item || item.rowVersion !== d.version) throw new RequestError(412, 'CHANGED')
      }
    },
    current,
  )
}
