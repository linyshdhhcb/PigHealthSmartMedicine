<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import TransferInbox from './TransferInbox.vue'
import { Audit01Icon, Clock01Icon, Exchange01Icon, HistoryIcon, Task01Icon, UserIcon, Alert02Icon, Notification02Icon } from '@hugeicons/core-free-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ElTimeline, ElTimelineItem } from 'element-plus'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, onMounted, ref, reactive, watch } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElDatePicker,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
  ElTable,
  ElTableColumn,
  ElTag,
  ElDescriptions,
  ElDescriptionsItem,
} from 'element-plus'
import { clinicalEvent } from '../../../../shared/clinical-notices'
import ReportExport from '@/features/reporting/ReportExport.vue'
import { useSession } from '@/stores/session'
import type { CenterFilter } from '@/shared/utils/workspace-link'
const props = defineProps<{ audit: boolean; target: string; initialFilter?: CenterFilter }>()
const emit = defineEmits<{
  source: [id: string]
  field: [page: string, id: string, filter?: CenterFilter]
  invite: []
  changed: []
}>()
function eventLabel(event: string) {
  const clinical = clinicalEvent(event)
  if (clinical) return clinical
  return event?.startsWith('SUPPLEMENT_') ? '补充材料' : (labels[event] ?? event)
}
const compact = useCompactTable()
const auditQuery = ref<Record<string, string>>()
const s = useSession()
interface Entry {
  id: string
  workId: string
  kind: string
  status: string
  title: string
  priority: string
  dueAt: string
  overdue: boolean
  rowVersion: number
  role: string
  penId: string
  pen: string
  login: string
  event: string
  readAt: string
  createdAt: string
  resolution: string
  round: number
  outcome: string
  action: string
  subject: string
  requestId: string
  reason: string
  changes: string
  happenedAt: string
  sourceId: string
}
interface Candidate {
  memberId: string
  login: string
  role: string
  penId: string
  code: string
  pen: string
}
const saved = props.audit || props.target || !s.farm ? undefined : props.initialFilter
const tab = ref(props.audit ? 'audit-events' : saved?.tab ?? 'work-items')
const personal = ref(!s.platform && !s.farm)
const base = computed(() => (personal.value ? '/me' : s.base))
const task = computed(() => tab.value === 'work-items')
const rows = ref<Entry[]>([]),
  loading = ref(false),
  error = ref(''),
  next = ref<string | null>(null)
const history = ref<string[]>([])
const detail = ref<Entry>()
const transfers = ref<InstanceType<typeof TransferInbox>>()
const steps = ref<{seq:number;status:string;happenedAt:string;round:number;login?:string;dueAt?:string}[]>([])
const stepError = ref(false)
const drawer = ref(false)
const status = ref(props.audit ? '' : saved?.status ?? 'PENDING'),
  date = ref<Date | undefined>(saved?.dueBefore ? new Date(saved.dueBefore) : undefined),
  from = ref<Date>(),
  actor = ref(''),
  action = ref(''),
  trace = ref('')
const labels: Record<string, string> = {
  WITHDRAWN: '已撤销',
  MANAGER_NUDGE: '管理者催办',
  FOLLOW_UP_REQUEST: '请求病例复查',
  OPEN: '待办理',
  PENDING: '未办结',
  OVERDUE: '已逾期',
  DONE: '已办结',
  CANCELLED: '已取消',
  UNASSIGNED: '待改派',
  EXPIRED: '已过期',
  READ: '已读',
  UNREAD: '未读',
  ASSIGNED: '新待办',
  TRIAGE_CLAIM: '兽医已接诊',
  TRIAGE_CLOSE: '异常已关闭',
  TRIAGE_LINK: '已关联原件',
  TRIAGE_OPEN_CASE: '异常已关联病例',
  TRIAGE_TRANSFER: '接诊已转交',
  TRIAGE_REOPEN: '复核后重新接诊',
  TRIAGE_RELEASED: '待重新分派',
  REASSIGNED: '任务改派',
  URGENT: '紧急提醒',
  SUCCESS: '成功',
  DENIED: '拒绝',
  FAILED: '失败',
  WORKER: '养殖人员',
  VET: '兽医',
  ACCEPTED: '已接受',
  DECLINED: '已拒绝',
  CONFIRMED: '已确认',
  REVOKED: '已撤销',
}
const options = computed(() =>
  props.audit
    ? ['SUCCESS', 'DENIED', 'FAILED']
    : task.value
      ? ['PENDING', 'OVERDUE', 'UNASSIGNED', 'DONE', 'CANCELLED', 'EXPIRED']
      : ['UNREAD', 'READ'],
)
const caption = computed(() => (props.audit ? '操作审计' : task.value ? '统一待办' : '站内通知'))
const time = (v: string) => (v ? new Date(v).toLocaleString('zh-CN', { hour12: false }) : '—')
const failure = (e: unknown) =>
  e instanceof Error && !(e instanceof TypeError) ? e.message : '无法连接服务，请稍后重试'
