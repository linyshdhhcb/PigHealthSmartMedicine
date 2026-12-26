<script setup lang="ts">
import { richHtml } from '../../core/richText'
import { matchesLot, collectLots, type RecordedLot } from '../../../../shared/medicine-lots'
import { validLegacyReason, availableLots, collectConsumptions, formatStockAmount, type StockOptions, type StockAllocation, type StockUsage } from '../../../../shared/medicine-stock'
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
  approvedAt?: string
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
const actualDay = ref(''), actualTime = ref('')
function localMinute(timestamp: number) {
  const date = new Date(timestamp)
  return new Date(timestamp - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
}
const currentMinute = computed(() => localMinute(now.value))
function resetTime() {
  actualDay.value = actualTime.value = ''
}
function eventTime(rx: Rx) {
  const current = Date.now()
  const day = actualDay.value || localMinute(current).slice(0, 10)
  const time = actualTime.value || localMinute(current).slice(11)
  const local = day + 'T' + time
  const ms = local === localMinute(current) ? current : Date.parse(local + ':00')
  if (!Number.isFinite(ms) || localMinute(ms) !== local || ms > current)
    throw Error('请选择实际发生时间，不能晚于现在')
  if (rx.approvedAt && ms < Date.parse(rx.approvedAt))
    throw Error('实际发生时间不能早于复核通过时间')
  return ms
}
function chooseTime(day: string, time: string) {
  if (busy.value || hidden) return
  actualDay.value = day
  actualTime.value = time
}
const lotQuery = ref('')
const matchingRows = computed(() => rows.value.filter((row) => matchesLot(row.events, lotQuery.value)))
const lotInputs = ref<Record<string, string>>({})
const stockOptions = ref<StockOptions>()
const stockError = ref('')
const allocations = ref<StockAllocation[]>([])
const legacyMode = ref(false), legacyReason = ref('')
function clearStock() {
  stockOptions.value = undefined
  stockError.value = ''
  allocations.value = []
  legacyMode.value = false
  legacyReason.value = ''
  lotInputs.value = {}
}
const stockById = computed(() => Object.fromEntries((stockOptions.value?.lots || []).map(lot => [lot.id, lot])))
function selectedLots(medicineRevisionId: string) {
  return allocations.value.filter(row => stockById.value[row.stockLotId]?.medicineRevisionId === medicineRevisionId)
}
function choices(medicineRevisionId: string) {
  return availableLots(stockOptions.value, medicineRevisionId)
    .filter(lot => !allocations.value.some(row => row.stockLotId === lot.id))
}
function choiceLabels(medicineRevisionId: string) {
  return ['请选择实际批次', ...choices(medicineRevisionId).map(lot =>
    lot.lotNo + ' · 可用 ' + formatStockAmount(lot.balance) + ' ' + lot.unit + ' · ' +
    (lot.expiryStatus === 'EXPIRING' ? '临期 ' : '有效期 ') + (lot.expiresOn || '未知'))]
}
function addAllocation(medicineRevisionId: string, event: { detail: { value: string | number } }) {
  if (busy.value || !allowed.value || legacyMode.value || hidden) return
  const lot = choices(medicineRevisionId)[Number(event.detail.value) - 1]
  if (!lot || allocations.value.length >= 100) return
  allocations.value.push({ stockLotId: lot.id, quantity: '' })
}
function removeAllocation(id: string) {
  if (!busy.value) allocations.value = allocations.value.filter(row => row.stockLotId !== id)
}
function setLegacy(value: boolean) {
  if (busy.value || stockOptions.value?.inventoryRequired || !stockOptions.value?.legacyUntrackedAllowed) return
  legacyMode.value = value
  allocations.value = []
  legacyReason.value = ''
  lotInputs.value = {}
}
const selectionProblem = computed(() => {
  if (!stockOptions.value) return '请先联网核对库存'
  if (legacyMode.value) return stockOptions.value.legacyUntrackedAllowed &&
    !stockOptions.value.inventoryRequired && validLegacyReason(legacyReason.value) ? '' : '请填写1–240字未追踪库存原因'
  try { collectConsumptions(lines.value, stockOptions.value, allocations.value); return '' }
  catch (e) { return e instanceof Error ? e.message : '请核对实际批次和用量' }
})
const selectionReady = computed(() => !selectionProblem.value)
const lines = computed<
  {
    medicineRevisionId: string
    title: string
    revision: number
    requirements: string
    cautions: string
  }[]
>(() => JSON.parse(detail.value?.lines || '[]'))
const history = computed<{ lots?: RecordedLot[]; consumptions?: { title: string; revision: number; lotNo: string; quantity: string | number; unit: string }[]; inventoryMode?: string; inventoryCorrectionCount?: number; legacyUntrackedReason?: string; evidence: string; occurredAt: string }[]>(() =>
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
  resetTime()
  clearStock()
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
    if (seq === generation && allowed.value) {
      detail.value = row
      now.value = Date.now()
      if (ready.value) await loadStock(row.id, seq)
    }
  }
}
async function loadStock(id: string, seq = generation) {
  clearStock()
  try {
    const options = await field<StockOptions>('/prescriptions/' + id + '/stock-options')
    if (seq !== generation || !allowed.value || detail.value?.id !== id) return
    if (!options || typeof options.inventoryRequired !== 'boolean' ||
      typeof options.legacyUntrackedAllowed !== 'boolean' || !Array.isArray(options.lots))
      throw Error('库存响应无效')
    stockOptions.value = options
  } catch (e) {
    if (seq === generation && allowed.value && detail.value?.id === id)
      stockError.value = '无法联网核对本处方库存：' + describe(e) + '。请重试；不得在未核实批次时记录执行。'
  }
}
function submit(block: boolean) {
  run(async () => {
    const d = detail.value
    if (!d || !reason.value.trim()) throw Error('请填写执行情况或受阻原因')
    if (!block && (!ready.value || !target.value || !limits.value))
      throw Error('请核对有效期、执行对象和限制')
    let consumptions: StockUsage[] = []
    let legacyUntrackedReason = ''
    if (!block) {
      if (!stockOptions.value) throw Error('请先联网核对本处方库存')
      if (legacyMode.value) {
        if (stockOptions.value.inventoryRequired || !stockOptions.value.legacyUntrackedAllowed) throw Error('当前处方不允许未追踪库存执行')
        legacyUntrackedReason = legacyReason.value.trim()
        if (!validLegacyReason(legacyUntrackedReason)) throw Error('请说明旧处方未追踪库存原因（1–240字）')
      } else consumptions = collectConsumptions(lines.value, stockOptions.value, allocations.value)
    }
    const lots = !block && legacyUntrackedReason ? collectLots(lines.value, lotInputs.value) : []
    const labels = Object.fromEntries(consumptions.map(usage => [usage.stockLotId, {
      lotNo: stockById.value[usage.stockLotId]?.lotNo || '',
      title: lines.value.find(line => line.medicineRevisionId === usage.medicineRevisionId)?.title || '',
    }]))
    const stockSummary = consumptions.map(usage =>
      (labels[usage.stockLotId]?.title || '') + ' · 批号 ' + labels[usage.stockLotId]?.lotNo +
      ' · ' + usage.quantity + ' ' + usage.unit).join('\n')
    const occurred = eventTime(d)
    const action = block ? '报告受阻' : '记录实际执行'
    if (
      !(
        await uni.showModal({
          title: action,
          content:
            [d.caseNo, 'V' + d.revision, d.house, d.pen, d.batch, '存栏版本 ' + d.locationVersion].join(
              ' · ',
            ) + '\n实际发生时间 ' + localMinute(occurred).replace('T', ' ') + '（本机时间）' +
            (legacyUntrackedReason ? '\n旧处方未追踪库存：' + legacyUntrackedReason :
              stockSummary ? '\n实际扣减：\n' + stockSummary : ''),
        })
      ).confirm ||
      detail.value !== d || !allowed.value || hidden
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
      ...(consumptions.length ? { prescriptionStockLabels: labels } : {}),
      payload: {
        reason: reason.value.trim(),
        targetChecked: target.value,
        restrictionsChecked: limits.value,
        ...(lots.length ? { lots } : {}),
        ...(consumptions.length ? { consumptions } : {}),
        ...(legacyUntrackedReason ? { legacyUntrackedReason } : {}),
        occurredAt: new Date(occurred).toISOString(),
      },
    }
    box.save(draft)
    clearStock()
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
  resetTime()
  lotQuery.value = ''
  visibilityEpoch++
  busy.value = false
  target.value = limits.value = false
  generation++
  clearInterval(timer)
  clearStock()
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
          <view v-if="stockError" class="warning">{{ stockError }}</view>
          <view v-if="stockOptions?.legacyUntrackedAllowed" class="warning">
            <view>仅迁移前旧处方，在确实无法关联库存时可以说明原因；新处方必须按实际库存扣减。</view>
            <view class="line"><text class="grow">明确选择未追踪库存</text>
              <switch :checked="legacyMode" :disabled="busy" @change="setLegacy(!legacyMode)" /></view>
            <textarea v-if="legacyMode" v-model="legacyReason" :maxlength="240" :disabled="busy"
              placeholder="请填写无法关联库存的真实原因（1–240字）" />
          </view>
          <view v-for="(line, i) in lines" :key="i" class="card">
            <view>{{ line.title }} · V{{ line.revision }}</view>
            <view>{{ line.requirements }}</view>
            <view class="muted"><rich-text :nodes="richHtml(line.cautions)" /></view>
            <input v-if="legacyMode" v-model="lotInputs[line.medicineRevisionId]"
              :maxlength="-1" :disabled="busy" placeholder="实际包装批号（选填，多个用逗号分隔）" />
            <template v-else-if="stockOptions">
              <view v-for="allocation in selectedLots(line.medicineRevisionId)" :key="allocation.stockLotId" class="stock-allocation">
                <view class="line">
                  <view class="grow">
                    <view>批号 {{ stockById[allocation.stockLotId]?.lotNo }}</view>
                    <view class="muted">可用 {{ formatStockAmount(stockById[allocation.stockLotId]?.balance ?? '') }}
                      {{ stockById[allocation.stockLotId]?.unit }} · {{ stockById[allocation.stockLotId]?.expiryStatus === 'EXPIRING' ? '临期' : '有效期' }}
                      {{ stockById[allocation.stockLotId]?.expiresOn }}</view>
                  </view>
                  <button size="mini" :disabled="busy" @tap="removeAllocation(allocation.stockLotId)">移除</button>
                </view>
                <input v-model="allocation.quantity" type="digit" :maxlength="16" :disabled="busy"
                  :placeholder="'实际使用数量（' + stockById[allocation.stockLotId]?.unit + '，最多三位小数）'" />
              </view>
              <picker v-if="choices(line.medicineRevisionId).length" mode="selector" :range="choiceLabels(line.medicineRevisionId)"
                :value="0" :disabled="busy" @change="addAllocation(line.medicineRevisionId, $event)">
                <view>＋ 选择实际库存批次</view>
              </picker>
              <view v-else-if="!selectedLots(line.medicineRevisionId).length" class="warning">暂无可用库存批次；缺货、过期或有效期未知的批次不可选。请联系管理者核对库存或报告受阻。</view>
            </template>
          </view>
          <button size="mini" :disabled="busy" @tap="run(() => loadStock(detail!.id))">
            重新核对库存（清空本次选择）
          </button>
          <view class="muted">按已实际发生的用量填写，库存单位固定，不会自动换算或计算临床用量。</view>
          <view v-if="stockOptions && selectionProblem" class="warning">{{ selectionProblem }}</view>
          <view class="line">
            <text class="grow">已核对舍栏、批次和版本</text>
            <switch :checked="target" :disabled="busy" @change="target = !target" />
          </view>
        </template>
        <view class="warning">限制项 · {{ detail.restrictions }}</view>
        <view v-if="ready" class="line"
          ><text class="grow">已核对限制项</text><switch :checked="limits" :disabled="busy" @change="limits = !limits"
        /></view>
        <view v-for="(item, i) in history" :key="i">
          {{ new Date(item.occurredAt).toLocaleString() }} · {{ item.evidence }}
          <view v-for="(lot, j) in item.lots" :key="j">
            {{ lot.title }} · V{{ lot.revision }} · 批号 {{ lot.lotNo }}
          </view>
          <view v-for="(usage, j) in item.consumptions" :key="'stock-' + j">
            原执行库存扣减 · {{ usage.title }} · 批号 {{ usage.lotNo }} · {{ formatStockAmount(usage.quantity) }} {{ usage.unit }}
          </view>
          <view v-if="item.inventoryCorrectionCount" class="muted">
            后续库存更正 {{ item.inventoryCorrectionCount }} 次 · 当前库存以管理者流水为准
          </view>
          <view v-if="item.inventoryMode === 'LEGACY_UNTRACKED' || item.inventoryMode === 'HISTORICAL_UNTRACKED'" class="muted">
            未关联库存扣减{{ item.legacyUntrackedReason ? ' · ' + item.legacyUntrackedReason : ' · 历史记录' }}
          </view>
        </view>
        <template v-if="detail.status === 'ACTIVE'">
          <view class="muted">实际发生时间（本机时间）</view>
          <view class="line">
            <picker class="grow" mode="date" :disabled="busy" :value="actualDay || currentMinute.slice(0, 10)"
              :end="currentMinute.slice(0, 10)"
              @change="chooseTime($event.detail.value, actualTime || currentMinute.slice(11))">
              {{ actualDay || currentMinute.slice(0, 10) }}
            </picker>
            <picker class="grow" mode="time" :disabled="busy" :value="actualTime || currentMinute.slice(11)"
              @change="chooseTime(actualDay || currentMinute.slice(0, 10), $event.detail.value)">
              {{ actualTime || currentMinute.slice(11) }}
            </picker>
            <button size="mini" :disabled="busy || !actualDay" @tap="resetTime">用当前时间</button>
          </view>
          <view v-if="detail.approvedAt" class="muted">复核通过于 {{ new Date(detail.approvedAt).toLocaleString() }}</view>
          <textarea v-model="reason" :maxlength="1000" :disabled="busy" placeholder="填写本次实际执行情况或受阻原因" />
          <button v-if="ready" type="primary" :disabled="busy || !target || !limits || !selectionReady" @tap="submit(false)">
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

<style scoped>
.stock-allocation { padding: 16rpx; margin: 12rpx 0; background: #f3f7f6; border-radius: 12rpx; }
.stock-allocation input { background: #fff; border: 1px solid #d4dedc; }
</style>
