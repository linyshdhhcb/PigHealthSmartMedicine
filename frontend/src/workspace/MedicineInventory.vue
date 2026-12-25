<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  ElAlert, ElButton, ElCard, ElDatePicker, ElDialog, ElEmpty, ElForm, ElFormItem,
  ElInput, ElMessage, ElMessageBox, ElOption, ElSelect, ElTable, ElTableColumn, ElTag,
} from 'element-plus'
import { ApiFailure, useSession } from './session'
import { err, time } from './field'

type Medicine = { id: string; title: string; code: string; revision: number; valid: boolean }
type Lot = {
  id: string; medicineRevisionId: string; title: string; code: string; revision: number
  catalogStatus: string; valid: boolean; lotNo: string; unit: string; expiresOn: string | null
  balance: number; rowVersion: number
}
type Event = {
  id: string; kind: string; delta: number; balance: number; version: number
  reason: string; actor: string; happenedAt: string; reversed: boolean; reversedEventId?: string
}
type Kind = 'NEW' | 'RECEIPT' | 'ISSUE' | 'COUNT' | 'REVERSAL'
type Pending = { path: string; body: object; key: ReturnType<typeof crypto.randomUUID>; version?: number }
const s = useSession()
const path = s.base + '/medicine-stock'
const scope = s.me?.user.contextVersion
const draftKey = 'inventory-pending:' + s.me?.user.login + ':' + s.farm?.id
const lots = ref<Lot[]>([]), medicines = ref<Medicine[]>([]), events = ref<Event[]>([])
const selected = ref<Lot>(), busy = ref(false), problem = ref(''), filter = ref('')
const dialog = ref(false), kind = ref<Kind>('NEW'), medicineId = ref('')
const lotNo = ref(''), unit = ref(''), expiresOn = ref<string | null>(null)
const amount = ref(''), reason = ref(''), reversal = ref<Event>()
const pending = ref<Pending>()
const saved = s.draft(draftKey)
if (saved) {
  try { pending.value = JSON.parse(saved) as Pending } catch { s.discard(draftKey) }
}
const labels: Record<Kind, string> = {
  NEW: '新批号入库', RECEIPT: '追加进货', ISSUE: '出库', COUNT: '实物盘点', REVERSAL: '冲销',
}
const filtered = computed(() => lots.value.filter((r) =>
  [r.title, r.code, r.lotNo].some((x) => x.toLowerCase().includes(filter.value.trim().toLowerCase()))))