let generation = 0
async function load(cursor = '') {
  const current = ++generation
  loading.value = true
  rows.value = []
  error.value = ''
  next.value = null
  const q = new URLSearchParams({ limit: '15' })
  if (cursor) q.set('cursor', cursor)
  if (status.value) q.set(props.audit ? 'outcome' : 'status', status.value)
  if (actor.value) q.set('actor', actor.value)
  if (action.value) q.set('action', action.value)
  if (trace.value) q.set('requestId', trace.value)
  if (from.value) q.set('from', from.value.toISOString())
  if (date.value) q.set(props.audit ? 'to' : 'dueBefore', date.value.toISOString())
  try {
    const page = await s.api<{ items: Entry[]; nextCursor: string | null }>(
      base.value + '/' + tab.value + '?' + q,
    )
    if (current !== generation) return
    if (props.audit) {
      q.delete('limit')
      q.delete('cursor')
      auditQuery.value = Object.fromEntries(q.entries())
    }
    rows.value = page.items
    next.value = page.nextCursor
  } catch (e) {
    if (current === generation) error.value = failure(e)
  } finally {
    if (current === generation) loading.value = false
  }
}
function openBusiness(page: string, id: string) {
  const filter = personal.value || props.audit ? undefined :
    { tab: tab.value, status: status.value, dueBefore: date.value?.toISOString() }
  emit('field', page, id, filter)
}
function search() {
  history.value = []
  load()
}
function reset() {
  status.value = task.value ? 'PENDING' : ''
  date.value = undefined
  from.value = undefined
  actor.value = ''
  action.value = ''
  trace.value = ''
  search()
}
function forward() {
  if (next.value) {
    history.value.push(next.value)
    load(next.value)
  }
}
function back() {
  history.value.pop()
  load(history.value.at(-1))
}
watch([tab, personal], reset)
onMounted(async () => {
  await load()
  if (props.target && !props.audit) await inspect({ id: props.target } as Entry)
})
async function inspect(row: Entry) {
  const current = ++generation
  const url = base.value + '/' + tab.value
  loading.value = true
  error.value = ''
  try {
    if (props.audit) {
      const response = await s.api<{ items: Entry[] }>(base.value + '/audit-events?id=' + row.id)
      if (current !== generation) return
      const item = response.items[0]
      if (!item) throw new Error('记录不存在或无权查看')
      detail.value = item
      drawer.value = true
      return
    }
    const result = await s.api<Entry>(url + '/' + row.id)
    if (current !== generation) return
    if (!task.value && !result.readAt) {
      await s.api(url + '/' + row.id + '/read', 'PUT')
      if (current !== generation) return
      row.readAt = new Date().toISOString()
      emit('changed')
    }
    steps.value = []
    stepError.value = false
    if (!personal.value && s.farm && task.value) {
      try {
        const items = await s.api<typeof steps.value>(base.value+'/work-items/'+result.workId+'/steps')
        if(current !== generation) return
        steps.value = items
      } catch {
        if(current !== generation) return
        stepError.value = true
      }
    }
    detail.value = result
    drawer.value = true
    if (status.value === 'UNREAD') rows.value = rows.value.filter((r) => r.id !== row.id)
  } catch (e) {
    if (current !== generation) return
    error.value = failure(e)
    rows.value = []
  } finally {
    if (current === generation) loading.value = false
  }
}
const auditEntities: Record<string, string> = {
  stock_event: '存栏流水',
  stock_entry: '存栏分录',
  batch_balance: '栏位存栏',
  role_grant: '成员授权',
  clinical_case: '病例',
  case_handover: '病例交接',
  case_incident: '关联异常',
  case_round: '病例轮次',
  case_note: '专业记录',
  consultation: '会诊',
  case_follow_up: '病例复查',
  care_plan: '处置方案',
  plan_step: '处置步骤',
  execution_task: '执行任务',
  prescription: '处方',
  prescription_event: '用药记录',
  prescription_review: '处方复核',
  prevention_plan: '防疫计划',
  prevention_target: '防疫目标',
  prevention_handover: '防疫交接',
  prevention_revision: '防疫版本',
  prevention_assignment: '防疫派发',
  prevention_execution: '防疫执行',
  work_item: '待办',
}
const auditFields: Record<string, string> = {
  id: '记录编号',
  status: '状态',
  row_version: '数据版本',
  role: '角色',
  membership_id: '成员编号',
  corrects_id: '原流水编号',
  correction_no: '更正序号',
  corrected_count: '更正后变动头数',
  resulting_count: '结余头数',
  delta: '变动头数',
  head_count: '存栏头数',
  event_id: '流水编号',
  type: '类型',
  previous_vet: '原责任兽医',
  next_vet: '接任兽医',
  manager: '交接管理者',
  changed_at: '交接时间',
  owner_vet_id: '责任兽医',
  case_id: '病例编号',
  current_round_id: '当前轮次编号',
  round_id: '轮次编号',
  plan_id: '计划编号',
  plan_version: '计划版本',
  target_id: '目标编号',
  revision: '业务版本',
  ordinal: '步骤序号',
  assignee_id: '执行人',
  worker_id: '执行人',
  assignee: '负责人',
  author_id: '记录人',
  reviewer_id: '复核人',
  actor: '操作人',
  dispatcher: '派发人',
  granted_by: '授权人',
  vet_verified_at: '任职核验时间',
  granted_at: '授权时间',
  signed_by: '签发人',
  signed_at: '签发时间',
  assigned_at: '派发时间',
  invited_vet_id: '受邀兽医',
  pen_id: '栏位编号',
  target_pen_id: '目标栏位',
  batch_id: '批次编号',
  prescription_id: '处方编号',
  decision: '决定',
  action: '动作',
  kind: '类型',
  target_count: '目标头数',
  completed: '完成头数',
  remaining: '剩余头数',
  window_start: '开始时间',
  window_end: '结束时间',
  occurred_at: '发生时间',
  due_at: '截止时间',
  incident_id: '异常编号',
  location_version: '存栏版本',
  round_no: '轮次',
  source_id: '来源编号',
  priority: '优先级',
}
const changes = computed(() => (detail.value?.changes ? JSON.parse(detail.value.changes) : []))
const command = ref(''),
  formOpen = ref(false),
  saving = ref(false),
  formError = ref('')
