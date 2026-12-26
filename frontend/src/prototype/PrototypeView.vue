<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ElConfigProvider,
  ElMenu,
  ElMenuItem,
  ElAvatar,
  ElBadge,
  ElButton,
  ElSelect,
  ElOption,
  ElTag,
  ElEmpty,
  ElLink,
  ElDivider,
  } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { HugeiconsIcon } from '@hugeicons/vue'
import SidebarLeftIcon from '@hugeicons/core-free-icons/SidebarLeftIcon'
import Notification02Icon from '@hugeicons/core-free-icons/Notification02Icon'
import BarnsIcon from '@hugeicons/core-free-icons/BarnsIcon'
import Layers01Icon from '@hugeicons/core-free-icons/Layers01Icon'
import ArrowRight01Icon from '@hugeicons/core-free-icons/ArrowRight01Icon'
import Menu01Icon from '@hugeicons/core-free-icons/Menu01Icon'
import Calendar03Icon from '@hugeicons/core-free-icons/Calendar03Icon'
import { roles, menus, nav, useDemo, type Role, type Page } from './model'
import Overview from './Overview.vue'
import Operations from './Operations.vue'
import Knowledge from './Knowledge.vue'
import Assistant from './Assistant.vue'
import Directory from './Directory.vue'

const router = useRouter()
const route = useRoute()
const demo = useDemo()
const role = computed(() => route.params.role as Role)
const user = computed(() => roles[role.value])
const items = computed(() => menus[role.value])
const page = computed(() => (route.params.page || 'home') as Page)
const smallMenu = ref(false)
const collapsed = ref(false)
const alerts = ref(false)
const unseen = ref(true)
const notifications = computed(() => {
  if (role.value === 'admin') return demo.logs.map((title) => ({ title, target: 'logs' as const }))
  return demo.reports
    .filter((r) =>
      role.value === 'manager'
        ? !r.owner
        : role.value === 'worker'
          ? r.reporter === user.value.name
          : r.owner === user.value.name,
    )
    .map((r) => ({
      title: r.id + ' · ' + r.summary + ' · ' + r.state,
      target: role.value === 'vet' ? ('queue' as const) : ('reports' as const),
    }))
})
function go(target: string) {
  if (!items.value.some((item) => item === target)) return
  alerts.value = false
  smallMenu.value = false
  router.push('/prototype/' + role.value + (target === 'home' ? '' : '/' + target))
}
function switchRole(next: Role) {
  if (next !== role.value) router.push('/prototype/' + next)
}
watch(
  () => route.fullPath,
  () => {
    if (items.value && !items.value.includes(page.value)) router.replace('/prototype/' + role.value)
    smallMenu.value = false
    alerts.value = false
    window.scrollTo(0, 0)
  },
  { immediate: true },
)
watch(role, () => {
  unseen.value = true
})
async function reset() {
  await MzMessageBox.confirm('清除本次体验中的上报、分派与审核记录，恢复初始样例？', '重置演示', {
    confirmButtonText: '重置',
    cancelButtonText: '取消',
  })
    .then(() => location.reload())
    .catch(() => {})
}
function showMessages() {
  alerts.value = true
  unseen.value = false
}
</script>

