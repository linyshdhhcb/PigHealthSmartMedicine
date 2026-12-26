export interface FieldRow {
  stockEventId?: string
  planRevision?: number
  memberId?: string
  revisionReason?: string
  seriesId?: string
  revisedAt?: string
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
  canTriage: boolean
  canWithdraw?: boolean
  canRespond: boolean
  firstAcceptedAt: string
  caseNo: string
  caseProgress: string
  caseSummary: string
  confirmed: boolean
  feedback: string
  originalStatus: string
  events: { action: string; happenedAt: string; note: string; feedback: string }[]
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
