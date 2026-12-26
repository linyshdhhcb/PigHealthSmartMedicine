<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import FailurePanel from '@/features/dashboard/components/FailurePanel.vue'
import HealthSignals from '@/features/dashboard/components/HealthSignals.vue'
import ReportExport from '@/features/reporting/ReportExport.vue'
import { defineAsyncComponent, computed, onMounted, ref } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import ArrowDown01Icon from '@hugeicons/core-free-icons/ArrowDown01Icon'
import ArrowRight01Icon from '@hugeicons/core-free-icons/ArrowRight01Icon'
import {
  ElSegmented,
  ElAlert,
  ElButton,
  ElCard,
  ElDatePicker,
  ElEmpty,
  ElOption,
  ElPagination,
  ElSelect,
  ElTag,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
import { options } from '@/shared/constants/work-status'
const DailyTrends = defineAsyncComponent(() => import('@/features/reporting/DailyTrends.vue'))
const trends = ref(false)
type Work = { id: string; title: string; dueAt: string; overdue: boolean; status: string; pen: string }
type Board = {
  tasks: { items: Work[] }
  asOf: string
  from: string
  to: string
  timezone: string
  houseId: string
  houses: { id: string; name: string; code: string }[]
  inspections: { total: number; timely: number }
  incidents: { total: number; unassigned: number; supplements: number }
  acceptance: { total: number; median: number | null; pending: number }
  reviews: { total: number; overdue: number }
  farms: { status: string; total: number }[]
  jobs: { state: string; errorCode?: string; total: number }[]
}
type Detail = {
  id: string
  title: string
  house: string
  pen: string
  status: string
  dueAt: string
  completedAt: string
  receivedAt: string
  acceptedAt: string
  timely: boolean
  overdue: boolean
  readable: boolean
  seconds: number | null
}
type List = { total: number; items: Detail[]; asOf: string }
type Metric = { day?: string; name: string; value: string; hint: string; icon: string; key: string }
defineProps<{ signalId?: string }>()
const emit = defineEmits<{ open: [page: string, id?: string] }>()
const s = useSession(),
  base = s.base,
  platform = s.platform
const board = ref<Board>(),
  models = ref<{ enabled: boolean; configured: boolean }[]>([]),
  busy = ref(false),
  error = ref('')
const range = ref<string[]>([]),
  house = ref(''),
  visible = ref(false),
  selected = ref<Metric>(),
  details = ref<List>(),
  page = ref(1)
const vet = s.me?.bindings.some((b) => b.role === 'VET')
const labels: Record<string, string> = {
  ...options,
  PREPARING: '待开通',
  ACTIVE: '运行中',
  FROZEN: '已冻结',
  QUEUED: '排队中',
  RUNNING: '处理中',
  FAILED: '处理失败',
  SUCCEEDED: '已处理',
  REVIEW: '待复查',
}
const perspective = ref('全部')
const perspectives = ['全部',...(vet?['兽医']:[]),...(s.manager?['管理']:[]),...(s.me?.bindings.some(b=>b.role==='WORKER')?['养殖']:[])]
const shortcutGroups:Record<string,string[]>={兽医:['triage','casebook','reviews'],管理:['digital-screen','smart-farm','members','handovers','stock-events'],养殖:['inspection','incidents','care']}
const originalShortcuts = computed(() =>
  platform
    ? [
        ['猪场管理', 'farms'],
        ['公共知识库', 'library'],
        ['模型配置', 'models'],
        ['操作审计', 'audit-events'],
      ]
    : [
        ...(vet
          ? [
              ['接诊队列', 'triage'],
              ['在办病例', 'casebook'],
              ['专业复核', 'reviews'],
            ]
          : []),
        ...(s.manager
          ? [
              ['智慧养殖大屏', 'digital-screen'],
              ['3D 智慧猪场', 'smart-farm'],
              ['成员管理', 'members'],
              ['管理交接', 'handovers'],
              ['存栏流水', 'stock-events'],
            ]
          : []),
        ['今日巡检', 'inspection'],
        ['临时上报', 'incidents'],
        ['处置任务', 'care'],
        ['智能问答', 'assistant'],
      ],
)
const shortcuts=computed(()=>{
  const group=shortcutGroups[perspective.value]
  return !group?originalShortcuts.value:[...originalShortcuts.value].sort((a,b)=>Number(group.includes(b[1]!))-Number(group.includes(a[1]!)))
})
function shortcut(key: string) {
  if (key === 'inspection' && board.value)
    emit('open', key, 'today|' + board.value.timezone + '|' + board.value.asOf)
  else if (key === 'incidents') emit('open', key, 'new-incident')
  else emit('open', key)
}
function duration(seconds: number | null) {
  if (seconds === null) return '暂无样本'
  return seconds >= 3600
    ? (seconds / 3600).toFixed(1) + ' 小时'
    : seconds >= 60
      ? (seconds / 60).toFixed(1) + ' 分钟'
      : seconds.toFixed(1) + ' 秒'
}
function stamp(value: string) {
  if (!value) return '—'
  return platform
    ? time(value)
    : new Date(value).toLocaleString('zh-CN', { timeZone: board.value?.timezone, hour12: false })
}
const metrics = computed<Metric[]>(() => {
  const b = board.value
  if (!b) return []
  if (platform) {
    const count = (status: string) => b.farms.find((r) => r.status === status)?.total || 0
    const jobs = (state: string) =>
      b.jobs.filter((j) => j.state === state).reduce((n, j) => n + j.total, 0)
    return [
      {
        key: 'farms',
        icon: 'farm',
        name: '待开通猪场',
        value: String(count('PREPARING')),
        hint: count('ACTIVE') + ' 个运行中 · ' + count('FROZEN') + ' 个已冻结',
      },
      {
        key: 'library',
        icon: 'knowledge',
        name: '公共文档处理中',
        value: String(jobs('QUEUED') + jobs('RUNNING')),
        hint: jobs('FAILED') + ' 个失败 · ' + jobs('SUCCEEDED') + ' 个已处理',
      },
      {
        key: 'models',
        icon: 'model',
        name: '可用模型版本',
        value: String(models.value.filter((m) => m.enabled && m.configured).length),
        hint: '共 ' + models.value.length + ' 个配置版本',
      },
      {
        key: 'audit-events',
        icon: 'audit',
        name: '公共索引失败',
        value: String(jobs('FAILED')),
        hint: '查看操作审计',
      },
    ]
  }
  const { inspections: i, incidents: a, acceptance: t, reviews: r } = b
  return [
    {
      key: 'inspections',
      icon: 'inspection',
      name: '按时完成率',
      value: i.total ? ((100 * i.timely) / i.total).toFixed(1) + '%' : '暂无到期任务',
      hint: '报告期 · 按时 ' + i.timely + ' / 到期 ' + i.total,
    },
    {
      key: 'incidents',
      icon: 'incident',
      name: '未接诊异常',
      value: String(a.total),
      hint: '当前 · 待分派 ' + a.unassigned + ' · 待补充另计 ' + a.supplements,
    },
    {
      key: 'acceptance',
      icon: 'triage',
      name: '首次接诊中位耗时',
      value: duration(t.median),
      hint: '报告期 · 样本 ' + t.total + ' · 未接诊 ' + t.pending,
    },
    {
      key: 'reviews',
      icon: 'followup',
      name: '待复查病例',
      value: String(r.total),
      hint: '当前 · 逾期 ' + r.overdue + ' 例',
    },
  ]
})
function params(from?: string, to?: string, id?: string) {
  const q = new URLSearchParams()
  if (from && to) {
    q.set('from', from)
    q.set('to', to)
  }
  if (id) q.set('houseId', id)
  return q.toString()
}
async function load() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    const data = await s.api<Board>(
      base + '/dashboard?' + params(range.value?.[0], range.value?.[1], house.value),
    )
    if (platform) models.value = await s.api(base + '/model-profiles')
    else {
      range.value = [data.from, data.to]
      house.value = data.houseId || ''
    }
    board.value = data
  } catch (e) {
    board.value = undefined
    trends.value = false
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
async function inspect(metric: Metric, n = 1) {
  if (platform) {
    emit('open', metric.key)
    return
  }
  const b = board.value
  if (!b || busy.value) return
  busy.value = true
  error.value = ''
  details.value = undefined
  try {
    details.value = await s.api<List>(
      base +
        '/reports/' +
        metric.key +
        '?' +
        params(metric.day || b.from, metric.day || b.to, b.houseId) +
        '&page=' +
        n,
    )
    page.value = n
    selected.value = metric
    visible.value = true
  } catch (e) {
    error.value = err(e)
    visible.value = false
  } finally {
    busy.value = false
  }
}
function drill(r: Detail) {
  emit(
    'open',
    selected.value?.key === 'reviews' || selected.value?.key === 'review-dates'
      ? 'casebook'
      : selected.value?.key === 'inspections'
        ? 'inspection'
        : 'incidents',
    r.id,
  )
}
onMounted(load)
</script>
<template>
  <section class="board">
    <header>
      <h1>
        <img src="/icons/dashboard.svg" width="40" height="40" alt="" />{{
          platform ? '平台概览' : s.farm?.name + ' · 工作台'
        }}
      </h1>
      <p>
        {{
          platform
            ? '猪场开通、公共文档与模型运行状态'
            : board
              ? board.timezone + ' · 更新于 ' + stamp(board.asOf)
              : '正在读取当前猪场'
        }}
      </p>
      <div class="line shortcuts">
        <ElSegmented v-if="!platform && perspectives.length > 2" v-model="perspective"
          class="shortcut-order" :options="perspectives" aria-label="首页快捷入口排序">
          <template #default="{ item }">
            <span class="mz-option-label"><component :is="actionIcon.byLabel(String(item))" />{{ item }}</span>
          </template>
        </ElSegmented>
        <TransitionGroup name="shortcut">
          <span v-for="[name, key] in shortcuts" :key="key" class="shortcut">
            <ElButton :icon="actionIcon.forPage(key)" class="mz-press" @click="shortcut(key!)" :disabled="busy || !board">{{ name }}</ElButton>
          </span>
        </TransitionGroup>
      </div>
    </header>
    <div class="line filters">
      <template v-if="!platform">
        <ElDatePicker
          v-model="range"
          type="daterange"
          :name="['dashboard-start-date', 'dashboard-end-date']"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="起始日期"
          end-placeholder="结束日期"
          :clearable="false"
          :disabled="busy"
          @change="load"
        />
        <ElSelect
          v-model="house"
          clearable
          filterable
          placeholder="全部授权场舍"
          :disabled="busy"
          @change="load"
        >
          <ElOption v-for="h in board?.houses" :key="h.id" :label="h.name + ' · ' + h.code" :value="h.id"
        /></ElSelect>
      </template>
      <template v-if="platform"><FailurePanel /><ReportExport permissions /></template>
      <ElButton v-else-if="s.manager" class="analysis-toggle mz-press" :disabled="busy || !board"
        :aria-expanded="trends" @click="trends = !trends">
        {{ trends ? '收起分析' : '高级数据分析' }}
        <HugeiconsIcon class="analysis-arrow" :icon="ArrowDown01Icon" :size="16" aria-hidden="true" />
      </ElButton>
      <HealthSignals v-if="!platform && (s.manager || vet)" :target="signalId" @open="emit('open','casebook',$event)"/>
      <ElButton :icon="actionIcon.refresh" class="mz-press" type="primary" :loading="busy" @click="load">刷新概览</ElButton>
    </div>
    <ElAlert v-if="error" :title="error" type="error" />
    <template v-if="board">
      <DailyTrends
        v-if="!platform && s.manager && trends"
        :key="board.asOf"
        :from="board.from"
        :to="board.to"
        :house="board.houseId || ''"
        @detail="
          (key, day) =>
            inspect({
              key,
              day,
              name:
                day +
                ' · ' +
                (key === 'acceptance' ? '异常接诊' : key === 'inspections' ? '到期巡检' : '待复查'),
              value: '',
              hint: '',
              icon: '',
            })
        "
      />
      <div class="metrics">
        <ElCard v-for="m in metrics" :key="m.key" shadow="never">
          <div class="caption">
            <img :src="'/icons/' + m.icon + '.svg'" alt="" width="40" height="40" />{{ m.name }}
          </div>
          <ElButton class="metric-link" link type="primary" :aria-label="m.name + ' ' + m.value"
            :disabled="busy" @click="inspect(m)">
            <strong :key="m.value" class="mz-reveal">{{ m.value }}</strong>
            <HugeiconsIcon class="metric-arrow" :icon="ArrowRight01Icon" :size="18" aria-hidden="true" />
          </ElButton>
          <p>{{ m.hint }}</p>
        </ElCard>
      </div>
      <p v-if="!platform">
        报告期按猪场当地日期计算。未接诊和待复查显示当前状态，仅受场舍筛选影响。点击数字查看明细。
      </p>
      <ElCard v-if="platform && board.jobs.some((j) => j.errorCode)" shadow="never">
        <h2>公共文档错误摘要</h2>
        <p v-for="j in board.jobs.filter((x) => x.errorCode)" :key="j.state + j.errorCode">
          {{ labels[j.state] || j.state }} · {{ j.errorCode }} · {{ j.total }} 份
        </p>
      </ElCard>
      <ElCard shadow="never">
        <div class="line">
          <h2>当前空间待办</h2>
          <ElButton :icon="actionIcon.list" link type="primary" @click="emit('open', 'center')">查看全部</ElButton>
        </div>
        <ElEmpty
          v-if="!board.tasks.items.length"
          :image-size="80"
          image="/brand/inbox-empty.webp"
          description="暂无待办"
        />
        <article v-for="t in board.tasks.items" :key="t.id">
          <div>
            <b>{{ t.title }}</b>
            <p>{{ t.pen ? t.pen + ' · ' : '' }}截止 {{ stamp(t.dueAt) }}</p>
          </div>
          <ElTag v-if="t.status === 'UNASSIGNED'" type="warning">待分派</ElTag
          ><ElTag v-if="t.overdue" type="danger">逾期</ElTag>
          <ElButton :icon="actionIcon.tracking" type="primary" link @click="emit('open', 'center', t.id)">查看待办</ElButton>
        </article>
      </ElCard>
    </template>
  </section>
  <MzDrawer v-model="visible" :title="selected?.name" size="min(680px,98vw)" destroy-on-close>
    <template v-if="details && selected">
      <p>截至 {{ stamp(details.asOf) }} · {{ details.total }} 条</p>
      <p v-if="selected.key === 'incidents'">待补充单独列示，不计入未接诊数量。</p>
      <p v-if="selected.key === 'acceptance'">未接诊记录不计入中位耗时。</p>
      <ElEmpty v-if="!details.total" description="暂无匹配记录" />
      <article v-for="r in details.items" :key="r.id">
        <div>
          <b>{{ r.title }} {{ r.house }} {{ r.pen }}</b>
          <p>{{ r.dueAt ? '截止 ' + stamp(r.dueAt) : '接收 ' + stamp(r.receivedAt) }}</p>
          <p v-if="selected.key === 'inspections'">
            {{ r.timely ? '按时完成' : '未按时完成' }} · 提交 {{ stamp(r.completedAt) }}
          </p>
          <p v-if="selected.key === 'acceptance'">
            {{
              r.acceptedAt ? '首次接诊 ' + stamp(r.acceptedAt) + ' · ' + duration(r.seconds) : '未接诊'
            }}
          </p>
        </div>
        <ElTag :type="r.overdue ? 'danger' : 'info'">{{
          r.overdue
            ? '已逾期'
            : selected.key.startsWith('review')
              ? '待复查'
              : labels[r.status] || r.status
        }}</ElTag>
        <ElButton :icon="actionIcon.tracking" v-if="r.readable !== false" type="primary" link @click="drill(r)">查看记录</ElButton>
      </article>
      <ElPagination
        hide-on-single-page
        :current-page="page"
        :page-size="20"
        :total="details.total"
        :pager-count="5"
        layout="prev,pager,next"
        @current-change="(p) => selected && inspect(selected, p)"
      />
    </template>
  </MzDrawer>
</template>
<style scoped>
.board {
  display: grid;
  gap: 16px;
  min-width: 0;
}
header {
  padding: 24px 28px;
  border-radius: 16px;
  background:
    linear-gradient(90deg, #dff6ee 5%, #e2f7efee 32%, transparent 80%),
    url('/brand/farm.webp') center 61% / cover;
}
.shortcuts {
  max-width: 68%;
  --el-color-primary: var(--mz-control-primary);
}
/* The built-in selection indicator otherwise keeps sliding after keyboard input. */
.shortcut-order :deep(*) {
  transition-duration: var(--mz-shift, 0s);
  transition-timing-function: var(--mz-ease-out);
}
.shortcut { display: flex; }
.shortcut-move {
  transition: transform var(--mz-arrival, 0s) var(--mz-ease-out);
}
.analysis-toggle { min-width: 140px; }
.filters .mz-press.el-button--primary {
  --el-color-primary: var(--mz-control-primary);
  --el-color-primary-light-3: var(--mz-control-primary-hover);
}
.analysis-arrow, .metric-arrow {
  margin-left: 5px;
  flex: none;
  transition: transform var(--mz-feedback, 0s) var(--mz-ease-out);
}
.analysis-toggle[aria-expanded="true"] .analysis-arrow { transform: rotate(180deg); }
.metric-link {
  max-width: 100%;
  min-height: 44px;
  --el-color-primary: var(--mz-primary);
  --el-button-hover-link-text-color: var(--mz-primary-hover);
  --el-button-outline-color: var(--mz-primary);
}
@media (hover: hover) and (pointer: fine) and (prefers-reduced-motion: no-preference) {
  .metric-link:enabled:hover:not(:focus-visible) .metric-arrow { transform: translateX(3px); }
}
h1,
h2,
.line,
.caption,
article {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
h1,
h2,
.caption,
b {
  color: var(--mz-heading);
  margin: 0;
  font-weight: 600;
  overflow-wrap: anywhere;
}
h1 {
  color: #153e33;
  font-size: 22px;
}
h2 {
  font-size: 18px;
  margin-right: auto;
}
p {
  color: var(--mz-text);
  line-height: 1.6;
  font-size: 14px;
  margin: 8px 0;
  overflow-wrap: anywhere;
}
header p { color: #37564e; }
.metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}
strong {
  font-size: 24px;
  font-weight: 650;
  line-height: 1.6;
  white-space: normal;
  overflow-wrap: anywhere;
}
article {
  padding: 16px 0;
  border-top: 1px solid var(--el-border-color-lighter);
}
article > div {
  flex: 1;
  min-width: min(200px, 100%);
}
.line .el-button {
  margin-left: 0;
}
.filters .el-select {
  width: min(230px, 100%);
}
.filters :deep(.el-date-editor) {
  max-width: 350px;
  width: 100%;
  flex-grow: 0;
}
@media (max-width: 1000px) {
  .metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 680px) {
  header {
    padding: 14px;
  }
  .line.shortcuts {
    max-width: 100%;
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: var(--mz-action-gap);
  }
  .shortcut-order { grid-column: 1 / -1; }
  .shortcut .el-button { width: 100%; padding-inline: 4px; font-size: 13px; }
  .shortcuts .el-segmented, .board .line .el-button { min-height: 44px; }
  .filters { --el-input-height: 44px; --el-component-size: 44px; }
  .board {
    gap: 10px;
    grid-template-columns: minmax(0, 1fr);
  }
  .metrics {
    gap: 8px;
  }
  .metrics :deep(.el-card__body) {
    padding: 10px;
  }
  .caption {
    gap: 5px;
    font-size: 14px;
  }
  strong {
    font-size: 19px;
  }
  h1 {
    font-size: 18px;
    text-wrap: balance;
  }
}
@media (max-width: 389px) {
  .line.shortcuts { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
