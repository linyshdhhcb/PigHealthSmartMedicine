<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElAlert, ElButton, ElEmpty, ElForm, ElInput, ElLink, ElPagination, ElSkeleton, ElTag } from 'element-plus'
import * as actionIcon from '@/shared/utils/action-icons'
import { catalog, detailOf, labelOf, matching, rootOf, type Entry, type Kind } from './catalog'

const route = useRoute(), router = useRouter()
const section = computed(() => route.params.section)
const kind = computed<Kind | undefined>(() => section.value === 'medicines' ? 'MEDICINE' : section.value === 'diseases' ? 'DISEASE' : undefined)
const title = computed(() => kind.value ? labelOf(kind.value) : '站内搜索')
const query = ref(''), category = ref('')
const rows = ref<Entry[]>([]), loading = ref(true), failed = ref(false), reload = ref(0)
const categories = computed(() => [...new Set(rows.value.map(row => row.category))])
const results = computed(() => matching(rows.value, query.value, category.value))
const pageSize = 12
const current = computed(() => {
  const n = Number(route.query.page)
  return Number.isSafeInteger(n) && n > 0 && n <= Math.ceil(results.value.length / pageSize) ? n : 1
})
const pageRows = computed(() => results.value.slice((current.value - 1) * pageSize, current.value * pageSize))
const count = ref<HTMLElement>()
async function changePage(page: number) {
  await router.push({path:route.path, query:{q:query.value.trim() || undefined, category:category.value || undefined,
    page:page > 1 ? String(page) : undefined}})
  count.value?.scrollIntoView({block:'start'})
}
const detail = computed(() => rows.value.find(row => row.slug === route.params.slug))
const topics = computed(() => rows.value.filter(row => row.category === detail.value?.category && row !== detail.value))
watch(() => route.fullPath, () => {
  query.value = typeof route.query.q === 'string' ? route.query.q.slice(0,64) : ''
  category.value = typeof route.query.category === 'string' ? route.query.category : ''
}, { immediate: true })
watch([kind,reload], async ([value], _, onCleanup) => {
  const req = new AbortController()
  onCleanup(() => req.abort())
  rows.value = []
  loading.value = true
  failed.value = false
  try {
    const kinds: Kind[] = value ? [value] : ['DISEASE','MEDICINE']
    const data = await Promise.all(kinds.map(k => catalog(k, req.signal)))
    if (!req.signal.aborted) rows.value = data.flat()
  } catch {
    if (!req.signal.aborted) failed.value = true
  } finally {
    if (!req.signal.aborted) loading.value = false
  }
}, { immediate: true })

function filter(value = category.value) {
  category.value = value
  void router.replace({ path: route.path, query: { q: query.value.trim() || undefined, category: value || undefined } })
}
</script>
<template>
  <main class="portal-wrap portal-library">
    <template v-if="!route.params.slug">
      <div class="portal-intro">
        <h1>{{ title }}</h1>
        <p>{{ kind === 'DISEASE' ? '按名称、别名或表现，查找相关健康问题。' :
          kind === 'MEDICINE' ? '了解兽药通用名、标签信息和用药安全常识。' : '同时查找疾病、症状和药品知识。' }}</p>
        <ElForm role="search" class="portal-search" @submit.prevent="filter()">
          <ElInput v-model="query" aria-label="搜索目录" maxlength="64" clearable size="large"
            :placeholder="kind === 'MEDICINE' ? '输入药名、成分或用药术语' : kind ? '输入疾病名称或症状' : '搜索疾病、症状或药品名称'" @clear="filter('')" />
          <ElButton :icon="actionIcon.search" type="primary" size="large" native-type="submit">搜索</ElButton>
        </ElForm>
        <img v-if="kind" :src="'/brand/portal/'+(kind === 'MEDICINE' ? 'medicine' : 'disease')+'.webp'" alt="" width="150" />
      </div>
    </template>
    <ElSkeleton v-if="loading" :rows="6" animated />
    <div v-else-if="failed" class="portal-failure">
      <ElAlert :closable="false" title="暂时无法加载公开资料，请稍后重试。" type="warning" />
      <ElButton :icon="actionIcon.retry" @click="reload++">重新加载</ElButton>
    </div>
    <template v-else-if="route.params.slug">
      <template v-if="detail && kind">
        <nav class="portal-trail"><RouterLink to="/">首页</RouterLink> / <RouterLink :to="rootOf(kind)">{{ title }}</RouterLink> / {{ detail.title }}</nav>
        <div class="portal-reader">
          <article>
            <ElTag effect="light" type="primary">{{ detail.category }}</ElTag>
            <h1>{{ detail.title }}</h1>
            <p v-if="detail.aliases.length" class="portal-aliases">相关名称 · {{ detail.aliases.join('、') }}</p>
            <h2>{{ kind === 'DISEASE' ? '认识这个问题' : '基本信息' }}</h2>
            <p>{{ detail.summary }}</p>
            <h2>{{ kind === 'DISEASE' ? '观察与求助' : '安全提示' }}</h2>
            <p>{{ detail.cautions }}</p>
            <h2>资料来源</h2>
            <ElLink type="primary" :icon="actionIcon.link" :href="detail.sourceUrl" target="_blank" rel="noopener noreferrer">{{ detail.source }}</ElLink>
          </article>
          <aside>
            <h2>还有疑问？</h2>
            <p>通过智能问答查阅相关科普资料和原文出处。</p>
            <ElButton :icon="actionIcon.assistant" type="primary" @click="router.push('/ask')">去提问</ElButton>
            <template v-if="topics.length">
              <h2>同类条目</h2>
              <RouterLink v-for="topic in topics" :key="topic.slug" :to="detailOf(topic)">{{ topic.title }} →</RouterLink>
            </template>
          </aside>
        </div>
      </template>
      <ElEmpty v-else description="没有找到这个条目">
        <ElButton :icon="actionIcon.back" @click="router.push('/'+section)">返回列表</ElButton>
      </ElEmpty>
    </template>
    <template v-else>
      <div class="portal-categories" role="group" aria-label="分类筛选">
        <ElButton v-for="item in ['', ...categories]" :key="item" round :aria-pressed="category === item"
          :icon="item ? actionIcon.tag : actionIcon.grid" :type="category === item ? 'primary' : 'default'" @click="filter(item)">{{ item || '全部' }}</ElButton>
      </div>
      <p ref="count" class="portal-count" aria-live="polite">共 {{ results.length }} 条资料</p>
      <div v-if="results.length" class="portal-results">
        <RouterLink v-for="row in pageRows" :key="row.slug" :to="detailOf(row)">
          <div class="portal-result-meta">
            <img :src="row.kind === 'DISEASE' ? '/icons/disease.svg' : '/icons/medicine.svg'" width="32" alt="" />
            {{ kind ? row.category : labelOf(row.kind) + ' · ' + row.category }}
          </div>
          <h2>{{ row.title }}</h2>
          <p>{{ row.summary }}</p>
          <span>查看详情 →</span>
        </RouterLink>
      </div>
      <ElEmpty v-else description="没有找到匹配的资料，试试其他名称或关键词">
        <ElButton :icon="actionIcon.reset" @click="query='';filter('')">重置筛选</ElButton>
      </ElEmpty>
      <ElPagination v-if="results.length > pageSize" layout="prev, pager, next" :pager-count="5" size="small"
        :page-size="pageSize" :total="results.length" :current-page="current" @current-change="changePage" />
    </template>
  </main>
</template>
