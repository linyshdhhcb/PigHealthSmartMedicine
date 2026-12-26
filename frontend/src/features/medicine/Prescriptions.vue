<script setup lang="ts">
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import PrescriptionStockAllocation from './components/PrescriptionStockAllocation.vue'
import { ApiFailure } from '@/api/errors'
import { validLegacyReason, collectConsumptions, formatStockAmount, type StockOptions, type StockUsage } from '../../../../shared/medicine-stock'
import { matchesLot, collectLots, type RecordedLot } from '../../../../shared/medicine-lots'
import { type CasePosition, positionLabel } from '@/shared/domain/casePosition'
import { computed, onMounted, ref } from 'vue'
import {
  ElButton,
  ElAlert,
  ElCard,
  ElTag,
  ElTable,
  ElTableColumn,
  ElInput,
  ElSelect,
  ElOption,
  ElForm,
  ElFormItem,
  ElDatePicker,
  ElCheckbox,
  ElMessage,
  ElEmpty,
  ElSkeleton,
} from 'element-plus'
import { useSession } from '@/stores/session'
import { useRowFeedback, type RowChange } from '@/shared/utils/row-feedback'
import RichTextView from '@/shared/components/rich-text/RichTextView.vue'
import { err, time } from '@/shared/utils/format'
type AllocationRow = { key:string; medicineRevisionId:string; stockLotId:string; quantity:string }
type ExecutionPending = { id:string; body:object; version:number; key:ReturnType<typeof crypto.randomUUID> }
type ExecutionEvent = { action:string; occurredAt:string; actor:string; lots?:RecordedLot[]; evidence:string; inventoryMode?:'TRACKED'|'LEGACY_UNTRACKED'|'HISTORICAL_UNTRACKED'; legacyUntrackedReason?:string; consumptions?:{medicineRevisionId:string;stockLotId:string;lotNo:string;title:string;revision:number;quantity:number|string;unit:string;stockEventId:string}[] }
type Member = { memberId: string; login: string; role: string; penId: string }
type Case = {
  id: string
  caseNo: string
  rowVersion: number
  roundId: string
  people: Member[]
  notes: { id: string; body: string; kind: string; roundId: string; currentConfirmation: boolean }[]
  positions: CasePosition[]
  sources: {
    id: string
    house: string
    pen: string
    penId: string
    batch: string
    stock: number
    locationVersion: number
  }[]
}
type Medicine = { id: string; title: string; revision: number; valid: boolean; cautions: string }
type Rx = {
  id: string
  caseId: string
  caseNo: string
  author: boolean
  responsible: boolean
  worker: boolean
  reviewer: boolean
  status: string
  blocked: string
  rowVersion: number
  revision: number
  house: string
  pen: string
  batch: string
  locationVersion: number
  reviewerName: string
  assignee: string
  validUntil: string
  confirmation: string
  basis: string
  restrictions: string
  lines: string
  events: string
  reviewReason: string
  reason: string
  candidates?: Member[]
}
const props = defineProps<{ target: string }>()
const emit = defineEmits<{ changed: []; open: [page: string, id: string] }>()
const s = useSession(),
  base = s.base,
  path = base + '/prescriptions'
