<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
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
  ElEmpty,
  ElDrawer,
  ElDescriptions,
  ElDescriptionsItem,
  ElImage,
  ElInput,
  ElMessage,
} from 'element-plus'
import TriageDialog from './TriageDialog.vue'
import FieldEditor from './FieldEditor.vue'
import { useSession, type Row } from './session'
import { options, time, err, type FieldRow, type Candidate, type Position } from './field'
const s = useSession()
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
        { label: '异常列表', value: 'incidents' },
        ...(s.manager ? [{ label: '兽医值班', value: 'vet-shifts' }] : []),
      ]
    : [
        { label: '巡检任务', value: 'inspection-tasks' },
        { label: '巡检记录', value: 'inspection-records' },
        ...(s.manager ? [{ label: '巡检计划', value: 'inspection-plans' }] : []),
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
const stages = ['处理中', '待接诊', '待补充', '待复核', '已分流', '全部']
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
          ? !active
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
async function load(target = '') {
  const start = ++generation
  loading.value = true
  error.value = ''
  rows.value = []
  query.value = ''
  try {
    const [list, dir, people] = await Promise.all([
      s.api<FieldRow[]>(s.base + '/' + tab.value),
      s.api<Record<string, Row[]>>(s.base + '/directory'),
      s.manager ? s.api<Candidate[]>(s.base + '/duty-candidates') : Promise.resolve([] as Candidate[]),
    ])
    if (start !== generation) return
    candidates.value = people
    positions.value = dir
      .balances!.filter((x) => x.count > 0)
      .map((b) => {
        const pen = dir.pens!.find((p) => p.id === b.penId)!
        const house = dir.houses!.find((h) => h.id === pen.houseId)!
        return {
          penId: b.penId,
          batchId: b.batchId,
          houseId: house.id,
          count: b.count,
          label: [house.name, pen.name, b.code, b.count + ' 头'].join(' · '),
        }
      })
    rows.value = list
    if (target === 'new-incident' && reports.value) edit('临时上报')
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
const dialog = ref<InstanceType<typeof TriageDialog>>()
const commands: Record<string, string> = {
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
function edit(a: string, r?: FieldRow) {
  if (r && commands[a]) return dialog.value?.show(r, a, commands[a])
  drawer.value = false
  editor.value?.show(a, r)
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
function saved() {
  drawer.value = false
  emit('changed')
  load()
}
const focus = ref(false)
const small = window.matchMedia('(max-width:760px)')
function responsive() {
  focus.value = small.matches
}
responsive()
small.addEventListener('change', responsive)
onUnmounted(() => small.removeEventListener('change', responsive))
</script>
<template>
  <div class="field">
    <section class="hero" :class="{ triage }">
      <div class="title">
        <img
          :src="
            triage ? '/icons/triage.svg' : incidents ? '/icons/incident.svg' : '/icons/inspection.svg'
          "
          alt=""
          width="52"
        />
        <h1>{{ triage ? '接诊队列' : incidents ? '异常上报' : '健康巡检' }}</h1>
      </div>
      <p>{{ s.farm?.name }} · {{ s.manager ? '全场' : '我的责任区' }}</p>
      <ElButton v-if="triage" type="primary" @click="stage = '待接诊'"
        >待接诊 · {{ rows.filter((r) => r.canTriage && r.status === 'WAITING').length }}</ElButton
      >
      <ElButton v-else-if="incidents" type="primary" :disabled="loading" @click="edit('临时上报')"
        >临时上报</ElButton
      >
      <ElButton v-else-if="s.manager" type="primary" :disabled="loading" @click="edit('新建计划')"
        >新建计划</ElButton
      >
      <ElButton v-else type="primary" @click="emit('open', 'incidents', '')">前往异常上报</ElButton>
    </section>
    <ElCard shadow="never">
      <div class="toolbar">
        <ElSelect v-if="triage && focus" v-model="stage" aria-label="接诊状态"
          ><ElOption v-for="item in stages" :key="item" :value="item" :label="item"
        /></ElSelect>
        <ElSegmented
          v-else-if="triage"
          v-model="stage"
          :options="stages"
          style="max-width: 100%; overflow: auto"
        />
        <ElSegmented v-else v-model="tab" :options="tabs" :disabled="loading" />
        <ElSwitch
          v-if="tasks && target.startsWith('today|')"
          v-model="today"
          active-text="今日到期"
        /><ElInput
          v-model.trim="query"
          placeholder="搜索批次、人员或编号"
          clearable
          style="width: 205px"
        />
        <ElButton @click="load()" :loading="loading">刷新</ElButton>
        <ElButton v-if="create && !reports" type="primary" @click="edit(create)" :disabled="loading">{{
          create
        }}</ElButton>
      </div>
      <ElAlert v-if="error" type="error" :closable="false" :title="error" />
      <ElTable :key="tab + focus" :data="visibleRows" stripe>
        <ElTableColumn
          :label="reports ? '异常编号' : tab === 'vet-shifts' ? '兽医' : '巡检项目'"
          min-width="165"
        >
          <template #default="{ row }">
            <ElTag v-if="row.priority === 'HIGH'" type="danger" size="small">紧急</ElTag>
            {{ reports ? row.id.slice(0, 8).toUpperCase() : row.name || row.login }}
            <ElTag v-if="row.planRevision" size="small" type="info">第 {{ row.planRevision }} 版</ElTag>
            <p v-if="row.batch">{{ row.house }} / {{ row.pen }} · {{ row.batch }}</p>
            <p v-if="triage && ['WAITING', 'IN_TRIAGE', 'NEEDS_INFO', 'REVIEW'].includes(row.status)">
              截止 {{ time(row.dueAt) }}
            </p>
            <p v-if="focus">
              {{ state(row as FieldRow) }} ·
              {{
                plans && row.status === 'FINISHED'
                  ? '—'
                  : time(row.occurredAt || row.observedAt || row.dueAt || row.nextAt || row.startsAt)
              }}
            </p>
          </template></ElTableColumn
        >
        <template v-if="!focus">
          <ElTableColumn v-if="reports" label="上报人 / 兽医" min-width="150"
            ><template #default="{ row }"
              >{{ row.reporter }} /
              {{ row.vet ?? (row.status === 'WAITING' ? '值班队列' : '待分派') }}</template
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
              {{
                plans && row.status === 'FINISHED'
                  ? '—'
                  : time(row.occurredAt || row.observedAt || row.dueAt || row.nextAt || row.startsAt)
              }}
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
              ><ElTag
                :type="
                  ['UNASSIGNED', 'MOVED', 'ABNORMAL'].includes(row.outcome || row.status)
                    ? 'warning'
                    : 'primary'
                "
                >{{ state(row as FieldRow) }}</ElTag
              ></template
            ></ElTableColumn
          >
        </template>
        <ElTableColumn label="操作" :width="focus ? 72 : 226" fixed="right"
          ><template #default="{ row }">
            <ElButton link type="primary" @click="inspect(row as FieldRow)">详情</ElButton>
            <template v-if="!focus"
              ><ElButton
                v-for="a in actions(row as FieldRow).slice(0, 1)"
                :key="a"
                type="primary"
                link
                @click="edit(a, row as FieldRow)"
                >{{ a }}</ElButton
              ></template
            >
          </template></ElTableColumn
        >
        <template #empty
          ><ElEmpty
            :image="incidents ? '/icons/incident.svg' : '/icons/inspection.svg'"
            :image-size="85"
            :description="loading ? '正在加载' : error ? '请刷新重试' : '暂无符合条件的记录'"
        /></template>
      </ElTable>
    </ElCard>
  </div>
  <ElDrawer v-model="drawer" size="min(94vw,560px)" title="业务详情" destroy-on-close @closed="release">
    <template v-if="detail">
      <ElDescriptions border :column="1">
        <ElDescriptionsItem label="编号">{{ detail.id }}</ElDescriptionsItem>
        <ElDescriptionsItem label="状态">{{ state(detail) }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="detail.batch" label="对象"
          >{{ detail.house }} / {{ detail.pen }} · {{ detail.batch }}</ElDescriptionsItem
        >
        <ElDescriptionsItem v-if="detail.login" label="人员">{{ detail.login }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="detail.name" label="计划">{{ detail.name }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="detail.planRevision" label="计划版本"
          >第 {{ detail.planRevision }} 版</ElDescriptionsItem
        >
        <ElDescriptionsItem v-if="plans && detail.seriesId" label="计划编号">{{
          detail.seriesId
        }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="plans && detail.revisionReason" label="调整原因"
          >{{ time(detail.revisedAt || '') }} · {{ detail.revisionReason }}</ElDescriptionsItem
        >
        <ElDescriptionsItem v-if="detail.slotStart" label="派单时间">{{
          time(detail.slotStart)
        }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="detail.dueAt" label="截止时间">{{
          time(detail.dueAt)
        }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="plans" label="周期"
          >{{ detail.cadenceDays ? '每 ' + detail.cadenceDays + ' 天' : '一次性' }}，时限
          {{ detail.deadlineMinutes }} 分钟</ElDescriptionsItem
        >
        <ElDescriptionsItem v-if="detail.startsAt" label="值班时段"
          >{{ time(detail.startsAt) }} 至 {{ time(detail.endsAt) }}</ElDescriptionsItem
        >
        <ElDescriptionsItem v-if="detail.checklist" label="检查项"
          ><p v-for="(x, i) in JSON.parse(detail.checklist)" :key="i">
            {{ x }} {{ detail.answers ? options[JSON.parse(detail.answers)[i]] : '' }}
          </p></ElDescriptionsItem
        >
        <ElDescriptionsItem v-if="records && detail.stock != null" label="观察时存栏"
          >{{ detail.stock }} 头</ElDescriptionsItem
        >
        <ElDescriptionsItem v-if="s.manager && detail.stockEventId" label="存栏依据">
          <span class="stock-reference">流水 {{ detail.stockEventId }}</span></ElDescriptionsItem
        >
        <template v-if="records">
          <ElDescriptionsItem label="观察情况"
            >{{ time(detail.observedAt) }} · {{ detail.observedCount }} 头 ·
            {{ detail.notes || '无备注' }}</ElDescriptionsItem
          >
          <ElDescriptionsItem v-if="detail.corrections" label="更正历史"
            ><p v-for="(c, i) in JSON.parse(detail.corrections)" :key="i">
              {{ time(c.at) }} · {{ c.reason }} · {{ c.changes }}
            </p></ElDescriptionsItem
          >
          <ElDescriptionsItem v-if="detail.incidents" label="关联异常"
            ><ElButton
              v-for="r in JSON.parse(detail.incidents)"
              :key="r.id"
              link
              type="primary"
              @click="emit('open', 'incidents', r.id)"
              >{{ r.id.slice(0, 8).toUpperCase() }} · {{ options[r.status] }}</ElButton
            ></ElDescriptionsItem
          >
        </template>
        <template v-if="reports">
          <ElDescriptionsItem v-if="detail.firstAcceptedAt" label="首次接诊">{{
            time(detail.firstAcceptedAt)
          }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.caseNo" label="关联病例"
            >{{ detail.caseNo }} ·
            {{ phases[detail.caseProgress] || '评估中' }}
            · {{ detail.confirmed ? '已专业确认' : '待专业确认' }}</ElDescriptionsItem
          >
          <ElDescriptionsItem v-if="detail.caseSummary" label="结案反馈">{{
            detail.caseSummary
          }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.originalStatus" label="原件进度">{{
            options[detail.originalStatus]
          }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.feedback" label="兽医反馈">{{
            detail.feedback
          }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.events?.length" label="处理记录"
            ><p v-for="(e, i) in detail.events" :key="i">
              {{ time(e.happenedAt) }} · {{ options[e.action] }} {{ e.note }} {{ e.feedback }}
            </p></ElDescriptionsItem
          >
          <ElDescriptionsItem label="发现时间">{{ time(detail.occurredAt) }}</ElDescriptionsItem>
          <ElDescriptionsItem label="上报人">{{ detail.reporter }}</ElDescriptionsItem>
          <ElDescriptionsItem label="分派情况">{{
            detail.vet ?? (detail.status === 'WAITING' ? '值班队列' : '待分派')
          }}</ElDescriptionsItem>
          <ElDescriptionsItem label="受影响数量"
            >{{ detail.countUnknown ? '待核实' : detail.affectedCount + ' 头' }} · 事发存栏
            {{ detail.stock }} 头</ElDescriptionsItem
          >
          <ElDescriptionsItem label="现场情况"
            >{{ detail.canRead ? detail.description : '仅显示协调摘要' }}
            {{ detail.discrepancy }}</ElDescriptionsItem
          >
          <ElDescriptionsItem v-if="detail.attachmentPending" label="附件">待补交</ElDescriptionsItem>
          <ElDescriptionsItem v-if="detail.supplements?.length" label="补充材料"
            ><p v-for="(x, i) in detail.supplements" :key="i">
              {{ x.author }} · {{ time(x.createdAt) }} · {{ x.description }}
            </p></ElDescriptionsItem
          >
        </template>
      </ElDescriptions>
      <div class="buttons">
        <ElButton v-if="detail.files?.length" @click="photos"
          >查看图片（{{ detail.files.length }}）</ElButton
        >
        <ElButton v-for="a in actions(detail)" :key="a" type="primary" @click="edit(a, detail)">{{
          a
        }}</ElButton>
      </div>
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
    </template>
  </ElDrawer>
  <TriageDialog ref="dialog" :rows="rows" :candidates="candidates" @saved="saved" />
  <FieldEditor ref="editor" :positions="positions" :candidates="candidates" @saved="saved" />
</template>
<style scoped>
.stock-reference {
  overflow-wrap: anywhere;
  user-select: all;
}
.field {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 18px;
}
.hero {
  border-radius: 16px;
  padding: 24px 32px;
  background:
    linear-gradient(to left, transparent 46%, #d6f9eb 96%) right center/720px 100% no-repeat,
    #d6f9eb url('/brand/inspection.png') right center/auto 140% no-repeat;
}
.title,
.toolbar,
.buttons {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.title h1 {
  font-size: 25px;
  font-weight: 650;
  color: #134737;
}
.hero p {
  margin: 6px 0 14px;
  color: #305b52;
}
.toolbar {
  margin-bottom: 18px;
}
.toolbar > .el-segmented {
  margin-right: auto;
}
.buttons {
  margin-top: 18px;
}
p {
  font-size: 13px;
  color: #576b73;
}
@media (max-width: 760px) {
  .hero {
    padding: 16px;
    background:
      linear-gradient(90deg, #d6f9eb 0%, transparent 64%),
      #d6f9eb url('/brand/inspection.png') 72% center/auto 102% no-repeat;
  }
  .title h1 {
    font-size: 19px;
  }
  .title img {
    width: 35px;
  }
  .toolbar {
    gap: 8px;
  }
}
.hero.triage {
  background:
    linear-gradient(90deg, #d6f9eb, transparent 44%) right center/530px 100% no-repeat,
    #d6f9eb url('/brand/triage.png') right center/auto 100% no-repeat;
}
@media (max-width: 760px) {
  .hero.triage {
    background-size:
      100% 100%,
      auto 84%;
    background-position:
      right center,
      right bottom;
  }
}
</style>
