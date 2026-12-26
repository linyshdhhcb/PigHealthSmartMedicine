<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { StethoscopeIcon } from '@hugeicons/core-free-icons'
import {computed,onMounted,onUnmounted,ref,watch} from 'vue'
import {ElAlert,ElButton,ElDivider,ElForm,ElFormItem,ElInput,ElOption,ElSelect,ElTag,ElTable,ElTableColumn,ElPagination} from 'element-plus'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import {useSession} from '@/stores/session'
import {ApiFailure} from '@/api/errors'
import {err,time} from '@/shared/utils/format'
const props=defineProps<{caseId:string;roundId:string;confirmationId:string|null;readOnly:boolean}>()
type Option={id:string;title:string;category:string;code:string;revision:number}
type History={id:string;roundId:string;roundNo:number;revision:number;classification:string;catalogRevisionId:string|null;title:string|null;category:string|null;confirmationNoteId:string|null;reason:string;createdAt:string}
type View={roundId:string;confirmationNoteId:string|null;options:Option[];history:History[]}
type Input={roundId:string;expectedRevision:number;classification:string;catalogRevisionId:string|null;confirmationNoteId:string|null;reason:string}
const s=useSession(),view=ref<View>(),busy=ref(false),error=ref(''),opened=ref(false),page=ref(1)
const classification=ref('SUSPECTED'),catalog=ref(''),reason=ref(''),pending=ref<{key:ReturnType<typeof crypto.randomUUID>;input:Input}>()
let generation=0
const path=computed(()=>s.base+'/cases/'+props.caseId+'/disease-assessments')
const latest=computed(()=>view.value?.history.find(h=>h.roundId===view.value?.roundId))
const historyRows=computed(()=>view.value?.history.slice((page.value-1)*5,page.value*5)||[])
const stale=computed(()=>latest.value?.classification==='CONFIRMED'&&latest.value.confirmationNoteId!==view.value?.confirmationNoteId)
const text:Record<string,string>={SUSPECTED:'疑似',CONFIRMED:'专业确认',WITHDRAWN:'已撤回'}
const withdrawable=computed(()=>!!latest.value&&latest.value.classification!=='WITHDRAWN')
const canSave=computed(()=>!!view.value&&!busy.value&&(pending.value||(
  reason.value.trim().length>0&&(classification.value==='WITHDRAWN'?withdrawable.value:
    !!catalog.value&&(classification.value!=='CONFIRMED'||!!view.value?.confirmationNoteId)))))