function current() {
  return s.me?.user.contextVersion === scope && s.base + '/medicine-stock' === path
}
async function run(fn: () => Promise<void>) {
  if (busy.value || !current()) return
  busy.value = true
  problem.value = ''
  try { await fn() } catch (e) { problem.value = err(e) } finally { busy.value = false }
}
async function refresh() {
  const next = await s.api<Lot[]>(path + '/lots')
  const choices = await s.api<Medicine[]>(path + '/medicines')
  if (!current()) return
  lots.value = next
  medicines.value = choices
  if (selected.value) {
    selected.value = next.find((x) => x.id === selected.value?.id)
    events.value = selected.value ? await s.api<Event[]>(path + '/lots/' + selected.value.id + '/events') : []
  }
}
function inspect(row: Lot) {
  run(async () => {
    selected.value = row
    events.value = []
    events.value = await s.api<Event[]>(path + '/lots/' + row.id + '/events')
  })
}
function more() {
  run(async () => {
    if (!selected.value || !events.value.length) return
    const before = events.value[events.value.length - 1]!.version
    const next = await s.api<Event[]>(path + '/lots/' + selected.value.id + '/events?before=' + before)
    events.value.push(...next)
  })
}
function start(action: Kind, row?: Lot, event?: Event) {
  if (pending.value || busy.value) return
  kind.value = action
  if (row && selected.value?.id !== row.id) {
    selected.value = row
    events.value = []
  }
  reversal.value = event
  medicineId.value = lotNo.value = unit.value = amount.value = reason.value = ''
  expiresOn.value = null
  dialog.value = true
}
function clearPending() {
  pending.value = undefined
  s.discard(draftKey)
}
async function send() {
  const request = pending.value
  if (!request) return
  try {
    await s.api(request.path, 'POST', request.body, request.version, request.key)
    clearPending()
    dialog.value = false
    ElMessage.success('库存流水已登记')
    await refresh()
  } catch (e) {
    if (e instanceof ApiFailure && e.status < 500) {
      // Server returned a definite rejection; a stale version requires a fresh inspection.
      clearPending()
      if (e.status === 412 || e.code === 'KEY_REUSED') dialog.value = false
    }
    throw e
  }
}
function submit() {
  run(async () => {
    if (pending.value) return
    if (!reason.value.trim() || reason.value.trim().length > 240) { problem.value = '请输入变动原因'; return }
    if (kind.value !== 'REVERSAL' &&
      (!/^\d{1,12}(\.\d{1,3})?$/.test(amount.value) ||
        (kind.value !== 'COUNT' && Number(amount.value) <= 0))) {
      problem.value = '请填写有效数量，最多三位小数'; return
    }
    const newLot = kind.value === 'NEW'
    if (newLot && (!medicineId.value || !lotNo.value.trim() || !unit.value.trim())) {
      problem.value = '请选择药品并填写批号、计量单位'; return
    }
    if (!newLot && !selected.value) return
    if (kind.value === 'REVERSAL' && !reversal.value) return
    const body = newLot
      ? { medicineRevisionId: medicineId.value, lotNo: lotNo.value.trim(), unit: unit.value.trim(),
          expiresOn: expiresOn.value, quantity: amount.value, reason: reason.value.trim() }
      : { kind: kind.value, quantity: kind.value === 'REVERSAL' ? null : amount.value,
          reversedEventId: kind.value === 'REVERSAL' ? reversal.value?.id : null, reason: reason.value.trim() }
    if (!current()) return
    pending.value = { path: newLot ? path + '/lots' : path + '/lots/' + selected.value!.id + '/events',
      body, key: crypto.randomUUID(), version: newLot ? undefined : selected.value!.rowVersion }
    s.saveDraft(draftKey, JSON.stringify(pending.value))
    await send()
  })
}
function abandon() {
  run(async () => {
    try {
      await ElMessageBox.confirm('请先核对库存流水是否已经登记；此操作只放弃重试，不撤销服务端记录。', '核对结果', { type: 'warning' })
      clearPending()
      dialog.value = false
      await refresh()
    } catch (e) {
      if (e !== 'cancel' && e !== 'close') throw e
    }
  })
}
function expiry(row: Lot) {
  if (!row.expiresOn) return ''
  const now = new Date()
  const today = [now.getFullYear(), String(now.getMonth()+1).padStart(2,'0'), String(now.getDate()).padStart(2,'0')].join('-')
  return row.expiresOn < today ? '已过期' : row.expiresOn === today ? '今日到期' : ''
}
function canReverse(e: Event) {
  return selected.value?.rowVersion === e.version && e.kind !== 'REVERSAL' && !e.reversed
}
onMounted(() => run(refresh))
</script>

