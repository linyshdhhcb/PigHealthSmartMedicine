<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { computed, nextTick, onMounted, onUnmounted, ref, useId } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import {
  Add01Icon, AiChat02Icon, CheckListIcon, FileViewIcon,
  NoteEditIcon, RefreshIcon, UserCircleIcon,
} from '@hugeicons/core-free-icons'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElCollapse,
  ElCollapseItem,
  ElCheckbox,
  ElCheckboxGroup,
  ElInputNumber,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElRadio,
  ElRadioGroup,
  ElSelect,
  ElTag,
} from 'element-plus'
import BusinessSummary from '@/features/ai/components/BusinessSummary.vue'
import CitationExcerpt from '@/features/ai/components/CitationExcerpt.vue'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
type Thread = {
  caseId?: string
  houseId?: string
  windowDays?: number
  id: string
  title: string
  publicOnly: boolean
  updatedAt: string
}
type Model = { id: string; purpose: string; permittedScope: string; title: string; revision: number }
type Message = {
  sequence: number
  stage?: string
  feedback?: string
  replyTo?: string
  chatLabel?: string
  embeddingLabel?: string
  rerankLabel?: string
  id: string
  role: string
  body: string
  runId: string
  createdAt: string
  status: string
  errorCode: string
  hidden: boolean
  warnings: string
  citationKeys: string
  chatProfileId: string
}
type Citation = {
  kind?: string
  caseId?: string
  caseNo?: string
  caseVersion?: number
  facts?: string
  asOf?: string
  house?: string
  changed?: boolean
  key: string
  title: string
  revision: number
  retrieval?: string
  ordinal: number
  body: string
  ranges: string
  archived: boolean
  expired?: boolean
}
const props = defineProps<{ target: string }>()
const creationForm = useId()
const emit = defineEmits<{ open: [page: string, id: string] }>()
const mode = ref<'knowledge' | 'stats' | 'case'>('knowledge'),
  house = ref(''),
  days = ref(7),
  caseId = ref('')
const houses = ref<{ id: string; name: string; code: string }[]>([]),
  cases = ref<{ id: string; owner: boolean; caseNo: string; phase: string }[]>([])
const references = ref<Citation[]>([])
const unselected = computed(() =>
  [...edited.value.matchAll(/\[([KD]\d+)\]/g)].some((match) => !selected.value.includes(match[1]!)),
)
const adopting = ref(false),
  candidate = ref<Message>(),
  selected = ref<string[]>([]),
  confirmed = ref(false),
  edited = ref('')
const factValues = computed(() => JSON.parse(citation.value?.facts || '{}'))
const s = useSession(),
  base = s.base,
  path = base + '/conversations'
const threads = ref<Thread[]>([]),
  active = ref(''),
  messages = ref<Message[]>([]),
  models = ref<Model[]>([])
const current = computed(() => threads.value.find((c) => c.id === active.value))
const creating = ref(false),
  title = ref(''),
  publicOnly = ref(false),
  question = ref(''),
  busy = ref(false),
  error = ref('')
const drawer = ref(false),
  citation = ref<Citation>(),
  log = ref<HTMLElement>(),
  partial = ref(''),
  stage = ref(''),
  watching = ref('')
