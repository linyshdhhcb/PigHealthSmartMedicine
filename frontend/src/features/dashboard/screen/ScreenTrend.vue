<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { chartMax, formatNumber } from './model'
const props=defineProps<{title:string;days:string[];series:{name:string;values:number[];tone:'primary'|'secondary'|'attention'}[]}>()
const active=ref(-1)
watch(()=>props.days,()=>active.value=-1)
const selected=computed(()=>active.value>=0?active.value:Math.max(0,props.days.length-1))
const max=computed(()=>chartMax(props.series.flatMap(s=>s.values)))
const ticks=computed(()=>[...new Set([0,Math.floor(max.value/2),max.value])].reverse())
const left=36,right=590,top=12,bottom=115
const x=(i:number)=>left+i*(right-left)/Math.max(1,props.days.length-1)
const y=(n:number)=>bottom-n/max.value*(bottom-top)
const points=(values:number[])=>values.map((v,i)=>x(i)+','+y(v)).join(' ')
const labelIndices=computed(()=>props.days.length<=7?props.days.map((_,i)=>i):[0,Math.floor((props.days.length-1)/3),Math.floor((props.days.length-1)*2/3),props.days.length-1])
const tone=(v:string)=>v==='primary'?'var(--ds-accent)':v==='attention'?'var(--ds-warning)':'var(--ds-series-secondary)'
function move(e:PointerEvent){const box=(e.currentTarget as SVGElement).getBoundingClientRect();const pos=(e.clientX-box.left)/box.width*620;active.value=Math.min(props.days.length-1,Math.max(0,Math.round((pos-left)/(right-left)*(props.days.length-1))))}
function shift(e:KeyboardEvent){if(e.key==='ArrowLeft'||e.key==='ArrowRight'){e.preventDefault();active.value=Math.min(props.days.length-1,Math.max(0,selected.value+(e.key==='ArrowLeft'?-1:1)))}}
</script>
<template>
  <div class="screen-trend" :aria-label="title">
    <div class="ds-chart-caption">
      <span v-for="s in series" :key="s.name"><i :style="{background:tone(s.tone)}"/>{{s.name}}</span>
      <span class="ds-chart-reading">{{days[selected]?.slice(5)}} <b v-for="s in series" :key="s.name" :style="{color:tone(s.tone)}">{{formatNumber(s.values[selected])}}</b></span>
    </div>
    <svg viewBox="0 0 620 146" role="img" :aria-label="title+'，方向键查看日期'" tabindex="0" @keydown="shift" @pointermove="move" @pointerleave="active=-1">
      <title>{{title}}，{{days[0]}} 至 {{days[days.length-1]}}</title>
      <g v-for="t in ticks" :key="t" class="ds-chart-grid">
        <line :x1="left" :x2="right" :y1="y(t)" :y2="y(t)"/>
        <text :x="left-8" :y="y(t)+4" text-anchor="end">{{t}}</text>
      </g>
      <line v-if="days.length" class="ds-chart-cross" :x1="x(selected)" :x2="x(selected)" :y1="top" :y2="bottom"/>
      <g v-for="s in series" :key="s.name">
        <polyline :points="points(s.values)" fill="none" :stroke="tone(s.tone)" stroke-width="2.4" stroke-linejoin="round" stroke-linecap="round" vector-effect="non-scaling-stroke"/>
        <circle :cx="x(selected)" :cy="y(s.values[selected]??0)" r="3.7" :fill="tone(s.tone)" stroke="var(--ds-bg)" stroke-width="1.5"/>
      </g>
      <text v-for="i in labelIndices" :key="i" :x="x(i)" y="137" :text-anchor="i===0?'start':i===days.length-1?'end':'middle'">{{days[i]?.slice(5)}}</text>
    </svg>
    <p class="ds-chart-note" v-if="series.every(s=>s.values.every(v=>v===0))">所选周期暂无符合条件的业务流量，统计值均为 0。</p>
  </div>
</template>
