<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { ElAlert, ElButton, ElEmpty, ElOption, ElSelect, ElSkeleton, ElTooltip } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ArrowLeft01Icon, Maximize01Icon, Minimize01Icon, Refresh01Icon, CubeIcon, Alert01Icon, TaskDone01Icon, ShieldCheckIcon } from '@hugeicons/core-free-icons'
import { useSession } from '@/stores/session'
import { err } from '@/shared/utils/format'
import ScreenStage from './ScreenStage.vue'
import ScreenRing from './ScreenRing.vue'
import type { StagePick } from './screen-scene'
import ScreenTrend from './ScreenTrend.vue'
import { formatNumber as num, rateLabel, rateWidth, houseStatusLabel, penStatusLabel, penLabel, incidentPriority, incidentStatus, phaseLabel, validateScreen, type ScreenDays, type ScreenSnapshot } from './model'
import './screen-tokens.css'
import './screen-layout.css'
const emit=defineEmits<{open:[key:string,target?:string]}>()
const s=useSession(),root=ref<HTMLElement>(),days=ref<ScreenDays>(7),snapshot=shallowRef<ScreenSnapshot>()
const selectedHouseId=ref(''),selectedPenId=ref(''),loading=ref(false),refreshing=ref(false),error=ref(''),fullscreen=ref(false),fullscreenError=ref('')
const scope=computed(()=>s.restoreState==='ready'&&s.farm&&s.manager&&s.me?
 [s.me.user.sessionId,s.me.user.contextVersion,s.farm.id,JSON.stringify(s.me.bindings)].join('|'):'')