const candidates = ref<Candidate[]>([])
const form = reactive({
  title: '',
  priority: 'NORMAL',
  dueAt: undefined as Date | undefined,
  selected: undefined as number | undefined,
  reason: '',
})
const assigning = computed(() => ['分派任务', '改派','发起交接'].includes(command.value))
let key = crypto.randomUUID()
async function edit(value: string) {
  key = crypto.randomUUID()
  command.value = value
  formError.value = ''
  Object.assign(form, {
    title: '',
    priority: 'NORMAL',
    dueAt: undefined,
    selected: undefined,
    reason: '',
  })
  candidates.value = []
  formOpen.value = true
  if (assigning.value) {
    saving.value = true
    try {
      const endpoint =
        value === '改派' && detail.value?.kind === 'CASE'
          ? '/work-items/' + detail.value.workId + '/successors'
          : '/duty-candidates'
      const available = await s.api<Candidate[]>(base.value + endpoint)
      candidates.value = available.filter(
        (c) =>
          value === '分派任务' ||
          (c.penId === detail.value?.penId &&
            c.role === detail.value.role &&
            c.login !== detail.value.login && (value!=='发起交接' || c.login!==s.me?.user.login)),
      )
    } catch (e) {
      formError.value = failure(e)
    } finally {
      saving.value = false
    }
  }
}
async function submit() {
  const create = command.value === '分派任务'
  const person = form.selected == null ? undefined : candidates.value[form.selected]
  if (assigning.value && !person) {
    formError.value = '请先选择具备责任区权限的成员'
    return
  }
  if (create ? !form.title || !form.dueAt : !form.reason) {
    formError.value = '请填写完整信息'
    return
  }
  saving.value = true
  formError.value = ''
  const suffix = command.value==='催办'?'nudge':command.value==='请求复查'?'follow-up':command.value==='发起交接'?'offer':command.value === '改派' ? 'reassign' : command.value === '办结' ? 'complete' : 'cancel'
  try {
    await s.api(
      base.value + '/work-items' + (create ? '' : '/' + detail.value!.workId + '/' + suffix),
      'POST',
      ['offer','follow-up','nudge'].includes(suffix) ? {reason:form.reason,memberId:person?.memberId} : {
        title: form.title,
        priority: form.priority,
        dueAt: form.dueAt,
        memberId: person?.memberId,
        penId: person?.penId,
        role: person?.role,
        reason: form.reason,
      },
      create ? undefined : detail.value?.rowVersion,
      key,
    )
    formOpen.value = false
    drawer.value = false
    ElMessage.success(command.value + '成功')
    if(suffix==='offer') void transfers.value?.load()
    emit('changed')
    search()
  } catch (e) {
    formError.value = failure(e)
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <section class="mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1>
          <img :src="'/icons/' + (audit ? 'audit' : task ? 'assignment' : 'inbox') + '.svg'" alt="" width="32" />
          {{ caption }}
        </h1>
        <p>
          {{
            audit
              ? '当前空间的操作记录 · 点击详情核对变更前后状态'
              : personal
                ? '个人收件箱 · 入场邀请与管理者接任'
                : s.platform
                  ? '平台空间 · 管理交接复核'
                  : s.farm?.name + ' · ' + (s.manager ? '全场任务' : '本人任务')
          }}{{ !audit && !task ? ' · 查看即标记已读，待办仍需办理' : '' }}
        </p>
      </div>
      <div class="mz-action-group">
        <ElSegmented
          v-if="!audit"
          v-model="tab"
          :options="[
            { label: '待办', value: 'work-items', icon: Task01Icon },
            { label: '通知', value: 'notifications', icon: Notification02Icon },
          ]">
          <template #default="{ item }">
            <span class="mz-option-label"><HugeiconsIcon :icon="item.icon" :size="16" aria-hidden="true" />{{ item.label }}</span>
          </template>
        </ElSegmented>
        <ReportExport
          v-if="audit && s.platform && auditQuery && !error && !loading"
          :filters="{ audit: auditQuery }"
        />
        <ElButton :icon="personal ? actionIcon.back : actionIcon.inbox" v-if="!audit && (s.platform || s.farm)" @click="personal = !personal">{{
          personal ? '返回当前空间' : '个人收件箱'
        }}</ElButton>
        <ElButton :icon="actionIcon.assign" v-if="task && s.manager && !personal" type="primary" @click="edit('分派任务')"
          >分派任务</ElButton
        >
      </div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <TransferInbox v-if="!audit && !personal && s.farm && task" :key="s.base" ref="transfers" @changed="search();emit('changed')" />
      <div class="tools filters mz-list-toolbar" :class="{ 'audit-filters': audit }">
        <template v-if="audit">
          <ElInput v-model.trim="actor" placeholder="操作账号" clearable aria-label="操作账号" />
          <ElInput v-model.trim="action" placeholder="动作关键词" clearable aria-label="动作关键词" />
          <ElInput v-model.trim="trace" placeholder="追踪编号" clearable aria-label="追踪编号" />
        </template>
        <ElSelect v-model="status" clearable placeholder="全部状态" aria-label="状态"
          ><ElOption v-for="v in options" :key="v" :label="labels[v]" :value="v"
        /></ElSelect>
        <ElDatePicker v-if="audit" v-model="from" type="datetime" placeholder="开始时间" />
        <ElDatePicker
          v-if="task || audit"
          v-model="date"
          type="datetime"
          :placeholder="audit ? '结束时间之前' : '截止时间之前'"
        />
        <div class="mz-action-group">
          <ElButton :icon="actionIcon.search" type="primary" plain @click="search" :loading="loading">查询</ElButton>
          <ElButton :icon="actionIcon.reset" @click="reset">重置</ElButton>
        </div>
      </div>
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
      <ElTable :key="tab + compact" :data="rows">
        <ElTableColumn v-if="compact" :label="caption" min-width="145">
          <template #default="{ row }">
            <div class="entry-summary">
              <template v-if="audit">
                <div class="entry-line">
                  <ElTag :type="row.outcome === 'SUCCESS' ? 'success' : 'danger'" size="small">
                    {{ labels[row.outcome] }}
                  </ElTag>
                  <strong>{{ row.login }}</strong>
                </div>
                <span>{{ row.action }}</span>
              </template>
              <template v-else>
                <strong>{{ row.title }}</strong>
                <div class="entry-line">
                  <ElTag v-if="!task && !row.readAt" size="small">未读</ElTag>
                  <ElTag :type="row.overdue || row.priority === 'URGENT' ? 'danger' : 'info'" size="small">
                    {{ row.priority === 'URGENT' ? '紧急 · ' : '' }}{{ labels[row.status] }}{{ row.overdue ? ' · 逾期' : '' }}
                  </ElTag>
                  <span v-if="task" class="mz-fact-label">
                    <HugeiconsIcon :icon="UserIcon" :size="15" aria-hidden="true" />
                    {{ row.login ?? (s.platform ? '平台队列' : '待改派') }}
                  </span>
                  <span v-else>{{ eventLabel(row.event) }}</span>
                </div>
              </template>
              <span class="mz-fact-label">
                <HugeiconsIcon :icon="Clock01Icon" :size="15" aria-hidden="true" />
                {{ time(audit ? row.happenedAt : task ? row.dueAt : row.createdAt) }}
              </span>
            </div>
          </template>
        </ElTableColumn>
        <template v-else-if="audit">
          <ElTableColumn label="操作时间" min-width="170"
            ><template #default="{ row }">{{ time(row.happenedAt) }}</template></ElTableColumn
          >
          <ElTableColumn prop="login" label="操作账号" min-width="120" />
          <ElTableColumn prop="action" label="动作" min-width="230" show-overflow-tooltip />
          <ElTableColumn prop="reason" label="原因" min-width="160" show-overflow-tooltip />
          <ElTableColumn label="结果" width="95"
            ><template #default="{ row }"
              ><ElTag :type="row.outcome === 'SUCCESS' ? 'success' : 'danger'">{{
                labels[row.outcome]
              }}</ElTag></template
            ></ElTableColumn
          >
        </template>
        <template v-else>
          <ElTableColumn label="事项" min-width="220"
            ><template #default="{ row }">
              <div class="entry-line">
                <ElTag v-if="!task && !row.readAt" size="small">未读</ElTag>
                <ElTag v-if="row.priority === 'URGENT'" type="danger" size="small">紧急</ElTag>
                <strong>{{ row.title }}</strong>
              </div>
            </template></ElTableColumn
          >
          <ElTableColumn v-if="!task" label="消息类型" width="120"
            ><template #default="{ row }">{{ eventLabel(row.event) }}</template></ElTableColumn
          >
          <ElTableColumn v-if="task" label="负责人" min-width="115"
            ><template #default="{ row }">{{
              row.login ?? (s.platform ? '平台队列' : '待改派')
            }}</template></ElTableColumn
          >
          <ElTableColumn :label="task ? '截止时间' : '收到时间'" min-width="180"
            ><template #default="{ row }">{{
              time(task ? row.dueAt : row.createdAt)
            }}</template></ElTableColumn
          >
          <ElTableColumn label="当前状态" width="145"
            ><template #default="{ row }"
              ><ElTag :type="row.overdue ? 'danger' : row.status === 'OPEN' ? 'primary' : 'info'"
                >{{ labels[row.status] }}{{ row.overdue ? ' · 逾期' : '' }}</ElTag
              ></template
            ></ElTableColumn
          >
        </template>
        <ElTableColumn width="84" label="操作" fixed="right"
          ><template #default="{ row }"
            ><ElButton :icon="actionIcon.view" link type="primary" :disabled="loading" @click="inspect(row as Entry)"
              >详情</ElButton
            ></template
          ></ElTableColumn
        >
        <template #empty
          ><ElEmpty
            image="/brand/inbox-empty.webp"
            :image-size="150"
            :description="loading ? '正在加载' : error ? '未能加载，请重试' : '暂无符合条件的记录'"
        /></template>
      </ElTable>
      <div class="pages mz-action-group">
        <ElButton :icon="actionIcon.prev" :disabled="loading || !history.length" @click="back">上一页</ElButton
        ><span>第 {{ history.length + 1 }} 页</span
        ><ElButton :icon="actionIcon.next" :disabled="loading || !next" @click="forward">下一页</ElButton>
      </div>
    </ElCard>
  </section>
  <MzDrawer
    v-model="drawer"
    :title="audit ? '审计详情' : '事项详情'"
    size="min(530px,96vw)"
    destroy-on-close
  >
    <div v-if="detail" class="mz-detail-stack">
      <section class="mz-detail-block">
        <h3 class="mz-section-title">
          <HugeiconsIcon :icon="audit ? Audit01Icon : Task01Icon" :size="18" aria-hidden="true" />
          {{ audit ? '操作信息' : '事项信息' }}
        </h3>
        <ElDescriptions :column="1" border class="mz-facts event-detail" label-width="96px">
          <template v-if="audit">
            <ElDescriptionsItem label="操作账号">{{ detail.login }}</ElDescriptionsItem>
            <ElDescriptionsItem label="动作">{{ detail.action }}</ElDescriptionsItem>
            <ElDescriptionsItem label="结果">
              <ElTag :type="detail.outcome === 'SUCCESS' ? 'success' : 'danger'">{{ labels[detail.outcome] }}</ElTag>
            </ElDescriptionsItem>
            <ElDescriptionsItem label="对象">{{ detail.subject ?? '—' }}</ElDescriptionsItem>
            <ElDescriptionsItem label="原因">{{ detail.reason ?? '—' }}</ElDescriptionsItem>
            <ElDescriptionsItem label="时间">{{ time(detail.happenedAt) }}</ElDescriptionsItem>
            <ElDescriptionsItem label="追踪编号">{{ detail.requestId }}</ElDescriptionsItem>
          </template>
          <template v-else>
            <ElDescriptionsItem label="事项">{{ detail.title }}</ElDescriptionsItem>
            <ElDescriptionsItem label="状态">
              <ElTag :type="detail.overdue ? 'danger' : detail.status === 'OPEN' ? 'primary' : 'info'">
                {{ labels[detail.status] }}{{ detail.overdue ? ' · 已逾期' : '' }}
              </ElTag>
            </ElDescriptionsItem>
            <ElDescriptionsItem label="截止时间">{{ time(detail.dueAt) }}</ElDescriptionsItem>
            <ElDescriptionsItem label="负责人">{{ detail.login ?? '队列' }}</ElDescriptionsItem>
            <ElDescriptionsItem v-if="labels[detail.role]" label="角色">{{ labels[detail.role] }}</ElDescriptionsItem>
            <ElDescriptionsItem v-if="detail.pen" label="栏位">{{ detail.pen }}</ElDescriptionsItem>
            <ElDescriptionsItem label="轮次">{{ detail.round }}</ElDescriptionsItem>
            <ElDescriptionsItem label="业务编号">{{
              detail.kind === 'DUTY' ? detail.workId : detail.sourceId
            }}</ElDescriptionsItem>
            <ElDescriptionsItem v-if="detail.resolution" label="处理结果">{{
              labels[detail.resolution] ?? detail.resolution
            }}</ElDescriptionsItem>
          </template>
        </ElDescriptions>
      </section>
      <ElAlert v-if="!audit && stepError" title="流转历史暂不可用，请重新打开待办" type="warning" :closable="false"/>
      <section v-if="!audit && steps.length" class="mz-detail-block">
        <h3 class="mz-section-title">
          <HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />
          流转历史
        </h3>
        <ElTimeline class="event-history">
          <ElTimelineItem v-for="step in steps" :key="step.seq" :timestamp="time(step.happenedAt)" placement="top">
            <div class="step-heading">
              <strong>第 {{ step.round }} 轮</strong>
              <ElTag size="small" effect="plain">{{ labels[step.status] || step.status }}</ElTag>
              {{ step.login || '队列' }}
            </div>
            <p>截止时间 <time>{{ time(step.dueAt || '') }}</time></p>
          </ElTimelineItem>
        </ElTimeline>
      </section>
      <div v-if="!audit && s.manager && !personal && task && detail.status==='OPEN'" class="mz-action-group">
        <ElButton :icon="actionIcon.report" v-if="detail.kind==='INCIDENT'" @click="edit('催办')">催办待接诊上报</ElButton>
        <ElButton :icon="actionIcon.review" v-if="detail.kind==='CASE'" @click="edit('请求复查')">请求复查</ElButton>
        <ElButton :icon="actionIcon.transfer" v-if="detail.login && ['DUTY','CASE'].includes(detail.kind)" @click="edit('发起交接')">发起交接</ElButton>
      </div>
      <template v-if="audit">
        <article v-for="(change, i) in changes" :key="i" class="mz-detail-block">
          <h3 class="mz-section-title">
            <HugeiconsIcon :icon="Exchange01Icon" :size="18" aria-hidden="true" />
            {{ auditEntities[change.entity] ?? change.entity }}
          </h3>
          <ElTable
            :data="
              Array.from(
                new Set([...Object.keys(change.before ?? {}), ...Object.keys(change.after ?? {})]),
              ).map((k) => ({
                field: auditFields[k] ?? k,
                before: change.before?.[k] ?? '—',
                after: change.after?.[k] ?? '—',
              }))
            "
          >
            <ElTableColumn label="字段" prop="field" /><ElTableColumn
              label="变更前"
              prop="before"
            /><ElTableColumn label="变更后" prop="after" />
          </ElTable>
        </article>
      </template>
      <div
        v-else-if="
          ['OPEN', 'UNASSIGNED'].includes(detail.status) ||
          [
            'INFO',
            'INCIDENT',
            'CONSULT',
            'CASE',
            'EXECUTION',
            'PREVENTION',
            'STOCK_REVIEW',
            'HEALTH_SIGNAL',
            'RX_EXECUTION',
            'RX_REVIEW',
          ].includes(detail.kind)
        "
        class="mz-action-group"
      >
        <ElButton :icon="actionIcon.invite" v-if="detail.kind === 'INVITATION'" type="primary" @click="emit('invite')"
          >处理邀请</ElButton
        >
        <ElButton :icon="actionIcon.book"
          v-else-if="detail.kind === 'CATALOG_REVIEW'"
          type="primary"
          @click="openBusiness('catalogReviews', detail.sourceId)"
          >查看目录复核</ElButton
        >
        <ElButton :icon="actionIcon.book"
          v-else-if="detail.kind === 'DOCUMENT_REVIEW'"
          type="primary"
          @click="openBusiness('reviews', detail.sourceId)"
          >查看专业复核</ElButton
        >
        <ElButton :icon="actionIcon.warning" v-else-if="detail.kind === 'HEALTH_SIGNAL'" type="primary"
          @click="openBusiness('dashboard', detail.sourceId)">核对健康预警</ElButton>
        <ElButton :icon="actionIcon.tracking"
          v-else-if="detail.kind === 'STOCK_REVIEW'"
          type="primary"
          @click="openBusiness('stock-reviews', detail.sourceId)"
          >查看历史核查</ElButton
        >
        <ElButton :icon="actionIcon.plan"
          v-else-if="detail.kind === 'PREVENTION'"
          type="primary"
          @click="openBusiness('prevention', detail.sourceId)"
          >查看防疫任务</ElButton
        ><ElButton :icon="actionIcon.prescription"
          v-else-if="['RX_EXECUTION', 'RX_REVIEW'].includes(detail.kind)"
          type="primary"
          @click="openBusiness('prescriptions', detail.sourceId)"
          >查看处方</ElButton
        >
        <ElButton :icon="actionIcon.task"
          v-else-if="detail.kind === 'EXECUTION'"
          type="primary"
          @click="openBusiness('care', detail.sourceId)"
          >查看处置任务</ElButton
        >
        <ElButton :icon="actionIcon.assign"
          v-else-if="detail.kind === 'CASE' && detail.status === 'UNASSIGNED' && s.manager"
          type="primary"
          @click="edit('改派')"
          >改派责任兽医</ElButton
        >
        <ElButton :icon="actionIcon.caseFile"
          v-else-if="['CONSULT', 'CASE'].includes(detail.kind)"
          type="primary"
          @click="openBusiness('casebook', detail.sourceId)"
          >查看病例</ElButton
        >
        <ElButton :icon="actionIcon.view"
          v-else-if="['INSPECTION', 'INCIDENT', 'INFO'].includes(detail.kind)"
          type="primary"
          @click="
            openBusiness(detail.kind === 'INSPECTION' ? 'inspection' : 'incidents', detail.sourceId)
          "
          >查看业务详情</ElButton
        >
        <ElButton :icon="actionIcon.transfer"
          v-else-if="detail.kind !== 'DUTY'"
          type="primary"
          @click="emit('source', detail.sourceId)"
          >查看管理交接</ElButton
        >
        <template v-else>
          <ElButton :icon="actionIcon.check" v-if="s.me?.user.login === detail.login" type="primary" @click="edit('办结')"
            >办结</ElButton
          >
          <template v-if="s.manager"
            ><ElButton :icon="actionIcon.assign" type="primary" @click="edit('改派')">改派</ElButton
            ><ElButton :icon="actionIcon.remove" @click="edit('取消任务')">取消任务</ElButton></template
          >
        </template>
      </div>
    </div>
  </MzDrawer>
  <MzDialog
    v-model="formOpen"
    :title="command"
    width="min(92vw,490px)"
    :close-on-click-modal="false"
    :show-close="!saving"
    :close-on-press-escape="!saving"
  >
    <ElForm class="assignment-form" label-position="top" @submit.prevent="submit">
      <template v-if="command === '分派任务'">
        <ElFormItem label="任务名称"><ElInput v-model.trim="form.title" maxlength="100" /></ElFormItem>
        <ElFormItem label="紧急程度"
          ><ElSegmented
            v-model="form.priority"
            :options="[
              { label: '普通', value: 'NORMAL', icon: Clock01Icon },
              { label: '紧急', value: 'URGENT', icon: Alert02Icon },
            ]">
            <template #default="{ item }">
              <span class="mz-option-label"><HugeiconsIcon :icon="item.icon" :size="16" aria-hidden="true" />{{ item.label }}</span>
            </template>
          </ElSegmented></ElFormItem>
        <ElFormItem label="截止时间"
          ><ElDatePicker v-model="form.dueAt" type="datetime" placeholder="选择未来时间"
        /></ElFormItem>
      </template>
      <ElAlert
        v-if="['改派','发起交接'].includes(command) && detail?.kind === 'CASE'"
        type="warning"
        :closable="false"
        title="接任兽医须覆盖全部关联栏位。交接将撤销原会诊、停用草稿并暂停执行，接任人需重新确认并制定方案。原截止时间保留。"
      />
      <ElAlert v-if="command==='发起交接'" type="info" :closable="false" title="接收后才切换责任人，24 小时内有效。接收人可见交接原因，请勿填写病例正文。"/>
      <ElAlert v-if="command==='催办'||command==='请求复查'" type="info" :closable="false" title="每个待办轮次仅提醒一次，不更改负责人或期限。原因仅供审计。"/>
      <ElFormItem v-if="assigning" label="负责人 · 角色 · 栏位">
        <ElSelect
          v-model="form.selected"
          filterable
          placeholder="选择有效责任区内的成员"
          no-data-text="暂无符合要求的成员，请检查成员与分工"
        >
          <ElOption
            v-for="(c, i) in candidates"
            :key="i"
            :value="i"
            :label="[c.login, labels[c.role], c.code, c.pen].join(' · ')"
          /> </ElSelect
      ></ElFormItem>
      <ElFormItem v-if="command !== '分派任务'" :label="command === '办结' ? '办理结果' : '操作原因'"
        ><ElInput type="textarea" maxlength="240" v-model.trim="form.reason"
      /></ElFormItem>
      <ElAlert v-if="formError" type="error" :title="formError" :closable="false" />
    </ElForm>
    <template #footer
      ><ElButton :icon="actionIcon.cancel" :disabled="saving" @click="formOpen = false">取消</ElButton
      ><ElButton :icon="actionIcon.check" type="primary" :loading="saving" @click="submit">确认</ElButton></template
    >
  </MzDialog>
