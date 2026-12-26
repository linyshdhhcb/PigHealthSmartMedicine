<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElButton, ElConfigProvider, ElMenu, ElMenuItem } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Home03Icon, Medicine01Icon, Stethoscope02Icon, BubbleChatQuestionIcon } from '@hugeicons/core-free-icons'
import * as actionIcon from '@/shared/utils/action-icons'
import { useSession } from '@/stores/session'
import './portal.css'

const route = useRoute()
const router = useRouter()
const s = useSession()
const pages = [
  { path: '/', label: '首页', icon: Home03Icon },
  { path: '/diseases', label: '疾病百科', icon: Stethoscope02Icon },
  { path: '/medicines', label: '药品查询', icon: Medicine01Icon },
  { path: '/ask', label: '智能问答', icon: BubbleChatQuestionIcon },
]
const section = computed(() => '/' + (route.path.split('/')[1] || ''))
const next = computed(() => route.path === '/ask' ? '?next=ask' : '')
watch(section, path => {
  document.title = (pages.find(item => item.path === path)?.label ?? '搜索结果') + ' · 牧知生猪健康'
}, { immediate: true })
void s.restore()
</script>
<template>
  <ElConfigProvider :locale="zhCn">
    <div class="portal">
      <header class="portal-header">
        <div class="portal-wrap portal-top">
          <RouterLink class="portal-logo" to="/" aria-label="牧知首页">
            <img src="/brand/pig.webp" alt="" width="44" height="44" />牧知 <span>MuZhi</span>
          </RouterLink>
          <nav aria-label="官网导航">
            <ElMenu mode="horizontal" :default-active="section" :ellipsis="false" @select="(path: string) => router.push(path)">
              <ElMenuItem v-for="item in pages" :key="item.path" :index="item.path">
                <HugeiconsIcon :icon="item.icon" :size="18" aria-hidden="true" />{{ item.label }}
              </ElMenuItem>
            </ElMenu>
          </nav>
          <div class="portal-identity">
            <template v-if="s.restoreState === 'ready' && s.me">
              <ElButton :icon="actionIcon.user" text type="primary" @click="router.push('/workspace')">
                {{ s.me.user.admin || s.me.spaces.length ? '工作台' : '个人空间' }}
              </ElButton>
              <ElButton :icon="actionIcon.logout" link :loading="s.busy" @click="s.run(() => s.logout())">退出登录</ElButton>
            </template>
            <template v-else>
              <ElButton :icon="actionIcon.user" link @click="router.push('/login' + next)">登录</ElButton>
              <ElButton :icon="actionIcon.add" type="primary" round @click="router.push('/register' + next)">注册</ElButton>
            </template>
          </div>
        </div>
      </header>
      <RouterView v-slot="{ Component }">
        <KeepAlive include="PortalAsk"><component :is="Component" /></KeepAlive>
      </RouterView>
      <footer class="portal-footer">
        <div class="portal-wrap">
          <strong>牧知 · 生猪健康管理</strong>
          <span>科普内容仅供参考。涉及诊疗和用药，请咨询执业兽医。</span>
          <RouterLink to="/workspace">猪场工作台 →</RouterLink>
        </div>
      </footer>
    </div>
  </ElConfigProvider>
</template>