// The server rechecks every source of the original answer, including deselected ones.
const expiredKeys = computed(() => references.value.filter((r) => r.expired).map((r) => r.key))
const evidenceChanged = computed(() =>
  citation.value?.changed || expiredKeys.value.length > 0 || references.value.some((r) => r.archived),
)
const canAdopt = computed(() =>
  !!citation.value?.caseId && !!candidate.value && !evidenceChanged.value &&
  confirmed.value && !!edited.value.trim() && selected.value.includes('D1') && !unselected.value,
)
const kinds = { CHAT: '对话', EMBEDDING: '嵌入', RERANK: '重排' }
const off = { CHAT: '仅展示原文', EMBEDDING: '仅关键词', RERANK: '保留融合排序' }
const choice = ref({ CHAT: 'none', EMBEDDING: 'none', RERANK: 'none' })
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
  VERIFIED: '已核验引用，正在接收回答…',
  GENERATING: '正在等待模型生成并核验引用…',
  RETRIEVING: '正在检索授权资料…',
  PARTIAL_INDEX: '部分资料仅用关键词检索',
  NO_MATCHING_INDEX: '当前资料没有匹配的向量索引，已使用关键词',
  EMBEDDING_UNAVAILABLE: '嵌入模型不可用，已使用关键词',
  RERANK_UNAVAILABLE: '重排不可用，已保留融合排序',
  INSUFFICIENT_EVIDENCE: '可用依据不足，请补充资料名称或具体条件。',
  MODEL_INCOMPLETE: '模型未生成完整回答，请核对已有依据或缩小提问范围。',
  MODEL_FILTERED: '模型拒答或内容被过滤，请核对原文并交由专业人员判断。',
  MODEL_TIMEOUT: '生成超时，可查看已有依据或重新提问。',
  MODEL_INPUT_LIMIT: '超过模型输入上限，请缩短问题或选择其他模型。',
  PROFILE_DISABLED: '所选模型已停用，请重新选择。',
  ACCESS_CHANGED: '授权已变更，请刷新后重试。',
  EVIDENCE_CHANGED: '引用资料发生变更，请重新提问。',
}
const pending = (m: Message) => ['RUNNING', 'QUEUED'].includes(m.status)
const ongoing = computed(() => messages.value.find(pending))
function options(k: string) {
  return models.value.filter(
    (m) =>
      m.purpose === k &&
      m.permittedScope ===
        (current.value?.caseId ? 'CLINICAL' : current.value?.publicOnly ? 'PUBLIC' : 'FARM'),
  )
}
function modelLabel(id: string) {
  const m = models.value.find((x) => x.id === id)
  return m ? m.title + ' V' + m.revision : id ? '历史模型' : '资料检索'
}
let controller: AbortController | undefined,
  alive = true
