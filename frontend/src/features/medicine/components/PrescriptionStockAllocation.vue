<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { Medicine01Icon, PackageCheckIcon } from '@hugeicons/core-free-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { computed } from 'vue'
import { ElAlert, ElButton, ElFormItem, ElInput, ElOption, ElRadio, ElRadioGroup, ElSelect, ElTag } from 'element-plus'
import { formatStockAmount, type StockOption, type StockOptions } from '../../../../../shared/medicine-stock'
type RxLine={medicineRevisionId:string;title:string;revision:number}
type DisplayStockOption=StockOption&{ledgerBalance?:number|string}
type AllocationRow={key:string;medicineRevisionId:string;stockLotId:string;quantity:string}
const props=defineProps<{
  lines:RxLine[];options:StockOptions|null;rows:AllocationRow[];legacyMode:boolean;legacyReason:string
  loading:boolean;error:string;disabled:boolean;correction?:boolean
}>()
const emit=defineEmits<{ 'update:rows':[rows:AllocationRow[]];'update:legacyMode':[value:boolean];'update:legacyReason':[value:string];refresh:[] }>()
const optionMap=computed(()=>new Map((props.options?.lots??[]).map(l=>[l.id,l as DisplayStockOption])))
function available(line:RxLine){return (props.options?.lots??[]).filter(l=>l.medicineRevisionId===line.medicineRevisionId)}
function entries(id:string){return props.rows.filter(r=>r.medicineRevisionId===id)}
function set(row:AllocationRow,key:'stockLotId'|'quantity',value:string){
  emit('update:rows',props.rows.map(r=>r.key===row.key?{...r,[key]:value,...(key==='stockLotId'?{quantity:''}:{})}:r))
}
function add(id:string){if(props.rows.length>=100)return;emit('update:rows',[...props.rows,{key:crypto.randomUUID(),medicineRevisionId:id,stockLotId:'',quantity:''}])}
function remove(key:string){emit('update:rows',props.rows.filter(r=>r.key!==key))}
function duplicate(id:string,key:string){return props.rows.some(r=>r.key!==key&&r.stockLotId===id)}
function expiry(lot:StockOption|undefined){
  if(!lot)return ''
  if(!lot.expiresOn)return '效期未登记'
  const label=({EXPIRED:'已过期',EXPIRING:'临期',EXPIRING_SOON:'临期',TODAY:'今日到期',VALID:'有效期内',NORMAL:'有效期内',UNKNOWN:'效期未知',UNKNOWN_EXPIRY:'效期未知'} as Record<string,string>)[lot.expiryStatus]??'请核对效期'
  return lot.expiresOn+' · '+label
}
function optionLabel(lot:StockOption){return lot.lotNo+(props.correction?' · 更正可用上限 ':' · 可用 ')+formatStockAmount(lot.balance)+' '+lot.unit+' · '+expiry(lot)}
</script>
<template>
  <section class="rx-stock">
    <div class="rx-stock-heading">
      <div>
        <h3 class="mz-section-title">
          <HugeiconsIcon :icon="PackageCheckIcon" :size="18" aria-hidden="true" />
          {{ correction ? '核对库存更正后的实际批次' : '实际药品与库存扣减' }}
        </h3>
        <p>{{correction?"仅更正库存核算，原临床执行事实不变。请核对真实包装及实际用量。":"请选择现场实际使用的批号，逐项登记实际数量。系统不推算处方剂量、不做单位换算。"}}</p>
      </div>
      <ElButton :icon="actionIcon.refresh" :loading="loading" :disabled="disabled" @click="emit('refresh')">刷新可用库存</ElButton>
    </div>
    <ElAlert v-if="error" type="error" :closable="false" :title="error"/>
    <ElAlert v-else-if="loading || !options" type="info" :closable="false" title="正在获取与当前处方及执行人授权匹配的库存批次。"/>
    <template v-if="options">
      <div v-if="options.legacyUntrackedAllowed && !options.inventoryRequired" class="rx-legacy">
        <ElAlert type="warning" :closable="false" title="该处方属于历史未执行记录，可优先关联实际库存；仅当确实无法核对库存台账时，才可明确记录未追踪原因。"/>
        <ElRadioGroup :model-value="legacyMode?'untracked':'tracked'" :disabled="disabled" @change="v=>emit('update:legacyMode',v==='untracked')">
          <ElRadio value="tracked">关联库存并扣减</ElRadio><ElRadio value="untracked">历史未追踪执行</ElRadio>
        </ElRadioGroup>
        <ElFormItem v-if="legacyMode" required label="未关联库存的实际原因">
          <ElInput :model-value="legacyReason" :disabled="disabled" type="textarea" maxlength="240" show-word-limit placeholder="说明为何无法按实际库存登记，本次不会扣减库存" @update:model-value="v=>emit('update:legacyReason',v)"/>
        </ElFormItem>
      </div>
      <template v-if="!legacyMode">
        <article v-for="line in lines" :key="line.medicineRevisionId" class="rx-stock-line">
          <div class="rx-line-heading">
            <h4 class="mz-section-title">
              <HugeiconsIcon :icon="Medicine01Icon" :size="18" aria-hidden="true" />
              {{ line.title }} · V{{ line.revision }}
            </h4>
            <ElTag :type="available(line).some(l=>l.usable)?'success':'warning'" effect="plain" size="small">{{available(line).filter(l=>l.usable).length}} 个可用批次</ElTag>
          </div>
          <ElAlert v-if="!available(line).some(l=>l.usable)" type="warning" :closable="false" title="暂无可执行的库存批次。请按实际情况报告受阻，或联系管理者核对库存。"/>
          <TransitionGroup name="mz-entry">
          <div v-for="row in entries(line.medicineRevisionId)" :key="row.key" class="rx-allocation">
            <div class="rx-allocation-controls">
              <ElFormItem label="实际库存批次" required>
                <ElSelect :model-value="row.stockLotId" popper-class="rx-stock-popper" filterable clearable :disabled="disabled||loading" placeholder="请选择实际包装批号" style="width:100%" @update:model-value="v=>set(row,'stockLotId',v||'')">
                  <ElOption v-for="lot in available(line)" :key="lot.id" :value="lot.id" :disabled="!lot.usable||duplicate(lot.id,row.key)" :label="optionLabel(lot)">
                    <div class="rx-option"><strong>{{lot.lotNo}}</strong><span>{{formatStockAmount(lot.balance)}} {{lot.unit}} · {{expiry(lot)}}{{lot.usable?'':' · 不可执行'}}</span></div>
                  </ElOption>
                </ElSelect>
              </ElFormItem>
              <ElFormItem required label="实际使用数量">
                <ElInput :model-value="row.quantity" :disabled="disabled||!row.stockLotId||loading" inputmode="decimal" maxlength="16" placeholder="实际数量" @update:model-value="v=>set(row,'quantity',v)">
                  <template #append>{{optionMap.get(row.stockLotId)?.unit||'单位'}}</template>
                </ElInput>
              </ElFormItem>
              <ElButton :icon="actionIcon.remove" v-if="entries(line.medicineRevisionId).length>1" link type="danger" :disabled="disabled" @click="remove(row.key)">移除</ElButton>
            </div>
            <p v-if="optionMap.get(row.stockLotId)" class="rx-stock-meta">{{correction?"更正后可用上限":"当前账面可用"}} {{formatStockAmount(optionMap.get(row.stockLotId)!.balance)}} {{optionMap.get(row.stockLotId)!.unit}} · {{expiry(optionMap.get(row.stockLotId))}}<span v-if="correction&&optionMap.get(row.stockLotId)?.ledgerBalance!==undefined"> · 当前账面 {{formatStockAmount(optionMap.get(row.stockLotId)!.ledgerBalance!)}} {{optionMap.get(row.stockLotId)!.unit}}</span></p>
            <p v-else-if="row.stockLotId" class="rx-stock-meta rx-warning">该批次已不在当前授权可选范围内，请重新选择。</p>
          </div>
          <ElButton :icon="actionIcon.add" key="add" link type="primary" :disabled="disabled||loading||rows.length>=100||!available(line).some(l=>l.usable&&!rows.some(r=>r.stockLotId===l.id))" @click="add(line.medicineRevisionId)">添加另一实际批次</ElButton>
          </TransitionGroup>
          <ElButton :icon="actionIcon.add" v-if="!entries(line.medicineRevisionId).length" link type="primary" :disabled="disabled||loading" @click="add(line.medicineRevisionId)">添加用量</ElButton>
        </article>
        <p class="rx-stock-meta">实际用量支持最多三位小数；提交时服务端重新校验数量、单位、效期和库存版本，并与执行记录一并登记，扣减失败不完成处方。</p>
      </template>
    </template>
  </section>