const activeSession=s.me?.user.sessionId, activeContext=s.me?.user.contextVersion
function current(){return s.me?.user.sessionId===activeSession&&s.me?.user.contextVersion===activeContext&&s.base===base}
const stockOptions=ref<StockOptions|null>(null),stockLoading=ref(false),stockError=ref(''),allocationRows=ref<AllocationRow[]>([]),legacyMode=ref(false),legacyReason=ref(''),executionPending=ref<ExecutionPending>()
const executionDraftKey=(id:string)=>'rx-execution:'+activeSession+':'+base+':'+id
const states: Record<string, string> = {
  DRAFT: '草稿',
  PENDING: '待复核',
  RETURNED: '已退回',
  ACTIVE: '待执行',
  PAUSED: '已暂停',
  EXECUTED: '待核实限制',
  RELEASED: '限制已解除',
  WITHDRAWN: '已撤回',
}
const warnings: Record<string, string> = {
  REVIEWER_REQUIRED: '缺少独立复核兽医，请指定合资格人员或联系管理者协调。',
  POSITION_CHANGED: '批次或栏位存栏变化',
  WORKER_REQUIRED: '执行人已失去权限',
  EXPIRED: '已超过有效期',
  MEDICINE_CHANGED: '药品版本或来源依据失效',
  CONFIRMATION_CHANGED: '本轮专业确认已更新，请重新核对处方',
  CASE_CHANGED: '病例或权限范围变化',
  EXECUTION_BLOCKED: '执行人已报告受阻',
  CASE_HANDOVER: '病例已交接，原处方不得继续执行',
  ACCESS_CHANGED: '成员或栏位授权变化',
}
const actions: Record<string, string> = {
  submit: '提交复核',
  'assign-reviewer': '指定复核人',
  approve: '复核通过并派发',
  return: '退回修订',
  withdraw: '撤回处方',
  execute: '记录实际执行',
  block: '报告受阻',
  release: '确认解除限制',
}
const rows = ref<Rx[]>([]),
  detail = ref<Rx>(),
  draft = ref<Case>(),
  medicines = ref<Medicine[]>([]),
  visible = ref(false),
  busy = ref(false),
  error = ref(''),
  reason = ref(''),
  member = ref(''),
  checked = ref(false),
  limits = ref(false),
  occurred = ref<Date>()
const fresh = () => ({
  incidentId: '',
  targetPenId: '',
  workerMemberId: '',
  confirmationId: '',
  basis: '',
  restrictions: '',
  validUntil: undefined as Date | undefined,
  lines: [{ medicineRevisionId: '', requirements: '' }],
})
const form = ref(fresh())
const positions = computed(
  () => draft.value?.positions.filter((p) => p.incidentId === form.value.incidentId) ?? [],
)
const source = computed(() => positions.value.find((p) => p.penId === form.value.targetPenId))
function resetTarget() {
  form.value.targetPenId = ''
  form.value.workerMemberId = ''
}
const workers = computed(() =>
  draft.value?.people.filter((x) => x.role === 'WORKER' && x.penId === source.value?.penId),
)
const notes = computed(() => draft.value?.notes.filter((x) => x.currentConfirmation).slice(0, 1))
const lotQuery = ref('')
const matchingRows = computed(() => rows.value.filter((row) => matchesLot(row.events, lotQuery.value)))
const lotInputs = ref<Record<string, string>>({})
const lines = computed<(Medicine & { requirements: string; medicineRevisionId: string })[]>(() =>
  JSON.parse(detail.value?.lines || '[]'),
)
const events = computed<
  ExecutionEvent[]