<template>
  <section class="inventory-panel">
    <ElCard shadow="never">
      <template #header><div class="inv-head"><strong>药品库存</strong><div>
        <ElButton :disabled="busy" @click="run(refresh)">刷新</ElButton>
        <ElButton type="primary" :disabled="busy || !!pending" @click="start('NEW')">新批号入库</ElButton>
      </div></div></template>
      <ElAlert title="按实际实物数量登记，处方执行批号不会自动扣减库存；出库记录不是用药指令。" type="info" :closable="false" />
      <ElAlert v-if="problem" :title="problem" type="error" :closable="false" class="inv-gap" />
      <ElAlert v-if="pending" title="上次提交结果未确认；请核对流水或使用原编号重试，勿重复登记。" type="warning" :closable="false" class="inv-gap">
        <ElButton :disabled="busy" @click="run(send)">原编号重试</ElButton>
        <ElButton :disabled="busy" @click="abandon">已核对并放弃重试</ElButton>
      </ElAlert>
      <ElInput v-model="filter" placeholder="搜索药品名称、编码或批号" clearable class="inv-gap" />
      <ElEmpty v-if="!filtered.length && !busy" description="暂无库存，请先在公共目录发布药品，然后登记实物入库" />
      <ElTable v-else :data="filtered" v-loading="busy" row-key="id">
        <ElTableColumn prop="title" label="药品" min-width="150"><template #default="{row}">
          {{ row.title }} <ElTag v-if="row.catalogStatus !== 'PUBLISHED' || !row.valid" type="warning" size="small">资料待核对</ElTag>
        </template></ElTableColumn>
        <ElTableColumn prop="lotNo" label="批号" min-width="120" />
        <ElTableColumn label="库存" min-width="110"><template #default="{row}">{{ row.balance }} {{ row.unit }}</template></ElTableColumn>
        <ElTableColumn label="有效期" min-width="115"><template #default="{row}">
          {{ row.expiresOn || '未登记' }} <ElTag v-if="expiry(row as Lot)" type="danger" size="small">{{ expiry(row as Lot) }}</ElTag>
        </template></ElTableColumn>
        <ElTableColumn label="操作" min-width="260"><template #default="{row}">
          <ElButton link type="primary" @click="inspect(row as Lot)">流水</ElButton>
          <ElButton link type="primary" :disabled="busy || !!pending" @click="start('RECEIPT',row as Lot)">入库</ElButton>
          <ElButton link type="primary" :disabled="busy || !!pending" @click="start('ISSUE',row as Lot)">出库</ElButton>
          <ElButton link type="primary" :disabled="busy || !!pending" @click="start('COUNT',row as Lot)">盘点</ElButton>
        </template></ElTableColumn>
      </ElTable>
    </ElCard>
    <ElCard v-if="selected" shadow="never" class="inv-gap">
      <template #header><strong>{{ selected.title }} · {{ selected.lotNo }} · 流水</strong></template>
      <ElTable :data="events" row-key="id">
        <ElTableColumn label="时间" min-width="150"><template #default="{row}">{{ time(row.happenedAt) }}</template></ElTableColumn>
        <ElTableColumn label="类型" min-width="95"><template #default="{row}">{{ labels[row.kind as Kind] }}<ElTag v-if="row.reversed" size="small" type="info">已冲销</ElTag></template></ElTableColumn>
        <ElTableColumn prop="delta" label="变动" min-width="95" />
        <ElTableColumn prop="balance" label="余额" min-width="90" />
        <ElTableColumn prop="actor" label="经办人" min-width="120" />
        <ElTableColumn prop="reason" label="原因" min-width="180" />
        <ElTableColumn label="操作" min-width="95"><template #default="{row}">
          <ElButton v-if="canReverse(row as Event)" link type="danger" :disabled="busy || !!pending" @click="start('REVERSAL',selected,row as Event)">冲销</ElButton>
        </template></ElTableColumn>
      </ElTable>
      <ElButton v-if="events.length && events.length % 100 === 0" :disabled="busy" @click="more">加载更早流水</ElButton>
    </ElCard>
    <ElDialog v-model="dialog" :title="labels[kind]" width="min(520px, 94vw)" :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy">
      <ElAlert v-if="problem" :title="problem" type="error" :closable="false"/>
      <ElForm label-position="top">
        <template v-if="kind === 'NEW'">
          <ElFormItem label="目录药品">
            <ElSelect v-model="medicineId" filterable placeholder="选择已发布的药品" :disabled="!!pending" style="width:100%">
              <ElOption v-for="m in medicines" :key="m.id" :value="m.id" :label="m.title + ' · ' + m.code + ' · V' + m.revision" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="实际包装批号"><ElInput v-model="lotNo" maxlength="80" :disabled="!!pending" /></ElFormItem>
          <ElFormItem label="库存计量单位（如瓶、盒、mL，建档后不可变）"><ElInput v-model="unit" maxlength="24" :disabled="!!pending"/></ElFormItem>
          <ElFormItem label="有效期（可选）"><ElDatePicker v-model="expiresOn" type="date" value-format="YYYY-MM-DD" :disabled="!!pending"/></ElFormItem>
        </template>
        <p v-else>{{ selected?.title }} · {{ selected?.lotNo }}，当前库存 {{ selected?.balance }} {{ selected?.unit }}</p>
        <ElAlert v-if="kind === 'REVERSAL'" title="仅允许冲销本批号最后一笔非冲销流水，历史不会删除。" type="warning" :closable="false" />
        <ElFormItem v-else :label="kind === 'COUNT' ? '实际盘点数量' : '变动数量'">
          <ElInput v-model="amount" placeholder="最多三位小数" :disabled="!!pending" />
        </ElFormItem>
        <ElFormItem label="操作原因"><ElInput v-model="reason" type="textarea" maxlength="240" show-word-limit :disabled="!!pending" /></ElFormItem>
      </ElForm>
      <template #footer><ElButton :disabled="busy" @click="dialog=false">关闭</ElButton>
        <ElButton type="primary" :loading="busy" :disabled="!!pending" @click="submit">确认登记</ElButton></template>
    </ElDialog>
  </section>
</template>
<style scoped>
.inventory-panel { min-width: 0; }
.inv-head { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:12px; }
.inv-gap { margin-top:16px; }
</style>