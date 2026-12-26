<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElEmpty, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { quantityLabel, type InventoryTrendDay } from '../inventory-model'
const props=defineProps<{rows:InventoryTrendDay[];unit:string}>()
const sorted=computed(()=>[...props.rows].sort((a,b)=>a.day.localeCompare(b.day)))
const max=computed(()=>Math.max(1,...sorted.value.flatMap(r=>[Number(r.received),Number(r.issued)])))
const host = ref<HTMLElement>()
const width = ref(720)
const compact = computed(() => width.value < 500)
let resize: ResizeObserver | undefined
onMounted(() => {
  if (!host.value) return
  resize = new ResizeObserver(([entry]) => { if (entry) width.value = entry.contentRect.width })
  resize.observe(host.value)
})
onUnmounted(() => resize?.disconnect())
const viewWidth=computed(()=>compact.value?360:720),left=computed(()=>compact.value?42:50),right=computed(()=>viewWidth.value-30),top=8,bottom=145
const x=(i:number)=>left.value+i*(right.value-left.value)/Math.max(1,sorted.value.length-1)
const y=(v:number|string)=>bottom-Number(v)/max.value*(bottom-top)
const points=(key:'received'|'issued'|'prescriptionIssued')=>sorted.value.map((r,i)=>x(i)+','+y(r[key])).join(' ')
const selected=ref(-1)
watch(sorted,()=>selected.value=-1)
const selectedIndex=computed(()=>selected.value<0?Math.max(0,sorted.value.length-1):selected.value)
const active=computed(()=>sorted.value[selectedIndex.value])
const labels=computed(()=>sorted.value.length<=7&&!compact.value?sorted.value.map((_,i)=>i):[0,Math.floor(sorted.value.length/3),Math.floor(sorted.value.length*2/3),sorted.value.length-1])
function pointer(e:PointerEvent){
 const r=(e.currentTarget as SVGElement).getBoundingClientRect(),local=(e.clientX-r.left)/r.width*viewWidth.value
 selected.value=Math.min(sorted.value.length-1,Math.max(0,Math.round((local-left.value)/(right.value-left.value)*(sorted.value.length-1))))
}
function key(e:KeyboardEvent){if(['ArrowLeft','ArrowRight'].includes(e.key)){e.preventDefault();selected.value=Math.max(0,Math.min(sorted.value.length-1,selectedIndex.value+(e.key==='ArrowLeft'?-1:1)))}}
</script>
<template>
  <section ref="host" class="inventory-trend-panel">
    <ElEmpty v-if="!rows.length" :image-size="76" description="当前单位与周期暂无库存流水统计"/>
    <template v-else>
      <div class="trend-legends"><span><i class="trend-receipt"/>入库</span><span><i class="trend-issue"/>出库（含处方）</span><span><i class="trend-rx"/>其中处方扣减</span><span class="trend-unit">计量单位：{{unit}}</span></div>
      <div class="trend-reading" v-if="active">
        <time>{{active.day}}</time>
        <span>入库 <b>{{quantityLabel(active.received)}}</b></span>
        <span>出库 <b>{{quantityLabel(active.issued)}}</b></span>
        <span>处方扣减 <b>{{quantityLabel(active.prescriptionIssued)}}</b></span>
      </div>
      <svg :viewBox="'0 0 '+viewWidth+' 174'" role="img" tabindex="0" :aria-label="'库存入出库日趋势，单位'+unit+'，方向键切换日期'" @pointermove="pointer" @pointerleave="selected=-1" @keydown="key">
        <g v-for="tick in [0,max/2,max]" :key="tick"><line :x1="left" :x2="right" :y1="y(tick)" :y2="y(tick)" class="trend-grid"/><text :x="left-8" :y="y(tick)+4" text-anchor="end">{{tick.toLocaleString('zh-CN',{maximumFractionDigits:3})}}</text></g>
        <line :x1="x(selectedIndex)" :x2="x(selectedIndex)" :y1="top" :y2="bottom" class="trend-cursor"/>
        <polyline :points="points('received')" class="trend-series trend-receipt-line"/>
        <polyline :points="points('issued')" class="trend-series trend-issue-line"/>
        <polyline :points="points('prescriptionIssued')" class="trend-series trend-rx-line"/>
        <text v-for="i in labels" :key="i" :x="x(i)" y="166" :text-anchor="i===0?'start':i===sorted.length-1?'end':'middle'">{{sorted[i]?.day.slice(5)}}</text>
      </svg>
      <p class="trend-caption">按当前猪场时区统计真实流水；处方扣减为全部出库的子集，不重复加总。冲销、盘点差额及净变动在下表按有符号数量呈现。</p>
      <ElTable v-if="width < 710" :data="sorted" row-key="day">
        <ElTableColumn :label="'每日变动（' + unit + '）'">
          <template #default="{row}">
            <div class="trend-day">
              <strong>{{row.day}}</strong>
              <ElTag :type="Number(row.netChange)>0?'success':Number(row.netChange)<0?'warning':'info'" effect="plain">
                净变动 {{quantityLabel(row.netChange,true)}}
              </ElTag>
            </div>
            <dl class="trend-quantities">
              <div><dt>入库</dt><dd>{{quantityLabel(row.received)}}</dd></div>
              <div><dt>全部出库</dt><dd>{{quantityLabel(row.issued)}}</dd></div>
              <div><dt>其中处方</dt><dd>{{quantityLabel(row.prescriptionIssued)}}</dd></div>
              <div><dt>冲销净值</dt><dd>{{quantityLabel(row.reversed,true)}}</dd></div>
              <div><dt>盘点净差</dt><dd>{{quantityLabel(row.adjustment,true)}}</dd></div>
            </dl>
          </template>
        </ElTableColumn>
      </ElTable>
      <ElTable v-else :data="sorted" row-key="day">
        <ElTableColumn prop="day" label="日期" min-width="110"/>
        <ElTableColumn label="入库" min-width="95"><template #default="{row}">{{quantityLabel(row.received)}}</template></ElTableColumn>
        <ElTableColumn label="全部出库" min-width="105"><template #default="{row}">{{quantityLabel(row.issued)}}</template></ElTableColumn>
        <ElTableColumn label="其中处方" min-width="105"><template #default="{row}">{{quantityLabel(row.prescriptionIssued)}}</template></ElTableColumn>
        <ElTableColumn label="冲销净值" min-width="100"><template #default="{row}">{{quantityLabel(row.reversed,true)}}</template></ElTableColumn>
        <ElTableColumn label="盘点净差" min-width="100"><template #default="{row}">{{quantityLabel(row.adjustment,true)}}</template></ElTableColumn>
        <ElTableColumn label="净变动" min-width="95"><template #default="{row}"><ElTag :type="Number(row.netChange)>0?'success':Number(row.netChange)<0?'warning':'info'" effect="plain">{{quantityLabel(row.netChange,true)}}</ElTag></template></ElTableColumn>
      </ElTable>
    </template>
  </section>
