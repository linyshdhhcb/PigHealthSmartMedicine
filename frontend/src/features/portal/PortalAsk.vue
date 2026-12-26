<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElAlert, ElButton, ElForm, ElInput, ElSkeleton } from 'element-plus'
import * as actionIcon from '@/shared/utils/action-icons'
import { useSession } from '@/stores/session'
import { detailOf, type Reference } from './catalog'

interface Answer { answer: string; mode: 'RETRIEVAL' | 'SAFETY' | 'NO_MATCH'; references: Reference[] }
const s = useSession(), router = useRouter()
const prompts = ['仔猪腹泻要记录什么？', '怎么核对兽药标签？', '什么是休药期？', '蓝耳病有哪些表现？']
const question = ref(''), error = ref(''), pending = ref(false)
const turns = ref<Array<Answer & { question: string }>>([])
const last = ref<HTMLElement>()
// Keep questions out of URLs, cross-account state and persistent browser storage.
watch(() => s.me?.user.sessionId, () => {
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
      <p>从公开的疾病和药品资料中检索答案，附上可查阅的出处。</p>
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
            <p>{{ turn.answer }}</p>
            <div v-if="turn.references.length" class="ask-references">
              <span>查阅依据</span>
              <RouterLink v-for="item in turn.references" :key="item.slug" :to="detailOf(item)">{{ item.title }} ↗</RouterLink>
            </div>
          </article>
          <div ref="last" />
        </div>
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
  </main>
</template>
