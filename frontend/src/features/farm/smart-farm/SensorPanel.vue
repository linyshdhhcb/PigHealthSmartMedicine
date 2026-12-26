<script setup lang="ts">
import { ref, computed, onBeforeUnmount, watch } from 'vue'
import { ElAlert, ElButton, ElInput, ElInputNumber, ElSelect, ElOption, ElDatePicker, ElTag, ElMessage } from 'element-plus'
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
  <ElButton @click="visible=true;refresh()">环境设备{{error ? " · 状态未知" : stale.length ? " · "+stale.length+" 台超时" : ""}}</ElButton>
  <MzDrawer v-model="visible" title="环境设备" size="min(620px,100vw)" :close-on-click-modal="!busy">
    <p>手动导入采集记录。时效按设备登记的分钟数计算，不代表实时在线状态。采集时间按浏览器所在时区填写。</p>
    <ElAlert v-if="error" :title="error" type="error" :closable="false"/>
    <ElAlert v-if="!error && stale.length" type="warning" :closable="false"
      :title="stale.length+' 台设备疑似离线，请核对采集链路和手动补录情况'"
      :description="stale.map(r=>r.house+' / '+r.pen+' · '+r.code).join('，')"/>
    <ElButton :loading="busy" @click="refresh()">刷新设备</ElButton>
    <p v-if="!rows.length && !busy && !error">尚未登记环境设备</p>
    <article v-for="item in rows" :key="item.id">
      <strong>{{item.code}} · {{item.house}} / {{item.pen}}</strong>
      <ElTag :type="item.state==='RECENT'?'success':'warning'">{{states[item.state]}}</ElTag>
      <p>{{item.metric==='HUMIDITY'?'湿度':'温度'}} · 时效 {{item.maxAge}} 分钟</p>
      <p v-if="item.sampledAt">最近采集 {{time(item.sampledAt)}} · {{item.reading}}{{unit(item)}} · {{item.quality==='VALID'?'已标为有效':'待核对'}}</p>
      <ElButton link type="primary" @click="locate(item)">定位栏位</ElButton>
    </article>
    <h3>导入单条读数</h3>
    <div class="inputs">
      <ElSelect v-model="sensor" filterable placeholder="选择设备" :disabled="busy" @change="resetSample">
        <ElOption v-for="r in rows" :key="r.id" :value="r.id" :label="r.code+' · '+unit(r)" :disabled="r.state==='DISABLED'"/>
      </ElSelect>
      <ElDatePicker v-model="sampledAt" type="datetime" placeholder="实际采集时间" style="width:100%" :disabled="busy"/>
      <ElInput v-model.trim="reading" placeholder="原始读数" :disabled="busy"><template #append>{{selected?unit(selected):'—'}}</template></ElInput>
      <ElSelect v-model="quality" placeholder="数据质量" :disabled="busy">
        <ElOption label="有效" value="VALID"/><ElOption label="待核对" value="SUSPECT"/>
      </ElSelect>
      <ElButton type="primary" :loading="busy" :disabled="!selected || !quality || !sampledAt || !reading" @click="submit">保存读数</ElButton>
    </div>
    <h3>登记设备</h3>
    <div class="inputs">
      <ElInput v-model.trim="code" maxlength="64" placeholder="设备编码（字母、数字、点、横线、下划线）" :disabled="busy"/>
      <ElSelect v-model="penId" filterable placeholder="启用的栏位" :disabled="busy">
        <ElOption v-for="p in pens" :key="p.id" :value="p.id" :label="p.label"/>
      </ElSelect>
      <ElSelect v-model="metric" placeholder="设备指标" :disabled="busy">
        <ElOption label="温度 ℃" value="TEMPERATURE"/><ElOption label="相对湿度 %" value="HUMIDITY"/>
      </ElSelect>
      <ElInputNumber v-model="maxAge" :min="1" :max="1440" :precision="0" :disabled="busy" placeholder="时效（分钟）" style="width:100%"/>
      <ElButton :disabled="!code || !penId || !metric || !maxAge" :loading="busy" @click="register">确认登记</ElButton>
    </div>
  </MzDrawer>
</template>
<style scoped>
.inputs {display:grid;gap:12px;grid-template-columns:minmax(0,1fr)}
article {padding:14px 0;border-bottom:1px solid var(--el-border-color-light);overflow-wrap:anywhere}
p {line-height:1.65;margin:10px 0}
h3 {margin:20px 0 12px}
strong {margin-right:10px}
</style>