</template>
<style scoped>
article :deep(.cell) {
  overflow-wrap: anywhere;
  word-break: break-all;
}
.event-history {
  margin: 0;
  padding-left: 6px;
}
.step-heading,
.event-history p {
  display: flex;
  gap: var(--mz-action-gap);
  flex-wrap: wrap;
  align-items: center;
  overflow-wrap: anywhere;
}
.event-history p { margin: 6px 0 0; }
.entry-summary {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 6px;
  color: var(--mz-muted);
  font-variant-numeric: tabular-nums;
  word-break: normal;
  overflow-wrap: anywhere;
}
.entry-summary strong, .entry-line strong { color: var(--mz-heading); font-weight: 600; }
.entry-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 8px;
}
.entry-line strong { flex: 1 1 10em; }
.entry-line .mz-fact-label { min-width: 0; }
.assignment-form :deep(.el-date-editor) { width: 100%; }
.assignment-form > .el-alert { margin-bottom: var(--mz-block-gap); }
.filters { justify-content: flex-start; }
.filters:not(:first-child) { margin-top: var(--mz-block-gap); }
.filters :is(.el-input, .el-select):not(.el-date-editor) { width: min(172px, 100%); }
.filters :deep(.el-date-editor) { max-width: 100%; }
.pages { justify-content: flex-end; margin-top: var(--mz-block-gap); }
.event-history p {
  color: var(--mz-muted);
  font-size: 14px;
  line-height: 1.6;
}
@media (min-width: 761px) {
  .filters.audit-filters :is(.el-input, .el-select):not(.el-date-editor) { flex: 1 1 135px; }
}
@media (max-width: 760px) {
  .assignment-form .el-segmented { min-height: 44px; }
  .audit-filters { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .audit-filters :deep(.el-date-editor),
  .audit-filters .mz-action-group { grid-column: 1 / -1; }
  .filters :is(.el-input, .el-select):not(.el-date-editor),
  .filters :deep(.el-date-editor) { width: 100%; }
  .pages { justify-content: center; }
}
</style>
