<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Alert02Icon, Analytics01Icon, ClipboardCheckIcon, Settings01Icon } from '@hugeicons/core-free-icons'
import { ref, watch, computed } from 'vue'
import { ElButton, ElInputNumber, ElInput, ElAlert, ElCard, ElTag, ElMessage, ElTable, ElTableColumn, ElDescriptions, ElDescriptionsItem } from 'element-plus'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'

type Entry = {
  currentCount?: number; withdrawn: boolean
  caseId?: string; caseNo?: string; mine?: boolean
  id: string; day: string; house: string; pen?: string; observed: number; threshold: number
  status: string; version: number; resolution?: string; createdAt: string
}
type Board = { settings: { penLimit?: number; crossLimit?: number; version: number }; entries: Entry[] }
const props = defineProps<{ target?: string }>()
const emit = defineEmits<{open:[id:string]}>()
const numbers = ref<Record<string,string>>({})
const session = useSession()
const path = session.base + '/health-signals'
const visible = ref(false), busy = ref(false), error = ref('')
const board = ref<Board>(), pen = ref<number>(), cross = ref<number>()
const notes = ref<Record<string,string>>({})
const entries = computed(() => [...(board.value?.entries ?? [])].sort((a,b) =>
  Number(b.id === props.target) - Number(a.id === props.target)))

