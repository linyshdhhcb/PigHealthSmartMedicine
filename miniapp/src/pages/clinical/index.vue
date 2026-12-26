<script setup lang="ts">
import { richHtml } from '../../core/richText'
import { ref, computed } from 'vue'
import { onLoad, onShow, onHide, onUnload } from '@dcloudio/uni-app'
import { consultationGuard } from '../../../../shared/consultation'
import {
  downloadPhoto,
  photo,
  box,
  field,
  vet,
  farm,
  refresh,
  scope,
  describe,
  upload,
} from '../../core/session'
import { onlineDecision, owner, transmit } from '../../core/field'
import { uuid, type Draft, RequestError } from '../../core/outbox'
type Summary = {
  files?: { id: string }[]
  consultationId?: string
  id: string
  caseNo: string
  rowVersion: number
}
type Case = Summary & {
  reviews?: {id:string; roundNo:number; reviewedAt:string; decision:string;
    findings:string; remaining:string; nextSteps:string}[]
  owner: boolean
  roundNo: number
  phase: string
  vet: string
  sources?: {
    description: string
    pen: string
    batch: string
    inspectionNotes: string
    supplements: string
  }[]
  notes: {
    currentConfirmation?: boolean
    author: string
    body: string
    kind: string
    needsReview: boolean
    createdAt: string
  }[]
  consultations: { purpose: string; active: boolean }[]
  plans?: {
    followUpDueAt?: string
    additionalTasks?: { ordinal: number; content: string }[]
    revision: number
    status: string
    content: string
  }[]
}
type Task = Summary & {
  worker: boolean
  revision: number
  ordinal: number
  status: string
  workStatus: string
  validPosition: boolean
  planStatus: string
  house: string
  batch: string
  pen: string
  dueAt: string
  content: string
  feedbackRequired: string
  records: {
    id: string
    author: string
    occurredAt: string
    result: string
    completedItems: string
    actualTarget: string
    verificationStatus: string
    action: string
  }[]
}
const labels: Record<string, string> = {
  PENDING: '待执行',
  STARTED: '执行中',
  CANCELLED: '已撤销',
  BLOCKED: '受阻',
  PAUSED: '已暂停',
  DONE: '已完成',
  UNASSIGNED: '待分派',
  LATE: '历史补传',
  COMPLETE: '全部完成',
  PARTIAL: '部分完成',
  BLOCK: '受阻',
  START: '开始',
  TERMINATE: '终止',
  ASSIGN: '分派',
  FACT: '事实',
  OPINION: '会诊意见',
  CONFIRMATION: '专业确认',
  QUESTION: '问题',
  AI_DRAFT: '助手草稿',
  VERIFIED: '已核实',
}
const initial = scope.value
const active = computed(() => scope.value === initial && !!farm.value)
const cases = ref<Case[]>([]),
  tasks = ref<Task[]>([]),
  record = ref<Case>(),
  task = ref<Task>(),
  busy = ref(false),
  error = ref(''),
  clinical = ref(false)
const current = computed(
  () =>
    task.value?.validPosition &&
    task.value.planStatus === 'ACTIVE' &&
    !['CANCELLED', 'DONE'].includes(task.value.status),
)
const body = ref(''),
  target = ref(''),
  items = ref(''),
  reason = ref(''),
  day = ref(''),
  time = ref(''),
  files = ref<string[]>([])
const locked = ref(false)
const offlineSave = ref(false)
const savedLocally = ref(false)
function viewDrafts() {
  uni.navigateTo({ url: '/pages/work/index?mode=drafts' })
}
let visible = true
let resume = false
function showPhoto(id: string) {
  const view = generation
  const source = task.value
  if (!source) return
  run(() => photo(id, () => active.value && view === generation && source === task.value))
}
function run(action: () => Promise<void>, localOnly = false) {
  if (busy.value || !active.value || !visible || (locked.value && !(localOnly && offlineSave.value)))
    return
  busy.value = true
  error.value = ''
  action()
    .catch((e) => (error.value = describe(e)))
    .finally(() => {
      busy.value = false
      void resumePage()
    })
}
function reset() {
  body.value = target.value = items.value = reason.value = ''
  files.value = []
  guestPhoto.value = ''
  const now = new Date()
  const local = new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString()
  day.value = local.slice(0, 10)
  time.value = local.slice(11, 16)
}
const guestPhoto = ref('')
let generation = 0
const guard = consultationGuard(
  (path) => (active.value ? field(path) : Promise.reject()),
  () => {
    clearCase()
    error.value = '病例或会诊授权已失效或无法核实，请刷新病例列表'
  },
)
const followUps = computed(() => {
  const c = record.value
  if (!c?.owner) return []
  return [...(c.reviews ?? [])].sort((a,b)=>Date.parse(b.reviewedAt)-Date.parse(a.reviewedAt))
})
const reviewOnly = ref(false)
const caseRows = computed(() => reviewOnly.value
  ? cases.value.filter(row => row.owner && row.phase === 'REVIEW')
  : cases.value)
