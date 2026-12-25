<script setup lang="ts">
import { computed } from 'vue'
import { formatNumber, houseStatus, houseStatusLabel, selectVisibleHouses, type ScreenHouse } from './model'
const props=defineProps<{houses:ScreenHouse[];selected:string}>()
const emit=defineEmits<{select:[id:string]}>()
const nodes=computed(()=>{
 const visible=selectVisibleHouses(props.houses,props.selected)
 const n=visible.length,cols=Math.min(3,n),rows=Math.ceil(n/Math.max(1,cols))
 const scale=n===1?1.7:n===2?1.14:rows===1?.82:rows===2?.64:.46
 return visible.map((h,i)=>{
  const row=Math.floor(i/cols),col=i%cols
  const rowCount=Math.min(cols,n-row*cols)
  return {h,x:420+(col-(rowCount-1)/2)*(n===2?355:260),y:rows===1?(n===1?202:158):rows===2?93+row*166:63+row*116,scale}
 })
})
const tone=(h:ScreenHouse)=>({alert:'#e3ad64',disabled:'#637487',unknown:'#709496',empty:'#82b6d5',recorded:'#6bd9b3'})[houseStatus(h)]
const choose=(id:string)=>emit('select',id)
</script>
<template>
  <div class="ds-campus">
    <svg viewBox="0 0 840 380" aria-label="实际场舍的示意布局，非测绘数据" role="group">
      <defs>
        <pattern id="ds-campus-grid" width="34" height="34" patternUnits="userSpaceOnUse" patternTransform="rotate(30)">
          <path d="M34 0H0V34" fill="none" stroke="#7cb5aa" stroke-opacity=".12" stroke-width="1"/>
        </pattern>
        <linearGradient id="ds-campus-surface" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#1d4146"/><stop offset="1" stop-color="#102a31"/></linearGradient>
        <linearGradient id="ds-roof" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#83aba5"/><stop offset="1" stop-color="#3e696d"/></linearGradient>
        <linearGradient id="ds-wall" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#d6e6dc"/><stop offset="1" stop-color="#7f9d96"/></linearGradient>
      </defs>
      <path d="M38 187L420 17L802 187L420 363Z" fill="url(#ds-campus-surface)" stroke="#33585a" stroke-width="1.5"/>
      <path d="M38 187L420 363L802 187L802 204L420 379L38 204Z" fill="#0c2228" stroke="#33585a"/>
      <path d="M38 187L420 17L802 187L420 363Z" fill="url(#ds-campus-grid)"/>
      <path d="M58 187L420 29L782 187L420 348Z" fill="none" stroke="#426b68" stroke-dasharray="5 8" stroke-width="1" opacity=".7"/>
      <g v-if="!houses.length" class="ds-campus-empty">
        <path d="M350 178L420 146L490 178L420 210Z" fill="#203e43" stroke="#779b98" stroke-dasharray="5 6"/>
        <text x="420" y="240" text-anchor="middle" fill="#c6d8d3" font-size="21">暂无已登记场舍</text>
        <text x="420" y="264" text-anchor="middle" fill="#a6bdb8" font-size="14">在场舍档案登记后将自动呈现</text>
      </g>
      <g v-for="n in nodes" :key="n.h.id" :transform="'translate('+n.x+' '+n.y+')'" class="ds-campus-node" role="button" tabindex="0"
        :aria-label="n.h.name+'，'+formatNumber(n.h.stockCount)+'头，'+houseStatusLabel(n.h)" :aria-pressed="selected===n.h.id" @click="choose(n.h.id)" @keydown.enter.prevent="choose(n.h.id)" @keydown.space.prevent="choose(n.h.id)">
        <title>{{n.h.name}} · {{n.h.code}} · 已有存栏记录 {{n.h.recordedPenCount}} / {{n.h.penCount}} 栏</title>
        <g :transform="'scale('+n.scale+')'">
          <path d="M-128 30L-16 -24L133 40L21 94Z" fill="#182e32" stroke="#466666" stroke-width="1"/>
          <path d="M-128 30L21 94L21 102L-128 38Z" fill="#0b2027" />
          <path d="M21 94L133 40L133 48L21 102Z" fill="#0a1c23"/>
          <path d="M-113 29L19 85L119 37L-13 -19Z" :fill="tone(n.h)" fill-opacity=".16" :stroke="tone(n.h)" :stroke-width="selected===n.h.id?2.5:1.1"/>
          <path d="M-94 19L6 61L92 20L92 -27L6 14L-94 -28Z" fill="url(#ds-wall)" stroke="#759591" stroke-width="1.1"/>
          <path d="M6 14L92 -27L92 20L6 61Z" fill="#728e8b" stroke="#435f61" stroke-width="1"/>
          <path d="M-94 -28L-51 -52L6 14L-94 -28Z" fill="#b7d0c6" stroke="#809e9b" stroke-width="1"/>
          <path d="M-51 -52L35 -93L92 -27L6 14Z" fill="url(#ds-roof)" stroke="#9dbdb0" stroke-width="1.5"/>
          <path d="M-94 -28L-8 -50L35 -93L-51 -52Z" fill="#b3ccc1" stroke="#6f9692" stroke-width="1.2"/>
          <path d="M-51 -52L35 -93" stroke="#d7ebe1" stroke-width="2.1"/>
          <path d="M-25 -39L56 -78M-9 -22L72 -61" fill="none" stroke="#b5cfc3" stroke-width="1.2" opacity=".65"/>
          <g stroke="#2b5056" stroke-width="3" opacity=".85">
            <path d="M-72 -19V26M-47 -8V38M-22 3V48"/>
            <path d="M25 4V47M47 -7V36M69 -17V25"/>
          </g>
          <g fill="#365960" stroke="#bad4c8" stroke-width=".7"><path d="M-81 -11L-62 -3L-62 9L-81 1Z"/><path d="M-56 0L-37 8L-37 20L-56 12Z"/><path d="M-31 11L-12 19L-12 31L-31 23Z"/><path d="M16 20L34 12L34 25L16 33Z"/><path d="M39 9L57 1L57 14L39 22Z"/><path d="M62 -2L80 -10L80 3L62 11Z"/></g>
          <path d="M-94 11L6 54L92 13" fill="none" stroke="#42656a" stroke-width="2"/>
          <path d="M-115 28L-94 19L6 61L19 85Z" :fill="tone(n.h)" fill-opacity=".55"/>
          <path d="M-111 32L20 88L114 42" fill="none" stroke="#b5d0ca" stroke-opacity=".55" stroke-width=".75"/><path d="M-111 34L20 90L114 44" fill="none" stroke="#22454b" stroke-width="1.5"/>
          <path v-if="selected===n.h.id" d="M-132 30L-16 -25L137 40L21 96Z" fill="none" :stroke="tone(n.h)" stroke-width="2.3" stroke-linejoin="round"/>
          <circle cx="104" cy="-37" r="5.5" :fill="tone(n.h)" stroke="#12282e" stroke-width="2"/>
        </g>
        <g :transform="'translate(0 '+(n.scale*77)+')'">
          <rect :x="nodes.length>6?-99:-110" y="0" :width="nodes.length>6?198:220" :height="nodes.length>6?34:44" rx="4" fill="#0b232b" :stroke="selected===n.h.id?tone(n.h):'#49666b'"/>
          <text x="0" :y="nodes.length>6?13:17" text-anchor="middle" :font-size="nodes.length>6?11:15" fill="#edf7f1" font-weight="600">{{n.h.name.length>15?n.h.name.slice(0,14)+'…':n.h.name}}</text>
          <text x="0" :y="nodes.length>6?27:34" text-anchor="middle" :font-size="nodes.length>6?10:12" :fill="tone(n.h)">{{n.h.recordedPenCount===0?'未登记':formatNumber(n.h.stockCount)+' 头'}} / {{n.h.penCount}} 栏{{n.h.activeIncidentCount?' / '+n.h.activeIncidentCount+' 异常':''}}</text>
          <rect x="-98" :y="nodes.length&gt;6?30:39" width="196" height="2" rx="1" fill="#37565e"/><rect x="-98" :y="nodes.length&gt;6?30:39" :width="n.h.penCount?196*n.h.recordedPenCount/n.h.penCount:0" height="2" rx="1" :fill="tone(n.h)"/>
        </g>
      </g>
    </svg>
    <div class="ds-campus-legend">
      <span><i class="recorded"/>有记录</span><span><i class="empty"/>账面 0 头</span><span><i class="unknown"/>未登记</span><span><i class="alert"/>待处理异常</span>
    </div>
    <div class="ds-campus-note">示意布局 · 细线为有存栏记录栏位占比 · 非实际测绘{{houses.length>9?' · 展示 '+nodes.length+'/'+houses.length+' 栋，可选择其他场舍':''}}</div>
  </div>
</template>
