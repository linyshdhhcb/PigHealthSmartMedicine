<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { computed, onMounted, ref } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import { HugeiconsIcon } from '@hugeicons/vue'
import {
  CalendarClockIcon, CheckListIcon, Clock01Icon, Exchange01Icon, HistoryIcon,
  Location01Icon, Target01Icon, TaskDone01Icon,
} from '@hugeicons/core-free-icons'
import {
  ElButton,
  ElCard,
  ElInput,
  ElInputNumber,
  ElForm,
  ElFormItem,
  ElTag,
  ElAlert,
  ElEmpty,
  ElSkeleton,
  ElTable,
  ElTableColumn,
  ElDescriptions,
  ElDescriptionsItem,
  ElSelect,
  ElOption,
  ElSwitch,
  ElDatePicker,
  ElMessage,
  } from 'element-plus'
import { useSession } from '@/stores/session'
import { time, err } from '@/shared/utils/format'
import { useRowFeedback } from '@/shared/utils/row-feedback'
import { feedbackTimeError, onDay, progress } from './prevention-window'
type Item = {
  id: string
  title: string
  code: string
  planId: string
  planVersion: number
  rowVersion: number
  revision: number
  status: string
  worker: boolean
  vet: boolean
  manager: boolean
  ownerActive: boolean
  blocked: string
  house: string
  pen: string
  penId: string
  batch: string
  batchId: string
  targetCount: number
  completed: number
  medicated: boolean
  prescriptionId: string
  reviewRequired: string
  windowStart: string
  windowEnd: string
  reason: string
  reviewNote: string
  assignee: string
  handovers?: {
    planVersion: number
    changedAt: string
    previousVet: string
    nextVet: string
    manager?: string
    reason?: string
  }[]
  successors?: { login: string; memberId: string }[]
  workers?: { login: string; memberId: string }[]
  eligiblePenIds?: string[]
  history: {
    revision: number
    remaining: number
    pen: string
    completed: number | null
    reason: string
    change: string
    assignee: string
    actor: string
    assignedAt: string
    occurredAt: string
    windowStart: string
    windowEnd: string
  }[]
}
type Balance = {
  batchId: string
  penId: string
  count: number
  version: number
  code: string
  pen: string
}
type Directory = { pens: { id: string; house: string; name: string }[]; balances: Balance[] }
type Rx = {
  id: string
  caseNo: string
  revision: number
  house: string
  pen: string
  batch: string
  validUntil: string
  author: boolean
  status: string
  blocked: string
}
const props = defineProps<{ target: string }>()
const emit = defineEmits<{ changed: []; open: [page: string, id: string] }>()
const s = useSession(),
  base = s.base,
  plans = base + '/prevention-plans',
  path = base + '/prevention-targets'
const vet = computed(() => s.me?.bindings.some((b) => b.role === 'VET'))
const states: Record<string, string> = {
  DRAFT: '草稿',
  READY: '待派发',
  ASSIGNED: '已派发',
  HOLD: '待调整',
  REVIEW: '待复查',
  CLOSED: '已复查',
  CANCELLED: '已取消',
}
const issues: Record<string, string> = {
  VET_INACTIVE: '责任兽医失权，等待管理者交接',
  VET_HANDOVER: '已交接，需核对剩余任务',
  MISSED: '已错过时间窗',
  MOVED: '存栏或栏位发生变化',
  REASSIGN: '执行人权限已变更',
  RX_INVALID: '处方状态或用药记录不匹配',
  DRAFT_CANCELLED: '计划草稿已取消',
}
const actions: Record<string, string> = {
  confirm: '确认整批计划',
  discard: '取消整批草稿',
  handover: '交接防疫计划',
  assign: '派发任务',
  feedback: '提交现场记录',
  review: '复查完成',
  cancel: '取消剩余任务',
  reschedule: '确认调整',
}
const feedback = useRowFeedback()
const compact = useCompactTable(980)
function taskStatus(row: Item) {
  if (!row.ownerActive && row.manager && !['CANCELLED', 'CLOSED'].includes(row.status)) return '待交接'
  return issues[row.blocked] || states[row.status]
}
const { reading, readFailed } = feedback
const rows = ref<Item[]>([]),
  d = ref<Item>(),
  busy = ref(false),
  visible = ref(false),
  error = ref(''),
  editing = ref(false),
  directory = ref<Directory>(),
  rx = ref<Rx[]>([])
