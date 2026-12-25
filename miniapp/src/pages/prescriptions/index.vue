<script setup lang="ts">
import { richHtml } from '../../core/richText'
import { matchesLot, collectLots, type RecordedLot } from '../../../../shared/medicine-lots'
import { computed, ref } from 'vue'
import { onLoad, onShow, onHide, onUnload } from '@dcloudio/uni-app'
import { worker, farm, scope, box, field, refresh, describe } from '../../core/session'
import { type Draft, uuid } from '../../core/outbox'
import { transmit, owner } from '../../core/field'
type Rx = {
  id: string
  worker: boolean
  status: string
  rowVersion: number
  revision: number
  locationVersion: number
  targetPenId: string
  caseNo: string
  house: string
  pen: string
  batch: string
  restrictions: string
  lines: string
  blocked: string
  validUntil: string
  events: string
}
const initial = scope.value
const allowed = computed(() => scope.value === initial && worker.value && farm.value)
const rows = ref<Rx[]>([]),
  detail = ref<Rx>(),
  busy = ref(false),
  error = ref(''),
  target = ref(false),
  limits = ref(false),
  reason = ref(''),
  now = ref(Date.now())
const ready = computed(
  () =>
    detail.value?.status === 'ACTIVE' &&
    !detail.value.blocked &&
    Date.parse(detail.value.validUntil) > now.value,
)
const lotQuery = ref('')
const matchingRows = computed(() => rows.value.filter((row) => matchesLot(row.events, lotQuery.value)))
const lotInputs = ref<Record<string, string>>({})
const lines = computed<
  {
    medicineRevisionId: string
    title: string
    revision: number
    requirements: string
    cautions: string
  }[]
>(() => JSON.parse(detail.value?.lines || '[]'))
const history = computed<{ lots?: RecordedLot[]; evidence: string; occurredAt: string }[]>(() =>
  JSON.parse(detail.value?.events || '[]'),
)
const labels: Record<string, string> = {
  ACTIVE: '待执行',
  PAUSED: '已暂停',
  WITHDRAWN: '已撤回',
  EXECUTED: '待核实限制',
  RELEASED: '限制已解除',
}
function run(fn: () => Promise<void>) {
  if (!allowed.value || busy.value || hidden) return
  busy.value = true
  error.value = ''
  const epoch = visibilityEpoch
  fn()
    .catch((e) => {
      if (epoch === visibilityEpoch) error.value = describe(e)
    })
    .finally(() => {
      if (epoch === visibilityEpoch) busy.value = false
    })
}
let generation = 0,
  visibilityEpoch = 0
async function load(id = '') {
  const seq = ++generation
  lotInputs.value = {}
  detail.value = undefined
  rows.value = []
  target.value = limits.value = false
  reason.value = ''
  await refresh()
  if (!allowed.value || generation !== seq) return
  if (!id) {
    const data = await field<Rx[]>('/prescriptions')
    if (seq === generation) rows.value = data.filter((r) => r.worker)
  } else {
    const row = await field<Rx>('/prescriptions/' + id)
    if (!row.worker) throw Error('当前账号未获执行授权')
    if (seq === generation) {
      detail.value = row
      now.value = Date.now()
    }
  }
}
function submit(block: boolean) {
  run(async () => {
    const d = detail.value
    if (!d || !reason.value.trim()) throw Error('请填写执行情况或受阻原因')
    if (!block && (!ready.value || !target.value || !limits.value))
      throw Error('请核对有效期、执行对象和限制')
    const lots = block ? [] : collectLots(lines.value, lotInputs.value)
    const action = block ? '报告受阻' : '记录实际执行'
    if (
      !(
        await uni.showModal({
          title: action,
          content:
            [d.caseNo, 'V' + d.revision, d.house, d.pen, d.batch, '存栏版本 ' + d.locationVersion].join(
              ' · ',
            ) + '，确认按当前时间记录？',
        })
      ).confirm ||
      detail.value !== d
    )
      return
    if (!block && Date.parse(d.validUntil) <= Date.now()) throw Error('处方已过期，请重新核对')
    const epoch = visibilityEpoch
    const draft: Draft = {
      ...owner(initial),
      kind: 'command',
      key: uuid(),
      title: action + ' · ' + d.caseNo + ' V' + d.revision,
      saved: Date.now(),
      state: 'draft',
      path: '/prescriptions/' + d.id + (block ? '/block' : '/execute'),
      version: d.rowVersion,
      prescriptionTarget: { penId: d.targetPenId, version: d.locationVersion },
      payload: {
        reason: reason.value.trim(),
        targetChecked: target.value,
        restrictionsChecked: limits.value,
        ...(lots.length ? { lots } : {}),
        occurredAt: new Date().toISOString(),
      },
    }
    box.save(draft)
    lotInputs.value = {}
    detail.value = undefined
    try {
      await transmit(draft)
    } catch (e) {
      throw Error(describe(e) + '。请在工作页草稿中核对回执，勿重复执行。')
    }
    if (epoch !== visibilityEpoch || !allowed.value) return
    uni.showToast({ title: '服务端已接收' })
    await load()
  })
}
let timer: ReturnType<typeof setInterval> | undefined,
  hidden = false