let generation = 0
const stale = new Error('页面已切换')
async function request<T = unknown>(...args: Parameters<typeof s.api>): Promise<T> {
  const expected = generation
  if (!alive || document.hidden) throw stale
  try {
    const data = await s.api<T>(...args)
    if (expected !== generation || !alive) throw stale
    return data
  } catch (e) {
    if (expected !== generation || !alive) throw stale
    throw e
  }
}
function clearEvidence() {
  drawer.value = adopting.value = confirmed.value = false
  citation.value = candidate.value = undefined
  references.value = []
  selected.value = []
  edited.value = ''
}
function conceal() {
  generation++
  disconnect()
  busy.value = false
  clearEvidence()
  messages.value = []
  threads.value = []
  houses.value = []
  cases.value = []
  models.value = []
  creating.value = false
}
type ReviewDraft = { id: string; version?: number; text: string; keys: string[] }
let interrupted: ReviewDraft | undefined
function visibility() {
  if (document.hidden) {
    if (!busy.value && adopting.value && candidate.value) {
      interrupted = {
        id: candidate.value.id,
        version: citation.value?.caseVersion,
        text: edited.value,
        keys: [...selected.value],
      }
    }
    conceal()
    return
  }
  const draft = interrupted
  interrupted = undefined
  void run(async () => {
    await initialize(false)
    if (!draft) return
    const m = messages.value.find(
      (x) => x.id === draft.id && !x.hidden && x.status === 'COMPLETED' && x.citationKeys?.includes('D1'),
    )
    if (m) await readSource(m, 'D1', true, draft)
  })
}
function disconnect() {
  controller?.abort()
  watching.value = ''
  stage.value = ''
  partial.value = ''
}
onUnmounted(() => {
  alive = false
  document.removeEventListener('visibilitychange', visibility)
  conceal()
})
async function run(work: () => Promise<void>) {
  if (busy.value || !alive || document.hidden) return
  const expected = generation
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (e) {
    if (expected === generation && alive) {
      error.value = err(e)
      clearEvidence()
      messages.value = []
      disconnect()
    }
  } finally {
    if (expected === generation) busy.value = false
  }
}
async function bottom() {
  await nextTick()
  if (log.value) log.value.scrollTop = log.value.scrollHeight
}
async function history(id: string, signal?: AbortSignal) {
  const data = await request<Message[]>(path + '/' + id + pageQuery())
  if (signal?.aborted || id !== active.value || !alive) return
  messages.value = data
  await bottom()
}
function page(older: boolean) {
  if (!active.value || busy.value || ongoing.value) return
  if (older && earlier.value) cursors.value.push(messages.value[0].sequence)
  else if (!older) cursors.value.pop()
  else return
  run(async () => {
    await history(active.value)
    if (ongoing.value && alive) void follow(active.value, ongoing.value.runId)
  })
}
async function follow(id: string, runId: string) {
  disconnect()
  controller = new AbortController()
  const signal = controller.signal
  watching.value = runId
  try {
    while (!signal.aborted) {
      try {
        await s.events(base + '/answer-runs/' + runId + '/events', signal, (event, data) => {
          if (signal.aborted || watching.value !== runId) return
          if (event === 'stage') stage.value = data.text || ''
          if (event === 'evidence') stage.value = 'VERIFIED'
          if (event === 'delta') {
            partial.value += data.text || ''
            void bottom()
          }
        })
      } catch {
        if (signal.aborted) return
      }
      if (signal.aborted) return
      partial.value = ''
      await history(id, signal)
      if (ongoing.value?.runId !== runId) break
      await new Promise((resolve) => setTimeout(resolve, 1500))
    }
  } catch (e) {
    if (!signal.aborted) {
      error.value = err(e)
      messages.value = []
      clearEvidence()
    }
  } finally {
    if (!signal.aborted) disconnect()
  }
}
async function select(id: string) {
  if (active.value) s.saveDraft('question:' + active.value, question.value)
  disconnect()
  active.value = id
  cursors.value = []
  messages.value = []
  clearEvidence()
  question.value = s.draft('question:' + id) || ''
  choice.value = { CHAT: 'none', EMBEDDING: 'none', RERANK: 'none' }
  if (!id) return
  await history(id)
  if (ongoing.value && alive) void follow(id, ongoing.value.runId)
}
async function load() {
  const list = await request<Thread[]>(path)
  threads.value = list
  models.value = await request(base + '/model-profiles')
  await select(list.some((t) => t.id === active.value) ? active.value : list[0]?.id || '')
}
function start(target = '') {
  mode.value = target ? 'case' : 'knowledge'
  house.value = ''
  caseId.value = target
  publicOnly.value = false
  title.value = target ? '病例核对 · ' + (cases.value.find((x) => x.id === target)?.caseNo || '') : ''
  creating.value = true
}
async function initialize(target: boolean) {
  await load()
  houses.value = await request(base + '/conversation-houses')
  if (s.me?.bindings.some((b) => b.role === 'VET'))
    cases.value = (await request<typeof cases.value>(base + '/casebook')).filter(
      (c) => c.owner && c.phase !== 'CLOSED',
    )
  if (target && props.target) {
    const thread = threads.value.find((c) => c.caseId === props.target)
    if (thread) await select(thread.id)
    else if (cases.value.some((c) => c.id === props.target)) start(props.target)
    else error.value = '该病例已关闭或当前无分析权限'
  }
}
onMounted(() => {
  document.addEventListener('visibilitychange', visibility)
  void run(() => initialize(true))
})
function create() {
  run(async () => {
    if (
      !title.value ||
      (mode.value === 'case' && !caseId.value) ||
      (mode.value === 'stats' && !days.value)
    )
      return
    const id = await request<string>(path, 'POST', {
      title: title.value,
      publicOnly: mode.value === 'knowledge' && publicOnly.value,
      caseId: mode.value === 'case' ? caseId.value : null,
      houseId: (mode.value === 'stats' && house.value) || null,
      windowDays: mode.value === 'stats' ? days.value : null,
    })
    creating.value = false
    title.value = ''
    threads.value = await request(path)
    await select(id)
  })
}
const feedbackLabels = {
  HELPFUL: '有帮助', INCORRECT: '内容有误', CITATION: '引用不符', INCOMPLETE: '信息不全',
}
function rate(message: Message, category: string) {
  if (ongoing.value || message.hidden || message.status !== 'COMPLETED') return
  const id = active.value
  run(async () => {
    await request(base + '/answer-runs/' + message.runId + '/feedback', 'POST', {
      category: message.feedback === category ? 'CLEAR' : category,
      previous: message.feedback || null,
    })
    if (id === active.value) await history(id)
  })
}
function followUp(message: Message) {
  if (question.value || ongoing.value || message.hidden) return
  const original = messages.value.find(m => m.id === message.replyTo && !m.hidden && m.role === 'USER')
  if (!original?.body) return
  question.value = original.body.slice(0, 160) + '。' +
    (message.feedback === 'CITATION' ? '请逐条核对引用原文和结论是否一致。' : '哪些原文支持这一回答？请列出适用范围和仍缺少的依据。')
}
function reuse(message: Message) {
  if (question.value || ongoing.value) return
  const id = active.value
  if (!id) return
  run(async () => {
    const profiles = await request<Model[]>(base + '/model-profiles')
    if (active.value !== id) return
    await history(id)
    if (active.value !== id || question.value || ongoing.value) return
    const answer = messages.value.find(
      (x) => x.id === message.id && !x.hidden && x.role === 'ASSISTANT' && ['FAILED', 'REFUSED'].includes(x.status),
    )
    const original = messages.value.find(
      (x) => x.id === answer?.replyTo && !x.hidden && x.role === 'USER',
    )
    if (!original?.body) return
    models.value = profiles
    choice.value = { CHAT: 'none', EMBEDDING: 'none', RERANK: 'none' }
    question.value = original.body
    ElMessage.info('已填入原问题，请重新选择模型后发送')
  })
}
function send() {
  if (!question.value.trim() || ongoing.value) return
  run(async () => {
    const id = active.value
    const selected = (v: string) => (v === 'none' ? null : v)
    const created = await request<{ runId: string }>(path + '/' + id + '/answers', 'POST', {
      question: question.value.trim(),
      chatProfileId: selected(choice.value.CHAT),
      embeddingProfileId: selected(choice.value.EMBEDDING),
      rerankProfileId: selected(choice.value.RERANK),
    })
    question.value = ''
    s.discard('question:' + id)
    cursors.value = []
    await history(id)
    if (alive && ongoing.value) void follow(id, created.runId)
  })
}
function stop(id: string) {
  run(async () => {
    await request(base + '/answer-runs/' + id + '/cancel', 'POST', {})
    disconnect()
    await history(active.value)
  })
}
function adopt() {
  const d = citation.value,
    m = candidate.value
  if (!d?.caseId || !m || !canAdopt.value) return
  const id = d.caseId
  run(async () => {
    await request(
      base + '/cases/' + id + '/adoptions',
      'POST',
      {
        messageId: m.id,
        selectedEvidence: selected.value,
        editedText: edited.value.trim(),
        confirmed: true,
      },
      d.caseVersion,
    )
    adopting.value = false
    drawer.value = false
    ElMessage.success('已写入独立草稿，请在病例中继续专业核对')
    emit('open', 'casebook', id)
  })
}
function source(m: Message, key: string, review = false) {
  void run(() => readSource(m, key, review))
}
async function readSource(m: Message, key: string, review: boolean, draft?: ReviewDraft) {
  citation.value = undefined
  try {
    citation.value = await request(base + '/messages/' + m.id + '/citations/' + key)
    if (review) {
      references.value = await Promise.all(
        m.citationKeys
          .split(',')
          .filter((k) => k.startsWith('K'))
          .map((k) => request<Citation>(base + '/messages/' + m.id + '/citations/' + k)),
      )
      candidate.value = m
      const keys = m.citationKeys.split(',')
      const restore = draft && draft.version === citation.value?.caseVersion && !evidenceChanged.value
      edited.value = restore ? draft.text : m.body.slice(0, 2000)
      confirmed.value = false
      selected.value = restore ? draft.keys.filter((k) => keys.includes(k)) : keys
      adopting.value = true
    } else drawer.value = true
  } catch (e) {
    if (e === stale || !alive || document.hidden) return
    clearEvidence()
    messages.value = []
    await history(active.value)
    ElMessage.warning('当前已无法查看这份依据')
  }
}
</script>
<template>
  <section class="mz-list-page">
    <header class="mz-page-heading">
      <h1><img src="/icons/assistant.svg" alt="" width="40" height="40" />智能问答</h1>
      <div class="mz-action-group">
        <ElSelect
          :model-value="active"
          :disabled="busy"
          filterable
          placeholder="个人历史"
          class="history-select"
          @change="(id) => run(() => select(id))"
        >
          <ElOption
            v-for="t in threads"
            :key="t.id"
            :value="t.id"
            :label="t.title + ' · ' + time(t.updatedAt)"
          />
        </ElSelect>
        <ElButton :disabled="busy" @click="run(() => initialize(false))">
          <HugeiconsIcon :icon="RefreshIcon" :size="16" aria-hidden="true" />刷新
        </ElButton>
        <ElButton :disabled="busy" type="primary" @click="start()">
          <HugeiconsIcon :icon="Add01Icon" :size="16" aria-hidden="true" />新建会话
        </ElButton>
      </div>
    </header>
    <ElCard shadow="never" class="mz-list-surface">
      <ElAlert v-if="error" type="error" :title="error" />
      <ElEmpty v-if="!current && !busy" description="创建个人会话，选择资料范围和模型" />
      <template v-if="current">
        <ElAlert
          class="scope-notice"
          :type="current.publicOnly ? 'warning' : 'info'"
          :closable="false"
          :title="
            current.caseId
              ? '病例辅助 · 仅使用临床授权模型。发送问题及本轮关联上报的结构化摘要，生成内容须人工核对。'
              : current.windowDays
                ? '近 ' +
                  current.windowDays +
                  ' 天 · ' +
                  (houses.find((h) => h.id === current?.houseId)?.name || '全部授权范围') +
                  ' · 按上报接收时间统计，业务数字请核对 D1 快照。'
                : current.publicOnly
                  ? '仅查公共资料。所选公共模型会接收问题，请勿输入猪场或病例信息。'
                  : '检索公共和本场授权资料。仅使用本场获准的模型，请勿输入个人或病例信息。'
          "
        />
        <div v-if="earlier || cursors.length" class="mz-action-group line">
          <ElButton :icon="actionIcon.older" v-if="earlier" link :disabled="busy || !!ongoing" @click="page(true)">更早消息</ElButton>
          <ElButton :icon="actionIcon.newer" v-if="cursors.length" link :disabled="busy" @click="page(false)">较新消息</ElButton>
        </div>
        <div ref="log" class="log" role="log" aria-label="会话记录">
          <ElEmpty
            v-if="!messages.length"
            :image-size="75"
            description="可按资料名称、关键词或编号提问。回答用于查阅资料，专业判断请交由兽医。"
          />
          <article v-for="m in messages" :key="m.id" :class="{ mine: m.role === 'USER' }">
            <header class="author">
              <HugeiconsIcon :icon="m.role === 'USER' ? UserCircleIcon : AiChat02Icon" :size="18" aria-hidden="true" />
              <strong>{{ m.role === 'USER' ? '我' : m.chatLabel || modelLabel(m.chatProfileId) }}</strong>
              <small>{{ time(m.createdAt) }}</small>
            </header>
            <p v-if="m.hidden">引用已撤回或权限已变更，回答内容已隐藏。</p>
            <template v-else>
              <p v-if="pending(m)">
                {{ partial && watching === m.runId ? partial : hints[stage || m.stage || ''] || '排队中…' }}
                <ElTag type="info">未确认</ElTag>
              </p>
              <p v-else-if="m.status === 'CANCELLED'">已停止，未生成完整回答。</p>
              <p v-else-if="m.status === 'FAILED' || m.status === 'REFUSED'">
                {{ hints[m.errorCode] || '生成失败，请核对可用资料或重新选择模型。' }}
              </p>
              <p v-else>{{ m.body }}</p>
              <div class="selection" v-if="m.embeddingLabel || m.rerankLabel">
                <small>所选嵌入 · {{ m.embeddingLabel || '仅关键词' }}</small>
                <small>重排 · {{ m.rerankLabel || '未启用' }}</small>
              </div>
              <ElButton :icon="actionIcon.edit"
                v-if="(m.status === 'FAILED' || m.status === 'REFUSED') && m.replyTo"
                link
                type="primary"
                :disabled="busy || !!ongoing || !!question"
                @click="reuse(m)"
                >{{ m.status === 'REFUSED' ? '补充原问题' : '填入原问题并重选模型' }}</ElButton
              >
              <div v-for="w in JSON.parse(m.warnings || '[]')" :key="w">
                <ElAlert type="warning" :closable="false" :title="hints[w] || w" />
              </div>
              <div v-if="m.citationKeys" class="mz-action-group citations">
                <ElButton :icon="actionIcon.book"
                  v-for="key in m.citationKeys?.split(',').filter(Boolean)"
                  :key="key"
                  type="primary"
                  link
                  @click="source(m, key)"
                  >[{{ key }}] {{ key === 'D1' ? '业务快照' : '查看原文' }}</ElButton
                >
                <ElButton :icon="actionIcon.check"
                  v-if="
                    current.caseId &&
                    m.chatProfileId &&
                    m.status === 'COMPLETED' &&
                    m.citationKeys?.includes('D1')
                  "
                  link
                  type="primary"
                  @click="source(m, 'D1', true)"
                  >核对与采纳</ElButton
                >
              </div>
              <div v-if="m.role === 'ASSISTANT' && m.status === 'COMPLETED'" class="mz-action-group">
                <ElButton :icon="actionIcon.byLabel(label)" v-for="(label, category) in feedbackLabels" :key="category"
                  :type="m.feedback === category ? 'primary' : 'default'" :aria-pressed="m.feedback === category"
                  :disabled="busy || !!ongoing" @click="rate(m, category)">{{ label }}</ElButton>
                <ElButton :icon="actionIcon.question" link type="primary" :disabled="busy || !!ongoing || !!question" @click="followUp(m)">
                  生成追问草稿
                </ElButton>
              </div>
            </template>
          </article>
        </div>
        <div class="selectors">
          <label v-for="(name, k) in kinds" :key="k"
            >{{ name }}
            <ElSelect v-model="choice[k]" :disabled="busy || !!ongoing"
              ><ElOption value="none" :label="off[k]" /><ElOption
                v-for="m in options(k)"
                :key="m.id"
                :value="m.id"
                :label="modelLabel(m.id)"
            /></ElSelect>
          </label>
        </div>
        <ElInput
          v-model="question"
          type="textarea"
          :rows="3"
          maxlength="2048"
          show-word-limit
          placeholder="输入资料问题，Ctrl + Enter 发送"
          :disabled="busy"
          @keydown.ctrl.enter.prevent="send"
        />
        <div class="mz-action-group line">
          <ElButton :icon="actionIcon.stop" v-if="ongoing" type="danger" :loading="busy" @click="stop(ongoing.runId)"
            >停止回答</ElButton
          >
          <ElButton :icon="actionIcon.send" v-else type="primary" :loading="busy" :disabled="!question.trim()" @click="send"
            >发送问题</ElButton
          >
        </div>
      </template>
    </ElCard>
  </section>
  <MzDialog v-model="creating" title="新建个人会话" :title-icon="AiChat02Icon" width="min(95vw,460px)">
    <ElForm :id="creationForm" label-position="top" @submit.prevent="create">
      <ElFormItem label="会话名称"><ElInput v-model.trim="title" maxlength="120" /></ElFormItem>
      <ElFormItem label="问答类型"
        ><ElRadioGroup v-model="mode"
          ><ElRadio value="knowledge">资料检索</ElRadio><ElRadio value="stats">异常统计</ElRadio
          ><ElRadio v-if="cases.length" value="case">病例辅助</ElRadio></ElRadioGroup
        ></ElFormItem
      >
      <ElFormItem v-if="mode === 'case'" label="本人负责的未结病例"
        ><ElSelect v-model="caseId" filterable
          ><ElOption v-for="c in cases" :key="c.id" :value="c.id" :label="c.caseNo" /></ElSelect
      ></ElFormItem>
      <template v-if="mode === 'stats'"
        ><ElFormItem label="统计范围"
          ><ElSelect v-model="house" clearable placeholder="全部授权范围"
            ><ElOption
              v-for="h in houses"
              :key="h.id"
              :label="h.name + ' · ' + h.code"
              :value="h.id" /></ElSelect
        ></ElFormItem>
        <ElFormItem label="近几天（按 24 小时计算）"
          ><ElInputNumber v-model="days" :min="1" :max="90" :precision="0" /></ElFormItem
      ></template>
      <ElFormItem v-if="mode === 'knowledge'" label="会话资料范围"
        ><ElRadioGroup v-model="publicOnly"
          ><ElRadio :value="false">公共和本场资料</ElRadio
          ><ElRadio :value="true">仅公共资料</ElRadio></ElRadioGroup
        ></ElFormItem
      >
    </ElForm>
    <template #footer>
      <ElButton :icon="actionIcon.cancel" :disabled="busy" @click="creating = false">取消</ElButton>
      <ElButton :icon="actionIcon.add" type="primary" native-type="submit" :form="creationForm" :disabled="!title" :loading="busy">创建</ElButton>
    </template>
  </MzDialog>
  <MzDrawer v-model="drawer" title="引用原文" size="min(98vw,620px)" destroy-on-close>
    <BusinessSummary
      v-if="citation?.facts"
      :values="factValues"
      :as-of="citation.asOf"
      :case-no="citation.caseNo"
      :house="citation.house"
      :changed="citation.changed"
    />
    <section v-else-if="citation" class="mz-detail-block">
      <h3 class="mz-section-title"><HugeiconsIcon :icon="FileViewIcon" :size="18" aria-hidden="true" />{{ citation.key }} · {{ citation.title }} V{{ citation.revision }}</h3>
      <ElAlert v-if="citation.expired" type="warning" title="资料已过期，仅供回看，不能用于新病例草稿。" :closable="false" />
      <ElAlert v-if="citation.archived" type="warning" title="此为回答时的历史版本，请核对最新资料。" />
      <CitationExcerpt :citation="citation" />
    </section>
  </MzDrawer>
  <MzDrawer v-model="adopting" title="核对病例辅助草稿" :title-icon="CheckListIcon" size="min(96vw,720px)" destroy-on-close>
    <div v-if="candidate && citation" class="mz-detail-stack">
      <ElAlert v-if="error" type="error" :title="error" />
      <BusinessSummary
        :values="factValues"
        :as-of="citation.asOf"
        :case-no="citation.caseNo"
        :changed="citation.changed"
      />
      <ElAlert
        v-if="expiredKeys.length"
        :title="expiredKeys.join('、') + ' 引用的资料已过期，请使用有效资料重新分析。'"
        type="warning"
        :closable="false"
      />
      <ElAlert
        v-if="references.some((k) => k.archived)"
        title="资料已换版，请重新分析"
        type="warning"
        :closable="false"
      />
      <section v-if="references.length" class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="FileViewIcon" :size="18" aria-hidden="true" />引用资料</h3>
        <ElCollapse>
          <ElCollapseItem v-for="doc in references" :key="doc.key" :title="doc.key + ' · ' + doc.title + ' V' + doc.revision">
            <CitationExcerpt :citation="doc" />
          </ElCollapseItem>
        </ElCollapse>
      </section>
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="AiChat02Icon" :size="18" aria-hidden="true" />模型原文</h3>
        <p>{{ candidate.body }}</p>
      </section>
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="CheckListIcon" :size="18" aria-hidden="true" />选择采纳依据</h3>
        <ElCheckboxGroup v-model="selected" @change="confirmed = false">
          <ElCheckbox v-for="k in candidate.citationKeys.split(',')" :key="k" :value="k" :disabled="k === 'D1'">
            {{ k }}
          </ElCheckbox>
        </ElCheckboxGroup>
      </section>
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="NoteEditIcon" :size="18" aria-hidden="true" />人工核对后的记录</h3>
        <ElAlert v-if="unselected" type="warning" title="正文中的引用未全部勾选，请核对" :closable="false" />
        <ElInput v-model="edited" @input="confirmed = false" type="textarea" :rows="5" maxlength="2000" show-word-limit />
        <div class="mz-action-group">
          <ElCheckbox v-model="confirmed">已核对所选依据，仅写入草稿</ElCheckbox>
          <ElButton :icon="actionIcon.check" type="primary" :loading="busy" :disabled="!canAdopt" @click="adopt">确认采纳</ElButton>
        </div>
      </section>
    </div>
  </MzDrawer>
