<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { HistoryIcon } from '@hugeicons/core-free-icons'
import { computed, onUnmounted, ref } from 'vue'
import { ElAlert, ElButton, ElDescriptions, ElDescriptionsItem, ElForm, ElFormItem, ElInput, ElMessage, ElTimeline, ElTimelineItem } from 'element-plus'
import MzDialog from '@/shared/components/overlay/MzDialog.vue'
import { useSession } from '@/stores/session'
import { ApiFailure } from '@/api/errors'
import { err, time } from '@/shared/utils/format'

const labels = {HOUSE:'场舍名称', PEN:'栏位名称', TAG:'耳标', WEIGHT:'称重值（kg）', CASE:'病例关联'}
type Kind = keyof typeof labels
type Correction = {previousValue:string; replacement:string; actor:string; createdAt:string; reason:string}
type Detail = {currentValue:string; rowVersion:number; history:Correction[]}
const emit = defineEmits<{saved:[]}>()
const s = useSession()
const visible=ref(false), busy=ref(false), error=ref(''), kind=ref<Kind>('HOUSE')
const detail=ref<Detail>(), value=ref(''), reason=ref(''), subject=ref('')
const pending=ref<{key: ReturnType<typeof crypto.randomUUID>; replacement:string; reason:string}>()
const locked = computed(() => busy.value || !!pending.value)
let generation=0
let path='', current=()=>false
onUnmounted(()=>{ generation++ })
function label(v:string) {return kind.value==='CASE' ? v==='LINKED' ? '已关联' : '已撤销关联' : v}
async function open(type:Kind, id:string, caption:string) {
  if (busy.value || pending.value || !s.farm) return
  const seq=++generation
  const base=s.base, sid=s.me?.user.sessionId, scope=s.me?.user.contextVersion
  current=()=>seq===generation && s.base===base && sid===s.me?.user.sessionId && scope===s.me?.user.contextVersion
  path=base+'/corrections/'+type+'/'+id
  detail.value=undefined
  subject.value=caption
  kind.value=type
  value.value=reason.value=error.value=''
  busy.value=visible.value=true
  try {
    const result=await s.api<Detail>(path)
    if(!current())return
    detail.value=result
    if(type==='CASE')value.value=result.currentValue==='LINKED'?'VOID':'LINKED'
  } catch(e) {
    if(current())error.value=err(e)
  } finally {
    if(seq===generation)busy.value=false
  }
}
defineExpose({open})
async function save(){
  const row=detail.value
  if(!row||busy.value||!current())return
  const text=value.value.trim()
  if(!reason.value.trim()||!text||text===row.currentValue){error.value='请填写不同的更正值及原因';return}
  if(kind.value==='WEIGHT'&&(!/^\d{1,5}(\.\d{1,3})?$/.test(text)||Number(text)<=0)){
    error.value='请填写正数，最多三位小数';return
  }
  const cmd=pending.value??{key:crypto.randomUUID(),replacement:text,reason:reason.value.trim()}
  busy.value=true
  error.value=''
  try {
    await s.api(path,'POST',{replacement:cmd.replacement,reason:cmd.reason},row.rowVersion,cmd.key)
    if(!current())return
    pending.value=undefined
    visible.value=false
    ElMessage.success('已追加更正，原值和历史记录已保留')
    emit('saved')
  } catch (e) {
    if(!current())return
    if(e instanceof ApiFailure && e.status<500){
      pending.value=undefined
      if(e.status===412||e.status===404)detail.value=undefined
      error.value=e.code==='DUPLICATE_SITE_NAME'?'该范围内已有同名记录，请核对名称':err(e)
    } else {
      pending.value=cmd
      error.value='结果未确认，请用原编号重试，或关闭后核对更正历史。'
    }
  } finally {
    busy.value=false
  }
}
</script>
<template>
  <MzDialog v-model="visible" :title="'更正'+labels[kind]" width="min(510px,94vw)"
    :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy"
    @closed="pending=undefined">
    <ElAlert v-if="error" type="warning" :title="error" :closable="false"/>
    <div v-if="detail" class="mz-detail-block">
      <ElDescriptions class="mz-facts" border :column="1" label-width="96px">
        <ElDescriptionsItem label="更正对象">{{subject}}</ElDescriptionsItem>
        <ElDescriptionsItem :label="'当前'+labels[kind]">{{label(detail.currentValue)}}</ElDescriptionsItem>
      </ElDescriptions>
      <ElForm label-position="top" :disabled="locked" @submit.prevent>
        <ElFormItem required label="更正后">
          <ElInput v-if="kind!=='CASE'" v-model="value" :maxlength="kind==='TAG'?60:kind==='WEIGHT'?9:80"
            :placeholder="'填写正确的'+labels[kind]"/>
          <span v-else>{{ value==='VOID'?'撤销错误关联，保留原始记录':'重新确认原关联' }}</span>
        </ElFormItem>
        <ElFormItem required label="更正原因">
          <ElInput v-model="reason" type="textarea" :rows="2" :maxlength="240" show-word-limit/>
        </ElFormItem>
      </ElForm>
      <div class="mz-detail-note">仅更正本项，存栏和既有业务快照保持不变。</div>
      <section v-if="detail.history.length" class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="HistoryIcon" :size="18" aria-hidden="true" />更正历史</h3>
        <ElTimeline>
          <ElTimelineItem v-for="(item,i) in detail.history" :key="i" :timestamp="time(item.createdAt)+' · '+item.actor" placement="top">
            <strong>{{label(item.previousValue)}} → {{label(item.replacement)}}</strong>
            <div>{{item.reason}}</div>
          </ElTimelineItem>
        </ElTimeline>
      </section>
    </div>
    <template #footer>
      <div class="mz-form-actions">
        <ElButton :icon="actionIcon.cancel" :disabled="busy" @click="visible=false">关闭</ElButton>
        <ElButton :icon="pending ? actionIcon.retry : actionIcon.check" type="primary" :disabled="!detail" :loading="busy" @click="save">{{pending?'原编号重试':'确认更正'}}</ElButton>
      </div>
    </template>
  </MzDialog>
</template>
