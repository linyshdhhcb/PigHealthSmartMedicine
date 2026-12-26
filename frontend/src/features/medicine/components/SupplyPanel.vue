<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { DeliveryTruck01Icon, TransactionHistoryIcon } from '@hugeicons/core-free-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ref, watch } from 'vue'
import { ElAlert, ElButton, ElInput, ElForm, ElFormItem, ElTable, ElTableColumn } from 'element-plus'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { useCompactTable } from '@/shared/utils/useCompactTable'
import { useSession } from '@/stores/session'
import type { InventoryLot } from '../inventory-model'

type Receipt = { receiptId:string; version:number; supplier:string|null; reference:string|null; received:number; returned:number }
const props = defineProps<{lot:InventoryLot; locked:boolean}>()
const emit = defineEmits<{submit:[body:object]}>()
const session = useSession()
const compact = useCompactTable(480)
const receipts = ref<Receipt[]>([])
const failed = ref(false)
const receipt = ref<Receipt>()
const supplier = ref(''), reference = ref(''), quantity = ref(''), reason = ref('')
const action = ref<'PURCHASE'|'RETURN'|'RECALL'>()
function start(kind:typeof action.value, row?:Receipt) {
  action.value = kind
  receipt.value = row
  supplier.value = reference.value = quantity.value = reason.value = ''
}
watch(()=>props.lot, async (lot, _, cleanup)=>{
  let active = true
  cleanup(()=>{active=false})
  start(undefined)
  failed.value = false
  receipts.value = []
  try {
    const data = await session.api<Receipt[]>(session.base+'/medicine-stock/lots/'+lot.id+'/supply')
    if(active) receipts.value = data
  } catch { if(active) failed.value = true }
},{ immediate:true })
async function submit(){
  const lot = props.lot, kind = action.value
  if(!kind || props.locked) return
  if(kind==='RECALL'){
    const ok = await MzMessageBox.confirm('召回批号 '+lot.lotNo+' 后将禁止收发和处方扣减，保留退供。此操作不可撤销。','确认召回',{type:'warning',confirmButtonText:'确认召回'}).then(()=>true,()=>false)
    if(!ok || lot!==props.lot || props.locked || action.value!==kind) return
  }
  emit('submit',{action:kind, reason:reason.value.trim(), receiptId:receipt.value?.receiptId,
    ...(kind==='PURCHASE'?{supplier:supplier.value.trim(),reference:reference.value.trim()}:kind==='RETURN'?{quantity:quantity.value.trim()}:{})})
}
</script>
<template>
  <section class="mz-detail-block supply-panel">
    <div class="supply-heading">
      <h3 class="mz-section-title"><HugeiconsIcon :icon="DeliveryTruck01Icon" :size="18" aria-hidden="true" />采购与退供</h3>
      <ElButton :icon="actionIcon.recall" v-if="!lot.recallReason" type="danger" plain :disabled="locked" @click="start('RECALL')">召回批号</ElButton>
    </div>
    <ElAlert v-if="lot.recallReason" type="error" :closable="false" :title="'已召回 · '+lot.recallReason"/>
    <ElAlert v-if="failed" type="warning" title="采购记录读取失败，请重新打开流水" :closable="false"/>
    <ElTable v-else :data="receipts" empty-text="暂无有效入库流水">
      <ElTableColumn :label="compact ? '入库与采购' : '入库 / 已退'" min-width="128">
        <template #default="{row}">
          <div>#{{row.version}} · {{row.received}} {{lot.unit}}</div>
          <span class="supply-meta">已退 {{row.returned}} {{lot.unit}}</span>
          <template v-if="compact">
            <div>{{ row.supplier || '待关联' }}</div>
            <span v-if="row.reference" class="supply-meta">{{ row.reference }}</span>
          </template>
        </template>
      </ElTableColumn>
      <ElTableColumn v-if="!compact" label="供应商 / 单号" min-width="120">
        <template #default="{row}">
          <div>{{ row.supplier || '待关联' }}</div>
          <span v-if="row.reference" class="supply-meta">{{ row.reference }}</span>
        </template>
      </ElTableColumn>
      <ElTableColumn label="操作" width="110"><template #default="{row}">
        <ElButton :icon="row.supplier ? actionIcon.returnFile : actionIcon.link" link type="primary" :disabled="locked || row.returned>=row.received" @click="start(row.supplier?'RETURN':'PURCHASE',row as Receipt)">{{row.supplier?'退供':'关联采购'}}</ElButton>
      </template></ElTableColumn>
    </ElTable>
    <ElForm v-if="action" class="supply-form" label-position="top" :disabled="locked" @submit.prevent="submit">
      <p v-if="receipt" class="mz-detail-note">入库 #{{receipt.version}} · {{receipt.supplier || '仅补充采购信息，不重复入账'}}</p>
      <template v-if="action==='PURCHASE'">
        <ElFormItem label="供应商" required><ElInput v-model="supplier" maxlength="100"/></ElFormItem>
        <ElFormItem label="采购单号" required><ElInput v-model="reference" maxlength="80"/></ElFormItem>
      </template>
      <ElFormItem v-if="action==='RETURN'" :label="'退供数量（'+lot.unit+'）'" required><ElInput v-model="quantity" inputmode="decimal"/></ElFormItem>
      <ElFormItem label="原因" required><ElInput v-model="reason" maxlength="230"/></ElFormItem>
      <div class="mz-form-actions">
        <ElButton :icon="actionIcon.cancel" @click="start(undefined)">取消</ElButton>
        <ElButton :icon="action === 'RECALL' ? actionIcon.recall : actionIcon.save" type="primary" native-type="submit" :disabled="!reason.trim() || (action==='PURCHASE' && (!supplier.trim() || !reference.trim())) || (action==='RETURN' && !(Number(quantity)>0))">{{action==='RECALL'?'核对召回':action==='RETURN'?'登记退供':'保存采购'}}</ElButton>
      </div>
    </ElForm>
    <h3 class="mz-section-title"><HugeiconsIcon :icon="TransactionHistoryIcon" :size="18" aria-hidden="true" />库存流水</h3>
  </section>
</template>
<style scoped>
.supply-panel { margin: var(--mz-block-gap) 0; }
.supply-heading { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: var(--mz-action-gap); }
.supply-meta { color: var(--mz-muted); font-size: 14px; overflow-wrap: anywhere; }
.supply-panel > h3 { margin-top: 8px; }
.supply-form .mz-detail-note { margin-bottom: var(--mz-block-gap); }
.supply-form .mz-form-actions { padding-top: 0; }
</style>
