<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ClipboardListIcon, CheckListIcon, HistoryIcon, FileValidationIcon, AlertCircleIcon, AttachmentIcon, Clock01Icon, StethoscopeIcon, Calendar01Icon, Progress01Icon, CheckmarkCircle01Icon, CancelCircleIcon, GridViewIcon } from '@hugeicons/core-free-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElTable,
  ElTableColumn,
  ElSelect,
  ElOption,
  ElSegmented,
  ElSwitch,
  ElTag,
  ElTimeline,
  ElTimelineItem,
  ElEmpty,
  ElSkeleton,
  ElDescriptions,
  ElDescriptionsItem,
  ElImage,
  ElInput,
  ElMessage,
} from 'element-plus'
import TriageDialog from '@/features/health/components/TriageDialog.vue'
import FieldEditor from '@/features/health/components/FieldEditor.vue'
import { useSession } from '@/stores/session'
import { useRowFeedback, type RowChange } from '@/shared/utils/row-feedback'
import { fieldOptions } from './field-options'
import { options } from '@/shared/constants/work-status'
import { time, err } from '@/shared/utils/format'
import { type FieldRow, type Candidate, type Position } from '@/features/health/model'
const s = useSession()
const feedback = useRowFeedback()
const phases: Record<string, string> = {
  ACTIVE: '执行中',
  PAUSED: '已暂停',
  CLOSED: '已结案',
  REVIEW: '待复查',
  READY: '待结案',
}
const props = defineProps<{ triage: boolean; incidents: boolean; target: string }>()
const emit = defineEmits<{ changed: []; open: [page: string, id: string] }>()
const tabs = computed(() =>
  props.incidents
    ? [
        { label: '异常列表', value: 'incidents', icon: AlertCircleIcon },
        ...(s.manager ? [{ label: '兽医值班', value: 'vet-shifts', icon: StethoscopeIcon }] : []),
      ]
    : [
        { label: '巡检任务', value: 'inspection-tasks', icon: CheckListIcon },
        { label: '巡检记录', value: 'inspection-records', icon: HistoryIcon },
        ...(s.manager ? [{ label: '巡检计划', value: 'inspection-plans', icon: Calendar01Icon }] : []),
      ],
)
const tab = ref(tabs.value[0]!.value)
const tasks = computed(() => tab.value === 'inspection-tasks'),
  plans = computed(() => tab.value === 'inspection-plans'),
  records = computed(() => tab.value === 'inspection-records'),
  reports = computed(() => tab.value === 'incidents')
const rows = ref<FieldRow[]>([]),
  positions = ref<Position[]>([]),
  candidates = ref<Candidate[]>([])
const loading = ref(false),
  error = ref(''),
  query = ref('')
const stage = ref('处理中')
const stages = [
  { label: '处理中', icon: Progress01Icon },
  { label: '待接诊', icon: Clock01Icon },
  { label: '待补充', icon: AttachmentIcon },
  { label: '待复核', icon: FileValidationIcon },
  { label: '已分流', icon: CheckmarkCircle01Icon },
  { label: '已撤销', icon: CancelCircleIcon },
  { label: '全部', icon: GridViewIcon },
].map(item => ({ ...item, value: item.label }))
const today = ref(props.target.startsWith('today|'))
function matches(r: FieldRow) {
  if (tasks.value && today.value) {
    const [, zone, date] = props.target.split('|')
    if (!zone || !date) return false
    const fmt = new Intl.DateTimeFormat('zh-CN', { timeZone: zone })
    return fmt.format(new Date(r.dueAt)) === fmt.format(new Date(date)) && r.status !== 'CANCELLED'
  }
  if (!props.triage) return true
  const active = ['WAITING', 'NEEDS_INFO', 'REVIEW', 'IN_TRIAGE'].includes(r.status)
  return (
    r.canTriage &&
    (stage.value === '全部' ||
      (stage.value === '处理中'
        ? active
        : stage.value === '已分流'
          ? !active && r.status !== 'WITHDRAWN'
          : options[r.status] === stage.value))
  )
}
const visibleRows = computed(() =>
  rows.value.filter(
    (r) =>
      matches(r) &&
      (!query.value ||
        [r.name, r.batch, r.house, r.pen, r.login, r.reporter, r.vet, r.id]
          .join(' ')
          .toLowerCase()
          .includes(query.value.toLowerCase())),
  ),
)
const editor = ref<InstanceType<typeof FieldEditor>>()
const drawer = ref(false),
  detail = ref<FieldRow>()
