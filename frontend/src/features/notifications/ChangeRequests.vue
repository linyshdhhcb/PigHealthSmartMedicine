<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { onMounted, ref } from 'vue'
import { MzMessageBox } from '@/shared/components/overlay/message-box'
import { ElAlert, ElButton, ElCollapse, ElCollapseItem, ElMessage, ElTable, ElTableColumn } from 'element-plus'
import { useSession } from '@/stores/session'
type Farm = { id:string; name:string; status:string }
type Request = Farm & { farm:string; action:string; reason:string; reply?:string; farmVersion:number; mine:boolean }
const props=defineProps<{platform:boolean}>()
const emit=defineEmits<{changed:[]}>()
const s=useSession()
const base=(props.platform?'/platform':'/me')+'/farm-changes'
const farms=ref<Farm[]>([]), rows=ref<Request[]>([]), busy=ref(false), error=ref('')
const states:Record<string,string>={OPEN:'待平台处理',APPROVED:'已同意',DECLINED:'已驳回',EXPIRED:'已失效'}
async function load(){
  try{
    if(!props.platform) farms.value=await s.api<Farm[]>('/me/managed-farms')
    rows.value=await s.api<Request[]>(base)
  }catch(e){error.value=e instanceof Error?e.message:'无法加载申请'}
}
onMounted(load)
async function submit(url:string,label:string,version?:number){
  if(busy.value)return
  const context=s.me?.user.contextVersion, session=s.me?.user.sessionId
  busy.value=true
  try{
    const result=await MzMessageBox.prompt('请输入原因或处理意见，限 240 字。请勿填写病例、个人信息或凭据。',label,{
      inputType:'textarea',inputValidator:v=>!!v?.trim()&&v.length<=240, inputErrorMessage:'请填写 1 至 240 字',
      confirmButtonText:'确认',cancelButtonText:'取消'})
    if(context!==s.me?.user.contextVersion || session!==s.me?.user.sessionId)return
    await s.api(base+url,'POST',{reason:result.value.trim()},version,crypto.randomUUID())
    ElMessage.success('已登记')
    await load()
    emit('changed')
  }catch(e){if(e instanceof Error)ElMessage.error(e.message)}
  finally{busy.value=false}
}
</script>
<template>
  <ElAlert v-if="error" type="warning" :title="error" :closable="false"/>
  <ElCollapse v-else-if="rows.length||farms.length||platform">
    <ElCollapseItem :title="'猪场启停申请 · 待处理 '+rows.filter(r=>r.status==='OPEN').length">
      <div class="mz-action-group">
        <ElButton :icon="farm.status === 'ACTIVE' ? actionIcon.pause : actionIcon.play" v-for="farm in farms" :key="farm.id" :disabled="busy||rows.some(r=>r.farm===farm.id&&r.status==='OPEN')"
          @click="submit('/'+farm.id+(farm.status==='ACTIVE'?'/freeze':'/restore'),'申请'+(farm.status==='ACTIVE'?'冻结':'恢复')+' · '+farm.name)">
          {{ farm.name }} · {{ farm.status==='ACTIVE'?'申请冻结':'申请恢复' }}
        </ElButton>
      </div>
      <ElTable :data="rows" empty-text="暂无申请">
        <ElTableColumn prop="name" label="猪场" min-width="120"/>
        <ElTableColumn label="申请" min-width="180"><template #default="{row}">{{row.action==='FREEZE'?'冻结':'恢复'}} · {{row.reason}}</template></ElTableColumn>
        <ElTableColumn label="平台回执" min-width="155"><template #default="{row}">{{states[row.status]}} {{row.reply}}</template></ElTableColumn>
        <ElTableColumn v-if="platform" label="办理" min-width="160"><template #default="{row}">
          <template v-if="row.status==='OPEN'&&!row.mine">
            <ElButton :icon="actionIcon.check" link type="primary" :disabled="busy" @click="submit('/'+row.id+'/approve','确认'+(row.action==='FREEZE'?'冻结':'恢复')+' · '+row.name,row.farmVersion)">同意并执行</ElButton>
            <ElButton :icon="actionIcon.reject" link :disabled="busy" @click="submit('/'+row.id+'/decline','驳回申请',row.farmVersion)">驳回</ElButton>
          </template>
        </template></ElTableColumn>
      </ElTable>
    </ElCollapseItem>
  </ElCollapse>
</template>
