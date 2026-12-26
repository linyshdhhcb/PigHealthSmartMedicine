<script setup lang="ts">
import { consultationGuard } from '../../../../shared/consultation'
import { computed, ref, watch } from 'vue'
import { onLoad, onShow, onHide, onUnload } from '@dcloudio/uni-app'
import {
  photo,
  me,
  farm,
  worker,
  canReport,
  vet,
  box,
  scope,
  field,
  describe,
  refresh,
  upload,
} from '../../core/session'
import { expiredAttachment, type Draft, RequestError, uuid } from '../../core/outbox'
import {
  type Row,
  type Position,
  owner,
  positions,
  transmit,
  onlineDecision,
  draftList,
  previewDraft,
  replaceDraftPhoto,
  convertToLate,
} from '../../core/field'
type Summary = ReturnType<typeof draftList>[number]
const categories: Record<string, string> = {
  complete: '办结日常事务',
  withdraw: '撤销上报',
  claim: '接诊',
  'open-case': '新建病例',
  'request-info': '退回补充',
  start: '开始巡检',
  incidents: '异常记录',
  'inspection-tasks': '巡检记录',
  cases: '病例记录',
  'care-tasks': '处置反馈',
  prescriptions: '用药反馈',
  'prevention-targets': '防疫反馈',
}
const preview = ref<Awaited<ReturnType<typeof previewDraft>>>()
const expiredPhoto = computed(() =>
  preview.value?.state === 'photoExpired' ? expiredAttachment(preview.value) : undefined,
)
function reselectPhoto() {
  const record = preview.value
  if (!record || record.state !== 'photoExpired') return
  run(async () => {
    const fileId = await upload()
    if (!active.value) return
    await replaceDraftPhoto(record, fileId)
    uni.showToast({ title: '已替换，请核对后提交', icon: 'none' })
  })
}
const previewLines = computed(() => {
  const p = preview.value?.payload
  if (!p) return []
  const fields: Record<string, string> = {
    occurredAt: '发生时间',
    observedAt: '观察时间',
    actualTarget: '实际对象',
    completedItems: '完成项',
    result: '执行结果',
    reason: '原因或备注',
    body: '记录',
    observedCount: '观察头数',
    notes: '巡检备注',
    completed: '完成头数',
    description: '现场描述',
    affectedCount: '异常头数',
    discrepancy: '数量差异说明',
  }
  const lines: string[] = []
  function append(data: Record<string, unknown>) {
    for (const [key, label] of Object.entries(fields)) {
      const value = data[key]
      if ((typeof value === 'string' && value.trim()) || typeof value === 'number')
        lines.push(label + ' · ' + value)
    }
    if (data.countUnknown) lines.push('异常头数待核实')
    if (Array.isArray(data.attachmentIds) && data.attachmentIds.length)
      lines.push('附件 · ' + data.attachmentIds.length + ' 份')
  }
  append(p)
  if (Array.isArray(p.lots))
    for (const lot of p.lots)
      lines.push('药品版本 ' + String(lot.medicineRevisionId).slice(0, 8) + ' · 批号 ' + lot.lotNo)
  if (Array.isArray(p.consumptions))
    for (const use of p.consumptions) {
      const label = preview.value?.prescriptionStockLabels?.[String(use.stockLotId)]
      lines.push('实际库存用量 · ' + (label?.title || '药品版本 ' + String(use.medicineRevisionId).slice(0, 8)) +
        ' · 批号 ' + (label?.lotNo || String(use.stockLotId).slice(0, 8)) + ' · ' + use.quantity + ' ' + use.unit)
    }
  if (typeof p.legacyUntrackedReason === 'string') lines.push('旧处方未追踪库存原因 · ' + p.legacyUntrackedReason)
  if (Array.isArray(p.incidents)) p.incidents.forEach((item, i) => {
    lines.push('异常 ' + (i + 1) + (item.priority === 'HIGH' ? ' · 紧急' : ''))
    append(item)
  })
  return lines
})
let viewGeneration = 0
const previewAccess = consultationGuard(
  (path) => (active.value ? field(path) : Promise.reject()),
  () => {
    preview.value = undefined
    error.value = '会诊授权已失效或无法核实，请重新核对'
  },
)
function clearPreview() {
  previewAccess.stop()
  preview.value = undefined
}
onUnload(() => {
  visible = false
  resume = false
  locked.value = true
  viewGeneration++
  clearPreview()
})
function inspectDraft(d: Summary) {
  run(async () => {
    const expected = viewGeneration
    const result = await previewDraft(d)
    if (expected !== viewGeneration || !active.value) return
    if (
      result.consultationId &&
      !(await previewAccess.begin(result.path.split('/')[2]!, result.consultationId))
    )
      return
    if (expected === viewGeneration && active.value) preview.value = result
  })
}
function prepareLate() {
  const record = preview.value
  if (!record) return
  const generation = viewGeneration
  const visible = () => active.value && viewGeneration === generation
  run(async () => {
    const decision = await uni.showModal({
      title: '转为历史补录草稿',
      content:
        '确认这些操作已实际发生？将保留原时间、内容和附件，用新编号替换本机草稿。提交后由兽医核实，不改变新版任务进度。',
      confirmText: '转为补录',
    })
    if (!decision.confirm || !visible()) return
    await convertToLate(record, visible)
    uni.showToast({ title: '已转为草稿，尚未提交', icon: 'none' })
  })
}
const modes = ['异常', '巡检', '批次', '草稿']
const state: Record<string, string> = {
  NORMAL: '正常', ABNORMAL: '异常', ACTIVE: '执行中', PAUSED: '已暂停', READY: '待结案',
  CLAIM: '接诊', TRANSFER: '转交', REQUEST_INFO: '退回补充', INFO_REASSIGN: '改派补充',
  OPEN_CASE: '转病例', LINK: '关联原件', CLOSE: '关闭', REQUEST_REVIEW: '请求复核', REOPEN: '重开',
  WAITING: '待接诊',
  IN_TRIAGE: '接诊中',
  NEEDS_INFO: '待补充',
  IN_CASE: '已建案',
  CLOSED: '已关闭',
  REVIEW: '待复核',
  WITHDRAWN: '已撤销',
  WITHDRAW: '撤销上报',
  DUPLICATE: '已判重',
  UNASSIGNED: '待分派',
  STARTED: '进行中',
  PENDING: '待执行',
  MOVED: '存栏变动待核对',
  CANCELLED: '已撤销',
  DONE: '已完成',
  draft: '本地草稿',
  uncertain: '待确认',
  sending: '发送中',
  conflict: '提交冲突',
  photoExpired: '照片已过期，请核验并换图',
  reused: '编号冲突，请核对原记录后另建修订',
}
const context = scope.value
const active = computed(() => context === scope.value && !!farm.value)
const busy = ref(false),
  error = ref(''),
  mode = ref(0),
  rows = ref<Row[]>([]),
  places = ref<Position[]>([]),
  drafts = ref<Summary[]>([]),
  detail = ref<Row>()
