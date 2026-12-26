<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { ref } from 'vue'
import { ElCard, ElInput, ElButton, ElTag, ElEmpty } from 'element-plus'
import { useDemo, type Doc, type Role } from './model'

defineProps<{ role: Role }>()
const demo = useDemo()
const input = ref('')
const question = ref('巡检发现异常，应该如何记录和上报？')
const suggestions = ['如何填写巡检记录？', '异常上报需要哪些信息？', '交班时要核对什么？']
const sources = ref<Doc[]>([])
const active = ref<Doc>()
function ask(value: string) {
  if (!value.trim()) return
  question.value = value.trim()
  const tokens = value.match(/巡检|上报|转栏|异常|交班|交接|批次/g) ?? []
  sources.value = demo.docs.filter(
    (d) =>
      d.status === '已发布' &&
      (tokens.some((t) => d.name.includes(t)) || d.name.includes(question.value)),
  )
  active.value = sources.value[0]
  input.value = ''
}
ask(question.value)
</script>

<template>
  <section class="assistant-grid">
    <ElCard shadow="never">
      <div class="section-title wrap">
        <h2 class="file-name"><img src="/icons/assistant.svg" width="40" alt="" />智能问答</h2>
        <ElTag type="info">本地资料演示 · 未连接模型</ElTag>
      </div>
      <div class="chat">
        <h2>{{ question }}</h2>
        <p v-if="!sources.length">当前已发布资料不足以回答这个问题。请补充关键词或联系资料维护人员。</p>
        <div v-for="(d, i) in sources" :key="d.name">
          {{ d.text }}
          <ElButton :icon="actionIcon.book" link type="primary" @click="active = d">[K{{ i + 1 }}] {{ d.name }}</ElButton>
        </div>
      </div>
      <div class="actions">
        <ElButton :icon="actionIcon.question" size="small" v-for="q in suggestions" :key="q" @click="ask(q)">{{ q }}</ElButton>
      </div>
      <ElInput
        v-model="input"
        class="question-input"
        placeholder="输入巡检、异常上报等关键词"
        @keyup.enter="ask(input)"
      >
        <template #append><ElButton :icon="actionIcon.send" @click="ask(input)">发送</ElButton></template>
      </ElInput>
    </ElCard>
    <ElCard shadow="never">
      <h2 class="file-name"><img src="/icons/evidence.svg" width="40" alt="" />引用溯源</h2>
      <div class="stack evidence" v-if="active">
        <h3>{{ active.name }} · {{ active.version }}</h3>
        <p class="subtle">{{ active.scope }} · {{ active.position }}</p>
        <blockquote>{{ active.text }}</blockquote>
        <p class="subtle">共 {{ sources.length }} 条证据，点击正文中的引用切换。</p>
      </div>
      <ElEmpty v-else description="暂无可引用的资料" />
    </ElCard>
  </section>
</template>
