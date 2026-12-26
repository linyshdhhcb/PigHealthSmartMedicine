<script setup lang="ts">
import { Move01Icon, RotateThreeDIcon } from '@hugeicons/core-free-icons'
import { HugeiconsIcon } from '@hugeicons/vue'
import * as actionIcon from '@/shared/utils/action-icons'
import { onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { ElButton, ElRadioButton, ElRadioGroup, ElTooltip } from 'element-plus'
import { FarmScene, type SceneLabel } from './farm-scene'
import type { FarmHouse, FarmSelection } from './model'
const props=defineProps<{houses:FarmHouse[];selection:FarmSelection}>()
const emit=defineEmits<{select:[selection:FarmSelection];unavailable:[reason:string];ready:[]}>()
const host=ref<HTMLElement>(),shown=ref(false),labels=shallowRef<SceneLabel[]>([]),toolMode=ref<'orbit'|'pan'>('orbit')
let engine:FarmScene|undefined,observer:IntersectionObserver|undefined,alive=true
let contentKey=''
function signature(houses:FarmHouse[]){return JSON.stringify(houses.map(h=>[h.id,h.name,h.code,h.status,h.stockCount,h.activeIncidentCount,h.pens.map(p=>[p.id,p.name,p.code,p.status,p.stockCount,p.stockState,p.activeIncidentCount])]))}
function sync(){
  if(!engine)return
  const key=signature(props.houses)
  if(key===contentKey)return
  contentKey=key
  engine.update(props.houses,props.selection)
}
onMounted(()=>{
  if(!host.value)return
  try{
    engine=new FarmScene(host.value,value=>emit('select',value),next=>{if(alive)labels.value=next},
      reason=>{if(alive)emit('unavailable',reason)})
    sync()
    if(typeof IntersectionObserver!=='undefined'){
      observer=new IntersectionObserver(entries=>engine?.setVisible(entries.some(e=>e.isIntersecting)))
      observer.observe(host.value)
    }
    shown.value=true;emit('ready')
  }catch(e){
    engine?.dispose();engine=undefined
    emit('unavailable','当前浏览器的 WebGL 三维能力不可用，已切换平面视图。')
  }
})
watch(()=>props.houses,sync,{deep:false})
watch(()=>props.selection,selection=>{engine?.setSelection(selection);if(selection.kind!=='farm')engine?.focus(selection)},{deep:false})
watch(toolMode,mode=>engine?.setPan(mode==='pan'))
onBeforeUnmount(()=>{alive=false;observer?.disconnect();engine?.dispose();engine=undefined;labels.value=[]})
</script>
<template>
  <div class="farm-canvas-shell" data-testid="farm-3d">
    <div ref="host" class="farm-canvas-host"></div>
    <div v-if="shown" class="farm-scene-labels" aria-hidden="true">
      <div v-for="x in labels" :key="x.kind+x.id" class="scene-label" :class="[x.kind,'tone-'+x.tone,{'is-selected':x.selected}]"
        :style="{left:x.x+'px',top:x.y+'px'}">
        <strong>{{x.name}}</strong><span>{{x.meta}}</span>
      </div>
    </div>
    <div class="scene-toolbar">
      <ElRadioGroup v-model="toolMode" size="small" aria-label="场景操作模式">
        <ElRadioButton value="orbit"><span class="mz-option-label"><HugeiconsIcon :icon="RotateThreeDIcon" :size="14" aria-hidden="true" />旋转</span></ElRadioButton>
        <ElRadioButton value="pan"><span class="mz-option-label"><HugeiconsIcon :icon="Move01Icon" :size="14" aria-hidden="true" />平移</span></ElRadioButton>
      </ElRadioGroup>
      <ElTooltip content="放大场景" placement="top"><ElButton :icon="actionIcon.add" size="small" aria-label="放大场景" @click="engine?.zoom(1.2)"></ElButton></ElTooltip>
      <ElTooltip content="缩小场景" placement="top"><ElButton :icon="actionIcon.minus" size="small" aria-label="缩小场景" @click="engine?.zoom(1/1.2)"></ElButton></ElTooltip>
      <div class="scene-views">
        <ElButton :icon="actionIcon.topView" size="small" @click="engine?.reset(true)">俯视</ElButton>
        <ElButton :icon="actionIcon.reset" size="small" @click="engine?.reset()">重置</ElButton>
        <ElButton :icon="actionIcon.locate" v-if="selection.kind!=='farm'" size="small" @click="engine?.focus(selection)">聚焦选中</ElButton>
      </div>
    </div>
    <div class="scene-hint">拖动旋转 / 平移 · 滚轮或双指缩放 · 悬停 / 点选栏位</div>
    <div class="scene-badge">示意布局 · 非测绘数据</div>
  </div>
</template>
<style scoped>
.farm-canvas-shell{position:relative;height:clamp(380px,calc(100vh - 395px),640px);overflow:hidden;border-radius:10px;background:#eaf1ec;isolation:isolate}
.farm-canvas-host{position:absolute;inset:0;min-width:0}
.farm-canvas-host :deep(canvas:focus-visible){outline:2px solid var(--mz-primary);outline-offset:-3px}
.farm-scene-labels{position:absolute;inset:0;pointer-events:none;overflow:hidden}
.scene-label{position:absolute;transform:translate(-50%,-100%);max-width:180px;padding:4px 9px;border-radius:7px;background:#fffffff2;color:#1b3435;box-shadow:0 3px 11px #294c4030;border:1px solid #cbded4;white-space:nowrap;text-align:center}
.scene-label strong,.scene-label span{display:block;text-overflow:ellipsis;overflow:hidden;line-height:1.3}
.scene-label strong{font-size:12px;font-weight:650}.scene-label span{font-size:11px;color:#46666a;margin-top:2px}
.scene-label.pen{display:flex;align-items:center;gap:5px;padding:3px 6px;border-radius:5px;box-shadow:0 2px 6px #26473b26;background:#ffffffdf;max-width:144px;transform:translate(-50%,-66%)}
.scene-label.pen strong{font-size:10px;font-weight:600}.scene-label.pen span{font-size:10px;margin:0}
.scene-label.tone-alert{border-color:#cb7f35;background:#fff3de;color:#8a4110}
.scene-label.tone-alert span{color:#854210}
.scene-label.is-selected{outline:2px solid #007c60;background:#e3f7eb;border-color:#007c60;z-index:3}
.scene-toolbar{position:absolute;left:12px;top:12px;display:flex;align-items:center;gap:5px;flex-wrap:wrap;max-width:calc(100% - 24px);background:#fffffff0;padding:6px;border:1px solid #d3e1d8;border-radius:9px;box-shadow:0 3px 15px #30473b16}
.scene-toolbar .el-button{margin-left:0;min-width:30px}
.scene-views{display:flex;gap:inherit}
.scene-hint,.scene-badge{position:absolute;bottom:10px;left:11px;color:#41575c;font-size:11px;padding:4px 8px;border-radius:5px;background:#ffffffe5;border:1px solid #d3e1d8;pointer-events:none}
.scene-badge{left:auto;right:11px}
@media(max-width:600px){
.farm-canvas-shell{height:440px;display:grid;grid-template-rows:auto 1fr}
.farm-canvas-host,.farm-scene-labels{grid-area:2/1}
.scene-toolbar{position:static;grid-area:1/1;gap:4px;max-width:none;padding:5px;justify-content:center;background:var(--el-bg-color);border-color:var(--mz-control-line)}
.scene-toolbar .el-button,.scene-toolbar :deep(.el-radio-button__inner){min-height:44px;min-width:44px}
.scene-toolbar .el-radio-group,.scene-toolbar :deep(.el-radio-button),.scene-views .el-button{flex:1 1 auto}
.scene-toolbar :deep(.el-radio-button__inner){display:flex;align-items:center;justify-content:center}
.scene-views{flex-basis:100%}
.scene-hint{display:none}.scene-label.house{max-width:130px}.scene-label.pen{max-width:115px}
}
</style>
