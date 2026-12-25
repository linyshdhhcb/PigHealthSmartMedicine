<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { ElAlert, ElButton, ElEmpty, ElOption, ElSelect, ElSkeleton, ElTooltip } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { ArrowLeft01Icon, Maximize01Icon, Minimize01Icon, Refresh01Icon } from '@hugeicons/core-free-icons'
import { useSession } from '@/stores/session'
import { err } from '@/shared/utils/format'
import ScreenCampus from './ScreenCampus.vue'
import ScreenTrend from './ScreenTrend.vue'
import { formatNumber as num, rateLabel, rateWidth, houseStatusLabel, incidentPriority, incidentStatus, phaseLabel, validateScreen, type ScreenDays, type ScreenSnapshot } from './model'
import './screen-tokens.css'
import './screen-layout.css'
const emit=defineEmits<{open:[key:string,target?:string]}>()
const s=useSession(),root=ref<HTMLElement>(),days=ref<ScreenDays>(7),snapshot=shallowRef<ScreenSnapshot>()
const selectedHouseId=ref(''),loading=ref(false),refreshing=ref(false),error=ref(''),fullscreen=ref(false),fullscreenError=ref('')
const scope=computed(()=>s.restoreState==='ready'&&s.farm&&s.manager&&s.me?
 [s.me.user.sessionId,s.me.user.contextVersion,s.farm.id,JSON.stringify(s.me.bindings)].join('|'):'')
