<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import { Analytics01Icon, ChartLineData01Icon, PieChartIcon, StopWatchIcon } from '@hugeicons/core-free-icons'
import { ElAlert, ElButton, ElEmpty, ElOption, ElPagination, ElRadioButton, ElRadioGroup, ElSelect, ElSkeleton,
  ElTable,ElTableColumn,ElTag } from 'element-plus'
import { init,use,type ECharts } from 'echarts/core'
import { BarChart,LineChart } from 'echarts/charts'
import { LegendComponent, GridComponent, TooltipComponent, DataZoomComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { useSession } from '@/stores/session'
import { err } from '@/shared/utils/format'
import ReportExport from './ReportExport.vue'
import { groups,diseaseStates,percent,duration,total,type Group,type Snapshot } from './analytics-model'
use([BarChart,LineChart,LegendComponent,GridComponent,TooltipComponent,DataZoomComponent,CanvasRenderer])
const props=defineProps<{from:string;to:string;house:string}>()
const s=useSession(), pen=ref(''), data=ref<Snapshot>(), error=ref(''), busy=ref(false)
const mode=ref<Group>('incidents'), host=ref<HTMLElement>(), page=ref(1), diseasePage=ref(1), diseaseFilter=ref('')
let chart:ECharts|undefined,observer:ResizeObserver|undefined,generation=0
const rows=computed(()=>data.value?.daily.slice((page.value-1)*10,page.value*10)||[])
const diseaseRows=computed(()=>data.value?.diseases.filter(d=>!diseaseFilter.value||d.classification===diseaseFilter.value)||[])
const listedDiseases=computed(()=>diseaseRows.value.slice((diseasePage.value-1)*8,diseasePage.value*8))
const summary=computed(()=>{
  const days=data.value?.daily||[]
  return {reported:total(days,'incidentReported'),due:total(days,'inspectionDue'),done:total(days,'inspectionDone'),
    timely:total(days,'inspectionTimely'),rounds:total(days,'roundOpened'),
    preventionDue:total(days,'preventionDue'),preventionDone:total(days,'preventionCompleted')}
})
const diseaseTotal=computed(()=>data.value?.diseases.reduce((a,d)=>a+d.count,0)||0)
const rankings=computed(()=>{
  const buckets=new Map<string,{name:string;category:string;confirmed:number;suspected:number;other:number;total:number}>()
  for(const d of data.value?.diseases||[]){
    const name=d.disease||'未登记或已撤回',category=d.category||'未归类'
    const key=JSON.stringify([category,name]);const row=buckets.get(key)||{name,category,confirmed:0,suspected:0,other:0,total:0}
    if(d.classification==='CONFIRMED')row.confirmed+=d.count
    else if(d.classification==='SUSPECTED')row.suspected+=d.count
    else row.other+=d.count
    row.total+=d.count;buckets.set(key,row)
  }
  return [...buckets.values()].sort((a,b)=>b.total-a.total||a.name.localeCompare(b.name,'zh-CN')).slice(0,8)
})
const confirmed=computed(()=>data.value?.diseases.filter(d=>d.classification==='CONFIRMED').reduce((n,d)=>n+d.count,0)||0)
const suspected=computed(()=>data.value?.diseases.filter(d=>d.classification==='SUSPECTED').reduce((n,d)=>n+d.count,0)||0)
const remaining=computed(()=>diseaseTotal.value-confirmed.value-suspected.value)
const efficiencyLabel:Record<string,string>={ACCEPTANCE:'异常首次接诊',INCIDENT_CLOSURE:'异常关闭',ROUND_CLOSURE:'诊疗轮次关闭'}
const groupName:Record<Group,string>={incidents:'异常',inspections:'巡检',rounds:'病例轮次',prevention:'防疫'}
const explanation:Record<Group,string>={
  incidents:'上报按接收日，已接诊是同批上报截至查询的结果；关闭按关闭日期，非同一队列。',
  inspections:'有效到期任务按截止日统计，完成状态截至查询，按时完成须不晚于截止时刻。',
  rounds:'按实际开轮与关轮日期分别统计；重开病例属于新一轮。',
  prevention:'已到期有效目标的计划头次与截至查询完成头次，不是去重猪只数。'
}
const color=['#087863','#4c83bf','#d0832d']
function render() {
  if(!chart||!data.value)return
  const selected=groups[mode.value], days=data.value.daily, label=getComputedStyle(document.documentElement)
    .getPropertyValue('--el-text-color-regular').trim()||'#445b62'
  chart.setOption({animationDuration:250,color,textStyle:{color:label,fontFamily:'inherit'},
    tooltip:{trigger:'axis',confine:true,valueFormatter:(v:unknown)=>String(v)},
    legend:{top:4,textStyle:{color:label}},
    grid:{left:14,right:16,top:48,bottom:days.length>30?50:24,containLabel:true},
    xAxis:{type:'category',axisLabel:{formatter:(v:string)=>v.slice(5),color:label},data:days.map(d=>d.day)},
    yAxis:{type:'value',min:0,minInterval:1,axisLabel:{color:label},splitLine:{lineStyle:{color:'rgba(120,145,150,.24)'}}},
    dataZoom:days.length>30?[{type:'slider',height:18,bottom:4}]:[],
    series:selected.map(([name,key])=>({name,type:'line',data:days.map(d=>d[key]),symbol:'circle',
      showSymbol:days.length<=30,lineStyle:{width:2.5},connectNulls:false}))
  },true)
}
function dispose() {observer?.disconnect();observer=undefined;chart?.dispose();chart=undefined}
async function mountChart() {
  await nextTick()
  if(!host.value||chart)return
  chart=init(host.value);observer=new ResizeObserver(()=>chart?.resize());observer.observe(host.value);render()
}
async function load() {
  const start=++generation
  busy.value=true;error.value='';data.value=undefined;dispose()
  const q=new URLSearchParams({from:props.from,to:props.to})
  if(props.house)q.set('houseId',props.house)
  if(pen.value)q.set('penId',pen.value)
  try {
    const result=await s.api<Snapshot>(s.base+'/reports/advanced?'+q)
    if(start!==generation)return
    data.value=result;page.value=1;diseasePage.value=1
    await mountChart()
  } catch(e) {if(start===generation)error.value=err(e)}
  finally {if(start===generation)busy.value=false}
}
const availablePens=ref<Snapshot['pens']>([])
watch(data,v=>{if(v)availablePens.value=v.pens})
watch(()=>[props.from,props.to,props.house],()=>{pen.value='';availablePens.value=[];void load()})
watch(mode,render)
watch(diseaseFilter,()=>{diseasePage.value=1})
onMounted(load)
onUnmounted(()=>{generation++;dispose()})
</script>
<template>
  <section class="mz-list-surface analytics" aria-label="高级健康分析">
    <header class="analytics-header">
      <div><h2 class="mz-section-title"><HugeiconsIcon :icon="Analytics01Icon" :size="18" aria-hidden="true" />健康运营分析</h2><p>当前选定日期与场舍 · 按猪场当地日统计</p></div>
      <div class="analytics-actions">
        <ElSelect v-model="pen" clearable filterable placeholder="全部栏位" aria-label="分析栏位"
           :disabled="busy" @change="load" class="pen-select">
          <ElOption v-for="p in availablePens" :key="p.id" :label="p.house+' / '+p.name+' · '+p.code" :value="p.id"/>
        </ElSelect>
        <ElButton :loading="busy" @click="load">刷新分析</ElButton>
        <ReportExport v-if="data" :filters="{advanced:{from:data.from,to:data.to,houseId:data.houseId,penId:data.penId}}" />
      </div>
    </header>
    <ElAlert v-if="error" type="error" :title="error" :closable="false" show-icon />
    <ElSkeleton v-if="busy&&!data" :rows="6" animated />
    <template v-if="data">
      <div class="period">{{data.from}} 至 {{data.to}} · {{data.timezone}} · 截至 {{new Date(data.asOf).toLocaleString('zh-CN',{timeZone:data.timezone,hour12:false})}}</div>
      <div class="overview">
        <article><span>去重异常上报</span><strong>{{summary.reported}} <small>条</small></strong><p>按实际接收日</p></article>
        <article><span>巡检按时完成率</span><strong>{{percent(summary.timely,summary.due)}}</strong><p>{{summary.timely}} / {{summary.due}} 个到期任务</p></article>
        <article><span>新开诊疗轮次</span><strong>{{summary.rounds}} <small>轮</small></strong><p>包括重新开启的诊疗轮次</p></article>
        <article><span>防疫计划完成率</span><strong>{{percent(summary.preventionDone,summary.preventionDue)}}</strong><p>{{summary.preventionDone}} / {{summary.preventionDue}} 到期计划头次</p></article>
      </div>
      <section class="analytics-section">
        <div class="section-head"><div><h3 class="mz-section-title"><HugeiconsIcon :icon="ChartLineData01Icon" :size="18" aria-hidden="true" />每日健康趋势</h3><p>{{explanation[mode]}}</p></div>
          <ElRadioGroup v-model="mode" size="small">
            <ElRadioButton v-for="(name,key) in groupName" :key="key" :value="key">{{name}}</ElRadioButton>
          </ElRadioGroup>
        </div>
        <div ref="host" class="trend-chart" role="img" :aria-label="groupName[mode]+'每日健康趋势，下方提供同数据明细'"></div>
        <ElTable :data="rows" size="small" aria-label="每日健康指标">
          <ElTableColumn prop="day" label="日期" min-width="108" />
          <ElTableColumn v-for="[name,key] in groups[mode]" :key="key" :prop="key" :label="name" min-width="110" align="right" />
        </ElTable>
        <ElPagination v-model:current-page="page" :page-size="10" hide-on-single-page size="small"
          layout="prev,pager,next" :pager-count="5" :total="data.daily.length"/>
      </section>
      <section class="analytics-section">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="PieChartIcon" :size="18" aria-hidden="true" />主要疾病分布</h3>
        <p>所选期新开诊疗轮次 · 只统计责任兽医明确登记的主要疾病。未登记、撤回或专业确认依据变更，不计入确认数。</p>
        <div class="disease-metrics">
          <article><span>专业确认</span><strong>{{confirmed}}</strong><span>{{percent(confirmed,diseaseTotal)}} · 轮次</span></article>
          <article><span>疑似</span><strong>{{suspected}}</strong><span>{{percent(suspected,diseaseTotal)}} · 轮次</span></article>
          <article><span>未登记 / 撤回 / 待核对</span><strong>{{remaining}}</strong><span>{{percent(remaining,diseaseTotal)}} · 轮次</span></article>
        </div>
        <div v-if="diseaseTotal" class="disease-bar" aria-label="专业确认、疑似、未确认轮次占比">
          <span :style="{flex:confirmed,background:'#087863'}"></span>
          <span :style="{flex:suspected,background:'#d0832d'}"></span>
          <span :style="{flex:remaining,background:'#8298a0'}"></span>
        </div>
        <div v-if="rankings.length" class="disease-ranking" aria-label="主要疾病按轮次分布">
          <div class="rank-caption"><strong>主要疾病 · 前 8 组</strong><span>长度按当前组最大轮次数归一，完整数据见下表</span></div>
          <div v-for="r in rankings" :key="r.category+r.name" class="rank-row">
            <div><strong>{{r.name}}</strong><span>{{r.category}}</span></div>
            <div class="rank-track" :aria-label="r.name+'，专业确认'+r.confirmed+'，疑似'+r.suspected+'，其他'+r.other">
              <div :style="{width:100*r.total/Math.max(1,rankings[0]?.total||0)+'%'}">
                <span v-if="r.confirmed" :style="{flex:r.confirmed,background:'#087863'}"></span>
                <span v-if="r.suspected" :style="{flex:r.suspected,background:'#d0832d'}"></span>
                <span v-if="r.other" :style="{flex:r.other,background:'#8298a0'}"></span>
              </div>
            </div><strong>{{r.total}} 轮</strong>
          </div>
        </div>
        <div class="section-head disease-toolbar"><span>主要疾病登记明细（汇总，不含病例正文）</span>
          <ElSelect v-model="diseaseFilter" clearable placeholder="全部分类状态" aria-label="筛选疾病登记状态">
            <ElOption v-for="(label,key) in diseaseStates" :key="key" :label="label" :value="key"/>
          </ElSelect>
        </div>
        <ElEmpty v-if="!diseaseRows.length" description="当前筛选下无诊疗轮次登记" :image-size="72"/>
        <ElTable v-else :data="listedDiseases" aria-label="疾病分布">
          <ElTableColumn prop="category" label="疾病类别" min-width="115"><template #default="{row}">{{row.category||'—'}}</template></ElTableColumn>
          <ElTableColumn prop="disease" label="主要疾病" min-width="140"><template #default="{row}">{{row.disease||'—'}}</template></ElTableColumn>
          <ElTableColumn label="登记状态" min-width="125"><template #default="{row}"><ElTag
            :type="row.classification==='CONFIRMED'?'success':row.classification==='SUSPECTED'?'warning':'info'">
            {{diseaseStates[row.classification]||row.classification}}</ElTag></template></ElTableColumn>
          <ElTableColumn prop="count" label="轮次" width="80" align="right"/>
        </ElTable>
        <ElPagination v-model:current-page="diseasePage" size="small" :page-size="8" hide-on-single-page
          layout="prev,pager,next" :pager-count="5" :total="diseaseRows.length"/>
      </section>
      <section class="analytics-section">
        <h3 class="mz-section-title"><HugeiconsIcon :icon="StopWatchIcon" :size="18" aria-hidden="true" />处置效率</h3>
        <p>以报告期内收到的异常或开启的轮次为队列，完成数为截至查询状态。耗时仅纳入完成且时间合法的样本；没有样本时不生成耗时。</p>
        <div class="efficiency-grid">
          <article v-for="e in data.efficiency" :key="e.metric">
            <h4>{{efficiencyLabel[e.metric]}}</h4>
            <strong>{{percent(e.completed,e.population)}}</strong>
            <span>{{e.completed}} / {{e.population}} · 已完成 / 队列</span>
            <div class="progress"><span :style="{width:e.population?100*e.completed/e.population+'%':'0%'}"></span></div>
            <dl><div><dt>中位耗时</dt><dd>{{duration(e.medianSeconds)}}</dd></div><div><dt>P90 耗时</dt><dd>{{duration(e.p90Seconds)}}</dd></div></dl>
            <p>有效耗时样本：{{e.durationSamples}}<span v-if="e.completed>e.durationSamples"> · 部分完成记录时间不可用</span></p>
          </article>
        </div>
      </section>
      <dl class="mz-detail-note scope-notes">
        <div><dt>病例去重</dt><dd>按关联的历史或当前异常记录筛选场舍、栏位。同一轮次只计一次，跨栏病例请勿按栏位累加。</dd></div>
        <div><dt>统计范围</dt><dd>日期包含首尾，今天统计至查询时刻。数据来自业务登记，不能用于实时健康监测或推算发病率。</dd></div>
        <div><dt>导出范围</dt><dd>按当前日期、场舍和栏位重新汇总，包含全部疾病登记状态，不受本地状态筛选影响。</dd></div>
      </dl>
    </template>
  </section>
</template>
<style scoped>
.analytics{padding:22px;min-width:0}.analytics h2{font-size:18px;line-height:24px;margin:0;color:var(--el-text-color-primary)}
.analytics p{font-size:14px;line-height:1.6;color:var(--mz-muted);margin:6px 0 0}
.scope-notes{display:grid;gap:10px}.scope-notes div{display:grid;grid-template-columns:4em minmax(0,1fr);gap:14px}
.scope-notes dt{font-weight:500;color:var(--mz-heading)}
.analytics-header,.section-head,.analytics-actions{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}
.analytics-actions{justify-content:flex-start}.pen-select,.disease-toolbar .el-select{width:220px;max-width:100%}
.period{font-size:13px;color:var(--el-text-color-secondary);margin:16px 0 10px}
.overview,.disease-metrics,.efficiency-grid{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));border:1px solid var(--el-border-color);border-radius:8px;overflow:hidden}
.overview article,.disease-metrics article,.efficiency-grid article{padding:16px;border-right:1px solid var(--el-border-color);min-width:0}
.overview article:last-child,.disease-metrics article:last-child,.efficiency-grid article:last-child{border-right:0}
.overview span,.disease-metrics span,.efficiency-grid span{display:block;font-size:13px;color:var(--el-text-color-secondary)}
.overview strong,.efficiency-grid strong,.disease-metrics strong{display:block;font-size:29px;font-weight:600;line-height:1.4;font-variant-numeric:tabular-nums;color:var(--el-text-color-primary)}
.overview small{font-size:13px;font-weight:400}.analytics-section{margin:26px 0;padding-top:20px;border-top:1px solid var(--el-border-color-lighter);min-width:0}
.trend-chart{height:300px;width:100%;min-width:0;margin:12px 0}.analytics .el-pagination{margin-top:12px;justify-content:flex-end}
.disease-metrics,.efficiency-grid{grid-template-columns:repeat(3,minmax(0,1fr));margin-top:14px}.disease-bar,.progress{height:8px;display:flex;margin:12px 0;background:var(--el-fill-color-light);border-radius:6px;overflow:hidden}
.disease-bar span{min-width:0}
.disease-ranking{margin:18px 0 8px}.rank-caption{display:flex;gap:10px;justify-content:space-between;flex-wrap:wrap;font-size:13px;margin-bottom:8px;color:var(--el-text-color-secondary)}
.rank-row{display:grid;grid-template-columns:minmax(110px,1fr) minmax(90px,2fr) 58px;align-items:center;gap:14px;border-top:1px solid var(--el-border-color-lighter);padding:10px 0;font-size:13px}
.rank-row>div:first-child{overflow-wrap:anywhere}.rank-row strong{font-weight:500}.rank-row>div:first-child span{display:block;color:var(--el-text-color-secondary);font-size:12px}
.rank-row>strong{text-align:right;color:var(--el-text-color-secondary)}.rank-track{height:10px;background:var(--el-fill-color-light);overflow:hidden;border-radius:4px}.rank-track>div{height:100%;display:flex}.rank-track span{min-width:0}.disease-toolbar{margin:16px 0 7px;color:var(--el-text-color-secondary);font-size:13px}
.efficiency-grid h4{font-size:14px;font-weight:500;margin:0 0 6px}.progress{height:6px}.progress span{background:#087863}
.efficiency-grid dl{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px;margin:10px 0 0;font-size:13px}
.efficiency-grid dt{color:var(--el-text-color-secondary)}.efficiency-grid dd{font-size:16px;font-weight:500;margin:3px 0 0;overflow-wrap:anywhere}
@media(max-width:900px){.overview{grid-template-columns:repeat(2,minmax(0,1fr))}.overview article:nth-child(2){border-right:0}.overview article:nth-child(-n+2){border-bottom:1px solid var(--el-border-color)}.efficiency-grid{grid-template-columns:1fr}.efficiency-grid article{border-right:0;border-bottom:1px solid var(--el-border-color)}.efficiency-grid article:last-child{border-bottom:0}}
@media(max-width:600px){.analytics{padding:14px}.analytics-actions{width:100%;gap:8px}.pen-select{width:100%}.overview article,.disease-metrics article{padding:12px}.overview strong,.disease-metrics strong{font-size:24px}.disease-metrics{grid-template-columns:1fr}.disease-metrics article{border-right:0;border-bottom:1px solid var(--el-border-color)}.disease-metrics article:last-child{border-bottom:0}.trend-chart{height:280px}.analytics .el-pagination{justify-content:center}.section-head .el-radio-group{max-width:100%;flex-wrap:wrap}}
</style>
