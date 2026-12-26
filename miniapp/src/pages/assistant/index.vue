<script setup lang="ts">
import { RequestError } from '../../core/outbox'
import { richHtml } from '../../core/richText'
import { computed, ref } from 'vue'
import { onLoad, onHide, onShow, onUnload } from '@dcloudio/uni-app'
import { farm, field, describe, scope, refresh } from '../../core/session'
type Source = {
  title: string
  revision: number
  retrieval?: string
  ordinal: number
  body: string
  ranges: string | { pdfPage?: number; markdownStart: number; markdownEnd: number }[]
  archived?: boolean
  expired?: boolean
  facts?: string
  asOf?: string
  changed?: boolean
  house?: string
  caseNo?: string
}
type Entry = {
  id: string
  title: string
  aliases: string
  category: string
  summary: string
  cautions: string
  valid: boolean
  evidence: string
  revision: number
}
type Thread = { id: string; title: string; caseId?: string; publicOnly: boolean; windowDays?: number }
type Message = {
  sequence: number
  stage?: string
  replyTo?: string
  chatLabel?: string
  embeddingLabel?: string
  rerankLabel?: string
  id: string
  role: string
  body: string
  hidden: boolean
  status: string
  warnings: string
  citationKeys: string
  runId: string
  errorCode: string
}
type Profile = { id: string; purpose: string; permittedScope: string; title: string; revision: number }
const initial = scope.value
const visible = ref(true),
  active = computed(() => scope.value === initial && !!farm.value && visible.value)
const tabs = ['问答', '疾病', '兽药'],
  tab = ref(0),
  error = ref(''),
  receipt = ref<'unknown' | 'accepted' | ''>(''),
  busy = ref(false),
  search = ref(''),
  question = ref(''),
  title = ref(''),
  reference = ref<Source>(),
  entry = ref<Entry>(),
  caseId = ref('')
const threads = ref<Thread[]>([]),
  thread = ref<Thread>(),
  messages = ref<Message[]>([]),
  entries = ref<Entry[]>([]),
  models = ref<Profile[]>([])
const types = ['CHAT', 'EMBEDDING', 'RERANK'],
  names = ['对话', '嵌入', '重排'],
  fallback = ['仅展示原文', '仅关键词', '保留融合排序']