const selectedHouse=computed(()=>snapshot.value?.stock.houses.find(h=>h.id===selectedHouseId.value))
const selectedPen=computed(()=>selectedHouse.value?.pens?.find(p=>p.id===selectedPenId.value))
const formatTime=(v:string|undefined)=>{if(!v)return '—';try{return new Intl.DateTimeFormat('zh-CN',{timeZone:snapshot.value?.farm.timezone,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false}).format(new Date(v))}catch{return '—'}}
const dateLabels=computed(()=>snapshot.value?.trend.map(d=>d.day)??[])
const healthSeries=computed(()=>[{name:'异常上报',tone:'attention' as const,values:snapshot.value?.trend.map(d=>d.reportedIncidents)??[]},{name:'关闭异常',tone:'secondary' as const,values:snapshot.value?.trend.map(d=>d.closedIncidents)??[]}])
const inspectionSeries=computed(()=>[{name:'到期任务',tone:'secondary' as const,values:snapshot.value?.trend.map(d=>d.inspectionDue)??[]},{name:'已完成',tone:'primary' as const,values:snapshot.value?.trend.map(d=>d.inspectionDone)??[]}])
const preventionSeries=computed(()=>[{name:'防疫执行头次',tone:'primary' as const,values:snapshot.value?.trend.map(d=>d.preventionExecutedCount)??[]}])
const caseSeries=computed(()=>[{name:'新增病例',tone:'primary' as const,values:snapshot.value?.trend.map(d=>d.newCases)??[]},{name:'结案病例',tone:'secondary' as const,values:snapshot.value?.trend.map(d=>d.closedCases)??[]}])
let alive=true,generation=0,pending=false
function reset(){generation++;pending=false;snapshot.value=undefined;selectedHouseId.value='';selectedPenId.value='';loading.value=false;refreshing.value=false;error.value=''}
async function refresh(){
 const current=scope.value,farmId=s.farm?.id,period=days.value
 if(!alive||!current||!farmId||pending)return
 const ticket=++generation
 pending=true;loading.value=!snapshot.value;refreshing.value=true;error.value=''
 try{
  const result=validateScreen(await s.api('/farms/'+farmId+'/digital-screen?days='+period),farmId,period)
  if(!alive||scope.value!==current||generation!==ticket)return
  snapshot.value=result
  if(selectedHouseId.value&&!result.stock.houses.some(h=>h.id===selectedHouseId.value)){selectedHouseId.value='';selectedPenId.value=''}
  if(selectedPenId.value&&!result.stock.houses.find(h=>h.id===selectedHouseId.value)?.pens?.some(p=>p.id===selectedPenId.value))selectedPenId.value=''
 }catch(e){
  if(alive&&scope.value===current&&generation===ticket){snapshot.value=undefined;selectedHouseId.value='';selectedPenId.value='';error.value=err(e)}
 }finally{if(alive&&generation===ticket){pending=false;loading.value=false;refreshing.value=false}}
}
watch(scope,()=>{reset();if(scope.value)void refresh()},{flush:'sync',immediate:true})
watch(days,()=>{reset();if(scope.value)void refresh()})
const interval=window.setInterval(()=>{if(!document.hidden&&scope.value)void refresh()},30000)
const visible=()=>{if(!document.hidden&&scope.value)void refresh()}
function fullscreenChanged(){fullscreen.value=document.fullscreenElement===root.value}
async function toggleFullscreen(){
 fullscreenError.value=''
 try{if(document.fullscreenElement===root.value)await document.exitFullscreen();else if(root.value?.requestFullscreen)await root.value.requestFullscreen();else throw new Error('当前浏览器未支持全屏')}
 catch{fullscreenError.value='当前浏览器未允许全屏，可继续使用独立大屏视图。'}
}
async function open(key:string,id?:string){
 if(document.fullscreenElement===root.value){try{await document.exitFullscreen()}catch{/* browser retained fullscreen */}}
 emit('open',key,id)
}
onMounted(()=>{document.addEventListener('fullscreenchange',fullscreenChanged);document.addEventListener('visibilitychange',visible)})
onBeforeUnmount(()=>{alive=false;generation++;window.clearInterval(interval);document.removeEventListener('fullscreenchange',fullscreenChanged);document.removeEventListener('visibilitychange',visible);if(document.fullscreenElement===root.value)void document.exitFullscreen().catch(()=>{});snapshot.value=undefined})
function selectPick(pick:StagePick){selectedHouseId.value=pick.houseId;selectedPenId.value=pick.penId??''}
const kpis=computed(()=>snapshot.value?[
 {name:'当前账面存栏',icon:CubeIcon,value:num(snapshot.value.stock.stockCount),unit:'头',hint:snapshot.value.stock.batchCount+' 个活跃存栏批次 · '+snapshot.value.stock.unrecordedPenCount+' 栏未登记',tone:'accent'},
 {name:'待处理异常',icon:Alert01Icon,value:num(snapshot.value.health.activeIncidentCount),unit:'条',hint:'高优先级 '+snapshot.value.health.highPriorityCount+' 条',tone:snapshot.value.health.activeIncidentCount?'warning':'normal'},
 {name:'巡检任务完成率',icon:TaskDone01Icon,value:rateLabel(snapshot.value.inspection.completionRate),unit:'',hint:snapshot.value.inspection.due?num(snapshot.value.inspection.done)+' / '+num(snapshot.value.inspection.due)+' 项到期':'周期内暂无到期巡检',tone:'normal'},
 {name:'防疫计划完成率',icon:ShieldCheckIcon,value:rateLabel(snapshot.value.prevention.completionRate),unit:'',hint:snapshot.value.prevention.targetCount?num(snapshot.value.prevention.completedCount)+' / '+num(snapshot.value.prevention.targetCount)+' 计划头次':'周期内暂无到期计划头次',tone:'normal'}
]:[])
</script>
<template>
  <div ref="root" class="digital-screen" :aria-busy="loading||refreshing">
    <header class="ds-header">
      <div class="ds-site">
        <img src="/icons/farm.svg" alt="" width="42" height="42"/>
        <div><strong>牧知 <span>MuZhi</span></strong><small>{{snapshot?.farm.name||s.farm?.name||'当前猪场'}}</small></div>
      </div>
      <div class="ds-title"><h1 class="mz-reveal">智慧养殖运行管理中心</h1><span>MUZHI · SMART FARM OPERATIONS</span></div>
      <div class="ds-header-actions">
        <ElSelect v-model="days" aria-label="统计周期" class="ds-period" :teleported="false">
          <ElOption :value="7" label="近 7 日"/><ElOption :value="14" label="近 14 日"/><ElOption :value="30" label="近 30 日"/>
        </ElSelect>
        <ElTooltip content="刷新业务快照" placement="bottom" :teleported="false"><ElButton :loading="refreshing" aria-label="刷新业务快照" @click="refresh"><HugeiconsIcon v-if="!refreshing" :icon="Refresh01Icon" :size="18" aria-hidden="true"/></ElButton></ElTooltip>
        <ElButton aria-label="切换全屏" @click="toggleFullscreen"><HugeiconsIcon :icon="fullscreen?Minimize01Icon:Maximize01Icon" :size="17"/><span>{{fullscreen?'还原':'全屏'}}</span></ElButton>
        <ElButton class="ds-exit" @click="open('dashboard')"><HugeiconsIcon :icon="ArrowLeft01Icon" :size="17"/>退出大屏</ElButton>
      </div>
    </header>
    <ElAlert v-if="fullscreenError" class="ds-alert" :title="fullscreenError" type="info" @close="fullscreenError=''"/>
    <main v-if="loading && !snapshot" class="ds-state" aria-live="polite">
      <h2>正在获取猪场业务快照</h2><p>验证当前空间权限并读取一致的业务统计。</p><ElSkeleton :rows="8" animated/>
    </main>
    <main v-else-if="error" class="ds-state" role="alert">
      <h2>本次快照无法加载</h2><p>{{error}}，未显示过期或模拟指标。</p><ElButton :icon="actionIcon.retry" type="primary" @click="refresh">重新获取数据</ElButton>
    </main>
    <main v-else-if="!snapshot" class="ds-state"><ElEmpty description="当前空间无智慧养殖大屏查看权限"/><ElButton :icon="actionIcon.back" @click="open('dashboard')">返回工作台</ElButton></main>
    <main v-else class="ds-main" data-digital-screen="ready">
      <div class="ds-meta"><div><span class="ds-online-dot"/>业务快照 · 只读统计 <span class="ds-meta-sep">|</span> {{snapshot.window.from}} 至 {{snapshot.window.to}}</div><div>刷新于 {{formatTime(snapshot.asOf)}} <span class="ds-meta-sep">·</span> 每 30 秒更新</div></div>
      <section class="ds-kpis" aria-label="关键业务指标">
        <article v-for="k in kpis" :key="k.name" :class="'kpi-'+k.tone">
          <div class="ds-kpi-name"><HugeiconsIcon :icon="k.icon" :size="16" aria-hidden="true"/>{{k.name}}</div><div class="ds-kpi-value"><strong>{{k.value}}</strong><span v-if="k.unit">{{k.unit}}</span></div><p>{{k.hint}}</p>
        </article>
      </section>
      <div class="ds-middle">
        <aside class="ds-column ds-left">
          <section class="ds-panel ds-stock">
            <div class="ds-panel-title"><h2>养殖基础档案</h2><ElButton :icon="actionIcon.building" link @click="open('houses')">场舍档案 →</ElButton></div>
            <div class="ds-inventory-grid">
              <div><strong>{{num(snapshot.stock.houseCount)}}</strong><span>场舍 · {{snapshot.stock.enabledHouseCount}} 启用</span></div>
              <div><strong>{{num(snapshot.stock.penCount)}}</strong><span>栏位 · {{snapshot.stock.enabledPenCount}} 启用</span></div>
            </div>
            <ScreenRing :segments="[{label:'有账面记录',count:snapshot.stock.recordedPenCount,tone:'#35c9fb'},{label:'未登记',count:snapshot.stock.unrecordedPenCount,tone:'#667f9f'}]" :center="snapshot.stock.penCount?rateLabel(snapshot.stock.recordedPenCount/snapshot.stock.penCount*100):'—'" caption="栏位记录率"/>
            <p class="ds-note">{{num(snapshot.stock.unrecordedPenCount)}} 栏未登记存栏，未登记不等于现场确认空栏。</p>
