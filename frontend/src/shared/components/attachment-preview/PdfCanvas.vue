<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { ElAlert, ElButton, ElInputNumber, ElTag } from 'element-plus'
import { getDocument, GlobalWorkerOptions, type PDFDocumentProxy, type PDFDocumentLoadingTask, type RenderTask } from 'pdfjs-dist'
import workerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url'
const props = defineProps<{ file: Blob; initialPage?: number }>()
const emit = defineEmits<{ rendered: []; error: [error: Error] }>()
GlobalWorkerOptions.workerSrc = workerUrl
const container = ref<HTMLElement>()
const pdf = shallowRef<PDFDocumentProxy>()
const current = ref(1), zoom = ref(100), count = ref(0), loading = ref(true)
const width = ref(600), typical = shallowRef({ width: 595, height: 842 })
const dimensions = shallowRef(new Map<number,{width:number;height:number}>())
const active = shallowRef<number[]>([])
const rendered = shallowRef(new Set<number>())
const pageNumbers = computed(()=>Array.from({length:count.value},(_,i)=>i+1))
const holders = new Map<number,HTMLElement>(), canvases = new Map<number,HTMLCanvasElement>()
const tasks = new Map<number, RenderTask>(), tickets = new Map<number,number>()
const running = new Set<number>(), visible = new Set<number>()
let disposed=false, generation=0, frame=0, documentTask:PDFDocumentLoadingTask|undefined
let observer:IntersectionObserver|undefined, resize:ResizeObserver|undefined
const assetRoot = new URL(import.meta.env.BASE_URL + 'pdf-preview-assets/', location.origin).href
const MAX_CANVASES=3, MAX_PAGE_PIXELS=4_000_000
function size(n:number) {
  const d=dimensions.value.get(n)??typical.value
  const factor=Math.max(.1,Math.min(3,Math.max(240,width.value-24)/d.width*zoom.value/100))
  return {width:Math.ceil(d.width*factor),height:Math.ceil(d.height*factor),scale:factor}
}
function setHolder(n:number,e:unknown) {
  const previous=holders.get(n)
  if(e instanceof HTMLElement){if(previous!==e){if(previous)observer?.unobserve(previous);holders.set(n,e);observer?.observe(e)}}
  else if(previous){observer?.unobserve(previous);holders.delete(n);visible.delete(n)}
}
function setCanvas(n:number,e:unknown) {
  if(e instanceof HTMLCanvasElement) canvases.set(n,e)
  else canvases.delete(n)
}
function mark(n:number,ready:boolean){
  const next=new Set(rendered.value)
  ready?next.add(n):next.delete(n)
  rendered.value=next
}
function cancel(n:number) {
  tickets.set(n,(tickets.get(n)??0)+1)
  tasks.get(n)?.cancel();tasks.delete(n)
  running.delete(n);mark(n,false)
  const c=canvases.get(n); if(c){c.width=0;c.height=0}
}
async function renderOne(n:number){
  if(disposed||!pdf.value||!active.value.includes(n)||running.has(n)||rendered.value.has(n))return
  const ticket=(tickets.get(n)??0)+1; tickets.set(n,ticket);running.add(n)
  const epoch=generation
  const valid=()=>!disposed&&generation===epoch&&tickets.get(n)===ticket&&active.value.includes(n)
  try{
    const page=await pdf.value.getPage(n)
    if(!valid())return
    const natural=page.getViewport({scale:1})
    const next=new Map(dimensions.value);next.set(n,{width:natural.width,height:natural.height});dimensions.value=next
    await nextTick()
    const canvas=canvases.get(n)
    if(!valid()||!canvas)return
    const viewport=page.getViewport({scale:size(n).scale})
    const ratio=Math.min(devicePixelRatio||1,2,4096/Math.max(viewport.width,viewport.height),
      Math.sqrt(MAX_PAGE_PIXELS/(viewport.width*viewport.height)))
    canvas.width=Math.max(1,Math.floor(viewport.width*ratio))
    canvas.height=Math.max(1,Math.floor(viewport.height*ratio))
    canvas.style.width=Math.ceil(viewport.width)+'px'
    canvas.style.height=Math.ceil(viewport.height)+'px'
    const task=page.render({canvas,viewport,transform:[ratio,0,0,ratio,0,0]})
    tasks.set(n,task)
    await task.promise
    if(valid()){mark(n,true);emit('rendered')}
  }catch(e){
    if(valid()&&!(e instanceof Error&&e.name==='RenderingCancelledException'))emit('error',new Error('PDF 页面无法安全渲染，请下载原件'))
  }finally{
    if(tickets.get(n)===ticket){tasks.delete(n);running.delete(n)}
  }
}
function pageAtViewport():number{
  const area=container.value
  if(!area)return current.value
  const rect=area.getBoundingClientRect(),center=rect.top+rect.height/2
  let best=current.value, dist=Infinity
  const candidates=visible.size?[...visible]:[...holders.keys()]
  for(const n of candidates){
    const r=holders.get(n)?.getBoundingClientRect();if(!r)continue
    const d=center<r.top?r.top-center:center>r.bottom?center-r.bottom:0
    if(d<dist){dist=d;best=n}
  }
  // IO notifications can lag a jump. If no intersecting visible candidate
  // contains the viewport center, select the actual nearest placeholder.
  if(dist>1) for(const [n,el]of holders){
    const r=el.getBoundingClientRect(),d=center<r.top?r.top-center:center>r.bottom?center-r.bottom:0
    if(d<dist){dist=d;best=n}
    if(d===0)break
  }
  return best
}
function schedule(){
  if(disposed||frame)return
  frame=requestAnimationFrame(async()=>{
    frame=0;if(disposed||!count.value)return
    current.value=pageAtViewport()
    const target=[current.value,current.value-1,current.value+1].filter(n=>n>=1&&n<=count.value).slice(0,MAX_CANVASES)
    if(target.join(',')!==active.value.join(',')){
      for(const n of active.value)if(!target.includes(n))cancel(n)
      active.value=target
      await nextTick()
    }
    // Visible page first; adjacent pages are prepared for natural scrolling.
    for(const n of active.value)void renderOne(n)
  })
}
function jump(value:number|undefined){
  if(!Number.isFinite(value)||!value||!count.value)return
  const n=Math.max(1,Math.min(count.value,Math.round(value)))
  const target=holders.get(n),root=container.value
  if(root&&target){root.scrollTop+=target.getBoundingClientRect().top-root.getBoundingClientRect().top-12;current.value=n;schedule()}
}
async function relayout(newZoom:number,newWidth=width.value){
  if(disposed||!container.value)return
  const root=container.value,n=pageAtViewport(),holder=holders.get(n)
  const rect=holder?.getBoundingClientRect(),rootY=root.getBoundingClientRect().top
  const fraction=rect?Math.max(0,Math.min(1,(rootY-rect.top)/Math.max(1,rect.height))):0
  const layoutEpoch = ++generation
  // Cancel render tasks and wait for canvas release before restarting on zoom.
  const previous=[...tasks.values()]
  for(const page of active.value)cancel(page)
  await Promise.allSettled(previous.map(t=>t.promise))
  if(disposed||layoutEpoch!==generation)return
  zoom.value=newZoom;width.value=newWidth
  await nextTick()
  if(disposed||layoutEpoch!==generation)return
  const next=holders.get(n)?.getBoundingClientRect()
  if(next&&container.value)container.value.scrollTop+=next.top-container.value.getBoundingClientRect().top+next.height*fraction-12
  current.value=n;schedule()
}
onMounted(async()=>{
  try{
    const data=new Uint8Array(await props.file.arrayBuffer());if(disposed)return
    documentTask=getDocument({data,cMapUrl:assetRoot+'cmaps/',cMapPacked:true,
      standardFontDataUrl:assetRoot+'standard_fonts/',wasmUrl:assetRoot+'wasm/',
      iccUrl:assetRoot+'iccs/',useWorkerFetch:true,enableXfa:false,maxImageSize:24_000_000,canvasMaxAreaInBytes:48_000_000})
    documentTask.onPassword=()=>{if(!disposed)emit('error',new Error('PDF 已加密，请下载原件后使用本地阅读器'));void documentTask?.destroy().catch(()=>{})}
    const result=await documentTask.promise;if(disposed)return
    if(result.numPages>2000)throw new Error('PDF 页数过多，请下载原件')
    pdf.value=result
    const first=await result.getPage(1);if(disposed)return
    const natural=first.getViewport({scale:1});typical.value={width:natural.width,height:natural.height}
    dimensions.value=new Map([[1,typical.value]])
    if(container.value)width.value=container.value.clientWidth
    count.value=result.numPages;loading.value=false
    await nextTick()
    if(disposed||!container.value)return
    if(typeof IntersectionObserver!=='undefined'){
      observer=new IntersectionObserver(entries=>{
        for(const e of entries){const n=Number((e.target as HTMLElement).dataset.page);e.isIntersecting?visible.add(n):visible.delete(n)}
        schedule()
      },{root:container.value,rootMargin:'0px',threshold:[0,.25,.5,.75,1]})
      for(const el of holders.values())observer.observe(el)
    }
    if(typeof ResizeObserver!=='undefined'){
      let w=container.value.clientWidth
      resize=new ResizeObserver(()=>{const next=container.value?.clientWidth??w;if(next!==w){w=next;void relayout(zoom.value,next)}})
      resize.observe(container.value)
    }
    if(props.initialPage && props.initialPage>1) jump(props.initialPage)
    schedule()
  }catch(e){if(!disposed)emit('error',new Error(e instanceof Error&&e.message.includes('页数')?e.message:'PDF 无法解析，请下载原件核对文件'))}
})
onBeforeUnmount(()=>{
  disposed=true;++generation
  if(frame)cancelAnimationFrame(frame)
  observer?.disconnect();resize?.disconnect()
  for(const n of active.value)cancel(n)
  void documentTask?.destroy().catch(()=>{})
  pdf.value=undefined;holders.clear();canvases.clear();visible.clear();dimensions.value=new Map()
})
</script>
<template>
  <div class="pdf-canvas-preview">
    <div class="pdf-controls" aria-label="PDF 阅读控制">
      <div class="pdf-control-group">
        <ElButton :icon="actionIcon.prev" :disabled="current<=1||!count" @click="jump(current-1)">上一页</ElButton>
        <ElInputNumber :model-value="current" :min="1" :max="count||1" :disabled="!count" :controls="false" aria-label="PDF 页码" @change="jump"/>
        <span>/ {{count||'—'}} 页</span>
        <ElButton :icon="actionIcon.next" :disabled="current>=count" @click="jump(current+1)">下一页</ElButton>
      </div>
      <div class="pdf-control-group">
        <ElButton :icon="actionIcon.minus" :disabled="zoom<=50||!count" aria-label="缩小 PDF" @click="relayout(zoom-25)" />
        <ElTag>{{zoom}}%</ElTag>
        <ElButton :icon="actionIcon.add" :disabled="zoom>=200||!count" aria-label="放大 PDF" @click="relayout(zoom+25)" />
        <ElButton :icon="actionIcon.fit" :disabled="!count||zoom===100" @click="relayout(100)">适合宽度</ElButton>
      </div>
    </div>
    <ElAlert v-if="loading" type="info" :closable="false" title="正在加载 PDF 原件…"/>
    <div ref="container" class="pdf-scroll" role="region" aria-label="PDF 连续滚动阅读区" tabindex="0" @scroll.passive="schedule">
      <div v-for="n in pageNumbers" :key="n" :ref="e=>setHolder(n,e)" :data-page="n" class="pdf-page"
        :style="{width:size(n).width+'px',height:size(n).height+'px'}">
        <canvas v-if="active.includes(n)" :ref="e=>setCanvas(n,e)" :data-page="n" role="img" :aria-label="'PDF 原件第 '+n+' / '+count+' 页'"/>
        <div v-if="!rendered.has(n)" class="pdf-placeholder">第 {{n}} 页 · {{active.includes(n)?'正在渲染':'滚动至此加载'}}</div>
      </div>
    </div>
    <span class="pdf-status" role="status">原件第 {{current}} / {{count||'—'}} 页 · 连续滚动阅读</span>
  </div>
