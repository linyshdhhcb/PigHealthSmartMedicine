<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Activity01Icon, ClipboardPenIcon, ClipboardListIcon } from '@hugeicons/core-free-icons'
import { ref, computed, onBeforeUnmount, watch } from 'vue'
import { ElAlert, ElButton, ElInput, ElInputNumber, ElSelect, ElOption, ElDatePicker, ElTag, ElMessage, ElTable, ElTableColumn } from 'element-plus'
import MzDrawer from '@/shared/components/overlay/MzDrawer.vue'
import { useSession } from '@/stores/session'
import { time, err } from '@/shared/utils/format'
import type { FarmHouse, FarmSelection } from './model'

type Sensor = {
  id:string; code:string; penId:string; house:string; pen:string; metric:string
  maxAge:number; sampledAt?:string; reading?:number; quality?:string; state:string
}
const props=defineProps<{houses:FarmHouse[]; asOf:string}>()
const emit=defineEmits<{locate:[selection:FarmSelection]}>()
const s=useSession(), path=s.base+'/sensors'
const rows=ref<Sensor[]>([]), visible=ref(false), busy=ref(false), error=ref('')
const code=ref(''), metric=ref(''), penId=ref(''), maxAge=ref<number>()
const sensor=ref(''), quality=ref(''), reading=ref(''), sampledAt=ref<Date>()
const selected=computed(()=>rows.value.find(r=>r.id===sensor.value))
const pens=computed(()=>props.houses.filter(h=>h.status==='ENABLED').flatMap(h=>h.pens
  .filter(p=>p.status==='ENABLED').map(p=>({id:p.id,label:h.name+' / '+p.name+' · '+p.code}))))
