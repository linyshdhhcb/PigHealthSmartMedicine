export interface FieldRow {
  id: string
  rowVersion: number
  name: string
  batch: string
  house: string
  pen: string
  penId: string
  batchId: string
  houseId: string
  stock: number
  login: string
  status: string
  workStatus: string
  checklist: string
  answers: string
  outcome: string
  notes: string
  observedCount: number
  corrections: string
  incidents: string
  cadenceDays: number
  deadlineMinutes: number
  dueAt: string
  nextAt: string
  slotStart: string
  observedAt: string
  startsAt: string
  endsAt: string
  occurredAt: string
  affectedCount: number
  countUnknown: boolean
  mine: boolean
  canRead: boolean
  description: string
  priority: string
  reporter: string
  vet: string
  attachmentPending: boolean
  discrepancy: string
  files: { id: string; mediaType: string }[]
  supplements: { author: string; description: string; createdAt: string }[]
}
export interface Candidate {
  memberId: string
  penId: string
  login: string
  role: string
}
export interface Position {
  batchId: string
  penId: string
  houseId: string
  label: string
  count: number
}
export const time = (value: string) =>
  value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—'
export const options: Record<string, string> = {
  PENDING: '待执行',
  STARTED: '进行中',
  MOVED: '存栏变动待核对',
  DONE: '已完成',
  CANCELLED: '已撤销',
  ACTIVE: '已启用',
  FINISHED: '已派发',
  PAUSED: '已暂停',
  WAITING: '待接诊',
  UNASSIGNED: '待分派',
  NORMAL: '正常',
  ABNORMAL: '异常',
}
export function reportDraft() {
  return {
    countUnknown: false,
    affectedCount: 1,
    description: '',
    priority: 'NORMAL',
    discrepancy: '',
    attachmentIds: [] as string[],
    attachmentPending: false,
  }
}
export type ReportDraft = ReturnType<typeof reportDraft>
export const err = (e: unknown) =>
  e instanceof Error && !(e instanceof TypeError) ? e.message : '连接失败，请检查网络后重试'
