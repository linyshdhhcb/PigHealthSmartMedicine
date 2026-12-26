<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ClipboardListIcon, StethoscopeIcon, FileValidationIcon, UserIcon, CalendarClockIcon, BarnsIcon } from '@hugeicons/core-free-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import { downloadAttachment } from '@/shared/components/attachment-preview/attachment'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { type CasePosition, positionLabel } from '@/shared/domain/casePosition'
import { defineAsyncComponent, computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import {
  ElAlert,
  ElImage,
  ElButton,
  ElCard,
  ElTag,
  ElInput,
  ElForm,
  ElFormItem,
  ElSelect,
  ElOption,
  ElDatePicker,
  ElDescriptions,
  ElDescriptionsItem,
  ElTable,
  ElTableColumn,
  ElEmpty,
  ElMessage,
  ElDivider,
  ElSkeleton,
  ElTimeline,
  ElTimelineItem,
} from 'element-plus'
import { consultationGuard } from '../../../../shared/consultation'
import { useSession } from '@/stores/session'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import CaseDiseasePanel from './components/CaseDiseasePanel.vue'
import { time, err } from '@/shared/utils/format'
const RichTextEditor = defineAsyncComponent(() => import('@/shared/components/rich-text/RichTextEditor.vue'))
type Summary = {
  id: string
  caseNo: string
  owner: boolean
  vet: string
  consultationId: string
  phase: string
  roundId: string
  roundNo: number
  rowVersion: number
  updatedAt?: string
}
type Step = { ordinal: number; worker: string; content: string; feedbackRequired: string; dueAt: string }
type Plan = {
  additionalTasks?: Step[]
  id: string
  status: string
  revision: number
  rowVersion: number
  content: string
  worker: string
  dueAt: string
  followUpDueAt: string
  feedbackRequired: string
  reason: string
  incidentId: string
  targetPenId: string
  targetHouse: string
  targetPen: string
  locationVersion: number
  confirmationId: string
  signedAt: string
}
type Detail = Summary & {
  related?: {id:string; caseNo:string}[]
  executionHistory?: {taskId:string; revision:number; ordinal:number; action:string; occurredAt:string}[]
  animals?: { id: string; earTag: string; incidentId: string }[]
  files: { id: string; incidentId: string }[]
  positions?: CasePosition[]
  sources: {
    id: string
    recordId: string
    observedCount: number
    inspectionNotes: string
    corrections: string
    house: string
    pen: string
    batch: string
    description: string
    supplements: string
    occurredAt: string
    stock: number
    penId: string
    locationVersion: number
  }[]
  tasks?: {
    id: string
    planStatus: string
    pendingVerifications: number
    ordinal: number
    revision: number
    worker: string
    status: string
  }[]
  rounds: {
    roundNo: number
    openedAt: string
    closedAt: string
    conclusion: string
    summary: string
    reason: string
  }[]
  reviews: {
    id: string
    roundNo: number
    findings: string
    remaining: string
    nextSteps: string
    decision: string
    reviewedAt: string
  }[]
  notes: {
    evidence?: string
    needsReview?: boolean
    id: string
    roundId: string
    kind: string
    currentConfirmation: boolean
    body: string
    author: string
    createdAt: string
  }[]
  consultations: {
    createdAt: string
    id: string
    purpose: string
    active: boolean
    vet: string
    expiresAt: string
    revokedAt: string
  }[]
  plans: Plan[]
  people?: { role: string; memberId: string; login: string; penId: string }[]
}
const props = defineProps<{ target: string }>()
const emit = defineEmits<{ changed: []; open: [page: string, id: string] }>()
const s = useSession()
const rows = ref<Summary[]>([]),
  detail = ref<Detail>(),
  filter = ref(''),
  draftFilter = ref(''),
  loading = ref(false),
  error = ref('')
const labels: Record<string, string> = {
  FINISHED: '已结束',
  CLOSED: '已结案',
  REVIEW: '待复查',
  READY: '待结案',
  ASSESSMENT: '评估中',
  discard: '撤销草稿',
  'follow-ups': '记录复查',
  close: '正式结案',
  reopen: '重开病例',
  PENDING: '待执行',
  STARTED: '执行中',
  BLOCKED: '受阻',
  CANCELLED: '已撤销',
  DONE: '已完成',
  FACT: '现场事实',
  QUESTION: '待核实项',
  AI_DRAFT: '已采纳的辅助草稿',
  OPINION: '会诊意见',
  CONFIRMATION: '专业确认',
  DRAFT: '草稿',
  ACTIVE: '执行中',
  PAUSED: '已暂停',
  SUPERSEDED: '历史版本',
  consultations: '邀请会诊',
  revoke: '撤销会诊',
  plans: '拟定方案',
  sign: '签发方案',
  supersede: '签发新版',
  pause: '暂停方案',
  resume: '确认恢复',
}
function matchesFilter(row: Summary) {
  return (row.caseNo + ' ' + row.vet).toLowerCase().includes(filter.value.toLowerCase())
}
const shown = computed(() => rows.value.filter(matchesFilter))
const filtersOpen = ref(false)
const mobileDetail = ref(Boolean(props.target))
const detailHeading = ref<HTMLElement>()
const listHeading = ref<HTMLElement>()
function openFilters() {
  draftFilter.value = filter.value
  filtersOpen.value = true
}
function applyFilter() {
  filter.value = draftFilter.value.trim()
  filtersOpen.value = false
  mobileDetail.value = false
  // A filtered-out case must not continue to look like the selected result.
  if (detail.value && !matchesFilter(detail.value)) clearDetail()
}
function resetFilter() {
  draftFilter.value = ''
  filter.value = ''
}
const showHistory = ref(false)
const actionNames: Record<string,string> = {
  ASSIGN:'派发', START:'开始', PARTIAL:'部分执行', COMPLETE:'已完成', BLOCK:'受阻',
  TERMINATE:'终止', LATE:'历史补录',
}
const events = computed(() => historyOf(detail.value))
function historyOf(d?:Detail) {
  const items: { at: string; text: string; task?: string }[] = []
  if (!d) return items
  function add(at:string, text:string, task?:string) {
    if (at && Number.isFinite(Date.parse(at))) items.push({at,text,task})
  }
  for (const r of d.sources) add(r.occurredAt, (r.recordId?'巡检上报':'临时上报')+' · '+r.house+' / '+r.pen)
  for (const r of d.rounds) {
    add(r.openedAt,'第 '+r.roundNo+' 轮 · '+(r.roundNo===1?'立案':'重开'))
    add(r.closedAt,'第 '+r.roundNo+' 轮 · 已结案')
  }
  for (const r of d.consultations) {
    add(r.createdAt,'邀请会诊 · '+r.vet)
    add(r.revokedAt,'撤销会诊 · '+r.vet)
  }
  for (const r of d.notes) add(r.createdAt,(labels[r.kind] || '病例记录')+' · '+r.author)
  for (const r of d.plans) add(r.signedAt,'签发方案 V'+r.revision)
  for (const r of d.executionHistory || []) add(r.occurredAt,
    '方案 V'+r.revision+' · 任务 '+r.ordinal+' · '+(actionNames[r.action] || '执行记录'),r.taskId)
  for (const r of d.reviews) add(r.reviewedAt,'第 '+r.roundNo+' 轮复查 · '+(r.decision==='READY'?'可结案':'继续跟进'))
  return items.sort((a,b)=>Date.parse(b.at)-Date.parse(a.at))
}
const exporting = ref(false)
async function exportClosedCase() {
  const previous = detail.value
  if (!previous?.owner || previous.phase !== 'CLOSED' || exporting.value || !guard.valid()) return
  const start = generation
  exporting.value = true
  try {
    const fresh = await s.api<Detail>(s.base + '/cases/' + previous.id)
    if (start !== generation || previous !== detail.value || !guard.valid()) return
    if (!fresh.owner || fresh.id !== previous.id || fresh.phase !== 'CLOSED' || fresh.roundId !== previous.roundId) {
      clearDetail()
      error.value = '病例状态或访问权限已变化，请刷新后重新核对'
      return
    }
    const summary = {
      caseNo: fresh.caseNo, exportedAt: new Date().toISOString(),
      timeline: historyOf(fresh).map(({at,text})=>({at,text})),
      rounds: fresh.rounds.map(({roundNo,openedAt,closedAt,summary,conclusion})=>
        ({roundNo,openedAt,closedAt,summary,conclusion})),
      reviews: fresh.reviews.map(({roundNo,reviewedAt,findings,remaining,nextSteps,decision})=>
        ({roundNo,reviewedAt,findings,remaining,nextSteps,decision}))
    }
    downloadAttachment(new Blob([JSON.stringify(summary,null,2)]), 'case-'+fresh.id+'.json')
  } catch (e) {
    if (start === generation) error.value = err(e)
  } finally { exporting.value = false }
}
async function selectCase(row: Pick<Summary,'id'>) {
  showHistory.value = false
  await load(row.id)
  if (detail.value?.id !== row.id) return
  mobileDetail.value = true
  await nextTick()
  detailHeading.value?.focus({ preventScroll: false })
}
async function returnToList() {
  mobileDetail.value = false
  await nextTick()
  const button = detail.value && document.getElementById('case-view-' + detail.value.id)
  if (button) button.focus()
  else listHeading.value?.focus()
}
function statusText(row: Summary) {
  return row.owner ? labels[row.phase] || '评估中' : '受邀会诊'
}
function statusTone(row: Summary) {
  return row.owner && ['REVIEW', 'READY'].includes(row.phase) ? 'attention' : 'normal'
}
const photos = ref<Record<string, string>>({})
function clearImages() {
  for (const url of Object.values(photos.value)) URL.revokeObjectURL(url)
  photos.value = {}
}
async function viewFile(id: string) {
  const original = detail.value
  try {
    const file = await s.api<Blob>(s.base + '/files/' + id + '/content')
    if (original && original === detail.value && guard.valid() && !photos.value[id])
      photos.value[id] = URL.createObjectURL(file)
  } catch (e) {
    ElMessage.error(err(e))
  }
}
let generation = 0
const guard = consultationGuard(
  (path) => s.api(s.base + path),
  () => {
    clearCase()
    error.value = '病例或会诊授权已失效或无法核实，请刷新病例列表'
  },
)
function clearDetail() {
  generation++
  guard.stop()
  loading.value = false
  clearImages()
  detail.value = undefined
  visible.value = false
  form.value = empty()
}
function clearCase() {
  rows.value = []
  clearDetail()
}
let resumeTarget: string | undefined
function visibility() {
  if (document.hidden) {
    resumeTarget = detail.value?.consultationId ?? detail.value?.id ?? props.target ?? ''
    clearCase()
  } else if (resumeTarget !== undefined) {
    const target = resumeTarget
    resumeTarget = undefined
    void load(target)
  }
}
onUnmounted(() => {
  generation++
  guard.stop()
  document.removeEventListener('visibilitychange', visibility)
  detail.value = undefined
  clearImages()
})
async function load(target = '') {
  if (document.hidden) {
    resumeTarget = target
    return
  }
  const start = ++generation
  guard.stop()
  clearImages()
  loading.value = true
  error.value = ''
  detail.value = undefined
  try {
    const list = await s.api<Summary[]>(s.base + '/casebook')
    if (start !== generation) return
    rows.value = list
    const row = target ? list.find((r) => r.id === target || r.consultationId === target) : list.find(matchesFilter)
    if (row) {
      const data = await s.api<Detail>(s.base + '/cases/' + row.id)
      if (start !== generation) return
      if (data.id !== row.id || data.owner !== row.owner || data.consultationId !== row.consultationId) {
        clearCase()
        error.value = '会诊邀请已变化，请重新选择病例'
        return
      }
      if (!(await guard.begin(data.id, data.consultationId, data.owner))) return
      if (start === generation) detail.value = data
    } else if (target) error.value = '会诊已到期或当前无权访问，请刷新列表'
  } catch (e) {
    if (start === generation) error.value = err(e)
  } finally {
    if (start === generation) loading.value = false
  }
}
onMounted(() => {
  document.addEventListener('visibilitychange', visibility)
  void load(props.target)
})
const visible = ref(false),
  busy = ref(false),
  action = ref(''),
  failure = ref(''),
  plan = ref<Plan>()
function planSteps(plan: Plan): Step[] {
  const { worker, content, feedbackRequired, dueAt } = plan
  return [{ ordinal: 1, worker, content, feedbackRequired, dueAt }, ...(plan.additionalTasks ?? [])]
}
function newStep(old?: Step) {
  return {
    memberId: '',
    body: old?.content ?? '',
    feedbackRequired: old?.feedbackRequired ?? '',
    dueAt: undefined as Date | undefined,
  }
}
function clearWorkers() {
  form.value.memberId = ''
  for (const step of form.value.additionalTasks) step.memberId = ''
}
function empty() {
  return {
    additionalTasks: [] as ReturnType<typeof newStep>[],
    findings: '',
    remaining: '',
    nextSteps: '',
    decision: 'CONTINUE',
    conclusion: '',
    summary: '',
    memberId: '',
    consultationId: '',
    incidentId: '',
    targetPenId: '',
    body: '',
    reason: '',
    feedbackRequired: '',
    dueAt: undefined as Date | undefined,
    followUpDueAt: undefined as Date | undefined,
    expiresAt: undefined as Date | undefined,
  }
}
const form = ref(empty())
const positions = computed(
  () => detail.value?.positions?.filter((v) => v.incidentId === form.value.incidentId) ?? [],
)
const source = computed(() => positions.value.find((v) => v.penId === form.value.targetPenId))
function resetPosition() {
  const only = positions.value.length === 1 ? positions.value[0] : undefined
  const prior = detail.value?.plans.find((p) => p.incidentId === form.value.incidentId)
  form.value.targetPenId =
    only?.original &&
    (!prior || (prior.targetPenId === only.penId && prior.locationVersion === only.locationVersion))
      ? only.penId
      : ''
  clearWorkers()
}
const people = computed(() =>
  detail.value?.people?.filter((p) =>
    action.value === 'consultations'
      ? p.role === 'VET'
      : p.role === 'WORKER' && p.penId === source.value?.penId,
  ),
)
const note = computed(() => ['FACT', 'QUESTION', 'OPINION', 'CONFIRMATION'].includes(action.value))
const richNote = computed(() => action.value === 'OPINION' || action.value === 'QUESTION')
const needsReason = computed(
  () =>
    ['pause', 'resume', 'discard', 'reopen'].includes(action.value) ||
    (action.value === 'plans' && !!detail.value?.plans.length),
)
const confirmation = computed(() => detail.value?.notes.find((n) => n.currentConfirmation))
function outdated(plan: Plan) {
  return !confirmation.value || plan.confirmationId !== confirmation.value.id
}
const current = computed(() => detail.value?.plans.find((p) => ['ACTIVE', 'PAUSED'].includes(p.status)))
const pendingVerification = computed(() => detail.value?.tasks?.some((t) => t.pendingVerifications > 0))
const unfinishedOld = computed(
  () =>
    detail.value?.tasks?.filter(
      (t) => t.planStatus === 'SUPERSEDED' && !['DONE', 'CANCELLED'].includes(t.status),
    ) ?? [],
)
function show(code: string, p?: Plan, invitation = '') {
  action.value = code
  plan.value = p
  failure.value = ''
  form.value = empty()
  form.value.consultationId = invitation
  if (code === 'plans') {
    const old = detail.value?.plans[0]
    form.value.incidentId = old?.incidentId || detail.value?.sources[0]?.id || ''
    resetPosition()
    form.value.additionalTasks = old?.additionalTasks?.map(newStep) ?? []
    form.value.body = old?.content || ''
    form.value.feedbackRequired = old?.feedbackRequired || ''
  }
  visible.value = true
}
async function submit() {
  const d = detail.value,
    f = form.value
  if (!d || busy.value || !guard.valid()) return
  if (
    ((note.value || ['plans', 'consultations'].includes(action.value)) && (!f.body.trim() || f.body.length > (action.value === 'consultations' ? 500 : 2000))) ||
    (action.value === 'close' && (!f.conclusion.trim() || !f.summary.trim())) ||
    (action.value === 'follow-ups' &&
      (!f.findings.trim() || !f.remaining.trim() || !f.nextSteps.trim())) ||
    (needsReason.value && !f.reason.trim()) ||
    (action.value === 'plans' &&
      (!source.value?.stock || !f.dueAt || !f.followUpDueAt || !f.feedbackRequired.trim())) ||
    (action.value === 'consultations' && (!f.memberId || !f.expiresAt))
  ) {
    failure.value = '请填写必填项并核对有效对象'
    return
  }
  if (action.value === 'plans') {
    const steps = [f, ...f.additionalTasks]
    const invalid = steps.findIndex(
      (t) =>
        !t.body.trim() ||
        !t.feedbackRequired.trim() ||
        !t.dueAt ||
        t.dueAt.getTime() <= Date.now() ||
        t.dueAt >= f.followUpDueAt!,
    )
    if (invalid >= 0) {
      failure.value =
        '请检查任务 ' +
        (invalid + 1) +
        ' 的工作内容、反馈项和截止时间。执行截止须晚于当前时间且早于复查时间。'
      return
    }
  }
  busy.value = true
  try {
    const path = plan.value ? '/plans/' + plan.value.id + '/' : '/cases/' + d.id + '/'
    await s.api(
      s.base + path + (note.value ? 'notes' : action.value),
      'POST',
      {
        ...f,
        additionalTasks:
          action.value === 'plans'
            ? f.additionalTasks.map((t) => ({ ...t, memberId: t.memberId || undefined }))
            : undefined,
        memberId: f.memberId || undefined,
        incidentId: f.incidentId || undefined,
        targetPenId: source.value?.penId,
        consultationId: action.value === 'OPINION' ? d.consultationId : f.consultationId || undefined,
        kind: note.value ? action.value : undefined,
        caseVersion: d.rowVersion,
        locationVersion: source.value?.locationVersion,
      },
      plan.value?.rowVersion ?? d.rowVersion,
    )
    if (detail.value !== d) return
    visible.value = false
    ElMessage.success('已保存')
    emit('changed')
    await load(d.id)
  } catch (e) {
    failure.value = err(e) + '，请检查权限、期限和版本，必要时刷新病例'
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="casebook mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/case.svg" alt="" />病例与会诊</h1>
        <p>{{ s.farm?.name }} · 我的病例和有效会诊</p>
      </div>
      <ElButton :icon="actionIcon.filter" class="mobile-filter" @click="openFilters" :disabled="loading">筛选病例</ElButton>
    </header>
    <ElAlert v-if="error" type="error" :title="error" :closable="false" />
    <div class="layout" :class="{ 'has-detail': !!detail, 'mobile-detail': mobileDetail && !!detail }">
      <section class="case-list mz-list-surface" aria-label="病例列表">
        <div class="list-toolbar">
          <ElForm class="mz-list-toolbar desktop-filter" @submit.prevent="applyFilter">
            <div class="mz-filter-field">
              <label for="case-filter">病例号或兽医</label>
              <ElInput id="case-filter" v-model="draftFilter" placeholder="输入关键词" clearable />
            </div>
            <div class="mz-action-group">
              <ElButton :icon="actionIcon.reset" :disabled="loading" @click="resetFilter">重置</ElButton>
              <ElButton :icon="actionIcon.search" type="primary" native-type="submit" :disabled="loading">查询</ElButton>
            </div>
          </ElForm>
          <div class="list-counter mz-action-group">
            <h2 ref="listHeading" tabindex="-1" class="mz-section-title">
              <HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />病例列表
              <span>{{ shown.length }} 条</span>
            </h2>
            <ElButton :icon="actionIcon.refresh" link type="primary" :loading="loading" @click="load(detail?.id)">刷新</ElButton>
          </div>
          <p v-if="filter" class="active-filter">关键词：{{ filter }}
            <ElButton :icon="actionIcon.clear" link type="primary" @click="resetFilter">清除</ElButton>
          </p>
        </div>
        <ElSkeleton v-if="loading && !rows.length" :rows="3" animated class="case-loading" />
        <ElEmpty
          v-else-if="!shown.length"
          :image-size="76"
          :description="error ? '病例未加载，请刷新重试' : filter ? '没有符合条件的病例' : '暂时没有病例或有效会诊'"
        >
          <ElButton :icon="actionIcon.clear" v-if="filter" @click="resetFilter">清除筛选</ElButton>
        </ElEmpty>
        <ul v-else class="case-rows" aria-label="病例记录">
          <li v-for="r in shown" :key="r.id" class="case-row" :class="{ selected: r.id === detail?.id }">
            <div class="case-row-title">
              <div class="line">
                <h3>{{ r.caseNo }}</h3>
                <ElTag :type="statusTone(r) === 'attention' ? 'warning' : r.phase === 'CLOSED' ? 'info' : 'primary'">{{ statusText(r) }}</ElTag>
              </div>
              <time v-if="r.updatedAt" :datetime="r.updatedAt">{{ time(r.updatedAt) }}</time>
            </div>
            <div class="case-row-bottom">
              <div class="case-meta">
                <span class="author"><HugeiconsIcon :icon="UserIcon" :size="15" aria-hidden="true" />责任兽医 {{ r.vet || '未分派' }}</span>
                <span>第 {{ r.roundNo }} 轮</span>
              </div>
              <ElButton :icon="actionIcon.view"
                :id="'case-view-' + r.id"
                link type="primary"
                :disabled="loading"
                :aria-label="'查看病例 ' + r.caseNo"
                :aria-current="r.id === detail?.id ? 'true' : undefined"
                @click="selectCase(r)"
              >查看</ElButton>
            </div>
          </li>
        </ul>
      </section>
      <div v-if="detail" class="case-details mz-detail-stack" aria-label="病例详情">
        <ElCard shadow="never" class="detail-section mz-list-surface">
          <div class="detail-head">
            <div>
              <h2 ref="detailHeading" class="detail-heading mz-section-title" tabindex="-1">
                <HugeiconsIcon :icon="FileValidationIcon" :size="18" aria-hidden="true" />{{ detail.caseNo }}
              </h2>
              <p>第 {{ detail.roundNo }} 轮 · {{ statusText(detail) }}</p>
            </div>
            <ElButton :icon="actionIcon.back" link type="primary" @click="returnToList">返回列表</ElButton>
          </div>
          <div class="line">
            <ElButton :icon="showHistory ? actionIcon.collapse : actionIcon.history" :aria-expanded="showHistory" @click="showHistory=!showHistory">
              {{ showHistory ? '收起时间线' : '病例时间线' }} · {{events.length}}
            </ElButton>
            <ElButton :icon="actionIcon.download" v-if="detail.owner && detail.phase==='CLOSED'" :loading="exporting" @click="exportClosedCase">导出结案摘要</ElButton>
            <template v-if="detail.owner && detail.related?.length">
              <span>同一疾病版本的已确认病例</span>
              <ElButton :icon="actionIcon.caseFile" v-for="item in detail.related" :key="item.id" link type="primary"
                @click="resetFilter();selectCase(item)">{{item.caseNo}}</ElButton>
            </template>
          </div>
          <ElTimeline v-if="showHistory" class="mt-4">
            <ElTimelineItem v-for="(event,i) in events" :key="i" :timestamp="time(event.at)" placement="top">
              {{event.text}}
              <ElButton :icon="actionIcon.history" v-if="event.task" link type="primary" @click="emit('open','care',event.task)">查看执行记录</ElButton>
            </ElTimelineItem>
          </ElTimeline>
          <section class="item mz-detail-block" v-for="v in detail.sources" :key="v.id">
            <h3 class="mz-section-title"><HugeiconsIcon :icon="BarnsIcon" :size="18" aria-hidden="true" />{{ v.house }} / {{ v.pen }}</h3>
            <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
              <ElDescriptionsItem label="批次">{{ v.batch }}</ElDescriptionsItem>
              <ElDescriptionsItem label="上报来源">{{ v.recordId ? '巡检上报' : '临时上报' }}</ElDescriptionsItem>
              <ElDescriptionsItem label="发生时间">{{ time(v.occurredAt) }}</ElDescriptionsItem>
              <ElDescriptionsItem label="当前存栏">{{ v.stock ? v.stock + ' 头' : '原位置已无存栏' }}</ElDescriptionsItem>
              <ElDescriptionsItem v-if="v.recordId" label="巡检观察">{{ v.observedCount }} 头</ElDescriptionsItem>
              <ElDescriptionsItem v-if="detail.animals?.some(a => a.incidentId === v.id)" label="相关个体">
                <div class="mz-action-group">
                  <ElButton :icon="actionIcon.tag"
                    v-for="a in detail.animals?.filter(a => a.incidentId === v.id)" :key="a.id"
                    link type="primary" @click="emit('open', 'animals', a.id)"
                  >耳标 {{ a.earTag }}</ElButton>
                </div>
              </ElDescriptionsItem>
            </ElDescriptions>
            <div class="narrative">
              <p><strong>现场情况</strong>{{ v.description }}</p>
              <p v-if="v.recordId"><strong>巡检备注</strong>{{ v.inspectionNotes || '无备注' }}</p>
              <p v-if="v.recordId && v.corrections"><strong>更正</strong>{{ v.corrections }}</p>
              <p v-if="v.supplements"><strong>补充</strong>{{ v.supplements }}</p>
            </div>
            <div v-if="detail.owner || detail.files.some(f => f.incidentId === v.id)" class="line">
              <template v-for="(f, index) in detail.files.filter(f => f.incidentId === v.id)" :key="f.id">
                <ElImage
                  v-if="photos[f.id]"
                  :src="photos[f.id]"
                  fit="cover"
                  style="width: 96px; height: 96px"
                  :preview-src-list="[photos[f.id]!]"
                  preview-teleported
                />
                <ElButton :icon="actionIcon.image" v-else link type="primary" @click="viewFile(f.id)">现场图片 {{ index + 1 }}</ElButton>
              </template>
              <ElButton :icon="actionIcon.attach" v-if="detail.owner" link type="primary" @click="emit('open', 'incidents', v.id)">回查异常与附件</ElButton>
            </div>
          </section>
        </ElCard>
        <ElCard shadow="never" class="detail-section mz-list-surface">
          <div class="line">
            <h2 class="mz-section-title"><HugeiconsIcon :icon="StethoscopeIcon" :size="18" aria-hidden="true" />专业记录</h2>
            <template v-if="detail.owner && detail.phase !== 'CLOSED'">
              <ElButton :icon="actionIcon.assistant" type="primary" link @click="emit('open', 'assistant', detail.id)">病例辅助分析</ElButton>
              <ElButton :icon="actionIcon.prescription" type="primary" link @click="emit('open', 'prescriptions', 'new:' + detail.id)">起草处方</ElButton>
            </template>
          </div>
          <div v-if="detail.phase !== 'CLOSED'" class="line note-actions">
            <ElButton :icon="actionIcon.byLabel(labels[k])"
              v-for="k in detail.owner ? ['FACT', 'QUESTION', 'CONFIRMATION'] : ['OPINION']"
              :key="k"
              :type="k === 'CONFIRMATION' ? 'primary' : 'default'"
              @click="show(k)"
              >{{ labels[k] }}</ElButton
            >
          </div>
          <div v-for="n in detail.notes" :key="n.id" class="item mz-detail-block">
            <div class="line">
              <ElTag>{{ labels[n.kind] }}</ElTag>
              <ElTag v-if="n.kind === 'CONFIRMATION'" :type="n.currentConfirmation ? 'success' : 'info'">{{
                n.currentConfirmation ? '当前依据' : '历史确认'
              }}</ElTag>
              <span class="author"><HugeiconsIcon :icon="UserIcon" :size="15" aria-hidden="true" />{{ n.author }}</span>
              <time>{{ time(n.createdAt) }}</time>
            </div>
            <RichTextView v-if="n.kind === 'OPINION' || n.kind === 'QUESTION'" :value="n.body" />
            <p v-else>{{ n.body }}</p>
            <p v-if="n.evidence" class="mz-detail-note"><strong>采纳依据</strong> {{ n.evidence }}</p>
            <ElAlert
              v-if="n.needsReview"
              type="warning"
              :closable="false"
              title="引用来源已撤回，请重新核对本条记录"
            />
          </div>
          <CaseDiseasePanel v-if="detail.owner" :read-only="detail.phase === 'CLOSED'" :key="detail.id+detail.roundId" :case-id="detail.id" :round-id="detail.roundId" :confirmation-id="confirmation?.id || null"/>
          <ElDivider />
          <div class="line">
            <img src="/icons/consultation.svg" width="32" height="32" alt="" />
            <h2 class="mz-section-title">病例会诊</h2>
            <ElButton :icon="actionIcon.invite" v-if="detail.owner && detail.phase !== 'CLOSED'" @click="show('consultations')"
              >邀请会诊</ElButton
            >
          </div>
          <div v-for="q in detail.consultations" :key="q.id" class="item">
            <div class="line">
              <span class="author"><HugeiconsIcon :icon="UserIcon" :size="15" aria-hidden="true" />{{ q.vet }}</span>
              <ElTag :type="q.active ? 'success' : 'info'">{{ q.active ? '有效' : q.revokedAt ? '已撤销' : '已失效' }}</ElTag>
              <time v-if="q.active">有效至 {{ time(q.expiresAt) }}</time>
            </div>
            <p>{{ q.purpose }}</p>
            <ElButton :icon="actionIcon.undo"
              v-if="q.active && detail.owner"
              link
              type="danger"
              @click="show('revoke', undefined, q.id)"
              >撤销会诊</ElButton
            >
          </div>
        </ElCard>
        <ElCard shadow="never" class="detail-section mz-list-surface"
          ><div class="line">
            <h2 class="mz-section-title"><HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />方案版本</h2>
            <ElButton :icon="actionIcon.edit"
              v-if="detail.owner && detail.phase !== 'CLOSED'"
              type="primary"
              :disabled="!confirmation"
              @click="show('plans')"
              >{{ detail.plans.length ? '拟定新版' : '拟定方案' }}</ElButton
            >
          </div>
          <p v-if="!detail.plans.length" class="mz-detail-note">责任兽医完成专业确认后可拟定方案。草稿不会派发任务。</p>
          <section v-for="p in detail.plans" :key="p.id" class="item mz-detail-block">
            <div class="line">
              <strong>方案 V{{ p.revision }}</strong>
              <ElTag>{{ labels[p.status] }}</ElTag>
              <time v-if="p.signedAt">签发于 {{ time(p.signedAt) }}</time>
            </div>
            <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
              <ElDescriptionsItem label="处置位置">{{ p.targetHouse }} / {{ p.targetPen }}</ElDescriptionsItem>
              <ElDescriptionsItem label="批次">{{ detail.sources.find(v => v.id === p.incidentId)?.batch }}</ElDescriptionsItem>
              <ElDescriptionsItem label="存栏版本">{{ p.locationVersion }}</ElDescriptionsItem>
              <ElDescriptionsItem label="复查时间">{{ time(p.followUpDueAt) }}</ElDescriptionsItem>
            </ElDescriptions>
            <div class="mz-record-stack">
              <div v-for="step in planSteps(p)" :key="step.ordinal" class="narrative">
                <div class="line">
                  <strong>任务 {{ step.ordinal }}</strong>
                  <span class="author"><HugeiconsIcon :icon="UserIcon" :size="15" aria-hidden="true" />{{ step.worker || '待管理者分派' }}</span>
                  <time>截止 {{ time(step.dueAt) }}</time>
                </div>
                <p><strong>工作内容</strong>{{ step.content }}</p>
                <p><strong>反馈项</strong>{{ step.feedbackRequired }}</p>
              </div>
            </div>
            <div class="narrative">
              <p><strong>依据</strong>{{ detail.notes.find(n => n.id === p.confirmationId)?.body }}</p>
              <p v-if="p.reason"><strong>变更原因</strong>{{ p.reason }}</p>
            </div>
            <ElAlert
              v-if="detail.owner && outdated(p) && ['DRAFT', 'PAUSED', 'ACTIVE'].includes(p.status)"
              type="warning"
              :closable="false"
              :title="
                p.status === 'ACTIVE'
                  ? '确认依据已更新，当前方案仍在执行。请核对是否需要暂停或换版。'
                  : '依据已不是当前专业确认，请核对并拟定新版。'
              "
            />
            <div v-if="detail.owner" class="line">
              <ElButton :icon="actionIcon.undo" v-if="p.status === 'DRAFT'" @click="show('discard', p)">撤销草稿</ElButton>
              <ElButton :icon="actionIcon.sign"
                v-if="p.status === 'DRAFT'"
                type="primary"
                :disabled="outdated(p)"
                @click="show(current ? 'supersede' : 'sign', p)"
                >{{ current ? '签发新版' : '签发方案' }}</ElButton
              >
              <ElButton :icon="actionIcon.pause" v-if="p.status === 'ACTIVE'" type="warning" @click="show('pause', p)"
                >暂停方案</ElButton
              >
              <ElButton :icon="actionIcon.reset" v-if="p.status === 'PAUSED'" :disabled="outdated(p)" @click="show('resume', p)"
                >确认恢复</ElButton
              >
            </div>
          </section>
        </ElCard>
        <ElCard shadow="never" class="detail-section mz-list-surface">
          <div class="line">
            <img src="/icons/followup.svg" width="32" height="32" alt="" />
            <h2 class="mz-section-title">任务与复查</h2>
            <template v-if="detail.owner">
              <ElButton :icon="actionIcon.reset" v-if="detail.phase === 'CLOSED'" @click="show('reopen')">重开病例</ElButton>
              <ElButton :icon="actionIcon.check"
                v-else-if="detail.phase === 'READY'"
                :disabled="pendingVerification"
                type="primary"
                @click="show('close')"
                >正式结案</ElButton
              >
              <ElButton :icon="actionIcon.verify"
                v-else
                type="primary"
                :disabled="
                  detail.phase !== 'REVIEW' ||
                  pendingVerification ||
                  detail.plans.some((p) => p.status === 'DRAFT') ||
                  detail.tasks?.some((t) => !['DONE', 'CANCELLED'].includes(t.status))
                "
                @click="show('follow-ups')"
                >记录复查</ElButton
              >
            </template>
          </div>
          <ElAlert
            v-if="unfinishedOld.length"
            type="warning"
            :closable="false"
            :title="
              '旧版还有 ' +
              unfinishedOld.length +
              ' 项任务未终止。请查看执行记录，核对已做部分并逐项填写终止原因。'
            "
          />
          <ElAlert
            v-if="pendingVerification"
            type="info"
            :closable="false"
            title="请先在执行记录中核实历史补录，再复查或结案。"
          />
          <ElTable v-if="detail.tasks?.length" :data="detail.tasks" row-key="id" aria-label="处置任务执行情况">
            <ElTableColumn label="任务与执行情况" min-width="112">
              <template #default="{ row }">
                <div class="line task-summary">
                  <strong>V{{ row.revision }} · 任务 {{ row.ordinal }}</strong>
                  <ElTag>{{ labels[row.status] }}</ElTag>
                  <span class="author"><HugeiconsIcon :icon="UserIcon" :size="15" aria-hidden="true" />{{ row.worker || '待分派' }}</span>
                  <ElTag v-if="unfinishedOld.some(task => task === row)" type="warning">旧版待终止</ElTag>
                  <ElTag v-if="row.pendingVerifications" type="info">待核实 {{ row.pendingVerifications }} 条</ElTag>
                </div>
              </template>
            </ElTableColumn>
            <ElTableColumn label="操作" width="138">
              <template #default="{ row }"><ElButton :icon="actionIcon.history" link type="primary" @click="emit('open', 'care', row.id)">查看执行记录</ElButton></template>
            </ElTableColumn>
          </ElTable>
          <article v-for="r in detail.rounds" :key="r.roundNo" class="item mz-detail-block">
            <div class="line">
              <h3 class="mz-section-title"><HugeiconsIcon :icon="CalendarClockIcon" :size="18" aria-hidden="true" />第 {{ r.roundNo }} 轮</h3>
              <time>{{ time(r.openedAt) }}</time>
            </div>
            <p v-if="r.reason" class="mz-detail-note"><strong>重开原因</strong> {{ r.reason }}</p>
            <div v-for="v in detail.reviews.filter(v => v.roundNo === r.roundNo)" :key="v.id" class="narrative">
              <div class="line">
                <ElTag>{{ v.decision === 'READY' ? '可结案' : '继续跟进' }}</ElTag>
                <time>{{ time(v.reviewedAt) }}</time>
              </div>
              <p><strong>复查结果</strong>{{ v.findings }}</p>
              <p><strong>遗留事项</strong>{{ v.remaining }}</p>
              <p><strong>后续安排</strong>{{ v.nextSteps }}</p>
            </div>
            <div v-if="r.closedAt || r.summary" class="narrative">
              <p v-if="r.closedAt"><strong>结案时间</strong>{{ time(r.closedAt) }}</p>
              <p v-if="r.closedAt"><strong>结案结论</strong>{{ r.conclusion }}</p>
              <p v-if="r.summary"><strong>反馈</strong>{{ r.summary }}</p>
            </div>
          </article>
        </ElCard>
      </div>
    </div>
  </div>
  <MzDrawer v-model="filtersOpen" title="筛选病例" size="min(360px, 100vw)" append-to-body destroy-on-close>
    <ElForm class="mz-filter-drawer" @submit.prevent="applyFilter">
      <div class="mz-filter-field">
        <label for="case-filter-mobile">病例号或兽医</label>
        <ElInput id="case-filter-mobile" v-model="draftFilter" placeholder="输入关键词" clearable />
      </div>
      <div class="mz-form-actions">
        <ElButton :icon="actionIcon.reset" @click="resetFilter">重置</ElButton>
        <ElButton :icon="actionIcon.search" type="primary" native-type="submit">查询</ElButton>
      </div>
    </ElForm>
  </MzDrawer>
  <MzDialog
    v-model="visible"
    :title="labels[action]"
    width="min(94vw,520px)"
    append-to-body
    :close-on-click-modal="false"
  >
    <ElForm label-position="top" @submit.prevent="submit">
      <ElAlert v-if="failure" type="error" :title="failure" :closable="false" />
      <div v-if="plan" class="mz-detail-block mb-4">
        <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
          <ElDescriptionsItem label="病例编号">{{ detail?.caseNo }}</ElDescriptionsItem>
          <ElDescriptionsItem label="方案版本">V{{ plan.revision }}</ElDescriptionsItem>
          <ElDescriptionsItem label="处置位置">{{ plan.targetHouse }} / {{ plan.targetPen }}</ElDescriptionsItem>
          <ElDescriptionsItem label="存栏版本">{{ plan.locationVersion }}</ElDescriptionsItem>
        </ElDescriptions>
        <div class="narrative">
          <p><strong>工作内容</strong>{{ plan.content }}</p>
        </div>
      </div>
      <div v-else class="line case-reference mz-detail-note">
        <HugeiconsIcon :icon="FileValidationIcon" :size="18" aria-hidden="true" />
        病例编号 <strong>{{ detail?.caseNo }}</strong>
      </div>
      <ElAlert
        v-if="action === 'supersede'"
        type="warning"
        title="签发后旧版停止执行，未开始的任务将撤销，已开始的任务需核对进度。"
        :closable="false"
      />
      <ElAlert
        v-if="action === 'revoke'"
        title="撤销后立即收回该次会诊的病例访问权限。"
        :closable="false"
      />
      <h3 v-if="action === 'plans'" class="mz-section-title step-heading">
        <HugeiconsIcon :icon="BarnsIcon" :size="18" aria-hidden="true" />处置对象
      </h3>
      <ElFormItem v-if="action === 'plans'" required label="来源异常"
        ><ElSelect v-model="form.incidentId" @change="resetPosition"
          ><ElOption
            v-for="v in detail?.sources"
            :key="v.id"
            :value="v.id"
            :label="[v.house, v.pen, v.batch, v.id.slice(0, 8)].join(' · ')" /></ElSelect
      ></ElFormItem>
      <template v-if="action === 'plans'">
        <ElFormItem required label="当前处置位置">
          <ElSelect
            v-model="form.targetPenId"
            @change="clearWorkers"
            placeholder="核对批次和栏位后选择"
            no-data-text="暂无有权处置的在栏位置"
          >
            <ElOption v-for="v in positions" :key="v.penId" :value="v.penId" :label="positionLabel(v)" />
          </ElSelect>
        </ElFormItem>
        <ElAlert
          v-if="!positions.length"
          type="warning"
          :closable="false"
          title="未找到可处置的在栏位置，请核对当前存栏、转栏记录与负责范围。"
        />
        <ElAlert
          v-else-if="positions.some((v) => !v.original)"
          type="warning"
          :closable="false"
          title="转入栏来自同批次转栏记录。请核实实际处置对象，分栏后同批次可能分布在多个栏位。"
        />
      </template>
      <h3 v-if="action === 'plans'" class="mz-section-title step-heading">
        <HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />{{ form.additionalTasks.length ? '任务 1' : '执行任务' }}
      </h3>
      <ElFormItem
        v-if="action === 'plans' || action === 'consultations'"
        :label="action === 'plans' ? '执行人（留空由管理者分派）' : '受邀兽医'"
        ><ElSelect v-model="form.memberId" filterable clearable
          ><ElOption
            v-for="v in people"
            :key="v.memberId"
            :value="v.memberId"
            :label="v.login" /></ElSelect
      ></ElFormItem>
      <ElFormItem
        v-if="note || ['plans', 'consultations'].includes(action)"
        required
        :label="note ? labels[action] : action === 'plans' ? '工作内容' : '会诊目的'"
        ><RichTextEditor v-if="richNote" v-model="form.body" :label="labels[action]" :maxlength="2000" compact :disabled="busy" />
        <ElInput v-else
          v-model="form.body"
          type="textarea"
          :rows="3"
          :maxlength="action === 'consultations' ? 500 : 2000"
          show-word-limit
      /></ElFormItem>
      <ElFormItem v-if="action === 'consultations'" label="授权截止" required
        ><ElDatePicker v-model="form.expiresAt" type="datetime"
      /></ElFormItem>
      <template v-if="action === 'plans'">
        <ElFormItem required label="反馈项"
          ><ElInput v-model="form.feedbackRequired" maxlength="500"
        /></ElFormItem>
        <ElFormItem required label="执行截止"
          ><ElDatePicker v-model="form.dueAt" type="datetime"
        /></ElFormItem>
        <div v-for="(item, i) in form.additionalTasks" :key="i" class="item">
          <div class="line step-heading">
            <strong>任务 {{ i + 2 }}</strong>
            <ElButton :icon="actionIcon.remove" link type="danger" @click="form.additionalTasks.splice(i, 1)">移除此任务</ElButton>
          </div>
          <ElFormItem label="执行人（留空由管理者分派）"
            ><ElSelect v-model="item.memberId" filterable clearable
              ><ElOption
                v-for="v in people"
                :key="v.memberId"
                :value="v.memberId"
                :label="v.login" /></ElSelect
          ></ElFormItem>
          <ElFormItem required label="工作内容"
            ><ElInput v-model="item.body" type="textarea" :rows="2" maxlength="2000"
          /></ElFormItem>
          <ElFormItem required label="反馈项"
            ><ElInput v-model="item.feedbackRequired" maxlength="500"
          /></ElFormItem>
          <ElFormItem required label="执行截止"
            ><ElDatePicker v-model="item.dueAt" type="datetime"
          /></ElFormItem>
        </div>
        <ElFormItem
          ><ElButton :icon="actionIcon.task"
            :disabled="form.additionalTasks.length >= 19"
            @click="form.additionalTasks.push(newStep())"
            >添加执行任务</ElButton
          ></ElFormItem
        >
        <ElFormItem required label="复查时间"
          ><ElDatePicker v-model="form.followUpDueAt" type="datetime"
        /></ElFormItem>
      </template>
      <template v-if="action === 'follow-ups'">
        <ElFormItem label="复查结果" required
          ><ElInput type="textarea" maxlength="1000" v-model="form.findings"
        /></ElFormItem>
        <ElFormItem label="遗留事项" required
          ><ElInput maxlength="1000" v-model="form.remaining"
        /></ElFormItem>
        <ElFormItem label="后续安排" required
          ><ElInput maxlength="1000" v-model="form.nextSteps"
        /></ElFormItem>
        <ElFormItem label="复查决定" required
          ><ElSelect v-model="form.decision"
            ><ElOption value="CONTINUE" label="继续跟进" /><ElOption
              value="READY"
              label="可结案" /></ElSelect
        ></ElFormItem>
      </template>
      <template v-if="action === 'close'">
        <ElFormItem label="结案结论" required
          ><ElInput type="textarea" maxlength="1000" v-model="form.conclusion"
        /></ElFormItem>
        <ElFormItem label="给报告人和管理者的摘要" required
          ><ElInput type="textarea" maxlength="500" v-model="form.summary"
        /></ElFormItem>
      </template>
      <ElFormItem v-if="needsReason" required label="变更原因"
        ><ElInput v-model="form.reason" maxlength="240"
      /></ElFormItem>
    </ElForm>
    <template #footer>
      <div class="mz-form-actions">
        <ElButton :icon="actionIcon.cancel" size="large" @click="visible = false">取消</ElButton>
        <ElButton :icon="actionIcon.check" size="large" type="primary" :loading="busy" @click="submit">确认提交</ElButton>
      </div>
    </template>
  </MzDialog>
</template>
<style scoped>
.casebook { min-width: 0; }
.layout { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--mz-block-gap); align-items: start; min-width: 0; }
.layout.has-detail { grid-template-columns: minmax(340px, 42%) minmax(0, 1fr); }
.case-list { min-width: 0; overflow: clip; }
.list-toolbar { padding: var(--mz-card-padding) var(--mz-card-padding) var(--mz-block-gap); border-bottom: 1px solid var(--mz-row-line); }
.desktop-filter { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: end; }
.desktop-filter .mz-filter-field { max-width: 320px; }
.list-counter { justify-content: space-between; }
.list-counter h2 { flex-wrap: wrap; }
.list-counter h2 span, .active-filter { font-size: 14px; font-weight: 400; color: var(--mz-muted); }
.active-filter { margin: 8px 0 0; overflow-wrap: anywhere; }
.case-rows { list-style: none; margin: 0; padding: 0; }
.case-row {
  min-height: 110px;
  padding: var(--mz-block-gap) var(--mz-card-padding);
  border-bottom: 1px solid var(--mz-row-line);
  display: grid;
  gap: var(--mz-action-gap);
  color: var(--mz-text);
  transition: background-color 140ms ease-out;
}
.case-row:last-child { border-bottom: 0; }
.case-row:hover { background: var(--mz-row-hover); }
.case-row.selected { background: var(--mz-row-selected); }
.case-row-title, .case-row-bottom { display: flex; justify-content: space-between; align-items: flex-start; gap: var(--mz-action-gap); min-width: 0; }
.case-row-title h3 { font-size: 18px; line-height: 24px; font-weight: 600; margin: 0; color: var(--mz-heading); min-width: 0; overflow-wrap: anywhere; }
.case-row-title time { flex: 0 0 auto; color: var(--mz-muted); font-variant-numeric: tabular-nums; }
.case-row-bottom { align-items: center; }
.case-meta { display: flex; align-items: center; flex-wrap: wrap; gap: 4px var(--mz-action-gap); min-width: 0; }
.case-meta > span { overflow-wrap: anywhere; }
.case-meta > span + span { padding-left: var(--mz-action-gap); border-left: 1px solid var(--mz-control-line); }
.case-row-bottom .el-button { flex: 0 0 auto; }
.case-loading { padding: var(--mz-card-padding); }
.case-details { gap: var(--mz-block-gap); }
.detail-head { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--mz-action-gap); flex-wrap: wrap; }
.detail-head p { margin-top: 6px; color: var(--mz-muted); }
h2:focus-visible { outline: 2px solid var(--mz-primary); outline-offset: 2px; }
.step-heading { margin-bottom: 12px; }
.line.step-heading { justify-content: space-between; }
.case-reference, .case-reference + .el-alert, .el-alert + .step-heading { margin-bottom: var(--mz-block-gap); }
.case-reference svg { color: var(--mz-primary); }
.case-reference strong { color: var(--mz-heading); font-weight: 600; }
.task-summary { row-gap: 6px; }
.task-summary .author { color: var(--mz-muted); }
.author { display: inline-flex; align-items: center; gap: 4px; min-width: 0; overflow-wrap: anywhere; }
.author svg { flex: none; }
.author svg, .case-details time { color: var(--mz-muted); }
.case-details strong { color: var(--mz-heading); font-weight: 600; }
.narrative { display: grid; gap: var(--mz-action-gap); }
.narrative p { display: grid; grid-template-columns: 72px minmax(0, 1fr); }
.narrative p, .item.mz-detail-block > p { margin: 0; }
.note-actions, .detail-section .el-table { margin-top: 12px; }
.line { display: flex; align-items: center; gap: var(--mz-action-gap); flex-wrap: wrap; }
.line h2 { margin-inline-end: auto; }
.item { border-top: 1px solid var(--mz-row-line); padding-top: var(--mz-block-gap); margin-top: var(--mz-block-gap); overflow-wrap: anywhere; }
.case-details p, .narrative p { white-space: pre-wrap; overflow-wrap: anywhere; }
.item:not(.mz-detail-block) > .line + p, .line + .mz-detail-note, .detail-head + .line { margin-top: var(--mz-action-gap); }
.mobile-filter { display: none; }
@media (max-width: 1040px) and (min-width: 761px) {
  .layout.has-detail { grid-template-columns: minmax(320px, 42%) minmax(0, 1fr); }
  .desktop-filter { grid-template-columns: minmax(0, 1fr); }
  .case-row-title { flex-wrap: wrap; gap: 4px; }
}
@media (max-width: 760px) {
  .layout, .layout.has-detail { grid-template-columns: minmax(0, 1fr); }
  .desktop-filter { display: none; }
  .mobile-filter { display: inline-flex; min-height: 44px; }
  .layout.mobile-detail .case-list { display: none; }
  .layout:not(.mobile-detail) .case-details { display: none; }
  .list-counter .el-button, .detail-head .el-button { min-height: 44px; min-width: 44px; }
  .case-row { padding-block: var(--mz-card-padding); }
  .case-row-title { flex-wrap: wrap; gap: 4px; align-items: center; }
  .case-row-title time { white-space: normal; }
  .case-row-bottom { align-items: center; }
  .case-row-bottom .el-button, .case-details .el-button { min-height: 44px; min-width: 44px; }
}
@media (prefers-reduced-motion: reduce) { .case-row { transition: none; } }
</style>
