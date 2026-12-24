<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElDialog,
  ElDrawer,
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
import { useSession } from './session'
import { err, time } from './field'
type Thread = { id: string; title: string; publicOnly: boolean; updatedAt: string }
type Model = { id: string; purpose: string; permittedScope: string; title: string; revision: number }
type Message = {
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
  key: string
  title: string
  revision: number
  ordinal: number
  body: string
  ranges: string
  archived: boolean
}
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
  watching = ref('')
const kinds = { CHAT: '对话', EMBEDDING: '嵌入', RERANK: '重排' }
const off = { CHAT: '仅展示原文', EMBEDDING: '仅关键词', RERANK: '保留融合排序' }
const choice = ref({ CHAT: 'none', EMBEDDING: 'none', RERANK: 'none' })
const hints: Record<string, string> = {
  NO_MATCHING_INDEX: '当前资料没有匹配的向量索引，已使用关键词',
  EMBEDDING_UNAVAILABLE: '嵌入模型不可用，已使用关键词',
  RERANK_UNAVAILABLE: '重排不可用，已保留融合排序',
  INSUFFICIENT_EVIDENCE: '可用依据不足，请补充资料名称或具体条件。',
  MODEL_INPUT_LIMIT: '超过模型输入上限，请缩短问题或选择其他模型。',
  PROFILE_DISABLED: '所选模型已停用，请重新选择。',
  ACCESS_CHANGED: '授权已变更，请刷新后重试。',
  EVIDENCE_CHANGED: '引用资料发生变更，请重新提问。',
}
const pending = (m: Message) => ['RUNNING', 'QUEUED'].includes(m.status)
const ongoing = computed(() => messages.value.find(pending))
function options(k: string) {
  return models.value.filter(
    (m) => m.purpose === k && m.permittedScope === (current.value?.publicOnly ? 'PUBLIC' : 'FARM'),
  )
}
function modelLabel(id: string) {
  const m = models.value.find((x) => x.id === id)
  return m ? m.title + ' V' + m.revision : id ? '历史模型' : '资料检索'
}
function locations(raw: string) {
  return (JSON.parse(raw) as { pdfPage?: number; markdownStart: number; markdownEnd: number }[])
    .map((r) =>
      r.pdfPage ? '第 ' + r.pdfPage + ' 页' : '清洗正文 ' + r.markdownStart + '–' + r.markdownEnd,
    )
    .join('、')
}
let controller: AbortController | undefined,
  alive = true