const choice = ref([0, 0, 0])
const scopeName = computed(() =>
  thread.value?.caseId ? 'CLINICAL' : thread.value?.publicOnly ? 'PUBLIC' : 'FARM',
)
const options = computed(() =>
  types.map((p, i) => [
    { id: '', label: fallback[i] },
    ...models.value
      .filter((m) => m.purpose === p && m.permittedScope === scopeName.value)
      .map((m) => ({ id: m.id, label: m.title + ' V' + m.revision })),
  ]),
)
const sendingNotice = computed(() => {
  const [chat, embedding, rerank] = choice.value
  if (!chat && !embedding && !rerank) return '仅在授权资料中按关键词检索，不向外部模型发送内容。'
  const context = thread.value?.caseId
    ? '临床授权服务'
    : thread.value?.publicOnly ? '公共服务，请勿输入猪场或病例信息' : '本场授权服务，请勿输入个人信息'
  const inputs = ['本轮问题']
  if (!thread.value?.windowDays && !thread.value?.caseId) inputs.push('可能用于消解指代的历史问题')
  if (chat || rerank) inputs.push('命中的资料片段')
  if (chat && thread.value?.caseId) inputs.push('病例结构化摘要')
  if (chat && thread.value?.windowDays) inputs.push('授权范围内的上报统计')
  return '所选模型使用' + context + '。可能发送' + inputs.join('、') + '。取消全部模型选择可仅查原文。'
})
const matching = computed(() =>
  entries.value.filter((x) => (x.title + x.category + x.aliases).includes(search.value.trim())),
)
const endpoint = computed(() => (tab.value === 1 ? '/diseases' : '/medicines'))
const evidence = computed<Source[]>(() => JSON.parse(entry.value?.evidence || '[]'))
const pending = computed(() => messages.value.find((m) => ['QUEUED', 'RUNNING'].includes(m.status)))
const facts = computed(() => JSON.parse(reference.value?.facts || '{}'))
const citationWarning = computed(() => {
  const source = reference.value
  if (source?.expired) return '资料已过期，仅供回看，不能用于新病例草稿。'
  return source?.archived || source?.changed ? '历史快照，内容已变化，请核对最新记录。' : ''
})
const channels: Record<string, string> = {
  BM25: '关键词命中',
  VECTOR: '向量命中',
  BOTH: '关键词与向量均命中',
}
const cursors = ref<number[]>([])
const earlier = computed(() => (messages.value[0]?.sequence || 1) > 1)
function pageQuery() {
  const before = cursors.value[cursors.value.length - 1]
  return '/messages?limit=40' + (before ? '&beforeSequence=' + before : '')
}
const hints: Record<string, string> = {
  CLARIFY_OBJECT: '请补充要核对的对象，如批次编号或资料全名。同名对象请补充舍栏。',
  CLARIFY_TIME: '请补充时间范围。统计窗口不同请新建相应范围的会话。',
  CLARIFY_SCOPE: '请说明要查哪一类资料或哪个授权范围。切换范围请新建会话。',
  EVIDENCE_CONFLICT: '资料结论存在冲突。请逐项比较下方原文的版本、适用对象和日期，交由兽医复核。',
  INVALID_EVIDENCE: '结论缺少对应依据。本轮未保存生成正文，请分别核对业务快照和资料原文。',
  CONTEXT_REDUCED: '为适应模型输入上限，已减少早期问题或低排名资料。请核对本轮引用。',
  GENERATING: '正在等待模型生成并核验引用…',
  RETRIEVING: '正在检索授权资料…',
  PARTIAL_INDEX: '部分资料仅用关键词检索',
  NO_MATCHING_INDEX: '缺少匹配的向量索引，使用关键词',
  EMBEDDING_UNAVAILABLE: '嵌入不可用，使用关键词',
  RERANK_UNAVAILABLE: '重排不可用，保留融合排序',
  INSUFFICIENT_EVIDENCE: '可用依据不足',
  MODEL_INPUT_LIMIT: '本轮必要依据超出模型上限。请查看原文，缩小问题范围或选择其他模型。',
  MODEL_INCOMPLETE: '模型未生成完整回答，请核对已有依据或缩小提问范围。',
  MODEL_FILTERED: '模型拒答或内容被过滤，请核对原文并交由专业人员判断。',
  MODEL_TIMEOUT: '生成超时，可查看已有依据或重新提问',
  PROFILE_DISABLED: '模型已停用',
  EVIDENCE_CHANGED: '依据有变化，请重新提问',
  ACCESS_CHANGED: '权限变化，请刷新',
}
function ranges(s: Source) {
  const list = typeof s.ranges === 'string' ? JSON.parse(s.ranges) : s.ranges
  return list
    ?.map((r: { pdfPage?: number; markdownStart: number; markdownEnd: number }) =>
      r.pdfPage ? '第 ' + r.pdfPage + ' 页' : '正文 ' + r.markdownStart + '–' + r.markdownEnd,
    )
    .join('、')
}
function keys(m: Message) {
  return (m.citationKeys || '').split(',').filter(Boolean)
}
function warnings(m: Message) {
  return (JSON.parse(m.warnings || '[]') as string[]).map((x) => hints[x] || x).join(' · ')
}
let previousSequence = 0
let timer: ReturnType<typeof setTimeout> | undefined,
  epoch = 0
