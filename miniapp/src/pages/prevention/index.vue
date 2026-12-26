<script setup lang="ts">
import { ref, computed } from 'vue'
import { onLoad, onHide, onShow } from '@dcloudio/uni-app'
import { box, field, refresh, scope, describe, farm } from '../../core/session'
import { owner, transmit } from '../../core/field'
import { type Draft, uuid } from '../../core/outbox'
type Task = {
  id: string
  code: string
  title: string
  revision: number
  rowVersion: number
  worker: boolean
  ownerActive: boolean
  house: string
  penId: string
  pen: string
  batch: string
  targetCount: number
  completed: number
  status: string
  blocked: string
  windowStart: string
  windowEnd: string
  reason: string
  reviewRequired: string
  reviewNote: string
  history?: { revision: number; assignedAt?: string }[]
  handovers?: { planVersion: number; previousVet: string; nextVet: string; changedAt: string }[]
  medicated: boolean
  prescriptionId?: string
}
const initial = scope.value
const active = computed(() => scope.value === initial && !!farm.value)
const rows = ref<Task[]>([]),
  item = ref<Task>(),
  busy = ref(false),
  error = ref(''),
  amount = ref(''),
  reason = ref(''),
  day = ref(''),
  clock = ref('')
const remaining = computed(() => (item.value ? item.value.targetCount - item.value.completed : 0))
const labels: Record<string, string> = {
  DRAFT: '草稿',
  READY: '待派发',
  ASSIGNED: '待执行',
  REVIEW: '待复查',
  HOLD: '待调整',
  CLOSED: '已复查',
  CANCELLED: '已取消',
  VET_INACTIVE: '责任兽医授权失效，等待管理者交接',
  VET_HANDOVER: '已交接，需核对剩余任务',
  DRAFT_CANCELLED: '计划草稿已取消',
  MISSED: '已错过时间窗',
  MOVED: '存栏变化',
  REASSIGN: '派发权限变化',
  RX_INVALID: '处方状态变化',
}
let hidden = false,
  reload = false,
  seq = 0