</template>
<style scoped>
.rx-stock {
  margin: var(--mz-block-gap) 0;
  border: 1px solid var(--mz-card-line);
  border-radius: var(--mz-card-radius);
  padding: var(--mz-card-padding);
  min-width: 0;
}
.rx-stock-heading, .rx-line-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--mz-action-gap);
  margin-bottom: var(--mz-action-gap);
}
.rx-stock-heading { align-items: flex-start; }
.rx-stock-heading > div { flex: 1; min-width: 220px; }
.rx-stock p {
  margin: 8px 0;
  color: var(--mz-text);
  font-size: 14px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.rx-stock-line {
  padding: var(--mz-block-gap) 0;
  border-top: 1px solid var(--mz-row-line);
  margin-top: var(--mz-action-gap);
}
.rx-allocation { padding: 8px 0; }
.rx-allocation-controls {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(0, 1fr) auto;
  gap: var(--mz-action-gap);
  align-items: end;
}
.rx-allocation-controls .el-form-item { margin-bottom: 0; min-width: 0; }
.rx-stock .rx-stock-meta { color: var(--mz-muted); }
.rx-stock .rx-warning { color: var(--mz-attention); }
:global(.rx-stock-popper .el-select-dropdown__item) { height: auto; min-height: 44px; line-height: 1.6; }
.rx-option { display: flex; flex-direction: column; line-height: 1.6; padding: 6px 0; }
.rx-option strong { font-weight: 600; }
.rx-option span { font-size: 14px; color: var(--mz-muted); }
.rx-legacy { margin: var(--mz-block-gap) 0; }
.rx-legacy .el-radio-group { margin: 8px 0; }
@media (max-width: 540px) {
  .rx-allocation-controls { grid-template-columns: minmax(0, 1fr); }
  .rx-allocation-controls > .el-button { justify-self: start; }
  .rx-stock-heading > div { min-width: 0; flex-basis: 100%; }
  .rx-stock-heading .el-button { min-height: 44px; }
}
</style>