const recentDays = computed(() => {
  const totals = new Map<string, {pens:number; houses:number}>()
  for (const item of entries.value) {
    const total = totals.get(item.day) ?? {pens:0, houses:0}
    if (item.pen) total.pens++
    else total.houses++
    totals.set(item.day, total)
  }
  return [...totals].sort(([a],[b])=>b.localeCompare(a)).slice(0,7)
    .map(([day,total])=>({day,...total}))
})
async function load() {
  const data = await session.api<Board>(path)
  board.value = data
  pen.value = data.settings.penLimit ?? undefined
  cross.value = data.settings.crossLimit ?? undefined
}
async function run(action?: () => Promise<void>) {
  if (busy.value) return
  visible.value = busy.value = true
  error.value = ''
  try {
    if (action) await action()
    await load()
  } catch (e) {
    error.value = err(e)
    board.value = undefined
  } finally {
    busy.value = false
  }
}
function configure() {
  const version = board.value!.settings.version
  run(async () => {
    await session.api(path + '/rule','POST',{
      penLimit: pen.value ?? null, crossLimit: cross.value ?? null, expectedVersion: version,
    }, version)
    ElMessage.success('已保存并核对当日记录')
  })
}
function transfer(item:Entry) {
  const caseNo=numbers.value[item.id]?.trim(), reason=notes.value[item.id]?.trim()
  if (!caseNo || !reason || !session.manager) return
  run(async()=>{
    await session.api(path+'/'+item.id+'/transfer','POST',{caseNo,reason},item.version)
    delete numbers.value[item.id]
    delete notes.value[item.id]
    ElMessage.success('已关联病例并转交主诊兽医')
  })
}
function resolve(item: Entry, result: 'VERIFIED'|'DISMISSED') {
  const reason = notes.value[item.id]?.trim()
  if (!reason) return
  run(async () => {
    await session.api(path+'/'+item.id+'/resolve','POST',{result,reason},item.version)
    delete notes.value[item.id]
    ElMessage.success('预警已处理')
  })
}
watch(() => props.target, id => { if (id) void run() }, { immediate: true })
</script>
<template>
  <ElButton :icon="actionIcon.warning" @click="run()">健康预警</ElButton>
  <MzDrawer v-model="visible" :title-icon="Alert02Icon" :title="session.manager?'健康预警 · 全场':'健康预警 · 转交给我'" size="min(640px,100vw)" :show-close="!busy" :close-on-click-modal="!busy">
    <div class="mz-action-group">
      <p class="mz-detail-note">按猪场当地自然日统计，排除已标记重复的异常。每个位置每天首次达标时通知管理者。记录仅供核实。</p>
      <ElAlert v-if="error" :title="error" type="error" :closable="false"/>
      <ElButton :icon="actionIcon.refresh" :loading="busy" @click="run()">刷新预警</ElButton>
    </div>
    <div v-if="board" class="signals">
      <template v-if="session.manager">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="Settings01Icon" :size="18" aria-hidden="true" />预警规则</h3>
        <p>每项可填 2 至 10000，清空并保存即可停用。停用不关闭已有待办。</p>
        <div class="limits">
          <label>同栏异常条数 <ElInputNumber v-model="pen" :min="2" :max="10000" :precision="0" placeholder="停用" :disabled="busy"/></label>
          <label>同舍异常栏数 <ElInputNumber v-model="cross" :min="2" :max="10000" :precision="0" placeholder="停用" :disabled="busy"/></label>
          <ElButton :icon="actionIcon.save" :loading="busy" @click="configure">保存规则</ElButton>
        </div>
        <h3 class="mz-section-title"><HugeiconsIcon :icon="Analytics01Icon" :size="18" aria-hidden="true" />触发趋势</h3>
        <p>仅列最近 7 个有预警的当地日期，含后续标记为误报的记录。死亡数与同期存栏资料不足，死亡率无法计算。</p>
        <ElTable :data="recentDays" row-key="day" empty-text="暂无触发记录" aria-label="预警触发趋势">
          <ElTableColumn label="日期" prop="day" min-width="113" />
          <ElTableColumn label="同栏聚集" prop="pens" align="right" min-width="92" />
          <ElTableColumn label="同舍跨栏" prop="houses" align="right" min-width="92" />
        </ElTable>
      </template>
      <h3 class="mz-section-title"><HugeiconsIcon :icon="ClipboardCheckIcon" :size="18" aria-hidden="true" />核实记录</h3>
      <p v-if="target && !entries.some(e=>e.id===target)">未找到该预警，请刷新待办。</p>
      <p v-if="!entries.length">暂无预警记录</p>
      <ElCard v-for="item in entries" :key="item.id" shadow="never" class="mb-3">
        <div class="mz-action-group">
          <h4 class="mz-section-title">{{ item.house }} · {{ item.pen || '跨栏异常' }}</h4>
          <ElTag v-if="item.id===target">当前待办</ElTag>
        </div>
        <ElDescriptions class="mz-facts" border :column="1" label-width="92px">
          <ElDescriptionsItem label="统计日期">{{ item.day }}</ElDescriptionsItem>
          <ElDescriptionsItem label="触发时">{{ item.observed }} {{ item.pen ? '条异常' : '个异常栏位' }}，阈值 {{ item.threshold }}</ElDescriptionsItem>
          <ElDescriptionsItem v-if="item.currentCount != null" label="当前有效">{{ item.currentCount }} {{ item.pen ? '条异常' : '个异常栏位' }}</ElDescriptionsItem>
          <ElDescriptionsItem label="生成时间">{{ time(item.createdAt) }}</ElDescriptionsItem>
        </ElDescriptions>
        <ElAlert v-if="item.withdrawn" type="warning" :closable="false"
          title="触发后有上报撤销，请重新核实。首次触发快照和办理记录仍保留。"/>
        <p v-if="item.caseNo">关联病例 {{item.caseNo}}
          <ElButton :icon="actionIcon.caseFile" v-if="item.mine && item.caseId" link type="primary" @click="emit('open',item.caseId)">查看病例</ElButton>
        </p>
        <template v-if="item.status==='OPEN'">
          <div v-if="session.manager" class="mz-action-group mb-3">
            <ElInput v-model="numbers[item.id]" maxlength="80" placeholder="同日同位置异常关联的在办病例号" :disabled="busy"/>
            <ElButton :icon="actionIcon.transfer" :disabled="busy || !numbers[item.id]?.trim() || !notes[item.id]?.trim()" @click="transfer(item)">转交主诊</ElButton>
          </div>
          <ElInput v-model="notes[item.id]" type="textarea" maxlength="200" placeholder="填写转办原因、核实依据或误报原因" :disabled="busy"/>
          <div class="mz-action-group mt-3">
            <ElButton :icon="actionIcon.check" :disabled="busy || !notes[item.id]?.trim()" type="primary" @click="resolve(item,'VERIFIED')">确认已核实</ElButton>
            <ElButton :icon="actionIcon.warning" :disabled="busy || !notes[item.id]?.trim()" @click="resolve(item,'DISMISSED')">标记误报</ElButton>
          </div>
        </template>
        <p v-else class="mz-detail-note">{{item.resolution || '已关闭'}}</p>
      </ElCard>
    </div>
  </MzDrawer>
</template>
<style scoped>
.limits { display:flex; flex-wrap:wrap; align-items:flex-end; gap:12px }
label { display:grid; gap:6px; color:var(--mz-heading); font-weight:600; }
p, strong { overflow-wrap:anywhere; line-height:1.6 }
.signals { display:grid; grid-template-columns:minmax(0, 1fr); gap:12px; color:var(--mz-text); font-size:14px; line-height:1.6; }
.signals h3 { margin-top:12px; }
.mz-facts, .signals .el-alert { margin-block:12px; }
@media (max-width:760px) {
  .limits { display:grid; }
  .limits .el-input-number { width:100%; }
  .signals .el-button { min-height:44px; }
}
</style>