const images = ref<string[]>([])
const checklist = computed(() => {
  const row = detail.value
  if (!row?.checklist) return []
  const answers: string[] = row.answers ? JSON.parse(row.answers) : []
  return (JSON.parse(row.checklist) as string[]).map((item, i) => ({
    item,
    result: options[answers[i] ?? ''] || '—',
  }))
})
const corrections = computed(() => records.value && detail.value?.corrections ? JSON.parse(detail.value.corrections) : [])
const incidentsForRecord = computed(() => records.value && detail.value?.incidents ? JSON.parse(detail.value.incidents) : [])
const create = computed(() =>
  reports.value ? '临时上报' : plans.value ? '新建计划' : tab.value === 'vet-shifts' ? '安排值班' : '',
)
function release() {
  images.value.forEach((url) => URL.revokeObjectURL(url))
  images.value = []
}
let generation = 0
onUnmounted(() => {
  generation++
  release()
})
async function load(target = '', savedId?: string, change: RowChange = 'updated') {
  const start = ++generation
  feedback.clear()
  loading.value = true
  error.value = ''
  rows.value = []
  query.value = ''
  try {
    const list = await s.api<FieldRow[]>(s.base + '/' + tab.value)
    if (start !== generation) return
    rows.value = list
    if (savedId && list.some(item => item.id === savedId)) feedback.mark(change, [savedId])
    if (target === 'new-incident' && reports.value) await edit('临时上报')
    else if (target && !target.startsWith('today|')) {
      const hit = list.find((x) => x.id === target)
      if (!hit) throw new Error('该事项已移交或无权访问，请刷新待办')
      await inspect(hit)
    }
  } catch (e) {
    if (start === generation) error.value = err(e)
  } finally {
    if (start === generation) loading.value = false
  }
}
watch(tab, () => load())
onMounted(() => load(props.target))
function actions(r: FieldRow) {
  const mine = r.login === s.me?.user.login
  const out: string[] = []
  if (tasks.value) {
    if (mine && r.status === 'PENDING') out.push('开始巡检')
    if (mine && r.status === 'STARTED') out.push('填写巡检')
    if (s.manager && ['PENDING', 'MOVED'].includes(r.status)) out.push('重新分派', '撤销任务')
    if (s.manager && r.status === 'STARTED' && r.workStatus === 'UNASSIGNED') out.push('重新分派')
  } else if (plans.value && r.status !== 'FINISHED')
    out.push('调整计划', r.status === 'ACTIVE' ? '暂停计划' : '恢复计划')
  else if (records.value && mine) out.push('追加更正')
  else if (reports.value) {
    if (s.manager && ['WAITING', 'UNASSIGNED'].includes(r.status)) out.push('分派兽医')
    if (s.manager && r.status === 'NEEDS_INFO') out.push('改派补充')
    if (r.canTriage) {
      if (r.status === 'WAITING') out.push('接诊')
      if (r.status === 'IN_TRIAGE') out.push('新建病例', '关联病例', '退回补充', '判定重复', '关闭异常')
      if (r.status === 'REVIEW') out.push('重新接诊', '维持关闭')
      if (r.vet && ['WAITING', 'IN_TRIAGE', 'REVIEW', 'NEEDS_INFO'].includes(r.status)) out.push('转交')
    }
    if (r.mine && r.status === 'CLOSED') out.push('申请复核')
    if (
      r.canRespond ||
      (['WAITING', 'IN_TRIAGE', 'UNASSIGNED'].includes(r.status) &&
        (r.mine || r.vet === s.me?.user.login))
    )
      out.push('补充材料')
    if (r.canWithdraw) out.push('撤销上报')
  } else if (tab.value === 'vet-shifts' && r.status === 'ACTIVE') out.push('取消值班')
  return out
}
function state(r: FieldRow) {
  if (r.workStatus === 'UNASSIGNED' && r.status !== 'MOVED') return '待改派'
  if (tab.value === 'vet-shifts' && r.status === 'ACTIVE')
    return new Date(r.endsAt).getTime() <= Date.now()
      ? '已结束'
      : new Date(r.startsAt).getTime() > Date.now()
        ? '未开始'
        : '值班中'
  return options[r.outcome || r.status] ?? '—'
}
function stateTone(row: FieldRow) {
  return ['UNASSIGNED', 'MOVED', 'ABNORMAL'].includes(row.outcome || row.status) ? 'warning' : 'primary'
}
function rowTime(row: FieldRow) {
  return plans.value && row.status === 'FINISHED' ? '—' :
    time(row.occurredAt || row.observedAt || row.dueAt || row.nextAt || row.startsAt)
}
const dialog = ref<InstanceType<typeof TriageDialog>>()
const commands: Record<string, string> = {
  撤销上报: 'withdraw',
  接诊: 'claim',
  新建病例: 'open-case',
  关联病例: 'open-case',
  退回补充: 'request-info',
  判定重复: 'link',
  关闭异常: 'close',
  维持关闭: 'close',
  重新接诊: 'reopen',
  转交: 'transfer',
  申请复核: 'request-review',
  改派补充: 'info-reassign',
}
async function edit(action: string, row?: FieldRow) {
  const start = generation
  const fromDrawer = drawer.value
  loading.value = true
  try {
    const options = await fieldOptions(s, action)
    if (start !== generation) return
    positions.value = options.positions
    candidates.value = options.candidates
    // The editors validate drafts and plan assignments synchronously in show().
    await nextTick()
    if (start !== generation || (fromDrawer && (!drawer.value || detail.value !== row))) return
    const command = commands[action]
    if (row && command) await dialog.value?.show(row, action, command)
    else {
      drawer.value = false
      editor.value?.show(action, row)
    }
  } catch (e) {
    if (start === generation) ElMessage.error(err(e))
  } finally {
    if (start === generation) loading.value = false
  }
}
async function inspect(r: FieldRow) {
  const start = generation
  try {
    const fresh = reports.value ? await s.api<FieldRow>(s.base + '/incidents/' + r.id) : r
    if (start !== generation) return
    release()
    detail.value = fresh
    drawer.value = true
  } catch (e) {
    error.value = err(e)
    rows.value = []
  }
}
async function photos() {
  const current = detail.value
  try {
    const blobs = await Promise.all(
      (current?.files ?? []).map((f) => s.api<Blob>(s.base + '/files/' + f.id + '/content')),
    )
    if (drawer.value && current === detail.value) {
      release()
      images.value = blobs.map((b) => URL.createObjectURL(b))
    }
  } catch (e) {
    ElMessage.error(err(e))
  }
}
function saved(id?: string, change?: RowChange) {
  drawer.value = false
  emit('changed')
  load('', id, change)
}
const focus = useCompactTable()
</script>
<template>
  <div class="field mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img :src="triage ? '/icons/triage.svg' : incidents ? '/icons/incident.svg' : '/icons/inspection.svg'" alt="" />
          {{ triage ? '接诊队列' : incidents ? '异常上报' : '健康巡检' }}
        </h1>
        <p>{{ s.farm?.name }} · {{ s.manager ? '全场' : '我的责任区' }}</p>
      </div>
      <div class="mz-action-group">
        <ElButton :icon="actionIcon.enter" v-if="triage" @click="stage = '待接诊'">待接诊 · {{ rows.filter((r) => r.canTriage && r.status === 'WAITING').length }}</ElButton>
        <ElButton :icon="actionIcon.report" v-else-if="incidents" type="primary" :disabled="loading" @click="edit('临时上报')">临时上报</ElButton>
        <ElButton :icon="actionIcon.report" v-else-if="!s.manager" @click="emit('open', 'incidents', '')">前往异常上报</ElButton>
      </div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <div class="toolbar mz-list-toolbar">
        <ElSelect v-if="triage && focus" v-model="stage" aria-label="接诊状态"
          ><ElOption v-for="item in stages" :key="item.value" :value="item.value" :label="item.label"
        /></ElSelect>
        <ElSegmented
          v-else-if="triage"
          v-model="stage"
          :options="stages"
          style="max-width: 100%; overflow: auto"
        >
          <template #default="{ item }">
            <span class="mz-option-label"><HugeiconsIcon :icon="item.icon" :size="16" aria-hidden="true" />{{ item.label }}</span>
          </template>
        </ElSegmented>
        <ElSegmented v-else-if="tabs.length > 1" v-model="tab" :options="tabs" :disabled="loading">
          <template #default="{ item }">
            <span class="mz-option-label"><HugeiconsIcon :icon="item.icon" :size="16" aria-hidden="true" />{{ item.label }}</span>
          </template>
        </ElSegmented>
        <h2 v-else class="mz-section-title">
          <HugeiconsIcon :icon="AlertCircleIcon" :size="18" aria-hidden="true" />异常列表
        </h2>
        <ElSwitch
          v-if="tasks && target.startsWith('today|')"
          v-model="today"
          active-text="今日到期"
        />
        <div class="mz-action-group">
          <ElInput
            v-model.trim="query"
            aria-label="搜索批次、人员或编号"
            placeholder="搜索批次、人员或编号"
            clearable
            class="field-search"
          />
          <ElButton :icon="actionIcon.refresh" @click="load()" :loading="loading">刷新</ElButton>
          <ElButton :icon="actionIcon.byLabel(create)" v-if="create && !reports" type="primary" @click="edit(create)" :disabled="loading">{{
            create
          }}</ElButton>
        </div>
      </div>
      <ElAlert v-if="error" type="error" :closable="false" :title="error" />
      <ElTable :key="tab + focus" :data="visibleRows" row-key="id" :row-class-name="feedback.rowClass" :aria-busy="loading">
        <ElTableColumn
          :label="reports ? '异常编号' : tab === 'vet-shifts' ? '兽医' : '巡检项目'"
          min-width="165"
        >
          <template #default="{ row }">
            <div class="field-line">
              <ElTag v-if="row.priority === 'HIGH'" type="danger" size="small">紧急</ElTag>
              <strong>{{ reports ? row.id.slice(0, 8).toUpperCase() : row.name || row.login }}</strong>
              <ElTag v-if="row.planRevision" size="small" type="info">第 {{ row.planRevision }} 版</ElTag>
            </div>
            <p v-if="row.batch" class="field-line">
              <span>{{ row.house }} / {{ row.pen }}</span>
              <span class="field-batch">{{ row.batch }}</span>
            </p>
            <p v-if="triage && ['WAITING', 'IN_TRIAGE', 'NEEDS_INFO', 'REVIEW'].includes(row.status)" class="mz-fact-label">
              <HugeiconsIcon :icon="Clock01Icon" :size="15" aria-hidden="true" />截止 {{ time(row.dueAt) }}
            </p>
            <p v-if="focus" class="field-line">
              <ElTag size="small" :type="stateTone(row as FieldRow)">{{ state(row as FieldRow) }}</ElTag>
              <span>{{ rowTime(row as FieldRow) }}</span>
            </p>
          </template></ElTableColumn
        >
        <template v-if="!focus">
          <ElTableColumn v-if="reports" label="上报人 / 兽医" min-width="150"
            ><template #default="{ row }"
              >{{ row.reporter }} /
              {{ row.status === 'WITHDRAWN' ? '已撤销' : row.vet ?? (row.status === 'WAITING' ? '值班队列' : '待分派') }}</template
            ></ElTableColumn
          >
          <ElTableColumn v-else-if="tab !== 'vet-shifts'" prop="login" label="执行人" min-width="108" />
          <ElTableColumn
            :label="
              reports
                ? '发现时间'
                : plans
                  ? '下次派单'
                  : tasks
                    ? '截止时间'
                    : records
                      ? '观察时间'
                      : '值班时段'
            "
            min-width="175"
            ><template #default="{ row }">
              {{ rowTime(row as FieldRow) }}
              <p v-if="row.endsAt">至 {{ time(row.endsAt) }}</p>
              <ElTag
                v-if="
                  tasks &&
                  row.workStatus !== 'DONE' &&
                  row.workStatus !== 'CANCELLED' &&
                  Date.parse(row.dueAt) < Date.now()
                "
                type="danger"
                size="small"
                >已逾期</ElTag
              >
            </template></ElTableColumn
          >
          <ElTableColumn label="状态" width="152"
            ><template #default="{ row }"
              ><ElTag :type="stateTone(row as FieldRow)">{{ state(row as FieldRow) }}</ElTag></template
            ></ElTableColumn
          >
        </template>
        <ElTableColumn label="操作" :width="focus ? 84 : 226" fixed="right"
          ><template #default="{ row }">
            <ElButton :icon="actionIcon.view" link type="primary" :disabled="loading" @click="inspect(row as FieldRow)">查看</ElButton>
            <template v-if="!focus"
              ><ElButton :icon="actionIcon.byLabel(a)"
                v-for="a in actions(row as FieldRow).slice(0, 1)"
                :key="a"
                type="primary"
                link
                :disabled="loading"
                @click="edit(a, row as FieldRow)"
                >{{ a }}</ElButton
              ></template
            >
          </template></ElTableColumn
        >
        <template #empty>
          <ElSkeleton v-if="loading" class="mz-table-skeleton" :count="3" :rows="3" role="status" aria-label="正在加载记录" />
          <ElEmpty v-else
            :image="incidents ? '/icons/incident.svg' : '/icons/inspection.svg'"
            :image-size="85"
            :description="error ? '请刷新重试' : '暂无符合条件的记录'"
        /></template>
      </ElTable>
    </ElCard>
  </div>
  <MzDrawer v-model="drawer" size="min(94vw,560px)" title="业务详情" destroy-on-close @closed="release">
    <div v-if="detail" class="mz-detail-stack">
      <section class="mz-detail-block">
        <h2 class="mz-section-title"><HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />{{ reports ? '异常上报' : records ? '巡检记录' : tasks ? '巡检任务' : plans ? '巡检计划' : '兽医值班' }}</h2>
        <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
          <ElDescriptionsItem label="编号">{{ detail.id }}</ElDescriptionsItem>
          <ElDescriptionsItem label="状态"><ElTag>{{ state(detail) }}</ElTag></ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.batch" label="舍栏">{{ detail.house }} / {{ detail.pen }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.batch" label="批次">{{ detail.batch }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.login" label="人员">{{ detail.login }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.name" label="计划">{{ detail.name }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.planRevision" label="计划版本">第 {{ detail.planRevision }} 版</ElDescriptionsItem>
          <ElDescriptionsItem v-if="plans && detail.seriesId" label="计划编号">{{ detail.seriesId }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="plans && detail.revisionReason" label="调整时间">{{ time(detail.revisedAt || '') }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="plans && detail.revisionReason" label="调整原因">{{ detail.revisionReason }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.slotStart" label="派单时间">{{ time(detail.slotStart) }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.dueAt" label="截止时间">{{ time(detail.dueAt) }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="plans" label="周期">{{ detail.cadenceDays ? '每 ' + detail.cadenceDays + ' 天' : '一次性' }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="plans" label="时限">{{ detail.deadlineMinutes }} 分钟</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.startsAt" label="值班时段">{{ time(detail.startsAt) }} 至 {{ time(detail.endsAt) }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="records && detail.stock != null" label="观察时存栏">{{ detail.stock }} 头</ElDescriptionsItem>
          <ElDescriptionsItem v-if="s.manager && detail.stockEventId" label="存栏依据">
            <span class="stock-reference">流水 {{ detail.stockEventId }}</span>
          </ElDescriptionsItem>
          <template v-if="records">
            <ElDescriptionsItem label="观察时间">{{ time(detail.observedAt) }}</ElDescriptionsItem>
            <ElDescriptionsItem label="观察数量">{{ detail.observedCount }} 头</ElDescriptionsItem>
            <ElDescriptionsItem label="观察备注">{{ detail.notes || '无备注' }}</ElDescriptionsItem>
          </template>
          <template v-if="reports">
            <ElDescriptionsItem label="发现时间">{{ time(detail.occurredAt) }}</ElDescriptionsItem>
            <ElDescriptionsItem label="上报人">{{ detail.reporter }}</ElDescriptionsItem>
            <ElDescriptionsItem label="受影响数量">{{ detail.countUnknown ? '待核实' : detail.affectedCount + ' 头' }}</ElDescriptionsItem>
            <ElDescriptionsItem label="事发存栏">{{ detail.stock }} 头</ElDescriptionsItem>
            <ElDescriptionsItem v-if="detail.attachmentPending" label="附件">待补交</ElDescriptionsItem>
          </template>
        </ElDescriptions>
      </section>
      <section v-if="checklist.length" class="mz-detail-block">
        <h2 class="mz-section-title"><HugeiconsIcon :icon="CheckListIcon" :size="18" aria-hidden="true" />检查项</h2>
        <ElTable :data="checklist">
          <ElTableColumn type="index" width="48" label="#" />
          <ElTableColumn prop="item" label="检查内容" />
          <ElTableColumn v-if="detail.answers" prop="result" label="观察结果" width="110" />
        </ElTable>
      </section>
      <section v-if="corrections.length" class="mz-detail-block">
        <h2 class="mz-section-title"><HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />更正历史</h2>
        <ElTimeline>
          <ElTimelineItem v-for="(c, i) in corrections" :key="i" :timestamp="time(c.at)" placement="top">
            <strong>{{ c.reason }}</strong>
            <p>{{ c.changes }}</p>
          </ElTimelineItem>
        </ElTimeline>
      </section>
      <section v-if="incidentsForRecord.length" class="mz-detail-block">
        <h2 class="mz-section-title"><HugeiconsIcon :icon="AlertCircleIcon" :size="18" aria-hidden="true" />关联异常</h2>
        <div class="mz-action-group">
          <ElButton :icon="actionIcon.caseFile" v-for="r in incidentsForRecord" :key="r.id" type="primary" plain
            @click="emit('open', 'incidents', r.id)">{{ r.id.slice(0, 8).toUpperCase() }} · {{ options[r.status] }}</ElButton>
        </div>
      </section>
      <template v-if="reports">
        <section class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="AlertCircleIcon" :size="18" aria-hidden="true" />现场情况</h2>
          <div class="mz-detail-note">
            <p>{{ detail.canRead ? detail.description : '仅显示协调摘要' }}</p>
            <p v-if="detail.discrepancy">{{ detail.discrepancy }}</p>
          </div>
        </section>
        <section v-if="detail.supplements?.length" class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="AttachmentIcon" :size="18" aria-hidden="true" />补充材料</h2>
          <div class="mz-record-stack">
            <div v-for="(x, i) in detail.supplements" :key="i">
              <strong>{{ x.author }}</strong> <time>{{ time(x.createdAt) }}</time>
              <p>{{ x.description }}</p>
            </div>
          </div>
        </section>
        <section class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="FileValidationIcon" :size="18" aria-hidden="true" />接诊与反馈</h2>
          <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
            <ElDescriptionsItem label="分派情况">
              {{ detail.status === 'WITHDRAWN' ? '已撤销' : detail.vet ?? (detail.status === 'WAITING' ? '值班队列' : '待分派') }}
            </ElDescriptionsItem>
            <ElDescriptionsItem v-if="detail.firstAcceptedAt" label="首次接诊">{{ time(detail.firstAcceptedAt) }}</ElDescriptionsItem>
            <template v-if="detail.caseNo">
              <ElDescriptionsItem label="关联病例">{{ detail.caseNo }}</ElDescriptionsItem>
              <ElDescriptionsItem label="病例进度">{{ phases[detail.caseProgress] || '评估中' }}</ElDescriptionsItem>
              <ElDescriptionsItem label="专业确认">{{ detail.confirmed ? '已专业确认' : '待专业确认' }}</ElDescriptionsItem>
            </template>
            <ElDescriptionsItem v-if="detail.caseSummary" label="结案反馈">{{ detail.caseSummary }}</ElDescriptionsItem>
            <ElDescriptionsItem v-if="detail.originalStatus" label="原件进度">{{ options[detail.originalStatus] }}</ElDescriptionsItem>
            <ElDescriptionsItem v-if="detail.feedback" label="兽医反馈">{{ detail.feedback }}</ElDescriptionsItem>
          </ElDescriptions>
        </section>
        <section v-if="detail.events?.length" class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />处理记录</h2>
          <ElTimeline>
            <ElTimelineItem v-for="(e, i) in detail.events" :key="i" :timestamp="time(e.happenedAt)" placement="top">
              <strong>{{ options[e.action] }}</strong>
              <p v-if="e.note">{{ e.note }}</p>
              <p v-if="e.feedback">反馈　{{ e.feedback }}</p>
            </ElTimelineItem>
          </ElTimeline>
        </section>
      </template>
      <div v-if="detail.files?.length || actions(detail).length" class="mz-action-group">
        <ElButton :icon="actionIcon.image" v-if="detail.files?.length" @click="photos"
          >查看图片（{{ detail.files.length }}）</ElButton
        >
        <ElButton :icon="actionIcon.byLabel(a)" v-for="(a, index) in actions(detail)" :key="a" :disabled="loading" :type="index === 0 ? 'primary' : 'default'" @click="edit(a, detail)">{{
          a
        }}</ElButton>
      </div>
      <div v-if="images.length" class="photos">
        <ElImage
          v-for="(url, i) in images"
          :key="url"
          :src="url"
          fit="cover"
          style="width: 100px; height: 100px"
          :preview-src-list="images"
          :initial-index="i"
          preview-teleported
        />
      </div>
    </div>
  </MzDrawer>
  <TriageDialog ref="dialog" :rows="rows" :candidates="candidates" @saved="saved" />
  <FieldEditor ref="editor" :positions="positions" :candidates="candidates" @saved="saved" />
</template>
<style scoped>
.stock-reference { overflow-wrap: anywhere; user-select: all; }
.field { min-width: 0; }
.toolbar > .el-segmented { margin-right: auto; max-width: 100%; }
.toolbar > .mz-section-title { align-self: center; }
.field-search { width: 225px; max-width: 100%; }
.photos { display: flex; align-items: center; gap: var(--mz-action-gap); flex-wrap: wrap; }
time { color: var(--mz-muted); margin-left: var(--mz-action-gap); }
.mz-detail-block p { margin: 0; white-space: pre-line; }
.field .el-table p { margin: 5px 0 0; color: var(--mz-muted); }
.field-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 3px 8px;
  word-break: normal;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
}
.field-line strong { color: var(--mz-heading); font-weight: 600; }
.field-batch { color: var(--mz-text); }
@media (max-width: 760px) {
  .toolbar > .el-segmented { overflow-x: auto; min-height: 44px; }
  .toolbar > .mz-action-group { width: 100%; }
  .field-search { flex: 1 1 160px; }
}
@media (max-width: 375px) {
  .toolbar > .el-segmented { width: 100%; }
  .toolbar :deep(.el-segmented__item) { padding-inline: 3px; }
  .toolbar .mz-option-label { gap: 3px; }
}
</style>
