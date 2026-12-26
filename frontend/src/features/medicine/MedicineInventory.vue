<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import {
  AlertCircleIcon, Analytics01Icon, CalendarClockIcon, ClipboardListIcon, FileVerifiedIcon, PackageCheckIcon,
  PackageOutOfStockIcon, PackageReceiveIcon, PackageSentIcon, TransactionHistoryIcon, WarehouseIcon,
} from '@hugeicons/core-free-icons'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import type { TabsInstance } from 'element-plus'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import {ElAlert,ElButton,ElCard,ElCheckbox,ElDescriptions,ElDescriptionsItem,ElDatePicker,ElEmpty,ElForm,ElFormItem,ElInput,ElMessage,ElOption,ElPagination,ElSelect,ElTabPane,ElTabs,ElTable,ElTableColumn,ElTag,ElDropdown,ElDropdownMenu,ElDropdownItem,ElLoading} from 'element-plus'
import { ApiFailure } from '@/api/errors'
import { useSession } from '@/stores/session'
import { err, time } from '@/shared/utils/format'
import { collectConsumptions,formatStockAmount,stockAmount,type StockOptions } from '../../../../shared/medicine-stock'
import PrescriptionStockAllocation from './components/PrescriptionStockAllocation.vue'
import SupplyPanel from './components/SupplyPanel.vue'
import InventoryTrend from './components/InventoryTrend.vue'
import {movementAllowed,newThresholdTarget,prescriptionAvailable,expiryLabels,expiryTone,groupKey,isPrescriptionSource,lotExpiry,quantityLabel as q,sourceCorrectable,sourceLabels,stockAlertLabels,stockLabels,stockTone,type InventoryAlert,type InventoryEvent as Event,type InventoryGroup,type InventoryLot as Lot,type InventoryOverview,type InventorySource,type StockStatus,type AlertType} from './inventory-model'
const vLoading=ElLoading.directive
type Medicine={id:string;entryId:string;title:string;code:string;revision:number;valid:boolean}
type Kind='NEW'|'RECEIPT'|'ISSUE'|'COUNT'|'REVERSAL'
type Pending={path:string;body:object;key:ReturnType<typeof crypto.randomUUID>;version?:number;method?:'POST'|'PUT';operation?:'MOVEMENT'|'THRESHOLD'|'CORRECTION'|'EXPIRY';sourcePrescriptionId?:string}
type AllocationRow={key:string;medicineRevisionId:string;stockLotId:string;quantity:string}
const s=useSession(),path=s.base+'/medicine-stock'
const scope=s.me?.user.contextVersion,sessionId=s.me?.user.sessionId
const draftKey='inventory-pending:'+s.me?.user.login+':'+s.farm?.id
const lots=ref<Lot[]>([]),medicines=ref<Medicine[]>([]),events=ref<Event[]>([]),overview=ref<InventoryOverview>()
const selected=ref<Lot>(),busy=ref(false),problem=ref(''),overviewProblem=ref(''),filter=ref('')
const dialog=ref(false),kind=ref<Kind>('NEW'),medicineId=ref(''),lotNo=ref(''),unit=ref(''),expiresOn=ref<string|null>(null),amount=ref(''),reason=ref(''),reversal=ref<Event>()
const pending=ref<Pending>(),ledgerVisible=ref(false),highlightEvent=ref(''),sourceVisible=ref(false),source=ref<InventorySource>(),sourceProblem=ref('')
const correcting=ref(false),correctionRows=ref<AllocationRow[]>([]),correctionReason=ref('')
const expiryDialog=ref(false),expiryLot=ref<Lot>(),expiryDate=ref<string|null>(null),expiryReason=ref('')
const thresholdMedicine=ref(''),thresholdUnit=ref('')
const thresholdDialog=ref(false),thresholdGroup=ref<InventoryGroup>(),thresholdEnabled=ref(true),thresholdValue=ref('')
const tab=ref('groups'),groupStatus=ref<StockStatus|'ALL'>('ALL'),batchFilter=ref('ALL'),alertFilter=ref<AlertType|'ALL'>('ALL'),lotGroup=ref(''),page=ref(1),pageSize=20
const days=ref(7),trendUnit=ref('')
const saved=s.draft(draftKey)
if(saved){try{pending.value=JSON.parse(saved) as Pending}catch{s.discard(draftKey)}}
const labels:Record<Kind,string>={NEW:'新批号入库',RECEIPT:'追加进货',ISSUE:'出库',COUNT:'实物盘点',REVERSAL:'冲销'}
const sourceModeLabels:Record<string,string>={TRACKED:'已关联库存',LEGACY_UNTRACKED:'历史未追踪',HISTORICAL_UNTRACKED:'历史库存未追踪'}
const current=()=>s.me?.user.sessionId===sessionId&&s.me?.user.contextVersion===scope&&s.base+'/medicine-stock'===path
const keyword=computed(()=>filter.value.trim().toLowerCase())
const match=(...values:(string|null|undefined)[])=>!keyword.value||values.some(v=>v?.toLowerCase().includes(keyword.value))
const businessDay=computed(()=>overview.value?.window.to)
const filteredGroups=computed(()=>(overview.value?.groups??[]).filter(g=>match(g.title,g.code,g.unit)&&(groupStatus.value==='ALL'||g.stockStatus===groupStatus.value)))
const groupSelection=computed(()=>overview.value?.groups.find(g=>groupKey(g.medicineEntryId,g.unit)===lotGroup.value))
const filteredLots=computed(()=>lots.value.filter(r=>{
 if(!match(r.title,r.code,r.lotNo,r.unit)||lotGroup.value&&(!r.medicineEntryId||groupKey(r.medicineEntryId,r.unit)!==lotGroup.value))return false
 const state=lotExpiry(r,businessDay.value),positive=Number(r.balance)>0
 switch(batchFilter.value){case 'AVAILABLE':return prescriptionAvailable(r);case 'EMPTY':return !positive;case 'UNAVAILABLE':return positive&&!prescriptionAvailable(r);case 'EXPIRED':case 'EXPIRING':case 'UNKNOWN':return state===batchFilter.value&&positive;case 'CATALOG':return r.catalogStatus!=='PUBLISHED'||!r.valid;default:return true}
}))
const filteredAlerts=computed(()=>(overview.value?.alerts??[]).filter(a=>(alertFilter.value==='ALL'||a.type===alertFilter.value)&&match(a.title,a.lotNo,a.unit)))
const paged=<T,>(rows:T[])=>rows.slice((page.value-1)*pageSize,page.value*pageSize)
const currentTotal=computed(()=>tab.value==='groups'?filteredGroups.value.length:tab.value==='batches'?filteredLots.value.length:tab.value==='alerts'?filteredAlerts.value.length:0)
watch([tab,filter,groupStatus,batchFilter,alertFilter,lotGroup],()=>page.value=1)
watch(currentTotal,n=>{page.value=Math.min(page.value,Math.max(1,Math.ceil(n/pageSize)))})
const units=computed(()=>[...new Set([...(overview.value?.groups??[]).map(g=>g.unit),...(overview.value?.trend??[]).map(d=>d.unit)])].sort())
watch(units,v=>{if(!v.includes(trendUnit.value))trendUnit.value=v[0]??''},{immediate:true})
const trendRows=computed(()=>(overview.value?.trend??[]).filter(d=>d.unit===trendUnit.value))
const expiryAlertCount=computed(()=>overview.value?overview.value.summary.expiredLotCount+overview.value.summary.expiringLotCount+overview.value.summary.unknownExpiryLotCount:0)
const sourceLines=computed(()=>[...new Map((source.value?.consumptions??[]).map(c=>[c.medicineRevisionId,{medicineRevisionId:c.medicineRevisionId,title:c.title??lots.value.find(l=>l.id===c.stockLotId)?.title??c.medicineRevisionId.slice(0,8),revision:c.revision??0}])).values()])
const correctionOptions=computed<StockOptions|null>(()=>source.value?{inventoryRequired:true,legacyUntrackedAllowed:false,lots:source.value.lots.map(l=>({...l,ledgerBalance:l.balance,balance:l.correctionAvailable??l.balance}))}:null)
async function run(fn:()=>Promise<void>){
 if(busy.value||!current())return
 busy.value=true;problem.value='';sourceProblem.value=''
 try{await fn()}catch(e){if(current()){problem.value=err(e);if(sourceVisible.value)sourceProblem.value=problem.value}}finally{busy.value=false}
}
async function refreshOverview(){
 try{
  const next=await s.api<InventoryOverview>(path+'/overview?days='+days.value)
  if(!current())return
  if(!next?.summary||!Array.isArray(next.groups)||!Array.isArray(next.alerts)||!Array.isArray(next.trend)||next.window?.days!==days.value)throw Error('库存统计响应异常，请刷新重试')
  overview.value=next;overviewProblem.value=''
 }catch(e){
  if(!current())return
  overview.value=undefined
  overviewProblem.value=e instanceof ApiFailure&&e.status===404?'库存统计接口暂未就绪，现有批次台账仅供查看；待新版库存联动服务就绪后方可登记。':'库存概览未加载：'+err(e)
  if(tab.value!=='batches')tab.value='batches'
 }
}
async function refresh(){
 const [next,choices]=await Promise.all([s.api<Lot[]>(path+'/lots'),s.api<Medicine[]>(path+'/medicines')])
 if(!current())return
 lots.value=next;medicines.value=choices
 await refreshOverview()
 if(!current())return
 if(selected.value){selected.value=next.find(x=>x.id===selected.value?.id);events.value=selected.value&&ledgerVisible.value?await s.api<Event[]>(path+'/lots/'+selected.value.id+'/events'):[]}
}
function chooseGroup(g:{medicineEntryId:string;unit:string}){lotGroup.value=groupKey(g.medicineEntryId,g.unit);batchFilter.value='ALL';filter.value='';tab.value='batches'}
function chooseAlert(a:InventoryAlert){
 if(a.lotId){const lot=lots.value.find(l=>l.id===a.lotId);if(lot){inspect(lot);return}}
 chooseGroup(a)
}
function chooseRisk(type:AlertType|'ALL'){alertFilter.value=type;filter.value='';tab.value='alerts'}
function inspect(row:Lot,eventId=''){
 run(async()=>{selected.value=row;events.value=[];highlightEvent.value=eventId;ledgerVisible.value=true;const result=await s.api<Event[]>(path+'/lots/'+row.id+'/events');if(current())events.value=result})
}
function more(){run(async()=>{if(!selected.value||!events.value.length)return;const before=events.value[events.value.length-1]!.version;const next=await s.api<Event[]>(path+'/lots/'+selected.value.id+'/events?before='+before);if(current())events.value.push(...next)})}
function canReverse(e:Event){return !!overview.value&&selected.value?.rowVersion===e.version&&e.kind!=='REVERSAL'&&!e.reversed&&!isPrescriptionSource(e)}
function start(action:Kind,row?:Lot,event?:Event){
 if(pending.value||busy.value||!overview.value)return
 if(row&&!movementAllowed(row,action))return
 kind.value=action;if(row&&selected.value?.id!==row.id){selected.value=row;events.value=[]}
 reversal.value=event;medicineId.value=lotNo.value=unit.value=amount.value=reason.value='';expiresOn.value=null;dialog.value=true
}
function startExpiry(row:Lot){if(pending.value||busy.value||row.expiresOn||!overview.value)return;expiryLot.value=row;expiryDate.value=null;expiryReason.value='';expiryDialog.value=true}
function lotCommand(command:Kind|'EXPIRY',row:Lot){if(command==='EXPIRY')startExpiry(row);else start(command,row)}
function startThreshold(g?:InventoryGroup){
 if(pending.value||busy.value||!overview.value)return
 thresholdMedicine.value=thresholdUnit.value=problem.value=''
 thresholdGroup.value=g
 thresholdEnabled.value=!g||g.thresholdVersion===0||g.minimumBalance!==null
 thresholdValue.value=g?.minimumBalance==null?'':String(g.minimumBalance)
 thresholdDialog.value=true
}
function clearPending(){pending.value=undefined;s.discard(draftKey)}
function submitSupply(body:object){run(async()=>{const row=selected.value;if(!row||pending.value||!current())return;remember({path:path+'/lots/'+row.id+'/supply',body,version:row.rowVersion,key:crypto.randomUUID()});await send()})}
function remember(request:Pending){pending.value=request;s.saveDraft(draftKey,JSON.stringify(request))}
async function loadSource(id:string){
 source.value=undefined;sourceProblem.value='';sourceVisible.value=true;correcting.value=false
 const next=await s.api<InventorySource>(path+'/prescriptions/'+id+'/source')
 if(current())source.value=next
}
async function refreshCorrection(){const old=source.value;if(!old)return;const next=await s.api<InventorySource>(path+'/prescriptions/'+old.prescriptionId+'/source');if(!current())return;source.value=next;if(next.latestSourceId!==old.latestSourceId){correcting.value=false;throw Error('处方库存来源已更改，请重新核对当前有效消耗后再更正')}}
function inspectSource(e:Event){if(e.prescriptionId)run(()=>loadSource(e.prescriptionId!))}
function locateSourceLot(lotId:string,eventId:string){
 const lot=lots.value.find(l=>l.id===lotId);if(!lot)return
 sourceVisible.value=false;inspect(lot,eventId)
}
function startCorrection(){
 const x=source.value;if(!x||!sourceCorrectable(x)||pending.value||busy.value||!overview.value)return
 correctionRows.value=x.consumptions.map(c=>({key:crypto.randomUUID(),medicineRevisionId:c.medicineRevisionId,stockLotId:c.stockLotId,quantity:String(c.quantity)}));correctionReason.value='';correcting.value=true
}
async function send(){
 const request=pending.value;if(!request||!current())return
 if(!overview.value)throw Error('库存联动服务尚未就绪，暂不能提交库存变动')
 try{await s.api(request.path,request.method??'POST',request.body,request.version,request.key)}
 catch(e){
  if(current()&&e instanceof ApiFailure&&e.status<500){
   clearPending()
   if(e.status===412||e.code==='KEY_REUSED'){dialog.value=false;thresholdDialog.value=false;expiryDialog.value=false}
   try{await refresh();if(request.operation==='CORRECTION'&&request.sourcePrescriptionId)await loadSource(request.sourcePrescriptionId)}catch{/* original failure remains */}
  }
  throw e
 }
 if(!current())return
 clearPending();dialog.value=false;thresholdDialog.value=false;expiryDialog.value=false;correcting.value=false
 ElMessage.success(request.path.endsWith('/supply')?'批次信息已更新':request.operation==='THRESHOLD'?'预警阈值已保存':request.operation==='EXPIRY'?'已核实并登记效期':request.operation==='CORRECTION'?'处方库存更正已登记，原执行事实保留':'库存流水已登记')
 if(request.operation==='THRESHOLD'){filter.value='';groupStatus.value='ALL';tab.value='groups'}
 await refresh()
 if(request.operation==='CORRECTION'&&request.sourcePrescriptionId)await loadSource(request.sourcePrescriptionId)
}
function submit(){
 run(async()=>{
  if(pending.value)return
  if(!reason.value.trim()||reason.value.trim().length>240)throw Error('请输入变动原因，最多240字')
  if(kind.value!=='REVERSAL'&&(stockAmount(amount.value)===undefined||(kind.value!=='COUNT'&&Number(amount.value)<=0)))throw Error('请填写有效数量，最多三位小数')
  const fresh=kind.value==='NEW'
  if(fresh&&(!medicineId.value||!lotNo.value.trim()||!unit.value.trim()))throw Error('请选择目录药品并填写批号、计量单位')
  if(!fresh&&!selected.value)return
  if(!fresh&&selected.value&&!movementAllowed(selected.value,kind.value))throw Error('此批次已召回，禁止普通收发')
  if(kind.value==='REVERSAL'&&(!reversal.value||!canReverse(reversal.value)))throw Error('仅可冲销当前最后一笔手工未冲销流水')
  const body=fresh?{medicineRevisionId:medicineId.value,lotNo:lotNo.value.trim(),unit:unit.value.trim(),expiresOn:expiresOn.value,quantity:amount.value,reason:reason.value.trim()}:
   {kind:kind.value,quantity:kind.value==='REVERSAL'?null:amount.value,reversedEventId:kind.value==='REVERSAL'?reversal.value?.id:null,reason:reason.value.trim()}
  remember({path:fresh?path+'/lots':path+'/lots/'+selected.value!.id+'/events',body,key:crypto.randomUUID(),version:fresh?undefined:selected.value!.rowVersion,method:'POST',operation:'MOVEMENT'})
  await send()
 })
}
function submitThreshold(){
 run(async()=>{
  if(!overview.value||pending.value)return
  const g=thresholdGroup.value??newThresholdTarget(thresholdMedicine.value,thresholdUnit.value,overview.value.groups)
  if(thresholdEnabled.value&&stockAmount(thresholdValue.value)===undefined)throw Error('请填写有效的非负阈值，最多三位小数')
  remember({path:path+'/thresholds',body:{medicineEntryId:g.medicineEntryId,unit:g.unit,minimumBalance:thresholdEnabled.value?formatStockAmount(thresholdValue.value):null},key:crypto.randomUUID(),version:g.thresholdVersion,method:'PUT',operation:'THRESHOLD'})
  await send()
 })
}
function submitExpiry(){run(async()=>{const lot=expiryLot.value;if(!lot||lot.expiresOn||pending.value)return;if(!expiryDate.value||!expiryReason.value.trim()||expiryReason.value.trim().length>240)throw Error('请核实实际包装有效期及登记原因');remember({path:path+'/lots/'+lot.id+'/expiry',body:{expiresOn:expiryDate.value,reason:expiryReason.value.trim()},version:lot.rowVersion,key:crypto.randomUUID(),method:'PUT',operation:'EXPIRY'});await send()})}
function submitCorrection(){
 run(async()=>{
  const x=source.value;if(!x||!sourceCorrectable(x)||pending.value)return
  if(!correctionReason.value.trim()||correctionReason.value.trim().length>240)throw Error('请明确填写库存更正原因，最多240字')
  const consumptions=collectConsumptions(sourceLines.value,correctionOptions.value??undefined,correctionRows.value)
  const confirm=await MzMessageBox.confirm('将关联冲销当前有效的库存消耗并重新登记核对后的实际批次与数量。原处方执行事实及所有流水保留，不能用于撤销临床给药事实。','确认处方库存更正',{type:'warning',confirmButtonText:'确认库存更正'}).then(()=>true,()=>false)
  if(!confirm||!current())return
  remember({path:path+'/prescriptions/'+x.prescriptionId+'/corrections',body:{expectedSourceId:x.latestSourceId,reason:correctionReason.value.trim(),consumptions},key:crypto.randomUUID(),method:'POST',operation:'CORRECTION',sourcePrescriptionId:x.prescriptionId})
  await send()
 })
}
function abandon(){run(async()=>{const confirmed=await MzMessageBox.confirm('请先核对相关库存流水、阈值或处方库存来源记录是否已经登记；此操作只放弃重试，不撤销服务端记录。','核对结果',{type:'warning'}).then(()=>true,()=>false);if(confirmed){clearPending();dialog.value=false;thresholdDialog.value=false;expiryDialog.value=false;correcting.value=false;await refresh()}})}
function rowClass({row}:{row:Event}){return row.id===highlightEvent.value?'inventory-event-highlight':''}
const compact = useCompactTable(1050)
const inventoryTabs = ref<TabsInstance>()
let resizeTimer: number | undefined
function revealSelectedTab() {
  // Wait for Element Plus to recalculate the scrollable tab strip after rotation.
  window.clearTimeout(resizeTimer)
  resizeTimer = window.setTimeout(() => inventoryTabs.value?.tabNavRef?.scrollToActiveTab(), 100)
}
onMounted(() => window.addEventListener('resize', revealSelectedTab))
onUnmounted(() => {
  window.removeEventListener('resize', revealSelectedTab)
  window.clearTimeout(resizeTimer)
})
onMounted(()=>run(refresh))
</script>
<template>
 <section class="inventory-panel mz-list-page">
  <header class="mz-page-heading"><div class="mz-page-heading__main"><h1><img src="/icons/inventory.svg" alt=""/>药品库存</h1><p>{{s.farm?.name}} · 实物台账、库存预警及处方执行联动</p></div>
   <div class="mz-action-group"><ElButton :icon="actionIcon.refresh" :loading="busy" @click="run(refresh)">刷新</ElButton><ElButton :icon="actionIcon.stockIn" type="primary" :disabled="busy||!!pending||!overview" @click="start('NEW')">新批号入库</ElButton></div>
  </header>
  <ElAlert v-if="problem&&!dialog&&!thresholdDialog&&!expiryDialog&&!sourceVisible" type="error" :title="problem" :closable="false"/>
  <ElAlert v-if="pending&&!busy" title="上次提交结果未确认；请先核对服务端记录或使用原编号重试，勿重复登记。" type="warning" :closable="false"><ElButton :icon="actionIcon.retry" :disabled="busy||!overview" @click="run(send)">原编号重试</ElButton><ElButton :icon="actionIcon.check" :disabled="busy" @click="abandon">已核对并放弃重试</ElButton></ElAlert>
  <ElAlert v-if="overviewProblem" type="warning" :title="overviewProblem" :closable="false"/>
  <ElAlert v-if="overview && overview.summary.expiringLotCount>0" type="warning" :closable="false">
    <template #title>未来 30 日内有 {{overview.summary.expiringLotCount}} 批库存到期
      <ElButton :icon="actionIcon.tracking" link type="primary" @click="chooseRisk('EXPIRING')">核对临期批号</ElButton>
    </template>
  </ElAlert>
  <div v-if="overview" class="inventory-metrics" aria-label="当前库存预警概览">
   <ElCard shadow="never" class="inventory-metric mz-list-surface">
    <span class="metric-label"><HugeiconsIcon :icon="WarehouseIcon" :size="18" aria-hidden="true" />库存批次</span>
    <strong>{{overview.summary.lotCount}}<small> 批</small></strong>
    <p><span>正余额 {{overview.summary.inStockLotCount}}</span> · <span>零余额 {{overview.summary.emptyLotCount}}</span></p>
   </ElCard>
   <ElCard shadow="never" class="inventory-metric mz-list-surface">
    <span class="metric-label"><HugeiconsIcon :icon="PackageOutOfStockIcon" :size="18" aria-hidden="true" />可用缺货</span>
    <strong :class="{danger:overview.summary.outOfStockGroupCount}">{{overview.summary.outOfStockGroupCount}}<small> 组</small></strong>
    <ElButton :icon="actionIcon.warning" link type="primary" @click="chooseRisk('OUT_OF_STOCK')">查看缺货</ElButton>
   </ElCard>
   <ElCard shadow="never" class="inventory-metric mz-list-surface">
    <span class="metric-label"><HugeiconsIcon :icon="AlertCircleIcon" :size="18" aria-hidden="true" />低库存</span>
    <strong :class="{warning:overview.summary.lowGroupCount}">{{overview.summary.lowGroupCount}}<small> 组</small></strong>
    <ElButton :icon="actionIcon.warning" link type="primary" @click="chooseRisk('LOW_STOCK')">查看低库存</ElButton>
   </ElCard>
   <ElCard shadow="never" class="inventory-metric mz-list-surface">
    <span class="metric-label"><HugeiconsIcon :icon="CalendarClockIcon" :size="18" aria-hidden="true" />效期需核对</span>
    <strong :class="{warning:expiryAlertCount}">{{expiryAlertCount}}<small> 批</small></strong>
    <p><span>过期 {{overview.summary.expiredLotCount}}</span> · <span>临期 {{overview.summary.expiringLotCount}}</span> · <span>未知 {{overview.summary.unknownExpiryLotCount}}</span></p>
   </ElCard>
  </div>
  <ElCard shadow="never" class="mz-list-surface">
   <div class="inventory-intro"><strong>库存口径</strong><span>账面余额按药品和库存单位分别统计。实物可用量只计效期明确、未过期且未召回的批次，用于库存预警。当前版处方还要求资料已发布且依据有效，执行时须匹配处方指定版本。</span></div>
   <ElTabs ref="inventoryTabs" v-model="tab">
    <ElTabPane name="groups" :disabled="!overview">
     <template #label><span class="mz-option-label"><HugeiconsIcon :icon="WarehouseIcon" :size="16" aria-hidden="true" />药品及单位汇总</span></template>
     <div class="mz-list-toolbar inv-gap"><div class="mz-filter-field"><label>搜索药品或单位</label><ElInput v-model="filter" placeholder="名称、编码或单位" clearable/></div><div class="mz-filter-field inv-small-filter"><label>库存状态</label><ElSelect v-model="groupStatus"><ElOption value="ALL" label="全部状态"/><ElOption v-for="(label,status) in stockLabels" :key="status" :value="status" :label="label"/></ElSelect></div><ElButton :icon="actionIcon.settings" :disabled="busy||!!pending||!overview" @click="startThreshold()">首次入库前设阈值</ElButton><span class="inventory-count">{{filteredGroups.length}} 组 · 未配置阈值 {{overview?.summary.unconfiguredGroupCount??0}} 组</span></div>
     <ElTable :data="paged(filteredGroups)" v-loading="busy" :row-key="row=>groupKey(row.medicineEntryId,row.unit)">
      <ElTableColumn label="药品 / 计量单位" min-width="140"><template #default="{row}"><strong>{{row.title}}</strong><p class="inventory-meta">{{row.code}} · {{row.unit}}</p><p class="inventory-meta" v-if="compact">账面 {{q(row.balance)}} · 实物可用 {{q(row.usableBalance)}} · 当前版处方 {{q(row.prescriptionBalance)}} · 阈值 {{q(row.minimumBalance)}}</p><ElTag v-if="compact" :type="stockTone(row.stockStatus)" size="small" effect="plain">{{stockLabels[row.stockStatus as StockStatus]}}</ElTag></template></ElTableColumn>
      <ElTableColumn v-if="!compact" label="账面余额" min-width="108"><template #default="{row}">{{q(row.balance)}} {{row.unit}}</template></ElTableColumn>
      <ElTableColumn v-if="!compact" label="实物可用" min-width="106"><template #default="{row}">{{q(row.usableBalance)}} {{row.unit}}</template></ElTableColumn>
      <ElTableColumn v-if="!compact" label="当前版处方可用" min-width="140"><template #default="{row}">{{q(row.prescriptionBalance)}} {{row.unit}}</template></ElTableColumn>
      <ElTableColumn v-if="!compact" label="低库存阈值" min-width="112"><template #default="{row}">{{row.minimumBalance===null?'未设置':q(row.minimumBalance)+' '+row.unit}}</template></ElTableColumn>
      <ElTableColumn v-if="!compact" label="库存状态" min-width="125"><template #default="{row}"><ElTag :type="stockTone(row.stockStatus)" effect="plain">{{stockLabels[row.stockStatus as StockStatus]}}</ElTag><p v-if="!compact" class="inventory-meta">{{row.lotCount}} 个批次</p></template></ElTableColumn>
      <ElTableColumn label="操作" :width="compact ? 110 : 208" fixed="right"><template #default="{row}"><div class="mz-action-group"><ElButton :icon="actionIcon.view" link type="primary" @click="chooseGroup(row as InventoryGroup)">查看批次</ElButton><ElButton :icon="actionIcon.settings" link type="primary" :disabled="busy||!!pending" @click="startThreshold(row as InventoryGroup)">预警阈值</ElButton></div></template></ElTableColumn>
      <template #empty><ElEmpty :image-size="76" :description="filter||groupStatus!=='ALL'?'没有符合条件的药品和单位':'暂无已登记库存；新批号入库后将按药品及单位生成汇总'"/></template>
     </ElTable>
    </ElTabPane>
    <ElTabPane name="batches">
     <template #label><span class="mz-option-label"><HugeiconsIcon :icon="TransactionHistoryIcon" :size="16" aria-hidden="true" />批次台账</span></template>
     <div class="mz-list-toolbar inv-gap"><div class="mz-filter-field"><label for="lot-filter">搜索药品或批号</label><ElInput id="lot-filter" v-model="filter" placeholder="药品名称、编码或批号" clearable/></div><div class="mz-filter-field inv-small-filter"><label>批次状态</label><ElSelect v-model="batchFilter"><ElOption value="ALL" label="全部批次"/><ElOption value="AVAILABLE" label="当前版处方可用"/><ElOption value="EMPTY" label="零余额"/><ElOption value="UNAVAILABLE" label="有余额但当前版处方不可用"/><ElOption value="EXPIRED" label="已过期（有库存）"/><ElOption value="EXPIRING" label="临期（有库存）"/><ElOption value="UNKNOWN" label="效期未知（有库存）"/><ElOption value="CATALOG" label="目录待核对"/></ElSelect></div><span class="inventory-count">{{filteredLots.length}} 个批号</span></div>
     <div v-if="groupSelection" class="inv-selected"><ElTag closable @close="lotGroup=''">{{groupSelection.title}} · {{groupSelection.unit}}</ElTag></div>
     <ElTable :key="String(compact)" :data="paged(filteredLots)" v-loading="busy" row-key="id">
      <ElTableColumn prop="title" label="药品" min-width="140"><template #default="{row}"><strong>{{row.title}} · V{{row.revision}}</strong> <ElTag v-if="row.recallReason" type="danger" size="small">已召回</ElTag><p v-if="row.recallReason" class="inventory-meta">禁止收发和处方扣减，可查流水、盘点或退供。</p> <ElTag v-if="row.catalogStatus!=='PUBLISHED'||!row.valid" type="warning" size="small">资料待核对</ElTag><p v-if="compact" class="inventory-meta">批号 {{row.lotNo}} · {{q(row.balance)}} {{row.unit}}<br/>当前版处方{{prescriptionAvailable(row as Lot)?'可用':'不可用'}}<br/>有效期 {{row.expiresOn||'未登记'}} <ElTag v-if="lotExpiry(row as Lot,businessDay)" :type="expiryTone(lotExpiry(row as Lot,businessDay)!)" size="small">{{expiryLabels[lotExpiry(row as Lot,businessDay)!]}}</ElTag></p></template></ElTableColumn>
      <ElTableColumn v-if="!compact" prop="lotNo" label="实际批号" min-width="120"/>
      <ElTableColumn v-if="!compact" label="账面余额" min-width="110"><template #default="{row}">{{q(row.balance)}} {{row.unit}}</template></ElTableColumn>
      <ElTableColumn v-if="!compact" label="有效期" min-width="175"><template #default="{row}">{{row.expiresOn||'未登记'}} <ElTag v-if="lotExpiry(row as Lot,businessDay)" :type="expiryTone(lotExpiry(row as Lot,businessDay)!)" size="small" effect="plain">{{expiryLabels[lotExpiry(row as Lot,businessDay)!]}}</ElTag></template></ElTableColumn>
      <ElTableColumn v-if="!compact" label="当前版处方可用" width="140"><template #default="{row}"><ElTag :type="prescriptionAvailable(row as Lot)?'success':'info'" effect="plain">{{prescriptionAvailable(row as Lot)?'可用':'不可用'}}</ElTag></template></ElTableColumn>
      <ElTableColumn label="操作" :width="compact ? 110 : 182" fixed="right">
       <template #default="{row}">
        <div class="mz-action-group">
         <ElButton :icon="actionIcon.history" link type="primary" @click="inspect(row as Lot)">流水</ElButton>
         <ElDropdown :disabled="busy||!!pending||!overview" trigger="click" @command="(command:Kind|'EXPIRY')=>lotCommand(command,row as Lot)">
          <ElButton :icon="actionIcon.more" link type="primary" :disabled="busy||!!pending||!overview">更多操作</ElButton>
          <template #dropdown>
           <ElDropdownMenu>
            <ElDropdownItem command="RECEIPT" :disabled="!movementAllowed(row as Lot,'RECEIPT')"><template #icon><HugeiconsIcon :icon="PackageReceiveIcon" :size="16" aria-hidden="true" /></template>入库</ElDropdownItem>
            <ElDropdownItem command="ISSUE" :disabled="!movementAllowed(row as Lot,'ISSUE')"><template #icon><HugeiconsIcon :icon="PackageSentIcon" :size="16" aria-hidden="true" /></template>出库</ElDropdownItem>
            <ElDropdownItem command="COUNT"><template #icon><HugeiconsIcon :icon="ClipboardListIcon" :size="16" aria-hidden="true" /></template>盘点</ElDropdownItem>
            <ElDropdownItem v-if="!row.expiresOn" command="EXPIRY"><template #icon><HugeiconsIcon :icon="CalendarClockIcon" :size="16" aria-hidden="true" /></template>核实效期</ElDropdownItem>
           </ElDropdownMenu>
          </template>
         </ElDropdown>
        </div>
       </template>
      </ElTableColumn>
      <template #empty><ElEmpty :image-size="76" :description="filter||batchFilter!=='ALL'||lotGroup?'没有符合条件的批次':'暂无库存，请先发布目录药品，再登记实际入库'"><ElButton :icon="actionIcon.clear" v-if="filter||batchFilter!=='ALL'||lotGroup" @click="filter='';batchFilter='ALL';lotGroup=''">清除筛选</ElButton></ElEmpty></template>
     </ElTable>
    </ElTabPane>
    <ElTabPane name="alerts" :disabled="!overview">
     <template #label><span class="mz-option-label"><HugeiconsIcon :icon="AlertCircleIcon" :size="16" aria-hidden="true" />库存预警</span></template>
     <div class="mz-list-toolbar inv-gap"><div class="mz-filter-field"><label>搜索预警</label><ElInput v-model="filter" placeholder="药品、批号、单位" clearable/></div><div class="mz-filter-field inv-small-filter"><label>预警类型</label><ElSelect v-model="alertFilter"><ElOption value="ALL" label="全部预警"/><ElOption v-for="(label,type) in stockAlertLabels" :key="type" :value="type" :label="label"/></ElSelect></div><span class="inventory-count">{{filteredAlerts.length}} 条当前预警</span></div>
     <ElTable :data="paged(filteredAlerts)" v-loading="busy"><ElTableColumn label="预警事项" min-width="140"><template #default="{row}"><strong>{{row.title}}</strong><p class="inventory-meta">{{row.unit}}{{row.lotNo?' · '+row.lotNo:''}}</p><p v-if="compact" class="inventory-meta">余额 {{q(row.balance)}} · {{row.expiresOn||'效期未登记/不适用'}}</p><ElTag v-if="compact" :type="['EXPIRED','OUT_OF_STOCK'].includes(row.type)?'danger':'warning'" effect="plain" size="small">{{stockAlertLabels[row.type as AlertType]}}</ElTag></template></ElTableColumn><ElTableColumn v-if="!compact" label="类型" min-width="100"><template #default="{row}"><ElTag :type="['EXPIRED','OUT_OF_STOCK'].includes(row.type)?'danger':'warning'" effect="plain">{{stockAlertLabels[row.type as AlertType]}}</ElTag></template></ElTableColumn><ElTableColumn v-if="!compact" label="余额 / 阈值" min-width="135"><template #default="{row}">{{q(row.balance)}} {{row.unit}}<span v-if="row.minimumBalance!==null"> / {{q(row.minimumBalance)}}</span></template></ElTableColumn><ElTableColumn v-if="!compact" label="有效期" min-width="115"><template #default="{row}">{{row.expiresOn||'—'}}</template></ElTableColumn><ElTableColumn label="操作" width="110" fixed="right"><template #default="{row}"><ElButton :icon="row.lotId ? actionIcon.history : actionIcon.view" link type="primary" @click="chooseAlert(row as InventoryAlert)">{{row.lotId?'查看流水':'查看批次'}}</ElButton></template></ElTableColumn><template #empty><ElEmpty :image-size="76" :description="filter||alertFilter!=='ALL'?'没有符合条件的预警':'当前没有符合预警条件的库存记录'"/></template></ElTable>
    </ElTabPane>
    <ElTabPane name="statistics" :disabled="!overview">
     <template #label><span class="mz-option-label"><HugeiconsIcon :icon="Analytics01Icon" :size="16" aria-hidden="true" />库存统计</span></template>
     <div class="mz-list-toolbar inv-gap"><div class="mz-filter-field inv-small-filter"><label>统计周期</label><ElSelect v-model="days" :disabled="busy" @change="run(refreshOverview)"><ElOption :value="7" label="近7日"/><ElOption :value="14" label="近14日"/><ElOption :value="30" label="近30日"/></ElSelect></div><div class="mz-filter-field inv-small-filter"><label>计量单位</label><ElSelect v-model="trendUnit" placeholder="请选择实际单位" :disabled="!units.length"><ElOption v-for="u in units" :key="u" :value="u" :label="u"/></ElSelect></div><span class="inventory-count">{{overview?.window.from}} 至 {{overview?.window.to}}</span></div>
     <InventoryTrend :rows="trendRows" :unit="trendUnit"/>
    </ElTabPane>
   </ElTabs>
   <ElPagination v-if="currentTotal>pageSize&&tab!=='statistics'" v-model:current-page="page" :page-size="pageSize" :total="currentTotal" :pager-count="5" :small="compact" layout="total, prev, pager, next" class="inv-pagination"/>
  </ElCard>
  <MzDrawer v-model="ledgerVisible" :title="selected?selected.title+' · '+selected.lotNo+' · 库存流水':'库存流水'" size="min(900px,100vw)" :close-on-click-modal="false">
   <template v-if="selected"><div class="inventory-ledger-head"><div><span>当前账面余额</span><strong>{{q(selected.balance)}} {{selected.unit}}</strong></div><div><span>实际有效期</span><strong>{{selected.expiresOn||'未登记'}}</strong></div><div><span>库帐版本</span><strong>{{selected.rowVersion}}</strong></div></div><p class="inventory-meta">不可改写历史流水。处方扣减与处方库存更正只能通过关联的源记录查看和更正，不能独立手工冲销。</p>
    <SupplyPanel v-if="ledgerVisible" :key="selected.id" :lot="selected" :locked="busy||!!pending||!overview" @submit="submitSupply"/>
    <ElTable class="inventory-events" :data="events" row-key="id" :row-class-name="rowClass" v-loading="busy"><ElTableColumn label="时间 / 来源" min-width="170"><template #default="{row}">{{time(row.happenedAt)}}<p class="inventory-meta">{{sourceLabels[row.sourceType as keyof typeof sourceLabels]||'手工台账'}}</p><p v-if="compact" class="inventory-meta">{{labels[row.kind as Kind]||row.kind}} · 变动 {{q(row.delta,true)}} {{selected.unit}} · 余额 {{q(row.balance)}}<br/>{{row.actor}} · {{row.reason}}<ElTag v-if="row.reversed" size="small">已冲销</ElTag></p><ElButton :icon="actionIcon.view" v-if="row.prescriptionId" link type="primary" @click="inspectSource(row as Event)">来源详情 →</ElButton></template></ElTableColumn><ElTableColumn v-if="!compact" label="类型" min-width="95"><template #default="{row}">{{labels[row.kind as Kind]||row.kind}} <ElTag v-if="row.reversed" size="small" type="info">已冲销</ElTag></template></ElTableColumn><ElTableColumn v-if="!compact" label="变动" min-width="100"><template #default="{row}">{{q(row.delta,true)}} {{selected.unit}}</template></ElTableColumn><ElTableColumn v-if="!compact" label="余额" min-width="95"><template #default="{row}">{{q(row.balance)}}</template></ElTableColumn><ElTableColumn v-if="!compact" prop="actor" label="经办人" min-width="110"/><ElTableColumn v-if="!compact" prop="reason" label="原因" min-width="170"/><ElTableColumn label="操作" width="90"><template #default="{row}"><ElButton :icon="actionIcon.undo" v-if="canReverse(row as Event)" link type="danger" :disabled="busy||!!pending" @click="start('REVERSAL',selected,row as Event)">冲销</ElButton></template></ElTableColumn><template #empty><ElEmpty :image-size="70" description="暂无流水"/></template></ElTable>
    <ElButton :icon="actionIcon.older" v-if="events.length&&events.length%100===0" :disabled="busy" @click="more">加载更早流水</ElButton>
   </template>
  </MzDrawer>
  <MzDrawer v-model="sourceVisible" title="处方库存来源与更正" size="min(780px,100vw)" :close-on-click-modal="false">
   <ElAlert v-if="sourceProblem" type="error" :title="sourceProblem" :closable="false"/><ElAlert v-if="pending?.operation==='CORRECTION'&&!busy" type="warning" :closable="false" title="更正结果未确认，保留原登记编号。"><ElButton :icon="actionIcon.retry" :disabled="busy||!overview" @click="run(send)">原编号重试</ElButton></ElAlert>
   <template v-if="source"><ElAlert class="inventory-source-note" type="info" :closable="false" title="仅展示库存核算关联记录，不展示未经授权的临床处方内容。更正库存不会撤销给药事实。"/>
    <h3 class="mz-section-title inventory-subtitle"><HugeiconsIcon :icon="FileVerifiedIcon" :size="18" aria-hidden="true" />处方关联信息</h3>
    <ElDescriptions :column="1" border label-width="128px" class="mz-facts">
      <ElDescriptionsItem label="处方关联编号">{{ source.prescriptionId }}</ElDescriptionsItem>
      <ElDescriptionsItem label="原执行记录编号">{{ source.executionEventId }}</ElDescriptionsItem>
      <ElDescriptionsItem label="当前库存来源">{{ source.latestSourceId || '历史未追踪' }}</ElDescriptionsItem>
      <ElDescriptionsItem label="登记方式">{{ sourceModeLabels[source.mode] || source.mode }}</ElDescriptionsItem>
    </ElDescriptions>
    <h3 class="mz-section-title inventory-subtitle"><HugeiconsIcon :icon="PackageCheckIcon" :size="18" aria-hidden="true" />当前有效库存消耗</h3>
    <ElTable :data="source.consumptions" row-key="stockEventId"><ElTableColumn label="药品 / 批号" min-width="140"><template #default="{row}">{{row.title||row.medicineRevisionId.slice(0,8)}}<p class="inventory-meta">批号 {{row.lotNo}}<span v-if="compact"> · {{q(row.quantity)}} {{row.unit}}</span></p></template></ElTableColumn><ElTableColumn v-if="!compact" label="实际数量" min-width="110"><template #default="{row}">{{q(row.quantity)}} {{row.unit}}</template></ElTableColumn><ElTableColumn label="来源" min-width="140"><template #default="{row}"><ElButton :icon="actionIcon.history" link type="primary" class="event-link" @click="locateSourceLot(row.stockLotId,row.stockEventId)">查看流水 {{row.stockEventId.slice(0,8)}}</ElButton></template></ElTableColumn><template #empty><ElEmpty :image-size="70" description="历史没有可核对的库存消耗，请勿由旧批号推断数量"/></template></ElTable>
    <h3 class="mz-section-title inventory-subtitle"><HugeiconsIcon :icon="TransactionHistoryIcon" :size="18" aria-hidden="true" />库存来源记录</h3>
    <div v-for="a in source.actions" :key="a.id" class="source-action">
      <strong>{{a.kind === 'CORRECTION' ? '库存更正' : '执行库存登记'}}</strong>
      <span>{{time(a.createdAt)}} · {{a.id.slice(0,8)}}</span>
      <p>{{a.reason || '未登记原因'}}</p>
    </div>
    <div v-if="!correcting&&sourceCorrectable(source)" class="mz-action-group inv-gap"><ElButton :icon="actionIcon.edit" type="primary" :disabled="busy||!!pending" @click="startCorrection">更正库存关联</ElButton></div>
    <div v-if="correcting" class="inv-gap"><ElAlert type="warning" :closable="false" title="按实际库存事实核对。以下可用上限已包含本次将关联冲销的原有效消耗；原执行和历史库存流水均保留。"/>
      <PrescriptionStockAllocation :lines="sourceLines" :options="correctionOptions" correction v-model:rows="correctionRows" :legacy-mode="false" legacy-reason="" :loading="busy" :error="sourceProblem" :disabled="busy||!!pending" @refresh="run(refreshCorrection)"/>
      <ElForm label-position="top"><ElFormItem required label="库存更正原因"><ElInput v-model="correctionReason" type="textarea" maxlength="240" show-word-limit :disabled="busy||!!pending"/></ElFormItem></ElForm><div class="mz-action-group"><ElButton :icon="actionIcon.cancel" :disabled="busy||!!pending" @click="correcting=false">取消</ElButton><ElButton :icon="actionIcon.check" type="primary" :loading="busy" :disabled="!!pending" @click="submitCorrection">确认库存更正</ElButton></div>
    </div>
   </template><ElEmpty v-else-if="!busy&&!sourceProblem" :image-size="70" description="暂无可访问的库存来源记录"/>
  </MzDrawer>
  <MzDialog v-model="expiryDialog" title="核实药品有效期" width="min(480px,94vw)" :close-on-click-modal="false" :show-close="!busy"><ElAlert v-if="problem" type="error" :title="problem" :closable="false"/><ElAlert v-if="pending&&!busy" type="warning" :closable="false" title="提交结果未确认，请使用原编号重试。"><ElButton :icon="actionIcon.retry" :disabled="busy||!overview" @click="run(send)">原编号重试</ElButton></ElAlert><p class="inventory-meta">{{expiryLot?.title}} · 批号 {{expiryLot?.lotNo}} · {{q(expiryLot?.balance)}} {{expiryLot?.unit}}</p><ElAlert type="warning" :closable="false" title="仅限原效期未登记批次。请根据实际包装或经核实的凭据填写，不推测有效期；登记后不能再次修改。"/><ElForm label-position="top"><ElFormItem required label="实际有效期"><ElDatePicker v-model="expiryDate" type="date" value-format="YYYY-MM-DD" :disabled="busy||!!pending"/></ElFormItem><ElFormItem required label="核实依据"><ElInput v-model="expiryReason" type="textarea" maxlength="240" show-word-limit :disabled="busy||!!pending"/></ElFormItem></ElForm><template #footer><div class="mz-form-actions"><ElButton :icon="actionIcon.cancel" :disabled="busy" @click="expiryDialog=false">取消</ElButton><ElButton :icon="actionIcon.check" type="primary" :loading="busy" :disabled="!!pending" @click="submitExpiry">确认核实效期</ElButton></div></template></MzDialog>
  <MzDialog v-model="thresholdDialog" title="设置低库存预警阈值" width="min(470px,94vw)" :close-on-click-modal="false" :show-close="!busy">
   <ElAlert v-if="problem" type="error" :title="problem" :closable="false"/><ElAlert v-if="pending&&!busy" type="warning" :closable="false" title="提交结果未确认，请使用原编号重试。"><ElButton :icon="actionIcon.retry" :disabled="busy||!overview" @click="run(send)">原编号重试</ElButton></ElAlert>
   <ElForm label-position="top" :disabled="busy||!!pending" @submit.prevent="submitThreshold">
    <div v-if="thresholdGroup" class="mz-detail-note inventory-summary">
      <strong>{{ thresholdGroup.title }} · {{ thresholdGroup.unit }}</strong>
      <span>实物可用 {{ q(thresholdGroup.usableBalance) }} {{ thresholdGroup.unit }}</span>
    </div>
    <template v-else>
     <ElFormItem label="药品目录" required>
      <ElSelect v-model="thresholdMedicine" filterable placeholder="选择尚未入库的药品">
       <ElOption v-for="medicine in medicines" :key="medicine.entryId" :value="medicine.entryId" :label="medicine.title+' · '+medicine.code"/>
      </ElSelect>
     </ElFormItem>
     <ElFormItem label="库存计量单位" required><ElInput v-model="thresholdUnit" maxlength="24" placeholder="与实际入库一致，如瓶、盒、mL"/></ElFormItem>
    </template>
    <ElCheckbox v-if="thresholdGroup" v-model="thresholdEnabled" :disabled="busy||!!pending">启用低库存阈值</ElCheckbox><ElFormItem v-if="thresholdEnabled" required label="最低可用数量"><ElInput v-model="thresholdValue" inputmode="decimal" maxlength="16" :disabled="busy||!!pending" placeholder="非负数，最多三位小数"><template #append>{{thresholdGroup?.unit || thresholdUnit.trim() || '单位'}}</template></ElInput></ElFormItem></ElForm><p class="inventory-meta">可用库存为0始终提示缺货；可用库存大于0且不高于阈值时提示低库存。取消启用只关闭低库存阈值，不关闭缺货和效期预警。</p>
   <template #footer><div class="mz-form-actions"><ElButton :icon="actionIcon.cancel" :disabled="busy" @click="thresholdDialog=false">取消</ElButton><ElButton :icon="actionIcon.save" type="primary" :loading="busy" :disabled="!!pending" @click="submitThreshold">保存阈值</ElButton></div></template>
  </MzDialog>
  <MzDialog v-model="dialog" :title="labels[kind]" width="min(520px,94vw)" :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy">
   <ElAlert v-if="problem" :title="problem" type="error" :closable="false"/><ElAlert v-if="pending&&!busy" type="warning" :closable="false" title="提交结果未确认，请使用原编号重试。"><ElButton :icon="actionIcon.retry" :disabled="busy||!overview" @click="run(send)">原编号重试</ElButton></ElAlert>
   <ElForm label-position="top">
    <template v-if="kind==='NEW'"><ElFormItem required label="目录药品"><ElSelect v-model="medicineId" filterable placeholder="选择已发布的药品" :disabled="!!pending" style="width:100%"><ElOption v-for="m in medicines" :key="m.id" :value="m.id" :label="m.title+' · '+m.code+' · V'+m.revision"/></ElSelect></ElFormItem><ElFormItem required label="实际包装批号"><ElInput v-model="lotNo" maxlength="80" :disabled="!!pending"/></ElFormItem><ElFormItem required label="库存计量单位（如瓶、盒、mL，建档后不可变）"><ElInput v-model="unit" maxlength="24" :disabled="!!pending"/></ElFormItem><ElFormItem label="有效期（可选；不登记将不可用于处方扣减）"><ElDatePicker v-model="expiresOn" type="date" value-format="YYYY-MM-DD" :disabled="!!pending"/></ElFormItem></template>
    <div v-else class="mz-detail-note inventory-summary">
      <strong>{{ selected?.title }} · {{ selected?.lotNo }}</strong>
      <span>当前库存 {{ q(selected?.balance) }} {{ selected?.unit }}</span>
    </div>
    <ElAlert v-if="kind==='REVERSAL'" title="仅允许冲销本批号最后一笔未冲销手工流水，历史不会删除。" type="warning" :closable="false"/>
    <ElFormItem v-else required :label="kind==='COUNT'?'实际盘点数量':'变动数量'"><ElInput v-model="amount" inputmode="decimal" placeholder="最多三位小数" :disabled="!!pending"><template v-if="kind!=='NEW'&&selected" #append>{{selected.unit}}</template></ElInput></ElFormItem>
    <ElFormItem required label="操作原因"><ElInput v-model="reason" type="textarea" maxlength="240" show-word-limit :disabled="!!pending"/></ElFormItem>
   </ElForm><template #footer><div class="mz-form-actions"><ElButton :icon="actionIcon.cancel" size="large" :disabled="busy" @click="dialog=false">关闭</ElButton><ElButton :icon="actionIcon.check" size="large" type="primary" :loading="busy" :disabled="!!pending" @click="submit">确认登记</ElButton></div></template>
  </MzDialog>
 </section>