>(() => JSON.parse(detail.value?.events || '[]'))
const options = computed(() => {
  const d = detail.value
  if (!d) return []
  const list: string[] = []
  if (d.responsible) {
    if (
      d.author &&
      ['DRAFT', 'PENDING'].includes(d.status) &&
      (!d.blocked || d.blocked === 'REVIEWER_REQUIRED')
    )
      list.push(d.status === 'DRAFT' ? 'submit' : 'assign-reviewer')
    if (['DRAFT', 'PENDING', 'ACTIVE', 'PAUSED'].includes(d.status)) list.push('withdraw')
    if (d.status === 'EXECUTED') list.push('release')
  }
  if (d.reviewer && d.status === 'PENDING') {
    if (!d.blocked) list.push('approve')
    list.push('return')
  }
  if (d.worker && d.status === 'ACTIVE') {
    if (!d.blocked) list.push('execute')
    list.push('block')
  }
  return list
})
async function run(fn: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await fn()
  } catch (e) {
    error.value = err(e)
  } finally {
    busy.value = false
  }
}
async function loadStock(){
  const d=detail.value;if(!d||!d.worker||d.status!=='ACTIVE'||d.blocked||!current())return
  stockLoading.value=true;stockError.value='';stockOptions.value=null
  try{
    const next=await s.api<StockOptions>(path+'/'+d.id+'/stock-options')
    if(!current()||detail.value?.id!==d.id)return
    if(!next||typeof next.inventoryRequired!=='boolean'||typeof next.legacyUntrackedAllowed!=='boolean'||!Array.isArray(next.lots))throw Error('库存响应异常，请刷新后再记录执行')
    stockOptions.value=next
    if(next.inventoryRequired||!next.legacyUntrackedAllowed)legacyMode.value=false
  }catch(e){if(current()&&detail.value?.id===d.id)stockError.value=err(e)}finally{if(current())stockLoading.value=false}
}
function resetExecution(){stockOptions.value=null;stockError.value='';stockLoading.value=false;allocationRows.value=[];legacyMode.value=false;legacyReason.value='';executionPending.value=undefined}
function readExecutionPending(id:string){
  const saved=s.draft(executionDraftKey(id));if(!saved)return
  try{const p=JSON.parse(saved) as ExecutionPending;if(p.id===id&&typeof p.key==='string')executionPending.value=p;else s.discard(executionDraftKey(id))}catch{s.discard(executionDraftKey(id))}
}
async function open(id: string) {
  reason.value = member.value = ''
  lotInputs.value = {}
  resetExecution()
  checked.value = limits.value = false
  occurred.value = undefined
  visible.value = false
  detail.value = undefined
  draft.value = undefined
  if (id.startsWith('new:')) {
    form.value = fresh()
    const c = await s.api<Case>(base + '/cases/' + id.slice(4))
    medicines.value = (await s.api<Medicine[]>(base + '/medicines')).filter((x) => x.valid)
    draft.value = c
  } else {
    detail.value = await s.api<Rx>(path + '/' + id)
    if(!current())return
    if(['EXECUTED','RELEASED'].includes(detail.value.status))s.discard(executionDraftKey(id));else readExecutionPending(id)
    if(detail.value.worker&&detail.value.status==='ACTIVE'&&!detail.value.blocked){
      allocationRows.value=lines.value.map(l=>({key:crypto.randomUUID(),medicineRevisionId:l.medicineRevisionId,stockLotId:'',quantity:''}))
      visible.value=true
      await loadStock()
    }
  }
  visible.value = true
}
const feedback = useRowFeedback()
const { reading, readFailed } = feedback
async function load(target = '', change?: RowChange) {
  visible.value = false
  rows.value = await feedback.read(() => s.api<Rx[]>(path))
  if (change && target && matchingRows.value.some(row => row.id === target)) feedback.mark(change, [target])
  if (target) await open(target)
}
async function created(id: string, change: RowChange = 'updated') {
  visible.value = false
  emit('changed')
  ElMessage.success('已保存')
  await load(id, change)
}
function save() {
  run(async () => {
    const c = draft.value!,
      f = form.value
    if (
      !source.value ||
      !f.workerMemberId ||
      !f.confirmationId ||
      !f.basis ||
      !f.restrictions ||
      !f.validUntil ||
      f.lines.some((x) => !x.requirements || !x.medicineRevisionId)
    )
      throw Error('请完整填写处方并核对版本')
    const id = await s.api<string>(
      base + '/cases/' + c.id + '/prescriptions',
      'POST',
      { ...f, locationVersion: source.value.locationVersion },
      c.rowVersion,
    )
    await created(id, 'added')
  })
}
function clearExecution(id:string){
  executionPending.value=undefined;s.discard(executionDraftKey(id))
}
async function submitExecution(){
  const request=executionPending.value;if(!request||!current())return
  try{
    await s.api(path+'/'+request.id+'/execute','POST',request.body,request.version,request.key)
    if(!current())return
    clearExecution(request.id)
  }catch(e){
    if(current()&&e instanceof ApiFailure&&e.status<500){
      clearExecution(request.id)
      try{
        detail.value=await s.api<Rx>(path+'/'+request.id)
        if(detail.value.worker&&detail.value.status==='ACTIVE'&&!detail.value.blocked)await loadStock()
      }catch{/* retain original rejection */}
    }
    throw e
  }
  await created(request.id)
}
function act(action: string) {
  run(async () => {
    const d = detail.value!
    if(!current()||executionPending.value)return
    if (action === 'assign-reviewer' && !member.value) throw Error('请选择另一名兽医')
    if (!['submit', 'assign-reviewer'].includes(action) && !reason.value.trim())
      throw Error('请填写相应的记录或依据')
    if (['execute', 'block'].includes(action) && !occurred.value) throw Error('请填写实际发生时间')
    if (action === 'execute' && (!checked.value || !limits.value)) throw Error('请先核对执行对象和限制项')
    let consumptions:StockUsage[]=[]
    let legacyLots:ReturnType<typeof collectLots>=[]
    let untrackedReason=''
    if(action==='execute'){
      if(stockLoading.value||!stockOptions.value||stockError.value)throw Error('尚未成功核对授权库存，请刷新后再次确认')
      if(legacyMode.value){
        if(stockOptions.value.inventoryRequired||!stockOptions.value.legacyUntrackedAllowed)throw Error('当前处方必须关联真实库存批次')
        untrackedReason=legacyReason.value.trim()
        if(!validLegacyReason(untrackedReason))throw Error('请填写 1 至 240 字的未关联库存原因')
        legacyLots=collectLots(lines.value,lotInputs.value)
      }else{
        consumptions=collectConsumptions(lines.value,stockOptions.value,allocationRows.value)
      }
    }
    const targetText=[d.caseNo,'V'+d.revision,d.house,d.pen,d.batch,'存栏版本 '+d.locationVersion].join(' · ')
    const stockText=action==='execute'
      ? legacyMode.value?'。历史未追踪执行：本次不会扣减库存，请核对未关联原因。'
        :'。将登记实际库存扣减：'+consumptions.map(c=>{const l=stockOptions.value?.lots.find(x=>x.id===c.stockLotId);return (l?.lotNo??c.stockLotId)+' '+c.quantity+' '+c.unit}).join('、')+'。'
      : ''
    if (!(await MzMessageBox.confirm(targetText+stockText,actions[action]!,{confirmButtonText:actions[action],cancelButtonText:'取消'}).then(()=>true,()=>false)))return
    const body={
      reason:reason.value,reviewerMemberId:member.value||null,occurredAt:occurred.value?.toISOString(),
      targetChecked:checked.value,restrictionsChecked:limits.value,
      ...(consumptions.length?{consumptions}:{}),...(untrackedReason?{legacyUntrackedReason:untrackedReason,lots:legacyLots}:{})
    }
    if(action==='execute'){
      if(!current())return
      executionPending.value={id:d.id,body,version:d.rowVersion,key:crypto.randomUUID()}
      s.saveDraft(executionDraftKey(d.id),JSON.stringify(executionPending.value))
      await submitExecution()
    }else{
      await s.api(path+'/'+d.id+'/'+action,'POST',body,d.rowVersion)
      await created(d.responsible&&!d.author?'':d.id)
    }
  })
}
onMounted(() => run(() => load(props.target)))
</script>
<template>
  <section class="mz-list-page">
    <div class="line mz-page-heading">
      <h1><img src="/icons/prescription.svg" width="44" height="44" alt=""  />处方与用药</h1>
      <div class="mz-action-group">
      <ElButton :loading="reading" :disabled="busy" @click="run(() => load())">刷新</ElButton>
    </div>
    </div>
    <p>仅显示本人负责、受邀复核或已分派执行的处方。责任兽医可从病例的专业记录起草。</p>
    <ElAlert v-if="error && !visible" type="error" :title="error" :closable="false" />
    <ElCard shadow="never" class="mz-list-surface"
      ><div class="mz-list-toolbar"><div class="mz-filter-field"><label for="rx-lot-filter">实际药品批号</label><ElInput
        id="rx-lot-filter"
        v-model="lotQuery"
        clearable
        class="mb-4"
        aria-label="按实际药品批号查询"
        placeholder="完整药品批号，区分大小写" /></div></div>
      <ElTable :data="matchingRows" row-key="id" :row-class-name="feedback.rowClass" :aria-busy="reading">
        <ElTableColumn label="病例与版本" min-width="185"
          ><template #default="{ row }"
            ><ElButton link type="primary" :disabled="busy" @click="run(() => open(row.id))"
              >{{ row.caseNo }} · V{{ row.revision }}</ElButton
            ></template
          ></ElTableColumn
        >
        <ElTableColumn label="状态" min-width="125"
          ><template #default="{ row }"
            ><ElTag :type="row.blocked || row.status === 'PAUSED' ? 'warning' : 'primary'">{{
              states[row.status]
            }}</ElTag></template
          ></ElTableColumn
        >
        <ElTableColumn prop="house" label="猪舍" /><ElTableColumn prop="pen" label="栏位" /><ElTableColumn
          prop="batch"
          label="批次"
        />
        <ElTableColumn prop="reviewerName" label="复核兽医" min-width="108" /><ElTableColumn
          prop="assignee"
          label="执行人"
        />
        <ElTableColumn label="有效期至" min-width="175"
          ><template #default="{ row }">{{ time(row.validUntil) }}</template></ElTableColumn
        >
        <template #empty>
          <ElSkeleton v-if="reading" class="mz-table-skeleton" :count="3" :rows="3" role="status" aria-label="正在加载处方" />
          <ElEmpty v-else
            :description="
              readFailed ? '数据未加载，请刷新' : lotQuery.trim() ? '可见处方中未查到该批号，未登记批号的记录不会匹配' : '暂无关联处方'
            "
        /></template> </ElTable
    ></ElCard>
    <MzDrawer
      v-model="visible"
      :title="draft ? '起草处方 · ' + draft.caseNo : detail ? detail.caseNo + ' · V' + detail.revision : '处方与用药'"
      size="min(640px,100vw)"
      :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy"
      destroy-on-close
    >
      <ElForm v-if="draft" label-position="top">
        <ElAlert
          class="mb-4"
          v-if="!notes?.length"
          type="warning"
          title="请先在本轮病例中完成专业确认。"
          :closable="false"
        />
        <ElFormItem required label="本轮专业确认"
          ><ElSelect v-model="form.confirmationId"
            ><ElOption v-for="n in notes" :key="n.id" :value="n.id" :label="n.body" /></ElSelect
        ></ElFormItem>
        <ElFormItem required label="来源异常"
          ><ElSelect v-model="form.incidentId" @change="resetTarget"
            ><ElOption
              v-for="p in draft.sources"
              :key="p.id"
              :value="p.id"
              :label="[p.house, p.pen, p.batch, p.id.slice(0, 8)].join(' · ')" /></ElSelect
        ></ElFormItem>
        <ElFormItem required label="当前执行位置">
          <ElSelect
            v-model="form.targetPenId"
            :disabled="!form.incidentId"
            placeholder="核对实际栏位和批次"
            no-data-text="暂无可用位置"
            @change="form.workerMemberId = ''"
          >
            <ElOption v-for="p in positions" :key="p.penId" :value="p.penId" :label="positionLabel(p)" />
          </ElSelect>
        </ElFormItem>
        <ElAlert
          class="mb-4"
          v-if="form.incidentId && !positions.length"
          type="warning"
          :closable="false"
          title="没有可执行的在栏位置，请核对转栏流水和负责范围。"
        />
        <ElAlert
          class="mb-4"
          v-else-if="positions.some((p) => !p.original)"
          type="warning"
          :closable="false"
          title="该批次有转栏记录，请核实实际执行对象。原处方不会随转栏迁移。"
        />
        <ElFormItem required label="指定执行人"
          ><ElSelect :disabled="!source" v-model="form.workerMemberId" no-data-text="当前栏位无可用执行人"
            ><ElOption
              v-for="p in workers"
              :key="p.memberId"
              :value="p.memberId"
              :label="p.login" /></ElSelect
        ></ElFormItem>
        <ElFormItem required label="开具依据"
          ><ElInput v-model.trim="form.basis" type="textarea" maxlength="1000"
        /></ElFormItem>
        <ElAlert
          class="mb-4"
          v-if="!medicines.length"
          title="暂无依据有效的已发布药品资料"
          type="warning"
          :closable="false"
        />
        <ElCard class="mb-4" v-for="(item, i) in form.lines" :key="i" shadow="never">
          <ElFormItem required label="药品资料版本"
            ><ElSelect v-model="item.medicineRevisionId" filterable
              ><ElOption
                v-for="m in medicines"
                :key="m.id"
                :label="m.title + ' · V' + m.revision"
                :value="m.id" /></ElSelect
          ></ElFormItem>
          <ElFormItem required label="执行要求"
            ><ElInput v-model.trim="item.requirements" type="textarea" maxlength="1000"
          /></ElFormItem>
          <ElButton v-if="form.lines.length > 1" link type="danger" @click="form.lines.splice(i, 1)"
            >移除此项</ElButton
          >
        </ElCard>
        <ElButton
          class="mb-4"
          :disabled="form.lines.length >= 20"
          @click="form.lines.push({ medicineRevisionId: '', requirements: '' })"
          >添加药品</ElButton
        >
        <ElFormItem required label="限制项及解除条件"
          ><ElInput v-model.trim="form.restrictions" type="textarea" maxlength="1000"
        /></ElFormItem>
        <ElFormItem required label="有效期至"
          ><ElDatePicker v-model="form.validUntil" type="datetime"
        /></ElFormItem>
        <ElButton type="primary" :loading="busy" @click="save">保存草稿</ElButton>
      </ElForm>
      <template v-if="detail">
        <div class="line">
          <ElTag>{{ states[detail.status] }}</ElTag
          ><ElButton
            v-if="detail.author || detail.responsible"
            link
            type="primary"
            @click="emit('open', 'casebook', detail.caseId)"
            >返回病例</ElButton
          >
          <ElButton
            v-if="detail.author && ['RETURNED', 'WITHDRAWN'].includes(detail.status)"
            :disabled="busy"
            @click="run(() => open('new:' + detail!.caseId))"
            >另建修订版</ElButton
          >
        </div>
        <h2>{{ detail.house }} · {{ detail.pen }} · {{ detail.batch }}</h2>
        <p>
          存栏版本 {{ detail.locationVersion }} · 执行人 {{ detail.assignee }} · 有效期至
          {{ time(detail.validUntil) }}
        </p>
        <ElAlert
          v-if="
            ['ACTIVE', 'PENDING', 'DRAFT', 'PAUSED'].includes(detail.status) &&
            (detail.blocked || detail.status === 'PAUSED')
          "
          type="warning"
          :closable="false"
          :title="warnings[detail.reason] || warnings[detail.blocked] || '已暂停，不得继续执行'"
        />
        <ElAlert
          v-if="detail.responsible && !detail.author"
          type="info"
          :closable="false"
          :title="
            detail.status === 'EXECUTED'
              ? '接任处方已执行，请核对执行记录与限制项后登记解除依据。'
              : '接任处方已暂停。请核实现场情况后撤回，需继续处理时从病例重新确认。'
          "
        />
        <p v-if="detail.confirmation">专业确认 · {{ detail.confirmation }}</p>
        <p v-if="detail.basis">依据 · {{ detail.basis }}</p>
        <ElCard v-for="line in lines" :key="line.medicineRevisionId" class="rx-clinical-line" shadow="never"
          ><strong>{{ line.title }} · V{{ line.revision }}</strong>
          <p>{{ line.requirements }}</p>
          <p>注意事项</p><RichTextView :value="line.cautions" /></ElCard
        >
        <p>限制项 · {{ detail.restrictions }}</p>
        <p v-if="detail.reviewReason">复核意见 · {{ detail.reviewReason }}</p>
        <p v-if="detail.status === 'WITHDRAWN'">撤回原因 · {{ detail.reason }}</p>
        <ElCard v-for="e in events" :key="e.action+e.occurredAt" shadow="never"
          ><strong
            >{{ e.action === 'BLOCK' ? '受阻' : e.action === 'EXECUTE' ? '实际执行' : '解除限制' }} ·
            {{ e.actor }}</strong
          >
          <p>{{ time(e.occurredAt) }} · {{ e.evidence }}</p>
          <ElTag v-if="e.action==='EXECUTE'" :type="e.inventoryMode==='TRACKED'?'success':'info'" effect="plain">{{e.inventoryMode==='TRACKED'?'已联动库存扣减':e.inventoryMode==='LEGACY_UNTRACKED'?'历史未追踪库存':'历史库存未追踪'}}</ElTag><p v-if="e.inventoryMode==='TRACKED'" class="rx-execution-history-note">以下为原执行时登记的库存扣减；后续库存核算更正以库存台账为准，原执行事实不变。</p><p v-if="e.legacyUntrackedReason">未关联库存原因：{{e.legacyUntrackedReason}}</p><p v-for="c in e.consumptions" :key="c.stockEventId">{{c.title}} · 批号 {{c.lotNo}} · 执行时登记扣减 {{formatStockAmount(c.quantity)}} {{c.unit}}（流水 {{c.stockEventId.slice(0,8)}}）</p><p v-for="(lot, i) in e.lots" :key="i">
            {{ lot.title }} · V{{ lot.revision }} · 批号 {{ lot.lotNo }}
          </p></ElCard
        >
        <ElAlert v-if="executionPending&&!busy" type="warning" :closable="false" title="上次实际执行提交结果未确认，请使用原登记编号核对或重试。不要重复录入或进行其他操作。"><ElButton :disabled="busy" @click="run(submitExecution)">原编号重试</ElButton><ElButton :disabled="busy" @click="run(()=>open(detail!.id))">核对处方状态</ElButton></ElAlert>
        <ElForm v-if="options.length" label-position="top">
          <PrescriptionStockAllocation v-if="options.includes('execute')"
            :lines="lines" :options="stockOptions" v-model:rows="allocationRows" v-model:legacy-mode="legacyMode"
            v-model:legacy-reason="legacyReason" :loading="stockLoading" :error="stockError" :disabled="busy||!!executionPending" @refresh="run(loadStock)"/>
          <template v-if="options.includes('execute') && legacyMode && stockOptions?.legacyUntrackedAllowed">
            <ElFormItem v-for="line in lines" :key="line.medicineRevisionId" :label="line.title+' · V'+line.revision+' 实际包装批号（历史记录，选填）'">
              <ElInput v-model="lotInputs[line.medicineRevisionId]" :disabled="busy||!!executionPending" placeholder="仅记录可核对的实际包装批号，不推算库存"/>
            </ElFormItem>
          </template>
          <ElFormItem
            v-if="options.includes('submit') || options.includes('assign-reviewer')"
            label="独立复核兽医"
            ><ElSelect v-model="member" clearable placeholder="暂缺时可提交为待复核"
              ><ElOption
                v-for="p in detail.candidates"
                :key="p.memberId"
                :value="p.memberId"
                :label="p.login" /></ElSelect
          ></ElFormItem>
          <ElAlert v-if="!member && (options.includes('submit') || (options.includes('assign-reviewer') && detail.blocked==='REVIEWER_REQUIRED'))"
            :closable="false" type="info" title="未指定复核人时，成员管理页会提示本栏的复核需求。管理者仅协调人员，须由开方兽医指定另一名合资格兽医。"/>
          <template v-if="options.includes('block')"
            ><ElFormItem label="实际发生时间"
              ><ElDatePicker v-model="occurred" type="datetime"
            /></ElFormItem>
            <ElCheckbox v-model="checked">已核对舍栏、批次和版本</ElCheckbox
            ><ElCheckbox v-model="limits">已核对限制项</ElCheckbox></template
          >
          <ElFormItem label="复核意见、撤回原因、执行记录或解除依据"
            ><ElInput v-model.trim="reason" type="textarea" maxlength="500"
          /></ElFormItem>
          <div class="line">
            <ElButton
              v-for="a in options"
              :key="a"
              :loading="busy"
              :disabled="!!executionPending||(a==='execute'&&(!stockOptions||stockLoading||!!stockError))"
              :type="['withdraw', 'block', 'return'].includes(a) ? 'warning' : 'primary'"
              @click="act(a)"
              >{{ actions[a] }}</ElButton
            >
          </div>
        </ElForm>
      </template>
      <ElAlert v-if="error" type="error" :title="error" :closable="false" />
    </MzDrawer>
  </section>
</template>
<style scoped>
.rx-execution-history-note{color:var(--mz-muted);font-size:13px;line-height:1.5}
.rx-clinical-line{margin:8px 0}.rx-clinical-line :deep(.el-card__body){padding:12px 16px}.rx-clinical-line p{margin:7px 0;line-height:1.55}.rx-clinical-line :deep(.mz-rich-content){margin:4px 0}
.line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
h1,
h2 {
  font-weight: 500;
  font-size: 20px;
}
p,
h2 {
  margin: 14px 0;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
section {
  min-width: 0;
}
</style>
