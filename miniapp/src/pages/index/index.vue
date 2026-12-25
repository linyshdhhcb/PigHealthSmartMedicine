<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import { clinicalEvent } from '../../../../shared/clinical-notices'
import { onShow, onHide } from '@dcloudio/uni-app'
import {
  me,
  farm,
  vet,
  worker,
  canReport,
  scope,
  refresh,
  select,
  login,
  logout,
  api,
  field,
  describe,
  destination,
  profile,
  loadProfile,
} from '../../core/session'
type Reminders = {
  configured: boolean
  subscriptionId?: string
  items?: { state: string; retries: number; id: string }[]
}
const reminders = ref<Reminders>()
const profileAvatarFailed = ref(false)
watch(() => profile.value?.avatarData, () => { profileAvatarFailed.value=false })
const failures = computed(
  () => reminders.value?.items?.filter((r) => r.state === 'FAILED' && r.retries < 3) ?? [],
)
function reminder(action?: string) {
  run(async () => {
    if (action !== undefined) await api('/me/reminders' + action, 'POST', {})
    reminders.value = await api<Reminders>('/me/reminders')
  })
}
function consent() {
  const id = reminders.value?.subscriptionId
  const current = scope.value
  uni.showModal({
    title: id ? '退订外部提醒' : '订阅外部提醒',
    content: id
      ? '取消未发送的提醒，保留站内通知。'
      : '所有空间的新待办会向组织网关发送账号标识和固定提醒模板，详情需登录查看。',
    success: (r) => {
      if (r.confirm && current === scope.value) reminder(id ? '/' + id + '/stop' : '')
    },
  })
}
const account = ref(''),
  password = ref(''),
  invite = ref(''),
  binding = ref(false),
  busy = ref(false),
  error = ref(''),
  tab = ref(0),
  hidden = ref(false)
const tabs = [
  ['dashboard', '首页'],
  ['assignment', '工作'],
  ['assistant', '助手'],
  ['profile', '我的'],
]
const enabled = computed(() => farm.value && (vet.value || worker.value))
type Item = {
  kind: string
  sourceId: string
  status: string
  resolution?: string
  id: string
  title: string
  pen?: string
  dueAt?: string
  event?: string
  readAt?: string
  overdue?: boolean
}
const tasks = ref<Item[]>([]),
  notes = ref<Item[]>([]),
  cursor = ref(''),
  loaded = ref(false)