</template>
<style scoped>
.pdf-controls,.pdf-control-group {display:flex;flex-wrap:wrap;align-items:center;gap:8px}
.pdf-controls {padding:8px 0 12px;column-gap:16px}
.pdf-controls :deep(.el-button){margin-left:0}
.pdf-controls :deep(.el-input-number){width:60px}
.pdf-scroll {background:var(--el-fill-color-light);border:1px solid var(--el-border-color-light);border-radius:8px;padding:12px;overflow:auto;height:62vh;min-height:180px;scrollbar-gutter:stable;}
.pdf-page {position:relative;display:block;background:#fff;box-shadow:0 2px 12px #0002;margin:0 auto 14px;max-width:none;flex-shrink:0}
.pdf-page canvas {display:block;background:#fff;}
.pdf-placeholder {position:absolute;inset:0;display:grid;place-items:center;color:var(--el-text-color-secondary);background:var(--el-fill-color-lighter)}
.pdf-status{display:block;font-size:13px;color:var(--el-text-color-secondary);padding-top:8px}
@media(max-width:600px){.pdf-controls :deep(.el-button){min-height:44px}.pdf-scroll{height:50vh}}
@media(max-width:380px){
  .pdf-control-group{gap:4px}
  .pdf-controls :deep(.el-button){padding-inline:4px;min-width:44px}
  .pdf-controls :deep(.el-input-number){width:50px}
}
</style>
