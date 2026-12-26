<script setup lang="ts">
import { ref, computed } from 'vue'
import { onShow, onHide } from '@dcloudio/uni-app'
import { farm, scope, field, refresh, describe, destination, vet } from '../../core/session'
type Position = {
  batch: string
  house: string
  pen: string
  fromAt: string
  toAt?: string
  inboundId?: string
  outboundId?: string
}
type Animal = Position & {
  id: string
  earTag: string
  status: string
  history: Position[]
  cases: { voided?: boolean; caseId?: string; caseNo: string; occurredAt: string }[]
}
const context = scope.value
const active = computed(() => farm.value && scope.value === context)
const term = ref(''),
  busy = ref(false),
  error = ref(''),
  rows = ref<Animal[]>([]),
  item = ref<Animal>()
const shown = computed(() =>
  rows.value.filter((x) =>
    [x.earTag, x.batch, x.house, x.pen].some((v) =>
      v.toLowerCase().includes(term.value.trim().toLowerCase()),
    ),
  ),
)
let generation = 0
const scanning = ref(false)
function scan() {
  if (!active.value || busy.value || scanning.value) return
  const seq = generation
  scanning.value = true
  uni.scanCode({
    onlyFromCamera: true,
    scanType: ['qrCode','barCode'],
    success: res => {
      if (seq !== generation || !active.value) return
      const tag = res.result?.trim()
      const found = tag && tag.length <= 60 && !/[\x00-\x1f\x7f]/.test(tag)
        ? rows.value.find(row => row.earTag === tag) : undefined
      if (!found) {
        uni.showToast({title:'未找到可见耳标', icon:'none'})
        return
      }
      scanning.value = false
      void load(found.id)
    },
    fail: e => {
      if (seq === generation && active.value && !e.errMsg?.includes('cancel'))
        uni.showToast({title:'扫码失败，请手动查询', icon:'none'})
    },
    complete: () => { if (seq === generation) scanning.value = false },
  })
}
function clear() {
  scanning.value = false
  generation++
  rows.value = []
  item.value = undefined
  error.value = ''
  busy.value = false
}
async function load(id = '') {
  if (busy.value || !active.value) return
  clear()
  const seq = generation
  busy.value = true
  try {
    await refresh()
    if (!active.value || seq !== generation) return
    if (id) {
      const data = await field<Animal>('/animals/' + id)
      if (seq === generation) item.value = data
    } else {
      const data = await field<Animal[]>('/animals')
      if (seq === generation) rows.value = data
    }
  } catch (e) {
    if (seq === generation) error.value = describe(e)
  } finally {
    if (seq === generation) busy.value = false
  }
}
function openCase(id?: string) {
  const url = destination('CASE', id || '')
  if (vet.value && url) uni.navigateTo({ url })
}
onShow(() => load())
onHide(() => {
  term.value = ''
  clear()
})
</script>
<template>
  <view class="screen">
    <view v-if="!active" class="warning">身份已变化，请返回首页。</view>
    <template v-else>
      <view class="line"
        ><view class="heading grow">{{ farm?.name }} · 个体档案</view
        ><button :disabled="busy" size="mini" @tap="load()">
          {{ item ? '返回列表' : '刷新' }}
        </button></view
      >
      <view v-if="busy" class="muted">正在核验范围…</view>
      <view v-else-if="error" class="warning">{{ error }}</view>
      <template v-else-if="item">
        <view class="card"
          ><view class="heading"
            >{{ item.earTag }} · {{ item.status === 'ACTIVE' ? '在栏' : '已出栏' }}</view
          ><view>{{ item.house }} · {{ item.pen }} · {{ item.batch }}</view></view
        >
        <view class="heading">可见归属历史</view>
        <view v-for="h in item.history" :key="h.fromAt" class="card">
          <view>{{ h.house }} · {{ h.pen }} · {{ h.batch }}</view>
          <view class="muted"
            >{{ new Date(h.fromAt).toLocaleString() }} 至
            {{ h.toAt ? new Date(h.toAt).toLocaleString() : '现在' }}</view
          >
          <view v-if="h.inboundId" class="muted"
            ><text selectable>转入流水 · {{ h.inboundId }}</text></view
          >
          <view v-if="h.outboundId" class="muted"
            ><text selectable>转出流水 · {{ h.outboundId }}</text></view
          >
        </view>
        <view v-if="item.cases.length" class="heading">关联病例</view>
        <view v-for="(c, i) in item.cases" :key="i" class="card"
          ><view>{{ c.voided ? '已撤销关联 · ' : '' }}{{ c.caseNo }} · {{ new Date(c.occurredAt).toLocaleString() }}</view
          ><button v-if="vet && c.caseId" @tap="openCase(c.caseId)">查看病例</button></view
        >
      </template>
      <template v-else>
        <view class="line">
          <input class="grow" v-model="term" placeholder="搜索耳标、批次、猪舍或栏位" />
          <button size="mini" :disabled="busy || scanning" @tap="scan">扫耳标</button>
        </view>
        <view class="muted">当前权限范围内共 {{ shown.length }} 份档案</view>
        <view v-for="a in shown" :key="a.id" class="card" @tap="load(a.id)"
          ><view class="heading">{{ a.earTag }} · {{ a.status === 'ACTIVE' ? '在栏' : '已出栏' }}</view
          ><view>{{ a.house }} · {{ a.pen }} · {{ a.batch }}</view></view
        >
        <view v-if="!shown.length" class="card muted">暂无匹配的个体</view>
      </template>
    </template>
  </view>
</template>