<div class="ds-list-heading"><span>场舍账面分布</span><small>{{snapshot.stock.houseCount}} 栋</small></div>
<div class="ds-house-distribution" aria-label="场舍真实存栏分布"><div v-for="h in snapshot.stock.houses" :key="h.id" class="ds-distrib-row" :class="{picked:selectedHouseId===h.id}"><ElButton :icon="actionIcon.building" link @click="selectPick({houseId:h.id})">{{h.name}}</ElButton><i><s :style="{width:rateWidth(snapshot.stock.stockCount?h.stockCount/snapshot.stock.stockCount*100:null)}"/></i><b>{{h.recordedPenCount?num(h.stockCount)+' 头':'未登记'}}</b></div><p v-if="!snapshot.stock.houses.length" class="ds-note">暂无登记场舍</p></div>
          </section>
          <section class="ds-panel ds-inspection">
            <div class="ds-panel-title"><h2>健康巡检进度</h2><ElButton :icon="actionIcon.task" link @click="open('inspection')">巡检任务 →</ElButton></div>
            <div class="ds-stat-quad">
              <div><b>{{num(snapshot.inspection.due)}}</b><span>周期内到期</span></div>
              <div><b>{{num(snapshot.inspection.done)}}</b><span>已完成</span></div>
              <div><b>{{num(snapshot.inspection.timely)}}</b><span>按时完成</span></div>
              <div><b :class="{attention:snapshot.inspection.overdue}">{{num(snapshot.inspection.overdue)}}</b><span>逾期未完成</span></div>
            </div>
            <div class="ds-track-label"><span>按时完成率</span><b>{{rateLabel(snapshot.inspection.timelyRate)}}</b></div>
            <div class="ds-progress"><i :style="{width:rateWidth(snapshot.inspection.timelyRate)}"/></div>
            <div class="ds-track-label ds-track-gap"><span>任务完成率</span><b>{{rateLabel(snapshot.inspection.completionRate)}}</b></div><div class="ds-progress ds-progress-secondary"><i :style="{width:rateWidth(snapshot.inspection.completionRate)}"/></div>