const form = ref(''),
  index = ref(-1),
  answers = ref<string[]>([]),
  checks = ref<string[]>([]),
  notes = ref(''),
  observed = ref(''),
  when = ref(''),
  reportIndex = ref(0)
function emptyIssue() {
  return { time: new Date().toISOString(), desc: '', number: '', unknown: false, high: false,
    files: [] as string[], pending: false, difference: '' }
}
const issues = ref([emptyIssue()])
const currentIssue = computed(() => issues.value[reportIndex.value])
const desc = computed({ get: () => currentIssue.value.desc, set: (v: string) => { currentIssue.value.desc = v } })
const number = computed({ get: () => currentIssue.value.number, set: (v: string) => { currentIssue.value.number = v } })
const editSlot = ref<{ key: string; saved: number }>()
type RecordRow = {
  taskId: string; answers: string; checklist: string; observedAt: string; observedCount: number
  outcome: string; stock: number; notes?: string; corrections?: string; incidents?: string
}
function historyView(record: RecordRow) {
  const choices: string[] = JSON.parse(record.answers)
  return {
    ...record,
    checks: (JSON.parse(record.checklist) as string[]).map((name,i) => ({name, answer: choices[i]})),
    links: JSON.parse(record.incidents || '[]') as {id: string; priority: string; status: string}[],
    edits: JSON.parse(record.corrections || '[]') as {at: string; changes: string; reason: string}[],
  }
}
const history = ref<ReturnType<typeof historyView>>()
const nextStep: Record<string, string> = {
  WAITING: '等待兽医接诊', UNASSIGNED: '等待管理者分派兽医', NEEDS_INFO: '请由获派人员按要求补充材料',
  IN_TRIAGE: '等待责任兽医分流', IN_CASE: '由主诊兽医跟进病例', CLOSED: '如有异议，原上报人可在 Web 申请复核',
  REVIEW: '等待责任兽医复核', DUPLICATE: '跟进原上报进度', WITHDRAWN: '已撤销，误撤请重新上报',
}
function local(value: string) {
  const dt = new Date(value)
  return new Date(dt.getTime() - dt.getTimezoneOffset()*60000).toISOString().slice(0,16)
}
const observation = computed(() => when.value ? local(when.value) : '')
const discovery = computed(() => form.value === '填写巡检' ? local(currentIssue.value.time) : observation.value)
function setClock(key: 'observation' | 'discovery', part: 'date' | 'time', value: string) {
  const previous = key === 'observation' ? observation.value : discovery.value
  const dt = new Date((part === 'date' ? value + previous.slice(10) : previous.slice(0,11) + value) + ':00')
  if (!Number.isFinite(+dt)) { error.value = '请核对时间'; return }
  if (Math.floor(+dt/60000) === Math.floor(Date.now()/60000)) dt.setTime(Date.now())
  if (key === 'observation' || form.value === '临时上报') when.value = dt.toISOString()
  else currentIssue.value.time = dt.toISOString()
}
function addIssue() {
  if (busy.value || issues.value.length >= 10 || form.value !== '填写巡检') return
  issues.value.push(emptyIssue())
  reportIndex.value = issues.value.length-1
}
function removeIssue() {
  const version = viewGeneration
  run(async () => {
    const i = reportIndex.value
    if (issues.value.length < 2 ||
        !(await uni.showModal({title: '移除异常 ' + (i+1), content: '移除此条内容和附件，保留其他异常。'})).confirm ||
        version !== viewGeneration || !active.value) return
    reportIndex.value = Math.max(0,i-1)
    issues.value.splice(i,1)
  })
}
function resetIssues() {
  reportIndex.value = 0
  issues.value = [emptyIssue()]
}
function snapshot() {
  return JSON.stringify([index.value,answers.value,notes.value,observed.value,when.value,issues.value])
}
const baseline = ref('')
const dirty = computed(() => !!form.value && active.value && snapshot() !== baseline.value)
watch(dirty, changed => {
  if (typeof uni === 'undefined') return
  if (changed) uni.enableAlertBeforeUnload?.({message:'填写内容尚未保存，确定放弃并离开吗？'})
  else uni.disableAlertBeforeUnload?.()
})
const pos = computed(() => places.value[index.value])
const report = computed(() => form.value === '临时上报' || answers.value.includes('ABNORMAL'))
const supplement = computed(
  () =>
    detail.value &&
    (detail.value.canRespond ||
      (['WAITING', 'IN_TRIAGE', 'UNASSIGNED'].includes(detail.value.status) &&
        (detail.value.mine || detail.value.vet === me.value?.user.login))),
)
function showPhoto(id: string) {
  const view = viewGeneration
  const source = detail.value
  if (!source) return
  run(() => photo(id, () => active.value && view === viewGeneration && source === detail.value))
}
const locked = ref(false)
let visible = true
function run(action: () => Promise<void>) {
  if (busy.value || locked.value || !active.value) return
  busy.value = true
  error.value = ''
  clearPreview()
  action()
    .catch((e) => (error.value = describe(e)))
    .finally(() => {
      busy.value = false
      if (active.value) drafts.value = draftList()
      void resumePage()
    })
}
async function list(i: number) {
  mode.value = i
  clearEntry()
  rows.value = []
  drafts.value = draftList()
  if (i === 2) places.value = await positions()
  if (i < 2) rows.value = await field<Row[]>(i ? '/inspection-tasks' : '/incidents')
}
function animals() {
  if (!busy.value) uni.navigateTo({ url: '/pages/animals/index' })
}
function prevention() {
  if (!busy.value) uni.navigateTo({ url: '/pages/prevention/index' })
}
function prescriptions() {
  if (!busy.value) uni.navigateTo({ url: '/pages/prescriptions/index' })
}
function clinical(mode: string) {
  if (!busy.value) uni.navigateTo({ url: '/pages/clinical/index?mode=' + mode })
}
function show(i: number) {
  run(() => list(i))
}
async function edit(title: string, row?: Row) {
  if (title !== '补充材料') places.value = await positions()
  detail.value = row
  index.value = row
    ? places.value.findIndex((p) => p.batchId === row.batchId && p.penId === row.penId)
    : -1
  checks.value = title === '填写巡检' ? JSON.parse(row!.checklist) : []
  answers.value = checks.value.map(() => '')
  notes.value = observed.value = ''
  editSlot.value = undefined
  resetIssues()
  when.value = new Date().toISOString()
  form.value = title
  baseline.value = snapshot()
}
async function openIncident(id: string) {
  if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(id))
    throw Error('记录已移交或无权查看')
  const view = viewGeneration
  const current = () => visible && active.value && view === viewGeneration
  try {
    const data = await field<Row>('/incidents/' + id)
    if (!current()) return
    if (data?.id !== id) throw Error('记录已移交或无权查看')
    detail.value = data
  } catch (e) {
    if (!current()) return
    if (e instanceof RequestError && [403, 404].includes(e.status)) throw Error('记录已移交或无权查看')
    throw e
  }
}
async function loadDetail(row: Row) {
  resetIssues()
  history.value = undefined
  if (mode.value === 0) return openIncident(row.id)
  if (mode.value === 1 && row.status === 'DONE') {
    const records = await field<RecordRow[]>('/inspection-records')
    const record = records.find(item => item.taskId === row.id)
    if (!record) throw Error('巡检记录不可用或已失去查看权限')
    history.value = historyView(record)
  }
  detail.value = row
}
function linkedIncident(id: string) {
  if (!busy.value && active.value && /^[a-f0-9-]{36}$/.test(id))
    uni.navigateTo({url: '/pages/work/index?mode=incident&id=' + id})
}
function open(row: Row) {
  run(() => loadDetail(row))
}
let deciding = false
function act(action: string, title: string) {
  run(async () => {
    const r = detail.value!
    const generation = viewGeneration
    if (action === 'withdraw' && !r.canWithdraw) return
    const reason = desc.value.trim()
    if (!['claim', 'start'].includes(action) && !reason) throw Error('请填写原因')
    if (
      !(
        await uni.showModal({
          title,
          content: r.house + ' · ' + r.pen + ' · ' + r.batch + (action === 'withdraw' ? '，撤销将取消接诊待办并通知相关人员，记录保留且不可恢复。确认撤销？' : '，确认继续？'),
        })
      ).confirm
    )
      return
    if (!active.value || generation !== viewGeneration || detail.value !== r) return
    deciding = true
    try {
      await onlineDecision(
        context,
        (mode.value ? '/inspection-tasks/' : '/incidents/') + r.id + '/' + action,
        r.rowVersion,
        reason,
      )
    } catch (e) {
      if (!active.value || generation !== viewGeneration) return
      if (e instanceof RequestError && ['DECISION_UNCERTAIN', 'PENDING_FEEDBACK'].includes(e.message)) {
        await list(3)
        error.value = describe(e)
        return
      }
      if (!['claim', 'withdraw'].includes(action) || !(e instanceof RequestError) || ![403, 404, 409, 412].includes(e.status)) throw e
      detail.value = undefined
      rows.value = []
      const message = action === 'withdraw' ? '上报状态或权限已变更，请核对撤销结果' : e.vet
        ? '本次接诊未生效，当前负责人为 ' + e.vet
        : '接诊状态或权限已变更，请核对最新队列'
      try {
        await list(0)
      } catch {
        if (active.value && generation === viewGeneration)
          error.value = message + '。队列刷新失败，请重试'
        return
      }
      if (active.value && generation === viewGeneration) error.value = message
      return
    } finally {
      deciding = false
    }
    if (active.value && generation === viewGeneration) await list(mode.value)
  })
}
function picture() {
  const issue = currentIssue.value
  run(async () => {
    if (issue.files.length < 6) issue.files.push(await upload())
  })
}
function asTime(value: string) {
  if (!Number.isFinite(Date.parse(value)) || Date.parse(value) > Date.now()) throw Error('请填写实际时间，不能晚于当前时间')
  return value
}
function make(working = false): Draft {
  const r = detail.value, p = pos.value, who = owner(context)
  const previous = editSlot.value
  if (previous && !box.list(who).some(d => d.key === previous.key && d.saved === previous.saved &&
      d.state === 'draft' && !d.lateKey && !d.retryKey)) throw Error('原草稿已变化，请重新核对')
  const key = previous?.key ?? uuid()
  const add = form.value === '补充材料', inspect = form.value === '填写巡检'
  if (!add && !p && (inspect || !working)) throw Error('请选择在栏批次')
  if (!working && inspect && (answers.value.includes('') || !Number.isInteger(+observed.value) ||
      +observed.value < 1)) throw Error('请核对观察头数并逐项确认')
  if (!working && inspect && r?.slotStart && Date.parse(when.value) < Math.floor(Date.parse(r.slotStart)/1000)*1000)
    throw Error('观察时间不能早于巡检时段开始时间')
  function attachment(issue: ReturnType<typeof emptyIssue>) {
    if (!working && !issue.desc.trim()) throw Error('请填写现场描述')
    return { description: working ? issue.desc : issue.desc.trim(), attachmentIds: [...issue.files], attachmentPending: issue.pending }
  }
  function incident(issue: ReturnType<typeof emptyIssue>, i: number) {
    try {
      if (!working && !issue.unknown && (!Number.isInteger(+issue.number) || +issue.number < 1))
        throw Error('请核对异常头数')
      const time = inspect ? issue.time : when.value
      return {
        ...attachment(issue), batchId: p?.batchId, houseId: p?.houseId, penId: p?.penId,
        occurredAt: working ? time : asTime(time), countUnknown: issue.unknown,
        affectedCount: issue.unknown ? null : working ? issue.number : +issue.number,
        priority: issue.high ? 'HIGH' : 'NORMAL', discrepancy: issue.difference,
      }
    } catch(e) {
      reportIndex.value = i
      throw Error((inspect ? '异常 ' + (i+1) + ' · ' : '') + describe(e))
    }
  }
  const payload = add ? attachment(currentIssue.value) : inspect ? {
    clientEventId: key, observedAt: working ? when.value : asTime(when.value),
    observedCount: working ? observed.value : +observed.value,
    notes: notes.value, answers: [...answers.value],
    outcome: report.value ? 'ABNORMAL' : 'NORMAL',
    incidents: report.value || working ? issues.value.map(incident) : [],
  } : { ...incident(issues.value[0],0), clientEventId: key }
  return {
    ...who, key, saved: Date.now(), state: 'draft',
    kind: working ? 'working' : add ? 'command' : 'health',
    title: form.value + ' · ' + (add ? r!.pen : p?.label || '尚未选栏'),
    version: r?.rowVersion,
    position: add || !p ? undefined : { batchId: p.batchId, penId: p.penId, version: p.version },
    path: add ? '/incidents/' + r!.id + '/supplements' : inspect ? '/inspection-tasks/' + r!.id + '/submit' : '/incidents',
    payload,
  }
}
function editable(d: Draft) {
  return d.state === 'draft' && !d.retryKey && !d.lateKey &&
    (d.kind === 'working' || d.kind === 'health' || d.path.endsWith('/supplements'))
}
function continueEditing(d: Summary) {
  const generation = viewGeneration
  run(async () => {
    const check = await previewDraft(d)
    if (!editable(check) || check.readOnly || !active.value || generation !== viewGeneration) return
    const [, kind, id] = check.path.split('/')
    const inspection = kind === 'inspection-tasks'
    const row = !id ? undefined : inspection
      ? (await field<Row[]>('/inspection-tasks')).find(r => r.id === id)
      : await field<Row>('/incidents/' + id)
    if (id && (!row || row.rowVersion !== check.version ||
        (inspection && (row.login !== me.value?.user.login || row.status !== 'STARTED'))))
      throw Error('任务已变化，请重新核对')
    const fresh = check.path.endsWith('/supplements') ? [] : await positions()
    if (!active.value || generation !== viewGeneration) return
    const match = check.position ? fresh.findIndex(p => p.batchId === check.position!.batchId &&
      p.penId === check.position!.penId && p.version === check.position!.version) : -1
    if (check.position && match < 0) throw Error('舍栏或批次已变化，请重新核对')
    const payload = check.payload
    const raw = inspection && Array.isArray(payload.incidents) ? payload.incidents : [payload]
    const next = raw.map(item => ({
      time: String(item.occurredAt || new Date().toISOString()),
      desc: String(item.description ?? ''), number: String(item.affectedCount ?? ''),
      unknown: !!item.countUnknown, high: item.priority === 'HIGH',
      files: Array.isArray(item.attachmentIds) ? [...item.attachmentIds] as string[] : [],
      pending: !!item.attachmentPending, difference: String(item.discrepancy ?? ''),
    }))
    checks.value = inspection ? JSON.parse(row!.checklist) : []
    answers.value = inspection && Array.isArray(payload.answers) ? [...payload.answers] : []
    if (answers.value.length !== checks.value.length) throw Error('检查项已变化，请重新核对')
    detail.value = row
    places.value = fresh
    index.value = match
    notes.value = String(payload.notes ?? '')
    observed.value = String(payload.observedCount ?? '')
    when.value = String(payload.observedAt || payload.occurredAt || new Date().toISOString())
    reportIndex.value = 0
    issues.value = next.length ? next : [emptyIssue()]
    editSlot.value = { key: check.key, saved: check.saved }
    mode.value = inspection ? 1 : 0
    form.value = inspection ? '填写巡检' : id ? '补充材料' : '临时上报'
    baseline.value = snapshot()
  })
}
function saveable() {
  try { return make() } catch { return make(true) }
}
async function send(d: Summary | Draft) {
  await transmit(d)
  uni.showToast({ title: '服务端已接收' })
}
function save(now: boolean) {
  run(async () => {
    const d = now ? make() : saveable()
    box.save(d)
    await list(3)
    if (now) await send(d)
  })
}
function remove(d: Summary) {
  const generation = viewGeneration
  run(async () => {
    if (
      (
        await uni.showModal({
          title: '移除本地记录',
          content: '不会撤销已送达的业务。待确认记录请先核对回执，避免重复上报。',
        })
      ).confirm &&
      generation === viewGeneration &&
      active.value
    )
      box.discard(d)
  })
}
function choose(e: { detail: { value: string | number } }) {
  index.value = Number(e.detail.value)
}
function back() {
  run(async () => {
    const generation = viewGeneration
    if (dirty.value) {
      const decision = await uni.showModal({
        title: '尚有未保存的内容', content: '返回列表将放弃本次修改。可先留在表单保存到本机。',
        confirmText: '放弃修改', cancelText: '继续填写',
      })
      if (!decision.confirm || generation !== viewGeneration || !active.value) return
    }
    await list(editSlot.value ? 3 : mode.value)
  })
}
let resume = false
onLoad((q) =>
  run(async () => {
    // The detail endpoint checks the current farm and actor. Fetch the full list only on return.
    if (q?.mode === 'incident' && q.id) return openIncident(q.id)
    if (q?.mode === 'report' && canReport.value) await edit('临时上报')
    else {
      await list(q?.mode === 'drafts' ? 3 : q?.mode === 'inspection' ? 1 : 0)
      if (q?.id) {
        const r = rows.value.find((x) => x.id === q.id)
        if (!r) throw Error('记录已移交或无权查看')
        await loadDetail(r)
      }
    }
  }),
)
onHide(() => {
  visible = false
  locked.value = true
  viewGeneration++
  if (deciding) {
    detail.value = undefined
    rows.value = []
    desc.value = ''
    mode.value = 3
  }
  clearPreview()
  resume = true
})
onShow(() => {
  visible = true
  void resumePage()
})
const canStoreOffline = ref(false)
function storeOffline() {
  if (!visible || !locked.value || !active.value || busy.value || !form.value || !canStoreOffline.value)
    return
  try {
    box.save(saveable())
    canStoreOffline.value = false
    clearEntry()
    mode.value = 3
    error.value = '已保存到本机，尚未提交。请在 24 小时内联网核对草稿。'
  } catch (e) {
    error.value = describe(e)
  }
}
function retryResume() {
  error.value = ''
  resume = true
  void resumePage()
}
function clearEntry() {
  detail.value = undefined
  rows.value = []
  places.value = []
  form.value = notes.value = observed.value = when.value = ''
  resetIssues()
  history.value = undefined
  editSlot.value = undefined
  checks.value = []
  answers.value = []
  index.value = -1
}
async function resumePage() {
  if (!visible || !resume || busy.value || !active.value) return
  resume = false
  canStoreOffline.value = false
  busy.value = true
  const generation = viewGeneration
  const current = () => visible && generation === viewGeneration && active.value
  try {
    await refresh()
    if (!current()) return
    const old = detail.value
    const selected = pos.value
    if (!old && !form.value) {
      await list(mode.value)
    } else {
      if (form.value === '临时上报' && !canReport.value) throw new RequestError(403, 'ACTION_FORBIDDEN')
      if (old) {
        const latest =
          mode.value === 1
            ? (await field<Row[]>('/inspection-tasks')).find((r) => r.id === old.id)
            : await field<Row>('/incidents/' + old.id)
        if (!current()) return
        if (
          !latest ||
          latest.id !== old.id ||
          latest.rowVersion !== old.rowVersion ||
          latest.status !== old.status
        )
          throw new RequestError(412, 'CHANGED')
        if (
          form.value === '填写巡检' &&
          (!worker.value ||
            latest.login !== me.value?.user.login ||
            latest.status !== 'STARTED' ||
            latest.checklist !== old.checklist ||
            latest.batchId !== old.batchId ||
            latest.penId !== old.penId)
        )
          throw new RequestError(403, 'ACTION_FORBIDDEN')
        if (mode.value === 1 && latest.status === 'DONE') await loadDetail(latest)
        else detail.value = latest
        if (form.value === '补充材料' && !supplement.value)
          throw new RequestError(403, 'ACTION_FORBIDDEN')
      }
      if (form.value && form.value !== '补充材料') {
        const fresh = await positions()
        if (!current()) return
        const match = selected
          ? fresh.findIndex(
              (p) =>
                p.batchId === selected.batchId &&
                p.penId === selected.penId &&
                p.houseId === selected.houseId &&
                p.version === selected.version,
            )
          : -1
        if (match < 0 && (selected || form.value === '填写巡检')) throw new RequestError(412, 'MOVED')
        places.value = fresh
        index.value = match
      }
      rows.value = []
    }
    if (current()) locked.value = false
  } catch (e) {
    if (!current()) return
    error.value = describe(e)
    canStoreOffline.value = !!form.value && (!(e instanceof RequestError) || e.status >= 500)
    if (e instanceof RequestError && [401, 403, 404, 412].includes(e.status)) {
      clearEntry()
      locked.value = false
    }
  } finally {
    busy.value = false
    if (visible && resume) void resumePage()
  }
}
</script>
<template>
  <view class="screen">
    <view v-if="!active" class="warning">身份或权限发生变化，请返回首页重新进入。</view>
    <view v-else-if="locked" class="card">
      <view v-if="busy" class="muted">正在核对授权和现场记录…</view>
      <template v-else
        ><view class="warning">{{ error || '请联网核对现场记录' }}</view
        ><button @tap="retryResume">重新核对</button
        ><button v-if="canStoreOffline" @tap="storeOffline">
          仅保存已填记录到本机（24 小时）
        </button></template
      >
    </view>
    <template v-else>
      <view class="line"
        ><view class="heading grow">{{ farm?.name }}</view
        ><button v-if="form || detail" size="mini" @tap="back">返回列表</button></view
      >
      <view v-if="busy" class="muted">处理中…</view>
      <view v-if="error" class="warning">{{ error }}</view>
      <view v-if="form" class="card">
        <view class="heading">{{ form }}</view>
        <view v-if="form !== '补充材料'" class="muted">按手机当地时间填写，统计按猪场时区归日。存栏以事发时记录为准。</view>
        <picker
          v-if="form === '临时上报'"
          :value="index < 0 ? 0 : index"
          :range="places"
          range-key="label"
          @change="choose"
          >{{ pos?.label || '选择舍栏与批次' }}</picker
        >
        <view v-else>{{ detail?.house }} · {{ detail?.pen }} · {{ detail?.batch }}</view>
        <template v-if="form === '填写巡检'">
          <view>实际观察时间</view>
          <view class="line">
            <picker class="grow" mode="date" :value="observation.slice(0,10)" @change="setClock('observation','date',$event.detail.value)">{{observation.slice(0,10)}}</picker>
            <picker class="grow" mode="time" :value="observation.slice(11)" @change="setClock('observation','time',$event.detail.value)">{{observation.slice(11)}}</picker>
          </view>
          <input v-model="observed" type="number" placeholder="观察头数" />
          <view v-for="(item, i) in checks" :key="i" class="line"
            ><text class="grow">{{ item }}</text>
            <button
              size="mini"
              :type="answers[i] === 'NORMAL' ? 'primary' : 'default'"
              @tap="answers[i] = 'NORMAL'"
            >
              正常
            </button>
            <button
              size="mini"
              :type="answers[i] === 'ABNORMAL' ? 'warn' : 'default'"
              @tap="answers[i] = 'ABNORMAL'"
            >
              异常
            </button></view
          >
          <textarea v-model="notes" placeholder="巡检备注" :maxlength="1000" />
        </template>
        <template v-if="report">
          <template v-if="form === '填写巡检'">
            <view class="heading">异常明细 · {{ issues.length }}/10</view>
            <view class="issue-tabs">
              <button v-for="(issue,i) in issues" :key="i" size="mini" :disabled="busy"
                :type="reportIndex === i ? 'primary' : 'default'" @tap="reportIndex = i">
                {{ i + 1 }} {{ issue.high ? '紧急' : issue.desc.trim() ? '已填' : '待填' }}
              </button>
            </view>
            <view class="line">
              <button class="grow" size="mini" :disabled="busy || issues.length >= 10" @tap="addIssue">添加异常</button>
              <button v-if="issues.length > 1" size="mini" :disabled="busy" @tap="removeIssue">移除当前条</button>
            </view>
          </template>
          <view>{{ form === '填写巡检' ? '异常 ' + (reportIndex+1) + ' · ' : '' }}实际发现时间</view>
          <view class="line">
            <picker class="grow" mode="date" :value="discovery.slice(0,10)" @change="setClock('discovery','date',$event.detail.value)">{{discovery.slice(0,10)}}</picker>
            <picker class="grow" mode="time" :value="discovery.slice(11)" @change="setClock('discovery','time',$event.detail.value)">{{discovery.slice(11)}}</picker>
          </view>
          <view class="line"><text class="grow">头数暂不清楚</text>
            <switch :checked="currentIssue.unknown" @change="currentIssue.unknown = !currentIssue.unknown" />
          </view>
          <template v-if="!currentIssue.unknown">
            <input v-model="number" type="number" placeholder="异常头数" />
            <input v-model="currentIssue.difference" :maxlength="240" placeholder="若超过事发存栏，请说明原因" />
          </template>
          <view class="line"><text class="grow">紧急上报</text>
            <switch :checked="currentIssue.high" @change="currentIssue.high = !currentIssue.high" />
          </view>
        </template>
        <template v-if="report || form === '补充材料'">
          <textarea v-model="desc" :maxlength="2000" placeholder="现场情况与观察到的异常" />
          <button :disabled="busy || currentIssue.files.length >= 6" @tap="picture">
            上传现场照片（{{ currentIssue.files.length }}/6）
          </button>
          <view v-for="(file,i) in currentIssue.files" :key="file" class="line">
            <text class="grow">照片 {{ i+1 }} 已上传</text>
            <button size="mini" :disabled="busy" @tap="currentIssue.files.splice(i,1)">移除</button>
          </view>
          <view class="line"><text class="grow">附件稍后补充</text>
            <switch :checked="currentIssue.pending" @change="currentIssue.pending = !currentIssue.pending" />
          </view>
        </template>
        <button type="primary" :disabled="busy" @tap="save(true)">提交</button>
        <button :disabled="busy" @tap="save(false)">保存到本机，24 小时内提交</button>
      </view>
      <view v-else-if="detail" class="card">
        <view class="heading">{{ detail.name || detail.batch }} · {{ state[detail.status] }}</view>
        <view>{{ detail.house }} · {{ detail.pen }}</view
        ><view selectable>{{ detail.id }}</view>
        <template v-if="mode === 0">
          <view :class="detail.priority === 'HIGH' ? 'warning' : 'muted'">
            {{ detail.priority === 'HIGH' ? '紧急上报' : '普通上报' }} · 上报人 {{ detail.reporter || '未提供' }}
          </view>
          <view v-if="detail.occurredAt">发现时间 · {{ new Date(detail.occurredAt).toLocaleString() }}</view>
          <view v-if="detail.receivedAt">收到时间 · {{ new Date(detail.receivedAt).toLocaleString() }}</view>
          <view>受影响 · {{ detail.countUnknown ? '待核实' : detail.affectedCount ? detail.affectedCount + ' 头' : '未提供' }} · 事发存栏 {{ detail.stock != null ? detail.stock + ' 头' : '未提供' }}</view>
          <view v-if="detail.discrepancy">数量说明 · {{ detail.discrepancy }}</view>
          <view>{{ detail.description }}</view>
          <view v-if="detail.attachmentPending" class="warning">现场附件待补</view>
          <view v-if="detail.vet">处理兽医 · {{ detail.vet }}</view>
          <view v-if="detail.firstAcceptedAt">首次接诊 · {{ new Date(detail.firstAcceptedAt).toLocaleString() }}</view>
          <view v-if="detail.originalStatus">原件进度 · {{ state[detail.originalStatus] }}</view>
          <view v-if="detail.caseNo">病例 {{ detail.caseNo }} · {{ detail.caseProgress === 'CLOSED' ? '已结案' : state[detail.caseProgress || ''] || '评估中' }} · {{ detail.confirmed ? '已专业确认' : '待专业确认' }}</view>
          <view v-if="detail.feedback">兽医反馈 · {{ detail.feedback }}</view>
          <view v-if="detail.caseSummary">结案摘要 · {{ detail.caseSummary }}</view>
          <view v-if="detail.caseProgress !== 'CLOSED' && (detail.status !== 'CLOSED' || detail.mine)" class="muted">{{nextStep[detail.status]}}</view>
        </template>
        <template v-if="history">
          <view class="heading">巡检结果 · {{ state[history.outcome] }}</view>
          <view>{{new Date(history.observedAt).toLocaleString()}}</view>
          <view>观察 {{ history.observedCount }} 头 · 当时存栏 {{ history.stock }} 头</view>
          <view v-for="(item,j) in history.checks" :key="j">{{ item.name }} · {{ state[item.answer] }}</view>
          <view v-if="history.notes">备注 · {{ history.notes }}</view>
          <view v-for="(change,j) in history.edits" :key="j" class="card">
            <view class="muted">追加更正 · {{ new Date(change.at).toLocaleString() }}</view>
            <view>原因 · {{ change.reason }}</view><view>{{change.changes}}</view>
          </view>
          <button v-for="link in history.links" :key="link.id" :disabled="busy" @tap="linkedIncident(link.id)">
            关联异常 {{ link.id.slice(0,8).toUpperCase() }} · {{ link.priority === 'HIGH' ? '紧急 · ' : '' }}{{state[link.status]}}
          </button>
          <view class="muted">如需更正，请在 Web 端巡检记录中办理。</view>
        </template>
        <button v-for="(f, i) in detail.files" :key="f.id" @tap="showPhoto(f.id)">
          现场照片 {{ i + 1 }}
        </button>
        <view v-for="(s, i) in detail.supplements" :key="i">{{ s.author }} · {{ s.description }}</view>
        <view v-for="(e, i) in detail.events" :key="i">
          <view class="muted">{{ new Date(e.happenedAt).toLocaleString() }} · {{ state[e.action] || '处理记录' }}</view>
          <view>{{ e.action === 'WITHDRAW' ? '撤销原因：' : '' }}{{ e.note }} {{e.feedback}}</view>
        </view>
        <template v-if="mode === 1 && detail.login === me?.user.login">
          <button v-if="detail.status === 'PENDING'" @tap="act('start', '开始巡检')">开始巡检</button>
          <button v-if="detail.status === 'STARTED'" @tap="run(() => edit('填写巡检', detail))">
            填写巡检
          </button>
        </template>
        <template v-if="mode === 0">
          <button v-if="supplement" @tap="run(() => edit('补充材料', detail))">补充材料</button>
          <template v-if="detail.canWithdraw">
            <textarea v-model="desc" :maxlength="240" placeholder="撤销原因（必填）" />
            <button type="warn" :disabled="busy || !desc.trim()" @tap="act('withdraw', '撤销上报')">撤销上报</button>
          </template>
          <template v-if="vet && detail.canTriage">
            <button v-if="detail.status === 'WAITING'" type="primary" @tap="act('claim', '确认接诊')">
              接诊
            </button>
            <template v-if="detail.status === 'IN_TRIAGE'">
              <textarea v-model="desc" :maxlength="240" placeholder="建案原因或需补充的内容" />
              <button type="primary" @tap="act('open-case', '新建病例')">新建病例</button>
              <button @tap="act('request-info', '退回补充')">退回补充</button>
            </template></template
          ></template
        >
      </view>
      <template v-else>
        <view class="line"
          ><button
            v-for="(name, i) in modes"
            :key="name"
            class="grow"
            size="mini"
            :type="mode === i ? 'primary' : 'default'"
            @tap="show(i)"
          >
            {{ name }}
          </button></view
        >
        <view class="line"
          ><button class="grow" @tap="clinical('care')">方案执行</button
          ><button v-if="worker" class="grow" @tap="prescriptions">用药执行</button
          ><button v-if="vet" class="grow" @tap="clinical('cases')">病例与会诊</button></view
        >
        <view class="line"
          ><button class="grow" @tap="prevention">防疫任务</button
          ><button class="grow" @tap="animals">个体档案</button></view
        ><button v-if="mode === 0 && canReport" type="primary" @tap="run(() => edit('临时上报'))">
          临时异常上报
        </button>
        <template v-if="mode === 3">
          <view class="muted"
            >草稿仅在本机保留 24
            小时。联网核验权限和版本后可查看内容。待确认会先查回执，冲突请核对原记录后重新填写。</view
          >
          <view v-for="d in drafts" :key="d.key" class="card">
            <view
              >{{
                d.decision
                  ? d.category === 'care-tasks'
                    ? '开始处置'
                    : categories[d.decision]
                  : d.lateKey
                    ? '历史补录'
                    : categories[d.category] || '现场记录'
              }}
              · {{ d.unfinished ? '未填写完成' : state[d.state] }}</view
            >
            <view class="muted">{{ new Date(d.saved).toLocaleString() }}</view>
            <view class="muted" selectable>{{ d.retryKey || d.lateKey || d.key }}</view>
            <view v-if="d.decision" class="muted">仅查询结果，不会重新提交操作。</view>
            <template v-else-if="preview && preview.key === d.key">
              <view>{{ preview.title }}</view>
              <view v-if="preview.stockReview" class="warning">旧草稿缺少库存用量，只能核对回执；确认未送达后请联系管理者核对原记录，不得重复实际执行。</view>
                <view v-else-if="preview.readOnly" class="warning">原任务已变化，不能作为当前执行提交。</view>
              <view v-for="(line, i) in previewLines" :key="i">{{ line }}</view>
              <button
                v-if="expiredPhoto && (!preview.readOnly || preview.lateVersion !== undefined)"
                :disabled="busy"
                @tap="reselectPhoto"
              >
                重新选择{{ expiredPhoto.index ? '异常 ' + expiredPhoto.index + ' 的' : '' }}第
                {{ expiredPhoto.position + 1 }} 张照片
              </button>
              <button v-else-if="preview.lateVersion !== undefined" :disabled="busy" @tap="prepareLate">
                转为历史补录草稿
              </button>
              <button v-if="editable(preview)" :disabled="busy" @tap="continueEditing(d)">继续填写</button>
              <button @tap="clearPreview">收起内容</button>
            </template>
            <button v-else :disabled="busy" @tap="inspectDraft(d)">核验并查看</button>
            <button
              v-if="!d.unfinished && d.state !== 'reused' && d.state !== 'photoExpired'"
              :disabled="busy"
              type="primary"
              @tap="run(() => send(d))"
            >
              {{ d.decision ? '核对回执' : d.state === 'draft' ? '提交' : '核对回执并尝试补传' }}
            </button>
            <button :disabled="busy" @tap="remove(d)">移除本地记录</button>
          </view>
        </template>
        <template v-else-if="mode === 2"
          ><view v-for="p in places" :key="p.batchId + p.penId" class="card">{{
            p.label
          }}</view></template
        >
        <view v-else v-for="r in rows" :key="r.id" class="card" @tap="open(r)">
          <view class="heading">{{ r.name || r.batch }} · {{ state[r.status] }}</view>
          <view>{{ r.house }} · {{ r.pen }} {{ r.priority === 'HIGH' ? '紧急' : '' }}</view>
          <view class="muted">{{ r.description || r.login }}</view>
        </view>
        <view
          v-if="
            !busy && !error && !(mode === 3 ? drafts.length : mode === 2 ? places.length : rows.length)
          "
          class="card muted"
          >暂无记录</view
        >
      </template>
    </template>
  </view>
</template>

<style scoped>
.issue-tabs { display: flex; flex-wrap: wrap; gap: 12rpx; margin-top: 16rpx }
.issue-tabs button { margin: 0 }
</style>