watch(
  scope,
  () => {
    reminders.value = undefined
    tasks.value = []
    notes.value = []
    cursor.value = ''
    tab.value = 0
    loaded.value = false
    invite.value = ''
    error.value = ''
  },
  { flush: 'sync' },
)
async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (e) {
    error.value = describe(e)
  } finally {
    busy.value = false
  }
}
async function load() {
  if (me.value && (!enabled.value || tab.value === 3)) {
    // Personal profile is account-scoped; request failure must not block dashboard or notifications.
    try { await loadProfile() } catch {}
  }
  if (!enabled.value) return
  loaded.value = false
  if (tab.value === 0) tasks.value = (await field<{ tasks: { items: Item[] } }>('/dashboard')).tasks.items
  else await notifications()
  loaded.value = true
}
async function notifications(next = '') {
  const page = await field<{ items: Item[]; nextCursor: string }>(
    '/notifications?limit=15' + (next ? '&cursor=' + encodeURIComponent(next) : ''),
  )
  notes.value = next ? notes.value.concat(page.items) : page.items
  cursor.value = page.nextCursor
}
function inspect(row: Item, notification = false) {
  run(async () => {
    const path = notification ? '/notifications/' : '/work-items/'
    const live = await field<Item>(path + row.id)
    if (notification && !live.readAt) {
      await field(path + row.id + '/read', 'PUT')
      row.readAt = new Date().toISOString()
    }
    const url = destination(live.kind, live.sourceId)
    if (url) await uni.navigateTo({ url })
    else
      await uni.showModal({
        title: live.title,
        content: live.resolution || '请在 Web 消息中心查看详情和处理。',
        showCancel: false,
      })
  })
}
function read(row: Item) {
  run(async () => {
    await field('/notifications/' + row.id + '/read', 'PUT')
    row.readAt = new Date().toISOString()
  })
}
function toggleBinding() {
  binding.value = !binding.value
  password.value = ''
  error.value = ''
}
function enter() {
  run(async () => {
    const credentials = binding.value
      ? { login: account.value.trim(), password: password.value }
      : undefined
    password.value = ''
    await login(credentials)
    account.value = ''
    binding.value = false
    await load()
  })
}
function change(id: string | null) {
  run(async () => {
    if (
      farm.value &&
      !(
        await uni.showModal({
          title: '切换猪场',
          content: '已保存的草稿留在原猪场，未保存的输入将清空。',
        })
      ).confirm
    )
      return
    await select(id)
    await load()
  })
}
function accept(decline: boolean) {
  run(async () => {
    await api('/invitations/' + (decline ? 'decline' : 'accept'), 'POST', {
      invitationToken: invite.value.trim(),
    })
    invite.value = ''
    await refresh()
    uni.showToast({ title: decline ? '已拒绝' : '已接受' })
  })
}
function leave(unlink: boolean) {
  run(async () => {
    if (
      (
        await uni.showModal({
          title: unlink ? '解绑微信' : '退出登录',
          content:
            (unlink ? '所有关联的小程序会话将失效。' : '') +
            '将清除本账号在本机的所有草稿，请先确认提交结果。',
        })
      ).confirm
    )
      await logout(unlink)
  })
}
function openProfile() {
  if (!busy.value && me.value) uni.navigateTo({url:'/pages/profile/index'})
}
function articles() {
  if (!busy.value && farm.value) uni.navigateTo({ url: '/pages/articles/index' })
}
function work(mode = '') {
  if (!busy.value) uni.navigateTo({ url: '/pages/work/index?mode=' + mode })
}
function go(i: number) {
  if (i === 1) return work()
  if (i === 2 && !busy.value) return uni.navigateTo({ url: '/pages/assistant/index' })
  run(async () => {
    tab.value = i
    await load()
  })
}
function reload() {
  run(async () => {
    await refresh()
    hidden.value = false
    await load()
  })
}
onHide(() => {
  password.value = ''
  invite.value = ''
  hidden.value = true
})
onShow(() => {
  if (me.value && !busy.value) reload()
  else hidden.value = false
})
</script>
<template>
  <view class="screen">
    <view class="line"
      ><image class="logo" src="/static/muzhi/pig.jpg" /><view class="grow"
        ><view class="heading">{{ farm?.name || '牧知' }}</view
        ><view class="muted"
          >{{ me?.user.login || '生猪健康管理' }} {{ vet ? '兽医' : '' }}
          {{ worker ? '养殖人员' : '' }}</view
        ></view
      ><button v-if="me" size="mini" :disabled="busy" @tap="reload">刷新</button></view
    >
    <view v-if="error" class="warning">{{ error }}</view>
    <view v-if="!me" class="card">
      <image class="hero" mode="aspectFill" src="/static/muzhi/farm.jpg" />
      <view class="heading">{{ binding ? '绑定当前微信' : '微信登录' }}</view>
      <view v-if="binding"
        ><input v-model="account" placeholder="牧知账号" /><input
          v-model="password"
          password
          placeholder="账号密码"
      /></view>
      <button
        type="primary"
        :loading="busy"
        :disabled="busy || (binding && (!account.trim() || !password))"
        @tap="enter"
      >
        {{ binding ? '确认绑定并登录' : '使用微信登录' }}
      </button>
      <button :disabled="busy" @tap="toggleBinding">
        {{ binding ? '返回微信登录' : '首次使用，绑定牧知账号' }}
      </button>
    </view>
    <view v-else-if="hidden" class="card">请刷新以核验当前身份</view>
    <template v-else>
      <view v-if="!farm" class="card">
        <view class="heading">选择猪场</view>
        <button v-for="s in me.spaces" :key="s.id" :disabled="busy" @tap="change(s.id)">
          {{ s.name }}
        </button>
        <view v-if="!me.spaces.length" class="muted"
          >暂无可用猪场。请接受邀请，平台业务请在 Web 办理。</view
        >
        <input v-model="invite" password placeholder="粘贴邀请凭证" />
        <view class="line"
          ><button type="primary" :disabled="busy || !invite.trim()" @tap="accept(false)">接受邀请</button
          ><button :disabled="busy || !invite.trim()" @tap="accept(true)">拒绝邀请</button></view
        >
      </view>
      <view v-else-if="!enabled" class="card">当前身份仅支持 Web 办理业务。</view>
      <view v-if="farm && (tab === 0 || !enabled)" class="card line">
        <view class="grow"><view class="heading">健康科普</view><view class="muted">阅读已发布的疾病防控、饲养管理和兽医科普文章</view></view>
        <button size="mini" type="primary" :disabled="busy" @tap="articles">阅读文章</button>
      </view>
      <template v-if="enabled && tab === 0">
        <image class="hero" mode="aspectFill" src="/static/muzhi/inspection.jpg" />
        <button v-if="canReport" type="primary" @tap="work('report')">临时异常上报</button>
        <view class="heading">我的待办</view>
        <view v-if="loaded && !tasks.length" class="card muted">暂无待办</view>
        <view v-for="t in tasks" @tap="inspect(t)" :key="t.id" class="card"
          ><view>{{ t.title }}</view
          ><view :class="t.overdue ? 'warning' : 'muted'"
            >{{ t.pen }} {{ t.overdue ? '已超时' : '' }}
            {{ t.dueAt ? new Date(t.dueAt).toLocaleString() : '' }}</view
          ></view
        >
      </template>
      <template v-if="!enabled || tab === 3">
        <view class="card line" @tap="openProfile">
          <image v-if="profile?.avatarData && !profileAvatarFailed" class="account-avatar" :src="profile.avatarData" mode="aspectFill" @error="profileAvatarFailed=true" />
          <view v-else class="account-avatar account-avatar-default">{{ (profile?.displayName || me.user.login).slice(0,1).toUpperCase() }}</view>
          <view class="grow"><view class="heading">{{ profile?.displayName || me.user.login }}</view><view class="muted">个人资料 · 头像 · 邮箱验证</view></view>
          <button size="mini" :disabled="busy" @tap.stop="openProfile">个人中心</button>
        </view>
        <view class="card">
          <view class="line"
            ><view class="grow">外部待办提醒</view
            ><button size="mini" :disabled="busy" @tap="reminder()">
              {{ reminders ? '刷新' : '查看设置' }}
            </button></view
          >
          <template v-if="reminders">
            <view class="muted"
              >{{ reminders.subscriptionId ? '已订阅' : '未订阅' }} ·
              {{ reminders.configured ? '所有空间' : '网关暂不可用' }}</view
            >
            <button
              v-if="reminders.subscriptionId || reminders.configured"
              :disabled="busy"
              @tap="consent"
            >
              {{ reminders.subscriptionId ? '退订提醒' : '订阅提醒' }}
            </button>
            <view v-for="r in failures" :key="r.id"
              ><view class="muted">投递失败 · {{ r.id }}</view
              ><button
                :disabled="busy || !reminders.configured"
                @tap="reminder('/deliveries/' + r.id + '/retry')"
              >
                重新投递
              </button></view
            >
          </template>
        </view>
        <view class="card">
          <button v-if="enabled" @tap="work('drafts')">草稿与补传</button
          ><button v-if="farm" :disabled="busy" @tap="change(null)">切换猪场或处理邀请</button>
          <button :disabled="busy" @tap="leave(true)">解绑微信</button
          ><button :disabled="busy" @tap="leave(false)">退出登录</button>
        </view>
        <template v-if="enabled">
          <view class="heading">猪场通知</view>
          <view v-if="loaded && !notes.length" class="card muted">暂无通知</view>
          <view v-for="n in notes" :key="n.id" class="card line"
            ><text class="grow" @tap="inspect(n, true)"
              >{{ n.title
              }}<text v-if="clinicalEvent(n.event)"> · {{ clinicalEvent(n.event) }}</text></text
            ><button v-if="!n.readAt" size="mini" :disabled="busy" @tap="read(n)">标为已读</button></view
          >
          <button v-if="cursor" :disabled="busy" @tap="run(() => notifications(cursor))">更多通知</button>
        </template>
      </template>
      <view v-if="enabled" class="dock line"
        ><view
          v-for="(item, i) in tabs"
          :key="item[0]"
          class="grow"
          :class="{ selected: i === tab }"
          @tap="go(i)"
          ><image class="icon" :src="'/static/muzhi/' + item[0] + '.png'" />{{ item[1] }}</view
        ></view
      >
    </template>
  </view>
</template>

<style scoped>
.account-avatar{width:92rpx;height:92rpx;border-radius:50%;flex-shrink:0}
.account-avatar-default{display:flex;align-items:center;justify-content:center;background:#007c60;color:white;font-size:34rpx}
</style>