async function load() {
  const g=++generation;busy.value=true;error.value='';view.value=undefined
  try {const value=await s.api<View>(path.value);if(g===generation)view.value=value}
  catch(e){if(g===generation)error.value=err(e)}
  finally{if(g===generation)busy.value=false}
}
function edit() {
  classification.value=latest.value?.classification==='CONFIRMED'&&view.value?.confirmationNoteId?'CONFIRMED':'SUSPECTED'
  catalog.value=view.value?.options.some(o=>o.id===latest.value?.catalogRevisionId)?latest.value?.catalogRevisionId||'':''
  reason.value='';pending.value=undefined;error.value='';opened.value=true
}
function close(done:()=>void){if(!busy.value&&!pending.value)done()}
async function submit() {
  if(!canSave.value||!view.value)return
  const g=generation, target=path.value
  const command=pending.value||{key:crypto.randomUUID(),input:{
    roundId:view.value.roundId,expectedRevision:latest.value?.revision||0,classification:classification.value,
    catalogRevisionId:classification.value==='WITHDRAWN'?null:catalog.value,
    confirmationNoteId:classification.value==='CONFIRMED'?view.value.confirmationNoteId:null,reason:reason.value.trim()
  }}
  pending.value=command;busy.value=true;error.value=''
  try {
    await s.api(target,'POST',command.input,undefined,command.key)
    if(g!==generation)return
    pending.value=undefined;opened.value=false;await load()
  } catch(e){
    if(g!==generation)return
    if(e instanceof ApiFailure&&e.status<500){
      pending.value=undefined;opened.value=false;await load()
      error.value='登记未完成，请重新核对当前分类与专业确认。'+err(e)
    }else error.value='尚未确认服务器结果，请用原编号重试，避免重复登记。'+err(e)
  }finally{if(g===generation)busy.value=false}
}
onMounted(load)
watch(()=>props.confirmationId,()=>{if(!pending.value&&!opened.value)void load()})
onUnmounted(()=>{generation++})
</script>
<template>
  <div class="case-disease" aria-label="主要疾病分类">
    <ElDivider/>
    <div class="head mz-action-group">
      <div>
        <h3 class="mz-section-title"><HugeiconsIcon :icon="StethoscopeIcon" :size="18" aria-hidden="true" />主要疾病分类 · 本轮</h3>
        <p>登记用于健康统计，不替代当前病例的专业确认与诊疗流程。</p>
      </div>
      <ElButton :icon="actionIcon.edit" v-if="view&&!readOnly" :disabled="busy" @click="edit">登记 / 更正分类</ElButton>
      <ElButton :icon="actionIcon.settings" v-else-if="!view" :loading="busy" @click="load">加载分类</ElButton>
    </div>
    <ElAlert v-if="error&&!opened" :title="error" type="error" :closable="false"/>
    <template v-if="view">
      <div class="current mz-action-group">
        <ElTag :type="stale?'warning':latest?.classification==='CONFIRMED'?'success':latest?.classification==='SUSPECTED'?'warning':'info'">
          {{stale?'确认依据已变更':latest?text[latest.classification]:'未登记'}}</ElTag>
        <strong v-if="latest?.title">{{latest.title}} · {{latest.category}}</strong>
        <span v-else>未形成有效主要疾病登记</span>
      </div>
      <ElAlert v-if="stale" title="新的专业确认记录已产生，请责任兽医重新核对主要疾病分类。" type="warning" :closable="false"/>
      <p v-if="!view.options.length">当前没有可用的已发布疾病目录；请先完成目录审核发布，不会根据备注或模型输出自动推断疾病。</p>
      <ElTable v-if="historyRows.length" :data="historyRows" class="disease-history" aria-label="分类历史">
        <ElTableColumn prop="roundNo" label="轮次" width="68"/>
        <ElTableColumn prop="revision" label="版本" width="68"/>
        <ElTableColumn label="分类" min-width="155"><template #default="{row}">{{text[row.classification]}} · {{row.title||'—'}}</template></ElTableColumn>
        <ElTableColumn prop="reason" label="登记 / 更正原因" min-width="145"/>
        <ElTableColumn label="登记时间" min-width="155"><template #default="{row}">{{time(row.createdAt)}}</template></ElTableColumn>
      </ElTable>
      <ElPagination v-model:current-page="page" size="small" :page-size="5" hide-on-single-page layout="prev,pager,next" :total="view.history.length"/>
    </template>
    <MzDialog v-model="opened" title="登记本轮主要疾病分类" width="min(540px,100%)" append-to-body
      :before-close="close" :close-on-click-modal="false">
      <ElAlert v-if="error" :title="error" type="error" :closable="false"/>
      <ElForm label-position="top" :disabled="busy||!!pending">
        <ElFormItem label="分类状态" required>
          <ElSelect v-model="classification">
            <ElOption label="疑似" value="SUSPECTED"/>
            <ElOption label="专业确认（须已有本轮专业确认记录）" value="CONFIRMED" :disabled="!view?.confirmationNoteId"/>
            <ElOption label="撤回本轮分类" value="WITHDRAWN" :disabled="!withdrawable"/>
          </ElSelect>
        </ElFormItem>
        <ElFormItem v-if="classification!=='WITHDRAWN'" label="疾病目录（已发布有效版本）" required>
          <ElSelect v-model="catalog" filterable placeholder="选择已发布疾病">
            <ElOption v-for="o in view?.options" :key="o.id" :label="o.category+' / '+o.title+' · V'+o.revision" :value="o.id"/>
          </ElSelect>
        </ElFormItem>
        <ElAlert v-if="classification==='CONFIRMED'" type="info" title="本次分类将引用本轮最新专业确认；不会改变已有病历或处方。" :closable="false"/>
        <ElFormItem label="登记 / 更正原因" required><ElInput v-model="reason" maxlength="240" show-word-limit placeholder="简要说明本次记录原因" /></ElFormItem>
      </ElForm>
      <template #footer>
        <ElButton :icon="actionIcon.cancel" :disabled="busy||!!pending" @click="opened=false">取消</ElButton>
        <ElButton :icon="pending ? actionIcon.retry : actionIcon.check" type="primary" :loading="busy" :disabled="!canSave" @click="submit">{{pending?'原编号重试':'确认登记'}}</ElButton>
      </template>
    </MzDialog>
  </div>
</template>
<style scoped>
.case-disease p { color: var(--mz-muted); line-height: 1.6; margin: 6px 0; }
.head { justify-content: space-between; }
.current { margin: var(--mz-block-gap) 0; color: var(--mz-heading); }
.disease-history { margin-top: var(--mz-block-gap); }
.case-disease .el-pagination { justify-content: flex-end; margin-top: var(--mz-action-gap); }
.el-select { width: 100%; }
</style>
