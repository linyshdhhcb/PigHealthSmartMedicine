<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElButton, ElForm, ElInput } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ArrowRight02Icon, Leaf01Icon } from '@hugeicons/core-free-icons'
import * as actionIcon from '@/shared/utils/action-icons'

const router = useRouter()
const query = ref('')
const paths = [
  { path: '/diseases', image: 'disease', title: '疾病百科', summary: '了解常见表现与观察要点', link: '浏览疾病' },
  { path: '/medicines', image: 'medicine', title: '药品查询', summary: '查兽药通用名与安全提示', link: '查询药品' },
  { path: '/ask', image: 'assistant', title: '智能问答', summary: '用自己的话提问，查阅出处', link: '去提问' },
]
function search(text: string) {
  void router.push({ path: '/search', query: text.trim() ? { q: text.trim() } : {} })
}
</script>
<template>
  <main>
    <section class="pasture">
      <div class="portal-wrap">
        <div class="pasture-copy">
          <div class="pasture-kicker"><HugeiconsIcon :icon="Leaf01Icon" :size="20" aria-hidden="true" />生猪健康知识平台</div>
          <h1>养猪有疑问，<br />来<span>牧知</span>找答案。</h1>
          <p>查疾病、识兽药，读懂猪群的健康信号。</p>
          <ElForm class="portal-search" role="search" @submit.prevent="search(query)">
            <ElInput v-model="query" size="large" clearable maxlength="64" placeholder="搜索疾病、症状或药品名称" aria-label="搜索疾病、症状或药品名称" />
            <ElButton :icon="actionIcon.search" size="large" type="primary" native-type="submit">搜索</ElButton>
          </ElForm>
          <div class="pasture-topics">
            <span>试试搜</span>
            <RouterLink v-for="word in ['仔猪腹泻', '蓝耳病', '阿莫西林', '休药期']" :key="word"
              :to="{path:'/search',query:{q:word}}">{{ word }}</RouterLink>
          </div>
        </div>
      </div>
    </section>
    <section class="portal-wrap portal-entries" aria-label="常用服务">
      <RouterLink v-for="item in paths" :key="item.path" :to="item.path" :class="['portal-entry', item.image]">
        <div>
          <h2>{{ item.title }}</h2>
          <p>{{ item.summary }}</p>
          <span>{{ item.link }} <HugeiconsIcon :icon="ArrowRight02Icon" :size="18" aria-hidden="true" /></span>
        </div>
        <img :src="'/brand/portal/'+item.image+'.webp'" alt="" width="148" height="148" />
      </RouterLink>
    </section>
    <section class="portal-wrap portal-about">
      <img src="/brand/farm.webp" alt="牧知智慧猪场场景插画" loading="lazy" />
      <div>
        <h2>从日常巡检到兽医复查</h2>
        <p>养殖员记录异常，兽医接诊并跟进，管理者查看办理进度。牧知把每次观察、交班和复查，串成一份可追溯的健康档案。</p>
        <p>注册即可使用智能问答。猪场成员接受邀请后，还能进入各自的工作台。</p>
        <ElButton :icon="actionIcon.farm" type="primary" plain @click="router.push('/workspace')">进入猪场工作台</ElButton>
      </div>
    </section>
  </main>
</template>
