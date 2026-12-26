<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import { onlineDecision } from '../../core/field'
import { clinicalEvent } from '../../../../shared/clinical-notices'
import { onLoad, onShow, onHide } from '@dcloudio/uni-app'
import {
  me,
  farm,
  vet,
  worker,
  todoTemplateId,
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
import { channelLabel, deliveryLabel, mayRetry, reminderChannels, type Channel, type ReminderChannel, type Reminders } from '../../core/reminder-channels'
const reminders = ref<Reminders>()
const reminderProblem = ref('')
const profileAvatarFailed = ref(false)
watch(() => profile.value?.avatarData, () => { profileAvatarFailed.value=false })
const channels = computed(() => reminderChannels(reminders.value))
const templateId = todoTemplateId
const requesting = ref(false)
const permissionHint = ref('')
let permissionEpoch = 0
function invalidateConsent() {
  permissionEpoch++
  requesting.value = false
  permissionHint.value = ''
}
watch(scope, invalidateConsent, {flush:'sync'})
function requestReminder() {
  if (!templateId || !farm.value || !me.value || requesting.value || hidden.value) return
  const current = scope.value, attempt = ++permissionEpoch
  const live = () => attempt === permissionEpoch && current === scope.value && !hidden.value
  requesting.value = true
  permissionHint.value = ''
  function finish(message:string) {
    if (!live()) return
    requesting.value = false
    permissionHint.value = message
  }
  if (typeof uni.requestSubscribeMessage !== 'function') return finish('当前环境暂不支持微信订阅')
  try {
    uni.requestSubscribeMessage({
      tmplIds:[templateId],
      async success(result) {
        if (!live()) return
        if (Reflect.get(result, templateId) !== 'accept') return finish('本次未授权，仍可查看站内待办')
        try {
          const {code} = await uni.login({provider:'weixin'})
          if (!code || !live()) return finish('未登记提醒，请重试')
          await field('/wechat-reminders','POST',{code,templateId})
          finish('已授权当前猪场一次提醒，实际送达以微信为准')
        } catch { finish('未确认登记结果，请查看站内待办。不会自动重发。') }
      },
      fail(){ finish('微信授权失败，请检查订阅消息设置') },
    })
  } catch { finish('暂时无法请求微信授权') }
}
onLoad(query => { if (query?.entry === 'todo') tab.value = 0 })
async function refreshReminders() {
  reminderProblem.value = ''
  const context = scope.value
  try {
    const data = await api<Reminders>('/me/reminders')
    if (context === scope.value && !hidden.value) reminders.value = data
  } catch (e) {
    if (context === scope.value && !hidden.value) { reminders.value = undefined; reminderProblem.value = describe(e) }
  }
}
function reminder(action?: string, channel?: Channel) {
  run(async () => {
    if (action !== undefined) await api('/me/reminders' + action,'POST',channel ? {channel} : {})
    await refreshReminders()
  })
}
async function consent(channel: ReminderChannel) {
  if (busy.value || (!channel.subscriptionId && (!channel.configured || !channel.eligible))) return
  const id = channel.subscriptionId, context = scope.value
  const decision = await uni.showModal({
    title: (id ? '退订' : '订阅') + channelLabel(channel.channel),
    content: id ? '取消本渠道未发送的提醒，保留站内通知。' : channel.channel === 'EMAIL'
      ? '同意向本人已验证邮箱发送固定新待办提示；不包含猪场、病例或任务详情。邮箱变更后自动退订，详情需登录查看。'
      : '同意向组织网关发送账号标识及固定新待办模板，详情需登录查看。',
  })
  if (!decision.confirm || context !== scope.value || hidden.value) return
  const latest=channels.value.find(item=>item.channel===channel.channel)
  if (!latest || latest.subscriptionId!==id || (!id && (!latest.configured || !latest.eligible))) return
  reminder(id ? '/' + id + '/stop' : '', id ? undefined : channel.channel)
}
function retryDelivery(channel: ReminderChannel,row: NonNullable<ReminderChannel['items']>[number]) {
  const latest = channels.value.find(item=>item.channel===channel.channel && item.subscriptionId===channel.subscriptionId)
  const delivery = latest?.items?.find(item=>item.id===row.id)
  if (latest && delivery && mayRetry(latest,delivery)) reminder('/deliveries/' + delivery.id + '/retry')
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
  workId: string
  login?: string
  rowVersion: number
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
function noticeTitle(item: Item) {
  const event = clinicalEvent(item.event)
  if (item.kind !== 'INCIDENT') return [item.title, event].filter(Boolean).join(' · ')
  const number = item.sourceId?.slice(0, 8).toUpperCase()
  const withdrawn = item.resolution === 'WITHDRAWN' || item.event === 'TRIAGE_WITHDRAW'
  return [item.title, number, withdrawn ? '上报已撤销' : event].filter(Boolean).join(' · ')
}
const filters = [
  { label:'待处理', key:'PENDING' }, { label:'已超时', key:'OVERDUE' },
  { label:'已完成', key:'DONE' }, { label:'已取消', key:'CANCELLED' }, { label:'全部状态', key:'' },
]
const progress: Record<string,string> = {
  OPEN:'待处理', UNASSIGNED:'待分派', DONE:'已完成', CANCELLED:'已取消',
  EXPIRED:'已失效', ACCEPTED:'已接受', DECLINED:'已拒绝', REVOKED:'已撤回', REJECTED:'已拒绝',
}
const selectedFilter = ref(0), taskCursor = ref(''), duty = ref<Item>(), dutyResult = ref('')
const invitations = ref<Item[]>([]), inviteCursor = ref('')
const canFinish = computed(() => !!duty.value && duty.value.kind === 'DUTY' &&
  duty.value.status === 'OPEN' && !!duty.value.login && duty.value.login === me.value?.user.login && enabled.value)
let generation = 0
const tasks = ref<Item[]>([]),
  notes = ref<Item[]>([]),
  cursor = ref(''),
  loaded = ref(false)
watch(
  scope,
  () => {
    reminders.value = undefined
    reminderProblem.value = ''
    generation++
    tasks.value = []
    selectedFilter.value = 0
    duty.value = undefined
    taskCursor.value = dutyResult.value = inviteCursor.value = ''
    invitations.value = []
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
async function invitationPage(next = '') {
  const current = generation
  const page = await api<{items:Item[]; nextCursor?:string}>('/me/work-items?limit=15' +
    (next ? '&cursor=' + encodeURIComponent(next) : ''))
  if (current !== generation || hidden.value || farm.value || !page.items) return
  const own = page.items.filter(row => row.kind === 'INVITATION' && row.login === me.value?.user.login)
  invitations.value = next ? invitations.value.concat(own) : own
  inviteCursor.value = page.nextCursor || ''
}
async function workPage(next = '') {
  const current = generation
  const status = filters[selectedFilter.value].key
  const args = (status ? 'status=' + status + '&' : '') + 'limit=8' +
    (next ? '&cursor=' + encodeURIComponent(next) : '')
  const page = await field<{items:Item[]; nextCursor?:string}>('/work-items?' + args)
  if (current !== generation || hidden.value) return
  const previous = next ? tasks.value : []
  tasks.value = previous.concat(page.items.filter(t => !previous.some(old => old.id === t.id)))
  taskCursor.value = page.nextCursor || ''
  loaded.value = true
}
function filterWork(value: string | number) {
  if (!filters[Number(value)]) return
  run(async () => {
    selectedFilter.value = Number(value)
    tasks.value = []
    loaded.value = false
    taskCursor.value = ''
    await workPage()
  })
}
function closeDuty() {
  duty.value = undefined
  dutyResult.value = ''
}
function completeDuty() {
  const task = duty.value, reason = dutyResult.value.trim(), current = generation, identity = scope.value
  if (!task || !canFinish.value || !reason || reason.length > 240) return
  run(async () => {
    const ok = await uni.showModal({title:'确认办结日常事务', content:task.title + ' · ' + reason})
    if (!ok.confirm || generation !== current || hidden.value || !canFinish.value || task !== duty.value) return
    try {
      await onlineDecision(identity, '/work-items/' + task.workId + '/complete', task.rowVersion, reason)
    } catch (e) {
      if (current !== generation) return
      if (e instanceof Error && e.message === 'DECISION_UNCERTAIN') {
        closeDuty()
        error.value = '尚未收到确认。请到工作页草稿中核对办结回执，切勿重复提交。'
        return
      }
      if (e instanceof Error && 'status' in e && [403,404,409,412].includes(Number(e.status))) {
        closeDuty()
        tasks.value = []
        taskCursor.value = ''
        error.value = '事务或权限已变化，请刷新后核对。'
        return
      }
      throw e
    }
    if (current !== generation) return
    closeDuty()
    uni.showToast({title:'日常事务已办结'})
    await load()
  })
}
async function load() {
  if (!me.value) return
  loaded.value = false
  if (enabled.value && tab.value === 0) return workPage()
  const inbox = !farm.value ? invitationPage() : enabled.value
    ? notifications().then(() => { loaded.value = true })
    : Promise.resolve()
  // Keep the busy guard until sibling requests settle, even on an inbox failure.
  const [result] = await Promise.allSettled([inbox, loadProfile(), refreshReminders()])
  if (result.status === 'rejected') throw result.reason
}
async function notifications(next = '') {
  const page = await field<{ items: Item[]; nextCursor: string }>(
    '/notifications?limit=15' + (next ? '&cursor=' + encodeURIComponent(next) : ''),
  )
  notes.value = next ? notes.value.concat(page.items) : page.items
  cursor.value = page.nextCursor
}
function inspect(row: Item, notification = false) {
  return run(async () => {
    const current = generation
    const path = notification ? '/notifications/' : '/work-items/'
    const live = await field<Item>(path + row.id)
    if (current !== generation || hidden.value || live.id !== row.id) return
    if (notification && !live.readAt) {
      await field(path + row.id + '/read', 'PUT')
      row.readAt = new Date().toISOString()
    }
    if (current !== generation || hidden.value) return
    if (live.kind === 'DUTY') {
      if (!/^[a-f0-9-]{36}$/.test(live.workId) || !Number.isSafeInteger(live.rowVersion)) throw Error('事务编号异常，请刷新')
      duty.value = live
      dutyResult.value = ''
      return
    }
    const url = destination(live.kind, live.sourceId)
    if (url) await uni.navigateTo({ url })
    else
      await uni.showModal({
        title: live.title,
        content: live.kind === 'HEALTH_SIGNAL'
          ? '请在 Web 工作台的「健康预警」核对触发位置和处理状态。'
          : live.resolution || '请在 Web 消息中心查看详情和处理。',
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
    await load()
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
  if (busy.value) return
  closeDuty()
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
  generation++
  closeDuty()
  invalidateConsent()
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
        <view v-if="invitations.length" class="heading">我的入场邀请</view>
        <view v-for="row in invitations" :key="row.id" class="reminder-delivery">
          <view>{{ row.title }} · {{ progress[row.resolution || ''] || progress[row.status] || '请核对' }}</view>
          <view v-if="row.dueAt && row.status === 'OPEN'" class="muted">有效至 {{ new Date(row.dueAt).toLocaleString() }}</view>
        </view>
        <button v-if="inviteCursor" :disabled="busy" @tap="run(() => invitationPage(inviteCursor))">更多邀请</button>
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
      <view v-if="duty && enabled" class="card">
        <view class="heading">日常事务 · {{progress[duty.status]}}</view>
        <view>{{duty.title}}</view>
        <view class="muted">{{duty.pen}} · {{duty.login || '待分派'}}</view>
        <view v-if="duty.dueAt" :class="duty.overdue ? 'warning' : 'muted'">截止 {{new Date(duty.dueAt).toLocaleString()}}</view>
        <view v-if="duty.resolution">处理结果 · {{duty.resolution}}</view>
        <template v-if="canFinish">
          <textarea v-model="dutyResult" :maxlength="240" placeholder="请填写实际处理结果（必填）"/>
          <button type="primary" :disabled="busy || !dutyResult.trim()" @tap="completeDuty">办结事务</button>
        </template>
        <button :disabled="busy" @tap="closeDuty">返回列表</button>
      </view>
      <template v-else-if="enabled && tab === 0">
        <image class="hero" mode="aspectFill" src="/static/muzhi/inspection.jpg" />
        <button v-if="canReport" type="primary" @tap="work('report')">临时异常上报</button>
        <view class="line">
          <view class="heading grow">我的待办</view>
          <picker :range="filters" range-key="label" :value="selectedFilter" :disabled="busy" @change="filterWork($event.detail.value)">
            {{filters[selectedFilter].label}} · 筛选
          </picker>
        </view>
        <view v-if="loaded && !tasks.length" class="card muted">暂无待办</view>
        <view v-for="t in tasks" @tap="inspect(t)" :key="t.id" class="card"
          ><view>{{ t.title }} · {{progress[t.status] || '待核对'}}</view
          ><view :class="t.overdue ? 'warning' : 'muted'"
            >{{ t.pen }} {{ t.overdue ? '已超时' : '' }}
            {{ t.dueAt ? new Date(t.dueAt).toLocaleString() : '' }}</view
          ></view
        >
        <button v-if="taskCursor" :loading="busy" :disabled="busy" @tap="run(() => workPage(taskCursor))">更多待办</button>
      </template>
      <template v-if="!duty && (!enabled || tab === 3)">
        <view class="card line" @tap="openProfile">
          <image v-if="profile?.avatarData && !profileAvatarFailed" class="account-avatar" :src="profile.avatarData" mode="aspectFill" @error="profileAvatarFailed=true" />
          <view v-else class="account-avatar account-avatar-default">{{ (profile?.displayName || me.user.login).slice(0,1).toUpperCase() }}</view>
          <view class="grow"><view class="heading">{{ profile?.displayName || me.user.login }}</view><view class="muted">个人资料 · 头像 · 邮箱验证</view></view>
          <button size="mini" :disabled="busy" @tap.stop="openProfile">个人中心</button>
        </view>
        <view class="card">
          <view class="line">
            <view class="grow heading">外部待办提醒</view>
            <button size="mini" :disabled="busy" @tap="reminder()">{{ reminders ? '刷新' : '查看设置' }}</button>
          </view>
          <view class="muted">仅固定待办提示，不含业务详情。站内通知始终保留。</view>
          <view v-if="templateId && farm" class="reminder-channel">
            <view class="muted">仅提醒本场下一条个人待办，24 小时内有效。重新授权覆盖上次，切场或退出后失效。</view>
            <button size="mini" :disabled="busy || requesting" @tap="requestReminder">授权一次微信待办提醒</button>
            <view v-if="permissionHint" class="muted">{{permissionHint}}</view>
          </view>
          <view v-if="reminderProblem" class="warning">{{ reminderProblem }}</view>
          <view v-for="channel in channels" :key="channel.channel" class="reminder-channel">
            <view class="line">
              <view class="grow">
                <view>{{ channelLabel(channel.channel) }}</view>
                <view class="muted">{{ channel.subscriptionId ? '已订阅' : '未订阅' }} · {{ channel.configured ? '服务已配置' : '服务未启用' }}</view>
                <view v-if="channel.channel==='EMAIL' && !channel.eligible" class="muted">请先在个人中心验证邮箱。</view>
              </view>
              <button v-if="channel.subscriptionId || (channel.configured && channel.eligible)" size="mini" :disabled="busy" @tap="consent(channel)">
                {{ channel.subscriptionId ? '退订' : '订阅' }}
              </button>
              <button v-else-if="channel.channel==='EMAIL' && !channel.eligible" size="mini" :disabled="busy" @tap="openProfile">验证邮箱</button>
            </view>
            <view v-for="row in channel.items || []" :key="row.id" class="reminder-delivery">
              <view class="muted">{{ deliveryLabel(row) }}<text v-if="row.createdAt"> · {{ new Date(row.createdAt).toLocaleString() }}</text></view>
              <view v-if="row.nextAt && row.state==='WAITING'" class="muted">预计下次处理 {{ new Date(row.nextAt).toLocaleString() }}</view>
              <button v-if="mayRetry(channel,row)" size="mini" :disabled="busy" @tap="retryDelivery(channel,row)">重新投递</button>
            </view>
          </view>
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
            ><text class="grow" @tap="inspect(n, true)">{{ noticeTitle(n) }}</text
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
.reminder-channel{border-top:1px solid #dae5e2;margin-top:18rpx;padding-top:18rpx}
.reminder-delivery{margin-top:10rpx;padding:12rpx;background:#f3f7f6;border-radius:10rpx}
</style>