const states:Record<string,string>={UNKNOWN:'暂无读数',STALE:'读数已过期',SUSPECT:'质量待核对',RECENT:'时效内',DISABLED:'位置已停用'}
const unit=(item:Sensor)=>item.metric==='HUMIDITY'?'%':'℃'
let alive=true
onBeforeUnmount(()=>{alive=false})
async function refresh(write?:()=>Promise<void>){
  if (busy.value || !alive) return
  busy.value=true
  error.value=''
  try {
    if(write) await write()
    if(alive) rows.value=await s.api<Sensor[]>(path)
  }catch(e){
    rows.value=[]
    error.value=err(e)
  }finally{busy.value=false}
}
const stale = computed(()=>rows.value.filter(r=>r.state==='STALE'))
watch(()=>props.asOf,()=>{void refresh()},{immediate:true})
function register(){
  void refresh(async()=>{
    await s.api(path,'POST',{code:code.value,metric:metric.value,penId:penId.value,maxAge:maxAge.value})
    code.value=''
    ElMessage.success('设备已登记')
  })
}
function resetSample(){
  reading.value=''
  quality.value=''
  sampledAt.value=undefined
}
function submit(){
  if(!selected.value || !sampledAt.value || !/^-?\d{1,6}(\.\d{1,3})?$/.test(reading.value)){
    ElMessage.warning('请填写采集时间和有效读数，最多三位小数')
    return
  }
  const body={sampledAt:sampledAt.value.toISOString(),quality:quality.value,reading:Number(reading.value)}
  void refresh(async()=>{
    await s.api(path+'/'+sensor.value+'/samples','POST',body)
    resetSample()
    ElMessage.success('已保存采集记录')
  })
}
function locate(row:Sensor){
  emit('locate',{kind:'pen',id:row.penId})
  visible.value=false
}
</script>
<template>
  <ElButton :icon="actionIcon.sensor" @click="visible=true;refresh()">环境设备{{error ? " · 状态未知" : stale.length ? " · "+stale.length+" 台超时" : ""}}</ElButton>
  <MzDrawer v-model="visible" title="环境设备" size="min(620px,100vw)" :close-on-click-modal="!busy">
    <div class="mz-detail-stack">
      <div class="mz-detail-note">手动导入采集记录。时效按设备登记的分钟数计算，不代表实时在线状态。采集时间按浏览器所在时区填写。</div>
      <section class="mz-detail-block">
        <div class="header mz-action-group">
          <h3 class="mz-section-title"><HugeiconsIcon :icon="Activity01Icon" :size="18" aria-hidden="true" />采集状态</h3>
          <ElButton :icon="actionIcon.refresh" :loading="busy" @click="refresh()">刷新设备</ElButton>
        </div>
        <ElAlert v-if="error" :title="error" type="error" :closable="false"/>
        <ElAlert v-if="!error && stale.length" type="warning" :closable="false"
          :title="stale.length+' 台设备疑似离线，请核对采集链路和手动补录情况'"
          :description="stale.map(r=>r.house+' / '+r.pen+' · '+r.code).join('，')"/>
        <div v-if="!rows.length && !busy && !error">尚未登记环境设备</div>
        <ElTable v-if="rows.length" :data="rows" row-key="id">
          <ElTableColumn label="设备 / 位置" min-width="124">
            <template #default="{ row }">
              <strong>{{ row.code }}</strong>
              <div>{{ row.house }} / {{ row.pen }}</div>
              <ElButton :icon="actionIcon.locate" link type="primary" @click="locate(row as Sensor)">定位栏位</ElButton>
            </template>
          </ElTableColumn>
          <ElTableColumn label="指标 / 时效" min-width="110">
            <template #default="{ row }">
              <ElTag :type="row.state==='RECENT'?'success':'warning'">{{ states[row.state] }}</ElTag>
              <div>{{ row.metric==='HUMIDITY'?'湿度':'温度' }}</div>
              <div>{{ row.maxAge }} 分钟</div>
            </template>
          </ElTableColumn>
          <ElTableColumn label="最近采集" min-width="150">
            <template #default="{ row }">
              <template v-if="row.sampledAt">
                <strong>{{ row.reading }}{{ unit(row as Sensor) }}</strong>
                <div>{{ row.quality==='VALID'?'已标为有效':'待核对' }}</div>
                <time>{{ time(row.sampledAt) }}</time>
              </template>
              <span v-else>—</span>
            </template>
          </ElTableColumn>
        </ElTable>
      </section>
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="ClipboardPenIcon" :size="18" aria-hidden="true" />导入单条读数</h3>
        <div class="inputs">
          <ElSelect v-model="sensor" filterable placeholder="选择设备" :disabled="busy" @change="resetSample">
            <ElOption v-for="r in rows" :key="r.id" :value="r.id" :label="r.code+' · '+unit(r)" :disabled="r.state==='DISABLED'"/>
          </ElSelect>
          <ElDatePicker v-model="sampledAt" type="datetime" placeholder="实际采集时间" style="width:100%" :disabled="busy"/>
          <ElInput v-model.trim="reading" placeholder="原始读数" :disabled="busy"><template #append>{{selected?unit(selected):'—'}}</template></ElInput>
          <ElSelect v-model="quality" placeholder="数据质量" :disabled="busy">
            <ElOption label="有效" value="VALID"/><ElOption label="待核对" value="SUSPECT"/>
          </ElSelect>
          <ElButton :icon="actionIcon.save" type="primary" :loading="busy" :disabled="!selected || !quality || !sampledAt || !reading" @click="submit">保存读数</ElButton>
        </div>
      </section>
      <section class="mz-detail-block">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />登记设备</h3>
        <div class="inputs">
          <ElInput v-model.trim="code" maxlength="64" placeholder="设备编码（字母、数字、点、横线、下划线）" :disabled="busy"/>
          <ElSelect v-model="penId" filterable placeholder="启用的栏位" :disabled="busy">
            <ElOption v-for="p in pens" :key="p.id" :value="p.id" :label="p.label"/>
          </ElSelect>
          <ElSelect v-model="metric" placeholder="设备指标" :disabled="busy">
            <ElOption label="温度 ℃" value="TEMPERATURE"/><ElOption label="相对湿度 %" value="HUMIDITY"/>
          </ElSelect>
          <ElInputNumber v-model="maxAge" :min="1" :max="1440" :precision="0" :disabled="busy" placeholder="时效（分钟）" style="width:100%"/>
          <ElButton :icon="actionIcon.check" :disabled="!code || !penId || !metric || !maxAge" :loading="busy" @click="register">确认登记</ElButton>
        </div>
      </section>
    </div>
  </MzDrawer>
</template>
<style scoped>
.inputs {display:grid;gap:12px;grid-template-columns:minmax(0,1fr)}
.header { justify-content: space-between; }
time { color: var(--mz-muted); }
@media (max-width: 760px) {
  .inputs { --el-component-size: 44px; --el-input-height: 44px; }
}
</style>