async function run(action: (current: () => boolean) => Promise<void>) {
  if (!active.value || busy.value) return
  busy.value = true
  error.value = ''
  const generation = epoch
  try {
    await action(() => generation === epoch && active.value)
  } catch (e) {
    if (generation === epoch) {
      const denied = e instanceof RequestError && e.status >= 400 && e.status < 500
      if (denied) receipt.value = ''
      error.value = receipt.value === 'accepted'
        ? '问题已提交，暂时无法读取回答。请重新加载本次会话。'
        : receipt.value === 'unknown'
          ? '未收到提交回执，请先核对本次会话，避免重复提问。'
          : describe(e)
      messages.value = []
      reference.value = undefined
    }
  } finally {
    if (generation === epoch) {
      busy.value = false
      schedule()
    }
  }
}
function schedule() {
  clearTimeout(timer)
  if (active.value && pending.value && !reference.value)
    timer = setTimeout(() => run(async current => {
      const item = pending.value
      if (!item) return
      const update = await field<Message>('/answer-runs/' + item.runId)
      if (!current() || item.runId !== pending.value?.runId) return
      if (update.id !== item.id || update.runId !== item.runId || update.hidden ||
          !['RUNNING', 'QUEUED'].includes(update.status)) {
        await history()
      } else {
        item.status = update.status
        item.stage = update.stage
      }
    }), 1800)
}
function retry() {
  if (!receipt.value || !thread.value) return run(() => load(tab.value))
  return run(history)
}
async function history() {
  const t = thread.value
  if (!t) return
  const generation = epoch
  const data = await field<Message[]>('/conversations/' + t.id + pageQuery())
  if (epoch !== generation || !active.value || t.id !== thread.value?.id) return
  messages.value = data
  if (receipt.value === 'unknown' && data.some(m =>
    m.sequence > previousSequence && m.role === 'USER' && !m.hidden && m.body === question.value.trim(),
  )) {
    question.value = ''
  }
  receipt.value = ''
}
function page(older: boolean) {
  if (pending.value || busy.value || !thread.value) return
  if (older && earlier.value) cursors.value.push(messages.value[0].sequence)
  else if (!older) cursors.value.pop()
  else return
  run(history)
}
async function open(t: Thread) {
  choice.value = [0, 0, 0]
  thread.value = t
  cursors.value = []
  question.value = ''
  messages.value = []
  await history()
}
async function load(i: number) {
  clearTimeout(timer)
  receipt.value = ''
  tab.value = i
  thread.value = undefined
  entry.value = undefined
  reference.value = undefined
  messages.value = []
  threads.value = []
  entries.value = []
  search.value = ''
  question.value = ''
  const generation = epoch
  if (i) {
    const data = await field<Entry[]>(endpoint.value)
    if (generation === epoch) entries.value = data
  } else {
    const [list, profiles] = await Promise.all([
      field<Thread[]>('/conversations'),
      field<Profile[]>('/model-profiles'),
    ])
    if (generation !== epoch) return
    threads.value = caseId.value ? list.filter((t) => t.caseId === caseId.value) : list
    models.value = profiles
  }
}
function create(publicOnly: boolean) {
  run(async (current) => {
    if (!title.value.trim()) throw Error('请填写会话标题')
    const id = await field<string>('/conversations', 'POST', {
      title: title.value.trim(),
      publicOnly,
      caseId: caseId.value || null,
      houseId: null,
      windowDays: null,
    })
    if (!current()) return
    title.value = ''
    await load(0)
    if (!current()) return
    const t = threads.value.find((x) => x.id === id)
    if (t) await open(t)
  })
}
function reuse(message: Message) {
  if (question.value || pending.value) return
  const id = thread.value?.id
  if (!id) return
  run(async (current) => {
    const profiles = await field<Profile[]>('/model-profiles')
    if (!current() || thread.value?.id !== id) return
    await history()
    if (!current() || thread.value?.id !== id || question.value || pending.value) return
    const answer = messages.value.find(
      (x) => x.id === message.id && !x.hidden && x.role === 'ASSISTANT' && ['FAILED', 'REFUSED'].includes(x.status),
    )
    const original = messages.value.find(
      (x) => x.id === answer?.replyTo && !x.hidden && x.role === 'USER',
    )
    if (!original?.body) return
    models.value = profiles
    choice.value = [0, 0, 0]
    question.value = original.body
    uni.showToast({ title: '请重新选择模型后提问', icon: 'none' })
  })
}
function ask() {
  run(async (current) => {
    const t = thread.value
    if (!t || pending.value || receipt.value || !question.value.trim()) return
    const [chatProfileId, embeddingProfileId, rerankProfileId] = options.value.map(
      (o, i) => o[choice.value[i]]?.id || null,
    )
    previousSequence = cursors.value.length ? Infinity : (messages.value[messages.value.length - 1]?.sequence ?? 0)
    receipt.value = 'unknown'
    cursors.value = []
    await field('/conversations/' + t.id + '/answers', 'POST', {
      question: question.value.trim(),
      chatProfileId,
      embeddingProfileId,
      rerankProfileId,
    })
    if (!current()) return
    receipt.value = 'accepted'
    question.value = ''
    await history()
  })
}
function stop() {
  run(async (current) => {
    if (pending.value) await field('/answer-runs/' + pending.value.runId + '/cancel', 'POST', {})
    if (current()) await history()
  })
}
function source(id: string, key: string) {
  run(async (current) => {
    const result = await field<Source>('/messages/' + id + '/citations/' + key)
    if (current()) reference.value = result
  })
}
function detail(r: Entry) {
  run(async (current) => {
    const result = await field<Entry>(endpoint.value + '/' + r.id)
    if (current()) entry.value = result
  })
}
function back() {
  if (reference.value) {
    reference.value = undefined
    schedule()
  } else if (entry.value) entry.value = undefined
  else run(() => load(tab.value))
}
function choose(i: number, e: { detail: { value: number | string } }) {
  choice.value[i] = Number(e.detail.value)
}
let interruptedThread = ''
function hide() {
  interruptedThread = pending.value || receipt.value ? thread.value?.id || '' : ''
  receipt.value = ''
  epoch++
  visible.value = false
  clearTimeout(timer)
  busy.value = false
  models.value = []
  search.value = ''
  reference.value = undefined
  entry.value = undefined
  messages.value = []
  threads.value = []
  entries.value = []
  thread.value = undefined
  question.value = ''
  title.value = ''
}
onLoad((q) => {
  caseId.value = String(q?.caseId || '')
  run(() => load(0))
})
onHide(hide)
onUnload(hide)
onShow(() => {
  if (!visible.value) {
    visible.value = true
    const previous = interruptedThread
    interruptedThread = ''
    run(async (current) => {
      await refresh()
      if (!current()) return
      await load(tab.value)
      if (!current() || !previous) return
      const resumed = threads.value.find(t => t.id === previous)
      if (resumed) await open(resumed)
    })
  }
})
</script>
<template>
  <view class="screen">
    <view v-if="!active" class="warning">请返回首页核对权限</view>
    <template v-else>
      <view class="line"
        ><view class="grow heading">{{ caseId ? '病例辅助核对' : '牧知助手' }}</view
        ><button v-if="reference || thread || entry" size="mini" :disabled="busy" @tap="back">
          返回
        </button></view
      >
      <view v-if="error" class="warning"
        >{{ error }}<button @tap="retry" :disabled="busy">重新加载</button></view
      >
      <view v-if="busy" class="muted">加载中…</view>
      <view v-if="reference" class="card">
        <view v-if="citationWarning" class="warning">{{ citationWarning }}</view>
        <template v-if="reference.facts">
          <view
            >{{ reference.caseNo || reference.house || '已授权范围' }} ·
            {{ new Date(reference.asOf || '').toLocaleString() }}</view
          >
          <view>{{ reference.caseNo ? '关联上报' : '收到上报' }} {{ facts.reports }} 条 · 其中紧急 {{ facts.urgent }} 条</view>
          <template v-if="!reference.caseNo">
            <view class="muted">按接收时间统计，每天按 24 小时滚动计算</view>
            <template v-if="facts.effective != null">
              <view>有效异常 {{ facts.effective }} 条 · 其中紧急 {{ facts.effectiveUrgent }} 条</view>
              <view>已撤销 {{ facts.withdrawn }} 条 · 重复关联 {{ facts.duplicate }} 条</view>
            </template>
            <view v-else class="muted">历史快照未区分撤销与重复</view>
            <view>待分派 {{ facts.unassigned }} 条 · 已关闭 {{ facts.closed }} 条</view>
          </template>
          <view v-if="reference.caseNo"
            >第 {{ facts.round }} 轮 · 关联巡检 {{ facts.inspectionReports }} 条</view
          >
          <view v-else
            >近 {{ facts.days }} 天 · 待接诊 {{ facts.waiting }} 条 · 已建案 {{ facts.inCase }} 条</view
          >
        </template>
        <template v-else
          ><view class="heading">{{ reference.title }} · V{{ reference.revision }}</view
          ><view v-if="channels[reference.retrieval || '']" class="muted">{{
            channels[reference.retrieval || '']
          }}</view
          ><view class="muted">分块 {{ reference.ordinal + 1 }} · {{ ranges(reference) }}</view
          ><text selectable>{{ reference.body }}</text></template
        >
      </view>
      <view v-else-if="entry" class="card">
        <view class="heading">{{ entry.title }} · V{{ entry.revision }}</view>
        <view v-if="!entry.valid" class="warning">依据待重新核对</view>
        <template v-else
          ><rich-text :nodes="richHtml(entry.summary)" />
          <view class="warning"><rich-text :nodes="richHtml(entry.cautions)" /></view>
          <button v-for="(s, i) in evidence" :key="i" @tap="reference = s">
            查看原文 · {{ s.title }}
          </button></template
        >
      </view>
      <template v-else-if="thread">
        <view
          >{{ thread.title }} ·
          {{
            thread.caseId
              ? '授权病例'
              : thread.publicOnly
                ? '公开资料'
                : thread.windowDays
                  ? '业务统计'
                  : '猪场资料'
          }}</view
        >
        <view class="muted">回答仅供查证，请核对原文。专业判断与签发由兽医完成。</view>
        <view v-if="earlier || cursors.length" class="line">
          <button v-if="earlier" size="mini" :disabled="busy || !!pending" @tap="page(true)">更早消息</button>
          <button v-if="cursors.length" size="mini" :disabled="busy" @tap="page(false)">较新消息</button>
        </view>
        <view v-for="m in messages" :key="m.id" class="card">
          <view class="muted">{{ m.role === 'USER' ? '我' : '牧知助手' }}</view>
          <view v-if="m.hidden">资料已撤回或权限变更，内容已隐藏。</view>
          <template v-else>
            <view v-if="m.status === 'QUEUED' || m.status === 'RUNNING'">{{ m.status === 'QUEUED' ? '排队中…' : hints[m.stage || 'RETRIEVING'] }}</view>
            <view v-else-if="m.status === 'CANCELLED'">本次回答已停止</view>
            <view v-else-if="m.status === 'FAILED' || m.status === 'REFUSED'" class="warning">{{
              hints[m.errorCode] || '回答未完成，请核对资料与模型'
            }}</view>
            <text v-else selectable>{{ m.body }}</text>
            <view v-if="m.role === 'ASSISTANT'" class="muted"
              >所选对话 · {{ m.chatLabel || '仅查资料' }}　嵌入 ·
              {{ m.embeddingLabel || '仅关键词' }}　重排 · {{ m.rerankLabel || '未启用' }}</view
            >
            <button
              v-if="(m.status === 'FAILED' || m.status === 'REFUSED') && m.replyTo"
              size="mini"
              :disabled="busy || !!pending || !!question"
              @tap="reuse(m)"
            >
              {{ m.status === 'REFUSED' ? '补充原问题' : '填入原问题并重选模型' }}
            </button>
            <view v-if="warnings(m)" class="warning">{{ warnings(m) }}</view>
            <button v-for="key in keys(m)" :key="key" size="mini" @tap="source(m.id, key)">
              查看依据 {{ key }}
            </button>
          </template></view
        >
        <button v-if="pending" :disabled="busy" @tap="stop">停止生成</button>
        <view v-else class="card">
          <picker
            v-for="(name, i) in names"
            :key="name"
            :range="options[i]"
            range-key="label"
            :value="choice[i]"
            @change="choose(i, $event)"
            >{{ name }} · {{ options[i][choice[i]].label }}</picker
          >
          <view class="muted">{{ sendingNotice }}</view>
          <textarea
            v-model="question"
            :disabled="busy || !!receipt"
            :maxlength="1000"
            placeholder="请描述需要核对的问题，避免填写个人信息"
          />
          <button type="primary" :disabled="busy || !!receipt || !question.trim()" @tap="ask">提问</button>
        </view>
      </template>
      <template v-else>
        <image class="hero" src="/static/muzhi/knowledge.jpg" mode="aspectFill" />
        <view v-if="!caseId" class="line"
          ><button
            v-for="(label, i) in tabs"
            :key="label"
            class="grow"
            :type="i === tab ? 'primary' : 'default'"
            @tap="run(() => load(i))"
          >
            {{ label }}
          </button></view
        >
        <template v-if="tab === 0">
          <view class="card"
            ><input v-model="title" :maxlength="80" placeholder="新会话标题" />
            <button type="primary" :disabled="busy || !title.trim()" @tap="create(false)">
              {{ caseId ? '使用当前病例快照' : '新建猪场问答' }}
            </button>
            <button v-if="!caseId" :disabled="busy || !title.trim()" @tap="create(true)">
              仅使用公开资料
            </button></view
          >
          <view v-for="t in threads" :key="t.id" class="card" @tap="run(() => open(t))">{{
            t.title
          }}</view>
        </template>
        <template v-else>
          <input v-model="search" placeholder="按名称、别名、类别搜索" />
          <view v-for="r in matching" :key="r.id" class="card" @tap="detail(r)"
            >{{ r.title }} · {{ r.category }}<view v-if="!r.valid" class="muted">依据待复核</view></view
          >
          <view v-if="!busy && !matching.length" class="muted">暂无可用条目</view>
        </template>
      </template>
    </template>
  </view>
</template>
