<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElAlert, ElButton, ElForm, ElInput, ElSkeleton, ElTag, ElTooltip } from 'element-plus'
import { BookOpen01Icon, Delete02Icon, PencilEdit02Icon } from '@hugeicons/core-free-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import * as actionIcon from '@/shared/utils/action-icons'
import { useSession } from '@/stores/session'
import { detailOf } from './catalog'
import { usePortalConversations, type Citation } from './usePortalConversations'

const labels = {
  GENERATED: 'AI 生成 · 仅供科普，请核对依据',
  RETRIEVAL: '本次未生成回答，以下为公开资料',
  SAFETY: '就诊提示',
  NO_MATCH: '未找到公开依据',
}
const s = useSession(), router = useRouter()
const prompts = ['仔猪腹泻要记录什么？', '怎么核对兽药标签？', '什么是休药期？', '蓝耳病有哪些表现？']
const {
  ready, history, loadingHistory, listError, more, historyOpen, selected, turns, transcript, composer,
  loading, loadFailed, saving, renameOpen, deleteOpen, title, question, pending, partial, stage,
  error, hasEarlier, list, select, refresh, earlier, save, ask, stop,
} = usePortalConversations()
const dateFormat = new Intl.DateTimeFormat('zh-CN', {
  month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit',
})

// The stream carries text first. Only the completed turn supplies verified link targets.
const marker = /(\[K\d+\]|【K\d+】)/g
function answerParts(text: string, references: Citation[]) {
  return text.split(marker).map((part, index) =>
    index % 2 ? references.find(item => item.key === part.slice(1, -1)) ?? '' : part)
}

