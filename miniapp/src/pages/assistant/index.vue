<script setup lang="ts">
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
const hints: Record<string, string> = {
  PARTIAL_INDEX: '部分资料仅用关键词检索',
  NO_MATCHING_INDEX: '缺少匹配的向量索引，使用关键词',
  EMBEDDING_UNAVAILABLE: '嵌入不可用，使用关键词',
  RERANK_UNAVAILABLE: '重排不可用，保留融合排序',
  INSUFFICIENT_EVIDENCE: '可用依据不足',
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
      error.value = describe(e)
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
  if (active.value && pending.value && !reference.value) timer = setTimeout(() => run(history), 1800)
}
async function history() {
  const t = thread.value
  if (!t) return
  const generation = epoch
  const data = await field<Message[]>('/conversations/' + t.id + '/messages')
  if (epoch === generation) messages.value = data
}
async function open(t: Thread) {
  choice.value = [0, 0, 0]
  thread.value = t
  question.value = ''
  messages.value = []
  await history()
}
async function load(i: number) {
  clearTimeout(timer)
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
      (x) => x.id === message.id && !x.hidden && x.role === 'ASSISTANT' && x.status === 'FAILED',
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
    if (!t || pending.value || !question.value.trim()) return
    const [chatProfileId, embeddingProfileId, rerankProfileId] = options.value.map(
      (o, i) => o[choice.value[i]]?.id || null,
    )
    await field('/conversations/' + t.id + '/answers', 'POST', {
      question: question.value.trim(),
      chatProfileId,
      embeddingProfileId,
      rerankProfileId,
    })
    if (!current()) return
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
function hide() {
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
    run(async (current) => {
      await refresh()
      if (current()) await load(tab.value)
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
        >{{ error }}<button @tap="run(() => load(tab))">重新加载</button></view
      >
      <view v-if="busy" class="muted">加载中…</view>
      <view v-if="reference" class="card">
        <view v-if="citationWarning" class="warning">{{ citationWarning }}</view>
        <template v-if="reference.facts">
          <view
            >{{ reference.caseNo || reference.house || '已授权范围' }} ·
            {{ new Date(reference.asOf || '').toLocaleString() }}</view
          >
          <view>异常 {{ facts.reports }} 条 · 紧急 {{ facts.urgent }} 条</view>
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
        <view v-for="m in messages" :key="m.id" class="card">
          <view class="muted">{{ m.role === 'USER' ? '我' : '牧知助手' }}</view>
          <view v-if="m.hidden">资料已撤回或权限变更，内容已隐藏。</view>
          <template v-else>
            <view v-if="m.status === 'QUEUED' || m.status === 'RUNNING'">正在核对依据…</view>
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
              v-if="m.status === 'FAILED' && m.replyTo"
              size="mini"
              :disabled="busy || !!pending || !!question"
              @tap="reuse(m)"
            >
              填入原问题并重选模型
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
          <textarea
            v-model="question"
            :maxlength="1000"
            placeholder="请描述需要核对的问题，避免填写个人信息"
          />
          <button type="primary" :disabled="busy || !question.trim()" @tap="ask">提问</button>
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