</template>
<style scoped>
.history-select { width:290px; max-width:100%; }
.scope-notice.el-alert--info { --el-color-info:var(--mz-text); --el-alert-bg-color:var(--mz-row-selected); }
.scope-notice.el-alert--warning { --el-color-warning:var(--mz-attention); }
.author, .selection { display:flex; align-items:center; flex-wrap:wrap; gap:4px var(--mz-action-gap); overflow-wrap:anywhere; }
.author { color:var(--mz-primary); }
.author strong { font-size:14px; font-weight:600; color:var(--mz-heading); }
.author small { margin-left:auto; }
.citations { padding-block:6px; border-top:1px solid var(--mz-control-line); }
.log .el-button.is-link:not(.is-disabled) { color:var(--mz-primary); }
.log .el-button.is-link:not(.is-disabled):hover { color:var(--mz-primary-hover); }
.line { margin-top: var(--mz-block-gap); }
.log {
  height: clamp(250px, 41vh, 650px);
  overflow: auto;
  padding: 0 4px;
}
article {
  display:grid;
  grid-template-columns:minmax(0,1fr);
  gap:var(--mz-action-gap);
  border-radius: var(--mz-radius);
  background: var(--mz-row-hover);
  padding: 16px;
  margin: var(--mz-block-gap) 0;
  max-width: 85%;
  width: fit-content;
}
.mine {
  background: var(--mz-row-selected);
  margin-left: auto;
}
.log p {
  white-space: pre-wrap;
  line-height: 1.7;
  overflow-wrap: anywhere;
  font-size:14px;
  color: var(--mz-text);
}
.log small {
  color: var(--mz-muted);
  font-size: 13px;
}
.selectors {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--mz-action-gap);
  margin: var(--mz-block-gap) 0;
}
.selectors label { display:grid; gap:4px; color:var(--mz-heading); font-size:14px; font-weight:600; }
.selectors .el-select { font-weight:400; }
@media (max-width: 620px) {
  .history-select { width:100%; }
  article { max-width:100%; padding:12px; }
  .selectors {
    grid-template-columns: 1fr;
  }
  .selectors label {
    grid-template-columns: 44px minmax(0, 1fr);
    align-items: center;
  }
}
</style>
