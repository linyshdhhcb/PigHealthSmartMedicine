export type ScreenDays=7|14|30
export interface ScreenPen {id:string;code:string;name:string;status:'ENABLED'|'DISABLED';stockCount:number;stockState:'RECORDED'|'NOT_RECORDED';activeIncidentCount:number}
export interface ScreenHouse {id:string;code:string;name:string;stockCount:number;penCount:number;recordedPenCount:number;activeIncidentCount:number;status?:'ENABLED'|'DISABLED';pens?:ScreenPen[]}
export interface ScreenIncident {id:string;houseId:string;houseName:string;penId:string;penName:string;batchId:string|null;batchCode:string|null;state:string;priority:string|null;occurredAt:string;receivedAt:string;affectedCount:number|null;countUnknown:boolean}
export interface ScreenTrendDay {day:string;reportedIncidents:number;closedIncidents:number;inspectionDue:number;inspectionDone:number;inspectionTimely:number;newCases:number;closedCases:number;preventionExecutedCount:number}
export interface ScreenSnapshot {
 asOf:string
 farm:{id:string;code:string;name:string;timezone:string;status:string}
 window:{days:ScreenDays;from:string;to:string;start:string;end:string}
 stock:{stockCount:number;houseCount:number;penCount:number;enabledHouseCount:number;enabledPenCount:number;recordedPenCount:number;unrecordedPenCount:number;batchCount:number;houses:ScreenHouse[]}
 health:{activeIncidentCount:number;highPriorityCount:number;unknownAffectedCount:number;reportedInPeriod:number;closedInPeriod:number;recentActive:ScreenIncident[]}
 inspection:{due:number;done:number;timely:number;overdue:number;completionRate:number|null;timelyRate:number|null}
 prevention:{activePlans:number;activeTargets:number;overdueTargets:number;dueTargets:number;targetCount:number;completedCount:number;completionRate:number|null}
 cases:{openCount:number;openedInPeriod:number;closedInPeriod:number;phaseCounts:{phase:string;count:number}[]}
 medicine:{lotCount:number;inStockLotCount:number;emptyLotCount:number;expiredLotCount:number;expiringLotCount:number;unknownExpiryLotCount:number;medicineCount:number;byUnit:{unit:string;balance:number;lotCount:number}[];movementsInPeriod:number}
 trend:ScreenTrendDay[]
}
const count=(v:unknown):v is number=>Number.isSafeInteger(v)&&Number(v)>=0
const nonempty=(v:unknown):v is string=>typeof v==='string'&&v.length>0
const date=(v:unknown):v is string=>typeof v==='string'&&/^\d{4}-\d{2}-\d{2}$/.test(v)&&Number.isFinite(Date.parse(v))
const timestamp=(v:unknown)=>typeof v==='string'&&Number.isFinite(Date.parse(v))
const rate=(v:unknown)=>v===null||typeof v==='number'&&Number.isFinite(v)&&v>=0&&v<=100
const trendKeys=['reportedIncidents','closedIncidents','inspectionDue','inspectionDone','inspectionTimely','newCases','closedCases','preventionExecutedCount'] as const
const checks=(x:unknown,keys:string[])=>!!x&&typeof x==='object'&&keys.every(k=>count((x as Record<string,unknown>)[k]))
function fail():never{throw new Error('业务快照校验失败，请重新获取数据')}
export function validateScreen(value:unknown,farmId:string,days:ScreenDays):ScreenSnapshot{
 const x=value as ScreenSnapshot
 if(!x||x.farm?.id!==farmId||!nonempty(x.farm.name)||!nonempty(x.farm.code)||!nonempty(x.farm.timezone)||!timestamp(x.asOf)||x.window?.days!==days||
 !date(x.window.from)||!date(x.window.to)||!timestamp(x.window.start)||!timestamp(x.window.end))fail()
 if(!checks(x.stock,['stockCount','houseCount','penCount','enabledHouseCount','enabledPenCount','recordedPenCount','unrecordedPenCount','batchCount'])||
 !Array.isArray(x.stock.houses)||x.stock.houses.length!==x.stock.houseCount||
 !checks(x.health,['activeIncidentCount','highPriorityCount','unknownAffectedCount','reportedInPeriod','closedInPeriod'])||
 !Array.isArray(x.health.recentActive)||x.health.recentActive.length>8||
 !checks(x.inspection,['due','done','timely','overdue'])||!rate(x.inspection.completionRate)||!rate(x.inspection.timelyRate)||
 !checks(x.prevention,['activePlans','activeTargets','overdueTargets','dueTargets','targetCount','completedCount'])||!rate(x.prevention.completionRate)||
 !checks(x.cases,['openCount','openedInPeriod','closedInPeriod'])||!Array.isArray(x.cases.phaseCounts)||
 !checks(x.medicine,['lotCount','inStockLotCount','emptyLotCount','expiredLotCount','expiringLotCount','unknownExpiryLotCount','medicineCount','movementsInPeriod'])||!Array.isArray(x.medicine.byUnit)||
 !Array.isArray(x.trend)||x.trend.length!==days)fail()
 const ids=new Set<string>(),allPenIds=new Set<string>()
 for(const h of x.stock.houses){
  if(!h||!nonempty(h.id)||!nonempty(h.code)||!nonempty(h.name)||ids.has(h.id)||!checks(h,['stockCount','penCount','recordedPenCount','activeIncidentCount'])||h.recordedPenCount>h.penCount)fail()
  if(h.pens!==undefined){
   if(!Array.isArray(h.pens)||h.pens.length!==h.penCount||!['ENABLED','DISABLED'].includes(h.status??''))fail()
   const penIds=new Set<string>()
   for(const p of h.pens){
    if(!p||!nonempty(p.id)||!nonempty(p.name)||!nonempty(p.code)||penIds.has(p.id)||allPenIds.has(p.id)||!['ENABLED','DISABLED'].includes(p.status)||!['RECORDED','NOT_RECORDED'].includes(p.stockState)||!count(p.stockCount)||!count(p.activeIncidentCount)||(p.stockState==='NOT_RECORDED'&&p.stockCount!==0))fail()
    penIds.add(p.id);allPenIds.add(p.id)
   }
   if(h.pens.reduce((s,p)=>s+p.stockCount,0)!==h.stockCount||h.pens.reduce((s,p)=>s+p.activeIncidentCount,0)!==h.activeIncidentCount||h.pens.filter(p=>p.stockState==='RECORDED').length!==h.recordedPenCount)fail()
  }
  ids.add(h.id)
 }
 if(x.health.highPriorityCount>x.health.activeIncidentCount||x.health.unknownAffectedCount>x.health.activeIncidentCount)fail()
 if(x.stock.houses.reduce((s,h)=>s+h.stockCount,0)!==x.stock.stockCount||x.stock.houses.reduce((s,h)=>s+h.penCount,0)!==x.stock.penCount||
 x.stock.houses.reduce((s,h)=>s+h.recordedPenCount,0)!==x.stock.recordedPenCount||x.stock.recordedPenCount+x.stock.unrecordedPenCount!==x.stock.penCount||
 x.stock.houses.reduce((s,h)=>s+h.activeIncidentCount,0)!==x.health.activeIncidentCount)fail()
 for(const a of x.health.recentActive)if(!a||!nonempty(a.id)||!ids.has(a.houseId)||!nonempty(a.houseName)||!nonempty(a.penName)||!nonempty(a.state)||
 !timestamp(a.occurredAt)||!timestamp(a.receivedAt)||typeof a.countUnknown!=='boolean'||(a.affectedCount!==null&&!count(a.affectedCount)))fail()
 if(x.cases.phaseCounts.some(i=>!i||!nonempty(i.phase)||!count(i.count))||x.medicine.byUnit.some(i=>!i||!nonempty(i.unit)||!count(i.lotCount)||typeof i.balance!=='number'||!Number.isFinite(i.balance)||i.balance<0))fail()
 const start=Date.parse(x.window.from)
 for(let i=0;i<days;i++){
  const row=x.trend[i]
  if(!row||!date(row.day)||Date.parse(row.day)!==start+i*86400000||!checks(row,[...trendKeys]))fail()
 }
 if(x.trend[days-1]?.day!==x.window.to)fail()
 return x
}
export const formatNumber=(value:number|null|undefined,maxDigits=0)=>value==null?'—':value.toLocaleString('zh-CN',{maximumFractionDigits:maxDigits})
export const rateLabel=(value:number|null|undefined)=>value==null?'—':formatNumber(value,1)+'%'
export const houseStatus=(h:ScreenHouse)=>h.activeIncidentCount>0?'alert':h.status==='DISABLED'?'disabled':h.recordedPenCount===0?'unknown':h.stockCount===0?'empty':'recorded'
export const houseStatusLabel=(h:ScreenHouse)=>({alert:'待处理异常',disabled:'场舍停用',unknown:'未登记存栏',empty:'账面 0 头',recorded:'有存栏记录'})[houseStatus(h)]
export const phaseLabel=(name:string)=>({ASSESSMENT:'待评估',ACTIVE:'诊疗中',PAUSED:'已暂停',REVIEW:'待复核',READY:'待结案',CLOSED:'已结案'} as Record<string,string>)[name]??name
export const incidentStatus=(name:string)=>({UNASSIGNED:'待分派',WAITING:'待接诊',IN_TRIAGE:'接诊中',NEEDS_INFO:'待补充',IN_CASE:'已关联病例',REVIEW:'待复核'} as Record<string,string>)[name]??name
export const incidentPriority=(name:string|null)=>({LOW:'低',NORMAL:'一般',MEDIUM:'中',HIGH:'高',URGENT:'紧急',CRITICAL:'危急'} as Record<string,string>)[name??'']??name??'未标注'
export function rateWidth(v:number|null|undefined){return v==null?'0%':Math.min(100,Math.max(0,v))+'%'}
export function chartMax(values:number[]){
 const m=Math.max(0,...values)
 if(m===0)return 1
 const magnitude=10**Math.floor(Math.log10(m))
 const nice=[1,2,5,10].find(n=>n*magnitude>=m)??10
 return Math.max(1,nice*magnitude)
}
export function selectVisibleHouses(houses:ScreenHouse[],selected:string,max=9){
 const ordered=[...houses].sort((a,b)=>b.activeIncidentCount-a.activeIncidentCount||a.code.localeCompare(b.code,'zh-CN',{numeric:true})||a.id.localeCompare(b.id))
 const visible=ordered.slice(0,max)
 const focus=ordered.find(h=>h.id===selected)
 if(focus&&!visible.some(h=>h.id===focus.id))visible[visible.length-1]=focus
 return visible
}

export const penStatus=(p:ScreenPen)=>p.activeIncidentCount?'alert':p.status==='DISABLED'?'disabled':p.stockState==='NOT_RECORDED'?'unknown':p.stockCount===0?'empty':'recorded'
export const penLabel=(p:ScreenPen)=>p.stockState==='NOT_RECORDED'?'未登记':formatNumber(p.stockCount)+' 头'
export const penStatusLabel=(p:ScreenPen)=>({alert:'待处理异常',disabled:'已停用',unknown:'未登记存栏',empty:'账面 0 头',recorded:'有存栏记录'})[penStatus(p)]