function run(fn: () => Promise<void>) {
  if (!active.value || busy.value) return
  busy.value = true
  error.value = ''
  fn()
    .catch((e) => (error.value = describe(e)))
    .finally(() => {
      busy.value = false
      if (reload && !hidden) {
        reload = false
        run(() => load())
      }
    })
}
async function load(id = '') {
  const generation = ++seq
  rows.value = []
  item.value = undefined
  amount.value = reason.value = ''
  await refresh()
  if (!active.value || generation !== seq) return
  if (!id) {
    const data = await field<Task[]>('/prevention-targets')
    if (seq === generation) rows.value = data
  } else {
    const data = await field<Task>('/prevention-targets/' + id)
    if (seq !== generation) return
    item.value = data
    const now = new Date()
    const stamp = new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString()
    day.value = stamp.slice(0, 10)
    clock.value = stamp.slice(11, 16)
  }
}
function rx() {
  if (item.value?.prescriptionId)
    uni.navigateTo({ url: '/pages/prescriptions/index?id=' + item.value.prescriptionId })
}
function save(now: boolean) {
  run(async () => {
    const t = item.value!
    const path = '/prevention-targets/' + t.id + '/feedback'
    function checkPending() {
      if (box.list(owner(initial)).some((d) => d.path === path && d.version === t.rowVersion))
        throw Error('本次派发已有本机记录，请到工作页草稿核对并补传，勿重复执行。')
    }
    checkPending()
    const n = Number(amount.value)
    if (!amount.value.trim() || !Number.isInteger(n) || n < 0 || n > remaining.value)
      throw Error('请核对本次实际完成头数')
    if (n !== remaining.value && !reason.value.trim()) throw Error('请说明未完成原因')
    const when = new Date(day.value + 'T' + clock.value + ':00')
    if (Math.floor(when.getTime() / 60000) === Math.floor(Date.now() / 60000)) when.setTime(Date.now())
    const assigned = t.history?.find(h => h.revision === t.revision)?.assignedAt
    if (assigned && when.getTime() < Date.parse(assigned))
      throw Error('实际发生时间不能早于本次派发时间')
    if (!(
      when.getTime() >= Date.parse(t.windowStart) &&
      when.getTime() < Date.parse(t.windowEnd) &&
      when.getTime() <= Date.now()
    ))
      throw Error('请核对实际时间和任务时间窗')
    if (
      !(
        await uni.showModal({
          title: '核对防疫反馈',
          content:
            t.pen + ' · ' + t.batch + '，本次完成 ' + n + ' 头，剩余 ' + (remaining.value - n) + ' 头。',
        })
      ).confirm ||
      t !== item.value
    )
      return
    checkPending()
    const d: Draft = {
      ...owner(initial),
      key: uuid(),
      title:
        '防疫 · ' + t.code + ' · V' + t.revision + ' · ' + t.house + ' · ' + t.pen + ' · ' + n + ' 头',
      kind: 'command',
      path,
      preventionPenId: t.penId,
      version: t.rowVersion,
      state: 'draft',
      saved: Date.now(),
      payload: { completed: n, reason: reason.value.trim(), occurredAt: when.toISOString() },
    }
    box.save(d)
    item.value = undefined
    if (now) {
      try {
        await transmit(d)
      } catch (e) {
        throw Error(describe(e) + '。请在工作页草稿中核对结果，勿重复执行。')
      }
    }
    uni.showToast({ title: now ? '服务端已接收' : '已存本机' })
    await load()
  })
}
onLoad((q) => run(() => load(q?.id || '')))
onHide(() => {
  hidden = true
  seq++
  item.value = undefined
  rows.value = []
  reason.value = ''
})
onShow(() => {
  if (!hidden) return
  hidden = false
  reload = busy.value
  if (!reload) run(() => load())
})
</script>
<template>
  <view class="screen">
    <view v-if="!active" class="warning">身份已变更，请返回首页</view>
    <template v-else>
      <view class="line"
        ><view class="heading grow">{{ farm?.name }} · 防疫任务</view
        ><button size="mini" :disabled="busy" @tap="run(() => load())">
          {{ item ? '返回' : '刷新' }}
        </button></view
      >
      <view v-if="busy" class="muted">核对任务中…</view>
      <view v-if="error" class="warning">{{ error }}</view>
      <view v-if="item" class="card">
        <view class="heading">{{ item.title }} · V{{ item.revision }}</view>
        <view>{{ item.batch }} · {{ item.house }} · {{ item.pen }}</view>
        <view>{{ labels[item.status] }} · 已完成 {{ item.completed }} / {{ item.targetCount }} 头</view>
        <view class="muted"
          >{{ new Date(item.windowStart).toLocaleString() }} 至
          {{ new Date(item.windowEnd).toLocaleString() }}</view
        >
        <view>复查要求 · {{ item.reviewRequired }}</view>
        <view v-if="item.reason">{{ labels[item.reason] || item.reason }}</view>
        <view v-if="item.handovers && item.handovers.length">
          <view class="heading">计划交接历史</view>
          <view v-for="h in item.handovers" :key="h.planVersion" class="card">
            <view>{{ h.previousVet }} → {{ h.nextVet }}</view>
            <view class="muted">交接前版本 V{{ h.planVersion }} · {{ new Date(h.changedAt).toLocaleString() }}</view>
          </view>
        </view>
        <view v-if="item.reviewNote">复查记录 · {{ item.reviewNote }}</view>
        <view v-if="item.blocked || !item.ownerActive" class="warning"
          >{{ labels[item.blocked] || '人员授权变化' }}，请等待兽医核实。</view
        >
        <view v-else-if="item.worker && item.status === 'ASSIGNED'">
          <template v-if="item.medicated"
            ><view class="warning">涉及用药。请先核对关联处方和实际执行记录。</view
            ><button @tap="rx">查看专属用药任务</button></template
          >
          <view>实际发生时间</view>
          <view class="line"
            ><picker mode="date" :value="day" @change="day = $event.detail.value">{{ day }}</picker
            ><picker mode="time" :value="clock" @change="clock = $event.detail.value">{{
              clock
            }}</picker></view
          >
          <input
            v-model="amount"
            type="number"
            :placeholder="'本次最多 ' + remaining + ' 头，未执行填 0'"
          />
          <textarea v-model="reason" :maxlength="500" placeholder="部分完成或未执行时，请填写原因" />
          <button type="primary" :disabled="busy" @tap="save(true)">提交反馈</button>
          <button :disabled="busy" @tap="save(false)">保存至本机 24 小时</button>
        </view>
        <view v-else-if="!item.worker" class="muted">确认、派发、调整与复查请在 Web 办理。</view>
      </view>
      <template v-else>
        <view v-for="t in rows" :key="t.id" class="card" @tap="run(() => load(t.id))">
          <view class="heading">{{ t.title }} · {{ labels[t.blocked] || labels[t.status] }}</view>
          <view>{{ t.house }} · {{ t.pen }} · {{ t.batch }}</view>
          <view class="muted"
            >{{ t.completed }} / {{ t.targetCount }} 头 · 截止
            {{ new Date(t.windowEnd).toLocaleString() }}</view
          >
        </view>
        <view v-if="!busy && !error && !rows.length" class="muted">暂无防疫任务</view>
      </template>
    </template>
  </view>
</template>