</template>
<style scoped>
.inventory-source-note :deep(.el-alert__title){color:var(--mz-text)}
.inventory-panel .mz-list-toolbar { justify-content: flex-start; }
.event-link { max-width: 100%; white-space: normal; text-align: start; line-height: 1.6; }
.inventory-count { margin-left: auto; }
.inv-gap { margin-top: var(--mz-block-gap); }
.inventory-count, .inventory-meta { color: var(--mz-muted); font-size: 14px; line-height: 1.6; }
.inventory-meta { margin: 4px 0 0; overflow-wrap: anywhere; }
.inventory-summary {
  display: flex;
  justify-content: space-between;
  gap: 4px var(--mz-action-gap);
  flex-wrap: wrap;
  margin-bottom: var(--mz-block-gap);
}
.inventory-summary strong { color: var(--mz-heading); font-weight: 600; }
.inventory-summary + .el-checkbox { margin-bottom: var(--mz-action-gap); }
.inventory-panel .mz-filter-field { width: min(280px, 100%); }
.inventory-panel .inv-small-filter { width: min(190px, 100%); }
.inventory-subtitle { margin: var(--mz-block-gap) 0 var(--mz-action-gap); }
.inventory-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--mz-block-gap);
}
.inventory-metric { overflow-wrap: anywhere; }
.metric-label {
  display: flex;
  align-items: center;
  gap: var(--mz-action-gap);
  font-size: 14px;
  color: var(--mz-heading);
  font-weight: 600;
}
.metric-label svg { color: var(--mz-primary); flex: none; }
.inventory-metric strong {
  display: block;
  font-size: var(--mz-number-size);
  font-weight: 650;
  line-height: 1.6;
  color: var(--mz-primary);
  font-variant-numeric: tabular-nums;
  margin: 4px 0;
}
.inventory-metric small { font-size: 14px; font-weight: 400; color: var(--mz-muted); }
.inventory-metric p { margin: 4px 0 0; font-size: 14px; color: var(--mz-text); line-height: 1.6; }
.inventory-metric p span { display: inline-block; }
.inventory-metric .danger { color: var(--mz-danger); }
.inventory-metric .warning { color: var(--mz-attention); }
.inventory-intro {
  display: flex;
  gap: var(--mz-action-gap);
  flex-wrap: wrap;
  padding-bottom: var(--mz-block-gap);
  font-size: 14px;
  line-height: 1.6;
  color: var(--mz-text);
}
.inventory-intro strong { color: var(--mz-heading); font-weight: 600; flex: none; }
.inventory-intro span { flex: 1; }
.inv-selected { margin: 8px 0; }
.inv-pagination { margin-top: var(--mz-block-gap); justify-content: flex-end; flex-wrap: wrap; }
.inventory-ledger-head {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--mz-block-gap);
  padding: var(--mz-card-padding);
  background: var(--mz-page);
  border-radius: var(--mz-card-radius);
  margin-bottom: var(--mz-action-gap);
}
.inventory-ledger-head > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.inventory-ledger-head span { font-size: 14px; color: var(--mz-muted); }
.inventory-ledger-head strong { font-size: 18px; font-weight: 600; color: var(--mz-heading); overflow-wrap: anywhere; }
.inventory-events :deep(.inventory-event-highlight > td.el-table__cell) { background: var(--mz-row-selected); }
.source-action {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 6px var(--mz-action-gap);
  padding: var(--mz-block-gap) 0;
  border-bottom: 1px solid var(--mz-row-line);
  font-size: 14px;
  color: var(--mz-muted);
}
.source-action strong { color: var(--mz-heading); font-weight: 600; }
.source-action p { grid-column: 1/-1; margin: 0; color: var(--mz-text); overflow-wrap: anywhere; }
@media (max-width: 1000px) {
  .inventory-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 760px) {
  .inventory-metric .el-button { min-height: 44px; }
  .inventory-summary { flex-direction: column; }
  .inventory-events .el-button { min-height: 44px; }
  .inventory-panel .mz-filter-field, .inventory-panel .inv-small-filter { width: 100%; }
  .inventory-ledger-head { grid-template-columns: 1fr 1fr; }
  .source-action { grid-template-columns: minmax(0, 1fr); }
  .inventory-intro span { flex-basis: 100%; }
  .inv-pagination { justify-content: center; }
}
</style>