function hide() {
  hidden = true
  lotQuery.value = ''
  visibilityEpoch++
  busy.value = false
  target.value = limits.value = false
  generation++
  clearInterval(timer)
  lotInputs.value = {}
  detail.value = undefined
  rows.value = []
  reason.value = ''
}
onLoad((q) => run(() => load(q?.id || '')))
onShow(() => {
  timer = setInterval(() => (now.value = Date.now()), 1000)
  const resume = hidden
  hidden = false
  if (resume) run(() => load())
})
onHide(hide)
onUnload(hide)
</script>
<template>
  <view class="screen">
    <view v-if="!allowed" class="warning">请返回首页核验身份</view>
    <template v-else>
      <view class="line"
        ><view class="heading grow">{{ farm?.name }} · 用药执行</view
        ><button size="mini" :disabled="busy" @tap="run(() => load())">
          {{ detail ? '返回' : '刷新' }}
        </button></view
      >
      <view v-if="error" class="warning">{{ error }}</view>
      <view v-if="busy" class="muted">正在核对处方版本…</view>
      <view v-if="detail" class="card">
        <view class="heading">{{ detail.caseNo }} · V{{ detail.revision }}</view>
        <view>{{ detail.house }} · {{ detail.pen }} · {{ detail.batch }}</view>
        <view class="muted"
          >存栏版本 {{ detail.locationVersion }} · 有效期至
          {{ new Date(detail.validUntil).toLocaleString() }}</view
        >
        <view v-if="!ready" class="warning"
          >{{ labels[detail.status] }} · 当前不可执行，请联系责任兽医核对。</view
        >
        <template v-else>
          <view v-for="(line, i) in lines" :key="i" class="card">
            <view>{{ line.title }} · V{{ line.revision }}</view>
            <view>{{ line.requirements }}</view>
            <view class="muted"><rich-text :nodes="richHtml(line.cautions)" /></view
            ><input
              v-model="lotInputs[line.medicineRevisionId]"
              :maxlength="-1"
              placeholder="实际批号（选填，多个用逗号分隔）"
            />
          </view>
          <view class="line"
            ><text class="grow">已核对舍栏、批次和版本</text
            ><switch :checked="target" @change="target = !target"
          /></view>
        </template>
        <view class="warning">限制项 · {{ detail.restrictions }}</view>
        <view v-if="ready" class="line"
          ><text class="grow">已核对限制项</text><switch :checked="limits" @change="limits = !limits"
        /></view>
        <view v-for="(item, i) in history" :key="i"
          >{{ new Date(item.occurredAt).toLocaleString() }} · {{ item.evidence
          }}<view v-for="(lot, j) in item.lots" :key="j"
            >{{ lot.title }} · V{{ lot.revision }} · 批号 {{ lot.lotNo }}</view
          ></view
        >
        <template v-if="detail.status === 'ACTIVE'">
          <textarea v-model="reason" :maxlength="1000" placeholder="填写本次实际执行情况或受阻原因" />
          <button v-if="ready" type="primary" :disabled="busy || !target || !limits" @tap="submit(false)">
            记录实际执行
          </button>
          <button :disabled="busy" @tap="submit(true)">报告受阻</button>
        </template>
      </view>
      <template v-else>
        <input
          class="card"
          v-model="lotQuery"
          :maxlength="80"
          placeholder="完整药品批号，区分大小写"
        /><view v-for="r in matchingRows" :key="r.id" class="card" @tap="run(() => load(r.id))">
          <view class="heading">{{ r.caseNo }} · V{{ r.revision }}</view>
          <view>{{ r.house }} · {{ r.pen }} · {{ r.batch }}</view>
          <view class="muted">{{
            r.status === 'ACTIVE' && r.blocked ? '待核对' : labels[r.status]
          }}</view>
        </view>
        <view v-if="!busy && !error && !matchingRows.length" class="muted">{{
          lotQuery.trim() ? '可见处方中未查到该批号，未登记批号的记录不会匹配' : '暂无分派的用药任务'
        }}</view>
      </template>
    </template>
  </view>
</template>