const visible = ref(false), passage = ref(''), source = ref(''), unavailable = ref(false)
let readId = 0
watch(visible, open => {
  if (!open) {
    readId++
    passage.value = source.value = ''
  }
}, { flush: 'sync' })
watch([ready, () => s.me?.user.sessionId, () => s.me?.user.contextVersion],
  () => { visible.value = false }, { flush: 'sync' })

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
</script>
<template>
  <main class="portal-wrap portal-ask" :class="{ 'ask-member': ready }">
    <div class="ask-heading">
      <img src="/brand/portal/assistant.webp" width="112" alt="" />
      <div>
        <h1>智能问答</h1>
        <p>AI 仅依据公开资料回答，不读取猪场数据。回答不能替代兽医诊断或处方。</p>
      </div>
    </div>
    <section v-if="!ready" class="ask-panel">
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
    </section>
    <div v-else class="ask-workspace">
      <aside class="ask-sidebar" aria-label="历史会话">
        <div class="ask-tools">
          <ElButton :icon="actionIcon.add" type="primary" plain size="large" @click="select(null)">新建对话</ElButton>
          <ElButton class="ask-toggle" :icon="actionIcon.history" size="large" :aria-expanded="historyOpen"
            aria-controls="portal-history" @click="historyOpen = !historyOpen">历史会话</ElButton>
        </div>
        <div id="portal-history" :class="{ 'ask-history-open': historyOpen }">
          <div class="ask-tools">
            <h2>历史会话</h2>
            <ElButton :icon="actionIcon.refresh" text aria-label="刷新历史" :loading="loadingHistory"
              :disabled="pending || loading || saving" @click="refresh">刷新</ElButton>
          </div>
          <div class="ask-history">
            <ElSkeleton v-if="loadingHistory && !history.length" :rows="3" animated />
            <p v-else-if="!listError && !history.length">首次提问后，会话将保存在你的账号下，方便下次接着问。</p>
            <ElButton v-for="item in history" :key="item.id" class="ask-history-item" text
              :bg="selected?.id === item.id" :type="selected?.id === item.id ? 'primary' : 'default'"
              :aria-current="selected?.id === item.id ? 'true' : undefined" :title="item.title"
              :icon="actionIcon.question" :disabled="saving" @click="select(item.id)">
              <span class="ask-history-label">
                <strong>{{ item.title }}</strong>
                <small>{{ dateFormat.format(new Date(item.updatedAt)) }} · {{ item.turnCount }} 轮</small>
              </span>
            </ElButton>
            <ElButton v-if="listError" :icon="actionIcon.retry" text type="primary" @click="list()">加载失败，重试</ElButton>
            <ElButton v-else-if="more" :icon="actionIcon.newer" text type="primary" :loading="loadingHistory"
              @click="list(true)">加载更多</ElButton>
          </div>
        </div>
      </aside>
      <section class="ask-panel">
        <ElSkeleton v-if="loading && !selected" :rows="4" animated />
        <div v-else-if="loadFailed">
          <ElAlert :title="error" type="error" :closable="false" />
          <ElButton :icon="actionIcon.retry" @click="refresh">重新加载</ElButton>
        </div>
        <template v-else>
          <div v-if="selected" class="ask-tools ask-title">
            <h2>{{ selected.title === turns[0]?.question ? '当前对话 · ' + selected.turnCount + ' 轮' : selected.title }}</h2>
            <div>
              <ElButton :icon="actionIcon.edit" text :disabled="pending || loading || saving"
                @click="title = selected.title; renameOpen = true">重命名</ElButton>
              <ElButton :icon="actionIcon.remove" text type="danger" :disabled="pending || loading || saving"
                @click="deleteOpen = true">删除会话</ElButton>
            </div>
          </div>
          <div v-else-if="!pending">
            <h2>你可以这样问</h2>
            <div class="ask-prompts">
              <ElButton v-for="item in prompts" :key="item" :icon="actionIcon.question"
                @click="question = item">{{ item }}</ElButton>
            </div>
          </div>
          <div v-if="selected || pending" ref="transcript" class="ask-transcript" tabindex="0"
            role="region" aria-label="问答记录">
            <ElButton v-if="hasEarlier" :icon="actionIcon.older" :disabled="pending" :loading="loading"
              text type="primary" @click="earlier">加载更早的问答</ElButton>
            <article v-for="turn in turns" :key="turn.id" class="ask-turn">
              <h2>{{ turn.question }}</h2>
              <template v-if="turn.answer">
                <ElTag :type="turn.answer.mode === 'GENERATED' ? 'success' : 'info'" effect="light">
                  {{ labels[turn.answer.mode] }}
                </ElTag>
                <p>
                  <template v-for="(part, index) in answerParts(turn.answer.answer, turn.answer.references)" :key="index">
                    <template v-if="typeof part === 'string'">{{ part }}</template>
                    <ElTooltip v-else :content="part.title" placement="top" :show-after="180"
                      :trigger="['hover', 'focus']" :trigger-keys="[]">
                      <ElButton v-if="part.kind === 'PUBLICATION'" class="ask-citation" link type="primary"
                        :icon="actionIcon.link" :aria-label="'查阅依据 ' + part.title" @click="read(part)" />
                      <RouterLink v-else class="ask-citation" :to="detailOf(part)" :aria-label="'查阅依据 ' + part.title">
                        <component :is="actionIcon.link" />
                      </RouterLink>
                    </ElTooltip>
                  </template>
                </p>
                <div v-if="turn.answer.references.length" class="ask-references">
                  <span>查阅依据</span>
                  <template v-for="item in turn.answer.references" :key="item.key">
                    <ElButton v-if="item.kind === 'PUBLICATION'" link type="primary" :icon="actionIcon.link"
                      @click="read(item)">{{ item.title }}</ElButton>
                    <RouterLink v-else :to="detailOf(item)">
                      <component :is="actionIcon.link" />{{ item.title }}
                    </RouterLink>
                  </template>
                </div>
              </template>
              <p v-else>所引资料已变更，原回答已隐藏。请重新提问获取最新依据。</p>
            </article>
            <article v-if="pending" class="ask-stream" aria-live="polite">
              <h2>{{ question.trim() }}</h2>
              <div class="ask-pending" role="status">{{ partial ? '正在生成回答…' : stage }}</div>
              <p v-if="partial">{{ partial.replace(marker, '') }}</p>
            </article>
          </div>
          <ElAlert v-if="error" :title="error" type="warning" :closable="false" />
          <ElForm @submit.prevent="ask">
            <ElInput v-model="question" type="textarea" :autosize="{ minRows: 3, maxRows: 7 }"
              :placeholder="selected ? '请输入你的问题，可继续追问' : '请输入你的问题'"
              :disabled="pending || loading" aria-label="请输入你的问题" maxlength="500" show-word-limit
              @keydown.ctrl.enter.prevent="ask" />
            <div ref="composer" class="ask-send">
              <span>问答会保存到你的账号，请勿填写个人信息或猪场内部记录。</span>
              <ElButton v-if="pending" :icon="actionIcon.stop" size="large" @click="stop">停止生成</ElButton>
              <ElButton v-else :icon="actionIcon.send" type="primary" native-type="submit" size="large"
                :disabled="!question.trim() || loading || saving">发送</ElButton>
            </div>
          </ElForm>
        </template>
      </section>
    </div>
    <MzDialog v-model="renameOpen" title="重命名会话" :title-icon="PencilEdit02Icon" width="min(92vw,420px)">
      <ElForm @submit.prevent="title.trim() && save(false)">
        <ElInput v-model="title" aria-label="会话标题" placeholder="请输入会话标题" maxlength="80" show-word-limit />
      </ElForm>
      <template #footer>
        <ElButton :icon="actionIcon.cancel" :disabled="saving" @click="renameOpen = false">取消</ElButton>
        <ElButton :icon="actionIcon.save" type="primary" :loading="saving" :disabled="!title.trim()"
          @click="save(false)">保存</ElButton>
      </template>
    </MzDialog>
    <MzDialog v-model="deleteOpen" title="删除会话" :title-icon="Delete02Icon" width="min(92vw,420px)">
      <p class="portal-passage-title">确认删除「{{ selected?.title }}」及其中的全部问答？删除后无法恢复。</p>
      <template #footer>
        <ElButton :icon="actionIcon.cancel" :disabled="saving" @click="deleteOpen = false">取消</ElButton>
        <ElButton :icon="actionIcon.remove" type="danger" :loading="saving" @click="save(true)">确认删除</ElButton>
      </template>
    </MzDialog>
    <MzDialog v-model="visible" title="公开资料原文" :title-icon="BookOpen01Icon" width="min(92vw,640px)">
      <h3 class="portal-passage-title">{{ source }}</h3>
      <ElAlert v-if="unavailable" title="暂时无法查阅这份资料，请重新提问获取最新依据。" type="warning" :closable="false" />
      <p v-else-if="passage" class="portal-passage">{{ passage }}</p>
      <ElSkeleton v-else :rows="3" animated />
    </MzDialog>
  </main>
</template>
