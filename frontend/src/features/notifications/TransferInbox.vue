<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import {ref,onMounted} from 'vue'
import {ElTable,ElTableColumn,ElButton,ElMessage,ElPopconfirm,ElCollapse,ElCollapseItem,ElAlert} from 'element-plus'
import {useSession} from '@/stores/session'
const s=useSession()
const emit=defineEmits<{changed:[]}>()
type Offer={id:string; work:string; kind:string; reason:string; login:string; status:string; mine:boolean; expiresAt:string; dueAt?:string}
const rows=ref<Offer[]>([]),error=ref(''),saving=ref(false)
const status:Record<string,string>={OPEN:'待接收',ACCEPTED:'已接收',DECLINED:'已拒绝',EXPIRED:'已失效',CANCELLED:'已撤回'}
const path=s.base+'/work-transfers'
async function load(){
  try{rows.value=await s.api<Offer[]>(path);error.value=''}
  catch(e){rows.value=[];error.value=e instanceof Error?e.message:'无法读取交接'}
}
async function handle(id:string,action:string){
  if(saving.value)return
  saving.value=true
  try{
    await s.api(path+'/'+id+'/'+action,'POST',{},undefined,crypto.randomUUID())
    ElMessage.success('已处理交接')
    emit('changed')
  }catch(e){ElMessage.error(e instanceof Error?e.message:'办理失败')}
  finally{await load();saving.value=false}
}
onMounted(load)
defineExpose({load})
</script>
<template>
  <ElAlert v-if="error" type="warning" :title="error" :closable="false"/>
  <ElCollapse v-if="rows.length">
    <ElCollapseItem :title="'工作交接 · '+rows.filter(r=>r.status==='OPEN').length+' 项待接收'">
      <ElTable :data="rows">
        <ElTableColumn label="交接内容" min-width="190"><template #default="{row}">
          {{row.kind==='CASE'?'病例':'日常事务'}} · {{row.reason}}<br/>工作编号 {{row.work}}
        </template></ElTableColumn>
        <ElTableColumn prop="login" label="接收人" min-width="112"/>
        <ElTableColumn label="截止时间" min-width="210"><template #default="{row}">
          接收 {{new Date(row.expiresAt).toLocaleString()}}<br/>办理 {{row.dueAt?new Date(row.dueAt).toLocaleString():'未设期限'}}
        </template></ElTableColumn>
        <ElTableColumn label="状态与操作" min-width="160"><template #default="{row}">
          {{status[row.status]}}
          <template v-if="row.status==='OPEN'">
            <template v-if="row.mine">
              <ElPopconfirm :width="244" :title="row.kind==='CASE'?'接任将暂停执行并结束原会诊，需重新确认。继续吗？':'接收后按原期限办理，确认吗？'" @confirm="handle(row.id,'accept')">
                <template #reference><ElButton :icon="actionIcon.check" link type="primary" :disabled="saving">接收</ElButton></template>
                <template #actions="{ confirm, cancel }">
                  <ElButton size="small" :icon="actionIcon.cancel" text @click="cancel">取消</ElButton>
                  <ElButton size="small" :icon="actionIcon.check" type="primary" @click="confirm">确定</ElButton>
                </template>
              </ElPopconfirm>
              <ElButton :icon="actionIcon.reject" link :disabled="saving" @click="handle(row.id,'decline')">拒绝</ElButton>
            </template>
            <ElButton :icon="actionIcon.undo" v-else-if="s.manager" link :disabled="saving" @click="handle(row.id,'cancel')">撤回</ElButton>
          </template>
        </template></ElTableColumn>
      </ElTable>
    </ElCollapseItem>
  </ElCollapse>
</template>