<p v-if="snapshot.inspection.due===0" class="ds-note">本周期无到期巡检任务，完成率不适用。</p>
          </section>
          <section class="ds-panel ds-prevention">
            <div class="ds-panel-title"><h2>防疫计划执行</h2><ElButton :icon="actionIcon.plan" link @click="open('prevention')">防疫计划 →</ElButton></div>
            <div class="ds-inline-stat"><div><b>{{num(snapshot.prevention.activePlans)}}</b><span>执行中计划</span></div><div><b>{{num(snapshot.prevention.activeTargets)}}</b><span>待执行目标</span></div><div><b :class="{attention:snapshot.prevention.overdueTargets}">{{num(snapshot.prevention.overdueTargets)}}</b><span>逾期目标</span></div></div>
            <div class="ds-track-label"><span>周期计划头次</span><b>{{num(snapshot.prevention.completedCount)}} / {{num(snapshot.prevention.targetCount)}}</b></div>
            <div class="ds-progress"><i :style="{width:rateWidth(snapshot.prevention.completionRate)}"/></div>
            <p class="ds-note">计划执行统计，不等同于实际免疫覆盖率。</p>
<div class="ds-list-heading"><span>防疫执行趋势</span><small>按日 · 头次</small></div><div class="ds-side-trend"><ScreenTrend title="防疫执行趋势" :days="dateLabels" :series="preventionSeries"/></div>
          </section>
        </aside>
        <section class="ds-panel ds-center">
          <div class="ds-panel-title ds-center-heading"><div><h2>场区数字孪生示意</h2><p>当前登记的 {{num(snapshot.stock.houseCount)}} 栋场舍 · {{num(snapshot.stock.penCount)}} 个栏位</p></div><ElSelect v-model="selectedHouseId" class="ds-house-select" aria-label="定位场舍" placeholder="全场概览" :teleported="false" @change="selectedPenId='' ">
            <ElOption value="" label="全场概览"/><ElOption v-for="h in snapshot.stock.houses" :key="h.id" :value="h.id" :label="h.name+' · '+h.code"/>
          </ElSelect></div>
          <ScreenStage :houses="snapshot.stock.houses" :selected="selectedHouseId" :selected-pen="selectedPenId" @select="selectPick"/>
          <div class="ds-center-detail" v-if="selectedPen && selectedHouse">
            <div class="ds-selected-name"><strong>{{selectedPen.name}}</strong><span>{{selectedHouse.name}} · {{selectedPen.code}} · {{penStatusLabel(selectedPen)}}</span></div>
            <div><b>{{penLabel(selectedPen)}}</b><span>账面头数</span></div><div><b>{{selectedPen.status==="ENABLED"?"启用":"停用"}}</b><span>档案状态</span></div><div><b :class="{attention:selectedPen.activeIncidentCount}">{{num(selectedPen.activeIncidentCount)}}</b><span>待处理异常</span></div><ElButton :icon="actionIcon.grid" link @click="open('pens',selectedPen.id)">栏位明细 →</ElButton></div>
