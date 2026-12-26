<script setup lang="ts">
import * as actionIcon from '@/shared/utils/action-icons'
import { computed, defineAsyncComponent, nextTick, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { ElAlert, ElButton, ElCard, ElEmpty, ElInput, ElOption, ElRadioButton, ElRadioGroup, ElSelect, ElSkeleton, ElTag, ElTree } from 'element-plus'
import { HugeiconsIcon } from '@hugeicons/vue'
import { CubeIcon, GridViewIcon, Refresh01Icon, Search01Icon, BarnsIcon, ClipboardListIcon, AlertCircleIcon, Activity01Icon } from '@hugeicons/core-free-icons'
import { useSession } from '@/stores/session'
import SensorPanel from './SensorPanel.vue'
import { err, time } from '@/shared/utils/format'
import { findSelected, maxScenePens, penStatusLabel, penStockLabel, penTone, priorityLabel, selectionIn, stateLabel, toneMeta, validateSnapshot,
  type FarmHouse, type FarmSelection, type SmartFarmSnapshot } from './model'
const FarmCanvas=defineAsyncComponent({loader:()=>import('./FarmCanvas.vue'),loadingComponent:ElSkeleton,delay:120})
const emit=defineEmits<{open:[key:string,target?:string]}>()
const s=useSession()
const scope=computed(()=>s.restoreState==='ready'&&s.farm&&s.manager&&s.me?
  [s.me.user.sessionId,s.me.user.contextVersion,s.farm.id,JSON.stringify(s.me.bindings)].join('|'):'')
const snapshot=shallowRef<SmartFarmSnapshot>()
const selection=shallowRef<FarmSelection>({kind:'farm'})
const loading=ref(false),refreshing=ref(false),error=ref(''),webglError=ref('')
const viewMode=ref<'3d'|'flat'>('3d'),scopeHouse=ref(''),search=ref('')
const treeRef=ref<InstanceType<typeof ElTree>>()
let generation=0,alive=true,pending=false
const selected=computed(()=>snapshot.value?findSelected(snapshot.value,selection.value):{house:undefined,pen:undefined})
const sceneHouses=computed(()=>snapshot.value?.houses.filter(h=>!scopeHouse.value||h.id===scopeHouse.value)??[])
const scenePenCount=computed(()=>sceneHouses.value.reduce((sum,h)=>sum+h.pens.length,0))
const sceneTooLarge=computed(()=>scenePenCount.value>maxScenePens)
const sceneAllowed=computed(()=>sceneHouses.value.length>0&&!sceneTooLarge.value)
const selectedKey=computed(()=>selection.value.kind==='farm'?'':selection.value.kind+':'+selection.value.id)
const totals=computed(()=>snapshot.value?.totals)
const formattedTime=computed(()=>{
  if(!snapshot.value)return '—'
  try{return new Intl.DateTimeFormat('zh-CN',{timeZone:snapshot.value.farm.timezone,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false}).format(new Date(snapshot.value.asOf))}
  catch{return time(snapshot.value.asOf)}
})
const metrics=computed(()=>[
  {name:'当前账面存栏',value:totals.value?.stockCount,unit:'头',hint:'活跃批次合计'},
  {name:'场舍',value:totals.value?.houseCount,unit:'栋',hint:totals.value?totals.value.enabledHouseCount+' 栋启用':'—'},
  {name:'栏位',value:totals.value?.penCount,unit:'个',hint:totals.value?totals.value.recordedPenCount+' 个有存栏记录':'—'},
  {name:'待处理异常',value:totals.value?.activeIncidentCount,unit:'条',hint:'不含已关闭及重复',risk:!!totals.value?.activeIncidentCount},
])
async function refresh(){
  const currentScope=scope.value,farmId=s.farm?.id
  if(!alive||!currentScope||!farmId||pending)return
  const ticket=++generation
  pending=true;loading.value=!snapshot.value;refreshing.value=true;error.value=''
  try{
    const result=validateSnapshot(await s.api<unknown>('/farms/'+farmId+'/smart-farm'),farmId)
    if(!alive||scope.value!==currentScope||ticket!==generation)return
    snapshot.value=result
    selection.value=selectionIn(result,selection.value)
    if(scopeHouse.value&&!result.houses.some(h=>h.id===scopeHouse.value))scopeHouse.value=''
    if(sceneTooLarge.value)viewMode.value='flat'
  }catch(e){
    if(alive&&scope.value===currentScope&&ticket===generation){
      snapshot.value=undefined;selection.value={kind:'farm'};error.value=err(e)
    }
  }finally{
    if(alive&&ticket===generation){pending=false;loading.value=false;refreshing.value=false}
  }
}
function clear(){
  ++generation;pending=false;snapshot.value=undefined;selection.value={kind:'farm'}
  scopeHouse.value='';search.value='';error.value='';loading.value=false;refreshing.value=false
  webglError.value='';viewMode.value='3d'
}
watch(scope,(value)=>{
  clear()
  if(value)void refresh()
},{immediate:true,flush:'sync'})
const interval=window.setInterval(()=>{if(!document.hidden&&scope.value)void refresh()},30000)
const visible=()=>{if(!document.hidden&&scope.value)void refresh()}
document.addEventListener('visibilitychange',visible)
onBeforeUnmount(()=>{alive=false;++generation;window.clearInterval(interval);document.removeEventListener('visibilitychange',visible);snapshot.value=undefined})
function choose(value:FarmSelection){
  if(!snapshot.value||!scope.value)return
  selection.value=selectionIn(snapshot.value,value)
  const h=findSelected(snapshot.value,selection.value).house
  if(scopeHouse.value&&h&&h.id!==scopeHouse.value)scopeHouse.value=h.id
}
function chooseScope(value:string){
  scopeHouse.value=value
  choose(value?{kind:'house',id:value}:{kind:'farm'})
  if(sceneTooLarge.value)viewMode.value='flat'
}
function fail3d(reason:string){webglError.value=reason;viewMode.value='flat'}
function retry3d(){
  if(!sceneAllowed.value)return
  webglError.value='';viewMode.value='3d'
}
interface TreeNode {key:string;kind:'house'|'pen';id:string;label:string;code:string;count:string;alerts:number;disabled:boolean;children?:TreeNode[]}
const treeNodes=computed<TreeNode[]>(()=>{
  const q=search.value.trim().toLowerCase()
  return (snapshot.value?.houses??[]).map<TreeNode|null>(h=>{
    const match=!q||(h.name+h.code).toLowerCase().includes(q)
    const children=h.pens.filter(p=>match||(p.name+p.code).toLowerCase().includes(q)).map(p=>({key:'pen:'+p.id,
      kind:'pen' as const,id:p.id,label:p.name,code:p.code,count:penStockLabel(p),alerts:p.activeIncidentCount,disabled:p.status==='DISABLED'}))
    return match||children.length?{key:'house:'+h.id,kind:'house' as const,id:h.id,label:h.name,code:h.code,count:h.stockCount+' 头',
      alerts:h.activeIncidentCount,disabled:h.status==='DISABLED',children}:null
  }).filter((x):x is TreeNode=>x!==null)
})
watch(selectedKey,async(key)=>{await nextTick();treeRef.value?.setCurrentKey(key||undefined)})
function go(key:string,id?:string){if(scope.value)emit('open',key,id)}
function houseTone(h:FarmHouse){return h.activeIncidentCount?'warning':h.status==='DISABLED'?'info':'success'}
const legend=Object.entries(toneMeta)
</script>
<template>
  <div class="smart-farm mz-list-page">
    <header class="smart-header mz-page-heading">
      <div class="mz-page-heading__main">
        <h1><img src="/icons/farm.svg" alt=""/>3D 智慧猪场</h1>
        <p>{{snapshot?.farm.name||s.farm?.name||'当前猪场'}} · 基于场舍、栏位、存栏及异常上报的业务视图</p>
      </div>
      <div class="smart-header-actions mz-action-group">
        <SensorPanel v-if="snapshot" :key="scope" :houses="snapshot.houses" :as-of="snapshot.asOf" @locate="choose"/>
        <div class="update-time"><span>业务快照</span><strong>{{formattedTime}}</strong><small v-if="refreshing">同步中</small><small v-else-if="snapshot">每 30 秒更新</small></div>
        <ElButton type="primary" :loading="refreshing" :disabled="!scope" @click="refresh"><HugeiconsIcon v-if="!refreshing" :icon="Refresh01Icon" :size="17" aria-hidden="true"/>刷新数据</ElButton>
      </div>
    </header>
    <ElAlert v-if="error" type="error" :title="'暂时无法获取猪场快照：'+error" description="未加载的数据不显示为 0，不使用其他猪场或旧授权范围的数据。" show-icon :closable="false"/>
    <template v-if="loading&&!snapshot"><ElSkeleton :rows="8" animated/></template>
    <template v-else-if="snapshot">
      <section class="farm-metrics" aria-label="当前猪场真实业务汇总">
        <div v-for="m in metrics" :key="m.name" class="farm-metric" :class="{'risk-metric':m.risk}">
          <span>{{m.name}}</span><strong>{{m.value?.toLocaleString('zh-CN')??'—'}}<small>{{m.unit}}</small></strong><p>{{m.hint}}</p>
        </div>
      </section>
      <div class="smart-workspace">
        <section class="scene-panel" aria-label="猪场三维及平面视图">
          <header class="scene-panel-heading">
            <div><h2 class="mz-section-title"><HugeiconsIcon :icon="CubeIcon" :size="18" aria-hidden="true" />场区视图</h2><p>按登记资料绘制示意布局，不代表真实建筑尺寸、设备或传感器读数。</p></div>
            <div class="scene-heading-controls">
              <ElSelect v-if="snapshot.houses.length" v-model="scopeHouse" aria-label="显示场舍范围" placeholder="全场" filterable @change="chooseScope">
                <ElOption value="" label="全场"/>
                <ElOption v-for="h in snapshot.houses" :key="h.id" :value="h.id" :label="h.name+' · '+h.code"/>
              </ElSelect>
              <ElRadioGroup v-model="viewMode" aria-label="场区视图模式">
                <ElRadioButton value="3d" :disabled="!sceneAllowed||!!webglError"><HugeiconsIcon :icon="CubeIcon" :size="16" aria-hidden="true" />三维</ElRadioButton>
                <ElRadioButton value="flat"><HugeiconsIcon :icon="GridViewIcon" :size="16" aria-hidden="true" />平面列表</ElRadioButton>
              </ElRadioGroup>
              <ElButton :icon="actionIcon.retry" v-if="webglError&&sceneAllowed" link type="primary" @click="retry3d">重试三维</ElButton>
            </div>
          </header>
          <ElAlert v-if="webglError" type="info" :title="webglError" :closable="false" show-icon/>
          <ElAlert v-if="sceneTooLarge" type="info" title="场区栏位较多，为保持流畅请选择单栋场舍体验三维；平面列表仍可查看全部实际栏位。" :closable="false"/>
          <template v-if="!snapshot.houses.length">
            <ElEmpty :image-size="100" description="尚未登记场舍，请先在场舍管理中创建实际业务资料。"><ElButton :icon="actionIcon.building" type="primary" @click="go('houses')">查看场舍档案</ElButton></ElEmpty>
          </template>
          <FarmCanvas v-else-if="viewMode==='3d'&&sceneAllowed&&!webglError" :houses="sceneHouses" :selection="selection" @select="choose" @unavailable="fail3d"/>
          <div v-else class="flat-farm" aria-label="场舍栏位平面列表">
            <article v-for="h in sceneHouses" :key="h.id" class="flat-house">
              <div class="flat-house-header">
                <ElButton :icon="actionIcon.building" link type="primary" @click="choose({kind:'house',id:h.id})"><strong>{{h.name}}</strong></ElButton>
                <span>{{h.code}} · {{h.stockCount}} 头</span><ElTag :type="houseTone(h)" effect="plain">{{h.activeIncidentCount?h.activeIncidentCount+' 条异常':h.status==='DISABLED'?'停用':'启用'}}</ElTag>
              </div>
              <div v-if="h.pens.length" class="flat-pen-grid">
                <ElButton :icon="actionIcon.grid" v-for="p in h.pens" :key="p.id" class="flat-pen" :class="['tone-'+penTone(p),{'is-selected':selectedKey==='pen:'+p.id}]"
                  :aria-label="p.name+'，'+penStockLabel(p)+'，'+penStatusLabel(p)" @click="choose({kind:'pen',id:p.id})">
                  <span><strong>{{p.name}}</strong><small>{{p.code}}</small></span><b>{{penStockLabel(p)}}</b><small>{{penStatusLabel(p)}}</small>
                </ElButton>
              </div>
              <p v-else class="muted">该场舍尚未登记栏位。</p>
            </article>
          </div>
          <footer v-if="snapshot.houses.length" class="scene-footer">
            <div class="farm-legend" aria-label="栏位状态图例">
              <span v-for="[key,l] in legend" :key="key"><i :style="{background:l.surface,borderColor:l.color}"></i>{{l.label}}</span>
            </div>
            <p>猪群模型仅为示意，每栏最多 6 只且全场最多 240 个标记；具体头数以业务数据为准。无异常上报不等同健康诊断。</p>
          </footer>
        </section>
        <aside class="farm-side" aria-label="场舍栏位及业务详情">
          <section class="farm-directory">
            <div class="section-heading"><h2 class="mz-section-title"><HugeiconsIcon :icon="BarnsIcon" :size="18" aria-hidden="true" />场舍与栏位</h2><ElButton :icon="actionIcon.overview" link type="primary" @click="choose({kind:'farm'})">全场概览</ElButton></div>
            <ElInput v-model="search" clearable placeholder="搜索场舍、栏位" aria-label="搜索场舍或栏位">
              <template #prefix><HugeiconsIcon :icon="Search01Icon" :size="16"/></template>
            </ElInput>
            <ElTree ref="treeRef" class="farm-tree" :data="treeNodes" node-key="key" :props="{label:'label',children:'children'}"
              :expand-on-click-node="false" :default-expand-all="true" highlight-current :current-node-key="selectedKey"
              empty-text="暂无符合条件的场舍或栏位" @node-click="(node:TreeNode)=>choose({kind:node.kind,id:node.id})">
              <template #default="{data}"><div class="tree-row"><div><strong>{{data.label}}</strong><small>{{data.code}}</small></div>
                <span :class="{'tree-alert':data.alerts}">{{data.count}}<small v-if="data.alerts">· {{data.alerts}} 异常</small><small v-if="data.disabled">· 停用</small></span></div></template>
            </ElTree>
          </section>
          <section class="farm-detail" aria-live="polite">
            <div v-if="!selected.house" class="section-heading"><h2 class="mz-section-title"><HugeiconsIcon :icon="Activity01Icon" :size="18" aria-hidden="true" />全场业务概览</h2><ElTag effect="plain">只读</ElTag></div>
            <div v-else class="section-heading"><h2 class="mz-section-title"><HugeiconsIcon :icon="BarnsIcon" :size="18" aria-hidden="true" />{{selected.pen?.name||selected.house.name}}</h2><ElTag :type="selected.pen?selected.pen.activeIncidentCount?'warning':selected.pen.status==='DISABLED'?'info':'success':houseTone(selected.house)" effect="plain">{{selected.pen?penStatusLabel(selected.pen):selected.house.status==='DISABLED'?'场舍停用':'场舍'}}</ElTag></div>
            <template v-if="!selected.house">
              <div class="detail-overview"><span>有存栏记录</span><strong>{{totals?.recordedPenCount}} 栏</strong></div>
              <div class="detail-overview"><span>未记录存栏</span><strong>{{totals?.unrecordedPenCount}} 栏</strong></div>
              <div class="detail-overview"><span>有存栏批次</span><strong>{{totals?.batchCount}} 批</strong></div>
              <p class="detail-note">请在三维场景或场舍树中选择具体栏位，核对实际批次与异常记录。</p>
              <ElButton :icon="actionIcon.grid" @click="go('balances')">查看分栏存栏</ElButton>
            </template>
            <template v-else-if="!selected.pen">
              <p class="detail-code">场舍编号 {{selected.house.code}}</p>
              <div class="selected-stock"><strong>{{selected.house.stockCount}}</strong><span>头 · 账面存栏</span></div>
              <div class="detail-overview"><span>登记栏位</span><strong>{{selected.house.pens.length}} 栏</strong></div>
              <div class="detail-overview"><span>待处理异常</span><strong>{{selected.house.activeIncidentCount}} 条</strong></div>
              <p class="detail-note">选择具体栏位查看批次、存栏及异常来源。</p>
              <div class="side-actions"><ElButton :icon="actionIcon.building" @click="go('houses',selected.house.id)">查看场舍档案</ElButton><ElButton :icon="actionIcon.locate" link type="primary" @click="chooseScope(selected.house.id)">聚焦此场舍</ElButton></div>
            </template>
            <template v-else>
              <p class="detail-code">{{selected.house.name}} · 栏位编号 {{selected.pen.code}}</p>
              <div class="selected-stock"><strong>{{selected.pen.stockState==='NOT_RECORDED'?'未记录':selected.pen.stockCount}}</strong><span>{{selected.pen.stockState==='NOT_RECORDED'?'不等同现场空栏':'头 · 账面存栏'}}</span></div>
              <p v-if="selected.pen.stockState==='NOT_RECORDED'" class="detail-note">该栏尚无有效存栏登记，不能据此判断是否有猪。</p>
              <div class="detail-subheading"><h3 class="mz-section-title"><HugeiconsIcon :icon="ClipboardListIcon" :size="18" aria-hidden="true" />猪群批次</h3><span>{{selected.pen.stocks.length}} 条</span></div>
              <div v-if="selected.pen.stocks.length" class="batch-list">
                <div v-for="b in selected.pen.stocks" :key="b.batchId" class="batch-row">
                  <ElButton :icon="actionIcon.tag" link type="primary" :aria-label="'查看批次 '+b.batchCode" @click="go('batches',b.batchId)">{{b.batchCode}}</ElButton><strong>{{b.count}} 头</strong>
                </div>
              </div>
              <p v-else class="muted">暂无存栏批次记录。</p>
              <div class="detail-subheading"><h3 class="mz-section-title"><HugeiconsIcon :icon="AlertCircleIcon" :size="18" aria-hidden="true" />待处理异常</h3><ElTag v-if="selected.pen.activeIncidentCount" type="warning" effect="plain">{{selected.pen.activeIncidentCount}} 条</ElTag><span v-else>0 条</span></div>
              <div v-if="selected.pen.incidents.length" class="incident-list">
                <article v-for="a in selected.pen.incidents" :key="a.id">
                  <div><ElTag type="warning" effect="plain">{{stateLabel(a.state)}}</ElTag><span>{{priorityLabel(a.priority)}}优先级</span></div>
                  <p>{{a.batchCode||'批次未提供'}} · {{a.countUnknown||a.affectedCount==null?'涉及头数未知':'涉及 '+a.affectedCount+' 头'}}</p>
                  <small>{{a.occurredAt?time(a.occurredAt):'发生时间未提供'}}</small>
                  <ElButton :icon="actionIcon.report" link type="primary" @click="go('incidents',a.id)">查看异常上报 →</ElButton>
                </article>
              </div>
              <p v-else class="muted">当前暂无未关闭、非重复异常上报。</p>
              <div class="side-actions"><ElButton :icon="actionIcon.grid" @click="go('pens',selected.pen.id)">查看栏位档案</ElButton><ElButton :icon="actionIcon.grid" link type="primary" @click="go('balances')">分栏存栏</ElButton></div>
            </template>
          </section>
        </aside>
      </div>
    </template>
    <ElEmpty v-else-if="!error" :image-size="80" description="暂无可用猪场快照"/>
  </div>
</template>
<style scoped>
.update-time{display:grid;text-align:right;gap:1px;color:var(--mz-muted);font-size:13px}
.update-time strong{font-size:14px;font-weight:600;color:var(--mz-heading);font-variant-numeric:tabular-nums}
.update-time small{font-size:12px}
.farm-metrics{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));background:var(--mz-surface);border:1px solid var(--mz-card-line);border-radius:var(--mz-card-radius);overflow:hidden}
.farm-metric{padding:var(--mz-block-gap) var(--mz-card-padding);min-width:0}
.farm-metric+.farm-metric{border-left:1px solid var(--mz-row-line)}
.farm-metric>span{display:block;color:var(--mz-muted)}
.farm-metric>strong{display:block;margin:2px 0;font-size:var(--mz-number-size);line-height:1.5;font-weight:650;color:var(--mz-heading);font-variant-numeric:tabular-nums}
.farm-metric small{font-size:14px;font-weight:400;color:var(--mz-muted);margin-left:5px}
.farm-metric p{margin:0;font-size:13px;color:var(--mz-muted)}
.farm-metric.risk-metric strong{color:var(--mz-attention)}
.smart-workspace{display:grid;grid-template-columns:minmax(0,1fr) minmax(300px,340px);gap:var(--mz-block-gap);align-items:start;min-width:0}
.scene-panel,.farm-directory,.farm-detail{background:var(--mz-surface);border:1px solid var(--mz-card-line);border-radius:var(--mz-card-radius);padding:var(--mz-card-padding);min-width:0}
.scene-panel{display:grid;gap:10px;min-width:0}
.scene-panel-heading,.section-heading{display:flex;align-items:flex-start;justify-content:space-between;flex-wrap:wrap;gap:8px}
.scene-panel-heading p{font-size:12px;color:var(--mz-muted);margin:3px 0 0;line-height:1.5}
.scene-panel-heading :deep(.el-radio-button__inner){display:flex;align-items:center;gap:5px}
.scene-heading-controls{display:flex;align-items:center;gap:7px;flex-wrap:wrap;min-width:0}.scene-heading-controls .el-select{width:min(170px,100%)}
.scene-footer{display:grid;gap:7px}
.farm-legend{display:flex;flex-wrap:wrap;gap:11px;color:var(--mz-text);font-size:12px}
.farm-legend span{display:flex;align-items:center;gap:5px}
.farm-legend i{display:block;width:11px;height:11px;border:1px solid;border-radius:3px}
.scene-footer p{margin:0;line-height:1.55;font-size:12px;color:var(--mz-muted)}
.farm-side{display:grid;gap:var(--mz-block-gap);min-width:0}
.farm-directory>.el-input{margin-top:10px}
.farm-tree{margin-top:10px;max-height:230px;overflow:auto;--el-tree-node-content-height:36px;--el-tree-node-hover-bg-color:var(--mz-row-hover)}
.tree-row{display:flex;justify-content:space-between;align-items:center;gap:7px;min-width:0;width:100%;padding-right:5px;font-size:14px}
.tree-row>div{display:flex;align-items:baseline;gap:5px;min-width:0}
.tree-row strong{font-weight:500;color:var(--mz-heading);white-space:nowrap;text-overflow:ellipsis;overflow:hidden}
.tree-row small{font-size:12px;color:var(--mz-muted);white-space:nowrap}
.tree-row>span{color:var(--mz-muted);flex:none;font-variant-numeric:tabular-nums}
.tree-row>span.tree-alert,.tree-alert small{color:var(--mz-attention)}
.farm-tree :deep(.is-current>.el-tree-node__content){background:var(--mz-row-selected)}
.farm-detail{display:grid;gap:var(--mz-action-gap)}
.farm-detail .section-heading{align-items:center}
.detail-overview{display:flex;align-items:center;justify-content:space-between;gap:8px;padding:8px 0;border-bottom:1px solid var(--mz-row-line)}
.detail-overview span{color:var(--mz-muted)}.detail-overview strong{color:var(--mz-heading);font-weight:600}
.detail-note,.muted,.detail-code{color:var(--mz-muted);line-height:1.6;overflow-wrap:anywhere;margin:0}
.selected-stock{display:flex;align-items:baseline;gap:7px;padding:11px 12px;background:var(--mz-page);border-radius:var(--mz-radius)}
.selected-stock strong{font-weight:650;font-size:var(--mz-number-size);line-height:1.2;color:var(--mz-heading);font-variant-numeric:tabular-nums}
.selected-stock span{font-size:14px;color:var(--mz-muted)}
.detail-subheading{display:flex;justify-content:space-between;align-items:center;padding-top:var(--mz-block-gap);border-top:1px solid var(--mz-row-line)}
.detail-subheading>span{font-size:12px;color:var(--mz-muted)}
.batch-list,.incident-list{display:grid;max-height:225px;overflow:auto}
.batch-row{display:flex;justify-content:space-between;align-items:center;padding:var(--mz-action-gap) 0;border-bottom:1px solid var(--mz-row-line);gap:8px}
.batch-row strong{white-space:nowrap;color:var(--mz-heading);font-weight:600}
.incident-list article{padding:var(--mz-action-gap) 0;border-bottom:1px solid var(--mz-row-line);display:grid;gap:6px}
.incident-list article>div{display:flex;align-items:center;justify-content:space-between}
.incident-list article p{margin:0;overflow-wrap:anywhere}
.incident-list article small{color:var(--mz-muted);font-size:13px}
.incident-list article>.el-button{justify-self:start;margin:0;padding:0}
.side-actions{display:flex;align-items:center;flex-wrap:wrap;gap:var(--mz-action-gap)}.side-actions .el-button{margin:0}
.flat-farm{display:grid;gap:12px;max-height:560px;overflow:auto;background:var(--mz-page);border-radius:8px;padding:10px}
.flat-house{padding:10px;background:var(--mz-surface);border:1px solid var(--mz-row-line);border-radius:7px;min-width:0}
.flat-house-header{display:flex;align-items:center;flex-wrap:wrap;gap:8px;margin-bottom:9px}
.flat-house-header>span{color:var(--mz-muted);font-size:12px}
.flat-pen-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(145px,1fr));gap:7px}
.flat-pen{height:auto;min-height:84px;display:flex;align-items:flex-start;margin:0!important;padding:8px;text-align:left;border:1px solid var(--mz-control-line);white-space:normal}
.flat-pen :deep(>span){display:grid;gap:5px;min-width:0;flex:1;text-align:left}
.flat-pen strong{display:block;font-size:13px;color:var(--mz-heading);overflow-wrap:anywhere}.flat-pen b{display:block;font-size:18px;color:var(--mz-heading)}
.flat-pen small{font-size:11px;color:var(--mz-muted)}
.flat-pen.tone-alert{border-color:var(--el-color-warning);background:var(--el-color-warning-light-9)}
.flat-pen.is-selected{outline:2px solid var(--mz-primary);outline-offset:1px}
@media(max-width:900px){.smart-workspace{grid-template-columns:minmax(0,1fr)}.farm-side{grid-template-columns:repeat(2,minmax(0,1fr));align-items:start}}
@media(max-width:760px){
.farm-side .el-button{min-height:44px}
.farm-tree{--el-tree-node-content-height:44px}
.batch-row{padding:0}
}
@media(max-width:600px){
.smart-header-actions{width:100%;display:grid;grid-template-columns:repeat(2,minmax(0,1fr))}
.update-time{grid-column:1 / -1;grid-row:1;display:flex;align-items:center;flex-wrap:wrap;gap:4px 10px;text-align:left}
.farm-metrics{grid-template-columns:repeat(2,minmax(0,1fr))}
.farm-metric:nth-child(3){border-left:0}.farm-metric:nth-child(n+3){border-top:1px solid var(--mz-row-line)}
.farm-side{grid-template-columns:minmax(0,1fr)}
.scene-panel-heading{align-items:flex-start}.scene-panel-heading>div:first-child{width:100%}
.scene-heading-controls .el-select{flex:1;min-width:125px}.scene-heading-controls{width:100%}.farm-tree{max-height:260px}
.flat-pen-grid{grid-template-columns:repeat(2,minmax(0,1fr))}.flat-pen{min-width:0}
}
</style>
