export type Availability='ENABLED'|'DISABLED'
export type StockState='RECORDED'|'NOT_RECORDED'
export interface FarmStock {batchId:string;batchCode:string;count:number}
export interface FarmIncident {
  id:string;batchId:string|null;batchCode:string|null;state:string;occurredAt:string;receivedAt:string
  priority:string|null;affectedCount:number|null;countUnknown:boolean
}
export interface FarmPen {
  id:string;code:string;name:string;status:Availability;stockCount:number;stockState:StockState
  stocks:FarmStock[];activeIncidentCount:number;incidents:FarmIncident[]
}
export interface FarmHouse {id:string;code:string;name:string;status:Availability;stockCount:number;activeIncidentCount:number;pens:FarmPen[]}
export interface FarmTotals {
  houseCount:number;penCount:number;enabledHouseCount:number;enabledPenCount:number;stockCount:number
  recordedPenCount:number;unrecordedPenCount:number;activeIncidentCount:number;batchCount:number
}
export interface SmartFarmSnapshot {
  asOf:string;farm:{id:string;code:string;name:string;timezone:string;status:string}
  totals:FarmTotals;houses:FarmHouse[]
}
export type FarmSelection={kind:'farm'}|{kind:'house'|'pen';id:string}
export type PenTone='alert'|'disabled'|'unrecorded'|'empty'|'stocked'
export const toneMeta:Record<PenTone,{label:string;color:string;surface:string}> = {
  stocked: {label:'有账面存栏',color:'#19795c',surface:'#bfe3cf'},
  empty: {label:'账面 0 头',color:'#3b7590',surface:'#d9edf4'},
  unrecorded: {label:'未记录存栏',color:'#697f80',surface:'#e1e7e6'},
  alert: {label:'有待处理异常',color:'#a65319',surface:'#f7d8a3'},
  disabled: {label:'栏位停用',color:'#637077',surface:'#cfd5d6'},
}
const nonnegative=(x:unknown):x is number=>Number.isSafeInteger(x)&&Number(x)>=0
const str=(x:unknown):x is string=>typeof x==='string'&&x.length>0
export function validateSnapshot(value:unknown,farmId:string):SmartFarmSnapshot {
  const x=value as SmartFarmSnapshot
  if(!x||x.farm?.id!==farmId||!str(x.farm.name)||!str(x.farm.code)||!str(x.asOf)||
    !Number.isFinite(Date.parse(x.asOf))||!x.totals||!Array.isArray(x.houses))
    throw new Error('场区数据不完整，请重新获取')
  const fields: (keyof FarmTotals)[]=['houseCount','penCount','enabledHouseCount','enabledPenCount','stockCount','recordedPenCount','unrecordedPenCount','activeIncidentCount','batchCount']
  if(fields.some(k=>!nonnegative(x.totals[k])))throw new Error('场区统计数据异常，请重新获取')
  const houses=new Set<string>(),pens=new Set<string>()
  const activeBatches=new Set<string>()
  let penCount=0,recorded=0,stockCount=0,enabledHouses=0,enabledPens=0,incidentCount=0
  for(const h of x.houses){
    if(!h||!str(h.id)||houses.has(h.id)||!str(h.name)||!str(h.code)||!['ENABLED','DISABLED'].includes(h.status)||
      !nonnegative(h.stockCount)||!nonnegative(h.activeIncidentCount)||!Array.isArray(h.pens))throw new Error('场舍数据异常')
    houses.add(h.id);if(h.status==='ENABLED')enabledHouses++
    let houseStock=0,houseIncidents=0
    for(const p of h.pens){
      if(!p||!str(p.id)||pens.has(p.id)||!str(p.name)||!str(p.code)||!['ENABLED','DISABLED'].includes(p.status)||
        !nonnegative(p.stockCount)||!nonnegative(p.activeIncidentCount)||!['RECORDED','NOT_RECORDED'].includes(p.stockState)||
        !Array.isArray(p.stocks)||!Array.isArray(p.incidents))throw new Error('栏位数据异常')
      pens.add(p.id);penCount++;if(p.stockState==='RECORDED')recorded++;if(p.status==='ENABLED')enabledPens++
      if(p.stocks.some(b=>!str(b.batchId)||!str(b.batchCode)||!nonnegative(b.count)) ||
        p.incidents.some(a=>!str(a.id)||!str(a.state)||typeof a.countUnknown!=='boolean'||(a.affectedCount!=null&&!nonnegative(a.affectedCount))))
        throw new Error('栏位关联业务数据异常')
      if(p.stocks.reduce((sum,b)=>sum+b.count,0)!==p.stockCount || p.incidents.length!==p.activeIncidentCount ||
        (p.stockState==='NOT_RECORDED'&&(p.stockCount!==0||p.stocks.length>0)))throw new Error('栏位统计与明细不一致')
      for(const b of p.stocks)if(b.count>0)activeBatches.add(b.batchId)
      houseStock+=p.stockCount;houseIncidents+=p.activeIncidentCount
    }
    if(houseStock!==h.stockCount||houseIncidents!==h.activeIncidentCount)throw new Error('场舍统计与栏位不一致')
    stockCount+=houseStock;incidentCount+=houseIncidents
  }
  const t=x.totals
  if(houses.size!==t.houseCount||penCount!==t.penCount||recorded!==t.recordedPenCount||penCount-recorded!==t.unrecordedPenCount||
    stockCount!==t.stockCount||enabledHouses!==t.enabledHouseCount||enabledPens!==t.enabledPenCount||incidentCount!==t.activeIncidentCount||activeBatches.size!==t.batchCount)throw new Error('全场统计与场舍明细不一致')
  return x
}
export function penTone(p:FarmPen):PenTone{
  if(p.activeIncidentCount>0)return 'alert'
  if(p.status==='DISABLED')return 'disabled'
  if(p.stockState==='NOT_RECORDED')return 'unrecorded'
  return p.stockCount===0?'empty':'stocked'
}
export function penStockLabel(p:FarmPen):string{return p.stockState==='NOT_RECORDED'?'未记录':p.stockCount.toLocaleString('zh-CN')+' 头'}
export function penStatusLabel(p:FarmPen):string{
  const primary=toneMeta[penTone(p)].label
  return p.status==='DISABLED'&&p.activeIncidentCount>0?primary+' · 已停用':primary
}
export function selectionIn(snapshot:SmartFarmSnapshot,selection:FarmSelection):FarmSelection{
  if(selection.kind==='house'&&!snapshot.houses.some(h=>h.id===selection.id))return {kind:'farm'}
  if(selection.kind==='pen'&&!snapshot.houses.some(h=>h.pens.some(p=>p.id===selection.id)))return {kind:'farm'}
  return selection
}
export function findSelected(snapshot:SmartFarmSnapshot,selection:FarmSelection){
  if(selection.kind==='house')return {house:snapshot.houses.find(h=>h.id===selection.id),pen:undefined}
  if(selection.kind==='pen'){for(const h of snapshot.houses){const p=h.pens.find(p=>p.id===selection.id);if(p)return {house:h,pen:p}}}
  return {house:undefined,pen:undefined}
}
export const stateLabel=(state?:string|null)=>({
  UNASSIGNED:'待分派',WAITING:'待接诊',IN_TRIAGE:'接诊中',NEEDS_INFO:'待补充',REVIEW:'待复核',IN_CASE:'已关联病例',CLAIMED:'接诊中',ACCEPTED:'已接诊',REFERRED:'已转诊',OPEN:'待处理',
  IN_PROGRESS:'处理中',IN_TREATMENT:'处置中',FOLLOW_UP:'待复查',REOPENED:'重新打开',CLOSED:'已关闭',DUPLICATE:'重复上报'
} as Record<string,string>)[state??'']??state??'未提供'
export const priorityLabel=(value?:string|null)=>({LOW:'低',NORMAL:'一般',MEDIUM:'中',HIGH:'高',URGENT:'紧急',CRITICAL:'危急'} as Record<string,string>)[value??'']??value??'未标注'
export const maxScenePens=180
export const maxPigMarkers=240
export function markerCount(p:FarmPen){return p.stockState==='RECORDED'?Math.min(p.stockCount,6):0}
// Actual business counts never derive from visual geometry.
export function markerBudget(houses:FarmHouse[]){
  const result=new Map<string,number>();let left=maxPigMarkers
  const pens=houses.flatMap(h=>h.pens).filter(p=>markerCount(p)>0)
  // Distribute a first indicator to each occupied pen before adding more.
  for(let layer=1;layer<=6&&left>0;layer++)for(const p of pens){
    if(left===0)break
    if(markerCount(p)>=layer){result.set(p.id,(result.get(p.id)??0)+1);left--}
  }
  return result
}