function disconnect() {
  controller?.abort()
  watching.value = ''
  partial.value = ''
}
onUnmounted(() => {
  alive = false
  disconnect()
})
async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (e) {
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
async function bottom() {
  await nextTick()
  if (log.value) log.value.scrollTop = log.value.scrollHeight
}
async function history(id: string) {
  const data = await s.api<Message[]>(path + '/' + id + '/messages')
  if (id !== active.value || !alive) return
  messages.value = data
  await bottom()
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
      await history(id)
      if (ongoing.value?.runId !== runId) break
      await new Promise((resolve) => setTimeout(resolve, 1500))
    }
  } catch (e) {
    if (!signal.aborted) {
      error.value = err(e)
      messages.value = []
    }
  } finally {
    if (!signal.aborted) disconnect()
  }
}
async function select(id: string) {
  if (active.value) s.saveDraft('question:' + active.value, question.value)
  disconnect()
  active.value = id
  messages.value = []
  drawer.value = false
  question.value = s.draft('question:' + id) || ''
  choice.value = { CHAT: 'none', EMBEDDING: 'none', RERANK: 'none' }
  if (!id) return
  await history(id)
  if (ongoing.value && alive) void follow(id, ongoing.value.runId)
}
async function load() {
  const list = await s.api<Thread[]>(path)
  threads.value = list
  models.value = await s.api(base + '/model-profiles')
  await select(list.some((t) => t.id === active.value) ? active.value : list[0]?.id || '')
}
onMounted(() => run(load))
function create() {
  run(async () => {
    const id = await s.api<string>(path, 'POST', { title: title.value, publicOnly: publicOnly.value })
    creating.value = false
    title.value = ''
    threads.value = await s.api(path)
    await select(id)
  })
}
function send() {
  if (!question.value.trim() || ongoing.value) return
  run(async () => {
    const id = active.value
    const selected = (v: string) => (v === 'none' ? null : v)
    const created = await s.api<{ runId: string }>(path + '/' + id + '/answers', 'POST', {
      question: question.value.trim(),
      chatProfileId: selected(choice.value.CHAT),
      embeddingProfileId: selected(choice.value.EMBEDDING),
      rerankProfileId: selected(choice.value.RERANK),
    })
    question.value = ''
    s.discard('question:' + id)
    await history(id)
    if (alive && ongoing.value) void follow(id, created.runId)
  })
}
function stop(id: string) {
  run(async () => {
    await s.api(base + '/answer-runs/' + id + '/cancel', 'POST', {})
    disconnect()
    await history(active.value)
  })
}
function source(m: Message, key: string) {
  run(async () => {
    citation.value = undefined
    try {
      citation.value = await s.api(base + '/messages/' + m.id + '/citations/' + key)
      drawer.value = true
    } catch {
      messages.value = []
      await history(active.value)
      ElMessage.warning('当前已无法查看这份依据')
    }
  })
}
</script>
<template>
  <ElCard shadow="never">
    <div class="line">
      <h2><img src="/icons/assistant.svg" alt="" width="40" height="40" />智能问答</h2>
      <ElSelect
        :model-value="active"
        :disabled="busy"
        filterable
        placeholder="个人历史"
        style="width: min(100%, 290px)"
        @change="(id) => run(() => select(id))"
      >
        <ElOption
          v-for="t in threads"
          :key="t.id"
          :value="t.id"
          :label="t.title + ' · ' + time(t.updatedAt)"
        />
      </ElSelect>
      <ElButton :disabled="busy" @click="run(load)">刷新</ElButton>
      <ElButton :disabled="busy" type="primary" @click="creating = true">新建会话</ElButton>
    </div>
    <ElAlert v-if="error" type="error" :title="error" />
    <ElEmpty v-if="!current && !busy" description="创建个人会话，选择资料范围和模型" />
    <template v-if="current">
      <ElAlert
        :type="current.publicOnly ? 'warning' : 'info'"
        :closable="false"
        :title="
          current.publicOnly
            ? '仅查公共资料。所选公共模型会接收问题，请勿输入猪场或病例信息。'
            : '检索公共和本场授权资料。仅使用本场获准的模型，请勿输入个人或病例信息。'
        "
      />
      <div ref="log" class="log" role="log" aria-label="会话记录">
        <ElEmpty
          v-if="!messages.length"
          :image-size="75"
          description="可按资料名称、关键词或编号提问。回答用于查阅资料，专业判断请交由兽医。"
        />
        <article v-for="m in messages" :key="m.id" :class="{ mine: m.role === 'USER' }">
          <small
            >{{ m.role === 'USER' ? '我' : modelLabel(m.chatProfileId) }} · {{ time(m.createdAt) }}</small
          >
          <p v-if="m.hidden">引用已撤回或权限已变更，回答内容已隐藏。</p>
          <template v-else>
            <p v-if="pending(m)">
              {{ partial && watching === m.runId ? partial : '正在检索与核对依据…' }}
              <ElTag type="info">未确认</ElTag>
            </p>
            <p v-else-if="m.status === 'CANCELLED'">已停止，未生成完整回答。</p>
            <p v-else-if="m.status === 'FAILED' || m.status === 'REFUSED'">
              {{ hints[m.errorCode] || '生成失败，请核对可用资料或重新选择模型。' }}
            </p>
            <p v-else>{{ m.body }}</p>
            <div v-for="w in JSON.parse(m.warnings || '[]')" :key="w">
              <ElTag type="warning">{{ hints[w] || w }}</ElTag>
            </div>
            <ElButton
              v-for="key in m.citationKeys?.split(',').filter(Boolean)"
              :key="key"
              type="primary"
              link
              @click="source(m, key)"
              >[{{ key }}] 查看原文</ElButton
            >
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
      <div class="line">
        <ElButton v-if="ongoing" type="danger" :loading="busy" @click="stop(ongoing.runId)"
          >停止回答</ElButton
        >
        <ElButton v-else type="primary" :loading="busy" :disabled="!question.trim()" @click="send"
          >发送问题</ElButton
        >
      </div>
    </template></ElCard
  >
  <ElDialog v-model="creating" title="新建个人会话" width="min(95vw,460px)">
    <ElForm label-position="top" @submit.prevent="create">
      <ElFormItem label="会话名称"><ElInput v-model.trim="title" maxlength="120" /></ElFormItem>
      <ElFormItem label="会话资料范围"
        ><ElRadioGroup v-model="publicOnly"
          ><ElRadio :value="false">公共和本场资料</ElRadio
          ><ElRadio :value="true">仅公共资料</ElRadio></ElRadioGroup
        ></ElFormItem
      >
      <ElButton type="primary" native-type="submit" :disabled="!title" :loading="busy"
        >创建</ElButton
      ></ElForm
    ></ElDialog
  >
  <ElDrawer v-model="drawer" title="引用原文" size="min(98vw,620px)" destroy-on-close>
    <template v-if="citation"
      ><h3>{{ citation.key }} · {{ citation.title }} V{{ citation.revision }}</h3>
      <ElAlert v-if="citation.archived" type="warning" title="此为回答时的历史版本，请核对最新资料。" />
      <p>分块 {{ citation.ordinal + 1 }} · {{ locations(citation.ranges) }}</p>
      <p>{{ citation.body }}</p></template
    ></ElDrawer
  >
</template>
<style scoped>
.line,
h2 {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin: 10px 0;
}
h2 {
  color: #134737;
  font-size: 21px;
  margin-right: auto;
}
.log {
  height: clamp(250px, 41vh, 650px);
  overflow: auto;
  padding: 12px 4px;
}
article {
  border-radius: 14px;
  background: #f4f7f6;
  padding: 14px 18px;
  margin: 10px 0;
  max-width: 85%;
  width: fit-content;
}
.mine {
  background: #e0f8ec;
  margin-left: auto;
}
p {
  white-space: pre-wrap;
  line-height: 1.7;
  overflow-wrap: anywhere;
  color: #183f35;
  margin: 6px 0;
}
small,
label {
  color: #536d65;
  font-size: 13px;
}
.selectors {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
  margin: 12px 0;
}
@media (max-width: 620px) {
  .selectors {
    grid-template-columns: 1fr;
  }
  .selectors label {
    display: grid;
    grid-template-columns: 44px 1fr;
    align-items: center;
  }
}
</style>