function clearCase() {
  generation++
  guard.stop()
  cases.value = []
  record.value = undefined
  if (clinical.value) reset()
}
async function readCase(id: string) {
  const start = ++generation
  const selected = cases.value.find((row) => row.id === id)
  const invitation = selected?.consultationId
  const value = await field<Case>('/cases/' + id)
  if (!active.value || start !== generation) return
  if (value.id !== id || value.owner !== selected?.owner || value.consultationId !== invitation) {
    clearCase()
    throw Error('会诊邀请已变化，请重新选择病例')
  }
  if (!(await guard.begin(id, value.consultationId, value.owner))) return
  if (active.value && start === generation) record.value = value
}
function casePhoto(id: string) {
  const c = record.value
  const visible = () => active.value && !!c && record.value === c && guard.valid()
  if (!visible()) return
  run(async () => {
    const path = await downloadPhoto(id)
    if (visible()) guestPhoto.value = path
  })
}
async function list() {
  savedLocally.value = false
  const start = ++generation
  guard.stop()
  task.value = undefined
  record.value = undefined
  reset()
  if (clinical.value) {
    const result = await field<Case[]>('/casebook')
    if (start === generation && active.value) cases.value = result
  } else {
    const result = await field<Task[]>('/care-tasks')
    if (start === generation && active.value) tasks.value = result
  }
}
function open(id: string) {
  run(async () => {
    reset()
    if (clinical.value) await readCase(id)
    else task.value = await field<Task>('/care-tasks/' + id)
  })
}
function assistant() {
  if (record.value?.owner && guard.valid())
    uni.navigateTo({ url: '/pages/assistant/index?caseId=' + record.value.id })
}
function start() {
  run(async () => {
    const t = task.value!
    task.value = undefined
    tasks.value = []
    const verified = await onlineDecision(initial, '/care-tasks/' + t.id + '/start', t.rowVersion)
    if (!active.value || !verified) return
    task.value = verified as Task
    reset()
  })
}
function picture() {
  run(async () => {
    files.value.push(await upload())
  })
}
function submit(action: string, now: boolean) {
  const offline = locked.value
  if (offline && (now || clinical.value || !offlineSave.value || !task.value?.worker)) return
  if (!actions.value.includes(action)) return
  const view = generation
  run(async () => {
    const c = record.value,
      t = task.value
    const subject = c ?? t!
    if (action !== 'BLOCK' && !body.value.trim()) throw Error('请填写记录内容')
    let path = '',
      payload: Record<string, unknown> = {}
    if (c) {
      path = '/cases/' + c.id + '/notes'
      payload = {
        kind: c.owner ? 'FACT' : 'OPINION',
        body: body.value.trim(),
        ...(c.owner ? {} : { consultationId: c.consultationId }),
      }
    } else if (t) {
      if (!items.value.trim() || !target.value.trim() || (action === 'BLOCK' && !reason.value.trim()))
        throw Error('请核对对象、完成项和受阻原因')
      const occurred = new Date(day.value + 'T' + time.value + ':00')
      if (Math.floor(occurred.getTime() / 60000) === Math.floor(Date.now() / 60000))
        occurred.setTime(Date.now())
      if (!Number.isFinite(occurred.getTime()) || occurred.getTime() > Date.now())
        throw Error('请核对实际发生时间')
      path =
        '/care-tasks/' +
        t.id +
        '/' +
        (action === 'BLOCK' ? 'block' : action === 'LATE' ? 'late-feedback' : 'executions')
      payload = {
        actualTarget: target.value.trim(),
        completedItems: items.value.trim(),
        result: body.value.trim(),
        reason: reason.value.trim(),
        occurredAt: occurred.toISOString(),
        complete: action === 'COMPLETE',
        attachmentIds: files.value,
      }
    }
    const title = labels[action] + ' · ' + subject.caseNo
    if (
      !(
        await uni.showModal({
          title: labels[action],
          content: offline
            ? '当前无法核对任务，仅按原版本保存至本机 24 小时。联网后请核对草稿，不会自动提交。'
            : subject.caseNo + (now ? '，确认提交？' : '，保存至本机 24 小时？'),
        })
      ).confirm
    )
      return
    if (
      locked.value !== offline ||
      view !== generation ||
      !visible ||
      !active.value ||
      c !== record.value ||
      t !== task.value ||
      (c && !guard.valid())
    )
      return
    const draft: Draft = {
      ...owner(initial),
      key: uuid(),
      kind: 'command',
      state: 'draft',
      title,
      path,
      payload,
      version: subject.rowVersion,
      saved: Date.now(),
    }
    box.save(draft)
    guard.stop()
    task.value = undefined
    record.value = undefined
    reset()
    tasks.value = []
    cases.value = []
    if (now) {
      try {
        await transmit(draft)
      } catch (e) {
        throw Error(describe(e) + '。请返回工作页，在草稿中核对提交结果。')
      }
    }
    if (!now) {
      offlineSave.value = false
      savedLocally.value = true
      error.value = ''
      return
    }
    uni.showToast({ title: '服务端已接收' })
    await list()
  }, offline)
}
const actions = computed(() => {
  if (record.value)
    return record.value.phase === 'CLOSED' ? [] : [record.value.owner ? 'FACT' : 'OPINION']
  const t = task.value
  if (!t?.worker) return []
  if (!current.value) return ['LATE']
  if (t.status === 'STARTED') return ['PARTIAL', 'COMPLETE', 'BLOCK']
  return t.status === 'PENDING' ? ['BLOCK'] : []
})
onLoad((q) => {
  clinical.value = q?.mode === 'cases' && !!vet.value
  run(async () => {
    if (!q?.id) return list()
    if (clinical.value) {
      await list()
      if (!active.value || !visible) return
      const c = cases.value.find((x) => x.id === q.id || x.consultationId === q.id)
      if (!c) throw Error('病例不可用或会诊已结束')
      await readCase(c.id)
    } else {
      // The detail endpoint checks farm and task access. Fetch the list only on return.
      const id = q.id
      if (!/^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(id))
        throw Error('任务编号无效')
      reset()
      const start = ++generation
      const current = await field<Task>('/care-tasks/' + id)
      if (!visible || !active.value || start !== generation) return
      if (current.id !== id) throw Error('任务已变化，请重新选择')
      task.value = current
    }
  })
})
onHide(() => {
  visible = false
  locked.value = true
  resume = true
  tasks.value = []
  clearCase()
})
onUnload(() => {
  visible = false
  resume = false
  locked.value = true
  clearCase()
  task.value = undefined
  tasks.value = []
  reset()
})
onShow(() => {
  visible = true
  void resumePage()
})
function retryResume() {
  error.value = ''
  resume = true
  void resumePage()
}
// The native photo picker can resume this page while upload() is still pending.
async function resumePage() {
  if (!visible || !resume || busy.value || !active.value) return
  resume = false
  offlineSave.value = false
  busy.value = true
  const start = generation
  const currentView = () => visible && active.value && start === generation
  try {
    await refresh()
    if (!currentView()) return
    const old = task.value
    if (!old) {
      await list()
      if (visible && !resume && active.value) locked.value = false
      return
    }
    const latest = await field<Task>('/care-tasks/' + old.id)
    if (!currentView()) return
    if (
      latest.id !== old.id ||
      latest.rowVersion !== old.rowVersion ||
      latest.worker !== old.worker ||
      latest.revision !== old.revision ||
      latest.planStatus !== old.planStatus ||
      latest.status !== old.status ||
      latest.validPosition !== old.validPosition
    ) {
      task.value = undefined
      reset()
      error.value = '执行授权、方案或位置已变化，请刷新列表并重新核对'
    } else task.value = latest
    locked.value = false
  } catch (e) {
    if (!visible || resume) return
    error.value = describe(e)
    offlineSave.value =
      !clinical.value && !!task.value?.worker && (!(e instanceof RequestError) || e.status >= 500)
    if (e instanceof RequestError && [401, 403, 404].includes(e.status)) {
      task.value = undefined
      tasks.value = []
      reset()
      locked.value = false
    }
  } finally {
    busy.value = false
    if (resume && visible) void resumePage()
  }
}
</script>
<template>
  <view class="screen">
    <view v-if="!active" class="warning">访问权限已变化，请返回首页</view>
    <view v-else-if="savedLocally && !busy" class="card">
      <view>已保存到本机，尚未提交。请在 24 小时内联网核对。</view>
      <button @tap="viewDrafts">查看草稿与补传</button>
      <button @tap="locked ? retryResume() : run(list)">重新加载列表</button>
    </view>
    <view v-else-if="locked" class="card">
      <view v-if="busy" class="muted">正在核对当前权限和任务…</view>
      <template v-else>
        <view class="warning">{{ error || '请联网核对当前权限和任务' }}</view>
        <button @tap="retryResume">重新核对</button>
        <template v-if="offlineSave && actions.length">
          <view class="muted">仅保存此前已发生的事实，不能据此继续执行。请确认反馈类型。</view>
          <button v-for="a in actions" :key="a" @tap="submit(a, false)">
            仅存草稿 · {{ labels[a] }}
          </button>
        </template>
      </template>
    </view>
    <template v-else>
      <view class="line"
        ><view class="grow heading">{{ clinical ? '病例与会诊' : '方案执行' }}</view
        ><button size="mini" :disabled="busy" @tap="run(list)">
          {{ task || record ? '返回列表' : '刷新' }}
        </button></view
      >
      <view v-if="error" class="warning">{{ error }}</view>
      <view v-if="busy" class="muted">处理中…</view>
      <view v-if="record" class="card">
        <view class="heading">{{ record.caseNo }} · 第 {{ record.roundNo }} 轮</view>
        <view>{{ record.owner ? '责任兽医' : '受邀会诊' }} · {{ record.vet }}</view>
        <button v-for="(f, i) in record.files" :key="f.id" @tap="casePhoto(f.id)">
          现场照片 {{ i + 1 }}
        </button>
        <view v-if="guestPhoto">
          <image :src="guestPhoto" mode="widthFix" style="width: 100%" />
          <button size="mini" @tap="guestPhoto = ''">收起照片</button>
        </view>
        <view v-for="(s, i) in record.sources" :key="i" class="card"
          >{{ s.batch }} · {{ s.pen }}<view>{{ s.description }}</view
          ><view>{{ s.inspectionNotes }}</view
          ><view>{{ s.supplements }}</view></view
        >
        <view v-for="(c, i) in record.consultations" :key="i"
          >{{ c.active ? '会诊中' : '已结束' }} · {{ c.purpose }}</view
        >
        <view v-for="(n, i) in record.notes" :key="i" class="card"
          ><view class="muted"
            >{{ labels[n.kind]
            }}{{
              n.kind === 'CONFIRMATION' ? (n.currentConfirmation ? ' · 当前依据' : ' · 历史确认') : ''
            }}
            · {{ n.author }} · {{ new Date(n.createdAt).toLocaleString() }}</view
          ><view v-if="n.needsReview" class="warning">来源已变更，待复核</view><rich-text v-if="n.kind === 'OPINION' || n.kind === 'QUESTION'" :nodes="richHtml(n.body)" /><view v-else>{{ n.body }}</view></view
        >
        <view v-if="record.owner && record.phase === 'REVIEW'" class="warning">待复查 · 请在 Web 核实执行反馈并记录复查决定。</view>
        <view v-for="r in followUps" :key="r.id" class="card">
          <view>第 {{r.roundNo}} 轮复查 · {{r.decision==='READY'?'可结案':'继续跟进'}}</view>
          <view class="muted">{{new Date(r.reviewedAt).toLocaleString()}}</view>
          <view>复查结果 · {{r.findings}}</view>
          <view>遗留事项 · {{r.remaining}}</view>
          <view>后续安排 · {{r.nextSteps}}</view>
        </view>
        <view v-for="p in record.plans" :key="p.revision"
          ><view v-if="p.status === 'ACTIVE'"
            >生效方案 V{{ p.revision }} · 任务 1 · {{ p.content
            }}<view v-if="record.owner && p.followUpDueAt">计划复查 · {{new Date(p.followUpDueAt).toLocaleString()}}</view>
            <view v-for="step in p.additionalTasks" :key="step.ordinal"
              >任务 {{ step.ordinal }} · {{ step.content }}</view
            ></view
          ></view
        >
        <button v-if="record.owner && record.phase !== 'CLOSED'" @tap="assistant">进入病例助手</button
        ><view class="muted">专业确认、方案签发与正式复查请在 Web 办理。</view>
      </view>
      <view v-else-if="task" class="card">
        <view class="heading">{{ task.caseNo }} · V{{ task.revision }} · 任务 {{ task.ordinal }}</view>
        <view>{{ task.house }} · {{ task.pen }} · {{ task.batch }}</view>
        <view class="muted"
          >{{ labels[task.status] }} · 截止 {{ new Date(task.dueAt).toLocaleString() }}</view
        >
        <view v-if="!current" class="warning"
          >任务已结束或执行条件变化。仅可补录既往事实，不可据此继续执行。</view
        >
        <template v-else
          ><view>{{ task.content }}</view
          ><view>{{ task.feedbackRequired }}</view></template
        >
        <button v-for="(f, i) in task.files" :key="f.id" @tap="showPhoto(f.id)">
          执行照片 {{ i + 1 }}
        </button>
        <view v-for="(r, i) in task.records" :key="i" class="card">
          <view class="muted"
            >{{ labels[r.action] }} · {{ r.author }} · {{ new Date(r.occurredAt).toLocaleString() }}</view
          >
          <view>{{ r.actualTarget }} {{ r.completedItems }} {{ r.result }}</view>
          <view v-if="r.action === 'LATE'">{{
            r.verificationStatus === 'VERIFIED' ? '已核实' : '待兽医核实'
          }}</view>
        </view>
        <button
          v-if="task.worker && current && task.status === 'PENDING'"
          type="primary"
          :disabled="busy"
          @tap="start"
        >
          开始执行
        </button>
      </view>
      <template v-else-if="clinical">
        <view class="line"><text class="grow">仅看本人待复查</text><switch :checked="reviewOnly" @change="reviewOnly = !reviewOnly"/></view>
        <view v-if="reviewOnly && !busy && !error && !caseRows.length" class="muted">暂无待复查病例</view>
        <view v-for="c in caseRows" :key="c.id" class="card" @tap="open(c.id)"
          >{{ c.caseNo }} · {{ c.owner ? '负责病例' : '受邀会诊'
          }}<view class="muted"
            >第 {{ c.roundNo }} 轮 · {{ c.vet }} {{ c.phase === 'CLOSED' ? '已结案' : '' }}</view
          ></view
        >
      </template>
      <template v-else>
        <view v-for="t in tasks" :key="t.id" class="card" @tap="open(t.id)"
          >{{ t.caseNo }} · V{{ t.revision }} · 任务 {{ t.ordinal }} ·
          {{ labels[t.workStatus === 'UNASSIGNED' ? 'UNASSIGNED' : t.status]
          }}<view class="muted">{{ t.house }} · {{ t.pen }} · {{ t.batch }}</view></view
        >
      </template>
      <view
        v-if="!busy && !error && !record && !task && !(clinical ? cases.length : tasks.length)"
        class="card muted"
        >暂无记录</view
      >
      <view v-if="actions.length" class="card">
        <template v-if="task">
          <view>实际发生时间</view>
          <view class="line"
            ><picker class="grow" mode="date" :value="day" @change="day = $event.detail.value">{{
              day
            }}</picker
            ><picker class="grow" mode="time" :value="time" @change="time = $event.detail.value">{{
              time
            }}</picker></view
          >
          <input v-model="target" :maxlength="240" placeholder="实际栏位和批次" />
          <textarea v-model="items" :maxlength="1000" placeholder="已完成项目，未完成请说明" />
          <input v-if="current" v-model="reason" :maxlength="240" placeholder="受阻时填写原因" />
          <button :disabled="busy || files.length >= 6" @tap="picture">
            添加现场照片（{{ files.length }}/6）
          </button>
        </template>
        <textarea
          v-model="body"
          :maxlength="record ? 2000 : 1000"
          :placeholder="record ? (record.owner ? '追加现场事实或复查反馈' : '填写会诊意见') : '执行结果'"
        />
        <view v-for="a in actions" :key="a" class="line"
          ><button class="grow" type="primary" :disabled="busy" @tap="submit(a, true)">
            {{ labels[a] }}</button
          ><button :disabled="busy" @tap="submit(a, false)">草稿 · {{ labels[a] }}</button></view
        >
      </view>
    </template>
  </view>
</template>