const selectedHouse=computed(()=>snapshot.value?.stock.houses.find(h=>h.id===selectedHouseId.value))
const formatTime=(v:string|undefined)=>{if(!v)return '—';try{return new Intl.DateTimeFormat('zh-CN',{timeZone:snapshot.value?.farm.timezone,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false}).format(new Date(v))}catch{return '—'}}
const dateLabels=computed(()=>snapshot.value?.trend.map(d=>d.day)??[])
const healthSeries=computed(()=>[{name:'异常上报',tone:'attention' as const,values:snapshot.value?.trend.map(d=>d.reportedIncidents)??[]},{name:'关闭异常',tone:'secondary' as const,values:snapshot.value?.trend.map(d=>d.closedIncidents)??[]}])
const inspectionSeries=computed(()=>[{name:'到期任务',tone:'secondary' as const,values:snapshot.value?.trend.map(d=>d.inspectionDue)??[]},{name:'已完成',tone:'primary' as const,values:snapshot.value?.trend.map(d=>d.inspectionDone)??[]}])
const caseSeries=computed(()=>[{name:'新增病例',tone:'primary' as const,values:snapshot.value?.trend.map(d=>d.newCases)??[]},{name:'结案病例',tone:'secondary' as const,values:snapshot.value?.trend.map(d=>d.closedCases)??[]}])
let alive=true,generation=0,pending=false
function reset(){generation++;pending=false;snapshot.value=undefined;selectedHouseId.value='';loading.value=false;refreshing.value=false;error.value=''}
async function refresh(){
 const current=scope.value,farmId=s.farm?.id,period=days.value
 if(!alive||!current||!farmId||pending)return
 const ticket=++generation
 pending=true;loading.value=!snapshot.value;refreshing.value=true;error.value=''
 try{
  const result=validateScreen(await s.api('/farms/'+farmId+'/digital-screen?days='+period),farmId,period)
  if(!alive||scope.value!==current||generation!==ticket)return
  snapshot.value=result
  if(selectedHouseId.value&&!result.stock.houses.some(h=>h.id===selectedHouseId.value))selectedHouseId.value=''
 }catch(e){
  if(alive&&scope.value===current&&generation===ticket){snapshot.value=undefined;selectedHouseId.value='';error.value=err(e)}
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
function selectHouse(id:string){selectedHouseId.value=id}
const kpis=computed(()=>snapshot.value?[
 {name:'当前账面存栏',value:num(snapshot.value.stock.stockCount),unit:'头',hint:snapshot.value.stock.batchCount+' 个活跃存栏批次 · '+snapshot.value.stock.unrecordedPenCount+' 栏未登记',tone:'accent'},
 {name:'待处理异常',value:num(snapshot.value.health.activeIncidentCount),unit:'条',hint:'高优先级 '+snapshot.value.health.highPriorityCount+' 条',tone:snapshot.value.health.activeIncidentCount?'warning':'normal'},
 {name:'巡检任务完成率',value:rateLabel(snapshot.value.inspection.completionRate),unit:'',hint:snapshot.value.inspection.due?num(snapshot.value.inspection.done)+' / '+num(snapshot.value.inspection.due)+' 项到期':'周期内暂无到期巡检',tone:'normal'},
 {name:'防疫计划完成率',value:rateLabel(snapshot.value.prevention.completionRate),unit:'',hint:snapshot.value.prevention.targetCount?num(snapshot.value.prevention.completedCount)+' / '+num(snapshot.value.prevention.targetCount)+' 计划头次':'周期内暂无到期计划头次',tone:'normal'}
]:[])
</script>
<template>
  <div ref="root" class="digital-screen" :aria-busy="loading||refreshing">
    <header class="ds-header">
      <div class="ds-site">
        <img src="/icons/farm.svg" alt="" width="42" height="42"/>
        <div><strong>牧知 <span>MuZhi</span></strong><small>{{snapshot?.farm.name||s.farm?.name||'当前猪场'}}</small></div>
      </div>
      <div class="ds-title"><h1>智慧养殖数字驾驶舱</h1><span>存栏 · 健康 · 生产 · 防疫 · 医药</span></div>
      <div class="ds-header-actions">
        <ElSelect v-model="days" aria-label="统计周期" class="ds-period" :teleported="false">
          <ElOption :value="7" label="近 7 日"/><ElOption :value="14" label="近 14 日"/><ElOption :value="30" label="近 30 日"/>
        </ElSelect>
        <ElTooltip content="刷新业务快照" placement="bottom" :teleported="false"><ElButton :loading="refreshing" aria-label="刷新业务快照" @click="refresh"><HugeiconsIcon :icon="Refresh01Icon" :size="18"/></ElButton></ElTooltip>
        <ElButton aria-label="切换全屏" @click="toggleFullscreen"><HugeiconsIcon :icon="fullscreen?Minimize01Icon:Maximize01Icon" :size="17"/><span>{{fullscreen?'还原':'全屏'}}</span></ElButton>
        <ElButton class="ds-exit" @click="open('dashboard')"><HugeiconsIcon :icon="ArrowLeft01Icon" :size="17"/>退出大屏</ElButton>
      </div>
    </header>
    <ElAlert v-if="fullscreenError" class="ds-alert" :title="fullscreenError" type="info" @close="fullscreenError=''"/>
    <main v-if="loading && !snapshot" class="ds-state" aria-live="polite">
      <h2>正在获取猪场业务快照</h2><p>验证当前空间权限并读取一致的业务统计。</p><ElSkeleton :rows="8" animated/>
    </main>
    <main v-else-if="error" class="ds-state" role="alert">
      <h2>本次快照无法加载</h2><p>{{error}}，未显示过期或模拟指标。</p><ElButton type="primary" @click="refresh">重新获取数据</ElButton>
    </main>
    <main v-else-if="!snapshot" class="ds-state"><ElEmpty description="当前空间无智慧养殖大屏查看权限"/><ElButton @click="open('dashboard')">返回工作台</ElButton></main>
    <main v-else class="ds-main" data-digital-screen="ready">
      <div class="ds-meta"><div><span class="ds-online-dot"/>业务快照 · 只读统计 <span class="ds-meta-sep">|</span> {{snapshot.window.from}} 至 {{snapshot.window.to}}</div><div>刷新于 {{formatTime(snapshot.asOf)}} <span class="ds-meta-sep">·</span> 每 30 秒更新</div></div>
      <section class="ds-kpis" aria-label="关键业务指标">
        <article v-for="k in kpis" :key="k.name" :class="'kpi-'+k.tone">
          <div class="ds-kpi-name">{{k.name}}</div><div class="ds-kpi-value"><strong>{{k.value}}</strong><span v-if="k.unit">{{k.unit}}</span></div><p>{{k.hint}}</p>
        </article>
      </section>
      <div class="ds-middle">
        <aside class="ds-column ds-left">
          <section class="ds-panel ds-stock">
            <div class="ds-panel-title"><h2>养殖基础档案</h2><ElButton link @click="open('houses')">场舍档案 →</ElButton></div>
            <div class="ds-inventory-grid">
              <div><strong>{{num(snapshot.stock.houseCount)}}</strong><span>场舍 · {{snapshot.stock.enabledHouseCount}} 启用</span></div>
              <div><strong>{{num(snapshot.stock.penCount)}}</strong><span>栏位 · {{snapshot.stock.enabledPenCount}} 启用</span></div>
            </div>
            <div class="ds-track-label"><span>存栏账面记录</span><b>{{num(snapshot.stock.recordedPenCount)}} / {{num(snapshot.stock.penCount)}} 栏</b></div>
            <div class="ds-progress" role="meter" aria-label="有账面记录栏位" :aria-valuemin="0" :aria-valuemax="Math.max(1,snapshot.stock.penCount)" :aria-valuenow="snapshot.stock.recordedPenCount"><i :style="{width:rateWidth(snapshot.stock.penCount?snapshot.stock.recordedPenCount/snapshot.stock.penCount*100:null)}"/></div>
            <p class="ds-note">{{num(snapshot.stock.unrecordedPenCount)}} 栏未登记存栏，未登记不等于现场确认空栏。</p>
          </section>
          <section class="ds-panel ds-inspection">
            <div class="ds-panel-title"><h2>健康巡检进度</h2><ElButton link @click="open('inspection')">巡检任务 →</ElButton></div>
            <div class="ds-stat-quad">
              <div><b>{{num(snapshot.inspection.due)}}</b><span>周期内到期</span></div>
              <div><b>{{num(snapshot.inspection.done)}}</b><span>已完成</span></div>
              <div><b>{{num(snapshot.inspection.timely)}}</b><span>按时完成</span></div>
              <div><b :class="{attention:snapshot.inspection.overdue}">{{num(snapshot.inspection.overdue)}}</b><span>逾期未完成</span></div>
            </div>
            <div class="ds-track-label"><span>按时完成率</span><b>{{rateLabel(snapshot.inspection.timelyRate)}}</b></div>
            <div class="ds-progress"><i :style="{width:rateWidth(snapshot.inspection.timelyRate)}"/></div>
            <p v-if="snapshot.inspection.due===0" class="ds-note">本周期无到期巡检任务，完成率不适用。</p>
          </section>
          <section class="ds-panel ds-prevention">
            <div class="ds-panel-title"><h2>防疫计划执行</h2><ElButton link @click="open('prevention')">防疫计划 →</ElButton></div>
            <div class="ds-inline-stat"><div><b>{{num(snapshot.prevention.activePlans)}}</b><span>执行中计划</span></div><div><b>{{num(snapshot.prevention.activeTargets)}}</b><span>待执行目标</span></div><div><b :class="{attention:snapshot.prevention.overdueTargets}">{{num(snapshot.prevention.overdueTargets)}}</b><span>逾期目标</span></div></div>
            <div class="ds-track-label"><span>周期计划头次</span><b>{{num(snapshot.prevention.completedCount)}} / {{num(snapshot.prevention.targetCount)}}</b></div>
            <div class="ds-progress"><i :style="{width:rateWidth(snapshot.prevention.completionRate)}"/></div>
            <p class="ds-note">计划执行统计，不等同于实际免疫覆盖率。</p>
          </section>
        </aside>
        <section class="ds-panel ds-center">
          <div class="ds-panel-title ds-center-heading"><div><h2>场区运营图谱</h2><p>当前登记的 {{num(snapshot.stock.houseCount)}} 栋场舍 · {{num(snapshot.stock.penCount)}} 个栏位</p></div><ElSelect v-model="selectedHouseId" class="ds-house-select" aria-label="定位场舍" placeholder="全场概览" :teleported="false">
            <ElOption value="" label="全场概览"/><ElOption v-for="h in snapshot.stock.houses" :key="h.id" :value="h.id" :label="h.name+' · '+h.code"/>
          </ElSelect></div>
          <ScreenCampus :houses="snapshot.stock.houses" :selected="selectedHouseId" @select="selectHouse"/>
          <div class="ds-center-detail" v-if="selectedHouse">
            <div class="ds-selected-name"><strong>{{selectedHouse.name}}</strong><span>{{selectedHouse.code}} · {{houseStatusLabel(selectedHouse)}}</span></div>
            <div><b>{{num(selectedHouse.stockCount)}}</b><span>账面头数</span></div><div><b>{{num(selectedHouse.recordedPenCount)}}/{{num(selectedHouse.penCount)}}</b><span>已登记栏位</span></div><div><b :class="{attention:selectedHouse.activeIncidentCount}">{{num(selectedHouse.activeIncidentCount)}}</b><span>待处理异常</span></div>
            <ElButton link @click="open('houses',selectedHouse.id)">场舍明细 →</ElButton>
          </div>
          <div class="ds-center-detail" v-else>
            <div class="ds-selected-name"><strong>全场概览</strong><span>点击场舍或下拉列表定位</span></div>
            <div><b>{{num(snapshot.stock.recordedPenCount)}}</b><span>有账面记录</span></div><div><b>{{num(snapshot.stock.unrecordedPenCount)}}</b><span>未登记存栏</span></div><div><b>{{num(snapshot.stock.batchCount)}}</b><span>活跃批次</span></div>
            <ElButton link @click="open('smart-farm')">三维猪场 →</ElButton>
          </div>
        </section>
        <aside class="ds-column ds-right">
          <section class="ds-panel ds-health">
            <div class="ds-panel-title"><h2>异常动态</h2><ElButton link @click="open('incidents')">异常上报 →</ElButton></div>
            <div class="ds-inline-stat ds-risk-stat"><div><b :class="{attention:snapshot.health.highPriorityCount}">{{num(snapshot.health.highPriorityCount)}}</b><span>高优先级</span></div><div><b>{{num(snapshot.health.unknownAffectedCount)}}</b><span>影响头数未知</span></div><div><b>{{num(snapshot.health.closedInPeriod)}}</b><span>周期内关闭</span></div></div>
            <div v-if="snapshot.health.recentActive.length" class="ds-incident-feed" aria-label="最近活跃异常">
              <div v-for="a in snapshot.health.recentActive" :key="a.id" :class="{'feed-selected':selectedHouseId===a.houseId}" class="ds-feed-row">
                <div><strong>{{a.houseName}} / {{a.penName}}</strong><span>{{incidentStatus(a.state)}} · {{incidentPriority(a.priority)}}优先级 · {{a.countUnknown?'头数未知':num(a.affectedCount)+' 头'}}</span></div>
                <ElButton link :aria-label="'查看异常 '+a.id.slice(0,8)" @click="open('incidents',a.id)">查看 →</ElButton>
              </div>
            </div>
            <p v-else class="ds-no-record"><span class="ds-online-dot"/>当前暂无待处理异常记录。</p>
          </section>
          <section class="ds-panel ds-cases">
            <div class="ds-panel-title"><h2>病例诊疗流程</h2><span class="ds-label">只读汇总</span></div>
            <div class="ds-case-summary"><strong>{{num(snapshot.cases.openCount)}}</strong><span>在办病例</span><span>周期新增 <b>{{num(snapshot.cases.openedInPeriod)}}</b> / 结案 <b>{{num(snapshot.cases.closedInPeriod)}}</b></span></div>
            <div class="ds-phase-rows" aria-label="实际病例阶段">
              <div v-for="p in snapshot.cases.phaseCounts" :key="p.phase"><span>{{phaseLabel(p.phase)}}</span><i><s :style="{width:(p.count/Math.max(1,...snapshot.cases.phaseCounts.map(v=>v.count))*100)+'%'}"/></i><b>{{num(p.count)}}</b></div>
            </div>
          </section>
          <section class="ds-panel ds-medicine">
            <div class="ds-panel-title"><h2>药品库存</h2><ElButton link @click="open('medicineStock')">库存台账 →</ElButton></div>
            <div class="ds-inline-stat"><div><b>{{num(snapshot.medicine.inStockLotCount)}}</b><span>在库批次</span></div><div><b :class="{attention:snapshot.medicine.expiringLotCount}">{{num(snapshot.medicine.expiringLotCount)}}</b><span>30日近效期</span></div><div><b :class="{attention:snapshot.medicine.expiredLotCount}">{{num(snapshot.medicine.expiredLotCount)}}</b><span>已过效期</span></div></div>
            <div class="ds-unit-list"><span v-for="u in snapshot.medicine.byUnit" :key="u.unit">{{u.unit}} <strong>{{num(u.balance,3)}}</strong></span><span v-if="!snapshot.medicine.byUnit.length">暂无药品库存记录</span></div>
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
