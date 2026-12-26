<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Add01Icon, BarnsIcon, WeightIcon, HistoryIcon, LinkIcon, ClipboardListIcon, RefreshIcon, Search01Icon } from '@hugeicons/core-free-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { computed, ref, onMounted } from 'vue'
import {
  ElButton,
  ElCard,
  ElDescriptions,
  ElDescriptionsItem,
  ElForm,
  ElFormItem,
  ElInput,
  ElSelect,
  ElOption,
  ElAlert,
  ElTag,
  ElTable,
  ElTableColumn,
  ElEmpty,
  ElSkeleton,
  ElMessage,
  ElTimeline,
  ElTimelineItem,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { useRowFeedback, type RowChange } from '@/shared/utils/row-feedback'
import { err, time } from '@/shared/utils/format'
import CorrectionDialog from './CorrectionDialog.vue'
import WeightHistory from './WeightHistory.vue'
type Assignment = {
  batch: string
  pen: string
  house: string
  fromAt: string
  toAt?: string
  inboundId?: string
  outboundId?: string
}
type CaseLink = { linkId?:string; voided?:boolean; caseId?: string; caseNo: string; phase: string; occurredAt: string; incidentId: string }
type Animal = Assignment & {
  assignmentId: string
  weights?: {id:string; kg:number; measuredAt:string; house:string; pen:string}[]
  id: string
  earTag: string
  status: string
  rowVersion: number
  batchId: string
  penId: string
  history: Assignment[]
  cases: CaseLink[]
  candidates?: CaseLink[]
}
type Position = {
  batchId: string
  penId: string
  code: string
  pen: string
  count: number
  version: number
}
const props = defineProps<{ target: string; compact?: boolean }>()
const emit = defineEmits<{ open: [page: string, id: string] }>()
const feedback = useRowFeedback()
const { reading, readFailed } = feedback
const s = useSession(),
  path = s.base + '/animals'
const search = ref(''),
  rows = ref<Animal[]>([]),
  detail = ref<Animal>(),
  visible = ref(false),
  busy = ref(false),
  error = ref(''),
  tag = ref(''),
  selection = ref(''),
  positions = ref<(Position & { label: string; key: string })[]>([])
const filtered = computed(() =>
  rows.value.filter((x) =>
    [x.earTag, x.batch, x.pen, x.house].some((v) =>
      v.toLowerCase().includes(search.value.trim().toLowerCase()),
    ),
  ),
)
const states: Record<string, string> = {
  CLOSED: '已结案',
  PAUSED: '暂停',
  ACTIVE: '处置中',
  READY: '待结案',
  ASSESSMENT: '评估中',
  REVIEW: '待复查',
}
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
const correction = ref<InstanceType<typeof CorrectionDialog>>()
function refreshCorrection(){
  const id=detail.value?.id
  if(id)run(()=>load(id, 'updated'))
}
const kg = ref('')
function weigh() {
  const animal = detail.value
  if (!animal || busy.value) return
  run(async () => {
    if (!/^\d{1,5}(\.\d{1,3})?$/.test(kg.value) || Number(kg.value) <= 0)
      throw Error('请填写正数，最多三位小数')
    await s.api(path+'/'+animal.id+'/weights','POST',
      {assignmentId: animal.assignmentId, kg: Number(kg.value)}, animal.rowVersion)
    ElMessage.success('已登记体重')
    await inspect(animal.id)
  })
}
async function inspect(id: string) {
  kg.value = ''
  detail.value = await s.api(path + '/' + id)
  visible.value = true
}
async function load(target = '', change?: RowChange) {
  visible.value = false
  detail.value = undefined
  rows.value = []
  rows.value = await feedback.read(() => s.api<Animal[]>(path))
  if (change && rows.value.some(row => row.id === target)) feedback.mark(change, [target])
  if (target) await inspect(target)
}
function create() {
  run(async () => {
    tag.value = selection.value = ''
    detail.value = undefined
    const dir = await s.api<{
      balances: Position[]
      pens: { id: string; house: string; enabled: boolean }[]
    }>(s.base + '/directory')
    positions.value = dir.balances.flatMap((b) => {
      const p = dir.pens.find((x) => x.id === b.penId && x.enabled)
      const n =
        b.count -
        rows.value.filter((x) => x.status === 'ACTIVE' && x.batchId === b.batchId && x.penId === b.penId)
          .length
      return p && n > 0
        ? [
            {
              ...b,
              key: b.batchId + '/' + b.penId,
              label: [p.house, b.pen, b.code, '可登记 ' + n + ' 头'].join(' · '),
            },
          ]
        : []
    })
    visible.value = true
  })
}
function register() {
  run(async () => {
    const p = positions.value.find((x) => x.key === selection.value)
    if (!p || !tag.value) throw Error('请填写耳标并选择在栏批次')
    const id = await s.api<string>(path, 'POST', {
      earTag: tag.value,
      batchId: p.batchId,
      penId: p.penId,
      locationVersion: p.version,
    })
    ElMessage.success('已登记，存栏数量不变')
    search.value = ''
    await load(id, 'added')
  })
}
function associate(c: CaseLink) {
  run(async () => {
    const d = detail.value!
    if (
      !(await MzMessageBox.confirm(
        '请确认耳标 ' +
          d.earTag +
          ' 对应 ' +
          c.caseNo +
          ' 在 ' +
          time(c.occurredAt) +
          ' 发生的异常。关联将保留在历史中。',
        '核对个体与病例',
        { confirmButtonText: '确认关联', cancelButtonText: '取消' },
      ).then(
        () => true,
        () => false,
      ))
    )
      return
    await s.api(
      path + '/' + d.id + '/cases',
      'POST',
      { caseId: c.caseId, incidentId: c.incidentId },
      d.rowVersion,
    )
    await inspect(d.id)
    ElMessage.success('已关联病例')
  })
}
onMounted(() => run(() => load(props.target)))
</script>
<template>
  <section class="mz-list-page">
    <header class="mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/animal.svg" alt="" />个体档案</h1>
        <p>
          {{
            s.manager
              ? '在已有存栏内登记耳标。转栏、拆并批次或出栏时，请在存栏变动中选择随行耳标。'
              : '按当前授权范围查询耳标、所在批次和历史栏位。'
          }}
        </p>
      </div>
      <div class="mz-action-group">
        <ElButton :loading="reading" :disabled="busy" @click="run(() => load())">
          <HugeiconsIcon v-if="!reading" :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新
        </ElButton>
        <ElButton v-if="s.manager" type="primary" :disabled="busy" @click="create">
          <HugeiconsIcon :icon="Add01Icon" :size="16" aria-hidden="true" />登记耳标
        </ElButton>
      </div>
    </header>
    <ElAlert v-if="error && !visible" type="error" :closable="false" :title="error" />
    <ElCard shadow="never" class="mz-list-surface">
      <div class="mz-list-toolbar animal-toolbar">
        <div class="mz-filter-field animal-search">
          <label class="mz-filter-label" for="animal-filter">搜索档案</label>
          <ElInput id="animal-filter" v-model="search" clearable placeholder="搜索耳标、批次、猪舍或栏位">
            <template #prefix><HugeiconsIcon :icon="Search01Icon" :size="16" aria-hidden="true" /></template>
          </ElInput>
        </div>
        <div class="mz-action-group animal-summary">
          <span v-if="!reading && !readFailed">共 {{ filtered.length }} 份档案</span>
          <ElButton :icon="actionIcon.grid" v-if="s.manager" link type="primary" @click="emit('open', 'balances', '')">分栏存栏</ElButton>
        </div>
      </div>
      <ElTable :data="filtered" row-key="id" :row-class-name="feedback.rowClass" :aria-busy="reading">
        <ElTableColumn :label="compact ? '耳标与最近变动' : '耳标'" :min-width="compact ? 136 : 145">
          <template #default="{ row }">
            <ElButton :icon="actionIcon.tag" class="case-code" type="primary" link @click="run(() => inspect(row.id))">{{ row.earTag }}</ElButton>
            <div v-if="compact" class="animal-location">
              <strong>{{ row.batch }}</strong>
              <span>{{ row.house }} / {{ row.pen }}</span>
              <span>{{ time(row.toAt || row.fromAt) }}</span>
            </div>
          </template>
        </ElTableColumn>
        <ElTableColumn label="状态" :width="compact ? 86 : 94"
          ><template #default="{ row }"
            ><ElTag :type="row.status === 'ACTIVE' ? 'success' : 'info'">{{
              row.status === 'ACTIVE' ? '在栏' : '已出栏'
            }}</ElTag></template
          ></ElTableColumn
        >
        <template v-if="!compact">
          <ElTableColumn prop="batch" label="最近批次" min-width="120" />
          <ElTableColumn prop="house" label="猪舍" min-width="105" />
          <ElTableColumn prop="pen" label="栏位" min-width="105" />
          <ElTableColumn label="最近变动" min-width="185">
            <template #default="{ row }">{{ time(row.toAt || row.fromAt) }}</template>
          </ElTableColumn>
        </template>
        <template #empty>
          <ElSkeleton v-if="reading" class="mz-table-skeleton" :count="3" :rows="3" role="status" aria-label="正在加载个体档案" />
          <ElEmpty v-else :description="readFailed ? '数据未加载，请刷新' : '暂无匹配的个体档案'" />
        </template> </ElTable
    ></ElCard>
    <MzDrawer
      v-model="visible"
      :title="detail ? '耳标 · ' + detail.earTag : '登记耳标'"
      size="min(580px,100vw)"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <div v-if="detail" class="mz-detail-stack">
        <section class="mz-detail-block">
          <div class="mz-action-group heading">
            <h2 class="mz-section-title"><HugeiconsIcon :icon="BarnsIcon" :size="18" aria-hidden="true" />个体档案</h2>
            <ElButton :icon="actionIcon.edit" v-if="s.manager" link type="primary" :disabled="busy"
              @click="correction?.open('TAG',detail.id,detail.earTag)">更正耳标与历史</ElButton>
          </div>
          <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
            <ElDescriptionsItem label="在栏状态">
              <ElTag :type="detail.status === 'ACTIVE' ? 'success' : 'info'">{{ detail.status === 'ACTIVE' ? '当前在栏' : '已出栏' }}</ElTag>
            </ElDescriptionsItem>
            <ElDescriptionsItem label="舍栏">{{ detail.house }} / {{ detail.pen }}</ElDescriptionsItem>
            <ElDescriptionsItem label="批次">{{ detail.batch }}</ElDescriptionsItem>
            <ElDescriptionsItem v-if="detail.status !== 'ACTIVE'" label="出栏时间">{{ time(detail.toAt || '') }}</ElDescriptionsItem>
          </ElDescriptions>
        </section>
        <section class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="WeightIcon" :size="18" aria-hidden="true" />称重记录</h2>
          <div class="mz-action-group weight-entry" v-if="s.manager && detail.status==='ACTIVE' && detail.assignmentId">
            <ElInput v-model.trim="kg" placeholder="当前实测体重" aria-label="当前实测体重" style="max-width:200px">
              <template #append>kg</template>
            </ElInput>
            <ElButton :icon="actionIcon.weight" :loading="busy" :disabled="!kg" @click="weigh">登记本次体重</ElButton>
          </div>
          <WeightHistory v-if="detail.weights" :key="detail.id + detail.rowVersion + (detail.weights[0]?.id || '')" :points="detail.weights" :compact="compact"
            :editable="!!s.manager && !busy" @correct="(point)=>correction?.open('WEIGHT',point.id,time(point.measuredAt))"/>
        </section>
        <section class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />归属历史</h2>
          <p v-if="!detail.history?.length">暂无归属历史</p>
          <ElTimeline v-else class="animal-history">
            <ElTimelineItem
              v-for="h in detail.history"
              :key="h.fromAt"
              :timestamp="time(h.fromAt) + ' 至 ' + (h.toAt ? time(h.toAt) : '现在')"
              placement="top"
            >
              <strong>{{ h.house }} / {{ h.pen }}</strong>
              <p>批次　{{ h.batch }}</p>
              <p v-if="h.inboundId">转入流水　{{ h.inboundId }}</p>
              <p v-if="h.outboundId">转出流水　{{ h.outboundId }}</p>
            </ElTimelineItem>
          </ElTimeline>
        </section>
        <section v-if="detail.cases.length" class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="LinkIcon" :size="18" aria-hidden="true" />关联病例</h2>
          <ElTable :data="detail.cases">
            <ElTableColumn label="病例 / 时间" min-width="118">
              <template #default="{ row: c }">
                <ElButton :icon="actionIcon.caseFile" v-if="c.caseId" class="case-code" type="primary" link @click="emit('open', 'casebook', c.caseId)">{{ c.caseNo }}</ElButton>
                <strong v-else>{{ c.caseNo }}</strong>
                <div>{{ time(c.occurredAt) }}</div>
              </template>
            </ElTableColumn>
            <ElTableColumn label="状态" min-width="104">
              <template #default="{ row: c }">
                <ElTag v-if="c.voided" type="info">已撤销关联</ElTag>
                <ElTag v-else>{{ states[c.phase] || '处理中' }}</ElTag>
              </template>
            </ElTableColumn>
            <ElTableColumn v-if="detail.cases.some(c => c.linkId)" label="操作" width="132">
              <template #default="{ row: c }">
                <ElButton :icon="actionIcon.edit" v-if="c.linkId" link type="primary" :disabled="busy"
                  @click="correction?.open('CASE',c.linkId,c.caseNo+' · '+time(c.occurredAt))">更正关联与历史</ElButton>
              </template>
            </ElTableColumn>
          </ElTable>
        </section>
        <section v-if="detail.candidates?.length" class="mz-detail-block">
          <h2 class="mz-section-title"><HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />待核对的病例</h2>
          <p class="mz-detail-note">以下异常发生时，该耳标在同批次、同栏位。请核实涉及的个体后再关联。</p>
          <div class="mz-record-stack">
            <div v-for="c in detail.candidates" :key="c.incidentId" class="mz-action-group heading">
              <div>
                <ElButton :icon="actionIcon.caseFile" link type="primary" @click="emit('open', 'casebook', c.caseId!)">{{ c.caseNo }}</ElButton>
                <p>{{ time(c.occurredAt) }}</p>
              </div>
              <ElButton :icon="actionIcon.link" :disabled="busy" @click="associate(c)">关联个体</ElButton>
            </div>
          </div>
        </section>
      </div>
      <ElForm v-else-if="s.manager" label-position="top" @submit.prevent="register">
        <p class="mz-detail-note register-note">登记不会增加存栏，耳标在场内唯一，出栏后保留历史。</p>
        <ElFormItem label="耳标编号"
          ><ElInput v-model.trim="tag" maxlength="60" placeholder="填写耳标编号"
        /></ElFormItem>
        <ElFormItem label="舍栏和批次"
          ><ElSelect v-model="selection" filterable no-data-text="没有可登记的存栏"
            ><ElOption v-for="p in positions" :key="p.key" :value="p.key" :label="p.label" /></ElSelect
        ></ElFormItem>
        <ElButton :icon="actionIcon.check" type="primary" :loading="busy" native-type="submit">确认登记</ElButton>
      </ElForm>
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
    </MzDrawer>
    <CorrectionDialog ref="correction" @saved="refreshCorrection"/>
  </section>
</template>
<style scoped>
section {
  min-width: 0;
}
.animal-search { width: min(100%, 340px); }
.animal-location { display: grid; gap: 4px; color: var(--mz-muted); }
.animal-location strong { color: var(--mz-heading); }
.animal-history { padding-left: 6px; }
.register-note { margin: 0 0 var(--mz-card-padding); }
@media (max-width: 760px) {
  .animal-toolbar { gap: 4px; margin-bottom: 8px; }
  .animal-search, .animal-summary { width: 100%; }
  .animal-summary { justify-content: space-between; }
  .weight-entry .el-input { --el-input-height: 44px; flex: 1 1 120px; }
}

.case-code {
  max-width: 100%;
  height: auto;
  white-space: normal;
  overflow-wrap: anywhere;
  line-height: 1.5;
  text-align: left;
}
.heading {
  justify-content: space-between;
}
.mz-detail-block p {
  margin: 0;
  line-height: 1.7;
  overflow-wrap: anywhere;
}
</style>