<div class="ds-center-detail" v-else-if="selectedHouse">
            <div class="ds-selected-name"><strong>{{selectedHouse.name}}</strong><span>{{selectedHouse.code}} · {{houseStatusLabel(selectedHouse)}}</span></div>
            <div><b>{{num(selectedHouse.stockCount)}}</b><span>账面头数</span></div><div><b>{{num(selectedHouse.recordedPenCount)}}/{{num(selectedHouse.penCount)}}</b><span>已登记栏位</span></div><div><b :class="{attention:selectedHouse.activeIncidentCount}">{{num(selectedHouse.activeIncidentCount)}}</b><span>待处理异常</span></div>
            <ElButton :icon="actionIcon.building" link @click="open('houses',selectedHouse.id)">场舍明细 →</ElButton>
          </div>
          <div class="ds-center-detail" v-else>
            <div class="ds-selected-name"><strong>全场概览</strong><span>点击场舍或下拉列表定位</span></div>
            <div><b>{{num(snapshot.stock.recordedPenCount)}}</b><span>有账面记录</span></div><div><b>{{num(snapshot.stock.unrecordedPenCount)}}</b><span>未登记存栏</span></div><div><b>{{num(snapshot.stock.batchCount)}}</b><span>活跃批次</span></div>
            <ElButton :icon="actionIcon.cube" link @click="open('smart-farm')">三维猪场 →</ElButton>
          </div>
        </section>
        <aside class="ds-column ds-right">
          <section class="ds-panel ds-health">
            <div class="ds-panel-title"><h2>异常动态</h2><ElButton :icon="actionIcon.report" link @click="open('incidents')">异常上报 →</ElButton></div>
            <ScreenRing :segments="[{label:'高优先级',count:snapshot.health.highPriorityCount,tone:'#ffbb61'},{label:'其他活跃',count:Math.max(0,snapshot.health.activeIncidentCount-snapshot.health.highPriorityCount),tone:'#37c7fb'}]" :center="num(snapshot.health.activeIncidentCount)" caption="活跃异常"/>
            <div class="ds-inline-stat ds-risk-stat"><div><b>{{num(snapshot.health.reportedInPeriod)}}</b><span>周期内上报</span></div><div><b>{{num(snapshot.health.unknownAffectedCount)}}</b><span>影响头数未知</span></div><div><b>{{num(snapshot.health.closedInPeriod)}}</b><span>周期内关闭</span></div></div>
            <div class="ds-list-heading"><span>最近活跃异常</span><small>{{snapshot.health.recentActive.length}} 条{{snapshot.health.recentActive.length>3?" · 滚动查看":""}}</small></div><div v-if="snapshot.health.recentActive.length" class="ds-incident-feed" aria-label="最近活跃异常">
              <div v-for="a in snapshot.health.recentActive" :key="a.id" :class="{'feed-selected':selectedHouseId===a.houseId}" class="ds-feed-row">
                <div><strong>{{a.houseName}} / {{a.penName}}</strong><span>{{incidentStatus(a.state)}} · {{incidentPriority(a.priority)}}优先级 · {{a.countUnknown?'头数未知':num(a.affectedCount)+' 头'}}</span><small>{{formatTime(a.occurredAt)}} · {{a.batchCode||'未关联批次'}}</small></div>
                <ElButton :icon="actionIcon.view" link :aria-label="'查看异常 '+a.id.slice(0,8)" @click="open('incidents',a.id)">查看 →</ElButton>
              </div>
            </div>
            <p v-else class="ds-no-record"><span class="ds-online-dot"/>当前暂无待处理异常记录，不代表现场无风险。</p>
          </section>
          <section class="ds-panel ds-cases">
            <div class="ds-panel-title"><h2>病例诊疗流程</h2><span class="ds-label">只读汇总</span></div>
            <div class="ds-case-summary"><strong>{{num(snapshot.cases.openCount)}}</strong><span>在办病例</span><span>周期新增 <b>{{num(snapshot.cases.openedInPeriod)}}</b> / 结案 <b>{{num(snapshot.cases.closedInPeriod)}}</b></span></div>
            <div class="ds-phase-rows" aria-label="实际病例阶段">
              <div v-for="p in snapshot.cases.phaseCounts" :key="p.phase"><span>{{phaseLabel(p.phase)}}</span><i><s :style="{width:(p.count/Math.max(1,...snapshot.cases.phaseCounts.map(v=>v.count))*100)+'%'}"/></i><b>{{num(p.count)}}</b></div>
            </div>
          </section>
          <section class="ds-panel ds-medicine">
            <div class="ds-panel-title"><h2>药品库存</h2><ElButton :icon="actionIcon.history" link @click="open('medicineStock')">库存台账 →</ElButton></div>
            <div class="ds-inline-stat"><div><b>{{num(snapshot.medicine.inStockLotCount)}}</b><span>在库批次</span></div><div><b :class="{attention:snapshot.medicine.expiringLotCount}">{{num(snapshot.medicine.expiringLotCount)}}</b><span>30日近效期</span></div><div><b :class="{attention:snapshot.medicine.expiredLotCount}">{{num(snapshot.medicine.expiredLotCount)}}</b><span>已过效期</span></div></div>
            <div class="ds-track-label"><span>在库 / 全部批次</span><b>{{num(snapshot.medicine.inStockLotCount)}} / {{num(snapshot.medicine.lotCount)}}</b></div><div class="ds-progress"><i :style="{width:rateWidth(snapshot.medicine.lotCount?snapshot.medicine.inStockLotCount/snapshot.medicine.lotCount*100:null)}"/></div><div class="ds-list-heading"><span>单位账面余额</span><small>不同单位不加总</small></div><div class="ds-unit-list"><div v-for="u in snapshot.medicine.byUnit" :key="u.unit"><span>{{u.unit}} · {{u.lotCount}} 批</span><strong>{{num(u.balance,3)}}</strong></div><span v-if="!snapshot.medicine.byUnit.length">暂无药品库存记录</span></div>
            <p class="ds-note">效期未知 {{num(snapshot.medicine.unknownExpiryLotCount)}} 批 · 周期流水 {{num(snapshot.medicine.movementsInPeriod)}} 条；库存按单位分别统计。</p>
          </section>
        </aside>
      </div>
      <section class="ds-trends" aria-label="真实业务趋势">
        <article class="ds-panel"><div class="ds-panel-title"><h2>异常上报与关闭趋势</h2><span class="ds-label">按日 · 条</span></div><ScreenTrend title="异常上报与关闭趋势" :days="dateLabels" :series="healthSeries"/></article>
        <article class="ds-panel"><div class="ds-panel-title"><h2>巡检任务执行趋势</h2><span class="ds-label">按日 · 项</span></div><ScreenTrend title="巡检任务执行趋势" :days="dateLabels" :series="inspectionSeries"/></article>
        <article class="ds-panel"><div class="ds-panel-title"><h2>病例新增与结案趋势</h2><span class="ds-label">按日 · 例</span></div><ScreenTrend title="病例新增与结案趋势" :days="dateLabels" :series="caseSeries"/></article>
      </section>
      <footer class="ds-footer"><span>数据来源：场舍档案、批次存栏、健康巡检、异常上报、防疫计划、病例与药品台账</span><span>业务统计视图 · 未接入 IoT · 不替代现场核验及兽医专业诊断</span></footer>
    </main>
  </div>
</template>