const reason = ref(''),
  member = ref(''),
  count = ref<number>(),
  occurred = ref<Date>(),
  filter = ref('')
const target = () => ({ penId: '', count: 1, prescriptionId: '' })
const fresh = () => ({
  title: '',
  code: '',
  reviewRequired: '',
  batchId: '',
  medicated: false,
  window: [] as Date[],
  targets: [target()],
})
const f = ref(fresh())
const positions = computed(() => directory.value?.balances.filter((b) => b.count > 0) ?? [])
const batches = computed(() =>
  Array.from(new Map(positions.value.map((b) => [b.batchId, b.code])).entries()),
)
const day = ref<Date>()
const missedOnly = ref(false)
const scheduled = computed(() =>
  rows.value.filter((x) => onDay(x,day.value) && (x.title + x.code + x.batch + x.pen).includes(filter.value)),
)
const stats = computed(() => progress(scheduled.value))
const shown = computed(() => missedOnly.value ? scheduled.value.filter(x =>
  !['DRAFT','CANCELLED'].includes(x.status) && x.blocked==='MISSED' && x.completed<x.targetCount) : scheduled.value)
const siblings = computed(() => rows.value.filter((x) => x.planId === d.value?.planId))
const unfinished = computed(() =>
  siblings.value.filter((x) => !['CLOSED', 'CANCELLED'].includes(x.status)),
)
function balance(id: string) {
  return positions.value.find((b) => b.batchId === f.value.batchId && b.penId === id)
}
function pen(id: string) {
  return directory.value?.pens.find((p) => p.id === id)
}
function meds(id: string) {
  return rx.value.filter(
    (x) => x.house === pen(id)?.house && x.pen === pen(id)?.name && x.batch === balance(id)?.code,
  )
}
const choices = computed(() =>
  positions.value.filter(
    (b) =>
      b.batchId === f.value.batchId &&
      (!d.value || (d.value.eligiblePenIds?.includes(b.penId) && b.count >= pending.value)),
  ),
)
const pending = computed(() => (d.value ? d.value.targetCount - d.value.completed : 0))
const active = computed(() => d.value && ['ASSIGNED', 'READY', 'HOLD'].includes(d.value.status))
const options = computed(() => {
  const r = d.value
  if (!r) return []
  const out: string[] = []
  if (r.vet && r.status === 'DRAFT') {
    if (!siblings.value.some((x) => x.blocked)) out.push('confirm')
    out.push('discard')
  }
  if (r.successors?.length) out.push('handover')
  if (r.manager && r.status === 'READY' && !r.blocked && r.ownerActive) out.push('assign')
  if (r.worker && r.status === 'ASSIGNED' && !r.blocked && r.ownerActive) out.push('feedback')
  if (r.vet && r.status === 'REVIEW') out.push('review')
  if (r.vet && active.value) out.push('cancel')
  return out
})
async function run(fn: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await fn()
  } catch (e) {
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
async function inspect(id: string) {
  d.value = await s.api(path + '/' + id)
  reason.value = member.value = ''
  count.value = undefined
  occurred.value = undefined
  editing.value = false
  visible.value = true
}
async function load(id = '') {
  visible.value = false
  try {
    rows.value = await feedback.read(() => s.api<Item[]>(path))
  } catch (e) {
    rows.value = []
    throw e
  }
  if (id) await inspect(id)
}
function edit(current?: Item) {
  run(async () => {
    directory.value = await s.api(base + '/directory')
    rx.value = (await s.api<Rx[]>(base + '/prescriptions')).filter(
      (x) => x.author && x.status === 'ACTIVE' && !x.blocked,
    )
    d.value = current
    f.value = fresh()
    if (current) {
      f.value.batchId = current.batchId
      f.value.medicated = current.medicated
      f.value.targets[0]!.count = pending.value
    }
    editing.value = visible.value = true
  })
}
async function submit(action: string) {
  feedback.clear()
  const r = d.value
  let url = path + '/' + r?.id + '/' + action,
    body: unknown,
    version = r?.rowVersion
  if (editing.value) {
    const v = f.value
    if (v.window?.length !== 2 || !v.batchId || (!r && (!v.code || !v.title || !v.reviewRequired)))
      throw Error('请填写计划和有效时间窗')
    const [windowStart, windowEnd] = v.window
    const targets = v.targets.map((t) => {
      const b = balance(t.penId)
      if (!b || !t.count || t.count > b.count || (v.medicated && !t.prescriptionId))
        throw Error('请核对栏位、剩余存栏及处方')
      return { ...t, locationVersion: b.version, prescriptionId: v.medicated ? t.prescriptionId : null }
    })
    if (r) {
      if (!reason.value) throw Error('请填写调整原因')
      body = { ...targets[0], windowStart, windowEnd, reason: reason.value }
    } else {
      url = plans
      version = undefined
      body = {
        title: v.title,
        code: v.code,
        batchId: v.batchId,
        medicated: v.medicated,
        reviewRequired: v.reviewRequired,
        targets,
        windowStart,
        windowEnd,
      }
    }
  } else if (r) {
    if (action === 'handover') {
      if (!member.value || !reason.value) throw Error('请选择接任兽医并说明交接原因')
      url = plans + '/' + r.planId + '/handover'
      version = r.planVersion
      body = {
        memberId: member.value,
        reason: reason.value,
        versions: Object.fromEntries(unfinished.value.map((x) => [x.id, x.rowVersion])),
      }
    } else if (['confirm', 'discard'].includes(action)) {
      url = plans + '/' + r.planId + '/' + action
      version = r.planVersion
      body = {}
    } else {
      if (action === 'assign' && !member.value) throw Error('请选择执行人')
      if (action === 'feedback' && (count.value == null || !occurred.value))
        throw Error('请填写实际完成头数和时间')
      if (action === 'feedback' && occurred.value) {
        const problem = feedbackTimeError(r, occurred.value)
        if (problem) throw Error(problem)
      }
      if (
        (['review', 'cancel'].includes(action) ||
          (action === 'feedback' && count.value !== pending.value)) &&
        !reason.value
      )
        throw Error('请记录原因或复查结论')
      body = {
        memberId: member.value || null,
        reason: reason.value,
        completed: count.value,
        occurredAt: occurred.value,
      }
    }
  }
  if (
    r &&
    !(await MzMessageBox.confirm(
      r.title +
        ' · ' +
        r.batch +
        ' · ' +
        (action === 'handover'
          ? unfinished.value.length + ' 个未结栏位将同时交接'
          : ['confirm', 'discard'].includes(action)
            ? siblings.value.length + ' 个栏位'
            : r.pen),
      actions[action]!,
      { confirmButtonText: actions[action], cancelButtonText: '取消' },
    ).then(
      () => true,
      () => false,
    ))
  )
    return
  // A handover affects only unfinished targets. Other edits are scoped to a
  // single target unless the whole draft is being confirmed or cancelled.
  const affected = action === 'handover' ? unfinished.value
    : ['confirm', 'discard'].includes(action) ? siblings.value : r ? [r] : []
  const priorVersions = new Map(affected.map(row => [row.id, row.rowVersion]))
  const id = await s.api<string>(url, 'POST', body, version)
  emit('changed')
  ElMessage.success('已保存')
  await load()
  const changed = shown.value.filter(row => {
    if (!r) return row.planId === id
    const prior = priorVersions.get(row.id)
    return prior !== undefined && row.rowVersion > prior
  })
  feedback.mark(r ? 'updated' : 'added', changed.map(row => row.id))
  if (!r) {
    const first = rows.value.find((x) => x.planId === id)
    if (first) await inspect(first.id)
  }
}
onMounted(() => run(() => load(props.target)))
</script>
<template>
  <section class="mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/prevention.svg" alt="" />防疫计划</h1>
        <p>按批次和栏位跟踪。部分完成、转群或错过时间窗后，由兽医核对剩余任务。</p>
      </div>
      <div class="mz-action-group">
        <ElButton :icon="actionIcon.edit" v-if="vet" type="primary" :disabled="busy" @click="edit()">拟定计划</ElButton>
        <ElButton :icon="actionIcon.refresh" :loading="reading" :disabled="busy" @click="run(() => load())">刷新</ElButton>
      </div>
    </header>
    <ElAlert v-if="error && !visible" :title="error" type="error" :closable="false" />
    <ElCard shadow="never" class="mz-list-surface">
      <div class="mz-list-toolbar"><div class="mz-filter-field"><label for="prevention-filter">搜索计划</label><ElInput id="prevention-filter"
        v-model.trim="filter"
        clearable
        placeholder="搜索计划、批次或栏位" /></div>
        <ElDatePicker v-model="day" type="date" clearable placeholder="执行窗口包含日期" aria-label="执行窗口包含日期"/>
        <ElSwitch v-model="missedOnly" active-text="只看漏执行"/>
      </div>
      <dl v-if="!readFailed && (!reading || rows.length)" class="coverage">
        <div>
          <dt><HugeiconsIcon :icon="Target01Icon" :size="18" aria-hidden="true" />计划覆盖率</dt>
          <dd>{{ stats.percent }}</dd>
        </div>
        <div>
          <dt><HugeiconsIcon :icon="TaskDone01Icon" :size="18" aria-hidden="true" />累计完成</dt>
          <dd>{{ stats.completed }} <small>/ {{ stats.total }} 头次</small></dd>
        </div>
        <div>
          <dt><HugeiconsIcon :icon="CalendarClockIcon" :size="18" aria-hidden="true" />错过窗口</dt>
          <dd :class="{ missed: stats.missed }">{{ stats.missed }} <small>项</small></dd>
        </div>
        <div>
          <dt><HugeiconsIcon :icon="Clock01Icon" :size="18" aria-hidden="true" />错过窗口剩余</dt>
          <dd :class="{ missed: stats.missingCount }">{{ stats.missingCount }} <small>头次</small></dd>
        </div>
      </dl>
      <p class="coverage-note">按设备本地日期和搜索范围汇总已确认、未取消的任务，统计各任务累计进度。同一个体参与多项计划按多头次计。漏执行开关仅筛选明细。</p>
      <ElTable :key="String(compact)" :data="shown" row-key="id" :row-class-name="feedback.rowClass" :aria-busy="reading">
        <ElTableColumn label="计划" min-width="190">
          <template #default="{ row }">
            <ElButton :icon="actionIcon.plan" class="plan-title" link type="primary" :disabled="busy" @click="run(() => inspect(row.id))">{{ row.title }}</ElButton>
            <p class="plan-code">{{ row.code }} · V{{ row.revision }}</p>
            <div v-if="compact" class="plan-summary">
              <div class="line">
                <ElTag class="plan-state" :type="row.blocked || row.status === 'HOLD' ? 'warning' : 'primary'">{{ taskStatus(row as Item) }}</ElTag>
                <strong>{{ row.completed }} / {{ row.targetCount }} 头</strong>
              </div>
              <p>{{ row.house }} / {{ row.pen }} · <span class="batch">{{ row.batch }}</span></p>
              <p>执行人 {{ row.assignee || '—' }}</p>
              <p>截止 {{ time(row.windowEnd) }}</p>
            </div>
          </template>
        </ElTableColumn>
        <template v-if="!compact">
          <ElTableColumn label="对象" min-width="165">
            <template #default="{ row }">{{ row.house }} / {{ row.pen }}<p class="plan-code">{{ row.batch }}</p></template>
          </ElTableColumn>
          <ElTableColumn label="进度" min-width="100">
            <template #default="{ row }">{{ row.completed }} / {{ row.targetCount }} 头</template>
          </ElTableColumn>
          <ElTableColumn label="状态" min-width="125">
            <template #default="{ row }">
              <ElTag class="plan-state" :type="row.blocked || row.status === 'HOLD' ? 'warning' : 'primary'">{{ taskStatus(row as Item) }}</ElTag>
            </template>
          </ElTableColumn>
          <ElTableColumn prop="assignee" label="执行人" min-width="124" />
          <ElTableColumn label="截止时间" min-width="170">
            <template #default="{ row }">{{ time(row.windowEnd) }}</template>
          </ElTableColumn>
        </template>
        <template #empty>
          <ElSkeleton v-if="reading" class="mz-table-skeleton" :count="3" :rows="3" aria-label="正在加载防疫任务" role="status" />
          <ElEmpty v-else :description="readFailed ? '防疫任务未加载，请刷新重试' : '暂无匹配的防疫任务'" />
        </template>
      </ElTable>
    </ElCard>
    <MzDrawer
      v-model="visible"
      size="min(660px,100vw)"
      :title="editing ? (d ? '调整剩余任务' : '拟定防疫计划') : d?.title"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <ElForm label-position="top" v-if="editing" class="plan-form">
        <template v-if="!d">
          <h3 class="mz-section-title"><HugeiconsIcon :icon="CheckListIcon" :size="18" aria-hidden="true" />计划信息</h3>
          <ElFormItem label="计划编号"
            ><ElInput v-model.trim="f.code" placeholder="字母、数字、短横线或下划线" maxlength="32"
          /></ElFormItem>
          <ElFormItem label="计划名称"><ElInput v-model.trim="f.title" maxlength="100" /></ElFormItem>
          <ElFormItem label="适用批次"
            ><ElSelect v-model="f.batchId" @change="f.targets = [target()]"
              ><ElOption v-for="b in batches" :key="b[0]" :value="b[0]" :label="b[1]" /></ElSelect
          ></ElFormItem>
          <ElFormItem label="复查要求"
            ><ElInput v-model.trim="f.reviewRequired" type="textarea" maxlength="500"
          /></ElFormItem>
          <ElFormItem label="涉及用药，须关联有效处方"><ElSwitch v-model="f.medicated" /></ElFormItem>
        </template>
        <ElAlert
          v-else
          type="info"
          :closable="false"
          :description="
            choices.length
              ? '仅列出存栏足够的原栏和有转栏记录的可用栏位，请核对实际对象。'
              : '暂无可承接全部剩余数量的栏位，请核对存栏、转栏记录和权限。'
          "
          :title="d.batch + ' · 已完成 ' + d.completed + ' 头，本次只调整剩余 ' + pending + ' 头'"
        />
        <h3 class="mz-section-title"><HugeiconsIcon :icon="Target01Icon" :size="18" aria-hidden="true" />执行安排</h3>
        <ElFormItem label="执行时间窗"
          ><ElDatePicker
            v-model="f.window"
            type="datetimerange"
            :name="['prevention-start-time', 'prevention-end-time']"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            style="max-width: 100%"
        /></ElFormItem>
        <ElCard shadow="never" class="mz-list-surface plan-target" v-for="(t, i) in f.targets" :key="i">
          <h4 v-if="f.targets.length > 1" class="mz-section-title">栏位 {{ i + 1 }}</h4>
          <ElFormItem label="目标栏位"
            ><ElSelect v-model="t.penId" @change="t.prescriptionId = ''">
              <ElOption
                v-for="b in choices"
                :key="b.penId"
                :value="b.penId"
                :label="[pen(b.penId)?.house, b.pen, b.count + ' 头'].join(' · ')"
                :disabled="f.targets.some((x, j) => j !== i && x.penId === b.penId)" /></ElSelect
          ></ElFormItem>
          <ElFormItem label="目标头数"
            ><ElInputNumber
              v-model="t.count"
              :min="1"
              :precision="0"
              :disabled="!!d"
              :max="d ? pending : balance(t.penId)?.count"
          /></ElFormItem>
          <ElFormItem v-if="f.medicated" label="关联处方版本"
            ><ElSelect v-model="t.prescriptionId" placeholder="须覆盖整个时间窗"
              ><ElOption
                v-for="r in meds(t.penId)"
                :key="r.id"
                :value="r.id"
                :label="r.caseNo + ' · V' + r.revision + ' · ' + time(r.validUntil)" /></ElSelect
          ></ElFormItem>
          <ElButton :icon="actionIcon.remove" v-if="f.targets.length > 1" link type="danger" @click="f.targets.splice(i, 1)"
            >移除栏位</ElButton
          >
        </ElCard>
        <ElFormItem v-if="d" label="调整原因"
          ><ElInput v-model.trim="reason" maxlength="500" type="textarea"
        /></ElFormItem>
        <div class="mz-form-actions">
          <ElButton :icon="actionIcon.add" v-if="!d" :disabled="f.targets.length >= 100" @click="f.targets.push(target())">添加栏位</ElButton>
          <ElButton :icon="d ? actionIcon.check : actionIcon.save"
            :disabled="!f.targets[0]?.penId"
            :loading="busy"
            type="primary"
            @click="run(() => submit('reschedule'))"
          >{{ d ? '确认调整' : '保存草稿' }}</ElButton>
        </div>
      </ElForm>
      <div v-else-if="d" class="mz-detail-stack">
        <div class="line">
          <ElTag>{{ states[d.status] }}</ElTag
          >{{ d.code }} · V{{ d.revision }}
        </div>
        <section class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="Location01Icon" :size="18" aria-hidden="true" />执行对象与进度</h2>
          <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
            <ElDescriptionsItem label="批次">{{ d.batch }}</ElDescriptionsItem>
            <ElDescriptionsItem label="猪舍与栏位">{{ d.house }} · {{ d.pen }}</ElDescriptionsItem>
            <ElDescriptionsItem label="执行时间窗">
              <div class="line"><span>{{ time(d.windowStart) }}</span>至<span>{{ time(d.windowEnd) }}</span></div>
            </ElDescriptionsItem>
            <ElDescriptionsItem label="执行进度">
              <div class="line">
                <span>目标 {{ d.targetCount }} 头</span>
                <span>完成 {{ d.completed }} 头</span>
                <ElTag size="small" effect="plain">剩余 {{ pending }} 头</ElTag>
              </div>
            </ElDescriptionsItem>
          </ElDescriptions>
        </section>
        <ElAlert
          v-if="!d.ownerActive || d.blocked"
          type="warning"
          :closable="false"
          :title="!d.ownerActive ? '责任兽医授权已变化' : issues[d.blocked] || '需重新核对'"
        />
        <section class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="CheckListIcon" :size="18" aria-hidden="true" />复查要求</h2>
          <p>{{ d.reviewRequired }}</p>
          <p v-if="d.reason">{{ issues[d.reason] || d.reason }}</p>
          <p v-if="d.reviewNote" class="mz-detail-note">核对记录 · {{ d.reviewNote }}</p>
        </section>
        <ElAlert
          v-if="d.medicated"
          type="warning"
          title="用药须通过专属任务执行。防疫反馈仅登记进度。"
          :closable="false"
        />
        <ElButton :icon="actionIcon.prescription"
          v-if="d.prescriptionId"
          link
          type="primary"
          @click="emit('open', 'prescriptions', d.prescriptionId)"
          >查看关联处方</ElButton
        >
        <section v-if="d.status === 'DRAFT'" class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="Target01Icon" :size="18" aria-hidden="true" />本次确认的全部栏位</h2>
          <ElTable :data="siblings" row-key="id">
            <ElTableColumn label="猪舍与栏位" min-width="126">
              <template #default="{ row }">{{ row.house }} · {{ row.pen }}</template>
            </ElTableColumn>
            <ElTableColumn label="目标头数" min-width="96">
              <template #default="{ row }">{{ row.targetCount }} 头</template>
            </ElTableColumn>
            <ElTableColumn label="需核对" min-width="92">
              <template #default="{ row }">{{ issues[row.blocked] || '—' }}</template>
            </ElTableColumn>
          </ElTable>
        </section>
        <template v-else>
          <section v-if="d.handovers?.length" class="mz-detail-block">
            <h2 class="mz-section-title"><HugeiconsIcon :icon="Exchange01Icon" :size="18" aria-hidden="true" />计划交接历史</h2>
            <div class="mz-record-stack">
              <article v-for="h in d.handovers" :key="h.planVersion" class="mz-detail-block">
                <div class="line"><ElTag effect="plain">交接前 V{{ h.planVersion }}</ElTag><time>{{ time(h.changedAt) }}</time></div>
                <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
                  <ElDescriptionsItem label="责任兽医">{{ h.previousVet }} → {{ h.nextVet }}</ElDescriptionsItem>
                  <ElDescriptionsItem v-if="h.manager" label="办理人">{{ h.manager }}</ElDescriptionsItem>
                  <ElDescriptionsItem v-if="h.reason" label="交接原因">{{ h.reason }}</ElDescriptionsItem>
                </ElDescriptions>
              </article>
            </div>
          </section>
          <section class="mz-detail-block">
            <h2 class="mz-section-title"><HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />历次安排</h2>
            <div class="mz-record-stack">
              <article v-for="h in d.history" :key="h.revision" class="mz-detail-block">
                <div class="line">
                  <ElTag effect="plain">V{{ h.revision }}</ElTag>
                  <span>{{ h.pen }}</span><span>应完成 {{ h.remaining }} 头</span>
                </div>
                <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
                  <ElDescriptionsItem label="执行时间窗">
                    <div class="line"><span>{{ time(h.windowStart) }}</span>至<span>{{ time(h.windowEnd) }}</span></div>
                  </ElDescriptionsItem>
                  <ElDescriptionsItem v-if="h.change" label="调整说明">{{ h.change }}</ElDescriptionsItem>
                  <ElDescriptionsItem v-if="h.assignee" label="派发给">{{ h.assignee }} · {{ time(h.assignedAt) }}</ElDescriptionsItem>
                  <ElDescriptionsItem v-if="h.completed != null" label="实际完成">
                    <div>{{ h.completed }} 头 · {{ h.actor }}</div>
                    <time>{{ time(h.occurredAt) }}</time>
                    <p v-if="h.reason">{{ h.reason }}</p>
                  </ElDescriptionsItem>
                </ElDescriptions>
              </article>
            </div>
          </section>
        </template>
        <ElForm label-position="top">
          <template v-if="d.successors">
            <ElAlert
              type="warning"
              :closable="false"
              title="整批交接后，未完成任务暂停，已完成栏位仍需复查。已关闭或取消的栏位不受影响。"
            />
            <ElTable :data="unfinished" row-key="id" class="unfinished">
              <ElTableColumn label="未结栏位" min-width="116">
                <template #default="{ row }">{{ row.house }} · {{ row.pen }}</template>
              </ElTableColumn>
              <ElTableColumn label="状态" min-width="88">
                <template #default="{ row }">{{ states[row.status] }}</template>
              </ElTableColumn>
              <ElTableColumn label="已完成 / 目标" min-width="122">
                <template #default="{ row }">{{ row.completed }} / {{ row.targetCount }} 头</template>
              </ElTableColumn>
            </ElTable>
            <ElFormItem v-if="d.successors.length" label="接任兽医">
              <ElSelect v-model="member" placeholder="选择覆盖全部未结栏位的兽医">
                <ElOption
                  v-for="v in d.successors"
                  :key="v.memberId"
                  :label="v.login"
                  :value="v.memberId"
                />
              </ElSelect>
            </ElFormItem>
            <p v-else>暂无覆盖全部未结栏位及历史位置的其他兽医，请检查成员分工。</p>
            <ElFormItem v-if="d.successors.length" label="交接原因">
              <ElInput v-model.trim="reason" type="textarea" maxlength="240" />
            </ElFormItem>
          </template>
          <ElFormItem v-if="options.includes('assign')" label="指定执行人"
            ><ElSelect v-model="member" placeholder="选择有权限的养殖人员"
              ><ElOption
                v-for="w in d.workers"
                :key="w.memberId"
                :label="w.login"
                :value="w.memberId" /></ElSelect
          ></ElFormItem>
          <template v-if="options.includes('feedback')">
            <ElFormItem label="本次完成头数，未执行填 0"
              ><ElInputNumber v-model="count" :min="0" :max="pending" :precision="0"
            /></ElFormItem>
            <ElFormItem label="实际发生时间"
              ><ElDatePicker v-model="occurred" type="datetime" /></ElFormItem
          ></template>
          <ElFormItem
            v-if="options.some((a) => ['feedback', 'cancel', 'review'].includes(a))"
            label="未完成原因、调整说明或复查结论"
            ><ElInput v-model.trim="reason" type="textarea" maxlength="500"
          /></ElFormItem>
          <div class="mz-action-group">
            <ElButton :icon="actionIcon.byLabel(actions[a])"
              v-for="a in options"
              :key="a"
              :loading="busy"
              :type="['cancel', 'discard'].includes(a) ? 'warning' : 'primary'"
              @click="run(() => submit(a))"
              >{{ actions[a] }}</ElButton
            >
            <ElButton :icon="actionIcon.edit" v-if="active && d.vet" :disabled="busy" @click="edit(d)">调整剩余任务</ElButton>
          </div>
        </ElForm>
      </div>
      <ElAlert v-if="error" class="plan-error" type="error" :title="error" :closable="false" />
    </MzDrawer>
  </section>
</template>
<style scoped>
section {
  min-width: 0;
}
.mz-list-toolbar .mz-filter-field { width: min(320px, 100%); }
.mz-list-toolbar { justify-content: flex-start; }
.plan-title { max-width: 100%; text-align: start; white-space: normal; overflow-wrap: anywhere; line-height: 1.6; font-weight: 600; }
.plan-code { color: var(--mz-muted); }
.plan-summary { display: grid; gap: 4px; margin-top: 8px; }
.plan-summary strong { font-weight: 600; color: var(--mz-heading); }
.batch { display: inline-block; max-width: 100%; overflow-wrap: anywhere; }
.plan-state { max-width: 100%; white-space: normal; height: auto; min-height: 24px; line-height: 1.6; }
.plan-form .mz-section-title, .plan-target { margin-bottom: var(--mz-block-gap); }
.plan-form h3:not(:first-child) { border-top: 1px solid var(--mz-row-line); padding-top: var(--mz-block-gap); }
.plan-form .mz-form-actions { padding-top: 0; }
.plan-error { margin-top: var(--mz-block-gap); }
.line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--mz-action-gap);
}
.coverage {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--mz-block-gap);
  padding: var(--mz-card-padding);
  background: var(--mz-page);
  border-radius: var(--mz-card-radius);
}
.coverage dt { display: flex; align-items: center; gap: 6px; color: var(--mz-heading); font-weight: 600; }
.coverage dt svg { color: var(--mz-primary); flex-shrink: 0; }
.coverage dd {
  margin-top: 6px;
  color: var(--mz-primary);
  font-size: var(--mz-number-size);
  font-weight: 650;
  line-height: 1.6;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.coverage .missed { color: var(--mz-attention); }
.coverage small, time { color: var(--mz-muted); font-size: 14px; font-weight: 400; }
.coverage-note { margin: 8px 0 var(--mz-block-gap); color: var(--mz-text); line-height: 1.6; }
.unfinished { margin: var(--mz-block-gap) 0; }
@media (max-width: 1000px) {
  .coverage { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 760px) {
  .mz-list-toolbar .mz-filter-field, .mz-list-toolbar :deep(.el-date-editor) { width: 100%; }
  .plan-form .el-button { min-height: 44px; }
}
</style>
