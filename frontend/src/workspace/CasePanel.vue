<script setup lang="ts">
import { type CasePosition, positionLabel } from './casePosition'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import {
  ElAlert,
  ElImage,
  ElButton,
  ElCard,
  ElTag,
  ElInput,
  ElDialog,
  ElForm,
  ElFormItem,
  ElSelect,
  ElOption,
  ElDatePicker,
  ElEmpty,
  ElMessage,
  ElDivider,
} from 'element-plus'
import { consultationGuard } from '../../../shared/consultation'
import { useSession } from './session'
import { time, err } from './field'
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
const shown = computed(() =>
  rows.value.filter((r) => (r.caseNo + r.vet).toLowerCase().includes(filter.value.toLowerCase())),
)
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
function clearCase() {
  generation++
  guard.stop()
  loading.value = false
  rows.value = []
  clearImages()
  detail.value = undefined
  visible.value = false
  form.value = empty()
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
    const row = target ? list.find((r) => r.id === target || r.consultationId === target) : list[0]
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
    ((note.value || ['plans', 'consultations'].includes(action.value)) && !f.body.trim()) ||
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
  <div class="casebook">
    <header>
      <h1><img src="/icons/case.svg" alt="" width="48" height="48" />病例与会诊</h1>
      <p>{{ s.farm?.name }} · 我的病例和有效会诊</p>
    </header>
    <ElAlert v-if="error" type="error" :title="error" />
    <div class="layout">
      <ElCard shadow="never"
        ><div class="line">
          <ElInput v-model="filter" placeholder="病例号或兽医" clearable style="flex: 1" /><ElButton
            :loading="loading"
            @click="load(detail?.id)"
            >刷新</ElButton
          >
        </div>
        <ElEmpty v-if="!shown.length && !loading" description="暂无病例" :image-size="65" />
        <div v-for="r in shown" :key="r.id" class="item">
          <ElButton
            :disabled="loading"
            :type="r.id === detail?.id ? 'primary' : 'default'"
            @click="load(r.id)"
            >{{ r.caseNo }}</ElButton
          >
          <ElTag>{{ r.owner ? labels[r.phase] || '评估中' : '受邀会诊' }}</ElTag>
          <p>责任兽医 · {{ r.vet }}</p>
        </div>
      </ElCard>
      <div v-if="detail" class="stack">
        <ElCard shadow="never"
          ><h2>{{ detail.caseNo }} · 第 {{ detail.roundNo }} 轮 · {{ labels[detail.phase] }}</h2>
          <div class="item" v-for="v in detail.sources" :key="v.id">
            <strong>{{ v.house }} / {{ v.pen }} · {{ v.batch }}</strong>
            <p>
              {{ time(v.occurredAt) }} · {{ v.recordId ? '巡检上报' : '临时上报' }} ·
              {{ v.stock ? '当前 ' + v.stock + ' 头' : '原位置已无存栏' }}
            </p>
            <p>{{ v.description }}</p>
            <ElButton
              v-for="a in detail.animals?.filter((x) => x.incidentId === v.id)"
              :key="a.id"
              link
              type="primary"
              @click="emit('open', 'animals', a.id)"
              >耳标 {{ a.earTag }}</ElButton
            >
            <p v-if="v.recordId">
              巡检观察 {{ v.observedCount }} 头 · {{ v.inspectionNotes || '无备注' }}
              {{ v.corrections ? ' · 更正 ' + v.corrections : '' }}
            </p>
            <div class="line">
              <template
                v-for="(f, index) in detail.files.filter((f) => f.incidentId === v.id)"
                :key="f.id"
              >
                <ElImage
                  v-if="photos[f.id]"
                  :src="photos[f.id]"
                  fit="cover"
                  style="width: 96px; height: 96px"
                  :preview-src-list="[photos[f.id]!]"
                  preview-teleported
                />
                <ElButton v-else link type="primary" @click="viewFile(f.id)"
                  >现场图片 {{ index + 1 }}</ElButton
                ></template
              >
            </div>
            <p v-if="v.supplements">补充 · {{ v.supplements }}</p>
            <ElButton v-if="detail.owner" link type="primary" @click="emit('open', 'incidents', v.id)"
              >回查异常与附件</ElButton
            >
          </div></ElCard
        >
        <ElCard shadow="never"
          ><h2>专业记录</h2>
          <ElButton
            v-if="detail.owner && detail.phase !== 'CLOSED'"
            type="primary"
            link
            @click="emit('open', 'assistant', detail.id)"
            >病例辅助分析</ElButton
          >
          <ElButton
            v-if="detail.owner && detail.phase !== 'CLOSED'"
            link
            type="primary"
            @click="emit('open', 'prescriptions', 'new:' + detail.id)"
            >起草处方</ElButton
          >
          <div class="line">
            <ElButton
              v-for="k in detail.phase === 'CLOSED'
                ? []
                : detail.owner
                  ? ['FACT', 'QUESTION', 'CONFIRMATION']
                  : ['OPINION']"
              :key="k"
              :type="k === 'CONFIRMATION' ? 'primary' : 'default'"
              @click="show(k)"
              >{{ labels[k] }}</ElButton
            >
          </div>
          <div v-for="n in detail.notes" :key="n.id" class="item">
            <ElTag>{{ labels[n.kind] }}</ElTag>
            <ElTag v-if="n.kind === 'CONFIRMATION'" :type="n.currentConfirmation ? 'success' : 'info'">{{
              n.currentConfirmation ? '当前依据' : '历史确认'
            }}</ElTag>
            {{ n.author }} · {{ time(n.createdAt) }}
            <p>{{ n.body }}</p>
            <p v-if="n.evidence">采纳依据 · {{ n.evidence }}</p>
            <ElAlert
              v-if="n.needsReview"
              type="warning"
              :closable="false"
              title="引用来源已撤回，请重新核对本条记录"
            />
          </div>
          <ElDivider />
          <div class="line">
            <img src="/icons/consultation.svg" width="32" height="32" alt="" />
            <h2>病例会诊</h2>
            <ElButton v-if="detail.owner && detail.phase !== 'CLOSED'" @click="show('consultations')"
              >邀请会诊</ElButton
            >
          </div>
          <div v-for="q in detail.consultations" :key="q.id" class="item">
            {{ q.vet }} ·
            {{ q.active ? '有效至 ' + time(q.expiresAt) : q.revokedAt ? '已撤销' : '已失效' }}
            <p>{{ q.purpose }}</p>
            <ElButton
              v-if="q.active && detail.owner"
              link
              type="danger"
              @click="show('revoke', undefined, q.id)"
              >撤销会诊</ElButton
            >
          </div>
        </ElCard>
        <ElCard shadow="never"
          ><div class="line">
            <h2>方案版本</h2>
            <ElButton
              v-if="detail.owner && detail.phase !== 'CLOSED'"
              type="primary"
              :disabled="!confirmation"
              @click="show('plans')"
              >{{ detail.plans.length ? '拟定新版' : '拟定方案' }}</ElButton
            >
          </div>
          <p v-if="!detail.plans.length">责任兽医完成专业确认后可拟定方案。草稿不会派发任务。</p>
          <div class="item" v-for="p in detail.plans" :key="p.id">
            <strong>V{{ p.revision }} · {{ labels[p.status] }}</strong> ·
            {{ p.worker || '待管理者分派' }} ·
            {{ detail.sources.find((v) => v.id === p.incidentId)?.batch }}
            <p>处置位置 · {{ p.targetHouse }} / {{ p.targetPen }} · 存栏版本 {{ p.locationVersion }}</p>
            <p>任务 1 · {{ p.content }}</p>
            <p>反馈项 · {{ p.feedbackRequired }}</p>
            <p>截止 {{ time(p.dueAt) }} · 复查 {{ time(p.followUpDueAt) }}</p>
            <div v-for="step in p.additionalTasks" :key="step.ordinal" class="item">
              <strong>任务 {{ step.ordinal }} · {{ step.worker || '待管理者分派' }}</strong>
              <p>{{ step.content }}</p>
              <p>反馈项 · {{ step.feedbackRequired }}</p>
              <p>截止 {{ time(step.dueAt) }}</p>
            </div>
            <p>依据 · {{ detail.notes.find((n) => n.id === p.confirmationId)?.body }}</p>
            <p v-if="p.reason">变更原因 · {{ p.reason }}</p>
            <p v-if="p.signedAt">签发于 {{ time(p.signedAt) }}</p>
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
              <ElButton v-if="p.status === 'DRAFT'" @click="show('discard', p)">撤销草稿</ElButton>
              <ElButton
                v-if="p.status === 'DRAFT'"
                type="primary"
                :disabled="outdated(p)"
                @click="show(current ? 'supersede' : 'sign', p)"
                >{{ current ? '签发新版' : '签发方案' }}</ElButton
              >
              <ElButton v-if="p.status === 'ACTIVE'" type="warning" @click="show('pause', p)"
                >暂停方案</ElButton
              >
              <ElButton v-if="p.status === 'PAUSED'" :disabled="outdated(p)" @click="show('resume', p)"
                >确认恢复</ElButton
              >
            </div>
          </div>
        </ElCard>
        <ElCard shadow="never">
          <div class="line">
            <img src="/icons/followup.svg" width="38" height="38" alt="" />
            <h2>任务与复查</h2>
            <template v-if="detail.owner">
              <ElButton v-if="detail.phase === 'CLOSED'" @click="show('reopen')">重开病例</ElButton>
              <ElButton
                v-else-if="detail.phase === 'READY'"
                :disabled="pendingVerification"
                type="primary"
                @click="show('close')"
                >正式结案</ElButton
              >
              <ElButton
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
          <p v-for="t in detail.tasks" :key="t.id">
            V{{ t.revision }} · 任务 {{ t.ordinal }} · {{ t.worker || '待分派' }} · {{ labels[t.status] }}
            <ElTag v-if="unfinishedOld.includes(t)" type="warning">旧版待终止</ElTag>
            <ElTag v-if="t.pendingVerifications" type="info"
              >待核实 {{ t.pendingVerifications }} 条</ElTag
            >
            <ElButton link type="primary" @click="emit('open', 'care', t.id)">查看执行记录</ElButton>
          </p>
          <article v-for="r in detail.rounds" :key="r.roundNo" class="item">
            <strong>第 {{ r.roundNo }} 轮 · {{ time(r.openedAt) }}</strong>
            <p v-if="r.reason">重开原因 · {{ r.reason }}</p>
            <div v-for="v in detail.reviews.filter((v) => v.roundNo === r.roundNo)" :key="v.id">
              <p>
                {{ time(v.reviewedAt) }} · {{ v.decision === 'READY' ? '可结案' : '继续跟进' }} ·
                {{ v.findings }}
              </p>
              <p>遗留事项 · {{ v.remaining }}</p>
              <p>后续安排 · {{ v.nextSteps }}</p>
            </div>
            <p v-if="r.closedAt">{{ time(r.closedAt) }} · 结案结论 · {{ r.conclusion }}</p>
            <p v-if="r.summary">反馈 · {{ r.summary }}</p>
          </article>
        </ElCard>
      </div>
    </div>
  </div>
  <ElDialog
    v-model="visible"
    :title="labels[action]"
    width="min(94vw,520px)"
    append-to-body
    :close-on-click-modal="false"
  >
    <ElForm label-position="top" @submit.prevent="submit">
      <ElAlert v-if="failure" type="error" :title="failure" :closable="false" />
      <p>{{ detail?.caseNo }} {{ plan ? ' · V' + plan.revision + ' · ' + plan.content : '' }}</p>
      <p v-if="plan">
        处置位置 · {{ plan.targetHouse }} / {{ plan.targetPen }} · 存栏版本 {{ plan.locationVersion }}
      </p>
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
        ><ElInput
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
            <ElButton link type="danger" @click="form.additionalTasks.splice(i, 1)">移除此任务</ElButton>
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
          ><ElButton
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
    <template #footer
      ><ElButton @click="visible = false">取消</ElButton
      ><ElButton type="primary" :loading="busy" @click="submit">确认提交</ElButton></template
    >
  </ElDialog>
</template>
<style scoped>
.casebook,
.stack {
  display: grid;
  gap: 16px;
  min-width: 0;
}
header {
  padding: 22px;
  border-radius: 16px;
  background:
    linear-gradient(90deg, #d6f9eb, transparent 65%) right center/420px 100% no-repeat,
    #d6f9eb url('/brand/triage.png') right center/auto 100% no-repeat;
}
h1 {
  display: flex;
  align-items: center;
  gap: 10px;
}
.step-heading {
  justify-content: space-between;
  margin-bottom: 12px;
}
.line {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
h1,
h2 {
  color: #134737;
  font-size: 20px;
  font-weight: 650;
  margin: 0;
}
.line h2 {
  color: inherit;
}
h2 {
  font-size: 17px;
  margin: 8px 0;
}
.layout {
  display: grid;
  grid-template-columns: 265px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}
.item {
  border-top: 1px solid var(--el-border-color-lighter);
  padding-top: 14px;
  margin-top: 14px;
  font-size: 14px;
  overflow-wrap: anywhere;
}
p {
  font-size: 14px;
  color: #48635c;
  line-height: 1.7;
  margin: 6px 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
@media (max-width: 760px) {
  .layout {
    grid-template-columns: minmax(0, 1fr);
  }
  header {
    background-size:
      100% 100%,
      auto 70%;
    background-position:
      right center,
      right bottom;
    padding: 14px;
  }
  header p {
    max-width: 52%;
  }
}
</style>
