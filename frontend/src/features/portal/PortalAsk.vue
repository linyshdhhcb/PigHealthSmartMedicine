<script setup lang="ts">
import { nextTick, onDeactivated, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElAlert, ElButton, ElForm, ElInput, ElSkeleton, ElTag } from 'element-plus'
import { BookOpen01Icon } from '@hugeicons/core-free-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import * as actionIcon from '@/shared/utils/action-icons'
import { useSession } from '@/stores/session'
import { detailOf, type Reference } from './catalog'

type Citation = (Reference | { kind: 'PUBLICATION'; slug: string; title: string }) & { key: string }
interface Answer { answer: string; mode: 'GENERATED' | 'RETRIEVAL' | 'SAFETY' | 'NO_MATCH'; references: Citation[] }
const labels = {
  GENERATED: 'AI 生成 · 仅供科普，请核对依据',
  RETRIEVAL: '本次未生成回答，以下为公开资料',
  SAFETY: '就诊提示',
  NO_MATCH: '未找到公开依据',
}
const s = useSession(), router = useRouter()
const prompts = ['仔猪腹泻要记录什么？', '怎么核对兽药标签？', '什么是休药期？', '蓝耳病有哪些表现？']
const question = ref(''), error = ref(''), pending = ref(false)
const turns = ref<Array<Answer & { question: string }>>([])
const last = ref<HTMLElement>()
const visible = ref(false), passage = ref(''), source = ref(''), unavailable = ref(false)
let readId = 0
watch(visible, open => {
  if (!open) {
    readId++
    passage.value = source.value = ''
  }
}, { flush: 'sync' })
onDeactivated(() => { visible.value = false })

async function read(item: Citation) {
  const current = ++readId
  visible.value = true
  unavailable.value = false
  passage.value = ''
  source.value = item.title
  try {
    const data = await s.api<{ body: string }>('/me/knowledge-passages/' + item.slug)
    if (readId === current) passage.value = data.body
  } catch {
    if (readId === current) unavailable.value = true
  }
}
// Keep questions out of URLs, cross-account state and persistent browser storage.
watch(() => s.me?.user.sessionId, () => {
  visible.value = false
  turns.value = []
  question.value = error.value = ''
}, { flush: 'sync' })

async function ask() {
  const text = question.value.trim()
  const session = s.me?.user.sessionId
  if (!text || !session || pending.value || s.restoreState !== 'ready') return
  pending.value = true
  error.value = ''
  try {
    const data = await s.api<Answer>('/me/knowledge-answers', 'POST', { question: text })
    if (session !== s.me?.user.sessionId) return
    turns.value = [...turns.value.slice(-9), { ...data, question:text }]
    question.value = ''
    await nextTick()
    last.value?.scrollIntoView({block:'nearest'})
  } catch (e) {
    if (session === s.me?.user.sessionId)
      error.value = e instanceof Error && !(e instanceof TypeError) ? e.message : '暂时无法获取回答，请稍后重试'
  } finally {
    pending.value = false
  }
}
</script>
<template>
  <main class="portal-wrap portal-ask">
    <div class="ask-heading">
      <img src="/brand/portal/assistant.webp" width="112" alt="" />
      <h1>智能问答</h1>
      <p>AI 仅依据公开资料回答，不读取猪场数据。回答不能替代兽医诊断或处方。</p>
    </div>
    <section class="ask-panel">
      <ElSkeleton v-if="s.restoreState === 'pending'" :rows="3" animated />
      <template v-else-if="s.restoreState === 'retry'">
        <ElAlert title="无法确认登录状态，请稍后重试。" type="warning" :closable="false" />
        <ElButton :icon="actionIcon.retry" @click="s.restore()">重新验证</ElButton>
      </template>
      <template v-else-if="!s.me">
        <h2>登录后即可提问</h2>
        <p>普通账号无需加入猪场。你可以先浏览疾病百科和药品查询。</p>
        <div class="ask-actions">
          <ElButton :icon="actionIcon.enter" type="primary" size="large" @click="router.push('/login?next=ask')">登录后提问</ElButton>
          <ElButton :icon="actionIcon.user" size="large" @click="router.push('/register?next=ask')">注册普通账号</ElButton>
        </div>
      </template>
      <template v-else>
        <div v-if="!turns.length">
          <h2>你可以这样问</h2>
          <div class="ask-prompts">
            <ElButton v-for="item in prompts" :key="item" :icon="actionIcon.question" :disabled="pending"
              @click="question = item">{{ item }}</ElButton>
          </div>
        </div>
        <div v-else aria-live="polite">
          <div class="ask-clear">
            <span>本次浏览仅保留最近 10 次问答</span>
            <ElButton :icon="actionIcon.clear" link :disabled="pending" @click="turns=[];error=''">清空记录</ElButton>
          </div>
          <article v-for="(turn,index) in turns" :key="index" class="ask-turn">
            <h2>{{ turn.question }}</h2>
            <ElTag :type="turn.mode === 'GENERATED' ? 'success' : 'info'" effect="light">{{ labels[turn.mode] }}</ElTag>
            <p>{{ turn.answer }}</p>
            <div v-if="turn.references.length" class="ask-references">
              <span>查阅依据</span>
              <template v-for="item in turn.references" :key="item.key">
                <ElButton v-if="item.kind === 'PUBLICATION'" link type="primary" :icon="actionIcon.book"
                  @click="read(item)">[{{ item.key }}] {{ item.title }}</ElButton>
                <RouterLink v-else :to="detailOf(item)">[{{ item.key }}] {{ item.title }} ↗</RouterLink>
              </template>
            </div>
          </article>
          <div ref="last" />
        </div>
        <div v-if="pending" class="ask-pending" role="status">正在核对公开资料并整理回答…</div>
        <ElAlert v-if="error" :title="error" type="error" :closable="false" />
        <ElForm @submit.prevent="ask">
          <ElInput v-model="question" type="textarea" :autosize="{minRows:3,maxRows:7}" placeholder="请输入你的问题"
            :disabled="pending" aria-label="请输入你的问题" maxlength="500" show-word-limit @keydown.ctrl.enter.prevent="ask" />
          <div class="ask-send">
            <span>请勿填写个人信息或猪场内部记录</span>
            <ElButton :icon="actionIcon.send" type="primary" native-type="submit" size="large"
              :disabled="!question.trim()" :loading="pending">发送</ElButton>
          </div>
        </ElForm>
      </template>
    </section>
    <MzDialog v-model="visible" title="公开资料原文" :title-icon="BookOpen01Icon" width="min(92vw,640px)">
      <h3 class="portal-passage-title">{{ source }}</h3>
      <ElAlert v-if="unavailable" title="暂时无法查阅这份资料，请重新提问获取最新依据。" type="warning" :closable="false" />
      <p v-else-if="passage" class="portal-passage">{{ passage }}</p>
      <ElSkeleton v-else :rows="3" animated />
    </MzDialog>
  </main>
</template>