</template>
<style scoped>
.inventory-trend-panel { min-width:0; --trend-issued:color-mix(in srgb, #3e6e9e 68%, var(--mz-heading)); }
.trend-legends,.trend-reading{display:flex;align-items:center;flex-wrap:wrap;gap:var(--mz-action-gap) var(--mz-block-gap);font-size:14px;color:var(--mz-muted);margin:8px 0}
.trend-legends>span{display:flex;align-items:center;gap:6px}
.trend-legends i{width:14px;height:3px;display:inline-block;border-radius:1px}
.trend-receipt{background:var(--mz-primary)}
.trend-issue{background:var(--trend-issued)}
.trend-rx{background:var(--mz-attention)}
.trend-unit{margin-left:auto}
.trend-reading { padding:10px 12px; background:var(--mz-row-hover); border-radius:var(--mz-radius); }
.trend-reading b, .trend-day strong, .trend-quantities dd { color:var(--mz-heading); font-weight:600; }
.trend-day, .trend-quantities div { display:flex; align-items:baseline; flex-wrap:wrap; justify-content:space-between; gap:4px; }
.trend-quantities { display:grid; grid-template-columns:repeat(auto-fit,minmax(120px,1fr)); gap:6px 16px; color:var(--mz-muted); margin-top:8px; }
.trend-reading, .trend-quantities, .trend-day { font-variant-numeric:tabular-nums; overflow-wrap:anywhere; }
@media (max-width:600px) {
  .trend-reading { justify-content:space-between; gap:6px; }
  .trend-reading time { width:100%; }
  .trend-unit { margin-left:0; }
}
svg{width:100%;height:auto;max-height:260px;display:block;margin:8px auto;outline-offset:2px;touch-action:pan-y}svg text{font-size:12px;fill:var(--mz-muted)}
.trend-grid{stroke:var(--el-border-color-light);stroke-width:1;vector-effect:non-scaling-stroke}
.trend-cursor{stroke:var(--mz-muted);stroke-dasharray:3 4;opacity:.5}
.trend-series{fill:none;stroke-width:2.5;stroke-linecap:round;stroke-linejoin:round;vector-effect:non-scaling-stroke}
.trend-receipt-line{stroke:var(--mz-primary)}
.trend-issue-line{stroke:var(--trend-issued)}
.trend-rx-line{stroke:var(--mz-attention);stroke-dasharray:5 3}
.trend-caption{margin:8px 0 var(--mz-block-gap);color:var(--mz-text);font-size:14px;line-height:1.6}
</style>