<template>
  <ElConfigProvider :locale="zhCn">
    <div v-if="user && items.includes(page)" class="app-shell" :class="{ compact: collapsed }">
      <aside class="rail">
        <div class="brand">
          <img src="/brand/pig.webp" alt="牧知绿色小猪" /><strong v-if="!collapsed">牧知</strong
          ><span v-if="!collapsed">MuZhi</span>
        </div>
        <div class="rail-body">
          <div v-if="!collapsed" class="rail-caption">
            {{ role === 'admin' ? '平台管理' : '业务空间' }}
          </div>
          <ElMenu :default-active="page" :collapse="collapsed" :collapse-transition="false" @select="go">
            <ElMenuItem v-for="item in items" :index="item" :key="item">
              <HugeiconsIcon :icon="nav[item][1]" :size="20" />
              <template #title
                ><span>{{
                  item === 'home' && role === 'admin' ? '平台概览' : nav[item][0]
                }}</span></template
              >
            </ElMenuItem>
          </ElMenu>
        </div>
        <div class="rail-foot">
          <ElLink href="/icons" :underline="'never'" aria-label="图标图鉴"
            ><HugeiconsIcon :icon="Layers01Icon" :size="19" /><span v-if="!collapsed"
              >图标图鉴</span
            ></ElLink
          >
          <ElDivider />
          <ElButton :icon="actionIcon.reset" text @click="reset" aria-label="重置演示">{{
            collapsed ? '重置' : '重置演示数据'
          }}</ElButton>
        </div>
      </aside>
      <div class="work-area">
        <header class="app-bar">
          <ElButton class="desktop-only" text circle aria-label="折叠导航" @click="collapsed = !collapsed"
            ><HugeiconsIcon :icon="SidebarLeftIcon" :size="21"
          /></ElButton>
          <ElButton class="mobile-only" text circle aria-label="打开导航" @click="smallMenu = true"
            ><HugeiconsIcon :icon="Menu01Icon" :size="21"
          /></ElButton>
          <ElDivider direction="vertical" />
          <div class="space-name">
            <HugeiconsIcon :icon="role === 'admin' ? Layers01Icon : BarnsIcon" :size="20" />{{
              role === 'admin' ? '牧知管理平台' : '青禾示范猪场'
            }}
          </div>
          <ElTag class="demo-tag" size="small" type="info" effect="plain">演示</ElTag>
          <div class="bar-actions">
            <ElSelect
              class="role-picker"
              :model-value="role"
              aria-label="切换演示角色"
              @change="switchRole"
            >
              <ElOption v-for="(r, key) in roles" :key="key" :label="r.role" :value="key" />
            </ElSelect>
            <ElBadge :is-dot="true" :hidden="!unseen || !notifications.length" :offset="[-5, 6]">
              <ElButton
                text
                circle
                aria-label="消息中心"
                @click="showMessages"
                ><HugeiconsIcon :icon="Notification02Icon" :size="21"
              /></ElButton>
            </ElBadge>
            <ElDivider direction="vertical" />
            <ElAvatar :size="34">{{ user.name[0] }}</ElAvatar
            ><strong>{{ user.name }}</strong>
          </div>
        </header>
        <main :key="route.path" class="workspace">
          <section class="welcome" v-if="page === 'home'">
            <div class="day">
              <HugeiconsIcon :icon="Calendar03Icon" :size="16" />2026 年 12 月 24 日　星期四
            </div>
            <h1>上午好，{{ user.greeting }}</h1>
            <p v-if="role === 'manager'">
              今日有 <b>{{ demo.reports.filter((r) => !r.owner).length }}</b> 条异常待分派，<b>{{
                demo.checks.filter((t) => !t.done).length
              }}</b>
              项巡检待完成
            </p>
            <p v-else-if="role === 'worker'">
              今日负责 1 号舍，剩余
              <b>{{ demo.checks.filter((t) => !t.done && t.person === user.name).length }}</b> 项巡检
            </p>
            <p v-else-if="role === 'vet'">
              今日有
              <b>{{
                demo.reports.filter((r) => r.owner === user.name && r.state === '待接诊').length
              }}</b>
              条待接诊，<b>{{
                demo.reports.filter((r) => r.owner === user.name && r.state === '待复查').length
              }}</b>
              例待复查
            </p>
            <p v-else>公共知识库与平台服务运行概况</p>
          </section>
          <Overview
            v-if="page === 'home' || page === 'stats'"
            :role="role"
            :stats="page === 'stats'"
            @navigate="go"
          />
          <Operations
            v-if="['home', 'checks', 'reports', 'queue', 'cases'].includes(page) && role !== 'admin'"
            :role="role"
            :page="page"
            @navigate="go"
          />
          <Knowledge
            v-if="page === 'library' || page === 'review' || (page === 'home' && role === 'admin')"
            :role="role"
            :page="page"
          />
          <Assistant v-if="page === 'ai'" :role="role" />
          <Directory
            v-if="['farm', 'team', 'access', 'logs', 'models'].includes(page)"
            :page="page"
            :role="role"
          />
        </main>
      </div>
      <MzDrawer v-model="smallMenu" direction="ltr" size="260px" title="牧知">
        <ElMenu :default-active="page" @select="go">
          <ElMenuItem v-for="item in items" :key="item" :index="item">
            <span class="mz-option-label"><HugeiconsIcon :icon="nav[item][1]" :size="16" aria-hidden="true" />{{ nav[item][0] }}</span>
          </ElMenuItem>
        </ElMenu>
        <ElLink href="/icons" :icon="actionIcon.topView">图标图鉴</ElLink><ElButton :icon="actionIcon.reset" text @click="reset">重置演示</ElButton>
      </MzDrawer>
      <MzDrawer v-model="alerts" title="消息中心" size="min(430px,100%)">
        <ElEmpty v-if="!notifications.length" description="暂无新消息" />
        <div class="notification" v-for="n in notifications" :key="n.title">
          {{ n.title
          }}<ElButton link type="primary" @click="go(n.target)"
            >查看<HugeiconsIcon :icon="ArrowRight01Icon" :size="16"
          /></ElButton>
        </div>
      </MzDrawer>
    </div>
  </ElConfigProvider>
</template>
