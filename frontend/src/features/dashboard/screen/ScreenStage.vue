<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, onMounted, onBeforeUnmount, ref, shallowRef, watch, markRaw } from 'vue'
import { ElButton } from 'element-plus'
import ScreenCampus from './ScreenCampus.vue'
import type { ScreenHouse } from './model'
import type { ScreenScene,StageLabel,StagePick } from './screen-scene'
const props=defineProps<{houses:ScreenHouse[];selected:string;selectedPen:string}>()
const emit=defineEmits<{select:[pick:StagePick]}>()
const host=ref<HTMLElement>(),scene=shallowRef<ScreenScene>(),labels=shallowRef<StageLabel[]>([]),failure=ref(''),loading=ref(true)
let active=true,observer:IntersectionObserver|undefined
const current=computed(()=>({houseId:props.selected,penId:props.selectedPen||undefined}))
// Adjacent pens project to nearly the same point, so keep their actions together above the scene.
const houseLabels = computed(() => labels.value.filter(label => label.kind === 'house'))
const penLabels = computed(() => labels.value.filter(label => label.kind === 'pen'))
const limited=computed(()=>props.houses.length>9||props.houses.reduce((a,h)=>a+h.penCount,0)>100)
async function mount(){
 if(!host.value)return
 try{
  const {ScreenScene}=await import('./screen-scene')
  if(!active||!host.value)return
  scene.value=markRaw(new ScreenScene(host.value,p=>emit('select',p),v=>labels.value=v,reason=>{failure.value=reason;scene.value?.dispose();scene.value=undefined}))
  scene.value.update(props.houses,current.value)
  observer=new IntersectionObserver(entries=>scene.value?.setVisible(!!entries[0]?.isIntersecting));observer.observe(host.value)
 }catch{failure.value='当前浏览器无法创建 WebGL 场景，已使用业务图谱。'}
 finally{loading.value=false}
}
onMounted(mount)
watch([()=>props.houses,current],()=>scene.value?.update(props.houses,current.value))
onBeforeUnmount(()=>{active=false;observer?.disconnect();scene.value?.dispose();scene.value=undefined;labels.value=[]})
</script>
<template>
  <div class="ds-stage" data-stage="farm">
    <div ref="host" class="ds-stage-canvas" v-show="!failure" />
    <div v-if="loading" class="ds-stage-message">正在加载三维场舍图谱…</div>
    <div v-if="failure" class="ds-stage-fallback"><p>{{failure}}</p><ScreenCampus :houses="houses" :selected="selected" @select="id=>emit('select',{houseId:id})"/></div>
    <div v-if="!houses.length && !failure" class="ds-stage-message">暂无登记场舍 · 请先完善场舍档案</div>
    <div v-if="!failure" class="ds-stage-labels">
      <ElButton v-for="label in houseLabels" :key="label.id" link :class="['ds-poi','poi-house','tone-'+label.tone,{selected:label.selected}]"
        :style="{left:label.x+'px',top:label.y+'px'}" :aria-label="label.name+'，'+label.meta" :title="label.name+' · '+label.meta" @click="emit('select',{houseId:label.houseId,penId:label.penId})">
        <span class="ds-poi-symbol"><component :is="actionIcon.building" /></span>
        <span class="ds-poi-copy"><b>{{label.name}}</b><small>{{label.meta}}</small></span>
      </ElButton>
      <div v-if="penLabels.length" class="ds-pen-actions" role="group" aria-label="定位栏位">
        <ElButton v-for="label in penLabels" :key="label.id" link :icon="actionIcon.grid"
          :class="['ds-poi', 'poi-pen', 'tone-' + label.tone, { selected: label.selected }]"
          :aria-pressed="label.selected" :aria-label="label.name + '，' + label.meta" :title="label.name + ' · ' + label.meta"
          @click="emit('select', { houseId: label.houseId, penId: label.penId })">
          <span class="ds-poi-copy"><b>{{ label.name }}</b><small>{{ label.meta }}</small></span>
        </ElButton>
      </div>
    </div>
    <div class="ds-stage-controls" v-if="!failure && houses.length">
      <ElButton :icon="actionIcon.add" link @click="scene?.zoom(.85)" aria-label="放大三维场景"></ElButton><ElButton :icon="actionIcon.minus" link @click="scene?.zoom(1.15)" aria-label="缩小三维场景"></ElButton><ElButton :icon="actionIcon.reset" link @click="scene?.resetView()">复位</ElButton>
    </div>
    <div class="ds-stage-legend" v-if="!failure"><span><i class="recorded"/>已登记</span><span><i class="unknown"/>未登记</span><span><i class="alert"/>待处理异常</span><span class="ds-stage-muted">场区示意非测绘 · 猪群模型非逐头计数</span></div>
    <div class="ds-stage-limit" v-if="limited">仅展示部分场舍/栏位结构，请在场舍选择器定位具体场舍。</div>
  </div>
</template>
