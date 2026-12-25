<script setup lang="ts">
import {computed} from 'vue'
import {formatNumber} from './model'
const p=defineProps<{segments:{label:string;count:number;tone:string}[];center:string;caption:string}>()
const total=computed(()=>p.segments.reduce((a,s)=>a+s.count,0))
const rings=computed(()=>{let offset=0;return p.segments.map(s=>{const part=total.value?s.count/total.value*100:0;const row={...s,part,offset};offset+=part;return row})})
</script>
<template>
 <div class="ds-ring-layout">
   <svg viewBox="0 0 120 120" role="img" :aria-label="caption+' '+center">
     <circle cx="60" cy="60" r="52" fill="none" stroke="#23415b" stroke-width="1" stroke-dasharray="1.5 4"/>
     <circle cx="60" cy="60" r="43" fill="none" stroke="#163652" stroke-width="11"/>
     <circle v-for="s in rings" :key="s.label" cx="60" cy="60" r="43" fill="none" :stroke="s.tone" stroke-width="10" :stroke-dasharray="s.part+' '+(100-s.part)" :stroke-dashoffset="-s.offset" pathLength="100" transform="rotate(-90 60 60)" v-show="s.part>0"/>
     <circle cx="60" cy="60" r="35" fill="#091b31" stroke="#294e69" stroke-width="1"/>
     <text x="60" y="59" text-anchor="middle" font-size="21" font-weight="650" class="ds-ring-number">{{center}}</text>
     <text x="60" y="75" text-anchor="middle" font-size="10" class="ds-ring-caption">{{caption}}</text>
   </svg>
   <div class="ds-ring-legend">
    <div v-for="s in rings" :key="s.label"><i :style="{background:s.tone}"/><span>{{s.label}}</span><b>{{formatNumber(s.count)}}</b><small>{{total?formatNumber(s.part,1)+'%':'—'}}</small></div>
   </div>
 </div>
</template>
